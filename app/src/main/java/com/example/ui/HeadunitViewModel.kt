package com.example.ui

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Intent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioChannelTelemetry
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkConfig
import com.example.audio.AudioSinkType
import com.example.audio.EqPreset
import com.example.audio.MultiChannelAudioHandler
import com.example.audio.SpeedVolumeController
import com.example.audio.SpeedVolumeLevel
import com.example.bluetooth.BluetoothHfpMonitorService
import com.example.bluetooth.BluetoothMonitorState
import com.example.bluetooth.BluetoothMonitorStatus
import com.example.bluetooth.BluetoothWirelessConnector
import com.example.bluetooth.BtWirelessState
import com.example.bluetooth.PairedBluetoothDevice
import com.example.camera.ReverseGearIntentParser
import com.example.data.HeadunitSettings
import com.example.data.HeadunitSettingsRepository
import com.example.input.AapInputMessageId
import com.example.input.ProtoWireReader
import com.example.input.ProtoWireWriter
import com.example.input.SteeringWheelKeyMapper
import com.example.input.TouchAction
import com.example.input.TouchEventSerializer
import com.example.input.TouchTelemetry
import com.example.mic.MicrophoneInputHandler
import com.example.mic.MicrophoneTelemetry
import com.example.protocol.AapAvMessageId
import com.example.protocol.AapChannelId
import com.example.protocol.AapFramingSession
import com.example.protocol.AapMessage
import com.example.protocol.AapServiceDiscoveryBuilder
import com.example.protocol.ChannelTelemetry
import com.example.protocol.DriverPosition
import com.example.protocol.FramingSessionState
import com.example.protocol.NightModePreference
import com.example.protocol.ServiceDiscoveryConfig
import com.example.protocol.tls.DeviceTlsKeystoreManager
import com.example.protocol.tls.TlsCertificateInfo
import com.example.sensors.AapSensorMessageId
import com.example.sensors.SensorEventSerializer
import com.example.sensors.VehicleSensorProvider
import com.example.sensors.VehicleSensorTelemetry
import com.example.system.LowRamProfile
import com.example.transport.ProjectionTransport
import com.example.trip.TripComputer
import com.example.trip.TripSnapshot
import com.example.usb.LogSeverity
import com.example.usb.UsbAoaConnectionManager
import com.example.usb.UsbConnectionState
import com.example.usb.UsbDeviceSnapshot
import com.example.usb.UsbEventLogEntry
import com.example.video.AapVideoMessageId
import com.example.video.H264VideoDecoder
import com.example.video.VideoDecoderConfig
import com.example.video.VideoDecoderState
import com.example.video.VideoResolution
import com.example.video.VideoTelemetry
import com.example.wifi.DiscoveredHeadunitServer
import com.example.wifi.HotspotServerManager
import com.example.wifi.HotspotServerState
import com.example.wifi.LocalSubnetServerScanner
import com.example.wifi.NsdServerDiscovery
import com.example.wifi.TcpConnectionState
import com.example.wifi.TcpHeadunitClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CockpitTab {
    HOME,
    PROJECTION,
    USB,
    WIFI,
    BLUETOOTH,
    HOTSPOT,
    SETTINGS,
}

enum class ConnectionMode {
    USB_AOA,
    WIFI_TCP,
}

data class HeadunitUiState(
    val activeTab: CockpitTab = CockpitTab.HOME,
    val connectionMode: ConnectionMode = ConnectionMode.USB_AOA,
    val isUsbHostSupported: Boolean = false,
    val attachedDevices: List<UsbDeviceSnapshot> = emptyList(),
    val connectionState: UsbConnectionState = UsbConnectionState.Idle,
    val requestAudioModeEnabled: Boolean = false,
    val lastWifiHost: String = "",
    val lastWifiPort: Int = TcpHeadunitClient.DEFAULT_PORT,
    val lastUsbVidPid: String = "",
    val wifiSearchError: String? = null,
    val tcpConnectionState: TcpConnectionState = TcpConnectionState.Idle,
    val isMdnsScanning: Boolean = false,
    val discoveredServers: List<DiscoveredHeadunitServer> = emptyList(),
    val tlsCertificateInfo: TlsCertificateInfo? = null,
    val isGeneratingCert: Boolean = false,
    val framingSessionState: FramingSessionState = FramingSessionState.Idle,
    val channelStats: Map<Int, ChannelTelemetry> = emptyMap(),
    val openChannels: Set<Int> = emptySet(),
    val videoConfig: VideoDecoderConfig = VideoDecoderConfig(),
    val videoDecoderState: VideoDecoderState = VideoDecoderState.WaitingForSurface,
    val videoTelemetry: VideoTelemetry = VideoTelemetry(),
    val touchTelemetry: TouchTelemetry = TouchTelemetry(),
    val audioSinkConfig: AudioSinkConfig = AudioSinkConfig(),
    val audioTelemetry: Map<AudioSinkType, AudioChannelTelemetry> = emptyMap(),
    val eqPreset: EqPreset = EqPreset.FLAT,
    val eqEffectAvailable: Boolean = true,
    val speedVolumeLevel: SpeedVolumeLevel = SpeedVolumeLevel.OFF,
    val speedVolumeGain: Float = 1.0f,
    val btAutoConnectEnabled: Boolean = false,
    val bluetoothMonitorState: BluetoothMonitorState = BluetoothMonitorState(),
    val pairedBluetoothDevices: List<PairedBluetoothDevice> = emptyList(),
    val btWirelessState: BtWirelessState = BtWirelessState.Idle,
    val hotspotServerState: HotspotServerState = HotspotServerState.Idle,
    val hasHotspotPermission: Boolean = false,
    val hudOverlayEnabled: Boolean = false,
    val hudSpeedUnit: HudSpeedUnit = HudSpeedUnit.KMH,
    val tripSnapshot: TripSnapshot = TripSnapshot(),
    val isReverseCameraActive: Boolean = false,
    val driverPosition: DriverPosition = DriverPosition.LEFT,
    val nightModePreference: NightModePreference = NightModePreference.AUTO,
    val autoStartFraming: Boolean = true,
    val microphoneTelemetry: MicrophoneTelemetry = MicrophoneTelemetry(),
    val sensorTelemetry: VehicleSensorTelemetry = VehicleSensorTelemetry(),
    val isFullscreenProjection: Boolean = false,
    val eventLog: List<UsbEventLogEntry> = emptyList(),
) {
    val activeTransportAvailable: Boolean
        get() = connectionState is UsbConnectionState.Connected ||
            tcpConnectionState is TcpConnectionState.Connected
}

class HeadunitViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val memoryProfile = LowRamProfile.detect(appContext)
    private val settingsRepository = HeadunitSettingsRepository(
        context = appContext,
        defaultVideoFps = memoryProfile.defaultVideoFps,
    )
    private val usbManager = UsbAoaConnectionManager(
        context = appContext,
        maxLogEntries = memoryProfile.maxLogEntries,
    )

    private val sharedLogger: (Boolean, String, String) -> Unit = { isError, tag, message ->
        usbManager.recordExternalLog(
            severity = if (isError) LogSeverity.ERROR else LogSeverity.INFO,
            tag = tag,
            message = message,
        )
    }

    private val _activeTab = MutableStateFlow(CockpitTab.HOME)
    private val _connectionMode = MutableStateFlow(ConnectionMode.USB_AOA)
    private val _lastWifiHost = MutableStateFlow("")
    private val _lastWifiPort = MutableStateFlow(TcpHeadunitClient.DEFAULT_PORT)
    private val _lastUsbVidPid = MutableStateFlow("")
    private val _wifiSearchError = MutableStateFlow<String?>(null)
    private val _isGeneratingCert = MutableStateFlow(false)
    private val _touchTelemetry = MutableStateFlow(TouchTelemetry())
    private val _isFullscreenProjection = MutableStateFlow(false)
    private val _isReverseCameraActive = MutableStateFlow(false)
    private val _speedVolumeLevel = MutableStateFlow(SpeedVolumeLevel.OFF)
    private val _speedVolumeGain = MutableStateFlow(1.0f)
    private val _btAutoConnectEnabled = MutableStateFlow(false)
    private val _hudOverlayEnabled = MutableStateFlow(false)
    private val _hudSpeedUnit = MutableStateFlow(HudSpeedUnit.KMH)
    private val _tripSnapshot = MutableStateFlow(TripSnapshot())
    private val _isSubnetScanning = MutableStateFlow(false)
    private val _subnetServers = MutableStateFlow<List<DiscoveredHeadunitServer>>(emptyList())
    private val _driverPosition = MutableStateFlow(DriverPosition.LEFT)
    private val _autoStartFraming = MutableStateFlow(true)
    private val speedVolumeController = SpeedVolumeController()
    private val tripComputer = TripComputer()

    private val tcpClient = TcpHeadunitClient(
        socketBufferBytes = memoryProfile.tcpSocketBufferBytes,
        onLog = sharedLogger,
    )
    private val nsdDiscovery = NsdServerDiscovery(appContext, onLog = sharedLogger)
    private val subnetScanner = LocalSubnetServerScanner(
        context = appContext,
        maxConcurrentProbes = memoryProfile.subnetMaxConcurrentProbes,
        onLog = sharedLogger,
    )
    private val tlsKeystoreManager = DeviceTlsKeystoreManager(appContext, onLog = sharedLogger)
    private val btWirelessConnector = BluetoothWirelessConnector(appContext, onLog = sharedLogger)
    private val hotspotServerManager = HotspotServerManager(
        context = appContext,
        port = TcpHeadunitClient.DEFAULT_PORT,
        onClientAccepted = { remoteIp, port, socket ->
            sharedLogger(false, "AP", "Phone connected to hotspot ($remoteIp:$port)")
            tcpClient.attachSocket(host = remoteIp, port = port, connectedSocket = socket)
        },
        onLog = sharedLogger,
    )
    private val _hasHotspotPermission = MutableStateFlow(hotspotServerManager.hasRequiredPermission())

    private lateinit var framingSession: AapFramingSession
    private lateinit var micHandler: MicrophoneInputHandler
    private lateinit var sensorProvider: VehicleSensorProvider

    private val videoDecoder = H264VideoDecoder(
        initialConfig = VideoDecoderConfig(targetFps = memoryProfile.defaultVideoFps),
        maxQueuedPackets = memoryProfile.videoQueueCapacity,
        maxInputSizeBytes = memoryProfile.videoMaxInputBytes,
        onFrameRenderedAck = { sessionId -> sendMediaAck(AapChannelId.VIDEO, sessionId) },
        onLog = sharedLogger,
    )
    private val audioHandler = MultiChannelAudioHandler(
        initialConfig = AudioSinkConfig(),
        maxQueuePacketsPerChannel = memoryProfile.audioQueueCapacity,
        onAudioAck = { channelId -> sendMediaAck(channelId, activeAudioSessions[channelId] ?: 0) },
        onLog = sharedLogger,
    )

    private val activeAudioSessions = mutableMapOf<Int, Int>()
    private var autoStartedUsb = false
    private var autoStartedWifi = false
    private var lastStartedTcpConnectionId = -1L
    private var wifiAutoAttemptedThisCycle = false
    private var usbAutoAttemptedThisCycle = false
    private var fullscreenAutoOpenedForSession = false
    private var wifiSearchTimeoutJob: Job? = null
    private var subnetScanJob: Job? = null
    private var tripTickerJob: Job? = null

    private val mergedWifiScanningFlow = combine(
        nsdDiscovery.isScanning,
        _isSubnetScanning,
    ) { nsd, subnet -> nsd || subnet }

    private val mergedWifiServersFlow = combine(
        nsdDiscovery.servers,
        _subnetServers,
    ) { nsdList, subnetList ->
        (nsdList + subnetList)
            .distinctBy { it.endpointKey }
            .sortedBy { it.serviceName }
    }

    private val usbSnapshotFlow = combine(
        usbManager.isUsbHostSupported,
        usbManager.attachedDevices,
        usbManager.connectionState,
        usbManager.eventLog,
        usbManager.requestAudioModeEnabled,
    ) { hostSupported, devices, connection, log, audioMode ->
        UsbSlice(hostSupported, devices, connection, log, audioMode)
    }

    private val wifiSnapshotFlow = combine(
        _connectionMode,
        _lastWifiHost,
        _lastWifiPort,
        _wifiSearchError,
        tcpClient.connectionState,
    ) { mode, lastHost, lastPort, searchError, tcpState ->
        WifiSlice(mode, lastHost, lastPort, searchError, tcpState)
    }

    private val eqAndReverseFlow = combine(
        audioHandler.eqPreset,
        audioHandler.eqEffectAvailable,
        _isReverseCameraActive,
    ) { eqPreset, eqAvailable, reverseActive ->
        EqAndReverseSlice(eqPreset, eqAvailable, reverseActive)
    }

    private val hudFlow = combine(
        _hudOverlayEnabled,
        _hudSpeedUnit,
        _tripSnapshot,
    ) { hudEnabled, hudUnit, trip ->
        Triple(hudEnabled, hudUnit, trip)
    }

    private val svcAndBtFlow = combine(
        _speedVolumeLevel,
        _speedVolumeGain,
        _btAutoConnectEnabled,
        BluetoothMonitorStatus.state,
        hudFlow,
    ) { level, gain, btEnabled, btState, (hudEnabled, hudUnit, trip) ->
        SvcAndBtSlice(level, gain, btEnabled, btState, hudEnabled, hudUnit, trip)
    }

    private val extraSettingsFlow = combine(
        _driverPosition,
        _autoStartFraming,
        _lastUsbVidPid,
        eqAndReverseFlow,
        svcAndBtFlow,
    ) { driverPos, autoStart, lastUsb, eqAndReverse, svcAndBt ->
        ExtraSettingsSlice(
            driverPosition = driverPos,
            autoStartFraming = autoStart,
            lastUsbVidPid = lastUsb,
            eqPreset = eqAndReverse.eqPreset,
            eqEffectAvailable = eqAndReverse.eqEffectAvailable,
            isReverseCameraActive = eqAndReverse.isReverseCameraActive,
            speedVolumeLevel = svcAndBt.speedVolumeLevel,
            speedVolumeGain = svcAndBt.speedVolumeGain,
            btAutoConnectEnabled = svcAndBt.btAutoConnectEnabled,
            bluetoothMonitorState = svcAndBt.bluetoothMonitorState,
            hudOverlayEnabled = svcAndBt.hudOverlayEnabled,
            hudSpeedUnit = svcAndBt.hudSpeedUnit,
            tripSnapshot = svcAndBt.tripSnapshot,
        )
    }

    val uiState: StateFlow<HeadunitUiState>

    init {
        micHandler = MicrophoneInputHandler(
            context = appContext,
            onPcmFrameReady = { timestampedPacket ->
                if (framingSession.sessionState.value is FramingSessionState.Active) {
                    framingSession.sendMessage(
                        channelId = AapChannelId.MICROPHONE,
                        messageId = AapAvMessageId.MEDIA_WITH_TIMESTAMP,
                        body = timestampedPacket,
                        isControl = false,
                        encrypt = true,
                    )
                } else {
                    false
                }
            },
            onLog = sharedLogger,
        )

        sensorProvider = VehicleSensorProvider(
            context = appContext,
            onSensorEventReady = { _, protoPayload ->
                if (framingSession.sessionState.value is FramingSessionState.Active) {
                    viewModelScope.launch {
                        val sent = framingSession.sendMessage(
                            channelId = AapChannelId.SENSOR,
                            messageId = AapSensorMessageId.SENSOR_EVENT_INDICATION,
                            body = protoPayload,
                            isControl = false,
                            encrypt = true,
                        )
                        if (sent) {
                            sensorProvider.recordEventSent()
                        }
                    }
                }
            },
            onLog = sharedLogger,
        )

        framingSession = AapFramingSession(
            keystoreManager = tlsKeystoreManager,
            serviceDiscoveryConfigProvider = { buildCurrentServiceDiscoveryConfig() },
            onLog = sharedLogger,
            incomingBufferCapacity = memoryProfile.framingIncomingBufferCapacity,
        )

        val liveProtocolFlow = combine(
            mergedWifiScanningFlow,
            mergedWifiServersFlow,
            tlsKeystoreManager.certificateInfo,
            _isGeneratingCert,
            framingSession.sessionState,
        ) { scanning, servers, certInfo, generating, framingState ->
            ProtocolSlice(scanning, servers, certInfo, generating, framingState)
        }

        val liveVideoFlow = combine(
            videoDecoder.config,
            videoDecoder.decoderState,
            videoDecoder.telemetry,
            _touchTelemetry,
            _isFullscreenProjection,
        ) { cfg, state, telemetry, touch, fullscreen ->
            VideoSlice(cfg, state, telemetry, touch, fullscreen)
        }

        val liveMediaAndSensorsFlow = combine(
            audioHandler.config,
            audioHandler.telemetry,
            micHandler.telemetry,
            sensorProvider.telemetry,
            extraSettingsFlow,
        ) { audioCfg, audioTel, micTel, sensorTel, extra ->
            MediaAndSensorsSlice(
                audioConfig = audioCfg,
                audioTelemetry = audioTel,
                micTelemetry = micTel,
                sensorTelemetry = sensorTel,
                driverPosition = extra.driverPosition,
                autoStartFraming = extra.autoStartFraming,
                lastUsbVidPid = extra.lastUsbVidPid,
                eqPreset = extra.eqPreset,
                eqEffectAvailable = extra.eqEffectAvailable,
                isReverseCameraActive = extra.isReverseCameraActive,
                speedVolumeLevel = extra.speedVolumeLevel,
                speedVolumeGain = extra.speedVolumeGain,
                btAutoConnectEnabled = extra.btAutoConnectEnabled,
                bluetoothMonitorState = extra.bluetoothMonitorState,
                hudOverlayEnabled = extra.hudOverlayEnabled,
                hudSpeedUnit = extra.hudSpeedUnit,
                tripSnapshot = extra.tripSnapshot,
            )
        }

        val wirelessFlow = combine(
            btWirelessConnector.pairedDevices,
            btWirelessConnector.state,
            hotspotServerManager.state,
            _hasHotspotPermission,
        ) { paired, btState, apState, apPerm ->
            WirelessSlice(paired, btState, apState, apPerm)
        }

        uiState = combine(
            combine(_activeTab, usbSnapshotFlow, wifiSnapshotFlow) { tab, usb, wifi ->
                Triple(tab, usb, wifi)
            },
            combine(liveProtocolFlow, framingSession.channelStats, framingSession.openChannels) { proto, stats, open ->
                Triple(proto, stats, open)
            },
            liveVideoFlow,
            liveMediaAndSensorsFlow,
            wirelessFlow,
        ) { (tab, usb, wifi), (protocol, stats, open), video, media, wireless ->
            HeadunitUiState(
                activeTab = tab,
                connectionMode = wifi.mode,
                isUsbHostSupported = usb.hostSupported,
                attachedDevices = usb.devices,
                connectionState = usb.connection,
                requestAudioModeEnabled = usb.audioMode,
                lastWifiHost = wifi.lastHost,
                lastWifiPort = wifi.lastPort,
                lastUsbVidPid = media.lastUsbVidPid,
                wifiSearchError = wifi.searchError,
                tcpConnectionState = wifi.tcpState,
                isMdnsScanning = protocol.scanning,
                discoveredServers = protocol.servers,
                tlsCertificateInfo = protocol.certInfo,
                isGeneratingCert = protocol.generatingCert,
                framingSessionState = protocol.framingState,
                channelStats = stats,
                openChannels = open,
                videoConfig = video.config,
                videoDecoderState = video.state,
                videoTelemetry = video.telemetry,
                touchTelemetry = video.touchTelemetry,
                audioSinkConfig = media.audioConfig,
                audioTelemetry = media.audioTelemetry,
                eqPreset = media.eqPreset,
                eqEffectAvailable = media.eqEffectAvailable,
                speedVolumeLevel = media.speedVolumeLevel,
                speedVolumeGain = media.speedVolumeGain,
                btAutoConnectEnabled = media.btAutoConnectEnabled,
                bluetoothMonitorState = media.bluetoothMonitorState,
                pairedBluetoothDevices = wireless.pairedDevices,
                btWirelessState = wireless.btState,
                hotspotServerState = wireless.hotspotState,
                hasHotspotPermission = wireless.hasHotspotPermission,
                hudOverlayEnabled = media.hudOverlayEnabled,
                hudSpeedUnit = media.hudSpeedUnit,
                tripSnapshot = media.tripSnapshot,
                isReverseCameraActive = media.isReverseCameraActive,
                driverPosition = media.driverPosition,
                nightModePreference = media.sensorTelemetry.nightModePreference,
                autoStartFraming = media.autoStartFraming,
                microphoneTelemetry = media.micTelemetry,
                sensorTelemetry = media.sensorTelemetry,
                isFullscreenProjection = video.fullscreen,
                eventLog = usb.log,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HeadunitUiState(),
        )

        usbManager.start()
        sensorProvider.start()
        BluetoothMonitorStatus.refreshCapabilities(appContext)

        viewModelScope.launch {
            runCatching { settingsRepository.settingsFlow.first() }
                .onSuccess { saved -> applySettings(saved) }
                .onFailure { err ->
                    sharedLogger(true, "CFG", "Settings load failed: ${err.message}")
                }
        }
        // Keep Settings toggle synced if user taps "Stop" on the BT monitor notification
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { saved ->
                if (_btAutoConnectEnabled.value != saved.btAutoConnectEnabled) {
                    _btAutoConnectEnabled.value = saved.btAutoConnectEnabled
                }
            }
        }
        // Feed live GPS velocity into the speed-sensitive volume controller
        viewModelScope.launch {
            combine(sensorProvider.telemetry, _speedVolumeLevel) { telemetry, level ->
                Triple(telemetry.hasGpsFix, telemetry.speedMetersPerSec, level)
            }.collect { (hasFix, speedMs, level) ->
                val gain = speedVolumeController.updateAndComputeGain(
                    level = level,
                    rawSpeedMetersPerSec = speedMs,
                    hasGpsFix = hasFix,
                )
                _speedVolumeGain.value = gain
                audioHandler.setSpeedVolumeGain(gain)
            }
        }
        // Feed live GPS coordinates into the active per-session TripComputer
        viewModelScope.launch {
            sensorProvider.telemetry.collect { telemetry ->
                if (telemetry.hasGpsFix && telemetry.latitudeDeg != null && telemetry.longitudeDeg != null) {
                    _tripSnapshot.value = tripComputer.recordLocation(
                        latitudeDeg = telemetry.latitudeDeg,
                        longitudeDeg = telemetry.longitudeDeg,
                        accuracyMeters = telemetry.accuracyMeters,
                    )
                }
            }
        }
        // Report active/connecting projection state so BT HFP won't interrupt an active session
        viewModelScope.launch {
            combine(
                usbManager.connectionState,
                tcpClient.connectionState,
                framingSession.sessionState,
            ) { usbState, tcpState, frameState ->
                usbState is UsbConnectionState.Connected ||
                    usbState is UsbConnectionState.Handshaking ||
                    usbState is UsbConnectionState.WaitingForReenumeration ||
                    tcpState is TcpConnectionState.Connected ||
                    tcpState is TcpConnectionState.Connecting ||
                    frameState is FramingSessionState.Active
            }.collect { busy ->
                BluetoothMonitorStatus.isProjectionBusy = busy
            }
        }
        viewModelScope.launch {
            runCatching { tlsKeystoreManager.ensureKeystoreReady() }
                .onFailure { err ->
                    usbManager.recordExternalLog(
                        LogSeverity.ERROR,
                        "TLS",
                        "Keystore init failed: ${err.message ?: err.javaClass.simpleName}",
                    )
                }
        }

        // Auto-connect discovered mDNS Wi-Fi servers once per discovery cycle.
        // Direct TCP port 5277 probe hits hand off their already-open socket via onConnectedSocket
        // so we never close and re-dial port 5277.
        viewModelScope.launch {
            mergedWifiServersFlow.collect { servers ->
                val mdnsServers = servers.filterNot { it.serviceType == "_tcp-probe." }
                if (
                    _activeTab.value == CockpitTab.WIFI &&
                    !wifiAutoAttemptedThisCycle &&
                    mdnsServers.isNotEmpty() &&
                    tcpClient.connectionState.value !is TcpConnectionState.Connected &&
                    tcpClient.connectionState.value !is TcpConnectionState.Connecting
                ) {
                    val target = AutoConnectSelector.pickWifiServer(
                        servers = mdnsServers,
                        lastHost = _lastWifiHost.value,
                        lastPort = _lastWifiPort.value,
                    ) ?: return@collect
                    wifiAutoAttemptedThisCycle = true
                    stopWifiDiscoveryInternal()
                    _wifiSearchError.value = null
                    sharedLogger(false, "WIFI", "Auto-connecting to ${target.serviceName} (${target.host}:${target.port})")
                    tcpClient.connect(host = target.host, port = target.port)
                }
            }
        }

        // Auto-connect attached USB Android phone once per discovery cycle
        viewModelScope.launch {
            usbManager.attachedDevices.collect { devices ->
                if (
                    _activeTab.value == CockpitTab.USB &&
                    !usbAutoAttemptedThisCycle &&
                    usbManager.isUsbHostSupported.value &&
                    devices.isNotEmpty() &&
                    usbManager.connectionState.value is UsbConnectionState.Idle
                ) {
                    val target = AutoConnectSelector.pickUsbDevice(
                        devices = devices,
                        lastVidPid = _lastUsbVidPid.value,
                    ) ?: return@collect
                    usbAutoAttemptedThisCycle = true
                    sharedLogger(false, "USB", "Auto-connecting to ${target.productLabel} (${target.vidPidFormatted})")
                    usbManager.connectDevice(target.deviceId)
                }
            }
        }

        // Persist last connected USB device and auto-start AAP framing handshake
        viewModelScope.launch {
            usbManager.connectionState.collect { state ->
                if (state is UsbConnectionState.Connected) {
                    val vidPid = state.device.vidPidFormatted
                    if (_lastUsbVidPid.value != vidPid) {
                        _lastUsbVidPid.value = vidPid
                        viewModelScope.launch { settingsRepository.setLastUsbVidPid(vidPid) }
                    }
                    if (_autoStartFraming.value && !autoStartedUsb && framingSession.sessionState.value !is FramingSessionState.Active) {
                        autoStartedUsb = true
                        sharedLogger(false, "AAP", "Auto-starting framing session over USB-AOA2")
                        framingSession.start(usbManager)
                    }
                } else {
                    autoStartedUsb = false
                }
            }
        }

        // Persist last connected Wi-Fi server and auto-start AAP framing handshake
        viewModelScope.launch {
            tcpClient.connectionState.collect { state ->
                if (state is TcpConnectionState.Connected) {
                    if (_lastWifiHost.value != state.host || _lastWifiPort.value != state.port) {
                        _lastWifiHost.value = state.host
                        _lastWifiPort.value = state.port
                        viewModelScope.launch { settingsRepository.setWifiEndpoint(state.host, state.port) }
                    }
                    _wifiSearchError.value = null
                    val isNewSocket = state.connectionId != lastStartedTcpConnectionId
                    if (_autoStartFraming.value && (isNewSocket || !autoStartedWifi)) {
                        autoStartedWifi = true
                        lastStartedTcpConnectionId = state.connectionId
                        sharedLogger(false, "AAP", "Auto-starting framing session over Wi-Fi TCP (#${state.connectionId})")
                        framingSession.start(tcpClient)
                    }
                } else {
                    autoStartedWifi = false
                }
            }
        }

        // Auto-open fullscreen Projection once per active session; clean up on disconnect
        viewModelScope.launch {
            framingSession.sessionState.collect { state ->
                when (state) {
                    is FramingSessionState.Active -> {
                        if (!fullscreenAutoOpenedForSession) {
                            fullscreenAutoOpenedForSession = true
                            _activeTab.value = CockpitTab.PROJECTION
                            _isFullscreenProjection.value = true
                            startTripSession()
                        }
                    }

                    is FramingSessionState.Closed,
                    is FramingSessionState.Idle,
                    is FramingSessionState.Error,
                    -> {
                        fullscreenAutoOpenedForSession = false
                        stopTripSession()
                        micHandler.stopCapture()
                        sensorProvider.clearSubscriptions()
                        activeAudioSessions.clear()
                    }

                    is FramingSessionState.NegotiatingVersion,
                    is FramingSessionState.TlsHandshake,
                    -> Unit
                }
            }
        }

        // Demultiplex all incoming channel messages
        viewModelScope.launch {
            framingSession.incomingMessages.collect { message ->
                handleChannelMessage(message)
            }
        }
    }

    private fun buildCurrentServiceDiscoveryConfig(): ServiceDiscoveryConfig {
        val videoCfg = videoDecoder.config.value
        val audioCfg = audioHandler.config.value
        val sensorState = sensorProvider.telemetry.value
        return ServiceDiscoveryConfig(
            videoResolution = videoCfg.resolution,
            videoDpi = videoCfg.dpi,
            videoFps = videoCfg.targetFps,
            audioSinkConfig = audioCfg,
            microphoneEnabled = micHandler.isAvailableForSession(),
            gpsSensorEnabled = sensorState.gpsEnabledInSettings && sensorProvider.hasLocationPermission(),
            driverPosition = _driverPosition.value,
        )
    }

    private fun handleChannelMessage(message: AapMessage) {
        when (message.channelId) {
            AapChannelId.SENSOR -> handleSensorMessage(message)
            AapChannelId.VIDEO -> handleVideoMessage(message)
            AapChannelId.MEDIA_AUDIO,
            AapChannelId.GUIDANCE_AUDIO,
            AapChannelId.SYSTEM_AUDIO,
            -> handleAudioMessage(message)

            AapChannelId.INPUT -> handleInputMessage(message)
            AapChannelId.MICROPHONE -> handleMicrophoneMessage(message)
        }
    }

    private fun handleSensorMessage(message: AapMessage) {
        if (message.messageId == AapSensorMessageId.SENSOR_START_REQUEST) {
            val fields = ProtoWireReader.parse(message.payload)
            val sensorType = fields[1]?.firstOrNull()?.asInt() ?: return
            val accepted = sensorProvider.handleSensorStartRequest(sensorType)
            viewModelScope.launch {
                framingSession.sendMessage(
                    channelId = AapChannelId.SENSOR,
                    messageId = AapSensorMessageId.SENSOR_START_RESPONSE,
                    body = SensorEventSerializer.serializeSensorStartResponse(if (accepted) 0 else -1),
                    isControl = false,
                    encrypt = true,
                )
            }
            sharedLogger(false, "SNS", "SENSOR_START_REQ type=$sensorType -> ${if (accepted) "ACTIVE" else "UNAVAILABLE"}")
        }
    }

    private fun handleVideoMessage(message: AapMessage) {
        when (message.messageId) {
            AapAvMessageId.SETUP_REQUEST -> {
                viewModelScope.launch {
                    framingSession.sendMessage(
                        channelId = AapChannelId.VIDEO,
                        messageId = AapAvMessageId.SETUP_RESPONSE,
                        body = AapServiceDiscoveryBuilder.buildAvSetupResponse(status = 2, maxUnacked = 10, configIndex = 0),
                        isControl = false,
                        encrypt = true,
                    )
                }
                sharedLogger(false, "VIDEO", "Replied SETUP_RESPONSE (STATUS_READY)")
            }

            AapAvMessageId.START_INDICATION -> {
                val fields = ProtoWireReader.parse(message.payload)
                val sessionId = fields[1]?.firstOrNull()?.asInt() ?: 0
                videoDecoder.setActiveSessionId(sessionId)
                sendVideoFocusNotification(focused = true)
                sharedLogger(false, "VIDEO", "Video START_INDICATION session=$sessionId")
            }

            AapAvMessageId.STOP_INDICATION -> {
                sharedLogger(false, "VIDEO", "Video STOP_INDICATION")
            }

            AapVideoMessageId.MEDIA_WITH_TIMESTAMP,
            AapVideoMessageId.MEDIA_DATA,
            -> videoDecoder.enqueueVideoPacket(message.messageId, message.payload)

            AapVideoMessageId.VIDEO_FOCUS_REQUEST -> {
                sharedLogger(false, "VIDEO", "Received VIDEO_FOCUS_REQUEST (0x8007)")
                sendVideoFocusNotification(focused = true)
            }
        }
    }

    private fun handleAudioMessage(message: AapMessage) {
        val sinkType = AudioSinkType.fromChannelId(message.channelId) ?: return
        when (message.messageId) {
            AapAvMessageId.SETUP_REQUEST -> {
                val enabled = audioHandler.config.value.isEnabled(sinkType)
                viewModelScope.launch {
                    framingSession.sendMessage(
                        channelId = message.channelId,
                        messageId = AapAvMessageId.SETUP_RESPONSE,
                        body = AapServiceDiscoveryBuilder.buildAvSetupResponse(
                            status = if (enabled) 2 else 1,
                            maxUnacked = 10,
                            configIndex = 0,
                        ),
                        isControl = false,
                        encrypt = true,
                    )
                }
                sharedLogger(
                    false,
                    "AUDIO",
                    "${sinkType.shortLabel} SETUP_RESPONSE -> ${if (enabled) "READY" else "BYPASSED"}",
                )
            }

            AapAvMessageId.START_INDICATION -> {
                val fields = ProtoWireReader.parse(message.payload)
                val sessionId = fields[1]?.firstOrNull()?.asInt() ?: 0
                activeAudioSessions[message.channelId] = sessionId
                sharedLogger(false, "AUDIO", "${sinkType.shortLabel} START_INDICATION session=$sessionId")
            }

            AapAvMessageId.STOP_INDICATION -> {
                activeAudioSessions.remove(message.channelId)
                sharedLogger(false, "AUDIO", "${sinkType.shortLabel} STOP_INDICATION")
            }

            AapAvMessageId.MEDIA_WITH_TIMESTAMP,
            AapAvMessageId.MEDIA_DATA,
            -> audioHandler.enqueueAudioPacket(message.channelId, message.messageId, message.payload)
        }
    }

    private fun handleInputMessage(message: AapMessage) {
        if (message.messageId == AapInputMessageId.BINDING_REQUEST) {
            viewModelScope.launch {
                framingSession.sendMessage(
                    channelId = AapChannelId.INPUT,
                    messageId = AapInputMessageId.BINDING_RESPONSE,
                    body = ProtoWireWriter().apply { writeVarintField(1, 0) }.toByteArray(),
                    isControl = false,
                    encrypt = true,
                )
            }
            sharedLogger(false, "INPUT", "Replied BINDING_RESPONSE (OK)")
        }
    }

    private fun handleMicrophoneMessage(message: AapMessage) {
        when (message.messageId) {
            AapAvMessageId.SETUP_REQUEST -> {
                val ready = micHandler.isAvailableForSession()
                viewModelScope.launch {
                    framingSession.sendMessage(
                        channelId = AapChannelId.MICROPHONE,
                        messageId = AapAvMessageId.SETUP_RESPONSE,
                        body = AapServiceDiscoveryBuilder.buildAvSetupResponse(
                            status = if (ready) 2 else 1,
                            maxUnacked = 10,
                            configIndex = 0,
                        ),
                        isControl = false,
                        encrypt = true,
                    )
                }
                sharedLogger(false, "MIC", "Mic SETUP_RESPONSE -> ${if (ready) "READY" else "UNAVAILABLE"}")
            }

            AapAvMessageId.MICROPHONE_REQUEST -> {
                val fields = ProtoWireReader.parse(message.payload)
                val open = fields[1]?.firstOrNull()?.asBoolean() ?: false
                val ok = if (open) micHandler.startCapture() else {
                    micHandler.stopCapture()
                    true
                }
                viewModelScope.launch {
                    framingSession.sendMessage(
                        channelId = AapChannelId.MICROPHONE,
                        messageId = AapAvMessageId.MICROPHONE_RESPONSE,
                        body = AapServiceDiscoveryBuilder.buildMicrophoneResponse(status = if (ok) 0 else -1),
                        isControl = false,
                        encrypt = true,
                    )
                }
            }
        }
    }

    private fun applySettings(saved: HeadunitSettings) {
        _connectionMode.value = saved.connectionMode
        _lastWifiHost.value = saved.wifiHost
        _lastWifiPort.value = saved.wifiPort
        _lastUsbVidPid.value = saved.lastUsbVidPid
        _driverPosition.value = saved.driverPosition
        _autoStartFraming.value = saved.autoStartFraming
        usbManager.setRequestAudioModeEnabled(saved.aoaRequestAudioMode)
        videoDecoder.updateConfig(
            VideoDecoderConfig(
                resolution = saved.videoResolution,
                dpi = saved.videoDpi,
                targetFps = saved.videoFps,
                useHardwareDecoder = saved.useHardwareDecoder,
            ),
        )
        audioHandler.updateConfig(saved.audioSinkConfig)
        audioHandler.setEqPreset(saved.eqPreset)
        _speedVolumeLevel.value = saved.speedVolumeLevel
        if (!saved.speedVolumeLevel.isEnabled) {
            speedVolumeController.reset()
            _speedVolumeGain.value = 1.0f
            audioHandler.setSpeedVolumeGain(1.0f)
        }
        sensorProvider.setSpeedVolumeActive(saved.speedVolumeLevel.isEnabled)
        _hudOverlayEnabled.value = saved.hudOverlayEnabled
        _hudSpeedUnit.value = saved.hudSpeedUnit
        sensorProvider.setHudOverlayActive(saved.hudOverlayEnabled)
        sensorProvider.setNightModePreference(saved.nightModePreference)
        sensorProvider.setGpsSensorEnabled(saved.gpsSensorEnabled)
        micHandler.setEnabled(saved.microphoneEnabled)
        _btAutoConnectEnabled.value = saved.btAutoConnectEnabled
        if (saved.btAutoConnectEnabled) {
            val started = BluetoothHfpMonitorService.start(appContext)
            if (!started) {
                _btAutoConnectEnabled.value = false
                viewModelScope.launch { settingsRepository.setBtAutoConnectEnabled(false) }
            }
        } else {
            BluetoothHfpMonitorService.stop(appContext)
        }
    }

    fun selectTab(tab: CockpitTab) {
        val previous = _activeTab.value
        _activeTab.value = tab
        if (tab != CockpitTab.PROJECTION) {
            _isFullscreenProjection.value = false
        }
        if (previous == CockpitTab.WIFI && tab != CockpitTab.WIFI) {
            stopWifiDiscoveryInternal()
        }
        when (tab) {
            CockpitTab.WIFI -> {
                val tcpState = tcpClient.connectionState.value
                if (tcpState !is TcpConnectionState.Connected && tcpState !is TcpConnectionState.Connecting) {
                    startWifiAutoSearch()
                }
            }

            CockpitTab.USB -> {
                val usbState = usbManager.connectionState.value
                if (usbState is UsbConnectionState.Idle || usbState is UsbConnectionState.Error) {
                    startUsbAutoSearch()
                } else {
                    usbManager.scanDevices()
                }
            }

            CockpitTab.BLUETOOTH -> {
                refreshBluetoothAndHotspotState()
            }

            CockpitTab.HOTSPOT -> {
                _hasHotspotPermission.value = hotspotServerManager.hasRequiredPermission()
            }

            else -> Unit
        }
    }

    fun refreshBluetoothAndHotspotState() {
        BluetoothMonitorStatus.refreshCapabilities(appContext)
        _hasHotspotPermission.value = hotspotServerManager.hasRequiredPermission()
        btWirelessConnector.refreshPairedDevices()
    }

    fun connectPairedBluetoothDevice(device: PairedBluetoothDevice) {
        val creds = hotspotServerManager.currentCredentials
        if (creds == null) {
            sharedLogger(true, "BT", "Start Hotspot first so Wi-Fi info can be shared over Bluetooth")
            btWirelessConnector.connectAndTrigger(
                device = device,
                credentials = com.example.wifi.HotspotCredentials(ssid = "", passphrase = "", hostIp = ""),
            )
            return
        }
        btWirelessConnector.connectAndTrigger(device = device, credentials = creds)
    }

    fun cancelBluetoothTrigger() {
        btWirelessConnector.cancelConnection()
    }

    fun startHotspotServer() {
        _hasHotspotPermission.value = hotspotServerManager.hasRequiredPermission()
        hotspotServerManager.startHotspotAndServer()
    }

    fun startHotspotListenerOnly() {
        hotspotServerManager.startTcpListenerOnly()
    }

    fun stopHotspotServer() {
        hotspotServerManager.stop()
    }

    fun setFullscreenProjection(fullscreen: Boolean) {
        _isFullscreenProjection.value = fullscreen
    }

    fun selectConnectionMode(mode: ConnectionMode) {
        if (_connectionMode.value == mode) return
        _connectionMode.value = mode
        viewModelScope.launch { settingsRepository.setConnectionMode(mode) }
        usbManager.recordExternalLog(
            LogSeverity.INFO,
            "MODE",
            "Switched default mode to ${if (mode == ConnectionMode.USB_AOA) "USB AOA 2.0" else "Wi-Fi TCP"}",
        )
    }

    fun handleIncomingIntent(intent: Intent?) {
        ReverseGearIntentParser.parseReverseState(intent)?.let { reverseActive ->
            setReverseCameraActive(reverseActive)
            return
        }
        if (intent?.getBooleanExtra(BluetoothHfpMonitorService.EXTRA_BT_HFP_AUTO_WIFI, false) == true) {
            val btName = intent.getStringExtra(BluetoothHfpMonitorService.EXTRA_BT_DEVICE_NAME)
            val alreadyBusy = usbManager.connectionState.value is UsbConnectionState.Connected ||
                tcpClient.connectionState.value is TcpConnectionState.Connected ||
                tcpClient.connectionState.value is TcpConnectionState.Connecting
            if (!alreadyBusy) {
                sharedLogger(
                    false,
                    "BT",
                    "Hands-free connected (${btName ?: "car Bluetooth"}) — starting Wi-Fi search",
                )
                _activeTab.value = CockpitTab.WIFI
                startWifiAutoSearch()
            }
            return
        }
        usbManager.handleAttachedIntent(intent)
    }

    fun scanUsbBus() {
        usbManager.scanDevices()
    }

    fun connectDevice(deviceId: Int) {
        usbManager.connectDevice(deviceId)
    }

    fun startUsbAutoSearch() {
        usbAutoAttemptedThisCycle = false
        if (!usbManager.isUsbHostSupported.value) return
        val devices = usbManager.scanDevices()
        if (devices.isNotEmpty()) {
            val target = AutoConnectSelector.pickUsbDevice(
                devices = devices,
                lastVidPid = _lastUsbVidPid.value,
            )
            if (target != null) {
                usbAutoAttemptedThisCycle = true
                sharedLogger(false, "USB", "Auto-connecting to ${target.productLabel} (${target.vidPidFormatted})")
                usbManager.connectDevice(target.deviceId)
            }
        }
    }

    fun retryUsbConnection() {
        startUsbAutoSearch()
    }

    fun disconnectUsb() {
        usbAutoAttemptedThisCycle = true
        framingSession.stopSession(sendByeBye = true)
        usbManager.disconnect()
    }

    fun setRequestAudioModeEnabled(enabled: Boolean) {
        usbManager.setRequestAudioModeEnabled(enabled)
        viewModelScope.launch { settingsRepository.setAoaAudioMode(enabled) }
    }

    fun startWifiAutoSearch() {
        wifiAutoAttemptedThisCycle = false
        _wifiSearchError.value = null
        _subnetServers.value = emptyList()
        stopWifiDiscoveryInternal()
        if (
            tcpClient.connectionState.value is TcpConnectionState.Connected ||
            tcpClient.connectionState.value is TcpConnectionState.Connecting
        ) {
            return
        }
        // 1. Start mDNS discovery best-effort (do NOT abort if NsdManager is unavailable on ROM)
        nsdDiscovery.startDiscovery()

        // 2. Run prioritized TCP port 5277 gateway + /24 subnet scan in parallel for standard HU servers
        _isSubnetScanning.value = true
        subnetScanJob = viewModelScope.launch {
            try {
                subnetScanner.scanForServers(
                    lastSavedHost = _lastWifiHost.value,
                    port = _lastWifiPort.value,
                    onServerFound = { server ->
                        _subnetServers.update { current ->
                            (current.filterNot { it.endpointKey == server.endpointKey } + server)
                                .sortedBy { it.serviceName }
                        }
                    },
                    onConnectedSocket = { server, liveSocket ->
                        val alreadyConnected =
                            tcpClient.connectionState.value is TcpConnectionState.Connected ||
                                tcpClient.connectionState.value is TcpConnectionState.Connecting
                        if (wifiAutoAttemptedThisCycle || alreadyConnected) {
                            runCatching { liveSocket.close() }
                            return@scanForServers
                        }
                        wifiAutoAttemptedThisCycle = true
                        wifiSearchTimeoutJob?.cancel()
                        wifiSearchTimeoutJob = null
                        nsdDiscovery.stopDiscovery()
                        _wifiSearchError.value = null
                        _lastWifiHost.value = server.host
                        _lastWifiPort.value = server.port
                        viewModelScope.launch { settingsRepository.setWifiEndpoint(server.host, server.port) }
                        sharedLogger(false, "WIFI", "Reusing live socket to ${server.host}:${server.port}")
                        tcpClient.attachSocket(server.host, server.port, liveSocket)
                    },
                )
            } finally {
                _isSubnetScanning.value = false
            }
        }

        wifiSearchTimeoutJob = viewModelScope.launch {
            delay(WIFI_SEARCH_TIMEOUT_MS)
            if (
                _activeTab.value == CockpitTab.WIFI &&
                !wifiAutoAttemptedThisCycle &&
                tcpClient.connectionState.value !is TcpConnectionState.Connected &&
                tcpClient.connectionState.value !is TcpConnectionState.Connecting
            ) {
                stopWifiDiscoveryInternal()
                _wifiSearchError.value = "No Head Unit Server found on local Wi-Fi (port ${_lastWifiPort.value})."
                sharedLogger(true, "WIFI", "Auto-discovery timed out (mDNS + TCP ${_lastWifiPort.value})")
            }
        }
    }

    fun cancelWifiSearch() {
        wifiAutoAttemptedThisCycle = true
        stopWifiDiscoveryInternal()
        if (tcpClient.connectionState.value is TcpConnectionState.Connecting) {
            tcpClient.disconnect()
        }
        _wifiSearchError.value = null
    }

    fun retryWifiConnection() {
        if (tcpClient.connectionState.value is TcpConnectionState.Error) {
            tcpClient.disconnect()
        }
        startWifiAutoSearch()
    }

    fun connectDiscoveredServer(server: DiscoveredHeadunitServer) {
        wifiAutoAttemptedThisCycle = true
        stopWifiDiscoveryInternal()
        _wifiSearchError.value = null
        _lastWifiHost.value = server.host
        _lastWifiPort.value = server.port
        viewModelScope.launch { settingsRepository.setWifiEndpoint(server.host, server.port) }
        tcpClient.connect(host = server.host, port = server.port)
    }

    fun connectManualWifi(host: String, port: Int = TcpHeadunitClient.DEFAULT_PORT) {
        val trimmed = host.trim()
        if (!TcpHeadunitClient.isValidHost(trimmed)) {
            _wifiSearchError.value = "Enter a valid IP address or host (e.g. 192.168.43.1 or 127.0.0.1)."
            return
        }
        if (port !in 1..65535) {
            _wifiSearchError.value = "Port must be between 1 and 65535."
            return
        }
        wifiAutoAttemptedThisCycle = true
        stopWifiDiscoveryInternal()
        _wifiSearchError.value = null
        _lastWifiHost.value = trimmed
        _lastWifiPort.value = port
        viewModelScope.launch { settingsRepository.setWifiEndpoint(trimmed, port) }
        sharedLogger(false, "WIFI", "Direct TCP connect to $trimmed:$port")
        tcpClient.connect(host = trimmed, port = port)
    }

    fun disconnectWifi() {
        wifiAutoAttemptedThisCycle = true
        stopWifiDiscoveryInternal()
        framingSession.stopSession(sendByeBye = true)
        tcpClient.disconnect()
    }

    fun retryProjection() {
        val hasTransport = usbManager.isOpen || tcpClient.isOpen
        val framingError = (framingSession.sessionState.value as? FramingSessionState.Error)?.message.orEmpty()
        val isWifiVersionFailure = tcpClient.isOpen &&
            (framingError.contains("version", ignoreCase = true) ||
                framingError.contains("Unexpected response", ignoreCase = true))
        when {
            isWifiVersionFailure -> {
                framingSession.stopSession(sendByeBye = false)
                _activeTab.value = CockpitTab.WIFI
                retryWifiConnection()
            }
            !hasTransport && tcpClient.connectionState.value is TcpConnectionState.Error -> {
                _activeTab.value = CockpitTab.WIFI
                retryWifiConnection()
            }
            !hasTransport && usbManager.connectionState.value is UsbConnectionState.Error -> {
                _activeTab.value = CockpitTab.USB
                retryUsbConnection()
            }
            hasTransport && framingSession.sessionState.value !is FramingSessionState.Active -> {
                startFramingSession()
            }
            hasTransport && videoDecoder.decoderState.value is VideoDecoderState.Error -> {
                framingSession.stopSession(sendByeBye = false)
                startFramingSession()
            }
            hasTransport -> {
                sendVideoFocusNotification(focused = true)
            }
        }
    }

    private fun stopWifiDiscoveryInternal() {
        wifiSearchTimeoutJob?.cancel()
        wifiSearchTimeoutJob = null
        subnetScanJob?.cancel()
        subnetScanJob = null
        _isSubnetScanning.value = false
        nsdDiscovery.stopDiscovery()
    }

    private fun startTripSession() {
        tripTickerJob?.cancel()
        _tripSnapshot.value = tripComputer.startNewSession()
        tripTickerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                _tripSnapshot.value = tripComputer.tick()
            }
        }
    }

    private fun stopTripSession() {
        tripTickerJob?.cancel()
        tripTickerJob = null
        _tripSnapshot.value = tripComputer.stopSession()
    }

    fun regenerateTlsCertificate() {
        if (_isGeneratingCert.value) return
        viewModelScope.launch {
            _isGeneratingCert.value = true
            try {
                tlsKeystoreManager.regenerateKeystore()
            } catch (e: Exception) {
                usbManager.recordExternalLog(
                    LogSeverity.ERROR,
                    "TLS",
                    "Cert generation failed: ${e.message ?: e.javaClass.simpleName}",
                )
            } finally {
                _isGeneratingCert.value = false
            }
        }
    }

    fun startFramingSession() {
        val transport: ProjectionTransport? = when {
            _connectionMode.value == ConnectionMode.USB_AOA && usbManager.isOpen -> usbManager
            _connectionMode.value == ConnectionMode.WIFI_TCP && tcpClient.isOpen -> tcpClient
            usbManager.isOpen -> usbManager
            tcpClient.isOpen -> tcpClient
            else -> null
        }
        if (transport == null) {
            usbManager.recordExternalLog(
                LogSeverity.WARN,
                "AAP",
                "Cannot start framing handshake: no USB or Wi-Fi transport is connected",
            )
            return
        }
        framingSession.start(transport)
    }

    fun sendFramingPing() {
        viewModelScope.launch {
            val sent = framingSession.sendPing()
            if (!sent) {
                usbManager.recordExternalLog(
                    LogSeverity.WARN,
                    "AAP",
                    "Ping skipped: framing session is not connected",
                )
            }
        }
    }

    fun triggerVoiceAssistant() {
        viewModelScope.launch {
            val sent = framingSession.sendVoiceSessionRequest(start = true)
            if (!sent) {
                sharedLogger(false, "VOICE", "Voice trigger skipped: connect Android Auto session first")
            }
        }
    }

    fun stopFramingSession() {
        framingSession.stopSession(sendByeBye = true)
    }

    fun onProjectionSurfaceReady(surface: Surface) {
        videoDecoder.attachSurface(surface)
    }

    fun onProjectionSurfaceDestroyed() {
        videoDecoder.detachSurface()
    }

    fun setVideoResolution(resolution: VideoResolution) {
        videoDecoder.updateConfig(videoDecoder.config.value.copy(resolution = resolution))
        viewModelScope.launch { settingsRepository.setVideoResolution(resolution) }
    }

    fun setVideoFps(fps: Int) {
        val safeFps = if (fps <= VideoDecoderConfig.FPS_30) VideoDecoderConfig.FPS_30 else VideoDecoderConfig.FPS_60
        videoDecoder.updateConfig(videoDecoder.config.value.copy(targetFps = safeFps))
        viewModelScope.launch { settingsRepository.setVideoFps(safeFps) }
    }

    fun stepVideoDpi(delta: Int) {
        val current = videoDecoder.config.value.dpi
        val next = (current + delta).coerceIn(VideoDecoderConfig.MIN_DPI, VideoDecoderConfig.MAX_DPI)
        if (next != current) {
            videoDecoder.updateConfig(videoDecoder.config.value.copy(dpi = next))
            viewModelScope.launch { settingsRepository.setVideoDpi(next) }
        }
    }

    fun setHardwareDecoderEnabled(enabled: Boolean) {
        videoDecoder.updateConfig(videoDecoder.config.value.copy(useHardwareDecoder = enabled))
        viewModelScope.launch { settingsRepository.setHardwareDecoder(enabled) }
    }

    fun toggleAudioSink(sinkType: AudioSinkType, enabled: Boolean) {
        val current = audioHandler.config.value
        val updated = when (sinkType) {
            AudioSinkType.MEDIA -> current.copy(mediaEnabled = enabled)
            AudioSinkType.NAVIGATION -> current.copy(navigationEnabled = enabled)
            AudioSinkType.VOICE_CALL -> current.copy(voiceCallEnabled = enabled)
        }
        audioHandler.updateConfig(updated)
        viewModelScope.launch { settingsRepository.setAudioSinkConfig(updated) }
    }

    fun selectAudioCodec(format: AudioCodecFormat) {
        val updated = audioHandler.config.value.copy(codecFormat = format)
        audioHandler.updateConfig(updated)
        viewModelScope.launch { settingsRepository.setAudioSinkConfig(updated) }
    }

    fun selectEqPreset(preset: EqPreset) {
        audioHandler.setEqPreset(preset)
        viewModelScope.launch { settingsRepository.setEqPreset(preset) }
        sharedLogger(false, "EQ", "Equalizer preset set to ${preset.label}")
    }

    fun selectSpeedVolumeLevel(level: SpeedVolumeLevel) {
        _speedVolumeLevel.value = level
        if (!level.isEnabled) {
            speedVolumeController.reset()
            _speedVolumeGain.value = 1.0f
            audioHandler.setSpeedVolumeGain(1.0f)
        }
        sensorProvider.setSpeedVolumeActive(level.isEnabled)
        viewModelScope.launch { settingsRepository.setSpeedVolumeLevel(level) }
        sharedLogger(false, "SVC", "Speed-sensitive volume set to ${level.label}")
    }

    fun setBtAutoConnectEnabled(enabled: Boolean) {
        BluetoothMonitorStatus.refreshCapabilities(appContext)
        if (enabled) {
            val started = BluetoothHfpMonitorService.start(appContext)
            _btAutoConnectEnabled.value = started
            viewModelScope.launch { settingsRepository.setBtAutoConnectEnabled(started) }
            sharedLogger(
                !started,
                "BT",
                if (started) "Bluetooth HFP auto-connect monitor started"
                else "Cannot start Bluetooth monitor (check permission/hardware)",
            )
        } else {
            BluetoothHfpMonitorService.stop(appContext)
            _btAutoConnectEnabled.value = false
            viewModelScope.launch { settingsRepository.setBtAutoConnectEnabled(false) }
            sharedLogger(false, "BT", "Bluetooth HFP auto-connect monitor stopped")
        }
    }

    fun setHudOverlayEnabled(enabled: Boolean) {
        _hudOverlayEnabled.value = enabled
        sensorProvider.setHudOverlayActive(enabled)
        viewModelScope.launch { settingsRepository.setHudOverlayEnabled(enabled) }
        sharedLogger(false, "HUD", "Floating HUD overlay ${if (enabled) "enabled" else "hidden"}")
    }

    fun toggleHudOverlay() {
        setHudOverlayEnabled(!_hudOverlayEnabled.value)
    }

    fun setHudSpeedUnit(unit: HudSpeedUnit) {
        _hudSpeedUnit.value = unit
        viewModelScope.launch { settingsRepository.setHudSpeedUnit(unit) }
    }

    fun toggleHudSpeedUnit() {
        setHudSpeedUnit(_hudSpeedUnit.value.next())
    }

    fun setReverseCameraActive(active: Boolean) {
        if (_isReverseCameraActive.value == active) return
        _isReverseCameraActive.value = active
        audioHandler.setDuckingEnabled(active)
        sharedLogger(
            false,
            "REV",
            if (active) "Reverse gear engaged — camera overlay active, audio lowered"
            else "Reverse gear cleared — camera overlay dismissed, audio restored",
        )
    }

    fun setDriverPosition(position: DriverPosition) {
        _driverPosition.value = position
        viewModelScope.launch { settingsRepository.setDriverPosition(position) }
        sharedLogger(false, "CFG", "Driver position set to ${position.label}")
    }

    fun setNightModePreference(pref: NightModePreference) {
        sensorProvider.setNightModePreference(pref)
        viewModelScope.launch { settingsRepository.setNightModePreference(pref) }
        sharedLogger(false, "CFG", "Night mode set to ${pref.label}")
    }

    fun cycleNightModePreference() {
        val next = when (sensorProvider.telemetry.value.nightModePreference) {
            NightModePreference.AUTO -> NightModePreference.DAY
            NightModePreference.DAY -> NightModePreference.NIGHT
            NightModePreference.NIGHT -> NightModePreference.AUTO
        }
        setNightModePreference(next)
    }

    fun updateSystemNightMode(isSystemNight: Boolean) {
        sensorProvider.updateSystemNightMode(isSystemNight)
    }

    fun setMicrophoneEnabled(enabled: Boolean) {
        micHandler.setEnabled(enabled)
        viewModelScope.launch { settingsRepository.setMicrophoneEnabled(enabled) }
        sharedLogger(false, "MIC", "Microphone channel (CH7) ${if (enabled) "enabled" else "disabled"}")
    }

    fun setGpsSensorEnabled(enabled: Boolean) {
        sensorProvider.setGpsSensorEnabled(enabled)
        viewModelScope.launch { settingsRepository.setGpsSensorEnabled(enabled) }
        sharedLogger(false, "SNS", "GPS/Speed sensors (CH1) ${if (enabled) "enabled" else "disabled"}")
    }

    fun setAutoStartFraming(enabled: Boolean) {
        _autoStartFraming.value = enabled
        viewModelScope.launch { settingsRepository.setAutoStartFraming(enabled) }
        sharedLogger(false, "CFG", "Auto-start handshake ${if (enabled) "enabled" else "disabled"}")
    }

    fun refreshRuntimePermissions() {
        micHandler.refreshPermissionState()
        sensorProvider.refreshPermissions()
        BluetoothMonitorStatus.refreshCapabilities(appContext)
    }

    fun resetSettingsToDefaults() {
        val defaults = HeadunitSettings(videoFps = memoryProfile.defaultVideoFps)
        applySettings(defaults)
        viewModelScope.launch {
            settingsRepository.resetToDefaults()
            sharedLogger(false, "CFG", "Settings reset to factory defaults")
        }
    }

    @Suppress("DEPRECATION")
    fun onTrimMemory(level: Int) {
        val isPressure = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (!isPressure) return
        val sessionActive = framingSession.sessionState.value is FramingSessionState.Active
        usbManager.trimLogs(memoryProfile.trimmedLogEntries)
        audioHandler.trimIdleResources(isSessionActive = sessionActive)
    }

    fun handleHardwareKeyEvent(event: KeyEvent): Boolean {
        if (framingSession.sessionState.value !is FramingSessionState.Active) return false
        val mapped = SteeringWheelKeyMapper.map(
            keyCode = event.keyCode,
            action = event.action,
            repeatCount = event.repeatCount,
            isLongPress = event.isLongPress,
        ) ?: return false

        val payload = TouchEventSerializer.serializeKeyEventIndication(
            timestampUs = event.eventTime * 1_000L,
            keyCode = mapped.wireKeyCode,
            isDown = mapped.isDown,
            isLongPress = mapped.isLongPress,
        )
        viewModelScope.launch {
            framingSession.sendMessage(
                channelId = AapChannelId.INPUT,
                messageId = AapInputMessageId.INPUT_EVENT_INDICATION,
                body = payload,
                isControl = false,
                encrypt = true,
            )
            if (mapped.triggerVoiceSession) {
                framingSession.sendVoiceSessionRequest(start = true)
            }
        }
        if (mapped.isDown) {
            sharedLogger(false, "SWC", "Steering button: ${mapped.action.label}")
        }
        return true
    }

    fun handleProjectionTouch(event: MotionEvent, viewWidth: Int, viewHeight: Int): Boolean {
        val cfg = videoDecoder.config.value
        val projected = TouchEventSerializer.fromMotionEvent(
            event = event,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            targetWidth = cfg.resolution.width,
            targetHeight = cfg.resolution.height,
        ) ?: return false

        val protoBytes = TouchEventSerializer.serializeInputEventIndication(projected)
        val primary = projected.pointers.getOrNull(projected.actionIndex) ?: projected.pointers.firstOrNull()
        val activePointers = if (projected.action == TouchAction.RELEASE) {
            emptyList()
        } else {
            projected.pointers
        }

        _touchTelemetry.update { prev ->
            prev.copy(
                eventsCaptured = prev.eventsCaptured + 1,
                lastAction = projected.action.label,
                lastX = primary?.x ?: 0,
                lastY = primary?.y ?: 0,
                lastPointerCount = projected.pointers.size,
                lastPayloadBytes = protoBytes.size,
                activePointers = activePointers,
            )
        }

        if (framingSession.sessionState.value is FramingSessionState.Active) {
            viewModelScope.launch {
                val sent = framingSession.sendMessage(
                    channelId = AapChannelId.INPUT,
                    messageId = AapInputMessageId.INPUT_EVENT_INDICATION,
                    body = protoBytes,
                    isControl = false,
                    encrypt = true,
                )
                if (sent) {
                    _touchTelemetry.update { it.copy(eventsSentToTransport = it.eventsSentToTransport + 1) }
                }
            }
        }
        return true
    }

    fun clearLog() {
        usbManager.clearLog()
    }

    private fun sendMediaAck(channelId: Int, sessionId: Int) {
        if (framingSession.sessionState.value !is FramingSessionState.Active) return
        val ackBody = ProtoWireWriter().apply {
            writeVarintField(1, sessionId)
            writeVarintField(2, 1)
        }.toByteArray()
        viewModelScope.launch {
            framingSession.sendMessage(
                channelId = channelId,
                messageId = AapVideoMessageId.MEDIA_ACK,
                body = ackBody,
                isControl = false,
                encrypt = true,
            )
        }
    }

    private fun sendVideoFocusNotification(focused: Boolean) {
        if (framingSession.sessionState.value !is FramingSessionState.Active) return
        val focusBody = ProtoWireWriter().apply {
            writeVarintField(1, if (focused) 1 else 2)
            writeVarintField(2, 0)
        }.toByteArray()
        viewModelScope.launch {
            framingSession.sendMessage(
                channelId = AapChannelId.VIDEO,
                messageId = AapVideoMessageId.VIDEO_FOCUS_NOTIFICATION,
                body = focusBody,
                isControl = false,
                encrypt = true,
            )
        }
    }

    override fun onCleared() {
        wifiSearchTimeoutJob?.cancel()
        subnetScanJob?.cancel()
        tripTickerJob?.cancel()
        micHandler.close()
        sensorProvider.close()
        audioHandler.close()
        videoDecoder.close()
        framingSession.close()
        nsdDiscovery.close()
        hotspotServerManager.close()
        btWirelessConnector.close()
        tcpClient.close()
        usbManager.close()
        super.onCleared()
    }

    private data class UsbSlice(
        val hostSupported: Boolean,
        val devices: List<UsbDeviceSnapshot>,
        val connection: UsbConnectionState,
        val log: List<UsbEventLogEntry>,
        val audioMode: Boolean,
    )

    private data class WifiSlice(
        val mode: ConnectionMode,
        val lastHost: String,
        val lastPort: Int,
        val searchError: String?,
        val tcpState: TcpConnectionState,
    )

    private data class EqAndReverseSlice(
        val eqPreset: EqPreset,
        val eqEffectAvailable: Boolean,
        val isReverseCameraActive: Boolean,
    )

    private data class SvcAndBtSlice(
        val speedVolumeLevel: SpeedVolumeLevel,
        val speedVolumeGain: Float,
        val btAutoConnectEnabled: Boolean,
        val bluetoothMonitorState: BluetoothMonitorState,
        val hudOverlayEnabled: Boolean,
        val hudSpeedUnit: HudSpeedUnit,
        val tripSnapshot: TripSnapshot,
    )

    private data class ExtraSettingsSlice(
        val driverPosition: DriverPosition,
        val autoStartFraming: Boolean,
        val lastUsbVidPid: String,
        val eqPreset: EqPreset,
        val eqEffectAvailable: Boolean,
        val isReverseCameraActive: Boolean,
        val speedVolumeLevel: SpeedVolumeLevel,
        val speedVolumeGain: Float,
        val btAutoConnectEnabled: Boolean,
        val bluetoothMonitorState: BluetoothMonitorState,
        val hudOverlayEnabled: Boolean,
        val hudSpeedUnit: HudSpeedUnit,
        val tripSnapshot: TripSnapshot,
    )

    private data class ProtocolSlice(
        val scanning: Boolean,
        val servers: List<DiscoveredHeadunitServer>,
        val certInfo: TlsCertificateInfo?,
        val generatingCert: Boolean,
        val framingState: FramingSessionState,
    )

    private data class WirelessSlice(
        val pairedDevices: List<PairedBluetoothDevice>,
        val btState: BtWirelessState,
        val hotspotState: HotspotServerState,
        val hasHotspotPermission: Boolean,
    )

    private data class VideoSlice(
        val config: VideoDecoderConfig,
        val state: VideoDecoderState,
        val telemetry: VideoTelemetry,
        val touchTelemetry: TouchTelemetry,
        val fullscreen: Boolean,
    )

    private data class MediaAndSensorsSlice(
        val audioConfig: AudioSinkConfig,
        val audioTelemetry: Map<AudioSinkType, AudioChannelTelemetry>,
        val micTelemetry: MicrophoneTelemetry,
        val sensorTelemetry: VehicleSensorTelemetry,
        val driverPosition: DriverPosition,
        val autoStartFraming: Boolean,
        val lastUsbVidPid: String,
        val eqPreset: EqPreset,
        val eqEffectAvailable: Boolean,
        val isReverseCameraActive: Boolean,
        val speedVolumeLevel: SpeedVolumeLevel,
        val speedVolumeGain: Float,
        val btAutoConnectEnabled: Boolean,
        val bluetoothMonitorState: BluetoothMonitorState,
        val hudOverlayEnabled: Boolean,
        val hudSpeedUnit: HudSpeedUnit,
        val tripSnapshot: TripSnapshot,
    )

    companion object {
        private const val WIFI_SEARCH_TIMEOUT_MS = 15_000L
    }
}
