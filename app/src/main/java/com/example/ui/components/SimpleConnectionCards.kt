package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.SimpleConnectionPhase
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoolwalkSwitchOnThumb
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.StatusCaution
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonContainer
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldContainer
import com.example.ui.theme.TileBlueBottom
import com.example.ui.theme.TileBlueTop
import com.example.ui.theme.TileOrangeBottom
import com.example.ui.theme.TileOrangeTop
import com.example.ui.theme.TilePurpleBottom
import com.example.ui.theme.TilePurpleTop
import com.example.wifi.DiscoveredHeadunitServer

/**
 * Calm, single-purpose car screen card for Wi-Fi and USB auto-connect flows.
 * Displays one clear status headline, one short supporting line, an animated search ring
 * when scanning, optional server switch pills if multiple Wi-Fi servers exist, and large
 * car-friendly Retry / Disconnect / Cancel pill buttons.
 */
@Composable
fun SimpleConnectionStatusCard(
    icon: ImageVector,
    gradientTop: Color,
    gradientBottom: Color,
    phase: SimpleConnectionPhase,
    headline: String,
    statusText: String,
    primaryActionLabel: String? = null,
    primaryActionTag: String = "simple_primary_action",
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    secondaryActionTag: String = "simple_secondary_action",
    onSecondaryAction: (() -> Unit)? = null,
    discoveredServers: List<DiscoveredHeadunitServer> = emptyList(),
    onSelectServer: ((DiscoveredHeadunitServer) -> Unit)? = null,
    cardTestTag: String = "simple_connection_card",
    modifier: Modifier = Modifier,
) {
    val accent by animateColorAsState(
        targetValue = when (phase) {
            SimpleConnectionPhase.CONNECTED -> StatusEmerald
            SimpleConnectionPhase.SEARCHING,
            SimpleConnectionPhase.CONNECTING,
            -> StatusCaution
            SimpleConnectionPhase.ERROR -> StatusCrimson
            SimpleConnectionPhase.IDLE -> SignalAmber
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "conn_accent",
    )

    val isActivePulse = phase == SimpleConnectionPhase.SEARCHING ||
        phase == SimpleConnectionPhase.CONNECTING

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(24.dp),
        color = CarbonSurface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Status emblem with gentle pulsing ring while searching/connecting
                PulsingStatusEmblem(
                    icon = when (phase) {
                        SimpleConnectionPhase.CONNECTED -> Icons.Rounded.CheckCircle
                        SimpleConnectionPhase.ERROR -> Icons.Rounded.ErrorOutline
                        else -> icon
                    },
                    gradientTop = when (phase) {
                        SimpleConnectionPhase.CONNECTED -> StatusEmerald
                        SimpleConnectionPhase.ERROR -> StatusCrimson
                        else -> gradientTop
                    },
                    gradientBottom = when (phase) {
                        SimpleConnectionPhase.CONNECTED -> StatusEmeraldContainer
                        SimpleConnectionPhase.ERROR -> StatusCrimsonContainer
                        else -> gradientBottom
                    },
                    ringColor = accent,
                    pulsing = isActivePulse,
                )

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 26.sp,
                    ),
                    color = InkPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    color = if (phase == SimpleConnectionPhase.ERROR) StatusCrimson else InkSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                // Optional clean switch list ONLY when multiple Wi-Fi servers are discovered
                if (discoveredServers.size > 1 && onSelectServer != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        discoveredServers.take(3).forEach { server ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(CarbonElevated)
                                    .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
                                    .clickable { onSelectServer(server) }
                                    .padding(horizontal = 18.dp, vertical = 12.dp)
                                    .testTag("wifi_server_option_${server.port}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = server.serviceName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "Connect",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SignalAmber,
                                )
                            }
                        }
                    }
                }

                // Action buttons (large 54dp car-friendly pills)
                if (primaryActionLabel != null || secondaryActionLabel != null) {
                    Spacer(modifier = Modifier.height(28.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (primaryActionLabel != null && onPrimaryAction != null) {
                            val isErrorOrRetry = phase == SimpleConnectionPhase.ERROR ||
                                phase == SimpleConnectionPhase.IDLE
                            Button(
                                onClick = onPrimaryAction,
                                modifier = Modifier
                                    .height(54.dp)
                                    .widthIn(min = 160.dp)
                                    .testTag(primaryActionTag),
                                shape = RoundedCornerShape(27.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isErrorOrRetry) SignalAmber else StatusCrimsonContainer,
                                    contentColor = if (isErrorOrRetry) CoolwalkSwitchOnThumb else StatusCrimson,
                                ),
                            ) {
                                Icon(
                                    imageVector = when {
                                        phase == SimpleConnectionPhase.CONNECTED -> Icons.Rounded.LinkOff
                                        isActivePulse -> Icons.Rounded.Close
                                        else -> Icons.Rounded.Refresh
                                    },
                                    contentDescription = primaryActionLabel,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = primaryActionLabel,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                    maxLines = 1,
                                )
                            }
                        }

                        if (secondaryActionLabel != null && onSecondaryAction != null) {
                            OutlinedButton(
                                onClick = onSecondaryAction,
                                modifier = Modifier
                                    .height(54.dp)
                                    .widthIn(min = 140.dp)
                                    .testTag(secondaryActionTag),
                                shape = RoundedCornerShape(27.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                            ) {
                                Text(
                                    text = secondaryActionLabel,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                    color = InkPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Calm Projection waiting / error card shown when Android Auto is not yet streaming or
 * when the video decoder needs a retry. Gives one-tap Wi-Fi / USB / Retry actions.
 */
@Composable
fun SimpleProjectionStandbyCard(
    phase: SimpleConnectionPhase,
    headline: String,
    statusText: String,
    showConnectButtons: Boolean,
    showFullscreenButton: Boolean,
    onConnectWifi: () -> Unit,
    onConnectUsb: () -> Unit,
    onRetry: () -> Unit,
    onEnterFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("simple_projection_standby"),
        shape = RoundedCornerShape(24.dp),
        color = CarbonSurface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PulsingStatusEmblem(
                    icon = when (phase) {
                        SimpleConnectionPhase.ERROR -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.CastConnected
                    },
                    gradientTop = if (phase == SimpleConnectionPhase.ERROR) StatusCrimson else TileBlueTop,
                    gradientBottom = if (phase == SimpleConnectionPhase.ERROR) StatusCrimsonContainer else TileBlueBottom,
                    ringColor = when (phase) {
                        SimpleConnectionPhase.ERROR -> StatusCrimson
                        SimpleConnectionPhase.CONNECTED -> StatusEmerald
                        SimpleConnectionPhase.CONNECTING,
                        SimpleConnectionPhase.SEARCHING,
                        -> StatusCaution
                        SimpleConnectionPhase.IDLE -> TileBlueTop
                    },
                    pulsing = phase == SimpleConnectionPhase.CONNECTING ||
                        phase == SimpleConnectionPhase.SEARCHING,
                )

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 26.sp,
                    ),
                    color = InkPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    color = if (phase == SimpleConnectionPhase.ERROR) StatusCrimson else InkSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(28.dp))

                when {
                    phase == SimpleConnectionPhase.ERROR -> {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .height(54.dp)
                                .widthIn(min = 170.dp)
                                .testTag("projection_retry_button"),
                            shape = RoundedCornerShape(27.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalAmber,
                                contentColor = CoolwalkSwitchOnThumb,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry",
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                            )
                        }
                    }

                    showConnectButtons -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QuickConnectPill(
                                label = "Wi-Fi",
                                icon = Icons.Rounded.Wifi,
                                topColor = TilePurpleTop,
                                bottomColor = TilePurpleBottom,
                                onClick = onConnectWifi,
                                tag = "projection_connect_wifi",
                            )
                            QuickConnectPill(
                                label = "USB",
                                icon = Icons.Rounded.Usb,
                                topColor = TileOrangeTop,
                                bottomColor = TileOrangeBottom,
                                onClick = onConnectUsb,
                                tag = "projection_connect_usb",
                            )
                        }
                    }

                    showFullscreenButton -> {
                        Button(
                            onClick = onEnterFullscreen,
                            modifier = Modifier
                                .height(54.dp)
                                .widthIn(min = 190.dp)
                                .testTag("projection_fullscreen_open"),
                            shape = RoundedCornerShape(27.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalAmber,
                                contentColor = CoolwalkSwitchOnThumb,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Open fullscreen",
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Fullscreen",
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
private fun QuickConnectPill(
    label: String,
    icon: ImageVector,
    topColor: Color,
    bottomColor: Color,
    onClick: () -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .height(54.dp)
            .widthIn(min = 148.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
            ),
            color = Color.White,
        )
    }
}

@Composable
private fun PulsingStatusEmblem(
    icon: ImageVector,
    gradientTop: Color,
    gradientBottom: Color,
    ringColor: Color,
    pulsing: Boolean,
) {
    val transition = rememberInfiniteTransition(label = "search_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulsing) 1.42f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_scale",
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = if (pulsing) 0.45f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    Box(
        modifier = Modifier.size(116.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (pulsing) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .scale(pulseScale)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(ringColor),
            )
        }
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(gradientTop, gradientBottom)))
                .border(1.5.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}
