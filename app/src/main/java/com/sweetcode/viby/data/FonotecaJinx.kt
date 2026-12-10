package com.sweetcode.viby.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.random.Random

/**
 * La fonoteca de Jinx: los audios que ya se generaron con ElevenLabs, guardados para
 * volver a usarlos sin pagar otra vez.
 *
 * Cada frase buena se guarda con lo que dice y para qué sirve ([AudioGuardado]): la
 * presentación de una canción vuelve a sonar cuando esa canción regresa, y las frases
 * sueltas (sin nombrar canción) sirven para cualquiera. Si se acaban los créditos o
 * dejas de pagar, Jinx sigue con su voz usando lo guardado.
 *
 * Vive en el teléfono y se copia a `Jinx/voz` dentro de tu carpeta de música, así que
 * sobrevive a reinstalar la app: si el teléfono no tiene nada, se recupera de ahí.
 *
 * Objeto de proceso: la usan el servicio de audio y la pantalla de Ajustes.
 */
object FonotecaJinx {

    private const val INDICE = "indice.json"
    private const val CARPETA_MUSICA = "voz"

    private lateinit var app: Context
    private val dir: File by lazy { File(app.filesDir, "fonoteca").apply { mkdirs() } }
    private val candado = Mutex()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var audios: MutableList<AudioGuardado>? = null

