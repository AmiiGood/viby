package com.sweetcode.viby.playback

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import com.sweetcode.viby.data.EventoJinx
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.NivelJinx
import com.sweetcode.viby.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * El director de caos del Modo Jinx.
 *
 * Mientras el modo está activo, cada cierto tiempo (según el [NivelJinx]) elige una
 * travesura al azar y le mete mano a la canción en vivo:
 *
 * - **Fishbones**: el drop. La música se corta un tiempo y vuelve de golpe, reforzada.
 * - **Pow-Pow**: stutter. Repite un pedacito en ráfaga, como metralleta.
 * - **Chompers**: mordidas. Cortes de silencio cortitos y al azar.
 * - **Cameo**: otra canción de la biblioteca se cuela encima unos segundos.
 *
 * Reglas para no romper nada (lo aprendido con el crossfade):
 * - Nunca arranca durante un fundido, ni cerca del próximo cruce, y mientras dura
 *   una travesura el crossfade espera ([ocupado]).
 * - Un salto de pista o una pausa la cortan en seco.
 * - En un `finally`, pase lo que pase, se restauran volumen, refuerzo y cameo.
 */
@UnstableApi
class CaosEngine(
    private val context: Context,
    private val a: ExoPlayer,
    private val scope: CoroutineScope,
    private val crossfade: CrossfadeEngine,
) {

    private enum class Travesura(val nombre: String, val peso: Int, val duracionMaxMs: Long) {
        FISHBONES("¡FISHBONES!", 30, 3_000),
        POWPOW("¡POW-POW!", 30, 3_000),
        CHOMPERS("¡CHOMPERS!", 25, 4_500),
        CAMEO("¡CAMEO!", 15, 14_000),
    }

    /** Hay una travesura en curso (el crossfade lo consulta para no pisarla). */
    @Volatile
    var ocupado = false
        private set

    private var loopJob: Job? = null
    private var travesuraJob: Job? = null
    private var ultima: Travesura? = null

    /** Tercer motor, solo para los cameos (el segundo es del crossfade). */
    private var c: ExoPlayer? = null

    /** Refuerzo de volumen del drop de Fishbones. */
    private var refuerzo: LoudnessEnhancer? = null

    fun iniciar() {
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Cambió la pista (salto manual, otra lista): la travesura se corta.
                travesuraJob?.cancel()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // En pausa no hay caos: se corta y se restaura todo.
                if (!playWhenReady) travesuraJob?.cancel()
            }
        })

        loopJob = scope.launch {
            Jinx.activo.collectLatest { activo ->
                if (!activo) {
                    travesuraJob?.cancel()
                    return@collectLatest
                }
                // La primera llega pronto, para que se note al activar el modo.
                var espera = 3_000L + Random.nextLong(3_000L)
                while (isActive) {
                    delay(espera)
                    val t = elegir()
                    if (t == null || !puede(t)) {
                        espera = 1_500L   // ahora no se puede: se reintenta en un rato
                        continue
                    }
                    ejecutar(t)
                    val nivel = Jinx.nivel.value
                    espera = if (Random.nextFloat() < nivel.encadenar) {
                        1_000L + Random.nextLong(1_500L)
                    } else {
                        nivel.esperaMinMs + Random.nextLong(nivel.esperaMaxMs - nivel.esperaMinMs)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ decisión

    /** Travesura al azar según su peso, sin repetir la anterior si hay más opciones. */
    private fun elegir(): Travesura? {
        val opciones = Travesura.entries.filter { t ->
            (t != Travesura.CAMEO || candidatoCameo() != null) &&
                (t != ultima || Travesura.entries.size == 1)
        }
        if (opciones.isEmpty()) return null
        var dado = Random.nextInt(opciones.sumOf { it.peso })
        for (t in opciones) {
            dado -= t.peso
            if (dado < 0) return t
        }
        return opciones.last()
    }

    /** ¿Se puede hacer esta travesura ahora sin chocar con nada? */
    private fun puede(t: Travesura): Boolean {
        if (!Jinx.activo.value) return false
        if (!a.isPlaying) return false
        if (crossfade.fundiendo) return false
        val uri = a.currentMediaItem?.localConfiguration?.uri ?: return false
        if (uri.scheme == "http" || uri.scheme == "https") return false   // la radio no
        val dur = a.duration
        if (dur == C.TIME_UNSET) return false
        val pos = a.currentPosition
        if (pos < 6_000L) return false                  // deja respirar el arranque
        val margen = t.duracionMaxMs + 5_000L
        if (dur - pos < margen) return false            // no al final de la pista
        if (crossfade.msHastaCruce() < margen + 2_000L) return false   // ni cerca del cruce
        return true
    }

    private fun candidatoCameo(): Song? {
        val actual = a.currentMediaItem?.localConfiguration?.uri
        return Jinx.biblioteca
            .filter { it.uri != actual && it.uri.scheme != "http" && it.uri.scheme != "https" }
            .randomOrNull()
    }

    // ------------------------------------------------------------------ ejecución

    private suspend fun ejecutar(t: Travesura) {
        val job = scope.launch {
            ocupado = true
            try {
                // El cameo pinta su grafiti cuando de verdad entra (tarda en cargar).
                if (t != Travesura.CAMEO) Jinx.emitir(EventoJinx.Travesura(t.nombre))
                when (t) {
                    Travesura.FISHBONES -> fishbones()
                    Travesura.POWPOW -> powPow()
                    Travesura.CHOMPERS -> chompers()
                    Travesura.CAMEO -> cameo()
                }
            } finally {
                // Pase lo que pase (fin normal, salto, pausa, apagar el modo o una
                // excepción), todo vuelve a su sitio.
                a.volume = 1f
                soltarRefuerzo()
                if (t == Travesura.CAMEO) {
                    callarC()
                    Jinx.emitir(EventoJinx.CameoFin)
                }
                ocupado = false
            }
        }
        travesuraJob = job
        ultima = t
        try {
            job.join()
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    /** El drop: corte de un tiempo y regreso de golpe, con refuerzo que decae. */
    private suspend fun fishbones() {
        val nivel = Jinx.nivel.value
        rampa(a.volume, 0f, 50) { a.volume = it }       // sin pop: baja en 50 ms
        Jinx.emitir(EventoJinx.Carga)
        delay(380L + Random.nextLong(170L))              // el silencio del drop
        val ganancia = when (nivel) {
            NivelJinx.SHIMMER -> 1_100
            NivelJinx.DESQUICIADO -> 900
            NivelJinx.TRAVIESO -> 700
        }
        reforzar(ganancia)
        Jinx.emitir(EventoJinx.Boom)
        rampa(0f, 1f, 12) { a.volume = it }              // ¡de golpe!
        val pasos = 30
        for (i in 1..pasos) {                            // el refuerzo se desinfla en ~1.5 s
            runCatching { refuerzo?.setTargetGain((ganancia * (1f - i.toFloat() / pasos)).toInt()) }
            delay(50)
        }
    }

    /** Stutter: repite un pedacito de la canción en ráfaga. */
    private suspend fun powPow() {
        val nivel = Jinx.nivel.value
        val disparos = when (nivel) {
            NivelJinx.SHIMMER -> 6 + Random.nextInt(5)
            NivelJinx.DESQUICIADO -> 5 + Random.nextInt(3)
            NivelJinx.TRAVIESO -> 4 + Random.nextInt(2)
        }
        val fragmento = 110L + Random.nextLong(110L)
        val punto = a.currentPosition
        repeat(disparos) {
            rampa(a.volume, 0f, 10) { a.volume = it }   // cada vuelta atrás, en silencio
            a.seekTo(punto)
            delay(35)
            Jinx.emitir(EventoJinx.Disparo)
            rampa(0f, 1f, 10) { a.volume = it }
            delay(fragmento)
        }
        // Al terminar, la canción sigue desde donde quedó.
    }

    /** Mordidas: silencios cortitos al azar mientras la canción sigue corriendo. */
    private suspend fun chompers() {
        val nivel = Jinx.nivel.value
        val mordidas = when (nivel) {
            NivelJinx.SHIMMER -> 5 + Random.nextInt(4)
            NivelJinx.DESQUICIADO -> 4 + Random.nextInt(3)
            NivelJinx.TRAVIESO -> 3 + Random.nextInt(2)
        }
        repeat(mordidas) {
            Jinx.emitir(EventoJinx.Mordida)
            rampa(1f, 0f, 12) { a.volume = it }
            delay(70L + Random.nextLong(150L))
            rampa(0f, 1f, 12) { a.volume = it }
            delay(120L + Random.nextLong(380L))
        }
    }

    /** Cameo: otra canción de la biblioteca se cuela encima unos segundos. */
    private suspend fun cameo() {
        val song = candidatoCameo() ?: return
        val cc = obtenerC()
        runCatching {
            cc.volume = 0f
            cc.setMediaItem(MediaItem.fromUri(song.uri))
            cc.prepare()
        }
        if (!esperar(3_000) { cc.playbackState == Player.STATE_READY }) return
        // Entra por el cuerpo de la canción (cerca del coro), no por la intro.
        val dur = cc.duration
        if (dur != C.TIME_UNSET && dur > 60_000L) {
            cc.seekTo((dur * (0.30 + Random.nextDouble() * 0.15)).toLong())
            if (!esperar(2_000) { cc.playbackState == Player.STATE_READY }) return
        }
        cc.playWhenReady = true
        esperar(600) { cc.isPlaying }

        Jinx.emitir(EventoJinx.Travesura("¡CAMEO!"))
        Jinx.emitir(EventoJinx.CameoInicio(song))
        // Entra: la canción de fondo baja un poco y el cameo sube encima.
        rampaDoble(1_000, aDesde = 1f, aHasta = 0.45f, cDesde = 0f, cHasta = 0.9f)
        delay(4_000L + Random.nextLong(3_000L))
        rampaDoble(1_500, aDesde = 0.45f, aHasta = 1f, cDesde = 0.9f, cHasta = 0f)
    }

    // ------------------------------------------------------------------ utilidades

    /** Rampa de volumen en pasos de ~8 ms (sin saltos bruscos = sin clics). */
    private suspend fun rampa(desde: Float, hasta: Float, ms: Long, aplicar: (Float) -> Unit) {
        val pasos = (ms / 8).coerceAtLeast(1).toInt()
        for (i in 1..pasos) {
            aplicar(desde + (hasta - desde) * i / pasos)
            delay(8)
        }
    }

    private suspend fun rampaDoble(ms: Long, aDesde: Float, aHasta: Float, cDesde: Float, cHasta: Float) {
        val cc = c ?: return
        val pasos = (ms / 16).coerceAtLeast(1).toInt()
        for (i in 1..pasos) {
            val t = i.toFloat() / pasos
            a.volume = aDesde + (aHasta - aDesde) * t
            cc.volume = cDesde + (cHasta - cDesde) * t
            delay(16)
        }
    }

    private suspend fun esperar(maxMs: Long, condicion: () -> Boolean): Boolean {
        val t0 = SystemClock.elapsedRealtime()
        while (!condicion()) {
            if (SystemClock.elapsedRealtime() - t0 > maxMs) return false
            delay(20)
        }
        return true
    }

    private fun reforzar(ganancia: Int) {
        soltarRefuerzo()
        val sesion = a.audioSessionId
        if (sesion == C.AUDIO_SESSION_ID_UNSET) return
        refuerzo = runCatching {
            LoudnessEnhancer(sesion).apply {
                setTargetGain(ganancia)
                setEnabled(true)
            }
        }.getOrNull()
    }

    private fun soltarRefuerzo() {
        runCatching {
            refuerzo?.setEnabled(false)
            refuerzo?.release()
        }
        refuerzo = null
    }

    private fun obtenerC(): ExoPlayer {
        c?.let { return it }
        val extractores = DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val nuevo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractores))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ false, // el foco lo lleva el principal
            )
            .build()
        c = nuevo
        return nuevo
    }

    private fun callarC() {
        runCatching {
            c?.volume = 0f
            c?.stop()
            c?.clearMediaItems()
        }
    }

    fun liberar() {
        travesuraJob?.cancel()
        loopJob?.cancel()
        soltarRefuerzo()
        runCatching { c?.release() }
        c = null
    }
}
