package com.sweetcode.viby.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import com.sweetcode.viby.model.Song

/**
 * Portada y nombre para una mezcla guardada como playlist.
 *
 * La portada es un mosaico 2x2 con carátulas de la propia mezcla (estilo Spotify /
 * Apple Music), que se ve mucho más a "mezcla" que una sola carátula. El nombre se
 * arma con los artistas que más aparecen, para que la lista diga de qué va.
 */
object MixCover {

    private const val FONDO = 0xFF161617.toInt() // surface, por si falta alguna cara

    /**
     * Hasta 4 canciones de álbumes distintos, para que el mosaico no repita portada.
     * Si no hay 4 álbumes distintos, rellena con lo que haya.
     */
    fun carasDistintas(songs: List<Song>): List<Song> {
        val vistos = HashSet<String>()
        val out = ArrayList<Song>(4)
        for (s in songs) {
            val clave = s.album.ifBlank { s.id }
            if (vistos.add(clave)) {
                out += s
                if (out.size == 4) return out
            }
        }
        for (s in songs) {
            if (out.size == 4) break
            if (s !in out) out += s
        }
        return out
    }

    /** Nombre descriptivo: los 2 artistas más presentes y "y más" si hay otros. */
    fun nombrePorArtistas(songs: List<Song>): String {
        val top = songs.groupingBy { it.artist.trim() }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
            .filter { it.isNotBlank() }
        return when {
            top.isEmpty() -> "Mezcla"
            top.size <= 2 -> top.joinToString(", ")
            else -> top.take(2).joinToString(", ") + " y más"
        }
    }

    /**
     * Bitmap cuadrado con el mosaico. Con 4+ caras hace 2x2; con menos, usa la única
     * carátula a todo lo ancho. null si no se pudo cargar ninguna carátula.
     */
    fun bitmapMosaico(context: Context, songs: List<Song>, lado: Int = 512): Bitmap? {
        val caras = carasDistintas(songs)
        if (caras.isEmpty()) return null
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(FONDO)

        if (caras.size < 4) {
            val cover = cargarCover(context, caras[0]) ?: return null
            canvas.drawBitmap(cuadrar(cover, lado), 0f, 0f, null)
            return bmp
        }

        val mitad = lado / 2
        val pos = listOf(0 to 0, mitad to 0, 0 to mitad, mitad to mitad)
        var alguna = false
        for (i in 0 until 4) {
            val cover = cargarCover(context, caras[i]) ?: continue
            val (x, y) = pos[i]
            canvas.drawBitmap(cuadrar(cover, mitad), x.toFloat(), y.toFloat(), null)
            alguna = true
        }
        return if (alguna) bmp else null
    }

    /** Carátula de una canción: primero la miniatura ya extraída, si no la embebida. */
    private fun cargarCover(context: Context, song: Song): Bitmap? {
        val thumb = coverThumbFile(context, song.id)
        if (thumb.exists()) {
            BitmapFactory.decodeFile(thumb.absolutePath)?.let { return it }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, song.uri)
            retriever.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Recorta al cuadrado centrado y escala al lado pedido. */
    private fun cuadrar(src: Bitmap, lado: Int): Bitmap {
        val min = minOf(src.width, src.height)
        val x = (src.width - min) / 2
        val y = (src.height - min) / 2
        val recorte = Bitmap.createBitmap(src, x, y, min, min)
        return Bitmap.createScaledBitmap(recorte, lado, lado, true)
    }
}
