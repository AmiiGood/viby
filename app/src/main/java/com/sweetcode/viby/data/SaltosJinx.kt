package com.sweetcode.viby.data

import android.content.Context

/**
 * Las canciones que te saltas, para que Radio Jinx te las ponga menos.
 *
 * Saltar una canción en sus primeros segundos suma uno; escucharla hasta el final
 * resta uno, así que una canción no queda castigada para siempre por un mal día.
 * Solo se guarda id → veces, en el teléfono.
 */
class SaltosJinx(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun salto(id: String) {
        prefs.edit().putInt(id, (prefs.getInt(id, 0) + 1).coerceAtMost(MAX)).apply()
    }

    fun completa(id: String) {
        val n = prefs.getInt(id, 0)
        if (n <= 0) return
        if (n == 1) prefs.edit().remove(id).apply() else prefs.edit().putInt(id, n - 1).apply()
    }

    fun todos(): Map<String, Int> =
        prefs.all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()

    companion object {
        /** Ojo: no "viby_radio", que la app borra al arrancar (era de la radio vieja). */
        const val PREFS = "viby_saltos"
        private const val MAX = 10
    }
}
