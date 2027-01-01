package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bluetooth.BtWirelessState
import com.example.bluetooth.PairedBluetoothDevice
import com.example.protocol.FramingSessionState
import com.example.ui.handshakeStageLabel
import com.example.ui.theme.TileIndigoBottom
import com.example.ui.theme.TileIndigoTop
import com.example.ui.theme.TileTealBottom
import com.example.ui.theme.TileTealTop
import com.example.wifi.HotspotServerState

/**
 * Car-friendly paired-phone picker and RFCOMM wireless trigger panel.
 */
@Composable
fun BluetoothConnectionPanel(
    hasPermission: Boolean,
    pairedDevices: List<PairedBluetoothDevice>,
    wirelessState: BtWirelessState,
    isHotspotActive: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshPaired: () -> Unit,
    onSelectDevice: (PairedBluetoothDevice) -> Unit,
    onCancelTrigger: () -> Unit,
    onOpenHotspot: () -> Unit,
    framingState: FramingSessionState = FramingSessionState.Idle,
    onRetryProjection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val isBusy = wirelessState is BtWirelessState.Connecting ||
        wirelessState is BtWirelessState.ExchangingWifi ||
        wirelessState is BtWirelessState.WaitingForPhone

    val statusText = when (wirelessState) {
        BtWirelessState.Idle -> if (isHotspotActive) {
            "Pick a paired phone to start wireless projection"
        } else {
            "Start Hotspot first, then pick your paired phone"
        }
        is BtWirelessState.Connecting -> "Connecting to ${wirelessState.deviceName}..."
        is BtWirelessState.ExchangingWifi -> "Sending Wi-Fi credentials to ${wirelessState.deviceName}..."
        is BtWirelessState.WaitingForPhone -> if (framingState !is FramingSessionState.Idle) {
            handshakeStageLabel(framingState)
        } else {
            "Waiting for ${wirelessState.deviceName} on port 5277..."
        }
        is BtWirelessState.Error -> wirelessState.message
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outline),
        modifier = modifier
            .fillMaxSize()
            .testTag("bluetooth_connection_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.verticalGradient(listOf(TileIndigoTop, TileIndigoBottom))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = "Bluetooth wireless",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Bluetooth Wireless",
                    style = MaterialTheme.typography.headlineSmall,
                    color = cs.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (wirelessState is BtWirelessState.Error) cs.error else cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isBusy && framingState !is FramingSessionState.Error) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp,
                    color = cs.primary,
                )
            }

            if (framingState is FramingSessionState.Error) {
                OutlinedButton(
                    onClick = onRetryProjection,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("bluetooth_retry_session_button"),
                ) {
                    Text("Retry Handshake")
                }
            }

            if (!hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("bluetooth_grant_permission_button"),
                ) {
                    Text("Allow Bluetooth")
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isHotspotActive) {
                        Button(
                            onClick = onOpenHotspot,
                            colors = ButtonDefaults.buttonColors(containerColor = TileTealBottom),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bluetooth_open_hotspot_button"),
                        ) {
                            Text("Start Hotspot", color = Color.White)
                        }
                    }
                    if (isBusy) {
                        OutlinedButton(
                            onClick = onCancelTrigger,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bluetooth_cancel_button"),
                        ) {
                            Text("Cancel")
                        }
                    } else {
                        IconButton(
                            onClick = onRefreshPaired,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("bluetooth_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh paired phones",
                                tint = cs.onSurface,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Paired Phones",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                    )
                    if (pairedDevices.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No paired phones found. Pair your phone in Android Bluetooth settings first.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        pairedDevices.forEach { device ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceVariant,
                                border = BorderStroke(1.dp, cs.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isBusy) { onSelectDevice(device) }
                                    .testTag("bt_paired_device_${device.address}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(cs.primary.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhoneAndroid,
                                            contentDescription = null,
                                            tint = cs.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = device.address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                    Text(
                                        text = "Connect",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = cs.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Car-friendly Local-Only Hotspot + TCP port 5277 server control panel.
 */
@Composable
fun HotspotConnectionPanel(
    hasPermission: Boolean,
    hotspotState: HotspotServerState,
    onRequestPermission: () -> Unit,
    onStartHotspot: () -> Unit,
    onStopHotspot: () -> Unit,
    onOpenSystemHotspotSettings: () -> Unit,
    onStartListenerOnly: () -> Unit,
    onOpenBluetooth: () -> Unit,
    framingState: FramingSessionState = FramingSessionState.Idle,
    onRetryProjection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme

    val headline = when (hotspotState) {
        HotspotServerState.Idle -> "Hotspot Server Ready"
        HotspotServerState.Starting -> "Starting Hotspot..."
        is HotspotServerState.Listening -> "Listening on Port ${hotspotState.credentials.port}"
        is HotspotServerState.ClientConnected -> if (framingState is FramingSessionState.Error) {
            "Session Error"
        } else {
            "Phone Connected"
        }
        is HotspotServerState.Error -> "Hotspot Unavailable"
    }

    val statusText = when (hotspotState) {
        HotspotServerState.Idle -> "Create a local hotspot or listen on port 5277 over existing Wi-Fi"
        HotspotServerState.Starting -> "Configuring Local-Only Hotspot and TCP server..."
        is HotspotServerState.Listening -> "Connect phone to the network below or trigger via Bluetooth"
        is HotspotServerState.ClientConnected -> if (framingState !is FramingSessionState.Idle) {
            "${hotspotState.remoteIp}: ${handshakeStageLabel(framingState)}"
        } else {
            "Connected from ${hotspotState.remoteIp}"
        }
        is HotspotServerState.Error -> hotspotState.message
    }

    val credentials = when (hotspotState) {
        is HotspotServerState.Listening -> hotspotState.credentials
        is HotspotServerState.ClientConnected -> hotspotState.credentials
        else -> null
    }
    val isRunning = hotspotState is HotspotServerState.Starting ||
        hotspotState is HotspotServerState.Listening ||
        hotspotState is HotspotServerState.ClientConnected ||
        (hotspotState is HotspotServerState.Error && hotspotState.tcpListenerActive)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outline),
        modifier = modifier
            .fillMaxSize()
            .testTag("hotspot_connection_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.verticalGradient(listOf(TileTealTop, TileTealBottom))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = "Hotspot server",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    color = cs.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hotspotState is HotspotServerState.Error) cs.error else cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (hotspotState is HotspotServerState.Starting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp,
                    color = cs.primary,
                )
            }

            if (credentials != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceVariant,
                    border = BorderStroke(1.dp, cs.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CredentialRow(label = "Network (SSID)", value = credentials.ssid)
                        if (credentials.passphrase.isNotBlank()) {
                            CredentialRow(label = "Password", value = credentials.passphrase)
                        }
                        CredentialRow(label = "Server", value = "${credentials.hostIp}:${credentials.port}")
                    }
                }
            }

            if (!hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("hotspot_grant_permission_button"),
                ) {
                    Text("Allow Hotspot Access")
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isRunning) {
                        OutlinedButton(
                            onClick = onStopHotspot,
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("hotspot_stop_button"),
                        ) {
                            Text("Stop Hotspot")
                        }
                        Button(
                            onClick = onOpenBluetooth,
                            colors = ButtonDefaults.buttonColors(containerColor = TileIndigoBottom),
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("hotspot_open_bluetooth_button"),
                        ) {
                            Text("Open Bluetooth", color = Color.White)
                        }
                    } else {
                        Button(
                            onClick = onStartHotspot,
                            colors = ButtonDefaults.buttonColors(containerColor = TileTealBottom),
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("hotspot_start_button"),
                        ) {
                            Text("Start Hotspot", color = Color.White)
                        }
                    }
                }

                if (hotspotState is HotspotServerState.ClientConnected && framingState is FramingSessionState.Error) {
                    Button(
                        onClick = onRetryProjection,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hotspot_retry_session_button"),
                    ) {
                        Text("Retry Handshake")
                    }
                }

                val listenerActive = hotspotState is HotspotServerState.Listening ||
                    hotspotState is HotspotServerState.ClientConnected ||
                    (hotspotState is HotspotServerState.Error && hotspotState.tcpListenerActive)
                if (!listenerActive) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onOpenSystemHotspotSettings,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hotspot_system_settings_button"),
                        ) {
                            Text("Hotspot Settings")
                        }
                        OutlinedButton(
                            onClick = onStartListenerOnly,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hotspot_listen_only_button"),
                        ) {
                            Text("Listen Port 5277")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
