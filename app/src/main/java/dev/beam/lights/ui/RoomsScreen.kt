package dev.beam.lights.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.LiveLight
import dev.beam.lights.ble.displayColor
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.ble.summarize
import dev.beam.lights.data.AppData
import dev.beam.lights.data.Room
import dev.beam.lights.data.Scene
import dev.beam.lights.data.Store
import kotlinx.coroutines.launch

/** Colours of a room's lit bulbs, for gradients. */
fun roomColors(room: Room, live: Map<String, LiveLight>): List<Color> =
    room.lights.mapNotNull { a -> live[a]?.state?.takeIf { it.on }?.let { displayColor(it).asColor() } }

/** Each colour fades to its new value instead of jumping (bulbs fade too, so the app should match). */
@Composable
fun animateColors(colors: List<Color>): List<Color> = colors.mapIndexed { i, c ->
    androidx.compose.runtime.key(i) {
        androidx.compose.animation.animateColorAsState(c, androidx.compose.animation.core.tween(350), label = "c").value
    }
}

fun briToFraction(bri: Int) = ((bri - 1) / 253f).coerceIn(0f, 1f)
fun fractionToBri(f: Float) = (f * 253f + 1f).toInt().coerceIn(1, 254)

@Composable
fun RoomsScreen(onGoToLights: () -> Unit, onOpenRoom: (String) -> Unit) {
    val data by Store.data.collectAsState()
    val live by LightController.liveUi.collectAsState()
    var editing by remember { mutableStateOf<Room?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (data.lights.isEmpty()) {
                item {
                    EmptyHint("No lights yet", "Pair your Hue Bluetooth bulbs first. Scanning the QR code on a bulb is quickest.", "Add lights", onGoToLights)
                }
            } else if (data.rooms.isEmpty()) {
                item {
                    EmptyHint("No rooms yet", "Group your lights into rooms to control them together.", "New room") {
                        editing = Room(Store.newId(), "", emptyList())
                    }
                }
            }
            if (data.scenes.isNotEmpty() && data.rooms.isNotEmpty()) {
                item {
                    SectionLabel("Quick scenes")
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        items(data.scenes.take(12), key = { it.id }) { SceneChip(it) }
                    }
                }
            }
            if (data.rooms.isNotEmpty()) item { SectionLabel("Rooms") }
            items(data.rooms, key = { it.id }) { room ->
                RoomCard(room, live, onOpen = { onOpenRoom(room.id) })
            }
        }
        if (data.lights.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { editing = Room(Store.newId(), "", emptyList()) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Room") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    editing?.let { RoomEditor(it, data, onDismiss = { editing = null }) }
}

@Composable
fun EmptyHint(title: String, body: String, action: String?, onAction: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .background(Brush.verticalGradient(listOf(Amber.copy(alpha = 0.10f), Color.Transparent)))
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(Amber.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(androidx.compose.ui.res.painterResource(dev.beam.lights.R.drawable.ic_bulb), null, tint = Amber)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            body,
            Modifier.padding(top = 6.dp, bottom = if (action != null) 20.dp else 0.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null) androidx.compose.material3.FilledTonalButton(onClick = onAction) { Text(action) }
    }
}

/** Room card: tinted with the colours of its lit bulbs, with an inline brightness bar. */
@Composable
private fun RoomCard(room: Room, live: Map<String, LiveLight>, onOpen: () -> Unit) {
    val s = summarize(room, live)
    val scope = rememberCoroutineScope()
    val colors = animateColors(roomColors(room, live))
    val base by animateColorAsState(
        if (s.anyOn) Color(0xFF1C1820) else MaterialTheme.colorScheme.surfaceContainer, label = "base",
    )
    val tint = if (s.anyOn) {
        val cs = colors.map { it.copy(alpha = 0.42f) }
        Brush.linearGradient(if (cs.size == 1) listOf(cs[0], cs[0].copy(alpha = 0.18f)) else cs)
    } else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(base)
            .background(tint)
            .clickable(onClick = onOpen)
            .padding(18.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            room.name, style = MaterialTheme.typography.titleLarge, color = Color.White,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open room",
                            tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        when {
                            !s.known && s.connected == 0 -> "${s.total} lights · connecting…"
                            s.anyOn && s.onCount == s.total -> "All on"
                            s.anyOn -> "${s.onCount} of ${s.total} on"
                            else -> "All off"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
                Switch(
                    checked = s.anyOn,
                    onCheckedChange = { on -> scope.launch { LightController.setPower(room.lights, on) } },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = (colors.firstOrNull() ?: Amber),
                        checkedThumbColor = Color.White,
                        checkedBorderColor = Color.Transparent,
                    ),
                )
            }
            Spacer(Modifier.height(14.dp))
            PillSlider(
                value = if (s.anyOn) briToFraction(s.brightness) else 0f,
                onChange = { LightController.brightnessLive(room.id, room.lights, fractionToBri(it)) },
                fill = lightsBrush(colors),
                label = if (s.anyOn) null else "Off",
                height = 44.dp,
            )
        }
    }
}

@Composable
fun SceneChip(scene: Scene) {
    val scope = rememberCoroutineScope()
    val c = sceneColor(scene).asColor()
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .background(Brush.horizontalGradient(listOf(c.copy(alpha = 0.28f), Color.Transparent)))
            .clickable { scope.launch { LightController.applyScene(scene) } }
            .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color.White, c), radius = 30f)))
        Spacer(Modifier.size(8.dp))
        Text(scene.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun RoomEditor(room: Room, data: AppData, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(room.name) }
    var selected by remember { mutableStateOf(room.lights.toSet()) }
    val isNew = data.room(room.id) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New room" else "Edit room") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") })
                Spacer(Modifier.height(8.dp))
                data.lights.forEach { l ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = if (l.address in selected) selected - l.address else selected + l.address },
                    ) {
                        Checkbox(checked = l.address in selected, onCheckedChange = null)
                        Text(l.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && selected.isNotEmpty(),
                onClick = {
                    val ordered = room.lights.filter { it in selected } + data.lights.map { it.address }
                        .filter { it in selected && it !in room.lights }
                    Store.saveRoom(room.copy(name = name.trim(), lights = ordered))
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = { Store.deleteRoom(room.id); onDismiss() }) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
