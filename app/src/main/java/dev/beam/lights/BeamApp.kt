package dev.beam.lights

import android.app.Application
import android.content.Context
import dev.beam.lights.ble.Effects
import dev.beam.lights.ble.LightController
import dev.beam.lights.data.Store
import dev.beam.lights.tile.BeamTiles
import dev.beam.lights.widget.RoomWidget
import dev.beam.lights.widget.SceneGridWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class BeamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        android.util.Log.d(dev.beam.lights.ble.Perf.TAG, "process start")
        Store.init(this)
        LightController.init(this)
        WidgetSync.start(this)
    }
}

/** Pushes light/state changes out to widgets and Quick Settings tiles. */
object WidgetSync {
    /** Set while the app is on screen: then widgets can refresh lazily (slider drags fire a lot). */
    @Volatile var appVisible = false

    fun start(context: Context) {
        val app = context.applicationContext
        LightController.scope.launch {
            combine(Store.data, LightController.live) { d, l -> d to l }
                .drop(1) // widgets already render current data when the process starts
                .debounce { if (Effects.running.value.isNotEmpty()) 0L else if (appVisible) 300L else 40L }
                .conflate()
                .collect {
                    refreshAll(app)
                    // An effect changes the bulbs several times a second: redraw at most every 2 s meanwhile.
                    if (Effects.running.value.isNotEmpty()) delay(2_000)
                }
        }
    }

    suspend fun refreshAll(context: Context) {
        val t0 = dev.beam.lights.ble.Perf.now()
        runCatching { RoomWidget().updateAll(context) }
        runCatching { SceneGridWidget().updateAll(context) }
        runCatching { dev.beam.lights.widget.ShortcutWidget().updateAll(context) }
        BeamTiles.requestAll(context)
        dev.beam.lights.ble.Perf.log("widgets redrawn", t0)
        dev.beam.lights.wear.WearSync.publish(context)
    }
}
