package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Resources
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.data.ExerciseVisual
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppChip
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.importedWorkoutsOn
import com.apoorvdarshan.calorietracker.models.ExerciseTimerAction
import com.apoorvdarshan.calorietracker.models.WorkoutRpeScale
import com.apoorvdarshan.calorietracker.models.WorkoutIntensity
import com.apoorvdarshan.calorietracker.models.WorkoutBurnEstimator
import com.apoorvdarshan.calorietracker.models.WorkoutSetInput
import com.apoorvdarshan.calorietracker.models.PlannedSet
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.models.workoutDiaryBurnCalories
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.home.OutdoorActivityDurationSheet
import com.apoorvdarshan.calorietracker.ui.home.OutdoorActivityKind
import com.apoorvdarshan.calorietracker.ui.voice.VoiceAssistantButton
import com.apoorvdarshan.calorietracker.ui.home.SheetGlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.home.SheetGlassDropdownMenuItem
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import com.apoorvdarshan.calorietracker.ui.util.weekdayMonthDayFormatter
import coil.compose.AsyncImage
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val WORKOUT_WEEKS = 53
private const val CURRENT_WORKOUT_WEEK = WORKOUT_WEEKS - 1

@Composable
internal fun WorkoutDiaryScreen(
    container: com.apoorvdarshan.calorietracker.AppContainer,
    bodyWeightKg: Double,
    state: WorkoutDiaryUiState,
    exerciseRepository: ExerciseRepository,
    viewModel: WorkoutsViewModel,
    modifier: Modifier = Modifier,
    weekStartsOnMonday: Boolean = true,
    onShowLibrary: () -> Unit,
    onCreateExercise: () -> Unit = {},
    onEditUserExercise: (String) -> Unit = {}
) {
    var pickerRequest by remember { mutableStateOf<WorkoutPickerRequest?>(null) }
    var textSheetVisible by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var workoutTextInputVisible by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var workoutStartsWithVoice by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var workoutVoiceVisible by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var workoutTranscript by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var copySheetVisible by remember { mutableStateOf(false) }
    var routinesSheetVisible by remember { mutableStateOf(false) }
    var saveRoutineVisible by remember { mutableStateOf(false) }
    val restTimer by container.workoutRestTimer.timer.collectAsState()
    val restAvailable = state.isRestAvailable()
    var historyRequest by remember { mutableStateOf<WorkoutExerciseHistoryRequest?>(null) }
    var addMenuExpanded by remember { mutableStateOf(false) }
    var outdoorActivitySheet by remember { mutableStateOf<OutdoorActivityKind?>(null) }
    val walkRunQuickLogEnabled by container.prefs.walkRunQuickLogEnabled.collectAsState(initial = false)
    val importedWorkouts by container.importedHealthWorkoutRepository.workouts.collectAsState(initial = emptyList())
    val importedWorkoutsForDay = remember(importedWorkouts, state.selectedDate) {
        importedWorkoutsOn(importedWorkouts, state.selectedDate)
    }
    val heightUnit by container.prefs.heightUnit.collectAsState(initial = "cm")
    val voiceUi by container.voiceAssistant.ui.collectAsState()
    val hideVoiceShortcut by container.prefs.hideVoiceShortcut.collectAsState(initial = false)
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val exerciseCardBounds = remember { mutableStateMapOf<UUID, androidx.compose.ui.geometry.Rect>() }
    var diaryRootOrigin by remember { mutableStateOf(Offset.Zero) }
    // Reordering belongs to one day: changing days or dropping below two exercises
    // ends it, so it never comes back on its own when the user returns or adds one.
    var reorderDateKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val selectedDateKey = state.selectedDate.toString()
    val isReordering = retainedReorderDateKey(reorderDateKey, selectedDateKey, state.exercises.size) != null
    LaunchedEffect(selectedDateKey, state.exercises.size > 1) {
        reorderDateKey = retainedReorderDateKey(reorderDateKey, selectedDateKey, state.exercises.size)
    }
    val resources = LocalResources.current
    val moveUpLabel = stringResource(R.string.workout_move_up)
    val moveDownLabel = stringResource(R.string.workout_move_down)

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    // Focus relocation and IME resizing also scroll the list. Only a user's
    // drag should dismiss input; automatic scrolling must keep typing active.
    val isDragging by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragging) {
        if (isDragging) dismissKeyboard()
    }

    LaunchedEffect(state.exercises.map { it.id }) {
        exerciseCardBounds.keys.retainAll(state.exercises.mapTo(mutableSetOf()) { it.id })
    }

    // The voice assistant logs workouts to the day shown here while the diary is open.
    val requestedDiaryDate by container.navigator.pendingWorkoutDiaryDate.collectAsState()
    LaunchedEffect(requestedDiaryDate) {
        val day = requestedDiaryDate ?: return@LaunchedEffect
        if (container.navigator.pendingWorkoutDiaryDate.compareAndSet(day, null)) {
            viewModel.selectDate(day)
            container.navigator.workoutDiaryDate.value = day
        }
    }
    LaunchedEffect(state.selectedDate) {
        container.navigator.workoutDiaryDate.value = state.selectedDate
    }
    DisposableEffect(Unit) {
        onDispose { container.navigator.workoutDiaryDate.value = null }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { diaryRootOrigin = it.boundsInRoot().topLeft }
            .pointerInput(diaryRootOrigin) {
                // Observe completed pointers without consuming them, so set
                // fields, buttons, scrolling, and day swipes keep their normal
                // input behavior.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        event.changes.firstOrNull { it.previousPressed && !it.pressed }?.let { change ->
                            // Match iOS: blank screen chrome dismisses input,
                            // while the whole exercise card preserves focus.
                            val rootPosition = change.position + diaryRootOrigin
                            if (exerciseCardBounds.values.none { it.contains(rootPosition) }) {
                                dismissKeyboard()
                            }
                        }
                    }
                }
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                // Room for the pinned rest countdown while it runs.
                top = if (restTimer != null) 136.dp else 64.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "workout-week-strip") {
                OneLineTextSize {
                    WorkoutWeekStrip(
                        selectedDate = state.selectedDate,
                        workoutCounts = state.workoutCounts,
                        onSelect = {
                            dismissKeyboard()
                            viewModel.selectDate(it)
                        },
                        weekStartsOnMonday = weekStartsOnMonday,
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                    )
                }
            }

            item(key = "workout-burn") {
                WorkoutBurnHero(
                    state = state,
                    displayedBurnCalories = workoutDiaryBurnCalories(state.caloriesBurned, importedWorkoutsForDay),
                    onCalculate = {
                        dismissKeyboard()
                        viewModel.calculateBurn()
                    },
                    modifier = Modifier.workoutDaySwipe(
                        selectedDate = state.selectedDate,
                        onMove = {
                            dismissKeyboard()
                            viewModel.moveDate(it)
                        }
                    )
                )
            }

            // Read-only sessions other apps shared with Health Connect (iOS shows Apple
            // Health workouts in the same place).
            if (importedWorkoutsForDay.isNotEmpty()) {
                item(key = "workout-health-imports") {
                    ImportedHealthWorkoutDayCard(
                        workouts = importedWorkoutsForDay,
                        useMetricDistance = heightUnit != "ftin",
                        modifier = Modifier.workoutDaySwipe(
                            selectedDate = state.selectedDate,
                            onMove = {
                                dismissKeyboard()
                                viewModel.moveDate(it)
                            }
                        )
                    )
                }
            }

            item(key = "workout-day-title") {
                OneLineTextSize {
                    WorkoutDayHeader(
                        selectedDate = state.selectedDate,
                        workoutCount = state.exercises.size,
                        isReordering = isReordering,
                        onToggleReorder = if (state.exercises.size > 1) {
                            {
                                dismissKeyboard()
                                reorderDateKey = if (isReordering) null else selectedDateKey
                            }
                        } else null,
                        modifier = Modifier
                            .workoutDaySwipe(
                                selectedDate = state.selectedDate,
                                onMove = {
                                    dismissKeyboard()
                                    viewModel.moveDate(it)
                                }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { dismissKeyboard() }
                    )
                }
            }

            if (state.exercises.isEmpty()) {
                item(key = "workout-empty") {
                    WorkoutEmptyState(
                        splitTitle = stringResource(state.preferences.split.titleRes),
                        onAdd = { addMenuExpanded = true },
                        modifier = Modifier.workoutDaySwipe(
                            selectedDate = state.selectedDate,
                            onMove = { viewModel.moveDate(it) }
                        )
                    )
                }
            } else {
                itemsIndexed(state.exercises, key = { _, exercise -> exercise.id }) { index, exercise ->
                    val canMoveUp = index > 0
                    val canMoveDown = index < state.exercises.lastIndex
                    val moveUp = { viewModel.moveExercise(exercise.id, -1) }
                    val moveDown = { viewModel.moveExercise(exercise.id, 1) }
                    // Placement-only animation keeps moved cards readable without fading edits.
                    val itemModifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                    if (isReordering) {
                        WorkoutReorderCard(
                            exercise = exercise,
                            visual = exerciseRepository.visualFor(exercise.asExerciseItem(), state.visualGender),
                            position = index + 1,
                            canMoveUp = canMoveUp,
                            canMoveDown = canMoveDown,
                            onMoveUp = moveUp,
                            onMoveDown = moveDown,
                            modifier = itemModifier
                        )
                        return@itemsIndexed
                    }
                    val isSaved = exercise.itemId in state.savedExerciseIds
                    val toggleSaved = { viewModel.toggleSaved(exercise.itemId) }
                    val removeExercise = {
                        dismissKeyboard()
                        viewModel.removeExercise(exercise.id)
                    }
                    // TalkBack users can reorder from the card itself, without entering Reorder.
                    val moveActions = buildList {
                        if (canMoveUp) add(CustomAccessibilityAction(moveUpLabel) { moveUp(); true })
                        if (canMoveDown) add(CustomAccessibilityAction(moveDownLabel) { moveDown(); true })
                    }
                    SwipeableWorkoutExerciseCard(
                        exerciseId = exercise.id,
                        isSaved = isSaved,
                        modifier = itemModifier.onGloballyPositioned { coordinates ->
                            exerciseCardBounds[exercise.id] = coordinates.boundsInRoot()
                        },
                        onToggleSaved = toggleSaved,
                        onRemove = removeExercise
                    ) {
                        WorkoutExerciseCard(
                            exercise = exercise,
                            visual = exerciseRepository.visualFor(exercise.asExerciseItem(), state.visualGender),
                            weightUnit = state.weightUnit,
                            rpeScale = state.preferences.rpeScale,
                            editingDate = state.selectedDate,
                            isSaved = isSaved,
                            lastTimeSummary = viewModel.lastExerciseLiftSummary(exercise.itemId, exercise.name, resources::repsText),
                            moveActions = moveActions,
                            onOpen = { viewModel.openDiaryExercise(exercise) },
                            onShowHistory = {
                                historyRequest = WorkoutExerciseHistoryRequest(exercise.itemId, exercise.name)
                            },
                            onToggleSaved = toggleSaved,
                            onRemove = removeExercise,
                            onSetCount = { viewModel.setSetCount(exercise.id, it) },
                            onWeight = { setId, value -> viewModel.updateWeight(exercise.id, setId, value) },
                            onReps = { setId, value -> viewModel.updateReps(exercise.id, setId, value) },
                            onRpe = { setId, value -> viewModel.updateRpe(exercise.id, setId, value) },
                            restingSetId = restTimer?.takeIf { it.exerciseId == exercise.id }?.setId,
                            onStartRest = if (restAvailable) {
                                { setId -> viewModel.startRest(exercise.id, setId) }
                            } else null,
                            onTimerAction = { viewModel.updateTimer(exercise.id, it) },
                            cardioFields = {
                                CardioDistanceFields(
                                    exercise = exercise,
                                    editingDate = state.selectedDate,
                                    metric = heightUnit != "ftin",
                                    onDistance = { viewModel.setDistance(exercise.id, it) },
                                    onSeconds = { viewModel.setTimerSeconds(exercise.id, it) }
                                )
                            },
                            onEffort = { viewModel.setTimerIntensity(exercise.id, it) }
                        )
                    }
                }
            }

            // Real scrollable space lets the final set move clear of the IME.
            item(key = "workout-extra-space") {
                val shortcutHeight = if (!voiceUi.visible && !hideVoiceShortcut) 72.dp else 0.dp
                Spacer(Modifier.height(BottomNavScrollPadding + 100.dp + shortcutHeight))
            }
        }

        // Pinned at the top so it stays visible above the keyboard while the next set is typed.
        restTimer?.let { timer ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 60.dp)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
            ) {
                WorkoutRestTimerBar(
                    timer = timer,
                    onExtend = viewModel::extendRest,
                    onSkip = viewModel::skipRest
                )
            }
        }

        WorkoutModeToggleButton(
            mode = com.apoorvdarshan.calorietracker.models.WorkoutTabMode.LOG,
            onToggle = {
                dismissKeyboard()
                onShowLibrary()
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 16.dp)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 24.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!voiceUi.visible && !hideVoiceShortcut) {
                val mascots by container.prefs.voiceMascotPreferences.collectAsState(initial = com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences())
                VoiceAssistantButton(profile = mascots.profile, onClick = {
                    dismissKeyboard()
                    container.voiceAssistant.requestStart()
                })
            }
            Box {
                val addWorkoutLabel = stringResource(R.string.workout_add)
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(AppColors.Calorie)
                        .clickable(role = Role.Button) {
                            dismissKeyboard()
                            addMenuExpanded = true
                        }
                        .semantics { contentDescription = addWorkoutLabel },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = AppColors.OnCalorie, modifier = Modifier.size(30.dp))
                }

                SheetGlassDropdownMenu(
                    expanded = addMenuExpanded,
                    onDismissRequest = { addMenuExpanded = false },
                    modifier = Modifier.heightIn(max = 520.dp),
                    menuWidth = 236.dp
                ) {
                    if (state.splitGroups.isEmpty()) {
                        SheetGlassDropdownMenuItem(
                            label = stringResource(R.string.workout_all_exercises),
                            leadingContent = { WorkoutMenuGlyph(workoutMenuGlyphAsset(WorkoutPickerRequest.all().title, emptySet())) },
                            onClick = {
                                addMenuExpanded = false
                                pickerRequest = WorkoutPickerRequest.all()
                            }
                        )
                    } else {
                        state.splitGroups.forEach { group ->
                            SheetGlassDropdownMenuItem(
                                label = LocalExerciseLabels.current.splitGroup(group.title, group.isMuscle),
                                leadingContent = {
                                    WorkoutMenuGlyph(workoutMenuGlyphAsset(group.title, group.muscles))
                                },
                                onClick = {
                                    addMenuExpanded = false
                                    pickerRequest = WorkoutPickerRequest.group(group)
                                }
                            )
                        }
                    }
                    SheetGlassDropdownMenuItem(
                        label = stringResource(R.string.workout_copy_from_day),
                        leadingIcon = Icons.Filled.ContentCopy,
                        onClick = {
                            addMenuExpanded = false
                            copySheetVisible = true
                        }
                    )
                    SheetGlassDropdownMenuItem(
                        label = stringResource(R.string.workout_routine_start),
                        leadingIcon = Icons.AutoMirrored.Outlined.ListAlt,
                        onClick = {
                            addMenuExpanded = false
                            routinesSheetVisible = true
                        }
                    )
                    if (state.exercises.isNotEmpty()) {
                        SheetGlassDropdownMenuItem(
                            label = stringResource(R.string.workout_routine_save),
                            leadingIcon = Icons.Filled.Save,
                            onClick = {
                                addMenuExpanded = false
                                saveRoutineVisible = true
                            }
                        )
                    }
                    SheetGlassDropdownMenuItem(
                        label = stringResource(R.string.workout_source_saved),
                        leadingIcon = Icons.Filled.Bookmark,
                        onClick = {
                            addMenuExpanded = false
                            pickerRequest = WorkoutPickerRequest.saved()
                        }
                    )
                    if (walkRunQuickLogEnabled) {
                        SheetGlassDropdownMenuItem(
                            label = stringResource(R.string.outdoor_activity_walking),
                            leadingIcon = Icons.AutoMirrored.Outlined.DirectionsWalk,
                            onClick = {
                                addMenuExpanded = false
                                outdoorActivitySheet = OutdoorActivityKind.WALKING
                            }
                        )
                        SheetGlassDropdownMenuItem(
                            label = stringResource(R.string.outdoor_activity_running),
                            leadingIcon = Icons.AutoMirrored.Filled.DirectionsRun,
                            onClick = {
                                addMenuExpanded = false
                                outdoorActivitySheet = OutdoorActivityKind.RUNNING
                            }
                        )
                    }
                    SheetGlassDropdownMenuItem(
                        label = stringResource(R.string.workout_create_exercise),
                        leadingIcon = Icons.Filled.AddCircle,
                        onClick = {
                            addMenuExpanded = false
                            onCreateExercise()
                        }
                    )
                    HorizontalDivider(color = workoutsColors().hairline)
                    SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_text_voice), leadingIcon = Icons.Filled.Mic, onClick = {
                        addMenuExpanded = false
                        workoutStartsWithVoice = true
                        workoutVoiceVisible = true
                    })
                    SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_text_menu), leadingIcon = Icons.Filled.Edit, onClick = {
                        addMenuExpanded = false
                        workoutStartsWithVoice = false
                        workoutTextInputVisible = true
                    })
                }
            }
        }
    }

    if (workoutTextInputVisible) com.apoorvdarshan.calorietracker.ui.home.TextInputDialog(
        onDismiss = { workoutTextInputVisible = false },
        onSubmit = { workoutTranscript = it; workoutTextInputVisible = false; textSheetVisible = true },
        examples = listOf(stringResource(R.string.workout_text_example))
    )
    if (workoutVoiceVisible) com.apoorvdarshan.calorietracker.ui.home.VoiceInputSheet(
        container = container,
        onDismiss = { workoutVoiceVisible = false },
        onSubmit = { workoutTranscript = it; workoutVoiceVisible = false; textSheetVisible = true }
    )
    if (textSheetVisible) WorkoutTextSheet(
        container = container, library = exerciseRepository.exercises,
        initialDescription = workoutTranscript, analyzeOnOpen = workoutTranscript.isNotBlank(),
        onStartOver = {
            textSheetVisible = false; workoutTranscript = ""
            if (workoutStartsWithVoice) workoutVoiceVisible = true else workoutTextInputVisible = true
        },
        selectedDate = state.selectedDate, unit = state.weightUnit,
        bodyWeightKg = bodyWeightKg, rpeScale = state.preferences.rpeScale,
        onAdded = { viewModel.selectDate(it); textSheetVisible = false },
        onDismiss = { textSheetVisible = false }
    )

    pickerRequest?.let { request ->
        WorkoutPickerSheet(
            request = request,
            repository = exerciseRepository,
            selectedExerciseIds = state.exercises.mapTo(mutableSetOf()) { it.itemId },
            savedExerciseIds = state.savedExerciseIds,
            initialSource = if (request.isSavedContext) WorkoutPickerSource.SAVED else viewModel.pickerSource(),
            initialFilterState = viewModel.pickerFilter(request.contextId),
            visualGender = state.visualGender,
            preferredEquipment = state.preferences.equipment,
            hidePrimaryFilter = request.muscles.isNotEmpty() &&
                state.preferences.split in setOf(
                    com.apoorvdarshan.calorietracker.models.WorkoutSplit.FULL_BODY,
                    com.apoorvdarshan.calorietracker.models.WorkoutSplit.CUSTOM
                ),
            onSourceChange = viewModel::setPickerSource,
            onFilterStateChange = { viewModel.setPickerFilter(request.contextId, it) },
            onToggleExercise = viewModel::toggleExercise,
            onToggleSaved = viewModel::toggleSaved,
            onCreateExercise = {
                pickerRequest = null
                onCreateExercise()
            },
            onEditUserExercise = { id ->
                pickerRequest = null
                onEditUserExercise(id)
            },
            onDismiss = { pickerRequest = null }
        )
    }

    outdoorActivitySheet?.let { activity ->
        OutdoorActivityDurationSheet(
            activity = activity,
            onDismiss = { outdoorActivitySheet = null },
            onLog = { minutes, intensity ->
                viewModel.logQuickOutdoorActivity(activity, minutes, intensity)
            }
        )
    }

    if (copySheetVisible) {
        WorkoutCopySheet(
            targetDate = state.selectedDate,
            days = state.copyDays,
            onCopy = { date, includeSetDetails ->
                viewModel.copyPlan(date, includeSetDetails)
                copySheetVisible = false
            },
            onDismiss = { copySheetVisible = false }
        )
    }

    if (routinesSheetVisible) {
        WorkoutRoutinesSheet(
            routines = state.routines,
            onApply = { routine ->
                viewModel.applyRoutine(routine.id)
                routinesSheetVisible = false
            },
            onRename = { routine, name -> viewModel.renameRoutine(routine.id, name) },
            onDelete = { routine -> viewModel.deleteRoutine(routine.id) },
            onDismiss = { routinesSheetVisible = false }
        )
    }

    if (saveRoutineVisible) {
        WorkoutRoutineNameDialog(
            title = stringResource(R.string.workout_routine_save_title),
            message = stringResource(R.string.workout_routine_save_message),
            onSave = { name ->
                viewModel.saveRoutine(name)
                saveRoutineVisible = false
            },
            onDismiss = { saveRoutineVisible = false }
        )
    }

    historyRequest?.let { request ->
        WorkoutExerciseHistorySheet(
            request = request,
            selectedDate = state.selectedDate,
            before = state.selectedDate,
            weightUnit = state.weightUnit,
            workouts = viewModel.latestPersistedState,
            onDismiss = { historyRequest = null }
        )
    }

    state.noticeRes?.let { messageRes ->
        FudGlassDialog(onDismissRequest = viewModel::dismissNotice) {
            Text(
                text = stringResource(R.string.workout_log_first_title),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(messageRes),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FudGlassTextButton(text = stringResource(R.string.action_ok), onClick = viewModel::dismissNotice)
            }
        }
    }
}

