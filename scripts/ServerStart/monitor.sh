#!/bin/bash

# BBANANA 프로젝트 서버 모니터링 스크립트
# 실시간으로 실행 중인 서버들의 상태를 보여줍니다

# 터미널 1: 프로젝트 모니터링
#cd scripts && ./monitor.sh --watch

# 터미널 2: 시스템 모니터링 ( 옵션 )
#btop

# 터미널 3: 서버 실행
#cd backend && ./run-dev.sh

# 색상 정의
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

# 프로젝트 루트 디렉토리 (스크립트가 scripts/ServerStart/에 있으므로 1단계 위로)
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# 포트별 서버 정보 함수
get_server_name() {
    case $1 in
        8080) echo "Backend (Spring Boot)" ;;
        5173) echo "Frontend (Vite)" ;;
        8001) echo "AI Service (FastAPI)" ;;
        3306) echo "MariaDB" ;;
        9092) echo "Kafka" ;;
        2181) echo "Zookeeper" ;;
        *) echo "Unknown" ;;
    esac
}

# 프로세스 확인 함수
check_port() {
    local port=$1
    local server_name=$2
    
    if command -v lsof &> /dev/null; then
        local pid=$(lsof -ti:$port 2>/dev/null)
        if [ -n "$pid" ]; then
            local cmd=$(ps -p $pid -o comm= 2>/dev/null | head -n 1)
            local cpu=$(ps -p $pid -o %cpu= 2>/dev/null | tr -d ' ')
            local mem=$(ps -p $pid -o %mem= 2>/dev/null | tr -d ' ')
            echo -e "${GREEN}✓${NC} $server_name"
            echo "    PID: $pid | CPU: ${cpu}% | MEM: ${mem}% | Port: $port"
            return 0
        fi
    elif command -v netstat &> /dev/null; then
        local pid=$(netstat -ano 2>/dev/null | grep ":$port" | grep LISTENING | awk '{print $NF}' | head -n 1)
        if [ -n "$pid" ] && [ "$pid" != "0" ]; then
            local cmd=$(tasklist /FI "PID eq $pid" 2>/dev/null | tail -n 1 | awk '{print $1}')
            echo -e "${GREEN}✓${NC} $server_name"
            echo "    PID: $pid | Port: $port"
            return 0
        fi
    fi
    
    echo -e "${RED}✗${NC} $server_name (포트 $port 사용 안 함)"
    return 1
}

# Docker 컨테이너 확인
check_docker() {
    local container_name=$1
    local server_name=$2
    local silent=${3:-false}  # 세 번째 인자가 true면 실행 안 함일 때 출력 안 함
    
    if command -v docker &> /dev/null; then
        if docker ps --format "{{.Names}}" 2>/dev/null | grep -q "^${container_name}$"; then
            local status=$(docker ps --filter "name=${container_name}" --format "{{.Status}}" 2>/dev/null)
            echo -e "${GREEN}✓${NC} $server_name (Docker)"
            echo "    Container: $container_name | Status: $status"
            return 0
        fi
    fi
    
    # silent 모드가 아니면 에러 메시지 출력
    if [ "$silent" != "true" ]; then
        echo -e "${RED}✗${NC} $server_name (Docker 컨테이너 실행 안 함)"
    fi
    return 1
}

# 헬스 체크 함수
health_check() {
    local url=$1
    local name=$2
    
    if command -v curl &> /dev/null; then
        local response=$(curl -s -o /dev/null -w "%{http_code}" --max-time 2 "$url" 2>/dev/null)
        # 200, 302(리다이렉트), 404 모두 정상 응답으로 간주
        if [ "$response" = "200" ] || [ "$response" = "302" ] || [ "$response" = "404" ]; then
            echo -e "${GREEN}✓${NC} $name 응답: HTTP $response"
            return 0
        elif [ -n "$response" ] && [ "$response" != "000" ]; then
            echo -e "${YELLOW}⚠${NC} $name 응답: HTTP $response"
            return 1
        fi
    fi
    
    echo -e "${YELLOW}⚠${NC} $name 응답 없음"
    return 1
}

# 메인 모니터링 함수
monitor() {
    clear
    echo -e "${CYAN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
    echo -e "${CYAN}  BBANANA 프로젝트 서버 모니터링${NC}"
    echo -e "${CYAN}  $(date '+%Y-%m-%d %H:%M:%S')${NC}"
    echo -e "${CYAN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
    echo ""
    
    echo -e "${BLUE}📡 애플리케이션 서버${NC}"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    check_port 8080 "$(get_server_name 8080)"
    echo ""
    check_port 5173 "$(get_server_name 5173)"
    echo ""
    check_port 8001 "$(get_server_name 8001)"
    echo ""
    
    echo -e "${BLUE}🐳 Docker 컨테이너${NC}"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    check_docker "bbanana-mariadb-dev" "MariaDB (Dev)"
    check_docker "bbanana-mariadb" "MariaDB (Prod)" "true" 2>/dev/null || true
    echo ""
    check_docker "bbanana-kafka-dev" "Kafka (Dev)"
    check_docker "bbanana-kafka" "Kafka (Prod)" "true" 2>/dev/null || true
    echo ""
    check_docker "bbanana-zookeeper-dev" "Zookeeper (Dev)"
    check_docker "bbanana-zookeeper" "Zookeeper (Prod)" "true" 2>/dev/null || true
    echo ""
    
    echo -e "${BLUE}🏥 헬스 체크${NC}"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    health_check "http://localhost:8080/api" "Backend API"
    health_check "http://localhost:5173" "Frontend"
    health_check "http://localhost:8001/health" "AI Service"
    echo ""
    
    echo -e "${CYAN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
    echo -e "${YELLOW}업데이트: 10초마다 자동 갱신 (Ctrl+C로 종료)${NC}"
    echo ""
}

# 실시간 모니터링
if [ "$1" = "--watch" ] || [ "$1" = "-w" ]; then
    while true; do
        monitor
        sleep 10
    done
else
    monitor
    echo ""
    echo "실시간 모니터링을 원하시면: $0 --watch"
fi

