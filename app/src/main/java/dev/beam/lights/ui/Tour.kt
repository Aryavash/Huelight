package dev.beam.lights.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Which screen a tour step needs to be on. */
enum class TourScreen { HOME, SCENES, LIGHTS, SETTINGS, ROOM }

/** One stop on the tour: the element to highlight ([target]) and what to say about it. */
data class TourStep(val target: String, val screen: TourScreen, val title: String, val body: String)

/**
 * The interactive app tour. Elements opt in with [tourTarget]; the overlay dims everything else,
 * spotlights the current element and explains it. Steps whose element isn't on screen are skipped.
 */
object Tour {
    val targets = mutableStateMapOf<String, Rect>()
    var steps by mutableStateOf<List<TourStep>>(emptyList())
        private set
    var index by mutableIntStateOf(-1)
        private set
    /** +1 when moving forward, -1 when going back: missing targets are skipped in that direction. */
    var direction = 1
        private set

    val current: TourStep? get() = steps.getOrNull(index)

    fun start(steps: List<TourStep>) {
        this.steps = steps
        direction = 1
        index = if (steps.isEmpty()) -1 else 0
    }

    fun next() {
        direction = 1
        if (index + 1 >= steps.size) stop() else index++
    }

    fun back() {
        direction = -1
        if (index > 0) index-- else direction = 1
    }

    fun stop() {
        index = -1
        steps = emptyList()
    }
}

