package com.sweetcode.viby.escritorio

import com.sweetcode.viby.data.Escucha
import com.sweetcode.viby.data.FonotecaSeleccion
import com.sweetcode.viby.data.Franja
import com.sweetcode.viby.data.SeleccionRadio
import com.sweetcode.viby.data.TipoAudio
import com.sweetcode.viby.ia.ClaudeIA
import com.sweetcode.viby.playback.EscuchaJinx
import com.sweetcode.viby.playback.GuionJinx
import com.sweetcode.viby.playback.PistaJinx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

private fun Cancion.pista() = PistaJinx(titulo, artista)

/**
 * Qué dice Jinx y con qué voz, igual que en el teléfono: Claude escribe (con el
 * guion compartido), ElevenLabs pone la voz y todo lo nuevo se guarda para reusarlo.
 * Sin ElevenLabs, usa lo guardado y, al final, te lo escribe en pantalla.
 */
class JinxEscritorio(
    private val ajustes: Ajustes,
    private val eleven: ElevenLabs,
    private val fonoteca: FonotecaEscritorio,
    private val historial: HistorialEscritorio,
) {
    private val libreto = GuionJinx { p -> chisme(p) }

    private fun franja() = Franja.de(LocalTime.now().hour)
    private val hayClaude get() = ajustes.claveClaude.valor.isNotBlank()

    private fun chisme(p: PistaJinx): String? = runCatching {
        GuionJinx.chisme(
            p,
            historial.todo().map { EscuchaJinx(it.titulo, it.artista, it.inicio) },
            System.currentTimeMillis(),
        )
    }.getOrNull()

    private suspend fun claude(usuario: String, limite: Int): String? =
        if (!hayClaude) null else runCatching {
            GuionJinx.limpiar(ClaudeIA.texto(GuionJinx.SISTEMA, usuario), limite)
        }.onFailure { Avisos.poner(it.message) }.getOrNull()?.takeIf { it.isNotBlank() }

    suspend fun transicion(anterior: Cancion?, siguiente: Cancion, radio: Boolean): Locucion? {
        val a = anterior?.pista()
        val s = siguiente.pista()
        return locucion(
            TipoAudio.PRESENTA, FonotecaSeleccion.clave(s.titulo, s.artista), radio,
            reusable = { FonotecaSeleccion.reusable(it, a?.titulo, a?.artista, s.artista) },
        ) {
            val charla = GuionJinx.tocaCharla(radio)
            claude(
                libreto.usuarioEntre(a, s, radio, charla, franja()),
                if (charla) GuionJinx.LIMITE_CHARLA else GuionJinx.LIMITE_CORTA,
            ) ?: (if (radio && Random.nextInt(3) == 0) libreto.fraseEnlatadaRadio(s) else null)
                ?: libreto.fraseEnlatada(a, s)
        }
    }

    suspend fun ahora(actual: Cancion): Locucion? {
        val p = actual.pista()
        return locucion(TipoAudio.AHORA, FonotecaSeleccion.clave(p.titulo, p.artista), radio = false) {
            claude(libreto.usuarioAhora(p, false, franja()), GuionJinx.LIMITE_CORTA) ?: libreto.fraseEnlatadaAhora(p)
        }
    }

    suspend fun bienvenidaRadio(primera: Cancion): Locucion? {
        val p = primera.pista()
        return locucion(TipoAudio.INTRO, FonotecaSeleccion.clave(p.titulo, p.artista), radio = true) {
            claude(libreto.usuarioIntroRadio(p, franja()), GuionJinx.LIMITE_CHARLA) ?: libreto.introEnlatada(p)
        }
    }

    private suspend fun locucion(
        tipo: TipoAudio,
        clave: String,
        radio: Boolean,
        reusable: (String) -> Boolean = { true },
        guion: suspend () -> String,
    ): Locucion? = withContext(Dispatchers.IO) {
        val franja = franja()
        val elevenListo = eleven.configurada && !eleven.enPausa()
        val primeroGuardado = ajustes.ahorro.valor || !elevenListo
        fun guardado(): Locucion? {
            val (a, f) = fonoteca.elegir(tipo, clave, franja, radio, GuionJinx.DESCANSO_CANCION_MS)
                ?: fonoteca.elegir(tipo.respaldo, null, franja, radio, GuionJinx.DESCANSO_GENERICO_MS)
                ?: return null
            val t = limpio(a.guion)
            libreto.recordar(t)
            return Locucion(t, f)
        }
        if (primeroGuardado) guardado()?.let { return@withContext it }
        val texto = guion()
        libreto.recordar(texto)
        if (elevenListo) {
            val archivo = runCatching { eleven.sintetizar(texto) }.onFailure { Avisos.poner(it.message) }.getOrNull()
            if (archivo != null) {
                if (reusable(texto)) {
                    val conMomento = GuionJinx.MENCIONA_MOMENTO.containsMatchIn(texto)
                    fonoteca.guardar(
                        archivo, texto, tipo, clave,
                        franja = if (conMomento) franja else null,
                        radio = radio && "radio jinx" in texto.lowercase(),
                    )
                }
                return@withContext Locucion(limpio(texto), archivo)
            }
            if (!primeroGuardado) guardado()?.let { return@withContext it }
        }
        // Sin voz disponible: te lo dice por escrito.
        Locucion(limpio(texto), null)
    }

    /** Graba unas 20 frases sueltas de reserva. Devuelve cuántas guardó. */
    suspend fun grabarFrasesSueltas(progreso: (Int, Int) -> Unit): Int = withContext(Dispatchers.IO) {
        if (!eleven.configurada) error("Primero pon tu clave y tu voz de ElevenLabs.")
        eleven.reintentar()
        val frases = (if (hayClaude) runCatching {
            GuionJinx.leerFrasesSueltas(ClaudeIA.texto(GuionJinx.SISTEMA_SUELTAS, GuionJinx.USUARIO_SUELTAS))
        }.getOrNull() else null)?.takeIf { it.size >= 8 } ?: GuionJinx.FRASES_SUELTAS
        frases.forEachIndexed { i, (tipo, guion) ->
            progreso(i, frases.size)
            val archivo = eleven.sintetizar(guion)
            fonoteca.guardar(archivo, guion, tipo, null, null, radio = tipo == TipoAudio.GEN_INTRO)
        }
        progreso(frases.size, frases.size)
        frases.size
    }
}

