#!/bin/bash

# AI Service 종료 스크립트

echo "🛑 AI Service 종료 중..."

# 포트 8001 사용 중인 프로세스 찾기 및 종료
if command -v lsof &> /dev/null; then
    PID=$(lsof -ti:8001 2>/dev/null)
    if [ -n "$PID" ]; then
        echo "⚠️  포트 8001 사용 중인 프로세스 발견 (PID: $PID)"
        echo "   프로세스 종료 중..."
        kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        sleep 1
        if lsof -ti:8001 &>/dev/null; then
            kill -9 $PID 2>/dev/null
        fi
        echo "✅ AI Service 종료 완료"
    else
        echo "✅ AI Service가 실행 중이지 않습니다"
    fi
elif command -v netstat &> /dev/null; then
    PID=$(netstat -ano 2>/dev/null | grep ":8001" | grep LISTENING | awk '{print $NF}' | head -n 1)
    if [ -n "$PID" ] && [ "$PID" != "0" ]; then
        echo "⚠️  포트 8001 사용 중인 프로세스 발견 (PID: $PID)"
        if command -v taskkill &> /dev/null; then
            taskkill /F /PID $PID 2>/dev/null
        else
            kill $PID 2>/dev/null || kill -9 $PID 2>/dev/null
        fi
        sleep 1
        echo "✅ AI Service 종료 완료"
    else
        echo "✅ AI Service가 실행 중이지 않습니다"
    fi
else
    echo "⚠️  포트 확인 도구를 찾을 수 없습니다 (lsof 또는 netstat 필요)"
fi

