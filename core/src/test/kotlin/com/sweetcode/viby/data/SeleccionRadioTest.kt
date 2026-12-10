package com.sweetcode.viby.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class SeleccionRadioTest {

    private val zona = ZoneId.of("America/Mexico_City")
    private val ahora = LocalDateTime.of(2026, 12, 9, 21, 0).atZone(zona).toInstant().toEpochMilli()
    private val hora = 3_600_000L

    private data class C(val id: String, val artist: String)

    private fun s(id: String, artista: String) = C(id, artista)

    private fun e(id: String, haceHoras: Long) =
        Escucha(id, id, "", "", inicio = ahora - haceHoras * hora, ms = 180_000)

    private fun elegir(
        canciones: List<C>,
        historial: List<Escucha> = emptyList(),
        favoritos: Set<String> = emptySet(),
        saltos: Map<String, Int> = emptyMap(),
        excluir: Set<String> = emptySet(),
        cuantas: Int,
        semilla: Int = 1,
    ) = SeleccionRadio.elegir(canciones, { it.id }, { it.artist }, historial, favoritos, saltos, excluir, ahora, zona, cuantas, Random(semilla))

    @Test
    fun noRepiteLoQueAcabaDeSonarNiLoQueYaVaEnLaCola() {
        val canciones = (1..10).map { s("c$it", "Artista $it") }
        val r = elegir(canciones, historial = listOf(e("c1", 1)), excluir = setOf("c2"), cuantas = 8)
        assertEquals(8, r.size)
        assertFalse(r.any { it.id == "c1" || it.id == "c2" })
        assertEquals(8, r.map { it.id }.toSet().size)
    }

    @Test
    fun conPocaMusicaRelajaElDescanso() {
        val canciones = (1..3).map { s("c$it", "A$it") }
        val r = elegir(canciones, historial = canciones.map { e(it.id, 1) }, cuantas = 3)
        assertEquals(3, r.size)
    }

    @Test
    fun noJuntaDosDelMismoArtistaSiPuedeEvitarlo() {
        val canciones = (1..6).map { s("a$it", "Bad Bunny") } + (1..6).map { s("b$it", "Rosalía") } +
            (1..6).map { s("c$it", "Drake") }
        repeat(20) { semilla ->
            val r = elegir(canciones, cuantas = 12, semilla = semilla)
            r.zipWithNext().forEach { (x, y) -> assertTrue(x.artist != y.artist) }
        }
    }

    @Test
    fun loQueTeSaltasPesaMenosYLoFavoritoMas() {
        val base = SeleccionRadio.peso("x", emptySet(), mapOf("x" to 3), emptyMap(), emptyMap())
        val saltada = SeleccionRadio.peso("x", emptySet(), mapOf("x" to 3), emptyMap(), mapOf("x" to 3))
        val favorita = SeleccionRadio.peso("x", setOf("x"), mapOf("x" to 3), emptyMap(), emptyMap())
        val aEstaHora = SeleccionRadio.peso("x", emptySet(), mapOf("x" to 3), mapOf("x" to 3), emptyMap())
        assertTrue(saltada < base / 4)
        assertTrue(favorita > base)
        assertTrue(aEstaHora > base)
    }
}
