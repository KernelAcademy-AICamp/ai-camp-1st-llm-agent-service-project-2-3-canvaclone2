# BBANANA AI Service

FastAPI 기반 AI 생성 서비스입니다. Kafka를 통해 Spring Boot 백엔드와 통신합니다.

## 기능

- Kafka를 통한 비동기 AI 생성 요청 처리
- Replicate API를 사용한 이미지/비디오 생성
- MariaDB 연결 (향후 확장용)

## 설치 및 실행

### 방법 1: 스크립트 사용 (권장)

```bash
./run.sh
```

스크립트가 자동으로:
- Python 버전 확인
- 가상 환경 생성 및 활성화
- 의존성 설치
- .env 파일 확인
- Kafka 연결 확인
- 서비스 실행

### 방법 2: 수동 실행

#### 1. 의존성 설치

```bash
pip install -r requirements.txt
```

또는 가상 환경 사용:

```bash
python3 -m venv venv
source venv/bin/activate  # Windows: venv\Scripts\activate
pip install -r requirements.txt
```

#### 2. 환경 변수 설정

`.env.example`을 참고하여 `.env` 파일을 생성하세요.

```bash
cp .env.example .env
# .env 파일을 편집하여 실제 값 입력
```

필수 환경 변수:
- `REPLICATE_IMAGE_API_KEY`: Replicate 이미지 생성 API 키
- `REPLICATE_VIDEO_API_KEY`: Replicate 비디오 생성 API 키
- `KAFKA_BOOTSTRAP_SERVERS`: Kafka 브로커 주소 (기본값: localhost:9092)

#### 3. 실행

```bash
python main.py
```

또는

```bash
uvicorn main:app --host 0.0.0.0 --port 8001 --reload
```

## Kafka 토픽

- **ai-generation-requests**: AI 생성 요청을 받는 토픽
- **ai-generation-results**: AI 생성 결과를 발행하는 토픽

## API 엔드포인트

- `GET /health`: 헬스 체크

## 아키텍처

```
[Spring Boot] → [Kafka: ai-generation-requests] → [FastAPI Consumer]
                                                          ↓
                                                    [Replicate API]
                                                          ↓
[Spring Boot Consumer] ← [Kafka: ai-generation-results] ← [FastAPI Producer]
```

## 요구사항

- Python 3.8 이상
- Kafka 실행 중 (Docker 또는 별도 설치)
- Replicate API 키

## 문제 해결

### Kafka 연결 실패

```bash
# Kafka 컨테이너 확인
docker ps | grep kafka

# Kafka 연결 테스트
docker exec -it bbanana-kafka-dev kafka-broker-api-versions --bootstrap-server localhost:9092
```

### Replicate API 오류

- API 키가 올바른지 확인
- `.env` 파일에 올바른 키가 설정되어 있는지 확인
- Replicate 대시보드에서 API 키 상태 확인
