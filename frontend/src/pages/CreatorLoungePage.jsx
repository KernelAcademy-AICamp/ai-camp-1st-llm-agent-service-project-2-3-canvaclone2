import { useState, useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Image as ImageIcon,
  Video,
  X,
  Heart,
  Download,
  Grid3x3,
  List,
  Play,
  ShoppingCart,
  Sparkles
} from 'lucide-react'
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import api from '../lib/api'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import Masonry from 'react-masonry-css'
import InfiniteScroll from 'react-infinite-scroll-component'
import HLSVideoPlayer from '../components/HLSVideoPlayer'
import Hls from 'hls.js'

// 비디오 플레이어 컴포넌트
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
                hls.startLoad()
                break
              case Hls.ErrorTypes.MEDIA_ERROR:
                hls.recoverMediaError()
                break
              default:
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

    if (video.error) {
      const errorCode = video.error.code
      const errorMessage = video.error.message
      setError(`비디오 재생 에러 (코드: ${errorCode}): ${errorMessage}`)
    }

    if (useHLS && hlsPlaylistUrl && fallbackUrl) {
      setUseHLS(false)
      setError(null)
      if (video) {
        if (hlsRef.current) {
          hlsRef.current.destroy()
          hlsRef.current = null
        }
        video.src = fallbackUrl
        video.load()
      }
    }
  }

  const is16x9 = aspectRatio && Math.abs(aspectRatio - 16/9) < 0.01
  
  return (
    <div className={is16x9 ? "relative w-full" : "relative w-full h-full bg-black"}>
      {thumbnailUrl && (
        <div 
          className={is16x9 ? "absolute inset-0 bg-cover bg-center pointer-events-none z-0 opacity-0" : "absolute inset-0 bg-cover bg-center pointer-events-none z-0"}
          style={{ 
            backgroundImage: `url(${thumbnailUrl})`,
            opacity: is16x9 ? 0 : (isLoading && !canPlay ? 0.9 : 0.3)
          }}
        />
      )}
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
        {!useHLS && fallbackUrl && (
          <source src={fallbackUrl} type="video/mp4" />
        )}
      </video>
    </div>
  )
}

// 다이얼로그용 비디오 플레이어 컴포넌트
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

