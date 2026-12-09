package com.sweetcode.viby.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** De cuánto tiempo es el resumen. */
enum class PeriodoResumen(val etiqueta: String, val titulo: String, val dias: Long?) {
    SEMANA("Semana", "Tu semana con Jinx", 7),
    MES("Mes", "Tu mes con Jinx", 30),
    SIEMPRE("Siempre", "Tú y Jinx, desde siempre", null),
}

data class TopCancion(val id: String, val titulo: String, val artista: String, val veces: Int, val ms: Long)
data class TopArtista(val nombre: String, val veces: Int, val ms: Long)

/** Lo que se cuenta en «Tu semana con Jinx». */
data class ResumenEscucha(
    val periodo: PeriodoResumen,
    val escuchas: Int,
    val ms: Long,
    val cancionesDistintas: Int,
    val artistasDistintos: Int,
    val topCanciones: List<TopCancion>,
    val topArtistas: List<TopArtista>,
    /** Milisegundos escuchados en cada hora del día (0..23). */
    val porHora: List<Long>,
    /** Milisegundos escuchados por día de la semana (lunes primero). */
    val porDia: List<Long>,
    /** Días distintos con música. */
    val diasActivos: Int,
    /** Días seguidos con música hasta hoy (o hasta ayer, si hoy aún no suena nada). */
    val racha: Int,
    /** La canción que más se repitió en un solo día, si alguna se repitió. */
    val obsesion: TopCancion?,
) {
    val minutos: Long get() = ms / 60_000
    val vacio: Boolean get() = escuchas == 0

    /** La hora en la que más se escucha, o -1. */
    val horaPico: Int get() = porHora.indices.maxByOrNull { porHora[it] }?.takeIf { porHora[it] > 0 } ?: -1

    val diaFavorito: DayOfWeek?
        get() = porDia.indices.maxByOrNull { porDia[it] }?.takeIf { porDia[it] > 0 }?.let { DayOfWeek.of(it + 1) }

    /** Cómo se llama ese rato del día, para decirlo bonito. */
    val momento: String?
        get() = when (horaPico) {
            -1 -> null
            in 0..5 -> "de madrugada"
            in 6..11 -> "en la mañana"
            in 12..18 -> "en la tarde"
            else -> "en la noche"
        }
}

object Resumen {

    fun calcular(
        todas: List<Escucha>,
        periodo: PeriodoResumen,
        ahora: Long = System.currentTimeMillis(),
        zona: ZoneId = ZoneId.systemDefault(),
    ): ResumenEscucha {
        val desde = periodo.dias?.let { ahora - it * 24 * 60 * 60_000 } ?: Long.MIN_VALUE
        val lista = todas.filter { it.inicio in desde..ahora }

        val porCancion = cancionesTop(lista)
        val (topArtistas, artistasDistintos) = artistasTop(lista)

        val porHora = MutableList(24) { 0L }
        val porDia = MutableList(7) { 0L }
        val dias = HashSet<LocalDate>()
        val porCancionYDia = HashMap<Pair<String, LocalDate>, Int>()
        for (e in lista) {
            val t = Instant.ofEpochMilli(e.inicio).atZone(zona)
            porHora[t.hour] += e.ms
            porDia[t.dayOfWeek.value - 1] += e.ms
            dias += t.toLocalDate()
            val k = e.id to t.toLocalDate()
            porCancionYDia[k] = (porCancionYDia[k] ?: 0) + 1
        }

        val hoy = Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate()
        var dia = if (hoy in dias) hoy else hoy.minusDays(1)
        var racha = 0
        while (dia in dias) {
            racha++
            dia = dia.minusDays(1)
        }

        val obsesion = porCancionYDia.entries.filter { it.value >= 3 }.maxByOrNull { it.value }?.let { (k, veces) ->
            porCancion.first { it.id == k.first }.copy(veces = veces)
        }

        return ResumenEscucha(
            periodo = periodo,
            escuchas = lista.size,
            ms = lista.sumOf { it.ms },
            cancionesDistintas = porCancion.size,
            artistasDistintos = artistasDistintos,
            topCanciones = porCancion.take(5),
            topArtistas = topArtistas.take(5),
            porHora = porHora,
            porDia = porDia,
            diasActivos = dias.size,
            racha = racha,
            obsesion = obsesion,
        )
    }

    /** Canciones por id (es el archivo): la más repetida primero; en empate, la que más sonó. */
    internal fun cancionesTop(lista: List<Escucha>): List<TopCancion> =
        lista.groupBy { it.id }.map { (id, es) ->
            val e = es.last()
            TopCancion(id, e.titulo, e.artista, es.size, es.sumOf { it.ms })
        }.sortedWith(compareByDescending<TopCancion> { it.veces }.thenByDescending { it.ms })

    /**
     * Artistas por tiempo escuchado, y cuántos distintos hubo. Las colaboraciones
     * cuentan para cada uno, con los nombres unificados.
     */
    internal fun artistasTop(lista: List<Escucha>): Pair<List<TopArtista>, Int> {
        val conocidos = ArtistNames.conocidos(lista.map { it.artista })
        val acumulado = HashMap<String, Triple<MutableList<String>, Int, Long>>()
        for (e in lista) {
            val nombres = ArtistNames.separar(e.artista, conocidos).ifEmpty { listOf(e.artista) }
            for (n in nombres.filter { it.isNotBlank() }) {
                val k = ArtistNames.clave(n).ifEmpty { n }
                val (variantes, veces, ms) = acumulado[k] ?: Triple(mutableListOf(), 0, 0L)
                variantes += n
                acumulado[k] = Triple(variantes, veces + 1, ms + e.ms)
            }
        }
        val top = acumulado.values.map { (variantes, veces, ms) ->
            val nombre = variantes.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
            TopArtista(nombre, veces, ms)
        }.sortedWith(compareByDescending<TopArtista> { it.ms }.thenByDescending { it.veces })
        return top to acumulado.size
    }
}
