package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.example.input.ProtoWireReader
import com.example.input.ProtoWireWriter
import com.example.wifi.HotspotCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

data class PairedBluetoothDevice(
    val name: String,
    val address: String,
)

sealed interface BtWirelessState {
    data object Idle : BtWirelessState
    data class Connecting(val deviceName: String) : BtWirelessState
    data class ExchangingWifi(val deviceName: String) : BtWirelessState
    data class WaitingForPhone(val deviceName: String) : BtWirelessState
    data class Error(val message: String) : BtWirelessState
}

/**
 * Pure wire codec for Android Auto Wireless Bluetooth RFCOMM framing:
 * `[length:2 BE][messageId:2 BE][protobufPayload:length]`.
 */
object AaWirelessRfcommCodec {
    val AA_WIRELESS_UUID: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")

    const val MSG_WIFI_START_REQUEST = 1
    const val MSG_WIFI_INFO_REQUEST = 2
    const val MSG_WIFI_INFO_RESPONSE = 3
    const val MSG_WIFI_VERSION_REQUEST = 4
    const val MSG_WIFI_VERSION_RESPONSE = 5
    const val MSG_WIFI_CONNECT_STATUS = 6
    const val MSG_WIFI_START_RESPONSE = 7

    const val SECURITY_MODE_WPA2_PERSONAL = 3
    const val AP_TYPE_DYNAMIC = 1

    data class RfcommMessage(
        val messageId: Int,
        val payload: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RfcommMessage) return false
            return messageId == other.messageId && payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int = 31 * messageId + payload.contentHashCode()
    }

    fun encodeFrame(messageId: Int, payload: ByteArray): ByteArray {
        val out = ByteBuffer.allocate(4 + payload.size).order(ByteOrder.BIG_ENDIAN)
        out.putShort((payload.size and 0xFFFF).toShort())
        out.putShort((messageId and 0xFFFF).toShort())
        out.put(payload)
        return out.array()
    }

    fun readFrame(input: InputStream): RfcommMessage? {
        val header = readFully(input, 4) ?: return null
        val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val length = buf.short.toInt() and 0xFFFF
        val messageId = buf.short.toInt() and 0xFFFF
        val body = if (length > 0) readFully(input, length) ?: return null else ByteArray(0)
        return RfcommMessage(messageId = messageId, payload = body)
    }

    fun buildWifiStartRequest(ipAddress: String, port: Int): ByteArray {
        return ProtoWireWriter().apply {
            writeStringField(1, ipAddress)
            writeVarintField(2, port)
        }.toByteArray()
    }

    fun buildWifiInfoResponse(credentials: HotspotCredentials): ByteArray {
        return ProtoWireWriter().apply {
            writeStringField(1, credentials.ssid)
            writeStringField(2, credentials.passphrase)
            writeStringField(3, credentials.bssid)
            writeVarintField(4, SECURITY_MODE_WPA2_PERSONAL)
            writeVarintField(5, AP_TYPE_DYNAMIC)
        }.toByteArray()
    }

    fun buildWifiVersionResponse(major: Int = 1, minor: Int = 0): ByteArray {
        return ProtoWireWriter().apply {
            writeVarintField(1, major)
            writeVarintField(2, minor)
        }.toByteArray()
    }

    fun parseWifiConnectStatus(payload: ByteArray): Int {
        return ProtoWireReader.parse(payload)[1]?.firstOrNull()?.asInt() ?: 0
    }

    private fun readFully(input: InputStream, count: Int): ByteArray? {
        val buffer = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buffer, offset, count - offset)
            if (read < 0) return null
            offset += read
        }
        return buffer
    }
}

/**
 * Connects to an already-paired Android phone over Bluetooth RFCOMM
 * (no `BLUETOOTH_SCAN` required, Play-policy compliant) to trigger Android Auto Wireless
 * projection toward the head unit's active Local-Only Hotspot TCP `5277` server.
 */
