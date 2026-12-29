# BrowLab 0.4.1 — Contornos naturales (propuesta experimental)

## Causa del problema
La versión 0.4.0 dibuja un camino cerrado con diez vértices de MediaPipe mediante
lineTo, que crea un polígono. Los vértices representan referencias anatómicas
aproximadas, no la frontera del vello. Tampoco son un diseño estético por sí solos.

## Cambios
- Contorno único, sin relleno ni segmentos punteados. Curvas cúbicas en el eje
  local de cada ojo, con centro y semiancho coordinados; comienzo redondeado y
  cola convergente. Se conservan los anclajes de edición y se comprueba que el
  contorno no se cruce. Líneas de referencia rectas y continuas al activar puntos.
- Grosor inicial reducido; puntos y rayos opcionales. Los controles de colores,
  cámara, iluminación y edición siguen presentes.
- En la foto frontal se mide contraste local junto a los landmarks. Se exige
  señal consistente en tres estaciones centrales de ambas cejas. Cuando existe
  evidencia, se propone un ajuste limitado al ancho central, respetando el arco,
  la longitud y los extremos anatómicos; puede compararse con la referencia.
  Si falta evidencia, no se genera ajuste automático.
- La propuesta es explicada y requiere confirmación explícita antes de enviarse
  al visor. Se transfiere en memoria como desplazamientos relativos a cada ojo,
  no como posiciones fijas en pantalla. Se conserva la protección ante pérdida
  de continuidad y requiere retomar cambios tras pérdida del rostro.
- No se suben fotografías, ni se usa una API externa.

## Límites y criterios antes de utilizar para depilación
El contraste puede confundir maquillaje, sombras o piel pigmentada con vello.
Las propuestas son simulaciones; la curva no constituye un límite validado de
retirada de pelo. El reanclaje por ejes oculares es 2D relativo, no una malla 3D
multivista registrada. El siguiente paso exige un modelo de segmentación de
cejas validado en imágenes reales, proyección sobre superficie facial y pruebas
físicas de giro, oclusión y luz. La app no debe afirmar perfección estética.

## Verificación
Pruebas JVM: continuidad, orden de puntos, no cruce, espejo, rechazo de
geometría inválida, contraste sintético, transferencia de una sola vez. CI
compila Android y ejecuta las pruebas; instalación y validación presencial en
Red Magic 9S Pro son necesarias antes de usar para depilar.
