package com.sweetcode.viby.data

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estado de red: si hay internet y si la conexión es de pago (datos, no WiFi). */
data class EstadoRed(val conectado: Boolean, val medida: Boolean)

/**
 * Estado de conexión del proceso entero: una sola verdad que leen por igual la UI
 * (a través de [com.sweetcode.viby.ui.AjustesViewModel]) y las capas de datos y
 * servicios (descargas, fotos, bio), incluso cuando no hay ninguna pantalla
 * compuesta —por ejemplo durante una descarga en segundo plano.
 *
 * Antes esto vivía en el ViewModel, pero un ViewModel solo existe mientras su
 * pantalla está viva; el servicio de descargas y los repositorios no podían
 * preguntarle. Al ser un objeto de proceso, cualquiera consulta [puedeRedPesada].
 */
object Conectividad {

    private lateinit var cm: ConnectivityManager
    private lateinit var prefs: SharedPreferences

    private val _red = MutableStateFlow(EstadoRed(conectado = false, medida = true))
    val red: StateFlow<EstadoRed> = _red.asStateFlow()

    private val _soloWifi = MutableStateFlow(false)
    val soloWifi: StateFlow<Boolean> = _soloWifi.asStateFlow()

    /** Se llama una vez desde Application. Idempotente. */
    fun init(app: Context) {
        if (::cm.isInitialized) return
        cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _soloWifi.value = prefs.getBoolean(KEY_SOLO_WIFI, false)
        _red.value = leer()
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { _red.value = leer() }
            override fun onLost(network: Network) { _red.value = leer() }
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
                _red.value = leer()
            }
        })
    }

    fun setSoloWifi(valor: Boolean) {
        _soloWifi.value = valor
        if (::prefs.isInitialized) prefs.edit().putBoolean(KEY_SOLO_WIFI, valor).apply()
    }

    /**
     * ¿Se pueden usar funciones online pesadas (APIs, descargas, carátulas) ahora?
     * Hay internet y, o bien el usuario no pidió "solo WiFi", o la red no es medida.
     */
    fun puedeRedPesada(): Boolean {
        val r = _red.value
        return r.conectado && (!_soloWifi.value || !r.medida)
    }

    private fun leer(): EstadoRed {
        if (!::cm.isInitialized) return EstadoRed(conectado = false, medida = true)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val conectado = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val medida = caps == null ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return EstadoRed(conectado, medida)
    }

    private const val PREFS = "viby_ajustes"
    private const val KEY_SOLO_WIFI = "solo_wifi"
}
