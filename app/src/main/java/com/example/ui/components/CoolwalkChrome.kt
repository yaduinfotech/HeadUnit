package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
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
import com.example.protocol.NightModePreference
import com.example.ui.CockpitTab
import com.example.ui.theme.LocalDashboardColors
import com.example.ui.theme.TileBlueBottom
import com.example.ui.theme.TileBlueTop
import com.example.ui.theme.TileIndigoBottom
import com.example.ui.theme.TileIndigoTop
import com.example.ui.theme.TileOrangeBottom
import com.example.ui.theme.TileOrangeTop
import com.example.ui.theme.TilePurpleBottom
import com.example.ui.theme.TilePurpleTop
import com.example.ui.theme.TileSlateBottom
import com.example.ui.theme.TileSlateTop
import com.example.ui.theme.TileTealBottom
import com.example.ui.theme.TileTealTop
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Styled high-contrast switch adapting automatically to Day and Night car dashboard palettes.
 */
@Composable
fun CoolwalkSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalDashboardColors.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = ext.switchOnThumb,
            checkedTrackColor = ext.switchOnTrack,
            checkedBorderColor = ext.switchOnTrack,
            uncheckedThumbColor = MaterialTheme.colorScheme.onSurface,
            uncheckedTrackColor = ext.switchOffTrack,
            uncheckedBorderColor = ext.switchOffBorder,
        ),
    )
}

/**
 * Full-screen Headunit Reloaded style launcher adapting between midnight-blue Night glow
 * and crisp daylight radial backdrop, with a quick 1-tap theme pill and Exit button.
 */
@Composable
fun HurLauncherHomeScreen(
    isUsbConnected: Boolean,
    isWifiConnected: Boolean,
    isBluetoothActive: Boolean,
    isHotspotActive: Boolean,
    isDecodingVideo: Boolean,
    nightModePreference: NightModePreference,
    onCycleNightMode: () -> Unit,
    onOpenProjection: () -> Unit,
    onOpenUsb: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onOpenHotspot: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalDashboardColors.current
    val cs = MaterialTheme.colorScheme
    val themeIcon = nightModeIcon(nightModePreference)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = ext.hurBgEdge)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(ext.hurBgGlow, ext.hurBgEdge),
                        center = Offset(size.width * 0.5f, size.height * 0.52f),
                        radius = size.maxDimension * 0.58f,
                    ),
                )
            },
    ) {
        val isWide = maxWidth >= 600.dp
        val tileSize = if (isWide) 108.dp else 100.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isWide) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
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
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LauncherSquircleTile(
                            label = "Bluetooth",
                            icon = Icons.Rounded.Bluetooth,
                            topColor = TileIndigoTop,
                            bottomColor = TileIndigoBottom,
                            size = tileSize,
                            showActiveDot = isBluetoothActive,
                            onClick = onOpenBluetooth,
                            tag = "launcher_tile_bluetooth",
                        )
                        LauncherSquircleTile(
                            label = "Hotspot",
                            icon = Icons.Rounded.WifiTethering,
                            topColor = TileTealTop,
                            bottomColor = TileTealBottom,
                            size = tileSize,
                            showActiveDot = isHotspotActive,
                            onClick = onOpenHotspot,
                            tag = "launcher_tile_hotspot",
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
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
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
                            label = "Bluetooth",
                            icon = Icons.Rounded.Bluetooth,
                            topColor = TileIndigoTop,
                            bottomColor = TileIndigoBottom,
                            size = tileSize,
                            showActiveDot = isBluetoothActive,
                            onClick = onOpenBluetooth,
                            tag = "launcher_tile_bluetooth",
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        LauncherSquircleTile(
                            label = "Hotspot",
                            icon = Icons.Rounded.WifiTethering,
                            topColor = TileTealTop,
                            bottomColor = TileTealBottom,
                            size = tileSize,
                            showActiveDot = isHotspotActive,
                            onClick = onOpenHotspot,
                            tag = "launcher_tile_hotspot",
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

        // Top-right 1-tap Day/Night/Auto dashboard toggle
        Surface(
            onClick = onCycleNightMode,
            shape = RoundedCornerShape(24.dp),
            color = cs.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, cs.outline),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(20.dp)
                .height(48.dp)
                .testTag("launcher_theme_toggle"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = themeIcon,
                    contentDescription = "Theme mode: ${nightModePreference.shortLabel}",
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = nightModePreference.shortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurface,
                )
            }
        }

        // Bottom-right Exit pill
        Surface(
            onClick = onExitApp,
            shape = RoundedCornerShape(8.dp),
            color = ext.exitButtonBg,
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
                    color = ext.exitButtonFg,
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
    val cs = MaterialTheme.colorScheme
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
                    color = Color.White.copy(alpha = 0.22f),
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
                        .background(cs.tertiary)
                        .border(2.dp, cs.surface, CircleShape),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
            ),
            color = cs.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Android Auto Coolwalk Left Vertical Rail adapting cleanly between Day & Night dashboard themes.
 */
