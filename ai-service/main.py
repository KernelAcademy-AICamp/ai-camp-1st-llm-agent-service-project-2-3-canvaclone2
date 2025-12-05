# AI 서비스 메인 모듈 - FastAPI 기반 AI 생성 전용 서비스
# docs/ARCHITECTURE.md의 "FastAPI AI Service" 섹션 구현
# - 포트: 8001
# - 역할: AI 생성 전용 서비스
# - 주요 기능:
#   - Kafka Consumer로 요청 수신 (ai-generation-requests 토픽)
#   - Replicate API 호출
#   - Kafka Producer로 결과 발행 (ai-generation-results 토픽)

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
import uvicorn
import os
from dotenv import load_dotenv
from kafka import KafkaConsumer, KafkaProducer
import json
import asyncio
import httpx
from typing import Dict, Any, Union, List, Optional
import logging
import time
import re

from database import get_db, init_db
from models import AIGenerationRequest, AIGenerationResponse, TranslateRequest, TranslateResponse
from deep_translator import GoogleTranslator
from image_upscaler import get_upscaler, upscale_image
from background_remover import get_background_remover, remove_background
from video_background_remover import get_video_background_remover, remove_video_background
import base64
from PIL import Image

# 환경 변수 로드 (.env 파일에서 설정값 읽기)
load_dotenv()

# 로깅 설정 - 서비스 상태 및 오류 추적을 위한 로그 기록
# Windows에서 이모지 출력을 위한 UTF-8 인코딩 설정
import sys
import io

# Windows에서 stdout/stderr 인코딩을 UTF-8로 설정
if sys.platform == "win32":
    # 콘솔 출력 인코딩을 UTF-8로 변경
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    if hasattr(sys.stderr, 'reconfigure'):
        sys.stderr.reconfigure(encoding='utf-8', errors='replace')

logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s - %(name)s - %(levelname)s - %(message)s',
    handlers=[
        logging.StreamHandler(sys.stdout)  # UTF-8 인코딩된 stdout 사용
    ]
)
logger = logging.getLogger(__name__)

# FastAPI 애플리케이션 초기화
# docs/ARCHITECTURE.md의 전체 아키텍처에서 FastAPI AI Service 컴포넌트
app = FastAPI(title="BBANANA AI Service", version="1.0.0")

# CORS (Cross-Origin Resource Sharing) 설정
# 브라우저 보안 정책을 우회하여 다른 도메인(Frontend)에서 API 호출 허용
# 개발 환경에서 모든 도메인 허용 (*), 프로덕션에서는 특정 도메인만 허용 권장
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # 모든 도메인 허용 (개발용)
    allow_credentials=True,  # 쿠키/인증 정보 포함 허용
    allow_methods=["*"],  # 모든 HTTP 메소드 허용
    allow_headers=["*"],  # 모든 헤더 허용
)

# Kafka 메시지 큐 설정
# docs/ARCHITECTURE.md의 "Kafka" 섹션 구현
# - 토픽: ai-generation-requests (요청), ai-generation-results (결과)
# - 역할: 비동기 메시지 큐, 서비스 간 통신
KAFKA_BOOTSTRAP_SERVERS = os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9094")
REQUEST_TOPIC = os.getenv("KAFKA_TOPIC_REQUESTS", "ai-generation-requests")  # AI 생성 요청 수신
RESULT_TOPIC = os.getenv("KAFKA_TOPIC_RESULTS", "ai-generation-results")  # AI 생성 결과 발행

# Replicate API 설정 (외부 AI 모델 제공 서비스)
# docs/ARCHITECTURE.md의 데이터 흐름에서 "FastAPI ↔ Replicate API" 통신 구현
REPLICATE_API_URL = "https://api.replicate.com/v1"
REPLICATE_IMAGE_API_KEY = os.getenv("REPLICATE_IMAGE_API_KEY", "")  # 이미지 생성용 API 키
REPLICATE_VIDEO_API_KEY = os.getenv("REPLICATE_VIDEO_API_KEY", "")  # 비디오 생성용 API 키

# Papago API 설정 (네이버 번역 API - 한국어 번역에 최적화, 무료 티어 제공)
# https://developers.naver.com/apps/#/register 에서 Client ID와 Secret 발급
PAPAGO_CLIENT_ID = os.getenv("PAPAGO_CLIENT_ID", "")
PAPAGO_CLIENT_SECRET = os.getenv("PAPAGO_CLIENT_SECRET", "")
PAPAGO_API_URL = "https://openapi.naver.com/v1/papago/n2mt"

# 전역 Kafka Producer/Consumer 변수
# startup 이벤트에서 초기화, shutdown 이벤트에서 정리
producer = None  # Kafka 메시지 발행자
consumer = None  # Kafka 메시지 소비자

# 서비스 시작 이벤트 핸들러
# docs/ARCHITECTURE.md의 "실행 순서"에서 "FastAPI AI 서비스 시작" 단계 구현
@app.on_event("startup")
async def startup_event():
    global producer, consumer
    logger.info("Starting AI Service...")

    # 데이터베이스 초기화 (결과 저장용)
    init_db()

    # Kafka Producer 초기화 - AI 생성 결과를 발행하기 위해 사용
    try:
        producer = KafkaProducer(
            bootstrap_servers=KAFKA_BOOTSTRAP_SERVERS,
            value_serializer=lambda v: json.dumps(v).encode('utf-8'),  # JSON 직렬화
            key_serializer=lambda k: k.encode('utf-8') if k else None  # 키 직렬화
        )

        # Kafka Consumer 초기화 - AI 생성 요청을 수신하기 위해 사용
        # docs/ARCHITECTURE.md의 데이터 흐름 "3. FastAPI 처리" 단계 구현
        # Kafka 연결 실패해도 서비스 시작은 되도록 예외 처리 강화
        try:
            consumer = KafkaConsumer(
                REQUEST_TOPIC,  # ai-generation-requests 토픽 구독
                bootstrap_servers=KAFKA_BOOTSTRAP_SERVERS,
                value_deserializer=lambda m: json.loads(m.decode('utf-8')),  # JSON 역직렬화
                group_id='ai-service-group',  # 컨슈머 그룹 (로드 밸런싱용)
                auto_offset_reset='earliest',  # 처음부터 메시지 읽기
                enable_auto_commit=True,  # 자동 오프셋 커밋
                session_timeout_ms=6000,   # 세션 타임아웃 (6초)
                request_timeout_ms=30000   # 요청 타임아웃 (30초, session_timeout_ms보다 커야함)
            )

            # 백그라운드에서 메시지 처리 시작 (비동기 실행)
            # docs/ARCHITECTURE.md의 "비동기 처리" 구현
            loop = asyncio.get_event_loop()
            loop.run_in_executor(None, consume_messages_sync)
            logger.info("Kafka consumer started successfully")
        except Exception as e:
            logger.warning(f"Kafka Consumer initialization failed: {e}. Consumer features will be disabled.")
            consumer = None
    except Exception as e:
        logger.warning(f"Kafka initialization failed: {e}. Service will continue without Kafka.")
        logger.warning("Kafka features will be disabled. Make sure Kafka is running for full functionality.")

# 서비스 종료 이벤트 핸들러 - 리소스 정리
@app.on_event("shutdown")
async def shutdown_event():
    global producer, consumer
    logger.info("Shutting down AI Service...")
    # Kafka 연결 정리
    if producer:
        try:
            producer.close()
        except:
            pass
    if consumer:
        try:
            consumer.close()
        except:
            pass

