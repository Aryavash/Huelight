package dev.beam.lights.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

enum class ConnState { DISCONNECTED, CONNECTING, CONNECTED }

/**
 * One GATT connection to one bulb. Android allows only one outstanding GATT operation per
 * connection, so every read/write goes through [op], which serialises them and waits for the
 * matching callback.
 */
@SuppressLint("MissingPermission")
internal class LightConnection(
    private val context: Context,
    val address: String,
    private val listener: Listener,
) {
    interface Listener {
        fun onConnState(address: String, state: ConnState)
        fun onCaps(address: String, hasTemp: Boolean, hasColor: Boolean)
        fun onValue(address: String, uuid: UUID, value: ByteArray)
    }

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var ready = false
    private val connectMutex = Mutex()
    private val opMutex = Mutex()
    @Volatile private var connectSignal: CompletableDeferred<Boolean>? = null
    @Volatile private var opSignal: CompletableDeferred<ByteArray?>? = null

    val isConnected: Boolean get() = ready && gatt != null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                if (!g.discoverServices()) dropped(g)
            } else {
                dropped(g)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(HueGatt.SERVICE)
            ready = status == BluetoothGatt.GATT_SUCCESS && svc != null
            // Shorter connection interval: each GATT op completes in ~10-20 ms instead of ~50+.
            if (ready) runCatching { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
            if (svc != null) {
                listener.onCaps(
                    address,
                    hasTemp = svc.getCharacteristic(HueGatt.TEMPERATURE) != null,
                    hasColor = svc.getCharacteristic(HueGatt.COLOR_XY) != null,
                )
            }
            connectSignal?.complete(ready)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int,
        ) {
            opSignal?.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) {
                opSignal?.complete(if (status == BluetoothGatt.GATT_SUCCESS) ch.value else null)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            opSignal?.complete(if (status == BluetoothGatt.GATT_SUCCESS) ByteArray(0) else null)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            opSignal?.complete(if (status == BluetoothGatt.GATT_SUCCESS) ByteArray(0) else null)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray,
        ) {
            listener.onValue(address, ch.uuid, value)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) listener.onValue(address, ch.uuid, ch.value ?: return)
        }
    }

    private fun dropped(g: BluetoothGatt) {
        val wasCurrent = gatt === g
        runCatching { g.close() }
        if (wasCurrent) {
            gatt = null
            ready = false
            setupDone = false
            connectSignal?.complete(false)
            opSignal?.complete(null)
            listener.onConnState(address, ConnState.DISCONNECTED)
        }
    }

    /** True once current state has been read and notifications enabled on this connection. */
    @Volatile var setupDone = false
        private set

    /**
     * Connects (retrying once, since status 133 is common on first attempts). Does NOT read state:
     * callers send their command first and run [setup] afterwards, so taps feel instant.
     */
    suspend fun connect(): Boolean {
        return connectMutex.withLock {
            if (isConnected) return true
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null || !adapter.isEnabled) return false
            val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return false
            listener.onConnState(address, ConnState.CONNECTING)

            var connected = false
            for (attempt in 0 until 2) {
                val signal = CompletableDeferred<Boolean>()
                connectSignal = signal
                val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                gatt = g
                connected = g != null && (withTimeoutOrNull(10_000) { signal.await() } ?: false)
                connectSignal = null
                if (connected) break
                if (g != null && gatt === g) {
                    gatt = null
                    ready = false
                    runCatching { g.disconnect(); g.close() }
                }
            }
            if (connected) setupDone = false
            listener.onConnState(address, if (connected) ConnState.CONNECTED else ConnState.DISCONNECTED)
            connected
        }
    }

    /** Reads full state and subscribes to changes. Safe to call repeatedly; runs once per connection. */
    suspend fun setup() {
        if (setupDone || !isConnected) return
        setupDone = true
        readAll()
        ALL.forEach { enableNotify(it) }
    }

    suspend fun readAll() {
        for (uuid in ALL) read(uuid)?.let { listener.onValue(address, uuid, it) }
    }

    fun disconnect() {
        val g = gatt ?: return
        gatt = null
        ready = false
        setupDone = false
        runCatching { g.disconnect(); g.close() }
        listener.onConnState(address, ConnState.DISCONNECTED)
    }

    suspend fun read(uuid: UUID): ByteArray? = op(uuid) { g, ch -> g.readCharacteristic(ch) }

    suspend fun write(uuid: UUID, value: ByteArray): Boolean = op(uuid) { g, ch ->
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            ch.value = value
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
    } != null

    private suspend fun enableNotify(uuid: UUID) {
        op(uuid) { g, ch ->
            val canNotify = ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
            val d = ch.getDescriptor(HueGatt.CCCD)
            if (!canNotify || d == null || !g.setCharacteristicNotification(ch, true)) return@op false
            val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                d.value = v
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
        }
    }

    /**
     * Runs one GATT operation. Returns the callback's value (empty array for writes), or null on
     * failure, timeout, missing characteristic or no connection.
     */
    private suspend fun op(
        uuid: UUID,
        start: (BluetoothGatt, BluetoothGattCharacteristic) -> Boolean,
    ): ByteArray? = opMutex.withLock {
        val g = gatt
        if (g == null || !ready) return@withLock null
        val ch = g.getService(HueGatt.SERVICE)?.getCharacteristic(uuid) ?: return@withLock null
        val signal = CompletableDeferred<ByteArray?>()
        opSignal = signal
        try {
            val started = runCatching { start(g, ch) }.getOrDefault(false)
            if (started) withTimeoutOrNull(5_000) { signal.await() } else null
        } finally {
            if (opSignal === signal) opSignal = null
        }
    }

    companion object {
        val ALL = listOf(HueGatt.POWER, HueGatt.BRIGHTNESS, HueGatt.TEMPERATURE, HueGatt.COLOR_XY)
    }
}
