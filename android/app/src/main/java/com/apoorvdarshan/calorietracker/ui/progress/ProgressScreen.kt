package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import android.text.format.DateUtils
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.ui.components.DecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.components.SplitDecimalWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.weightWheelsKg
import com.apoorvdarshan.calorietracker.ui.settings.NutritionPickerSheet
import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.monthYearFormatter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.CumulativeEnergyBalance
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.models.MaintenanceRecord
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.home.SheetDatePickerDialog
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleLogButton
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleWeighInSheet
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Verbatim port of ios/calorietracker/ContentView.swift > struct ProgressTabView,
 * including the per-section components in ProgressComponents.swift.
 *
 * Layout (top -> bottom):
 *   1. Time range menu — 1W / 1M / 3M / 6M / 1Y / All / Custom (the user's own dates)
 *   2. WeightChartSection — Weight title + Log Weight pill + StatBadges
 *      (Current, Goal, Net Change, Average) + line chart with green dashed goal rule
 *   3. WeightHistoryLink — only shown if any weight entries exist; shows
 *      count + chevron, opens AllWeightHistorySheet. BodyFatHistoryLink
 *      mirrors it for body-fat entries, opening AllBodyFatHistorySheet
 *   4. CalorieChartSection — Calories title + Avg badge + bar chart of
 *      per-day calories with calorieGradient bars (dimmed below goal,
 *      pink above goal — same as iOS)
 *   5. MacroAveragesSection — averages over the selected time range,
 *      one MacroProgressRow per macro
 */
enum class TimeRange(@StringRes val labelRes: Int, val days: Int) {
    WEEK(R.string.progress_range_week, 7),
    MONTH(R.string.progress_range_month, 30),
    THREE_MONTHS(R.string.progress_range_3m, 90),
    SIX_MONTHS(R.string.progress_range_6m, 180),
    YEAR(R.string.progress_range_year, 365),
    ALL_TIME(R.string.progress_range_all, 3650);

    /** Inclusive local days covered by this range. [offset] steps back whole windows
     *  (0 = the window ending [today], 1 = the one just before it) so the rolling
     *  windows stay contiguous while browsing past periods. */
    fun dateRange(today: LocalDate = LocalDate.now(), offset: Int = 0): Pair<LocalDate, LocalDate> {
        val end = today.minusDays(days.toLong() * offset.coerceAtLeast(0))
        val start = end.minusDays((days - 1).toLong())
        return start to end
    }

    /** All has no earlier window to step back to. */
    val supportsPeriodNavigation: Boolean get() = this != ALL_TIME
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(container: AppContainer, showChallengesInitially: Boolean = false) {
    var destination by rememberSaveable {
        mutableStateOf(if (showChallengesInitially) ProgressDestination.WEEKLY_CHALLENGE else ProgressDestination.MY_PROGRESS)
    }
    val requestedScreen by container.navigator.requestedNestedScreen.collectAsState()
    LaunchedEffect(requestedScreen) {
        val requested = when (requestedScreen) {
            FudAIRoutes.WEEKLY_CHALLENGE -> ProgressDestination.WEEKLY_CHALLENGE
            FudAIRoutes.PROGRESS -> ProgressDestination.MY_PROGRESS
            else -> return@LaunchedEffect
        }
        if (container.navigator.requestedNestedScreen.compareAndSet(requestedScreen, null)) destination = requested
    }
    LaunchedEffect(destination) {
        container.navigator.progressScreen.value = if (destination == ProgressDestination.WEEKLY_CHALLENGE) {
            FudAIRoutes.WEEKLY_CHALLENGE
        } else FudAIRoutes.PROGRESS
    }
    // null until DataStore answers, so a restored Health selection isn't dropped early.
    val showHealthAge by container.prefs.showHealthAge.collectAsState(initial = null)
    val showDietQuality by container.prefs.showDietQualityScore.collectAsState(initial = null)
    val healthOff = showHealthAge == false && showDietQuality == false
    val destinations = ProgressDestination.entries.filter { it != ProgressDestination.HEALTH || !healthOff }
    LaunchedEffect(healthOff) {
        if (healthOff && destination == ProgressDestination.HEALTH) destination = ProgressDestination.MY_PROGRESS
    }
    val destinationState = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ProgressDestinationSelector(
            selected = destination,
            onSelect = { destination = it },
            destinations = destinations,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)
        )
        Box(Modifier.weight(1f)) {
            destinationState.SaveableStateProvider(destination.name) {
                when (destination) {
                    ProgressDestination.MY_PROGRESS -> MyProgressContent(container)
                    ProgressDestination.WEEKLY_CHALLENGE -> WeeklyChallengeScreen(container)
                    ProgressDestination.HEALTH -> MyProgressContent(container, healthOnly = true)
                }
            }
        }
    }
}

private const val WEIGHT_FORECAST_KEY = "weightForecast"

/** Scrolls down until the item with [key] is at the top. Items further down aren't laid out yet,
 *  so it steps through the list to find one. */
