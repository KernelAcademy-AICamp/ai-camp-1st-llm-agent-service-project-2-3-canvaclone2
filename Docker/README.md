# Docker 설정 가이드

이 폴더에는 BBANANA 프로젝트의 Docker 관련 파일들이 포함되어 있습니다.

## 📁 파일 구조

```
Docker/
├── backend.Dockerfile      # 백엔드 Docker 이미지 빌드 파일
├── frontend.Dockerfile     # 프론트엔드 Docker 이미지 빌드 파일
├── ai-service.Dockerfile   # AI 서비스 Docker 이미지 빌드 파일
├── docker-compose.yml      # 전체 서비스 오케스트레이션 파일 (프로덕션)
├── docker-compose-dev.yml  # 개발용 서비스만 (MariaDB, Kafka)
├── docker-start.sh         # 서비스 시작 스크립트
├── docker-stop.sh          # 서비스 중지 스크립트
├── docker-reset.sh         # 서비스 리셋 스크립트 (컨테이너 정리 후 시작)
├── docker-start.sh         # 서비스 시작 스크립트
├── init.sql                # MariaDB 초기화 스크립트
├── mariadb/init/           # MariaDB 초기화 스크립트 폴더
└── README.md               # 이 파일
```

## 🚀 빠른 시작

### 1. Docker 및 Docker Compose 설치 확인

```bash
docker --version
docker-compose --version
```

### 2. 서비스 시작

#### 전체 스택 시작 (프로덕션)

```bash
cd Docker
./docker-reset.sh

# 또는 환경 지정:
./docker-reset.sh dev   # 개발 환경
./docker-reset.sh prod  # 프로덕션 환경
```

또는 직접 실행:

```bash
cd Docker
docker-compose up -d --build
```

#### 개발용 서비스만 시작 (MariaDB, Kafka)

**개발 환경에서는 인프라 서비스(MariaDB, Kafka)만 Docker로 실행하고,**
**Backend, Frontend, AI Service는 로컬에서 직접 실행합니다.**

```bash
cd Docker
./docker-start.sh dev
```

또는 직접 실행:

```bash
cd Docker
docker-compose -f docker-compose-dev.yml -p bbanana-dev up -d
```

**개발 환경 전체 실행 순서:**

1. **Docker 서비스 시작** (MariaDB, Kafka)
   ```bash
   cd Docker
   ./docker-start.sh dev
   ```

2. **AI 서비스 시작** (별도 터미널)
   ```bash
   cd ai-service
   ./run.sh
   ```

3. **Backend 시작** (별도 터미널)
   ```bash
   cd backend
   ./run-dev.sh
   # 또는: mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```

4. **Frontend 시작** (별도 터미널)
   ```bash
   cd frontend
   npm install  # 처음 한 번만
   npm run dev
   ```

**개발 환경 포트:**
- Frontend: http://localhost:5173
- Backend API: http://localhost:8080/api
- AI Service: http://localhost:8001
- MariaDB: localhost:3306
- Kafka: localhost:9092

### 3. 서비스 중지

#### 전체 스택 중지

```bash
cd Docker
docker-compose down
```

#### 개발용 서비스만 중지

```bash
cd Docker
./docker-stop.sh dev
```

### 4. 로그 확인

```bash
cd Docker
docker-compose logs -f
```

특정 서비스 로그만 확인:

```bash
docker-compose logs -f backend
docker-compose logs -f frontend
docker-compose logs -f ai-service
docker-compose logs -f mariadb
docker-compose logs -f kafka
```

## 📦 포함된 서비스

### 1. MariaDB (데이터베이스)
- **포트**: 3306
- **데이터베이스**: bbanana
- **사용자**: root / root
- **볼륨**: `mariadb_data` (데이터 영구 저장)

### 2. Zookeeper
- Kafka 의존성 서비스
- **포트**: 2181
- 내부 네트워크에서만 접근 가능

### 3. Kafka
- **포트**: 9092, 9093
- **토픽**: 자동 생성
  - `ai-generation-requests`: AI 생성 요청
  - `ai-generation-results`: AI 생성 결과

