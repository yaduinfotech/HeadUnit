package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.input.TouchTelemetry
import com.example.sensors.VehicleSensorTelemetry
import com.example.trip.TripSnapshot
import com.example.ui.CockpitTab
import com.example.ui.HudSpeedUnit
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonHigh
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkTertiary
import com.example.ui.theme.OledBlack
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberContainer
import com.example.ui.theme.SignalAmberOnContainer
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldContainer
import com.example.video.VideoDecoderConfig
import com.example.video.VideoDecoderState
import com.example.video.VideoResolution
import com.example.video.VideoTelemetry

@SuppressLint("ClickableViewAccessibility")
@Composable
fun ProjectionSurfacePanel(
    config: VideoDecoderConfig,
    decoderState: VideoDecoderState,
    touchTelemetry: TouchTelemetry,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onSurfaceReady: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onTouchEvent: (MotionEvent, Int, Int) -> Boolean,
    sensorTelemetry: VehicleSensorTelemetry = VehicleSensorTelemetry(),
    tripSnapshot: TripSnapshot = TripSnapshot(),
    hudOverlayEnabled: Boolean = false,
    hudSpeedUnit: HudSpeedUnit = HudSpeedUnit.KMH,
    onToggleHudOverlay: () -> Unit = {},
    onToggleHudSpeedUnit: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val borderAccent = when (decoderState) {
        is VideoDecoderState.Decoding -> cs.tertiary
        is VideoDecoderState.Ready -> cs.primary
        is VideoDecoderState.Error -> cs.error
        is VideoDecoderState.WaitingForSurface -> cs.outline
    }

    val isActivelyDecoding = decoderState is VideoDecoderState.Decoding

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("projection_surface_panel"),
        shape = if (isFullscreen) RoundedCornerShape(0.dp) else MaterialTheme.shapes.large,
        color = OledBlack,
        border = if (isFullscreen) null else BorderStroke(1.dp, borderAccent.copy(alpha = 0.55f)),
    ) {
        Box(
            modifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(config.resolution.aspectRatio)
            },
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("projection_surface_view"),
                factory = { context ->
                    SurfaceView(context).apply {
                        holder.setFormat(PixelFormat.OPAQUE)
                        holder.addCallback(
                            object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    onSurfaceReady(holder.surface)
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    width: Int,
                                    height: Int,
                                ) {
                                    if (holder.surface.isValid) {
                                        onSurfaceReady(holder.surface)
                                    }
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    onSurfaceDestroyed()
                                }
                            },
                        )
                        setOnTouchListener { view, motionEvent ->
                            val handled = onTouchEvent(motionEvent, view.width, view.height)
                            if (motionEvent.actionMasked == MotionEvent.ACTION_UP) {
                                view.performClick()
                            }
                            handled
                        }
                    }
                },
            )

            // Technical calibration reticle & live normalized touch pointer overlay
            if (!isActivelyDecoding || touchTelemetry.activePointers.isNotEmpty()) {
                val amber = cs.primary
                val gridColor = HairlineBorder
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (!isActivelyDecoding) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawLine(gridColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1f)
                        drawLine(gridColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1f)

                        val corner = 24f
                        val inset = 16f
                        val stroke = 2.5f
                        // Top-left
                        drawLine(amber.copy(alpha = 0.7f), Offset(inset, inset), Offset(inset + corner, inset), stroke)
                        drawLine(amber.copy(alpha = 0.7f), Offset(inset, inset), Offset(inset, inset + corner), stroke)
                        // Top-right
                        drawLine(amber.copy(alpha = 0.7f), Offset(size.width - inset, inset), Offset(size.width - inset - corner, inset), stroke)
                        drawLine(amber.copy(alpha = 0.7f), Offset(size.width - inset, inset), Offset(size.width - inset, inset + corner), stroke)
                        // Bottom-left
                        drawLine(amber.copy(alpha = 0.7f), Offset(inset, size.height - inset), Offset(inset + corner, size.height - inset), stroke)
                        drawLine(amber.copy(alpha = 0.7f), Offset(inset, size.height - inset), Offset(inset, size.height - inset - corner), stroke)
                        // Bottom-right
                        drawLine(amber.copy(alpha = 0.7f), Offset(size.width - inset, size.height - inset), Offset(size.width - inset - corner, size.height - inset), stroke)
                        drawLine(amber.copy(alpha = 0.7f), Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - corner), stroke)
                    }

                    // Draw live active multi-touch pointer rings
                    for (ptr in touchTelemetry.activePointers) {
                        val px = (ptr.x.toFloat() / config.resolution.width) * size.width
                        val py = (ptr.y.toFloat() / config.resolution.height) * size.height
                        drawCircle(
                            color = amber.copy(alpha = 0.35f),
                            radius = 28f,
                            center = Offset(px, py),
                        )
                        drawCircle(
                            color = amber,
                            radius = 28f,
                            center = Offset(px, py),
                            style = Stroke(width = 2.5f),
                        )
                    }
                }
            }

            // Standby center caption when Surface is ready & waiting for phone H.264 NAL units
            if (!isActivelyDecoding) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(OledBlack.copy(alpha = 0.78f))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "${config.resolution.width} × ${config.resolution.height} • ${config.targetFps} fps • ${config.dpi} DPI",
                        style = MaterialTheme.typography.titleMedium,
                        color = SignalAmber,
                    )
                    Text(
                        text = when (decoderState) {
                            is VideoDecoderState.Ready -> "Surface ready • Awaiting H.264 stream (touch active)"
                            is VideoDecoderState.Error -> decoderState.message
                            is VideoDecoderState.WaitingForSurface -> "Initializing MediaCodec Surface..."
                            is VideoDecoderState.Decoding -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (decoderState is VideoDecoderState.Error) StatusCrimson else InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Top-left live status badge
            val badgeText = when (decoderState) {
                is VideoDecoderState.Decoding -> "DECODING • ${if (decoderState.isHardwareAccelerated) "HW" else "SW"}"
                is VideoDecoderState.Ready -> "READY • ${if (decoderState.isHardwareAccelerated) "HW" else "SW"}"
                is VideoDecoderState.Error -> "DECODER ERROR"
                is VideoDecoderState.WaitingForSurface -> "NO SURFACE"
            }
            val badgeColor = when (decoderState) {
                is VideoDecoderState.Decoding -> StatusEmerald
                is VideoDecoderState.Ready -> SignalAmber
                is VideoDecoderState.Error -> StatusCrimson
                is VideoDecoderState.WaitingForSurface -> InkSecondary
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(OledBlack.copy(alpha = 0.8f))
                    .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                )
            }

            // Transparent, draggable floating speed & compass HUD overlay
            AnimatedVisibility(
                visible = hudOverlayEnabled,
                enter = fadeIn(animationSpec = tween(180)),
                exit = fadeOut(animationSpec = tween(150)),
                modifier = Modifier.fillMaxSize(),
            ) {
                HudFloatingOverlay(
                    sensorTelemetry = sensorTelemetry,
                    tripSnapshot = tripSnapshot,
                    speedUnit = hudSpeedUnit,
                    onToggleSpeedUnit = onToggleHudSpeedUnit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Top-right HUD + fullscreen controls (48dp touch targets each)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onToggleHudOverlay,
                    modifier = Modifier
                        .background(
                            if (hudOverlayEnabled) Color(0xFF0A2430).copy(alpha = 0.88f)
                            else OledBlack.copy(alpha = 0.78f),
                            RoundedCornerShape(10.dp),
                        )
                        .border(
                            1.dp,
                            if (hudOverlayEnabled) Color(0xFF64E6FF) else HairlineBorder,
                            RoundedCornerShape(10.dp),
                        )
                        .testTag("projection_hud_toggle"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = if (hudOverlayEnabled) "Hide HUD overlay" else "Show HUD overlay",
                        tint = if (hudOverlayEnabled) Color(0xFF64E6FF) else InkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .background(OledBlack.copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .testTag("projection_fullscreen_button"),
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (isFullscreen) "Exit fullscreen" else "Enter fullscreen",
                        tint = SignalAmber,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun VideoConfigCard(
    config: VideoDecoderConfig,
    onSelectResolution: (VideoResolution) -> Unit,
    onStepDpi: (Int) -> Unit,
    onToggleHardwareDecoder: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_config_card"),
        shape = MaterialTheme.shapes.large,
        color = CarbonSurface,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = SignalAmber,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "H.264 Decoder & Display Config",
                    style = MaterialTheme.typography.titleSmall,
                    color = InkSecondary,
                )
            }

            // Resolution toggle (720p / 1080p)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VideoResolution.entries.forEach { res ->
                    val selected = config.resolution == res
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(if (selected) SignalAmber else CarbonElevated)
                            .border(
                                1.dp,
                                if (selected) SignalAmber else HairlineBorder,
                                MaterialTheme.shapes.medium,
                            )
                            .clickable { onSelectResolution(res) }
                            .testTag("video_res_${res.shortLabel}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = res.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.Black else InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // DPI scaling stepper (120..320)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(CarbonElevated)
                    .border(1.dp, HairlineBorder, MaterialTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Projection DPI Scaling",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary,
                    )
                    Text(
                        text = "${config.dpi} DPI (120–320)",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalAmber,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onStepDpi(-VideoDecoderConfig.DPI_STEP) },
                        enabled = config.dpi > VideoDecoderConfig.MIN_DPI,
                        modifier = Modifier.testTag("dpi_decrease_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease DPI",
                            tint = if (config.dpi > VideoDecoderConfig.MIN_DPI) InkPrimary else InkTertiary,
                        )
                    }
                    IconButton(
                        onClick = { onStepDpi(VideoDecoderConfig.DPI_STEP) },
                        enabled = config.dpi < VideoDecoderConfig.MAX_DPI,
                        modifier = Modifier.testTag("dpi_increase_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase DPI",
                            tint = if (config.dpi < VideoDecoderConfig.MAX_DPI) InkPrimary else InkTertiary,
                        )
                    }
                }
            }

            // HW vs SW MediaCodec switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = "Hardware MediaCodec",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkPrimary,
                        )
                        Text(
                            text = if (config.useHardwareDecoder) {
                                "Prefer HW accelerated AVC decoder"
                            } else {
                                "Force software AVC fallback decoder"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                        )
                    }
                }
                CoolwalkSwitch(
                    checked = config.useHardwareDecoder,
                    onCheckedChange = onToggleHardwareDecoder,
                    modifier = Modifier.testTag("toggle_hw_decoder"),
                )
            }
        }
    }
}

