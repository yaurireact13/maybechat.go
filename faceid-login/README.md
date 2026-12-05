# FACE ID LOGIN

Inicio de sesión con **contraseña** o **reconocimiento facial real** (con detección de vida), para Windows, macOS, Linux y celulares (Chrome / Safari). Probado con la idea de usar una cámara USB **Micronics Magnus MIC W701 (2K QHD)**, aunque funciona con cualquier webcam UVC.

## Arquitectura

```
Navegador (PC o celular)                       Servidor local (Python)
┌─────────────────────────────┐   HTTPS   ┌──────────────────────────────────────┐
│ React + TypeScript (Vite)   │ ───────▶ │ FastAPI                              │
│ • getUserMedia: cámara USB  │  JPEG     │ • YuNet  → detección + 5 puntos      │
│   o cámara frontal          │  ~8 fps   │ • SFace  → embedding 128-D (ArcFace) │
│ • selector de cámara        │ ◀─────── │ • Liveness: reto aleatorio de giros  │
│ • guía circular de escaneo  │  estado   │ • Argon2id, sesiones, bloqueo        │
│ • NO decide nada            │           │ • AES-256-GCM (+DPAPI en Windows)    │
└─────────────────────────────┘           │ • SQLite: usuarios, plantillas,      │
                                          │   sesiones, auditoría                │
                                          └──────────────────────────────────────┘
```

**Por qué esta arquitectura:**

- **OpenCV YuNet + SFace** en lugar de dlib o InsightFace: se instalan con `pip` en Windows sin compiladores C++ ni CUDA, funcionan en CPU en tiempo real y SFace es un modelo de reconocimiento de la familia ArcFace. *No* es una comparación de imágenes: se comparan vectores biométricos de 128 dimensiones (similitud coseno). En las pruebas, dos fotos distintas de la misma persona dan 0,74 y personas diferentes dan ≤ 0,23 (umbral: 0,42).
- **La cámara la abre el navegador**, no Python. Así funciona igual con la USB de la PC y con la cámara frontal del celular, y el usuario elige la cámara. Toda la decisión biométrica se toma en el **backend**.
- **HTTPS local obligatorio**: los navegadores solo dan acceso a la cámara en HTTPS (o en `http://localhost`).

## Requisitos

| Software | Versión | Descarga |
|---|---|---|
| Python | 3.10 – 3.13 (64 bits) | https://www.python.org/downloads/ (marca «Add python.exe to PATH») |
| Node.js | 20.19+ (recomendado 22 LTS) | https://nodejs.org |
| Navegador | Chrome, Edge, Safari 16+, Firefox | — |

## Instalación en Windows (paso a paso)

1. Copia la carpeta `faceid-login` a tu PC (por ejemplo `C:\faceid-login`).
2. Conecta la **Micronics Magnus MIC W701** por USB. Windows la reconoce como cámara UVC estándar, sin drivers adicionales. Comprueba que aparece en *Configuración → Bluetooth y dispositivos → Cámaras*.
3. Haz doble clic en **`instalar.bat`**. Crea el entorno virtual, instala las dependencias, compila el frontend y descarga los modelos (~40 MB, con verificación SHA-256).
4. Haz doble clic en **`iniciar.bat`**. La consola mostrará:
   ```
   En esta PC:      https://localhost:8443
   En tu celular:   https://192.168.1.X:8443   (misma red Wi-Fi)
   ```
5. Abre **https://localhost:8443** en la PC. El navegador avisará que el certificado es autofirmado: pulsa *Configuración avanzada → Continuar*.
6. Crea tu cuenta (nombre + contraseña). **Por seguridad, la cuenta solo puede crearse desde la propia PC.**
7. En el panel, pulsa **Configurar Face ID**, confirma tu contraseña y sigue las indicaciones (frente, izquierda, derecha, arriba, frente).

Instalación manual (equivalente, también para macOS/Linux):

```bash
cd backend
```
```bash
python -m venv .venv
```
```bash
.venv\Scripts\activate
```
(en macOS/Linux: `source .venv/bin/activate`)
```bash
pip install -r requirements.txt
```
```bash
cd ../frontend && npm install && npm run build
```
```bash
cd ../backend && python run.py
```

Opciones de `run.py`: `--local` (solo esta PC), `--port 9443`, `--http` (sin HTTPS, solo localhost).

### Desarrollo del frontend con recarga en caliente

