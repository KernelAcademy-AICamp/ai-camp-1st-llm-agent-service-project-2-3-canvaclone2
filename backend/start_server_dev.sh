#!/bin/bash

# BBANANA Backend 개발 환경 실행 스크립트
# Windows/Mac/Linux 호환

set -e

echo "🚀 BBANANA 개발 서버 시작 중..."

# 프로젝트 디렉토리로 이동 및 저장
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

# Java 17 설정 (Homebrew로 설치한 경우)
if [ -d "$(brew --prefix openjdk@17 2>/dev/null)/libexec/openjdk.jdk/Contents/Home" ]; then
    export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
    export PATH="$JAVA_HOME/bin:$PATH"
    echo "✅ Java 17 설정 완료: $JAVA_HOME"
fi

# Java 버전 확인
if ! command -v java &> /dev/null; then
    echo "❌ Java가 설치되어 있지 않습니다."
    echo "   Java 17을 설치해주세요: brew install openjdk@17"
    exit 1
fi

JAVA_VERSION=$(java -version 2>&1 | awk -F '"' '/version/ {print $2}' | cut -d'.' -f1)
if [ "$JAVA_VERSION" -lt 17 ]; then
    echo "❌ Java 17 이상이 필요합니다. 현재 버전: $JAVA_VERSION"
    echo "   Java 17을 설치해주세요: brew install openjdk@17"
    exit 1
fi

# Maven 확인
if ! command -v mvn &> /dev/null; then
    echo "❌ Maven이 설치되어 있지 않습니다."
    echo "   Maven을 설치해주세요: brew install maven"
    exit 1
fi

echo "✅ 환경 확인 완료"
echo "   Java 버전: $(java -version 2>&1 | head -n 1)"
echo "   Maven 버전: $(mvn -version | head -n 1)"

# Docker 컨테이너 확인
echo ""
echo "🐳 Docker 컨테이너 확인 중..."
if ! docker ps | grep -q bbanana-mariadb-dev; then
    echo "⚠️  MariaDB 컨테이너가 실행 중이지 않습니다."
    echo "   다음 명령으로 시작하세요: cd ../Docker && ./docker-start.sh dev"
    read -p "지금 시작하시겠습니까? (y/N): " -n 1 -r
    echo
    if [[ $REPLY =~ ^[Yy]$ ]]; then
        # 부모 디렉토리 계산 (Python 사용 - B: 드라이브 에러 방지)
        if command -v python3 &> /dev/null; then
            PY_CMD="python3"
        elif command -v python &> /dev/null; then
            PY_CMD="python"
        else
            echo "❌ Python이 필요합니다 (Docker 경로 계산용)"
            exit 1
        fi
        
        set +e
        DOCKER_DIR=$($PY_CMD -c "import os; print(os.path.join(os.path.dirname(r'$SCRIPT_DIR'), 'Docker'))")
        set -e
        
        if [ -d "$DOCKER_DIR" ]; then
            cd "$DOCKER_DIR" && ./docker-start.sh dev && cd "$SCRIPT_DIR"
        else
            echo "❌ Docker 디렉토리를 찾을 수 없습니다: $DOCKER_DIR"
            exit 1
        fi
        echo "⏳ 데이터베이스 초기화 대기 중..."
        sleep 5
    else
        echo "❌ 데이터베이스가 필요합니다. 종료합니다."
        exit 1
    fi
fi

