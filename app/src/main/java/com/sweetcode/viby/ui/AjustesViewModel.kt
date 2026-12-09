package com.sweetcode.viby.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Conectividad
import com.sweetcode.viby.data.CrossfadeAjuste
import com.sweetcode.viby.data.EstadoRed
import android.media.MediaPlayer
import com.sweetcode.viby.data.FrecuenciaJinx
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.ia.ClavesIA
import com.sweetcode.viby.playback.PistaJinx
import com.sweetcode.viby.playback.VozJinx
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Cara de UI del estado de conexión. La verdad vive en [Conectividad] (objeto de
 * proceso) para que también la lean el servicio de descargas y los repositorios;
 * este ViewModel solo la expone a las pantallas.
 *
 * - [red]: hay internet y si es por datos (medida) o WiFi.
 * - [soloConWifi]: ajuste del usuario; lo pesado (APIs, descargas) solo con WiFi.
 * - [redPesadaDisponible]: ¿puedo hacer cosas online ahora mismo?
 */
class AjustesViewModel(app: Application) : AndroidViewModel(app) {

    // Historial de escucha (para el futuro Jinx Wrapped): solo en el teléfono.
    private val historial = com.sweetcode.viby.data.Historial(app)
    private val _escuchadas = MutableStateFlow(0)
    val escuchadas: StateFlow<Int> = _escuchadas.asStateFlow()

    fun contarHistorial() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _escuchadas.value = historial.cuantas() }
    }

    fun borrarHistorial() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            historial.borrarTodo()
            _escuchadas.value = 0
        }
    }


    init { Conectividad.init(app) }

    val red: StateFlow<EstadoRed> = Conectividad.red

    val soloConWifi: StateFlow<Boolean> = Conectividad.soloWifi

    fun setSoloConWifi(valor: Boolean) = Conectividad.setSoloWifi(valor)

    /** Segundos de fundido entre canciones (0 = desactivado). */
    val crossfade: StateFlow<Int> = CrossfadeAjuste.segundos

    fun setCrossfade(segundos: Int) = CrossfadeAjuste.set(segundos)

    val crossfadeMax: Int get() = CrossfadeAjuste.MAX

    /** ¿Se pueden usar funciones online pesadas (APIs, descargas) ahora mismo? */
    val redPesadaDisponible: StateFlow<Boolean> =
        combine(red, soloConWifi) { r, soloWifi ->
            r.conectado && (!soloWifi || !r.medida)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Conectividad.puedeRedPesada())

    // ------------------------------------------------------------ Modo Jinx

    val jinxActivo: StateFlow<Boolean> = Jinx.activo
    fun setJinx(valor: Boolean) = Jinx.set(valor)

    val frecuenciaJinx: StateFlow<FrecuenciaJinx> = Jinx.frecuencia
    fun setFrecuenciaJinx(f: FrecuenciaJinx) = Jinx.setFrecuencia(f)

    /** Último problema con Claude o ElevenLabs (o null si todo bien). */
    val avisoJinx: StateFlow<String?> = Jinx.aviso

    private val voz by lazy { VozJinx(getApplication()) }
    private var reproductor: MediaPlayer? = null
    private var pruebaJob: Job? = null

    private val _probando = MutableStateFlow(false)
    val probandoVoz: StateFlow<Boolean> = _probando.asStateFlow()

    /** Con qué modelo de ElevenLabs habló Jinx la última vez. */
    val modeloVoz: StateFlow<String?> = com.sweetcode.viby.playback.ModeloVoz.usado

    /** Jinx dice una frase de prueba con la voz configurada. */
    fun probarVoz() {
        if (pruebaJob?.isActive == true) return
        pruebaJob = viewModelScope.launch {
            _probando.value = true
            try {
                voz.reintentarEleven()
                val texto = voz.frase(null, PistaJinx("tu canción favorita", "quien tú quieras"))
                val archivo = voz.sintetizar(texto) ?: run {
                    Jinx.avisar("El teléfono no tiene voz de texto a voz instalada.")
                    return@launch
                }
                reproductor?.release()
                reproductor = MediaPlayer().apply {
                    setDataSource(archivo.absolutePath)
                    setOnCompletionListener { _probando.value = false }
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                Jinx.avisar("No se pudo reproducir la prueba: ${e.message}")
                _probando.value = false
            } finally {
                if (reproductor?.isPlaying != true) _probando.value = false
            }
        }
    }

    // ------------------------------------------------------------ fonoteca

    /** Ahorrar créditos: primero los audios guardados de Jinx. */
    val ahorroJinx: StateFlow<Boolean> = Jinx.ahorro
    fun setAhorroJinx(valor: Boolean) = Jinx.setAhorro(valor)

    /** Audios guardados (todos, frases sueltas). */
    val fonoteca: StateFlow<Pair<Int, Int>> = com.sweetcode.viby.data.FonotecaJinx.cuantos

    private val _grabando = MutableStateFlow<Pair<Int, Int>?>(null)
    /** Grabando frases sueltas: (hechas, total), o null. */
    val grabando: StateFlow<Pair<Int, Int>?> = _grabando.asStateFlow()

    private val _resultadoGrabar = MutableStateFlow<String?>(null)
    val resultadoGrabar: StateFlow<String?> = _resultadoGrabar.asStateFlow()

    fun grabarFrasesSueltas() {
        if (_grabando.value != null) return
        _grabando.value = 0 to 0
        _resultadoGrabar.value = null
        viewModelScope.launch {
            val r = voz.grabarFrasesSueltas { hechas, total -> _grabando.value = hechas to total }
            _grabando.value = null
            _resultadoGrabar.value = r.fold(
                { "Listo: $it frases nuevas guardadas." },
                { "Se detuvo: ${it.message}" },
            )
        }
    }

    /** Borra la voz guardada (p. ej. al cambiar la voz de ElevenLabs). */
    fun borrarFonoteca() {
        if (_grabando.value != null) return
        viewModelScope.launch {
            com.sweetcode.viby.data.FonotecaJinx.borrarTodo()
            _resultadoGrabar.value = "Voz guardada borrada."
        }
    }

    // ------------------------------------------------------------ claves de IA

    val claveClaude: StateFlow<String> = ClavesIA.anthropic
    fun setClaveClaude(v: String) = ClavesIA.setAnthropic(v)

    val claveEleven: StateFlow<String> = ClavesIA.eleven
    fun setClaveEleven(v: String) = ClavesIA.setEleven(v)

    val vozEleven: StateFlow<String> = ClavesIA.vozEleven
    fun setVozEleven(v: String) = ClavesIA.setVozEleven(v)

    override fun onCleared() {
        reproductor?.release()
        reproductor = null
        voz.liberar()
    }
}
