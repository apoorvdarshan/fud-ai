package com.apoorvdarshan.calorietracker.ui.workouts

import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.SportsGymnastics
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.apoorvdarshan.calorietracker.AppContainer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import androidx.compose.ui.unit.Dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.data.ExerciseSort
import com.apoorvdarshan.calorietracker.data.ExerciseVisual
import com.apoorvdarshan.calorietracker.models.UserExercise
import com.apoorvdarshan.calorietracker.models.WorkoutTabMode
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WorkoutsScreen(container: AppContainer, modifier: Modifier = Modifier) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val locales = androidx.compose.ui.platform.LocalConfiguration.current.locales.toLanguageTags()
    val labels = remember(resources, locales) { ExerciseLabels.load(resources) }
    androidx.compose.runtime.CompositionLocalProvider(LocalExerciseLabels provides labels) {
        WorkoutsContent(container, modifier)
    }
}

@Composable
private fun WorkoutsContent(container: AppContainer, modifier: Modifier) {
    val context = LocalContext.current
    var catalog by remember { mutableStateOf(ExerciseRepository.peek()) }
    LaunchedEffect(Unit) {
        catalog = catalog ?: withContext(Dispatchers.IO) { ExerciseRepository.get(context) }
    }
    val loadedCatalog = catalog
    if (loadedCatalog == null) {
        Box(
            modifier
                .fillMaxSize()
                .background(workoutsColors().background)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = AppColors.Calorie, modifier = Modifier.size(36.dp))
        }
        return
    }
    val workoutState by container.workoutRepository.state.collectAsState(initial = com.apoorvdarshan.calorietracker.models.WorkoutPersistedState())
    val repo = remember(loadedCatalog, workoutState.customActivities, workoutState.userExercises) {
        loadedCatalog.includingActivities(workoutState.customActivities + workoutState.userExercises)
    }
    var showCreateUserExercise by remember { mutableStateOf(false) }
    var editingUserExerciseId by remember { mutableStateOf<String?>(null) }
    val vm: WorkoutsViewModel = viewModel()
    val profile by container.profileRepository.profile.collectAsState(initial = null)
    val latestWeight by container.weightRepository.latest.collectAsState(initial = null)
    val weightUnitRaw by container.prefs.weightUnit.collectAsState(initial = "kg")
    val weekStartsOnMonday by container.prefs.weekStartsOnMonday.collectAsState(initial = true)
    val weightUnit = WorkoutWeightUnit.fromStorage(weightUnitRaw)
    val bodyWeightKg = latestWeight?.weightKg ?: profile?.weightKg ?: 70.0

    LaunchedEffect(container.workoutRepository, bodyWeightKg, weightUnit, profile?.gender, container.imageStore) {
        vm.bindWorkoutRepository(
            repository = container.workoutRepository,
            currentBodyWeightKg = bodyWeightKg,
            weightUnit = weightUnit,
            profileGender = profile?.gender ?: com.apoorvdarshan.calorietracker.models.Gender.MALE,
            imageStore = container.imageStore,
            restTimer = container.workoutRestTimer
        )
    }

    // "I work out outside Fud AI" shows only the exercise list. The saved choice is kept for later.
    val trainsOutsideApp by container.trainsOutsideApp.collectAsState()
    val mode = if (trainsOutsideApp) WorkoutTabMode.LIBRARY else vm.diaryUiState.mode

    val requestedScreen by container.navigator.requestedNestedScreen.collectAsState()
    LaunchedEffect(requestedScreen) {
        val requestedMode = when (requestedScreen) {
            FudAIRoutes.EXERCISE_LIBRARY -> WorkoutTabMode.LIBRARY
            FudAIRoutes.WORKOUTS -> WorkoutTabMode.LOG
            else -> return@LaunchedEffect
        }
        if (container.navigator.requestedNestedScreen.compareAndSet(requestedScreen, null)) {
            vm.closeExerciseDetail()
            if (!container.trainsOutsideApp.value) vm.setMode(requestedMode)
        }
    }
    LaunchedEffect(mode) {
        container.navigator.workoutScreen.value = if (mode == WorkoutTabMode.LOG) {
            FudAIRoutes.WORKOUTS
        } else FudAIRoutes.EXERCISE_LIBRARY
    }
    val openItem = vm.openExerciseSnapshot
        ?: vm.openExerciseId?.let { id -> repo.exercises.firstOrNull { it.id == id } }
    UserExerciseEditorSheet(
        visible = showCreateUserExercise || editingUserExerciseId != null,
        existingItemId = editingUserExerciseId,
        catalog = loadedCatalog,
        workoutRepository = container.workoutRepository,
        imageStore = container.imageStore,
        existingTemplate = editingUserExerciseId?.let { id ->
            workoutState.userExercises.firstOrNull { it.itemId == id }
        },
        onDismiss = {
            showCreateUserExercise = false
            editingUserExerciseId = null
        },
        onDeleted = {
            val deletedId = editingUserExerciseId
            if (deletedId != null && (deletedId == vm.openExerciseId || deletedId == openItem?.id)) {
                vm.closeExerciseDetail()
            }
        },
        fillWithAi = container.foodAnalysis::suggestUserExercise
    )

    if (openItem != null) {
        BackHandler(onBack = vm::closeExerciseDetail)
        ExerciseDetailScreen(
            item = openItem,
            visual = repo.visualFor(openItem, vm.diaryUiState.visualGender),
            onBack = vm::closeExerciseDetail,
            onEdit = if (com.apoorvdarshan.calorietracker.models.UserExercise.isUserExercise(openItem.id)) {
                {
                    val itemId = openItem.id
                    vm.closeExerciseDetail()
                    editingUserExerciseId = itemId
                }
            } else {
                null
            },
            modifier = modifier
        )
        return
    }

    val toggleMode = {
        vm.setMode(if (mode == WorkoutTabMode.LOG) WorkoutTabMode.LIBRARY else WorkoutTabMode.LOG)
    }

    if (mode == WorkoutTabMode.LOG) {
        WorkoutDiaryScreen(
            container = container,
            bodyWeightKg = bodyWeightKg,
            state = vm.diaryUiState,
            exerciseRepository = repo,
            viewModel = vm,
            weekStartsOnMonday = weekStartsOnMonday,
            onShowLibrary = toggleMode,
            onCreateExercise = { showCreateUserExercise = true },
            onEditUserExercise = { editingUserExerciseId = it },
            modifier = modifier
        )
    } else {
        WorkoutLibraryScreen(
            repo = repo,
            vm = vm,
            onShowLog = toggleMode.takeUnless { trainsOutsideApp },
            onCreateExercise = { showCreateUserExercise = true },
            modifier = modifier
        )
    }
}

