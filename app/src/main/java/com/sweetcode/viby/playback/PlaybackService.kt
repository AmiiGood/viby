package com.sweetcode.viby.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.sweetcode.viby.R
import com.sweetcode.viby.data.Jinx
import androidx.media3.extractor.metadata.icy.IcyInfo
import com.sweetcode.viby.MainActivity
import com.sweetcode.viby.data.coverThumbFile
import com.sweetcode.viby.radio.NowPlayingArtwork
import com.sweetcode.viby.widget.updateVibyWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Servicio de reproducción en segundo plano (Media3).
 * Da control desde la notificación y la pantalla bloqueada de forma automática, y
 * le enseña la biblioteca a Android Auto (por eso es un MediaLibraryService).
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private val bibliotecaAuto by lazy { BibliotecaAuto(applicationContext) }
    /** Resultados de la última búsqueda de cada coche/navegador, por consulta. */
    private val busquedas = mutableMapOf<String, List<MediaItem>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Reintentos de reconexion del stream en curso; se ponen a cero al volver a sonar.
    private var streamRetries = 0

    // Nombre de la emisora en curso: los metadatos ICY pisan el titulo, asi que
    // hay que guardarlo antes de la primera actualizacion para no perderlo.
    private var stationName: String? = null
    private var currentItemId: String? = null
    private val artwork by lazy { NowPlayingArtwork(applicationContext) }
    private var artworkJob: Job? = null
    private var crossfade: CrossfadeEngine? = null
    private var caiman: CaimanEngine? = null
    private var locutora: LocutoraJinx? = null
    private var historial: HistorialEscucha? = null
    private var radio: RadioJinx? = null

    override fun onCreate() {
        super.onCreate()
        // Seek por índice en MP3: sin esto, ExoPlayer salta asumiendo bitrate
        // constante y en archivos VBR (típico de descargas) el salto caía a un
        // tiempo distinto del pedido (p. ej. pedir 1:14 y quedar en 1:24). El índice
        // de frames hace el salto exacto, también en VBR.
        val extractores = androidx.media3.extractor.DefaultExtractorsFactory()
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(this, extractores)
            )
            .setHandleAudioBecomingNoisy(true) // pausa al desconectar audífonos
            // Sin esto el reproductor no participaba del foco de audio: ni callaba
            // a otras apps al empezar, ni se pausaba cuando otra (o el preview de
            // descargas) reclamaba el foco. Resultado: dos audios a la vez.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .build()
        val sessionId = (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .generateAudioSessionId()
        player.setAudioSessionId(sessionId)
        audioSessionId = sessionId
        EqualizerManager.init(applicationContext, sessionId)
        player.addListener(widgetListener)

        val sessionPlayer = WrappingForwardingPlayer(player)
        // Al tocar la notificación / lockscreen se abre la app.
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, LibreriaCallback())
            .setSessionActivity(openApp)
            .setBitmapLoader(EmbeddedArtBitmapLoader(applicationContext))
            // El rayo: que Jinx hable ya, desde el coche o la notificación.
            .setMediaButtonPreferences(listOf(botonJinx))
            .build()
        scope.launch { runCatching { bibliotecaAuto.prepararLogos() } }

        vigilarTemporizador(player)

        // Crossfade real: usa el motor principal (entra) + uno desechable (sale).
        val fundido = CrossfadeEngine(applicationContext, player, scope).also { it.iniciar() }
        crossfade = fundido
        // Caimán FM: locutores, anuncios y cortes encima de la radio real.
        caiman = CaimanEngine(applicationContext, player, scope).also { it.iniciar() }
        // Radio Jinx: antes que la locutora, para que ella ya sepa si está al aire.
        radio = RadioJinx(applicationContext, player, scope, bibliotecaAuto).also { it.iniciar() }
        // Modo Jinx: la locutora habla entre canciones. Mientras habla, el crossfade
        // espera (los dos manejan el volumen del motor principal y no pueden pisarse).
        locutora = LocutoraJinx(applicationContext, player, scope, fundido).also { voz ->
            fundido.locutoraOcupada = { voz.hablando }
            voz.iniciar()
        }
        // Lo que escuchas, apuntado en el teléfono para el futuro Jinx Wrapped.
        historial = HistorialEscucha(applicationContext, player, scope).also { it.iniciar() }
    }

    /**
     * Cumple el temporizador de apagado.
     *
     * Se hace aquí y no en la pantalla porque quien lo programa deja el móvil y
     * se duerme: el temporizador tiene que correr con la reproducción.
     */
    private fun vigilarTemporizador(player: ExoPlayer) {
        scope.launch {
            // collectLatest: si se reprograma o se cancela, la espera anterior se
            // descarta en vez de pausar más tarde por sorpresa.
            SleepTimer.hasta.collectLatest { hasta ->
                if (hasta == null) return@collectLatest
                val falta = hasta - System.currentTimeMillis()
                if (falta > 0) delay(falta)
                mediaSession?.player?.pause()
                SleepTimer.cancelar()
            }
        }
        scope.launch {
            // Que lo pare el propio reproductor al final de la pista sale mejor
            // que escuchar el cambio de canción: así la siguiente ni empieza.
            SleepTimer.alTerminarPista.collect { activo ->
                player.pauseAtEndOfMediaItems = activo
            }
        }
        scope.launch {
            // Cumplido el "al terminar la canción", se apaga solo; si no, el
            // reproductor se quedaría parándose al final de cada pista.
            SleepTimer.alTerminarPista.collectLatest { activo ->
                if (!activo) return@collectLatest
                esperarAlFinalDeLaPista(player)
                player.pauseAtEndOfMediaItems = false
                SleepTimer.cancelar()
            }
        }
    }

    /** Espera a que el reproductor se pare por haber llegado al final de la pista. */
    private suspend fun esperarAlFinalDeLaPista(player: ExoPlayer) {
        var listener: Player.Listener? = null
        try {
            suspendCancellableCoroutine { cont ->
                val suyo = object : Player.Listener {
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        // Solo cuenta el final de la pista: si se pausa a mano, el
                        // temporizador sigue puesto para cuando se reanude.
                        val finDePista =
                            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                        if (!playWhenReady && finDePista && cont.isActive) cont.resume(Unit) {}
                    }
                }
                listener = suyo
                player.addListener(suyo)
            }
        } finally {
            listener?.let { player.removeListener(it) }
        }
    }

    private val widgetListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Solo al cambiar de pista de verdad: actualizar los metadatos ICY
            // tambien pasa por aqui, y ahi el titulo ya es el de la cancion.
            val id = mediaItem?.mediaId
            if (id != currentItemId) {
                currentItemId = id
                stationName = mediaItem?.mediaMetadata?.title?.toString()
                cacheStationLogo(mediaItem)
            }
            refreshWidget()
        }
        override fun onMetadata(metadata: Metadata) = applyIcyMetadata(metadata)
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) streamRetries = 0
            refreshWidget()
        }
        override fun onPlaybackStateChanged(playbackState: Int) = refreshWidget()
        override fun onPlayerError(error: PlaybackException) = reconnectStream()
    }

    /**
     * Las emisoras Icecast mandan dentro del propio stream el titulo de lo que
     * suena (metadatos ICY). Se vuelca en el MediaItem para que lo vean la
     * notificacion, la pantalla bloqueada, el widget y la app.
     *
     * replaceMediaItem con la MISMA uri no reinicia la reproduccion: ExoPlayer
     * reutiliza la fuente y solo intercambia los metadatos. Con setMediaItem
     * volveria a conectar y se oiria el corte.
     */
    private fun applyIcyMetadata(metadata: Metadata) {
        val player = mediaSession?.player ?: return
        val item = player.currentMediaItem ?: return
        if (item.localConfiguration?.uri?.toString()?.startsWith("http") != true) return

        val title = (0 until metadata.length())
            .mapNotNull { metadata.get(it) as? IcyInfo }
            .firstNotNullOfOrNull { it.title?.trim()?.ifBlank { null } }
            ?: return
        // Muchas emisoras reenvian el mismo titulo cada pocos segundos.
        if (title == item.mediaMetadata.title?.toString()) return

        val station = stationName ?: item.mediaMetadata.title?.toString()
        val updated = item.buildUpon()
            .setMediaMetadata(
                item.mediaMetadata.buildUpon()
                    .setTitle(title)
                    .setArtist(station) // la emisora pasa a segunda linea
                    .build()
            )
            .build()
        runCatching { player.replaceMediaItem(player.currentMediaItemIndex, updated) }
        resolveArtwork(title)
    }

    /**
     * El logo de la emisora llega como URL http, y ni la notificacion ni el widget
     * saben cargar eso: se baja a disco y se apunta al fichero. Es lo que se ve
     * mientras no se sabe que cancion suena.
     */
    private fun cacheStationLogo(item: MediaItem?) {
        val url = item?.mediaMetadata?.artworkUri?.takeIf { it.scheme?.startsWith("http") == true }
            ?: return
        val mediaId = item.mediaId
        scope.launch {
            val file = artwork.logo(url.toString()) ?: return@launch
            applyArtwork(file) { it.mediaId == mediaId }
        }
    }

    /**
     * Busca la caratula del disco al que pertenece lo que suena. Es lo unico que
     * sale a la red por cancion, asi que se cancela la busqueda anterior: si la
     * emisora cambio de tema, la caratula que venia en camino ya no vale.
     */
    private fun resolveArtwork(title: String) {
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val file = artwork.resolve(title) ?: return@launch
            applyArtwork(file) { it.mediaMetadata.title?.toString() == title }
        }
    }

    /** Aplica la caratula solo si [stillValid]: entre la busqueda y la respuesta
     *  la emisora ha podido cambiar de cancion. */
    private fun applyArtwork(file: java.io.File, stillValid: (MediaItem) -> Boolean) {
        val player = mediaSession?.player ?: return
        val item = player.currentMediaItem ?: return
        if (!stillValid(item)) return
        val uri = Uri.fromFile(file)
        if (item.mediaMetadata.artworkUri == uri) return
        val updated = item.buildUpon()
            .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(uri).build())
            .build()
        runCatching { player.replaceMediaItem(player.currentMediaItemIndex, updated) }
        refreshWidget()
    }

    /**
     * Un stream de radio se corta cada dos por tres (red inestable, servidor que
     * recicla la conexion). ExoPlayer se queda parado con el error, asi que se
     * reintenta con espera creciente en vez de dejar la emisora muda.
     *
     * Solo aplica a fuentes http: un archivo local que falla no se arregla
     * reintentando, y ahi conviene que el error se vea.
     */
    private fun reconnectStream() {
        val player = mediaSession?.player ?: return
        val uri = player.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
        if (!uri.startsWith("http")) return
        // Las radios de Caimán FM tienen suplentes: de eso se encarga su motor.
        if (caiman?.activo() == true) return
        if (streamRetries >= MAX_STREAM_RETRIES) return
        streamRetries++
        scope.launch {
            delay(RETRY_BASE_DELAY_MS * streamRetries)
            mediaSession?.player?.run {
                prepare()
                play()
            }
        }
    }

    private var updateJob: Job? = null

    private fun refreshWidget() {
        // Debounce: junta las señales rápidas y actualiza una vez con el estado final.
        updateJob?.cancel()
        updateJob = scope.launch {
            delay(200)
            val player = mediaSession?.player ?: return@launch
            val md = player.currentMediaItem?.mediaMetadata
            val uri = player.currentMediaItem?.localConfiguration?.uri
            // Radio: la caratula ya es un fichero de imagen. Biblioteca: miniatura
            // extraida del propio archivo de audio.
            val downloaded = player.currentMediaItem?.mediaMetadata?.artworkUri
                ?.takeIf { it.scheme == "file" }?.path
                ?.takeIf { java.io.File(it).exists() }
            val thumb = downloaded ?: uri?.let {
                coverThumbFile(applicationContext, it.toString()).takeIf { f -> f.exists() }?.absolutePath
            }
            runCatching {
                updateVibyWidget(
                    applicationContext,
                    title = md?.title?.toString().orEmpty(),
                    artist = md?.artist?.toString().orEmpty(),
                    thumb = thumb,
                    playing = player.isPlaying,
                )
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    private val comandoJinx = SessionCommand(COMANDO_JINX, Bundle.EMPTY)

    private val botonJinx: CommandButton =
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(R.drawable.ic_jinx_rayo)
            .setDisplayName("Que hable Jinx")
            .setSessionCommand(comandoJinx)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()

    /**
     * Lo que ve y pide Android Auto: el menú de la biblioteca, la búsqueda, la voz
     * y reanudar al subir al coche. La app, que manda sus canciones ya con su URI,
     * pasa de largo por aquí sin cambios.
     */
    private inner class LibreriaCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(comandoJinx)
                        .build()
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != COMANDO_JINX) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            Jinx.pedirHablar()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val extras = Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putBoolean(EXTRA_BUSQUEDA, true)
            }
            val respuesta = LibraryParams.Builder().setExtras(extras).build()
            return Futures.immediateFuture(LibraryResult.ofItem(bibliotecaAuto.raiz(), respuesta))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futuro {
            val todos = bibliotecaAuto.hijos(parentId, browser.packageName)
                ?: return@futuro LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            LibraryResult.ofItemList(pagina(todos, page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = futuro {
            bibliotecaAuto.item(mediaId, browser.packageName)
                ?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = futuro {
            val resultados = bibliotecaAuto.buscar(query, browser.packageName)
            busquedas[browser.packageName + "\n" + query] = resultados
            session.notifySearchResultChanged(browser, query, resultados.size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futuro {
            val resultados = busquedas[browser.packageName + "\n" + query]
                ?: bibliotecaAuto.buscar(query, browser.packageName)
            LibraryResult.ofItemList(pagina(resultados, page, pageSize), params)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // Radio Jinx (desde la app, el coche o por voz): la arma el servicio.
            val unico = mediaItems.singleOrNull()
            if (unico != null && (unico.mediaId == RadioJinx.ID ||
                    unico.mediaId.isEmpty() && RadioJinx.esPedidoDeRadio(unico.requestMetadata.searchQuery?.toString()))
            ) {
                return futuro {
                    val items = radio?.primerLote().orEmpty()
                    if (items.isEmpty()) throw UnsupportedOperationException("No hay música para la radio")
                    // Repetir una canción dejaría la radio atorada en ella.
                    mediaSession.player.repeatMode = Player.REPEAT_MODE_OFF
                    MediaSession.MediaItemsWithStartPosition(items, 0, C.TIME_UNSET)
                }
            }
            // La app ya manda cada canción con su URI: tal cual.
            if (mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                )
            }
            return futuro {
                val aleatorio = bibliotecaAuto.aleatorioGuardado()
                if (mediaItems.size == 1) {
                    val cola = bibliotecaAuto.paraSonar(mediaItems[0], aleatorio)
                        ?.takeIf { it.items.isNotEmpty() }
                        ?: throw UnsupportedOperationException("Nada que sonar")
                    MediaSession.MediaItemsWithStartPosition(cola.items, cola.inicio, C.TIME_UNSET)
                } else {
                    val items = mediaItems.flatMap { bibliotecaAuto.paraAnadir(it) }
                    if (items.isEmpty()) throw UnsupportedOperationException("Nada que sonar")
                    MediaSession.MediaItemsWithStartPosition(
                        items, startIndex.coerceIn(0, items.lastIndex), startPositionMs,
                    )
                }
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
            return futuro { mediaItems.flatMap { bibliotecaAuto.paraAnadir(it) }.toMutableList() }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = futuro {
            val (cola, posicion) = bibliotecaAuto.ultimaCola()
                ?: throw UnsupportedOperationException("No hay nada que reanudar")
            MediaSession.MediaItemsWithStartPosition(cola.items, cola.inicio, posicion)
        }
    }

    /** Corre [bloque] en el scope del servicio y lo entrega como ListenableFuture. */
    private fun <T> futuro(bloque: suspend () -> T): ListenableFuture<T> {
        val f = SettableFuture.create<T>()
        scope.launch {
            try {
                f.set(bloque())
            } catch (e: CancellationException) {
                f.cancel(false)
                throw e
            } catch (e: Throwable) {
                f.setException(e)
            }
        }
        return f
    }

    private fun pagina(todos: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return todos
        val desde = page.toLong() * pageSize
        if (desde >= todos.size) return emptyList()
        return todos.subList(desde.toInt(), minOf(todos.size, desde.toInt() + pageSize))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val player = mediaSession?.player
        when (intent?.action) {
            ACTION_WIDGET_NEXT -> { player?.seekToNextMediaItem(); return START_STICKY }
            ACTION_WIDGET_PREV -> { player?.seekToPreviousMediaItem(); return START_STICKY }
            ACTION_WIDGET_TOGGLE -> {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
                return START_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        historial?.liberar()
        caiman?.liberar()
        locutora?.liberar()
        crossfade?.liberar()
        scope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        /** Cuantas veces se reintenta reconectar un stream antes de rendirse. */
        private const val MAX_STREAM_RETRIES = 5
        private const val RETRY_BASE_DELAY_MS = 1500L

        /** Botón del rayo: Jinx habla de lo que suena. */
        private const val COMANDO_JINX = "com.sweetcode.viby.JINX_HABLA"

        /** Le dice a Android Auto que tenemos búsqueda. */
        private const val EXTRA_BUSQUEDA = "android.media.browse.SEARCH_SUPPORTED"

        /** Sesión de audio del reproductor (0 = aún no disponible). */
        var audioSessionId: Int = 0
            private set

        // Acciones que manda el widget al servicio.
        const val ACTION_WIDGET_PREV = "com.sweetcode.viby.WIDGET_PREV"
        const val ACTION_WIDGET_NEXT = "com.sweetcode.viby.WIDGET_NEXT"
        const val ACTION_WIDGET_TOGGLE = "com.sweetcode.viby.WIDGET_TOGGLE"
    }
}
