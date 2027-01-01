package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.HeadunitViewModel
import com.example.ui.OpenHeadunitScreen
import com.example.ui.theme.OpenHeadunitTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HeadunitViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) {
            viewModel.handleIncomingIntent(intent)
        }

        setContent {
            OpenHeadunitTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
                    onDisconnectWifi = viewModel::disconnectWifi,
                    onRetryProjection = viewModel::retryProjection,
                    onRegenerateCert = viewModel::regenerateTlsCertificate,
                    onSurfaceReady = viewModel::onProjectionSurfaceReady,
                    onSurfaceDestroyed = viewModel::onProjectionSurfaceDestroyed,
                    onProjectionTouch = viewModel::handleProjectionTouch,
                    onSelectResolution = viewModel::setVideoResolution,
                    onStepDpi = viewModel::stepVideoDpi,
                    onToggleHardwareDecoder = viewModel::setHardwareDecoderEnabled,
                    onToggleAudioSink = viewModel::toggleAudioSink,
                    onSelectAudioCodec = viewModel::selectAudioCodec,
                    onResetSettings = viewModel::resetSettingsToDefaults,
                    onSelectFps = viewModel::setVideoFps,
                    onSelectDriverPosition = viewModel::setDriverPosition,
                    onSelectNightMode = viewModel::setNightModePreference,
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

    override fun onResume() {
        super.onResume()
        viewModel.refreshRuntimePermissions()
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
}