if ! docker ps | grep -q bbanana-kafka-dev; then
    echo "⚠️  Kafka 컨테이너가 실행 중이지 않습니다."
    echo "   다음 명령으로 시작하세요: cd ../Docker && ./docker-start.sh dev"
    read -p "지금 시작하시겠습니까? (y/N): " -n 1 -r
    echo
    if [[ $REPLY =~ ^[Yy]$ ]]; then
        if command -v python3 &> /dev/null; then
            PY_CMD="python3"
        elif command -v python &> /dev/null; then
            PY_CMD="python"
        else
            echo "❌ Python이 필요합니다 (Docker 경로 계산용)"
            exit 1
        fi
        
        set +e
        DOCKER_DIR=$($PY_CMD -c "import os; print(os.path.join(os.path.dirname(r'$SCRIPT_DIR'), 'Docker'))")
        set -e
        
        if [ -d "$DOCKER_DIR" ]; then
            cd "$DOCKER_DIR" && ./docker-start.sh dev && cd "$SCRIPT_DIR"
        else
            echo "❌ Docker 디렉토리를 찾을 수 없습니다: $DOCKER_DIR"
            exit 1
        fi
        echo "⏳ Kafka 초기화 대기 중..."
        sleep 5
    else
        echo "❌ Kafka가 필요합니다. 종료합니다."
        exit 1
    fi
