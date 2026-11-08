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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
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
        enableEdgeToEdge()
        val openSettings = intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true
        setContent { BeamTheme { BeamRoot(openSettings) } }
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
    }
}

fun hasBluetoothPermission(context: Context) = listOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

private enum class Tab(val label: String) { ROOMS("Rooms"), SCENES("Scenes"), LIGHTS("Lights") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeamRoot(openSettings: Boolean) {
    val context = LocalContext.current
    var granted by rememberSaveable { mutableStateOf(hasBluetoothPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasBluetoothPermission(context)
        if (granted) LightController.refreshAsync(Store.data.value.lights.map { l -> l.address })
    }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Beam talks to your Hue bulbs over Bluetooth", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                "Allow Nearby devices so it can find and control them.",
                modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
                textAlign = TextAlign.Center,
            )
            Button(onClick = {
                val perms = buildList {
                    add(Manifest.permission.BLUETOOTH_SCAN)
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                launcher.launch(perms.toTypedArray())
            }) { Text("Allow") }
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.ROOMS) }
    var settings by rememberSaveable { mutableStateOf(openSettings) }
    var openRoom by rememberSaveable { mutableStateOf<String?>(null) }

    openRoom?.let { id ->
        RoomDetailScreen(id, onBack = { openRoom = null })
        if (settings) SettingsDialog(onDismiss = { settings = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (tab) {
                            Tab.ROOMS -> "Home"
                            Tab.SCENES -> "Scenes"
                            Tab.LIGHTS -> "Lights"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    )
                },
                actions = {
                    IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.ROOMS -> Icons.Default.Home
                                    Tab.SCENES -> Icons.Default.Star
                                    Tab.LIGHTS -> Icons.AutoMirrored.Filled.List
                                },
                                null,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            when (tab) {
                Tab.ROOMS -> RoomsScreen(onGoToLights = { tab = Tab.LIGHTS }, onOpenRoom = { openRoom = it })
                Tab.SCENES -> ScenesScreen()
                Tab.LIGHTS -> LightsScreen()
            }
        }
    }

    if (settings) SettingsDialog(onDismiss = { settings = false })
}
