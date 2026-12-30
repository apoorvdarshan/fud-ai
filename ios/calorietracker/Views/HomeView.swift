import SwiftUI
import AVFoundation
import Photos
import PhotosUI
import Speech

// MARK: - Camera Mode
enum CameraMode {
    case snapFood
    case snapFoodWithContext
}

// MARK: - Home View (Main Dashboard)
struct HomeView: View {
    let maintenanceHistory: [MaintenanceRecord]
    let quickActionRequest: QuickActionRequest?
    let onQuickActionHandled: (UUID) -> Void
    var foodLogMethodRequest: FoodLogMethodRequest?
    var onFoodLogMethodHandled: (UUID) -> Void = { _ in }
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @State private var dailySteps: Int?
    @State private var dailyStepsFetchGeneration = 0
    @State private var diaryPreview: FullScreenImagePreview?
    @State private var diaryPreviewInFlight = false
    @State private var showCamera = false
    /// Falls back to the standard camera for this session if ARKit can't run (#601).
    @State private var foodCameraARFailed = false
    @State private var showBarcodeScanner = false
    @State private var capturedImage: UIImage?
    @State private var cameraMode: CameraMode = .snapFood
    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var showPhotoPicker = false
    /// Photo cap for the active AI setup; Groq's Qwen models accept three (#712), and so
    /// does hosted AI on the free scans, ten with a plan (#801). Refreshed with
    /// `refreshMealPhotoLimit()`.
    @State private var mealPhotoLimit = AIProvider.defaultMealPhotoLimit
    /// Whether hosted AI sets `mealPhotoLimit`, so the capture sheet names it.
    @State private var mealPhotoLimitIsHosted = false
    @State private var showError = false
    @State private var errorMessage = ""
    @State private var showHostedQuotaPaywall = false
    @State private var showHostedPaywall = false
    @State private var showWaitingMeal = false
    @State private var showHostedCredits = false
    private enum RetryRequest {
        case analysis(images: [UIImage], mode: CameraMode, description: String?, progressiveMeal: Bool, labelBarcode: String?)
        case text(String)
        case barcode(String)
    }
    @State private var retryRequest: RetryRequest?
    @State private var limitHelp: AILimitHelp?
    /// They went to add a backup or see the plans; the meal in `retryRequest` waits for them.
    @State private var leftForLimitHelp = false
    /// Barcode carried from the "Scan Label" prompt into the next label photo (#485).
    @AppStorage("food.entry.labelBarcode") private var draftLabelBarcode = ""
    @State private var labelScanBarcode = LabelScanBarcodeHandoff()
    /// The in-flight photo/text/barcode analysis behind the analyzing sheet, so Cancel can abort it.
    @State private var analysisTask: Task<Void, Never>?
    /// Progress of the running analysis, so the analyzing sheet can show stage and elapsed time.
    @State private var analysisProgressTracker = AnalysisProgressTracker()
    private var selectedDate: Date {
        get { assistantNavigator.homeDiaryDate }
        nonmutating set { assistantNavigator.homeDiaryDate = newValue }
    }
    @State private var showVoicePopover = false
    @State private var showTextPopover = false
    @State private var showManualPopover = false
    @State private var showSiriPhrases = false
    @State private var savedMealsMode: SavedMealsMode?
    @State private var showCopyFromDaySheet = false
    @State private var confirmLabelReplacement = false
    @State private var pendingLabelBarcode: String?
    @State private var sharedImageNote = ""
    @State private var pendingContextImage: UIImage?
    @State private var captureImages: [UIImage] = []
    @State private var mealPhotoCaptureState = MealPhotoCaptureState()
    @AppStorage("food.entry.textDraft") private var textEntryDraft = ""
    @State private var isImportingPhotos = false
    @State private var showMultiPhotoCaptureSheet = false
    @AppStorage("food.entry.photoNote") private var contextDescription = ""
    @State private var showContextSheet = false
    @State private var voiceAssistant = VoiceAssistantController.shared
    @State private var assistantNavigator = VoiceAssistantNavigator.shared

    enum ActiveSheet: String, Identifiable {
        case analyzing, foodResult, analyzingText, lookingUpBarcode, editFood, importSharedMeal
        /// Analyzing and Review Food share one identity so a fast model
        /// response does not dismiss + re-present the sheet. SwiftUI drops
        /// that swap on slower phones (iPhone 11 / #396).
        var id: String {
            switch self {
            case .analyzing, .analyzingText, .lookingUpBarcode, .foodResult:
                return "foodLog"
            case .editFood, .importSharedMeal:
                return rawValue
            }
        }
    }
    private enum FoodLogPhase: Hashable {
        case analyzing, analyzingText, lookingUpBarcode, result
        var isLoading: Bool { self != .result }
    }
    @State private var activeSheet: ActiveSheet?
    @State private var lastFreeScan = LastFreeScan()
    @State private var foodLogPhase: FoodLogPhase = .result
    /// Bumped to drop a delayed log handoff if another destination starts in the 0.4s gap.
    @State private var loggingHandoffGeneration = 0
    #if DEBUG && targetEnvironment(simulator)
    @State private var didOpenScreenshotEditor = false
    private var screenshotEditorEntry: FoodEntry? {
        guard ScreenshotMode.scene == .food else { return nil }
        return foodStore.entries.first { $0.id == ScreenshotMode.yogurtID }
    }
    #endif
    @State private var editingEntry: FoodEntry?
    @State private var pendingDiaryDeletion: DiaryDeletion?

    private enum DiaryDeletion {
        case food(FoodEntry), water(WaterEntry), fasting(FastingSession)

        var title: String {
            switch self {
            case .food: return String(localized: "Delete Food Log?")
            case .water: return String(localized: "Delete Water Log?")
            case .fasting: return String(localized: "Delete Fasting Log?")
            }
        }

        var message: String {
            switch self {
            case .food: return String(localized: "This removes the food from your diary. Saved favorites are kept.")
            case .water: return String(localized: "This removes the water entry from your diary.")
            case .fasting: return String(localized: "This removes the completed fast from your diary.")
            }
        }
    }
    @State private var selectedFoodIDs: Set<UUID> = []
    private var isDiaryDeletionPresented: Binding<Bool> {
        Binding<Bool>(
            get: { pendingDiaryDeletion != nil },
            set: { presented in
                if !presented { pendingDiaryDeletion = nil }
            }
        )
    }

    private func confirmDiaryDeletion(_ target: DiaryDeletion) {
        switch target {
        case .food(let entry): foodStore.deleteEntry(entry)
        case .water(let entry): waterStore.delete(id: entry.id)
        case .fasting(let session):
            fastingStore.delete(id: session.id)
            refreshFastingGoalNotification()
        }
        pendingDiaryDeletion = nil
    }