### 4. Backend (Spring Boot)
- **포트**: 8080
- **API 경로**: http://localhost:8080/api
- **의존성**: MariaDB, Kafka
- FFmpeg 포함 (비디오 처리)

### 5. AI Service (FastAPI)
- **포트**: 8001
- **API 경로**: http://localhost:8001
- **의존성**: Kafka, MariaDB (선택사항)
- **기능**: AI 이미지/비디오 생성 (Replicate API 연동)
- Kafka를 통해 비동기로 AI 생성 요청 처리

### 6. Frontend (React + Nginx)
- **포트**: 3000
- **URL**: http://localhost:3000
- **의존성**: Backend

## ⚙️ 환경 변수 설정

`docker-compose.yml`에서 환경 변수를 설정하거나, `.env` 파일을 생성하여 설정할 수 있습니다:

```bash
# Docker/.env 파일 생성
AWS_ACCESS_KEY_ID=your-access-key
AWS_SECRET_ACCESS_KEY=your-secret-key
AWS_REGION=us-east-1
AWS_S3_INPUT_BUCKET=your-input-bucket
AWS_S3_OUTPUT_BUCKET=your-output-bucket
STORAGE_PROVIDER=aws
CDN_PROVIDER=aws
JWT_SECRET=your-jwt-secret

# AI Service 설정
REPLICATE_IMAGE_API_KEY=your-replicate-image-api-key
REPLICATE_VIDEO_API_KEY=your-replicate-video-api-key
KAFKA_TOPIC_REQUESTS=ai-generation-requests
KAFKA_TOPIC_RESULTS=ai-generation-results
```

## 🔧 주요 명령어

### 컨테이너 상태 확인
```bash
docker-compose ps
```

### 특정 서비스 재시작
```bash
docker-compose restart backend
docker-compose restart frontend
docker-compose restart ai-service
```

### 컨테이너 내부 접속
```bash
# Backend
docker-compose exec backend bash

# AI Service
docker-compose exec ai-service bash

# MariaDB
docker-compose exec mariadb mysql -uroot -proot bbanana

# Kafka
docker-compose exec kafka bash
```

### 볼륨 확인
```bash
docker volume ls
```

### 네트워크 확인
```bash
docker network ls
```

## 🧹 정리

### 모든 컨테이너 및 볼륨 삭제
```bash
cd Docker
docker-compose down -v
```

### 이미지까지 삭제
```bash
docker-compose down -v --rmi all
```

### 완전 정리 (캐시 포함)
```bash
./docker-reset.sh  # 스크립트가 자동으로 정리
```

## 🐛 트러블슈팅

### 포트 충돌
포트가 이미 사용 중인 경우 `docker-compose.yml`에서 포트를 변경하세요.

### 데이터베이스 연결 실패
1. MariaDB 컨테이너가 정상 실행 중인지 확인
2. `docker-compose logs mariadb`로 로그 확인
3. 데이터베이스가 생성되었는지 확인

### Kafka 연결 실패
1. Zookeeper가 먼저 시작되었는지 확인
2. `docker-compose logs kafka`로 로그 확인
3. 네트워크 연결 확인

### 빌드 실패
1. Dockerfile 경로 확인
2. `docker-compose build --no-cache`로 재빌드
3. 로그 확인: `docker-compose build`

## 📝 참고사항

- **데이터 영구 저장**: MariaDB 데이터는 `mariadb_data` 볼륨에 저장됩니다.
- **네트워크**: 모든 서비스는 `bbanana-network` 네트워크에서 통신합니다.
- **Health Check**: MariaDB와 Kafka는 health check를 통해 준비 상태를 확인합니다.
- **자동 재시작**: 모든 서비스는 `restart: unless-stopped`로 설정되어 있습니다.

## 🔗 관련 문서

- [프로젝트 설정 가이드](../docs/README_SETUP.md)
- [이벤트 기반 아키텍처](../docs/EVENT_DRIVEN_ARCHITECTURE.md)
- [프로젝트 요약](../docs/PROJECT_SUMMARY.md)

