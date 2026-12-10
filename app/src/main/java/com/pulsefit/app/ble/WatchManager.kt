package com.pulsefit.app.ble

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
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** A device found by scanning, or already paired/connected to the phone. */
data class FoundDevice(
    val address: String,
    val name: String?,
    val rssi: Int?,
    val paired: Boolean,
    val device: BluetoothDevice,
)

enum class ConnectionState { Disconnected, Connecting, Connected, Reconnecting }

data class WatchState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val name: String? = null,
    val address: String? = null,
    val batteryPercent: Int? = null,
    val heartRateBpm: Int? = null,
    val heartRateAt: Long? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val firmware: String? = null,
    val services: List<String> = emptyList(),
    val servicesDiscovered: Boolean = false,
    val hasHeartRate: Boolean = false,
    val hasBattery: Boolean = false,
    /** Watch speaks the MoYoung/CRP protocol (service FEEA) — notifications can be pushed. */
    val moYoung: Boolean = false,
    /** Face slot the watch reports showing (MoYoung): 1 = custom photo face, 2+ = built-in. */
    val faceSlot: Int? = null,
    val message: String? = null,
)

/**
 * App-wide owner of the Bluetooth LE connection to the watch.
 *
 * It lives outside the UI so switching tabs never drops the connection. State is
 * published through [StateFlow]s (safe to update from Bluetooth binder threads),
 * GATT operations are serialised through a queue (Android allows only one
 * outstanding read/write at a time), and the last watch is remembered and
 * reconnected automatically.
 */
@SuppressLint("MissingPermission") // every entry point checks hasPermissions() first
object WatchManager {

    private val SVC_HEART_RATE = uuid16("180D")
    private val CHR_HEART_RATE = uuid16("2A37")
    private val SVC_BATTERY = uuid16("180F")
    private val CHR_BATTERY = uuid16("2A19")
    private val SVC_DEVICE_INFO = uuid16("180A")
    private val CHR_MANUFACTURER = uuid16("2A29")
    private val CHR_MODEL = uuid16("2A24")
    private val CHR_FIRMWARE = uuid16("2A26")
    private val DESC_CCCD = uuid16("2902")
    private val SVC_MOYOUNG = uuid16("FEEA")
    private val CHR_MOYOUNG_WRITE = uuid16("FEE2")
    private val CHR_MOYOUNG_REPLY = uuid16("FEE3")

    private val SERVICE_NAMES = mapOf(
        "1800" to "Generic Access", "1801" to "Generic Attribute", "180A" to "Device info",
        "180D" to "Heart rate", "180F" to "Battery", "1814" to "Running speed",
        "1816" to "Cycling speed", "181C" to "User data", "1805" to "Time",
        "FEEA" to "MoYoung (CRP)", "FEE7" to "Vendor (Tencent)", "FEE0" to "Vendor (Mi/Amazfit)", "FE59" to "Nordic DFU",
    )

    private const val PREFS = "watch"
    private const val KEY_ADDRESS = "last_address"
    private const val KEY_NAME = "last_name"
    private const val SCAN_DURATION_MS = 20_000L
    private const val OP_TIMEOUT_MS = 5_000L

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private const val KEY_RESCUE_DONE = "rescue_141_done"
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(WatchState())
    val state: StateFlow<WatchState> = _state.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    val devices: StateFlow<List<FoundDevice>> = _devices.asStateFlow()

    private val found = LinkedHashMap<String, FoundDevice>()
    private var publishPending = false

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var userDisconnect = false
    @Volatile private var retries = 0

