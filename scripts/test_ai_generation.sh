#!/bin/bash
# AI 생성 테스트 스크립트
# 실제로 생성 버튼을 눌러서 테스트합니다.

set -e

echo "🧪 AI 생성 테스트 시작..."

# 환경 변수 로드
if [ -f .env ]; then
    export $(cat .env | grep -v '^#' | xargs)
fi

# 백엔드 API URL
BACKEND_URL="${BACKEND_URL:-http://localhost:8080}"

# 테스트용 사용자 정보 (실제 사용자로 로그인 필요)
echo "📝 테스트 요청 생성..."

# curl로 직접 API 호출 테스트
RESPONSE=$(curl -s -X POST "${BACKEND_URL}/api/generate" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer ${TEST_TOKEN:-}" \
  -d '{
    "mode": "image",
    "prompt": "a beautiful sunset over the ocean, test image",
    "model": "nano-banana-pro",
    "aspectRatio": "16:9"
  }' || echo "ERROR")

if [[ "$RESPONSE" == *"requestId"* ]]; then
    echo "✅ 생성 요청 성공!"
    REQUEST_ID=$(echo "$RESPONSE" | grep -o '"requestId":"[^"]*' | cut -d'"' -f4)
    echo "Request ID: $REQUEST_ID"
    
    # Job 상태 확인
    echo "⏳ Job 상태 확인 중..."
    sleep 2
    
    STATUS=$(curl -s -X GET "${BACKEND_URL}/api/jobs/${REQUEST_ID}" \
      -H "Authorization: Bearer ${TEST_TOKEN:-}" | grep -o '"status":"[^"]*' | cut -d'"' -f4 || echo "unknown")
    
    echo "Status: $STATUS"
    
    if [ "$STATUS" == "queued" ] || [ "$STATUS" == "running" ]; then
        echo "✅ Job이 정상적으로 생성되었습니다!"
    else
        echo "⚠️  Job 상태가 예상과 다릅니다: $STATUS"
    fi
else
    echo "❌ 생성 요청 실패!"
    echo "Response: $RESPONSE"
    exit 1
fi

echo "✅ 테스트 완료!"

