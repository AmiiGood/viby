package com.sweetcode.viby.escritorio

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sweetcode.viby.data.ArtistNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

/** Una canción de tu carpeta. */
data class Cancion(
    /** Ruta relativa a la carpeta de música, con «/»: estable aunque muevas la carpeta. */
    val id: String,
    /** Ruta completa del archivo. */
    val ruta: String,
    val titulo: String,
    val artista: String,
    val album: String,
    val duracionMs: Long,
)

/** Un artista ya unificado ("Bad Bunny feat. Drake" cuenta para los dos). */
data class ArtistaEscritorio(val nombre: String, val clave: String, val canciones: List<Cancion>)

/** Un álbum: canciones con el mismo álbum y artista. */
data class Album(val nombre: String, val artista: String, val canciones: List<Cancion>)

/** Lee tu carpeta de música, con caché para abrir al instante. */
class Biblioteca(private val ajustes: Ajustes) {

    private val _canciones = MutableStateFlow<List<Cancion>>(emptyList())
    val canciones: StateFlow<List<Cancion>> = _canciones.asStateFlow()

    private val _escaneando = MutableStateFlow(false)
    val escaneando: StateFlow<Boolean> = _escaneando.asStateFlow()

    private val cache = Rutas.archivo("biblioteca.json")

    init {
        // jaudiotagger escribe muchísimo en el log por cada etiqueta rara.
        silencio.level = Level.OFF
    }

    /** Lo de la última vez, si es de la misma carpeta. */
    fun cargarCache(): Boolean {
        val carpeta = ajustes.carpeta.valor
        if (carpeta.isBlank() || !cache.exists()) return false
        return runCatching {
            val o = JSONObject(cache.readText())
            if (o.getString("carpeta") != carpeta) return false
            val arr = o.getJSONArray("canciones")
            _canciones.value = (0 until arr.length()).map { i ->
                val c = arr.getJSONObject(i)
                Cancion(
                    id = c.getString("id"),
                    ruta = File(carpeta, c.getString("id")).path,
                    titulo = c.getString("titulo"),
                    artista = c.getString("artista"),
                    album = c.getString("album"),
                    duracionMs = c.getLong("duracion"),
                )
            }
            true
        }.getOrDefault(false)
    }

    /** Vuelve a leer toda la carpeta (lento: abre cada archivo para leer sus etiquetas). */
    suspend fun escanear() = withContext(Dispatchers.IO) {
        val carpeta = ajustes.carpeta.valor.takeIf { it.isNotBlank() }?.let(::File) ?: return@withContext
        if (!carpeta.isDirectory) return@withContext
        _escaneando.value = true
        try {
            val archivos = mutableListOf<File>()
            juntar(carpeta, archivos, raiz = true)
            val lista = archivos.mapNotNull { leer(it, carpeta) }
                .sortedWith(compareBy({ it.artista.lowercase() }, { it.album.lowercase() }, { it.titulo.lowercase() }))
            _canciones.value = lista
            guardarCache(carpeta, lista)
        } finally {
            _escaneando.value = false
        }
    }

    private fun guardarCache(carpeta: File, lista: List<Cancion>) = runCatching {
        val arr = JSONArray()
        lista.forEach { c ->
            arr.put(
                JSONObject().put("id", c.id).put("titulo", c.titulo).put("artista", c.artista)
                    .put("album", c.album).put("duracion", c.duracionMs),
            )
        }
        Rutas.escribir(cache, JSONObject().put("carpeta", carpeta.path).put("canciones", arr).toString())
    }

    private fun juntar(dir: File, out: MutableList<File>, raiz: Boolean) {
        val hijos = dir.listFiles() ?: return
        if (hijos.any { it.name == ".nomedia" }) return
        for (h in hijos) {
            when {
                h.name.startsWith(".") -> Unit
                // La carpeta «Jinx» (respaldo y voz guardada) no tiene canciones.
                h.isDirectory && raiz && h.name == CARPETA_JINX -> Unit
                h.isDirectory -> juntar(h, out, raiz = false)
                h.extension.lowercase() in EXTENSIONES -> out += h
            }
        }
    }

    private fun leer(f: File, raiz: File): Cancion? {
        val id = f.relativeTo(raiz).invariantSeparatorsPath
        val base = f.nameWithoutExtension
        return runCatching {
            val a = AudioFileIO.read(f)
            val tag = a.tag
            fun campo(k: FieldKey) = runCatching { tag?.getFirst(k) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            Cancion(
                id = id,
                ruta = f.path,
                titulo = campo(FieldKey.TITLE) ?: base,
                artista = campo(FieldKey.ARTIST) ?: campo(FieldKey.ALBUM_ARTIST) ?: "Artista desconocido",
                album = campo(FieldKey.ALBUM) ?: "Sin álbum",
                duracionMs = (a.audioHeader?.trackLength ?: 0) * 1000L,
            )
        }.getOrElse {
            // Sin etiquetas legibles: al menos que se pueda escuchar.
            Cancion(id, f.path, base, "Artista desconocido", "Sin álbum", 0L)
        }
    }

    // ------------------------------------------------------------ vistas

    fun artistas(lista: List<Cancion>): List<ArtistaEscritorio> {
        val porId = lista.associateBy { it.id }
        return ArtistNames.agruparEtiquetas(lista.map { it.id to it.artista }).map { g ->
            ArtistaEscritorio(g.nombre, g.clave, g.ids.mapNotNull { porId[it] })
        }
    }

    fun albumes(lista: List<Cancion>): List<Album> =
        lista.groupBy { it.album.lowercase() + "|" + ArtistNames.clave(it.artista) }
            .map { (_, cs) -> Album(cs.first().album, cs.first().artista, cs) }
            .sortedBy { it.nombre.lowercase() }

    // ------------------------------------------------------------ carátulas

    private class Cache(private val max: Int) : LinkedHashMap<String, ImageBitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap?>?) = size > max
    }

    private val chicas = Cache(400)
    private val grandes = Cache(12)

    /** La portada que trae el archivo, cuadrada y reducida (o null si no trae). */
    fun caratula(c: Cancion, grande: Boolean = false): ImageBitmap? {
        val cache = if (grande) grandes else chicas
        synchronized(cache) { if (cache.containsKey(c.id)) return cache[c.id] }
        val lado = if (grande) 640 else 112
        val img = runCatching {
            val bytes = AudioFileIO.read(File(c.ruta)).tag?.firstArtwork?.binaryData ?: return@runCatching null
            val original = Image.makeFromEncoded(bytes)
            val m = minOf(original.width, original.height).toFloat()
            val origen = Rect.makeXYWH((original.width - m) / 2f, (original.height - m) / 2f, m, m)
            val sup = Surface.makeRasterN32Premul(lado, lado)
            sup.canvas.drawImageRect(original, origen, Rect.makeWH(lado.toFloat(), lado.toFloat()), SamplingMode.LINEAR, null, true)
            sup.makeImageSnapshot().toComposeImageBitmap()
        }.getOrNull()
        synchronized(cache) { cache[c.id] = img }
        return img
    }

    companion object {
        const val CARPETA_JINX = "Jinx"
        // Referencia fuerte: si no, Java olvida el nivel del logger.
        private val silencio: Logger = Logger.getLogger("org.jaudiotagger")
        val EXTENSIONES = setOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "wma", "opus")
    }
}
