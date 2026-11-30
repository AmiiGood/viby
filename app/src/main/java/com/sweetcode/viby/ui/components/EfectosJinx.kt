package com.sweetcode.viby.ui.components

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sweetcode.viby.data.EventoJinx
import com.sweetcode.viby.data.Jinx
import com.sweetcode.viby.data.NivelJinx
import com.sweetcode.viby.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val MAGENTA = Color(0xFFFF2D95)
private val CIAN = Color(0xFF00E5FF)
private val ROJO = Color(0xFFD4232E)
private val TINTAS = listOf(MAGENTA, CIAN, ROJO)
private const val GARABATOS = 5

/** Un grafiti pintado en pantalla: un tag (texto) y/o un garabato. */
data class Grafiti(
    val id: Long,
    val texto: String?,
    val garabato: Int,
    /** Posición como fracción del ancho/alto de la pantalla. */
    val x: Float,
    val y: Float,
    val rotacion: Float,
    val color: Color,
)

/** Estado de los efectos del Modo Jinx: temblor, flash, oscurecido, grafitis, cameo. */
@Stable
class EfectosJinx {
    val sacudidaX = Animatable(0f)
    val sacudidaY = Animatable(0f)
    val flash = Animatable(0f)
    val oscuro = Animatable(0f)
    val parpadeo = Animatable(0f)
    val grafitis = mutableStateListOf<Grafiti>()
    var cameo by mutableStateOf<Song?>(null)
    private var siguienteId = 0L

    /** Pinta un grafiti en un sitio al azar; se borra solo a los ~3.4 s. */
    fun pintar(texto: String?, scope: CoroutineScope) {
        val id = siguienteId++
        grafitis.add(
            Grafiti(
                id = id,
                texto = texto,
                garabato = Random.nextInt(GARABATOS),
                x = 0.05f + Random.nextFloat() * 0.45f,
                y = 0.10f + Random.nextFloat() * 0.62f,
                rotacion = -14f + Random.nextFloat() * 28f,
                color = TINTAS.random(),
            )
        )
        if (grafitis.size > 6) grafitis.removeAt(0)
        scope.launch {
            delay(3_400)
            grafitis.removeAll { it.id == id }
        }
    }

    suspend fun apagar() {
        grafitis.clear()
        cameo = null
        flash.snapTo(0f)
        oscuro.snapTo(0f)
        parpadeo.snapTo(0f)
        sacudidaX.snapTo(0f)
        sacudidaY.snapTo(0f)
    }
}

@Composable
fun rememberEfectosJinx(): EfectosJinx = remember { EfectosJinx() }

/** Desplaza el contenido con el temblor de las travesuras. */
fun Modifier.sacudidaJinx(efectos: EfectosJinx): Modifier = graphicsLayer {
    translationX = efectos.sacudidaX.value
    translationY = efectos.sacudidaY.value
}

/**
 * Escucha lo que hace el motor de caos y reacciona en el momento justo: temblor,
 * flash, oscurecido, grafitis y vibración. La vibración solo con la app a la vista
 * (no hace vibrar el teléfono en el bolsillo).
 */
