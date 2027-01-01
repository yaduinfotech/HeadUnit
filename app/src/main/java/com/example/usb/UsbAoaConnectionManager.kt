package com.example.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.transport.ProjectionTransport
import com.example.usb.UsbAoaConstants.toHex16
import com.example.usb.UsbAoaConstants.toHex8
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

/**
 * Production USB Host manager for Android Open Accessory (AOA 1.0 / 2.0) negotiation and
 * full-duplex bulk IN/OUT endpoint transport.
 *
 * Lifecycle:
 * 1. Call [start] once when the head-unit receiver component becomes active.
 * 2. Forward `USB_DEVICE_ATTACHED` intents via [handleAttachedIntent].
 * 3. Call [connectDevice] to request explicit mutable permission (API 34+ compliant), run
 *    control requests 51 -> 52 -> (optional 58) -> 53, await re-enumeration as `0x18D1:0x2D0x`,
 *    and claim the bulk IN/OUT accessory interface.
 * 4. Call [close] when the owner is permanently destroyed to release USB handles and receivers.
 */
class UsbAoaConnectionManager(
    context: Context,
    private val identity: AoaAccessoryIdentity = UsbAoaConstants.DEFAULT_ACCESSORY_IDENTITY,
    private val maxLogEntries: Int = 150,
) : ProjectionTransport, Closeable {

    private val appContext = context.applicationContext
    private val usbManager: UsbManager? =
        appContext.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val actionUsbPermission = "${appContext.packageName}.ACTION_USB_AOA_PERMISSION"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Synchronizes opening/claiming/closing the USB session handle.
    private val sessionMutex = Mutex()
    // Independent read/write mutexes allow simultaneous bulk IN and OUT transfers.
    private val readMutex = Mutex()
    private val writeMutex = Mutex()

    private val logIdCounter = AtomicLong(0L)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    private val _isUsbHostSupported = MutableStateFlow(
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) &&
            usbManager != null,
    )
    val isUsbHostSupported: StateFlow<Boolean> = _isUsbHostSupported.asStateFlow()

    private val _attachedDevices = MutableStateFlow<List<UsbDeviceSnapshot>>(emptyList())
    val attachedDevices: StateFlow<List<UsbDeviceSnapshot>> = _attachedDevices.asStateFlow()

    private val _connectionState = MutableStateFlow<UsbConnectionState>(UsbConnectionState.Idle)
    val connectionState: StateFlow<UsbConnectionState> = _connectionState.asStateFlow()

    private val _eventLog = MutableStateFlow<List<UsbEventLogEntry>>(emptyList())
    val eventLog: StateFlow<List<UsbEventLogEntry>> = _eventLog.asStateFlow()

    private val _requestAudioModeEnabled = MutableStateFlow(false)
    val requestAudioModeEnabled: StateFlow<Boolean> = _requestAudioModeEnabled.asStateFlow()

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var systemReceiverRegistered = false

    @Volatile
    private var consecutiveInstantReadErrors = 0

    @Volatile
    private var activeDevice: UsbDevice? = null

    @Volatile
    private var activeConnection: UsbDeviceConnection? = null

    @Volatile
    private var activeInterface: UsbInterface? = null

    @Volatile
    private var bulkInEndpoint: UsbEndpoint? = null

    @Volatile
    private var bulkOutEndpoint: UsbEndpoint? = null

    @Volatile
    private var pendingHandshakeDeviceId: Int? = null

    @Volatile
    private var lastNegotiatedProtocolVersion: Int? = null

    private var reenumerationTimeoutJob: Job? = null
    private var activeHandshakeJob: Job? = null

    override val transportName: String = "USB-AOA2"

    override val isOpen: Boolean
        get() = activeConnection != null && bulkInEndpoint != null && bulkOutEndpoint != null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val device = intent.extractUsbDevice()

            when (action) {
                actionUsbPermission -> handlePermissionResult(intent, device)
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    scanDevices()
                    if (device != null) {
                        val snapshot = device.toSnapshot()
                        log(
                            LogSeverity.INFO,
                            "USB",
                            "Attached ${snapshot.productLabel} (${snapshot.vidPidFormatted})",
                        )
                        if (snapshot.isAoaMode &&
                            _connectionState.value is UsbConnectionState.WaitingForReenumeration
                        ) {
                            log(
                                LogSeverity.SUCCESS,
                                "AOA",
                                "Device re-enumerated in accessory mode (${snapshot.vidPidFormatted})",
                            )
                            reenumerationTimeoutJob?.cancel()
                            connectDevice(device.deviceId)
                        } else if (_connectionState.value is UsbConnectionState.Idle) {
                            connectDevice(device.deviceId)
                        }
                    }
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    scanDevices()
                    if (device != null) {
                        val snapshot = device.toSnapshot()
                        val isWaitingReenum =
                            _connectionState.value is UsbConnectionState.WaitingForReenumeration
                        val matchesActive = activeDevice?.deviceId == device.deviceId
                        if (isWaitingReenum) {
                            log(
                                LogSeverity.INFO,
                                "AOA",
                                "Expected detach during AOA reset: ${snapshot.vidPidFormatted}",
                            )
                        } else {
                            log(
                                LogSeverity.WARN,
                                "USB",
                                "Detached ${snapshot.productLabel} (${snapshot.vidPidFormatted})",
                            )
                        }
                        if (matchesActive) {
                            scope.launch {
                                releaseConnectionInternal(resetStateToIdle = !isWaitingReenum)
                            }
                        }
                    }
                }
            }
        }
    }

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != actionUsbPermission) return
            handlePermissionResult(intent, intent.extractUsbDevice())
        }
    }

    fun start() {
        if (!receiverRegistered) {
            val permFilter = IntentFilter(actionUsbPermission)
            ContextCompat.registerReceiver(
                appContext,
                permissionReceiver,
                permFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
        if (!systemReceiverRegistered) {
            val systemFilter = IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(
                appContext,
                usbReceiver,
                systemFilter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            systemReceiverRegistered = true
        }

        if (_isUsbHostSupported.value) {
            log(LogSeverity.INFO, "INIT", "USB Host service initialized (API ${Build.VERSION.SDK_INT})")
            scanDevices()
        } else {
            log(
                LogSeverity.WARN,
                "INIT",
                "Device does not declare android.hardware.usb.host feature",
            )
        }
    }

    fun setRequestAudioModeEnabled(enabled: Boolean) {
        _requestAudioModeEnabled.value = enabled
        log(
            LogSeverity.INFO,
            "CFG",
            "AOA 2.0 Request 58 audio mode ${if (enabled) "enabled" else "disabled"}",
        )
    }

    fun clearLog() {
        _eventLog.value = emptyList()
    }

    fun recordExternalLog(severity: LogSeverity, tag: String, message: String) {
        log(severity, tag, message)
    }

    fun scanDevices(): List<UsbDeviceSnapshot> {
        val manager = usbManager
        if (manager == null) {
            _attachedDevices.value = emptyList()
            return emptyList()
        }

        val devices = manager.deviceList.values
            .filter { !isPureUsbHub(it) }
            .sortedBy { it.deviceId }
            .map { it.toSnapshot() }

        _attachedDevices.value = devices
        log(
            LogSeverity.INFO,
            "SCAN",
            if (devices.isEmpty()) {
                "UsbManager scan complete: 0 non-hub devices attached"
            } else {
                "UsbManager scan complete: ${devices.size} device(s) found"
            },
        )
        return devices
    }

    fun handleAttachedIntent(intent: Intent?) {
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device = intent.extractUsbDevice() ?: return
        scanDevices()
        val snapshot = device.toSnapshot()
        log(
            LogSeverity.INFO,
            "INTENT",
            "USB_DEVICE_ATTACHED intent for ${snapshot.productLabel} (${snapshot.vidPidFormatted})",
        )
        connectDevice(device.deviceId)
    }

    fun connectDevice(deviceId: Int) {
        val manager = usbManager ?: run {
            _connectionState.value = UsbConnectionState.Error("UsbManager service unavailable.")
            return
        }

        val device = manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
        if (device == null) {
            scanDevices()
            _connectionState.value = UsbConnectionState.Error(
                "Selected USB device (id=$deviceId) is no longer attached.",
            )
            log(LogSeverity.ERROR, "USB", "Device id=$deviceId disappeared before connect")
            return
        }

        val snapshot = device.toSnapshot()
        if (!manager.hasPermission(device)) {
            requestPermission(device, snapshot)
            return
        }

        activeHandshakeJob?.cancel()
        activeHandshakeJob = scope.launch {
            if (snapshot.isAoaMode) {
                openAccessoryEndpoints(device, snapshot, lastNegotiatedProtocolVersion)
            } else {
                performAoaHandshake(device, snapshot)
            }
        }
    }

    fun disconnect() {
        reenumerationTimeoutJob?.cancel()
        activeHandshakeJob?.cancel()
        pendingHandshakeDeviceId = null
        lastNegotiatedProtocolVersion = null
        scope.launch {
            releaseConnectionInternal(resetStateToIdle = true)
            log(LogSeverity.INFO, "USB", "Session released and endpoints closed")
            scanDevices()
        }
    }

    override suspend fun read(buffer: ByteArray, timeoutMs: Int): Int {
        return withContext(Dispatchers.IO) {
            readMutex.withLock {
                val conn = activeConnection ?: return@withLock -1
                val endpoint = bulkInEndpoint ?: return@withLock -1
                val device = activeDevice ?: return@withLock -1
                val startMs = System.nanoTime() / 1_000_000L
                val result = conn.bulkTransfer(endpoint, buffer, buffer.size, timeoutMs)
                if (result >= 0) {
                    consecutiveInstantReadErrors = 0
                    return@withLock result
                }
                // Android UsbDeviceConnection.bulkTransfer() returns -1 for BOTH idle timeouts
                // and disconnects. Treat timeout/transient -1 as 0 while the device stays attached.
                val stillAttached = isDeviceStillAttached(device.deviceId)
                if (!stillAttached || activeConnection == null) {
                    return@withLock -1
                }
                val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
                val looksLikeTimeout = timeoutMs > 0 && elapsedMs >= (timeoutMs - 60).coerceAtLeast(10)
                if (looksLikeTimeout) {
                    consecutiveInstantReadErrors = 0
                    return@withLock 0
                }
                consecutiveInstantReadErrors += 1
                if (consecutiveInstantReadErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                    log(LogSeverity.ERROR, "USB", "Bulk IN failed $consecutiveInstantReadErrors times in a row")
                    return@withLock -1
                }
                delay(20L)
                0
            }
        }
    }

    override suspend fun write(
        data: ByteArray,
        offset: Int,
        length: Int,
        timeoutMs: Int,
    ): Int {
        require(offset >= 0 && length >= 0 && offset + length <= data.size) {
            "Invalid write range: offset=$offset length=$length size=${data.size}"
        }
        return withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val conn = activeConnection ?: return@withLock -1
                val endpoint = bulkOutEndpoint ?: return@withLock -1
                val payload = if (offset == 0 && length == data.size) {
                    data
                } else {
                    data.copyOfRange(offset, offset + length)
                }
                conn.bulkTransfer(endpoint, payload, payload.size, timeoutMs)
            }
        }
    }

    override fun close() {
        reenumerationTimeoutJob?.cancel()
        activeHandshakeJob?.cancel()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(permissionReceiver) }
            receiverRegistered = false
        }
        if (systemReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(usbReceiver) }
            systemReceiverRegistered = false
        }
        val conn = activeConnection
        val iface = activeInterface
        activeConnection = null
        activeInterface = null
        activeDevice = null
        bulkInEndpoint = null
        bulkOutEndpoint = null
        if (conn != null) {
            if (iface != null) {
                runCatching { conn.releaseInterface(iface) }
            }
            runCatching { conn.close() }
        }
        scope.cancel()
    }

    private fun requestPermission(device: UsbDevice, snapshot: UsbDeviceSnapshot) {
        val manager = usbManager ?: return
        pendingHandshakeDeviceId = device.deviceId
        _connectionState.value = UsbConnectionState.PermissionRequired(snapshot)
        log(
            LogSeverity.INFO,
            "PERM",
            "Requesting explicit USB permission for ${snapshot.productLabel} (${snapshot.vidPidFormatted})",
        )

        // Explicit package-scoped Intent with FLAG_MUTABLE satisfies Android 14+ (API 34+) rules.
        val intent = Intent(actionUsbPermission).apply {
            setPackage(appContext.packageName)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getBroadcast(appContext, device.deviceId, intent, flags)
        manager.requestPermission(device, pendingIntent)
    }

    private fun handlePermissionResult(intent: Intent, device: UsbDevice?) {
        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        scanDevices()

        if (device == null) {
            log(LogSeverity.WARN, "PERM", "Permission broadcast received without UsbDevice extra")
            return
        }

        val snapshot = device.toSnapshot()
        if (!granted) {
            pendingHandshakeDeviceId = null
            _connectionState.value = UsbConnectionState.Error(
                message = "USB permission denied for ${snapshot.productLabel} (${snapshot.vidPidFormatted}).",
                device = snapshot,
            )
            log(LogSeverity.ERROR, "PERM", "Permission denied for ${snapshot.vidPidFormatted}")
            return
        }

        log(LogSeverity.SUCCESS, "PERM", "Permission granted for ${snapshot.vidPidFormatted}")
        if (pendingHandshakeDeviceId == device.deviceId || pendingHandshakeDeviceId == null) {
            pendingHandshakeDeviceId = null
            connectDevice(device.deviceId)
        }
    }

    private suspend fun performAoaHandshake(device: UsbDevice, snapshot: UsbDeviceSnapshot) {
        val manager = usbManager ?: return
        var tempConnection: UsbDeviceConnection? = null

        try {
            sessionMutex.withLock {
                _connectionState.value = UsbConnectionState.Handshaking(
                    device = snapshot,
                    stage = HandshakeStage.OPENING_DEVICE,
                )
                tempConnection = manager.openDevice(device)
            }

            val conn = tempConnection ?: run {
                failHandshake(
                    "UsbManager.openDevice() returned null for ${snapshot.vidPidFormatted}.",
                    snapshot,
                )
                return
            }

            // Step 1: Request 51 — ACCESSORY_GET_PROTOCOL
            _connectionState.value = UsbConnectionState.Handshaking(
                device = snapshot,
                stage = HandshakeStage.GET_PROTOCOL,
            )
            val protocolBuffer = ByteArray(2)
            val protoResult = conn.controlTransfer(
                UsbAoaConstants.REQ_TYPE_IN_VENDOR,
                UsbAoaConstants.REQ_GET_PROTOCOL,
                0,
                0,
                protocolBuffer,
                protocolBuffer.size,
                UsbAoaConstants.CONTROL_TRANSFER_TIMEOUT_MS,
            )
            if (protoResult < 2) {
                failHandshake(
                    "AOA Req 51 (GET_PROTOCOL) failed (returned $protoResult bytes).",
                    snapshot,
                )
                return
            }

            val protocolVersion = UsbAoaConstants.parseProtocolVersion(protocolBuffer)
            log(
                LogSeverity.INFO,
                "AOA-51",
                "GET_PROTOCOL returned v$protocolVersion (raw: 0x${protocolBuffer[0].toInt().toHex8()} 0x${protocolBuffer[1].toInt().toHex8()})",
            )
            if (protocolVersion < 1) {
                failHandshake(
                    "Device ${snapshot.vidPidFormatted} does not support AOA (protocol=$protocolVersion).",
                    snapshot,
                )
                return
            }

            // Step 2: Request 52 — ACCESSORY_SEND_STRING (indices 0..5)
            _connectionState.value = UsbConnectionState.Handshaking(
                device = snapshot,
                stage = HandshakeStage.SEND_STRINGS,
                protocolVersion = protocolVersion,
            )
            for ((index, value) in identity.asIndexedStrings()) {
                val payload = UsbAoaConstants.encodeNullTerminatedUtf8(value)
                val sent = conn.controlTransfer(
                    UsbAoaConstants.REQ_TYPE_OUT_VENDOR,
                    UsbAoaConstants.REQ_SEND_STRING,
                    0,
                    index,
                    payload,
                    payload.size,
                    UsbAoaConstants.CONTROL_TRANSFER_TIMEOUT_MS,
                )
                if (sent < 0) {
                    failHandshake(
                        "AOA Req 52 (SEND_STRING index=$index) failed (returned $sent).",
                        snapshot,
                    )
                    return
                }
                log(LogSeverity.INFO, "AOA-52", "Sent string[$index]=\"$value\" ($sent bytes)")
            }

            // Optional Step 2b: Request 58 — AOA 2.0 SET_AUDIO_MODE (must precede Request 53)
            if (protocolVersion >= 2 && _requestAudioModeEnabled.value) {
                _connectionState.value = UsbConnectionState.Handshaking(
                    device = snapshot,
                    stage = HandshakeStage.SET_AUDIO_MODE,
                    protocolVersion = protocolVersion,
                )
                val audioResult = conn.controlTransfer(
                    UsbAoaConstants.REQ_TYPE_OUT_VENDOR,
                    UsbAoaConstants.REQ_SET_AUDIO_MODE,
                    UsbAoaConstants.AUDIO_MODE_PCM_44100_STEREO_16BIT,
                    0,
                    null,
                    0,
                    UsbAoaConstants.CONTROL_TRANSFER_TIMEOUT_MS,
                )
                if (audioResult < 0) {
                    log(
                        LogSeverity.WARN,
                        "AOA-58",
                        "SET_AUDIO_MODE rejected (code=$audioResult); continuing handshake",
                    )
                } else {
                    log(
                        LogSeverity.INFO,
                        "AOA-58",
                        "Enabled AOA 2.0 2-ch 16-bit PCM audio mode",
                    )
                }
            }

            // Brief settle pause before ACCESSORY_START improves reliability on OEM USB stacks.
            delay(50L)

            // Step 3: Request 53 — ACCESSORY_START
            _connectionState.value = UsbConnectionState.Handshaking(
                device = snapshot,
                stage = HandshakeStage.ACCESSORY_START,
                protocolVersion = protocolVersion,
            )
            val startResult = conn.controlTransfer(
                UsbAoaConstants.REQ_TYPE_OUT_VENDOR,
                UsbAoaConstants.REQ_ACCESSORY_START,
                0,
                0,
                null,
                0,
                UsbAoaConstants.CONTROL_TRANSFER_TIMEOUT_MS,
            )
            if (startResult < 0) {
                failHandshake(
                    "AOA Req 53 (ACCESSORY_START) failed (returned $startResult).",
                    snapshot,
                )
                return
            }

            lastNegotiatedProtocolVersion = protocolVersion
            log(
                LogSeverity.SUCCESS,
                "AOA-53",
                "ACCESSORY_START accepted; awaiting re-enumeration as 0x18D1:0x2D00..0x2D05",
            )
            _connectionState.value = UsbConnectionState.WaitingForReenumeration(
                previousDevice = snapshot,
                protocolVersion = protocolVersion,
            )
            startReenumerationTimeout(snapshot)
        } finally {
            runCatching { tempConnection?.close() }
        }
    }

    private suspend fun openAccessoryEndpoints(
        device: UsbDevice,
        snapshot: UsbDeviceSnapshot,
        protocolVersion: Int?,
    ) {
        val manager = usbManager ?: return
        sessionMutex.withLock {
            releaseLocked()
            _connectionState.value = UsbConnectionState.Handshaking(
                device = snapshot,
                stage = HandshakeStage.CLAIMING_INTERFACE,
                protocolVersion = protocolVersion,
            )

            val candidate = findBulkInterfacePair(device)
            if (candidate == null) {
                failHandshake(
                    "No USB interface with both Bulk IN and Bulk OUT endpoints found on ${snapshot.vidPidFormatted}.",
                    snapshot,
                )
                return
            }

            val conn = manager.openDevice(device)
            if (conn == null) {
                failHandshake(
                    "Failed to open accessory UsbDeviceConnection for ${snapshot.vidPidFormatted}.",
                    snapshot,
                )
                return
            }

            val claimed = conn.claimInterface(candidate.usbInterface, true)
            if (!claimed) {
                runCatching { conn.close() }
                failHandshake(
                    "claimInterface(id=${candidate.usbInterface.id}) failed on ${snapshot.vidPidFormatted}.",
                    snapshot,
                )
                return
            }

            activeDevice = device
            activeConnection = conn
            activeInterface = candidate.usbInterface
            bulkInEndpoint = candidate.inEndpoint
            bulkOutEndpoint = candidate.outEndpoint
            consecutiveInstantReadErrors = 0

            val inDesc = candidate.inEndpoint.toDescriptor()
            val outDesc = candidate.outEndpoint.toDescriptor()

            _connectionState.value = UsbConnectionState.Connected(
                device = snapshot,
                aoaProtocolVersion = protocolVersion,
                interfaceId = candidate.usbInterface.id,
                interfaceClass = candidate.usbInterface.interfaceClass,
                bulkIn = inDesc,
                bulkOut = outDesc,
            )
            log(
                LogSeverity.SUCCESS,
                "READY",
                "Claimed iface ${candidate.usbInterface.id} | IN ${inDesc.addressHex} (${inDesc.maxPacketSize}B) | OUT ${outDesc.addressHex} (${outDesc.maxPacketSize}B)",
            )
        }
    }

    private fun startReenumerationTimeout(previous: UsbDeviceSnapshot) {
        reenumerationTimeoutJob?.cancel()
        reenumerationTimeoutJob = scope.launch {
            delay(UsbAoaConstants.REENUMERATION_TIMEOUT_MS)
            if (_connectionState.value is UsbConnectionState.WaitingForReenumeration) {
                // Check if the OS already enumerated the AOA device without broadcasting attach.
                val aoaDevice = usbManager?.deviceList?.values?.firstOrNull {
                    UsbAoaConstants.isAoaDevice(it.vendorId, it.productId)
                }
                if (aoaDevice != null) {
                    log(
                        LogSeverity.INFO,
                        "AOA",
                        "Discovered re-enumerated AOA device on fallback poll (${aoaDevice.vendorId.toHex16()}:${aoaDevice.productId.toHex16()})",
                    )
                    connectDevice(aoaDevice.deviceId)
                } else {
                    failHandshake(
                        "Timed out waiting for ${previous.productLabel} to re-enumerate in AOA mode (0x18D1:0x2D0x).",
                        previous,
                    )
                }
            }
        }
    }

    private suspend fun releaseConnectionInternal(resetStateToIdle: Boolean) {
        sessionMutex.withLock {
            releaseLocked()
            if (resetStateToIdle) {
                _connectionState.value = UsbConnectionState.Idle
            }
        }
    }

    private fun releaseLocked() {
        val conn = activeConnection
        val iface = activeInterface
        activeConnection = null
        activeInterface = null
        activeDevice = null
        bulkInEndpoint = null
        bulkOutEndpoint = null
        if (conn != null) {
            if (iface != null) {
                runCatching { conn.releaseInterface(iface) }
            }
            runCatching { conn.close() }
        }
    }

    private fun failHandshake(message: String, device: UsbDeviceSnapshot?) {
        _connectionState.value = UsbConnectionState.Error(message = message, device = device)
        log(LogSeverity.ERROR, "AOA", message)
    }

    private fun findBulkInterfacePair(device: UsbDevice): BulkInterfacePair? {
        var fallback: BulkInterfacePair? = null
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null

            for (j in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(j)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) {
                        inEp = ep
                    } else if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) {
                        outEp = ep
                    }
                }
            }

            if (inEp != null && outEp != null) {
                val pair = BulkInterfacePair(iface, inEp, outEp)
                // Prefer vendor-specific AOA interface (class 0xFF, subclass 0xFF) used for AA framing.
                if (iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC) {
                    return pair
                }
                if (fallback == null) {
                    fallback = pair
                }
            }
        }
        return fallback
    }

    private fun isPureUsbHub(device: UsbDevice): Boolean {
        return device.deviceClass == UsbConstants.USB_CLASS_HUB
    }

    private fun UsbDevice.toSnapshot(): UsbDeviceSnapshot {
        val manager = usbManager
        val isAoa = UsbAoaConstants.isAoaDevice(vendorId, productId)
        val safeManufacturer = runCatching { manufacturerName }.getOrNull()
        val safeProduct = runCatching { productName }.getOrNull()
        return UsbDeviceSnapshot(
            deviceId = deviceId,
            deviceName = deviceName,
            vendorId = vendorId,
            productId = productId,
            vendorLabel = UsbAoaConstants.resolveVendorName(vendorId, safeManufacturer),
            productLabel = if (!safeProduct.isNullOrBlank()) {
                safeProduct
            } else if (isAoa) {
                "Android Auto Accessory"
            } else {
                "USB Device (${deviceId})"
            },
            isAoaMode = isAoa,
            hasAdb = UsbAoaConstants.supportsAdb(vendorId, productId),
            hasAccessoryAudio = UsbAoaConstants.supportsAccessoryAudio(vendorId, productId),
            hasPermission = manager?.hasPermission(this) ?: false,
            interfaceCount = interfaceCount,
        )
    }

    private fun UsbEndpoint.toDescriptor(): EndpointDescriptor {
        return EndpointDescriptor(
            address = address,
            isInbound = direction == UsbConstants.USB_DIR_IN,
            maxPacketSize = maxPacketSize,
            endpointNumber = endpointNumber,
        )
    }

    private fun Intent.extractUsbDevice(): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun log(severity: LogSeverity, tag: String, message: String) {
        val entry = UsbEventLogEntry(
            id = logIdCounter.incrementAndGet(),
            timestampLabel = LocalTime.now().format(timeFormatter),
            severity = severity,
            tag = tag,
            message = message,
        )
        _eventLog.update { current ->
            (listOf(entry) + current).take(maxLogEntries)
        }
    }

    fun trimLogs(keepCount: Int) {
        val safeKeep = keepCount.coerceAtLeast(0)
        _eventLog.update { current ->
            if (current.size <= safeKeep) current else current.take(safeKeep)
        }
    }

    private fun isDeviceStillAttached(deviceId: Int): Boolean {
        val manager = usbManager ?: return false
        return manager.deviceList.values.any { it.deviceId == deviceId }
    }

    private data class BulkInterfacePair(
        val usbInterface: UsbInterface,
        val inEndpoint: UsbEndpoint,
        val outEndpoint: UsbEndpoint,
    )

    companion object {
        private const val MAX_CONSECUTIVE_READ_ERRORS = 10
    }
}
