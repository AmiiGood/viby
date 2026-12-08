package com.sweetcode.viby.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LetrasTest {

    @Test
    fun parseaTiemposYOrdena() {
        val l = Letras.parsearLrc(
            """
            [ar:Coldplay]
            [00:30.10] The lights go out
            [00:33.91] Tides that I tried
            [00:12.00][01:05.5] Coro
            [00:45.09]
            """.trimIndent()
        )
        assertEquals(listOf(12_000L, 30_100L, 33_910L, 45_090L, 65_500L), l.map { it.ms })
        assertEquals("Coro", l[0].texto)
        assertEquals("", l[3].texto)
    }

    @Test
    fun lineaEnLaPosicion() {
        val letra = Letra(Letras.parsearLrc("[00:10.00] a\n[00:20.00] b\n[00:30.00] c"), null, false)
        assertEquals(-1, letra.lineaEn(5_000))
        assertEquals(0, letra.lineaEn(10_000))
        assertEquals(1, letra.lineaEn(29_999))
        assertEquals(2, letra.lineaEn(99_000))
    }

    @Test
    fun limpiaTitulosSinRomperlos() {
        assertEquals("Clocks", Letras.limpiarTitulo("Clocks (Official Video)"))
        assertEquals("Tusa", Letras.limpiarTitulo("Tusa (feat. Nicki Minaj)"))
        assertEquals("Yellow", Letras.limpiarTitulo("Yellow (Remastered 2009)"))
        assertEquals("Soft Rock", Letras.limpiarTitulo("Soft Rock"))
        assertEquals("Thing (Shadow Remix)", Letras.limpiarTitulo("Thing (Shadow Remix)"))
        assertEquals("Bailando con lobos", Letras.limpiarTitulo("Bailando con lobos"))
    }
}
