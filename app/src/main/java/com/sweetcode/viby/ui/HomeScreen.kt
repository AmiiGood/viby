package com.sweetcode.viby.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.sweetcode.viby.data.ArtistImages
import com.sweetcode.viby.data.Artista
import com.sweetcode.viby.model.Playlist
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.ui.components.AlbumArt
import com.sweetcode.viby.ui.components.DialogoAnadirALista
import com.sweetcode.viby.ui.components.DialogoDeLista
import com.sweetcode.viby.ui.components.FotoDeArtista
import com.sweetcode.viby.ui.components.MiniPlayer
import com.sweetcode.viby.ui.components.SongRow
import com.sweetcode.viby.ui.components.VibyTabs
import com.sweetcode.viby.ui.components.VibyTopBar
import com.sweetcode.viby.ui.components.recordarFotoDeArtista
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val icon: ImageVector) {
    SONGS("Canciones", Icons.Rounded.MusicNote),
    ALBUMS("Álbumes", Icons.Rounded.Album),
    ARTISTS("Artistas", Icons.Rounded.Person),
    PLAYLISTS("Listas", Icons.Rounded.QueueMusic),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: PlayerViewModel,
    onOpenDownload: () -> Unit,
    onOpenMezclas: () -> Unit,
    onOpenResumen: () -> Unit = {},
    /** Año del Wrapped si es temporada (diciembre y enero); null el resto del año. */
    wrappedAnio: Int? = null,
    onOpenWrapped: () -> Unit = {},
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenAjustes: () -> Unit,
    listasVm: PlaylistViewModel,
    onOpenPlaylistIA: () -> Unit = {},
) {
    val listas by listasVm.listas.collectAsStateWithLifecycle()
    // Canción que se está guardando en una lista, si hay alguna.
    var guardando by remember { mutableStateOf<Song?>(null) }
    // Menú de acciones (long-press) y confirmación de borrado.
    var acciones by remember { mutableStateOf<Song?>(null) }
    var eliminando by remember { mutableStateOf<Song?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val artistas by vm.artistas.collectAsStateWithLifecycle()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()

    var tabIndex by rememberSaveable { mutableStateOf(0) }
    val tab = Tab.entries[tabIndex]
    // Referencia estable para que la lista no se recomponga con cada tick de progreso (0.5s).
    val onToggleFavorite = remember { { id: String -> vm.toggleFavorite(id) } }

    // Indicador de modo offline (misma instancia de ajustes que la app).
    val ajustes: AjustesViewModel = viewModel()
    val red by ajustes.red.collectAsStateWithLifecycle()
    val soloWifi by ajustes.soloConWifi.collectAsStateWithLifecycle()
    val offline = !red.conectado || (soloWifi && red.medida)

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.onFolderPicked(uri) }

    if (!state.hasFolder) {
        CenteredMessage(
            title = "Bienvenido a Jinx",
            subtitle = "Elige la carpeta donde copiaste tu música para empezar.",
            buttonText = "Elegir carpeta",
            onPick = { folderPicker.launch(null) },
        )
        return
    }

    // El mini-reproductor, la barra de navegación y el panel "Ahora suena" viven al
    // nivel de la app (MainActivity): aquí solo va la biblioteca.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                VibyTopBar(
                    title = {
                        Text(
                            if (tab == Tab.SONGS) "Jinx" else tab.label,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    actions = {
                        if (offline) {
                            IconButton(onClick = onOpenAjustes) {
                                Icon(
                                    Icons.Rounded.CloudOff,
                                    contentDescription = "Modo offline",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (wrappedAnio != null) {
                            IconButton(onClick = onOpenWrapped) {
                                Icon(
                                    Icons.Rounded.Celebration,
                                    contentDescription = "Tu $wrappedAnio con Jinx",
                                    tint = androidx.compose.ui.graphics.Color(0xFFFF2D95),
                                )
                            }
                        }
                        IconButton(onClick = onOpenResumen) {
                            Icon(Icons.Rounded.Insights, contentDescription = "Tu semana con Jinx")
                        }
                        IconButton(onClick = onOpenMezclas) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Mezclas")
                        }
                        IconButton(onClick = onOpenDownload) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = "Descargar música")
                        }
                        IconButton(onClick = { folderPicker.launch(null) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Cambiar carpeta")
                        }
                        IconButton(onClick = onOpenAjustes) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Ajustes")
                        }
                    },
                )
                VibyTabs(
                    labels = Tab.entries.map { it.label },
                    selected = tabIndex,
                    onSelect = { tabIndex = it },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading && songs.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                songs.isEmpty() -> CenteredMessage(
                    title = "No se encontró música",
                    subtitle = "Esa carpeta no tiene archivos de audio. Prueba con otra.",
                    buttonText = "Elegir otra carpeta",
                    onPick = { folderPicker.launch(null) },
                )

                else -> when (tab) {
                    Tab.SONGS -> {
                        val onPlay = remember(songs) { fn@{ i: Int -> vm.play(songs, i) } }
                        val radio by vm.radioJinx.collectAsStateWithLifecycle()
                        SongList(
                            songs, state.currentSong?.id, favorites, state.isPlaying, onPlay, onToggleFavorite,
                            onAcciones = { acciones = it },
                            cabecera = {
                                com.sweetcode.viby.ui.components.TarjetaRadioJinx(
                                    alAire = radio,
                                    onClick = vm::playRadioJinx,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            },
                        )
                    }

                    Tab.ALBUMS -> AlbumList(songs, onOpenAlbum)
                    Tab.ARTISTS -> ArtistList(
                        artistas, onOpenArtist, vm.carpetaRaiz, vm.artistImages,
                        onUnir = vm::unirArtistas,
                        onSeparar = vm::separarArtistas,
                    )
                    Tab.PLAYLISTS -> PlaylistList(
                        listas = listas,
                        favoritos = favorites.size,
                        onAbrir = onOpenPlaylist,
                        onCrear = { nombre -> onOpenPlaylist(listasVm.crear(nombre)) },
                        onAbrirFavoritos = onOpenFavorites,
                        onCrearConIA = onOpenPlaylistIA,
                    )
                }
            }
        }
    }

    guardando?.let { song ->
        val scope = rememberCoroutineScope()
        DialogoAnadirALista(
            listas = listas,
            onElegir = { lista ->
                val metidas = listasVm.anadir(lista.id, listOf(song.id))
                guardando = null
                scope.launch {
                    snackbar.showSnackbar(
                        if (metidas > 0) "Añadida a ${lista.nombre}"
                        else "Ya estaba en ${lista.nombre}"
                    )
                }
            },
            onCrear = { nombre ->
                listasVm.crear(nombre, listOf(song.id))
                guardando = null
                scope.launch { snackbar.showSnackbar("Lista \"$nombre\" creada") }
            },
            onCerrar = { guardando = null },
        )
    }

    acciones?.let { song ->
        AccionesDeCancion(
            song = song,
            onAnadirALista = { acciones = null; guardando = song },
            onQuitar = {
                acciones = null
                vm.ocultarCancion(song.id)
                scope.launch {
                    val r = snackbar.showSnackbar(
                        message = "Quitada de la biblioteca",
                        actionLabel = "Deshacer",
                    )
                    if (r == SnackbarResult.ActionPerformed) vm.mostrarCancion(song.id)
                }
            },
            onEliminar = { acciones = null; eliminando = song },
            onCerrar = { acciones = null },
        )
    }

    eliminando?.let { song ->
        ConfirmarEliminar(
            song = song,
            onConfirmar = {
                eliminando = null
                vm.eliminarCancion(song)
                scope.launch { snackbar.showSnackbar("Eliminada del dispositivo") }
            },
            onCancelar = { eliminando = null },
        )
    }
}