fi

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
        # Windows와 Linux/Mac의 netstat 출력 형식이 다름
        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
            # Windows: netstat -ano
            PID=$(netstat -ano 2>/dev/null | grep ":$port" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
        else
            # Linux/Mac: netstat -tulpn
            PID=$(netstat -tulpn 2>/dev/null | grep ":$port" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
        fi
        if [ -n "$PID" ] && [ "$PID" != "0" ] && [ "$PID" != "-" ]; then
            echo "⚠️  포트 $port 사용 중인 프로세스 발견 (PID: $PID)"
            if command -v taskkill &> /dev/null; then
                # Windows: taskkill 사용 (강제 종료)
                taskkill //F //PID $PID 2>/dev/null || true
            else
                # Linux/Mac: kill 사용
                kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null || true
            fi
            
            # 프로세스가 완전히 종료될 때까지 대기 (최대 10초)
            echo "   프로세스 종료 대기 중..."
            for i in {1..10}; do
                sleep 1
                CHECK_PID=""
                if command -v netstat &> /dev/null; then
                     if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
                        CHECK_PID=$(netstat -ano 2>/dev/null | grep ":$port" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
                     else
                        CHECK_PID=$(netstat -tulpn 2>/dev/null | grep ":$port" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
                     fi
                elif command -v lsof &> /dev/null; then
                    CHECK_PID=$(lsof -ti:$port 2>/dev/null || true)
                fi
                
                if [ -z "$CHECK_PID" ] || [ "$CHECK_PID" == "0" ]; then
                    echo "   ✅ 포트 $port 해제 확인 완료"
                    break
                fi
                
                if [ $i -eq 10 ]; then
                    echo "   ❌ 포트 $port 해제 실패 (여전히 사용 중)"
                    # 여기서 exit하지 않고 경고만 출력하거나, 강제로 한 번 더 시도할 수 있음
                fi
            done
        else
            echo "✅ 포트 $port 사용 가능"
        fi
    else
        echo "⚠️  포트 확인 도구를 찾을 수 없습니다 (lsof 또는 netstat 필요)"
    fi
done

# AI Service 시작 (백그라운드)
# 참고: AI Service는 Kafka를 통해 Backend와 통신하므로 별도 프로세스로 실행됩니다.
#       AI 기능을 사용하지 않는다면 건너뛸 수 있습니다.
echo ""
echo "🤖 AI Service 시작 중..."

# Python을 사용하여 경로 계산 (B: 드라이브 에러 방지)
echo "   Python 명령어 확인 중..."
if command -v python3 &> /dev/null; then
    PY_CMD="python3"
    echo "   ✅ python3 발견"
elif command -v python &> /dev/null; then
    PY_CMD="python"
    echo "   ✅ python 발견"
else
    echo "⚠️  Python이 설치되어 있지 않습니다. AI Service를 건너뜁니다."
    PY_CMD=""
fi

AI_SERVICE_PID=""
if [ -n "$PY_CMD" ]; then
    echo "   경로 계산 중..."
    # Python으로 절대 경로 계산 (에러 처리 추가)
    set +e
    SCRIPT_DIR_ABS=$($PY_CMD -c "import os; print(os.path.abspath(r'$SCRIPT_DIR'))" 2>&1)
    PY_EXIT_CODE=$?
    set -e
    if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$SCRIPT_DIR_ABS" ]; then
        echo "❌ 경로 계산 실패: $SCRIPT_DIR_ABS"
        echo "⚠️  AI Service를 건너뜁니다."
    else
        echo "   ✅ 스크립트 디렉토리: $SCRIPT_DIR_ABS"
        set +e
        PARENT_DIR=$($PY_CMD -c "import os; print(os.path.dirname(r'$SCRIPT_DIR_ABS'))" 2>&1)
        PY_EXIT_CODE=$?
        set -e
        if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$PARENT_DIR" ]; then
            echo "❌ 부모 디렉토리 계산 실패: $PARENT_DIR"
            echo "⚠️  AI Service를 건너뜁니다."
        else
            echo "   ✅ 부모 디렉토리: $PARENT_DIR"
            set +e
            AI_SERVICE_DIR=$($PY_CMD -c "import os; print(os.path.join(r'$PARENT_DIR', 'ai-service'))" 2>&1)
            PY_EXIT_CODE=$?
            set -e
            if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$AI_SERVICE_DIR" ]; then
                echo "❌ AI Service 디렉토리 계산 실패: $AI_SERVICE_DIR"
                echo "⚠️  AI Service를 건너뜁니다."
            else
                echo "   ✅ AI Service 경로: $AI_SERVICE_DIR"
                
                if [ -d "$AI_SERVICE_DIR" ]; then
                    echo "   ✅ AI Service 디렉토리 확인 완료"
                    
                    # Python 확인
                    echo "   Python 명령어 확인 중..."
                    PYTHON_CMD=""
                    if command -v python3 &> /dev/null; then
                        PYTHON_CMD="python3"
                    elif command -v python &> /dev/null; then
                        PYTHON_CMD="python"
                    fi
                    
                    if [ -n "$PYTHON_CMD" ]; then
                        echo "   ✅ Python 명령어: $PYTHON_CMD"
                        
                        # 가상 환경 확인 및 생성
                        echo "   가상 환경 확인 중..."
                        VENV_DIR="$AI_SERVICE_DIR/venv"
                        VENV_NEEDED=true
                        USE_VENV=false
                        
                        if [ -d "$VENV_DIR" ]; then
                            # Python 실행 파일 확인
                            if [ -f "$VENV_DIR/Scripts/python.exe" ]; then
                                # Windows venv 확인
                                if [ -f "$VENV_DIR/Scripts/pip.exe" ]; then
                                    USE_VENV=true
                                    VENV_NEEDED=false
                                    echo "   ✅ 가상 환경이 이미 존재합니다."
                                else
                                    echo "   ⚠️  가상 환경이 손상되었습니다 (pip.exe 없음). 재생성합니다..."
                                    rm -rf "$VENV_DIR"
                                fi
                            elif [ -f "$VENV_DIR/bin/python" ]; then
                                # Linux/Mac venv 확인
                                if [ -f "$VENV_DIR/bin/pip" ]; then
                                    USE_VENV=true
                                    VENV_NEEDED=false
                                    echo "   ✅ 가상 환경이 이미 존재합니다."
                                else
                                    echo "   ⚠️  가상 환경이 손상되었습니다 (pip 없음). 재생성합니다..."
                                    rm -rf "$VENV_DIR"
                                fi
                            else
                                echo "   ⚠️  가상 환경이 손상되었습니다 (python 실행 파일 없음). 재생성합니다..."
                                rm -rf "$VENV_DIR"
                            fi
                        fi
                        
                        if [ "$VENV_NEEDED" = true ]; then
                            echo "   📦 AI Service 가상 환경 생성 중..."
                            # 절대 경로로 생성 (B: 드라이브 에러 방지)
                            if $PYTHON_CMD -m venv "$VENV_DIR" 2>&1; then
                                USE_VENV=true
                                echo "   ✅ 가상 환경 생성 완료"
                            else
                                echo "   ⚠️  가상 환경 생성 실패. 시스템 Python을 사용합니다."
                                USE_VENV=false
                            fi
                        fi
                        
                        # Python 실행 파일 결정 (venv Python 직접 사용)
                        if [ "$USE_VENV" = true ]; then
                            if [ -f "$VENV_DIR/Scripts/python.exe" ]; then
                                # Windows: venv Python 직접 사용
                                PYTHON_EXEC="$VENV_DIR/Scripts/python.exe"
                                PIP_EXEC="$VENV_DIR/Scripts/pip.exe"
                                echo "   ✅ 가상 환경 Python 사용: $PYTHON_EXEC"
                            elif [ -f "$VENV_DIR/bin/python" ]; then
                                # Linux/Mac: venv Python 직접 사용
                                PYTHON_EXEC="$VENV_DIR/bin/python"
                                PIP_EXEC="$VENV_DIR/bin/pip"
                                echo "   ✅ 가상 환경 Python 사용: $PYTHON_EXEC"
                            else
                                echo "   ⚠️  가상 환경 Python 실행 파일을 찾을 수 없습니다. 시스템 Python 사용."
                                PYTHON_EXEC="$PYTHON_CMD"
                                PIP_EXEC="pip"
                            fi
                        else
                            # venv 없이 시스템 Python 사용
                            PYTHON_EXEC="$PYTHON_CMD"
                            PIP_EXEC="pip"
                            echo "   ⚠️  가상 환경 없이 시스템 Python을 사용합니다: $PYTHON_EXEC"
                        fi
                        
                        # 의존성 설치 (venv가 있고 .installed 파일이 있으면 건너뛰기)
                        echo "   의존성 확인 중..."
                        requirements_file="$AI_SERVICE_DIR/requirements.txt"
                        if [ "$USE_VENV" = true ]; then
                            installed_file="$VENV_DIR/.installed"
                        else
                            # 시스템 Python 사용 시 .installed 파일 위치 변경
                            installed_file="$AI_SERVICE_DIR/.installed-system"
                        fi
                        
                        # .installed 파일이 있고 FastAPI가 설치되어 있으면 건너뛰기
                        if [ -f "$installed_file" ]; then
                            # FastAPI가 설치되어 있는지 확인
                            if $PYTHON_EXEC -c "import fastapi" 2>/dev/null; then
                                echo "   ✅ 의존성이 이미 설치되어 있습니다."
                            else
                                # .installed 파일이 있지만 FastAPI가 없으면 재설치
                                echo "   ⚠️  .installed 파일이 있지만 FastAPI가 없습니다. 재설치합니다..."
                                rm -f "$installed_file"
                            fi
                        fi
                        
                        # 의존성 설치 (필요한 경우만)
                        if [ ! -f "$installed_file" ]; then
                            echo "   📦 AI Service 의존성 설치 중..."
                            # pip 업그레이드
                            $PIP_EXEC install --upgrade pip > /dev/null 2>&1 || true
                            
                            # 필수 패키지 먼저 설치 (빌드 없이)
                            echo "   필수 패키지 설치 중..."
                            if $PIP_EXEC install fastapi uvicorn kafka-python python-dotenv pymysql > /dev/null 2>&1; then
                                # FastAPI 재확인
                                if $PYTHON_EXEC -c "import fastapi" 2>/dev/null; then
                                    echo "   ✅ FastAPI 설치 확인 완료"
                                    touch "$installed_file"
                                else
                                    echo "   ❌ FastAPI 설치 실패"
                                    echo "   수동 설치: $PIP_EXEC install fastapi uvicorn kafka-python python-dotenv pymysql"
                                    exit 1
                                fi
                            else
                                echo "   ⚠️  필수 패키지 설치 실패, 전체 requirements.txt 시도..."
                                # 전체 설치 시도
                                if $PIP_EXEC install -r "$requirements_file" > /dev/null 2>&1; then
                                    if $PYTHON_EXEC -c "import fastapi" 2>/dev/null; then
                                        echo "   ✅ FastAPI 설치 확인 완료"
                                        touch "$installed_file"
                                    else
                                        echo "   ❌ FastAPI 설치 실패"
                                        exit 1
                                    fi
                                else
                                    echo "   ❌ 의존성 설치 실패"
                                    echo "   수동 설치: $PIP_EXEC install -r $requirements_file"
                                    exit 1
                                fi
                            fi
                        fi
                        
                        # .env 파일 확인
                        if [ ! -f "$AI_SERVICE_DIR/.env" ] && [ -f "$AI_SERVICE_DIR/.env.example" ]; then
                            cp "$AI_SERVICE_DIR/.env.example" "$AI_SERVICE_DIR/.env"
                            echo "   ⚠️  .env 파일이 생성되었습니다. Replicate API 키를 설정해주세요."
                        fi
                        
                        # OS 감지
                        IS_WINDOWS=false
                        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
                            IS_WINDOWS=true
                        fi
                        
                        # Python 스크립트 실행 전 검증 (에러만 확인)
                        echo "   🔍 AI Service 스크립트 검증 중..."
                        set +e
                        VALIDATION_ERROR=$($PYTHON_EXEC -c "import sys; sys.path.insert(0, r'$AI_SERVICE_DIR'); import main" 2>&1)
                        set -e
                        if [ -n "$VALIDATION_ERROR" ]; then
                            echo "   ⚠️  Python 스크립트 검증 중 경고:"
                            echo "$VALIDATION_ERROR" | head -n 10
                            echo "   (계속 진행합니다)"
                        fi
                        
                        # run.sh 스크립트 직접 사용 (작동하는 방식)
                        echo "   📦 AI Service 실행 중..."
                        LOG_FILE="$AI_SERVICE_DIR/ai-service.log"
                        
                        # 기존 로그 파일 백업 (있는 경우)
                        if [ -f "$LOG_FILE" ]; then
                            mv "$LOG_FILE" "${LOG_FILE}.old" 2>/dev/null || true
                        fi
                        
                        # venv Python 직접 사용 (가장 안전하고 신뢰할 수 있는 방법)
                        echo "   📦 AI Service 실행 중 (백그라운드)..."
                        if [ -f "$AI_SERVICE_DIR/venv/Scripts/python.exe" ]; then
                            PYTHON_EXEC_FINAL="$AI_SERVICE_DIR/venv/Scripts/python.exe"
                        elif [ -f "$AI_SERVICE_DIR/venv/bin/python" ]; then
                            PYTHON_EXEC_FINAL="$AI_SERVICE_DIR/venv/bin/python"
                        else
                            PYTHON_EXEC_FINAL="$PYTHON_EXEC"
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

# Replicate API Keys (선택사항)
REPLICATE_IMAGE_API_KEY=
REPLICATE_VIDEO_API_KEY=

# Database 설정
DATABASE_URL=mysql+pymysql://root:bbanana1234@localhost:3308/bbanana?charset=utf8mb4
EOF
                            echo "   ✅ .env 파일 생성 완료"
                        fi
                        
                        # Windows/Linux/Mac 모두 백그라운드로 실행
                        if [ "$IS_WINDOWS" = true ]; then
                            (cd "$AI_SERVICE_DIR" && "$PYTHON_EXEC_FINAL" main.py > "$LOG_FILE" 2>&1) &
                        else
                            (cd "$AI_SERVICE_DIR" && nohup "$PYTHON_EXEC_FINAL" main.py > "$LOG_FILE" 2>&1) &
                        fi
                        AI_SERVICE_PID=$!
                        
                        # PID 확인 (포트 8001 사용 프로세스) - 멀티 플랫폼
                        echo "   PID 확인 중..."
                        sleep 5
                        if command -v lsof &> /dev/null; then
                            # Linux/Mac: lsof 사용
                            PORT_PID=$(lsof -ti:8001 2>/dev/null || true)
                            if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ]; then
                                AI_SERVICE_PID="$PORT_PID"
                            fi
                        elif command -v netstat &> /dev/null; then
                            # Windows: netstat 사용
                            if [ "$IS_WINDOWS" = true ]; then
                                PORT_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
                            else
                                # Linux/Mac: netstat (lsof가 없을 때만)
                                PORT_PID=$(netstat -tulpn 2>/dev/null | grep ":8001" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
                            fi
                            if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ] && [ "$PORT_PID" != "-" ]; then
                                AI_SERVICE_PID="$PORT_PID"
                            fi
                        fi
                        
                        # AI Service 시작 확인 (멀티 플랫폼)
                        echo "   ⏳ AI Service 준비 대기 중..."
                        sleep 3
                        for i in {1..30}; do
                            PORT_CHECKED=false
                            if command -v lsof &> /dev/null; then
                                # Linux/Mac: lsof 사용
                                if lsof -ti:8001 &>/dev/null 2>&1; then
                                    PORT_PID=$(lsof -ti:8001 2>/dev/null | head -n 1)
                                    if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ]; then
                                        AI_SERVICE_PID="$PORT_PID"
                                        echo "   ✅ AI Service 준비 완료 (PID: $AI_SERVICE_PID)"
                                        PORT_CHECKED=true
                                        break
                                    fi
                                fi
                            elif command -v netstat &> /dev/null; then
                                # Windows 또는 lsof가 없는 경우
                                if [ "$IS_WINDOWS" = true ]; then
                                    if netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING &>/dev/null; then
                                        PORT_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
                                        if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ]; then
                                            AI_SERVICE_PID="$PORT_PID"
                                            echo "   ✅ AI Service 준비 완료 (PID: $AI_SERVICE_PID)"
                                            PORT_CHECKED=true
                                            break
                                        fi
                                    fi
                                else
                                    # Linux/Mac: netstat (lsof가 없을 때만)
                                    if netstat -tulpn 2>/dev/null | grep ":8001" | grep LISTEN &>/dev/null; then
                                        PORT_PID=$(netstat -tulpn 2>/dev/null | grep ":8001" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1)
                                        if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ] && [ "$PORT_PID" != "-" ]; then
                                            AI_SERVICE_PID="$PORT_PID"
                                            echo "   ✅ AI Service 준비 완료 (PID: $AI_SERVICE_PID)"
                                            PORT_CHECKED=true
                                            break
                                        fi
                                    fi
                                fi
                            fi
                            if [ $i -eq 30 ]; then
                                echo "   ⚠️  AI Service 시작 확인 실패 (로그 확인: $LOG_FILE)"
                                if [ -f "$LOG_FILE" ] && [ -s "$LOG_FILE" ]; then
                                    echo "   최근 로그:"
                                    tail -n 20 "$LOG_FILE"
                                fi
                            fi
                            sleep 1
                        done || true
                        
                        # AI Service 시작 확인 (PID가 없으면 로그 확인)
                        if [ -z "$AI_SERVICE_PID" ]; then
                            sleep 2
                            # 로그 파일 확인 및 에러 체크
                            if [ -f "$LOG_FILE" ] && [ -s "$LOG_FILE" ]; then
                                # 에러 키워드 확인
                                ERROR_FOUND=false
                                if grep -iE "error|exception|traceback|failed|cannot|import.*error|module.*not.*found" "$LOG_FILE" > /dev/null 2>&1; then
                                    ERROR_FOUND=true
                                fi
                                
                                if [ "$ERROR_FOUND" = true ]; then
                                    echo "   ❌ AI Service 시작 중 에러 발생!"
                                    echo "   ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
                                    echo "   로그 내용 (최근 50줄):"
                                    tail -n 50 "$LOG_FILE"
                                    echo "   ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
                                    echo "   ⚠️  AI Service를 건너뜁니다."
                                    echo "   전체 로그 확인: cat $LOG_FILE"
                                    AI_SERVICE_PID=""
                                fi
                            fi
                        fi
                        
                        if [ -n "$AI_SERVICE_PID" ]; then
                            echo "   ✅ AI Service 시작됨 (PID: $AI_SERVICE_PID)"
                            echo "   로그: $LOG_FILE"
                            echo "   실시간 로그 보기: tail -f $LOG_FILE"
                            echo "   포트: 8001"
                        fi
                    else
                        echo "   ⚠️  Python 명령어를 찾을 수 없습니다."
                    fi
                else
                    echo "   ⚠️  AI Service 디렉토리를 찾을 수 없습니다: $AI_SERVICE_DIR"
                fi
            fi
        fi
    fi
