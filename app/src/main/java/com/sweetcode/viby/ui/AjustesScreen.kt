package com.sweetcode.viby.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.sweetcode.viby.data.FrecuenciaJinx
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sweetcode.viby.ui.components.VibyTopBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AjustesScreen(
    onBack: () -> Unit,
    vm: AjustesViewModel = viewModel(),
    version: String = "",
    buscandoActualizacion: Boolean = false,
    resultadoActualizacion: String? = null,
    onBuscarActualizacion: () -> Unit = {},
    onAbrirResumen: () -> Unit = {},
    respaldoVm: RespaldoViewModel? = null,
) {
    val soloWifi by vm.soloConWifi.collectAsStateWithLifecycle()
    val red by vm.red.collectAsStateWithLifecycle()
    val crossfade by vm.crossfade.collectAsStateWithLifecycle()
    val jinx by vm.jinxActivo.collectAsStateWithLifecycle()
    val frecuencia by vm.frecuenciaJinx.collectAsStateWithLifecycle()
    val aviso by vm.avisoJinx.collectAsStateWithLifecycle()
    val probando by vm.probandoVoz.collectAsStateWithLifecycle()
    val claveClaude by vm.claveClaude.collectAsStateWithLifecycle()
    val claveEleven by vm.claveEleven.collectAsStateWithLifecycle()
    val vozEleven by vm.vozEleven.collectAsStateWithLifecycle()
    val modeloVoz by vm.modeloVoz.collectAsStateWithLifecycle()
    val ahorro by vm.ahorroJinx.collectAsStateWithLifecycle()
    val fonoteca by vm.fonoteca.collectAsStateWithLifecycle()
    val grabando by vm.grabando.collectAsStateWithLifecycle()
    val resultadoGrabar by vm.resultadoGrabar.collectAsStateWithLifecycle()
    val enlaces = LocalUriHandler.current
    val escuchadas by vm.escuchadas.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.contarHistorial() }
    var confirmarBorrado by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (confirmarBorrado) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmarBorrado = false },
            title = { Text("¿Borrar tu historial?") },
            text = { Text("Se borra lo que Jinx tenía apuntado de lo que escuchas. No se puede deshacer.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmarBorrado = false
                    vm.borrarHistorial()
                }) { Text("Borrar") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmarBorrado = false }) { Text("Cancelar") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VibyTopBar(title = "Ajustes", onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            // Estado de conexión actual.
            val (icono, texto) = when {
                !red.conectado -> Icons.Rounded.CloudOff to "Sin conexión"
                red.medida -> Icons.Rounded.SignalCellular4Bar to "Conectado por datos móviles"
                else -> Icons.Rounded.Wifi to "Conectado por WiFi"
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icono, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(texto, color = MaterialTheme.colorScheme.onSurface)
            }

            // Ajuste: solo con WiFi.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Usar internet solo con WiFi", fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = soloWifi, onCheckedChange = vm::setSoloConWifi)
            }
            Text(
                "Cuando está activado, las funciones que consultan internet (descargas, " +
                    "carátulas, info de artistas, sugerencias) solo trabajan con WiFi. Con datos " +
                    "móviles la app entra en modo offline y usa lo que ya tiene guardado. " +
                    "Tu música local siempre funciona.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Ajuste: crossfade entre canciones.
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Fundido entre canciones", fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(
                    if (crossfade <= 0) "Desactivado" else "$crossfade s",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Slider(
                value = crossfade.toFloat(),
                onValueChange = { vm.setCrossfade(it.toInt()) },
                valueRange = 0f..vm.crossfadeMax.toFloat(),
                steps = vm.crossfadeMax - 1,
            )
            Text(
                "Una canción se desvanece mientras la siguiente va entrando, solapadas, " +
                    "como en las apps de streaming. Aplica a tu música local; la radio no " +
                    "se funde.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ---------------------------------------------------------- Modo Jinx
            Titulo("Modo Jinx")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Jinx habla entre canciones", fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                Switch(checked = jinx, onCheckedChange = vm::setJinx)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrecuenciaJinx.entries.forEach { f ->
                    FilterChip(
                        selected = f == frecuencia,
                        onClick = { vm.setFrecuenciaJinx(f) },
                        label = { Text(f.etiqueta) },
                    )
                }
            }
            Text(
                "Como locutora de radio: baja tu música, comenta lo que sonó y presenta lo " +
                    "que sigue. ${frecuencia.descripcion}. Solo con tu música; la radio ya trae " +
                    "sus locutores. Con la API de Claude lo que dice es distinto cada vez; sin " +
                    "ella usa frases hechas. Con ElevenLabs habla con la voz que elijas; si no, " +
                    "con la voz del teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = vm::probarVoz, enabled = !probando) {
                if (probando) {
                    CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (probando) "Jinx está hablando…" else "Probar la voz de Jinx")
            }
            modeloVoz?.let { m ->
                Text(
                    when (m) {
                        "eleven_v4" -> "Modelo de voz: Eleven v4, el más nuevo. Tu cuenta lo acepta."
                        "eleven_v3" -> "Modelo de voz: Eleven v3. Tu cuenta no aceptó v4."
                        else -> "Modelo de voz: $m. Tu cuenta no aceptó v4 ni v3, así que Jinx actúa menos."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            aviso?.let { Aviso(it) }

            // ---------------------------------------------------------- Fonoteca
            Titulo("Voz guardada de Jinx")
            Text(
                "Cada frase que Jinx dice con ElevenLabs se guarda en la carpeta «Jinx/voz» de tu " +
                    "música. Las presentaciones vuelven a sonar cuando regresa esa canción, y las " +
                    "frases sueltas sirven para cualquiera. Si se acaban tus créditos o dejas de " +
                    "pagar, Jinx sigue hablando con su voz usando lo guardado.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                when (fonoteca.first) {
                    0 -> "Aún no hay audios guardados"
                    1 -> "1 audio guardado"
                    else -> "${fonoteca.first} audios guardados (${fonoteca.second} frases sueltas)"
                },
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Ahorrar créditos", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Usa primero lo guardado y solo pide a ElevenLabs lo que falte.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = ahorro, onCheckedChange = vm::setAhorroJinx)
            }
            OutlinedButton(
                onClick = vm::grabarFrasesSueltas,
                enabled = grabando == null && claveEleven.isNotBlank() && vozEleven.isNotBlank(),
            ) {
                val g = grabando
                if (g != null) {
                    CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        g == null -> "Grabar frases sueltas"
                        g.second == 0 -> "Escribiendo las frases…"
                        else -> "Grabando ${g.first + 1} de ${g.second}…"
                    }
                )
            }
            Text(
                "Unas 20 frases que no nombran canciones (entre canciones, cuando la llamas y para " +
                    "abrir Radio Jinx). Gasta unos 2,500 créditos de ElevenLabs una sola vez.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            resultadoGrabar?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            var confirmarBorrar by remember { mutableStateOf(false) }
            if (fonoteca.first > 0) {
                TextButton(onClick = { confirmarBorrar = true }, enabled = grabando == null) {
                    Text("Borrar voz guardada")
                }
            }
            if (confirmarBorrar) {
                AlertDialog(
                    onDismissRequest = { confirmarBorrar = false },
                    title = { Text("¿Borrar la voz guardada?") },
                    text = {
                        Text(
                            "Se borran los ${fonoteca.first} audios guardados, también de la carpeta " +
                                "«Jinx/voz». Úsalo si cambiaste la voz de ElevenLabs, para que no se " +
                                "mezcle con la anterior."
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmarBorrar = false; vm.borrarFonoteca() }) { Text("Borrar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmarBorrar = false }) { Text("Cancelar") }
                    },
                )
            }

            // ---------------------------------------------------------- Claves
            Titulo("Inteligencia artificial")
            Text(
                "Tus claves se guardan solo en este teléfono y se usan para hablar " +
                    "directamente con Claude y ElevenLabs. Cada uso se cobra en tu cuenta.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CampoClave(
                etiqueta = "API key de Claude",
                valor = claveClaude,
                onCambio = vm::setClaveClaude,
                ayuda = "Para las playlists con IA y lo que dice Jinx. Créala en console.anthropic.com → API Keys.",
                onAyuda = { enlaces.openUri("https://console.anthropic.com/settings/keys") },
            )
            CampoClave(
                etiqueta = "API key de ElevenLabs",
                valor = claveEleven,
                onCambio = vm::setClaveEleven,
                ayuda = if (claveEleven.isNotBlank() && !claveEleven.startsWith("sk_"))
                    "Esa no parece la clave: las de ElevenLabs empiezan con sk_ (no copies el ID de la clave). Créala en Developers → API Keys."
                else "La voz de Jinx. En elevenlabs.io → Developers → API Keys (empieza con sk_).",
                onAyuda = { enlaces.openUri("https://elevenlabs.io/app/developers/api-keys") },
            )
            CampoClave(
                etiqueta = "Voice ID de ElevenLabs",
                valor = vozEleven,
                onCambio = vm::setVozEleven,
                secreto = false,
                ayuda = "El ID de la voz que quieres para Jinx (en Voices → ⋯ → Copy voice ID).",
            )

            // ---------------------------------------------------------- Versión
            Titulo("Tu historial")
            Text(
                "Jinx apunta qué canciones de tu biblioteca escuchas (no la radio) para " +
                    "armarte tu resumen: lo más escuchado, tus artistas, tus horas. Se " +
                    "queda solo en tu teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when (escuchadas) {
                        0 -> "Aún no hay nada apuntado"
                        1 -> "1 canción escuchada"
                        else -> "$escuchadas canciones escuchadas"
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedButton(onClick = { confirmarBorrado = true }, enabled = escuchadas > 0) {
                    Text("Borrar historial")
                }
            }
            androidx.compose.material3.Button(onClick = onAbrirResumen, enabled = escuchadas > 0) {
                Text("Ver tu semana con Jinx")
            }

            respaldoVm?.let { SeccionRespaldo(it) { t -> Titulo(t) } }

            Titulo("Acerca de")
            Text(
                "Jinx $version",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedButton(onClick = onBuscarActualizacion, enabled = !buscandoActualizacion) {
                if (buscandoActualizacion) {
                    CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (buscandoActualizacion) "Buscando…" else "Buscar actualizaciones")
            }
            resultadoActualizacion?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Titulo(texto: String) {
    Spacer(Modifier.height(8.dp))
    Text(
        texto.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun Aviso(texto: String) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(10.dp))
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** Campo para una clave: oculta por defecto, se guarda al escribir. */
@Composable
private fun CampoClave(
    etiqueta: String,
    valor: String,
    onCambio: (String) -> Unit,
    ayuda: String,
    secreto: Boolean = true,
    onAyuda: (() -> Unit)? = null,
) {
    var texto by rememberSaveable { mutableStateOf(valor) }
    var visible by remember { mutableStateOf(false) }
    Column {
        OutlinedTextField(
            value = texto,
            onValueChange = {
                texto = it
                onCambio(it)
            },
            label = { Text(etiqueta) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (secreto && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (secreto) KeyboardType.Password else KeyboardType.Ascii,
                autoCorrectEnabled = false,
            ),
            trailingIcon = if (secreto) {
                {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (visible) "Ocultar" else "Mostrar",
                        )
                    }
                }
            } else {
                null
            },
        )
        Text(
            ayuda,
            modifier = Modifier
                .padding(top = 4.dp, start = 4.dp)
                .then(if (onAyuda != null) Modifier.clickable(onClick = onAyuda) else Modifier),
            style = MaterialTheme.typography.bodySmall,
            color = if (onAyuda != null) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
