package com.sweetcode.viby.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId

class WrappedTest {

    private val zona = ZoneId.of("America/Mexico_City")

    private fun e(id: String, artista: String, mes: Int, dia: Int, hora: Int, anio: Int = 2026, min: Long = 3) = Escucha(
        id = id, titulo = "Canción $id", artista = artista, album = "",
        inicio = LocalDateTime.of(anio, mes, dia, hora, 0).atZone(zona).toInstant().toEpochMilli(),
        ms = min * 60_000,
    )

    private val historial = listOf(
        // El año pasado no cuenta.
        e("viejo", "Viejito", 12, 31, 23, anio = 2025),
        // Racha de 3 días en octubre, y otra de 4 en noviembre (la más larga).
        e("a", "Bad Bunny", 10, 10, 20), e("b", "Drake", 10, 11, 21), e("a", "Bad Bunny", 10, 12, 22),
        e("a", "Bad Bunny", 11, 3, 20), e("a", "Bad Bunny", 11, 3, 20), e("a", "Bad Bunny", 11, 3, 21),
        e("c", "Bad Bunny feat. Drake", 11, 4, 22), e("d", "Café Tacvba", 11, 5, 23),
        e("d", "Cafe Tacvba", 11, 6, 9),
    )

    @Test
    fun soloCuentaElAnioPedido() {
        val w = Wrapped.calcular(historial, 2026, zona)
        assertEquals(9, w.escuchas)
        assertEquals(27L, w.minutos)
        assertEquals("a", w.primera?.id)
        assertEquals(LocalDate.of(2026, 10, 10), w.desde)
        assertEquals(listOf(2026, 2025), Wrapped.aniosConDatos(historial, zona))
    }

    @Test
    fun topsMesRachaYObsesion() {
        val w = Wrapped.calcular(historial, 2026, zona)
        assertEquals("a", w.topCanciones.first().id)
        assertEquals(5, w.topCanciones.first().veces)
        assertEquals("Bad Bunny", w.topArtistas.first().nombre)
        assertEquals(Month.NOVEMBER, w.mesFavorito)
        assertEquals(4, w.rachaMax)
        assertEquals(LocalDate.of(2026, 11, 3), w.rachaDesde)
        assertEquals("a", w.obsesion?.id)
        assertEquals(3, w.obsesion?.veces)
        assertEquals(LocalDate.of(2026, 11, 3), w.obsesionDia)
        assertEquals(7, w.diasActivos)
    }

    @Test
    fun anioSinNadaEsSeguro() {
        val w = Wrapped.calcular(historial, 2024, zona)
        assertTrue(w.vacio)
        assertNull(w.mesFavorito)
        assertNull(w.primera)
        assertEquals(0, w.rachaMax)
        assertEquals(Personalidad.TODO_TERRENO, w.personalidad)
    }

    @Test
    fun personalidades() {
        val noche = List(24) { if (it in 19..23) 10L else 0L }
        val madrugada = List(24) { if (it in 1..3) 10L else 1L }
        val top = TopArtista("X", 10, 50)
        // Mucha madrugada gana a todo.
        assertEquals(Personalidad.MADRUGADA, Wrapped.personalidad(40, madrugada.sum(), 39, 10, top, madrugada))
        // Un artista con más de un tercio.
        assertEquals(Personalidad.FIEL, Wrapped.personalidad(40, 50, 30, 5, TopArtista("X", 10, 30), noche))
        // Repite mucho.
        assertEquals(Personalidad.EN_LOOP, Wrapped.personalidad(40, 50, 8, 5, TopArtista("X", 10, 5), noche))
        // Casi no repite.
        assertEquals(Personalidad.EXPLORADORA, Wrapped.personalidad(40, 50, 38, 20, TopArtista("X", 10, 5), noche))
        // Nada de lo anterior, pero de noche.
        assertEquals(Personalidad.NOCTURNA, Wrapped.personalidad(40, 50, 20, 20, TopArtista("X", 10, 5), noche))
    }

    @Test
    fun temporada() {
        assertEquals(2026, Wrapped.temporada(LocalDate.of(2026, 12, 9)))
        assertEquals(2026, Wrapped.temporada(LocalDate.of(2027, 1, 20)))
        assertNull(Wrapped.temporada(LocalDate.of(2027, 2, 1)))
    }
}
