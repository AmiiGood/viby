package com.sweetcode.viby.ui

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sweetcode.viby.model.Song
import coil.compose.AsyncImage
import com.sweetcode.viby.ui.components.AlbumArt
import com.sweetcode.viby.ui.components.AudioCover
import com.sweetcode.viby.ui.components.AvisoTemporizador
import com.sweetcode.viby.data.Letra
import com.sweetcode.viby.data.Letras
import com.sweetcode.viby.ui.components.BotonJinx
import com.sweetcode.viby.ui.components.BotonTemporizador
import com.sweetcode.viby.ui.components.BurbujaJinx
import com.sweetcode.viby.data.FrecuenciaJinx
import com.sweetcode.viby.data.Jinx
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.ui.theme.VibyPalette
import com.sweetcode.viby.ui.theme.rememberVibyPalette
import androidx.compose.runtime.Stable
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import kotlin.math.roundToInt

/**
 * Posición de búsqueda compartida entre el disco y la barra mientras se arrastra.
 *
 * Es `null` cuando nadie está buscando (se muestra la posición real de la canción).
 * Al girar el disco se escribe aquí, y la barra de abajo la lee para moverse en vivo
 * hacia donde va a caer; y al arrastrar la barra, el brazo del disco la sigue. Así
 * los dos quedan conectados en vez de ir cada uno por su lado.
 */
@Stable
private class ScrubController {
    var fraccion by mutableStateOf<Float?>(null)
}

