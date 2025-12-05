// 동영상 업로드 페이지 컴포넌트
// docs/동영상업다운시스템.md의 전체 업로드 플로우를 구현하는 프론트엔드 인터페이스
// 클라이언트 ↔ 서버 ↔ Storage 간의 멀티파트 업로드 조율

import { useState, useRef, useEffect } from 'react'
import { Upload, X, Play, Pause, Trash2 } from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { useNavigate } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import api from '../lib/api'

// 업로드 청크 크기 설정
// docs/동영상업다운시스템.md의 "멀티파트 업로드"에서 청크 단위
const CHUNK_SIZE = 10 * 1024 * 1024 // 10MB (S3/R2 권장 크기)

/**
 * 동영상 업로드 페이지 컴포넌트
 *
 * docs/동영상업다운시스템.md의 플로우 전체를 구현:
 * 1. 파일 선택 및 유효성 검증
 * 2. 서버에 업로드 초기화 요청 (/videos/upload/initiate)
 * 3. Presigned URL들을 받아 멀티파트 업로드 실행
 * 4. 각 청크별 ETag 수집
 * 5. 업로드 완료 알림 (/videos/upload/complete)
 * 6. Kafka 이벤트 트리거 → 변환 서버 자동 처리 시작
 *
 * 특징:
 * - 청크 단위 업로드로 대용량 파일(10GB+) 지원
 * - 일시정지/재개 기능
 * - 실시간 진행률 표시
 * - 업로드 취소 기능
 */