    // ---------- setup / permissions ----------

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        savedName()?.let { n -> _state.update { it.copy(name = n, address = savedAddress()) } }
    }

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun adapter(): BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isBluetoothOn(): Boolean = runCatching { adapter()?.isEnabled == true }.getOrDefault(false)

    fun savedAddress(): String? = prefs.getString(KEY_ADDRESS, null)
    private fun savedName(): String? = prefs.getString(KEY_NAME, null)

    private fun setMessage(msg: String?) = _state.update { it.copy(message = msg) }

    // ---------- scanning ----------

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = record(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::record)
        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
            setMessage(
                when (errorCode) {
                    SCAN_FAILED_APPLICATION_REGISTRATION_FAILED ->
                        "Bluetooth is busy. Turn Bluetooth off and on, then scan again."
                    else -> "Scan failed (code $errorCode). Turn Bluetooth off and on, then retry."
                }
            )
        }
    }

    private fun record(result: ScanResult) {
        val dev = result.device
        val name = runCatching { dev.name }.getOrNull() ?: result.scanRecord?.deviceName
        synchronized(found) {
            val prev = found[dev.address]
            found[dev.address] = FoundDevice(
                address = dev.address,
                name = name ?: prev?.name,
                rssi = result.rssi,
                paired = prev?.paired ?: false,
                device = dev,
            )
        }
        schedulePublish()
    }

    /** Coalesces the flood of scan callbacks into at most ~3 UI updates per second. */
    private fun schedulePublish() {
        if (publishPending) return
        publishPending = true
        main.postDelayed({
            publishPending = false
            publishDevices()
        }, 300)
    }

    private fun publishDevices() {
        val list = synchronized(found) { found.values.toList() }
        _devices.value = list.sortedWith(
            compareByDescending<FoundDevice> { looksLikeWatch(it) }
                .thenByDescending { it.name != null }
                .thenByDescending { it.paired }
                .thenByDescending { it.rssi ?: -127 }
        )
    }

    /** Adds paired and already-connected devices: a watch connected to its own app often stops advertising. */
    private fun addKnownDevices() {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val known = buildList {
            runCatching { manager?.getConnectedDevices(BluetoothProfile.GATT) }.getOrNull()?.let(::addAll)
            runCatching { adapter()?.bondedDevices }.getOrNull()?.let(::addAll)
        }
        synchronized(found) {
            known.filter { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }.forEach { dev ->
                val prev = found[dev.address]
                found[dev.address] = FoundDevice(
                    address = dev.address,
                    name = runCatching { dev.name }.getOrNull() ?: prev?.name,
                    rssi = prev?.rssi,
                    paired = true,
                    device = dev,
                )
            }
        }
    }

    private val WATCH_WORDS = listOf("watch", "band", "fit", "gt", "smart", "wear", "amazfit", "mi ", "oraimo", "itel", "tecno", "infinix")

    /** Wearables first: by Bluetooth class when known, else by name; earbuds/TVs sink to the bottom. */
    private fun looksLikeWatch(d: FoundDevice): Boolean {
        val major = runCatching { d.device.bluetoothClass?.majorDeviceClass }.getOrNull()
        if (major == android.bluetooth.BluetoothClass.Device.Major.WEARABLE) return true
        if (major == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO) return false
        val n = d.name?.lowercase() ?: return false
        if (listOf("buds", "air", "pods", "tv", "uhd", "speaker", "headphone").any { it in n }) return false
        return WATCH_WORDS.any { it in n }
    }

    fun startScan() {
        if (!hasPermissions()) { setMessage("Allow Nearby devices / Bluetooth permission first."); return }
        val adapter = adapter() ?: run { setMessage("This phone has no Bluetooth."); return }
        if (!adapter.isEnabled) { setMessage("Bluetooth is off. Turn it on and scan again."); return }
        val scanner = adapter.bluetoothLeScanner ?: run { setMessage("Bluetooth scanner unavailable."); return }

        synchronized(found) { found.clear() }
        addKnownDevices()
        publishDevices()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val ok = runCatching { scanner.startScan(null, settings, scanCallback) }
        if (ok.isFailure) {
            setMessage("Couldn't start scan: ${ok.exceptionOrNull()?.message}")
            return
        }
        _scanning.value = true
        setMessage(null)
        main.removeCallbacks(stopScanRunnable)
        main.postDelayed(stopScanRunnable, SCAN_DURATION_MS)
    }

    private val stopScanRunnable = Runnable { stopScan() }

    fun stopScan() {
        main.removeCallbacks(stopScanRunnable)
        if (_scanning.value) runCatching { adapter()?.bluetoothLeScanner?.stopScan(scanCallback) }
        _scanning.value = false
        publishDevices()
    }

    // ---------- connection ----------

    fun connect(device: BluetoothDevice, name: String?) {
        if (!hasPermissions()) { setMessage("Allow Bluetooth permission first."); return }
        stopScan()
        closeGatt()
        userDisconnect = false
        retries = 0
        val displayName = name ?: runCatching { device.name }.getOrNull() ?: device.address
        prefs.edit().putString(KEY_ADDRESS, device.address).putString(KEY_NAME, displayName).apply()
        _state.value = WatchState(
            connection = ConnectionState.Connecting,
            name = displayName,
            address = device.address,
            message = "Connecting…",
        )
        openGatt(device, autoConnect = false)
    }

    /** Reconnects to the remembered watch, if any (called on app start / resume). */
    fun reconnectSaved(force: Boolean = false) {
        if (!::appContext.isInitialized || !hasPermissions() || !isBluetoothOn()) return
        if (userDisconnect && !force) return // respect an explicit Disconnect until the user reconnects
        if (_state.value.connection != ConnectionState.Disconnected) return
        val address = savedAddress() ?: return
        val device = runCatching { adapter()?.getRemoteDevice(address) }.getOrNull() ?: return
        userDisconnect = false
        retries = 0
        _state.update {
            it.copy(connection = ConnectionState.Reconnecting, name = savedName() ?: address, address = address, message = "Reconnecting…")
        }
        openGatt(device, autoConnect = true)
    }

    fun disconnect() {
        userDisconnect = true
        main.removeCallbacksAndMessages(RETRY_TOKEN)
        closeGatt()
        _state.update {
            WatchState(name = it.name, address = it.address, message = "Disconnected.")
        }
    }

    /** Disconnects and forgets the remembered watch. */
    fun forget() {
        disconnect()
        prefs.edit().clear().apply()
        _state.value = WatchState()
    }

    private val RETRY_TOKEN = Any()

    private fun openGatt(device: BluetoothDevice, autoConnect: Boolean) {
        gatt = runCatching {
            device.connectGatt(appContext, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (gatt == null) {
            _state.update { it.copy(connection = ConnectionState.Disconnected, message = "Couldn't open a connection to the watch.") }
        }
    }

    private fun closeGatt() {
        synchronized(ops) { ops.clear(); opBusy = false }
        main.removeCallbacks(opTimeout)
        gatt?.let { g ->
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
        gatt = null
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val current = gatt
            if (current != null && g != current) { runCatching { g.close() }; return }
            if (userDisconnect) { runCatching { g.close() }; return }
            gatt = g
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                retries = 0
                val name = runCatching { g.device.name }.getOrNull()
                _state.update {
                    it.copy(
                        connection = ConnectionState.Connected,
                        name = name ?: it.name,
                        address = g.device.address,
                        message = "Reading watch…",
                    )
                }
                // Give the link a moment to settle before discovery: avoids many vendor watches dropping it.
                main.postDelayed({ runCatching { gatt?.discoverServices() } }, 600)
                return
            }

            // Disconnected or failed (status 133 / 8 / 19 …).
            runCatching { g.close() }
            gatt = null
            synchronized(ops) { ops.clear(); opBusy = false }
            if (userDisconnect) return

            val device = g.device
            if (retries < 3) {
                retries++
                _state.update {
                    it.copy(
                        connection = ConnectionState.Reconnecting,
                        heartRateBpm = null,
                        message = "Connection lost, retrying ($retries/3)…",
                    )
                }
                main.postAtTime(
                    { if (!userDisconnect) openGatt(device, autoConnect = retries >= 2) },
                    RETRY_TOKEN,
                    android.os.SystemClock.uptimeMillis() + 1_500L * retries,
                )
            } else {
                _state.update {
                    it.copy(
                        connection = ConnectionState.Disconnected,
                        heartRateBpm = null,
                        message = "Watch disconnected (code $status). Keep it close and tap Reconnect.",
                    )
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val services = g.services.orEmpty()
            nonStandardHr = false
            val hr = g.getService(SVC_HEART_RATE)?.getCharacteristic(CHR_HEART_RATE)
            val batt = g.getService(SVC_BATTERY)?.getCharacteristic(CHR_BATTERY)
            val info = g.getService(SVC_DEVICE_INFO)

            _state.update {
                it.copy(
                    services = services.map { s -> serviceLabel(s.uuid) },
                    servicesDiscovered = true,
                    hasHeartRate = hr != null,
                    hasBattery = batt != null,
                    moYoung = g.getService(SVC_MOYOUNG)?.getCharacteristic(CHR_MOYOUNG_WRITE) != null,
                    message = null,
                )
            }

            g.getService(SVC_MOYOUNG)?.let { svc ->
                moChunk = 20
                // 1.4.1 rescue: an untested analog face file (Jieli id 8) made the watch reboot while loading it.
                // As early as possible on every connect until the watch reports a built-in face, switch to
                // built-in face 2 and delete face 8 (deleteJieliWatchFace: B4 13 <count> <id LE32>).
                if (!prefs.getBoolean(KEY_RESCUE_DONE, false)) {
                    android.util.Log.w("PulseFitBle", "rescue: switching to built-in face and deleting face 8")
                    sendMoYoung(com.pulsefit.app.watch.MoYoung.CMD_DISPLAY_FACE, byteArrayOf(2))
                    sendMoYoung(0xB4, byteArrayOf(0x13, 1, 8, 0, 0, 0))
                    main.postDelayed({ sendMoYoung(com.pulsefit.app.watch.MoYoung.CMD_DISPLAY_FACE, byteArrayOf(2)) }, 800)
                }
                // Bigger packets, as the CRP SDK does; the chunk size follows the negotiated MTU.
                enqueue { g.requestMtu(512) }
                svc.getCharacteristic(CHR_MOYOUNG_REPLY)?.let { enableNotify(g, it) }
                main.postDelayed({ sendMoYoung(com.pulsefit.app.watch.MoYoung.CMD_QUERY_FACE, ByteArray(0)) }, 1500)
                // FEE1 (steps / some replies) and FEE6 (file-transfer acks), as the CRP SDK subscribes.
                listOf(uuid16("FEE1"), uuid16("FEE6")).forEach { id ->
                    svc.getCharacteristic(id)?.takeIf { it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 }
                        ?.let { enableNotify(g, it) }
                }
            }

            listOf(CHR_MANUFACTURER, CHR_MODEL, CHR_FIRMWARE).forEach { id ->
                info?.getCharacteristic(id)?.let { c -> enqueue { g.readCharacteristic(c) } }
            }
            batt?.let { c ->
                enqueue { g.readCharacteristic(c) }
                if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) enableNotify(g, c)
            }
            hr?.let { c -> enableNotify(g, c) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION")
            if (status == BluetoothGatt.GATT_SUCCESS) handleValue(c.uuid, c.value ?: ByteArray(0))
            opDone()
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) handleValue(c.uuid, value)
            opDone()
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handleValue(c.uuid, c.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleValue(c.uuid, value)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = opDone()

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                val m = (minOf(mtu, 250) - 3)
                moChunk = (m - m % 4).coerceAtLeast(20)
            }
            opDone()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) android.util.Log.w("PulseFitBle", "write ${c.uuid} failed: $status")
            opDone()
        }
    }

    // ---------- MoYoung / CRP commands ----------

    @Volatile private var moChunk = 20

    /** Receives every FEE3 notification (command replies), for the file-transfer engine. */
    @Volatile var moYoungListener: ((ByteArray) -> Unit)? = null

    val moYoungChunk: Int get() = moChunk

    /** Frames [payload] as MoYoung command [cmd] and writes it to FEE2 in MTU-sized chunks. */
    fun sendMoYoung(cmd: Int, payload: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = g.getService(SVC_MOYOUNG)?.getCharacteristic(CHR_MOYOUNG_WRITE) ?: return false
        val chunk = moChunk
        val frame = com.pulsefit.app.watch.MoYoung.frame(cmd, payload, chunk)
        android.util.Log.d("PulseFitBle", "MoYoung tx: " + frame.joinToString(" ") { "%02X".format(it) })
        var off = 0
        while (off < frame.size) {
            val part = frame.copyOfRange(off, minOf(off + chunk, frame.size))
            off += part.size
            enqueue {
                // FEE2 rejects write requests (status 3); the CRP SDK uses write-without-response.
                val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(c, part, type) == BluetoothGatt.GATT_SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    c.writeType = type
                    @Suppress("DEPRECATION")
                    c.value = part
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(c)
                }
            }
        }
        return true
    }

    /** Writes raw file-transfer bytes (no frame) to FEE6, in MTU-sized pieces. */
    fun sendMoYoungData(data: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = g.getService(SVC_MOYOUNG)?.getCharacteristic(uuid16("FEE6")) ?: return false
        val chunk = moChunk
        var off = 0
        while (off < data.size) {
            val part = data.copyOfRange(off, minOf(off + chunk, data.size))
            off += part.size
            enqueue {
                val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(c, part, type) == BluetoothGatt.GATT_SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    c.writeType = type
                    @Suppress("DEPRECATION")
                    c.value = part
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(c)
                }
            }
        }
        return true
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        enqueue {
            g.setCharacteristicNotification(c, true)
            val cccd = c.getDescriptor(DESC_CCCD) ?: return@enqueue false
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }
    }

    /** Reads the MoYoung live step counter (FEE1: steps, distance m, kcal as 3-byte LE values). */
    fun readMoYoungSteps(): Boolean {
        val g = gatt ?: return false
        val c = g.getService(SVC_MOYOUNG)?.getCharacteristic(uuid16("FEE1")) ?: return false
        if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) return false
        enqueue { g.readCharacteristic(c) }
        return true
    }

    private fun handleValue(id: UUID, data: ByteArray) {
        if (id == CHR_MOYOUNG_REPLY || id.toString().startsWith("0000fee")) {
            android.util.Log.d("PulseFitBle", "MoYoung rx ${id.toString().substring(4, 8)}: " + data.joinToString(" ") { "%02X".format(it) })
            if (id == uuid16("FEE1")) com.pulsefit.app.watch.MoYoungLive.onSteps(data)
            if (id == CHR_MOYOUNG_REPLY) {
                // FE EA <ver> <len> <cmd> <payload>
                if (data.size >= 6 && data[0] == 0xFE.toByte() && data[1] == 0xEA.toByte() &&
                    (data[4].toInt() and 0xFF) == com.pulsefit.app.watch.MoYoung.CMD_QUERY_FACE
                ) {
                    _state.update { it.copy(faceSlot = data[5].toInt() and 0xFF) }
                    if ((data[5].toInt() and 0xFF) in 2..5 && !prefs.getBoolean(KEY_RESCUE_DONE, false)) {
                        prefs.edit().putBoolean(KEY_RESCUE_DONE, true).apply()
                        android.util.Log.w("PulseFitBle", "rescue: watch is on built-in face ${data[5].toInt() and 0xFF}, done")
                    }
                }
                com.pulsefit.app.watch.MoYoungLive.onReply(data)
                com.pulsefit.app.watch.MoYoungFeatures.onReply(data)
                moYoungListener?.invoke(data)
            }
            return
        }
        when (id) {
            CHR_HEART_RATE -> parseHeartRate(data)?.let { bpm ->
                _state.update { it.copy(heartRateBpm = bpm, heartRateAt = System.currentTimeMillis()) }
            }
            CHR_BATTERY -> if (data.isNotEmpty()) {
                _state.update { it.copy(batteryPercent = (data[0].toInt() and 0xFF).coerceIn(0, 100)) }
            }
            CHR_MANUFACTURER -> text(data)?.let { v ->
                android.util.Log.d("PulseFitBle", "manufacturer: $v")
                _state.update { it.copy(manufacturer = v) }
            }
            CHR_MODEL -> text(data)?.let { v -> _state.update { it.copy(model = v) } }
            CHR_FIRMWARE -> text(data)?.let { v -> _state.update { it.copy(firmware = v) } }
        }
    }

    private fun parseHeartRate(data: ByteArray): Int? {
        android.util.Log.d("PulseFitBle", "HR raw: " + data.joinToString(" ") { "%02X".format(it) })
        if (data.size < 2) return null
        val flags = data[0].toInt() and 0xFF
        // Bits 5–7 are reserved in the Bluetooth spec. A watch that sets them (e.g. TECNO Watch Neo sends
        // 17-byte "22 <counter> 80 00 …" frames) is streaming its own protocol over this characteristic.
        if (flags and 0xE0 != 0 || data.size > 12) {
            onNonStandardHeartRate()
            return null
        }
        // Sensor-contact bits: supported (0x04) but not detected (0x02 clear) -> watch is not on a wrist.
        if (flags and 0x04 != 0 && flags and 0x02 == 0) return null
        val sixteenBit = flags and 0x01 != 0
        val bpm = if (sixteenBit) {
            if (data.size < 3) null else (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
        } else {
            data[1].toInt() and 0xFF
        }
        // 0 / 255 are "no reading" placeholders on many watches; anything outside 30–220 is not a pulse.
        return bpm?.takeIf { it in 30..220 }
    }

    @Volatile private var nonStandardHr = false

    private fun onNonStandardHeartRate() {
        if (nonStandardHr) return
        nonStandardHr = true
        _state.update { it.copy(hasHeartRate = false, heartRateBpm = null, heartRateAt = null) }
        // Stop the stream: it isn't a pulse and it keeps the radio busy.
        val g = gatt ?: return
        val c = g.getService(SVC_HEART_RATE)?.getCharacteristic(CHR_HEART_RATE) ?: return
        enqueue {
            g.setCharacteristicNotification(c, false)
            val cccd = c.getDescriptor(DESC_CCCD) ?: return@enqueue false
            val value = BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }
    }

    private fun text(data: ByteArray): String? =
        data.toString(Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }.takeIf { it.isNotBlank() }

    // ---------- GATT operation queue ----------

    private val ops = ArrayDeque<() -> Boolean>()
    private var opBusy = false
    private val opTimeout = Runnable { opDone() }

    private fun enqueue(op: () -> Boolean) {
        synchronized(ops) { ops.addLast(op) }
        main.post { runNext() }
    }

    private fun runNext() {
        val op = synchronized(ops) {
            if (opBusy) return
            ops.removeFirstOrNull()?.also { opBusy = true }
        } ?: return
        val started = runCatching(op).getOrDefault(false)
        if (started) {
            main.postDelayed(opTimeout, OP_TIMEOUT_MS)
        } else {
            synchronized(ops) { opBusy = false }
            main.post { runNext() }
        }
    }

    private fun opDone() {
        main.removeCallbacks(opTimeout)
        synchronized(ops) { opBusy = false }
        main.post { runNext() }
    }

    // ---------- helpers ----------

    private fun uuid16(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

    private fun serviceLabel(uuid: UUID): String {
        val s = uuid.toString()
        val short = if (s.startsWith("0000") && s.endsWith("-0000-1000-8000-00805f9b34fb")) s.substring(4, 8).uppercase() else null
        return when {
            short == null -> "Custom ${s.take(8)}"
            else -> SERVICE_NAMES[short]?.let { "$it ($short)" } ?: short
        }
    }
}
