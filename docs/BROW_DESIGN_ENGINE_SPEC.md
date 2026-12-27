# BrowLab — Motor de visagismo y diseño de cejas

Estado: especificación funcional/técnica para la siguiente etapa. No representa una función ya implementada ni validada en dispositivo.

## Objetivo no negociable

BrowLab no debe limitarse a dibujar una plantilla 2D sobre una fotografía. El diseño debe estar ligado a la anatomía facial observada y seguir la superficie del rostro mientras la persona mueve y gira la cabeza. Los trazos deben servir como guía visual para conservar la forma diseñada y retirar únicamente el vello que quede fuera de ella.

## 1. Modelo facial y seguimiento tridimensional

- Mantener una representación facial canónica por sesión y las observaciones por fotograma.
- Usar los landmarks 3D relativos, la matriz de transformación facial y la topología de la malla para ubicar los puntos de diseño sobre la superficie local de la frente/arco orbital.
- Cada anclaje de diseño debe guardar su referencia a la superficie (triángulo/índices de malla y coordenadas baricéntricas o representación equivalente), no solamente coordenadas x/y de pantalla.
- En cada fotograma, volver a proyectar esos anclajes usando la malla y pose actuales. El overlay debe acompañar traslación, giro, inclinación y cambios de perspectiva; no debe quedarse pegado a la pantalla ni saltar a otro lado del rostro.
- Suavizar temporalmente pose y anclajes para reducir vibración, sin retraso perceptible ni deriva acumulada.
- Cuando una zona se ocluya o el seguimiento pierda confianza, conservar brevemente la última estimación estable, atenuar/indicar incertidumbre y recuperar el anclaje al volver a ser visible. Nunca inventar una trayectoria ni dibujar una guía segura sobre una zona no observada.
- La profundidad de Face Landmarker es relativa, no una medida métrica calibrada. No presentar milímetros ni afirmar reconstrucción 3D métrica sin calibración y validación específicas.
- Las tres fotografías iniciales sirven para estimar y contrastar vistas; no se deben fusionar ingenuamente como si tuvieran escala, distancia o perspectiva idénticas. La captura en movimiento aporta seguimiento temporal y debe ser validada por separado.

## 2. Visagismo y geometría de ambas cejas

Analizar cada lado de forma independiente y considerar asimetrías naturales. La simetría será una opción, nunca una imposición.

Para cada ceja, construir como mínimo seis anclajes editables:
1. inicio superior;
2. inicio inferior;
3. arco superior;
4. arco inferior;
5. cola superior;
6. cola inferior.

Añadir puntos intermedios adaptativos para curvas suaves y una zona de transición. Los puntos deben derivarse de referencias anatómicas verificadas (eje facial/nasal, cantos internos y externos, referencias orbitales y proporciones del rostro), junto con la forma y densidad de la ceja existente. El motor debe diferenciar:
- ceja y vello realmente observados;
- contorno recomendado;
- zona que se conservará;
- vello/zona potencialmente sobrante;
- regiones ocultas o de baja confianza.

El resultado debe explicar por qué propone la forma (proporciones y referencias usadas), ofrecer alternativas de estilo y permitir que el usuario ajuste cada punto y curva.

## 3. Guía para perfilado/depilación

- Mostrar con claridad el contorno que se desea conservar y la región exterior que podría retirarse.
- No confundir sombras, maquillaje, tatuaje/micropigmentación, reflejos o piel con vello.
- La detección de pelo individual y segmentación de la ceja es una etapa necesaria antes de etiquetar una región como sobrante.
- Si la segmentación o el anclaje no tienen confianza suficiente, marcar «revisar» y no recomendar retirar vello de esa zona.
- El diseño debe poder inspeccionarse desde frente, tres cuartos y perfiles, manteniéndose adherido a la superficie.

## 4. Color y legibilidad

Incluir una paleta seleccionable para trazos, puntos y zonas:
- blanco (#FFFFFF);
- negro (#000000);
- cian/turquesa;
- amarillo;
- rojo;
- verde;
- colores personalizados mediante selector.

Blanco y negro deben estar disponibles siempre, no ser colores fijos del sistema. Mantener contraste legible sobre tonos de piel, cabello, maquillaje y fondos claros/oscuros; permitir configurar por separado el color de puntos, contorno recomendado, eje/guías anatómicas y zona potencialmente sobrante. El color nunca será la única forma de comunicar estados: acompañarlo con estilos de línea, etiquetas o patrones.

## 5. Interacción

- Arrastrar puntos y curvas directamente sobre el rostro.
- Conservar ediciones en coordenadas/anclajes faciales, no en coordenadas absolutas de pantalla.
- Permitir deshacer, rehacer y restaurar el diseño original.
- Permitir activar/desactivar por separado puntos, curvas, guías anatómicas, zona sobrante y contorno natural.
- Mantener los controles fuera de la zona principal del rostro y admitir orientación vertical y horizontal.

## 6. Calidad, confianza y recuperación

Evaluar por región: visibilidad, oclusión, estabilidad temporal, calidad de landmarks y coherencia con la malla. La confianza debe ser local a cada punto/segmento; una zona dudosa no debe invalidar automáticamente toda la ceja ni las demás vistas. Al perder el rostro, ocultar o congelar el overlay con un estado explícito y recuperarlo al reidentificar la misma cara, evitando saltos a otra persona.

## 7. Criterios de aceptación en el REDMAGIC 9S Pro

No considerar terminada la función hasta verificar en el teléfono:
- el diseño se adhiere a frente y regiones orbitales en vista frontal, tres cuartos y ambos perfiles;
- al girar e inclinar la cabeza, puntos y trazos siguen la superficie sin separarse, cruzarse, saltar ni deformarse arbitrariamente;
- al volver a mirar al frente, el diseño recupera su posición sin deriva acumulada;
- oclusiones parciales producen incertidumbre localizada y no líneas inventadas;
- ambos lados pueden tener geometrías distintas;
- los seis puntos por ceja y los puntos intermedios se pueden editar;
- blanco, negro y los demás colores pueden elegirse para puntos y trazos por separado;
- la guía distingue claramente contorno a conservar de zona potencialmente sobrante;
- ninguna recomendación de retirar vello se presenta como segura si la detección local es incierta.

## 8. Límites de la versión actual

La versión 0.3.1 analiza imágenes fijas con Face Landmarker y guarda landmarks normalizados y matrices de pose. Todavía no contiene segmentación de vello, fusión métrica multivista, anclajes de diseño sobre malla, seguimiento temporal del diseño, motor completo de visagismo ni mapa fiable de depilación. Esta especificación no debe presentarse como si esas capacidades ya estuvieran implementadas.
