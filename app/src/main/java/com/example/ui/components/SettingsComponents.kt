package com.example.ui.components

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
import com.example.mic.MicrophoneTelemetry
import com.example.protocol.AapChannelId
import com.example.protocol.DriverPosition
import com.example.protocol.NightModePreference
import com.example.protocol.tls.TlsCertificateInfo
import com.example.sensors.VehicleSensorTelemetry
import com.example.ui.ConnectionMode
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoolwalkSwitchOnThumb
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkTertiary
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberOnContainer
import com.example.ui.theme.StatusCaution
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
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
 * category rows with short live value summaries.
 */
@Composable
fun SettingsCategoryListPanel(
    selectedCategory: SettingsCategory?,
    connectionMode: ConnectionMode,
    videoConfig: VideoDecoderConfig,
    audioConfig: AudioSinkConfig,
    nightModePreference: NightModePreference,
    microphoneTelemetry: MicrophoneTelemetry,
    autoStartFraming: Boolean,
    onSelectCategory: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeAudioSummary = buildString {
        val parts = buildList {
            if (audioConfig.mediaEnabled) add("Media")
            if (audioConfig.navigationEnabled) add("Nav")
            if (audioConfig.voiceCallEnabled) add("Call")
        }
        append(if (parts.isEmpty()) "Bluetooth only" else parts.joinToString(", "))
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
        color = CarbonSurface,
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
                    color = InkPrimary,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SettingsCategory.entries.forEachIndexed { index, category ->
                val summary = when (category) {
                    SettingsCategory.DISPLAY -> "${videoConfig.resolution.shortLabel} • ${videoConfig.targetFps} fps"
                    SettingsCategory.AUDIO -> activeAudioSummary
                    SettingsCategory.VOICE_SENSORS -> "$micSummary • ${nightModePreference.shortLabel}"
                    SettingsCategory.CONNECTION -> "${if (connectionMode == ConnectionMode.USB_AOA) "USB" else "Wi-Fi"}${if (autoStartFraming) " • Auto" else ""}"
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
                        .background(if (isSelected) CarbonElevated else Color.Transparent)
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
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isSelected) SignalAmber else InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (isSelected) SignalAmber else InkTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (index < SettingsCategory.entries.lastIndex && !isSelected) {
                    HorizontalDivider(
                        color = HairlineBorder,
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
    aoaAudioModeEnabled: Boolean,
    audioConfig: AudioSinkConfig,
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
    onToggleAoaAudioMode: (Boolean) -> Unit,
    onToggleSink: (AudioSinkType, Boolean) -> Unit,
    onSelectCodec: (AudioCodecFormat) -> Unit,
    onSelectDriverPosition: (DriverPosition) -> Unit,
    onSelectNightMode: (NightModePreference) -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleGpsSensor: (Boolean) -> Unit,
    onToggleAutoStartFraming: (Boolean) -> Unit,
    onRegenerateCert: () -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_detail_panel"),
        shape = RoundedCornerShape(24.dp),
        color = CarbonSurface,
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
                            tint = InkPrimary,
                        )
                    }
                }
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 26.sp,
                    ),
                    color = InkPrimary,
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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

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
                                color = InkPrimary,
                            )
                            Text(
                                text = "${videoConfig.dpi} DPI",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SignalAmber,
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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

                    CarToggleRow(
                        title = "Hardware video decoding",
                        subtitle = if (videoConfig.useHardwareDecoder) "Recommended" else "Software fallback",
                        checked = videoConfig.useHardwareDecoder,
                        onCheckedChange = onToggleHardwareDecoder,
                        tag = "toggle_hw_decoder",
                    )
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
                        HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

                    CarPillRow(label = "Night mode") {
                        NightModePreference.entries.forEach { pref ->
                            CoolwalkPillOption(
                                label = pref.shortLabel,
                                selected = nightModePreference == pref,
                                onClick = { onSelectNightMode(pref) },
                                tag = "settings_night_${pref.shortLabel.lowercase()}",
                            )
                        }
                    }
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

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
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

                    CarToggleRow(
                        title = "Auto-connect",
                        subtitle = "Start Android Auto when linked",
                        checked = autoStartFraming,
                        onCheckedChange = onToggleAutoStartFraming,
                        tag = "settings_toggle_autostart",
                    )
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)

                    CarToggleRow(
                        title = "USB audio mode",
                        subtitle = "Request phone USB audio (AOA 2.0)",
                        checked = aoaAudioModeEnabled,
                        onCheckedChange = onToggleAoaAudioMode,
                        tag = "settings_toggle_aoa_audio",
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
                            label = "Night sensor",
                            value = if (sensorTelemetry.isNightModeActive) "Night" else "Day",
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
                            border = BorderStroke(1.dp, StatusCrimson.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusCrimson),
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CarbonElevated)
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
                tint = SignalAmber,
                modifier = Modifier.size(20.dp),
            )
            Column {
                Text(
                    text = "Security certificate",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    color = InkPrimary,
                )
                Text(
                    text = when {
                        isGenerating -> "Generating..."
                        certInfo != null -> "RSA-2048 ready"
                        else -> "Initializing"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (certInfo != null) StatusEmerald else InkSecondary,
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CarbonElevated)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            color = InkPrimary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = if (highlight) StatusEmerald else InkSecondary,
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
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sensors_mic_telemetry_card"),
        shape = RoundedCornerShape(24.dp),
        color = CarbonSurface,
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
                    tint = SignalAmber,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Sensors & Mic",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                )
            }

            TelemetryRow(
                label = "Night mode",
                value = buildString {
                    append(if (sensorTelemetry.isNightModeActive) "NIGHT" else "DAY")
                    sensorTelemetry.ambientLux?.let { append(" • %.0f lx".format(Locale.US, it)) }
                },
                accent = if (sensorTelemetry.isNightModeActive) SignalAmberOnContainer else StatusCaution,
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
                accent = if (sensorTelemetry.hasGpsFix) StatusEmerald else InkSecondary,
            )
            TelemetryRow(
                label = "Microphone",
                value = when {
                    !micTelemetry.enabledInSettings -> "Off"
                    !micTelemetry.permissionGranted -> "Permission needed"
                    micTelemetry.isCapturing -> "Live (${micTelemetry.framesSent})"
                    else -> "Ready"
                },
                accent = if (micTelemetry.isCapturing) StatusEmerald else InkSecondary,
            )
            TelemetryRow(
                label = "Channels",
                value = if (openChannels.isEmpty()) {
                    "Standby"
                } else {
                    openChannels.sorted().joinToString(", ") { AapChannelId.displayName(it) }
                },
                accent = if (openChannels.isNotEmpty()) StatusEmerald else InkSecondary,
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CarbonElevated)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = InkPrimary)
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
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("audio_telemetry_card"),
        shape = RoundedCornerShape(24.dp),
        color = CarbonSurface,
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
                    tint = SignalAmber,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Audio Streams",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                )
            }

            AudioSinkType.entries.forEach { sinkType ->
                val t = audioTelemetry[sinkType]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CarbonElevated)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sinkType.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (t?.enabled == true) t.activeCodec else "Bluetooth",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (t?.enabled == true) StatusEmerald else SignalAmberOnContainer,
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
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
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
            color = InkPrimary,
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
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(CarbonElevated)
            .border(1.dp, if (enabled) HairlineBorder else HairlineBorder.copy(alpha = 0.4f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) InkPrimary else InkTertiary,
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
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) SignalAmber else CarbonElevated)
            .border(
                1.dp,
                if (selected) SignalAmber else HairlineBorder,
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
            color = if (selected) CoolwalkSwitchOnThumb else InkPrimary,
            maxLines = 1,
        )
    }
}
