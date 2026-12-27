# BrowLab — especificación maestra de producto y ejecución

**Versión:** 1.0  
**Fecha de corte:** 27 de diciembre de 2026  
**Estado:** requisitos de producto consolidados; desarrollo y validación pendientes por fases.  
**Rama de documentación:** `docs/browlab-master-product-spec`  
**Base técnica revisada:** `feature/photo-video-intake`, commit `045763391e9efc04b3eb89a633fa1bab77f01d94`.  
**Base estable revisada:** `main`, commit `9bf22f7c4b53c4bcea6753a2a6ba4f730e279535`.

> Este documento registra lo que se acordó construir. No declara que las capacidades futuras ya estén implementadas, ni que una prueba de CI sustituya las pruebas físicas en el REDMAGIC 9S Pro.

## 1. Producto y objetivo

BrowLab será un estudio Android de análisis anatómico facial, visagismo y diseño individualizado de cejas, para uso personal y profesional. Debe observar el rostro, analizar ambas cejas por separado, construir una representación facial tridimensional, proponer diseños explicables, permitir simularlos y asistir durante el perfilado o la depilación.

La aplicación no impondrá una plantilla universal ni una simetría artificial. La meta no es prometer una «ceja perfecta» objetiva, sino proponer el diseño más razonado para la anatomía observada y las preferencias de la persona, explicar sus ventajas y límites y dejar la decisión final bajo control humano.

## 2. Reglas no negociables

1. **Primero observar y validar; después diseñar.** No generar una instrucción de depilación a partir de datos que no estén verificados.
2. Separar siempre cuatro estados: **observado**, **estimado**, **recomendado** y **aprobado**.
3. Analizar cada ceja individualmente. No reflejar una ceja sobre la otra ni imponer simetría.
4. Nunca inventar puntos, contornos, profundidades ni pelos ocultos para completar un diseño.
5. Si la detección es incierta, explicar exactamente qué falta o qué puede estar confundiendo al sistema y preguntar cómo proceder. Una respuesta afirmativa del usuario no convierte una zona dudosa en una zona técnicamente segura para retirar vello.
6. En riesgo anatómico o posible retirada de vello que deba conservarse, la IA debe intervenir: detener la instrucción de depilación, explicar el riesgo y ofrecer una ruta segura de revisión. Las preferencias estéticas siguen siendo decisión del usuario.
7. La geometría aprobada nunca cambia silenciosamente. Las correcciones crean versiones nuevas y conservan la versión aprobada anterior.
8. No llamar «milímetros» o «grados» a medidas estimadas. Solo usar unidades físicas con calibración validada.
9. No presentar landmarks faciales como segmentación de vello ni una matriz de pose como una reconstrucción 3D fusionada.
10. Una función solo se declara terminada después de pruebas automatizadas y pruebas reproducibles en dispositivo.

## 3. Entrada y flujo principal

### 3.1 Entrada al espacio de trabajo

Al abrir la aplicación, la prioridad es entrar directamente al **espacio de trabajo**. Las funciones de gestión, clientes, historial, ajustes y demostración estarán disponibles desde apartados secundarios, sin obligar a pasar por un menú grande antes de trabajar.

Dentro del espacio de trabajo, la persona podrá iniciar un análisis mediante estas tres vías:

1. **Tomar fotografías:** abrir el flujo de cámara/captura independiente del teléfono y obtener tres vistas: frontal, lado izquierdo y lado derecho.
2. **Importar fotografías:** seleccionar tres imágenes de la galería y asignarlas a las vistas correspondientes. Se podrá reemplazar solo la vista insuficiente.
3. **Importar vídeo:** importar un vídeo local de **10 segundos o menos** alrededor del rostro. BrowLab extraerá fotogramas, buscará las mejores vistas frontal y laterales, mostrará los candidatos y permitirá confirmar o repetir solo la vista necesaria.

Las tres vías deben alimentar un único contrato versionado de sesión y el mismo motor de análisis. La importación de vídeo es una fuente adicional de ángulos, no una garantía por sí sola de reconstrucción métrica.

El análisis basado en imágenes es el flujo principal. El vídeo es alternativo. La cámara en vivo se conserva como herramienta secundaria para análisis y trabajo, no como sustituto de las tres vías anteriores.

