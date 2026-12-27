# BrowLab — arquitectura de captura dual y hoja de ruta de producto

**Versión:** 1.0  
**Fecha de decisión:** 2026-12-26  
**Rama de trabajo:** `fix/reliable-capture-and-installation` (PR #10)  
**Estado:** requisitos aprobados y arquitectura propuesta; implementación pendiente salvo lo que se indique expresamente en `IMPLEMENTATION_STATUS.md`.

Este documento convierte las decisiones recientes de producto en requisitos verificables. No declara que las funciones descritas ya existan en el APK.

## Enmienda de producto — flujo principal por fotografías y vídeo

**Decisión confirmada:** 2026-12-27. Esta decisión tiene prioridad sobre el selector de dos métodos descrito en la versión inicial.

Al abrir BrowLab, la primera pantalla ofrecerá exactamente tres entradas:

1. **Tomar fotografías:** abrir la aplicación de cámara del teléfono mediante captura de imagen a resolución completa. Guiar y guardar tres tomas independientes: frontal, lado izquierdo y lado derecho. Al volver a BrowLab, importar las imágenes a la sesión sin exigir que el usuario encuadre dentro de una interfaz de cámara propia.
2. **Importar fotografías:** permitir seleccionar desde la galería tres imágenes existentes y asignarlas a frontal, izquierda y derecha. Se podrá reemplazar cualquier vista individual sin perder las otras dos.
3. **Importar vídeo:** seleccionar un vídeo existente desde el selector del sistema. BrowLab analizará fotogramas, propondrá las mejores tomas para frontal/izquierda/derecha y permitirá confirmar o repetir únicamente la vista insuficiente.

El análisis por imágenes será el flujo principal. La importación de vídeo será alternativa. La cámara en vivo y la captura inteligente anterior quedan como herramientas secundarias/de diagnóstico, no como requisito para comenzar un análisis.

### Reglas del nuevo flujo

- No bloquear la aplicación a horizontal; admitir orientación vertical y horizontal.
- No colocar paneles de controles sobre las imágenes de captura o sobre el rostro durante su revisión.
- Mostrar las tres vistas como espacios claramente identificados y su estado: pendiente, cargada, calidad insuficiente o aceptada.
- Validar resolución, enfoque/nitidez, iluminación, rostro completo, pose y visibilidad de ambas cejas antes de analizar.
- Dar instrucciones concretas para cada vista y explicar por qué una imagen no es válida.
- Permitir recapturar o sustituir una sola vista; conservar las vistas aceptadas.
- Mantener los archivos originales sin alteración. Las correcciones, recortes, landmarks y diseños se guardan como derivados no destructivos.
- Para cámara externa, usar URI de archivo de resolución completa con FileProvider/contrato de captura; no depender de miniaturas de baja resolución.
- Para selección, usar Android Photo Picker/SAF con acceso mínimo y temporal a los elementos elegidos.
- Para vídeo, no solicitar micrófono ni subir el vídeo a servicios remotos. Extraer fotogramas localmente, limitar memoria y no conservar una copia permanente del vídeo salvo acción explícita del usuario.
- El análisis posterior de las tres vistas debe usar el mismo contrato versionado de sesión, observaciones, calidad y resultados.
- Si una vista no existe o no supera calidad mínima, no inventar una reconstrucción ni producir un diseño final como si estuviera completo.

## 1. Decisiones confirmadas

- BrowLab conservará **dos métodos alternativos de escaneo**: captura inteligente por fotogramas y grabación guiada de vídeo.
- Ambos métodos utilizarán la cámara trasera como opción predeterminada actual, con preview visible y guía explícita para orientar el teléfono hacia el rostro. No se cambiará a cámara frontal por defecto sin una decisión posterior.
- Los dos métodos entregarán el mismo modelo de sesión de captura y el mismo motor posterior de análisis facial, geometría y diseño.
- El vídeo se analizará durante la captura; no se exigirá al usuario grabar primero y esperar a que termine el procesamiento.
- Si una vista no alcanza calidad suficiente, se repetirá esa vista, no todo el escaneo.
- La app debe distinguir con claridad las funciones implementadas de las futuras y abstenerse cuando falten datos fiables.

## 2. Experiencia de captura

### 2.1 Selector inicial

La pantalla de inicio presenta tres opciones: **Tomar fotografías**, **Importar fotografías** e **Importar vídeo**. La captura inteligente en vivo y el vídeo guiado con cámara integrada quedan como herramientas secundarias, no como las opciones principales.

Ambos métodos muestran cámara activa, estado de rostro detectado, pose solicitada, calidad y progreso. No usar animaciones de progreso que avancen sin evidencia de captura válida.

### 2.2 Guía de las tres vistas

- **Frontal:** rostro neutral, ambos ojos y ambas cejas visibles, cabeza centrada.
- **Perfil/oblicua izquierda:** giro lento hasta el intervalo de pose validado.
- **Perfil/oblicua derecha:** giro hacia el lado contrario hasta el intervalo validado.

La UI debe enseñar una silueta/indicador de orientación y explicar cómo sostener el teléfono. Si se utiliza la cámara trasera, el usuario debe ver que la lente trasera está dirigida hacia su rostro (por ejemplo, mediante espejo si la pantalla queda orientada al lado opuesto); no asumir que la persona conoce esta limitación. Si el encuadre no contiene rostro, indicar claramente «orienta la cámara hacia tu rostro», no «espera» indefinidamente.

### 2.3 Captura inteligente por fotogramas

- Mantener el modo existente como método alternativo.
- Evaluar detección, pose, nitidez, exposición, oclusión y estabilidad temporal.
- No depender de un único umbral global ni del desplazamiento de nariz por sí solo.
- Registrar una vista solo cuando sus referencias requeridas sean válidas y suficientemente estables.
- Mostrar por separado qué condición falta y permitir intento manual únicamente si las validaciones mínimas se cumplen.

### 2.4 Grabación de vídeo guiada

- Usar CameraX con análisis en vivo; el audio no es necesario y no debe solicitarse permiso de micrófono.
- Dividir la sesión en segmentos lógicos frontal/izquierdo/derecho, manteniendo una misma sesión y timestamps monotónicos.
- Analizar fotogramas durante la grabación y puntuar calidad: cara visible, pose, nitidez, movimiento, exposición, oclusión y confianza de landmarks.
- Aplicar muestreo/adaptación de frecuencia para no saturar el dispositivo; descartar resultados atrasados y no procesar todos los frames si no es necesario.
- Seleccionar varios candidatos por vista y conservar el mejor conjunto compatible, no necesariamente un único frame.
- Mostrar en vivo si la vista está completa, necesita más tiempo o debe repetirse.
- Al finalizar, detener cámara y análisis, liberar buffers y consolidar la sesión.
- No guardar el archivo de vídeo de forma persistente por defecto. Procesar en memoria/buffer temporal y descartar los frames no seleccionados; cualquier conservación de vídeo requerirá una acción y consentimiento explícitos.
- Si la calidad es insuficiente en una vista, reabrir solo ese segmento y preservar las vistas aceptadas.

## 3. Contrato compartido de datos

Ambos métodos deben producir una estructura común, independiente del origen de captura:

- `CaptureSession`: UUID local, fecha, versión de esquema, método (`FRAME_SEQUENCE` o `GUIDED_VIDEO`), cámara/lente, resolución, rotación, espejo, estado y consentimiento.
- `ViewCapture`: tipo de vista (`FRONT`, `LEFT`, `RIGHT`), rango de timestamps, pose estimada, calidad global y por componente, confianza y estado (`VALID`, `PARTIAL`, `RETAKE_REQUIRED`).
- `FrameCandidate`: timestamp, transformaciones de CameraX, landmarks asociados a ese frame, métricas de nitidez/exposición/movimiento, confianza y referencia a imagen temporal opcional.
- `SelectedFrameSet`: candidatos seleccionados y motivo/score de selección, con referencia inequívoca a la transformación de coordenadas de cada imagen.
- `FaceObservation`: landmarks, pose y referencias anatómicas observadas, cada una con confianza/estado.
- `CaptureIssue`: causa accionable (sin rostro, rostro pequeño, desenfoque, contraluz, oclusión, pose incorrecta, movimiento, transformación no disponible).

Los datos observados, inferidos, propuestos y aprobados deben seguir separados. No mezclar landmarks de un frame con la matriz de pose o transformación de otro. Versionar el esquema y mantener lectura de perfiles anteriores.

## 4. Motor de calidad y selección

La selección no debe basarse solo en estabilidad. Debe ponderar:

1. rostro completo y región de cejas visible;
2. pose correcta para la vista solicitada;
3. nitidez y ausencia de motion blur;
4. exposición e iluminación utilizables;
5. baja oclusión por cabello, manos, lentes o accesorios;
6. consistencia temporal y confianza de landmarks;
7. disponibilidad de transformación sensor/análisis/Preview correcta.

Cada vista recibe estado y desglose de calidad. Si una métrica crítica falla, no compensarla con una media alta. Los umbrales se calibrarán mediante pruebas en el dispositivo y un conjunto diverso de condiciones; no inventar puntuaciones de precisión.

## 5. Motor común después de la captura

La salida de ambos métodos alimentará exactamente la misma secuencia:

1. normalización de coordenadas y validación de transformaciones;
2. Face Landmarker y referencias faciales;
3. localización/segmentación independiente de cada región de ceja;
4. separación entre piel, vello visible, maquillaje, pigmentación, sombra y reflejo cuando el modelo lo permita;
5. referencias anatómicas de nariz, ojos y eje facial;
6. seis anclajes semánticos por ceja (inicio superior/inferior, arco superior/inferior, cola superior/inferior);
7. puntos intermedios adaptativos y curvas superior/inferior independientes;
8. métricas de confianza por punto, curva y región;
9. generación de alternativas y simulaciones solo si los datos alcanzan calidad suficiente.

Las matrices de pose 4×4 de MediaPipe por vista no equivalen por sí solas a una reconstrucción 3D fusionada ni a medidas físicas. Cualquier reconstrucción 3D será una fase separada, con correspondencias, calibración y pruebas específicas.

## 6. Diseño y análisis de cejas

### 6.1 Observación anatómica
- Cada ceja se analiza de forma independiente.
- Distinguir el borde real observado del contorno propuesto.
- No inventar pelos, límites ni puntos ocultos.
- Estimar densidad, dirección y continuidad solo cuando exista un modelo de visión validado; etiquetar esas salidas como estimaciones, no como recuentos de folículos.

### 6.2 Geometría editable
- Seis anclajes superiores/inferiores por ceja y puntos adaptativos.
- Curvas independientes con controles locales, grosor variable y validación contra autointersecciones.
- Modos Natural, Equilibrado y Simétrico; Natural es el valor inicial. Cualquier transformación de simetría debe ser reversible y nunca sobrescribir la observación original.
- Capas separadas para anatomía, ceja observada, propuesta y diseño aprobado.
- Deshacer/rehacer y versiones inmutables.

### 6.3 Propuestas adaptativas
Generar, cuando la confianza lo permita, tres objetivos comparables:
- **Natural:** conservar al máximo crecimiento y geometría observados.
- **Equilibrada:** armonizar proporciones sin imponer identidad entre ambos lados.
- **Personalizada:** optimizar preferencias expresas de forma, grosor, arco y longitud.

Cada propuesta explica datos usados, cambios, zonas afectadas, supuestos, confianza y advertencias. Si no hay segmentación o referencias fiables, mostrar que no hay base suficiente y no fabricar un diseño.

## 7. Simulación

- **Realista:** composición no destructiva sobre la captura original, conservando textura de piel y vello existente; nunca alterar el original.
- **Artística:** estilos, tonos y grosores como visualización.
- Comparación antes/después y alternativas lado a lado.
- Etiquetar como simulación aproximada; no prometer el resultado físico de depilación, laminado o pigmentación.

## 8. Herramientas de asistencia profesional

- Mapa diferenciado de conservar, precaución y posible intervención.
- Ninguna zona se clasifica como intervención segura si la segmentación o confianza es insuficiente.
- Fichas locales de clientes, consentimiento, preferencias, notas y fotografías opcionales.
- Historial de sesiones, versiones, comparaciones y exportación.
- Borrado/exportación de datos y protección de perfiles; almacenamiento local por defecto.

## 9. Privacidad y rendimiento

- Procesamiento local por defecto.
- No enviar fotografías a servicios remotos ni entrenar modelos con ellas sin consentimiento específico.
- No guardar vídeo continuo por defecto; buffers temporales limitados y borrado al cerrar sesión.
- No solicitar micrófono.
- Medir CPU, memoria, temperatura, latencia y consumo de batería en REDMAGIC 9S Pro.
- Reducir tasa de análisis y resolución de forma adaptativa si el dispositivo se satura, sin degradar silenciosamente la calidad.
- Los servicios de IA remota serán opcionales; nunca incrustar claves API en el APK.

## 10. Plan de implementación por entregas

### Entrega A — Resolver la captura actual
- Diagnosticar la causa real de «0/5 fotogramas» con logs de timestamps, cámara activa, resultados Face Landmarker, frameTransform, cameraRequestId y motivos de descarte.
- Añadir mensajes accionables y telemetría local de diagnóstico sin imágenes personales.
- Probar con la cámara trasera orientada correctamente hacia el rostro.
- No cambiar el método ni cámara predeterminada hasta confirmar el origen del fallo.

### Entrega B — Contrato de sesión común
- Introducir modelos versionados de sesión, vista, candidato y calidad.
- Adaptar el capturador actual de fotogramas para producir el nuevo contrato.
- Añadir pruebas de compatibilidad con perfil esquema 1 y 2.

### Entrega C — Vídeo guiado
- Implementar pipeline CameraX de análisis en vivo, buffer circular limitado y selección de candidatos.
- Crear estados guiados para frontal/izquierda/derecha.
- Repetición individual de vistas y descarte seguro de buffers.
- Pruebas de rendimiento y ciclo de vida.

### Entrega D — Visión de cejas
- Seleccionar modelo/dataset con licencias comerciales compatibles.
- Construir evaluación representativa y segmentación por ceja.
- Validar confianza, oclusiones, tonos de piel y condiciones de luz.
- No activar recomendaciones de intervención hasta superar evaluación.

### Entrega E — Geometría y diseño
- Seis anclajes, puntos adaptativos, curvas, simetría reversible, undo/redo y versiones.
- Propuestas Natural/Equilibrada/Personalizada con explicabilidad.

### Entrega F — Simulación y modo profesional
- Simulación realista/artística.
- Historial, clientes, comparaciones, exportación y privacidad avanzada.

### Entrega G — IA remota y 3D
- IA remota opcional y consentida.
- Reconstrucción 3D solo si una evaluación técnica demuestra valor y calibración suficiente.

## 11. Criterios de aceptación para captura dual

- Los dos métodos pueden seleccionarse independientemente.
- Ambos producen sesiones compatibles y consumibles por el mismo motor.
- Se registran frontal y dos giros opuestos con cámara trasera, cuando la pose es válida.
- Los indicadores de progreso reflejan datos reales y nunca se quedan esperando sin explicar la condición faltante.
- Un fallo de la vista izquierda no obliga a repetir la frontal ni la derecha.
- El pipeline de vídeo no solicita audio, no deja cámara abierta y libera buffers al cancelar/cerrar.
- Ningún vídeo queda persistido sin consentimiento.
- Frames, landmarks y matrices mantienen timestamps y transformaciones correspondientes.
- El escaneo no se describe como malla 3D ni medida métrica.
- Pruebas automatizadas, CI verde y prueba física documentada en REDMAGIC 9S Pro antes de considerar lista la entrega.

## 12. Regla de veracidad del producto

La interfaz, README, versiones y notas de lanzamiento deben separar:
- **Implementado y probado**
- **Implementado pero pendiente de validación física**
- **Planificado**
- **No soportado**

Una especificación aprobada no es una función implementada. No declarar vídeo, segmentación, IA, simulación, detección de pelos, historial profesional o reconstrucción 3D como disponibles hasta que el código y las pruebas correspondientes existan.
