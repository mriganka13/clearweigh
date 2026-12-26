package io.github.mriganka13.clearweigh.ble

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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.SparseArray
import io.github.mriganka13.clearweigh.BuildConfig
import io.github.mriganka13.clearweigh.ble.protocols.ProtocolRegistry
import io.github.mriganka13.clearweigh.model.BleDiagnosticSnapshot
import io.github.mriganka13.clearweigh.model.DiagnosticPacketEvent
import io.github.mriganka13.clearweigh.model.DiscoveredScale
import io.github.mriganka13.clearweigh.model.GattCharacteristicDump
import io.github.mriganka13.clearweigh.model.GattServiceDump
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.UserPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

enum class BleConnectionState(val label: String) {
    IDLE("Ready"),
    SCANNING("Scanning for scale…"),
    CONNECTING("Connecting…"),
    DISCOVERING("Discovering services…"),
    SUBSCRIBING("Preparing notifications…"),
    WAITING_FOR_MEASUREMENT("Step on your scale"),
    MEASUREMENT_RECEIVED("Measurement received"),
    DISCONNECTED("Disconnected"),
    ERROR("Connection error"),
}

data class BleStatus(
    val state: BleConnectionState = BleConnectionState.IDLE,
    val statusMessage: String = "Tap Connect & Weigh, then step onto your scale.",
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = true,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val activeProtocol: ScaleProtocolType? = null,
    val livePreviewWeightKg: Double? = null,
    val retryAttempt: Int = 0,
    val lastError: String? = null,
)

/**
 * Reliable, single-queue BLE engine for Weight Watchers / Conair & compatible smart scales.
 *
 * Key reliability fixes vs legacy WWScale apps:
 * 1. Explicit TRANSPORT_LE connection on connectGatt (prevents BR/EDR fallback on Pixel devices).
 * 2. Serialized single-in-flight GATT command queue (prevents dropped CCCD/write operations).
 * 3. Automatic retry with backoff when a sleeping scale wakes up mid-weigh-in.
 * 4. Proper BluetoothGatt close() cleanup and Android 13+ callback overload support.
 * 5. Built-in live GATT & raw hex diagnostic recorder for unsupported/custom WW scale models.
 */
