package dev.beam.lights.wear

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.summarize
import dev.beam.lights.data.Store
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// ---- protocol shared with the watch app (keep in sync with wear/.../WatchProtocol.kt) ----

/** Room status as the watch sees it. */
@Serializable
data class WatchRoom(
    val id: String,
    val name: String,
    val on: Boolean,
    val brightness: Int,   // 1..254
    val color: Int,        // ARGB of lit lights
    val known: Boolean,
    val onCount: Int,
    val total: Int,
)

/**
 * A command from the watch. action: "toggle" | "power" (value 0/1) | "bri" (value 1..254)
 * | "hue" (value degrees 0..359) | "ct" (value mireds 153..454).
 */
@Serializable
data class WatchCmd(val action: String, val room: String, val value: Int = 0)

object WearPaths {
    const val ROOMS = "/beam/rooms"
    const val CMD = "/beam/cmd"
    const val SYNC = "/beam/sync"
}

internal val wearJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Publishes room status for the watch. Data items only propagate when the content changes. */
object WearSync {
    fun snapshot(): List<WatchRoom> {
        val d = Store.data.value
        val live = LightController.live.value
        return d.rooms.map { r ->
            val s = summarize(r, live)
            WatchRoom(r.id, r.name, s.anyOn, s.brightness, s.color, s.known, s.onCount, s.total)
        }
    }

    suspend fun publish(context: Context) {
        runCatching {
            val req = PutDataMapRequest.create(WearPaths.ROOMS).apply {
                dataMap.putString("rooms", wearJson.encodeToString(snapshot()))
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(req).await()
        }
    }
}

/** Receives commands from the watch; Android starts the app for it even if it's closed. */
class PhoneWearService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WearPaths.CMD -> {
                val cmd = runCatching { wearJson.decodeFromString<WatchCmd>(String(event.data)) }.getOrNull() ?: return
                val room = Store.data.value.room(cmd.room) ?: return
                // Runs on a binder worker thread, so blocking here is fine.
                runBlocking {
                    withTimeoutOrNull(12_000) {
                        when (cmd.action) {
                            "toggle" -> LightController.toggleRoom(room)
                            "power" -> LightController.setPower(room.lights, cmd.value != 0)
                            "bri" -> LightController.setBrightness(room.lights, cmd.value.coerceIn(1, 254))
                            "hue" -> dev.beam.lights.ble.ColorMath.hueToXy(cmd.value.toFloat())
                                .let { (x, y) -> LightController.setXy(room.lights, x, y) }
                            "ct" -> LightController.setMired(room.lights, cmd.value)
                        }
                    }
                    WearSync.publish(this@PhoneWearService)
                }
            }
            WearPaths.SYNC -> runBlocking { WearSync.publish(this@PhoneWearService) }
        }
    }
}
