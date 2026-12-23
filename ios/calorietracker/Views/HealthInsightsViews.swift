import SwiftUI

/// The Health age and Diet quality cards in Progress (#817, #820), their explanation sheets
/// and their Settings switches. Numbers come from HealthInsightsEngine.swift.
enum HealthInsightsText {
    static let table = "HealthInsights"

    static func title(of factor: HealthAgeFactor) -> String {
        switch factor {
        case .weight: String(localized: "Weight", table: table)
        case .activity: String(localized: "Activity", table: table)
        case .diet: String(localized: "Diet quality", table: table)
        case .water: String(localized: "Water", table: table)
        }
    }

    static func comparison(_ comparison: HealthAgeComparison) -> String {
        switch comparison {
        case .younger: String(localized: "Younger than your age", table: table)
        case .older: String(localized: "Older than your age", table: table)
        case .matches: String(localized: "Matches your age", table: table)
        }
    }

    static func title(of component: DietQualityComponent) -> String {
        switch component {
        case .fiber: String(localized: "Fiber", table: table)
        case .fatQuality: String(localized: "Fat quality", table: table)
        case .micronutrients: String(localized: "Vitamins and minerals", table: table)
        case .protein: String(localized: "Protein", table: table)
        case .omega3: String(localized: "Omega-3", table: table)
        case .addedSugar: String(localized: "Added sugar", table: table)
        case .saturatedFat: String(localized: "Saturated fat", table: table)
        case .sodium: String(localized: "Sodium", table: table)
        }
    }

    static func title(of grade: DietQualityGrade) -> String {
        switch grade {
        case .excellent: String(localized: "Excellent", table: table)
        case .good: String(localized: "Good", table: table)
        case .fair: String(localized: "Fair", table: table)
        case .needsWork: String(localized: "Needs work", table: table)
        }
    }

    static func scoredDays(_ count: Int) -> String {
        String(localized: "\(count) scored days", table: table)
    }

    static func sinceYouStarted(_ years: Double, locale: Locale = .current) -> String {
        let signed = HealthInsightsFormat.signedYears(years, locale: locale)
        return String(localized: "Since you started: \(signed)", table: table, locale: locale)
    }

    /// How a component earns its points, for the explanation sheet.
    static func guideline(of component: DietQualityComponent) -> String {
        switch component {
        case .fiber:
            return String(localized: "15 points: full at 14 g per 1,000 kcal.", table: table)
        case .fatQuality:
            return String(localized: "15 points: full when unsaturated fat is at least 2.5 times saturated fat.", table: table)
        case .micronutrients:
            return String(localized: "20 points: how close 12 vitamins and minerals come to their Daily Values. Needs at least 4 of them.", table: table)
        case .protein:
            let share = HealthInsightsFormat.percent(0.15)
            return String(localized: "10 points: full at \(share) of calories or more.", table: table)
        case .omega3:
            return String(localized: "5 points: full at 0.8 g per 1,000 kcal.", table: table)
        case .addedSugar:
            let full = HealthInsightsFormat.percent(0.065), none = HealthInsightsFormat.percent(0.26)
            return String(localized: "15 points: full at \(full) of calories or less, none at \(none) or more.", table: table)
        case .saturatedFat:
            let full = HealthInsightsFormat.percent(0.08), none = HealthInsightsFormat.percent(0.16)
            return String(localized: "10 points: full at \(full) of calories or less, none at \(none) or more.", table: table)
        case .sodium:
            return String(localized: "10 points: full at 1,100 mg per 1,000 kcal or less, none at 2,000 mg or more.", table: table)
        }
    }
}

extension HealthAgeReason {
    /// The short line under a factor: "BMI 27.1", "150 min of workouts a week", …
    func text(locale: Locale = .current) -> String {
        let table = HealthInsightsText.table
        switch self {
        case .bmi(let bmi):
            let value = HealthInsightsFormat.oneDecimal(bmi, locale: locale)
            return String(localized: "BMI \(value)", table: table, locale: locale)
        case .bodyFat(let fraction):
            let value = HealthInsightsFormat.wholePercent(fraction, locale: locale)
            return String(localized: "Body fat \(value)", table: table, locale: locale)
        case .workouts(let minutes):
            return String(localized: "\(minutes) min of workouts a week", table: table, locale: locale)
        case .steps(let steps):
            return String(localized: "\(steps) steps a day", table: table, locale: locale)
        case .activityLevel:
            return String(localized: "From your activity level", table: table, locale: locale)
        case .dietScore(let score):
            return String(localized: "Diet quality \(score)", table: table, locale: locale)
        case .dietNotEnoughDays:
            return String(localized: "Not enough logged days yet", table: table, locale: locale)
        case .water(let ratio):
            let value = HealthInsightsFormat.wholePercent(ratio, locale: locale)
            return String(localized: "\(value) of your water goal", table: table, locale: locale)
        case .waterTrackingOff:
            return String(localized: "Water tracking is off", table: table, locale: locale)
        case .waterNotEnoughLogs:
            return String(localized: "Not enough water logs yet", table: table, locale: locale)
        }
    }
}