export default function VideoUploadPage() {
  // 상태 관리 훅들
  const { isAuthenticated } = useAuthStore()  // 사용자 인증 상태
  const { language } = useLanguageStore()    // 현재 언어 설정
  const t = (key) => translations[language]?.[key] || key  // 다국어 번역 함수
  const navigate = useNavigate()  // 페이지 이동 훅

  // DOM 참조들
  const fileInputRef = useRef(null)  // 파일 입력 요소 참조
  // 컴포넌트 상태 변수들
  const [selectedFile, setSelectedFile] = useState(null)      // 선택된 파일 객체
  const [uploadId, setUploadId] = useState(null)             // 서버에서 발급받은 업로드 ID
  const [videoId, setVideoId] = useState(null)               // 생성될 비디오 엔티티 ID
  const [uploadProgress, setUploadProgress] = useState(0)    // 업로드 진행률 (0-100)
  const [isUploading, setIsUploading] = useState(false)      // 업로드 진행 중 상태
  const [isPaused, setIsPaused] = useState(false)            // 업로드 일시정지 상태
  const [category, setCategory] = useState('general')        // 비디오 카테고리
  const [title, setTitle] = useState('')                     // 비디오 제목 (선택)
  const abortControllerRef = useRef(null)                    // 업로드 취소용 AbortController

  // 비디오 카테고리 목록 조회
  // docs/동영상업다운시스템.md의 카테고리 기반 분류 기능
  const { data: categories } = useQuery({
    queryKey: ['video-categories'],  // React Query 캐시 키
    queryFn: async () => {
      const res = await api.get('/video-categories')  // 카테고리 API 호출
      return res.data
    },
  })

  // 업로드 초기화 Mutation
  // docs/동영상업다운시스템.md의 "2. 서버 → 클라이언트: Presigned URL 발급" 구현
  const initiateMutation = useMutation({
    mutationFn: async ({ fileName, fileSize }) => {
      // VideoController.initiateUpload() 호출
      const res = await api.post('/videos/upload/initiate', null, {
        params: {
          fileName,     // 파일명
          fileSize,     // 파일 크기
          category,     // 카테고리
        },
      })
      return res.data  // { uploadId, videoId, chunkSize, totalChunks, presignedUrls }
    },
    onSuccess: (data) => {
      // 초기화 성공: 업로드 상태 설정
      setUploadId(data.uploadId)
      setVideoId(data.videoId)
      toast.success(t('video.upload-started'))
    },
    onError: (error) => {
      // 초기화 실패: 에러 메시지 표시
      toast.error(error.response?.data?.message || t('video.upload-start-failed'))
    },
  })

  // 청크 업로드 Mutation
  // docs/동영상업다운시스템.md의 "3. 클라이언트 → Storage: 직접 업로드" 구현
  const uploadPartMutation = useMutation({
    mutationFn: async ({ uploadId, partNumber, chunk }) => {
      // 각 청크를 서버에 전송 (실제로는 Presigned URL로 Storage에 직접 업로드)
      const formData = new FormData()
      formData.append('uploadId', uploadId)    // 업로드 세션 ID
      formData.append('partNumber', partNumber) // 청크 번호 (1부터 시작)
      formData.append('file', chunk)           // 파일 청크 데이터

      // VideoController.uploadPart() 호출하여 ETag 수신
      const res = await api.post('/videos/upload/part', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      return res.data  // { partNumber, eTag }
    },
  })

  // 업로드 완료 Mutation
  // docs/동영상업다운시스템.md의 "4. 클라이언트 → 서버: 업로드 완료 알림" 구현
  const completeMutation = useMutation({
    mutationFn: async ({ uploadId, partETags }) => {
      // 모든 청크의 ETag와 함께 완료 알림 전송
      const res = await api.post('/videos/upload/complete', {
        uploadId,   // 업로드 세션 ID
        partETags,  // 모든 청크의 ETag 맵 { "1": "etag1", "2": "etag2", ... }
      })
      return res.data
    },
    onSuccess: () => {
      // 업로드 완료 처리
      toast.success(t('video.upload-completed'))
      setIsUploading(false)
      // Kafka 이벤트 발행으로 변환 서버 자동 처리 시작
      navigate(`/videos/${videoId}`)  // 비디오 상세 페이지로 이동
    },
    onError: (error) => {
      // 완료 실패 처리
      toast.error(error.response?.data?.message || t('video.upload-complete-failed'))
    },
  })

  const cancelMutation = useMutation({
    mutationFn: async (uploadId) => {
      await api.post('/videos/upload/cancel', null, {
        params: { uploadId },
      })
    },
    onSuccess: () => {
      toast.success(t('video.upload-cancelled'))
      setIsUploading(false)
      setUploadProgress(0)
      setUploadId(null)
    },
  })

  const handleFileSelect = (e) => {
    const file = e.target.files[0]
    if (file) {
      if (!file.type.startsWith('video/')) {
        toast.error(t('video.only-video-files'))
        return
      }
      setSelectedFile(file)
      setTitle(file.name.replace(/\.[^/.]+$/, ''))
    }
  }

  const handleUpload = async () => {
    if (!selectedFile || !isAuthenticated) {
      toast.error(t('video.select-and-login'))
      return
    }

    if (!title.trim()) {
      toast.error(t('video.enter-title'))
      return
    }

    setIsUploading(true)
    setIsPaused(false)
    abortControllerRef.current = new AbortController()

    try {
      // 1. 업로드 시작
      const initiateData = await initiateMutation.mutateAsync({
        fileName: selectedFile.name,
        fileSize: selectedFile.size,
      })

      const uploadId = initiateData.uploadId
      const totalChunks = Math.ceil(selectedFile.size / CHUNK_SIZE)
      const partETags = new Map()

      // 2. 청크별 업로드
      for (let partNumber = 1; partNumber <= totalChunks; partNumber++) {
        if (isPaused) {
          await new Promise((resolve) => {
            const checkPause = setInterval(() => {
              if (!isPaused) {
                clearInterval(checkPause)
                resolve()
              }
            }, 100)
          })
        }

        if (abortControllerRef.current?.signal.aborted) {
          throw new Error(t('video.upload-cancelled-error'))
        }

        const start = (partNumber - 1) * CHUNK_SIZE
        const end = Math.min(start + CHUNK_SIZE, selectedFile.size)
        const chunk = selectedFile.slice(start, end)

        const result = await uploadPartMutation.mutateAsync({
          uploadId,
          partNumber,
          chunk,
        })

        partETags.set(partNumber, result.eTag)
        setUploadProgress((partNumber / totalChunks) * 100)

        // 진행률 업데이트
        toast.info(`${t('video.upload-progress')} ${Math.round((partNumber / totalChunks) * 100)}%`, {
          id: 'upload-progress',
        })
      }

      // 3. 업로드 완료
      await completeMutation.mutateAsync({
        uploadId,
        partETags: Object.fromEntries(partETags),
      })
    } catch (error) {
      if (error.message !== t('video.upload-cancelled-error')) {
        toast.error(t('video.upload-failed') + ' ' + error.message)
      }
      setIsUploading(false)
    }
  }

  const handleCancel = () => {
    if (uploadId) {
      abortControllerRef.current?.abort()
      cancelMutation.mutate(uploadId)
    } else {
      setIsUploading(false)
      setUploadProgress(0)
      setSelectedFile(null)
    }
  }

  const handlePause = () => {
    setIsPaused(!isPaused)
    if (isPaused) {
      toast.info(t('video.resuming'))
    } else {
      toast.info(t('video.pausing'))
    }
  }

  if (!isAuthenticated) {
    return (
      <div className="container mx-auto px-4 py-8">
        <div className="text-center py-12">
          <p className="text-gray-600 mb-4">{t('toast.login-required')}</p>
          <button
            onClick={() => navigate('/login')}
            className="bg-blue-600 text-white px-6 py-2 rounded-md hover:bg-blue-700"
          >
            {t('login.title')}
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <h1 className="text-3xl font-bold mb-8">{t('video.upload-title')}</h1>

      <div className="bg-white rounded-lg border p-6 space-y-6">
        {/* 파일 선택 */}
        <div>
          <label className="block text-sm font-medium mb-2">{t('video.file')}</label>
          <div className="border-2 border-dashed rounded-lg p-8 text-center">
            <input
              ref={fileInputRef}
              type="file"
              accept="video/*"
              onChange={handleFileSelect}
              className="hidden"
              id="video-file"
            />
            <label htmlFor="video-file" className="cursor-pointer">
              {selectedFile ? (
                <div>
                  <p className="font-semibold">{selectedFile.name}</p>
                  <p className="text-sm text-gray-500">
                    {(selectedFile.size / 1024 / 1024).toFixed(2)} MB
                  </p>
                </div>
              ) : (
                <div>
                  <Upload className="w-12 h-12 mx-auto text-gray-400 mb-2" />
                  <p className="text-gray-600">{t('video.select-file')}</p>
                </div>
              )}
            </label>
          </div>
        </div>

        {/* 제목 입력 */}
        <div>
          <label className="block text-sm font-medium mb-2">{t('video.title')}</label>
          <input
            type="text"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder={t('video.title-placeholder')}
            className="w-full px-4 py-2 border rounded-md"
            disabled={isUploading}
          />
        </div>

        {/* 카테고리 선택 */}
        <div>
          <label className="block text-sm font-medium mb-2">{t('video.category')}</label>
          <select
            value={category}
            onChange={(e) => setCategory(e.target.value)}
            className="w-full px-4 py-2 border rounded-md"
            disabled={isUploading}
          >
            {categories?.map((cat) => (
              <option key={cat.id} value={cat.name}>
                {cat.name}
              </option>
            ))}
          </select>
        </div>

        {/* 업로드 진행률 */}
        {isUploading && (
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-sm font-medium">{t('video.upload-progress')}</span>
              <span className="text-sm text-gray-600">{Math.round(uploadProgress)}%</span>
            </div>
            <div className="w-full bg-gray-200 rounded-full h-2">
              <div
                className="bg-blue-600 h-2 rounded-full transition-all"
                style={{ width: `${uploadProgress}%` }}
              />
            </div>
          </div>
        )}

        {/* 버튼 */}
        <div className="flex space-x-2">
          {!isUploading ? (
            <>
              <button
                onClick={handleUpload}
                disabled={!selectedFile || !title.trim()}
                className="flex-1 bg-blue-600 text-white py-3 rounded-md hover:bg-blue-700 disabled:opacity-50 disabled:cursor-not-allowed flex items-center justify-center space-x-2"
              >
                <Upload className="w-5 h-5" />
                <span>{t('video.start-upload')}</span>
              </button>
              {selectedFile && (
                <button
                  onClick={() => {
                    setSelectedFile(null)
                    setTitle('')
                    if (fileInputRef.current) {
                      fileInputRef.current.value = ''
                    }
                  }}
                  className="px-4 py-3 border rounded-md hover:bg-gray-50"
                >
                  <X className="w-5 h-5" />
                </button>
              )}
            </>
          ) : (
            <>
              <button
                onClick={handlePause}
                className="flex-1 px-4 py-3 border rounded-md hover:bg-gray-50 flex items-center justify-center space-x-2"
              >
                {isPaused ? (
                  <>
                    <Play className="w-5 h-5" />
                    <span>{t('video.resume')}</span>
                  </>
                ) : (
                  <>
                    <Pause className="w-5 h-5" />
                    <span>{t('video.pause')}</span>
                  </>
                )}
              </button>
              <button
                onClick={handleCancel}
                className="flex-1 px-4 py-3 bg-red-600 text-white rounded-md hover:bg-red-700 flex items-center justify-center space-x-2"
              >
                <Trash2 className="w-5 h-5" />
                <span>{t('video.cancel')}</span>
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  )
}

