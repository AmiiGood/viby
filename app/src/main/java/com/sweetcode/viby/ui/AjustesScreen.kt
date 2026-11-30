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
fun AjustesScreen(onBack: () -> Unit, vm: AjustesViewModel = viewModel()) {
    val soloWifi by vm.soloConWifi.collectAsStateWithLifecycle()
    val red by vm.red.collectAsStateWithLifecycle()
    val crossfade by vm.crossfade.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { VibyTopBar(title = "Ajustes", onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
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
        }
    }
}
