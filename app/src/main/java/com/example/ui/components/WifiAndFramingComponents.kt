package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.protocol.AapChannelId
import com.example.protocol.ChannelTelemetry
import com.example.protocol.FramingSessionState
import com.example.protocol.tls.TlsCertificateInfo
import com.example.ui.ConnectionMode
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
import com.example.wifi.DiscoveredHeadunitServer
import com.example.wifi.TcpConnectionState

@Composable
fun ConnectionModeSelector(
    selectedMode: ConnectionMode,
    onSelectMode: (ConnectionMode) -> Unit,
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
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ModeSegment(
                label = stringResource(R.string.mode_usb),
                icon = Icons.Rounded.Usb,
                selected = selectedMode == ConnectionMode.USB_AOA,
                onClick = { onSelectMode(ConnectionMode.USB_AOA) },
                tag = "mode_tab_usb",
                modifier = Modifier.weight(1f),
            )
            ModeSegment(
                label = stringResource(R.string.mode_wifi),
                icon = Icons.Rounded.Wifi,
                selected = selectedMode == ConnectionMode.WIFI_TCP,
                onClick = { onSelectMode(ConnectionMode.WIFI_TCP) },
                tag = "mode_tab_wifi",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) SignalAmber else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "mode_bg",
    )
    val content by animateColorAsState(
        targetValue = if (selected) Color.Black else InkSecondary,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "mode_fg",
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .clickable(onClick = onClick)
            .testTag(tag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WifiServerCard(
    hostInput: String,
    portInput: String,
    inputError: String?,
    tcpState: TcpConnectionState,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when (tcpState) {
        is TcpConnectionState.Connected -> StatusEmerald
        is TcpConnectionState.Connecting -> StatusCaution
        is TcpConnectionState.Error -> StatusCrimson
        is TcpConnectionState.Idle -> SignalAmber
    }

    val statusTitle = when (tcpState) {
        is TcpConnectionState.Idle -> stringResource(R.string.wifi_status_idle)
        is TcpConnectionState.Connecting -> "${stringResource(R.string.wifi_status_connecting)} (${tcpState.host}:${tcpState.port})"
        is TcpConnectionState.Connected -> stringResource(R.string.wifi_status_connected)
        is TcpConnectionState.Error -> stringResource(R.string.wifi_status_error)
    }

    val statusDetail = when (tcpState) {
        is TcpConnectionState.Idle -> stringResource(R.string.wifi_status_idle_detail)
        is TcpConnectionState.Connecting -> "Opening TCP_NODELAY socket..."
        is TcpConnectionState.Connected -> "${tcpState.host}:${tcpState.port} • local ${tcpState.localAddress}"
        is TcpConnectionState.Error -> tcpState.message
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("wifi_server_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when (tcpState) {
                                is TcpConnectionState.Connected -> StatusEmeraldContainer
                                is TcpConnectionState.Connecting -> StatusCautionContainer
                                is TcpConnectionState.Error -> StatusCrimsonContainer
                                is TcpConnectionState.Idle -> SignalAmberContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (tcpState) {
                            is TcpConnectionState.Connected -> Icons.Rounded.CheckCircle
                            is TcpConnectionState.Error -> Icons.Rounded.ErrorOutline
                            else -> Icons.Rounded.Wifi
                        },
                        contentDescription = stringResource(R.string.cd_wifi_icon),
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = onHostChange,
                    label = { Text(stringResource(R.string.hint_server_ip)) },
                    singleLine = true,
                    enabled = tcpState !is TcpConnectionState.Connected &&
                        tcpState !is TcpConnectionState.Connecting,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wifi_host_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SignalAmber,
                        unfocusedBorderColor = HairlineBorder,
                        focusedLabelColor = SignalAmber,
                        unfocusedLabelColor = InkSecondary,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary,
                        cursorColor = SignalAmber,
                    ),
                )
                OutlinedTextField(
                    value = portInput,
                    onValueChange = onPortChange,
                    label = { Text(stringResource(R.string.hint_server_port)) },
                    singleLine = true,
                    enabled = tcpState !is TcpConnectionState.Connected &&
                        tcpState !is TcpConnectionState.Connecting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(96.dp)
                        .testTag("wifi_port_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SignalAmber,
                        unfocusedBorderColor = HairlineBorder,
                        focusedLabelColor = SignalAmber,
                        unfocusedLabelColor = InkSecondary,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary,
                        cursorColor = SignalAmber,
                    ),
                )
            }

            if (inputError != null) {
                Text(
                    text = inputError,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusCrimson,
                )
            }

            if (tcpState is TcpConnectionState.Connected || tcpState is TcpConnectionState.Connecting) {
                Button(
                    onClick = onDisconnectClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("wifi_disconnect_button"),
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
                    Text(stringResource(R.string.action_disconnect))
                }
            } else {
                Button(
                    onClick = onConnectClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("wifi_connect_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalAmber,
                        contentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_connect_wifi))
                }
            }
        }
    }
}