@Composable
fun EscucharJinx(activo: Boolean, efectos: EfectosJinx) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(activo) {
        if (!activo) {
            efectos.apagar()
            return@LaunchedEffect
        }
        val scope = this
        val enPantalla = { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        efectos.pintar("¡JINX!", scope)
        Jinx.eventos.collect { evento ->
            when (evento) {
                is EventoJinx.Travesura -> efectos.pintar(evento.nombre, scope)
                EventoJinx.Carga -> scope.launch { efectos.oscuro.animateTo(0.55f, tween(60)) }
                EventoJinx.Boom -> {
                    scope.launch { efectos.oscuro.animateTo(0f, tween(80)) }
                    scope.launch {
                        efectos.flash.snapTo(0.85f)
                        efectos.flash.animateTo(0f, tween(380))
                    }
                    scope.launch { sacudir(efectos, fuerza = 34f, veces = 7, ms = 35) }
                    efectos.pintar(null, scope)
                    if (enPantalla()) vibrar(context, longArrayOf(0, 70, 40, 160), intArrayOf(0, 255, 0, 200))
                }
                EventoJinx.Disparo -> {
                    scope.launch { sacudir(efectos, fuerza = 9f, veces = 2, ms = 22) }
                    if (enPantalla()) vibrar(context, longArrayOf(0, 25), intArrayOf(0, 190))
                }
                EventoJinx.Mordida -> {
                    scope.launch {
                        efectos.parpadeo.snapTo(0.7f)
                        efectos.parpadeo.animateTo(0f, tween(140))
                    }
                    if (enPantalla()) vibrar(context, longArrayOf(0, 15), intArrayOf(0, 120))
                }
                is EventoJinx.CameoInicio -> {
                    efectos.cameo = evento.song
                    if (enPantalla()) vibrar(context, longArrayOf(0, 30, 60, 30), intArrayOf(0, 160, 0, 160))
                }
                EventoJinx.CameoFin -> efectos.cameo = null
            }
        }
    }
}

/** Temblor que va perdiendo fuerza. Si llega otro, el nuevo manda. */
private suspend fun sacudir(e: EfectosJinx, fuerza: Float, veces: Int, ms: Int) {
    repeat(veces) { i ->
        val f = fuerza * (1f - i.toFloat() / veces)
        coroutineScope {
            launch { e.sacudidaX.animateTo((Random.nextFloat() * 2f - 1f) * f, tween(ms)) }
            launch { e.sacudidaY.animateTo((Random.nextFloat() * 2f - 1f) * f, tween(ms)) }
        }
    }
    coroutineScope {
        launch { e.sacudidaX.animateTo(0f, tween(ms)) }
        launch { e.sacudidaY.animateTo(0f, tween(ms)) }
    }
}

private fun vibrar(context: Context, tiempos: LongArray, amplitudes: IntArray) {
    runCatching {
        val v = ContextCompat.getSystemService(context, Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        val efecto = if (v.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(tiempos, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(tiempos, -1)
        }
        v.vibrate(efecto)
    }
}

/** Capa que dibuja oscurecido, grafitis, cameo y flash por encima del reproductor. */
@Composable
fun CapaEfectosJinx(efectos: EfectosJinx, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val ancho = constraints.maxWidth.toFloat()
        val alto = constraints.maxHeight.toFloat()

        val negro = maxOf(efectos.oscuro.value, efectos.parpadeo.value)
        if (negro > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = negro)))
        }
        for (g in efectos.grafitis) {
            key(g.id) { GrafitiJinx(g, ancho, alto) }
        }
        CameoJinx(efectos.cameo, Modifier.align(Alignment.TopCenter).padding(top = 96.dp))
        val flash = efectos.flash.value
        if (flash > 0f) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash)))
        }
    }
}

@Composable
private fun GrafitiJinx(g: Grafiti, ancho: Float, alto: Float) {
    val aparicion = remember { Animatable(0f) }
    LaunchedEffect(g.id) {
        aparicion.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f))
        delay(2_300)
        aparicion.animateTo(0f, tween(800))
    }
    Box(
        Modifier
            .offset { IntOffset((g.x * ancho).roundToInt(), (g.y * alto).roundToInt()) }
            .graphicsLayer {
                rotationZ = g.rotacion
                val s = 0.6f + 0.4f * aparicion.value   // el spring rebota: "pop"
                scaleX = s
                scaleY = s
                alpha = aparicion.value.coerceIn(0f, 1f)
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (g.texto != null) TagJinx(g.texto, g.color)
            GarabatoJinx(
                tipo = g.garabato,
                color = g.color,
                semilla = g.id,
                modifier = Modifier.size(if (g.texto != null) 54.dp else 84.dp),
            )
        }
    }
}

