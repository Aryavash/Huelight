package dev.beam.lights.wear

import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Woken by the system when the phone publishes new room status; refreshes the tile. */
class WatchDataService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WearPaths.ROOMS) {
                WatchRepo.parse(DataMapItem.fromDataItem(e.dataItem).dataMap.getString("rooms"))
            }
        }
        TileService.getUpdater(this).requestUpdate(BeamTileService::class.java)
    }
}