@Composable
private fun WorkoutMenuGlyph(asset: String) {
    AsyncImage(
        model = asset,
        contentDescription = null,
        colorFilter = ColorFilter.tint(AppColors.Calorie),
        modifier = Modifier.size(20.dp)
    )
}

private fun workoutMenuGlyphAsset(title: String, muscles: Set<String>): String {
    if (muscles.size == 1) return muscleGlyphAsset(muscles.first())
    val key = when {
        title.contains("push", ignoreCase = true) -> "group_push"
        title.contains("pull", ignoreCase = true) -> "group_pull"
        title.contains("upper", ignoreCase = true) -> "group_upper"
        title.contains("lower", ignoreCase = true) ||
            title.contains("leg", ignoreCase = true) ||
            title.contains("quad", ignoreCase = true) ||
            title.contains("hamstring", ignoreCase = true) -> "group_lower"
        title.contains("core", ignoreCase = true) || title.contains("ab", ignoreCase = true) -> "abs"
        title.contains("arm", ignoreCase = true) ||
            title.contains("bicep", ignoreCase = true) ||
            title.contains("tricep", ignoreCase = true) -> "group_arms"
        title.contains("back", ignoreCase = true) ||
            title.contains("lat", ignoreCase = true) ||
            title.contains("trap", ignoreCase = true) -> "group_back"
        title.contains("chest", ignoreCase = true) -> "chest"
        title.contains("shoulder", ignoreCase = true) -> "shoulders"
        else -> "generic"
    }
    return "file:///android_asset/muscle/muscle_icon_$key.png"
}

