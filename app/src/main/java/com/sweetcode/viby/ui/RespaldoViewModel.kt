package com.sweetcode.viby.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Respaldo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** El respaldo visto desde Ajustes, y el aviso de «encontré un respaldo» al reinstalar. */
class RespaldoViewModel(app: Application) : AndroidViewModel(app) {

    private val respaldo = Respaldo(app)

    data class Estado(
        /** Último respaldo hecho desde este teléfono (0 = nunca). */
        val ultimo: Long = 0L,
        val automatico: Boolean = false,
        val puedeEscribir: Boolean = false,
        /** El respaldo que hay en la carpeta de música. */
        val enCarpeta: Respaldo.Contenido? = null,
        val trabajando: Boolean = false,
        val mensaje: String? = null,
        /** Se restauró: hay que reiniciar la app. */
        val restaurado: Boolean = false,
    )

    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    /** Respaldo encontrado al abrir la app que aún no restauraste. */
    private val _oferta = MutableStateFlow<Respaldo.Contenido?>(null)
    val oferta: StateFlow<Respaldo.Contenido?> = _oferta.asStateFlow()

    fun refrescar() {
        viewModelScope.launch {
            val enCarpeta = respaldo.buscar()
            _estado.value = _estado.value.copy(
                ultimo = respaldo.ultimo(),
                automatico = respaldo.automaticoActivo(),
                puedeEscribir = respaldo.puedeEscribir(),
                enCarpeta = enCarpeta,
            )
        }
    }

    fun respaldarAhora() {
        if (_estado.value.trabajando) return
        _estado.value = _estado.value.copy(trabajando = true, mensaje = null)
        viewModelScope.launch {
            val r = respaldo.respaldar()
            _estado.value = _estado.value.copy(
                trabajando = false,
                mensaje = r.fold(
                    { "Listo: se guardó en la carpeta Jinx de tu música." },
                    { it.message ?: "No se pudo hacer el respaldo." },
                ),
            )
            refrescar()
        }
    }

    fun restaurar() {
        if (_estado.value.trabajando) return
        _oferta.value = null
        _estado.value = _estado.value.copy(trabajando = true, mensaje = null)
        viewModelScope.launch {
            val r = respaldo.restaurar()
            _estado.value = _estado.value.copy(
                trabajando = false,
                restaurado = r.isSuccess,
                mensaje = r.exceptionOrNull()?.let { it.message ?: "No se pudo restaurar." },
            )
        }
    }

    /** Al abrir la app con la biblioteca ya cargada: ¿hay un respaldo sin restaurar? */
    fun revisarOferta() {
        viewModelScope.launch {
            if (respaldo.automaticoActivo()) return@launch
            val c = respaldo.buscar() ?: return@launch
            if (respaldo.yaOfrecido(c.fecha)) return@launch
            _oferta.value = c
        }
    }

    fun rechazarOferta() {
        _oferta.value?.let { respaldo.marcarOfrecido(it.fecha) }
        _oferta.value = null
    }

    /** No quieres el respaldo viejo: el automático puede guardar lo de ahora. */
    fun descartarAnterior() {
        respaldo.descartarAnterior()
        refrescar()
    }
}
