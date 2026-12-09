package com.sweetcode.viby.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.sweetcode.viby.model.Playlist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Respaldo de lo tuyo en Jinx: playlists (con portada), favoritos, canciones ocultas,
 * artistas unidos, historial de escucha, lo que te saltas y los ajustes.
 *
 * Se guarda como `Jinx/respaldo-jinx.json` dentro de tu carpeta de música. Ahí
 * sobrevive a desinstalar la app y viaja con la música si la copias a otro teléfono:
 * al elegir la carpeta otra vez, Jinx lo encuentra y ofrece restaurarlo.
 *
 * Las claves de Claude y ElevenLabs NO van en el respaldo: el archivo queda en una
 * carpeta que otras apps pueden leer.
 *
 * Se hace solo una vez al día (al salir de la app) y a mano desde Ajustes. Para no
 * pisar un respaldo bueno con una app recién instalada y vacía, el automático no
 * arranca mientras haya un respaldo anterior que no restauraste ni descartaste.
 */
class Respaldo(context: Context) {

    private val app = context.applicationContext
    private val repo = MusicRepository(app)
    private val playlists = PlaylistRepository(app)
    private val historial = Historial(app)
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Lo que trae un respaldo, para enseñarlo antes de restaurar. */
    data class Contenido(
        val fecha: Long,
        val version: String,
        val listas: Int,
        val favoritos: Int,
        val escuchas: Int,
    )

    /** Fecha del último respaldo hecho desde este teléfono (0 si nunca). */
    fun ultimo(): Long = prefs.getLong(K_ULTIMO, 0L)

    /** El automático está en marcha (no hay un respaldo anterior pendiente de decidir). */
    fun automaticoActivo(): Boolean = prefs.getBoolean(K_LISTO, false)

    fun puedeEscribir(): Boolean = repo.canWriteToFolder()

    // ------------------------------------------------------------ respaldar

