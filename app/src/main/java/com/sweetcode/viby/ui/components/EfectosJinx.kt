package com.sweetcode.viby.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweetcode.viby.data.FrecuenciaJinx

/**
 * El rayo del Modo Jinx. Tocar enciende/apaga a la locutora; doble toque la hace
 * hablar ya (Jinx a petición); mantener presionado abre el menú para elegir qué tan
 * seguido habla (elegir una también la enciende).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BotonJinx(
    activo: Boolean,
    frecuencia: FrecuenciaJinx,
    acento: Color,
    onToggle: () -> Unit,
    onElegirFrecuencia: (FrecuenciaJinx) -> Unit,
    onPedirHablar: () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClick = onToggle,
                    onLongClick = { menu = true },
                    onDoubleClick = onPedirHablar,
                    onClickLabel = if (activo) "Desactivar Modo Jinx" else "Activar Modo Jinx",
                    onLongClickLabel = "Elegir qué tan seguido habla Jinx",
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Bolt,
                contentDescription = if (activo) "Modo Jinx: ${frecuencia.etiqueta}" else "Modo Jinx",
                tint = if (activo) acento else Color.White.copy(alpha = 0.55f),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text(
                "Jinx al micrófono · doble toque: habla ya",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FrecuenciaJinx.entries.forEach { f ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(f.etiqueta, fontWeight = FontWeight.Bold)
                            Text(
                                f.descripcion,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailingIcon = if (activo && f == frecuencia) {
                        { Icon(Icons.Rounded.Check, contentDescription = "Actual") }
                    } else {
                        null
                    },
                    onClick = {
                        menu = false
                        onElegirFrecuencia(f)
                    },
                )
            }
        }
    }
}

/** Subtítulos de lo que Jinx está diciendo al aire. */
@Composable
fun BurbujaJinx(texto: String?, acento: Color, modifier: Modifier = Modifier) {
    // Se recuerda el último texto para que no desaparezca de golpe al animar la salida.
    var ultimo by remember { mutableStateOf("") }
    if (texto != null) ultimo = texto
    AnimatedVisibility(
        visible = texto != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, acento.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = acento,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "JINX",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = acento,
                )
                Text(
                    ultimo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
        }
    }
}
