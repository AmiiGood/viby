package com.sweetcode.viby.playback

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sweetcode.viby.data.Historial
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.SaltosJinx
import com.sweetcode.viby.data.SeleccionRadio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Radio Jinx: una estación sin fin hecha con tu biblioteca y presentada por Jinx.
 *
 * Arranca con unas cuantas canciones ([primerLote], lo pide la app o el coche) y,
 * cuando quedan pocas por delante, añade más ([SeleccionRadio] decide cuáles). Lo
 * que suena en la radio lleva una marca en sus metadatos: así se sabe si la radio
 * sigue al aire sin guardar estado. Si pones otra cosa, la marca desaparece y la
 * radio se apaga sola.
 *
 * También aprende de lo que te saltas con cualquier música local (no solo en la
 * radio): saltar en los primeros segundos cuenta, escucharla entera descuenta.
 */
@UnstableApi
internal class RadioJinx(
    context: Context,
    private val a: ExoPlayer,
    private val scope: CoroutineScope,
    private val biblioteca: BibliotecaAuto,
) {
    private val saltos = SaltosJinx(context)
    private val historial = Historial(context)

    private var previo: MediaItem? = null
    private var indicePrevio = -1
    private var inicioPista = SystemClock.elapsedRealtime()
    private var extendiendo = false

    fun iniciar() {
        previo = a.currentMediaItem
        indicePrevio = a.currentMediaItemIndex
        a.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                alCambiar(mediaItem, reason)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) = revisar()
        })
        revisar()
    }

    /** Las primeras canciones de la radio (marcadas como de la radio). */
    suspend fun primerLote(): List<MediaItem> = lote(LOTE, emptySet())

    private suspend fun lote(cuantas: Int, excluir: Set<String>): List<MediaItem> {
        val f = biblioteca.foto()
        val hist = withContext(Dispatchers.IO) { runCatching { historial.leerTodo() }.getOrDefault(emptyList()) }
        val todosSaltos = withContext(Dispatchers.IO) { saltos.todos() }
        return withContext(Dispatchers.Default) {
            SeleccionRadio.elegir(
                canciones = f.canciones,
                idDe = { it.id },
                artistaDe = { it.artist },
                historial = hist,
                favoritos = f.favoritos.mapTo(HashSet()) { it.id },
                saltos = todosSaltos,
                excluir = excluir,
                ahora = System.currentTimeMillis(),
                zona = ZoneId.systemDefault(),
                cuantas = cuantas,
            ).map { it.toMediaItem().deRadio() }
        }
    }

    private fun alCambiar(item: MediaItem?, reason: Int) {
        // Los metadatos de la radio también pasan por aquí: misma pista, nada que hacer.
        val repite = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        if (!repite && item?.mediaId == previo?.mediaId) return
        val p = previo
        val escuchado = SystemClock.elapsedRealtime() - inicioPista
        if (p != null && esLocal(p) && !repite) {
            when {
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> saltos.completa(p.mediaId)
                // Solo hacia delante: volver a la anterior no es saltarse la actual.
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK &&
                    escuchado < SALTO_MS && a.currentMediaItemIndex == indicePrevio + 1 -> saltos.salto(p.mediaId)
            }
        }
        previo = item
        indicePrevio = a.currentMediaItemIndex
        inicioPista = SystemClock.elapsedRealtime()
        revisar()
    }

    /** ¿Sigue al aire? Y si quedan pocas por delante, se añaden más. */
    private fun revisar() {
        val alAire = a.currentMediaItem?.esDeRadio() == true
        Jinx.ponerRadio(alAire)
        if (!alAire || extendiendo) return
        val porDelante = a.mediaItemCount - a.currentMediaItemIndex - 1
        if (porDelante >= MINIMO_POR_DELANTE) return
        extendiendo = true
        scope.launch {
            try {
                val excluir = (0 until a.mediaItemCount).mapTo(HashSet()) { a.getMediaItemAt(it).mediaId }
                val nuevos = lote(LOTE, excluir)
                // Mientras se elegían pudiste poner otra cosa.
                if (a.currentMediaItem?.esDeRadio() != true || nuevos.isEmpty()) return@launch
                a.addMediaItems(nuevos)
                // Que la cola no crezca para siempre: lo ya sonado de hace rato se va.
                val sobran = a.currentMediaItemIndex - MAX_ATRAS
                if (sobran > 0) a.removeMediaItems(0, sobran)
            } finally {
                extendiendo = false
            }
        }
    }

    private fun esLocal(item: MediaItem): Boolean {
        val esquema = item.localConfiguration?.uri?.scheme
        return esquema != null && esquema != "http" && esquema != "https"
    }

    companion object {
        /** El id que piden la app y el coche para poner la radio. */
        const val ID = "jinx:radio"
        const val NOMBRE = "Radio Jinx"
        private const val MARCA = "com.sweetcode.viby.RADIO_JINX"
        private const val LOTE = 8
        private const val MINIMO_POR_DELANTE = 3
        private const val MAX_ATRAS = 20
        /** Pasar a la siguiente antes de esto cuenta como saltársela. */
        private const val SALTO_MS = 30_000L

        fun MediaItem.esDeRadio(): Boolean = mediaMetadata.extras?.getBoolean(MARCA) == true

        private fun MediaItem.deRadio(): MediaItem = buildUpon()
            .setMediaMetadata(
                mediaMetadata.buildUpon()
                    .setStation(NOMBRE)
                    .setExtras(Bundle().apply { putBoolean(MARCA, true) })
                    .build()
            )
            .build()

        /** "Pon Radio Jinx" por voz. */
        fun esPedidoDeRadio(consulta: String?): Boolean =
            consulta != null && IdsAuto.normalizar(consulta).let { it.endsWith("radio jinx") || it == "jinx radio" }
    }
}
