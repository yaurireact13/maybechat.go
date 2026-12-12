# YAPEVOICE BUSINESS

App Android (Kotlin + Jetpack Compose) que **lee en voz alta los pagos recibidos por Yape / Plin** a partir de las
notificaciones del propio teléfono. 100 % local y gratuita: sin servidores, sin cuentas, sin APIs de pago, sin Firebase/Supabase.

> **Aviso importante**
> YAPEVOICE BUSINESS lee las notificaciones recibidas en tu dispositivo. No verifica directamente las transacciones bancarias
> ni garantiza que una notificación represente un abono confirmado.
>
> Proyecto independiente. No está afiliado, respaldado ni patrocinado por Yape, Plin, el BCP ni ninguna entidad financiera.

## Estado real del proyecto (léelo antes de usarla)

| Qué | Estado |
|---|---|
| Compila (`assembleDebug`, `assembleRelease`) | ✅ Verificado en esta sesión |
| 74 pruebas JVM/Robolectric (parser, voz, cola, dedup, estadísticas, CSV, flujos de interfaz, 5 anchos de pantalla) | ✅ 0 fallos |
| Lint (`lintDebug`) | ✅ 0 errores, 18 avisos (mayormente actualizaciones de librerías) |
| Probada en un teléfono o emulador real | ❌ **No.** El entorno de desarrollo no tenía emulador (sin KVM) ni dispositivo. |
| Formato real de las notificaciones de Yape/Plin | ⚠️ **No verificado.** El analizador se escribió con formatos plausibles en español; cada banco/versión puede variar. |
| Nombres de paquete por defecto (`com.bcp.innovacxion.yapeapp`, `pe.com.interbank.mobilebanking`, `com.bbva.nxt_peru`) | ⚠️ **No verificados** en dispositivos reales. Se editan en *Configuración → Aplicaciones compatibles*. |
| APK release | Firmado con una **llave efímera de compilación** (ver «Firma»). Sirve para probar; para distribuir usa tu propia llave. |

Qué significa en la práctica: instala el APK, concede el acceso a notificaciones, recibe un pago real o de prueba y revisa en
*Configuración → Paquetes detectados en este teléfono* que el paquete de tu app aparezca. Si el formato de tu notificación no se
reconoce, usa *Probar analizador de notificaciones* (pega el texto y mira cómo se interpreta) o crea un **formato personalizado**
con una expresión regular.

## Funciones

- **Lector de notificaciones** (`NotificationListenerService`): detecta por **paquete Android**, nunca por el nombre. Ignora resúmenes de grupo y notificaciones persistentes.
- **Analizador adaptable**: nombre, importe, moneda, fecha/hora, texto original y app de origen. Nunca inventa importes ni nombres; si el formato es desconocido, guarda el texto original, avisa y **no suma** ese registro. Distingue pagos recibidos de enviados, solicitudes, fallos y promociones. Formatos personalizados con `(?<amount>…)` y protección contra ReDoS.
- **Voz** (`TextToSpeech`): cola sin solapamientos, modos *en orden / el más nuevo primero / interrumpir*, leer nombre/importe/moneda/app, velocidad, selección de voz en español, probar voz, repetir último, silencio temporal, canal de audio (medios/notificación/alarma), aviso sonoro generado por código.
- **Historial** (Room): búsqueda por nombre o importe, filtros Hoy/Ayer/Todo/fecha, borrar uno o todo, exportar **CSV** (UTF‑8 con BOM, neutraliza inyección de fórmulas), compartir resumen diario, deduplicación (clave SHA‑256 + ventana de 5 s), persiste tras reinicios.
- **Resumen diario**: total, cantidad, promedio, último, máximo, comparación con el día anterior, gráfico por hora, cambio de día automático. Solo suma registros reconocidos.
- **Configuración completa** y **guía** de permisos: acceso a notificaciones, voz en español, optimización de batería, autoarranque (atajos por fabricante) y nota de *ajustes restringidos* de Android 13+ para APK instalados fuera de Play Store.
- **Tema** claro/oscuro/sistema, verde‑negro‑blanco, diseño adaptable de 320 dp a tableta.

## Privacidad y seguridad

- **Sin permiso `INTERNET`** (comprobado con `aapt2 dump badging`): la app no puede enviar nada por red. Permisos: solo `VIBRATE` y `WAKE_LOCK`.
- No pide ni guarda contraseñas, claves ni datos bancarios. No transfiere dinero.
- `allowBackup=false` y reglas de extracción de datos que excluyen todo: nada sale en copias de seguridad.
- Datos únicamente en Room/DataStore dentro del almacenamiento privado de la app. Compartir CSV/resumen es siempre una acción explícita del usuario.
- De los paquetes «detectados» solo se guarda el nombre del paquete y la etiqueta, nunca el contenido.

