package com.sweetcode.viby.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.data.Respaldo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** La sección «Respaldo» de Ajustes. */
@Composable
fun SeccionRespaldo(vm: RespaldoViewModel, titulo: @Composable (String) -> Unit) {
    val e by vm.estado.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refrescar() }
    var confirmar by rememberSaveable { mutableStateOf(false) }

    titulo("Respaldo")
    Text(
        "Jinx guarda tus playlists, favoritos, historial y ajustes en la carpeta «Jinx» " +
            "dentro de tu música, una vez al día. Si reinstalas la app o cambias de teléfono " +
            "(copiando la música), lo recuperas desde aquí. Tus claves de Claude y ElevenLabs no se guardan ahí.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        when {
            e.ultimo > 0 -> "Último respaldo: ${cuando(e.ultimo)}"
            e.enCarpeta != null -> "Hay un respaldo en tu carpeta, hecho ${cuando(e.enCarpeta!!.fecha)}"
            else -> "Aún no hay respaldo"
        },
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (!e.puedeEscribir) {
        Text(
            "Jinx no puede escribir en tu carpeta de música: vuelve a elegirla desde la pantalla principal para darle permiso.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    } else if (!e.automatico && e.enCarpeta != null) {
        Text(
            "El respaldo diario está en pausa para no pisar el que ya tienes. Restáuralo, o toca «Respaldar ahora» para guardar lo de este teléfono encima.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = vm::respaldarAhora, enabled = e.puedeEscribir && !e.trabajando) {
            if (e.trabajando) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text("Respaldar ahora")
        }
        OutlinedButton(onClick = { confirmar = true }, enabled = e.enCarpeta != null && !e.trabajando) {
            Text("Restaurar")
        }
    }
    e.mensaje?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    val c = e.enCarpeta
    if (confirmar && c != null) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Restaurar el respaldo?") },
            text = { Text(descripcion(c) + "\n\nSe suma a lo que ya tienes: no se borra nada. Los ajustes se reemplazan y Jinx se reinicia.") },
            confirmButton = {
                TextButton(onClick = { confirmar = false; vm.restaurar() }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

/**
 * Lo del respaldo que vive sobre toda la app: el aviso de «encontré un respaldo» al
 * reinstalar y, tras restaurar, el reinicio.
 */
@Composable
fun AvisosDeRespaldo(vm: RespaldoViewModel, bibliotecaLista: Boolean) {
    val oferta by vm.oferta.collectAsStateWithLifecycle()
    val e by vm.estado.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? Activity
    LaunchedEffect(bibliotecaLista) { if (bibliotecaLista) vm.revisarOferta() }

    oferta?.let { c ->
        AlertDialog(
            onDismissRequest = vm::rechazarOferta,
            title = { Text("Encontré un respaldo de Jinx") },
            text = { Text(descripcion(c) + "\n\n¿Lo restauro? También puedes hacerlo luego desde Ajustes.") },
            confirmButton = { TextButton(onClick = vm::restaurar) { Text("Restaurar") } },
            dismissButton = { TextButton(onClick = vm::rechazarOferta) { Text("Ahora no") } },
        )
    }
    if (e.restaurado) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Respaldo restaurado") },
            text = { Text("Jinx se va a reiniciar para cargar tus playlists, favoritos, historial y ajustes.") },
            confirmButton = {
                TextButton(onClick = { activity?.let(Respaldo::reiniciarApp) }) { Text("Reiniciar") }
            },
        )
    }
}

private fun descripcion(c: Respaldo.Contenido): String = buildString {
    append("Hecho ${cuando(c.fecha)}")
    if (c.version.isNotBlank()) append(" (Jinx ${c.version})")
    append(": ")
    append(
        listOf(
            cuantos(c.listas, "playlist", "playlists"),
            cuantos(c.favoritos, "favorito", "favoritos"),
            cuantos(c.escuchas, "canción en tu historial", "canciones en tu historial"),
        ).joinToString(", ")
    )
    append(".")
}

private fun cuantos(n: Int, uno: String, varios: String) =
    if (n == 1) "1 $uno" else "${"%,d".format(Locale.US, n)} $varios"

private fun cuando(ms: Long): String {
    val zona = ZoneId.systemDefault()
    val dia = Instant.ofEpochMilli(ms).atZone(zona)
    val hoy = LocalDate.now(zona)
    val hora = dia.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (dia.toLocalDate()) {
        hoy -> "hoy a las $hora"
        hoy.minusDays(1) -> "ayer a las $hora"
        else -> dia.format(DateTimeFormatter.ofPattern("'el' d 'de' MMMM 'de' yyyy", Locale("es", "MX")))
    }
}
