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
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.drawBehind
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

private val Tabs = listOf("Colour", "White", "Effects")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomDetailScreen(roomId: String, onBack: () -> Unit) {
    val data by Store.data.collectAsState()
    val live by LightController.liveUi.collectAsState()
    val room = data.room(roomId)
    BackHandler(onBack = onBack)
    if (room == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val s = summarize(room, live)
    val scope = rememberCoroutineScope()
    val colors = animateColors(roomColors(room, live))
    val bg = MaterialTheme.colorScheme.background
    var tab by rememberSaveable { mutableIntStateOf(if (s.hasColor) 0 else 1) }
    var linked by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf(room.lights.firstOrNull()) }
    var editing by remember { mutableStateOf(false) }
    var savingScene by remember { mutableStateOf(false) }
    var addingLights by remember { mutableStateOf(false) }

    val colorLights = room.lights.filter { live[it]?.hasColor != false }
    val whiteLights = room.lights.filter { live[it]?.hasTemp != false }
    // When linked, controls act on the whole room; otherwise on the selected bulb.
    fun targets(pool: List<String>) = if (linked) pool else listOfNotNull(selected?.takeIf { it in pool })

    // soft glow of the room's colours behind the header
    val glow = androidx.compose.animation.animateColorAsState(
        colors.firstOrNull()?.copy(alpha = 0.35f) ?: Color.Transparent,
        androidx.compose.animation.core.tween(450), label = "glow",
    )

    // Not inside a Surface: give plain Text the theme's text colour (it was defaulting to black).
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
    Column(
        Modifier
            .fillMaxSize()
            // Read in the draw phase, so the fading glow redraws only the background, not the screen.
            .drawBehind { drawRect(Brush.verticalGradient(listOf(glow.value, bg), endY = 900f)) }
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(
                    room.name,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        !s.known && s.connected == 0 -> "Connecting to ${room.lights.size} lights…"
                        s.anyOn && s.onCount == s.total -> "All ${s.total} lights on"
                        s.anyOn -> "${s.onCount} of ${s.total} lights on"
                        else -> "All lights off"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, "Edit room") }
            Switch(
                checked = s.anyOn,
                onCheckedChange = { on -> scope.launch { LightController.setPower(room.lights, on) } },
                modifier = Modifier.tourTarget("room_power"),
                colors = SwitchDefaults.colors(
                    checkedTrackColor = Color.White,
                    checkedThumbColor = colors.firstOrNull() ?: Amber,
                    checkedBorderColor = Color.Transparent,
                ),
            )
        }

        Spacer(Modifier.height(16.dp))
        PillSlider(
            value = if (s.anyOn) briToFraction(s.brightness) else 0f,
            onChange = { LightController.brightnessLive(room.id, room.lights, fractionToBri(it)) },
            fill = lightsBrush(colors),
            label = if (s.anyOn) null else "Off",
            height = 56.dp,
            modifier = Modifier.tourTarget("room_slider"),
        )

        // Scenes live right here, always visible: first tile saves the current look.
        Spacer(Modifier.height(22.dp))
        SectionLabel("Scenes")
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.tourTarget("room_scenes")) {
            item {
                Box(
                    Modifier
                        .width(132.dp)
                        .height(92.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                        .clickable { savingScene = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background((colors.firstOrNull() ?: Amber).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Add, null, tint = colors.firstOrNull() ?: Amber, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.height(6.dp))
                        Text("Save current", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(data.scenesFor(room.id), key = { it.id }) { scene ->
                SceneTile(scene, Modifier.width(132.dp))
            }
        }

        Spacer(Modifier.height(22.dp))
        PillTabs(Tabs, tab, { tab = it }, accent = colors.firstOrNull() ?: Amber, modifier = Modifier.tourTarget("room_tabs"))
        Spacer(Modifier.height(12.dp))

        if (room.lights.size > 1 && tab != 2) {
            FilterChip(
                selected = linked,
                onClick = { linked = !linked },
                label = { Text(if (linked) "All lights together" else "One light at a time · tap a light below") },
                leadingIcon = {
                    Icon(
                        if (linked) Icons.Default.Check else Icons.Default.Edit, null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                shape = RoundedCornerShape(16.dp),
            )
        }

        when (tab) {
            0 -> if (colorLights.isEmpty()) {
                NoteText("None of these bulbs support colour.")
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .tourTarget("room_wheel")
                        .clip(RoundedCornerShape(32.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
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
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                        .tourTarget("room_wheel")
                        .clip(RoundedCornerShape(32.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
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
            else -> EffectsPanel(room, live)
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Lights", Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = { addingLights = true }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add lights")
            }
        }
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.tourTarget("room_lights")) {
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
    }

    if (editing) RoomEditor(room, data, onDismiss = { editing = false })
    if (addingLights) AddLightsSheet(onDismiss = { addingLights = false }, intoRoomId = room.id)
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
            .height(92.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.45f))))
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
    val color = st?.takeIf { it.on }?.let { animateColors(listOf(displayColor(it).asColor())).first() }
    val name = data.light(address)?.name ?: address
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (selected) Modifier.border(2.dp, color ?: Amber, RoundedCornerShape(24.dp)) else Modifier)
            .clickable(onClick = onSelect)
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(color?.copy(alpha = 0.22f) ?: MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                androidx.compose.ui.res.painterResource(dev.beam.lights.R.drawable.ic_bulb), null,
                tint = color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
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
