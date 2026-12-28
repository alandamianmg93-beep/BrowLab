# BrowLab 0.4.5 — motor de diseño basado en la construcción

La propuesta fotográfica se calcula con la misma clase BrowConstruction que
genera la geometría del visor. No se importa una forma de una foto. Cada
alternativa se construye, se evalúa y se contrasta con las bandas iniciales
observadas. La auditoría enumera las 15 referencias, incluyendo las no evaluables.

## Criterios en el objetivo
1. Desviación horizontal de pares de inicios, arcos y colas respecto al eje
   común (se modera por la variabilidad y no fuerza reflexión).
2. Distancia del nacimiento al intervalo delimitado por canto interno y ala
   nasal; extremos protegidos.
3. Distancia del arco a la vertical externa; limbo únicamente si es fiable.
   No se impone arco cuando el original es discreto.
4. Desacuerdo entre punta y rayo seleccionado (nariz, labio superior o ambas
   alternativas; en el tercer caso se escoge por lado la más próxima al
   observado inicial y se conserva esa elección durante el cálculo).
5. Diferencia de base inferior.
6. Nivel superior y grosor de ambos inicios, más comparación de grosor
   central normalizado. No impone milímetros, no mide vello.
7. Diferencia de altura entre máximos de las curvas superiores.
8. Comparación opcional de la variación bilateral entre ojos abiertos y
   cerrados, obtenida en el visor anterior. El usuario debe reservar y
   confirmar que las fotos pertenecen al mismo rostro. Se conserva solo un
   valor normalizado en memoria, una vez, durante diez minutos.
   Sin muestra, se modera la simetría y se muestra no evaluado; con muestra,
   la variabilidad modula el peso, nunca se pretende separar hueso y músculo.
9. Intervalo orientativo entre 61.8% y 66.7% de la longitud sobre eje ocular.
10–11. Desviación del cruce corto y largo respecto al eje común. No se
   exige una X perfecta ni se considera mejora si desaparece una medida
   que existía en el original.
12. Validez de seis puntos, nivel y estrechamiento hasta la cola; conserva
   el arco natural y considera la proporción facial de forma suave.
13. Cambios de grosor de dos secciones entre inicio y arco y continuidad
   del cuerpo antes de su estrechamiento.
14. Curvatura de la línea media geométrica; no es orientación individual
   de pelo.
15. No cruce de bordes, punta afinada y suavidad de las curvas. Restricción
   de validez y discrepancia geométrica calculada.

Todos los criterios estáticos medibles tienen peso positivo. Los pesos son
heurísticos de ingeniería, no validados por un estudio de atractivo. Se
penaliza cualquier empeoramiento y se protege la forma original; el coste
interno no se muestra como calificación estética. No todos los criterios
pueden mejorarse simultáneamente, y algunos son invariantes por seguridad.
El informe indica qué mejoró, se conservó, se comprometió o no se pudo
medir; los índices son normalizados, no mediciones físicas certificadas.

## Búsqueda y límites
Búsqueda determinista de pasos gruesos a finos, movimientos individuales,
pares superior/inferior, pares homólogos entre cejas y estaciones adyacentes.
Solo dentro de las bandas centrales con señal de contraste, como máximo 8%
del ancho de la banda por borde o 0.028 del ancho ocular, el menor. No
añade ni identifica pelos, y no cambia el nacimiento ni la punta. Las
modificaciones globales de forma requieren segmentación validada y suficiente
evidencia del vello. Si la mejora del objetivo es insignificante se conserva
la referencia. Se rechazan contornos inválidos y desapariciones de criterios
previos (no se disfraza pérdida de medición como mejora).

## Interfaz
- Botón Diseñar con fotos o vídeo separa el diseño recomendado del contorno
  estimado que se muestra directamente en la cámara.
- La comparación fotográfica muestra las bandas originales y la propuesta;
  ambas se renderizan con el mismo ajuste y escala.
- Auditoría de las 15 referencias muestra antes/después y compromisos.
- Referencia de cola: cambia el cálculo del diseño, no solo las líneas
  de la vista fotográfica. El método se transmite al visor cuando se aprueba.
- Ojos: opcionalmente reservar el resultado de la comparación previa,
  confirmar el mismo rostro en el análisis y recalcular. Puede retirarse.
- El bloqueo superficial y las validaciones laterales de 0.4.4 se conservan.

El diseño requiere revisión humana y pruebas de cámara reales. No se certifica
la precisión para extracción de vello.