    private var isFoodSelectionMode: Bool { !selectedFoodIDs.isEmpty }
    private var foodSelectionSummary: some View {
        HStack(spacing: 8) {
            Button {
                selectedFoodIDs.removeAll()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .accessibilityLabel("Cancel selection")

            Text("\(selectedFoodIDs.count) selected")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .fixedSize(horizontal: true, vertical: false)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var combineFoodButton: some View {
        Button {
            let ids = selectedFoodIDs
            if let combined = foodStore.combineIntoMeal(ids: ids) {
                selectedFoodIDs.removeAll()
                editingEntry = combined
                activeSheet = .editFood
            } else {
                selectedFoodIDs.removeAll()
                errorMessage = String(localized: "Can't combine foods while fasting is active.")
                showError = true
            }
        } label: {
            Text("Combine")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .fixedSize()
                .padding(.horizontal, 16)
                .frame(minHeight: 44)
                .foregroundStyle(selectedFoodIDs.count < 2 ? AnyShapeStyle(.secondary) : AnyShapeStyle(AppColors.onCalorie))
                .background(selectedFoodIDs.count < 2 ? Color.primary.opacity(0.1) : AppColors.calorie, in: Capsule())
        }
        .buttonStyle(.plain)
        .disabled(selectedFoodIDs.count < 2)
        .accessibilityLabel("Combine into Meal")
    }

    @State private var pendingSharedMeals: [FoodEntry] = []

    @State private var currentFoodResult: GeminiService.FoodAnalysis?
    @State private var currentImage: UIImage?
    @State private var currentImages: [UIImage] = []
    @State private var currentEmoji: String?
    @State private var currentFoodSource: FoodSource = .snapFood
    /// The review shows a barcode's saved nutrition label (#485).
    @State private var currentFoodResultUsesSavedLabel = false
    /// The review re-logs an entry that already holds one portion of a split
    /// recipe, so it hides "Servings in recipe" (#458).
    @State private var currentFoodResultIsLoggedPortion = false
    /// False for a food that was logged or saved before, which keeps its serving unit (#843).
    @State private var currentFoodResultIsNewFood = true
    @State private var showNutritionDetail = false
    @State private var showCustomWaterLog = false
    @State private var showFastingStart = false
    @State private var editingFastingSession: FastingSession?
    @State private var showFastingQuickActionDisabled = false
    @State private var showFoodLoggingBlocked = false
    @State private var hasPresentedFoodDestination = false
    @State private var didPrewarmFoodDestinations = false
    // Bumped each time the app is opened (cold launch = 1, then +1 on every
    // return from background). Drives the gauge + macro "fill from zero" reveal.
    // Not bumped on tab switches or data edits, so it only plays on app open.
    @State private var launchFillEpoch = 1
    @State private var wasBackgrounded = false
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(FoodLogSortOrder.storageKey) private var foodLogSortOrderRaw = FoodLogSortOrder.defaultOrder.rawValue
    @AppStorage(HomeTopNutrient.storageKey) private var homeTopNutrientsRaw = HomeTopNutrient.storageValue(for: HomeTopNutrient.defaultSelection)
    @AppStorage(OptionalNutrientGoals.storageKey) private var optionalNutrientGoalsData = Data()
    @AppStorage(HomeDeficitSource.storageKey) private var homeDeficitSource = HomeDeficitSource.estimated
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(WaterQuickAddPresets.key) private var waterQuickAddPresetsRaw = ""
    @AppStorage(FastingSettings.enabledKey) private var fastingTrackingEnabled = false
    @AppStorage(FastingSettings.defaultGoalMinutesKey) private var fastingDefaultGoalMinutes = FastingSettings.defaultGoalMinutes
    @AppStorage(FastingSettings.notificationEnabledKey) private var fastingGoalNotificationEnabled = true
    /// Observed so + menu edits in Settings refresh Home right away.
    @ObservedSetting(AddMenuConfig.storageKey) private var addMenuConfigData: Data? = nil
    @ObservedSetting(HomeFoodShortcuts.storageKey) private var shortcutRaw = ""
    @AppStorage("hideVoiceShortcut") private var hideVoiceShortcut = false
    @AppStorage("hideBarcodePhoto") private var hideBarcodePhoto = false
    @AppStorage("notificationsEnabled") private var notificationsEnabled = false
    @Environment(ProfileStore.self) private var profileStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @State private var reconstructedMaintenance: (date: Date, calories: Int)?
    @State private var weightForecast: HomeWeightForecast?
    @State private var homeEnergy: (date: Date, energy: HealthDailyEnergy)?
    @State private var homeBurnRefreshGeneration = 0
    @State private var showCalorieBreakdown = false
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore

    /// Force a body re-evaluation whenever profileStore.profile changes by reading it
    /// at the top of body. SwiftUI's @Observable tracking sometimes misses the access
    /// when the read is buried in a computed property; explicit access guarantees it.
    private var userProfile: UserProfile { profileStore.profile }
    private struct HomeNutrientBar: Identifiable {
        let id: String
        let label: String
        let current: Double
        let goal: Double
        let unit: String
        let color: Color
        var isPrecise = false
    }

    /// The nutrients chosen for Home, then water when it is tracked.
    private var homeNutrientBars: [HomeNutrientBar] {
        var bars = displayedHomeNutrients.map { nutrient in
            HomeNutrientBar(
                id: nutrient.id, label: nutrient.displayName,
                current: nutrient.value(from: foodStore, on: selectedDate),
                goal: nutrient.goal(for: userProfile, optionalGoals: optionalNutrientGoals),
                unit: nutrient.unit, color: AppColors.nutrient(nutrient), isPrecise: nutrient.isPrecise
            )
        }
        if waterTrackingEnabled, !isPlannedDay {
            bars.append(HomeNutrientBar(
                id: "water", label: "Water",
                current: waterUnit.displayAmount(forMilliliters: waterStore.total(on: selectedDate)),
                goal: waterUnit.displayAmount(forMilliliters: waterDailyGoal),
                unit: waterPillarUnit, color: AppColors.water
            ))
        }
        return bars
    }

    private var calorieGoal: Int { userProfile.effectiveCalories }
    private var proteinGoal: Int { userProfile.effectiveProtein }
    private var carbsGoal: Int { userProfile.effectiveCarbs }
    private var fatGoal: Int { userProfile.effectiveFat }
    private var selectedCalories: Int { foodStore.calories(for: selectedDate) }
    private var isToday: Bool { DiaryDay.isToday(selectedDate) }
    /// A day after today, which only holds planned food (#840): no water, fasting, steps, burned
    /// energy, maintenance or forecast.
    private var isPlannedDay: Bool { MealPlanning.isPlannedDay(selectedDate) }
    /// A fast stops food eaten now, not a meal planned for a later day.
    private var isFoodLoggingPaused: Bool { fastingStore.activeSession != nil && !isPlannedDay }
    private var foodLogSortOrder: FoodLogSortOrder { FoodLogSortOrder.order(for: foodLogSortOrderRaw) }
    private var homeTopNutrients: [HomeTopNutrient] { HomeTopNutrient.selection(from: homeTopNutrientsRaw) }
    private var displayedHomeNutrients: [HomeTopNutrient] { homeTopNutrients }
    private var optionalNutrientGoals: OptionalNutrientGoals { OptionalNutrientGoals.decoded(from: optionalNutrientGoalsData) }
    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }
    private var waterPillarUnit: String { waterUnit == .fluidOunces ? " fl oz" : "ml" }
    private var logDateForSelectedDay: Date { logDate(on: selectedDate) }

    private var navigationTitle: String {
        if isToday { return String(localized: "Today") }
        return selectedDate.formatted(.dateTime.weekday(.wide).month(.abbreviated).day())
    }

    @State private var showDiaryCalendar = false

    private var daySwipeGesture: some Gesture {
        DragGesture(minimumDistance: 24)
            .onEnded { finishDaySwipe($0.translation) }
    }

    private func finishDaySwipe(_ translation: CGSize) {
        let dx = translation.width
        guard abs(dx) > 60, abs(dx) > abs(translation.height) * 1.5 else { return }
        changeDay(by: dx < 0 ? 1 : -1)
    }

    /// Step the selected day by `delta` (−1 previous, +1 next), from the swipe gesture. Won't move
    /// past the last day that can be planned, and gives a light haptic on a successful change. Animates with the existing
    /// `.animation(.snappy, value: selectedDate)` on the List.
    private func changeDay(by delta: Int) {
        let calendar = Calendar.current
        guard let newDate = calendar.date(byAdding: .day, value: delta, to: selectedDate) else { return }
        if delta > 0 && !MealPlanning.canOpen(newDate) { return }
        AppHaptics.impact(.light)
        selectedDate = newDate
    }

    private var dailyStepsTaskKey: String {
        "\(selectedDate.timeIntervalSince1970)-\(healthKitEnabled)"
    }

    private func refreshDailySteps() async {
        guard healthKitEnabled, !isPlannedDay else {
            dailySteps = nil
            return
        }
        let requestedDate = selectedDate
        dailyStepsFetchGeneration += 1
        let generation = dailyStepsFetchGeneration
        guard !Task.isCancelled else { return }
        let steps = await healthKitManager.fetchStepsForDay(requestedDate)
        guard !Task.isCancelled, healthKitEnabled else { return }
        guard generation == dailyStepsFetchGeneration else { return }
        guard Calendar.current.isDate(selectedDate, inSameDayAs: requestedDate) else { return }
        dailySteps = steps
    }

    /// The forecast line is worked out again when the diary, the scale, the profile, the unit or the day changes.
    private var weightForecastTaskKey: String {
        "\(foodStore.loggedRevision)-\(EmpiricalMaintenance.signature(of: weightStore.entries))-\(userProfile.goal)-\(userProfile.goalWeightKg ?? 0)-\(userProfile.tdee)-\(userProfile.planMaintenance ?? 0)-\(userProfile.effectiveCalories)-\(weightUnitRaw)-\(Calendar.current.startOfDay(for: .now))"
    }

    private var maintenanceRecord: MaintenanceRecord? {
        MaintenanceRecord.effective(in: maintenanceHistory, on: selectedDate)
    }

    /// Zero, which the dial leaves out, where no estimate applies: a planned day has none yet.
    private var selectedMaintenance: Int {
        if isPlannedDay { return 0 }
        if isToday, let planned = userProfile.planMaintenance { return planned }
        if let maintenanceRecord { return maintenanceRecord.calories }
        if isToday { return userProfile.maintenanceBreakdown.maintenanceCalories }
        guard let reconstructedMaintenance, reconstructedMaintenance.date == selectedDate else { return 0 }
        return reconstructedMaintenance.calories
    }

    private var calorieBreakdownSheet: some View {
        CalorieBreakdownSheet(
            isToday: isToday,
            breakdown: CalorieBreakdown(
                .init(
                    profile: userProfile,
                    currentMaintenance: MaintenanceRecord.effective(in: maintenanceHistory, on: .now)?.calories ?? 0,
                    dayMaintenance: selectedMaintenance, eaten: selectedCalories, energy: selectedEnergy,
                    loggedWorkouts: strengthWorkoutStore.caloriesBurned(on: selectedDate), deficitSource: homeDeficitSource
                ),
                unit: energyUnit
            ),
            isMaintenanceSaved: maintenanceRecord != nil,
            close: { showCalorieBreakdown = false }
        )
    }

    private var reconstructionKey: String? {
        guard !isToday, !isPlannedDay, maintenanceRecord == nil else { return nil }
        return "\(selectedDate)-\(foodStore.loggedRevision)-\(EmpiricalMaintenance.signature(of: weightStore.entries))-\(bodyFatStore.entriesRevision)-\(userProfile.tdee)-\(calorieGoal)"
    }

    private var selectedEnergy: HealthDailyEnergy? {
        guard healthKitEnabled, !isPlannedDay, let homeEnergy,
              Calendar.current.isDate(homeEnergy.date, inSameDayAs: selectedDate) else { return nil }
        return homeEnergy.energy
    }

    private func refreshHomeEnergy() async {
        guard healthKitEnabled, !isPlannedDay else {
            homeEnergy = nil
            return
        }
        let date = selectedDate
        let energy = await healthKitManager.readEnergyForDay(date)
        guard !Task.isCancelled, healthKitEnabled, selectedDate == date else { return }
        homeEnergy = energy.map { (date, $0) }
    }

    private func logDate(on day: Date, now: Date = .now) -> Date {
        let calendar = Calendar.current
        if DiaryDay.isToday(day, now: now) { return DiaryDay.moment(now: now) }

        let dayComponents = calendar.dateComponents([.year, .month, .day], from: day)
        let timeComponents = calendar.dateComponents([.hour, .minute, .second, .nanosecond], from: now)
        var components = DateComponents()
        components.year = dayComponents.year
        components.month = dayComponents.month
        components.day = dayComponents.day
        components.hour = timeComponents.hour
        components.minute = timeComponents.minute
        components.second = timeComponents.second
        components.nanosecond = timeComponents.nanosecond
        return calendar.date(from: components) ?? day
    }

    /// ScreenshotMode's nutrition scene: the View More sheet, once Home has loaded.
    private func openScreenshotNutritionIfRequested() async {
        #if DEBUG && targetEnvironment(simulator)
        guard ScreenshotMode.scene == .nutrition else { return }
        try? await Task.sleep(for: .seconds(1.2))
        showNutritionDetail = true
        #endif
    }

    private func logWater(_ milliliters: Int) {
        _ = waterStore.add(milliliters: milliliters, on: logDateForSelectedDay)
        AppHaptics.impact(.light)
    }

    private func refreshFastingGoalNotification() {
        notificationManager.scheduleFastingGoal(
            enabled: notificationsEnabled && fastingTrackingEnabled && fastingGoalNotificationEnabled,
            session: fastingStore.activeSession
        )
    }

    private func startFast(goalMinutes: Int) {
        guard fastingStore.start(goalMinutes: goalMinutes) != nil else { return }
        refreshFastingGoalNotification()
        AppHaptics.impact(.medium)
    }

    @discardableResult
    private func endFast() -> Bool {
        guard fastingStore.endActive() != nil else { return false }
        notificationManager.cancelFastingGoal()
        AppHaptics.impact(.medium)
        return true
    }

    @discardableResult
    private func canBeginFoodLogging() -> Bool {
        guard !isFoodLoggingPaused else {
            showFoodLoggingBlocked = true
            return false
        }
        return true
    }

    /// Lets the native menu finish its selection before presenting the chosen destination.
    /// The first presentation skips animation so cold setup cannot stretch the handoff;
    /// later selections retain the short transition that already feels responsive.
    private func presentFoodDestination(_ updates: @escaping () -> Void) {
        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        let shouldAnimate = hasPresentedFoodDestination
        hasPresentedFoodDestination = true

        DispatchQueue.main.async {
            var transaction = Transaction(animation: shouldAnimate ? .easeOut(duration: 0.16) : nil)
            transaction.disablesAnimations = !shouldAnimate
            withTransaction(transaction) {
                updates()
            }
        }
    }

    /// Loads the native menu and media authorization code paths while Home is idle.
    /// Reading authorization status never prompts the user or starts camera/microphone capture.
    private func prewarmFoodDestinations() {
        guard !didPrewarmFoodDestinations else { return }
        didPrewarmFoodDestinations = true

        let placeholderAction = UIAction(title: "") { _ in }
        let placeholderSubmenu = UIMenu(title: "", children: [placeholderAction])
        _ = UIMenu(title: "", children: [placeholderSubmenu])

        Task.detached(priority: .utility) {
            _ = PHPhotoLibrary.authorizationStatus(for: .readWrite)
            _ = AVCaptureDevice.authorizationStatus(for: .video)
            _ = SFSpeechRecognizer.authorizationStatus()
        }
    }

    @ViewBuilder
    private var waterQuickMenuItems: some View {
        Button {
            presentFoodDestination {
                showCustomWaterLog = true
            }
        } label: {
            Label("Custom", systemImage: "slider.horizontal.3")
        }
        // Largest first, as the fixed 3/2/1 glass presets were.
        let presets = WaterQuickAddPresets.decode(waterQuickAddPresetsRaw).reversed()
        ForEach(Array(presets.enumerated()), id: \.offset) { _, milliliters in
            Button {
                logWater(milliliters)
            } label: {
                Label(waterUnit.formatted(milliliters: milliliters), systemImage: "drop.fill")
            }
        }
    }

    private var showsAssistantShortcut: Bool {
        !voiceAssistant.isActive && !hideVoiceShortcut
    }

    private func sortMenu(showsWord: Bool) -> some View {
        Menu {
            Picker("Food Log Order", selection: $foodLogSortOrderRaw) {
                ForEach(FoodLogSortOrder.allCases) { order in
                    Text(order.displayName).tag(order.rawValue)
                }
            }
        } label: {
            HStack(spacing: 4) {
                Image(systemName: "arrow.up.arrow.down")
                    .font(.system(.caption, design: .rounded, weight: .semibold))
                if showsWord {
                    Text("Sort")
                        .font(.system(.subheadline, design: .rounded, weight: .medium))
                        .lineLimit(1)
                }
            }
            .modifier(MealActionLabel())
        }
        .accessibilityLabel("Sort")
    }

    private var homeActionBar: some View {
        VStack(alignment: .trailing, spacing: 12) {
            if showsAssistantShortcut {
                VoiceAssistantHomeButton(controller: voiceAssistant)
            }
            HStack(spacing: 6) {
                if !isFoodLoggingPaused {
                    ForEach(HomeFoodShortcuts(stored: shortcutRaw).methods.compactMap { $0 }) { method in
                        Button {
                            presentFoodDestination { performFoodLogMethod(method) }
                        } label: {
                            Image(systemName: method.systemImageName)
                                .frame(width: 44, height: 44)
                                .foregroundStyle(AppColors.onCalorie)
                                .background(AppColors.calorie, in: Circle())
                        }
                        .accessibilityLabel(method.title)
                        .accessibilityIdentifier("home.foodShortcut.\(method.rawValue)")
                    }
                }
                homeAddMenu
            }
        }
        // The buttons keep their size, so their icons do too.
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .shadow(color: .black.opacity(0.16), radius: 5, y: 2)
        .padding(.trailing, 16)
        .padding(.bottom, 12)
    }

    private var diaryDateHeader: some View {
        @Bindable var navigator = assistantNavigator
        return HStack(spacing: 4) {
            Button {
                showDiaryCalendar = true
            } label: {
                HStack(spacing: 8) {
                    Text(navigationTitle)
                        .font(.system(.title3, design: .rounded, weight: .bold))
                        .foregroundStyle(Color.primary)
                    Image(systemName: "calendar")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .accessibilityHidden(true)
                }
                .frame(minHeight: 44)
            }
            .accessibilityIdentifier("home.calendar")
            .popover(isPresented: $showDiaryCalendar) {
                DatePicker("Date", selection: $navigator.homeDiaryDate, in: MealPlanning.selectableDates(), displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .frame(width: 320)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.vertical, 8)
                    .onChange(of: selectedDate) { showDiaryCalendar = false }
                    .presentationCompactAdaptation(.popover)
                    .accessibilityIdentifier("home.calendarPopup")
            }
            if isPlannedDay {
                Text("Planned", comment: "Home: a small label next to the date of a day after today, whose food is planned and not eaten yet.")
                    .font(.system(.caption, design: .rounded, weight: .medium))
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Color.primary.opacity(0.07), in: Capsule())
                    .padding(.leading, 4)
                    .accessibilityIdentifier("home.planned")
            }
            Spacer(minLength: 0)
        }
        .buttonStyle(.borderless)
        .tint(AppColors.calorie)
    }

    private var homeAddMenu: some View {
        Menu {
            // A later day only takes food.
            if fastingTrackingEnabled, !isPlannedDay {
                Section {
                    if fastingStore.activeSession != nil {
                        Menu {
                            Button {
                                endFast()
                            } label: {
                                Label("End Fast", systemImage: "stop.fill")
                            }
                            Button(role: .destructive) {
                                fastingStore.cancelActive()
                                notificationManager.cancelFastingGoal()
                            } label: {
                                Label("Cancel Fast", systemImage: "trash")
                            }
                        } label: {
                            Label("Fasting", systemImage: "timer")
                        }
                    } else {
                        Button {
                            presentFoodDestination {
                                showFastingStart = true
                            }
                        } label: {
                            Label("Start Fast", systemImage: "timer")
                        }
                    }
                }
            }
            if waterTrackingEnabled, !isPlannedDay {
                Section {
                    Menu {
                        waterQuickMenuItems
                    } label: {
                        Label("Water", systemImage: "drop.fill")
                    }
                }
            }
            if !isFoodLoggingPaused {
                configuredFoodAddMenuContent
            }
        } label: {
            Image(systemName: "plus")
                .font(.system(size: 26, weight: .semibold))
                .foregroundStyle(AppColors.onCalorie)
                .frame(width: 60, height: 60)
                .background(AppColors.calorie, in: Circle())
        }
        .menuOrder(.fixed)
        .accessibilityIdentifier("home.add")
        // Always above the button: beside it, right over the keyboard, iOS 27.0 keeps resizing the box.
        .popover(isPresented: $showTextPopover, arrowEdge: .bottom) {
            TextFoodInputView(
                draft: $textEntryDraft,
                onCancel: {
                    showTextPopover = false
                },
                onSubmit: { description in
                    showTextPopover = false
                    textEntryDraft = ""
                    currentImage = nil
                    currentImages = []
                    currentEmoji = nil
                    currentFoodSource = .textInput
                    afterLoggingPresentationDismisses {
                        startTextAnalysis(description)
                    }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
        .popover(isPresented: $showVoicePopover, arrowEdge: .bottom) {
            VoiceInputView(
                onCancel: {
                    showVoicePopover = false
                },
                onSubmit: { description in
                    showVoicePopover = false
                    currentImage = nil
                    currentImages = []
                    currentEmoji = nil
                    currentFoodSource = .textInput
                    afterLoggingPresentationDismisses {
                        startTextAnalysis(description)
                    }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
        .popover(isPresented: $showManualPopover, arrowEdge: .bottom) {
            ManualEntryView(
                logDate: logDateForSelectedDay,
                onCancel: { showManualPopover = false },
                onSave: { entry in
                    showManualPopover = false
                    if !foodStore.addEntry(entry) { showFoodLoggingBlocked = true }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
    }

    var body: some View {
        homeContent
            .alert(Text("replaceDraft", tableName: "LabelDraft"), isPresented: $confirmLabelReplacement) {
                Button(role: .destructive) {
                    startLabelCapture(barcode: pendingLabelBarcode)
                    pendingLabelBarcode = nil
                } label: { Text("discardDraft", tableName: "LabelDraft") }
                Button("Cancel", role: .cancel) { pendingLabelBarcode = nil }
            }
            .alert(pendingDiaryDeletion?.title ?? String(localized: "Delete Entry?"), isPresented: isDiaryDeletionPresented, presenting: pendingDiaryDeletion) { target in
                Button("Cancel", role: .cancel) { pendingDiaryDeletion = nil }
                Button("Delete", role: .destructive) {
                    confirmDiaryDeletion(target)
                }
            } message: { target in
                Text(target.message)
            }
            .background {
                // The compact assistant floats where the orb button sits, above the tab bar.
                GeometryReader { proxy in
                    Color.clear
                        .onAppear { assistantNavigator.contentBottomInset = proxy.safeAreaInsets.bottom }
                        .onChange(of: proxy.safeAreaInsets.bottom) { _, inset in
                            assistantNavigator.contentBottomInset = inset
                        }
                }
            }
            .onChange(of: selectedDate) { _, _ in
                selectedFoodIDs.removeAll()
            }
            #if DEBUG && targetEnvironment(simulator)
            .onChange(of: screenshotEditorEntry?.id, initial: true) { _, _ in
                guard !didOpenScreenshotEditor, let entry = screenshotEditorEntry else { return }
                didOpenScreenshotEditor = true
                editingEntry = entry
                activeSheet = .editFood
            }
            #endif
            .onChange(of: assistantNavigator.diaryDateRequest?.id) { _, _ in
                handleAssistantRequests()
            }
            .onChange(of: assistantNavigator.foodEntryRequest?.id) { _, _ in
                handleAssistantRequests()
            }
            .onAppear {
                handleAssistantRequests()
                #if DEBUG
                if FudCameraDemo.takeLaunchOpen() {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { showCamera = true }
                }
                #endif
            }
    }

    /// The voice assistant shows a diary day or opens a logged food for editing.
    private func handleAssistantRequests() {
        if assistantNavigator.takeDiaryDateRequest() != nil {
            selectedFoodIDs.removeAll()
        }
        guard let entryID = assistantNavigator.takeFoodEntryRequest(),
              let entry = foodStore.entries.first(where: { $0.id == entryID }) else { return }
        selectedFoodIDs.removeAll()
        let hadSheet = activeSheet != nil
        activeSheet = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + (hadSheet ? 0.45 : 0.1)) {
            editingEntry = entry
            activeSheet = .editFood
        }
    }

    private var homeContent: some View {
        // Explicit observation tracking — reads profileStore.profile at body root
        // so SwiftUI invalidates this view on every profile mutation.
        let _ = profileStore.profile
        @Bindable var navigator = assistantNavigator
        return NavigationStack {
            List {
                // Week energy strip
                Section {
                    diaryDateHeader
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 4, trailing: 12))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    WeekEnergyStrip(
                        selectedDate: $navigator.homeDiaryDate,
                        caloriesForDate: { foodStore.calories(for: $0) },
                        calorieGoal: calorieGoal
                    )
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                }
                .listSectionSpacing(14)

                // One hit area covers the gauge, steps, nutrients, and the spaces between them.
                Section {
                    VStack(spacing: dynamicTypeSize > .xLarge ? 12 : 16) {
                        CalorieGauge(
                            eaten: selectedCalories,
                            goal: calorieGoal,
                            deficit: HomeDeficit(
                                source: homeDeficitSource, eaten: selectedCalories, maintenance: selectedMaintenance,
                                energy: selectedEnergy, bmr: Int(userProfile.bmr.rounded())
                            ),
                            healthEnergy: selectedEnergy,
                            steps: isPlannedDay ? nil : dailySteps,
                            launchFillEpoch: launchFillEpoch,
                            forecast: isToday ? weightForecast : nil,
                            onForecastTap: { assistantNavigator.showWeightForecast() },
                            onExplain: isPlannedDay ? nil : (CalorieBreakdownSheet.title(isToday: isToday), { showCalorieBreakdown = true })
                        )
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                            .task(id: reconstructionKey) {
                                guard !Task.isCancelled, !isToday, !isPlannedDay, maintenanceRecord == nil else { return }
                                reconstructedMaintenance = (selectedDate, MaintenanceRecord.reconstructedCalories(
                                    on: selectedDate, foods: foodStore.loggedEntries, weights: weightStore.entries,
                                    bodyFat: bodyFatStore.entries, profile: userProfile
                                ))
                            }
                            .task(id: weightForecastTaskKey) {
                                await Task.yield()
                                let result = WeightPrediction.make(
                                    foods: foodStore.loggedEntries, weights: weightStore.entries,
                                    profile: userProfile, usesPounds: weightUnitRaw != "kg"
                                )
                                guard !Task.isCancelled else { return }
                                let format = WeightForecastFormat(usesPounds: weightUnitRaw != "kg")
                                weightForecast = result.forecast.map { HomeWeightForecast($0, format: format) }
                            }
                            .task(id: "\(dailyStepsTaskKey)-\(homeBurnRefreshGeneration)") {
                                await refreshHomeEnergy()
                            }

                        if isPlannedDay {
                            Text("Planned food counts once this day comes.", comment: "Home, below the calorie dial on a day after today. The food added there is a plan until that day.")
                                .font(.system(.footnote, design: .rounded))
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("home.plannedHint")
                        }

                        // Two nutrients a row, each a slanted-segment loading bar.
                        let bars = homeNutrientBars
                        let perRow = dynamicTypeSize.isAccessibilitySize ? 1 : 2
                        Grid(alignment: .bottom, horizontalSpacing: 18, verticalSpacing: 12) {
                            ForEach(Array(stride(from: 0, to: bars.count, by: perRow)), id: \.self) { start in
                                GridRow {
                                    // The last bar of an odd number takes the whole row.
                                    let isAlone = start + 1 >= bars.count
                                    ForEach(bars[start..<min(start + perRow, bars.count)]) { bar in
                                        MacroLoadingBar(
                                            label: bar.label, current: bar.current, goal: bar.goal,
                                            unit: bar.unit, color: bar.color, isPrecise: bar.isPrecise,
                                            isWide: isAlone || perRow == 1,
                                            launchFillEpoch: launchFillEpoch
                                        )
                                        .gridCellColumns(isAlone ? perRow : 1)
                                    }
                                }
                            }
                        }
                        .contentShape(Rectangle())

                        HStack(spacing: 8) {
                            Text("View More")
                                .font(.system(.subheadline, design: .rounded, weight: .medium))
                                .foregroundStyle(.secondary)
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                        .frame(minHeight: 44)
                        .overlay(alignment: .top) { Divider() }
                        .contentShape(Rectangle())
                        .overlay { DiaryNutritionTapTarget { showNutritionDetail = true } }
                        .accessibilityElement(children: .combine)
                        .accessibilityAddTraits(.isButton)
                        .accessibilityAction { showNutritionDetail = true }
                        .accessibilityIdentifier("home.viewMore")
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                    .simultaneousGesture(daySwipeGesture)
                    .listRowInsets(EdgeInsets(top: 14, leading: 16, bottom: 0, trailing: 16))
                    .listRowBackground(AppColors.appCard)
                    .listRowSeparator(.hidden)
                }

                // Unified diary: water and fasting are grouped by their log/end time,
                // but stay excluded from food calories, macros, sharing and favorites.
                // Tracking preferences control new-entry UI, not persisted history.
                // Keep previously logged water and fasting sessions visible after
                // either tracker is disabled so the diary never appears to lose data.
                let diaryFasts = fastingStore.completed(on: selectedDate)
                    + (isToday ? [fastingStore.activeSession].compactMap { $0 } : [])
                let mealGroups = homeDiaryMealGroups(
                    foodEntries: foodStore.entries(for: selectedDate),
                    waterEntries: waterStore.entries(on: selectedDate),
                    fastingSessions: diaryFasts,
                    order: foodLogSortOrder
                )
                if mealGroups.isEmpty {
                    Section {
                        AppEmptyState(
                            systemImage: "fork.knife", color: AppColors.food,
                            title: String(localized: "No diary entries")
                        )
                        .listRowBackground(AppColors.appCard)
                    } header: {
                        Text(isToday ? "Today's Diary" : "Diary")
                            .font(.system(.title3, design: .rounded, weight: .bold))
                            .foregroundStyle(Color.primary)
                            .textCase(nil)
                            .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 8, trailing: 16))
                    }
                } else {
                    ForEach(mealGroups) { group in
                        Section {
                            ForEach(group.items) { item in
                                Group {
                                    switch item {
                                    case .food(let entry):
                                        HStack(spacing: 12) {
                                            if isFoodSelectionMode {
                                                Image(systemName: selectedFoodIDs.contains(entry.id) ? "checkmark.circle.fill" : "circle")
                                                    .font(.title2)
                                                    .foregroundStyle(selectedFoodIDs.contains(entry.id) ? AppColors.calorie : .secondary)
                                            }
                                            FoodRow(entry: entry, compactMetadata: !isFoodSelectionMode) { preview in
                                                guard !diaryPreviewInFlight, quickActionRequest == nil,
                                                      foodLogMethodRequest == nil, !showCamera else { return }
                                                diaryPreviewInFlight = true
                                                diaryPreview = preview
                                            }
                                        }
                                        .contentShape(Rectangle())
                                        .onTapGesture {
                                            if isFoodSelectionMode {
                                                if selectedFoodIDs.contains(entry.id) {
                                                    selectedFoodIDs.remove(entry.id)
                                                } else {
                                                    selectedFoodIDs.insert(entry.id)
                                                }
                                            } else {
                                                editingEntry = entry
                                                activeSheet = .editFood
                                            }
                                        }
                                        .onLongPressGesture {
                                            selectedFoodIDs.insert(entry.id)
                                        }
                                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                            if !isFoodSelectionMode {
                                                Button {
                                                    pendingDiaryDeletion = .food(entry)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                                Button {
                                                    foodStore.toggleFavorite(entry)
                                                } label: {
                                                    Label(foodStore.isFavorite(entry) ? "Unfavorite" : "Favorite", systemImage: foodStore.isFavorite(entry) ? "heart.slash.fill" : "heart.fill")
                                                }
                                                .tint(AppColors.calorie)
                                            }
                                        }
                                    case .water(let entry):
                                        WaterLogRow(entry: entry, unit: waterUnit)
                                            .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                                Button {
                                                    pendingDiaryDeletion = .water(entry)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                            }
                                    case .fasting(let session):
                                        Button {
                                            editingFastingSession = session
                                        } label: {
                                            if session.isActive {
                                                ActiveFastingRow(session: session)
                                            } else {
                                                CompletedFastingRow(session: session)
                                            }
                                        }
                                        .buttonStyle(.plain)
                                        .swipeActions(edge: .trailing, allowsFullSwipe: !session.isActive) {
                                            if session.isActive {
                                                Button {
                                                    endFast()
                                                } label: {
                                                    Label("End Fast", systemImage: "stop.fill")
                                                }
                                                .tint(AppColors.calorie)
                                                Button(role: .destructive) {
                                                    fastingStore.cancelActive()
                                                    notificationManager.cancelFastingGoal()
                                                } label: {
                                                    Label("Cancel Fast", systemImage: "trash.fill")
                                                }
                                            } else {
                                                Button {
                                                    pendingDiaryDeletion = .fasting(session)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                            }
                                        }
                                    }
                                }
                                .padding(.trailing, isFoodSelectionMode ? 0 : DiaryRowLayout.actionClearance)
                                .alignmentGuide(.listRowSeparatorLeading) { _ in DiaryRowLayout.textStart }
                                .listRowInsets(DiaryRowLayout.insets)
                                .listRowBackground(AppColors.appCard)
                            }
                        } header: {
                            MealTitle(meal: group.meal) {
                                if group.id == mealGroups.first?.id {
                                    ViewThatFits(in: .horizontal) {
                                        sortMenu(showsWord: true)
                                        sortMenu(showsWord: false)
                                    }
                                }
                                if !group.foodEntries.isEmpty {
                                    Button {
                                        MealShare.presentShareSheet(for: group.foodEntries)
                                    } label: {
                                        Image(systemName: "square.and.arrow.up")
                                            .font(.system(.subheadline, design: .rounded, weight: .medium))
                                            .modifier(MealActionLabel())
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("Share Meal")
                                }
                            } totals: {
                                if !group.foodEntries.isEmpty {
                                    let calories = Text(energyUnit.format(kcal: group.totalCalories))
                                        .font(.system(.subheadline, design: .rounded, weight: .bold))
                                        .foregroundStyle(AppColors.calorie)
                                        .accessibilityIdentifier("home.meal.calories")
                                    let macros = Text("\(Int(group.totalProtein.rounded()))P · \(Int(group.totalCarbs.rounded()))C · \(Int(group.totalFat.rounded()))F")
                                        .font(.system(.footnote, design: .rounded))
                                        .foregroundStyle(Color.secondary)
                                        .accessibilityIdentifier("home.meal.macros")
                                    ViewThatFits(in: .horizontal) {
                                        HStack(alignment: .firstTextBaseline, spacing: 8) { calories; macros }
                                        VStack(alignment: .leading, spacing: 1) { calories; macros }
                                    }
                                    .monospacedDigit()
                                    .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.trailing, isFoodSelectionMode ? 0 : DiaryRowLayout.actionClearance)
                            .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 8, trailing: 16))
                        }
                    }
                }
            }
            .listSectionSpacing(dynamicTypeSize > .xLarge ? .compact : .default)
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .readableWidth()
            .background(AppColors.appBackground)
            .animation(.snappy, value: selectedDate)
            .task(id: dailyStepsTaskKey) {
                await refreshDailySteps()
            }
            .contentMargins(.top, 4, for: .scrollContent)
            // Extra travel at the end, without clipping the list behind the floating buttons.
            .contentMargins(.bottom, isFoodSelectionMode ? 8 : (showsAssistantShortcut ? 156 : 84), for: .scrollContent)
            .sensoryFeedback(.selection, trigger: selectedFoodIDs) { _, selection in
                !selection.isEmpty
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if isFoodSelectionMode {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 12) {
                            foodSelectionSummary
                            combineFoodButton
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            foodSelectionSummary
                            combineFoodButton
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 20))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(AppColors.appBackground)
                }
            }
            .navigationTitle("")
            .navigationBarTitleDisplayMode(.inline)
            .overlay(alignment: .bottomTrailing) {
                if !isFoodSelectionMode { homeActionBar }
            }
            .fullScreenImagePreview($diaryPreview, onDismiss: {
                diaryPreviewInFlight = false
            })
            .fullScreenCover(isPresented: $showCamera) {
                let title: String? = captureImages.isEmpty ? nil : String(localized: "Photo \(captureImages.count + 1)")
                let onCancel = {
                    if !captureImages.isEmpty {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                            showMultiPhotoCaptureSheet = true
                        }
                    } else {
                        labelScanBarcode.clear()
                    }
                }
                // The Fud AI camera: AR portion mode measures the table in the
                // background when it is on and ARKit runs, for the analysis prompt.
                // Barcode is offered only for a new meal, not a second photo or a label scan.
                let offersBarcode = captureImages.isEmpty && labelScanBarcode.barcode == nil
                FudCameraView(
                    image: $capturedImage,
                    title: title,
                    onCancel: onCancel,
                    offersAR: !foodCameraARFailed,
                    offersTip: true,
                    onBarcode: offersBarcode ? { barcode in
                        showCamera = false
                        afterLoggingPresentationDismisses {
                            startBarcodeLookup(barcode)
                        }
                    } : nil,
                    onARFailed: { foodCameraARFailed = true }
                )
                .ignoresSafeArea()
            }
            .fullScreenCover(isPresented: $showBarcodeScanner) {
                BarcodeScannerView(
                    onScan: { barcode in
                        showBarcodeScanner = false
                        afterLoggingPresentationDismisses {
                            startBarcodeLookup(barcode)
                        }
                    },
                    onCancel: {
                        showBarcodeScanner = false
                    }
                )
                .ignoresSafeArea()
            }
            .onChange(of: captureImages) { _, images in
                FoodCaptureArchive.save(images)
            }
            // Hosted AI's limit follows the plan, and RevenueCat can answer after capture
            // started (just after launch) or the plan can change while the review is open.
            .onChange(of: RevenueCatManager.shared.hasHostedEntitlement) { _, _ in
                refreshMealPhotoLimit()
            }
            .onChange(of: capturedImage) { oldValue, newValue in
                guard let image = newValue else { return }
                capturedImage = nil
                currentEmoji = nil
                refreshMealPhotoLimit()

                if captureImages.isEmpty { draftLabelBarcode = labelScanBarcode.barcode ?? "" }
                captureImages.append(image)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                    showMultiPhotoCaptureSheet = true
                }
            }
            .sheet(isPresented: $showMultiPhotoCaptureSheet, onDismiss: {
                // Removing the last photo or swiping the sheet down leaves the
                // label scan, so its barcode must not reach a later photo log (#485).
                labelScanBarcode.captureSheetDismissed()
            }) {
                MultiPhotoCaptureSheet(
                    images: $captureImages,
                    isImportingPhotos: isImportingPhotos,
                    photoLimit: mealPhotoLimit,
                    photoLimitIsHosted: mealPhotoLimitIsHosted,
                    selectedPhotoItems: $selectedPhotoItems,
                    description: $contextDescription,
                    captureState: $mealPhotoCaptureState,
                    onAddPhoto: {
                        guard captureImages.count < mealPhotoLimit else { return }
                        labelScanBarcode.keepForAnotherPhoto()
                        showMultiPhotoCaptureSheet = false
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            showCamera = true
                        }
                    },
                    onRemove: { index in
                        guard captureImages.indices.contains(index) else { return }
                        captureImages.remove(at: index)
                        if captureImages.isEmpty {
                            contextDescription = ""
                            draftLabelBarcode = ""
                            mealPhotoCaptureState = MealPhotoCaptureState()
                            showMultiPhotoCaptureSheet = false
                        }
                    },
                    onAnalyze: { progressiveMeal in
                        let images = captureImages
                        let description = cameraMode == .snapFoodWithContext ? contextDescription : nil
                        let transientBarcode = labelScanBarcode.take()
                        let labelBarcode = draftLabelBarcode.isEmpty ? transientBarcode : draftLabelBarcode
                        draftLabelBarcode = ""
                        showMultiPhotoCaptureSheet = false
                        captureImages = []
                        mealPhotoCaptureState = MealPhotoCaptureState()
                        contextDescription = ""
                        currentImages = images
                        currentImage = images.first
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                            startAnalysis(
                                images: images,
                                mode: cameraMode,
                                description: description,
                                progressiveMeal: progressiveMeal,
                                labelBarcode: labelBarcode
                            )
                        }
                    },
                    onCancel: {
                        showMultiPhotoCaptureSheet = false
                        labelScanBarcode.clear()
                    }
                )
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
            }
            .sheet(isPresented: $showContextSheet) {
                ContextDescriptionSheet(
                    image: pendingContextImage,
                    description: $sharedImageNote,
                    onAnalyze: {
                        let desc = sharedImageNote
                        let image = pendingContextImage
                        showContextSheet = false
                        pendingContextImage = nil

                        if let image {
                            // Delay presenting the next sheet until the current one fully dismisses.
                            // This prevents SwiftUI from silently ignoring the new activeSheet presentation.
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                                currentImage = image // Ensure currentImage is set so AnalyzingView/FoodResultView shows the image
                                currentImages = [image]
                                startAnalysis(image: image, mode: .snapFoodWithContext, description: desc)
                            }
                        }
                    },
                    onCancel: {
                        showContextSheet = false
                        pendingContextImage = nil
                        currentImage = nil
                        currentImages = []
                    }
                )
            }
            .sheet(item: $activeSheet, onDismiss: openPlansAfterLastFreeScan) { sheet in
                switch sheet {
                case .analyzing, .analyzingText, .lookingUpBarcode, .foodResult:
                    // Drive content from foodLogPhase, not the captured `sheet`
                    // value — `.sheet(item:)` will not recreate the body when
                    // identity stays `foodLog`.
                    Group {
                    switch foodLogPhase {
                    case .analyzing:
                        AnalyzingView(image: currentImage, progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .analyzingText:
                        AnalyzingView(image: nil, message: String(localized: "Looking up nutrition..."), progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .lookingUpBarcode:
                        AnalyzingView(image: nil, message: String(localized: "Looking up barcode..."), progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .result:
                    if let result = currentFoodResult {
                        FoodResultView(
                            images: currentImages,
                            emoji: currentEmoji,
                            source: currentFoodSource,
                            name: result.name,
                            calories: result.calories,
                            protein: result.protein,
                            carbs: result.carbs,
                            fat: result.fat,
                            ingredients: result.ingredients,
                            progressiveMeal: result.progressiveMeal,
                            productMetadata: result.productMetadata,
                            aiAllergens: result.aiAllergens,
                            referenceFood: result.referenceFood,
                            answeredBy: result.answeredBy,
                            usesSavedBarcodeLabel: currentFoodResultUsesSavedLabel,
                            isNewFood: currentFoodResultIsNewFood,
                            allowsRecipeServings: !currentFoodResultIsLoggedPortion,
                            servingSizeGrams: result.servingSizeGrams,
                            nutrients: MealMicronutrientSnapshot(from: result),
                            servingUnitOptions: result.servingUnitOptions,
                            selectedServingUnit: result.selectedServingUnit,
                            selectedServingQuantity: result.selectedServingQuantity,
                            servingSizeIsKnown: result.servingSizeIsKnown,
                            logDate: logDateForSelectedDay,
                            profile: userProfile,
                            entriesForDate: { foodStore.entries(for: $0) },
                            weightMetric: weightUnitRaw == "kg",
                            onLog: { entry in
                                if foodStore.addEntry(entry) {
                                    lastFreeScan.foodLogged()
                                } else {
                                    showFoodLoggingBlocked = true
                                }
                            }
                        )
                    }
                    }
                    }
                    .id(foodLogPhase)
                case .editFood:
                    if let editingEntry {
                        EditFoodEntryView(entry: editingEntry)
                    }
                case .importSharedMeal:
                    ImportSharedMealView(meals: pendingSharedMeals) { meals in
                        let logDate = logDateForSelectedDay
                        for meal in meals {
                            if !foodStore.addEntry(meal.duplicatedForLogging(at: logDate, mealType: meal.mealType)) {
                                showFoodLoggingBlocked = true
                                break
                            }
                        }
                        activeSheet = nil
                    } onCancel: {
                        activeSheet = nil
                    }
                }
            }
            .sheet(item: $savedMealsMode, content: { mode in
                RecentsView(mode: mode, logDate: logDateForSelectedDay, onReview: { entry in
                    afterLoggingPresentationDismisses {
                        labelScanBarcode.clear()
                        currentImages = entry.parentImageData.compactMap(UIImage.init(data:))
                        currentImage = currentImages.first
                        currentEmoji = entry.emoji
                        currentFoodSource = entry.source
                        currentFoodResult = entry.reviewAnalysis
                        currentFoodResultUsesSavedLabel = false
                        currentFoodResultIsLoggedPortion = RecipeServings.isLoggedPortion(options: entry.servingUnitOptions)
                        currentFoodResultIsNewFood = false
                        foodLogPhase = .result
                        activeSheet = .foodResult
                    }
                })
            })
            .sheet(isPresented: $showCopyFromDaySheet) {
                CopyFromDaySheet(targetDate: selectedDate)
            }
            .sheet(isPresented: $showFastingStart) {
                FastingStartSheet(defaultGoalMinutes: fastingDefaultGoalMinutes) { goalMinutes in
                    startFast(goalMinutes: goalMinutes)
                }
            }
            .sheet(item: $editingFastingSession) { session in
                FastingSessionEditorView(
                    session: session,
                    onSave: { updated in
                        let saved = fastingStore.update(updated)
                        if saved { refreshFastingGoalNotification() }
                        return saved
                    },
                    onEndNow: { updated in
                        guard fastingStore.update(updated) else { return false }
                        return endFast()
                    },
                    onDelete: { removed in
                        fastingStore.delete(id: removed.id)
                        refreshFastingGoalNotification()
                    }
                )
            }
            .sheet(isPresented: $showSiriPhrases) {
                NavigationStack {
                    SiriPhrasesSettingsView()
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Done") {
                                    showSiriPhrases = false
                                }
                            }
                        }
                }
            }
            .interactiveDismissDisabled(foodLogPhase.isLoading && (
                activeSheet == .analyzing || activeSheet == .analyzingText || activeSheet == .lookingUpBarcode
            ))
            .photosPicker(
                isPresented: $showPhotoPicker,
                selection: $selectedPhotoItems,
                maxSelectionCount: mealPhotoLimit,
                selectionBehavior: .ordered,
                matching: .images
            )
            .onChange(of: selectedPhotoItems) { oldValue, newValue in
                guard !newValue.isEmpty else { return }
                selectedPhotoItems = []
                // Keep every photo the user picked: both pickers already stopped at the limit
                // they opened with, read when capture started (#801). Reading it again here
                // could drop picked photos if AI Access had changed in the meantime.
                Task {
                    var imported: [UIImage] = []
                    for item in newValue {
                        if let data = try? await item.loadTransferable(type: Data.self),
                           let image = UIImage(data: data) {
                            imported.append(image)
                        }
                    }
                    if !imported.isEmpty {
                        captureImages += imported
                        currentImage = captureImages.first
                        currentImages = captureImages
                        currentEmoji = nil
                        currentFoodSource = .snapFood
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                            showMultiPhotoCaptureSheet = true
                        }
                    }
                }
            }
            .alert("Error", isPresented: $showError) {
                if let limitHelp {
                    Button("Add a Backup") {
                        leftForLimitHelp = true
                        limitHelp.addBackup()
                    }
                    if let hosted = limitHelp.hosted {
                        Button("Let Fud AI Run the AI") {
                            leftForLimitHelp = true
                            if hosted == .plans { showHostedPaywall = true }
                            else { assistantNavigator.show(.settings, settingsSection: .aiAccess) }
                        }
                    }
                }
                Button("Retry") { retryLastRequest() }
                Button("Cancel", role: .cancel) { retryRequest = nil }
            } message: {
                Text(errorMessage)
            }
            .alert("Your meal is still here", isPresented: $showWaitingMeal) {
                Button("Retry") { retryLastRequest() }
                Button("Cancel", role: .cancel) { retryRequest = nil }
            }
            .onChange(of: assistantNavigator.currentScreen) { _, screen in
                if screen == .home { offerWaitingMeal() }
            }
            .sheet(isPresented: $showHostedQuotaPaywall) {
                HostedQuotaSoftPaywall(
                    onBuyCreditsOrUpgrade: {
                        if RevenueCatManager.shared.hasHostedEntitlement {
                            showHostedCredits = true
                        } else {
                            showHostedPaywall = true
                        }
                    },
                    onSwitchBYOK: {}
                )
            }
            .sheet(isPresented: $showHostedPaywall, onDismiss: offerWaitingMeal) {
                HostedPaywallView()
            }
            .sheet(isPresented: $showHostedCredits) {
                HostedCreditsSheet()
            }
            .alert("Food logging paused", isPresented: $showFoodLoggingBlocked) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("End or cancel your active fast before logging food.")
            }
            .alert("Fasting Tracking off", isPresented: $showFastingQuickActionDisabled) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Enable Fasting Tracking in Settings to use this shortcut.")
            }
            .sheet(isPresented: $showNutritionDetail) {
                NutritionDetailView(date: selectedDate, homeTopNutrientsRaw: $homeTopNutrientsRaw)
            }
            .sheet(isPresented: $showCalorieBreakdown) { calorieBreakdownSheet }
            .task { await openScreenshotNutritionIfRequested() }
            .sheet(isPresented: $showCustomWaterLog) {
                WaterCustomAmountSheet(unit: waterUnit, onAdd: logWater)
            }
            .onOpenURL { url in
                if url.scheme == "fudai", url.host == "import-share-image" {
                    checkAndConsumeSharedImage()
                } else if MealShare.handles(url) {
                    // Shared meal — custom scheme or https Universal Link (issue #107).
                    // Universal Links open the app directly (no browser). Confirm before adding.
                    guard canBeginFoodLogging() else { return }
                    guard let meals = MealShare.meals(from: url) else { return }
                    activeSheet = nil
                    pendingSharedMeals = meals
                    makeWayForImport()
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                        makeWayForImport()
                        activeSheet = .importSharedMeal
                    }
                }
            }
            .onAppear {
                checkAndConsumeSharedImage()
                prewarmFoodDestinations()
            }
            .task(id: loggingRequestID(quickActionRequest?.id)) {
                presentQuickActionIfPossible()
            }
            .task(id: loggingRequestID(foodLogMethodRequest?.id)) {
                presentFoodLogMethodIfPossible()
            }
            .onChange(of: activeSheet) { oldValue, newValue in
                if oldValue != nil && newValue == nil {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        presentQuickActionIfPossible()
                        presentFoodLogMethodIfPossible()
                    }
                } else {
                    presentQuickActionIfPossible()
                    presentFoodLogMethodIfPossible()
                }
            }
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase == .active {
                    checkAndConsumeSharedImage()
                    Task { await refreshDailySteps() }
                    // Returned to the foreground -> replay the fill-from-zero reveal.
                    // Gated on wasBackgrounded so transient .inactive blips (control
                    // center, app switcher) don't retrigger it.
                    if wasBackgrounded {
                        launchFillEpoch += 1
                        wasBackgrounded = false
                    }
                    homeBurnRefreshGeneration += 1
                } else if newPhase == .background {
                    wasBackgrounded = true
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertScanLabel)) { notification in
                retryRequest = nil
                openCameraForNutritionLabel(barcode: notification.object as? String)
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertRetry)) { _ in
                retryLastRequest()
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertCancel)) { _ in
                retryRequest = nil
            }
        }
    }

    // Clearing the item starts dismissal. Wait for onDismiss before allowing
    // a second full-screen cover, then retry with the current scene and request.
    private func loggingRequestID(_ id: UUID?) -> UUID? {
        guard scenePhase == .active, !diaryPreviewInFlight || diaryPreview != nil else { return nil }
        return id
    }

    private func prepareForLoggingRequest() -> Bool {
        guard scenePhase == .active else { return false }
        if diaryPreviewInFlight {
            diaryPreview = nil
            return false
        }
        return true
    }

    @MainActor
    private func presentQuickActionIfPossible() {
        guard let request = quickActionRequest, activeSheet == nil, prepareForLoggingRequest() else { return }

        let hadOpenDestination = showCamera || showBarcodeScanner || showPhotoPicker
            || showVoicePopover || showTextPopover || showManualPopover
            || savedMealsMode != nil || showContextSheet || showMultiPhotoCaptureSheet
            || showCalorieBreakdown || showFastingStart || editingFastingSession != nil

        showCamera = false
        showBarcodeScanner = false
        showPhotoPicker = false
        showVoicePopover = false
        showTextPopover = false
        showManualPopover = false
        savedMealsMode = nil
        showContextSheet = false
        showMultiPhotoCaptureSheet = false
        showCopyFromDaySheet = false
        showNutritionDetail = false
        showCalorieBreakdown = false
        showCustomWaterLog = false
        showError = false
        showFastingStart = false
        editingFastingSession = nil
        selectedDate = DiaryDay.moment()

        if request.action == .fasting {
            onQuickActionHandled(request.id)
            let launchFasting: @MainActor @Sendable () -> Void = {
                if !fastingTrackingEnabled {
                    showFastingQuickActionDisabled = true
                } else if let active = fastingStore.activeSession {
                    editingFastingSession = active
                } else {
                    showFastingStart = true
                }
            }
            if hadOpenDestination {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launchFasting)
            } else {
                launchFasting()
            }
            return
        }

        guard fastingStore.activeSession == nil else {
            onQuickActionHandled(request.id)
            showFoodLoggingBlocked = true
            return
        }

        onQuickActionHandled(request.id)
        let launch: @MainActor @Sendable () -> Void = {
            presentFoodDestination {
                switch request.action {
                case .camera: performFoodLogMethod(.camera)
                case .photos: performFoodLogMethod(.photos)
                case .voice:
                    showVoicePopover = true
                case .text:
                    showTextPopover = true
                case .barcode:
                    showBarcodeScanner = true
                case .favorites:
                    savedMealsMode = .favorites
                case .frequent:
                    savedMealsMode = .frequent
                case .recent:
                    savedMealsMode = .recent
                case .manual:
                    showManualPopover = true
                case .fasting:
                    break
                }
            }
        }

        if hadOpenDestination {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launch)
        } else {
            launch()
        }
    }

    @MainActor
    private func presentFoodLogMethodIfPossible() {
        guard let request = foodLogMethodRequest, activeSheet == nil, prepareForLoggingRequest() else { return }

        let hadOpenDestination = showCamera || showBarcodeScanner || showPhotoPicker
            || showVoicePopover || showTextPopover || showManualPopover
            || savedMealsMode != nil || showContextSheet || showMultiPhotoCaptureSheet
            || showCopyFromDaySheet || showCalorieBreakdown || showFastingStart || editingFastingSession != nil

        showCamera = false
        showBarcodeScanner = false
        showPhotoPicker = false
        showVoicePopover = false
        showTextPopover = false
        showManualPopover = false
        savedMealsMode = nil
        showContextSheet = false
        showMultiPhotoCaptureSheet = false
        showCopyFromDaySheet = false
        showNutritionDetail = false
        showCalorieBreakdown = false
        showCustomWaterLog = false
        showError = false
        showFastingStart = false
        editingFastingSession = nil
        selectedDate = DiaryDay.moment()

        guard fastingStore.activeSession == nil else {
            onFoodLogMethodHandled(request.id)
            showFoodLoggingBlocked = true
            return
        }

        onFoodLogMethodHandled(request.id)
        let launch: @MainActor @Sendable () -> Void = {
            presentFoodDestination {
                performFoodLogMethod(request.method)
            }
        }

        if hadOpenDestination {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launch)
        } else {
            launch()
        }
    }

    private func checkAndConsumeSharedImage() {
        guard ShareImportManager.hasSharedImage() else { return }
        guard canBeginFoodLogging() else { return }
        guard let image = ShareImportManager.consumeSharedImage() else { return }

        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        // Force dismiss any currently open sheets to prevent SwiftUI from swallowing the new presentation
        activeSheet = nil

        currentImage = image
        currentImages = [image]
        currentEmoji = nil
        currentFoodSource = .snapFood
        makeWayForImport()

        // A slight delay ensures the view hierarchy is clear before presenting
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
            makeWayForImport()
            pendingContextImage = image
            sharedImageNote = ""
            showContextSheet = true
        }
    }

    /// A shared photo or meal is about to open its own sheet, so a one-time
    /// introduction must not be on screen, or arrive, in its place. Asked twice:
    /// at once, to clear one already showing, and again just before the sheet, in
    /// case this ran before the app was listening on a cold launch.
    private func makeWayForImport() {
        NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
    }

    private func startAnalysis(image: UIImage, mode: CameraMode, description: String? = nil) {
        startAnalysis(images: [image], mode: mode, description: description, progressiveMeal: false)
    }

    private func startAnalysis(
        images: [UIImage],
        mode: CameraMode,
        description: String? = nil,
        progressiveMeal: Bool = false,
        labelBarcode: String? = nil
    ) {
        retryRequest = .analysis(
            images: images,
            mode: mode,
            description: description,
            progressiveMeal: progressiveMeal,
            labelBarcode: labelBarcode
        )

        analysisTask?.cancel()
        // The progress starts before the sheet appears, so the first frame already
        // shows the stage instead of the old text.
        let progress = startAnalysisProgress(kind: .image)
        presentFoodLogLoading(.analyzing)

        analysisTask = Task {
            do {
                switch mode {
                case .snapFood:
                    let result = try await GeminiService.analyzeFood(
                        images: images,
                        progressiveMeal: progressiveMeal,
                        progress: progress.reporter
                    )
                    try Task.checkCancellation()
                    retryRequest = nil
                    finishAnalysisProgress(.complete, runID: progress.runID)
                    presentPhotoAnalysisResult(result, labelBarcode: labelBarcode)

                case .snapFoodWithContext:
                    let result = try await GeminiService.analyzeFood(
                        images: images,
                        description: description,
                        progressiveMeal: progressiveMeal,
                        progress: progress.reporter
                    )
                    try Task.checkCancellation()
                    retryRequest = nil
                    finishAnalysisProgress(.complete, runID: progress.runID)
                    presentPhotoAnalysisResult(result, labelBarcode: labelBarcode)

                }
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                await presentAnalysisError(error, runID: progress.runID)
            }
        }
    }

    /// Starts tracking an analysis and returns the reporter the analysis layer calls
    /// with its stage changes, plus the id of the run. The reporter only publishes what
    /// really happened, and the id lets a late result of an older run be ignored.
    @MainActor
    private func startAnalysisProgress(kind: AnalysisKind) -> (reporter: AnalysisProgressReporter, runID: Int) {
        let tracker = analysisProgressTracker
        tracker.start(kind: kind)
        return (tracker.reporter(), tracker.runID)
    }

    /// Ends the tracked analysis. A result of an older run is ignored, so a late
    /// answer cannot overwrite the progress of the analysis that runs now.
    ///
    /// The duration of a successful meal analysis is recorded here, not in the service:
    /// this is the time the user actually waited, including prompt and image work. Only
    /// runs that finished on the primary attempt are recorded: a fallback run contains
    /// the failed primary's wait, so its total would inflate the backup model's estimate.
    /// The write is local and cannot throw, so it never delays or changes the result.
    /// Barcode lookups and hosted AI (no provider/model) are skipped.
    @MainActor
    private func finishAnalysisProgress(_ outcome: AnalysisOutcome, runID: Int) {
        let previous = analysisProgressTracker.state
        guard let ended = analysisProgressTracker.finish(outcome, runID: runID) else { return }
        guard previous?.outcome == .running,
              ended.canRecordDuration,
              let provider = ended.provider,
              let model = ended.model else { return }
        AnalysisDurationStore().record(
            provider: provider,
            model: model,
            kind: ended.kind,
            durationMillis: ended.elapsedMilliseconds()
        )
    }

    /// Cancel button on the analyzing sheet. Cancels the task (which also cancels the underlying
    /// URLSession request), dismisses the sheet, and drops the retry request so no error alert follows.
    private func cancelAnalysis() {
        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        analysisTask?.cancel()
        analysisTask = nil
        retryRequest = nil
        // The run ends as cancelled. A later error of the cancelled task cannot turn
        // it into a failure, and the next analysis starts a fresh run.
        analysisProgressTracker.cancel()
        if foodLogPhase.isLoading {
            activeSheet = nil
        }
        foodLogPhase = .result
    }

    /// Wait for a popover, full-screen cover, or saved-meals sheet to finish dismissing
    /// before presenting the food-log sheet (Analyzing / Review Food).
    @MainActor
    private func afterLoggingPresentationDismisses(_ action: @escaping () -> Void) {
        loggingHandoffGeneration += 1
        let token = loggingHandoffGeneration
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            guard token == loggingHandoffGeneration else { return }
            action()
        }
    }

    @MainActor
    private func cancelPendingLoggingHandoff() {
        loggingHandoffGeneration += 1
    }

    @MainActor
    private func presentFoodLogLoading(_ phase: FoodLogPhase) {
        currentFoodResult = nil
        currentFoodResultUsesSavedLabel = false
        currentFoodResultIsLoggedPortion = false
        lastFreeScan.scanStarted(usesAI: phase != .lookingUpBarcode)
        foodLogPhase = phase
        switch phase {
        case .analyzing:
            activeSheet = .analyzing
        case .analyzingText:
            activeSheet = .analyzingText
        case .lookingUpBarcode:
            activeSheet = .lookingUpBarcode
        case .result:
            activeSheet = .foodResult
        }
    }

    @MainActor
    private func presentFoodResult(
        _ result: GeminiService.FoodAnalysis,
        usesSavedBarcodeLabel: Bool = false,
        isLoggedPortion: Bool = false
    ) {
        currentFoodResult = result
        currentFoodResultUsesSavedLabel = usesSavedBarcodeLabel
        currentFoodResultIsLoggedPortion = isLoggedPortion
        currentFoodResultIsNewFood = !usesSavedBarcodeLabel
        foodLogPhase = .result
        activeSheet = .foodResult
    }

    /// A label photo taken from the barcode prompt keeps that barcode in the
    /// logged entry, which is what lets the next scan reuse it (#485).
    @MainActor
    private func presentPhotoAnalysisResult(_ result: GeminiService.FoodAnalysis, labelBarcode: String?) {
        var result = result
        if let labelBarcode {
            result.productMetadata = BarcodeLabelMemory.labelMetadata(result.productMetadata, barcode: labelBarcode)
            currentFoodSource = .nutritionLabel
        } else {
            currentFoodSource = .snapFood
        }
        presentFoodResult(result)
    }

    private func startBarcodeLookup(_ barcode: String) {
        let trimmedBarcode = barcode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedBarcode.isEmpty else { return }
        labelScanBarcode.clear()
        retryRequest = .barcode(trimmedBarcode)

        currentImage = nil
        currentImages = []
        currentEmoji = nil
        currentFoodSource = .barcode

        analysisTask?.cancel()
        // A barcode asks a product database, not an AI provider: the progress shows
        // the lookup, never a provider stage.
        let progress = startAnalysisProgress(kind: .barcode)
        presentFoodLogLoading(.lookingUpBarcode)

        analysisTask = Task {
            do {
                // Open Food Facts wins when it has nutrition; otherwise reuse the label
                // the user scanned for this barcode before (#485), then USDA (#533).
                progress.reporter(AnalysisProgressUpdate(stage: .requesting))
                let outcome = try await BarcodeProductLookup.lookup(
                    barcode: trimmedBarcode,
                    savedLabelEntries: foodStore.entries,
                    usdaAPIKey: FoodDataCentralSettings.apiKey,
                    includesProductImage: !hideBarcodePhoto
                )
                try Task.checkCancellation()
                retryRequest = nil
                progress.reporter(AnalysisProgressUpdate(stage: .responding))
                finishAnalysisProgress(.complete, runID: progress.runID)
                switch outcome {
                case .product(let lookup):
                    let result = lookup.analysis
                    currentEmoji = result.emoji
                    if let imageData = lookup.productImageData,
                       let image = UIImage(data: imageData) {
                        currentImage = image
                        currentImages = [image]
                    }
                    presentFoodResult(result)
                case .savedLabel(let savedLabel):
                    currentEmoji = savedLabel.emoji
                    currentFoodSource = .nutritionLabel
                    presentFoodResult(
                        savedLabel.reviewAnalysis,
                        usesSavedBarcodeLabel: true,
                        isLoggedPortion: RecipeServings.isLoggedPortion(options: savedLabel.servingUnitOptions)
                    )
                }
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                finishAnalysisProgress(.failed, runID: progress.runID)
                presentBarcodeLookupError(error, barcode: trimmedBarcode)
            }
        }
    }

    private func startTextAnalysis(_ description: String) {
        labelScanBarcode.clear()
        retryRequest = .text(description)

        analysisTask?.cancel()
        // The progress starts before the sheet appears, so the first frame already
        // shows the stage instead of the old text.
        let progress = startAnalysisProgress(kind: .text)
        presentFoodLogLoading(.analyzingText)

        // The UI test drives the real Log Food presentation without a provider.
        #if DEBUG && targetEnvironment(simulator)
        if SimulatorTestEnvironment.holdsFoodAnalysis { return }
        if let food = HostedPaywallSample.scanWithLastFreeScan() { return presentFoodResult(food) }
        #endif

        analysisTask = Task {
            do {
                let result = try await GeminiService.analyzeTextInput(
                    description: description,
                    progress: progress.reporter
                )
                try Task.checkCancellation()
                currentEmoji = result.emoji
                retryRequest = nil
                finishAnalysisProgress(.complete, runID: progress.runID)
                presentFoodResult(result)
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                await presentAnalysisError(error, runID: progress.runID)
            }
        }
    }

    /// Opens the plans by themselves, once, after the food of the last free scan is logged. Not
    /// on top of something else, and not from another tab.
    private func openPlansAfterLastFreeScan() {
        guard lastFreeScan.screensClosed() else { return }
        // A shortcut waiting for the add-food screens to close goes first.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
            guard !LastFreeScan.isScreenTaken, assistantNavigator.currentScreen == .home,
                  voiceAssistant.presentation == .hidden else { return }
            showHostedPaywall = true
        }
    }

    /// Dismiss the loading sheet first, then present the alert after the sheet
    /// animation finishes. Presenting both in the same turn makes SwiftUI flash
    /// or drop the alert.
    @MainActor
    private func presentAnalysisError(_ error: Error, runID: Int) async {
        var photos = 0
        if case let .analysis(images, _, _, _, _) = retryRequest { photos = images.count }
        let help = await AILimitHelp.current(for: error, photos: photos)
        // Cancelled, or another meal started, while asking the store.
        if Task.isCancelled { return }
        finishAnalysisProgress(.failed, runID: runID)
        limitHelp = help
        foodLogPhase = .result
        activeSheet = nil
        if let quotaError = error as? HostedAIQuotaError {
            switch quotaError {
            case .quotaExceeded:
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                    showHostedQuotaPaywall = true
                }
                return
            case .noActiveSubscription:
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                    showHostedPaywall = true
                }
                return
            case .notHostedMode, .rateLimited:
                break
            }
        }
        errorMessage = GeminiService.analysisErrorMessage(error)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
            showError = true
        }
    }

    /// Back from adding a backup or from the plans: the meal that failed can be sent again.
    private func offerWaitingMeal() {
        guard leftForLimitHelp else { return }
        leftForLimitHelp = false
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
            guard retryRequest != nil, activeSheet == nil, !foodLogPhase.isLoading else { return }
            showWaitingMeal = true
        }
    }

    @MainActor
    private func presentBarcodeLookupError(_ error: Error, barcode: String) {
        let offersScanLabel: Bool
        if let lookupError = error as? OpenFoodFactsService.LookupError {
            switch lookupError {
            case .missingNutrition, .productNotFound:
                offersScanLabel = true
            default:
                offersScanLabel = false
            }
        } else {
            // A refused USDA key only follows an Open Food Facts miss (#533).
            offersScanLabel = error is FoodDataCentralService.LookupError
        }

        let message = (error as? OpenFoodFactsService.LookupError)?.localizedDescription
            ?? (error as? FoodDataCentralService.LookupError)?.localizedDescription
            ?? OpenFoodFactsService.LookupError.invalidResponse.localizedDescription
        errorMessage = message
        // End the loading sheet first, then show only the system popup.
        foodLogPhase = .result
        activeSheet = nil
        BarcodeLookupAlertPresenter.present(
            message: message,
            offersScanLabel: offersScanLabel,
            barcode: barcode
        )
    }

    @MainActor
    private func openCameraForNutritionLabel(barcode: String?) {
        guard canBeginFoodLogging() else { return }
        if !captureImages.isEmpty || !contextDescription.isEmpty || FoodCaptureArchive.hasSnapshot {
            pendingLabelBarcode = barcode
            confirmLabelReplacement = true
            return
        }
        startLabelCapture(barcode: barcode)
    }

    private func startLabelCapture(barcode: String?) {
        draftLabelBarcode = ""
        FoodCaptureArchive.save([])
        labelScanBarcode.arm(barcode)
        cameraMode = .snapFoodWithContext
        isImportingPhotos = false
        captureImages = []
        mealPhotoCaptureState = MealPhotoCaptureState()
        contextDescription = ""
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            showCamera = true
        }
    }

    private func retryLastRequest() {
        guard let retryRequest else { return }
        switch retryRequest {
        case let .analysis(images, mode, description, progressiveMeal, labelBarcode):
            startAnalysis(
                images: images,
                mode: mode,
                description: description,
                progressiveMeal: progressiveMeal,
                labelBarcode: labelBarcode
            )
        case let .text(description):
            startTextAnalysis(description)
        case let .barcode(barcode):
            startBarcodeLookup(barcode)
        }
    }

}

