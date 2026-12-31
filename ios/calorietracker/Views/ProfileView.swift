import SwiftUI
import HealthKit
import WidgetKit

private struct SettingsKeyboardDismissalModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .scrollDismissesKeyboard(.interactively)
            .onDisappear {
                dismissKeyboard()
            }
    }

    private func dismissKeyboard() {
        UIApplication.shared.sendAction(
            #selector(UIResponder.resignFirstResponder),
            to: nil,
            from: nil,
            for: nil
        )
    }
}

/// A settings page is compared by what it shows, except the update pages, which follow their parent.
/// Without that, the stack can rebuild a page while it opens one of its links, which gives the link a new
/// destination and makes the stack rebuild the page again, and Settings hangs.
extension ProfileView: Equatable {
    static func == (lhs: ProfileView, rhs: ProfileView) -> Bool {
        lhs.settingsCategory == rhs.settingsCategory && lhs.target == rhs.target
    }
}

struct ProfileView: View {
    @Environment(ProfileStore.self) private var profileStore
    @Environment(ChatStore.self) private var chatStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(COROSConnection.self) private var corosConnection: COROSConnection?
    @Environment(BodyMeasurementStore.self) private var bodyMeasurementStore
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(WeeklyChallengeStore.self) private var weeklyChallengeStore
    @Environment(CloudBackupService.self) private var cloudBackupService
    /// Optional: previews and other hosts of this view do not supply it.
    @Environment(BluetoothScaleManager.self) private var bluetoothScaleManager: BluetoothScaleManager?
    @Environment(WaterHealthSync.self) private var waterHealthSync: WaterHealthSync?
    @Environment(WaterHealthImport.self) private var waterHealthImport: WaterHealthImport?
    private var profile: UserProfile {
        get { profileStore.profile }
        nonmutating set { profileStore.profile = newValue }
    }
    private var profileBinding: Binding<UserProfile> {
        Binding(get: { profileStore.profile }, set: { profileStore.profile = $0 })
    }
    @AppStorage("appearanceMode") private var appearanceMode = "system"
    @AppStorage(AppHaptics.storageKey) private var hapticsEnabled = true
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage("hasCompletedOnboarding") private var hasCompletedOnboarding = true
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @AppStorage(AdaptiveGoalSettings.enabledKey) private var adaptiveGoalsEnabled = true
    @AppStorage(EnergyBurnSettings.enabledKey) private var energyBurnEnabled = false
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    /// Nil until the first meal share asks; the row shows the default meanwhile.
    @AppStorage(MealShareLinkStyle.storageKey) private var mealShareLinkStyle: MealShareLinkStyle?
    @AppStorage(FoodMeasurementSettings.preferGramsByDefaultKey) private var preferGramsByDefault = false
    @AppStorage(MealPhotoSettings.saveToGalleryKey) private var saveMealPhotosToGallery = false
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(WaterQuickAddPresets.key) private var waterQuickAddPresetsRaw = ""
    @AppStorage(WaterHealthSync.enabledKey) private var waterHealthSyncEnabled = false
    @AppStorage(WaterHealthImport.enabledKey) private var waterHealthImportEnabled = false
    @AppStorage(FastingSettings.enabledKey) private var fastingTrackingEnabled = false
    @AppStorage(FastingSettings.defaultGoalMinutesKey) private var fastingDefaultGoalMinutes = FastingSettings.defaultGoalMinutes

    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }

    // App-update state is owned by ContentView (it also drives the one-shot update
    // notification). It's forwarded here so the About section — now the last section
    // of Settings — can show the update row and the manual re-check.
    private let unreadUpdate: String?
    @AppStorage("readStoreUpdateVersion") private var readStoreUpdateVersion = ""
    @Binding private var updateState: AppUpdateState
    private let refreshUpdateState: () async -> Void
    @State private var instructionsDictation = NoteDictation()
    private let settingsCategory: ProfileSettingsCategory?
    private let target: SettingsTarget

    init(
        updateState: Binding<AppUpdateState>,
        unreadUpdate: String? = nil,
        refreshUpdateState: @escaping () async -> Void,
        settingsCategory: ProfileSettingsCategory? = nil,
        target: SettingsTarget = .top
    ) {
        self.unreadUpdate = unreadUpdate
        self._updateState = updateState
        self.refreshUpdateState = refreshUpdateState
        self.settingsCategory = settingsCategory
        self.target = target
    }

    enum ActiveSheet: String, Identifiable {
        case editBirthday, editHeight, editWeight, editBodyFat, editGoalBodyFat, editGoalWeight, editCalories, editProtein, editCarbs, editFat
        var id: String { rawValue }
    }
    @State private var activeSheet: ActiveSheet?
    @State private var settingsPath: [ProfileSettingsCategory] = []
    @State private var searchTarget: SettingsTarget = .top
    @State private var assistantNavigator = VoiceAssistantNavigator.shared
    @State private var showExportDiary = false
    @State private var showImportDiary = false
    @State private var showDeleteConfirmation = false
    @State private var showClearFoodLogConfirmation = false
    @State private var showDeleteFoodRange = false
    @State private var showCalculationMethods = false
    @State private var showWaterGoalPicker = false
    @State private var showFastingGoalPicker = false
    @State private var showAutoMacroEditAlert = false
    @State private var showMaxPinnedAlert = false
    @State private var showInvalidGoalWeightAlert = false
    @State private var showWaterHealthDenied = false
    @State private var energyBurnToggleReverting = false
    @State private var isRecalculatingGoals = false
    @State private var isApplyingAdaptiveGoals = false
    @State private var showAdaptiveGoalAlert = false
    @State private var adaptiveGoalAlertTitle = ""
    @State private var adaptiveGoalAlertMessage = ""
    @State private var invalidGoalWeightMessage = ""

    private var heightMetric: Bool { heightUnitRaw == "cm" }
    private var weightMetric: Bool { weightUnitRaw == "kg" }

    // Height formatting
    private var heightDisplay: String {
        if heightMetric {
            return "\(Int(profile.heightCm)) cm"
        }
        // Round to the nearest inch — truncating shows 5'6" for a 170 cm / 5'7" pick.
        let totalInches = Int((profile.heightCm / 2.54).rounded())
        let feet = totalInches / 12
        let inches = totalInches % 12
        return "\(feet)'\(inches)\""
    }

    // Weight formatting
    private var weightDisplay: String {
        if weightMetric {
            return String(format: "%.1f kg", profile.weightKg)
        }
        return String(format: "%.1f lbs", profile.weightKg * 2.20462)
    }

    // Birthday formatting
    private var birthdayDisplay: String {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        return String(localized: "\(formatter.string(from: profile.birthday)) (age \(profile.age))")
    }

    // Goal weight display
    private var goalWeightDisplay: String {
        guard let gw = profile.goalWeightKg else { return String(localized: "Not set") }
        if weightMetric {
            return String(format: "%.1f kg", gw)
        }
        return String(format: "%.1f lbs", gw * 2.20462)
    }

    /// Glanceable value for the Body Measurements row — the latest waist, or "Not set".
    private var bodyMeasurementsRowValue: String {
        guard let latest = bodyMeasurementStore.latestEntry else { return String(localized: "Not set") }
        if let waist = latest.waistCm {
            let value = String(format: "%.0f", heightMetric ? waist : waist / 2.54)
            return heightMetric
                ? String(localized: "Waist \(value) cm", table: "BodyMeasurements")
                : String(localized: "Waist \(value) in", table: "BodyMeasurements")
        }
        return String(localized: "Logged")
    }

    // Weekly change display
    private func weeklyChangeDisplay(_ kilograms: Double) -> String {
        let value = WeightDisplayFormatter.weeklyChangeValue(kilograms: kilograms, useMetric: weightMetric)
        return weightMetric
            ? String(localized: "\(value) kg/wk", comment: "Weight change per week, short.")
            : String(localized: "\(value) lbs/wk", comment: "Weight change per week, short.")
    }

    private func weeklyChangeLabel(_ kilograms: Double) -> String {
        let change = weeklyChangeDisplay(kilograms)
        return switch kilograms {
        case 0.25: String(localized: "Slow (\(change))")
        case 0.5: String(localized: "Moderate (\(change))")
        case 1.0: String(localized: "Fast (\(change))")
        default: change
        }
    }

    var body: some View {
        Group {
            if let settingsCategory {
                ScrollViewReader { reader in
                    settingsList
                        .task(id: target) {
                            if target != .top { reader.scrollTo(target, anchor: target.anchor) }
                        }
                }
                    .readableWidth()
                    .background(AppColors.appBackground)
                    .navigationTitle(Text(settingsCategory.title))
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar(.visible, for: .navigationBar)
            } else {
                NavigationStack(path: $settingsPath) {
                    SettingsHub(hasUpdate: unreadUpdate != nil) { category, target in
                        searchTarget = target
                        settingsPath = [category]
                    }
                        .readableWidth()
                        .background(AppColors.appBackground)
                        .navigationDestination(for: ProfileSettingsCategory.self) { category in
                            if settingsPath.first == .voiceAssistant && category == .aiProviders {
                                destination(category, target: .keys)
                            } else {
                                destination(category, target: settingsPath.first == category ? searchTarget : .top)
                            }
                        }
                }
                .onChange(of: assistantNavigator.settingsRequest?.id) { _, _ in
                    applyAssistantSettingsRequest()
                }
                .onChange(of: settingsPath) { _, path in
                    if path.isEmpty { searchTarget = .top }
                    assistantNavigator.settingsSection = path.last
                }
                .onAppear {
                    applyAssistantSettingsRequest()
                }
            }
        }
    }

    /// The voice assistant opens a Settings section (or the Settings list).
    private func applyAssistantSettingsRequest() {
        guard let request = assistantNavigator.takeSettingsRequest() else { return }
        searchTarget = assistantNavigator.settingsTarget
        settingsPath = request.map { [$0] } ?? []
    }

    @ViewBuilder
    private func destination(_ category: ProfileSettingsCategory, target: SettingsTarget) -> some View {
        switch target {
        case .products: ProductInfoSettingsView()
        case .quickActions: QuickActionsSettingsView()
        case .addMenu: AddMenuSettingsView()
        case .tabBar: TabBarSettingsView()
        case .nutrients: OptionalNutrientGoalsSettingsView(profile: profile)
        case .measurements: BodyMeasurementsDetailView(gender: profile.gender, heightCm: profile.heightCm)
        case .mascot: VoiceMascotSettingsView()
        case .allergens: allergenSettings
        case .meals: MealTimeSettingsView()
        default:
            if category == .aiAccess {
                HostedAISettingsView().readableWidth().background(AppColors.appBackground)
            } else if category == .voiceAssistant {
                VoiceAssistantSettingsView(target: target).readableWidth().background(AppColors.appBackground)
            } else if category == .computerLink {
                ComputerLinkSettingsView().readableWidth().background(AppColors.appBackground)
            } else if category == .chatGPTLink {
                ChatGPTLinkSettingsView().readableWidth().background(AppColors.appBackground)
            } else {
                let page = ProfileView(updateState: $updateState, unreadUpdate: unreadUpdate,
                                       refreshUpdateState: refreshUpdateState, settingsCategory: category, target: target)
                if category.aboutCategory == nil {
                    page.equatable()
                } else {
                    page
                }
            }
        }
    }

    private var allergenSettings: some View {
        AllergenSensitivitiesDetailView(current: profile.configuredAllergenSensitivities) { values in
            profile.allergenSensitivities = values
            saveProfile()
        }
    }

    private var settingsList: some View {
            List {
                // Section 1: Personal Info
                if settingsCategory == .personalInfo {
                Section {
                    SettingsMenuRow(
                        title: String(localized: "Sex"), systemImage: profile.gender.icon, selection: profileBinding.gender,
                        options: profile.gender == .other ? Gender.allCases : Gender.choices, label: \.displayName
                    )
                    .onChange(of: profile.gender) { _, _ in saveProfile() }

                    ProfileInfoRow(icon: "birthday.cake", label: "Birthday", value: birthdayDisplay) {
                        activeSheet = .editBirthday
                    }

                    ProfileInfoRow(icon: "ruler", label: "Height", value: heightDisplay) {
                        activeSheet = .editHeight
                    }

                    ProfileInfoRow(icon: "scalemass", label: "Weight", value: weightDisplay, color: AppColors.body) {
                        activeSheet = .editWeight
                    }

                    ProfileInfoRow(
                        icon: "percent",
                        label: "Body Fat",
                        value: profile.bodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set"),
                        color: AppColors.body,
                        help: .bodyFat
                    ) {
                        activeSheet = .editBodyFat
                    }

                    // Only surface the goal row to users who have a current
                    // body-fat value — feature was scoped to "skippable, no
                    // math impact, only visible if the user opted in to the
                    // body-fat track in onboarding (or set one later here)."
                    if profile.bodyFatPercentage != nil {
                        ProfileInfoRow(
                            icon: "target",
                            label: "Goal Body Fat",
                            value: profile.goalBodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set"),
                            color: AppColors.body,
                            help: .goalBodyFat
                        ) {
                            activeSheet = .editGoalBodyFat
                        }
                    }

                }
                .listRowBackground(AppColors.appCard)
                Section {
                    // Optional tape-measure circumferences. Extra signal for the AI goal calc +
                    // Coach (waist-to-hip, waist-to-height, Navy body-fat %, frame). Never edits BMR.
                    NavigationLink {
                        BodyMeasurementsDetailView(gender: profile.gender, heightCm: profile.heightCm)
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Body Measurements"), systemImage: "ruler", color: AppColors.body,
                            value: bodyMeasurementsRowValue
                        )
                    }
                    let allergenSummary = profile.configuredAllergenSensitivities.joined(separator: ", ")
                    NavigationLink {
                        allergenSettings
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Allergen sensitivities"), systemImage: "exclamationmark.triangle", color: AppColors.warning,
                            value: allergenSummary.isEmpty ? String(localized: "Not set") : allergenSummary
                        )
                    }
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 2: Goal plan and automation. Daily nutrition targets live in a
                // separate card below so this section stays easy to scan.
                if settingsCategory == .goalsNutrition {
                Section {
                    SettingsMenuRow(
                        title: String(localized: "Weight Goal"), systemImage: profile.goal.icon,
                        selection: profileBinding.goal, options: WeightGoal.allCases, label: \.displayName
                    )
                    .onChange(of: profile.goal) { _, newValue in
                        if newValue == .maintain {
                            profile.weeklyChangeKg = nil
                            profile.goalWeightKg = nil
                        } else {
                            if profile.weeklyChangeKg == nil {
                                profile.weeklyChangeKg = 0.5
                            }
                            // Clear goal weight if it no longer matches the new direction
                            // (e.g., switching from Lose to Gain with an old target below current weight).
                            if let gw = profile.goalWeightKg {
                                let losingPastTarget = newValue == WeightGoal.lose && gw >= profile.weightKg
                                let gainingPastTarget = newValue == WeightGoal.gain && gw <= profile.weightKg
                                if losingPastTarget || gainingPastTarget {
                                    profile.goalWeightKg = nil
                                }
                            }
                        }
                        saveProfile()
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        SettingsMenuRow(
                            title: String(localized: "Activity Level"), systemImage: profile.activityLevel.icon,
                            color: AppColors.energyBurn, selection: profileBinding.activityLevel,
                            options: ActivityLevel.allCases, label: { $0.displayName }, help: .activityLevel
                        )

                        VStack(alignment: .leading, spacing: 2) {
                            Text(profile.activityLevel.subtitle)
                            Text("Count all your exercise, not just steps.")
                        }
                        .settingsDetail()
                    }
                    .onChange(of: profile.activityLevel) { _, _ in saveProfile() }

                    SettingsHelpRow(
                        String(localized: "I work out outside Fud AI"), systemImage: "figure.pool.swim", color: AppColors.energyBurn, help: .trainsOutsideApp
                    ) { title in
                        Toggle(title, isOn: Binding(
                            get: { profile.trainsOutsideApp },
                            set: { profileStore.setTrainsOutsideApp($0) }
                        ))
                        .tint(AppColors.calorie)
                        .accessibilityIdentifier("settings.trainsOutsideApp")
                    }

                    if profile.goal != .maintain {
                        SettingsMenuRow(
                            title: String(localized: "Weekly Change"), systemImage: "gauge.with.dots.needle.33percent", color: AppColors.body,
                            selection: Binding(
                                get: { profile.weeklyChangeKg ?? 0.5 },
                                set: { profile.weeklyChangeKg = $0; saveProfile() }
                            ),
                            options: [0.25, 0.5, 1.0], label: { weeklyChangeLabel($0) }, shortLabel: { weeklyChangeDisplay($0) }, help: .weeklyChange
                        )

                        ProfileInfoRow(
                            icon: "flag.checkered",
                            label: "Goal Weight",
                            value: goalWeightDisplay,
                            color: AppColors.body,
                            help: .goalWeight
                        ) {
                            activeSheet = .editGoalWeight
                        }
                    }

                    SettingsHelpRow(
                        String(localized: "Adaptive Goals"), systemImage: "chart.line.uptrend.xyaxis", help: .adaptiveGoals
                    ) { title in
                        if isApplyingAdaptiveGoals {
                            ProgressView()
                        }
                        Toggle(title, isOn: $adaptiveGoalsEnabled)
                            .tint(AppColors.calorie)
                            .disabled(isRecalculatingGoals)
                            .onChange(of: adaptiveGoalsEnabled) { oldValue, enabled in
                                handleAdaptiveGoalsToggle(enabled, wasEnabled: oldValue)
                            }
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        SettingsHelpRow(String(localized: "Energy Burn"), systemImage: "flame", color: AppColors.energyBurn, help: .energyBurn) { title in
                            Toggle(title, isOn: $energyBurnEnabled)
                                .tint(AppColors.calorie)
                                .disabled(isRecalculatingGoals)
                                .onChange(of: energyBurnEnabled) { _, enabled in
                                    handleEnergyBurnToggle(enabled)
                                }
                        }
                        if !healthKitEnabled {
                            Text("Needs Apple Health")
                                .settingsDetail()
                        }
                    }
                    .id(SettingsTarget.energyBurn)

                    WorkoutCaloriesRow()

                    HomeDeficitRow()
                        .id(SettingsTarget.homeDeficit)
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    CalorieRangeSettings()
                        .id(SettingsTarget.targets)
                    lockableGoalRow(
                        icon: "flame",
                        label: "Calories",
                        valueText: energyUnit.format(kcal: profile.effectiveCalories),
                        macro: nil,
                        sheet: .editCalories
                    )

                    MaintenanceEstimateRow(profile: profile)

                    lockableGoalRow(icon: "p.circle", color: AppColors.nutrient(.protein), label: "Protein", valueText: "\(profile.effectiveProtein)g", macro: .protein, sheet: .editProtein)
                    lockableGoalRow(icon: "c.circle", color: AppColors.nutrient(.carbs), label: "Carbs", valueText: "\(profile.effectiveCarbs)g", macro: .carbs, sheet: .editCarbs)
                    lockableGoalRow(icon: "f.circle", color: AppColors.nutrient(.fat), label: "Fat", valueText: "\(profile.effectiveFat)g", macro: .fat, sheet: .editFat)

                    NavigationLink {
                        OptionalNutrientGoalsSettingsView(profile: profile)
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Other Nutrients"), systemImage: "list.bullet.clipboard",
                            value: String(localized: "Sugar, Fiber, Sodium")
                        )
                    }

                    Button {
                        recalculateGoalsNow()
                    } label: {
                        Label {
                            HStack {
                                Text("Recalculate Goals")
                                Spacer()
                                if isRecalculatingGoals {
                                    ProgressView()
                                } else if goalsNeedRecalc {
                                    // Soft nudge: a goal input changed since the last recalc. A CTA
                                    // on the row's right edge, not a wrapped line below it.
                                    Text("Tap to update")
                                        .font(.footnote.weight(.semibold))
                                        .foregroundStyle(AppColors.calorie)
                                }
                            }
                        } icon: {
                            Image(systemName: "arrow.clockwise")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                    .disabled(isRecalculatingGoals)

                    if isRecalculatingGoals {
                        WaitingFactCard()
                    }

                    Button {
                        showCalculationMethods = true
                    } label: {
                        SettingsLabel("Calculation Methods", systemImage: "book")
                    }
                    .tint(.primary)
                } header: {
                    SettingsHelpHeader(title: String(localized: "Daily Targets"), help: .dailyTargets)
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 3: Display and input preferences. Tracking features are grouped
                // separately below so the card does not read as one long control wall.
                if settingsCategory == .appPreferences {
                Section {
                    HomeShortcutVisibilitySettings()
                    SettingsHelpRow(String(localized: "Haptics", table: "Haptics"), systemImage: "waveform", help: .haptics) { title in
                        Toggle(title, isOn: $hapticsEnabled)
                            .tint(AppColors.calorie)
                            .accessibilityIdentifier("settings.haptics")
                    }
                    FudCameraSettingsRows()
                    SettingsMenuRow(
                        title: String(localized: "Appearance"), systemImage: "circle.lefthalf.filled",
                        selection: $appearanceMode, options: ["system", "light", "dark", "darkGray"]
                    ) { mode in
                        switch mode {
                        case "light": String(localized: "Light")
                        case "dark": String(localized: "Dark")
                        case "darkGray": String(localized: "Dark gray")
                        default: String(localized: "System")
                        }
                    }

                    SettingsMenuRow(
                        title: String(localized: "Theme Color"), systemImage: "paintpalette.fill",
                        selection: Binding(
                            get: { AppThemeColor.color(for: appThemeColorRaw) }, set: { appThemeColorRaw = $0.rawValue }
                        ),
                        options: AppThemeColor.allCases, label: { $0.displayName }, image: { $0.menuSwatchImage }
                    )

                    NutrientColorsRow()
                        .id(SettingsTarget.nutrientColors)
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    SettingsHelpRow(String(localized: "Default to Grams"), systemImage: "scalemass", help: .defaultGrams) { title in
                        Toggle(title, isOn: $preferGramsByDefault)
                            .tint(AppColors.calorie)
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            SettingsLabel("Save to Photos", systemImage: "square.and.arrow.down")
                            Spacer()
                            Toggle("Save to Photos", isOn: $saveMealPhotosToGallery)
                                .labelsHidden()
                                .tint(AppColors.calorie)
                        }
                        Text("Also save meal photos to your gallery when logging")
                            .settingsDetail()
                    }

                    AutomaticFoodEmojiRow()
                }
                .listRowBackground(AppColors.appCard)
                .id(SettingsTarget.logging)
                Section {
                    SettingsMenuRow(
                        title: String(localized: "Week Starts On"), systemImage: "calendar", selection: $weekStartsOnMonday,
                        options: [false, true],
                        label: { $0 ? String(localized: "Monday") : String(localized: "Sunday") }, help: .weekStart
                    )

                    SettingsMenuRow(
                        title: String(localized: "Energy Unit"), systemImage: "flame", selection: $energyUnit,
                        options: EnergyUnit.allCases, label: { $0.title }, help: .energyUnit, identifier: "settings.energyUnit"
                    )
                    .onChange(of: energyUnit) { _, _ in
                        // Widgets, the Watch and the scheduled daily summary render
                        // calorie text ahead of time, so refresh them in the new unit.
                        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                        if UserDefaults.standard.bool(forKey: "notificationsEnabled") {
                            notificationManager.rescheduleDataDependentNotifications(
                                foodStore: foodStore, weightStore: weightStore, bodyFatStore: bodyFatStore, profile: profile
                            )
                        }
                    }

                    HealthInsightsSettingsRows()

                    VStack(alignment: .leading, spacing: 4) {
                        SettingsMenuRow(
                            title: String(localized: "Share Links"), systemImage: "link",
                            selection: Binding(
                                get: { mealShareLinkStyle ?? .defaultStyle },
                                set: { mealShareLinkStyle = $0 }
                            ),
                            options: MealShareLinkStyle.allCases, label: { $0.title }, identifier: "settings.mealShareLinkStyle"
                        )
                        Text((mealShareLinkStyle ?? .defaultStyle).detail)
                            .settingsDetail()
                    }

                }
                .listRowBackground(AppColors.appCard)
                .id(SettingsTarget.units)
                Section("Customize") {
                    NavigationLink {
                        QuickActionsSettingsView()
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Quick Actions"), systemImage: "bolt.fill",
                            value: String(localized: "Customize")
                        )
                    }

                    NavigationLink {
                        AddMenuSettingsView()
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "+ Menu"), systemImage: "plus.circle.fill",
                            value: String(localized: "Customize")
                        )
                    }

                    NavigationLink {
                        ProductInfoSettingsView()
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Product Information"), systemImage: "barcode",
                            value: String(localized: "Customize")
                        )
                    }

                    NavigationLink {
                        TabBarSettingsView()
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Tab Bar"), systemImage: "dock.rectangle",
                            value: String(localized: "Customize")
                        )
                    }
                    .accessibilityIdentifier("settings.tabBar")

                }
                .listRowBackground(AppColors.appCard)
                }

                // Tracking first, then the notification sections, so one page holds the
                // features and the reminders that depend on them (#432).
                if settingsCategory == .trackingNotifications {
                Section {
                    if WrappedSeason.isInSeason(.now, calendar: .current) {
                        WrappedSettingsToggle()
                    }
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    NavigationLink {
                        MealTimeSettingsView()
                    } label: {
                        SettingsValueRow(
                            title: String(localized: "Meal Times"), systemImage: "clock", color: AppColors.food,
                            value: String(localized: "Customize")
                        )
                    }
                    DayStartRow()
                } footer: {
                    Text("Food and water you log before this time count for the day before.", comment: "Settings: explains Day Starts At, which moves the start of the diary's day from midnight to a later time, for people who are up at night.")
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    SettingsHelpRow(String(localized: "Water Tracking"), systemImage: "drop.fill", color: AppColors.water, help: .waterTracking) { title in
                        Toggle(title, isOn: $waterTrackingEnabled)
                            .accessibilityIdentifier("settings.water.enabled")
                            .tint(AppColors.calorie)
                            .onChange(of: waterTrackingEnabled) { _, isEnabled in
                                if !isEnabled {
                                    notificationManager.scheduleWaterReminder(enabled: false, hour: 14, minute: 0)
                                    UserDefaults.standard.set(false, forKey: WaterSettings.reminderEnabledKey)
                                    // Taps still waiting from the widget's + button are dropped
                                    // with the feature, not saved when it is switched back on.
                                    WidgetWaterQuickAdd.removeAll()
                                }
                                WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                            }
                    }

                    if waterTrackingEnabled {
                        Button {
                            showWaterGoalPicker = true
                        } label: {
                            SettingsValueRow(
                                title: String(localized: "Daily Water Goal"), systemImage: "target", color: AppColors.water,
                                value: waterUnit.formatted(milliliters: waterDailyGoal), showsChevron: true
                            )
                        }
                        .buttonStyle(.plain)

                        SettingsMenuRow(
                            title: String(localized: "Water Unit"), systemImage: "ruler", color: AppColors.water,
                            selection: Binding(get: { waterUnit }, set: { waterUnitRaw = $0.rawValue }),
                            options: WaterUnit.allCases, label: { "\($0.title) (\($0.symbol))" }
                        )
                        .onChange(of: waterUnitRaw) { _, _ in
                            WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                        }

                        NavigationLink {
                            WaterQuickAddSettingsView(unit: waterUnit)
                        } label: {
                            SettingsValueRow(
                                title: String(localized: "Quick Add Amounts"), systemImage: "drop.circle", color: AppColors.water,
                                value: WaterQuickAddPresets.summary(WaterQuickAddPresets.decode(waterQuickAddPresetsRaw), unit: waterUnit)
                            )
                        }
                        .accessibilityIdentifier("settings.water.quickAdd")
                    }
                }
                .listRowBackground(AppColors.appCard)
                .id(SettingsTarget.water)
                Section {
                    SettingsHelpRow(String(localized: "Fasting Tracking"), systemImage: "timer", color: AppColors.fasting, help: .fastingTracking) { title in
                        Toggle(title, isOn: $fastingTrackingEnabled)
                            .tint(AppColors.calorie)
                            .onChange(of: fastingTrackingEnabled) { _, isEnabled in
                                if !isEnabled {
                                    // Disabling tracking must never discard an in-progress
                                    // session. Complete it now so it remains in history and
                                    // no longer blocks food logging while tracking is off.
                                    _ = fastingStore.endActive()
                                    notificationManager.cancelFastingGoal()
                                }
                            }
                    }

                    if fastingTrackingEnabled {
                        Button {
                            showFastingGoalPicker = true
                        } label: {
                            SettingsValueRow(
                                title: String(localized: "Default Fasting Goal"), systemImage: "target", color: AppColors.fasting,
                                value: FastingDurationFormatter.goal(minutes: fastingDefaultGoalMinutes), showsChevron: true
                            )
                        }
                        .buttonStyle(.plain)
                    }

                }
                .listRowBackground(AppColors.appCard)

                .id(SettingsTarget.fasting)
                NotificationSettingsSections()
                    .id(SettingsTarget.notifications)
                }

                if settingsCategory == .aiProviders {
                    AIProviderSettingsSections(target: target, dictation: instructionsDictation)
                }

                if settingsCategory == .speechToText {
                    SpeechProviderSettingsSection()
                }

                if settingsCategory == .workout {
                WorkoutLoggingSettingsSection()
                }

                // Section 5: Health integration. Destructive and transfer actions are kept
                // in their own card below so they cannot be mistaken for sync preferences.
                if settingsCategory == .healthData {
                Section {
                    // Apple Health
                    HStack {
                        Label {
                            Text("Apple Health")
                        } icon: {
                            Image(systemName: "heart.fill")
                                .foregroundStyle(AppColors.body)
                        }
                        Spacer()
                        Toggle("", isOn: $healthKitEnabled)
                            .labelsHidden()
                            .onChange(of: healthKitEnabled) { _, enabled in
                                handleHealthKitToggle(enabled)
                            }
                    }

                } footer: {
                    Text("Reads weight, nutrition, energy, and workouts from Apple Health. Apple Watch and iPhone workouts appear read-only in Workouts and Progress. Fud AI’s calculated diary burns are written separately and excluded from Energy Burn goals.")
                }
                .listRowBackground(AppColors.appCard)

                if healthKitEnabled && waterTrackingEnabled {
                    Section {
                        Toggle(isOn: $waterHealthSyncEnabled) {
                            Label {
                                Text("Write Water to Apple Health")
                            } icon: {
                                Image(systemName: "drop.fill")
                                    .foregroundStyle(AppColors.water)
                            }
                        }
                        .onChange(of: waterHealthSyncEnabled) { _, enabled in
                            handleWaterHealthSyncToggle(enabled)
                        }
                    } footer: {
                        Text("Writes new or changed Fud AI water logs, including changes from diary imports, and removes a log's water from Apple Health when you delete it here. Turning this off does not remove water already in Apple Health.")
                    }
                    .listRowBackground(AppColors.appCard)

                    Section {
                        Toggle(isOn: $waterHealthImportEnabled) {
                            Label {
                                Text("Count Water from Other Apps")
                            } icon: {
                                Image(systemName: "arrow.down.heart.fill")
                                    .foregroundStyle(AppColors.water)
                            }
                        }
                        .accessibilityIdentifier("settings.water.otherApps")
                        .onChange(of: waterHealthImportEnabled) { _, enabled in
                            handleWaterHealthImportToggle(enabled)
                        }
                    } footer: {
                        Text("Adds water that other apps save to Apple Health, from the day you turn this on. Turning it off keeps the water already here. If nothing shows up, allow Water for Fud AI in the Health app.")
                    }
                    .listRowBackground(AppColors.appCard)
                }

                COROSSettingsSection()
                    .id(SettingsTarget.coros)

                BluetoothScaleSettingsSection()
                    .id(SettingsTarget.scale)
                }

                if settingsCategory == .dataManagement, WeightStudy.isShown {
                    WeightStudySettingsSection(profile: profile)
                }
                if settingsCategory == .dataManagement {
                CloudBackupSettingsSection()

                Section {
                    // No button style on these rows: the list then reacts to a tap anywhere on them, not only on the name.
                    HStack(spacing: 8) {
                        Button {
                            showExportDiary = true
                        } label: {
                            Label {
                                Text("Export Food Diary")
                                    .foregroundStyle(Color.primary)
                            } icon: {
                                Image(systemName: "square.and.arrow.up")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        SettingsHelpButton(title: String(localized: "Export Food Diary"), help: .exportDiary)
                    }

                    HStack(spacing: 8) {
                        Button {
                            showImportDiary = true
                        } label: {
                            Label {
                                Text("Import Food Diary")
                                    .foregroundStyle(Color.primary)
                            } icon: {
                                Image(systemName: "square.and.arrow.down")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        SettingsHelpButton(title: String(localized: "Import Food Diary"), help: .importDiary)
                    }

                }
                .listRowBackground(AppColors.appCard)
                .id(SettingsTarget.transfer)
                Section {
                    Button(role: .destructive) {
                        showDeleteFoodRange = true
                    } label: {
                        Label("Delete Food by Date", systemImage: "calendar.badge.minus")
                    }

                    // Clear Food Log
                    Button(role: .destructive) {
                        showClearFoodLogConfirmation = true
                    } label: {
                        Label("Clear Food Log", systemImage: "fork.knife")
                    }

                    // Delete All Data — always visible
                    Button(role: .destructive) {
                        showDeleteConfirmation = true
                    } label: {
                        Label("Delete All Data", systemImage: "trash")
                    }
                }
                .listRowBackground(AppColors.appCard)

                .id(SettingsTarget.deletion)
                StorageSettingsSection()
                    .id(SettingsTarget.storage)
                }

                if let aboutCategory = settingsCategory?.aboutCategory {
                    if aboutCategory == .appUpdates {
                        AboutAppHeaderSection()
                            .onChange(of: unreadUpdate, initial: true) { _, version in
                                if let version { readStoreUpdateVersion = version }
                            }
                    }

                    if aboutCategory == .support {
                        TipJarSettingsSection()
                    }

                    AboutSettingsSections(
                        category: aboutCategory,
                        updateState: $updateState,
                        refreshUpdateState: refreshUpdateState
                    )
                }
            }
            .settingsList()
            .onDisappear { instructionsDictation.discard() }
            .modifier(SettingsKeyboardDismissalModifier())
            .sheet(isPresented: $showExportDiary) {
                ExportDiaryView()
            }
            .sheet(isPresented: $showImportDiary) {
                ImportDiaryView()
            }
            .sheet(isPresented: $showDeleteFoodRange) {
                DeleteFoodRangeView()
            }
            .sheet(item: $activeSheet) { sheet in
                switch sheet {
                case .editBirthday:
                    WheelSheet(title: String(localized: "Birthday")) {
                        saveProfile()
                    } wheel: {
                        DatePicker(
                            "Birthday",
                            selection: profileBinding.birthday,
                            in: ...Date.now,
                            displayedComponents: .date
                        )
                        .datePickerStyle(.wheel)
                        .labelsHidden()
                    }
                    .presentationDetents([.medium])

                case .editHeight:
                    HeightPickerSheet(
                        currentHeightCm: profile.heightCm
                    ) { newHeight in
                        profile.heightCm = newHeight
                        saveProfile()
                    }

                case .editWeight:
                    WeightPickerSheet(
                        currentWeightKg: profile.weightKg
                    ) { newWeight in
                        profile.weightKg = newWeight
                        // Invalidate goal weight if the new current weight makes the direction impossible.
                        if let gw = profile.goalWeightKg {
                            let mismatch = (profile.goal == .lose && gw >= newWeight)
                                        || (profile.goal == .gain && gw <= newWeight)
                            if mismatch { profile.goalWeightKg = nil }
                        }
                        saveProfile()
                        weightStore.addEntry(WeightEntry(weightKg: newWeight))
                    }

                case .editBodyFat:
                    BodyFatPickerSheet(
                        currentPercentage: profile.bodyFatPercentage
                    ) { newValue in
                        profile.bodyFatPercentage = newValue
                        // Goal body fat only makes sense alongside a current
                        // value — clear it whenever the current is cleared so
                        // a stale goal doesn't linger on a user who's opted out.
                        if newValue == nil { profile.goalBodyFatPercentage = nil }
                        saveProfile()
                    }

                case .editGoalBodyFat:
                    // Goal body fat is purely cosmetic — does NOT participate
                    // in BMR / TDEE / macro math, so editing it just saves.
                    GoalBodyFatPickerSheet(
                        currentGoal: profile.goalBodyFatPercentage,
                        currentBodyFat: profile.bodyFatPercentage
                    ) { newValue in
                        profile.goalBodyFatPercentage = newValue
                        saveProfile()
                    }

                case .editGoalWeight:
                    WeightPickerSheet(
                        title: LocalizedDisplayText.text("Goal Weight"),
                        currentWeightKg: profile.goalWeightKg ?? profile.weightKg
                    ) { newGoalWeight in
                        // Validate against current goal direction.
                        let invalid = (profile.goal == .lose && newGoalWeight >= profile.weightKg)
                                   || (profile.goal == .gain && newGoalWeight <= profile.weightKg)
                        if invalid {
                            invalidGoalWeightMessage = profile.goal == .lose
                                ? String(localized: "A Lose goal needs a target below your current weight.")
                                : String(localized: "A Gain goal needs a target above your current weight.")
                            showInvalidGoalWeightAlert = true
                            return
                        }
                        profile.goalWeightKg = newGoalWeight
                        saveProfile()
                    }

                case .editCalories:
                    NutritionPickerSheet(
                        label: "Calories", unit: energyUnit.symbol,
                        currentValue: energyUnit.displayValue(kcal: profile.effectiveCalories),
                        range: energyUnit.goalPickerRange, step: energyUnit.goalPickerStep,
                        onSave: { setCalories(to: energyUnit.goalKcal(fromPicked: $0, currentKcal: profile.effectiveCalories)) },
                        onResetToAuto: profile.isCaloriesLocked ? { resetCaloriesLock() } : nil
                    )

                case .editProtein:
                    NutritionPickerSheet(
                        label: "Protein", unit: "g",
                        currentValue: profile.effectiveProtein,
                        range: 10...500, step: 5,
                        onSave: { setMacro(.protein, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.protein) ? { resetMacroLock(.protein) } : nil
                    )

                case .editCarbs:
                    NutritionPickerSheet(
                        label: "Carbs", unit: "g",
                        currentValue: profile.effectiveCarbs,
                        range: 0...800, step: 5,
                        onSave: { setMacro(.carbs, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.carbs) ? { resetMacroLock(.carbs) } : nil
                    )

                case .editFat:
                    NutritionPickerSheet(
                        label: "Fat", unit: "g",
                        currentValue: profile.effectiveFat,
                        range: 10...300, step: 5,
                        onSave: { setMacro(.fat, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.fat) ? { resetMacroLock(.fat) } : nil
                    )

                }
            }
            .alert("Clear Food Log", isPresented: $showClearFoodLogConfirmation) {
                Button("Cancel", role: .cancel) { }
                Button("Clear All Logs", role: .destructive) {
                    foodStore.replaceAllEntries([])
                }
            } message: {
                Text("This will permanently delete all your logged food entries. Your profile, weight entries, favorites, and workout history will be kept. This action cannot be undone.")
            }
            .alert("Apple Health", isPresented: $showWaterHealthDenied) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Fud AI can't write water to Apple Health. Allow Water for Fud AI in the Health app, then try again.")
            }
            .alert(adaptiveGoalAlertTitle, isPresented: $showAdaptiveGoalAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text(adaptiveGoalAlertMessage)
            }
            .sheet(isPresented: $showCalculationMethods) {
                CalculationMethodsView()
            }
            .sheet(isPresented: $showWaterGoalPicker) {
                WaterGoalPickerSheet(currentGoal: waterDailyGoal, unit: waterUnit) {
                    waterDailyGoal = $0
                    WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                }
            }
            .sheet(isPresented: $showFastingGoalPicker) {
                FastingGoalPickerSheet(currentGoalMinutes: fastingDefaultGoalMinutes) {
                    fastingDefaultGoalMinutes = $0
                }
            }
            .onAppear {
                // Existing users (and anyone who has never recalculated) start with no baseline.
                // Seed it to the current inputs so the "recalculate suggested" nudge only appears
                // after a genuine change from here on, instead of firing on first launch.
                if UserDefaults.standard.string(forKey: Self.lastRecalcGoalSignatureKey) == nil {
                    markGoalsRecalculated()
                }
            }
            .alert("Can't Rebalance", isPresented: $showAutoMacroEditAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Calories is locked and both other macros are locked, so there's nothing left to absorb this change. Unlock calories or another macro, then try again.")
            }
            .alert("Max 2 Macros Locked", isPresented: $showMaxPinnedAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("At most 2 macros can be locked at a time, so one stays free to balance. Unlock another macro first (tap its lock icon).")
            }
            .alert("Invalid Goal Weight", isPresented: $showInvalidGoalWeightAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text(invalidGoalWeightMessage)
            }
            .alert("Delete All Data", isPresented: $showDeleteConfirmation) {
                Button("Cancel", role: .cancel) { }
                Button("Delete Everything", role: .destructive) {
                    Task {
                        // Try the server first. On failure, only the deletion marker
                        // and bearer survive in Keychain so deletion can retry later.
                        await weeklyChallengeStore.deleteRemoteProfileForFullReset()
                        // The same for the weight study: a failed deletion is tried again on the next launch.
                        await WeightStudyStore.shared.deleteShared()
                        await ChatGPTLink.shared.turnOff()

                        // Apple Health samples remain untouched; users manage those
                        // from the Health app's Sources > Fud AI screen.
                        foodStore.replaceAllEntries([])
                        weightStore.replaceAllEntries([])
                        waterStore.clear()
                        fastingStore.clear()
                        strengthWorkoutStore.clearAll()
                        WorkoutRestTimerController.shared.skip()
                        corosConnection?.disconnect(keepingWorkouts: false)
                        importedHealthWorkoutStore.clearAll()
                        FoodCaptureArchive.deleteAll()
                        FoodImageStore.shared.deleteAll()
                        notificationManager.cancelAllNotifications()
                        let domain = Bundle.main.bundleIdentifier ?? ""
                        UserDefaults.standard.removePersistentDomain(forName: domain)
                        WeightStudy.startMarkingSources()
                        // The backup service still has backup on in memory; left
                        // alone, the next background auto-backup would upload this
                        // emptied phone over the user's iCloud backup.
                        cloudBackupService.turnOffAfterDeleteAllData()
                        bluetoothScaleManager?.resetAfterDeleteAllData()
                        ComputerLink.shared.reset()
                        AIProviderSettings.deleteAllData()
                        SpeechSettings.deleteAllData()
                        FoodDataCentralSettings.setAPIKey(nil)
                        chatStore.reset()
                        WidgetSnapshot.clear()
                        WidgetWaterQuickAdd.removeAll()
                        WidgetCenter.shared.reloadAllTimelines()
                        // The Talk to Fud AI control goes back to the default mascot too.
                        VoiceMascotControl.sync()
                        hasCompletedOnboarding = false
                    }
                }
            } message: {
                Text("This will permanently delete all your data including food logs, weight entries, workout history, and profile. This action cannot be undone.")
            }
    }

    private func saveProfile() {
        profile.save()
    }

    private static let lastRecalcGoalSignatureKey = "lastRecalcGoalSignature"

    /// True when a goal-relevant input (weight, activity, goal, pace, …) has changed since the
    /// last Recalculate. Recalculate stays tappable at all times — this only drives a soft
    /// "your profile changed, recalculate to refresh" nudge, never disables the button.
    private var goalsNeedRecalc: Bool {
        guard let stored = UserDefaults.standard.string(forKey: Self.lastRecalcGoalSignatureKey) else { return false }
        return stored != profile.goalInputSignature
    }

    /// Capture the current goal inputs as the "last recalculated" baseline so the nudge clears.
    private func markGoalsRecalculated() {
        UserDefaults.standard.set(profile.goalInputSignature, forKey: Self.lastRecalcGoalSignatureKey)
    }

    /// A goal row (calories or a macro). Tap the row to edit the value; tap the lock icon to lock it.
    /// Locking a macro keeps it fixed during a rebalance; locking calories holds the calorie total
    /// when a macro is edited. Lock controls are disabled while Adaptive Goals is on (it auto-
    /// recalculates and would overwrite). `macro == nil` means the calories row.
    @ViewBuilder
    private func lockableGoalRow(icon: String, color: Color = AppColors.calorie, label: String, valueText: String, macro: AutoBalanceMacro?, sheet: ActiveSheet) -> some View {
        let locked = macro.map { profile.isMacroLocked($0) } ?? profile.isCaloriesLocked
        // The lock glyph is a read-only indicator. Saving a value locks it; the picker's "Reset to
        // Auto-balance" releases it. Tapping the row opens the picker (or explains, when Adaptive is
        // on and editing would be overwritten weekly).
        Button {
            if adaptiveGoalsEnabled {
                showAdaptiveGoalsLockHint()
            } else {
                activeSheet = sheet
            }
        } label: {
            HStack(spacing: 8) {
                SettingsValueRow(title: LocalizedDisplayText.text(label), systemImage: icon, color: color, value: valueText)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: locked ? "lock.fill" : "lock.open")
                    .font(.footnote)
                    .foregroundStyle(locked ? AppColors.calorie : .secondary)
                    .opacity(adaptiveGoalsEnabled ? 0.3 : 1)
                    .frame(width: 18)
                    .accessibilityLabel(locked ? "Locked" : "Unlocked")
            }
        }
        .buttonStyle(.plain)
    }

    /// Explain why the goals section is read-only while Adaptive Goals owns the targets.
    private func showAdaptiveGoalsLockHint() {
        showAdaptiveGoalAlert(
            title: String(localized: "Adaptive Goals Is On"),
            message: String(localized: "Turn off Adaptive Goals to lock or set your own calories and macros. While it's on, Fud AI recalculates them for you each week.")
        )
    }

    /// Apply a calorie edit: locked macros stay, unlocked macros rescale to the new total. Saving a
    /// value the user chose locks it (the lock icon then releases it).
    private func setCalories(to value: Int) {
        profile.applyCaloriesEdit(value)
        profile.caloriesLocked = true
        saveProfile()
    }

    /// Apply a macro edit through the rebalance engine, then lock the macro the user just set
    /// (honoring the max-2 cap — silently left unlocked if two macros are already locked). When
    /// calories is locked and neither other macro can absorb the change, the edit is rejected.
    private func setMacro(_ macro: AutoBalanceMacro, to value: Int) {
        guard profile.applyMacroEdit(macro, grams: value) else {
            showAutoMacroEditAlert = true
            return
        }
        if !profile.isMacroLocked(macro) {
            _ = profile.toggleMacroLock(macro)
        }
        saveProfile()
    }

    /// "Reset to Auto-balance" from the picker: release the macro's lock and re-derive it as the
    /// balancing remainder.
    private func resetMacroLock(_ macro: AutoBalanceMacro) {
        profile.resetMacroToBalance(macro)
        saveProfile()
    }

    /// "Reset to Auto-balance" from the calories picker: release the calories lock and snap the
    /// total to the sum of the macros.
    private func resetCaloriesLock() {
        profile.resetCaloriesToBalance()
        saveProfile()
    }

    private func recalculateGoalsNow() {
        Task { await recalculateGoalsWithAI() }
    }

    /// Manual recalculation and switching on Adaptive Goals share one complete plan.
    private func recalculateGoalsWithAI(enablingAdaptive: Bool = false) async {
        guard !isRecalculatingGoals, !isApplyingAdaptiveGoals else { return }
        isApplyingAdaptiveGoals = enablingAdaptive
        isRecalculatingGoals = true
        defer {
            isRecalculatingGoals = false
            isApplyingAdaptiveGoals = false
        }
        let adaptive = adaptiveGoalsEnabled
        let snapshot = profile
        let energyBurnSnapshot = energyBurnEnabled
        let healthKitSnapshot = healthKitEnabled
        let healthEnergy = await measuredEnergyHistory()
        // Energy Burn toggle: when on, anchor maintenance to the user's measured Apple Health burn.
        let measuredTdee = measuredEnergyTdee(for: snapshot, history: healthEnergy)
        let evidence = makeGoalEvidence(profile: snapshot, healthEnergy: healthEnergy)
        guard adaptive == adaptiveGoalsEnabled, !enablingAdaptive || adaptive,
              energyBurnEnabled == energyBurnSnapshot, healthKitEnabled == healthKitSnapshot
        else { return }
        guard let result = try? await GeminiService.calculateGoals(
            profile: snapshot, measuredTdee: measuredTdee, measurement: bodyMeasurementStore.latestEntry,
            evidence: evidence, heightMetric: heightMetric, weightMetric: weightMetric
        ), !Task.isCancelled, profile == snapshot, adaptive == adaptiveGoalsEnabled,
           energyBurnEnabled == energyBurnSnapshot, healthKitEnabled == healthKitSnapshot
        else { return }
        if adaptive { AdaptiveGoalSettings.savePreviousTargetsIfNeeded(from: profile) }
        result.apply(to: &profile)
        saveProfile()
        markGoalsRecalculated()
        if adaptive { AdaptiveGoalSettings.markCheckedToday() }
        if result.nutrients == nil {
            showAdaptiveGoalAlert(title: String(localized: "Recalculate Goals"), message:
                String(localized: "AI was unavailable. Local formulas set maintenance, calories and macros. Other nutrient goals stayed the same."))
        } else if enablingAdaptive {
            showAdaptiveGoalAlert(title: String(localized: "Adaptive Goals"), message:
                String(localized: "Updated to \(energyUnit.format(kcal: result.calories)) from your latest data.") + (result.reason.map { " \($0)" } ?? ""))
        }
    }

    private func handleHealthKitToggle(_ enabled: Bool) {
        if enabled {
            Task {
                let authorized = await healthKitManager.requestAuthorization()
                if authorized {
                    healthKitManager.writeWeight(kg: profile.weightKg, date: .now)
                    healthKitManager.writeHeight(cm: profile.heightCm)
                    if let bf = profile.bodyFatPercentage {
                        healthKitManager.writeBodyFat(fraction: bf)
                    }
                    let measurements = await healthKitManager.fetchLatestBodyMeasurements()
                    if let kg = measurements.weight, abs(profile.weightKg - kg) > 0.01 {
                        profile.weightKg = kg
                    }
                    if let cm = measurements.height, abs(profile.heightCm - cm) > 0.1 {
                        profile.heightCm = cm
                    }
                    if let bf = measurements.bodyFat {
                        profile.bodyFatPercentage = bf
                    }
                    if let dob = measurements.dob {
                        profile.birthday = dob
                    }
                    if let sex = measurements.sex {
                        switch sex {
                        case .male: profile.gender = .male
                        case .female: profile.gender = .female
                        default: break
                        }
                    }
                    saveProfile()
                    healthKitManager.startBodyMeasurementObserver()
                    healthKitManager.backfillNutritionIfNeeded(
                        entries: foodStore.loggedEntries,
                        currentEntryIDs: { Set(foodStore.loggedEntries.map(\.id)) }
                    )
                    healthKitManager.synchronizeWorkoutBurnsWithHealthKit(
                        existing: { strengthWorkoutStore.workoutBurnSessions },
                        mergeBatch: { sessions in
                            strengthWorkoutStore.importWorkoutBurnSessions(sessions)
                        }
                    )
                    healthKitManager.synchronizeImportedWorkoutsWithHealthKit { workouts, queryStart in
                        importedHealthWorkoutStore.synchronize(with: workouts, queryStart: queryStart)
                    }
                } else {
                    healthKitEnabled = false
                }
            }
        } else {
            healthKitManager.stopObserver()
        }
    }

    private func handleWaterHealthSyncToggle(_ enabled: Bool) {
        guard enabled else {
            waterHealthSync?.setEnabled(false)
            return
        }
        Task {
            if await healthKitManager.requestWaterWriteAuthorization() {
                waterHealthSync?.setEnabled(true)
                await waterHealthSync?.drain()
            } else {
                waterHealthSyncEnabled = false
                showWaterHealthDenied = true
            }
        }
    }

    /// Health never says whether reading was allowed, so the switch stays on either way and
    /// its footer says where to look.
    private func handleWaterHealthImportToggle(_ enabled: Bool) {
        waterHealthImport?.setEnabled(enabled)
        guard enabled else { return }
        Task {
            guard await healthKitManager.requestWaterReadAuthorization() else {
                waterHealthImportEnabled = false
                return
            }
            healthKitManager.startBodyMeasurementObserver()
            await waterHealthImport?.sync()
        }
    }

    private func handleAdaptiveGoalsToggle(_ enabled: Bool, wasEnabled: Bool) {
        if enabled {
            // Adaptive owns the targets while on and auto-recalculates — clear any user locks now so
            // the (disabled) lock controls read as unlocked, even before the weekly run lands.
            if profile.isCaloriesLocked || profile.lockedMacroCount > 0 {
                profile.clearLocks()
                saveProfile()
            }
            if !wasEnabled { Task { await recalculateGoalsWithAI(enablingAdaptive: true) } }
        } else {
            if AdaptiveGoalSettings.restorePreviousTargets(to: &profile) {
                saveProfile()
            }
            AdaptiveGoalSettings.clearPreviousTargets()
        }
    }

    /// Energy Burn is an input switch for the goal calc. Enabling requires Apple Health with enough
    /// data (mirrors Android) — otherwise we revert the toggle and tell the user instead of running
    /// an anchorless recalc. On a genuine enable/disable we re-run the calc so the new (or removed)
    /// measured anchor takes effect immediately, exactly like tapping Recalculate.
    private func handleEnergyBurnToggle(_ enabled: Bool) {
        // A programmatic revert (failed enable, below) re-fires this onChange — skip that pass.
        if energyBurnToggleReverting { energyBurnToggleReverting = false; return }
        if enabled {
            guard healthKitEnabled else {
                energyBurnToggleReverting = true
                energyBurnEnabled = false
                showAdaptiveGoalAlert(title: String(localized: "Apple Health Needed"), message: String(localized: "Energy Burn uses your measured calories burned from Apple Health. Connect Apple Health first, then turn Energy Burn on."))
                return
            }
            Task {
                if await healthKitManager.fetchRecentEnergySummary(days: 14) == nil {
                    energyBurnToggleReverting = true
                    energyBurnEnabled = false
                    showAdaptiveGoalAlert(title: String(localized: "Not Enough Health Data"), message: String(localized: "Fud AI needs at least 3 recent days of Apple Health energy data before it can use your measured burn."))
                    return
                }
                await recalculateGoalsWithAI()
            }
        } else {
            Task { await recalculateGoalsWithAI() }
        }
    }

    /// Energy Burn toggle resolved to a number from the recent Apple Health window: measured total
    /// when sufficiently available, otherwise measured active energy plus formula BMR. Returns nil
    /// when Energy Burn is off, Health is disconnected, or there isn't enough data.
    private func measuredEnergyTdee(
        for profile: UserProfile,
        history: [HealthEnergyDay]
    ) -> Int? {
        guard energyBurnEnabled, healthKitEnabled else { return nil }
        guard let summary = HealthKitManager.energySummary(from: history, requestedDays: 14) else {
            return nil
        }
        return summary.totalAverageCalories ?? (Int(profile.bmr.rounded()) + summary.activeAverageCalories)
    }

    /// Daily measured energy is only included while Energy Burn and Apple Health are enabled.
    /// HealthKitManager removes Fud AI's own estimated workout samples before aggregation.
    private func measuredEnergyHistory() async -> [HealthEnergyDay] {
        guard energyBurnEnabled, healthKitEnabled else { return [] }
        let history = await healthKitManager.fetchRecentEnergyHistory(days: 14)
        // A user can opt out while HealthKit is suspended. Never pass the completed fetch to an
        // AI provider after either switch has been turned off.
        guard energyBurnEnabled, healthKitEnabled else { return [] }
        return history
    }

    private func makeGoalEvidence(profile: UserProfile, healthEnergy: [HealthEnergyDay]) -> GoalEvidence {
        GoalEvidence.build(
            foods: foodStore.loggedEntries,
            weights: weightStore.entries,
            bodyFatEntries: bodyFatStore.entries,
            workoutSessions: strengthWorkoutStore.completedSessions,
            bodyMeasurements: bodyMeasurementStore.entries,
            healthEnergy: healthEnergy,
            profile: profile
        )
    }

    private func showAdaptiveGoalAlert(title: String, message: String) {
        adaptiveGoalAlertTitle = title
        adaptiveGoalAlertMessage = message
        showAdaptiveGoalAlert = true
    }

}