class ScaleBleManager(
    private val context: Context,
    private val preferencesProvider: () -> UserPreferences,
) {
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val assembler = ScaleMeasurementAssembler()

    private val _status = MutableStateFlow(BleStatus())
    val status: StateFlow<BleStatus> = _status.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredScale>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredScale>> = _discoveredDevices.asStateFlow()

    private val _diagnostics = MutableStateFlow(BleDiagnosticSnapshot())
    val diagnostics: StateFlow<BleDiagnosticSnapshot> = _diagnostics.asStateFlow()

    private val _measurements = MutableSharedFlow<ScaleMeasurement>(extraBufferCapacity = 16)
    val measurements: SharedFlow<ScaleMeasurement> = _measurements.asSharedFlow()

    private val seenDevices = linkedMapOf<String, DiscoveredScale>()
    private val opQueue = GattOperationQueue(
        scheduler = scheduler,
        onEvent = { dir, target, payload, note ->
            recordDiagnosticEvent(dir, null, target, payload, note)
        },
    )

    private var activeGatt: BluetoothGatt? = null
    private var activeProtocol: ScaleProtocol? = null
    private var targetAddressForAutoConnect: String? = null
    private var isScanning = false
    private var inspectOnly = false
    private var userRequestedStop = false
    private var retryCount = 0
    private var pendingScanTimeout: ScheduledFuture<*>? = null
    private var pendingRetryTask: ScheduledFuture<*>? = null
    private val maxRetries = 2
    private val maxDiagnosticEvents = 200

    fun refreshAdapterState() {
        val adapter = bluetoothAdapter
        _status.update {
            it.copy(
                isBluetoothAvailable = adapter != null,
                isBluetoothEnabled = adapter?.isEnabled == true,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscoveryScan(timeoutSeconds: Long = 25L) {
        if (!ensureReadyToScan()) return
        userRequestedStop = false
        targetAddressForAutoConnect = null
        seenDevices.clear()
        _discoveredDevices.value = emptyList()
        startLeScan(timeoutSeconds, message = "Wake up your scale to see it appear…")
    }

    @SuppressLint("MissingPermission")
    fun connectAndWeigh(preferredAddress: String? = null) {
        if (!ensureReadyToScan()) return
        userRequestedStop = false
        inspectOnly = false
        retryCount = 0
        assembler.reset()
        targetAddressForAutoConnect = preferredAddress ?: preferencesProvider().pairedScaleAddress

        val target = targetAddressForAutoConnect
        if (target != null) {
            // Active scan first to confirm scale is awake & advertising (much more reliable on Pixel
            // with sleeping battery-powered scales than blind connectGatt timeouts).
            seenDevices.clear()
            _discoveredDevices.value = emptyList()
            _status.update {
                it.copy(
                    state = BleConnectionState.SCANNING,
                    statusMessage = "Listening for your scale… step onto it now.",
                    livePreviewWeightKg = null,
                    retryAttempt = 0,
                    lastError = null,
                )
            }
            recordDiagnosticEvent("INFO", null, null, target, "Starting wake-up scan for paired scale")
            startLeScan(
                timeoutSeconds = 40L,
                message = "Listening for your scale… step onto it now.",
            )
        } else {
            startDiscoveryScan(timeoutSeconds = 30L)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(
        address: String,
        displayName: String? = null,
        inspectMode: Boolean = false,
    ) {
        if (!BlePermissions.hasConnectPermission(context)) {
            setError("Bluetooth permission is required to connect.")
            return
        }
        val adapter = bluetoothAdapter ?: run {
            setError("Bluetooth hardware is not available on this device.")
            return
        }
        if (!adapter.isEnabled) {
            setError("Turn on Bluetooth and try again.")
            return
        }

        stopLeScan()
        cancelRetry()
        closeGattOnly()
        userRequestedStop = false
        inspectOnly = inspectMode
        assembler.reset()

        val device = try {
            adapter.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            setError("Invalid Bluetooth address: $address")
            return
        }

        val resolvedName = displayName ?: seenDevices[address]?.name ?: safeDeviceName(device)
        targetAddressForAutoConnect = address

        _diagnostics.value = BleDiagnosticSnapshot(
            deviceName = resolvedName,
            deviceAddress = address,
            advertisedServiceUuids = seenDevices[address]?.serviceUuids.orEmpty(),
            manufacturerDataHex = seenDevices[address]?.manufacturerDataHex.orEmpty(),
            detectedProtocol = seenDevices[address]?.detectedProtocol,
        )
        recordDiagnosticEvent(
            "INFO",
            null,
            null,
            address,
            if (inspectMode) "Connecting in GATT Inspector mode" else "Connecting via TRANSPORT_LE",
        )

        _status.update {
            it.copy(
                state = BleConnectionState.CONNECTING,
                statusMessage = "Connecting to ${resolvedName ?: address}…",
                connectedDeviceName = resolvedName,
                connectedDeviceAddress = address,
                livePreviewWeightKg = null,
                lastError = null,
            )
        }

        @Suppress("DEPRECATION")
        activeGatt = device.connectGatt(
            context,
            false,
            gattCallback,
            BluetoothDevice.TRANSPORT_LE,
        )
    }

    fun stop() {
        userRequestedStop = true
        targetAddressForAutoConnect = null
        cancelRetry()
        stopLeScan()
        closeGattOnly()
        _status.update {
            it.copy(
                state = BleConnectionState.IDLE,
                statusMessage = "Stopped. Tap Connect & Weigh when ready.",
                livePreviewWeightKg = null,
                retryAttempt = 0,
            )
        }
    }

    fun clearDiagnostics() {
        _diagnostics.update { it.copy(events = emptyList()) }
    }

    fun release() {
        stop()
        scheduler.shutdownNow()
    }

    private fun ensureReadyToScan(): Boolean {
        refreshAdapterState()
        val adapter = bluetoothAdapter
        if (adapter == null) {
            setError("This device does not support Bluetooth.")
            return false
        }
        if (!adapter.isEnabled) {
            setError("Bluetooth is turned off. Enable Bluetooth to connect to your scale.")
            return false
        }
        if (!BlePermissions.hasScanPermission(context) || !BlePermissions.hasConnectPermission(context)) {
            setError("Grant Nearby Devices (Bluetooth) permission first.")
            return false
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun startLeScan(timeoutSeconds: Long, message: String) {
        stopLeScan()
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: run {
            setError("BLE scanner unavailable. Toggle Bluetooth and retry.")
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        _status.update {
            it.copy(
                state = BleConnectionState.SCANNING,
                statusMessage = message,
                lastError = null,
            )
        }

        try {
            scanner.startScan(null, settings, scanCallback)
            isScanning = true
        } catch (e: Exception) {
            setError("Failed to start BLE scan: ${e.message}")
            return
        }

        pendingScanTimeout = scheduler.schedule(
            {
                mainHandler.post {
                    if (isScanning) {
                        stopLeScan()
                        val hadTarget = targetAddressForAutoConnect != null
                        if (hadTarget && !userRequestedStop) {
                            _status.update {
                                it.copy(
                                    state = BleConnectionState.IDLE,
                                    statusMessage = "Scale not detected yet. Step on the scale to wake it, then try again.",
                                )
                            }
                        } else if (_status.value.state == BleConnectionState.SCANNING) {
                            _status.update {
                                it.copy(
                                    state = BleConnectionState.IDLE,
                                    statusMessage = if (seenDevices.isEmpty()) {
                                        "No Bluetooth devices found. Make sure your scale screen is lit."
                                    } else {
                                        "Scan finished. Tap your scale to pair & inspect."
                                    },
                                )
                            }
                        }
                    }
                }
            },
            timeoutSeconds,
            TimeUnit.SECONDS,
        )
    }

    @SuppressLint("MissingPermission")
    private fun stopLeScan() {
        pendingScanTimeout?.cancel(false)
        pendingScanTimeout = null
        if (!isScanning) return
        isScanning = false
        try {
            if (BlePermissions.hasScanPermission(context)) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
            // Adapter may have been toggled off.
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeGattOnly() {
        opQueue.clear()
        val gatt = activeGatt
        activeGatt = null
        activeProtocol = null
        if (gatt != null) {
            try {
                gatt.disconnect()
            } catch (_: Exception) {
            }
            try {
                gatt.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun cancelRetry() {
        pendingRetryTask?.cancel(false)
        pendingRetryTask = null
    }

    private fun setError(message: String) {
        recordDiagnosticEvent("ERROR", null, null, "", message)
        _status.update {
            it.copy(
                state = BleConnectionState.ERROR,
                statusMessage = message,
                lastError = message,
            )
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val record = result.scanRecord
            val name = record?.deviceName?.takeIf { it.isNotBlank() } ?: safeDeviceName(device)
            val serviceUuids = record?.serviceUuids?.map { it.uuid }.orEmpty()
            val protocol = ProtocolRegistry.detectProtocol(serviceUuids, deviceName = name)
            val mfgMap = sparseArrayToHexMap(record?.manufacturerSpecificData)
            val likely = ProtocolRegistry.isLikelyScale(name, serviceUuids)

            val discovered = DiscoveredScale(
                address = address,
                name = name,
                rssi = result.rssi,
                serviceUuids = serviceUuids.map { ByteCodec.shortHexLabel(it) },
                manufacturerDataHex = mfgMap,
                detectedProtocol = protocol,
                isLikelyScale = likely,
                lastSeenEpochMillis = System.currentTimeMillis(),
            )
            seenDevices[address] = discovered

            val sorted = seenDevices.values.sortedWith(
                compareByDescending<DiscoveredScale> { it.isLikelyScale }
                    .thenByDescending { it.detectedProtocol != ScaleProtocolType.UNKNOWN_INSPECTABLE }
                    .thenByDescending { it.rssi },
            )
            _discoveredDevices.value = sorted

            val desiredTarget = targetAddressForAutoConnect
            if (desiredTarget != null && desiredTarget.equals(address, ignoreCase = true) && !userRequestedStop) {
                mainHandler.post {
                    if (isScanning) {
                        connectToDevice(address, name, inspectMode = false)
                    }
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            setError("BLE scan failed (code $errorCode). Try toggling Bluetooth off and on.")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (gatt != activeGatt) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    retryCount = 0
                    recordDiagnosticEvent("INFO", null, null, "status=$status", "GATT connected")
                    _status.update {
                        it.copy(
                            state = BleConnectionState.DISCOVERING,
                            statusMessage = "Connected! Discovering scale services…",
                            retryAttempt = 0,
                        )
                    }
                    opQueue.attach(gatt)
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    val lastState = _status.value.state
                    val addr = gatt.device?.address
                    val name = _status.value.connectedDeviceName
                    recordDiagnosticEvent("INFO", null, null, "status=$status", "GATT disconnected")
                    closeGattOnly()

                    if (!userRequestedStop &&
                        lastState != BleConnectionState.MEASUREMENT_RECEIVED &&
                        !inspectOnly &&
                        addr != null &&
                        retryCount < maxRetries
                    ) {
                        retryCount += 1
                        val delayMs = 900L * retryCount
                        _status.update {
                            it.copy(
                                state = BleConnectionState.CONNECTING,
                                statusMessage = "Reconnecting (attempt $retryCount/$maxRetries)…",
                                retryAttempt = retryCount,
                            )
                        }
                        pendingRetryTask = scheduler.schedule(
                            {
                                mainHandler.post {
                                    if (!userRequestedStop) {
                                        connectToDevice(addr, name, inspectMode = false)
                                    }
                                }
                            },
                            delayMs,
                            TimeUnit.MILLISECONDS,
                        )
                    } else {
                        _status.update {
                            it.copy(
                                state = if (lastState == BleConnectionState.MEASUREMENT_RECEIVED) {
                                    BleConnectionState.MEASUREMENT_RECEIVED
                                } else {
                                    BleConnectionState.DISCONNECTED
                                },
                                statusMessage = if (lastState == BleConnectionState.MEASUREMENT_RECEIVED) {
                                    "Weigh-in saved! Scale went back to sleep."
                                } else {
                                    "Scale disconnected (status=$status). Step on it and tap Connect & Weigh."
                                },
                            )
                        }
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (gatt != activeGatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                setError("Service discovery failed (status=$status).")
                return
            }

            val services = gatt.services.orEmpty()
            val serviceDumps = services.map { svc ->
                GattServiceDump(
                    uuid = ByteCodec.shortHexLabel(svc.uuid),
                    isPrimary = svc.type == android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY,
                    characteristics = svc.characteristics.orEmpty().map { ch ->
                        GattCharacteristicDump(
                            uuid = ByteCodec.shortHexLabel(ch.uuid),
                            properties = describeProperties(ch.properties),
                            descriptors = ch.descriptors.orEmpty().map { ByteCodec.shortHexLabel(it.uuid) },
                        )
                    },
                )
            }

            val allCharUuids = services.flatMap { it.characteristics.orEmpty() }.map { it.uuid }.toSet()
            val matchedType = ProtocolRegistry.detectProtocol(
                serviceUuids = services.map { it.uuid },
                deviceName = _status.value.connectedDeviceName,
                characteristicUuids = allCharUuids,
            )
            val matchedProtocol = ProtocolRegistry.protocolFor(matchedType)?.also { it.reset() }
            activeProtocol = matchedProtocol

            _diagnostics.update {
                it.copy(
                    detectedProtocol = matchedType,
                    services = serviceDumps,
                )
            }
            _status.update {
                it.copy(
                    state = BleConnectionState.SUBSCRIBING,
                    activeProtocol = matchedType,
                    statusMessage = if (matchedProtocol != null) {
                        "Matched ${matchedType.shortLabel}. Subscribing…"
                    } else {
                        "Custom scale protocol detected — listening on all notify characteristics for inspection…"
                    },
                )
            }
            recordDiagnosticEvent(
                "INFO",
                null,
                null,
                "${services.size} services",
                "Protocol match: ${matchedType.displayName}",
            )

            // Subscribe to protocol characteristics when matched; otherwise subscribe to ALL
            // notify/indicate characteristics so the user can inspect raw WW scale packets live!
            var subscribedCount = 0
            services.forEach { svc ->
                svc.characteristics.orEmpty().forEach { ch ->
                    val canNotify = (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    val canIndicate = (ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    if (!canNotify && !canIndicate) return@forEach

                    val shouldSubscribe = if (inspectOnly || matchedProtocol == null) {
                        // Skip generic GATT Service Changed (0x2A05) during noisy inspection unless needed
                        ch.uuid != ByteCodec.uuid16(0x2A05)
                    } else {
                        ch.uuid in matchedProtocol.notifyCharacteristicUuids
                    }
                    if (shouldSubscribe) {
                        // Prefer indications if advertised (Bluetooth SIG WSS/BCS & Medisana 78B2 require them).
                        opQueue.enqueueEnableNotifications(ch, useIndication = canIndicate)
                        subscribedCount += 1
                    }
                }
            }

            // Enqueue any protocol init commands (e.g. Medisana/Conair 0x8A81 RTC sync or Chipsea 0xFFF2 user sync)
            if (matchedProtocol != null && !inspectOnly) {
                val parseContext = currentParseContext()
                matchedProtocol.buildInitCommands(parseContext).forEach { cmd ->
                    val char = gatt.getService(cmd.serviceUuid)?.getCharacteristic(cmd.characteristicUuid)
                        ?: services.firstNotNullOfOrNull { it.getCharacteristic(cmd.characteristicUuid) }
                    if (char != null) {
                        opQueue.enqueueWrite(char, cmd.payload, cmd.label, cmd.preferNoResponse)
                    }
                }
            }

            opQueue.whenDrained {
                _status.update {
                    it.copy(
                        state = BleConnectionState.WAITING_FOR_MEASUREMENT,
                        statusMessage = when {
                            inspectOnly || matchedProtocol == null ->
                                "Inspector live ($subscribedCount streams). Step on your scale to capture raw hex packets."
                            subscribedCount == 0 ->
                                "No measurement characteristics matched. Open Scale > Inspector to inspect this model."
                            else ->
                                "Ready! Step onto your scale and wait for the reading to lock."
                        },
                    )
                }
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (gatt != activeGatt) return
            opQueue.completeCurrent(status == BluetoothGatt.GATT_SUCCESS, status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (gatt != activeGatt) return
            opQueue.completeCurrent(status == BluetoothGatt.GATT_SUCCESS, status)
        }

        // Android 13+ (API 33+) callback
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (gatt != activeGatt) return
            handleIncomingPacket(gatt, characteristic.service?.uuid, characteristic.uuid, value)
        }

        // Legacy Android 9-12 callback
        @Deprecated("Deprecated in API 33; kept for Android 9-12 compatibility")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (gatt != activeGatt) return
            val value = characteristic.value ?: return
            handleIncomingPacket(gatt, characteristic.service?.uuid, characteristic.uuid, value)
        }
    }

    private fun handleIncomingPacket(
        gatt: BluetoothGatt,
        serviceUuid: UUID?,
        charUuid: UUID,
        payload: ByteArray,
    ) {
        val hex = ByteCodec.toHex(payload)
        val svcLabel = serviceUuid?.let { ByteCodec.shortHexLabel(it) }
        val charLabel = ByteCodec.shortHexLabel(charUuid)
        val protocol = activeProtocol
        val parseContext = currentParseContext()

        val parsed = if (protocol != null && serviceUuid != null) {
            protocol.parse(serviceUuid, charUuid, payload, parseContext)
        } else {
            // Try fallback across all protocols in case a custom service wraps a known characteristic UUID.
            ProtocolRegistry.allProtocols().firstNotNullOfOrNull { candidate ->
                candidate.parse(serviceUuid ?: charUuid, charUuid, payload, parseContext)
            }
        }

        recordDiagnosticEvent(
            direction = "RX",
            serviceUuid = svcLabel,
            characteristicUuid = charLabel,
            hexPayload = hex,
            note = parsed?.note ?: "raw packet (${payload.size} bytes)",
        )

        // Check if protocol requests replies (e.g., QN-Scale config + time sync, handshake/ack)
        if (protocol != null && serviceUuid != null && !inspectOnly) {
            protocol.buildReplyCommands(serviceUuid, charUuid, payload, parseContext).forEach { reply ->
                val targetChar = gatt.getService(reply.serviceUuid)?.getCharacteristic(reply.characteristicUuid)
                if (targetChar != null) {
                    opQueue.enqueueWrite(targetChar, reply.payload, reply.label, reply.preferNoResponse)
                }
            }
        }

        if (parsed == null) return

        if (!parsed.isFinal) {
            if (parsed.weightKg != null) {
                _status.update {
                    it.copy(
                        livePreviewWeightKg = parsed.weightKg,
                        statusMessage = "Measuring… hold still on the scale.",
                    )
                }
            }
            return
        }

        val measurement = assembler.ingest(
            frame = parsed,
            deviceName = _status.value.connectedDeviceName,
            deviceAddress = _status.value.connectedDeviceAddress,
        ) ?: return

        _status.update {
            it.copy(
                state = BleConnectionState.MEASUREMENT_RECEIVED,
                livePreviewWeightKg = null,
                statusMessage = "Weigh-in captured from ${_status.value.connectedDeviceName ?: "scale"}!",
            )
        }
        _measurements.tryEmit(measurement)
    }

    private fun currentParseContext(): ParseContext {
        val prefs = preferencesProvider()
        return ParseContext(
            now = Instant.now(),
            zoneId = ZoneId.systemDefault(),
            preferredUserSlot = prefs.scaleUserSlot,
            heightCm = if (prefs.heightConfigured) prefs.heightCm else null,
            ageYears = prefs.ageYears,
            isMale = prefs.isMale,
            weightUnit = prefs.weightUnit,
        )
    }

    private fun recordDiagnosticEvent(
        direction: String,
        serviceUuid: String?,
        characteristicUuid: String?,
        hexPayload: String,
        note: String?,
    ) {
        val target = listOfNotNull(characteristicUuid ?: serviceUuid).joinToString("/")
        if (BuildConfig.DEBUG) {
            Log.d("ClearWeighBle", "[$direction $target] $hexPayload ${note?.let { "($it)" }.orEmpty()}")
        }
        val event = DiagnosticPacketEvent(
            timestampEpochMillis = System.currentTimeMillis(),
            direction = direction,
            serviceUuid = serviceUuid,
            characteristicUuid = characteristicUuid,
            hexPayload = hexPayload,
            note = note,
        )
        _diagnostics.update { snapshot ->
            // Deduplicate consecutive identical RX frames so idle spam does not bury real packets.
            val prev = snapshot.events.lastOrNull()
            val updated = if (
                prev != null &&
                direction == "RX" &&
                prev.direction == "RX" &&
                prev.characteristicUuid == characteristicUuid &&
                prev.hexPayload == hexPayload
            ) {
                val count = Regex("""×(\d+)$""").find(prev.note.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val baseNote = prev.note.orEmpty().replace(Regex("""\s*×\d+$"""), "")
                snapshot.events.dropLast(1) + prev.copy(
                    timestampEpochMillis = event.timestampEpochMillis,
                    note = "$baseNote ×${count + 1}".trim(),
                )
            } else {
                (snapshot.events + event).takeLast(maxDiagnosticEvents)
            }
            snapshot.copy(events = updated)
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String? =
        try {
            if (BlePermissions.hasConnectPermission(context)) device.name else null
        } catch (_: SecurityException) {
            null
        }

    private fun sparseArrayToHexMap(data: SparseArray<ByteArray>?): Map<Int, String> {
        if (data == null || data.size() == 0) return emptyMap()
        val result = linkedMapOf<Int, String>()
        for (i in 0 until data.size()) {
            val id = data.keyAt(i)
            val bytes = data.valueAt(i)
            if (bytes != null) {
                result[id] = ByteCodec.toHex(bytes)
            }
        }
        return result
    }

    private fun describeProperties(props: Int): List<String> = buildList {
        if ((props and BluetoothGattCharacteristic.PROPERTY_READ) != 0) add("READ")
        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) add("WRITE")
        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) add("WRITE_NO_RSP")
        if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) add("NOTIFY")
        if ((props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) add("INDICATE")
    }
}
