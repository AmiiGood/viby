package com.sweetcode.viby.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ResumenTest {

    private val zona = ZoneId.of("America/Mexico_City")
    private val ahora = LocalDateTime.of(2026, 12, 9, 21, 0).atZone(zona).toInstant().toEpochMilli()

    private fun e(id: String, artista: String, diasAtras: Long, hora: Int, min: Long = 3) = Escucha(
        id = id, titulo = "Canción $id", artista = artista, album = "",
        inicio = LocalDateTime.of(2026, 12, 9, hora, 0).minusDays(diasAtras).atZone(zona).toInstant().toEpochMilli(),
        ms = min * 60_000,
    )

    private val historial = listOf(
        e("a", "Bad Bunny", 0, 20), e("a", "Bad Bunny", 0, 20), e("a", "Bad Bunny", 0, 21),
        e("b", "Bad Bunny feat. Drake", 1, 22), e("c", "Drake", 2, 9),
        e("d", "Café Tacvba", 3, 23), e("d", "Cafe Tacvba", 20, 23), e("x", "Viejito", 40, 12),
    )

    @Test
    fun semanaSoloCuentaLosUltimos7Dias() {
        val r = Resumen.calcular(historial, PeriodoResumen.SEMANA, ahora, zona)
        assertEquals(6, r.escuchas)
        assertEquals(18L, r.minutos)
        assertEquals("a", r.topCanciones.first().id)
        assertEquals(3, r.topCanciones.first().veces)
    }

    @Test
    fun colaboracionesCuentanParaLosDosYNombresSeUnifican() {
        val r = Resumen.calcular(historial, PeriodoResumen.SIEMPRE, ahora, zona)
        val porNombre = r.topArtistas.associateBy { it.nombre }
        assertEquals(4, porNombre.getValue("Bad Bunny").veces)
        assertEquals(2, porNombre.getValue("Drake").veces)
        // "Café Tacvba" y "Cafe Tacvba" son el mismo
        assertEquals(2, r.topArtistas.first { ArtistNames.clave(it.nombre) == "cafetacvba" }.veces)
    }

    @Test
    fun rachaHorasYObsesion() {
        val r = Resumen.calcular(historial, PeriodoResumen.SEMANA, ahora, zona)
        assertEquals(4, r.racha) // hoy, ayer, antier y hace 3 días
        assertEquals(20, r.horaPico)
        assertEquals("en la noche", r.momento)
        assertEquals("a", r.obsesion?.id)
        assertEquals(3, r.obsesion?.veces)
    }

    @Test
    fun sinNadaNoTruena() {
        val r = Resumen.calcular(emptyList(), PeriodoResumen.MES, ahora, zona)
        assertTrue(r.vacio)
        assertEquals(-1, r.horaPico)
        assertNull(r.obsesion)
        assertEquals(0, r.racha)
    }
}