@Composable
fun NowPlayingScreen(
    song: Song,
    state: PlayerUiState,
    isFavorite: Boolean,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    nextSong: Song? = null,
    queue: List<Song> = emptyList(),
    currentIndex: Int = -1,
    onPlayQueueIndex: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    jinxActivo: Boolean = false,
    onToggleJinx: () -> Unit = {},
    frecuenciaJinx: FrecuenciaJinx = FrecuenciaJinx.NORMAL,
    onElegirFrecuenciaJinx: (FrecuenciaJinx) -> Unit = {},
) {
    // Lado B: voltear el disco muestra la cola.
    var ladoB by remember { mutableStateOf(false) }
    // Letra: de LRCLIB, solo para tu música (la radio no tiene posición que seguir).
    val contexto = LocalContext.current
    val esLocal = state.currentStation == null && state.previewUrl == null &&
        song.uri.scheme != "http" && song.uri.scheme != "https"
    val letra by produceState<Letra?>(null, song.id, esLocal) {
        value = null
        if (esLocal) value = Letras.de(contexto, song)
    }
    var verLetra by remember { mutableStateOf(false) }
    if (letra == null && verLetra) verLetra = false
    val posicion = rememberPosicionFluida(state.positionMs, state.isPlaying)
    // Modo Jinx: subtítulos de lo que dice la locutora.
    val jinxDice by Jinx.diciendo.collectAsStateWithLifecycle()
    // Búsqueda compartida disco↔barra (ver ScrubController).
    val scrub = remember { ScrubController() }
    // Una emisora no tiene caratula embebida que extraer de su URL: la portada
    // la resuelve el servicio y llega ya como fichero en artworkUri.
    val artModel: Any = state.artworkUri?.takeIf { state.currentStation != null || state.previewUrl != null }
        ?: AudioCover(song.uri)

    // El color sale de la carátula: es la idea entera de esta dirección.
    val paletaBase = rememberVibyPalette(songUri = song.uri, artworkUri = state.artworkUri)

    // Modo Jinx: la paleta se va a neón Arcane (acento que respira despacio entre
    // magenta y azul eléctrico) y el fondo se oscurece. Todo lo de abajo usa [paleta], así que con
    // reasignarla aquí el lavado visual se propaga solo.
    val transicionJinx = rememberInfiniteTransition(label = "jinx")
    val jinxAcento by transicionJinx.animateColor(
        initialValue = Color(0xFFFF2D95),      // magenta
        targetValue = Color(0xFF00E5FF),       // azul eléctrico
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "jinxAcento",
    )
    val paleta = if (jinxActivo) paletaBase.copy(
        acento = jinxAcento,
        acentoSuave = jinxAcento.copy(alpha = 0.22f),
        fondoInicio = Color(0xFF1A0410),
        fondoMedio = Color(0xFF0B0206),
        fondoFin = Color(0xFF000000),
    ) else paletaBase

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to paleta.fondoInicio,
                    0.45f to paleta.fondoMedio,
                    1f to paleta.fondoFin,
                )
            )
    ) {
        // Se compara el tamaño real y no la orientación declarada: así también
        // acierta en pantalla dividida y en ventanas redimensionables.
        val esHorizontal = maxWidth > maxHeight

        Column(
            // navigationBarsPadding es imprescindible: con navegacion de tres
            // botones (o la barra de tareas de Samsung) el contenido de abajo
            // quedaba debajo del sistema. Con gestos apenas se notaba.
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    horizontal = 24.dp,
                    vertical = if (esHorizontal) 10.dp else 24.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Barra superior
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Cerrar",
                        tint = Color.White,
                    )
                }
                Text(
                    text = (state.currentStation?.name ?: song.album.ifBlank { "Tu biblioteca" })
                        .uppercase(),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 10.sp,
                    letterSpacing = 1.3.sp,
                    color = Color.White.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Voltear el disco para ver la cola (Lado B).
                if (!esHorizontal && state.currentStation == null) {
                    IconButton(onClick = { ladoB = !ladoB; verLetra = false }) {
                        Icon(
                            imageVector = if (ladoB) Icons.Rounded.Album
                            else Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = if (ladoB) "Ver disco" else "Ver cola",
                            tint = Color.White,
                        )
                    }
                }
                // Modo Jinx: tocar enciende/apaga; mantener presionado elige la frecuencia.
                BotonJinx(
                    activo = jinxActivo,
                    frecuencia = frecuenciaJinx,
                    acento = paleta.acento,
                    onToggle = onToggleJinx,
                    onElegirFrecuencia = onElegirFrecuenciaJinx,
                    onPedirHablar = { Jinx.pedirHablar() },
                )
                // Chip que muestra (y permite cambiar) la salida de audio actual.
                SalidaDeAudio()
                BotonTemporizador(paleta.acento)
            }

            AvisoTemporizador(paleta.acento)

            // En horizontal la carátula cuadrada a todo el ancho no cabe de alto:
            // en una tablet apaisada empuja controles y texto fuera de pantalla.
            // Ahí se pasa a dos columnas y la carátula se mide por el alto.
            if (esHorizontal) {
                // Como en una pantalla de asistente: la carátula manda a la
                // izquierda con el transporte justo debajo, y la información
                // ocupa la derecha. Así ninguna columna se queda sin alto y el
                // botón de play conserva su círculo.
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(0.42f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val l = letra
                            if (verLetra && l != null) PanelLetra(
                                letra = l,
                                posicion = posicion,
                                acento = paleta.acento,
                                onSeek = onSeek,
                                onCerrar = { verLetra = false },
                                modifier = Modifier.fillMaxSize(),
                            ) else Caratula(
                                song = song,
                                state = state,
                                artModel = artModel,
                                acento = paleta.acento,
                                // matchHeightConstraintsFirst: por defecto aspectRatio
                                // se ajusta al ancho, y aquí el lado corto es el alto.
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(1f, matchHeightConstraintsFirst = true),
                                proporcion = 0.97f,
                                velocidad = 1f,
                                scrub = scrub,
                                onNext = onNext,
                                onPrevious = onPrevious,
                                onSeek = onSeek,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        ControlesTransporte(
                            state, paleta, onPlayPause, onNext, onPrevious,
                        )
                    }
                    Spacer(Modifier.width(32.dp))
                    Column(
                        modifier = Modifier.weight(0.58f).fillMaxHeight(),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        InfoPista(song, state, isFavorite, onToggleFavorite)
                        Spacer(Modifier.height(24.dp))
                        Progreso(state, paleta, scrub, onSeek)
                        Spacer(Modifier.height(16.dp))
                        ControlesSecundarios(
                            state, paleta, onToggleShuffle, onCycleRepeat,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                        letra?.takeIf { !verLetra }?.let { l ->
                            Spacer(Modifier.height(16.dp))
                            TarjetaLetra(l, posicion, paleta.acento, onAbrir = { verLetra = true })
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                // Disco por delante; al voltear (Lado B) muestra la cola.
                val flip by animateFloatAsState(
                    targetValue = if (ladoB) 180f else 0f,
                    animationSpec = tween(480),
                    label = "flip",
                )
                Box(
                    modifier = Modifier
                        .weight(8f, fill = false)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            rotationY = flip
                            cameraDistance = 16f * density
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val l = letra
                    if (flip <= 90f && verLetra && l != null) {
                        PanelLetra(
                            letra = l,
                            posicion = posicion,
                            acento = paleta.acento,
                            onSeek = onSeek,
                            onCerrar = { verLetra = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (flip <= 90f) {
                        Caratula(
                            song = song,
                            state = state,
                            artModel = artModel,
                            acento = paleta.acento,
                            modifier = Modifier.fillMaxSize(),
                            velocidad = 1f,
                            scrub = scrub,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onSeek = onSeek,
                        )
                    } else {
                        ColaLadoB(
                            queue = queue,
                            currentIndex = currentIndex,
                            acento = paleta.acento,
                            onPlay = onPlayQueueIndex,
                            onRemove = onRemoveFromQueue,
                            modifier = Modifier.fillMaxSize().graphicsLayer { rotationY = 180f },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                InfoPista(song, state, isFavorite, onToggleFavorite)
                Spacer(Modifier.height(12.dp))
                ProgresoYControles(
                    state, paleta, scrub, onSeek, onPlayPause,
                    onNext, onPrevious, onToggleShuffle, onCycleRepeat,
                )
                Spacer(Modifier.weight(1f))
            }

            // La tira de karaoke ocupa el lugar de «A continuación» mientras hay letra
            // y no está abierta en grande.
            val tira = letra?.takeIf { !ladoB && !verLetra && !esHorizontal }
            if (tira != null) {
                Spacer(Modifier.height(20.dp))
                TarjetaLetra(tira, posicion, paleta.acento, onAbrir = { verLetra = true })
                Spacer(Modifier.height(8.dp))
            }
            // Lo que viene después. Una emisora no tiene cola, así que solo sale
            // cuando de verdad hay una canción siguiente.
            if (tira == null && !ladoB && !esHorizontal && nextSong != null && state.currentStation == null) {
                // Separación mínima pase lo que pase: el espaciador flexible de
                // arriba vale cero en cuanto la pantalla se queda sin sitio.
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = { ladoB = true })
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumArt(
                        uri = nextSong.uri,
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "A CONTINUACIÓN",
                            fontSize = 9.sp,
                            letterSpacing = 1.2.sp,
                            color = Color.White.copy(alpha = 0.45f),
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "${nextSong.title} · ${nextSong.artist}",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        // Subtítulos de Jinx, abajo y encima de todo. No interceptan toques.
        BurbujaJinx(
            // También con el modo apagado: con doble toque al rayo habla a petición.
            texto = jinxDice,
            acento = paleta.acento,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 120.dp),
        )
    }
}

/** Segundos que tarda el disco en dar una vuelta al reproducir. */
private const val SEG_POR_VUELTA = 10f

/** Segundos que avanza/retrocede por cada vuelta completa al hacer scratch. */
private const val SCRUB_SEG_POR_VUELTA = 45f

/**
 * La portada como un VINILO que gira (etiqueta = portada), con surcos y su brazo.
 *
 * El disco gira mientras suena y se detiene en pausa. Para buscar se ARRASTRA el
 * disco girándolo con el dedo, como en una mesa de DJ: el brazo solo lo sigue
 * (aguja del borde al centro según el avance).
 */
@Composable
private fun Caratula(
    song: Song,
    state: PlayerUiState,
    artModel: Any,
    acento: Color,
    modifier: Modifier = Modifier,
    // Cuánto de la caja ocupa el disco. El resto es el margen donde se ve el halo.
    proporcion: Float = 0.9f,
    // Multiplicador de velocidad de giro (Modo Jinx lo acelera).
    velocidad: Float = 1f,
    scrub: ScrubController,
    onNext: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
    onSeek: ((Long) -> Unit)? = null,
) {
    val angulo = remember { Animatable(0f) }
    LaunchedEffect(state.isPlaying, velocidad) {
        if (state.isPlaying) {
            val vueltas = 100_000f
            angulo.animateTo(
                targetValue = angulo.value + 360f * vueltas,
                animationSpec = tween(
                    durationMillis = (vueltas * SEG_POR_VUELTA * 1000 / velocidad).toInt(),
                    easing = LinearEasing,
                ),
            )
        }
    }

    val duracion = state.durationMs.coerceAtLeast(1L)
    // Offset de giro manual del disco. PERSISTE entre arrastres: al soltar, el disco
    // se queda donde lo dejaste (no vuelve a su sitio), que es lo natural del vinilo.
    var gradosScratch by remember { mutableStateOf(0f) }
    // La fracción mostrada (brazo del disco) sale del scrub compartido si alguien
    // está buscando (disco o barra), si no, de la posición real de la canción.
    val fraccion = scrub.fraccion ?: (state.positionMs.toFloat() / duracion).coerceIn(0f, 1f)
    // Lectura siempre fresca para arrancar el scratch desde donde va la canción.
    val fraccionActual by rememberUpdatedState((state.positionMs.toFloat() / duracion).coerceIn(0f, 1f))
    val puedeBuscar = onSeek != null && state.currentStation == null && state.durationMs > 0

    // Arrastrar/girar el disco = buscar (scratch de DJ). Escribe en el scrub
    // compartido para que la barra de abajo se mueva en vivo a donde va a caer.
    val discoGesto = if (!puedeBuscar) Modifier else Modifier.pointerInput(Unit) {
        val centro = Offset(size.width / 2f, size.height / 2f)
        fun anguloDe(p: Offset): Float =
            Math.toDegrees(atan2((p.y - centro.y).toDouble(), (p.x - centro.x).toDouble())).toFloat()
        var previo = 0f
        var acumulado = 0f
        var baseGrados = 0f
        var baseMs = 0f
        detectDragGestures(
            onDragStart = { pos ->
                baseMs = fraccionActual * duracion.toFloat()
                baseGrados = gradosScratch     // continúa desde donde quedó el disco
                acumulado = 0f
                previo = anguloDe(pos)
                scrub.fraccion = fraccionActual
            },
            onDragEnd = {
                val fr = scrub.fraccion ?: fraccionActual
                onSeek?.invoke((fr * duracion.toFloat()).toLong())
                scrub.fraccion = null
                // gradosScratch NO se resetea: el disco se queda donde lo soltaste.
            },
            onDragCancel = {
                scrub.fraccion = null
                gradosScratch = baseGrados     // cancelado: vuelve a como estaba
            },
        ) { cambio, _ ->
            val a = anguloDe(cambio.position)
            var d = a - previo
            if (d > 180f) d -= 360f
            if (d < -180f) d += 360f
            previo = a
            acumulado += d
            gradosScratch = baseGrados + acumulado
            val nuevoMs = (baseMs + (acumulado / 360f) * SCRUB_SEG_POR_VUELTA * 1000f)
                .coerceIn(0f, duracion.toFloat())
            scrub.fraccion = (nuevoMs / duracion.toFloat()).coerceIn(0f, 1f)
            cambio.consume()
        }
    }

    Box(
        modifier = modifier.then(discoGesto),
        contentAlignment = Alignment.Center,
    ) {
        // Halo del color de la portada: da profundidad.
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(acento.copy(alpha = 0.30f), Color.Transparent))
            )
        )
        // El disco: vinilo con surcos + la portada como etiqueta, girando juntos.
        Box(
            modifier = Modifier
                .fillMaxSize(proporcion)
                .aspectRatio(1f)
                .clip(CircleShape)
                .rotate(angulo.value + gradosScratch),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(Color(0xFF121212), radius = r)
                drawCircle(Color.White.copy(alpha = 0.08f), radius = r * 0.98f, style = Stroke(1.5.dp.toPx()))
                for (i in 1..14) {
                    drawCircle(
                        Color.White.copy(alpha = 0.04f),
                        radius = r * (0.46f + i * 0.037f),
                        style = Stroke(1f),
                    )
                }
            }
            // La etiqueta: la portada, en redondo.
            if (state.currentStation != null) {
                AsyncImage(
                    model = artModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(0.44f).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                AlbumArt(uri = song.uri, modifier = Modifier.fillMaxSize(0.44f).clip(CircleShape))
            }
            // Agujero central.
            Box(Modifier.fillMaxSize(0.03f).clip(CircleShape).background(Color(0xFF0A0A0A)))
        }
        // El brazo: solo indicador, la aguja va del borde al centro según el avance.
        Tonearm(
            fraccion = fraccion,
            acento = acento,
            modifier = Modifier.fillMaxSize(proporcion).aspectRatio(1f),
        )
    }
}

/**
 * Brazo del tocadiscos (solo indicador): la aguja se apoya cerca del borde al
 * empezar y avanza hacia el centro conforme suena.
 */
@Composable
private fun Tonearm(fraccion: Float, acento: Color, modifier: Modifier) {
    val fr = fraccion.coerceIn(0f, 1f)
    val cosB = cos(Math.toRadians(-38.0)).toFloat()
    val sinB = sin(Math.toRadians(-38.0)).toFloat()
    Canvas(modifier) {
        val radio = size.minDimension / 2f
        val centro = Offset(size.width / 2f, size.height / 2f)
        val rExterior = radio * 0.92f
        val rInterior = radio * 0.46f
        val rAguja = rExterior - (rExterior - rInterior) * fr
        val aguja = Offset(centro.x + rAguja * cosB, centro.y + rAguja * sinB)
        val pivote = Offset(size.width * 0.92f, size.height * 0.06f)
        drawCircle(Color(0xFF3A3A3A), radius = radio * 0.07f, center = pivote)
        drawLine(
            color = Color(0xFFCFCFCF),
            start = pivote,
            end = aguja,
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(acento, radius = radio * 0.04f, center = aguja)
    }
}

/** Lado B: la cola. Toca una canción para saltar a ella; la actual va marcada. */
@Composable
private fun ColaLadoB(
    queue: List<Song>,
    currentIndex: Int,
    acento: Color,
    onPlay: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF141414)),
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(
                "LADO B · EN COLA",
                fontSize = 10.sp,
                letterSpacing = 1.3.sp,
                color = Color.White.copy(alpha = 0.5f),
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(10.dp))
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("La cola está vacía.", color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(queue, key = { _, s -> s.id }) { i, s ->
                        val esActual = i == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlay(i) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    s.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (esActual) FontWeight.Bold else FontWeight.Medium,
                                    color = if (esActual) acento else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    s.artist,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.5f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!esActual) {
                                IconButton(onClick = { onRemove(i) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Quitar de la cola",
                                        tint = Color.White.copy(alpha = 0.4f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Título con el favorito al lado, artista y álbum. */
@Composable
private fun InfoPista(
    song: Song,
    state: PlayerUiState,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
) {
    // Título / artista / álbum, centrados. El favorito va a la derecha del título.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Spacer(Modifier.size(48.dp))
        Text(
            text = song.title,
            fontSize = 26.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.4).sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite
                else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "Quitar de favoritos"
                else "Agregar a favoritos",
                tint = if (isFavorite) MaterialTheme.colorScheme.tertiary
                else Color.White.copy(alpha = 0.55f),
            )
        }
    }
    Spacer(Modifier.height(2.dp))
    Text(
        text = song.artist,
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.62f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
    // Tercer nivel: el álbum daba contexto y no estaba en ningún sitio.
    val radio by Jinx.radio.collectAsStateWithLifecycle()
    val album = listOfNotNull(
        song.album.ifBlank { null },
        state.currentStation?.subtitle?.ifBlank { null },
    ).firstOrNull()
    val contexto = if (radio && state.currentStation == null) listOfNotNull("Radio Jinx", album).joinToString(" · ") else album
    if (contexto != null) {
        Spacer(Modifier.height(3.dp))
        Text(
            text = contexto,
            fontSize = 12.sp,
            color = if (radio) Color(0xFFFF2D95).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.34f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }

    Spacer(Modifier.height(20.dp))

}
/** Progreso (o EN VIVO) con sus tiempos. */
@Composable
private fun Progreso(
    state: PlayerUiState,
    paleta: VibyPalette,
    scrub: ScrubController,
    onSeek: (Long) -> Unit,
) {
    if (state.currentStation != null) {
        LiveIndicator(paleta.acento)
    } else {
        SeekBar(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            acento = paleta.acento,
            scrub = scrub,
            onSeek = onSeek,
        )
    }
}

/**
 * Anterior, play/pausa y siguiente.
 *
 * El botón lleva tamaño fijo y va dentro de un Box con alto reservado: sin eso,
 * cuando la fila se queda sin espacio vertical Compose lo comprime y el círculo
 * sale como un óvalo, que es lo que pasaba en horizontal.
 */
@Composable
private fun ControlesTransporte(
    state: PlayerUiState,
    paleta: VibyPalette,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    diametro: Dp = 76.dp,
) {
    Row(
        modifier = Modifier.height(diametro),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = "Anterior",
                tint = Color.White,
                modifier = Modifier.size(42.dp),
            )
        }
        Surface(
            shape = CircleShape,
            color = paleta.acento,
            modifier = Modifier.size(diametro),
        ) {
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause
                    else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pausar" else "Reproducir",
                    tint = paleta.sobreAcento,
                    modifier = Modifier.size(diametro * 0.45f),
                )
            }
        }
        IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = "Siguiente",
                tint = Color.White,
                modifier = Modifier.size(42.dp),
            )
        }
    }
}

/** Aleatorio y repetir: secundarios, se separan del transporte en horizontal. */
@Composable
private fun ControlesSecundarios(
    state: PlayerUiState,
    paleta: VibyPalette,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggleShuffle, modifier = Modifier.size(52.dp)) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "Aleatorio",
                modifier = Modifier.size(28.dp),
                tint = if (state.shuffleEnabled) paleta.acento
                else Color.White.copy(alpha = 0.45f),
            )
        }
        IconButton(onClick = onCycleRepeat, modifier = Modifier.size(52.dp)) {
            Icon(
                imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE)
                    Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = "Repetir",
                modifier = Modifier.size(28.dp),
                tint = if (state.repeatMode == Player.REPEAT_MODE_OFF)
                    Color.White.copy(alpha = 0.45f) else paleta.acento,
            )
        }
    }
}

