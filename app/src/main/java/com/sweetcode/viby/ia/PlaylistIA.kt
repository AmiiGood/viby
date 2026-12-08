package com.sweetcode.viby.ia

import android.content.Context
import com.sweetcode.viby.model.Song
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** Una canción que propuso Claude. */
data class PropuestaIA(val titulo: String, val artista: String, val anio: Int?)

/** Lo que devuelve Claude para un pedido de playlist. */
data class PlaylistPropuesta(
    val nombre: String,
    val descripcion: String,
    val canciones: List<PropuestaIA>,
)

/**
 * Playlists con IA: le pides algo como "éxitos de la década 2000-2010" y Claude arma
 * la lista de canciones. Luego se busca cada una en tu biblioteca y lo que falta se
 * descarga (eso lo coordina [com.sweetcode.viby.ui.PlaylistIAViewModel]).
 */
object PlaylistIA {

    suspend fun proponer(pedido: String, cantidad: Int, biblioteca: List<Song>): PlaylistPropuesta {
        // Una muestra de artistas que ya tienes: con eso Claude puede acertar mejor el
        // gusto cuando el pedido es vago ("algo para correr"), sin mandar toda la lista.
        val artistas = biblioteca.asSequence()
            .map { it.artist.trim() }
            .filter { it.isNotBlank() && !it.equals("Artista desconocido", true) }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(40).joinToString(", ") { it.key }
        val usuario = buildString {
            append("Pedido: ").append(pedido.trim()).append('\n')
            append("Número de canciones: ").append(cantidad).append('\n')
            if (artistas.isNotBlank()) {
                append("Artistas que más escucha (solo como pista de gusto, no te limites a ellos): ")
                append(artistas).append('\n')
            }
        }
        val json = ClaudeIA.json(SISTEMA, usuario, ESQUEMA)
        val lista = json.optJSONArray("canciones") ?: JSONArray()
        val canciones = (0 until lista.length()).mapNotNull { i ->
            val c = lista.optJSONObject(i) ?: return@mapNotNull null
            val t = c.optString("titulo").trim()
            val a = c.optString("artista").trim()
            if (t.isBlank() || a.isBlank()) null
            else PropuestaIA(t, a, c.optInt("anio", 0).takeIf { it in 1900..2100 })
        }.distinctBy { clave(it.artista, it.titulo) }
        if (canciones.isEmpty()) throw ErrorIA("Claude no propuso canciones. Prueba a pedirlo de otra forma.")
        return PlaylistPropuesta(
            nombre = json.optString("nombre").trim().ifBlank { pedido.trim().take(40) },
            descripcion = json.optString("descripcion").trim(),
            canciones = canciones,
        )
    }

    // ------------------------------------------------------------ coincidencias

    /** La canción de tu biblioteca que corresponde a la propuesta, si la tienes. */
    fun enBiblioteca(p: PropuestaIA, biblioteca: List<Song>): Song? =
        biblioteca.firstOrNull { coincide(it, p.artista, p.titulo) }

    fun coincide(song: Song, artista: String, titulo: String): Boolean {
        val tBuscado = palabras(sinAdornos(titulo))
        val tCancion = palabras(sinAdornos(song.title))
        if (tBuscado.isEmpty() || tCancion.isEmpty()) return false
        // El título tiene que estar completo (en cualquier orden) en uno u otro sentido:
        // "Hey Ya!" ≈ "Hey Ya", "Clocks - Remastered" ≈ "Clocks".
        val titulo = tCancion.containsAll(tBuscado) || tBuscado.containsAll(tCancion)
        if (!titulo) return false
        val aBuscado = palabras(artista)
        val aCancion = palabras(song.artist) + palabras(song.title) // "feat." suele ir en el título
        return aBuscado.isEmpty() || aBuscado.any { it in aCancion }
    }

    private fun sinAdornos(t: String): String =
        t.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("(?i)\\s-\\s.*(remaster|version|versión|edit|mix|live|en vivo).*$"), " ")

    private val VACIAS = setOf("the", "el", "la", "los", "las", "de", "and", "y", "feat", "ft", "a")

    private fun palabras(texto: String): Set<String> =
        Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() && it !in VACIAS }
            .toSet()

    private fun clave(a: String, t: String) = palabras(a).sorted().joinToString(" ") + "|" +
        palabras(sinAdornos(t)).sorted().joinToString(" ")

    // ------------------------------------------------------------ Claude

    private val SISTEMA = """
        Eres curador musical de una app de música en español. Armas playlists a partir de
        lo que pide el usuario: una década, un género, un ánimo, una ocasión, un artista…

        Reglas:
        - Solo canciones reales y conocidas, con el título y el artista tal como aparecen
          en las plataformas de música (sin "(Official Video)", sin "Remastered").
        - Si el pedido marca años o una década, respétalos de verdad: el año es el de
          lanzamiento original de la canción.
        - Un artista no debe aparecer más de dos veces salvo que el pedido sea sobre él.
        - Ordena la lista para que fluya bien al escucharla.
        - Da exactamente el número de canciones pedido.
        - El nombre de la playlist: corto y con gancho, en el idioma del pedido.
        - La descripción: una oración que diga qué es la lista.
    """.trimIndent()

    private val ESQUEMA: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "nombre" to mapOf("type" to "string"),
            "descripcion" to mapOf("type" to "string"),
            "canciones" to mapOf(
                "type" to "array",
                "items" to mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "titulo" to mapOf("type" to "string"),
                        "artista" to mapOf("type" to "string"),
                        "anio" to mapOf("type" to "integer"),
                    ),
                    "required" to listOf("titulo", "artista", "anio"),
                    "additionalProperties" to false,
                ),
            ),
        ),
        "required" to listOf("nombre", "descripcion", "canciones"),
        "additionalProperties" to false,
    )
}

/**
 * Canciones de playlists IA que se están descargando: cuando el archivo aparece en tu
 * biblioteca se añade a su lista. Se guarda en disco porque una descarga larga puede
 * terminar con la app cerrada.
 */
data class PendienteIA(
    val lista: String,
    val url: String,
    val titulo: String,
    val artista: String,
    val creado: Long = System.currentTimeMillis(),
)

class PendientesIA(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("viby_playlist_ia", Context.MODE_PRIVATE)

    fun todos(): List<PendienteIA> {
        val arr = runCatching { JSONArray(prefs.getString(K, "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            PendienteIA(
                lista = o.optString("lista"),
                url = o.optString("url"),
                titulo = o.optString("titulo"),
                artista = o.optString("artista"),
                creado = o.optLong("creado"),
            )
        }
    }

    fun guardar(todos: List<PendienteIA>) {
        val arr = JSONArray()
        todos.forEach {
            arr.put(
                JSONObject()
                    .put("lista", it.lista)
                    .put("url", it.url)
                    .put("titulo", it.titulo)
                    .put("artista", it.artista)
                    .put("creado", it.creado)
            )
        }
        prefs.edit().putString(K, arr.toString()).apply()
    }

    fun anadir(nuevos: List<PendienteIA>) = guardar(todos() + nuevos)

    private companion object {
        const val K = "pendientes"
    }
}
