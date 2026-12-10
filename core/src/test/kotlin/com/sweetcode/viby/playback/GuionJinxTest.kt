package com.sweetcode.viby.playback

import com.sweetcode.viby.data.TipoAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuionJinxTest {

    private val dia = 24 * 60 * 60_000L
    private val ahora = 100 * dia

    private fun relleno(n: Int) = List(n) { EscuchaJinx("Otra $it", "Alguien", ahora - 30 * dia) }

    @Test
    fun `con poco historial no hay chisme`() {
        assertNull(GuionJinx.chisme(PistaJinx("A", "B"), relleno(10), ahora))
    }

    @Test
    fun `primera vez que suena`() {
        val c = GuionJinx.chisme(PistaJinx("Nueva", "Nadie"), relleno(40), ahora)
        assertTrue(c!!.contains("primera vez"))
    }

    @Test
    fun `repetida esta semana`() {
        val esta = List(5) { EscuchaJinx("Yellow", "Coldplay", ahora - it * 60_000L) }
        val c = GuionJinx.chisme(PistaJinx("yellow", "coldplay"), relleno(40) + esta, ahora)
        assertTrue(c!!.contains("esta semana"))
    }

    @Test
    fun `lee las frases sueltas con su tipo`() {
        val r = GuionJinx.leerFrasesSueltas("ENTRE: Hola\n- AHORA: «¿Me hablaste?»\nbasura\nINTRO:  \nINTRO: Radio Jinx")
        assertEquals(
            listOf(TipoAudio.GEN_ENTRE to "Hola", TipoAudio.GEN_AHORA to "¿Me hablaste?", TipoAudio.GEN_INTRO to "Radio Jinx"),
            r,
        )
    }

    @Test
    fun `sin susurros para los modelos que actuan y sin etiquetas para los demas`() {
        val t = "[whispers] Shhh. [laughs] Va."
        val v4 = GuionJinx.paraModelo(t, GuionJinx.MODELO_V4)
        assertFalse(v4.contains("whispers"))
        assertTrue(v4.contains("[laughs]"))
        assertFalse(GuionJinx.paraModelo(t, "eleven_multilingual_v2").contains("["))
    }

    @Test
    fun `no repite lo reciente mas alla de seis`() {
        val g = GuionJinx()
        repeat(8) { g.recordar("frase $it") }
        val r = g.recientesTexto()
        assertFalse(r.contains("frase 1\n"))
        assertTrue(r.contains("frase 7"))
    }
}