/** Reproduce la voz de Jinx encima de la música, un poco más fuerte que la canción. */
object ReproductorVoz {
    @Volatile private var cortar = false

    /** Bloquea hasta que termina (o hasta [callar]). */
    fun decir(archivo: File, volumen: Float) {
        cortar = false
        val g = runCatching { Audio.abrir(archivo.path) }.getOrNull() ?: return
        val linea = Audio.abrirLinea()
        var buffer = ByteArray(0)
        try {
            while (!cortar) {
                val frame = g.grabSamples() ?: break
                val m = frame.samples?.firstOrNull() as? java.nio.ShortBuffer ?: continue
                val n = m.remaining()
                if (buffer.size < n * 2) buffer = ByteArray(n * 2)
                // La voz de ElevenLabs sale más bajita que una canción masterizada: +6 dB.
                Audio.aplicar(m, buffer, volumen, volumen, refuerzo = REFUERZO)
                if (linea != null) linea.write(buffer, 0, n * 2) else Thread.sleep(Audio.msDe(n * 2))
            }
            if (!cortar) linea?.drain()
        } finally {
            runCatching { linea?.close() }
            runCatching { g.stop(); g.release() }
        }
    }

    fun callar() { cortar = true }

    private const val REFUERZO = 2f
}

/**
 * Jinx entre canciones: prepara la frase mientras suena la canción anterior y la
 * dice encima del inicio de la que sigue, con la música bajita.
 */
