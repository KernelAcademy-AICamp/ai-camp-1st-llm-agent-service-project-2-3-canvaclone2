"""
동영상 배경 제거 모듈
무료 오픈소스 라이브러리를 사용한 동영상 배경 제거 기능

지원 방법:
1. rembg + MoviePy - AI 기반 고품질 배경 제거 (프레임별 처리)
2. ffmpeg - 크로마키 배경 제거 (빠름, 제한적)
"""

import io
import base64
import os
import tempfile
from typing import Optional
import logging

logger = logging.getLogger(__name__)

# rembg 사용 가능 여부 확인
try:
    from rembg import remove, new_session
    REMBG_AVAILABLE = True
except ImportError:
    REMBG_AVAILABLE = False
    logger.info("rembg not available. Install with: pip install rembg")

# MoviePy 사용 가능 여부 확인
try:
    from moviepy.editor import VideoFileClip, ImageSequenceClip
    MOVIEPY_AVAILABLE = True
except ImportError:
    MOVIEPY_AVAILABLE = False
    logger.info("moviepy not available. Install with: pip install moviepy")


class VideoBackgroundRemover:
    """동영상 배경 제거 클래스"""
    
    def __init__(self, method: str = "rembg", model_name: str = "u2net", fps: int = 30):
        """
        Args:
            method: 배경 제거 방법 ("rembg", "ffmpeg")
            model_name: rembg 모델 이름 ("u2net", "u2net_human_seg" 등)
            fps: 출력 동영상 FPS (기본값: 30)
        """
        self.method = method
        self.model_name = model_name
        self.fps = fps
        self.rembg_session = None
        
        if method == "rembg" and REMBG_AVAILABLE:
            self._init_rembg()
    
    def _init_rembg(self):
        """rembg 세션 초기화"""
        try:
            self.rembg_session = new_session(self.model_name)
            logger.info(f"rembg session initialized with model: {self.model_name}")
        except Exception as e:
            logger.warning(f"Failed to initialize rembg: {e}")
            self.method = "ffmpeg"
            self.rembg_session = None
    
    def remove_background_rembg(self, video_path: str, output_path: str) -> str:
        """
        rembg를 사용한 AI 기반 동영상 배경 제거 (프레임별 처리)
        
        Args:
            video_path: 입력 동영상 파일 경로
            output_path: 출력 동영상 파일 경로
            
        Returns:
            출력 동영상 파일 경로
        """
        if not REMBG_AVAILABLE or not MOVIEPY_AVAILABLE:
            raise RuntimeError("rembg and moviepy are required for this method")
        
        if not self.rembg_session:
            raise RuntimeError("rembg session not initialized")
        
        from PIL import Image
        import numpy as np
        
        # 동영상 로드
        video = VideoFileClip(video_path)
        original_fps = video.fps if video.fps else self.fps
        
        logger.info(f"Processing video: {video_path}")
        logger.info(f"Duration: {video.duration}s, FPS: {original_fps}, Resolution: {video.size}")
        
        # 프레임별로 배경 제거
        processed_frames = []
        frame_count = 0
        total_frames = int(video.duration * original_fps)
        
        for frame in video.iter_frames(fps=original_fps):
            frame_count += 1
            if frame_count % 10 == 0:
                logger.info(f"Processing frame {frame_count}/{total_frames}")
            
            # numpy 배열을 PIL Image로 변환
            frame_image = Image.fromarray(frame)
            
            # PIL Image를 바이트로 변환
            frame_bytes = io.BytesIO()
            frame_image.save(frame_bytes, format='PNG')
            frame_bytes = frame_bytes.getvalue()
            
            # rembg로 배경 제거
            output_bytes = remove(frame_bytes, session=self.rembg_session)
            
            # 결과를 PIL Image로 변환
            output_image = Image.open(io.BytesIO(output_bytes))
            
            # numpy 배열로 변환
            output_frame = np.array(output_image)
            processed_frames.append(output_frame)
        
        # 프레임들을 동영상으로 합치기
        logger.info(f"Creating output video with {len(processed_frames)} frames...")
        output_video = ImageSequenceClip(processed_frames, fps=original_fps)
        output_video.write_videofile(
            output_path,
            fps=original_fps,
            codec='libx264',
            audio_codec='aac',
            temp_audiofile=tempfile.mktemp(suffix='.m4a'),
            remove_temp=True,
            preset='medium'
        )
        
        # 원본 동영상의 오디오가 있으면 추가
        if video.audio is not None:
            final_video = VideoFileClip(output_path)
            final_video = final_video.set_audio(video.audio)
            final_video.write_videofile(
                output_path,
                fps=original_fps,
                codec='libx264',
                audio_codec='aac',
                temp_audiofile=tempfile.mktemp(suffix='.m4a'),
                remove_temp=True,
                preset='medium'
            )
            final_video.close()
        
        video.close()
        logger.info(f"Video background removal completed: {output_path}")
        
        return output_path
    
    def remove_background_ffmpeg(self, video_path: str, output_path: str, 
                                  chromakey_color: str = "0x00ff00") -> str:
        """
        ffmpeg를 사용한 크로마키 배경 제거
        
        Args:
            video_path: 입력 동영상 파일 경로
            output_path: 출력 동영상 파일 경로
            chromakey_color: 크로마키 색상 (기본값: 녹색 0x00ff00)
            
        Returns:
            출력 동영상 파일 경로
        """
        import subprocess
        
        # ffmpeg chromakey 필터 사용
        # chromakey=color=0x00ff00:similarity=0.1:blend=0.0
        cmd = [
            'ffmpeg',
            '-i', video_path,
            '-vf', f'chromakey=color={chromakey_color}:similarity=0.1:blend=0.0',
            '-c:v', 'libx264',
            '-c:a', 'copy',
            '-pix_fmt', 'yuva420p',  # 투명도 지원
            '-y',  # 덮어쓰기
            output_path
        ]
        
        try:
            result = subprocess.run(cmd, capture_output=True, text=True, check=True)
            logger.info(f"FFmpeg background removal completed: {output_path}")
            return output_path
        except subprocess.CalledProcessError as e:
            logger.error(f"FFmpeg error: {e.stderr}")
            raise RuntimeError(f"FFmpeg processing failed: {e.stderr}")
    
    def remove_background(self, video_data: bytes, output_format: str = "mp4") -> bytes:
        """
        동영상 배경 제거 메인 함수
        
        Args:
            video_data: 동영상 바이트 데이터
            output_format: 출력 형식 ("mp4", "webm" 등)
            
        Returns:
            배경이 제거된 동영상 바이트 데이터
        """
        # 임시 파일 생성
        with tempfile.NamedTemporaryFile(delete=False, suffix='.mp4') as input_file:
            input_file.write(video_data)
            input_path = input_file.name
        
        with tempfile.NamedTemporaryFile(delete=False, suffix=f'.{output_format}') as output_file:
            output_path = output_file.name
        
        try:
            # 배경 제거 방법에 따라 처리
            if self.method == "rembg" and self.rembg_session:
                self.remove_background_rembg(input_path, output_path)
            elif self.method == "ffmpeg":
                self.remove_background_ffmpeg(input_path, output_path)
            else:
                raise RuntimeError(f"Method {self.method} not available or not initialized")
            
            # 결과 파일 읽기
            with open(output_path, 'rb') as f:
                output_data = f.read()
            
            return output_data
        finally:
            # 임시 파일 정리
            if os.path.exists(input_path):
                os.unlink(input_path)
            if os.path.exists(output_path):
                os.unlink(output_path)
    
    def remove_background_from_url(self, video_url: str, output_format: str = "mp4") -> bytes:
        """
        URL에서 동영상을 다운로드하여 배경 제거
        
        Args:
            video_url: 동영상 URL
            output_format: 출력 형식
            
        Returns:
            배경이 제거된 동영상 바이트 데이터
        """
        import httpx
        
        # 동영상 다운로드
        response = httpx.get(video_url, timeout=300.0)  # 5분 타임아웃
        response.raise_for_status()
        
        # 배경 제거
        return self.remove_background(response.content, output_format)


