package com.sweetcode.viby.data

import android.content.Context
import com.sweetcode.viby.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Una línea de letra sincronizada: desde qué milisegundo se canta. */
data class LineaLetra(val ms: Long, val texto: String)

/**
 * La letra de una canción. [lineas] vacía = no está sincronizada (solo [texto]).
 */
data class Letra(
    val lineas: List<LineaLetra>,
    val texto: String?,
    val instrumental: Boolean,
) {
    val sincronizada get() = lineas.isNotEmpty()

    /** Índice de la línea que se canta en [ms], o -1 antes de la primera. */
    fun lineaEn(ms: Long): Int {
        if (lineas.isEmpty() || ms < lineas[0].ms) return -1
        var lo = 0
        var hi = lineas.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (lineas[mid].ms <= ms) lo = mid else hi = mid - 1
        }
        return lo
    }
}

/**
 * Letras de LRCLIB (lrclib.net): gratis, sin cuenta y con letras sincronizadas.
 *
 * Se guardan en el teléfono: una vez encontrada, la letra funciona sin internet.
 * Lo que no se encuentra se recuerda unos días para no preguntar en cada canción.
 */
object Letras {

    private const val API = "https://lrclib.net/api"
    private const val NADA_DIAS = 3L

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val memoria = HashMap<String, Letra?>()

    /** La letra de [song], o null si no hay (o no hubo red). */
    suspend fun de(context: Context, song: Song): Letra? = withContext(Dispatchers.IO) {
        synchronized(memoria) { if (memoria.containsKey(song.id)) return@withContext memoria[song.id] }
        val archivo = File(File(context.filesDir, "letras").apply { mkdirs() }, hash(song.id) + ".json")
        leer(archivo)?.let { (letra, vigente) ->
            if (vigente) {
                synchronized(memoria) { memoria[song.id] = letra }
                return@withContext letra
            }
        }
        // Sin red (o con «solo WiFi» en datos) se queda con lo guardado; otra vez será.
        if (!Conectividad.puedeRedPesada()) return@withContext null
        val json = runCatching { buscar(song) }.getOrElse { return@withContext null }
        runCatching {
            archivo.writeText(
                (json ?: JSONObject().put("nada", true)).put("cuando", System.currentTimeMillis()).toString()
            )
        }
        val letra = json?.let(::aLetra)
        synchronized(memoria) { memoria[song.id] = letra }
        letra
    }

    /** Lo guardado y si sigue valiendo (lo «no encontrado» caduca a los pocos días). */
    private fun leer(f: File): Pair<Letra?, Boolean>? {
        if (!f.exists()) return null
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return null
        if (o.optBoolean("nada")) {
            val edad = System.currentTimeMillis() - o.optLong("cuando")
            return null to (edad < TimeUnit.DAYS.toMillis(NADA_DIAS))
        }
        return aLetra(o) to true
    }

