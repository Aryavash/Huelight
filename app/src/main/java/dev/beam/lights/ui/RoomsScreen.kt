package dev.beam.lights.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.input.pointer.pointerInput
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
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (data.lights.isEmpty()) {
                item {
                    EmptyHint(
                        "Let's add your first light",
                        "Turn the bulb on, keep your phone close, and scan the QR code printed on the bulb or its box.",
                        "Add your first light",
                        onGoToLights,
                    )
                }
            } else if (data.rooms.isEmpty()) {
                item {
                    EmptyHint(
                        "Now make a room",
                        "Put your lights in a room, like \"Living room\", to switch and dim them together.",
                        "Create a room",
                    ) {
                        editing = Room(Store.newId(), "", emptyList())
                    }
                }
            }
            if (data.scenes.isNotEmpty() && data.rooms.isNotEmpty()) {
                item {
                    SectionLabel("Quick scenes")
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp).tourTarget("quick_scenes"),
                    ) {
                        items(data.scenes.take(12), key = { it.id }) { SceneChip(it) }
                    }
                }
            }
            if (data.rooms.isNotEmpty()) item {
                SectionLabel("Rooms")
                Text(
                    "Tap a room to open it · drag across it to dim",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            itemsIndexed(data.rooms, key = { _, r -> r.id }) { i, room ->
                RoomCard(room, live, onOpen = { onOpenRoom(room.id) }, first = i == 0)
            }
            if (data.rooms.isNotEmpty()) item {
                // "Add room" sits at the end of the list, like the Hue app, instead of a floating button.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        .clickable { editing = Room(Store.newId(), "", emptyList()) }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Add room", style = MaterialTheme.typography.labelLarge)
                }
            }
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
        if (action != null) androidx.compose.material3.Button(
            onClick = onAction,
            modifier = Modifier.tourTarget("empty_action"),
        ) { Text(action) }
    }
}

/**
 * Room card, Hue-style: filled with the colours of its lit bulbs. Tap to open the room,
 * drag sideways anywhere on it to dim, flip the switch for on/off. The bar at the bottom shows brightness.
 */
@Composable
private fun RoomCard(room: Room, live: Map<String, LiveLight>, onOpen: () -> Unit, first: Boolean = false) {
    val s = summarize(room, live)
    val scope = rememberCoroutineScope()
    val colors = animateColors(roomColors(room, live))
    // Finger position while dragging (NaN when not), so the bar follows the finger exactly.
    var drag by remember { mutableStateOf(Float.NaN) }
    val level = if (!drag.isNaN()) drag else if (s.anyOn) briToFraction(s.brightness) else 0f
    val shown by androidx.compose.animation.core.animateFloatAsState(
        level, if (drag.isNaN()) androidx.compose.animation.core.spring() else androidx.compose.animation.core.snap(), label = "lvl",
    )
    val fill = when {
        !s.anyOn -> Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.surfaceContainer))
        colors.size <= 1 -> (colors.firstOrNull() ?: Amber).let { Brush.horizontalGradient(listOf(it, it.copy(alpha = 0.75f))) }
        else -> Brush.horizontalGradient(colors)
    }
    val ink = if (s.anyOn) Color.White else MaterialTheme.colorScheme.onSurface
    val sub = if (s.anyOn) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        Modifier
            .fillMaxWidth()
            .then(if (first) Modifier.tourTarget("room_card") else Modifier)
            .clip(RoundedCornerShape(20.dp))
            .background(fill)
            // a soft shade keeps white text readable on bright colours, darker the dimmer the room
            .background(Color.Black.copy(alpha = if (s.anyOn) 0.18f + (1f - shown) * 0.35f else 0f))
            .pointerInput(room.id) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0.01f, 1f) },
                    onHorizontalDrag = { ch, _ ->
                        ch.consume()
                        drag = (ch.position.x / size.width).coerceIn(0.01f, 1f)
                        LightController.brightnessLive(room.id, room.lights, fractionToBri(drag))
                    },
                    onDragEnd = { drag = Float.NaN },
                    onDragCancel = { drag = Float.NaN },
                )
            }
            .clickable(onClick = onOpen, onClickLabel = "Open ${room.name}")
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (s.anyOn) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    androidx.compose.ui.res.painterResource(dev.beam.lights.R.drawable.ic_bulb), null,
                    tint = ink, modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    room.name, style = MaterialTheme.typography.titleLarge, color = ink,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        !drag.isNaN() -> "${(drag * 100).toInt().coerceAtLeast(1)}%"
                        !s.known && s.connected == 0 -> "${s.total} lights · connecting…"
                        s.anyOn && s.onCount == s.total -> "All on · ${s.brightnessPercent}%"
                        s.anyOn -> "${s.onCount} of ${s.total} on · ${s.brightnessPercent}%"
                        else -> "All off"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = sub,
                )
            }
            Switch(
                checked = s.anyOn,
                onCheckedChange = { on -> scope.launch { LightController.setPower(room.lights, on) } },
                modifier = if (first) Modifier.tourTarget("room_switch") else Modifier,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = Color.White,
                    checkedThumbColor = (colors.firstOrNull() ?: Amber),
                    checkedBorderColor = Color.Transparent,
                ),
            )
        }
        // brightness level along the bottom edge
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(if (s.anyOn) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(shown.coerceIn(0f, 1f))
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White)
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
    val isNew = data.room(room.id) == null
    // A brand-new first room starts with every light ticked: the common case is "all my lights".
    var selected by remember {
        mutableStateOf(if (isNew && room.lights.isEmpty() && data.rooms.isEmpty()) data.lights.map { it.address }.toSet() else room.lights.toSet())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New room" else "Edit room") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") })
                if (isNew) {
                    val taken = data.rooms.map { it.name }.toSet()
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        items(RoomNameIdeas.filter { it !in taken }) { idea ->
                            androidx.compose.material3.SuggestionChip(
                                onClick = { name = idea },
                                label = { Text(idea) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Lights in this room", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

private val RoomNameIdeas = listOf("Living room", "Bedroom", "Kitchen", "Office", "Dining room", "Hallway", "Bathroom", "Kids room")
