package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Full-screen rear-view camera overlay displayed when a reverse-gear GPIO/broadcast intent
 * is received. Renders live CameraX back-camera preview with always-visible perspective
 * parking guide lines, a high-contrast REVERSE pill, audio-ducking indicator, and a large
 * car-friendly Close button.
 */
@Composable
fun ReverseCameraOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cs = MaterialTheme.colorScheme

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            cameraError = null
        }
    }

    BackHandler(enabled = true) { onDismiss() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("reverse_camera_overlay"),
    ) {
        when {
            !hasCameraPermission -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Camera Access Needed",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Allow access to show the rear-view camera when reversing.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier
                            .height(54.dp)
                            .widthIn(min = 190.dp)
                            .testTag("reverse_grant_camera_button"),
                        shape = RoundedCornerShape(27.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary,
                        ),
                    ) {
                        Text(
                            text = "Allow Camera",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                        )
                    }
                }
            }

            cameraError != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 440.dp)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideocamOff,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Rear Camera Unavailable",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = cameraError.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                val previewView = remember {
                    PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                }

                DisposableEffect(lifecycleOwner, previewView) {
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    val mainExecutor = ContextCompat.getMainExecutor(context)
                    var activeProvider: ProcessCameraProvider? = null

                    cameraProviderFuture.addListener(
                        {
                            runCatching {
                                val provider = cameraProviderFuture.get()
                                activeProvider = provider
                                val selector = CameraSelector.DEFAULT_BACK_CAMERA
                                if (!provider.hasCamera(selector)) {
                                    cameraError = "No rear camera was detected on this head unit."
                                    return@runCatching
                                }
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, selector, preview)
                                cameraError = null
                            }.onFailure { err ->
                                cameraError = err.message ?: "Unable to start rear camera stream."
                            }
                        },
                        mainExecutor,
                    )

                    onDispose {
                        runCatching { activeProvider?.unbindAll() }
                    }
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reverse_camera_preview"),
                )
            }
        }

        // Always-visible perspective parking guide lines when camera view is active
        if (hasCameraPermission && cameraError == null) {
            ParkingGuideLinesOverlay(modifier = Modifier.fillMaxSize())
        }

        // Top-center REVERSE badge + subtle audio ducking indicator
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xCC991B1B),
                border = BorderStroke(1.5.dp, Color(0xFFFCA5A5).copy(alpha = 0.7f)),
            ) {
                Text(
                    text = "REVERSE",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        fontSize = 15.sp,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VolumeDown,
                        contentDescription = "Audio lowered",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Audio lowered",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
            }
        }

        // Large manual dismiss button (bottom-right) in case a GPIO off-intent is missed
        Button(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .height(54.dp)
                .widthIn(min = 140.dp)
                .testTag("reverse_close_button"),
            shape = RoundedCornerShape(27.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Black.copy(alpha = 0.78f),
                contentColor = Color.White,
            ),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.4f)),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close reverse camera",
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Close",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            )
        }
    }
}

/**
 * Perspective-calibrated automotive parking distance guide lines (green far, amber mid,
 * red close bumper zone, and subtle dashed centerline).
 */
@Composable
private fun ParkingGuideLinesOverlay(modifier: Modifier = Modifier) {
    val greenGuide = Color(0xD922C55E)
    val amberGuide = Color(0xD9F59E0B)
    val redGuide = Color(0xE6EF4444)
    val shadowOutline = Color.Black.copy(alpha = 0.55f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        val topY = h * 0.46f
        val bottomY = h * 0.94f
        val topHalfWidth = w * 0.17f
        val bottomHalfWidth = w * 0.39f

        fun xLeftAt(y: Float): Float {
            val t = ((y - topY) / (bottomY - topY)).coerceIn(0f, 1f)
            return cx - (topHalfWidth + (bottomHalfWidth - topHalfWidth) * t)
        }

        fun xRightAt(y: Float): Float {
            val t = ((y - topY) / (bottomY - topY)).coerceIn(0f, 1f)
            return cx + (topHalfWidth + (bottomHalfWidth - topHalfWidth) * t)
        }

        val midY1 = topY + (bottomY - topY) * 0.36f // Green -> Amber split
        val midY2 = topY + (bottomY - topY) * 0.72f // Amber -> Red split

        val railWidth = (w * 0.007f).coerceIn(5f, 10f)
        val crossWidth = (railWidth * 0.85f).coerceAtLeast(4f)

        // Subtle dashed centerline
        drawLine(
            color = Color.White.copy(alpha = 0.42f),
            start = Offset(cx, topY),
            end = Offset(cx, bottomY),
            strokeWidth = 3f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 16f), 0f),
            cap = StrokeCap.Round,
        )

        fun drawGuideSegment(yStart: Float, yEnd: Float, color: Color) {
            val ls = Offset(xLeftAt(yStart), yStart)
            val le = Offset(xLeftAt(yEnd), yEnd)
            val rs = Offset(xRightAt(yStart), yStart)
            val re = Offset(xRightAt(yEnd), yEnd)

            // Dark backing stroke for sunlight contrast
            drawLine(shadowOutline, ls, le, strokeWidth = railWidth + 4f, cap = StrokeCap.Round)
            drawLine(shadowOutline, rs, re, strokeWidth = railWidth + 4f, cap = StrokeCap.Round)
            drawLine(shadowOutline, ls, rs, strokeWidth = crossWidth + 4f, cap = StrokeCap.Round)

            drawLine(color, ls, le, strokeWidth = railWidth, cap = StrokeCap.Round)
            drawLine(color, rs, re, strokeWidth = railWidth, cap = StrokeCap.Round)
            drawLine(color, ls, rs, strokeWidth = crossWidth, cap = StrokeCap.Round)
        }

        // Far zone (green), Mid zone (amber), Near bumper zone (red)
        drawGuideSegment(topY, midY1, greenGuide)
        drawGuideSegment(midY1, midY2, amberGuide)
        drawGuideSegment(midY2, bottomY, redGuide)

        // Bumper bottom anchor tick bars
        val tickLen = (bottomHalfWidth * 0.14f)
        val bl = Offset(xLeftAt(bottomY), bottomY)
        val br = Offset(xRightAt(bottomY), bottomY)
        drawLine(shadowOutline, bl, Offset(bl.x + tickLen, bottomY), strokeWidth = crossWidth + 4f, cap = StrokeCap.Round)
        drawLine(shadowOutline, br, Offset(br.x - tickLen, bottomY), strokeWidth = crossWidth + 4f, cap = StrokeCap.Round)
        drawLine(redGuide, bl, Offset(bl.x + tickLen, bottomY), strokeWidth = crossWidth, cap = StrokeCap.Round)
        drawLine(redGuide, br, Offset(br.x - tickLen, bottomY), strokeWidth = crossWidth, cap = StrokeCap.Round)
    }
}
