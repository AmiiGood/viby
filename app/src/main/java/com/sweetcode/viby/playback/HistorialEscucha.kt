package com.sweetcode.viby.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sweetcode.viby.data.Historial
import org.json.JSONObject

/**
 * Apunta en silencio lo que escuchas de tu biblioteca, para el futuro Jinx Wrapped.
 *
 * Cuenta el tiempo que de verdad sonó (sin pausas) y, al pasar a otra canción, la
 * guarda si sonó al menos [MINIMO_MS]. La radio no cuenta. Si la app se cierra a
 * media canción, lo escuchado hasta la última pausa se guarda al volver a abrirla.
 * Todo queda en el teléfono (ver [Historial]).
 */
@UnstableApi
class HistorialEscucha(context: Context, private val a: ExoPlayer) {

    private val historial = Historial(context)

    private var actual: JSONObject? = null
    private var acumulado = 0L
    private var desde: Long? = null
    private var duracion = 0L

    fun iniciar() {
        historial.recuperarPendiente()
        empezar(a.currentMediaItem)
        medirDuracion()
        if (a.isPlaying) desde = SystemClock.elapsedRealtime()
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Los metadatos de la radio también pasan por aquí: misma pista, nada.
                // Repetir una canción sí cuenta como otra escucha.
                val repite = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                if (!repite && mediaItem?.mediaId == actual?.optString("id")) return
                cerrar()
                empezar(mediaItem)
                if (a.isPlaying) desde = SystemClock.elapsedRealtime()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) medirDuracion()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (desde == null) desde = SystemClock.elapsedRealtime()
                } else {
                    sumar()
                    // Por si el sistema mata la app en pausa: queda como pendiente.
                    actual?.let { if (acumulado >= MINIMO_MS) historial.guardarPendiente(conMs(it)) }
                }
            }
        })
    }

    private fun empezar(item: MediaItem?) {
        acumulado = 0L
        desde = null
        duracion = 0L
        actual = item?.takeIf { esLocal(it) }?.let { i ->
            val m = i.mediaMetadata
            val titulo = m.title?.toString()?.takeIf { it.isNotBlank() } ?: return@let null
            JSONObject()
                .put("id", i.mediaId)
                .put("titulo", titulo)
                .put("artista", m.artist?.toString().orEmpty())
                .put("album", m.albumTitle?.toString().orEmpty())
                .put("inicio", System.currentTimeMillis())
        }
    }

    /** La duración solo vale mientras el reproductor sigue en esta canción. */
    private fun medirDuracion() {
        if (a.currentMediaItem?.mediaId == actual?.optString("id") && a.duration > 0) {
            duracion = a.duration
        }
    }

    private fun sumar() {
        desde?.let { acumulado += SystemClock.elapsedRealtime() - it }
        desde = null
    }

    private fun conMs(o: JSONObject): JSONObject = JSONObject(o.toString())
        .put("ms", acumulado)
        .apply { if (duracion > 0) put("duracion", duracion) }

    /** Termina la canción en curso y la apunta si se escuchó lo suficiente. */
    private fun cerrar() {
        sumar()
        val o = actual ?: return
        if (acumulado >= MINIMO_MS) historial.anotar(conMs(o))
        historial.borrarPendiente()
        actual = null
    }

    fun liberar() = cerrar()

    private fun esLocal(item: MediaItem): Boolean {
        val esquema = item.localConfiguration?.uri?.scheme
        return esquema != "http" && esquema != "https"
    }

    private companion object {
        /** Lo mínimo que tiene que sonar una canción para contar como escuchada. */
        const val MINIMO_MS = 30_000L
    }
}
