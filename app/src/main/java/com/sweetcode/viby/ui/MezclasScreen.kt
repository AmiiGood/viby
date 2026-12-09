package com.sweetcode.viby.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.data.Mezcla
import com.sweetcode.viby.data.MixCover
import com.sweetcode.viby.data.MixGenerator
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.ui.components.AlbumArt
import com.sweetcode.viby.ui.components.VibyTopBar

/**
 * Mezclas: "playlists" automáticas hechas con la propia biblioteca. Reemplaza al
 * viejo Descubrir (que recomendaba canciones de internet para descargar). Tocar una
 * mezcla la reproduce; también se puede guardar como lista de verdad.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MezclasScreen(
    songs: List<Song>,
    favorites: Set<String>,
    player: PlayerViewModel,
    onGuardar: (Mezcla) -> Unit,
    onBack: () -> Unit,
) {
    val contexto = LocalContext.current
    // El refresco cambia la semilla de "Sorpresa" (las demás son estables del día).
    var refresco by remember { mutableIntStateOf(0) }
    val mezclas = remember(songs, favorites, refresco) {
        MixGenerator.generar(songs, favorites, semillaSorpresa = System.nanoTime() + refresco)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VibyTopBar(title = "Mezclas", onBack = onBack) {
                IconButton(onClick = { refresco++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Re-barajar")
                }
            }
        },
    ) { padding ->
        if (mezclas.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(
                    "Agrega música a tu biblioteca y aquí te armo mezclas para escucharla.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val radio by player.radioJinx.collectAsStateWithLifecycle()
                com.sweetcode.viby.ui.components.TarjetaRadioJinx(alAire = radio, onClick = player::playRadioJinx)
            }
            item {
                Text(
                    "Hechas con tu música, sin conexión.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            items(mezclas, key = { it.id }) { mezcla ->
                TarjetaDeMezcla(
                    mezcla = mezcla,
                    onReproducir = { player.play(mezcla.canciones, 0) },
                    onGuardar = {
                        onGuardar(mezcla)
                        Toast.makeText(contexto, "Guardada en tus listas", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }
}

/** Mosaico 2x2 de carátulas de la mezcla; con menos de 4, una sola carátula. */
@Composable
private fun MosaicoDeMezcla(songs: List<Song>, modifier: Modifier = Modifier) {
    val caras = remember(songs) { MixCover.carasDistintas(songs) }
    if (caras.size < 4) {
        Box(modifier) {
            caras.firstOrNull()?.let { AlbumArt(it.uri, Modifier.fillMaxSize()) }
        }
        return
    }
    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AlbumArt(caras[0].uri, Modifier.weight(1f).fillMaxHeight())
            AlbumArt(caras[1].uri, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AlbumArt(caras[2].uri, Modifier.weight(1f).fillMaxHeight())
            AlbumArt(caras[3].uri, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun TarjetaDeMezcla(
    mezcla: Mezcla,
    onReproducir: () -> Unit,
    onGuardar: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onReproducir)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Portada: mosaico 2x2 de carátulas de la mezcla, con un play encima.
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            MosaicoDeMezcla(mezcla.canciones, Modifier.fillMaxSize())
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                mezcla.titulo,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                mezcla.subtitulo,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onGuardar) {
            Icon(
                Icons.Rounded.PlaylistAdd,
                contentDescription = "Guardar como lista",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
