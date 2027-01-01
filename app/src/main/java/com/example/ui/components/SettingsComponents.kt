package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioChannelTelemetry
import com.example.audio.AudioCodecFormat
import com.example.audio.AudioSinkConfig
import com.example.audio.AudioSinkType
import com.example.audio.EqPreset
import com.example.audio.SpeedVolumeController
import com.example.audio.SpeedVolumeLevel
import com.example.bluetooth.BluetoothMonitorState
import com.example.mic.MicrophoneTelemetry
import com.example.protocol.AapChannelId
import com.example.protocol.DriverPosition
import com.example.protocol.NightModePreference
import com.example.protocol.tls.TlsCertificateInfo
import com.example.sensors.VehicleSensorTelemetry
import com.example.ui.ConnectionMode
import com.example.ui.HudSpeedUnit
import com.example.ui.theme.LocalDashboardColors
import com.example.ui.theme.TileBlueBottom
import com.example.ui.theme.TileBlueTop
import com.example.ui.theme.TileOrangeBottom
import com.example.ui.theme.TileOrangeTop
import com.example.ui.theme.TilePurpleBottom
import com.example.ui.theme.TilePurpleTop
import com.example.ui.theme.TileSlateBottom
import com.example.ui.theme.TileSlateTop
import com.example.video.VideoDecoderConfig
import com.example.video.VideoResolution
import java.util.Locale

/**
 * Car-friendly top-level categories for the Coolwalk Settings master-detail view.
 * Keeps each screen to 3–4 spacious controls with zero visual clutter while driving.
 */
enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
    val tag: String,
) {
    DISPLAY("Display", Icons.Rounded.DisplaySettings, "settings_cat_display"),
    AUDIO("Audio", Icons.Rounded.VolumeUp, "settings_cat_audio"),
    VOICE_SENSORS("Voice & Sensors", Icons.Rounded.Mic, "settings_cat_voice_sensors"),
    CONNECTION("Connection", Icons.Rounded.Usb, "settings_cat_connection"),
    SYSTEM("System", Icons.Rounded.Security, "settings_cat_system"),
}

/**
 * Left pane of the Coolwalk Settings screen: circular gear header + 5 large touch-friendly
 * category rows with short live value summaries. Adapts seamlessly to Day and Night themes.
 */
