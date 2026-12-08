package com.sweetcode.viby.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.Conectividad
import com.sweetcode.viby.data.MusicRepository
import com.sweetcode.viby.download.DownloadRepository
import com.sweetcode.viby.download.DownloadService
import com.sweetcode.viby.ia.ClavesIA
import com.sweetcode.viby.ia.ErrorIA
import com.sweetcode.viby.ia.PendienteIA
import com.sweetcode.viby.ia.PendientesIA
import com.sweetcode.viby.ia.PlaylistIA
import com.sweetcode.viby.ia.PlaylistPropuesta
import com.sweetcode.viby.ia.PropuestaIA
import com.sweetcode.viby.model.Playlist
import com.sweetcode.viby.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Por dónde va la creación de una playlist con IA. */
sealed interface EstadoPlaylistIA {
    data object Inicio : EstadoPlaylistIA
    data object Pensando : EstadoPlaylistIA

    /** Claude ya propuso; [tenias] marca las que ya están en tu biblioteca (índice → id). */
    data class Propuesta(
        val propuesta: PlaylistPropuesta,
        val tenias: Map<Int, String>,
        /** Lo que escribiste (se guarda con la lista para poder pedir más). */
        val pedido: String = "",
        /** Si es para agregar a una lista que ya existe: cuál y su orden actual. */
        val destino: Playlist? = null,
    ) : EstadoPlaylistIA {
        val faltan: Int get() = propuesta.canciones.size - tenias.size
    }

    data class Buscando(val hechas: Int, val total: Int, val actual: String) : EstadoPlaylistIA

    data class Lista(
        val listaId: String,
        val nombre: String,
        val tenias: Int,
        val descargando: Int,
        val sinEncontrar: List<String>,
        /** Se agregaron a una lista que ya existía (no se creó una nueva). */
        val agregadas: Boolean = false,
    ) : EstadoPlaylistIA

    data class Error(val mensaje: String, val propuesta: Propuesta? = null) : EstadoPlaylistIA
}

/**
 * Creador de playlists con IA. Vive a nivel de la app (como [PlaylistViewModel]) para
 * que la búsqueda de lo que falta siga aunque salgas de la pantalla.
 */
class PlaylistIAViewModel(app: Application) : AndroidViewModel(app) {

    private val descargas = DownloadRepository(app)
    private val musica = MusicRepository(app)
    private val pendientes = PendientesIA(app)

    private val _estado = MutableStateFlow<EstadoPlaylistIA>(EstadoPlaylistIA.Inicio)
    val estado: StateFlow<EstadoPlaylistIA> = _estado.asStateFlow()

    val hayClave: StateFlow<String> = ClavesIA.anthropic

    private var trabajo: Job? = null

