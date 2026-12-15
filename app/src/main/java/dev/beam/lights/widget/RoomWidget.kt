package dev.beam.lights.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.beam.lights.R
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.LiveLight
import dev.beam.lights.ble.RoomSummary
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.ble.summarize
import dev.beam.lights.data.AppData
import dev.beam.lights.data.Room
import dev.beam.lights.data.Store
import dev.beam.lights.ui.MainActivity
import kotlin.math.abs

internal val WidgetBg = Color(0xF01B171F)
internal val WidgetTrack = Color(0xFF332D39)
internal val WidgetDim = Color(0xFFB3AABB)

internal fun blend(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha,
)

internal fun inkOn(argb: Int): Color {
    val r = argb shr 16 and 0xFF; val g = argb shr 8 and 0xFF; val b = argb and 0xFF
    return if (0.299 * r + 0.587 * g + 0.114 * b > 150) Color(0xFF1A1410) else Color.White
}

/**
 * Room widget: name + live status, power button, a tappable 10-step brightness bar,
 * a warmth bar, and this room's scenes. Rows appear as the widget is resized taller.
 */
class RoomWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val data by Store.data.collectAsState()
            val live by LightController.live.collectAsState()
            val room = data.room(prefs[ROOM_KEY]) ?: data.rooms.firstOrNull()
            RoomContent(room, data, live)
        }
    }

    companion object {
        val ROOM_KEY = stringPreferencesKey("room_id")
    }
}

class RoomWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RoomWidget()
}

@Composable
private fun RoomContent(room: Room?, data: AppData, live: Map<String, LiveLight>) {
    val height = LocalSize.current.height
    // Tint the background with the room's light colour while it's on.
    val bg = room?.let { summarize(it, live) }?.takeIf { it.anyOn }?.let { blend(WidgetBg, Color(it.color), 0.22f) } ?: WidgetBg
    Column(
        modifier = GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(bg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (room == null) {
            Text(
                if (isOnLockScreen()) "Unlock and create a room in Huelight to use this widget"
                else "Create a room in Huelight to use this widget",
                modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
                style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp, textAlign = TextAlign.Center),
            )
        } else {
            val s = summarize(room, live)
            val scenes = data.scenesFor(room.id)
            val width = LocalSize.current.width

            // Power, intensity and colour are always present; layouts just get denser when small.
            if (height < 84.dp) {
                // 1 row: [power] [brightness] [colours]
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PowerButton(room, s, 38.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    Box(GlanceModifier.defaultWeight()) { BrightnessBar(room, s) }
                    Spacer(GlanceModifier.width(6.dp))
                    val n = if (width < 250.dp) 2 else 4
                    Box(GlanceModifier.width((n * 30).dp)) { ColourOrWarmth(room, s, n) }
                }
                return@Column
            }

            Header(room, s)
            var used = 44.dp
            if (height < 118.dp) {
                // 2 rows: header, then [brightness | colours]
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.defaultWeight()) { BrightnessBar(room, s) }
                    Spacer(GlanceModifier.width(8.dp))
                    val n = if (width < 250.dp) 3 else 5
                    Box(GlanceModifier.width((n * 30).dp)) { ColourOrWarmth(room, s, n) }
                }
                return@Column
            }

            Spacer(GlanceModifier.height(10.dp))
            BrightnessBar(room, s)
            used += 40.dp
            if (s.hasColor) {
                Spacer(GlanceModifier.height(8.dp))
                ColorBar(room, ((width.value - 24f) / 34f).toInt())
                used += 34.dp
            }
            if (s.hasTemp && height >= used + 32.dp) {
                Spacer(GlanceModifier.height(8.dp))
                WarmthBar(room, s)
                used += 32.dp
            }
            if (scenes.isNotEmpty() && height >= used + 42.dp) {
                Spacer(GlanceModifier.height(10.dp))
                SceneRow(scenes.map { it.id to it.name }, scenes.map { sceneColor(it) })
            }
        }
    }
}

@Composable
private fun Header(room: Room, s: RoomSummary) {
    val roomParam = actionParametersOf(WidgetKeys.room to room.id)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight().clickable(actionRunCallback<RefreshRoomAction>(roomParam))) {
            Text(
                room.name,
                maxLines = 1,
                style = TextStyle(color = ColorProvider(Color.White), fontSize = 16.sp, fontWeight = FontWeight.Medium),
            )
            Text(
                when {
                    !s.known -> "Tap to refresh"
                    s.anyOn -> "${s.brightnessPercent}%" + if (s.onCount < s.total) " · ${s.onCount}/${s.total} on" else ""
                    else -> "Off"
                },
                maxLines = 1,
                style = TextStyle(color = ColorProvider(WidgetDim), fontSize = 12.sp),
            )
        }
        PowerButton(room, s, 42.dp)
    }
}

