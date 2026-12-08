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

    /**
     * @param yaEnLista para "Agregar más": las canciones que la lista ya tiene, para que
     * Claude siga en la misma línea sin repetirlas.
     */
    suspend fun proponer(
        pedido: String,
        cantidad: Int,
        biblioteca: List<Song>,
        yaEnLista: List<Song> = emptyList(),
    ): PlaylistPropuesta {
        // Una muestra de artistas que ya tienes: con eso Claude puede acertar mejor el
        // gusto cuando el pedido es vago ("algo para correr"), sin mandar toda la lista.
        val artistas = biblioteca.asSequence()
            .map { it.artist.trim() }
            .filter { it.isNotBlank() && !it.equals("Artista desconocido", true) }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(40).joinToString(", ") { it.key }
        val hoy = java.time.LocalDate.now().format(
            java.time.format.DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", java.util.Locale.forLanguageTag("es-MX"))
        )
        val usuario = buildString {
            append("Fecha de hoy: ").append(hoy).append('\n')
            append("Pedido: ").append(pedido.trim()).append('\n')
            append("Número de canciones: ").append(cantidad).append('\n')
            if (yaEnLista.isNotEmpty()) {
                append("Es para AGREGAR a una playlist que ya existe. Ya tiene estas canciones; ")
                append("no repitas ninguna y propone otras que encajen en la misma línea:\n")
                yaEnLista.take(80).forEach { append("- ").append(it.title).append(" — ").append(it.artist).append('\n') }
            } else if (artistas.isNotBlank()) {
                append("Artistas que más escucha (solo como pista de gusto, no te limites a ellos): ")
                append(artistas).append('\n')
            }
        }
        // Primero con búsqueda en internet (por si el pedido es de algo reciente); si
        // eso no sale o no se entiende la respuesta, la petición de siempre.
        val json = conBusqueda(usuario) ?: ClaudeIA.json(SISTEMA, usuario, ESQUEMA)
        val lista = json.optJSONArray("canciones") ?: JSONArray()
        val canciones = (0 until lista.length()).mapNotNull { i ->
            val c = lista.optJSONObject(i) ?: return@mapNotNull null
            val t = c.optString("titulo").trim()
            val a = c.optString("artista").trim()
            if (t.isBlank() || a.isBlank()) null
            else PropuestaIA(t, a, c.optInt("anio", 0).takeIf { it in 1900..2100 })
        }.distinctBy { clave(it.artista, it.titulo) }
            // Por si Claude repite alguna de la lista a pesar de la instrucción.
            .filterNot { p -> yaEnLista.any { coincide(it, p.artista, p.titulo) } }
        if (canciones.isEmpty()) throw ErrorIA("Claude no propuso canciones. Prueba a pedirlo de otra forma.")
        return PlaylistPropuesta(
            nombre = json.optString("nombre").trim().ifBlank { pedido.trim().take(40) },
            descripcion = json.optString("descripcion").trim(),
            canciones = canciones,
        )
    }

    private suspend fun conBusqueda(usuario: String): JSONObject? {
        val texto = try {
            ClaudeIA.textoConBusqueda(SISTEMA + "\n\n" + CON_BUSQUEDA, usuario)
        } catch (e: ErrorIA) {
            // Un 400 aquí suele ser la búsqueda (p. ej. desactivada en la cuenta): se
            // sigue sin ella. Lo demás (clave, saldo, red) fallaría igual: se avisa.
            if (e.cause is com.anthropic.errors.BadRequestException) return null
            throw e
        }
        val inicio = texto.indexOf('{')
        val fin = texto.lastIndexOf('}')
        if (inicio < 0 || fin <= inicio) return null
        val json = runCatching { JSONObject(texto.substring(inicio, fin + 1)) }.getOrNull() ?: return null
        return json.takeIf { (it.optJSONArray("canciones")?.length() ?: 0) > 0 }
    }

    /**
     * Ordena [actual] según [orden] (lo que propuso Claude). Lo que no está en el
     * orden (lo que añadiste tú a mano) se queda al final, en el orden que tenía.
     */
    fun reordenar(actual: List<String>, orden: List<String>): List<String> {
        val presentes = actual.toSet()
        val enOrden = orden.filter { it in presentes }.distinct()
        val conOrden = enOrden.toSet()
        return enOrden + actual.filter { it !in conOrden }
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
        - Lo que sabes de memoria llega hasta cierta fecha y te paso la fecha de hoy:
          si el pedido toca algo que pudo salir después (un juego, una película, una
          serie, un disco, "lo de este año"), no lo des por inexistente.
    """.trimIndent()

    /** Instrucciones extra cuando Claude puede buscar en internet. */
    private val CON_BUSQUEDA = """
        Puedes buscar en internet. Hazlo solo si el pedido trata de algo reciente o que
        no conoces bien (por ejemplo, el soundtrack de un juego o una película nuevos);
        si lo conoces bien, no busques. Si buscas, usa lo encontrado para elegir
        canciones reales con su título y artista correctos.

        Al final responde SOLO con un objeto JSON, sin texto antes ni después y sin
        bloques de código, con esta forma:
        {"nombre": "...", "descripcion": "...", "canciones": [{"titulo": "...", "artista": "...", "anio": 2008}]}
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

    /** Cuántas canciones siguen bajando para cada lista. */
    fun porLista(): Map<String, Int> = todos().groupingBy { it.lista }.eachCount()

    /**
     * El orden que propuso Claude para una lista: ids de canciones y, para lo que
     * aún baja, su URL. Al llegar cada descarga ocupa su lugar en vez de ir al final.
     */
    fun orden(lista: String): List<String>? {
        val crudo = prefs.getString(K_ORDEN + lista, null) ?: return null
        val arr = runCatching { JSONArray(crudo) }.getOrNull() ?: return null
        return (0 until arr.length()).map { arr.optString(it) }
    }

    fun guardarOrden(lista: String, orden: List<String>) {
        prefs.edit().putString(K_ORDEN + lista, JSONArray(orden).toString()).apply()
    }

    fun borrarOrden(lista: String) {
        prefs.edit().remove(K_ORDEN + lista).apply()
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
        _cambios.value++
    }

    fun anadir(nuevos: List<PendienteIA>) = guardar(todos() + nuevos)

    companion object {
        private const val K = "pendientes"
        private const val K_ORDEN = "orden_"

        private val _cambios = kotlinx.coroutines.flow.MutableStateFlow(0)
        /** Sube cada vez que cambian los pendientes (para refrescar los contadores). */
        val cambios: kotlinx.coroutines.flow.StateFlow<Int> = _cambios
    }
}