# Kafka 메시지 소비 및 처리 함수 (동기)
# docs/ARCHITECTURE.md의 "Kafka Consumer로 요청 수신" 구현
def consume_messages_sync():
    """
    Kafka에서 AI 생성 요청 메시지를 소비하고 처리하는 메인 함수

    docs/ARCHITECTURE.md의 데이터 흐름 "3. FastAPI 처리" 구현:
    - ai-generation-requests 토픽에서 요청 수신
    - Replicate API 호출
    - ai-generation-results 토픽으로 결과 발행
    """
    global consumer, producer

    if not consumer or not producer:
        logger.warning("Kafka consumer or producer not initialized. Skipping message consumption.")
        return

    logger.info(f"Starting to consume messages from topic: {REQUEST_TOPIC}")

    try:
        # 무한 루프에서 Kafka 메시지 수신 및 처리
        for message in consumer:
            try:
                request_data = message.value  # 메시지 데이터 추출
                requestId = request_data.get('requestId')
                logger.info(f"Received AI generation request: {requestId}")

                # AI 생성 작업 처리 (동기적으로 실행하되 내부적으로 async 함수 호출)
                # 새로운 이벤트 루프 생성 (스레드 안전성 보장)
                loop = asyncio.new_event_loop()
                asyncio.set_event_loop(loop)
                try:
                    response = loop.run_until_complete(process_generation_request(request_data))
                finally:
                    loop.close()

                # 처리 결과를 Kafka 결과 토픽에 발행
                # docs/ARCHITECTURE.md의 데이터 흐름 "4. FastAPI 처리"의 결과 발행 부분
                try:
                    logger.info(f"Kafka Producer 전송 시도 - Topic: {RESULT_TOPIC}, RequestId: {requestId}")
                    future = producer.send(
                        RESULT_TOPIC,  # ai-generation-results 토픽
                        key=requestId,  # 메시지 키 (파티셔닝용)
                        value=response.dict()  # 응답 데이터를 딕셔너리로 변환
                    )
                    # 전송 결과 확인 (타임아웃 10초)
                    record_metadata = future.get(timeout=10)
                    logger.info(f"Kafka Producer 전송 성공 - Topic: {record_metadata.topic}, Partition: {record_metadata.partition}, Offset: {record_metadata.offset}")
                    producer.flush()  # 즉시 전송 보장
                    logger.info(f"AI generation result sent. RequestId: {requestId}, Status: {response.status}")
                except Exception as kafka_error:
                    logger.error(f"Kafka Producer 전송 실패 - RequestId: {requestId}, Error: {kafka_error}", exc_info=True)
                    # Kafka 전송 실패해도 로그는 남김
                    logger.warning(f"AI generation completed but Kafka send failed. RequestId: {requestId}, Status: {response.status}")

            except Exception as e:
                logger.error(f"Error processing message: {e}", exc_info=True)
                # 에러 발생 시에도 결과 토픽에 실패 응답 발행
                requestId = request_data.get('requestId', 'unknown') if 'request_data' in locals() else 'unknown'
                error_response = AIGenerationResponse(
                    requestId=requestId,
                    userId=request_data.get('userId', '') if 'request_data' in locals() else '',
                    status='failed',
                    mode=request_data.get('mode', '') if 'request_data' in locals() else '',
                    result=None,
                    errorMessage=str(e),
                    timestamp=int(time.time() * 1000)
                )
                try:
                    producer.send(
                        RESULT_TOPIC,
                        key=requestId,
                        value=error_response.dict()
                    )
                    producer.flush()
                except:
                    logger.error("Failed to send error response to Kafka")
    except Exception as e:
        logger.error(f"Kafka consumer error: {e}", exc_info=True)

async def process_generation_request(request_data: Dict[str, Any]) -> AIGenerationResponse:
    """
    Kafka로부터 수신한 AI 생성 요청을 처리하는 핵심 함수

    docs/ARCHITECTURE.md의 데이터 흐름 "3. FastAPI 처리" 구현:
    - Kafka Consumer로 요청 수신
    - Replicate API 호출
    - Kafka Producer로 결과 발행

    Args:
        request_data: Kafka 메시지로부터 추출된 요청 데이터 딕셔너리
            - requestId: 요청 고유 ID
            - userId: 사용자 ID
            - mode: 생성 모드 ('image' 또는 'video')
            - prompt: AI 생성 프롬프트
            - model: 사용할 AI 모델
            - aspectRatio: 이미지 생성 시 가로세로 비율

    Returns:
        AIGenerationResponse: 처리 결과를 담은 응답 객체
    """
    request_id = request_data.get('requestId')
    user_id = request_data.get('userId')
    mode = request_data.get('mode')  # 'image' 또는 'video'
    prompt = request_data.get('prompt')
    model = request_data.get('model')
    aspect_ratio = request_data.get('aspectRatio', '16:9')  # 기본값 16:9
    image = request_data.get('image')  # base64 encoded image 또는 비디오 URL (sora-2의 경우 MP4도 가능)
    reference_image = request_data.get('referenceImage')  # base64 encoded reference image
    end_image = request_data.get('endImage')  # base64 encoded 끝 이미지 (비디오 생성용)
    
    # Hailuo 모델 옵션
    quality = request_data.get('quality')
    resolution = request_data.get('resolution')
    duration = request_data.get('duration')
    
    # Kafka에서 수신한 원본 요청 데이터 로그 출력
    logger.info(f"Received request - RequestId: {request_id}, UserId: {user_id}, Mode: {mode}, Model: {model}, Prompt: '{prompt}'")
    if image:
        if image.startswith('http') or image.startswith('data:video'):
            logger.info(f"Video/Image input provided: {image[:100]}... (URL or data URL)")
        else:
            logger.info(f"Image provided for style consistency: {len(image)} characters (base64)")
    if reference_image:
        if isinstance(reference_image, list):
            logger.info(f"Reference image provided for consistency: 배열 ({len(reference_image)}개 이미지)")
        else:
            logger.info(f"Reference image provided for consistency: {len(reference_image)} characters (base64)")
    if end_image:
        logger.info(f"End image provided for video generation: {len(end_image)} characters (base64)")

    try:
        # 모드에 따라 적절한 Replicate API 호출
        # docs/ARCHITECTURE.md의 "FastAPI ↔ Replicate" 통신 구현
        if mode == 'image':
            result = await generate_image(prompt, model, aspect_ratio, image, reference_image)
        elif mode == 'video':
            # 비디오 모드: 사용자가 선택한 aspectRatio를 우선 사용 (시작 이미지의 비율 무시)
            # aspectRatio가 없으면 기본값 16:9 사용
            video_aspect_ratio = aspect_ratio if aspect_ratio else '16:9'
            logger.info(f"비디오 생성에 사용할 aspectRatio: {video_aspect_ratio} (시작 이미지 비율 무시)")
            result = await generate_video(prompt, model, video_aspect_ratio, image, reference_image, end_image, quality, resolution, duration)
        else:
            raise ValueError(f"Unsupported mode: {mode}")

        # 성공 응답 생성 및 반환
        return AIGenerationResponse(
            requestId=request_id,
            userId=user_id,
            status='completed',  # 성공 상태
            mode=mode,
            result=result,  # Replicate API 응답 데이터
            errorMessage=None,  # 에러 없음
            timestamp=int(time.time() * 1000)  # 타임스탬프 (밀리초)
        )

    except Exception as e:
        # AI 생성 실패 시 오류 로깅 및 실패 응답 반환
        logger.error(f"AI generation failed. RequestId: {request_id}, Error: {e}", exc_info=True)
        return AIGenerationResponse(
            requestId=request_id,
            userId=user_id,
            status='failed',  # 실패 상태
            mode=mode,
            result=None,  # 결과 없음
            errorMessage=str(e),  # 에러 메시지
            timestamp=int(time.time() * 1000)  # 타임스탬프
        )

def is_korean_text(text: str) -> bool:
    """
    텍스트에 한글이 포함되어 있는지 확인
    
    Args:
        text: 확인할 텍스트
        
    Returns:
        bool: 한글이 포함되어 있으면 True
    """
    korean_pattern = re.compile(r'[가-힣]')
    return bool(korean_pattern.search(text))

async def translate_korean_to_english_papago(text: str) -> str:
    """
    Papago API를 사용하여 한글 텍스트를 영어로 번역 (공식 API, 안정적)
    
    Args:
        text: 번역할 한글 텍스트
        
    Returns:
        str: 번역된 영어 텍스트
        
    Raises:
        Exception: 번역 실패 시
    """
    if not PAPAGO_CLIENT_ID or not PAPAGO_CLIENT_SECRET:
        raise Exception("Papago API credentials not configured. Please set PAPAGO_CLIENT_ID and PAPAGO_CLIENT_SECRET in .env file")
    
    try:
        logger.info(f"Papago API 번역 시도: '{text}'")
        async with httpx.AsyncClient(timeout=10.0) as client:
            response = await client.post(
                PAPAGO_API_URL,
                headers={
                    "X-Naver-Client-Id": PAPAGO_CLIENT_ID,
                    "X-Naver-Client-Secret": PAPAGO_CLIENT_SECRET,
                    "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8"
                },
                data={
                    "source": "ko",
                    "target": "en",
                    "text": text
                }
            )
            response.raise_for_status()
            result = response.json()
            
            if "message" in result and "result" in result["message"]:
                translated = result["message"]["result"]["translatedText"]
                logger.info(f"Papago 번역 성공: '{text}' -> '{translated}'")
                return translated
            else:
                raise Exception(f"Unexpected response format: {result}")
    except httpx.HTTPError as e:
        error_msg = f"Papago API HTTP error: {str(e)}"
        logger.error(error_msg, exc_info=True)
        raise Exception(error_msg)
    except Exception as e:
        error_msg = f"Papago translation failed: {str(e)}"
        logger.error(error_msg, exc_info=True)
        raise Exception(error_msg)