// MARK: - Health age

/// Keeps `report` up to date for the Health age card. Attached to the Progress screen rather
/// than the card, because the card is absent until there is something to show.
private struct HealthAgeReportRefresher: ViewModifier {
    @Binding var report: HealthAgeReport?
    @AppStorage(HealthInsightsSettings.showHealthAgeKey) private var showHealthAge = true
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @Environment(FoodStore.self) private var foodStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(WaterStore.self) private var waterStore: WaterStore?
    @Environment(HealthKitManager.self) private var healthKitManager: HealthKitManager?
    @Environment(\.scenePhase) private var scenePhase
    /// Bumped on each return to the app, so steps and the day roll over.
    @State private var foregroundEpoch = 0
    @State private var wasInBackground = false

    private struct TaskKey: Equatable {
        var stores = "off"
        /// Each workout's day and minutes: a recalculated or moved workout keeps the counts.
        var workoutMinutes: [HealthInsightsDatedValue] = []
    }

    private var taskKey: TaskKey {
        guard showHealthAge else { return TaskKey() }
        let profile = profileStore.profile
        let latestWeight = weightStore.latestEntry
        let latestBodyFat = bodyFatStore.latestEntry
        let stores = [
            foodStore.loggedRevision,
            "\(weightStore.entries.count)|\(latestWeight?.date.timeIntervalSince1970 ?? 0)|\(latestWeight?.weightKg ?? 0)",
            "\(bodyFatStore.entries.count)|\(latestBodyFat?.bodyFatFraction ?? -1)",
            "\(strengthWorkoutStore.completedSessions.count)|\(importedHealthWorkoutStore.workouts.count)",
            "\(waterStore?.entries.count ?? -1)|\(waterTrackingEnabled)|\(waterDailyGoal)",
            "\(profile.heightCm)|\(profile.weightKg)|\(profile.birthday.timeIntervalSince1970)|\(profile.gender.rawValue)",
            "\(profile.activityLevel.rawValue)|\(profile.bodyFatPercentage ?? -1)|\(profile.trainsOutsideApp)",
            "\(healthKitEnabled)|\(Calendar.current.startOfDay(for: .now).timeIntervalSince1970)|\(foregroundEpoch)",
        ].joined(separator: "#")
        let workouts = HealthInsightsSnapshot.workoutMinutes(
            sessions: strengthWorkoutStore.completedSessions,
            importedWorkouts: importedHealthWorkoutStore.workouts
        )
        return TaskKey(stores: stores, workoutMinutes: workouts)
    }

    func body(content: Content) -> some View {
        content
            .task(id: taskKey) { await refresh() }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .background:
                    wasInBackground = true
                case .active where wasInBackground:
                    wasInBackground = false
                    foregroundEpoch += 1
                default:
                    break
                }
            }
    }

    private func refresh() async {
        let profile = profileStore.profile
        // Switched off, or nothing to estimate from: skip the work entirely.
        guard showHealthAge,
              HealthAgeCalculator.unavailableReason(
                  ageYears: profile.age,
                  heightCm: profile.heightCm,
                  weightKg: weightStore.latestEntry?.weightKg ?? profile.weightKg
              ) == nil
        else {
            report = nil
            return
        }
        let calendar = Calendar.current
        let now = Date()
        let window = HealthInsightsInputs.window(endingAt: now, calendar: calendar)
        var stepDays: [StepDay]?
        // Steps only through Health access the user already turned on; never a new request.
        if healthKitEnabled, let healthKitManager {
            stepDays = await healthKitManager.fetchDailySteps(from: window.lowerBound, through: window.upperBound)
            guard !Task.isCancelled else { return }
        }
        let snapshot = HealthInsightsSnapshot.make(
            profile: profileStore.profile,
            weights: weightStore.entries,
            bodyFat: bodyFatStore.entries,
            sessions: strengthWorkoutStore.completedSessions,
            importedWorkouts: importedHealthWorkoutStore.workouts,
            foods: foodStore.loggedEntries,
            stepDays: stepDays,
            water: waterTrackingEnabled ? (waterStore?.entries ?? []) : nil,
            waterGoalMl: waterDailyGoal,
            window: window,
            calendar: calendar
        )
        let result = await Task.detached(priority: .userInitiated) {
            HealthInsightsInputs.report(HealthInsightsInputs.gather(snapshot, now: now, calendar: calendar))
        }.value
        guard !Task.isCancelled else { return }
        report = result
    }
}