@Composable
private fun WorkoutBurnHero(
    state: WorkoutDiaryUiState,
    displayedBurnCalories: Int?,
    onCalculate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(176.dp)) {
            WorkoutLogBurnButton(
                isCalculating = state.isCalculatingBurn,
                onCalculate = onCalculate,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        OneLineTextSize {
            AppCard(padding = PaddingValues(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    WorkoutMetric(
                        label = stringResource(R.string.workout_metric_sets),
                        value = state.performedSetCount.formattedWholeNumber(),
                        active = state.performedSetCount > 0,
                        modifier = Modifier.weight(1f)
                    )
                    MetricDivider()
                    WorkoutMetric(
                        label = stringResource(R.string.nav_workouts),
                        value = state.exercises.size.formattedWholeNumber(),
                        active = state.exercises.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                    MetricDivider()
                    WorkoutMetric(
                        label = stringResource(R.string.workout_text_reps),
                        value = state.repCount.formattedWholeNumber(),
                        active = state.repCount > 0,
                        modifier = Modifier.weight(1f)
                    )
                    MetricDivider()
                    WorkoutMetric(
                        label = stringResource(R.string.workout_metric_burn),
                        value = displayedBurnCalories?.let { energyText(it) } ?: "-- ${energyUnitLabel()}",
                        active = displayedBurnCalories != null,
                        modifier = Modifier.weight(1f),
                        icon = Icons.Filled.LocalFireDepartment
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkoutLogBurnButton(
    isCalculating: Boolean,
    onCalculate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "workout-burn-press"
    )
    val description = stringResource(
        if (isCalculating) R.string.workout_burn_calculating_description else R.string.workout_burn_calculate_description
    )
    Box(
        modifier = modifier
            .size(176.dp)
            .scale(scale)
            .clickable(
                enabled = !isCalculating,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onCalculate
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.timer_button_red),
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier.size(156.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isCalculating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(27.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp
                )
            } else {
                Icon(
                    Icons.Filled.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(27.dp)
                )
            }
            Spacer(Modifier.height(5.dp))
            // Larger text sizes are applied by hand, only as far as the words stay on the red.
            val current = LocalDensity.current
            val base = Density(current.density, minOf(current.fontScale, 1f))
            val title = stringResource(if (isCalculating) R.string.workout_burn_calculating else R.string.workout_burn_calculate)
            val titleSize = if (isCalculating) 18.sp else 22.sp
            val titleFit = burnTextFit(title, titleSize, TextUnit.Unspecified, room = 104.dp, density = base)
            val caption = stringResource(R.string.workout_burn_caption)
            val captionFit = burnTextFit(caption, 9.sp, 0.4.sp, room = 80.dp, density = base)
            fun growth(size: TextUnit) = with(current) { size.toPx() } / with(base) { size.toPx() }
            // Only the caption may get smaller than its normal size, for long translations.
            val titleScale = minOf(growth(titleSize), titleFit.coerceAtLeast(1f))
            val captionScale = minOf(growth(9.sp), captionFit)
            CompositionLocalProvider(LocalDensity provides base) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = titleSize * titleScale,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
                Text(
                    text = caption,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 9.sp * captionScale,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.4.sp * captionScale,
                    maxLines = 1
                )
            }
        }
    }
}

/** How many times its normal width a text on the button can have within [room]. Below 1 when it is too long. */
@Composable
private fun burnTextFit(text: String, size: TextUnit, letterSpacing: TextUnit, room: Dp, density: Density): Float {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.let {
        it.copy(fontSize = size, fontWeight = FontWeight.Black, letterSpacing = if (letterSpacing.isSpecified) letterSpacing else it.letterSpacing)
    }
    return remember(text, style, room, density) {
        val width = measurer.measure(text, style, softWrap = false, maxLines = 1, density = density).size.width
        with(density) { room.toPx() } / width.coerceAtLeast(1)
    }
}

@Composable
private fun WorkoutMetric(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp, stepSize = 0.5.sp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = AppMeaning.EnergyBurn, modifier = Modifier.size(14.dp))
            }
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp, stepSize = 0.5.sp)
            )
        }
    }
}

