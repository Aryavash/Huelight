package dev.beam.lights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.res.painterResource
import dev.beam.lights.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.ConnState
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.displayColor
import dev.beam.lights.data.Light
import dev.beam.lights.data.Store
import kotlinx.coroutines.launch

@Composable
fun LightsScreen() {
    val data by Store.data.collectAsState()
    val live by LightController.liveUi.collectAsState()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Light?>(null) }
    var removing by remember { mutableStateOf<Light?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (data.lights.isEmpty()) {
                item {
                    EmptyHint(
                        "No lights yet",
                        "Scan the QR code on a bulb, or search for bulbs nearby that are in pairing mode.",
                        "Add lights",
                    ) { adding = true }
                }
            }
            items(data.lights, key = { it.address }) { light ->
                val l = live[light.address]
                val st = l?.state
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val bulb = st?.takeIf { it.on }?.let { displayColor(it).asColor() }
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(bulb?.copy(alpha = 0.22f) ?: MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_bulb), null,
                            tint = bulb ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(light.name, style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when (l?.conn) {
                                        ConnState.CONNECTED -> Color(0xFF7EE0A1)
                                        ConnState.CONNECTING -> Amber
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (l?.conn) {
                                ConnState.CONNECTED -> "Connected · " + when {
                                    l?.hasColor == true -> "colour"
                                    l?.hasTemp == true -> "white ambiance"
                                    else -> "white"
                                }
                                ConnState.CONNECTING -> "Connecting…"
                                else -> "Not connected"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        }
                    }
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Default.MoreVert, "More options for ${light.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Reconnect") },
                                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                onClick = { menu = false; scope.launch { LightController.refresh(listOf(light.address)) } },
                            )
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                onClick = { menu = false; renaming = light },
                            )
                            DropdownMenuItem(
                                text = { Text("Remove") },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menu = false; removing = light },
                            )
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("Add lights") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (adding) AddLightsSheet(onDismiss = { adding = false })
    renaming?.let { l ->
        NameDialog("Rename light", l.name, onDismiss = { renaming = null }) {
            Store.renameLight(l.address, it); renaming = null
        }
    }
    removing?.let { l ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${l.name}?") },
            text = { Text("It will be removed from rooms and scenes. To unpair fully, also forget it in Android Bluetooth settings.") },
            confirmButton = {
                TextButton(onClick = {
                    LightController.forget(l.address); Store.removeLight(l.address); removing = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}
