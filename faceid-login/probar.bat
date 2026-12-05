@echo off
REM FACE ID LOGIN - ejecuta las pruebas automaticas del backend
cd /d "%~dp0backend"
.venv\Scripts\python.exe -m pip install -q -r requirements-dev.txt
.venv\Scripts\python.exe -m pytest -v
