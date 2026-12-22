package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.outlined.Circle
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.apoorvdarshan.calorietracker.ui.components.FullScreenImageViewer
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

@Composable
private fun ActiveFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onClick: () -> Unit
) {
    var now by remember(session.id) { mutableStateOf(Instant.now()) }
    LaunchedEffect(session.id) {
        while (true) {
            delay(1_000)
            now = Instant.now()
        }
    }
    val elapsed = session.durationSeconds(now)
    val progress = (elapsed.toFloat() / (session.goalMinutes * 60f)).coerceIn(0f, 1f)
    val context = LocalContext.current
    val timeFormatter = remember(context) {
        DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.035f))
                ),
                rowShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .padding(end = diaryActionClearance)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FastingEmojiTile()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.fasting_in_progress), fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.fasting_started_format, timeFormatter.format(session.startedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatFastingDuration(elapsed),
                    color = AppColors.Calorie,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
        }
        Spacer(Modifier.height(9.dp))
        SlantedSegmentBar(progress, AppColors.CalorieGradientColors, height = 7.dp, count = 16)
    }
}

@Composable
private fun CompletedFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val timeFormatter = remember(context) {
        DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.035f))
                ),
                rowShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .padding(end = diaryActionClearance),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FastingEmojiTile()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.fasting_completed_format, formatFastingDuration(session.durationSeconds())),
                fontWeight = FontWeight.SemiBold
            )
            session.endedAt?.let { endedAt ->
                Text(
                    "${timeFormatter.format(session.startedAt)} – ${timeFormatter.format(endedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
        }
        Text(
            stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
        )
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
    }
}

@Composable
private fun FastingEmojiTile() {
    Box(
        Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = "⏳", fontSize = 28.sp)
    }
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
    rowShape: RoundedCornerShape,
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
                    rowShape = rowShape,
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
    rowShape: RoundedCornerShape,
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
                WaterLogRow(entry = entry, unit = unit, rowShape = rowShape)
            }
        }
    }
}

@Composable
internal fun SwipeableFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onTap: () -> Unit,
    onDelete: () -> Unit
) {
    if (session.isActive) {
        ActiveFastingRow(session = session, rowShape = rowShape, onClick = onTap)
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
                CompletedFastingRow(session = session, rowShape = rowShape, onClick = onTap)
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
                Icon(icon, contentDescription = label, tint = Color.White)
            }
        }
    }
}

@Composable
private fun WaterLogRow(
    entry: WaterEntry,
    unit: WaterUnit,
    rowShape: RoundedCornerShape
) {
    val ctx = LocalContext.current
    val time = remember(entry.date, ctx) {
        DateTimeFormatter
            .ofPattern(clockTimePattern(ctx), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(entry.date)
    }

    Row(
        Modifier
            .testTag("diary.water.${entry.id}")
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .background(AppColors.Calorie.copy(alpha = 0.025f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.035f),
                        AppColors.Calorie.copy(alpha = 0.07f)
                    )
                ),
                rowShape
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "💧",
                fontSize = 28.sp
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.water),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                time,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
            )
        }
        Text(
            unit.format(entry.milliliters),
            modifier = Modifier.padding(end = diaryActionClearance),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.Calorie
        )
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
internal fun FoodRow(
    entry: FoodEntry,
    isFavorite: Boolean = false,
    rowShape: RoundedCornerShape = RoundedCornerShape(22.dp),
    compactMetadata: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false
) {
    val ctx = LocalContext.current
    val timeFmt = remember(ctx) {
        DateTimeFormatter.ofPattern(clockTimePattern(ctx), Locale.getDefault()).withZone(ZoneId.systemDefault())
    }
    val container = (ctx.applicationContext as com.apoorvdarshan.calorietracker.FudAIApp).container
    val scope = rememberCoroutineScope()
    val hasPhotos = entry.allImageFilenames.isNotEmpty()
    val thumbnail = rememberFoodThumbnailCandidate(container.imageStore, entry.thumbnailImageFilenames)
    val bitmap = thumbnail?.second
    var previewPhotos by remember { mutableStateOf<Pair<List<android.graphics.Bitmap>, Int>?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    val time = timeFmt.format(entry.timestamp).lowercase()
    val largeText = compactMetadata && LocalDensity.current.fontScale > 1.15f
    Row(
        Modifier
            .testTag("diary.food.${entry.id}")
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .background(
                if (selected) AppColors.Calorie.copy(alpha = 0.12f)
                else AppColors.Calorie.copy(alpha = 0.025f)
            )
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.035f),
                        AppColors.Calorie.copy(alpha = 0.07f)
                    )
                ),
                rowShape
            )
            .padding(horizontal = if (largeText) 10.dp else 14.dp, vertical = if (compactMetadata) 9.dp else 12.dp)
            .padding(end = if (compactMetadata) diaryActionClearance else 0.dp),
        verticalAlignment = if (compactMetadata) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(if (largeText) 8.dp else 12.dp)
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier
                    .padding(top = 28.dp)
                    .size(26.dp)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                Modifier
                    .size(if (largeText) 48.dp else if (compactMetadata) 56.dp else 76.dp)
                    .testTag("diary.food.${entry.id}.thumbnail")
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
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
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                    )
                    entry.emoji != null -> Text(entry.emoji ?: "", fontSize = if (largeText) 28.sp else 36.sp)
                    else -> Icon(
                        Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = AppColors.Calorie,
                        modifier = Modifier.size(28.dp)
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
            if (compactMetadata) Text(
                time,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            Modifier.weight(1f).padding(top = if (compactMetadata) 0.dp else 2.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMetadata) 4.dp else 6.dp)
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
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(if (largeText) 3.dp else 5.dp)) {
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
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            // Macro pills (P / C / F) — tinted dark capsules with gray text.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                MacroChip(stringResource(R.string.macro_abbrev_protein), entry.protein)
                MacroChip(stringResource(R.string.macro_abbrev_carbs), entry.carbs)
                MacroChip(stringResource(R.string.macro_abbrev_fat), entry.fat)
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
private fun MacroChip(label: String, value: Double) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(AppColors.Calorie.copy(alpha = 0.10f))
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            "$label ${gramsText(value)}",
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}
