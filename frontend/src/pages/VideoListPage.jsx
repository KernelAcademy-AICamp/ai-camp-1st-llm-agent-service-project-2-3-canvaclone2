import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Search, Filter, Play, Video, X } from 'lucide-react'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { useNavigate } from 'react-router-dom'
import api from '../lib/api'
import { toast } from 'sonner'

export default function VideoListPage() {
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [searchKeyword, setSearchKeyword] = useState('')
  const [selectedCategory, setSelectedCategory] = useState('')
  const [selectedStatus, setSelectedStatus] = useState('')
  const [convertingVideoIds, setConvertingVideoIds] = useState(new Set())

  const { data: videosRaw, isLoading } = useQuery({
    queryKey: ['videos', selectedCategory, searchKeyword, selectedStatus],
    queryFn: async () => {
      const params = new URLSearchParams()
      if (selectedCategory) params.append('category', selectedCategory)
      if (searchKeyword) params.append('keyword', searchKeyword)
      if (selectedStatus) params.append('status', selectedStatus)
      
      const res = await api.get(`/videos?${params.toString()}`)
      return res.data
    },
    enabled: isAuthenticated,
  })

  // videos 배열에서 중복 제거 (id 기반)
  const videos = videosRaw ? videosRaw.filter((video, index, self) => 
    index === self.findIndex(v => v.id === video.id)
  ) : []

  const { data: categories } = useQuery({
    queryKey: ['video-categories'],
    queryFn: async () => {
      const res = await api.get('/video-categories')
      return res.data
    },
  })

  // S3 직접 조회 제거 - DB의 assets 테이블만 사용
  // 인코딩 모달 기능 제거 (DB의 assets 테이블만 사용하도록 변경)

  // HLS 변환 요청
  const hlsConversionMutation = useMutation({
    mutationFn: async (videoId) => {
      const res = await api.post(`/videos/${videoId}/convert-hls`)
      return res.data
    },
    onSuccess: (data, videoId) => {
      toast.success('HLS 변환이 시작되었습니다.')
      setConvertingVideoIds(prev => {
        const newSet = new Set(prev)
        newSet.delete(videoId)
        return newSet
      })
      // 비디오 목록 새로고침
      queryClient.invalidateQueries(['videos'])
    },
    onError: (error, videoId) => {
      toast.error('HLS 변환 요청 실패: ' + (error.response?.data?.message || error.message))
      setConvertingVideoIds(prev => {
        const newSet = new Set(prev)
        newSet.delete(videoId)
        return newSet
      })
    },
  })

  const handleConvertHLS = (videoId) => {
    if (convertingVideoIds.has(videoId)) {
      return
    }
    setConvertingVideoIds(prev => new Set(prev).add(videoId))
    hlsConversionMutation.mutate(videoId)
  }

  if (!isAuthenticated) {
    return (
      <div className="container mx-auto px-4 py-8">
        <p className="text-center text-gray-600">{t('toast.login-required')}</p>
      </div>
    )
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="mb-8">
        <div className="flex items-center justify-between mb-4">
          <h1 className="text-3xl font-bold">{t('video.my-videos')}</h1>
        </div>
        
        {/* 검색 및 필터 */}
        <div className="flex flex-col md:flex-row gap-4 mb-6">
          <div className="flex-1 relative">
            <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 w-5 h-5" />
            <input
              type="text"
              value={searchKeyword}
              onChange={(e) => setSearchKeyword(e.target.value)}
              placeholder={t('video.search-placeholder')}
              className="w-full pl-10 pr-4 py-2 border rounded-md"
            />
          </div>
          
          <select
            value={selectedCategory}
            onChange={(e) => setSelectedCategory(e.target.value)}
            className="px-4 py-2 border rounded-md"
          >
            <option value="">{t('video.all-categories')}</option>
            {categories?.map((cat) => (
              <option key={cat.id} value={cat.name}>
                {cat.name}
              </option>
            ))}
          </select>
          
          <select
            value={selectedStatus}
            onChange={(e) => setSelectedStatus(e.target.value)}
            className="px-4 py-2 border rounded-md"
          >
            <option value="">{t('video.all-status')}</option>
            <option value="ready">{t('video.ready')}</option>
            <option value="uploading">{t('video.uploading')}</option>
            <option value="processing">{t('video.processing')}</option>
            <option value="failed">{t('video.failed')}</option>
          </select>
        </div>
      </div>

      {isLoading ? (
        <div className="text-center py-12 text-gray-500">{t('video.loading')}</div>
      ) : !videos || videos.length === 0 ? (
        <div className="text-center py-12 text-gray-500">
          <p>{t('video.empty')}</p>
          <button
            onClick={() => navigate('/videos/upload')}
            className="mt-4 bg-blue-600 text-white px-6 py-2 rounded-md hover:bg-blue-700"
          >
            {t('video.upload')}
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-6">
          {videos.map((video) => (
            <div
              key={video.id}
              className="bg-white rounded-lg border overflow-hidden hover:shadow-lg transition-shadow cursor-pointer group"
              onClick={() => navigate(`/videos/${video.id}`)}
            >
              {video.thumbnailUrl ? (
                <img
                  src={video.thumbnailUrl}
                  alt={video.title}
                  className="w-full h-48 object-cover group-hover:scale-105 transition-transform duration-300"
                  onError={(e) => {
                    e.target.style.display = 'none'
                    e.target.nextElementSibling.style.display = 'flex'
                  }}
                />
              ) : null}
              {!video.thumbnailUrl && (
                <div className="w-full h-48 bg-gray-900 flex items-center justify-center">
                  <div className="text-center">
                    <Play className="w-12 h-12 text-gray-400 mx-auto mb-2" />
                    <div className="text-gray-500 text-xs">썸네일 없음</div>
                  </div>
                </div>
              )}
              
              <div className="p-4">
                <h3 className="font-semibold mb-1 line-clamp-2">{video.title}</h3>
                <div className="flex items-center justify-between text-sm text-gray-500">
                  <span>{video.category}</span>
                  <span className={`px-2 py-1 rounded ${
                    video.status === 'ready' ? 'bg-green-100 text-green-700' :
                    video.status === 'processing' ? 'bg-yellow-100 text-yellow-700' :
                    video.status === 'uploading' ? 'bg-blue-100 text-blue-700' :
                    'bg-red-100 text-red-700'
                  }`}>
                    {video.status === 'ready' ? t('video.ready') :
                     video.status === 'processing' ? t('video.processing') :
                     video.status === 'uploading' ? t('video.uploading') : t('video.failed')}
                  </span>
                </div>
                {video.duration && (
                  <p className="text-xs text-gray-400 mt-2">
                    {Math.floor(video.duration / 60)}:{(video.duration % 60).toString().padStart(2, '0')}
                  </p>
                )}
                {/* HLS 생성 버튼 - HLS가 ready 상태가 아닌 경우에만 표시 */}
                {(!video.hlsPlaylistUrl || video.hlsPlaylistUrl === '' || video.hlsPlaylistUrl === null || video.status !== 'ready') && (
                  <button
                    onClick={(e) => {
                      e.stopPropagation()
                      handleConvertHLS(video.id)
                    }}
                    className="mt-2 w-full px-3 py-1.5 text-xs bg-green-600 text-white rounded hover:bg-green-700 transition-colors disabled:bg-gray-400 disabled:cursor-not-allowed"
                    disabled={convertingVideoIds.has(video.id) || video.status === 'processing' || video.status === 'uploading'}
                  >
                    {convertingVideoIds.has(video.id) ? '생성 중...' : 'HLS 생성'}
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

    </div>
  )
}

