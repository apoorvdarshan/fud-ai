@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.apoorvdarshan.calorietracker.ui.workouts

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.scrollableArea
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.data.ExerciseSort
import com.apoorvdarshan.calorietracker.data.ExerciseVisual
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.UserExercise
import com.apoorvdarshan.calorietracker.models.WorkoutSplitGroup
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import com.apoorvdarshan.calorietracker.ui.util.shortWeekdayMonthDayFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PICKER_SEARCH_DEBOUNCE_MS = 175L
private const val PICKER_FILTER_PERSIST_MS = 400L

internal enum class WorkoutPickerSource {
    DATASET,
    SAVED,
    /** Exercises the user created themselves. */
    MINE;

    fun includes(itemId: String, savedExerciseIds: Set<String>): Boolean = when (this) {
        DATASET -> true
        SAVED -> itemId in savedExerciseIds
        MINE -> UserExercise.isUserExercise(itemId)
    }

    companion object {
        /** Stored picker source, falling back to the dataset for missing or unknown values. */
        fun fromStorage(raw: String?): WorkoutPickerSource = entries.firstOrNull { it.name == raw } ?: DATASET
    }
}

internal data class WorkoutPickerRequest(
    val title: String,
    val muscles: Set<String>,
    val initialSource: WorkoutPickerSource,
    val isMuscle: Boolean = false
) {
    val contextId: String
        get() = buildString {
            append(title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-"))
            if (muscles.isNotEmpty()) append(":" + muscles.sorted().joinToString("|"))
        }

    val isSavedContext: Boolean
        get() = initialSource == WorkoutPickerSource.SAVED && title == SAVED_TITLE

    /** [title] is stored in the filter key, so only the shown text is translated. */
    @Composable
    fun displayTitle(): String = when (title) {
        ALL_TITLE -> stringResource(R.string.workout_all_exercises)
        SAVED_TITLE -> stringResource(R.string.workout_saved_exercises)
        else -> LocalExerciseLabels.current.splitGroup(title, isMuscle)
    }

    companion object {
        private const val ALL_TITLE = "All exercises"
        private const val SAVED_TITLE = "Saved exercises"

        fun all() = WorkoutPickerRequest(ALL_TITLE, emptySet(), WorkoutPickerSource.DATASET)
        fun saved() = WorkoutPickerRequest(SAVED_TITLE, emptySet(), WorkoutPickerSource.SAVED)
        fun forSplit(title: String, groups: List<WorkoutSplitGroup>) = WorkoutPickerRequest(
            title = title,
            muscles = groups.flatMapTo(mutableSetOf()) { it.muscles },
            initialSource = WorkoutPickerSource.DATASET
        )
        fun group(group: WorkoutSplitGroup) = WorkoutPickerRequest(
            title = group.title,
            muscles = group.muscles,
            initialSource = WorkoutPickerSource.DATASET,
            isMuscle = group.isMuscle
        )
    }
}

@Composable
internal fun WorkoutPickerSheet(
    request: WorkoutPickerRequest,
    repository: ExerciseRepository,
    selectedExerciseIds: Set<String>,
    savedExerciseIds: Set<String>,
    initialSource: WorkoutPickerSource,
    initialFilterState: WorkoutPickerFilterState,
    visualGender: Gender,
    preferredEquipment: Set<String>,
    hidePrimaryFilter: Boolean,
    onSourceChange: (WorkoutPickerSource) -> Unit,
    onFilterStateChange: (WorkoutPickerFilterState) -> Unit,
    onToggleExercise: (ExerciseItem) -> Unit,
    onToggleSaved: (String) -> Unit,
    onCreateExercise: (() -> Unit)? = null,
    onEditUserExercise: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var source by remember(request.contextId, initialSource) {
        mutableStateOf(if (request.isSavedContext) WorkoutPickerSource.SAVED else initialSource)
    }
    var filter by remember(request.contextId) { mutableStateOf(initialFilterState) }
    var debouncedSearch by remember(request.contextId) { mutableStateOf(initialFilterState.search) }
    var previewItem by remember(request.contextId) { mutableStateOf<ExerciseItem?>(null) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val view = LocalView.current
    val inputMethodManager = remember(context) {
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    }
    val listState = rememberLazyListState()
    val sheetFocusRequester = remember { FocusRequester() }

    fun dismissKeyboard() {
        focus.clearFocus(force = true)
        sheetFocusRequester.requestFocus()
        keyboard?.hide()
        inputMethodManager.hideSoftInputFromWindow(view.windowToken, 0)
    }
    // The modal sheet owns the pointer chain before its nested LazyColumn does.
    // Drive that list from the sheet-level scroll surface so the IME is dismissed
    // on the same drag without losing the list's normal direction or fling.
    val pickerScrollState = rememberScrollableState { delta ->
        view.post(::dismissKeyboard)
        listState.dispatchRawDelta(delta)
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) dismissKeyboard()
    }

    fun updateFilter(transform: (WorkoutPickerFilterState) -> WorkoutPickerFilterState) {
        filter = transform(filter)
    }

    LaunchedEffect(filter.search) {
        delay(PICKER_SEARCH_DEBOUNCE_MS)
        debouncedSearch = filter.search
    }

    LaunchedEffect(filter) {
        delay(PICKER_FILTER_PERSIST_MS)
        onFilterStateChange(filter)
    }

    DisposableEffect(request.contextId) {
        onDispose { onFilterStateChange(filter) }
    }

    val labels = LocalExerciseLabels.current
    val items = remember(
        labels,
        repository,
        source,
        debouncedSearch,
        filter.level,
        filter.primaryMuscle,
        filter.secondaryMuscle,
        filter.equipment,
        filter.force,
        filter.mechanic,
        filter.category,
        filter.sort,
        savedExerciseIds,
        preferredEquipment,
        request.muscles
    ) {
        repository.filtered(
            levels = filter.level?.let(::setOf).orEmpty(),
            // The profile equipment preference scopes the catalog, but must not hide the
            // user's own exercises (often "Unspecified" equipment) in the Mine list.
            equipment = filter.equipment?.let(::setOf)
                ?: if (source == WorkoutPickerSource.MINE) emptySet() else preferredEquipment,
            primaryMuscles = filter.primaryMuscle?.let(::setOf).orEmpty(),
            secondaryMuscles = filter.secondaryMuscle?.let(::setOf).orEmpty(),
            forces = filter.force?.let(::setOf).orEmpty(),
            mechanics = filter.mechanic?.let(::setOf).orEmpty(),
            categories = filter.category?.let(::setOf).orEmpty(),
            sort = filter.sort,
            searchText = debouncedSearch,
            localizedRank = labels::searchRank
        ).filter { item ->
            val matchesSource = source.includes(item.id, savedExerciseIds)
            val matchesContext = request.muscles.isEmpty() ||
                item.primaryMuscles.any(request.muscles::contains) ||
                item.secondaryMuscles.any(request.muscles::contains)
            matchesSource && matchesContext
        }
    }
    val hasUserExercises = remember(repository) {
        repository.exercises.any { UserExercise.isUserExercise(it.id) }
    }
    val muscleOptions = remember(repository, request.muscles) {
        if (request.muscles.isEmpty()) repository.availablePrimaryMuscles
        else repository.availablePrimaryMuscles.filter(request.muscles::contains)
    }
    val equipmentOptions = remember(repository, preferredEquipment) {
        if (preferredEquipment.isEmpty()) repository.availableEquipment
        else repository.availableEquipment.filter(preferredEquipment::contains)
    }
    val hasActiveFilters = filter.search.isNotEmpty() || filter.primaryMuscle != null ||
        filter.secondaryMuscle != null || filter.equipment != null || filter.level != null ||
        filter.force != null || filter.mechanic != null || filter.category != null ||
        filter.sort != ExerciseSort.NAME

    LaunchedEffect(request.contextId, hidePrimaryFilter, muscleOptions, equipmentOptions) {
        val normalized = filter.copy(
            primaryMuscle = filter.primaryMuscle?.takeIf { !hidePrimaryFilter && it in muscleOptions },
            equipment = filter.equipment?.takeIf(equipmentOptions::contains)
        )
        if (normalized != filter) updateFilter { normalized }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (previewItem != null) previewItem = null else onDismiss()
        },
        sheetState = sheetState,
        sheetGesturesEnabled = previewItem == null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = null,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = previewItem == null,
            shouldDismissOnClickOutside = previewItem == null
        )
    ) {
        val preview = previewItem
        BackHandler(enabled = preview != null) { previewItem = null }
        if (preview != null) {
            ExercisePickerPreview(
                item = preview,
                visual = repository.visualFor(preview, visualGender),
                isSelected = preview.id in selectedExerciseIds,
                onToggle = { onToggleExercise(preview) },
                onEdit = if (com.apoorvdarshan.calorietracker.models.UserExercise.isUserExercise(preview.id)) {
                    {
                        previewItem = null
                        onEditUserExercise?.invoke(preview.id)
                    }
                } else {
                    null
                },
                onBack = { previewItem = null }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .background(workoutsColors().background)
                    .focusRequester(sheetFocusRequester)
                    .focusable()
            ) {
            PickerHeader(
                title = request.displayTitle(),
                count = items.size,
                showCreate = source != WorkoutPickerSource.SAVED,
                onCreate = onCreateExercise,
                onDismiss = onDismiss
            )

            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!request.isSavedContext) {
                    PickerSourceControl(
                        source = source,
                        onSelect = {
                            focus.clearFocus()
                            source = it
                            onSourceChange(it)
                        },
                        modifier = Modifier.padding(horizontal = AppLayout.SideMargin).padding(bottom = 8.dp)
                    )
                }

                SearchPill(
                    value = filter.search,
                    onValueChange = { value -> updateFilter { it.copy(search = value) } },
                    modifier = Modifier.padding(horizontal = AppLayout.SideMargin)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = AppLayout.SideMargin),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!hidePrimaryFilter) {
                        FilterPill(
                            title = stringResource(R.string.label_primary),
                            icon = Icons.Filled.GpsFixed,
                            selected = filter.primaryMuscle?.let(::setOf).orEmpty(),
                            emptyDisplay = stringResource(R.string.filter_all_count, muscleOptions.size),
                            options = muscleOptions,
                            glyphFor = { muscleGlyphAsset(it) },
                            onSelect = { selected -> updateFilter { it.copy(primaryMuscle = selected.firstOrNull()) } }
                        )
                    }
                    FilterPill(
                        title = stringResource(R.string.label_secondary),
                        icon = Icons.Filled.GpsFixed,
                        selected = filter.secondaryMuscle?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all),
                        options = repository.availableSecondaryMuscles,
                        glyphFor = { muscleGlyphAsset(it) },
                        onSelect = { selected -> updateFilter { it.copy(secondaryMuscle = selected.firstOrNull()) } }
                    )
                    FilterPill(
                        title = stringResource(R.string.label_equipment),
                        icon = Icons.Filled.FitnessCenter,
                        selected = filter.equipment?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all_count, equipmentOptions.size),
                        options = equipmentOptions,
                        onSelect = { selected -> updateFilter { it.copy(equipment = selected.firstOrNull()) } }
                    )
                    FilterPill(
                        title = stringResource(R.string.label_level),
                        icon = Icons.Filled.BarChart,
                        selected = filter.level?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all),
                        options = repository.availableLevels,
                        onSelect = { selected -> updateFilter { it.copy(level = selected.firstOrNull()) } }
                    )
                    FilterPill(
                        title = stringResource(R.string.label_force),
                        icon = Icons.Filled.SwapHoriz,
                        selected = filter.force?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all),
                        options = repository.availableForces,
                        onSelect = { selected -> updateFilter { it.copy(force = selected.firstOrNull()) } }
                    )
                    FilterPill(
                        title = stringResource(R.string.label_mechanic),
                        icon = Icons.Filled.Settings,
                        selected = filter.mechanic?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all),
                        options = repository.availableMechanics,
                        onSelect = { selected -> updateFilter { it.copy(mechanic = selected.firstOrNull()) } }
                    )
                    FilterPill(
                        title = stringResource(R.string.label_category),
                        icon = Icons.Filled.Tag,
                        selected = filter.category?.let(::setOf).orEmpty(),
                        emptyDisplay = stringResource(R.string.filter_all),
                        options = repository.availableCategoriesByCount,
                        onSelect = { selected -> updateFilter { it.copy(category = selected.firstOrNull()) } }
                    )
                }
            }

            OneLineTextSize {
                ResultsHeader(
                    count = items.size,
                    canReset = hasActiveFilters,
                    onReset = {
                        focus.clearFocus()
                        updateFilter { WorkoutPickerFilterState() }
                    },
                    selectedSort = filter.sort,
                    onSort = { selected -> updateFilter { it.copy(sort = selected) } },
                    modifier = Modifier.padding(horizontal = AppLayout.SideMargin)
                )
            }

            Box(
                modifier = Modifier
                    .scrollableArea(
                        state = pickerScrollState,
                        orientation = Orientation.Vertical
                    )
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = AppLayout.SideMargin, end = AppLayout.SideMargin, bottom = 28.dp)
                ) {
                    if (items.isEmpty()) {
                        item(key = "empty-picker") {
                            PickerEmptyState(
                                source = source,
                                hasUserExercises = hasUserExercises,
                                onCreateExercise = onCreateExercise
                            )
                        }
                    } else {
                        val shown = items.take(120)
                        itemsIndexed(shown, key = { _, item -> item.id }) { index, item ->
                            val isSaved = item.id in savedExerciseIds
                            val isSelected = item.id in selectedExerciseIds
                            SwipeablePickerBookmarkRow(
                                modifier = Modifier.exerciseListCard(index, shown.size),
                                itemId = item.id,
                                isSaved = isSaved,
                                onToggleSaved = { onToggleSaved(item.id) }
                            ) {
                                ExerciseRow(
                                    item = item,
                                    visual = repository.visualFor(item, visualGender),
                                    detail = labels.sortDetail(item, filter.sort),
                                    onClick = { onToggleExercise(item) },
                                    trailingContent = {
                                        // The last icon, not its touch area, lines up with the card's edge.
                                        Row(Modifier.offset(x = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                            PickerRowButton(
                                                icon = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.AddCircleOutline,
                                                description = stringResource(if (isSelected) R.string.workout_remove_from_day else R.string.workout_add_to_day),
                                                active = isSelected,
                                                iconSize = 24.dp,
                                                onClick = { onToggleExercise(item) }
                                            )
                                            PickerRowButton(
                                                icon = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                                description = stringResource(if (isSaved) R.string.workout_unsave_exercise else R.string.workout_save_exercise),
                                                active = isSaved,
                                                onClick = { onToggleSaved(item.id) }
                                            )
                                            PickerRowButton(
                                                icon = Icons.Outlined.Info,
                                                description = stringResource(R.string.workout_preview_exercise, labels.name(item.id, item.name)),
                                                active = false,
                                                onClick = { previewItem = item }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun ExercisePickerPreview(
    item: ExerciseItem,
    visual: ExerciseVisual,
    isSelected: Boolean,
    onToggle: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val colors = workoutsColors()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .background(colors.background)
    ) {
        ExerciseDetailScreen(
            item = item,
            visual = visual,
            onBack = onBack,
            onEdit = onEdit,
            modifier = Modifier.fillMaxSize()
        )

        // Adding is the main action; once it is added, taking it off again is the quiet one.
        val label = stringResource(if (isSelected) R.string.workout_remove_from_day else R.string.workout_add_exercise)
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.background)
                .padding(horizontal = AppLayout.SideMargin, vertical = 12.dp)
        ) {
            if (isSelected) {
                AppSecondaryButton(label, onToggle, icon = Icons.Filled.CheckCircle)
            } else {
                AppPrimaryButton(label, onToggle, icon = Icons.Filled.AddCircle)
            }
        }
    }
}

@Composable
private fun PickerRowButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    iconSize: Dp = 20.dp
) {
    IconButton(onClick = onClick, modifier = Modifier.size(width = 38.dp, height = 48.dp)) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (active) AppColors.Calorie else workoutsColors().mutedText,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun PickerHeader(
    title: String,
    count: Int,
    showCreate: Boolean = false,
    onCreate: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val creates = showCreate && onCreate != null
    Row(
        // The create icon has 12 dp of touch space around it, so its edge lines up with the fields below.
        modifier = Modifier.fillMaxWidth().padding(
            start = if (creates) AppLayout.SideMargin - 12.dp else AppLayout.SideMargin,
            top = 16.dp,
            end = AppLayout.SideMargin
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showCreate && onCreate != null) {
            IconButton(onClick = onCreate) {
                Icon(Icons.Filled.AddCircle, contentDescription = stringResource(R.string.workout_create_exercise), tint = workoutsColors().accent)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                pluralStringResource(R.plurals.exercises_count, count, count),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }
        FudGlassTextButton(text = stringResource(R.string.action_done), onClick = onDismiss)
    }
}

@Composable
private fun PickerSourceControl(
    source: WorkoutPickerSource,
    onSelect: (WorkoutPickerSource) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppLayout.ButtonCorner))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .padding(3.dp)
    ) {
        // Equal-height segments: a label that wraps to two lines grows all three together.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            listOf(
                WorkoutPickerSource.DATASET to stringResource(R.string.workout_source_dataset),
                WorkoutPickerSource.SAVED to stringResource(R.string.workout_source_saved),
                WorkoutPickerSource.MINE to stringResource(R.string.workout_source_mine)
            ).forEach { (option, label) ->
                val selected = source == option
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab) { onSelect(option) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        when (option) {
                            WorkoutPickerSource.DATASET -> Icons.Filled.Storage
                            WorkoutPickerSource.SAVED -> Icons.Filled.Bookmark
                            WorkoutPickerSource.MINE -> Icons.Filled.Person
                        },
                        contentDescription = null,
                        tint = if (selected) AppColors.Calorie else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    // Three segments share the row, so longer translations
                    // ("Verilənlər bazası", "Base de données") wrap instead of truncating.
                    Text(
                        label,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeablePickerBookmarkRow(
    itemId: String,
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val saveTriggerPx = with(density) { 120.dp.toPx() }
    var offsetPx by remember(itemId) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxSwipePx = with(density) { maxWidth.toPx() * 0.58f }
        Box(Modifier.fillMaxWidth()) {
            PickerSwipeBackground(offsetPx = offsetPx, isSaved = isSaved)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .background(MaterialTheme.colorScheme.surface)
                    .pointerInput(itemId, isSaved, maxSwipePx) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-maxSwipePx, maxSwipePx)
                            },
                            onDragEnd = {
                                val finalOffset = offsetPx
                                offsetPx = 0f
                                if (abs(finalOffset) >= saveTriggerPx) onToggleSaved()
                            },
                            onDragCancel = { offsetPx = 0f }
                        )
                    }
            ) {
                content()
            }
        }
    }
}

@Composable
private fun BoxScope.PickerSwipeBackground(offsetPx: Float, isSaved: Boolean) {
    if (offsetPx == 0f) {
        Box(Modifier.matchParentSize())
        return
    }
    val density = LocalDensity.current
    val trailing = offsetPx < 0f
    val revealWidth = with(density) { abs(offsetPx).toDp() }
    Box(Modifier.matchParentSize()) {
        Box(
            modifier = Modifier
                .align(if (trailing) Alignment.CenterEnd else Alignment.CenterStart)
                .fillMaxHeight()
                .width(revealWidth)
                .background(Color(0xFF2E7D32)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                if (revealWidth >= 76.dp) {
                    Spacer(Modifier.size(4.dp))
                    Text(
                        stringResource(if (isSaved) R.string.workout_unsave else R.string.action_save),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerEmptyState(
    source: WorkoutPickerSource,
    hasUserExercises: Boolean,
    onCreateExercise: (() -> Unit)? = null
) {
    val noCustomExercises = source == WorkoutPickerSource.MINE && !hasUserExercises
    AppCard {
        AppEmptyState(
            icon = when (source) {
                WorkoutPickerSource.SAVED -> Icons.Filled.BookmarkBorder
                WorkoutPickerSource.MINE -> Icons.Filled.Person
                WorkoutPickerSource.DATASET -> Icons.Filled.FitnessCenter
            },
            title = stringResource(
                when {
                    source == WorkoutPickerSource.SAVED -> R.string.workout_saved_empty_title
                    noCustomExercises -> R.string.workout_mine_empty_title
                    else -> R.string.workout_no_matches_title
                }
            ),
            message = stringResource(
                when {
                    source == WorkoutPickerSource.SAVED -> R.string.workout_saved_empty_subtitle
                    noCustomExercises -> R.string.workout_mine_empty_subtitle
                    else -> R.string.workout_no_matches_subtitle
                }
            ),
            actionText = stringResource(R.string.workout_create_exercise).takeIf { source != WorkoutPickerSource.SAVED },
            onAction = onCreateExercise
        )
    }
}

@Composable
internal fun WorkoutCopySheet(
    targetDate: LocalDate,
    days: List<WorkoutCopyDayUi>,
    onCopy: (LocalDate, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var includeSetDetails by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = AppLayout.SideMargin),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.workout_copy_from_day), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.workout_copy_target, selectedDateTitle(LocalResources.current, targetDate)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.workout_copy_close))
                }
            }
            Text(stringResource(R.string.workout_copy_what), fontSize = 17.sp, fontWeight = FontWeight.Bold)
            val withDetailsLabel = stringResource(R.string.workout_copy_with_details)
            val withoutDetailsLabel = stringResource(R.string.workout_copy_without_details)
            GlassSegmentedControl(
                options = listOf(false, true),
                selected = includeSetDetails,
                label = { details -> if (details) withDetailsLabel else withoutDetailsLabel },
                onSelect = { includeSetDetails = it }
            )
            Text(
                stringResource(
                    if (includeSetDetails) R.string.workout_copy_with_details_hint
                    else R.string.workout_copy_without_details_hint
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            if (days.isEmpty()) {
                Text(
                    stringResource(R.string.workout_copy_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 38.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 15.sp
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(days, key = { _, day -> day.date }) { index, day ->
                        WorkoutCopyDayRow(
                            day = day,
                            onClick = { onCopy(day.date, includeSetDetails) },
                            modifier = Modifier.exerciseListCard(index, days.size, lineInset = 60.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutCopyDayRow(
    day: WorkoutCopyDayUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalConfiguration.current.locales[0]
    val previewNames = day.exerciseNames.take(3).joinToString()
    val subtitle = if (day.exerciseNames.size > 3) {
        "$previewNames +${day.exerciseNames.size - 3}"
    } else {
        previewNames
    }
    AppRow(
        title = day.date.format(shortWeekdayMonthDayFormatter(locale)),
        subtitle = subtitle,
        icon = Icons.Filled.EventRepeat,
        modifier = modifier.clickable(onClick = onClick).padding(horizontal = 12.dp)
    ) {
        Text(
            day.exerciseNames.size.formattedWholeNumber(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
