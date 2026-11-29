package com.example.ui.components

import androidx.camera.core.CameraSelector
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
    height: Dp = 230.dp,
    hintText: String = "Arahkan barcode produk ke dalam kotak",
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDetected by rememberUpdatedState(onBarcodeDetected)

    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        }
    }

    DisposableEffect(lifecycleOwner, cameraController) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        cameraController.setImageAnalysisAnalyzer(
            mainExecutor,
            MlKitAnalyzer(
                listOf(barcodeScanner),
                CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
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
            val boxLeft = size.width * 0.12f
            val boxRight = size.width * 0.88f
            val boxTop = size.height * 0.14f
            val boxBottom = size.height * 0.84f
            val cornerLen = 22.dp.toPx()
            val stroke = 3.dp.toPx()
            val bracketColor = Color.White.copy(alpha = 0.85f)

            // Top-left
            drawLine(bracketColor, Offset(boxLeft, boxTop), Offset(boxLeft + cornerLen, boxTop), stroke)
            drawLine(bracketColor, Offset(boxLeft, boxTop), Offset(boxLeft, boxTop + cornerLen), stroke)
            // Top-right
            drawLine(bracketColor, Offset(boxRight - cornerLen, boxTop), Offset(boxRight, boxTop), stroke)
            drawLine(bracketColor, Offset(boxRight, boxTop), Offset(boxRight, boxTop + cornerLen), stroke)
            // Bottom-left
            drawLine(bracketColor, Offset(boxLeft, boxBottom), Offset(boxLeft + cornerLen, boxBottom), stroke)
            drawLine(bracketColor, Offset(boxLeft, boxBottom - cornerLen), Offset(boxLeft, boxBottom), stroke)
            // Bottom-right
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
