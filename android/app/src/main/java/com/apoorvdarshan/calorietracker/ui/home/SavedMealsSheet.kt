package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.rememberFoodThumbnail
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class SavedTab { RECENTS, FREQUENT, FAVORITES }

/**
 * Direct Recent, Frequent, or Favorites destination opened from Reuse Meal.
 *
 * Layout:
 *   - selected destination as the inline title
 *   - per segment: Home's food rows in one card, with a plus instead of the time
 *   - destination-specific empty state
 *
 * Favorites segment additionally supports:
 *   - swipe-left to unfavorite
 *   - long-press the drag handle and slide vertically to reorder (mirrors iOS
 *     EditButton + .onMove). Drag delta is converted to an index offset using
 *     a fixed row pitch — favorites lists are short so an estimated pitch is
 *     accurate enough.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedMealsSheet(
    container: AppContainer,
    tab: SavedTab,
    onDismiss: () -> Unit,
    onRelogEntry: (FoodEntry) -> Unit,
    /** Home shows the row that opens repeating foods (#805); picking an ingredient does not. */
    showRepeating: Boolean = false
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Favorites are a reactive Flow now (ordered list of FoodEntry copies),
    // so the UI updates as soon as toggleFavorite/moveFavorite writes back.
    val favorites by container.foodRepository.favorites.collectAsState(initial = emptyList())
    val favKeys by container.foodRepository.favoriteKeys.collectAsState(initial = emptySet())

    var searchQuery by remember { mutableStateOf("") }
    val isSearching = searchQuery.isNotBlank()
    // The foods to search, prepared off the main thread. Null until they are ready.
    val history by remember(tab) {
        val repository = container.foodRepository
        when (tab) {
            SavedTab.RECENTS -> repository.loggedEntries.map { FoodHistory.recent(it) }
            SavedTab.FREQUENT -> repository.loggedEntries.map { FoodHistory.frequent(it) }
            SavedTab.FAVORITES -> repository.favorites.map { FoodHistory.favorites(it) }
        }.flowOn(Dispatchers.Default)
    }.collectAsState(initial = null)
    // The rows on screen, which stay until those for the next letter are ready.
    var results by remember(tab) { mutableStateOf<FoodHistory.Results?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(history, searchQuery) {
        val found = history?.search(searchQuery) ?: return@LaunchedEffect
        // Results start at the first food, however far down the list was before.
        if (found.query != results?.query) listState.requestScrollToItem(0)
        results = found
    }

    // Run the legacy → ordered favorites migration once on mount so existing
    // users see their previous favorites in the new ordered list.
    LaunchedEffect(Unit) { container.foodRepository.migratedFavorites() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = AppLayout.SideMargin)
                .padding(bottom = 16.dp)
        ) {
            Text(
                stringResource(
                    when (tab) {
                        SavedTab.RECENTS -> R.string.saved_meals_tab_recents
                        SavedTab.FREQUENT -> R.string.saved_meals_tab_frequent
                        SavedTab.FAVORITES -> R.string.saved_meals_tab_favorites
                    }
                ),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            // Search only the directly selected Reuse Meal destination.
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.saved_meals_search_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = sheetGrey)
                },
                trailingIcon = if (isSearching) {
                    {
                        androidx.compose.material3.IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = null, tint = sheetGrey)
                        }
                    }
                } else null,
                shape = SheetFieldShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    unfocusedPlaceholderColor = sheetGrey,
                    focusedPlaceholderColor = sheetGrey,
                    cursorColor = AppColors.Calorie
                )
            )
            Spacer(Modifier.height(14.dp))
            if (showRepeating) {
                RepeatingFoodsEntryRow(container)
                Spacer(Modifier.height(14.dp))
            }

            val shown = results
            when {
                shown == null -> QuietProgress()
                // Drag-to-reorder is hidden during search since the
                // filtered indices don't map back to the unfiltered
                // favorites array — letting reorder run on a filtered
                // list would silently swap the wrong items.
                tab == SavedTab.FAVORITES && !isSearching && favorites.isNotEmpty() -> {
                    FavoritesReorderableList(
                        favorites = favorites,
                        imageStore = container.imageStore,
                        onTap = { entry -> onRelogEntry(entry); onDismiss() },
                        onRemove = { entry ->
                            scope.launch { container.foodRepository.toggleFavorite(entry) }
                        },
                        onMove = { from, to ->
                            scope.launch { container.foodRepository.moveFavorite(from, to) }
                        }
                    )
                }
                shown.foods.isEmpty() -> {
                    val searched = shown.query.isNotEmpty()
                    EmptyState(
                        icon = when {
                            searched -> Icons.Outlined.Search
                            tab == SavedTab.RECENTS -> Icons.Outlined.Schedule
                            tab == SavedTab.FREQUENT -> Icons.Outlined.Refresh
                            else -> Icons.Outlined.Favorite
                        },
                        text = stringResource(
                            when {
                                searched -> R.string.saved_meals_no_match
                                tab == SavedTab.FAVORITES -> R.string.saved_meals_no_favorites
                                else -> R.string.saved_meals_no_logs
                            }
                        )
                    )
                }
                else -> SavedList(shown.foods, listState) { food ->
                    SavedMealRow(
                        entry = food.entry,
                        isFavorite = food.entry.favoriteKey in favKeys,
                        subtitle = food.count?.let { stringResource(R.string.saved_meals_count_format, it) } ?: food.date,
                        imageStore = container.imageStore,
                        onClick = { onRelogEntry(food.entry); onDismiss() }
                    )
                }
            }
        }
    }
}

