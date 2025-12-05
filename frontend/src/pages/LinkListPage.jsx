import { useState, useEffect } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import api from '../lib/api'
import { useAuthStore } from '../store/authStore'
import { 
  Image as ImageIcon, 
  Video, 
  Mic, 
  Sparkles,
  Play,
  Heart,
  Download,
  Copy,
  Trash2,
  Filter,
  Search
} from 'lucide-react'

export default function LinkListPage() {
  const navigate = useNavigate()
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [selectedCategory, setSelectedCategory] = useState(null)
  const [resourceType, setResourceType] = useState('all') // all, image, video
  const [searchQuery, setSearchQuery] = useState('')

  // 카테고리 목록 조회
  const { data: categories } = useQuery({
    queryKey: ['video-categories'],
    queryFn: async () => {
      const res = await api.get('/video-categories')
      return res.data
    },
  })

  // 비디오 목록 조회
  const { data: videos } = useQuery({
    queryKey: ['videos', selectedCategory, resourceType, searchQuery],
    queryFn: async () => {
      if (!isAuthenticated) return []
      const params = new URLSearchParams()
      if (selectedCategory) params.append('category', selectedCategory)
      if (resourceType !== 'all') params.append('type', resourceType)
      if (searchQuery) params.append('search', searchQuery)
      const res = await api.get(`/videos?${params.toString()}`)
      return res.data
    },
    enabled: isAuthenticated,
  })

  // 에셋 목록 조회
  const { data: assets } = useQuery({
    queryKey: ['assets', selectedCategory, resourceType, searchQuery],
    queryFn: async () => {
      if (!isAuthenticated) return []
      const params = new URLSearchParams()
      if (resourceType === 'image') params.append('mode', 'image')
      if (resourceType === 'video') params.append('mode', 'video')
      const res = await api.get(`/assets?${params.toString()}`)
      return res.data || []
    },
    enabled: isAuthenticated,
  })

  // 통합 리소스 목록 (비디오 + 에셋)
  const resources = [
    ...(videos || []).map(v => ({ ...v, type: 'video', id: `video-${v.id}` })),
    ...(assets || []).map(a => ({ ...a, type: 'asset', id: `asset-${a.id}` }))
  ].sort((a, b) => {
    const dateA = new Date(a.createdAt || 0)
    const dateB = new Date(b.createdAt || 0)
    return dateB - dateA
  })

  const handleCategoryClick = (categoryName) => {
    setSelectedCategory(categoryName === selectedCategory ? null : categoryName)
  }

  const handleResourceClick = (resource) => {
    if (resource.type === 'video') {
      navigate(`/videos/${resource.id}`)
    } else {
      // 에셋은 모달이나 상세 페이지로 이동
      console.log('Asset clicked:', resource)
    }
  }

  return (
    <div className="min-h-screen bg-gray-50">
      <div className="flex">
        {/* 사이드바 */}
        <aside className="w-64 bg-white border-r border-gray-200 min-h-screen p-4">
          {/* 로고 */}
          <Link to="/" className="flex items-center mb-8">
            <img 
              src="/shorts-creator-logo-text-only.svg" 
              alt="Shorts Creator" 
              className="h-7 w-auto"
            />
          </Link>

          {/* 카테고리 리스트 */}
          <div className="space-y-2">
            <h3 className="text-sm font-semibold text-gray-500 uppercase tracking-wider mb-4">
              {t('link.categories')}
            </h3>
            {categories && categories.length > 0 ? (
              categories.map((category) => (
                <button
                  key={category.id}
                  onClick={() => handleCategoryClick(category.name)}
                  className={`w-full text-left px-4 py-2 rounded-lg transition-colors ${
                    selectedCategory === category.name
                      ? 'bg-blue-100 text-blue-700 font-medium'
                      : 'text-gray-700 hover:bg-gray-100'
                  }`}
                >
                  <div className="flex items-center space-x-2">
                    {category.icon && (
                      <span className="text-lg">{category.icon}</span>
                    )}
                    <span>{category.name}</span>
                  </div>
                </button>
              ))
            ) : (
              <p className="text-sm text-gray-500 px-4">{t('link.no-categories')}</p>
            )}
          </div>

          {/* 리소스 타입 필터 */}
          <div className="mt-8 space-y-2">
            <h3 className="text-sm font-semibold text-gray-500 uppercase tracking-wider mb-4">
              {t('link.resource-type')}
            </h3>
            <button
              onClick={() => setResourceType('all')}
              className={`w-full text-left px-4 py-2 rounded-lg transition-colors ${
                resourceType === 'all'
                  ? 'bg-blue-100 text-blue-700 font-medium'
                  : 'text-gray-700 hover:bg-gray-100'
              }`}
            >
              {t('link.all')}
            </button>
            <button
              onClick={() => setResourceType('image')}
              className={`w-full text-left px-4 py-2 rounded-lg transition-colors ${
                resourceType === 'image'
                  ? 'bg-blue-100 text-blue-700 font-medium'
                  : 'text-gray-700 hover:bg-gray-100'
              }`}
            >
              <div className="flex items-center space-x-2">
                <ImageIcon className="w-4 h-4" />
                <span>{t('link.image')}</span>
              </div>
            </button>
            <button
              onClick={() => setResourceType('video')}
              className={`w-full text-left px-4 py-2 rounded-lg transition-colors ${
                resourceType === 'video'
                  ? 'bg-blue-100 text-blue-700 font-medium'
                  : 'text-gray-700 hover:bg-gray-100'
              }`}
            >
              <div className="flex items-center space-x-2">
                <Video className="w-4 h-4" />
                <span>{t('link.video')}</span>
              </div>
            </button>
          </div>
        </aside>

        {/* 메인 컨텐츠 */}
        <main className="flex-1 p-8">
          {/* 헤더 */}
          <div className="mb-6">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">{t('link.title')}</h1>
            <p className="text-gray-600">
              {selectedCategory ? `${selectedCategory} ${t('link.category-resources')}` : t('link.all-resources')}
            </p>
          </div>

          {/* 검색 바 */}
          <div className="mb-6">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 w-5 h-5" />
              <input
                type="text"
                placeholder={t('link.search-placeholder')}
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="w-full pl-10 pr-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-blue-500 focus:border-transparent"
              />
            </div>
          </div>

          {/* 리소스 그리드 */}
          {!isAuthenticated ? (
            <div className="text-center py-12">
              <p className="text-gray-500 mb-4">{t('link.login-required')}</p>
              <Link
                to="/login"
                className="inline-block px-6 py-2 bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition-colors"
              >
                {t('link.login')}
              </Link>
            </div>
          ) : resources.length === 0 ? (
            <div className="text-center py-12">
              <p className="text-gray-500">{t('link.no-resources')}</p>
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-6">
              {resources.map((resource) => (
                <div
                  key={resource.id}
                  className="bg-white rounded-lg border border-gray-200 overflow-hidden hover:shadow-lg transition-shadow cursor-pointer group"
                  onClick={() => handleResourceClick(resource)}
                >
                  {/* 썸네일 */}
                  <div className="relative aspect-video bg-gray-900 overflow-hidden">
                    {resource.thumbnailUrl || resource.fileUrl ? (
                      <img
                        src={resource.thumbnailUrl || resource.fileUrl}
                        alt={resource.title || resource.prompt}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                        onError={(e) => {
                          e.target.style.display = 'none'
                          const placeholder = e.target.nextElementSibling
                          if (placeholder) placeholder.style.display = 'flex'
                        }}
                      />
                    ) : null}
                    {(!resource.thumbnailUrl && !resource.fileUrl) && (
                      <div className="w-full h-full flex items-center justify-center">
                        {resource.type === 'video' ? (
                          <div className="text-center">
                            <Video className="w-12 h-12 text-gray-400 mx-auto mb-2" />
                            <div className="text-gray-500 text-xs">썸네일 생성 중...</div>
                          </div>
                        ) : (
                          <ImageIcon className="w-12 h-12 text-gray-400" />
                        )}
                      </div>
                    )}
                    {resource.type === 'video' && (
                      <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
                        <Play className="w-12 h-12 text-white opacity-0 group-hover:opacity-100 transition-opacity" />
                      </div>
                    )}
                  </div>

                  {/* 정보 */}
                  <div className="p-4">
                    <h3 className="font-semibold text-gray-900 mb-1 line-clamp-2">
                      {resource.title || resource.prompt || t('link.no-title')}
                    </h3>
                    {resource.description && (
                      <p className="text-sm text-gray-600 mb-2 line-clamp-2">
                        {resource.description}
                      </p>
                    )}
                    <div className="flex items-center justify-between text-xs text-gray-500">
                      <span>{resource.category || t('link.no-category')}</span>
                      {resource.createdAt && (
                        <span>
                          {new Date(resource.createdAt).toLocaleDateString('ko-KR')}
                        </span>
                      )}
                    </div>
                  </div>

                  {/* 액션 버튼 */}
                  <div className="px-4 pb-4 flex items-center space-x-2">
                    <button
                      onClick={(e) => {
                        e.stopPropagation()
                        // 즐겨찾기 토글
                      }}
                      className="p-2 hover:bg-gray-100 rounded transition-colors"
                    >
                      <Heart className="w-4 h-4 text-gray-400" />
                    </button>
                    <button
                      onClick={(e) => {
                        e.stopPropagation()
                        // 다운로드
                      }}
                      className="p-2 hover:bg-gray-100 rounded transition-colors"
                    >
                      <Download className="w-4 h-4 text-gray-400" />
                    </button>
                    <button
                      onClick={(e) => {
                        e.stopPropagation()
                        // 복사
                      }}
                      className="p-2 hover:bg-gray-100 rounded transition-colors"
                    >
                      <Copy className="w-4 h-4 text-gray-400" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </main>
      </div>
    </div>
  )
}

