package dev.beam.lights.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Small JSON-file store for lights, rooms, scenes and settings. */
object Store {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var file: File
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data.asStateFlow()

    fun init(context: Context) {
        file = File(context.filesDir, "beam.json")
        _data.value = runCatching { json.decodeFromString<AppData>(file.readText()) }
            .getOrDefault(AppData())
    }

    /** One background writer; only the newest data is written (slider drags change it a lot). */
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "beam-store").apply { isDaemon = true } }
    private val pending = AtomicReference<AppData?>(null)

    /** Updates data in memory at once (UI and widgets see it immediately); saves to disk in the background. */
    @Synchronized
    fun update(transform: (AppData) -> AppData) {
        val next = transform(_data.value)
        if (next == _data.value) return
        _data.value = next
        if (pending.getAndSet(next) == null) writer.execute { flush() }
    }

    private fun flush() {
        val d = pending.getAndSet(null) ?: return
        runCatching {
            val tmp = File(file.parentFile, "beam.json.tmp")
            tmp.writeText(json.encodeToString(AppData.serializer(), d))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }.onFailure { android.util.Log.w("Beam", "Couldn't save settings", it) }
    }

    fun newId(): String = UUID.randomUUID().toString().take(8)

    // --- convenience edits ---

    fun addLight(light: Light) = update { d ->
        if (d.light(light.address) != null) d else d.copy(lights = d.lights + light)
    }

    fun renameLight(address: String, name: String) = update { d ->
        d.copy(lights = d.lights.map { if (it.address == address) it.copy(name = name) else it })
    }

    fun removeLight(address: String) = update { d ->
        d.copy(
            lights = d.lights.filterNot { it.address == address },
            rooms = d.rooms.map { r -> r.copy(lights = r.lights - address) },
            scenes = d.scenes.map { s -> s.copy(entries = s.entries.filterNot { it.address == address }) },
        )
    }

    fun saveRoom(room: Room) = update { d ->
        val exists = d.rooms.any { it.id == room.id }
        d.copy(rooms = if (exists) d.rooms.map { if (it.id == room.id) room else it } else d.rooms + room)
    }

    fun deleteRoom(id: String) = update { d ->
        d.copy(
            rooms = d.rooms.filterNot { it.id == id },
            scenes = d.scenes.filterNot { it.roomId == id },
            tiles = d.tiles.filterValues { !(it.kind == TileTarget.Kind.ROOM && it.id == id) },
        )
    }

    fun saveScene(scene: Scene) = update { d ->
        val exists = d.scenes.any { it.id == scene.id }
        d.copy(scenes = if (exists) d.scenes.map { if (it.id == scene.id) scene else it } else d.scenes + scene)
    }

    fun deleteScene(id: String) = update { d ->
        d.copy(
            scenes = d.scenes.filterNot { it.id == id },
            tiles = d.tiles.filterValues { !(it.kind == TileTarget.Kind.SCENE && it.id == id) },
        )
    }

    fun setTile(slot: Int, target: TileTarget?) = update { d ->
        d.copy(tiles = if (target == null) d.tiles - slot else d.tiles + (slot to target))
    }

    fun setLiveMode(on: Boolean) = update { it.copy(liveMode = on) }

    fun setSeenGuide(seen: Boolean) = update { it.copy(seenGuide = seen) }

    fun setWidgets(f: (WidgetPrefs) -> WidgetPrefs) = update { it.copy(widgets = f(it.widgets)) }

    fun setEffects(f: (EffectPrefs) -> EffectPrefs) = update { it.copy(effects = f(it.effects)) }

    /** Adds lights to a room (no duplicates). */
    fun addToRoom(roomId: String, addresses: Collection<String>) = update { d ->
        d.copy(rooms = d.rooms.map { r -> if (r.id == roomId) r.copy(lights = (r.lights + addresses).distinct()) else r })
    }

    /** A name not yet used by another light: "Hue bulb", "Hue bulb 2", ... */
    fun uniqueLightName(base: String): String {
        val taken = data.value.lights.map { it.name }.toSet()
        if (base !in taken) return base
        return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in taken }
    }
}
