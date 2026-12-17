@echo off
REM TrickClick mobil uygulamasinin sunucusunu baslatir (http://localhost:8000)
cd /d "%~dp0"
call venv\Scripts\activate
python api.py
pause
