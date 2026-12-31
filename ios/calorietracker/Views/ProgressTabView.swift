import SwiftUI
import HealthKit

// MARK: - Progress Tab
struct ProgressTabView: View {
    @AppStorage("displayCalorieFloor") private var calorieFloor = 0
    @AppStorage("displayCalorieCeiling") private var calorieCeiling = 0
    @Environment(FoodStore.self) private var foodStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(WaterStore.self) private var waterStore
    @State private var isOpeningWrapped = false
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @State private var timeRange: TimeRange = .week
    /// Whole windows stepped back from the current one; session-only, reset
    /// whenever the range changes.
    @State private var periodOffset = 0
    /// The dates picked for Custom (#831). Kept the way the range itself is,
    /// for as long as this view lives, so coming back to Custom restores them.
    @State private var customDays: ClosedRange<Date>?
    /// Custom is the selected range; `timeRange` keeps the rolling window it was left on.
    @State private var usesCustomRange = false
    @State private var showCustomRange = false
    @State private var showLogWeight = false
    @State private var showLogBodyFat = false
    @State private var showGoalReached = false
    @State private var showAllWeights = false
    @State private var showAllBodyFat = false
    @State private var showWorkoutHistory = false
    @State private var showImportedHealthWorkoutHistory = false
    @State private var progressMetric: ProgressMetric = .weight
    @Binding var progressOverviewMode: ProgressOverviewMode
    @AppStorage(HealthInsightsSettings.showHealthAgeKey) private var showHealthAge = true
    @AppStorage(HealthInsightsSettings.showDietQualityScoreKey) private var showDietQualityScore = true

    /// Health age can't be estimated from this profile (under 18, or no height or weight).
    private var healthAgeUnavailable: Bool {
        let profile = profileStore.profile
        return HealthAgeCalculator.unavailableReason(
            ageYears: profile.age,
            heightCm: profile.heightCm,
            weightKg: weightStore.latestEntry?.weightKg ?? profile.weightKg
        ) != nil
    }

    private var overviewModes: [ProgressOverviewMode] {
        ProgressOverviewMode.allCases.filter { $0 != .health || showHealthAge || showDietQualityScore }
    }
    @State private var foodRangeStats: ProgressFoodRangeStats?
    @State private var weightForecast: WeightPrediction.Summary?
    @State private var weightJump: WeightJump?
    @State private var navigator = VoiceAssistantNavigator.shared
    private static let weightForecastID = "weightForecast"

    /// Home's forecast row asked for the card, and everything on the page is laid out.
    private var canScrollToForecast: Bool {
        navigator.weightForecastRequested && weightForecast != nil && foodRangeStats != nil && !isLoadingFoodRangeStats
    }
    @State private var healthAgeReport: HealthAgeReport?
    @State private var isLoadingFoodRangeStats = false
    /// Daily steps for the selected window; nil while loading.
    @State private var stepDays: [StepDay]?
    /// The window `stepDays` belongs to, so a refresh of the same window keeps
    /// its bars on screen instead of flashing the spinner.
    @State private var stepDaysWindow: ClosedRange<Date>?
    /// Bumped on each return from the background so the Steps card re-reads
    /// totals that kept counting while the app was away.
    @State private var stepsRefreshEpoch = 0
    @State private var wasInBackground = false
    @Environment(\.scenePhase) private var scenePhase

    private var userProfile: UserProfile { profileStore.profile }

    /// The forecast is worked out again when the diary, the scale, the profile, the unit or the day changes.
    private var weightForecastTaskKey: String {
        "\(progressOverviewMode)-\(foodStore.loggedRevision)-\(EmpiricalMaintenance.signature(of: weightStore.entries))-\(userProfile.goal)-\(userProfile.goalWeightKg ?? 0)-\(userProfile.tdee)-\(userProfile.planMaintenance ?? 0)-\(userProfile.effectiveCalories)-\(weightUnitRaw)-\(Calendar.current.startOfDay(for: .now))"
    }

    @AppStorage(OptionalNutrientGoals.storageKey) private var nutrientGoalsData = Data()

    private var foodRangeStatsTaskKey: String {
        let targets = "\(userProfile.effectiveCalories)-\(userProfile.effectiveProtein)-\(userProfile.effectiveCarbs)-\(userProfile.effectiveFat)"
        return "\(progressOverviewMode.rawValue)|\(rangeTaskKey)|\(foodStore.loggedRevision)|\(targets)|\(nutrientGoalsData.hashValue)"
    }

