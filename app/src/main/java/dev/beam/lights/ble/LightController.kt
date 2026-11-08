package dev.beam.lights.ble

import android.content.Context
import dev.beam.lights.data.LightState
import dev.beam.lights.data.Room
import dev.beam.lights.data.Scene
import dev.beam.lights.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Live view of one bulb. [state] is null until we have connected at least once. */
data class LiveLight(
    val conn: ConnState = ConnState.DISCONNECTED,
    val state: LightState? = null,
    val hasTemp: Boolean = true,
    val hasColor: Boolean = true,
)

/**
 * Talks to all bulbs. Connections are opened on demand and dropped after a short idle period,
 * unless something [hold]s them (the open app, or Live mode).
 */
object LightController {
    private lateinit var app: Context
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val connections = ConcurrentHashMap<String, LightConnection>()
    private val _live = MutableStateFlow<Map<String, LiveLight>>(emptyMap())
    val live: StateFlow<Map<String, LiveLight>> = _live.asStateFlow()

    /** Last state confirmed by the bulb itself (not optimistic). */
    private val confirmed = ConcurrentHashMap<String, LightState>()

    private val holds = AtomicInteger(0)
    @Volatile private var idleJob: Job? = null
    /** Keep connections this long after the last command, so follow-up widget taps are instant. */
    private const val IDLE_MS = 120_000L

    fun init(context: Context) {
        app = context.applicationContext
    }

    private val listener = object : LightConnection.Listener {
        override fun onConnState(address: String, state: ConnState) = patch(address) { it.copy(conn = state) }

        override fun onCaps(address: String, hasTemp: Boolean, hasColor: Boolean) =
            patch(address) { it.copy(hasTemp = hasTemp, hasColor = hasColor) }

        override fun onValue(address: String, uuid: UUID, value: ByteArray) {
            val apply: (LightState) -> LightState = { st ->
                when (uuid) {
                    HueGatt.POWER -> st.copy(on = HueGatt.decodePower(value))
                    HueGatt.BRIGHTNESS -> HueGatt.decodeBrightness(value)?.let { st.copy(brightness = it) } ?: st
                    HueGatt.TEMPERATURE -> HueGatt.decodeMired(value)
                        ?.takeIf { it in HueGatt.MIRED_COOL..500 }
                        ?.let { st.copy(mired = it) } ?: st
                    HueGatt.COLOR_XY -> HueGatt.decodeXy(value)?.let { st.copy(x = it.first, y = it.second) } ?: st
                    else -> st
                }
            }
            confirmed[address] = apply(confirmed[address] ?: LightState())
            patchState(address, apply)
        }
    }

    private fun patch(address: String, f: (LiveLight) -> LiveLight) =
        _live.update { m -> m + (address to f(m[address] ?: LiveLight())) }

    private fun patchState(address: String, f: (LightState) -> LightState) =
        patch(address) { it.copy(state = f(it.state ?: LightState())) }

    private fun conn(address: String) = connections.getOrPut(address) { LightConnection(app, address, listener) }

    // ---- connection lifetime ----

    fun hold() {
        holds.incrementAndGet()
        idleJob?.cancel()
    }

    fun release() {
        if (holds.decrementAndGet() <= 0) {
            holds.set(0)
            scheduleIdle()
        }
    }