@Composable
private fun MetricDivider() {
    Box(Modifier.width(1.dp).height(32.dp).background(workoutsColors().hairline))
}

@Composable
private fun WorkoutDayHeader(
    selectedDate: LocalDate,
    workoutCount: Int,
    isReordering: Boolean,
    onToggleReorder: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val title = selectedDateTitle(LocalResources.current, selectedDate)
    BesideOrAbove(
        narrowest = longestWordWidth(title, LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)) + 10.dp,
        modifier = modifier.heightIn(min = 48.dp),
        gap = 10.dp,
        start = {
            // The number of workouts goes under the day where a long button text leaves no room beside it.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                AppSectionTitle(title, Modifier.padding(end = 10.dp))
                Text(
                    text = pluralStringResource(R.plurals.workouts_count, workoutCount, workoutCount),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        },
        end = {
            if (onToggleReorder != null) {
                // A labeled button rather than a hidden long-press drag keeps reordering discoverable.
                AppChip(
                    text = stringResource(if (isReordering) R.string.action_done else R.string.workout_reorder),
                    selected = isReordering,
                    onClick = onToggleReorder,
                    icon = if (isReordering) Icons.Filled.Check else Icons.Filled.SwapVert
                )
            }
        }
    )
}

/** Compact card used while reordering: large, labeled arrows instead of a drag-only gesture. */
@Composable
private fun WorkoutReorderCard(
    exercise: PlannedExercise,
    visual: ExerciseVisual,
    position: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val name = LocalExerciseLabels.current.name(exercise.itemId, exercise.name)
    AppCard(modifier, padding = PaddingValues(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    position.toString(),
                    color = AppColors.Calorie,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(26.dp)
                )
                AnimatedExerciseImage(
                    visual,
                    Modifier.size(48.dp).clip(RoundedCornerShape(AppLayout.FieldCorner)),
                    animatesFrames = false
                )
                Text(
                    name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            WorkoutMoveButton(
                icon = Icons.Filled.KeyboardArrowUp,
                description = stringResource(R.string.workout_move_up_named, name),
                enabled = canMoveUp,
                onClick = onMoveUp
            )
            WorkoutMoveButton(
                icon = Icons.Filled.KeyboardArrowDown,
                description = stringResource(R.string.workout_move_down_named, name),
                enabled = canMoveDown,
                onClick = onMoveDown
            )
        }
    }
}

