package com.sweetcode.viby.data

import com.sweetcode.viby.model.Song

/** Un artista de la biblioteca, ya unificado. */
data class Artista(
    /** Forma que se muestra: la variante más común de las que hay en las etiquetas. */
    val nombre: String,
    /** Clave estable para navegar y comparar. */
    val clave: String,
    val canciones: List<Song>,
    /** Otros nombres que el usuario unió a este, para poder mostrarlos y deshacerlo. */
    val unidos: List<String> = emptyList(),
)

/**
 * Agrupa las canciones por artista real.
 *
 * Una canción de "A feat. B" aparece bajo A y bajo B, como en cualquier
 * servicio de streaming.
 */
fun ArtistNames.agrupar(songs: List<Song>, alias: Map<String, String> = emptyMap()): List<Artista> {
    val porId = songs.associateBy { it.id }
    return agruparEtiquetas(songs.map { it.id to it.artist }, alias).map { g ->
        Artista(
            nombre = g.nombre,
            clave = g.clave,
            canciones = g.ids.mapNotNull { porId[it] },
            unidos = g.unidos,
        )
    }
}

