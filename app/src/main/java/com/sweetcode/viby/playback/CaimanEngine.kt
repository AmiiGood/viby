package com.sweetcode.viby.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sweetcode.viby.radio.CaimanAlAire
import com.sweetcode.viby.radio.CaimanApi
import com.sweetcode.viby.radio.ClipAlAire
import com.sweetcode.viby.radio.ClipCaiman
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Caimán FM al aire: la radio real suena en el motor principal [a] y los locutores,
 * anuncios, noticias y jingles en un segundo motor, el de la locución.
 *
 * Qué suena y cuándo lo decide el servidor; aquí solo se sigue el guion de su API:
 * - **Entrada**: al elegir estación, la radio arranca en silencio mientras habla el
 *   locutor, y sube en 1 s cuando termina.
 * - **Corte**: cuando se cumplen los segundos de música que pidió el servidor (solo
 *   cuenta el tiempo que la radio suena de verdad), la radio baja y entra el corte.
 * - **Cambio**: pasar a otra radio de la misma estación; de vez en cuando trae clips.
 * - **Suplentes**: si una radio no arranca en ~10 s o falla, pasa a la siguiente.
 *
 * La cola del motor principal son las radios de la estación, así que "siguiente"
 * es cambiar de radio y la sesión, la notificación y el widget siguen funcionando.
 */
