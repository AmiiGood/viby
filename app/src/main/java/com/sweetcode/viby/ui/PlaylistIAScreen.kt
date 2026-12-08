package com.sweetcode.viby.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.ui.components.VibyTopBar

private val IDEAS = listOf(
    "Éxitos de la década 2000-2010",
    "Rock en español de los 90",
    "Para entrenar con todo",
    "Baladas para un domingo lluvioso",
    "Reggaetón viejito 2004-2012",
    "Lo mejor del pop de los 80",
)

private val CANTIDADES = listOf(15, 25, 40)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistIAScreen(
    vm: PlaylistIAViewModel,
    biblioteca: List<Song>,
    onCrearLista: (nombre: String, descripcion: String, pedido: String, ids: List<String>) -> String,
    onAgregarALista: (listaId: String, ids: List<String>) -> Unit,
    onAbrirLista: (String) -> Unit,
    onAbrirAjustes: () -> Unit,
    onBack: () -> Unit,
) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    val clave by vm.hayClave.collectAsStateWithLifecycle()
    var pedido by rememberSaveable { mutableStateOf("") }
    var cantidad by rememberSaveable { mutableIntStateOf(25) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val agregando = (estado as? EstadoPlaylistIA.Propuesta)?.destino != null
            VibyTopBar(title = if (agregando) "Agregar con IA" else "Playlist con IA", onBack = onBack)
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val e = estado) {
                EstadoPlaylistIA.Inicio, is EstadoPlaylistIA.Error -> Column(
                    // Desplazable: en pantallas chicas (o con el teclado abierto) el
                    // botón de abajo quedaba aplastado.
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Dile a Claude qué quieres escuchar. Arma la lista, usa lo que ya " +
                            "tienes y descarga lo que falta.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = pedido,
                        onValueChange = { pedido = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("¿Qué playlist quieres?") },
                        placeholder = { Text("Crea una playlist de éxitos de 2000 a 2010") },
                        minLines = 2,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.pedir(pedido, cantidad, biblioteca) }),
                    )
                    // Las ideas en una sola fila que se desliza de lado.
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IDEAS.forEach { idea ->
                            SuggestionChip(onClick = { pedido = idea }, label = { Text(idea) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Canciones", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        CANTIDADES.forEach { n ->
                            FilterChip(
                                selected = cantidad == n,
                                onClick = { cantidad = n },
                                label = { Text("$n") },
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    Button(
                        onClick = { vm.pedir(pedido, cantidad, biblioteca) },
                        enabled = pedido.isNotBlank() && clave.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Armar playlist")
                    }
                    Spacer(Modifier.height(4.dp))
                    if (clave.isBlank()) {
                        Caja {
                            Text(
                                "Necesitas tu API key de Claude. Se guarda solo en este teléfono.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = onAbrirAjustes) { Text("Ponerla en Ajustes") }
                        }
                    }
                    if (e is EstadoPlaylistIA.Error) {
                        Caja(error = true) {
                            Text(e.mensaje, style = MaterialTheme.typography.bodyMedium)
                            if (e.propuesta != null) {
                                TextButton(onClick = vm::volverAPropuesta) { Text("Volver a la lista") }
                            }
                        }
                    }
                }

                EstadoPlaylistIA.Pensando -> Centro {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text("Claude está armando tu playlist…", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Si es algo reciente busca en internet: puede tardar hasta un minuto.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is EstadoPlaylistIA.Propuesta -> Propuesta(
                    e,
                    onQuitar = vm::quitar,
                    onCrear = { vm.crear(onCrearLista, onAgregarALista) },
                    onOtra = { e.destino?.let { vm.extender(it, biblioteca) } ?: vm.reiniciar() },
                )

                is EstadoPlaylistIA.Buscando -> Centro {
                    Text("Buscando lo que falta", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (e.total == 0) 0f else e.hechas / e.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${e.hechas + 1} de ${e.total} · ${e.actual}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Puedes salir de aquí: sigue solo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is EstadoPlaylistIA.Lista -> Centro {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (e.agregadas) "Listo, agregadas a «${e.nombre}»" else "«${e.nombre}» lista",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${e.tenias} ya estaban en tu biblioteca.")
                    if (e.descargando > 0) {
                        Text("${e.descargando} se están descargando y se agregan solas al terminar.")
                    }
                    if (e.sinEncontrar.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No se encontraron: " + e.sinEncontrar.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = { onAbrirLista(e.listaId) }) { Text("Abrir la playlist") }
                    TextButton(onClick = vm::reiniciar) { Text("Crear otra") }
                }
            }
        }
    }
}

@Composable
private fun Propuesta(
    e: EstadoPlaylistIA.Propuesta,
    onQuitar: (Int) -> Unit,
    onCrear: () -> Unit,
    onOtra: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(e.propuesta.nombre, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (e.propuesta.descripcion.isNotBlank()) {
                Text(
                    e.propuesta.descripcion,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                (if (e.destino != null) "Para agregar · " else "") +
                    "${e.propuesta.canciones.size} canciones · ${e.tenias.size} ya las tienes · ${e.faltan} por descargar",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            itemsIndexed(e.propuesta.canciones, key = { i, c -> "$i|${c.artista}|${c.titulo}" }) { i, c ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tiene = i in e.tenias
                    Icon(
                        if (tiene) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                        contentDescription = if (tiene) "En tu biblioteca" else "Se descargará",
                        tint = if (tiene) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.titulo, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            c.artista + (c.anio?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onQuitar(i) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Quitar de la lista")
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onOtra, modifier = Modifier.weight(1f)) {
                Text(if (e.destino != null) "Pedir otras" else "Pedir otra")
            }
            Button(
                onClick = onCrear,
                enabled = e.propuesta.canciones.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    when {
                        e.destino != null -> "Agregar a la lista"
                        e.faltan > 0 -> "Crear y descargar"
                        else -> "Crear playlist"
                    }
                )
            }
        }
    }
}

@Composable
private fun Centro(contenido: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { contenido() }
}

@Composable
private fun Caja(error: Boolean = false, contenido: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (error) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.surface
            )
            .padding(14.dp),
    ) { contenido() }
}
