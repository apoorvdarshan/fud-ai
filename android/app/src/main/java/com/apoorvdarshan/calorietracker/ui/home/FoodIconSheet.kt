package com.apoorvdarshan.calorietracker.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEmoji
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Changes what stands for a food on its edit page: an emoji from the grid, one typed on the
 * keyboard, or a photo. iOS has the same page in Views/FoodIconPicker.swift. It stays in the
 * composition while [shown] is false, as the camera and photo picker answer after it closed.
 */
@Composable
internal fun FoodIconChooser(
    shown: Boolean,
    selected: String?,
    container: AppContainer,
    onEmoji: (String) -> Unit,
    onPhoto: (ByteArray) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loadFailed = stringResource(R.string.food_photo_load_failed)
    var showCamera by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { ContentUriBytes.readBounded(context.applicationContext.contentResolver, uri) }.getOrNull()
                    ?.takeIf { decodeAddedPhoto(it) != null }
            }
            if (bytes != null) onPhoto(bytes) else Toast.makeText(context, loadFailed, Toast.LENGTH_LONG).show()
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showCamera = true
    }

    if (shown) {
        FoodIconSheet(
            selected = selected,
            container = container,
            onEmoji = {
                onDismiss()
                onEmoji(it)
            },
            onCamera = {
                onDismiss()
                val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                if (allowed == PackageManager.PERMISSION_GRANTED) showCamera = true
                else cameraPermission.launch(Manifest.permission.CAMERA)
            },
            onLibrary = {
                onDismiss()
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = onDismiss
        )
    }

    if (showCamera) {
        FoodCameraDialog(
            prefs = container.prefs,
            barcodeAvailable = false,
            onCapture = { bytes ->
                showCamera = false
                onPhoto(bytes)
            },
            onBarcode = {},
            onDismiss = { showCamera = false }
        )
    }
}

/** A photo added on the edit page, at the size its photo strip shows. */
internal fun decodeAddedPhoto(bytes: ByteArray): Bitmap? =
    runCatching { FoodImageDecoder.decode(bytes, ADDED_PHOTO_MAX_DIMENSION) }.getOrNull()

private const val ADDED_PHOTO_MAX_DIMENSION = 1440

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoodIconSheet(
    selected: String?,
    container: AppContainer,
    onEmoji: (String) -> Unit,
    onCamera: () -> Unit,
    onLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    val emojis by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.Default) { container.foodEmojis.emojis }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Text(
            stringResource(R.string.food_icon_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(48.dp),
            contentPadding = PaddingValues(start = AppLayout.SideMargin, end = AppLayout.SideMargin, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SheetSectionHeader(stringResource(R.string.context_note_add_photo))
                    SheetPillCard {
                        SheetActionRow(stringResource(R.string.home_menu_camera), Icons.Filled.CameraAlt, onClick = onCamera)
                        SheetHairline()
                        SheetActionRow(stringResource(R.string.quick_action_photos), Icons.Filled.PhotoLibrary, onClick = onLibrary)
                    }
                    SheetSectionHeader(stringResource(R.string.food_icon_choose))
                    FudGlassTextField(
                        value = typed,
                        onValueChange = { text ->
                            typed = text
                            FoodEmoji.last(text)?.let(onEmoji)
                        },
                        placeholder = stringResource(R.string.food_icon_type),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("food.icon.typed")
                    )
                }
            }
            items(emojis, key = { it }) { emoji ->
                val isSelected = emoji == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(AppLayout.FieldCorner))
                        .background(if (isSelected) AppColors.Calorie.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable(role = Role.Button) { onEmoji(emoji) }
                        .semantics { this.selected = isSelected }
                ) {
                    Text(emoji, fontSize = 28.sp)
                }
            }
        }
    }
}
