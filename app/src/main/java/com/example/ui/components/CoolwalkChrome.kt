package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.CockpitTab
import com.example.ui.theme.CoolwalkSwitchOffBorder
import com.example.ui.theme.CoolwalkSwitchOffTrack
import com.example.ui.theme.CoolwalkSwitchOnThumb
import com.example.ui.theme.CoolwalkSwitchOnTrack
import com.example.ui.theme.HurBgEdge
import com.example.ui.theme.HurBgGlow
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.OledBlack
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TileBlueBottom
import com.example.ui.theme.TileBlueTop
import com.example.ui.theme.TileExitBg
import com.example.ui.theme.TileOrangeBottom
import com.example.ui.theme.TileOrangeTop
import com.example.ui.theme.TilePurpleBottom
import com.example.ui.theme.TilePurpleTop
import com.example.ui.theme.TileSlateBottom
import com.example.ui.theme.TileSlateTop
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Styled switch matching the Android Auto Coolwalk Settings screenshot (Image 2):
 * pale ice-blue track with deep navy thumb when enabled, muted charcoal with outlined white thumb when off.
 */
@Composable
fun CoolwalkSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = CoolwalkSwitchOnThumb,
            checkedTrackColor = CoolwalkSwitchOnTrack,
            checkedBorderColor = CoolwalkSwitchOnTrack,
            uncheckedThumbColor = InkPrimary,
            uncheckedTrackColor = CoolwalkSwitchOffTrack,
            uncheckedBorderColor = CoolwalkSwitchOffBorder,
        ),
    )
}

/**
 * Full-screen Headunit Reloaded style launcher (Image 4):
 * midnight-blue radial glow behind four glossy gradient squircle tiles + subtle Exit button.
 */
@Composable
fun HurLauncherHomeScreen(
    isUsbConnected: Boolean,
    isWifiConnected: Boolean,
    isDecodingVideo: Boolean,
    onOpenProjection: () -> Unit,
    onOpenUsb: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = HurBgEdge)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(HurBgGlow, HurBgEdge),
                        center = Offset(size.width * 0.5f, size.height * 0.52f),
                        radius = size.maxDimension * 0.58f,
                    ),
                )
            },
    ) {
        val isWide = maxWidth >= 600.dp
        val tileSize = if (isWide) 128.dp else 112.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isWide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LauncherSquircleTile(
                        label = "Projection",
                        icon = Icons.Rounded.Navigation,
                        topColor = TileBlueTop,
                        bottomColor = TileBlueBottom,
                        size = tileSize,
                        showActiveDot = isDecodingVideo,
                        onClick = onOpenProjection,
                        tag = "launcher_tile_projection",
                    )
                    LauncherSquircleTile(
                        label = "USB",
                        icon = Icons.Rounded.Usb,
                        topColor = TileOrangeTop,
                        bottomColor = TileOrangeBottom,
                        size = tileSize,
                        showActiveDot = isUsbConnected,
                        onClick = onOpenUsb,
                        tag = "launcher_tile_usb",
                    )
                    LauncherSquircleTile(
                        label = "WiFi",
                        icon = Icons.Rounded.Wifi,
                        topColor = TilePurpleTop,
                        bottomColor = TilePurpleBottom,
                        size = tileSize,
                        showActiveDot = isWifiConnected,
                        onClick = onOpenWifi,
                        tag = "launcher_tile_wifi",
                    )
                    LauncherSquircleTile(
                        label = "Settings",
                        icon = Icons.Rounded.Settings,
                        topColor = TileSlateTop,
                        bottomColor = TileSlateBottom,
                        size = tileSize,
                        showActiveDot = false,
                        onClick = onOpenSettings,
                        tag = "launcher_tile_settings",
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        LauncherSquircleTile(
                            label = "Projection",
                            icon = Icons.Rounded.Navigation,
                            topColor = TileBlueTop,
                            bottomColor = TileBlueBottom,
                            size = tileSize,
                            showActiveDot = isDecodingVideo,
                            onClick = onOpenProjection,
                            tag = "launcher_tile_projection",
                        )
                        LauncherSquircleTile(
                            label = "USB",
                            icon = Icons.Rounded.Usb,
                            topColor = TileOrangeTop,
                            bottomColor = TileOrangeBottom,
                            size = tileSize,
                            showActiveDot = isUsbConnected,
                            onClick = onOpenUsb,
                            tag = "launcher_tile_usb",
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        LauncherSquircleTile(
                            label = "WiFi",
                            icon = Icons.Rounded.Wifi,
                            topColor = TilePurpleTop,
                            bottomColor = TilePurpleBottom,
                            size = tileSize,
                            showActiveDot = isWifiConnected,
                            onClick = onOpenWifi,
                            tag = "launcher_tile_wifi",
                        )
                        LauncherSquircleTile(
                            label = "Settings",
                            icon = Icons.Rounded.Settings,
                            topColor = TileSlateTop,
                            bottomColor = TileSlateBottom,
                            size = tileSize,
                            showActiveDot = false,
                            onClick = onOpenSettings,
                            tag = "launcher_tile_settings",
                        )
                    }
                }
            }
        }

        // Bottom-right Exit pill (matches Image 4)
        Surface(
            onClick = onExitApp,
            shape = RoundedCornerShape(8.dp),
            color = TileExitBg.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .height(48.dp)
                .width(96.dp)
                .testTag("launcher_exit_button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Exit",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = InkPrimary,
                )
            }
        }
    }
}