extension View {
    /// Keeps the Health age card's report current; nil when the card is switched off or there is no estimate.
    func healthAgeReport(_ report: Binding<HealthAgeReport?>) -> some View {
        modifier(HealthAgeReportRefresher(report: report))
    }
}

struct HealthAgeCard: View {
    let report: HealthAgeReport
    @Environment(\.dynamicTypeSize) private var typeSize
    @AppStorage(HealthInsightsSettings.showHealthAgeKey) private var showHealthAge = true
    @State private var showsExplanation = false

    var body: some View {
        if showHealthAge {
            card
                .padding(.horizontal)
                .sheet(isPresented: $showsExplanation) { HealthAgeExplanationSheet() }
        }
    }

    private var card: some View {
        let estimate = report.estimate
        return VStack(alignment: .leading, spacing: 14) {
            AppCardHeader(title: String(localized: "Health age", table: HealthInsightsText.table))

            HStack(alignment: .center, spacing: 14) {
                Text(estimate.wholeYears.formatted())
                    .font(.system(size: 52, weight: .heavy, design: .rounded))
                    .foregroundStyle(AppColors.calorie)
                    .monospacedDigit()
                    .lineLimit(1)
                VStack(alignment: .leading, spacing: 3) {
                    Text("Your age: \(report.ageYears)", tableName: HealthInsightsText.table)
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                    // Neutral in every direction: no alarm colors for "older".
                    Text(verbatim: HealthInsightsText.comparison(report.comparison))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(.primary)
                }
                Spacer(minLength: 0)
            }
            .accessibilityElement(children: .combine)

            VStack(spacing: typeSize.isAccessibilitySize ? 14 : 0) {
                ForEach(report.rows) { row in
                    HealthAgeFactorRowView(row: row)
                }
            }

            if let since = estimate.sinceStartYears {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: HealthInsightsText.sinceYouStarted(since))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .monospacedDigit()
                    Text("from your weight change", tableName: HealthInsightsText.table)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                .accessibilityElement(children: .combine)
            }

            Text("An estimate from what you log, based on population studies. It is not a medical assessment.", tableName: HealthInsightsText.table)
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            HealthInsightsExplanationButton { showsExplanation = true }
        }
        .appCard()
        .accessibilityIdentifier("progress.healthAge")
    }
}

private struct HealthAgeFactorRowView: View {
    let row: HealthAgeFactorRow

    var body: some View {
        AppRow(
            systemImage: row.factor.icon,
            color: row.factor.color,
            title: HealthInsightsText.title(of: row.factor),
            subtitle: row.reason.text()
        ) {
            // A quiet dash while there is nothing to go on: 0.0 would read as a result.
            Text(verbatim: row.reason.isMissingData ? "–" : HealthInsightsFormat.signedYears(row.years))
                .font(.system(.body, design: .rounded, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(row.reason.isMissingData ? Color.secondary : Color.primary)
        }
        .accessibilityElement(children: .combine)
    }
}

private extension HealthAgeFactor {
    var icon: String {
        switch self {
        case .weight: "scalemass.fill"
        case .activity: "figure.run"
        case .diet: "fork.knife"
        case .water: "drop.fill"
        }
    }

    var color: Color {
        switch self {
        case .weight: AppColors.body
        case .activity: AppColors.energyBurn
        case .diet: AppColors.food
        case .water: AppColors.water
        }
    }
}

extension HealthAgeReason {
    /// Nothing logged to judge it by yet.
    var isMissingData: Bool {
        switch self {
        case .dietNotEnoughDays, .waterTrackingOff, .waterNotEnoughLogs: true
        default: false
        }
    }
}

private struct HealthInsightsExplanationButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label {
                Text("How this is calculated", tableName: HealthInsightsText.table)
            } icon: {
                Image(systemName: "info.circle")
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .tint(AppColors.calorie)
        // The full touch height without taking more room.
        .padding(.vertical, -14)
    }
}

private struct HealthInsightsExplanationSheet<Content: View>: View {
    @ViewBuilder let content: Content
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    content
                }
                .font(.system(.body, design: .rounded))
                .appCard()
                .padding(AppLayout.sideMargin)
            }
            .background(AppColors.appBackground)
            .navigationTitle(Text("How this is calculated", tableName: HealthInsightsText.table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        dismiss()
                    } label: {
                        Text("Done", tableName: HealthInsightsText.table)
                    }
                }
            }
        }
    }
}

