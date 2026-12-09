package com.sweetcode.viby.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.data.Wrapped
import com.sweetcode.viby.data.WrappedAnual
import com.sweetcode.viby.ui.components.AlbumArt
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Magenta = Color(0xFFFF2D95)
private val Cian = Color(0xFF00E5FF)
private val Morado = Color(0xFFB44CFF)
private val Amarillo = Color(0xFFFFE600)
private val Fondo = Color(0xFF07030A)
private val Neon = Brush.linearGradient(listOf(Magenta, Morado, Cian))
private val Es = Locale.forLanguageTag("es-MX")

/** Cada historia del Wrapped. Las que no tienen datos se saltan. */
private enum class Historia(val auto: Boolean = true, val tinte: Color) {
    INTRO(tinte = Magenta),
    MINUTOS(tinte = Morado),
    PRIMERA(tinte = Cian),
    ARTISTAS(tinte = Magenta),
    CANCIONES(tinte = Amarillo),
    MESES(tinte = Cian),
    PERSONALIDAD(tinte = Morado),
    RACHA(tinte = Magenta),
    VEREDICTO(auto = false, tinte = Amarillo),
    FINAL(auto = false, tinte = Cian),
}

private const val DURACION_MS = 7_000

/**
 * Jinx Wrapped: tu año con Jinx en historias. Avanzan solas; toca a la derecha
 * para seguir, a la izquierda para volver y mantén para pausar.
 */
@Composable
fun WrappedScreen(
    vm: WrappedViewModel,
    onBack: () -> Unit,
    /** Reproduce estas canciones (ids de la biblioteca) en este orden. */
    onReproducir: (List<String>) -> Unit,
    /** Guarda estas canciones como playlist con ese nombre. */
    onGuardarPlaylist: (String, List<String>) -> Unit,
) {
    val wrapped by vm.wrapped.collectAsStateWithLifecycle()
    val anios by vm.anios.collectAsStateWithLifecycle()
    val conMusica by vm.conMusica.collectAsStateWithLifecycle()
    val w = wrapped

    // La música se va con la pantalla: al salir de la app se calla y vuelve al regresar.
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_STOP -> vm.detenerMusica()
                Lifecycle.Event.ON_START -> vm.iniciarMusica()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        onDispose {
            ciclo.removeObserver(observador)
            vm.detenerMusica()
        }
    }
    LaunchedEffect(w?.anio) { if (w != null && w.escuchas >= Wrapped.MINIMO) vm.iniciarMusica() }

    Box(Modifier.fillMaxSize().background(Fondo)) {
        when {
            w == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Magenta)
            w.escuchas < Wrapped.MINIMO -> PocoQueContar(w, onBack)
            else -> Historias(w, anios, conMusica, vm, onBack, onReproducir, onGuardarPlaylist)
        }
    }
}