def translate_korean_to_english(text: str) -> str:
    """
    한글 텍스트를 영어로 번역 (Papago 우선, 실패 시 Google Translator 폴백)
    
    Args:
        text: 번역할 한글 텍스트
        
    Returns:
        str: 번역된 영어 텍스트 (번역 실패 시 예외 발생)
    """
    # Papago API가 설정되어 있으면 사용 (공식 API, 안정적)
    if PAPAGO_CLIENT_ID and PAPAGO_CLIENT_SECRET:
        try:
            # 동기 함수에서 비동기 함수 호출
            loop = asyncio.get_event_loop()
            if loop.is_running():
                # 이미 실행 중인 이벤트 루프가 있으면 새 스레드에서 실행
                import concurrent.futures
                with concurrent.futures.ThreadPoolExecutor() as executor:
                    future = executor.submit(asyncio.run, translate_korean_to_english_papago(text))
                    return future.result()
            else:
                return loop.run_until_complete(translate_korean_to_english_papago(text))
        except Exception as e:
            logger.warning(f"Papago translation failed, falling back to Google Translator: {e}")
            # Papago 실패 시 Google Translator로 폴백
    
    # Google Translator 폴백 (deep-translator)
    try:
        logger.info(f"Google Translator 번역 시도: '{text}'")
        translator = GoogleTranslator(source='ko', target='en')
        translated = translator.translate(text)
        logger.info(f"Google Translator 번역 성공: '{text}' -> '{translated}'")
        if not translated or translated.strip() == "":
            raise ValueError("Translation returned empty string")
        return translated
    except Exception as e:
        error_msg = f"Translation failed: {str(e)}"
        logger.error(f"Translation error: {error_msg}", exc_info=True)
        raise Exception(error_msg)

async def generate_image(prompt: str, model: str, aspect_ratio: str, image: Optional[str] = None, reference_image: Optional[Union[str, List[str]]] = None) -> Dict[str, Any]:
    """
    Replicate API를 사용하여 AI 이미지 생성

    docs/ARCHITECTURE.md의 "FastAPI ↔ Replicate API" HTTP 통신 구현
    다양한 AI 이미지 모델 (Flux, Stable Diffusion 등)을 지원

    Args:
        prompt: 이미지 생성을 위한 텍스트 프롬프트
        model: 사용할 AI 모델 이름 (예: "flux", "stable-diffusion", "google-imagen-3")
        aspect_ratio: 이미지 가로세로 비율 (예: "16:9", "1:1")
        image: base64 인코딩된 이미지 (스타일 일관성 유지용, 선택사항)
        reference_image: base64 인코딩된 참조 이미지 (일관성 유지용, 선택사항)

    Returns:
        dict: Replicate API의 최종 prediction 결과 (완료된 이미지 URL 포함)

    Raises:
        ValueError: API 키가 설정되지 않은 경우
        httpx.HTTPError: API 호출 실패 시
    """
    api_key = REPLICATE_IMAGE_API_KEY
    if not api_key:
        raise ValueError("Replicate Image API key is not configured")

    # 모델 이름을 Replicate 버전 ID로 변환
    model_version = get_model_version(model, "image")
    
    # 프롬프트 길이 제한 (Replicate API는 일반적으로 5000자까지 지원, 하지만 모델별로 다를 수 있음)
    MAX_PROMPT_LENGTH = 5000  # 비디오 생성과 동일하게 5000자로 설정
    original_prompt_length = len(prompt)
    if original_prompt_length > MAX_PROMPT_LENGTH:
        logger.warning(f"프롬프트가 매우 깁니다 ({original_prompt_length}자). {MAX_PROMPT_LENGTH}자로 자릅니다.")
        prompt = prompt[:MAX_PROMPT_LENGTH]
        logger.info(f"자른 프롬프트: {prompt[:100]}...")
    else:
        logger.info(f"프롬프트 길이: {original_prompt_length}자 (제한: {MAX_PROMPT_LENGTH}자)")
    
    # 프롬프트 전달 확인을 위한 로그 출력
    # (프론트엔드에서 이미 번역된 프롬프트를 받으므로 여기서는 번역하지 않음)
    logger.info(f"{'='*80}")
    logger.info(f"이미지 생성 요청")
    logger.info(f"{'='*80}")
    logger.info(f"프롬프트: {prompt[:200]}..." if len(prompt) > 200 else f"프롬프트: {prompt}")
    logger.info(f"모델: {model} -> {model_version}")
    logger.info(f"비율: {aspect_ratio}")
    logger.info(f"{'='*80}")

    # Replicate API 입력 데이터 구성
    input_data = {
        "prompt": prompt,
        "aspect_ratio": aspect_ratio
    }

    # 이미지 입력 추가 (일관성 유지용)
    # 나노바나나(google/nano-banana)는 image_input 배열을 지원 (최대 14개 이미지)
    # 다른 모델들은 reference_image 또는 image 파라미터를 사용
    image_inputs = []
    
    logger.info(f"이미지 입력 처리 시작 - image: {'있음' if image else '없음'}, reference_image 타입: {type(reference_image).__name__}")
    
    # reference_image가 배열인지 확인 (Nano-Banana 모델용)
    reference_images_list = []
    if reference_image:
        if isinstance(reference_image, list):
            # 배열인 경우 (Nano-Banana 모델)
            reference_images_list = reference_image
            logger.info(f"참조 이미지 배열 수신: {len(reference_images_list)}개")
        else:
            # 단일 값인 경우
            reference_images_list = [reference_image]
            logger.info(f"참조 이미지 단일 값 수신, 배열로 변환")
    else:
        logger.info("참조 이미지 없음")
    
    # 참조 이미지들을 image_inputs에 추가
    for idx, ref_img in enumerate(reference_images_list):
        if ref_img:
            # base64 이미지를 HTTP URL로 변환하거나 직접 전달
            # Replicate는 base64 data URL 또는 HTTP URL을 지원
            if ref_img.startswith('data:image'):
                image_inputs.append(ref_img)
                logger.info(f"참조 이미지 {idx + 1} 추가됨 (data URL 형식, 길이: {len(ref_img)})")
            elif ref_img.startswith('http'):
                image_inputs.append(ref_img)
                logger.info(f"참조 이미지 {idx + 1} 추가됨 (HTTP URL: {ref_img[:50]}...)")
            else:
                # base64 문자열인 경우 data URL 형식으로 변환
                image_inputs.append(f"data:image/jpeg;base64,{ref_img}")
                logger.info(f"참조 이미지 {idx + 1} 추가됨 (base64 문자열, 길이: {len(ref_img)})")
        else:
            logger.warning(f"참조 이미지 {idx + 1}이 None이거나 빈 값입니다.")
    
    # 메인 이미지도 추가 (나노바나나 모델의 경우 image_inputs에 포함)
    if image:
        if image.startswith('data:image'):
            image_inputs.append(image)
            logger.info(f"메인 이미지 추가됨 (data URL 형식, 길이: {len(image)})")
        elif image.startswith('http'):
            image_inputs.append(image)
            logger.info(f"메인 이미지 추가됨 (HTTP URL: {image[:50]}...)")
        else:
            image_inputs.append(f"data:image/jpeg;base64,{image}")
            logger.info(f"메인 이미지 추가됨 (base64 문자열, 길이: {len(image)})")
    
    logger.info(f"총 {len(image_inputs)}개 이미지가 image_inputs에 추가됨")
    
    # 나노바나나 모델은 image_input 배열 사용
    if "nano-banana" in model.lower():
        if image_inputs:
            input_data["image_input"] = image_inputs
            logger.info(f"나노바나나 모델: image_input 배열 설정 완료 ({len(image_inputs)}개 이미지)")
        else:
            logger.warning("나노바나나 모델인데 image_inputs가 비어있습니다.")
    # 다른 모델들은 기존 방식 유지
    elif reference_image and not isinstance(reference_image, list):
        # 단일 참조 이미지만 처리 (배열이 아닌 경우)
        if "imagen" in model.lower():
            input_data["reference_image"] = image_inputs[0] if image_inputs else reference_image
        else:
            input_data["reference_image"] = image_inputs[0] if image_inputs else reference_image
        logger.info(f"참조 이미지 추가됨 (일관성 유지용)")
    elif reference_image and isinstance(reference_image, list) and image_inputs:
        # 배열인 경우 첫 번째 이미지만 사용 (일반 모델용)
        input_data["reference_image"] = image_inputs[0]
        logger.info(f"참조 이미지 추가됨 (배열에서 첫 번째 이미지 사용)")
    
    if image and "nano-banana" not in model.lower():
        if image.startswith('data:image'):
            input_data["image"] = image
        elif image.startswith('http'):
            input_data["image"] = image
        else:
            input_data["image"] = f"data:image/jpeg;base64,{image}"
        logger.info(f"메인 이미지 추가됨")

    # Flux 모델 특화 설정 (PNG 출력 포맷)
    if "flux" in model.lower():
        input_data["output_format"] = "png"

    # Replicate API 요청 바디 구성
    request_body = {
        "version": model_version,  # 모델 버전 ID
        "input": input_data  # 모델 입력 파라미터
    }
    
    # 요청 본문 크기 확인 (디버깅용)
    request_body_str = json.dumps(request_body)
    request_body_size = len(request_body_str.encode('utf-8'))
    logger.info(f"Replicate API 요청 본문 크기: {request_body_size} bytes ({request_body_size / 1024:.2f} KB)")
    
    # 요청 본문 크기 확인 (Replicate API는 일반적으로 10MB까지 지원, 이미지 포함 시 더 클 수 있음)
    # 경고만 출력하고 실제로 차단하지는 않음 (Replicate API가 자체적으로 처리)
    WARNING_REQUEST_SIZE = 5 * 1024 * 1024  # 5MB (경고 임계값)
    MAX_REQUEST_SIZE = 10 * 1024 * 1024  # 10MB (실제 제한은 Replicate API가 결정)
    if request_body_size > WARNING_REQUEST_SIZE:
        logger.warning(f"요청 본문이 큽니다 ({request_body_size / 1024 / 1024:.2f} MB). Replicate API가 처리할 수 있는지 확인이 필요합니다.")
        # 이미지가 포함된 경우 크기 확인
        if "image" in input_data or "image_input" in input_data or "reference_image" in input_data:
            total_image_size = 0
            if "image" in input_data:
                total_image_size += len(input_data["image"])
            if "image_input" in input_data:
                for img in input_data["image_input"]:
                    total_image_size += len(img) if isinstance(img, str) else 0
            if "reference_image" in input_data:
                total_image_size += len(input_data["reference_image"]) if isinstance(input_data["reference_image"], str) else 0
            logger.warning(f"이미지 총 크기: {total_image_size / 1024 / 1024:.2f} MB")
    else:
        logger.info(f"요청 본문 크기: {request_body_size / 1024:.2f} KB (정상 범위)")
    
    # Replicate API로 전송되는 실제 요청 데이터 로그 출력
    logger.info(f"Replicate API 요청 데이터:")
    logger.info(f"   - version: {model_version}")
    logger.info(f"   - input.prompt: {input_data['prompt']}")
    logger.info(f"   - input.aspect_ratio: {input_data.get('aspect_ratio', 'N/A')}")
    if "output_format" in input_data:
        logger.info(f"   - input.output_format: {input_data['output_format']}")
    if "image_input" in input_data:
        image_input_list = input_data['image_input']
        logger.info(f"   - input.image_input: 배열 ({len(image_input_list)}개 이미지)")
        for idx, img in enumerate(image_input_list):
            if isinstance(img, str):
                if img.startswith('data:image'):
                    logger.info(f"      [{idx}] data URL (길이: {len(img)})")
                elif img.startswith('http'):
                    logger.info(f"      [{idx}] HTTP URL: {img[:50]}...")
                else:
                    logger.info(f"      [{idx}] base64 문자열 (길이: {len(img)})")
    if "image" in input_data:
        img = input_data['image']
        if isinstance(img, str):
            if img.startswith('data:image'):
                logger.info(f"   - input.image: data URL (길이: {len(img)})")
            elif img.startswith('http'):
                logger.info(f"   - input.image: HTTP URL: {img[:50]}...")
            else:
                logger.info(f"   - input.image: base64 문자열 (길이: {len(img)})")
    if "reference_image" in input_data:
        ref_img = input_data['reference_image']
        if isinstance(ref_img, str):
            if ref_img.startswith('data:image'):
                logger.info(f"   - input.reference_image: data URL (길이: {len(ref_img)})")
            elif ref_img.startswith('http'):
                logger.info(f"   - input.reference_image: HTTP URL: {ref_img[:50]}...")
            else:
                logger.info(f"   - input.reference_image: base64 문자열 (길이: {len(ref_img)})")
    logger.info(f"{'='*80}")
    logger.info(f"Replicate API request - Model: {model_version}, Prompt: {prompt}, AspectRatio: {aspect_ratio}")

    # HTTP 클라이언트로 API 호출 (비동기, 5분 타임아웃)
    try:
        async with httpx.AsyncClient(timeout=300.0) as client:
            logger.info(f"Replicate API 호출 시작 - URL: {REPLICATE_API_URL}/predictions")
            try:
                response = await client.post(
                    f"{REPLICATE_API_URL}/predictions",  # Prediction 생성 엔드포인트
                    headers={
                        "Authorization": f"Token {api_key}",  # Bearer 토큰 인증
                        "Content-Type": "application/json"
                    },
                    json=request_body
                )
            except httpx.HTTPStatusError as e:
                # 502 Bad Gateway 에러 상세 로깅
                if e.response.status_code == 502:
                    logger.error(f"Replicate API 502 Bad Gateway 에러 발생")
                    logger.error(f"요청 본문 크기: {request_body_size} bytes ({request_body_size / 1024 / 1024:.2f} MB)")
                    logger.error(f"프롬프트 길이: {len(prompt)} 문자 (원본: {original_prompt_length}자)")
                    if "image" in input_data or "image_input" in input_data or "reference_image" in input_data:
                        total_image_size = 0
                        if "image" in input_data:
                            total_image_size += len(input_data["image"])
                        if "image_input" in input_data:
                            for img in input_data["image_input"]:
                                total_image_size += len(img) if isinstance(img, str) else 0
                        if "reference_image" in input_data:
                            total_image_size += len(input_data["reference_image"]) if isinstance(input_data["reference_image"], str) else 0
                        logger.error(f"이미지 총 크기: {total_image_size / 1024 / 1024:.2f} MB")
                    logger.error(f"모델: {model} ({model_version})")
                    logger.error(f"에러 응답: {e.response.text if hasattr(e.response, 'text') else 'N/A'}")
                raise
            
            logger.info(f"Replicate API 응답 상태 코드: {response.status_code}")
            
            # HTTP 에러 발생 시 상세 정보 로그 출력
            if response.status_code >= 400:
                error_text = response.text
                logger.error(f"Replicate API 에러 응답:")
                logger.error(f"   - Status Code: {response.status_code}")
                logger.error(f"   - Response Body: {error_text}")
                try:
                    error_json = response.json()
                    logger.error(f"   - Error JSON: {error_json}")
                except:
                    pass
            
            response.raise_for_status()  # HTTP 에러 발생 시 예외 발생
            result = response.json()
            
            # Replicate API 응답 로그 출력
            prediction_id = result.get("id")
            logger.info(f"Replicate API 응답:")
            logger.info(f"   - Prediction ID: {prediction_id}")
            logger.info(f"   - Status: {result.get('status', 'N/A')}")
            logger.info(f"{'='*80}")

            # Prediction ID로 상태 폴링 (비동기 처리 모니터링)
            if prediction_id:
                return await poll_prediction_status(prediction_id, api_key)

            return result
    except httpx.HTTPStatusError as e:
        logger.error(f"Replicate API HTTP 에러 발생:")
        logger.error(f"   - Status Code: {e.response.status_code}")
        logger.error(f"   - Response: {e.response.text}")
        raise
    except Exception as e:
        logger.error(f"Replicate API 호출 중 예외 발생:")
        logger.error(f"   - 에러 타입: {type(e).__name__}")
        logger.error(f"   - 에러 메시지: {str(e)}")
        raise