    /// Switching ranges always lands on the current window, in the same
    /// update so the nutrition task restarts once.
    private var rangeSelection: Binding<ProgressRangeOption> {
        Binding(
            get: { usesCustomRange ? .custom : .preset(timeRange) },
            set: { option in
                switch option {
                case .preset(let newRange):
                    usesCustomRange = false
                    timeRange = newRange
                case .custom:
                    if customDays == nil {
                        // First time: start from the window on screen and ask for the dates.
                        customDays = CustomProgressRange.clamped(dateRange, earliestDay: earliestRecordedDay)
                        showCustomRange = true
                    }
                    usesCustomRange = true
                }
                periodOffset = 0
            }
        )
    }

    /// The dates Custom is showing; nil while a rolling window is selected.
    private var activeCustomDays: ClosedRange<Date>? { usesCustomRange ? customDays : nil }

    /// The selected window for the task keys, so new custom dates reload what follows the range.
    private var rangeTaskKey: String {
        guard let days = activeCustomDays else { return "\(timeRange.rawValue)|\(periodOffset)" }
        return "custom|\(days.lowerBound.timeIntervalSinceReferenceDate)|\(days.upperBound.timeIntervalSinceReferenceDate)"
    }

    /// Selected window as whole local days (for day-keyed data).
    private var dateRange: ClosedRange<Date> { activeCustomDays ?? timeRange.dayRange(offset: periodOffset) }

    /// Selected window through the last instant of its final day (for timestamped readings).
    private var timestampRange: ClosedRange<Date> {
        activeCustomDays?.throughEndOfLastDay() ?? timeRange.timestampRange(offset: periodOffset)
    }

    /// How far back Custom may start: the first day anything Progress charts was
    /// recorded, or the All window's first day while there is nothing yet.
    private var earliestRecordedDay: Date {
        let recorded = [
            weightStore.entries.lazy.map(\.date).min(),
            bodyFatStore.entries.lazy.map(\.date).min(),
            foodStore.loggedEntries.lazy.map(\.timestamp).min(),
            strengthWorkoutStore.completedSessions.lazy.map(\.calendarDiaryDate).min(),
            importedHealthWorkoutStore.workouts.lazy.map(\.calendarDiaryDate).min(),
        ].compactMap { $0 }.min()
        return Calendar.current.startOfDay(for: recorded ?? TimeRange.allTime.dayRange().lowerBound)
    }

    private var filteredWeightEntries: [WeightEntry] {
        weightStore.entries(in: timestampRange)
    }

    private var filteredBodyFatEntries: [BodyFatEntry] {
        bodyFatStore.entries(in: timestampRange)
    }

    private var workoutCalorieSessions: [StrengthWorkoutSession] {
        strengthWorkoutStore.completedSessions.filter {
            WorkoutBurnAggregation.isReliable($0.caloriesBurned)
        }
    }

    private var importedHealthWorkouts: [ImportedHealthWorkout] {
        importedHealthWorkoutStore.sortedWorkouts
    }

    private var filteredImportedHealthWorkouts: [ImportedHealthWorkout] {
        importedHealthWorkoutStore.workouts(from: dateRange.lowerBound, through: dateRange.upperBound)
    }

    private var availableProgressMetrics: [ProgressMetric] {
        ProgressMetric.available(
            bodyFatAvailable: showsBodyFatSection,
            workoutBurnAvailable: !workoutCalorieSessions.isEmpty,
            importedWorkoutsAvailable: !importedHealthWorkouts.isEmpty,
            strengthAvailable: !profileStore.profile.trainsOutsideApp && GymStats.isAvailable(strengthWorkoutStore.gymDays),
            distanceAvailable: CardioDistanceProgress.isAvailable(
                plans: strengthWorkoutStore.dayPlans,
                sessions: strengthWorkoutStore.completedSessions,
                imported: importedHealthWorkoutStore.workouts
            ),
            stepsAvailable: healthKitEnabled
        )
    }

    private var stepsTaskKey: String {
        "\(progressMetric == .steps)|\(healthKitEnabled)|\(rangeTaskKey)|\(stepsRefreshEpoch)"
    }

    /// Show the Body Fat section to anyone who has either logged a reading,
    /// set a current value (legacy users from before BodyFatStore existed —
    /// they won't have any entries yet but we still want to show the tracker
    /// + Log button so they can start), or set a goal. Hidden entirely for
    /// users who skipped the body-fat track in onboarding.
    private var showsBodyFatSection: Bool {
        !bodyFatStore.entries.isEmpty
            || userProfile.bodyFatPercentage != nil
            || userProfile.goalBodyFatPercentage != nil
    }

