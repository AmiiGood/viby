package com.sweetcode.viby.data

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/**
 * Qué tipo de oyente fuiste en el año. Los textos van sin género: no sabemos
 * quién escucha.
 */
enum class Personalidad(val emoji: String, val titulo: String, val descripcion: String) {
    MADRUGADA("🦉", "Criatura de la madrugada", "Entre la medianoche y las 6 de la mañana eres otra persona."),
    FIEL("💘", "Fan de hueso colorado", "Un solo artista se quedó con más de un tercio de tu año."),
    EN_LOOP("🔁", "En loop", "Cuando una canción te gusta, la gastas hasta el último segundo."),
    EXPLORADORA("🧭", "Alma exploradora", "Casi nunca repites: tu biblioteca es un mapa y tú no paras."),
    NOCTURNA("🌙", "Alma nocturna", "Cuando cae el sol, tú le subes al volumen."),
    MATUTINA("☀️", "Del amanecer", "Tu día empieza con música, antes que con café."),
    TODO_TERRENO("🎧", "Todo terreno", "De todo un poco, a cualquier hora. Sin reglas."),
}

/** Tu año con Jinx: lo que se cuenta en el Wrapped. */
data class WrappedAnual(
    val anio: Int,
    val escuchas: Int,
    val ms: Long,
    val cancionesDistintas: Int,
    val artistasDistintos: Int,
    val topCanciones: List<TopCancion>,
    val topArtistas: List<TopArtista>,
    /** Milisegundos escuchados en cada mes (enero primero). */
    val porMes: List<Long>,
    /** Milisegundos escuchados en cada hora del día (0..23). */
    val porHora: List<Long>,
    /** Con qué empezó el año (lo primero que quedó apuntado). */
    val primera: Escucha?,
    /** El primer día con algo apuntado: si es tarde en el año, se dice. */
    val desde: LocalDate?,
    val diasActivos: Int,
    /** La racha más larga de días seguidos con música, y cuándo empezó. */
    val rachaMax: Int,
    val rachaDesde: LocalDate?,
    /** La canción que más se repitió en un solo día (si fueron 3 o más). */
    val obsesion: TopCancion?,
    val obsesionDia: LocalDate?,
    val personalidad: Personalidad,
    /** Las más escuchadas del año (hasta 50), para sonarlas o guardarlas como lista. */
    val idsTop: List<String> = emptyList(),
) {
    val minutos: Long get() = ms / 60_000
    val horas: Long get() = ms / 3_600_000
    val vacio: Boolean get() = escuchas == 0

    /** El mes con más música, o null si no hubo nada. */
    val mesFavorito: Month?
        get() = porMes.indices.maxByOrNull { porMes[it] }?.takeIf { porMes[it] > 0 }?.let { Month.of(it + 1) }

    val horaPico: Int get() = porHora.indices.maxByOrNull { porHora[it] }?.takeIf { porHora[it] > 0 } ?: -1
}

object Wrapped {

    /** Con menos canciones el Wrapped no tiene mucho que contar. */
    const val MINIMO = 10

    /**
     * El año cuyo Wrapped toca enseñar en Inicio: en diciembre el que termina, y en
     * enero el que acaba de terminar. El resto del año, null.
     */
    fun temporada(hoy: LocalDate = LocalDate.now()): Int? = when (hoy.month) {
        Month.DECEMBER -> hoy.year
        Month.JANUARY -> hoy.year - 1
        else -> null
    }

    /** Años con algo apuntado, el más reciente primero. */
    fun aniosConDatos(todas: List<Escucha>, zona: ZoneId = ZoneId.systemDefault()): List<Int> =
        todas.map { Instant.ofEpochMilli(it.inicio).atZone(zona).year }.distinct().sortedDescending()

    fun calcular(todas: List<Escucha>, anio: Int, zona: ZoneId = ZoneId.systemDefault()): WrappedAnual {
        val lista = todas
            .filter { Instant.ofEpochMilli(it.inicio).atZone(zona).year == anio }
            .sortedBy { it.inicio }

        val canciones = Resumen.cancionesTop(lista)
        val (artistas, artistasDistintos) = Resumen.artistasTop(lista)

        val porMes = MutableList(12) { 0L }
        val porHora = MutableList(24) { 0L }
        val dias = sortedSetOf<LocalDate>()
        val porCancionYDia = HashMap<Pair<String, LocalDate>, Int>()
        for (e in lista) {
            val t = Instant.ofEpochMilli(e.inicio).atZone(zona)
            porMes[t.monthValue - 1] += e.ms
            porHora[t.hour] += e.ms
            dias += t.toLocalDate()
            val k = e.id to t.toLocalDate()
            porCancionYDia[k] = (porCancionYDia[k] ?: 0) + 1
        }

        // Racha más larga: recorre los días en orden y cuenta los consecutivos.
        var rachaMax = 0
        var rachaDesde: LocalDate? = null
        var actual = 0
        var inicioActual: LocalDate? = null
        var anterior: LocalDate? = null
        for (d in dias) {
            if (anterior != null && d == anterior.plusDays(1)) {
                actual++
            } else {
                actual = 1
                inicioActual = d
            }
            if (actual > rachaMax) {
                rachaMax = actual
                rachaDesde = inicioActual
            }
            anterior = d
        }

        val obsesionEntrada = porCancionYDia.entries.filter { it.value >= 3 }.maxByOrNull { it.value }
        val obsesion = obsesionEntrada?.let { (k, veces) -> canciones.first { it.id == k.first }.copy(veces = veces) }

        val ms = lista.sumOf { it.ms }
        return WrappedAnual(
            anio = anio,
            escuchas = lista.size,
            ms = ms,
            cancionesDistintas = canciones.size,
            artistasDistintos = artistasDistintos,
            topCanciones = canciones.take(10),
            topArtistas = artistas.take(10),
            porMes = porMes,
            porHora = porHora,
            primera = lista.firstOrNull(),
            desde = dias.firstOrNull(),
            diasActivos = dias.size,
            rachaMax = rachaMax,
            rachaDesde = rachaDesde,
            obsesion = obsesion,
            obsesionDia = obsesionEntrada?.key?.second,
            personalidad = personalidad(lista.size, ms, canciones.size, artistasDistintos, artistas.firstOrNull(), porHora),
            idsTop = canciones.take(50).map { it.id },
        )
    }

    /**
     * Elige la personalidad por orden: lo más llamativo gana. Los umbrales son a
     * ojo, pensados para que casi todos caigan en algo con gracia y no en el
     * "todo terreno" de consolación.
     */
    internal fun personalidad(
        escuchas: Int,
        ms: Long,
        distintas: Int,
        artistasDistintos: Int,
        top: TopArtista?,
        porHora: List<Long>,
    ): Personalidad {
        if (escuchas == 0 || ms <= 0) return Personalidad.TODO_TERRENO
        fun parte(horas: IntRange) = horas.sumOf { porHora[it] }.toDouble() / ms
        return when {
            parte(0..5) >= 0.25 -> Personalidad.MADRUGADA
            top != null && artistasDistintos >= 3 && top.ms.toDouble() / ms >= 0.33 -> Personalidad.FIEL
            escuchas.toDouble() / distintas >= 4 -> Personalidad.EN_LOOP
            escuchas >= 30 && distintas.toDouble() / escuchas >= 0.75 -> Personalidad.EXPLORADORA
            parte(19..23) >= 0.4 -> Personalidad.NOCTURNA
            parte(6..11) >= 0.4 -> Personalidad.MATUTINA
            else -> Personalidad.TODO_TERRENO
        }
    }
}