/** Disposición vertical: progreso y una sola fila con los cinco controles. */
@Composable
private fun ProgresoYControles(
    state: PlayerUiState,
    paleta: VibyPalette,
    scrub: ScrubController,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    Progreso(state, paleta, scrub, onSeek)
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggleShuffle) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "Aleatorio",
                tint = if (state.shuffleEnabled) paleta.acento
                else Color.White.copy(alpha = 0.45f),
            )
        }
        ControlesTransporte(state, paleta, onPlayPause, onNext, onPrevious)
        IconButton(onClick = onCycleRepeat) {
            Icon(
                imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE)
                    Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = "Repetir",
                tint = if (state.repeatMode == Player.REPEAT_MODE_OFF)
                    Color.White.copy(alpha = 0.45f) else paleta.acento,
            )
        }
    }
}

@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    acento: Color,
    scrub: ScrubController,
    onSeek: (Long) -> Unit,
) {
    var anchoPx by remember { mutableStateOf(1f) }

    val duration = durationMs.coerceAtLeast(1L)
    // La fracción sale del scrub compartido (la pone esta barra O el disco al girar),
    // si no, de la posición real. Así la barra se mueve en vivo también con el disco.
    val fraccion = scrub.fraccion ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f)

    Column(Modifier.fillMaxWidth()) {
        // Línea con punto, dibujada a mano: el Slider de Material trae su propio
        // pulgar en forma de barra y marcas de tope que no son lo que pide el diseño.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .onSizeChanged { anchoPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            scrub.fraccion = (offset.x / anchoPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek(((scrub.fraccion ?: 0f) * duration).toLong())
                            scrub.fraccion = null
                        },
                        onDragCancel = { scrub.fraccion = null },
                    ) { change, _ ->
                        scrub.fraccion = (change.position.x / anchoPx).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onSeek(((offset.x / anchoPx).coerceIn(0f, 1f) * duration).toLong())
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.18f))
            )
            Box(
                Modifier.fillMaxWidth(fraccion).height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(acento)
            )
            Box(
                Modifier
                    .offset {
                        IntOffset((fraccion * anchoPx - 6.dp.toPx()).roundToInt(), 0)
                    }
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val shownPosition = scrub.fraccion?.let { (it * duration).toLong() } ?: positionMs
            Text(
                formatDuration(shownPosition),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.6f),
            )
            Text(
                formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.35f),
            )
        }
    }
}