private suspend fun LazyListState.animateScrollToKey(key: Any) {
    while (layoutInfo.visibleItemsInfo.none { it.key == key }) {
        val step = layoutInfo.viewportSize.height * 0.6f
        if (!canScrollForward || animateScrollBy(step) == 0f) return
    }
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { animateScrollToItem(it.index) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyProgressContent(container: AppContainer, healthOnly: Boolean = false) {
    val vm: ProgressViewModel = viewModel(factory = ProgressViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val foods by container.foodRepository.entries.collectAsState(initial = emptyList())
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val calorieDisplayRange by container.prefs.calorieDisplayRange.collectAsState(initial = 0 to 0)
    val optionalNutrientGoals by container.prefs.optionalNutrientGoals.collectAsState(
        initial = OptionalNutrientGoals.Default
    )
    // Read-only sessions other apps shared with Health Connect (#479); never part of the burn math.
    val importedWorkouts by container.importedHealthWorkoutRepository.workouts.collectAsState(initial = emptyList())
    val heightUnit by container.prefs.heightUnit.collectAsState(initial = "cm")
    // null until DataStore answers, so a restored Steps selection isn't reset early.
    val healthConnectEnabled by container.prefs.healthConnectEnabled.collectAsState(initial = null)
    // Bumped when the app returns to the foreground (ON_START after ON_STOP, so not on
    // first show): re-probes the steps grant, which may have changed in Health Connect
    // meanwhile, and re-reads the steps on screen, which keep counting while away.
    var foregroundEpoch by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> stopped = true
                Lifecycle.Event.ON_START -> if (stopped) {
                    stopped = false
                    foregroundEpoch++
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val weightMetric = weightUnit == "kg"
    val history by container.prefs.maintenanceHistory.collectAsState(initial = emptyList())
    val allWeights by container.weightRepository.entries.collectAsState(initial = emptyList())

    // Fud AI Wrapped 2026: a banner while its season lasts (shared/wrapped/README.md).
    val wrappedBanner = com.apoorvdarshan.calorietracker.ui.wrapped.rememberWrappedBannerData(container)
    var range by rememberSaveable { mutableStateOf(TimeRange.WEEK) }
    // Whole windows stepped back from the current one. Session-only and keyed on
    // the range, so switching 1W / 1M / … always lands on the current window.
    var periodOffset by rememberSaveable(range) { mutableIntStateOf(0) }
    // The dates picked for Custom (#831), kept the way the range itself is, so coming
    // back to Custom restores them. While Custom is selected, `range` keeps the rolling
    // window it was left on.
    var customDays by rememberSaveable(stateSaver = CustomProgressRange.Saver) {
        mutableStateOf<CustomProgressRange?>(null)
    }
    var customSelected by rememberSaveable { mutableStateOf(false) }
    var showCustomRange by rememberSaveable { mutableStateOf(false) }
    // The dates Custom is showing; null while a rolling window is selected.
    val activeCustomDays = customDays.takeIf { customSelected }
    var showAddDialog by remember { mutableStateOf(false) }
    // "From Scale" is offered while the Bluetooth scale is turned on. The sheet is presented
    // from here, not from the button: turning the feature off inside it takes the button
    // away, and the sheet must not go with it.
    val bluetoothScale by container.bluetoothScale.state.collectAsState()
    var showScaleWeighIn by rememberSaveable { mutableStateOf(false) }
    var showAddBodyFatDialog by remember { mutableStateOf(false) }
    var showAllWeights by remember { mutableStateOf(false) }
    var showAllBodyFats by remember { mutableStateOf(false) }
    var showAllWorkouts by remember { mutableStateOf(false) }
    var showImportedWorkouts by remember { mutableStateOf(false) }
    var workoutPendingDelete by remember { mutableStateOf<WorkoutSession?>(null) }
    var selectedMetric by rememberSaveable { mutableStateOf(ProgressMetric.WEIGHT) }

    // Filter weights + body fats to range
    val (rangeStartDate, rangeEndDate) = activeCustomDays?.let { it.start to it.end }
        ?: range.dateRange(offset = periodOffset)
    val zone = ZoneId.systemDefault()
    val rangeStart = rangeStartDate.atStartOfDay(zone).toInstant()
    val rangeEndExclusive = rangeEndDate.plusDays(1).atStartOfDay(zone).toInstant()
    val filteredWeights = ui.entries
        .filter { it.date >= rangeStart && it.date < rangeEndExclusive }
        .sortedBy { it.date }
    val filteredBodyFats = ui.bodyFatEntries
        .filter { it.date >= rangeStart && it.date < rangeEndExclusive }
        .sortedBy { it.date }
    val reliableWorkoutBurnSessions = remember(ui.workoutBurnSessions) {
        ui.workoutBurnSessions.filter { session ->
            session.caloriesBurned?.let { it in 1..5_000 } == true &&
                runCatching { LocalDate.parse(session.diaryDateKey) }.isSuccess
        }
    }
    val filteredWorkouts = reliableWorkoutBurnSessions.filter { session ->
        runCatching { LocalDate.parse(session.diaryDateKey) }.getOrNull()?.let { date ->
            date in rangeStartDate..rangeEndDate
        } == true
    }
    // How far back Custom may start: the first day anything Progress charts was recorded,
    // or the All window's first day while there is nothing yet.
    fun earliestRecordedDay(): LocalDate {
        val instants = listOfNotNull(
            ui.entries.minOfOrNull { it.date },
            ui.bodyFatEntries.minOfOrNull { it.date },
            foods.minOfOrNull { it.timestamp },
            importedWorkouts.minOfOrNull { it.startedAt }
        )
        val days = instants.map { it.atZone(zone).toLocalDate() } +
            reliableWorkoutBurnSessions.mapNotNull { runCatching { LocalDate.parse(it.diaryDateKey) }.getOrNull() }
        return days.minOrNull() ?: TimeRange.ALL_TIME.dateRange().first
    }
    // Body Fat segment only renders when the user has opted in — same visibility
    // rule as iOS: hidden entirely for users who never set body fat OR a goal.
    val bodyFatAvailable = ui.bodyFatEntries.isNotEmpty()
        || ui.profile?.bodyFatPercentage != null
        || ui.profile?.goalBodyFatPercentage != null
    // Steps need the steps-read grant itself, not just Health Connect switched on:
    // partial grants are valid, and connections from before steps were requested lack
    // it. null until probed, so a restored Steps selection isn't reset early. The
    // permission probe swallows failures (cancellation included), so a superseded
    // probe re-checks before publishing.
    var stepsReadable by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(healthConnectEnabled, foregroundEpoch) {
        val readable = when (healthConnectEnabled) {
            null -> null
            false -> false
            true -> container.health.hasStepsRead()
        }
        ensureActive()
        stepsReadable = readable
    }
    val availableMetrics = availableProgressMetrics(
        bodyFatAvailable = bodyFatAvailable,
        workoutHistoryAvailable = reliableWorkoutBurnSessions.isNotEmpty() || importedWorkouts.isNotEmpty(),
        stepsAvailable = stepsReadable == true
    )
    LaunchedEffect(availableMetrics, selectedMetric, stepsReadable) {
        if (stepsReadable != null && selectedMetric !in availableMetrics) {
            selectedMetric = ProgressMetric.WEIGHT
        }
    }

    // Steps are read from Health Connect on demand, only while the Steps metric is
    // showing; changing the window cancels a stale read, and returning to the app
    // re-reads the window on screen.
    var stepDays by remember { mutableStateOf<List<Pair<LocalDate, Int>>?>(null) }
    var stepDaysWindow by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    var stepsHistoryLimited by remember { mutableStateOf(false) }
    LaunchedEffect(selectedMetric, stepsReadable, rangeStartDate, rangeEndDate, foregroundEpoch) {
        val window = rangeStartDate to rangeEndDate
        if (selectedMetric != ProgressMetric.STEPS || stepsReadable != true) {
            stepDays = null
            stepDaysWindow = null
            return@LaunchedEffect
        }
        // A new window shows the spinner; a foreground refresh of the same window
        // keeps its bars until the fresh totals arrive.
        if (stepDaysWindow != window) stepDays = null
        val historyLimited = stepsHistoryMayBeMissing(
            start = rangeStartDate,
            today = LocalDate.now(),
            hasHistoryAccess = container.health.hasHealthDataHistory()
        )
        val days = container.health.readDailyStepTotals(rangeStartDate, rangeEndDate)
        // Never publish a superseded window's totals over the current one.
        ensureActive()
        stepsHistoryLimited = historyLimited
        stepDays = days
        stepDaysWindow = window
    }

    // Health age (28 days) and diet quality (the window on screen), each off the main thread,
    // for the Health view only. healthOnly never changes for one instance of this screen.
    val healthAge = if (healthOnly) rememberHealthAgeSnapshot(
        container, ui.profile, ui.entries, ui.bodyFatEntries, foods, stepsReadable, foregroundEpoch
    ) else null
    val dietQuality = if (healthOnly) rememberDietQualityPeriod(container, foods, rangeStartDate, rangeEndDate, zone) else null
    val showDietQuality by container.prefs.showDietQualityScore.collectAsState(initial = false)

    // Nutrition aggregates load on a background dispatcher. Changing `range`
    // cancels the previous LaunchedEffect so the picker stays interruptible.
    var foodRangeStats by remember { mutableStateOf<ProgressFoodRangeStats?>(null) }
    val maintenanceByDay by androidx.compose.runtime.produceState<Map<LocalDate, Int>>(
        emptyMap(), foodRangeStats, history, ui.profile, allWeights, ui.bodyFatEntries, zone
    ) {
        val profile = ui.profile ?: return@produceState
        val days = foodRangeStats?.dailyCalories ?: return@produceState
        val today = LocalDate.now(zone)
        value = withContext(Dispatchers.Default) {
            days.filter { it.second > 0 }.associate { (date, _) ->
                val planned = profile.planMaintenance?.takeIf { date == today }
                date to (planned ?: MaintenanceRecord.effective(history, date)?.calories
                    ?: EmpiricalMaintenance.reconstructedCalories(date, profile, foods, allWeights, ui.bodyFatEntries, zone))
            }
        }
    }
    var isLoadingFoodRangeStats by remember { mutableStateOf(false) }
    LaunchedEffect(foods, range, rangeStartDate, rangeEndDate, zone, ui.profile, optionalNutrientGoals) {
        if (healthOnly) return@LaunchedEffect
        isLoadingFoodRangeStats = true
        foodRangeStats = null
        val computed = withContext(Dispatchers.Default) {
            computeProgressFoodRangeStats(
                foods = foods,
                dayCount = activeCustomDays?.dayCount ?: range.days,
                endDay = rangeEndDate,
                zone = zone,
                profile = ui.profile,
                optionalGoals = optionalNutrientGoals
            )
        }
        foodRangeStats = computed
        isLoadingFoodRangeStats = false
    }

    // Home's forecast row opens Progress at the forecast card, once the cards around it have loaded.
    val listState = rememberLazyListState()
    val forecastRequested by container.navigator.weightForecastRequested.collectAsState()
    val canScrollToForecast = !healthOnly && forecastRequested && ui.weightForecast != null &&
        foodRangeStats != null && !isLoadingFoodRangeStats
    LaunchedEffect(canScrollToForecast) {
        if (!canScrollToForecast) return@LaunchedEffect
        // Preferences still arriving can reload the cards; a reload cancels this until it is done.
        delay(150)
        listState.animateScrollToKey(WEIGHT_FORECAST_KEY)
        container.navigator.weightForecastRequested.value = false
    }
    if (!healthOnly) DisposableEffect(Unit) {
        onDispose { container.navigator.weightForecastRequested.value = false }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding).testTag("progress.list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = BottomNavScrollPadding
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (!healthOnly) {
                wrappedBanner?.let { data -> item { com.apoorvdarshan.calorietracker.ui.wrapped.WrappedProgressBanner(data, container) } }
            }
            if (healthOnly) {
                val p = ui.profile
                if (healthAge != null) {
                    item { CardSection { HealthAgeCard(healthAge) } }
                } else if (!showDietQuality && p != null && (p.age < 18 || p.heightCm <= 0.0 || p.weightKg <= 0.0)) {
                    // Nothing else is on this view, so say why it is empty.
                    item {
                        CardSection {
                            Text(
                                stringResource(R.string.health_insights_age_needs_profile),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 1. Segmented TimeRange picker. In the Health view it sets the diet quality window.
            if (!healthOnly || showDietQuality) {
                item {
                    TimeRangePicker(
                        selected = range.takeUnless { customSelected },
                        onSelect = { picked ->
                            if (picked != null) {
                                // Leaving Custom lands on the current window, like any other
                                // switch; `periodOffset` only resets itself when `range` changes.
                                if (customSelected) periodOffset = 0
                                customSelected = false
                                range = picked
                            } else {
                                if (customDays == null) {
                                    // First time: start from the window on screen and ask for the dates.
                                    customDays = CustomProgressRange.clamped(
                                        rangeStartDate, rangeEndDate, earliestRecordedDay()
                                    )
                                    showCustomRange = true
                                } else if (customSelected) {
                                    // Tapping Custom again reopens its dates.
                                    showCustomRange = true
                                }
                                customSelected = true
                            }
                        }
                    )
                }

                if (activeCustomDays != null) {
                    item { CustomRangeBar(activeCustomDays) { showCustomRange = true } }
                } else if (range.supportsPeriodNavigation) {
                    item {
                        PeriodNavigator(
                            start = rangeStartDate,
                            end = rangeEndDate,
                            canGoForward = periodOffset > 0,
                            onPrevious = { periodOffset += 1 },
                            onNext = { periodOffset = (periodOffset - 1).coerceAtLeast(0) }
                        )
                    }
                }
            }

            if (healthOnly) {
                dietQuality?.let { scored ->
                    val current = scored.isFor(rangeStartDate, rangeEndDate, zone)
                    item { CardSection { DietQualityCard(scored.result, current) } }
                }
            } else {
                // 2. Progress metric selector. Optional metrics keep their stable
                //    preference order.
                item {
                    ProgressMetricSelector(
                        metrics = availableMetrics,
                        selected = selectedMetric,
                        onSelect = { selectedMetric = it }
                    )
                }

                // 3. Selected metric chart.
                item {
                    CardSection {
                        when (selectedMetric) {
                            ProgressMetric.WEIGHT -> WeightSection(
                                entries = filteredWeights,
                                latest = ui.entries.maxByOrNull { it.date },
                                goalKg = ui.profile?.goalWeightKg,
                                useMetric = weightMetric,
                                onLogWeight = { showAddDialog = true },
                                onLogFromScale = if (bluetoothScale.isEnabled) ({ showScaleWeighIn = true }) else null
                            )
                            ProgressMetric.BODY_FAT -> BodyFatSection(
                                entries = filteredBodyFats,
                                latest = ui.bodyFatEntries.maxByOrNull { it.date }?.bodyFatFraction
                                    ?: ui.profile?.bodyFatPercentage,
                                goalFraction = ui.profile?.goalBodyFatPercentage,
                                onLogBodyFat = { showAddBodyFatDialog = true },
                                // The same weigh-in as on the weight card: it logs both.
                                onLogFromScale = if (bluetoothScale.isEnabled) ({ showScaleWeighIn = true }) else null
                            )
                            ProgressMetric.WORKOUTS -> Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                val showsCalculated = reliableWorkoutBurnSessions.isNotEmpty() || importedWorkouts.isEmpty()
                                if (showsCalculated) WorkoutProgressSection(filteredWorkouts)
                                if (importedWorkouts.isNotEmpty()) {
                                    if (showsCalculated) HorizontalDivider()
                                    ImportedWorkoutProgressSection(importedWorkouts, rangeStartDate, rangeEndDate)
                                }
                            }
                            ProgressMetric.STEPS -> StepsProgressSection(
                                days = stepDays,
                                chartStart = rangeStartDate.takeIf {
                                    activeCustomDays != null || range.supportsPeriodNavigation
                                },
                                chartEnd = minOf(rangeEndDate, LocalDate.now()),
                                weekly = showsWeeklyStepBars(rangeStartDate, rangeEndDate),
                                historyMayBeMissing = stepsHistoryLimited
                            )
                        }
                    }
                }

                // 4. The history affordance follows the selected metric instead of stacking
                //    every history row and making Progress unnecessarily tall.
                when (selectedMetric) {
                    ProgressMetric.WEIGHT -> if (ui.entries.isNotEmpty()) {
                        item { WeightHistoryLink(ui.entries.size) { showAllWeights = true } }
                    }
                    ProgressMetric.BODY_FAT -> if (ui.bodyFatEntries.isNotEmpty()) {
                        item { BodyFatHistoryLink(ui.bodyFatEntries.size) { showAllBodyFats = true } }
                    }
                    ProgressMetric.WORKOUTS -> {
                        if (reliableWorkoutBurnSessions.isNotEmpty()) {
                            item {
                                WorkoutHistoryLink(reliableWorkoutBurnSessions.size) { showAllWorkouts = true }
                            }
                        }
                        if (importedWorkouts.isNotEmpty()) {
                            item {
                                ImportedWorkoutHistoryLink(importedWorkouts.size) { showImportedWorkouts = true }
                            }
                        }
                    }
                    ProgressMetric.STEPS -> Unit
                }

                ui.weightForecast?.let { forecast ->
                    item(key = WEIGHT_FORECAST_KEY) {
                        CardSection {
                            WeightForecastCard(
                                summary = forecast,
                                pastWeights = ui.entries,
                                goalKg = ui.profile?.takeIf { it.goal != WeightGoal.MAINTAIN }?.goalWeightKg,
                                useMetric = weightMetric
                            )
                        }
                    }
                }

                // 5–7. Nutrition sections: show a loading card while computing so
                // range switches stay instant and can be interrupted mid-load.
                if (isLoadingFoodRangeStats && foodRangeStats == null) {
                    item {
                        CardSection { ProgressNutritionLoadingCard() }
                    }
                } else {
                    val stats = foodRangeStats
                    if (stats != null) {
                        item {
                            CardSection {
                                Box {
                                    CalorieSection(
                                        dailyCalories = stats.dailyCalories,
                                        calorieGoal = ui.profile?.effectiveCalories ?: 2000
                                    )
                                    if (isLoadingFoodRangeStats) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = AppColors.Calorie
                                        )
                                    }
                                }
                            }
                        }

                        val profile = ui.profile
                        // Shown once every logged day has its own maintenance, so no day is
                        // counted against an old estimate while they load.
                        val everyDayEstimated = stats.dailyCalories.all { it.second <= 0 || maintenanceByDay.containsKey(it.first) }
                        if (profile != null && everyDayEstimated) {
                            val balance = CumulativeEnergyBalance.build(
                                dailyCalories = stats.dailyCalories,
                                // Only the figure for a period with nothing logged, as Home has it today.
                                maintenance = profile.planMaintenance ?: profile.maintenanceBreakdown.maintenanceCalories,
                                maintenanceByDay = maintenanceByDay,
                                goal = profile.goal,
                                currentKg = ui.entries.maxByOrNull { it.date }?.weightKg ?: profile.weightKg,
                                goalKg = profile.goalWeightKg
                            )
                            if (balance.daysCounted >= 2) {
                                item { CardSection { CumulativeBalanceSection(balance, weightMetric) } }
                            }
                        }

                        if (calorieDisplayRange.first > 0 || calorieDisplayRange.second > 0) {
                            item { CardSection { com.apoorvdarshan.calorietracker.ui.settings.CalorieRangeSettings(container.prefs) } }
                        }
                        ui.profile?.let { p ->
                            item {
                                CardSection {
                                    MacroAveragesSection(
                                        avgProtein = stats.avgProtein,
                                        avgCarbs = stats.avgCarbs,
                                        avgFat = stats.avgFat,
                                        proteinGoal = p.effectiveProtein,
                                        carbsGoal = p.effectiveCarbs,
                                        fatGoal = p.effectiveFat
                                    )
                                }
                            }
                        }

                        if (stats.nutrientItems.isNotEmpty()) {
                            item {
                                CardSection {
                                    NutrientAveragesSection(items = stats.nutrientItems)
                                }
                            }
                        }
                    } else {
                        item {
                            CardSection { ProgressNutritionLoadingCard() }
                        }
                    }
                }
            }
        }
    }

    if (showCustomRange) {
        CustomRangeDialog(
            initial = customDays ?: CustomProgressRange(rangeStartDate, rangeEndDate),
            earliest = remember { earliestRecordedDay() },
            onConfirm = { picked ->
                customDays = picked
                customSelected = true
                showCustomRange = false
            },
            onDismiss = { showCustomRange = false }
        )
    }
    if (showAddDialog) {
        // Seed the wheel from the most recent entry, or fall back to the profile
        // weight, or a sane default. Avoids the picker landing on its min row
        // (30 kg) when the user has never logged before.
        val seedKg = ui.entries.maxByOrNull { it.date }?.weightKg
            ?: ui.profile?.weightKg
            ?: 70.0
        val scope = rememberCoroutineScope()
        AddWeightDialog(
            useMetric = weightMetric,
            initialKg = seedKg,
            onUnitChange = { metric ->
                scope.launch { container.prefs.setWeightUnit(if (metric) "kg" else "lbs") }
            },
            onDismiss = { showAddDialog = false }
        ) { kg, day ->
            vm.addWeight(kg, day); showAddDialog = false
        }
    }
    if (showScaleWeighIn) {
        BluetoothScaleWeighInSheet(container = container, onDismiss = { showScaleWeighIn = false })
    }
    if (showAddBodyFatDialog) {
        // Same seeding chain as weight — last entry → profile → 20% fallback.
        val seedFraction = ui.bodyFatEntries.maxByOrNull { it.date }?.bodyFatFraction
            ?: ui.profile?.bodyFatPercentage
            ?: 0.20
        AddBodyFatDialog(initialFraction = seedFraction, onDismiss = { showAddBodyFatDialog = false }) { fraction ->
            vm.addBodyFat(fraction); showAddBodyFatDialog = false
        }
    }
    if (showAllWeights) {
        AllWeightHistorySheet(
            entries = ui.entries.sortedByDescending { it.date },
            useMetric = weightMetric,
            onDelete = vm::deleteWeight,
            onDismiss = { showAllWeights = false }
        )
    }
    if (showAllBodyFats) {
        AllBodyFatHistorySheet(
            entries = ui.bodyFatEntries.sortedByDescending { it.date },
            onDelete = vm::deleteBodyFat,
            onDismiss = { showAllBodyFats = false }
        )
    }
    if (showAllWorkouts) {
        AllWorkoutHistorySheet(
            entries = reliableWorkoutBurnSessions,
            onRequestDelete = { workoutPendingDelete = it },
            onDismiss = { showAllWorkouts = false }
        )
    }
    if (showImportedWorkouts) {
        ImportedWorkoutHistorySheet(
            workouts = importedWorkouts,
            useMetricDistance = heightUnit != "ftin",
            onDismiss = { showImportedWorkouts = false }
        )
    }
    workoutPendingDelete?.let { session ->
        FudGlassDialog(onDismissRequest = { workoutPendingDelete = null }) {
            Text(stringResource(R.string.progress_workout_delete_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.progress_workout_delete_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    vm.deleteWorkoutBurn(session.id)
                    workoutPendingDelete = null
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { workoutPendingDelete = null },
                destructive = true
            )
        }
    }
    if (ui.goalReached) {
        FudGlassDialog(onDismissRequest = { vm.dismissGoalReached() }) {
            Text(stringResource(R.string.progress_goal_reached_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.progress_goal_reached_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_keep_going),
                onPrimary = { vm.dismissGoalReached() }
            )
        }
    }
}

// ── Components ──────────────────────────────────────────────────────

/** The rolling windows followed by Custom, the user's own dates, which is `null` here. */
@Composable
private fun TimeRangePicker(selected: TimeRange?, onSelect: (TimeRange?) -> Unit) {
    // Match iOS `.pickerStyle(.segmented)` for 1W / 1M / … — elevated selected
    // pill on a muted track, not the brand gradient chips.
    val customLabel = stringResource(R.string.progress_range_custom)
    IosStyleSegmentedControl(
        options = TimeRange.values().toList() + null,
        selected = selected,
        label = { range -> if (range != null) stringResource(range.labelRes) else customLabel },
        // A calendar instead of its name, so seven segments still fit a small phone
        // in every language.
        icon = { range -> if (range == null) Icons.Filled.DateRange else null },
        onSelect = onSelect
    )
}

/**
 * Plain iOS-style segmented control used for time range and progress metrics.
 */
@Composable
private fun <T> IosStyleSegmentedControl(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** Drawn in place of the label, which is then what a screen reader says. */
    icon: (T) -> ImageVector? = { null }
) {
    val shape = RoundedCornerShape(16.dp)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val trackFill = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
    } else {
        Color(0xFFE5DAD3).copy(alpha = 0.88f)
    }
    val selectedFill = if (isDark) {
        Color.White.copy(alpha = 0.18f)
    } else {
        Color.White
    }
    val shadowAlpha = if (isDark) 0.16f else 0.06f
    Row(
        modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isDark) 10.dp else 4.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = shadowAlpha),
                spotColor = Color.Black.copy(alpha = shadowAlpha)
            )
            .clip(shape)
            .background(trackFill)
            .border(
                0.7.dp,
                Color.White.copy(alpha = if (isDark) 0.10f else 0.45f),
                shape
            )
            .padding(3.dp)
            .selectableGroup()
    ) {
        options.forEach { option ->
            val isSel = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(13.dp))
                    .then(
                        if (isSel) {
                            Modifier
                                .shadow(
                                    elevation = if (isDark) 2.dp else 3.dp,
                                    shape = RoundedCornerShape(13.dp),
                                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f),
                                    spotColor = Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f)
                                )
                                .background(selectedFill)
                        } else {
                            Modifier.background(Color.Transparent)
                        }
                    )
                    .selectable(
                        selected = isSel,
                        role = Role.Tab,
                        onClick = { onSelect(option) }
                    )
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val contentColor = if (isSel) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                }
                val optionIcon = icon(option)
                if (optionIcon != null) {
                    Icon(
                        optionIcon,
                        contentDescription = label(option),
                        // No taller than a line of the labels beside it.
                        modifier = Modifier.size(18.dp),
                        tint = contentColor
                    )
                } else {
                    Text(
                        label(option),
                        fontSize = 13.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        color = contentColor
                    )
                }
            }
        }
    }
}

