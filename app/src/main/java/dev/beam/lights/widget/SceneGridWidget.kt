package dev.beam.lights.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.GridCells
import androidx.glance.appwidget.lazy.LazyVerticalGrid
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.LocalSize
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.beam.lights.ble.sceneColor
import dev.beam.lights.data.AppData
import dev.beam.lights.data.Scene
import dev.beam.lights.data.Store
import dev.beam.lights.ui.MainActivity

/** Resizable grid of every scene; one tap applies it. */
class SceneGridWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val all by Store.data.collectAsState()
            // Only the scenes picked in Settings → Widgets (all of them if none were picked), in that order.
            val picked = all.widgets.sceneIds.mapNotNull { all.scene(it) }
            val data = if (picked.isEmpty()) all else all.copy(scenes = picked)
            Column(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(widgetBase(all.widgets.transparent)).padding(8.dp)) {
                Text(
                    "Scenes",
                    modifier = GlanceModifier.padding(start = 6.dp, bottom = 4.dp).clickable(actionStartActivity<MainActivity>()),
                    style = TextStyle(color = ColorProvider(WidgetDim), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                )
                if (data.scenes.isEmpty()) {
                    Text(
                        "Save a scene in Huelight to see it here",
                        modifier = GlanceModifier.padding(6.dp).clickable(actionStartActivity<MainActivity>()),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp),
                    )
                } else if (isOnLockScreen()) {
                    // Lazy-grid taps go through Glance's trampoline activity, which would demand an unlock.
                    // A static grid uses direct broadcasts, so scenes apply straight from the lock screen.
                    StaticSceneGrid(data)
                } else {
                    LazyVerticalGrid(gridCells = GridCells.Adaptive(92.dp), modifier = GlanceModifier.fillMaxSize()) {
                        items(data.scenes, itemId = { it.id.hashCode().toLong() }) { scene ->
                            SceneTile(scene, data)
                        }
                    }
                }
            }
        }
    }
}

/** Non-scrolling grid holding as many scenes as fit (Glance allows at most 10 children per row/column). */
@Composable
private fun StaticSceneGrid(data: AppData) {
    val size = LocalSize.current
    val cols = ((size.width.value - 16f) / 92f).toInt().coerceIn(1, 10)
    val rows = ((size.height.value - 36f) / 64f).toInt().coerceIn(1, 9)
    Column(GlanceModifier.fillMaxSize()) {
        data.scenes.take(cols * rows).chunked(cols).forEach { line ->
            Row(GlanceModifier.fillMaxWidth()) {
                line.forEach { scene -> Box(GlanceModifier.defaultWeight()) { SceneTile(scene, data) } }
                repeat(cols - line.size) { Spacer(GlanceModifier.defaultWeight()) }
            }
        }
    }
}

@Composable
private fun SceneTile(scene: Scene, data: AppData) {
    val c = sceneColor(scene)
    Box(GlanceModifier.padding(3.dp)) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(58.dp)
                .cornerRadius(16.dp)
                .background(Color(c))
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .clickable(
                    actionRunCallback<ApplySceneAction>(actionParametersOf(WidgetKeys.scene to scene.id))
                ),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                scene.name,
                maxLines = 1,
                style = TextStyle(color = ColorProvider(inkOn(c)), fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
            Spacer(GlanceModifier.height(1.dp))
            Text(
                data.room(scene.roomId)?.name ?: "",
                maxLines = 1,
                style = TextStyle(color = ColorProvider(inkOn(c).copy(alpha = 0.7f)), fontSize = 11.sp),
            )
        }
    }
}

class SceneGridWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SceneGridWidget()
}