else
    echo "⚠️  Python이 설치되어 있지 않습니다. AI Service를 건너뜁니다."
fi

# 종료 시 AI Service와 Maven 프로세스도 함께 종료하도록 설정
cleanup() {
    echo ""
    echo "🛑 서버 종료 중..."
    
    # Maven 프로세스 종료 (백그라운드로 실행한 경우)
    if [ -n "$MAVEN_PID" ]; then
        echo "   Backend 종료 중 (Maven PID: $MAVEN_PID)..."
        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
            if command -v taskkill &> /dev/null; then
                taskkill //F //T //PID $MAVEN_PID 2>/dev/null || true
            else
                kill $MAVEN_PID 2>/dev/null || kill -9 $MAVEN_PID 2>/dev/null || true
            fi
        else
            kill $MAVEN_PID 2>/dev/null || kill -9 $MAVEN_PID 2>/dev/null || true
        fi
        sleep 1
    fi
    
    # Maven/Java 프로세스 종료 (포트 8080 사용)
    if command -v lsof &> /dev/null; then
        JAVA_PID=$(lsof -ti:8080 2>/dev/null)
        if [ -n "$JAVA_PID" ]; then
            echo "   Backend 종료 중 (포트 8080, PID: $JAVA_PID)..."
            kill $JAVA_PID 2>/dev/null || kill -9 $JAVA_PID 2>/dev/null || true
            sleep 1
        fi
    elif command -v netstat &> /dev/null; then
        # Windows와 Linux/Mac의 netstat 출력 형식이 다름
        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
            # Windows: netstat -ano
            JAVA_PID=$(netstat -ano 2>/dev/null | grep ":8080" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
        else
            # Linux/Mac: netstat -tulpn
            JAVA_PID=$(netstat -tulpn 2>/dev/null | grep ":8080" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
        fi
        if [ -n "$JAVA_PID" ] && [ "$JAVA_PID" != "0" ] && [ "$JAVA_PID" != "-" ]; then
            echo "   Backend 종료 중 (포트 8080, PID: $JAVA_PID)..."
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
    
    # AI Service 종료 (포트 기반으로 확인)
    echo "   AI Service 종료 중..."
    if command -v lsof &> /dev/null; then
        AI_PID=$(lsof -ti:8001 2>/dev/null)
        if [ -n "$AI_PID" ]; then
            echo "   AI Service 종료 중 (포트 8001, PID: $AI_PID)..."
            kill $AI_PID 2>/dev/null || kill -9 $AI_PID 2>/dev/null || true
        fi
    elif command -v netstat &> /dev/null; then
        # Windows와 Linux/Mac의 netstat 출력 형식이 다름
        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
            # Windows: netstat -ano
            AI_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
        else
            # Linux/Mac: netstat -tulpn
            AI_PID=$(netstat -tulpn 2>/dev/null | grep ":8001" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
        fi
        if [ -n "$AI_PID" ] && [ "$AI_PID" != "0" ] && [ "$AI_PID" != "-" ]; then
            echo "   AI Service 종료 중 (포트 8001, PID: $AI_PID)..."
            if command -v taskkill &> /dev/null; then
                taskkill //F //T //PID $AI_PID 2>/dev/null || true
            else
                kill $AI_PID 2>/dev/null || kill -9 $AI_PID 2>/dev/null || true
            fi
        fi
    fi
    
    
    echo "✅ 서버 종료 완료"
    exit 0
}

# 시그널 핸들러 등록 (cleanup 함수가 두 번 호출되지 않도록)
CLEANUP_CALLED=false
cleanup_wrapper() {
    if [ "$CLEANUP_CALLED" = false ]; then
        CLEANUP_CALLED=true
        cleanup
    fi
}

# 시그널 핸들러 등록 (EXIT는 제거하여 수동 호출만 허용)
trap cleanup_wrapper SIGINT SIGTERM

# 개발 프로파일로 실행
echo ""
echo "📦 Backend 개발 프로파일로 애플리케이션 실행 중..."
echo "   프로파일: dev"
echo "   포트: 8080"
echo "   컨텍스트 경로: /api"
echo "   데이터베이스: MariaDB (Docker)"
echo "   메시지 큐: Kafka (Docker)"
if [ -n "$AI_SERVICE_DIR" ]; then
    if [ "$IS_WINDOWS" = true ]; then
        echo "   AI Service: 포트 8001 (별도 터미널 창에서 실행 중)"
    else
        if [ -n "$AI_SERVICE_PID" ]; then
            echo "   AI Service: 포트 8001 (백그라운드 실행 중, 로그: $AI_SERVICE_DIR/ai-service.log)"
        fi
    fi
fi
echo ""
echo "💡 종료하려면 Ctrl+C를 누르세요 (Backend와 AI Service가 함께 종료됩니다)"
if [ -n "$AI_SERVICE_DIR" ]; then
    echo "   AI Service 로그: tail -f $AI_SERVICE_DIR/ai-service.log"
fi
echo ""

# Backend 디렉토리로 이동
cd "$SCRIPT_DIR"
echo "📂 작업 디렉토리: $(pwd)"

# Spring Boot 실행
echo "🚀 Spring Boot 애플리케이션 시작 중..."

# Maven을 포그라운드로 실행하되, 시그널 처리를 개선
# Windows에서는 시그널이 제대로 전달되지 않을 수 있으므로, 
# 백그라운드로 실행하고 wait로 대기
if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
    # Windows: 백그라운드로 실행하고 PID 저장
    mvn org.springframework.boot:spring-boot-maven-plugin:run -Dspring-boot.run.profiles=dev &
    MAVEN_PID=$!
    echo "   Maven 프로세스 시작됨 (PID: $MAVEN_PID)"
    
    # 프로세스가 종료될 때까지 대기 (Ctrl+C를 받을 수 있도록)
    wait $MAVEN_PID 2>/dev/null || true
    EXIT_CODE=$?
else
    # Linux/Mac: 포그라운드로 실행 (시그널이 제대로 전달됨)
    mvn org.springframework.boot:spring-boot-maven-plugin:run -Dspring-boot.run.profiles=dev
    EXIT_CODE=$?
fi

# Maven 종료 시 cleanup 실행
if [ $EXIT_CODE -eq 130 ] || [ $EXIT_CODE -eq 143 ] || [ $EXIT_CODE -eq 0 ]; then
    # 130: SIGINT (Ctrl+C), 143: SIGTERM, 0: 정상 종료
    cleanup_wrapper
fi

