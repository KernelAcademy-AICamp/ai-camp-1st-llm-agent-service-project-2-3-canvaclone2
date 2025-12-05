#!/usr/bin/env python3
"""
AI 생성 기능 테스트 스크립트

docs/ARCHITECTURE.md의 AI 생성 흐름을 독립적으로 테스트하기 위한 스크립트
실제 Kafka 메시지 없이 main.py의 process_generation_request 함수를 직접 호출하여
Replicate API 연동 및 AI 생성 기능을 검증

사용법:
    python test_generation.py

테스트 내용:
- 이미지 생성 요청 처리
- Replicate API 호출 및 응답 확인
- 에러 처리 및 상태 관리 검증
"""
import asyncio
import sys
import os
from pathlib import Path

# 프로젝트 루트 디렉토리를 Python 경로에 추가 (main.py 임포트 가능하도록)
sys.path.insert(0, str(Path(__file__).parent))

from main import process_generation_request
import logging

# 로깅 설정
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

async def test_image_generation():
    """
    이미지 생성 기능 테스트 함수

    docs/ARCHITECTURE.md의 데이터 흐름 "3. FastAPI 처리"를 모의 테스트:
    - Kafka 없이 직접 process_generation_request 호출
    - Replicate API를 통한 실제 이미지 생성 수행
    - 생성 결과 검증

    Returns:
        bool: 테스트 성공 여부
    """
    # 테스트용 AI 생성 요청 데이터 구성
    test_request = {
        "requestId": "test-request-001",  # 테스트용 요청 ID
        "userId": "1",  # 테스트 사용자 ID
        "mode": "image",  # 생성 모드: 이미지
        "prompt": "a beautiful sunset over the ocean",  # 생성 프롬프트
        "model": "nano-banana-pro",  # 사용할 모델 (실제로는 "nano-banana"로 매핑됨)
        "aspectRatio": "16:9"  # 이미지 가로세로 비율
    }

    logger.info("Starting image generation test...")
    logger.info(f"Request: {test_request}")

    try:
        # 메인 처리 함수 호출 (실제 AI 생성 수행)
        response = await process_generation_request(test_request)

        # 응답 로깅
        logger.info(f"Response status: {response.status}")
        logger.info(f"Response: {response.dict()}")

        # 성공 케이스 검증
        if response.status == "completed":
            logger.info("✅ Test passed! Image generation completed successfully.")
            # 생성된 이미지 URL 확인
            if response.result and response.result.get("output"):
                logger.info(f"Output URL: {response.result.get('output')}")
            return True
        else:
            # 실패 케이스 로깅
            logger.error(f"❌ Test failed! Status: {response.status}, Error: {response.errorMessage}")
            return False

    except Exception as e:
        # 예외 발생 시 로깅 및 실패 반환
        logger.error(f"❌ Test failed with exception: {e}", exc_info=True)
        return False

# 메인 실행 블록
if __name__ == "__main__":
    # 비동기 테스트 함수 실행
    success = asyncio.run(test_image_generation())
    # 성공/실패에 따라 적절한 종료 코드 반환
    sys.exit(0 if success else 1)