/**
 * Sustituye a la barra de progreso cuando lo que suena es una emisora. Durante un
 * corte de Caimán FM dice qué suena ("ANUNCIO · Tacos El Pantano"); "siguiente" lo
 * salta y vuelve a la música.
 */
@Composable
private fun LiveIndicator(acento: Color) {
    val clip by com.sweetcode.viby.radio.CaimanAlAire.clip.collectAsStateWithLifecycle()
    clip?.let { c ->
        Text(
            text = "${c.etiqueta} · ${c.titulo}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = acento,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(acento)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "EN VIVO",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = acento,
        )
    }
}

/** Chip con la salida de audio actual; al tocarlo abre el selector del sistema. */
@Composable
private fun SalidaDeAudio() {
    val contexto = LocalContext.current
    val (icono, texto) = recordarSalida(contexto)
    val abrible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(if (abrible) Modifier.clickable { abrirSelectorDeSalida(contexto) } else Modifier)
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icono,
            contentDescription = "Salida de audio",
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            texto,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // El nombre de unos audífonos puede ser largo: que no empuje el título.
            modifier = Modifier.widthIn(max = 140.dp),
        )
    }
}

/** Igual que [salidaDeAudioActual] pero se recalcula al conectar/desconectar un dispositivo. */
@Composable
private fun recordarSalida(contexto: Context): Pair<ImageVector, String> {
    val am = remember(contexto) { contexto.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var pulso by remember { mutableStateOf(0) }
    DisposableEffect(am) {
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { pulso++ }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { pulso++ }
        }
        am.registerAudioDeviceCallback(cb, null)
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }
    return remember(pulso) { salidaDeAudioActual(contexto) }
}

private fun salidaDeAudioActual(contexto: Context): Pair<ImageVector, String> {
    val am = contexto.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return runCatching {
        val salidas = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        fun nombre(d: AudioDeviceInfo?, porDefecto: String): String =
            d?.productName?.toString()?.trim()?.ifBlank { null } ?: porDefecto
        val bt = salidas.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val cable = salidas.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        when {
            am.isBluetoothA2dpOn && bt != null -> Icons.Rounded.Bluetooth to nombre(bt, "Bluetooth")
            am.isBluetoothA2dpOn -> Icons.Rounded.Bluetooth to "Bluetooth"
            cable != null -> Icons.Rounded.Headphones to "Audífonos"
            else -> Icons.Rounded.Speaker to "Bocina"
        }
    }.getOrDefault(Icons.Rounded.Speaker to "Bocina")
}

private fun abrirSelectorDeSalida(contexto: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    // No hay constante pública para este panel; va por nombre y no existe en todos
    // los equipos, de ahí el runCatching.
    runCatching {
        contexto.startActivity(
            Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
                .putExtra("package_name", contexto.packageName)
        )
    }
}