def extract_aspect_ratio_from_image(image_data: str) -> Optional[str]:
    """
    이미지에서 aspectRatio를 추출하는 헬퍼 함수
    
    Args:
        image_data: base64 인코딩된 이미지 또는 data URL
        
    Returns:
        str: 표준 aspectRatio 문자열 (예: "16:9", "1:1") 또는 None
    """
    try:
        # base64 데이터 추출
        if image_data.startswith('data:image'):
            # data URL 형식: data:image/jpeg;base64,...
            base64_data = image_data.split(',')[1]
        elif image_data.startswith('http'):
            # HTTP URL인 경우 추출 불가
            return None
        else:
            # 순수 base64 문자열
            base64_data = image_data
        
        # base64 디코딩
        image_bytes = base64.b64decode(base64_data)
        
        # PIL Image로 열기
        img = Image.open(io.BytesIO(image_bytes))
        width, height = img.size
        ratio = width / height
        
        # 표준 비율로 변환 (가장 가까운 비율 선택)
        standard_ratios = {
            '1:1': 1.0,
            '4:3': 4/3,
            '16:9': 16/9,
            '9:16': 9/16,
            '3:4': 3/4,
        }
        
        closest_ratio = '16:9'
        min_diff = float('inf')
        
        for ratio_str, ratio_value in standard_ratios.items():
            diff = abs(ratio - ratio_value)
            if diff < min_diff:
                min_diff = diff
                closest_ratio = ratio_str
        
        logger.info(f"이미지 크기: {width}x{height}, 비율: {ratio:.2f}, 추출된 aspectRatio: {closest_ratio}")
        return closest_ratio
    except Exception as e:
        logger.warning(f"이미지에서 aspectRatio 추출 실패: {e}")
        return None

