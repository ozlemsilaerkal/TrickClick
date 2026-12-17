@echo off
REM TrickClick baslatma dosyasi: cift tiklayinca uygulamayi acar.
REM Bu pencere acik kaldigi surece site calisir; kapatinca durur.
cd /d "%~dp0"
call venv\Scripts\activate
streamlit run app.py
pause