/**
 * Arrows + localized date label for stepping through past windows. Arrows instead
 * of a page swipe because the charts already own horizontal drags for their
 * value inspectors.
 */
@Composable
internal fun PeriodNavigator(
    start: LocalDate,
    end: LocalDate,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    previousDescription: String = stringResource(R.string.progress_previous_period),
    nextDescription: String = stringResource(R.string.progress_next_period),
    /** Inside another card: a tinted fill instead of a second glass surface. */
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val label = remember(start, end) { formatProgressPeriod(context, start, end) }
    if (embedded) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.Calorie.copy(alpha = 0.055f))
        ) {
            PeriodNavigatorRow(label, canGoForward, onPrevious, onNext, previousDescription, nextDescription)
        }
    } else {
        FudGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 14.dp,
            padding = 0.dp
        ) {
            PeriodNavigatorRow(label, canGoForward, onPrevious, onNext, previousDescription, nextDescription)
        }
    }
}

@Composable
private fun PeriodNavigatorRow(
    label: String,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    previousDescription: String,
    nextDescription: String
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = previousDescription,
                tint = AppColors.Calorie
            )
        }
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        IconButton(onClick = onNext, enabled = canGoForward) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = nextDescription,
                tint = if (canGoForward) AppColors.Calorie
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
        }
    }
}

/** Localized "Oct 11 – 17" style range label; adds the year once the window leaves
 *  the current year. Noon timestamps keep DateUtils from reading a midnight end as
 *  the previous day. */
internal fun formatProgressPeriod(
    context: android.content.Context,
    start: LocalDate,
    end: LocalDate,
    today: LocalDate = LocalDate.now()
): String {
    val zone = ZoneId.systemDefault()
    val yearFlag = if (start.year != today.year || end.year != today.year) {
        DateUtils.FORMAT_SHOW_YEAR
    } else {
        DateUtils.FORMAT_NO_YEAR
    }
    return DateUtils.formatDateRange(
        context,
        start.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        end.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or yearFlag
    )
}

@Composable
private fun CardSection(content: @Composable () -> Unit) {
    FudGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        padding = 16.dp
    ) { content() }
}

@Composable
private fun WeightSection(
    entries: List<WeightEntry>,
    latest: WeightEntry?,
    goalKg: Double?,
    useMetric: Boolean,
    onLogWeight: () -> Unit,
    /** Opens the weigh-in from the Bluetooth scale; null while that feature is off. */
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // iOS .font(.headline) = 17sp semibold rounded.
            Text(stringResource(R.string.progress_weight_section), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (onLogFromScale != null) {
                // It takes the room the title and Log Weight leave, and shrinks to its icon
                // where that is not enough for its words.
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    BluetoothScaleLogButton(onClick = onLogFromScale)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.clickable(onClick = onLogWeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AddCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.progress_log_weight), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
            }
        }
        if (entries.isEmpty()) {
            // iOS emptyState: centered secondary text inside the card.
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                // Weigh-ins outside this range still exist: say so instead of asking for a first one.
                Text(
                    stringResource(if (latest == null) R.string.progress_log_first_weight else R.string.weight_forecast_no_weigh_ins_in_range),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            val sortedEntries = entries.sortedBy { it.date }
            val netChangeKg = sortedEntries.last().weightKg - sortedEntries.first().weightKg
            val averageKg = sortedEntries.map { it.weightKg }.average()
            val currentLabel = stringResource(R.string.progress_stat_current)
            val goalLabel = stringResource(R.string.progress_stat_goal)
            val netChangeLabel = stringResource(R.string.progress_stat_net_change)
            val averageLabel = stringResource(R.string.progress_stat_average)
            StatBadgeRow(
                buildList {
                    latest?.let {
                        add(currentLabel to formatWeight(it.weightKg, useMetric))
                    }
                    goalKg?.let {
                        add(goalLabel to formatWeight(it, useMetric))
                    }
                    add(netChangeLabel to formatWeightChange(netChangeKg, useMetric))
                    add(averageLabel to formatWeight(averageKg, useMetric))
                }
            )
            WeightChartCanvas(entries = entries, goalKg = goalKg, useMetric = useMetric)
        }
    }
}

@Composable
private fun StatBadgeRow(items: List<Pair<String, String>>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (label, value) ->
            StatBadge(
                label = label,
                value = value,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatBadge(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.Calorie.copy(alpha = 0.055f))
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            value,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp, stepSize = 0.5.sp)
        )
        Text(
            label,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 0.5.sp)
        )
    }
}

