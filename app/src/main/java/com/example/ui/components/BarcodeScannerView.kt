package com.example.ui.components

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.SlateDark
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import java.util.concurrent.TimeUnit

private enum class ScannerZoomPreset(val label: String, val ratio: Float) {
    PORTRAIT_CLOSE("Potrait 2.0x", 2.0f),
    MEDIUM("Dekat 1.5x", 1.5f),
    WIDE("1.0x", 1.0f),
}

@Composable
fun CameraBarcodePreview(
    onBarcodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 248.dp,
    hintText: String = "Mode Potrait Jarak Dekat • Arahkan barcode ke kotak",
    formats: IntArray = intArrayOf(Barcode.FORMAT_ALL_FORMATS),
    onBarcodeCandidatesDetected: ((List<String>) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDetected by rememberUpdatedState(onBarcodeDetected)
    val currentOnCandidatesDetected by rememberUpdatedState(onBarcodeCandidatesDetected)
    var isTorchOn by remember { mutableStateOf(false) }
    var selectedZoom by remember { mutableStateOf(ScannerZoomPreset.PORTRAIT_CLOSE) }
    var maxSupportedZoom by remember { mutableFloatStateOf(2.0f) }

    val barcodeScanner = remember(formats.contentHashCode()) {
        val optionsBuilder = BarcodeScannerOptions.Builder()
        if (formats.size == 1) {
            optionsBuilder.setBarcodeFormats(formats[0])
        } else {
            optionsBuilder.setBarcodeFormats(formats[0], *formats.drop(1).toIntArray())
        }
        BarcodeScanning.getClient(optionsBuilder.build())
    }

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            isTapToFocusEnabled = true
            isPinchToZoomEnabled = true
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(1280, 720),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                    ),
                )
                .build()
        }
    }

    val triggerCenterFocus: () -> Unit = remember(cameraController) {
        {
            runCatching {
                val factory = SurfaceOrientedMeteringPointFactory(1f, 1f)
                val centerPoint = factory.createPoint(0.5f, 0.5f)
                val action = FocusMeteringAction.Builder(centerPoint, FocusMeteringAction.FLAG_AF)
                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                    .build()
                cameraController.cameraControl?.startFocusAndMetering(action)
            }
        }
    }

    DisposableEffect(lifecycleOwner, cameraController, barcodeScanner) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        cameraController.setImageAnalysisAnalyzer(
            mainExecutor,
            MlKitAnalyzer(
                listOf(barcodeScanner),
                ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL,
                mainExecutor,
            ) { result: MlKitAnalyzer.Result? ->
                val barcodes = result?.getValue(barcodeScanner)
                val rawValues = barcodes
                    ?.mapNotNull { it.rawValue?.trim()?.takeIf { v -> v.isNotBlank() } }
                    ?.distinct()
                    .orEmpty()
                if (rawValues.isNotEmpty()) {
                    val candidatesCallback = currentOnCandidatesDetected
                    if (candidatesCallback != null) {
                        candidatesCallback(rawValues)
                    } else {
                        currentOnDetected(rawValues.first())
                    }
                }
            },
        )
        cameraController.bindToLifecycle(lifecycleOwner)

        cameraController.initializationFuture.addListener(
            {
                runCatching {
                    val zoomInfo = cameraController.cameraInfo?.zoomState?.value
                    val maxZ = (zoomInfo?.maxZoomRatio ?: 2.0f).coerceAtLeast(1.0f)
                    val minZ = (zoomInfo?.minZoomRatio ?: 1.0f).coerceAtLeast(1.0f)
                    maxSupportedZoom = maxZ
                    val clamped = selectedZoom.ratio.coerceIn(minZ, maxZ)
                    cameraController.setZoomRatio(clamped)
                    triggerCenterFocus()
                }
            },
            mainExecutor,
        )

        onDispose {
            runCatching { cameraController.enableTorch(false) }
            cameraController.clearImageAnalysisAnalyzer()
            cameraController.unbind()
        }
    }

    LaunchedEffect(selectedZoom, maxSupportedZoom) {
        runCatching {
            val zoomInfo = cameraController.cameraInfo?.zoomState?.value
            val minZ = (zoomInfo?.minZoomRatio ?: 1.0f).coerceAtLeast(1.0f)
            val maxZ = (zoomInfo?.maxZoomRatio ?: maxSupportedZoom).coerceAtLeast(minZ)
            cameraController.setZoomRatio(selectedZoom.ratio.coerceIn(minZ, maxZ))
            triggerCenterFocus()
        }
    }

    DisposableEffect(barcodeScanner) {
        onDispose {
            barcodeScanner.close()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "laser_scan")
    val laserFraction by infiniteTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "laser_y",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(SlateDark),
    ) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    controller = cameraController
                }
            },
            update = { previewView ->
                if (previewView.controller !== cameraController) {
                    previewView.controller = cameraController
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Reticle brackets & animated laser scanline
        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxLeft = size.width * 0.12f
            val boxRight = size.width * 0.88f
            val boxTop = size.height * 0.16f
            val boxBottom = size.height * 0.80f
            val cornerLen = 22.dp.toPx()
            val stroke = 3.dp.toPx()
            val bracketColor = Color.White.copy(alpha = 0.90f)

            drawLine(bracketColor, Offset(boxLeft, boxTop), Offset(boxLeft + cornerLen, boxTop), stroke)
            drawLine(bracketColor, Offset(boxLeft, boxTop), Offset(boxLeft, boxTop + cornerLen), stroke)
            drawLine(bracketColor, Offset(boxRight - cornerLen, boxTop), Offset(boxRight, boxTop), stroke)
            drawLine(bracketColor, Offset(boxRight, boxTop), Offset(boxRight, boxTop + cornerLen), stroke)
            drawLine(bracketColor, Offset(boxLeft, boxBottom), Offset(boxLeft + cornerLen, boxBottom), stroke)
            drawLine(bracketColor, Offset(boxLeft, boxBottom - cornerLen), Offset(boxLeft, boxBottom), stroke)
            drawLine(bracketColor, Offset(boxRight - cornerLen, boxBottom), Offset(boxRight, boxBottom), stroke)
            drawLine(bracketColor, Offset(boxRight, boxBottom - cornerLen), Offset(boxRight, boxBottom), stroke)

            val laserY = size.height * laserFraction
            drawLine(
                color = Color(0x66118EEA),
                start = Offset(boxLeft + 8.dp.toPx(), laserY),
                end = Offset(boxRight - 8.dp.toPx(), laserY),
                strokeWidth = 7.dp.toPx(),
            )
            drawLine(
                color = Color(0xFF38BDF8),
                start = Offset(boxLeft + 8.dp.toPx(), laserY),
                end = Offset(boxRight - 8.dp.toPx(), laserY),
                strokeWidth = 2.5.dp.toPx(),
            )
        }

        // Top controls: Torch + Refocus button + Portrait/Close-Up Zoom selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    color = Color.Black.copy(alpha = 0.58f),
                    shape = CircleShape,
                ) {
                    IconButton(
                        onClick = {
                            val next = !isTorchOn
                            isTorchOn = next
                            runCatching { cameraController.enableTorch(next) }
                        },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = if (isTorchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = if (isTorchOn) "Matikan senter" else "Nyalakan senter",
                            tint = if (isTorchOn) Color(0xFFFACC15) else Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.58f),
                    shape = CircleShape,
                ) {
                    IconButton(
                        onClick = triggerCenterFocus,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Fokus ulang jarak dekat",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ScannerZoomPreset.entries.forEach { preset ->
                    val isSelected = selectedZoom == preset
                    Surface(
                        onClick = { selectedZoom = preset },
                        color = if (isSelected) CobaltBright else Color.Black.copy(alpha = 0.58f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = preset.label,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp),
        ) {
            Text(
                text = hintText,
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}
