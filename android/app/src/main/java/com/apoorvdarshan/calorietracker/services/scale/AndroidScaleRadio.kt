package com.apoorvdarshan.calorietracker.services.scale

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.UUID

/**
 * Bluetooth Low Energy as [BluetoothScaleManager] uses it: hearing advertisements, and
 * for scales that need it a connection whose notifications are subscribed to. Nothing
 * else is ever written to a scale.
 *
 * Every method is called on the main thread, and every callback is delivered there.
 *
 * @param usesRadio false under instrumentation, where nothing may touch Bluetooth or ask
 *   for a permission.
 * @param notifyCharacteristics what to subscribe to once connected, by service.
 */
class AndroidScaleRadio(
    context: Context,
    private val usesRadio: Boolean = true,
    private val notifyCharacteristics: Map<String, List<String>> = ScaleDecoder.notifyCharacteristics,
) : ScaleRadio {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override var events: ScaleRadioEvents? = null

    private val adapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var wantsListening = false
    private var wantsAttentive = false
    private var isScanning = false
    private var scanIsAttentive = false

    /** When the last few scans were started, on the clock that keeps running while asleep. */
    private val scanStarts = ArrayDeque<Long>()
    private var isWatchingState = false

    /** The device the advertisement being handled came from, so a connection can be opened to it. */
    private var heardDevice: BluetoothDevice? = null
    private var gatt: BluetoothGatt? = null
    private val pendingSubscriptions = ArrayDeque<BluetoothGattCharacteristic>()

    // -- Availability ------------------------------------------------------------------

    /** The runtime permissions hearing a scale still needs; empty when there is nothing to ask for. */
    fun missingPermissions(): Array<String> =
        if (!usesRadio) emptyArray() else PERMISSIONS.filter { !isGranted(it) }.toTypedArray()

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    override fun availability(): ScaleAvailability {
        if (!usesRadio) return ScaleAvailability.UNKNOWN
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return ScaleAvailability.UNSUPPORTED
        val adapter = adapter ?: return ScaleAvailability.UNSUPPORTED
        if (PERMISSIONS.any { !isGranted(it) }) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ScaleAvailability.UNAUTHORIZED else ScaleAvailability.NEEDS_LOCATION_PERMISSION
        }
        if (!adapter.isEnabled) return ScaleAvailability.POWERED_OFF
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !isLocationOn()) return ScaleAvailability.LOCATION_OFF
        return ScaleAvailability.READY
    }

    private fun isLocationOn(): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED &&
                intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) != BluetoothAdapter.STATE_ON
            ) {
                // Turning Bluetooth off ends a scan and a connection without a word.
                isScanning = false
                main.removeCallbacks(restartLongScan)
                if (gatt != null) lost("Bluetooth is no longer on")
            }
            events?.radioChanged()
        }
    }

    override fun watchState(watching: Boolean) {
        if (!usesRadio || isWatchingState == watching) return
        isWatchingState = watching
        if (watching) {
            val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) filter.addAction(LocationManager.MODE_CHANGED_ACTION)
            ContextCompat.registerReceiver(context, stateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.unregisterReceiver(stateReceiver)
        }
    }

    // -- Hearing advertisements ----------------------------------------------------------

    override fun listen(listening: Boolean, attentive: Boolean) {
        wantsListening = listening && usesRadio
        wantsAttentive = attentive
        applyScan()
    }

    private val retryScan = Runnable { applyScan() }

    /** Android turns a scan that has run for half an hour into one that hears next to nothing. */
    private val restartLongScan = Runnable {
        stopScan()
        applyScan()
    }

    @SuppressLint("MissingPermission")
    private fun applyScan() {
        main.removeCallbacks(retryScan)
        val scanner = if (wantsListening && availability() == ScaleAvailability.READY) adapter?.bluetoothLeScanner else null
        if (scanner == null) {
            stopScan()
            return
        }
        if (isScanning && scanIsAttentive == wantsAttentive) return

        // Android silently ignores an app that starts scanning more than five times in
        // thirty seconds. Whatever is running carries on until there is room for another start.
        val now = SystemClock.elapsedRealtime()
        while (scanStarts.isNotEmpty() && now - scanStarts.first() > SCAN_START_WINDOW_MS) scanStarts.removeFirst()
        if (scanStarts.size >= MAX_SCAN_STARTS) {
            main.postDelayed(retryScan, scanStarts.first() + SCAN_START_WINDOW_MS - now + 500)
            return
        }

        stopScan()
        // Every advertisement is wanted, not one per device: a broadcast scale repeats its
        // advertisement with a new weight each time.
        val settings = ScanSettings.Builder()
            .setScanMode(if (wantsAttentive) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (_: RuntimeException) {
            // A permission taken away or Bluetooth going off in this very moment.
            main.postDelayed(retryScan, SCAN_RETRY_MS)
            return
        }
        isScanning = true
        scanIsAttentive = wantsAttentive
        scanStarts.addLast(now)
        main.postDelayed(restartLongScan, LONG_SCAN_MS)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        main.removeCallbacks(restartLongScan)
        if (!isScanning) return
        isScanning = false
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: RuntimeException) {
            // Bluetooth went off meanwhile; the scan ended with it.
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = heard(result)

        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::heard)

        override fun onScanFailed(errorCode: Int) {
            // "Already started" means it is running.
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) return
            isScanning = false
            main.removeCallbacks(restartLongScan)
            main.removeCallbacks(retryScan)
            main.postDelayed(retryScan, SCAN_RETRY_MS)
        }
    }

    @SuppressLint("MissingPermission")
    private fun heard(result: ScanResult) {
        if (!isScanning) return
        val device = result.device ?: return
        val record = result.scanRecord
        val name = record?.deviceName ?: try {
            device.name
        } catch (_: SecurityException) {
            null
        }
        heardDevice = device
        events?.advertised(
            ScaleAdvertisementParser.parse(record?.bytes, device.address, name),
            device.address,
            result.isConnectable,
            result.rssi,
        )
    }

    // -- A connection --------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    override fun connect(id: String): Boolean {
        if (!usesRadio || availability() != ScaleAvailability.READY) return false
        closeGatt()
        val device = heardDevice?.takeIf { it.address == id } ?: try {
            adapter?.getRemoteDevice(id)
        } catch (_: IllegalArgumentException) {
            null
        } ?: return false
        gatt = try {
            // The form that names the thread its callbacks arrive on; its replacement is
            // newer than the oldest Android this runs on.
            @Suppress("DEPRECATION")
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
        } catch (_: RuntimeException) {
            null
        }
        return gatt != null
    }

    override fun disconnect() = closeGatt()

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        val open = gatt ?: return
        gatt = null
        pendingSubscriptions.clear()
        try {
            open.disconnect()
            open.close()
        } catch (_: RuntimeException) {
            // Already gone.
        }
    }

    /** The connection ended without being asked to. */
    private fun lost(reason: String) {
        closeGatt()
        events?.linkClosed(reason)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(link: BluetoothGatt, status: Int, newState: Int) {
            if (link !== gatt) {
                // A connection that was already given up.
                try {
                    link.close()
                } catch (_: RuntimeException) {
                }
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                events?.linkConnected()
                // Every service is looked at, so the copied details show what the scale
                // offers; only the characteristics that are read get subscribed to.
                if (!link.discoverServices()) lost("could not look at the scale's services")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                lost(if (status == BluetoothGatt.GATT_SUCCESS) "disconnected: by the scale" else "disconnected: status $status")
            }
        }

        override fun onServicesDiscovered(link: BluetoothGatt, status: Int) {
            if (link !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                events?.linkNote("services: status $status")
                return
            }
            val services = link.services.orEmpty()
            events?.linkNote("services: " + services.joinToString(",") { short(it.uuid) })
            pendingSubscriptions.clear()
            for (service in services) {
                val serviceUuid = short(service.uuid)
                val characteristics = service.characteristics.orEmpty()
                events?.linkNote(
                    "$serviceUuid: " + characteristics.joinToString(" ") {
                        "${short(it.uuid)}[${ScaleAdvertisementParser.propertyLetters(it.properties)}]"
                    }
                )
                val wanted = notifyCharacteristics[serviceUuid] ?: continue
                for (characteristic in characteristics) {
                    if (short(characteristic.uuid) in wanted && characteristic.properties and CAN_NOTIFY_OR_INDICATE != 0) {
                        pendingSubscriptions.addLast(characteristic)
                    }
                }
            }
            subscribeToNext(link)
        }

        override fun onDescriptorWrite(link: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (link !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                events?.linkNote("${short(descriptor.characteristic.uuid)}: could not subscribe, status $status")
            }
            subscribeToNext(link)
        }

        @Deprecated("Android 12 and older hand the value over inside the characteristic.")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(link: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            notified(link, characteristic, characteristic.value ?: return)
        }

        override fun onCharacteristicChanged(link: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            notified(link, characteristic, value)
        }
    }

    private fun notified(link: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        if (link !== gatt) return
        events?.linkNotified(short(characteristic.uuid), value)
    }

    /**
     * Subscribing is the only thing ever written to a scale, and only for the
     * characteristics whose format is known. Android takes one such write at a time, so
     * each one waits for the answer to the one before.
     */
    @SuppressLint("MissingPermission")
    private fun subscribeToNext(link: BluetoothGatt) {
        while (true) {
            val characteristic = pendingSubscriptions.removeFirstOrNull() ?: return
            if (!link.setCharacteristicNotification(characteristic, true)) continue
            val descriptor = characteristic.getDescriptor(CLIENT_CONFIGURATION) ?: continue
            val value = if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                link.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = value
                @Suppress("DEPRECATION")
                link.writeDescriptor(descriptor)
            }
            // The answer (onDescriptorWrite) carries on with the next one.
            if (started) return
        }
    }

    private fun short(uuid: UUID): String = ScaleAdvertisementParser.shortUuid(uuid)

    companion object {
        /**
         * What hearing a scale takes. Android 12 and later have permissions for Bluetooth
         * itself, declared as never used for location. Older versions only hand over
         * search results to an app that may see the phone's location.
         */
        val PERMISSIONS: List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        private val CLIENT_CONFIGURATION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val CAN_NOTIFY_OR_INDICATE =
            BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE

        private const val SCAN_START_WINDOW_MS = 30_000L

        /** One fewer than Android allows in [SCAN_START_WINDOW_MS]. */
        private const val MAX_SCAN_STARTS = 4
        private const val SCAN_RETRY_MS = 10_000L

        /** Comfortably inside the half hour after which Android downgrades a scan. */
        private const val LONG_SCAN_MS = 20 * 60_000L
    }
}
