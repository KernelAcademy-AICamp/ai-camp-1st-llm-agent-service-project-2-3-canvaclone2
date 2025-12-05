# AI Service Dockerfile (FastAPI)
FROM python:3.11-slim

# 작업 디렉토리 설정
WORKDIR /app

# 시스템 패키지 업데이트 및 필요한 도구 설치
RUN apt-get update && \
    apt-get install -y --no-install-recommends \
    gcc \
    curl \
    && rm -rf /var/lib/apt/lists/*

# requirements.txt 복사 및 의존성 설치
COPY ai-service/requirements.txt .
RUN pip install --no-cache-dir --upgrade pip && \
    pip install --no-cache-dir -r requirements.txt

# 소스 코드 복사
COPY ai-service/ .

# 포트 노출
EXPOSE 8001

# FastAPI 서비스 실행
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8001"]

