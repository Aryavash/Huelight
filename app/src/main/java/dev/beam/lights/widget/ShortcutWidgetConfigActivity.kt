package dev.beam.lights.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import dev.beam.lights.ble.EffectKind
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.data.Store
import dev.beam.lights.ui.BeamTheme
import dev.beam.lights.ui.SectionLabel
import kotlinx.coroutines.launch

/** Set up a Shortcut widget: choose what it does, then which room / scene / effect. */
class ShortcutWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        fun save(kind: ShortcutKind, target: String? = null, effect: EffectKind? = null) = lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@ShortcutWidgetConfigActivity).getGlanceIdBy(widgetId)
            updateAppWidgetState(this@ShortcutWidgetConfigActivity, glanceId) {
                it[ShortcutWidget.KIND] = kind.name
                if (target != null) it[ShortcutWidget.TARGET] = target else it.remove(ShortcutWidget.TARGET)
                if (effect != null) it[ShortcutWidget.EFFECT] = effect.name else it.remove(ShortcutWidget.EFFECT)
            }
            ShortcutWidget().update(this@ShortcutWidgetConfigActivity, glanceId)
            setResult(RESULT_OK, result)
            finish()
        }

        setContent {
            BeamTheme {
                val data by Store.data.collectAsState()
                var kind by rememberSaveable { mutableStateOf<ShortcutKind?>(null) }
                var effectRoom by rememberSaveable { mutableStateOf<String?>(null) }
                BackHandler(enabled = kind != null) { if (effectRoom != null) effectRoom = null else kind = null }

                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            when {
                                kind == null -> "What should this button do?"
                                kind == ShortcutKind.SCENE -> "Which scene?"
                                effectRoom != null -> "Which effect?"
                                else -> "Which room?"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            "A Shortcut widget is one button on your home screen that does exactly one thing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        when {
                            kind == null -> ShortcutKind.entries.forEach { k ->
                                Choice(k.label, null) {
                                    when (k) {
                                        ShortcutKind.ALL_OFF, ShortcutKind.ALL_ON -> save(k)
                                        else -> kind = k
                                    }
                                }
                            }
                            kind == ShortcutKind.SCENE -> {
                                if (data.scenes.isEmpty()) Empty("No scenes yet. Save one in Huelight first.")
                                data.rooms.forEach { r ->
                                    val scenes = data.scenesFor(r.id)
                                    if (scenes.isNotEmpty()) {
                                        SectionLabel(r.name)
                                        scenes.forEach { sc -> Choice(sc.name, Color(sceneColor(sc))) { save(ShortcutKind.SCENE, sc.id) } }
                                    }
                                }
                            }
                            kind == ShortcutKind.EFFECT && effectRoom != null -> EffectKind.entries.forEach { e ->
                                Choice(e.label, null, e.blurb) { save(ShortcutKind.EFFECT, effectRoom, e) }
                            }
                            else -> {
                                if (data.rooms.isEmpty()) Empty("No rooms yet. Create one in Huelight first.")
                                data.rooms.forEach { r ->
                                    Choice(r.name, null) {
                                        if (kind == ShortcutKind.EFFECT) effectRoom = r.id else save(ShortcutKind.TOGGLE_ROOM, r.id)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(title: String, dot: Color?, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Empty(text: String) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