Con el backend en marcha (`python run.py`), en otra consola ejecuta `cd frontend && npm run dev` y abre http://localhost:5173. Vite reenvía `/api` al backend.

## Cámara Micronics Magnus MIC W701

- **Selección automática:** la primera vez, en la PC, la app elige la cámara cuyo nombre contiene *Micronics*, *Magnus* o *W701*. Recuerda tu elección y puedes cambiarla en cualquier momento con el selector bajo el círculo. Si conectas o desconectas una cámara, la lista se actualiza sola.
- **Resolución:** se piden 1280×720 a 30 fps. Los 2K no mejoran el reconocimiento y aumentarían la latencia; cada fotograma se reduce a 640 px antes de enviarse.
- **Diagnóstico desde Python** (descarta problemas de cable, driver o permisos):
  ```bash
  cd backend && .venv\Scripts\python tools\check_camera.py
  ```
  ```bash
  .venv\Scripts\python tools\check_camera.py --preview 0
  ```
  El primero lista índices y resoluciones reales (usa DirectShow en Windows). El segundo muestra una vista previa con detección, orientación, luz y nitidez en vivo.
- Consejos: colócala a la altura de los ojos, a 40–60 cm, con luz frontal y sin ventanas detrás.

## Uso desde el celular

1. PC y celular en la **misma red Wi-Fi**. Ejecuta `iniciar.bat` (sin `--local`).
2. En el celular abre la dirección `https://192.168.x.x:8443` que muestra la consola. Acepta el aviso del certificado y da permiso de cámara.
3. **Acceder con Face ID** usa la cámara frontal del celular. También puedes **registrar el rostro** desde el celular.

> Si Windows pregunta por el Firewall al iniciar, permite el acceso en **redes privadas**.

### Iniciar sesión en el celular usando la cámara USB de la PC

Un navegador del celular **no puede ver** una cámara conectada a la PC, y esta app no lo finge. En su lugar implementa un flujo seguro de verificación cruzada:

1. En el celular: **Usar la cámara de mi PC** → aparece un código de 6 dígitos (válido 2 min, un solo uso).
2. En la PC: **Estación de cámara para el celular** → escribe el código. La PC muestra qué dispositivo lo pidió (navegador, sistema, IP) y te pregunta si eres tú.
3. Verificas tu rostro con la cámara USB (reconocimiento + prueba de vida).
4. Solo el celular que creó la solicitud recibe la sesión: identificador secreto de 256 bits y la misma IP. La PC **no** obtiene sesión.

### Certificado sin advertencias (opcional, recomendado para iPhone)