@Composable
internal fun WorkoutModeToggleButton(
    mode: WorkoutTabMode,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Over the diary it floats above the cards, so it is round with a soft shadow like the + button.
    val floats = mode == WorkoutTabMode.LOG
    val shape = if (floats) CircleShape else RoundedCornerShape(AppLayout.ButtonCorner)
    Box(
        modifier
            .size(48.dp)
            .shadow(if (floats) 4.dp else 0.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (mode == WorkoutTabMode.LOG) Icons.Filled.FitnessCenter else Icons.Filled.SportsGymnastics,
            contentDescription = stringResource(if (mode == WorkoutTabMode.LOG) R.string.workout_show_library else R.string.workout_show_log),
            tint = AppColors.Calorie,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun WorkoutLibrarySearchRow(
    value: String,
    onValueChange: (String) -> Unit,
    onShowLog: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchPill(value = value, onValueChange = onValueChange, modifier = Modifier.weight(1f))
        if (onShowLog != null) WorkoutModeToggleButton(mode = WorkoutTabMode.LIBRARY, onToggle = onShowLog)
    }
}

private fun selectedSplitMuscles(vm: WorkoutsViewModel): Set<String> = vm.diaryUiState.splitGroups
    .filter { it.title in vm.splitGroupTitles }
    .flatMapTo(mutableSetOf()) { it.muscles }

private fun filterByWorkoutSplit(items: List<ExerciseItem>, vm: WorkoutsViewModel): List<ExerciseItem> {
    val muscles = selectedSplitMuscles(vm)
    if (muscles.isEmpty()) return items
    return items.filter { item ->
        item.primaryMuscles.any(muscles::contains) || item.secondaryMuscles.any(muscles::contains)
    }
}

@Composable
private fun WorkoutLibraryScreen(
    repo: ExerciseRepository,
    vm: WorkoutsViewModel,
    /** Null hides the button that switches to the diary. */
    onShowLog: (() -> Unit)?,
    onCreateExercise: () -> Unit,
    modifier: Modifier = Modifier
) {

    val labels = LocalExerciseLabels.current
    val items = remember(
        labels, repo, vm.debouncedSearch, vm.levels, vm.equipment, vm.primaryMuscles, vm.secondaryMuscles,
        vm.forces, vm.mechanics, vm.categories, vm.sort, vm.splitGroupTitles,
        vm.diaryUiState.splitGroups, vm.onlyUserExercises
    ) {
        filterByWorkoutSplit(repo.filtered(
            levels = vm.levels,
            equipment = vm.equipment,
            primaryMuscles = vm.primaryMuscles,
            secondaryMuscles = vm.secondaryMuscles,
            forces = vm.forces,
            mechanics = vm.mechanics,
            categories = vm.categories,
            sort = vm.sort,
            searchText = vm.debouncedSearch,
            localizedRank = labels::searchRank
        ), vm).filter { !vm.onlyUserExercises || UserExercise.isUserExercise(it.id) }
    }

    // Dismiss the search keyboard as soon as the list starts scrolling — matches
    // iOS, where the scroll view resigns the search field automatically.
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) dismissKeyboard()
    }

    // Fud AI's tab bar floats over content (no Scaffold inset like Delts), so the
    // screen paints its own background and the list keeps its tail clear of the
    // floating bar. The status-bar inset is absorbed by the ad strip above this
    // screen (TabWithBanner). Search, filter chips, and the results header stay
    // pinned; only the exercise list scrolls (matches iOS).
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(workoutsColors().background)
    ) {
        Column(
            Modifier.padding(top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            WorkoutLibrarySearchRow(
                value = vm.searchInput,
                onValueChange = { vm.searchInput = it },
                onShowLog = onShowLog,
                modifier = Modifier.padding(horizontal = AppLayout.SideMargin)
            )
            FilterRow(repo, vm)
        }
        OneLineTextSize {
            ResultsHeader(
                count = items.size,
                canReset = vm.hasActiveFilters,
                onReset = vm::reset,
                selectedSort = vm.sort,
                onSort = { vm.sort = it },
                modifier = Modifier.padding(horizontal = AppLayout.SideMargin)
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("workouts.results"),
            contentPadding = PaddingValues(
                start = AppLayout.SideMargin,
                end = AppLayout.SideMargin,
                bottom = BottomNavScrollPadding
            )
        ) {
            if (items.isEmpty()) {
                item(key = "empty") {
                    AppCard {
                        AppEmptyState(
                            icon = Icons.Filled.FilterListOff,
                            title = stringResource(R.string.empty_title),
                            message = stringResource(R.string.workout_empty_subtitle),
                            actionText = stringResource(R.string.workout_create_exercise),
                            onAction = onCreateExercise
                        )
                    }
                }
            } else {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    ExerciseRow(
                        item = item,
                        visual = repo.visualFor(item, vm.diaryUiState.visualGender),
                        detail = labels.sortDetail(item, vm.sort),
                        onClick = { vm.openExerciseId = item.id },
                        modifier = Modifier.exerciseListCard(index, items.size)
                    )
                }
            }
            item(key = "bottompad") { Spacer(Modifier.size(24.dp)) }
        }
    }
}