/** Menú de acciones de una canción (long-press en la biblioteca). */
@Composable
private fun AccionesDeCancion(
    song: Song,
    onAnadirALista: () -> Unit,
    onQuitar: () -> Unit,
    onEliminar: () -> Unit,
    onCerrar: () -> Unit,
) {
    Dialog(onDismissRequest = onCerrar) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                FilaAccion(Icons.Rounded.PlaylistAdd, "Añadir a una lista", onAnadirALista)
                FilaAccion(Icons.Rounded.VisibilityOff, "Quitar de la biblioteca", onQuitar)
                FilaAccion(
                    Icons.Rounded.DeleteOutline,
                    "Eliminar del dispositivo",
                    onEliminar,
                    tinte = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun FilaAccion(
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    texto: String,
    onClick: () -> Unit,
    tinte: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icono, contentDescription = null, tint = tinte)
        Spacer(Modifier.width(16.dp))
        Text(texto, color = tinte, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Confirmación antes de borrar el archivo (permanente). */
@Composable
private fun ConfirmarEliminar(song: Song, onConfirmar: () -> Unit, onCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("¿Eliminar del dispositivo?") },
        text = {
            Text(
                "Se borrará el archivo \"${song.title}\" de forma permanente. " +
                    "Esto no se puede deshacer.",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmar) {
                Text("Eliminar", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } },
    )
}

@Composable
private fun SongList(
    songs: List<Song>,
    currentId: String?,
    favorites: Set<String>,
    isPlaying: Boolean,
    onPlay: (Int) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAcciones: ((Song) -> Unit)? = null,
    cabecera: (@Composable () -> Unit)? = null,
) {
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        if (cabecera != null) item(key = "cabecera") { cabecera() }
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            SongRow(
                song = song,
                isCurrent = song.id == currentId,
                isFavorite = song.id in favorites,
                onClick = { onPlay(index) },
                onToggleFavorite = { onToggleFavorite(song.id) },
                isPlaying = isPlaying,
                onLongClick = onAcciones?.let { { it(song) } },
            )
        }
    }
}

