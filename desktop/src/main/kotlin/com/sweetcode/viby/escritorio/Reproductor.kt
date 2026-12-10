package com.sweetcode.viby.escritorio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

/** Por qué cambió la canción. */
enum class Motivo {
    /** Terminó sola. */
    AUTO,
    /** Le diste a siguiente. */
    SALTO,
    /** Elegiste otra (en la lista, anterior, etc.). */
    ELEGIDA,
}

/** Avisos de cambio de canción: Jinx, el historial y Radio Jinx los escuchan. */
fun interface OyenteReproductor {
    fun alCambiar(anterior: Cancion?, msAnterior: Long, nueva: Cancion?, motivo: Motivo)
}

/** La cola y la reproducción. */
class Reproductor(private val ajustes: Ajustes) {

    private val _cola = MutableStateFlow<List<Cancion>>(emptyList())
    val cola: StateFlow<List<Cancion>> = _cola.asStateFlow()
    private val _indice = MutableStateFlow(-1)
    val indice: StateFlow<Int> = _indice.asStateFlow()
    private val _actual = MutableStateFlow<Cancion?>(null)
    val actual: StateFlow<Cancion?> = _actual.asStateFlow()
    private val _sonando = MutableStateFlow(false)
    val sonando: StateFlow<Boolean> = _sonando.asStateFlow()
    private val _posicion = MutableStateFlow(0L)
    val posicion: StateFlow<Long> = _posicion.asStateFlow()
    private val _duracion = MutableStateFlow(0L)
    val duracion: StateFlow<Long> = _duracion.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Orden original de la cola, para volver a él al quitar el aleatorio. */
    private var original: List<Cancion> = emptyList()

    private val oyentes = mutableListOf<OyenteReproductor>()
    fun escuchar(o: OyenteReproductor) { synchronized(oyentes) { oyentes += o } }

    private val generacion = AtomicInteger(0)
    @Volatile private var pausado = false

    /** Cuánto se baja la música (1 = nada; menos mientras habla Jinx). */
    @Volatile var atenuacion = 1f

    // ------------------------------------------------------------ cola

    /** Toca [lista] empezando por [desde]. */
    fun reproducir(lista: List<Cancion>, desde: Int = 0, mezclar: Boolean = ajustes.aleatorio.valor) {
        if (lista.isEmpty()) return
        original = lista
        val primera = lista[desde.coerceIn(lista.indices)]
        val cola = if (mezclar) listOf(primera) + (lista - primera).shuffled() else lista
        _cola.value = cola
        irA(if (mezclar) 0 else desde.coerceIn(lista.indices), Motivo.ELEGIDA)
    }

    /** Agrega al final (Radio Jinx va así, de lote en lote). */
    fun agregar(lista: List<Cancion>) {
        if (lista.isEmpty()) return
        original = original + lista
        _cola.value = _cola.value + lista
    }

    /** Recorta lo ya escuchado para que la cola no crezca sin fin. */
    fun recortarAtras(maximo: Int) {
        val i = _indice.value
        if (i <= maximo) return
        val quitar = i - maximo
        _cola.value = _cola.value.drop(quitar)
        _indice.value = i - quitar
    }

    fun siguienteEnCola(): Cancion? = _cola.value.getOrNull(_indice.value + 1)
    fun cuantasFaltan(): Int = (_cola.value.size - 1 - _indice.value).coerceAtLeast(0)

    fun ponerAleatorio(si: Boolean) {
        ajustes.aleatorio.poner(si)
        val i = _indice.value
        val actual = _actual.value ?: return
        val hechas = _cola.value.take(i + 1)
        val resto = if (si) (_cola.value.drop(i + 1)).shuffled()
        else original.drop(original.indexOf(actual) + 1).filter { it !in hechas }
        _cola.value = hechas + resto
    }

    fun ciclarRepetir() = ajustes.repetir.poner((ajustes.repetir.valor + 1) % 3)

    // ------------------------------------------------------------ controles

    fun alternar() {
        if (_actual.value == null) return
        if (_sonando.value) pausar() else continuar()
    }

    fun pausar() {
        pausado = true
        _sonando.value = false
    }

    fun continuar() {
        val c = _actual.value ?: return
        pausado = false
        _sonando.value = true
        // Si el hilo ya terminó (fin de la cola), vuelve a empezar la canción.
        if (!hiloVivo) tocar(c, _posicion.value.takeIf { it < _duracion.value - 1000 } ?: 0L)
    }

    fun siguiente() {
        val i = _indice.value + 1
        when {
            i < _cola.value.size -> irA(i, Motivo.SALTO)
            ajustes.repetir.valor == 1 && _cola.value.isNotEmpty() -> irA(0, Motivo.SALTO)
        }
    }

