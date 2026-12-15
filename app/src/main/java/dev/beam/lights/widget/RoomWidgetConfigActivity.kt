package dev.beam.lights.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import dev.beam.lights.data.Store
import dev.beam.lights.ui.BeamTheme
import kotlinx.coroutines.launch

/** Lets you pick which room a Room widget controls (also reachable later via long-press → reconfigure). */
class RoomWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            BeamTheme {
                val data by Store.data.collectAsState()
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding().padding(24.dp)) {
                        Text("Which room?", style = MaterialTheme.typography.headlineSmall)
                        if (data.rooms.isEmpty()) {
                            Text(
                                "You have no rooms yet. Open Huelight, pair lights and create a room first.",
                                Modifier.padding(top = 16.dp),
                            )
                        }
                        data.rooms.forEach { room ->
                            Text(
                                room.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        lifecycleScope.launch {
                                            val glanceId = GlanceAppWidgetManager(this@RoomWidgetConfigActivity)
                                                .getGlanceIdBy(widgetId)
                                            updateAppWidgetState(this@RoomWidgetConfigActivity, glanceId) {
                                                it[RoomWidget.ROOM_KEY] = room.id
                                            }
                                            RoomWidget().update(this@RoomWidgetConfigActivity, glanceId)
                                            setResult(RESULT_OK, result)
                                            finish()
                                        }
                                    }
                                    .padding(vertical = 16.dp),
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
