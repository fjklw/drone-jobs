@echo off
rem 최초 1회: 가상환경 + 패키지 설치 (자동 실행은 GitHub Actions 가 매일 함)
chcp 65001 >nul
cd /d "%~dp0"
if not exist ".venv\Scripts\python.exe" python -m venv .venv
".venv\Scripts\python.exe" -m pip install -q --disable-pip-version-check -r requirements.txt
echo 설치 완료. run.bat 으로 실행하세요.
pause
