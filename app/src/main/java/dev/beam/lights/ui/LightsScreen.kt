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
    val live by LightController.live.collectAsState()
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
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(st?.takeIf { it.on }?.let { displayColor(it).asColor() } ?: Color(0xFF34303A))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(light.name, style = MaterialTheme.typography.titleMedium)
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
                    IconButton(onClick = { scope.launch { LightController.refresh(listOf(light.address)) } }) {
                        Icon(Icons.Default.Refresh, "Reconnect")
                    }
                    IconButton(onClick = { renaming = light }) { Icon(Icons.Default.Edit, "Rename") }
                    IconButton(onClick = { removing = light }) { Icon(Icons.Default.Delete, "Remove") }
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
