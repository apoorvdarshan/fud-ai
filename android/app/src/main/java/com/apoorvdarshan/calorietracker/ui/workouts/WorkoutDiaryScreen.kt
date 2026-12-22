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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.data.ExerciseVisual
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
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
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
                    Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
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
                    HorizontalDivider(color = workoutsColors().hairline.copy(alpha = 0.45f))
                    SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_text_voice), leadingIcon = Icons.Filled.Mic, onClick = {
                        addMenuExpanded = false
                        workoutStartsWithVoice = true
                        workoutVoiceVisible = true
                    })
                    SheetGlassDropdownMenuItem(label = stringResource(R.string.workout_text_menu), leadingIcon = Icons.Filled.Add, onClick = {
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
            weightUnit = state.weightUnit,
            history = viewModel.exerciseLiftHistory(request.itemId, request.name),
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

        FudGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            padding = 10.dp
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WorkoutMetric(
                    label = stringResource(R.string.workout_metric_sets),
                    value = state.performedSetCount.formattedWholeNumber(),
                    icon = Icons.Filled.Checklist,
                    active = state.performedSetCount > 0,
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                WorkoutMetric(
                    label = stringResource(R.string.nav_workouts),
                    value = state.exercises.size.formattedWholeNumber(),
                    icon = Icons.Filled.FitnessCenter,
                    active = state.exercises.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                WorkoutMetric(
                    label = stringResource(R.string.workout_text_reps),
                    value = state.repCount.formattedWholeNumber(),
                    icon = Icons.Filled.Repeat,
                    active = state.repCount > 0,
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                WorkoutMetric(
                    label = stringResource(R.string.workout_metric_burn),
                    value = displayedBurnCalories?.let { energyText(it) } ?: "-- ${energyUnitLabel()}",
                    icon = Icons.Filled.LocalFireDepartment,
                    active = displayedBurnCalories != null,
                    modifier = Modifier.weight(1f)
                )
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
            Text(
                text = stringResource(if (isCalculating) R.string.workout_burn_calculating else R.string.workout_burn_calculate),
                color = Color.White,
                fontSize = if (isCalculating) 18.sp else 22.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
            Text(
                text = stringResource(R.string.workout_burn_caption),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WorkoutMetric(
    label: String,
    value: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val color = if (active) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Column(
        modifier = modifier.padding(horizontal = 7.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Text(
            text = value,
            color = color,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 14.sp,
                maxFontSize = 24.sp,
                stepSize = 0.5.sp
            )
        )
    }
}

@Composable
private fun MetricDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(44.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.46f))
    )
}

@Composable
private fun WorkoutDayHeader(
    selectedDate: LocalDate,
    workoutCount: Int,
    isReordering: Boolean,
    onToggleReorder: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.FitnessCenter, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = selectedDateTitle(LocalResources.current, selectedDate),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = pluralStringResource(R.plurals.workouts_count, workoutCount, workoutCount),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        if (onToggleReorder != null) {
            Spacer(Modifier.width(10.dp))
            // A labeled button rather than a hidden long-press drag keeps reordering discoverable.
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(AppColors.Calorie.copy(alpha = if (isReordering) 1f else 0.13f))
                    .clickable(role = Role.Button, onClick = onToggleReorder)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val tint = if (isReordering) Color.White else AppColors.Calorie
                Icon(
                    if (isReordering) Icons.Filled.Check else Icons.Filled.SwapVert,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(if (isReordering) R.string.action_done else R.string.workout_reorder),
                    color = tint,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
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
    FudGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        padding = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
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
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(26.dp)
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                ) {
                    AnimatedExerciseImage(visual, Modifier.fillMaxSize(), animatesFrames = false)
                }
                Text(
                    name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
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
            .background(AppColors.Calorie.copy(alpha = if (enabled) 0.14f else 0.05f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun WorkoutEmptyState(
    splitTitle: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    FudGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onAdd),
        cornerRadius = 20.dp,
        padding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.workout_day_empty_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.workout_day_empty_hint, splitTitle),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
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

    Box(Modifier.matchParentSize().clip(RoundedCornerShape(24.dp))) {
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
    /** The set whose rest is counting down, when it belongs to this exercise. */
    restingSetId: UUID? = null,
    /** Null when rest is unavailable (rest timer off, or not today's log). */
    onStartRest: ((UUID) -> Unit)? = null
) {
    FudGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        padding = 0.dp
    ) {
        val labels = LocalExerciseLabels.current
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .semantics { customActions = moveActions },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                        .border(
                            0.7.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    AnimatedExerciseImage(visual, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        labels.name(exercise.itemId, exercise.name),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        labels.muscles(exercise.primaryMuscles, "Unspecified") + " · " + labels.term(exercise.equipment),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.57f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.workout_open_instructions),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f),
                    modifier = Modifier.size(20.dp)
                )
            }

            if (!exercise.isCardio) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!lastTimeSummary.isNullOrBlank()) {
                        Text(
                            stringResource(R.string.workout_last_time, lastTimeSummary),
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    Text(
                        stringResource(R.string.workout_history),
                        modifier = Modifier.clickable(onClick = onShowHistory),
                        color = AppColors.Calorie,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!exercise.isCardio) {
                    Icon(Icons.Filled.Checklist, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { onSetCount(exercise.sets.size - 1) },
                        enabled = exercise.sets.size > 1,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.workout_remove_set), modifier = Modifier.size(18.dp))
                    }
                    Text(
                        pluralStringResource(R.plurals.workout_sets_count, exercise.sets.size, exercise.sets.size),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(54.dp)
                    )
                    IconButton(
                        onClick = { onSetCount(exercise.sets.size + 1) },
                        enabled = exercise.sets.size < 12,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.workout_add_blank_set), modifier = Modifier.size(18.dp))
                    }
                } else {
                    // Cardio has no RPE fields, so effort is chosen directly (Moderate by default).
                    // The weighted box lets a long translation ellipsize instead of squeezing the buttons.
                    Box(Modifier.weight(1f)) {
                        WorkoutEffortChip(
                            effort = WorkoutBurnEstimator.timerIntensity(exercise, rpeScale),
                            onSelect = onEffort
                        )
                    }
                }
                WorkoutExerciseTimer(exercise, onTimerAction)
                IconButton(onClick = onToggleSaved, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(if (isSaved) R.string.workout_unsave_exercise else R.string.workout_save_exercise),
                        tint = if (isSaved) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.workout_text_remove),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.82f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (!exercise.isCardio) Column {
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
                    if (index < exercise.sets.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 54.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            thickness = 0.6.dp
                        )
                    }
                }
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
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                chipLabel,
                color = AppColors.Calorie,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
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
            modifier = Modifier.size(48.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.Timer,
                    contentDescription = when {
                        timer == null -> stringResource(R.string.workout_timer_start_for, name)
                        timer.isRunning -> stringResource(R.string.workout_timer_options_running, name, time)
                        timer.isSaved -> stringResource(R.string.workout_timer_options_saved, name, time)
                        else -> stringResource(R.string.workout_timer_options_paused, name, time)
                    },
                    tint = if (timer == null) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f) else AppColors.Calorie,
                    modifier = Modifier.size(19.dp)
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
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            stringResource(R.string.workout_set_number, index + 1),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.width(47.dp)
        )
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
        if (onStartRest != null) {
            WorkoutRestSetButton(setNumber = index + 1, isResting = isResting, onClick = onStartRest)
        }
    }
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
    sanitize: (String, String) -> String = { proposed, _ -> proposed }
) {
    val editor = remember(editingKey) { WorkoutFieldEditor(value) }
    LaunchedEffect(value, editor) { editor.receive(value) }
    val shape = RoundedCornerShape(11.dp)
    BasicTextField(
        value = editor.value,
        onValueChange = { proposed ->
            editor.edit(proposed, sanitize)?.let(onValueChange)
        },
        singleLine = true,
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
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
            .height(39.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.62f))
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .padding(horizontal = 7.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (editor.value.text.isEmpty()) {
                    Text(
                        placeholder,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1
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
            color = if (isSelected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(
                    when {
                        isSelected -> Modifier
                            .shadow(6.dp, CircleShape, ambientColor = AppColors.Calorie.copy(alpha = 0.3f))
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(AppColors.CalorieStart, AppColors.CalorieEnd)))
                        isToday -> Modifier.border(1.5.dp, AppColors.Calorie.copy(alpha = 0.35f), CircleShape)
                        else -> Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                date.dayOfMonth.toString(),
                color = when {
                    isSelected -> Color.White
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