struct HealthAgeExplanationSheet: View {
    var body: some View {
        HealthInsightsExplanationSheet {
            Text("Health age starts from your age and adds or takes away years for four factors: weight, activity, diet quality and water. Together they move it at most 8 years down or 12 years up, and it never goes below 18.", tableName: HealthInsightsText.table)
            Text("Weight uses your BMI from your latest weigh-in and your height. When your BMI is 25 or more and you have logged body fat, body fat is used instead if it gives fewer years.", tableName: HealthInsightsText.table)
            Text("Activity uses your workout minutes or your daily steps over the last 28 days, whichever counts for more. Without either, the activity level in your profile is used. Logs that show less movement than your activity level add at most 1 year to it, because few people log every bit of movement.", tableName: HealthInsightsText.table)
            Text(verbatim: CalculationMethodsText.string("health_age_outside_workouts"))
            Text("Diet quality uses your diet quality score over the last 28 days once at least 5 days are scored. A score of 50 changes nothing, 100 takes off 3 years and 0 adds 3.", tableName: HealthInsightsText.table)
            Text("Water compares your average intake on days you logged water with your daily goal, once at least 7 days have water. It moves the estimate by half a year at most.", tableName: HealthInsightsText.table)
            Text("Since you started shows how much of the estimate your weight change since your first weigh-in explains.", tableName: HealthInsightsText.table)
            Text("The years are rounded readings of large population studies on body weight, activity, steps and eating patterns. They describe groups of people, not you, and leave out much else, such as sleep and family history.", tableName: HealthInsightsText.table)
                .foregroundStyle(.secondary)
        }
    }
}

// MARK: - Diet quality

/// The Diet quality card. Follows the selected Progress window; scores off the main actor.
struct DietQualitySection: View {
    let dateRange: ClosedRange<Date>
    @AppStorage(HealthInsightsSettings.showDietQualityScoreKey) private var showDietQualityScore = true
    @Environment(FoodStore.self) private var foodStore
    @State private var result: DietQualityPeriodResult?
    @State private var resultKey: String?
    @State private var showsExplanation = false

    private var taskKey: String {
        "\(dateRange.lowerBound.timeIntervalSince1970)|\(dateRange.upperBound.timeIntervalSince1970)|\(foodStore.loggedRevision)"
    }

    var body: some View {
        if showDietQualityScore {
            card
                .padding(.horizontal)
                .task(id: taskKey) {
                    let key = taskKey
                    let range = dateRange
                    let calendar = Calendar.current
                    await Task.yield()
                    let foods = HealthInsightsSnapshot.foods(foodStore.loggedEntries, in: range, calendar: calendar)
                    let scored = await Task.detached(priority: .userInitiated) {
                        DietQualityScorer.scorePeriod(HealthInsightsInputs.dietDays(foods, in: range, calendar: calendar))
                    }.value
                    guard !Task.isCancelled else { return }
                    result = scored
                    resultKey = key
                }
                .sheet(isPresented: $showsExplanation) { DietQualityExplanationSheet() }
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 12) {
            AppCardHeader(title: String(localized: "Diet quality", table: HealthInsightsText.table))

            if let result {
                content(result)
                    .opacity(resultKey == taskKey ? 1 : 0.45)
            } else {
                ProgressView()
                    .tint(AppColors.calorie)
                    .frame(maxWidth: .infinity, minHeight: 60)
            }

            Text("Scored from the nutrients in your logged food against general dietary guidelines. Days under 500 kcal or without nutrient detail are left out.", tableName: HealthInsightsText.table)
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            HealthInsightsExplanationButton { showsExplanation = true }
        }
        .appCard()
        .accessibilityIdentifier("progress.dietQuality")
    }

