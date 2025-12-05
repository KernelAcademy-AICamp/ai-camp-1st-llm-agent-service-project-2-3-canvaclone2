#!/bin/bash

# Docker Compose 시작 스크립트

set -e

# 색상 정의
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
    echo -e "${YELLOW}개발 환경을 시작합니다...${NC}"
elif [ "$ENV" = "prod" ]; then
    COMPOSE_FILE="docker-compose.yml"
    COMPOSE_PROJECT="bbanana"
    echo -e "${YELLOW}프로덕션 환경을 시작합니다...${NC}"
else
    echo "잘못된 환경입니다. 'dev' 또는 'prod'를 사용하세요."
    exit 1
fi

echo ""
echo -e "${GREEN}Docker Compose 컨테이너 시작 중...${NC}"
docker compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" up -d

echo ""
echo -e "${GREEN}컨테이너 상태 확인 중...${NC}"
sleep 3
docker compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" ps

echo ""
echo -e "${GREEN}✅ 시작 완료!${NC}"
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
echo "  kafka-console-consumer --bootstrap-server localhost:9092 --topic ai-generation-requests"

