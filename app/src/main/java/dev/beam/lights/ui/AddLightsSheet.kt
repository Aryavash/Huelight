package dev.beam.lights.ui

import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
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
fun AddLightsSheet(onDismiss: () -> Unit, intoRoomId: String? = null) {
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
    // Room that new lights go into (null = none). Starts as the room the sheet was opened from.
    var targetRoom by remember { mutableStateOf(intoRoomId ?: data.rooms.singleOrNull()?.id) }
    val bonded = remember { Scanner.bondedHue(context) }

    fun pair(f: FoundLight): kotlinx.coroutines.Job? {
        if (status[f.address] == AddStatus.PAIRING) return null
        status[f.address] = AddStatus.PAIRING
        return scope.launch {
            val ok = Scanner.bond(context, f.address)
            if (ok) {
                val mac = qr?.takeIf { f.matches(it) }?.zigbeeMac
                if (Store.data.value.light(f.address) == null) {
                    val base = f.name.takeUnless { it.isBlank() || it == "Hue light" } ?: "Hue bulb"
                    Store.addLight(Light(f.address, Store.uniqueLightName(base), zigbeeMac = mac))
                }
                targetRoom?.let { Store.addToRoom(it, listOf(f.address)) }
                LightController.refresh(listOf(f.address))
            }
            status[f.address] = if (ok) AddStatus.ADDED else AddStatus.FAILED
        }
    }

    // One bond at a time: Android's Bluetooth stack copes badly with parallel pairing requests.
    fun pairAll(list: List<FoundLight>) {
        scope.launch { list.forEach { pair(it)?.join() } }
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Add lights", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Pair Hue Bluetooth bulbs with this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            if (data.rooms.isNotEmpty()) {
                SectionLabel("Put new lights in")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    item { FilterChip(targetRoom == null, { targetRoom = null }, label = { Text("No room") }) }
                    items(data.rooms, key = { it.id }) { r ->
                        FilterChip(targetRoom == r.id, { targetRoom = r.id }, label = { Text(r.name) })
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AddOption(
                    icon = androidx.compose.ui.res.painterResource(dev.beam.lights.R.drawable.ic_qr),
                    title = "Scan QR code",
                    subtitle = "Fastest · on the bulb",
                    highlighted = true,
                    modifier = Modifier.weight(1f),
                ) { scanQr(context, onResult = { useCode(it) }, onError = { error = it }) }
                AddOption(
                    icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(androidx.compose.material.icons.Icons.Filled.Edit),
                    title = "Type code",
                    subtitle = "HUE:… or 16-digit ID",
                    highlighted = typing,
                    modifier = Modifier.weight(1f),
                ) { typing = !typing }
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

            val pairedHere = bonded.filter { b -> data.light(b.address) == null || status[b.address] != null }
            if (pairedHere.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Already paired with this phone", Modifier.weight(1f))
                    val idle = pairedHere.filter { status[it.address] == null }
                    if (idle.size > 1) TextButton(onClick = { pairAll(idle) }) { Text("Add all") }
                }
                Text(
                    "No pairing mode needed for these.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                pairedHere.forEach { f -> FoundRow(f, isMatch = false, st = status[f.address] ?: AddStatus.IDLE, onAdd = { pair(f) }) }
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                SectionLabel("Nearby bulbs", Modifier.weight(1f))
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

            val list = found.values
                .filter { f -> pairedHere.none { it.address == f.address } }
                .sortedWith(
                    compareByDescending<FoundLight> { f -> qr?.let { f.matches(it) } == true }.thenByDescending { it.rssi }
                )
            fun stOf(f: FoundLight) = status[f.address] ?: if (data.light(f.address) != null) AddStatus.ADDED else AddStatus.IDLE
            val addable = list.filter { stOf(it) == AddStatus.IDLE }
            if (addable.size > 1) {
                FilledTonalButton(onClick = { pairAll(addable) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Add all ${addable.size} nearby bulbs")
                }
            }
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(list, key = { it.address }) { f ->
                    FoundRow(f, isMatch = qr?.let { f.matches(it) } == true, st = stOf(f), onAdd = { pair(f) }, showRssi = true)
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}

/** One bulb in the add list: name, then Add / spinner / Added + Blink. */
@Composable
private fun FoundRow(f: FoundLight, isMatch: Boolean, st: AddStatus, onAdd: () -> Unit, showRssi: Boolean = false) {
    val scope = rememberCoroutineScope()
    val data by Store.data.collectAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (isMatch) Modifier.border(1.5.dp, Amber.copy(alpha = 0.7f), RoundedCornerShape(22.dp)) else Modifier)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(
                if (st == AddStatus.ADDED) Amber.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                androidx.compose.ui.res.painterResource(dev.beam.lights.R.drawable.ic_bulb), null,
                tint = if (st == AddStatus.ADDED) Amber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val shown = data.light(f.address)?.name ?: f.name
            Text(shown, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            if (isMatch) Text("Matches your QR code", style = MaterialTheme.typography.labelMedium, color = Amber)
            Text(
                if (showRssi) "${f.address} · ${f.rssi} dBm" else f.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (st == AddStatus.FAILED) {
                Text(
                    "Pairing failed. Put the bulb in pairing mode and retry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        when (st) {
            AddStatus.IDLE, AddStatus.FAILED -> FilledTonalButton(onClick = onAdd) {
                Text(if (st == AddStatus.FAILED) "Retry" else "Add")
            }
            AddStatus.PAIRING -> CircularProgressIndicator(Modifier.size(24.dp))
            AddStatus.ADDED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Added", color = Amber)
                TextButton(onClick = { scope.launch { LightController.identify(f.address) } }) { Text("Blink") }
            }
        }
    }
}


/** Big tappable option card used at the top of the Add lights sheet. */
@Composable
private fun AddOption(
    icon: androidx.compose.ui.graphics.painter.Painter,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (highlighted) Amber.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, if (highlighted) Amber.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Icon(icon, null, tint = if (highlighted) Amber else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
