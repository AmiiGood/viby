package com.sweetcode.viby.data

import com.sweetcode.viby.model.Song
import java.util.Calendar
import kotlin.random.Random

/** Una mezcla lista para sonar, armada desde la biblioteca local. */
data class Mezcla(
    val id: String,
    val titulo: String,
    val subtitulo: String,
    val canciones: List<Song>,
)

/**
 * Arma "playlists" automáticas a partir de la propia biblioteca.
 *
 * Reemplaza al viejo "Descubrir", que recomendaba canciones de internet para
 * descargar. Aquí no se sale a la red: se mezcla lo que el usuario ya tiene.
 *
 * Las etiquetas solo traen artista, álbum y duración (ni género ni año), y no hay
 * historial de escucha, así que la "inteligencia" es la que dan esos datos: artista,
 * favoritos, rarezas y un azar que reparte para no repetir artista seguido. Las
 * mezclas estables (diaria, por artista) usan una semilla del día: iguales durante
 * la jornada, distintas al día siguiente.
 */
object MixGenerator {

    private const val OBJETIVO = 50

    fun generar(songs: List<Song>, favoritos: Set<String>, semillaSorpresa: Long): List<Mezcla> {
        if (songs.size < 4) return emptyList()
        val dia = semillaDelDia()
        val mezclas = mutableListOf<Mezcla>()

        // 1. Tu mezcla diaria: todo tu catálogo, repartido, estable durante el día.
        mezclas += Mezcla(
            id = "diaria",
            titulo = "Tu mezcla diaria",
            subtitulo = "Un recorrido por tu biblioteca, nuevo cada día",
            canciones = repartir(songs, Random(dia)).take(OBJETIVO),
        )

        // 2. Solo favoritos, si hay con qué.
        val favs = songs.filter { it.id in favoritos }
        if (favs.size >= 5) {
            mezclas += Mezcla(
                id = "favoritos",
                titulo = "Solo favoritos",
                subtitulo = "${favs.size} que marcaste con ♥",
                canciones = repartir(favs, Random(dia + 1)).take(OBJETIVO),
            )
        }

        // 3. Por artista: los que más tienes (así la mezcla no se queda corta).
        songs.groupBy { it.artist }
            .filterValues { it.size >= 5 }
            .toList()
            .sortedByDescending { it.second.size }
            .take(3)
            .forEachIndexed { i, (artista, suyas) ->
                mezclas += Mezcla(
                    id = "artista:$artista",
                    titulo = "Mezcla de $artista",
                    subtitulo = "${suyas.size} canciones",
                    canciones = suyas.shuffled(Random(dia + 10 + i)),
                )
            }

        // 4. Joyas escondidas: artistas de los que casi no tienes nada.
        val raras = songs.groupBy { it.artist }.filterValues { it.size <= 2 }.values.flatten()
        if (raras.size >= 8) {
            mezclas += Mezcla(
                id = "joyas",
                titulo = "Joyas escondidas",
                subtitulo = "De artistas que casi no suenan en tu biblioteca",
                canciones = repartir(raras, Random(dia + 2)).take(OBJETIVO),
            )
        }

        // 5. Sorpresa: azar puro, cambia cada vez que se refresca.
        mezclas += Mezcla(
            id = "sorpresa",
            titulo = "Sorpresa",
            subtitulo = "Puro azar de toda tu música",
            canciones = repartir(songs, Random(semillaSorpresa)).take(OBJETIVO),
        )

        return mezclas
    }

    /**
     * Baraja repartiendo por artista: una canción de cada artista por ronda, para
     * que no suenen dos del mismo seguidas. Dentro de cada artista y entre artistas
     * el orden es aleatorio (según la semilla).
     */
    private fun repartir(songs: List<Song>, rnd: Random): List<Song> {
        val grupos = songs.groupBy { it.artist }.values
            .map { it.shuffled(rnd).toMutableList() }
            .shuffled(rnd)
            .toMutableList()
        val salida = ArrayList<Song>(songs.size)
        while (grupos.isNotEmpty()) {
            val it = grupos.iterator()
            while (it.hasNext()) {
                val g = it.next()
                salida += g.removeAt(0)
                if (g.isEmpty()) it.remove()
            }
        }
        return salida
    }

    /** Semilla estable por día: mismo valor toda la jornada, distinto al otro día. */
    private fun semillaDelDia(): Long {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR)
    }
}