    @AppStorage(WrappedSeason.hiddenKey) private var wrappedHidden = false

    /// "Your 2026 Wrapped" sits at the top of Progress during the season.
    private var showsWrappedBanner: Bool {
        if wrappedHidden { return false }
        #if DEBUG && targetEnvironment(simulator)
        if WrappedDemo.isRequested { return true }
        #endif
        let now = Date.now
        guard WrappedSeason.isInSeason(now, calendar: .current) else { return false }
        let days = WrappedStats.loggedDays(foods: foodStore.loggedEntries.map(\.timestamp), now: now, calendar: .current)
        return WrappedSeason.showsBanner(now: now, calendar: .current, onboarded: true, loggedDays: days, hidden: wrappedHidden)
    }

    /// Shows a spinner on the banner first, so the tap is answered at once while the year
    /// is worked out; the story itself is shown from the app's root.
    private func openWrapped() {
        guard !isOpeningWrapped, WrappedPresenter.shared.presentation == nil else { return }
        isOpeningWrapped = true
        Task { @MainActor in
            // One frame for the spinner before the work.
            try? await Task.sleep(for: .milliseconds(60))
            WrappedPresenter.shared.presentation = reopenedWrapped()
            isOpeningWrapped = false
        }
    }

    private func reopenedWrapped() -> WrappedPresentation? {
        #if DEBUG && targetEnvironment(simulator)
        if var demo = WrappedDemo.presentation() {
            demo.mode = .reopened
            return demo
        }
        #endif
        let input = WrappedSource.input(
            foods: foodStore.loggedEntries,
            water: waterStore.entries,
            weights: weightStore.entries,
            strengthSessions: strengthWorkoutStore.completedSessions,
            importedWorkouts: importedHealthWorkoutStore.workouts,
            profile: profileStore.profile
        )
        guard let report = WrappedStats.report(from: input, now: .now, calendar: .current) else { return nil }
        return WrappedPresentation(report: report, units: .current(), mode: .reopened)
    }

    /// The range picker and the dates it stands for, as one group: arrows for a rolling
    /// window, the chosen dates for Custom.
    private var rangeControls: some View {
        VStack(spacing: 0) {
            Picker("Time Range", selection: rangeSelection) {
                ForEach(TimeRange.allCases, id: \.self) { range in
                    Text(range.title).tag(ProgressRangeOption.preset(range))
                }
                // A calendar instead of its name, so seven segments still fit a
                // small phone in every language.
                Image(systemName: "calendar")
                    .accessibilityLabel(Text("Custom Range", comment: "Progress: the range whose start and end dates the user picks."))
                    .tag(ProgressRangeOption.custom)
            }
            .pickerStyle(.segmented)
            .tint(AppColors.calorie)

            if usesCustomRange {
                ProgressCustomRangeBar(
                    label: TimeRange.periodLabel(for: dateRange),
                    onEdit: { showCustomRange = true }
                )
            } else if timeRange.supportsPeriodNavigation {
                ProgressPeriodNavigator(
                    label: TimeRange.periodLabel(for: dateRange),
                    canGoForward: periodOffset > 0,
                    onPrevious: { periodOffset += 1 },
                    onNext: { periodOffset = max(0, periodOffset - 1) }
                )
            }
        }
        .padding(.horizontal)
    }

