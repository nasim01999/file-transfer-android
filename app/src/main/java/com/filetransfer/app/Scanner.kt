package com.filetransfer.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private class QrAnalyzer(private val onResult: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    @ExperimentalGetImage
    override fun analyze(image: ImageProxy) {
        try {
            val media = image.image
            if (media == null) return
            val w = media.width
            val h = media.height
            val buffer = media.planes[0].buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = reader.decodeWithState(bitmap)
            val text = result.text
            if (!text.isNullOrEmpty()) onResult(text)
        } catch (e: Exception) {
        } finally {
            try {
                reader.reset()
            } catch (e: Exception) {
            }
            image.close()
        }
    }
}

private class CameraHolder {
    var provider: ProcessCameraProvider? = null
    var executor: java.util.concurrent.ExecutorService? = null

    fun release() {
        try { provider?.unbindAll() } catch (e: Exception) {
        }
        try { executor?.shutdown() } catch (e: Exception) {
        }
        provider = null
        executor = null
    }
}

@Composable
fun ScanScreen(onCode: (String) -> Unit, onCancel: () -> Unit) {
    val c = ft()
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var asked by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }

    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraPreview(onCode = onCode)
            Box(
                Modifier.size(260.dp).align(Alignment.Center)
                    .border(3.dp, c.accent, RoundedCornerShape(24.dp))
            )
            Text(
                "وجّه الكاميرا على الكيو آر اللي في شاشة الكمبيوتر",
                color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.5f))
                    .padding(12.dp)
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "لازم تسمح للكاميرا من إعدادات التطبيق",
                    color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.15f))
                        .clickable { permLauncher.launch(Manifest.permission.CAMERA) }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text("اسمح للكاميرا", color = Color.White, fontSize = 14.sp)
                }
            }
        }

        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)
                .clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.6f))
                .clickable { onCancel() }
                .padding(horizontal = 36.dp, vertical = 14.dp)
        ) {
            Text("إلغاء", color = Color.White, fontSize = 15.sp)
        }
    }
}

@Composable
private fun CameraPreview(onCode: (String) -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val codeState = rememberUpdatedState(onCode)
    val holder = remember { CameraHolder() }
    val handled = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose { holder.release() }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            val previewView = PreviewView(c)
            val future = ProcessCameraProvider.getInstance(c)
            future.addListener({
                try {
                    val provider = future.get()
                    holder.provider = provider
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(previewView.surfaceProvider)
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    val exec = Executors.newSingleThreadExecutor()
                    holder.executor = exec
                    analysis.setAnalyzer(exec, QrAnalyzer { text ->
                        if (handled.compareAndSet(false, true)) {
                            previewView.post { codeState.value(text) }
                        }
                    })
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                    )
                } catch (e: Exception) {
                }
            }, ContextCompat.getMainExecutor(c))
            previewView
        }
    )
}