# 전역 배경 제거 인스턴스 (싱글톤)
_remover_instance: Optional[VideoBackgroundRemover] = None


def get_video_background_remover(method: str = "rembg", model_name: str = "u2net", fps: int = 30) -> VideoBackgroundRemover:
    """
    동영상 배경 제거 인스턴스 가져오기 (싱글톤)
    
    Args:
        method: 배경 제거 방법 ("rembg", "ffmpeg")
        model_name: rembg 모델 이름
        fps: 출력 FPS
        
    Returns:
        VideoBackgroundRemover 인스턴스
    """
    global _remover_instance
    
    if _remover_instance is None or _remover_instance.method != method:
        _remover_instance = VideoBackgroundRemover(method=method, model_name=model_name, fps=fps)
    
    return _remover_instance


def remove_video_background(video_data: bytes, method: str = "rembg", 
                            model_name: str = "u2net", output_format: str = "mp4") -> bytes:
    """
    간편한 동영상 배경 제거 함수
    
    Args:
        video_data: 동영상 바이트 데이터
        method: 배경 제거 방법
        model_name: rembg 모델 이름
        output_format: 출력 형식
        
    Returns:
        배경이 제거된 동영상 바이트 데이터
    """
    remover = get_video_background_remover(method, model_name)
    return remover.remove_background(video_data, output_format)

