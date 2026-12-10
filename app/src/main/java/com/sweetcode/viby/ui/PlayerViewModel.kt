package com.sweetcode.viby.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.sweetcode.viby.data.ArtistImages
import com.sweetcode.viby.data.ArtistInfo
import com.sweetcode.viby.data.ArtistNames
import com.sweetcode.viby.data.agrupar
import com.sweetcode.viby.data.Artista
import com.sweetcode.viby.data.MusicRepository
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.model.Station
import com.sweetcode.viby.playback.PlaybackService
import com.sweetcode.viby.playback.toMediaItem
import com.sweetcode.viby.radio.CaimanAlAire
import com.sweetcode.viby.radio.CaimanApi
import com.sweetcode.viby.radio.EstacionCaiman
import com.sweetcode.viby.radio.RadioCaiman
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MusicRepository(app)

    /** Carpeta de música elegida; es donde se guardan las fotos de artista. */
    val carpetaRaiz: Uri? get() = repo.savedFolderUri()

    /** Resuelve (y descarga una vez) las fotos de artista. */
    val artistImages = ArtistImages(app, repo)

    /** Biografías de artista, cacheadas en disco para verlas sin conexión. */
    val artistInfo = ArtistInfo(app)

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    // Biblioteca completa recién escaneada (incluye ocultas); [_songs] es esta menos
    // las ocultas. Se guarda para poder listar y restaurar lo oculto.
    private var _todas: List<Song> = emptyList()
    private val _ocultas = MutableStateFlow(repo.loadHidden())
    val ocultas: StateFlow<Set<String>> = _ocultas.asStateFlow()

    /** Fija la biblioteca cruda y publica la visible (sin ocultas). */
    private fun aplicarBiblioteca(todas: List<Song>) {
        _todas = todas
        refiltrar()
    }

    private fun refiltrar() {
        val visibles = _todas.filter { it.id !in _ocultas.value }
        songById = visibles.associateBy { it.id }
        _songs.value = visibles
    }

    /** Quita una canción de la biblioteca (la oculta; no borra el archivo). */
    fun ocultarCancion(id: String) {
        _ocultas.value = _ocultas.value + id
        repo.saveHidden(_ocultas.value)
        refiltrar()
    }

    /** Vuelve a mostrar una canción oculta. */
    fun mostrarCancion(id: String) {
        _ocultas.value = _ocultas.value - id
        repo.saveHidden(_ocultas.value)
        refiltrar()
    }

    fun restaurarOcultas() {
        _ocultas.value = emptySet()
        repo.saveHidden(emptySet())
        refiltrar()
    }

    /** Las canciones ahora ocultas (para listarlas y poder restaurarlas). */
    fun cancionesOcultas(): List<Song> = _todas.filter { it.id in _ocultas.value }

    /** Borra el archivo del dispositivo (permanente) y lo saca de la biblioteca. */
    fun eliminarCancion(song: Song) {
        viewModelScope.launch {
            if (repo.eliminarArchivo(song.uri)) {
                _todas = _todas.filterNot { it.id == song.id }
                if (song.id in _ocultas.value) {
                    _ocultas.value = _ocultas.value - song.id
                    repo.saveHidden(_ocultas.value)
                }
                refiltrar()
            }
        }
    }

    private val _aliasArtistas = MutableStateFlow(repo.loadArtistAliases())

    /** Artistas ya unificados: sin duplicados por escritura ni colaboraciones. */
    val artistas: StateFlow<List<Artista>> = combine(songs, _aliasArtistas) { lista, alias ->
        ArtistNames.agrupar(lista, alias)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Une dos artistas que son el mismo.
     *
     * Hay alias que ningún nombre delata (Panda y PXNDX), así que los pone el
     * usuario. Se guardan en la app, no en las etiquetas: así se deshace.
     */
    fun unirArtistas(origen: String, destino: String) {
        if (origen == destino) return
        val actual = _aliasArtistas.value
        // Si el destino apuntaba al origen, se quitaría el suelo a sí mismo.
        if (ArtistNames.destino(destino, actual) == origen) return
        _aliasArtistas.value = (actual + (origen to destino))
            .also { repo.saveArtistAliases(it) }
    }

    /** Deshace todas las uniones hechas hacia [destino]. */
    fun separarArtistas(destino: String) {
        _aliasArtistas.value = _aliasArtistas.value
            .filterValues { it != destino }
            .also { repo.saveArtistAliases(it) }
    }

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Señal para que la pantalla de inicio despliegue el reproductor: lo pide
    // Radio, que no tiene el reproductor completo y solo puede volver atrás.
    private val _abrirReproductor = MutableStateFlow(false)
    val abrirReproductor: StateFlow<Boolean> = _abrirReproductor.asStateFlow()

    fun pedirAbrirReproductor() { _abrirReproductor.value = true }
    fun reproductorYaAbierto() { _abrirReproductor.value = false }

    private val _favorites = MutableStateFlow(repo.loadFavorites())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private var songById: Map<String, Song> = emptyMap()

    // Preview de descargas sonando ahora. Como la emisora, no está en songById y
    // hay que guardarlo para poder describir lo que suena.
    private var previewSong: Song? = null

    // Caimán FM: el catálogo vive en disco, así que lo que suena se deduce del
    // mediaId del reproductor (`caiman:<slug>:<radio>`), también si el proceso murió
    // y el servicio siguió sonando.
    private val caiman = CaimanApi(app)
    private var estaciones: List<EstacionCaiman> = caiman.estacionesGuardadas()

    /** La emisora que corresponde a [mediaId], o null si no es de Caimán FM. */
    private fun emisoraDe(mediaId: String?): Station? {
        val (slug, radioId) = CaimanApi.parseMediaId(mediaId) ?: return null
        if (estaciones.none { it.slug == slug }) estaciones = caiman.estacionesGuardadas()
        val e = estaciones.firstOrNull { it.slug == slug } ?: return null
        val r = e.radios.firstOrNull { it.id == radioId } ?: return null
        return e.comoEmisora(r)
    }

    // Orden lógico de la cola (sin barajar) y estado de aleatorio propio.
    // Manejamos el shuffle nosotros para garantizar un rebarajado real cada vez.
    private var baseOrder: List<Song> = emptyList()
    private var shuffleOn = repo.loadShuffle()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controllerReady = false
    private var restored = false

    init {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync().also { future ->
            future.addListener({
                controller = future.get().apply {
                    addListener(playerListener)
                    repeatMode = repo.loadRepeat() // restaura el modo de repetición
                }
                controllerReady = true
                syncFromPlayer()
                rebuildQueue()
                tryRestorePlayback()
            }, MoreExecutors.directExecutor())
        }
        _uiState.value = _uiState.value.copy(
            hasFolder = repo.savedFolderUri() != null,
            shuffleEnabled = shuffleOn, // restaura el aleatorio
        )
        repo.savedFolderUri()?.let { loadFolder(it, useCacheFirst = true) }
        startPositionUpdates()
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromPlayer()
            if (!isPlaying) persistPlayback()
        }
        override fun onPlaybackStateChanged(playbackState: Int) = syncFromPlayer()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
            rebuildQueue()
            persistPlayback()
        }
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            rebuildQueue()
            persistPlayback()
        }
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = syncFromPlayer()
        override fun onShuffleModeEnabledChanged(enabled: Boolean) = syncFromPlayer()
        override fun onRepeatModeChanged(repeatMode: Int) = syncFromPlayer()
    }

    fun onFolderPicked(uri: Uri) {
        repo.persistFolder(uri)
        _uiState.value = _uiState.value.copy(hasFolder = true)
        loadFolder(uri, useCacheFirst = false)
    }

    /** Re-escanea la carpeta (p. ej. tras descargar canciones nuevas). */
    fun refreshLibrary() {
        repo.savedFolderUri()?.let { loadFolder(it, useCacheFirst = false) }
    }

    private fun loadFolder(uri: Uri, useCacheFirst: Boolean) {
        viewModelScope.launch {
            // 1) Carga instantánea desde caché (si hay) para no esperar el escaneo.
            if (useCacheFirst) {
                repo.loadCache(uri)?.let { cached ->
                    aplicarBiblioteca(cached)
                    tryRestorePlayback()
                }
            }
            // 2) Escaneo real (en segundo plano) para reflejar cambios; solo muestra spinner
            //    si no había nada que mostrar.
            val showLoading = _songs.value.isEmpty()
            if (showLoading) _uiState.value = _uiState.value.copy(isLoading = true)
            val list = repo.scanAndCache(uri)
            aplicarBiblioteca(list)
            _uiState.value = _uiState.value.copy(isLoading = false)
            tryRestorePlayback()
        }
    }

    fun play(list: List<Song>, index: Int) {
        val c = controller ?: return
        if (index !in list.indices) return
        // La cola es EXACTAMENTE la lista que tocaste (biblioteca completa, álbum,
        // artista, lista, favoritos…): así una selección se escucha sola, sin que
        // se cuele el resto de la biblioteca. En aleatorio solo baraja esa lista.
        baseOrder = list
        val ordered = if (shuffleOn) shuffledWithFirst(list, index) else list
        val startIndex = if (shuffleOn) 0 else index
        c.setMediaItems(ordered.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
        persistPlayback()
    }

    /**
     * Sintoniza una estación de Caimán FM. La cola pasa a ser sus radios (la primera
     * es la principal y las demás suplentes), así que "siguiente" cambia de radio.
     * Los locutores y los cortes los pone el servicio de audio.
     *
     * A proposito NO llama a persistPlayback(): asi se conserva intacta la cola de
     * musica guardada y al volver a abrir la app se reanuda donde la dejaste.
     */
    fun playEstacion(estacion: EstacionCaiman) {
        val c = controller ?: return
        if (estaciones.none { it.slug == estacion.slug }) estaciones = caiman.estacionesGuardadas()
        // Ya suena esta estación: no se reinicia (y no repite la entrada del locutor).
        if (CaimanApi.parseMediaId(c.currentMediaItem?.mediaId)?.first == estacion.slug) {
            if (!c.isPlaying) c.play()
            return
        }
        baseOrder = emptyList()
        _queue.value = emptyList()
        c.setMediaItems(estacion.radios.map { estacion.toMediaItem(it) }, 0, 0L)
        c.prepare()
        c.play()
        syncFromPlayer()
    }

    /** Está sonando Radio Jinx. */
    val radioJinx: StateFlow<Boolean> = com.sweetcode.viby.data.Jinx.radio

    /**
     * Pone Radio Jinx: una estación sin fin con tu biblioteca, presentada por Jinx.
     * La cola la arma el servicio de audio (ver [com.sweetcode.viby.playback.RadioJinx]),
     * igual que cuando se pide desde el coche.
     */
    fun playRadioJinx() {
        val c = controller ?: return
        if (radioJinx.value) {
            if (!c.isPlaying) c.play()
            return
        }
        baseOrder = emptyList()
        c.setMediaItem(MediaItem.Builder().setMediaId(com.sweetcode.viby.playback.RadioJinx.ID).build())
        c.prepare()
        c.play()
    }

    /** Clip de locución de Caimán FM que suena ahora ("ANUNCIO · Tacos El Pantano"). */
    val clipAlAire = CaimanAlAire.clip

    /**
     * Reproduce algo que no está en la biblioteca: el preview en streaming de un
     * resultado de descargas.
     *
     * Va por el mismo servicio que el resto, no por un reproductor aparte. Así el
     * preview es reproducción de verdad: sigue sonando al salir de la pantalla,
     * sale en el mini reproductor, en la notificación y en la pantalla de bloqueo,
     * y se corta si empiezas otra cosa en vez de solaparse.
     */
    fun playStream(url: String, title: String, artist: String, streamUrl: String, artworkUrl: String?) {
        val c = controller ?: return
        baseOrder = emptyList()
        _queue.value = emptyList()
        val id = idDePreview(url)
        previewSong = Song(
            id = id,
            uri = Uri.parse(streamUrl),
            title = title,
            artist = artist,
            album = "",
            durationMs = 0L,
        )
        val item = MediaItem.Builder()
            .setUri(streamUrl)
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(artworkUrl?.let(Uri::parse))
                    .build(),
            )
            .build()
        c.setMediaItems(listOf(item), 0, 0L)
        c.prepare()
        c.play()
        syncFromPlayer()
    }

    /**
     * Reproduce la lista en aleatorio, encendiéndolo si estaba apagado.
     *
     * No se pasa por [toggleShuffle] porque ese reordena la cola actual, que es
     * justo la que se va a sustituir.
     */
    fun playShuffled(list: List<Song>) {
        if (list.isEmpty()) return
        if (!shuffleOn) {
            shuffleOn = true
            repo.saveShuffle(true)
            _uiState.value = _uiState.value.copy(shuffleEnabled = true)
        }
        play(list, 0)
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        // En Caimán FM, "siguiente" durante un corte salta la locución y vuelve a la
        // música; fuera de un corte, pasa a la siguiente radio de la estación.
        if (CaimanApi.parseMediaId(c.currentMediaItem?.mediaId) != null) {
            if (CaimanAlAire.clip.value != null) CaimanAlAire.pedirSaltar()
            else if (c.hasNextMediaItem()) c.seekToNextMediaItem()
            else c.seekToDefaultPosition(0)
            return
        }
        when {
            c.hasNextMediaItem() -> c.seekToNextMediaItem()
            // Al final de la cola con aleatorio: rebarajamos para que no se repita el orden.
            shuffleOn && baseOrder.isNotEmpty() -> {
                val reshuffled = baseOrder.shuffled()
                c.setMediaItems(reshuffled.map { it.toMediaItem() }, 0, 0L)
                c.prepare()
                c.play()
            }
            else -> c.seekToDefaultPosition(0) // vuelve al inicio
        }
    }

    fun previous() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
        else c.seekToDefaultPosition(c.mediaItemCount - 1) // al inicio, salta al final
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        c.seekTo(ms)
        // Refleja la posición de inmediato (aunque esté en pausa) para que el slider no salte.
        _uiState.value = _uiState.value.copy(positionMs = ms)
        persistPlayback()
    }

    /** Modo Jinx: la locutora que habla entre canciones. */
    val jinxActivo: StateFlow<Boolean> = com.sweetcode.viby.data.Jinx.activo

    fun toggleJinx() {
        com.sweetcode.viby.data.Jinx.set(!com.sweetcode.viby.data.Jinx.activo.value)
    }

    /** Qué tan seguido habla Jinx. */
    val frecuenciaJinx: StateFlow<com.sweetcode.viby.data.FrecuenciaJinx> =
        com.sweetcode.viby.data.Jinx.frecuencia

    /** Elige la frecuencia; si el modo estaba apagado, lo enciende (elegir = empezar). */
    fun elegirFrecuenciaJinx(f: com.sweetcode.viby.data.FrecuenciaJinx) {
        com.sweetcode.viby.data.Jinx.setFrecuencia(f)
        if (!com.sweetcode.viby.data.Jinx.activo.value) com.sweetcode.viby.data.Jinx.set(true)
    }

    fun toggleShuffle() {
        val c = controller ?: return
        shuffleOn = !shuffleOn
        repo.saveShuffle(shuffleOn)
        _uiState.value = _uiState.value.copy(shuffleEnabled = shuffleOn)
        // Radio Jinx ya va revuelta, y reordenar su cola le quitaría la marca de la radio.
        if (com.sweetcode.viby.data.Jinx.radio.value) return
        val count = c.mediaItemCount
        if (count == 0) return
        val currentIndex = c.currentMediaItemIndex
        val current = _queue.value.getOrNull(currentIndex) ?: return
        if (baseOrder.isEmpty()) baseOrder = _queue.value

        // Quita todo MENOS la canción actual (sin cortar su reproducción), luego
        // reinserta el resto en el nuevo orden. Reordenar así no recarga el audio.
        if (currentIndex + 1 < count) c.removeMediaItems(currentIndex + 1, count)
        if (currentIndex > 0) c.removeMediaItems(0, currentIndex)

        if (shuffleOn) {
            val rest = baseOrder.filter { it.id != current.id }.shuffled()
            if (rest.isNotEmpty()) c.addMediaItems(rest.map { it.toMediaItem() })
        } else {
            val pos = baseOrder.indexOfFirst { it.id == current.id }
            if (pos > 0) {
                c.addMediaItems(0, baseOrder.subList(0, pos).map { it.toMediaItem() })
            }
            if (pos in 0 until baseOrder.lastIndex) {
                c.addMediaItems(baseOrder.subList(pos + 1, baseOrder.size).map { it.toMediaItem() })
            }
        }
    }

    /** Devuelve la lista barajada manteniendo [index] como primer elemento. */
    private fun shuffledWithFirst(list: List<Song>, index: Int): List<Song> {
        if (list.size <= 1) return list
        val rest = list.toMutableList()
        val first = rest.removeAt(index.coerceIn(0, list.lastIndex))
        rest.shuffle()
        return buildList {
            add(first)
            addAll(rest)
        }
    }

    /** Cicla OFF → ALL → ONE → OFF. */
    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        repo.saveRepeat(c.repeatMode)
    }

    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun removeFromQueue(index: Int) {
        controller?.removeMediaItem(index)
    }

    fun toggleFavorite(id: String) {
        val updated = _favorites.value.toMutableSet()
        if (!updated.add(id)) updated.remove(id)
        _favorites.value = updated
        repo.saveFavorites(updated)
    }

    private fun syncFromPlayer() {
        val c = controller ?: return
        // Modo radio = el reproductor tiene puesta una radio de Caimán FM.
        val station = emisoraDe(c.currentMediaItem?.mediaId)
        // Si la emisora manda metadatos ICY, el titulo ya no es su nombre sino la
        // cancion que esta sonando; el servicio lo vuelca en el MediaItem.
        val liveTitle = station?.let { s ->
            c.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() && it != s.name }
        }
        val preview = previewDelReproductor(c)
        val current = station?.asSong(liveTitle)
            ?: preview
            ?: _queue.value.getOrNull(c.currentMediaItemIndex)
            ?: songById[c.currentMediaItem?.mediaId]
        _uiState.value = _uiState.value.copy(
            currentStation = station,
            previewUrl = preview?.id?.removePrefix(PREFIJO_PREVIEW),
            // La pone el servicio: logo de la emisora primero y, en cuanto se
            // sabe que suena, la portada del disco.
            artworkUri = c.mediaMetadata.artworkUri,
            currentSong = current,
            currentIndex = c.currentMediaItemIndex,
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.coerceAtLeast(0L),
            repeatMode = c.repeatMode,
            // shuffleEnabled lo manejamos nosotros (no se lee del player).
        )
    }

    /**
     * El preview que suena, si es que suena uno.
     *
     * Si el proceso murió y volvió, [previewSong] se perdió pero el servicio sigue
     * sonando, así que se reconstruye con lo que el propio reproductor sabe.
     */
    private fun previewDelReproductor(c: MediaController): Song? {
        val id = c.currentMediaItem?.mediaId ?: return null
        if (!id.startsWith(PREFIJO_PREVIEW)) return null
        previewSong?.takeIf { it.id == id }?.let { return it }
        return Song(
            id = id,
            uri = c.currentMediaItem?.localConfiguration?.uri ?: Uri.EMPTY,
            title = c.mediaMetadata.title?.toString().orEmpty(),
            artist = c.mediaMetadata.artist?.toString().orEmpty(),
            album = "",
            durationMs = 0L,
        ).also { previewSong = it }
    }

    private fun rebuildQueue() {
        val c = controller ?: return
        val list = ArrayList<Song>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) {
            songById[c.getMediaItemAt(i).mediaId]?.let { list.add(it) }
        }
        // La cola la cambió alguien más (Android Auto, por ejemplo): trae canciones
        // que no están en el orden base, así que ese orden ya no vale. Si no se
        // olvida, quitar el aleatorio devolvería la lista vieja.
        if (baseOrder.isNotEmpty() && list.isNotEmpty()) {
            val base = baseOrder.mapTo(HashSet()) { it.id }
            if (list.any { it.id !in base }) baseOrder = list
        }
        _queue.value = list
        syncFromPlayer()
    }

    /** Reanuda la última cola/canción/posición si el reproductor está vacío al abrir. */
    private fun tryRestorePlayback() {
        if (restored || !controllerReady) return
        val c = controller ?: return
        if (c.mediaItemCount > 0) {
            restored = true
            return
        }
        if (songById.isEmpty()) return
        val pb = repo.loadPlayback() ?: return
        val restoredSongs = pb.ids.mapNotNull { songById[it] }
        if (restoredSongs.isEmpty()) return
        baseOrder = restoredSongs
        val items = restoredSongs.map { it.toMediaItem() }
        val index = pb.index.coerceIn(0, items.lastIndex)
        c.setMediaItems(items, index, pb.positionMs)
        c.prepare() // queda en pausa, listo para continuar donde se dejó
        restored = true
        rebuildQueue()
    }

    private fun persistPlayback() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        repo.savePlayback(ids, c.currentMediaItemIndex, c.currentPosition.coerceAtLeast(0L))
    }

    private fun startPositionUpdates() {
        viewModelScope.launch {
            var tick = 0
            while (true) {
                controller?.let { c ->
                    if (c.isPlaying) {
                        _uiState.value = _uiState.value.copy(
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            durationMs = c.duration.coerceAtLeast(0L),
                        )
                        // Guarda la posición cada ~2s mientras suena.
                        if (tick % 4 == 0) persistPlayback()
                    }
                }
                tick++
                delay(500)
            }
        }
    }

    override fun onCleared() {
        persistPlayback()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}