@Composable
private fun PowerButton(room: Room, s: RoomSummary, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .background(if (s.anyOn) Color(s.color) else WidgetTrack)
            .clickable(actionRunCallback<ToggleRoomAction>(actionParametersOf(WidgetKeys.room to room.id))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_power),
            contentDescription = "Toggle ${room.name}",
            modifier = GlanceModifier.size(size * 0.52f),
            colorFilter = ColorFilter.tint(ColorProvider(if (s.anyOn) inkOn(s.color) else Color.White)),
        )
    }
}

/** Colour swatches for colour bulbs; warm→cool swatches for white-only rooms. */
@Composable
private fun ColourOrWarmth(room: Room, s: RoomSummary, count: Int) {
    if (s.hasColor) ColorBar(room, count) else WarmthBar(room, s, count)
}

/** Ten tappable segments: tap one to jump to that brightness; filled ones show the current level. */
@Composable
private fun BrightnessBar(room: Room, s: RoomSummary) {
    val filled = if (s.anyOn) brightnessToLevel(s.brightness) else 0
    val base = Color(if (s.anyOn) s.color else 0xFFFFB547.toInt())
    Row(GlanceModifier.fillMaxWidth().height(30.dp)) {
        for (i in 1..SEGMENTS) {
            val alpha = 0.45f + 0.55f * i / SEGMENTS
            Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 1.5.dp)) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(7.dp)
                        .background(if (i <= filled) base.copy(alpha = alpha) else WidgetTrack)
                        .clickable(
                            actionRunCallback<SetBrightnessAction>(
                                actionParametersOf(WidgetKeys.room to room.id, WidgetKeys.level to i)
                            )
                        ),
                ) {}
            }
        }
    }
}

/** Round colour swatches across the widget: tap to set the whole room to that colour. */
@Composable
private fun ColorBar(room: Room, maxCount: Int) {
    val count = maxCount.coerceIn(2, COLOR_STOPS.size + 1)
    Row(GlanceModifier.fillMaxWidth().height(26.dp)) {
        // First swatch: back to warm white.
        Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(
                modifier = GlanceModifier
                    .size(26.dp)
                    .cornerRadius(13.dp)
                    .background(Color(ColorMath.miredToArgb(400)))
                    .clickable(
                        actionRunCallback<SetMiredAction>(
                            actionParametersOf(WidgetKeys.room to room.id, WidgetKeys.mired to 400)
                        )
                    ),
            ) {}
        }
        COLOR_STOPS.take(count - 1).forEach { h ->
            Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = GlanceModifier
                        .size(26.dp)
                        .cornerRadius(13.dp)
                        .background(Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 0.85f, 1f))))
                        .clickable(
                            actionRunCallback<SetHueAction>(
                                actionParametersOf(WidgetKeys.room to room.id, WidgetKeys.hue to h)
                            )
                        ),
                ) {}
            }
        }
    }
}

/** Six warm→cool swatches; the one nearest the room's current temperature is highlighted. */
@Composable
private fun WarmthBar(room: Room, s: RoomSummary, count: Int = WARMTH_STOPS.size) {
    val stops = if (count >= WARMTH_STOPS.size) WARMTH_STOPS else
        List(count.coerceAtLeast(2)) { i -> WARMTH_STOPS[i * (WARMTH_STOPS.size - 1) / (count.coerceAtLeast(2) - 1)] }
    val selected = if (s.anyOn) s.mired?.let { m -> stops.minByOrNull { abs(it - m) } } else null
    Row(GlanceModifier.fillMaxWidth().height(24.dp)) {
        stops.forEach { m ->
            Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 1.5.dp)) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(12.dp)
                        .background(Color(ColorMath.miredToArgb(m)).copy(alpha = if (m == selected) 1f else 0.35f))
                        .clickable(
                            actionRunCallback<SetMiredAction>(
                                actionParametersOf(WidgetKeys.room to room.id, WidgetKeys.mired to m)
                            )
                        ),
                ) {}
            }
        }
    }
}

@Composable
private fun SceneRow(scenes: List<Pair<String, String>>, colors: List<Int>) {
    val width = LocalSize.current.width
    val max = ((width.value - 24f) / 80f).toInt().coerceAtLeast(1)
    Row(GlanceModifier.fillMaxWidth().height(32.dp)) {
        scenes.take(max).forEachIndexed { i, (id, name) ->
            Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp)) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(16.dp)
                        .background(Color(colors[i]))
                        .clickable(actionRunCallback<ApplySceneAction>(actionParametersOf(WidgetKeys.scene to id))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(inkOn(colors[i])), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                }
            }
        }
    }
}