async def generate_video(prompt: str, model: str, aspect_ratio: str = None, image: str = None, reference_image: str = None, end_image: str = None, quality: str = None, resolution: str = None, duration: int = None) -> Dict[str, Any]:
    """
    Replicate API를 사용하여 AI 비디오 생성

    docs/ARCHITECTURE.md의 "FastAPI ↔ Replicate API" HTTP 통신 구현
    다양한 AI 비디오 모델 (Sora, Runway 등)을 지원

    Args:
        prompt: 비디오 생성을 위한 텍스트 프롬프트
        model: 사용할 AI 모델 이름 (예: "sora", "runway")
        aspect_ratio: 비디오 가로세로 비율 (예: "16:9", "1:1")
        image: base64 인코딩된 시작 이미지 (선택사항)
        reference_image: base64 인코딩된 참조 이미지 (선택사항, 이미지 생성 시 사용한 참조 이미지)
        end_image: base64 인코딩된 끝 이미지 (선택사항, 비디오 생성용, Google Veo 3.1 Fast 등)
        quality: 퀄리티 옵션 (Hailuo 모델용, 예: "PRO", "STANDARD")
        resolution: 해상도 옵션 (Hailuo 모델용, 예: "720P", "1080P")
        duration: 영상 길이 (Hailuo 모델용, 초 단위, 예: 6, 10, 20)

    Returns:
        dict: Replicate API의 최종 prediction 결과 (완료된 비디오 URL 포함)

    Raises:
        ValueError: API 키가 설정되지 않은 경우
        httpx.HTTPError: API 호출 실패 시
    """
    api_key = REPLICATE_VIDEO_API_KEY
    if not api_key:
        raise ValueError("Replicate Video API key is not configured")

    # 모델 이름을 Replicate 버전 ID로 변환
    model_version = get_model_version(model, "video")

    # 프롬프트 길이 제한 (Replicate API는 일반적으로 5000자까지 지원, 하지만 모델별로 다를 수 있음)
    # Google Veo 3.1은 긴 프롬프트를 지원하므로 제한을 완화
    MAX_PROMPT_LENGTH = 5000  # 1000자에서 5000자로 증가
    original_prompt_length = len(prompt)
    if original_prompt_length > MAX_PROMPT_LENGTH:
        logger.warning(f"프롬프트가 매우 깁니다 ({original_prompt_length}자). {MAX_PROMPT_LENGTH}자로 자릅니다.")
        prompt = prompt[:MAX_PROMPT_LENGTH]
        logger.info(f"자른 프롬프트: {prompt[:100]}...")
    else:
        logger.info(f"프롬프트 길이: {original_prompt_length}자 (제한: {MAX_PROMPT_LENGTH}자)")

    # Replicate API 요청 바디 구성
    input_data = {
        "prompt": prompt  # 비디오 생성 프롬프트
    }
    
    # aspectRatio 추가 (지원하는 모델에만)
    if aspect_ratio:
        # Veo 3.1, Hailuo 등 일부 모델은 aspect_ratio를 지원
        model_lower = model.lower()
        if "veo" in model_lower or "gen-3" in model_version.lower() or "hailuo" in model_lower or "minimax" in model_version.lower():
            input_data["aspect_ratio"] = aspect_ratio
            logger.info(f"비디오 생성에 aspectRatio 적용: {aspect_ratio}")

    # 비디오 모델별 입력 처리
    # 모델에 따라 이미지 입력만 지원하거나, 이미지/비디오 입력을 모두 지원
    model_lower = model.lower()
    
    # video-to-video를 지원하는 모델: sora-2 (openai/sora-2) - MP4 비디오 입력 지원
    supports_video_input = "sora-2" in model_lower
    
    # 시작/끝 이미지를 모두 지원하는 모델: veo3.1-fast (google/veo-3.1-fast)
    supports_start_end = "veo3.1-fast" in model_lower
    
    if supports_video_input:
        # video-to-video를 지원하는 모델 (OpenAI Sora 2)
        # image: 이미지 또는 비디오 입력 (JPEG 이미지 또는 MP4 비디오)
        # sora-2는 이미지와 비디오를 모두 입력으로 받을 수 있음
        if image:
            # 이미지 또는 비디오 URL/Data URL 처리
            if image.startswith('data:image') or image.startswith('data:video'):
                input_data["image"] = image
            elif image.startswith('http'):
                input_data["image"] = image
            else:
                # base64 문자열인 경우, 이미지로 가정 (JPEG)
                input_data["image"] = f"data:image/jpeg;base64,{image}"
            logger.info(f"입력 미디어 추가됨 (Sora 2 - 이미지 또는 비디오)")
    elif supports_start_end:
        # 시작/끝 이미지를 모두 지원하는 모델 (Google Veo 3.1 Fast)
        # image: 시작 이미지, end_image: 끝 이미지 (end_image가 있을 때만 전달)
        if image:
            if image.startswith('data:image'):
                input_data["image"] = image
            elif image.startswith('http'):
                input_data["image"] = image
            else:
                input_data["image"] = f"data:image/jpeg;base64,{image}"
            logger.info(f"시작 이미지 추가됨 (비디오 생성용)")
        
        # 끝 이미지 처리: end_image가 있을 때만 전달 (reference_image는 사용하지 않음)
        if end_image:
            # Google Veo 3.1 Fast는 last_frame 파라미터 사용
            if end_image.startswith('data:image'):
                input_data["last_frame"] = end_image
            elif end_image.startswith('http'):
                input_data["last_frame"] = end_image
            else:
                input_data["last_frame"] = f"data:image/jpeg;base64,{end_image}"
            logger.info(f"끝 이미지 추가됨 (비디오 생성용, endImage 사용)")
        else:
            logger.info(f"끝 이미지 없음 - last_frame 파라미터 전달하지 않음")
    else:
        # 시작 이미지만 지원하는 모델: veo3.1, hailuo2.3, seedance-v1 등
        # reference_image가 있으면 우선 사용, 없으면 image 사용
        video_input_image = reference_image if reference_image else image
        
        # minimax/hailuo 모델 처리 (hailuo-2.3, hailuo-2.3-fast)
        if "hailuo" in model_lower or "minimax" in model_version.lower():
            # minimax/hailuo-2.3, minimax/hailuo-2.3-fast 모델 파라미터 설정
            if video_input_image:
                # first_frame_image 파라미터 사용
                if video_input_image.startswith('data:image'):
                    input_data["first_frame_image"] = video_input_image
                elif video_input_image.startswith('http'):
                    input_data["first_frame_image"] = video_input_image
                else:
                    # base64 문자열인 경우 data URL 형식으로 변환
                    input_data["first_frame_image"] = f"data:image/jpeg;base64,{video_input_image}"
                logger.info(f"시작 이미지 추가됨 (minimax 모델 - first_frame_image 파라미터 사용)")
            
            # 옵션 파라미터 설정 (사용자가 선택한 값 우선, 없으면 기본값)
            # Replicate 문서: hailuo-2.3은 6초, 10초만 지원 (20초는 지원하지 않음)
            if duration is not None:
                # duration 검증: hailuo 모델은 6초, 10초만 허용
                if duration not in [6, 10]:
                    logger.warning(f"지원하지 않는 duration 값: {duration}. hailuo 모델은 6초, 10초만 지원합니다. 기본값 6초로 설정합니다.")
                    input_data["duration"] = 6
                else:
                    input_data["duration"] = duration
            elif "duration" not in input_data:
                input_data["duration"] = 6  # 기본값 6초
            
            if resolution is not None:
                # resolution 값 정규화: 대문자 P를 소문자 p로 변환 (예: "1080P" -> "1080p")
                # Replicate API는 소문자 p를 요구할 수 있음
                # "1080P" -> "1080p", "768P" -> "768p"
                normalized_resolution = resolution.replace('P', 'p') if resolution else None
                input_data["resolution"] = normalized_resolution
                logger.info(f"resolution 정규화: {resolution} -> {normalized_resolution}")
            elif "resolution" not in input_data:
                # Replicate 문서: 768p, 1080p 지원 (기본값 768p, 소문자 p 사용)
                input_data["resolution"] = "768p"
            
            # Quality 파라미터는 API 스키마에 있는 경우에만 전달
            # Replicate 문서에 명시되지 않았으므로 스키마 확인 필요
            if quality is not None:
                # quality 파라미터 전달 (실제 API 스키마에 따라 파라미터 이름이 다를 수 있음)
                input_data["quality"] = quality
            
            # go_fast: Boolean (fast 버전인 경우)
            if "fast" in model_version.lower():
                input_data["go_fast"] = True
            elif "go_fast" not in input_data:
                input_data["go_fast"] = False
            
            # prompt_optimizer: Boolean, 기본값 True
            if "prompt_optimizer" not in input_data:
                input_data["prompt_optimizer"] = True
            
            logger.info(f"minimax 모델 파라미터 설정: duration={input_data.get('duration')}, resolution={input_data.get('resolution')}, quality={input_data.get('quality') or input_data.get('quality_level')}, go_fast={input_data.get('go_fast')}, prompt_optimizer={input_data.get('prompt_optimizer')}")
        elif video_input_image:
            # 기타 모델들은 image 파라미터 사용
            # base64 이미지를 HTTP URL로 변환하거나 직접 전달
            # Replicate는 base64 data URL 또는 HTTP URL을 지원
            if video_input_image.startswith('data:image'):
                input_data["image"] = video_input_image
            elif video_input_image.startswith('http'):
                input_data["image"] = video_input_image
            else:
                # base64 문자열인 경우 data URL 형식으로 변환
                input_data["image"] = f"data:image/jpeg;base64,{video_input_image}"
            logger.info(f"시작 이미지 추가됨 (비디오 생성용)")

    # 모델 버전이 해시(64자 hex)인지 확인
    import re
    is_version_hash = bool(re.match(r'^[a-f0-9]{64}$', model_version))
    
    if is_version_hash:
        # 버전 ID(해시)인 경우: v1/predictions 엔드포인트 사용 (기존 방식)
        api_url = f"{REPLICATE_API_URL}/predictions"
        request_body = {
            "version": model_version,
            "input": input_data
        }
    else:
        # 모델 이름(owner/name)인 경우: v1/models/{owner}/{name}/predictions 엔드포인트 사용
        # model_version이 "owner/name" 형식이면 그대로 사용
        api_url = f"{REPLICATE_API_URL}/models/{model_version}/predictions"
        request_body = {
            "input": input_data
        }
        # version 필드는 제외 (최신 버전 사용)
    
    # 요청 본문 크기 확인 (디버깅용)
    request_body_str = json.dumps(request_body)
    request_body_size = len(request_body_str.encode('utf-8'))
    logger.info(f"Replicate API 요청 본문 크기: {request_body_size} bytes ({request_body_size / 1024:.2f} KB)")
    
    # 요청 본문 크기 확인 (Replicate API는 일반적으로 10MB까지 지원, 이미지 포함 시 더 클 수 있음)
    # 경고만 출력하고 실제로 차단하지는 않음 (Replicate API가 자체적으로 처리)
    WARNING_REQUEST_SIZE = 5 * 1024 * 1024  # 5MB (경고 임계값)
    MAX_REQUEST_SIZE = 10 * 1024 * 1024  # 10MB (실제 제한은 Replicate API가 결정)
    if request_body_size > WARNING_REQUEST_SIZE:
        logger.warning(f"요청 본문이 큽니다 ({request_body_size / 1024 / 1024:.2f} MB). Replicate API가 처리할 수 있는지 확인이 필요합니다.")
        # 이미지가 포함된 경우 크기 확인
        if "image" in input_data:
            image_size = len(input_data["image"])
            logger.warning(f"이미지 크기: {image_size / 1024 / 1024:.2f} MB")
    else:
        logger.info(f"요청 본문 크기: {request_body_size / 1024:.2f} KB (정상 범위)")

    # HTTP 클라이언트로 API 호출 (비동기, 10분 타임아웃 - 비디오 생성은 더 오래 걸림)
    async with httpx.AsyncClient(timeout=600.0) as client:
        try:
            # 502 에러 재시도 로직 (최대 3회)
            MAX_RETRIES = 3
            RETRY_DELAY = 2  # 2초 대기
            
            for attempt in range(MAX_RETRIES):
                try:
                    response = await client.post(
                        api_url,  # 동적으로 결정된 엔드포인트
                        headers={
                            "Authorization": f"Token {api_key}",  # Bearer 토큰 인증
                            "Content-Type": "application/json"
                        },
                        json=request_body
                    )
                    response.raise_for_status()  # HTTP 에러 발생 시 예외 발생
                    break  # 성공 시 반복 종료
                except httpx.HTTPStatusError as e:
                    # 502 Bad Gateway 에러인 경우 재시도
                    if e.response.status_code == 502:
                        if attempt < MAX_RETRIES - 1:
                            logger.warning(f"Replicate API 502 Bad Gateway (시도 {attempt+1}/{MAX_RETRIES}). {RETRY_DELAY}초 후 재시도...")
                            await asyncio.sleep(RETRY_DELAY)
                            continue
                        else:
                            # 마지막 시도에서도 실패하면 예외 발생 (상세 로깅은 아래 catch 블록에서 처리)
                            raise
                    # 다른 에러는 즉시 발생
                    raise
        except httpx.HTTPStatusError as e:
            # 422 Unprocessable Entity 에러 상세 로깅 (파라미터 오류)
            if e.response.status_code == 422:
                logger.error(f"Replicate API 422 Unprocessable Entity 에러 발생 (파라미터 오류)")
                logger.error(f"모델: {model} ({model_version})")
                logger.error(f"프롬프트: {prompt[:200]}..." if len(prompt) > 200 else f"프롬프트: {prompt}")
                logger.error(f"전달된 파라미터: {list(input_data.keys())}")
                # 실제 요청 본문 출력 (디버깅용, 이미지 제외)
                request_body_debug = request_body.copy()
                if "input" in request_body_debug:
                    input_debug = request_body_debug["input"].copy()
                    # 이미지 관련 파라미터들 마스킹
                    for img_key in ["image", "first_frame_image", "last_frame", "reference_image"]:
                        if img_key in input_debug:
                            img_value = input_debug[img_key]
                            if isinstance(img_value, str):
                                image_preview = img_value[:100] if len(img_value) > 100 else img_value
                                input_debug[img_key] = f"[이미지 데이터 - {len(img_value)} bytes] {image_preview}..."
                            else:
                                input_debug[img_key] = f"[이미지 데이터 - {type(img_value).__name__}]"
                    request_body_debug["input"] = input_debug
                logger.error(f"요청 본문 (이미지 제외): {json.dumps(request_body_debug, indent=2, ensure_ascii=False)}")
                # 실제 에러 응답 본문 출력
                try:
                    error_response_text = e.response.text
                    logger.error(f"에러 응답 본문: {error_response_text}")
                    try:
                        error_response_json = e.response.json()
                        logger.error(f"에러 응답 JSON: {json.dumps(error_response_json, indent=2, ensure_ascii=False)}")
                    except:
                        pass
                except:
                    logger.error(f"에러 응답 본문을 읽을 수 없습니다.")
            # 502 Bad Gateway 에러 상세 로깅
            elif e.response.status_code == 502:
                logger.error(f"Replicate API 502 Bad Gateway 에러 발생")
                logger.error(f"요청 본문 크기: {request_body_size} bytes ({request_body_size / 1024:.2f} KB)")
                logger.error(f"프롬프트 길이: {len(prompt)} 문자 (원본: {original_prompt_length}자)")
                if "image" in input_data:
                    image_size = len(input_data["image"])
                    logger.error(f"이미지 포함됨 (크기: {image_size} bytes, {image_size / 1024:.2f} KB)")
                logger.error(f"모델: {model} ({model_version})")
                # 실제 요청 본문 출력 (디버깅용, 이미지 제외)
                request_body_debug = request_body.copy()
                if "input" in request_body_debug and "image" in request_body_debug["input"]:
                    image_preview = request_body_debug["input"]["image"][:100] if isinstance(request_body_debug["input"]["image"], str) else "N/A"
                    request_body_debug["input"]["image"] = f"[이미지 데이터 - {len(input_data.get('image', ''))} bytes] {image_preview}..."
                logger.error(f"요청 본문 (이미지 제외): {json.dumps(request_body_debug, indent=2, ensure_ascii=False)}")
                # 실제 에러 응답 본문 출력
                try:
                    error_response_text = e.response.text
                    logger.error(f"에러 응답 본문: {error_response_text}")
                    try:
                        error_response_json = e.response.json()
                        logger.error(f"에러 응답 JSON: {json.dumps(error_response_json, indent=2, ensure_ascii=False)}")
                    except:
                        pass
                except:
                    logger.error(f"에러 응답 본문을 읽을 수 없습니다.")
            raise
        result = response.json()

        # Prediction ID로 상태 폴링 (비동기 처리 모니터링)
        prediction_id = result.get("id")
        if prediction_id:
            return await poll_prediction_status(prediction_id, api_key)

        return result

