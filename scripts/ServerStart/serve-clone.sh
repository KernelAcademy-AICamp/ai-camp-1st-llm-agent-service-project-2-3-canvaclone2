#!/bin/bash

# 클론한 바나나사이트 실행 스크립트
# Windows/Mac/Linux 호환

set -e

PORT=8000
CLONE_DIR="frontend/클론데이타/바나나사이트"

# 색상 정의
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

echo "🚀 클론한 바나나사이트 서버 시작 중..."
echo ""

# 프로젝트 루트 디렉토리 계산 (스크립트가 scripts/ServerStart/에 있으므로 1단계 위로)
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

# Python을 사용하여 경로 계산 (B: 드라이브 에러 방지)
if command -v python3 &> /dev/null; then
    PY_CMD="python3"
elif command -v python &> /dev/null; then
    PY_CMD="python"
else
    echo -e "${RED}❌ Python이 필요합니다 (경로 계산용)${NC}"
    exit 1
fi

# 클론 디렉토리 경로 계산
set +e
CLONE_DIR_ABS=$($PY_CMD -c "import os; print(os.path.join(os.path.abspath(r'$PROJECT_ROOT'), r'$CLONE_DIR'))" 2>&1)
PY_EXIT_CODE=$?
set -e

if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$CLONE_DIR_ABS" ]; then
    # Python 실패 시 bash로 fallback
    CLONE_DIR_ABS="$PROJECT_ROOT/$CLONE_DIR"
fi

# 클론 디렉토리 확인
if [ ! -d "$CLONE_DIR_ABS" ]; then
    echo -e "${RED}❌ 클론 디렉토리를 찾을 수 없습니다: $CLONE_DIR_ABS${NC}"
    exit 1
fi

echo -e "${GREEN}✓ 클론 디렉토리: $CLONE_DIR_ABS${NC}"

# 포트 해제
echo ""
echo "🔍 포트 $PORT 확인 중..."

# OS 감지
IS_WINDOWS=false
if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
    IS_WINDOWS=true
fi

# 포트 사용 중인 프로세스 찾기 및 종료
PORT_IN_USE=false
PID=""

if command -v lsof &> /dev/null; then
    # Linux/Mac: lsof 사용
    PID=$(lsof -ti:$PORT 2>/dev/null || true)
    if [ -n "$PID" ] && [ "$PID" != "0" ]; then
        PORT_IN_USE=true
    fi
elif command -v netstat &> /dev/null; then
    # Windows 또는 lsof가 없는 경우
    if [ "$IS_WINDOWS" = true ]; then
        PID=$(netstat -ano 2>/dev/null | grep ":$PORT" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
    else
        PID=$(netstat -tulpn 2>/dev/null | grep ":$PORT" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
    fi
    
    if [ -n "$PID" ] && [ "$PID" != "0" ] && [ "$PID" != "-" ]; then
        PORT_IN_USE=true
    fi
fi

if [ "$PORT_IN_USE" = true ] && [ -n "$PID" ]; then
    echo -e "${YELLOW}⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID)${NC}"
    echo "   프로세스 종료 중..."
    
    if [ "$IS_WINDOWS" = true ]; then
        if command -v taskkill &> /dev/null; then
            taskkill /F /PID $PID 2>/dev/null || true
        else
            kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null || true
        fi
    else
        kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null || true
    fi
    
    # 프로세스가 완전히 종료될 때까지 대기
    sleep 2
    
    # 다시 확인
    PORT_STILL_IN_USE=false
    if command -v lsof &> /dev/null; then
        NEW_PID=$(lsof -ti:$PORT 2>/dev/null || true)
        if [ -n "$NEW_PID" ] && [ "$NEW_PID" != "0" ]; then
            PORT_STILL_IN_USE=true
        fi
    elif command -v netstat &> /dev/null; then
        if [ "$IS_WINDOWS" = true ]; then
            NEW_PID=$(netstat -ano 2>/dev/null | grep ":$PORT" | grep LISTENING | awk '{print $NF}' | head -n 1 || true)
        else
            NEW_PID=$(netstat -tulpn 2>/dev/null | grep ":$PORT" | grep LISTEN | awk '{print $7}' | cut -d'/' -f1 | head -n 1 || true)
        fi
        
        if [ -n "$NEW_PID" ] && [ "$NEW_PID" != "0" ] && [ "$NEW_PID" != "-" ]; then
            PORT_STILL_IN_USE=true
        fi
    fi
    
    if [ "$PORT_STILL_IN_USE" = true ]; then
        echo -e "${YELLOW}⚠️  강제 종료 시도 중...${NC}"
        if [ "$IS_WINDOWS" = true ]; then
            if command -v taskkill &> /dev/null; then
                taskkill /F /PID $PID 2>/dev/null || true
            fi
        else
            kill -9 $PID 2>/dev/null || true
        fi
        sleep 1
    fi
    
    echo -e "${GREEN}✅ 포트 $PORT 해제 완료${NC}"
else
    echo -e "${GREEN}✅ 포트 $PORT 사용 가능${NC}"
fi

# Python HTTP 서버 실행
echo ""
echo "📦 클론 사이트 서버 시작 중..."
echo "   포트: $PORT"
echo "   디렉토리: $CLONE_DIR_ABS"
echo "   URL: http://localhost:$PORT"
echo ""

# Python 버전 확인
PYTHON_VERSION=$($PY_CMD --version 2>&1 | head -n 1)
echo -e "${GREEN}✓ Python: $PYTHON_VERSION${NC}"

# 프로젝트 루트로 이동
cd "$PROJECT_ROOT"

# Python HTTP 서버 실행
# Python 3의 경우 http.server 사용
if $PY_CMD -c "import http.server" 2>/dev/null; then
    echo "   Python 3 http.server 사용"
    $PY_CMD -m http.server $PORT --directory "$CLONE_DIR_ABS" --bind 0.0.0.0
else
    echo -e "${RED}❌ Python http.server 모듈을 사용할 수 없습니다${NC}"
    exit 1
fi

