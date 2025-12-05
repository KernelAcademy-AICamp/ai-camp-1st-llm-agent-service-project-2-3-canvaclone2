"""
이미지 업스케일 모듈
무료 오픈소스 라이브러리를 사용한 이미지 업스케일 기능

지원 방법:
1. PIL/Pillow - 기본 업스케일 (빠르지만 품질 낮음)
2. Real-ESRGAN - 고품질 AI 업스케일 (설치 필요, GPU/CPU 지원)
3. OpenCV - 기본 업스케일 (중간 품질)
"""

import io
import base64
from typing import Optional, Tuple
from PIL import Image
import logging
import httpx

logger = logging.getLogger(__name__)

# Real-ESRGAN 사용 가능 여부 확인
try:
    from realesrgan import RealESRGANer
    from basicsr.archs.rrdbnet_arch import RRDBNet
    REALESRGAN_AVAILABLE = True
except ImportError:
    REALESRGAN_AVAILABLE = False
    logger.info("Real-ESRGAN not available. Using PIL for upscaling.")


class ImageUpscaler:
    """이미지 업스케일러 클래스"""
    
    def __init__(self, method: str = "pil"):
        """
        Args:
            method: 업스케일 방법 ("pil", "realesrgan", "opencv")
        """
        self.method = method
        self.realesrgan_model = None
        
        if method == "realesrgan" and REALESRGAN_AVAILABLE:
            self._init_realesrgan()
    
    def _init_realesrgan(self):
        """Real-ESRGAN 모델 초기화"""
        try:
            # Real-ESRGAN x4 모델 (가장 일반적)
            model = RRDBNet(num_in_ch=3, num_out_ch=3, num_feat=64, 
                          num_block=23, num_grow_ch=32, scale=4)
            self.realesrgan_model = RealESRGANer(
                scale=4,
                model_path='https://github.com/xinntao/Real-ESRGAN/releases/download/v0.1.0/RealESRGAN_x4plus.pth',
                model=model,
                tile=0,  # 타일 크기 (0 = 전체 이미지)
                tile_pad=10,
                pre_pad=0,
                half=False  # CPU 사용 시 False
            )
            logger.info("Real-ESRGAN model initialized successfully")
        except Exception as e:
            logger.warning(f"Failed to initialize Real-ESRGAN: {e}. Falling back to PIL.")
            self.method = "pil"
            self.realesrgan_model = None
    
    def upscale_pil(self, image: Image.Image, scale: int = 2) -> Image.Image:
        """
        PIL을 사용한 기본 업스케일 (빠르지만 품질 낮음)
        
        Args:
            image: PIL Image 객체
            scale: 업스케일 배율 (2, 4 등)
            
        Returns:
            업스케일된 PIL Image
        """
        width, height = image.size
        new_width = width * scale
        new_height = height * scale
        
        # LANCZOS 리샘플링 (고품질)
        upscaled = image.resize((new_width, new_height), Image.Resampling.LANCZOS)
        return upscaled
    
    def upscale_realesrgan(self, image: Image.Image) -> Image.Image:
        """
        Real-ESRGAN을 사용한 AI 업스케일 (고품질)
        
        Args:
            image: PIL Image 객체
            
        Returns:
            업스케일된 PIL Image (4배)
        """
        if not self.realesrgan_model:
            raise RuntimeError("Real-ESRGAN model not initialized")
        
        import numpy as np
        
        # PIL Image를 numpy 배열로 변환
        img_array = np.array(image)
        
        # RGB로 변환 (RGBA인 경우)
        if img_array.shape[2] == 4:
            # 알파 채널 제거
            img_array = img_array[:, :, :3]
        
        # Real-ESRGAN 업스케일 (4배)
        output, _ = self.realesrgan_model.enhance(img_array, outscale=4)
        
        # numpy 배열을 PIL Image로 변환
        upscaled = Image.fromarray(output)
        return upscaled
    
    def upscale_opencv(self, image: Image.Image, scale: int = 2) -> Image.Image:
        """
        OpenCV를 사용한 업스케일 (중간 품질)
        
        Args:
            image: PIL Image 객체
            scale: 업스케일 배율
            
        Returns:
            업스케일된 PIL Image
        """
        try:
            import cv2
            import numpy as np
        except ImportError:
            logger.warning("OpenCV not available. Falling back to PIL.")
            return self.upscale_pil(image, scale)
        
        # PIL Image를 numpy 배열로 변환
        img_array = np.array(image)
        
        # RGB를 BGR로 변환 (OpenCV는 BGR 사용)
        if len(img_array.shape) == 3 and img_array.shape[2] == 3:
            img_array = cv2.cvtColor(img_array, cv2.COLOR_RGB2BGR)
        
        height, width = img_array.shape[:2]
        new_width = width * scale
        new_height = height * scale
        
        # INTER_CUBIC 보간법 (고품질)
        upscaled_array = cv2.resize(img_array, (new_width, new_height), 
                                    interpolation=cv2.INTER_CUBIC)
        
        # BGR를 RGB로 변환
        if len(upscaled_array.shape) == 3 and upscaled_array.shape[2] == 3:
            upscaled_array = cv2.cvtColor(upscaled_array, cv2.COLOR_BGR2RGB)
        
        # numpy 배열을 PIL Image로 변환
        upscaled = Image.fromarray(upscaled_array)
        return upscaled
    
    def upscale(self, image_data: bytes, scale: int = 2) -> bytes:
        """
        이미지 업스케일 메인 함수
        
        Args:
            image_data: 이미지 바이트 데이터
            scale: 업스케일 배율 (realesrgan은 항상 4배)
            
        Returns:
            업스케일된 이미지 바이트 데이터
        """
        # 바이트 데이터를 PIL Image로 변환
        image = Image.open(io.BytesIO(image_data))
        
        # 업스케일 방법에 따라 처리
        if self.method == "realesrgan" and self.realesrgan_model:
            upscaled = self.upscale_realesrgan(image)
        elif self.method == "opencv":
            upscaled = self.upscale_opencv(image, scale)
        else:
            # 기본: PIL 사용
            upscaled = self.upscale_pil(image, scale)
        
        # PIL Image를 바이트 데이터로 변환
        output = io.BytesIO()
        # 원본 포맷 유지 (JPEG 또는 PNG)
        format = image.format or 'JPEG'
        if format == 'PNG' or image.mode in ('RGBA', 'LA', 'P'):
            upscaled.save(output, format='PNG')
        else:
            upscaled.save(output, format='JPEG', quality=95)
        
        return output.getvalue()
    
    def upscale_from_url(self, image_url: str, scale: int = 2) -> bytes:
        """
        URL에서 이미지를 다운로드하여 업스케일
        
        Args:
            image_url: 이미지 URL
            scale: 업스케일 배율
            
        Returns:
            업스케일된 이미지 바이트 데이터
        """
        # 이미지 다운로드
        response = httpx.get(image_url, timeout=30.0)
        response.raise_for_status()
        
        # 업스케일
        return self.upscale(response.content, scale)
    
    def upscale_from_base64(self, base64_data: str, scale: int = 2) -> str:
        """
        Base64 인코딩된 이미지를 업스케일하여 Base64로 반환
        
        Args:
            base64_data: Base64 인코딩된 이미지 문자열
            scale: 업스케일 배율
            
        Returns:
            업스케일된 이미지의 Base64 문자열
        """
        # Base64 디코딩
        if base64_data.startswith('data:image'):
            # data URL 형식인 경우
            header, encoded = base64_data.split(',', 1)
            image_bytes = base64.b64decode(encoded)
        else:
            image_bytes = base64.b64decode(base64_data)
        
        # 업스케일
        upscaled_bytes = self.upscale(image_bytes, scale)
        
        # Base64 인코딩
        upscaled_base64 = base64.b64encode(upscaled_bytes).decode('utf-8')
        
        # data URL 형식으로 반환
        return f"data:image/jpeg;base64,{upscaled_base64}"


# 전역 업스케일러 인스턴스 (싱글톤 패턴)
_upscaler_instance: Optional[ImageUpscaler] = None


def get_upscaler(method: str = "pil") -> ImageUpscaler:
    """
    업스케일러 인스턴스 가져오기 (싱글톤)
    
    Args:
        method: 업스케일 방법 ("pil", "realesrgan", "opencv")
        
    Returns:
        ImageUpscaler 인스턴스
    """
    global _upscaler_instance
    
    if _upscaler_instance is None or _upscaler_instance.method != method:
        _upscaler_instance = ImageUpscaler(method=method)
    
    return _upscaler_instance


def upscale_image(image_data: bytes, scale: int = 2, method: str = "pil") -> bytes:
    """
    간편한 업스케일 함수
    
    Args:
        image_data: 이미지 바이트 데이터
        scale: 업스케일 배율
        method: 업스케일 방법
        
    Returns:
        업스케일된 이미지 바이트 데이터
    """
    upscaler = get_upscaler(method)
    return upscaler.upscale(image_data, scale)

