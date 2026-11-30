package com.sweetcode.viby.data

import com.sweetcode.viby.model.Song
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Qué tan seguido hace travesuras Jinx. */
enum class NivelJinx(
    val etiqueta: String,
    val descripcion: String,
    /** Espera mínima y máxima entre travesuras. */
    val esperaMinMs: Long,
    val esperaMaxMs: Long,
    /** Probabilidad de encadenar otra travesura casi de inmediato. */
    val encadenar: Float,
) {
    TRAVIESO("Travieso", "Una travesura cada minuto, más o menos", 45_000, 80_000, 0f),
    DESQUICIADO("Desquiciado", "Cada 20 a 35 segundos", 18_000, 35_000, 0.1f),
    SHIMMER("Shimmer", "Cada 10 segundos, y se encadenan", 7_000, 14_000, 0.4f),
}

/**
 * Lo que el motor de caos le cuenta a la pantalla, para que reaccione en el momento
 * justo (el flash del drop llega cuando vuelve la música, no cuando empieza).
 */
sealed interface EventoJinx {
    /** Empieza una travesura: se pinta su nombre como grafiti. */
    data class Travesura(val nombre: String) : EventoJinx
    /** Fishbones: la música se corta (la pantalla se oscurece). */
    object Carga : EventoJinx
    /** Fishbones: la música vuelve de golpe (flash, temblor, vibración). */
    object Boom : EventoJinx
    /** Pow-Pow: un disparo del stutter. */
    object Disparo : EventoJinx
    /** Chompers: una mordida de silencio. */
    object Mordida : EventoJinx
    /** Cameo: otra canción se cuela encima. */
    data class CameoInicio(val song: Song) : EventoJinx
    object CameoFin : EventoJinx
}

/**
 * Modo Jinx: el reproductor se suelta a hacer locuras.
 *
 * Objeto de proceso (como [Conectividad] / [CrossfadeAjuste]) para que lo lean por
 * igual la UI y el servicio de audio. No se persiste: arranca apagado en cada
 * sesión —el caos es para cuando se pide, no para llevarse una sorpresa al abrir.
 */
object Jinx {
    private val _activo = MutableStateFlow(false)
    val activo: StateFlow<Boolean> = _activo.asStateFlow()

    private val _nivel = MutableStateFlow(NivelJinx.DESQUICIADO)
    val nivel: StateFlow<NivelJinx> = _nivel.asStateFlow()

    private val _eventos = MutableSharedFlow<EventoJinx>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val eventos: SharedFlow<EventoJinx> = _eventos.asSharedFlow()

    /**
     * Biblioteca visible, para elegir de dónde salen los cameos. La pone el
     * ViewModel; el servicio no sabe qué hay en la biblioteca, solo en la cola.
     */
    @Volatile
    var biblioteca: List<Song> = emptyList()

    fun set(valor: Boolean) { _activo.value = valor }

    fun setNivel(valor: NivelJinx) { _nivel.value = valor }

    fun emitir(evento: EventoJinx) { _eventos.tryEmit(evento) }
}
