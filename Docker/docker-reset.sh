#!/bin/bash

# Docker Compose 리셋 스크립트
# 컨테이너를 중지하고, 볼륨과 캐시를 삭제한 후 다시 시작합니다.

set -e

# 색상 정의
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Docker 폴더로 이동
cd "$(dirname "$0")"

# 환경 선택 (기본값: dev)
ENV=${1:-dev}

if [ "$ENV" = "dev" ]; then
    COMPOSE_FILE="docker-compose-dev.yml"
    COMPOSE_PROJECT="bbanana-dev"
    echo -e "${YELLOW}개발 환경을 리셋합니다...${NC}"
elif [ "$ENV" = "prod" ]; then
    COMPOSE_FILE="docker-compose.yml"
    COMPOSE_PROJECT="bbanana"
    echo -e "${YELLOW}프로덕션 환경을 리셋합니다...${NC}"
else
    echo -e "${RED}잘못된 환경입니다. 'dev' 또는 'prod'를 사용하세요.${NC}"
    exit 1
fi

echo ""
echo -e "${GREEN}1. Docker Compose 컨테이너 중지 및 볼륨 삭제 중...${NC}"
# --volumes 옵션을 추가하여 Docker Compose가 관리하는 볼륨을 자동으로 삭제
docker compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" down --volumes --remove-orphans

echo ""
echo -e "${GREEN}2. 추가 정밀 청소 중...${NC}"
# 혹시 남아있을 수 있는 관련 볼륨들을 명시적으로 정리
if [ "$ENV" = "dev" ]; then
    # 다양한 네이밍 패턴에 대응
    docker volume ls -q | grep "bbanana.*mariadb" | xargs docker volume rm 2>/dev/null || true
    docker volume ls -q | grep "bbanana.*kafka" | xargs docker volume rm 2>/dev/null || true
    docker volume ls -q | grep "bbanana.*zookeeper" | xargs docker volume rm 2>/dev/null || true
else
    docker volume ls -q | grep "bbanana.*mariadb" | xargs docker volume rm 2>/dev/null || true
    docker volume ls -q | grep "bbanana.*kafka" | xargs docker volume rm 2>/dev/null || true
    docker volume ls -q | grep "bbanana.*zookeeper" | xargs docker volume rm 2>/dev/null || true
fi

echo ""
echo -e "${GREEN}3. 사용하지 않는 이미지 및 캐시 정리 중...${NC}"
docker system prune -f

echo ""
echo -e "${GREEN}4. Docker Compose 컨테이너 시작 중...${NC}"
docker compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" up -d

echo ""
echo -e "${GREEN}5. 컨테이너 상태 확인 중...${NC}"
sleep 5
docker compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" ps

echo ""
echo -e "${GREEN}✅ 리셋 완료!${NC}"
echo ""
echo "컨테이너 로그 확인:"
echo "  docker compose -f $COMPOSE_FILE -p $COMPOSE_PROJECT logs -f"
echo ""
echo "MariaDB 접속:"
if [ "$ENV" = "dev" ]; then
    echo "  mysql -h localhost -P 3306 -u root -proot"
    echo "  또는: mysql -h localhost -P 3306 -u bbanana -pbbanana"
    echo "  데이터베이스: bbanana_dev"
else
    echo "  mysql -h localhost -P 3306 -u root -proot"
    echo "  또는: mysql -h localhost -P 3306 -u bbanana -pbbanana"
    echo "  데이터베이스: bbanana"
fi
echo ""
echo "Kafka 접속:"
echo "  kafka-console-consumer --bootstrap-server localhost:9094 --topic ai-generation-requests"

