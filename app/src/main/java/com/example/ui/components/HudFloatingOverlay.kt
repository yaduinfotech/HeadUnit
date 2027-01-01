package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sensors.VehicleSensorTelemetry
import com.example.trip.TripComputer
import com.example.trip.TripSnapshot
import com.example.ui.HudOverlayFormatter
import com.example.ui.HudSpeedUnit
import kotlin.math.roundToInt

/**
 * Transparent, draggable in-app Head-Up Display (HUD) overlay displaying real GPS speed and
 * compass heading over active Android Auto projection. Touches outside the pill pass straight
 * through to the Android Auto `SurfaceView`.
 */
@Composable
fun HudFloatingOverlay(
    sensorTelemetry: VehicleSensorTelemetry,
    speedUnit: HudSpeedUnit,
    onToggleSpeedUnit: () -> Unit,
    tripSnapshot: TripSnapshot = TripSnapshot(),
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var hudSize by remember { mutableStateOf(IntSize.Zero) }
    var initialized by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val marginPx = with(density) { 14.dp.toPx() }
    val defaultBottomOffsetPx = with(density) { 18.dp.toPx() }

    val speedText = HudOverlayFormatter.formatSpeed(
        speedMetersPerSec = sensorTelemetry.speedMetersPerSec,
        hasGpsFix = sensorTelemetry.hasGpsFix,
        unit = speedUnit,
    )
    val normalizedBearing = HudOverlayFormatter.normalizeBearing(sensorTelemetry.bearingDeg)
    val cardinal = HudOverlayFormatter.bearingToCardinal(normalizedBearing)
    val degreesText = HudOverlayFormatter.formatBearingDegrees(normalizedBearing)
    val distanceText = TripComputer.formatDistance(
        distanceMeters = tripSnapshot.distanceMeters,
        hasDistanceFix = tripSnapshot.hasDistanceFix,
        unit = speedUnit,
    )
    val avgSpeedText = TripComputer.formatAverageSpeed(
        avgSpeedMetersPerSec = tripSnapshot.averageSpeedMetersPerSec,
        hasDistanceFix = tripSnapshot.hasDistanceFix,
        unit = speedUnit,
    )
    val elapsedText = TripComputer.formatElapsed(tripSnapshot.elapsedMillis)
    val statusCaption = when {
        !sensorTelemetry.gpsPermissionGranted -> "No GPS perm"
        !sensorTelemetry.hasGpsFix -> "Searching"
        else -> null
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val parentWidthPx = with(density) { maxWidth.toPx() }
        val parentHeightPx = with(density) { maxHeight.toPx() }
        val maxX = (parentWidthPx - hudSize.width - marginPx).coerceAtLeast(marginPx)
        val maxY = (parentHeightPx - hudSize.height - marginPx).coerceAtLeast(marginPx)

        // Default anchor: bottom-left clear of Android Auto status/title bars
        if (!initialized && hudSize.width > 0 && hudSize.height > 0) {
            offsetX = marginPx
            offsetY = (parentHeightPx - hudSize.height - defaultBottomOffsetPx).coerceIn(marginPx, maxY)
            initialized = true
        }

        val clampedX = offsetX.coerceIn(marginPx, maxX)
        val clampedY = offsetY.coerceIn(marginPx, maxY)

        Surface(
            modifier = Modifier
                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                .onSizeChanged { hudSize = it }
                .pointerInput(maxX, maxY) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(marginPx, maxX)
                        offsetY = (offsetY + dragAmount.y).coerceIn(marginPx, maxY)
                    }
                }
                .clickable(onClick = onToggleSpeedUnit)
                .semantics {
                    contentDescription = "HUD speed $speedText ${speedUnit.label}, heading $cardinal $degreesText, trip $distanceText, average $avgSpeedText, time $elapsedText. Drag to move or tap to switch units."
                }
                .testTag("hud_floating_overlay"),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0A0F14).copy(alpha = 0.58f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Speed block
                    Column(horizontalAlignment = Alignment.Start) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = speedText,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 32.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = Color.White,
                                modifier = Modifier.testTag("hud_speed_value"),
                            )
                            Text(
                                text = speedUnit.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = Color(0xFF64E6FF),
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        if (statusCaption != null) {
                            Text(
                                text = statusCaption,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Color(0xFFFFC14D),
                            )
                        }
                    }

                    // Subtle vertical divider
                    Box(
                        modifier = Modifier
                            .size(width = 1.dp, height = 34.dp),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.22f),
                                start = Offset(0f, 0f),
                                end = Offset(0f, size.height),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }

                    // Compass dial + cardinal heading
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudCompassDial(
                            bearingDeg = normalizedBearing,
                            modifier = Modifier.size(34.dp),
                        )
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = cardinal,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = Color.White,
                                modifier = Modifier.testTag("hud_compass_cardinal"),
                            )
                            Text(
                                text = degreesText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                }

                // Hairline divider separating speedometer/compass from trip stats
                Canvas(
                    modifier = Modifier
                        .size(width = 216.dp, height = 1.dp),
                ) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.18f),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Compact Trip Computer strip
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("hud_trip_strip"),
                ) {
                    HudTripMetric(
                        label = "DIST",
                        value = distanceText,
                        testTag = "hud_trip_distance",
                    )
                    HudTripMetric(
                        label = "AVG",
                        value = avgSpeedText,
                        testTag = "hud_trip_avg_speed",
                    )
                    HudTripMetric(
                        label = "TIME",
                        value = elapsedText,
                        testTag = "hud_trip_time",
                    )
                }
            }
        }
    }
}

@Composable
private fun HudTripMetric(
    label: String,
    value: String,
    testTag: String,
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White.copy(alpha = 0.62f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun HudCompassDial(
    bearingDeg: Float?,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Outer ring
        drawCircle(
            color = Color.White.copy(alpha = 0.35f),
            radius = radius - 1.dp.toPx(),
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
        )

        // Fixed top heading tick
        drawLine(
            color = Color(0xFF64E6FF),
            start = Offset(center.x, 1.dp.toPx()),
            end = Offset(center.x, 5.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
        )

        // Rotating north-pointing needle (rotates opposite to heading so North stays accurate)
        val rotation = -(bearingDeg ?: 0f)
        val needleColor = if (bearingDeg != null) Color(0xFFFF5C5C) else Color.White.copy(alpha = 0.45f)
        rotate(degrees = rotation, pivot = center) {
            val northPath = Path().apply {
                moveTo(center.x, center.y - radius + 6.dp.toPx())
                lineTo(center.x - 4.dp.toPx(), center.y + 1.dp.toPx())
                lineTo(center.x + 4.dp.toPx(), center.y + 1.dp.toPx())
                close()
            }
            drawPath(northPath, color = needleColor)

            val southPath = Path().apply {
                moveTo(center.x, center.y + radius - 6.dp.toPx())
                lineTo(center.x - 3.5.dp.toPx(), center.y + 1.dp.toPx())
                lineTo(center.x + 3.5.dp.toPx(), center.y + 1.dp.toPx())
                close()
            }
            drawPath(southPath, color = Color.White.copy(alpha = 0.55f))
        }

        drawCircle(
            color = Color.White,
            radius = 2.dp.toPx(),
            center = center,
        )
    }
}