### 3.2 Escaneo en vivo y flujo de depilación

- Las cámaras frontal y trasera, cuando se utilicen para análisis facial en vivo, deben usar vista previa y análisis continuo de fotogramas (Preview + ImageAnalysis), no cambiar a modo de fotografía.
- El flujo de trabajo/depilación no debe ofrecer captura fotográfica ni grabar o guardar vídeo automáticamente.
- La captura de fotografías existe en su ruta independiente «Tomar fotografías».
- No mostrar un contador de FPS al usuario.
- Las combinaciones de resolución/FPS solicitadas deben detectarse y probarse en el dispositivo. Las capacidades declaradas del teléfono (trasera hasta 4K/60 y frontal hasta 1080p/30) son objetivos de evaluación, no perfiles garantizados para CameraX, MediaPipe y el resto de los casos de uso simultáneos.
- Si se cambia de cámara, orientación, resolución, crop o espejo, cada resultado debe quedar asociado a la transformación exacta del fotograma que lo produjo.

### 3.3 Vistas y aceptación

Vistas mínimas: frontal, izquierda y derecha. Cada una tendrá estado propio: pendiente, candidata, aceptada, insuficiente o reemplazada. Se podrán aceptar las vistas buenas y repetir únicamente la que falte. Si las vistas se contradicen, el sistema mostrará el conflicto y su incertidumbre; no promediará geometrías incompatibles a ciegas.

La comprobación de calidad debe orientar, no provocar repeticiones infinitas. Una advertencia general no debe bloquear todo el flujo. Sin embargo, si falta una referencia esencial para una recomendación concreta, esa recomendación sí debe quedar bloqueada y se debe pedir la vista específica que permita resolverlo.

## 4. Cámara e interfaz de trabajo

La experiencia de cámara combinará un visor minimalista con un panel híbrido desplegable:

- Rostro despejado; no colocar paneles grandes ni controles encima de cejas u ojos.
- Flash en la esquina superior izquierda.
- Cambio de cámara en la esquina inferior derecha.
- Panel de funciones que se abre deslizando desde arriba. Los controles ya existentes se conservan y reorganizan; no se eliminan solo para simplificar la pantalla.
- Símbolo/logotipo BrowLab discreto, transparente y sin texto de marca invasivo.
- Diseño adaptable a orientación vertical y horizontal.
- Apariencia de herramienta profesional de cámara; iconos reconocibles y etiquetas al abrir el panel.
- Luz frontal de pantalla con iluminación periférica y un óvalo central transparente que deje visibles cejas y ojos. No debe tapar el rostro ni convertirse en una superficie opaca.
- Temas claro y oscuro intercambiables.
- Interfaz en español inicialmente y arquitectura preparada para otros idiomas.
- Identidad visual y logotipo propios de BrowLab.

## 5. Análisis anatómico y observación de cejas

El motor debe estudiar, cuando sean visibles y fiables, la forma y proporciones del rostro, eje central, ojos, distancia entre ojos, párpados, cejas, nariz, frente, pómulos, sienes y mandíbula. Debe distinguir asimetría facial de asimetría de cejas.

Para cada ceja se analizarán por separado, según la capacidad real de los modelos: contorno, densidad aparente, grosor, longitud, dirección del vello, continuidad, zonas despobladas, transiciones y crecimiento visible. También debe distinguir vello de piel, maquillaje, tinte, tatuaje/micropigmentación, sombras, reflejos y oclusiones. Cuando no pueda diferenciarlos de forma fiable, debe solicitar confirmación y marcar incertidumbre.

El sistema distinguirá visualmente:
- vello/ceja observados;
- geometría anatómica de referencia;
- diseño recomendado;
- diseño aprobado;
- zona que debe conservarse;
- zona potencialmente sobrante;
- zona dudosa, ocluida o no evaluable.

No describirá un límite de vello como preciso si solo dispone de landmarks faciales.

## 6. Visagismo y motor de diseño

### 6.1 Filosofías disponibles

La persona podrá elegir entre:
- respetar principalmente la anatomía y el crecimiento natural;
- buscar una armonía estética más marcada, aunque cambie la forma natural;
- combinar ambos enfoques.

