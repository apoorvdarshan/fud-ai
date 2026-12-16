package com.apoorvdarshan.calorietracker.ui.wrapped

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedCard
import com.apoorvdarshan.calorietracker.ui.components.hasLegacyStoragePermission
import java.io.File
import java.io.FileOutputStream

/** Saved and shared cards: 1080 x 1920 PNG, the card without the story's buttons. */
internal object WrappedImages {
    const val WIDTH = 1080
    const val HEIGHT = 1920

    /** The card is laid out 400 dp wide, so every phone exports the same picture. */
    private const val LAYOUT_WIDTH_DP = 400f

    enum class SaveResult { Saved, PermissionDenied, Failed }

    fun fileName(card: WrappedCard) = "fud-ai-wrapped-2026-" + card.name.lowercase().replace('_', '-') + ".png"

    /** Plain ARGB copy at exactly 1080 x 1920 (the capture may be a hardware bitmap). */
    fun normalize(bitmap: Bitmap): Bitmap {
        val software = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        return if (software.width == WIDTH && software.height == HEIGHT) software
        else Bitmap.createScaledBitmap(software, WIDTH, HEIGHT, true)
    }

    fun needsLegacyPermission(context: Context): Boolean = !hasLegacyStoragePermission(context)

    /** Into Pictures/Fud AI: MediaStore needs no permission from Android 10 on. */
    /**
     * Ends a MediaStore save: a row still pending stays hidden from the gallery, so the save
     * only counts when publishing it ([publish] returns the rows changed) changed a row; else
     * the pending row is removed and the save failed.
     */
    internal fun publishOrDiscard(publish: () -> Int, discard: () -> Unit): SaveResult {
        val published = runCatching(publish).getOrDefault(0)
        if (published > 0) return SaveResult.Saved
        runCatching(discard)
        return SaveResult.Failed
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, name: String): SaveResult {
        val folder = context.getString(R.string.gallery_folder_name)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return SaveResult.Failed
                val wrote = runCatching {
                    resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true
                }.getOrDefault(false)
                if (!wrote) {
                    runCatching { resolver.delete(uri, null, null) }
                    return SaveResult.Failed
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                publishOrDiscard(
                    publish = { resolver.update(uri, values, null, null) },
                    discard = { resolver.delete(uri, null, null) }
                )
            }.getOrDefault(SaveResult.Failed)
        } else {
            if (!hasLegacyStoragePermission(context)) return SaveResult.PermissionDenied
            runCatching {
                @Suppress("DEPRECATION")
                val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), folder)
                if (!directory.exists() && !directory.mkdirs()) return SaveResult.Failed
                val file = File(directory, name)
                FileOutputStream(file).use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) return SaveResult.Failed }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
                SaveResult.Saved
            }.getOrDefault(SaveResult.Failed)
        }
    }

    /** Writes the image to the app's cache and returns the share sheet for it. */
    fun shareIntent(context: Context, bitmap: Bitmap, name: String, title: String): Intent? = runCatching {
        val directory = File(context.cacheDir, "wrapped").apply { mkdirs() }
        directory.listFiles()?.forEach { it.delete() }
        val file = File(directory, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }.getOrNull()

    /** Lays the card out with a density that makes it exactly 1080 x 1920 pixels. */
    fun exportDensity(): Density = Density(density = WIDTH / LAYOUT_WIDTH_DP, fontScale = 1f)
}

/**
 * Draws [card] off screen at 1080 x 1920 into a graphics layer (never shown), then hands the
 * picture over. The card is still and carries the footer.
 */
@Composable
internal fun WrappedExportCapture(card: WrappedCard, data: WrappedData, onCaptured: (Bitmap?) -> Unit) {
    val layer = rememberGraphicsLayer()
    val density = WrappedImages.exportDensity()
    Box(Modifier.size(0.dp).wrapContentSize(Alignment.TopStart, unbounded = true)) {
        CompositionLocalProvider(LocalDensity provides density) {
            val width = with(density) { WrappedImages.WIDTH.toDp() }
            val height = with(density) { WrappedImages.HEIGHT.toDp() }
            Box(
                Modifier
                    .requiredSize(width, height)
                    .drawWithContent { layer.record { this@drawWithContent.drawContent() } }
            ) {
                WrappedCardView(
                    card = card,
                    data = data,
                    animate = false,
                    contentPadding = if (card == WrappedCard.SUMMARY) PaddingValues(top = 44.dp, bottom = 32.dp) else PaddingValues(top = 72.dp, bottom = 96.dp),
                    export = true
                )
            }
        }
    }
    LaunchedEffect(card) {
        // Two frames: one to lay out and draw, one so the recording is complete.
        withFrameNanos { }
        withFrameNanos { }
        val bitmap = runCatching { WrappedImages.normalize(layer.toImageBitmap().asAndroidBitmap()) }.getOrNull()
        onCaptured(bitmap)
    }
}

