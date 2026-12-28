package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.components.rememberNoteDictation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Whether the photo review can send its photos for analysis. Hosted AI refuses more than its
 * limit, so an oversized set (a restored draft, or one that grew before AI Access changed) waits
 * in the review until photos are removed, instead of being cleared and then failing (#801).
 * With the user's own key an over-limit set can still go to an image fallback without a limit
 * (#712), so it isn't held back.
 */
internal fun canAnalyzeMealPhotos(count: Int, limit: Int, hostedLimit: Boolean): Boolean =
    count > 0 && !(hostedLimit && count > limit)

/**
 * Whether a photo limit message names hosted AI ("Hosted AI accepts up to 3 photos per
 * request."). That string says 3, so only while the free scans' limit is in force: with Plus
 * or Pro hosted AI takes the usual ten, and the general note states its number (#801).
 */
internal fun namesHostedFreeScanLimit(hostedLimit: Boolean, limit: Int): Boolean =
    hostedLimit && limit == HostedAiConstants.FREE_SCAN_MAX_IMAGES

/** Camera review step. Photos stay as ordered independent byte arrays; the
 * optional note and complete photo set are sent as one meal request.
 * [hostedPhotoLimit]: hosted AI sets [photoLimit], so the note names it instead
 * of the user's own AI setup (#801). The note shows only below the usual ten,
 * so with hosted AI only on the free scans. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiPhotoCaptureSheet(
    container: AppContainer,
    imageBytesList: List<ByteArray>,
    addsFromLibrary: Boolean,
    photoLimit: Int = 10,
    hostedPhotoLimit: Boolean = false,
    onAddPhoto: () -> Unit,
    onRemove: (Int) -> Unit,
    onAnalyze: (String?, Boolean) -> Unit,
    onDismiss: () -> Unit,
    isBusy: Boolean = false,
    note: String = "",
    onNoteChange: (String) -> Unit = {},
    progressiveMeal: Boolean = false,
    onProgressiveMealChange: (Boolean) -> Unit = {}
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showProgressiveInfo by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        val dictation = rememberNoteDictation(container, note, onNoteChange)
        SheetReviewToolbar(
            title = stringResource(R.string.context_note_photos_title),
            primaryLabel = stringResource(R.string.action_analyze),
            // A hosted set over the limit stays here until photos are removed; the count
            // and the hosted note below say why (#801).
            primaryEnabled = !isBusy && !dictation.busy &&
                canAnalyzeMealPhotos(imageBytesList.size, photoLimit, hostedPhotoLimit),
            onCancel = onDismiss,
            onPrimary = {
                onAnalyze(
                    note.takeIf { it.isNotBlank() },
                    progressiveMeal && imageBytesList.size > 1
                )
            }
        )

        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin + AppLayout.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                Text(
                    stringResource(R.string.context_note_photo_count_format, imageBytesList.size, photoLimit),
                    fontSize = 13.sp,
                    color = sheetGrey
                )
            }

            if (photoLimit < AIProvider.DEFAULT_MEAL_PHOTO_LIMIT) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin + AppLayout.CardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = sheetGrey,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        if (namesHostedFreeScanLimit(hostedPhotoLimit, photoLimit)) {
                            stringResource(R.string.hosted_error_too_many_images)
                        } else {
                            stringResource(R.string.ai_photo_limit_note, photoLimit)
                        },
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = sheetGrey,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = AppLayout.SideMargin)
            ) {
                itemsIndexed(imageBytesList, key = { index, bytes -> "$index-${bytes.size}" }) { index, bytes ->
                    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, bytes) {
                        value = withContext(Dispatchers.IO) {
                            FoodImageDecoder.decode(bytes, 720)
                        }
                    }
                    Box {
                        if (bitmap != null) {
                            androidx.compose.foundation.Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = stringResource(R.string.cd_meal_photo, index + 1),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 240.dp, height = 260.dp)
                                    .clip(RoundedCornerShape(AppLayout.CardCorner))
                            )
                        }
                        SheetPhotoRemoveButton(
                            stringResource(R.string.cd_remove_photo),
                            { onRemove(index) },
                            Modifier.align(Alignment.TopEnd),
                            enabled = !isBusy
                        )
                        SheetPhotoTag(
                            stringResource(R.string.cd_meal_photo, index + 1),
                            Modifier.align(Alignment.BottomStart)
                        )
                    }
                }
            }

            if (imageBytesList.size < photoLimit) {
                AppSecondaryButton(
                    stringResource(if (addsFromLibrary) R.string.context_note_add_photos else R.string.context_note_add_photo),
                    onAddPhoto,
                    Modifier.padding(horizontal = AppLayout.SideMargin),
                    enabled = !isBusy && !dictation.busy,
                    icon = if (addsFromLibrary) Icons.Filled.PhotoLibrary else Icons.Filled.CameraAlt
                )
            }

            AppCard(Modifier.padding(horizontal = AppLayout.SideMargin)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.progressive_meal_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            IconButton(
                                onClick = { showProgressiveInfo = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = stringResource(R.string.progressive_meal_info_title),
                                    tint = sheetGrey,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.progressive_meal_description),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = sheetGrey
                        )
                    }
                    GlassSwitch(
                        checked = progressiveMeal,
                        onCheckedChange = onProgressiveMealChange,
                        enabled = imageBytesList.size > 1
                    )
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetSectionHeader(stringResource(R.string.context_note_analysis_section))
                SheetNoteField(note, onNoteChange, stringResource(R.string.context_note_analysis_placeholder), dictation)
            }
        }
    }

    if (showProgressiveInfo) {
        GlassAlertDialog(
            onDismissRequest = { showProgressiveInfo = false },
            title = { Text(stringResource(R.string.progressive_meal_info_title)) },
            text = { Text(stringResource(R.string.progressive_meal_info_body)) },
            confirmButton = {
                TextButton(onClick = { showProgressiveInfo = false }) {
                    Text(stringResource(R.string.action_done))
                }
            }
        )
    }
}
