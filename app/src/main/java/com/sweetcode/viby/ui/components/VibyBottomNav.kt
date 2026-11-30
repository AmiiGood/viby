package com.sweetcode.viby.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Navegación principal, al alcance del pulgar: Biblioteca · Buscar · Viby FM · Ahora.
 *
 * Vive al nivel de la app (no de una pantalla) para que esté SIEMPRE visible,
 * junto con el mini-reproductor, se esté donde se esté.
 */
@Composable
fun VibyBottomNav(
    rutaActual: String?,
    tieneReproduccion: Boolean,
    onBiblioteca: () -> Unit,
    onBuscar: () -> Unit,
    onRadio: () -> Unit,
    onAhora: () -> Unit,
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        NavigationBarItem(
            selected = rutaActual == "home",
            onClick = onBiblioteca,
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            label = { Text("Biblioteca") },
        )
        NavigationBarItem(
            selected = rutaActual == "search",
            onClick = onBuscar,
            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            label = { Text("Buscar") },
        )
        NavigationBarItem(
            selected = rutaActual == "radio",
            onClick = onRadio,
            icon = { Icon(Icons.Rounded.Radio, contentDescription = null) },
            label = { Text("Jinx FM") },
        )
        NavigationBarItem(
            selected = false,
            enabled = tieneReproduccion,
            onClick = onAhora,
            icon = { Icon(Icons.Rounded.Album, contentDescription = null) },
            label = { Text("Ahora") },
        )
    }
}
