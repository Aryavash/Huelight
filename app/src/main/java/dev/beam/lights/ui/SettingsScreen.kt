package dev.beam.lights.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.graphics.Color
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
import dev.beam.lights.data.NameTap
import dev.beam.lights.data.Store
import dev.beam.lights.data.TileTarget
import dev.beam.lights.service.LiveService
import dev.beam.lights.tile.BeamTiles

/** Settings tab, laid out as grouped cards like the Hue app. */
@Composable
fun SettingsScreen(onTour: () -> Unit, onGuide: () -> Unit, onHelp: () -> Unit) {
    val context = LocalContext.current
    val data by Store.data.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
    ) {
        SectionLabel("Getting started")
        SettingsGroup {
            SettingsRow(
                icon = Icons.Default.PlayArrow,
                title = "Take the app tour",
                subtitle = "Walks you through every button on the real screens",
                onClick = onTour,
                highlight = true,
            )
            SettingsDivider()
            SettingsRow(Icons.Outlined.Info, "Welcome guide", "The quick five-page introduction", onGuide)
            SettingsDivider()
            SettingsRow(Icons.Default.Search, "Help & FAQ", "Answers to common questions", onHelp)
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Widgets")
        WidgetSettings(data)

        Spacer(Modifier.height(20.dp))
        SectionLabel("Connection")
        SettingsGroup {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Live mode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Keep bulbs connected so widgets and tiles show the real state and respond instantly. Uses more battery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = data.liveMode,
                    onCheckedChange = { on ->
                        Store.setLiveMode(on)
                        if (on) LiveService.start(context) else LiveService.stop(context)
                    },
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Quick Settings tiles")
        SettingsGroup {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Swipe down twice from the top of your screen, tap the pencil (edit), and drag the \"Huelight 1–3\" tiles in. Then choose what each one does:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                for (slot in 1..BeamTiles.SLOTS) TileSlotPicker(slot, data)
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("About")
        SettingsGroup {
            Row(Modifier.padding(16.dp)) {
                Text("Huelight", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    "Version ${dev.beam.lights.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) { content() }
}

@Composable
private fun SettingsDivider() =
    HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (highlight) Amber else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (highlight) Color.Black else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
        Text("Huelight $slot", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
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

/** Settings → Widgets: how to add them, and how they look and behave. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun WidgetSettings(data: AppData) {
    val wp = data.widgets
    SettingsGroup {
        Column(Modifier.tourTarget("widgets_section").padding(16.dp)) {
            Text("Add a widget", style = MaterialTheme.typography.titleSmall)
            Text(
                "Long-press an empty spot on your home screen, tap Widgets, then find Huelight. There are three:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            WidgetKind("Room controls", "On/off, brightness, colours and scenes for one room")
            WidgetKind("Scene grid", "Your scenes as one-tap buttons")
            WidgetKind("Shortcut", "One button that does what you choose: a room on/off, a scene, an effect, or everything off")
        }
        if (isSamsung) {
            SettingsDivider()
            Column(Modifier.tourTarget("lockscreen_widgets").padding(16.dp)) {
                Text("On your Samsung lock screen", style = MaterialTheme.typography.titleSmall)
                Text(
                    "One UI only allows Samsung's own widgets on the lock screen, so this uses Samsung's free Good Lock app:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LockStep(1, "Install Good Lock from the Galaxy Store.")
                LockStep(2, "Open Good Lock and install the LockStar module, then switch LockStar on.")
                LockStep(3, "In LockStar, tap the lock screen preview to edit it, then tap Widgets.")
                LockStep(4, "Find Huelight and pick Room controls, Shortcut or Scene grid. Place it and tap Save.")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Buttons on lock screen widgets work without unlocking. Opening the app from them asks you to unlock first. Menu names can differ a little between One UI and Good Lock versions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SettingsDivider()
        Column(Modifier.padding(16.dp)) {
            Text("Room widget shows", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            CheckRow("Brightness bar", wp.showBrightness) { v -> Store.setWidgets { it.copy(showBrightness = v) } }
            CheckRow("Colour swatches", wp.showColours) { v -> Store.setWidgets { it.copy(showColours = v) } }
            CheckRow("Warm-to-cool white", wp.showWarmth) { v -> Store.setWidgets { it.copy(showWarmth = v) } }
            CheckRow("Scenes", wp.showScenes) { v -> Store.setWidgets { it.copy(showScenes = v) } }
            Spacer(Modifier.height(10.dp))
            Text("Tapping the room name", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                NameTap.entries.forEach { t ->
                    androidx.compose.material3.FilterChip(
                        selected = wp.nameTap == t,
                        onClick = { Store.setWidgets { it.copy(nameTap = t) } },
                        label = { Text(t.label) },
                    )
                }
            }
        }
        SettingsDivider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SwitchRow("Colour from your lights", "Tint widgets with the room's colour while it's on", wp.tintWithLight) { v ->
                Store.setWidgets { it.copy(tintWithLight = v) }
            }
            SwitchRow("See-through background", "A light glass look instead of a dark card", wp.transparent) { v ->
                Store.setWidgets { it.copy(transparent = v) }
            }
        }
        if (data.scenes.isNotEmpty()) {
            SettingsDivider()
            Column(Modifier.padding(16.dp)) {
                Text("Scene grid shows", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (wp.sceneIds.isEmpty()) "All scenes. Tick some to show only those." else "Only the ticked scenes, in the order you ticked them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                data.scenes.forEach { sc ->
                    CheckRow(
                        sc.name + (data.room(sc.roomId)?.let { " · ${it.name}" } ?: ""),
                        sc.id in wp.sceneIds,
                    ) { v -> Store.setWidgets { p -> p.copy(sceneIds = if (v) p.sceneIds + sc.id else p.sceneIds - sc.id) } }
                }
            }
        }
    }
}

@Composable
private fun WidgetKind(name: String, what: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(Amber))
        Spacer(Modifier.width(10.dp))
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
                append(name); pop(); append(" · "); append(what)
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private val isSamsung = android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)

@Composable
private fun LockStep(n: Int, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = MaterialTheme.typography.labelSmall) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 1.dp))
    }
}
