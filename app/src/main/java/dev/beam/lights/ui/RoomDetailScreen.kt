package dev.beam.lights.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.ConnState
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

private val Tabs = listOf("Colour", "White")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomDetailScreen(roomId: String, onBack: () -> Unit) {
    val data by Store.data.collectAsState()
    val live by LightController.live.collectAsState()
    val room = data.room(roomId)
    BackHandler(onBack = onBack)
    if (room == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val s = summarize(room, live)
    val scope = rememberCoroutineScope()
    val colors = roomColors(room, live)
    var tab by rememberSaveable { mutableIntStateOf(if (s.hasColor) 0 else 1) }
    var linked by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf(room.lights.firstOrNull()) }
    var editing by remember { mutableStateOf(false) }
    var savingScene by remember { mutableStateOf(false) }

    val colorLights = room.lights.filter { live[it]?.hasColor != false }
    val whiteLights = room.lights.filter { live[it]?.hasTemp != false }
    // When linked, controls act on the whole room; otherwise on the selected bulb.
    fun targets(pool: List<String>) = if (linked) pool else listOfNotNull(selected?.takeIf { it in pool })

    // soft glow of the room's colours behind the header
    val glow = colors.firstOrNull()?.copy(alpha = 0.35f) ?: Color.Transparent

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(glow, MaterialTheme.colorScheme.background), endY = 900f))
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(
                room.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, "Edit room") }
            Switch(
                checked = s.anyOn,
                onCheckedChange = { on -> scope.launch { LightController.setPower(room.lights, on) } },
                colors = SwitchDefaults.colors(checkedTrackColor = colors.firstOrNull() ?: Amber, checkedThumbColor = Color.White),
            )
        }

        Spacer(Modifier.height(12.dp))
        PillSlider(
            value = if (s.anyOn) briToFraction(s.brightness) else 0f,
            onChange = { LightController.brightnessLive(room.id, room.lights, fractionToBri(it)) },
            fill = lightsBrush(colors),
            label = if (s.anyOn) null else "Off",
            height = 56.dp,
        )

        // Scenes live right here, always visible: first tile saves the current look.
        Spacer(Modifier.height(18.dp))
        Text("Scenes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Box(
                    Modifier
                        .width(132.dp)
                        .height(84.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, (colors.firstOrNull() ?: Amber).copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                        .clickable { savingScene = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Add, null, tint = colors.firstOrNull() ?: Amber)
                        Text("Save current", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(data.scenesFor(room.id), key = { it.id }) { scene ->
                SceneTile(scene, Modifier.width(132.dp))
            }
        }

        Spacer(Modifier.height(18.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Tabs.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = tab == i,
                    onClick = { tab = i },
                    shape = SegmentedButtonDefaults.itemShape(i, Tabs.size),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (room.lights.size > 1) {
            FilterChip(
                selected = linked,
                onClick = { linked = !linked },
                label = { Text(if (linked) "Moving all lights together" else "Moving one light at a time") },
            )
        }

        when (tab) {
            0 -> if (colorLights.isEmpty()) {
                NoteText("None of these bulbs support colour.")
            } else {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    ColorWheel(
                        mode = WheelMode.COLOR,
                        pins = colorLights.map { a ->
                            val st = live[a]?.state
                            WheelPin(
                                id = a,
                                color = st?.let { displayColor(it).asColor() } ?: Color.Gray,
                                pos = st?.let { colorPos(it) } ?: Offset.Zero,
                                selected = !linked && a == selected,
                            )
                        },
                        linked = linked,
                        onSelect = { selected = it },
                        onMove = { ids, pos ->
                            val (h, sat) = posToHueSat(pos)
                            val (x, y) = ColorMath.hueToXy(h, sat)
                            val key = if (ids.size > 1) room.id else ids.first()
                            LightController.xyLive(key, ids, x, y)
                        },
                        modifier = Modifier.widthIn(max = 340.dp),
                    )
                }
                PresetRow(
                    showColor = true,
                    showTemp = false,
                    onPick = { p ->
                        val ids = targets(colorLights)
                        p.hue?.let { h -> ColorMath.hueToXy(h).let { (x, y) -> scope.launch { LightController.setXy(ids, x, y) } } }
                    },
                )
            }
            1 -> if (whiteLights.isEmpty()) {
                NoteText("None of these bulbs support white tones.")
            } else {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    ColorWheel(
                        mode = WheelMode.WHITE,
                        pins = whiteLights.mapIndexed { i, a ->
                            val st = live[a]?.state
                            WheelPin(
                                id = a,
                                color = st?.let { displayColor(it).asColor() } ?: Color.Gray,
                                pos = whitePos(st?.mired ?: 300, i, whiteLights.size),
                                selected = !linked && a == selected,
                            )
                        },
                        linked = linked,
                        onSelect = { selected = it },
                        onMove = { ids, pos ->
                            val key = if (ids.size > 1) room.id else ids.first()
                            LightController.miredLive(key, ids, posToMired(pos))
                        },
                        modifier = Modifier.widthIn(max = 340.dp),
                    )
                }
                PresetRow(
                    showColor = false,
                    showTemp = true,
                    onPick = { p -> p.mired?.let { m -> scope.launch { LightController.setMired(targets(whiteLights), m) } } },
                )
            }
            else -> Unit
        }

        Spacer(Modifier.height(20.dp))
        Text("Lights", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            room.lights.forEach { a ->
                LightTile(
                    address = a,
                    data = data,
                    live = live[a],
                    selected = !linked && a == selected,
                    onSelect = { selected = a; linked = false },
                )
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (editing) RoomEditor(room, data, onDismiss = { editing = false })
    if (savingScene) {
        NameDialog(
            title = "Save current look as a scene",
            initial = suggestSceneName(room, data, live),
            onDismiss = { savingScene = false },
            onConfirm = { name ->
                Store.saveScene(Scene(Store.newId(), name, room.id, LightController.snapshot(room)))
                savingScene = false
            },
        )
    }
}

/** A sensible default name from the current look, e.g. "Warm 60%" or "Blue 80%", made unique. */
fun suggestSceneName(room: Room, data: AppData, live: Map<String, LiveLight>): String {
    val s = summarize(room, live)
    val base = if (!s.anyOn) "All off" else {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(s.color, hsv)
        val tone = when {
            hsv[1] < 0.25f -> when {
                (s.mired ?: 300) >= 370 -> "Warm"
                (s.mired ?: 300) <= 220 -> "Cool"
                else -> "Neutral"
            }
            hsv[0] < 15 || hsv[0] >= 345 -> "Red"
            hsv[0] < 45 -> "Orange"
            hsv[0] < 70 -> "Yellow"
            hsv[0] < 160 -> "Green"
            hsv[0] < 200 -> "Cyan"
            hsv[0] < 255 -> "Blue"
            hsv[0] < 300 -> "Purple"
            else -> "Pink"
        }
        "$tone ${s.brightnessPercent}%"
    }
    val taken = data.scenesFor(room.id).map { it.name }.toSet()
    if (base !in taken) return base
    var n = 2
    while ("$base $n" in taken) n++
    return "$base $n"
}

@Composable
private fun NoteText(text: String) {
    Text(text, Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SceneTile(scene: Scene, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val c = sceneColor(scene).asColor()
    val ink = if (c.luminance() > 0.5f) Color.Black else Color.White
    Box(
        modifier
            .height(84.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.5f))))
            .clickable { scope.launch { LightController.applyScene(scene) } }
            .padding(14.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(scene.name, color = ink, fontWeight = FontWeight.SemiBold)
    }
}

/** One bulb: colour dot (tap to select it on the wheel), name, brightness bar and switch. */
@Composable
private fun LightTile(address: String, data: AppData, live: LiveLight?, selected: Boolean, onSelect: () -> Unit) {
    val scope = rememberCoroutineScope()
    val st = live?.state
    val color = st?.takeIf { it.on }?.let { displayColor(it).asColor() }
    val name = data.light(address)?.name ?: address
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (selected) Modifier.border(2.dp, color ?: Amber, RoundedCornerShape(22.dp)) else Modifier)
            .clickable(onClick = onSelect)
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    color?.let { Brush.radialGradient(listOf(it, it.copy(alpha = 0.45f))) }
                        ?: Brush.radialGradient(listOf(Color(0xFF3A3540), Color(0xFF2A2630)))
                )
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    live?.conn == ConnState.CONNECTING -> "Connecting…"
                    live?.conn != ConnState.CONNECTED && st == null -> "Not connected"
                    st?.on == true -> "${(briToFraction(st.brightness) * 100).toInt().coerceAtLeast(1)}%"
                    else -> "Off"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            PillSlider(
                value = if (st?.on == true) briToFraction(st.brightness) else 0f,
                onChange = { LightController.brightnessLive(address, listOf(address), fractionToBri(it)) },
                fill = lightsBrush(listOfNotNull(color)),
                label = "",
                height = 26.dp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = st?.on == true,
            onCheckedChange = { on -> scope.launch { LightController.setPower(listOf(address), on) } },
        )
    }
}
