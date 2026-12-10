package com.sweetcode.viby.escritorio

import com.sweetcode.viby.ia.ClaudeIA
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Todo lo de la app, conectado una sola vez al arrancar. */
class App {
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val ajustes = Ajustes()
    val biblioteca = Biblioteca(ajustes)
    val reproductor = Reproductor(ajustes)
    val favoritas = ConjuntoGuardado(Rutas.archivo("favoritas.json"))
    val historial = HistorialEscritorio()
    val saltos = SaltosEscritorio()
    val eleven = ElevenLabs(ajustes)
    val fonoteca = FonotecaEscritorio(ajustes)
    val jinx = JinxEscritorio(ajustes, eleven, fonoteca, historial)
    val radio = RadioEscritorio(biblioteca, reproductor, historial, favoritas, saltos)
    val locutora = Locutora(ajustes, reproductor, jinx, { radio.activa.value }, alcance)

    init {
        ClaudeIA.claveDe = { ajustes.claveClaude.valor }
        radio.locutora = locutora
        // El orden importa: la radio alarga la cola antes de que Jinx mire qué sigue.
        reproductor.escuchar(AnotadorEscuchas(historial, saltos))
        reproductor.escuchar(radio)
        reproductor.escuchar(locutora)
        biblioteca.cargarCache()
        alcance.launch {
            fonoteca.traerDelTelefono()
            // Al abrir, se revisa la carpeta por si agregaste canciones.
            if (ajustes.carpeta.valor.isNotBlank()) biblioteca.escanear()
        }
    }

    /** Tocar algo que elegiste: apaga la radio. */
    fun tocar(lista: List<Cancion>, desde: Int, mezclar: Boolean = ajustes.aleatorio.valor) {
        radio.apagar()
        reproductor.reproducir(lista, desde, mezclar)
    }

    fun elegirCarpeta(ruta: String) {
        ajustes.carpeta.poner(ruta)
        alcance.launch {
            biblioteca.escanear()
            fonoteca.traerDelTelefono()
        }
    }

    /** Jinx dice una frase de prueba (sin tocar la música). */
    suspend fun probarVoz(): String? {
        eleven.reintentar()
        val falsa = Cancion("prueba", "", "tu canción favorita", "quien tú quieras", "", 0)
        val loc = jinx.transicion(null, falsa, radio = false) ?: return null
        loc.archivo?.let { kotlinx.coroutines.withContext(Dispatchers.IO) { ReproductorVoz.decir(it, 0.9f) } }
        return loc.texto
    }

    fun cerrar() {
        locutora.callar()
        reproductor.detener()
    }
}
