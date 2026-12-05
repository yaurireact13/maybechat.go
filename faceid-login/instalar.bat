@echo off
REM FACE ID LOGIN - instalación en Windows (requiere Python 3.10-3.13 y Node.js 20.19+)
setlocal
cd /d "%~dp0"
echo.
echo [1/4] Creando entorno virtual de Python...
py -3 -m venv backend\.venv || python -m venv backend\.venv || goto :error
echo [2/4] Instalando dependencias del backend...
backend\.venv\Scripts\python.exe -m pip install --upgrade pip || goto :error
backend\.venv\Scripts\python.exe -m pip install -r backend\requirements.txt || goto :error
echo [3/4] Instalando y compilando el frontend...
pushd frontend
call npm install || (popd & goto :error)
call npm run build || (popd & goto :error)
popd
echo [4/4] Descargando modelos de reconocimiento facial...
pushd backend
.venv\Scripts\python.exe -c "from app.config import Settings; from app.vision.models import ensure_models; ensure_models(Settings().models_dir)" || (popd & goto :error)
popd
echo.
echo Instalacion completada. Ejecuta iniciar.bat
exit /b 0
:error
echo.
echo ERROR durante la instalacion. Revisa el mensaje anterior y la seccion "Solucion de problemas" del README.
exit /b 1
