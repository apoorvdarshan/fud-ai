package com.apoorvdarshan.calorietracker.ui.components

/** What the food camera is pointed at. */
enum class FudCameraMode { PHOTO, BARCODE }

/**
 * The food camera's Photo / Barcode rules, kept free of Android so they can be tested.
 *
 * [barcodeAvailable] is false for cameras that only take a photo (coach, exercises, a label shot
 * for a barcode that was not found, extra photos for a meal already started).
 */
object FudCameraRules {
    /** The switcher is not needed when the camera already watches for barcodes in Photo mode. */
    fun showsModeSwitcher(barcodeAvailable: Boolean, autoDetect: Boolean): Boolean =
        barcodeAvailable && !autoDetect

    /** With auto-detect on there is no Barcode mode to be in. */
    fun effectiveMode(mode: FudCameraMode, barcodeAvailable: Boolean, autoDetect: Boolean): FudCameraMode =
        if (!barcodeAvailable || autoDetect) FudCameraMode.PHOTO else mode

    fun watchesForBarcodes(mode: FudCameraMode, barcodeAvailable: Boolean, autoDetect: Boolean): Boolean =
        barcodeAvailable && (autoDetect || mode == FudCameraMode.BARCODE)

    /** Shown once, and only where it applies: someone using auto-detect does not need it. */
    fun showsTip(barcodeAvailable: Boolean, autoDetect: Boolean, tipSeen: Boolean): Boolean =
        barcodeAvailable && !autoDetect && !tipSeen
}

/**
 * Decides when a barcode seen while taking a photo is "clearly seen": the same value in
 * [required] analysed frames within [windowMillis]. One stray read of a pattern on a plate or a
 * menu should not take someone out of the photo they were framing.
 */
class BarcodeSightings(private val required: Int = 3, private val windowMillis: Long = 1_500) {
    private var value: String? = null
    private var firstSeenAt = 0L
    private var count = 0

    /** Feeds one analysed frame's product barcodes; returns the barcode once it is clearly seen. */
    fun see(values: List<String>, nowMillis: Long): String? {
        val seen = values.firstOrNull { it.isNotBlank() }?.trim()
        if (seen == null) {
            return null
        }
        if (seen != value || nowMillis - firstSeenAt > windowMillis) {
            value = seen
            firstSeenAt = nowMillis
            count = 0
        }
        count++
        return if (count >= required) seen else null
    }
}
