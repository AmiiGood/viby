# Jinx — Ideas para próximas versiones

Elegidas para después de la 2.1, sin orden fijo. (Letras sincronizadas y Jinx a
petición ya salieron en la 2.1.)

## Jinx Wrapped
Resumen del año: artistas, canciones y horas escuchadas, con Jinx comentándolo.
- El historial ya se guarda desde la 2.1 (`filesDir/historial.jsonl`, una línea JSON por
  canción escuchada ≥30 s: id, titulo, artista, album, inicio, ms, duracion).
- El resumen lo puede narrar Jinx (Claude + voz) y mostrarse como tarjetas compartibles.
- Empezar a registrar cuanto antes: el primer Wrapped útil sería el de 2027.

## Android Auto
Que Jinx aparezca en la pantalla del coche: biblioteca, listas y Caimán FM.
- Pasar de MediaSessionService a MediaLibraryService con árbol de navegación.
- Probar con el Desktop Head Unit (DHU) o un emulador de Android Automotive.
