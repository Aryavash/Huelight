package dev.beam.lights.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.EffectKind
import dev.beam.lights.ble.Effects
import dev.beam.lights.ble.LiveLight
import dev.beam.lights.data.EffectPrefs
import dev.beam.lights.data.Room
import dev.beam.lights.data.Store
import kotlin.math.ln
import kotlin.math.pow

/** Effects tab in a room: pick an effect, tune speed/brightness, and edit "My colours". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectsPanel(room: Room, live: Map<String, LiveLight>) {
    val data by Store.data.collectAsState()
    val running by Effects.running.collectAsState()
    val current = running[room.id]
    val prefs = data.effects
    val hasColor = room.lights.any { live[it]?.hasColor != false }
    var addingColour by remember { mutableStateOf(false) }

    // The room screen isn't inside a Surface, so set the text colour explicitly.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        if (current != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(previewBrush(current.kind, prefs))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            ) {
                val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
                val a by pulse.animateFloat(
                    0.35f, 1f,
                    androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse,
                    ),
                    label = "a",
                )
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = a)))
                Spacer(Modifier.width(10.dp))
                Text("${current.kind.label} is playing", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = Color.White)
                FilledTonalButton(onClick = { Effects.stop(room.id) }) { Text("Stop") }
            }
            Spacer(Modifier.height(12.dp))
        }

        SectionLabel("Effects")
        Spacer(Modifier.height(6.dp))
        // Effect cards, two per row.
        val kinds = EffectKind.entries
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            kinds.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { k ->
                        val usable = hasColor || !k.colour
                        EffectCard(
                            kind = k,
                            prefs = prefs,
                            active = current?.kind == k,
                            enabled = usable,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (current?.kind == k) Effects.stop(room.id) else Effects.start(room, k)
                            },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (!hasColor) {
            Text(
                "These bulbs are white-only, so colour effects are greyed out.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("Tune")
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(16.dp)
        ) {
        Text("Speed", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        PillSlider(
            value = speedToFraction(prefs.speed),
            onChange = { f -> Store.setEffects { it.copy(speed = fractionToSpeed(f)) } },
            fill = Brush.horizontalGradient(listOf(Color(0xFF5856D6), Color(0xFFFF2D55))),
            label = speedLabel(prefs.speed),
            height = 44.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text("Effect brightness", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        PillSlider(
            value = briToFraction(prefs.brightness),
            onChange = { f -> Store.setEffects { it.copy(brightness = fractionToBri(f)) } },
            fill = lightsBrush(listOf(Amber)),
            height = 44.dp,
        )

        Spacer(Modifier.height(18.dp))
        Text("My colours", style = MaterialTheme.typography.titleSmall)
        Text(
            "Used by the “My colours” effect. Tap a colour to remove it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            prefs.palette.forEachIndexed { i, argb ->
                val c = Color(argb)
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(c)
                        .clickable(enabled = prefs.palette.size > 1) {
                            Store.setEffects { p -> p.copy(palette = p.palette.filterIndexed { j, _ -> j != i }) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (prefs.palette.size > 1) {
                        Icon(
                            Icons.Default.Close, "Remove colour",
                            tint = (if (c.luminance() > 0.5f) Color.Black else Color.White).copy(alpha = 0.55f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (prefs.palette.size < 8) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { addingColour = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Add, "Add colour") }
            }
        }
        }

    }

    }

    if (addingColour) {
        AddColourDialog(
            onDismiss = { addingColour = false },
            onAdd = { argb ->
                Store.setEffects { it.copy(palette = it.palette + argb) }
                addingColour = false
            },
        )
    }
}

@Composable
private fun EffectCard(
    kind: EffectKind, prefs: EffectPrefs, active: Boolean, enabled: Boolean,
    modifier: Modifier, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .height(104.dp)
            .clip(shape)
            .background(previewBrush(kind, prefs))
            .then(if (active) Modifier.border(2.5.dp, Color.White, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            // a bottom scrim keeps the label readable on bright gradients
            .background(
                if (enabled) Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))
                else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Black.copy(alpha = 0.7f)))
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            if (active) "▶ ${kind.label}" else kind.label,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            kind.blurb,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
        )
    }
}

private fun hsv(h: Float, s: Float = 1f, v: Float = 1f) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))

private fun previewBrush(kind: EffectKind, prefs: EffectPrefs): Brush = when (kind) {
    EffectKind.RAINBOW, EffectKind.RAINBOW_WAVE -> Brush.horizontalGradient((0..6).map { hsv(it * 60f) })
    EffectKind.CUSTOM -> prefs.palette.map { Color(it) }.let { if (it.size == 1) listOf(it[0], it[0]) else it }
        .let { Brush.horizontalGradient(it) }
    EffectKind.PARTY -> Brush.linearGradient(listOf(hsv(300f), hsv(190f), hsv(55f), hsv(0f)))
    EffectKind.OCEAN -> Brush.verticalGradient(listOf(hsv(185f, 0.8f), hsv(220f, 0.9f, 0.7f)))
    EffectKind.FIREPLACE -> Brush.verticalGradient(listOf(hsv(40f), hsv(10f, 1f, 0.8f)))
    EffectKind.CANDLE -> Brush.radialGradient(listOf(Color(0xFFFFC46B), Color(0xFF8A4A10)))
    EffectKind.BREATHE -> Brush.radialGradient(listOf(Amber, Color(0xFF3A2A10)))
}

/** Speed 0.25..4 on a log scale so 1x sits in the middle. */
private fun speedToFraction(s: Float) = ((ln(s / 0.25f) / ln(16f))).coerceIn(0f, 1f)
private fun fractionToSpeed(f: Float) = (0.25f * 16f.pow(f)).coerceIn(0.25f, 4f)
private fun speedLabel(s: Float) = when {
    s < 0.5f -> "Very slow"
    s < 0.85f -> "Slow"
    s < 1.4f -> "Normal"
    s < 2.5f -> "Fast"
    else -> "Very fast"
}

@Composable
private fun AddColourDialog(onDismiss: () -> Unit, onAdd: (Int) -> Unit) {
    var hue by remember { mutableFloatStateOf(200f) }
    var sat by remember { mutableFloatStateOf(1f) }
    val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a colour") },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(Color(argb))
                )
                Spacer(Modifier.height(16.dp))
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                LiveSlider(remote = hue, range = 0f..360f, onChange = { hue = it }, track = HueBrush)
                Text("Strength", style = MaterialTheme.typography.labelLarge)
                LiveSlider(
                    remote = sat, range = 0.15f..1f, onChange = { sat = it },
                    track = Brush.horizontalGradient(listOf(hsv(hue, 0.15f), hsv(hue))),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f, 30f, 55f, 130f, 190f, 230f, 280f, 330f).forEach { h ->
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(hsv(h))
                                .clickable { hue = h; sat = 1f }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(argb) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
