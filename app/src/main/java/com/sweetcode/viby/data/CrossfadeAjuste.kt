package com.sweetcode.viby.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Cuántos segundos dura el fundido (crossfade) entre canciones. 0 = desactivado.
 *
 * Objeto de proceso, como [Conectividad]: lo escribe la pantalla de Ajustes y lo lee
 * el servicio de reproducción, que no tiene forma de preguntarle a un ViewModel.
 */
object CrossfadeAjuste {

    const val MAX = 12
    private const val DEFAULT = 6
    private const val PREFS = "viby_ajustes"
    private const val KEY = "crossfade_seg"

    private var prefs: SharedPreferences? = null

    private val _segundos = MutableStateFlow(DEFAULT)
    val segundos: StateFlow<Int> = _segundos.asStateFlow()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _segundos.value = p.getInt(KEY, DEFAULT)
    }

    fun set(seg: Int) {
        val v = seg.coerceIn(0, MAX)
        _segundos.value = v
        prefs?.edit()?.putInt(KEY, v)?.apply()
    }
}