@Composable
internal fun SearchPill(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = workoutsColors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(AppLayout.ButtonCorner))
            .background(colors.panel)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = colors.mutedText,
            modifier = Modifier.size(20.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None
            ),
            textStyle = TextStyle(color = colors.charcoal, fontSize = 16.sp),
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(stringResource(R.string.search), color = colors.mutedText, fontSize = 16.sp)
                    }
                    inner()
                }
            },
            modifier = Modifier.weight(1f).testTag("workouts.search")
        )
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Cancel,
                contentDescription = stringResource(R.string.clear_search),
                tint = colors.mutedText,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onValueChange("") }
            )
        }
    }
}

@Composable
private fun FilterRow(repo: ExerciseRepository, vm: WorkoutsViewModel) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = AppLayout.SideMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val allLabel = stringResource(R.string.filter_all)
        val mineLabel = stringResource(R.string.workout_source_mine)
        FilterPill(
            title = stringResource(R.string.workout_filter_source),
            icon = Icons.Filled.Person,
            selected = if (vm.onlyUserExercises) setOf(mineLabel) else emptySet(),
            emptyDisplay = allLabel,
            options = listOf(mineLabel),
            onSelect = { vm.onlyUserExercises = it.isNotEmpty() }
        )
        val labels = LocalExerciseLabels.current
        val splitGroups = vm.diaryUiState.splitGroups
        FilterPill(
            title = labels.term("Body Part"),
            icon = Icons.Filled.GridView,
            selected = vm.splitGroupTitles,
            emptyDisplay = allLabel,
            options = splitGroups.map { it.title },
            labelFor = { title -> labels.splitGroup(title, splitGroups.any { it.title == title && it.isMuscle }) },
            onSelect = { vm.splitGroupTitles = it }
        )
        val hidePrimary = vm.diaryUiState.preferences.split == com.apoorvdarshan.calorietracker.models.WorkoutSplit.FULL_BODY &&
            vm.splitGroupTitles.isNotEmpty()
        if (!hidePrimary) {
        val selectedMuscles = selectedSplitMuscles(vm)
        val primaryOptions = if (selectedMuscles.isEmpty()) {
            repo.availablePrimaryMuscles
        } else {
            repo.availablePrimaryMuscles.filter(selectedMuscles::contains)
        }
        FilterPill(stringResource(R.string.label_primary), Icons.Filled.GpsFixed, vm.primaryMuscles,
            stringResource(R.string.filter_all_count, primaryOptions.size),
            primaryOptions, glyphFor = { muscleGlyphAsset(it) }) { vm.primaryMuscles = it }
        }
        FilterPill(stringResource(R.string.label_secondary), Icons.Filled.GpsFixed, vm.secondaryMuscles, allLabel,
            repo.availableSecondaryMuscles, glyphFor = { muscleGlyphAsset(it) }) { vm.secondaryMuscles = it }
        FilterPill(stringResource(R.string.label_equipment), Icons.Filled.FitnessCenter, vm.equipment,
            stringResource(R.string.filter_all_count, repo.availableEquipment.size),
            repo.availableEquipment) { vm.equipment = it }
        FilterPill(stringResource(R.string.label_level), Icons.Filled.BarChart, vm.levels, allLabel, repo.availableLevels) { vm.levels = it }
        FilterPill(stringResource(R.string.label_force), Icons.Filled.SwapHoriz, vm.forces, allLabel, repo.availableForces) { vm.forces = it }
        FilterPill(stringResource(R.string.label_mechanic), Icons.Filled.Settings, vm.mechanics, allLabel, repo.availableMechanics) { vm.mechanics = it }
        FilterPill(stringResource(R.string.label_category), Icons.Filled.Tag, vm.categories, allLabel, repo.availableCategoriesByCount) { vm.categories = it }
    }
}

