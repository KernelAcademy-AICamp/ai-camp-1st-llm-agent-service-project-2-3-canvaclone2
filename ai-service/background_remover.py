"""
이미지 배경 제거 모듈
무료 오픈소스 라이브러리를 사용한 배경 제거 기능

지원 방법:
1. rembg - AI 기반 고품질 배경 제거 (추천)
2. PIL/Pillow - 기본적인 크로마키 제거 (제한적)
3. OpenCV - 색상 기반 배경 제거 (제한적)
"""

import io
import base64
from typing import Optional
from PIL import Image
import logging

logger = logging.getLogger(__name__)

# rembg 사용 가능 여부 확인
try:
    from rembg import remove, new_session
    REMBG_AVAILABLE = True
except ImportError:
    REMBG_AVAILABLE = False
    logger.info("rembg not available. Install with: pip install rembg")


class BackgroundRemover:
    """이미지 배경 제거 클래스"""
    
    def __init__(self, method: str = "rembg", model_name: str = "u2net"):
        """
        Args:
            method: 배경 제거 방법 ("rembg", "pil", "opencv")
            model_name: rembg 모델 이름 ("u2net", "u2net_human_seg", "silueta", "isnet-general-use" 등)
        """
        self.method = method
        self.model_name = model_name
        self.rembg_session = None
        
        if method == "rembg" and REMBG_AVAILABLE:
            self._init_rembg()
    
    def _init_rembg(self):
        """rembg 세션 초기화"""
        try:
            # rembg 세션 생성 (모델 로딩)
            self.rembg_session = new_session(self.model_name)
            logger.info(f"rembg session initialized with model: {self.model_name}")
        except Exception as e:
            logger.warning(f"Failed to initialize rembg: {e}. Falling back to PIL.")
            self.method = "pil"
            self.rembg_session = None
    
    def remove_background_rembg(self, image_bytes: bytes) -> bytes:
        """
        rembg를 사용한 AI 기반 배경 제거 (고품질)
        
        Args:
            image_bytes: 이미지 바이트 데이터
            
        Returns:
            배경이 제거된 이미지 바이트 데이터 (PNG, 투명 배경)
        """
        if not self.rembg_session:
            raise RuntimeError("rembg session not initialized")
        
        # rembg로 배경 제거
        output = remove(image_bytes, session=self.rembg_session)
        return output
    
    def remove_background_pil(self, image: Image.Image) -> Image.Image:
        """
        PIL을 사용한 기본적인 크로마키 배경 제거 (제한적)
        녹색/파란색 배경만 제거 가능
        
        Args:
            image: PIL Image 객체
            
        Returns:
            배경이 제거된 PIL Image (RGBA, 투명 배경)
        """
        # RGBA 모드로 변환
        if image.mode != 'RGBA':
            image = image.convert('RGBA')
        
        # 이미지 데이터 가져오기
        data = image.getdata()
        
        # 새로운 이미지 데이터 생성
        new_data = []
        for item in data:
            # 녹색 크로마키 제거 (RGB 값이 녹색에 가까우면 투명하게)
            # 또는 파란색 크로마키 제거
            r, g, b, a = item
            
            # 녹색 크로마키 감지 (예: RGB(0, 255, 0) 또는 비슷한 값)
            is_green = g > 200 and r < 100 and b < 100
            # 파란색 크로마키 감지
            is_blue = b > 200 and r < 100 and g < 100
            
            if is_green or is_blue:
                # 투명하게 만들기
                new_data.append((r, g, b, 0))
            else:
                new_data.append(item)
        
        # 새로운 이미지 생성
        image.putdata(new_data)
        return image
    
    def remove_background_opencv(self, image: Image.Image) -> Image.Image:
        """
        OpenCV를 사용한 색상 기반 배경 제거 (제한적)
        
        Args:
            image: PIL Image 객체
            
        Returns:
            배경이 제거된 PIL Image (RGBA, 투명 배경)
        """
        try:
            import cv2
            import numpy as np
        except ImportError:
            logger.warning("OpenCV not available. Falling back to PIL.")
            return self.remove_background_pil(image)
        
        # PIL Image를 numpy 배열로 변환
        img_array = np.array(image)
        
        # RGB를 BGR로 변환 (OpenCV는 BGR 사용)
        if len(img_array.shape) == 3 and img_array.shape[2] == 3:
            img_bgr = cv2.cvtColor(img_array, cv2.COLOR_RGB2BGR)
        else:
            img_bgr = img_array
        
        # HSV 색 공간으로 변환
        hsv = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2HSV)
        
        # 녹색 배경 제거 (크로마키)
        # HSV 범위 조정 필요
        lower_green = np.array([40, 50, 50])
        upper_green = np.array([80, 255, 255])
        mask = cv2.inRange(hsv, lower_green, upper_green)
        
        # 마스크 반전 (배경이 아닌 부분)
        mask_inv = cv2.bitwise_not(mask)
        
        # RGBA 이미지 생성
        result = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2BGRA)
        result[:, :, 3] = mask_inv  # 알파 채널 설정
        
        # BGR을 RGB로 변환
        result_rgb = cv2.cvtColor(result, cv2.COLOR_BGRA2RGBA)
        
        # numpy 배열을 PIL Image로 변환
        return Image.fromarray(result_rgb)
    
    def remove_background(self, image_data: bytes) -> bytes:
        """
        이미지 배경 제거 메인 함수
        
        Args:
            image_data: 이미지 바이트 데이터
            
        Returns:
            배경이 제거된 이미지 바이트 데이터 (PNG, 투명 배경)
        """
        # 바이트 데이터를 PIL Image로 변환
        image = Image.open(io.BytesIO(image_data))
        
        # 배경 제거 방법에 따라 처리
        if self.method == "rembg" and self.rembg_session:
            # rembg 사용 (바이트 데이터 직접 전달)
            output_bytes = self.remove_background_rembg(image_data)
        elif self.method == "opencv":
            # OpenCV 사용
            result_image = self.remove_background_opencv(image)
            output = io.BytesIO()
            result_image.save(output, format='PNG')
            output_bytes = output.getvalue()
        else:
            # 기본: PIL 사용
            result_image = self.remove_background_pil(image)
            output = io.BytesIO()
            result_image.save(output, format='PNG')
            output_bytes = output.getvalue()
        
        return output_bytes
    
    def remove_background_from_url(self, image_url: str) -> bytes:
        """
        URL에서 이미지를 다운로드하여 배경 제거
        
        Args:
            image_url: 이미지 URL
            
        Returns:
            배경이 제거된 이미지 바이트 데이터 (PNG, 투명 배경)
        """
        import httpx
        
        # 이미지 다운로드
        response = httpx.get(image_url, timeout=30.0)
        response.raise_for_status()
        
        # 배경 제거
        return self.remove_background(response.content)
    
    def remove_background_from_base64(self, base64_data: str) -> str:
        """
        Base64 인코딩된 이미지를 배경 제거하여 Base64로 반환
        
        Args:
            base64_data: Base64 인코딩된 이미지 문자열
            
        Returns:
            배경이 제거된 이미지의 Base64 문자열 (PNG, 투명 배경)
        """
        # Base64 디코딩
        if base64_data.startswith('data:image'):
            # data URL 형식인 경우
            header, encoded = base64_data.split(',', 1)
            image_bytes = base64.b64decode(encoded)
        else:
            image_bytes = base64.b64decode(base64_data)
        
        # 배경 제거
        output_bytes = self.remove_background(image_bytes)
        
        # Base64 인코딩
        output_base64 = base64.b64encode(output_bytes).decode('utf-8')
        
        # data URL 형식으로 반환
        return f"data:image/png;base64,{output_base64}"


# 전역 배경 제거 인스턴스 (싱글톤 패턴)
_remover_instance: Optional[BackgroundRemover] = None


def get_background_remover(method: str = "rembg", model_name: str = "u2net") -> BackgroundRemover:
    """
    배경 제거 인스턴스 가져오기 (싱글톤)
    
    Args:
        method: 배경 제거 방법 ("rembg", "pil", "opencv")
        model_name: rembg 모델 이름
        
    Returns:
        BackgroundRemover 인스턴스
    """
    global _remover_instance
    
    if _remover_instance is None or _remover_instance.method != method:
        _remover_instance = BackgroundRemover(method=method, model_name=model_name)
    
    return _remover_instance


def remove_background(image_data: bytes, method: str = "rembg", model_name: str = "u2net") -> bytes:
    """
    간편한 배경 제거 함수
    
    Args:
        image_data: 이미지 바이트 데이터
        method: 배경 제거 방법
        model_name: rembg 모델 이름
        
    Returns:
        배경이 제거된 이미지 바이트 데이터 (PNG, 투명 배경)
    """
    remover = get_background_remover(method, model_name)
    return remover.remove_background(image_data)

