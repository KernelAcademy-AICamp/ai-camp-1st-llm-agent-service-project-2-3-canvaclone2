#!/bin/bash

# BBANANA 클론 개발 서버 시작 스크립트
# 사용법: ./start-dev.sh

echo "🚀 BBANANA 클론 개발 환경 시작..."
echo ""

# 색상 정의
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

# 프로젝트 루트 디렉토리 (Windows/Mac/Linux 호환)
# 스크립트가 scripts/ServerStart/Main/에 있으므로 3단계 위로 올라가야 함
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

# OS 감지
IS_WINDOWS=false
if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
    IS_WINDOWS=true
fi

# 프로젝트 루트 계산 (3단계 위로: scripts/ServerStart/Main -> scripts/ServerStart -> scripts -> 프로젝트 루트)
if [ "$IS_WINDOWS" = true ]; then
    # Windows: Python 사용 (B: 드라이브 같은 특수 경로 처리)
    if command -v python3 &> /dev/null; then
        PY_CMD="python3"
    elif command -v python &> /dev/null; then
        PY_CMD="python"
    else
        # Python이 없으면 bash로 fallback
        PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
    fi
    
    if [ -n "$PY_CMD" ]; then
        set +e
        PROJECT_ROOT=$($PY_CMD -c "import os; print(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(r'$SCRIPT_DIR')))))" 2>&1)
        PY_EXIT_CODE=$?
        set -e
        if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$PROJECT_ROOT" ] || [ ! -d "$PROJECT_ROOT" ]; then
            # Python 실패 시 bash로 fallback
            PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
        fi
    fi
else
    # Mac/Linux: bash로 직접 계산 (더 안정적)
    PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
fi

# 프로젝트 루트 확인
if [ ! -d "$PROJECT_ROOT" ]; then
    echo "❌ 프로젝트 루트를 찾을 수 없습니다: $PROJECT_ROOT"
    exit 1
fi

# 백엔드 시작
echo -e "${YELLOW}[1/4] 백엔드 서버 시작 중...${NC}"
# 백엔드 디렉토리 경로 계산
if [ "$IS_WINDOWS" = true ] && [ -n "$PY_CMD" ]; then
    set +e
    BACKEND_DIR=$($PY_CMD -c "import os; print(os.path.abspath(os.path.join(r'$PROJECT_ROOT', 'backend')))" 2>&1)
    PY_EXIT_CODE=$?
    set -e
    if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$BACKEND_DIR" ] || [ ! -d "$BACKEND_DIR" ]; then
        BACKEND_DIR="$(cd "$PROJECT_ROOT/backend" && pwd 2>/dev/null || echo "$PROJECT_ROOT/backend")"
    fi
else
    BACKEND_DIR="$(cd "$PROJECT_ROOT/backend" && pwd 2>/dev/null || echo "$PROJECT_ROOT/backend")"
fi

cd "$BACKEND_DIR" || {
    echo -e "${RED}✗ Backend 디렉토리로 이동 실패: $BACKEND_DIR${NC}"
    exit 1
}