    fun anterior() {
        // Como en todos lados: pasados unos segundos, anterior reinicia la canción.
        if (_posicion.value > 4000 || _indice.value <= 0) buscar(0) else irA(_indice.value - 1, Motivo.ELEGIDA)
    }

    fun irA(i: Int, motivo: Motivo) {
        val cancion = _cola.value.getOrNull(i) ?: return
        val anterior = _actual.value
        val msAnterior = _posicion.value
        _indice.value = i
        _actual.value = cancion
        _posicion.value = 0
        _duracion.value = cancion.duracionMs
        pausado = false
        _sonando.value = true
        tocar(cancion, 0)
        avisar(anterior, msAnterior, cancion, motivo)
    }

    fun buscar(ms: Long) {
        val c = _actual.value ?: return
        _posicion.value = ms
        tocar(c, ms)
    }

    fun detener() {
        generacion.incrementAndGet()
        _sonando.value = false
    }

    private fun avisar(anterior: Cancion?, ms: Long, nueva: Cancion?, motivo: Motivo) {
        val lista = synchronized(oyentes) { oyentes.toList() }
        lista.forEach { runCatching { it.alCambiar(anterior, ms, nueva, motivo) } }
    }

    // ------------------------------------------------------------ audio

    @Volatile private var hiloVivo = false

    private fun tocar(c: Cancion, desdeMs: Long) {
        val gen = generacion.incrementAndGet()
        Thread({ sonar(c, desdeMs, gen) }, "jinx-musica").apply { isDaemon = true }.start()
    }

    private fun vigente(gen: Int) = generacion.get() == gen

    private fun sonar(c: Cancion, desdeMs: Long, gen: Int) {
        hiloVivo = true
        var terminoSola = false
        val grabber = runCatching { Audio.abrir(c.ruta, desdeMs) }.getOrElse {
            _error.value = "No se pudo abrir «${c.titulo}»."
            hiloVivo = false
            if (vigente(gen)) siguienteTrasError(gen)
            return
        }
        _error.value = null
        val linea = Audio.abrirLinea()
        var ganancia = 0f
        var buffer = ByteArray(0)
        try {
            grabber.lengthInTime.takeIf { it > 0 }?.let { _duracion.value = it / 1000 }
            var ultimoAviso = 0L
            while (vigente(gen)) {
                if (pausado) {
                    linea?.stop()
                    while (pausado && vigente(gen)) Thread.sleep(30)
                    linea?.start()
                    continue
                }
                val frame = grabber.grabSamples()
                if (frame == null) {
                    terminoSola = true
                    break
                }
                val muestras = frame.samples?.firstOrNull() as? java.nio.ShortBuffer ?: continue
                val n = muestras.remaining()
                if (buffer.size < n * 2) buffer = ByteArray(n * 2)
                val objetivo = (ajustes.volumen.valor.toFloat() * atenuacion).coerceIn(0f, 1f)
                ganancia = Audio.aplicar(muestras, buffer, ganancia, objetivo)
                if (linea != null) linea.write(buffer, 0, n * 2) else Thread.sleep(Audio.msDe(n * 2))
                val ms = frame.timestamp / 1000
                if (ms - ultimoAviso >= 200 || ms < ultimoAviso) {
                    ultimoAviso = ms
                    if (vigente(gen)) _posicion.value = ms
                }
            }
            if (terminoSola && vigente(gen)) linea?.drain()
        } catch (e: Exception) {
            if (vigente(gen)) _error.value = "Se cortó «${c.titulo}»."
        } finally {
            runCatching { linea?.close() }
            runCatching { grabber.stop(); grabber.release() }
            hiloVivo = false
        }
        if (terminoSola && vigente(gen)) alTerminar(gen)
    }

    private fun alTerminar(gen: Int) {
        if (!vigente(gen)) return
        val i = _indice.value
        when {
            ajustes.repetir.valor == 2 -> _actual.value?.let { buscar(0) }
            i + 1 < _cola.value.size -> irA(i + 1, Motivo.AUTO)
            ajustes.repetir.valor == 1 && _cola.value.isNotEmpty() -> irA(0, Motivo.AUTO)
            else -> {
                _sonando.value = false
                _posicion.value = _duracion.value
            }
        }
    }

    private fun siguienteTrasError(gen: Int) {
        if (_indice.value + 1 < _cola.value.size && vigente(gen)) irA(_indice.value + 1, Motivo.AUTO)
        else _sonando.value = false
    }
}
