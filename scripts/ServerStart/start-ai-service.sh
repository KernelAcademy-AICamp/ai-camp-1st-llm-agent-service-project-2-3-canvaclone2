#!/bin/bash

# AI Service 시작 스크립트 (백그라운드)

echo "🤖 AI Service 시작 중..."

# 프로젝트 루트 디렉토리 (Python으로 경로 계산 - B: 드라이브 에러 방지)
# 스크립트가 scripts/ServerStart/에 있으므로 1단계 위로 올라가야 함
if command -v python3 &> /dev/null; then
    PY_CMD="python3"
elif command -v python &> /dev/null; then
    PY_CMD="python"
else
    echo "❌ Python이 필요합니다 (경로 계산용)"
    exit 1
fi

SCRIPT_DIR_ABS=$($PY_CMD -c "import os; print(os.path.abspath(r'$(dirname "${BASH_SOURCE[0]}")'))")
PROJECT_ROOT=$($PY_CMD -c "import os; print(os.path.dirname(r'$SCRIPT_DIR_ABS'))")
AI_SERVICE_DIR=$($PY_CMD -c "import os; print(os.path.join(r'$PROJECT_ROOT', 'ai-service'))")

if [ ! -d "$AI_SERVICE_DIR" ]; then
    echo "❌ AI Service 디렉토리를 찾을 수 없습니다: $AI_SERVICE_DIR"
    exit 1
fi

cd "$AI_SERVICE_DIR"

# Python 확인 (Windows 호환성: python3 또는 python)
PYTHON_CMD=""
if command -v python3 &> /dev/null; then
    PYTHON_CMD="python3"
elif command -v python &> /dev/null; then
    PYTHON_CMD="python"
fi

if [ -z "$PYTHON_CMD" ]; then
    echo "❌ Python 3가 설치되어 있지 않습니다."
    echo "   Python 3.8 이상을 설치해주세요."
    exit 1
fi

echo "✅ Python 명령어: $PYTHON_CMD"

# 포트 8001이 이미 사용 중인지 확인
echo "🔍 포트 8001 확인 중..."
if command -v lsof &> /dev/null; then
    PID=$(lsof -ti:8001 2>/dev/null)
    if [ -n "$PID" ]; then
        echo "⚠️  포트 8001 사용 중인 프로세스 발견 (PID: $PID)"
        echo "   프로세스 종료 중..."
        kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        sleep 1
        if lsof -ti:8001 &>/dev/null; then
            kill -9 $PID 2>/dev/null
        fi
        echo "✅ 포트 8001 해제 완료"
    fi
elif command -v netstat &> /dev/null; then
    PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
    if [ -n "$PID" ] && [ "$PID" != "0" ]; then
        echo "⚠️  포트 8001 사용 중인 프로세스 발견 (PID: $PID)"
        if command -v taskkill &> /dev/null; then
            taskkill /F /PID $PID 2>/dev/null
        else
            kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        fi
        sleep 1
        echo "✅ 포트 8001 해제 완료"
    fi
fi

# 가상 환경 확인 및 생성 (없으면 생성, 손상되었으면 재생성)
VENV_NEEDED=true
if [ -d "venv" ]; then
    # 가상 환경이 존재하는지 확인
    if [ -f "venv/Scripts/python.exe" ] || [ -f "venv/bin/python" ]; then
        VENV_NEEDED=false
        echo "✅ 가상 환경이 이미 존재합니다."
    else
        echo "⚠️  가상 환경이 손상되었습니다. 재생성합니다..."
        rm -rf venv
    fi
fi

if [ "$VENV_NEEDED" = true ]; then
    echo "📦 AI Service 가상 환경 생성 중..."
    echo "   Python 명령어: $PYTHON_CMD"
    echo "   작업 디렉토리: $(pwd)"
    
    # 가상 환경 생성 시도
    VENV_CREATED=false
    if $PYTHON_CMD -m venv venv 2>&1; then
        VENV_CREATED=true
    else
        # python3가 실패한 경우 python으로 재시도
        if [ "$PYTHON_CMD" = "python3" ] && command -v python &> /dev/null; then
            echo "⚠️  python3로 가상 환경 생성 실패, python으로 재시도..."
            PYTHON_CMD="python"
            if python -m venv venv 2>&1; then
                VENV_CREATED=true
                echo "✅ python 명령어로 가상 환경 생성 성공"
            fi
        fi
    fi
    
    if [ "$VENV_CREATED" = false ]; then
        echo "❌ 가상 환경 생성 실패"
        echo "   시도한 Python 명령어: $PYTHON_CMD"
        if command -v python &> /dev/null; then
            echo "   python 버전: $(python --version 2>&1)"
        fi
        if command -v python3 &> /dev/null; then
            echo "   python3 버전: $(python3 --version 2>&1)"
        fi
        echo ""
        echo "해결 방법:"
        echo "   1. Python이 올바르게 설치되어 있는지 확인하세요"
        echo "   2. 수동으로 가상 환경 생성: cd ai-service && python -m venv venv"
        echo "   3. Python 설치 확인: python --version 또는 python3 --version"
        exit 1
    fi
    
    # 가상 환경 생성 확인
    if [ ! -d "venv" ]; then
        echo "❌ 가상 환경 디렉토리가 생성되지 않았습니다"
        exit 1
    fi
    
    echo "✅ 가상 환경 생성 완료"
