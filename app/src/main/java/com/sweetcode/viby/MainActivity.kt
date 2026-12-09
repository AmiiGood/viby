package com.sweetcode.viby

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sweetcode.viby.download.DownloadProgress
import com.sweetcode.viby.ui.AjustesScreen
import com.sweetcode.viby.ui.AjustesViewModel
import com.sweetcode.viby.ui.ArtistScreen
import com.sweetcode.viby.ui.DetailScreen
import com.sweetcode.viby.ui.DownloadScreen
import com.sweetcode.viby.ui.EqualizerScreen
import com.sweetcode.viby.ui.HomeScreen
import com.sweetcode.viby.ui.MezclasScreen
import com.sweetcode.viby.ui.NowPlayingScreen
import com.sweetcode.viby.ui.PlayerViewModel
import com.sweetcode.viby.ui.PlaylistScreen
import com.sweetcode.viby.ui.PlaylistViewModel
import com.sweetcode.viby.ui.PlaylistIAScreen
import com.sweetcode.viby.ui.ResumenScreen
import com.sweetcode.viby.ui.WrappedScreen
import com.sweetcode.viby.ui.WrappedViewModel
import com.sweetcode.viby.ui.ResumenViewModel
import com.sweetcode.viby.ui.PlaylistIAViewModel
import com.sweetcode.viby.ui.QueueScreen
import com.sweetcode.viby.ui.RadioScreen
import com.sweetcode.viby.ui.SearchScreen
import com.sweetcode.viby.ui.UpdateViewModel
import com.sweetcode.viby.ui.components.MiniPlayer
import com.sweetcode.viby.ui.components.UpdateDialog
import com.sweetcode.viby.ui.components.VibyBottomNav
import com.sweetcode.viby.ui.components.recordarFotoDeArtista
import com.sweetcode.viby.ui.theme.VibyTheme
import com.sweetcode.viby.ui.theme.grano
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VibyTheme {
                RequestNotificationPermission()
                RequestBatteryExemption()
                VibyApp()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // El respaldo diario, al salir de la app (solo si toca: ver Respaldo).
        com.sweetcode.viby.data.Respaldo.respaldarEnSegundoPlano(this)
    }
}

