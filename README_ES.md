# BrowLab — prototipo Android 0.1.0

BrowLab es un proyecto Android de cámara-espejo en tiempo real. Esta primera entrega conecta CameraX con MediaPipe Face Landmarker y dibuja un perímetro preliminar para cada ceja usando puntos faciales de referencia.

## Qué incluye esta versión

- Cámara frontal como espejo, sin grabar ni guardar fotos.
- Seguimiento facial local con MediaPipe Face Landmarker.
- Dibujo superpuesto de los perímetros faciales aproximados de ambas cejas.
- Líneas ajustables y puntos de referencia activables/desactivables.
- Analizador CameraX con `STRATEGY_KEEP_ONLY_LATEST` para evitar acumular fotogramas atrasados.
- Modelo facial descargado durante la compilación y verificado por SHA-256.
- Sin permiso de Internet en la aplicación final; el análisis se ejecuta localmente.

## Limitaciones importantes de la 0.1.0

Los puntos de Face Landmarker describen la geometría facial/ceja estimada; **no segmentan cada pelo ni detectan todavía el borde real de densidad del vello**. Por eso el perímetro que aparece es una guía anatómica preliminar y la aplicación avisa que no se debe depilar siguiendo esas líneas todavía.

La siguiente etapa de visión artificial debe localizar el pelo real de cada ceja, estimar su máscara/contorno con buena iluminación y separar pelo de piel. Después se podrá diseñar la forma más favorecedora dentro del crecimiento disponible y mostrar qué pelos quedan fuera. Esa función todavía no está implementada en esta primera entrega.

## Tecnología fijada

- Android Gradle Plugin 8.13.2 + Gradle 8.13 + JDK 17.
- Android SDK 36, `minSdk 28`, `targetSdk 35`.
- CameraX 1.6.2.
- MediaPipe Tasks Vision 1.5.0.
- Orientado inicialmente a ARM64 (REDMAGIC 9S Pro).

Las versiones de CameraX y MediaPipe se basaron en los listados de versiones disponibles y en la guía oficial de MediaPipe. La guía oficial documenta Android API 28+ y el uso de `tasks-vision` para cámara en vivo: https://developers.google.com/edge/mediapipe/solutions/setup_android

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
│       │   └── BrowOverlayView.java
│       └── res/values/styles.xml
├── scripts/
│   ├── fetch_model.sh
│   └── termux_first_run.sh
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Preparar en Termux

1. Descarga `BrowLab_Source_0.1.0.zip` y extráelo en `Almacenamiento interno/Download/` para que quede `Download/BrowLab/`.
2. En Termux, ejecuta primero `termux-setup-storage` y acepta el permiso.
3. Ejecuta:

```bash
bash "$HOME/storage/shared/Download/BrowLab/scripts/termux_first_run.sh"
```

El script guarda `00_BACKUP/initial_state.txt` **antes** de instalar paquetes de Termux. Después instala Git, curl, unzip, zip y coreutils. No modifica ajustes de Android ni requiere root.

## Obtener el APK

La edición y gestión del proyecto se hace desde Termux. La compilación Android está configurada en GitHub Actions para evitar depender de un Android SDK nativo en ARM dentro de Termux.

1. Crea un repositorio vacío en https://github.com/new (por ejemplo `BrowLab`).
2. Desde Termux:

```bash
cd "$HOME/storage/shared/Download/BrowLab"
git init -b main
git add .
git commit -m "BrowLab 0.1.0: live facial and eyebrow guides"
git remote add origin https://github.com/TU_USUARIO/BrowLab.git
git push -u origin main
```

3. Abre la pestaña **Actions** del repositorio. El flujo `BrowLab Android APK` compila el proyecto.
4. Al finalizar, abre la ejecución más reciente, baja el artefacto `BrowLab-debug-apk` y extrae `app-debug.apk`.
5. Instala el APK en el REDMAGIC y concede el permiso de cámara.

El APK inicial será de depuración. No está firmado para distribución pública en Google Play.

## Compilar en una máquina con Android SDK

Requisitos: JDK 17, Android SDK 36, Build Tools 36.0.0 y Gradle 8.13.

```bash
gradle --no-daemon :app:assembleDebug
```

El build descarga automáticamente el modelo oficial `face_landmarker.task` y comprueba su SHA-256 antes de compilar.

## Privacidad

- La app solicita únicamente permiso de cámara.
- No declara permiso de Internet.
- No graba, guarda ni transmite fotogramas.
- La cámara se procesa en memoria en el dispositivo.

## Licencias y atribuciones

MediaPipe Tasks Vision y el modelo Face Landmarker se incorporan desde Google AI Edge/MediaPipe. Consulta sus licencias y avisos oficiales antes de redistribuir una versión pública: https://github.com/google-ai-edge/mediapipe y https://developers.google.com/edge/mediapipe/solutions/setup_android