/**
 * El tag: letras con la segunda tinta corrida (como un Riso mal registrado, la
 * misma estética de la app) y goteos de pintura debajo.
 */
@Composable
private fun TagJinx(texto: String, color: Color) {
    val estilo = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic,
        letterSpacing = (-1).sp,
    )
    val segunda = if (color == CIAN) MAGENTA else CIAN
    Box {
        Text(texto, style = estilo, color = segunda.copy(alpha = 0.8f), modifier = Modifier.offset(x = 2.5.dp, y = 2.dp))
        Text(texto, style = estilo, color = color)
        Canvas(Modifier.matchParentSize()) {
            val rnd = Random(texto.hashCode())
            repeat(3) {
                val x = size.width * (0.15f + rnd.nextFloat() * 0.7f)
                val largo = size.height * (0.25f + rnd.nextFloat() * 0.5f)
                val y0 = size.height * 0.82f
                drawLine(color, Offset(x, y0), Offset(x, y0 + largo), 2.5.dp.toPx(), StrokeCap.Round)
                drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(x, y0 + largo))
            }
        }
    }
}

/** Garabatos a mano alzada (con temblor de pulso) estilo Jinx. */
@Composable
private fun GarabatoJinx(tipo: Int, color: Color, semilla: Long, modifier: Modifier) {
    Canvas(modifier) {
        val rnd = Random(semilla)
        val m = size.minDimension
        val c = center
        val grosor = 3.dp.toPx()
        val trazo = Stroke(width = grosor, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun temblor() = (rnd.nextFloat() - 0.5f) * m * 0.06f
        when (tipo) {
            0 -> { // carita con ojos de X
                val r = m * 0.42f
                drawPath(circuloTembloroso(c, r, rnd, m), color, style = trazo)
                val ojo = m * 0.09f
                for (lado in listOf(-1f, 1f)) {
                    val o = Offset(c.x + lado * r * 0.4f, c.y - r * 0.2f)
                    drawLine(color, o + Offset(-ojo, -ojo), o + Offset(ojo, ojo), grosor, StrokeCap.Round)
                    drawLine(color, o + Offset(-ojo, ojo), o + Offset(ojo, -ojo), grosor, StrokeCap.Round)
                }
                val boca = Path().apply {
                    moveTo(c.x - r * 0.45f, c.y + r * 0.35f)
                    for (i in 1..6) {
                        lineTo(
                            c.x - r * 0.45f + i * r * 0.15f,
                            c.y + r * (if (i % 2 == 0) 0.35f else 0.5f) + temblor(),
                        )
                    }
                }
                drawPath(boca, color, style = trazo)
            }
            1 -> { // rayo
                val p = Path().apply {
                    moveTo(c.x + m * 0.12f + temblor(), c.y - m * 0.45f)
                    lineTo(c.x - m * 0.18f + temblor(), c.y + m * 0.02f)
                    lineTo(c.x + m * 0.05f + temblor(), c.y + m * 0.02f)
                    lineTo(c.x - m * 0.12f + temblor(), c.y + m * 0.45f)
                }
                drawPath(p, color, style = trazo)
            }
            2 -> { // espiral
                val p = Path()
                val pasos = 60
                for (i in 0..pasos) {
                    val f = i.toFloat() / pasos
                    val ang = f * 2.5f * 2f * PI.toFloat()
                    val rr = m * 0.45f * f + temblor() * 0.3f
                    val x = c.x + cos(ang) * rr
                    val y = c.y + sin(ang) * rr
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, color, style = trazo)
            }
            3 -> { // flecha curva
                val punta = Offset(c.x + m * 0.38f, c.y - m * 0.05f)
                val p = Path().apply {
                    moveTo(c.x - m * 0.42f, c.y + m * 0.25f)
                    quadraticTo(c.x - m * 0.05f + temblor(), c.y - m * 0.45f, punta.x, punta.y)
                }
                drawPath(p, color, style = trazo)
                drawLine(color, punta, punta + Offset(-m * 0.16f, -m * 0.06f), grosor, StrokeCap.Round)
                drawLine(color, punta, punta + Offset(-m * 0.06f, m * 0.15f), grosor, StrokeCap.Round)
            }
            else -> { // estallido
                repeat(9) { i ->
                    val ang = i / 9f * 2f * PI.toFloat() + temblor() * 0.05f
                    val r1 = m * 0.15f
                    val r2 = m * (0.38f + rnd.nextFloat() * 0.1f)
                    drawLine(
                        color,
                        Offset(c.x + cos(ang) * r1, c.y + sin(ang) * r1),
                        Offset(c.x + cos(ang) * r2, c.y + sin(ang) * r2),
                        grosor,
                        StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private fun circuloTembloroso(c: Offset, r: Float, rnd: Random, m: Float): Path = Path().apply {
    val pasos = 22
    for (i in 0..pasos) {
        val ang = i.toFloat() / pasos * 2f * PI.toFloat()
        val rr = r + (rnd.nextFloat() - 0.5f) * m * 0.05f
        val x = c.x + cos(ang) * rr
        val y = c.y + sin(ang) * rr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

/** El cameo: la portada de la canción que se coló, como sticker pegado con cinta. */
@Composable
private fun CameoJinx(song: Song?, modifier: Modifier) {
    // Recuerda la última, para que se vea mientras el sticker sale.
    var ultimo by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(song) { if (song != null) ultimo = song }
    val mostrar = song ?: ultimo
    AnimatedVisibility(
        visible = song != null,
        modifier = modifier,
        enter = scaleIn(spring(dampingRatio = 0.5f, stiffness = 400f), initialScale = 0.4f) + fadeIn(),
        exit = scaleOut(targetScale = 0.8f) + fadeOut(tween(300)),
    ) {
        if (mostrar == null) return@AnimatedVisibility
        Box(Modifier.graphicsLayer { rotationZ = -7f }) {
            Column(
                Modifier
                    .background(Color(0xFF0B0206))
                    .border(2.dp, MAGENTA)
                    .padding(10.dp)
                    .width(150.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlbumArt(uri = mostrar.uri, modifier = Modifier.size(130.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    "CAMEO",
                    color = CIAN,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    letterSpacing = 2.sp,
                )
                Text(
                    mostrar.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    mostrar.artist,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // La cinta que "pega" el sticker.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-9).dp)
                    .graphicsLayer { rotationZ = 5f }
                    .size(64.dp, 18.dp)
                    .background(Color.White.copy(alpha = 0.32f)),
            )
        }
    }
}

/**
 * El rayo del Modo Jinx. Tocar enciende/apaga; mantener presionado abre el menú
 * para elegir el nivel de caos (elegir uno también lo enciende).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BotonJinx(
    activo: Boolean,
    nivel: NivelJinx,
    acento: Color,
    onToggle: () -> Unit,
    onElegirNivel: (NivelJinx) -> Unit,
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
                    onClickLabel = if (activo) "Desactivar Modo Jinx" else "Activar Modo Jinx",
                    onLongClickLabel = "Elegir nivel de caos",
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Bolt,
                contentDescription = if (activo) "Modo Jinx: ${nivel.etiqueta}" else "Modo Jinx",
                tint = if (activo) acento else Color.White.copy(alpha = 0.55f),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text(
                "Nivel de caos",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            NivelJinx.entries.forEach { n ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(n.etiqueta, fontWeight = FontWeight.Bold)
                            Text(
                                n.descripcion,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailingIcon = if (activo && n == nivel) {
                        { Icon(Icons.Rounded.Check, contentDescription = "Nivel actual") }
                    } else {
                        null
                    },
                    onClick = {
                        menu = false
                        onElegirNivel(n)
                    },
                )
            }
        }
    }
}
