package com.example.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkType
import com.example.audio.EqPreset
import com.example.audio.SpeedVolumeLevel
import com.example.protocol.DriverPosition
import com.example.protocol.FramingSessionState
import com.example.protocol.NightModePreference
import com.example.bluetooth.PairedBluetoothDevice
import com.example.ui.components.BluetoothConnectionPanel
import com.example.ui.components.CoolwalkBottomBar
import com.example.ui.components.CoolwalkLeftRail
import com.example.ui.components.HotspotConnectionPanel
import com.example.ui.components.HurLauncherHomeScreen
import com.example.ui.components.ProjectionSurfacePanel
import com.example.ui.components.ReverseCameraOverlay
import com.example.ui.components.SettingsCategory
import com.example.ui.components.SettingsCategoryDetailPanel
import com.example.ui.components.SettingsCategoryListPanel
import com.example.ui.components.SimpleConnectionStatusCard
import com.example.ui.components.SimpleProjectionStandbyCard
import com.example.ui.theme.OpenHeadunitTheme
import com.example.ui.theme.TileOrangeBottom
import com.example.ui.theme.TileOrangeTop
import com.example.ui.theme.TilePurpleBottom
import com.example.ui.theme.TilePurpleTop
import com.example.usb.UsbConnectionState
import com.example.video.VideoDecoderState
import com.example.video.VideoResolution
import com.example.wifi.DiscoveredHeadunitServer
import com.example.wifi.HotspotServerManager
import com.example.wifi.HotspotServerState
import com.example.wifi.TcpConnectionState