@Composable
private fun WorkoutMoveButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (enabled) AppColors.Calorie.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun WorkoutEmptyState(
    splitTitle: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.clip(RoundedCornerShape(AppLayout.CardCorner)).clickable(onClick = onAdd),
        padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        AppRow(
            title = stringResource(R.string.workout_day_empty_title),
            subtitle = stringResource(R.string.workout_day_empty_hint, splitTitle),
            icon = Icons.Filled.FitnessCenter,
            color = AppMeaning.EnergyBurn
        )
    }
}

/**
 * Adds iOS-style row gestures without hiding the card's visible Save and Delete buttons.
 * A leading swipe toggles Saved; a trailing swipe removes the exercise from this day.
 */
@Composable
private fun SwipeableWorkoutExerciseCard(
    exerciseId: UUID,
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val saveTriggerPx = with(density) { 120.dp.toPx() }
    val deleteTriggerPx = with(density) { 160.dp.toPx() }
    var offsetPx by remember(exerciseId) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxSwipePx = with(density) { maxWidth.toPx() * 0.58f }
        Box(Modifier.fillMaxWidth()) {
            WorkoutExerciseSwipeBackground(offsetPx = offsetPx, isSaved = isSaved)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(exerciseId, isSaved, maxSwipePx) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-maxSwipePx, maxSwipePx)
                            },
                            onDragEnd = {
                                val finalOffset = offsetPx
                                offsetPx = 0f
                                when {
                                    finalOffset <= -deleteTriggerPx -> onRemove()
                                    finalOffset >= saveTriggerPx -> onToggleSaved()
                                }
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
private fun BoxScope.WorkoutExerciseSwipeBackground(offsetPx: Float, isSaved: Boolean) {
    if (offsetPx == 0f) {
        Box(Modifier.matchParentSize())
        return
    }

    val density = LocalDensity.current
    val trailing = offsetPx < 0f
    val revealWidth = with(density) { abs(offsetPx).toDp() }
    val background = if (trailing) Color(0xFFD32F2F) else Color(0xFF2E7D32)
    val icon = when {
        trailing -> Icons.Filled.DeleteOutline
        isSaved -> Icons.Filled.Bookmark
        else -> Icons.Filled.Save
    }
    val label = when {
        trailing -> R.string.action_delete
        isSaved -> R.string.workout_unsave
        else -> R.string.action_save
    }

    Box(Modifier.matchParentSize().clip(RoundedCornerShape(AppLayout.CardCorner))) {
        Box(
            modifier = Modifier
                .align(if (trailing) Alignment.CenterEnd else Alignment.CenterStart)
                .fillMaxHeight()
                .width(revealWidth)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                if (revealWidth >= 76.dp) {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(label), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WorkoutExerciseCard(
    exercise: PlannedExercise,
    visual: ExerciseVisual,
    modifier: Modifier = Modifier,
    weightUnit: WorkoutWeightUnit,
    rpeScale: WorkoutRpeScale,
    editingDate: LocalDate,
    isSaved: Boolean,
    lastTimeSummary: String?,
    moveActions: List<CustomAccessibilityAction>,
    onOpen: () -> Unit,
    onShowHistory: () -> Unit,
    onToggleSaved: () -> Unit,
    onRemove: () -> Unit,
    onSetCount: (Int) -> Unit,
    onWeight: (UUID, String) -> Unit,
    onReps: (UUID, String) -> Unit,
    onRpe: (UUID, String) -> Unit,
    onTimerAction: (ExerciseTimerAction) -> Unit,
    onEffort: (WorkoutIntensity) -> Unit,
    cardioFields: @Composable () -> Unit,
    /** The set whose rest is counting down, when it belongs to this exercise. */
    restingSetId: UUID? = null,
    /** Null when rest is unavailable (rest timer off, or not today's log). */
    onStartRest: ((UUID) -> Unit)? = null
) {
    val labels = LocalExerciseLabels.current
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .semantics { customActions = moveActions },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedExerciseImage(visual, Modifier.size(56.dp).clip(RoundedCornerShape(AppLayout.FieldCorner)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    labels.name(exercise.itemId, exercise.name),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (stacksForLargeText) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    labels.muscles(exercise.primaryMuscles, "Unspecified") + " · " + labels.term(exercise.equipment),
                    color = grey,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = if (stacksForLargeText) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.workout_open_instructions),
                tint = grey,
                modifier = Modifier.size(20.dp)
            )
        }

        if (!exercise.isCardio && !lastTimeSummary.isNullOrBlank()) {
            Text(
                stringResource(R.string.workout_last_time, lastTimeSummary),
                color = grey,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = if (stacksForLargeText) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        WorkoutCardControls(exercise, rpeScale, onSetCount, onEffort, onShowHistory) {
            WorkoutExerciseTimer(exercise, onTimerAction)
            IconButton(onClick = onToggleSaved, modifier = Modifier.size(ControlWidth, 48.dp)) {
                Icon(
                    if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = stringResource(if (isSaved) R.string.workout_unsave_exercise else R.string.workout_save_exercise),
                    tint = if (isSaved) AppColors.Calorie else grey,
                    modifier = Modifier.size(20.dp)
                )
            }
            // The icon, not its touch area, lines up with the card's edge.
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .width(ControlWidth - ControlInset)
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .size(ControlWidth, 48.dp)
            ) {
                Icon(
                    Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.workout_text_remove),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (exercise.isCardio) cardioFields() else Column {
            WorkoutSetHeadings(weightUnit, showsRest = onStartRest != null)
            exercise.sets.forEachIndexed { index, set ->
                key(editingDate, set.id) {
                    WorkoutSetRow(
                        index = index,
                        set = set,
                        weightUnit = weightUnit,
                        rpeScale = set.rpeScale ?: rpeScale,
                        onWeight = { onWeight(set.id, it) },
                        onReps = { onReps(set.id, it) },
                        onRpe = { onRpe(set.id, it) },
                        isResting = restingSetId == set.id,
                        onStartRest = onStartRest?.let { start -> { start(set.id) } }
                    )
                }
            }
        }
    }
}

private val ControlWidth = 44.dp
private val ControlInset = 12.dp

/**
 * How many sets (for cardio, which has no RPE fields, the effort), History and the timer, save and
 * remove [icons]. History is always whole: it is an icon where its word has no room, and the sets
 * text shrinks before that icon does.
 */
@Composable
private fun WorkoutCardControls(
    exercise: PlannedExercise,
    rpeScale: WorkoutRpeScale,
    onSetCount: (Int) -> Unit,
    onEffort: (WorkoutIntensity) -> Unit,
    onShowHistory: () -> Unit,
    icons: @Composable () -> Unit
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val stacks = stacksForLargeText
    val history = stringResource(R.string.workout_history)
    val besideIcons = maxWidth - (ControlWidth * 3 - ControlInset)
    val amount: @Composable () -> Unit
    val showsHistoryWord: Boolean
    if (exercise.isCardio) {
        amount = { WorkoutEffortChip(effort = WorkoutBurnEstimator.timerIntensity(exercise, rpeScale), onSelect = onEffort) }
        showsHistoryWord = false
    } else {
        val sets = pluralStringResource(R.plurals.workout_sets_count, exercise.sets.size, exercise.sets.size)
        val setsWidth = semiBoldWidth(sets, 14.sp)
        val historyWidth = semiBoldWidth(history, 15.sp)
        val room = if (stacks) maxWidth else besideIcons - 40.dp
        val fits = setsWidth + 80.dp <= room
        val button = if (fits) 40.dp else 36.dp
        amount = { WorkoutSetsControl(exercise.sets.size, sets, button, room - button * 2, onSetCount) }
        showsHistoryWord = historyWidth <= if (stacks) besideIcons else besideIcons - 80.dp - setsWidth - 8.dp
    }
    val historyButton: @Composable RowScope.() -> Unit = {
        if (exercise.isCardio) Spacer(Modifier.weight(1f))
        else WorkoutHistoryButton(history, showsHistoryWord, onShowHistory, Modifier.weight(1f))
    }
    if (stacks) Column {
        amount()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            historyButton()
            icons()
        }
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // The weighted box lets a long translation ellipsize instead of squeezing the buttons.
        if (exercise.isCardio) Box(Modifier.weight(1f)) { amount() } else {
            amount()
            historyButton()
        }
        icons()
    }
}

@Composable
private fun semiBoldWidth(text: String, size: TextUnit): Dp {
    val style = LocalTextStyle.current.copy(fontSize = size, fontWeight = FontWeight.SemiBold)
    val width = rememberTextMeasurer().measure(text, style, maxLines = 1, softWrap = false).size.width
    return with(LocalDensity.current) { (width + 1).toDp() }
}

@Composable
private fun WorkoutSetsControl(count: Int, text: String, buttonWidth: Dp, textWidth: Dp, onSetCount: (Int) -> Unit) {
    val smallest = with(LocalDensity.current) { 10.dp.toSp() }
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onSetCount(count - 1) },
            enabled = count > 1,
            modifier = Modifier.size(buttonWidth, 40.dp)
        ) {
            Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.workout_remove_set), modifier = Modifier.size(18.dp))
        }
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            // Two lines only for a text that is too long even at its smallest.
            maxLines = if (semiBoldWidth(text, smallest) <= textWidth) 1 else 2,
            lineHeight = 1.2.em,
            autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = 14.sp, stepSize = 0.25.sp),
            modifier = Modifier.widthIn(max = textWidth)
        )
        IconButton(
            onClick = { onSetCount(count + 1) },
            enabled = count < 12,
            modifier = Modifier.size(buttonWidth, 40.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.workout_add_blank_set), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun WorkoutHistoryButton(label: String, showsWord: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = if (stacksForLargeText) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        if (showsWord) {
            Text(label, color = AppColors.Calorie, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        } else {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.History, contentDescription = label, tint = AppColors.Calorie, modifier = Modifier.size(20.dp))
            }
        }
    }
}

