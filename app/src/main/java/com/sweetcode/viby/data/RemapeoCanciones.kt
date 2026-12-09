package com.sweetcode.viby.data

import java.text.Normalizer
import java.util.Locale

/**
 * Al restaurar un respaldo, encuentra cada canción del respaldo en la biblioteca de ahora.
 *
 * El id de una canción es la URI del archivo, y cambia si eliges otra carpeta, si la
 * música pasó a la tarjeta SD o si es otro teléfono. Por eso el respaldo guarda también
 * la ruta y el título/artista, y aquí se busca en este orden:
 * 1. el mismo id (misma carpeta en el mismo teléfono);
 * 2. la misma ruta dentro del almacenamiento, sin el nombre del volumen
 *    ("primary:Music/x.mp3" vale igual que "1A2B-3C4D:Music/x.mp3");
 * 3. la misma ruta dentro de la carpeta de música elegida;
 * 4. el mismo título y artista.
 *
 * Sin nada de Android, para poder probarlo.
 */
object RemapeoCanciones {

    /** Una canción tal como la recuerda el respaldo. */
    data class Ref(
        val id: String,
        /** Id del documento ("primary:Music/Artista/x.mp3"), si se supo. */
        val documento: String? = null,
        /** Ruta dentro de la carpeta de música ("Artista/x.mp3"), si se supo. */
        val relativa: String? = null,
        val titulo: String? = null,
        val artista: String? = null,
    )

    /**
     * Para cada id del respaldo, el id que tiene ahora. Las que no se encuentran no
     * aparecen; si la biblioteca de ahora está vacía, no se encuentra ninguna.
     */
    fun mapa(viejas: Collection<Ref>, actuales: Collection<Ref>): Map<String, String> {
        if (actuales.isEmpty()) return emptyMap()
        val porId = actuales.associateBy { it.id }
        val porRuta = HashMap<String, String>()
        val porRelativa = HashMap<String, String>()
        val porNombre = HashMap<String, String>()
        actuales.forEach { a ->
            sinVolumen(a.documento)?.let { porRuta.putIfAbsent(it, a.id) }
            limpiarRuta(a.relativa)?.let { porRelativa.putIfAbsent(it, a.id) }
            nombre(a.titulo, a.artista)?.let { porNombre.putIfAbsent(it, a.id) }
        }
        val salida = HashMap<String, String>()
        viejas.forEach { v ->
            val nuevo = porId[v.id]?.id
                ?: sinVolumen(v.documento)?.let { porRuta[it] }
                ?: limpiarRuta(v.relativa)?.let { porRelativa[it] }
                ?: nombre(v.titulo, v.artista)?.let { porNombre[it] }
            if (nuevo != null) salida[v.id] = nuevo
        }
        return salida
    }

    /** "primary:Music/X.mp3" → "music/x.mp3". */
    internal fun sinVolumen(documento: String?): String? {
        val d = documento ?: return null
        val i = d.indexOf(':')
        return limpiarRuta(if (i >= 0) d.substring(i + 1) else d)
    }

    private fun limpiarRuta(ruta: String?): String? =
        ruta?.trim('/', ' ')?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    /** Título y artista sin acentos, mayúsculas ni signos. */
    internal fun nombre(titulo: String?, artista: String?): String? {
        val t = normalizar(titulo ?: return null)
        if (t.isEmpty()) return null
        return t + "|" + normalizar(artista.orEmpty())
    }

    private fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
}
