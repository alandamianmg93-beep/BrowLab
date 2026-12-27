# BrowLab — selección de datos y modelo local de segmentación

**Fecha de revisión:** 27 de diciembre de 2026  
**Rama:** `feature/anatomy-analysis-foundation`  
**Estado:** evaluación técnica y de licencias; ningún peso de segmentación se considera aprobado ni forma parte del APK.

## 1. Requisito funcional

BrowLab no necesita simplemente una máscara genérica de cabello. El motor futuro debe distinguir, como mínimo:

- ceja izquierda y ceja derecha como clases separadas;
- piel;
- cabello;
- regiones que puedan confundirse con la ceja, por ejemplo ojos, gafas, sombras o maquillaje, en cuanto lo permita el conjunto de clases.

Una máscara de región de ceja no significa que el modelo haya segmentado cada pelo. La medición de dirección, longitud, grosor y continuidad de pelo individual requiere un método de mayor resolución y un conjunto anotado específicamente para esos atributos.

## 2. Candidatos de datos encontrados

### face_segmentation-bbe5y — kaorism / Roboflow Universe

- La ficha pública declara licencia CC BY 4.0.
- La versión pública revisada muestra 3.502 imágenes: 2.877 train, 324 validación y 301 test.
- Clases anunciadas: ceja izquierda, ceja derecha, piel, cabello, ojos, nariz, labios, boca interior y fondo.
- No se publica una descripción del origen/procedencia de las imágenes. Por eso la etiqueta CC BY 4.0 es una señal favorable, pero no basta por sí sola para aprobar el uso de imágenes de personas en un producto comercial sin aclarar procedencia y derechos adicionales.
- Evaluación: candidato principal para inspección y prueba de entrenamiento; aún no aprobado como fuente definitiva.

Referencia: https://universe.roboflow.com/kaorism/face_segmentation-bbe5y

### Semantic_hair — PhD / Roboflow Universe

- La ficha pública declara CC BY 4.0 y 1.632 imágenes.
- Clases: beard, eyebrow, hair y mustache.
- La versión pública consultada contiene 1.198 train, 216 validación y 218 test.
- No se publica la procedencia ni una descripción detallada de las imágenes.
- Evaluación: candidato complementario para la clase de ceja/cabello, sujeto a revisar los datos descargados y su procedencia.

Referencia: https://universe.roboflow.com/phd-witpb/semantic_hair-67hxw

## 3. Modelos o conjuntos que no se incorporarán por ahora

### BiSeNet / Face Parsing sobre CelebAMask-HQ

Algunos repositorios publican código bajo MIT, pero sus propios avisos indican que los pesos derivados de CelebAMask-HQ están restringidos a investigación no comercial. No se debe asumir que la licencia del código elimina la restricción de los pesos o del conjunto de entrenamiento.

Referencias:
- https://github.com/yakhyo/face-parsing
- https://huggingface.co/jonathandinu/face-parsing

### LaPa

El repositorio del conjunto LaPa declara uso no comercial. No se utilizará para entrenar o distribuir una función comercial de BrowLab salvo que se obtenga permiso separado por escrito.

Referencia: https://github.com/jd-opensource/lapa-dataset

### MediaPipe ImageSegmenter Hair

La ficha indica Apache-2.0 y segmentación de cabello, pero no declara clases independientes para ambas cejas. Una máscara de cabello no se puede interpretar como dos máscaras de ceja. Puede ser útil en una tarea de cabello, pero no satisface por sí sola el contrato de BrowLab.

Referencia: https://huggingface.co/litert-community/MediaPipe-ImageSegmenter-Hair

### Modelo timworld/eyebrow-t8jox

La ficha indica MIT, pero muestra un conjunto pequeño (46 imágenes en la versión indicada) y un test pequeño. No hay descripción de la procedencia ni evidencia suficiente de generalización a distintos tonos de piel, densidades, maquillaje, tatuaje, sombras, iluminación, perfiles u oclusiones. Se puede inspeccionar como referencia, pero no se aceptará como motor principal basándose solo en esas métricas.

Referencia: https://universe.roboflow.com/timworld/eyebrow-t8jox

## 4. Contrato técnico ya preparado en código

- `BrowSegmentationContract` resuelve los índices de las clases independientes `left eyebrow`, `right eyebrow`, `skin` y `hair`. Falla de forma cerrada si faltan clases o si el modelo solo proporciona una máscara de cabello.
- `BrowMaskAnalyzer` procesa mapas de confianza por clase y calcula cobertura, confianza media de los píxeles seleccionados, componentes conectados, componente dominante, límites y contacto con el borde de la imagen.
- El procesador no simetriza las cejas ni convierte sus estadísticas en instrucciones de depilación.
- Hay pruebas unitarias para asignación de etiquetas, rechazo de clases ausentes, dimensiones erróneas, valores fuera de [0,1], componentes y máscaras vacías.

## 5. Runtime local previsto

El proyecto ya depende de MediaPipe Tasks Vision. Su API oficial `ImageSegmenter` admite modelos TFLite con metadata y produce category masks y/o confidence masks. El contrato de BrowLab puede consumir las máscaras por clase cuando exista un modelo compatible con las etiquetas requeridas.

Referencia oficial: https://developers.google.com/edge/mediapipe/solutions/vision/image_segmenter

Todavía no se incluye un modelo en assets y no se ejecuta inferencia de segmentación en el APK. Esta fase solo deja preparada la validación de etiquetas y el procesamiento determinista de las máscaras.

## 6. Criterios antes de aprobar un modelo

1. Revisar licencia del código, de los pesos, del conjunto de entrenamiento y de cada fuente de datos.
2. Confirmar procedencia y permisos apropiados de las imágenes; conservar las atribuciones exigidas.
3. Evaluar separado por persona, no solamente por imagen, para evitar filtración entre train/valid/test.
4. Construir un conjunto de evaluación propio y reservado con diversidad de piel, cabello, densidad, cejas finas/gruesas, maquillaje, tatuajes, lentes, sombras, reflejos, expresiones, poses y cámaras.
5. Medir IoU/Dice por cada ceja, boundary F-score, falsas detecciones en piel/ojos, estabilidad ante rotación y oclusión, latencia y memoria en Android arm64.
6. Calibrar umbrales de confianza y abstención. No traducir una máscara de ceja a pelos individuales sin supervisión específica.
7. Mantener el modelo local, verificable por hash, versionado y con rollback.

**Decisión actual:** no incorporar pesos de terceros al APK todavía. La prioridad es un modelo entrenado/evaluado con datos de uso comercial justificado y que produzca clases independientes para cada ceja.