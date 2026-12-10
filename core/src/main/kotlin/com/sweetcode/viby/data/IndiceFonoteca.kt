package com.sweetcode.viby.data

import org.json.JSONArray
import org.json.JSONObject

/** El índice de la voz guardada (indice.json): el mismo en el teléfono y en la PC. */
object IndiceFonoteca {

    fun escribir(lista: List<AudioGuardado>): String = JSONArray().apply {
        lista.forEach { a ->
            put(JSONObject().apply {
                put("archivo", a.archivo)
                put("guion", a.guion)
                put("tipo", a.tipo.name)
                a.clave?.let { put("clave", it) }
                a.franja?.let { put("franja", it.name) }
                put("radio", a.radio)
                put("creado", a.creado)
                put("usos", a.usos)
                put("ultimo", a.ultimo)
            })
        }
    }.toString()

    fun leer(texto: String?): List<AudioGuardado> {
        if (texto.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(texto)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                AudioGuardado(
                    archivo = o.optString("archivo").takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                    guion = o.optString("guion"),
                    tipo = runCatching { TipoAudio.valueOf(o.optString("tipo")) }.getOrNull() ?: return@mapNotNull null,
                    clave = o.optString("clave").takeIf { it.isNotBlank() },
                    franja = runCatching { Franja.valueOf(o.optString("franja")) }.getOrNull(),
                    radio = o.optBoolean("radio"),
                    creado = o.optLong("creado"),
                    usos = o.optInt("usos"),
                    ultimo = o.optLong("ultimo"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
