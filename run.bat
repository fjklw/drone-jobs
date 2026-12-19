@echo off
rem 드론·방산 채용 공고 수집 -> output\채용공고.xlsx (PC 에서 엑셀이 필요할 때 수동 실행)
chcp 65001 >nul
cd /d "%~dp0"
if not exist ".venv\Scripts\python.exe" (
    echo [!] setup.bat 을 먼저 실행하세요.
    pause
    exit /b 1
)
set PYTHONIOENCODING=utf-8
".venv\Scripts\python.exe" -m jobs.main
if errorlevel 1 (
    echo [!] 수집에 실패했습니다. logs 폴더를 확인하세요.
)
start "" "output\채용공고.xlsx"
timeout /t 5 >nul
