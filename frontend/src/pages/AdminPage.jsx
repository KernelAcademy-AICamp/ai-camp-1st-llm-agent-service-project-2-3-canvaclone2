import { useState, useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAdminAuthStore } from '../store/adminAuthStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import adminApi from '../lib/adminApi'
import { X, Loader2, CheckCircle2, XCircle, AlertCircle } from 'lucide-react'
import HLSVideoPlayer from '../components/HLSVideoPlayer'

export default function AdminPage() {
  const navigate = useNavigate()
  const { user, isAuthenticated, isLoading, verifyToken } = useAdminAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [activeTab, setActiveTab] = useState('dashboard')
  const [dashboard, setDashboard] = useState(null)
  const [users, setUsers] = useState([])
  const [images, setImages] = useState([])
  const [videos, setVideos] = useState([])
  const [payments, setPayments] = useState([])
  const [loading, setLoading] = useState(false)
  const [convertingVideos, setConvertingVideos] = useState(new Set()) // 변환 중인 비디오 ID들
  const [conversionStatus, setConversionStatus] = useState({}) // 비디오 ID별 변환 상태
  const checkIntervalsRef = useRef({}) // 각 비디오별 interval 참조 저장
  const [authChecked, setAuthChecked] = useState(false)

  // 사용자 편집 모달
  const [editingUser, setEditingUser] = useState(null)
  const [editForm, setEditForm] = useState({})
  
  // 비디오 다이얼로그
  const [selectedVideo, setSelectedVideo] = useState(null)
  const [showVideoDialog, setShowVideoDialog] = useState(false)

  // HLS 변환 확인 다이얼로그
  const [showHLSConfirmDialog, setShowHLSConfirmDialog] = useState(false)
  const [pendingHLSVideoId, setPendingHLSVideoId] = useState(null)

  // 검색 및 페이징
  const [searchQuery, setSearchQuery] = useState('')
  const [currentPage, setCurrentPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [pageSize] = useState(20)

  // 초기 인증 상태 확인
  useEffect(() => {
    const checkAuth = async () => {
      // 토큰이 있으면 검증 시도
      const token = localStorage.getItem('token')
      if (token && !isAuthenticated && !isLoading) {
        await verifyToken()
      }
      setAuthChecked(true)
    }
    checkAuth()
  }, [])

  // 권한 체크: 로그인 여부 및 ADMIN 역할 확인
  useEffect(() => {
    // 인증 상태 확인이 완료되지 않았거나 로딩 중이면 대기
    if (!authChecked || isLoading) {
      return
    }

    // 로그인하지 않은 경우 관리자 로그인 페이지로 리다이렉트
    if (!isAuthenticated) {
      navigate('/admin/login')
      return
    }

    // 로그인은 했지만 ADMIN 권한이 없는 경우 관리자 로그인 페이지로 리다이렉트
    if (user && user.role !== 'ADMIN') {
      alert(t('admin.permission-required'))
      navigate('/admin/login')
      return
    }
  }, [isAuthenticated, user, navigate, t, authChecked, isLoading])

  useEffect(() => {
    // 로그인하고 ADMIN 권한이 있을 때만 대시보드 로드
    if (isAuthenticated && user && user.role === 'ADMIN') {
      loadDashboard()
    }
  }, [isAuthenticated, user])

  useEffect(() => {
    if (activeTab === 'users') {
      setCurrentPage(0)
      setSearchQuery('')
      loadUsers(0, '')
    } else if (activeTab === 'images') {
      loadImages()
    } else if (activeTab === 'videos') {
      loadVideos()
    } else if (activeTab === 'payments') {
      loadPayments()
    }
    
    // 컴포넌트 언마운트 시 모든 interval 정리
    return () => {
      Object.values(checkIntervalsRef.current).forEach(interval => {
        if (interval) clearInterval(interval)
      })
      checkIntervalsRef.current = {}
    }
  }, [activeTab])

  const loadDashboard = async () => {
    try {
      setLoading(true)
      const { data } = await adminApi.get('/admin/dashboard')
      setDashboard(data)
    } catch (error) {
      console.error('Failed to load dashboard:', error)
    } finally {
      setLoading(false)
    }
  }

  const loadUsers = async (page = 0, search = '') => {
    try {
      setLoading(true)
      const params = { page, size: pageSize }
      if (search) params.search = search

      const { data } = await adminApi.get('/admin/users', { params })
      setUsers(data.content || [])
      setTotalPages(data.totalPages || 0)
      setCurrentPage(page)
    } catch (error) {
      console.error('Failed to load users:', error)
      alert(t('admin.load-users-failed'))
    } finally {
      setLoading(false)
    }
  }

  const loadImages = async () => {
    try {
      setLoading(true)
      const { data } = await adminApi.get('/admin/assets', {
        params: { page: 0, size: 1000 } // 모든 이미지 가져오기
      })
      // mode가 'image'인 것만 필터링
      const imageAssets = (data.content || []).filter(asset => asset.mode === 'image')
      setImages(imageAssets)
      if (imageAssets.length === 0) {
        console.log('이미지가 없습니다. S3 동기화를 실행해주세요.')
      }
    } catch (error) {
      console.error('Failed to load images:', error)
      alert('이미지 목록을 불러오는데 실패했습니다.')
    } finally {
      setLoading(false)
    }
  }

  const loadVideos = async () => {
    try {
      setLoading(true)
      const { data } = await adminApi.get('/admin/videos', {
        params: { page: 0, size: 1000 } // 모든 비디오 가져오기
      })
      const videosList = data.content || []
      console.log('Loaded videos:', videosList.length)
      
      // 모든 비디오 표시 (HLS 변환이 안 된 비디오도 포함하여 변환 버튼 노출)
      setVideos(videosList)
    } catch (error) {
      console.error('Failed to load videos:', error)
      alert('비디오 목록을 불러오는데 실패했습니다.')
    } finally {
      setLoading(false)
    }
  }

  const loadPayments = async () => {
    try {
      setLoading(true)
      const { data } = await adminApi.get('/admin/payments')
      setPayments(data.content || [])
    } catch (error) {
      console.error('Failed to load payments:', error)
    } finally {
      setLoading(false)
    }
  }

  const handleDeleteUser = async (id) => {
    if (!confirm(t('admin.delete-user-confirm'))) return
    try {
      await adminApi.delete(`/admin/users/${id}`)
      loadUsers()
    } catch (error) {
      console.error('Failed to delete user:', error)
    }
  }

  const handleDeleteImage = async (id) => {
    if (!confirm(t('admin.delete-image-confirm'))) return
    try {
      await adminApi.delete(`/admin/assets/${id}`)
      loadImages()
    } catch (error) {
      console.error('Failed to delete image:', error)
      alert(t('admin.image-delete-failed'))
    }
  }

  const handleGenerateHLSAndThumbnail = async (id) => {
    if (!confirm('HLS와 썸네일을 생성하시겠습니까?')) {
      return
    }
    
    try {
      setLoading(true)
      // HLS 변환 API 호출 (HLS와 썸네일 모두 생성됨)
      await adminApi.post(`/videos/${id}/convert-hls`)
      alert('HLS와 썸네일 생성이 시작되었습니다.')
      // 비디오 목록 새로고침
      loadVideos()
    } catch (error) {
      console.error('Failed to generate HLS and thumbnail:', error)
      alert('HLS와 썸네일 생성에 실패했습니다: ' + (error.response?.data?.message || error.response?.data?.error || error.message))
    } finally {
      setLoading(false)
    }
  }
  
  const handleDeleteVideo = async (id) => {
    if (!confirm(t('admin.delete-video-confirm') || '정말 이 동영상을 삭제하시겠습니까?\n\n⚠️ 경고: 동영상 파일(S3), 썸네일, HLS 파일과 DB 레코드가 모두 삭제됩니다.')) return
    try {
      setLoading(true)
      await adminApi.delete(`/admin/videos/${id}`)
      alert(t('admin.video-deleted') || '동영상이 삭제되었습니다.')
      loadVideos()
    } catch (error) {
      console.error('Failed to delete video:', error)
      alert(t('admin.video-delete-failed') || '동영상 삭제에 실패했습니다.')
    } finally {
      setLoading(false)
    }
  }
  
  const handleConvertHLS = async (id) => {
    // 확인 다이얼로그 표시
    setPendingHLSVideoId(id)
    setShowHLSConfirmDialog(true)
  }

  const confirmHLSConversion = async () => {
    const id = pendingHLSVideoId
    if (!id) return
    
    setShowHLSConfirmDialog(false)
    setPendingHLSVideoId(null)
    
    try {
      // 변환 시작 상태 설정 (먼저 설정하여 UI에 즉시 반영)
      setConvertingVideos(prev => new Set(prev).add(id))
      setConversionStatus(prev => ({
        ...prev,
        [id]: { status: 'processing', message: 'HLS 변환 중...' }
      }))
      
      setLoading(true)
      console.log('HLS 변환 요청 시작:', id)
      const response = await adminApi.post(`/admin/videos/${id}/convert-hls`)
      console.log('HLS 변환 요청 응답:', response.data)
      
      // 주기적으로 상태 확인 (5초마다)
      const checkInterval = setInterval(async () => {
        try {
          // 비디오 목록에서 해당 비디오 찾기 (단일 조회 대신 목록에서 찾기)
          const { data } = await adminApi.get('/admin/videos', {
            params: { page: 0, size: 1000 }
          })
          const videosList = data.content || []
          const video = videosList.find(v => v.id === id)
          
          if (!video) {
            console.warn('Video not found in list:', id)
            return
          }
          
          // 상태를 소문자로 변환하여 비교
          const status = (video.status || '').toLowerCase()
          
          // HLS 변환 완료 조건: hlsPlaylistUrl이 있으면 완료로 간주
          if (video.hlsPlaylistUrl && video.hlsPlaylistUrl.trim() !== '') {
            // 변환 완료
            if (checkIntervalsRef.current[id]) {
              clearInterval(checkIntervalsRef.current[id])
              delete checkIntervalsRef.current[id]
            }
            setConvertingVideos(prev => {
              const newSet = new Set(prev)
              newSet.delete(id)
              return newSet
            })
            setConversionStatus(prev => ({
              ...prev,
              [id]: { status: 'completed', message: 'HLS 변환 완료' }
            }))
            // 2초 후 상태 메시지 제거 및 목록 새로고침
            setTimeout(() => {
              setConversionStatus(prev => {
                const newStatus = { ...prev }
                delete newStatus[id]
                return newStatus
              })
              loadVideos()
            }, 2000)
          } else if (status === 'failed') {
            // 변환 실패
            console.error('HLS 변환 실패:', { id, video, status })
            if (checkIntervalsRef.current[id]) {
              clearInterval(checkIntervalsRef.current[id])
              delete checkIntervalsRef.current[id]
            }
            setConvertingVideos(prev => {
              const newSet = new Set(prev)
              newSet.delete(id)
              return newSet
            })
            const errorMessage = video.errorMessage || video.error || 'HLS 변환 실패'
            setConversionStatus(prev => ({
              ...prev,
              [id]: { status: 'failed', message: errorMessage }
            }))
            // alert 제거 - UI에 상태 표시로 대체
            // 5초 후 에러 상태 제거
            setTimeout(() => {
              setConversionStatus(prev => {
                const newStatus = { ...prev }
                delete newStatus[id]
                return newStatus
              })
            }, 5000)
          } else if (status === 'processing' || status === 'uploading') {
            // 계속 진행 중
            setConversionStatus(prev => ({
              ...prev,
              [id]: { status: 'processing', message: 'HLS 변환 중...' }
            }))
          }
        } catch (error) {
          console.error('Failed to check conversion status:', error)
          console.error('Status check error details:', {
            id,
            message: error.message,
            response: error.response?.data,
            status: error.response?.status
          })
          // 에러가 발생해도 계속 시도 (네트워크 문제일 수 있음)
        }
      }, 5000) // 5초마다 확인
      
      // interval 참조 저장
      checkIntervalsRef.current[id] = checkInterval
      
      // 최대 10분 후 타임아웃
      setTimeout(() => {
        if (checkIntervalsRef.current[id]) {
          clearInterval(checkIntervalsRef.current[id])
          delete checkIntervalsRef.current[id]
        }
        setConvertingVideos(prev => {
          const newSet = new Set(prev)
          newSet.delete(id)
          return newSet
        })
        setConversionStatus(prev => ({
          ...prev,
          [id]: { status: 'timeout', message: '변환 시간 초과' }
        }))
        // 5초 후 타임아웃 상태 제거
        setTimeout(() => {
          setConversionStatus(prev => {
            const newStatus = { ...prev }
            delete newStatus[id]
            return newStatus
          })
        }, 5000)
      }, 600000) // 10분
      
    } catch (error) {
      console.error('Failed to convert HLS:', error)
      console.error('Error details:', {
        message: error.message,
        response: error.response?.data,
        status: error.response?.status,
        statusText: error.response?.statusText
      })
      setConvertingVideos(prev => {
        const newSet = new Set(prev)
        newSet.delete(id)
        return newSet
      })
      const errorMessage = error.response?.data?.error || error.response?.data?.message || error.message || '알 수 없는 오류'
      setConversionStatus(prev => ({
        ...prev,
        [id]: { status: 'error', message: '변환 요청 실패: ' + errorMessage }
      }))
      // alert 제거 - UI에 상태 표시로 대체
      // 에러 상태는 5초 후 자동 제거
      setTimeout(() => {
        setConversionStatus(prev => {
          const newStatus = { ...prev }
          delete newStatus[id]
          return newStatus
        })
      }, 5000)
    } finally {
      setLoading(false)
    }
  }
  
  // 비디오 URL 우선순위: HLS > 인코딩 > 원본
  const getVideoUrl = (video) => {
    if (!video) return null
    
    // HLS가 있으면 HLS 우선
    if (video.hlsPlaylistUrl) {
      return video.hlsPlaylistUrl
    }
    
    // 인코딩된 파일이 있으면 인코딩된 파일
    if (video.encodedFileUrl) {
      return video.encodedFileUrl
    }
    
    // 원본 파일
    if (video.originalFileUrl) {
      return video.originalFileUrl
    }
    
    // 레거시 호환성: s3FileUrl 또는 fileUrl
    if (video.s3FileUrl) {
      return video.s3FileUrl
    }
    
    return video.fileUrl || null
  }
  
  const handleViewVideo = (video) => {
    setSelectedVideo(video)
    setShowVideoDialog(true)
  }

  const handleSearch = (e) => {
    e.preventDefault()
    loadUsers(0, searchQuery)
  }

  const handlePageChange = (newPage) => {
    loadUsers(newPage, searchQuery)
  }

  const handleEditUser = (user) => {
    setEditingUser(user)
    setEditForm({
      name: user.name,
      credits: user.credits,
      role: user.role,
      isActive: user.isActive,
    })
  }

  const handleSaveUser = async () => {
    try {
      await adminApi.put(`/admin/users/${editingUser.id}`, editForm)
      setEditingUser(null)
      loadUsers(currentPage, searchQuery)
      alert(t('admin.user-updated'))
    } catch (error) {
      console.error('Failed to update user:', error)
      alert(t('admin.user-update-failed'))
    }
  }

  const handleCancelEdit = () => {
    setEditingUser(null)
    setEditForm({})
  }

  // 디버깅: loading 상태 변경 추적
  useEffect(() => {
    console.log('[AdminPage] loading 상태 변경:', loading)
  }, [loading])

  // 인증 확인 중이거나 로딩 중이면 로딩 화면 표시
  if (!authChecked || isLoading) {
    return (
      <div className="min-h-screen bg-gray-50 flex items-center justify-center">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-yellow-500"></div>
      </div>
    )
  }

  return (
    <div className="min-h-screen bg-gray-50">
      <div className="max-w-7xl mx-auto px-2 sm:px-4 py-4 sm:py-8">
        <div className="mb-8">
          <h1 className="text-3xl font-bold mb-2">{t('admin.title')}</h1>
          <p className="text-gray-600">{t('admin.subtitle')}</p>
        </div>

        {/* S3 동기화 버튼 */}
        <div className="mb-6 flex justify-end gap-2 flex-wrap">
          {console.log('[AdminPage] 버튼 렌더링 - loading:', loading)}
          <button
            onMouseDown={() => console.log('S3 동기화 버튼 마우스 다운 - loading:', loading)}
            onClick={async (e) => {
              console.log('S3 동기화 버튼 클릭됨 - loading 상태:', loading, '이벤트:', e)
              
              const confirmed = confirm('S3에 있는 파일들을 기반으로 DB를 복구하시겠습니까? (시간이 소요될 수 있습니다)')
              console.log('확인 다이얼로그 결과:', confirmed)
              
              if (!confirmed) {
                console.log('사용자가 취소했습니다.')
                return
              }
              
              try {
                console.log('동기화 시작 - loading 상태 설정')
                setLoading(true)
                
                console.log('API 요청 전송: POST /admin/sync-assets')
                const { data } = await adminApi.post('/admin/sync-assets')
                console.log('API 응답 받음:', data)
                
                // 에러 응답 확인
                if (data.success === false || data.error) {
                  const errorMsg = data.error || '동기화에 실패했습니다.'
                  alert(`동기화 실패!\n\n${errorMsg}\n\nS3 설정을 확인해주세요.`)
                  console.error('Sync failed:', data)
                  return
                }
                
                const skippedCount = data.skippedCount || 0
                const processedCount = data.processedCount || data.totalObjects || 0
                
                // 경고 메시지가 있으면 포함
                let message = `동기화 완료!\n총 객체: ${data.totalObjects}\n처리된 항목: ${processedCount}\n복구/업데이트된 에셋: ${data.syncedCount}\n건너뛴 항목: ${skippedCount}\n오류: ${data.errorCount}`
                if (data.warning) {
                  message += `\n\n경고: ${data.warning}`
                }
                alert(message)
                
                // 동기화 후 데이터 다시 로드
                if (data.syncedCount > 0) {
                  console.log(`${data.syncedCount}개의 에셋이 동기화되었습니다.`)
                }
                
                // 현재 탭에 따라 데이터 다시 로드
                if (activeTab === 'dashboard') {
                  loadDashboard()
                } else if (activeTab === 'images') {
                  loadImages()
                } else if (activeTab === 'videos') {
                  loadVideos()
                }
              } catch (error) {
                console.error('Sync failed - 전체 에러 객체:', error)
                console.error('Sync failed - 에러 메시지:', error.message)
                console.error('Sync failed - 응답 데이터:', error.response?.data)
                console.error('Sync failed - 응답 상태:', error.response?.status)
                console.error('Sync failed - 요청 URL:', error.config?.url)
                
                const errorMessage = error.response?.data?.error || error.response?.data?.message || error.message || '동기화에 실패했습니다.'
                alert(`동기화 실패!\n\n${errorMessage}\n\n서버 로그를 확인해주세요.`)
              } finally {
                console.log('동기화 완료 - loading 상태 해제')
                setLoading(false)
              }
            }}
            className="px-4 py-2 bg-green-600 text-white rounded-lg hover:bg-green-700 transition-colors flex items-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
            disabled={loading}
            style={{ pointerEvents: loading ? 'none' : 'auto' }}
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
            </svg>
            <span>{loading ? '동기화 중...' : 'S3 데이터 DB 동기화'}</span>
          </button>

          <button
            onClick={async () => {
              if (!confirm('S3 버킷의 모든 파일(users/ 경로)을 공개(Public Read)로 설정하시겠습니까?\n\n주의: 이 작업은 모든 사용자 업로드 파일을 공개적으로 접근 가능하게 만듭니다.')) return;
              try {
                setLoading(true);
                const { data } = await adminApi.post('/admin/system/configure-s3-policy');
                alert(data.message || 'S3 권한 설정이 완료되었습니다.');
              } catch (error) {
                console.error('Failed to configure S3 policy:', error);
                alert('S3 권한 설정 실패: ' + (error.response?.data?.error || error.message));
              } finally {
                setLoading(false);
              }
            }}
            className="px-4 py-2 bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition-colors flex items-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
            disabled={loading}
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
            </svg>
            <span>S3 권한 설정 (Public Access)</span>
          </button>
          
          <button
            onClick={async () => {
              try {
                setLoading(true)
                const { data } = await adminApi.get('/admin/hls-files')
                
                if (data.success === false || data.error) {
                  alert(`HLS 파일 목록 조회 실패!\n\n${data.error || '조회에 실패했습니다.'}`)
                  return
                }
                
                const message = `HLS 파일 목록 조회 완료!\n\n총 HLS 파일: ${data.totalHlsFiles}개\n고유한 master.m3u8: ${data.masterPlaylistCount}개\n\n${data.message || ''}`
                alert(message)
                
                // 상세 정보를 콘솔에 출력
                console.log('HLS 파일 목록:', data.files)
                console.log('Master Playlist 상세:', data.masterPlaylistDetails)
              } catch (error) {
                console.error('HLS 파일 목록 조회 실패:', error)
                const errorMessage = error.response?.data?.error || error.response?.data?.message || error.message || '조회에 실패했습니다.'
                alert(`HLS 파일 목록 조회 실패!\n\n${errorMessage}`)
              } finally {
                setLoading(false)
              }
            }}
            className="px-4 py-2 bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition-colors flex items-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
            disabled={loading}
            style={{ pointerEvents: loading ? 'none' : 'auto' }}
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
            </svg>
            <span>{loading ? '조회 중...' : 'HLS 파일 목록 조회'}</span>
          </button>
          
          <button
            onClick={async () => {
              const confirmed = confirm('같은 생성 시간(분 단위)의 이미지 중 첫 번째 1개만 남기고 나머지를 S3와 DB에서 삭제하시겠습니까?\n\n(프롬프트와 관계없이 생성 시간의 분만 체크합니다)')
              if (!confirmed) return
              
              try {
                setLoading(true)
                const { data } = await adminApi.delete('/admin/cleanup-duplicate-images-5seconds')
                
                if (data.success === false || data.error) {
                  alert(`삭제 실패!\n\n${data.error || '삭제에 실패했습니다.'}`)
                  return
                }
                
                let message = `삭제 완료!\n\n확인된 이미지: ${data.totalChecked}개\n삭제된 이미지: ${data.totalDeleted}개\n삭제된 S3 파일: ${data.totalS3Deleted}개\n\n${data.message || ''}`
                
                if (data.duplicateGroups && data.duplicateGroups.length > 0) {
                  message += `\n\n삭제된 그룹:\n${data.duplicateGroups.slice(0, 10).join('\n')}`
                  if (data.duplicateGroups.length > 10) {
                    message += `\n... 외 ${data.duplicateGroups.length - 10}개 그룹`
                  }
                }
                
                alert(message)
                
                // 이미지 목록 다시 로드
                if (activeTab === 'images') {
                  loadImages()
                }
              } catch (error) {
                console.error('5초 이내 중복 이미지 삭제 실패:', error)
                const errorMessage = error.response?.data?.error || error.response?.data?.message || error.message || '삭제에 실패했습니다.'
                alert(`삭제 실패!\n\n${errorMessage}`)
              } finally {
                setLoading(false)
              }
            }}
            className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 transition-colors flex items-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
            disabled={loading}
            style={{ pointerEvents: loading ? 'none' : 'auto' }}
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" />
            </svg>
            <span>{loading ? '삭제 중...' : '5초 이내 중복 이미지 삭제'}</span>
          </button>
          
          <button
            onClick={async () => {
              const confirmed = confirm('같은 프롬프트의 동영상 중 생성시간이 5초 이내인 경우 첫 번째 1개만 남기고 나머지를 S3와 DB에서 삭제하시겠습니까? (MP4, HLS, 썸네일 모두 삭제)')
              if (!confirmed) return
              
              try {
                setLoading(true)
                const { data } = await adminApi.delete('/admin/cleanup-duplicate-videos-5seconds')
                
                if (data.success === false || data.error) {
                  alert(`삭제 실패!\n\n${data.error || '삭제에 실패했습니다.'}`)
                  return
                }
                
                let message = `삭제 완료!\n\n확인된 동영상: ${data.totalChecked}개\n삭제된 동영상: ${data.totalDeleted}개\n삭제된 S3 파일: ${data.totalS3Deleted}개\n\n${data.message || ''}`
                
                if (data.duplicateGroups && data.duplicateGroups.length > 0) {
                  message += `\n\n삭제된 그룹:\n${data.duplicateGroups.slice(0, 10).join('\n')}`
                  if (data.duplicateGroups.length > 10) {
                    message += `\n... 외 ${data.duplicateGroups.length - 10}개 그룹`
                  }
                }
                
                alert(message)
                
                // 동영상 목록 다시 로드
                if (activeTab === 'videos') {
                  loadVideos()
                }
              } catch (error) {
                console.error('5초 이내 중복 동영상 삭제 실패:', error)
                const errorMessage = error.response?.data?.error || error.response?.data?.message || error.message || '삭제에 실패했습니다.'
                alert(`삭제 실패!\n\n${errorMessage}`)
              } finally {
                setLoading(false)
              }
            }}
            className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 transition-colors flex items-center space-x-2 disabled:opacity-50 disabled:cursor-not-allowed"
            disabled={loading}
            style={{ pointerEvents: loading ? 'none' : 'auto' }}
          >
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" />
            </svg>
            <span>{loading ? '삭제 중...' : '5초 이내 중복 동영상 삭제'}</span>
          </button>
        </div>

        {/* 탭 메뉴 */}
        <div className="border-b border-gray-200 mb-4 sm:mb-8">
          <div className="flex space-x-2 sm:space-x-8 overflow-x-auto">
            {['dashboard', 'users', 'images', 'videos', 'payments'].map((tab) => (
              <button
                key={tab}
                onClick={() => setActiveTab(tab)}
                className={`py-2 sm:py-4 px-1 border-b-2 font-medium text-xs sm:text-sm whitespace-nowrap ${
                  activeTab === tab
                    ? 'border-yellow-500 text-yellow-600'
                    : 'border-transparent text-gray-500 hover:text-gray-700 hover:border-gray-300'
                }`}
              >
                {tab === 'dashboard' && t('admin.dashboard')}
                {tab === 'users' && t('admin.users')}
                {tab === 'images' && t('admin.images')}
                {tab === 'videos' && t('admin.videos')}
                {tab === 'payments' && t('admin.payments')}
              </button>
            ))}
          </div>
        </div>

        {/* 대시보드 */}
        {activeTab === 'dashboard' && dashboard && (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 sm:gap-6">
            <DashboardCard title={t('admin.total-users')} value={dashboard.totalUsers} />
            <DashboardCard title={t('admin.active-users')} value={dashboard.activeUsers} />
            <DashboardCard title={t('admin.total-assets')} value={dashboard.totalAssets} />
            <DashboardCard title={t('admin.total-videos')} value={dashboard.totalVideos} />

            <DashboardCard
              title={t('admin.total-revenue')}
              value={`$${dashboard.totalRevenue?.toFixed(2) || '0.00'}`}
            />
            <DashboardCard
              title={t('admin.today-revenue')}
              value={`$${dashboard.todayRevenue?.toFixed(2) || '0.00'}`}
            />
            <DashboardCard
              title={t('admin.week-revenue')}
              value={`$${dashboard.weekRevenue?.toFixed(2) || '0.00'}`}
            />
            <DashboardCard
              title={t('admin.month-revenue')}
              value={`$${dashboard.monthRevenue?.toFixed(2) || '0.00'}`}
            />

            <DashboardCard title={t('admin.today-new-users')} value={dashboard.todayNewUsers} />
            <DashboardCard title={t('admin.week-new-users')} value={dashboard.weekNewUsers} />
            <DashboardCard title={t('admin.month-new-users')} value={dashboard.monthNewUsers} />
            <DashboardCard title={t('admin.storage-used')} value={dashboard.storageUsedFormatted} />
          </div>
        )}

        {/* 사용자 관리 */}
        {activeTab === 'users' && (
          <div className="space-y-4">
            {/* 검색 바 */}
            <div className="bg-white rounded-lg shadow p-3 sm:p-4">
              <form onSubmit={handleSearch} className="flex flex-col sm:flex-row gap-2">
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder={t('admin.search-placeholder')}
                  className="flex-1 px-3 sm:px-4 py-2 text-sm border border-gray-300 rounded-md focus:outline-none focus:ring-2 focus:ring-yellow-500"
                />
                <div className="flex gap-2">
                  <button
                    type="submit"
                    className="flex-1 sm:flex-none px-4 sm:px-6 py-2 text-sm bg-yellow-500 text-white rounded-md hover:bg-yellow-600"
                  >
                    {t('admin.search')}
                  </button>
                  {searchQuery && (
                    <button
                      type="button"
                      onClick={() => {
                        setSearchQuery('')
                        loadUsers(0, '')
                      }}
                      className="flex-1 sm:flex-none px-4 sm:px-6 py-2 text-sm bg-gray-500 text-white rounded-md hover:bg-gray-600"
                    >
                      {t('admin.reset')}
                    </button>
                  )}
                </div>
              </form>
            </div>

            {/* 사용자 테이블 */}
            <div className="bg-white rounded-lg shadow overflow-hidden">
              {/* 모바일: 카드 형태 */}
              <div className="block md:hidden">
                {users.map((user) => (
                  <div key={user.id} className="border-b border-gray-200 p-4">
                    <div className="font-semibold text-sm mb-2">{user.name || user.email}</div>
                    <div className="text-xs text-gray-500 space-y-1 mb-3">
                      <div>ID: {user.id}</div>
                      <div>이메일: {user.email}</div>
                      <div>크레딧: {user.credits}</div>
                      <div>역할: {user.role}</div>
                      <div>가입일: {new Date(user.createdAt).toLocaleDateString('ko-KR')}</div>
                    </div>
                    <div className="flex flex-col gap-1.5">
                      <button
                        onClick={() => handleEditUser(user)}
                        className="px-3 py-2 text-xs bg-blue-500 text-white rounded hover:bg-blue-600"
                      >
                        {t('admin.edit')}
                      </button>
                      <button
                        onClick={() => handleDeleteUser(user.id)}
                        className="px-3 py-2 text-xs bg-red-500 text-white rounded hover:bg-red-600"
                      >
                        {t('admin.delete')}
                      </button>
                    </div>
                  </div>
                ))}
                {users.length === 0 && !loading && (
                  <div className="text-center py-12 text-gray-500">
                    {t('admin.no-users')}
                  </div>
                )}
              </div>
              
              {/* 데스크톱: 테이블 형태 */}
              <div className="hidden md:block overflow-x-auto">
              <table className="min-w-full divide-y divide-gray-200">
              <thead className="bg-gray-50">
                <tr>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.id')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.email')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.name')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.credits')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.role')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.status')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.join-date')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.actions')}
                  </th>
                </tr>
              </thead>
              <tbody className="bg-white divide-y divide-gray-200">
                {users.map((user) => (
                  <tr key={user.id}>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {user.id}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {user.email}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {user.name}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {user.credits}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {user.role}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap">
                      <span
                        className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${
                          user.isActive
                            ? 'bg-green-100 text-green-800'
                            : 'bg-red-100 text-red-800'
                        }`}
                      >
                        {user.isActive ? t('subscription.active') : t('subscription.inactive')}
                      </span>
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                      {new Date(user.createdAt).toLocaleDateString('ko-KR')}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm font-medium space-x-2">
                      <button
                        onClick={() => handleEditUser(user)}
                        className="text-blue-600 hover:text-blue-900"
                      >
                        {t('admin.edit')}
                      </button>
                      <button
                        onClick={() => handleDeleteUser(user.id)}
                        className="text-red-600 hover:text-red-900"
                      >
                        {t('admin.delete')}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            </div>
            {users.length === 0 && !loading && (
              <div className="hidden md:block text-center py-12 text-gray-500">
                {t('admin.no-users')}
              </div>
            )}

            {/* 페이징 */}
            {totalPages > 1 && (
              <div className="flex items-center justify-center gap-2 px-4 py-4 bg-gray-50">
                <button
                  onClick={() => handlePageChange(currentPage - 1)}
                  disabled={currentPage === 0}
                  className="px-4 py-2 border rounded-md disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-100"
                >
                  {t('admin.previous')}
                </button>

                <div className="flex gap-1">
                  {Array.from({ length: Math.min(totalPages, 5) }, (_, i) => {
                    let pageNum
                    if (totalPages <= 5) {
                      pageNum = i
                    } else if (currentPage < 3) {
                      pageNum = i
                    } else if (currentPage > totalPages - 3) {
                      pageNum = totalPages - 5 + i
                    } else {
                      pageNum = currentPage - 2 + i
                    }

                    return (
                      <button
                        key={pageNum}
                        onClick={() => handlePageChange(pageNum)}
                        className={`px-3 py-2 border rounded-md ${
                          currentPage === pageNum
                            ? 'bg-yellow-500 text-white border-yellow-500'
                            : 'hover:bg-gray-100'
                        }`}
                      >
                        {pageNum + 1}
                      </button>
                    )
                  })}
                </div>

                <button
                  onClick={() => handlePageChange(currentPage + 1)}
                  disabled={currentPage >= totalPages - 1}
                  className="px-4 py-2 border rounded-md disabled:opacity-50 disabled:cursor-not-allowed hover:bg-gray-100"
                >
                  {t('admin.next')}
                </button>

                <span className="ml-4 text-sm text-gray-600">
                  {currentPage + 1} / {totalPages} {t('admin.page')}
                </span>
              </div>
            )}
          </div>
          </div>
        )}

        {/* 이미지 관리 */}
        {activeTab === 'images' && (
          <div className="bg-white rounded-lg shadow overflow-hidden">
            {/* 모바일: 카드 형태 */}
            <div className="block md:hidden">
              {images.map((image) => {
                const fileUrl = image.s3FileUrl || image.fileUrl || ''
                const fileName = fileUrl ? fileUrl.substring(fileUrl.lastIndexOf('/') + 1) : '-'
                const isS3 = fileUrl && (fileUrl.includes('amazonaws.com') || fileUrl.includes('s3.'))
                const fileExtension = fileName.includes('.') ? fileName.substring(fileName.lastIndexOf('.') + 1).toUpperCase() : '-'
                
                return (
                  <div key={image.id} className="border-b border-gray-200 p-4">
                    <div className="flex items-start gap-3 mb-3">
                      {fileUrl ? (
                        <img
                          src={fileUrl}
                          alt={image.prompt || 'Image'}
                          className="h-20 w-20 object-contain rounded flex-shrink-0 bg-gray-100"
                          onError={(e) => {
                            e.target.style.display = 'none'
                          }}
                        />
                      ) : (
                        <div className="h-20 w-20 bg-gray-200 rounded flex items-center justify-center text-xs text-gray-400 flex-shrink-0">
                          No Image
                        </div>
                      )}
                      <div className="flex-1 min-w-0">
                        <div className="text-xs text-gray-500 mb-1">ID: {image.id}</div>
                        <div className="text-xs text-gray-500 truncate mb-2" title={fileName}>{fileName}</div>
                        <div className="text-xs text-gray-600 line-clamp-2 mb-2" title={image.prompt || '-'}>
                          {image.prompt || '-'}
                        </div>
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className={`px-2 py-0.5 text-xs rounded-full ${
                            isS3 ? 'bg-green-100 text-green-800' : 'bg-gray-100 text-gray-800'
                          }`}>
                            {fileExtension}
                          </span>
                          {isS3 && (
                            <span className="px-2 py-0.5 text-xs rounded-full bg-green-100 text-green-800">
                              S3
                            </span>
                          )}
                        </div>
                      </div>
                    </div>
                    <div className="text-xs text-gray-500 mb-3">
                      {new Date(image.createdAt).toLocaleDateString('ko-KR', {
                        year: 'numeric',
                        month: '2-digit',
                        day: '2-digit',
                        hour: '2-digit',
                        minute: '2-digit'
                      })}
                    </div>
                    <div className="flex flex-col gap-1.5">
                      {fileUrl && (
                        <a
                          href={fileUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="px-3 py-2 text-xs text-blue-600 hover:text-blue-900 hover:underline text-center border border-blue-200 rounded"
                        >
                          {t('admin.view')}
                        </a>
                      )}
                      <button
                        onClick={() => handleDeleteImage(image.id)}
                        className="px-3 py-2 text-xs bg-red-500 text-white rounded hover:bg-red-600"
                      >
                        {t('admin.delete')}
                      </button>
                    </div>
                  </div>
                )
              })}
              {images.length === 0 && !loading && (
                <div className="text-center py-12 text-gray-500">
                  {t('admin.no-images')}
                </div>
              )}
            </div>
            
            {/* 데스크톱: 테이블 형태 */}
            <div className="hidden md:block lg:overflow-x-visible xl:overflow-x-visible">
            <table className="w-full divide-y divide-gray-200">
              <thead className="bg-gray-50">
                <tr>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.thumbnail')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.id')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.file-name')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.prompt')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.user')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.file-type')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.s3-url')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.created-date')}
                  </th>
                  <th className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.actions')}
                  </th>
                </tr>
              </thead>
              <tbody className="bg-white divide-y divide-gray-200">
                {images.map((image) => {
                  const fileUrl = image.s3FileUrl || image.fileUrl || ''
                  const fileName = fileUrl ? fileUrl.substring(fileUrl.lastIndexOf('/') + 1) : '-'
                  const isS3 = fileUrl && (fileUrl.includes('amazonaws.com') || fileUrl.includes('s3.'))
                  const fileExtension = fileName.includes('.') ? fileName.substring(fileName.lastIndexOf('.') + 1).toUpperCase() : '-'
                  
                  return (
                    <tr key={image.id}>
                      <td className="px-3 py-4 whitespace-nowrap">
                        {fileUrl ? (
                          <img
                            src={fileUrl}
                            alt={image.prompt || 'Image'}
                            className="h-16 w-16 object-contain rounded bg-gray-100"
                            onError={(e) => {
                              e.target.style.display = 'none'
                            }}
                          />
                        ) : (
                          <div className="h-16 w-16 bg-gray-200 rounded flex items-center justify-center text-xs text-gray-400">
                            No Image
                          </div>
                        )}
                      </td>
                      <td className="px-3 py-4 whitespace-nowrap text-sm text-gray-900">
                        {image.id}
                      </td>
                      <td className="px-3 py-4 text-sm text-gray-900 max-w-[120px] truncate" title={fileName}>
                        {fileName}
                      </td>
                      <td className="px-3 py-4 text-sm text-gray-600 max-w-[200px] truncate" title={image.prompt || '-'}>
                        {image.prompt || '-'}
                      </td>
                      <td className="px-3 py-4 whitespace-nowrap text-sm text-gray-500">
                        User #{image.user?.id || image.userId || '-'}
                      </td>
                      <td className="px-3 py-4 whitespace-nowrap text-sm text-gray-500">
                        <span className={`px-2 py-1 text-xs rounded-full ${
                          isS3 ? 'bg-green-100 text-green-800' : 'bg-gray-100 text-gray-800'
                        }`}>
                          {fileExtension}
                        </span>
                      </td>
                      <td className="px-3 py-4 text-sm whitespace-nowrap">
                        {isS3 ? (
                          <span className="px-2 py-1 text-xs rounded-full bg-green-100 text-green-800">
                            S3
                          </span>
                        ) : (
                          <span className="px-2 py-1 text-xs rounded-full bg-gray-100 text-gray-800">
                            Local
                          </span>
                        )}
                      </td>
                      <td className="px-3 py-4 whitespace-nowrap text-sm text-gray-500">
                        {new Date(image.createdAt).toLocaleDateString('ko-KR', {
                          year: 'numeric',
                          month: '2-digit',
                          day: '2-digit',
                          hour: '2-digit',
                          minute: '2-digit'
                        })}
                      </td>
                      <td className="px-3 py-4 whitespace-nowrap text-sm font-medium space-x-2">
                        {fileUrl && (
                          <a
                            href={fileUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="text-blue-600 hover:text-blue-900"
                          >
                            {t('admin.view')}
                          </a>
                        )}
                        <button
                          onClick={() => handleDeleteImage(image.id)}
                          className="text-red-600 hover:text-red-900"
                        >
                          {t('admin.delete')}
                        </button>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
            </div>
            {images.length === 0 && !loading && (
              <div className="hidden md:block text-center py-12 text-gray-500">
                {t('admin.no-images')}
              </div>
            )}
          </div>
        )}

        {/* 비디오 관리 */}
        {activeTab === 'videos' && (
          <div className="bg-white rounded-lg shadow overflow-hidden">
            {/* 모바일: 카드 형태 */}
            <div className="block md:hidden">
              {videos.map((video) => {
                const videoUrl = getVideoUrl(video)
                const fileUrl = video.fileUrl || video.s3FileUrl || video.originalFileUrl || ''
                const fileName = fileUrl ? fileUrl.substring(fileUrl.lastIndexOf('/') + 1) : '-'
                const isS3 = fileUrl && (fileUrl.includes('amazonaws.com') || fileUrl.includes('s3.'))
                const fileExtension = fileName.includes('.') ? fileName.substring(fileName.lastIndexOf('.') + 1).toUpperCase() : '-'
                const videoType = video.hlsPlaylistUrl || video.videoEncodingType === 'hls' ? 'HLS' : video.encodedFileUrl ? '인코딩' : '원본'
                // 파일 타입 표시: HLS인 경우 "HLS", 아니면 파일 확장자
                const displayFileType = videoType === 'HLS' ? 'HLS' : fileExtension
                
                return (
                  <div key={video.id} className="border-b border-gray-200 p-4">
                    <div className="flex items-start gap-3 mb-3">
                      {video.thumbnailUrl ? (
                        <img
                          src={video.thumbnailUrl}
                          alt={video.title || 'Video'}
                          className="h-20 w-20 object-cover rounded flex-shrink-0 cursor-pointer hover:opacity-80"
                          onClick={() => handleViewVideo(video)}
                          onError={(e) => {
                            e.target.style.display = 'none'
                          }}
                        />
                      ) : (
                        <div className="h-20 w-20 bg-gray-200 rounded flex items-center justify-center text-xs text-gray-400 flex-shrink-0">
                          No Video
                        </div>
                      )}
                      <div className="flex-1 min-w-0">
                        <div className="font-semibold text-sm mb-1 truncate">{video.title || '-'}</div>
                        <div className="text-xs text-gray-500 mb-1">ID: {video.id}</div>
                        <div className="text-xs text-gray-500 truncate" title={fileName}>{fileName}</div>
                        <div className="flex items-center gap-2 mt-2 flex-wrap">
                          <span className="text-xs text-gray-600">{videoType}</span>
                          <span className={`px-2 py-0.5 text-xs rounded-full ${
                            displayFileType === 'HLS' ? 'bg-purple-100 text-purple-800' :
                            isS3 ? 'bg-green-100 text-green-800' : 'bg-gray-100 text-gray-800'
                          }`}>
                            {displayFileType}
                          </span>
                          {isS3 && (
                            <span className="px-2 py-0.5 text-xs rounded-full bg-green-100 text-green-800">
                              S3
                            </span>
                          )}
                          <span className={`px-2 py-0.5 text-xs rounded-full ${
                            video.status === 'READY' || video.status === 'COMPLETED' || video.status === 'ready'
                              ? 'bg-green-100 text-green-800'
                              : video.status === 'PROCESSING' || video.status === 'UPLOADING' || video.status === 'processing' || video.status === 'uploading'
                              ? 'bg-yellow-100 text-yellow-800'
                              : 'bg-red-100 text-red-800'
                          }`}>
                            {video.status || 'UNKNOWN'}
                          </span>
                          {video.hlsPlaylistUrl && (
                            <span className="px-2 py-0.5 text-xs rounded-full bg-purple-100 text-purple-800">
                              HLS 상태
                            </span>
                          )}
                          {conversionStatus[video.id] && (
                            <div className={`flex items-center gap-1 px-2 py-0.5 rounded-full text-xs ${
                              conversionStatus[video.id].status === 'processing' ? 'bg-blue-100 text-blue-800' :
                              conversionStatus[video.id].status === 'completed' ? 'bg-green-100 text-green-800' :
                              conversionStatus[video.id].status === 'failed' || conversionStatus[video.id].status === 'error' ? 'bg-red-100 text-red-800' :
                              'bg-gray-100 text-gray-800'
                            }`}>
                              {conversionStatus[video.id].status === 'processing' && <Loader2 className="w-3 h-3 animate-spin" />}
                              {conversionStatus[video.id].status === 'completed' && <CheckCircle2 className="w-3 h-3" />}
                              {(conversionStatus[video.id].status === 'failed' || conversionStatus[video.id].status === 'error') && <XCircle className="w-3 h-3" />}
                              <span>{conversionStatus[video.id].message}</span>
                            </div>
                          )}
                        </div>
                      </div>
                    </div>
                    <div className="text-xs text-gray-500 mb-3">
                      {new Date(video.createdAt).toLocaleDateString('ko-KR', {
                        year: 'numeric',
                        month: '2-digit',
                        day: '2-digit',
                        hour: '2-digit',
                        minute: '2-digit'
                      })}
                    </div>
                    <div className="flex flex-col gap-1.5">
                      <button
                        onClick={() => handleViewVideo(video)}
                        className="px-3 py-2 text-xs bg-blue-500 text-white rounded hover:bg-blue-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                        disabled={loading}
                      >
                        {t('admin.view')} ({videoType})
                      </button>
                      {(!video.hlsPlaylistUrl || video.hlsPlaylistUrl === '' || video.hlsPlaylistUrl === null) && (
                        <button
                          onClick={() => handleConvertHLS(video.id)}
                          className="px-3 py-2 text-xs bg-purple-500 text-white rounded hover:bg-purple-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                          disabled={loading}
                        >
                          HLS 변환
                        </button>
                      )}
                      {(!video.hlsPlaylistUrl || video.hlsPlaylistUrl === '' || video.hlsPlaylistUrl === null || video.status !== 'ready') && (
                        <button
                          onClick={() => handleGenerateHLSAndThumbnail(video.id)}
                          className="px-3 py-2 text-xs bg-green-500 text-white rounded hover:bg-green-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                          disabled={loading}
                        >
                          HLS 생성
                        </button>
                      )}
                      <button
                        onClick={() => handleDeleteVideo(video.id)}
                        className="px-3 py-2 text-xs bg-red-500 text-white rounded hover:bg-red-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                        disabled={loading}
                      >
                        동영상 삭제
                      </button>
                    </div>
                  </div>
                )
              })}
              {videos.length === 0 && !loading && (
                <div className="text-center py-12 text-gray-500">
                  {t('admin.no-videos')}
                </div>
              )}
            </div>
            
            {/* 데스크톱: 테이블 형태 */}
            <div className="hidden md:block">
            <table className="w-full divide-y divide-gray-200">
              <thead className="bg-gray-50">
                <tr>
                  <th className="w-20 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.thumbnail')}
                  </th>
                  <th className="w-16 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.id')}
                  </th>
                  <th className="w-32 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.video-title')}
                  </th>
                  <th className="w-40 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.file-name')}
                  </th>
                  <th className="w-24 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.user')}
                  </th>
                  <th className="w-20 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.file-type')}
                  </th>
                  <th className="w-20 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.s3-url')}
                  </th>
                  <th className="w-24 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.status')}
                  </th>
                  <th className="w-32 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.created-date')}
                  </th>
                  <th className="w-48 px-2 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.actions')}
                  </th>
                </tr>
              </thead>
              <tbody className="bg-white divide-y divide-gray-200">
                {videos.map((video) => {
                  // 비디오 URL 우선순위 적용
                  const videoUrl = getVideoUrl(video)
                  const fileUrl = video.fileUrl || video.s3FileUrl || video.originalFileUrl || ''
                  const fileName = fileUrl ? fileUrl.substring(fileUrl.lastIndexOf('/') + 1) : '-'
                  const isS3 = fileUrl && (fileUrl.includes('amazonaws.com') || fileUrl.includes('s3.'))
                  const fileExtension = fileName.includes('.') ? fileName.substring(fileName.lastIndexOf('.') + 1).toUpperCase() : '-'
                  
                  // 비디오 타입 표시
                  const videoType = video.hlsPlaylistUrl || video.videoEncodingType === 'hls' ? 'HLS' : video.encodedFileUrl ? '인코딩' : '원본'
                  // 파일 타입 표시: HLS인 경우 "HLS", 아니면 파일 확장자
                  const displayFileType = videoType === 'HLS' ? 'HLS' : fileExtension
                  
                  return (
                    <tr key={video.id}>
                      <td className="px-2 py-3">
                        {video.thumbnailUrl ? (
                          <img
                            src={video.thumbnailUrl}
                            alt={video.title || 'Video'}
                            className="h-12 w-12 object-cover rounded cursor-pointer hover:opacity-80"
                            onClick={() => handleViewVideo(video)}
                            onError={(e) => {
                              e.target.style.display = 'none'
                            }}
                          />
                        ) : (
                          <div className="h-12 w-12 bg-gray-200 rounded flex items-center justify-center text-xs text-gray-400">
                            No
                          </div>
                        )}
                      </td>
                      <td className="px-2 py-3 text-xs text-gray-900">
                        {video.id}
                      </td>
                      <td className="px-2 py-3 text-xs text-gray-900 break-words" title={video.title || '-'}>
                        {video.title || '-'}
                      </td>
                      <td className="px-2 py-3 text-xs text-gray-900 break-words" title={fileName}>
                        {fileName}
                      </td>
                      <td className="px-2 py-3 text-xs text-gray-500 break-words">
                        #{video.user?.id || video.userId || '-'}
                      </td>
                      <td className="px-2 py-3 text-xs break-words">
                        <span className={`px-1.5 py-0.5 rounded-full inline-block ${
                          displayFileType === 'HLS' ? 'bg-purple-100 text-purple-800' :
                          isS3 ? 'bg-green-100 text-green-800' : 'bg-gray-100 text-gray-800'
                        }`}>
                          {displayFileType}
                        </span>
                      </td>
                      <td className="px-2 py-3 text-xs break-words">
                        {isS3 ? (
                          <span className="px-1.5 py-0.5 rounded-full bg-green-100 text-green-800 inline-block">
                            S3
                          </span>
                        ) : (
                          <span className="px-1.5 py-0.5 rounded-full bg-gray-100 text-gray-800 inline-block">
                            Local
                          </span>
                        )}
                      </td>
                      <td className="px-2 py-3 break-words">
                        <div className="flex flex-col gap-1">
                          <span
                            className={`px-1.5 py-0.5 inline-flex text-xs leading-4 font-semibold rounded-full ${
                              video.status === 'READY' || video.status === 'COMPLETED' || video.status === 'ready'
                                ? 'bg-green-100 text-green-800'
                                : video.status === 'PROCESSING' || video.status === 'UPLOADING' || video.status === 'processing' || video.status === 'uploading'
                                ? 'bg-yellow-100 text-yellow-800'
                                : 'bg-red-100 text-red-800'
                            }`}
                          >
                            {video.status || 'UNKNOWN'}
                          </span>
                          {video.hlsPlaylistUrl && (
                            <span className="px-1.5 py-0.5 inline-flex text-xs leading-4 font-semibold rounded-full bg-purple-100 text-purple-800">
                              HLS 상태
                            </span>
                          )}
                          {conversionStatus[video.id] && (
                            <div className={`flex items-center gap-1 px-1.5 py-0.5 rounded-full text-xs ${
                              conversionStatus[video.id].status === 'processing' ? 'bg-blue-100 text-blue-800' :
                              conversionStatus[video.id].status === 'completed' ? 'bg-green-100 text-green-800' :
                              conversionStatus[video.id].status === 'failed' || conversionStatus[video.id].status === 'error' ? 'bg-red-100 text-red-800' :
                              'bg-gray-100 text-gray-800'
                            }`}>
                              {conversionStatus[video.id].status === 'processing' && <Loader2 className="w-3 h-3 animate-spin" />}
                              {conversionStatus[video.id].status === 'completed' && <CheckCircle2 className="w-3 h-3" />}
                              {(conversionStatus[video.id].status === 'failed' || conversionStatus[video.id].status === 'error') && <XCircle className="w-3 h-3" />}
                              <span>{conversionStatus[video.id].message}</span>
                            </div>
                          )}
                        </div>
                      </td>
                      <td className="px-2 py-3 text-xs text-gray-500 break-words">
                        {new Date(video.createdAt).toLocaleDateString('ko-KR', {
                          month: '2-digit',
                          day: '2-digit',
                          hour: '2-digit',
                          minute: '2-digit'
                        })}
                      </td>
                      <td className="px-2 py-3 text-xs font-medium break-words">
                        <div className="flex flex-col gap-1">
                          <button
                            onClick={() => handleViewVideo(video)}
                            className="px-2 py-1 bg-blue-500 text-white rounded hover:bg-blue-600 disabled:bg-gray-400 disabled:cursor-not-allowed text-center"
                            disabled={loading}
                            title={`보기 (${videoType})`}
                          >
                            보기
                          </button>
                          {(!video.hlsPlaylistUrl || video.hlsPlaylistUrl === '' || video.hlsPlaylistUrl === null) && (
                            <button
                              onClick={() => handleConvertHLS(video.id)}
                              className="px-2 py-1 text-xs bg-purple-500 text-white rounded hover:bg-purple-600 disabled:bg-gray-400 disabled:cursor-not-allowed whitespace-nowrap"
                              disabled={loading}
                              title="HLS 변환"
                            >
                              HLS 변환
                            </button>
                          )}
                          {(!video.hlsPlaylistUrl || video.hlsPlaylistUrl === '' || video.hlsPlaylistUrl === null || video.status !== 'ready') && (
                            <button
                              onClick={() => handleGenerateHLSAndThumbnail(video.id)}
                              className="px-2 py-1 text-xs bg-green-500 text-white rounded hover:bg-green-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                              disabled={loading}
                              title="HLS와 썸네일 생성"
                            >
                              HLS 생성
                            </button>
                          )}
                          <button
                            onClick={() => handleDeleteVideo(video.id)}
                            className="px-2 py-1 text-xs bg-red-500 text-white rounded hover:bg-red-600 disabled:bg-gray-400 disabled:cursor-not-allowed"
                            disabled={loading}
                            title="동영상 전체 삭제"
                          >
                            삭제
                          </button>
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
            </div>
            {videos.length === 0 && !loading && (
              <div className="text-center py-12 text-gray-500">
                {t('admin.no-videos')}
              </div>
            )}
          </div>
        )}

        {/* 결제 내역 */}
        {activeTab === 'payments' && (
          <div className="bg-white rounded-lg shadow overflow-hidden">
            {/* 모바일: 카드 형태 */}
            <div className="block md:hidden">
              {payments.map((payment) => (
                <div key={payment.id} className="border-b border-gray-200 p-4">
                  <div className="font-semibold text-sm mb-2">주문 ID: {payment.orderId}</div>
                  <div className="text-xs text-gray-500 space-y-1 mb-3">
                    <div>금액: ${payment.amount}</div>
                    <div>크레딧: {payment.credits}</div>
                    <div>결제일: {new Date(payment.createdAt).toLocaleDateString('ko-KR')}</div>
                  </div>
                  <div>
                    <span className={`px-2 py-1 text-xs rounded-full ${
                      payment.status === 'DONE'
                        ? 'bg-green-100 text-green-800'
                        : payment.status === 'PENDING'
                        ? 'bg-yellow-100 text-yellow-800'
                        : 'bg-red-100 text-red-800'
                    }`}>
                      {payment.status}
                    </span>
                  </div>
                </div>
              ))}
              {payments.length === 0 && !loading && (
                <div className="text-center py-12 text-gray-500">
                  결제 내역이 없습니다.
                </div>
              )}
            </div>
            
            {/* 데스크톱: 테이블 형태 */}
            <div className="hidden md:block overflow-x-auto">
            <table className="min-w-full divide-y divide-gray-200">
              <thead className="bg-gray-50">
                <tr>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.order-id')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.amount')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.credits')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.status')}
                  </th>
                  <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">
                    {t('admin.payment-date')}
                  </th>
                </tr>
              </thead>
              <tbody className="bg-white divide-y divide-gray-200">
                {payments.map((payment) => (
                  <tr key={payment.id}>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {payment.orderId}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      ${payment.amount}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-900">
                      {payment.credits}
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap">
                      <span
                        className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${
                          payment.status === 'DONE'
                            ? 'bg-green-100 text-green-800'
                            : payment.status === 'PENDING'
                            ? 'bg-yellow-100 text-yellow-800'
                            : 'bg-red-100 text-red-800'
                        }`}
                      >
                        {payment.status}
                      </span>
                    </td>
                    <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                      {new Date(payment.createdAt).toLocaleDateString('ko-KR')}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            </div>
            {payments.length === 0 && !loading && (
              <div className="hidden md:block text-center py-12 text-gray-500">
                결제 내역이 없습니다.
              </div>
            )}
          </div>
        )}

        {loading && (
          <div className="flex justify-center items-center py-12">
            <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-yellow-500"></div>
          </div>
        )}

        {/* 사용자 수정 모달 */}
        {editingUser && (
          <div className="fixed inset-0 bg-black bg-opacity-50 flex items-center justify-center z-50">
            <div className="bg-white rounded-lg p-6 w-full max-w-md">
              <h2 className="text-xl font-bold mb-4">{t('admin.edit-user')}</h2>

              <div className="space-y-4">
                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">
                    {t('admin.email')}
                  </label>
                  <input
                    type="text"
                    value={editingUser.email}
                    disabled
                    className="w-full px-3 py-2 border rounded-md bg-gray-100"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">
                    {t('admin.name')}
                  </label>
                  <input
                    type="text"
                    value={editForm.name}
                    onChange={(e) => setEditForm({ ...editForm, name: e.target.value })}
                    className="w-full px-3 py-2 border rounded-md focus:outline-none focus:ring-2 focus:ring-yellow-500"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">
                    {t('admin.credits')}
                  </label>
                  <input
                    type="number"
                    value={editForm.credits}
                    onChange={(e) =>
                      setEditForm({ ...editForm, credits: parseInt(e.target.value) })
                    }
                    className="w-full px-3 py-2 border rounded-md focus:outline-none focus:ring-2 focus:ring-yellow-500"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">
                    {t('admin.role')}
                  </label>
                  <select
                    value={editForm.role}
                    onChange={(e) => setEditForm({ ...editForm, role: e.target.value })}
                    className="w-full px-3 py-2 border rounded-md focus:outline-none focus:ring-2 focus:ring-yellow-500"
                  >
                    <option value="USER">USER</option>
                    <option value="ADMIN">ADMIN</option>
                    <option value="SUPER_ADMIN">SUPER_ADMIN</option>
                  </select>
                </div>

                <div className="flex items-center">
                  <input
                    type="checkbox"
                    id="isActive"
                    checked={editForm.isActive}
                    onChange={(e) =>
                      setEditForm({ ...editForm, isActive: e.target.checked })
                    }
                    className="h-4 w-4 text-yellow-500 focus:ring-yellow-500 border-gray-300 rounded"
                  />
                  <label htmlFor="isActive" className="ml-2 text-sm font-medium text-gray-700">
                    {t('admin.active-status')}
                  </label>
                </div>
              </div>

              <div className="flex gap-2 mt-6">
                <button
                  onClick={handleSaveUser}
                  className="flex-1 px-4 py-2 bg-yellow-500 text-white rounded-md hover:bg-yellow-600"
                >
                  {t('video.save')}
                </button>
                <button
                  onClick={handleCancelEdit}
                  className="flex-1 px-4 py-2 bg-gray-500 text-white rounded-md hover:bg-gray-600"
                >
                  {t('video.cancel')}
                </button>
              </div>
            </div>
          </div>
        )}
        
        {/* HLS 변환 확인 다이얼로그 */}
        {showHLSConfirmDialog && (
          <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center z-[100] p-4">
            <div className="bg-white rounded-lg shadow-xl max-w-md w-full p-6">
              <h3 className="text-lg font-semibold text-gray-900 mb-4">HLS 변환 확인</h3>
              <p className="text-gray-600 mb-6">HLS 변환을 시작하시겠습니까?</p>
              <div className="flex gap-3 justify-end">
                <button
                  onClick={() => {
                    setShowHLSConfirmDialog(false)
                    setPendingHLSVideoId(null)
                  }}
                  className="px-4 py-2 text-gray-700 bg-gray-200 rounded-lg hover:bg-gray-300 transition-colors"
                >
                  취소
                </button>
                <button
                  onClick={confirmHLSConversion}
                  className="px-4 py-2 text-white bg-purple-500 rounded-lg hover:bg-purple-600 transition-colors"
                >
                  변환 시작
                </button>
              </div>
            </div>
          </div>
        )}

        {/* 비디오 다이얼로그 */}
        {showVideoDialog && selectedVideo && (
          <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center z-[100] p-4">
            <div className="bg-white rounded-2xl max-w-6xl w-full max-h-[90vh] overflow-hidden flex flex-col shadow-2xl">
              {/* 헤더 */}
              <div className="flex items-center justify-between p-4 border-b border-gray-200">
                <div className="flex-1">
                  <h2 className="text-lg font-semibold text-gray-900 truncate">
                    {selectedVideo.title || `비디오 #${selectedVideo.id}`}
                  </h2>
                  <div className="flex items-center gap-2 mt-1">
                    <span className="text-xs text-gray-500">
                      {selectedVideo.hlsPlaylistUrl ? 'HLS' : selectedVideo.encodedFileUrl ? '인코딩' : '원본'}
                    </span>
                    {selectedVideo.status && (
                      <span className={`px-2 py-0.5 text-xs rounded-full ${
                        selectedVideo.status === 'READY' || selectedVideo.status === 'COMPLETED' || selectedVideo.status === 'ready'
                          ? 'bg-green-100 text-green-800'
                          : selectedVideo.status === 'PROCESSING' || selectedVideo.status === 'UPLOADING' || selectedVideo.status === 'processing' || selectedVideo.status === 'uploading'
                          ? 'bg-yellow-100 text-yellow-800'
                          : 'bg-red-100 text-red-800'
                      }`}>
                        {selectedVideo.status}
                      </span>
                    )}
                  </div>
                </div>
                <button
                  onClick={() => setShowVideoDialog(false)}
                  className="p-2 text-gray-400 hover:text-gray-600 hover:bg-gray-100 rounded-full transition-colors"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>
              
              {/* 비디오 플레이어 */}
              <div className="flex-1 bg-black flex items-center justify-center p-4 overflow-auto">
                <HLSVideoPlayer
                  key={`dialog-${selectedVideo.id}-${selectedVideo.hlsPlaylistUrl || getVideoUrl(selectedVideo)}`}
                  hlsPlaylistUrl={selectedVideo.hlsPlaylistUrl}
                  fallbackUrl={getVideoUrl(selectedVideo)}
                  thumbnailUrl={selectedVideo.thumbnailUrl || null}
                  autoPlay={true}
                  muted={true}
                  controls={true}
                />
              </div>
              
              {/* 썸네일 표시 */}
              {selectedVideo.thumbnailUrl && (
                <div className="p-4 border-t border-gray-200 bg-gray-50">
                  <div className="text-sm font-medium text-gray-700 mb-2">썸네일</div>
                  <div className="flex items-center gap-4">
                    <img
                      src={selectedVideo.thumbnailUrl}
                      alt="Thumbnail"
                      className="h-24 w-24 object-cover rounded border border-gray-300"
                      onError={(e) => {
                        e.target.style.display = 'none'
                      }}
                    />
                    <div className="flex-1 text-xs text-gray-600">
                      <div className="mb-1">썸네일 URL:</div>
                      <div className="break-all text-gray-500">{selectedVideo.thumbnailUrl}</div>
                    </div>
                  </div>
                </div>
              )}
              
              {/* 비디오 정보 */}
              <div className="p-4 border-t border-gray-200 bg-gray-50">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-sm">
                  <div>
                    <div className="font-medium text-gray-700 mb-1">비디오 URL (현재 사용 중)</div>
                    <div className="text-xs text-gray-600 break-all">
                      {getVideoUrl(selectedVideo) || 'N/A'}
                    </div>
                  </div>
                  {selectedVideo.hlsPlaylistUrl && (
                    <div>
                      <div className="font-medium text-gray-700 mb-1">HLS 플레이리스트</div>
                      <div className="text-xs text-gray-600 break-all">
                        {selectedVideo.hlsPlaylistUrl}
                      </div>
                    </div>
                  )}
                  {selectedVideo.encodedFileUrl && (
                    <div>
                      <div className="font-medium text-gray-700 mb-1">인코딩된 파일</div>
                      <div className="text-xs text-gray-600 break-all">
                        {selectedVideo.encodedFileUrl}
                      </div>
                    </div>
                  )}
                  {selectedVideo.originalFileUrl && (
                    <div>
                      <div className="font-medium text-gray-700 mb-1">원본 파일</div>
                      <div className="text-xs text-gray-600 break-all">
                        {selectedVideo.originalFileUrl}
                      </div>
                    </div>
                  )}
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

function DashboardCard({ title, value, icon, trend }) {
  return (
    <div className="bg-white overflow-hidden shadow rounded-lg border border-gray-200 hover:shadow-md transition-shadow">
      <div className="px-4 py-5 sm:p-6">
        <div className="flex items-center justify-between">
          <dt className="text-sm font-medium text-gray-500 truncate">{title}</dt>
          {icon && <div className="text-gray-400">{icon}</div>}
        </div>
        <dd className="mt-2 text-2xl sm:text-3xl font-semibold text-gray-900">{value}</dd>
        {trend && (
          <p className={`mt-2 text-xs ${trend > 0 ? 'text-green-600' : 'text-red-600'}`}>
            {trend > 0 ? '↑' : '↓'} {Math.abs(trend)}% 전월 대비
          </p>
        )}
      </div>
    </div>
  )
}
