package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonHigh
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkTertiary
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberContainer
import com.example.ui.theme.SignalAmberOnContainer
import com.example.ui.theme.StatusCaution
import com.example.ui.theme.StatusCautionContainer
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonContainer
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldContainer
import com.example.usb.EndpointDescriptor
import com.example.usb.LogSeverity
import com.example.usb.UsbAoaConstants.toHex8
import com.example.usb.UsbConnectionState
import com.example.usb.UsbDeviceSnapshot
import com.example.usb.UsbEventLogEntry

@Composable
fun CockpitTopBar(
    isUsbHostSupported: Boolean,
    attachedCount: Int,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isUsbHostSupported) SignalAmber else StatusCrimson),
                )
                Text(
                    text = stringResource(R.string.step_badge_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalAmber,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${stringResource(R.string.app_subtitle)} • ${
                    stringResource(R.string.label_connected_count, attachedCount)
                }",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        IconButton(
            onClick = onScanClick,
            modifier = Modifier
                .background(CarbonElevated, RoundedCornerShape(12.dp))
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .testTag("top_scan_usb_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cd_refresh_usb),
                tint = SignalAmber,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun StatusHeroCard(
    state: UsbConnectionState,
    isUsbHostSupported: Boolean,
    onScanClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onRetryDevice: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accentColor by animateColorAsState(
        targetValue = when (state) {
            is UsbConnectionState.Connected -> StatusEmerald
            is UsbConnectionState.Handshaking,
            is UsbConnectionState.WaitingForReenumeration,
            is UsbConnectionState.PermissionRequired,
            -> StatusCaution
            is UsbConnectionState.Error -> StatusCrimson
            is UsbConnectionState.Idle -> SignalAmber
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "status_accent",
    )

    val containerBg = when (state) {
        is UsbConnectionState.Connected -> StatusEmeraldContainer
        is UsbConnectionState.Handshaking,
        is UsbConnectionState.WaitingForReenumeration,
        is UsbConnectionState.PermissionRequired,
        -> StatusCautionContainer
        is UsbConnectionState.Error -> StatusCrimsonContainer
        is UsbConnectionState.Idle -> SignalAmberContainer
    }

    val title: String
    val detail: String
    val icon: ImageVector
    val isPulsing: Boolean

    when (state) {
        is UsbConnectionState.Idle -> {
            title = stringResource(R.string.status_idle)
            detail = stringResource(R.string.status_idle_detail)
            icon = Icons.Rounded.Usb
            isPulsing = false
        }

        is UsbConnectionState.PermissionRequired -> {
            title = stringResource(R.string.status_permission_required)
            detail = "Approve access prompt for ${state.device.productLabel} (${state.device.vidPidFormatted})."
            icon = Icons.Rounded.VerifiedUser
            isPulsing = true
        }

        is UsbConnectionState.Handshaking -> {
            title = stringResource(R.string.status_handshaking)
            detail = state.stage.label + (state.protocolVersion?.let { " • AOA v$it" } ?: "")
            icon = Icons.Rounded.Sync
            isPulsing = true
        }

        is UsbConnectionState.WaitingForReenumeration -> {
            title = stringResource(R.string.status_waiting_reenumeration)
            detail = stringResource(R.string.status_waiting_reenumeration_detail)
            icon = Icons.Rounded.Sync
            isPulsing = true
        }

        is UsbConnectionState.Connected -> {
            title = stringResource(R.string.status_connected)
            detail = "${state.device.productLabel} (${state.device.vidPidFormatted}) • Interface #${state.interfaceId}"
            icon = Icons.Rounded.CheckCircle
            isPulsing = false
        }

        is UsbConnectionState.Error -> {
            title = stringResource(R.string.status_error)
            detail = state.message
            icon = Icons.Rounded.ErrorOutline
            isPulsing = false
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "beacon_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("status_hero_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.38f)),
    ) {
        Column(
            modifier = Modifier
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.15f),
                            radius = size.maxDimension * 0.85f,
                        ),
                    )
                }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(containerBg)
                        .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(R.string.cd_status_icon),
                        tint = accentColor,
                        modifier = Modifier
                            .size(26.dp)
                            .alpha(if (isPulsing) pulseAlpha else 1f),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(
                    label = stringResource(
                        if (isUsbHostSupported) R.string.usb_host_supported
                        else R.string.usb_host_unsupported,
                    ),
                    color = if (isUsbHostSupported) StatusEmerald else StatusCrimson,
                    container = if (isUsbHostSupported) StatusEmeraldContainer else StatusCrimsonContainer,
                )
                if (state is UsbConnectionState.Connected && state.aoaProtocolVersion != null) {
                    StatusChip(
                        label = "AOA v${state.aoaProtocolVersion}",
                        color = SignalAmberOnContainer,
                        container = SignalAmberContainer,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state) {
                    is UsbConnectionState.Connected,
                    is UsbConnectionState.Handshaking,
                    is UsbConnectionState.WaitingForReenumeration,
                    is UsbConnectionState.PermissionRequired,
                    -> {
                        Button(
                            onClick = onDisconnectClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("disconnect_usb_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusCrimsonContainer,
                                contentColor = StatusCrimson,
                            ),
                            border = BorderStroke(1.dp, StatusCrimson.copy(alpha = 0.5f)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LinkOff,
                                contentDescription = stringResource(R.string.cd_disconnect_usb),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_disconnect),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    is UsbConnectionState.Error -> {
                        OutlinedButton(
                            onClick = onScanClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("scan_usb_button"),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = InkPrimary),
                        ) {
                            Text(stringResource(R.string.action_scan_usb))
                        }
                        if (state.device != null) {
                            Button(
                                onClick = { onRetryDevice(state.device.deviceId) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .testTag("retry_usb_button"),
                                shape = MaterialTheme.shapes.medium,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalAmber,
                                    contentColor = Color.Black,
                                ),
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }

                    is UsbConnectionState.Idle -> {
                        Button(
                            onClick = onScanClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("scan_usb_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalAmber,
                                contentColor = Color.Black,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_refresh_usb),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_scan_usb),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveEndpointsCard(
    state: UsbConnectionState.Connected,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_endpoints_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SettingsInputComponent,
                    contentDescription = null,
                    tint = StatusEmerald,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.section_endpoints),
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                EndpointTile(
                    title = stringResource(R.string.label_bulk_in),
                    endpoint = state.bulkIn,
                    modifier = Modifier.weight(1f),
                )
                EndpointTile(
                    title = stringResource(R.string.label_bulk_out),
                    endpoint = state.bulkOut,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${stringResource(R.string.label_interface)}: #${state.interfaceId} (class 0x${state.interfaceClass.toHex8()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSecondary,
                )
                Text(
                    text = "${stringResource(R.string.label_protocol)}: ${state.aoaProtocolVersion?.let { "AOA v$it" } ?: "Direct"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalAmber,
                )
            }

            Text(
                text = stringResource(R.string.label_endpoints_ready_note),
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
            )
        }
    }
}

@Composable
private fun EndpointTile(
    title: String,
    endpoint: EndpointDescriptor,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(CarbonElevated)
            .border(1.dp, HairlineBorder, MaterialTheme.shapes.medium)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = InkTertiary,
        )
        Text(
            text = endpoint.addressHex,
            style = MaterialTheme.typography.titleMedium,
            color = StatusEmerald,
        )
        Text(
            text = "${stringResource(R.string.label_max_packet)}: ${endpoint.maxPacketSize} B",
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
        )
    }
}

@Composable
fun HandshakeConfigCard(
    requestAudioModeEnabled: Boolean,
    onToggleAudioMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.option_aoa_audio_mode),
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.option_aoa_audio_mode_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            CoolwalkSwitch(
                checked = requestAudioModeEnabled,
                onCheckedChange = onToggleAudioMode,
                modifier = Modifier.testTag("toggle_aoa_audio_mode"),
            )
        }
    }
}