internal val WorkoutIntensity.labelRes: Int
    get() = when (this) {
        WorkoutIntensity.LIGHT -> R.string.workout_effort_light
        WorkoutIntensity.MODERATE -> R.string.workout_effort_moderate
        WorkoutIntensity.VIGOROUS -> R.string.workout_effort_vigorous
    }

@Composable
private fun WorkoutEffortChip(
    effort: WorkoutIntensity,
    onSelect: (WorkoutIntensity) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val effortLabel = stringResource(effort.labelRes)
    val chipLabel = stringResource(R.string.workout_effort_value, effortLabel)
    Box {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(AppColors.Calorie.copy(alpha = 0.12f))
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                chipLabel,
                color = AppColors.Calorie,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
        }
        SheetGlassDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, menuWidth = 200.dp) {
            WorkoutIntensity.entries.forEach { option ->
                SheetGlassDropdownMenuItem(
                    label = stringResource(option.labelRes),
                    selected = option == effort,
                    reserveSelectionSlot = true,
                    onClick = {
                        expanded = false
                        if (option != effort) onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun WorkoutExerciseTimer(
    exercise: PlannedExercise,
    onAction: (ExerciseTimerAction) -> Unit
) {
    // Choosing an effort first stores an empty timer; it still reads as "Start timer".
    val timer = exercise.timer?.takeIf { it.hasStarted }
    var now by remember { mutableStateOf(Instant.now()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<ExerciseTimerAction?>(null) }
    LaunchedEffect(timer) {
        now = Instant.now()
        while (timer?.isRunning == true) {
            delay(1_000)
            now = Instant.now()
        }
    }
    val elapsed = (timer?.elapsedSeconds(now) ?: 0.0).toLong()
    val time = if (elapsed >= 3_600) {
        String.format(Locale.US, "%d:%02d:%02d", elapsed / 3_600, elapsed / 60 % 60, elapsed % 60)
    } else {
        String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)
    }
    val name = LocalExerciseLabels.current.name(exercise.itemId, exercise.name)
    Box {
        IconButton(
            onClick = { if (timer == null) onAction(ExerciseTimerAction.START) else menuExpanded = true },
            modifier = Modifier.size(ControlWidth, 48.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    if (timer?.isRunning == true) Icons.Filled.Timer else Icons.Outlined.Timer,
                    contentDescription = when {
                        timer == null -> stringResource(R.string.workout_timer_start_for, name)
                        timer.isRunning -> stringResource(R.string.workout_timer_options_running, name, time)
                        timer.isSaved -> stringResource(R.string.workout_timer_options_saved, name, time)
                        else -> stringResource(R.string.workout_timer_options_paused, name, time)
                    },
                    tint = if (timer == null) MaterialTheme.colorScheme.onSurfaceVariant else AppColors.Calorie,
                    modifier = Modifier.size(20.dp)
                )
                if (timer != null) Text(time, color = AppColors.Calorie, fontSize = 9.sp, maxLines = 1)
            }
        }
        SheetGlassDropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, menuWidth = 200.dp) {
            SheetGlassDropdownMenuItem(label = stringResource(if (timer?.isRunning == true) R.string.workout_timer_pause else R.string.workout_timer_resume), onClick = {
                menuExpanded = false
                onAction(if (timer?.isRunning == true) ExerciseTimerAction.PAUSE else ExerciseTimerAction.RESUME)
            })
            if (timer?.isSaved != true) SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_timer_stop), onClick = {
                menuExpanded = false
                onAction(ExerciseTimerAction.STOP)
            })
            SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_timer_restart), onClick = {
                menuExpanded = false
                pendingAction = ExerciseTimerAction.RESTART
            })
            SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_timer_discard), onClick = {
                menuExpanded = false
                pendingAction = ExerciseTimerAction.DISCARD
            })
        }
    }
    pendingAction?.let { action ->
        FudGlassDialog(onDismissRequest = { pendingAction = null }) {
            Text(
                stringResource(if (action == ExerciseTimerAction.RESTART) R.string.workout_timer_restart_title else R.string.workout_timer_discard_title),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(stringResource(R.string.workout_timer_clear_message, name), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FudGlassTextButton(text = stringResource(R.string.action_cancel), onClick = { pendingAction = null })
                FudGlassTextButton(text = stringResource(if (action == ExerciseTimerAction.RESTART) R.string.workout_timer_restart_action else R.string.action_discard), onClick = {
                    pendingAction = null
                    onAction(action)
                })
            }
        }
    }
}

