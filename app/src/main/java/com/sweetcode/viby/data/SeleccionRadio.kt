package com.sweetcode.viby.data

import java.time.Instant
import java.time.ZoneId
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Qué suena en Radio Jinx: una estación sin fin hecha con tu biblioteca.
 *
 * Cada canción recibe un peso y se sortea con él (no es un top: hasta la menos
 * escuchada puede salir, pero lo tuyo sale más):
 * - tus favoritos pesan más;
 * - lo que escuchas mucho, y sobre todo lo que sueles escuchar **a esta hora**, también;
 * - lo que nunca has escuchado lleva un empujón, para redescubrir tu biblioteca;
 * - lo que te saltas pesa cada vez menos ([saltos]);
 * - lo que sonó hace poco, o ya va en la cola, no se repite.
 *
 * Además no deja dos canciones seguidas del mismo artista si puede evitarlo.
 * Sin nada de Android, para poder probarlo.
 */
object SeleccionRadio {

    /** Lo que sonó en estas últimas horas no vuelve a salir. */
    private const val HORAS_DESCANSO = 3L
    /** Cuánto se mira hacia atrás para saber qué escuchas a cada hora. */
    private const val DIAS_HORA = 90L
    /** ±horas que cuentan como "a esta hora". */
    private const val VENTANA_HORA = 2

    fun <T> elegir(
        canciones: List<T>,
        /** Cómo sacar el id y el artista de cada canción ([com.sweetcode.viby.model.Song] en la app). */
        idDe: (T) -> String,
        artistaDe: (T) -> String,
        historial: List<Escucha>,
        favoritos: Set<String>,
        saltos: Map<String, Int>,
        /** Ids que ya van en la cola (o acaban de sonar): no se repiten. */
        excluir: Set<String>,
        ahora: Long,
        zona: ZoneId,
        cuantas: Int,
        rnd: Random = Random.Default,
    ): List<T> {
        if (canciones.isEmpty() || cuantas <= 0) return emptyList()
        val hora = Instant.ofEpochMilli(ahora).atZone(zona).hour
        val desdeHora = ahora - DIAS_HORA * 24 * 3_600_000L
        val descanso = ahora - HORAS_DESCANSO * 3_600_000L

        val veces = HashMap<String, Int>()
        val vecesHora = HashMap<String, Int>()
        val recientes = HashSet<String>()
        for (e in historial) {
            veces.merge(e.id, 1, Int::plus)
            if (e.inicio >= desdeHora && cerca(Instant.ofEpochMilli(e.inicio).atZone(zona).hour, hora)) {
                vecesHora.merge(e.id, 1, Int::plus)
            }
            if (e.inicio >= descanso) recientes += e.id
        }

        // Si la biblioteca es chica, el descanso se relaja antes que quedarse sin música.
        var candidatas = canciones.filter { idDe(it) !in excluir && idDe(it) !in recientes }
        if (candidatas.size < cuantas) candidatas = canciones.filter { idDe(it) !in excluir }
        if (candidatas.size < cuantas) candidatas = canciones

        val pesos = candidatas.associateWith { peso(idDe(it), favoritos, veces, vecesHora, saltos) }
            .toMutableMap()
        val salida = ArrayList<T>(cuantas)
        while (salida.size < cuantas && pesos.isNotEmpty()) {
            val ultimos = salida.takeLast(2).map { ArtistNames.clave(artistaDe(it)) }
            // Primero sin repetir artista; si no queda otra, como sea.
            val opciones = pesos.filterKeys { ArtistNames.clave(artistaDe(it)) !in ultimos }.ifEmpty { pesos }
            val elegida = sortear(opciones, rnd)
            salida += elegida
            pesos.remove(elegida)
        }
        return salida
    }

    internal fun peso(
        id: String,
        favoritos: Set<String>,
        veces: Map<String, Int>,
        vecesHora: Map<String, Int>,
        saltos: Map<String, Int>,
    ): Double {
        val n = veces[id] ?: 0
        var w = 1.0
        if (id in favoritos) w += 1.5
        w += 0.6 * ln(1.0 + n)
        w += 1.0 * ln(1.0 + (vecesHora[id] ?: 0))
        if (n == 0) w += 0.5
        val s = min(saltos[id] ?: 0, 6)
        return w * 0.55.pow(s)
    }

    private fun cerca(a: Int, b: Int): Boolean {
        val d = kotlin.math.abs(a - b)
        return min(d, 24 - d) <= VENTANA_HORA
    }

    private fun <T> sortear(pesos: Map<T, Double>, rnd: Random): T {
        val total = pesos.values.sum()
        var r = rnd.nextDouble() * total
        for ((s, w) in pesos) {
            r -= w
            if (r <= 0) return s
        }
        return pesos.keys.last()
    }
}
