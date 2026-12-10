package com.sweetcode.viby.escritorio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalTime

private val margen = Modifier.padding(horizontal = 28.dp)

@Composable
fun Inicio(app: App, irA: (Seccion) -> Unit) {
    val canciones by app.biblioteca.canciones.collectAsState()
    val escaneando by app.biblioteca.escaneando.collectAsState()
    val radio by app.radio.activa.collectAsState()
    val favs by app.favoritas.flujo.collectAsState()
    val voz by app.fonoteca.cuantos.collectAsState()
    val hora = LocalTime.now().hour
    val saludo = when (hora) {
        in 5..11 -> "Buenos días"
        in 12..18 -> "Buenas tardes"
        else -> "Buenas noches"
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Column(margen) {
                Titulo(saludo, "Aquí Jinx, desde la estación más escuchada del país (o sea, tu compu).")
                if (escaneando) {
                    Spacer(Modifier.height(12.dp))
                    Text("Revisando tu carpeta de música…", color = Colores.apagado, style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 6.dp), color = Colores.acento)
                }
            }
        }
        item {
            Row(
                margen.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(Colores.acentoOscuro, Colores.rojoContenedor)))
                    .padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Radio, null, Modifier.size(56.dp), tint = Colores.texto)
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text("Radio Jinx", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        if (radio) "Al aire. Jinx elige y presenta cada par de canciones."
                        else "Una estación sin fin con tu música: elige según la hora, lo que más oyes y lo que te saltas.",
                        color = Colores.rojoSobreContenedor,
                    )
                }
                Spacer(Modifier.width(16.dp))
                Button(
                    onClick = { if (radio) app.radio.apagar() else app.radio.iniciar() },
                    enabled = canciones.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Colores.texto, contentColor = Colores.fondo),
                ) {
                    Icon(if (radio) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (radio) "Apagar" else "Encender")
                }
            }
        }
        item {
            Row(margen, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { app.tocar(canciones, canciones.indices.randomOrNull() ?: 0, mezclar = true) }, enabled = canciones.isNotEmpty()) {
                    Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Mezclar todo")
                }
                FilledTonalButton(onClick = { irA(Seccion.CANCIONES) }) { Text("Ver canciones") }
            }
        }
        item {
            Row(margen, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Dato("${canciones.size}", "canciones")
                Dato("${canciones.mapTo(HashSet()) { it.artista }.size}", "artistas")
                Dato("${favs.size}", "favoritas")
                Dato("$voz", "frases de Jinx guardadas")
            }
        }
        if (canciones.isEmpty() && !escaneando) {
            item {
                Text(
                    "No encontré canciones en tu carpeta. Revisa en Ajustes que sea la correcta.",
                    margen, color = Colores.apagado,
                )
            }
        }
    }
}

@Composable
private fun Dato(numero: String, que: String) {
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Colores.superficie).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(numero, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(que, color = Colores.apagado, style = MaterialTheme.typography.bodySmall)
    }
}

/** Una lista de canciones con buscador y botones de tocar / mezclar. */
@Composable
fun ListaCanciones(app: App, lista: List<Cancion>, encabezado: @Composable () -> Unit, buscador: Boolean = true) {
    val actual by app.reproductor.actual.collectAsState()
    val favs by app.favoritas.flujo.collectAsState()
    var filtro by remember { mutableStateOf("") }
    val vista = remember(lista, filtro) {
        val f = filtro.trim()
        if (f.isEmpty()) lista
        else lista.filter { it.titulo.contains(f, true) || it.artista.contains(f, true) || it.album.contains(f, true) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.dp, bottom = 96.dp)) {
        item {
            Column(margen.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                encabezado()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { app.tocar(vista, 0, mezclar = false) }, enabled = vista.isNotEmpty()) {
                        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Reproducir")
                    }
                    FilledTonalButton(onClick = { app.tocar(vista, vista.indices.randomOrNull() ?: 0, mezclar = true) }, enabled = vista.isNotEmpty()) {
                        Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(4.dp)); Text("Mezclar")
                    }
                    Spacer(Modifier.weight(1f))
                    if (buscador) {
                        OutlinedTextField(
                            filtro, { filtro = it }, Modifier.width(300.dp), singleLine = true,
                            placeholder = { Text("Buscar") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            shape = RoundedCornerShape(24.dp),
                        )
                    }
                }
            }
        }
        itemsIndexed(vista, key = { _, c -> c.id }) { i, c ->
            Box(Modifier.padding(horizontal = 16.dp)) {
                FilaCancion(
                    app, c, sonando = actual?.id == c.id, favorita = c.id in favs,
                    alTocar = { app.tocar(vista, i, mezclar = false) },
                    alFavorito = { app.favoritas.alternar(c.id) },
                )
            }
        }
        if (vista.isEmpty()) {
            item { Text(if (filtro.isBlank()) "Nada por aquí todavía." else "Sin resultados.", margen.padding(top = 20.dp), color = Colores.apagado) }
        }
    }
}

