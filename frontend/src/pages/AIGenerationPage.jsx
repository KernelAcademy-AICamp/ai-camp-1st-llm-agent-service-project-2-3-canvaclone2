// AI 생성 메인 페이지 컴포넌트
// docs/ARCHITECTURE.md의 "Frontend (React/Vite)"에서 AI 생성 인터페이스 구현
// docs/ARCHITECTURE.md의 데이터 흐름 "1. 클라이언트 요청"에서 사용자 입력 처리

import { useState, useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Image as ImageIcon,
  Video,
  Mic,
  Sparkles,
  X,
  Heart,
  Download,
  Copy,
  Camera,
  Lightbulb,
  User,
  Upload,
  History,
  SlidersHorizontal,
  ScrollText,
  Trash2,
  Play,
  Grid3x3,
  List,
  ArrowUp,
  Calendar,
  FileText,
  Languages
} from 'lucide-react'
import { useQuery, useMutation, useQueryClient, useInfiniteQuery } from '@tanstack/react-query'
import api from '../lib/api'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import ModelOptionsDialog from '../components/ModelOptionsDialog'
import HistoryDialog from '../components/HistoryDialog'
import CameraPresetDialog from '../components/CameraPresetDialog'
import LightingPresetDialog from '../components/LightingPresetDialog'
import ActionPresetDialog from '../components/ActionPresetDialog'
import Masonry from 'react-masonry-css'
import InfiniteScroll from 'react-infinite-scroll-component'
import HLSVideoPlayer from '../components/HLSVideoPlayer'
import Hls from 'hls.js'

// 비디오 플레이어 컴포넌트 (새로고침 후 재생 문제 해결)
const VideoPlayerWithReload = ({ hlsPlaylistUrl, fallbackUrl, itemId, thumbnailUrl, aspectRatio }) => {
  const videoRef = useRef(null)
  const hlsRef = useRef(null)
  const [useHLS, setUseHLS] = useState(!!hlsPlaylistUrl)
  const [shouldLoad, setShouldLoad] = useState(false)
  const [isLoading, setIsLoading] = useState(false)
  const [canPlay, setCanPlay] = useState(false)
  const [error, setError] = useState(null)

  useEffect(() => {
    const video = videoRef.current
    if (!video) return

    const cleanup = () => {
      if (hlsRef.current) {
        hlsRef.current.destroy()
        hlsRef.current = null
      }
    }

    if (shouldLoad) {
      if (useHLS && hlsPlaylistUrl && Hls.isSupported()) {
        cleanup()
        const hls = new Hls({
          enableWorker: true,
          lowLatencyMode: false,
          backBufferLength: 90
        })
        hlsRef.current = hls
        hls.loadSource(hlsPlaylistUrl)
        hls.attachMedia(video)
        hls.on(Hls.Events.MANIFEST_PARSED, () => {
          setIsLoading(false)
        })
        hls.on(Hls.Events.ERROR, (event, data) => {
          console.error('HLS 에러:', data)
          if (data.fatal) {
            switch (data.type) {
              case Hls.ErrorTypes.NETWORK_ERROR:
                console.error('HLS 네트워크 에러, 재시도 중...')
                hls.startLoad()
                break
              case Hls.ErrorTypes.MEDIA_ERROR:
                console.error('HLS 미디어 에러, 복구 시도 중...')
                hls.recoverMediaError()
                break
              default:
                console.error('HLS 치명적 에러, MP4로 전환')
                setError('HLS 재생 실패: ' + data.details)
                cleanup()
                setUseHLS(false)
                if (fallbackUrl && video) {
                  video.src = fallbackUrl
                  video.load()
                }
                break
            }
          }
        })
      } else if (useHLS && hlsPlaylistUrl && video.canPlayType('application/vnd.apple.mpegurl')) {
        video.src = hlsPlaylistUrl
        video.load()
      } else if (fallbackUrl) {
        video.src = fallbackUrl
        video.load()
      }
    }

    return cleanup
  }, [hlsPlaylistUrl, fallbackUrl, shouldLoad, useHLS])

  const handleError = (e) => {
    console.error('비디오 에러:', e)
    const video = videoRef.current
    if (!video) return

    // 에러 정보 로깅
    if (video.error) {
      const errorCode = video.error.code
      const errorMessage = video.error.message
      console.error('비디오 에러 코드:', errorCode, '메시지:', errorMessage)
      setError(`비디오 재생 에러 (코드: ${errorCode}): ${errorMessage}`)
    }

    // HLS 실패 시 MP4로 자동 전환
    if (useHLS && hlsPlaylistUrl && fallbackUrl) {
      console.log('HLS 재생 실패, MP4로 전환')
      setUseHLS(false)
      setError(null)
      if (video) {
        // 기존 HLS 인스턴스 정리
        if (hlsRef.current) {
          hlsRef.current.destroy()
          hlsRef.current = null
        }
        video.src = fallbackUrl
        video.load()
      }
    }
  }

  // 16:9인 경우 absolute inset-0 제거 (비디오 크기에 맞춰 컨테이너 조정)
  const is16x9 = aspectRatio && Math.abs(aspectRatio - 16 / 9) < 0.01

  return (
    <div className={is16x9 ? "relative w-full" : "relative w-full h-full bg-black"}>
      {/* 썸네일 배경 (항상 표시) */}
      {thumbnailUrl && (
        <div
          className={is16x9 ? "absolute inset-0 bg-cover bg-center pointer-events-none z-0 opacity-0" : "absolute inset-0 bg-cover bg-center pointer-events-none z-0"}
          style={{
            backgroundImage: `url(${thumbnailUrl})`,
            opacity: is16x9 ? 0 : (isLoading && !canPlay ? 0.9 : 0.5)
          }}
        />
      )}
      {/* 썸네일이 없을 때 플레이스홀더 */}
      {!thumbnailUrl && (
        <div className={is16x9 ? "absolute inset-0 flex items-center justify-center bg-gray-900 pointer-events-none z-0 hidden" : "absolute inset-0 flex items-center justify-center bg-gray-900 pointer-events-none z-0"}>
          <div className="text-gray-500 text-sm">썸네일 생성 중...</div>
        </div>
      )}
      {/* 에러 표시 */}
      {error && (
        <div className={is16x9 ? "absolute inset-0 flex items-center justify-center bg-red-900/50 z-20 pointer-events-none" : "absolute inset-0 flex items-center justify-center bg-red-900/50 z-20 pointer-events-none"}>
          <div className="bg-red-600 text-white px-4 py-2 rounded text-sm">
            {error}
          </div>
        </div>
      )}
      <video
        ref={videoRef}
        className={is16x9 ? "w-full h-auto object-contain group-hover:scale-105 transition-transform duration-300 z-10" : "absolute inset-0 w-full h-full object-contain group-hover:scale-105 transition-transform duration-300 z-10"}
        controls={false}
        muted
        loop
        preload="none"
        poster={thumbnailUrl || undefined}
        onLoadStart={() => {
          setIsLoading(true)
          setCanPlay(false)
        }}
        onWaiting={() => setIsLoading(true)}
        onCanPlay={() => {
          setIsLoading(false)
          setCanPlay(true)
          setError(null)
        }}
        onPlaying={() => {
          setIsLoading(false)
          setCanPlay(true)
          setError(null)
        }}
        onError={handleError}
        onMouseOver={async (e) => {
          if (!shouldLoad) {
            setShouldLoad(true)
          }
          try {
            await e.target.play()
          } catch (error) {
            // play() 실패는 무시
          }
        }}
        onMouseOut={(e) => {
          try {
            e.target.pause()
          } catch (error) {
            // pause() 실패는 무시
          }
        }}
      >
        {/* HLS.js를 사용할 때는 source 태그를 사용하지 않음 (HLS.js가 직접 처리) */}
        {!useHLS && fallbackUrl && (
          <source src={fallbackUrl} type="video/mp4" />
        )}
      </video>
    </div>
  )
}

// 다이얼로그용 비디오 플레이어 컴포넌트 (HLSVideoPlayer 사용)
const VideoPlayerDialog = ({ hlsPlaylistUrl, fallbackUrl, itemId, thumbnailUrl }) => {
  return (
    <HLSVideoPlayer
      hlsPlaylistUrl={hlsPlaylistUrl}
      fallbackUrl={fallbackUrl}
      thumbnailUrl={thumbnailUrl}
      className="max-w-full max-h-[80vh] w-auto h-auto relative z-10 object-contain"
      autoPlay={true}
      muted={true}
      controls={true}
    />
  )
}


/**
 * AI 생성 메인 페이지 컴포넌트
 *
 * docs/ARCHITECTURE.md의 데이터 흐름에서 사용자 인터페이스 역할을 담당:
 * 1. 사용자로부터 프롬프트, 모델, 설정 입력받음
 * 2. GenerateController의 /api/generate 엔드포인트 호출
 * 3. 생성 상태 폴링 및 결과 표시
 * 4. 생성된 콘텐츠 관리 (저장, 다운로드, 공유)
 *
 * 주요 기능:
 * - 이미지/비디오 생성 탭
 * - 실시간 생성 진행률 표시
 * - 생성 히스토리 관리
 * - 모델별 크레딧 비용 관리
 * - 다국어 지원
 */
