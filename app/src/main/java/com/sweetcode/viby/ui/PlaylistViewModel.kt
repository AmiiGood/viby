package com.sweetcode.viby.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sweetcode.viby.data.M3uExporter
import com.sweetcode.viby.data.MixCover
import com.sweetcode.viby.data.MusicRepository
import com.sweetcode.viby.data.PlaylistRepository
import com.sweetcode.viby.model.Playlist
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.download.DownloadProgress
import com.sweetcode.viby.download.DownloadRepository
import com.sweetcode.viby.download.DownloadStatus
import com.sweetcode.viby.ia.PendienteIA
import com.sweetcode.viby.ia.PendientesIA
import com.sweetcode.viby.ia.PlaylistIA
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaylistViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = PlaylistRepository(app)
    private val musica = MusicRepository(app)
    private val m3u = M3uExporter(app)
    private val pendientesIA = PendientesIA(app)

    private val _bajando = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Canciones de playlists IA que todavía se están descargando, por lista. */
    val bajando: StateFlow<Map<String, Int>> = _bajando.asStateFlow()

    /** Ya se leyeron las listas del disco (antes de eso no se sabe si una existe). */
    private var cargadas = false

    private val _listas = MutableStateFlow<List<Playlist>>(emptyList())
    val listas: StateFlow<List<Playlist>> = _listas.asStateFlow()

    init {
        viewModelScope.launch {
            PendientesIA.cambios.collect { _bajando.value = pendientesIA.porLista() }
        }
        viewModelScope.launch {
            val guardadas = repo.cargar()
            // Leer el fichero tarda un momento. Si en ese hueco ya se creó algo,
            // se conserva en vez de perderse al llegar lo leído.
            _listas.value = guardadas + _listas.value
            cargadas = true
            // Las listas hechas antes de que existiera la exportación no tienen
            // fichero; se les crea al arrancar y no cuando se vuelvan a tocar.
            guardadas.filter { it.m3u == null }.forEach { sincronizarM3u(it.id) }
        }
    }

    /** Crea una lista y devuelve su id, para poder abrirla al momento. */
    fun crear(nombre: String, canciones: List<String> = emptyList()): String {
        val id = repo.nuevoId()
        aplicar(id) { it + Playlist(id = id, nombre = nombre.trim(), canciones = canciones) }
        return id
    }

    /**
     * Guarda una mezcla como lista: la nombra por sus artistas y le genera una
     * portada en mosaico 2x2. Devuelve el id al momento; la portada llega después
     * (decodificar carátulas tarda) y aparece sola cuando está lista.
     */
    fun crearMezcla(canciones: List<Song>): String {
        val nombre = MixCover.nombrePorArtistas(canciones)
        val id = crear(nombre, canciones.map { it.id })
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                MixCover.bitmapMosaico(getApplication(), canciones)
            } ?: return@launch
            val ruta = repo.guardarPortadaBitmap(id, bmp) ?: return@launch
            aplicar { listas -> listas.map { if (it.id == id) it.copy(portada = ruta) else it } }
        }
        return id
    }

    fun renombrar(id: String, nombre: String, descripcion: String) = aplicar(id) { listas ->
        listas.map {
            if (it.id == id) it.copy(nombre = nombre.trim(), descripcion = descripcion.trim())
            else it
        }
    }

    fun cambiarPortada(id: String, origen: Uri) {
        viewModelScope.launch {
            val ruta = repo.copiarPortada(id, origen) ?: return@launch
            aplicar { listas -> listas.map { if (it.id == id) it.copy(portada = ruta) else it } }
        }
    }

    fun borrar(id: String) {
        val lista = _listas.value.firstOrNull { it.id == id }
        viewModelScope.launch {
            repo.borrarPortada(id)
            // El .m3u se borra con la lista: dejarlo suelto haría que otros
            // reproductores siguieran enseñando algo que ya no existe aquí.
            val raiz = musica.savedFolderUri()
            if (raiz != null && lista?.m3u != null) m3u.borrar(raiz, lista.m3u)
        }
        aplicar { listas -> listas.filterNot { it.id == id } }
    }

    /** Añade canciones evitando duplicados; devuelve cuántas entraron de verdad. */
    fun anadir(id: String, ids: List<String>): Int {
        val lista = _listas.value.firstOrNull { it.id == id } ?: return 0
        val nuevas = ids.filter { it !in lista.canciones }
        if (nuevas.isEmpty()) return 0
        aplicar(id) { listas ->
            listas.map { if (it.id == id) it.copy(canciones = it.canciones + nuevas) else it }
        }
        return nuevas.size
    }

    /**
     * Mete en sus listas las canciones de playlists IA que ya terminaron de bajar.
     * Se llama cada vez que cambia la biblioteca (al acabar una descarga se refresca).
     */
    fun reconciliarIA(songs: List<Song>) {
        if (!cargadas || songs.isEmpty()) return
        val pendientes = pendientesIA.todos()
        if (pendientes.isEmpty()) return
        val porId = songs.associateBy { it.id }
        val estados = DownloadProgress.states.value
        val ahora = System.currentTimeMillis()
        val quedan = mutableListOf<PendienteIA>()
        // Por lista: URL de la descarga → id de la canción que salió de ella.
        val listos = LinkedHashMap<String, MutableMap<String, String>>()
        for (p in pendientes) {
            if (_listas.value.none { it.id == p.lista }) continue // borraste la lista
            val encontrada = DownloadRepository.documentoDe(getApplication(), p.url)?.takeIf { it in porId }
                ?: songs.firstOrNull { PlaylistIA.coincide(it, p.artista, p.titulo) }?.id
            when {
                encontrada != null -> listos.getOrPut(p.lista) { mutableMapOf() }[p.url] = encontrada
                estados[p.url] is DownloadStatus.Error -> Unit // no se pudo bajar: se olvida
                ahora - p.creado > CADUCIDAD_PENDIENTE_MS -> Unit
                else -> quedan += p
            }
        }
        if (quedan.size != pendientes.size) pendientesIA.guardar(quedan)
        val siguenBajando = quedan.map { it.lista }.toSet()
        listos.forEach { (lista, porUrl) ->
            // Cada canción entra en el lugar que le dio Claude, no al final.
            val orden = pendientesIA.orden(lista)?.map { porUrl[it] ?: it }
            aplicar(lista) { listas ->
                listas.map { l ->
                    if (l.id != lista) return@map l
                    val conNuevas = l.canciones + porUrl.values.filter { it !in l.canciones }
                    l.copy(canciones = if (orden != null) PlaylistIA.reordenar(conNuevas, orden) else conNuevas)
                }
            }
            if (orden != null) {
                if (lista in siguenBajando) pendientesIA.guardarOrden(lista, orden)
                else pendientesIA.borrarOrden(lista)
            }
        }
        _bajando.value = pendientesIA.porLista()
    }

    /** Lista creada por la IA: guarda también lo que se pidió (para "Agregar más"). */
    fun crearIA(nombre: String, descripcion: String, pedido: String, canciones: List<String>): String {
        val id = repo.nuevoId()
        aplicar(id) {
            it + Playlist(
                id = id,
                nombre = nombre.trim(),
                descripcion = descripcion.trim(),
                canciones = canciones,
                pedidoIA = pedido.trim().takeIf { p -> p.isNotBlank() },
            )
        }
        return id
    }

    fun quitar(id: String, songId: String) = aplicar(id) { listas ->
        listas.map {
            if (it.id == id) it.copy(canciones = it.canciones.filterNot { c -> c == songId }) else it
        }
    }

    private fun aplicar(exportar: String? = null, cambio: (List<Playlist>) -> List<Playlist>) {
        val nuevas = cambio(_listas.value)
        _listas.value = nuevas
        viewModelScope.launch {
            repo.guardar(nuevas)
            exportar?.let { sincronizarM3u(it) }
        }
    }

    /**
     * Rehace el .m3u de una lista dentro de la carpeta de música.
     *
     * Se escribe en cada cambio en vez de con un botón de exportar: una copia que
     * hay que acordarse de actualizar acaba mintiendo, y el fichero es diminuto.
     */
    private suspend fun sincronizarM3u(id: String) {
        val raiz = musica.savedFolderUri() ?: return
        val lista = _listas.value.firstOrNull { it.id == id } ?: return
        val porId = musica.loadCache(raiz)?.associateBy { it.id } ?: return
        val canciones = lista.canciones.mapNotNull { porId[it] }

        val nombre = m3u.nombreDeFichero(lista.nombre)
        // Al renombrar la lista, el fichero anterior se queda huérfano.
        lista.m3u?.takeIf { it != nombre }?.let { m3u.borrar(raiz, it) }

        val escrito = m3u.exportar(raiz, nombre, lista.nombre, canciones) ?: return
        if (escrito == lista.m3u) return
        // Guardar el nombre real va aparte: pasar por aplicar() volvería a exportar.
        val actualizadas = _listas.value.map { if (it.id == id) it.copy(m3u = escrito) else it }
        _listas.value = actualizadas
        repo.guardar(actualizadas)
    }

    private companion object {
        /** Lo que no bajó en tres días ya no va a bajar solo. */
        const val CADUCIDAD_PENDIENTE_MS = 3L * 24 * 60 * 60 * 1000
    }
}
