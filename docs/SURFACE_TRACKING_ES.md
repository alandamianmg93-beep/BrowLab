# BrowLab 0.4.4 · inspección lateral y diseño fijado

## Preguntas de ingeniería y decisiones
- ¿Contorno real o recomendado? Separamos referencia anatómica estimada y
  propuesta/ajuste. El blanco muestra la referencia cuando se ven ambos
  contornos; el color escogido representa el diseño. Una imagen de simulación
  y el resultado físico no son equivalentes.
- ¿Dónde está la cima del arco? Se calcula el mínimo exacto de la altura
  proyectada de cada cúbica superior en el plano facial compartido, resolviendo
  su derivada cuadrática. No se confunde con el mínimo en el eje de un ojo
  inclinado.
- ¿Puede conservarse la forma aprobada durante un giro? De frente se fijan las
  coordenadas de cada muestra del perímetro y sus seis puntos a ocho triángulos
  de los diez landmarks por ceja mediante pesos baricéntricos. La malla nueva
  transporta las muestras sin ajustar otra forma libremente. Se rechazan
  triángulos plegados, degenerados o fuera del visor. Se mantiene el diseño en
  memoria durante una incertidumbre breve; no se dibuja un borde obsoleto.
- ¿Debe mantenerse visible la ceja oculta? No. La profundidad relativa de
  MediaPipe y consistencia 2D permiten seleccionar una ceja probablemente
  visible. Se usan referencias de altura facial en vez de exigir que ambas
  mejillas y ambos ojos conserven una separación frontal. En perfil se omiten
  mediciones cruzadas y se muestran el perímetro y referencias locales que se
  puedan registrar. No hay garantía de vista lateral extrema, ni un verificador
  de oclusión por manos o de identidad del usuario.
- ¿Qué sucede al perder continuidad? Las interrupciones breves conservan los
  pesos y ocultan los píxeles antiguos. Tras una discontinuidad más larga o
  una observación de varios rostros, se exige retomar de frente manualmente.
- ¿La propuesta debe cambiar el nacimiento y la cola? No sin evidencia real
  de pelo. El optimizador sigue limitado a pequeños cambios dentro de bandas
  centrales de contraste, favoreciendo continuidad, grosor del cuerpo y
  equilibrio. Se reporta la diferencia entre propuesta y bandas observadas;
  no se presenta una calificación universal de belleza.

## Uso
1. De frente, revisar el contorno, o revisar y aceptar una propuesta fotográfica.
2. Controles > Fijar/liberar diseño. La propuesta fotográfica aprobada intenta
   fijarse al encontrar una vista frontal consistente.
3. Vista de contorno: diseño, referencia anatómica o ambas. Girar lentamente;
   en perfil se muestran solo las referencias evaluables de la ceja cercana.
4. Para ver todas las mediciones originales, liberar el diseño y volver al
   frente. Los niveles y cruces compatibles con el diseño fijado se calculan
   sobre sus puntos reproyectados. Las divisiones completas de proporción se
   muestran en el modo de medición original.
5. Si se pierde continuidad, no utilizar las líneas hasta que se confirme la
   posición y, si se solicita, se retome la misma persona de frente.

## Límites
Proyección superficial deformable, no reconstrucción calibrada 3D, no
segmentación de vello, no garantía de seguimiento bajo oclusión, no permiso
automático de extracción. Las pruebas sintéticas comprueban matemáticas,
no calidad de inferencia en un dispositivo real.