fi

# 가상 환경 활성화 및 Python 실행 파일 결정 (크로스 플랫폼)
if [ -f "venv/Scripts/python.exe" ]; then
    # Windows 가상 환경
    PYTHON_EXEC="venv/Scripts/python.exe"
    PIP_EXEC="venv/Scripts/pip.exe"
    source venv/Scripts/activate 2>/dev/null || true
elif [ -f "venv/bin/python" ]; then
    # Linux/Mac 가상 환경
    PYTHON_EXEC="venv/bin/python"
    PIP_EXEC="venv/bin/pip"
    source venv/bin/activate 2>/dev/null || true
else
    # 가상 환경이 생성되었지만 실행 파일을 찾을 수 없는 경우
    echo "⚠️  가상 환경 실행 파일을 찾을 수 없습니다. 재생성합니다..."
    rm -rf venv
    $PYTHON_CMD -m venv venv
    if [ -f "venv/Scripts/python.exe" ]; then
        PYTHON_EXEC="venv/Scripts/python.exe"
        PIP_EXEC="venv/Scripts/pip.exe"
    elif [ -f "venv/bin/python" ]; then
        PYTHON_EXEC="venv/bin/python"
        PIP_EXEC="venv/bin/pip"
    else
        echo "❌ 가상 환경 생성 후에도 실행 파일을 찾을 수 없습니다."
        PYTHON_EXEC="$PYTHON_CMD"
        PIP_EXEC="pip"
    fi
fi

# 의존성 설치 (venv가 있고 .installed 파일이 있으면 건너뛰기)
if [ -d "venv" ] && [ ! -f "venv/.installed" ]; then
    # FastAPI가 이미 설치되어 있는지 확인
    if [ -f "$PYTHON_EXEC" ] && $PYTHON_EXEC -c "import fastapi" 2>/dev/null; then
        echo "✅ 의존성이 이미 설치되어 있습니다."
        touch venv/.installed
    else
        echo "📦 AI Service 의존성 설치 중..."
        $PIP_EXEC install --upgrade pip > /dev/null 2>&1
        $PIP_EXEC install -r requirements.txt > /dev/null 2>&1
        touch venv/.installed
    fi
fi

# .env 파일 확인
if [ ! -f ".env" ] && [ -f ".env.example" ]; then
    cp .env.example .env
    echo "⚠️  .env 파일이 생성되었습니다. Replicate API 키를 설정해주세요."
fi

# OS 감지 (크로스 플랫폼)
IS_WINDOWS=false
if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
    IS_WINDOWS=true
fi

# 백그라운드로 실행 (크로스 플랫폼)
echo "📦 AI Service 실행 중 (백그라운드)..."
if [ "$IS_WINDOWS" = true ]; then
    # Windows: start 명령어 사용
    if command -v start &> /dev/null; then
        start /B "" "$PYTHON_EXEC" main.py > ai-service.log 2>&1
    else
        # Git Bash에서 start가 없는 경우
        "$PYTHON_EXEC" main.py > ai-service.log 2>&1 &
        AI_SERVICE_PID=$!
    fi
    sleep 3
    # PID 찾기 (포트 8001을 사용하는 프로세스)
    if command -v netstat &> /dev/null; then
        AI_SERVICE_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
    fi
else
    # Linux/Mac: nohup 사용
    nohup "$PYTHON_EXEC" main.py > ai-service.log 2>&1 &
    AI_SERVICE_PID=$!
fi

echo "✅ AI Service 시작됨 (PID: $AI_SERVICE_PID)"
echo "   로그: $AI_SERVICE_DIR/ai-service.log"
echo "   실시간 로그 보기: tail -f $AI_SERVICE_DIR/ai-service.log"
echo "   포트: 8001"

# AI Service가 시작될 때까지 대기
echo "⏳ AI Service 준비 대기 중..."
for i in {1..30}; do
    if command -v lsof &> /dev/null; then
        if lsof -ti:8001 &>/dev/null; then
            echo "✅ AI Service 준비 완료"
            exit 0
        fi
    elif command -v netstat &> /dev/null; then
        if netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING &>/dev/null; then
            echo "✅ AI Service 준비 완료"
            exit 0
        fi
    fi
    if [ $i -eq 30 ]; then
        echo "⚠️  AI Service 시작 확인 실패"
        echo "   로그 확인: tail -f $AI_SERVICE_DIR/ai-service.log"
        echo "   PID: $AI_SERVICE_PID (프로세스가 실행 중인지 확인해주세요)"
        exit 1
    fi
    sleep 1
done