    @ViewBuilder
    private func content(_ result: DietQualityPeriodResult) -> some View {
        if let summary = result.summary {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(summary.rounded.formatted())
                        .font(.system(size: 52, weight: .heavy, design: .rounded))
                        .foregroundStyle(AppColors.calorie)
                        .monospacedDigit()
                    Text("out of 100", tableName: HealthInsightsText.table)
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                    Spacer(minLength: 8)
                    AppStatusTag(text: HealthInsightsText.title(of: summary.grade), color: AppColors.calorie)
                }
                .accessibilityElement(children: .combine)

                Text(verbatim: HealthInsightsText.scoredDays(result.scoredDays))
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)

                ForEach(DietQualityComponent.allCases, id: \.self) { component in
                    if let score = summary.components[component] {
                        DietQualityComponentBar(component: component, score: score)
                    }
                }

                if let lowest = summary.lowest {
                    let name = HealthInsightsText.title(of: lowest)
                    Text(verbatim: String(localized: "Furthest from its guideline: \(name)", table: HealthInsightsText.table))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                }
            }
        } else {
            AppEmptyState(
                systemImage: "fork.knife",
                color: AppColors.food,
                title: String(localized: "Log at least 3 days with nutrition detail to see a score.", table: HealthInsightsText.table)
            )
        }
    }
}

private struct DietQualityComponentBar: View {
    let component: DietQualityComponent
    /// 0 to 1.
    let score: Double

    var body: some View {
        let value = HealthInsightsFormat.wholePercent(score)
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline) {
                Text(verbatim: HealthInsightsText.title(of: component))
                Spacer(minLength: 8)
                Text(verbatim: value)
                    .fontWeight(.bold)
                    .monospacedDigit()
            }
            .font(.system(.subheadline, design: .rounded))
            SlantedProgressBar(
                progress: HealthInsightsMath.clamp01(score), colors: [AppColors.calorie], height: 6, count: 20,
                glows: false, track: Color.primary.opacity(0.1)
            )
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: HealthInsightsText.title(of: component)))
        .accessibilityValue(Text(verbatim: value))
    }
}

struct DietQualityExplanationSheet: View {
    var body: some View {
        HealthInsightsExplanationSheet {
            let coverage = HealthInsightsFormat.percent(0.6)
            Text(verbatim: String(localized: "Each day with at least 500 kcal logged is scored from 0 to 100. Amounts are compared per 1,000 kcal, so a partly logged day is not marked down for what is missing. A nutrient is used only when the foods that carry it make up at least \(coverage) of the day's calories.", table: HealthInsightsText.table))
            ForEach(DietQualityComponent.allCases, id: \.self) { component in
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: HealthInsightsText.title(of: component))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    Text(verbatim: HealthInsightsText.guideline(of: component))
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                .accessibilityElement(children: .combine)
            }
            Text("A day needs at least 50 of the 100 points to be judged. A period's score is the average of its scored days and needs at least 3 of them. 80 and above is Excellent, 60 to 79 Good, 40 to 59 Fair and below 40 Needs work.", tableName: HealthInsightsText.table)
            Text("The standards come from the HEI-2020 scoring standards of the USDA and NCI, the Dietary Guidelines for Americans and the FDA Daily Values. The score is not the HEI itself, which counts servings of food groups that a food diary does not record.", tableName: HealthInsightsText.table)
                .foregroundStyle(.secondary)
        }
    }
}

// MARK: - Settings

/// The two switches in Settings › App Settings.
struct HealthInsightsSettingsRows: View {
    @AppStorage(HealthInsightsSettings.showHealthAgeKey) private var showHealthAge = true
    @AppStorage(HealthInsightsSettings.showDietQualityScoreKey) private var showDietQualityScore = true

    var body: some View {
        Toggle(isOn: $showHealthAge) {
            row(
                title: Text("Health age", tableName: HealthInsightsText.table),
                detail: Text("Shows an estimated health age in Progress.", tableName: HealthInsightsText.table),
                icon: "person.crop.circle.badge.clock",
                color: AppColors.body
            )
        }
        .tint(AppColors.calorie)
        .accessibilityIdentifier("settings.showHealthAge")

        Toggle(isOn: $showDietQualityScore) {
            row(
                title: Text("Diet quality score", tableName: HealthInsightsText.table),
                detail: Text("Shows a diet quality score in Progress.", tableName: HealthInsightsText.table),
                icon: "chart.bar.doc.horizontal",
                color: AppColors.food
            )
        }
        .tint(AppColors.calorie)
        .accessibilityIdentifier("settings.showDietQualityScore")
    }

    private func row(title: Text, detail: Text, icon: String, color: Color) -> some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                title
                detail
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: icon)
                .foregroundStyle(color)
        }
        .labelStyle(SettingsLabelStyle())
    }
}