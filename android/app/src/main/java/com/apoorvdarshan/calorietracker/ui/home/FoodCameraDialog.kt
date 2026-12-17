package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.ui.components.FudCameraBarcode
import com.apoorvdarshan.calorietracker.ui.components.FudCameraRules
import com.apoorvdarshan.calorietracker.ui.components.InAppCameraCaptureDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Outlives the camera: the tip is marked seen after the dialog has gone. */
private val tipScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * The camera for logging food: Photo, plus Barcode as a mode of the same camera.
 *
 * [barcodeAvailable] is false where a barcode makes no sense (a label photo for a barcode that
 * was not found, extra photos for a meal already started); it is then a plain photo camera.
 */
@Composable
fun FoodCameraDialog(
    prefs: PreferencesStore,
    barcodeAvailable: Boolean,
    onCapture: (ByteArray) -> Unit,
    onBarcode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val autoDetect by prefs.autoDetectBarcodes.collectAsState(initial = null)
    val tipSeen by prefs.fudCameraBarcodeTipSeen.collectAsState(initial = null)
    val tipShown = remember { AtomicBoolean(false) }
    val showTip = autoDetect != null && tipSeen != null &&
        FudCameraRules.showsTip(barcodeAvailable, autoDetect == true, tipSeen == true)
    if (showTip) tipShown.set(true)

    // Once shown, the tip is never shown again: closing the camera counts as having seen it.
    DisposableEffect(Unit) {
        onDispose {
            if (tipShown.get()) tipScope.launch { prefs.setFudCameraBarcodeTipSeen() }
        }
    }

    InAppCameraCaptureDialog(
        onCapture = onCapture,
        onDismiss = onDismiss,
        foodCamera = true,
        barcode = if (barcodeAvailable && autoDetect != null) {
            FudCameraBarcode(
                autoDetect = autoDetect == true,
                showTip = showTip,
                onTipDismissed = { tipScope.launch { prefs.setFudCameraBarcodeTipSeen() } },
                onBarcode = onBarcode
            )
        } else null
    )
}
