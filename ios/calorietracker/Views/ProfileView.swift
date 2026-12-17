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
    @Environment(BodyMeasurementStore.self) private var bodyMeasurementStore
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(WeeklyChallengeStore.self) private var weeklyChallengeStore
    @Environment(CloudBackupService.self) private var cloudBackupService
    /// Optional: previews and other hosts of this view do not supply it.
    @Environment(BluetoothScaleManager.self) private var bluetoothScaleManager: BluetoothScaleManager?
    @Environment(WaterHealthSync.self) private var waterHealthSync: WaterHealthSync?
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
    private let settingsCategory: ProfileSettingsCategory?

    init(
        updateState: Binding<AppUpdateState>,
        unreadUpdate: String? = nil,
        refreshUpdateState: @escaping () async -> Void,
        settingsCategory: ProfileSettingsCategory? = nil
    ) {
        self.unreadUpdate = unreadUpdate
        self._updateState = updateState
        self.refreshUpdateState = refreshUpdateState
        self.settingsCategory = settingsCategory
    }

    enum ActiveSheet: String, Identifiable {
        case editBirthday, editHeight, editWeight, editBodyFat, editGoalBodyFat, editGoalWeight, editCalories, editProtein, editCarbs, editFat
        var id: String { rawValue }
    }
    @State private var activeSheet: ActiveSheet?
    @State private var settingsPath: [ProfileSettingsCategory] = []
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
    @State private var showDefaultGramsInfo = false
    @State private var showAdaptiveGoalsInfo = false
    @State private var showEnergyBurnInfo = false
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
        guard let gw = profile.goalWeightKg else { return "Not set" }
        if weightMetric {
            return String(format: "%.1f kg", gw)
        }
        return String(format: "%.1f lbs", gw * 2.20462)
    }

    /// Glanceable value for the Body Measurements row — the latest waist, or "Not set".
    private var bodyMeasurementsRowValue: String {
        guard let latest = bodyMeasurementStore.latestEntry else { return "Not set" }
        if let waist = latest.waistCm {
            return heightMetric ? String(format: "Waist %.0f cm", waist) : String(format: "Waist %.0f in", waist / 2.54)
        }
        return "Logged"
    }

    // Weekly change display
    private var weeklyChangeDisplay: String {
        let rate = profile.weeklyChangeKg ?? 0.5
        return WeightDisplayFormatter.weeklyChange(kilograms: rate, useMetric: weightMetric)
    }

    var body: some View {
        Group {
            if let settingsCategory {
                settingsList
                    .readableWidth()
                    .background(AppColors.appBackground)
                    .navigationTitle(Text(settingsCategory.title))
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar(.visible, for: .navigationBar)
            } else {
                NavigationStack(path: $settingsPath) {
                    settingsHub
                        .readableWidth()
                        .background(AppColors.appBackground)
                        .navigationDestination(for: ProfileSettingsCategory.self) { category in
                            if category == .aiAccess {
                                HostedAISettingsView()
                                    .readableWidth()
                                    .background(AppColors.appBackground)
                            } else if category == .voiceAssistant {
                                VoiceAssistantSettingsView()
                                    .readableWidth()
                                    .background(AppColors.appBackground)
                            } else {
                                ProfileView(
                                    updateState: $updateState,
                                    unreadUpdate: unreadUpdate,
                                    refreshUpdateState: refreshUpdateState,
                                    settingsCategory: category
                                )
                            }
                        }
                }
                .onChange(of: assistantNavigator.settingsRequest?.id) { _, _ in
                    applyAssistantSettingsRequest()
                }
                .onChange(of: settingsPath) { _, path in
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
        settingsPath = request.map { [$0] } ?? []
    }

    private var settingsHub: some View {
        List {
            Section {
                ForEach(ProfileSettingsCategory.preferenceCases) { category in
                    ProfileSettingsCategoryRow(category: category)
                }
            }
            .listRowBackground(AppColors.appCard)

            Section {
                ForEach(ProfileSettingsCategory.appInfoCases) { category in
                    if category == .appUpdates && unreadUpdate != nil {
                        ProfileSettingsCategoryRow(category: category)
                            .badge(Text(verbatim: "●").foregroundColor(AppColors.calorie))
                            .accessibilityValue(Text("Update Available"))
                    } else {
                        ProfileSettingsCategoryRow(category: category)
                    }
                }
            }
            .listRowBackground(AppColors.appCard)

            AboutFooterSection()

            Color.clear
                .frame(height: 72)
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .toolbar(.hidden, for: .navigationBar)
    }

    private var settingsList: some View {
            List {
                // Section 1: Personal Info
                if settingsCategory == .personalInfo {
                Section {
                    Picker(selection: profileBinding.gender) {
                        Text("Male").tag(Gender.male)
                        Text("Female").tag(Gender.female)
                        Text("Other").tag(Gender.other)
                    } label: {
                        Label {
                            Text("Gender")
                        } icon: {
                            Image(systemName: profile.gender.icon)
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
                    .onChange(of: profile.gender) { _, _ in saveProfile() }

                    ProfileInfoRow(icon: "birthday.cake", label: "Birthday", value: birthdayDisplay) {
                        activeSheet = .editBirthday
                    }

                    ProfileInfoRow(icon: "ruler", label: "Height", value: heightDisplay) {
                        activeSheet = .editHeight
                    }

                    ProfileInfoRow(icon: "scalemass", label: "Weight", value: weightDisplay) {
                        activeSheet = .editWeight
                    }

                    ProfileInfoRow(
                        icon: "percent",
                        label: "Body Fat",
                        value: profile.bodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set")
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
                            value: profile.goalBodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set")
                        ) {
                            activeSheet = .editGoalBodyFat
                        }
                    }

                    // Optional tape-measure circumferences. Extra signal for the AI goal calc +
                    // Coach (waist-to-hip, waist-to-height, Navy body-fat %, frame). Never edits BMR.
                    NavigationLink {
                        BodyMeasurementsDetailView(gender: profile.gender, heightCm: profile.heightCm)
                    } label: {
                        Label {
                            HStack {
                                Text("Body Measurements")
                                Spacer()
                                Text(bodyMeasurementsRowValue)
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "ruler")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    let allergenSummary = profile.configuredAllergenSensitivities.joined(separator: ", ")
                    NavigationLink {
                        AllergenSensitivitiesDetailView(current: profile.configuredAllergenSensitivities) { values in
                            profile.allergenSensitivities = values
                            saveProfile()
                        }
                    } label: {
                        Label {
                            HStack {
                                Text("Allergen sensitivities")
                                Spacer()
                                Text(allergenSummary.isEmpty ? "Not set" : allergenSummary)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "exclamationmark.triangle")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 2: Goal plan and automation. Daily nutrition targets live in a
                // separate card below so this section stays easy to scan.
                if settingsCategory == .goalsNutrition {
                Section {
                    Picker(selection: profileBinding.goal) {
                        ForEach(WeightGoal.allCases, id: \.self) { goal in
                            Text(goal.displayName).tag(goal)
                        }
                    } label: {
                        Label {
                            Text("Weight Goal")
                        } icon: {
                            Image(systemName: profile.goal.icon)
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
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
                        Picker(selection: profileBinding.activityLevel) {
                            ForEach(ActivityLevel.allCases, id: \.self) { level in
                                Text(level.displayName).tag(level)
                            }
                        } label: {
                            Label {
                                Text("Activity Level")
                            } icon: {
                                Image(systemName: profile.activityLevel.icon)
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)

                        Text(profile.activityLevel.subtitle)
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                            .padding(.leading, 34)
                    }
                    .onChange(of: profile.activityLevel) { _, _ in saveProfile() }

                    if profile.goal != .maintain {
                        Picker(selection: Binding(
                            get: { profile.weeklyChangeKg ?? 0.5 },
                            set: { profile.weeklyChangeKg = $0; saveProfile() }
                        )) {
                            Text("Slow (\(WeightDisplayFormatter.weeklyChange(kilograms: 0.25, useMetric: weightMetric, period: "wk")))").tag(0.25)
                            Text("Moderate (\(WeightDisplayFormatter.weeklyChange(kilograms: 0.5, useMetric: weightMetric, period: "wk")))").tag(0.5)
                            Text("Fast (\(WeightDisplayFormatter.weeklyChange(kilograms: 1.0, useMetric: weightMetric, period: "wk")))").tag(1.0)
                        } label: {
                            Label {
                                Text("Weekly Change")
                            } icon: {
                                Image(systemName: "gauge.with.dots.needle.33percent")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)

                        ProfileInfoRow(
                            icon: "flag.checkered",
                            label: "Goal Weight",
                            value: goalWeightDisplay
                        ) {
                            activeSheet = .editGoalWeight
                        }
                    }

                    HStack {
                        Label {
                            Text("Adaptive Goals")
                        } icon: {
                            Image(systemName: "chart.line.uptrend.xyaxis")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        if isApplyingAdaptiveGoals {
                            ProgressView()
                        }
                        Button {
                            showAdaptiveGoalsInfo = true
                        } label: {
                            Image(systemName: "info.circle")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("About Adaptive Goals")

                        Toggle("", isOn: $adaptiveGoalsEnabled)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(isApplyingAdaptiveGoals)
                            .onChange(of: adaptiveGoalsEnabled) { oldValue, enabled in
                                handleAdaptiveGoalsToggle(enabled, wasEnabled: oldValue)
                            }
                    }

                    HStack {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Energy Burn")
                                if !healthKitEnabled {
                                    Text("Needs Apple Health")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        } icon: {
                            Image(systemName: "flame")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Button {
                            showEnergyBurnInfo = true
                        } label: {
                            Image(systemName: "info.circle")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("About Energy Burn")

                        Toggle("", isOn: $energyBurnEnabled)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(isRecalculatingGoals)
                            .onChange(of: energyBurnEnabled) { _, enabled in
                                handleEnergyBurnToggle(enabled)
                            }
                    }

                }
                .listRowBackground(AppColors.appCard)

                Section("Daily Targets") {
                    CalorieRangeSettings()
                    lockableGoalRow(
                        icon: "flame",
                        label: "Calories",
                        valueText: energyUnit.format(kcal: profile.effectiveCalories),
                        macro: nil,
                        sheet: .editCalories
                    )

                    MaintenanceEstimateRow(profile: profile)

                    lockableGoalRow(icon: "p.circle", label: "Protein", valueText: "\(profile.effectiveProtein)g", macro: .protein, sheet: .editProtein)
                    lockableGoalRow(icon: "c.circle", label: "Carbs", valueText: "\(profile.effectiveCarbs)g", macro: .carbs, sheet: .editCarbs)
                    lockableGoalRow(icon: "f.circle", label: "Fat", valueText: "\(profile.effectiveFat)g", macro: .fat, sheet: .editFat)

                    NavigationLink {
                        OptionalNutrientGoalsSettingsView(profile: profile)
                    } label: {
                        Label {
                            HStack {
                                Text("Other Nutrients")
                                Spacer()
                                Text("Sugar, Fiber, Sodium")
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "list.bullet.clipboard")
                                .foregroundStyle(AppColors.calorie)
                        }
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
                                        .font(.caption)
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
                        Label {
                            Text("Calculation Methods")
                        } icon: {
                            Image(systemName: "book")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 3: Display and input preferences. Tracking features are grouped
                // separately below so the card does not read as one long control wall.
                if settingsCategory == .appPreferences {
                Section {
                    HomeShortcutVisibilitySettings()
                    Toggle(isOn: $hapticsEnabled) {
                        Label {
                            Text("Haptics", tableName: "Haptics")
                        } icon: {
                            Image(systemName: "waveform")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.haptics")
                    FudCameraSettingsRows()
                    Picker(selection: $appearanceMode) {
                        Text("System").tag("system")
                        Text("Light").tag("light")
                        Text("Dark").tag("dark")
                        Text("Dark gray").tag("darkGray")
                    } label: {
                        Label {
                            Text("Appearance")
                        } icon: {
                            Image(systemName: "circle.lefthalf.filled")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    Picker(selection: $appThemeColorRaw) {
                        ForEach(AppThemeColor.allCases) { themeColor in
                            Label {
                                Text(themeColor.displayName)
                            } icon: {
                                Image(uiImage: themeColor.menuSwatchImage)
                            }
                            .tag(themeColor.rawValue)
                        }
                    } label: {
                        Label {
                            Text("Theme Color")
                        } icon: {
                            Image(systemName: "paintpalette.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    HStack {
                        Label {
                            HStack(spacing: 6) {
                                Text("Default to Grams")
                                Button {
                                    showDefaultGramsInfo = true
                                } label: {
                                    Image(systemName: "info.circle")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("About Default to Grams")
                            }
                        } icon: {
                            Image(systemName: "scalemass")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Default to Grams", isOn: $preferGramsByDefault)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Label {
                                Text("Save to Photos")
                            } icon: {
                                Image(systemName: "square.and.arrow.down")
                                    .foregroundStyle(AppColors.calorie)
                            }
                            Spacer()
                            Toggle("Save to Photos", isOn: $saveMealPhotosToGallery)
                                .labelsHidden()
                                .tint(AppColors.calorie)
                        }
                        Text("Also save meal photos to your gallery when logging")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .padding(.leading, 32)
                    }

                    Picker(selection: $weekStartsOnMonday) {
                        Text("Sunday").tag(false)
                        Text("Monday").tag(true)
                    } label: {
                        Label {
                            Text("Week Starts On")
                        } icon: {
                            Image(systemName: "calendar")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    Picker(selection: $energyUnit) {
                        ForEach(EnergyUnit.allCases) { unit in
                            Text(unit.title).tag(unit)
                        }
                    } label: {
                        Label {
                            Text("Energy Unit")
                        } icon: {
                            Image(systemName: "flame")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
                    .accessibilityIdentifier("settings.energyUnit")
                    .accessibilityValue(Text(energyUnit.title))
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
                        Picker(selection: Binding(
                            get: { mealShareLinkStyle ?? .defaultStyle },
                            set: { mealShareLinkStyle = $0 }
                        )) {
                            ForEach(MealShareLinkStyle.allCases) { style in
                                Text(style.title).tag(style)
                            }
                        } label: {
                            Label {
                                Text("Share Links")
                            } icon: {
                                Image(systemName: "link")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .accessibilityIdentifier("settings.mealShareLinkStyle")
                        Text((mealShareLinkStyle ?? .defaultStyle).detail)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .padding(.leading, 32)
                    }

                    NavigationLink {
                        QuickActionsSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Quick Actions")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "bolt.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        AddMenuSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("+ Menu")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "plus.circle.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        ProductInfoSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Product Information")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "barcode")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        TabBarSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Tab Bar")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "dock.rectangle")
                                .foregroundStyle(AppColors.calorie)
                        }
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

                    NavigationLink {
                        MealTimeSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Meal Times")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "clock")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    HStack {
                        Label {
                            Text("Water Tracking")
                        } icon: {
                            Image(systemName: "drop.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Water Tracking", isOn: $waterTrackingEnabled)
                            .accessibilityIdentifier("settings.water.enabled")
                            .labelsHidden()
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
                            HStack {
                                Label {
                                    Text("Daily Water Goal")
                                } icon: {
                                    Image(systemName: "target")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                .foregroundStyle(.primary)
                                Spacer()
                                Text(waterUnit.formatted(milliliters: waterDailyGoal))
                                    .foregroundStyle(.secondary)
                                Image(systemName: "chevron.right")
                                    .font(.caption)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)

                        Picker(selection: $waterUnitRaw) {
                            ForEach(WaterUnit.allCases) { unit in
                                Text("\(unit.title) (\(unit.symbol))").tag(unit.rawValue)
                            }
                        } label: {
                            Label {
                                Text("Water Unit")
                            } icon: {
                                Image(systemName: "ruler")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .onChange(of: waterUnitRaw) { _, _ in
                            WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                        }

                        NavigationLink {
                            WaterQuickAddSettingsView(unit: waterUnit)
                        } label: {
                            Label {
                                HStack {
                                    Text("Quick Add Amounts")
                                    Spacer()
                                    Text(WaterQuickAddPresets.summary(
                                        WaterQuickAddPresets.decode(waterQuickAddPresetsRaw),
                                        unit: waterUnit
                                    ))
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                                }
                            } icon: {
                                Image(systemName: "drop.circle")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .accessibilityIdentifier("settings.water.quickAdd")
                    }

                    HStack {
                        Label {
                            Text("Fasting Tracking")
                        } icon: {
                            Image(systemName: "timer")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Fasting Tracking", isOn: $fastingTrackingEnabled)
                            .labelsHidden()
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
                            HStack {
                                Label {
                                    Text("Default Fasting Goal")
                                } icon: {
                                    Image(systemName: "target")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                .foregroundStyle(.primary)
                                Spacer()
                                Text(FastingDurationFormatter.goal(minutes: fastingDefaultGoalMinutes))
                                    .foregroundStyle(.secondary)
                                Image(systemName: "chevron.right")
                                    .font(.caption)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)
                    }

                }
                .listRowBackground(AppColors.appCard)

                NotificationSettingsSections()
                }

                if settingsCategory == .aiProviders {
                    AIProviderSettingsSections()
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
                                .foregroundStyle(.pink)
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
                                    .foregroundStyle(.blue)
                            }
                        }
                        .onChange(of: waterHealthSyncEnabled) { _, enabled in
                            handleWaterHealthSyncToggle(enabled)
                        }
                    } footer: {
                        Text("Writes new or changed Fud AI water logs, including changes from diary imports, and removes a log's water from Apple Health when you delete it here. Turning this off does not remove water already in Apple Health.")
                    }
                    .listRowBackground(AppColors.appCard)
                }

                BluetoothScaleSettingsSection()
                }

                if settingsCategory == .dataManagement {
                CloudBackupSettingsSection()

                Section {
                    // Export Food Diary
                    Button {
                        showExportDiary = true
                    } label: {
                        Label {
                            Text("Export Food Diary")
                        } icon: {
                            Image(systemName: "square.and.arrow.up")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .buttonStyle(.plain)

                    Button {
                        showImportDiary = true
                    } label: {
                        Label {
                            Text("Import Food Diary")
                        } icon: {
                            Image(systemName: "square.and.arrow.down")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .buttonStyle(.plain)

                    Button(role: .destructive) {
                        showDeleteFoodRange = true
                    } label: {
                        Label("Delete Food by Date", systemImage: "calendar.badge.minus")
                    }

                    // Clear Food Log
                    Button(role: .destructive) {
                        showClearFoodLogConfirmation = true
                    } label: {
                        Label {
                            Text("Clear Food Log")
                        } icon: {
                            Image(systemName: "fork.knife")
                        }
                        .foregroundStyle(.orange)
                    }
                    .buttonStyle(.plain)

                    // Delete All Data — always visible
                    Button(role: .destructive) {
                        showDeleteConfirmation = true
                    } label: {
                        Label {
                            Text("Delete All Data")
                        } icon: {
                            Image(systemName: "trash")
                        }
                        .foregroundStyle(.red)
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(AppColors.appCard)

                StorageSettingsSection()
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
            .scrollContentBackground(.hidden)
            .modifier(SettingsKeyboardDismissalModifier())
            .background(AppColors.appBackground)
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
                    NavigationStack {
                        VStack(spacing: 20) {
                            Text("Birthday")
                                .font(.system(.title2, design: .rounded, weight: .bold))

                            DatePicker(
                                "Birthday",
                                selection: profileBinding.birthday,
                                in: ...Date.now,
                                displayedComponents: .date
                            )
                            .datePickerStyle(.wheel)
                            .labelsHidden()

                            Button {
                                saveProfile()
                                activeSheet = nil
                            } label: {
                                Text("Save")
                                    .font(.system(.headline, design: .rounded, weight: .semibold))
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 14)
                                    .background(
                                        LinearGradient(colors: AppColors.calorieGradient, startPoint: .leading, endPoint: .trailing)
                                    )
                                    .foregroundStyle(.white)
                                    .clipShape(RoundedRectangle(cornerRadius: 14))
                            }
                            .padding(.horizontal, 24)

                            Spacer()
                        }
                        .padding(.top, 24)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("Cancel") { activeSheet = nil }
                            }
                        }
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
                        currentWeightKg: profile.goalWeightKg ?? profile.weightKg
                    ) { newGoalWeight in
                        // Validate against current goal direction.
                        let invalid = (profile.goal == .lose && newGoalWeight >= profile.weightKg)
                                   || (profile.goal == .gain && newGoalWeight <= profile.weightKg)
                        if invalid {
                            invalidGoalWeightMessage = profile.goal == .lose
                                ? "A Lose goal needs a target below your current weight."
                                : "A Gain goal needs a target above your current weight."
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
            .alert("Default to Grams", isPresented: $showDefaultGramsInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("When enabled, new food results open with grams selected even if the AI detects cups, portions, or servings. You can still switch units for each food.")
            }
            .alert("Adaptive Goals", isPresented: $showAdaptiveGoalsInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("About once a week when you open the app, Fud AI automatically re-runs the full goal calculation — the same one the Recalculate button uses — from your profile, recent logged food, and weight trend. If Energy Burn is on, it uses your measured burn as the maintenance anchor. It skips silently if the AI is unavailable. Turning this off restores the targets from before Adaptive Goals first changed them. This is not medical advice.")
            }
            .alert("Energy Burn", isPresented: $showEnergyBurnInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("When on, Fud AI uses Apple Health’s recent measured-energy window as your maintenance anchor when calculating goals instead of the formula estimate: measured total energy when enough days are available; otherwise, average measured active energy + formula BMR. No AI is used to read your burn. Requires Apple Health. Works with the Recalculate button and with Adaptive Goals.")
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

                        // Apple Health samples remain untouched; users manage those
                        // from the Health app's Sources > Fud AI screen.
                        foodStore.replaceAllEntries([])
                        weightStore.replaceAllEntries([])
                        waterStore.clear()
                        fastingStore.clear()
                        strengthWorkoutStore.clearAll()
                        WorkoutRestTimerController.shared.skip()
                        importedHealthWorkoutStore.clearAll()
                        FoodCaptureArchive.deleteAll()
                        FoodImageStore.shared.deleteAll()
                        notificationManager.cancelAllNotifications()
                        let domain = Bundle.main.bundleIdentifier ?? ""
                        UserDefaults.standard.removePersistentDomain(forName: domain)
                        // The backup service still has backup on in memory; left
                        // alone, the next background auto-backup would upload this
                        // emptied phone over the user's iCloud backup.
                        cloudBackupService.turnOffAfterDeleteAllData()
                        bluetoothScaleManager?.resetAfterDeleteAllData()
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
    private func lockableGoalRow(icon: String, label: String, valueText: String, macro: AutoBalanceMacro?, sheet: ActiveSheet) -> some View {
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
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 22)
                Text(LocalizedDisplayText.text(label))
                    .foregroundStyle(.primary)
                Spacer()
                Text(valueText)
                    .foregroundStyle(.secondary)
                Image(systemName: locked ? "lock.fill" : "lock.open")
                    .font(.footnote)
                    .foregroundStyle(locked ? AppColors.calorie : .secondary)
                    .opacity(adaptiveGoalsEnabled ? 0.3 : 1)
                    .accessibilityLabel(locked ? "Locked" : "Unlocked")
            }
        }
        .buttonStyle(.plain)
    }

    /// Explain why the goals section is read-only while Adaptive Goals owns the targets.
    private func showAdaptiveGoalsLockHint() {
        showAdaptiveGoalAlert(
            title: "Adaptive Goals Is On",
            message: "Turn off Adaptive Goals to lock or set your own calories and macros. While it's on, Fud AI recalculates them for you each week."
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

    /// AI-driven goal recalculation. Sends the profile + the app's formulas to the user's
    /// selected provider and applies the returned calorie
    /// and protein/fat targets; carbs auto-balances so totals stay consistent. AI-only — when
    /// the provider is unavailable (no key / offline / bad response) the
    /// existing goals are left unchanged and the user is told to fix their provider/key, with
    /// NO silent formula fallback. Then recomputes the optional "Other Nutrients"
    /// (fiber/sugar/sodium/…) via AI, leaving them untouched if that call fails (no clobbering
    /// of user customizations). The whole recalc is aborted if the user edits a goal input
    /// mid-call. Food calorie estimation is untouched.
    private func recalculateGoalsWithAI() async {
        guard !isRecalculatingGoals else { return }
        isRecalculatingGoals = true
        defer { isRecalculatingGoals = false }

        // Snapshot the inputs the AI computes against. The profile is shared (ProfileStore)
        // and can be reloaded/edited on the main actor during the await, so we apply results
        // only if the calc-relevant inputs are still unchanged — otherwise the concurrent
        // edit (which already reset goals) wins, avoiding a stale/lost-update.
        let snapshot = profile
        let energyBurnSnapshot = energyBurnEnabled
        let healthKitSnapshot = healthKitEnabled
        let healthEnergy = await measuredEnergyHistory()
        // Energy Burn toggle: when on, anchor maintenance to the user's measured Apple Health burn.
        let measuredTdee = measuredEnergyTdee(for: snapshot, history: healthEnergy)
        let evidence = makeGoalEvidence(profile: snapshot, healthEnergy: healthEnergy)
        guard energyBurnEnabled == energyBurnSnapshot,
              healthKitEnabled == healthKitSnapshot
        else { return }
        do {
            let result = try await GeminiService.calculateGoals(
                profile: snapshot,
                measuredTdee: measuredTdee,
                measurement: bodyMeasurementStore.latestEntry,
                evidence: evidence,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            guard goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // Apply the AI's calorie + protein targets. Protein is the AI's choice within a range
            // near the activity multiplier (it can flex with the goal + history), not a rigid lock.
            // Carbs and fat stay auto-balanced (unlocked) and absorb the remaining calories.
            profile.customCalories = result.calories
            profile.customProtein = result.protein
            profile.customCarbs = result.carbs
            profile.customFat = result.fat
            profile.autoBalanceMacro = nil
            profile.clearLocks()
            saveProfile()
            markGoalsRecalculated()
            if adaptiveGoalsEnabled {
                // A successful manual run satisfies this week's Adaptive check; otherwise one tap
                // can be followed by a second identical provider request on the next foreground.
                AdaptiveGoalSettings.markCheckedToday()
            }
        } catch {
            guard goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // Goals are AI-only now — no formula fallback. Leave the existing goals
            // untouched and tell the user so they can fix their provider/key and retry.
            showAdaptiveGoalAlert(
                title: "Couldn't Recalculate",
                message: "Fud AI couldn't reach your AI provider, so your goals are unchanged. Check your AI provider and API key in Settings, then try Recalculate again."
            )
            return
        }

        // Also recompute the optional "Other Nutrients" (fiber, sugar, sodium, …) via AI,
        // falling back to the standard defaults when AI is unavailable. These live in a
        // separate store from the calorie/macro goals. It is a second request, so on the
        // free scans it is left out: one Recalculate never costs two of them.
        if await MainActor.run(body: { AIGate.hostedNeedsPlan }) { return }
        do {
            let suggested = try await GeminiService.suggestOptionalNutrientGoals(
                profile: profile,
                currentGoals: OptionalNutrientGoals.current,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            OptionalNutrientGoals.save(suggested)
        } catch {
            // AI unavailable — leave the existing Other Nutrients goals untouched rather than
            // clobbering any user customizations with defaults.
        }
        // Note: we do NOT chain Adaptive here. Adaptive Goals now *is* this same calculation on a
        // weekly timer, so chaining would fire a second identical AI call.
    }

    /// Discard an in-flight AI result after *any* profile or target edit. Comparing only formula
    /// inputs would still overwrite a user's concurrent calorie/macro/lock changes.
    private func goalInputsUnchanged(_ a: UserProfile, _ b: UserProfile) -> Bool {
        a == b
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
                        entries: foodStore.entries,
                        currentEntryIDs: { Set(foodStore.entries.map(\.id)) }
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

    private func handleAdaptiveGoalsToggle(_ enabled: Bool, wasEnabled: Bool) {
        if enabled {
            // Adaptive owns the targets while on and auto-recalculates — clear any user locks now so
            // the (disabled) lock controls read as unlocked, even before the weekly run lands.
            if profile.isCaloriesLocked || profile.lockedMacroCount > 0 {
                profile.clearLocks()
                saveProfile()
            }
            Task { await applyAdaptiveGoalsIfDue(force: !wasEnabled, showAlert: true) }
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
            foods: foodStore.entries,
            weights: weightStore.entries,
            bodyFatEntries: bodyFatStore.entries,
            workoutSessions: strengthWorkoutStore.completedSessions,
            bodyMeasurements: bodyMeasurementStore.entries,
            healthEnergy: healthEnergy,
            profile: profile
        )
    }

    /// Adaptive Goals: automatically re-runs the FULL AI goal calculation (the same one the
    /// Recalculate button uses) about once a week, from the latest logged food + weight trend
    /// (hit-and-trial) and — when Energy Burn is on — the measured Health maintenance anchor.
    /// Silent and non-destructive on AI failure (keeps existing goals; marks checked so it doesn't
    /// retry every app open).
    private func applyAdaptiveGoalsIfDue(force: Bool, showAlert: Bool) async {
        guard adaptiveGoalsEnabled, !isApplyingAdaptiveGoals else { return }
        guard force || AdaptiveGoalSettings.shouldCheckThisWeek() else { return }

        isApplyingAdaptiveGoals = true
        defer { isApplyingAdaptiveGoals = false }

        let snapshot = profile
        let energyBurnSnapshot = energyBurnEnabled
        let healthKitSnapshot = healthKitEnabled
        let healthEnergy = await measuredEnergyHistory()
        let measuredTdee = measuredEnergyTdee(for: snapshot, history: healthEnergy)
        let evidence = makeGoalEvidence(profile: snapshot, healthEnergy: healthEnergy)
        guard adaptiveGoalsEnabled,
              energyBurnEnabled == energyBurnSnapshot,
              healthKitEnabled == healthKitSnapshot
        else { return }
        do {
            let result = try await GeminiService.calculateGoals(
                profile: snapshot,
                measuredTdee: measuredTdee,
                measurement: bodyMeasurementStore.latestEntry,
                evidence: evidence,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            guard adaptiveGoalsEnabled,
                  goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            AdaptiveGoalSettings.savePreviousTargetsIfNeeded(from: profile)
            profile.customCalories = result.calories
            profile.customProtein = result.protein
            profile.customCarbs = result.carbs
            profile.customFat = result.fat
            profile.autoBalanceMacro = nil
            profile.clearLocks()
            saveProfile()
            markGoalsRecalculated()
            AdaptiveGoalSettings.markCheckedToday()
            if showAlert {
                showAdaptiveGoalAlert(title: String(localized: "Adaptive Goals"), message: String(localized: "Updated to \(energyUnit.format(kcal: result.calories)) from your latest data.") + (result.reason.map { " \($0)" } ?? ""))
            }
        } catch {
            guard adaptiveGoalsEnabled,
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // AI unavailable — keep existing goals. Mark checked so the auto-run doesn't hammer a
            // misconfigured provider on every app open; the user can still Recalculate manually.
            AdaptiveGoalSettings.markCheckedToday()
            if showAlert {
                showAdaptiveGoalAlert(title: String(localized: "Adaptive Goals"), message: String(localized: "Couldn't reach your AI provider — your goals are unchanged. Check your AI provider and API key in Settings."))
            }
        }
    }

    private func showAdaptiveGoalAlert(title: String, message: String) {
        adaptiveGoalAlertTitle = title
        adaptiveGoalAlertMessage = message
        showAdaptiveGoalAlert = true
    }

}
