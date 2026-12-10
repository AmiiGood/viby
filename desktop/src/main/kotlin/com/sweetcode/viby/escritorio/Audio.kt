package com.sweetcode.viby.escritorio

import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.FFmpegLogCallback
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.roundToInt

/**
 * Decodifica cualquier formato con FFmpeg y lo manda a la tarjeta de sonido como
 * PCM de 16 bits. Como el volumen se aplica aquí, muestra por muestra, se puede
 * bajar la música mientras habla Jinx sin cortes.
 */
object Audio {
    const val FRECUENCIA = 44_100
    const val CANALES = 2
    private val FORMATO = AudioFormat(FRECUENCIA.toFloat(), 16, CANALES, true, false)
    private const val BYTES_POR_MS = FRECUENCIA * CANALES * 2 / 1000.0

    init {
        avutil.av_log_set_level(avutil.AV_LOG_ERROR)
        runCatching { FFmpegLogCallback.setLevel(avutil.AV_LOG_ERROR) }
    }

    /** La salida de sonido, o null si la PC no tiene (entonces se avanza en silencio). */
    fun abrirLinea(): SourceDataLine? = runCatching {
        (AudioSystem.getLine(javax.sound.sampled.DataLine.Info(SourceDataLine::class.java, FORMATO)) as SourceDataLine)
            .apply {
                open(FORMATO, FRECUENCIA * CANALES * 2 / 5) // ~200 ms de búfer
                start()
            }
    }.getOrNull()

    fun abrir(ruta: String, desdeMs: Long = 0): FFmpegFrameGrabber {
        val g = FFmpegFrameGrabber(ruta)
        g.sampleFormat = avutil.AV_SAMPLE_FMT_S16
        g.sampleRate = FRECUENCIA
        g.audioChannels = CANALES
        g.start()
        if (desdeMs > 0) g.setAudioTimestamp(desdeMs * 1000)
        return g
    }

    /**
     * Mueve la ganancia de a poco (sin chasquidos) desde [desde] hacia [hasta] a lo
     * largo de las muestras de [entrada], y escribe el resultado en [salida].
     * Devuelve la ganancia con la que terminó.
     */
    fun aplicar(entrada: ShortBuffer, salida: ByteArray, desde: Float, hasta: Float, refuerzo: Float = 1f): Float {
        val n = entrada.remaining()
        var g = desde
        // Cambio máximo por muestra: de 0 a 1 en ~0.15 s.
        val paso = 1f / (FRECUENCIA * CANALES * 0.15f)
        for (i in 0 until n) {
            if (g < hasta) g = minOf(hasta, g + paso) else if (g > hasta) g = maxOf(hasta, g - paso)
            val v = (entrada.get(entrada.position() + i) * g * refuerzo).roundToInt().coerceIn(-32768, 32767)
            salida[2 * i] = (v and 0xFF).toByte()
            salida[2 * i + 1] = (v shr 8).toByte()
        }
        return g
    }

    /** Cuánto tardaría en sonar [bytes] (para avanzar sin tarjeta de sonido). */
    fun msDe(bytes: Int): Long = (bytes / BYTES_POR_MS).toLong()
}