async def poll_prediction_status(prediction_id: str, api_key: str) -> Dict[str, Any]:
    """
    Replicate Prediction의 처리 상태를 폴링하여 완료될 때까지 대기

    docs/ARCHITECTURE.md의 "FastAPI ↔ Replicate" 통신에서
    "결과 대기 (폴링)" 부분 구현

    Replicate API는 비동기 처리 방식으로, prediction을 생성한 후
    별도로 상태를 확인해야 함. 이 함수는 prediction이 완료될 때까지
    주기적으로 상태를 확인함.

    Args:
        prediction_id: Replicate에서 생성된 prediction의 고유 ID
        api_key: Replicate API 인증 키

    Returns:
        dict: 완료된 prediction의 최종 결과 데이터

    Raises:
        Exception: Prediction 처리 실패 시
        TimeoutError: 최대 대기 시간 초과 시 (10분)
    """
    async with httpx.AsyncClient(timeout=600.0) as client:
        max_attempts = 120  # 최대 120회 시도 (10분 대기, 5초 간격)
        attempt = 0
        last_progress = None
        last_logs = None

        logger.info(f"Prediction 상태 폴링 시작 - ID: {prediction_id}")

        # 상태 폴링 루프
        while attempt < max_attempts:
            try:
                # Prediction 상태 확인 API 호출
                response = await client.get(
                    f"{REPLICATE_API_URL}/predictions/{prediction_id}",
                    headers={"Authorization": f"Token {api_key}"}
                )
                response.raise_for_status()
                result = response.json()

                status = result.get("status")
                progress = result.get("progress")  # 진행률 (0.0 ~ 1.0 또는 null)
                logs = result.get("logs")  # 로그 메시지
                error = result.get("error")  # 에러 메시지

                # 진행률 정보 로깅 (변경된 경우만)
                if progress is not None and progress != last_progress:
                    progress_percent = int(progress * 100) if isinstance(progress, float) else progress
                    logger.info(f"Prediction 진행률: {progress_percent}% (시도 {attempt + 1}/{max_attempts})")
                    last_progress = progress
                
                # 로그 메시지 로깅 (새로운 로그가 있는 경우)
                if logs and logs != last_logs:
                    new_logs = logs[len(last_logs):] if last_logs else logs
                    if new_logs.strip():
                        logger.info(f"Prediction 로그: {new_logs.strip()}")
                    last_logs = logs

                # 상태별 처리
                if status == "succeeded":
                    # 성공: 최종 결과 반환
                    logger.info(f"Prediction 성공 완료 - ID: {prediction_id}")
                    if progress is not None:
                        progress_percent = int(progress * 100) if isinstance(progress, float) else progress
                        logger.info(f"최종 진행률: {progress_percent}%")
                    return result
                elif status == "failed":
                    # 실패: 에러 메시지와 함께 예외 발생
                    error_msg = error or result.get("error", "Unknown error")
                    logger.error(f"Prediction 실패 - ID: {prediction_id}, 에러: {error_msg}")
                    if logs:
                        logger.error(f"실패 로그: {logs}")
                    raise Exception(f"Prediction failed: {error_msg}")
                elif status in ["starting", "processing"]:
                    # 진행 중: 상태 로깅 (10회마다 또는 진행률이 있는 경우)
                    if attempt % 10 == 0 or progress is not None:
                        logger.info(f"Prediction 처리 중 - 상태: {status}, 시도: {attempt + 1}/{max_attempts}")
                    # 진행 중: 5초 대기 후 재시도
                    await asyncio.sleep(5)
                    attempt += 1
                else:
                    # 기타 상태: 로깅 후 2초 대기 후 재시도
                    logger.warning(f"알 수 없는 상태: {status}, 시도: {attempt + 1}/{max_attempts}")
                    await asyncio.sleep(2)
                    attempt += 1

            except httpx.HTTPStatusError as e:
                # HTTP 에러 발생 시 로깅
                logger.error(f"Prediction 상태 확인 중 HTTP 에러 - Status: {e.response.status_code}, Response: {e.response.text}")
                if e.response.status_code >= 500:
                    # 서버 에러인 경우 잠시 대기 후 재시도
                    await asyncio.sleep(5)
                    attempt += 1
                else:
                    # 클라이언트 에러인 경우 즉시 실패
                    raise Exception(f"Prediction status check failed: HTTP {e.response.status_code}")
            except Exception as e:
                # 기타 예외 발생 시 로깅
                logger.error(f"Prediction 상태 확인 중 예외 발생: {e}", exc_info=True)
                await asyncio.sleep(5)
                attempt += 1

        # 최대 시도 횟수 초과
        logger.error(f"Prediction 타임아웃 - ID: {prediction_id}, 최대 시도 횟수 초과 ({max_attempts}회)")
        if last_progress is not None:
            progress_percent = int(last_progress * 100) if isinstance(last_progress, float) else last_progress
            logger.error(f"마지막 진행률: {progress_percent}%")
        raise TimeoutError(f"Prediction timeout after 10 minutes (ID: {prediction_id})")

