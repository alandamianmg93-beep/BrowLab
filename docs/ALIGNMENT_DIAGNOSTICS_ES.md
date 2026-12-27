# Diagnóstico de alineación del visor

**Estado:** instrumentación diagnóstica; no es una corrección de coordenadas ni autoriza depilación.

## Qué cambia

Cuando el filtro geométrico o de encuadre rechaza un fotograma, BrowLab:
- sigue ocultando las guías;
- muestra una causa concreta en el texto de estado;
- registra en Logcat, bajo la etiqueta `BrowLabAlignment`, cámara activa, tamaño del ImageProxy, rotación, recorte CameraX, tamaño del visor, nariz, mejillas y matriz de transformación.

La instrumentación no cambia la matriz, no amplía límites ni elimina validaciones. Su propósito es identificar si el rechazo se debe a un punto fuera de pantalla, geometría de mejillas comprimida, pose lateral o transformación.

## Prueba física requerida

1. Instalar únicamente el APK de esta rama cuando CI confirme compilación y pruebas.
2. Abrir el visor sin iniciar una depilación real.
3. Mirar de frente y observar si aparece una causa de pausa.
4. Girar lentamente a izquierda y derecha, regresando al frente.
5. Cambiar entre cámara frontal y trasera y repetir.
6. Tomar una captura de pantalla cuando aparezca el mensaje exacto. No seguir depilando con las guías pausadas.

Si se dispone de ADB, filtrar el registro con:

```bash
adb logcat -s BrowLabAlignment:W
```

Compartir el mensaje mostrado o la línea de Logcat permite distinguir un problema de encuadre, pose o transformación.

## Criterio de aceptación

No declarar resuelto el seguimiento hasta que los trazos coincidan visualmente con la misma anatomía en frontal, tres cuartos y ambos perfiles, y al cambiar de cámara/orientación sin saltos ni deriva. La CI verde solo confirma compilación y pruebas automatizadas; no sustituye esta comprobación en el REDMAGIC 9S Pro.

## Versión 0.4 de prueba (27 de diciembre de 2026)

- CameraX recibe coordenadas del buffer sin recortar y sin girar. BrowLab deshace el
  giro de las coordenadas extraídas del fotograma vertical una sola vez.
- El mapeo comprueba las cuatro esquinas del recorte y el espejo de la cámara activa.
  Se reconfigura la cámara cuando cambia la orientación del dispositivo o el visor.
- En Controles, abre **Probar alineación · ojos y nariz**. Comprueba primero que
  los círculos coinciden con la nariz y las esquinas de los ojos. Toca el estado
  para ver resolución, giro, recorte, dimensiones y retraso de procesamiento.
- El vídeo en vivo se procesa secuencialmente; los fotogramas atrasados no se
  dibujan. Si se pierde brevemente una detección estable, se atenúa la última
  referencia durante un máximo de 160 ms. Es una referencia anterior, sin puntos
  de intervención. No equivale a un detector de manos ni a reproyección 3D.
- Los ajustes manuales pasan a coordenadas relativas a cada ojo. Se suspenden
  cuando se pierde la continuidad y requieren revisión para retomarse.
- El visor y las fotos comparten las referencias superiores e inferiores del
  modelo facial. Se marcan inicio, cola y arco cuando este es distinguible.
  Los diez puntos de cada ceja son vértices aproximados de la malla facial,
  no límites de vello obtenidos por segmentación.
- Importar vídeo analiza hasta 24 fotogramas localmente y sugiere candidatos
  de frontal y giros opuestos a partir de la posición nasal y el detalle visual.
  La persona decide a qué vista asignarlos y los acepta individualmente.
- Una foto con giro frontal incompatible o perfiles que no son opuestos
  permite revisar los resultados individuales sin reemplazar el perfil guardado.

La compilación del primer cambio de cámara (commit 6d66fe84) y las pruebas de
CameraX con Robolectric pasaron en el run 254. Falta validar físicamente en
REDMAGIC 9S Pro la alineación, la iluminación, la estabilidad al girar y los
resultados del vídeo. El APK continúa siendo de evaluación. Todavía no existe
segmentación de vello, reconstrucción 3D fusionada, asistente conversacional
ni modo de depilación validado.

## Inspección de superficie estimada

Se añadió un visor interactivo de la observación frontal mediante la topología
de 468 vértices de MediaPipe (898 triángulos, Apache 2.0). La rotación y ampliación
se aplican a las tres coordenadas de los puntos; la textura opcional reutiliza
los píxeles de la foto frontal. Se ocultan triángulos orientados fuera de la
vista de origen o de destino. La profundidad es relativa y aproximada, y la
textura lateral sigue siendo una reproyección, no una observación de ese lado.
No se fusionan vistas, ni se generan superficies posteriores, ni se habilita
la depilación desde el modelo. Licencia incluida en assets.