/** Maps a muscle name to its bundled glyph asset (mirrors iOS MuscleGlyphAsset). */
fun muscleGlyphAsset(name: String): String {
    val key = when (name.lowercase()) {
        "abdominals" -> "abs"
        "abductors" -> "abductors"
        "adductors" -> "adductors"
        "biceps" -> "biceps"
        "triceps" -> "triceps"
        "forearms" -> "forearms"
        "calves" -> "calves"
        "chest" -> "chest"
        "glutes" -> "glutes"
        "hamstrings" -> "hamstrings"
        "lats" -> "lats"
        "lower back" -> "lower_back"
        "middle back" -> "middle_back"
        "neck" -> "neck"
        "quadriceps" -> "quadriceps"
        "shoulders" -> "shoulders"
        "traps" -> "traps"
        else -> "generic"
    }
    return "file:///android_asset/muscle/muscle_icon_$key.png"
}

@Composable
internal fun FilterPill(
    title: String,
    icon: ImageVector,
    selected: Set<String>,
    emptyDisplay: String,
    options: List<String>,
    glyphFor: ((String) -> String)? = null,
    labelFor: (String) -> String = LocalExerciseLabels.current::term,
    onSelect: (Set<String>) -> Unit
) {
    val colors = workoutsColors()
    var expanded by remember { mutableStateOf(false) }
    val active = selected.isNotEmpty()
    val value = if (active) labelFor(selected.first()) else emptyDisplay
    val clearLabel = "${stringResource(R.string.filter_all)} $title"

    Box {
        ExerciseChip(icon = icon, active = active, onClick = { expanded = true }, stateDescription = value) {
            Text(title, fontWeight = if (active) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1)
            if (active) Text(value, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = if (active) AppColors.OnCalorie else colors.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
        GlassDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 340.dp)
        ) {
            DropdownMenuItem(
                text = { Text(clearLabel, color = if (!active) colors.accent else colors.charcoal, fontWeight = if (!active) FontWeight.Bold else FontWeight.Normal) },
                onClick = { onSelect(emptySet()); expanded = false },
                trailingIcon = if (!active) {
                    { Icon(Icons.Filled.Check, null, tint = colors.accent) }
                } else null
            )
            options.forEach { option ->
                val isSel = selected.contains(option)
                DropdownMenuItem(
                    text = { Text(labelFor(option), color = if (isSel) colors.accent else colors.charcoal, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { onSelect(setOf(option)); expanded = false },
                    leadingIcon = glyphFor?.let { fn ->
                        {
                            AsyncImage(
                                model = fn(option),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(if (isSel) colors.accent else colors.secondaryAccent),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    trailingIcon = if (isSel) {
                        { Icon(Icons.Filled.Check, null, tint = colors.accent) }
                    } else null
                )
            }
        }
    }
}

@Composable
internal fun ResultsHeader(
    count: Int,
    canReset: Boolean,
    onReset: () -> Unit,
    selectedSort: ExerciseSort,
    onSort: (ExerciseSort) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = workoutsColors()
    var sortExpanded by remember { mutableStateOf(false) }
    CountBesideControls(pluralStringResource(R.plurals.exercises_count, count, count), modifier) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(enabled = canReset, role = Role.Button, onClick = onReset)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val tint = if (canReset) colors.accent else colors.mutedText
            Icon(Icons.Filled.Refresh, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.reset), color = tint, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Box {
            val sortLabel = stringResource(R.string.sort)
            ExerciseChip(
                icon = Icons.Filled.SwapVert,
                active = false,
                onClick = { sortExpanded = true },
                enabled = count > 0,
                modifier = Modifier.semantics { contentDescription = sortLabel },
                stateDescription = stringResource(selectedSort.titleRes)
            ) {
                Text(stringResource(selectedSort.titleRes), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            GlassDropdownMenu(
                expanded = sortExpanded,
                onDismissRequest = { sortExpanded = false }
            ) {
                ExerciseSort.entries.forEach { sort ->
                    val isSel = selectedSort == sort
                    DropdownMenuItem(
                        text = { Text(stringResource(sort.titleRes), color = if (isSel) colors.accent else colors.charcoal, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal) },
                        onClick = { onSort(sort); sortExpanded = false },
                        trailingIcon = if (isSel) {
                            { Icon(Icons.Filled.Check, null, tint = colors.accent) }
                        } else null
                    )
                }
            }
        }
    }
}

/** The count goes smaller, then on two lines, then above the buttons, but is never cut off. */
@Composable
private fun CountBesideControls(count: String, modifier: Modifier, controls: @Composable FlowRowScope.() -> Unit) {
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
    BesideOrAbove(
        narrowest = longestWordWidth(count, style.copy(fontSize = 13.sp)),
        modifier = modifier,
        start = {
            Text(
                count,
                color = workoutsColors().charcoal,
                style = style,
                lineHeight = 1.2.em,
                maxLines = 2,
                autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 17.sp, stepSize = 0.5.sp)
            )
        },
        end = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                itemVerticalAlignment = Alignment.CenterVertically,
                content = controls
            )
        }
    )
}

@Composable
internal fun longestWordWidth(text: String, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val width = text.split(' ').maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }
    return with(LocalDensity.current) { (width + 1).toDp() }
}

/** [start] shares the line with [end] while at least [narrowest] is left for it. Else it goes above. */
@Composable
internal fun BesideOrAbove(
    narrowest: Dp,
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit
) = Layout({ Box { start() }; Box { end() } }, modifier.fillMaxWidth()) { (first, second), constraints ->
    val whole = constraints.copy(minWidth = 0, minHeight = 0)
    val right = second.measure(whole)
    val room = constraints.maxWidth - if (right.width > 0) right.width + gap.roundToPx() else 0
    val beside = narrowest.roundToPx() <= room
    val left = first.measure(if (beside) whole.copy(maxWidth = room) else whole)
    val height = maxOf(constraints.minHeight, if (beside) maxOf(left.height, right.height) else left.height + right.height)
    layout(constraints.maxWidth, height) {
        left.placeRelative(0, if (beside) (height - left.height) / 2 else 0)
        right.placeRelative(constraints.maxWidth - right.width, if (beside) (height - right.height) / 2 else height - right.height)
    }
}

/** The look of [AppChip], for a chip that opens a menu. */
@Composable
private fun ExerciseChip(
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    stateDescription: String? = null,
    content: @Composable RowScope.() -> Unit
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.DropdownList, onClick = onClick)
            .semantics { if (stateDescription != null) this.stateDescription = stateDescription },
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .background(if (active) AppColors.Calorie else MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (active) AppColors.OnCalorie else AppColors.Calorie, modifier = Modifier.size(18.dp))
            CompositionLocalProvider(
                LocalContentColor provides if (active) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface,
                LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 15.sp)
            ) { content() }
        }
    }
}

