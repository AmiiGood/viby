package com.sweetcode.viby.radio

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** El clip de locución que suena ahora, para enseñarlo: "ANUNCIO · Tacos El Pantano". */
data class ClipAlAire(val etiqueta: String, val titulo: String)

/**
 * Puente entre el motor de Caimán FM (vive en el servicio de audio) y la pantalla.
 *
 * Objeto de proceso, como [com.sweetcode.viby.data.Jinx]: el servicio publica qué
 * clip suena y la pantalla le pide "saltar" sin tener que hablar con él por Binder.
 */
object CaimanAlAire {
    private val _clip = MutableStateFlow<ClipAlAire?>(null)
    /** Clip de locución sonando, o null si suena la música. */
    val clip: StateFlow<ClipAlAire?> = _clip.asStateFlow()

    private val _saltar = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val saltar: SharedFlow<Unit> = _saltar.asSharedFlow()

    fun publicar(clip: ClipAlAire?) { _clip.value = clip }

    /** Corta la locución y vuelve a la música de inmediato. */
    fun pedirSaltar() { _saltar.tryEmit(Unit) }
}