@Composable
fun AttachedDevicesSection(
    devices: List<UsbDeviceSnapshot>,
    activeConnectedId: Int?,
    onConnectClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.section_devices),
                style = MaterialTheme.typography.titleSmall,
                color = InkSecondary,
            )
            Text(
                text = "${devices.size}",
                style = MaterialTheme.typography.labelMedium,
                color = SignalAmber,
            )
        }

        if (devices.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = CarbonSurface,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cable,
                        contentDescription = stringResource(R.string.cd_usb_device_icon),
                        tint = InkTertiary,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.empty_devices_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary,
                    )
                    Text(
                        text = stringResource(R.string.empty_devices_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                    )
                }
            }
        } else {
            devices.forEach { device ->
                UsbDeviceCard(
                    device = device,
                    isActiveSession = device.deviceId == activeConnectedId,
                    onConnectClick = { onConnectClick(device.deviceId) },
                )
            }
        }
    }
}

@Composable
private fun UsbDeviceCard(
    device: UsbDeviceSnapshot,
    isActiveSession: Boolean,
    onConnectClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("usb_device_card_${device.deviceId}"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActiveSession) StatusEmerald.copy(alpha = 0.55f) else HairlineBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (device.isAoaMode) StatusEmeraldContainer else CarbonElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Usb,
                        contentDescription = stringResource(R.string.cd_usb_device_icon),
                        tint = if (device.isAoaMode) StatusEmerald else SignalAmber,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.productLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${device.vendorLabel} • ${device.vidPidFormatted} • ${device.interfaceCount} iface",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(
                    label = stringResource(
                        if (device.isAoaMode) R.string.badge_aoa_mode else R.string.badge_needs_switch,
                    ),
                    color = if (device.isAoaMode) StatusEmerald else SignalAmberOnContainer,
                    container = if (device.isAoaMode) StatusEmeraldContainer else SignalAmberContainer,
                )
                StatusChip(
                    label = stringResource(
                        if (device.hasPermission) R.string.badge_perm_ok else R.string.badge_perm_needed,
                    ),
                    color = if (device.hasPermission) StatusEmerald else StatusCaution,
                    container = if (device.hasPermission) StatusEmeraldContainer else StatusCautionContainer,
                )
            }

            if (!isActiveSession) {
                val buttonLabel = when {
                    !device.hasPermission -> stringResource(R.string.action_request_permission)
                    device.isAoaMode -> stringResource(R.string.action_open_endpoints)
                    else -> stringResource(R.string.action_connect_aoa)
                }
                Button(
                    onClick = onConnectClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("connect_device_button_${device.deviceId}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (device.isAoaMode) StatusEmerald else SignalAmber,
                        contentColor = Color.Black,
                    ),
                ) {
                    Text(
                        text = buttonLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
fun DiagnosticLogCard(
    entries: List<UsbEventLogEntry>,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.section_diagnostics),
                    style = MaterialTheme.typography.titleSmall,
                    color = InkSecondary,
                )
                IconButton(
                    onClick = onClearClick,
                    enabled = entries.isNotEmpty(),
                    modifier = Modifier.testTag("clear_log_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_clear_log),
                        tint = if (entries.isNotEmpty()) InkSecondary else InkTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))

            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_log_body),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkTertiary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach { entry ->
                        LogEntryRow(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntryRow(entry: UsbEventLogEntry) {
    val tagColor = when (entry.severity) {
        LogSeverity.INFO -> SignalAmber
        LogSeverity.SUCCESS -> StatusEmerald
        LogSeverity.WARN -> StatusCaution
        LogSeverity.ERROR -> StatusCrimson
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(CarbonElevated)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = entry.timestampLabel,
            style = MaterialTheme.typography.labelSmall,
            color = InkTertiary,
        )
        Text(
            text = entry.tag,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tagColor,
        )
        Text(
            text = entry.message,
            style = MaterialTheme.typography.labelSmall,
            color = InkPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatusChip(
    label: String,
    color: Color,
    container: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(container)
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}