/** Marks this element as something the tour can point at, and scrolls it into view when it's the current step. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.tourTarget(key: String): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val isCurrent = Tour.current?.target == key
    LaunchedEffect(isCurrent) { if (isCurrent) { delay(250); requester.bringIntoView() } }
    DisposableEffect(key) { onDispose { Tour.targets.remove(key) } }
    this
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { Tour.targets[key] = it.boundsInRoot() }
}

@Composable
fun TourOverlay() {
    val step = Tour.current ?: return
    val rect = Tour.targets[step.target]
    androidx.activity.compose.BackHandler { Tour.stop() }
    val density = LocalDensity.current

    // If this step's element never shows up (e.g. no colour bulbs, so no colour wheel), move on.
    LaunchedEffect(Tour.index) {
        delay(900)
        if (Tour.current == step && Tour.targets[step.target] == null) {
            if (Tour.direction > 0) Tour.next() else Tour.back()
        }
    }

    val pad = with(density) { 8.dp.toPx() }
    val spring = spring<Float>(dampingRatio = 0.85f, stiffness = 300f)
    val l by animateFloatAsState((rect?.left ?: 0f) - pad, spring, label = "l")
    val t by animateFloatAsState((rect?.top ?: 0f) - pad, spring, label = "t")
    val r by animateFloatAsState((rect?.right ?: 0f) + pad, spring, label = "r")
    val b by animateFloatAsState((rect?.bottom ?: 0f) + pad, spring, label = "b")
    val show by animateFloatAsState(if (rect != null) 1f else 0f, tween(250), label = "show")

    Box(
        Modifier
            .fillMaxSize()
            // The tour owns the screen: taps on the dimmed area go nowhere, tapping the spotlight moves on.
            .pointerInput(step) {
                detectTapGestures { o -> if (rect != null && rect.inflate(pad).contains(o)) Tour.next() }
            }
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            drawRect(Color.Black.copy(alpha = 0.78f))
            if (rect != null) {
                val radius = CornerRadius(with(density) { 22.dp.toPx() })
                drawRoundRect(
                    Color.Transparent, Offset(l, t), Size(r - l, b - t), radius,
                    blendMode = BlendMode.Clear, alpha = show,
                )
                drawRoundRect(
                    Color.White.copy(alpha = 0.9f * show), Offset(l, t), Size(r - l, b - t), radius,
                    style = Stroke(with(density) { 2.dp.toPx() }),
                )
            }
        }

        // Tooltip: on whichever side of the spotlight has more room, kept clear of the status/nav bars.
        val gap = with(density) { 14.dp.toPx() }
        val safeTop = androidx.compose.foundation.layout.WindowInsets.safeDrawing.getTop(density)
        val safeBottom = androidx.compose.foundation.layout.WindowInsets.safeDrawing.getBottom(density)
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints)
                    val screenH = constraints.maxHeight
                    val above = rect?.let { it.top - pad - safeTop } ?: 0f
                    val below = rect?.let { screenH - safeBottom - (it.bottom + pad) } ?: 0f
                    val y = when {
                        rect == null -> (screenH - p.height) / 2
                        below >= above -> (rect.bottom + pad + gap).toInt()
                        else -> (rect.top - pad - gap - p.height).toInt()
                    }.coerceIn(safeTop, (screenH - safeBottom - p.height).coerceAtLeast(safeTop))
                    layout(constraints.maxWidth, screenH) { p.place((constraints.maxWidth - p.width) / 2, y) }
                }
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp)
        ) {
            AnimatedContent(step, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "tip") { s ->
                Column(Modifier.padding(end = 8.dp)) {
                    Text(
                        "${Tour.steps.indexOf(s) + 1} of ${Tour.steps.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(s.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(s.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = { Tour.stop() }) { Text("End tour") }
                Spacer(Modifier.weight(1f))
                if (Tour.index > 0) TextButton(onClick = { Tour.back() }) { Text("Back") }
                Spacer(Modifier.width(4.dp))
                Button(onClick = { Tour.next() }) {
                    Text(if (Tour.index == Tour.steps.lastIndex) "Done" else "Next")
                }
            }
        }
    }
}

/** The tour, built around what the user actually has (no lights yet → it starts with pairing). */
fun buildTour(hasLights: Boolean, hasRooms: Boolean, hasScenes: Boolean): List<TourStep> = buildList {
    when {
        !hasLights -> add(TourStep("empty_action", TourScreen.HOME, "Start here", "Tap here to pair your first Hue Bluetooth bulb. Scanning the QR code on the bulb is the quickest way."))
        !hasRooms -> add(TourStep("empty_action", TourScreen.HOME, "Make your first room", "Group your lights into a room, like \"Living room\", so you can control them together."))
        else -> {
            add(TourStep("room_card", TourScreen.HOME, "This is a room", "Each card controls every light in a room. Its colours show what the lights are doing right now."))
            add(TourStep("room_switch", TourScreen.HOME, "Turn it on or off", "Flip the switch to turn the whole room on or off."))
            add(TourStep("room_card", TourScreen.HOME, "Swipe to dim", "Drag your finger left or right across the card to dim or brighten the room. The bar at the bottom shows the level."))
            if (hasScenes) add(TourStep("quick_scenes", TourScreen.HOME, "Quick scenes", "Tap a scene to set a room's lights in one go."))
            add(TourStep("room_card", TourScreen.HOME, "Open a room", "Tap the card to open the room. Let's look inside."))
            add(TourStep("room_power", TourScreen.ROOM, "Inside a room", "The whole room's switch lives up here, next to Edit, where you can rename it or change its lights."))
            add(TourStep("room_slider", TourScreen.ROOM, "Brightness", "Drag this bar to set the brightness of every light in the room."))
            add(TourStep("room_scenes", TourScreen.ROOM, "Scenes", "Tap \"Save current\" to keep the look you have now, then tap the scene any time to bring it back."))
            add(TourStep("room_tabs", TourScreen.ROOM, "Colour, white & effects", "Switch between a colour wheel, warm-to-cool white, and moving effects like candle or rainbow."))
            add(TourStep("room_wheel", TourScreen.ROOM, "Pick a colour", "Drag the dot on the wheel. Each dot is a light; when they're moving together, they all follow your finger."))
            add(TourStep("room_lights", TourScreen.ROOM, "Each light", "Every bulb in the room, with its own switch and brightness. Tap one to adjust just that light on the wheel."))
        }
    }
    add(TourStep("add_button", TourScreen.HOME, "Add lights", "Pair more bulbs any time with +."))
    add(TourStep("tab_scenes", TourScreen.HOME, "Scenes tab", "Every scene you've saved, from all rooms, in one place."))
    add(TourStep("tab_lights", TourScreen.HOME, "Lights tab", "Every bulb you've paired. Rename, reconnect or remove them here."))
    add(TourStep("tab_settings", TourScreen.HOME, "Settings", "Widgets, Live mode, Quick Settings tiles, and this tour again whenever you need it."))
    add(TourStep("widgets_section", TourScreen.SETTINGS, "Home screen widgets", "Control lights without opening the app. Long-press your home screen → Widgets → Huelight. Pick what the Room widget shows, which scenes the Scene grid has, or add a Shortcut: one button that does whatever you choose."))
    if (android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)) add(
        TourStep(
            "lockscreen_widgets", TourScreen.SETTINGS, "Widgets on your lock screen",
            "On a Galaxy, lock screen widgets from other apps need Samsung's free Good Lock app: install it from the Galaxy Store, " +
                "add the LockStar module, edit your lock screen there and add a Huelight widget. The buttons then work without unlocking.",
        )
    )
    add(TourStep("help_button", TourScreen.SETTINGS, "Need help?", "Tap here for answers to common questions. That's it, enjoy your lights!"))
}
