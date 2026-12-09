package com.sweetcode.viby.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Qué tan seguido habla Jinx entre canciones. */
enum class FrecuenciaJinx(
    val etiqueta: String,
    val descripcion: String,
    /** Habla cada tantas canciones. */
    val cada: Int,
) {
    PLATICADORA("Platicadora", "Habla entre todas las canciones", 1),
    NORMAL("Normal", "Cada dos canciones", 2),
    TRANQUILA("Tranquila", "De vez en cuando, cada cuatro", 4),
}

/**
 * Modo Jinx: una locutora que habla entre tus canciones, como en la radio.
 *
 * Objeto de proceso (como [Conectividad] / [CrossfadeAjuste]) para que lo lean por
 * igual la UI y el servicio de audio. El modo y la frecuencia se recuerdan.
 */
object Jinx {
    private const val PREFS = "viby_jinx"
    private const val K_ACTIVO = "activo"
    private const val K_FRECUENCIA = "frecuencia"
    private const val K_AHORRO = "ahorro"

    private var prefs: SharedPreferences? = null

    private val _activo = MutableStateFlow(false)
    val activo: StateFlow<Boolean> = _activo.asStateFlow()

    private val _frecuencia = MutableStateFlow(FrecuenciaJinx.NORMAL)
    val frecuencia: StateFlow<FrecuenciaJinx> = _frecuencia.asStateFlow()

    private val _diciendo = MutableStateFlow<String?>(null)
    /** Lo que Jinx está diciendo ahora mismo (para los subtítulos), o null. */
    val diciendo: StateFlow<String?> = _diciendo.asStateFlow()

    private val _aviso = MutableStateFlow<String?>(null)
    /** Último problema con la voz o con Claude, para enseñarlo en Ajustes. */
    val aviso: StateFlow<String?> = _aviso.asStateFlow()

    private val _peticiones = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Jinx a petición: doble toque al rayo y habla ya de lo que suena. */
    val peticiones: SharedFlow<Unit> = _peticiones.asSharedFlow()

    private val _ahorro = MutableStateFlow(false)
    /** Ahorrar créditos: Jinx usa primero sus audios guardados y solo pide lo que falte. */
    val ahorro: StateFlow<Boolean> = _ahorro.asStateFlow()

    private val _radio = MutableStateFlow(false)
    /** Está sonando Radio Jinx (lo decide el servicio de audio por lo que suena). */
    val radio: StateFlow<Boolean> = _radio.asStateFlow()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _activo.value = p.getBoolean(K_ACTIVO, false)
        _frecuencia.value = runCatching { FrecuenciaJinx.valueOf(p.getString(K_FRECUENCIA, null)!!) }
            .getOrDefault(FrecuenciaJinx.NORMAL)
        _ahorro.value = p.getBoolean(K_AHORRO, false)
        FonotecaJinx.init(ctx)
    }

    fun setAhorro(valor: Boolean) {
        _ahorro.value = valor
        prefs?.edit()?.putBoolean(K_AHORRO, valor)?.apply()
    }

    fun set(valor: Boolean) {
        _activo.value = valor
        prefs?.edit()?.putBoolean(K_ACTIVO, valor)?.apply()
    }

    fun setFrecuencia(valor: FrecuenciaJinx) {
        _frecuencia.value = valor
        prefs?.edit()?.putString(K_FRECUENCIA, valor.name)?.apply()
    }

    fun decir(texto: String?) { _diciendo.value = texto }

    /** Pide a Jinx que hable ahora, aunque el modo esté apagado. */
    fun pedirHablar() { _peticiones.tryEmit(Unit) }

    fun avisar(texto: String?) { _aviso.value = texto }

    fun ponerRadio(valor: Boolean) { _radio.value = valor }
}