@UnstableApi
class CaimanEngine(
    private val context: Context,
    private val a: ExoPlayer,
    private val scope: CoroutineScope,
) {
    private val api = CaimanApi(context)

    /** Motor de la locución. No pide foco de audio: suena "dentro" de la radio. */
    private var l: ExoPlayer? = null

    private var slugActual: String? = null
    private var radioActual: String? = null
    private var ganancia = 1f
    private var cambios = 0
    private var segundosParaCorte = Int.MAX_VALUE

    /** La próxima transición la provocamos nosotros por una radio caída: no es "cambio". */
    private var cambioPorFalla = false
    private var fallasSeguidas = 0

    private var locucionJob: Job? = null
    private var vigiaJob: Job? = null
    private var fundidoJob: Job? = null

    /** Suena (o está a punto de sonar) un clip: el reloj del corte se detiene. */
    private var hablando = false

    fun iniciar() {
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = alCambiar(mediaItem)

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // La pausa también calla al locutor, y al reanudar sigue donde iba.
                if (hablando) l?.playWhenReady = playWhenReady
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && slugActual != null) {
                    fallasSeguidas = 0
                    vigiaJob?.cancel()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (slugActual != null) siguienteRadioPorFalla()
            }
        })

        // Reloj del corte: un segundo de música escuchada = un segundo menos.
        scope.launch {
            while (isActive) {
                delay(1_000)
                if (slugActual == null || hablando) continue
                if (locucionJob?.isActive == true) continue
                if (!a.isPlaying) continue
                if (--segundosParaCorte <= 0) {
                    segundosParaCorte = Int.MAX_VALUE // hasta que responda el corte
                    pedirYSonar("corte")
                }
            }
        }

        scope.launch { CaimanAlAire.saltar.collect { saltar() } }
    }

    /** Hay locución pedida o sonando: la radio tiene que seguir callada. */
    private fun enCorte(): Boolean = hablando || locucionJob?.isActive == true

    /** ¿El motor principal está sonando una radio de Caimán? */
    fun activo(): Boolean = slugActual != null

    private fun alCambiar(item: MediaItem?) {
        val ids = CaimanApi.parseMediaId(item?.mediaId)
        if (ids == null) {
            if (slugActual != null) salir()
            return
        }
        val (slug, radioId) = ids
        // Los metadatos ICY también pasan por aquí (misma radio, título nuevo).
        if (slug == slugActual && radioId == radioActual) return

        val anterior = slugActual
        slugActual = slug
        radioActual = radioId
        ganancia = gananciaDe(slug, radioId)
        vigilarArranque()

        when {
            anterior != slug -> {
                cambios = 0
                segundosParaCorte = Int.MAX_VALUE
                pedirYSonar("entrada")
            }
            cambioPorFalla -> {
                // Suplente por caída: sin clips, y sin pisar al locutor si está hablando.
                cambioPorFalla = false
                if (enCorte()) a.volume = 0f else fundir(ganancia)
            }
            enCorte() -> {
                // Cambio de radio a mitad de un corte: el corte sigue, la radio nueva
                // espera en silencio a que termine.
                a.volume = 0f
            }
            else -> {
                cambios++
                pedirYSonar("cambio")
            }
        }
    }

    /** Pide los clips del [momento] y los hace sonar con la radio en silencio. */
    private fun pedirYSonar(momento: String) {
        val slug = slugActual ?: return
        locucionJob?.cancel()
        locucionJob = scope.launch {
            if (momento == "corte") fundirYEsperar(0f) else { fundidoJob?.cancel(); a.volume = 0f }
            val r = runCatching { api.clips(slug, momento, cambios) }.getOrNull()
            if (slugActual != slug) return@launch
            if (r == null) {
                // Sin internet: solo música, y otro intento de corte más tarde.
                if (segundosParaCorte == Int.MAX_VALUE) {
                    segundosParaCorte = if (momento == "entrada") 240 else 420
                }
                fundir(ganancia)
                return@launch
            }
            r.proximoCorteSegundos?.let { segundosParaCorte = it }
            if (r.clips.isEmpty()) {
                fundir(ganancia)
                return@launch
            }
            sonar(r.clips)
            if (slugActual == slug) fundir(ganancia)
        }
    }

    /** Reproduce los clips en orden y vuelve cuando terminan (o se cortan). */
    private suspend fun sonar(clips: List<ClipCaiman>) {
        val p = obtenerL()
        hablando = true
        var oyente: Player.Listener? = null
        try {
            p.volume = 1f
            p.setMediaItems(clips.map { MediaItem.Builder().setUri(it.url).setMediaId(it.id).build() })
            p.prepare()
            p.playWhenReady = a.playWhenReady
            CaimanAlAire.publicar(clips.first().alAire())
            suspendCancellableCoroutine { cont ->
                val suyo = object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        clips.getOrNull(p.currentMediaItemIndex)?.let { CaimanAlAire.publicar(it.alAire()) }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED && cont.isActive) cont.resume(Unit)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // Un clip roto no debe dejar la radio muda: se da el corte por terminado.
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
                oyente = suyo
                p.addListener(suyo)
            }
        } finally {
            oyente?.let { p.removeListener(it) }
            runCatching {
                p.stop()
                p.clearMediaItems()
            }
            hablando = false
            CaimanAlAire.publicar(null)
        }
    }

    /** "Saltar": corta la locución y regresa a la música de inmediato. */
    private fun saltar() {
        if (locucionJob?.isActive != true) return
        locucionJob?.cancel()
        hablando = false
        CaimanAlAire.publicar(null)
        runCatching { l?.stop() }
        if (slugActual != null) fundir(ganancia)
    }

    /** Si la radio no empieza a sonar en ~10 s, se prueba la siguiente. */
    private fun vigilarArranque() {
        vigiaJob?.cancel()
        val radio = radioActual
        vigiaJob = scope.launch {
            delay(ARRANQUE_MAX_MS)
            if (radioActual == radio && a.playWhenReady && !a.isPlaying) siguienteRadioPorFalla()
        }
    }

    private fun siguienteRadioPorFalla() {
        // Si todas fallan, no se queda dando vueltas para siempre.
        if (++fallasSeguidas > a.mediaItemCount * 2) return
        if (a.mediaItemCount <= 1) {
            // Sin suplentes: se reintenta la misma.
            scope.launch {
                delay(1_500)
                a.prepare()
                a.play()
            }
            return
        }
        cambioPorFalla = true
        val siguiente = (a.currentMediaItemIndex + 1) % a.mediaItemCount
        a.seekTo(siguiente, C.TIME_UNSET)
        a.prepare()
        a.play()
    }

    /** Se dejó Caimán FM por otra cosa: todo como estaba. */
    private fun salir() {
        locucionJob?.cancel()
        vigiaJob?.cancel()
        fundidoJob?.cancel()
        slugActual = null
        radioActual = null
        hablando = false
        cambioPorFalla = false
        CaimanAlAire.publicar(null)
        runCatching { l?.stop() }
        a.volume = 1f
    }

    /** Lleva el volumen de la radio a [hasta] en 1 s, sin bloquear. */
    private fun fundir(hasta: Float) {
        fundidoJob?.cancel()
        fundidoJob = scope.launch { rampa(hasta) }
    }

    private suspend fun fundirYEsperar(hasta: Float) {
        fundidoJob?.cancel()
        rampa(hasta)
    }

    private suspend fun rampa(hasta: Float) {
        val desde = a.volume
        for (paso in 1..PASOS) {
            a.volume = desde + (hasta - desde) * paso / PASOS
            delay(FUNDIDO_MS / PASOS)
        }
        a.volume = hasta
    }

    private fun gananciaDe(slug: String, radioId: String): Float =
        api.estacionesGuardadas().firstOrNull { it.slug == slug }
            ?.radios?.firstOrNull { it.id == radioId }?.ganancia ?: 1f

    private fun obtenerL(): ExoPlayer {
        l?.let { return it }
        return ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ false, // el foco lo lleva la radio
            )
            .build()
            .also { l = it }
    }

    fun liberar() {
        locucionJob?.cancel()
        vigiaJob?.cancel()
        fundidoJob?.cancel()
        runCatching { l?.release() }
        l = null
        CaimanAlAire.publicar(null)
    }

    private fun ClipCaiman.alAire() = ClipAlAire(etiqueta, titulo)

    private companion object {
        const val ARRANQUE_MAX_MS = 10_000L
        const val FUNDIDO_MS = 1_000L
        const val PASOS = 20
    }
}
