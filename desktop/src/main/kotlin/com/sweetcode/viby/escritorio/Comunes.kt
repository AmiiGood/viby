package com.sweetcode.viby.escritorio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Los mismos colores que la app del teléfono. */
object Colores {
    val fondo = Color(0xFF0C0C0D)
    val superficie = Color(0xFF161617)
    val superficie2 = Color(0xFF202022)
    val acento = Color(0xFFD4232E)
    val acentoOscuro = Color(0xFFA31D23)
    val favorito = Color(0xFFFF4D6D)
    val texto = Color(0xFFECECEC)
    val apagado = Color(0xFF8A8A8A)
    val rojoContenedor = Color(0xFF3A1113)
    val rojoSobreContenedor = Color(0xFFF2B8BA)
}

val esquema: ColorScheme = darkColorScheme(
    primary = Colores.acento,
    onPrimary = Color.White,
    primaryContainer = Colores.rojoContenedor,
    onPrimaryContainer = Colores.rojoSobreContenedor,
    secondary = Colores.acento,
    secondaryContainer = Colores.superficie2,
    onSecondaryContainer = Colores.texto,
    background = Colores.fondo,
    onBackground = Colores.texto,
    surface = Colores.superficie,
    onSurface = Colores.texto,
    surfaceVariant = Colores.superficie2,
    onSurfaceVariant = Colores.apagado,
    surfaceContainer = Colores.superficie,
    surfaceContainerHigh = Colores.superficie2,
    surfaceContainerHighest = Colores.superficie2,
    outline = Color(0xFF3A3A3C),
)

fun cuantas(n: Int, una: String, varias: String) = if (n == 1) "1 $una" else "$n $varias"

fun tiempo(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** La portada de [c] (o una nota si no trae). */
@Composable
fun Caratula(app: App, c: Cancion?, tamano: Dp, grande: Boolean = false, esquinas: Dp = 6.dp) {
    val img: ImageBitmap? by produceState<ImageBitmap?>(null, c?.id, grande) {
        value = c?.let { withContext(Dispatchers.IO) { app.biblioteca.caratula(it, grande) } }
    }
    Box(
        Modifier.size(tamano).clip(RoundedCornerShape(esquinas)).background(Colores.superficie2),
        contentAlignment = Alignment.Center,
    ) {
        val i = img
        if (i != null) {
            Image(i, null, Modifier.size(tamano), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = Colores.apagado, modifier = Modifier.size(tamano / 2))
        }
    }
}

/** Una canción en una lista. */
@Composable
fun FilaCancion(
    app: App,
    c: Cancion,
    sonando: Boolean,
    favorita: Boolean,
    alTocar: () -> Unit,
    alFavorito: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (sonando) Colores.rojoContenedor.copy(alpha = 0.5f) else Color.Transparent)
            .clickable(onClick = alTocar)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Caratula(app, c, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sonando) {
                    Icon(Icons.Rounded.Equalizer, null, tint = Colores.acento, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    c.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (sonando) Colores.acento else Colores.texto, fontWeight = FontWeight.Medium,
                )
            }
            Text(
                "${c.artista} · ${c.album}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = Colores.apagado,
            )
        }
        IconButton(onClick = alFavorito) {
            Icon(
                if (favorita) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita",
                tint = if (favorita) Colores.favorito else Colores.apagado,
            )
        }
        Text(
            if (c.duracionMs > 0) tiempo(c.duracionMs) else "", style = MaterialTheme.typography.bodySmall,
            color = Colores.apagado, modifier = Modifier.width(44.dp),
        )
    }
}

@Composable
fun Titulo(texto: String, sub: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(texto, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = Colores.apagado, style = MaterialTheme.typography.bodyMedium)
    }
}
