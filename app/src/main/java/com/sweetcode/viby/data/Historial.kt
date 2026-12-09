package com.sweetcode.viby.data

import android.content.Context
import org.json.JSONObject
import java.io.File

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

/**
 * Historial de escucha: una línea JSON por canción escuchada, en el almacenamiento
 * privado de la app. No se sube a ningún lado; es la base de «Tu semana con Jinx» y del futuro Wrapped.
 *
 * Cada línea: id, titulo, artista, album, inicio (epoch ms), ms (lo que sonó) y,
 * si se sabe, duracion.
 */
class Historial(context: Context) {

    private val archivo = File(context.applicationContext.filesDir, ARCHIVO)
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun anotar(registro: JSONObject) {
        synchronized(LOCK) {
            runCatching { archivo.appendText(registro.toString() + "\n") }
        }
    }

    fun guardarPendiente(registro: JSONObject) {
        prefs.edit().putString(K_PENDIENTE, registro.toString()).apply()
    }

    fun borrarPendiente() {
        prefs.edit().remove(K_PENDIENTE).apply()
    }

    /** Lo que quedó a medias la última vez (la app se cerró en pausa) se apunta ya. */
    fun recuperarPendiente() {
        val texto = prefs.getString(K_PENDIENTE, null) ?: return
        runCatching { anotar(JSONObject(texto)) }
        borrarPendiente()
    }

    /** Todo lo apuntado (las líneas dañadas se saltan). */
    fun leerTodo(): List<Escucha> = synchronized(LOCK) {
        if (!archivo.exists()) return emptyList()
        runCatching {
            archivo.useLines { lineas ->
                lineas.mapNotNull { l -> l.takeIf { it.isNotBlank() }?.let { Escucha.de(it) } }.toList()
            }
        }.getOrDefault(emptyList())
    }

    /** Cuántas canciones hay apuntadas. */
    fun cuantas(): Int = synchronized(LOCK) {
        runCatching { archivo.useLines { l -> l.count { it.isNotBlank() } } }.getOrDefault(0)
    }

    fun borrarTodo() {
        synchronized(LOCK) { archivo.delete() }
        borrarPendiente()
    }

    private companion object {
        const val ARCHIVO = "historial.jsonl"
        const val PREFS = "viby_historial"
        const val K_PENDIENTE = "pendiente"
        val LOCK = Any()
    }
}