/** Stays empty at first, so a list that is ready in a moment never flashes a spinner. */
@Composable
private fun QuietProgress() {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        isSlow = true
    }
    Box(Modifier.fillMaxWidth().heightConstraint(), contentAlignment = Alignment.Center) {
        if (isSlow) CircularProgressIndicator(color = AppColors.Calorie)
    }
}

@Composable
private fun SavedList(
    foods: List<FoodHistory.Food>,
    listState: LazyListState,
    row: @Composable (FoodHistory.Food) -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightConstraint()
            .blockSheetDragAtLazyListEdges(listState)
    ) {
        itemsIndexed(items = foods, key = { _, food -> food.key }) { index, food ->
            // The rows read as one card.
            val top = if (index == 0) AppLayout.CardCorner else 0.dp
            val bottom = if (index == foods.lastIndex) AppLayout.CardCorner else 0.dp
            Column(
                Modifier
                    .clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (index > 0) Divider()
                row(food)
            }
        }
    }
}

/**
 * Favorites-only list with swipe-left-to-unfavorite and tap-based ↑/↓ reorder.
 *
 * The original drag-to-reorder using long-press + pointerInput was unreliable
 * because the favorites list lives inside a ModalBottomSheet (vertical drag
 * to dismiss) AND a verticalScroll Column — both compete for vertical pointer
 * events and would intermittently steal the drag. The native Android pattern
 * for manual list ordering (used by system Settings for default-app priority,
 * accessibility shortcut order, etc.) is per-row up/down arrow buttons; we
 * use that here.
 */
@Composable
private fun FavoritesReorderableList(
    favorites: List<FoodEntry>,
    imageStore: FoodImageStore,
    onTap: (FoodEntry) -> Unit,
    onRemove: (FoodEntry) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    val scrollState = rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .heightConstraint()
            .blockSheetDragAtScrollEdges(scrollState)
            .verticalScroll(scrollState)
    ) {
        AppCard(padding = PaddingValues(0.dp)) {
            favorites.forEachIndexed { idx, entry ->
                if (idx > 0) Divider()
                key(entry.favoriteKey) {
                    FavoriteSwipeToUnfavoriteRow(
                        entry = entry,
                        onUnfavorite = { onRemove(entry) }
                    ) {
                        SavedMealRow(
                            entry = entry,
                            isFavorite = true,
                            subtitle = null,
                            imageStore = imageStore,
                            onClick = { onTap(entry) },
                            trailing = {
                                MoveButtons(
                                    canMoveUp = idx > 0,
                                    canMoveDown = idx < favorites.size - 1,
                                    onMoveUp = { onMove(idx, idx - 1) },
                                    onMoveDown = { onMove(idx, idx + 1) }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteSwipeToUnfavoriteRow(
    entry: FoodEntry,
    onUnfavorite: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val triggerPx = with(density) { 120.dp.toPx() }
    var offsetPx by remember(entry.favoriteKey) { mutableFloatStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxSwipePx = with(density) { maxWidth.toPx() * 0.55f }
        Box(Modifier.fillMaxWidth()) {
            FavoriteUnfavoriteBackground(offsetPx)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(entry.favoriteKey, maxSwipePx) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-maxSwipePx, 0f)
                            },
                            onDragEnd = {
                                val finalOffset = offsetPx
                                offsetPx = 0f
                                if (finalOffset <= -triggerPx) onUnfavorite()
                            },
                            onDragCancel = {
                                offsetPx = 0f
                            }
                        )
                    }
            ) {
                content()
            }
        }
    }
}

@Composable
private fun Modifier.blockSheetDragAtLazyListEdges(listState: LazyListState): Modifier {
    val connection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val shouldBlock =
                    (available.y > 0f && !listState.canScrollBackward) ||
                    (available.y < 0f && !listState.canScrollForward)
                return if (shouldBlock) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldBlock =
                    (available.y > 0f && !listState.canScrollBackward) ||
                    (available.y < 0f && !listState.canScrollForward)
                return if (shouldBlock) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}

@Composable
private fun Modifier.blockSheetDragAtScrollEdges(scrollState: ScrollState): Modifier {
    val connection = remember(scrollState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val shouldBlock =
                    (available.y > 0f && scrollState.value <= 0) ||
                    (available.y < 0f && scrollState.value >= scrollState.maxValue)
                return if (shouldBlock) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldBlock =
                    (available.y > 0f && scrollState.value <= 0) ||
                    (available.y < 0f && scrollState.value >= scrollState.maxValue)
                return if (shouldBlock) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }
    return nestedScroll(connection)
}

/**
 * Native Android pattern for manual list reorder — small ↑/↓ arrow buttons
 * stacked vertically. The arrow at the boundary (top row's ↑, bottom row's ↓)
 * is dimmed and non-clickable.
 */
@Composable
private fun MoveButtons(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(
            Modifier
                .size(width = 32.dp, height = 28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (canMoveUp) sheetFill else Color.Transparent
                )
                .clickable(enabled = canMoveUp, onClick = onMoveUp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(R.string.cd_move_up),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canMoveUp) 0.75f else 0.18f),
                modifier = Modifier.size(20.dp)
            )
        }
        Box(
            Modifier
                .size(width = 32.dp, height = 28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (canMoveDown) sheetFill else Color.Transparent
                )
                .clickable(enabled = canMoveDown, onClick = onMoveDown),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cd_move_down),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canMoveDown) 0.75f else 0.18f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * iOS Mail-style trailing reveal: the Unfavorite panel is pinned to the
 * right edge and its width tracks the swipe distance, so only the area
 * that's been "revealed" by the foreground sliding left is tinted — the
 * still-visible portion of the row stays its normal color.
 */
@Composable
private fun BoxScope.FavoriteUnfavoriteBackground(offsetPx: Float) {
    if (offsetPx == 0f) {
        Box(Modifier.matchParentSize())
        return
    }
    val revealWidthPx = (-offsetPx).coerceAtLeast(0f)
    val revealWidthDp = with(LocalDensity.current) { revealWidthPx.toDp() }

    Box(Modifier.matchParentSize()) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(revealWidthDp)
                .background(AppColors.Calorie),
            contentAlignment = Alignment.Center
        ) {
            if (revealWidthPx > 24f) {
                Icon(Icons.Outlined.Favorite, contentDescription = stringResource(R.string.cd_unfavorite), tint = AppColors.OnCalorie)
            }
        }
    }
}