## Instalación (APK)

Los APK están en [`dist/`](dist) (suma SHA‑256 en `SHA256SUMS.txt`):

- `YAPEVOICE-BUSINESS-1.0.0-debug.apk` – firmado con la llave debug de Android.
- `YAPEVOICE-BUSINESS-1.0.0-release.apk` – minificado (R8), firmado con llave efímera. **No se probó el APK release en un dispositivo**; si algo falla solo ahí, revisa `app/proguard-rules.pro`.

1. Copia el APK al teléfono (Android 8.0 / API 26 o superior) y ábrelo; permite «instalar apps de esta fuente».
2. Abre la app → **Configuración → Permisos y guía** → *Acceso a notificaciones* → activa YAPEVOICE BUSINESS.
3. En Android 13+ si el interruptor sale bloqueado: *Info de la app → ⋮ → Permitir ajustes restringidos*, y vuelve a intentar.
4. Verifica la voz en español (guía → *Voz*) y desactiva la optimización de batería para la app.

Android o el fabricante pueden cerrar servicios en segundo plano (Xiaomi, Huawei, Oppo, Samsung…). La guía muestra los atajos, pero **no se puede garantizar** que el sistema nunca bloquee el lector.

## Compilar

Requisitos: JDK 17+ (probado con 21), Android SDK (platform 36, build‑tools 36.0.0). Android Studio reciente abre la carpeta `yapevoice-business` directamente.

```bash
cd yapevoice-business
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # ajusta la ruta; Android Studio lo crea solo
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # 74 pruebas
./gradlew :app:lintDebug
./gradlew :app:assembleRelease      # sin keystore.properties sale SIN firmar
```

### Firma de release

Crea tu propia llave y un `keystore.properties` en la raíz del proyecto (ya está en `.gitignore`; **nunca lo subas**):

```properties
storeFile=/ruta/segura/mi-llave.jks
storePassword=...
keyAlias=...
keyPassword=...
```

La llave con la que se firmó el APK release incluido fue generada para esta compilación y **no se entrega**: no podrás publicar actualizaciones firmadas con ella. Para distribuir firma con tu llave propia.

## Arquitectura

MVVM sin framework de DI (un `AppContainer` manual). Paquete `pe.yapevoice.business`:

| Carpeta | Contenido |
|---|---|
| `service/` | `PaymentNotificationListener`, `PaymentProcessor` (análisis → deduplicación → Room → voz), `NotificationExtractor`, `ReaderRuntime` |
| `parser/` | `PaymentParser`, `AmountParser` (importes en céntimos `Long`), `TextNormalizer`, `SafeRegex` |
| `speech/` | `SpeechManager`, `SpeechQueue`, `SpeechPhraseBuilder`, `ChimePlayer` |
| `data/` | Room (`PaymentEntity`, `PaymentDao`, `AppDatabase`), `PaymentRepository`, DataStore (`SettingsRepository`) |
| `stats/`, `export/`, `util/` | estadísticas, CSV/resumen, fechas, formato, compartir, guía por fabricante |
| `ui/` | Compose: inicio, historial, resumen, configuración, guía, laboratorio del analizador |

Pila: AGP 8.13.2, Kotlin 2.2.21, KSP, Compose BOM 2025.10.01, Room 2.8.4, DataStore 1.1.7, minSdk 26, target/compile 36.

## Pruebas

`app/src/test` (ejecutadas con Robolectric; **no** son pruebas en dispositivo real):

- Parser e importes, constructor de frases y cola de voz, procesador (deduplicación, pausa, silencio, formato desconocido), estadísticas, CSV, validación de paquetes.
- Flujos de interfaz sobre la app real (Room + DataStore): acceso faltante, pago entrante → inicio/historial, formato desconocido, pausar/activar, resumen, tema oscuro, persistencia al recrear la actividad.
- Renderizado a 320, 375, 430, 768 y 1024 dp con capturas (en `docs/screenshots`, generadas por Robolectric, no de un teléfono).

Limitaciones de las pruebas: el diálogo «Agregar aplicación» (ventana propia) no se conduce desde Robolectric; se prueba su validación aparte y el guardado/listado en el flujo de interfaz. La voz real (TTS) y el servicio de notificaciones del sistema no se pueden ejercitar sin dispositivo; se simulan mediante la tubería real de procesamiento.

## Capturas (Robolectric)

| Inicio | Pagos | Historial |
|---|---|---|
| ![](docs/screenshots/02_home_activo_vacio.png) | ![](docs/screenshots/03_home_con_pagos.png) | ![](docs/screenshots/04_historial.png) |

El total en algunas capturas aparece a medio contar porque la cifra se anima al cambiar.

## Licencia

Sin licencia definida todavía: elige una antes de publicar el código.
