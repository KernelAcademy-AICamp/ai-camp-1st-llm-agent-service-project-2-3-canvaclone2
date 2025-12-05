#!/bin/bash

# 포트를 사용하는 프로세스를 종료하는 함수 (맥/윈도우 호환)
# 사용법: kill_port <포트번호>

kill_port() {
    local port=$1
    
    if [ -z "$port" ]; then
        echo "❌ 포트 번호를 지정해주세요."
        return 1
    fi
    
    echo "🔍 포트 $port 사용 중인 프로세스 확인 중..."
    
    # 맥/리눅스: lsof 사용
    if command -v lsof &> /dev/null; then
        local pid=$(lsof -ti:$port 2>/dev/null)
        if [ -n "$pid" ]; then
            echo "⚠️  포트 $port 사용 중인 프로세스 발견 (PID: $pid)"
            echo "   프로세스 종료 중..."
            kill $pid 2>/dev/null || kill -9 $pid 2>/dev/null
            sleep 1
            # 확인
            if lsof -ti:$port &>/dev/null; then
                echo "   강제 종료 중..."
                kill -9 $pid 2>/dev/null
            fi
            echo "✅ 포트 $port 해제 완료"
            return 0
        fi
    fi
    
    # 윈도우 (Git Bash/WSL): netstat 사용
    if command -v netstat &> /dev/null; then
        # 윈도우 netstat 형식: netstat -ano | findstr :PORT
        local pid=$(netstat -ano 2>/dev/null | grep ":$port" | grep LISTENING | awk '{print $NF}' | head -n 1)
        if [ -n "$pid" ] && [ "$pid" != "0" ]; then
            echo "⚠️  포트 $port 사용 중인 프로세스 발견 (PID: $pid)"
            echo "   프로세스 종료 중..."
            # 윈도우: taskkill 사용
            if command -v taskkill &> /dev/null; then
                taskkill /F /PID $pid 2>/dev/null
            else
                kill $pid 2>/dev/null || kill -9 $pid 2>/dev/null
            fi
            sleep 1
            echo "✅ 포트 $port 해제 완료"
            return 0
        fi
    fi
    
    echo "✅ 포트 $port는 사용 중이 아닙니다."
    return 0
}

# 직접 실행된 경우
if [ "${BASH_SOURCE[0]}" = "${0}" ]; then
    if [ $# -eq 0 ]; then
        echo "사용법: $0 <포트번호>"
        exit 1
    fi
    kill_port "$1"
fi

