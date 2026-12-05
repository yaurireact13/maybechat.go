@echo off
REM FACE ID LOGIN - inicia el servidor HTTPS (puerto 8443)
cd /d "%~dp0backend"
if not exist .venv\Scripts\python.exe (
  echo Primero ejecuta instalar.bat
  exit /b 1
)
.venv\Scripts\python.exe run.py %*
