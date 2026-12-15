package dev.beam.lights.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import dev.beam.lights.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.beam.lights.ble.LightController
import dev.beam.lights.data.Store
import dev.beam.lights.service.LiveService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Beam is always dark, so always use light status/nav bar icons (even when the phone is in light mode).
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val openSettings = intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true
        openRoomRequest.value = intent?.getStringExtra(EXTRA_OPEN_ROOM)
        setContent {
            BeamTheme {
                // Surface gives every screen the theme background and light text colour.
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    BeamRoot(openSettings)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_ROOM)?.let { openRoomRequest.value = it }
    }

    override fun onStart() {
        super.onStart()
        dev.beam.lights.WidgetSync.appVisible = true
        LightController.hold()
        if (hasBluetoothPermission(this)) {
            LightController.refreshAsync(Store.data.value.lights.map { it.address })
            if (Store.data.value.liveMode) LiveService.start(this)
        }
    }

    override fun onStop() {
        dev.beam.lights.WidgetSync.appVisible = false
        LightController.release()
        super.onStop()
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "open_settings"
        const val EXTRA_OPEN_ROOM = "open_room"
    }
}

/** A room a widget asked to open (consumed by the UI). */
internal val openRoomRequest = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

fun hasBluetoothPermission(context: Context) = listOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

private enum class Tab(val label: String, val title: String) {
    ROOMS("Home", "Home"), SCENES("Scenes", "Scenes"), LIGHTS("Lights", "Lights"), SETTINGS("Settings", "Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeamRoot(openSettings: Boolean) {
    val context = LocalContext.current
    val data by Store.data.collectAsState()
    var granted by rememberSaveable { mutableStateOf(hasBluetoothPermission(context)) }
    var guide by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasBluetoothPermission(context)
        if (granted) LightController.refreshAsync(Store.data.value.lights.map { l -> l.address })
    }

    // The interactive tour waits until the main screen is actually showing (after Bluetooth permission).
    var tourPending by rememberSaveable { mutableStateOf(false) }

    // First launch (or first launch after updating): a short intro, then the interactive tour.
    val showGuide = guide || !data.seenGuide
    if (showGuide) GuideDialog(
        onDone = { guide = false; Store.setSeenGuide(true) },
        onStartTour = { guide = false; Store.setSeenGuide(true); tourPending = true },
    )