internal val SetSpacing = 8.dp
internal val SetNameWidth = 47.dp
internal val SetRestWidth = 36.dp

/** Says once per card what the three number columns are. TalkBack gets it from the fields. */
@Composable
internal fun WorkoutSetHeadings(weightUnit: WorkoutWeightUnit, showsRest: Boolean) {
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetSpacing)
    ) {
        if (!stacksForLargeText) Spacer(Modifier.width(SetNameWidth))
        listOf(weightUnit.storageValue, stringResource(R.string.workout_text_reps), "RPE").forEach { title ->
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
                modifier = Modifier.weight(1f)
            )
        }
        if (showsRest && !stacksForLargeText) Spacer(Modifier.width(SetRestWidth))
    }
}

@Composable
internal fun WorkoutSetRow(
    index: Int,
    set: PlannedSet,
    weightUnit: WorkoutWeightUnit,
    rpeScale: WorkoutRpeScale,
    onWeight: (String) -> Unit,
    onReps: (String) -> Unit,
    onRpe: (String) -> Unit,
    isResting: Boolean = false,
    onStartRest: (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val name = stringResource(R.string.workout_set_number, index + 1)
    val fields: @Composable RowScope.() -> Unit = {
        WorkoutSetField(
            value = set.displayWeight(weightUnit),
            editingKey = weightUnit,
            sanitize = { proposed, _ -> WorkoutSetInput.weight(proposed) },
            onValueChange = onWeight,
            placeholder = weightUnit.storageValue,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f)
        )
        WorkoutSetField(
            value = set.reps,
            sanitize = { proposed, _ -> WorkoutSetInput.reps(proposed) },
            onValueChange = onReps,
            placeholder = stringResource(R.string.workout_text_reps),
            keyboardType = KeyboardType.Number,
            modifier = Modifier.weight(1f)
        )
        val rpeHelp = stringResource(when (rpeScale) {
            WorkoutRpeScale.STRENGTH -> R.string.workout_rpe_help_strength
            WorkoutRpeScale.CR10 -> R.string.workout_rpe_help_cr10
            WorkoutRpeScale.BORG -> R.string.workout_rpe_help_borg
        })
        WorkoutSetField(
            value = set.rpe,
            editingKey = rpeScale,
            sanitize = rpeScale::sanitize,
            onValueChange = onRpe,
            placeholder = "RPE",
            keyboardType = if (rpeScale.allowsDecimalInput) KeyboardType.Decimal else KeyboardType.Number,
            modifier = Modifier.weight(1f).semantics { contentDescription = rpeHelp },
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() })
        )
    }
    if (stacksForLargeText) {
        // Large numbers need the whole width, so the set's name goes above them.
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                if (onStartRest != null) {
                    WorkoutRestSetButton(setNumber = index + 1, isResting = isResting, onClick = onStartRest)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SetSpacing), content = fields)
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetSpacing)
    ) {
        WorkoutSetName(index)
        fields()
        if (onStartRest != null) {
            WorkoutRestSetButton(setNumber = index + 1, isResting = isResting, onClick = onStartRest)
        }
    }
}