@Composable
fun VideoAndTouchTelemetryCard(
    videoTelemetry: VideoTelemetry,
    touchTelemetry: TouchTelemetry,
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
            Text(
                text = "MediaCodec & Touch Telemetry",
                style = MaterialTheme.typography.titleSmall,
                color = InkSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiniStatBox(
                    label = "CODEC",
                    value = videoTelemetry.codecName?.substringAfterLast(".") ?: "—",
                    modifier = Modifier.weight(1.2f),
                )
                MiniStatBox(
                    label = "QUEUED",
                    value = "${videoTelemetry.framesQueued}",
                    modifier = Modifier.weight(0.6f),
                )
                MiniStatBox(
                    label = "RENDERED",
                    value = "${videoTelemetry.framesRendered}",
                    accent = if (videoTelemetry.framesRendered > 0) StatusEmerald else InkPrimary,
                    modifier = Modifier.weight(0.7f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiniStatBox(
                    label = "SPS/PPS",
                    value = "${if (videoTelemetry.spsDetected) "Y" else "—"}/${if (videoTelemetry.ppsDetected) "Y" else "—"}",
                    modifier = Modifier.weight(1f),
                )
                MiniStatBox(
                    label = "IDR KEYS",
                    value = "${videoTelemetry.keyframeCount}",
                    modifier = Modifier.weight(1f),
                )
                MiniStatBox(
                    label = "DROPPED",
                    value = "${videoTelemetry.droppedPackets}",
                    accent = if (videoTelemetry.droppedPackets > 0) StatusCrimson else InkPrimary,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(CarbonElevated)
                    .border(1.dp, HairlineBorder, MaterialTheme.shapes.medium)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = SignalAmber,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Touch CH6 • ${touchTelemetry.lastAction} (${touchTelemetry.lastX}, ${touchTelemetry.lastY})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Captured ${touchTelemetry.eventsCaptured} • TX ${touchTelemetry.eventsSentToTransport} • Protobuf ${touchTelemetry.lastPayloadBytes} B • ${touchTelemetry.lastPointerCount} ptr",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStatBox(
    label: String,
    value: String,
    accent: Color = InkPrimary,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(CarbonElevated)
            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkTertiary,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