@Composable
private fun AlbumList(songs: List<Song>, onOpenAlbum: (String) -> Unit) {
    val albums = remember(songs) {
        songs.groupBy { it.album }
            .map { (name, list) -> Triple(name, list.first(), list.size) }
            .sortedBy { it.first.lowercase() }
    }
    // Caja de discos: portadas grandes con el vinilo asomando por detrás.
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        gridItems(albums, key = { it.first }) { (name, sample, count) ->
            Column(Modifier.clickable { onOpenAlbum(name) }) {
                CrateCover(sample.uri)
                Spacer(Modifier.height(10.dp))
                Text(
                    name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "${sample.artist} · $count", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Marco "crate": un vinilo con surcos asoma por detrás de la portada, a la derecha. */
@Composable
private fun CrateFrame(cover: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
        Canvas(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.9f).aspectRatio(1f),
        ) {
            val r = size.minDimension / 2f
            drawCircle(Color(0xFF1B1B1B), radius = r)
            drawCircle(Color.White.copy(alpha = 0.20f), radius = r, style = Stroke(width = 1.2.dp.toPx()))
            for (i in 1..4) {
                drawCircle(
                    Color.White.copy(alpha = 0.06f),
                    radius = r * (0.45f + i * 0.12f),
                    style = Stroke(width = 1f),
                )
            }
            drawCircle(Color(0xFFD4232E), radius = r * 0.30f)
            drawCircle(Color(0xFF1B1B1B), radius = r * 0.06f)
        }
        Box(
            Modifier.align(Alignment.CenterStart)
                .fillMaxWidth(0.78f).aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp)),
        ) { cover() }
    }
}

