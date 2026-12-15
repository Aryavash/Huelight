package dev.beam.lights.ble

import dev.beam.lights.data.EffectPrefs
import dev.beam.lights.data.Room
import dev.beam.lights.data.Store
import dev.beam.lights.service.EffectService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Animated light effects. [colour] effects need colour bulbs; the others also work on white-ambiance bulbs. */
enum class EffectKind(val label: String, val blurb: String, val colour: Boolean) {
    RAINBOW("Rainbow", "Every light fades through the rainbow together", true),
    RAINBOW_WAVE("Rainbow wave", "The rainbow spread across your lights", true),
    CUSTOM("My colours", "Loops through colours you pick", true),
    PARTY("Party", "Bright colours jumping between lights", true),
    OCEAN("Ocean", "Slow blue and teal swells", true),
    FIREPLACE("Fireplace", "Flickering orange and red", true),
    CANDLE("Candle", "Soft warm flicker", false),
    BREATHE("Breathe", "Slowly fades up and down", false),
}

/** One step of an effect for one bulb. Null fields are left as they are. */
data class EffectFrame(
    val x: Float? = null,
    val y: Float? = null,
    val mired: Int? = null,
    val brightness: Int? = null,
)

/**
 * Runs effects by streaming small colour/brightness steps to the bulbs; the bulbs' own smooth
 * transitions blend the steps. One effect per room. A foreground service keeps it running while
 * Beam is in the background, and touching a light's colour or power stops the effect on it.
 */
object Effects {
    data class Running(val roomId: String, val roomName: String, val kind: EffectKind, val lights: List<String>)

    private val _running = MutableStateFlow<Map<String, Running>>(emptyMap())
    val running: StateFlow<Map<String, Running>> = _running.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private const val TICK_MS = 300L

    fun runningIn(roomId: String) = _running.value[roomId]

    fun start(room: Room, kind: EffectKind) {
        stop(room.id, refresh = false)
        if (room.lights.isEmpty()) return
        // A light can only be in one effect at a time.
        _running.value.values.filter { r -> r.lights.any { it in room.lights } }.forEach { stop(it.roomId, refresh = false) }
        val run = Running(room.id, room.name, kind, room.lights)
        LightController.hold()
        _running.update { it + (room.id to run) }
        EffectService.sync(LightController.appContext)
        jobs[room.id] = LightController.scope.launch {
            val last = HashMap<String, EffectFrame>()
            val rnd = Random(System.nanoTime())
            val start = System.currentTimeMillis()
            // Per-light state for the random effects.
            val party = HashMap<String, Float>()
            var nextJump = 0L
            while (isActive) {
                val prefs = Store.data.value.effects
                val t = (System.currentTimeMillis() - start) / 1000f
                val live = LightController.live.value
                val lights = room.lights
                val frames = HashMap<String, EffectFrame>()
                val now = System.currentTimeMillis()
                val jump = now >= nextJump
                if (jump && kind == EffectKind.PARTY) nextJump = now + (1400 / prefs.speed).toLong()
                lights.forEachIndexed { i, a ->
                    val color = live[a]?.hasColor != false
                    val f = frame(kind, prefs, t, i, lights.size, color, rnd, party, a, jump)
                    if (f != null) frames[a] = f
                }
                // Only send what changed (saves Bluetooth traffic on slow effects).
                val changed = frames.filter { (a, f) -> last[a] != f }
                if (changed.isNotEmpty()) {
                    runCatching { LightController.writeFrame(changed) }
                    last.putAll(changed)
                }
                delay(TICK_MS)
            }
        }
    }

