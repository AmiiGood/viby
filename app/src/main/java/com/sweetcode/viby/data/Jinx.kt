package com.sweetcode.viby.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _activo.value = p.getBoolean(K_ACTIVO, false)
        _frecuencia.value = runCatching { FrecuenciaJinx.valueOf(p.getString(K_FRECUENCIA, null)!!) }
            .getOrDefault(FrecuenciaJinx.NORMAL)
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

    fun avisar(texto: String?) { _aviso.value = texto }
}