@Composable
private fun CrateCover(uri: Uri) = CrateFrame { AlbumArt(uri = uri, modifier = Modifier.fillMaxSize()) }

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ArtistList(
    artists: List<Artista>,
    onOpenArtist: (String) -> Unit,
    raiz: Uri?,
    imagenes: ArtistImages,
    onUnir: (String, String) -> Unit,
    onSeparar: (String) -> Unit,
) {
    // Artista sobre el que se mantuvo pulsado, si hay menú abierto.
    var menuDe by remember { mutableStateOf<Artista?>(null) }
    var uniendo by remember { mutableStateOf<Artista?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        gridItems(artists, key = { it.clave }) { artista ->
            Column(
                modifier = Modifier.combinedClickable(
                    onClick = { onOpenArtist(artista.clave) },
                    onLongClick = { menuDe = artista },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FotoDeArtista(
                    recordarFotoDeArtista(artista, raiz, imagenes),
                    Modifier.fillMaxWidth().aspectRatio(1f),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    artista.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                Text(
                    "${artista.canciones.size} canciones", maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    }

    menuDe?.let { artista ->
        MenuDeArtista(
            artista = artista,
            onUnirCon = { menuDe = null; uniendo = artista },
            onSeparar = { menuDe = null; onSeparar(artista.clave) },
            onCerrar = { menuDe = null },
        )
    }

    uniendo?.let { artista ->
        ElegirArtista(
            origen = artista,
            candidatos = artists.filter { it.clave != artista.clave },
            onElegido = { destino -> uniendo = null; onUnir(artista.clave, destino.clave) },
            onCerrar = { uniendo = null },
        )
    }
}

/** Qué se puede hacer con un artista al mantenerlo pulsado. */
@Composable
private fun MenuDeArtista(
    artista: Artista,
    onUnirCon: () -> Unit,
    onSeparar: () -> Unit,
    onCerrar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(artista.nombre) },
        text = {
            Column {
                TextButton(onClick = onUnirCon, modifier = Modifier.fillMaxWidth()) {
                    Text("Unir con otro artista", modifier = Modifier.weight(1f))
                }
                if (artista.unidos.isNotEmpty()) {
                    TextButton(onClick = onSeparar, modifier = Modifier.fillMaxWidth()) {
                        Text("Separar ${artista.unidos.joinToString(", ")}",
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cerrar") } },
    )
}

/**
 * Elige con qué artista unir. El elegido es el que se queda: su nombre es el que
 * se ve después, porque el usuario lo está señalando como el bueno.
 */
@Composable
private fun ElegirArtista(
    origen: Artista,
    candidatos: List<Artista>,
    onElegido: (Artista) -> Unit,
    onCerrar: () -> Unit,
) {
    var filtro by remember { mutableStateOf("") }
    val visibles = remember(filtro, candidatos) {
        if (filtro.isBlank()) candidatos
        else candidatos.filter { it.nombre.contains(filtro, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Unir ${origen.nombre} con…") },
        text = {
            Column {
                SearchField(filtro, { filtro = it })
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(320.dp)) {
                    items(visibles, key = { it.clave }) { candidato ->
                        Text(
                            candidato.nombre,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onElegido(candidato) }
                                .padding(vertical = 14.dp, horizontal = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("Buscar canción, artista o álbum…") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedIndicatorColor = MaterialTheme.colorScheme.primary,
            unfocusedIndicatorColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    )
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CenteredMessage(title: String, subtitle: String, buttonText: String, onPick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.LibraryMusic, contentDescription = null,
            modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPick) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(buttonText)
        }
    }
}

/**
 * Las listas del usuario, con su portada.
 *
 * Crear una lleva directo a su pantalla: recién creada está vacía, y lo siguiente
 * es ponerle portada y canciones.
 */
@Composable
private fun PlaylistList(
    listas: List<Playlist>,
    favoritos: Int,
    onAbrir: (String) -> Unit,
    onCrear: (String) -> Unit,
    onAbrirFavoritos: () -> Unit,
    onCrearConIA: () -> Unit,
) {
    var creando by remember { mutableStateOf(false) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Favoritos: una lista automática fija, llena con el corazón de cada canción.
        item {
            Column(Modifier.clickable { onAbrirFavoritos() }) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Favoritos",
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    if (favoritos == 1) "1 canción" else "$favoritos canciones",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Column(Modifier.clickable { creando = true }) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Crear lista",
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        // Playlist con IA: se la pides a Claude y descarga lo que falte.
        item {
            Column(Modifier.clickable { onCrearConIA() }) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Crear con IA",
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Pídesela a Claude",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        gridItems(listas, key = { it.id }) { lista ->
            Column(Modifier.clickable { onAbrir(lista.id) }) {
                CrateFrame { PortadaDeLista(lista.portada, Modifier.fillMaxSize()) }
                Spacer(Modifier.height(10.dp))
                Text(
                    lista.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    if (lista.canciones.size == 1) "1 canción"
                    else "${lista.canciones.size} canciones",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (creando) {
        DialogoDeLista(
            titulo = "Nueva lista",
            onGuardar = { nombre, _ -> creando = false; onCrear(nombre) },
            onCerrar = { creando = false },
        )
    }
}