@Composable
fun MdnsDiscoveryCard(
    isScanning: Boolean,
    servers: List<DiscoveredHeadunitServer>,
    onToggleScan: () -> Unit,
    onSelectServer: (DiscoveredHeadunitServer) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = if (isScanning) StatusEmerald else SignalAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.section_mdns_servers),
                        style = MaterialTheme.typography.titleSmall,
                        color = InkSecondary,
                    )
                }

                OutlinedButton(
                    onClick = onToggleScan,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("mdns_toggle_button"),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, if (isScanning) StatusCaution else SignalAmber),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isScanning) R.string.action_stop_discovery
                            else R.string.action_start_discovery,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isScanning) StatusCaution else SignalAmber,
                    )
                }
            }

            if (servers.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_mdns_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkTertiary,
                )
            } else {
                servers.forEach { server ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(CarbonElevated)
                            .border(1.dp, HairlineBorder, MaterialTheme.shapes.medium)
                            .clickable { onSelectServer(server) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("mdns_server_${server.port}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = server.serviceName,
                                style = MaterialTheme.typography.titleMedium,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${server.host}:${server.port} • ${server.serviceType}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_connect_wifi),
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalAmber,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TlsKeystoreCard(
    certInfo: TlsCertificateInfo?,
    isGenerating: Boolean,
    onRegenerateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tls_keystore_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.section_tls_keystore),
                        style = MaterialTheme.typography.titleSmall,
                        color = InkSecondary,
                    )
                }

                if (certInfo != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StatusEmeraldContainer)
                            .border(1.dp, StatusEmerald.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_tls_ready),
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald,
                        )
                    }
                }
            }

            if (isGenerating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    CircularProgressIndicator(
                        color = SignalAmber,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Generating RSA-2048 X.509 v3 certificate...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                    )
                }
            } else if (certInfo != null) {
                CertMetaRow(stringResource(R.string.label_cert_subject), certInfo.subjectDn)
                CertMetaRow(stringResource(R.string.label_cert_algorithm), certInfo.algorithmLabel)
                CertMetaRow(
                    stringResource(R.string.label_cert_validity),
                    "${certInfo.validFromLabel} → ${certInfo.validUntilLabel}",
                )
                CertMetaRow(
                    stringResource(R.string.label_cert_fingerprint),
                    certInfo.sha256Fingerprint.take(35) + "…",
                )
            }

            OutlinedButton(
                onClick = onRegenerateClick,
                enabled = !isGenerating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("regenerate_cert_button"),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Autorenew,
                    contentDescription = stringResource(R.string.cd_regenerate_cert),
                    tint = SignalAmber,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_regenerate_cert),
                    color = InkPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun CertMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkTertiary,
            modifier = Modifier.width(84.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun FramingSessionCard(
    framingState: FramingSessionState,
    transportAvailable: Boolean,
    channelStats: Map<Int, ChannelTelemetry>,
    onStartFraming: () -> Unit,
    onSendPing: () -> Unit,
    onStopFraming: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when (framingState) {
        is FramingSessionState.Active -> StatusEmerald
        is FramingSessionState.NegotiatingVersion,
        is FramingSessionState.TlsHandshake,
        -> StatusCaution
        is FramingSessionState.Error -> StatusCrimson
        else -> SignalAmber
    }

    val stateSummary = when (framingState) {
        is FramingSessionState.Idle,
        is FramingSessionState.Closed,
        -> if (transportAvailable) {
            stringResource(R.string.framing_ready_hint)
        } else {
            stringResource(R.string.framing_no_transport)
        }

        is FramingSessionState.NegotiatingVersion ->
            "Negotiating VERSION_REQ (0x0001) over ${framingState.transportName}..."

        is FramingSessionState.TlsHandshake ->
            "Running TLS 1.2 handshake (0x0003) • AAP v${framingState.protocolVersion}"

        is FramingSessionState.Active ->
            "${framingState.tlsProtocol} • ${framingState.cipherSuite}"

        is FramingSessionState.Error -> framingState.message
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("framing_session_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (framingState is FramingSessionState.Active) {
                            Icons.Rounded.Lock
                        } else {
                            Icons.Rounded.Hub
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.section_framing_layer),
                        style = MaterialTheme.typography.titleSmall,
                        color = InkSecondary,
                    )
                }

                if (framingState is FramingSessionState.Active) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StatusEmeraldContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_tls_encrypted),
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald,
                        )
                    }
                }
            }

            Text(
                text = stateSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = InkPrimary,
            )

            if (channelStats.isNotEmpty()) {
                HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    channelStats.values.sortedBy { it.channelId }.forEach { stat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(CarbonElevated)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "CH${stat.channelId} ${AapChannelId.displayName(stat.channelId)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SignalAmberOnContainer,
                            )
                            Text(
                                text = "TX ${stat.txFrames} (${stat.txBytes}B) • RX ${stat.rxFrames} (${stat.rxBytes}B)",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
                            )
                        }
                    }
                }
            }

            val isRunning = framingState is FramingSessionState.NegotiatingVersion ||
                framingState is FramingSessionState.TlsHandshake ||
                framingState is FramingSessionState.Active

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isRunning) {
                    OutlinedButton(
                        onClick = onSendPing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("framing_ping_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_send_ping), color = SignalAmber)
                    }
                    Button(
                        onClick = onStopFraming,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("framing_stop_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CarbonHigh,
                            contentColor = StatusCrimson,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_stop_framing))
                    }
                } else {
                    Button(
                        onClick = onStartFraming,
                        enabled = transportAvailable,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("framing_start_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalAmber,
                            contentColor = Color.Black,
                            disabledContainerColor = CarbonHigh,
                            disabledContentColor = InkTertiary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_start_framing))
                    }
                }
            }
        }
    }
}
