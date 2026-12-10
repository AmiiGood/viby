package com.sweetcode.viby.escritorio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun BarraReproductor(app: App) {
    val r = app.reproductor
    val actual by r.actual.collectAsState()
    val sonando by r.sonando.collectAsState()
    val posicion by r.posicion.collectAsState()
    val duracion by r.duracion.collectAsState()
    val aleatorio by app.ajustes.aleatorio.flujo.collectAsState()
    val repetir by app.ajustes.repetir.flujo.collectAsState()
    val volumen by app.ajustes.volumen.flujo.collectAsState()
    val favs by app.favoritas.flujo.collectAsState()
    val radio by app.radio.activa.collectAsState()
    val diciendo by app.locutora.diciendo.collectAsState()
    val hay = actual != null

    Row(
        Modifier.fillMaxWidth().background(Colores.superficie).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Izquierda: qué suena.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Caratula(app, actual, 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(actual?.titulo ?: "Nada sonando", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(actual?.artista ?: "Elige una canción o enciende Radio Jinx", color = Colores.apagado,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actual?.let { c ->
                val fav = c.id in favs
                IconButton(onClick = { app.favoritas.alternar(c.id) }) {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita",
                        tint = if (fav) Colores.favorito else Colores.apagado)
                }
            }
        }

        // Centro: controles y barra de tiempo.
        Column(Modifier.weight(1.3f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { app.ajustes.aleatorio.poner(!aleatorio); r.ponerAleatorio(!aleatorio) }) {
                    Icon(Icons.Rounded.Shuffle, "Aleatorio", tint = if (aleatorio) Colores.acento else Colores.apagado)
                }
                IconButton(onClick = r::anterior, enabled = hay) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                FilledIconButton(
                    onClick = r::alternar, enabled = hay, modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Colores.texto, contentColor = Colores.fondo),
                ) { Icon(if (sonando) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (sonando) "Pausa" else "Reproducir") }
                IconButton(onClick = r::siguiente, enabled = hay) { Icon(Icons.Rounded.SkipNext, "Siguiente") }
                IconButton(onClick = r::ciclarRepetir) {
                    Icon(if (repetir == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir",
                        tint = if (repetir > 0) Colores.acento else Colores.apagado)
                }
            }
            BarraTiempo(posicion, duracion, hay) { r.buscar(it) }
        }

        // Derecha: Jinx, radio y volumen.
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (radio) {
                Row(
                    Modifier.background(Colores.rojoContenedor, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Radio, null, Modifier.size(16.dp), tint = Colores.rojoSobreContenedor)
                    Spacer(Modifier.width(4.dp))
                    Text("Al aire", color = Colores.rojoSobreContenedor, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.width(8.dp))
            }
            Consejo("Jinx, di algo") {
                IconButton(onClick = app.locutora::hablarAhora, enabled = hay && diciendo == null) {
                    Icon(Icons.Rounded.RecordVoiceOver, "Jinx, di algo", tint = if (hay) Colores.acento else Colores.apagado)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Colores.apagado)
            Slider(
                volumen.toFloat(), { app.ajustes.volumen.poner(it.toDouble()) }, Modifier.width(120.dp),
                colors = SliderDefaults.colors(thumbColor = Colores.texto, activeTrackColor = Colores.texto),
            )
        }
    }
}

@Composable
private fun BarraTiempo(posicion: Long, duracion: Long, hay: Boolean, buscar: (Long) -> Unit) {
    var arrastrando by remember { mutableStateOf<Float?>(null) }
    val total = duracion.coerceAtLeast(1)
    val valor = arrastrando ?: (posicion.toFloat() / total).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(tiempo(arrastrando?.let { (it * total).toLong() } ?: posicion), style = MaterialTheme.typography.labelSmall,
            color = Colores.apagado, modifier = Modifier.width(44.dp))
        Box(Modifier.weight(1f).height(24.dp), contentAlignment = Alignment.Center) {
            Slider(
                valor, { arrastrando = it }, enabled = hay && duracion > 0,
                onValueChangeFinished = { arrastrando?.let { buscar((it * total).toLong()) }; arrastrando = null },
                colors = SliderDefaults.colors(thumbColor = Colores.acento, activeTrackColor = Colores.acento),
            )
        }
        Text(tiempo(duracion), style = MaterialTheme.typography.labelSmall, color = Colores.apagado,
            modifier = Modifier.width(44.dp).padding(start = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Consejo(texto: String, contenido: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(texto) } },
        state = rememberTooltipState(),
    ) { contenido() }
}
