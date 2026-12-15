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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.unit.sp
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.HueGatt

val Amber = Color(0xFFFFB547)

@Composable
fun BeamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        // Deep, slightly warm plum-black (in the spirit of Hue Essentials' #191119 splash) with
        // tonal surface steps, so cards read as layers instead of flat grey boxes.
        colorScheme = darkColorScheme(
            primary = Amber,
            onPrimary = Color(0xFF2A1A00),
            primaryContainer = Color(0xFF3D2C12),
            onPrimaryContainer = Color(0xFFFFDDB0),
            secondary = Color(0xFFE8C08A),
            secondaryContainer = Color(0xFF2E2433),
            onSecondaryContainer = Color(0xFFF1E4F0),
            background = Color(0xFF110E12),
            onBackground = Color(0xFFF3EEF3),
            surface = Color(0xFF110E12),
            onSurface = Color(0xFFF3EEF3),
            onSurfaceVariant = Color(0xFFB3A9B4),
            surfaceContainerLowest = Color(0xFF0C0A0D),
            surfaceContainerLow = Color(0xFF161218),
            surfaceContainer = Color(0xFF1C171E),
            surfaceContainerHigh = Color(0xFF241F27),
            surfaceContainerHighest = Color(0xFF2D2730),
            outline = Color(0xFF6E6470),
            outlineVariant = Color(0xFF3A333D),
        ),
        typography = BeamTypography,
        shapes = androidx.compose.material3.Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

/** Tighter, heavier headings and calmer body text than the Material defaults. */
private val BeamTypography = androidx.compose.material3.Typography().let { t ->
    val sb = androidx.compose.ui.text.font.FontWeight.SemiBold
    val md = androidx.compose.ui.text.font.FontWeight.Medium
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = sb, letterSpacing = (-0.5).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = sb, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = sb, letterSpacing = (-0.4).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = sb, letterSpacing = (-0.2).sp),
        titleLarge = t.titleLarge.copy(fontWeight = sb, letterSpacing = (-0.1).sp),
        titleMedium = t.titleMedium.copy(fontWeight = sb, letterSpacing = 0.sp),
        titleSmall = t.titleSmall.copy(fontWeight = md, letterSpacing = 0.sp),
        labelLarge = t.labelLarge.copy(fontWeight = sb, letterSpacing = 0.1.sp),
        labelMedium = t.labelMedium.copy(fontWeight = md, letterSpacing = 0.2.sp),
        bodyMedium = t.bodyMedium.copy(letterSpacing = 0.1.sp),
        bodySmall = t.bodySmall.copy(letterSpacing = 0.15.sp),
    )
}

/** Small uppercase section label, used to group content on long screens. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(
        text.uppercase(),
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

/**
 * Pill-shaped tab switcher: a soft track with a sliding highlight under the selected tab.
 * Calmer and more "app-like" than Material's outlined segmented buttons.
 */
@Composable
fun PillTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, accent: Color = Amber) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(4.dp)
    ) {
        val w = maxWidth / tabs.size
        val x by androidx.compose.animation.core.animateDpAsState(
            w * selected, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f), label = "tab",
        )
        Box(
            Modifier
                .padding(start = x)
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(19.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(19.dp))
        )
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, label ->
                val on = i == selected
                val ink by androidx.compose.animation.animateColorAsState(
                    if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "ink",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(19.dp))
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
                }
            }
        }
    }
}
