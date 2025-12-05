#!/bin/bash

# BBANANA Backend 프로덕션 환경 실행 스크립트
# Windows/Mac/Linux 호환

set -e

echo "🚀 BBANANA 프로덕션 서버 시작 중..."

# 프로젝트 디렉토리로 이동
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

# Java 버전 확인
if ! command -v java &> /dev/null; then
    echo "❌ Java가 설치되어 있지 않습니다."
    echo "   Java 17 이상을 설치해주세요."
    exit 1
fi

JAVA_VERSION=$(java -version 2>&1 | awk -F '"' '/version/ {print $2}' | cut -d'.' -f1)
if [ "$JAVA_VERSION" -lt 17 ]; then
    echo "❌ Java 17 이상이 필요합니다. 현재 버전: $JAVA_VERSION"
    exit 1
fi

# JAR 파일 확인
JAR_FILE="target/bbanana-backend-1.0.0.jar"
if [ ! -f "$JAR_FILE" ]; then
    echo "❌ JAR 파일을 찾을 수 없습니다: $JAR_FILE"
    echo "   먼저 빌드를 실행해주세요: mvn clean package -DskipTests"
    exit 1
fi

# 필수 환경 변수 확인
REQUIRED_VARS=("AWS_ACCESS_KEY_ID" "AWS_SECRET_ACCESS_KEY" "JWT_SECRET")
MISSING_VARS=()

for var in "${REQUIRED_VARS[@]}"; do
    if [ -z "${!var}" ]; then
        MISSING_VARS+=("$var")
    fi
done

