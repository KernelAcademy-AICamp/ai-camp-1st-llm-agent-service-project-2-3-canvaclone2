import HLSVideoPlayer from './HLSVideoPlayer'

/**
 * Video.js를 사용한 비디오 플레이어 컴포넌트 (레거시 호환성)
 * HLS.js를 사용하는 HLSVideoPlayer로 대체
 */
export default function VideoPlayer({ 
  hlsPlaylistUrl, 
  originalFileUrl, 
  thumbnailUrl,
  options = {} 
}) {
  // HLSVideoPlayer 사용 (관리자 페이지와 동일한 로직)
  return (
    <HLSVideoPlayer
      hlsPlaylistUrl={hlsPlaylistUrl}
      fallbackUrl={originalFileUrl}
      thumbnailUrl={thumbnailUrl}
      className="w-full h-full"
      autoPlay={false}
      muted={false}
      controls={true}
    />
  )
}
