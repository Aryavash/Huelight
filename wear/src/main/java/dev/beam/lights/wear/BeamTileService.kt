package dev.beam.lights.wear

import android.content.Context
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Button
import androidx.wear.protolayout.material.ButtonColors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Watch-face tile: a remote for one room.
 *   room name (tap → next room) · status
 *   [ − ]  [ power ]  [ + ]        brightness down / on-off / up
 *   ● ● ● ● ● ●                     warm, cool, red, green, blue, purple
 * Refreshes whenever the phone publishes new status (see [WatchDataService]).
 */
class BeamTileService : TileService() {

    private val prefs by lazy { getSharedPreferences("tile", MODE_PRIVATE) }

    override fun onTileRequest(request: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Default) {
            val ctx = this@BeamTileService
            WatchRepo.loadOnce(ctx)
            val rooms = WatchRepo.rooms.value
            var room = rooms.firstOrNull { it.id == prefs.getString(KEY_ROOM, null) } ?: rooms.firstOrNull()

            val clicked = request.currentState.lastClickableId
            if (room != null && clicked.isNotEmpty()) {
                val r = room
                val cmd: Pair<String, Int>? = when {
                    clicked == ID_NEXT -> {
                        room = rooms[(rooms.indexOf(r) + 1) % rooms.size]
                        prefs.edit().putString(KEY_ROOM, room.id).apply()
                        null
                    }
                    clicked == ID_POWER -> "power" to if (r.on) 0 else 1
                    clicked == ID_UP -> "bri" to pctToBri(((if (r.on) r.percent else 0) + 10).coerceAtMost(100))
                    clicked == ID_DOWN -> {
                        val p = (if (r.on) r.percent else 0) - 10
                        if (p <= 0) "power" to 0 else "bri" to pctToBri(p)
                    }
                    clicked.startsWith(HUE) -> "hue" to clicked.removePrefix(HUE).toInt()
                    clicked.startsWith(CT) -> "ct" to clicked.removePrefix(CT).toInt()
                    else -> null
                }
                if (cmd != null) {
                    withTimeoutOrNull(3_000) { WatchRepo.commandNow(ctx, r.id, cmd.first, cmd.second) }
                    room = WatchRepo.rooms.value.firstOrNull { it.id == r.id } ?: r
                }
            }

            TileBuilders.Tile.Builder()
                .setResourcesVersion(RES_VERSION)
                .setFreshnessIntervalMillis(0) // pushed updates only
                .setTileTimeline(
                    TimelineBuilders.Timeline.fromLayoutElement(layout(ctx, request.deviceConfiguration, room, rooms.size))
                )
                .build()
        }

    override fun onTileResourcesRequest(
        request: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Default) {
            ResourceBuilders.Resources.Builder()
                .setVersion(RES_VERSION)
                .addIdToImageMapping(
                    IMG_POWER,
                    ResourceBuilders.ImageResource.Builder()
                        .setAndroidResourceByResId(
                            ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(R.drawable.ic_power).build()
                        )
                        .build()
                )
                .build()
        }