@Composable
fun PantallaCanciones(app: App) {
    val canciones by app.biblioteca.canciones.collectAsState()
    val ordenadas = remember(canciones) { canciones.sortedBy { it.titulo.lowercase() } }
    ListaCanciones(app, ordenadas, { Titulo("Canciones", cuantas(canciones.size, "canción", "canciones") + " en tu carpeta") })
}

@Composable
fun PantallaFavoritas(app: App) {
    val canciones by app.biblioteca.canciones.collectAsState()
    val favs by app.favoritas.flujo.collectAsState()
    val lista = remember(canciones, favs) { canciones.filter { it.id in favs }.sortedBy { it.titulo.lowercase() } }
    ListaCanciones(app, lista, { Titulo("Favoritas", "Dale al corazón en cualquier canción para guardarla aquí.") })
}

@Composable
fun DetalleLista(app: App, titulo: String, sub: String, canciones: List<Cancion>, volver: () -> Unit) {
    ListaCanciones(app, canciones, {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = volver) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
            Spacer(Modifier.width(8.dp))
            Caratula(app, canciones.firstOrNull(), 96.dp, grande = true, esquinas = 12.dp)
            Spacer(Modifier.width(18.dp))
            Titulo(titulo, sub)
        }
    }, buscador = canciones.size > 12)
}

@Composable
fun PantallaArtistas(app: App, abrir: (Any) -> Unit) {
    val canciones by app.biblioteca.canciones.collectAsState()
    val artistas = remember(canciones) { app.biblioteca.artistas(canciones) }
    var filtro by remember { mutableStateOf("") }
    val vista = remember(artistas, filtro) { artistas.filter { filtro.isBlank() || it.nombre.contains(filtro.trim(), true) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.dp, bottom = 96.dp)) {
        item {
            Row(margen.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Titulo("Artistas", cuantas(artistas.size, "artista", "artistas")) }
                OutlinedTextField(
                    filtro, { filtro = it }, Modifier.width(300.dp), singleLine = true,
                    placeholder = { Text("Buscar artista") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    shape = RoundedCornerShape(24.dp),
                )
            }
        }
        items(vista, key = { it.clave }) { a ->
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { abrir(a) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(CircleShape)) { Caratula(app, a.canciones.firstOrNull(), 48.dp, esquinas = 24.dp) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.nombre, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cuantas(a.canciones.size, "canción", "canciones"), color = Colores.apagado, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun PantallaAlbumes(app: App, abrir: (Any) -> Unit) {
    val canciones by app.biblioteca.canciones.collectAsState()
    val albumes = remember(canciones) { app.biblioteca.albumes(canciones) }
    LazyVerticalGrid(
        GridCells.Adaptive(170.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Titulo("Álbumes", cuantas(albumes.size, "álbum", "álbumes"))
        }
        items(albumes, key = { it.artista + "\u0000" + it.nombre }) { a ->
            Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { abrir(a) }.padding(6.dp)) {
                Caratula(app, a.canciones.firstOrNull(), 158.dp, grande = true, esquinas = 10.dp)
                Spacer(Modifier.height(8.dp))
                Text(a.nombre, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.artista, color = Colores.apagado, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