class BluetoothWirelessConnector(
    context: Context,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) : Closeable {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _pairedDevices = MutableStateFlow<List<PairedBluetoothDevice>>(emptyList())
    val pairedDevices: StateFlow<List<PairedBluetoothDevice>> = _pairedDevices.asStateFlow()

    private val _state = MutableStateFlow<BtWirelessState>(BtWirelessState.Idle)
    val state: StateFlow<BtWirelessState> = _state.asStateFlow()

    @Volatile
    private var activeSocket: BluetoothSocket? = null

    private var connectJob: Job? = null

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices(): List<PairedBluetoothDevice> {
        if (!BluetoothHfpTriggerPolicy.hasConnectPermission(appContext)) {
            _pairedDevices.value = emptyList()
            return emptyList()
        }
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            _pairedDevices.value = emptyList()
            return emptyList()
        }
        val devices = runCatching {
            adapter.bondedDevices.orEmpty()
                .map { dev ->
                    PairedBluetoothDevice(
                        name = dev.name?.takeIf { it.isNotBlank() } ?: dev.address,
                        address = dev.address,
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
        _pairedDevices.value = devices
        return devices
    }

    @SuppressLint("MissingPermission")
    fun connectAndTrigger(
        device: PairedBluetoothDevice,
        credentials: HotspotCredentials,
    ) {
        if (!BluetoothHfpTriggerPolicy.hasConnectPermission(appContext)) {
            _state.value = BtWirelessState.Error("Grant Bluetooth permission to connect.")
            return
        }
        if (credentials.hostIp.isBlank()) {
            _state.value = BtWirelessState.Error("Start Hotspot or Port 5277 listener first.")
            return
        }

        cancelConnection(resetState = false)
        _state.value = BtWirelessState.Connecting(device.name)
        onLog(false, "BT", "Opening wireless RFCOMM trigger to ${device.name} (${device.address})")

        connectJob = scope.launch {
            var socket: BluetoothSocket? = null
            try {
                val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter = manager?.adapter
                    ?: throw IOException("Bluetooth adapter unavailable")
                val remote = adapter.getRemoteDevice(device.address)
                socket = openRfcommWithFallback(remote) { active -> activeSocket = active }

                _state.value = BtWirelessState.ExchangingWifi(device.name)
                val out = socket.outputStream
                val input = socket.inputStream

                // Kick off wireless Android Auto by sending WifiStartRequest with our AP IP & port 5277
                sendRfcomm(
                    out = out,
                    messageId = AaWirelessRfcommCodec.MSG_WIFI_START_REQUEST,
                    body = AaWirelessRfcommCodec.buildWifiStartRequest(credentials.hostIp, credentials.port),
                )
                onLog(false, "BT", "Sent WifiStartRequest (${credentials.hostIp}:${credentials.port})")

                var rounds = 0
                while (rounds++ < MAX_RFCOMM_EXCHANGES) {
                    val frame = AaWirelessRfcommCodec.readFrame(input) ?: break
                    when (frame.messageId) {
                        AaWirelessRfcommCodec.MSG_WIFI_VERSION_REQUEST -> {
                            sendRfcomm(
                                out = out,
                                messageId = AaWirelessRfcommCodec.MSG_WIFI_VERSION_RESPONSE,
                                body = AaWirelessRfcommCodec.buildWifiVersionResponse(),
                            )
                            onLog(false, "BT", "Replied WifiVersionResponse (1.0)")
                        }

                        AaWirelessRfcommCodec.MSG_WIFI_INFO_REQUEST -> {
                            if (credentials.ssid.isNotBlank()) {
                                sendRfcomm(
                                    out = out,
                                    messageId = AaWirelessRfcommCodec.MSG_WIFI_INFO_RESPONSE,
                                    body = AaWirelessRfcommCodec.buildWifiInfoResponse(credentials),
                                )
                                onLog(false, "BT", "Sent WifiInfoResponse (SSID=${credentials.ssid})")
                            } else {
                                onLog(true, "BT", "Phone requested Wi-Fi credentials — start Local-Only Hotspot first")
                                _state.value = BtWirelessState.Error("Start Local-Only Hotspot so Wi-Fi credentials can be sent.")
                                return@launch
                            }
                        }

                        AaWirelessRfcommCodec.MSG_WIFI_START_RESPONSE -> {
                            onLog(false, "BT", "Phone acknowledged WifiStartResponse")
                            _state.value = BtWirelessState.WaitingForPhone(device.name)
                            return@launch
                        }

                        AaWirelessRfcommCodec.MSG_WIFI_CONNECT_STATUS -> {
                            val status = AaWirelessRfcommCodec.parseWifiConnectStatus(frame.payload)
                            onLog(false, "BT", "Phone Wi-Fi connect status=$status")
                            if (status == 0) {
                                _state.value = BtWirelessState.WaitingForPhone(device.name)
                                return@launch
                            }
                        }

                        else -> {
                            onLog(false, "BT", "RFCOMM msgId=${frame.messageId} (${frame.payload.size} B)")
                        }
                    }
                }
                _state.value = BtWirelessState.WaitingForPhone(device.name)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                val msg = "Bluetooth trigger failed (${device.name}): ${e.message ?: "unreachable"}"
                onLog(true, "BT", msg)
                _state.value = BtWirelessState.Error(msg)
            } catch (e: SecurityException) {
                val msg = "Bluetooth permission denied."
                onLog(true, "BT", msg)
                _state.value = BtWirelessState.Error(msg)
            } finally {
                runCatching { socket?.close() }
                if (activeSocket === socket) activeSocket = null
            }
        }
    }

    fun cancelConnection(resetState: Boolean = true) {
        connectJob?.cancel()
        connectJob = null
        val s = activeSocket
        activeSocket = null
        runCatching { s?.close() }
        if (resetState) {
            _state.value = BtWirelessState.Idle
        }
    }

    override fun close() {
        cancelConnection(resetState = true)
        scope.cancel()
    }

    @SuppressLint("MissingPermission")
    private fun openRfcommWithFallback(
        remote: android.bluetooth.BluetoothDevice,
        onSocketCreated: (BluetoothSocket) -> Unit,
    ): BluetoothSocket {
        val secure = remote.createRfcommSocketToServiceRecord(AaWirelessRfcommCodec.AA_WIRELESS_UUID)
        onSocketCreated(secure)
        try {
            secure.connect()
            return secure
        } catch (e: IOException) {
            runCatching { secure.close() }
            onLog(false, "BT", "Secure RFCOMM failed (${e.message}); trying insecure channel")
        }
        val insecure = remote.createInsecureRfcommSocketToServiceRecord(AaWirelessRfcommCodec.AA_WIRELESS_UUID)
        onSocketCreated(insecure)
        insecure.connect()
        return insecure
    }

    private fun sendRfcomm(out: OutputStream, messageId: Int, body: ByteArray) {
        out.write(AaWirelessRfcommCodec.encodeFrame(messageId, body))
        out.flush()
    }

    companion object {
        private const val MAX_RFCOMM_EXCHANGES = 8
    }
}
