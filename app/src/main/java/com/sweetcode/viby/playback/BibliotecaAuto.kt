package com.sweetcode.viby.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.sweetcode.viby.data.ArtistNames
import com.sweetcode.viby.data.agrupar
import com.sweetcode.viby.data.Artista
import com.sweetcode.viby.data.Historial
import com.sweetcode.viby.data.Mezcla
import com.sweetcode.viby.data.MixGenerator
import com.sweetcode.viby.data.MusicRepository
import com.sweetcode.viby.data.PlaylistRepository
import com.sweetcode.viby.data.coverThumbFile
import com.sweetcode.viby.model.Playlist
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.playback.IdsAuto.Destino
import com.sweetcode.viby.playback.IdsAuto.TipoLista
import com.sweetcode.viby.radio.CaimanApi
import com.sweetcode.viby.radio.EstacionCaiman
import com.sweetcode.viby.radio.NowPlayingArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * La biblioteca tal como la ve Android Auto: el menú del coche y lo que suena al
 * tocar algo.
 *
 * Lee lo mismo que la app (la caché del escaneo, las ocultas, favoritos, playlists,
 * historial y las estaciones de Caimán FM), pero desde el servicio: en el coche la
 * app no está abierta.
 */
internal class BibliotecaAuto(private val context: Context) {

    private val repo = MusicRepository(context)
    private val playlists = PlaylistRepository(context)
    private val caiman = CaimanApi(context)
    private val logos = NowPlayingArtwork(context)
    private val candado = Mutex()

    @Volatile private var foto: Foto? = null

    data class Album(val clave: String, val nombre: String, val artista: String, val canciones: List<Song>)

    /** Todo lo que hace falta para el menú, leído de una vez. */
    class Foto(
        val canciones: List<Song>,
        val porId: Map<String, Song>,
        val favoritos: List<Song>,
        val top: List<Song>,
        val playlists: List<Playlist>,
        val artistas: List<Artista>,
        val albumes: List<Album>,
        val mezclas: List<Mezcla>,
        val estaciones: List<EstacionCaiman>,
        val hecha: Long = System.currentTimeMillis(),
    )

    /** La foto de la biblioteca; se rehace si es vieja o si se pide [fresca]. */
    suspend fun foto(fresca: Boolean = false): Foto = candado.withLock {
        foto?.takeIf { !fresca && System.currentTimeMillis() - it.hecha < VIGENCIA_MS }
            ?: cargar().also { foto = it }
    }

    private suspend fun cargar(): Foto = withContext(Dispatchers.IO) {
        val ocultas = repo.loadHidden()
        val canciones = repo.savedFolderUri()?.let { repo.loadCache(it) }.orEmpty()
            .filter { it.id !in ocultas }
        val porId = canciones.associateBy { it.id }
        val favIds = repo.loadFavorites()
        val desde = System.currentTimeMillis() - TOP_DIAS * 24 * 60 * 60 * 1000L
        val top = runCatching { Historial(context).leerTodo() }.getOrDefault(emptyList())
            .filter { it.inicio >= desde && it.id in porId }
            .groupingBy { it.id }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(TOP_MAX)
            .mapNotNull { porId[it.key] }
        val albumes = canciones
            .filter { it.album.isNotBlank() && it.album != ALBUM_DESCONOCIDO }
            .groupBy { ArtistNames.clave(it.album) }
            .filterKeys { it.isNotEmpty() }
            .map { (clave, cs) ->
                Album(
                    clave = clave,
                    nombre = cs.first().album,
                    artista = cs.groupingBy { it.artist }.eachCount().maxBy { it.value }.key,
                    canciones = cs,
                )
            }
            .sortedBy { it.nombre.lowercase() }
        Foto(
            canciones = canciones,
            porId = porId,
            favoritos = canciones.filter { it.id in favIds },
            top = top,
            playlists = playlists.cargar().filter { p -> p.canciones.any { it in porId } },
            artistas = ArtistNames.agrupar(canciones, repo.loadArtistAliases())
                .sortedBy { it.nombre.lowercase() },
            albumes = albumes,
            mezclas = MixGenerator.generar(canciones, favIds, semillaSorpresa = System.currentTimeMillis()),
            estaciones = caiman.estacionesGuardadas(),
        )
    }

    /** Baja a disco los logos de las estaciones para poder enseñarlos en el coche. */
    suspend fun prepararLogos() {
        caiman.estacionesGuardadas().forEach { e -> e.portada?.let { logos.logo(it) } }
    }

