# BrowLab 0.4.3 · construcción de visagismo por capas

Especificación de 15 referencias aportada por Lix. Construcción en el plano
facial proyectado, corregido por inclinación, sobre puntos detectados por Face
Landmarker y contornos cúbicos suaves. No es una plantilla de una foto ni una
garantía de precisión física. Las capas de construcción son independientes del
contorno y no modifican la propuesta validada por el usuario.

## Cobertura
1. Eje central: punto medio de los cantos internos y perpendicular a los
   centros oculares; se prolonga hacia frente y labio si se detectan.
2. Verticales alares de inicio; se muestran además las del canto interno como
   referencia independiente. La separación típica aportada (20–25 mm) no es
   un objetivo obligatorio.
3. Vertical del canto externo de cada ojo. Limbo lateral opcional cuando
   se estima con suficiente calidad.
4. Dos diagonales de cola por el canto externo. Controles permiten ala nasal,
   centro del labio superior o ambas. Cada rayo llega a la altura de la cola
   estimada; no fuerza su posición lateral.
5–7. Horizontales de referencia inferior, superior y arco: pasan por el nivel
   promedio de los dos puntos observados; se informa la diferencia real.
   No se desplazan cejas para hacer coincidir sus alturas.
8. Comparación en vídeo de ambas condiciones: frente relajada y ojos
   abiertos, después cerrados. Se requieren muestras consecutivas estables,
   cierre bilateral y postura aproximadamente equivalente, con espera máxima
   por condición. Reporta cambios de nivel normalizados; no distingue hueso,
   músculo, error de detección o identidad, ni altera el contorno.
9. Dos divisiones independientes a 61.8% (áurea) y 66.7% de la longitud
   proyectada; se informa la posición observada del arco.
10–11. Dos X de inicio y de inicio-arco, con puntos de cruce si existen;
   se informa su distancia al eje central. Un cruce no demuestra simetría
   tridimensional ni obliga a corregir una diferencia natural.
12. Seis marcas sobre curvas: borde superior e inferior de inicio, arco y
   estación próxima a la cola (91% del cuerpo entre inicio y punta, para no
   colapsar dos puntos en la punta de grosor cero). Se une a la punta final y
   se compara su altura con la base del inicio.
13. Dos secciones transversales intermedias que permiten inspeccionar la
   transición entre inicio y arco; no imponen paralelismo artificial.
14. Espina geométrica por puntos medios de ambos bordes; NO estima orientación
   de pelos individuales ni representa una plantilla validada de nanobrows.
15. Perímetro de Bézier cerrado y continuo. En Controles > Visagismo se pueden
   seleccionar las cuatro capas o Solo perímetro, sin borrarlas de los datos.

## Escala
Sin una medida física se reportan porcentajes relativos a distancia entre
cantos internos; la comparación de ojos utiliza la separación de centros
oculares. Opcionalmente el usuario introduce una medida real previamente
obtenida; esto escala aproximadamente la proyección 2D, no corrige perspectiva
ni profundidad. Valores de 6, 7.5–8 y 9+ mm son referencias aportadas por el
usuario, no umbrales de diseño universales. El sistema no exige usar un
instrumento cerca de los ojos.

## Alcance
Estas líneas permiten diagnosticar discrepancias geométricas, no asegurar
la mejor forma estética ni autorizar depilar según un borde estimado.
El motor de propuesta conserva el funcionamiento de 0.4.2. Ver
[VISAGISM_MAPPING_ES.md](VISAGISM_MAPPING_ES.md) para fuentes y límites.
La comparación de ojos es experimental; se necesita validar con vídeo real.
La segmentación individual de pelo y registro tridimensional persistente
aún no están resueltos. No se infieren milímetros ni huesos a partir de una
selfie; las medidas bilaterales se desactivan cuando la vista no es evaluable.
