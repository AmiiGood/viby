package com.sweetcode.viby.data

import com.sweetcode.viby.data.RemapeoCanciones.Ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemapeoCancionesTest {

    private val viejas = listOf(
        Ref("igual", "primary:Music/a.mp3", "a.mp3", "A", "X"),
        Ref("viejo-sd", "primary:Music/Rock/b.mp3", "Rock/b.mp3", "B", "Y"),
        Ref("otra-raiz", "primary:Musica/Pop/c.mp3", "Pop/c.mp3", "C", "Z"),
        Ref("por-nombre", null, null, "Canción Ñandú!", "Café Tacvba"),
        Ref("perdida", "primary:Music/nada.mp3", "nada.mp3", "Nada", "Nadie"),
    )

    @Test
    fun encuentraCadaCancionPorElMejorCamino() {
        val actuales = listOf(
            Ref("igual", "primary:Music/a.mp3", "a.mp3", "A", "X"),
            // Misma ruta, pero ahora en la tarjeta SD.
            Ref("nuevo-sd", "1A2B-3C4D:Music/Rock/b.mp3", "Rock/b.mp3", "B", "Y"),
            // Otra carpeta raíz: coincide la ruta dentro de la carpeta elegida.
            Ref("nuevo-c", "primary:Download/Pop/c.mp3", "Pop/c.mp3", "C", "Z"),
            Ref("nuevo-nombre", "primary:x/y.mp3", "y.mp3", "cancion nandu", "cafe tacvba"),
        )
        val m = RemapeoCanciones.mapa(viejas, actuales)
        assertEquals("igual", m["igual"])
        assertEquals("nuevo-sd", m["viejo-sd"])
        assertEquals("nuevo-c", m["otra-raiz"])
        assertEquals("nuevo-nombre", m["por-nombre"])
        assertNull(m["perdida"])
    }

    @Test
    fun sinBibliotecaNoInventaNada() {
        assertTrue(RemapeoCanciones.mapa(viejas, emptyList()).isEmpty())
    }

    @Test
    fun quitaElVolumen() {
        assertEquals("music/rock/b.mp3", RemapeoCanciones.sinVolumen("1A2B-3C4D:Music/Rock/b.mp3"))
        assertEquals("music/rock/b.mp3", RemapeoCanciones.sinVolumen("primary:Music/Rock/b.mp3"))
    }
}