    /** Escribe el respaldo en la carpeta de música. */
    suspend fun respaldar(): Result<Contenido> = candado.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val raiz = repo.savedFolderUri() ?: error("Primero elige tu carpeta de música.")
                if (!repo.canWriteToFolder()) error("Jinx no tiene permiso para escribir en tu carpeta de música.")
                val (json, contenido) = armar(raiz)
                escribir(raiz, json.toString())
                prefs.edit()
                    .putLong(K_ULTIMO, contenido.fecha)
                    .putBoolean(K_LISTO, true)
                    .apply()
                contenido
            }
        }
    }

    /** El respaldo diario: solo si toca y si no hay riesgo de pisar uno bueno. */
    suspend fun respaldarSiToca() {
        if (!repo.canWriteToFolder()) return
        if (System.currentTimeMillis() - ultimo() < CADA_MS) return
        if (!automaticoActivo()) {
            // Primera vez: si no hay respaldo previo en la carpeta, no hay nada que proteger.
            if (buscar() != null) return
            prefs.edit().putBoolean(K_LISTO, true).apply()
        }
        respaldar()
    }

    private suspend fun armar(raiz: Uri): Pair<JSONObject, Contenido> {
        val ahora = System.currentTimeMillis()
        val biblioteca = repo.loadCache(raiz).orEmpty()
        val listas = playlists.cargar()
        val favoritos = repo.loadFavorites()
        val ocultas = repo.loadHidden()
        val escuchas = historial.leerTodo()
        val saltos = SaltosJinx(app).todos()

        val canciones = JSONObject()
        biblioteca.forEach { s ->
            canciones.put(s.id, JSONObject().apply {
                documento(s.uri)?.let { put("doc", it) }
                relativa(raiz, s.uri)?.let { put("rel", it) }
                put("t", s.title)
                put("a", s.artist)
            })
        }

        val json = JSONObject()
            .put("app", "jinx")
            .put("formato", FORMATO)
            .put("version", version())
            .put("fecha", ahora)
            .put("carpeta", raiz.toString())
            .put("canciones", canciones)
            .put("favoritos", JSONArray(favoritos.toList()))
            .put("ocultas", JSONArray(ocultas.toList()))
            .put("saltos", JSONObject(saltos as Map<*, *>))
            .put("listas", JSONArray().apply { listas.forEach { put(lista(it)) } })
            .put("historial", JSONArray().apply { escuchas.forEach { put(it.json()) } })
            .put("ajustes", JSONObject().apply {
                ARCHIVOS_AJUSTES.forEach { put(it, volcar(app.getSharedPreferences(it, Context.MODE_PRIVATE), null)) }
                put(PREFS_APP, volcar(app.getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE), CLAVES_APP))
            })
        return json to Contenido(ahora, version(), listas.size, favoritos.size, escuchas.size)
    }

    private fun lista(p: Playlist): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("nombre", p.nombre)
        put("descripcion", p.descripcion)
        put("canciones", JSONArray(p.canciones))
        put("creada", p.creada)
        put("pedidoIA", p.pedidoIA ?: "")
        p.portada?.let { File(it) }?.takeIf { it.exists() && it.length() < MAX_PORTADA }?.let {
            put("portada", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP))
        }
    }

    /** Escribe a un archivo nuevo y luego lo pone en su sitio: un corte no deja el respaldo a medias. */
    private fun escribir(raiz: Uri, texto: String) {
        val root = DocumentFile.fromTreeUri(app, raiz) ?: error("No se pudo abrir tu carpeta de música.")
        val dir = root.findFile(CARPETA)?.takeIf { it.isDirectory }
            ?: root.createDirectory(CARPETA)
            ?: error("No se pudo crear la carpeta Jinx.")
        dir.findFile(NUEVO)?.delete()
        val nuevo = dir.createFile("application/json", NUEVO) ?: error("No se pudo crear el respaldo.")
        app.contentResolver.openOutputStream(nuevo.uri, "wt")?.use { it.write(texto.toByteArray()) }
            ?: error("No se pudo escribir el respaldo.")
        val viejo = dir.findFile(ARCHIVO)
        if (viejo == null || viejo.delete()) {
            if (nuevo.renameTo(ARCHIVO)) return
        }
        // El proveedor no deja renombrar: se escribe directo sobre el bueno.
        val destino = dir.findFile(ARCHIVO) ?: dir.createFile("application/json", ARCHIVO)
            ?: error("No se pudo crear el respaldo.")
        app.contentResolver.openOutputStream(destino.uri, "wt")?.use { it.write(texto.toByteArray()) }
            ?: error("No se pudo escribir el respaldo.")
        nuevo.delete()
    }

    // ------------------------------------------------------------ restaurar

    /** El respaldo que hay en la carpeta de música, o null si no hay (o no se puede leer). */
    suspend fun buscar(): Contenido? = withContext(Dispatchers.IO) {
        runCatching { leer()?.let(::contenidoDe) }.getOrNull()
    }

    private fun leer(): JSONObject? {
        val raiz = repo.savedFolderUri() ?: return null
        val archivo = DocumentFile.fromTreeUri(app, raiz)
            ?.findFile(CARPETA)?.takeIf { it.isDirectory }
            ?.findFile(ARCHIVO) ?: return null
        val texto = app.contentResolver.openInputStream(archivo.uri)?.use { it.readBytes().decodeToString() }
            ?: return null
        val json = JSONObject(texto)
        if (json.optString("app") != "jinx") return null
        return json
    }

    private fun contenidoDe(j: JSONObject) = Contenido(
        fecha = j.optLong("fecha"),
        version = j.optString("version"),
        listas = j.optJSONArray("listas")?.length() ?: 0,
        favoritos = j.optJSONArray("favoritos")?.length() ?: 0,
        escuchas = j.optJSONArray("historial")?.length() ?: 0,
    )

    /**
     * Mezcla el respaldo con lo que ya hay: no se pierde nada de lo de ahora.
     * Favoritos y ocultas se suman, las listas del respaldo vuelven (o pisan a la
     * misma lista) y el historial se junta sin duplicar. Los ajustes sí se reemplazan.
     * Después hay que reiniciar la app ([reiniciarApp]) para que todo lo lea de nuevo.
     */
    suspend fun restaurar(): Result<Contenido> = candado.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val j = leer() ?: error("No encontré un respaldo en tu carpeta de música.")
                if (j.optInt("formato") > FORMATO) error("Este respaldo es de una versión más nueva de Jinx: actualiza la app primero.")
                val raiz = repo.savedFolderUri()
                val actuales = raiz?.let { r -> repo.loadCache(r) }.orEmpty().map { s ->
                    RemapeoCanciones.Ref(s.id, documento(s.uri), raiz?.let { relativa(it, s.uri) }, s.title, s.artist)
                }
                val viejas = j.optJSONObject("canciones") ?: JSONObject()
                val refs = viejas.keys().asSequence().map { id ->
                    val o = viejas.getJSONObject(id)
                    RemapeoCanciones.Ref(id, o.optString("doc").ifBlank { null }, o.optString("rel").ifBlank { null },
                        o.optString("t").ifBlank { null }, o.optString("a").ifBlank { null })
                }.toMutableList()
                // Lo del historial que ya no estaba en la biblioteca también se intenta por nombre.
                val hist = j.optJSONArray("historial") ?: JSONArray()
                val escuchas = (0 until hist.length()).mapNotNull { Escucha.de(hist.optJSONObject(it)?.toString() ?: return@mapNotNull null) }
                val conRef = refs.mapTo(HashSet()) { it.id }
                escuchas.filter { it.id !in conRef }.distinctBy { it.id }.forEach {
                    refs += RemapeoCanciones.Ref(it.id, titulo = it.titulo, artista = it.artista)
                }
                val mapa = RemapeoCanciones.mapa(refs, actuales)
                fun nuevo(id: String) = mapa[id] ?: id

                // Favoritos, ocultas, saltos.
                repo.saveFavorites(repo.loadFavorites() + ids(j.optJSONArray("favoritos")).map(::nuevo))
                repo.saveHidden(repo.loadHidden() + ids(j.optJSONArray("ocultas")).map(::nuevo))
                j.optJSONObject("saltos")?.let { s ->
                    val e = app.getSharedPreferences(SaltosJinx.PREFS, Context.MODE_PRIVATE).edit()
                    s.keys().forEach { k -> e.putInt(nuevo(k), s.optInt(k)) }
                    e.commit()
                }

                // Playlists.
                val restauradas = (j.optJSONArray("listas") ?: JSONArray()).let { arr ->
                    (0 until arr.length()).map { i -> listaDe(arr.getJSONObject(i), ::nuevo) }
                }
                val porId = restauradas.associateBy { it.id }
                val actualesListas = playlists.cargar()
                playlists.guardar(actualesListas.filter { it.id !in porId } + restauradas)

                // Historial: lo de ahora + lo del respaldo, sin repetir.
                val juntas = (historial.leerTodo() + escuchas.map { it.copy(id = nuevo(it.id)) })
                    .distinctBy { it.inicio to it.titulo }
                historial.reemplazar(juntas)

                // Ajustes.
                j.optJSONObject("ajustes")?.let { a ->
                    (ARCHIVOS_AJUSTES + PREFS_APP).forEach { nombre ->
                        a.optJSONObject(nombre)?.let { cargar(app.getSharedPreferences(nombre, Context.MODE_PRIVATE), it) }
                    }
                }
                prefs.edit().putBoolean(K_LISTO, true).commit()
                contenidoDe(j)
            }
        }
    }

    /** Ya decidiste no restaurar el respaldo anterior: el automático puede seguir. */
    fun descartarAnterior() {
        prefs.edit().putBoolean(K_LISTO, true).apply()
    }

    /** ¿Ya se ofreció restaurar este respaldo al abrir la app? */
    fun yaOfrecido(fecha: Long): Boolean = prefs.getLong(K_OFRECIDO, 0L) == fecha

    fun marcarOfrecido(fecha: Long) {
        prefs.edit().putLong(K_OFRECIDO, fecha).apply()
    }

    private fun listaDe(o: JSONObject, nuevo: (String) -> String): Playlist {
        val id = o.getString("id")
        val portada = o.optString("portada").takeIf { it.isNotBlank() }?.let { b64 ->
            runCatching {
                val dir = File(app.filesDir, "playlists").apply { mkdirs() }
                dir.listFiles()?.filter { it.name.startsWith("$id-") }?.forEach { it.delete() }
                File(dir, "$id-${System.currentTimeMillis()}.jpg").apply {
                    writeBytes(Base64.decode(b64, Base64.NO_WRAP))
                }.absolutePath
            }.getOrNull()
        }
        return Playlist(
            id = id,
            nombre = o.optString("nombre"),
            descripcion = o.optString("descripcion"),
            portada = portada,
            canciones = ids(o.optJSONArray("canciones")).map(nuevo).distinct(),
            // Sin nombre de .m3u: al abrir la app se vuelve a exportar con las rutas de ahora.
            m3u = null,
            creada = o.optLong("creada", System.currentTimeMillis()),
            pedidoIA = o.optString("pedidoIA").takeIf { it.isNotBlank() },
        )
    }

    // ------------------------------------------------------------ piezas

    private fun ids(arr: JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }

    private fun documento(uri: Uri): String? = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()

    private fun relativa(raiz: Uri, uri: Uri): String? {
        val base = runCatching { DocumentsContract.getTreeDocumentId(raiz) }.getOrNull() ?: return null
        val suyo = documento(uri) ?: return null
        if (!suyo.startsWith(base)) return null
        return suyo.removePrefix(base).trimStart('/').takeIf { it.isNotBlank() }
    }

    private fun version(): String =
        runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull().orEmpty()

    /** Los valores de unas preferencias, con su tipo, para poder volver a ponerlos. */
    private fun volcar(p: SharedPreferences, solo: Set<String>?): JSONObject = JSONObject().apply {
        p.all.forEach { (k, v) ->
            if (solo != null && k !in solo) return@forEach
            val (t, valor) = when (v) {
                is Boolean -> "b" to v
                is Int -> "i" to v
                is Long -> "l" to v
                is Float -> "f" to v.toDouble()
                is String -> "s" to v
                is Set<*> -> "S" to JSONArray(v.filterIsInstance<String>())
                else -> return@forEach
            }
            put(k, JSONObject().put("t", t).put("v", valor))
        }
    }

    private fun cargar(p: SharedPreferences, o: JSONObject) {
        val e = p.edit()
        o.keys().forEach { k ->
            val x = o.optJSONObject(k) ?: return@forEach
            when (x.optString("t")) {
                "b" -> e.putBoolean(k, x.optBoolean("v"))
                "i" -> e.putInt(k, x.optInt("v"))
                "l" -> e.putLong(k, x.optLong("v"))
                "f" -> e.putFloat(k, x.optDouble("v").toFloat())
                "s" -> e.putString(k, x.optString("v"))
                "S" -> e.putStringSet(k, ids(x.optJSONArray("v")).toSet())
            }
        }
        e.commit()
    }

    companion object {
        private const val FORMATO = 1
        const val CARPETA = "Jinx"
        const val ARCHIVO = "respaldo-jinx.json"
        private const val NUEVO = "respaldo-jinx-nuevo.json"
        private const val PREFS = "viby_respaldo"
        private const val K_ULTIMO = "ultimo"
        private const val K_LISTO = "automatico"
        private const val K_OFRECIDO = "ofrecido"
        private const val CADA_MS = 20 * 60 * 60 * 1000L
        private const val MAX_PORTADA = 3L * 1024 * 1024

        /** Ajustes que viajan enteros (ninguno guarda claves). */
        private val ARCHIVOS_AJUSTES = listOf("viby_jinx", "viby_ajustes", "viby_eq")
        /** De las preferencias generales, solo esto (lo demás es caché o se rehace). */
        private const val PREFS_APP = "viby_prefs"
        private val CLAVES_APP = setOf("artist_aliases", "pb_shuffle", "pb_repeat")

        private val candado = Mutex()

        /** Para el respaldo diario al salir de la app (que no lo corte cerrar la pantalla). */
        private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun respaldarEnSegundoPlano(context: Context) {
            val app = context.applicationContext
            alcance.launch { runCatching { Respaldo(app).respaldarSiToca() } }
        }

        /**
         * Cierra y vuelve a abrir la app, para que todo (la música, las listas, Jinx,
         * el ecualizador) lea lo restaurado desde cero.
         */
        fun reiniciarApp(activity: Activity) {
            val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ?: return
            activity.startActivity(intent)
            activity.finishAffinity()
            Runtime.getRuntime().exit(0)
        }
    }
}