@Composable
fun CoolwalkLeftRail(
    selectedTab: CockpitTab,
    isTransportConnected: Boolean,
    isSessionActive: Boolean,
    batteryPercent: Int?,
    isCharging: Boolean,
    nightModePreference: NightModePreference,
    onCycleNightMode: () -> Unit,
    onSelectTab: (CockpitTab) -> Unit,
    onTriggerVoiceAssistant: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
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
            .background(cs.background)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top status cluster (signal, real battery state, live clock)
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
                    tint = if (isTransportConnected) cs.tertiary else cs.onBackground.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp),
                )
                Icon(
                    imageVector = if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    contentDescription = batteryPercent?.let { "Battery $it percent" } ?: "Battery status",
                    tint = cs.onBackground,
                    modifier = Modifier.size(14.dp),
                )
                if (batteryPercent != null) {
                    Text(
                        text = "$batteryPercent%",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = cs.onBackground.copy(alpha = 0.85f),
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
                color = cs.onBackground,
                maxLines = 1,
            )
        }

        // Center circular app shortcut buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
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

        // Bottom Day/Night toggle + Voice Assistant Mic + 2x2 Launcher grid
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            IconButton(
                onClick = onCycleNightMode,
                modifier = Modifier.testTag("rail_theme_toggle"),
            ) {
                Icon(
                    imageVector = nightModeIcon(nightModePreference),
                    contentDescription = "Switch Day/Night theme (${nightModePreference.shortLabel})",
                    tint = cs.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onTriggerVoiceAssistant,
                enabled = isSessionActive,
                modifier = Modifier.testTag("rail_voice_assistant"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = if (isSessionActive) "Voice Assistant" else "Voice Assistant (connect first)",
                    tint = if (isSessionActive) cs.onBackground else cs.onBackground.copy(alpha = 0.35f),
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
                    tint = cs.onBackground,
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
    nightModePreference: NightModePreference,
    onCycleNightMode: () -> Unit,
    onSelectTab: (CockpitTab) -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.background)
            .padding(horizontal = 8.dp, vertical = 8.dp),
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
                tint = cs.onBackground,
                modifier = Modifier.size(24.dp),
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
        IconButton(
            onClick = onCycleNightMode,
            modifier = Modifier.testTag("bottom_theme_toggle"),
        ) {
            Icon(
                imageVector = nightModeIcon(nightModePreference),
                contentDescription = "Switch Day/Night theme (${nightModePreference.shortLabel})",
                tint = cs.primary,
                modifier = Modifier.size(22.dp),
            )
        }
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
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (selected) cs.onBackground.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(gradientTop, gradientBottom))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun nightModeIcon(pref: NightModePreference): ImageVector = when (pref) {
    NightModePreference.AUTO -> Icons.Rounded.BrightnessAuto
    NightModePreference.DAY -> Icons.Rounded.LightMode
    NightModePreference.NIGHT -> Icons.Rounded.DarkMode
}

private fun currentTimeLabel(): String {
    return LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
}
