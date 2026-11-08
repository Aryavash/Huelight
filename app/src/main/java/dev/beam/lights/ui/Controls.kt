package dev.beam.lights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.HueGatt

val Amber = Color(0xFFFFB547)

@Composable
fun BeamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Amber,
            onPrimary = Color(0xFF2A1A00),
            secondary = Color(0xFFE8C08A),
            background = Color(0xFF0E0D10),
            surface = Color(0xFF0E0D10),
            surfaceContainer = Color(0xFF1A181D),
            surfaceContainerHigh = Color(0xFF232027),
            surfaceContainerHighest = Color(0xFF2C2831),
            surfaceContainerLow = Color(0xFF141216),
            outlineVariant = Color(0xFF3A3640),
        ),
        typography = androidx.compose.material3.Typography(),
        shapes = androidx.compose.material3.Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

fun Int.asColor() = Color(this)

/**
 * A slider that shows the user's finger while dragging and the real (remote) value otherwise,
 * so incoming bulb updates never fight the drag.
 */
@Composable
fun LiveSlider(
    remote: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    track: Brush? = null,
    activeColor: Color = Amber,
) {
    var local by remember { mutableStateOf<Float?>(null) }
    val shown = (local ?: remote).coerceIn(range.start, range.endInclusive)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (track != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(track)
            )
        }
        Slider(
            value = shown,
            onValueChange = { local = it; onChange(it) },
            onValueChangeFinished = { local = null },
            valueRange = range,
            colors = if (track != null) SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
            ) else SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = activeColor.copy(alpha = 0.2f),
            ),
        )
    }
}

val WarmthBrush: Brush = Brush.horizontalGradient(
    listOf(
        Color(ColorMath.miredToArgb(HueGatt.MIRED_COOL)),
        Color(ColorMath.miredToArgb((HueGatt.MIRED_COOL + HueGatt.MIRED_WARM) / 2)),
        Color(ColorMath.miredToArgb(HueGatt.MIRED_WARM)),
    )
)

val HueBrush: Brush = Brush.horizontalGradient(
    (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
)

/** Quick colour presets: (label, colour to show, action). */
data class Preset(val color: Color, val mired: Int? = null, val hue: Float? = null)

val Presets = listOf(
    Preset(Color(ColorMath.miredToArgb(454)), mired = 454),
    Preset(Color(ColorMath.miredToArgb(370)), mired = 370),
    Preset(Color(ColorMath.miredToArgb(250)), mired = 250),
    Preset(Color(ColorMath.miredToArgb(153)), mired = 153),
    Preset(Color(0xFFFF3B30), hue = 0f),
    Preset(Color(0xFFFF9500), hue = 30f),
    Preset(Color(0xFFFF2D92), hue = 330f),
    Preset(Color(0xFFAF52DE), hue = 280f),
    Preset(Color(0xFF0A84FF), hue = 220f),
    Preset(Color(0xFF30D158), hue = 130f),
)

@Composable
fun PresetRow(onPick: (Preset) -> Unit, showColor: Boolean, showTemp: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Presets.filter { (it.mired != null && showTemp) || (it.hue != null && showColor) }.forEach { p ->
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(p.color)
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable { onPick(p) }
            )
        }
    }
}
