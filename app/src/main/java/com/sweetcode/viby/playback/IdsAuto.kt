package com.sweetcode.viby.playback

import java.text.Normalizer
import java.util.Locale

/**
 * Los ids del menú que ve Android Auto, y cómo se leen de vuelta.
 *
 * El coche solo devuelve un id cuando tocas algo, así que el id tiene que decir
 * todo lo necesario para armar la cola: una canción tocada dentro de una lista
 * lleva la lista delante (`lista:pl:<id>|<canción>`), y así suena la lista entera
 * desde esa canción, como en la app.
 *
 * Sin nada de Android, para poder probarlo.
 */
internal object IdsAuto {

    // Pestañas (Android Auto muestra hasta cuatro hijos de la raíz como pestañas).
    const val RAIZ = "jinx:raiz"
    const val PARA_TI = "jinx:parati"
    const val PLAYLISTS = "jinx:playlists"
    const val BIBLIOTECA = "jinx:biblioteca"
    const val CAIMAN = "jinx:caiman"

    // Carpetas dentro de Biblioteca.
    const val ARTISTAS = "jinx:artistas"
    const val ALBUMES = "jinx:albumes"

    /** Toda la biblioteca, en aleatorio. */
    const val TODO_ALEATORIO = "jinx:aleatorio"

    private const val LISTA = "lista:"
    private const val ESTACION = "jinx:es:"
    private const val ALEATORIO = "jinx:az:"
    private const val SEP = '|'

    /** Una lista de canciones de la que se puede armar una cola. */
    enum class TipoLista(val prefijo: String) {
        TODAS("todas"),
        FAVORITOS("favoritos"),
        TOP("top"),
        PLAYLIST("pl:"),
        ARTISTA("ar:"),
        ALBUM("al:"),
        MEZCLA("mz:"),
        BUSQUEDA("bq:"),
    }

    data class Lista(val tipo: TipoLista, val clave: String = "") {
        val id: String get() = LISTA + tipo.prefijo + clave
    }

    /** Lo que significa un id cuando el coche lo devuelve. */
    sealed interface Destino {
        /** Una carpeta fija del menú (pestañas, Artistas, Álbumes). */
        data class Carpeta(val id: String) : Destino
        /** Una lista: se abre como carpeta y, si se reproduce, suena entera. */
        data class DeLista(val lista: Lista) : Destino
        /** Una canción tocada dentro de una lista: suena la lista desde ella. */
        data class Cancion(val lista: Lista, val cancion: String) : Destino
        /** "Aleatorio" de una lista. */
        data class Aleatorio(val lista: Lista) : Destino
        data class Estacion(val slug: String) : Destino
        data object TodoAleatorio : Destino
        /** Cualquier otra cosa: se intenta como id de canción suelto. */
        data class Suelto(val id: String) : Destino
    }

    fun lista(tipo: TipoLista, clave: String = "") = Lista(tipo, limpiar(clave))
    fun cancion(lista: Lista, cancion: String) = "${lista.id}$SEP$cancion"
    fun aleatorio(lista: Lista) = ALEATORIO + lista.id
    fun estacion(slug: String) = ESTACION + slug

    fun leer(id: String): Destino {
        val sep = id.indexOf(SEP)
        if (sep > 0) {
            val lista = leerLista(id.substring(0, sep))
            val cancion = id.substring(sep + 1)
            if (lista != null && cancion.isNotEmpty()) return Destino.Cancion(lista, cancion)
        }
        leerLista(id)?.let { return Destino.DeLista(it) }
        return when {
            id == TODO_ALEATORIO -> Destino.TodoAleatorio
            id.startsWith(ALEATORIO) ->
                leerLista(id.removePrefix(ALEATORIO))?.let { Destino.Aleatorio(it) } ?: Destino.Suelto(id)
            id.startsWith(ESTACION) -> Destino.Estacion(id.removePrefix(ESTACION))
            id in CARPETAS -> Destino.Carpeta(id)
            else -> Destino.Suelto(id)
        }
    }

    private val CARPETAS = setOf(RAIZ, PARA_TI, PLAYLISTS, BIBLIOTECA, CAIMAN, ARTISTAS, ALBUMES)

    private fun leerLista(id: String): Lista? {
        if (!id.startsWith(LISTA)) return null
        val resto = id.removePrefix(LISTA)
        // Las que llevan clave tienen prefijo con ':'; las fijas son el nombre exacto.
        val tipo = TipoLista.entries.firstOrNull { t ->
            if (t.prefijo.endsWith(':')) resto.startsWith(t.prefijo) else resto == t.prefijo
        } ?: return null
        return Lista(tipo, resto.removePrefix(tipo.prefijo))
    }

    /** El separador no puede aparecer dentro de una clave (p. ej. lo que se buscó). */
    private fun limpiar(clave: String) = clave.replace(SEP, ' ')

    // ------------------------------------------------------------- búsqueda

    /** Minúsculas, sin acentos ni signos, espacios simples: "¡Rosalía!" → "rosalia". */
    fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()

    /** ¿Están todas las palabras de [consulta] en [textos]? Vacío no coincide con nada. */
    fun coincide(consulta: String, vararg textos: String): Boolean {
        val palabras = normalizar(consulta).split(' ').filter { it.isNotEmpty() }
        if (palabras.isEmpty()) return false
        val donde = textos.joinToString(" ") { normalizar(it) }
        return palabras.all { it in donde }
    }

    /** ¿Es [consulta] justo este nombre? ("bad bunny" = "Bad Bunny"). */
    fun mismoNombre(consulta: String, nombre: String): Boolean {
        val c = normalizar(consulta)
        return c.isNotEmpty() && c == normalizar(nombre)
    }
}
