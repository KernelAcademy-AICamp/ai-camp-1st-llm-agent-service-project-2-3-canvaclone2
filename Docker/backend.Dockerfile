# Backend Dockerfile
FROM openjdk:17-jdk-slim

# 작업 디렉토리 설정
WORKDIR /app

# Maven Wrapper 및 pom.xml 복사
COPY backend/mvnw .
COPY backend/.mvn .mvn
COPY backend/pom.xml .

# 의존성 다운로드 (캐시 활용)
RUN chmod +x ./mvnw && \
    ./mvnw dependency:go-offline || true

# 소스 코드 복사
COPY backend/src ./src

# 애플리케이션 빌드
RUN ./mvnw clean package -DskipTests

# FFmpeg 및 curl 설치 (비디오 처리 및 healthcheck용)
RUN apt-get update && \
    apt-get install -y ffmpeg curl && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/*

# 포트 노출
EXPOSE 8080

# 애플리케이션 실행
ENTRYPOINT ["java", "-jar", "target/bbanana-backend-1.0.0.jar"]

