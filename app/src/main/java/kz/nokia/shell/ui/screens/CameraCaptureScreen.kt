package kz.nokia.shell.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kz.nokia.shell.ui.theme.NokiaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Простая встроенная камера (CameraX) внутри LCD-рамки с сохранением в `MediaStore.Images`.
 */
@Composable
fun CameraCaptureLcdContent(
    captureTrigger: Int,
    onCaptureClick: () -> Unit,
    onBackClick: () -> Unit,
    onPhotoSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
    val hasWritePermissionForSave = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

    if (!hasCameraPermission || !hasWritePermissionForSave) {
        LcdNoticeScreen(
            header = "КАМЕРА",
            message = if (!hasCameraPermission) {
                "Нет доступа к камере"
            } else {
                "Нет доступа к памяти"
            },
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )
        return
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var bannerText by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var handledTrigger by remember { mutableIntStateOf(captureTrigger) }

    DisposableEffect(lifecycleOwner) {
        var disposed = false
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)

        val bindListener = Runnable {
            if (disposed) return@Runnable
            try {
                val provider = providerFuture.get()
                if (disposed) return@Runnable
                cameraProvider = provider
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture
                )
                imageCapture = capture
                cameraError = null
            } catch (_: Exception) {
                cameraError = "Камера недоступна"
            }
        }
        providerFuture.addListener(bindListener, executor)

        onDispose {
            disposed = true
            try {
                cameraProvider?.unbindAll()
                if (providerFuture.isDone) {
                    providerFuture.get().unbindAll()
                }
            } catch (_: Exception) {
                // Ignore unbind errors during dispose.
            }
        }
    }

    LaunchedEffect(captureTrigger) {
        if (captureTrigger <= handledTrigger) return@LaunchedEffect
        handledTrigger = captureTrigger
        if (isCapturing) return@LaunchedEffect

        val capture = imageCapture
        if (capture == null) {
            bannerText = cameraError ?: "Камера готовится..."
            return@LaunchedEffect
        }

        isCapturing = true
        bannerText = "Сохранение..."

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_$timestamp")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NokiaShell")
            }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    bannerText = "Фото сохранено"
                    onPhotoSaved()
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    bannerText = "Ошибка съёмки"
                }
            }
        )
    }

    LaunchedEffect(bannerText, isCapturing) {
        if (bannerText != null && !isCapturing) {
            delay(1500L)
            bannerText = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (cameraError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NokiaColors.LcdBackground),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cameraError.orEmpty(),
                        color = NokiaColors.LcdInkPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
            }

            bannerText?.let { text ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(8.dp))
                        .background(NokiaColors.LcdInkPrimary.copy(alpha = 0.88f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = text,
                        color = NokiaColors.LcdBackground,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Box(modifier = Modifier.background(NokiaColors.LcdBackground)) {
            LcdSoftBar(
                leftLabel = if (isCapturing) "" else "Снять",
                onLeftClick = if (isCapturing) null else onCaptureClick,
                rightLabel = "Назад",
                onRightClick = onBackClick
            )
        }
    }
}