La IA entregará una propuesta principal y alternativas. Debe comparar la ceja actual con las propuestas, explicar qué cambia y por qué y señalar cuándo la forma actual ya resulta adecuada.

### 6.2 Anatomía, puntos y curvas

Cada lado se calculará independientemente. Para cada ceja habrá al menos seis anclajes semánticos:
1. inicio superior;
2. inicio inferior;
3. arco superior;
4. arco inferior;
5. cola superior;
6. cola inferior.

Se añadirán puntos intermedios adaptativos para describir curvas reales. Los seis anclajes no son una plantilla rígida. El motor debe conservar la relación anatómica entre referencias, curva superior, curva inferior, grosor y transición hacia la cola.

La persona podrá elegir entre dos alcances de intervención: retirar solo sobrantes respecto a la ceja actual o rediseñar la forma completa. La aplicación debe poder recomendar una alternativa mejor, pero justificarla y permitir comparar ambas opciones.

### 6.3 Resultados y explicación

El resultado tendrá:
- resumen visual;
- una puntuación global orientativa, no una calificación universal de belleza;
- detalles ampliables con referencias anatómicas, proporciones y medidas disponibles;
- justificación del inicio, arco, cuerpo y cola;
- explicación de cada modificación;
- alternativas y simulación antes/después;
- recomendaciones de mantenimiento.

La explicación debe referirse a señales medidas en ese rostro y no usar frases genéricas. No mostrar milímetros ni ángulos calibrados sin calibración física real.

## 7. Reconstrucción y visualización 3D

La reconstrucción 3D es un requisito del producto, no algo que pueda darse por implementado por almacenar landmarks 3D relativos o matrices de pose.

Se desean dos presentaciones enlazadas al mismo modelo:
- modelo realista que conserve la apariencia y textura de la persona;
- modelo anatómico simplificado que destaque rostro, referencias y cejas.

Se podrá girar y acercar el modelo, inspeccionar frente, tres cuartos y ambos perfiles. La rotación y el zoom nunca deben romper la correspondencia anatómica ni desplazar arbitrariamente el diseño.

Los puntos y curvas deberán quedar anclados a la superficie facial (por ejemplo, mediante referencias estables a la malla/topología y coordenadas locales, no solo coordenadas de pantalla). Cada fotograma reproyectará el diseño usando la pose y la superficie actuales. La fusión de las tres vistas deberá resolver escala, perspectiva, correspondencia y discrepancias; si no puede hacerlo, mostrará limitaciones en vez de afirmar exactitud métrica.

Criterio obligatorio: comprobar que los trazos permanecen coherentes mientras la persona gira la cabeza. Si la superficie o la pose no se puede estimar con suficiente fiabilidad, se suspende la guía de depilación de esa zona.

## 8. Seguimiento en vivo, manos y oclusiones

Durante el modo de trabajo, el sistema debe tolerar que la persona se mire en el teléfono o en un espejo con el teléfono a un lado.

Cuando una mano, pinza, cepillo u objeto tape parcial o totalmente una ceja:
- conservar brevemente la última referencia fiable;
- mostrar un indicador discreto de oclusión;
- evitar avisos grandes sobre el rostro;
- no apagar todas las guías por una oclusión breve si todavía pueden reproyectarse con seguridad;
- no conservar indefinidamente una guía obsoleta;
- si la cabeza se mueve y la posición ya no puede calcularse con seguridad, retirar la indicación de intervención hasta recuperar y verificar el seguimiento.

Al recuperar la vista, debe identificar la continuidad de la misma cara y comprobar estabilidad antes de reactivar guías. No dibujar geometría inventada, no saltar a otra persona y no mostrar una guía desplazada como si fuera correcta.

## 9. Modo Depilación y asistencia paso a paso

Debe existir un modo especial **Depilación** que reduzca o bloquee controles que puedan activarse accidentalmente al tocar la pantalla.

La asistencia será secuencial:
1. indicar el siguiente pelo o pequeña zona;
2. explicar por qué se recomienda esa intervención;
3. indicar qué conservar y qué no tocar;
4. permitir que la persona marque «ya terminé esta zona»;
5. volver a analizar y verificar el cambio;
6. advertir si parece que se está retirando vello que pertenece al diseño aprobado.

