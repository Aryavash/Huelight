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
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.beam.lights.R
import dev.beam.lights.ble.EffectKind
import dev.beam.lights.ble.Effects
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.ble.summarize
import dev.beam.lights.data.AppData
import dev.beam.lights.data.Store
import dev.beam.lights.ui.MainActivity

/** What a Shortcut widget does when tapped. Chosen when the widget is added (and changeable later). */
enum class ShortcutKind(val label: String) {
    TOGGLE_ROOM("Turn a room on or off"),
    SCENE("Apply a scene"),
    EFFECT("Start or stop an effect"),
    ALL_OFF("Turn every light off"),
    ALL_ON("Turn every light on"),
}

/**
 * Shortcut widget: one button that does exactly one thing you pick, e.g. "Bedroom on/off",
 * "Movie night" scene, "Fireplace in the living room", or "Everything off".
 */
class ShortcutWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val data by Store.data.collectAsState()
            val live by LightController.live.collectAsState()
            val running by Effects.running.collectAsState()
            val kind = prefs[KIND]?.let { runCatching { ShortcutKind.valueOf(it) }.getOrNull() }
            ShortcutContent(kind, prefs[TARGET], prefs[EFFECT], data, live, running.keys)
        }
    }

    companion object {
        val KIND = stringPreferencesKey("kind")
        val TARGET = stringPreferencesKey("target")
        val EFFECT = stringPreferencesKey("effect")
    }
}

class ShortcutWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShortcutWidget()
}

private object ShortcutKeys {
    val kind = ActionParameters.Key<String>("sk_kind")
    val target = ActionParameters.Key<String>("sk_target")
    val effect = ActionParameters.Key<String>("sk_effect")
}

@Composable
private fun ShortcutContent(
    kind: ShortcutKind?, target: String?, effect: String?,
    data: AppData, live: Map<String, dev.beam.lights.ble.LiveLight>, runningRooms: Set<String>,
) {
    val base = widgetBase(data.widgets.transparent)
    // Work out label, colour and "is it on" for whatever this shortcut does.
    val room = data.room(target)
    val scene = data.scene(target)
    val effectKind = effect?.let { runCatching { EffectKind.valueOf(it) }.getOrNull() }
    val (title, subtitle, colour, active) = when (kind) {
        ShortcutKind.TOGGLE_ROOM -> room?.let {
            val s = summarize(it, live)
            Quad(it.name, if (s.anyOn) "On · ${s.brightnessPercent}%" else "Off", if (s.anyOn) s.color else null, s.anyOn)
        }
        ShortcutKind.SCENE -> scene?.let { Quad(it.name, data.room(it.roomId)?.name ?: "Scene", sceneColor(it), true) }
        ShortcutKind.EFFECT -> room?.let {
            val on = it.id in runningRooms
            Quad(effectKind?.label ?: "Effect", it.name + if (on) " · playing" else "", if (on) 0xFFFF6F91.toInt() else null, on)
        }
        ShortcutKind.ALL_OFF -> Quad("All off", "Every light", null, false)
        ShortcutKind.ALL_ON -> Quad("All on", "Every light", 0xFFFFB547.toInt(), true)
        null -> null
    } ?: Quad("Set up", "Long-press → reconfigure", null, false)

    val bg = colour?.let { if (data.widgets.transparent) Color(it).copy(alpha = 0.55f) else Color(it) } ?: base
    val ink = colour?.let { inkOn(it) } ?: Color.White
    val action = if (kind == null) actionStartActivity<MainActivity>() else actionRunCallback<RunShortcutAction>(
        actionParametersOf(
            ShortcutKeys.kind to kind.name,
            ShortcutKeys.target to (target ?: ""),
            ShortcutKeys.effect to (effect ?: ""),
        )
    )
    val small = LocalSize.current.height < 90.dp
    Column(
        GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(bg).padding(10.dp).clickable(action),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(if (kind == ShortcutKind.SCENE || kind == ShortcutKind.EFFECT) R.drawable.ic_bulb else R.drawable.ic_power),
            contentDescription = title,
            modifier = GlanceModifier.size(if (small) 20.dp else 26.dp),
            colorFilter = ColorFilter.tint(ColorProvider(ink.copy(alpha = if (active) 1f else 0.85f))),
        )
        Spacer(GlanceModifier.height(4.dp))
        Text(
            title, maxLines = 1,
            style = TextStyle(color = ColorProvider(ink), fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        )
        if (!small) Text(
            subtitle, maxLines = 1,
            style = TextStyle(color = ColorProvider(ink.copy(alpha = 0.7f)), fontSize = 11.sp, textAlign = TextAlign.Center),
        )
    }
}

private data class Quad(val title: String, val subtitle: String, val colour: Int?, val active: Boolean)

class RunShortcutAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val data = Store.data.value
        val kind = parameters[ShortcutKeys.kind]?.let { runCatching { ShortcutKind.valueOf(it) }.getOrNull() } ?: return
        val target = parameters[ShortcutKeys.target]
        when (kind) {
            ShortcutKind.TOGGLE_ROOM -> data.room(target)?.let { LightController.toggleRoom(it) }
            ShortcutKind.SCENE -> data.scene(target)?.let { LightController.applyScene(it) }
            ShortcutKind.EFFECT -> data.room(target)?.let { room ->
                val k = parameters[ShortcutKeys.effect]?.let { runCatching { EffectKind.valueOf(it) }.getOrNull() } ?: return
                if (Effects.runningIn(room.id) != null) Effects.stop(room.id) else Effects.start(room, k)
            }
            ShortcutKind.ALL_OFF -> LightController.setPower(data.lights.map { it.address }, false)
            ShortcutKind.ALL_ON -> LightController.setPower(data.lights.map { it.address }, true)
        }
    }
}
