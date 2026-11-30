package com.sweetcode.viby.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweetcode.viby.data.Artista
import com.sweetcode.viby.data.ArtistInfo
import com.sweetcode.viby.data.InfoArtista

/**
 * Carga bio + fondo del artista mientras la pantalla está a la vista.
 *
 * Es un `produceState` (no un flujo del ViewModel) por lo mismo que la foto: solo
 * importa mientras se ve al artista. Se recarga si cambia [puedeRed], para que al
 * volver la conexión aparezca sin tener que salir y entrar.
 */
@Composable
fun recordarInfoDeArtista(artista: Artista, puedeRed: Boolean, info: ArtistInfo): InfoArtista {
    val datos by produceState(initialValue = InfoArtista(null, null), artista, puedeRed) {
        value = info.info(
            nombre = artista.nombre,
            otrosNombres = artista.unidos,
            clave = artista.clave,
            puedeRed = puedeRed,
        )
    }
    return datos
}

/**
 * Sección "Sobre el artista". Empieza recortada a unas líneas y se expande al
 * tocarla; si el texto es corto no muestra el "Ver más".
 */
@Composable
fun BioDeArtista(texto: String, acento: Color, modifier: Modifier = Modifier) {
    var expandido by remember(texto) { mutableStateOf(false) }
    // Solo ofrece "Ver más" si de verdad se recortó algo.
    var recortado by remember(texto) { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxWidth()
            .clickable(enabled = recortado || expandido) { expandido = !expandido }
            .padding(horizontal = 24.dp)
            .animateContentSize(),
    ) {
        Text(
            text = "Sobre el artista",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = acento,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = texto,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expandido) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expandido) recortado = it.hasVisualOverflow },
        )
        if (recortado || expandido) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (expandido) "Ver menos" else "Ver más",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = acento,
            )
        }
    }
}
