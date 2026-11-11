package dev.beam.lights.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import dev.beam.lights.ble.ColorMath
import dev.beam.lights.ble.LightController
import dev.beam.lights.data.Store

object WidgetKeys {
    val room = ActionParameters.Key<String>("room")
    val scene = ActionParameters.Key<String>("scene")
    val level = ActionParameters.Key<Int>("level")
    val mired = ActionParameters.Key<Int>("mired")
    val hue = ActionParameters.Key<Float>("hue")
}

/**
 * True when the widget host placed this widget on the lock screen (keyguard). Hosts that follow the
 * platform API (AOSP lock screen widgets, One UI where supported) report this via the host-category option.
 *
 * Lock-screen rule: every control must be an [actionRunCallback] outside a lazy list. Those are broadcasts and
 * run without unlocking. Lazy-list items and activity launches go through an activity and prompt for unlock.
 */
@androidx.compose.runtime.Composable
internal fun isOnLockScreen(): Boolean =
    androidx.glance.appwidget.LocalAppWidgetOptions.current.getInt(
        android.appwidget.AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, -1,
    ) == android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD

/** Colour swatches on the widget (hue in degrees). */
val COLOR_STOPS = listOf(0f, 25f, 50f, 130f, 190f, 225f, 275f, 320f)

class ToggleRoomAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap ToggleRoom")
        val room = Store.data.value.room(parameters[WidgetKeys.room]) ?: return
        LightController.toggleRoom(room)
    }
}

/** Brightness bar segment tapped: level is 1..SEGMENTS. */
class SetBrightnessAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap SetBrightness")
        val room = Store.data.value.room(parameters[WidgetKeys.room]) ?: return
        val level = parameters[WidgetKeys.level] ?: return
        LightController.setBrightness(room.lights, levelToBrightness(level))
    }
}

class SetMiredAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap SetMired")
        val room = Store.data.value.room(parameters[WidgetKeys.room]) ?: return
        val mired = parameters[WidgetKeys.mired] ?: return
        LightController.setMired(room.lights, mired)
    }
}

class SetHueAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap SetHue")
        val room = Store.data.value.room(parameters[WidgetKeys.room]) ?: return
        val hue = parameters[WidgetKeys.hue] ?: return
        val (x, y) = ColorMath.hueToXy(hue)
        LightController.setXy(room.lights, x, y)
    }
}

class ApplySceneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap ApplyScene")
        val scene = Store.data.value.scene(parameters[WidgetKeys.scene]) ?: return
        LightController.applyScene(scene)
    }
}

class RefreshRoomAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "tap RefreshRoom")
        val room = Store.data.value.room(parameters[WidgetKeys.room]) ?: return
        LightController.refresh(room.lights)
    }
}

const val SEGMENTS = 10

fun levelToBrightness(level: Int) = (level * 254 / SEGMENTS).coerceIn(1, 254)

/** Number of filled segments for a brightness 1..254. */
fun brightnessToLevel(brightness: Int) = ((brightness * SEGMENTS + 127) / 254).coerceIn(1, SEGMENTS)

/** Warm → cool stops on the widget's warmth bar. */
val WARMTH_STOPS = listOf(454, 400, 345, 290, 220, 153)
