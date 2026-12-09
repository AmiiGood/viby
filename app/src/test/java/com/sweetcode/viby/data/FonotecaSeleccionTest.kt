package com.sweetcode.viby.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FonotecaSeleccionTest {

    private val hora = 3_600_000L
    private val ahora = 1_000 * hora
    private val clave = FonotecaSeleccion.clave("Tití Me Preguntó", "Bad Bunny")

    private fun a(
        archivo: String,
        tipo: TipoAudio = TipoAudio.PRESENTA,
        clave: String? = this.clave,
        franja: Franja? = null,
        radio: Boolean = false,
        usos: Int = 0,
        ultimo: Long = 0L,
    ) = AudioGuardado(archivo, "hola", tipo, clave, franja, radio, usos = usos, ultimo = ultimo)

    private fun elegir(todos: List<AudioGuardado>, tipo: TipoAudio = TipoAudio.PRESENTA, radio: Boolean = false) =
        FonotecaSeleccion.elegir(todos, tipo, clave, Franja.NOCHE, radio, ahora, descansoMs = 24 * hora)

    @Test
    fun laClaveIgnoraAcentosYMayusculas() {
        assertEquals(clave, FonotecaSeleccion.clave("titi me pregunto", "BAD BUNNY"))
    }

    @Test
    fun soloDeEsaCancionDeEsaHoraYSinRepetirPronto() {
        val todos = listOf(
            a("otra", clave = "otra|cancion"),
            a("manana", franja = Franja.MANANA),
            a("reciente", ultimo = ahora - hora),
            a("radio", radio = true),
            a("buena", franja = Franja.NOCHE, ultimo = ahora - 48 * hora),
        )
        assertEquals("buena", elegir(todos)?.archivo)
        assertNull(elegir(todos.filter { it.archivo != "buena" && it.archivo != "radio" }))
        // En la radio también vale la que dice «Radio Jinx».
        assertTrue(elegir(todos.filter { it.archivo == "radio" }, radio = true) != null)
    }

    @Test
    fun prefiereLaMenosUsada() {
        val todos = listOf(a("mucho", usos = 5), a("poco", usos = 1))
        assertEquals("poco", elegir(todos)?.archivo)
    }

    @Test
    fun lasSueltasSirvenParaCualquierCancion() {
        val todos = listOf(a("suelta", tipo = TipoAudio.GEN_ENTRE, clave = null))
        assertEquals("suelta", elegir(todos, tipo = TipoAudio.PRESENTA.respaldo)?.archivo)
    }

    @Test
    fun noGuardaFrasesQueNombranLaAnterior() {
        assertFalse(FonotecaSeleccion.reusable("¡Qué tal «Ella Baila Sola»! Ahora va otra", "Ella Baila Sola", "Eslabon Armado", "Peso Pluma"))
        assertFalse(FonotecaSeleccion.reusable("Eslabón Armado se lució. Va otra", "Ella Baila Sola", "Eslabon Armado", "Peso Pluma"))
        assertTrue(FonotecaSeleccion.reusable("Esa estuvo buenísima. Ahora: Lady Gaga", "Ella Baila Sola", "Eslabon Armado", "Lady Gaga"))
    }

    @Test
    fun quitaLasEtiquetasDeActuacion() {
        assertEquals("¡Hola! Aquí Jinx.", EtiquetasVoz.quitar("[excited] ¡Hola! [laughs] Aquí Jinx [whispers]."))
        assertTrue(EtiquetasVoz.tiene("[giggles] ya"))
        assertFalse(EtiquetasVoz.tiene("sin nada"))
    }
}
