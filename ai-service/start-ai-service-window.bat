@echo off
REM AI Service를 새 터미널 창에서 실행하는 배치 스크립트

cd /d "%~dp0"

REM venv 활성화
if exist "venv\Scripts\activate.bat" (
    call venv\Scripts\activate.bat
) else (
    echo ❌ 가상 환경을 찾을 수 없습니다.
    pause
    exit /b 1
)

REM Python으로 main.py 실행
echo 🤖 AI Service 시작 중...
echo 경로: %CD%
echo Python: %PYTHON_EXECUTABLE%
echo.

python main.py

pause