La IA intervendrá activamente si detecta un riesgo anatómico o la posible retirada de vello importante: detendrá la instrucción, explicará el motivo y propondrá una comprobación segura. En asuntos estéticos podrá aconsejar y ofrecer alternativas, pero la decisión será de la persona.

Si se retira accidentalmente un pelo importante, BrowLab explicará qué cambió y propondrá una nueva versión; **solo la aplicará cuando el usuario la autorice**.

El diseño completo deberá validarse desde frontal y ambos perfiles antes de que se permita aprobarlo. La aprobación del diseño es obligatoria antes de iniciar la depilación. La detección de baja confianza no puede convertirse en una instrucción segura mediante una simple confirmación.

## 10. Asistente de IA local y explicable

- Todo el análisis, segmentación, geometría, seguimiento, reconstrucción y diseño se ejecutará localmente en el teléfono. No se enviarán fotos o vídeos a una IA online.
- La persona podrá conversar libremente con el asistente sobre su rostro y sus diseños. Las instrucciones deberán poder expresarse en lenguaje sencillo.
- La IA explicará sus recomendaciones con referencias anatómicas y los datos realmente disponibles.
- Propondrá alternativas y comparará sus diferencias.
- Revisará sus propias conclusiones buscando incoherencias antes de presentar un diseño.
- Reconocerá cuando no sabe algo y pedirá la información que falta.
- Contrapondrá preferencias estéticas y consecuencias anatómicas sin imponer un estilo.
- No podrá crear coordenadas anatómicas o instrucciones de depilación sin respaldo de los motores de visión y geometría.
- Mantendrá un registro de propuestas, explicaciones, cambios aceptados, rechazados y correcciones.
- Las actualizaciones de modelos serán manuales; conservarán la versión previa para permitir regresar si una nueva versión produce peores resultados.

La modalidad exacta de entrada del asistente (texto y/o voz) queda por cerrar. No es requisito para la primera implementación del motor local.

## 11. Experiencia personal, profesional y demostración

BrowLab tendrá:
- flujo personal sencillo, automático y sin pasos innecesarios;
- modo profesional para gestionar varios clientes;
- fichas de cliente independientes;
- fotografías y sesiones asociadas a cada cliente;
- historial de diseños, favoritos y comparación de versiones;
- resumen principal con detalles profesionales desplegables;
- modo de demostración accesible desde la aplicación, para probar funciones sin crear una ficha de cliente ni guardar datos personales.

El asistente de depilación mostrará qué conservar, qué podría retirarse y qué zonas no deben tocarse. Los controles avanzados no deben obligar a un usuario no experto a editar puntos manualmente; las instrucciones en lenguaje sencillo son el método principal. La edición manual puede existir como herramienta avanzada.

## 12. Persistencia, privacidad y recuperación

- Fotografías, vídeos, perfiles, modelos y fichas permanecen en el almacenamiento local privado.
- No se transmite información al exterior para el análisis.
- Exportación manual iniciada por el usuario.
- Cada cliente tendrá datos e historial aislados.
- Borrar un cliente eliminará permanentemente sus fotos, vídeos, modelos, sesiones, diseños e historial asociados, con confirmación clara.
- Guardado automático del progreso y recuperación de una sesión interrumpida.
- Deshacer y rehacer cambios, incluyendo propuestas de IA que se puedan previsualizar antes de aceptar.
- Diseños favoritos recuperables.
- Registro consultable de decisiones de la IA por ficha.
- Copias de seguridad/migraciones controladas antes de cambios de esquema o actualización.
- Reversión a versiones anteriores de la aplicación sin perder los datos locales.
- Las medidas de cifrado y protección de los datos profesionales deberán definirse e implementarse antes de habilitar la gestión de clientes en una entrega pública.

**Protección del diseño aprobado — decisión aún no cerrada:** se recomienda tratar cada aprobación como una instantánea inmutable y crear una nueva versión para cualquier cambio. El diseño aprobado anterior seguirá disponible. Esta es la opción segura por defecto para evitar modificaciones accidentales, pero debe confirmarse antes de fijar la interacción definitiva.

## 13. Informes y exportación

