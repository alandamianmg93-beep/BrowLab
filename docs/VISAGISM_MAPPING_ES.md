# BrowLab 0.4.2 — visagismo anatómico fundamentado

## Qué cambió
En 0.4.1 la mayoría de los rayos iban del ala nasal a puntos ya elegidos
del contorno. Eso no constituía una comprobación independiente. Se sustituyeron
por construcciones calculadas a partir de cantos oculares, ala nasal, iris
cuando es evaluable, y el sistema de coordenadas facial compensado por roll.

- Inicio: intervalo entre las verticales del canto interno y el ala nasal
  ipsilateral; no se supone que ambas coincidan en todos los rostros.
- Arco: región entre limbo lateral observado y canto externo. Si el iris
  falta o la mirada está desviada, se oculta el limbo; el canto sigue siendo
  una referencia real. El prior 0.75–1.0 de ancho ocular es aproximado y no
  se presenta como una medición del iris.
- Cola: extrapolación del rayo desde la región alar nasal a través del
  canto externo hasta la altura estimada de la ceja. Se calcula el
  desacuerdo con el contorno, no se obliga al contorno a llegar allí.
- En modo completo, eje facial medio proyectado y niveles superior/inferior
  de los dos nacimientos. Son comparaciones, no reglas de simetría perfecta.
- El contorno suave sigue editable. Las guías bilaterales exigen una vista
  frontal aproximada; no se congelan como medidas fiables durante un giro.
- La propuesta fotográfica mide contraste en las zonas centrales y usa
  búsqueda acotada de candidatos: rango del arco, continuidad de curvatura,
  proporción alto/ancho visible y diferencias entre ambas cejas. Solo se
  desplazan bordes centrales hacia dentro, por estación y como máximo un
  8% de la banda observada por borde (o 0.028 del ancho ocular, el menor).
  Esta restricción es un criterio de ingeniería experimental, no una regla
  clínica ni una recomendación de cuánto depilar. Los extremos no se mueven
  automáticamente por falta de segmentación fiable.
- Se muestran métricas normalizadas de ambas cejas y motivos de conservación
  de la forma natural. La propuesta requiere revisión y aprobación.

## Evidencia y alcance
1. Yalçınkaya et al., *Aesthetic analysis of the ideal eyebrow shape and
   position* (2016), PMID 25348339,
   https://pubmed.ncbi.nlm.nih.gov/25348339/
   describe vertical medial de ala/canto interno, rayo hacia canto externo,
   arco sobre limbo lateral y variación individual.
2. Sclafani y Jung, *Desired position, shape, and dynamic range of the normal
   adult eyebrow* (2010), PMID 20231595,
   https://pubmed.ncbi.nlm.nih.gov/20231595/
   hallaron diferencias en preferencia de altura y pico; la localización
   deseada se situó cerca del canto externo. No prescribir una estética por sexo.
3. Hamamoto et al., *Identifying ideal brow vector position* (2013),
   PMID 23426756, https://pubmed.ncbi.nlm.nih.gov/23426756/
   compararon tres métodos de diseño sin encontrar un ganador consistente;
   motiva intervalo, no un único arco obligatorio. Estudio sobre imágenes
   sintéticas femeninas, no validación de BrowLab.
4. Baker et al., *The influence of brow shape on the perception of facial
   form and brow aesthetics* (2007), PMID 17519727,
   https://pubmed.ncbi.nlm.nih.gov/17519727/
   encontró diferencias de preferencia para caras largas y cuadradas en
   imágenes manipuladas. La app usa una preferencia leve para una curva
   menos elevada en proporciones largas, no clasifica caras por un umbral
   clínico, no infiere forma cuadrada solo por el alto/ancho.
5. Ding et al., *The Ideal Eyebrow: Lessons Learnt From the Literature*
   (2020), PMID 32840672, https://pubmed.ncbi.nlm.nih.gov/32840672/
   revisión narrativa de la variación de preferencias; evidencia limitada.
6. Jabbour et al., *The Evolution of Eyebrow Morphology: The Westmore Model
   Revisited* (2018), PMID 29777538,
   https://pubmed.ncbi.nlm.nih.gov/29777538/
   muestra cambios históricos de modelos; la muestra es específica y no
   generalizable a todo usuario.
7. MediaPipe, https://developers.google.com/edge/mediapipe/solutions/vision/face_landmarker
   y https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/python/solutions/face_mesh_connections.py
   proporcionan landmarks anatómicos e índices de iris. No detectan pelos
   individuales ni garantizan coordenadas métricas del ala nasal.

## Pendiente para un sistema fiable
Las reglas no demuestran qué forma es universalmente más atractiva. La
segmentación por contraste confunde sombras/maquillaje; los landmarks no son
bordes de pelo y la perspectiva limita medidas faciales. Se requiere modelo
de vello validado, registro 3D de superficie y validación en dispositivo.
Nunca presentar la simulación como guía definitiva de depilación.
