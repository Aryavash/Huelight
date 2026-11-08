package dev.beam.lights.data

import kotlinx.serialization.Serializable

/** A paired Hue Bluetooth bulb. */
@Serializable
data class Light(
    val address: String,
    val name: String,
    /** Zigbee EUI-64 from the bulb's QR code (M: field), when added by QR. */
    val zigbeeMac: String? = null,
)

/** An app-side group of bulbs (Bluetooth bulbs have no rooms of their own). */
@Serializable
data class Room(
    val id: String,
    val name: String,
    val lights: List<String>,
)

/**
 * State of one bulb. Brightness is 1..254 as the bulb reports it.
 * Colour is either a temperature in mireds (153 = cool, 454 = warm) or a CIE xy point.
 */
@Serializable
data class LightState(
    val on: Boolean = false,
    val brightness: Int = 254,
    val mired: Int? = null,
    val x: Float? = null,
    val y: Float? = null,
)

@Serializable
data class SceneEntry(val address: String, val state: LightState)

@Serializable
data class Scene(
    val id: String,
    val name: String,
    val roomId: String?,
    val entries: List<SceneEntry>,
)

/** What a Quick Settings tile slot controls. */
@Serializable
data class TileTarget(val kind: Kind, val id: String) {
    enum class Kind { ROOM, SCENE }
}

@Serializable
data class AppData(
    val lights: List<Light> = emptyList(),
    val rooms: List<Room> = emptyList(),
    val scenes: List<Scene> = emptyList(),
    val tiles: Map<Int, TileTarget> = emptyMap(),
    val liveMode: Boolean = false,
) {
    fun room(id: String?) = rooms.firstOrNull { it.id == id }
    fun scene(id: String?) = scenes.firstOrNull { it.id == id }
    fun light(address: String) = lights.firstOrNull { it.address == address }
    fun scenesFor(roomId: String) = scenes.filter { it.roomId == roomId }
}
