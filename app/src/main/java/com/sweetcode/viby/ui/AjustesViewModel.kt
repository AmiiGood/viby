package com.sweetcode.viby.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Conectividad
import com.sweetcode.viby.data.CrossfadeAjuste
import com.sweetcode.viby.data.EstadoRed
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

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
}