    private fun frame(
        kind: EffectKind, p: EffectPrefs, t: Float, i: Int, n: Int, color: Boolean,
        rnd: Random, party: HashMap<String, Float>, address: String, jump: Boolean,
    ): EffectFrame? {
        val bri = p.brightness
        val speed = p.speed
        fun hue(h: Float) = ColorMath.hueToXy(((h % 360f) + 360f) % 360f).let { (x, y) -> EffectFrame(x, y, brightness = bri) }
        return when (kind) {
            EffectKind.RAINBOW -> if (color) hue(t * 36f * speed) else null
            EffectKind.RAINBOW_WAVE -> if (color) hue(t * 36f * speed + i * 360f / n.coerceAtLeast(1)) else null
            EffectKind.CUSTOM -> {
                if (!color || p.palette.isEmpty()) return null
                // Hold each colour, then move on; each light starts one colour further along.
                val step = (t * speed / 3f).toInt() + i
                val argb = p.palette[step % p.palette.size]
                val (x, y) = ColorMath.rgbToXy(
                    android.graphics.Color.red(argb) / 255f,
                    android.graphics.Color.green(argb) / 255f,
                    android.graphics.Color.blue(argb) / 255f,
                )
                EffectFrame(x, y, brightness = bri)
            }
            EffectKind.PARTY -> {
                if (!color) return null
                if (jump || party[address] == null) party[address] = rnd.nextFloat() * 360f
                hue(party.getValue(address))
            }
            EffectKind.OCEAN -> {
                if (!color) return null
                val w = sin(t * speed * 0.6f + i * 1.3f)
                val h = 200f + 25f * w
                val b = (bri * (0.7f + 0.3f * sin(t * speed * 0.4f + i))).toInt()
                ColorMath.hueToXy(h).let { (x, y) -> EffectFrame(x, y, brightness = b.coerceIn(1, 254)) }
            }
            EffectKind.FIREPLACE -> {
                if (!color) return EffectFrame(mired = 454, brightness = flicker(bri, rnd, 0.45f))
                val h = 8f + rnd.nextFloat() * 24f
                ColorMath.hueToXy(h).let { (x, y) -> EffectFrame(x, y, brightness = flicker(bri, rnd, 0.45f)) }
            }
            EffectKind.CANDLE -> {
                val b = flicker(bri, rnd, 0.3f)
                if (color) {
                    val (x, y) = ColorMath.rgbToXy(1f, 0.62f + rnd.nextFloat() * 0.06f, 0.22f)
                    EffectFrame(x, y, brightness = b)
                } else EffectFrame(mired = 440 + rnd.nextInt(14), brightness = b)
            }
            EffectKind.BREATHE -> {
                val phase = (sin(t * speed * 2f * PI.toFloat() / 6f + i * 0.4f) + 1f) / 2f
                EffectFrame(brightness = (bri * (0.12f + 0.88f * phase)).toInt().coerceIn(1, 254))
            }
        }
    }

    private fun flicker(bri: Int, rnd: Random, depth: Float) =
        (bri * (1f - depth * rnd.nextFloat())).toInt().coerceIn(1, 254)

    /** Stops the effect in a room. With [refresh], re-reads the bulbs so the app shows where they ended up. */
    fun stop(roomId: String, refresh: Boolean = true) {
        val job = jobs.remove(roomId) ?: return
        job.cancel()
        val run = _running.value[roomId]
        _running.update { it - roomId }
        LightController.release()
        if (refresh && run != null) LightController.scope.launch {
            delay(800) // let any command that stopped the effect land first
            LightController.refresh(run.lights)
        }
        EffectService.sync(LightController.appContext)
    }

    fun stopAll() = _running.value.keys.toList().forEach { stop(it) }

    /** Called when the user sets colour/power on these lights: their effect gives way. */
    fun stopFor(addresses: Collection<String>) {
        _running.value.values.filter { r -> r.lights.any { it in addresses } }.forEach { stop(it.roomId) }
    }

    /** Brightness set on lights running an effect becomes the effect's brightness. Returns true if handled. */
    fun adjustBrightness(addresses: Collection<String>, brightness: Int): Boolean {
        if (_running.value.values.none { r -> r.lights.any { it in addresses } }) return false
        Store.setEffects { it.copy(brightness = brightness.coerceIn(1, 254)) }
        return true
    }
}