data class PlayerUiState(
    val hasFolder: Boolean = false,
    val isLoading: Boolean = false,
    val currentSong: Song? = null,
    /** No null mientras suena una emisora: la UI esconde progreso, seek y cola. */
    val currentStation: Station? = null,
    /** URL del resultado de descargas que suena, para marcar su fila en la lista. */
    val previewUrl: String? = null,
    /** Caratula resuelta para lo que suena. Solo util en radio: una cancion
     *  local lleva la suya embebida y se extrae del propio archivo. */
    val artworkUri: Uri? = null,
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

/**
 * Un stream no tiene duracion ni caratula embebida: se representa como [Song] con
 * durationMs = 0, que es justo la senal que la UI ya usa para no dibujar progreso.
 */
private fun Station.asSong(liveTitle: String? = null): Song = Song(
    id = id,
    uri = Uri.parse(streamUrl),
    // Con ICY manda la cancion y la emisora baja a la segunda linea; sin ICY,
    // la emisora es lo unico que se sabe.
    title = liveTitle ?: name,
    artist = if (liveTitle != null) "$name · $radio" else subtitle,
    album = "",
    durationMs = 0L,
)

private fun EstacionCaiman.comoEmisora(r: RadioCaiman): Station = Station(
    id = CaimanApi.mediaId(slug, r.id),
    slug = slug,
    name = nombre,
    streamUrl = r.stream,
    faviconUrl = portada.orEmpty(),
    radio = r.nombre,
    lema = lema,
    locutor = locutor,
    sitio = r.sitio,
)

/** Los preview no están en la biblioteca; el prefijo los distingue por su mediaId. */
private const val PREFIJO_PREVIEW = "preview:"

private fun idDePreview(url: String) = PREFIJO_PREVIEW + url