    // ------------------------------------------------------------------ menú

    fun raiz(): MediaItem = carpeta(IdsAuto.RAIZ, "Jinx", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** Los hijos de [id], o null si no existe. [paquete] es quien pide (para las carátulas). */
    suspend fun hijos(id: String, paquete: String): List<MediaItem>? {
        val f = foto()
        val arte = Arte(paquete)
        return when (val d = IdsAuto.leer(id)) {
            is Destino.Carpeta -> when (d.id) {
                IdsAuto.RAIZ -> listOf(
                    carpeta(IdsAuto.PARA_TI, "Para ti", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, estilo = GRID),
                    carpeta(IdsAuto.PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    carpeta(IdsAuto.BIBLIOTECA, "Biblioteca", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    carpeta(IdsAuto.CAIMAN, "Caimán FM", MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS, estilo = GRID),
                )
                IdsAuto.PARA_TI -> paraTi(f, arte)
                IdsAuto.PLAYLISTS -> f.playlists.map { p ->
                    val l = IdsAuto.lista(TipoLista.PLAYLIST, p.id)
                    val canciones = cancionesDe(f, l)
                    carpeta(
                        l.id, p.nombre, MediaMetadata.MEDIA_TYPE_PLAYLIST,
                        subtitulo = cuantas(canciones.size),
                        arte = p.portada?.let { File(it) }?.let(arte::de) ?: arte.de(canciones.firstOrNull()),
                    )
                }
                IdsAuto.BIBLIOTECA -> buildList {
                    add(accion(IdsAuto.TODO_ALEATORIO, "Todo en aleatorio", cuantas(f.canciones.size)))
                    add(carpeta(IdsAuto.ARTISTAS, "Artistas", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS))
                    add(carpeta(IdsAuto.ALBUMES, "Álbumes", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, estilo = GRID))
                    val todas = IdsAuto.lista(TipoLista.TODAS)
                    add(carpeta(todas.id, "Canciones", MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitulo = cuantas(f.canciones.size)))
                }
                IdsAuto.ARTISTAS -> f.artistas.map { a ->
                    carpeta(
                        IdsAuto.lista(TipoLista.ARTISTA, a.clave).id, a.nombre, MediaMetadata.MEDIA_TYPE_ARTIST,
                        subtitulo = cuantas(a.canciones.size), arte = arte.de(a.canciones.firstOrNull()),
                    )
                }
                IdsAuto.ALBUMES -> f.albumes.map { a ->
                    carpeta(
                        IdsAuto.lista(TipoLista.ALBUM, a.clave).id, a.nombre, MediaMetadata.MEDIA_TYPE_ALBUM,
                        subtitulo = a.artista, arte = arte.de(a.canciones.firstOrNull()),
                    )
                }
                IdsAuto.CAIMAN -> f.estaciones.map { e -> estacion(e, arte) }
                else -> null
            }
            is Destino.DeLista -> {
                val canciones = cancionesDe(f, d.lista)
                if (canciones.isEmpty() && d.lista.tipo != TipoLista.FAVORITOS && d.lista.tipo != TipoLista.TOP) {
                    null
                } else buildList {
                    // Una lista larga se agradece poder ponerla revuelta sin bajar.
                    if (canciones.size > 1) add(accion(IdsAuto.aleatorio(d.lista), "Aleatorio", cuantas(canciones.size)))
                    canciones.take(MAX_LISTA).forEach { add(cancion(it, d.lista, arte)) }
                }
            }
            else -> null
        }
    }

    private fun paraTi(f: Foto, arte: Arte): List<MediaItem> = buildList {
        if (f.canciones.isNotEmpty()) add(radioJinx(arte))
        if (f.top.isNotEmpty()) {
            val l = IdsAuto.lista(TipoLista.TOP)
            add(carpeta(l.id, "Lo que más escuchas", MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitulo = "Últimos $TOP_DIAS días", arte = arte.de(f.top.first()), jugable = true))
        }
        if (f.favoritos.isNotEmpty()) {
            val l = IdsAuto.lista(TipoLista.FAVORITOS)
            add(carpeta(l.id, "Favoritos", MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitulo = cuantas(f.favoritos.size), arte = arte.de(f.favoritos.first()), jugable = true))
        }
        f.mezclas.forEach { m ->
            // Las mezclas se tocan y suenan: en el coche no hace falta ver la lista.
            add(
                item(
                    IdsAuto.lista(TipoLista.MEZCLA, m.id).id, m.titulo, m.subtitulo,
                    MediaMetadata.MEDIA_TYPE_PLAYLIST, jugable = true, navegable = false,
                    arte = arte.de(m.canciones.firstOrNull()),
                )
            )
        }
        if (size <= 1) add(accion(IdsAuto.TODO_ALEATORIO, "Todo en aleatorio", cuantas(f.canciones.size)))
    }

    suspend fun item(id: String, paquete: String): MediaItem? {
        if (id == IdsAuto.RAIZ) return raiz()
        if (id == RadioJinx.ID) return radioJinx(Arte(paquete))
        val f = foto()
        val arte = Arte(paquete)
        return when (val d = IdsAuto.leer(id)) {
            is Destino.Cancion -> f.porId[d.cancion]?.let { cancion(it, d.lista, arte) }
            is Destino.Estacion -> f.estaciones.firstOrNull { it.slug == d.slug }?.let { estacion(it, arte) }
            is Destino.Suelto -> f.porId[d.id]?.toMediaItem()
            else -> hijos(IdsAuto.RAIZ, paquete).orEmpty().firstOrNull { it.mediaId == id }
        }
    }

    // ------------------------------------------------------------- búsqueda

    /** Lo que sale al buscar con el teclado del coche. */
    suspend fun buscar(consulta: String, paquete: String): List<MediaItem> {
        val f = foto()
        val arte = Arte(paquete)
        val l = IdsAuto.lista(TipoLista.BUSQUEDA, consulta)
        return buildList {
            f.estaciones.filter { IdsAuto.coincide(consulta, it.nombre, it.lema) }.forEach { add(estacion(it, arte)) }
            f.playlists.filter { IdsAuto.coincide(consulta, it.nombre) }.forEach { p ->
                add(carpeta(IdsAuto.lista(TipoLista.PLAYLIST, p.id).id, p.nombre, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitulo = "Playlist"))
            }
            f.artistas.filter { IdsAuto.coincide(consulta, it.nombre) }.take(5).forEach { a ->
                add(carpeta(IdsAuto.lista(TipoLista.ARTISTA, a.clave).id, a.nombre, MediaMetadata.MEDIA_TYPE_ARTIST, subtitulo = "Artista", arte = arte.de(a.canciones.firstOrNull())))
            }
            cancionesDe(f, l).forEach { add(cancion(it, l, arte)) }
        }
    }

    private fun buscarCanciones(f: Foto, consulta: String): List<Song> {
        val enTitulo = f.canciones.filter { IdsAuto.coincide(consulta, it.title) }
        val resto = f.canciones.filter { it !in enTitulo && IdsAuto.coincide(consulta, it.title, it.artist, it.album) }
        return (enTitulo + resto).take(MAX_BUSQUEDA)
    }

    // ------------------------------------------------------- qué suena al tocar

    /**
     * Convierte lo que pidió el coche en la cola de verdad. Null si no hay nada
     * que sonar. [aleatorio] es el modo de la app: una lista tocada se revuelve
     * igual que si la hubieras tocado en el teléfono.
     */
    suspend fun paraSonar(item: MediaItem, aleatorio: Boolean): Cola? {
        val f = foto()
        val consulta = item.requestMetadata.searchQuery?.toString()
        if (item.mediaId.isEmpty() && consulta != null) return porVoz(f, consulta)
        return when (val d = IdsAuto.leer(item.mediaId)) {
            is Destino.Cancion -> {
                val lista = cancionesDe(f, d.lista).ifEmpty { listOfNotNull(f.porId[d.cancion]) }
                val i = lista.indexOfFirst { it.id == d.cancion }.coerceAtLeast(0)
                if (aleatorio) colaRevuelta(lista, i) else Cola.de(lista, i)
            }
            is Destino.DeLista -> cancionesDe(f, d.lista).let { if (aleatorio) colaRevuelta(it, 0) else Cola.de(it, 0) }
            is Destino.Aleatorio -> Cola.de(cancionesDe(f, d.lista).shuffled(), 0)
            Destino.TodoAleatorio -> Cola.de(f.canciones.shuffled(), 0)
            is Destino.Estacion -> f.estaciones.firstOrNull { it.slug == d.slug }
                ?.let { e -> Cola(e.radios.map { e.toMediaItem(it) }, 0) }
            is Destino.Suelto -> f.porId[d.id]?.let { Cola.de(listOf(it), 0) }
            is Destino.Carpeta -> null
        }
    }

    /** Lo que se añade a la cola (sin expandir listas: una canción es una canción). */
    suspend fun paraAnadir(item: MediaItem): List<MediaItem> {
        val f = foto()
        return when (val d = IdsAuto.leer(item.mediaId)) {
            is Destino.Cancion -> listOfNotNull(f.porId[d.cancion]?.toMediaItem())
            is Destino.Suelto -> listOfNotNull(f.porId[d.id]?.toMediaItem())
            else -> paraSonar(item, aleatorio = false)?.items.orEmpty()
        }
    }

    /**
     * "Ok Google, pon … en Jinx". Primero lo que tiene nombre propio (estación,
     * playlist, artista, álbum) y, si no, las canciones que coincidan.
     */
    private fun porVoz(f: Foto, consulta: String): Cola? {
        if (IdsAuto.normalizar(consulta).isEmpty()) return Cola.de(f.canciones.shuffled(), 0)
        f.estaciones.firstOrNull { IdsAuto.mismoNombre(consulta, it.nombre) }
            ?.let { e -> return Cola(e.radios.map { e.toMediaItem(it) }, 0) }
        f.playlists.firstOrNull { IdsAuto.mismoNombre(consulta, it.nombre) }
            ?.let { return Cola.de(cancionesDe(f, IdsAuto.lista(TipoLista.PLAYLIST, it.id)), 0) }
        f.artistas.firstOrNull { IdsAuto.mismoNombre(consulta, it.nombre) }
            ?.let { return Cola.de(it.canciones.shuffled(), 0) }
        f.albumes.firstOrNull { IdsAuto.mismoNombre(consulta, it.nombre) }
            ?.let { return Cola.de(it.canciones, 0) }
        f.estaciones.firstOrNull { IdsAuto.coincide(consulta, it.nombre) }
            ?.let { e -> return Cola(e.radios.map { e.toMediaItem(it) }, 0) }
        f.artistas.firstOrNull { IdsAuto.coincide(consulta, it.nombre) }
            ?.let { return Cola.de(it.canciones.shuffled(), 0) }
        return buscarCanciones(f, consulta).takeIf { it.isNotEmpty() }?.let { Cola.de(it, 0) }
    }

    /** Lo último que sonaba, para reanudar al subir al coche. */
    suspend fun ultimaCola(): Pair<Cola, Long>? {
        val f = foto()
        val pb = repo.loadPlayback() ?: return null
        val canciones = pb.ids.mapNotNull { f.porId[it] }
        if (canciones.isEmpty()) return null
        val i = pb.index.coerceIn(0, canciones.lastIndex)
        // Si alguna desapareció, el índice guardado puede apuntar a otra canción.
        val pos = if (canciones.getOrNull(i)?.id == pb.ids.getOrNull(pb.index)) pb.positionMs else 0L
        return Cola.de(canciones, i) to pos
    }

    fun aleatorioGuardado(): Boolean = repo.loadShuffle()

    private fun colaRevuelta(lista: List<Song>, primera: Int): Cola {
        if (lista.isEmpty()) return Cola(emptyList(), 0)
        val resto = lista.toMutableList()
        val p = resto.removeAt(primera.coerceIn(0, lista.lastIndex))
        return Cola.de(listOf(p) + resto.shuffled(), 0)
    }

    data class Cola(val items: List<MediaItem>, val inicio: Int) {
        companion object {
            fun de(canciones: List<Song>, inicio: Int) = Cola(canciones.map { it.toMediaItem() }, inicio)
        }
    }

    private fun cancionesDe(f: Foto, l: IdsAuto.Lista): List<Song> = when (l.tipo) {
        TipoLista.TODAS -> f.canciones
        TipoLista.FAVORITOS -> f.favoritos
        TipoLista.TOP -> f.top
        TipoLista.PLAYLIST -> f.playlists.firstOrNull { it.id == l.clave }?.canciones?.mapNotNull { f.porId[it] }.orEmpty()
        TipoLista.ARTISTA -> f.artistas.firstOrNull { it.clave == l.clave }?.canciones.orEmpty()
        TipoLista.ALBUM -> f.albumes.firstOrNull { it.clave == l.clave }?.canciones.orEmpty()
        TipoLista.MEZCLA -> f.mezclas.firstOrNull { it.id == l.clave }?.canciones.orEmpty()
        TipoLista.BUSQUEDA -> buscarCanciones(f, l.clave)
    }

    // ----------------------------------------------------------- piezas

    private fun cancion(s: Song, lista: IdsAuto.Lista, arte: Arte): MediaItem =
        item(IdsAuto.cancion(lista, s.id), s.title, s.artist, MediaMetadata.MEDIA_TYPE_MUSIC, jugable = true, navegable = false, arte = arte.de(s))

    private fun estacion(e: EstacionCaiman, arte: Arte): MediaItem =
        item(
            IdsAuto.estacion(e.slug), e.nombre, e.lema.ifBlank { "Caimán FM" },
            MediaMetadata.MEDIA_TYPE_RADIO_STATION, jugable = true, navegable = false,
            arte = e.portada?.let { logos.logoGuardado(it) }?.let(arte::de),
        )

    /** La estación sin fin: la arma el servicio al tocarla (ver [RadioJinx]). */
    private fun radioJinx(arte: Arte): MediaItem = item(
        RadioJinx.ID, RadioJinx.NOMBRE, "Tu música, elegida y presentada por Jinx",
        MediaMetadata.MEDIA_TYPE_RADIO_STATION, jugable = true, navegable = false,
        arte = portadaRadio()?.let(arte::de),
    )

    /** Portada de Radio Jinx para el coche: el rayo sobre el degradado neón, dibujada una vez. */
    private fun portadaRadio(): File? {
        val archivo = File(File(context.filesDir, "radio_art").apply { mkdirs() }, "radio_jinx_v1.png")
        if (archivo.exists()) return archivo
        return runCatching {
            val lado = 512
            val bmp = android.graphics.Bitmap.createBitmap(lado, lado, android.graphics.Bitmap.Config.ARGB_8888)
            val lienzo = android.graphics.Canvas(bmp)
            val pintura = android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(
                    0f, 0f, lado.toFloat(), lado.toFloat(),
                    intArrayOf(0xFFFF2D95.toInt(), 0xFFB44CFF.toInt(), 0xFF00E5FF.toInt()), null,
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            lienzo.drawRect(0f, 0f, lado.toFloat(), lado.toFloat(), pintura)
            androidx.core.content.ContextCompat.getDrawable(context, com.sweetcode.viby.R.drawable.ic_jinx_rayo)?.mutate()?.apply {
                setTint(0xFF07030A.toInt())
                val m = lado / 5
                setBounds(m, m, lado - m, lado - m)
                draw(lienzo)
            }
            archivo.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            archivo
        }.getOrNull()
    }

    private fun accion(id: String, titulo: String, subtitulo: String?): MediaItem =
        item(id, titulo, subtitulo, MediaMetadata.MEDIA_TYPE_PLAYLIST, jugable = true, navegable = false)

    private fun carpeta(
        id: String, titulo: String, tipo: Int,
        subtitulo: String? = null, arte: Uri? = null, estilo: Int? = null, jugable: Boolean = false,
    ): MediaItem = item(id, titulo, subtitulo, tipo, jugable = jugable, navegable = true, arte = arte, estilo = estilo)

    private fun item(
        id: String, titulo: String, subtitulo: String?, tipo: Int,
        jugable: Boolean, navegable: Boolean, arte: Uri? = null, estilo: Int? = null,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(titulo)
                .setSubtitle(subtitulo)
                .setArtist(subtitulo)
                .setArtworkUri(arte)
                .setIsPlayable(jugable)
                .setIsBrowsable(navegable)
                .setMediaType(tipo)
                .apply {
                    if (estilo != null) setExtras(Bundle().apply {
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, estilo)
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, estilo)
                    })
                }
                .build()
        )
        .build()

    private fun cuantas(n: Int) = if (n == 1) "1 canción" else "$n canciones"

    /**
     * Carátulas para el coche. Android Auto vive en otro proceso y no puede leer
     * los archivos de la app: se le da un content:// del FileProvider y permiso de
     * lectura solo a quien pidió el menú.
     */
    private inner class Arte(private val paquete: String) {
        fun de(s: Song?): Uri? = s?.let { de(coverThumbFile(context, it.id)) }

        fun de(file: File): Uri? {
            if (!file.exists()) return null
            return runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).also { uri ->
                    if (paquete.isNotEmpty() && paquete != context.packageName) {
                        context.grantUriPermission(paquete, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }.getOrNull()
        }
    }

    companion object {
        /** Cuánto vale una foto de la biblioteca antes de volver a leerla. */
        private const val VIGENCIA_MS = 60_000L
        private const val TOP_DIAS = 30
        private const val TOP_MAX = 25
        private const val MAX_LISTA = 500
        private const val MAX_BUSQUEDA = 50
        private const val ALBUM_DESCONOCIDO = "Álbum desconocido"
        private val GRID = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
    }
}
