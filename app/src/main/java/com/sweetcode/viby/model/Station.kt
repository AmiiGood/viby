package com.sweetcode.viby.model

/**
 * Lo que suena cuando se escucha Caimán FM: la estación y la radio real que la
 * alimenta en este momento.
 *
 * A diferencia de [Song], no tiene duración ni permite buscar dentro: es un stream
 * continuo. La UI usa eso para esconder la barra de progreso y los controles que
 * no aplican.
 */
data class Station(
    /** mediaId en el reproductor: `caiman:<slug>:<radioId>`. */
    val id: String,
    val slug: String,
    /** Nombre de la estación de Caimán FM ("Pantano Pop"). */
    val name: String,
    val streamUrl: String,
    /** Portada de la estación; vacío si no tiene. */
    val faviconUrl: String,
    /** Radio real que suena ahora ("LOS40 Classic"): la música es de ellos. */
    val radio: String,
    val lema: String,
    val locutor: String,
    /** Página de la radio que suena, para darle crédito. */
    val sitio: String?,
) {
    /** Línea secundaria: "LOS40 Classic · Pop en español de los 80 y 90". */
    val subtitle: String
        get() = listOf(radio, lema).filter { it.isNotBlank() }.joinToString(" · ")
}
