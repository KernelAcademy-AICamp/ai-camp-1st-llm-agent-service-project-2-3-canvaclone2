#!/bin/bash

# Frontend 개발 서버 실행 스크립트

set -e

echo "🚀 BBANANA Frontend 개발 서버 시작 중..."

# 프로젝트 디렉토리로 이동
cd "$(dirname "$0")"

# Node.js 확인
if ! command -v node &> /dev/null; then
    echo "❌ Node.js가 설치되어 있지 않습니다."
    echo "   Node.js를 설치해주세요: https://nodejs.org/"
    exit 1
fi

echo "✅ Node.js 버전: $(node --version)"
echo "✅ npm 버전: $(npm --version)"

# 포트 5173 해제 (에러 무시)
echo ""
echo "🔍 포트 5173 확인 중..."
set +e  # 포트 확인 중에는 에러 무시
if command -v lsof &> /dev/null; then
    PID=$(lsof -ti:5173 2>/dev/null)
    if [ -n "$PID" ]; then
        echo "⚠️  포트 5173 사용 중인 프로세스 발견 (PID: $PID)"
        echo "   프로세스 종료 중..."
        kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        sleep 2
        if lsof -ti:5173 &>/dev/null; then
            kill -9 $PID 2>/dev/null
        fi
        echo "✅ 포트 5173 해제 완료"
    else
        echo "✅ 포트 5173 사용 가능"
    fi
elif command -v netstat &> /dev/null; then
    PID=$(netstat -ano 2>/dev/null | grep ":5173" | grep LISTENING | awk '{print $NF}' | head -n 1)
    if [ -n "$PID" ] && [ "$PID" != "0" ]; then
        echo "⚠️  포트 5173 사용 중인 프로세스 발견 (PID: $PID)"
        if command -v taskkill &> /dev/null; then
            taskkill /F /PID $PID 2>/dev/null
        else
            kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        fi
        sleep 2
        echo "✅ 포트 5173 해제 완료"
    else
        echo "✅ 포트 5173 사용 가능"
    fi
fi
set -e  # 다시 에러 체크 활성화

# 의존성 확인
if [ ! -d "node_modules" ]; then
    echo ""
    echo "📦 의존성 설치 중..."
    npm install
fi

# 개발 서버 실행
echo ""
echo "📦 Frontend 개발 서버 실행 중..."
echo "   포트: 5173"
echo "   URL: http://localhost:5173"
echo ""

npm run dev

