# AI 서비스 데이터 모델 정의
# docs/ARCHITECTURE.md의 데이터 흐름에서 Kafka 메시지 구조 정의
# Pydantic을 사용하여 요청/응답 데이터의 유효성 검증 및 타입 안전성 보장

from pydantic import BaseModel
from typing import Optional, Dict, Any

class AIGenerationRequest(BaseModel):
    """
    AI 생성 요청 데이터 모델

    docs/ARCHITECTURE.md의 데이터 흐름에서 Kafka ai-generation-requests 토픽으로
    전송되는 메시지 구조를 정의

    Attributes:
        requestId: 요청 고유 식별자 (UUID 형식)
        userId: 요청한 사용자 ID
        mode: 생성 모드 ("image" 또는 "video")
        prompt: AI 모델에 전달할 생성 프롬프트
        model: 사용할 AI 모델 이름 (예: "flux", "sora")
        aspectRatio: 이미지 생성 시 가로세로 비율 (예: "16:9", "1:1")
        timestamp: 요청 생성 시각 (밀리초 단위 Unix 타임스탬프)
    """
    requestId: str
    userId: str
    mode: str  # "image" 또는 "video"
    prompt: str
    model: str
    aspectRatio: Optional[str] = None  # 선택적 필드
    quality: Optional[str] = None  # Hailuo 모델 옵션: 퀄리티
    resolution: Optional[str] = None  # Hailuo 모델 옵션: 해상도
    duration: Optional[int] = None  # Hailuo 모델 옵션: 영상 길이 (초)
    timestamp: Optional[int] = None  # 선택적 필드

class AIGenerationResponse(BaseModel):
    """
    AI 생성 응답 데이터 모델

    docs/ARCHITECTURE.md의 데이터 흐름에서 Kafka ai-generation-results 토픽으로
    전송되는 메시지 구조를 정의

    Attributes:
        requestId: 원본 요청의 고유 식별자
        userId: 요청한 사용자 ID
        status: 처리 상태 ("processing", "completed", "failed")
        mode: 생성 모드 ("image" 또는 "video")
        result: 성공 시 AI 생성 결과 데이터 (Replicate API 응답)
        errorMessage: 실패 시 에러 메시지
        timestamp: 응답 생성 시각 (밀리초 단위 Unix 타임스탬프)
    """
    requestId: str
    userId: str
    status: str  # "processing", "completed", "failed"
    mode: str
    result: Optional[Dict[str, Any]] = None  # 성공 시 결과 데이터
    errorMessage: Optional[str] = None  # 실패 시 에러 메시지
    timestamp: Optional[int] = None  # 응답 타임스탬프

class TranslateRequest(BaseModel):
    """
    번역 요청 데이터 모델
    
    프론트엔드에서 한글 프롬프트를 영어로 번역하기 위한 요청 모델
    
    Attributes:
        text: 번역할 텍스트
    """
    text: str

class TranslateResponse(BaseModel):
    """
    번역 응답 데이터 모델
    
    번역 API의 응답 구조
    
    Attributes:
        translated: 번역된 텍스트
        original: 원본 텍스트
    """
    translated: str
    original: str