    if (!granted) {
        PermissionScreen {
            val perms = buildList {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            launcher.launch(perms.toTypedArray())
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(if (openSettings) Tab.SETTINGS else Tab.ROOMS) }
    var openRoom by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val live by LightController.liveUi.collectAsState()

    val roomRequest by openRoomRequest.collectAsState()
    LaunchedEffect(roomRequest) {
        roomRequest?.let { id -> if (data.room(id) != null) { tab = Tab.ROOMS; openRoom = id }; openRoomRequest.value = null }
    }

    fun startTour() {
        adding = false; help = false
        Tour.start(buildTour(data.lights.isNotEmpty(), data.rooms.isNotEmpty(), data.scenes.isNotEmpty()))
    }
    LaunchedEffect(tourPending) { if (tourPending) { tourPending = false; startTour() } }

    // The tour drives navigation: it opens the first room for the in-room steps and comes back out after.
    val tourStep = Tour.current
    LaunchedEffect(tourStep) {
        when (tourStep?.screen) {
            null -> {}
            TourScreen.ROOM -> { tab = Tab.ROOMS; openRoom = data.rooms.firstOrNull()?.id }
            TourScreen.SETTINGS -> { openRoom = null; tab = Tab.SETTINGS }
            else -> { openRoom = null; tab = Tab.ROOMS }
        }
    }

    // Room detail slides over the tabs; back slides it away again.
    AnimatedContent(
        targetState = openRoom,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(240))) togetherWith fadeOut(tween(180))
            } else {
                fadeIn(tween(240)) togetherWith (slideOutHorizontally(tween(280)) { it / 4 } + fadeOut(tween(200)))
            }
        },
        label = "room",
    ) { roomId ->
        if (roomId != null) {
            RoomDetailScreen(roomId, onBack = { openRoom = null })
            return@AnimatedContent
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(tab.title, style = MaterialTheme.typography.headlineMedium)
                            Text(
                                headerSubtitle(tab, data, live),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { help = true }, modifier = Modifier.tourTarget("help_button")) {
                            Icon(Icons.Outlined.Info, "Help and how to use Huelight")
                        }
                        IconButton(onClick = { adding = true }, modifier = Modifier.tourTarget("add_button")) {
                            Icon(Icons.Default.Add, "Add lights")
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                ) {
                    Tab.entries.forEach { t ->
                        val selected = tab == t
                        NavigationBarItem(
                            modifier = Modifier.tourTarget(
                                when (t) {
                                    Tab.ROOMS -> "tab_home"; Tab.SCENES -> "tab_scenes"
                                    Tab.LIGHTS -> "tab_lights"; Tab.SETTINGS -> "tab_settings"
                                }
                            ),
                            selected = selected,
                            onClick = { tab = t },
                            icon = {
                                when (t) {
                                    Tab.ROOMS -> Icon(if (selected) Icons.Filled.Home else Icons.Outlined.Home, null)
                                    Tab.SCENES -> Icon(if (selected) Icons.Filled.Star else Icons.Outlined.Star, null)
                                    Tab.LIGHTS -> Icon(painterResource(R.drawable.ic_bulb), null)
                                    Tab.SETTINGS -> Icon(if (selected) Icons.Filled.Settings else Icons.Outlined.Settings, null)
                                }
                            },
                            label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Crossfade(tab, Modifier.padding(padding), animationSpec = tween(200), label = "tab") { t ->
                Column {
                    when (t) {
                        Tab.ROOMS -> RoomsScreen(onGoToLights = { adding = true }, onOpenRoom = { openRoom = it })
                        Tab.SCENES -> ScenesScreen()
                        Tab.LIGHTS -> LightsScreen()
                        Tab.SETTINGS -> SettingsScreen(
                            onTour = { startTour() },
                            onGuide = { guide = true },
                            onHelp = { help = true },
                        )
                    }
                }
            }
        }
    }

    if (help) HelpDialog(
        onDismiss = { help = false },
        onShowGuide = { help = false; guide = true },
        onStartTour = { help = false; startTour() },
    )
    if (adding) AddLightsSheet(onDismiss = { adding = false })

    // Drawn last, on top of everything in this window.
    TourOverlay()
}

/** One line under the big title that says what's going on right now. */
private fun headerSubtitle(tab: Tab, data: dev.beam.lights.data.AppData, live: Map<String, dev.beam.lights.ble.LiveLight>): String {
    fun plural(n: Int, w: String) = "$n $w" + if (n == 1) "" else "s"
    return when (tab) {
        Tab.ROOMS -> {
            if (data.lights.isEmpty()) "Let's add your first light"
            else {
                val on = data.lights.count { live[it.address]?.state?.on == true }
                if (on == 0) "All lights are off" else "${plural(on, "light")} on"
            }
        }
        Tab.SETTINGS -> "Tour, connection and tiles"
        Tab.SCENES -> if (data.scenes.isEmpty()) "Save a look to reuse it" else plural(data.scenes.size, "scene")
        Tab.LIGHTS -> {
            val c = data.lights.count { live[it.address]?.conn == dev.beam.lights.ble.ConnState.CONNECTED }
            if (data.lights.isEmpty()) "No lights paired yet" else "$c of ${plural(data.lights.size, "light")} connected"
        }
    }
}

@Composable
private fun PermissionScreen(onAllow: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Amber.copy(alpha = 0.45f), Amber.copy(alpha = 0.06f)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_bulb), null, tint = Amber, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text("Huelight talks to your Hue bulbs over Bluetooth", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            "Allow Nearby devices so Huelight can find and control them. Nothing leaves your phone.",
            modifier = Modifier.padding(top = 12.dp, bottom = 32.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Allow Bluetooth access") }
    }
}