@Composable
fun OpenHeadunitScreen(
    uiState: HeadunitUiState,
    onSelectTab: (CockpitTab) -> Unit,
    onSetFullscreenProjection: (Boolean) -> Unit,
    onSelectMode: (ConnectionMode) -> Unit,
    onRetryUsb: () -> Unit,
    onDisconnectUsb: () -> Unit,
    onToggleAudioMode: (Boolean) -> Unit,
    onRetryWifi: () -> Unit,
    onCancelWifiSearch: () -> Unit,
    onConnectDiscoveredServer: (DiscoveredHeadunitServer) -> Unit,
    onConnectManualWifi: (String, Int) -> Unit,
    onDisconnectWifi: () -> Unit,
    onRetryProjection: () -> Unit,
    onRegenerateCert: () -> Unit,
    onSurfaceReady: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onProjectionTouch: (MotionEvent, Int, Int) -> Boolean,
    onSelectResolution: (VideoResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onStepDpi: (Int) -> Unit,
    onToggleHardwareDecoder: (Boolean) -> Unit,
    onSetHudOverlayEnabled: (Boolean) -> Unit,
    onToggleHudOverlay: () -> Unit,
    onSelectHudSpeedUnit: (HudSpeedUnit) -> Unit,
    onToggleHudSpeedUnit: () -> Unit,
    onToggleAudioSink: (AudioSinkType, Boolean) -> Unit,
    onSelectAudioCodec: (AudioCodecFormat) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onSelectSpeedVolumeLevel: (SpeedVolumeLevel) -> Unit,
    onToggleBtAutoConnect: (Boolean) -> Unit,
    onRefreshBluetoothAndHotspot: () -> Unit,
    onConnectPairedBluetooth: (PairedBluetoothDevice) -> Unit,
    onCancelBluetoothTrigger: () -> Unit,
    onStartHotspot: () -> Unit,
    onStopHotspot: () -> Unit,
    onStartHotspotListenerOnly: () -> Unit,
    onDismissReverseCamera: () -> Unit,
    onSelectDriverPosition: (DriverPosition) -> Unit,
    onSelectNightMode: (NightModePreference) -> Unit,
    onCycleNightMode: () -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleGpsSensor: (Boolean) -> Unit,
    onToggleAutoStartFraming: (Boolean) -> Unit,
    onRefreshPermissions: () -> Unit,
    onTriggerVoiceAssistant: () -> Unit,
    onResetSettings: () -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isUsbConnected = uiState.connectionState is UsbConnectionState.Connected
    val isWifiConnected = uiState.tcpConnectionState is TcpConnectionState.Connected
    val isHotspotActive = uiState.hotspotServerState is HotspotServerState.Listening ||
        uiState.hotspotServerState is HotspotServerState.ClientConnected
    val isBluetoothActive = uiState.btWirelessState is com.example.bluetooth.BtWirelessState.WaitingForPhone ||
        uiState.bluetoothMonitorState.connectedDeviceName != null
    val isSessionActive = uiState.framingSessionState is FramingSessionState.Active
    val isDecodingVideo = uiState.videoDecoderState is VideoDecoderState.Decoding

    // Runtime permission launchers for dangerous Android permissions (Play-policy compliant)
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onRefreshPermissions()
        onToggleMicrophone(granted)
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onRefreshPermissions()
        onToggleGpsSensor(granted)
    }

    var pendingSpeedVolumeLevel by rememberSaveable { mutableStateOf<String?>(null) }
    val svcLocationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onRefreshPermissions()
        val pending = pendingSpeedVolumeLevel?.let { name ->
            SpeedVolumeLevel.entries.firstOrNull { it.name == name }
        }
        pendingSpeedVolumeLevel = null
        if (granted && pending != null) {
            onSelectSpeedVolumeLevel(pending)
        } else if (!granted) {
            onSelectSpeedVolumeLevel(SpeedVolumeLevel.OFF)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        onRefreshPermissions()
        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            result[Manifest.permission.BLUETOOTH_CONNECT] == true ||
                uiState.bluetoothMonitorState.permissionGranted
        } else {
            true
        }
        onToggleBtAutoConnect(btGranted)
    }

    val hudLocationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshPermissions()
    }

    val handleHudSetEnabled: (Boolean) -> Unit = { enable ->
        onSetHudOverlayEnabled(enable)
        if (enable && !uiState.sensorTelemetry.gpsPermissionGranted) {
            hudLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val handleHudToggle: () -> Unit = {
        val next = !uiState.hudOverlayEnabled
        handleHudSetEnabled(next)
    }

    val handleMicToggle: (Boolean) -> Unit = { enable ->
        if (enable && !uiState.microphoneTelemetry.permissionGranted) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            onToggleMicrophone(enable)
        }
    }

    val handleGpsToggle: (Boolean) -> Unit = { enable ->
        if (enable && !uiState.sensorTelemetry.gpsPermissionGranted) {
            gpsPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            onToggleGpsSensor(enable)
        }
    }

    val handleSpeedVolumeSelect: (SpeedVolumeLevel) -> Unit = { level ->
        if (level.isEnabled && !uiState.sensorTelemetry.gpsPermissionGranted) {
            pendingSpeedVolumeLevel = level.name
            svcLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            onSelectSpeedVolumeLevel(level)
        }
    }

    val handleBtAutoConnectToggle: (Boolean) -> Unit = { enable ->
        if (enable) {
            val perms = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    !uiState.bluetoothMonitorState.permissionGranted
                ) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (perms.isNotEmpty() && !uiState.bluetoothMonitorState.permissionGranted) {
                btPermissionLauncher.launch(perms.toTypedArray())
            } else {
                onToggleBtAutoConnect(true)
            }
        } else {
            onToggleBtAutoConnect(false)
        }
    }

    val btWirelessPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshPermissions()
        onRefreshBluetoothAndHotspot()
    }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        onRefreshPermissions()
        onRefreshBluetoothAndHotspot()
        if (result.values.all { it }) {
            onStartHotspot()
        }
    }

    val requestHotspotPermissions: () -> Unit = {
        hotspotPermLauncher.launch(HotspotServerManager.requiredHotspotPermissions(Build.VERSION.SDK_INT))
    }

    val openSystemHotspotSettings: () -> Unit = {
        val openedTether = runCatching {
            val tetherIntent = Intent("android.settings.TETHER_SETTINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(tetherIntent)
        }.isSuccess
        if (!openedTether) {
            runCatching {
                val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }

    var selectedSettingsCategory by rememberSaveable { mutableStateOf(SettingsCategory.DISPLAY) }
    var compactSettingsDetailOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(
        enabled = !uiState.isReverseCameraActive && (
            uiState.isFullscreenProjection ||
                (uiState.activeTab == CockpitTab.SETTINGS && compactSettingsDetailOpen) ||
                uiState.activeTab != CockpitTab.HOME
            ),
    ) {
        when {
            uiState.isFullscreenProjection -> onSetFullscreenProjection(false)
            uiState.activeTab == CockpitTab.SETTINGS && compactSettingsDetailOpen ->
                compactSettingsDetailOpen = false
            else -> onSelectTab(CockpitTab.HOME)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        if (uiState.activeTab == CockpitTab.HOME) {
            HurLauncherHomeScreen(
                isUsbConnected = isUsbConnected,
                isWifiConnected = isWifiConnected,
                isBluetoothActive = isBluetoothActive,
                isHotspotActive = isHotspotActive,
                isDecodingVideo = isDecodingVideo,
                nightModePreference = uiState.nightModePreference,
                onCycleNightMode = onCycleNightMode,
                onOpenProjection = { onSelectTab(CockpitTab.PROJECTION) },
                onOpenUsb = { onSelectTab(CockpitTab.USB) },
                onOpenWifi = { onSelectTab(CockpitTab.WIFI) },
                onOpenBluetooth = { onSelectTab(CockpitTab.BLUETOOTH) },
                onOpenHotspot = { onSelectTab(CockpitTab.HOTSPOT) },
                onOpenSettings = { onSelectTab(CockpitTab.SETTINGS) },
                onExitApp = onExitApp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            return@Scaffold
        }

        if (uiState.isFullscreenProjection && uiState.activeTab == CockpitTab.PROJECTION) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                ProjectionSurfacePanel(
                    config = uiState.videoConfig,
                    decoderState = uiState.videoDecoderState,
                    touchTelemetry = uiState.touchTelemetry,
                    isFullscreen = true,
                    onToggleFullscreen = { onSetFullscreenProjection(false) },
                    onSurfaceReady = onSurfaceReady,
                    onSurfaceDestroyed = onSurfaceDestroyed,
                    onTouchEvent = onProjectionTouch,
                    sensorTelemetry = uiState.sensorTelemetry,
                    tripSnapshot = uiState.tripSnapshot,
                    hudOverlayEnabled = uiState.hudOverlayEnabled,
                    hudSpeedUnit = uiState.hudSpeedUnit,
                    onToggleHudOverlay = handleHudToggle,
                    onToggleHudSpeedUnit = onToggleHudSpeedUnit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            return@Scaffold
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
        ) {
            val isWide = maxWidth >= 680.dp

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = 12.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    CoolwalkLeftRail(
                        selectedTab = uiState.activeTab,
                        isTransportConnected = isUsbConnected || isWifiConnected,
                        isSessionActive = isSessionActive,
                        batteryPercent = uiState.sensorTelemetry.batteryPercent,
                        isCharging = uiState.sensorTelemetry.isCharging,
                        nightModePreference = uiState.nightModePreference,
                        onCycleNightMode = onCycleNightMode,
                        onSelectTab = onSelectTab,
                        onTriggerVoiceAssistant = onTriggerVoiceAssistant,
                        onGoHome = { onSelectTab(CockpitTab.HOME) },
                    )

                    if (uiState.activeTab == CockpitTab.SETTINGS) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.18f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 16.dp),
                            ) {
                                SettingsCategoryListPanel(
                                    selectedCategory = selectedSettingsCategory,
                                    connectionMode = uiState.connectionMode,
                                    videoConfig = uiState.videoConfig,
                                    hudOverlayEnabled = uiState.hudOverlayEnabled,
                                    audioConfig = uiState.audioSinkConfig,
                                    eqPreset = uiState.eqPreset,
                                    speedVolumeLevel = uiState.speedVolumeLevel,
                                    nightModePreference = uiState.nightModePreference,
                                    microphoneTelemetry = uiState.microphoneTelemetry,
                                    autoStartFraming = uiState.autoStartFraming,
                                    btAutoConnectEnabled = uiState.btAutoConnectEnabled,
                                    onSelectCategory = { selectedSettingsCategory = it },
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(0.88f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 16.dp),
                            ) {
                                SettingsCategoryDetailPanel(
                                    category = selectedSettingsCategory,
                                    showBackButton = false,
                                    onBackClick = {},
                                    connectionMode = uiState.connectionMode,
                                    videoConfig = uiState.videoConfig,
                                    hudOverlayEnabled = uiState.hudOverlayEnabled,
                                    hudSpeedUnit = uiState.hudSpeedUnit,
                                    aoaAudioModeEnabled = uiState.requestAudioModeEnabled,
                                    audioConfig = uiState.audioSinkConfig,
                                    eqPreset = uiState.eqPreset,
                                    eqEffectAvailable = uiState.eqEffectAvailable,
                                    speedVolumeLevel = uiState.speedVolumeLevel,
                                    speedVolumeGain = uiState.speedVolumeGain,
                                    btAutoConnectEnabled = uiState.btAutoConnectEnabled,
                                    bluetoothMonitorState = uiState.bluetoothMonitorState,
                                    driverPosition = uiState.driverPosition,
                                    nightModePreference = uiState.nightModePreference,
                                    microphoneTelemetry = uiState.microphoneTelemetry,
                                    sensorTelemetry = uiState.sensorTelemetry,
                                    autoStartFraming = uiState.autoStartFraming,
                                    openChannels = uiState.openChannels,
                                    tlsCertInfo = uiState.tlsCertificateInfo,
                                    isGeneratingCert = uiState.isGeneratingCert,
                                    onSelectMode = onSelectMode,
                                    onSelectResolution = onSelectResolution,
                                    onSelectFps = onSelectFps,
                                    onStepDpi = onStepDpi,
                                    onToggleHardwareDecoder = onToggleHardwareDecoder,
                                    onToggleHudOverlay = handleHudSetEnabled,
                                    onSelectHudSpeedUnit = onSelectHudSpeedUnit,
                                    onToggleAoaAudioMode = onToggleAudioMode,
                                    onToggleSink = onToggleAudioSink,
                                    onSelectCodec = onSelectAudioCodec,
                                    onSelectEqPreset = onSelectEqPreset,
                                    onSelectSpeedVolumeLevel = handleSpeedVolumeSelect,
                                    onToggleBtAutoConnect = handleBtAutoConnectToggle,
                                    onSelectDriverPosition = onSelectDriverPosition,
                                    onSelectNightMode = onSelectNightMode,
                                    onToggleMicrophone = handleMicToggle,
                                    onToggleGpsSensor = handleGpsToggle,
                                    onToggleAutoStartFraming = onToggleAutoStartFraming,
                                    onRegenerateCert = onRegenerateCert,
                                    onResetDefaults = onResetSettings,
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(bottom = 4.dp),
                        ) {
                            SimpleTabContent(
                                uiState = uiState,
                                onSelectTab = onSelectTab,
                                onSetFullscreenProjection = onSetFullscreenProjection,
                                onRetryUsb = onRetryUsb,
                                onDisconnectUsb = onDisconnectUsb,
                                onRetryWifi = onRetryWifi,
                                onCancelWifiSearch = onCancelWifiSearch,
                                onConnectDiscoveredServer = onConnectDiscoveredServer,
                                onConnectManualWifi = onConnectManualWifi,
                                onDisconnectWifi = onDisconnectWifi,
                                onRequestBluetoothPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        btWirelessPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        onRefreshBluetoothAndHotspot()
                                    }
                                },
                                onRefreshBluetooth = onRefreshBluetoothAndHotspot,
                                onConnectPairedBluetooth = onConnectPairedBluetooth,
                                onCancelBluetoothTrigger = onCancelBluetoothTrigger,
                                onRequestHotspotPermission = requestHotspotPermissions,
                                onStartHotspot = onStartHotspot,
                                onStopHotspot = onStopHotspot,
                                onOpenSystemHotspotSettings = openSystemHotspotSettings,
                                onStartHotspotListenerOnly = onStartHotspotListenerOnly,
                                onRetryProjection = onRetryProjection,
                                onSurfaceReady = onSurfaceReady,
                                onSurfaceDestroyed = onSurfaceDestroyed,
                                onProjectionTouch = onProjectionTouch,
                                onToggleHudOverlay = handleHudToggle,
                                onToggleHudSpeedUnit = onToggleHudSpeedUnit,
                            )
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (uiState.activeTab == CockpitTab.SETTINGS) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            if (compactSettingsDetailOpen) {
                                SettingsCategoryDetailPanel(
                                    category = selectedSettingsCategory,
                                    showBackButton = true,
                                    onBackClick = { compactSettingsDetailOpen = false },
                                    connectionMode = uiState.connectionMode,
                                    videoConfig = uiState.videoConfig,
                                    hudOverlayEnabled = uiState.hudOverlayEnabled,
                                    hudSpeedUnit = uiState.hudSpeedUnit,
                                    aoaAudioModeEnabled = uiState.requestAudioModeEnabled,
                                    audioConfig = uiState.audioSinkConfig,
                                    eqPreset = uiState.eqPreset,
                                    eqEffectAvailable = uiState.eqEffectAvailable,
                                    speedVolumeLevel = uiState.speedVolumeLevel,
                                    speedVolumeGain = uiState.speedVolumeGain,
                                    btAutoConnectEnabled = uiState.btAutoConnectEnabled,
                                    bluetoothMonitorState = uiState.bluetoothMonitorState,
                                    driverPosition = uiState.driverPosition,
                                    nightModePreference = uiState.nightModePreference,
                                    microphoneTelemetry = uiState.microphoneTelemetry,
                                    sensorTelemetry = uiState.sensorTelemetry,
                                    autoStartFraming = uiState.autoStartFraming,
                                    openChannels = uiState.openChannels,
                                    tlsCertInfo = uiState.tlsCertificateInfo,
                                    isGeneratingCert = uiState.isGeneratingCert,
                                    onSelectMode = onSelectMode,
                                    onSelectResolution = onSelectResolution,
                                    onSelectFps = onSelectFps,
                                    onStepDpi = onStepDpi,
                                    onToggleHardwareDecoder = onToggleHardwareDecoder,
                                    onToggleHudOverlay = handleHudSetEnabled,
                                    onSelectHudSpeedUnit = onSelectHudSpeedUnit,
                                    onToggleAoaAudioMode = onToggleAudioMode,
                                    onToggleSink = onToggleAudioSink,
                                    onSelectCodec = onSelectAudioCodec,
                                    onSelectEqPreset = onSelectEqPreset,
                                    onSelectSpeedVolumeLevel = handleSpeedVolumeSelect,
                                    onToggleBtAutoConnect = handleBtAutoConnectToggle,
                                    onSelectDriverPosition = onSelectDriverPosition,
                                    onSelectNightMode = onSelectNightMode,
                                    onToggleMicrophone = handleMicToggle,
                                    onToggleGpsSensor = handleGpsToggle,
                                    onToggleAutoStartFraming = onToggleAutoStartFraming,
                                    onRegenerateCert = onRegenerateCert,
                                    onResetDefaults = onResetSettings,
                                )
                            } else {
                                SettingsCategoryListPanel(
                                    selectedCategory = null,
                                    connectionMode = uiState.connectionMode,
                                    videoConfig = uiState.videoConfig,
                                    hudOverlayEnabled = uiState.hudOverlayEnabled,
                                    audioConfig = uiState.audioSinkConfig,
                                    eqPreset = uiState.eqPreset,
                                    speedVolumeLevel = uiState.speedVolumeLevel,
                                    nightModePreference = uiState.nightModePreference,
                                    microphoneTelemetry = uiState.microphoneTelemetry,
                                    autoStartFraming = uiState.autoStartFraming,
                                    btAutoConnectEnabled = uiState.btAutoConnectEnabled,
                                    onSelectCategory = { cat ->
                                        selectedSettingsCategory = cat
                                        compactSettingsDetailOpen = true
                                    },
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            SimpleTabContent(
                                uiState = uiState,
                                onSelectTab = onSelectTab,
                                onSetFullscreenProjection = onSetFullscreenProjection,
                                onRetryUsb = onRetryUsb,
                                onDisconnectUsb = onDisconnectUsb,
                                onRetryWifi = onRetryWifi,
                                onCancelWifiSearch = onCancelWifiSearch,
                                onConnectDiscoveredServer = onConnectDiscoveredServer,
                                onConnectManualWifi = onConnectManualWifi,
                                onDisconnectWifi = onDisconnectWifi,
                                onRequestBluetoothPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        btWirelessPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        onRefreshBluetoothAndHotspot()
                                    }
                                },
                                onRefreshBluetooth = onRefreshBluetoothAndHotspot,
                                onConnectPairedBluetooth = onConnectPairedBluetooth,
                                onCancelBluetoothTrigger = onCancelBluetoothTrigger,
                                onRequestHotspotPermission = requestHotspotPermissions,
                                onStartHotspot = onStartHotspot,
                                onStopHotspot = onStopHotspot,
                                onOpenSystemHotspotSettings = openSystemHotspotSettings,
                                onStartHotspotListenerOnly = onStartHotspotListenerOnly,
                                onRetryProjection = onRetryProjection,
                                onSurfaceReady = onSurfaceReady,
                                onSurfaceDestroyed = onSurfaceDestroyed,
                                onProjectionTouch = onProjectionTouch,
                                onToggleHudOverlay = handleHudToggle,
                                onToggleHudSpeedUnit = onToggleHudSpeedUnit,
                            )
                        }
                    }

                    CoolwalkBottomBar(
                        selectedTab = uiState.activeTab,
                        nightModePreference = uiState.nightModePreference,
                        onCycleNightMode = onCycleNightMode,
                        onSelectTab = onSelectTab,
                        onGoHome = { onSelectTab(CockpitTab.HOME) },
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = uiState.isReverseCameraActive,
        enter = fadeIn(animationSpec = tween(150)),
        exit = fadeOut(animationSpec = tween(150)),
    ) {
        ReverseCameraOverlay(
            onDismiss = onDismissReverseCamera,
            modifier = Modifier.fillMaxSize(),
        )
    }
    }
}

@Composable
private fun SimpleTabContent(
    uiState: HeadunitUiState,
    onSelectTab: (CockpitTab) -> Unit,
    onSetFullscreenProjection: (Boolean) -> Unit,
    onRetryUsb: () -> Unit,
    onDisconnectUsb: () -> Unit,
    onRetryWifi: () -> Unit,
    onCancelWifiSearch: () -> Unit,
    onConnectDiscoveredServer: (DiscoveredHeadunitServer) -> Unit,
    onConnectManualWifi: (String, Int) -> Unit,
    onDisconnectWifi: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onRefreshBluetooth: () -> Unit,
    onConnectPairedBluetooth: (PairedBluetoothDevice) -> Unit,
    onCancelBluetoothTrigger: () -> Unit,
    onRequestHotspotPermission: () -> Unit,
    onStartHotspot: () -> Unit,
    onStopHotspot: () -> Unit,
    onOpenSystemHotspotSettings: () -> Unit,
    onStartHotspotListenerOnly: () -> Unit,
    onRetryProjection: () -> Unit,
    onSurfaceReady: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onProjectionTouch: (MotionEvent, Int, Int) -> Boolean,
    onToggleHudOverlay: () -> Unit,
    onToggleHudSpeedUnit: () -> Unit,
) {
    when (uiState.activeTab) {
        CockpitTab.WIFI -> {
            val view = resolveWifiCardModel(
                tcpState = uiState.tcpConnectionState,
                framingState = uiState.framingSessionState,
                isScanning = uiState.isMdnsScanning,
                searchError = uiState.wifiSearchError,
                onRetryWifi = onRetryWifi,
                onCancelWifiSearch = onCancelWifiSearch,
                onDisconnectWifi = onDisconnectWifi,
                onRetryProjection = onRetryProjection,
                onOpenProjection = { onSelectTab(CockpitTab.PROJECTION) },
            )
            SimpleConnectionStatusCard(
                icon = Icons.Rounded.Wifi,
                gradientTop = TilePurpleTop,
                gradientBottom = TilePurpleBottom,
                phase = view.phase,
                headline = view.headline,
                statusText = view.statusText,
                primaryActionLabel = view.primaryLabel,
                primaryActionTag = "wifi_primary_action",
                onPrimaryAction = view.onPrimaryAction,
                secondaryActionLabel = view.secondaryLabel,
                secondaryActionTag = "wifi_secondary_action",
                onSecondaryAction = view.onSecondaryAction,
                discoveredServers = uiState.discoveredServers,
                onSelectServer = onConnectDiscoveredServer,
                footerContent = if (uiState.tcpConnectionState is TcpConnectionState.Idle ||
                    uiState.tcpConnectionState is TcpConnectionState.Error
                ) {
                    {
                        var manualHost by rememberSaveable(uiState.lastWifiHost) {
                            mutableStateOf(uiState.lastWifiHost.ifBlank { "192.168.43.1" })
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = manualHost,
                                    onValueChange = { manualHost = it },
                                    label = { Text("Direct IP") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("wifi_manual_host_input"),
                                )
                                TextButton(
                                    onClick = { onConnectManualWifi(manualHost, uiState.lastWifiPort) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("wifi_manual_connect_button"),
                                ) {
                                    Text("Connect")
                                }
                            }
                            TextButton(
                                onClick = { onConnectManualWifi("127.0.0.1", uiState.lastWifiPort) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_localhost_connect_button"),
                            ) {
                                Text("Use localhost (127.0.0.1:${uiState.lastWifiPort})")
                            }
                        }
                    }
                } else {
                    null
                },
                cardTestTag = "wifi_simple_card",
                modifier = Modifier.fillMaxSize(),
            )
        }

        CockpitTab.USB -> {
            val view = resolveUsbCardModel(
                isUsbHostSupported = uiState.isUsbHostSupported,
                usbState = uiState.connectionState,
                framingState = uiState.framingSessionState,
                attachedDeviceName = uiState.attachedDevices.firstOrNull()?.productLabel,
                onRetryUsb = onRetryUsb,
                onDisconnectUsb = onDisconnectUsb,
                onRetryProjection = onRetryProjection,
                onOpenProjection = { onSelectTab(CockpitTab.PROJECTION) },
            )
            SimpleConnectionStatusCard(
                icon = Icons.Rounded.Usb,
                gradientTop = TileOrangeTop,
                gradientBottom = TileOrangeBottom,
                phase = view.phase,
                headline = view.headline,
                statusText = view.statusText,
                primaryActionLabel = view.primaryLabel,
                primaryActionTag = "usb_primary_action",
                onPrimaryAction = view.onPrimaryAction,
                secondaryActionLabel = view.secondaryLabel,
                secondaryActionTag = "usb_secondary_action",
                onSecondaryAction = view.onSecondaryAction,
                cardTestTag = "usb_simple_card",
                modifier = Modifier.fillMaxSize(),
            )
        }

        CockpitTab.PROJECTION -> {
            val isUsbConnected = uiState.connectionState is UsbConnectionState.Connected
            val isWifiConnected = uiState.tcpConnectionState is TcpConnectionState.Connected
            val isSessionActive = uiState.framingSessionState is FramingSessionState.Active
            val isDecodingVideo = uiState.videoDecoderState is VideoDecoderState.Decoding
            val decoderError = uiState.videoDecoderState as? VideoDecoderState.Error
            val framingError = uiState.framingSessionState as? FramingSessionState.Error
            val isHandshaking = uiState.framingSessionState is FramingSessionState.NegotiatingVersion ||
                uiState.framingSessionState is FramingSessionState.TlsHandshake

            when {
                decoderError != null -> {
                    SimpleProjectionStandbyCard(
                        phase = SimpleConnectionPhase.ERROR,
                        headline = "Projection Error",
                        statusText = decoderError.message,
                        showConnectButtons = false,
                        showFullscreenButton = false,
                        onConnectWifi = { onSelectTab(CockpitTab.WIFI) },
                        onConnectUsb = { onSelectTab(CockpitTab.USB) },
                        onRetry = onRetryProjection,
                        onEnterFullscreen = { onSetFullscreenProjection(true) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                isSessionActive || isDecodingVideo -> {
                    ProjectionSurfacePanel(
                        config = uiState.videoConfig,
                        decoderState = uiState.videoDecoderState,
                        touchTelemetry = uiState.touchTelemetry,
                        isFullscreen = false,
                        onToggleFullscreen = { onSetFullscreenProjection(true) },
                        onSurfaceReady = onSurfaceReady,
                        onSurfaceDestroyed = onSurfaceDestroyed,
                        onTouchEvent = onProjectionTouch,
                        sensorTelemetry = uiState.sensorTelemetry,
                        tripSnapshot = uiState.tripSnapshot,
                        hudOverlayEnabled = uiState.hudOverlayEnabled,
                        hudSpeedUnit = uiState.hudSpeedUnit,
                        onToggleHudOverlay = onToggleHudOverlay,
                        onToggleHudSpeedUnit = onToggleHudSpeedUnit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                framingError != null -> {
                    SimpleProjectionStandbyCard(
                        phase = SimpleConnectionPhase.ERROR,
                        headline = "Connection Error",
                        statusText = framingError.message,
                        showConnectButtons = false,
                        showFullscreenButton = false,
                        onConnectWifi = { onSelectTab(CockpitTab.WIFI) },
                        onConnectUsb = { onSelectTab(CockpitTab.USB) },
                        onRetry = onRetryProjection,
                        onEnterFullscreen = { onSetFullscreenProjection(true) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                isUsbConnected || isWifiConnected || isHandshaking -> {
                    SimpleProjectionStandbyCard(
                        phase = SimpleConnectionPhase.CONNECTING,
                        headline = "Starting Android Auto",
                        statusText = "Preparing display stream...",
                        showConnectButtons = false,
                        showFullscreenButton = false,
                        onConnectWifi = { onSelectTab(CockpitTab.WIFI) },
                        onConnectUsb = { onSelectTab(CockpitTab.USB) },
                        onRetry = onRetryProjection,
                        onEnterFullscreen = { onSetFullscreenProjection(true) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    SimpleProjectionStandbyCard(
                        phase = SimpleConnectionPhase.IDLE,
                        headline = "Not Connected",
                        statusText = "Choose Wi-Fi or USB to start Android Auto",
                        showConnectButtons = true,
                        showFullscreenButton = false,
                        onConnectWifi = { onSelectTab(CockpitTab.WIFI) },
                        onConnectUsb = { onSelectTab(CockpitTab.USB) },
                        onRetry = onRetryProjection,
                        onEnterFullscreen = { onSetFullscreenProjection(true) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        CockpitTab.BLUETOOTH -> {
            val isHotspotActive = uiState.hotspotServerState is HotspotServerState.Listening ||
                uiState.hotspotServerState is HotspotServerState.ClientConnected
            BluetoothConnectionPanel(
                hasPermission = uiState.bluetoothMonitorState.permissionGranted,
                pairedDevices = uiState.pairedBluetoothDevices,
                wirelessState = uiState.btWirelessState,
                isHotspotActive = isHotspotActive,
                onRequestPermission = onRequestBluetoothPermission,
                onRefreshPaired = onRefreshBluetooth,
                onSelectDevice = onConnectPairedBluetooth,
                onCancelTrigger = onCancelBluetoothTrigger,
                onOpenHotspot = { onSelectTab(CockpitTab.HOTSPOT) },
                framingState = uiState.framingSessionState,
                onRetryProjection = onRetryProjection,
                modifier = Modifier.fillMaxSize(),
            )
        }

        CockpitTab.HOTSPOT -> {
            HotspotConnectionPanel(
                hasPermission = uiState.hasHotspotPermission,
                hotspotState = uiState.hotspotServerState,
                onRequestPermission = onRequestHotspotPermission,
                onStartHotspot = onStartHotspot,
                onStopHotspot = onStopHotspot,
                onOpenSystemHotspotSettings = onOpenSystemHotspotSettings,
                onStartListenerOnly = onStartHotspotListenerOnly,
                onOpenBluetooth = { onSelectTab(CockpitTab.BLUETOOTH) },
                framingState = uiState.framingSessionState,
                onRetryProjection = onRetryProjection,
                modifier = Modifier.fillMaxSize(),
            )
        }

        CockpitTab.HOME,
        CockpitTab.SETTINGS,
        -> Unit
    }
}

private data class ConnectionCardUiModel(
    val phase: SimpleConnectionPhase,
    val headline: String,
    val statusText: String,
    val primaryLabel: String?,
    val onPrimaryAction: (() -> Unit)?,
    val secondaryLabel: String? = null,
    val onSecondaryAction: (() -> Unit)? = null,
)

internal fun handshakeStageLabel(framingState: FramingSessionState): String = when (framingState) {
    FramingSessionState.Idle -> "Starting session..."
    is FramingSessionState.NegotiatingVersion -> "Waiting for server version..."
    is FramingSessionState.TlsHandshake -> "Securing connection (TLS)..."
    is FramingSessionState.Active -> "Android Auto is ready"
    is FramingSessionState.Closed -> "Session closed by server"
    is FramingSessionState.Error -> framingState.message
}

private fun resolveWifiCardModel(
    tcpState: TcpConnectionState,
    framingState: FramingSessionState,
    isScanning: Boolean,
    searchError: String?,
    onRetryWifi: () -> Unit,
    onCancelWifiSearch: () -> Unit,
    onDisconnectWifi: () -> Unit,
    onRetryProjection: () -> Unit,
    onOpenProjection: () -> Unit,
): ConnectionCardUiModel {
    return when (tcpState) {
        is TcpConnectionState.Connected -> when (framingState) {
            is FramingSessionState.Error -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.ERROR,
                headline = "Session Error",
                statusText = framingState.message,
                primaryLabel = "Retry",
                onPrimaryAction = onRetryProjection,
                secondaryLabel = "Disconnect",
                onSecondaryAction = onDisconnectWifi,
            )

            is FramingSessionState.Active -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.CONNECTED,
                headline = "Connected",
                statusText = "Android Auto is ready",
                primaryLabel = "Disconnect",
                onPrimaryAction = onDisconnectWifi,
                secondaryLabel = "Open",
                onSecondaryAction = onOpenProjection,
            )

            is FramingSessionState.Closed -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.ERROR,
                headline = "Session Closed",
                statusText = "Session closed by server",
                primaryLabel = "Retry",
                onPrimaryAction = onRetryProjection,
                secondaryLabel = "Disconnect",
                onSecondaryAction = onDisconnectWifi,
            )

            else -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.CONNECTING,
                headline = "Starting Android Auto",
                statusText = handshakeStageLabel(framingState),
                primaryLabel = "Cancel",
                onPrimaryAction = onDisconnectWifi,
            )
        }

        is TcpConnectionState.Connecting -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.CONNECTING,
            headline = "Connecting",
            statusText = "Connecting to ${tcpState.host}...",
            primaryLabel = "Cancel",
            onPrimaryAction = onCancelWifiSearch,
        )

        is TcpConnectionState.Error -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.ERROR,
            headline = "Connection Failed",
            statusText = tcpState.message,
            primaryLabel = "Retry",
            onPrimaryAction = onRetryWifi,
        )

        TcpConnectionState.Idle -> when {
            isScanning -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.SEARCHING,
                headline = "Searching Wi-Fi",
                statusText = "Looking for Head Unit Server...",
                primaryLabel = "Cancel",
                onPrimaryAction = onCancelWifiSearch,
            )

            searchError != null -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.ERROR,
                headline = "No Server Found",
                statusText = searchError,
                primaryLabel = "Retry",
                onPrimaryAction = onRetryWifi,
            )

            else -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.IDLE,
                headline = "Wi-Fi Ready",
                statusText = "Start Head Unit Server on your phone",
                primaryLabel = "Search",
                onPrimaryAction = onRetryWifi,
            )
        }
    }
}

private fun resolveUsbCardModel(
    isUsbHostSupported: Boolean,
    usbState: UsbConnectionState,
    framingState: FramingSessionState,
    attachedDeviceName: String?,
    onRetryUsb: () -> Unit,
    onDisconnectUsb: () -> Unit,
    onRetryProjection: () -> Unit,
    onOpenProjection: () -> Unit,
): ConnectionCardUiModel {
    if (!isUsbHostSupported) {
        return ConnectionCardUiModel(
            phase = SimpleConnectionPhase.ERROR,
            headline = "USB Host Unavailable",
            statusText = "This device does not support USB OTG host mode.",
            primaryLabel = null,
            onPrimaryAction = null,
        )
    }

    return when (usbState) {
        is UsbConnectionState.Connected -> when (framingState) {
            is FramingSessionState.Error -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.ERROR,
                headline = "Session Error",
                statusText = framingState.message,
                primaryLabel = "Retry",
                onPrimaryAction = onRetryProjection,
                secondaryLabel = "Disconnect",
                onSecondaryAction = onDisconnectUsb,
            )

            is FramingSessionState.Active -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.CONNECTED,
                headline = "Connected",
                statusText = usbState.device.productLabel,
                primaryLabel = "Disconnect",
                onPrimaryAction = onDisconnectUsb,
                secondaryLabel = "Open",
                onSecondaryAction = onOpenProjection,
            )

            is FramingSessionState.Closed -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.ERROR,
                headline = "Session Closed",
                statusText = "Session closed by server",
                primaryLabel = "Retry",
                onPrimaryAction = onRetryProjection,
                secondaryLabel = "Disconnect",
                onSecondaryAction = onDisconnectUsb,
            )

            else -> ConnectionCardUiModel(
                phase = SimpleConnectionPhase.CONNECTING,
                headline = "Starting Android Auto",
                statusText = handshakeStageLabel(framingState),
                primaryLabel = "Cancel",
                onPrimaryAction = onDisconnectUsb,
            )
        }

        is UsbConnectionState.PermissionRequired -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.CONNECTING,
            headline = "Allow USB Access",
            statusText = "Approve the prompt for ${usbState.device.productLabel}",
            primaryLabel = "Retry",
            onPrimaryAction = onRetryUsb,
        )

        is UsbConnectionState.Handshaking -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.CONNECTING,
            headline = "Connecting USB",
            statusText = "Switching phone to Android Auto mode...",
            primaryLabel = "Cancel",
            onPrimaryAction = onDisconnectUsb,
        )

        is UsbConnectionState.WaitingForReenumeration -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.CONNECTING,
            headline = "Connecting USB",
            statusText = "Waiting for phone to reconnect...",
            primaryLabel = "Cancel",
            onPrimaryAction = onDisconnectUsb,
        )

        is UsbConnectionState.Error -> ConnectionCardUiModel(
            phase = SimpleConnectionPhase.ERROR,
            headline = "Connection Failed",
            statusText = usbState.message,
            primaryLabel = "Retry",
            onPrimaryAction = onRetryUsb,
        )

        UsbConnectionState.Idle -> if (attachedDeviceName != null) {
            ConnectionCardUiModel(
                phase = SimpleConnectionPhase.CONNECTING,
                headline = "Phone Detected",
                statusText = "Connecting to $attachedDeviceName...",
                primaryLabel = "Retry",
                onPrimaryAction = onRetryUsb,
            )
        } else {
            ConnectionCardUiModel(
                phase = SimpleConnectionPhase.SEARCHING,
                headline = "Waiting for USB",
                statusText = "Plug in your phone with a data cable",
                primaryLabel = "Retry",
                onPrimaryAction = onRetryUsb,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 960, heightDp = 480, backgroundColor = 0xFF000000)
@Composable
private fun OpenHeadunitLauncherPreview() {
    OpenHeadunitTheme {
        OpenHeadunitScreen(
            uiState = HeadunitUiState(activeTab = CockpitTab.HOME, isUsbHostSupported = true),
            onSelectTab = {},
            onSetFullscreenProjection = {},
            onSelectMode = {},
            onRetryUsb = {},
            onDisconnectUsb = {},
            onToggleAudioMode = {},
            onRetryWifi = {},
            onCancelWifiSearch = {},
            onConnectDiscoveredServer = {},
            onConnectManualWifi = { _, _ -> },
            onDisconnectWifi = {},
            onRetryProjection = {},
            onRegenerateCert = {},
            onSurfaceReady = {},
            onSurfaceDestroyed = {},
            onProjectionTouch = { _, _, _ -> false },
            onSelectResolution = {},
            onSelectFps = {},
            onStepDpi = {},
            onToggleHardwareDecoder = {},
            onSetHudOverlayEnabled = {},
            onToggleHudOverlay = {},
            onSelectHudSpeedUnit = {},
            onToggleHudSpeedUnit = {},
            onToggleAudioSink = { _, _ -> },
            onSelectAudioCodec = {},
            onSelectEqPreset = {},
            onSelectSpeedVolumeLevel = {},
            onToggleBtAutoConnect = {},
            onRefreshBluetoothAndHotspot = {},
            onConnectPairedBluetooth = {},
            onCancelBluetoothTrigger = {},
            onStartHotspot = {},
            onStopHotspot = {},
            onStartHotspotListenerOnly = {},
            onDismissReverseCamera = {},
            onSelectDriverPosition = {},
            onSelectNightMode = {},
            onCycleNightMode = {},
            onToggleMicrophone = {},
            onToggleGpsSensor = {},
            onToggleAutoStartFraming = {},
            onRefreshPermissions = {},
            onTriggerVoiceAssistant = {},
            onResetSettings = {},
            onExitApp = {},
        )
    }
}
