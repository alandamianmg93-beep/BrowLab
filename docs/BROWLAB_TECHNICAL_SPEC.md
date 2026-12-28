# BrowLab — Especificación funcional y técnica
**Versión:** 1.0  
**Estado:** Especificación de producto; pendiente de implementación y validación  
**Destino:** rama `feature/browlab-experience-redesign` (PR #7)  
**Regla de integración:** no modificar `main` ni integrar PR #7 hasta superar los criterios de aceptación y las pruebas en dispositivo.

## 1. Visión y alcance

BrowLab será un estudio digital de visagismo y diseño de cejas para uso personal y profesional. Debe observar, medir, modelar, proponer, simular y documentar diseños individualizados.

Decisiones de producto confirmadas:
- Identidad dual: personal y profesional.
- Simulación dual: realista y artística.
- IA: propuesta automática inicial, con explicación y revisión humana.
- Adaptación a cualquier morfología de ceja; ninguna plantilla universal.
- Las mediciones y geometría básicas deben funcionar sin Internet.
- Procesamiento local por defecto; las imágenes no salen del dispositivo sin consentimiento explícito.

No es un dispositivo médico, no diagnostica enfermedades ni garantiza resultados biológicos o estéticos.

## 2. Principios no negociables

1. Medir antes de dibujar.
2. Distinguir observación, estimación y propuesta.
3. Cada ceja se analiza independientemente.
4. No imponer simetría bilateral.
5. No inventar puntos ocultos o de baja confianza.
6. Ninguna recomendación de retirada de vello se aprueba sin revisión humana.
7. Mantener siempre recuperable el análisis original.
8. No mostrar como milímetros medidas sin calibración física válida.
9. No afirmar detección de pelo individual con landmarks faciales.
10. Ninguna función se considera terminada sin pruebas automatizadas y verificación en dispositivo.

## 3. Experiencia y modos

### 3.1 Modo personal
Flujo guiado, lenguaje accesible, análisis automático, propuesta, simulación, ajustes esenciales y guardado local.

### 3.2 Modo profesional
Herramientas de precisión, ficha de cliente, múltiples diseños/versiones, anotaciones, historial, comparación, mapa de intervención y exportación.

Ambos modos usan los mismos motores de análisis y geometría. Solo cambia la presentación y el nivel de detalle.

## 4. Flujo principal de usuario

1. Consentimiento, selección de modo y creación/selección de perfil local.
2. Guía de captura: rostro neutral, cejas visibles, enfoque, exposición e iluminación adecuados.
3. Captura frontal principal; vistas adicionales frontal/3⁄4/perfiles solo si aportan información.
4. Control de calidad de la captura y de la pose.
5. Detección facial y localización independiente de ambas regiones de ceja.
6. Separación de geometría facial, región de ceja y estimación de vello visible.
7. Construcción de referencias anatómicas.
8. Construcción de puntos, curvas y contornos adaptativos.
9. Generación automática de una propuesta principal y alternativas explicables.
10. Simulación realista y artística.
11. Revisión, edición y aprobación humana.
12. Guardado de versión, ficha y exportación opcional.

## 5. Arquitectura de módulos

### 5.1 Camera & Capture Engine
Responsabilidades: CameraX, selección frontal/trasera, preview, análisis, captura, flash LED trasero y flash frontal simulado por brillo de pantalla; guía de distancia/pose/calidad.

Requisitos:
- Mantener Preview y ImageAnalysis coordinados mediante ViewPort/UseCaseGroup cuando sea compatible.
- Usar transformaciones oficiales de CameraX para mapear ImageProxy/ImageAnalysis a PreviewView; no depender de una fórmula FILL_CENTER aislada sin validación.
- Registrar rotación, crop, mirror, dimensiones y timestamp por frame.
- Liberar recursos al cambiar cámara o ciclo de vida.
- No requerir micrófono.
- Gestionar combinaciones de use cases con fallback probado.

### 5.2 Face Engine
Tecnología inicial: MediaPipe Face Landmarker. Puede proporcionar landmarks y señales de pose; no sustituye la segmentación especializada de cejas.

Responsabilidades:
- Landmarks faciales y pose.
- Eje central y referencias faciales.
- Estado neutral frente a expresiones/movimiento.
- Calidad/confianza de referencias.
- Seguimiento temporal, detección degradada y recuperación.

### 5.3 Brow Vision Engine
Subcomponentes independientes:
- Brow Region Segmentation: máscara de región de cada ceja.
- Hair/Texture Analysis: estimación de filamentos visibles, dirección y cobertura aparente.
- Appearance Separation: estimación de vello, piel, maquillaje, pigmentación, sombras y reflejos.

No prometer recuento de folículos ni detección individual perfecta. La salida debe incluir incertidumbre y permitir corrección manual. Los modelos especializados podrán incorporarse después de construir y evaluar un conjunto de datos autorizado y representativo.

### 5.4 Facial Coordinate Engine
Mantiene sistemas explícitos:
- coordenadas originales del sensor/imagen;
- coordenadas upright de análisis;
- coordenadas normalizadas del rostro;
- coordenadas locales de cada ceja;
- coordenadas del PreviewView;
- coordenadas de pantalla y exportación.

Cada transformación debe declarar origen, destino, rotación, recorte, espejo, escala y versión. Toda conversión debe poder probarse con puntos de referencia conocidos. Nunca mezclar landmarks de una imagen upright con matrices de otro espacio sin conversión explícita.

### 5.5 Brow Geometry Engine
Construye la arquitectura de ceja a partir de referencias anatómicas y contornos detectados.

#### Referencias anatómicas
- Eje medio facial, estimado mediante múltiples referencias (nariz, filtrum/mentón cuando sean fiables), no un único píxel de nariz.
- Alas nasales.
- Cantos internos y externos de los ojos.
- referencias de inicio, arco y cola calculadas individualmente.

Las líneas de visagismo son guías geométricas ajustables, no reglas universales que determinen por sí solas el diseño.

#### Puntos principales por ceja
- inicio superior e inferior;
- arco superior e inferior;
- cola superior e inferior.

Los seis puntos son anclajes semánticos, no una plantilla fija. Añadir puntos intermedios adaptativos según complejidad del contorno y confianza de segmentación.

#### Curvas y contorno
- Curvas Bézier/splines con control local.
- Curva superior e inferior independientes.
- Grosor variable por sección.
- Evitar autointersecciones, orden invertido de límites, picos y discontinuidades.
- Permitir formas rectas, arqueadas, redondeadas, gruesas, finas, cortas, incompletas e irregulares.

#### Simetría
Modos: natural, equilibrado y simétrico. El modo predeterminado conserva geometría individual. La simetría debe ser una transformación de propuesta reversible, nunca sobrescribir los datos observados.

### 5.6 Design Intelligence Engine
Genera automáticamente una propuesta a partir de objetivos y restricciones.

Objetivos configurables:
- conservar vello;
- respetar forma natural;
- equilibrar diferencias;
- alcanzar estilo solicitado;
- mantener proporciones y transiciones;
- minimizar cambios innecesarios.

Cada recomendación incluye:
- parámetros modificados;
- referencias y mediciones utilizadas;
- zonas afectadas;
- nivel de confianza;
- advertencias y supuestos;
- motivo de la recomendación.

La IA generativa explica y ayuda a comparar; no sustituye las mediciones ni puede crear coordenadas anatómicas sin respaldo del motor geométrico. Si la confianza es insuficiente, debe abstenerse y solicitar nueva captura o ajuste manual.

### 5.7 Simulation Engine
Dos modos que comparten geometría:
- Realista: composición no destructiva sobre la imagen original, conservando textura y vello observado.
- Artístico: estilos, grosores, colores y variantes visuales.

La simulación es una visualización aproximada, no garantía del resultado tras depilación, laminado, pigmentación u otro tratamiento.

### 5.8 Professional Workflow Engine
- Perfiles locales y fichas de cliente con consentimiento.
- Historial de sesiones y versiones.
- Anotaciones y preferencias.
- Comparación antes/después.
- Mapa de conservación, precaución y posible intervención.
- Exportación PNG/JPEG, SVG cuando proceda y ficha PDF.
- Borrado y exportación de datos del cliente.

### 5.9 AI Assistant Service
Servicio remoto opcional y seguro. Nunca incrustar claves API en el APK. Enviar preferentemente medidas estructuradas; enviar imágenes solo con consentimiento informado. La app debe funcionar sin el servicio remoto para captura, geometría, edición y guardado.

## 6. Modelo de datos

Entidades versionadas:
- FaceProfile: identificador aleatorio local, versión de esquema, fechas y referencias faciales.
- Capture: imagen local opcional, metadatos de cámara, pose, iluminación/calidad y transformaciones.
- BrowObservation: una por lado; máscara/contorno observado, landmarks, métricas, estimaciones y confianza.
- BrowDesign: puntos semánticos, puntos de control, curvas, restricciones, objetivos y procedencia.
- DesignVersion: instantánea inmutable de cada aprobación o modificación significativa.
- SimulationSettings: modo, materiales visuales, colores y parámetros.
- ReviewRecord: advertencias, correcciones humanas, aprobación y fecha.
- ModelMetadata: versión/hash de modelos y algoritmos.

Distinguir explícitamente:
1. observado;
2. inferido/estimado;
3. propuesto;
4. aprobado.

No almacenar imágenes por defecto si bastan los datos estructurados. Cifrar datos sensibles locales cuando se implemente la gestión profesional.

## 7. Confianza, calidad y abstención

Cada dato relevante tendrá confianza/calidad y estado: válido, parcial, obsoleto o no disponible.

La calidad global no debe ocultar un punto defectuoso: mostrar confianza por referencia, región y curva. Si un arco o cola no se ve bien, no extrapolar silenciosamente. Pausar la recomendación que dependa de ese dato.

En seguimiento en vivo:
- asociar cada resultado al timestamp/frame correspondiente;
- descartar resultados atrasados;
- estabilizar sin introducir retraso excesivo;
- conservar brevemente el último estado válido como obsoleto, con indicador visible;
- recuperar detección antes de permitir edición precisa.

## 8. Seguridad y privacidad

- Local-first.
- Consentimiento granular para cámara, guardado, exportación y envío online.
- No enviar fotos a IA por defecto.
- No utilizar imágenes privadas para entrenar modelos.
- Eliminar perfiles y archivos relacionados desde la app.
- No generar instrucciones de depilación definitivas con baja confianza.
- Mostrar que la decisión final corresponde a la persona/especialista.
- Sin diagnóstico médico ni inferencias sensibles.

## 9. Interfaz

Estudio oscuro profesional, pero con jerarquía visual clara y controles accesibles:
- vista central de rostro;
- selector de cámara y captura;
- capas independientes: anatomía, ceja observada, arquitectura, propuesta y simulación;
- panel de métricas;
- controles de puntos/curvas;
- selector de modo realista/artístico;
- panel de confianza y advertencias;
- undo/redo, reiniciar y versiones.

Los colores de líneas y puntos son personalizables y deben mantener contraste suficiente. No ocultar errores con animaciones o efectos decorativos.

## 10. Stack y estrategia de implementación

Base Android existente:
- Java;
- CameraX;
- MediaPipe Tasks Vision;
- Canvas/Custom Views para overlays;
- almacenamiento privado local;
- módulos Java separados y pruebas unitarias.

Evaluar ML Kit/MediaPipe/ARCore u otros componentes solo con prototipos comparativos. No incorporar dependencias por moda. ARCore/3D es una fase posterior y no requisito para la primera versión.

Paquetes sugeridos (adaptar a la estructura real del repo antes de mover archivos):
- camera/
- capture/
- face/
- browvision/
- coordinates/
- geometry/
- design/
- simulation/
- profiles/
- professional/
- ai/
- ui/
- testing/

## 11. Fases de implementación

### Fase 0 — Auditoría y estabilidad
- Auditar rama actual y estado de cámara.
- Compilar baseline.
- Resolver cámara y transformaciones.
- Crear pruebas reproducibles de coordenadas.
- Mantener main intacta.

### Fase 1 — Geometría fiable
- Modelo de coordenadas explícito.
- Detección facial y referencias.
- Modelo independiente por ceja.
- Seis anclajes semánticos y puntos adaptativos.
- Curvas superior/inferior y restricciones.
- Edición, undo/redo y versiones.

### Fase 2 — Segmentación de ceja
- Dataset de evaluación con consentimiento/licencias.
- Prototipo de segmentación de región.
- Métricas de calidad y generalización.
- Corrección manual y confianza.
- Después, estudiar análisis de filamentos/densidad aparente.

### Fase 3 — Diseño automático
- Objetivos y restricciones.
- Generación de propuesta principal y alternativas.
- Explicabilidad y abstención.
- Validación geométrica.

### Fase 4 — Simulación
- Composición realista no destructiva.
- Modo artístico.
- Comparación y timeline.

### Fase 5 — Profesional y persistencia
- Perfiles, clientes, historial, versiones y exportación.
- Seguridad, consentimiento y borrado.

### Fase 6 — IA remota y 3D
- Servicio seguro y opcional.
- Envío de medidas por defecto.
- Imagen solo bajo consentimiento.
- Estudio de reconstrucción 3D y seguimiento avanzado.

## 12. Criterios de aceptación

### Cámara y coordenadas
- Los landmarks y overlay coinciden sobre el rostro en frontal y con movimientos moderados.
- La alineación se mantiene al cambiar cámara, rotar, redimensionar y cambiar resolución.
- No aparecen desplazamientos sistemáticos por espejo/crop.
- El sistema identifica y muestra pérdida de tracking.

### Geometría
- Puntos arrastrables permanecen anclados al rostro en seguimiento.
- Los puntos de cada ceja son independientes.
- Las curvas no se cruzan ni generan autointersecciones no intencionales.
- Los ajustes son reversibles.
- Simetría nunca destruye el original.
- Cejas atípicas pueden modelarse mediante puntos adaptativos.

### Visión
- Evaluación en distintos tonos de piel, colores de vello, densidades, maquillaje, iluminación y ángulos.
- Medir precisión/recall/IoU de segmentación y error de landmarks con conjunto de prueba reservado.
- No afirmar métricas hasta medirlas.
- Abstención ante calidad insuficiente.

### IA y simulación
- Toda propuesta cita las mediciones que la sustentan.
- No inventa puntos ni asegura resultados físicos.
- Simulación no altera la imagen original.
- El modo offline conserva captura, análisis geométrico, edición y guardado.

### Producto
- Prueba en REDMAGIC 9S Pro Android 16.
- Pruebas en otras relaciones de aspecto/resoluciones cuando sea posible.
- CI exitoso.
- Pruebas automatizadas y verificación manual documentada.
- No distribuir APK ni integrar PR sin cumplir estos criterios.

## 13. Riesgos y mitigaciones

| Riesgo | Mitigación |
|---|---|
| Overlay desplazado | Transformaciones oficiales, tests de puntos y pruebas físicas |
| Landmarks no siguen vello | Segmentación especializada |
| Sesgo por tono/iluminación | Dataset diverso y métricas por grupos de condiciones |
| Simetría artificial | Geometría independiente y modos reversibles |
| IA inventa recomendaciones | Salidas estructuradas, restricciones y abstención |
| Simulación engañosa | Etiquetar como aproximación |
| APK lento o pesado | Modelos opcionales, cuantización y benchmark |
| Privacidad de clientes | Local-first, consentimiento, cifrado y borrado |

## 14. Definición de terminado

Una fase solo se considera terminada cuando:
1. El código está en una rama de trabajo.
2. La compilación CI correspondiente al commit está en verde.
3. Las pruebas unitarias/instrumentadas relevantes pasan.
4. Los criterios visuales y funcionales están documentados.
5. La prueba física se realiza cuando afecta cámara, overlay, rendimiento o interacción.
6. No se han introducido regresiones conocidas.
7. La documentación describe las limitaciones reales.

**Estado inicial de esta especificación:** documento de planificación. No implica que estas funciones ya estén implementadas, compiladas ni probadas.
