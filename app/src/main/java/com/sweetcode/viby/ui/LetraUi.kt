package com.sweetcode.viby.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweetcode.viby.data.Letra
import kotlinx.coroutines.delay

/** Las letras se adelantan un pelo: leer la línea justo cuando se canta llega tarde. */
private const val ADELANTO_MS = 250L

/**
 * La posición avanzando sola entre las actualizaciones del reproductor (llegan cada
 * medio segundo): así la línea resaltada cambia a tiempo y no a saltos.
 */
@Composable
fun rememberPosicionFluida(positionMs: Long, isPlaying: Boolean): State<Long> {
    val pos = remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying) {
        val base = positionMs
        val t0 = SystemClock.elapsedRealtime()
        pos.longValue = base
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(80)
            pos.longValue = base + (SystemClock.elapsedRealtime() - t0)
        }
    }
    return pos
}

/**
 * La tira de karaoke: la línea que se canta y la que sigue. Tocarla abre la letra
 * completa. Si la letra no está sincronizada, invita a verla.
 */
@Composable
fun TarjetaLetra(
    letra: Letra,
    posicion: State<Long>,
    acento: Color,
    onAbrir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val indice by remember(letra) {
        derivedStateOf { letra.lineaEn(posicion.value + ADELANTO_MS) }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onAbrir, onClickLabel = "Ver la letra completa")
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = acento, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (!letra.sincronizada) {
                Text(
                    text = if (letra.instrumental && letra.texto == null) "INSTRUMENTAL" else "LETRA",
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = Color.White.copy(alpha = 0.45f),
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = letra.texto?.lineSequence()?.firstOrNull { it.isNotBlank() }?.let { "$it…" }
                        ?: "Aquí no se canta: puro ritmo",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else AnimatedContent(
                targetState = indice,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith
                        (fadeOut(tween(160)) + slideOutVertically { -it / 2 })
                },
                label = "lineaKaraoke",
            ) { i ->
                Column {
                    Text(
                        text = textoDe(letra, i),
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sigue = letra.lineas.getOrNull(i + 1)?.texto
                    if (!sigue.isNullOrBlank()) {
                        Text(
                            text = sigue,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun textoDe(letra: Letra, i: Int): String = when {
    i < 0 -> "♪  ♪  ♪"
    else -> letra.lineas[i].texto.ifBlank { "♪" }
}

/**
 * La letra completa en el lugar del disco. Sincronizada: la línea que se canta se
 * resalta y se mantiene a la vista; tocar una línea salta a ese momento.
 */
@Composable
fun PanelLetra(
    letra: Letra,
    posicion: State<Long>,
    acento: Color,
    onSeek: ((Long) -> Unit)?,
    onCerrar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black.copy(alpha = 0.35f))
    ) {
        if (letra.sincronizada) {
            val indice by remember(letra) {
                derivedStateOf { letra.lineaEn(posicion.value + ADELANTO_MS) }
            }
            val lista = rememberLazyListState()
            LaunchedEffect(indice) {
                // Si estás deslizando a mano no se te quita la lectura.
                if (lista.isScrollInProgress) return@LaunchedEffect
                val alto = lista.layoutInfo.viewportSize.height
                lista.animateScrollToItem(indice.coerceAtLeast(0), scrollOffset = -alto / 3)
            }
            LazyColumn(
                state = lista,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(letra.lineas) { i, linea ->
                    val actual = i == indice
                    val color by animateColorAsState(
                        targetValue = when {
                            actual -> acento
                            i < indice -> Color.White.copy(alpha = 0.35f)
                            else -> Color.White.copy(alpha = 0.7f)
                        },
                        animationSpec = tween(250),
                        label = "colorLinea",
                    )
                    Text(
                        text = linea.texto.ifBlank { "♪" },
                        fontSize = if (actual) 22.sp else 19.sp,
                        lineHeight = 26.sp,
                        fontWeight = if (actual) FontWeight.Black else FontWeight.Bold,
                        color = color,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (onSeek != null) Modifier.clickable { onSeek(linea.ms) } else Modifier
                            )
                            .padding(vertical = 2.dp),
                    )
                }
            }
        } else {
            Text(
                text = letra.texto ?: "Instrumental: aquí no se canta, se baila.",
                fontSize = 17.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 40.dp),
            )
        }
        // Encabezado encima del texto, con su degradado para que no se encimen.
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.75f),
                        1f to Color.Transparent,
                    )
                )
                .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (letra.sincronizada) "LETRA" else "LETRA · SIN SINCRONIZAR",
                fontSize = 10.sp,
                letterSpacing = 1.3.sp,
                fontWeight = FontWeight.Bold,
                color = acento,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "lrclib.net",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.35f),
            )
            IconButton(onClick = onCerrar) {
                Icon(Icons.Rounded.Album, contentDescription = "Volver al disco", tint = Color.White)
            }
        }
    }
}
