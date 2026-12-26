package com.apoorvdarshan.calorietracker.ui.components

import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.CameraFlashMode
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** The quality the earlier low-latency capture mode used; MAXIMIZE_QUALITY alone writes 100. */
private const val PHOTO_JPEG_QUALITY = 95

private val ShutterSize = 76.dp

/** Barcodes the food camera's auto-detect accepts: the ones printed on packaged food. */
private val PRODUCT_BARCODE_FORMATS = setOf(
    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E
)

/**
 * Turns the camera into the food camera, with Barcode as a mode next to Photo.
 *
 * @param autoDetect the "Auto-detect barcodes" setting: Photo mode also watches for a product
 *   barcode and the switcher is hidden.
 * @param showTip the one-time tip about Barcode; [onTipDismissed] is called when it is closed.
 */
class FudCameraBarcode(
    val autoDetect: Boolean,
    val showTip: Boolean,
    val onTipDismissed: () -> Unit,
    val onBarcode: (String) -> Unit
)

@OptIn(ExperimentalGetImage::class)
@Composable
fun InAppCameraCaptureDialog(
    onCapture: (ByteArray) -> Unit,
    onDismiss: () -> Unit,
    barcode: FudCameraBarcode? = null,
    initialFoodFlash: CameraFlashMode? = null,
    onFoodFlashChanged: (CameraFlashMode) -> Unit = {}
) {
    val context = LocalContext.current
    val cameraOpenError = stringResource(R.string.camera_error_open)
    val cameraSaveError = stringResource(R.string.camera_error_save)
    val cameraCaptureError = stringResource(R.string.camera_error_capture)
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = ContextCompat.getMainExecutor(context)
    val scope = rememberCoroutineScope()
    val focus = rememberCameraFocusController()
    val previewView = remember {
        PreviewView(context).apply {
            // Show the complete frame that ImageCapture will save. Letterbox
            // tall screens instead of cropping the preview to fill the display.
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val foodCamera = initialFoodFlash != null
    // Follow the stored value until the first tap, then keep taps ahead of pending writes.
    var pickedFlash by rememberSaveable { mutableStateOf<CameraFlashMode?>(null) }
    fun selection() = pickedFlash ?: initialFoodFlash ?: CameraFlashMode.OFF
    val flashMode = when (selection()) {
        CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        CameraFlashMode.ON -> ImageCapture.FLASH_MODE_ON
        CameraFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
    }
    fun cycleFlash() {
        val next = when (selection()) {
            CameraFlashMode.AUTO -> CameraFlashMode.ON
            CameraFlashMode.ON -> CameraFlashMode.OFF
            CameraFlashMode.OFF -> CameraFlashMode.AUTO
        }
        pickedFlash = next
        if (foodCamera) onFoodFlashChanged(next)
    }
    var flashCamera by remember { mutableStateOf<Camera?>(null) }
    // CameraX hands back the same Camera after a rebind, with its torch off again.
    var bindCount by remember { mutableIntStateOf(0) }

    val barcodeAvailable = barcode != null
    val autoDetect = barcode?.autoDetect == true
    var chosenMode by rememberSaveable { mutableStateOf(FudCameraMode.PHOTO) }
    val mode = FudCameraRules.effectiveMode(chosenMode, barcodeAvailable, autoDetect)
    val watching = FudCameraRules.watchesForBarcodes(mode, barcodeAvailable, autoDetect)
    // Barcode mode takes no photo, so its light is only on or off, starting from the photo's choice.
    var barcodeLightOn by rememberSaveable { mutableStateOf(false) }
    var tipDismissed by rememberSaveable { mutableStateOf(false) }
    // Read by the analyzer: no barcode jumps while a photo is being taken.
    val capturing = remember { AtomicBoolean(false) }
    val delivered = remember { AtomicBoolean(false) }
    val onBarcodeNow by rememberUpdatedState(barcode?.onBarcode)

    DisposableEffect(lifecycleOwner, watching, mode) {
        var disposed = false
        // Only while watching: a third use case can lower the photo resolution on some phones.
        val analysisExecutor = if (watching) Executors.newSingleThreadExecutor() else null
        val scanner = if (watching) {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
            )
        } else null
        // In Barcode mode the first readable barcode is taken, as in the barcode scanner; in
        // Photo mode with auto-detect only a product barcode seen clearly is.
        val sightings = BarcodeSightings()
        val explicit = mode == FudCameraMode.BARCODE
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            // Closed before CameraX was ready: binding now would keep the camera open.
            if (disposed) return@Runnable
            val cameraProvider = cameraProviderFuture.get()
            val previewBuilder = Preview.Builder()
            focus.instrument(previewBuilder)
            val preview = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            // MAXIMIZE_QUALITY makes CameraX wait for autofocus (up to 1 s) before the shot;
            // MINIMIZE_LATENCY fired at once, so a close-up taken mid-scan came out soft.
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setJpegQuality(PHOTO_JPEG_QUALITY)
                .build()

            val analysis = if (scanner != null && analysisExecutor != null) {
                ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analyzer ->
                        analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (delivered.get() || capturing.get() || mediaImage == null) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                            scanner.process(input)
                                .addOnSuccessListener { barcodes ->
                                    if (disposed || capturing.get()) return@addOnSuccessListener
                                    val value = if (explicit) {
                                        barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                                    } else {
                                        sightings.see(
                                            barcodes.filter { it.format in PRODUCT_BARCODE_FORMATS }
                                                .mapNotNull { it.rawValue },
                                            System.currentTimeMillis()
                                        )
                                    }
                                    if (value != null && delivered.compareAndSet(false, true)) {
                                        onBarcodeNow?.invoke(value)
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        }
                    }
            } else null

            runCatching {
                cameraProvider.unbindAll()
                // Prefers a back camera that can autofocus. Devices with only a front camera
                // (some tablets and Chromebooks) still report a camera, so they use it.
                val selector = cameraProvider.captureCameraSelector(allowFront = true) ?: error("No camera available")
                val camera = when {
                    analysis == null -> cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    // Barcode mode takes no photo: two use cases work on every phone.
                    explicit -> cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    // Some phones can't run three use cases at once; photos then work without
                    // auto-detect rather than the camera failing to open.
                    else -> runCatching {
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
                    }.getOrElse {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    }
                }
                val captureBound = cameraProvider.isBound(capture)
                flashCamera = camera.takeIf { it.cameraInfo.hasFlashUnit() }
                bindCount++
                capture.flashMode = if (flashCamera != null) flashMode else ImageCapture.FLASH_MODE_OFF
                imageCapture = capture.takeIf { captureBound }
                focus.attach(camera, preview, previewView)
            }.onFailure {
                error = cameraOpenError
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            disposed = true
            imageCapture = null
            flashCamera = null
            focus.detach()
            runCatching { cameraProviderFuture.get().unbindAll() }
            runCatching { scanner?.close() }
            analysisExecutor?.shutdown()
        }
    }

    // CameraX gives an active torch priority over photo flash. Keep FLASH_MODE_ON
    // as a capture fallback if the camera cannot turn on continuous lighting.
    val light = flashCamera
    val shownFlash = if (mode == FudCameraMode.BARCODE) {
        if (barcodeLightOn) CameraFlashMode.ON else CameraFlashMode.OFF
    } else selection()
    if (foodCamera && light != null && shownFlash == CameraFlashMode.ON) {
        LifecycleResumeEffect(light, bindCount, lifecycleOwner = lifecycleOwner) {
            light.cameraControl.enableTorch(true)
            onPauseOrDispose { light.cameraControl.enableTorch(false) }
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isCapturing) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            CameraFocusOverlay(focus = focus, enabled = !isCapturing)

            IconButton(
                onClick = onDismiss,
                enabled = !isCapturing,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(18.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close_camera), tint = Color.White)
            }

            error?.let {
                Text(
                    text = it,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 28.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            androidx.compose.runtime.SideEffect { capturing.set(isCapturing) }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Right above the shutter, in reach of the thumb. Beside it, long labels don't fit.
            if (light != null) {
                FlashButton(
                    flash = shownFlash,
                    enabled = !isCapturing,
                    onClick = { if (mode == FudCameraMode.BARCODE) barcodeLightOn = !barcodeLightOn else cycleFlash() },
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(Modifier.height(8.dp))
            }
            if (mode == FudCameraMode.BARCODE) {
                BarcodeModeHint()
            } else {
            val shutterLabel = stringResource(R.string.workout_exercise_take_photo)
            IconButton(
                onClick = {
                    val capture = imageCapture ?: return@IconButton
                    isCapturing = true
                    error = null
                    scope.launch {
                        // Lets autofocus settle, or scans the middle when it gave up (close-ups).
                        focus.prepareForCapture()
                        if (imageCapture !== capture) {
                            // The camera was closed or rebound while focusing.
                            focus.captureFinished()
                            isCapturing = false
                            return@launch
                        }
                        val dir = File(context.cacheDir, "in-app-camera").apply { mkdirs() }
                        val file = File(dir, "shot-${System.currentTimeMillis()}.jpg")
                        val output = ImageCapture.OutputFileOptions.Builder(file).build()
                        capture.flashMode = if (flashCamera != null) flashMode else ImageCapture.FLASH_MODE_OFF
                        previewView.display?.let { capture.targetRotation = it.rotation }
                        capture.takePicture(
                            output,
                            mainExecutor,
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    val bytes = runCatching { file.readBytes() }.getOrNull()
                                    runCatching { file.delete() }
                                    focus.captureFinished()
                                    isCapturing = false
                                    if (bytes != null && bytes.isNotEmpty()) {
                                        onCapture(bytes)
                                    } else {
                                        error = cameraSaveError
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    runCatching { file.delete() }
                                    focus.captureFinished()
                                    isCapturing = false
                                    error = cameraCaptureError
                                }
                            }
                        )
                    }
                },
                enabled = imageCapture != null && !isCapturing,
                modifier = Modifier
                    .semantics { contentDescription = shutterLabel }
                    .size(ShutterSize)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.95f))
                    .border(5.dp, AppColors.Calorie, CircleShape)
            ) {
                if (isCapturing) {
                    CircularProgressIndicator(
                        color = AppColors.Calorie,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(30.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.25f))
                    )
                }
            }
            }
            if (FudCameraRules.showsModeSwitcher(barcodeAvailable, autoDetect)) {
                Spacer(Modifier.height(18.dp))
                FudCameraModeSwitcher(
                    mode = mode,
                    enabled = !isCapturing,
                    onSelect = {
                        chosenMode = it
                        barcodeLightOn = selection() == CameraFlashMode.ON
                    }
                )
            }
            }

            if (barcode != null && barcode.showTip && !tipDismissed) {
                BarcodeTip(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 80.dp, start = 24.dp, end = 24.dp),
                    onDismiss = {
                        tipDismissed = true
                        barcode.onTipDismissed()
                    }
                )
            }
        }
    }
}

