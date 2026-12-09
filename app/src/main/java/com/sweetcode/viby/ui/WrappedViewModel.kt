package com.sweetcode.viby.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Escucha
import com.sweetcode.viby.data.Historial
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.Wrapped
import com.sweetcode.viby.data.WrappedAnual
import com.sweetcode.viby.playback.VozJinx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Jinx Wrapped: tu año con Jinx, contado como historias, con tu canción del año
 * sonando de fondo y Jinx dando su veredicto.
 */
class WrappedViewModel(app: Application) : AndroidViewModel(app) {

    private val historial = Historial(app)
    private val voz by lazy { VozJinx(app) }
    private var todas: List<Escucha> = emptyList()

    private val _anios = MutableStateFlow<List<Int>>(emptyList())
    val anios: StateFlow<List<Int>> = _anios.asStateFlow()

    private val _wrapped = MutableStateFlow<WrappedAnual?>(null)
    /** null mientras se lee el historial. */
    val wrapped: StateFlow<WrappedAnual?> = _wrapped.asStateFlow()

    private val _veredicto = MutableStateFlow<String?>(null)
    val veredicto: StateFlow<String?> = _veredicto.asStateFlow()

    private val _pensando = MutableStateFlow(false)
    val pensando: StateFlow<Boolean> = _pensando.asStateFlow()

    private val _hablando = MutableStateFlow(false)
    val hablando: StateFlow<Boolean> = _hablando.asStateFlow()

    private val _conMusica = MutableStateFlow(true)
    /** Si suena la canción del año de fondo (se puede silenciar). */
    val conMusica: StateFlow<Boolean> = _conMusica.asStateFlow()

    private val veredictos = HashMap<Int, String>()
    private var veredictoJob: Job? = null
    private var vozJob: Job? = null
    private var reproductorVoz: MediaPlayer? = null

    init { recargar() }

    fun recargar() {
        viewModelScope.launch {
            todas = withContext(Dispatchers.IO) { historial.leerTodo() }
            val anios = Wrapped.aniosConDatos(todas)
            _anios.value = anios
            val anio = Wrapped.temporada()?.takeIf { it in anios } ?: anios.firstOrNull() ?: java.time.LocalDate.now().year
            calcular(anio)
        }
    }

    fun elegir(anio: Int) {
        if (_wrapped.value?.anio == anio) return
        detenerMusica()
        calcular(anio)
    }

    private fun calcular(anio: Int) {
        val w = Wrapped.calcular(todas, anio)
        _wrapped.value = w
        _veredicto.value = veredictos[anio]
        if (_veredicto.value == null && w.escuchas >= Wrapped.MINIMO) pedirVeredicto(w)
    }

    fun otroVeredicto() {
        _wrapped.value?.takeIf { it.escuchas >= Wrapped.MINIMO }?.let { pedirVeredicto(it) }
    }

    private fun pedirVeredicto(w: WrappedAnual) {
        veredictoJob?.cancel()
        veredictoJob = viewModelScope.launch {
            _pensando.value = true
            try {
                val texto = voz.veredictoWrapped(w)
                veredictos[w.anio] = texto
                if (_wrapped.value?.anio == w.anio) _veredicto.value = texto
            } finally {
                _pensando.value = false
            }
        }
    }

    /** Jinx dice su veredicto en voz alta; la música de fondo se baja mientras. */
    fun decir() {
        val texto = _veredicto.value ?: return
        if (vozJob?.isActive == true) return
        vozJob = viewModelScope.launch {
            _hablando.value = true
            try {
                val archivo = voz.sintetizar(texto) ?: run {
                    Jinx.avisar("El teléfono no tiene voz de texto a voz instalada.")
                    _hablando.value = false
                    return@launch
                }
                musica?.setVolume(VOLUMEN_BAJO, VOLUMEN_BAJO)
                reproductorVoz?.release()
                reproductorVoz = MediaPlayer().apply {
                    setDataSource(archivo.absolutePath)
                    setOnCompletionListener {
                        _hablando.value = false
                        if (_conMusica.value) musica?.setVolume(VOLUMEN, VOLUMEN)
                    }
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                _hablando.value = false
            }
        }
    }

    // ------------------------------------------------------------ música de fondo

    private var musica: MediaPlayer? = null
    private var cedida = false
    private var fundido: Job? = null
    private var foco: AudioFocusRequest? = null
    private val audio get() = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * Pone tu canción del año, desde un tercio (donde suele estar lo bueno), en
     * bucle y entrando suave. Pide el foco de audio "de paso": Jinx pausa lo que
     * sonaba y lo retoma solo al salir del Wrapped.
     */
    fun iniciarMusica() {
        if (!_conMusica.value || cedida || musica != null) return
        val w = _wrapped.value?.takeIf { it.escuchas >= Wrapped.MINIMO } ?: return
        val id = w.topCanciones.firstOrNull()?.id ?: return
        val app = getApplication<Application>()
        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(atributos)
                setDataSource(app, Uri.parse(id))
                isLooping = true
                prepare()
                seekTo((duration / 3).coerceAtLeast(0))
                setVolume(0f, 0f)
            }
        }.getOrNull() ?: return
        val pedido = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(atributos)
            .setOnAudioFocusChangeListener { cambio ->
                if (cambio == AudioManager.AUDIOFOCUS_LOSS) detenerMusica()
            }
            .build()
        if (audio.requestAudioFocus(pedido) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            mp.release()
            return
        }
        foco = pedido
        musica = mp
        mp.start()
        fundir(mp, if (_hablando.value) VOLUMEN_BAJO else VOLUMEN)
    }

    /**
     * Pusiste a sonar tu top en el reproductor de verdad: el Wrapped se calla y ya
     * no vuelve a pedir el audio aunque salgas y regreses a la app.
     */
    fun cederMusica() {
        cedida = true
        detenerMusica()
    }

    fun alternarMusica() {
        _conMusica.value = !_conMusica.value
        if (_conMusica.value) iniciarMusica() else detenerMusica()
    }

    /** Pausa al salir de la pantalla (o del Wrapped); vuelve con [iniciarMusica]. */
    fun detenerMusica() {
        fundido?.cancel()
        musica?.let { runCatching { it.stop() }; it.release() }
        musica = null
        foco?.let { audio.abandonAudioFocusRequest(it) }
        foco = null
    }

    private fun fundir(mp: MediaPlayer, hasta: Float) {
        fundido?.cancel()
        fundido = viewModelScope.launch {
            val pasos = 20
            for (i in 1..pasos) {
                delay(80)
                if (musica !== mp) return@launch
                val v = hasta * i / pasos
                mp.setVolume(v, v)
            }
        }
    }

    private val atributos = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    // ------------------------------------------------------------- compartir

    suspend fun tarjetaParaCompartir(): Intent? {
        val w = _wrapped.value ?: return null
        val app = getApplication<Application>()
        val uri: Uri = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = TarjetaWrapped.dibujar(app, w, _veredicto.value)
                val dir = File(app.cacheDir, "compartir").apply { mkdirs() }
                val f = File(dir, "jinx-wrapped-${w.anio}.png")
                f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                FileProvider.getUriForFile(app, app.packageName + ".fileprovider", f)
            }.getOrNull()
        } ?: return null
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Mi ${w.anio} con Jinx")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(enviar, "Compartir tu Wrapped")
    }

    override fun onCleared() {
        detenerMusica()
        reproductorVoz?.release()
        reproductorVoz = null
        voz.liberar()
    }

    private companion object {
        const val VOLUMEN = 0.7f
        const val VOLUMEN_BAJO = 0.15f
    }
}