    companion object {
        private const val RES_VERSION = "2"
        private const val KEY_ROOM = "room"
        private const val IMG_POWER = "power"
        private const val ID_POWER = "pow"
        private const val ID_UP = "up"
        private const val ID_DOWN = "dn"
        private const val ID_NEXT = "next"
        private const val HUE = "hue:"
        private const val CT = "ct:"
        private const val AMBER = 0xFFFFB547.toInt()
        private const val DARK = 0xFF2B2830.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()

        /** Swatches: (click id, colour shown). */
        private val SWATCHES = listOf(
            CT + 400 to WatchRepo.miredColor(400),
            CT + 200 to WatchRepo.miredColor(200),
            HUE + 0 to android.graphics.Color.HSVToColor(floatArrayOf(0f, 0.85f, 1f)),
            HUE + 130 to android.graphics.Color.HSVToColor(floatArrayOf(130f, 0.85f, 1f)),
            HUE + 225 to android.graphics.Color.HSVToColor(floatArrayOf(225f, 0.85f, 1f)),
            HUE + 280 to android.graphics.Color.HSVToColor(floatArrayOf(280f, 0.85f, 1f)),
        )

        private fun pctToBri(pct: Int) = (pct.coerceIn(1, 100) * 253 / 100 + 1)

        private fun load(id: String) = ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        private fun openApp(context: Context) = ModifiersBuilders.Clickable.Builder()
            .setId("open")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(context.packageName)
                            .setClassName(WatchActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()

        private fun ink(c: Int): Int {
            val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
            return if (0.299 * r + 0.587 * g + 0.114 * b > 150) 0xFF1A1410.toInt() else WHITE
        }

        private fun hSpace(w: Float) = LayoutElementBuilders.Spacer.Builder().setWidth(dp(w)).build()
        private fun vSpace(h: Float) = LayoutElementBuilders.Spacer.Builder().setHeight(dp(h)).build()

        private fun dot(id: String, color: Int) = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(22f))
            .setHeight(dp(22f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(color))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(11f)).build())
                            .build()
                    )
                    .setClickable(load(id))
                    .build()
            )
            .build()

        fun layout(context: Context, device: DeviceParameters, room: WatchRoom?, roomCount: Int): LayoutElementBuilders.LayoutElement {
            val column = LayoutElementBuilders.Column.Builder()
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)

            if (room == null) {
                column.addContent(
                    Text.Builder(context, "Huelight")
                        .setTypography(Typography.TYPOGRAPHY_TITLE3).setColor(argb(AMBER)).build()
                )
                column.addContent(vSpace(6f))
                column.addContent(
                    Text.Builder(context, "Open Huelight on your phone to sync rooms")
                        .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                        .setColor(argb(0xFFCCCCCC.toInt()))
                        .setMaxLines(3)
                        .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(openApp(context)).build())
                        .build()
                )
            } else {
                val accent = if (room.on) room.color else DARK

                // Room name: tap to switch to the next room.
                val name = if (roomCount > 1) "${room.name}  ›" else room.name
                column.addContent(
                    LayoutElementBuilders.Box.Builder()
                        .setModifiers(
                            ModifiersBuilders.Modifiers.Builder()
                                .setClickable(if (roomCount > 1) load(ID_NEXT) else openApp(context))
                                .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(4f)).build())
                                .build()
                        )
                        .addContent(
                            Text.Builder(context, name)
                                .setTypography(Typography.TYPOGRAPHY_TITLE3)
                                .setColor(argb(WHITE))
                                .setMaxLines(1)
                                .build()
                        )
                        .build()
                )
                column.addContent(
                    Text.Builder(
                        context,
                        when {
                            !room.known -> "Tap to control"
                            room.on -> "${room.percent}%"
                            else -> "Off"
                        },
                    )
                        .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                        .setColor(argb(if (room.on) AMBER else 0xFF9A93A3.toInt()))
                        .build()
                )
                column.addContent(vSpace(8f))

                // − / power / +
                column.addContent(
                    LayoutElementBuilders.Row.Builder()
                        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                        .addContent(
                            Button.Builder(context, load(ID_DOWN))
                                .setTextContent("–")
                                .setSize(dp(42f))
                                .setButtonColors(ButtonColors(DARK, WHITE))
                                .build()
                        )
                        .addContent(hSpace(8f))
                        .addContent(
                            Button.Builder(context, load(ID_POWER))
                                .setIconContent(IMG_POWER)
                                .setSize(dp(58f))
                                .setButtonColors(ButtonColors(accent, ink(accent)))
                                .build()
                        )
                        .addContent(hSpace(8f))
                        .addContent(
                            Button.Builder(context, load(ID_UP))
                                .setTextContent("+")
                                .setSize(dp(42f))
                                .setButtonColors(ButtonColors(DARK, WHITE))
                                .build()
                        )
                        .build()
                )
                column.addContent(vSpace(10f))

                // colour swatches
                val dots = LayoutElementBuilders.Row.Builder()
                SWATCHES.forEachIndexed { i, (id, c) ->
                    if (i > 0) dots.addContent(hSpace(6f))
                    dots.addContent(dot(id, c))
                }
                column.addContent(dots.build())
            }

            return LayoutElementBuilders.Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .addContent(column.build())
                .build()
        }
    }
}
