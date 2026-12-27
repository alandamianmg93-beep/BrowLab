# BrowLab — prototipo Android 0.3.0

BrowLab es un proyecto Android de cámara-espejo y análisis facial local. Esta compilación conecta CameraX con MediaPipe Face Landmarker y presenta referencias geométricas preliminares para las dos cejas.

> **Estado:** prototipo técnico. No es todavía el estudio de diseño completo definido en la especificación. Consulta [IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md) para ver lo que está implementado y lo que sigue pendiente.

## Qué incluye la base actual

- Cámara frontal y trasera con CameraX.
- Seguimiento facial local en vivo mediante MediaPipe Face Landmarker.
- Mapeo de landmarks desde el fotograma analizado hasta la vista previa usando las transformaciones de CameraX asociadas al propio fotograma.
- Controles visuales para guías, puntos, paleta y grosor.
- Puntos de referencia arrastrables, con geometría individual no forzada a simetría.
- Referencias nasales y oculares preliminares; se ocultan cuando los puntos quedan fuera de la región geométrica esperada.
- Flash LED trasero y simulación de flash frontal mediante brillo de pantalla.
- Captura de detalle frontal en memoria cuando la combinación CameraX del dispositivo la admite.
- Perfil local privado con landmarks 3D estimados, medidas normalizadas y una matriz facial 4×4 de pose por vista.
- Escaneo multivista preliminar mediante tres capturas estabilizadas: frontal y dos giros contrarios. El sistema intenta registrar cada vista automáticamente después de verificar estabilidad temporal; también permite un intento manual.
- Pruebas unitarias de coordenadas, geometría de guías y estabilidad temporal.
- CI de Android con pruebas unitarias, construcción debug, verificación de firma y metadatos del APK.

## Limitaciones fundamentales

- Los landmarks de Face Landmarker **no segmentan la región real de la ceja ni detectan pelos individuales**. Las líneas actuales son referencias faciales aproximadas, no límites de crecimiento del vello.
- No están implementados aún los seis puntos anatómicos superiores/inferiores por ceja ni los puntos intermedios adaptativos.
- Las proporciones son 2D normalizadas. No son medidas físicas en milímetros ni ángulos calibrados.
- El escaneo guarda tres conjuntos promediados de landmarks y las matrices 4×4 de pose que MediaPipe calcula para cada vista. **No graba ni conserva vídeo, no fusiona las vistas en una malla y no genera un modelo 3D métrico**.
- No están implementados todavía el motor de propuestas automáticas, las simulaciones realista/artística, el análisis individual del vello, el historial completo ni el modo profesional.
- Las propuestas de segmentación de cejas requieren un conjunto de datos y pesos con licencia adecuada para el uso personal y profesional de BrowLab. Consulta [BROW_VISION_MODEL_RESEARCH.md](docs/BROW_VISION_MODEL_RESEARCH.md).

No uses las guías actuales como instrucciones de depilación. Cuando la geometría no supera los controles, BrowLab oculta los trazos en lugar de fabricar una propuesta.

## Escaneo multivista actual

El flujo usa la cámara trasera en vivo. Solicita una vista frontal, un giro hacia un lado y otro hacia el lado contrario. Cada vista se registra cuando hay suficientes fotogramas y las referencias faciales seleccionadas muestran baja variación temporal. Si no hay estabilidad, el estado de la aplicación lo indica y no guarda esa vista.

El perfil contiene landmarks normalizados, proporciones básicas y matrices faciales 4×4 de transformación del modelo canónico de MediaPipe al rostro observado, en formato column-major. La comprobación de orientación todavía utiliza el desplazamiento de la nariz respecto a las mejillas como indicador 2D aproximado. Las matrices ayudan a describir la pose por vista, pero no proporcionan escala métrica, correspondencias calibradas ni una malla 3D fusionada. El escaneo no conserva fotos ni vídeos.

## Tecnología

- Android Gradle Plugin 8.13.2, Gradle 8.13, JDK 17.
- Android SDK 36, `minSdk 28`, `targetSdk 35`.
- CameraX 1.6.2.
- MediaPipe Tasks Vision 1.5.0.
- ARM64 (`arm64-v8a`), probado como destino en REDMAGIC 9S Pro; la verificación física de esta rama sigue pendiente.

## Obtener el APK de pruebas

La compilación Android está configurada en GitHub Actions:

1. Abre la pestaña **Actions** del repositorio.
2. Selecciona una ejecución de la rama `fix/reliable-capture-and-installation` que haya terminado correctamente.
3. Descarga el artefacto `BrowLab-debug-apk` y extrae `app-debug.apk`.
4. Revisa también `BrowLab-build-info.txt` para identificar el commit, versión y huella de firma.

La variante debug usa el identificador `com.browlab.app.debug`; la variante release `com.browlab.app` tiene otra identidad. No confundas una compilación exitosa con una validación física en el dispositivo.

## Firma y actualización

Los runners de GitHub Actions pueden producir claves de depuración temporales. Si el APK instalado y el nuevo APK usan firmas distintas, Android puede rechazar la actualización. Para mantener una firma estable entre builds, configura los cuatro secrets descritos en [INSTALLATION_AND_SIGNING.md](docs/INSTALLATION_AND_SIGNING.md).

No desinstales una versión que tenga perfiles importantes antes de exportarlos: el prototipo actual no implementa todavía una exportación/importación integral de perfiles.

## Privacidad

- La app solicita permiso de cámara.
- El análisis facial se ejecuta localmente.
- Los landmarks y medidas de perfil se guardan en preferencias privadas de la aplicación.
- El escaneo multivista no guarda fotos ni vídeos.
- La captura opcional de detalle permanece en memoria volátil y se descarta al cerrar o reemplazar la captura.
- El perfil puede eliminarse desde el botón **BORRAR PERFIL**.
- La app no tiene conexión directa a esta conversación de ChatGPT ni envía imágenes para análisis remoto.

## Licencias

MediaPipe Tasks Vision y el modelo Face Landmarker se incorporan desde Google AI Edge/MediaPipe. Las licencias de cualquier futuro modelo de segmentación de cejas se deben revisar por separado; que el código de inferencia tenga licencia MIT no concede automáticamente derechos comerciales sobre sus datos de entrenamiento o sus pesos.