export default function AIGenerationPage() {
  // Zustand 상태 관리 훅들
  const { isAuthenticated, user } = useAuthStore()  // 사용자 인증 상태
  const { language } = useLanguageStore()    // 현재 선택된 언어
  const queryClient = useQueryClient()       // React Query 캐시 관리
  const navigate = useNavigate()             // 라우팅 네비게이션

  // 다국어 번역 함수
  const t = (key) => translations[language]?.[key] || key

  // 생성 타입 탭 설정
  // docs/ARCHITECTURE.md의 AI 생성 모드 지원 (이미지, 비디오 등)
  const TABS = [
    { id: 'image', label: t('common.image'), icon: ImageIcon },      // 이미지 생성
    { id: 'video', label: t('common.video'), icon: Video },          // 비디오 생성
    { id: 'lipsync', label: t('common.lipsync'), icon: Mic },        // 립싱크 생성
    { id: 'transform', label: t('common.modify'), icon: Sparkles },  // 이미지 변환
  ]

  // 모델명 표시용 매핑 (API 코드 → 사용자 친화적 이름)
  // docs/ARCHITECTURE.md의 AI 모델 지원 목록
  const MODEL_NAMES = {
    'nano-banana': 'Nano-Banana',        // 커스텀 Nano Banana 모델
    'nano-banana-pro': 'Nano-Banana Pro', // Nano Banana Pro (고품질)
    'seedean-v3': 'Seedean V3',         // 커스텀 Seedean 모델
    'midjourney': 'Midjourney',         // Midjourney
    'google-imagen-3': 'Google Imagen 3', // Google Imagen 3
    'stable-diffusion': 'Stable Diffusion', // Stable Diffusion
    'sora-2': 'OpenAI Sora 2',         // OpenAI Sora 2 (video-to-video 지원)
    'veo3.1': 'Google Veo 3.1',        // Google Veo 3.1 (비디오)
    'veo3.1-fast': 'Google Veo 3.1 Fast', // Google Veo 3.1 Fast (시작+끝 이미지 지원)
    'hailuo-2.3': 'Hailuo 2.3',         // Hailuo AI 2.3 (비디오)
    'hailuo-2.3-fast': 'Hailuo 2.3 Fast', // Hailuo AI 2.3 Fast (비디오)
    'seedance-v1': 'Seedance V1',     // Seedance v1 (비디오)
    'lipsync-1': 'LipSync Model 1',   // 립싱크 모델
    'transform-1': 'Transform Model 1', // 변환 모델
  }

  // 모델별 크레딧 비용 설정
  // 각 AI 모델 사용 시 차감되는 크레딧 포인트
  const MODEL_CREDIT_COSTS = {
    'nano-banana': 1,       // 기본 모델
    'nano-banana-pro': 3,   // Pro 모델 (고품질)
    'google-imagen-3': 1,   // Google 저비용 모델
    'stable-diffusion': 1,  // 오픈소스 모델
    'seedean-v3': 2,        // 고급 커스텀 모델
    'midjourney': 3,        // 프리미엄 모델
    'sora-2': 8,           // OpenAI Sora 2 (video-to-video 지원)
    'veo3.1': 7,           // Google Veo 3.1 (고품질 비디오 모델)
    'veo3.1-fast': 6,      // Google Veo 3.1 Fast (시작+끝 이미지 지원)
    'hailuo-2.3': 6,        // Hailuo 2.3 (고품질 비디오 모델)
    'hailuo-2.3-fast': 6,   // Hailuo 2.3 Fast (고품질 비디오 모델)
    'seedance-v1': 5,      // Seedance V1 (중급 비디오 모델)
    'lipsync-1': 1,        // 저비용 특화 모델
    'transform-1': 1,      // 저비용 특화 모델
  }

  const getModelCreditCost = () => {
    return MODEL_CREDIT_COSTS[selectedModel] || 1
  }

  // 모델별 이미지/참조 버튼 표시 여부 결정
  const shouldShowImageButton = () => {
    // 비디오 모델은 모두 시작 이미지/비디오 지원
    if (activeTab === 'video') {
      return true
    }
    // 이미지 모델은 참조 이미지 지원 모델만 이미지 버튼 표시
    const imageModelsWithReference = ['nano-banana', 'nano-banana-pro', 'google-imagen-3', 'seedean-v3', 'stable-diffusion']
    return imageModelsWithReference.includes(selectedModel)
  }

  // sora-2 모델인지 확인 (video-to-video 지원)
  const isSora2Model = () => {
    return selectedModel === 'sora-2'
  }

  const shouldShowEndImageButton = () => {
    // Google Veo 3.1 Fast 모델만 시작+끝 이미지 지원
    return activeTab === 'video' && selectedModel === 'veo3.1-fast'
  }

  const shouldShowReferenceButton = () => {
    // 비디오 모델은 참조 이미지 버튼 미지원 (시작 이미지만 지원)
    if (activeTab === 'video') {
      return false
    }
    // 이미지 모델 중 참조 이미지 지원 모델만 표시
    const imageModelsWithReference = ['nano-banana', 'nano-banana-pro', 'google-imagen-3', 'seedean-v3', 'stable-diffusion']
    return imageModelsWithReference.includes(selectedModel)
  }

  // Nano-Banana 모델인지 확인 (14개 참조 이미지 지원)
  const isNanoBananaModel = () => {
    return selectedModel === 'nano-banana' || selectedModel === 'nano-banana-pro'
  }

  // aspectRatio를 실제 비율로 변환
  const getAspectRatioValue = (ratio, item = null) => {
    if (ratio) {
      const ratios = {
        '1:1': 1,
        '4:3': 4 / 3,
        '16:9': 16 / 9,
        '9:16': 9 / 16,
        '3:4': 3 / 4,
        '21:9': 21 / 9,
        '9:21': 9 / 21,
      }
      if (ratios[ratio]) return ratios[ratio]
    }

    // ratio가 없거나 매핑되지 않은 경우, item의 width/height 사용
    if (item && item.width && item.height) {
      return item.width / item.height
    }

    // 기본값 16:9
    return 16 / 9
  }

  // 이미지 URL 처리 헬퍼 함수
  // S3 URL은 net::ERR_BLOCKED 에러가 발생할 수 있으므로 프록시 사용
  // 프록시를 통해 CORS 문제 및 브라우저 확장 프로그램 차단 문제 해결
  const getImageUrl = (url, isS3 = false) => {
    if (!url) return null

    // S3 URL인 경우 프록시 사용 (CORS 문제 해결)
    if (isS3 && (url.includes('amazonaws.com') || url.includes('s3.'))) {
      return `/api/generate/image-proxy?url=${encodeURIComponent(url)}`
    }

    // 외부 URL도 프록시 사용 (일관성 및 CORS 문제 해결)
    if (url.startsWith('http')) {
      try {
        const urlHost = new URL(url).hostname
        const currentHost = typeof window !== 'undefined' && window.location
          ? window.location.hostname
          : 'localhost'

        // 같은 도메인이 아니면 프록시 사용
        if (urlHost !== currentHost) {
          return `/api/generate/image-proxy?url=${encodeURIComponent(url)}`
        }
      } catch (e) {
        // URL 파싱 실패 시 원본 URL 사용
        console.warn('Failed to parse URL:', url, e)
      }
    }

    return url
  }

  // 비디오 URL 처리 함수 (원본 MP4 파일 URL 반환, HLS가 아닌 원본 파일)
  // preferMp4: true인 경우 HLS 파일을 제외하고 MP4 파일만 반환 (Sora 2 모델용)
  const getVideoUrl = (item, preferMp4 = false) => {
    if (!item) return null

    // Sora 2 모델용: MP4 파일만 반환 (HLS 제외)
    if (preferMp4) {
      // 1. 인코딩된 파일 URL (MP4)
      if (item.encodedFileUrl && !item.encodedFileUrl.includes('.m3u8')) {
        return item.encodedFileUrl
      }

      // 2. S3 원본 파일 URL (MP4)
      if (item.s3FileUrl && !item.s3FileUrl.includes('.m3u8')) {
        const isS3 = item.isS3 || item.s3FileUrl.includes('amazonaws.com') || item.s3FileUrl.includes('s3.')
        if (isS3 && (item.s3FileUrl.includes('amazonaws.com') || item.s3FileUrl.includes('s3.'))) {
          return `/api/generate/image-proxy?url=${encodeURIComponent(item.s3FileUrl)}`
        }
        return item.s3FileUrl
      }

      // 3. fileUrl이 HLS가 아닌 경우 (MP4)
      if (item.fileUrl && !item.fileUrl.includes('.m3u8')) {
        const isS3 = item.isS3 || item.fileUrl.includes('amazonaws.com') || item.fileUrl.includes('s3.')
        if (isS3 && (item.fileUrl.includes('amazonaws.com') || item.fileUrl.includes('s3.'))) {
          return `/api/generate/image-proxy?url=${encodeURIComponent(item.fileUrl)}`
        }
        return item.fileUrl
      }

      return null
    }

    // 일반 재생용: HLS 플레이리스트 URL 우선
    if (item.hlsPlaylistUrl) {
      return item.hlsPlaylistUrl
    }

    // 2. 인코딩된 파일 URL
    if (item.encodedFileUrl) {
      return item.encodedFileUrl
    }

    // 3. S3 원본 파일 URL
    if (item.s3FileUrl) {
      const isS3 = item.isS3 || item.s3FileUrl.includes('amazonaws.com') || item.s3FileUrl.includes('s3.')
      // S3 URL인 경우 프록시 사용 (CORS 문제 해결)
      if (isS3 && (item.s3FileUrl.includes('amazonaws.com') || item.s3FileUrl.includes('s3.'))) {
        return `/api/generate/image-proxy?url=${encodeURIComponent(item.s3FileUrl)}`
      }
      return item.s3FileUrl
    }

    // 4. 레거시 fileUrl
    const url = item.fileUrl
    if (!url) return null

    const isS3 = item.isS3 || url.includes('amazonaws.com') || url.includes('s3.')

    // S3 URL인 경우 프록시 사용 (CORS 문제 해결)
    if (isS3 && (url.includes('amazonaws.com') || url.includes('s3.'))) {
      return `/api/generate/image-proxy?url=${encodeURIComponent(url)}`
    }

    // 외부 URL도 프록시 사용 (일관성 및 CORS 문제 해결)
    if (url.startsWith('http')) {
      try {
        const urlHost = new URL(url).hostname
        const currentHost = typeof window !== 'undefined' && window.location
          ? window.location.hostname
          : 'localhost'

        // 같은 도메인이 아니면 프록시 사용
        if (urlHost !== currentHost) {
          return `/api/generate/image-proxy?url=${encodeURIComponent(url)}`
        }
      } catch (e) {
        // URL 파싱 실패 시 원본 URL 사용
        console.warn('Failed to parse URL:', url, e)
      }
    }

    return url
  }

  // 비디오 aspectRatio 가져오기
  const getVideoAspectRatio = (item) => {
    return getAspectRatioValue(item.aspectRatio, item)
  }

  const [activeTab, setActiveTab] = useState('image')
  const [galleryFilter, setGalleryFilter] = useState('all') // 갤러리 필터 (all, image, video)
  const [previousTabData, setPreviousTabData] = useState(null) // 이전 탭의 데이터 임시 저장
  const [prompt, setPrompt] = useState('')
  const [isTranslating, setIsTranslating] = useState(false)
  const pollingIntervalsRef = useRef(new Map()) // requestId -> { polling: intervalId, progress: intervalId }
  const isGeneratingRef = useRef(false) // 중복 요청 방지 플래그
  const [generatingJobId, setGeneratingJobId] = useState(null) // 현재 생성 중인 작업의 ID (deprecated, 호환성 유지)
  const [generatingProgress, setGeneratingProgress] = useState(0) // 생성 진행률 (0-100) (deprecated, 호환성 유지)
  const [generatingCards, setGeneratingCards] = useState([]) // 생성 중인 카드 정보 배열
  const [uploadedImage, setUploadedImage] = useState(null)
  const [uploadedVideo, setUploadedVideo] = useState(null) // 업로드된 비디오 URL (sora-2용)
  const [endImage, setEndImage] = useState(null) // 마지막 이미지 (비디오 생성용)
  const [referenceImage, setReferenceImage] = useState(null) // 단일 참조 이미지 (일반 모델용)
  const [referenceImages, setReferenceImages] = useState(Array(10).fill(null)) // 참조 이미지 배열 (Nano-Banana 모델용, 최대 10개)
  const [selectedModel, setSelectedModel] = useState('nano-banana')
  const [aspectRatio, setAspectRatio] = useState('16:9')
  const [selectedImage, setSelectedImage] = useState(null)
  const [showImageDialog, setShowImageDialog] = useState(false)
  const [filter, setFilter] = useState('all')

  // 다이얼로그가 열릴 때 배경 스크롤 방지
  useEffect(() => {
    if (showImageDialog) {
      // 배경 스크롤 방지 (body와 html 모두 적용, !important 사용)
      const originalBodyOverflow = document.body.style.overflow
      const originalHtmlOverflow = document.documentElement.style.overflow

      document.body.style.setProperty('overflow', 'hidden', 'important')
      document.documentElement.style.setProperty('overflow', 'hidden', 'important')

      return () => {
        document.body.style.overflow = originalBodyOverflow
        document.documentElement.style.overflow = originalHtmlOverflow
      }
    }
  }, [showImageDialog])
  const [showOptions, setShowOptions] = useState(false)
  const [showHistory, setShowHistory] = useState(false)
  const [historyType, setHistoryType] = useState('main')
  const [showCameraPreset, setShowCameraPreset] = useState(false)
  const [showLightingPreset, setShowLightingPreset] = useState(false)
  const [showActionPreset, setShowActionPreset] = useState(false)
  const [cameraPreset, setCameraPreset] = useState(null)
  const [lightingPreset, setLightingPreset] = useState(null)
  const [actionPreset, setActionPreset] = useState(null)
  const [hailuoOptions, setHailuoOptions] = useState({
    quality: null,
    resolution: null,
    duration: null
  })
  const [draggedItem, setDraggedItem] = useState(null) // 드래그 중인 아이템
  const [dragOverTarget, setDragOverTarget] = useState(null) // 드롭 대상 ('main' | 'reference' | 'reference-{index}' | null)

  // localStorage에서 프리셋 불러오기
  useEffect(() => {
    try {
      const savedCameraPreset = localStorage.getItem('nano-banana-camera-preset')
      const savedLightingPreset = localStorage.getItem('nano-banana-lighting-preset')
      const savedActionPreset = localStorage.getItem('nano-banana-action-preset')

      if (savedCameraPreset) {
        setCameraPreset(JSON.parse(savedCameraPreset))
      }
      if (savedLightingPreset) {
        setLightingPreset(JSON.parse(savedLightingPreset))
      }
      if (savedActionPreset) {
        setActionPreset(JSON.parse(savedActionPreset))
      }
    } catch (error) {
      console.error('Failed to load presets from localStorage:', error)
    }
  }, [])

  // 프리셋 변경 시 localStorage에 저장
  useEffect(() => {
    try {
      if (cameraPreset) {
        localStorage.setItem('nano-banana-camera-preset', JSON.stringify(cameraPreset))
      } else {
        localStorage.removeItem('nano-banana-camera-preset')
      }
    } catch (error) {
      console.error('Failed to save camera preset:', error)
    }
  }, [cameraPreset])

  useEffect(() => {
    try {
      if (lightingPreset) {
        localStorage.setItem('nano-banana-lighting-preset', JSON.stringify(lightingPreset))
      } else {
        localStorage.removeItem('nano-banana-lighting-preset')
      }
    } catch (error) {
      console.error('Failed to save lighting preset:', error)
    }
  }, [lightingPreset])

  useEffect(() => {
    try {
      if (actionPreset) {
        localStorage.setItem('nano-banana-action-preset', JSON.stringify(actionPreset))
      } else {
        localStorage.removeItem('nano-banana-action-preset')
      }
    } catch (error) {
      console.error('Failed to save action preset:', error)
    }
  }, [actionPreset])
  const [viewMode, setViewMode] = useState('grid') // 'grid' or 'list'
  const [scrollY, setScrollY] = useState(0)
  const [lastScrollY, setLastScrollY] = useState(0)
  const [isScrollingDown, setIsScrollingDown] = useState(false)
  const [headerOffsetTop, setHeaderOffsetTop] = useState(0)
  const [showScrollTop, setShowScrollTop] = useState(false)
  const HEADER_HEIGHT = 0 // 전역 헤더가 고정되지 않으므로 오프셋 제거
  const masonryBreakpoints = {
    default: 4,
    1280: 4,
    1024: 3,
    768: 2,
    0: 2,
  }

  // 샘플 이미지를 가져오는 React Query 코드.
  // useQuery는 react-query에서 제공하는 훅(hook)으로, 
  // 서버 데이터 또는 비동기 데이터를 캐싱하면서 상태 관리에 활용.
  // 여기서 data는 비구조화 할당(destructuring)으로 받아옵니다.
  // queryKey: 캐시와 refetch를 위한 고유 키(여기선 samples와 activeTab값 사용).
  // queryFn: 데이터를 실제로 가져오는 함수(비동기 함수).
  // staleTime: 데이터가 신선하다고 간주되는 시간(ms) (여기선 5분).
  // placeholderData: 데이터를 불러오기 전 또는 쿼리가 재요청될 때 이전 데이터를 유지합니다.
  // (Note: 샘플 이미지를 위한 useQuery를 비활성화. enabled: false로 하면 자동 실행 안 됨)
  const { data: sampleImages } = useQuery({
    queryKey: ['samples', activeTab],
    queryFn: async () => {
      const sampleSizes = [
        { width: 400, height: 300 },
        { width: 360, height: 540 },
        { width: 400, height: 600 },
        { width: 420, height: 280 },
        { width: 320, height: 500 },
      ]
      return Array.from({ length: 30 }, (_, i) => {
        const size = sampleSizes[i % sampleSizes.length]
        return {
          id: i,
          url: `https://picsum.photos/${size.width}/${size.height}?random=${i}`,
          prompt: t('gallery.sample-image'),
          model: t('gallery.sample'),
          isVideo: i % 5 === 0,
        }
      })
    },
    staleTime: 5 * 60 * 1000,
    placeholderData: (previousData) => previousData,
    enabled: false, // 자동 실행 방지 (명시적으로 refetch 등 필요)
  })

  // 헤더 원래 위치 저장
  useEffect(() => {
    const updateHeaderPosition = () => {
      const headerElement = document.querySelector('[data-gallery-header]')
      if (headerElement) {
        const rect = headerElement.getBoundingClientRect()
        setHeaderOffsetTop(rect.top + window.scrollY)
      }
    }

    updateHeaderPosition()
    window.addEventListener('resize', updateHeaderPosition)
    return () => window.removeEventListener('resize', updateHeaderPosition)
  }, [])

  // 스크롤 위치 및 방향 추적
  useEffect(() => {
    const handleScroll = () => {
      const currentScrollY = window.scrollY
      setScrollY(currentScrollY)
      setShowScrollTop(currentScrollY > 300)

      // 스크롤 방향 감지 (작은 변화는 무시)
      if (Math.abs(currentScrollY - lastScrollY) > 5) {
        if (currentScrollY > lastScrollY) {
          setIsScrollingDown(true)
        } else if (currentScrollY < lastScrollY) {
          setIsScrollingDown(false)
        }
      }

      setLastScrollY(currentScrollY)
    }

    window.addEventListener('scroll', handleScroll, { passive: true })
    return () => window.removeEventListener('scroll', handleScroll)
  }, [lastScrollY])

  // 스크롤 투 탑
  const scrollToTop = () => {
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  // 언마운트 시 모든 폴링 타이머 정리
  useEffect(() => {
    return () => {
      pollingIntervalsRef.current.forEach((intervals) => {
        if (intervals.polling) clearInterval(intervals.polling)
        if (intervals.progress) clearInterval(intervals.progress)
      })
      pollingIntervalsRef.current.clear()
    }
  }, [])

  // 에셋 목록 - 무한스크롤
  const {
    data: assetsPages,
    fetchNextPage: fetchNextAssetsPage,
    hasNextPage: hasMoreAssets,
    isFetchingNextPage: isFetchingNextAssets,
    refetch: refetchAssetsPages,
    isLoading: isLoadingAssets,
  } = useInfiniteQuery({
    queryKey: ['assets-paged', user?.id, user?.email, filter, galleryFilter], // user 정보를 queryKey에 포함하여 사용자별 캐시 분리
    queryFn: async ({ pageParam = 0 }) => {
      if (!isAuthenticated || !user) {
        console.log('[AIGenerationPage] 인증되지 않음 또는 사용자 정보 없음, 빈 배열 반환', { isAuthenticated, user: user?.email })
        return { content: [], last: true }
      }
      // 현재 로그인한 사용자 정보 확인
      console.log('[AIGenerationPage] 현재 로그인한 사용자:', user?.email, 'userId:', user?.id)

      const params = new URLSearchParams()
      if (filter === 'favorite') params.append('favorite', 'true')
      // galleryFilter가 'all'이면 mode 파라미터 생략 (전체 조회)
      if (galleryFilter !== 'all') params.append('mode', galleryFilter)
      params.append('page', pageParam)
      params.append('size', 20)
      const url = `/assets/paged?${params.toString()}`
      console.log('[AIGenerationPage] API 호출:', url, '사용자:', user?.email, 'userId:', user?.id)
      try {
        const res = await api.get(url)
        console.log('[AIGenerationPage] API 응답 전체:', res.data)
        console.log('[AIGenerationPage] API 응답 요약:', {
          totalElements: res.data?.totalElements,
          contentLength: res.data?.content?.length,
          last: res.data?.last,
          number: res.data?.number,
          firstItemUserId: res.data?.content?.[0]?.user?.id,
          firstItemUserEmail: res.data?.content?.[0]?.user?.email,
          firstItemId: res.data?.content?.[0]?.id,
          firstItemMode: res.data?.content?.[0]?.mode
        })
        if (!res.data || !res.data.content) {
          console.warn('[AIGenerationPage] API 응답에 content가 없습니다:', res.data)
        }
        if (res.data?.content?.length === 0) {
          console.warn('[AIGenerationPage] API 응답 content가 비어있습니다. totalElements:', res.data?.totalElements)
        }
        return res.data
      } catch (error) {
        console.error('[AIGenerationPage] API 에러:', error)
        console.error('[AIGenerationPage] 에러 상세:', {
          status: error.response?.status,
          statusText: error.response?.statusText,
          data: error.response?.data,
          message: error.message,
          config: {
            url: error.config?.url,
            method: error.config?.method,
            headers: error.config?.headers
          }
        })
        // 에러가 발생해도 빈 응답 반환 (UI 깨짐 방지)
        return { content: [], last: true, totalElements: 0 }
      }
    },
    getNextPageParam: (lastPage) => {
      if (!lastPage) return undefined
      return lastPage.last ? undefined : (lastPage.number ?? 0) + 1
    },
    enabled: isAuthenticated && !!user, // user 정보가 있을 때만 실행
    staleTime: 5 * 60 * 1000, // 5분간 캐시 유지
    placeholderData: (previousData) => previousData, // 이전 데이터 유지 (탭 전환 시 깜빡임 방지)
  })

  // 모델 목록
  const { data: models } = useQuery({
    queryKey: ['models', activeTab],
    queryFn: async () => {
      const res = await api.get(`/models?mode=${activeTab}`)
      return res.data
    },
    staleTime: 5 * 60 * 1000, // 5분간 캐시 유지
    placeholderData: (previousData) => previousData, // 이전 데이터 유지
  })

  // S3 파일 목록 조회 (galleryFilter에 따라 조회)
  const { data: s3Files } = useQuery({
    queryKey: ['s3-files', galleryFilter],
    queryFn: async () => {
      // API 호출 비활성화됨
      return { files: [] }
      /*
      if (!isAuthenticated) return { files: [] }
      const mode = galleryFilter === 'all' ? undefined : galleryFilter
      const url = mode ? `/assets/s3-list?mode=${mode}` : '/assets/s3-list'
      const res = await api.get(url)
      return res.data
      */
    },
    enabled: false, // S3 파일 목록 직접 조회 비활성화 (DB 정보만 사용)
    staleTime: 5 * 60 * 1000, // 5분간 캐시 유지
    placeholderData: (previousData) => previousData, // 이전 데이터 유지
  })

  // 생성 요청
  const generateMutation = useMutation({
    mutationFn: async (data) => {
      const res = await api.post('/generate', data)
      return res.data
    },
    onSuccess: (resp, variables) => {
      // 요청 완료 플래그 해제
      isGeneratingRef.current = false

      toast.success(t('toast.generation-started'))
      const currentPrompt = prompt
      setPrompt('')

      // 이미지 초기화: 전송된 이미지들을 비워서 다음 생성 준비
      setUploadedImage(null)
      setUploadedVideo(null)
      setEndImage(null)
      setReferenceImage(null)
      setReferenceImages(Array(10).fill(null))
      console.log('✅ 이미지 초기화 완료: 시작이미지, 끝이미지, 참조이미지 모두 비워짐')

      // Job 상태 폴링 (2초 간격)
      if (resp?.requestId) {
        // 임시 카드를 실제 requestId로 업데이트
        const cardId = `generating-${resp.requestId}`
        const requestId = resp.requestId

        // 배열에서 임시 카드를 찾아서 업데이트 (가장 최근에 추가된 pending 카드)
        setGeneratingCards(prev => {
          const updated = [...prev]
          // 가장 최근의 pending 카드를 찾아서 업데이트
          for (let i = updated.length - 1; i >= 0; i--) {
            if (updated[i].isPending && updated[i].jobId === null) {
              updated[i] = {
                ...updated[i],
                id: cardId,
                jobId: requestId,
                prompt: currentPrompt,
                model: variables.model || selectedModel,
                aspectRatio: variables.aspectRatio || aspectRatio,
                progress: 5, // 초기 진행률 5%
                isPending: false, // API 호출 완료
              }
              break
            }
          }
          return updated
        })

        // 프론트엔드에서만 진행률 처리
        // Replicate 생성: 0-70%, S3 저장: 70-100%
        // 모드에 따라 다른 속도 적용
        const isVideo = activeTab === 'video'
        // Replicate 생성 단계: 0-70%까지 진행
        const replicateProgressSpeed = isVideo ? 1.4 : 6.3 // 비디오: 1초마다 1.4%, 이미지: 1초마다 6.3% (70%까지)
        const progressInterval = setInterval(() => {
          setGeneratingCards(prev => prev.map(card => {
            if (card.jobId === requestId && !card.completed) {
              // Replicate 생성 단계: 0-70%까지 진행
              const newProgress = Math.min(card.progress + replicateProgressSpeed, 70)
              return { ...card, progress: newProgress }
            }
            return card
          }))
        }, 1000) // 1초마다 업데이트

        // 타임아웃 설정 (10분)
        const startTime = Date.now()
        const TIMEOUT_MS = 10 * 60 * 1000 // 10분

        // HLS 변환 확인을 위한 변수
        let hlsCheckCount = 0
        const MAX_HLS_CHECKS = 15 // 최대 30초 (2초 * 15)

        const id = setInterval(async () => {
          try {
            // 타임아웃 체크
            if (Date.now() - startTime > TIMEOUT_MS) {
              clearInterval(id)
              if (progressInterval) {
                clearInterval(progressInterval)
              }
              pollingIntervalsRef.current.delete(requestId)

              const timeoutMessage = '생성 시간이 초과되었습니다. (10분)'
              setGeneratingCards(prev => prev.map(card =>
                card.jobId === requestId
                  ? { ...card, error: timeoutMessage, completed: false }
                  : card
              ))

              // 타임아웃된 Job 삭제 (DB 정리)
              try {
                await api.delete(`/jobs/${requestId}`)
                console.log(`Timeout job deleted: ${requestId}`)
              } catch (error) {
                console.error('Failed to delete timeout job:', error)
              }

              // 3초 후 카드 제거
              setTimeout(() => {
                setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
              }, 3000)

              toast.error(timeoutMessage)
              return
            }

            const statusRes = await api.get(`/jobs/${requestId}`)
            const status = statusRes.data?.status
            const assetId = statusRes.data?.assetId

            // 백엔드 진행률은 무시하고 상태만 확인

            if (status === 'completed') {
              clearInterval(id)
              if (progressInterval) {
                clearInterval(progressInterval) // Replicate 생성 프로그레스 시뮬레이션 중지
              }
              pollingIntervalsRef.current.delete(requestId)

              // Replicate 생성 완료 (70%), 이제 S3 저장 단계 (70-100%)
              setGeneratingCards(prev => prev.map(card =>
                card.jobId === requestId ? { ...card, progress: 70 } : card
              ))

              // S3 저장 진행률 시뮬레이션 (70-100%)
              const s3ProgressInterval = setInterval(() => {
                setGeneratingCards(prev => {
                  const updated = prev.map(card => {
                    if (card.jobId === requestId && !card.completed) {
                      const newProgress = Math.min(card.progress + 10, 100) // 0.2초마다 10%씩 증가
                      if (newProgress >= 100) {
                        clearInterval(s3ProgressInterval)
                      }
                      return { ...card, progress: newProgress }
                    }
                    return card
                  })
                  return updated
                })
              }, 200) // 0.2초마다 업데이트 (총 0.6초 동안 70-100%)

              // S3 저장 완료 후 처리
              setTimeout(async () => {
                clearInterval(s3ProgressInterval)

                // 완료된 이미지/비디오 URL 가져오기
                let imageUrl = statusRes.data?.fileUrl || statusRes.data?.resultUrl || statusRes.data?.url || null

                // 비디오인 경우 HLS 변환 완료 확인
                if (isVideo && assetId) {
                  try {
                    // Asset 조회하여 HLS URL 확인
                    const assetRes = await api.get(`/assets/${assetId}`)
                    const asset = assetRes.data

                    if (asset && asset.hlsPlaylistUrl) {
                      // HLS 변환 완료
                      imageUrl = asset.hlsPlaylistUrl
                      console.log(`HLS 변환 완료: ${requestId}, HLS URL: ${imageUrl}`)
                      // HLS URL로 카드 업데이트 및 완료 처리
                      setGeneratingCards(prev => prev.map(card =>
                        card.jobId === requestId
                          ? { ...card, progress: 100, imageUrl: imageUrl, completed: true, hlsUrl: imageUrl }
                          : card
                      ))
                      // 즉시 목록 갱신 (전체화면에서 최신 데이터를 보여주기 위함)
                      queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
                      queryClient.invalidateQueries({ queryKey: ['s3-files'] })
                      // 2초 후 카드 제거
                      setTimeout(() => {
                        setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                      }, 2000)
                      toast.success(t('toast.generation-completed'))
                      return // HLS 확인 완료, 함수 종료
                    } else {
                      // HLS 변환이 아직 완료되지 않음 - 재확인
                      console.log(`HLS 변환 대기 중: ${requestId}, AssetId: ${assetId}`)
                      const checkHLS = async () => {
                        try {
                          const checkRes = await api.get(`/assets/${assetId}`)
                          const checkAsset = checkRes.data

                          if (checkAsset && checkAsset.hlsPlaylistUrl) {
                            // HLS 변환 완료
                            setGeneratingCards(prev => prev.map(card =>
                              card.jobId === requestId
                                ? { ...card, progress: 100, imageUrl: checkAsset.hlsPlaylistUrl, completed: true, hlsUrl: checkAsset.hlsPlaylistUrl }
                                : card
                            ))
                            console.log(`HLS 변환 완료 (재확인): ${requestId}, HLS URL: ${checkAsset.hlsPlaylistUrl}`)
                            return true
                          }
                          return false
                        } catch (e) {
                          console.error('HLS 확인 중 오류:', e)
                          return false
                        }
                      }

                      // 최대 30초간 2초마다 HLS 변환 확인
                      let checkCount = 0
                      const hlsCheckInterval = setInterval(async () => {
                        checkCount++
                        const hlsReady = await checkHLS()
                        if (hlsReady || checkCount >= MAX_HLS_CHECKS) {
                          clearInterval(hlsCheckInterval)
                          if (!hlsReady) {
                            // HLS 변환 타임아웃 - MP4 URL 사용
                            console.warn(`HLS 변환 타임아웃: ${requestId}, MP4 URL 사용`)
                            imageUrl = statusRes.data?.fileUrl || statusRes.data?.resultUrl || statusRes.data?.url || null
                            setGeneratingCards(prev => prev.map(card =>
                              card.jobId === requestId
                                ? { ...card, progress: 100, imageUrl: imageUrl, completed: true }
                                : card
                            ))
                          }
                          // 즉시 목록 갱신 (전체화면에서 최신 데이터를 보여주기 위함)
                          queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
                          queryClient.invalidateQueries({ queryKey: ['s3-files'] })
                          // 2초 후 카드 제거
                          setTimeout(() => {
                            setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                          }, 2000)
                          toast.success(t('toast.generation-completed'))
                        }
                      }, 2000)
                    }
                  } catch (e) {
                    console.error('Asset 조회 중 오류:', e)
                    // Asset 조회 실패 시 기존 URL 사용
                  }
                }

                // 생성 카드에 이미지/비디오 표시
                // 비디오이고 HLS 확인이 필요한 경우는 위에서 처리됨
                if (imageUrl && (!isVideo || !assetId)) {
                  setGeneratingCards(prev => prev.map(card =>
                    card.jobId === requestId
                      ? { ...card, progress: 100, imageUrl: imageUrl, completed: true }
                      : card
                  ))

                  // 즉시 목록 갱신 (전체화면에서 최신 데이터를 보여주기 위함)
                  queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
                  queryClient.invalidateQueries({ queryKey: ['s3-files'] }) // S3 파일 목록 캐시도 무효화
                  // 2초 후 카드 제거
                  setTimeout(() => {
                    setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                  }, 2000)
                  toast.success(t('toast.generation-completed'))
                } else if (!imageUrl) {
                  // 이미지 URL이 없으면 즉시 목록 갱신 및 카드 제거
                  setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                  queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
                  queryClient.invalidateQueries({ queryKey: ['s3-files'] }) // S3 파일 목록 캐시도 무효화
                  toast.success(t('toast.generation-completed'))
                }
                // 비디오이고 assetId가 있는 경우는 HLS 확인 로직에서 처리됨
              }, 600) // S3 저장 시뮬레이션 시간 (0.6초)
            } else if (status === 'failed') {
              clearInterval(id)
              if (progressInterval) {
                clearInterval(progressInterval) // 프로그레스 시뮬레이션 중지
              }
              pollingIntervalsRef.current.delete(requestId)

              // 에러 상태로 카드 업데이트
              const errorMessage = statusRes.data?.errorMessage || t('toast.generation-failed')
              setGeneratingCards(prev => prev.map(card =>
                card.jobId === requestId
                  ? { ...card, error: errorMessage, completed: false }
                  : card
              ))

              // 생성 실패한 Job 삭제 (DB 정리)
              try {
                await api.delete(`/jobs/${requestId}`)
                console.log(`Failed job deleted: ${requestId}`)
              } catch (error) {
                console.error('Failed to delete job:', error)
                // Job 삭제 실패해도 카드는 제거 (사용자 경험 우선)
              }

              // 3초 후 카드 제거
              setTimeout(() => {
                setGeneratingCards(prev => prev.filter(card => card.jobId !== requestId))
                queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
              }, 3000)

              toast.error(errorMessage)
            }
          } catch (e) {
            // 일시적 오류는 무시하고 다음 폴링
            console.error('Polling error:', e)
          }
        }, 2000)

        // Interval을 Map에 저장
        pollingIntervalsRef.current.set(requestId, { polling: id, progress: progressInterval })
      } else {
        // 구버전 호환: 곧바로 목록 갱신
        queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
        queryClient.invalidateQueries({ queryKey: ['s3-files'] }) // S3 파일 목록 캐시도 무효화
      }
    },
    onError: (error) => {
      // 요청 완료 플래그 해제
      isGeneratingRef.current = false

      // 에러 상세 정보 로깅
      console.error('=== 생성 요청 에러 ===')
      console.error('Error:', error)
      console.error('Error response:', error.response)
      console.error('Error response data:', error.response?.data)
      console.error('Error message:', error.message)
      console.error('Error stack:', error.stack)

      // 백엔드에서 보낸 에러 메시지 표시
      const errorMessage = error.response?.data?.message ||
        error.response?.data?.error ||
        error.message ||
        t('toast.generation-failed')

      toast.error(`생성 실패: ${errorMessage}`)

      // 추가 에러 정보가 있으면 콘솔에 출력
      if (error.response?.data?.cause) {
        console.error('에러 원인:', error.response.data.cause)
      }
      if (error.response?.data?.errorType) {
        console.error('에러 타입:', error.response.data.errorType)
      }

      // 에러 발생 시 로딩 카드를 에러 상태로 업데이트하고 3초 후 제거
      // 가장 최근의 pending 카드를 찾아서 에러 상태로 업데이트
      setGeneratingCards(prev => {
        const updated = [...prev]
        for (let i = updated.length - 1; i >= 0; i--) {
          if (updated[i].isPending && updated[i].jobId === null) {
            updated[i] = {
              ...updated[i],
              error: errorMessage,
              isPending: false,
            }
            break
          }
        }
        return updated
      })

      // 3초 후 pending 카드 제거
      setTimeout(() => {
        setGeneratingCards(prev => prev.filter(card => !(card.isPending && card.jobId === null)))
      }, 3000)
    },
  })

  // 즐겨찾기 토글
  const favoriteMutation = useMutation({
    mutationFn: async (assetId) => {
      const res = await api.put(`/assets/${assetId}/favorite`)
      return res.data
    },
    onSuccess: () => {
      // 모든 사용자의 assets-paged 캐시 무효화 (user 정보가 포함된 쿼리 포함)
      queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
      queryClient.invalidateQueries({ queryKey: ['lounge-assets-paged'] })
    },
  })

  // 에셋 삭제
  const deleteMutation = useMutation({
    mutationFn: async (assetId) => {
      await api.delete(`/assets/${assetId}`)
    },
    onSuccess: () => {
      toast.success(t('toast.asset-deleted'))
      queryClient.invalidateQueries({ queryKey: ['assets-paged'] })
      queryClient.invalidateQueries({ queryKey: ['s3-files'] }) // S3 파일 목록 캐시도 무효화
    },
  })

  // 한글 프롬프트를 영어로 번역하는 함수
  const handleTranslatePrompt = async () => {
    if (!prompt.trim()) {
      toast.error('번역할 텍스트를 입력해주세요.')
      return
    }

    setIsTranslating(true)
    try {
      // AI 서비스의 번역 API 호출 (포트 8001)
      const response = await fetch('http://localhost:8001/translate', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ text: prompt }),
      })

      if (!response.ok) {
        const errorData = await response.json().catch(() => ({ detail: 'Unknown error' }))
        const errorMessage = errorData.detail || `HTTP ${response.status}: ${response.statusText}`
        console.error('Translation API error:', errorMessage)

        if (response.status === 0 || response.status >= 500) {
          toast.error('AI 서비스에 연결할 수 없습니다. AI 서비스가 실행 중인지 확인해주세요.')
        } else {
          toast.error(`번역 실패: ${errorMessage}`)
        }
        return
      }

      const data = await response.json()

      if (data.translated && data.translated !== prompt) {
        setPrompt(data.translated)
        toast.success(`번역 완료: "${data.original}" → "${data.translated}"`)
      } else if (data.translated === prompt) {
        toast.info('번역할 한글이 없거나 이미 영어입니다.')
      } else {
        toast.warning('번역 결과를 받지 못했습니다.')
      }
    } catch (error) {
      console.error('Translation error:', error)

      // 네트워크 에러인 경우
      if (error.name === 'TypeError' && error.message.includes('fetch')) {
        toast.error('AI 서비스에 연결할 수 없습니다. AI 서비스가 실행 중인지 확인해주세요. (포트 8001)')
      } else {
        toast.error(`번역 실패: ${error.message || '알 수 없는 오류'}`)
      }
    } finally {
      setIsTranslating(false)
    }
  }

  const handleGenerate = async () => {
    // 중복 요청 방지
    if (isGeneratingRef.current || generateMutation.isPending) {
      console.log('⚠️ 중복 요청 방지: 이미 생성 요청이 진행 중입니다.')
      return
    }

    // 인증 체크: 로그인하지 않은 경우 로그인 페이지로 리다이렉트
    if (!isAuthenticated) {
      toast.error('로그인이 필요합니다.')
      navigate('/login', { replace: true })
      return
    }

    if (!prompt.trim()) {
      toast.error(t('generation.prompt-placeholder'))
      return
    }

    // 요청 시작 플래그 설정
    isGeneratingRef.current = true

    // 프리셋 정보를 프롬프트에 추가
    let enhancedPrompt = prompt
    const presetParts = []

    // 카메라 프리셋 라벨 매핑
    const cameraLabels = {
      direction: {
        '좌상': '좌상', '상': '상', '우상': '우상', '좌': '좌', '정면': '정면',
        '우': '우', '좌하': '좌하', '하': '하', '우하': '우하', '후면': '후면', '우측': '우측', '좌측': '좌측'
      },
      focalLength: {
        '8mm': '8mm', '18mm': '18mm', '24mm': '24mm', '35mm': '35mm',
        '50mm': '50mm', '85mm': '85mm', '135mm': '135mm', '200mm': '200mm'
      },
      angle: {
        'fisheye': '버즈아이', 'overhead': '오버헤드', 'high': '하이앵글',
        'eye-level': '아이레벨', 'low': '로우앵글', 'worms-eye': '웜즈아이'
      },
      shotSize: {
        'long-shot': '롱샷', 'full-shot': '풀샷', 'knee-shot': '니샷',
        'medium-shot': '미디엄샷', 'bust-shot': '바스트샷', 'close-up': '클로즈업',
        '2x-close-up': '2x 클로즈업', 'macro': '매크로'
      }
    }

    // 조명 프리셋 라벨 매핑
    const lightingLabels = {
      weatherTime: {
        'morning-sun': '아침 햇살', 'noon-sun': '한낮 태양', 'golden-hour': '골든 아워',
        'rain': '비', 'cloudy': '흐림', 'snow': '눈'
      },
      colorTemperature: {
        '3200K': '3200K', '4000K': '4000K', '5600K': '5600K', '6500K': '6500K'
      },
      lightingType: {
        'spotlight': '스포트라이트', 'top-light': '탑 라이트', 'ambient': '환경광',
        'tungsten': '텅스텐', 'led': 'LED', 'color-light': '컬러 라이트'
      }
    }

    // 액션 프리셋 라벨 매핑
    const actionLabels = {
      expression: {
        'bright-smile': '밝은 미소', 'gentle-smile': '온화한 미소', 'neutral': '무표정',
        'sad': '슬픔', 'surprised': '놀람', 'angry': '화남', 'annoyed': '짜증',
        'excited': '흥분', 'worried': '걱정'
      },
      action: {
        'walking': '걷기', 'running': '달리기', 'sitting': '앉기', 'jumping': '점프',
        'phone': '핸드폰 보기', 'selfie': '셀카', 'laughing': '웃기', 'thinking': '생각하기'
      }
    }

    // 나노바나나 모델일 때만 프리셋 프롬프트 추가
    if (isNanoBananaModel()) {
      if (cameraPreset) {
        if (cameraPreset.direction) {
          const label = cameraLabels.direction[cameraPreset.direction] || cameraPreset.direction
          presetParts.push(`방향: ${label}`)
        }
        if (cameraPreset.focalLength) {
          const label = cameraLabels.focalLength[cameraPreset.focalLength] || cameraPreset.focalLength
          presetParts.push(`초점거리: ${label}`)
        }
        if (cameraPreset.angle) {
          const label = cameraLabels.angle[cameraPreset.angle] || cameraPreset.angle
          presetParts.push(`앵글: ${label}`)
        }
        if (cameraPreset.shotSize) {
          const label = cameraLabels.shotSize[cameraPreset.shotSize] || cameraPreset.shotSize
          presetParts.push(`샷사이즈: ${label}`)
        }
      }

      if (lightingPreset) {
        if (lightingPreset.weatherTime) {
          const label = lightingLabels.weatherTime[lightingPreset.weatherTime] || lightingPreset.weatherTime
          presetParts.push(`날씨/시간: ${label}`)
        }
        if (lightingPreset.colorTemperature) {
          const label = lightingLabels.colorTemperature[lightingPreset.colorTemperature] || lightingPreset.colorTemperature
          presetParts.push(`색온도: ${label}`)
        }
        if (lightingPreset.lightingType) {
          const label = lightingLabels.lightingType[lightingPreset.lightingType] || lightingPreset.lightingType
          presetParts.push(`조명타입: ${label}`)
        }
      }

      if (actionPreset) {
        if (actionPreset.expression) {
          const label = actionLabels.expression[actionPreset.expression] || actionPreset.expression
          presetParts.push(`표정: ${label}`)
        }
        if (actionPreset.action) {
          const label = actionLabels.action[actionPreset.action] || actionPreset.action
          presetParts.push(`액션: ${label}`)
        }
      }

      if (presetParts.length > 0) {
        enhancedPrompt = `${prompt}, ${presetParts.join(', ')}`
      }
    } else {
      // 나노바나나 모델이 아닐 때는 프리셋을 프롬프트에 추가하지 않음
      enhancedPrompt = prompt
    }

    // 프리셋 정보 로그 출력 (디버깅용)
    console.log('📸 프리셋 정보:', {
      cameraPreset,
      lightingPreset,
      actionPreset,
      presetParts,
      originalPrompt: prompt,
      enhancedPrompt
    })

    // Nano-Banana 모델의 경우 참조 이미지 배열 전달
    const referenceImageData = isNanoBananaModel()
      ? referenceImages.filter(img => img !== null) // null이 아닌 이미지만 필터링
      : referenceImage

    console.log('📤 이미지 데이터 준비:', {
      model: selectedModel,
      isNanoBanana: isNanoBananaModel(),
      hasUploadedImage: !!uploadedImage,
      referenceImageData: Array.isArray(referenceImageData)
        ? `배열 (${referenceImageData.length}개)`
        : (referenceImageData ? '단일 이미지' : '없음'),
      referenceImagesCount: isNanoBananaModel()
        ? referenceImages.filter(img => img !== null).length
        : (referenceImage ? 1 : 0)
    })

    // 생성 요청 전에 이미지/비디오 처리
    // sora-2 모델: 비디오 URL을 그대로 전송 (이미 서버에 업로드됨)
    // 기타 모델: 이미지를 base64로 변환
    let imageInput = null
    if (isSora2Model() && uploadedVideo) {
      // sora-2 모델: 비디오 URL을 그대로 전송
      imageInput = uploadedVideo
      console.log('🚀 sora-2 모델: 비디오 URL 전송:', imageInput)
    } else if (uploadedImage) {
      // 기타 모델: 이미지를 base64로 변환
      imageInput = await convertImageUrlToBase64(uploadedImage)
      console.log('🔄 시작 이미지를 base64로 변환 중...')
      console.log('✅ 시작 이미지 변환 완료')
    }

    const endImageBase64 = endImage ? await convertImageUrlToBase64(endImage) : null
    let referenceImageBase64 = null
    if (referenceImageData) {
      if (Array.isArray(referenceImageData)) {
        // 배열인 경우 각각 변환
        console.log(`🔄 참조 이미지 ${referenceImageData.length}개를 base64로 변환 중...`)
        referenceImageBase64 = await Promise.all(
          referenceImageData.map((img, index) => {
            console.log(`  - 참조 이미지 ${index + 1}/${referenceImageData.length} 변환 중...`)
            return convertImageUrlToBase64(img)
          })
        )
        console.log(`✅ 참조 이미지 ${referenceImageBase64.length}개 변환 완료`)
      } else {
        // 단일 이미지인 경우
        console.log('🔄 참조 이미지 1개를 base64로 변환 중...')
        referenceImageBase64 = await convertImageUrlToBase64(referenceImageData)
        console.log('✅ 참조 이미지 변환 완료')
      }
    }

    console.log('🚀 최종 생성 요청 데이터:', {
      mode: activeTab,
      model: selectedModel,
      hasImage: !!imageInput,
      imageType: imageInput ? (typeof imageInput) : 'null',
      imageLength: imageInput ? (typeof imageInput === 'string' ? imageInput.length : 'URL') : 0,
      hasReferenceImage: !!referenceImageBase64,
      referenceImageType: referenceImageBase64 ? (Array.isArray(referenceImageBase64) ? 'array' : typeof referenceImageBase64) : 'null',
      referenceImageCount: Array.isArray(referenceImageBase64)
        ? referenceImageBase64.length
        : (referenceImageBase64 ? 1 : 0),
      referenceImageArrayLengths: Array.isArray(referenceImageBase64)
        ? referenceImageBase64.map((img, idx) => ({ index: idx, length: img ? img.length : 0 }))
        : null,
      aspectRatio
    })

    // 나노바나나 모델에서 시작 이미지와 참조 이미지가 모두 있는지 확인
    if (isNanoBananaModel()) {
      console.log('🔍 나노바나나 모델 검증:', {
        hasStartImage: !!imageInput,
        hasReferenceImages: !!referenceImageBase64,
        referenceImageCount: Array.isArray(referenceImageBase64) ? referenceImageBase64.length : 0,
        totalImages: (imageInput ? 1 : 0) + (Array.isArray(referenceImageBase64) ? referenceImageBase64.length : (referenceImageBase64 ? 1 : 0))
      })
    }

    // API 호출 전에 즉시 로딩 카드 표시
    const tempCardId = `generating-temp-${Date.now()}`
    const tempCard = {
      id: tempCardId,
      jobId: null, // 아직 requestId를 받지 못함
      prompt: enhancedPrompt,
      model: selectedModel,
      aspectRatio: aspectRatio,
      progress: 5,
      isPending: true, // API 호출 대기 중임을 표시
      completed: false,
      error: null,
      imageUrl: null,
    }
    setGeneratingCards(prev => [...prev, tempCard])

    // Hailuo 모델 옵션 추가
    const requestData = {
      mode: activeTab,
      prompt: enhancedPrompt,
      model: selectedModel,
      image: imageInput, // 이미지(base64) 또는 비디오 URL
      endImage: endImageBase64, // 마지막 이미지 추가
      referenceImage: referenceImageBase64,
      aspectRatio,
    }

    // Hailuo 모델인 경우 옵션 추가
    if ((selectedModel === 'hailuo-2.3' || selectedModel === 'hailuo-2.3-fast') &&
      (hailuoOptions.quality || hailuoOptions.resolution || hailuoOptions.duration)) {
      if (hailuoOptions.quality) requestData.quality = hailuoOptions.quality
      if (hailuoOptions.resolution) requestData.resolution = hailuoOptions.resolution
      // duration 검증: hailuo 모델은 6초, 10초만 지원 (20초는 지원하지 않음)
      if (hailuoOptions.duration) {
        if (hailuoOptions.duration === 20) {
          toast.error('Hailuo 모델은 6초, 10초만 지원합니다. 10초로 설정합니다.')
          requestData.duration = 10
        } else {
          requestData.duration = hailuoOptions.duration
        }
      }
    }

    try {
      generateMutation.mutate(requestData)
    } catch (error) {
      console.error('생성 요청 중 에러 발생:', error)
      isGeneratingRef.current = false
    }
    // generateMutation.mutate는 비동기이므로 onSuccess/onError에서 플래그 해제
  }

  // URL을 절대 경로로 변환하는 헬퍼 함수 (화면 표시용)
  const getAbsoluteImageUrl = (url) => {
    if (!url) return null
    // 이미 절대 URL인 경우 (http:// 또는 https://로 시작)
    if (url.startsWith('http://') || url.startsWith('https://')) {
      return url
    }
    // base64 data URL인 경우 그대로 반환
    if (url.startsWith('data:image')) {
      return url
    }
    // 상대 경로인 경우 baseURL 추가
    const baseURL = import.meta.env.VITE_API_URL || 'http://localhost:8080/api'
    // /api/files/로 시작하는 경우 baseURL에서 /api 제거 후 추가
    if (url.startsWith('/api/')) {
      return baseURL.replace('/api', '') + url
    }
    // 그 외의 경우 baseURL + url
    return baseURL + (url.startsWith('/') ? url : '/' + url)
  }

  // 이미지 파일을 base64 data URL로 변환하는 헬퍼 함수
  const fileToBase64 = (file) => {
    return new Promise((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result)
      reader.onerror = reject
      reader.readAsDataURL(file)
    })
  }

  // 이미지에서 aspectRatio를 추출하는 헬퍼 함수
  const extractAspectRatioFromImage = (imageDataUrl) => {
    return new Promise((resolve) => {
      const img = new Image()
      img.onload = () => {
        const width = img.width
        const height = img.height
        const ratio = width / height

        // 표준 비율로 변환 (가장 가까운 비율 선택)
        const standardRatios = {
          '1:1': 1.0,
          '4:3': 4 / 3,
          '16:9': 16 / 9,
          '9:16': 9 / 16,
          '3:4': 3 / 4,
        }

        let closestRatio = '16:9'
        let minDiff = Infinity

        for (const [ratioStr, ratioValue] of Object.entries(standardRatios)) {
          const diff = Math.abs(ratio - ratioValue)
          if (diff < minDiff) {
            minDiff = diff
            closestRatio = ratioStr
          }
        }

        console.log(`이미지 크기: ${width}x${height}, 비율: ${ratio.toFixed(2)}, 추출된 aspectRatio: ${closestRatio}`)
        resolve(closestRatio)
      }
      img.onerror = () => {
        console.warn('이미지 로드 실패, 기본값 16:9 사용')
        resolve('16:9') // 기본값
      }
      img.src = imageDataUrl
    })
  }

  // 이미지 URL을 base64로 변환하는 헬퍼 함수 (생성 요청 전달용)
  const convertImageUrlToBase64 = async (imageUrl) => {
    if (!imageUrl) return null
    // 이미 base64 data URL인 경우 그대로 반환
    if (imageUrl.startsWith('data:image')) {
      return imageUrl
    }
    // URL인 경우 fetch로 가져와서 base64로 변환
    try {
      // 프록시 URL인 경우 원본 URL 추출
      let actualUrl = imageUrl
      if (imageUrl.startsWith('/api/generate/image-proxy?url=')) {
        actualUrl = decodeURIComponent(imageUrl.split('url=')[1])
      }

      // 실제 이미지 URL 가져오기 (프록시 사용)
      const fetchUrl = getImageUrl(actualUrl, actualUrl.includes('amazonaws.com') || actualUrl.includes('s3.'))

      console.log('Converting image URL to base64:', { original: imageUrl, actual: actualUrl, fetchUrl })

      const response = await fetch(fetchUrl)
      if (!response.ok) {
        throw new Error(`HTTP error! status: ${response.status}`)
      }

      const blob = await response.blob()
      if (blob.size === 0) {
        throw new Error('Empty blob received')
      }

      return new Promise((resolve, reject) => {
        const reader = new FileReader()
        reader.onload = () => {
          const base64DataUrl = reader.result
          // base64 data URL 형식 확인
          if (!base64DataUrl || typeof base64DataUrl !== 'string' || !base64DataUrl.startsWith('data:image')) {
            console.error('Invalid base64 data URL format:', base64DataUrl?.substring(0, 50))
            reject(new Error('Invalid base64 data URL format'))
            return
          }
          console.log('Image converted to base64 successfully, size:', base64DataUrl.length, 'characters')
          console.log('Base64 data URL preview:', base64DataUrl.substring(0, 50) + '...')
          resolve(base64DataUrl)
        }
        reader.onerror = (error) => {
          console.error('FileReader error:', error)
          reject(new Error('Failed to read image as base64'))
        }
        reader.readAsDataURL(blob)
      })
    } catch (error) {
      console.error('Failed to convert image URL to base64:', error, { imageUrl })
      throw error // 에러를 다시 throw하여 호출자가 처리할 수 있도록
    }
  }

  // 드래그 시작 핸들러
  const handleDragStart = (e, item) => {
    console.log('Drag start:', item)
    setIsDragging(true)
    setDraggedItem(item)
    e.dataTransfer.effectAllowed = 'move'
    e.dataTransfer.setData('text/plain', '') // 일부 브라우저에서 필요

    // 드래그 이미지 설정 (선택사항)
    if (item.fileUrl || item.thumbnailUrl) {
      const img = new Image()
      img.crossOrigin = 'anonymous' // CORS 문제 해결
      img.src = getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)
      img.onload = () => {
        try {
          const canvas = document.createElement('canvas')
          canvas.width = Math.min(img.width, 100)
          canvas.height = Math.min(img.height, 100)
          const ctx = canvas.getContext('2d')
          ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
          e.dataTransfer.setDragImage(canvas, canvas.width / 2, canvas.height / 2)
        } catch (error) {
          console.warn('Failed to set drag image:', error)
        }
      }
      img.onerror = () => {
        console.warn('Failed to load drag image')
      }
    }
  }

  // 드래그 종료 핸들러
  const handleDragEnd = (e) => {
    // 드래그가 성공적으로 완료되지 않은 경우 (드롭되지 않은 경우)
    if (draggedItem) {
      console.log('Drag end without drop')
    }
    // 약간의 지연 후 isDragging 해제 (클릭 이벤트와의 충돌 방지)
    setTimeout(() => {
      setIsDragging(false)
    }, 100)
    setDraggedItem(null)
    setDragOverTarget(null)
  }

  // 드롭 영역에 들어올 때
  const handleDragOver = (e, target) => {
    e.preventDefault()
    e.stopPropagation()
    e.dataTransfer.dropEffect = 'move'
    setDragOverTarget(target)
  }

  // 드롭 영역에서 나갈 때
  const handleDragLeave = (e) => {
    e.preventDefault()
    e.stopPropagation()
    // 자식 요소로 이동하는 경우는 무시
    if (!e.currentTarget.contains(e.relatedTarget)) {
      setDragOverTarget(null)
    }
  }

  // 드롭 핸들러
  const handleDrop = async (e, target) => {
    e.preventDefault()
    e.stopPropagation()
    // stopImmediatePropagation은 이벤트 객체에 메서드가 있을 때만 호출
    if (e.stopImmediatePropagation && typeof e.stopImmediatePropagation === 'function') {
      e.stopImmediatePropagation()
    }
    setDragOverTarget(null)

    // 파일 시스템에서 직접 드롭한 파일 처리 (sora-2용 비디오 파일)
    if (e.dataTransfer.files && e.dataTransfer.files.length > 0 && target === 'main' && isSora2Model()) {
      const file = e.dataTransfer.files[0]
      if (file.type.startsWith('video/') && file.name.toLowerCase().endsWith('.mp4')) {
        try {
          toast.loading('비디오를 업로드하는 중...', { id: 'drop-loading' })

          // FormData 생성
          const formData = new FormData()
          formData.append('file', file)
          formData.append('resourceType', 'video')
          formData.append('category', 'other')

          // 서버에 업로드
          const res = await api.post('/files/upload', formData, {
            headers: {
              'Content-Type': 'multipart/form-data',
            },
          })

          const videoUrl = res.data.fileUrl || res.data.url
          if (!videoUrl) {
            throw new Error('업로드된 비디오 URL을 받을 수 없습니다.')
          }

          // 절대 URL로 변환
          const absoluteUrl = getAbsoluteImageUrl(videoUrl)
          setUploadedVideo(absoluteUrl)
          setUploadedImage(null) // 이미지 초기화

          toast.success('비디오가 업로드되었습니다.', { id: 'drop-loading' })
          console.log('Video uploaded successfully:', absoluteUrl)
        } catch (error) {
          console.error('Video upload error:', error)
          toast.error(error.response?.data?.message || '비디오 업로드에 실패했습니다.', { id: 'drop-loading' })
        } finally {
          setIsDragging(false)
          setDraggedItem(null)
        }
        return
      }
    }

    if (!draggedItem) {
      console.warn('No dragged item found')
      return
    }

    console.log('Drop event:', { target, draggedItem })

    // Sora 2 모델에서 비디오 드롭 처리
    if (target === 'main' && isSora2Model() && (draggedItem.isVideo || draggedItem.mode === 'video')) {
      try {
        toast.loading('비디오를 불러오는 중...', { id: 'drop-loading' })

        // HLS 파일이 아닌 실제 비디오 파일 URL 찾기
        // Sora 2는 MP4 파일이 필요하므로 HLS 플레이리스트(.m3u8)는 사용하지 않음
        let videoUrl = null

        // 1. 인코딩된 파일 URL (MP4)
        if (draggedItem.encodedFileUrl) {
          videoUrl = draggedItem.encodedFileUrl
        }
        // 2. S3 원본 파일 URL (MP4)
        else if (draggedItem.s3FileUrl) {
          videoUrl = draggedItem.s3FileUrl
        }
        // 3. fileUrl이 HLS가 아닌 경우 (MP4)
        else if (draggedItem.fileUrl && !draggedItem.fileUrl.includes('.m3u8')) {
          videoUrl = draggedItem.fileUrl
        }
        // 4. hlsPlaylistUrl이 있으면 실제 MP4 URL 가져오기
        else if (draggedItem.hlsPlaylistUrl) {
          // getVideoUrl 함수를 사용하여 실제 MP4 URL 가져오기 (preferMp4=true)
          videoUrl = getVideoUrl(draggedItem, true)
        }

        if (!videoUrl) {
          toast.error('비디오 파일 URL을 찾을 수 없습니다. MP4 파일이 필요합니다.', { id: 'drop-loading' })
          return
        }

        // HLS 파일인 경우 경고
        if (videoUrl.includes('.m3u8')) {
          toast.error('HLS 파일은 지원되지 않습니다. MP4 파일을 사용해주세요.', { id: 'drop-loading' })
          return
        }

        console.log('Sora 2 - Video URL:', videoUrl)

        // 절대 URL로 변환
        const absoluteUrl = getAbsoluteImageUrl(videoUrl)
        setUploadedVideo(absoluteUrl)
        setUploadedImage(null) // 이미지 초기화

        toast.success('시작 비디오가 설정되었습니다.', { id: 'drop-loading' })
        console.log('Sora 2 video set successfully:', absoluteUrl)
      } catch (error) {
        console.error('Video drop error:', error)
        toast.error(`비디오 설정 중 오류가 발생했습니다: ${error.message}`, { id: 'drop-loading' })
      } finally {
        setIsDragging(false)
        setDraggedItem(null)
      }
      return
    }

    // 이미지 드롭 처리 (기존 로직)
    try {
      const imageUrl = draggedItem.fileUrl || draggedItem.thumbnailUrl || draggedItem.url
      if (!imageUrl) {
        console.error('No image URL found in dragged item:', draggedItem)
        toast.error('이미지 URL을 찾을 수 없습니다.', { id: 'drop-loading' })
        return
      }

      console.log('Drop - Original image URL:', imageUrl)
      console.log('Drop - Is S3:', draggedItem.isS3)

      // 로딩 시작
      toast.loading('이미지를 불러오는 중...', { id: 'drop-loading' })

      // 업로드와 동일하게 base64로 변환 (모바일 호환성)
      toast.loading('이미지를 변환하는 중...', { id: 'drop-loading' })
      const base64DataUrl = await convertImageUrlToBase64(imageUrl)

      if (!base64DataUrl) {
        toast.error('이미지를 변환할 수 없습니다.', { id: 'drop-loading' })
        return
      }

      console.log('Drop - Image converted to base64, size:', base64DataUrl.length, 'characters')
      console.log('Drop - Target:', target)

      if (target === 'main') {
        // 시작 이미지로 설정 (base64 사용)
        console.log('Setting uploadedImage to base64, length:', base64DataUrl.length)
        console.log('Base64 preview:', base64DataUrl.substring(0, 100) + '...')
        setUploadedImage(base64DataUrl)
        setUploadedVideo(null) // 비디오 초기화
        // 시작 이미지의 비율은 무시하고, 사용자가 선택한 aspectRatio를 우선 사용
        // aspectRatio 자동 추출 제거 (모든 모델에서)
        // 상태 업데이트 확인을 위한 짧은 지연
        setTimeout(() => {
          console.log('uploadedImage state should be updated now')
        }, 100)
        toast.success('시작 이미지가 설정되었습니다.', { id: 'drop-loading' })
      } else if (target === 'end') {
        // 마지막 이미지로 설정
        console.log('Setting endImage to base64, length:', base64DataUrl.length)
        setEndImage(base64DataUrl)
        toast.success('마지막 이미지가 설정되었습니다.', { id: 'drop-loading' })
      } else if (target.startsWith('reference-')) {
        // Nano-Banana 모델: 특정 인덱스에 참조 이미지 설정
        const index = parseInt(target.split('-')[1])
        if (isNaN(index) || index < 0 || index >= referenceImages.length) {
          toast.error('잘못된 참조 이미지 슬롯입니다.', { id: 'drop-loading' })
          return
        }
        console.log(`Setting referenceImages[${index}] to base64, length:`, base64DataUrl.length)
        const newReferenceImages = [...referenceImages]
        newReferenceImages[index] = base64DataUrl
        setReferenceImages(newReferenceImages)
        setTimeout(() => {
          console.log(`referenceImages[${index}] state should be updated now`)
        }, 100)
        toast.success(`참조 이미지 ${index + 1}번 슬롯에 설정되었습니다.`, { id: 'drop-loading' })
      } else if (target === 'reference') {
        // 일반 모델: 단일 참조 이미지 설정
        if (isNanoBananaModel()) {
          // Nano-Banana 모델인 경우 첫 번째 빈 슬롯에 추가
          const firstEmptyIndex = referenceImages.findIndex(img => img === null)
          if (firstEmptyIndex !== -1) {
            console.log(`Setting referenceImages[${firstEmptyIndex}] to base64, length:`, base64DataUrl.length)
            const newReferenceImages = [...referenceImages]
            newReferenceImages[firstEmptyIndex] = base64DataUrl
            setReferenceImages(newReferenceImages)
            setTimeout(() => {
              console.log(`referenceImages[${firstEmptyIndex}] state should be updated now`)
            }, 100)
            toast.success(`참조 이미지 ${firstEmptyIndex + 1}번 슬롯에 설정되었습니다.`, { id: 'drop-loading' })
          } else {
            // 모든 슬롯이 차있으면 첫 번째 슬롯에 교체
            console.log('Setting referenceImages[0] to base64, length:', base64DataUrl.length)
            const newReferenceImages = [...referenceImages]
            newReferenceImages[0] = base64DataUrl
            setReferenceImages(newReferenceImages)
            setTimeout(() => {
              console.log('referenceImages[0] state should be updated now')
            }, 100)
            toast.success('참조 이미지 1번 슬롯에 설정되었습니다.', { id: 'drop-loading' })
          }
        } else {
          console.log('Setting referenceImage to base64, length:', base64DataUrl.length)
          setReferenceImage(base64DataUrl)
          setTimeout(() => {
            console.log('referenceImage state should be updated now')
          }, 100)
          toast.success('참조 이미지가 설정되었습니다.', { id: 'drop-loading' })
        }
      }
    } catch (error) {
      console.error('Drop error:', error)
      toast.error(`이미지 설정 중 오류가 발생했습니다: ${error.message}`, { id: 'drop-loading' })
    } finally {
      setIsDragging(false)
      setDraggedItem(null)
    }
  }

  // 비디오 파일 업로드 핸들러 (sora-2용)
  const handleVideoUpload = async (e) => {
    const file = e.target.files[0]
    if (!file) return

    // MP4 파일만 허용
    if (!file.type.startsWith('video/') || !file.name.toLowerCase().endsWith('.mp4')) {
      toast.error('MP4 비디오 파일만 업로드할 수 있습니다.')
      return
    }

    try {
      toast.loading('비디오를 업로드하는 중...', { id: 'video-upload' })

      // FormData 생성
      const formData = new FormData()
      formData.append('file', file)
      formData.append('resourceType', 'video')
      formData.append('category', 'other')

      // 서버에 업로드
      const res = await api.post('/files/upload', formData, {
        headers: {
          'Content-Type': 'multipart/form-data',
        },
      })

      const videoUrl = res.data.fileUrl || res.data.url
      if (!videoUrl) {
        throw new Error('업로드된 비디오 URL을 받을 수 없습니다.')
      }

      // 절대 URL로 변환
      const absoluteUrl = getAbsoluteImageUrl(videoUrl)
      setUploadedVideo(absoluteUrl)
      setUploadedImage(null) // 이미지 초기화

      toast.success('비디오가 업로드되었습니다.', { id: 'video-upload' })
      console.log('Video uploaded successfully:', absoluteUrl)
    } catch (error) {
      console.error('Video upload error:', error)
      toast.error(error.response?.data?.message || '비디오 업로드에 실패했습니다.', { id: 'video-upload' })
    }
  }

  const handleImageUpload = async (e, type, index = null) => {
    const file = e.target.files[0]
    if (file) {
      const uploadToastId = `image-upload-${type}-${index || 'single'}`
      try {
        // 로딩 시작
        toast.loading('이미지를 불러오는 중...', { id: uploadToastId })

        // 이미지를 base64 data URL로 변환 (서버 저장 없이 메모리에만 저장)
        // 모바일 웹앱에서도 문제없이 작동하며, 여러 서버 인스턴스에서도 안전함
        toast.loading('이미지를 변환하는 중...', { id: uploadToastId })
        const base64DataUrl = await fileToBase64(file)
        console.log('Image converted to base64, size:', base64DataUrl.length, 'characters')

        if (type === 'main') {
          setUploadedImage(base64DataUrl)
          setUploadedVideo(null) // 비디오 초기화
          // 시작 이미지의 비율은 무시하고, 사용자가 선택한 aspectRatio를 우선 사용
          // aspectRatio 자동 추출 제거 (모든 모델에서)
        } else if (type === 'end') {
          setEndImage(base64DataUrl)
          console.log('마지막 이미지 설정 완료')
        } else if (type === 'reference' && index !== null) {
          // Nano-Banana 모델: 배열의 특정 인덱스에 이미지 저장
          const newReferenceImages = [...referenceImages]
          newReferenceImages[index] = base64DataUrl
          setReferenceImages(newReferenceImages)
        } else {
          // 일반 모델: 단일 참조 이미지
          setReferenceImage(base64DataUrl)
        }
        toast.success(t('toast.image-uploaded'), { id: uploadToastId })
      } catch (error) {
        console.error('Image upload error:', error)
        toast.error(t('toast.image-upload-failed'), { id: uploadToastId })
      }
    }
  }

  // 드래그 중인지 확인하는 상태
  const [isDragging, setIsDragging] = useState(false)

  const handleSampleClick = (image, e) => {
    // 드래그 중이면 클릭 이벤트 무시
    if (isDragging) {
      return
    }
    setSelectedImage(image)
    setShowImageDialog(true)
  }

  const handleUseImage = async () => {
    if (selectedImage) {
      const absoluteUrl = getAbsoluteImageUrl(selectedImage.url)
      // URL을 base64로 변환하여 aspectRatio 추출 가능하도록 함
      try {
        toast.loading('이미지를 불러오는 중...', { id: 'use-image-loading' })
        toast.loading('이미지를 변환하는 중...', { id: 'use-image-loading' })
        const base64DataUrl = await convertImageUrlToBase64(absoluteUrl)
        setUploadedImage(base64DataUrl)
        // 시작 이미지의 비율은 무시하고, 사용자가 선택한 aspectRatio를 우선 사용
        // aspectRatio 자동 추출 제거 (모든 모델에서)
        setPrompt(selectedImage.prompt)
        setShowImageDialog(false)
        toast.success(t('toast.image-applied'), { id: 'use-image-loading' })
      } catch (error) {
        console.error('이미지 변환 실패, URL 사용:', error)
        setUploadedImage(absoluteUrl)
        setPrompt(selectedImage.prompt)
        setShowImageDialog(false)
        toast.success(t('toast.image-applied'), { id: 'use-image-loading' })
      }
    }
  }

  // Nano-Banana Pro로 고품질 재생성
  const handleUpscaleWithPro = () => {
    if (selectedImage) {
      const imageUrl = selectedImage.fileUrl || selectedImage.url
      setReferenceImage(imageUrl)
      setPrompt(selectedImage.prompt || prompt)
      setSelectedModel('nano-banana-pro')
      setShowImageDialog(false)
      toast.success('Nano-Banana Pro로 고품질 재생성 준비 완료! 생성 버튼을 눌러주세요.')
    }
  }

  const handleCopyPrompt = () => {
    if (selectedImage?.prompt) {
      navigator.clipboard.writeText(selectedImage.prompt)
      toast.success(t('toast.prompt-copied'))
    }
  }

  // 파일 다운로드 함수 (저장 위치 선택 가능)
  const handleDownload = async (item) => {
    // 중복 실행 방지
    if (handleDownload.downloading) {
      console.log('Download already in progress, skipping...')
      return
    }
    handleDownload.downloading = true

    try {
      const fileUrl = item.fileUrl || item.url
      if (!fileUrl) {
        toast.error('다운로드할 파일이 없습니다.')
        return
      }

      // 이미지 프록시 URL인 경우 원본 URL 추출
      let actualUrl = fileUrl
      if (fileUrl.startsWith('/api/generate/image-proxy?url=')) {
        actualUrl = decodeURIComponent(fileUrl.split('url=')[1])
      }

      // 파일 확장자 추출
      const urlParts = actualUrl.split('.')
      const extension = urlParts[urlParts.length - 1].split('?')[0] || (item.isVideo ? 'mp4' : 'jpg')
      const fileType = item.isVideo || item.mode === 'video' ? 'video' : 'image'
      const fileName = `${fileType}-${item.id || Date.now()}.${extension}`

      // Cursor 내부 브라우저 감지 (Electron 기반)
      const isCursorBrowser = navigator.userAgent.includes('Electron') ||
        navigator.userAgent.includes('Cursor') ||
        (window.navigator.userAgentData && window.navigator.userAgentData.brands?.some(brand => brand.brand.includes('Cursor')))

      // 파일 가져오기 (공통 로직)
      let fetchUrl = actualUrl
      // S3 URL은 JavaScript fetch()에서 CORS 문제가 발생할 수 있으므로 프록시 사용
      const isS3Url = actualUrl.includes('amazonaws.com') || actualUrl.includes('s3.')

      // 외부 URL인 경우 프록시 사용 (S3 URL 포함)
      if (actualUrl.startsWith('http')) {
        try {
          // window.location이 없는 경우(SSR 등)를 대비한 안전한 처리
          let currentHost = 'localhost'
          if (typeof window !== 'undefined' && window.location) {
            currentHost = window.location.hostname || 'localhost'
          }

          const urlHost = new URL(actualUrl).hostname
          // 같은 도메인이 아니거나 S3 URL인 경우 프록시 사용
          // S3 URL은 <img>/<video> 태그에서는 직접 사용 가능하지만, fetch()에서는 CORS 문제 발생
          if (urlHost !== currentHost || isS3Url) {
            fetchUrl = `/api/generate/image-proxy?url=${encodeURIComponent(actualUrl)}`
          }
        } catch (e) {
          // URL 파싱 실패 시 원본 URL 사용
          console.warn('Failed to parse URL:', actualUrl, e)
        }
      } else if (actualUrl.startsWith('/')) {
        fetchUrl = actualUrl
      }

      toast.loading('파일을 다운로드하는 중...', { id: 'download-toast' })

      const response = await fetch(fetchUrl)
      if (!response.ok) {
        throw new Error(`파일을 가져올 수 없습니다. (${response.status})`)
      }

      // Content-Length 확인
      const contentLength = response.headers.get('content-length')
      if (contentLength && parseInt(contentLength) === 0) {
        throw new Error('파일 크기가 0입니다.')
      }

      const blob = await response.blob()

      // Blob 크기 확인
      if (blob.size === 0) {
        throw new Error('다운로드된 파일이 비어있습니다.')
      }

      console.log('Downloaded file size:', blob.size, 'bytes')

      // Cursor 내부 브라우저가 아니고 File System Access API를 지원하는 경우
      if (!isCursorBrowser && 'showSaveFilePicker' in window) {
        try {
          // 파일 저장 위치 선택 다이얼로그 열기 (사용자 제스처의 직접적인 결과)
          const acceptTypes = fileType === 'video'
            ? {
              description: 'Video files',
              accept: {
                'video/*': [`.${extension}`]
              }
            }
            : {
              description: 'Image files',
              accept: {
                'image/*': [`.${extension}`]
              }
            }

          const fileHandle = await window.showSaveFilePicker({
            suggestedName: fileName,
            types: [acceptTypes]
          })

          // 선택한 위치에 파일 저장 (Blob을 ArrayBuffer로 변환하여 저장 - 0KB 문제 해결)
          const writable = await fileHandle.createWritable()
          const arrayBuffer = await blob.arrayBuffer()
          await writable.write(arrayBuffer)
          await writable.close()

          toast.success('파일이 저장되었습니다.', { id: 'download-toast' })
          handleDownload.downloading = false
          return // 성공 시 여기서 종료
        } catch (error) {
          // 사용자가 취소한 경우
          if (error.name === 'AbortError') {
            toast.dismiss('download-toast')
            handleDownload.downloading = false
            return
          }
          // File System Access API 실패 시 일반 다운로드로 폴백
          console.warn('File System Access API failed, using fallback:', error)
          toast.dismiss('download-toast')
        }
      }

      // Cursor 브라우저이거나 File System Access API를 지원하지 않거나 실패한 경우 일반 다운로드
      // (blob은 이미 위에서 가져왔으므로 재사용)
      // toast는 이미 표시 중이므로 dismiss만 하고 다시 표시하지 않음

      // 일반 다운로드 (다운로드 폴더에 자동 저장)
      const blobUrl = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = blobUrl
      link.download = fileName
      link.style.display = 'none'
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      setTimeout(() => URL.revokeObjectURL(blobUrl), 100)

      toast.success('다운로드가 완료되었습니다.', { id: 'download-toast' })
    } catch (error) {
      console.error('Download error:', error)
      toast.error('다운로드 중 오류가 발생했습니다.')
    } finally {
      // 다운로드 완료 후 플래그 해제
      handleDownload.downloading = false
    }
  }

  // Combined list of items to display (assets pages + S3 files + samples)
  // 백엔드에서 이미 필터링된 데이터를 받아오므로 추가 필터링 불필요
  const pagedAssets = (assetsPages?.pages || []).flatMap(p => p?.content || [])

  // selectedImage가 pagedAssets에 있으면 최신 데이터로 업데이트
  // 생성 중인 카드가 완료되어 목록에 추가될 때 전체화면에서도 최신 데이터를 보여주기 위함
  useEffect(() => {
    if (selectedImage && selectedImage.id && !selectedImage.isSample) {
      const latestAsset = pagedAssets.find(asset => asset.id === selectedImage.id)
      if (latestAsset) {
        // 최신 데이터로 업데이트 (특히 HLS URL 등이 업데이트되었을 수 있음)
        // JSON 비교로 실제 변경이 있는지 확인 (무한 루프 방지)
        const currentJson = JSON.stringify(selectedImage)
        const latestJson = JSON.stringify(latestAsset)
        if (currentJson !== latestJson) {
          setSelectedImage(latestAsset)
          console.log('✅ selectedImage 업데이트됨:', latestAsset.id, latestAsset.hlsPlaylistUrl ? 'HLS URL 있음' : 'HLS URL 없음')
        }
      }
    }
  }, [pagedAssets, selectedImage?.id]) // selectedImage.id만 dependency로 사용 (무한 루프 방지)

  // S3 파일 목록을 Asset 형식으로 변환
  const s3AssetItems = (s3Files?.files || []).map((url, index) => {
    // S3 URL에서 파일명 추출
    const fileName = url.split('/').pop() || `s3-file-${index}`
    // 확장자로 비디오 여부 판단 (activeTab 의존성 제거)
    const isVideo = !!url.match(/\.(mp4|webm|mov)$/i)

    // 디버깅: S3 URL 확인
    if (index === 0) {
      console.log('[S3 Files] First S3 URL:', url)
      console.log('[S3 Files] Total S3 files:', s3Files?.files?.length || 0)
    }

    return {
      id: `s3-${index}-${fileName}`,
      fileUrl: url,
      thumbnailUrl: url,
      prompt: `S3 File: ${fileName}`,
      model: 'S3',
      isS3: true,
      isVideo: isVideo,
      mode: isVideo ? 'video' : 'image',
      createdAt: new Date().toISOString() // S3 파일은 생성 시간 정보가 없으므로 현재 시간 사용
    }
  })

  // URL 정규화 함수 (중복 체크용)
  const normalizeUrl = (url) => {
    if (!url) return ''
    try {
      // URL에서 쿼리 파라미터와 해시 제거
      const urlObj = new URL(url)
      return `${urlObj.protocol}//${urlObj.host}${urlObj.pathname}`
    } catch {
      // URL 파싱 실패 시 원본 반환 (상대 경로 등)
      return url.split('?')[0].split('#')[0]
    }
  }

  // Asset과 S3 파일 병합 (S3 URL 우선)
  // Asset의 s3FileUrl이 있으면 우선 사용, 없으면 fileUrl 사용
  const mergedAssets = pagedAssets.map(asset => {
    // Asset에 s3FileUrl이 있으면 우선 사용
    const fileUrl = asset.s3FileUrl || asset.fileUrl
    const thumbnailUrl = asset.s3ThumbnailUrl || asset.thumbnailUrl || asset.s3FileUrl || asset.fileUrl
    const isS3 = !!(asset.s3FileUrl || (asset.fileUrl && (asset.fileUrl.includes('amazonaws.com') || asset.fileUrl.includes('s3.'))))

    // S3 파일 목록에서 같은 파일 찾기 (URL 비교) - 추가 확인용
    const s3File = s3AssetItems.find(s3 => {
      // S3 URL과 일치하는지 확인
      return fileUrl && (
        fileUrl === s3.fileUrl ||
        s3.fileUrl === fileUrl
      )
    })

    // S3 파일 목록에 있는 경우 해당 URL 사용
    if (s3File) {
      return {
        ...asset,
        fileUrl: s3File.fileUrl,
        thumbnailUrl: s3File.thumbnailUrl,
        isS3: true
      }
    }

    // Asset의 s3FileUrl 사용
    return {
      ...asset,
      fileUrl: fileUrl,
      thumbnailUrl: thumbnailUrl,
      isS3: isS3
    }
  })

  // mergedAssets에서 중복 제거 (id 기반)
  const uniqueMergedAssets = mergedAssets.filter((asset, index, self) =>
    index === self.findIndex(a => a.id === asset.id)
  )

  const displayItemsRaw = [
    ...uniqueMergedAssets.map(item => ({
      ...item,
      isVideo: item.mode === 'video' // mode가 video일 때만 비디오로 처리
    })),
    // S3 파일 중 Asset에 없는 것만 추가
    ...s3AssetItems.filter(s3 =>
      !uniqueMergedAssets.some(asset => {
        const assetUrl = asset.fileUrl || asset.s3FileUrl
        const s3Url = s3.fileUrl
        if (!assetUrl || !s3Url) return false
        // URL 정규화 후 비교
        return normalizeUrl(assetUrl) === normalizeUrl(s3Url) ||
          assetUrl === s3Url ||
          assetUrl.includes(s3Url) ||
          s3Url.includes(assetUrl)
      })
    ),
    // 샘플 이미지는 좋아요 필터가 활성화되어 있지 않을 때만 표시
    ...(filter !== 'favorite' ? (sampleImages || []).map(img => ({
      id: `sample-${img.id}`,
      fileUrl: img.url,
      thumbnailUrl: img.url,
      prompt: img.prompt,
      model: img.model,
      isSample: true,
      isVideo: img.isVideo
    })) : [])
  ]

  // 최종 중복 제거 (id 및 URL 기반)
  const displayItems = displayItemsRaw.filter((item, index, self) => {
    // id가 있는 경우 id로 중복 체크
    if (item.id) {
      const firstIndex = self.findIndex(t => t.id === item.id)
      if (firstIndex !== index) {
        return false // 중복 발견
      }
    }

    // fileUrl이 있는 경우 URL로 중복 체크
    if (item.fileUrl) {
      const normalizedUrl = normalizeUrl(item.fileUrl)
      const firstIndex = self.findIndex(t => {
        if (!t.fileUrl) return false
        return normalizeUrl(t.fileUrl) === normalizedUrl
      })
      if (firstIndex !== index) {
        return false // 중복 발견
      }
    }

    return true
  }).filter(item => {
    // 갤러리 필터에 따른 클라이언트 사이드 필터링 (all 탭은 모두 표시)
    // API 호출 시 이미 필터링되지만, S3 파일이나 샘플 이미지 등을 위해 한번 더 확인
    if (galleryFilter === 'all') return true
    if (galleryFilter === 'video') return item.isVideo || item.mode === 'video'
    if (galleryFilter === 'image') return !item.isVideo && item.mode !== 'video'
    return true
  })

  // Sticky 헤더의 top 값 계산
  const getStickyTop = () => {
    // 스크롤이 원래 헤더 위치를 지나지 않았으면 sticky 비활성화
    if (scrollY < headerOffsetTop) {
      return 'auto'
    }

    // 아래로 스크롤 중이면 최상단 메뉴 아래에 고정
    if (isScrollingDown) {
      return `${HEADER_HEIGHT}px`
    }

    // 위로 스크롤 중일 때
    // 스크롤 위치가 HEADER_HEIGHT 이하이면 최상단 메뉴 아래로 이동
    // (최상단 메뉴가 나타날 때)
    if (scrollY <= HEADER_HEIGHT) {
      return `${HEADER_HEIGHT}px`
    }

    // 위로 스크롤 중이고 스크롤 위치가 HEADER_HEIGHT보다 크면 최상단 메뉴 아래에 고정
    return `${HEADER_HEIGHT}px`
  }

  const shouldBeSticky = scrollY >= headerOffsetTop

  return (
    <div className="min-h-screen bg-purple-50 relative">
      {/* Main Gallery Area */}
      <div className="container mx-auto px-4 pb-[320px] pt-6">
        {/* Header with Title - Sticky */}
        <div
          data-gallery-header
          className={`pt-2 pb-2 mb-6 bg-white z-30 transition-all ${shouldBeSticky ? 'sticky shadow-sm bg-white' : 'bg-white'
            }`}
          style={{
            top: shouldBeSticky ? getStickyTop() : 'auto',
          }}
        >
          <div className="flex items-center gap-4">
            <div className="hidden md:block">
              <h2 className="text-2xl font-bold text-foreground mb-1">{t('gallery.title')}</h2>
              <p className="text-sm text-muted-foreground">{t('gallery.subtitle')}</p>
            </div>

            {/* View Mode Buttons */}
            <div className="flex items-center gap-2">
              {/* Grid View Button */}
              <button
                onClick={() => setViewMode('grid')}
                className={`p-3 rounded-lg border transition-all ${viewMode === 'grid'
                  ? 'bg-[#FFD900] text-black border-[#FFD900] shadow-lg'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title={t('gallery.grid-view')}
              >
                <Grid3x3 className="w-5 h-5" />
              </button>

              {/* List View Button */}
              <button
                onClick={() => setViewMode('list')}
                className={`p-3 rounded-lg border transition-all ${viewMode === 'list'
                  ? 'bg-[#FFD900] text-black border-[#FFD900] shadow-lg'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title={t('gallery.list-view')}
              >
                <List className="w-5 h-5" />
              </button>

              {/* Scroll to Top Button */}
              {showScrollTop && (
                <button
                  onClick={scrollToTop}
                  className="p-3 rounded-lg border bg-background text-muted-foreground border-border hover:bg-accent hover:text-foreground transition-all"
                  title={t('common.scroll-to-top')}
                >
                  <ArrowUp className="w-5 h-5" />
                </button>
              )}
            </div>

            {/* Additional Action Buttons */}
            <div className="flex items-center gap-2 ml-auto">
              {/* All Button */}
              <button
                onClick={() => setGalleryFilter('all')}
                className={`p-2 rounded-lg border transition-all ${galleryFilter === 'all'
                  ? 'bg-[#FFD900] text-black border-[#FFD900] shadow-sm'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title="전체 보기"
              >
                <Grid3x3 className="w-5 h-5" />
              </button>

              {/* Image Icon Button */}
              <button
                onClick={() => setGalleryFilter(galleryFilter === 'image' ? 'all' : 'image')}
                className={`p-2 rounded-lg border transition-all ${galleryFilter === 'image'
                  ? 'bg-[#FFD900] text-black border-[#FFD900] shadow-sm'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title={t('common.image-icon')}
              >
                <ImageIcon className="w-5 h-5" />
              </button>

              {/* Video Icon Button */}
              <button
                onClick={() => setGalleryFilter(galleryFilter === 'video' ? 'all' : 'video')}
                className={`p-2 rounded-lg border transition-all ${galleryFilter === 'video'
                  ? 'bg-[#FFD900] text-black border-[#FFD900] shadow-sm'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title={t('common.video-icon')}
              >
                <Video className="w-5 h-5" />
              </button>

              {/* Favorites Button */}
              <button
                onClick={() => {
                  if (filter === 'favorite') {
                    setFilter('all')
                  } else {
                    setFilter('favorite')
                  }
                }}
                className={`px-2 md:px-3 py-2 rounded-lg border transition-all text-sm flex items-center gap-1.5 ${filter === 'favorite'
                  ? 'bg-red-50 text-red-600 border-red-200'
                  : 'bg-background text-muted-foreground border-border hover:bg-accent'
                  }`}
                title={filter === 'favorite' ? '좋아요 필터 해제' : '좋아요만 보기'}
              >
                <Heart className={`w-4 h-4 ${filter === 'favorite' ? 'fill-current' : ''}`} />
                <span className="hidden md:inline">{t('gallery.favorites')}</span>
              </button>

              {/* Date Select Button */}
              <button
                className="px-2 md:px-3 py-2 rounded-lg border bg-background text-muted-foreground border-border hover:bg-accent transition-all text-sm flex items-center gap-1.5"
              >
                <Calendar className="w-4 h-4" />
                <span className="hidden md:inline">{t('gallery.date-select')}</span>
              </button>
            </div>
          </div>
        </div>

        {/* Grid View */}
        {viewMode === 'grid' && (
          <InfiniteScroll
            dataLength={pagedAssets.length}
            next={fetchNextAssetsPage}
            hasMore={!!hasMoreAssets}
            loader={<div className="text-center py-6 text-muted-foreground">{t('gallery.loading')}</div>}
            scrollThreshold={0.8}
          >
            <Masonry
              breakpointCols={masonryBreakpoints}
              className="masonry-grid"
              columnClassName="masonry-grid_column"
            >
              {/* 생성 중인 카드들 */}
              {generatingCards.map((card) => (
                <div key={card.id} className="masonry-item relative group rounded-xl overflow-hidden border bg-card border-[#FFD900]">
                  <div className="relative w-full bg-gray-100 flex items-center justify-center" style={{ aspectRatio: getAspectRatioValue(card.aspectRatio), minHeight: '200px' }}>
                    {card.completed && card.imageUrl ? (
                      // 완료된 이미지 표시
                      <img
                        src={card.imageUrl.startsWith('http')
                          ? `/api/generate/image-proxy?url=${encodeURIComponent(card.imageUrl)}`
                          : card.imageUrl}
                        alt="Generated"
                        className="w-full h-full object-cover"
                      />
                    ) : card.error ? (
                      // 에러 상태 표시
                      <div className="absolute inset-0 w-full h-full flex flex-col items-center justify-center bg-red-50/80 backdrop-blur-sm">
                        <X className="w-12 h-12 text-red-500 mb-4" />
                        <p className="text-sm font-medium text-red-700 mb-2">생성 실패</p>
                        <p className="text-xs text-red-600 mb-2 px-4 text-center line-clamp-2">{card.error}</p>
                        <p className="text-xs text-gray-500 mb-4 px-4 text-center line-clamp-2">{card.prompt}</p>
                        {/* 생성 실패 시 삭제 버튼 */}
                        {card.jobId && (
                          <button
                            onClick={async (e) => {
                              e.stopPropagation()
                              if (confirm('생성 실패한 카드를 삭제하시겠습니까? (관련 데이터도 모두 삭제됩니다)')) {
                                try {
                                  // Job 삭제
                                  await api.delete(`/jobs/${card.jobId}`)
                                  // 카드 제거
                                  setGeneratingCards(prev => prev.filter(c => c.jobId !== card.jobId))
                                  toast.success('삭제되었습니다')
                                } catch (error) {
                                  console.error('Failed to delete failed job:', error)
                                  // Job 삭제 실패해도 카드는 제거
                                  setGeneratingCards(prev => prev.filter(c => c.jobId !== card.jobId))
                                  toast.success('카드가 제거되었습니다')
                                }
                              }
                            }}
                            className="mt-2 px-3 py-1.5 text-xs bg-red-500 text-white rounded hover:bg-red-600 transition-colors"
                          >
                            삭제
                          </button>
                        )}
                      </div>
                    ) : (
                      // 프로그레스 오버레이
                      <div className="absolute inset-0 w-full h-full flex flex-col items-center justify-center bg-gray-200/80 backdrop-blur-sm">
                        <Sparkles className="w-12 h-12 text-[#FFD900] animate-spin mb-4" />
                        <p className="text-sm font-medium text-gray-700 mb-2">생성 중...</p>
                        <p className="text-xs text-gray-500 mb-4 px-4 text-center line-clamp-2">{card.prompt}</p>

                        {/* 프로그레스 바 */}
                        <div className="w-full max-w-[200px] px-4">
                          <div className="w-full h-2 bg-gray-300 rounded-full overflow-hidden">
                            <div
                              className="h-full bg-gradient-to-r from-[#FFD900] via-[#E6C200] to-[#FFD900] transition-all duration-300 ease-out"
                              style={{ width: `${card.progress}%` }}
                            />
                          </div>
                          <p className="text-xs text-gray-600 text-center mt-2">{Math.round(card.progress)}%</p>
                        </div>
                      </div>
                    )}

                    {/* Overlay Info */}
                    <div className="absolute bottom-0 left-0 right-0 bg-gradient-to-t from-black/80 via-black/40 to-transparent p-3 opacity-0 group-hover:opacity-100 transition-opacity">
                      <p className="text-white text-xs line-clamp-2">{card.prompt}</p>
                    </div>
                  </div>
                </div>
              ))}

              {displayItems.map((item) => (
                <div key={item.id} className="masonry-item relative group rounded-xl overflow-hidden border bg-card transition-all">
                  <div
                    className="relative cursor-pointer w-full"
                    onClick={(e) => handleSampleClick(item, e)}
                    draggable="true"
                    onDragStart={(e) => handleDragStart(e, item)}
                    onDragEnd={handleDragEnd}
                  >
                    {item.mode === 'video' ? (
                      <div className="relative w-full bg-black" style={(() => {
                        const aspectRatio = getVideoAspectRatio(item)
                        // 16:9만 aspect ratio 제거 (비디오 크기에 맞춰 컨테이너 조정)
                        if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                          return {}
                        }
                        return { aspectRatio }
                      })()}>
                        {item.hlsPlaylistUrl ? (
                          <VideoPlayerWithReload
                            key={`hls-${item.id}-${item.hlsPlaylistUrl}`}
                            hlsPlaylistUrl={item.hlsPlaylistUrl}
                            fallbackUrl={getVideoUrl(item)}
                            itemId={item.id}
                            thumbnailUrl={item.thumbnailUrl ? getImageUrl(item.thumbnailUrl, item.isS3) : null}
                            aspectRatio={getVideoAspectRatio(item)}
                          />
                        ) : (
                          <VideoPlayerWithReload
                            key={`mp4-${item.id}-${item.fileUrl}`}
                            fallbackUrl={getVideoUrl(item)}
                            itemId={item.id}
                            thumbnailUrl={item.thumbnailUrl ? getImageUrl(item.thumbnailUrl, item.isS3) : null}
                            aspectRatio={getVideoAspectRatio(item)}
                          />
                        )}
                        <div className="absolute top-0 left-0 right-0 bottom-0 flex items-center justify-center pointer-events-none">
                          <Play className="w-8 h-8 text-white/70 fill-white/70" />
                        </div>
                      </div>
                    ) : (
                      <div className="relative w-full bg-gray-100" style={(() => {
                        const aspectRatio = getAspectRatioValue(item.aspectRatio || '16:9', item)
                        // 16:9만 aspect ratio 제거 (이미지 크기에 맞춰 컨테이너 조정)
                        if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                          return {}
                        }
                        return { aspectRatio }
                      })()}>
                        <img
                          src={getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)}
                          alt="Generated Content"
                          className={(() => {
                            const aspectRatio = getAspectRatioValue(item.aspectRatio || '16:9', item)
                            // 16:9는 absolute 없이 자연스럽게 크기 조정
                            if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                              return "w-full h-auto hover:opacity-90 transition-opacity"
                            }
                            return "absolute inset-0 w-full h-full object-contain hover:opacity-90 transition-opacity"
                          })()}
                          loading="lazy"
                          onError={(e) => {
                            console.error('[Image Load Error]', {
                              src: e.target.src,
                              fileUrl: item.fileUrl,
                              thumbnailUrl: item.thumbnailUrl,
                              isS3: item.isS3,
                              itemId: item.id
                            })
                          }}
                          onLoad={() => {
                            if (item.isS3) {
                              console.log('[Image Load Success] S3 URL:', item.fileUrl)
                            }
                          }}
                        />
                      </div>
                    )}

                    {/* Loading Bar for Generating Item */}
                    {generatingJobId && item.id === generatingJobId && (
                      <div className="absolute bottom-0 left-0 right-0 h-1 bg-black/30">
                        <div
                          className="h-full bg-gradient-to-r from-[#FFD900] via-[#E6C200] to-[#FFD900]"
                          style={{
                            width: '100%',
                            animation: 'loading 1.5s ease-in-out infinite'
                          }}
                        />
                      </div>
                    )}

                    {/* Overlay Info - 프롬프트와 옵션값 표시 */}
                    <div className="absolute bottom-0 left-0 right-0 bg-gradient-to-t from-black/90 via-black/60 to-transparent p-3 opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none">
                      <p className="text-white text-xs line-clamp-2 mb-1.5">{item.prompt || 'No prompt'}</p>
                      <div className="flex flex-wrap gap-1.5 items-center">
                        {item.model && (
                          <span className="px-1.5 py-0.5 bg-blue-500/80 backdrop-blur-sm rounded text-[10px] text-white">
                            {item.model}
                          </span>
                        )}
                        {item.aspectRatio && (
                          <span className="px-1.5 py-0.5 bg-purple-500/80 backdrop-blur-sm rounded text-[10px] text-white">
                            {item.aspectRatio}
                          </span>
                        )}
                        {item.isSample && (
                          <span className="px-1.5 py-0.5 bg-white/20 backdrop-blur-sm rounded text-[10px] text-white">
                            {t('gallery.sample')}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  {/* Action Buttons */}
                  <div className="absolute top-2 right-2 flex space-x-1 opacity-0 group-hover:opacity-100 transition-opacity z-10">
                    <button
                      onClick={(e) => {
                        e.stopPropagation()
                        handleDownload(item)
                      }}
                      className="p-1.5 bg-black/50 text-white rounded-md hover:bg-black/70 backdrop-blur-sm transition-colors"
                      title="다운로드"
                    >
                      <Download className="w-4 h-4" />
                    </button>
                    <button
                      onClick={(e) => {
                        e.stopPropagation()
                        if (!item.isSample) {
                          favoriteMutation.mutate(item.id)
                        } else {
                          toast.info('샘플 이미지는 좋아요할 수 없습니다.')
                        }
                      }}
                      className={`p-1.5 bg-black/50 rounded-md hover:bg-black/70 backdrop-blur-sm transition-colors ${item.isFavorite ? 'text-red-500' : 'text-white'}`}
                      title={item.isFavorite ? '좋아요 취소' : '좋아요'}
                    >
                      <Heart className={`w-4 h-4 ${item.isFavorite ? 'fill-current' : ''}`} />
                    </button>
                    {!item.isSample && (
                      <button
                        onClick={(e) => {
                          e.stopPropagation()
                          if (confirm('삭제하시겠습니까?')) deleteMutation.mutate(item.id)
                        }}
                        className="p-1.5 bg-red-500/80 text-white rounded-md hover:bg-red-600/80 backdrop-blur-sm transition-colors"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </Masonry>
          </InfiniteScroll>
        )}

        {/* List View */}
        {viewMode === 'list' && (
          <InfiniteScroll
            dataLength={pagedAssets.length}
            next={fetchNextAssetsPage}
            hasMore={!!hasMoreAssets}
            loader={<div className="text-center py-6 text-muted-foreground">{t('gallery.loading')}</div>}
            scrollThreshold={0.8}
          >
            <div className="space-y-4">
              {/* 생성 중인 카드들 */}
              {generatingCards.map((card) => (
                <div key={card.id} className="bg-card border rounded-xl overflow-hidden border-[#FFD900]">
                  <div className="flex flex-row">
                    {/* Image Section */}
                    <div className="relative flex-shrink-0 w-32 sm:w-48 md:w-64 lg:w-80 overflow-hidden bg-gray-100 flex items-center justify-center" style={{ aspectRatio: getAspectRatioValue(card.aspectRatio), minHeight: '200px' }}>
                      {card.completed && card.imageUrl ? (
                        // 완료된 이미지 표시
                        <img
                          src={getImageUrl(card.imageUrl)}
                          alt="Generated"
                          className="w-full h-full object-contain"
                        />
                      ) : card.error ? (
                        // 에러 상태 표시
                        <div className="absolute inset-0 w-full h-full flex flex-col items-center justify-center bg-red-50/80 backdrop-blur-sm">
                          <X className="w-12 h-12 text-red-500 mb-4" />
                          <p className="text-sm font-medium text-red-700 mb-2">생성 실패</p>
                          <p className="text-xs text-red-600 mb-2 px-4 text-center line-clamp-2">{card.error}</p>
                          <p className="text-xs text-gray-500 mb-4 px-4 text-center line-clamp-2">{card.prompt}</p>
                        </div>
                      ) : (
                        // 프로그레스 오버레이
                        <div className="absolute inset-0 w-full h-full flex flex-col items-center justify-center bg-gray-200/80 backdrop-blur-sm">
                          <Sparkles className="w-12 h-12 text-[#FFD900] animate-spin mb-4" />
                          <p className="text-sm font-medium text-gray-700 mb-2">생성 중...</p>
                          <p className="text-xs text-gray-500 mb-4 px-4 text-center line-clamp-2">{card.prompt}</p>

                          {/* 프로그레스 바 */}
                          <div className="w-full max-w-[150px] px-4">
                            <div className="w-full h-2 bg-gray-300 rounded-full overflow-hidden">
                              <div
                                className="h-full bg-gradient-to-r from-[#FFD900] via-[#E6C200] to-[#FFD900] transition-all duration-300 ease-out"
                                style={{ width: `${card.progress}%` }}
                              />
                            </div>
                            <p className="text-xs text-gray-600 text-center mt-2">{Math.round(card.progress)}%</p>
                          </div>
                        </div>
                      )}
                    </div>

                    {/* Info Section */}
                    <div className="flex-1 p-4 sm:p-6 flex flex-col min-w-0">
                      <div className="flex-1">
                        <h3 className="text-base sm:text-lg font-semibold mb-2 line-clamp-2">{card.prompt}</h3>
                        <div className="flex items-center gap-2 mb-4">
                          <span className="px-2 py-1 bg-blue-100 text-blue-700 rounded text-xs font-medium">
                            {MODEL_NAMES[card.model] || card.model}
                          </span>
                          <span className={`px-2 py-1 rounded text-xs font-medium ${card.completed
                            ? 'bg-green-100 text-green-700'
                            : card.error
                              ? 'bg-red-100 text-red-700'
                              : 'bg-yellow-100 text-yellow-700'
                            }`}>
                            {card.completed ? '생성 완료' : card.error ? '생성 실패' : '생성 중'}
                          </span>
                        </div>
                        {/* 생성 실패 시 삭제 버튼 */}
                        {card.error && card.jobId && (
                          <button
                            onClick={async () => {
                              if (confirm('생성 실패한 카드를 삭제하시겠습니까? (관련 데이터도 모두 삭제됩니다)')) {
                                try {
                                  // Job 삭제
                                  await api.delete(`/jobs/${card.jobId}`)
                                  // 카드 제거
                                  setGeneratingCards(prev => prev.filter(c => c.jobId !== card.jobId))
                                  toast.success('삭제되었습니다')
                                } catch (error) {
                                  console.error('Failed to delete failed job:', error)
                                  // Job 삭제 실패해도 카드는 제거
                                  setGeneratingCards(prev => prev.filter(c => c.jobId !== card.jobId))
                                  toast.success('카드가 제거되었습니다')
                                }
                              }
                            }}
                            className="px-3 py-1.5 text-xs bg-red-500 text-white rounded hover:bg-red-600 transition-colors"
                          >
                            삭제
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                </div>
              ))}

              {displayItems.map((item) => (
                <div key={item.id} className="bg-card border rounded-xl overflow-hidden group">
                  <div className="flex flex-row">
                    {/* Image/Video Section */}
                    <div
                      className="relative flex-shrink-0 w-32 sm:w-48 md:w-64 lg:w-80 cursor-pointer overflow-hidden"
                      onClick={(e) => handleSampleClick(item, e)}
                      draggable="true"
                      onDragStart={(e) => handleDragStart(e, item)}
                      onDragEnd={handleDragEnd}
                    >
                      {item.mode === 'video' ? (
                        <div className="relative w-full" style={(() => {
                          const aspectRatio = getVideoAspectRatio(item)
                          // 16:9만 aspect ratio 제거 (비디오 크기에 맞춰 컨테이너 조정)
                          if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                            return {}
                          }
                          return { aspectRatio, backgroundColor: 'black' }
                        })()}>
                          {item.hlsPlaylistUrl ? (
                            <VideoPlayerWithReload
                              key={`hls-list-${item.id}-${item.hlsPlaylistUrl}`}
                              hlsPlaylistUrl={item.hlsPlaylistUrl}
                              fallbackUrl={getVideoUrl(item)}
                              itemId={item.id}
                              thumbnailUrl={item.thumbnailUrl ? getImageUrl(item.thumbnailUrl, item.isS3) : null}
                              aspectRatio={getVideoAspectRatio(item)}
                            />
                          ) : (
                            <VideoPlayerWithReload
                              key={`mp4-list-${item.id}-${item.fileUrl}`}
                              fallbackUrl={getVideoUrl(item)}
                              itemId={item.id}
                              thumbnailUrl={item.thumbnailUrl ? getImageUrl(item.thumbnailUrl, item.isS3) : null}
                              aspectRatio={getVideoAspectRatio(item)}
                            />
                          )}
                          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
                            <Play className="w-8 sm:w-12 h-8 sm:h-12 text-white/70 fill-white/70" />
                          </div>
                        </div>
                      ) : (
                        <div className="relative w-full bg-gray-100" style={(() => {
                          const aspectRatio = getAspectRatioValue(item.aspectRatio || '16:9', item)
                          // 16:9만 aspect ratio 제거 (이미지 크기에 맞춰 컨테이너 조정)
                          if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                            return {}
                          }
                          return { aspectRatio }
                        })()}>
                          <img
                            src={getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)}
                            alt="Generated Content"
                            className={(() => {
                              const aspectRatio = getAspectRatioValue(item.aspectRatio || '16:9', item)
                              // 16:9는 absolute 없이 자연스럽게 크기 조정
                              if (Math.abs(aspectRatio - 16 / 9) < 0.01) {
                                return "w-full h-auto"
                              }
                              return "absolute inset-0 w-full h-full object-contain"
                            })()}
                            loading="lazy"
                            onError={(e) => {
                              console.error('[Image Load Error]', {
                                src: e.target.src,
                                fileUrl: item.fileUrl,
                                thumbnailUrl: item.thumbnailUrl,
                                isS3: item.isS3,
                                itemId: item.id
                              })
                            }}
                            onLoad={() => {
                              if (item.isS3) {
                                console.log('[Image Load Success] S3 URL:', item.fileUrl)
                              }
                            }}
                          />
                        </div>
                      )}

                      {/* Loading Bar for Generating Item */}
                      {generatingJobId && item.id === generatingJobId && (
                        <div className="absolute bottom-0 left-0 right-0 h-1 bg-black/30">
                          <div
                            className="h-full bg-gradient-to-r from-[#FFD900] via-[#E6C200] to-[#FFD900]"
                            style={{
                              width: '100%',
                              animation: 'loading 1.5s ease-in-out infinite'
                            }}
                          />
                        </div>
                      )}

                      {item.isSample && (
                        <span className="absolute bottom-2 left-2 px-2 py-1 bg-black/60 backdrop-blur-sm rounded text-xs text-white">
                          Sample
                        </span>
                      )}
                    </div>

                    {/* Info Section */}
                    <div className="flex-1 p-4 sm:p-6 flex flex-col min-w-0">
                      <div className="flex-1">
                        <h3 className="text-base sm:text-lg font-semibold mb-2 line-clamp-2">{item.prompt || t('gallery.sample-image')}</h3>
                        <div className="flex items-center gap-2 mb-4 flex-wrap">
                          {item.model && (
                            <span className="px-2 py-1 bg-blue-100 text-blue-700 rounded text-xs font-medium">
                              {item.model}
                            </span>
                          )}
                          {item.aspectRatio && (
                            <span className="px-2 py-1 bg-purple-100 text-purple-700 rounded text-xs font-medium">
                              {item.aspectRatio}
                            </span>
                          )}
                          {item.isSample && (
                            <span className="px-2 py-1 bg-gray-100 text-gray-700 rounded text-xs font-medium">
                              {t('gallery.sample')}
                            </span>
                          )}
                        </div>
                      </div>
                    </div>

                    {/* Action Buttons - Right Side */}
                    <div className="flex flex-col gap-2 p-4 sm:p-6 border-l border-border">
                      <button
                        onClick={(e) => {
                          e.stopPropagation()
                          if (!item.isSample) {
                            favoriteMutation.mutate(item.id)
                          } else {
                            toast.info('샘플 이미지는 좋아요할 수 없습니다.')
                          }
                        }}
                        className={`flex items-center justify-center gap-2 px-3 sm:px-4 py-2 rounded-lg border transition-colors whitespace-nowrap ${item.isFavorite
                          ? 'bg-red-50 text-red-600 border-red-200'
                          : 'bg-background text-muted-foreground border-border hover:bg-accent'
                          }`}
                      >
                        <Heart className={`w-4 h-4 ${item.isFavorite ? 'fill-current' : ''}`} />
                        <span className="text-sm">즐겨찾기</span>
                      </button>
                      <button
                        onClick={(e) => {
                          e.stopPropagation()
                          handleDownload(item)
                        }}
                        className="flex items-center justify-center gap-2 px-3 sm:px-4 py-2 rounded-lg border bg-background text-muted-foreground border-border hover:bg-accent transition-colors whitespace-nowrap"
                      >
                        <Download className="w-4 h-4" />
                        <span className="text-sm">다운로드</span>
                      </button>
                      <button
                        onClick={(e) => {
                          e.stopPropagation()
                          if (confirm('삭제하시겠습니까?')) {
                            if (!item.isSample) {
                              deleteMutation.mutate(item.id)
                            }
                          }
                        }}
                        className="flex items-center justify-center gap-2 px-3 sm:px-4 py-2 rounded-lg border bg-red-50 text-red-600 border-red-200 hover:bg-red-100 transition-colors whitespace-nowrap"
                      >
                        <Trash2 className="w-4 h-4" />
                        <span className="text-sm">삭제</span>
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </InfiniteScroll>
        )}

        {/* Loading State */}
        {isLoadingAssets && displayItems.length === 0 && (
          <div className="flex flex-col items-center justify-center py-20 text-muted-foreground">
            <Sparkles className="w-12 h-12 mb-4 animate-spin text-[#FFD900]" />
            <p>{t('gallery.loading')}</p>
          </div>
        )}

        {/* Empty State */}
        {!isLoadingAssets && displayItems.length === 0 && (
          <div className="flex flex-col items-center justify-center py-20 text-muted-foreground">
            <Sparkles className="w-12 h-12 mb-4 opacity-20" />
            <p>{t('gallery.no-images')}</p>
          </div>
        )}
      </div>

      {/* Fixed Bottom Creator Lounge Panel */}
      <div className="fixed bottom-0 left-0 right-0 z-50 flex justify-center pb-6 px-4 pointer-events-none">
        <div className="w-full max-w-5xl pointer-events-auto">
          <div className="bg-[#09090b]/20 backdrop-blur-xl border border-white/10 rounded-2xl shadow-2xl overflow-hidden generation-panel" style={{ scrollbarWidth: 'none', msOverflowStyle: 'none' }}>
            <style>{`
              .generation-panel::-webkit-scrollbar,
              .generation-panel *::-webkit-scrollbar { 
                display: none !important; 
                width: 0 !important;
                height: 0 !important;
              }
              .generation-panel {
                -ms-overflow-style: none !important;
                scrollbar-width: none !important;
              }
            `}</style>
            {/* Top Bar */}
            <div className="flex items-center justify-between px-4 py-3 border-b border-white/10 bg-transparent">
              {/* Tabs */}
              <div className="flex items-center space-x-1 overflow-x-auto" style={{ scrollbarWidth: 'none', msOverflowStyle: 'none', WebkitOverflowScrolling: 'touch' }}>
                <style>{`
                  .tab-container::-webkit-scrollbar { display: none; }
                `}</style>
                <div className="flex items-center space-x-1 tab-container" onClick={(e) => e.stopPropagation()}>
                  {TABS.map((tab) => {
                    const Icon = tab.icon
                    const isActive = activeTab === tab.id
                    // 각 탭별 색상 정의
                    const tabColors = {
                      image: { bg: 'bg-blue-500', hover: 'hover:bg-blue-600', text: 'text-white', border: 'border-gray-800' },
                      video: { bg: 'bg-red-500', hover: 'hover:bg-red-600', text: 'text-white', border: 'border-gray-800' },
                      lipsync: { bg: 'bg-purple-500', hover: 'hover:bg-purple-600', text: 'text-white', border: 'border-gray-800' },
                      transform: { bg: 'bg-green-500', hover: 'hover:bg-green-600', text: 'text-white', border: 'border-gray-800' },
                    }
                    const colors = tabColors[tab.id] || { bg: 'bg-[#FFD900]', hover: 'hover:bg-[#E6C200]', text: 'text-black', border: 'border-gray-800' }

                    return (
                      <button
                        key={tab.id}
                        type="button"
                        onClick={(e) => {
                          e.preventDefault()
                          e.stopPropagation()
                          console.log('Tab clicked:', tab.id, 'Current activeTab:', activeTab)
                          setActiveTab(tab.id)
                          // 탭 클릭 시 해당 탭의 옵션 다이얼로그 열기
                          setShowOptions(true)
                          // 탭 변경 시 프롬프트와 업로드된 이미지 초기화 (선택사항)
                          // setPrompt('')
                          // setUploadedImage(null)
                          // setReferenceImage(null)
                          // setReferenceImages(Array(14).fill(null))
                        }}
                        onMouseDown={(e) => {
                          e.stopPropagation()
                        }}
                        className={`flex items-center space-x-1.5 px-3 py-1.5 rounded-full text-xs font-medium transition-all whitespace-nowrap relative z-10 ${isActive
                          ? `${colors.bg} ${colors.text} shadow-lg scale-105 ring-1 ring-white/20`
                          : `bg-white/5 text-white hover:bg-white/10 hover:text-white hover:scale-105 active:scale-95`
                          }`}
                        aria-pressed={isActive}
                        aria-label={tab.label}
                        style={{ pointerEvents: 'auto' }}
                      >
                        <Icon className={`w-3.5 h-3.5 ${isActive ? colors.text : 'text-white'} transition-colors`} />
                        <span className={isActive ? colors.text : 'text-white'}>{tab.label}</span>
                      </button>
                    )
                  })}
                </div>
              </div>

              {/* Model Info & Options */}
              <div className="flex items-center space-x-2 ml-4 flex-shrink-0">
                <div className="hidden sm:flex items-center px-3 py-1.5 text-xs font-medium text-gray-300 bg-white/5 rounded-full border border-white/10">
                  <Sparkles className="w-3.5 h-3.5 mr-2 text-[#FFD900]" />
                  <span className="truncate max-w-[120px] font-semibold">{MODEL_NAMES[selectedModel] || 'Select Model'}</span>
                </div>

                <button
                  onClick={() => setShowOptions(true)}
                  className="flex items-center space-x-1.5 px-3 py-1.5 bg-white/5 hover:bg-white/10 rounded-full text-xs font-medium transition-all border border-white/10 text-gray-300 hover:text-white"
                >
                  <SlidersHorizontal className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">{t('generation.options')}</span>
                </button>

                <div className="px-2 py-1.5 text-gray-300 text-[10px] font-bold bg-white/5 rounded-full border border-white/10">
                  <span className="text-[#FFD900]">{aspectRatio}</span>
                </div>
              </div>
            </div>

            {/* Input Area */}
            <div className="p-4 flex flex-col md:flex-row gap-4 items-stretch">
              {/* Uploads & Tools Section */}
              <div className="flex gap-4 overflow-x-auto pb-2 md:pb-0 uploads-section" style={{ scrollbarWidth: 'none', msOverflowStyle: 'none', WebkitOverflowScrolling: 'touch' }}>
                <style>{`
                  .uploads-section::-webkit-scrollbar { 
                    display: none; 
                    width: 0;
                    height: 0;
                  }
                `}</style>
                {/* Main Image Upload - 조건부 표시 */}
                {shouldShowImageButton() && (
                  <div
                    className="relative flex-shrink-0 group"
                    onDragOver={(e) => handleDragOver(e, 'main')}
                    onDragLeave={handleDragLeave}
                    onDrop={(e) => handleDrop(e, 'main')}
                  >
                    <input
                      type="file"
                      accept={isSora2Model() ? "video/mp4" : "image/*"}
                      onChange={(e) => isSora2Model() ? handleVideoUpload(e) : handleImageUpload(e, 'main')}
                      className="hidden"
                      id="main-upload"
                    />
                    <label
                      htmlFor="main-upload"
                      className={`block w-28 h-28 box-border rounded-xl border border-dashed cursor-pointer transition-all flex flex-col items-center justify-center overflow-hidden active:scale-95 ${uploadedImage
                        ? 'border-[#FFD900] bg-[#FFD900]/10 hover:bg-[#FFD900]/20'
                        : 'border-white/20 bg-white/5 hover:border-white/40 hover:bg-white/10'
                        } ${dragOverTarget === 'main' ? 'ring-2 ring-[#FFD900] ring-offset-2 ring-offset-black scale-105' : ''
                        }`}
                      onDragOver={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDragOver(e, 'main')
                      }}
                      onDragLeave={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDragLeave(e)
                      }}
                      onDrop={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDrop(e, 'main')
                      }}
                    >
                      {isSora2Model() && uploadedVideo ? (
                        <video
                          src={uploadedVideo}
                          className="w-full h-full object-cover"
                          style={{ display: 'block' }}
                          muted
                          playsInline
                        />
                      ) : uploadedImage ? (
                        <img
                          key={uploadedImage.substring(0, 50)} // base64 변경 시 강제 리렌더링
                          src={uploadedImage}
                          alt="Upload"
                          className="w-full h-full object-cover"
                          style={{ display: 'block' }} // 명시적으로 표시
                          onError={(e) => {
                            console.error('Failed to load uploaded image')
                            console.error('Image src type:', typeof uploadedImage)
                            console.error('Image src length:', uploadedImage?.length)
                            console.error('Image src preview:', uploadedImage?.substring(0, 100))
                            console.error('Is base64:', uploadedImage?.startsWith('data:image'))
                            toast.error('이미지를 불러올 수 없습니다.')
                            // 에러 시에도 이미지 태그는 유지 (fallback 표시)
                          }}
                          onLoad={(e) => {
                            console.log('✅ Uploaded image loaded successfully')
                            console.log('Image src type:', typeof uploadedImage)
                            console.log('Image src length:', uploadedImage?.length)
                            console.log('Image src preview:', uploadedImage?.substring(0, 50) + '...')
                            console.log('Is base64:', uploadedImage?.startsWith('data:image'))
                            console.log('Image dimensions:', e.target.naturalWidth, 'x', e.target.naturalHeight)
                          }}
                        />
                      ) : (
                        <>
                          <Upload className="w-5 h-5 text-gray-300 mb-1 group-hover:text-white transition-colors" />
                          <span className="text-[10px] text-gray-300 text-center px-1 group-hover:text-white transition-colors">
                            {isSora2Model() ? '시작 비디오' : (activeTab === 'video' ? '시작 이미지' : t('common.image'))}
                          </span>
                        </>
                      )}
                    </label>

                    {/* Hover Actions */}
                    <div className="absolute inset-0 bg-black/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center gap-2 rounded-xl backdrop-blur-sm">
                      <label htmlFor="main-upload" className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] cursor-pointer transition-colors shadow-lg">
                        <Upload className="w-3.5 h-3.5" />
                      </label>
                      <button
                        onClick={() => {
                          setHistoryType('main')
                          setShowHistory(true)
                        }}
                        className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] transition-colors shadow-lg"
                      >
                        <History className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                )}

                {/* End Image Upload - 조건부 표시 (veo3.1-fast 전용) */}
                {shouldShowEndImageButton() && (
                  <div
                    className="relative flex-shrink-0 group"
                    onDragOver={(e) => handleDragOver(e, 'end')}
                    onDragLeave={handleDragLeave}
                    onDrop={(e) => handleDrop(e, 'end')}
                  >
                    <input
                      type="file"
                      accept="image/*"
                      onChange={(e) => handleImageUpload(e, 'end')}
                      className="hidden"
                      id="end-upload"
                    />
                    <label
                      htmlFor="end-upload"
                      className={`block w-28 h-28 box-border rounded-xl border border-dashed cursor-pointer transition-all flex flex-col items-center justify-center overflow-hidden active:scale-95 ${endImage
                        ? 'border-red-500 bg-red-500/10 hover:bg-red-500/20'
                        : 'border-white/20 bg-white/5 hover:border-red-500 hover:bg-white/10'
                        } ${dragOverTarget === 'end' ? 'ring-2 ring-red-500 ring-offset-2 ring-offset-black scale-105' : ''
                        }`}
                      onDragOver={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDragOver(e, 'end')
                      }}
                      onDragLeave={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDragLeave(e)
                      }}
                      onDrop={(e) => {
                        e.preventDefault()
                        e.stopPropagation()
                        handleDrop(e, 'end')
                      }}
                    >
                      {endImage ? (
                        <img
                          key={endImage.substring(0, 50)}
                          src={endImage}
                          alt="End Image"
                          className="w-full h-full object-cover"
                          style={{ display: 'block' }}
                        />
                      ) : (
                        <>
                          <Upload className="w-5 h-5 text-gray-300 mb-1 group-hover:text-red-500 transition-colors" />
                          <span className="text-[10px] text-gray-300 text-center px-1 group-hover:text-red-400 transition-colors">마지막 이미지</span>
                        </>
                      )}
                    </label>

                    {/* Hover Actions */}
                    <div className="absolute inset-0 bg-black/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center gap-2 rounded-xl backdrop-blur-sm">
                      <label htmlFor="end-upload" className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] cursor-pointer transition-colors shadow-lg">
                        <Upload className="w-3.5 h-3.5" />
                      </label>
                      <button
                        onClick={() => {
                          setEndImage(null)
                        }}
                        className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] transition-colors shadow-lg"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                )}

                {/* Reference Image Upload - 조건부 표시 */}
                {shouldShowReferenceButton() && (
                  isNanoBananaModel() ? (
                    // Nano-Banana 모델: 10개의 참조 버튼 (2줄 x 5열 그리드)
                    <div className="flex-shrink-0">
                      <div className="grid grid-cols-5 grid-rows-2 gap-1.5">
                        {Array.from({ length: 10 }, (_, index) => (
                          <div
                            key={index}
                            className="relative group"
                            onDragOver={(e) => handleDragOver(e, `reference-${index}`)}
                            onDragLeave={handleDragLeave}
                            onDrop={(e) => handleDrop(e, `reference-${index}`)}
                          >
                            <input
                              type="file"
                              accept="image/*"
                              onChange={(e) => handleImageUpload(e, 'reference', index)}
                              className="hidden"
                              id={`ref-upload-${index}`}
                            />
                            <label
                              htmlFor={`ref-upload-${index}`}
                              className={`block w-[53px] h-[53px] box-border rounded border border-dashed cursor-pointer transition-all flex items-center justify-center overflow-hidden active:scale-95 ${referenceImages[index]
                                ? 'border-[#FFD900] bg-[#FFD900]/10 hover:bg-[#FFD900]/20'
                                : 'border-white/20 bg-white/5 hover:border-white/40 hover:bg-white/10'
                                } ${dragOverTarget === `reference-${index}` ? 'ring-1 ring-[#FFD900] scale-110' : ''
                                }`}
                              onDragOver={(e) => {
                                e.preventDefault()
                                e.stopPropagation()
                                handleDragOver(e, `reference-${index}`)
                              }}
                              onDragLeave={(e) => {
                                e.preventDefault()
                                e.stopPropagation()
                                handleDragLeave(e)
                              }}
                              onDrop={(e) => {
                                e.preventDefault()
                                e.stopPropagation()
                                handleDrop(e, `reference-${index}`)
                              }}
                            >
                              {referenceImages[index] ? (
                                <img
                                  key={`ref-${index}-${referenceImages[index]?.substring(0, 50)}`}
                                  src={referenceImages[index]}
                                  alt={`Ref ${index + 1}`}
                                  className="w-full h-full object-cover"
                                  style={{ display: 'block' }}
                                  onError={(e) => {
                                    console.error('Failed to load reference image', index)
                                    console.error('Image src type:', typeof referenceImages[index])
                                    console.error('Image src length:', referenceImages[index]?.length)
                                    console.error('Image src preview:', referenceImages[index]?.substring(0, 100))
                                    console.error('Is base64:', referenceImages[index]?.startsWith('data:image'))
                                  }}
                                  onLoad={(e) => {
                                    console.log('✅ Reference image loaded successfully', index)
                                    console.log('Image src type:', typeof referenceImages[index])
                                    console.log('Image src length:', referenceImages[index]?.length)
                                    console.log('Image src preview:', referenceImages[index]?.substring(0, 50) + '...')
                                    console.log('Is base64:', referenceImages[index]?.startsWith('data:image'))
                                    console.log('Image dimensions:', e.target.naturalWidth, 'x', e.target.naturalHeight)
                                  }}
                                />
                              ) : (
                                <Upload className="w-4 h-4 text-gray-300" />
                              )}
                            </label>

                            {/* Hover Actions - 작은 버튼용 */}
                            {referenceImages[index] && (
                              <button
                                onClick={(e) => {
                                  e.stopPropagation()
                                  const newReferenceImages = [...referenceImages]
                                  newReferenceImages[index] = null
                                  setReferenceImages(newReferenceImages)
                                }}
                                className="absolute -top-1 -right-1 w-4 h-4 bg-red-500 text-white rounded-full opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center text-[10px] hover:bg-red-600"
                                title="제거"
                              >
                                <X className="w-2.5 h-2.5" />
                              </button>
                            )}
                          </div>
                        ))}
                      </div>
                    </div>
                  ) : (
                    // 일반 모델: 단일 참조 이미지 버튼
                    <div
                      className="relative flex-shrink-0 group"
                      onDragOver={(e) => handleDragOver(e, 'reference')}
                      onDragLeave={handleDragLeave}
                      onDrop={(e) => handleDrop(e, 'reference')}
                    >
                      <input
                        type="file"
                        accept="image/*"
                        onChange={(e) => handleImageUpload(e, 'reference')}
                        className="hidden"
                        id="ref-upload"
                      />
                      <label
                        htmlFor="ref-upload"
                        className={`block w-28 h-28 box-border rounded-xl border border-dashed cursor-pointer transition-all flex flex-col items-center justify-center overflow-hidden active:scale-95 ${referenceImage
                          ? 'border-[#FFD900] bg-[#FFD900]/10 hover:bg-[#FFD900]/20'
                          : 'border-white/20 bg-white/5 hover:border-white/40 hover:bg-white/10'
                          } ${dragOverTarget === 'reference' ? 'ring-2 ring-[#FFD900] ring-offset-2 ring-offset-black scale-105' : ''
                          }`}
                        onDragOver={(e) => {
                          e.preventDefault()
                          e.stopPropagation()
                          handleDragOver(e, 'reference')
                        }}
                        onDragLeave={(e) => {
                          e.preventDefault()
                          e.stopPropagation()
                          handleDragLeave(e)
                        }}
                        onDrop={(e) => {
                          e.preventDefault()
                          e.stopPropagation()
                          handleDrop(e, 'reference')
                        }}
                      >
                        {referenceImage ? (
                          <img
                            key={referenceImage?.substring(0, 50)}
                            src={referenceImage}
                            alt="Ref"
                            className="w-full h-full object-cover"
                            style={{ display: 'block' }}
                            onError={(e) => {
                              console.error('Failed to load reference image')
                              console.error('Image src type:', typeof referenceImage)
                              console.error('Image src length:', referenceImage?.length)
                              console.error('Image src preview:', referenceImage?.substring(0, 100))
                              console.error('Is base64:', referenceImage?.startsWith('data:image'))
                              toast.error('이미지를 불러올 수 없습니다.')
                            }}
                            onLoad={(e) => {
                              console.log('✅ Reference image loaded successfully')
                              console.log('Image src type:', typeof referenceImage)
                              console.log('Image src length:', referenceImage?.length)
                              console.log('Image src preview:', referenceImage?.substring(0, 50) + '...')
                              console.log('Is base64:', referenceImage?.startsWith('data:image'))
                              console.log('Image dimensions:', e.target.naturalWidth, 'x', e.target.naturalHeight)
                            }}
                          />
                        ) : (
                          <>
                            <Upload className="w-5 h-5 text-gray-300 mb-1 group-hover:text-white transition-colors" />
                            <span className="text-[10px] text-gray-300 text-center px-1 group-hover:text-white transition-colors">{t('common.ref')}</span>
                          </>
                        )}
                      </label>

                      {/* Hover Actions */}
                      <div className="absolute inset-0 bg-black/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center gap-2 rounded-xl backdrop-blur-sm">
                        <label htmlFor="ref-upload" className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] cursor-pointer transition-colors shadow-lg">
                          <Upload className="w-3.5 h-3.5" />
                        </label>
                        <button
                          onClick={() => {
                            setHistoryType('reference')
                            setShowHistory(true)
                          }}
                          className="p-1.5 bg-white rounded-full text-black hover:bg-[#FFD900] transition-colors shadow-lg"
                        >
                          <History className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  )
                )}
              </div>

              {/* Prompt Area */}
              <div className="flex-1 flex gap-3">
                <div className="relative flex-1">
                  <textarea
                    value={prompt}
                    onChange={(e) => setPrompt(e.target.value)}
                    placeholder={t('generation.prompt-placeholder')}
                    className="w-full h-full min-h-[100px] px-4 py-3 rounded-xl border border-white/10 bg-white/5 text-white placeholder-gray-500 resize-none focus:ring-1 focus:ring-[#FFD900] focus:border-[#FFD900] transition-all text-sm pr-20 overflow-y-auto"
                    style={{ scrollbarWidth: 'thin', scrollbarColor: '#52525b transparent' }}
                    onKeyDown={(e) => {
                      if (e.ctrlKey && e.key === 'Enter') {
                        handleGenerate()
                      }
                    }}
                  />
                  <style>{`
                      textarea::-webkit-scrollbar {
                        width: 8px;
                      }
                      textarea::-webkit-scrollbar-track {
                        background: transparent;
                      }
                      textarea::-webkit-scrollbar-thumb {
                        background-color: #cbd5e1;
                        border-radius: 4px;
                      }
                      textarea::-webkit-scrollbar-thumb:hover {
                        background-color: #94a3b8;
                      }
                    `}</style>
                  <button
                    onClick={handleTranslatePrompt}
                    disabled={isTranslating || !prompt.trim()}
                    className="absolute bottom-3 right-3 p-1.5 hover:bg-muted rounded-md text-muted-foreground hover:text-foreground transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                    title="한글을 영어로 번역"
                  >
                    {isTranslating ? (
                      <Languages className="w-4 h-4 animate-pulse" />
                    ) : (
                      <FileText className="w-4 h-4" />
                    )}
                  </button>
                </div>

                {/* Tool Buttons - 오른쪽으로 이동 */}
                {isNanoBananaModel() && (
                  <div className="flex flex-col justify-center gap-2">
                    <button
                      onClick={() => setShowCameraPreset(true)}
                      className={`w-8 h-8 flex items-center justify-center rounded-lg border transition-all hover:scale-110 shadow-sm hover:shadow-md ${cameraPreset
                        ? 'border-blue-500 bg-blue-500/20 text-blue-400'
                        : 'border-white/20 bg-white/5 text-gray-400 hover:border-blue-500 hover:text-blue-400'
                        }`}
                      title="Camera"
                    >
                      <Camera className="w-4 h-4" />
                    </button>
                    <button
                      onClick={() => setShowLightingPreset(true)}
                      className={`w-8 h-8 flex items-center justify-center rounded-lg border transition-all hover:scale-110 shadow-sm hover:shadow-md ${lightingPreset
                        ? 'border-yellow-500 bg-yellow-500/20 text-yellow-400'
                        : 'border-white/20 bg-white/5 text-gray-400 hover:border-yellow-500 hover:text-yellow-400'
                        }`}
                      title="Lighting"
                    >
                      <Lightbulb className="w-4 h-4" />
                    </button>
                    <button
                      onClick={() => setShowActionPreset(true)}
                      className={`w-8 h-8 flex items-center justify-center rounded-lg border transition-all hover:scale-110 shadow-sm hover:shadow-md ${actionPreset
                        ? 'border-green-500 bg-green-500/20 text-green-400'
                        : 'border-white/20 bg-white/5 text-gray-400 hover:border-green-500 hover:text-green-400'
                        }`}
                      title="Action"
                    >
                      <User className="w-4 h-4" />
                    </button>
                  </div>
                )}

                <button
                  onClick={handleGenerate}
                  disabled={generateMutation.isPending}
                  className="w-28 bg-gradient-to-br from-[#FFD900] to-[#E6C200] hover:from-[#FFD900]/90 hover:to-[#E6C200]/90 text-black font-bold rounded-2xl shadow-lg hover:shadow-xl hover:scale-[1.02] active:scale-95 transition-all disabled:opacity-50 disabled:cursor-not-allowed flex flex-col items-center justify-center gap-1"
                >
                  {generateMutation.isPending ? (
                    <Sparkles className="w-6 h-6 animate-spin" />
                  ) : (
                    <Sparkles className="w-6 h-6" />
                  )}
                  <span className="text-xs font-normal opacity-80">{getModelCreditCost()} 크레딧</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Image Preview Dialog */}
      {showImageDialog && selectedImage && (() => {
        // 비디오 비율에 따라 레이아웃 결정
        const isVideo = selectedImage.mode === 'video'
        const videoAspectRatio = isVideo ? getVideoAspectRatio(selectedImage) : null
        const isPortraitVideo = isVideo && videoAspectRatio && videoAspectRatio < 1
        // 세로 비디오(9:16 등)는 세로 레이아웃, 가로 비디오(16:9 등)는 가로 레이아웃
        const layoutDirection = isPortraitVideo ? 'flex-col' : 'flex-col md:flex-row'
        const infoPanelWidth = isPortraitVideo ? 'w-full' : 'w-full md:w-96'
        const infoPanelBorder = isPortraitVideo ? 'border-t' : 'border-l'

        return (
          <div
            className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center z-[100] p-4"
            onClick={(e) => {
              // 배경 클릭 시 다이얼로그 닫기
              if (e.target === e.currentTarget) {
                setShowImageDialog(false)
              }
            }}
            onWheel={(e) => {
              // 다이얼로그 외부에서 휠 이벤트가 발생하면 배경 스크롤 방지
              e.stopPropagation()
            }}
          >
            <div
              className={`bg-background rounded-2xl max-w-5xl w-full max-h-[90vh] overflow-hidden ${layoutDirection} shadow-2xl border border-[#FFD900]/20`}
              onWheel={(e) => {
                // 다이얼로그 내부 휠 이벤트는 정상 처리 (스크롤 가능)
                e.stopPropagation()
              }}
            >
              {/* Image View */}
              <div className={`flex-1 bg-black/90 flex items-center justify-center relative ${isPortraitVideo ? 'min-h-[60vh]' : 'min-h-[400px]'}`}>
                {selectedImage.mode === 'video' ? (
                  <VideoPlayerDialog
                    key={`dialog-${selectedImage.id}-${selectedImage.hlsPlaylistUrl || selectedImage.fileUrl}`}
                    hlsPlaylistUrl={selectedImage.hlsPlaylistUrl}
                    fallbackUrl={getVideoUrl(selectedImage)}
                    itemId={selectedImage.id}
                    thumbnailUrl={selectedImage.thumbnailUrl ? getImageUrl(selectedImage.thumbnailUrl, selectedImage.isS3) : null}
                  />
                ) : (
                  <div className="w-full h-full flex items-center justify-center p-4">
                    <img
                      src={getImageUrl(selectedImage.fileUrl || selectedImage.thumbnailUrl, selectedImage.isS3)}
                      alt="Generated"
                      className="max-w-full max-h-full w-auto h-auto object-contain"
                    />
                  </div>
                )}

                <button
                  onClick={() => setShowImageDialog(false)}
                  className="absolute top-4 right-4 p-2 bg-black/50 text-white rounded-full hover:bg-black/70 backdrop-blur-sm z-20"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>

              {/* Info Panel */}
              <div className={`${infoPanelWidth} p-6 bg-background flex flex-col ${infoPanelBorder} border-border`}>
                <div className="flex items-center justify-between mb-6">
                  <h2 className="text-lg font-bold">Detail View</h2>
                  <div className="flex space-x-2">
                    <button
                      onClick={() => {
                        if (!selectedImage.isSample) {
                          favoriteMutation.mutate(selectedImage.id)
                        } else {
                          toast.info('샘플 이미지는 좋아요할 수 없습니다.')
                        }
                      }}
                      className={`p-2 border rounded-lg hover:bg-accent transition-colors ${selectedImage.isFavorite ? 'bg-red-50 text-red-500 border-red-200' : ''
                        }`}
                      title={selectedImage.isFavorite ? '좋아요 취소' : '좋아요'}
                    >
                      <Heart className={`w-4 h-4 ${selectedImage.isFavorite ? 'fill-current' : ''}`} />
                    </button>
                    <button
                      onClick={() => handleDownload(selectedImage)}
                      className="p-2 border rounded-lg hover:bg-accent transition-colors"
                      title="다운로드"
                    >
                      <Download className="w-4 h-4" />
                    </button>
                  </div>
                </div>

                <div className="space-y-6 flex-1 overflow-y-auto">
                  <div>
                    <h3 className="text-sm font-medium text-muted-foreground mb-2">Prompt</h3>
                    <div className="bg-muted/50 p-3 rounded-lg text-sm relative group">
                      <p className="pr-8">{selectedImage.prompt}</p>
                      <button
                        onClick={handleCopyPrompt}
                        className="absolute top-2 right-2 p-1 text-muted-foreground hover:text-foreground opacity-0 group-hover:opacity-100 transition-opacity"
                      >
                        <Copy className="w-4 h-4" />
                      </button>
                    </div>
                  </div>

                  <div>
                    <h3 className="text-sm font-medium text-muted-foreground mb-2">Model</h3>
                    <div className="flex items-center space-x-2">
                      <div className="px-3 py-1 bg-blue-100 text-blue-700 rounded-full text-xs font-medium">
                        {selectedImage.model || 'Unknown'}
                      </div>
                    </div>
                  </div>
                </div>

                <div className="mt-6 pt-6 border-t space-y-2">
                  <button
                    onClick={handleUseImage}
                    className="w-full bg-[#FFD900] hover:bg-[#E6C200] text-black font-bold py-3 rounded-xl shadow-md transition-all flex items-center justify-center space-x-2"
                  >
                    <Sparkles className="w-4 h-4" />
                    <span>Use this settings</span>
                  </button>
                  {selectedImage && selectedImage.mode === 'image' && (
                    <button
                      onClick={handleUpscaleWithPro}
                      className="w-full bg-purple-600 hover:bg-purple-700 text-white font-bold py-3 rounded-xl shadow-md transition-all flex items-center justify-center space-x-2"
                    >
                      <Sparkles className="w-4 h-4" />
                      <span>Pro로 고품질 재생성</span>
                    </button>
                  )}
                </div>
              </div>
            </div>
          </div>
        )
      })()}

      {/* Dialogs */}
      <ModelOptionsDialog
        isOpen={showOptions}
        onClose={() => setShowOptions(false)}
        aspectRatio={aspectRatio}
        onAspectRatioChange={setAspectRatio}
        activeTab={activeTab}
        selectedModel={selectedModel}
        onOptionsChange={setHailuoOptions}
        onModelChange={(newModel) => {
          // 모델 변경 시 참조 이미지 초기화
          const wasNanoBanana = isNanoBananaModel()
          setSelectedModel(newModel)
          const isNowNanoBanana = newModel === 'nano-banana' || newModel === 'nano-banana-pro'

          // Nano-Banana 모델 간 전환 시에는 유지, 다른 모델로 변경 시 초기화
          if (wasNanoBanana !== isNowNanoBanana) {
            if (isNowNanoBanana) {
              // 일반 모델에서 Nano-Banana로 변경: 단일 참조 이미지를 배열로 변환
              if (referenceImage) {
                const newReferenceImages = Array(10).fill(null)
                newReferenceImages[0] = referenceImage
                setReferenceImages(newReferenceImages)
                setReferenceImage(null)
              } else {
                setReferenceImages(Array(10).fill(null))
              }
            } else {
              // Nano-Banana에서 일반 모델로 변경: 배열의 첫 번째 이미지를 단일 참조 이미지로
              const firstImage = referenceImages.find(img => img !== null)
              if (firstImage) {
                setReferenceImage(firstImage)
              } else {
                setReferenceImage(null)
              }
              setReferenceImages(Array(10).fill(null))
            }
          }
        }}
      />

      <HistoryDialog
        isOpen={showHistory}
        onClose={() => setShowHistory(false)}
        onSelectImage={(url) => {
          const absoluteUrl = getAbsoluteImageUrl(url)
          if (historyType === 'main') {
            setUploadedImage(absoluteUrl)
          } else {
            if (isNanoBananaModel()) {
              // Nano-Banana 모델: 첫 번째 빈 슬롯에 추가
              const firstEmptyIndex = referenceImages.findIndex(img => img === null)
              if (firstEmptyIndex !== -1) {
                const newReferenceImages = [...referenceImages]
                newReferenceImages[firstEmptyIndex] = absoluteUrl
                setReferenceImages(newReferenceImages)
              } else {
                // 모든 슬롯이 차있으면 첫 번째 슬롯에 교체
                const newReferenceImages = [...referenceImages]
                newReferenceImages[0] = absoluteUrl
                setReferenceImages(newReferenceImages)
              }
            } else {
              setReferenceImage(absoluteUrl)
            }
          }
        }}
        type={historyType}
      />

      <CameraPresetDialog
        isOpen={showCameraPreset}
        onClose={() => setShowCameraPreset(false)}
        onApply={(preset) => {
          setCameraPreset(preset)
          // localStorage에 저장
          try {
            if (preset && Object.values(preset).some(v => v !== null)) {
              localStorage.setItem('nano-banana-camera-preset', JSON.stringify(preset))
              console.log('💾 카메라 프리셋 저장됨:', preset)
            } else {
              localStorage.removeItem('nano-banana-camera-preset')
            }
          } catch (error) {
            console.error('Failed to save camera preset:', error)
          }
          toast.success(t('toast.preset-applied'))
        }}
        initialPreset={cameraPreset}
      />

      <LightingPresetDialog
        isOpen={showLightingPreset}
        onClose={() => setShowLightingPreset(false)}
        onApply={(preset) => {
          setLightingPreset(preset)
          // localStorage에 저장
          try {
            if (preset && Object.values(preset).some(v => v !== null)) {
              localStorage.setItem('nano-banana-lighting-preset', JSON.stringify(preset))
              console.log('💾 조명 프리셋 저장됨:', preset)
            } else {
              localStorage.removeItem('nano-banana-lighting-preset')
            }
          } catch (error) {
            console.error('Failed to save lighting preset:', error)
          }
          toast.success(t('toast.preset-applied'))
        }}
        initialPreset={lightingPreset}
      />

      <ActionPresetDialog
        isOpen={showActionPreset}
        onClose={() => setShowActionPreset(false)}
        onApply={(preset) => {
          setActionPreset(preset)
          // localStorage에 저장
          try {
            if (preset && Object.values(preset).some(v => v !== null)) {
              localStorage.setItem('nano-banana-action-preset', JSON.stringify(preset))
              console.log('💾 액션 프리셋 저장됨:', preset)
            } else {
              localStorage.removeItem('nano-banana-action-preset')
            }
          } catch (error) {
            console.error('Failed to save action preset:', error)
          }
          toast.success(t('toast.preset-applied'))
        }}
        initialPreset={actionPreset}
      />
    </div>
  )
}

