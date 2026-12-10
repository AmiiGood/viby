package com.sweetcode.viby.data

import android.content.Context
import org.json.JSONObject
import java.io.File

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

    /** Sustituye todo el historial (al restaurar un respaldo), en orden de inicio. */
    fun reemplazar(escuchas: List<Escucha>) {
        synchronized(LOCK) {
            runCatching {
                val tmp = File(archivo.parentFile, "$ARCHIVO.tmp")
                tmp.bufferedWriter().use { w ->
                    escuchas.sortedBy { it.inicio }.forEach { w.write(it.json().toString()); w.write("\n") }
                }
                if (!tmp.renameTo(archivo)) {
                    archivo.writeText(tmp.readText())
                    tmp.delete()
                }
            }
        }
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
