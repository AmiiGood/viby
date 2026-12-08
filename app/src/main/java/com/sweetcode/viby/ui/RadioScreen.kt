package com.sweetcode.viby.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.model.Station
import com.sweetcode.viby.radio.ClipAlAire
import com.sweetcode.viby.radio.EstacionCaiman
import com.sweetcode.viby.ui.components.MiniPlayer
import com.sweetcode.viby.ui.components.PlayingBars
import com.sweetcode.viby.ui.components.VibyTopBar

/**
 * Caimán FM: once estaciones, cada una con su locutor, sus anuncios y sus cortes,
 * montadas sobre radios reales. Tocar una estación la pone al aire.
 */
@Composable
fun RadioScreen(
    onBack: () -> Unit,
    onPlay: (EstacionCaiman) -> Unit,
    playingStation: Station?,
    nowPlaying: Song?,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    clip: ClipAlAire?,
    onSaltar: () -> Unit,
    artworkUri: android.net.Uri? = null,
    // El reproductor completo vive en la pantalla de inicio, así que aquí solo se
    // puede pedir que se abra: volver a atrás y desplegarlo allí.
    onExpandPlayer: () -> Unit = onBack,
) {
    val vm: RadioViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VibyTopBar(title = "Caimán FM", onBack = onBack, actions = {
                IconButton(onClick = vm::refrescar) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar estaciones")
                }
            })
        },
        bottomBar = {
            // Sin esto, al quedarte navegando las estaciones pierdes de vista que
            // hay algo sonando y no tienes forma de pararlo sin volver atras.
            if (playingStation != null && nowPlaying != null) {
                MiniPlayer(
                    song = nowPlaying,
                    isPlaying = isPlaying,
                    progress = null, // en vivo: no hay barra que llenar
                    artworkUrl = artworkUri?.toString() ?: playingStation.faviconUrl.takeIf { it.isNotBlank() },
                    onExpand = onExpandPlayer,
                    onPlayPause = onPlayPause,
                )
            }
        },
    ) { padding ->
        when {
            state.isLoading && state.estaciones.isEmpty() -> CenteredBox(Modifier.padding(padding)) {
                CircularProgressIndicator()
            }

            state.error != null && state.estaciones.isEmpty() -> CenteredBox(Modifier.padding(padding)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        state.error!!,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = vm::refrescar) { Text("Reintentar") }
                }
            }

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (playingStation != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        AlAire(playingStation, isPlaying, clip, onSaltar)
                    }
                }
                items(state.estaciones, key = { it.slug }) { estacion ->
                    TarjetaEstacion(
                        estacion = estacion,
                        sonando = estacion.slug == playingStation?.slug,
                        isPlaying = isPlaying,
                        onClick = { onPlay(estacion) },
                    )
                }
            }
        }
    }
}

/**
 * Lo que suena ahora: la estación, la radio real que la alimenta (con enlace a su
 * página, porque la música es de ellos) y, durante un corte, el clip con "Saltar".
 */
@Composable
private fun AlAire(
    station: Station,
    isPlaying: Boolean,
    clip: ClipAlAire?,
    onSaltar: () -> Unit,
) {
    val uri = LocalUriHandler.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayingBars(color = MaterialTheme.colorScheme.primary, animando = isPlaying)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "AL AIRE · ${station.name.uppercase()}",
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (clip != null) "${clip.etiqueta} · ${clip.titulo}"
                    else "Suena ${station.radio}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (clip != null) {
                FilledTonalButton(onClick = onSaltar) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Saltar")
                }
            } else {
                Text(
                    "Con ${station.locutor}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                station.sitio?.let { sitio ->
                    TextButton(onClick = { runCatching { uri.openUri(sitio) } }) {
                        Text(station.radio, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Abrir la página de la radio",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaEstacion(
    estacion: EstacionCaiman,
    sonando: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val colores = estacion.colores.mapNotNull { parseColor(it) }
    val fondo = if (colores.size >= 2) Brush.verticalGradient(listOf(colores[1], colores[0]))
    else Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface))

    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(fondo),
            contentAlignment = Alignment.Center,
        ) {
            if (estacion.portada != null) {
                AsyncImage(
                    model = estacion.portada,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Rounded.Radio, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
            }
            if (sonando) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    PlayingBars(color = Color.White, animando = isPlaying)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            estacion.nombre,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (sonando) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            estacion.lema,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "con ${estacion.locutor}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun CenteredBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

private fun parseColor(hex: String): Color? =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