El informe PDF profesional podrá incluir:
- fotografías originales y vistas seleccionadas;
- análisis anatómico, referencias y medidas con sus unidades correctas;
- observaciones y estimaciones separadas;
- diseño recomendado y diseño aprobado;
- explicaciones, advertencias y recomendaciones de mantenimiento;
- imágenes del modelo 3D desde varias perspectivas;
- comparación antes/después;
- historial de versiones cuando se solicite.

El modelo 3D podrá representarse mediante vistas/imágenes exportadas. No se afirmará que el PDF incorpora un modelo 3D interactivo salvo que se implemente un formato y visor que realmente lo permitan.

## 14. Arquitectura técnica objetivo

Base actual: Android nativo en Java, CameraX, MediaPipe Tasks Vision/Face Landmarker, Canvas para overlays y almacenamiento local.

Módulos lógicos deseados:
- Capture & Session Engine;
- Camera/Coordinate Mapping;
- Face & Pose Engine;
- Brow Region Segmentation;
- Hair/Texture Analysis;
- Appearance Separation;
- Facial Surface / 3D Reconstruction;
- Brow Geometry Engine;
- Design Intelligence;
- Simulation;
- Depilation Guidance & Occlusion Tracking;
- Local Profile / Client Store;
- Reports & Export;
- UI, accessibility, localization y diagnostics.

La detección facial general no sustituye una segmentación especializada de ceja. El producto requiere datos/modelos de ceja con licencias claras para uso comercial, consentimiento y evaluación representativa. No incorporar pesos entrenados con conjuntos de datos no comerciales o con derechos inciertos al producto profesional. No introducir un motor gráfico externo por defecto: elegirlo solo si el prototipo demuestra que es necesario para el 3D requerido.

## 15. Prueba de funcionamiento y criterios de aceptación

Antes de una sesión, la prueba de funcionamiento debe comprobar cámara frontal/trasera, permisos, detección facial, mapeo de coordenadas, seguimiento, luz frontal, espacio de almacenamiento y disponibilidad de modelos. Debe explicar fallos concretos y no limitarse a una animación de «correcto».

Criterios mínimos de aceptación:
- landmarks y guías coinciden sobre el rostro con ambas cámaras, rotaciones, espejo y orientaciones;
- no aparece el aviso «alineación facial fuera del marco esperado» por un error de transformación o un filtro geométrico injustificado;
- las guías permanecen adheridas en frontal, tres cuartos y ambos perfiles;
- la oclusión no produce líneas inventadas ni instrucciones peligrosas;
- los puntos de ambas cejas son independientes y la geometría no se cruza ni deriva;
- la segmentación distingue, con métricas medidas, pelo, piel y factores que pueden confundir;
- cualquier zona no evaluable se identifica y no genera una orden de retirada;
- el diseño se valida desde tres ángulos antes de su aprobación;
- el modo Depilación puede guiar una zona, recibir «terminé» y verificarla;
- cierre forzado, recuperación, undo/redo, versiones, exportación y borrado funcionan sin corrupción;
- la prueba de funcionamiento detecta fallos reales;
- el rendimiento, la temperatura, la batería, memoria y latencia se miden en el REDMAGIC 9S Pro.

Las pruebas deben cubrir distintas formas de rostro, piel y vello, densidades, maquillaje, pigmentación, sombras, iluminación, cámaras y oclusiones. Se debe medir el error y la abstención por punto/zona; no inventar porcentajes de precisión antes de medirlos.

## 16. Estado real del repositorio al corte

### 16.1 Base estable `main`

La rama `main` sigue siendo la base estable y contiene la versión inicial del prototipo: app Android Java, cámara y análisis facial básicos con MediaPipe, overlays preliminares y almacenamiento local de perfil/landmarks. El README de esa rama deja claro que esos landmarks no segmentan pelos ni representan una reconstrucción 3D.

### 16.2 Rama de captura `feature/photo-video-intake` — commit `07c1414`

La PR #13 está abierta en estado **draft** y se basa en `fix/portrait-camera-first-layout`. Su rama incluye:
- entrada de tres vistas;
- captura/importación de fotos e importación de vídeo;
- reemplazo/aceptación individual de cada vista;
- análisis de imágenes con MediaPipe;
- referencias anatómicas 2D preliminares sobre fotos;
- visor secundario frontal con Preview + ImageAnalysis/LIVE_STREAM;
- iluminación frontal con óvalo transparente;
- pruebas unitarias y flujo de compilación CI.

