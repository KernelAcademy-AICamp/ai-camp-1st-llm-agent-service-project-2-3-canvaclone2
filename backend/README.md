# BBANANA Backend

BBANANA AI Platform의 백엔드 서버입니다.

## 🚀 빠른 시작

### 1. Docker 컨테이너 시작 (필수)

```bash
# Docker 폴더로 이동
cd ../Docker

# 개발 환경
./docker-start.sh dev

# 프로덕션 환경
./docker-start.sh prod
```

### 2. AI 서비스 시작 (별도 터미널, AI 생성 기능 사용 시 필수)

```bash
cd ../ai-service
pip install -r requirements.txt
cp .env.example .env
# .env 파일 편집 (Replicate API 키 설정)
python main.py
```

### 3. 개발 환경 실행

```bash
# 방법 1: 스크립트 사용 (권장)
./run-dev.sh

# 방법 2: Maven 직접 실행
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

### 4. 프로덕션 환경 실행

```bash
# 1. 빌드
./build.sh --skip-tests

# 2. 실행
./run-prod.sh
```

## 📋 사전 요구사항

- Java 17 이상
- Maven 3.6 이상
- **Docker Desktop** (MariaDB, Kafka 실행용)
- Python 3.8 이상 (AI 서비스용)
- FFmpeg (비디오 처리용)

> **참고**: H2 데이터베이스는 제거되었습니다. 모든 환경에서 MariaDB를 사용합니다.

## 📚 상세 문서

모든 문서는 `docs/` 폴더에 있습니다:
- [QUICK_START.md](../docs/QUICK_START.md) - 빠른 시작 가이드
- [BUILD_AND_RUN.md](../docs/BUILD_AND_RUN.md) - 빌드 및 실행 가이드
- [DOCKER_SETUP.md](../Docker/README.md) - Docker 설정 및 관리 가이드
- [ARCHITECTURE.md](../docs/ARCHITECTURE.md) - 시스템 아키텍처 설명
- [KAFKA_GUIDE.md](../docs/KAFKA_GUIDE.md) - Kafka 사용 가이드
- [DATABASE_EXPLANATION.md](../docs/DATABASE_EXPLANATION.md) - 데이터베이스 설정 설명
- [CHANGELOG.md](../docs/CHANGELOG.md) - 변경 사항 기록

## 🔧 주요 기능

- 사용자 인증 및 권한 관리 (JWT)
- **AI 이미지/비디오 생성** (Kafka + FastAPI 기반 비동기 처리)
- 비디오 업로드 및 HLS 스트리밍
- 결제 시스템 (토스페이먼츠)
- 관리자 대시보드
- AWS S3 파일 저장

## 🌐 API 엔드포인트

애플리케이션 실행 후:
- 기본 URL: `http://localhost:8080/api`
- AI 서비스: `http://localhost:8001`
- API 문서: (Swagger 설정 시) `http://localhost:8080/api/swagger-ui.html`

## 📝 환경 변수

프로덕션 환경에서는 다음 환경 변수를 설정해야 합니다:

```bash
export AWS_ACCESS_KEY_ID=your_key
export AWS_SECRET_ACCESS_KEY=your_secret
export AWS_S3_BUCKET=your_bucket
export JWT_SECRET=your_jwt_secret
export TOSS_SECRET_KEY=your_toss_key
export KAFKA_BOOTSTRAP_SERVERS=localhost:9092
```

자세한 내용은 [BUILD_AND_RUN.md](../docs/BUILD_AND_RUN.md#환경-변수-설정)를 참조하세요.

## 🔄 AI 서비스 실행

AI 생성 서비스는 별도의 FastAPI 서비스로 실행됩니다:

```bash
cd ../ai-service
./run.sh
```

또는 수동 실행:

```bash
cd ../ai-service
pip install -r requirements.txt
cp .env.example .env
# .env 파일 편집 (Replicate API 키 설정)
python main.py
```

자세한 내용은 `../ai-service/README.md`를 참조하세요.

## 🛠️ 기술 스택

- **Framework**: Spring Boot 3.4.1
- **Database**: MariaDB (Docker)
- **Message Queue**: Kafka + Zookeeper (Docker)
- **AI Service**: FastAPI (별도 서비스)
- **Security**: Spring Security + JWT
- **Storage**: AWS S3
- **Payment**: 토스페이먼츠
- **Video Processing**: FFmpeg

## 🏗️ 아키텍처

```
[Spring Boot] → [Kafka: ai-generation-requests] → [FastAPI Consumer]
                                                          ↓
                                                    [Replicate API]
                                                          ↓
[Spring Boot Consumer] ← [Kafka: ai-generation-results] ← [FastAPI Producer]
```

## 📖 라이선스

Copyright © 2024 BBANANA