    private fun scheduleIdle() {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(IDLE_MS)
            if (holds.get() == 0) disconnectAll()
        }
    }

    fun disconnectAll() = connections.values.forEach { it.disconnect() }

    fun forget(address: String) {
        connections.remove(address)?.disconnect()
        confirmed.remove(address)
        _live.update { it - address }
    }

    /**
     * Connects to each light in parallel and runs [block] the moment it's connected. Reading full
     * state / enabling notifications on a fresh connection happens afterwards, in the background,
     * so the user's command is never stuck behind it.
     */
    private suspend fun <T> withLights(
        addresses: Collection<String>,
        block: suspend (LightConnection) -> T,
    ): List<T?> {
        idleJob?.cancel()
        val t0 = Perf.now()
        val results = coroutineScope {
            addresses.distinct().map { a ->
                async {
                    val c = conn(a)
                    val wasConnected = c.isConnected
                    if (!c.connect()) return@async null
                    if (!wasConnected) Perf.log("connect ${a.takeLast(5)}", t0)
                    val r = runCatching { block(c) }.getOrNull()
                    Perf.log("command ${a.takeLast(5)}", t0)
                    if (!c.setupDone) scope.launch { c.setup() }
                    r
                }
            }.awaitAll()
        }
        if (holds.get() == 0) scheduleIdle()
        return results
    }

    /** Connects (if needed) and re-reads current state. */
    suspend fun refresh(addresses: Collection<String>) {
        withLights(addresses) { c -> if (c.setupDone) c.readAll() else c.setup() }
    }

    fun refreshAsync(addresses: Collection<String>) = scope.launch { refresh(addresses) }

    // ---- commands (optimistic: UI/widgets update immediately) ----

    private suspend fun ensureOn(c: LightConnection) {
        if (confirmed[c.address]?.on != true && c.write(HueGatt.POWER, HueGatt.encodePower(true))) {
            confirmed[c.address] = (confirmed[c.address] ?: LightState()).copy(on = true)
        }
    }

    private fun confirm(address: String, f: (LightState) -> LightState) {
        confirmed[address] = f(confirmed[address] ?: LightState())
    }

    suspend fun setPower(addresses: Collection<String>, on: Boolean) {
        addresses.forEach { a -> patchState(a) { it.copy(on = on) } }
        withLights(addresses) { c ->
            if (c.write(HueGatt.POWER, HueGatt.encodePower(on))) confirm(c.address) { it.copy(on = on) }
        }
    }

    suspend fun setBrightness(addresses: Collection<String>, brightness: Int) {
        addresses.forEach { a -> patchState(a) { it.copy(on = true, brightness = brightness) } }
        withLights(addresses) { c ->
            ensureOn(c)
            if (c.write(HueGatt.BRIGHTNESS, HueGatt.encodeBrightness(brightness))) {
                confirm(c.address) { it.copy(brightness = brightness) }
            }
        }
    }

    suspend fun setMired(addresses: Collection<String>, mired: Int) {
        val targets = addresses.filter { _live.value[it]?.hasTemp != false }
        targets.forEach { a -> patchState(a) { it.copy(on = true, mired = mired, x = null, y = null) } }
        withLights(targets) { c ->
            ensureOn(c)
            c.write(HueGatt.TEMPERATURE, HueGatt.encodeMired(mired))
        }
    }

    suspend fun setXy(addresses: Collection<String>, x: Float, y: Float) {
        val targets = addresses.filter { _live.value[it]?.hasColor != false }
        targets.forEach { a -> patchState(a) { it.copy(on = true, x = x, y = y, mired = null) } }
        withLights(targets) { c ->
            ensureOn(c)
            c.write(HueGatt.COLOR_XY, HueGatt.encodeXy(x, y))
        }
    }

    suspend fun applyScene(scene: Scene) {
        val byAddress = scene.entries.associate { it.address to it.state }
        byAddress.forEach { (a, st) -> patchState(a) { st } }
        withLights(byAddress.keys) { c ->
            val st = byAddress.getValue(c.address)
            if (!st.on) {
                c.write(HueGatt.POWER, HueGatt.encodePower(false))
                confirm(c.address) { it.copy(on = false) }
                return@withLights
            }
            ensureOn(c)
            c.write(HueGatt.BRIGHTNESS, HueGatt.encodeBrightness(st.brightness))
            when {
                st.x != null && st.y != null -> c.write(HueGatt.COLOR_XY, HueGatt.encodeXy(st.x, st.y))
                st.mired != null -> c.write(HueGatt.TEMPERATURE, HueGatt.encodeMired(st.mired))
                else -> Unit
            }
            Unit
        }
    }

    /** Toggles a room: off if any light is on, otherwise on. Reads state first if unknown. */
    suspend fun toggleRoom(room: Room) {
        // Unknown state: read only the power byte (1 op) rather than a full refresh.
        if (room.lights.none { _live.value[it]?.state != null }) {
            withLights(room.lights) { c ->
                c.read(HueGatt.POWER)?.let { listener.onValue(c.address, HueGatt.POWER, it) }
            }
        }
        val anyOn = room.lights.any { _live.value[it]?.state?.on == true }
        setPower(room.lights, !anyOn)
    }

    /** Captures the current state of a room's lights as a scene snapshot. */
    fun snapshot(room: Room): List<dev.beam.lights.data.SceneEntry> =
        room.lights.mapNotNull { a -> _live.value[a]?.state?.let { dev.beam.lights.data.SceneEntry(a, it) } }

    // ---- slider entry points: update UI now, send to bulbs coalesced ----

    fun brightnessLive(key: String, addresses: List<String>, brightness: Int) {
        addresses.forEach { a -> patchState(a) { it.copy(on = true, brightness = brightness) } }
        coalesce("bri:$key") { setBrightness(addresses, brightness) }
    }

    fun miredLive(key: String, addresses: List<String>, mired: Int) {
        addresses.filter { _live.value[it]?.hasTemp != false }
            .forEach { a -> patchState(a) { it.copy(on = true, mired = mired, x = null, y = null) } }
        coalesce("col:$key") { setMired(addresses, mired) }
    }

    fun xyLive(key: String, addresses: List<String>, x: Float, y: Float) {
        addresses.filter { _live.value[it]?.hasColor != false }
            .forEach { a -> patchState(a) { it.copy(on = true, x = x, y = y, mired = null) } }
        coalesce("col:$key") { setXy(addresses, x, y) }
    }

    // ---- slider support: coalesce rapid changes, always ending on the latest value ----

    private val latest = ConcurrentHashMap<String, suspend () -> Unit>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    fun coalesce(key: String, block: suspend () -> Unit) {
        latest[key] = block
        drain(key)
    }

    private fun drain(key: String) {
        if (!running.add(key)) return
        scope.launch {
            try {
                while (true) {
                    val next = latest.remove(key) ?: break
                    runCatching { next() }
                }
            } finally {
                running.remove(key)
                if (latest.containsKey(key)) drain(key)
            }
        }
    }

    fun launch(block: suspend LightController.() -> Unit) = scope.launch { block() }

    fun roomById(id: String?) = Store.data.value.room(id)
}
