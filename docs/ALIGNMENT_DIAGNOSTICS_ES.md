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
