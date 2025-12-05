@echo off
echo 포트 8000 사용 중인 프로세스 종료 중...
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":8000" ^| findstr "LISTENING"') do (
    echo PID %%a 종료 중...
    taskkill /F /PID %%a
)
echo 완료!

