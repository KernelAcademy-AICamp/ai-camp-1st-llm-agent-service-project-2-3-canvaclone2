#!/bin/bash

# FastAPI AI Service 실행 스크립트

# set -e 제거 (에러 발생 시 즉시 종료 방지)

echo "🚀 BBANANA AI Service 시작 중..."

# 프로젝트 디렉토리로 이동 (절대 경로 계산)
SCRIPT_DIR_ABS="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR_ABS"

# Python 명령어 확인 (python3 또는 python)
PYTHON_CMD=""
if command -v python3 &> /dev/null; then
    PYTHON_CMD="python3"
elif command -v python &> /dev/null; then
    PYTHON_CMD="python"
else
    echo "❌ Python이 설치되어 있지 않습니다."
    echo "   Python 3.8 이상을 설치해주세요."
    exit 1
fi

echo "✅ Python 버전: $($PYTHON_CMD --version 2>&1)"

# 의존성 확인
if [ ! -f "requirements.txt" ]; then
    echo "❌ requirements.txt 파일을 찾을 수 없습니다."
    exit 1
fi

# 가상 환경 확인 및 생성
if [ ! -d "venv" ]; then
    echo "📦 가상 환경 생성 중..."
    
    # 절대 경로로 생성 시도 (B: 드라이브 에러 방지)
    VENV_CREATED=false
    if $PYTHON_CMD -m venv "$SCRIPT_DIR_ABS/venv" 2>&1; then
        VENV_CREATED=true
    elif $PYTHON_CMD -m venv venv 2>&1; then
        # 절대 경로 실패 시 상대 경로로 시도
        VENV_CREATED=true
        echo "⚠️  절대 경로 생성 실패, 상대 경로로 생성됨"
    fi
    
    if [ "$VENV_CREATED" = false ]; then
        echo "❌ 가상 환경 생성 실패"
        echo "   에러 상세: $PYTHON_CMD -m venv venv"
        exit 1
    fi
fi

# 가상 환경 Python 경로 확인 및 설정
VENV_PYTHON=""
if [ -f "venv/Scripts/python.exe" ]; then
    # Windows
    VENV_PYTHON="./venv/Scripts/python.exe"
    echo "🔧 가상 환경 활성화 중 (Windows)..."
    source venv/Scripts/activate 2>/dev/null || true
elif [ -f "venv/bin/python" ]; then
    # Linux/Mac
    VENV_PYTHON="./venv/bin/python"
    echo "🔧 가상 환경 활성화 중 (Linux/Mac)..."
    source venv/bin/activate 2>/dev/null || true
fi

# venv Python이 있으면 사용, 없으면 시스템 Python 사용
if [ -n "$VENV_PYTHON" ] && [ -f "$VENV_PYTHON" ]; then
    PYTHON_CMD="$VENV_PYTHON"
    echo "✅ 가상 환경 Python 사용: $PYTHON_CMD"
else
    echo "⚠️  가상 환경 Python을 찾을 수 없습니다. 시스템 Python 사용: $PYTHON_CMD"
fi

# 의존성 설치
if [ ! -f "venv/.installed" ]; then
    echo "📦 의존성 설치 중..."
    pip install --upgrade pip
    pip install -r requirements.txt
    touch venv/.installed
fi

# .env 파일 확인
if [ ! -f ".env" ]; then
    echo "⚠️  .env 파일이 없습니다."
    if [ -f ".env.example" ]; then
        echo "   .env.example을 복사하여 .env 파일을 생성합니다..."
        cp .env.example .env
        echo "   .env 파일을 편집하여 Replicate API 키를 설정해주세요."
    else
        echo "❌ .env.example 파일도 없습니다."
        exit 1
    fi
fi

# Kafka 연결 확인
echo ""
echo "🔍 Kafka 연결 확인 중..."
if ! nc -z localhost 9094 2>/dev/null; then
    echo "⚠️  Kafka가 실행 중이지 않습니다."
    echo "   다음 명령으로 시작하세요: cd ../Docker && ./docker-start.sh dev"
    
    # SKIP_KAFKA_CHECK 환경 변수가 설정되어 있으면 경고만 하고 계속 진행
    if [ -n "$SKIP_KAFKA_CHECK" ] && [ "$SKIP_KAFKA_CHECK" = "1" ]; then
        echo "   (SKIP_KAFKA_CHECK=1이 설정되어 있어 경고만 표시하고 계속 진행합니다)"
    else
        # 대화형 모드에서만 사용자 입력 요청
        if [ -t 0 ]; then
            read -p "계속하시겠습니까? (y/N): " -n 1 -r
            echo
            if [[ ! $REPLY =~ ^[Yy]$ ]]; then
                exit 1
            fi
        else
            # 비대화형 모드(백그라운드 실행)에서는 경고만 하고 계속 진행
            echo "   (비대화형 모드: 경고만 표시하고 계속 진행합니다)"
        fi
    fi
fi

# MariaDB 연결 확인 (선택사항)
if command -v mysql &> /dev/null; then
    echo "📊 데이터베이스 연결 확인 중..."
    # MariaDB 연결 테스트는 선택사항이므로 실패해도 계속 진행
fi

# 포트 8001 해제
echo ""
echo "🔍 포트 8001 확인 중..."
if command -v lsof &> /dev/null; then
    PID=$(lsof -ti:8001 2>/dev/null)
    if [ -n "$PID" ]; then
        echo "⚠️  포트 8001 사용 중인 프로세스 발견 (PID: $PID)"
        echo "   프로세스 종료 중..."
        kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        sleep 2
        if lsof -ti:8001 &>/dev/null; then
            kill -9 $PID 2>/dev/null
        fi
        echo "✅ 포트 8001 해제 완료"
    else
        echo "✅ 포트 8001 사용 가능"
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
        sleep 2
        echo "✅ 포트 8001 해제 완료"
    else
        echo "✅ 포트 8001 사용 가능"
    fi
fi

echo ""
echo "✅ 환경 확인 완료"
echo "   Python 버전: $($PYTHON_CMD --version 2>&1)"
echo "   포트: 8001"
echo ""

# FastAPI 서비스 실행
echo "📦 FastAPI AI Service 실행 중..."
echo "   작업 디렉토리: $(pwd)"
echo "   Python 실행 파일: $PYTHON_CMD"
echo "   Python 버전: $($PYTHON_CMD --version 2>&1)"
echo ""

# venv의 Python이 존재하는지 확인
if [ ! -f "$PYTHON_CMD" ] && [ ! -x "$PYTHON_CMD" ]; then
    # 상대 경로로 시도
    if [ -f "venv/Scripts/python.exe" ]; then
        PYTHON_CMD="./venv/Scripts/python.exe"
    elif [ -f "venv/bin/python" ]; then
        PYTHON_CMD="./venv/bin/python"
    fi
fi

# 에러 발생 시 상세 정보 출력하도록 실행
echo "실행 명령: $PYTHON_CMD main.py"
$PYTHON_CMD main.py