// Configurable + menu helpers (same file as HomeView so private state is accessible).
extension HomeView {
    @ViewBuilder
    var configuredFoodAddMenuContent: some View {
        let config = AddMenuSettings.decode(addMenuConfigData)
        ForEach(config.groups.filter { !$0.methods.isEmpty }) { group in
            Section {
                Menu {
                    ForEach(group.methods) { method in
                        addMenuButton(for: method)
                    }
                } label: {
                    Label(group.name, systemImage: addMenuGroupIcon(for: group))
                }
                .menuOrder(.fixed)
            }
        }
        if !config.flatMethods.isEmpty {
            Section {
                ForEach(config.flatMethods) { method in
                    addMenuButton(for: method)
                }
            }
        }
    }

    @ViewBuilder
    func addMenuButton(for method: FoodLogMethod) -> some View {
        Button {
            presentFoodDestination {
                performFoodLogMethod(method)
            }
        } label: {
            Label(method.title, systemImage: method.systemImageName)
        }
    }

    /// AI Access can change between captures (free scans ending, a new plan, Settings),
    /// so the cap and the note explaining it are read again whenever capture starts, the
    /// camera adds a photo or the plan changes (#801). Picked photos are all kept.
    private func refreshMealPhotoLimit() {
        mealPhotoLimit = AIProviderSettings.mealPhotoCaptureLimit
        mealPhotoLimitIsHosted = AIModeSettings.isHosted
    }

    func performFoodLogMethod(_ method: FoodLogMethod) {
        switch method {
        case .camera, .photos:
            cameraMode = .snapFoodWithContext
            isImportingPhotos = method == .photos
            refreshMealPhotoLimit()
            if captureImages.isEmpty {
                mealPhotoCaptureState = MealPhotoCaptureState()
                captureImages = FoodCaptureArchive.load()
            }
            if !captureImages.isEmpty {
                showMultiPhotoCaptureSheet = true
            } else if isImportingPhotos {
                selectedPhotoItems = []
                showPhotoPicker = true
            } else {
                showCamera = true
            }
        case .barcode:
            showBarcodeScanner = true
        case .voice:
            showVoicePopover = true
        case .text:
            showTextPopover = true
        case .manual:
            showManualPopover = true
        case .siriPhrases:
            showSiriPhrases = true
        case .favorites:
            savedMealsMode = .favorites
        case .frequent:
            savedMealsMode = .frequent
        case .recent:
            savedMealsMode = .recent
        case .copyFromDay:
            showCopyFromDaySheet = true
        }
    }

    private func addMenuGroupIcon(for group: AddMenuGroupConfig) -> String {
        group.methods.first?.systemImageName ?? "folder.fill"
    }
}