if [ ${#MISSING_VARS[@]} -ne 0 ]; then
    echo "⚠️  다음 환경 변수가 설정되지 않았습니다:"
    for var in "${MISSING_VARS[@]}"; do
        echo "   - $var"
    done
    echo ""
    echo "환경 변수를 설정하거나 .env 파일을 로드해주세요."
    read -p "계속하시겠습니까? (y/N): " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        exit 1
    fi
fi

# Docker 컨테이너 확인
echo ""
echo "🐳 Docker 컨테이너 확인 중 (프로덕션 환경)..."
if ! docker ps | grep -q bbanana-mariadb-prod; then
    echo "❌ MariaDB 컨테이너가 실행 중이지 않습니다."
    echo "   프로덕션 환경에서는 컨테이너를 수동으로 시작해주세요."
    echo "   실행 명령: cd ../Docker && ./docker-start.sh prod"
    exit 1
fi

if ! docker ps | grep -q bbanana-kafka-prod; then
    echo "❌ Kafka 컨테이너가 실행 중이지 않습니다."
    echo "   프로덕션 환경에서는 컨테이너를 수동으로 시작해주세요."
    echo "   실행 명령: cd ../Docker && ./docker-start.sh prod"
    exit 1
fi

echo "✅ 필요한 Docker 컨테이너가 모두 실행 중입니다."

# 포트 8080, 8001 해제
echo ""
echo "🔍 포트 확인 중..."
for port in 8080 8001; do
    PID=""
    if command -v lsof &> /dev/null; then
        PID=$(lsof -ti:$port 2>/dev/null || true)
        if [ -n "$PID" ] && [ "$PID" != "0" ]; then
            echo "⚠️  포트 $port 사용 중인 프로세스 발견 (PID: $PID)"
            echo "   프로세스 종료 중..."
            kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null || true
            sleep 1
            NEW_PID=$(lsof -ti:$port 2>/dev/null || true)
            if [ -n "$NEW_PID" ] && [ "$NEW_PID" != "0" ]; then
                kill -9 $NEW_PID 2>/dev/null || true
            fi
            echo "✅ 포트 $port 해제 완료"
        else
            echo "✅ 포트 $port 사용 가능"
        fi
    elif command -v netstat &> /dev/null; then
        PID=$(netstat -ano 2>/dev/null | grep ":$port" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
        if [ -n "$PID" ] && [ "$PID" != "0" ]; then
            echo "⚠️  포트 $port 사용 중인 프로세스 발견 (PID: $PID)"
            if command -v taskkill &> /dev/null; then
                taskkill /F /PID $PID 2>/dev/null || true
            else
                kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null || true
            fi
            sleep 1
            echo "✅ 포트 $port 해제 완료"
        else
            echo "✅ 포트 $port 사용 가능"
        fi
    fi
done

# AI Service 시작 (백그라운드)
echo ""
echo "🤖 AI Service 시작 중..."

# Python을 사용하여 경로 계산 (B: 드라이브 에러 방지)
if command -v python3 &> /dev/null; then
    PY_CMD="python3"
elif command -v python &> /dev/null; then
    PY_CMD="python"
else
    echo "⚠️  Python이 설치되어 있지 않습니다. AI Service를 건너뜁니다."
    PY_CMD=""
fi

AI_SERVICE_PID=""
if [ -n "$PY_CMD" ]; then
    # Python으로 절대 경로 계산
    SCRIPT_DIR_ABS=$($PY_CMD -c "import os; print(os.path.abspath(r'$SCRIPT_DIR'))")
    PARENT_DIR=$($PY_CMD -c "import os; print(os.path.dirname(r'$SCRIPT_DIR_ABS'))")
    AI_SERVICE_DIR=$($PY_CMD -c "import os; print(os.path.join(r'$PARENT_DIR', 'ai-service'))")
    
    echo "   AI Service 경로: $AI_SERVICE_DIR"
    
    if [ -d "$AI_SERVICE_DIR" ]; then
        # Python 확인
        PYTHON_CMD=""
        if command -v python3 &> /dev/null; then
            PYTHON_CMD="python3"
        elif command -v python &> /dev/null; then
            PYTHON_CMD="python"
        fi
        
        if [ -n "$PYTHON_CMD" ]; then
            echo "✅ Python 명령어: $PYTHON_CMD"
            
            # 가상 환경 확인 및 생성
            VENV_DIR="$AI_SERVICE_DIR/venv"
            VENV_NEEDED=true
            if [ -d "$VENV_DIR" ]; then
                if [ -f "$VENV_DIR/Scripts/python.exe" ] || [ -f "$VENV_DIR/bin/python" ]; then
                    VENV_NEEDED=false
                    echo "✅ 가상 환경이 이미 존재합니다."
                else
                    echo "⚠️  가상 환경이 손상되었습니다. 재생성합니다..."
                    rm -rf "$VENV_DIR"
                fi
            fi
            
            if [ "$VENV_NEEDED" = true ]; then
                echo "📦 AI Service 가상 환경 생성 중..."
                # 절대 경로로 생성 (B: 드라이브 에러 방지)
                $PYTHON_CMD -m venv "$VENV_DIR" || {
                    echo "❌ 가상 환경 생성 실패"
                    exit 1
                }
                echo "✅ 가상 환경 생성 완료"
            fi
            
            # Python 실행 파일 결정
            if [ -f "$VENV_DIR/Scripts/python.exe" ]; then
                PYTHON_EXEC="$VENV_DIR/Scripts/python.exe"
                PIP_EXEC="$VENV_DIR/Scripts/pip.exe"
            elif [ -f "$VENV_DIR/bin/python" ]; then
                PYTHON_EXEC="$VENV_DIR/bin/python"
                PIP_EXEC="$VENV_DIR/bin/pip"
            else
                PYTHON_EXEC="$PYTHON_CMD"
                PIP_EXEC="pip"
            fi
            
            # 의존성 설치 (venv가 있고 .installed 파일이 있으면 건너뛰기)
            installed_file="$VENV_DIR/.installed"
            
            if [ -f "$installed_file" ]; then
                # FastAPI가 설치되어 있는지 확인
                if [ -f "$PYTHON_EXEC" ] && $PYTHON_EXEC -c "import fastapi" 2>/dev/null; then
                    echo "✅ 의존성이 이미 설치되어 있습니다."
                else
                    # .installed 파일이 있지만 FastAPI가 없으면 재설치
                    echo "⚠️  .installed 파일이 있지만 FastAPI가 없습니다. 재설치합니다..."
                    rm -f "$installed_file"
                fi
            fi
            
            if [ ! -f "$installed_file" ]; then
                echo "📦 AI Service 의존성 설치 중..."
                $PIP_EXEC install --upgrade pip > /dev/null 2>&1
                $PIP_EXEC install -r "$AI_SERVICE_DIR/requirements.txt" > /dev/null 2>&1
                touch "$installed_file"
            fi
            
            # .env 파일이 없으면 기본값으로 생성
            if [ ! -f "$AI_SERVICE_DIR/.env" ]; then
                echo "   📝 .env 파일 생성 중..."
                cat > "$AI_SERVICE_DIR/.env" << 'EOF'
# AI Service 환경 변수

# Kafka 설정
KAFKA_BOOTSTRAP_SERVERS=localhost:9092
KAFKA_TOPIC_REQUESTS=ai-generation-requests
KAFKA_TOPIC_RESULTS=ai-generation-results

# Replicate API Keys (프로덕션 환경에서는 반드시 설정 필요)
REPLICATE_IMAGE_API_KEY=
REPLICATE_VIDEO_API_KEY=

# Database 설정
DATABASE_URL=mysql+pymysql://root:bbanana1234@localhost:3308/bbanana?charset=utf8mb4
EOF
                echo "   ✅ .env 파일 생성 완료"
                echo "   ⚠️  프로덕션 환경에서는 Replicate API 키를 설정해주세요."
            fi
            
            # OS 감지
            IS_WINDOWS=false
            if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
                IS_WINDOWS=true
            fi
            
            # 백그라운드로 실행
            echo "📦 AI Service 실행 중 (백그라운드)..."
            LOG_FILE="$AI_SERVICE_DIR/ai-service-prod.log"
            
            # Windows/Linux/Mac 모두 백그라운드로 실행
            if [ "$IS_WINDOWS" = true ]; then
                (cd "$AI_SERVICE_DIR" && "$PYTHON_EXEC" main.py > "$LOG_FILE" 2>&1) &
                AI_SERVICE_PID=$!
                sleep 3
                if command -v netstat &> /dev/null; then
                    PORT_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
                    if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ]; then
                        AI_SERVICE_PID="$PORT_PID"
                    fi
                fi
            else
                # Linux/Mac: nohup 사용
                (cd "$AI_SERVICE_DIR" && nohup "$PYTHON_EXEC" main.py > "$LOG_FILE" 2>&1) &
                AI_SERVICE_PID=$!
            fi
            
            echo "✅ AI Service 시작됨 (PID: $AI_SERVICE_PID)"
            echo "   로그: $LOG_FILE"
            echo "   실시간 로그 보기: tail -f $LOG_FILE"
            echo "   포트: 8001"
            
            # AI Service가 시작될 때까지 대기
            echo "⏳ AI Service 준비 대기 중..."
            for i in {1..30}; do
                if command -v lsof &> /dev/null; then
                    if lsof -ti:8001 &>/dev/null 2>&1; then
                        echo "✅ AI Service 준비 완료"
                        break
                    fi
                elif command -v netstat &> /dev/null; then
                    if netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING &>/dev/null; then
                        echo "✅ AI Service 준비 완료"
                        break
                    fi
                fi
                if [ $i -eq 30 ]; then
                    echo "⚠️  AI Service 시작 확인 실패 (계속 진행)"
                    echo "   로그 확인: tail -f $AI_SERVICE_DIR/ai-service-prod.log"
                fi
                sleep 1
            done || true
        fi
    else
        echo "⚠️  AI Service 디렉토리를 찾을 수 없습니다: $AI_SERVICE_DIR"
    fi
fi

# 종료 시 AI Service와 Java 프로세스도 함께 종료하도록 설정
cleanup() {
    echo ""
    echo "🛑 서버 종료 중..."
    
    # Java 프로세스 종료 (포트 8080 사용)
    if command -v lsof &> /dev/null; then
        JAVA_PID=$(lsof -ti:8080 2>/dev/null)
        if [ -n "$JAVA_PID" ]; then
            echo "   Backend 종료 중 (PID: $JAVA_PID)..."
            kill $JAVA_PID 2>/dev/null || kill -9 $JAVA_PID 2>/dev/null || true
            sleep 1
        fi
    elif command -v netstat &> /dev/null; then
        JAVA_PID=$(netstat -ano 2>/dev/null | grep ":8080" | grep LISTENING | awk '{print $NF}' | head -n 1)
        if [ -n "$JAVA_PID" ] && [ "$JAVA_PID" != "0" ]; then
            echo "   Backend 종료 중 (PID: $JAVA_PID)..."
            if command -v taskkill &> /dev/null; then
                taskkill //F //T //PID $JAVA_PID 2>/dev/null || true
            else
                kill $JAVA_PID 2>/dev/null || kill -9 $JAVA_PID 2>/dev/null || true
            fi
            sleep 1
        fi
    fi
    
    # Windows에서 Java 프로세스 강제 종료
    if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
        if command -v tasklist &> /dev/null && command -v taskkill &> /dev/null; then
            for pid in $(tasklist /FI "IMAGENAME eq java.exe" /FO CSV 2>/dev/null | awk -F',' '{print $2}' | tr -d '"' | grep -E '^[0-9]+$'); do
                if [ -n "$pid" ] && [ "$pid" != "0" ]; then
                    echo "   Java 프로세스 강제 종료 (PID: $pid)..."
                    taskkill //F //PID $pid 2>/dev/null || true
                fi
            done
        fi
    fi
    
    # AI Service 종료
    if [ -n "$AI_SERVICE_PID" ]; then
        echo "   AI Service 종료 중 (PID: $AI_SERVICE_PID)..."
        kill $AI_SERVICE_PID 2>/dev/null || kill -9 $AI_SERVICE_PID 2>/dev/null
    fi
    
    # 포트로 AI Service 확인 및 종료
    if command -v lsof &> /dev/null; then
        AI_PID=$(lsof -ti:8001 2>/dev/null)
        if [ -n "$AI_PID" ]; then
            echo "   AI Service 종료 중 (포트 8001, PID: $AI_PID)..."
            kill $AI_PID 2>/dev/null || kill -9 $AI_PID 2>/dev/null
        fi
    elif command -v netstat &> /dev/null; then
        AI_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
        if [ -n "$AI_PID" ] && [ "$AI_PID" != "0" ]; then
            echo "   AI Service 종료 중 (포트 8001, PID: $AI_PID)..."
            if command -v taskkill &> /dev/null; then
                taskkill //F //T //PID $AI_PID 2>/dev/null
            else
                kill $AI_PID 2>/dev/null || kill -9 $AI_PID 2>/dev/null
            fi
        fi
    fi
    
    echo "✅ 서버 종료 완료"
    exit 0
}

# 시그널 핸들러 등록
trap cleanup SIGINT SIGTERM EXIT

# JVM 옵션 설정
JVM_OPTS="-Xms512m -Xmx2048m -XX:+UseG1GC"

# 프로덕션 실행
echo ""
echo "📦 Backend 프로덕션 모드로 애플리케이션 실행 중..."
echo "   프로파일: prod"
echo "   포트: 8080"
echo "   컨텍스트 경로: /api"
echo "   데이터베이스: MariaDB (Docker)"
echo "   메시지 큐: Kafka (Docker)"
if [ -n "$AI_SERVICE_PID" ]; then
    echo "   AI Service: 포트 8001 (백그라운드 실행 중, 로그: $AI_SERVICE_DIR/ai-service-prod.log)"
fi
echo "   JVM 옵션: $JVM_OPTS"
echo ""
echo "💡 종료하려면 Ctrl+C를 누르세요 (Backend와 AI Service가 함께 종료됩니다)"
if [ -n "$AI_SERVICE_DIR" ]; then
    echo "   AI Service 로그: tail -f $AI_SERVICE_DIR/ai-service-prod.log"
fi
echo ""

cd "$SCRIPT_DIR"
echo "📂 작업 디렉토리: $(pwd)"

# JAR 파일 실행
echo "🚀 Spring Boot 애플리케이션 시작 중..."
java $JVM_OPTS -jar "$JAR_FILE" --spring.profiles.active=prod

EXIT_CODE=$?

# 종료 코드 확인
if [ $EXIT_CODE -ne 0 ]; then
    if [ $EXIT_CODE -eq 130 ] || [ $EXIT_CODE -eq 143 ]; then
        # 130: SIGINT (Ctrl+C), 143: SIGTERM
        cleanup
    fi
fi

