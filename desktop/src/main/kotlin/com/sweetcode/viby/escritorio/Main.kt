package com.sweetcode.viby.escritorio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import javax.swing.JFileChooser
import javax.swing.UIManager

enum class Seccion(val nombre: String, val icono: ImageVector) {
    INICIO("Inicio", Icons.Rounded.Home),
    CANCIONES("Canciones", Icons.Rounded.LibraryMusic),
    ARTISTAS("Artistas", Icons.Rounded.Person),
    ALBUMES("Álbumes", Icons.Rounded.Album),
    FAVORITAS("Favoritas", Icons.Rounded.Favorite),
    AJUSTES("Ajustes", Icons.Rounded.Settings),
}

/**
 * FFmpeg se carga de las DLL que trae la app (resources/nativos), sin desempacar nada
 * en la carpeta del usuario: eso es lo que hacía saltar a los antivirus.
 */
private fun usarNativosDeLaApp() {
    val dir = System.getProperty("compose.application.resources.dir")
        ?.let { java.io.File(it, "nativos") }?.takeIf { it.isDirectory } ?: return
    System.setProperty("org.bytedeco.javacpp.pathsFirst", "true")
    System.setProperty("org.bytedeco.javacpp.cacheLibraries", "false")
    val antes = System.getProperty("java.library.path").orEmpty()
    System.setProperty("java.library.path", dir.absolutePath + java.io.File.pathSeparator + antes)
}

fun main(args: Array<String>) {
    usarNativosDeLaApp()
    // Prueba de la compilación (Windows y Mac): carga FFmpeg, anota el resultado y sale.
    if (args.size == 2 && args[0] == "--probar-ffmpeg") {
        val r = runCatching { "ok ${org.bytedeco.ffmpeg.global.avcodec.avcodec_version()}" }.getOrElse { "error $it" }
        java.io.File(args[1]).writeText(r)
        return
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val app = App()
    application {
        val estado = rememberWindowState(size = DpSize(1180.dp, 760.dp), position = WindowPosition(Alignment.Center))
        Window(
            onCloseRequest = { app.cerrar(); exitApplication() },
            state = estado,
            title = "Jinx",
            icon = painterResource("jinx.png"),
        ) {
            window.minimumSize = java.awt.Dimension(900, 600)
            MaterialTheme(colorScheme = esquema) {
                Surface(color = Colores.fondo) { Raiz(app) }
            }
        }
    }
}

/** Abre el selector de carpetas del sistema. */
fun elegirCarpetaDialogo(actual: String): String? {
    if (Rutas.esMac) {
        // En Mac, el selector nativo de Finder (el de Swing se ve fuera de lugar).
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val d = java.awt.FileDialog(null as java.awt.Frame?, "¿Dónde está tu música?", java.awt.FileDialog.LOAD)
            d.directory = actual.ifBlank { System.getProperty("user.home") + "/Music" }
            d.isVisible = true
            val nombre = d.file ?: return null
            return java.io.File(d.directory, nombre).absolutePath
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    val ch = JFileChooser(actual.ifBlank { System.getProperty("user.home") })
    ch.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    ch.dialogTitle = "¿Dónde está tu música?"
    return if (ch.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) ch.selectedFile.absolutePath else null
}

@Composable
fun Raiz(app: App) {
    val carpeta by app.ajustes.carpeta.flujo.collectAsState()
    if (carpeta.isBlank()) {
        Bienvenida(app)
        return
    }
    var seccion by remember { mutableStateOf(Seccion.INICIO) }
    var detalle by remember { mutableStateOf<Any?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.weight(1f)) {
            NavigationRail(containerColor = Colores.superficie, modifier = Modifier.padding(top = 8.dp)) {
                Spacer(Modifier.height(8.dp))
                Seccion.entries.forEach { s ->
                    NavigationRailItem(
                        selected = seccion == s,
                        onClick = { seccion = s; detalle = null },
                        icon = { Icon(s.icono, s.nombre) },
                        label = { Text(s.nombre) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = Colores.texto,
                            indicatorColor = Colores.rojoContenedor,
                            selectedTextColor = Colores.texto,
                            unselectedIconColor = Colores.apagado,
                            unselectedTextColor = Colores.apagado,
                        ),
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                val ir: (Any?) -> Unit = { detalle = it }
                when (val d = detalle) {
                    is ArtistaEscritorio -> DetalleLista(app, d.nombre, cuantas(d.canciones.size, "canción", "canciones"), d.canciones) { detalle = null }
                    is Album -> DetalleLista(app, d.nombre, "${d.artista} · " + cuantas(d.canciones.size, "canción", "canciones"), d.canciones) { detalle = null }
                    else -> when (seccion) {
                        Seccion.INICIO -> Inicio(app) { seccion = it }
                        Seccion.CANCIONES -> PantallaCanciones(app)
                        Seccion.ARTISTAS -> PantallaArtistas(app, ir)
                        Seccion.ALBUMES -> PantallaAlbumes(app, ir)
                        Seccion.FAVORITAS -> PantallaFavoritas(app)
                        Seccion.AJUSTES -> PantallaAjustes(app)
                    }
                }
                Subtitulo(app, Modifier.align(Alignment.BottomCenter))
                Aviso(Modifier.align(Alignment.TopCenter))
            }
        }
        HorizontalDivider(color = Colores.superficie2)
        BarraReproductor(app)
    }
}

/** Lo que va diciendo Jinx, como subtítulo encima de la barra. */
@Composable
private fun Subtitulo(app: App, modifier: Modifier) {
    val texto by app.locutora.diciendo.collectAsState()
    AnimatedVisibility(texto != null, modifier.padding(bottom = 16.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.widthIn(max = 640.dp).background(Colores.rojoContenedor.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Text(
                "Jinx: " + (texto ?: ""), color = Colores.rojoSobreContenedor,
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Aviso(modifier: Modifier) {
    val aviso by Avisos.ultimo.collectAsState()
    LaunchedEffect(aviso) {
        if (aviso != null) { delay(6000); Avisos.quitar() }
    }
    AnimatedVisibility(aviso != null, modifier.padding(top = 12.dp), enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.widthIn(max = 560.dp).background(Colores.superficie2, RoundedCornerShape(12.dp))
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(aviso ?: "", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { Avisos.quitar() }) { Text("OK") }
        }
    }
}

@Composable
private fun Bienvenida(app: App) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.foundation.Image(painterResource("jinx.png"), null, Modifier.size(120.dp))
            Text("Hola, soy Jinx", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(
                "Dime dónde guardas tu música y yo me encargo del resto.\n" +
                    "Si usas la misma carpeta que en el teléfono, me traigo mi voz guardada.",
                color = Colores.apagado, textAlign = TextAlign.Center,
            )
            Button(onClick = { elegirCarpetaDialogo("")?.let(app::elegirCarpeta) }) {
                Icon(Icons.Rounded.FolderOpen, null)
                Spacer(Modifier.size(8.dp))
                Text("Elegir carpeta de música")
            }
        }
    }
}
