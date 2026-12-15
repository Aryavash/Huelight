package dev.beam.lights.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull

data class FoundLight(
    val address: String,
    val name: String,
    val rssi: Int,
    val bonded: Boolean,
    /** Raw service-data and manufacturer-data payloads from the advertisement. */
    val adPayloads: List<ByteArray> = emptyList(),
)

@SuppressLint("MissingPermission")
object Scanner {
    private fun adapter(context: Context): BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter

    fun isBluetoothOn(context: Context) = adapter(context)?.isEnabled == true

    /**
     * Scans for Hue bulbs (they advertise Signify's 0xFE0F service). [showAll] drops the filter,
     * for bulbs that only advertise while in pairing mode under a different record.
     */
    fun scan(context: Context, showAll: Boolean): Flow<FoundLight> = callbackFlow {
        val scanner = adapter(context)?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("Bluetooth is off"))
            return@callbackFlow
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val name = r.scanRecord?.deviceName ?: r.device.name
                if (showAll && name == null) return
                val rec = r.scanRecord
                val payloads = buildList {
                    rec?.serviceData?.values?.forEach { add(it) }
                    val m = rec?.manufacturerSpecificData
                    if (m != null) for (i in 0 until m.size()) add(m.valueAt(i))
                }
                trySend(
                    FoundLight(
                        address = r.device.address,
                        name = name ?: "Hue light",
                        rssi = r.rssi,
                        bonded = r.device.bondState == BluetoothDevice.BOND_BONDED,
                        adPayloads = payloads,
                    )
                )
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("Scan failed ($errorCode)"))
            }
        }
        val filters = if (showAll) emptyList() else listOf(
            ScanFilter.Builder().setServiceUuid(HueGatt.ADVERTISED).build()
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(filters, settings, cb)
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    /**
     * Hue bulbs already bonded to this phone (e.g. paired before, or by another app on this phone).
     * They can be added without pairing mode.
     */
    fun bondedHue(context: Context): List<FoundLight> = runCatching {
        adapter(context)?.bondedDevices.orEmpty()
            .filter { d ->
                d.type != BluetoothDevice.DEVICE_TYPE_CLASSIC &&
                    (d.uuids?.any { it.uuid == HueGatt.ADVERTISED.uuid } == true ||
                        d.name?.contains("hue", ignoreCase = true) == true)
            }
            .map { FoundLight(it.address, it.name ?: "Hue light", rssi = 0, bonded = true) }
    }.getOrDefault(emptyList())

    /** Bonds with a bulb. The bulb must be in pairing mode. */
    suspend fun bond(context: Context, address: String): Boolean {
        val device = adapter(context)?.getRemoteDevice(address) ?: return false
        if (device.bondState == BluetoothDevice.BOND_BONDED) return true
        if (!device.createBond()) return false
        return withTimeoutOrNull(45_000) {
            var sawBonding = false
            while (true) {
                when (device.bondState) {
                    BluetoothDevice.BOND_BONDED -> return@withTimeoutOrNull true
                    BluetoothDevice.BOND_BONDING -> sawBonding = true
                    BluetoothDevice.BOND_NONE -> if (sawBonding) return@withTimeoutOrNull false
                }
                delay(400)
            }
            @Suppress("UNREACHABLE_CODE")
            false
        } ?: false
    }
}
