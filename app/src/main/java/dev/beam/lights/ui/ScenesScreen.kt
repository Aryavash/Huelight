package dev.beam.lights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.data.Room
import dev.beam.lights.data.Scene
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import dev.beam.lights.data.Store
import kotlinx.coroutines.launch

@Composable
fun ScenesScreen() {
    val data by Store.data.collectAsState()
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<Scene?>(null) }
    var pickingRoom by remember { mutableStateOf(false) }
    var savingFor by remember { mutableStateOf<Room?>(null) }
    val live by LightController.live.collectAsState()

    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (data.scenes.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "No scenes yet. Set a room up the way you like it, then tap \"Save scene\" below " +
                        "(or \"Save current\" inside the room).",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(data.scenes, key = { it.id }) { scene ->
            val base = sceneColor(scene).asColor()
            val ink = if (base.luminance() > 0.5f) Color.Black else Color.White
            Box(
                Modifier
                    .height(96.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.55f))))
                    .clickable { scope.launch { LightController.applyScene(scene) } }
                    .padding(14.dp)
            ) {
                Column(Modifier.align(Alignment.BottomStart)) {
                    Text(scene.name, color = ink, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Text(data.room(scene.roomId)?.name ?: "", color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { deleting = scene }, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.Delete, "Delete", tint = ink.copy(alpha = 0.6f))
                }
            }
        }
    }

    if (data.rooms.isNotEmpty()) {
        ExtendedFloatingActionButton(
            onClick = { if (data.rooms.size == 1) savingFor = data.rooms[0] else pickingRoom = true },
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("Save scene") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    }

    if (pickingRoom) {
        AlertDialog(
            onDismissRequest = { pickingRoom = false },
            title = { Text("Save the current look of…") },
            text = {
                Column {
                    data.rooms.forEach { r ->
                        Text(
                            r.name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pickingRoom = false; savingFor = r }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickingRoom = false }) { Text("Cancel") } },
        )
    }

    savingFor?.let { room ->
        NameDialog(
            title = "Save ${room.name} as a scene",
            initial = suggestSceneName(room, data, live),
            onDismiss = { savingFor = null },
            onConfirm = { name ->
                Store.saveScene(Scene(Store.newId(), name, room.id, LightController.snapshot(room)))
                savingFor = null
            },
        )
    }

    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${s.name}\"?") },
            confirmButton = { TextButton(onClick = { Store.deleteScene(s.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
