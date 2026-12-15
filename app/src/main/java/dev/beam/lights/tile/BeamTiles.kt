package dev.beam.lights.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.summarize
import dev.beam.lights.data.Store
import dev.beam.lights.data.TileTarget
import dev.beam.lights.ui.MainActivity
import kotlinx.coroutines.launch

/** A Quick Settings tile bound to slot [slot]; the slot's room or scene is chosen in Settings. */
abstract class SlotTile(private val slot: Int) : TileService() {

    override fun onStartListening() = render()

    override fun onClick() {
        val data = Store.data.value
        val target = data.tiles[slot]
        when (target?.kind) {
            TileTarget.Kind.ROOM -> data.room(target.id)?.let { room ->
                // Flip immediately for feedback; real state follows.
                qsTile?.let {
                    it.state = if (it.state == Tile.STATE_ACTIVE) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
                    it.updateTile()
                }
                LightController.scope.launch { LightController.toggleRoom(room) }
            } ?: openApp()
            TileTarget.Kind.SCENE -> data.scene(target.id)?.let { scene ->
                LightController.scope.launch { LightController.applyScene(scene) }
            } ?: openApp()
            null -> openApp()
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        val data = Store.data.value
        val target = data.tiles[slot]
        when (target?.kind) {
            TileTarget.Kind.ROOM -> {
                val room = data.room(target.id)
                if (room == null) {
                    unassigned(tile)
                } else {
                    val s = summarize(room, LightController.live.value)
                    tile.label = room.name
                    tile.state = if (s.anyOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    tile.subtitle = when {
                        !s.known -> "Tap to toggle"
                        s.anyOn -> "On · ${s.brightnessPercent}%"
                        else -> "Off"
                    }
                }
            }
            TileTarget.Kind.SCENE -> {
                val scene = data.scene(target.id)
                if (scene == null) {
                    unassigned(tile)
                } else {
                    tile.label = scene.name
                    tile.subtitle = data.room(scene.roomId)?.name ?: "Scene"
                    tile.state = Tile.STATE_INACTIVE
                }
            }
            null -> unassigned(tile)
        }
        tile.updateTile()
    }

    private fun unassigned(tile: Tile) {
        tile.label = "Huelight $slot"
        tile.subtitle = "Set up in app"
        tile.state = Tile.STATE_INACTIVE
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated") // Intent form only used below API 34
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, slot, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class BeamTile1 : SlotTile(1)
class BeamTile2 : SlotTile(2)
class BeamTile3 : SlotTile(3)

object BeamTiles {
    const val SLOTS = 3

    fun requestAll(context: Context) {
        listOf(BeamTile1::class.java, BeamTile2::class.java, BeamTile3::class.java).forEach {
            runCatching { TileService.requestListeningState(context, ComponentName(context, it)) }
        }
    }
}