    private val _cuantos = MutableStateFlow(0 to 0)
    /** Cuántos audios hay guardados (todos, y de ellos cuántos son frases sueltas). */
    val cuantos: StateFlow<Pair<Int, Int>> = _cuantos.asStateFlow()

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        alcance.launch { candado.withLock { cargar() } }
    }

    /** El audio que toca para este momento, ya marcado como usado. */
    suspend fun elegir(
        tipo: TipoAudio,
        clave: String?,
        franja: Franja,
        radio: Boolean,
        descansoMs: Long,
    ): Pair<AudioGuardado, File>? = candado.withLock {
        val lista = cargar()
        val ahora = System.currentTimeMillis()
        var elegido: AudioGuardado? = null
        var archivo: File? = null
        // Si a un audio le falta su archivo, se descarta y se busca otro.
        while (true) {
            val a = FonotecaSeleccion.elegir(lista, tipo, clave, franja, radio, ahora, descansoMs) ?: break
            val f = File(dir, a.archivo)
            if (f.exists() && f.length() > 0) { elegido = a; archivo = f; break }
            lista.remove(a)
        }
        val a = elegido ?: return@withLock null
        val usado = a.copy(usos = a.usos + 1, ultimo = ahora)
        lista[lista.indexOf(a)] = usado
        guardarIndice(lista)
        usado to archivo!!
    }

    /** Guarda un audio recién generado. [origen] se copia: el original puede borrarse. */
    suspend fun guardar(
        origen: File,
        guion: String,
        tipo: TipoAudio,
        clave: String?,
        franja: Franja?,
        radio: Boolean,
    ) {
        candado.withLock {
            withContext(Dispatchers.IO) {
                val lista = cargar()
                if (lista.any { it.guion == guion && it.clave == clave }) return@withContext
                val nombre = "jinx-${System.currentTimeMillis()}-${Random.nextInt(1000, 9999)}.mp3"
                runCatching { origen.copyTo(File(dir, nombre), overwrite = true) }.getOrNull() ?: return@withContext
                lista += AudioGuardado(
                    archivo = nombre, guion = guion, tipo = tipo, clave = clave,
                    franja = franja, radio = radio, creado = System.currentTimeMillis(),
                )
                guardarIndice(lista)
            }
        }
        alcance.launch { espejar() }
    }

    /** Borra toda la voz guardada, en el teléfono y en la carpeta de música (al cambiar de voz). */
    suspend fun borrarTodo() = candado.withLock {
        withContext(Dispatchers.IO) {
            val lista = cargar()
            lista.clear()
            dir.listFiles()?.forEach { it.delete() }
            guardarIndice(lista)
            runCatching { carpetaVoz(crear = false)?.delete() }
            // Que no intente traer de vuelta lo que se acaba de borrar.
            intentoRecuperar = System.currentTimeMillis()
        }
    }

    // ------------------------------------------------------------ disco

    private suspend fun cargar(): MutableList<AudioGuardado> {
        audios?.takeIf { it.isNotEmpty() || System.currentTimeMillis() - intentoRecuperar < REINTENTO_MS }
            ?.let { return it }
        val lista = audios ?: withContext(Dispatchers.IO) {
            leerIndice(File(dir, INDICE).takeIf { it.exists() }?.readText()).toMutableList()
        }
        audios = lista
        // Vacía: quizá se reinstaló la app. Se mira la carpeta de música (de nuevo cada
        // tanto, por si aún no habías elegido la carpeta).
        if (lista.isEmpty()) {
            intentoRecuperar = System.currentTimeMillis()
            recuperar(lista)
        }
        contar(lista)
        return lista
    }

    private var intentoRecuperar = 0L
    private const val REINTENTO_MS = 10 * 60_000L

    private suspend fun guardarIndice(lista: List<AudioGuardado>) = withContext(Dispatchers.IO) {
        runCatching { File(dir, INDICE).writeText(indice(lista)) }
        contar(lista)
    }

    private fun contar(lista: List<AudioGuardado>) {
        _cuantos.value = lista.size to lista.count { it.tipo.generico }
    }

    private fun indice(lista: List<AudioGuardado>): String = JSONArray().apply {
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

    private fun leerIndice(texto: String?): List<AudioGuardado> {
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

    // ------------------------------------------------- copia en la carpeta de música

    private fun carpetaVoz(crear: Boolean): DocumentFile? {
        val repo = MusicRepository(app)
        val raiz = repo.savedFolderUri() ?: return null
        if (crear && !repo.canWriteToFolder()) return null
        val root = DocumentFile.fromTreeUri(app, raiz) ?: return null
        val jinx = root.findFile(Respaldo.CARPETA)?.takeIf { it.isDirectory }
            ?: if (crear) root.createDirectory(Respaldo.CARPETA) else null
        return jinx?.let { j ->
            j.findFile(CARPETA_MUSICA)?.takeIf { it.isDirectory }
                ?: if (crear) j.createDirectory(CARPETA_MUSICA) else null
        }
    }

    /** Copia a la carpeta de música lo que aún no está allí, y el índice. */
    private suspend fun espejar() = candado.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val lista = audios ?: return@runCatching
                val voz = carpetaVoz(crear = true) ?: return@runCatching
                if (voz.findFile(".nomedia") == null) voz.createFile("application/octet-stream", ".nomedia")
                val hay = voz.listFiles().mapNotNullTo(HashSet()) { it.name }
                lista.filter { it.archivo !in hay }.forEach { a ->
                    val local = File(dir, a.archivo).takeIf { it.exists() } ?: return@forEach
                    val destino = voz.createFile("audio/mpeg", a.archivo) ?: return@forEach
                    app.contentResolver.openOutputStream(destino.uri, "wt")?.use { out ->
                        local.inputStream().use { it.copyTo(out) }
                    }
                }
                val idx = voz.findFile(INDICE) ?: voz.createFile("application/json", INDICE) ?: return@runCatching
                app.contentResolver.openOutputStream(idx.uri, "wt")?.use { it.write(indice(lista).toByteArray()) }
            }
        }
    }

    /** Con el teléfono vacío (app reinstalada), trae la fonoteca de la carpeta de música. */
    private suspend fun recuperar(lista: MutableList<AudioGuardado>) = withContext(Dispatchers.IO) {
        runCatching {
            val voz = carpetaVoz(crear = false) ?: return@runCatching
            val idx = voz.findFile(INDICE) ?: return@runCatching
            val texto = app.contentResolver.openInputStream(idx.uri)?.use { it.readBytes().decodeToString() }
            val guardados = leerIndice(texto)
            if (guardados.isEmpty()) return@runCatching
            val archivos = voz.listFiles().associateBy { it.name }
            guardados.forEach { a ->
                val origen = archivos[a.archivo] ?: return@forEach
                val local = File(dir, a.archivo)
                app.contentResolver.openInputStream(origen.uri)?.use { entrada ->
                    local.outputStream().use { entrada.copyTo(it) }
                }
                if (local.exists()) lista += a
            }
            File(dir, INDICE).writeText(indice(lista))
        }
    }
}
