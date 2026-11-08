package dev.beam.lights.ble

import dev.beam.lights.data.LightState
import dev.beam.lights.data.Room
import dev.beam.lights.data.Scene

/** Aggregated state of a room, for cards, widgets and tiles. */
data class RoomSummary(
    val known: Boolean,
    val anyOn: Boolean,
    val onCount: Int,
    val total: Int,
    /** 1..254, average over lights that are on (or all known if none on). */
    val brightness: Int,
    /** Average mired over lights that are on, if any have one. */
    val mired: Int?,
    /** ARGB display colour of the room's lit lights. */
    val color: Int,
    val connected: Int,
    val hasTemp: Boolean,
    val hasColor: Boolean,
) {
    val brightnessPercent: Int get() = ((brightness - 1) * 100f / 253f).toInt().coerceIn(1, 100)
}

fun displayColor(st: LightState): Int = when {
    st.x != null && st.y != null -> {
        val (r, g, b) = ColorMath.xyToRgb(st.x, st.y)
        (0xFF shl 24) or ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
    }
    st.mired != null -> ColorMath.miredToArgb(st.mired)
    else -> 0xFFFFD9A0.toInt()
}

fun summarize(room: Room, live: Map<String, LiveLight>): RoomSummary {
    val lights = room.lights.mapNotNull { live[it] }
    val states = lights.mapNotNull { it.state }
    val on = states.filter { it.on }
    val basis = on.ifEmpty { states }
    val colors = on.map { displayColor(it) }
    val avgColor = if (colors.isEmpty()) 0xFF55505C.toInt() else {
        val r = colors.sumOf { it shr 16 and 0xFF } / colors.size
        val g = colors.sumOf { it shr 8 and 0xFF } / colors.size
        val b = colors.sumOf { it and 0xFF } / colors.size
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    val mireds = on.mapNotNull { it.mired }
    return RoomSummary(
        known = states.isNotEmpty(),
        anyOn = on.isNotEmpty(),
        onCount = on.size,
        total = room.lights.size,
        brightness = if (basis.isEmpty()) 254 else basis.sumOf { it.brightness } / basis.size,
        mired = if (mireds.isEmpty()) null else mireds.sum() / mireds.size,
        color = avgColor,
        connected = lights.count { it.conn == ConnState.CONNECTED },
        hasTemp = room.lights.any { live[it]?.hasTemp != false },
        hasColor = room.lights.any { live[it]?.hasColor != false },
    )
}

/** Display colour of a scene: the average of its lit lights. */
fun sceneColor(scene: Scene): Int {
    val colors = scene.entries.filter { it.state.on }.map { displayColor(it.state) }
    if (colors.isEmpty()) return 0xFF3A3540.toInt()
    val r = colors.sumOf { it shr 16 and 0xFF } / colors.size
    val g = colors.sumOf { it shr 8 and 0xFF } / colors.size
    val b = colors.sumOf { it and 0xFF } / colors.size
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
