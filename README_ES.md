# BrowLab — prototipo Android 0.2.0

BrowLab es un proyecto Android de cámara-espejo y análisis facial local. La primera entrega conecta CameraX con MediaPipe Face Landmarker y dibuja un perímetro preliminar para cada ceja usando puntos faciales de referencia.

## Qué incluye esta versión

- Cámara frontal como espejo y captura fija de alta resolución con flash de pantalla.
- La captura fija permanece temporalmente en memoria para el siguiente módulo de análisis; no se escribe en almacenamiento ni se envía a ningún servidor.
- Seguimiento facial local en flujo de vídeo en vivo con MediaPipe Face Landmarker.
- Captura frontal fija con `ImageCapture` y destello blanco de pantalla; no depende de un LED frontal.
- Dibujo superpuesto de los perímetros faciales aproximados de ambas cejas.
- Escaneo guiado inicial de tres vistas con cámara trasera y almacenamiento local de puntos faciales derivados.
- Opción para eliminar el perfil facial guardado desde la pantalla principal.
- Líneas ajustables y puntos de referencia activables/desactivables.
- Analizador CameraX con `STRATEGY_KEEP_ONLY_LATEST` para evitar acumular fotogramas atrasados.
- Escaneo trasero basado en vídeo en vivo: cada vista se calcula promediando hasta ocho fotogramas recientes y se rechaza si el rostro todavía se mueve demasiado. No se graba ni se conserva un archivo de vídeo.
- Modelo facial descargado durante la compilación y verificado por SHA-256.
- Sin permiso de Internet en la aplicación final; el análisis se ejecuta localmente.

## Limitaciones importantes de la 0.2.0

Los puntos de Face Landmarker describen la geometría facial/ceja estimada; **no segmentan cada pelo ni detectan todavía el borde real de densidad del vello**. Por eso el perímetro que aparece es una guía anatómica preliminar y la aplicación avisa que no se debe depilar siguiendo esas líneas todavía.

La siguiente etapa de visión artificial debe localizar el pelo real de cada ceja, estimar su máscara/contorno con buena iluminación y separar pelo de piel. Después se podrá diseñar la forma más favorecedora dentro del crecimiento disponible y mostrar qué pelos quedan fuera. Esa función todavía no está implementada.

## Próxima etapa: escaneo y perfil facial local

El flujo usa la cámara trasera en vídeo en vivo: rostro frontal, giro aproximado de 45° hacia un lado y giro hacia el lado contrario. Al pulsar capturar, BrowLab toma una muestra geométrica promediada de hasta ocho fotogramas recientes; si detecta movimiento o inestabilidad, pide mantener la cabeza quieta y no acepta esa vista. La app comprueba que la primera vista sea aproximadamente frontal y que las dos siguientes tengan desplazamientos opuestos de la nariz respecto al contorno de las mejillas. Es una comprobación geométrica 2D orientativa, no un cálculo calibrado de grados ni una reconstrucción 3D. No se graba ni se almacena ningún vídeo.

Después del escaneo trasero, la cámara frontal continúa analizando el rostro mediante su flujo de vídeo en vivo. Se mantiene además una captura fija opcional de alta resolución con flash de pantalla para obtener un detalle adicional de las cejas. La imagen se mantiene en memoria y se reemplaza con la siguiente captura; no se guarda en el dispositivo. El perfil reutilizable guardará únicamente puntos faciales normalizados y medidas derivadas en almacenamiento privado de la aplicación. No se guardarán fotos ni vídeos del escaneo. El usuario podrá eliminar el perfil desde la aplicación.

La clase `FacialProfileStore` guarda y elimina el perfil derivado en el almacenamiento privado de la app. La interfaz incorpora tres capturas con cámara trasera (frontal, giro a un lado y giro al lado contrario), rechaza orientaciones claramente incompatibles y calcula proporciones 2D básicas. La validación usa una aproximación basada en landmarks; no garantiza un ángulo exacto de 45° ni genera una reconstrucción 3D.

## Tecnología fijada

- Android Gradle Plugin 8.13.2 + Gradle 8.13 + JDK 17.
- Android SDK 36, `minSdk 28`, `targetSdk 35`.
- CameraX 1.6.2.
- MediaPipe Tasks Vision 1.5.0.
- Orientado inicialmente a ARM64 (REDMAGIC 9S Pro).

La guía oficial de MediaPipe documenta Android API 28+ y el uso de `tasks-vision` para cámara en vivo: https://developers.google.com/edge/mediapipe/solutions/setup_android

## Estructura

```text
BrowLab/
├── .github/workflows/android.yml
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/browlab/app/
│       │   ├── MainActivity.java
│       │   ├── BrowOverlayView.java
│       │   └── FacialProfileStore.java
│       └── res/values/styles.xml
├── scripts/
│   ├── fetch_model.sh
│   └── termux_first_run.sh
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Preparar en Termux

1. Descarga el código y extráelo en `Almacenamiento interno/Download/BrowLab/`.
2. En Termux, ejecuta primero `termux-setup-storage` y acepta el permiso.
3. Ejecuta:

```bash
bash "$HOME/storage/shared/Download/BrowLab/scripts/termux_first_run.sh"
```

El script guarda `00_BACKUP/initial_state.txt` antes de instalar paquetes de Termux. No modifica ajustes de Android ni requiere root.

## Obtener el APK

La compilación Android está configurada en GitHub Actions.

1. Abre la pestaña **Actions** del repositorio.
2. Al finalizar una ejecución correcta, abre el artefacto `BrowLab-debug-apk` y extrae `app-debug.apk`.
3. Instala el APK en el REDMAGIC y concede el permiso de cámara.

El APK de depuración no está firmado para distribución pública en Google Play.

## Compilar en una máquina con Android SDK

Requisitos: JDK 17, Android SDK 36, Build Tools 36.0.0 y Gradle 8.13.

```bash
gradle --no-daemon :app:assembleDebug
```

El build descarga automáticamente el modelo oficial `face_landmarker.task` y comprueba su SHA-256 antes de compilar.

## Privacidad

- La app solicita únicamente permiso de cámara.
- No declara permiso de Internet.
- El escaneo no conservará fotos ni vídeos.
- Las capturas de detalle se mantienen únicamente en memoria volátil y se descartan al cerrar la app o reemplazarlas.
- El perfil facial persistente contendrá solo datos geométricos derivados, almacenados en preferencias privadas de la app.
- El perfil puede eliminarse desde el botón **BORRAR PERFIL**.
- El análisis de cámara se realiza en memoria en el dispositivo.

## Licencias y atribuciones

MediaPipe Tasks Vision y el modelo Face Landmarker se incorporan desde Google AI Edge/MediaPipe. Consulta sus licencias y avisos oficiales antes de redistribuir una versión pública: https://github.com/google-ai-edge/mediapipe y https://developers.google.com/edge/mediapipe/solutions/setup_android