/** Draws row [index] of [count] as part of one card, so a long list stays lazy. */
@Composable
internal fun Modifier.exerciseListCard(index: Int, count: Int, lineInset: Dp = 88.dp): Modifier {
    val top = if (index == 0) AppLayout.CardCorner else 0.dp
    val bottom = if (index == count - 1) AppLayout.CardCorner else 0.dp
    val line = if (index == count - 1) Color.Transparent else workoutsColors().hairline
    return clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(MaterialTheme.colorScheme.surface)
        .drawBehind {
            val inset = lineInset.toPx()
            val y = size.height - 0.5.dp.toPx()
            val rtl = layoutDirection == LayoutDirection.Rtl
            drawLine(line, Offset(if (rtl) 0f else inset, y), Offset(if (rtl) size.width - inset else size.width, y), 1.dp.toPx())
        }
}

/** The level, or whatever the list is sorted by when the row doesn't show it anyway. */
internal fun ExerciseLabels.sortDetail(item: ExerciseItem, sort: ExerciseSort): String = when (sort) {
    ExerciseSort.SECONDARY -> muscles(item.secondaryMuscles, "None")
    ExerciseSort.CATEGORY -> term(item.category)
    ExerciseSort.FORCE -> term(item.force)
    ExerciseSort.MECHANIC -> term(item.mechanic)
    ExerciseSort.NAME, ExerciseSort.LEVEL, ExerciseSort.PRIMARY, ExerciseSort.EQUIPMENT -> term(item.level)
}

@Composable
internal fun ExerciseRow(
    item: ExerciseItem,
    visual: ExerciseVisual,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Stands after the muscle and the equipment. */
    detail: String? = null,
    trailingContent: @Composable () -> Unit = {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = workoutsColors().mutedText,
            modifier = Modifier.size(20.dp)
        )
    }
) {
    val colors = workoutsColors()
    val labels = LocalExerciseLabels.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .semantics { stateDescription = labels.summary(item) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedExerciseImage(
            visual,
            Modifier.size(64.dp).clip(RoundedCornerShape(AppLayout.FieldCorner)),
            animatesFrames = false
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                labels.name(item.id, item.name),
                color = colors.charcoal,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (stacksForLargeText) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(labels.muscles(item.primaryMuscles, "Unspecified"), labels.term(item.equipment), detail).joinToString(" · "),
                color = colors.mutedText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = if (stacksForLargeText) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailingContent()
    }
}