Límites declarados en la propia PR:
- las guías son landmarks 2D preliminares, no segmentación de vello;
- la selección de fotogramas de vídeo no es aún selección automática por calidad/pose;
- la restauración de sesión tras cierre forzado está pendiente;
- las pruebas instrumentadas/físicas siguen pendientes;
- no existe todavía seguimiento 3D adherido a una superficie facial fusionada.
La PR #14 cerrada integró su cambio en la rama de captura de la PR #13; eso no significa que se haya integrado en `main`.

**Instrumentación añadida en el corte 27-12-2026:** la validación de alineación ahora informa qué condición concreta rechaza el fotograma y registra bajo `BrowLabAlignment` los datos de cámara, dimensiones, rotación, recorte, anclas y matriz de CameraX. Esta instrumentación conserva el ocultamiento de guías y **no es una corrección del mapeo**. La prueba física sigue pendiente. Procedimiento: `docs/ALIGNMENT_DIAGNOSTICS_ES.md`.

### 16.3 No declarar implementado todavía

No considerar implementados por el solo hecho de estar especificados:
- segmentación y análisis fiable de pelos individuales;
- densidad, dirección y longitud de vello validadas;
- motor completo de visagismo y propuestas explicables;
- reconstrucción 3D fusionada/calibrada y anclajes sobre superficie;
- seguimiento 3D robusto durante oclusiones y depilación;
- mapa seguro de conservación/retirada;
- simulación realista/artística completa;
- aprobación/versionado completo, undo/redo y recuperación de sesión;
- modo profesional, clientes, borrado integral e informes PDF;
- asistente de IA conversacional completamente local;
- aprendizaje de preferencias, favoritos e historial de decisiones;
- prueba completa de hardware/funcionamiento y rollback de app/modelos.

## 17. Orden recomendado de ejecución

**Fase 0 — Estabilizar la cámara (bloqueante).** Resolver el mapeo de coordenadas y el rechazo de «alineación facial fuera del marco esperado» en el REDMAGIC. Probar frontal/trasera, espejo, rotación, crop y orientación. No avanzar a depilación en vivo mientras los trazos no coincidan físicamente.

**Fase 1 — Captura y sesión confiable.** Terminar las tres entradas, calidad por vista, reemplazo individual, contrato común, persistencia/restauración y prueba de funcionamiento.

**Fase 2 — Visión de ceja.** Conseguir datos y licencias adecuados; construir segmentación de las dos cejas, separación de maquillaje/piel/sombra y evaluación por condiciones. No generar mapa de retirada antes de esta fase.

**Fase 3 — Geometría y visagismo.** Implementar los seis anclajes por lado, curvas adaptativas, objetivos configurables, observación/propuesta/aprobación y explicaciones basadas en mediciones.

**Fase 4 — Reconstrucción 3D y seguimiento.** Fusionar vistas, anclar puntos a superficie, proyectar en tiempo real, gestionar oclusiones y verificar los perfiles. Requiere pruebas físicas repetibles.

**Fase 5 — Simulación y depilación segura.** Simulación realista/artística, comparación, aprobación obligatoria, guía secuencial, confirmación por zonas y detección de cambios accidentales.

**Fase 6 — Persistencia y modo profesional.** Clientes, fichas, historial, favoritos, preferencias, guardado automático, undo/redo, PDF, borrado integral y recuperación.

**Fase 7 — IA local y pulido.** Asistente explicable, autorrevisión, alternativas, pruebas de funcionamiento completas, idiomas, temas, rendimiento y actualización/reversión manual de modelos.

No se debe saltar una fase bloqueante por presión de mostrar una función visualmente atractiva. La prioridad es que las guías sean correctas y se abstengan cuando no puedan serlo.

## 18. Decisiones todavía abiertas