@Composable
private fun VibyApp() {
    val vm: PlayerViewModel = viewModel()
    // Se crea aquí y se pasa, no dentro de cada destino: `viewModel()` dentro de
    // un composable de navegación da una instancia por entrada de la pila, y dos
    // copias de las listas se pisaban entre ellas al guardar.
    val listasVm: PlaylistViewModel = viewModel()
    val ajustesVm: AjustesViewModel = viewModel()
    // También a nivel de app: la búsqueda de lo que falta sigue si sales de la pantalla.
    val playlistIAVm: PlaylistIAViewModel = viewModel()
    val nav = rememberNavController()

    // Se crea aquí (no dentro de un destino) para que el botón de Ajustes y el
    // aviso compartan la misma búsqueda.
    val updateVm: UpdateViewModel = viewModel()
    AvisoDeActualizacion(updateVm)

    // Refresca la biblioteca cuando termina una descarga (estés en la pantalla que estés).
    val downloadsDone by DownloadProgress.completed.collectAsStateWithLifecycle()
    LaunchedEffect(downloadsDone) {
        if (downloadsDone > 0) vm.refreshLibrary()
    }

    // Las canciones de playlists IA que terminan de bajar se meten en su lista.
    val biblioteca by vm.songs.collectAsStateWithLifecycle()
    val listasGuardadas by listasVm.listas.collectAsStateWithLifecycle()
    LaunchedEffect(biblioteca, listasGuardadas.size) { listasVm.reconciliarIA(biblioteca) }
    val bajandoIA by listasVm.bajando.collectAsStateWithLifecycle()

    // Respaldo: el aviso al reinstalar (con la biblioteca ya leída, para reconocer las canciones).
    val respaldoVm: com.sweetcode.viby.ui.RespaldoViewModel = viewModel()
    com.sweetcode.viby.ui.AvisosDeRespaldo(respaldoVm, bibliotecaLista = biblioteca.isNotEmpty())

    val state by vm.uiState.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val jinxActivo by vm.jinxActivo.collectAsStateWithLifecycle()
    val frecuenciaJinx by vm.frecuenciaJinx.collectAsStateWithLifecycle()
    val abrirReproductor by vm.abrirReproductor.collectAsStateWithLifecycle()
    val clipAlAire by vm.clipAlAire.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStackEntryAsState()
    val rutaActual = backStack?.destination?.route

    // ---- Panel Now Playing arrastrable, GLOBAL (vive sobre toda la app) ----
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var expandedTarget by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().grano()) {
        val fullHeightPx = constraints.maxHeight.toFloat()

        LaunchedEffect(Unit) { if (expandedTarget) progress.snapTo(1f) }

        fun settle(open: Boolean) {
            expandedTarget = open
            scope.launch {
                progress.animateTo(if (open) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
        }

        // El panel no es un destino de navegación: el botón atrás no sabría cerrarlo.
        BackHandler(enabled = expandedTarget) { settle(false) }

        // Radio no tiene reproductor completo: cuando pide abrirlo, se despliega el panel.
        LaunchedEffect(abrirReproductor) {
            if (abrirReproductor && state.currentSong != null) {
                settle(true)
                vm.reproductorYaAbierto()
            }
        }

        val dragState = rememberDraggableState { delta ->
            scope.launch {
                val newP = (progress.value - delta / fullHeightPx).coerceIn(0f, 1f)
                progress.snapTo(newP)
            }
        }
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val open = velocity < -800f || (velocity <= 800f && progress.value > 0.4f)
                settle(open)
            },
        )

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    state.currentSong?.let { song ->
                        MiniPlayer(
                            song = song,
                            isPlaying = state.isPlaying,
                            progress = if (state.durationMs > 0)
                                state.positionMs.toFloat() / state.durationMs else null,
                            artworkUrl = state.artworkUri
                                ?.takeIf { state.currentStation != null || state.previewUrl != null }
                                ?.toString(),
                            onExpand = { settle(true) },
                            onPlayPause = vm::togglePlay,
                            onNext = vm::next,
                            dragModifier = dragModifier,
                        )
                    }
                    VibyBottomNav(
                        rutaActual = rutaActual,
                        tieneReproduccion = state.currentSong != null,
                        onBiblioteca = {
                            nav.navigate("home") {
                                popUpTo("home") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onBuscar = {
                            if (rutaActual != "search") nav.navigate("search") { launchSingleTop = true }
                        },
                        onRadio = {
                            if (rutaActual != "radio") nav.navigate("radio") { launchSingleTop = true }
                        },
                        onAhora = { if (state.currentSong != null) settle(true) },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = nav,
                startDestination = "home",
                // Solo el espacio de la barra inferior: cada pantalla maneja su cabecera.
                modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                composable("home") {
                    HomeScreen(
                        vm = vm,
                        onOpenDownload = { nav.navigate("download") },
                        onOpenMezclas = { nav.navigate("mezclas") },
                        onOpenAlbum = { name -> nav.navigate("album/${Uri.encode(name)}") },
                        onOpenArtist = { clave -> nav.navigate("artist/${Uri.encode(clave)}") },
                        onOpenPlaylist = { id -> nav.navigate("playlist/$id") },
                        onOpenFavorites = { nav.navigate("favorites") },
                        onOpenAjustes = { nav.navigate("ajustes") },
                        onOpenResumen = { nav.navigate("resumen") },
                        wrappedAnio = com.sweetcode.viby.data.Wrapped.temporada(),
                        onOpenWrapped = { nav.navigate("wrapped") },
                        listasVm = listasVm,
                        onOpenPlaylistIA = {
                            playlistIAVm.reiniciar()
                            nav.navigate("playlist-ia")
                        },
                    )
                }
                composable(
                    "playlist-ia?lista={lista}",
                    arguments = listOf(
                        androidx.navigation.navArgument("lista") {
                            type = androidx.navigation.NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    ),
                ) { entry ->
                    // Con ?lista=<id>: "Agregar más con IA" a esa lista. Se pide una sola
                    // vez por entrada (no al girar la pantalla ni al recomponer).
                    val extenderId = entry.arguments?.getString("lista")?.takeIf { it.isNotBlank() }
                    var pedido by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(extenderId) {
                        if (extenderId == null || pedido) return@LaunchedEffect
                        val lista = listasVm.listas.value.firstOrNull { it.id == extenderId } ?: return@LaunchedEffect
                        pedido = true
                        playlistIAVm.extender(lista, biblioteca)
                    }
                    PlaylistIAScreen(
                        vm = playlistIAVm,
                        biblioteca = biblioteca,
                        onCrearLista = { nombre, descripcion, pedidoIA, ids ->
                            listasVm.crearIA(nombre, descripcion, pedidoIA, ids)
                        },
                        onAgregarALista = { id, ids -> listasVm.anadir(id, ids) },
                        onAbrirLista = { id ->
                            if (extenderId == id) nav.popBackStack()
                            else nav.navigate("playlist/$id") { popUpTo("playlist-ia?lista={lista}") { inclusive = true } }
                        },
                        onAbrirAjustes = { nav.navigate("ajustes") },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("resumen") {
                    val resumenVm: ResumenViewModel = viewModel()
                    // Cada vez que se entra, con lo último que se escuchó.
                    LaunchedEffect(Unit) { resumenVm.recargar() }
                    ResumenScreen(
                        vm = resumenVm,
                        onBack = { nav.popBackStack() },
                        onReproducir = { ids ->
                            val porId = biblioteca.associateBy { it.id }
                            val lista = ids.mapNotNull { porId[it] }
                            if (lista.isNotEmpty()) vm.play(lista, 0)
                        },
                        onOpenWrapped = { nav.navigate("wrapped") },
                    )
                }
                composable("wrapped") {
                    // Un ViewModel nuevo cada vez que se entra: lee el historial al crearse.
                    val wrappedVm: WrappedViewModel = viewModel()
                    WrappedScreen(
                        vm = wrappedVm,
                        onBack = { nav.popBackStack() },
                        onReproducir = { ids ->
                            val porId = biblioteca.associateBy { it.id }
                            val lista = ids.mapNotNull { porId[it] }
                            if (lista.isNotEmpty()) vm.play(lista, 0)
                        },
                        onGuardarPlaylist = { nombre, ids ->
                            val enBiblioteca = biblioteca.mapTo(HashSet()) { it.id }
                            listasVm.crear(nombre, ids.filter { it in enBiblioteca })
                        },
                    )
                }
                composable("search") { SearchScreen(vm) }
                composable("ajustes") {
                    val actualizacion by updateVm.state.collectAsStateWithLifecycle()
                    AjustesScreen(
                        onBack = { nav.popBackStack() },
                        vm = ajustesVm,
                        version = updateVm.versionInstalada,
                        buscandoActualizacion = actualizacion.buscando,
                        resultadoActualizacion = actualizacion.resultado,
                        onBuscarActualizacion = { updateVm.buscar(forzar = true) },
                        onAbrirResumen = { nav.navigate("resumen") },
                        respaldoVm = respaldoVm,
                    )
                }
                composable("favorites") {
                    val songs by vm.songs.collectAsStateWithLifecycle()
                    val favs by vm.favorites.collectAsStateWithLifecycle()
                    val favSongs = remember(songs, favs) { songs.filter { it.id in favs } }
                    DetailScreen(
                        title = "Favoritos",
                        songs = favSongs,
                        currentId = state.currentSong?.id,
                        favorites = favs,
                        onBack = { nav.popBackStack() },
                        onPlay = { list, index -> vm.play(list, index) },
                        onToggleFavorite = vm::toggleFavorite,
                    )
                }
                composable("equalizer") {
                    EqualizerScreen(onBack = { nav.popBackStack() })
                }
                composable("download") {
                    DownloadScreen(player = vm, onBack = { nav.popBackStack() })
                }
                composable("radio") {
                    RadioScreen(
                        onBack = { nav.popBackStack() },
                        onPlay = vm::playEstacion,
                        playingStation = state.currentStation,
                        isPlaying = state.isPlaying,
                        clip = clipAlAire,
                        onSaltar = vm::next,
                    )
                }
                composable("mezclas") {
                    val songs by vm.songs.collectAsStateWithLifecycle()
                    val favs by vm.favorites.collectAsStateWithLifecycle()
                    MezclasScreen(
                        songs = songs,
                        favorites = favs,
                        player = vm,
                        onGuardar = { mezcla -> listasVm.crearMezcla(mezcla.canciones) },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("queue") {
                    val q by vm.queue.collectAsStateWithLifecycle()
                    QueueScreen(
                        queue = q,
                        currentIndex = state.currentIndex,
                        onBack = { nav.popBackStack() },
                        onPlayIndex = vm::playQueueIndex,
                        onRemoveIndex = vm::removeFromQueue,
                    )
                }
                composable("album/{name}") { entry ->
                    val name = Uri.decode(entry.arguments?.getString("name").orEmpty())
                    DetailContent(vm, name, onBack = { nav.popBackStack() }) { it.album == name }
                }
                composable("playlist/{id}") { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val listas by listasVm.listas.collectAsStateWithLifecycle()
                    val lista = listas.firstOrNull { it.id == id }
                    if (lista == null) {
                        LaunchedEffect(listas) { if (listas.isNotEmpty()) nav.popBackStack() }
                    } else {
                        val songs by vm.songs.collectAsStateWithLifecycle()
                        val favs by vm.favorites.collectAsStateWithLifecycle()
                        val canciones = remember(lista, songs) {
                            val porId = songs.associateBy { it.id }
                            lista.canciones.mapNotNull { porId[it] }
                        }
                        PlaylistScreen(
                            lista = lista,
                            canciones = canciones,
                            currentId = state.currentSong?.id,
                            favorites = favs,
                            onBack = { nav.popBackStack() },
                            onPlay = vm::play,
                            onShuffle = vm::playShuffled,
                            onToggleFavorite = vm::toggleFavorite,
                            onEditar = { nombre, desc -> listasVm.renombrar(id, nombre, desc) },
                            onPortada = { uri -> listasVm.cambiarPortada(id, uri) },
                            onQuitar = { songId -> listasVm.quitar(id, songId) },
                            onBorrar = { listasVm.borrar(id); nav.popBackStack() },
                            descargando = bajandoIA[id] ?: 0,
                            onMasConIA = {
                                playlistIAVm.reiniciar()
                                nav.navigate("playlist-ia?lista=$id")
                            },
                        )
                    }
                }
                composable("artist/{clave}") { entry ->
                    val clave = Uri.decode(entry.arguments?.getString("clave").orEmpty())
                    val artistas by vm.artistas.collectAsStateWithLifecycle()
                    val artista = artistas.firstOrNull { it.clave == clave }
                    if (artista == null) {
                        LaunchedEffect(artistas) { if (artistas.isNotEmpty()) nav.popBackStack() }
                    } else {
                        val favs by vm.favorites.collectAsStateWithLifecycle()
                        val puedeRed by ajustesVm.redPesadaDisponible.collectAsStateWithLifecycle()
                        ArtistScreen(
                            artista = artista,
                            foto = recordarFotoDeArtista(artista, vm.carpetaRaiz, vm.artistImages),
                            currentId = state.currentSong?.id,
                            favorites = favs,
                            info = vm.artistInfo,
                            puedeRed = puedeRed,
                            onBack = { nav.popBackStack() },
                            onPlay = vm::play,
                            onShuffle = vm::playShuffled,
                            onToggleFavorite = vm::toggleFavorite,
                        )
                    }
                }
            }
        }

        // ===== Panel Now Playing: se desliza sobre TODO (incluida la barra) =====
        val current = state.currentSong
        if (current != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = (1f - progress.value) * fullHeightPx }
                    .then(dragModifier),
            ) {
                NowPlayingScreen(
                    song = current,
                    state = state,
                    isFavorite = current.id in favorites,
                    onClose = { settle(false) },
                    // El panel es una capa encima de todo: hay que cerrarlo o la
                    // pantalla a la que se navega queda oculta debajo.
                    onOpenQueue = { settle(false); nav.navigate("queue") },
                    onOpenEqualizer = { settle(false); nav.navigate("equalizer") },
                    onToggleFavorite = { vm.toggleFavorite(current.id) },
                    onPlayPause = vm::togglePlay,
                    onNext = vm::next,
                    onPrevious = vm::previous,
                    onSeek = vm::seekTo,
                    onToggleShuffle = vm::toggleShuffle,
                    onCycleRepeat = vm::cycleRepeat,
                    nextSong = queue.getOrNull(state.currentIndex + 1),
                    queue = queue,
                    currentIndex = state.currentIndex,
                    onPlayQueueIndex = vm::playQueueIndex,
                    onRemoveFromQueue = vm::removeFromQueue,
                    jinxActivo = jinxActivo,
                    onToggleJinx = vm::toggleJinx,
                    frecuenciaJinx = frecuenciaJinx,
                    onElegirFrecuenciaJinx = vm::elegirFrecuenciaJinx,
                )
            }
        }
    }
}

@Composable
private fun DetailContent(
    vm: PlayerViewModel,
    title: String,
    onBack: () -> Unit,
    filter: (com.sweetcode.viby.model.Song) -> Boolean,
) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    DetailScreen(
        title = title,
        songs = songs.filter(filter),
        currentId = state.currentSong?.id,
        favorites = favorites,
        onBack = onBack,
        onPlay = { list, index -> vm.play(list, index) },
        onToggleFavorite = vm::toggleFavorite,
    )
}

@Composable
private fun RequestNotificationPermission() {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* el usuario decide; la reproducción funciona igual */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/**
 * Pide la exención de optimización de batería (diálogo oficial de Android).
 * Sin esto, Nothing OS restringe la app tras un rato inactiva y le quita la
 * notificación/controles del reproductor aunque el audio siga sonando.
 */
@Composable
private fun RequestBatteryExemption() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* el sistema aplica el cambio; no necesitamos el resultado */ }

    LaunchedEffect(Unit) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { launcher.launch(intent) }
        }
    }
}

/**
 * Aviso de versión nueva publicada en GitHub. Vive aquí arriba para que salga se
 * esté donde se esté, que es cuando de verdad se ve.
 */
@Composable
private fun AvisoDeActualizacion(vm: UpdateViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Con la música sonando la app no se cierra nunca del todo, así que mirar solo
    // al arrancar no bastaba: se vuelve a mirar cada vez que regresas a ella (el
    // repositorio limita a una consulta por hora).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.buscar() }
    val context = LocalContext.current

    val ajustes = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { vm.actualizar() }

    LaunchedEffect(state.lanzar) {
        val intent = state.lanzar ?: return@LaunchedEffect
        val esPermiso = state.esPermiso
        vm.lanzado()
        runCatching {
            if (esPermiso) ajustes.launch(intent) else context.startActivity(intent)
        }
    }

    UpdateDialog(
        state = state,
        versionInstalada = vm.versionInstalada,
        onActualizar = vm::actualizar,
        onPosponer = vm::posponer,
    )
}
