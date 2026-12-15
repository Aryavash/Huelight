package dev.beam.lights.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.beam.lights.data.AppData
import dev.beam.lights.data.Store
import dev.beam.lights.data.TileTarget
import dev.beam.lights.service.LiveService
import dev.beam.lights.tile.BeamTiles

@Composable
fun SettingsDialog(onDismiss: () -> Unit, onShowHelp: () -> Unit = {}) {
    val context = LocalContext.current
    val data by Store.data.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Live mode", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Keep bulbs connected so widgets and tiles always show real state and react instantly. Uses more battery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = data.liveMode,
                        onCheckedChange = { on ->
                            Store.setLiveMode(on)
                            if (on) LiveService.start(context) else LiveService.stop(context)
                        },
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text("Quick Settings tiles", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Add \"Huelight 1–3\" tiles from your notification shade's edit menu, then choose what each one does.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                for (slot in 1..BeamTiles.SLOTS) {
                    TileSlotPicker(slot, data)
                }

                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onShowHelp)
                        .padding(vertical = 8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Help & FAQ", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Answers to common questions, and the quick guide.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun TileSlotPicker(slot: Int, data: AppData) {
    var open by remember { mutableStateOf(false) }
    val current = data.tiles[slot]
    val label = when (current?.kind) {
        TileTarget.Kind.ROOM -> data.room(current.id)?.let { "Toggle ${it.name}" }
        TileTarget.Kind.SCENE -> data.scene(current.id)?.let { "Scene: ${it.name}" }
        null -> null
    } ?: "Not set"

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text("Huelight $slot", Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }) { Text(label) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Not set") }, onClick = { Store.setTile(slot, null); open = false })
                data.rooms.forEach { r ->
                    DropdownMenuItem(
                        text = { Text("Toggle ${r.name}") },
                        onClick = { Store.setTile(slot, TileTarget(TileTarget.Kind.ROOM, r.id)); open = false },
                    )
                }
                data.scenes.forEach { s ->
                    DropdownMenuItem(
                        text = { Text("Scene: ${s.name}") },
                        onClick = { Store.setTile(slot, TileTarget(TileTarget.Kind.SCENE, s.id)); open = false },
                    )
                }
            }
        }
    }
}