@Composable
fun SettingsCategoryListPanel(
    selectedCategory: SettingsCategory?,
    connectionMode: ConnectionMode,
    videoConfig: VideoDecoderConfig,
    hudOverlayEnabled: Boolean,
    audioConfig: AudioSinkConfig,
    eqPreset: EqPreset,
    speedVolumeLevel: SpeedVolumeLevel,
    nightModePreference: NightModePreference,
    microphoneTelemetry: MicrophoneTelemetry,
    autoStartFraming: Boolean,
    btAutoConnectEnabled: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = LocalDashboardColors.current

    val activeAudioSummary = buildString {
        val parts = buildList {
            if (audioConfig.mediaEnabled) add("Media")
            if (audioConfig.navigationEnabled) add("Nav")
            if (audioConfig.voiceCallEnabled) add("Call")
        }
        append(if (parts.isEmpty()) "Bluetooth only" else parts.joinToString(", "))
        append(" • ${eqPreset.label}")
        if (speedVolumeLevel.isEnabled) {
            append(" • SVC ${speedVolumeLevel.label}")
        }
    }
    val micSummary = if (microphoneTelemetry.enabledInSettings && microphoneTelemetry.permissionGranted) {
        "Mic on"
    } else {
        "Mic off"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_category_panel"),
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = if (ext.isDark) null else BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(TileSlateTop, TileSlateBottom))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 28.sp,
                    ),
                    color = cs.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsCategory.entries.forEachIndexed { index, category ->
                val summary = when (category) {
                    SettingsCategory.DISPLAY -> "${videoConfig.resolution.shortLabel} • ${videoConfig.targetFps} fps${if (hudOverlayEnabled) " • HUD" else ""}"
                    SettingsCategory.AUDIO -> activeAudioSummary
                    SettingsCategory.VOICE_SENSORS -> "$micSummary • ${nightModePreference.shortLabel}"
                    SettingsCategory.CONNECTION -> "${if (connectionMode == ConnectionMode.USB_AOA) "USB" else "Wi-Fi"}${if (autoStartFraming) " • Auto" else ""}${if (btAutoConnectEnabled) " • BT" else ""}"
                    SettingsCategory.SYSTEM -> "Security & reset"
                }
                val (gradTop, gradBottom) = when (category) {
                    SettingsCategory.DISPLAY -> TileBlueTop to TileBlueBottom
                    SettingsCategory.AUDIO -> TilePurpleTop to TilePurpleBottom
                    SettingsCategory.VOICE_SENSORS -> TileOrangeTop to TileOrangeBottom
                    SettingsCategory.CONNECTION -> TileBlueTop to TileBlueBottom
                    SettingsCategory.SYSTEM -> TileSlateTop to TileSlateBottom
                }
                val isSelected = selectedCategory == category

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isSelected) cs.surfaceVariant else Color.Transparent)
                        .clickable { onSelectCategory(category) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(category.tag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(gradTop, gradBottom))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = category.title,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                fontSize = 19.sp,
                            ),
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isSelected) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (isSelected) cs.primary else ext.inkTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (index < SettingsCategory.entries.lastIndex && !isSelected) {
                    HorizontalDivider(
                        color = cs.outline,
                        thickness = 1.dp,
                        modifier = Modifier.padding(start = 66.dp, end = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * Right detail pane showing ONLY the selected category's big, uncluttered, car-friendly controls.
 */
@Composable
fun SettingsCategoryDetailPanel(
    category: SettingsCategory,
    showBackButton: Boolean,
    onBackClick: () -> Unit,
    connectionMode: ConnectionMode,
    videoConfig: VideoDecoderConfig,
    hudOverlayEnabled: Boolean,
    hudSpeedUnit: HudSpeedUnit,
    aoaAudioModeEnabled: Boolean,
    audioConfig: AudioSinkConfig,
    eqPreset: EqPreset,
    eqEffectAvailable: Boolean,
    speedVolumeLevel: SpeedVolumeLevel,
    speedVolumeGain: Float,
    btAutoConnectEnabled: Boolean,
    bluetoothMonitorState: BluetoothMonitorState,
    driverPosition: DriverPosition,
    nightModePreference: NightModePreference,
    microphoneTelemetry: MicrophoneTelemetry,
    sensorTelemetry: VehicleSensorTelemetry,
    autoStartFraming: Boolean,
    openChannels: Set<Int>,
    tlsCertInfo: TlsCertificateInfo?,
    isGeneratingCert: Boolean,
    onSelectMode: (ConnectionMode) -> Unit,
    onSelectResolution: (VideoResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onStepDpi: (Int) -> Unit,
    onToggleHardwareDecoder: (Boolean) -> Unit,
    onToggleHudOverlay: (Boolean) -> Unit,
    onSelectHudSpeedUnit: (HudSpeedUnit) -> Unit,
    onToggleAoaAudioMode: (Boolean) -> Unit,
    onToggleSink: (AudioSinkType, Boolean) -> Unit,
    onSelectCodec: (AudioCodecFormat) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onSelectSpeedVolumeLevel: (SpeedVolumeLevel) -> Unit,
    onToggleBtAutoConnect: (Boolean) -> Unit,
    onSelectDriverPosition: (DriverPosition) -> Unit,
    onSelectNightMode: (NightModePreference) -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleGpsSensor: (Boolean) -> Unit,
    onToggleAutoStartFraming: (Boolean) -> Unit,
    onRegenerateCert: () -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = LocalDashboardColors.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_detail_panel"),
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = if (ext.isDark) null else BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = cs.onSurface,
                        )
                    }
                }
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 26.sp,
                    ),
                    color = cs.onSurface,
                )
            }

            when (category) {
                SettingsCategory.DISPLAY -> {
                    CarPillRow(label = "Resolution") {
                        VideoResolution.entries.forEach { res ->
                            CoolwalkPillOption(
                                label = res.shortLabel,
                                selected = videoConfig.resolution == res,
                                onClick = { onSelectResolution(res) },
                                tag = "settings_res_${res.shortLabel}",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarPillRow(label = "Frame rate") {
                        listOf(VideoDecoderConfig.FPS_30, VideoDecoderConfig.FPS_60).forEach { fps ->
                            CoolwalkPillOption(
                                label = "$fps fps",
                                selected = videoConfig.targetFps == fps,
                                onClick = { onSelectFps(fps) },
                                tag = "settings_fps_$fps",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 68.dp)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "Display scale",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 19.sp,
                                ),
                                color = cs.onSurface,
                            )
                            Text(
                                text = "${videoConfig.dpi} DPI",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.primary,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StepCircleButton(
                                icon = Icons.Rounded.Remove,
                                contentDescription = "Decrease DPI",
                                enabled = videoConfig.dpi > VideoDecoderConfig.MIN_DPI,
                                onClick = { onStepDpi(-VideoDecoderConfig.DPI_STEP) },
                                tag = "settings_dpi_dec",
                            )
                            StepCircleButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = "Increase DPI",
                                enabled = videoConfig.dpi < VideoDecoderConfig.MAX_DPI,
                                onClick = { onStepDpi(VideoDecoderConfig.DPI_STEP) },
                                tag = "settings_dpi_inc",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "Hardware video decoding",
                        subtitle = if (videoConfig.useHardwareDecoder) "Recommended" else "Software fallback",
                        checked = videoConfig.useHardwareDecoder,
                        onCheckedChange = onToggleHardwareDecoder,
                        tag = "toggle_hw_decoder",
                    )
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "Floating HUD overlay",
                        subtitle = when {
                            !hudOverlayEnabled -> "Speed & compass over projection"
                            !sensorTelemetry.gpsPermissionGranted -> "Allow location for live speed"
                            else -> "Drag anywhere over projection"
                        },
                        checked = hudOverlayEnabled,
                        onCheckedChange = onToggleHudOverlay,
                        tag = "settings_toggle_hud",
                    )

                    if (hudOverlayEnabled) {
                        HorizontalDivider(color = cs.outline, thickness = 1.dp)
                        CarPillRow(label = "HUD speed unit") {
                            HudSpeedUnit.entries.forEach { unit ->
                                CoolwalkPillOption(
                                    label = unit.label,
                                    selected = hudSpeedUnit == unit,
                                    onClick = { onSelectHudSpeedUnit(unit) },
                                    tag = "settings_hud_unit_${unit.name.lowercase()}",
                                )
                            }
                        }
                    }
                }

                SettingsCategory.AUDIO -> {
                    AudioSinkType.entries.forEach { sinkType ->
                        val shortName = when (sinkType) {
                            AudioSinkType.MEDIA -> "Media audio"
                            AudioSinkType.NAVIGATION -> "Navigation voice"
                            AudioSinkType.VOICE_CALL -> "Phone calls"
                        }
                        CarToggleRow(
                            title = shortName,
                            subtitle = if (audioConfig.isEnabled(sinkType)) "Play on head unit" else "Use Bluetooth",
                            checked = audioConfig.isEnabled(sinkType),
                            onCheckedChange = { onToggleSink(sinkType, it) },
                            tag = "toggle_audio_${sinkType.shortLabel.lowercase()}",
                        )
                        HorizontalDivider(color = cs.outline, thickness = 1.dp)
                    }

                    CarPillRow(label = "Audio format") {
                        AudioCodecFormat.entries.forEach { format ->
                            CoolwalkPillOption(
                                label = when (format) {
                                    AudioCodecFormat.AUTO -> "Auto"
                                    AudioCodecFormat.PCM_16BIT -> "PCM"
                                    AudioCodecFormat.AAC_ADTS -> "AAC"
                                },
                                selected = audioConfig.codecFormat == format,
                                onClick = { onSelectCodec(format) },
                                tag = "audio_codec_${format.name.lowercase()}",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    EqualizerPresetSection(
                        selectedPreset = eqPreset,
                        effectAvailable = eqEffectAvailable,
                        onSelectPreset = onSelectEqPreset,
                    )
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    SpeedVolumeSection(
                        selectedLevel = speedVolumeLevel,
                        currentGain = speedVolumeGain,
                        sensorTelemetry = sensorTelemetry,
                        onSelectLevel = onSelectSpeedVolumeLevel,
                    )
                }

                SettingsCategory.VOICE_SENSORS -> {
                    CarPillRow(label = "Driver seat") {
                        DriverPosition.entries.forEach { pos ->
                            CoolwalkPillOption(
                                label = pos.shortLabel,
                                selected = driverPosition == pos,
                                onClick = { onSelectDriverPosition(pos) },
                                tag = "settings_driver_${pos.shortLabel.lowercase()}",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarPillRow(label = "Day / Night") {
                        NightModePreference.entries.forEach { pref ->
                            CoolwalkPillOption(
                                label = pref.shortLabel,
                                selected = nightModePreference == pref,
                                onClick = { onSelectNightMode(pref) },
                                tag = "settings_night_${pref.shortLabel.lowercase()}",
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "Microphone",
                        subtitle = when {
                            !microphoneTelemetry.enabledInSettings -> "Off"
                            !microphoneTelemetry.permissionGranted -> "Tap to allow access"
                            microphoneTelemetry.isCapturing -> "Listening"
                            else -> "Ready for voice"
                        },
                        checked = microphoneTelemetry.enabledInSettings && microphoneTelemetry.permissionGranted,
                        onCheckedChange = onToggleMicrophone,
                        tag = "settings_toggle_mic",
                    )
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "GPS & speed",
                        subtitle = when {
                            !sensorTelemetry.gpsEnabledInSettings -> "Off"
                            !sensorTelemetry.gpsPermissionGranted -> "Tap to allow location"
                            sensorTelemetry.hasGpsFix ->
                                "%.0f km/h".format(Locale.US, sensorTelemetry.speedMetersPerSec * 3.6f)
                            else -> "Searching GPS"
                        },
                        checked = sensorTelemetry.gpsEnabledInSettings && sensorTelemetry.gpsPermissionGranted,
                        onCheckedChange = onToggleGpsSensor,
                        tag = "settings_toggle_gps",
                    )
                }

                SettingsCategory.CONNECTION -> {
                    CarPillRow(label = "Default mode") {
                        CoolwalkPillOption(
                            label = "USB",
                            selected = connectionMode == ConnectionMode.USB_AOA,
                            onClick = { onSelectMode(ConnectionMode.USB_AOA) },
                            tag = "settings_mode_usb",
                        )
                        CoolwalkPillOption(
                            label = "Wi-Fi",
                            selected = connectionMode == ConnectionMode.WIFI_TCP,
                            onClick = { onSelectMode(ConnectionMode.WIFI_TCP) },
                            tag = "settings_mode_wifi",
                        )
                    }
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "Auto-connect",
                        subtitle = "Start Android Auto when linked",
                        checked = autoStartFraming,
                        onCheckedChange = onToggleAutoStartFraming,
                        tag = "settings_toggle_autostart",
                    )
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "USB audio mode",
                        subtitle = "Request phone USB audio (AOA 2.0)",
                        checked = aoaAudioModeEnabled,
                        onCheckedChange = onToggleAoaAudioMode,
                        tag = "settings_toggle_aoa_audio",
                    )
                    HorizontalDivider(color = cs.outline, thickness = 1.dp)

                    CarToggleRow(
                        title = "Bluetooth auto-start",
                        subtitle = when {
                            !bluetoothMonitorState.isBluetoothAvailable -> "Bluetooth unavailable on device"
                            !bluetoothMonitorState.permissionGranted -> "Allow Bluetooth access to auto-start"
                            btAutoConnectEnabled && bluetoothMonitorState.connectedDeviceName != null ->
                                "Connected: ${bluetoothMonitorState.connectedDeviceName}"
                            btAutoConnectEnabled && bluetoothMonitorState.isServiceRunning ->
                                "Listening in background"
                            else -> "Launch Wi-Fi when hands-free connects"
                        },
                        checked = btAutoConnectEnabled && bluetoothMonitorState.isBluetoothAvailable && bluetoothMonitorState.permissionGranted,
                        onCheckedChange = onToggleBtAutoConnect,
                        tag = "settings_toggle_bt_autoconnect",
                    )
                }

                SettingsCategory.SYSTEM -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TlsSummaryRow(
                            certInfo = tlsCertInfo,
                            isGenerating = isGeneratingCert,
                            onRegenerateClick = onRegenerateCert,
                        )
                        SystemStatusRow(
                            label = "Active theme",
                            value = buildString {
                                append(if (sensorTelemetry.isNightModeActive) "Night" else "Day")
                                sensorTelemetry.ambientLux?.let {
                                    append(" • %.0f lx".format(Locale.US, it))
                                }
                            },
                        )
                        SystemStatusRow(
                            label = "Open channels",
                            value = if (openChannels.isEmpty()) "None" else "${openChannels.size} active",
                            highlight = openChannels.isNotEmpty(),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onResetDefaults,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("reset_settings_button"),
                            shape = RoundedCornerShape(27.dp),
                            border = BorderStroke(1.dp, cs.error.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset defaults",
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Reset All Settings",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TlsSummaryRow(
    certInfo: TlsCertificateInfo?,
    isGenerating: Boolean,
    onRegenerateClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = Icons.Rounded.Key,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(20.dp),
            )
            Column {
                Text(
                    text = "Security certificate",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    color = cs.onSurface,
                )
                Text(
                    text = when {
                        isGenerating -> "Generating..."
                        certInfo != null -> "RSA-2048 ready"
                        else -> "Initializing"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (certInfo != null) cs.tertiary else cs.onSurfaceVariant,
                )
            }
        }
        CoolwalkPillOption(
            label = if (isGenerating) "Wait..." else "Renew",
            selected = false,
            onClick = { if (!isGenerating) onRegenerateClick() },
            tag = "regenerate_cert_button",
        )
    }
}

@Composable
private fun SystemStatusRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            color = cs.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = if (highlight) cs.tertiary else cs.onSurfaceVariant,
        )
    }
}

@Composable
fun SensorsAndMicTelemetryCard(
    sensorTelemetry: VehicleSensorTelemetry,
    micTelemetry: MicrophoneTelemetry,
    openChannels: Set<Int>,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = LocalDashboardColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sensors_mic_telemetry_card"),
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = if (ext.isDark) null else BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sensors,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Sensors & Mic",
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
            }

            TelemetryRow(
                label = "Night mode",
                value = buildString {
                    append(if (sensorTelemetry.isNightModeActive) "NIGHT" else "DAY")
                    sensorTelemetry.ambientLux?.let { append(" • %.0f lx".format(Locale.US, it)) }
                },
                accent = if (sensorTelemetry.isNightModeActive) cs.onPrimaryContainer else ext.statusCaution,
            )
            TelemetryRow(
                label = "GPS / Speed",
                value = when {
                    !sensorTelemetry.gpsEnabledInSettings -> "Off"
                    !sensorTelemetry.gpsPermissionGranted -> "Permission needed"
                    sensorTelemetry.hasGpsFix ->
                        "%.0f km/h".format(Locale.US, sensorTelemetry.speedMetersPerSec * 3.6f)
                    else -> "Searching..."
                },
                accent = if (sensorTelemetry.hasGpsFix) cs.tertiary else cs.onSurfaceVariant,
            )
            TelemetryRow(
                label = "Microphone",
                value = when {
                    !micTelemetry.enabledInSettings -> "Off"
                    !micTelemetry.permissionGranted -> "Permission needed"
                    micTelemetry.isCapturing -> "Live (${micTelemetry.framesSent})"
                    else -> "Ready"
                },
                accent = if (micTelemetry.isCapturing) cs.tertiary else cs.onSurfaceVariant,
            )
            TelemetryRow(
                label = "Channels",
                value = if (openChannels.isEmpty()) {
                    "Standby"
                } else {
                    openChannels.sorted().joinToString(", ") { AapChannelId.displayName(it) }
                },
                accent = if (openChannels.isNotEmpty()) cs.tertiary else cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    accent: Color,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AudioTelemetryCard(
    audioTelemetry: Map<AudioSinkType, AudioChannelTelemetry>,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ext = LocalDashboardColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("audio_telemetry_card"),
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = if (ext.isDark) null else BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Audio Streams",
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
            }

            AudioSinkType.entries.forEach { sinkType ->
                val t = audioTelemetry[sinkType]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceVariant)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sinkType.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (t?.enabled == true) t.activeCodec else "Bluetooth",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (t?.enabled == true) cs.tertiary else cs.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun CarToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 19.sp,
                ),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        CoolwalkSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun CarPillRow(
    label: String,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 19.sp,
            ),
            color = cs.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun StepCircleButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val cs = MaterialTheme.colorScheme
    val ext = LocalDashboardColors.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(cs.surfaceVariant)
            .border(1.dp, if (enabled) cs.outline else cs.outline.copy(alpha = 0.4f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) cs.onSurface else ext.inkTertiary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun CoolwalkPillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) cs.primary else cs.surfaceVariant)
            .border(
                1.dp,
                if (selected) cs.primary else cs.outline,
                RoundedCornerShape(24.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) cs.onPrimary else cs.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun EqualizerPresetSection(
    selectedPreset: EqPreset,
    effectAvailable: Boolean,
    onSelectPreset: (EqPreset) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Equalizer",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 19.sp,
                    ),
                    color = cs.onSurface,
                )
                Text(
                    text = if (effectAvailable) {
                        "${selectedPreset.label} • ${selectedPreset.subtitle}"
                    } else {
                        "Saved — applies when audio effect is supported"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EqContourPreview(curve = selectedPreset.normalizedCurve)
        }

        val presets = EqPreset.entries
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.take(2).forEach { preset ->
                    EqPresetButton(
                        preset = preset,
                        selected = selectedPreset == preset,
                        onClick = { onSelectPreset(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.drop(2).forEach { preset ->
                    EqPresetButton(
                        preset = preset,
                        selected = selectedPreset == preset,
                        onClick = { onSelectPreset(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun EqPresetButton(
    preset: EqPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) cs.primary else cs.surfaceVariant)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) cs.primary else cs.outline,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .testTag("settings_eq_${preset.name.lowercase()}"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = preset.label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 18.sp,
            ),
            color = if (selected) cs.onPrimary else cs.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun EqContourPreview(curve: FloatArray) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        curve.forEachIndexed { idx, value ->
            val targetFraction = ((value + 1f) / 2f).coerceIn(0.18f, 1f)
            val animatedFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "eq_bar_$idx",
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(22.dp * animatedFraction)
                    .clip(RoundedCornerShape(3.dp))
                    .background(cs.primary),
            )
        }
    }
}

@Composable
private fun SpeedVolumeSection(
    selectedLevel: SpeedVolumeLevel,
    currentGain: Float,
    sensorTelemetry: VehicleSensorTelemetry,
    onSelectLevel: (SpeedVolumeLevel) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val statusText = SpeedVolumeController.formatStatusLabel(
        level = selectedLevel,
        permissionGranted = sensorTelemetry.gpsPermissionGranted,
        hasGpsFix = sensorTelemetry.hasGpsFix,
        speedKmh = sensorTelemetry.speedMetersPerSec * SpeedVolumeController.MS_TO_KMH,
        gain = currentGain,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Speed-sensitive volume",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = cs.onSurface,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selectedLevel.isEnabled && sensorTelemetry.hasGpsFix) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_svc_status"),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SpeedVolumeLevel.entries.forEach { level ->
                val isSelected = selectedLevel == level
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectLevel(level) }
                        .testTag("settings_svc_${level.name.lowercase()}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) cs.primaryContainer else cs.surfaceVariant,
                    border = if (isSelected) BorderStroke(1.5.dp, cs.primary) else null,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = level.label,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (isSelected) cs.onPrimaryContainer else cs.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}


