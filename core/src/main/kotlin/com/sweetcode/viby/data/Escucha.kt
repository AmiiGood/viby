package com.sweetcode.viby.data

import org.json.JSONObject

/** Una canción escuchada, tal como quedó en el historial. */
data class Escucha(
    val id: String,
    val titulo: String,
    val artista: String,
    val album: String,
    /** Cuándo empezó a sonar (epoch ms). */
    val inicio: Long,
    /** Cuánto sonó de verdad, sin pausas. */
    val ms: Long,
    val duracion: Long = 0L,
) {
    /** La línea JSON tal como se guarda en el historial. */
    fun json(): JSONObject = JSONObject()
        .put("id", id)
        .put("titulo", titulo)
        .put("artista", artista)
        .put("album", album)
        .put("inicio", inicio)
        .put("ms", ms)
        .apply { if (duracion > 0) put("duracion", duracion) }

    companion object {
        fun de(linea: String): Escucha? = runCatching {
            val o = JSONObject(linea)
            Escucha(
                id = o.getString("id"),
                titulo = o.getString("titulo"),
                artista = o.optString("artista"),
                album = o.optString("album"),
                inicio = o.getLong("inicio"),
                ms = o.optLong("ms"),
                duracion = o.optLong("duracion"),
            )
        }.getOrNull()
    }
}