@Composable
private fun LauncherSquircleTile(
    label: String,
    icon: ImageVector,
    topColor: Color,
    bottomColor: Color,
    size: Dp,
    showActiveDot: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "tile_scale",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .testTag(tag),
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    brush = Brush.verticalGradient(colors = listOf(topColor, bottomColor)),
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(28.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(size * 0.48f),
            )
            if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(StatusEmerald)
                        .border(2.dp, Color.Black.copy(alpha = 0.45f), CircleShape),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
            ),
            color = InkPrimary.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Android Auto Coolwalk Left Vertical Rail (Images 1, 2, 3):
 * Real-time clock + status icons at top, 4 colored circular shortcut buttons centered,
 * and 2x2 launcher grid button at bottom.
 */
@Composable
fun CoolwalkLeftRail(
    selectedTab: CockpitTab,
    isTransportConnected: Boolean,
    isSessionActive: Boolean,
    batteryPercent: Int?,
    isCharging: Boolean,
    onSelectTab: (CockpitTab) -> Unit,
    onTriggerVoiceAssistant: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeLabel by produceState(initialValue = currentTimeLabel()) {
        while (true) {
            value = currentTimeLabel()
            delay(1_000L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(72.dp)
            .background(OledBlack)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top status cluster (signal, real battery state, live clock — matching Images 1–3)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SignalCellular4Bar,
                    contentDescription = if (isTransportConnected) "Transport connected" else "Transport disconnected",
                    tint = if (isTransportConnected) StatusEmerald else InkPrimary.copy(alpha = 0.55f),
                    modifier = Modifier.size(14.dp),
                )
                Icon(
                    imageVector = if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    contentDescription = batteryPercent?.let { "Battery $it percent" } ?: "Battery status",
                    tint = InkPrimary,
                    modifier = Modifier.size(14.dp),
                )
                if (batteryPercent != null) {
                    Text(
                        text = "$batteryPercent%",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkPrimary.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                ),
                color = InkPrimary,
                maxLines = 1,
            )
        }

        // Center circular app shortcut buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RailCircleShortcut(
                icon = Icons.Rounded.Navigation,
                contentDescription = "Projection",
                gradientTop = TileBlueTop,
                gradientBottom = TileBlueBottom,
                selected = selectedTab == CockpitTab.PROJECTION,
                onClick = { onSelectTab(CockpitTab.PROJECTION) },
                tag = "rail_projection",
            )
            RailCircleShortcut(
                icon = Icons.Rounded.Usb,
                contentDescription = "USB AOA",
                gradientTop = TileOrangeTop,
                gradientBottom = TileOrangeBottom,
                selected = selectedTab == CockpitTab.USB,
                onClick = { onSelectTab(CockpitTab.USB) },
                tag = "rail_usb",
            )
            RailCircleShortcut(
                icon = Icons.Rounded.Wifi,
                contentDescription = "Wi-Fi Server",
                gradientTop = TilePurpleTop,
                gradientBottom = TilePurpleBottom,
                selected = selectedTab == CockpitTab.WIFI,
                onClick = { onSelectTab(CockpitTab.WIFI) },
                tag = "rail_wifi",
            )
            RailCircleShortcut(
                icon = Icons.Rounded.Settings,
                contentDescription = "Settings",
                gradientTop = TileSlateTop,
                gradientBottom = TileSlateBottom,
                selected = selectedTab == CockpitTab.SETTINGS,
                onClick = { onSelectTab(CockpitTab.SETTINGS) },
                tag = "rail_settings",
            )
        }

        // Bottom Voice Assistant Mic + 2x2 Launcher grid (matches Images 1–3)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = onTriggerVoiceAssistant,
                enabled = isSessionActive,
                modifier = Modifier.testTag("rail_voice_assistant"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = if (isSessionActive) "Voice Assistant" else "Voice Assistant (connect first)",
                    tint = if (isSessionActive) InkPrimary else InkPrimary.copy(alpha = 0.35f),
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(
                onClick = onGoHome,
                modifier = Modifier.testTag("rail_home_launcher"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Apps,
                    contentDescription = "Open Launcher",
                    tint = InkPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/**
 * Compact horizontal bottom dock used on narrow portrait handheld screens.
 */
@Composable
fun CoolwalkBottomBar(
    selectedTab: CockpitTab,
    onSelectTab: (CockpitTab) -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(OledBlack)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onGoHome,
            modifier = Modifier.testTag("bottom_home_launcher"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = "Open Launcher",
                tint = InkPrimary,
                modifier = Modifier.size(26.dp),
            )
        }
        RailCircleShortcut(
            icon = Icons.Rounded.Navigation,
            contentDescription = "Projection",
            gradientTop = TileBlueTop,
            gradientBottom = TileBlueBottom,
            selected = selectedTab == CockpitTab.PROJECTION,
            onClick = { onSelectTab(CockpitTab.PROJECTION) },
            tag = "bottom_projection",
        )
        RailCircleShortcut(
            icon = Icons.Rounded.Usb,
            contentDescription = "USB AOA",
            gradientTop = TileOrangeTop,
            gradientBottom = TileOrangeBottom,
            selected = selectedTab == CockpitTab.USB,
            onClick = { onSelectTab(CockpitTab.USB) },
            tag = "bottom_usb",
        )
        RailCircleShortcut(
            icon = Icons.Rounded.Wifi,
            contentDescription = "Wi-Fi Server",
            gradientTop = TilePurpleTop,
            gradientBottom = TilePurpleBottom,
            selected = selectedTab == CockpitTab.WIFI,
            onClick = { onSelectTab(CockpitTab.WIFI) },
            tag = "bottom_wifi",
        )
        RailCircleShortcut(
            icon = Icons.Rounded.Settings,
            contentDescription = "Settings",
            gradientTop = TileSlateTop,
            gradientBottom = TileSlateBottom,
            selected = selectedTab == CockpitTab.SETTINGS,
            onClick = { onSelectTab(CockpitTab.SETTINGS) },
            tag = "bottom_settings",
        )
    }
}

@Composable
private fun RailCircleShortcut(
    icon: ImageVector,
    contentDescription: String,
    gradientTop: Color,
    gradientBottom: Color,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.2f) else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(gradientTop, gradientBottom))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

private fun currentTimeLabel(): String {
    return LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
}
