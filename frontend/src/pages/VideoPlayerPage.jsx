import { useState, useEffect, useRef } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Heart, Share2, Download, Edit, Trash2 } from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import api from '../lib/api'
import VideoPlayer from '../components/VideoPlayer'

export default function VideoPlayerPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [isEditing, setIsEditing] = useState(false)
  const [editTitle, setEditTitle] = useState('')
  const [editDescription, setEditDescription] = useState('')
  const [editCategory, setEditCategory] = useState('')
  const [editTags, setEditTags] = useState('')

  const { data: video, isLoading } = useQuery({
    queryKey: ['video', id],
    queryFn: async () => {
      const res = await api.get(`/videos/${id}`)
      return res.data
    },
    enabled: !!id && isAuthenticated,
  })

  const { data: categories } = useQuery({
    queryKey: ['video-categories'],
    queryFn: async () => {
      const res = await api.get('/video-categories')
      return res.data
    },
  })

  useEffect(() => {
    if (video) {
      setEditTitle(video.title)
      setEditDescription(video.description || '')
      setEditCategory(video.category || '')
      setEditTags(video.tags || '')
    }
  }, [video])

  const updateMutation = useMutation({
    mutationFn: async (data) => {
      const res = await api.put(`/videos/${id}`, data)
      return res.data
    },
    onSuccess: () => {
      toast.success(t('video.updated'))
      queryClient.invalidateQueries(['video', id])
      setIsEditing(false)
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('video.update-failed'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: async () => {
      await api.delete(`/videos/${id}`)
    },
    onSuccess: () => {
      toast.success(t('video.deleted'))
      navigate('/videos')
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('video.delete-failed'))
    },
  })

  const likeMutation = useMutation({
    mutationFn: async () => {
      // 좋아요 API 호출 (구현 필요)
      return { likes: (video.likes || 0) + 1 }
    },
    onSuccess: () => {
      queryClient.invalidateQueries(['video', id])
    },
  })

  const handleUpdate = () => {
    updateMutation.mutate({
      title: editTitle,
      description: editDescription,
      category: editCategory,
      tags: editTags,
    })
  }

  const handleDownload = () => {
    // 다운로드 시작
    window.open(`/api/videos/${id}/download`, '_blank')
  }

  if (isLoading) {
    return (
      <div className="container mx-auto px-4 py-8">
        <div className="text-center py-12">{t('video.loading')}</div>
      </div>
    )
  }

  if (!video) {
    return (
      <div className="container mx-auto px-4 py-8">
        <div className="text-center py-12">{t('video.not-found')}</div>
      </div>
    )
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
        {/* 비디오 플레이어 */}
        <div className="lg:col-span-2">
          <div className="bg-black rounded-lg aspect-video mb-4 relative overflow-hidden">
            {video.status === 'processing' ? (
              <div className="w-full h-full flex items-center justify-center text-white">
                <div className="text-center">
                  <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-white mx-auto mb-4"></div>
                  <p>{t('video.hls-converting')}</p>
                </div>
              </div>
            ) : (
              <VideoPlayer
                hlsPlaylistUrl={video.hlsPlaylistUrl}
                originalFileUrl={video.originalFileUrl}
                thumbnailUrl={video.thumbnailUrl}
              />
            )}
          </div>

          {/* 동영상 정보 */}
          <div className="bg-white rounded-lg border p-6">
            {isEditing ? (
              <div className="space-y-4">
                <div>
                  <label className="block text-sm font-medium mb-1">{t('video.title')}</label>
                  <input
                    type="text"
                    value={editTitle}
                    onChange={(e) => setEditTitle(e.target.value)}
                    className="w-full px-3 py-2 border rounded-md"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium mb-1">{t('video.description')}</label>
                  <textarea
                    value={editDescription}
                    onChange={(e) => setEditDescription(e.target.value)}
                    rows={4}
                    className="w-full px-3 py-2 border rounded-md"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium mb-1">{t('video.category')}</label>
                  <select
                    value={editCategory}
                    onChange={(e) => setEditCategory(e.target.value)}
                    className="w-full px-3 py-2 border rounded-md"
                  >
                    {categories?.map((cat) => (
                      <option key={cat.id} value={cat.name}>
                        {cat.name}
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-sm font-medium mb-1">{t('video.tags')}</label>
                  <input
                    type="text"
                    value={editTags}
                    onChange={(e) => setEditTags(e.target.value)}
                    placeholder={t('video.tags-placeholder')}
                    className="w-full px-3 py-2 border rounded-md"
                  />
                </div>
                <div className="flex space-x-2">
                  <button
                    onClick={handleUpdate}
                    className="px-4 py-2 bg-blue-600 text-white rounded-md hover:bg-blue-700"
                  >
                    {t('video.save')}
                  </button>
                  <button
                    onClick={() => setIsEditing(false)}
                    className="px-4 py-2 border rounded-md hover:bg-gray-50"
                  >
                    {t('video.cancel')}
                  </button>
                </div>
              </div>
            ) : (
              <>
                <h1 className="text-2xl font-bold mb-2">{video.title}</h1>
                <div className="flex items-center space-x-4 text-sm text-gray-600 mb-4">
                  <span>{t('video.views')} {video.views || 0}</span>
                  <span>•</span>
                  <span>{t('video.likes')} {video.likes || 0}</span>
                  <span>•</span>
                  <span>{new Date(video.createdAt).toLocaleDateString()}</span>
                </div>
                {video.description && (
                  <p className="text-gray-700 mb-4">{video.description}</p>
                )}
                {video.tags && (
                  <div className="flex flex-wrap gap-2 mb-4">
                    {video.tags.split(',').map((tag, index) => (
                      <span
                        key={index}
                        className="px-2 py-1 bg-gray-100 text-gray-700 rounded text-sm"
                      >
                        {tag.trim()}
                      </span>
                    ))}
                  </div>
                )}
                <div className="flex items-center space-x-2">
                  <button
                    onClick={() => likeMutation.mutate()}
                    className="flex items-center space-x-2 px-4 py-2 border rounded-md hover:bg-gray-50"
                  >
                    <Heart className="w-4 h-4" />
                    <span>{t('video.like')}</span>
                  </button>
                  <button
                    onClick={handleDownload}
                    className="flex items-center space-x-2 px-4 py-2 border rounded-md hover:bg-gray-50"
                  >
                    <Download className="w-4 h-4" />
                    <span>{t('video.download')}</span>
                  </button>
                  <button
                    onClick={() => setIsEditing(true)}
                    className="flex items-center space-x-2 px-4 py-2 border rounded-md hover:bg-gray-50"
                  >
                    <Edit className="w-4 h-4" />
                    <span>{t('video.edit')}</span>
                  </button>
                  <button
                    onClick={() => {
                      if (confirm(t('video.delete-confirm'))) {
                        deleteMutation.mutate()
                      }
                    }}
                    className="flex items-center space-x-2 px-4 py-2 border border-red-300 text-red-600 rounded-md hover:bg-red-50"
                  >
                    <Trash2 className="w-4 h-4" />
                    <span>{t('video.delete')}</span>
                  </button>
                </div>
              </>
            )}
          </div>
        </div>

        {/* 사이드바 */}
        <div className="space-y-4">
          <div className="bg-white rounded-lg border p-4">
            <h3 className="font-semibold mb-2">{t('video.info')}</h3>
            <div className="space-y-2 text-sm">
              <div className="flex justify-between">
                <span className="text-gray-600">{t('video.status')}</span>
                <span className={`font-medium ${
                  video.status === 'ready' ? 'text-green-600' :
                  video.status === 'processing' ? 'text-yellow-600' :
                  video.status === 'uploading' ? 'text-blue-600' : 'text-red-600'
                }`}>
                  {video.status === 'ready' ? t('video.ready') :
                   video.status === 'processing' ? t('video.processing') :
                   video.status === 'uploading' ? t('video.uploading') : t('video.failed')}
                </span>
              </div>
              {video.duration && (
                <div className="flex justify-between">
                  <span className="text-gray-600">{t('video.length')}</span>
                  <span>{Math.floor(video.duration / 60)}:{(video.duration % 60).toString().padStart(2, '0')}</span>
                </div>
              )}
              {video.width && video.height && (
                <div className="flex justify-between">
                  <span className="text-gray-600">{t('video.resolution')}</span>
                  <span>{video.width}x{video.height}</span>
                </div>
              )}
              {video.fileSize && (
                <div className="flex justify-between">
                  <span className="text-gray-600">{t('video.file-size')}</span>
                  <span>{(video.fileSize / 1024 / 1024).toFixed(2)} MB</span>
                </div>
              )}
              {video.codec && (
                <div className="flex justify-between">
                  <span className="text-gray-600">{t('video.codec')}</span>
                  <span>{video.codec}</span>
                </div>
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