class Locutora(
    private val ajustes: Ajustes,
    private val reproductor: Reproductor,
    private val jinx: JinxEscritorio,
    private val radio: () -> Boolean,
    private val alcance: CoroutineScope,
) : OyenteReproductor {

    private val _diciendo = MutableStateFlow<String?>(null)
    /** El subtítulo de lo que está diciendo (o «…» mientras lo prepara). */
    val diciendo: StateFlow<String?> = _diciendo.asStateFlow()

    private var contador = 0
    private var preparada: Pair<String, Job>? = null
    @Volatile private var listo: Locucion? = null
    private var hablando: Job? = null

    private fun activa() = ajustes.jinx.valor || radio()
    private fun cada() = if (radio()) CADA_EN_RADIO else ajustes.jinxCada.valor.coerceAtLeast(1)

    @Synchronized
    override fun alCambiar(anterior: Cancion?, msAnterior: Long, nueva: Cancion?, motivo: Motivo) {
        callar()
        if (nueva == null || !activa()) return
        contador++
        val p = preparada
        val toca = contador % cada() == 0 && anterior != null && motivo != Motivo.ELEGIDA
        if (toca && p != null && p.first == nueva.id) {
            val anteriorPreparada = p.second
            hablando = alcance.launch {
                anteriorPreparada.join()
                val loc = listo ?: return@launch
                // Si ya va muy avanzada la canción, la frase llega tarde.
                if (reproductor.actual.value?.id != nueva.id || reproductor.posicion.value > INTRO_MAX_MS) return@launch
                decir(loc)
            }
        }
        preparada = null
        listo = null
        prepararSiguiente()
    }

    /** Deja lista la frase para el próximo cambio, si ese cambio le toca hablar. */
    private fun prepararSiguiente() {
        val actual = reproductor.actual.value ?: return
        val sig = reproductor.siguienteEnCola() ?: return
        if ((contador + 1) % cada() != 0) return
        val job = alcance.launch {
            delay(1500)
            listo = runCatching { jinx.transicion(actual, sig, radio()) }.getOrNull()
        }
        preparada = sig.id to job
    }

    /** Jinx a petición: comenta lo que suena ahora. */
    fun hablarAhora() {
        val actual = reproductor.actual.value ?: return
        if (hablando?.isActive == true) return
        hablando = alcance.launch {
            _diciendo.value = PENSANDO
            val loc = runCatching { jinx.ahora(actual) }.getOrNull()
            if (loc == null) {
                _diciendo.value = null
                Avisos.poner("Jinx no pudo hablar: revisa tus claves en Ajustes.")
                return@launch
            }
            decir(loc)
        }
    }

    /** La bienvenida de Radio Jinx encima de su primera canción. */
    @Synchronized
    fun bienvenida(primera: Cancion) {
        hablando?.cancel()
        hablando = alcance.launch {
            val loc = runCatching { jinx.bienvenidaRadio(primera) }.getOrNull() ?: return@launch
            if (reproductor.actual.value?.id != primera.id || reproductor.posicion.value > INTRO_MAX_MS) return@launch
            decir(loc)
        }
        contador = 0
        preparada = null
        prepararSiguiente()
    }

    private suspend fun decir(loc: Locucion) {
        _diciendo.value = loc.texto
        try {
            val archivo = loc.archivo
            if (archivo == null) {
                // Solo subtítulo: el tiempo de leerlo con calma.
                delay((loc.texto.length * 70L).coerceIn(3_500L, 9_000L))
                return
            }
            reproductor.atenuacion = VOLUMEN_DEBAJO
            delay(250)
            withContext(Dispatchers.IO) {
                ReproductorVoz.decir(archivo, ajustes.volumen.valor.toFloat().coerceAtLeast(0.35f))
            }
        } finally {
            reproductor.atenuacion = 1f
            _diciendo.value = null
        }
    }

    fun callar() {
        ReproductorVoz.callar()
        hablando?.cancel()
        hablando = null
        reproductor.atenuacion = 1f
        _diciendo.value = null
    }

    private companion object {
        const val PENSANDO = "…"
        const val VOLUMEN_DEBAJO = 0.12f
        const val INTRO_MAX_MS = 35_000L
        const val CADA_EN_RADIO = 2
    }
}

/**
 * Radio Jinx: una estación sin fin con tu música. Elige según la hora, lo que más
 * escuchas, tus favoritas y lo que te saltas (la misma lógica que el teléfono).
 */
class RadioEscritorio(
    private val biblioteca: Biblioteca,
    private val reproductor: Reproductor,
    private val historial: HistorialEscritorio,
    private val favoritas: ConjuntoGuardado,
    private val saltos: SaltosEscritorio,
) : OyenteReproductor {

    private val _activa = MutableStateFlow(false)
    val activa: StateFlow<Boolean> = _activa.asStateFlow()

    var locutora: Locutora? = null

    private fun lote(excluir: Set<String>): List<Cancion> = SeleccionRadio.elegir(
        canciones = biblioteca.canciones.value,
        idDe = { it.id },
        artistaDe = { it.artista },
        historial = historial.todo(),
        favoritos = favoritas.flujo.value,
        saltos = saltos.todos(),
        excluir = excluir,
        ahora = System.currentTimeMillis(),
        zona = ZoneId.systemDefault(),
        cuantas = LOTE,
    )

    fun iniciar() {
        val primeras = lote(emptySet())
        if (primeras.isEmpty()) return
        _activa.value = true
        reproductor.reproducir(primeras, 0, mezclar = false)
        locutora?.bienvenida(primeras.first())
    }

    fun apagar() { _activa.value = false }

    override fun alCambiar(anterior: Cancion?, msAnterior: Long, nueva: Cancion?, motivo: Motivo) {
        if (!_activa.value || nueva == null) return
        if (reproductor.cuantasFaltan() < 3) {
            reproductor.agregar(lote(reproductor.cola.value.mapTo(HashSet()) { it.id }))
        }
        reproductor.recortarAtras(MAX_ATRAS)
    }

    private companion object {
        const val LOTE = 8
        const val MAX_ATRAS = 20
    }
}

/** Apunta lo que escuchas (para Radio Jinx y el chisme de Jinx) y lo que te saltas. */
class AnotadorEscuchas(
    private val historial: HistorialEscritorio,
    private val saltos: SaltosEscritorio,
) : OyenteReproductor {
    override fun alCambiar(anterior: Cancion?, msAnterior: Long, nueva: Cancion?, motivo: Motivo) {
        val c = anterior ?: return
        val mitad = c.duracionMs > 0 && msAnterior >= c.duracionMs / 2
        if (msAnterior >= 30_000 || mitad) {
            historial.anotar(
                Escucha(c.id, c.titulo, c.artista, c.album, System.currentTimeMillis() - msAnterior, msAnterior, c.duracionMs),
            )
        }
        when {
            motivo == Motivo.SALTO && msAnterior < 30_000 -> saltos.sumar(c.id, 1)
            motivo == Motivo.AUTO -> saltos.sumar(c.id, -1)
        }
    }
}