def get_model_version(model: str, type: str) -> str:
    """
    사용자 친화적인 모델 이름을 Replicate API에서 사용하는 버전 ID로 변환

    다양한 AI 모델들을 추상화하여 일관된 인터페이스 제공
    지원하지 않는 모델은 기본 모델로 폴백

    Args:
        model: 사용자 지정 모델 이름
        type: 모델 타입 ("image" 또는 "video")

    Returns:
        str: Replicate API 버전 ID (예: "black-forest-labs/flux-dev")
    """
    model_versions = {}

    # 이미지 생성 모델 매핑
    if type == "image":
        model_versions = {
            "nano-banana": "google/nano-banana",  # Google Nano Banana (Gemini 2.5 Flash Image)
            "nano-banana-pro": "google/nano-banana-pro",  # Google Nano Banana Pro (고품질)
            "flux": "black-forest-labs/flux-dev",  # Flux Dev 모델
            "stable-diffusion": "stability-ai/stable-diffusion",  # Stable Diffusion
            "midjourney": "prompthero/openjourney-v4",  # Midjourney 스타일
            "google-imagen-3": "google/imagen-3",  # Google Imagen 3
            "seedean-v3": "black-forest-labs/flux-dev"  # 커스텀 Seedean 모델
        }
    # 비디오 생성 모델 매핑
    else:
        model_versions = {
            "sora": "stability-ai/stable-video-diffusion",  # OpenAI Sora 스타일
            "sora-2": "openai/sora-2",  # OpenAI Sora 2 (이미지/비디오 입력 지원, video-to-video)
            "runway": "anotherjesse/zeroscope-v2-xl",  # Runway ML
            "veo3.1": "google/veo-3",  # Google Veo 3.1 (시작 이미지만 지원)
            "veo3.1-fast": "google/veo-3.1-fast",  # Google Veo 3.1 Fast (시작+끝 이미지 지원)
            "hailuo-2.3": "minimax/hailuo-2.3",  # Hailuo AI 2.3
            "hailuo-2.3-fast": "minimax/hailuo-2.3-fast",  # Hailuo AI 2.3 Fast
            "hailuo2.3": "minimax/hailuo-02-fast",  # 레거시 호환
            "seedance-v1": "stability-ai/stable-video-diffusion"  # Seedance v1 (시작 이미지만 지원)
        }

    # 지정된 모델이 없으면 기본 모델 사용
    return model_versions.get(model, model_versions.get("flux" if type == "image" else "sora"))

# 번역 API 엔드포인트
# 프론트엔드에서 한글 프롬프트를 영어로 번역하기 위한 API
@app.post("/translate", response_model=TranslateResponse)
async def translate_text(request: TranslateRequest):
    """
    한글 텍스트를 영어로 번역하는 API
    
    Papago API를 우선 사용하고, 설정되지 않았거나 실패 시 Google Translator로 폴백
    
    Args:
        request: TranslateRequest 모델 (text 필드 포함)
        
    Returns:
        TranslateResponse: {"translated": "번역된 텍스트", "original": "원본 텍스트"}
    """
    try:
        text = request.text
        if not text or not text.strip():
            logger.warning("Translation API: Empty text received")
            raise HTTPException(status_code=400, detail="Text is required")
        
        logger.info(f"Translation API: Received text - '{text}'")
        
        if not is_korean_text(text):
            # 한글이 아니면 그대로 반환
            logger.info(f"Translation API: Text is not Korean, returning as-is")
            return TranslateResponse(translated=text, original=text)
        
        logger.info(f"Translation API: Translating Korean text to English...")
        
        # Papago API가 설정되어 있으면 비동기로 호출
        if PAPAGO_CLIENT_ID and PAPAGO_CLIENT_SECRET:
            try:
                translated = await translate_korean_to_english_papago(text)
                logger.info(f"Translation API: Papago translation successful - '{text}' -> '{translated}'")
                return TranslateResponse(translated=translated, original=text)
            except Exception as e:
                logger.warning(f"Papago translation failed, trying Google Translator: {e}")
                # 폴백으로 Google Translator 시도
        
        # Google Translator 폴백
        translated = translate_korean_to_english(text)
        logger.info(f"Translation API: Translation successful - '{text}' -> '{translated}'")
        return TranslateResponse(translated=translated, original=text)
    except HTTPException:
        # HTTPException은 그대로 전달
        raise
    except Exception as e:
        error_msg = f"Translation failed: {str(e)}"
        logger.error(f"Translation API error: {error_msg}", exc_info=True)
        raise HTTPException(status_code=500, detail=error_msg)

