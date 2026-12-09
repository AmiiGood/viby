package com.sweetcode.viby.ui

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Escucha
import com.sweetcode.viby.data.Historial
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.PeriodoResumen
import com.sweetcode.viby.data.Resumen
import com.sweetcode.viby.data.ResumenEscucha
import com.sweetcode.viby.playback.VozJinx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** «Tu semana con Jinx»: el resumen de lo que escuchas, con Jinx comentándolo. */
class ResumenViewModel(app: Application) : AndroidViewModel(app) {

    private val historial = Historial(app)
    private val voz by lazy { VozJinx(app) }
    private var todas: List<Escucha> = emptyList()

    private val _periodo = MutableStateFlow(PeriodoResumen.SEMANA)
    val periodo: StateFlow<PeriodoResumen> = _periodo.asStateFlow()

    private val _resumen = MutableStateFlow<ResumenEscucha?>(null)
    /** null mientras se lee el historial. */
    val resumen: StateFlow<ResumenEscucha?> = _resumen.asStateFlow()

    private val _comentario = MutableStateFlow<String?>(null)
    val comentario: StateFlow<String?> = _comentario.asStateFlow()

    private val _pensando = MutableStateFlow(false)
    val pensando: StateFlow<Boolean> = _pensando.asStateFlow()

    private val _hablando = MutableStateFlow(false)
    val hablando: StateFlow<Boolean> = _hablando.asStateFlow()

    /** Lo que Jinx ya dijo de cada periodo: no se vuelve a pedir al cambiar de pestaña. */
    private val comentarios = HashMap<PeriodoResumen, String>()
    private var comentarioJob: Job? = null
    private var vozJob: Job? = null
    private var reproductor: MediaPlayer? = null

    init { recargar() }

    /** Lee el historial de nuevo (al entrar a la pantalla). */
    fun recargar() {
        viewModelScope.launch {
            todas = withContext(Dispatchers.IO) { historial.leerTodo() }
            calcular()
        }
    }

    fun elegir(p: PeriodoResumen) {
        if (_periodo.value == p) return
        _periodo.value = p
        calcular()
    }

    private fun calcular() {
        val r = Resumen.calcular(todas, _periodo.value)
        _resumen.value = r
        _comentario.value = comentarios[r.periodo]
        if (_comentario.value == null && r.escuchas >= MINIMO) comentar(r)
    }

    /** Pide (otra) frase a Jinx sobre el resumen que se ve. */
    fun otraFrase() {
        val r = _resumen.value ?: return
        if (r.escuchas >= MINIMO) comentar(r)
    }

    private fun comentar(r: ResumenEscucha) {
        comentarioJob?.cancel()
        comentarioJob = viewModelScope.launch {
            _pensando.value = true
            try {
                val texto = voz.comentarioResumen(r)
                comentarios[r.periodo] = texto
                if (_periodo.value == r.periodo) _comentario.value = texto
            } finally {
                _pensando.value = false
            }
        }
    }

    /** Jinx lo dice en voz alta. */
    fun decir() {
        val texto = _comentario.value ?: return
        if (vozJob?.isActive == true) return
        vozJob = viewModelScope.launch {
            _hablando.value = true
            try {
                val archivo = voz.sintetizar(texto) ?: run {
                    Jinx.avisar("El teléfono no tiene voz de texto a voz instalada.")
                    _hablando.value = false
                    return@launch
                }
                reproductor?.release()
                reproductor = MediaPlayer().apply {
                    setDataSource(archivo.absolutePath)
                    setOnCompletionListener { _hablando.value = false }
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                _hablando.value = false
            }
        }
    }

    /** Arma la tarjeta y devuelve el Intent para compartirla, o null si falló. */
    suspend fun tarjetaParaCompartir(): Intent? {
        val r = _resumen.value ?: return null
        val app = getApplication<Application>()
        val uri: Uri = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = TarjetaResumen.dibujar(app, r, _comentario.value)
                val dir = File(app.cacheDir, "compartir").apply { mkdirs() }
                val f = File(dir, "jinx-resumen.png")
                f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                FileProvider.getUriForFile(app, app.packageName + ".fileprovider", f)
            }.getOrNull()
        } ?: return null
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, r.periodo.titulo)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(enviar, "Compartir tu resumen")
    }

    override fun onCleared() {
        reproductor?.release()
        reproductor = null
        voz.liberar()
    }

    companion object {
        /** Con menos canciones no hay mucho que contar. */
        const val MINIMO = 3
    }
}