Con [mkcert](https://github.com/FiloSottile/mkcert):

```bash
mkcert -install
```
```bash
mkcert -cert-file backend\data\certs\cert.pem -key-file backend\data\certs\key.pem localhost 127.0.0.1 192.168.1.X
```

Después instala la CA raíz de mkcert (`mkcert -CAROOT`) en el celular. En iOS: *Ajustes → General → Información → Ajustes de confianza de certificados*.

## Seguridad implementada

| Área | Implementación |
|---|---|
| Contraseñas | Argon2id (t=3, m=64 MiB, p=4, RFC 9106), rehash automático y tiempos igualados |
| Plantillas biométricas | Solo embeddings (hasta 15 vectores de 128 floats), **cifrados con AES-256-GCM** y ligados al usuario (AAD). Clave maestra en `data/master.key`, **protegida con DPAPI en Windows**, o en la variable `FACEID_MASTER_KEY` |
| Fotografías | **Nunca se guardan**: cada fotograma se analiza en memoria y se descarta |
| Datos biométricos en el frontend | Nunca se envían al navegador: solo estado (instrucción, recuadro del rostro, progreso) |
| Registro facial | Exige **verificar la contraseña actual** antes de encender la cámara; también para eliminar Face ID |
| Fuerza bruta | 5 fallos (contraseña o rostro) → bloqueo de 30 s que se duplica hasta 15 min, por IP y por cuenta |
| Sesiones | Token aleatorio de 256 bits (en la BD solo su SHA-256); cookie `HttpOnly`, `Secure`, `SameSite=Strict`; caducidad por inactividad (30 min) y absoluta (12 h); cambiar la contraseña cierra las demás sesiones |
| CSRF | Cabecera `X-FaceID-Request` obligatoria + verificación de `Origin` + SameSite=Strict |
| Cabeceras | CSP estricta (sin scripts en línea), `frame-ancestors 'none'`, `nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy` (solo cámara), `Cache-Control: no-store` en la API |
| Alta inicial | Solo desde `127.0.0.1`, para que nadie en tu Wi-Fi pueda reclamar la cuenta antes que tú |
| Auditoría | Registro de accesos, fallos, bloqueos y cambios (visible en el panel) |

### Detección de vida (anti-suplantación): qué cubre y qué no

El servidor exige un **reto activo aleatorio**: frente, luego 2 de {izquierda, derecha, arriba} en orden aleatorio, y de nuevo frente, en menos de 30 s. Además:

1. **Paralaje 3D:** el giro se mide por el desplazamiento de la punta de la nariz respecto a los ojos. Una foto plana inclinada o rotada no produce ese desplazamiento (comprobado en las pruebas: una foto que se mueve se queda en el paso de giro con progreso 0).
2. **Consistencia de identidad** en cada fotograma: impide alternar fotos de distintos ángulos o de distintas personas.
3. **Coincidencia biométrica en todo el recorrido** (mediana ≥ umbral y ≥ 75 % de fotogramas), no solo en uno.
4. **Fotogramas idénticos** (imagen estática o vídeo inyectado congelado) → rechazo.
5. **Continuidad espacial** (saltos bruscos del rostro) y **un único rostro** en escena.

**Limitación honesta:** la MIC W701 es una cámara RGB, sin sensor de profundidad ni infrarrojo como Windows Hello o el Face ID de Apple. Este sistema resiste fotos impresas, fotos en pantalla y vídeos pregrabados (no conocen el orden del reto). **No** garantiza resistencia frente a máscaras 3D realistas ni frente a *deepfakes* en tiempo real inyectados como cámara virtual. Úsalo como comodidad con la contraseña como respaldo, no como única protección de activos críticos. Para ese nivel se necesita hardware IR/3D o un modelo anti-spoofing pasivo certificado (ISO 30107-3).

## Ajustes (variables de entorno)

| Variable | Por defecto | Descripción |
|---|---|---|
| `FACEID_MATCH_THRESHOLD` | 0.42 | Similitud mínima. Súbela (0.48) para ser más estricto y bájala con cuidado si te rechaza con mala luz |
| `FACEID_YAW_TURN` | 0.22 | Cuánto hay que girar la cabeza a izquierda o derecha |
| `FACEID_PITCH_UP` | 0.07 | Cuánto hay que mirar hacia arriba |
| `FACEID_CHALLENGE_TIMEOUT` | 30 | Segundos para completar el reto de acceso |
| `FACEID_LOGIN_CHALLENGE_STEPS` | 2 | Movimientos aleatorios en el acceso (1–3) |
| `FACEID_MAX_FAILURES` | 5 | Fallos antes del bloqueo |
| `FACEID_SESSION_IDLE_MINUTES` | 30 | Cierre de sesión por inactividad |
| `FACEID_PORT` | 8443 | Puerto HTTPS |
| `FACEID_MASTER_KEY` | — | Clave AES de 32 bytes en base64 (alternativa a `master.key`) |

Ejemplo en PowerShell: `$env:FACEID_MATCH_THRESHOLD="0.48"; .\iniciar.bat`

## Pruebas

```bash
cd backend && pip install -r requirements-dev.txt && pytest -v
```

o `probar.bat` en Windows. Hay **36 pruebas** y la detección y el reconocimiento son **reales**: YuNet y SFace analizan fotografías de dos personas distintas (`tests/fixtures`). Cubren:

- contraseña correcta e incorrecta, bloqueo tras 5 fallos, alta solo local y contraseña débil;
- protección de rutas, cookie falsificada, CSRF/Origin, caducidad por inactividad y revocación de sesiones;
- registro facial con los 5 ángulos; acceso con **otra foto** de la misma persona; **rechazo de otra persona**; rechazo sin registro; bloqueo tras fallos faciales; orden aleatorio del reto;
- suplantación: foto estática repetida, foto movida sin giro 3D, cambio de rostro durante el reto (acceso y registro), varios rostros, sin rostro, imagen oscura;
- plantillas cifradas en reposo, ligadas al usuario y a prueba de manipulación; ninguna imagen en disco;
- emparejamiento celular ↔ PC (flujo completo, código de un solo uso, rechazo de otro rostro, bloqueo por códigos erróneos);
- geometría de la orientación (la rotación de una foto no cambia yaw/pitch).

Como una foto no puede girar la cabeza, en las pruebas de flujo completo **solo la orientación** se simula; la detección y la biometría son reales.

`tests/e2e_server.py` permite pruebas de navegador con una cámara virtual de Chromium. Se verificó: alta, login, Face ID sin registro, registro, acceso, rechazo de otra persona, celular emulado con la cámara de la PC y diseño sin desbordamiento horizontal a 320, 375, 430, 768, 1024 y 1440 px.

> **Pendiente de verificar en tu equipo:** no pude probar físicamente tu MIC W701 ni un celular real, ni hacer giros de cabeza reales. Los umbrales de giro (`FACEID_YAW_TURN`, `FACEID_PITCH_UP`) están calculados geométricamente; si te cuesta completar un paso, usa `tools/check_camera.py --preview 0` para ver tus valores reales y ajústalos.

## Solución de problemas

| Problema | Solución |
|---|---|
| «Permiso de cámara denegado» | Icono del candado en la barra de direcciones → Cámara → Permitir, y recarga. En Windows: *Configuración → Privacidad → Cámara* → permitir a las aplicaciones de escritorio y al navegador |
| «La cámara está en uso» | Cierra Zoom, Teams, OBS, la app Cámara de Windows u otras pestañas que la usen |
| No aparece la Micronics en la lista | Prueba otro puerto USB (mejor directo, sin hub). Revisa el Administrador de dispositivos → Cámaras. Ejecuta `tools/check_camera.py` |
| Imagen negra | Algunas webcams tienen una tapa de privacidad o un interruptor; desconéctala y vuelve a conectarla |
| El celular no abre la página | Misma red Wi-Fi; permite Python en el Firewall (redes privadas); usa `https://` y la IP que muestra la consola |
| Safari/iPhone no muestra la cámara | Usa Safari 16+ y HTTPS; si persiste, instala el certificado con mkcert (ver arriba) |
| «Acércate», «Iluminación insuficiente», «Borrosa» | Son controles de calidad: acércate, enciende una luz frontal o limpia la lente |
| Siempre «No se pudo reconocer tu rostro» | Vuelve a registrar Face ID con la misma luz y posición habituales; si persiste, baja `FACEID_MATCH_THRESHOLD` a 0.38 |
| Error al descargar los modelos | Descárgalos manualmente (ver `backend/models/README.md`) |
| `pip install opencv-python` falla | Usa Python de 64 bits, entre 3.10 y 3.13 |
| `npm run build` falla | Actualiza Node.js a 20.19+ o 22 LTS |
| Olvidé la contraseña | Detén el servidor y borra `backend/data/` (se pierden la cuenta y Face ID); vuelve a iniciar y crea la cuenta |

## Estructura

```
faceid-login/
├── instalar.bat · iniciar.bat · probar.bat
├── backend/
│   ├── run.py                    # arranque HTTPS (+ certificado local)
│   ├── requirements.txt
│   ├── app/
│   │   ├── main.py               # FastAPI, CSRF, cabeceras de seguridad, estáticos
│   │   ├── config.py             # configuración (FACEID_*)
│   │   ├── db.py                 # SQLite: users, face_templates, sessions, auth_failures, access_events
│   │   ├── security.py           # Argon2id, sesiones, bloqueo, auditoría
│   │   ├── crypto.py             # AES-256-GCM + DPAPI
│   │   ├── liveness.py           # retos y detección de vida
│   │   ├── context.py            # estado, dependencias, emparejamiento remoto
│   │   ├── certs.py              # certificado autofirmado (LAN)
│   │   ├── vision/engine.py      # YuNet + SFace, calidad de imagen
│   │   ├── vision/pose.py        # orientación por paralaje
│   │   ├── vision/models.py      # descarga con SHA-256
│   │   └── routes/               # auth, face, account, remote
│   ├── tools/check_camera.py     # diagnóstico de la cámara USB
│   └── tests/                    # pytest (36 pruebas) + servidor E2E
└── frontend/
    ├── src/lib/                  # api, camera (selección/hot-plug), router, theme
    ├── src/components/           # FaceScanner, CameraSelect, UI, iconos
    └── src/pages/                # Login, FaceLogin, Enroll, Dashboard, Setup, Station, Remote
```
