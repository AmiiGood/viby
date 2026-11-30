package com.sweetcode.viby.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sweetcode.viby.data.CrossfadeAjuste
import com.sweetcode.viby.data.Jinx
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crossfade real entre canciones con DOS motores de audio.
 *
 * El reproductor principal [a] (el de la sesión, la cola, la notificación y el
 * widget) se queda tal cual: cuando faltan N segundos para el final de la canción,
 * salta YA a la siguiente y sube su volumen de 0 a 1 (entra). A la vez, un segundo
 * motor desechable [b] reproduce la cola de la canción saliente bajando de 1 a 0
 * (sale). Las dos suenan solapadas durante el fundido, como en Spotify.
 *
 * Por qué así y no un timeline compuesto: la sesión, la cola, el widget y el
 * MediaController siguen hablando con UN solo player ([a]), intacto. El segundo
 * motor es un ayudante corto que solo pone la cola que se desvanece; no participa
 * del foco de audio (lo lleva [a]) ni de la sesión.
 *
 * Solo aplica a archivos locales: la radio y los streams (http) se quedan como están.
 */
@UnstableApi
class CrossfadeEngine(
    private val context: Context,
    private val a: ExoPlayer,
    private val scope: CoroutineScope,
) {

    private var b: ExoPlayer? = null
    private var fadeJob: Job? = null
    private var monitorJob: Job? = null

    /** Marca que la próxima transición de [a] la provocamos nosotros, no un salto manual. */
    private var transicionNuestra = false

    /** mediaId para el que [b] ya está pre-cargado (bufferizado) y en pausa, o null. */
    private var armadoId: String? = null

    /** Generación del fundido en curso. Cada fundido (y cada aborto) la incrementa;
     *  el `finally` solo limpia si sigue siendo el suyo, para no pisar un fundido nuevo. */
    private var fadeGen = 0

    // --- Modo Jinx (caos): parámetros aleatorios por pista ---
    /** En caos, a los cuántos ms de la pista Jinx se impacienta y la corta. */
    private var pacienciaMs = Long.MAX_VALUE
    /** En caos, duración del fundido para esta pista (aleatoria). */
    private var fadeMsPista = 6_000L

    /** Reparte caos nuevo para la pista actual (se llama en cada cambio de pista). */
    private fun sortearCaos() {
        pacienciaMs = CAOS_PACIENCIA_MIN + Random.nextLong(CAOS_PACIENCIA_RANGO)
        fadeMsPista = CAOS_FADE_MIN + Random.nextLong(CAOS_FADE_RANGO)
    }

    fun iniciar() {
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Si la transición es nuestra (salto del crossfade), se consume y ya.
                // Cualquier otra (salto manual, fin natural sin alcanzar el fundido)
                // corta el fundido en curso y restaura el volumen.
                if (transicionNuestra) transicionNuestra = false else abortar()
                // Nueva pista: reparte caos fresco (paciencia + duración de fundido).
                sortearCaos()
            }
        })
        monitorJob = scope.launch {
            while (isActive) {
                delay(POLL_MS)
                runCatching { intentar() }
            }
        }
    }

    /** ¿Hay un fundido sonando ahora mismo? (el motor de caos no se mete si sí). */
    val fundiendo: Boolean get() = fadeJob?.isActive == true

    /**
     * Lo pone el servicio: dice si el motor de caos está en plena travesura. Mientras
     * tanto no se arranca ningún fundido: los dos tocan el volumen de [a] y pisarse
     * es justo lo que dejaba sonando una canción distinta a la que se ve.
     */
    var caosOcupado: () -> Boolean = { false }

    /** Plan del próximo cruce para la pista actual, o null si no habrá cruce. */
    private class Plan(val id: String, val uri: Uri, val fade: Long, val cruce: Long)

    private fun plan(): Plan? {
        if (a.repeatMode == Player.REPEAT_MODE_ONE) return null   // repetir la misma no funde
        if (a.pauseAtEndOfMediaItems) return null                 // temporizador "al terminar pista"
        if (!a.hasNextMediaItem()) return null                    // última de la cola
        val item = a.currentMediaItem ?: return null
        val uri = item.localConfiguration?.uri ?: return null
        if (uri.scheme == "http" || uri.scheme == "https") return null  // radio/stream
        val dur = a.duration
        if (dur == C.TIME_UNSET || dur < MIN_DUR_MS) return null

        val caos = Jinx.activo.value
        val segs = CrossfadeAjuste.segundos.value
        // En caos el crossfade siempre va (con duración aleatoria por pista); fuera de
        // caos, solo si el usuario activó el fundido en Ajustes.
        if (!caos && segs <= 0) return null

        val fade = (if (caos) fadeMsPista else segs * 1000L).coerceIn(STEP_MS, dur / 2)
        // Punto de cruce: fin normal es "fade" ms antes del final. En caos, Jinx se
        // impacienta y puede cortar la pista mucho antes (pero nunca después del fin).
        val finNormal = dur - fade
        val cruce = if (caos) minOf(pacienciaMs, finNormal) else finNormal
        return Plan(item.mediaId, uri, fade, cruce)
    }

    /** Milisegundos hasta el próximo cruce (Long.MAX_VALUE si no habrá cruce). */
    fun msHastaCruce(): Long {
        val p = plan() ?: return Long.MAX_VALUE
        return p.cruce - a.currentPosition
    }

    /** Decide, en cada vuelta, si toca pre-cargar [b] o arrancar ya el fundido. */
    private fun intentar() {
        if (fadeJob?.isActive == true) return
        if (caosOcupado()) return
        if (!a.isPlaying) return
        val p = plan() ?: return

        val pos = a.currentPosition
        val falta = p.cruce - pos

        // Pre-carga SOLO en la franja justo ANTES del cruce, llegando por reproducción
        // natural. Así, buscar directo cerca del final (disco o barra) NO dispara el
        // cruce: el cruce solo ocurre cuando la pista fluye hasta ese punto por sí sola.
        if (falta in 1..PRELOAD_MS && armadoId != p.id) {
            armar(p.uri, posFade = p.cruce.coerceAtLeast(0), id = p.id)
        }
        if (pos >= p.cruce && armadoId == p.id) {
            arrancarFundido(p.fade)
        }
    }

    /** Deja [b] preparado (bufferizado) y en pausa, listo para entrar sin hueco. */
    private fun armar(uriSaliente: Uri, posFade: Long, id: String) {
        val saliente = obtenerB()
        runCatching {
            saliente.volume = 1f
            saliente.setMediaItem(MediaItem.fromUri(uriSaliente))
            saliente.prepare()
            saliente.seekTo(posFade)
            saliente.playWhenReady = false   // bufferiza pero aún no suena
        }
        armadoId = id
    }

    private fun arrancarFundido(fadeMs: Long) {
        val saliente = b ?: return
        armadoId = null
        val gen = ++fadeGen
        // Posición EXACTA donde [a] está dejando la saliente, y duración de la
        // saliente (antes de que [a] salte a la siguiente, que cambiaría la duración).
        val posOut = a.currentPosition
        val durOut = a.duration.takeIf { it != C.TIME_UNSET } ?: (posOut + fadeMs)
        // [b] arranca EN SILENCIO (volumen 0) y, ya que no se oye, lo alineo con un
        // seek a esa posición exacta: [b] estaba pre-cargado unos ms antes, y sin
        // esto la saliente "rebobinaba" y se oía repetir un pedacito. El seek a
        // volumen 0 (y dentro del buffer) es inaudible.
        runCatching {
            saliente.volume = 0f
            saliente.seekTo(posOut)
            saliente.playWhenReady = true
        }

        fadeJob = scope.launch {
          try {
            // (0) Espera a que [b] esté REALMENTE sonando antes de tocar a [a]. Su
            //     pipeline tarda unos ms en arrancar tras el seek+resume; durante esa
            //     espera, [a] sigue llevando la saliente a volumen pleno (y [b] en
            //     silencio), así que no hay hueco. Sin esto, [a] bajaba antes de que
            //     [b] subiera y se oía un 'saltito'.
            val t0 = android.os.SystemClock.elapsedRealtime()
            while (isActive &&
                !(saliente.isPlaying && saliente.playbackState == Player.STATE_READY) &&
                android.os.SystemClock.elapsedRealtime() - t0 < ARRANQUE_MAX_MS
            ) {
                delay(10)
            }
            delay(ARRANQUE_EXTRA_MS) // margen por la latencia de salida de audio

            // (1) Traspaso rápido de la SALIENTE de [a] a [b] (~80 ms). Antes se
            //     muteaba [a] a seco (1→0 de golpe) y cortar la onda a cero sonaba
            //     como un 'pop'. Como [a] y [b] tocan la MISMA canción, este cruce
            //     corto es continuo. Al terminar, la saliente la lleva solo [b].
            val mini = (TRASPASO_MS / STEP_MS).toInt().coerceAtLeast(1)
            for (k in 1..mini) {
                if (!isActive) break
                saliente.play()
                val t = k.toFloat() / mini
                a.volume = 1f - t
                saliente.volume = t
                delay(STEP_MS)
            }
            a.volume = 0f
            saliente.volume = 1f

            // (2) [a] salta a la entrante EN SILENCIO (el flush del salto no se oye a
            //     volumen 0, y [b] cubre ese instante con la saliente).
            transicionNuestra = true
            a.seekToNextMediaItem()

            // (3) Fundido principal equal-power: entrante [a] sube (sin), saliente
            //     [b] baja (cos). sin²+cos²=1 → la potencia percibida no baja en el
            //     cruce. La longitud = la cola que de verdad le queda a [b], para que
            //     el fundido termine justo cuando se acaba la saliente (y no antes,
            //     que cortaría; ni después, que dejaría a [b] en silencio al final).
            //     Avanza solo mientras [a] suena (si se pausa, [b] también se calla).
            // Longitud real del fundido: lo pedido, pero sin pasarse de la cola que
            // le queda a [b] (si la pista se acaba antes, no alarga el fundido).
            val cola = (durOut - saliente.currentPosition).coerceAtLeast(STEP_MS)
            val pasos = (minOf(fadeMs, cola) / STEP_MS).toInt().coerceAtLeast(1)
            var i = 0
            while (i < pasos && isActive) {
                if (!a.playWhenReady) {
                    saliente.pause()
                    delay(STEP_MS)
                    continue
                }
                saliente.play()
                i++
                val ang = (i.toFloat() / pasos) * (PI / 2)
                a.volume = sin(ang).toFloat()
                saliente.volume = cos(ang).toFloat()
                delay(STEP_MS)
            }
          } finally {
            // Pase lo que pase (fin normal, cancelación o EXCEPCIÓN a mitad del
            // fundido): restaura [a] a volumen pleno y calla a [b]. Sin esto, una
            // excepción dejaba a [a] mudo (ya saltado) y a [b] sonando la saliente:
            // la UI mostraba una canción y sonaba otra. Solo limpia si sigue siendo
            // el fundido vigente (si ya empezó otro, ese manda sobre [b]).
            if (gen == fadeGen) {
                a.volume = 1f
                runCatching {
                    saliente.stop()
                    saliente.clearMediaItems()
                    saliente.volume = 0f
                }
            }
          }
        }
    }

    private fun obtenerB(): ExoPlayer {
        b?.let { return it }
        // Mismo seek por índice que el motor principal, para que el seek de
        // alineación de la saliente caiga exacto (también en MP3 VBR).
        val extractores = androidx.media3.extractor.DefaultExtractorsFactory()
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        val nuevo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context, extractores)
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ false, // el foco lo lleva el principal
            )
            .build()
        b = nuevo
        return nuevo
    }

    /** Corta cualquier fundido en curso, restaura el volumen de [a] y calla a [b]. */
    private fun abortar() {
        fadeGen++            // invalida el fundido en curso: su finally ya no limpiará
        fadeJob?.cancel()
        fadeJob = null
        armadoId = null
        transicionNuestra = false   // que no quede trabada y "coma" un salto manual
        a.volume = 1f
        runCatching {
            b?.stop()
            b?.clearMediaItems()
            b?.volume = 0f
        }
    }

    fun liberar() {
        fadeJob?.cancel()
        monitorJob?.cancel()
        runCatching { b?.release() }
        b = null
    }

    private companion object {
        /** Cada cuánto se mira si toca pre-cargar o empezar el fundido. Fino cerca del
         *  cruce para que la saliente empalme casi exacta (desfase ≤ este valor). */
        private const val POLL_MS = 100L
        /** Cuánto antes del fundido se pre-carga el segundo motor (para que no haya hueco). */
        private const val PRELOAD_MS = 2_000L
        /** Resolución de la rampa de volumen (más fino = más suave). */
        private const val STEP_MS = 20L
        /** Duración del traspaso rápido de la saliente de [a] a [b] (evita el 'pop'). */
        private const val TRASPASO_MS = 80L
        /** Tope de espera a que [b] arranque su pipeline antes del traspaso. */
        private const val ARRANQUE_MAX_MS = 300L
        /** Margen extra tras arrancar [b], por la latencia de salida de audio. */
        private const val ARRANQUE_EXTRA_MS = 60L
        /** Canciones más cortas que esto no se funden (no vale la pena). */
        private const val MIN_DUR_MS = 20_000L

        // Modo Jinx: paciencia (cuándo corta la pista) y duración del fundido, aleatorias.
        private const val CAOS_PACIENCIA_MIN = 45_000L   // nunca corta antes de 45 s
        private const val CAOS_PACIENCIA_RANGO = 90_000L // ...y hasta 2:15 (o el fin)
        private const val CAOS_FADE_MIN = 2_500L
        private const val CAOS_FADE_RANGO = 7_000L       // fundidos de 2.5 a 9.5 s
    }
}
