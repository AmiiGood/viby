package com.sweetcode.viby.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.radio.CaimanApi
import com.sweetcode.viby.radio.EstacionCaiman
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RadioUiState(
    val estaciones: List<EstacionCaiman> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * Las estaciones de Caimán FM. Abre con lo guardado en disco (al instante, también
 * sin red) y lo refresca si ya tiene unas horas: solo cambia cuando hay deploy.
 */
class RadioViewModel(app: Application) : AndroidViewModel(app) {

    private val api = CaimanApi(app)

    private val _state = MutableStateFlow(RadioUiState(estaciones = api.estacionesGuardadas()))
    val state: StateFlow<RadioUiState> = _state.asStateFlow()

    init {
        if (_state.value.estaciones.isEmpty() || !api.cacheFresca()) refrescar()
    }

    fun refrescar() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            val r = runCatching { api.estaciones() }
            _state.update { s ->
                r.fold(
                    onSuccess = { s.copy(isLoading = false, estaciones = it) },
                    onFailure = {
                        s.copy(
                            isLoading = false,
                            // Con lo guardado se puede seguir; el aviso solo estorba
                            // cuando no hay nada que enseñar.
                            error = if (s.estaciones.isEmpty()) "No se pudo conectar con Caimán FM" else null,
                        )
                    },
                )
            }
        }
    }
}
