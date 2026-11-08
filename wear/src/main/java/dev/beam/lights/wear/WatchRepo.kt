package dev.beam.lights.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// ---- protocol shared with the phone app (keep in sync with app/.../wear/WearSync.kt) ----

@Serializable
data class WatchRoom(
    val id: String,
    val name: String,
    val on: Boolean,
    val brightness: Int,
    val color: Int,
    val known: Boolean,
    val onCount: Int,
    val total: Int,
) {
    val percent: Int get() = ((brightness - 1) * 100f / 253f).toInt().coerceIn(1, 100)
}

@Serializable
data class WatchCmd(val action: String, val room: String, val value: Int = 0)

object WearPaths {
    const val ROOMS = "/beam/rooms"
    const val CMD = "/beam/cmd"
    const val SYNC = "/beam/sync"
}

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/**
 * Room status (synced from the phone) and commands (sent to the phone).
 * Changes are applied optimistically so the watch UI reacts instantly.
 */
object WatchRepo {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _rooms = MutableStateFlow<List<WatchRoom>>(emptyList())
    val rooms: StateFlow<List<WatchRoom>> = _rooms.asStateFlow()

    /** null = still checking, false = no phone reachable. */
    private val _phone = MutableStateFlow<Boolean?>(null)
    val phoneConnected: StateFlow<Boolean?> = _phone.asStateFlow()

    private var nodes: List<Node> = emptyList()
    private var nodesAt = 0L

    private val listener = DataClient.OnDataChangedListener { events ->
        events.forEach { e ->
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WearPaths.ROOMS) {
                parse(DataMapItem.fromDataItem(e.dataItem).dataMap.getString("rooms"))
            }
        }
    }

    internal fun parse(text: String?) {
        text ?: return
        runCatching { json.decodeFromString<List<WatchRoom>>(text) }.onSuccess { _rooms.value = it }
    }

    /** Loads the last synced room status (for the tile, which may run without the app open). */
    suspend fun loadOnce(context: Context) {
        if (_rooms.value.isNotEmpty()) return
        runCatching {
            val uri = Uri.Builder().scheme("wear").path(WearPaths.ROOMS).build()
            val items = Wearable.getDataClient(context.applicationContext).getDataItems(uri).await()
            items.forEach { parse(DataMapItem.fromDataItem(it).dataMap.getString("rooms")) }
            items.release()
        }
    }

    /**
     * Sends a command and waits until it's handed to the phone (used by the tile), applying the
     * expected result locally first so the tile redraws with it immediately.
     */
    suspend fun commandNow(context: Context, roomId: String, action: String, value: Int) {
        patch(roomId) { r ->
            when (action) {
                "power" -> r.copy(on = value != 0, known = true)
                "bri" -> r.copy(on = true, brightness = value.coerceIn(1, 254), known = true)
                "hue" -> r.copy(on = true, known = true, color = android.graphics.Color.HSVToColor(floatArrayOf(value.toFloat(), 0.85f, 1f)))
                "ct" -> r.copy(on = true, known = true, color = miredColor(value))
                else -> r
            }
        }
        send(context.applicationContext, WearPaths.CMD, json.encodeToString(WatchCmd(action, roomId, value)).toByteArray())
    }

    /** Approximate display colour of a white temperature (153 cool … 454 warm). */
    fun miredColor(mired: Int): Int {
        val t = ((mired - 153f) / (454f - 153f)).coerceIn(0f, 1f)
        val r = (0xDD + (0xFF - 0xDD) * t).toInt()
        val g = (0xE8 + (0xB0 - 0xE8) * t).toInt()
        val b = (0xFF + (0x5C - 0xFF) * t).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Toggle and wait until the message has been handed to the phone (used by the tile). */
    suspend fun toggleNow(context: Context, room: WatchRoom) {
        val on = !room.on
        patch(room.id) { it.copy(on = on, known = true) }
        send(context.applicationContext, WearPaths.CMD, json.encodeToString(WatchCmd("power", room.id, if (on) 1 else 0)).toByteArray())
    }

    fun start(context: Context) {
        val app = context.applicationContext
        Wearable.getDataClient(app).addListener(listener)
        scope.launch {
            // Last known status, available instantly even before the phone answers.
            runCatching {
                val uri = Uri.Builder().scheme("wear").path(WearPaths.ROOMS).build()
                val items = Wearable.getDataClient(app).getDataItems(uri).await()
                items.forEach { parse(DataMapItem.fromDataItem(it).dataMap.getString("rooms")) }
                items.release()
            }
            send(app, WearPaths.SYNC, ByteArray(0))
        }
    }

    fun stop(context: Context) {
        Wearable.getDataClient(context.applicationContext).removeListener(listener)
    }

    private suspend fun phoneNodes(context: Context): List<Node> {
        val now = System.currentTimeMillis()
        if (nodes.isEmpty() || now - nodesAt > 30_000) {
            nodes = runCatching { Wearable.getNodeClient(context).connectedNodes.await() }.getOrDefault(emptyList())
            nodesAt = now
        }
        _phone.value = nodes.isNotEmpty()
        return nodes
    }

    private suspend fun send(context: Context, path: String, data: ByteArray) {
        val client = Wearable.getMessageClient(context)
        val targets = phoneNodes(context)
        var sent = false
        targets.forEach { n -> if (runCatching { client.sendMessage(n.id, path, data).await() }.isSuccess) sent = true }
        if (!sent && targets.isNotEmpty()) {
            nodesAt = 0 // stale node list: retry once with a fresh one
            phoneNodes(context).forEach { n -> runCatching { client.sendMessage(n.id, path, data).await() } }
        }
    }

    private fun command(context: Context, cmd: WatchCmd) {
        val app = context.applicationContext
        scope.launch { send(app, WearPaths.CMD, json.encodeToString(cmd).toByteArray()) }
    }

    private fun patch(id: String, f: (WatchRoom) -> WatchRoom) =
        _rooms.update { list -> list.map { if (it.id == id) f(it) else it } }

    fun toggle(context: Context, room: WatchRoom) {
        val on = !room.on
        patch(room.id) { it.copy(on = on, known = true) }
        command(context, WatchCmd("power", room.id, if (on) 1 else 0))
    }

    // Brightness: update instantly, send at most every 150 ms, always ending on the last value.
    private val pendingBri = mutableMapOf<String, Int>()
    private val briJobs = mutableMapOf<String, Job>()

    fun setBrightness(context: Context, roomId: String, brightness: Int) {
        val b = brightness.coerceIn(1, 254)
        patch(roomId) { it.copy(on = true, brightness = b, known = true) }
        synchronized(pendingBri) {
            pendingBri[roomId] = b
            if (briJobs[roomId]?.isActive == true) return
            briJobs[roomId] = scope.launch {
                while (true) {
                    val next = synchronized(pendingBri) { pendingBri.remove(roomId) } ?: break
                    send(context.applicationContext, WearPaths.CMD, json.encodeToString(WatchCmd("bri", roomId, next)).toByteArray())
                    delay(150)
                }
            }
        }
    }

    /** Changes brightness by [deltaPercent] (bezel / crown / buttons). */
    fun nudge(context: Context, roomId: String, deltaPercent: Int) {
        val r = _rooms.value.firstOrNull { it.id == roomId } ?: return
        val currentPct = if (r.on) r.percent else 0
        val pct = (currentPct + deltaPercent).coerceIn(0, 100)
        if (pct == 0) {
            if (r.on) toggle(context, r)
        } else {
            setBrightness(context, roomId, (pct * 253 / 100 + 1))
        }
    }
}