@Composable
private fun WeightChartCanvas(entries: List<WeightEntry>, goalKg: Double?, useMetric: Boolean) {
    val displayKg = { kg: Double -> if (useMetric) kg else kg * 2.20462 }
    val sortedEntries = remember(entries) { entries.sortedBy { it.date } }
    val displayWeights = remember(sortedEntries, goalKg, useMetric) {
        sortedEntries.map { if (useMetric) it.weightKg else it.weightKg * 2.20462 } +
            listOfNotNull(goalKg?.let { if (useMetric) it else it * 2.20462 })
    }
    val minW = displayWeights.min()
    val maxW = displayWeights.max()
    val pad = maxOf((maxW - minW) * 0.15, 2.0)
    val ticks = remember(minW, maxW) { weightAxisTicks(minW - pad, maxW + pad) }
    val yMin = ticks.first()
    val yMax = ticks.last()
    val tStart = sortedEntries.first().date.toEpochMilli()
    val tEnd = sortedEntries.last().date.toEpochMilli()
    val singleEntry = sortedEntries.size == 1
    val tRange = maxOf(1L, tEnd - tStart)
    val goalLineColor = Color(0xFF34C759).copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val zone = ZoneId.systemDefault()
    // Labels pick up the year once a longer range crosses a calendar-year
    // boundary — "Jul 2024" instead of an ambiguous "Jul 3" (same iOS rule).
    val spanDays = maxOf(1L, (tEnd - tStart) / 86_400_000L)
    val showsYear = spanDays > 150 &&
        Instant.ofEpochMilli(tStart).atZone(zone).year != Instant.ofEpochMilli(tEnd).atZone(zone).year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    // Dense ranges plot bucket averages so the line stays a readable curve;
    // dots only render while each reading is still distinguishable.
    val points = remember(sortedEntries, useMetric) {
        downsampleTrend(
            sortedEntries.map {
                TrendPoint(it.date.toEpochMilli(), if (useMetric) it.weightKg else it.weightKg * 2.20462)
            }
        )
    }
    val showsDots = points.size <= 31
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val selectedPoint = selectedIndex?.let(points::getOrNull)
    val inspectorDateFormat = remember {
        mediumDateFormatter().withZone(ZoneId.systemDefault())
    }

    Row(Modifier.fillMaxWidth().height(190.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val selectedTargetX = selectedPoint?.let { point ->
                if (singleEntry) canvasWidthPx / 2f
                else ((point.timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
            } ?: 0f
            val animatedInspectorX by animateFloatAsState(
                targetValue = selectedTargetX,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "weightInspectorX"
            )

            fun selectNearest(x: Float) {
                if (points.isEmpty() || canvasWidthPx <= 0f) return
                val clampedX = x.coerceIn(0f, canvasWidthPx)
                val nearest = points.indices.minByOrNull { index ->
                    val pointX = if (singleEntry) canvasWidthPx / 2f else
                        ((points[index].timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
                    kotlin.math.abs(pointX - clampedX)
                } ?: return
                if (nearest != selectedIndex) {
                    selectedIndex = nearest
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(points, canvasWidthPx) {
                        // Gesture position stays local to the pointer coroutine.
                        // Making every pixel of movement Compose state caused a
                        // full chart recomposition and severe input latency on
                        // 6M / 1Y / All ranges.
                        var gestureX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                gestureX = offset.x
                                selectNearest(gestureX)
                            },
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                            onHorizontalDrag = { change, dragAmount ->
                                gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                selectNearest(gestureX)
                                change.consume()
                            }
                        )
                    }
            ) {
                val w = size.width; val h = size.height
                // Horizontal grid + tick marks
                ticks.forEach { tick ->
                    val y = h - (((tick - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }
                // Vertical grid (4 columns) — faint dashed
                for (i in 0..4) {
                    val x = (i.toFloat() / 4f) * w
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f), end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                    )
                }
                goalKg?.let { gk ->
                    val gv = displayKg(gk)
                    val y = h - (((gv - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = goalLineColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                    )
                }
                val offsets = points.map { p ->
                    Offset(
                        if (singleEntry) w / 2f
                        else ((p.timeMs - tStart).toDouble() / tRange * w).toFloat(),
                        h - (((p.value - yMin) / (yMax - yMin)).toFloat() * h)
                    )
                }
                // clipRect: the smoothed curve can overshoot the value range a
                // touch between points — keep it inside the plot like iOS .clipped()
                clipRect {
                    drawPath(
                        smoothTrendAreaPath(offsets, h),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppColors.Calorie.copy(alpha = 0.12f),
                                AppColors.Calorie.copy(alpha = 0.01f)
                            ),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(
                        smoothTrendPath(offsets),
                        AppColors.Calorie,
                        style = Stroke(width = 6f)
                    )
                    if (showsDots) {
                        offsets.forEach { drawCircle(AppColors.Calorie, radius = 6f, center = it) }
                    }

                    selectedPoint?.let { point ->
                        val pointY = h - (((point.value - yMin) / (yMax - yMin)).toFloat() * h)
                        drawLine(
                            color = AppColors.Calorie.copy(alpha = 0.62f),
                            start = Offset(animatedInspectorX, 0f),
                            end = Offset(animatedInspectorX, h),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                        drawCircle(chartSurfaceColor, radius = 11f, center = Offset(animatedInspectorX, pointY))
                        drawCircle(AppColors.Calorie, radius = 6f, center = Offset(animatedInspectorX, pointY))
                    }
                }
            }

            selectedPoint?.let { point ->
                val tooltipWidth = 116.dp
                val tooltipWidthPx = with(density) { tooltipWidth.toPx() }
                val tooltipLeft = (animatedInspectorX - tooltipWidthPx / 2f)
                    .coerceIn(0f, (canvasWidthPx - tooltipWidthPx).coerceAtLeast(0f))
                Column(
                    modifier = Modifier
                        .offset { IntOffset(tooltipLeft.roundToInt(), with(density) { 6.dp.roundToPx() }) }
                        .width(tooltipWidth)
                        .shadow(8.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                        .border(0.75.dp, AppColors.Calorie.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        inspectorDateFormat.format(Instant.ofEpochMilli(point.timeMs)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryColor,
                        maxLines = 1
                    )
                    Text(
                        String.format(Locale.US, "%.1f %s", point.value, if (useMetric) "kg" else "lbs"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
        // Y-axis labels on the right
        Column(
            Modifier.width(36.dp).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(
                    formatTick(tick),
                    fontSize = 11.sp,
                    color = secondaryColor
                )
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry, xLabelFmt, secondaryColor, endPadding = 36.dp)
}

/** X-axis labels under a trend chart, matching the label density of the iOS
 *  charts: five dates aligned with the canvas' quarter gridlines, or
 *  first/middle/last with the year on multi-year spans (wider "MMM yyyy"
 *  labels need the extra room). */
@Composable
private fun TrendXAxisLabels(
    tStart: Long,
    tEnd: Long,
    showsYear: Boolean,
    singleEntry: Boolean,
    fmt: DateTimeFormatter,
    color: Color,
    endPadding: Dp
) {
    val labels = when {
        singleEntry -> listOf(fmt.format(Instant.ofEpochMilli(tStart)))
        showsYear -> listOf(tStart, (tStart + tEnd) / 2, tEnd)
            .map { fmt.format(Instant.ofEpochMilli(it)) }
        else -> (0..4)
            .map { i -> fmt.format(Instant.ofEpochMilli(tStart + (tEnd - tStart) * i / 4)) }
            // Spans of a couple days format to repeating dates — drop the dupes.
            .let { all -> all.filterIndexed { i, label -> i == 0 || label != all[i - 1] } }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, end = endPadding),
        horizontalArrangement = if (labels.size == 1) Arrangement.Center else Arrangement.SpaceBetween
    ) {
        labels.forEach { Text(it, fontSize = 11.sp, color = color) }
    }
}

/** One plotted point on a trend chart — either a raw entry or the average of
 *  a date bucket when the range is too dense to draw every reading. Mirrors
 *  the iOS TrendPoint/downsampled helpers in ProgressComponents.swift. */
private data class TrendPoint(val timeMs: Long, val value: Double)

/** Averages a date-sorted series into equal date buckets once it outgrows
 *  [maxPoints]. Hundreds of raw readings drew every dot on top of its
 *  neighbours and turned the line into a solid band — ~60 bucket averages
 *  keep the trend shape readable. Sparse series pass through untouched. */
private fun downsampleTrend(points: List<TrendPoint>, maxPoints: Int = 60): List<TrendPoint> {
    if (points.size < 2) return points
    val dayMs = 86_400_000L
    val first = points.first().timeMs
    val spanDays = maxOf(1L, (points.last().timeMs - first) / dayMs)
    // Long ranges need fewer interaction targets than short ranges. This keeps
    // the visual trend intact while avoiding dozens of redraws + haptics during
    // a single scrub across a two-year series.
    val adaptiveLimit = minOf(maxPoints, when {
        spanDays <= 45 -> 60
        spanDays <= 100 -> 48
        spanDays <= 200 -> 36
        spanDays <= 400 -> 30
        else -> 24
    })
    if (points.size <= adaptiveLimit) return points
    val bucketMs = Math.ceil(spanDays.toDouble() / adaptiveLimit).toLong().coerceAtLeast(1L) * dayMs
    return points
        .groupBy { (it.timeMs - first) / bucketMs }
        .toSortedMap()
        .values
        .map { bucket ->
            TrendPoint(
                timeMs = bucket.map { it.timeMs }.average().toLong(),
                value = bucket.map { it.value }.average()
            )
        }
}

/** Catmull-Rom smoothed path through [points] — same curve the iOS charts
 *  get from interpolationMethod(.catmullRom). */
/** The points joined by straight lines, in order. */
private fun straightPath(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
}

/** [straightPath] closed down (or up) to [baseY], for the shading under the line. */
private fun straightAreaPath(points: List<Offset>, baseY: Float): Path = straightPath(points).apply {
    if (points.isNotEmpty()) {
        lineTo(points.last().x, baseY)
        lineTo(points.first().x, baseY)
        close()
    }
}

internal fun smoothTrendPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val p0 = points[maxOf(i - 2, 0)]
        val p1 = points[i - 1]
        val p2 = points[i]
        val p3 = points[minOf(i + 1, points.size - 1)]
        path.cubicTo(
            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
            p2.x, p2.y
        )
    }
    return path
}

/** The same smoothed trend closed against the plot floor, used for the quiet
 *  accent wash beneath weight and body-fat lines. */
private fun smoothTrendAreaPath(points: List<Offset>, bottomY: Float): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, bottomY)
    path.lineTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val p0 = points[maxOf(i - 2, 0)]
        val p1 = points[i - 1]
        val p2 = points[i]
        val p3 = points[minOf(i + 1, points.size - 1)]
        path.cubicTo(
            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
            p2.x, p2.y
        )
    }
    path.lineTo(points.last().x, bottomY)
    path.close()
    return path
}

/** Use the enclosing labeled ticks as the plotting domain, not just decoration. */
internal fun weightAxisTicks(min: Double, max: Double): List<Double> =
    niceAxisTicks(min, max, count = 5, coverBounds = true)

/** Compute evenly spaced ticks across the domain with approximately [count] marks. */
private fun niceAxisTicks(min: Double, max: Double, count: Int, coverBounds: Boolean = false): List<Double> {
    val range = max - min
    if (range <= 0) return listOf(min)
    val rawStep = range / (count - 1)
    val mag = Math.pow(10.0, Math.floor(Math.log10(rawStep)))
    val normalized = rawStep / mag
    val niceStep = when {
        normalized < 1.5 -> 1.0
        normalized < 3.0 -> 2.0
        normalized < 7.0 -> 5.0
        else -> 10.0
    } * mag
    val firstTick = (if (coverBounds) Math.floor(min / niceStep) else Math.ceil(min / niceStep)) * niceStep
    val lastTick = if (coverBounds) Math.ceil(max / niceStep) * niceStep else max
    val out = mutableListOf<Double>()
    var v = firstTick
    while (v <= lastTick + 1e-9) {
        out.add(v)
        v += niceStep
    }
    return out
}

internal fun formatTick(value: Double): String =
    if (kotlin.math.abs(value) >= 1000) String.format(Locale.US, "%,d", value.toInt())
    else if (value == value.toInt().toDouble()) value.toInt().toString()
    else String.format(Locale.US, "%.1f", value)

@Composable
private fun WeightHistoryLink(count: Int, onClick: () -> Unit) {
    FudGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 18.dp,
        padding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FudIconBubble(
                icon = Icons.AutoMirrored.Filled.ListAlt,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.progress_weight_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.progress_history_count_format, count, count),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BodyFatHistoryLink(count: Int, onClick: () -> Unit) {
    FudGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 18.dp,
        padding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FudIconBubble(
                icon = Icons.AutoMirrored.Filled.ListAlt,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.progress_body_fat_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    pluralStringResource(R.plurals.progress_history_count_format, count, count),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun WorkoutHistoryLink(count: Int, onClick: () -> Unit) {
    FudGlassSurface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 18.dp,
        padding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FudIconBubble(
                icon = Icons.AutoMirrored.Filled.ListAlt,
                size = 28.dp,
                iconSize = 16.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.progress_workout_history),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    pluralStringResource(
                        R.plurals.progress_workout_history_count_format,
                        count,
                        count
                    ),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** The period's calorie deficit or surplus added up day by day, with what it amounts to
 *  in body fat and how much is left to the goal weight. Dragging across the chart reads
 *  one day's running total into the header; letting go returns it to the period's. */
@Composable
private fun CumulativeBalanceSection(balance: CumulativeEnergyBalance, useMetric: Boolean) {
    val lineColor = AppColors.Calorie
    val context = LocalContext.current
    val selection = remember(balance.points) { mutableStateOf<Int?>(null) }
    val selected = selection.value?.let(balance.points::getOrNull)
    val shownTotal = selected?.second ?: balance.total
    val dateFormat = remember { mediumDateFormatter() }
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Column(Modifier.testTag("progress.cumulativeBalance"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (shownTotal >= 0) R.string.progress_total_deficit else R.string.progress_total_surplus),
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.weight(1f).widthIn(min = 12.dp))
                Text(
                    energyText(kotlin.math.abs(shownTotal)),
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = lineColor, maxLines = 1,
                    modifier = Modifier.testTag("progress.cumulativeBalance.amount")
                )
            }
            // The day being read, or the logged days the total covers. Always one line, so
            // the card keeps its height while dragging.
            Text(
                selected?.let { dateFormat.format(it.first) }
                    ?: formatProgressPeriod(context, balance.points.first().first, balance.points.last().first),
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = secondaryColor, maxLines = 1,
                modifier = Modifier.testTag("progress.cumulativeBalance.date")
            )
        }
        Text(
            stringResource(
                R.string.progress_balance_fat_format,
                formatWeight(kotlin.math.abs(CumulativeEnergyBalance.equivalentKg(shownTotal)), useMetric)
            ),
            fontSize = 14.sp, color = secondaryColor
        )
        CumulativeBalanceChart(balance, selection)
        balance.remainingToGoal?.let {
            Text(stringResource(R.string.progress_balance_to_goal_format, energyText(it)), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            stringResource(R.string.progress_balance_footer_format, energyText(balance.maintenance)),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        )
    }
}

/**
 * The running total drawn like the weight chart: grid, value labels on the right in the
 * selected energy unit, dates underneath, and a dashed line that follows a horizontal drag
 * to the nearest logged day. The solid line across is nought: above it a deficit, below a
 * surplus. [selection] holds the inspected day's index, which the card's header reads.
 */
@Composable
private fun CumulativeBalanceChart(balance: CumulativeEnergyBalance, selection: MutableState<Int?>) {
    val selectedIndex = selection.value
    val energyUnit = LocalEnergyUnit.current
    val values = remember(balance.points, energyUnit) {
        balance.points.map { energyUnit.displayAmount(it.second.toDouble()) }
    }
    // Nought is always on the scale, so the line shows which side of it the total is on.
    val low = minOf(0.0, values.min())
    val high = maxOf(0.0, values.max())
    val pad = maxOf((high - low) * 0.1, 1.0)
    val ticks = remember(low, high) {
        if (low == 0.0 && high == 0.0) {
            // Every day exactly at maintenance: a range around nought, so nought sits in
            // the middle with labels above and below it.
            niceAxisTicks(-100.0, 100.0, count = 5, coverBounds = true)
        } else {
            niceAxisTicks(if (low < 0.0) low - pad else 0.0, if (high > 0.0) high + pad else 0.0, count = 5, coverBounds = true)
        }
    }
    val yMin = ticks.first()
    val yMax = ticks.last().takeIf { it > yMin } ?: (yMin + 1.0)
    val zone = ZoneId.systemDefault()
    val firstDay = balance.points.first().first
    val lastDay = balance.points.last().first
    val tStart = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val tEnd = lastDay.atStartOfDay(zone).toInstant().toEpochMilli()
    // Same year-label rule as the weight chart.
    val showsYear = lastDay.toEpochDay() - firstDay.toEpochDay() > 150 && firstDay.year != lastDay.year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    val lineColor = AppColors.Calorie
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val showsDots = values.size <= 31
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val axisWidth = 48.dp

    Row(Modifier.fillMaxWidth().height(190.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val animatedInspectorX by animateFloatAsState(
                targetValue = selectedIndex?.let { balance.xOf(it, canvasWidthPx) } ?: 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "balanceInspectorX"
            )
            fun selectNearest(x: Float) {
                val nearest = balance.indexNearest(x, canvasWidthPx) ?: return
                if (nearest != selection.value) {
                    selection.value = nearest
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .testTag("progress.cumulativeBalance.chart")
                    .pointerInput(balance.points, canvasWidthPx) {
                        // As on the weight chart: the position stays in the gesture, only
                        // the chosen day is state. Vertical drags stay with the page scroll.
                        var gestureX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                gestureX = offset.x
                                selectNearest(gestureX)
                            },
                            onDragEnd = { selection.value = null },
                            onDragCancel = { selection.value = null },
                            onHorizontalDrag = { change, dragAmount ->
                                gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                selectNearest(gestureX)
                                change.consume()
                            }
                        )
                    }
            ) {
                val w = size.width; val h = size.height
                fun y(value: Double) = h - (((value - yMin) / (yMax - yMin)).toFloat() * h)
                ticks.forEach { tick ->
                    drawLine(gridColor, Offset(0f, y(tick)), Offset(w, y(tick)), strokeWidth = 1f)
                }
                for (i in 0..4) {
                    val x = (i.toFloat() / 4f) * w
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f), end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                    )
                }
                val zeroY = y(0.0)
                drawLine(lineColor.copy(alpha = 0.35f), Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 2f)
                val offsets = values.indices.map { Offset(balance.xOf(it, w), y(values[it])) }
                clipRect {
                    // The wash runs from the line to nought, so a surplus shades below it.
                    // Straight segments: the days are spaced by date, and a smoothed curve
                    // could bend back across a long gap and show two totals for one date.
                    drawPath(straightAreaPath(offsets, zeroY), lineColor.copy(alpha = 0.08f))
                    drawPath(straightPath(offsets), lineColor, style = Stroke(width = 6f))
                    if (showsDots) offsets.forEach { drawCircle(lineColor, radius = 6f, center = it) }
                    selectedIndex?.let(offsets::getOrNull)?.let { point ->
                        drawLine(
                            color = lineColor.copy(alpha = 0.62f),
                            start = Offset(animatedInspectorX, 0f),
                            end = Offset(animatedInspectorX, h),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                        drawCircle(chartSurfaceColor, radius = 11f, center = Offset(animatedInspectorX, point.y))
                        drawCircle(lineColor, radius = 6f, center = Offset(animatedInspectorX, point.y))
                    }
                }
            }
        }
        Column(
            Modifier.width(axisWidth).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(formatTick(tick), fontSize = 11.sp, color = secondaryColor, maxLines = 1)
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry = false, xLabelFmt, secondaryColor, endPadding = axisWidth)
}

@Composable
private fun CalorieSection(dailyCalories: List<Pair<LocalDate, Int>>, calorieGoal: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.progress_calories_section), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (dailyCalories.isNotEmpty()) {
                val avg = dailyCalories.sumOf { it.second } / dailyCalories.size
                val energyUnit = LocalEnergyUnit.current
                Text(
                    stringResource(
                        energyUnit.pick(R.string.progress_avg_format, R.string.progress_avg_format_kj),
                        energyUnit.displayValue(avg)
                    ),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
        if (dailyCalories.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.progress_no_food),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            // The chart plots, labels and inspects display units; storage stays kcal.
            val energyUnit = LocalEnergyUnit.current
            val shownDays = remember(dailyCalories, energyUnit) {
                dailyCalories.map { (day, kcal) -> day to energyUnit.displayValue(kcal) }
            }
            CalorieBarChart(dailyCalories = shownDays, goal = energyUnit.displayValue(calorieGoal))
        }
    }
}

@Composable
internal fun CalorieBarChart(dailyCalories: List<Pair<LocalDate, Int>>, goal: Int) {
    val maxValue = dailyCalories.maxOf { it.second }.coerceAtLeast(goal).toDouble()
    val gradientStart = AppColors.CalorieStart
    val gradientEnd = AppColors.CalorieEnd
    val goalColor = AppColors.Calorie.copy(alpha = 0.4f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val ticks = niceAxisTicks(0.0, maxValue, count = 5)
    val yTop = ticks.last().coerceAtLeast(maxValue)
    val xLabelFmt = remember { monthDayFormatter() }
    val haptic = LocalHapticFeedback.current
    var selectedIndex by remember(dailyCalories) { mutableStateOf<Int?>(null) }
    val inspectorDateFormat = remember {
        DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(Locale.getDefault())
    }

    Column {
        Row(Modifier.fillMaxWidth().height(190.dp)) {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.Calorie.copy(alpha = 0.025f))
            ) {
                val barAreaWidthPx = with(density) { maxWidth.toPx() }
                val n = dailyCalories.size
                // Cap bar width so single-day / very-sparse charts don't render as
                // one giant block, but keep the cap generous enough that a 1W view
                // fills the card width and leaves each bar a slot wide enough to
                // hold its "Apr 18" label underneath.
                val maxBarPx = with(density) { 60.dp.toPx() }
                val (startX, barWidth, gap) = calorieBarGeometry(barAreaWidthPx, n, maxBarPx)
                val selectedBarIndex = selectedIndex?.takeIf { it in 0 until n }

                fun select(x: Float) {
                    val index = calorieBarIndexAt(x, startX, barWidth, gap, n) ?: return
                    if (index != selectedIndex) {
                        selectedIndex = index
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }

                Canvas(
                    Modifier
                        .fillMaxSize()
                        .testTag("progress.calorieChart")
                        // Tap pins a day's value (tap it again to clear); a horizontal
                        // drag scrubs across bars. Vertical drags stay with the page scroll.
                        // Keyed on the data, like selectedIndex: another period with the
                        // same bar count must restart these handlers, or they keep
                        // writing the previous period's discarded selection state.
                        .pointerInput(dailyCalories, barAreaWidthPx) {
                            detectTapGestures { offset ->
                                val index = calorieBarIndexAt(offset.x, startX, barWidth, gap, n)
                                if (index == null || index == selectedIndex) {
                                    selectedIndex = null
                                } else {
                                    select(offset.x)
                                }
                            }
                        }
                        .pointerInput(dailyCalories, barAreaWidthPx) {
                            var gestureX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    gestureX = offset.x
                                    select(gestureX)
                                },
                                onDragEnd = { selectedIndex = null },
                                onDragCancel = { selectedIndex = null },
                                onHorizontalDrag = { change, dragAmount ->
                                    gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                    select(gestureX)
                                    change.consume()
                                }
                            )
                        }
                ) {
                    val pxW = size.width; val pxH = size.height
                    ticks.forEach { tick ->
                        val y = pxH - ((tick / yTop).toFloat() * pxH)
                        drawLine(gridColor, Offset(0f, y), Offset(pxW, y), strokeWidth = 1f)
                    }
                    // Per-bar guides only while slots are at least as wide as the old
                    // fixed 2px bar + 4px gap; denser periods would turn them into a wash.
                    if (barWidth + gap >= 6f) for (i in 0 until n) {
                        val cx = startX + i * (barWidth + gap) + barWidth / 2f
                        drawLine(
                            color = gridColor,
                            start = Offset(cx, 0f), end = Offset(cx, pxH),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                        )
                    }
                    val goalY = pxH - ((goal / yTop).toFloat() * pxH)
                    drawLine(
                        color = goalColor,
                        start = Offset(0f, goalY), end = Offset(pxW, goalY),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                    )
                    dailyCalories.forEachIndexed { i, (_, cals) ->
                        val barH = ((cals / yTop).toFloat() * pxH)
                        val x = startX + i * (barWidth + gap)
                        val y = pxH - barH
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(gradientEnd, gradientStart),
                                startY = y, endY = pxH
                            ),
                            topLeft = Offset(x, y),
                            size = Size(barWidth, barH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f, 7f),
                            alpha = if (selectedBarIndex == null || selectedBarIndex == i) 1f else 0.4f
                        )
                    }
                    selectedBarIndex?.let { i ->
                        val cx = startX + i * (barWidth + gap) + barWidth / 2f
                        drawLine(
                            color = AppColors.Calorie.copy(alpha = 0.62f),
                            start = Offset(cx, 0f), end = Offset(cx, pxH),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                    }
                }

                selectedBarIndex?.let { i ->
                    val (day, cals) = dailyCalories[i]
                    val tooltipWidth = 116.dp
                    val tooltipWidthPx = with(density) { tooltipWidth.toPx() }
                    val cx = startX + i * (barWidth + gap) + barWidth / 2f
                    val tooltipLeft = (cx - tooltipWidthPx / 2f)
                        .coerceIn(0f, (barAreaWidthPx - tooltipWidthPx).coerceAtLeast(0f))
                    Column(
                        modifier = Modifier
                            .offset { IntOffset(tooltipLeft.roundToInt(), with(density) { 6.dp.roundToPx() }) }
                            .width(tooltipWidth)
                            .shadow(8.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                            .border(0.75.dp, AppColors.Calorie.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            inspectorDateFormat.format(day),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryColor,
                            maxLines = 1
                        )
                        Text(
                            stringResource(LocalEnergyUnit.current.valueFormatRes, cals),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
            Column(
                Modifier.width(44.dp).fillMaxSize().padding(start = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                ticks.reversed().forEach { tick ->
                    Text(formatTick(tick), fontSize = 11.sp, color = secondaryColor)
                }
            }
        }
        // X-axis date labels — anchored to each bar's center using the same geometry.
        // Label box = slot width (barWidth + gap) capped at 52dp so dense 1W charts
        // don't overlap labels. For ranges with many bars, pickXLabelIndices has
        // already downsampled to ~7 labels.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val areaWidthDp = maxWidth
                val areaWidthPx = with(density) { areaWidthDp.toPx() }
                val n = dailyCalories.size
                val maxBarPx = with(density) { 60.dp.toPx() }
                val (startX, barWidth, gap) = calorieBarGeometry(areaWidthPx, n, maxBarPx)
                val slotPx = barWidth + gap
                val slotDp = with(density) { slotPx.toDp() }
                // "Apr 18" at 11sp is ~38dp wide; add tiny breathing room.
                val minLabelDp = 40.dp
                val slotStep = if (slotDp >= minLabelDp) 1
                    else Math.ceil((minLabelDp.value / slotDp.value).toDouble()).toInt().coerceAtLeast(1)
                val pickedIndices = buildList {
                    var i = 0
                    while (i < n) { add(i); i += slotStep }
                    if (last() != n - 1) add(n - 1)
                }.distinct()
                val labelBoxWidth = if (slotStep == 1) slotDp else minLabelDp.coerceAtLeast(slotDp)
                pickedIndices.forEach { i ->
                    val cxPx = startX + i * (barWidth + gap) + barWidth / 2f
                    val cxDp = with(density) { cxPx.toDp() }
                    Box(
                        Modifier
                            .width(labelBoxWidth)
                            .offset(x = cxDp - labelBoxWidth / 2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            xLabelFmt.format(dailyCalories[i].first),
                            fontSize = 11.sp,
                            color = secondaryColor,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.width(44.dp))
        }
    }
}

/** Centred bar layout shared by the calorie chart, its date labels and its inspector. */
internal data class CalorieBarGeometry(val startX: Float, val barWidth: Float, val gap: Float)

/**
 * Lays out [count] bars across [areaWidth]: a 4px gap with bars up to [maxBarWidth],
 * until a long, densely logged period no longer fits 2px bars. Then the gap shrinks
 * (down to 1px) and finally bar and gap scale together, so the whole group always
 * fits — the latest days stay visible and within reach of the inspector instead of
 * running off the plot's right edge.
 */
internal fun calorieBarGeometry(areaWidth: Float, count: Int, maxBarWidth: Float): CalorieBarGeometry {
    val n = count.coerceAtLeast(1)
    val fixedGapWidth = (areaWidth - 4f * (n - 1)) / n
    val (barWidth, gap) = when {
        fixedGapWidth >= 2f -> fixedGapWidth.coerceAtMost(maxBarWidth) to 4f
        n > 1 && (areaWidth - 2f * n) / (n - 1) >= 1f -> 2f to (areaWidth - 2f * n) / (n - 1)
        else -> (areaWidth / n).let { slot -> slot * 2f / 3f to slot / 3f }
    }
    val totalWidth = barWidth * n + gap * (n - 1)
    return CalorieBarGeometry(((areaWidth - totalWidth) / 2f).coerceAtLeast(0f), barWidth, gap)
}

/** Index of the calorie bar nearest [x], using the same centred-group geometry
 *  CalorieBarChart draws with. Null only when there are no bars. */
internal fun calorieBarIndexAt(x: Float, startX: Float, barWidth: Float, gap: Float, count: Int): Int? {
    if (count <= 0) return null
    val slot = barWidth + gap
    if (slot <= 0f) return 0
    return ((x - startX - barWidth / 2f) / slot).roundToInt().coerceIn(0, count - 1)
}

/** Pick at most [maxLabels] evenly-spaced bar indices for x-axis labelling. */
private fun pickXLabelIndices(n: Int, maxLabels: Int = 7): List<Int> {
    if (n <= 0) return emptyList()
    if (n <= maxLabels) return (0 until n).toList()
    val step = (n - 1).toFloat() / (maxLabels - 1)
    return (0 until maxLabels).map { i -> (i * step).toInt().coerceIn(0, n - 1) }.distinct()
}

@Composable
private fun MacroAveragesSection(
    avgProtein: Double, avgCarbs: Double, avgFat: Double,
    proteinGoal: Int, carbsGoal: Int, fatGoal: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.progress_macro_averages), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        MacroProgressRow(stringResource(R.string.macro_protein), avgProtein, proteinGoal, stringResource(R.string.unit_g))
        MacroProgressRow(stringResource(R.string.macro_carbs), avgCarbs, carbsGoal, stringResource(R.string.unit_g))
        MacroProgressRow(stringResource(R.string.macro_fat), avgFat, fatGoal, stringResource(R.string.unit_g))
    }
}


internal data class ProgressFoodRangeStats(
    val dailyCalories: List<Pair<LocalDate, Int>>,
    val avgProtein: Double,
    val avgCarbs: Double,
    val avgFat: Double,
    val nutrientItems: List<NutrientAverageItem>
)

/** [endDay] is the newest local day in the window (today unless the user is browsing
 *  a past period); the window covers [dayCount] days up to it. */
internal fun computeProgressFoodRangeStats(
    foods: List<FoodEntry>,
    dayCount: Int,
    endDay: LocalDate = LocalDate.now(),
    zone: ZoneId,
    profile: com.apoorvdarshan.calorietracker.models.UserProfile?,
    optionalGoals: OptionalNutrientGoals
): ProgressFoodRangeStats {
    val rangeStart = endDay.minusDays((dayCount - 1).toLong())
    val buckets = linkedMapOf<LocalDate, MutableList<FoodEntry>>()
    for (entry in foods) {
        val day = entry.timestamp.atZone(zone).toLocalDate()
        if (day < rangeStart || day > endDay) continue
        buckets.getOrPut(day) { mutableListOf() }.add(entry)
    }

    val nutrients = HomeTopNutrient.entries.filter {
        it != HomeTopNutrient.PROTEIN && it != HomeTopNutrient.CARBS && it != HomeTopNutrient.FAT
    }
    val dailyCalories = mutableListOf<Pair<LocalDate, Int>>()
    var totalP = 0.0
    var totalC = 0.0
    var totalF = 0.0
    var loggedDays = 0
    val nutrientTotals = mutableMapOf<HomeTopNutrient, Double>().withDefault { 0.0 }

    for (day in buckets.keys.sorted()) {
        val dayEntries = buckets[day].orEmpty()
        if (dayEntries.isEmpty()) continue
        val calories = dayEntries.sumOf { it.calories }
        if (calories > 0) dailyCalories.add(day to calories)
        totalP += dayEntries.sumOf { it.protein }
        totalC += dayEntries.sumOf { it.carbs }
        totalF += dayEntries.sumOf { it.fat }
        loggedDays += 1
        for (nutrient in nutrients) {
            nutrientTotals[nutrient] = nutrientTotals.getValue(nutrient) + nutrient.current(dayEntries)
        }
    }

    if (loggedDays == 0) {
        return ProgressFoodRangeStats(dailyCalories, 0.0, 0.0, 0.0, emptyList())
    }
    val divisor = loggedDays.toDouble()
    val nutrientItems = nutrients.mapNotNull { nutrient ->
        val average = nutrientTotals.getValue(nutrient) / divisor
        val goal = nutrient.goal(profile, optionalGoals)
        if (average < 0.05 && goal == 0) null
        else NutrientAverageItem(
            key = nutrient.storageKey,
            labelRes = nutrient.displayNameRes,
            current = average,
            goal = goal,
            unitRes = nutrient.unitRes
        )
    }
    return ProgressFoodRangeStats(
        dailyCalories = dailyCalories,
        avgProtein = totalP / divisor,
        avgCarbs = totalC / divisor,
        avgFat = totalF / divisor,
        nutrientItems = nutrientItems
    )
}

@Composable
private fun ProgressNutritionLoadingCard() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = AppColors.Calorie
        )
        Text(
            stringResource(R.string.progress_loading_nutrition),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

internal data class NutrientAverageItem(
    val key: String,
    val labelRes: Int,
    val current: Double,
    val goal: Int,
    val unitRes: Int
)

@Composable
private fun NutrientAveragesSection(items: List<NutrientAverageItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.progress_nutrient_averages), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        items.forEach { item ->
            key(item.key) {
                MacroProgressRow(
                    label = stringResource(item.labelRes),
                    current = item.current,
                    goal = item.goal,
                    unit = stringResource(item.unitRes)
                )
            }
        }
    }
}

@Composable
private fun MacroProgressRow(label: String, current: Double, goal: Int, unit: String) {
    val progress = if (goal > 0) (current.toFloat() / goal).coerceIn(0f, 1f) else 0f
    val valueText = if (goal > 0) {
        "${valueWithUnit(MacroValueFormatter.display(current), unit)} / ${valueWithUnit(goal.toString(), unit)}"
    } else {
        valueWithUnit(MacroValueFormatter.display(current), unit)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                valueText,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        SlantedSegmentBar(progress, AppColors.CalorieGradientColors, height = 8.dp, count = 16)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllWeightHistorySheet(
    entries: List<WeightEntry>,
    useMetric: Boolean,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.progress_weight_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                padding = 0.dp
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .padding(vertical = 4.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(formatWeight(entry.weightKg, useMetric), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(fmt.format(entry.date), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                            IconButton(onClick = { onDelete(entry.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllBodyFatHistorySheet(
    entries: List<BodyFatEntry>,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { mediumDateFormatter().withZone(ZoneId.systemDefault()) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.progress_body_fat_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                padding = 0.dp
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .padding(vertical = 4.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(String.format(Locale.US, "%.1f%%", entry.bodyFatPercent), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text(fmt.format(entry.date), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                            IconButton(onClick = { onDelete(entry.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllWorkoutHistorySheet(
    entries: List<WorkoutSession>,
    onRequestDelete: (WorkoutSession) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val displayDate = remember { mediumDateFormatter() }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.progress_workout_history),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_done), color = AppColors.Calorie)
                }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                padding = 0.dp
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(vertical = 4.dp)
                ) {
                    items(entries.sortedWith(
                        compareByDescending<WorkoutSession> { it.diaryDateKey }
                            .thenByDescending { it.completedAt }
                    ), key = { it.id }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    energyText(entry.caloriesBurned ?: 0),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    runCatching { LocalDate.parse(entry.diaryDateKey).format(displayDate) }
                                        .getOrDefault(entry.diaryDateKey),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                            IconButton(onClick = { onRequestDelete(entry) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(
                            Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AddWeightDialog(
    useMetric: Boolean,
    initialKg: Double,
    onUnitChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (kg: Double, day: LocalDate) -> Unit
) {
    // Wheel picker matches Settings → Goal Weight + the onboarding height/weight
    // step — split-decimal so users land on e.g. 72.4 without typing.
    var pickerKg by remember { mutableStateOf(initialKg) }
    var metric by remember { mutableStateOf(useMetric) }
    // Older weigh-ins (another app, a notebook, progress photos) are logged on the day
    // they happened instead of piling up on today.
    var day by remember { mutableStateOf(LocalDate.now()) }
    var showDatePicker by remember { mutableStateOf(false) }
    val dayFormatter = remember { mediumDateFormatter() }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.progress_log_weight_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        UnitToggle(stringResource(R.string.unit_kg), stringResource(R.string.unit_lbs), metric, { metric = it; onUnitChange(it) }, Modifier.fillMaxWidth())
        if (metric) {
            SplitDecimalWheelPicker(
                value = pickerKg,
                onValueChange = { pickerKg = it },
                min = LOG_WEIGHT_KG_ROWS.first,
                max = LOG_WEIGHT_KG_ROWS.last,
                unit = stringResource(R.string.unit_kg)
            )
        } else {
            SplitDecimalWheelPicker(
                value = pickerKg * WEIGHT_WHEEL_LBS_PER_KG,
                onValueChange = { newLbs -> pickerKg = newLbs / WEIGHT_WHEEL_LBS_PER_KG },
                min = LOG_WEIGHT_LB_ROWS.first,
                max = LOG_WEIGHT_LB_ROWS.last,
                unit = stringResource(R.string.unit_lbs)
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { showDatePicker = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.label_date), fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(
                day.format(dayFormatter),
                fontSize = 17.sp,
                color = AppColors.Calorie,
                fontWeight = FontWeight.Medium
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            FudGlassTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            Spacer(Modifier.width(8.dp))
            FudGlassPrimaryButton(
                text = stringResource(R.string.action_save),
                // The number on the wheels, not the last weigh-in they opened on.
                onClick = { onSubmit(weightWheelsKg(pickerKg, metric, LOG_WEIGHT_KG_ROWS, LOG_WEIGHT_LB_ROWS), day) },
                modifier = Modifier.width(132.dp)
            )
        }
    }
    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDate = day,
            onConfirm = { picked ->
                day = minOf(picked, LocalDate.now())
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

/** The whole-number rows of the Log Weight wheels. Each has tenths .0 to .9 beside it. */
private val LOG_WEIGHT_KG_ROWS = 30..250
private val LOG_WEIGHT_LB_ROWS = 60..500

private fun formatWeight(kg: Double, useMetric: Boolean): String =
    if (useMetric) String.format(Locale.US, "%.1f kg", kg)
    else String.format(Locale.US, "%.1f lbs", kg * 2.20462)

internal fun formatWeightChange(deltaKg: Double, useMetric: Boolean): String {
    val displayValue = if (useMetric) deltaKg else deltaKg * 2.20462
    val roundedValue = if (Math.abs(displayValue) < 0.05) 0.0 else displayValue
    val sign = if (roundedValue > 0) "+" else ""
    val unit = if (useMetric) "kg" else "lbs"
    return String.format(Locale.US, "%s%.1f %s", sign, roundedValue, unit)
}

// MARK: - Body Fat surfaces ----------------------------------------------

@Composable
private fun ProgressMetricSelector(
    metrics: List<ProgressMetric>,
    selected: ProgressMetric,
    onSelect: (ProgressMetric) -> Unit
) {
    // Match iOS `ProgressMetricSelector` segmented pill (text only, equal weight).
    val labels = mapOf(
        ProgressMetric.WEIGHT to stringResource(R.string.progress_metric_weight),
        ProgressMetric.BODY_FAT to stringResource(R.string.progress_metric_body_fat),
        ProgressMetric.WORKOUTS to stringResource(R.string.progress_metric_workouts),
        ProgressMetric.STEPS to stringResource(R.string.progress_metric_steps)
    )
    IosStyleSegmentedControl(
        options = metrics,
        selected = selected,
        label = { labels.getValue(it) },
        onSelect = onSelect
    )
}

@Composable
private fun BodyFatSection(
    entries: List<BodyFatEntry>,
    latest: Double?,
    goalFraction: Double?,
    onLogBodyFat: () -> Unit,
    onLogFromScale: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.progress_metric_body_fat), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (onLogFromScale != null) {
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                    BluetoothScaleLogButton(onClick = onLogFromScale)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.clickable(onClick = onLogBodyFat),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AddCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.progress_log_body_fat), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)
            }
        }
        if (entries.isEmpty() && latest == null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.progress_log_first_body_fat),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        } else {
            val currentLabel = stringResource(R.string.progress_stat_current)
            val goalLabel = stringResource(R.string.progress_stat_goal)
            val netChangeLabel = stringResource(R.string.progress_stat_net_change)
            val averageLabel = stringResource(R.string.progress_stat_average)
            StatBadgeRow(
                buildList {
                    latest?.let {
                        add(currentLabel to formatPercent(it))
                    }
                    goalFraction?.let {
                        add(goalLabel to formatPercent(it))
                    }
                    if (entries.isNotEmpty()) {
                        val sortedEntries = entries.sortedBy { it.date }
                        val netChange = sortedEntries.last().bodyFatPercent - sortedEntries.first().bodyFatPercent
                        val average = sortedEntries.map { it.bodyFatPercent }.average()
                        add(netChangeLabel to formatPercentChange(netChange))
                        add(averageLabel to formatPercentValue(average))
                    }
                }
            )
            if (entries.isNotEmpty()) {
                BodyFatChartCanvas(entries = entries, goalFraction = goalFraction)
            }
        }
    }
}

@Composable
private fun BodyFatChartCanvas(entries: List<BodyFatEntry>, goalFraction: Double?) {
    // Mirrors WeightChartCanvas — same horizontal grid + tick marks, vertical
    // dashed columns, dashed green goal line, right-side Y-axis labels (with
    // "%" suffix), draggable inspector, and bottom date labels.
    val sortedEntries = remember(entries) { entries.sortedBy { it.date } }
    val percents = sortedEntries.map { it.bodyFatFraction * 100 } + listOfNotNull(goalFraction?.let { it * 100 })
    val minP = percents.min()
    val maxP = percents.max()
    val pad = maxOf((maxP - minP) * 0.15, 1.0)
    val yMin = (minP - pad).coerceAtLeast(0.0)
    val yMax = maxP + pad
    val tStart = sortedEntries.first().date.toEpochMilli()
    val tEnd = sortedEntries.last().date.toEpochMilli()
    val singleEntry = sortedEntries.size == 1
    val tRange = maxOf(1L, tEnd - tStart)
    val goalLineColor = Color(0xFF34C759).copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
    val secondaryColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chartSurfaceColor = MaterialTheme.colorScheme.surface
    val ticks = niceAxisTicks(yMin, yMax, count = 5)
    val zone = ZoneId.systemDefault()
    // Same year-label + downsampling policy as WeightChartCanvas.
    val spanDays = maxOf(1L, (tEnd - tStart) / 86_400_000L)
    val showsYear = spanDays > 150 &&
        Instant.ofEpochMilli(tStart).atZone(zone).year != Instant.ofEpochMilli(tEnd).atZone(zone).year
    val xLabelFmt = remember(showsYear, zone) {
        (if (showsYear) monthYearFormatter() else monthDayFormatter()).withZone(zone)
    }
    val points = remember(sortedEntries) {
        downsampleTrend(sortedEntries.map { TrendPoint(it.date.toEpochMilli(), it.bodyFatFraction * 100) })
    }
    val showsDots = points.size <= 31
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val selectedPoint = selectedIndex?.let(points::getOrNull)
    val inspectorDateFormat = remember {
        mediumDateFormatter().withZone(ZoneId.systemDefault())
    }

    Row(Modifier.fillMaxWidth().height(190.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(AppColors.Calorie.copy(alpha = 0.025f))
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val selectedTargetX = selectedPoint?.let { point ->
                if (singleEntry) canvasWidthPx / 2f
                else ((point.timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
            } ?: 0f
            val animatedInspectorX by animateFloatAsState(
                targetValue = selectedTargetX,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "bodyFatInspectorX"
            )

            fun selectNearest(x: Float) {
                if (points.isEmpty() || canvasWidthPx <= 0f) return
                val clampedX = x.coerceIn(0f, canvasWidthPx)
                val nearest = points.indices.minByOrNull { index ->
                    val pointX = if (singleEntry) canvasWidthPx / 2f else
                        ((points[index].timeMs - tStart).toDouble() / tRange * canvasWidthPx).toFloat()
                    kotlin.math.abs(pointX - clampedX)
                } ?: return
                if (nearest != selectedIndex) {
                    selectedIndex = nearest
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(points, canvasWidthPx) {
                        var gestureX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                gestureX = offset.x
                                selectNearest(gestureX)
                            },
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                            onHorizontalDrag = { change, dragAmount ->
                                gestureX = (gestureX + dragAmount).coerceIn(0f, size.width.toFloat())
                                selectNearest(gestureX)
                                change.consume()
                            }
                        )
                    }
            ) {
                val w = size.width; val h = size.height
                // Horizontal grid + tick marks
                ticks.forEach { tick ->
                    val y = h - (((tick - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }
                // Vertical grid (4 columns) — faint dashed
                for (i in 0..4) {
                    val x = (i.toFloat() / 4f) * w
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f), end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                    )
                }
                goalFraction?.let { g ->
                    val gPct = g * 100
                    val y = h - (((gPct - yMin) / (yMax - yMin)).toFloat() * h)
                    drawLine(
                        color = goalLineColor,
                        start = Offset(0f, y), end = Offset(w, y),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                    )
                }
                val offsets = points.map { p ->
                    Offset(
                        if (singleEntry) w / 2f
                        else ((p.timeMs - tStart).toDouble() / tRange * w).toFloat(),
                        h - (((p.value - yMin) / (yMax - yMin)).toFloat() * h)
                    )
                }
                clipRect {
                    drawPath(
                        smoothTrendAreaPath(offsets, h),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppColors.Calorie.copy(alpha = 0.12f),
                                AppColors.Calorie.copy(alpha = 0.01f)
                            ),
                            startY = 0f,
                            endY = h
                        )
                    )
                    drawPath(smoothTrendPath(offsets), AppColors.Calorie, style = Stroke(width = 6f))
                    if (showsDots) {
                        offsets.forEach { drawCircle(AppColors.Calorie, radius = 6f, center = it) }
                    }

                    selectedPoint?.let { point ->
                        val pointY = h - (((point.value - yMin) / (yMax - yMin)).toFloat() * h)
                        drawLine(
                            color = AppColors.Calorie.copy(alpha = 0.62f),
                            start = Offset(animatedInspectorX, 0f),
                            end = Offset(animatedInspectorX, h),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f))
                        )
                        drawCircle(chartSurfaceColor, radius = 11f, center = Offset(animatedInspectorX, pointY))
                        drawCircle(AppColors.Calorie, radius = 6f, center = Offset(animatedInspectorX, pointY))
                    }
                }
            }

            selectedPoint?.let { point ->
                val tooltipWidth = 116.dp
                val tooltipWidthPx = with(density) { tooltipWidth.toPx() }
                val tooltipLeft = (animatedInspectorX - tooltipWidthPx / 2f)
                    .coerceIn(0f, (canvasWidthPx - tooltipWidthPx).coerceAtLeast(0f))
                Column(
                    modifier = Modifier
                        .offset { IntOffset(tooltipLeft.roundToInt(), with(density) { 6.dp.roundToPx() }) }
                        .width(tooltipWidth)
                        .shadow(8.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                        .border(0.75.dp, AppColors.Calorie.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        inspectorDateFormat.format(Instant.ofEpochMilli(point.timeMs)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryColor,
                        maxLines = 1
                    )
                    Text(
                        String.format(Locale.US, "%.1f%%", point.value),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
        // Y-axis labels on the right
        Column(
            Modifier.width(40.dp).fillMaxSize().padding(start = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.reversed().forEach { tick ->
                Text(
                    formatPercentTick(tick),
                    fontSize = 11.sp,
                    color = secondaryColor
                )
            }
        }
    }
    TrendXAxisLabels(tStart, tEnd, showsYear, singleEntry, xLabelFmt, secondaryColor, endPadding = 40.dp)
}

/** Format a body-fat tick value for the Y-axis label (e.g. 17.5 → "17.5%"
 *  when the tick has a fractional part, otherwise "18%" — keeps short ticks
 *  short and falls back to one decimal when the chart is zoomed in). */
private fun formatPercentTick(value: Double): String {
    val rounded = (value * 10).toInt() / 10.0
    return if (rounded == rounded.toInt().toDouble()) "${rounded.toInt()}%"
    else String.format(Locale.US, "%.1f%%", rounded)
}

@Composable
private fun AddBodyFatDialog(
    initialFraction: Double,
    onDismiss: () -> Unit,
    onSubmit: (Double) -> Unit
) {
    var pct by remember { mutableStateOf((initialFraction * 100).coerceIn(3.0, 60.0)) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.progress_log_body_fat_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        DecimalWheelPicker(
            value = pct.coerceIn(3.0, 60.0),
            onValueChange = { pct = it },
            min = 3.0,
            max = 60.0,
            step = 0.1,
            unit = stringResource(R.string.unit_percent)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            FudGlassTextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            Spacer(Modifier.width(8.dp))
            FudGlassPrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = { onSubmit(pct / 100.0) },
                modifier = Modifier.width(132.dp)
            )
        }
    }
}

private fun formatPercent(fraction: Double): String =
    String.format(Locale.US, "%.1f%%", fraction * 100)

private fun formatPercentValue(percent: Double): String =
    String.format(Locale.US, "%.1f%%", percent)

private fun formatPercentChange(deltaPercent: Double): String {
    val roundedValue = if (Math.abs(deltaPercent) < 0.05) 0.0 else deltaPercent
    val sign = if (roundedValue > 0) "+" else ""
    return String.format(Locale.US, "%s%.1f%%", sign, roundedValue)
}

// ── Body Measurements (optional tape-measure tracking) ──────────────────

private fun measurementHistoryFmt(): DateTimeFormatter =
    mediumDateFormatter().withZone(ZoneId.systemDefault())

private fun displayLengthCm(context: android.content.Context, cm: Double, useMetric: Boolean): String =
    if (useMetric) String.format(Locale.US, "%.1f %s", cm, context.getString(R.string.unit_cm))
    else String.format(Locale.US, "%.1f %s", cm / 2.54, context.getString(R.string.unit_in))

/** Logged sites in display order, skipping any that weren't entered. */
private fun measurementSiteList(context: android.content.Context, m: BodyMeasurement): List<Pair<String, Double>> = buildList {
    m.neckCm?.let { add(context.getString(R.string.measure_neck) to it) }
    m.waistCm?.let { add(context.getString(R.string.measure_waist) to it) }
    m.hipsCm?.let { add(context.getString(R.string.measure_hips) to it) }
    m.chestCm?.let { add(context.getString(R.string.measure_chest) to it) }
    m.upperArmCm?.let { add(context.getString(R.string.measure_upper_arm) to it) }
    m.thighCm?.let { add(context.getString(R.string.measure_thigh) to it) }
    m.calfCm?.let { add(context.getString(R.string.measure_calf) to it) }
    m.wristCm?.let { add(context.getString(R.string.measure_wrist) to it) }
}

/** Derived metrics computable from this entry + profile, skipping any missing their inputs. */
private fun derivedMetricList(context: android.content.Context, m: BodyMeasurement, gender: Gender, heightCm: Double): List<Pair<String, String>> = buildList {
    m.waistToHipRatio?.let { add(context.getString(R.string.derived_waist_to_hip) to String.format(Locale.US, "%.2f", it)) }
    m.waistToHeightRatio(heightCm)?.let { add(context.getString(R.string.derived_waist_to_height) to String.format(Locale.US, "%.2f", it)) }
    m.usNavyBodyFatPercent(gender, heightCm)?.let { add(context.getString(R.string.derived_body_fat) to String.format(Locale.US, "%.0f%%", it)) }
    m.wristFrame(gender, heightCm)?.let { add(context.getString(R.string.derived_frame) to context.getString(it.labelRes)) }
}

private fun measurementHistorySummary(context: android.content.Context, m: BodyMeasurement, gender: Gender, heightCm: Double, useMetric: Boolean): String {
    val sites = measurementSiteList(context, m).map { "${it.first} ${displayLengthCm(context, it.second, useMetric)}" }
    val bf = m.usNavyBodyFatPercent(gender, heightCm)?.let { "BF ${String.format(Locale.US, "%.0f%%", it)}" }
    return (sites + listOfNotNull(bf)).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BodyMeasurementsHistorySheet(
    entries: List<BodyMeasurement>,
    gender: Gender,
    heightCm: Double,
    useMetric: Boolean,
    onDelete: (java.util.UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val historyFormatter = remember { measurementHistoryFmt() }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.measurement_history), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
            }
            Spacer(Modifier.height(12.dp))
            FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(vertical = 4.dp)) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(historyFormatter.format(entry.date), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    measurementHistorySummary(LocalContext.current, entry, gender, heightCm, useMetric),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                            IconButton(onClick = { onDelete(entry.id) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Settings → Personal Info detail screen for body-circumference measurements. Mirrors the Other
 * Nutrients screen: a tappable row per body part that opens a wheel picker to set its value, plus
 * the AI-derived metrics and history. Talks to BodyMeasurementRepository directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyMeasurementsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by container.bodyMeasurementRepository.entries.collectAsState(initial = emptyList())
    val profile by container.profileRepository.profile.collectAsState(initial = null)
    val heightUnit by container.prefs.heightUnit.collectAsState(initial = "cm")
    val heightMetric = heightUnit == "cm"
    val gender = profile?.gender ?: Gender.MALE
    val heightCm = profile?.heightCm ?: 0.0
    val latest = entries.maxByOrNull { it.date }
    val unit = if (heightMetric) "cm" else "in"

    var editing by remember { mutableStateOf<BodyMeasurement.Site?>(null) }
    var showHistory by remember { mutableStateOf(false) }

    val notSet = stringResource(R.string.settings_not_set)
    val cmUnit = stringResource(R.string.unit_cm)
    val inUnit = stringResource(R.string.unit_in)
    fun displayValue(site: BodyMeasurement.Site): String {
        val cm = latest?.value(site) ?: return notSet
        return if (heightMetric) String.format(Locale.US, "%.0f %s", cm, cmUnit) else String.format(Locale.US, "%.0f %s", cm / 2.54, inUnit)
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = BottomNavScrollPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onBack() }
                            .padding(horizontal = 2.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.nav_settings), color = AppColors.Calorie, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                Text(stringResource(R.string.body_measurements_title), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Optional. Fud AI turns these into waist-to-hip, waist-to-height, body-fat %, and frame size, and reads them when it recalculates your goals and in Coach.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
            item {
                FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
                    Column {
                        BodyMeasurement.Site.values().forEachIndexed { index, site ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { editing = site }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(site.labelRes), modifier = Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text(displayValue(site), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(18.dp))
                            }
                            if (index != BodyMeasurement.Site.values().lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            }
                        }
                    }
                }
            }
            if (latest != null) {
                val derived = derivedMetricList(context, latest, gender, heightCm)
                if (derived.isNotEmpty()) {
                    item {
                        FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 16.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.label_derived), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                                derived.forEach { (label, value) ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp)
                                        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
                                    }
                                }
                            }
                        }
                    }
                }
                if (entries.size > 1) {
                    item {
                        FudGlassSurface(
                            modifier = Modifier.fillMaxWidth().clickable { showHistory = true },
                            cornerRadius = 16.dp,
                            padding = 14.dp
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.measurement_history), modifier = Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text("${entries.size}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { site ->
        val current = latest?.value(site)
        // Editor-owned display value: a unit flip CONVERTS what's on the wheel
        // (clamped into the destination rows), matching the height/weight editors,
        // instead of re-seeding from the saved value.
        var editorValue by remember(site) {
            mutableStateOf(
                current?.let { if (heightMetric) Math.round(it).toInt() else Math.round(it / 2.54).toInt() }
                    ?: if (heightMetric) 80 else 32
            )
        }
        FudGlassDialog(onDismissRequest = { editing = null }) {
            // Flipping here persists the shared length standard (same pref as the
            // Height editor); the collected pref recomposes range + labels.
            UnitToggle(
                stringResource(R.string.unit_cm),
                stringResource(R.string.unit_in),
                heightMetric,
                { metric ->
                    if (metric != heightMetric) {
                        editorValue = if (metric) {
                            Math.round(editorValue * 2.54).toInt().coerceIn(10, 250)
                        } else {
                            Math.round(editorValue / 2.54).toInt().coerceIn(4, 100)
                        }
                        scope.launch { container.prefs.setHeightUnit(if (metric) "cm" else "ftin") }
                    }
                },
                Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            // key() so a unit flip rebuilds the wheel seeded with the converted
            // value: its internal scroll state otherwise survives the range swap.
            key(heightMetric) {
                NutritionPickerSheet(
                    label = stringResource(site.labelRes),
                    unit = unit,
                    currentValue = editorValue,
                    range = if (heightMetric) 10..250 else 4..100,
                    step = 1,
                    onSave = { v ->
                        val cm = if (heightMetric) v.toDouble() else v * 2.54
                        scope.launch { container.bodyMeasurementRepository.setValue(site, cm) }
                        editing = null
                    },
                    onResetToAuto = if (current != null) {
                        { scope.launch { container.bodyMeasurementRepository.setValue(site, null) }; editing = null }
                    } else null,
                    resetLabel = stringResource(R.string.action_clear),
                    onValueChange = { editorValue = it }
                )
            }
        }
    }
    if (showHistory) {
        BodyMeasurementsHistorySheet(
            entries = entries.sortedByDescending { it.date },
            gender = gender,
            heightCm = heightCm,
            useMetric = heightMetric,
            onDelete = { id -> scope.launch { container.bodyMeasurementRepository.deleteEntry(id) } },
            onDismiss = { showHistory = false }
        )
    }
}