    fun pedir(pedido: String, cantidad: Int, biblioteca: List<Song>) {
        if (pedido.isBlank() || trabajo?.isActive == true) return
        if (!ClavesIA.hayClaude) {
            _estado.value = EstadoPlaylistIA.Error("Pon tu API key de Claude en Ajustes para usar esto.")
            return
        }
        if (!Conectividad.puedeRedPesada()) {
            _estado.value = EstadoPlaylistIA.Error(
                "Sin conexión (o estás con datos y activaste \"solo con WiFi\")."
            )
            return
        }
        trabajo = viewModelScope.launch {
            _estado.value = EstadoPlaylistIA.Pensando
            _estado.value = try {
                val propuesta = PlaylistIA.proponer(pedido, cantidad, biblioteca)
                EstadoPlaylistIA.Propuesta(propuesta, coincidencias(propuesta.canciones, biblioteca), pedido.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorIA) {
                EstadoPlaylistIA.Error(e.message ?: "Algo falló con Claude.")
            } catch (e: Exception) {
                EstadoPlaylistIA.Error("Algo falló: ${e.message}")
            }
        }
    }

    /**
     * "Agregar más con IA": pide a Claude [cantidad] canciones que sigan la línea de
     * una lista que ya existe, sin repetir las que tiene.
     */
    fun extender(lista: Playlist, biblioteca: List<Song>, cantidad: Int = 10) {
        if (trabajo?.isActive == true) return
        if (!ClavesIA.hayClaude) {
            _estado.value = EstadoPlaylistIA.Error("Pon tu API key de Claude en Ajustes para usar esto.")
            return
        }
        if (!Conectividad.puedeRedPesada()) {
            _estado.value = EstadoPlaylistIA.Error("Sin conexión (o estás con datos y activaste \"solo con WiFi\").")
            return
        }
        val porId = biblioteca.associateBy { it.id }
        val yaEnLista = lista.canciones.mapNotNull { porId[it] }
        val pedido = lista.pedidoIA
            ?: ("Más canciones que encajen con la playlist «${lista.nombre}»" +
                lista.descripcion.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty())
        trabajo = viewModelScope.launch {
            _estado.value = EstadoPlaylistIA.Pensando
            _estado.value = try {
                val propuesta = PlaylistIA.proponer(pedido, cantidad, biblioteca, yaEnLista)
                    .copy(nombre = lista.nombre, descripcion = lista.descripcion)
                val tenias = coincidencias(propuesta.canciones, biblioteca.filter { it.id !in lista.canciones })
                EstadoPlaylistIA.Propuesta(propuesta, tenias, pedido, destino = lista)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorIA) {
                EstadoPlaylistIA.Error(e.message ?: "Algo falló con Claude.")
            } catch (e: Exception) {
                EstadoPlaylistIA.Error("Algo falló: ${e.message}")
            }
        }
    }

    /** Quita una canción de la propuesta antes de crear la lista. */
    fun quitar(indice: Int) {
        val p = _estado.value as? EstadoPlaylistIA.Propuesta ?: return
        val canciones = p.propuesta.canciones.filterIndexed { i, _ -> i != indice }
        val tenias = p.tenias.mapNotNull { (i, id) ->
            when {
                i < indice -> i to id
                i > indice -> (i - 1) to id
                else -> null
            }
        }.toMap()
        _estado.value = p.copy(propuesta = p.propuesta.copy(canciones = canciones), tenias = tenias)
    }

    /**
     * Crea la lista (o agrega a la que ya existe) con lo que ya tienes y manda a
     * descargar lo demás. Las descargas entran solas al terminar y en el lugar que
     * les dio Claude ([PlaylistViewModel.reconciliarIA]).
     */
    fun crear(
        crearLista: (nombre: String, descripcion: String, pedido: String, ids: List<String>) -> String,
        agregarALista: (listaId: String, ids: List<String>) -> Unit,
    ) {
        val p = _estado.value as? EstadoPlaylistIA.Propuesta ?: return
        if (trabajo?.isActive == true) return
        val faltan = p.propuesta.canciones.indices.filter { it !in p.tenias }
        if (faltan.isNotEmpty()) {
            val problema = when {
                musica.savedFolderUri() == null -> "Primero elige tu carpeta de música: ahí se guardan las descargas."
                !musica.canWriteToFolder() -> "Sin permiso para escribir en tu carpeta de música: vuelve a elegirla."
                !Conectividad.puedeRedPesada() -> "Sin conexión para descargar lo que falta."
                else -> null
            }
            if (problema != null) {
                _estado.value = EstadoPlaylistIA.Error(problema, p)
                return
            }
        }
        val ids = p.propuesta.canciones.indices.mapNotNull { p.tenias[it] }
        val destino = p.destino
        val listaId = if (destino != null) {
            agregarALista(destino.id, ids)
            destino.id
        } else {
            crearLista(p.propuesta.nombre, p.propuesta.descripcion, p.pedido, ids)
        }
        trabajo = viewModelScope.launch {
            val sinEncontrar = mutableListOf<String>()
            // Lugar de cada propuesta: su id si ya la tenías, o la URL de su descarga.
            val lugares = arrayOfNulls<String>(p.propuesta.canciones.size)
            p.tenias.forEach { (i, id) -> lugares[i] = id }
            val encontradas = mutableListOf<Pair<PendienteIA, com.sweetcode.viby.download.SearchResult>>()
            faltan.forEachIndexed { n, i ->
                val c = p.propuesta.canciones[i]
                _estado.value = EstadoPlaylistIA.Buscando(n, faltan.size, "${c.titulo} · ${c.artista}")
                val r = runCatching { descargas.buscarCancion(c.artista, c.titulo) }.getOrNull()
                if (r == null) {
                    sinEncontrar += "${c.titulo} · ${c.artista}"
                } else {
                    lugares[i] = r.url
                    encontradas += PendienteIA(listaId, r.url, c.titulo, c.artista) to r
                }
            }
            if (encontradas.isNotEmpty()) {
                // Primero el orden y los pendientes; después las descargas: así ninguna
                // termina sin que se sepa a qué lista y a qué lugar va.
                val previo = destino?.let { pendientes.orden(it.id) ?: it.canciones }.orEmpty()
                pendientes.guardarOrden(listaId, previo + lugares.filterNotNull())
                pendientes.anadir(encontradas.map { it.first })
                encontradas.forEach { DownloadService.enqueue(getApplication(), it.second) }
            }
            _estado.value = EstadoPlaylistIA.Lista(
                listaId = listaId,
                nombre = p.propuesta.nombre,
                tenias = ids.size,
                descargando = encontradas.size,
                sinEncontrar = sinEncontrar,
                agregadas = destino != null,
            )
        }
    }

    /** Vuelve a la propuesta después de un error al crear (p. ej. faltaba la carpeta). */
    fun volverAPropuesta() {
        (_estado.value as? EstadoPlaylistIA.Error)?.propuesta?.let { _estado.value = it }
    }

    fun reiniciar() {
        if (_estado.value is EstadoPlaylistIA.Buscando) return
        trabajo?.cancel()
        _estado.value = EstadoPlaylistIA.Inicio
    }

    private fun coincidencias(canciones: List<PropuestaIA>, biblioteca: List<Song>): Map<Int, String> {
        val usadas = mutableSetOf<String>()
        return canciones.mapIndexedNotNull { i, c ->
            val s = PlaylistIA.enBiblioteca(c, biblioteca.filter { it.id !in usadas }) ?: return@mapIndexedNotNull null
            usadas += s.id
            i to s.id
        }.toMap()
    }
}
