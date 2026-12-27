# BrowLab — implementación real frente al alcance

**Corte:** versión de trabajo 0.3.0, rama `fix/reliable-capture-and-installation`  
**Estado:** desarrollo activo; no equivale a una versión terminada ni validada físicamente.

Este documento separa el código presente de las funciones deseadas. No se considera implementada una función por existir en la interfaz, en la especificación o en una descripción de PR.

## Implementado en la base actual

- Aplicación Android nativa en Java.
- Preview de cámara frontal/trasera con CameraX y análisis en vivo.
- Face Landmarker de MediaPipe para landmarks faciales.
- Conversión de landmarks desde el fotograma analizado hacia PreviewView mediante transformación CameraX asociada al fotograma.
- Validación de referencias faciales esenciales dentro del PreviewView; cuando quedan fuera del marco o su topología básica resulta incoherente, el overlay se oculta en vez de dibujarse desplazado.
- Pruebas unitarias de rotación, espejo, escala y traslación del mapeador de coordenadas.
- Overlay Canvas de referencias faciales aproximadas y puntos arrastrables.
- Protección geométrica para no dibujar una ceja cuando sus landmarks quedan fuera de la región plausible de su propio ojo.
- Líneas anatómicas aproximadas desde referencias nasales hacia los puntos de ceja que superan los filtros geométricos.
- Captura de detalle frontal en memoria cuando la combinación CameraX admite ImageCapture.
- Flash LED trasero y simulación frontal mediante pantalla.
- Perfil local privado basado en landmarks y medidas normalizadas.
- Escaneo multivista: matriz facial 4×4 de MediaPipe por cada vista, además de los landmarks 3D estimados; las matrices están validadas antes de guardarse.
- Escaneo multivista preliminar con tres capturas estabilizadas: frontal y dos giros. El registro automático exige cinco o más fotogramas y estabilidad temporal de referencias de ojos, mejillas, cejas y contorno; también permite un intento manual.
- Pruebas unitarias de geometría de guías y estabilidad temporal.
- Perfil de esquema 2 que valida tres matrices faciales 4×4; los perfiles heredados de esquema 1 siguen siendo legibles.
- CI con pruebas unitarias, ensamblado debug, verificación de firma del APK y metadatos de compilación. La última verificación completa exitosa corresponde al commit `45d575d5b76d885e84e6ffb7264cc6985fec9aa7`; los commits posteriores están en una nueva ejecución CI.
- La compilación inspeccionada registró `signing_mode=ephemeral`; todavía no se han configurado secretos para una firma persistente, así que no se garantiza la actualización sobre APK anteriores.

## Parcial o limitado

- Las líneas de ceja proceden de landmarks faciales de Face Landmarker. **No son máscaras de vello ni límites reales de folículos**.
- Los puntos de inicio, arco y cola son referencias geométricas preliminares; no equivalen todavía a los seis anclajes anatómicos superiores e inferiores definidos para cada ceja.
- Las medidas faciales son proporciones 2D normalizadas y una señal aproximada de giro. No se expresan en milímetros ni grados calibrados.
- El escaneo guarda tres conjuntos promediados de landmarks y una matriz de pose facial 4×4 por vista (transformación del modelo canónico de MediaPipe al rostro observado, en orden column-major). No almacena vídeo ni imágenes, no fusiona las vistas en una malla y no produce medidas métricas.
- La separación entre observación y edición existe parcialmente en el overlay, pero todavía falta el modelo de datos independiente de observación, propuesta y diseño aprobado.

## No implementado todavía

- Segmentación especializada de la región de ambas cejas.
- Estimación fiable de filamentos individuales, densidad, grosor, dirección y zonas despobladas.
- Motor de geometría con seis puntos principales superiores/inferiores y puntos intermedios adaptativos.
- Adaptación validada a todas las morfologías y asimetrías.
- Motor de propuestas automáticas explicables y evaluación de confianza por punto/curva.
- Simulación realista no destructiva y modo artístico completo.
- Comparador de estilos, mapa de intervención y zona de protección.
- Historial versionado, deshacer/rehacer y restauración completa de diseños.
- Modo profesional con clientes, fichas, anotaciones, exportación e historial.
- Reconstrucción 3D fusionada/calibrada, seguimiento espacial métrico y correspondencias geométricas entre vistas.
- Servicio de IA remoto seguro. No existe conexión directa de la aplicación a esta conversación de ChatGPT.

## Criterios para declarar una fase terminada

1. Pruebas unitarias de algoritmos y transformaciones relevantes.
2. CI verde para el commit exacto de la APK.
3. Pruebas en dispositivo para cámara, overlay, rendimiento y ciclo de vida.
4. Comparación visual de ambos lados de la cara con cambios de pose, cámara y orientación.
5. Registro de limitaciones, errores y resultados reproducibles.
6. Ninguna función se anuncia como detección de vello, simulación, IA o 3D hasta que exista su motor y sus pruebas.

## Política de seguridad del diseño

Cuando una referencia facial no sea válida, quede fuera de su región esperada o tenga confianza insuficiente, BrowLab debe abstenerse de dibujar una guía o generar una recomendación que dependa de ella. Los landmarks faciales no se convierten automáticamente en una instrucción de depilación.