    private fun aLetra(o: JSONObject): Letra? {
        val sinc = o.optString("syncedLyrics").takeIf { o.has("syncedLyrics") && !o.isNull("syncedLyrics") }
        val plano = o.optString("plainLyrics").takeIf { o.has("plainLyrics") && !o.isNull("plainLyrics") }
        val instrumental = o.optBoolean("instrumental")
        val lineas = sinc?.let(::parsearLrc).orEmpty()
        val texto = plano?.trim()?.takeIf { it.isNotEmpty() }
            ?: lineas.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.texto }
        if (lineas.isEmpty() && texto == null && !instrumental) return null
        return Letra(lineas, texto, instrumental)
    }

    // --------------------------------------------------------------- búsqueda

    /** El primer resultado con letra, probando de lo más exacto a lo más suelto. */
    private fun buscar(song: Song): JSONObject? {
        val seg = song.durationMs / 1000
        val titulo = limpiarTitulo(song.title)
        val artista = song.artist.trim()
        val artistaPrincipal = primerArtista(artista)

        // 1. Exacta, con álbum y duración (lo que mejor acierta la versión).
        if (song.album.isNotBlank() && seg > 0) {
            get(artista, song.title.trim(), song.album.trim(), seg)?.let { return it }
        }
        // 2. Título limpio (sin «Official Video», «feat.»…), con el artista tal cual
        //    y luego solo el principal («A, B & C» → «A»).
        listOf(artista, artistaPrincipal).distinct().forEach { a ->
            get(a, titulo, null, null)?.let { return it }
        }
        // 3. Búsqueda: la versión con letra sincronizada y duración más parecida.
        mejor(buscarLista(titulo, artistaPrincipal), seg)?.let { return it }
        // 4. Búsqueda libre, para títulos raros.
        return mejor(buscarLibre("$artistaPrincipal $titulo"), seg)
    }

    private fun get(artista: String, titulo: String, album: String?, seg: Long?): JSONObject? {
        if (artista.isBlank() || titulo.isBlank()) return null
        val url = "$API/get".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", artista)
            .addQueryParameter("track_name", titulo)
            .apply {
                album?.let { addQueryParameter("album_name", it) }
                seg?.let { addQueryParameter("duration", it.toString()) }
            }
            .build()
        val cuerpo = pedir(url.toString()) ?: return null
        return JSONObject(cuerpo).takeIf { conLetra(it) }
    }

    private fun buscarLista(titulo: String, artista: String): JSONArray? {
        if (titulo.isBlank()) return null
        val url = "$API/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", titulo)
            .apply { if (artista.isNotBlank()) addQueryParameter("artist_name", artista) }
            .build()
        return pedir(url.toString())?.let(::JSONArray)
    }

    private fun buscarLibre(q: String): JSONArray? {
        if (q.isBlank()) return null
        val url = "$API/search".toHttpUrl().newBuilder().addQueryParameter("q", q).build()
        return pedir(url.toString())?.let(::JSONArray)
    }

    private fun mejor(lista: JSONArray?, seg: Long): JSONObject? {
        lista ?: return null
        val candidatos = (0 until lista.length()).map { lista.getJSONObject(it) }.filter(::conLetra)
        if (candidatos.isEmpty()) return null
        fun distancia(o: JSONObject) = if (seg > 0) abs(o.optDouble("duration", 0.0) - seg) else 0.0
        // Que dure lo mismo importa más que tener sincronía: si no, las líneas no cuadran.
        val cercanos = candidatos.filter { seg <= 0 || distancia(it) <= 4.0 }.ifEmpty { candidatos }
        return cercanos.sortedWith(
            compareByDescending<JSONObject> { tieneSincronia(it) }.thenBy { distancia(it) }
        ).first()
    }

    private fun tieneSincronia(o: JSONObject) =
        o.has("syncedLyrics") && !o.isNull("syncedLyrics") && o.optString("syncedLyrics").isNotBlank()

    private fun conLetra(o: JSONObject) = tieneSincronia(o) || o.optBoolean("instrumental") ||
        (o.has("plainLyrics") && !o.isNull("plainLyrics") && o.optString("plainLyrics").isNotBlank())

    /** El cuerpo de la respuesta, null si no existe (404). Otros fallos lanzan. */
    private fun pedir(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Jinx-Android (reproductor de musica)")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw java.io.IOException("LRCLIB ${r.code}")
            return r.body?.string()
        }
    }

    // --------------------------------------------------------------- utilidades

    private val TIEMPO = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** «[01:23.45] texto» → líneas ordenadas. Una línea puede llevar varios tiempos. */
    fun parsearLrc(lrc: String): List<LineaLetra> {
        val salida = ArrayList<LineaLetra>()
        lrc.lineSequence().forEach { linea ->
            val tiempos = TIEMPO.findAll(linea).toList()
            if (tiempos.isEmpty()) return@forEach
            val texto = linea.substring(tiempos.last().range.last + 1).trim()
            tiempos.forEach { m ->
                val min = m.groupValues[1].toLong()
                val s = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                salida.add(LineaLetra(min * 60_000 + s * 1000 + ms, texto))
            }
        }
        salida.sortBy { it.ms }
        return salida
    }

    private val ADORNOS = Regex(
        """\s*[(\[][^)\]]*\b(official|oficial|video|vídeo|audio|lyrics?|letra|visualizer|visualiser|remaster(ed)?|hd|4k|mv|en vivo|live)\b[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT = Regex("""\s*[(\[]?\s*\b(feat\.?|ft\.?|featuring)\s+[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)

    fun limpiarTitulo(t: String): String {
        val limpio = t.replace(ADORNOS, "").replace(FEAT, "").replace(Regex("\\s+"), " ").trim()
        return limpio.ifBlank { t.trim() }
    }

    private fun primerArtista(a: String): String =
        a.split(Regex("""\s*(,|&|;|/|\sfeat\.?\s|\sft\.?\s|\sx\s)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull { it.isNotBlank() }?.trim() ?: a

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
