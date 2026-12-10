package com.sweetcode.viby.escritorio

import com.sweetcode.viby.data.Escucha
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Dónde guarda Jinx sus cosas: %APPDATA%\Jinx en Windows, Application Support en Mac. */
object Rutas {
    val esMac: Boolean = System.getProperty("os.name").lowercase().contains("mac")

    val datos: File = run {
        val appdata = System.getenv("APPDATA")
        val casa = System.getProperty("user.home")
        val base = when {
            !appdata.isNullOrBlank() -> File(appdata, "Jinx")
            esMac -> File(casa, "Library/Application Support/Jinx")
            else -> File(casa, ".config/jinx")
        }
        base.apply { mkdirs() }
    }

    fun archivo(nombre: String) = File(datos, nombre)

    /** Escribe sin dejar el archivo a medias si se corta la luz a mitad. */
    fun escribir(archivo: File, texto: String) {
        val tmp = File(archivo.parentFile, archivo.name + ".tmp")
        tmp.writeText(texto)
        if (!tmp.renameTo(archivo)) {
            archivo.delete()
            tmp.renameTo(archivo)
        }
    }
}

/**
 * Ajustes de la app, en ajustes.json. Las claves de Claude y ElevenLabs viven solo
 * aquí, en tu usuario de la compu: no se suben a ningún lado.
 */
class Ajustes(private val archivo: File = Rutas.archivo("ajustes.json")) {

    private val datos: JSONObject = runCatching { JSONObject(archivo.readText()) }.getOrElse { JSONObject() }

    inner class Valor<T : Any>(private val clave: String, defecto: T, leer: (JSONObject, String) -> T) {
        private val f = MutableStateFlow(
            if (datos.has(clave)) runCatching { leer(datos, clave) }.getOrDefault(defecto) else defecto,
        )
        val flujo: StateFlow<T> = f.asStateFlow()
        val valor: T get() = f.value

        fun poner(v: T) {
            f.value = v
            synchronized(datos) {
                datos.put(clave, v)
                runCatching { Rutas.escribir(archivo, datos.toString(2)) }
            }
        }
    }

    private fun texto(clave: String, defecto: String = "") = Valor(clave, defecto) { o, k -> o.getString(k) }
    private fun si(clave: String, defecto: Boolean) = Valor(clave, defecto) { o, k -> o.getBoolean(k) }
    private fun entero(clave: String, defecto: Int) = Valor(clave, defecto) { o, k -> o.getInt(k) }
    private fun decimal(clave: String, defecto: Double) = Valor(clave, defecto) { o, k -> o.getDouble(k) }

    /** La carpeta con tu música (la misma que en el teléfono si la sincronizas). */
    val carpeta = texto("carpeta")
    val claveClaude = texto("clave_claude")
    val claveEleven = texto("clave_eleven")
    val vozEleven = texto("voz_eleven")

    /** Jinx entre canciones. */
    val jinx = si("jinx", true)
    /** Cada cuántas canciones habla Jinx (fuera de la radio). */
    val jinxCada = entero("jinx_cada", 2)
    /** Usar primero la voz guardada y pedir a ElevenLabs solo lo que falte. */
    val ahorro = si("ahorro", false)

    val volumen = decimal("volumen", 0.8)
    val aleatorio = si("aleatorio", false)
    /** 0 = no, 1 = toda la cola, 2 = una canción. */
    val repetir = entero("repetir", 0)
}

/** Una lista de ids guardada en un archivo (favoritas). */
class ConjuntoGuardado(private val archivo: File) {
    private val f = MutableStateFlow(leer())
    val flujo: StateFlow<Set<String>> = f.asStateFlow()

    private fun leer(): Set<String> = runCatching {
        val arr = JSONArray(archivo.readText())
        (0 until arr.length()).map { arr.getString(it) }.toCollection(LinkedHashSet())
    }.getOrDefault(emptySet())

    fun alternar(id: String) {
        val nuevo = LinkedHashSet(f.value)
        if (!nuevo.remove(id)) nuevo += id
        f.value = nuevo
        runCatching { Rutas.escribir(archivo, JSONArray(nuevo.toList()).toString()) }
    }
}

/** Qué escuchaste y cuánto: una línea JSON por canción, igual que en el teléfono. */
class HistorialEscritorio(private val archivo: File = Rutas.archivo("historial.jsonl")) {

    private var cache: MutableList<Escucha>? = null

    @Synchronized
    fun todo(): List<Escucha> {
        cache?.let { return it }
        val lista = if (archivo.exists()) archivo.readLines().mapNotNullTo(mutableListOf()) { Escucha.de(it) }
        else mutableListOf()
        cache = lista
        return lista
    }

    @Synchronized
    fun anotar(e: Escucha) {
        todo()
        cache!!.add(e)
        runCatching { archivo.appendText(e.json().toString() + "\n") }
    }
}

/** Lo que te saltas en los primeros segundos: Radio Jinx lo pone cada vez menos. */
class SaltosEscritorio(private val archivo: File = Rutas.archivo("saltos.json")) {
    private val mapa: MutableMap<String, Int> = runCatching {
        val o = JSONObject(archivo.readText())
        o.keySet().associateWithTo(HashMap()) { o.getInt(it) }
    }.getOrDefault(HashMap())

    @Synchronized
    fun todos(): Map<String, Int> = HashMap(mapa)

    @Synchronized
    fun sumar(id: String, cuanto: Int) {
        val v = ((mapa[id] ?: 0) + cuanto).coerceIn(0, 6)
        if (v == 0) mapa.remove(id) else mapa[id] = v
        runCatching { Rutas.escribir(archivo, JSONObject(mapa as Map<*, *>).toString()) }
    }
}
