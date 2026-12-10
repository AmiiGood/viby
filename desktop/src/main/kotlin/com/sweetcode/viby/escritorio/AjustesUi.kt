package com.sweetcode.viby.escritorio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PantallaAjustes(app: App) {
    val aj = app.ajustes
    val alcance = rememberCoroutineScope()
    val carpeta by aj.carpeta.flujo.collectAsState()
    val escaneando by app.biblioteca.escaneando.collectAsState()
    val jinx by aj.jinx.flujo.collectAsState()
    val cada by aj.jinxCada.flujo.collectAsState()
    val ahorro by aj.ahorro.flujo.collectAsState()
    val modelo by app.eleven.modelo.collectAsState()
    val voz by app.fonoteca.cuantos.collectAsState()
    var probando by remember { mutableStateOf(false) }
    var grabando by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var confirmarBorrar by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { Titulo("Ajustes") }

        item {
            Tarjeta("Tu música") {
                Text(carpeta, color = Colores.apagado)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { elegirCarpetaDialogo(carpeta)?.let(app::elegirCarpeta) }) { Text("Cambiar carpeta") }
                    OutlinedButton(onClick = { alcance.launch { app.biblioteca.escanear() } }, enabled = !escaneando) {
                        Text(if (escaneando) "Revisando…" else "Volver a revisar")
                    }
                }
            }
        }

        item {
            Tarjeta("Jinx") {
                Interruptor("Jinx habla entre canciones", "En Radio Jinx siempre habla, esto es para tus listas.", jinx) { aj.jinx.poner(it) }
                Text("¿Cada cuánto?", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "Platicadora", 2 to "Normal", 4 to "Tranquila").forEach { (n, nombre) ->
                        FilterChip(
                            selected = cada == n, onClick = { aj.jinxCada.poner(n) },
                            label = { Text(if (n == 1) "$nombre · cada canción" else "$nombre · cada $n") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Colores.rojoContenedor),
                        )
                    }
                }
                Interruptor(
                    "Ahorrar créditos", "Primero usa frases que ya tiene guardadas; solo genera nuevas si no le quedan.",
                    ahorro,
                ) { aj.ahorro.poner(it) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        probando = true
                        alcance.launch {
                            val t = runCatching { app.probarVoz() }.getOrNull()
                            Avisos.poner(if (t == null) "Jinx no pudo hablar: revisa tus claves." else "Jinx: $t")
                            probando = false
                        }
                    }, enabled = !probando) { Text(if (probando) "Hablando…" else "Probar la voz de Jinx") }
                    Text(
                        "Modelo de voz: " + (modelo ?: "todavía no ha hablado"),
                        color = Colores.apagado, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        item {
            Tarjeta("Voz guardada") {
                Text(
                    "Jinx guarda lo que dice para repetirlo sin gastar créditos. Tiene $voz frases.",
                    color = Colores.apagado,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        alcance.launch {
                            val n = withContext(Dispatchers.IO) { app.fonoteca.traerDelTelefono() }
                            Avisos.poner(if (n > 0) "Me traje $n frases del teléfono." else "No encontré frases nuevas del teléfono en tu carpeta de música.")
                        }
                    }) { Text("Traer voz del teléfono") }
                    OutlinedButton(onClick = {
                        grabando = 0 to 1
                        alcance.launch {
                            runCatching { app.jinx.grabarFrasesSueltas { i, n -> grabando = i to n } }
                                .onSuccess { Avisos.poner("Listo: grabé $it frases sueltas.") }
                                .onFailure { Avisos.poner(it.message ?: "No se pudieron grabar.") }
                            grabando = null
                        }
                    }, enabled = grabando == null) { Text("Grabar frases sueltas") }
                    TextButton(onClick = { confirmarBorrar = true }, enabled = voz > 0) { Text("Borrar voz guardada", color = Colores.acento) }
                }
                grabando?.let { (i, n) ->
                    Text("Grabando $i de $n… (usa créditos de ElevenLabs)", style = MaterialTheme.typography.bodySmall, color = Colores.apagado)
                    LinearProgressIndicator({ if (n == 0) 0f else i.toFloat() / n }, Modifier.widthIn(max = 420.dp).fillMaxWidth(), color = Colores.acento)
                }
            }
        }

        item {
            Tarjeta("Claves") {
                Text("Se guardan solo en esta compu. Nunca se suben a ningún lado.", color = Colores.apagado, style = MaterialTheme.typography.bodySmall)
                CampoClave("Clave de Claude (Anthropic)", aj.claveClaude, oculta = true)
                CampoClave("Clave de ElevenLabs", aj.claveEleven, oculta = true) { app.eleven.reintentar() }
                CampoClave("Voice ID de ElevenLabs", aj.vozEleven, oculta = false) { app.eleven.reintentar() }
                Text(
                    "Sin claves, Jinx usa sus frases guardadas y, si no tiene, te lo escribe en pantalla.",
                    color = Colores.apagado, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    if (confirmarBorrar) {
        AlertDialog(
            onDismissRequest = { confirmarBorrar = false },
            title = { Text("¿Borrar la voz guardada?") },
            text = { Text("Se borran las $voz frases guardadas en esta PC. Las del teléfono no se tocan.") },
            confirmButton = {
                TextButton(onClick = { app.fonoteca.borrarTodo(); confirmarBorrar = false }) { Text("Borrar", color = Colores.acento) }
            },
            dismissButton = { TextButton(onClick = { confirmarBorrar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Tarjeta(titulo: String, contenido: @Composable () -> Unit) {
    Column(
        Modifier.widthIn(max = 760.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Colores.superficie).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        contenido()
    }
}

@Composable
private fun Interruptor(titulo: String, sub: String, valor: Boolean, cambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titulo, fontWeight = FontWeight.Medium)
            Text(sub, color = Colores.apagado, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(valor, cambiar, colors = SwitchDefaults.colors(checkedTrackColor = Colores.acento))
    }
}

@Composable
private fun CampoClave(etiqueta: String, valor: Ajustes.Valor<String>, oculta: Boolean, alCambiar: () -> Unit = {}) {
    val actual by valor.flujo.collectAsState()
    OutlinedTextField(
        actual, { valor.poner(it.trim()); alCambiar() }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(etiqueta) },
        visualTransformation = if (oculta) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}
