package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.models.CardioDistanceEntry
import com.apoorvdarshan.calorietracker.models.CardioDistanceProgress
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.models.GymDay
import com.apoorvdarshan.calorietracker.models.GymOverview
import com.apoorvdarshan.calorietracker.models.GymStats
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.ui.workouts.LocalExerciseLabels
import com.apoorvdarshan.calorietracker.ui.workouts.WorkoutExerciseHistoryRequest
import com.apoorvdarshan.calorietracker.ui.workouts.WorkoutExerciseHistorySheet
import com.apoorvdarshan.calorietracker.ui.workouts.rememberExerciseLabels
import com.apoorvdarshan.calorietracker.ui.components.ScrollEdge
import com.apoorvdarshan.calorietracker.ui.components.glassBackdrop
import com.apoorvdarshan.calorietracker.ui.components.rememberGlassBackdrop
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppChip
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.CumulativeEnergyBalance
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.models.MaintenanceRecord
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleWeighInSheet
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.workouts.importedWorkoutsTitle
import java.time.LocalDate
import java.time.ZoneId

/**
 * Verbatim port of ios/calorietracker/ContentView.swift > struct ProgressTabView,
 * including the per-section components in ProgressComponents.swift and the chart files split from it.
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
    // The page scrolls up behind the glass selector.
    val backdrop = rememberGlassBackdrop()
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(68.dp) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassBackdrop(backdrop, MaterialTheme.colorScheme.background)) {
            destinationState.SaveableStateProvider(destination.name) {
                when (destination) {
                    // The Strength section names exercises and muscles.
                    ProgressDestination.MY_PROGRESS -> CompositionLocalProvider(LocalExerciseLabels provides rememberExerciseLabels()) {
                        MyProgressContent(container, topInset = headerHeight)
                    }
                    ProgressDestination.WEEKLY_CHALLENGE -> WeeklyChallengeScreen(container, topInset = headerHeight)
                    ProgressDestination.HEALTH -> MyProgressContent(container, healthOnly = true, topInset = headerHeight)
                }
            }
        }
        ScrollEdge(backdrop, Modifier.fillMaxWidth().height(headerHeight + 14.dp))
        ProgressDestinationSelector(
            selected = destination,
            onSelect = { destination = it },
            destinations = destinations,
            backdrop = backdrop,
            modifier = Modifier
                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)
        )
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
private fun MyProgressContent(container: AppContainer, healthOnly: Boolean = false, topInset: Dp = 0.dp) {
    val vm: ProgressViewModel = viewModel(factory = ProgressViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val foods by container.foodRepository.loggedEntries.collectAsState(initial = emptyList())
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
    val filteredWeights = remember(ui.entries, rangeStart, rangeEndExclusive) {
        ui.entries
            .filter { it.date >= rangeStart && it.date < rangeEndExclusive }
            .sortedBy { it.date }
    }
    val filteredBodyFats = remember(ui.bodyFatEntries, rangeStart, rangeEndExclusive) {
        ui.bodyFatEntries
            .filter { it.date >= rangeStart && it.date < rangeEndExclusive }
            .sortedBy { it.date }
    }
    val reliableWorkoutBurnSessions = remember(ui.workoutBurnSessions) {
        ui.workoutBurnSessions.filter { session ->
            session.caloriesBurned?.let { it in 1..5_000 } == true &&
                runCatching { LocalDate.parse(session.diaryDateKey) }.isSuccess
        }
    }
    val filteredWorkouts = remember(reliableWorkoutBurnSessions, rangeStartDate, rangeEndDate) {
        reliableWorkoutBurnSessions.filter { session ->
            runCatching { LocalDate.parse(session.diaryDateKey) }.getOrNull()?.let { date ->
                date in rangeStartDate..rangeEndDate
            } == true
        }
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
    val workoutState by container.workoutRepository.state.collectAsState(initial = null)
    val weekStartsOnMonday by container.prefs.weekStartsOnMonday.collectAsState(initial = true)
    // null until worked out, so a restored Distance selection isn't reset early.
    val distanceEntries by androidx.compose.runtime.produceState<List<CardioDistanceEntry>?>(
        null, workoutState, importedWorkouts, foregroundEpoch
    ) {
        val state = workoutState ?: return@produceState
        value = withContext(Dispatchers.Default) {
            CardioDistanceProgress.entries(state.dayPlans, state.completedSessions, importedWorkouts)
        }
    }
    // null until worked out, like the distances.
    val gymDays by androidx.compose.runtime.produceState<List<GymDay>?>(null, workoutState, foregroundEpoch) {
        val state = workoutState ?: return@produceState
        value = if (healthOnly || state.completedSessions.isEmpty()) emptyList() else withContext(Dispatchers.Default) {
            GymStats.days(state, GymStats.cardioIds(state, ExerciseRepository.get(container.appContext).cardioIds))
        }
    }
    val firstDayOfWeek = if (weekStartsOnMonday) java.time.DayOfWeek.MONDAY else java.time.DayOfWeek.SUNDAY
    val gymOverview by androidx.compose.runtime.produceState<GymOverview?>(
        null, gymDays, selectedMetric, rangeStartDate, rangeEndDate, firstDayOfWeek
    ) {
        val days = gymDays?.takeIf { selectedMetric == ProgressMetric.STRENGTH } ?: return@produceState
        value = withContext(Dispatchers.Default) {
            GymStats.overview(days, rangeStartDate, minOf(rangeEndDate, LocalDate.now()), firstDayOfWeek)
        }
    }
    var openGymExercise by remember { mutableStateOf<WorkoutExerciseHistoryRequest?>(null) }
    val trainsOutsideApp by container.trainsOutsideApp.collectAsState()
    val availableMetrics = availableProgressMetrics(
        bodyFatAvailable = bodyFatAvailable,
        workoutHistoryAvailable = reliableWorkoutBurnSessions.isNotEmpty() || importedWorkouts.isNotEmpty(),
        stepsAvailable = stepsReadable == true,
        distanceAvailable = distanceEntries?.let { CardioDistanceProgress.sports(it).isNotEmpty() } == true,
        strengthAvailable = !trainsOutsideApp && gymDays?.let { GymStats.hasRecentWork(it) } == true
    )
    LaunchedEffect(availableMetrics, selectedMetric, stepsReadable, distanceEntries == null, gymDays == null) {
        if (stepsReadable != null && distanceEntries != null && gymDays != null && selectedMetric !in availableMetrics) {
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
                // Each day can go through the whole diary: stop when another range is picked.
                ensureActive()
                val planned = profile.planMaintenance?.takeIf { date == today }
                date to (planned ?: MaintenanceRecord.effective(history, date)?.calories
                    ?: EmpiricalMaintenance.reconstructedCalories(date, profile, foods, allWeights, ui.bodyFatEntries, zone))
            }
        }
    }
    var isLoadingFoodRangeStats by remember { mutableStateOf(false) }
    LaunchedEffect(foods, range, rangeStartDate, rangeEndDate, zone, optionalNutrientGoals) {
        if (healthOnly) return@LaunchedEffect
        isLoadingFoodRangeStats = true
        foodRangeStats = null
        val computed = withContext(Dispatchers.Default) {
            computeProgressFoodRangeStats(
                foods = foods,
                dayCount = activeCustomDays?.dayCount ?: range.days,
                endDay = rangeEndDate,
                zone = zone,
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // The page scrolls on under the tab bar to the bottom edge.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding).testTag("progress.list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                top = topInset + 16.dp,
                end = 16.dp,
                bottom = BottomNavScrollPadding
            ),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            if (!healthOnly) {
                wrappedBanner?.let { data -> item { com.apoorvdarshan.calorietracker.ui.wrapped.WrappedProgressBanner(data, container) } }
            }
            if (healthOnly) {
                val p = ui.profile
                if (healthAge != null) {
                    item { AppCard { HealthAgeCard(healthAge) } }
                } else if (!showDietQuality && p != null && (p.age < 18 || p.heightCm <= 0.0 || p.weightKg <= 0.0)) {
                    // Nothing else is on this view, so say why it is empty.
                    item {
                        AppCard {
                            AppEmptyState(Icons.Filled.MonitorHeart, stringResource(R.string.health_insights_age_needs_profile))
                        }
                    }
                }
            }

            // 1. Segmented TimeRange picker. In the Health view it sets the diet quality window.
            if (!healthOnly || showDietQuality) {
                item {
                    // The picker and its dates are one group, so no card gap between them.
                    Column {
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
                        if (activeCustomDays != null) {
                            CustomRangeBar(activeCustomDays) { showCustomRange = true }
                        } else if (range.supportsPeriodNavigation) {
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
            }

            if (healthOnly) {
                dietQuality?.let { scored ->
                    val current = scored.isFor(rangeStartDate, rangeEndDate, zone)
                    item { AppCard { DietQualityCard(scored.result, current) } }
                }
            } else {
                // 2. Progress metric selector. Optional metrics keep their stable
                //    preference order. One choice is no choice: only Weight needs no switch.
                if (availableMetrics.size > 1) {
                    item {
                        Row(
                            Modifier
                                // To the screen's edges, so a chip scrolls out instead of being cut.
                                .layout { measurable, constraints ->
                                    val side = 16.dp.roundToPx()
                                    val row = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * side))
                                    layout(constraints.maxWidth, row.height) { row.place(-side, 0) }
                                }
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp)
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableMetrics.forEach { metric ->
                                AppChip(
                                    stringResource(metric.label), metric == selectedMetric, { selectedMetric = metric },
                                    icon = metric.icon, color = metric.color
                                )
                            }
                        }
                    }
                }

                // 3. Selected metric chart.
                when (selectedMetric) {
                    ProgressMetric.WEIGHT -> item {
                        AppCard {
                            WeightSection(
                                entries = filteredWeights,
                                allEntries = ui.entries,
                                jump = ui.weightJump,
                                latest = ui.entries.maxByOrNull { it.date },
                                goalKg = ui.profile?.goalWeightKg,
                                useMetric = weightMetric,
                                onLogWeight = { showAddDialog = true },
                                onLogFromScale = if (bluetoothScale.isEnabled) ({ showScaleWeighIn = true }) else null
                            )
                        }
                    }
                    ProgressMetric.BODY_FAT -> item {
                        AppCard {
                            BodyFatSection(
                                entries = filteredBodyFats,
                                latest = ui.bodyFatEntries.maxByOrNull { it.date }?.bodyFatFraction
                                    ?: ui.profile?.bodyFatPercentage,
                                goalFraction = ui.profile?.goalBodyFatPercentage,
                                onLogBodyFat = { showAddBodyFatDialog = true },
                                // The same weigh-in as on the weight card: it logs both.
                                onLogFromScale = if (bluetoothScale.isEnabled) ({ showScaleWeighIn = true }) else null
                            )
                        }
                    }
                    ProgressMetric.WORKOUTS -> {
                        if (reliableWorkoutBurnSessions.isNotEmpty() || importedWorkouts.isEmpty()) {
                            item { AppCard { WorkoutProgressSection(filteredWorkouts) } }
                        }
                        if (importedWorkouts.isNotEmpty()) {
                            item { AppCard { ImportedWorkoutProgressSection(importedWorkouts, rangeStartDate, rangeEndDate) } }
                        }
                    }
                    ProgressMetric.STEPS -> item {
                        AppCard {
                            StepsProgressSection(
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
                    ProgressMetric.STRENGTH -> gymOverview?.let { overview ->
                        strengthSection(
                            overview, WorkoutWeightUnit.fromStorage(weightUnit),
                            onOpen = { openGymExercise = it }
                        )
                    }
                    ProgressMetric.DISTANCE -> distanceEntries?.let { entries ->
                        item {
                            AppCard {
                                CardioDistanceSection(
                                    entries = entries,
                                    start = rangeStartDate,
                                    end = minOf(rangeEndDate, LocalDate.now()),
                                    metric = heightUnit != "ftin",
                                    firstDayOfWeek = firstDayOfWeek
                                )
                            }
                        }
                    }
                }

                // 4. The history affordance follows the selected metric instead of stacking
                //    every history row and making Progress unnecessarily tall.
                when (selectedMetric) {
                    ProgressMetric.WEIGHT -> if (ui.entries.isNotEmpty()) item {
                        ProgressHistoryLink(
                            stringResource(R.string.progress_weight_history),
                            pluralStringResource(R.plurals.progress_history_count_format, ui.entries.size, ui.entries.size),
                            onClick = { showAllWeights = true }
                        )
                    }
                    ProgressMetric.BODY_FAT -> if (ui.bodyFatEntries.isNotEmpty()) item {
                        ProgressHistoryLink(
                            stringResource(R.string.progress_body_fat_history),
                            pluralStringResource(
                                R.plurals.progress_history_count_format, ui.bodyFatEntries.size, ui.bodyFatEntries.size
                            ),
                            onClick = { showAllBodyFats = true }
                        )
                    }
                    ProgressMetric.WORKOUTS -> {
                        if (reliableWorkoutBurnSessions.isNotEmpty()) item {
                            val count = reliableWorkoutBurnSessions.size
                            ProgressHistoryLink(
                                stringResource(R.string.progress_workout_history),
                                pluralStringResource(R.plurals.progress_workout_history_count_format, count, count),
                                onClick = { showAllWorkouts = true },
                                icon = Icons.Filled.LocalFireDepartment, color = AppMeaning.EnergyBurn
                            )
                        }
                        if (importedWorkouts.isNotEmpty()) item {
                            val count = importedWorkouts.size
                            ProgressHistoryLink(
                                importedWorkoutsTitle(importedWorkouts, R.string.health_workouts_title),
                                pluralStringResource(R.plurals.health_workouts_history_count, count, count),
                                onClick = { showImportedWorkouts = true },
                                icon = Icons.Filled.Watch, color = AppMeaning.EnergyBurn
                            )
                        }
                    }
                    ProgressMetric.STEPS, ProgressMetric.DISTANCE, ProgressMetric.STRENGTH -> Unit
                }

                ui.weightForecast?.let { forecast ->
                    item(key = WEIGHT_FORECAST_KEY) {
                        AppCard {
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
                        AppCard { ProgressNutritionLoadingCard() }
                    }
                } else {
                    val stats = foodRangeStats
                    if (stats != null) {
                        item {
                            AppCard {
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
                                item { AppCard { CumulativeBalanceSection(balance, weightMetric) } }
                            }
                        }

                        if (calorieDisplayRange.first > 0 || calorieDisplayRange.second > 0) {
                            item { AppCard { com.apoorvdarshan.calorietracker.ui.settings.CalorieRangeSettings(container.prefs) } }
                        }
                        ui.profile?.let { p ->
                            item {
                                AppCard {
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
                                AppCard {
                                    NutrientAveragesSection(items = stats.nutrientItems)
                                }
                            }
                        }
                    } else {
                        item {
                            AppCard { ProgressNutritionLoadingCard() }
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
            useMetricDistance = heightUnit != "ftin",
            onRequestDelete = { workoutPendingDelete = it },
            onDismiss = { showAllWorkouts = false }
        )
    }
    openGymExercise?.let { request ->
        WorkoutExerciseHistorySheet(
            request = request,
            selectedDate = LocalDate.now(),
            before = LocalDate.now().plusDays(1),
            weightUnit = WorkoutWeightUnit.fromStorage(weightUnit),
            workouts = workoutState ?: return@let,
            onDismiss = { openGymExercise = null }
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
