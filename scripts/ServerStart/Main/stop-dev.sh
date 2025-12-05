#!/bin/bash

# BBANANA 클론 개발 서버 중지 스크립트
# 사용법: ./stop-dev.sh

echo "🛑 BBANANA 클론 개발 서버 중지..."
echo ""

# 색상 정의
GREEN='\033[0;32m'
RED='\033[0;31m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# 포트 해제 함수 (start-dev.sh와 동일한 로직)
kill_port() {
    local PORT=$1
    local KILLED=false
    
    # Windows 환경 확인
    if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
        # Windows: netstat와 taskkill 사용
        if command -v netstat &> /dev/null && command -v taskkill &> /dev/null; then
            # netstat -ano로 포트 사용 중인 모든 PID 찾기
            PIDS=$(netstat -ano 2>/dev/null | grep -E ":$PORT[[:space:]]" | grep LISTENING | awk '{print $NF}' | sed 's/\r$//' | sort -u | grep -E '^[0-9]+$')
            
            if [ -n "$PIDS" ]; then
                for PID in $PIDS; do
                    # PID 유효성 검사 (공백 제거)
                    PID=$(echo "$PID" | tr -d '[:space:]')
                    if [ -n "$PID" ] && [ "$PID" != "0" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                        echo "⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID) - 종료 중..."
                        
                        # Windows에서 taskkill 사용 (강제 종료, 자식 프로세스 포함)
                        taskkill //F //T //PID "$PID" > /dev/null 2>&1
                        TASKKILL_EXIT=$?
                        
                        # exit code 0: 성공, 128: 프로세스가 이미 종료됨
                        if [ $TASKKILL_EXIT -eq 0 ] || [ $TASKKILL_EXIT -eq 128 ]; then
                            KILLED=true
                            echo "    ✓ PID $PID 종료 완료"
                        else
                            # //가 안 되면 /로 재시도 (한 번만)
                            taskkill /F /T /PID "$PID" > /dev/null 2>&1
                            if [ $? -eq 0 ] || [ $? -eq 128 ]; then
                                KILLED=true
                                echo "    ✓ PID $PID 종료 완료"
                            fi
                        fi
                    fi
                done
                
                # 종료 확인 (최대 2초 대기)
                if [ "$KILLED" = true ]; then
                    sleep 1
                    # 포트가 여전히 사용 중인지 확인
                    REMAINING_PIDS=$(netstat -ano 2>/dev/null | grep -E ":$PORT[[:space:]]" | grep LISTENING | awk '{print $NF}' | sed 's/\r$//' | sort -u | grep -E '^[0-9]+$')
                    if [ -n "$REMAINING_PIDS" ]; then
                        # 남은 프로세스가 있으면 한 번 더 시도
                        for PID in $REMAINING_PIDS; do
                            PID=$(echo "$PID" | tr -d '[:space:]')
                            if [ -n "$PID" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                                taskkill //F //T //PID "$PID" > /dev/null 2>&1 || taskkill /F /T /PID "$PID" > /dev/null 2>&1 || true
                            fi
                        done
                        sleep 1
                    fi
                fi
            fi
        fi
    else
        # Linux/Mac: lsof 사용
        if command -v lsof &> /dev/null; then
            PIDS=$(lsof -ti:$PORT 2>/dev/null)
            if [ -n "$PIDS" ]; then
                for PID in $PIDS; do
                    if [ -n "$PID" ] && [ "$PID" != "0" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                        echo "⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID) - 종료 중..."
                        # 먼저 정상 종료 시도, 실패하면 강제 종료
                        kill "$PID" 2>/dev/null && KILLED=true || kill -9 "$PID" 2>/dev/null && KILLED=true || true
                        if [ "$KILLED" = true ]; then
                            echo "    ✓ PID $PID 종료 완료"
                        fi
                    fi
                done
                
                # 종료 확인 (최대 2초 대기)
                if [ "$KILLED" = true ]; then
                    sleep 1
                    # 포트가 여전히 사용 중인지 확인
                    REMAINING_PIDS=$(lsof -ti:$PORT 2>/dev/null)
                    if [ -n "$REMAINING_PIDS" ]; then
                        # 남은 프로세스가 있으면 강제 종료 한 번 더 시도
                        for PID in $REMAINING_PIDS; do
                            if [ -n "$PID" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                                kill -9 "$PID" 2>/dev/null || true
                            fi
                        done
                        sleep 1
                    fi
                fi
            fi
        elif command -v netstat &> /dev/null; then
            # Linux netstat 사용 (lsof가 없는 경우)
            PIDS=$(netstat -tlnp 2>/dev/null | grep ":$PORT " | awk '{print $7}' | cut -d'/' -f1 | grep -E '^[0-9]+$' | sort -u)
            if [ -n "$PIDS" ]; then
                for PID in $PIDS; do
                    if [ -n "$PID" ] && [ "$PID" != "0" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                        echo "⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID) - 종료 중..."
                        kill "$PID" 2>/dev/null && KILLED=true || kill -9 "$PID" 2>/dev/null && KILLED=true || true
                        if [ "$KILLED" = true ]; then
                            echo "    ✓ PID $PID 종료 완료"
                        fi
                    fi
                done
                
                # 종료 확인 (최대 2초 대기)
                if [ "$KILLED" = true ]; then
                    sleep 1
                    REMAINING_PIDS=$(netstat -tlnp 2>/dev/null | grep ":$PORT " | awk '{print $7}' | cut -d'/' -f1 | grep -E '^[0-9]+$' | sort -u)
                    if [ -n "$REMAINING_PIDS" ]; then
                        for PID in $REMAINING_PIDS; do
                            if [ -n "$PID" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                                kill -9 "$PID" 2>/dev/null || true
                            fi
                        done
                        sleep 1
                    fi
                fi
            fi
        fi
    fi
    
    if [ "$KILLED" = true ]; then
        return 0
    else
        return 1
    fi
}

# 프로젝트 루트 (스크립트가 scripts/ServerStart/Main/에 있으므로 3단계 위로)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"

# 종료된 서버 카운터
STOPPED_COUNT=0

# 포트 기반으로 프로세스 확인 및 종료 (start-dev.sh와 동일한 포트 범위)
echo -e "${BLUE}포트 기반 프로세스 확인 중...${NC}"
echo ""

# AI 서비스 포트 범위: 8000-8006 (7개)
echo -e "${YELLOW}📌 AI 서비스 포트 범위 확인 (8000-8006)...${NC}"
KILLED_COUNT=0
for PORT in 8000 8001 8002 8003 8004 8005 8006; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo -e "${GREEN}  ✅ AI 서비스 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)${NC}"
    STOPPED_COUNT=$((STOPPED_COUNT + KILLED_COUNT))
else
    echo -e "${BLUE}  ℹ️  AI 서비스 포트 범위 사용 중인 프로세스 없음${NC}"
fi
echo ""

# 백엔드 포트 범위: 8080-8084 (5개)
echo -e "${YELLOW}📌 백엔드 포트 범위 확인 (8080-8084)...${NC}"
KILLED_COUNT=0
for PORT in 8080 8081 8082 8083 8084; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo -e "${GREEN}  ✅ 백엔드 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)${NC}"
    STOPPED_COUNT=$((STOPPED_COUNT + KILLED_COUNT))
else
    echo -e "${BLUE}  ℹ️  백엔드 포트 범위 사용 중인 프로세스 없음${NC}"
fi
echo ""

# 프론트엔드 포트 범위: 5173-5177 (5개)
echo -e "${YELLOW}📌 프론트엔드 포트 범위 확인 (5173-5177)...${NC}"
KILLED_COUNT=0
for PORT in 5173 5174 5175 5176 5177; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo -e "${GREEN}  ✅ 프론트엔드 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)${NC}"
    STOPPED_COUNT=$((STOPPED_COUNT + KILLED_COUNT))
else
    echo -e "${BLUE}  ℹ️  프론트엔드 포트 범위 사용 중인 프로세스 없음${NC}"
fi
echo ""

# PID 파일 정리 (있으면 삭제)
echo ""
echo -e "${BLUE}PID 파일 정리 중...${NC}"
[ -f "$PROJECT_ROOT/.backend.pid" ] && rm "$PROJECT_ROOT/.backend.pid" && echo -e "${GREEN}  ✓ .backend.pid 삭제${NC}"
[ -f "$PROJECT_ROOT/.ai-service.pid" ] && rm "$PROJECT_ROOT/.ai-service.pid" && echo -e "${GREEN}  ✓ .ai-service.pid 삭제${NC}"
[ -f "$PROJECT_ROOT/.frontend.pid" ] && rm "$PROJECT_ROOT/.frontend.pid" && echo -e "${GREEN}  ✓ .frontend.pid 삭제${NC}"

echo ""
echo -e "${GREEN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
if [ $STOPPED_COUNT -gt 0 ]; then
    echo -e "${GREEN}✓ 총 $STOPPED_COUNT 개의 프로세스가 종료되었습니다${NC}"
else
    echo -e "${BLUE}ℹ 실행 중인 서버가 없습니다${NC}"
fi
echo -e "${GREEN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
echo ""
