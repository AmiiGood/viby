# Jinx — Ideas para próximas versiones

Ya salieron todas las de la lista anterior: letras sincronizadas y Jinx a petición
(2.1), Tu semana con Jinx (2.2), Android Auto (2.3) y Jinx Wrapped (2.4).

Sin ideas elegidas por ahora. Notas para quien siga:
- El Wrapped sale de `data/Wrapped.kt` (cálculo, con pruebas en `WrappedTest`) y
  `ui/WrappedScreen.kt` (historias). La tarjeta comparte piezas con la de
  «Tu semana con Jinx» (`TarjetaResumen`).
- Android Auto vive en el propio `PlaybackService` (MediaLibraryService); el menú
  está en `playback/BibliotecaAuto.kt` y los ids en `playback/IdsAuto.kt`.