/**
 * Home's food row, with a plus instead of the time.
 * The optional [trailing] slot replaces the default "+ Log" button — the
 * Favorites tab uses it to inject a drag handle for reordering.
 */
@Composable
private fun SavedMealRow(
    entry: FoodEntry,
    isFavorite: Boolean,
    subtitle: String?,
    imageStore: FoodImageStore,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = DiaryRowPadding, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DiaryRowSpacing)
    ) {
        Thumbnail(emoji = entry.emoji, imageFilenames = entry.thumbnailImageFilenames, imageStore = imageStore)

        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    entry.name,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isFavorite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = AppColors.Calorie,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    energyText(entry.calories),
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie,
                    modifier = Modifier.alignByBaseline()
                )
                if (subtitle != null) {
                    Text("· $subtitle", fontSize = 12.sp, lineHeight = 16.sp, color = sheetGrey, modifier = Modifier.alignByBaseline())
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MacroAmount(stringResource(R.string.macro_abbrev_protein), entry.protein)
                MacroAmount(stringResource(R.string.macro_abbrev_carbs), entry.carbs)
                MacroAmount(stringResource(R.string.macro_abbrev_fat), entry.fat)
            }
        }

        if (trailing != null) {
            trailing()
        } else {
            Icon(
                Icons.Filled.AddCircle,
                contentDescription = stringResource(R.string.cd_log),
                tint = AppColors.Calorie,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/**
 * Prefers the saved food photo (via [imageStore]) over the emoji
 * fallback so logged entries with photos show their actual image — same as
 * iOS RecentsView's `entry.imageData` branch.
 */
@Composable
private fun Thumbnail(emoji: String?, imageFilenames: List<String>, imageStore: FoodImageStore) {
    val bitmap = rememberFoodThumbnail(imageStore, imageFilenames)

    Box(
        Modifier
            .size(DiaryIconColumn)
            .clip(SheetFieldShape)
            .background(
                if (bitmap == null && emoji == null) AppMeaning.Food.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            emoji != null -> Text(emoji, fontSize = 28.sp)
            else -> Icon(
                Icons.Filled.Restaurant,
                contentDescription = null,
                tint = AppMeaning.Food,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, text: String) {
    // The favourites text says what to do on its second line.
    val lines = text.split("\n", limit = 2)
    Box(Modifier.fillMaxWidth().heightConstraint()) {
        AppCard { AppEmptyState(icon, lines[0], message = lines.getOrNull(1)) }
    }
}

@Composable
private fun Modifier.heightConstraint(): Modifier = this.height(420.dp)