@Composable
private fun Historias(
    w: WrappedAnual,
    anios: List<Int>,
    conMusica: Boolean,
    vm: WrappedViewModel,
    onBack: () -> Unit,
    onReproducir: (List<String>) -> Unit,
    onGuardarPlaylist: (String, List<String>) -> Unit,
) {
    val historias = remember(w) {
        Historia.entries.filter {
            when (it) {
                Historia.PRIMERA -> w.primera != null
                Historia.MESES -> w.mesFavorito != null
                Historia.RACHA -> w.rachaMax >= 2 || w.obsesion != null
                else -> true
            }
        }
    }
    var indice by rememberSaveable(w.anio) { mutableIntStateOf(0) }
    var pausado by remember { mutableStateOf(false) }
    val progreso = remember(w.anio) { Animatable(0f) }
    val historia = historias[indice.coerceIn(0, historias.lastIndex)]

    fun ir(a: Int) {
        indice = a.coerceIn(0, historias.lastIndex)
    }

    BackHandler(enabled = indice > 0) { ir(indice - 1) }

    // Avance automático: la barra se llena y pasa a la siguiente. Al pausar se
    // detiene donde va y sigue desde ahí. Todo en un solo efecto: si el reinicio
    // de la barra fuera aparte, este podría leer la barra llena de la historia
    // anterior y saltarse todas de golpe.
    val animandoIndice = remember(w.anio) { intArrayOf(-1) }
    LaunchedEffect(indice, pausado, w.anio) {
        if (!historia.auto) {
            progreso.snapTo(1f)
            animandoIndice[0] = indice
            return@LaunchedEffect
        }
        if (animandoIndice[0] != indice) {
            progreso.snapTo(0f)
            animandoIndice[0] = indice
        }
        if (pausado) return@LaunchedEffect
        val restante = ((1f - progreso.value) * DURACION_MS).toInt()
        progreso.animateTo(1f, tween(restante, easing = LinearEasing))
        ir(indice + 1)
    }

    val tinte by animateColorAsState(historia.tinte, tween(700), label = "tinte")

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(tinte.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = 1600f,
                )
            )
            .background(
                Brush.radialGradient(
                    listOf(Cian.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(1400f, 2600f),
                    radius = 1400f,
                )
            )
            // Tocar a los lados para moverse; mantener para pausar. Las dos últimas
            // tienen botones, así que ahí solo cuenta el lado izquierdo para volver.
            .pointerInput(historias, indice) {
                detectTapGestures(
                    onPress = {
                        pausado = true
                        tryAwaitRelease()
                        pausado = false
                    },
                    onTap = { o ->
                        if (o.x < size.width / 3f) ir(indice - 1)
                        else if (historia.auto) ir(indice + 1)
                    },
                )
            }
            .safeDrawingPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Barras(historias.size, indice, progreso.value)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "JINX WRAPPED · ${w.anio}",
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
                IconButton(onClick = vm::alternarMusica) {
                    Icon(
                        if (conMusica) Icons.Rounded.MusicNote else Icons.Rounded.MusicOff,
                        contentDescription = if (conMusica) "Silenciar música" else "Poner música",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
            AnimatedContent(
                targetState = historia,
                transitionSpec = {
                    (fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.94f)) togetherWith fadeOut(tween(250))
                },
                modifier = Modifier.fillMaxSize(),
                label = "historia",
            ) { h ->
                Box(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp)) {
                    when (h) {
                        Historia.INTRO -> Intro(w)
                        Historia.MINUTOS -> Minutos(w)
                        Historia.PRIMERA -> Primera(w)
                        Historia.ARTISTAS -> Artistas(w)
                        Historia.CANCIONES -> Canciones(w)
                        Historia.MESES -> Meses(w)
                        Historia.PERSONALIDAD -> Personalidad(w)
                        Historia.RACHA -> Racha(w)
                        Historia.VEREDICTO -> Veredicto(vm, onSeguir = { ir(indice + 1) })
                        Historia.FINAL -> Final(
                            w, anios, vm,
                            onOtraVez = { ir(0) },
                            onReproducir = onReproducir,
                            onGuardarPlaylist = onGuardarPlaylist,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Barras(total: Int, actual: Int, progreso: Float) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(total) { i ->
            val lleno = when {
                i < actual -> 1f
                i == actual -> progreso
                else -> 0f
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(lleno).background(Color.White))
            }
        }
    }
}

// ------------------------------------------------------------------ historias

@Composable
private fun BoxScope.Centro(contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        content = contenido,
    )
}

@Composable
private fun Etiqueta(texto: String, color: Color = Cian) {
    Text(texto.uppercase(), color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
}

@Composable
private fun DiceJinx(texto: String) {
    Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Amarillo, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(texto, color = Color.White.copy(alpha = 0.85f), fontSize = 17.sp, lineHeight = 24.sp)
    }
}

@Composable
private fun TextoNeon(texto: String, tam: Int, modifier: Modifier = Modifier) {
    Text(
        texto,
        style = androidx.compose.ui.text.TextStyle(brush = Neon),
        fontSize = tam.sp,
        lineHeight = (tam * 1.05).sp,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic,
        modifier = modifier,
    )
}

/** Un número que sube desde cero al entrar. */
@Composable
private fun Contador(valor: Long, tam: Int, color: Color = Color.White) {
    var objetivo by remember { mutableStateOf(0) }
    LaunchedEffect(valor) { objetivo = valor.toInt() }
    val n by animateIntAsState(objetivo, tween(1800), label = "contador")
    Text("%,d".format(n), color = color, fontSize = tam.sp, fontWeight = FontWeight.Black, lineHeight = tam.sp)
}

@Composable
private fun BoxScope.Intro(w: WrappedAnual) = Centro {
    Text("Tu", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    TextoNeon("${w.anio}", 120)
    Text("con Jinx", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    val desde = w.desde
    DiceJinx(
        if (desde != null && desde.dayOfYear > 15) {
            "Empecé a apuntar lo que escuchas el ${fecha(desde)}. Desde entonces no me perdí ni una. Esto fue lo que oí."
        } else {
            "Me pasé el año escuchando contigo, canción por canción. Esto fue lo que oí."
        }
    )
}

@Composable
private fun BoxScope.Minutos(w: WrappedAnual) = Centro {
    Etiqueta("Este año le diste")
    Contador(w.minutos, 84)
    Text("minutos de música", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    val dias = w.ms / 86_400_000
    DiceJinx(
        when {
            dias >= 2 -> "Eso son $dias días enteros sin parar. Yo aquí, sin quejarme… bueno, casi."
            w.horas >= 1 -> "Eso son ${w.horas} horas. ${w.escuchas} canciones, y me acuerdo de todas."
            else -> "${w.escuchas} canciones. Poquito, pero bien escogido."
        }
    )
}

@Composable
private fun BoxScope.Primera(w: WrappedAnual) = Centro {
    val p = w.primera ?: return@Centro
    Etiqueta("Tu ${w.anio} arrancó con")
    Spacer(Modifier.height(18.dp))
    AlbumArt(
        Uri.parse(p.id),
        Modifier.size(200.dp).rotate(-4f).clip(RoundedCornerShape(18.dp)).border(3.dp, Neon, RoundedCornerShape(18.dp)),
    )
    Spacer(Modifier.height(18.dp))
    Text(p.titulo, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(p.artista, color = Color.White.copy(alpha = 0.7f), fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val cuando = Instant.ofEpochMilli(p.inicio).atZone(ZoneId.systemDefault())
    DiceJinx("El ${fecha(cuando.toLocalDate())} a las ${cuando.format(DateTimeFormatter.ofPattern("H:mm"))}. Así empezó todo.")
}

@Composable
private fun BoxScope.Artistas(w: WrappedAnual) = Centro {
    val top = w.topArtistas.firstOrNull() ?: return@Centro
    Etiqueta("Tu artista del año", Magenta)
    TextoNeon(top.nombre, 52)
    Text("${top.ms / 60_000} minutos juntos", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(28.dp))
    w.topArtistas.drop(1).take(4).forEachIndexed { i, a ->
        Aparece(i) { Fila(i + 2, a.nombre, "${a.ms / 60_000} min") }
    }
    DiceJinx("Te supiste de memoria a ${top.nombre}. Y yo también, de tanto oírlo contigo.")
}

@Composable
private fun BoxScope.Canciones(w: WrappedAnual) = Centro {
    val top = w.topCanciones.firstOrNull() ?: return@Centro
    Etiqueta("Tu canción del año", Amarillo)
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        AlbumArt(
            Uri.parse(top.id),
            Modifier.size(110.dp).rotate(5f).clip(RoundedCornerShape(14.dp)).border(3.dp, Neon, RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(top.titulo, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(top.artista, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${top.veces} veces", color = Amarillo, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
    }
    Spacer(Modifier.height(24.dp))
    w.topCanciones.drop(1).take(4).forEachIndexed { i, s ->
        Aparece(i) { Fila(i + 2, s.titulo, "${s.veces}×", s.artista) }
    }
}

@Composable
private fun BoxScope.Meses(w: WrappedAnual) = Centro {
    val mes = w.mesFavorito ?: return@Centro
    Etiqueta("Tu mes más musical")
    TextoNeon(mes.getDisplayName(TextStyle.FULL, Es).replaceFirstChar { it.uppercase() }, 56)
    Spacer(Modifier.height(28.dp))
    val max = w.porMes.max().coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(180.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        w.porMes.forEachIndexed { i, ms ->
            var alto by remember { mutableStateOf(0f) }
            LaunchedEffect(Unit) { alto = ms.toFloat() / max }
            val animado by animateFloatAsState(alto, tween(900, delayMillis = i * 60), label = "mes")
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((150 * animado).dp.coerceAtLeast(3.dp))
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (i == mes.value - 1) Neon else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.25f))))
                )
                Spacer(Modifier.height(6.dp))
                Text("EFMAMJJASOND"[i].toString(), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
    }
    val minutosMes = w.porMes[mes.value - 1] / 60_000
    DiceJinx("$minutosMes minutos en un solo mes. ¿Qué te pasó en ${mes.getDisplayName(TextStyle.FULL, Es)}? Cuéntame todo.")
}

@Composable
private fun BoxScope.Personalidad(w: WrappedAnual) = Centro {
    val p = w.personalidad
    Etiqueta("Tu personalidad de oyente")
    Spacer(Modifier.height(12.dp))
    var grande by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grande = true }
    val escala by animateFloatAsState(if (grande) 1f else 0.3f, tween(700), label = "emoji")
    Text(p.emoji, fontSize = (96 * escala).sp)
    TextoNeon(p.titulo, 44)
    Spacer(Modifier.height(8.dp))
    Text(p.descripcion, color = Color.White, fontSize = 20.sp, lineHeight = 28.sp)
    if (w.horaPico >= 0) DiceJinx("Tu hora favorita para darle play: las ${w.horaPico}:00. Ahí es cuando más me escuchas.")
}

@Composable
private fun BoxScope.Racha(w: WrappedAnual) = Centro {
    if (w.rachaMax >= 2) {
        Etiqueta("Tu racha más larga", Magenta)
        Row(verticalAlignment = Alignment.Bottom) {
            Contador(w.rachaMax.toLong(), 96)
            Spacer(Modifier.width(10.dp))
            Text("días seguidos", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
        }
        w.rachaDesde?.let { d ->
            Text("Del ${fecha(d)} al ${fecha(d.plusDays(w.rachaMax - 1L))}", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
        }
        Spacer(Modifier.height(32.dp))
    }
    w.obsesion?.let { o ->
        Etiqueta("Y tu obsesión", Amarillo)
        Text("«${o.titulo}»", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            "${o.veces} veces" + (w.obsesionDia?.let { " el ${fecha(it)}" } ?: "") + ". En un solo día.",
            color = Color.White.copy(alpha = 0.8f), fontSize = 18.sp,
        )
        DiceJinx("No te juzgo. Yo también la tarareo ya.")
    }
}

@Composable
private fun BoxScope.Veredicto(vm: WrappedViewModel, onSeguir: () -> Unit) {
    val texto by vm.veredicto.collectAsStateWithLifecycle()
    val pensando by vm.pensando.collectAsStateWithLifecycle()
    val hablando by vm.hablando.collectAsStateWithLifecycle()
    Centro {
        Etiqueta("El veredicto de Jinx", Amarillo)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(2.dp, Neon, RoundedCornerShape(24.dp))
                .padding(22.dp)
        ) {
            if (texto == null || pensando) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = Magenta, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Jinx está pensando qué decir de tu año…", color = Color.White.copy(alpha = 0.8f), fontSize = 17.sp)
                }
            } else {
                Text("«$texto»", color = Color.White, fontSize = 21.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = vm::decir,
                enabled = texto != null && !pensando && !hablando,
                colors = ButtonDefaults.buttonColors(containerColor = Magenta, contentColor = Fondo),
            ) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (hablando) "Hablando…" else "Que lo diga", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = vm::otroVeredicto, enabled = !pensando) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Otro", color = Color.White)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onSeguir, modifier = Modifier.fillMaxWidth()) {
            Text("Ver mi resumen del año", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BoxScope.Final(
    w: WrappedAnual,
    anios: List<Int>,
    vm: WrappedViewModel,
    onOtraVez: () -> Unit,
    onReproducir: (List<String>) -> Unit,
    onGuardarPlaylist: (String, List<String>) -> Unit,
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var guardada by remember(w.anio) { mutableStateOf(false) }
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth().verticalScroll(rememberScrollState()),
    ) {
        TextoNeon("Tu ${w.anio}", 56)
        Text(
            "${w.personalidad.emoji} ${w.personalidad.titulo}",
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth()) {
            Dato("%,d".format(w.minutos), "minutos", Modifier.weight(1f))
            Dato("${w.escuchas}", "canciones", Modifier.weight(1f))
            Dato("${w.artistasDistintos}", "artistas", Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Etiqueta("Top artistas")
                w.topArtistas.take(5).forEachIndexed { i, a -> MiniFila(i + 1, a.nombre) }
            }
            Column(Modifier.weight(1f)) {
                Etiqueta("Top canciones")
                w.topCanciones.take(5).forEachIndexed { i, s -> MiniFila(i + 1, s.titulo) }
            }
        }
        Spacer(Modifier.height(22.dp))
        BotonNeon("COMPARTIR MI WRAPPED", Icons.Rounded.Share) {
            alcance.launch { vm.tarjetaParaCompartir()?.let { contexto.startActivity(it) } }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { vm.cederMusica(); onReproducir(w.idsTop) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Escuchar top", color = Color.White, maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    onGuardarPlaylist("Tu ${w.anio} con Jinx", w.idsTop)
                    guardada = true
                },
                enabled = !guardada,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text(if (guardada) "Guardada" else "Guardar lista", color = Color.White, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOtraVez) {
                Icon(Icons.Rounded.Replay, contentDescription = "Ver otra vez", tint = Color.White)
            }
            Text("Ver otra vez", color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.weight(1f))
            if (anios.size > 1) {
                anios.take(3).forEach { a ->
                    FilterChip(
                        selected = a == w.anio,
                        onClick = { vm.elegir(a) },
                        label = { Text("$a") },
                        modifier = Modifier.padding(start = 6.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Magenta.copy(alpha = 0.3f),
                            selectedLabelColor = Color.White,
                            labelColor = Color.White.copy(alpha = 0.7f),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PocoQueContar(w: WrappedAnual, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Amarillo, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        TextoNeon("Tu ${w.anio}", 52)
        Spacer(Modifier.height(10.dp))
        Text(
            "Todavía te conozco poco. Escucha unas canciones más de tu biblioteca (al menos 30 segundos cada una) " +
                "y aquí te cuento tu año: tus artistas, tu canción del año y lo que opino de todo eso.",
            color = Color.White, fontSize = 18.sp, lineHeight = 26.sp,
        )
        Text(
            "Llevo ${w.escuchas} de ${Wrapped.MINIMO}.",
            color = Cian, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onBack) { Text("Volver", color = Color.White) }
    }
}

// ------------------------------------------------------------------ piezas

/** Entra con un pequeño retraso por fila, para que la lista "caiga". */
@Composable
private fun Aparece(i: Int, contenido: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val alfa by animateFloatAsState(if (visible) 1f else 0f, tween(500, delayMillis = 500 + i * 180), label = "aparece")
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).alpha(alfa)) { contenido() }
}

@Composable
private fun Fila(n: Int, titulo: String, dato: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$n", color = Color.White.copy(alpha = 0.5f), fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(dato, color = Cian, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MiniFila(n: Int, texto: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("$n", color = if (n == 1) Amarillo else Color.White.copy(alpha = 0.5f), fontWeight = FontWeight.Black, modifier = Modifier.width(20.dp))
        Text(texto, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Dato(valor: String, etiqueta: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(valor, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text(etiqueta, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
    }
}

@Composable
private fun BotonNeon(texto: String, icono: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(),
    ) {
        Box(Modifier.fillMaxSize().background(Neon, RoundedCornerShape(28.dp)), Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icono, contentDescription = null, tint = Fondo)
                Spacer(Modifier.width(10.dp))
                Text(texto, color = Fondo, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
            }
        }
    }
}

private fun fecha(d: LocalDate): String =
    "${d.dayOfMonth} de ${d.month.getDisplayName(TextStyle.FULL, Es)}"