@Composable
private fun FlashButton(flash: CameraFlashMode, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val (icon, label) = when (flash) {
        CameraFlashMode.AUTO -> Icons.Filled.FlashAuto to R.string.fud_camera_flash_auto
        CameraFlashMode.ON -> Icons.Filled.FlashOn to R.string.fud_camera_flash_on
        CameraFlashMode.OFF -> Icons.Filled.FlashOff to R.string.fud_camera_flash_off
    }
    val on = flash == CameraFlashMode.ON
    val foreground = if (on) Color.Black else Color.White
    val modeText = stringResource(label)
    Row(
        modifier = modifier
            .clip(CircleShape)
            // Dark grey, so it looks like a button on the black strip under the preview too.
            .background(if (on) Color(0xFFFFCC00) else Color(0xFF333333).copy(alpha = 0.85f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { stateDescription = modeText }
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = stringResource(R.string.fud_camera_flash), tint = foreground)
        Text(modeText, color = foreground, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun FudCameraModeSwitcher(mode: FudCameraMode, enabled: Boolean, onSelect: (FudCameraMode) -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(
            FudCameraMode.PHOTO to R.string.fud_camera_mode_photo,
            FudCameraMode.BARCODE to R.string.fud_camera_mode_barcode
        ).forEach { (option, label) ->
            val selected = option == mode
            Text(
                text = stringResource(label),
                color = if (selected) Color.Black else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .semantics { this.selected = selected }
                    .clickable(enabled = enabled && !selected, role = Role.Tab) { onSelect(option) }
                    .padding(horizontal = 20.dp, vertical = 9.dp)
            )
        }
    }
}

/** Takes the shutter's place and height, so the Flash button above doesn't move. */
@Composable
private fun BarcodeModeHint() {
    Row(
        modifier = Modifier
            .heightIn(min = ShutterSize)
            .clip(RoundedCornerShape(AppLayout.CardCorner))
            .background(Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.QrCodeScanner,
            contentDescription = null,
            tint = AppColors.Calorie,
            modifier = Modifier.size(34.dp)
        )
        Text(
            stringResource(R.string.fud_camera_barcode_hint),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun BarcodeTip(modifier: Modifier, onDismiss: () -> Unit) {
    Column(
        modifier = modifier
            .widthIn(max = 420.dp)
            .clip(RoundedCornerShape(AppLayout.CardCorner))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 6.dp)
    ) {
        Text(
            stringResource(R.string.fud_camera_tip_title),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        listOf(R.string.fud_camera_tip_switch, R.string.fud_camera_tip_auto_detect).forEach { line ->
            Text(
                stringResource(line),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(end = 8.dp, bottom = 4.dp)
            )
        }
        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.fud_camera_tip_dismiss), color = AppColors.Calorie, fontWeight = FontWeight.SemiBold)
        }
    }
}