# 이미지 업스케일 엔드포인트
@app.post("/upscale")
async def upscale_image_endpoint(request: Dict[str, Any]):
    """
    이미지 업스케일 API
    
    무료 오픈소스 라이브러리를 사용한 이미지 업스케일 기능
    
    Args:
        request: {
            "image": "base64 인코딩된 이미지 또는 URL",
            "scale": 2 (기본값, 2 또는 4),
            "method": "pil" (기본값, "pil", "realesrgan", "opencv")
        }
        
    Returns:
        {
            "upscaled_image": "base64 인코딩된 업스케일된 이미지",
            "original_size": {"width": 100, "height": 100},
            "upscaled_size": {"width": 200, "height": 200},
            "method": "pil"
        }
    """
    try:
        image_data = request.get("image", "")
        scale = request.get("scale", 2)
        method = request.get("method", "pil")
        
        if not image_data:
            raise HTTPException(status_code=400, detail="Image is required")
        
        # 이미지 데이터 처리
        from PIL import Image
        import io
        
        if image_data.startswith("http://") or image_data.startswith("https://"):
            # URL인 경우
            upscaler = get_upscaler(method)
            upscaled_bytes = upscaler.upscale_from_url(image_data, scale)
            # 원본 이미지 다운로드
            async with httpx.AsyncClient(timeout=30.0) as client:
                response = await client.get(image_data)
                response.raise_for_status()
                original_bytes = response.content
        elif image_data.startswith("data:image"):
            # Base64 data URL인 경우
            upscaler = get_upscaler(method)
            upscaled_base64 = upscaler.upscale_from_base64(image_data, scale)
            upscaled_bytes = base64.b64decode(upscaled_base64.split(',')[1])
            # 원본 이미지 디코딩
            header, encoded = image_data.split(',', 1)
            original_bytes = base64.b64decode(encoded)
        else:
            # Base64 문자열인 경우
            original_bytes = base64.b64decode(image_data)
            upscaled_bytes = upscale_image(original_bytes, scale, method)
        
        # 원본 및 업스케일된 이미지 크기 확인
        original_image = Image.open(io.BytesIO(original_bytes))
        upscaled_image = Image.open(io.BytesIO(upscaled_bytes))
        
        # Base64로 인코딩
        output = io.BytesIO()
        upscaled_image.save(output, format='PNG' if upscaled_image.mode in ('RGBA', 'LA', 'P') else 'JPEG', quality=95)
        upscaled_base64 = base64.b64encode(output.getvalue()).decode('utf-8')
        
        return {
            "upscaled_image": f"data:image/{'png' if upscaled_image.mode in ('RGBA', 'LA', 'P') else 'jpeg'};base64,{upscaled_base64}",
            "original_size": {
                "width": original_image.width,
                "height": original_image.height
            },
            "upscaled_size": {
                "width": upscaled_image.width,
                "height": upscaled_image.height
            },
            "method": method,
            "scale": scale
        }
    except Exception as e:
        logger.error(f"Image upscale error: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Upscale failed: {str(e)}")

# 이미지 배경 제거 엔드포인트
@app.post("/remove-background")
async def remove_background_endpoint(request: Dict[str, Any]):
    """
    이미지 배경 제거 API
    
    무료 오픈소스 라이브러리를 사용한 이미지 배경 제거 기능
    
    Args:
        request: {
            "image": "base64 인코딩된 이미지 또는 URL",
            "method": "rembg" (기본값, "rembg", "pil", "opencv"),
            "model": "u2net" (rembg 모델, "u2net", "u2net_human_seg", "silueta", "isnet-general-use" 등)
        }
        
    Returns:
        {
            "result_image": "base64 인코딩된 배경 제거된 이미지 (PNG, 투명 배경)",
            "original_size": {"width": 100, "height": 100},
            "result_size": {"width": 100, "height": 100},
            "method": "rembg"
        }
    """
    try:
        image_data = request.get("image", "")
        method = request.get("method", "rembg")
        model_name = request.get("model", "u2net")
        
        if not image_data:
            raise HTTPException(status_code=400, detail="Image is required")
        
        # 이미지 데이터 처리
        from PIL import Image
        import io
        
        if image_data.startswith("http://") or image_data.startswith("https://"):
            # URL인 경우
            remover = get_background_remover(method, model_name)
            result_bytes = remover.remove_background_from_url(image_data)
            # 원본 이미지 다운로드
            async with httpx.AsyncClient(timeout=30.0) as client:
                response = await client.get(image_data)
                response.raise_for_status()
                original_bytes = response.content
        elif image_data.startswith("data:image"):
            # Base64 data URL인 경우
            remover = get_background_remover(method, model_name)
            result_base64 = remover.remove_background_from_base64(image_data)
            result_bytes = base64.b64decode(result_base64.split(',')[1])
            # 원본 이미지 디코딩
            header, encoded = image_data.split(',', 1)
            original_bytes = base64.b64decode(encoded)
        else:
            # Base64 문자열인 경우
            original_bytes = base64.b64decode(image_data)
            result_bytes = remove_background(original_bytes, method, model_name)
        
        # 원본 및 결과 이미지 크기 확인
        original_image = Image.open(io.BytesIO(original_bytes))
        result_image = Image.open(io.BytesIO(result_bytes))
        
        # Base64로 인코딩
        output = io.BytesIO()
        result_image.save(output, format='PNG')
        result_base64 = base64.b64encode(output.getvalue()).decode('utf-8')
        
        return {
            "result_image": f"data:image/png;base64,{result_base64}",
            "original_size": {
                "width": original_image.width,
                "height": original_image.height
            },
            "result_size": {
                "width": result_image.width,
                "height": result_image.height
            },
            "method": method,
            "model": model_name if method == "rembg" else None
        }
    except Exception as e:
        logger.error(f"Background removal error: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Background removal failed: {str(e)}")

# 동영상 배경 제거 엔드포인트
@app.post("/remove-video-background")
async def remove_video_background_endpoint(request: Dict[str, Any]):
    """
    동영상 배경 제거 API
    
    무료 오픈소스 라이브러리를 사용한 동영상 배경 제거 기능
    
    Args:
        request: {
            "video": "base64 인코딩된 동영상 또는 URL",
            "method": "rembg" (기본값, "rembg", "ffmpeg"),
            "model": "u2net" (rembg 모델, "u2net", "u2net_human_seg" 등),
            "output_format": "mp4" (기본값, "mp4", "webm" 등)
        }
        
    Returns:
        {
            "result_video": "base64 인코딩된 배경 제거된 동영상",
            "original_duration": 10.5,
            "result_duration": 10.5,
            "method": "rembg"
        }
    """
    try:
        video_data = request.get("video", "")
        method = request.get("method", "rembg")
        model_name = request.get("model", "u2net")
        output_format = request.get("output_format", "mp4")
        
        if not video_data:
            raise HTTPException(status_code=400, detail="Video is required")
        
        # 동영상 데이터 처리
        if video_data.startswith("http://") or video_data.startswith("https://"):
            # URL인 경우
            remover = get_video_background_remover(method, model_name)
            result_bytes = remover.remove_background_from_url(video_data, output_format)
            # 원본 동영상 정보는 URL에서 가져올 수 없으므로 결과만 반환
            original_duration = None
        elif video_data.startswith("data:video"):
            # Base64 data URL인 경우
            header, encoded = video_data.split(',', 1)
            video_bytes = base64.b64decode(encoded)
            result_bytes = remove_video_background(video_bytes, method, model_name, output_format)
            original_duration = None
        else:
            # Base64 문자열인 경우
            video_bytes = base64.b64decode(video_data)
            result_bytes = remove_video_background(video_bytes, method, model_name, output_format)
            original_duration = None
        
        # 동영상 정보 추출 (선택사항)
        try:
            from moviepy.editor import VideoFileClip
            import tempfile
            import os
            
            with tempfile.NamedTemporaryFile(delete=False, suffix='.mp4') as temp_file:
                temp_file.write(result_bytes)
                temp_path = temp_file.name
            
            try:
                result_video = VideoFileClip(temp_path)
                result_duration = result_video.duration
                result_video.close()
            finally:
                if os.path.exists(temp_path):
                    os.unlink(temp_path)
        except Exception as e:
            logger.warning(f"Could not extract video duration: {e}")
            result_duration = None
        
        # Base64로 인코딩
        result_base64 = base64.b64encode(result_bytes).decode('utf-8')
        
        return {
            "result_video": f"data:video/{output_format};base64,{result_base64}",
            "original_duration": original_duration,
            "result_duration": result_duration,
            "method": method,
            "model": model_name if method == "rembg" else None,
            "output_format": output_format
        }
    except Exception as e:
        logger.error(f"Video background removal error: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Video background removal failed: {str(e)}")

# 헬스 체크 엔드포인트
# docs/ARCHITECTURE.md의 모니터링 및 헬스 체크를 위한 API
@app.get("/health")
async def health_check():
    """
    서비스 헬스 체크 엔드포인트

    Kubernetes, Docker Health Check, 로드 밸런서 등에서
    서비스 상태를 확인하기 위해 사용

    Returns:
        dict: 서비스 상태 정보
    """
    return {"status": "healthy", "service": "ai-service"}

# 메인 실행 블록 - 서비스 시작점
# docs/ARCHITECTURE.md의 "실행 순서"에서 "FastAPI AI 서비스 시작" 단계
if __name__ == "__main__":
    logger.info("Starting AI Service on port 8001...")
    uvicorn.run(
        app,  # FastAPI 애플리케이션 객체
        host="0.0.0.0",  # 모든 네트워크 인터페이스에서 수신
        port=int(os.getenv("PORT", "8001")),  # 환경 변수 또는 기본값 8001 포트
        log_level="info"  # 로그 레벨 설정
    )
