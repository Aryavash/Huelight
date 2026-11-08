package dev.beam.lights.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.beam.lights.ble.FoundLight
import dev.beam.lights.ble.HueQr
import dev.beam.lights.ble.LightController
import dev.beam.lights.ble.Scanner
import dev.beam.lights.ble.matches
import dev.beam.lights.data.Light
import dev.beam.lights.data.Store
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private enum class AddStatus { IDLE, PAIRING, ADDED, FAILED }

/** Opens Google's QR scanner (provided by Play services; no camera permission needed). */
private fun scanQr(context: Context, onResult: (String) -> Unit, onError: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .enableAutoZoom()
        .build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { b -> b.rawValue?.let(onResult) ?: onError("Couldn't read that code") }
        .addOnFailureListener { e -> onError(e.message ?: "QR scanner unavailable") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLightsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val data by Store.data.collectAsState()
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateMapOf<String, FoundLight>() }
    val status = remember { mutableStateMapOf<String, AddStatus>() }
    var showAll by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<HueQr?>(null) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var autoPaired by remember { mutableStateOf(false) }

    fun pair(f: FoundLight) {
        status[f.address] = AddStatus.PAIRING
        scope.launch {
            val ok = Scanner.bond(context, f.address)
            if (ok) {
                val mac = qr?.takeIf { f.matches(it) }?.zigbeeMac
                Store.addLight(Light(f.address, f.name, zigbeeMac = mac))
                LightController.refresh(listOf(f.address))
            }
            status[f.address] = if (ok) AddStatus.ADDED else AddStatus.FAILED
        }
    }

    fun useCode(text: String) {
        val parsed = HueQr.parse(text)
        when {
            parsed == null -> error = "That isn't a Hue light code."
            parsed.zigbeeMac == null -> error = "This code has no light ID (M: field). It may be for a bridge or accessory."
            else -> { qr = parsed; error = null; autoPaired = false; typing = false }
        }
    }

    LaunchedEffect(showAll) {
        found.clear()
        if (!Scanner.isBluetoothOn(context)) error = "Turn Bluetooth on to search."
        Scanner.scan(context, showAll)
            .catch { error = it.message }
            .collect { found[it.address] = it }
    }

    // With a QR code, pair automatically once exactly one nearby bulb matches it.
    val matches = qr?.let { q -> found.values.filter { it.matches(q) } }.orEmpty()
    LaunchedEffect(matches.map { it.address }, qr) {
        val only = matches.singleOrNull() ?: return@LaunchedEffect
        if (!autoPaired && data.light(only.address) == null && status[only.address] == null) {
            autoPaired = true
            pair(only)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Add lights", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    scanQr(context, onResult = { useCode(it) }, onError = { error = it })
                }) { Text("Scan QR code") }
                OutlinedButton(onClick = { typing = !typing }) { Text("Type code") }
            }

            if (typing) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        typed, { typed = it },
                        singleLine = true,
                        label = { Text("HUE:… code or 16-digit ID") },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { useCode(typed) }, enabled = typed.isNotBlank()) { Text("Use") }
                }
            }

            qr?.let { q ->
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(14.dp)
                ) {
                    Text("Looking for the bulb ending ${q.prettyTail}", fontWeight = FontWeight.Medium)
                    Text(
                        when (matches.size) {
                            0 -> "Not seen yet. Power the bulb on and keep the phone close. It must be in pairing mode."
                            1 -> "Found it. Pairing…"
                            else -> "${matches.size} bulbs match. Pick the right one below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Nearby bulbs", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("Show all devices", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(6.dp))
                Switch(showAll, { showAll = it })
            }
            Text(
                "Bulbs accept pairing only in pairing mode: a new or reset bulb for a few minutes after power-on, " +
                    "or after \"Make visible\" in the Philips Hue app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            val list = found.values.sortedWith(
                compareByDescending<FoundLight> { f -> qr?.let { f.matches(it) } == true }.thenByDescending { it.rssi }
            )
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(list, key = { it.address }) { f ->
                    val isMatch = qr?.let { f.matches(it) } == true
                    val already = data.light(f.address) != null
                    val st = status[f.address] ?: if (already) AddStatus.ADDED else AddStatus.IDLE
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name + if (isMatch) "  ·  matches QR" else "", fontWeight = if (isMatch) FontWeight.SemiBold else null)
                            Text("${f.address} · ${f.rssi} dBm", style = MaterialTheme.typography.bodySmall)
                            if (st == AddStatus.FAILED) {
                                Text(
                                    "Pairing failed. Put the bulb in pairing mode and retry.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        when (st) {
                            AddStatus.IDLE, AddStatus.FAILED -> FilledTonalButton(onClick = { pair(f) }) {
                                Text(if (st == AddStatus.FAILED) "Retry" else "Add")
                            }
                            AddStatus.PAIRING -> CircularProgressIndicator(Modifier.size(24.dp))
                            AddStatus.ADDED -> Text("Added", color = Amber)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}
