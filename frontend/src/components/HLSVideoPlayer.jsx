import { useState, useEffect, useRef } from 'react'
import Hls from 'hls.js'

/**
 * HLS.js를 사용한 비디오 플레이어 컴포넌트
 * 관리자 페이지와 동일한 HLS 재생 로직을 사용
 */
export default function HLSVideoPlayer({ 
  hlsPlaylistUrl, 
  fallbackUrl, 
  thumbnailUrl,
  className = "max-w-full max-h-[80vh] w-auto h-auto relative z-10",
  autoPlay = true,
  muted = true,
  controls = true
}) {
  const videoRef = useRef(null)
  const hlsRef = useRef(null)
  const [useHLS, setUseHLS] = useState(!!hlsPlaylistUrl)
  const [isLoading, setIsLoading] = useState(true)
  const [canPlay, setCanPlay] = useState(false)
  const [error, setError] = useState(null)

  useEffect(() => {
    const video = videoRef.current
    if (!video) return

    // HLS.js 정리 함수
    const cleanup = () => {
      if (hlsRef.current) {
        hlsRef.current.destroy()
        hlsRef.current = null
      }
    }

    // HLS URL이 있고 HLS.js가 지원되는 경우
    if (useHLS && hlsPlaylistUrl && Hls.isSupported()) {
      console.log('HLS.js로 재생 시작:', hlsPlaylistUrl)
      setError(null)
      setIsLoading(true)
      setCanPlay(false)

      // 기존 HLS 인스턴스 정리
      cleanup()

      // 새 HLS 인스턴스 생성
      const hls = new Hls({
        enableWorker: true,
        lowLatencyMode: false,
        backBufferLength: 90
      })

      hlsRef.current = hls

      // 에러 핸들링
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

      // HLS 로드 완료
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        console.log('HLS 매니페스트 파싱 완료')
        setIsLoading(false)
      })

      // HLS 로드
      hls.loadSource(hlsPlaylistUrl)
      hls.attachMedia(video)

    } else if (useHLS && hlsPlaylistUrl && video.canPlayType('application/vnd.apple.mpegurl')) {
      // Safari 등 네이티브 HLS 지원 브라우저
      console.log('네이티브 HLS 지원, 직접 재생:', hlsPlaylistUrl)
      setError(null)
      setIsLoading(true)
      setCanPlay(false)
      video.src = hlsPlaylistUrl
      video.load()
    } else if (useHLS && hlsPlaylistUrl) {
      // HLS.js도 지원 안 되고 네이티브도 지원 안 되는 경우
      console.warn('HLS 재생을 지원하지 않는 브라우저, MP4로 전환')
      setError('HLS 재생을 지원하지 않는 브라우저입니다.')
      setUseHLS(false)
      if (fallbackUrl) {
        video.src = fallbackUrl
        video.load()
      }
    } else if (fallbackUrl) {
      // MP4 재생
      console.log('MP4 재생:', fallbackUrl)
      setError(null)
      setIsLoading(true)
      setCanPlay(false)
      video.src = fallbackUrl
      video.load()
    }

    return cleanup
  }, [hlsPlaylistUrl, fallbackUrl, useHLS])

  const handleCanPlay = async () => {
    setIsLoading(false)
    setCanPlay(true)
    // 자동 재생 시도
    if (videoRef.current && autoPlay) {
      try {
        await videoRef.current.play()
      } catch (error) {
        // 자동 재생이 차단된 경우 무시 (사용자가 재생 버튼 클릭 가능)
      }
    }
  }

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
        video.src = fallbackUrl
        video.load()
      }
    }
  }

  // 전체화면 기능 - video 요소의 전체화면 요청을 처리
  useEffect(() => {
    const video = videoRef.current
    if (!video) return

    // 전체화면 요청 함수
    const requestFullscreen = () => {
      if (video.requestFullscreen) {
        video.requestFullscreen().catch(err => {
          console.error('전체화면 요청 실패:', err)
        })
      } else if (video.webkitRequestFullscreen) {
        video.webkitRequestFullscreen()
      } else if (video.webkitEnterFullscreen) {
        // iOS Safari
        video.webkitEnterFullscreen()
      } else if (video.mozRequestFullScreen) {
        video.mozRequestFullScreen()
      } else if (video.msRequestFullscreen) {
        video.msRequestFullscreen()
      }
    }

    // video 요소가 마운트된 후 전체화면 메서드가 있는지 확인하고, 없으면 추가
    // (일부 브라우저에서는 video 요소에 전체화면 메서드가 없을 수 있음)
    const checkAndAddFullscreen = () => {
      if (!video.requestFullscreen && !video.webkitRequestFullscreen && !video.mozRequestFullScreen && !video.msRequestFullscreen) {
        // 전체화면 메서드가 없으면 추가
        if (document.documentElement.requestFullscreen) {
          video.requestFullscreen = () => document.documentElement.requestFullscreen()
        } else if (document.documentElement.webkitRequestFullscreen) {
          video.webkitRequestFullscreen = () => document.documentElement.webkitRequestFullscreen()
        } else if (document.documentElement.mozRequestFullScreen) {
          video.mozRequestFullScreen = () => document.documentElement.mozRequestFullScreen()
        } else if (document.documentElement.msRequestFullscreen) {
          video.msRequestFullscreen = () => document.documentElement.msRequestFullscreen()
        }
      }
    }

    // 비디오가 로드된 후 확인
    const handleLoadedMetadata = () => {
      checkAndAddFullscreen()
    }

    video.addEventListener('loadedmetadata', handleLoadedMetadata)
    
    // 즉시 확인
    checkAndAddFullscreen()

    // 비디오 더블클릭 시 전체화면 (추가 기능)
    const handleDblClick = (e) => {
      if (e.target === video) {
        requestFullscreen()
      }
    }

    video.addEventListener('dblclick', handleDblClick)

    return () => {
      video.removeEventListener('loadedmetadata', handleLoadedMetadata)
      video.removeEventListener('dblclick', handleDblClick)
    }
  }, [])

  return (
    <div className="relative bg-black rounded-lg overflow-hidden">
      {/* 썸네일 배경 (항상 표시) */}
      {thumbnailUrl && (
        <div 
          className="absolute inset-0 bg-cover bg-center pointer-events-none z-0"
          style={{ 
            backgroundImage: `url(${thumbnailUrl})`,
            opacity: isLoading && !canPlay ? 0.95 : 0.3
          }}
        />
      )}
      {/* 썸네일이 없을 때 플레이스홀더 */}
      {!thumbnailUrl && (
        <div className="absolute inset-0 flex items-center justify-center bg-gray-900 pointer-events-none z-0">
          <div className="text-gray-500 text-sm">썸네일 생성 중...</div>
        </div>
      )}
      {error && (
        <div className="absolute inset-0 flex items-center justify-center bg-red-900/50 z-20">
          <div className="bg-red-600 text-white px-4 py-2 rounded text-sm">
            {error}
          </div>
        </div>
      )}
      <video
        ref={videoRef}
        controls={controls}
        controlsList="nodownload"
        autoPlay={autoPlay}
        muted={muted}
        className={className}
        style={{ objectFit: 'contain' }}
        preload="metadata"
        poster={thumbnailUrl || undefined}
        onLoadStart={() => {
          setIsLoading(true)
          setCanPlay(false)
        }}
        onWaiting={() => setIsLoading(true)}
        onCanPlay={handleCanPlay}
        onPlaying={() => {
          setIsLoading(false)
          setCanPlay(true)
          setError(null)
        }}
        onError={handleError}
        playsInline
      >
        {/* HLS.js를 사용하므로 source 태그는 사용하지 않음 */}
        {!useHLS && fallbackUrl && (
          <source src={fallbackUrl} type="video/mp4" />
        )}
      </video>
    </div>
  )
}
