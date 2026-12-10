package com.sweetcode.viby.playback

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sweetcode.viby.data.Jinx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * Modo Jinx: la locutora que habla entre canciones.
 *
 * Cada N canciones (según [com.sweetcode.viby.data.FrecuenciaJinx]), al empezar la
 * siguiente, baja la música, Jinx dice su frase encima de la intro y la música
 * vuelve a subir, como un locutor de radio. La frase se prepara durante la canción
 * anterior (Claude + voz pueden tardar unos segundos) para que llegue a tiempo.
 *
 * Solo con tu música local: la radio ya tiene sus locutores.
 * Reglas para no pisar al crossfade: espera a que termine el fundido antes de bajar
 * la música, y mientras habla el crossfade no arranca ([hablando]).
 */
@UnstableApi
class LocutoraJinx(
    private val context: Context,
    private val a: ExoPlayer,
    private val scope: CoroutineScope,
    private val crossfade: CrossfadeEngine,
) {
    private val voz = VozJinx(context)
    private var v: ExoPlayer? = null

    /** Jinx está hablando (el crossfade lo consulta para no pisarla). */
    @Volatile
    var hablando = false
        private set

    private class Preparado(val haciaId: String, val texto: String, val archivo: File)

    private var preparado: Preparado? = null
    private var preparandoHacia: String? = null
    private var prepJob: Job? = null
    private var hablaJob: Job? = null

    private var contador = 0
    private var pistaActual: PistaJinx? = null
    private var inicioPista = SystemClock.elapsedRealtime()

    fun iniciar() {
        pistaActual = a.currentMediaItem?.pista()
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                alCambiar(mediaItem, reason)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // En pausa Jinx se calla (y no retoma a media frase).
                if (!playWhenReady) cortar()
            }
        })
        scope.launch {
            Jinx.activo.collect { activo ->
                if (activo) prepararSiToca() else if (!Jinx.radio.value) callarse()
            }
        }
        scope.launch {
            var alAire = Jinx.radio.value
            Jinx.radio.collect { radio ->
                if (radio && !alAire) presentarRadio()
                if (!radio && alAire && !Jinx.activo.value) callarse()
                alAire = radio
            }
        }
        scope.launch { Jinx.peticiones.collect { aPeticion() } }
    }

    /** Habla entre canciones con el modo Jinx encendido o mientras suena Radio Jinx. */
    private fun activa() = Jinx.activo.value || Jinx.radio.value

    /** Cada cuántas canciones habla: la del modo Jinx o, solo con la radio, cada dos. */
    private fun cada() = if (Jinx.activo.value) Jinx.frecuencia.value.cada else CADA_EN_RADIO

    private fun callarse() {
        cortar()
        prepJob?.cancel()
        preparado = null
        contador = 0
    }

    /** Arranca Radio Jinx: Jinx da la bienvenida encima de la primera canción. */
    private fun presentarRadio() {
        cortar()
        prepJob?.cancel()
        preparado = null
        contador = 0
        val item = a.currentMediaItem ?: return
        val pista = item.pista() ?: return
        val id = item.mediaId
        hablaJob = scope.launch {
            val l = voz.bienvenidaRadio(pista) ?: return@launch
            var espera = 0L
            while (crossfade.fundiendo && espera < FUNDIDO_MAX_MS) {
                delay(100)
                espera += 100
            }
            if (a.currentMediaItem?.mediaId != id || !a.playWhenReady) return@launch
            decir(Preparado(id, l.texto, l.archivo))
            prepararSiToca()
        }
    }

    /**
     * Jinx a petición (doble toque al rayo): habla ya de lo que está sonando, con el
     * modo encendido o apagado. Mientras piensa, la burbuja enseña «…».
     */
    private fun aPeticion() {
        if (hablando || hablaJob?.isActive == true) return
        val item = a.currentMediaItem ?: return
        val pista = item.pista()
        hablaJob = scope.launch {
            if (!esLocal(item) || pista == null) {
                // La radio ya tiene a sus locutores: Jinx solo lo dice por escrito.
                Jinx.decir("En la radio mandan los locutores de Caimán FM. Yo hablo con tu música.")
                try { delay(4_000) } finally { Jinx.decir(null) }
                return@launch
            }
            val id = item.mediaId
            Jinx.decir(PENSANDO)
            val p = try {
                voz.ahora(pista)?.let { Preparado(id, it.texto, it.archivo) }
            } finally {
                if (Jinx.diciendo.value == PENSANDO) Jinx.decir(null)
            } ?: return@launch
            if (a.currentMediaItem?.mediaId != id) return@launch
            var espera = 0L
            while (crossfade.fundiendo && espera < FUNDIDO_MAX_MS) {
                delay(100)
                espera += 100
            }
            // Ya habló: que la siguiente intervención por turno tarde lo normal.
            contador = 0
            decir(p)
        }
    }

    private fun alCambiar(item: MediaItem?, reason: Int) {
        // Los metadatos de la radio también pasan por aquí: misma pista, nada que hacer.
        val nueva = item?.pista()
        if (item?.mediaId != null && item.mediaId == idActual) return
        idActual = item?.mediaId

        cortar()
        val previa = pistaActual
        pistaActual = nueva
        val escuchado = SystemClock.elapsedRealtime() - inicioPista
        inicioPista = SystemClock.elapsedRealtime()

        if (!activa() || item == null || nueva == null || !esLocal(item)) return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
        // Saltando canciones a mano no se cuenta: Jinx habla cuando de verdad se escucha.
        val natural = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || escuchado >= ESCUCHA_MINIMA_MS
        if (natural) {
            contador++
            if (contador >= cada()) {
                contador = 0
                hablar(item.mediaId, previa, nueva)
            }
        }
        prepararSiToca()
    }

    private var idActual: String? = a.currentMediaItem?.mediaId

    /** Si en el próximo cambio le toca hablar, deja la frase lista desde ya. */
    private fun prepararSiToca() {
        if (!activa()) return
        if (contador + 1 < cada()) return
        val i = a.nextMediaItemIndex
        if (i == C.INDEX_UNSET) return
        val siguiente = a.getMediaItemAt(i)
        if (!esLocal(siguiente)) return
        val hacia = siguiente.mediaId
        if (preparado?.haciaId == hacia || (preparandoHacia == hacia && prepJob?.isActive == true)) return
        val desde = pistaActual
        val pista = siguiente.pista() ?: return
        prepJob?.cancel()
        preparandoHacia = hacia
        prepJob = scope.launch {
            val l = voz.transicion(desde, pista, radio = Jinx.radio.value) ?: return@launch
            preparado = Preparado(hacia, l.texto, l.archivo)
        }
    }

    private fun hablar(id: String, previa: PistaJinx?, actual: PistaJinx) {
        hablaJob?.cancel()
        hablaJob = scope.launch {
            // Lo ideal: la frase ya está hecha. Si se está haciendo, se espera; si no
            // (saltaste a otra canción), se hace ahora y se dice si aún hay intro.
            if (preparado?.haciaId != id && preparandoHacia == id) prepJob?.join()
            val p = preparado?.takeIf { it.haciaId == id } ?: run {
                voz.transicion(previa, actual, radio = Jinx.radio.value)?.let { Preparado(id, it.texto, it.archivo) }
            } ?: return@launch
            preparado = null
            if (a.currentMediaItem?.mediaId != id) return@launch
            // Que el fundido de entrada termine antes de bajar la música.
            var espera = 0L
            while (crossfade.fundiendo && espera < FUNDIDO_MAX_MS) {
                delay(100)
                espera += 100
            }
            if (a.currentMediaItem?.mediaId != id || a.currentPosition > INTRO_MAX_MS) return@launch
            if (!a.playWhenReady) return@launch
            decir(p)
        }
    }

    private suspend fun decir(p: Preparado) {
        val reproductor = obtenerV()
        var oyente: Player.Listener? = null
        hablando = true
        try {
            rampa(VOLUMEN_DEBAJO, BAJADA_MS)
            reproductor.volume = 1f
            reproductor.setMediaItem(MediaItem.fromUri(Uri.fromFile(p.archivo)))
            reproductor.prepare()
            reproductor.play()
            Jinx.decir(p.texto)
            suspendCancellableCoroutine { cont ->
                val suyo = object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED && cont.isActive) cont.resume(Unit)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
                oyente = suyo
                reproductor.addListener(suyo)
            }
            hablando = false
            rampa(1f, SUBIDA_MS)
        } finally {
            oyente?.let { reproductor.removeListener(it) }
            runCatching { reproductor.stop() }
            Jinx.decir(null)
            if (hablando) {
                hablando = false
                // Cortada a media frase (salto, pausa): la música vuelve ya, salvo que
                // el crossfade esté manejando el volumen.
                if (!crossfade.fundiendo) a.volume = 1f
            }
        }
    }

    /** Calla a Jinx de inmediato. */
    private fun cortar() {
        hablaJob?.cancel()
        hablaJob = null
    }

    private suspend fun rampa(hasta: Float, ms: Long) {
        val desde = a.volume
        val pasos = 15
        for (i in 1..pasos) {
            a.volume = desde + (hasta - desde) * i / pasos
            delay(ms / pasos)
        }
        a.volume = hasta
    }

    private fun esLocal(item: MediaItem): Boolean {
        val esquema = item.localConfiguration?.uri?.scheme
        return esquema != "http" && esquema != "https"
    }

    private fun MediaItem.pista(): PistaJinx? {
        val t = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val ar = mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() } ?: "alguien misterioso"
        return PistaJinx(t, ar)
    }

    private fun obtenerV(): ExoPlayer {
        v?.let { return it }
        return ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ false, // el foco lo lleva el principal
            )
            .build()
            .also { p ->
                v = p
                // Refuerzo de volumen para la voz: ElevenLabs entrega audio más bajito que
                // una canción masterizada, y debajo de la música apenas se oía.
                val sesion = (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
                p.audioSessionId = sesion
                refuerzo = runCatching {
                    LoudnessEnhancer(sesion).apply {
                        setTargetGain(REFUERZO_VOZ_MB)
                        enabled = true
                    }
                }.getOrNull()
            }
    }

    private var refuerzo: LoudnessEnhancer? = null

    fun liberar() {
        cortar()
        prepJob?.cancel()
        runCatching { refuerzo?.release() }
        refuerzo = null
        runCatching { v?.release() }
        v = null
        voz.liberar()
        Jinx.decir(null)
    }

    private companion object {
        /** Lo que enseña la burbuja mientras Jinx prepara la frase. */
        const val PENSANDO = "…"
        /** Volumen de la música mientras habla Jinx. */
        const val VOLUMEN_DEBAJO = 0.12f
        /** Cuánto se sube la voz de Jinx, en milibeles (+9 dB). */
        const val REFUERZO_VOZ_MB = 900
        const val BAJADA_MS = 350L
        const val SUBIDA_MS = 700L
        /** Si la canción ya avanzó más que esto, la frase llega tarde y no se dice. */
        const val INTRO_MAX_MS = 35_000L
        const val FUNDIDO_MAX_MS = 15_000L
        /** Lo mínimo escuchado para que un salto a mano cuente como canción. */
        const val ESCUCHA_MINIMA_MS = 25_000L
        /** Solo con Radio Jinx (modo Jinx apagado), habla cada tantas canciones. */
        const val CADA_EN_RADIO = 2
    }
}
