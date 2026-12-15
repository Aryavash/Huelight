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
import kotlinx.coroutines.flow.SharingStarted

import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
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

    /**
     * [live] for screens: at most ~25 updates a second, always ending on the newest value. The control
     * under the finger tracks every frame by itself; the rest of the screen doesn't need 120 redraws a
     * second while a drag streams changes, and skipping them is what keeps drags smooth.
     */
    val liveUi: StateFlow<Map<String, LiveLight>> = _live
        .onEach { delay(40) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Last state confirmed by the bulb itself (not optimistic). */
    private val confirmed = ConcurrentHashMap<String, LightState>()

    private val holds = AtomicInteger(0)
    @Volatile private var idleJob: Job? = null
    /** Keep connections this long after the last command, so follow-up widget taps are instant. */
    private const val IDLE_MS = 120_000L

    fun init(context: Context) {
        app = context.applicationContext
    }

    val appContext: Context get() = app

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
            // Right after we change a value, the bulb echoes back older in-between values (it is a
            // few writes behind a drag). Showing those makes sliders and colours jitter backwards,
            // so for a moment the app's own value wins.
            if (recentlySet(address, uuid)) return
            patchState(address, apply)
        }
    }

    /** When the app last changed each "address|characteristic" itself. */
    private val localAt = ConcurrentHashMap<String, Long>()
    private const val ECHO_MS = 1_500L

    private fun recentlySet(address: String, uuid: UUID): Boolean {
        val at = localAt["$address|$uuid"] ?: return false
        return android.os.SystemClock.uptimeMillis() - at < ECHO_MS
    }

    private fun touch(addresses: Collection<String>, vararg uuids: UUID) {
        val now = android.os.SystemClock.uptimeMillis()
        for (a in addresses) for (u in uuids) localAt["$a|$u"] = now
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
        // An explicit re-read must show the bulb's real values.
        addresses.forEach { a -> localAt.keys.removeIf { it.startsWith("$a|") } }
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
        Effects.stopFor(addresses)
        touch(addresses, HueGatt.POWER)
        addresses.forEach { a -> patchState(a) { it.copy(on = on) } }
        withLights(addresses) { c ->
            if (c.write(HueGatt.POWER, HueGatt.encodePower(on))) confirm(c.address) { it.copy(on = on) }
        }
    }

    suspend fun setBrightness(addresses: Collection<String>, brightness: Int) {
        // During an effect, brightness changes the effect's brightness instead of fighting it.
        if (Effects.adjustBrightness(addresses, brightness)) return
        touch(addresses, HueGatt.BRIGHTNESS, HueGatt.POWER)
        addresses.forEach { a -> patchState(a) { it.copy(on = true, brightness = brightness) } }
        withLights(addresses) { c ->
            ensureOn(c)
            if (c.write(HueGatt.BRIGHTNESS, HueGatt.encodeBrightness(brightness))) {
                confirm(c.address) { it.copy(brightness = brightness) }
            }
        }
    }

    suspend fun setMired(addresses: Collection<String>, mired: Int) {
        Effects.stopFor(addresses)
        val targets = addresses.filter { _live.value[it]?.hasTemp != false }
        touch(targets, HueGatt.TEMPERATURE, HueGatt.COLOR_XY, HueGatt.POWER)
        targets.forEach { a -> patchState(a) { it.copy(on = true, mired = mired, x = null, y = null) } }
        withLights(targets) { c ->
            ensureOn(c)
            c.write(HueGatt.TEMPERATURE, HueGatt.encodeMired(mired))
        }
    }

    suspend fun setXy(addresses: Collection<String>, x: Float, y: Float) {
        Effects.stopFor(addresses)
        val targets = addresses.filter { _live.value[it]?.hasColor != false }
        touch(targets, HueGatt.TEMPERATURE, HueGatt.COLOR_XY, HueGatt.POWER)
        targets.forEach { a -> patchState(a) { it.copy(on = true, x = x, y = y, mired = null) } }
        withLights(targets) { c ->
            ensureOn(c)
            c.write(HueGatt.COLOR_XY, HueGatt.encodeXy(x, y))
        }
    }

    suspend fun applyScene(scene: Scene) {
        Effects.stopFor(scene.entries.map { it.address })
        val byAddress = scene.entries.associate { it.address to it.state }
        touch(byAddress.keys, HueGatt.POWER, HueGatt.BRIGHTNESS, HueGatt.TEMPERATURE, HueGatt.COLOR_XY)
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

    /**
     * One effect step. Writes without touching the app's light state, so widgets aren't redrawn
     * 3x a second; [Effects.stop] re-reads the bulbs afterwards.
     */
    internal suspend fun writeFrame(frames: Map<String, EffectFrame>) {
        withLights(frames.keys) { c ->
            val f = frames.getValue(c.address)
            ensureOn(c)
            f.brightness?.let { c.write(HueGatt.BRIGHTNESS, HueGatt.encodeBrightness(it)) }
            if (f.x != null && f.y != null) c.write(HueGatt.COLOR_XY, HueGatt.encodeXy(f.x, f.y))
            else f.mired?.let { c.write(HueGatt.TEMPERATURE, HueGatt.encodeMired(it)) }
            Unit
        }
    }

    /** Blinks a bulb (off/on twice) so you can see which one it is. Leaves it on. */
    suspend fun identify(address: String) {
        withLights(listOf(address)) { c ->
            repeat(2) {
                c.write(HueGatt.POWER, HueGatt.encodePower(false)); delay(450)
                c.write(HueGatt.POWER, HueGatt.encodePower(true)); delay(450)
            }
            confirm(address) { it.copy(on = true) }
        }
        patchState(address) { it.copy(on = true) }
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
        touch(addresses, HueGatt.BRIGHTNESS, HueGatt.POWER)
        addresses.forEach { a -> patchState(a) { it.copy(on = true, brightness = brightness) } }
        // One queue per bulb: a slower or farther bulb doesn't hold the others back mid-drag.
        addresses.forEach { a -> coalesce("bri:$a") { setBrightness(listOf(a), brightness) } }
    }

    fun miredLive(key: String, addresses: List<String>, mired: Int) {
        touch(addresses, HueGatt.TEMPERATURE, HueGatt.COLOR_XY, HueGatt.POWER)
        addresses.filter { _live.value[it]?.hasTemp != false }
            .forEach { a -> patchState(a) { it.copy(on = true, mired = mired, x = null, y = null) } }
        addresses.forEach { a -> coalesce("col:$a") { setMired(listOf(a), mired) } }
    }

    fun xyLive(key: String, addresses: List<String>, x: Float, y: Float) {
        touch(addresses, HueGatt.TEMPERATURE, HueGatt.COLOR_XY, HueGatt.POWER)
        addresses.filter { _live.value[it]?.hasColor != false }
            .forEach { a -> patchState(a) { it.copy(on = true, x = x, y = y, mired = null) } }
        addresses.forEach { a -> coalesce("col:$a") { setXy(listOf(a), x, y) } }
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
