package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.camera.ReverseGearIntentParser
import com.example.ui.HeadunitViewModel
import com.example.ui.OpenHeadunitScreen
import com.example.ui.theme.OpenHeadunitTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HeadunitViewModel by viewModels()

    private val reverseGearReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            ReverseGearIntentParser.parseReverseState(intent)?.let { active ->
                viewModel.setReverseCameraActive(active)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSystemNight = isSystemNightMode(resources.configuration)
        viewModel.updateSystemNightMode(initialSystemNight)
        applySystemBarStyle(isDark = initialSystemNight)

        if (savedInstanceState == null) {
            viewModel.handleIncomingIntent(intent)
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val isDarkDashboard = uiState.sensorTelemetry.isNightModeActive

            LaunchedEffect(isDarkDashboard) {
                applySystemBarStyle(isDark = isDarkDashboard)
            }

            OpenHeadunitTheme(isDarkTheme = isDarkDashboard) {
                OpenHeadunitScreen(
                    uiState = uiState,
                    onSelectTab = viewModel::selectTab,
                    onSetFullscreenProjection = viewModel::setFullscreenProjection,
                    onSelectMode = viewModel::selectConnectionMode,
                    onRetryUsb = viewModel::retryUsbConnection,
                    onDisconnectUsb = viewModel::disconnectUsb,
                    onToggleAudioMode = viewModel::setRequestAudioModeEnabled,
                    onRetryWifi = viewModel::retryWifiConnection,
                    onCancelWifiSearch = viewModel::cancelWifiSearch,
                    onConnectDiscoveredServer = viewModel::connectDiscoveredServer,
                    onConnectManualWifi = viewModel::connectManualWifi,
                    onDisconnectWifi = viewModel::disconnectWifi,
                    onRetryProjection = viewModel::retryProjection,
                    onRegenerateCert = viewModel::regenerateTlsCertificate,
                    onSurfaceReady = viewModel::onProjectionSurfaceReady,
                    onSurfaceDestroyed = viewModel::onProjectionSurfaceDestroyed,
                    onProjectionTouch = viewModel::handleProjectionTouch,
                    onSelectResolution = viewModel::setVideoResolution,
                    onStepDpi = viewModel::stepVideoDpi,
                    onToggleHardwareDecoder = viewModel::setHardwareDecoderEnabled,
                    onSetHudOverlayEnabled = viewModel::setHudOverlayEnabled,
                    onToggleHudOverlay = viewModel::toggleHudOverlay,
                    onSelectHudSpeedUnit = viewModel::setHudSpeedUnit,
                    onToggleHudSpeedUnit = viewModel::toggleHudSpeedUnit,
                    onToggleAudioSink = viewModel::toggleAudioSink,
                    onSelectAudioCodec = viewModel::selectAudioCodec,
                    onSelectEqPreset = viewModel::selectEqPreset,
                    onSelectSpeedVolumeLevel = viewModel::selectSpeedVolumeLevel,
                    onToggleBtAutoConnect = viewModel::setBtAutoConnectEnabled,
                    onRefreshBluetoothAndHotspot = viewModel::refreshBluetoothAndHotspotState,
                    onConnectPairedBluetooth = viewModel::connectPairedBluetoothDevice,
                    onCancelBluetoothTrigger = viewModel::cancelBluetoothTrigger,
                    onStartHotspot = viewModel::startHotspotServer,
                    onStopHotspot = viewModel::stopHotspotServer,
                    onStartHotspotListenerOnly = viewModel::startHotspotListenerOnly,
                    onDismissReverseCamera = { viewModel.setReverseCameraActive(false) },
                    onResetSettings = viewModel::resetSettingsToDefaults,
                    onSelectFps = viewModel::setVideoFps,
                    onSelectDriverPosition = viewModel::setDriverPosition,
                    onSelectNightMode = viewModel::setNightModePreference,
                    onCycleNightMode = viewModel::cycleNightModePreference,
                    onToggleMicrophone = viewModel::setMicrophoneEnabled,
                    onToggleGpsSensor = viewModel::setGpsSensorEnabled,
                    onToggleAutoStartFraming = viewModel::setAutoStartFraming,
                    onRefreshPermissions = viewModel::refreshRuntimePermissions,
                    onTriggerVoiceAssistant = viewModel::triggerVoiceAssistant,
                    onExitApp = { finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            ReverseGearIntentParser.SUPPORTED_ACTIONS.forEach { addAction(it) }
        }
        ContextCompat.registerReceiver(
            this,
            reverseGearReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    override fun onStop() {
        runCatching { unregisterReceiver(reverseGearReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshRuntimePermissions()
        viewModel.updateSystemNightMode(isSystemNightMode(resources.configuration))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        viewModel.updateSystemNightMode(isSystemNightMode(newConfig))
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.onTrimMemory(level)
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (viewModel.handleHardwareKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
    }

    private fun applySystemBarStyle(isDark: Boolean) {
        val style = if (isDark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private fun isSystemNightMode(config: Configuration): Boolean {
        return (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}
