package com.example.ui.components

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.SlateDark
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

@Composable
fun CameraBarcodePreview(
    onBarcodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    hintText: String = "Arahkan barcode produk ke dalam kotak",
    formats: IntArray = intArrayOf(Barcode.FORMAT_ALL_FORMATS),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDetected by rememberUpdatedState(onBarcodeDetected)
    var isTorchOn by remember { mutableStateOf(false) }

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
                val rawValue = barcodes?.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                if (!rawValue.isNullOrBlank()) {
                    currentOnDetected(rawValue)
                }
            },
        )
        cameraController.bindToLifecycle(lifecycleOwner)

        onDispose {
            runCatching { cameraController.enableTorch(false) }
            cameraController.clearImageAnalysisAnalyzer()
            cameraController.unbind()
        }
    }

    DisposableEffect(barcodeScanner) {
        onDispose {
            barcodeScanner.close()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "laser_scan")
    val laserFraction by infiniteTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.84f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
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
            val boxLeft = size.width * 0.10f
            val boxRight = size.width * 0.90f
            val boxTop = size.height * 0.14f
            val boxBottom = size.height * 0.84f
            val cornerLen = 22.dp.toPx()
            val stroke = 3.dp.toPx()
            val bracketColor = Color.White.copy(alpha = 0.88f)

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
                color = Color(0x66EF4444),
                start = Offset(boxLeft + 8.dp.toPx(), laserY),
                end = Offset(boxRight - 8.dp.toPx(), laserY),
                strokeWidth = 7.dp.toPx(),
            )
            drawLine(
                color = Color(0xFFEF4444),
                start = Offset(boxLeft + 8.dp.toPx(), laserY),
                end = Offset(boxRight - 8.dp.toPx(), laserY),
                strokeWidth = 2.5.dp.toPx(),
            )
        }

        // Torch / Flash Toggle
        Surface(
            color = Color.Black.copy(alpha = 0.55f),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
        ) {
            IconButton(
                onClick = {
                    val next = !isTorchOn
                    isTorchOn = next
                    runCatching { cameraController.enableTorch(next) }
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = if (isTorchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = if (isTorchOn) "Matikan senter" else "Nyalakan senter",
                    tint = if (isTorchOn) Color(0xFFFACC15) else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Surface(
            color = Color.Black.copy(alpha = 0.62f),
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
