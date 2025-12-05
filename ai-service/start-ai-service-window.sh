#!/bin/bash
# AI Service를 새 터미널 창에서 실행하는 스크립트 (Windows Git Bash용)

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

# venv 활성화
if [ -f "venv/Scripts/activate" ]; then
    source venv/Scripts/activate
elif [ -f "venv/bin/activate" ]; then
    source venv/bin/activate
else
    echo "❌ 가상 환경을 찾을 수 없습니다."
    exit 1
fi

echo "🤖 AI Service 시작 중..."
echo "경로: $(pwd)"
echo "Python: $(which python)"
echo ""

# Python으로 main.py 실행
python main.py

