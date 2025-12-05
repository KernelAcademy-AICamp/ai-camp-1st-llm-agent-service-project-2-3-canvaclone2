#!/bin/bash

# Docker Compose 중지 스크립트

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
    echo -e "${YELLOW}개발 환경을 중지합니다...${NC}"
elif [ "$ENV" = "prod" ]; then
    COMPOSE_FILE="docker-compose.yml"
    COMPOSE_PROJECT="bbanana"
    echo -e "${YELLOW}프로덕션 환경을 중지합니다...${NC}"
else
    echo "잘못된 환경입니다. 'dev' 또는 'prod'를 사용하세요."
    exit 1
fi

echo ""
echo -e "${GREEN}Docker Compose 컨테이너 중지 중...${NC}"
docker-compose -f "$COMPOSE_FILE" -p "$COMPOSE_PROJECT" down

echo ""
echo -e "${GREEN}✅ 중지 완료!${NC}"