export default function CreatorLoungePage() {
  const navigate = useNavigate()
  const { isAuthenticated, user, verifyToken } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const queryClient = useQueryClient()
  
  const [galleryFilter, setGalleryFilter] = useState('all') // 'all', 'image', 'video'
  const [viewMode, setViewMode] = useState('grid') // 'grid', 'list'
  const [selectedImage, setSelectedImage] = useState(null)
  const [showImageDialog, setShowImageDialog] = useState(false)

  // 다이얼로그가 열릴 때 배경 스크롤 방지
  useEffect(() => {
    if (showImageDialog) {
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

  const masonryBreakpoints = {
    default: 4,
    1280: 4,
    1024: 3,
    768: 2,
    0: 2,
  }

  // 이미지 URL 가져오기
  const getImageUrl = (url, isS3) => {
    if (!url) return ''
    if (isS3 || url.startsWith('http')) return url
    return url
  }

  // 비디오 URL 가져오기
  const getVideoUrl = (item) => {
    if (item.hlsPlaylistUrl) return item.hlsPlaylistUrl
    if (item.encodedFileUrl) return item.encodedFileUrl
    if (item.originalFileUrl) return item.originalFileUrl
    if (item.s3FileUrl) return item.s3FileUrl
    return item.fileUrl || ''
  }

  // Aspect ratio 값 계산
  const getAspectRatioValue = (ratio, item) => {
    if (!ratio) return 16/9
    const [w, h] = ratio.split(':').map(Number)
    if (w && h) return w / h
    return 16/9
  }

  // 비디오 aspectRatio 가져오기
  const getVideoAspectRatio = (item) => {
    return getAspectRatioValue(item.aspectRatio, item)
  }

  // Creator Lounge용 Asset 목록 조회 (모든 유저의 즐겨찾기)
  const {
    data: assetsPages,
    fetchNextPage: fetchNextAssetsPage,
    hasNextPage: hasMoreAssets,
    isFetchingNextPage: isFetchingNextAssets,
    refetch: refetchAssetsPages,
    isLoading: isLoadingAssets,
  } = useInfiniteQuery({
    queryKey: ['lounge-assets-paged', galleryFilter],
    queryFn: async ({ pageParam = 0 }) => {
      const params = new URLSearchParams()
      if (galleryFilter !== 'all') params.append('mode', galleryFilter)
      params.append('page', pageParam)
      params.append('size', 20)
      const res = await api.get(`/assets/lounge/paged?${params.toString()}`)
      return res.data
    },
    getNextPageParam: (lastPage) => {
      if (!lastPage) return undefined
      return lastPage.last ? undefined : (lastPage.number ?? 0) + 1
    },
    staleTime: 5 * 60 * 1000,
    placeholderData: (previousData) => previousData,
  })

  const pagedAssets = (assetsPages?.pages || []).flatMap(p => p?.content || [])

  // 구매 Mutation
  const purchaseMutation = useMutation({
    mutationFn: async (assetId) => {
      const res = await api.post(`/assets/${assetId}/purchase`)
      return res.data
    },
    onSuccess: async (data) => {
      toast.success('구매가 완료되었습니다!')
      // 목록 새로고침
      queryClient.invalidateQueries({ queryKey: ['lounge-assets-paged'] })
      // 다이얼로그 닫기
      setShowImageDialog(false)
      setSelectedImage(null)
      // 사용자 정보 새로고침 (크레딧 업데이트) - authStore의 verifyToken 호출
      try {
        await verifyToken()
      } catch (error) {
        console.error('사용자 정보 갱신 실패:', error)
      }
    },
    onError: (error) => {
      const errorMessage = error.response?.data?.message || error.message || '구매에 실패했습니다.'
      toast.error(errorMessage)
    },
  })

  // 다운로드 핸들러
  const handleDownload = async (item) => {
    try {
      const url = item.mode === 'video' ? getVideoUrl(item) : getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)
      if (!url) {
        toast.error('다운로드할 파일을 찾을 수 없습니다.')
        return
      }
      
      const link = document.createElement('a')
      link.href = url
      link.download = `asset-${item.id}.${item.mode === 'video' ? 'mp4' : 'jpg'}`
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      toast.success('다운로드가 시작되었습니다.')
    } catch (error) {
      console.error('Download error:', error)
      toast.error('다운로드에 실패했습니다.')
    }
  }

  // 이미지/비디오 클릭 핸들러
  const handleItemClick = (item, e) => {
    e.stopPropagation()
    setSelectedImage(item)
    setShowImageDialog(true)
  }

  // 구매 핸들러
  const handlePurchase = (item) => {
    if (!isAuthenticated) {
      toast.error('로그인이 필요합니다.')
      navigate('/login')
      return
    }

    // 본인 작품인지 확인
    if (item.user && item.user.id === user?.id) {
      toast.info('본인이 만든 작품은 구매할 수 없습니다.')
      return
    }

    // 크레딧 확인
    const creditCost = item.mode === 'video' ? 10 : 5
    if (user && user.credits < creditCost) {
      toast.error(`크레딧이 부족합니다. 필요: ${creditCost}, 보유: ${user.credits}`)
      return
    }

    // 구매 확인
    if (confirm(`${creditCost} 크레딧을 사용하여 이 작품을 구매하시겠습니까?`)) {
      purchaseMutation.mutate(item.id)
    }
  }

  return (
    <div className="min-h-screen bg-background">
      <div className="container mx-auto px-4 py-8 max-w-7xl">
        {/* Header */}
        <div className="mb-8">
          <h1 className="text-4xl md:text-5xl font-bold text-[#FFD900] mb-3">
            Creator Lounge
          </h1>
          <p className="text-lg text-muted-foreground">
            모든 크리에이터의 즐겨찾기 작품을 둘러보고 구매하세요
          </p>
        </div>

        {/* Filters and View Mode */}
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 mb-6">
          <div className="flex items-center gap-2">
            <button
              onClick={() => setGalleryFilter('all')}
              className={`px-4 py-2 rounded-lg font-medium transition-colors ${
                galleryFilter === 'all'
                  ? 'bg-[#FFD900] text-black'
                  : 'bg-card text-muted-foreground border border-border hover:bg-accent'
              }`}
            >
              전체
            </button>
            <button
              onClick={() => setGalleryFilter('image')}
              className={`px-4 py-2 rounded-lg font-medium transition-colors flex items-center gap-2 ${
                galleryFilter === 'image'
                  ? 'bg-[#FFD900] text-black'
                  : 'bg-card text-muted-foreground border border-border hover:bg-accent'
              }`}
            >
              <ImageIcon className="w-4 h-4" />
              이미지
            </button>
            <button
              onClick={() => setGalleryFilter('video')}
              className={`px-4 py-2 rounded-lg font-medium transition-colors flex items-center gap-2 ${
                galleryFilter === 'video'
                  ? 'bg-[#FFD900] text-black'
                  : 'bg-card text-muted-foreground border border-border hover:bg-accent'
              }`}
            >
              <Video className="w-4 h-4" />
              비디오
            </button>
          </div>

          {/* View Mode Toggle */}
          <div className="flex items-center border border-border rounded-lg overflow-hidden">
            <button
              onClick={() => setViewMode('grid')}
              className={`p-2 transition-colors ${
                viewMode === 'grid'
                  ? 'bg-[#FFD900] text-black'
                  : 'bg-card text-muted-foreground hover:bg-accent'
              }`}
            >
              <Grid3x3 className="w-5 h-5" />
            </button>
            <button
              onClick={() => setViewMode('list')}
              className={`p-2 transition-colors ${
                viewMode === 'list'
                  ? 'bg-[#FFD900] text-black'
                  : 'bg-card text-muted-foreground hover:bg-accent'
              }`}
            >
              <List className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Grid View */}
        {viewMode === 'grid' && (
          <InfiniteScroll
            dataLength={pagedAssets.length}
            next={fetchNextAssetsPage}
            hasMore={!!hasMoreAssets}
            loader={<div className="text-center py-6 text-muted-foreground">로딩 중...</div>}
            scrollThreshold={0.8}
          >
            <Masonry
              breakpointCols={masonryBreakpoints}
              className="masonry-grid"
              columnClassName="masonry-grid_column"
            >
              {pagedAssets.map((item) => (
                <div key={item.id} className="masonry-item relative group rounded-xl overflow-hidden border bg-card transition-all">
                  <div 
                    className="relative cursor-pointer w-full"
                    onClick={(e) => handleItemClick(item, e)}
                  >
                    {item.mode === 'video' ? (
                      <div className="relative w-full bg-black" style={(() => {
                        const aspectRatio = getVideoAspectRatio(item)
                        if (Math.abs(aspectRatio - 16/9) < 0.01) {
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
                        if (Math.abs(aspectRatio - 16/9) < 0.01) {
                          return {}
                        }
                        return { aspectRatio }
                      })()}>
                        <img
                          src={getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)}
                          alt="Generated Content"
                          className={(() => {
                            const aspectRatio = getAspectRatioValue(item.aspectRatio || '16:9', item)
                            if (Math.abs(aspectRatio - 16/9) < 0.01) {
                              return "w-full h-auto hover:opacity-90 transition-opacity"
                            }
                            return "absolute inset-0 w-full h-full object-contain hover:opacity-90 transition-opacity"
                          })()}
                          loading="lazy"
                        />
                      </div>
                    )}
                    
                    {/* Overlay Info */}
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
            loader={<div className="text-center py-6 text-muted-foreground">로딩 중...</div>}
            scrollThreshold={0.8}
          >
            <div className="space-y-4">
              {pagedAssets.map((item) => (
                <div key={item.id} className="bg-card border rounded-xl overflow-hidden group">
                  <div className="flex flex-row">
                    {/* Image/Video Section */}
                    <div 
                      className="relative flex-shrink-0 w-32 sm:w-48 md:w-64 lg:w-80 cursor-pointer overflow-hidden"
                      onClick={(e) => handleItemClick(item, e)}
                    >
                      {item.mode === 'video' ? (
                        <div className="relative w-full bg-black" style={(() => {
                          const aspectRatio = getVideoAspectRatio(item)
                          if (Math.abs(aspectRatio - 16/9) < 0.01) {
                            return {}
                          }
                          return { aspectRatio, backgroundColor: 'black' }
                        })()}>
                          <VideoPlayerWithReload
                            hlsPlaylistUrl={item.hlsPlaylistUrl}
                            fallbackUrl={getVideoUrl(item)}
                            itemId={item.id}
                            thumbnailUrl={item.thumbnailUrl ? getImageUrl(item.thumbnailUrl, item.isS3) : null}
                            aspectRatio={getVideoAspectRatio(item)}
                          />
                        </div>
                      ) : (
                        <img
                          src={getImageUrl(item.fileUrl || item.thumbnailUrl, item.isS3)}
                          alt="Generated"
                          className="w-full h-full object-cover"
                        />
                      )}
                    </div>

                    {/* Info Section */}
                    <div className="flex-1 p-4 sm:p-6 flex flex-col justify-between">
                      <div>
                        <h3 className="text-lg font-semibold mb-2 line-clamp-2">{item.prompt || 'No prompt'}</h3>
                        <div className="flex flex-wrap gap-2 mb-2">
                          {item.model && (
                            <span className="px-2 py-1 bg-blue-100 text-blue-700 rounded text-xs">
                              {item.model}
                            </span>
                          )}
                          {item.aspectRatio && (
                            <span className="px-2 py-1 bg-purple-100 text-purple-700 rounded text-xs">
                              {item.aspectRatio}
                            </span>
                          )}
                        </div>
                        {item.user && (
                          <p className="text-sm text-muted-foreground">
                            크리에이터: {item.user.name || item.user.email || 'Unknown'}
                          </p>
                        )}
                      </div>

                      {/* Action Buttons */}
                      <div className="flex gap-2 mt-4">
                        <button 
                          onClick={(e) => {
                            e.stopPropagation()
                            handleDownload(item)
                          }}
                          className="flex items-center gap-2 px-3 sm:px-4 py-2 rounded-lg border bg-background text-muted-foreground border-border hover:bg-accent transition-colors"
                        >
                          <Download className="w-4 h-4" />
                          <span className="text-sm">다운로드</span>
                        </button>
                        {(() => {
                          const isOwnItem = isAuthenticated && item.user && item.user.id === user?.id
                          return (
                            <button 
                              onClick={(e) => {
                                e.stopPropagation()
                                if (!isAuthenticated) {
                                  toast.error('로그인이 필요합니다.')
                                  navigate('/login')
                                  return
                                }
                                if (isOwnItem) {
                                  toast.info('본인이 만든 작품은 구매할 수 없습니다.')
                                  return
                                }
                                handlePurchase(item)
                              }}
                              disabled={purchaseMutation.isPending || isOwnItem}
                              className="flex items-center gap-2 px-3 sm:px-4 py-2 rounded-lg bg-[#FFD900] hover:bg-[#E6C200] text-black font-medium transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                            >
                              {purchaseMutation.isPending ? (
                                <Sparkles className="w-4 h-4 animate-spin" />
                              ) : (
                                <ShoppingCart className="w-4 h-4" />
                              )}
                              <span className="text-sm">
                                {isOwnItem 
                                  ? '본인 작품' 
                                  : `구매 (${item.mode === 'video' ? 10 : 5} 크레딧)`
                                }
                              </span>
                            </button>
                          )
                        })()}
                      </div>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </InfiniteScroll>
        )}

        {/* Empty State */}
        {!isLoadingAssets && pagedAssets.length === 0 && (
          <div className="text-center py-20">
            <p className="text-xl text-muted-foreground mb-4">아직 즐겨찾기한 작품이 없습니다.</p>
          </div>
        )}
      </div>

      {/* Image/Video Preview Dialog */}
      {showImageDialog && selectedImage && (() => {
        const isVideo = selectedImage.mode === 'video'
        const videoAspectRatio = isVideo ? getVideoAspectRatio(selectedImage) : null
        const isPortraitVideo = isVideo && videoAspectRatio && videoAspectRatio < 1
        const layoutDirection = isPortraitVideo ? 'flex-col' : 'flex-col md:flex-row'
        const infoPanelWidth = isPortraitVideo ? 'w-full' : 'w-full md:w-96'
        const infoPanelBorder = isPortraitVideo ? 'border-t' : 'border-l'
        const isOwnAsset = isAuthenticated && selectedImage.user && selectedImage.user.id === user?.id
        
        return (
          <div 
            className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center z-[100] p-4"
            onClick={(e) => {
              if (e.target === e.currentTarget) {
                setShowImageDialog(false)
              }
            }}
            onWheel={(e) => {
              e.stopPropagation()
            }}
          >
            <div 
              className={`bg-background rounded-2xl max-w-5xl w-full max-h-[90vh] overflow-hidden ${layoutDirection} shadow-2xl border border-[#FFD900]/20`}
              onWheel={(e) => {
                e.stopPropagation()
              }}
            >
              {/* Image/Video View */}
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
              <div className={`${infoPanelWidth} p-6 bg-background flex flex-col ${infoPanelBorder} border-border min-h-0`}>
                <div className="flex items-center justify-between mb-6 flex-shrink-0">
                  <h2 className="text-lg font-bold">상세 정보</h2>
                  <div className="flex space-x-2">
                    <button 
                      onClick={() => handleDownload(selectedImage)}
                      className="p-2 border rounded-lg hover:bg-accent transition-colors"
                      title="다운로드"
                    >
                      <Download className="w-4 h-4" />
                    </button>
                  </div>
                </div>

                <div className="space-y-6 flex-1 overflow-y-auto min-h-0 mb-6">
                  <div>
                    <h3 className="text-sm font-medium text-muted-foreground mb-2">Prompt</h3>
                    <div className="bg-muted/50 p-3 rounded-lg text-sm">
                      <p>{selectedImage.prompt || 'No prompt'}</p>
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

                  {selectedImage.user && (
                    <div>
                      <h3 className="text-sm font-medium text-muted-foreground mb-2">크리에이터</h3>
                      <p className="text-sm">{selectedImage.user.name || selectedImage.user.email || 'Unknown'}</p>
                    </div>
                  )}
                </div>

                <div className="pt-6 border-t space-y-2 flex-shrink-0">
                  <button
                    onClick={() => handlePurchase(selectedImage)}
                    disabled={purchaseMutation.isPending || isOwnAsset}
                    className="w-full bg-[#FFD900] hover:bg-[#E6C200] text-black font-bold py-3 rounded-xl shadow-md transition-all flex items-center justify-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
                  >
                    {purchaseMutation.isPending ? (
                      <>
                        <Sparkles className="w-4 h-4 animate-spin" />
                        <span>구매 중...</span>
                      </>
                    ) : isOwnAsset ? (
                      <>
                        <ShoppingCart className="w-4 h-4" />
                        <span>본인이 만든 작품입니다</span>
                      </>
                    ) : !isAuthenticated ? (
                      <>
                        <ShoppingCart className="w-4 h-4" />
                        <span>구매하기 ({selectedImage.mode === 'video' ? 10 : 5} 크레딧)</span>
                      </>
                    ) : (
                      <>
                        <ShoppingCart className="w-4 h-4" />
                        <span>구매하기 ({selectedImage.mode === 'video' ? 10 : 5} 크레딧)</span>
                      </>
                    )}
                  </button>
                </div>
              </div>
            </div>
          </div>
        )
      })()}
    </div>
  )
}
