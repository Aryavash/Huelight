package dev.beam.lights.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.HueGatt
import dev.beam.lights.data.LightState
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class WheelMode { COLOR, WHITE }

/** A light's marker on the wheel. [pos] is in unit-circle coordinates (-1..1, y down). */
data class WheelPin(val id: String, val color: Color, val pos: Offset, val selected: Boolean = false)

// ---- conversions between light state and wheel position ----

fun colorPos(st: LightState): Offset? {
    if (st.x == null || st.y == null) return null
    val (r, g, b) = ColorMath.xyToRgb(st.x, st.y)
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsv)
    val a = Math.toRadians(hsv[0].toDouble())
    return Offset((hsv[1] * cos(a)).toFloat(), (hsv[1] * sin(a)).toFloat())
}

/** Hue (degrees) and saturation (0..1) at a wheel position. */
fun posToHueSat(p: Offset): Pair<Float, Float> {
    var deg = Math.toDegrees(atan2(p.y, p.x).toDouble()).toFloat()
    if (deg < 0) deg += 360f
    return deg to hypot(p.x, p.y).coerceIn(0f, 1f)
}

fun whitePos(mired: Int, index: Int, count: Int): Offset {
    val t = (mired - HueGatt.MIRED_COOL).toFloat() / (HueGatt.MIRED_WARM - HueGatt.MIRED_COOL)
    val y = (t * 2f - 1f).coerceIn(-0.92f, 0.92f)
    // spread several lights horizontally so their pins don't stack
    val x = if (count <= 1) 0f else (-0.45f + 0.9f * index / (count - 1)) * (1 - y * y).coerceAtLeast(0f)
    return Offset(x, y)
}

fun posToMired(p: Offset): Int {
    val t = ((p.y + 1f) / 2f).coerceIn(0f, 1f)
    return (HueGatt.MIRED_COOL + t * (HueGatt.MIRED_WARM - HueGatt.MIRED_COOL)).toInt()
}

private fun Offset.clampToUnit(): Offset {
    val d = hypot(x, y)
    return if (d <= 1f) this else Offset(x / d, y / d)
}

/**
 * Colour or white wheel with one draggable pin per light. Dragging a pin reports its new
 * position through [onMove]; tapping the wheel moves the selected pin (or all, when [linked]).
 * Pins follow the finger locally while dragging so remote updates never make them jump.
 */
@Composable
fun ColorWheel(
    mode: WheelMode,
    pins: List<WheelPin>,
    linked: Boolean,
    onMove: (ids: List<String>, pos: Offset) -> Unit,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentPins by rememberUpdatedState(pins)
    val currentLinked by rememberUpdatedState(linked)
    val dragging = remember { mutableStateMapOf<String, Offset>() }
    var active by remember { mutableStateOf<String?>(null) }

    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(mode) {
                val radius = size.width / 2f
                fun toUnit(o: Offset) = Offset((o.x - radius) / radius, (o.y - radius) / radius).clampToUnit()
                fun targets(id: String) = if (currentLinked) currentPins.map { it.id } else listOf(id)

                detectDragGestures(
                    onDragStart = { start ->
                        val u = toUnit(start)
                        val nearest = currentPins.minByOrNull { (it.pos - u).getDistance() }
                        active = nearest?.id
                        nearest?.let { onSelect(it.id) }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val id = active ?: return@detectDragGestures
                        val u = toUnit(change.position)
                        targets(id).forEach { dragging[it] = u }
                        onMove(targets(id), u)
                    },
                    onDragEnd = { dragging.clear(); active = null },
                    onDragCancel = { dragging.clear(); active = null },
                )
            }
            .pointerInput(mode) {
                val radius = size.width / 2f
                detectTapGestures { tap ->
                    val u = Offset((tap.x - radius) / radius, (tap.y - radius) / radius).clampToUnit()
                    val sel = currentPins.firstOrNull { it.selected } ?: currentPins.firstOrNull() ?: return@detectTapGestures
                    val ids = if (currentLinked) currentPins.map { it.id } else listOf(sel.id)
                    onMove(ids, u)
                }
            }
    ) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        when (mode) {
            WheelMode.COLOR -> {
                drawCircle(
                    brush = Brush.sweepGradient(
                        (0..12).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 30f, 1f, 1f))) },
                        center = c,
                    ),
                    radius = r, center = c,
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center = c, radius = r),
                    radius = r, center = c,
                )
            }
            WheelMode.WHITE -> {
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(ColorMath.miredToArgb(HueGatt.MIRED_COOL)),
                            Color(ColorMath.miredToArgb(300)),
                            Color(ColorMath.miredToArgb(HueGatt.MIRED_WARM)),
                        ),
                        startY = c.y - r, endY = c.y + r,
                    ),
                    radius = r, center = c,
                )
            }
        }

        // pins: selected one drawn last and larger
        pins.sortedBy { it.selected }.forEach { pin ->
            val p = dragging[pin.id] ?: pin.pos
            val at = Offset(c.x + p.x * r, c.y + p.y * r)
            val pr = if (pin.selected) 22.dp.toPx() else 17.dp.toPx()
            drawCircle(Color.Black.copy(alpha = 0.28f), pr + 3.dp.toPx(), at + Offset(0f, 2.dp.toPx()))
            drawCircle(Color.White, pr, at)
            drawCircle(pin.color, pr - 4.dp.toPx(), at)
            if (pin.selected) drawCircle(Color.Black.copy(alpha = 0.15f), pr - 4.dp.toPx(), at, style = Stroke(1.dp.toPx()))
        }
    }
}

/**
 * Thick full-width brightness bar: drag or tap anywhere to set; fill uses the lights' colours.
 * [value] is 0..1.
 */
@Composable
fun PillSlider(
    value: Float,
    onChange: (Float) -> Unit,
    fill: Brush,
    modifier: Modifier = Modifier,
    label: String? = null,
    height: androidx.compose.ui.unit.Dp = 48.dp,
) {
    var local by remember { mutableStateOf<Float?>(null) }
    val shown = (local ?: value).coerceIn(0.02f, 1f)
    val change by rememberUpdatedState(onChange)

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(Color.White.copy(alpha = 0.10f))
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val v = (o.x / size.width).coerceIn(0.01f, 1f)
                    change(v)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> local = (o.x / size.width).coerceIn(0.01f, 1f) },
                    onHorizontalDrag = { ch, _ ->
                        ch.consume()
                        val v = (ch.position.x / size.width).coerceIn(0.01f, 1f)
                        local = v
                        change(v)
                    },
                    onDragEnd = { local = null },
                    onDragCancel = { local = null },
                )
            },
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown)
                .clip(RoundedCornerShape(height / 2))
                .background(fill)
        )
        Text(
            label ?: "${(shown * 100).toInt()}%",
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 18.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

/** Gradient brush across a list of colours (repeats a single colour). */
fun lightsBrush(colors: List<Color>, fallback: Color = Amber): Brush {
    val cs = colors.ifEmpty { listOf(fallback) }
    return Brush.horizontalGradient(if (cs.size == 1) listOf(cs[0].copy(alpha = 0.75f), cs[0]) else cs)
}
