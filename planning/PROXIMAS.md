# Jinx — Ideas para próximas versiones

Ya salieron todas las de la lista anterior: letras sincronizadas y Jinx a petición
(2.1), Tu semana con Jinx (2.2), Android Auto (2.3), Jinx Wrapped (2.4), y Radio Jinx y
el respaldo (2.5).

Sin ideas elegidas por ahora. Notas para quien siga:
- El Wrapped sale de `data/Wrapped.kt` (cálculo, con pruebas en `WrappedTest`) y
  `ui/WrappedScreen.kt` (historias). La tarjeta comparte piezas con la de
  «Tu semana con Jinx» (`TarjetaResumen`).
- Android Auto vive en el propio `PlaybackService` (MediaLibraryService); el menú
  está en `playback/BibliotecaAuto.kt` y los ids en `playback/IdsAuto.kt`.
- Radio Jinx: la elección está en `data/SeleccionRadio.kt` (con pruebas) y el motor que
  alarga la cola y aprende de los saltos en `playback/RadioJinx.kt`. Las canciones de la
  radio llevan una marca en sus metadatos: si no la tienen, la radio está apagada.
- El respaldo vive en `data/Respaldo.kt`; `data/RemapeoCanciones.kt` reconoce las
  canciones en otra carpeta u otro teléfono (con pruebas).
- La voz guardada: `data/FonotecaJinx.kt` (disco y copia en `Jinx/voz`) y
  `data/FonotecaSeleccion.kt` (qué audio toca, con pruebas). `VozJinx.locucion` decide
  entre lo guardado, ElevenLabs y la voz del teléfono.
