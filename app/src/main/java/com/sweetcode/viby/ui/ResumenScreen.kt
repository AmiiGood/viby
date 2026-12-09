package com.sweetcode.viby.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.data.PeriodoResumen
import com.sweetcode.viby.data.ResumenEscucha
import com.sweetcode.viby.ui.components.AlbumArt
import com.sweetcode.viby.ui.components.VibyTopBar
import kotlinx.coroutines.launch
import java.time.format.TextStyle
import java.util.Locale

private val Magenta = Color(0xFFFF2D95)
private val Cian = Color(0xFF00E5FF)
private val Morado = Color(0xFFB44CFF)
private val Amarillo = Color(0xFFFFE600)
private val Neon = Brush.linearGradient(listOf(Magenta, Morado, Cian))

/**
 * «Tu semana con Jinx»: lo que escuchaste (semana, mes o siempre), con Jinx
 * comentándolo y una tarjeta para compartir.
 */
@Composable
fun ResumenScreen(
    vm: ResumenViewModel,
    onBack: () -> Unit,
    /** Reproduce estas canciones (ids de la biblioteca) en este orden. */
    onReproducir: (List<String>) -> Unit,
    /** Abre Jinx Wrapped (tu año). */
    onOpenWrapped: () -> Unit = {},
) {
    val periodo by vm.periodo.collectAsStateWithLifecycle()
    val resumen by vm.resumen.collectAsStateWithLifecycle()
    val comentario by vm.comentario.collectAsStateWithLifecycle()
    val pensando by vm.pensando.collectAsStateWithLifecycle()
    val hablando by vm.hablando.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val r = resumen
    val hayDatos = r != null && r.escuchas >= ResumenViewModel.MINIMO

    val compartir: () -> Unit = {
        alcance.launch { vm.tarjetaParaCompartir()?.let { contexto.startActivity(it) } }
    }

    Scaffold(
        containerColor = Color(0xFF07030A),
        topBar = {
            VibyTopBar(title = periodo.titulo, onBack = onBack) {
                if (hayDatos) {
                    IconButton(onClick = compartir) {
                        Icon(Icons.Rounded.Share, contentDescription = "Compartir tu resumen")
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.radialGradient(
                        listOf(Magenta.copy(alpha = 0.18f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(0f, 0f),
                        radius = 1400f,
                    )
                )
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PeriodoResumen.entries.forEach { p ->
                            FilterChip(
                                selected = p == periodo,
                                onClick = { vm.elegir(p) },
                                label = { Text(p.etiqueta) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Magenta.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White,
                                ),
                            )
                        }
                    }
                }
                item { BannerWrapped(onOpenWrapped) }
                when {
                    r == null -> item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
                    }
                    !hayDatos -> item { SinDatos(periodo) }
                    else -> {
                        item { Heroe(r) }
                        item {
                            TarjetaJinx(
                                texto = comentario,
                                pensando = pensando,
                                hablando = hablando,
                                onDecir = vm::decir,
                                onOtra = vm::otraFrase,
                            )
                        }
                        item { Artistas(r) }
                        item { Canciones(r, onReproducir) }
                        item { Horas(r) }
                        item { Curiosidades(r) }
                        item {
                            Button(
                                onClick = compartir,
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                shape = RoundedCornerShape(28.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                contentPadding = PaddingValues(),
                            ) {
                                Box(
                                    Modifier.fillMaxSize().background(Neon, RoundedCornerShape(28.dp)),
                                    Alignment.Center,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, tint = Color(0xFF07030A))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            "COMPARTIR MI RESUMEN",
                                            color = Color(0xFF07030A),
                                            fontWeight = FontWeight.Black,
                                            fontStyle = FontStyle.Italic,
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
}

/** La puerta al Wrapped: tu año con Jinx, en historias. */
@Composable
private fun BannerWrapped(onClick: () -> Unit) {
    val anio = com.sweetcode.viby.data.Wrapped.temporada() ?: java.time.LocalDate.now().year
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Neon)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("JINX WRAPPED", color = Color(0xFF07030A), fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text(
                    "Tu $anio con Jinx",
                    color = Color(0xFF07030A), fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                )
                Text("Tu año en historias, con el veredicto de Jinx", color = Color(0xFF07030A).copy(alpha = 0.75f), fontSize = 13.sp)
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF07030A), modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun SinDatos(periodo: PeriodoResumen) {
    Tarjeta {
        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Amarillo, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text("Todavía te conozco poco", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            when (periodo) {
                PeriodoResumen.SIEMPRE -> "Escucha unas canciones de tu biblioteca (al menos 30 segundos cada una) y aquí te armo tu resumen."
                else -> "Aún no hay suficiente música en este periodo. Prueba con «Siempre» o vuelve después de escuchar un rato."
            },
            color = Color.White.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun Heroe(r: ResumenEscucha) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Magenta.copy(alpha = 0.35f), Cian.copy(alpha = 0.2f))))
            .border(1.5.dp, Neon, RoundedCornerShape(28.dp))
            .padding(24.dp)
    ) {
        Column {
            Text("%,d".format(r.minutos), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black, lineHeight = 64.sp)
            Text(
                if (r.minutos == 1L) "minuto de música" else "minutos de música",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "${r.escuchas} escuchas · ${r.cancionesDistintas} canciones · ${r.artistasDistintos} artistas",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun TarjetaJinx(
    texto: String?,
    pensando: Boolean,
    hablando: Boolean,
    onDecir: () -> Unit,
    onOtra: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, Magenta.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Magenta, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("JINX DICE", color = Magenta, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                pensando -> "Déjame ver qué estuviste escuchando…"
                texto != null -> "«$texto»"
                else -> "…"
            },
            color = Color.White,
            fontSize = 17.sp,
            lineHeight = 24.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDecir, enabled = texto != null && !pensando && !hablando) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hablando) "Hablando…" else "Que lo diga")
            }
            OutlinedButton(onClick = onOtra, enabled = !pensando) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Otra")
            }
        }
    }
}

@Composable
private fun Artistas(r: ResumenEscucha) {
    Tarjeta {
        Etiqueta("TUS ARTISTAS", Magenta)
        r.topArtistas.forEachIndexed { i, a ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${i + 1}",
                    color = if (i == 0) Amarillo else Color.White.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    fontSize = if (i == 0) 30.sp else 20.sp,
                    modifier = Modifier.width(40.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        a.nombre,
                        color = Color.White,
                        fontWeight = if (i == 0) FontWeight.Black else FontWeight.Bold,
                        fontSize = if (i == 0) 24.sp else 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${a.ms / 60_000} min · ${a.veces} ${if (a.veces == 1) "canción" else "canciones"}",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Canciones(r: ResumenEscucha, onReproducir: (List<String>) -> Unit) {
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Etiqueta("TU TOP 5", Cian, Modifier.weight(1f))
            IconButton(onClick = { onReproducir(r.topCanciones.map { it.id }) }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Reproducir tu top", tint = Cian)
            }
        }
        r.topCanciones.forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(
                    uri = Uri.parse(s.id),
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.titulo, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        s.artista,
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("×${s.veces}", color = if (i == 0) Amarillo else Magenta, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun Horas(r: ResumenEscucha) {
    val max = (r.porHora.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Tarjeta {
        Etiqueta("TUS HORAS", Morado)
        r.momento?.let {
            Text(
                "Le subes $it, sobre todo a las ${r.horaPico}:00.",
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().height(90.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            r.porHora.forEachIndexed { h, ms ->
                val f = (ms.toFloat() / max).coerceAtLeast(0.04f)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(f)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(
                            if (h == r.horaPico) Brush.verticalGradient(listOf(Amarillo, Magenta))
                            else Brush.verticalGradient(listOf(Cian.copy(alpha = 0.8f), Magenta.copy(alpha = 0.5f)))
                        )
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("0", "6", "12", "18", "23").forEachIndexed { i, t ->
                Text(
                    t,
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                    textAlign = when (i) {
                        0 -> androidx.compose.ui.text.style.TextAlign.Start
                        4 -> androidx.compose.ui.text.style.TextAlign.End
                        else -> androidx.compose.ui.text.style.TextAlign.Center
                    },
                )
            }
        }
    }
}

@Composable
private fun Curiosidades(r: ResumenEscucha) {
    val datos = buildList {
        if (r.racha >= 2) add("🔥" to "${r.racha} días seguidos con música")
        r.diaFavorito?.let {
            add("📅" to "Tu día más musical: el ${it.getDisplayName(TextStyle.FULL, Locale("es", "MX"))}")
        }
        r.obsesion?.let { add("🔁" to "«${it.titulo}» sonó ${it.veces} veces en un solo día") }
        if (r.diasActivos > 0) add("🎧" to "${r.diasActivos} ${if (r.diasActivos == 1) "día" else "días"} con música")
    }
    if (datos.isEmpty()) return
    Tarjeta {
        Etiqueta("DATOS CURIOSOS", Amarillo)
        datos.forEach { (icono, texto) ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                    Alignment.Center,
                ) { Text(icono) }
                Spacer(Modifier.width(12.dp))
                Text(texto, color = Color.White)
            }
        }
    }
}

@Composable
private fun Tarjeta(contenido: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(18.dp)
    ) { contenido() }
}

@Composable
private fun Etiqueta(texto: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        texto,
        color = color,
        fontWeight = FontWeight.Black,
        letterSpacing = 1.5.sp,
        fontSize = 12.sp,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier.padding(bottom = 8.dp),
    )
}