1. Confirmar si los diseños aprobados quedan protegidos como versiones inmutables (recomendación: sí).
2. Confirmar si el asistente acepta solo texto en primera entrega o también voz.
3. Definir consentimiento, cifrado, exportación y borrado para clientes profesionales.
4. Definir criterios cuantitativos de aceptación para segmentación de vello, error de curvas y seguimiento 3D después de construir el conjunto de prueba.
5. Elegir renderer 3D/modelos finales únicamente después de prototipos y mediciones en el teléfono.

---

**Regla final de producto:** BrowLab debe preferir detener una instrucción, explicar la incertidumbre y pedir una comprobación antes que guiar una depilación incorrecta.


---

## 18. Registro de implementación — 27 de diciembre de 2026

Esta sección separa requisitos de producto, código existente y validación comprobada.

### Base técnica incorporada en la rama de trabajo

- Se conserva el flujo de entrada de tres vistas (frontal, perfil izquierdo y perfil derecho), captura/importación y revisión individual.
- Se conserva el análisis de imágenes con Face Landmarker y el almacenamiento local del perfil derivado.
- Se conserva el visor de cámara en flujo continuo y el filtro de seguridad de alineación. El diagnóstico de alineación no equivale a una corrección.
- Se añade `FacialAnatomyAnalyzer`, un analizador geométrico puro que calcula proporciones relativas de la imagen frontal: ancho/alto facial respecto a distancia ocular, separación interocular respecto a anchura ocular, proporción de anchura ocular, anchura nasal y bucal, y separación ceja-ojo.
- Se añade un índice descriptivo de asimetría basado en diferencias normalizadas entre pares de referencias. No fuerza simetría ni genera una puntuación estética.
- Los resultados se guardan como proporciones relativas de la imagen; no son milímetros ni mediciones físicas calibradas.
- Se añaden pruebas unitarias para geometría simétrica, asimetría, landmarks ausentes y coordenadas inválidas.

### Validación

- Rama: `feature/anatomy-analysis-foundation`.
- Pull request: #16, abierta en draft contra `main`.
- Commit de integración de anatomía: `c069ceace77b35e4d78e104e2c9dacb0c82fc197`.
- Commit de activación de CI en la rama: `466ccf29933a53fb10d60f2dab87d2eeaf115cff`.
- GitHub Actions run #142 (`52145389817`) observado en estado `in_progress`; no se declara compilación ni pruebas correctas hasta conocer la conclusión.
- No se ha realizado prueba física en el REDMAGIC 9S Pro para esta nueva fase.

### Capacidades que siguen sin implementarse

- Segmentación de la región real de cejas y detección individual de pelos.
- Seis anclajes semánticos por ceja y curvas adaptativas basadas en pelo real.
- Fusión multivista y reconstrucción 3D adherida a la superficie facial.
- Seguimiento robusto bajo oclusiones y durante giros.
- Motor de visagismo con alternativas explicables y simulación realista.
- Modo Depilación, zonas de seguridad, confirmaciones y prevención de errores.
- Asistente local con sugerencias, aprendizaje de preferencias y control por voz.
- Expedientes profesionales, historial, favoritos, exportación PDF y gestión/borrado de clientes.
- Selector completo de idiomas y temas.

### Próxima secuencia técnica

1. Resolver y probar el mapeo de cámara en el dispositivo sin debilitar los controles de seguridad.
2. Añadir evaluación de calidad por vista (pose, nitidez, exposición, oclusión y visibilidad de cejas).
3. Definir y validar un modelo local de segmentación de cejas/pelo con licencia comercial explícita y datos de evaluación reservados.
4. Construir geometría de diseño basada en observaciones segmentadas, con incertidumbre y abstención.
5. Desarrollar fusión 3D multivista y reproyección sobre superficie.
6. Construir simulación y modo Depilación solo después de validar las etapas geométricas.
7. Completar asistente, estudio profesional, privacidad, exportación y pruebas de aceptación.

**Regla de aceptación:** una función solo pasa a «implementada» cuando existe código integrado, pruebas automatizadas pertinentes y, cuando dependa de cámara/óptica/seguimiento, prueba física documentada. Una pantalla de muestra o un build exitoso no bastan.


### Actualización de implementación — 27 de diciembre de 2026 (continuación)

