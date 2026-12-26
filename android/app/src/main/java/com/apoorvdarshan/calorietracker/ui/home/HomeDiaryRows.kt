package com.apoorvdarshan.calorietracker.ui.home

import android.text.BidiFormatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.formatFastingDuration
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FullScreenImageViewer
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.foodPhotoViewerInitialIndex
import com.apoorvdarshan.calorietracker.ui.components.rememberFoodThumbnailCandidate
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import com.apoorvdarshan.calorietracker.ui.util.gramsText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The card already has 16 dp outside and 14 dp inside. Leave 8 dp before the floating buttons.
private val diaryActionClearance = 58.dp

/** Water and fasts in the diary: an icon the size of a photo, a name, and the amount where a food shows its calories. */
@Composable
private fun DiaryIconRow(
    icon: ImageVector,
    color: Color,
    title: String,
    value: String,
    detail: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = DiaryRowPadding, vertical = 9.dp)
            .padding(end = diaryActionClearance),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DiaryRowSpacing)
    ) {
        Box(
            Modifier
                .size(DiaryIconColumn)
                .clip(RoundedCornerShape(AppLayout.FieldCorner))
                .background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    value,
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (detail != null) Text(
                    "· $detail",
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            extra()
        }
        if (onClick != null) Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun rememberClockFormatter(): DateTimeFormatter {
    val context = LocalContext.current
    return remember(context) {
        DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault()).withZone(ZoneId.systemDefault())
    }
}

@Composable
private fun ActiveFastingRow(session: FastingSession, onClick: () -> Unit) {
    var now by remember(session.id) { mutableStateOf(Instant.now()) }
    LaunchedEffect(session.id) {
        while (true) {
            delay(1_000)
            now = Instant.now()
        }
    }
    val elapsed = session.durationSeconds(now)
    DiaryIconRow(
        icon = Icons.Outlined.Timer,
        color = AppMeaning.Fasting,
        title = stringResource(R.string.fasting_in_progress),
        value = formatFastingDuration(elapsed),
        detail = stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
        onClick = onClick
    ) {
        SlantedSegmentBar(
            (elapsed.toFloat() / (session.goalMinutes * 60f)).coerceIn(0f, 1f),
            listOf(AppMeaning.Fasting),
            Modifier.padding(vertical = 4.dp),
            height = 6.dp, count = 16, track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
        )
        Text(
            stringResource(R.string.fasting_started_format, rememberClockFormatter().format(session.startedAt)),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompletedFastingRow(session: FastingSession, onClick: () -> Unit) {
    val clock = rememberClockFormatter()
    DiaryIconRow(
        icon = Icons.Outlined.Timer,
        color = AppMeaning.Fasting,
        title = stringResource(R.string.fasting_completed_format, formatFastingDuration(session.durationSeconds())),
        value = stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
        detail = session.endedAt?.let { "${clock.format(session.startedAt)} – ${clock.format(it)}" },
        onClick = onClick
    )
}

/**
 * Swipe-to-action wrapper around FoodRow.
 *
 * - Swipe right-to-left (trailing) past threshold → delete (mirrors iOS swipeActions
 *   trailing destructive button).
 * - Swipe left-to-right (leading) past threshold → toggle favorite (mirrors iOS
 *   .swipeActions secondary heart button).
 * - Tap → open EditFoodEntrySheet (matches iOS .onTapGesture).
 *
 * The dismiss state is reset on a no-confirm swing-back so partial swipes don't
 * leave the row stuck mid-flight when the user releases short of the threshold.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SwipeableFoodRow(
    entry: FoodEntry,
    isFavorite: Boolean,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {},
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val density = LocalDensity.current
    var offsetPx by remember(entry.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            if (!selectionMode) {
                SwipeBackground(offsetPx = offsetPx, isFavorite = isFavorite)
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(if (selectionMode) 0 else offsetPx.roundToInt(), 0) }
                    .then(
                        if (selectionMode) {
                            Modifier.clickable(onClick = onTap)
                        } else {
                            Modifier
                                .pointerInput(entry.id, swipe) {
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, swipe.limit)
                                        },
                                        onDragEnd = {
                                            val finalOffset = offsetPx
                                            offsetPx = 0f
                                            when {
                                                finalOffset <= -swipe.delete -> onDelete()
                                                finalOffset >= swipe.favorite -> onToggleFavorite()
                                            }
                                        },
                                        onDragCancel = {
                                            offsetPx = 0f
                                        }
                                    )
                                }
                                .combinedClickable(
                                    onClick = onTap,
                                    onLongClick = onLongPress
                                )
                        }
                    )
            ) {
                FoodRow(
                    entry = entry,
                    isFavorite = isFavorite,
                    compactMetadata = !selectionMode,
                    selectionMode = selectionMode,
                    selected = selected
                )
            }
        }
    }
}

@Composable
internal fun SwipeableWaterRow(
    entry: WaterEntry,
    unit: WaterUnit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    var offsetPx by remember(entry.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            SwipeBackground(offsetPx = offsetPx, isFavorite = false)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(entry.id, swipe) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, 0f)
                            },
                            onDragEnd = {
                                val shouldDelete = offsetPx <= -swipe.delete
                                offsetPx = 0f
                                if (shouldDelete) onDelete()
                            },
                            onDragCancel = { offsetPx = 0f }
                        )
                    }
            ) {
                WaterLogRow(entry = entry, unit = unit)
            }
        }
    }
}

@Composable
internal fun SwipeableFastingRow(
    session: FastingSession,
    onTap: () -> Unit,
    onDelete: () -> Unit
) {
    if (session.isActive) {
        ActiveFastingRow(session = session, onClick = onTap)
        return
    }

    val density = LocalDensity.current
    var offsetPx by remember(session.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            SwipeBackground(offsetPx = offsetPx, isFavorite = false)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(session.id, swipe) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, 0f)
                            },
                            onDragEnd = {
                                val shouldDelete = offsetPx <= -swipe.delete
                                offsetPx = 0f
                                if (shouldDelete) onDelete()
                            },
                            onDragCancel = { offsetPx = 0f }
                        )
                    }
            ) {
                CompletedFastingRow(session = session, onClick = onTap)
            }
        }
    }
}

internal data class DiarySwipeThresholds(val limit: Float, val favorite: Float, val delete: Float)

/** Keep the old distances on wide layouts and leave room to trigger either action on the narrow rail layout. */
internal fun diarySwipeThresholds(widthPx: Float, favoritePx: Float, deletePx: Float) = DiarySwipeThresholds(
    limit = widthPx * 0.72f,
    favorite = minOf(favoritePx, widthPx * 0.44f),
    delete = minOf(deletePx, widthPx * 0.60f)
)

@Composable
private fun BoxScope.SwipeBackground(offsetPx: Float, isFavorite: Boolean) {
    if (offsetPx == 0f) {
        Box(Modifier.matchParentSize())
        return
    }
    val (bg, icon, label) = if (offsetPx < 0f) {
        Triple(
            Color(0xFFD32F2F),
            Icons.Filled.Delete,
            stringResource(R.string.home_swipe_delete)
        )
    } else {
        Triple(
            AppColors.Calorie,
            if (isFavorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite,
            if (isFavorite) stringResource(R.string.home_swipe_unfavorite) else stringResource(R.string.home_swipe_favorite)
        )
    }
    // iOS Mail-style trailing reveal: paint only the area the foreground has
    // moved out of, pinned to the matching edge. Width = absolute offset.
    val widthPx = kotlin.math.abs(offsetPx)
    val widthDp = with(LocalDensity.current) { widthPx.toDp() }
    val alignment = if (offsetPx < 0f) Alignment.CenterEnd else Alignment.CenterStart

    Box(Modifier.matchParentSize()) {
        Box(
            Modifier
                .align(alignment)
                .fillMaxHeight()
                .width(widthDp)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            if (widthPx > 24f) {
                Icon(icon, contentDescription = label, tint = if (offsetPx < 0f) Color.White else AppColors.OnCalorie)
            }
        }
    }
}

@Composable
private fun WaterLogRow(entry: WaterEntry, unit: WaterUnit) {
    val clock = rememberClockFormatter()
    DiaryIconRow(
        icon = Icons.Filled.WaterDrop,
        color = AppMeaning.Water,
        title = stringResource(R.string.water),
        value = unit.format(entry.milliliters),
        detail = remember(entry, clock) {
            // Wrapped, so a Latin app name doesn't pull an Arabic time apart.
            val source = entry.source?.let { BidiFormatter.getInstance().unicodeWrap(it) }
            listOfNotNull(source, clock.format(entry.date)).joinToString(" · ")
        },
        modifier = Modifier.testTag("diary.water.${entry.id}")
    )
}

@Composable
internal fun FoodRow(
    entry: FoodEntry,
    isFavorite: Boolean = false,
    compactMetadata: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false
) {
    val ctx = LocalContext.current
    val timeFmt = rememberClockFormatter()
    val container = (ctx.applicationContext as com.apoorvdarshan.calorietracker.FudAIApp).container
    val scope = rememberCoroutineScope()
    val hasPhotos = entry.allImageFilenames.isNotEmpty()
    val thumbnail = rememberFoodThumbnailCandidate(container.imageStore, entry.thumbnailImageFilenames)
    val bitmap = thumbnail?.second
    var previewPhotos by remember { mutableStateOf<Pair<List<android.graphics.Bitmap>, Int>?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    val time = timeFmt.format(entry.timestamp).lowercase()
    val density = LocalDensity.current
    Row(
        Modifier
            .testTag("diary.food.${entry.id}")
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .then(if (selected) Modifier.background(AppColors.Calorie.copy(alpha = 0.1f)) else Modifier)
            .padding(horizontal = DiaryRowPadding, vertical = 9.dp)
            .padding(end = if (compactMetadata) diaryActionClearance else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DiaryRowSpacing)
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier.size(26.dp)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                Modifier
                    .size(DiaryIconColumn)
                    .testTag("diary.food.${entry.id}.thumbnail")
                    .clip(RoundedCornerShape(AppLayout.FieldCorner))
                    .background(
                        if (bitmap == null && entry.emoji == null) AppMeaning.Food.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                    )
                    .then(
                        if (hasPhotos && !selectionMode) {
                            Modifier.clickable {
                                scope.launch {
                                    isLoadingPreview = true
                                    val loaded = withContext(Dispatchers.IO) {
                                        entry.allImageFilenames.mapNotNull { filename ->
                                            container.imageStore.loadForViewer(filename)?.let { filename to it }
                                        }
                                    }
                                    isLoadingPreview = false
                                    if (loaded.isNotEmpty()) {
                                        val initialIndex = foodPhotoViewerInitialIndex(
                                            loaded.map { (filename, _) -> filename },
                                            thumbnail?.first
                                        )
                                        previewPhotos = loaded.map { (_, photo) -> photo } to initialIndex
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    bitmap != null -> androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_view_full_photo),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    entry.emoji != null -> Text(entry.emoji ?: "", fontSize = with(density) { 28.dp.toSp() })
                    else -> Icon(
                        Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = AppMeaning.Food,
                        modifier = Modifier.size(26.dp)
                    )
                }
                if (entry.allImageFilenames.size > 1) {
                    Text(
                        "+${entry.allImageFilenames.size - 1}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
            // Never wider than the photo, so every row's text starts at the same place.
            if (compactMetadata) Text(
                time,
                modifier = Modifier.width(DiaryIconColumn),
                autoSize = TextAutoSize.StepBased(with(density) { 8.dp.toSp() }, 12.sp, 0.5.sp),
                lineHeight = with(density) { minOf(16.sp.toDp(), 20.dp).toSp() },
                textAlign = TextAlign.Center,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Home puts the time under the thumbnail to keep serving details near the leading edge.
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        entry.name,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isFavorite) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = stringResource(R.string.cd_favorited),
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (!compactMetadata) Text(
                    time,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    energyText(entry.calories),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
                val serving = entry.servingSizeGrams?.takeIf { it > 0 }?.let { gramsText(it) } ?: run {
                    val quantity = ServingUnitOption.formatQuantity(entry.reviewServingReference)
                    "$quantity ${stringResource(R.string.sheet_serving)}"
                }
                Text(
                    "· $serving",
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MacroAmount(stringResource(R.string.macro_abbrev_protein), entry.protein)
                MacroAmount(stringResource(R.string.macro_abbrev_carbs), entry.carbs)
                MacroAmount(stringResource(R.string.macro_abbrev_fat), entry.fat)
            }
        }
    }
    if (isLoadingPreview) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
            }
        }
    }
    previewPhotos?.let { (bitmaps, index) ->
        FullScreenImageViewer(
            bitmaps = bitmaps,
            initialIndex = index,
            onDismiss = { previewPhotos = null }
        )
    }
}

@Composable
internal fun MacroAmount(label: String, value: Double) = Text(
    "$label ${gramsText(value)}",
    fontSize = 12.sp,
    lineHeight = 16.sp,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)