    var body: some View {
        let _ = profileStore.profile
        return NavigationStack {
            VStack(spacing: 0) {
                ProgressOverviewModeSelector(selection: $progressOverviewMode, modes: overviewModes)
                .padding(.horizontal)
                .padding(.top, 10)
                .padding(.bottom, 4)
                // What scrolls under the switch fades out instead of ending in a hard line.
                .overlay(alignment: .bottom) {
                    LinearGradient(
                        colors: [AppColors.appBackground, AppColors.appBackground.opacity(0)],
                        startPoint: .top, endPoint: .bottom
                    )
                    .frame(height: 16)
                    .offset(y: 16)
                    .allowsHitTesting(false)
                }
                .zIndex(1)

                if progressOverviewMode == .myProgress {
                    ScrollViewReader { scroller in
                    ScrollView {
                        VStack(spacing: AppLayout.cardSpacing) {
                    if showsWrappedBanner {
                        WrappedBanner(action: openWrapped, hide: { WrappedNotification.setHidden(true) }, isLoading: isOpeningWrapped)
                            .padding(.horizontal)
                    }
                    rangeControls

                    ProgressMetricSelector(
                        metrics: availableProgressMetrics,
                        selection: $progressMetric
                    )

                    Group {
                        switch progressMetric {
                        case .weight:
                            WeightChartSection(
                                weightEntries: filteredWeightEntries,
                                allEntries: weightStore.entries,
                                jump: weightJump,
                                goalWeightKg: userProfile.goalWeightKg,
                                currentWeightKg: weightStore.latestEntry?.weightKg,
                                onLogWeight: { showLogWeight = true }
                            )
                        case .bodyFat:
                            BodyFatChartSection(
                                entries: filteredBodyFatEntries,
                                goalBodyFatFraction: userProfile.goalBodyFatPercentage,
                                currentBodyFatFraction: bodyFatStore.latestEntry?.bodyFatFraction
                                    ?? userProfile.bodyFatPercentage,
                                onLogBodyFat: { showLogBodyFat = true }
                            )
                        case .workouts:
                            if !workoutCalorieSessions.isEmpty {
                                WorkoutBurnChartSection(
                                    sessions: workoutCalorieSessions,
                                    dateRange: dateRange
                                )
                            }
                            if !importedHealthWorkouts.isEmpty {
                                ImportedHealthWorkoutChartSection(
                                    workouts: filteredImportedHealthWorkouts,
                                    dateRange: dateRange,
                                    withCOROS: importedHealthWorkoutStore.showsCOROS
                                )
                            }
                        case .strength:
                            GymStatsSection(dateRange: dateRange)
                        case .distance:
                            CardioDistanceSection(dateRange: dateRange)
                        case .steps:
                            StepsChartSection(days: stepDays, dateRange: dateRange)
                        }
                    }
                    .padding(.horizontal)

                    Group {
                        switch progressMetric {
                        case .weight:
                            if !weightStore.entries.isEmpty {
                                ProgressHistoryLink(
                                    title: String(localized: "Weight History"),
                                    count: weightStore.entries.count,
                                    systemImage: "list.bullet"
                                ) { showAllWeights = true }
                            }
                        case .bodyFat:
                            if !bodyFatStore.entries.isEmpty {
                                ProgressHistoryLink(
                                    title: String(localized: "Body Fat History"),
                                    count: bodyFatStore.entries.count,
                                    systemImage: "list.bullet"
                                ) { showAllBodyFat = true }
                            }
                        case .workouts:
                            if !workoutCalorieSessions.isEmpty {
                                ProgressHistoryLink(
                                    title: String(localized: "Workout History"),
                                    count: workoutCalorieSessions.count,
                                    systemImage: "flame.fill",
                                    color: AppColors.energyBurn
                                ) { showWorkoutHistory = true }
                                .accessibilityHint("Opens workout calorie history")
                            }
                            if !importedHealthWorkouts.isEmpty {
                                ProgressHistoryLink(
                                    title: ImportedHealthWorkoutFormatting.listTitle(withCOROS: importedHealthWorkoutStore.showsCOROS),
                                    count: importedHealthWorkouts.count,
                                    systemImage: "applewatch",
                                    color: AppColors.energyBurn
                                ) { showImportedHealthWorkoutHistory = true }
                                .accessibilityHint(importedHealthWorkoutStore.showsCOROS ? Text(verbatim: "") : Text("Opens imported Apple Health workout history"))
                            }
                        case .strength, .distance, .steps:
                            EmptyView()
                        }
                    }
                    .padding(.horizontal)

                    if let weightForecast {
                        WeightForecastCard(
                            summary: weightForecast,
                            pastWeights: weightStore.entries,
                            goalKg: userProfile.goal == .maintain ? nil : userProfile.goalWeightKg
                        )
                        .padding(.horizontal)
                        // Leaves a little space above the card when Home's forecast row scrolls to it.
                        .padding(.top, 10)
                        .id(Self.weightForecastID)
                        .padding(.top, -10)
                    }

                    // Calorie / macro / nutrient stats load asynchronously so the
                    // range picker stays instant and interruptible mid-load.
                    if isLoadingFoodRangeStats && foodRangeStats == nil {
                        ProgressNutritionLoadingCard()
                            .padding(.horizontal)
                    } else if let foodRangeStats {
                        CalorieChartSection(
                            dailyCalories: foodRangeStats.dailyCalories,
                            calorieGoal: userProfile.effectiveCalories
                        )
                        .padding(.horizontal)

                        CumulativeBalanceSection(
                            dailyCalories: foodRangeStats.dailyCalories,
                            profile: userProfile,
                            currentKg: weightStore.entries.max { $0.date < $1.date }?.weightKg ?? userProfile.weightKg
                        )
                        .padding(.horizontal)
                        .opacity(isLoadingFoodRangeStats ? 0.45 : 1)
                        .overlay(alignment: .topTrailing) {
                            if isLoadingFoodRangeStats {
                                ProgressView()
                                    .tint(AppColors.calorie)
                                    .padding(12)
                            }
                        }

                        if calorieFloor > 0 || calorieCeiling > 0 {
                            CalorieRangeSettings()
                                .font(.system(.subheadline, design: .rounded))
                                .appCard()
                                .padding(.horizontal)
                                .accessibilityIdentifier("progress.calorieRange")
                        }
                        MacroAveragesSection(
                            avgProtein: foodRangeStats.avgProtein,
                            avgCarbs: foodRangeStats.avgCarbs,
                            avgFat: foodRangeStats.avgFat,
                            proteinGoal: userProfile.effectiveProtein,
                            carbsGoal: userProfile.effectiveCarbs,
                            fatGoal: userProfile.effectiveFat
                        )
                        .padding(.horizontal)
                        .opacity(isLoadingFoodRangeStats ? 0.45 : 1)

                        if !foodRangeStats.nutrientItems.isEmpty {
                            NutrientAveragesSection(items: foodRangeStats.nutrientItems)
                                .padding(.horizontal)
                                .opacity(isLoadingFoodRangeStats ? 0.45 : 1)
                        }
                    } else {
                        ProgressNutritionLoadingCard()
                            .padding(.horizontal)
                    }

                        }
                        .padding(.vertical)
                    }
                    .background(AppColors.appBackground)
                    .task(id: canScrollToForecast) {
                        guard canScrollToForecast else { return }
                        // Opening the tab reloads the cards below; a reload cancels this until it is done.
                        try? await Task.sleep(for: .milliseconds(150))
                        guard !Task.isCancelled else { return }
                        withAnimation(.easeInOut(duration: 0.45)) {
                            scroller.scrollTo(Self.weightForecastID, anchor: .top)
                        }
                        navigator.clearWeightForecastRequest()
                    }
                    .onDisappear { navigator.clearWeightForecastRequest() }
                    }
                } else if progressOverviewMode == .health {
                    ScrollView {
                        VStack(spacing: AppLayout.cardSpacing) {
                            if let healthAgeReport {
                                HealthAgeCard(report: healthAgeReport)
                            } else if !showDietQualityScore, healthAgeUnavailable {
                                // Nothing else is on this view, so say why it is empty.
                                Text("Health age needs your age (18 or older), height and weight in your profile.", tableName: HealthInsightsText.table)
                                    .font(.system(.subheadline, design: .rounded))
                                    .foregroundStyle(.secondary)
                                    .appCard()
                                    .padding(.horizontal)
                            }
                            if showDietQualityScore {
                                // The diet quality score is for the window chosen here.
                                VStack(spacing: 4) {
                                    rangeControls
                                    DietQualitySection(dateRange: dateRange)
                                }
                                .padding(.top, AppLayout.sectionSpacing - AppLayout.cardSpacing)
                            }
                        }
                        .padding(.vertical)
                    }
                    // Health age is worked out only while its view is open.
                    .healthAgeReport($healthAgeReport)
                    .background(AppColors.appBackground)
                } else {
                    ChallengeView()
                }
            }
            .readableWidth()
            .background(AppColors.appBackground)
            .navigationBarHidden(true)
            .onChange(of: overviewModes, initial: true) { _, modes in
                if !modes.contains(progressOverviewMode) { progressOverviewMode = .myProgress }
            }
            .task(id: foodRangeStatsTaskKey) {
                // Only My Progress shows these numbers; the key includes the view, so they
                // are computed when it opens.
                guard progressOverviewMode == .myProgress else { return }
                isLoadingFoodRangeStats = true
                // Drop stale nutrition for a different range so charts don't lie
                // while a longer window is still computing. Switching ranges
                // cancels this task immediately via task(id:).
                foodRangeStats = nil
                // Let the picker / loading card paint before the (now single-pass) work.
                await Task.yield()
                let stats = ProgressFoodRangeStats.compute(
                    entries: foodStore.loggedEntries,
                    dayCount: activeCustomDays?.dayCount() ?? timeRange.days,
                    endDay: dateRange.upperBound,
                    profile: userProfile,
                    optionalGoals: .current
                )
                guard !Task.isCancelled else { return }
                foodRangeStats = stats
                isLoadingFoodRangeStats = false
            }
            .task(id: weightForecastTaskKey) {
                guard progressOverviewMode == .myProgress else { return }
                await Task.yield()
                let summary = WeightPrediction.summary(
                    foods: foodStore.loggedEntries, weights: weightStore.entries,
                    profile: userProfile, usesPounds: weightUnitRaw != "kg"
                )
                let jump = WeightJump.make(foods: foodStore.loggedEntries, weights: weightStore.entries, profile: userProfile)
                guard !Task.isCancelled else { return }
                weightForecast = summary
                weightJump = jump
            }
            .task(id: stepsTaskKey) {
                // Steps come from Apple Health on demand, only while the Steps
                // metric is showing; range / period changes cancel a stale read,
                // and returning to the app re-reads the window on screen.
                guard progressMetric == .steps, healthKitEnabled else {
                    stepDays = nil
                    stepDaysWindow = nil
                    return
                }
                let window = dateRange
                // A new window shows the spinner; a foreground refresh of the same
                // window keeps its bars until the fresh totals arrive.
                if stepDaysWindow != window { stepDays = nil }
                let days = await healthKitManager.fetchDailySteps(from: window.lowerBound, through: window.upperBound)
                guard !Task.isCancelled else { return }
                stepDays = days
                stepDaysWindow = window
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .background:
                    wasInBackground = true
                case .active where wasInBackground:
                    wasInBackground = false
                    stepsRefreshEpoch += 1
                default:
                    break
                }
            }
            .onChange(of: availableProgressMetrics, initial: true) { _, metrics in
                if !metrics.contains(progressMetric) {
                    progressMetric = .weight
                }
            }
            .sheet(isPresented: $showCustomRange) {
                ProgressCustomRangeSheet(
                    days: customDays ?? dateRange,
                    earliestDay: earliestRecordedDay
                ) { days in
                    customDays = days
                    usesCustomRange = true
                }
            }
            .sheet(isPresented: $showLogWeight) {
                LogWeightSheet(
                    currentWeightKg: weightStore.latestEntry?.weightKg ?? userProfile.weightKg
                ) { weightKg, date in
                    weightStore.addEntry(WeightEntry(date: date, weightKg: weightKg))
                }
            }
            .sheet(isPresented: $showLogBodyFat) {
                // Seed from latest entry → profile current → sane default,
                // mirroring the LogWeightSheet seeding chain.
                let seed = bodyFatStore.latestEntry?.bodyFatFraction
                    ?? userProfile.bodyFatPercentage
                    ?? 0.20
                LogBodyFatSheet(currentFraction: seed) { fraction in
                    bodyFatStore.addEntry(BodyFatEntry(bodyFatFraction: fraction))
                }
            }
            .alert("Congratulations!", isPresented: $showGoalReached) {
                Button("Keep Going", role: .cancel) { }
            } message: {
                Text("You've reached your goal weight! Head to Settings to switch your goal (Maintain, Lose, or Gain) and tap Recalculate Goals to refresh your targets.")
            }
            .onReceive(NotificationCenter.default.publisher(for: .weightGoalReached)) { _ in
                showGoalReached = true
            }
            .sheet(isPresented: $showAllWeights) {
                AllWeightHistoryView(
                    entries: weightStore.entries.sorted { $0.date > $1.date },
                    useMetric: weightUnitRaw == "kg",
                    onDelete: { entry in weightStore.deleteEntry(entry) }
                )
            }
            .sheet(isPresented: $showAllBodyFat) {
                AllBodyFatHistoryView(
                    entries: bodyFatStore.entries.sorted { $0.date > $1.date },
                    onDelete: { entry in bodyFatStore.deleteEntry(entry) }
                )
            }
            .sheet(isPresented: $showWorkoutHistory) {
                WorkoutHistoryView(
                    sessions: workoutCalorieSessions,
                    onDelete: { session in
                        strengthWorkoutStore.deleteSession(session.id)
                    }
                )
            }
            .sheet(isPresented: $showImportedHealthWorkoutHistory) {
                ImportedHealthWorkoutHistoryView(workouts: importedHealthWorkouts)
            }
        }
    }

}