- El estudio abre directamente en el visor. La acción **Nuevo análisis · Fotos / Vídeo** queda visible sin desplegar controles.
- El flujo de captura continúa disponible como apartado secundario. La entrada por vídeo rechaza clips de más de 10 segundos.
- Se eliminó la puntuación ficticia que se asignaba al importar/capturar una imagen. Una fotografía sin evaluación calibrada queda marcada como **pendiente de revisión**, con indicadores visuales explicativos, pero sin score inventado ni aceptación automática.
- Se añadió ImageQualityAssessor, que calcula resolución de origen, brillo medio, contraste, fracción de píxeles recortados y varianza del Laplaciano como indicadores preliminares. Son orientativos y no sustituyen la comprobación de pose, foco local en cejas, oclusión ni visibilidad.
- Se corrigió la persistencia del perfil: el validador schema 2 acepta mediciones numéricas, por lo que la información descriptiva se mantiene en interfaz/documentación y los valores almacenados son numéricos.
- Se añadió DiagnosticsActivity, accesible desde el panel de controles, para comprobar inicialización del modelo local, motor geométrico, indicadores de calidad y acceso privado al almacenamiento. La autoprueba declara explícitamente que no valida cámara, 3D, segmentación ni depilación.
- Se separaron dos indicadores que no deben confundirse: **desviación bilateral facial 2D** (cinco pares de landmarks faciales, excluyendo cejas) y **desviación de dos anclajes de ceja** (solo un par de landmarks, no forma completa ni análisis del vello). Se añadieron pruebas para que una alteración de ceja no contamine el índice facial y viceversa.

**Límites vigentes:** los indicadores de calidad no evalúan todavía calidad regional de cejas ni pose; la selección de vídeo sigue siendo muestreo temporal y selección manual; los dos índices bilaterales son geometría 2D orientativa, no una puntuación de simetría estética ni una medición calibrada. Continúan pendientes la segmentación real del vello, los seis anclajes por ceja, el 3D fusionado, el seguimiento durante oclusiones, visagismo, simulación, modo Depilación y herramientas profesionales.


### Actualización de implementación — evaluación separada de zonas de cejas

- Se añadió EyebrowRegionAssessor para obtener dos recuadros aproximados independientes desde los landmarks de la ceja A y B.
- Se calculan brillo, contraste, clipping y detalle de alta frecuencia por separado en cada recuadro de la fotografía frontal.
- El análisis local de recuadros no activa la alerta de resolución de la imagen completa; conserva dimensiones y métricas de cada zona por separado en el perfil numérico local.
- Si faltan landmarks o la geometría de una región es degenerada, esa región queda como no evaluable; no se fabrica una caja a partir de puntos incompletos.
- La interfaz explica que las zonas incluyen piel circundante y no son máscaras de pelo. No distinguen vello, maquillaje, tatuaje ni piel por sí solas.

Este avance mejora la revisión de la calidad local antes de futuras etapas de segmentación, pero no detecta todavía pelo individual, densidad, dirección, grosor ni límites de depilación. Tampoco bloquea ni autoriza una recomendación estética.


### Actualización de implementación — base de segmentación local

- Se añadió BrowSegmentationContract para resolver etiquetas distintas de ceja izquierda, ceja derecha, piel y cabello. Rechaza una máscara genérica de cabello si no existen clases independientes de ambas cejas.
- Se añadió BrowMaskAnalyzer para calcular estadísticas de mapas de confianza: cobertura, confianza media, componentes conectados, componente dominante, caja delimitadora y contacto con el borde.
- Se añadieron pruebas unitarias para etiquetas, clases ausentes, máscara vacía, límites, confianza fuera de [0,1] y fragmentación.
- Se documentó la revisión de licencias y datos en docs/BROW_SEGMENTATION_MODEL_RESEARCH_ES.md.

**Estado de segmentación:** aún no existe un modelo aprobado ni pesos en assets; el APK no ejecuta segmentación de cejas. La capa de contrato y postprocesamiento es preparación verificable, no una función de visión terminada. Los conjuntos públicos con etiqueta CC BY 4.0 se mantienen como candidatos porque la procedencia de imágenes no está descrita suficientemente; los pesos derivados de conjuntos con restricciones no comerciales quedan descartados para el producto comercial. El runtime objetivo es MediaPipe ImageSegmenter local, que requiere un modelo TFLite con metadata y las clases indicadas.