/** "Set 1" beside the fields. A long word for "Set" gets smaller, then leaves only the number, which is never cut off. */
@Composable
internal fun WorkoutSetName(index: Int) {
    val name = stringResource(R.string.workout_set_number, index + 1)
    val smallest = with(LocalDensity.current) { 9.dp.toSp() }
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Medium)
    val width = measurer.measure(name, style.copy(fontSize = smallest), maxLines = 1, softWrap = false).size.width
    val fits = with(LocalDensity.current) { width < SetNameWidth.roundToPx() }
    Text(
        if (fits) name else "${index + 1}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = style,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = 15.sp, stepSize = 0.5.sp),
        modifier = Modifier.width(SetNameWidth).semantics { if (!fits) contentDescription = name }
    )
}

@Composable
internal fun WorkoutSetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    imeAction: ImeAction = ImeAction.Next,
    editingKey: Any = Unit,
    enabled: Boolean = true,
    sanitize: (String, String) -> String = { proposed, _ -> proposed }
) {
    val editor = remember(editingKey) { WorkoutFieldEditor(value) }
    LaunchedEffect(value, editor) { editor.receive(value) }
    BasicTextField(
        value = editor.value,
        onValueChange = { proposed ->
            editor.edit(proposed, sanitize)?.let(onValueChange)
        },
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
            textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(AppColors.Calorie),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = keyboardActions,
        modifier = modifier
            .onFocusChanged { editor.setFocused(it.isFocused) }
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(AppLayout.FieldCorner))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(horizontal = 6.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                if (editor.value.text.isEmpty()) {
                    Text(
                        placeholder,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
                    )
                }
                inner()
            }
        }
    )
}

@Composable
private fun WorkoutWeekStrip(
    selectedDate: LocalDate,
    workoutCounts: Map<LocalDate, Int>,
    onSelect: (LocalDate) -> Unit,
    weekStartsOnMonday: Boolean,
    modifier: Modifier = Modifier
) {
    val firstDay = remember(weekStartsOnMonday) {
        if (weekStartsOnMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    }
    val today = remember { LocalDate.now() }
    val currentWeekStart = remember(today, firstDay) { startOfWeek(today, firstDay) }
    val targetWeek = remember(selectedDate, currentWeekStart, firstDay) {
        val selectedStart = startOfWeek(selectedDate, firstDay)
        val difference = ChronoUnit.WEEKS.between(currentWeekStart, selectedStart).toInt()
        (CURRENT_WORKOUT_WEEK + difference).coerceIn(0, CURRENT_WORKOUT_WEEK)
    }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = targetWeek)
    val fling = rememberSnapFlingBehavior(lazyListState = state)

    LaunchedEffect(targetWeek) {
        if (state.firstVisibleItemIndex != targetWeek) state.animateScrollToItem(targetWeek)
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val pageWidth = maxWidth
        LazyRow(state = state, flingBehavior = fling, modifier = Modifier.fillMaxWidth()) {
            items((0 until WORKOUT_WEEKS).toList()) { weekIndex ->
                val weekStart = currentWeekStart.plusWeeks((weekIndex - CURRENT_WORKOUT_WEEK).toLong())
                Row(Modifier.width(pageWidth)) {
                    repeat(7) { dayIndex ->
                        val date = weekStart.plusDays(dayIndex.toLong())
                        WorkoutDayTile(
                            date = date,
                            isSelected = date == selectedDate,
                            isToday = date == today,
                            count = workoutCounts[date] ?: 0,
                            // The visible days in the current week are all
                            // selectable for planning, including tomorrow.
                            // Horizontal forward swipes remain capped at today.
                            enabled = true,
                            onClick = { onSelect(date) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutDayTile(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    count: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.32f)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale),
            color = if (isSelected) AppColors.Calorie else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(
                    when {
                        isSelected -> Modifier.background(AppColors.Calorie, CircleShape)
                        isToday -> Modifier.border(1.5.dp, AppColors.Calorie.copy(alpha = 0.35f), CircleShape)
                        else -> Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                date.dayOfMonth.toString(),
                color = when {
                    isSelected -> AppColors.OnCalorie
                    isToday -> AppColors.Calorie
                    else -> MaterialTheme.colorScheme.onSurface
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Box(
            Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(if (count > 0) AppColors.Calorie else Color.Transparent)
        )
    }
}

private fun Modifier.workoutDaySwipe(
    selectedDate: LocalDate,
    onMove: (Long) -> Unit
): Modifier = pointerInput(selectedDate) {
    var accumulated = 0f
    val threshold = 80.dp.toPx()
    detectHorizontalDragGestures(
        onDragStart = { accumulated = 0f },
        onDragCancel = { accumulated = 0f },
        onHorizontalDrag = { change, amount ->
            accumulated += amount
            change.consume()
        },
        onDragEnd = {
            when {
                accumulated > threshold -> onMove(-1L)
                accumulated < -threshold && selectedDate.isBefore(LocalDate.now()) -> onMove(1L)
            }
            accumulated = 0f
        }
    )
}

private fun startOfWeek(date: LocalDate, firstDay: DayOfWeek): LocalDate {
    val daysBack = ((date.dayOfWeek.value - firstDay.value) + 7) % 7
    return date.minusDays(daysBack.toLong())
}

internal fun selectedDateTitle(resources: Resources, date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> resources.getString(R.string.widget_today)
    today.plusDays(1) -> resources.getString(R.string.workout_day_tomorrow)
    today.minusDays(1) -> resources.getString(R.string.workout_day_yesterday)
    else -> date.format(weekdayMonthDayFormatter())
}

/**
 * Reorder mode belongs to the day it was started on. It ends when another day is
 * selected or fewer than two exercises remain, so returning to that day (or adding
 * an exercise back) shows the normal cards instead of silently resuming it.
 */
internal fun retainedReorderDateKey(reorderDateKey: String?, selectedDateKey: String, exerciseCount: Int): String? =
    reorderDateKey?.takeIf { it == selectedDateKey && exerciseCount > 1 }