# 포트 해제 함수 정의 (Windows/Linux/Mac 호환) - 간소화 버전
kill_port() {
    local PORT=$1
    local KILLED=false
    
    # Windows 환경 확인
    if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
        # Windows: netstat와 taskkill 사용 (간단하고 확실한 방법)
        if command -v netstat &> /dev/null && command -v taskkill &> /dev/null; then
            # netstat -ano로 포트 사용 중인 모든 PID 찾기
            # Windows netstat 출력: TCP    0.0.0.0:8080    0.0.0.0:0    LISTENING    17796
            # 각 줄에서 PID를 추출하고 중복 제거 (tr -d '\r\n'을 제거하여 줄바꿈 유지)
            PIDS=$(netstat -ano 2>/dev/null | grep -E ":$PORT[[:space:]]" | grep LISTENING | awk '{print $NF}' | sed 's/\r$//' | sort -u | grep -E '^[0-9]+$')
            
            if [ -n "$PIDS" ]; then
                for PID in $PIDS; do
                    # PID 유효성 검사 (공백 제거)
                    PID=$(echo "$PID" | tr -d '[:space:]')
                    if [ -n "$PID" ] && [ "$PID" != "0" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                        echo "⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID) - 종료 중..."
                        
                        # Windows에서 taskkill 사용 (강제 종료, 자식 프로세스 포함)
                        # Git Bash에서는 // 또는 / 둘 다 작동하지만, //가 더 안정적
                        taskkill //F //T //PID "$PID" > /dev/null 2>&1
                        TASKKILL_EXIT=$?
                        
                        # exit code 0: 성공, 128: 프로세스가 이미 종료됨
                        if [ $TASKKILL_EXIT -eq 0 ] || [ $TASKKILL_EXIT -eq 128 ]; then
                            KILLED=true
                        else
                            # //가 안 되면 /로 재시도 (한 번만)
                            taskkill /F /T /PID "$PID" > /dev/null 2>&1
                            if [ $? -eq 0 ] || [ $? -eq 128 ]; then
                                KILLED=true
                            fi
                        fi
                    fi
                done
                
                # 종료 확인 (최대 2초 대기, 무한 뺑뺑이 방지)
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
        # Linux/Mac: lsof 사용 (간단하고 확실한 방법)
        if command -v lsof &> /dev/null; then
            PIDS=$(lsof -ti:$PORT 2>/dev/null)
            if [ -n "$PIDS" ]; then
                for PID in $PIDS; do
                    if [ -n "$PID" ] && [ "$PID" != "0" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                        # Docker 관련 프로세스인지 확인 (보호)
                        PROCESS_NAME=$(ps -p "$PID" -o comm= 2>/dev/null | head -1)
                        IS_DOCKER=false
                        
                        # Docker 관련 프로세스 패턴 확인
                        if echo "$PROCESS_NAME" | grep -qiE "com\.docker|dockerd|docker-proxy|vpnkit|Docker"; then
                            IS_DOCKER=true
                        fi
                        
                        # 프로세스 경로 확인 (더 정확한 방법)
                        PROCESS_PATH=$(ps -p "$PID" -o command= 2>/dev/null | head -1)
                        if echo "$PROCESS_PATH" | grep -qiE "/Applications/Docker|/usr/local/bin/docker|/usr/bin/docker|com\.docker"; then
                            IS_DOCKER=true
                        fi
                        
                        if [ "$IS_DOCKER" = true ]; then
                            echo "   ⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID, $PROCESS_NAME) - Docker 프로세스이므로 보호됨"
                            continue
                        fi
                        
                        echo "⚠️  포트 $PORT 사용 중인 프로세스 발견 (PID: $PID, $PROCESS_NAME) - 종료 중..."
                        # 먼저 정상 종료 시도, 실패하면 강제 종료
                        kill "$PID" 2>/dev/null && KILLED=true || kill -9 "$PID" 2>/dev/null && KILLED=true || true
                    fi
                done
                
                # 종료 확인 (최대 2초 대기, 무한 뺑뺑이 방지)
                if [ "$KILLED" = true ]; then
                    sleep 1
                    # 포트가 여전히 사용 중인지 확인
                    REMAINING_PIDS=$(lsof -ti:$PORT 2>/dev/null)
                    if [ -n "$REMAINING_PIDS" ]; then
                        # 남은 프로세스가 있으면 강제 종료 한 번 더 시도 (Docker 프로세스 제외)
                        for PID in $REMAINING_PIDS; do
                            if [ -n "$PID" ] && [[ "$PID" =~ ^[0-9]+$ ]]; then
                                # Docker 프로세스인지 다시 확인
                                PROCESS_NAME=$(ps -p "$PID" -o comm= 2>/dev/null | head -1)
                                IS_DOCKER=false
                                if echo "$PROCESS_NAME" | grep -qiE "com\.docker|dockerd|docker-proxy|vpnkit|Docker"; then
                                    IS_DOCKER=true
                                fi
                                if [ "$IS_DOCKER" = false ]; then
                                    kill -9 "$PID" 2>/dev/null || true
                                fi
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

# 모든 포트 해제 (총 17개 포트)
echo "🧹 기존 서버 프로세스 정리 중..."
echo ""

# AI 서비스 포트 범위: 8000-8006 (7개)
echo "📌 AI 서비스 포트 범위 확인 (8000-8006)..."
KILLED_COUNT=0
for PORT in 8000 8001 8002 8003 8004 8005 8006; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo "✅ AI 서비스 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)"
else
    echo "✅ AI 서비스 포트 범위 사용 중인 프로세스 없음"
fi
echo ""

# 백엔드 포트 범위: 8080-8084 (5개)
echo "📌 백엔드 포트 범위 확인 (8080-8084)..."
KILLED_COUNT=0
for PORT in 8080 8081 8082 8083 8084; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo "✅ 백엔드 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)"
else
    echo "✅ 백엔드 포트 범위 사용 중인 프로세스 없음"
fi
echo ""

# 프론트엔드 포트 범위: 5173-5177 (5개)
echo "📌 프론트엔드 포트 범위 확인 (5173-5177)..."
KILLED_COUNT=0
for PORT in 5173 5174 5175 5176 5177; do
    if kill_port $PORT; then
        KILLED_COUNT=$((KILLED_COUNT + 1))
    fi
done
if [ $KILLED_COUNT -gt 0 ]; then
    echo "✅ 프론트엔드 포트 범위 정리 완료 ($KILLED_COUNT개 프로세스 종료)"
else
    echo "✅ 프론트엔드 포트 범위 사용 중인 프로세스 없음"
fi
echo ""

# 인프라 포트 확인 (MariaDB: 3306, Kafka: 9094, Zookeeper: 2181)
# 이 포트들은 Docker 컨테이너가 사용하므로 프로세스를 종료하지 않음
echo "📌 인프라 포트 확인 (3306, 2181, 9094)..."
# Docker 컨테이너가 사용하는 포트이므로 프로세스 종료하지 않음
# 포트 사용 여부만 확인하고 경고만 표시
for PORT in 3306 2181 9094; do
    # 포트를 사용하는 프로세스가 있는지 확인
    if lsof -i :$PORT > /dev/null 2>&1; then
        # Docker 프로세스인지 확인 (더 정확한 방법)
        PORT_INFO=$(lsof -i :$PORT 2>/dev/null | head -2)
        IS_DOCKER=false
        
        # Docker 관련 프로세스 패턴 확인
        if echo "$PORT_INFO" | grep -qiE "com\.docker|dockerd|docker-proxy|vpnkit"; then
            IS_DOCKER=true
        fi
        
        # Docker 컨테이너가 사용하는 포트인지 확인
        if docker ps --format "{{.Ports}}" 2>/dev/null | grep -q ":$PORT"; then
            IS_DOCKER=true
        fi
        
        if [ "$IS_DOCKER" = false ]; then
            echo -e "   ${YELLOW}⚠ 포트 $PORT 사용 중 (Docker가 아닌 프로세스일 수 있음)${NC}"
            echo "   💡 Docker 컨테이너가 사용하는 포트일 수 있으므로 종료하지 않습니다."
        else
            echo "   ✓ 포트 $PORT: Docker 컨테이너가 사용 중"
        fi
    else
        echo "   ✓ 포트 $PORT: 사용 중인 프로세스 없음"
    fi
done
echo "✅ 인프라 포트 확인 완료 (Docker 포트는 보호됨)"
echo ""

# MariaDB 데이터베이스 사용
echo "✅ MariaDB 데이터베이스 사용 (Docker Desktop)"

# Kafka 재시작 (설정 변경 반영)
echo ""
echo -e "${YELLOW}[0/4] Kafka 재시작 중...${NC}"

# Docker daemon 확인
if ! command -v docker &> /dev/null; then
    echo -e "${RED}✗ Docker가 설치되어 있지 않습니다.${NC}"
    echo "   Docker Desktop을 설치해주세요: https://www.docker.com/products/docker-desktop"
    exit 1
fi

# Docker daemon이 실행 중인지 확인 및 준비 대기
echo "🔍 Docker daemon 확인 중..."
DOCKER_READY=false
for i in {1..30}; do
    if docker info > /dev/null 2>&1; then
        # Docker가 응답하는지 추가 확인
        if docker ps > /dev/null 2>&1; then
            DOCKER_READY=true
            echo -e "${GREEN}✓ Docker daemon 준비 완료${NC}"
            break
        fi
    fi
    
    if [ $i -eq 1 ]; then
        echo -e "${YELLOW}⏳ Docker Desktop이 시작 중입니다... (최대 30초 대기)${NC}"
    fi
    
    if [ $((i % 5)) -eq 0 ]; then
        echo "   대기 중... ($i/30초)"
    fi
    
    sleep 1
done

if [ "$DOCKER_READY" = false ]; then
    echo -e "${RED}✗ Docker daemon이 준비되지 않았습니다.${NC}"
    echo ""
    echo "   Docker Desktop을 시작해주세요:"
    echo "   1. Docker Desktop 앱을 실행하세요"
    echo "   2. Docker Desktop이 완전히 시작될 때까지 기다리세요 (상태바 아이콘이 초록색이 될 때까지)"
    echo "   3. 터미널에서 다음 명령으로 확인:"
    echo "      $ docker info"
    echo "   4. 정상적으로 응답하면 이 스크립트를 다시 실행하세요"
    echo ""
    exit 1
fi

KAFKA_COMPOSE_FILE="$PROJECT_ROOT/Docker/docker-compose-dev.yml"
if [ -f "$KAFKA_COMPOSE_FILE" ]; then
    echo "📦 Kafka 상태 확인 및 필요 시 시작..."
    cd "$PROJECT_ROOT/Docker" || {
        echo -e "${RED}✗ Docker 디렉토리로 이동 실패${NC}"
        exit 1
    }
    
    # Docker 명령 실행 전 안정성 확인
    if ! docker ps > /dev/null 2>&1; then
        echo -e "${RED}✗ Docker 명령 실행 실패. Docker Desktop이 완전히 준비되지 않았을 수 있습니다.${NC}"
        echo "   잠시 후 다시 시도하거나 Docker Desktop을 재시작해주세요."
        exit 1
    fi
    
    # 컨테이너 정리 최소화: Docker Desktop 안정성을 위해 컨테이너 제거하지 않음
    # 중지된 컨테이너는 docker compose up -d가 자동으로 재시작함
    echo "📋 Kafka/Zookeeper 컨테이너 상태 확인 중..."
    
    # Kafka와 Zookeeper가 실행 중인지 확인 (에러 처리 추가)
    if docker ps --filter "name=bbanana-kafka-dev" --filter "status=running" --format "{{.Names}}" 2>/dev/null | grep -q "bbanana-kafka-dev"; then
        KAFKA_RUNNING="yes"
    else
        KAFKA_RUNNING="no"
    fi
    
    if docker ps --filter "name=bbanana-zookeeper-dev" --filter "status=running" --format "{{.Names}}" 2>/dev/null | grep -q "bbanana-zookeeper-dev"; then
        ZOOKEEPER_RUNNING="yes"
    else
        ZOOKEEPER_RUNNING="no"
    fi
    
    # Kafka와 Zookeeper 중 하나라도 실행 중이 아니면 시작만 하기 (제거하지 않음)
    # 컨테이너 제거는 Docker Desktop을 불안정하게 만들 수 있으므로 최소화
    if [ "$KAFKA_RUNNING" = "no" ] || [ "$ZOOKEEPER_RUNNING" = "no" ]; then
        echo "🔄 Kafka와 Zookeeper 시작 중..."
        
        # Docker 명령 실행 전 안정성 확인
        if ! docker ps > /dev/null 2>&1; then
            echo -e "${RED}✗ Docker 명령 실행 실패. Docker Desktop이 불안정한 상태입니다.${NC}"
            echo "   Docker Desktop을 재시작한 후 다시 시도해주세요."
            exit 1
        fi
        
        # 컨테이너를 제거하지 않고 시작만 시도 (가장 안전한 방법)
        # docker compose up -d는 이미 실행 중인 컨테이너는 건드리지 않고, 중지된 컨테이너만 시작
        
        # Zookeeper 먼저 시작
        if [ "$ZOOKEEPER_RUNNING" = "no" ]; then
            echo "   📦 Zookeeper 시작 중..."
            if ! docker compose -f docker-compose-dev.yml -p bbanana-dev up -d zookeeper 2>&1; then
                echo -e "${RED}✗ Zookeeper 시작 실패${NC}"
                echo "   Docker Desktop이 완전히 준비되지 않았을 수 있습니다."
                echo "   잠시 후 다시 시도하거나 Docker Desktop을 재시작해주세요."
                cd "$PROJECT_ROOT" || exit 1
                exit 1
            fi
            
            # Zookeeper가 완전히 준비될 때까지 대기 (최대 30초)
            echo "   ⏳ Zookeeper 준비 대기 중..."
            for j in {1..30}; do
                if docker exec bbanana-zookeeper-dev nc -z localhost 2181 > /dev/null 2>&1; then
                    echo -e "${GREEN}✓ Zookeeper 준비 완료${NC}"
                    break
                fi
                if [ $j -eq 30 ]; then
                    echo -e "${YELLOW}⚠ Zookeeper 준비 확인 실패 (계속 진행)${NC}"
                fi
                sleep 1
            done
        else
            echo "   ✓ Zookeeper 이미 실행 중"
        fi
        
        # Zookeeper가 준비된 후 Kafka 시작
        if [ "$KAFKA_RUNNING" = "no" ]; then
            echo "   📦 Kafka 시작 중..."
            if ! docker compose -f docker-compose-dev.yml -p bbanana-dev up -d kafka 2>&1; then
                echo -e "${RED}✗ Kafka 시작 실패${NC}"
                echo "   Docker Desktop이 완전히 준비되지 않았을 수 있습니다."
                echo "   잠시 후 다시 시도하거나 Docker Desktop을 재시작해주세요."
                cd "$PROJECT_ROOT" || exit 1
                exit 1
            fi
        else
            echo "   ✓ Kafka 이미 실행 중"
        fi
    else
        # 둘 다 실행 중이면 실제로 준비되었는지 확인
        echo "✅ Kafka와 Zookeeper가 이미 실행 중입니다"
        
        # Kafka가 실제로 준비되었는지 빠르게 확인 (5초 대기)
        echo "   🔍 Kafka 준비 상태 확인 중..."
        KAFKA_ACTUALLY_READY=false
        KAFKA_HEALTH_CHECK=$(docker inspect --format="{{.State.Health.Status}}" bbanana-kafka-dev 2>/dev/null || echo "no-healthcheck")
        
        # Health check 상태 확인
        if [ "$KAFKA_HEALTH_CHECK" = "unhealthy" ]; then
            echo -e "   ${RED}⚠ Kafka가 unhealthy 상태입니다. 로그 확인 중...${NC}"
            echo "   📋 Kafka 최근 로그:"
            docker logs --tail 15 bbanana-kafka-dev 2>&1 | tail -10 | while IFS= read -r line; do
                if echo "$line" | grep -qiE "error|exception|fatal|failed"; then
                    echo -e "      ${RED}⚠ $line${NC}"
                else
                    echo "      $line"
                fi
            done
            echo ""
            echo -e "   ${YELLOW}⚠ Kafka를 재시작합니다...${NC}"
            docker compose -f docker-compose-dev.yml -p bbanana-dev restart kafka || {
                echo -e "${RED}✗ Kafka 재시작 실패${NC}"
                cd "$PROJECT_ROOT" || exit 1
                exit 1
            }
            echo "   ⏳ Kafka 재시작 대기 중... (15초)"
            sleep 15
        fi
        
        # Kafka API 버전 확인 (5초 대기) - 내부 리스너 포트(9094) 사용
        for j in {1..5}; do
            if docker exec bbanana-kafka-dev kafka-broker-api-versions --bootstrap-server localhost:9094 > /dev/null 2>&1; then
                KAFKA_ACTUALLY_READY=true
                echo -e "   ${GREEN}✓ Kafka 정상 동작 확인${NC}"
                break
            fi
            sleep 1
        done
        
        if [ "$KAFKA_ACTUALLY_READY" = false ]; then
            echo -e "   ${YELLOW}⚠ Kafka가 실행 중이지만 아직 준비되지 않았습니다.${NC}"
            echo "   💡 대기 루프에서 자동으로 재시작됩니다."
        fi
        
        # MariaDB 확인 및 시작
        docker compose -f docker-compose-dev.yml -p bbanana-dev up -d mariadb || {
            echo -e "${RED}✗ MariaDB 시작 실패${NC}"
            cd "$PROJECT_ROOT" || exit 1
            exit 1
        }
    fi
    
    # Kafka가 준비될 때까지 대기
    echo "⏳ Kafka 및 MariaDB 준비 대기 중..."
    KAFKA_READY=false
    MARIADB_READY=false
    MAX_WAIT=90  # 최대 대기 시간 90초로 증가
    
    for i in {1..90}; do
        # 컨테이너 상태 확인
        KAFKA_STATUS=$(docker inspect --format='{{.State.Status}}' bbanana-kafka-dev 2>/dev/null || echo "not-found")
        MARIADB_STATUS=$(docker inspect --format='{{.State.Status}}' bbanana-mariadb-dev 2>/dev/null || echo "not-found")
        
        # 컨테이너가 실행 중인지 확인
        if [ "$KAFKA_STATUS" = "running" ]; then
            # Kafka가 응답하는지 확인 (컨테이너 내부에서 확인)
            if [ "$KAFKA_READY" = false ]; then
                # Health check 상태 확인
                KAFKA_HEALTH=$(docker inspect --format="{{.State.Health.Status}}" bbanana-kafka-dev 2>/dev/null || echo "no-healthcheck")
                
                # Kafka API 버전 확인
                KAFKA_API_CHECK=$(docker exec bbanana-kafka-dev kafka-broker-api-versions --bootstrap-server localhost:9094 2>&1)
                KAFKA_API_EXIT=$?
                
                if [ $KAFKA_API_EXIT -eq 0 ]; then
                    KAFKA_READY=true
                    echo -e "${GREEN}✓ Kafka 준비 완료${NC}"
                else
                    # Kafka가 unhealthy이거나 준비되지 않은 경우 상세 진단
                    if [ "$KAFKA_HEALTH" = "unhealthy" ] || [ $i -ge 10 ]; then
                        # 10초 이상 대기했거나 unhealthy 상태면 진단 시작
                        if [ $((i % 10)) -eq 0 ] || [ "$KAFKA_HEALTH" = "unhealthy" ]; then
                            echo ""
                            echo "   🔍 Kafka 진단 중..."
                            
                            # 1. Zookeeper 연결 확인
                            ZOOKEEPER_STATUS=$(docker inspect --format='{{.State.Status}}' bbanana-zookeeper-dev 2>/dev/null || echo "not-found")
                            if [ "$ZOOKEEPER_STATUS" != "running" ]; then
                                echo -e "   ${RED}✗ Zookeeper가 실행 중이 아닙니다 (상태: $ZOOKEEPER_STATUS)${NC}"
                                echo "   💡 해결: docker restart bbanana-zookeeper-dev"
                            else
                                # Zookeeper 포트 확인
                                if docker exec bbanana-zookeeper-dev nc -z localhost 2181 > /dev/null 2>&1; then
                                    echo -e "   ${GREEN}✓ Zookeeper 연결 가능${NC}"
                                else
                                    echo -e "   ${RED}✗ Zookeeper 포트(2181) 응답 없음${NC}"
                                fi
                            fi
                            
                            # 2. Kafka 로그에서 최근 에러 확인
                            echo "   📋 Kafka 최근 로그 (에러 포함):"
                            KAFKA_RECENT_LOGS=$(docker logs --tail 20 bbanana-kafka-dev 2>&1 | tail -10)
                            echo "$KAFKA_RECENT_LOGS" | while IFS= read -r line; do
                                if echo "$line" | grep -qiE "error|exception|fatal|failed"; then
                                    echo -e "      ${RED}⚠ $line${NC}"
                                else
                                    echo "      $line"
                                fi
                            done
                            
                            # 3. Kafka API 버전 확인 실패 원인
                            echo "   📋 Kafka API 버전 확인 실패 원인:"
                            echo "$KAFKA_API_CHECK" | head -5 | while IFS= read -r line; do
                                echo -e "      ${YELLOW}$line${NC}"
                            done
                            
                            # 4. Kafka 포트 확인
                            if docker exec bbanana-kafka-dev nc -z localhost 9094 > /dev/null 2>&1; then
                                echo -e "   ${GREEN}✓ Kafka 포트(9094) 리스닝 중${NC}"
                            else
                                echo -e "   ${RED}✗ Kafka 포트(9094) 응답 없음${NC}"
                            fi
                            
                            # 5. unhealthy 상태가 30초 이상 지속되면 재시작 제안
                            if [ "$KAFKA_HEALTH" = "unhealthy" ] && [ $i -ge 30 ]; then
                                echo ""
                                echo -e "   ${YELLOW}⚠ Kafka가 30초 이상 unhealthy 상태입니다.${NC}"
                                echo "   💡 자동 재시작을 시도합니다..."
                                docker compose -f docker-compose-dev.yml -p bbanana-dev restart kafka > /dev/null 2>&1
                                echo "   ⏳ Kafka 재시작 후 15초 대기..."
                                sleep 15
                                # 재시작 후 상태 초기화
                                KAFKA_READY=false
                            fi
                            echo ""
                        fi
                    fi
                fi
            fi
        else
            KAFKA_READY=false
        fi
        
        # MariaDB 확인 (health check가 있으면 확인, 없으면 running 상태만 확인)
        if [ "$MARIADB_STATUS" = "running" ]; then
            if [ "$MARIADB_READY" = false ]; then
                # Health check 상태 확인
                MARIADB_HEALTH=$(docker inspect --format="{{.State.Health.Status}}" bbanana-mariadb-dev 2>/dev/null || echo "no-healthcheck")
                
                if [ "$MARIADB_HEALTH" = "healthy" ]; then
                    MARIADB_READY=true
                    echo -e "${GREEN}✓ MariaDB 준비 완료 (healthy)${NC}"
                elif [ "$MARIADB_HEALTH" = "no-healthcheck" ] || [ "$MARIADB_HEALTH" = "" ]; then
                    # Health check가 없거나 확인 불가능한 경우, 직접 연결 테스트
                    if docker exec bbanana-mariadb-dev mysqladmin ping -h localhost --silent > /dev/null 2>&1; then
                        MARIADB_READY=true
                        echo -e "${GREEN}✓ MariaDB 준비 완료 (연결 확인)${NC}"
                    fi
                elif [ $i -ge 30 ]; then
                    # 30초 이상 대기했는데도 healthy가 아니면, running 상태만으로도 진행
                    # (health check가 느릴 수 있음)
                    if docker exec bbanana-mariadb-dev mysqladmin ping -h localhost --silent > /dev/null 2>&1; then
                        MARIADB_READY=true
                        echo -e "${YELLOW}✓ MariaDB 준비 완료 (health check 대기 중이지만 연결 가능)${NC}"
                    fi
                fi
            fi
        else
            MARIADB_READY=false
        fi

        # 둘 다 준비되었으면 종료
        if [ "$KAFKA_READY" = true ] && [ "$MARIADB_READY" = true ]; then
            echo -e "${GREEN}✓ Kafka 및 MariaDB 정상 동작 확인${NC}"
            
            # Kafka 토픽 메시지 초기화 (서버 재시작 시 버퍼 초기화)
            echo "🧹 Kafka 토픽 메시지 초기화 중..."
            # 토픽 삭제 (메시지만 삭제, 컨테이너는 유지)
            docker exec bbanana-kafka-dev kafka-topics --bootstrap-server localhost:9094 \
                --delete --topic ai-generation-requests 2>/dev/null || true
            docker exec bbanana-kafka-dev kafka-topics --bootstrap-server localhost:9094 \
                --delete --topic ai-generation-results 2>/dev/null || true
            
            # 토픽 재생성
            sleep 2  # 토픽 삭제 후 잠시 대기
            docker exec bbanana-kafka-dev kafka-topics --bootstrap-server localhost:9094 \
                --create --topic ai-generation-requests --partitions 3 --replication-factor 1 2>/dev/null || true
            docker exec bbanana-kafka-dev kafka-topics --bootstrap-server localhost:9094 \
                --create --topic ai-generation-results --partitions 3 --replication-factor 1 2>/dev/null || true
            echo -e "${GREEN}✓ Kafka 토픽 초기화 완료${NC}"
            
            # 설정 확인 (선택사항)
            echo "📋 Kafka 메시지 크기 제한 확인 중..."
            KAFKA_MAX_BYTES=$(docker exec bbanana-kafka-dev kafka-configs --bootstrap-server localhost:9094 --entity-type brokers --entity-name 1 --describe --all 2>/dev/null | grep "message.max.bytes" | awk '{print $1}' | cut -d'=' -f2 || echo "확인 실패")
            if [ -n "$KAFKA_MAX_BYTES" ] && [ "$KAFKA_MAX_BYTES" != "확인 실패" ]; then
                echo "   message.max.bytes: $KAFKA_MAX_BYTES bytes ($(($KAFKA_MAX_BYTES / 1024 / 1024))MB)"
            fi
            
            # Kafka Consumer 그룹 정리 (중복 Consumer 방지)
            echo "🧹 Kafka Consumer 그룹 정리 중..."
            CONSUMER_GROUP="video-processing-group"
            
            # Consumer 그룹이 존재하는지 확인
            if docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --list 2>/dev/null | grep -q "$CONSUMER_GROUP"; then
                echo "   🔍 기존 Consumer 그룹 발견: $CONSUMER_GROUP"
                
                # Consumer 그룹의 멤버 확인
                CONSUMER_MEMBERS=$(docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --group "$CONSUMER_GROUP" --describe 2>/dev/null | grep -c "CONSUMER-ID" || echo "0")
                
                if [ "$CONSUMER_MEMBERS" -gt 0 ]; then
                    echo "   ⚠️  활성 Consumer가 $CONSUMER_MEMBERS개 발견되었습니다"
                    echo "   🗑️  Consumer 그룹 오프셋을 초기화합니다..."
                    
                    # 모든 토픽에 대해 latest로 오프셋 리셋 (중복 처리 방지)
                    # ai-generation-results 토픽만 리셋
                    docker exec bbanana-kafka-dev kafka-consumer-groups \
                        --bootstrap-server localhost:9094 \
                        --group "$CONSUMER_GROUP" \
                        --reset-offsets \
                        --to-latest \
                        --topic ai-generation-results \
                        --execute > /dev/null 2>&1 || {
                        echo -e "   ${YELLOW}⚠ Consumer 그룹이 활성 상태여서 오프셋 리셋 실패 (백엔드 시작 후 자동 처리됨)${NC}"
                    }
                    
                    echo -e "   ${GREEN}✓ Consumer 그룹 정리 완료${NC}"
                else
                    echo -e "   ${GREEN}✓ 활성 Consumer 없음${NC}"
                fi
            else
                echo -e "   ${GREEN}✓ Consumer 그룹이 존재하지 않음 (새로 생성됨)${NC}"
            fi
            
            break
        fi
        
        # 진행 상황 표시 (5초마다 상세 정보)
        if [ $((i % 5)) -eq 0 ]; then
            KAFKA_HEALTH=$(docker inspect --format="{{.State.Health.Status}}" bbanana-kafka-dev 2>/dev/null || echo "no-healthcheck")
            MARIADB_HEALTH=$(docker inspect --format="{{.State.Health.Status}}" bbanana-mariadb-dev 2>/dev/null || echo "no-healthcheck")
            
            echo "   ⏳ 대기 중... ($i/${MAX_WAIT}초)"
            
            # Kafka 상태 표시 (unhealthy면 빨간색으로 강조)
            if [ "$KAFKA_HEALTH" = "unhealthy" ]; then
                echo -e "      Kafka: 상태=$KAFKA_STATUS, 준비=$KAFKA_READY, ${RED}Health=$KAFKA_HEALTH${NC}"
            elif [ "$KAFKA_READY" = true ]; then
                echo -e "      Kafka: 상태=$KAFKA_STATUS, 준비=$KAFKA_READY, ${GREEN}Health=$KAFKA_HEALTH${NC}"
            else
                echo "      Kafka: 상태=$KAFKA_STATUS, 준비=$KAFKA_READY, Health=$KAFKA_HEALTH"
            fi
            
            # MariaDB 상태 표시
            if [ "$MARIADB_HEALTH" = "unhealthy" ]; then
                echo -e "      MariaDB: 상태=$MARIADB_STATUS, 준비=$MARIADB_READY, ${RED}Health=$MARIADB_HEALTH${NC}"
            elif [ "$MARIADB_READY" = true ]; then
                echo -e "      MariaDB: 상태=$MARIADB_STATUS, 준비=$MARIADB_READY, ${GREEN}Health=$MARIADB_HEALTH${NC}"
            else
                echo "      MariaDB: 상태=$MARIADB_STATUS, 준비=$MARIADB_READY, Health=$MARIADB_HEALTH"
            fi
        fi
        
        # 최대 대기 시간 초과 시
        if [ $i -eq $MAX_WAIT ]; then
            echo -e "${YELLOW}⚠ Kafka 또는 MariaDB 시작 확인 실패 (계속 진행)${NC}"
            echo "   Kafka 상태: $KAFKA_STATUS, 준비: $KAFKA_READY"
            echo "   MariaDB 상태: $MARIADB_STATUS, 준비: $MARIADB_READY"
            echo ""
            echo "   🔍 디버깅 정보:"
            echo "   • Kafka 로그: docker logs --tail 50 bbanana-kafka-dev"
            echo "   • MariaDB 로그: docker logs --tail 50 bbanana-mariadb-dev"
            echo "   • Kafka 컨테이너 상태: docker inspect bbanana-kafka-dev | grep -A 10 State"
            echo "   • MariaDB 컨테이너 상태: docker inspect bbanana-mariadb-dev | grep -A 10 State"
            echo ""
            echo "   💡 해결 방법:"
            if [ "$KAFKA_READY" = false ]; then
                echo "   • Kafka 재시작: docker restart bbanana-kafka-dev"
                echo "   • Kafka 로그 확인 후 문제 해결"
            fi
            if [ "$MARIADB_READY" = false ]; then
                echo "   • MariaDB 재시작: docker restart bbanana-mariadb-dev"
                echo "   • MariaDB 로그 확인 후 문제 해결"
            fi
            break
        fi
        sleep 1
    done
    
    cd "$PROJECT_ROOT" || exit 1
else
    echo -e "${YELLOW}⚠ Kafka docker-compose 파일을 찾을 수 없습니다: $KAFKA_COMPOSE_FILE${NC}"
fi
echo ""

# 백엔드 로그 파일 경로 설정
BACKEND_LOG="$BACKEND_DIR/backend.log"

# 백엔드 시작 전 Kafka Consumer 그룹 최종 정리 (중복 Consumer 완전 제거)
echo "🧹 백엔드 시작 전 Kafka Consumer 그룹 최종 정리 중..."
if docker ps --filter "name=bbanana-kafka-dev" --filter "status=running" --format "{{.Names}}" | grep -q "bbanana-kafka-dev"; then
    CONSUMER_GROUP="video-processing-group"
    
    # Consumer 그룹이 존재하는지 확인
    if docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --list 2>/dev/null | grep -q "$CONSUMER_GROUP"; then
        echo "   🔍 기존 Consumer 그룹 확인: $CONSUMER_GROUP"
        
        # Consumer 그룹 상태 확인
        GROUP_STATE=$(docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --group "$CONSUMER_GROUP" --describe --state 2>/dev/null | grep -i "state" | awk '{print $NF}' || echo "unknown")
        echo "   📊 Consumer 그룹 상태: $GROUP_STATE"
        
        # 활성 Consumer 멤버 확인
        ACTIVE_MEMBERS=$(docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --group "$CONSUMER_GROUP" --describe 2>/dev/null | grep -c "consumer-video-processing-group" || echo "0")
        
        if [ "$ACTIVE_MEMBERS" -gt 0 ]; then
            echo "   ⚠️  활성 Consumer 멤버 $ACTIVE_MEMBERS개 발견"
            echo "   💡 백엔드 프로세스가 실행 중일 수 있습니다. 잠시 대기 후 재시도..."
            sleep 3
            
            # 재확인
            ACTIVE_MEMBERS=$(docker exec bbanana-kafka-dev kafka-consumer-groups --bootstrap-server localhost:9094 --group "$CONSUMER_GROUP" --describe 2>/dev/null | grep -c "consumer-video-processing-group" || echo "0")
        fi
        
        # Stable 또는 Empty 상태이고 활성 멤버가 없으면 오프셋 리셋
        if [ "$GROUP_STATE" = "Stable" ] || [ "$GROUP_STATE" = "Empty" ]; then
            if [ "$ACTIVE_MEMBERS" -eq 0 ]; then
                echo "   🔄 Consumer 그룹 오프셋 초기화 중 (최신 메시지만 처리)..."
                # ai-generation-results 토픽의 오프셋을 latest로 리셋하여 이전 메시지 무시
                docker exec bbanana-kafka-dev kafka-consumer-groups \
                    --bootstrap-server localhost:9094 \
                    --group "$CONSUMER_GROUP" \
                    --reset-offsets \
                    --to-latest \
                    --topic ai-generation-results \
                    --execute > /dev/null 2>&1 && {
                    echo -e "   ${GREEN}✓ Consumer 그룹 오프셋 초기화 완료 (중복 처리 방지)${NC}"
                } || {
                    echo -e "   ${YELLOW}⚠ 오프셋 리셋 실패 (백엔드 시작 후 자동 처리됨)${NC}"
                }
            else
                echo -e "   ${YELLOW}⚠ 활성 Consumer 멤버가 $ACTIVE_MEMBERS개 있어 오프셋 리셋 건너뜀${NC}"
                echo "   💡 백엔드 프로세스를 종료한 후 다시 시도하세요"
            fi
        else
            echo -e "   ${YELLOW}⚠ Consumer 그룹 상태: $GROUP_STATE (오프셋 리셋 건너뜀)${NC}"
        fi
    else
        echo -e "   ${GREEN}✓ Consumer 그룹이 존재하지 않음 (새로 생성됨)${NC}"
    fi
else
    echo -e "   ${YELLOW}⚠ Kafka 컨테이너가 실행 중이 아닙니다${NC}"
fi
echo ""

# 백엔드 빌드 (코드 변경사항 반영) - 항상 clean compile로 최신 코드 보장
echo "🧹 백엔드 target 디렉토리 정리 중..."
(cd "$BACKEND_DIR" && mvn clean -q)
echo "🔨 백엔드 코드 컴파일 중..."
(cd "$BACKEND_DIR" && mvn compile -DskipTests)
BUILD_EXIT_CODE=$?
if [ $BUILD_EXIT_CODE -eq 0 ]; then
    echo -e "${GREEN}✓ 백엔드 컴파일 완료${NC}"
else
    echo -e "${RED}✗ 백엔드 컴파일 실패 (종료 코드: $BUILD_EXIT_CODE)${NC}"
    echo "   로그 확인: cd $BACKEND_DIR && mvn clean compile -DskipTests"
    exit 1
fi

# 백엔드를 백그라운드에서 실행 (서브셸에서 cd 후 실행하여 작업 디렉토리 보장)
# 로그 파일은 서브셸 내에서 상대 경로로 사용 (cd 후이므로 backend.log만 사용)
# spring-boot:run은 이미 컴파일된 클래스를 사용하므로 재컴파일하지 않음
(cd "$BACKEND_DIR" && mvn org.springframework.boot:spring-boot-maven-plugin:run -Dspring-boot.run.profiles=dev -Dspring-boot.run.fork=false > backend.log 2>&1) &
BACKEND_PID=$!
echo -e "${GREEN}✓ 백엔드 PID: $BACKEND_PID${NC}"
echo "  로그: $BACKEND_LOG"
echo "  URL: http://localhost:8080/api"

# 백엔드가 시작될 때까지 대기
echo "백엔드 시작 대기 중..."

sleep 10

# 백엔드 헬스 체크
for i in {1..10}; do
    if curl -s http://localhost:8080/api/health > /dev/null 2>&1; then
        echo -e "${GREEN}✓ 백엔드 정상 동작 확인${NC}"
        break
    fi
    if [ $i -eq 10 ]; then
        echo -e "${RED}✗ 백엔드 시작 실패${NC}"
        echo "로그 확인: tail -f $BACKEND_LOG"
        if [ -f "$BACKEND_LOG" ]; then
            echo "최근 로그 내용:"
            tail -n 30 "$BACKEND_LOG"
        fi
        exit 1
    fi
    sleep 2
done

echo ""

# AI 서비스 시작
echo -e "${YELLOW}[2/4] AI 서비스 시작 중...${NC}"
# AI Service 경로 계산
if [ "$IS_WINDOWS" = true ] && [ -n "$PY_CMD" ]; then
    set +e
    AI_SERVICE_DIR=$($PY_CMD -c "import os; print(os.path.abspath(os.path.join(r'$PROJECT_ROOT', 'ai-service')))" 2>&1)
    PY_EXIT_CODE=$?
    set -e
    if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$AI_SERVICE_DIR" ] || [ ! -d "$AI_SERVICE_DIR" ]; then
        AI_SERVICE_DIR="$(cd "$PROJECT_ROOT/ai-service" && pwd 2>/dev/null || echo "$PROJECT_ROOT/ai-service")"
    fi
else
    AI_SERVICE_DIR="$(cd "$PROJECT_ROOT/ai-service" && pwd 2>/dev/null || echo "$PROJECT_ROOT/ai-service")"
fi

if [ -d "$AI_SERVICE_DIR" ]; then
    cd "$AI_SERVICE_DIR" || {
        echo -e "${RED}✗ AI Service 디렉토리로 이동 실패: $AI_SERVICE_DIR${NC}"
        exit 1
    }
AI_SERVICE_PID=""
    
    # Python 확인 (Windows 호환성: python3 또는 python)
    PYTHON_CMD=""
    if command -v python3 &> /dev/null; then
        PYTHON_CMD="python3"
    elif command -v python &> /dev/null; then
        PYTHON_CMD="python"
    fi
    
    if [ -z "$PYTHON_CMD" ]; then
        echo -e "${RED}✗ Python 3가 설치되어 있지 않습니다. AI Service를 건너뜁니다.${NC}"
    else
        echo -e "${GREEN}✓ Python 명령어: $PYTHON_CMD${NC}"
        
        # 가상 환경 확인 및 생성 (없으면 생성, 손상되었으면 재생성)
        VENV_NEEDED=true
        if [ -d "venv" ]; then
            # 가상 환경이 존재하는지 확인
            if [ -f "venv/Scripts/python.exe" ] || [ -f "venv/bin/python" ]; then
                VENV_NEEDED=false
                echo -e "${GREEN}✓ 가상 환경이 이미 존재합니다.${NC}"
            else
                echo -e "${YELLOW}⚠ 가상 환경이 손상되었습니다. 재생성합니다...${NC}"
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
                    echo -e "${YELLOW}⚠ python3로 가상 환경 생성 실패, python으로 재시도...${NC}"
                    PYTHON_CMD="python"
                    if python -m venv venv 2>&1; then
                        VENV_CREATED=true
                        echo -e "${GREEN}✓ python 명령어로 가상 환경 생성 성공${NC}"
                    fi
                fi
            fi
            
            if [ "$VENV_CREATED" = false ]; then
                echo -e "${RED}✗ 가상 환경 생성 실패${NC}"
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
                echo -e "${RED}✗ 가상 환경 디렉토리가 생성되지 않았습니다${NC}"
                exit 1
            fi
            
            echo -e "${GREEN}✓ 가상 환경 생성 완료${NC}"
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
            echo -e "${YELLOW}⚠ 가상 환경 실행 파일을 찾을 수 없습니다. 재생성합니다...${NC}"
            rm -rf venv
            $PYTHON_CMD -m venv venv
            if [ -f "venv/Scripts/python.exe" ]; then
                PYTHON_EXEC="venv/Scripts/python.exe"
                PIP_EXEC="venv/Scripts/pip.exe"
            elif [ -f "venv/bin/python" ]; then
                PYTHON_EXEC="venv/bin/python"
                PIP_EXEC="venv/bin/pip"
            else
                echo -e "${RED}✗ 가상 환경 생성 후에도 실행 파일을 찾을 수 없습니다.${NC}"
                PYTHON_EXEC="$PYTHON_CMD"
                PIP_EXEC="pip"
            fi
        fi
        
        # 의존성 설치 (가상 환경이 있는 경우)
        # .installed 파일이 없거나 의존성 누락 가능성이 있으면 재설치
        NEED_INSTALL=true
        if [ -f "venv/.installed" ]; then
            # .installed 파일이 있으면 의존성 확인 (필수 패키지들)
            # Pillow, deep-translator, fastapi 등 핵심 패키지 확인
            if $PIP_EXEC show deep-translator > /dev/null 2>&1 && \
               $PIP_EXEC show Pillow > /dev/null 2>&1 && \
               $PIP_EXEC show fastapi > /dev/null 2>&1; then
                NEED_INSTALL=false
                echo -e "${GREEN}✓ 의존성 이미 설치됨${NC}"
            else
                echo -e "${YELLOW}⚠ 일부 의존성이 누락된 것으로 보입니다. 재설치합니다...${NC}"
            fi
        fi
        
        if [ "$NEED_INSTALL" = true ]; then
            echo "📦 AI Service 의존성 설치 중..."
            $PIP_EXEC install --upgrade pip > /dev/null 2>&1
            if $PIP_EXEC install -r requirements.txt > /dev/null 2>&1; then
                touch venv/.installed
                echo -e "${GREEN}✓ 의존성 설치 완료${NC}"
            else
                echo -e "${RED}✗ 의존성 설치 실패${NC}"
                echo "   수동 설치: cd $AI_SERVICE_DIR && $PIP_EXEC install -r requirements.txt"
                echo "   또는 필수 패키지만 설치: cd $AI_SERVICE_DIR && $PIP_EXEC install Pillow deep-translator fastapi"
            fi
        fi
        
        # Kafka 포트 확인 및 설정 (강화된 검증)
        echo "   🔍 Kafka 포트 확인 및 검증 중..."
        KAFKA_PORT="9094"  # 기본값 (docker-compose-dev.yml의 기본 포트)
        KAFKA_PORT_VALIDATED=false
        
        # docker-compose-dev.yml에서 실제 Kafka 포트 확인
        DOCKER_COMPOSE_DEV="$PROJECT_ROOT/Docker/docker-compose-dev.yml"
        if [ -f "$DOCKER_COMPOSE_DEV" ]; then
            # docker-compose 파일에서 포트 매핑 추출 (예: "9094:9094" 또는 "9094:9094/tcp")
            DETECTED_PORT=$(grep -A 5 "kafka:" "$DOCKER_COMPOSE_DEV" | grep -E "^\s+-\s+\"[0-9]+:[0-9]+\"" | head -1 | sed 's/.*"\([0-9]*\):.*/\1/' | tr -d ' ')
            if [ -n "$DETECTED_PORT" ] && [[ "$DETECTED_PORT" =~ ^[0-9]+$ ]]; then
                KAFKA_PORT="$DETECTED_PORT"
                echo "   ✅ Docker Compose에서 Kafka 포트 확인: $KAFKA_PORT"
                KAFKA_PORT_VALIDATED=true
            else
                echo -e "   ${YELLOW}⚠ Docker Compose에서 포트를 확인할 수 없어 기본값 사용: $KAFKA_PORT${NC}"
            fi
        else
            echo -e "   ${YELLOW}⚠ docker-compose-dev.yml을 찾을 수 없어 기본값 사용: $KAFKA_PORT${NC}"
        fi
        
        # 실제 Kafka가 실행 중인 포트 확인 (Docker 컨테이너 확인)
        if docker ps --filter "name=bbanana-kafka-dev" --format "{{.Names}}" | grep -q "bbanana-kafka-dev"; then
            # Docker 컨테이너의 포트 매핑 확인
            CONTAINER_PORT=$(docker port bbanana-kafka-dev 2>/dev/null | grep "9094/tcp" | cut -d: -f2 | head -1 | tr -d ' ')
            if [ -n "$CONTAINER_PORT" ] && [[ "$CONTAINER_PORT" =~ ^[0-9]+$ ]]; then
                if [ "$CONTAINER_PORT" != "$KAFKA_PORT" ]; then
                    echo -e "   ${YELLOW}⚠ 포트 불일치 감지: docker-compose($KAFKA_PORT) vs 실행중인 컨테이너($CONTAINER_PORT)${NC}"
                    echo -e "   ${YELLOW}⚠ 실행 중인 컨테이너의 포트($CONTAINER_PORT)를 사용합니다${NC}"
                fi
                KAFKA_PORT="$CONTAINER_PORT"
                echo "   ✅ 실행 중인 Kafka 컨테이너에서 포트 확인: $KAFKA_PORT"
                KAFKA_PORT_VALIDATED=true
            else
                echo -e "   ${YELLOW}⚠ 실행 중인 Kafka 컨테이너에서 포트를 확인할 수 없습니다${NC}"
            fi
        else
            echo -e "   ${YELLOW}⚠ Kafka 컨테이너가 실행 중이 아닙니다 (서비스 시작 후 확인 예정)${NC}"
        fi
        
        # 포트 매핑 일관성 검증
        if [ "$KAFKA_PORT_VALIDATED" = true ]; then
            echo "   📋 Kafka 포트 매핑 검증 완료:"
            echo "      - Docker Compose 설정: $DOCKER_COMPOSE_DEV"
            echo "      - 확인된 포트: $KAFKA_PORT"
            echo "      - 사용할 포트: localhost:$KAFKA_PORT"
        else
            echo -e "   ${YELLOW}⚠ Kafka 포트 검증 실패 - 기본값($KAFKA_PORT) 사용${NC}"
        fi
        
        # 포트 연결 테스트
        echo "   🔍 Kafka 포트 $KAFKA_PORT 연결 테스트 중..."
        if nc -z localhost "$KAFKA_PORT" 2>/dev/null || timeout 2 bash -c "echo > /dev/tcp/localhost/$KAFKA_PORT" 2>/dev/null; then
            echo -e "   ${GREEN}✓ Kafka 포트 $KAFKA_PORT 연결 가능${NC}"
        else
            echo -e "   ${YELLOW}⚠ Kafka 포트 $KAFKA_PORT 연결 불가 (서비스 시작 후 재시도 예정)${NC}"
            echo -e "   ${YELLOW}   💡 Kafka가 시작되지 않았거나 포트 매핑이 잘못되었을 수 있습니다${NC}"
            echo -e "   ${YELLOW}   💡 확인: docker ps | grep kafka${NC}"
        fi
        
        # .env 파일이 없으면 기본값으로 생성
        if [ ! -f ".env" ]; then
            echo "   📝 .env 파일 생성 중..."
            # application.yml에서 API 키 가져오기 (있는 경우)
            BACKEND_YML="$PROJECT_ROOT/backend/src/main/resources/application.yml"
            REPLICATE_IMAGE_KEY=""
            REPLICATE_VIDEO_KEY=""
            
            if [ -f "$BACKEND_YML" ]; then
                # application.yml에서 API 키 추출
                REPLICATE_IMAGE_KEY=$(grep -A 1 "ai:" "$BACKEND_YML" | grep "api-key:" | head -1 | sed 's/.*api-key:.*${AI_IMAGE_API_KEY:\([^}]*\)}.*/\1/' | sed 's/.*api-key: *\(.*\)/\1/' | tr -d ' ')
                REPLICATE_VIDEO_KEY=$(grep -A 2 "ai:" "$BACKEND_YML" | grep -A 1 "video:" | grep "api-key:" | sed 's/.*api-key:.*${AI_VIDEO_API_KEY:\([^}]*\)}.*/\1/' | sed 's/.*api-key: *\(.*\)/\1/' | tr -d ' ')
            fi
            
            cat > ".env" << EOF
# Replicate API Keys
REPLICATE_IMAGE_API_KEY=${REPLICATE_IMAGE_KEY:-}
REPLICATE_VIDEO_API_KEY=${REPLICATE_VIDEO_KEY:-}

# Kafka 설정
KAFKA_BOOTSTRAP_SERVERS=localhost:${KAFKA_PORT}
KAFKA_TOPIC_REQUESTS=ai-generation-requests
KAFKA_TOPIC_RESULTS=ai-generation-results

# Database 설정 (선택사항)
DATABASE_URL=mysql+pymysql://root:bbanana1234@localhost:3308/bbanana?charset=utf8mb4

# Papago API 설정 (선택사항)
PAPAGO_CLIENT_ID=
PAPAGO_CLIENT_SECRET=
EOF
            echo "   ✅ .env 파일 생성 완료 (Kafka 포트: $KAFKA_PORT)"
            if [ -n "$REPLICATE_IMAGE_KEY" ]; then
                echo "   ✅ application.yml에서 API 키 복사됨"
            else
                echo "   ⚠️  REPLICATE_IMAGE_API_KEY를 .env 파일에 설정해주세요"
            fi
        else
            echo "   ✅ .env 파일이 이미 존재합니다"
            
            # 기존 .env 파일의 Kafka 포트 확인 및 필요시 업데이트
            CURRENT_KAFKA_PORT=$(grep "^KAFKA_BOOTSTRAP_SERVERS=" .env 2>/dev/null | cut -d: -f2 | tr -d ' ' || echo "")
            if [ -n "$CURRENT_KAFKA_PORT" ]; then
                if [ "$CURRENT_KAFKA_PORT" != "$KAFKA_PORT" ]; then
                    echo -e "   ${YELLOW}⚠ .env 파일의 Kafka 포트가 올바르지 않습니다 (현재: $CURRENT_KAFKA_PORT, 올바른 포트: $KAFKA_PORT)${NC}"
                    echo "   🔧 .env 파일의 Kafka 포트를 업데이트 중..."
                    
                    # .env 파일 백업
                    cp .env .env.backup.$(date +%Y%m%d_%H%M%S) 2>/dev/null || true
                    
                    # 포트 업데이트 (sed 사용, 크로스 플랫폼 호환)
                    if [[ "$OSTYPE" == "darwin"* ]]; then
                        # macOS
                        sed -i '' "s|KAFKA_BOOTSTRAP_SERVERS=localhost:[0-9]*|KAFKA_BOOTSTRAP_SERVERS=localhost:${KAFKA_PORT}|g" .env
                    else
                        # Linux
                        sed -i "s|KAFKA_BOOTSTRAP_SERVERS=localhost:[0-9]*|KAFKA_BOOTSTRAP_SERVERS=localhost:${KAFKA_PORT}|g" .env
                    fi
                    
                    echo -e "   ${GREEN}✓ Kafka 포트 업데이트 완료: $KAFKA_PORT${NC}"
                else
                    echo -e "   ${GREEN}✓ .env 파일의 Kafka 포트가 올바릅니다: $KAFKA_PORT${NC}"
                fi
            else
                echo -e "   ${YELLOW}⚠ .env 파일에 KAFKA_BOOTSTRAP_SERVERS가 없습니다. 추가 중...${NC}"
                echo "" >> .env
                echo "# Kafka 설정" >> .env
                echo "KAFKA_BOOTSTRAP_SERVERS=localhost:${KAFKA_PORT}" >> .env
                echo -e "   ${GREEN}✓ Kafka 설정 추가 완료: localhost:${KAFKA_PORT}${NC}"
            fi
        fi
        
        # OS 감지 (크로스 플랫폼)
        IS_WINDOWS=false
        if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "win32" || "$OSTYPE" == "cygwin" ]] || [[ -n "$WINDIR" || -n "$COMSPEC" ]]; then
            IS_WINDOWS=true
        fi
        
        # 기존 로그 파일 백업 (있는 경우)
        LOG_FILE="$AI_SERVICE_DIR/ai-service.log"
        if [ -f "$LOG_FILE" ]; then
            mv "$LOG_FILE" "${LOG_FILE}.old" 2>/dev/null || true
        fi
        
        # 환경 변수로 Kafka 포트 전달 (최종 확인)
        export KAFKA_BOOTSTRAP_SERVERS="localhost:${KAFKA_PORT}"
        echo "   📋 AI Service 환경 변수 설정: KAFKA_BOOTSTRAP_SERVERS=$KAFKA_BOOTSTRAP_SERVERS"
        
        # 백그라운드로 실행 (크로스 플랫폼)
        echo "📦 AI Service 실행 중 (백그라운드)..."
        if [ "$IS_WINDOWS" = true ]; then
            # Windows: 직접 백그라운드 실행 (로그 리다이렉션 보장, 환경 변수 포함)
            (cd "$AI_SERVICE_DIR" && export KAFKA_BOOTSTRAP_SERVERS="localhost:${KAFKA_PORT}" && "$PYTHON_EXEC" main.py > "$LOG_FILE" 2>&1) &
            AI_SERVICE_PID=$!
            sleep 5
            # PID 확인 및 포트로 재확인
            if [ -n "$AI_SERVICE_PID" ]; then
                if command -v tasklist &> /dev/null; then
                    if ! tasklist /FI "PID eq $AI_SERVICE_PID" 2>/dev/null | grep -q "$AI_SERVICE_PID"; then
                        AI_SERVICE_PID=""
                    fi
                fi
                if command -v netstat &> /dev/null; then
                    PORT_PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
                    if [ -n "$PORT_PID" ] && [ "$PORT_PID" != "0" ]; then
                        AI_SERVICE_PID="$PORT_PID"
                    fi
                fi
            fi
        else
            # Linux/Mac: nohup 사용 (환경 변수 포함)
            (cd "$AI_SERVICE_DIR" && export KAFKA_BOOTSTRAP_SERVERS="localhost:${KAFKA_PORT}" && nohup "$PYTHON_EXEC" main.py > "$LOG_FILE" 2>&1) &
            AI_SERVICE_PID=$!
        fi
        
        # 실행 직후 로그 확인 (에러 감지)
        sleep 5
        
        # 로그 파일 확인 및 에러 체크
        if [ -f "$LOG_FILE" ] && [ -s "$LOG_FILE" ]; then
            # 성공 메시지 확인 (서버가 정상 시작되었는지)
            SERVER_STARTED=false
            if grep -iE "Uvicorn running|Application startup complete|Started server process" "$LOG_FILE" > /dev/null 2>&1; then
                SERVER_STARTED=true
            fi
            
            # Kafka 연결 에러 확인
            KAFKA_CONNECTION_ERROR=false
            if grep -iE "KafkaConnectionError|NoBrokersAvailable|ECONNREFUSED.*909[0-9]|Kafka initialization failed" "$LOG_FILE" > /dev/null 2>&1; then
                KAFKA_CONNECTION_ERROR=true
                echo -e "   ${RED}✗ Kafka 연결 에러 감지!${NC}"
                echo "   🔍 Kafka 연결 문제 진단 중..."
                
                # 잘못된 포트 사용 확인
                WRONG_PORT=$(grep -oE "localhost:909[0-9]" "$LOG_FILE" | head -1 | cut -d: -f2)
                if [ -n "$WRONG_PORT" ] && [ "$WRONG_PORT" != "$KAFKA_PORT" ]; then
                    echo -e "   ${RED}✗ 잘못된 Kafka 포트 감지: $WRONG_PORT (올바른 포트: $KAFKA_PORT)${NC}"
                    echo "   💡 해결 방법:"
                    echo "      1. .env 파일 확인: grep KAFKA_BOOTSTRAP_SERVERS $AI_SERVICE_DIR/.env"
                    echo "      2. .env 파일 수정: KAFKA_BOOTSTRAP_SERVERS=localhost:$KAFKA_PORT"
                    echo "      3. AI 서비스 재시작"
                fi
                
                # 포트 연결 테스트
                echo "   🔍 Kafka 포트 $KAFKA_PORT 연결 재테스트..."
                if nc -z localhost "$KAFKA_PORT" 2>/dev/null || timeout 2 bash -c "echo > /dev/tcp/localhost/$KAFKA_PORT" 2>/dev/null; then
                    echo -e "   ${GREEN}✓ Kafka 포트 $KAFKA_PORT 연결 가능 (AI 서비스 재시작 필요)${NC}"
                else
                    echo -e "   ${RED}✗ Kafka 포트 $KAFKA_PORT 연결 불가${NC}"
                    echo "   💡 Kafka가 실행 중인지 확인: docker ps | grep kafka"
                fi
            fi
            
            # 실제 에러 확인 (경고는 제외)
            # "failed" 단독은 제외하고, 실제 에러 패턴만 확인
            REAL_ERROR=false
            if grep -iE "Traceback|Exception:|Error:|ModuleNotFoundError|ImportError|cannot import|syntax error|indentation error" "$LOG_FILE" > /dev/null 2>&1; then
                # 서버가 시작되었는데도 에러가 있으면 실제 에러로 간주
                if [ "$SERVER_STARTED" = false ]; then
                    REAL_ERROR=true
                fi
            fi
            
            # Kafka 연결 에러도 실제 에러로 간주
            if [ "$KAFKA_CONNECTION_ERROR" = true ]; then
                REAL_ERROR=true
            fi
            
            if [ "$REAL_ERROR" = true ] && [ "$SERVER_STARTED" = false ]; then
                echo -e "${RED}✗ AI Service 시작 중 에러 발생!${NC}"
                echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
                echo "로그 내용 (최근 50줄):"
                tail -n 50 "$LOG_FILE"
                echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
                echo -e "${YELLOW}⚠ AI Service를 건너뜁니다.${NC}"
                echo "   전체 로그 확인: cat $LOG_FILE"
                echo "   수동 실행 테스트: cd $AI_SERVICE_DIR && $PYTHON_EXEC main.py"
                AI_SERVICE_PID=""
            else
                if [ "$SERVER_STARTED" = true ]; then
                    echo -e "${GREEN}✓ AI Service 시작됨 (PID: $AI_SERVICE_PID)${NC}"
                    echo "  로그: $LOG_FILE"
                    echo "  URL: http://localhost:8001"
                else
                    # 서버 시작 메시지가 없지만 에러도 없으면 대기 중일 수 있음
                    echo -e "${YELLOW}⏳ AI Service 시작 대기 중...${NC}"
                    echo "  로그: $LOG_FILE"
                fi
            fi
        elif [ -f "$LOG_FILE" ] && [ ! -s "$LOG_FILE" ]; then
            echo -e "${YELLOW}⚠ 로그 파일이 비어있습니다. 프로세스가 즉시 종료되었을 수 있습니다.${NC}"
            echo "   수동 실행 테스트: cd $AI_SERVICE_DIR && $PYTHON_EXEC main.py"
            AI_SERVICE_PID=""
        else
            echo -e "${YELLOW}⚠ 로그 파일이 생성되지 않았습니다.${NC}"
            echo "   수동 실행 테스트: cd $AI_SERVICE_DIR && $PYTHON_EXEC main.py"
            AI_SERVICE_PID=""
        fi
        
        # AI Service가 시작될 때까지 대기 (PID가 있는 경우만)
        if [ -n "$AI_SERVICE_PID" ]; then
            echo "⏳ AI Service 준비 대기 중..."
            for i in {1..30}; do
                if command -v lsof &> /dev/null; then
                    if lsof -ti:8001 &>/dev/null 2>&1; then
                        echo -e "${GREEN}✓ AI Service 정상 동작 확인${NC}"
                        break
                    fi
                elif command -v netstat &> /dev/null; then
                    if netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING &>/dev/null; then
                        echo -e "${GREEN}✓ AI Service 정상 동작 확인${NC}"
                        break
                    fi
                fi
                if [ $i -eq 30 ]; then
                    echo -e "${YELLOW}⚠ AI Service 시작 확인 실패${NC}"
                    if [ -f "$LOG_FILE" ] && [ -s "$LOG_FILE" ]; then
                        echo "   최근 로그:"
                        tail -n 20 "$LOG_FILE"
                    fi
                    echo "   전체 로그 확인: tail -f $LOG_FILE"
                fi
                sleep 1
            done
        fi
    fi
else
    echo -e "${RED}✗ AI Service 디렉토리를 찾을 수 없습니다: $AI_SERVICE_DIR${NC}"
fi

echo ""

# 프론트엔드 시작
echo -e "${YELLOW}[3/4] 프론트엔드 서버 시작 중...${NC}"
# 프론트엔드 경로 계산
if [ "$IS_WINDOWS" = true ] && [ -n "$PY_CMD" ]; then
    set +e
    FRONTEND_DIR=$($PY_CMD -c "import os; print(os.path.abspath(os.path.join(r'$PROJECT_ROOT', 'frontend')))" 2>&1)
    PY_EXIT_CODE=$?
    set -e
    if [ $PY_EXIT_CODE -ne 0 ] || [ -z "$FRONTEND_DIR" ] || [ ! -d "$FRONTEND_DIR" ]; then
        FRONTEND_DIR="$(cd "$PROJECT_ROOT/frontend" && pwd 2>/dev/null || echo "$PROJECT_ROOT/frontend")"
    fi
else
    FRONTEND_DIR="$(cd "$PROJECT_ROOT/frontend" && pwd 2>/dev/null || echo "$PROJECT_ROOT/frontend")"
fi

cd "$FRONTEND_DIR" || {
    echo -e "${RED}✗ Frontend 디렉토리로 이동 실패: $FRONTEND_DIR${NC}"
    exit 1
}

# 포트는 이미 시작 부분에서 모두 해제했으므로 여기서는 확인만

# 의존성 확인
if [ ! -d "node_modules" ]; then
    echo "의존성 설치 중..."
    npm install
fi

# 프론트엔드 백그라운드 실행 (디버그 모드)
# NODE_OPTIONS='--inspect'로 Node.js 디버거 활성화 (기본 포트: 9229)
# Vite의 --debug 플래그로 상세 로깅 활성화
echo "🐛 프론트엔드 디버그 모드로 시작 중..."
NODE_OPTIONS='--inspect' npm run dev -- --debug > frontend.log 2>&1 &
FRONTEND_PID=$!
echo -e "${GREEN}✓ 프론트엔드 PID: $FRONTEND_PID${NC}"
echo "  로그: $FRONTEND_DIR/frontend.log"
echo "  URL: http://localhost:5173"
echo "  🐛 Node.js 디버거: chrome://inspect 또는 VS Code에서 디버그 연결 가능"

# 프론트엔드 대기
sleep 5

echo ""
echo -e "${GREEN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
echo -e "${GREEN}✓ 모든 서버가 정상적으로 시작되었습니다!${NC}"
echo -e "${GREEN}━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━${NC}"
echo ""
echo "📊 서비스 정보:"
echo "  • 프론트엔드: http://localhost:5173"
echo "  • 백엔드 API: http://localhost:8080/api"
echo "  • AI 서비스: http://localhost:8001"
echo "  • H2 콘솔: http://localhost:8080/api/h2-console"
echo ""
echo "🛠️  프로세스 정보:"
echo "  • 백엔드 PID: $BACKEND_PID"
if [ -n "$AI_SERVICE_PID" ]; then
    echo "  • AI 서비스 PID: $AI_SERVICE_PID"
fi
echo "  • 프론트엔드 PID: $FRONTEND_PID"
echo ""
echo "📝 로그 확인:"
echo "  • 백엔드: tail -f $BACKEND_DIR/backend.log"
if [ -n "$AI_SERVICE_PID" ]; then
    echo "  • AI 서비스: tail -f $AI_SERVICE_DIR/ai-service.log"
fi
echo "  • 프론트엔드: tail -f $FRONTEND_DIR/frontend.log"
echo ""
echo "🛑 서버 종료:"
if [ -n "$AI_SERVICE_PID" ]; then
    echo "  kill $BACKEND_PID $AI_SERVICE_PID $FRONTEND_PID"
else
    echo "  kill $BACKEND_PID $FRONTEND_PID"
fi
echo ""
echo -e "${YELLOW}[4/4] 브라우저에서 http://localhost:5173 접속하세요!${NC}"
echo ""
echo "🔗 접속 링크:"
echo "  • 메인 애플리케이션: http://localhost:5173"
echo "  • 관리자 로그인 페이지: http://localhost:5173/admin/login"
echo "  • 관리자 페이지: http://localhost:5173/admin"
echo ""

# PID 파일 저장
echo "$BACKEND_PID" > "$PROJECT_ROOT/.backend.pid"
if [ -n "$AI_SERVICE_PID" ]; then
    echo "$AI_SERVICE_PID" > "$PROJECT_ROOT/.ai-service.pid"
fi
echo "$FRONTEND_PID" > "$PROJECT_ROOT/.frontend.pid"

echo "프로세스가 백그라운드에서 실행 중입니다."
echo "종료하려면: ./stop-dev.sh"
