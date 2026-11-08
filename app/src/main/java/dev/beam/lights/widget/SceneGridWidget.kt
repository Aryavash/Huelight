package dev.beam.lights.widget

import android.content.Context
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
import dev.beam.lights.data.Store
import dev.beam.lights.ui.MainActivity

/** Resizable grid of every scene; one tap applies it. */
class SceneGridWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val data by Store.data.collectAsState()
            Column(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(WidgetBg).padding(8.dp)) {
                Text(
                    "Scenes",
                    modifier = GlanceModifier.padding(start = 6.dp, bottom = 4.dp).clickable(actionStartActivity<MainActivity>()),
                    style = TextStyle(color = ColorProvider(WidgetDim), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                )
                if (data.scenes.isEmpty()) {
                    Text(
                        "Save a scene in Beam to see it here",
                        modifier = GlanceModifier.padding(6.dp).clickable(actionStartActivity<MainActivity>()),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp),
                    )
                } else {
                    LazyVerticalGrid(gridCells = GridCells.Adaptive(92.dp), modifier = GlanceModifier.fillMaxSize()) {
                        items(data.scenes, itemId = { it.id.hashCode().toLong() }) { scene ->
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
                    }
                }
            }
        }
    }
}

class SceneGridWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SceneGridWidget()
}
