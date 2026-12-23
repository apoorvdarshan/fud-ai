import SwiftUI

// MARK: - Week Day Selector

struct WeekEnergyStrip: View {
    @Binding var selectedDate: Date
    let caloriesForDate: (Date) -> Int
    let calorieGoal: Int
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    /// Two-way scroll position (the visible week's index). Driven programmatically when the selected
    /// day moves to another week, and updated by the user's own paging.
    @State private var scrolledWeek: Int?

    private static let currentWeekIndex = 52 // ~1 year of history
    /// The weeks after the current one hold the days food can be planned on.
    private static let totalWeeks = currentWeekIndex + 1 + MealPlanning.weeksAhead
    /// Lines the current week's page up with the strip.
    private static let currentWeekAnchor = UnitPoint(x: CGFloat(currentWeekIndex) / CGFloat(totalWeeks - 1), y: 0.5)

    private var calendar: Calendar {
        var cal = Calendar.current
        cal.firstWeekday = weekStartsOnMonday ? 2 : 1 // 2 = Monday, 1 = Sunday
        return cal
    }

    private func weekDates(for weekOffset: Int) -> [Date] {
        let cal = calendar
        let today = cal.startOfDay(for: .now)
        // Find start of current week
        let weekday = cal.component(.weekday, from: today)
        let firstWeekday = cal.firstWeekday
        let daysBack = (weekday - firstWeekday + 7) % 7
        let startOfCurrentWeek = cal.date(byAdding: .day, value: -daysBack, to: today)!
        // Offset to the requested week
        let offset = weekOffset - Self.currentWeekIndex
        let startOfWeek = cal.date(byAdding: .weekOfYear, value: offset, to: startOfCurrentWeek)!
        return (0..<7).map { cal.date(byAdding: .day, value: $0, to: startOfWeek)! }
    }

    /// Start of the week (respecting the Mon/Sun setting) containing `date`.
    private func weekStart(for date: Date) -> Date {
        let cal = calendar
        let day = cal.startOfDay(for: date)
        let weekday = cal.component(.weekday, from: day)
        let daysBack = (weekday - cal.firstWeekday + 7) % 7
        return cal.date(byAdding: .day, value: -daysBack, to: day)!
    }

    private func weekIndex(for date: Date) -> Int {
        let cal = calendar
        // Count days between the two WEEK-STARTS (an exact multiple of 7, possibly negative) and
        // divide by 7. Diffing against a mid-week date with `.weekOfYear` truncates and would keep
        // returning the current week for any day in an adjacent week less than 7 days away.
        let days = cal.dateComponents([.day], from: weekStart(for: .now), to: weekStart(for: date)).day ?? 0
        return Self.currentWeekIndex + Int((Double(days) / 7.0).rounded())
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 0) {
                ForEach(0..<Self.totalWeeks, id: \.self) { weekIndex in
                    weekRow(for: weekIndex)
                        .containerRelativeFrame(.horizontal)
                        .id(weekIndex)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        // Seven days share the width, so larger numbers than this would be cut.
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        // Start anchored at the current week so the strip shows it before the first layout pass;
        // `scrolledWeek` then takes over for programmatic + user paging.
        .defaultScrollAnchor(Self.currentWeekAnchor)
        .scrollPosition(id: $scrolledWeek)
        .onAppear {
            if scrolledWeek == nil {
                scrolledWeek = weekIndex(for: selectedDate)
            }
        }
        .onChange(of: weekStartsOnMonday) { _, _ in
            scrolledWeek = Self.currentWeekIndex
        }
        // Follow the selected day when it moves to a different week (e.g. the Home swipe steps
        // across a week boundary), so the strip always shows the highlighted day.
        .onChange(of: selectedDate) { _, newValue in
            let target = weekIndex(for: newValue)
            if scrolledWeek != target {
                withAnimation(.snappy) { scrolledWeek = target }
            }
        }
    }

    private func weekRow(for weekIndex: Int) -> some View {
        let dates = weekDates(for: weekIndex)
        return HStack(spacing: 0) {
            ForEach(0..<7, id: \.self) { index in
                dayTile(for: dates[index])
            }
        }
    }

    private func dayTile(for date: Date) -> some View {
        let cal = Calendar.current
        let isSelected = cal.isDate(date, inSameDayAs: selectedDate)
        let isToday = cal.isDateInToday(date)
        // Food can only be planned so far ahead; the days after that stay closed.
        let isOpen = MealPlanning.canOpen(date)

        return Button {
            AppHaptics.impact(.light)
            withAnimation(.snappy(duration: 0.3)) {
                selectedDate = date
            }
        } label: {
            VStack(spacing: 6) {
                Text(date.formatted(.dateTime.weekday(.narrow)))
                    .font(.system(.caption2, design: .rounded, weight: isSelected ? .bold : .medium))
                    .foregroundStyle(isSelected ? AppColors.calorie : .secondary)

                Text(date.formatted(.dateTime.day()))
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(isSelected ? AppColors.onCalorie : (isToday ? AppColors.calorie : .primary))
                    .frame(width: 36, height: 36)
                    .background {
                        if isSelected {
                            Circle().fill(AppColors.calorie)
                        } else if isToday {
                            Circle()
                                .strokeBorder(AppColors.calorie.opacity(0.35), lineWidth: 1.5)
                        }
                    }
            }
            .opacity(isOpen ? 1 : 0.35)
        }
        .disabled(!isOpen)
        .accessibilityLabel(Text(date.formatted(date: .complete, time: .omitted)))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier(isToday ? "home.week.today" : "home.week.day")
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Home Nutrient Cards

enum HomeTopNutrient: String, CaseIterable, Identifiable {
    case protein
    case carbs
    case fat
    case fiber
    case sugar
    case addedSugar
    case saturatedFat
    case cholesterol
    case caffeine
    case sodium
    case potassium
    case transFat
    case calcium
    case iron
    case magnesium
    case zinc
    case vitaminA
    case vitaminC
    case vitaminD
    case vitaminB12
    case vitaminE
    case vitaminK
    case folate
    case omega3
    case creatine
    case betaAlanine
    case lCitrulline
    case lCarnitine
    case lArginine
    case taurine
    case betaine
    case hmb

    static let storageKey = "homeTopNutrients"
    static let defaultSelection: [HomeTopNutrient] = [.protein, .carbs, .fat, .fiber]

    var id: String { rawValue }

    var optionalNutrient: OptionalNutrient? {
        switch self {
        case .fiber: .fiber
        case .sugar: .sugar
        case .addedSugar: .addedSugar
        case .saturatedFat: .saturatedFat
        case .cholesterol: .cholesterol
        case .caffeine: .caffeine
        case .creatine: .creatine
        case .betaAlanine: .betaAlanine
        case .lCitrulline: .lCitrulline
        case .lCarnitine: .lCarnitine
        case .lArginine: .lArginine
        case .taurine: .taurine
        case .betaine: .betaine
        case .hmb: .hmb
        case .sodium: .sodium
        case .potassium: .potassium
        case .transFat: .transFat
        case .calcium: .calcium
        case .iron: .iron
        case .magnesium: .magnesium
        case .zinc: .zinc
        case .vitaminA: .vitaminA
        case .vitaminC: .vitaminC
        case .vitaminD: .vitaminD
        case .vitaminB12: .vitaminB12
        case .vitaminE: .vitaminE
        case .vitaminK: .vitaminK
        case .folate: .folate
        case .omega3: .omega3
        case .protein, .carbs, .fat: nil
        }
    }

    var displayName: String {
        if let optionalNutrient {
            return optionalNutrient.shortDisplayName
        }

        switch self {
        case .protein: return LocalizedDisplayText.text("Protein", polish: "Białko")
        case .carbs: return LocalizedDisplayText.text("Carbs", polish: "Węglowodany")
        case .fat: return LocalizedDisplayText.text("Fat", polish: "Tłuszcz")
        case .fiber, .sugar, .addedSugar, .saturatedFat, .cholesterol, .caffeine, .sodium, .potassium,
             .transFat, .calcium, .iron, .magnesium, .zinc, .vitaminA, .vitaminC, .vitaminD,
             .vitaminB12, .vitaminE, .vitaminK, .folate, .omega3, .creatine, .betaAlanine,
             .lCitrulline, .lCarnitine, .lArginine, .taurine, .betaine, .hmb:
            return optionalNutrient?.shortDisplayName ?? rawValue
        }
    }

    var unit: String {
        if let optionalNutrient {
            return optionalNutrient.unit
        }

        switch self {
        case .protein, .carbs, .fat: return "g"
        case .fiber, .sugar, .addedSugar, .saturatedFat, .cholesterol, .caffeine, .sodium, .potassium,
             .transFat, .calcium, .iron, .magnesium, .zinc, .vitaminA, .vitaminC, .vitaminD,
             .vitaminB12, .vitaminE, .vitaminK, .folate, .omega3, .creatine, .betaAlanine,
             .lCitrulline, .lCarnitine, .lArginine, .taurine, .betaine, .hmb:
            return optionalNutrient?.unit ?? "g"
        }
    }

    var iconName: String {
        if let optionalNutrient {
            return optionalNutrient.iconName
        }

        switch self {
        case .protein: return "fork.knife"
        case .carbs: return "leaf"
        case .fat: return "drop.fill"
        case .fiber, .sugar, .addedSugar, .saturatedFat, .cholesterol, .caffeine, .sodium, .potassium,
             .transFat, .calcium, .iron, .magnesium, .zinc, .vitaminA, .vitaminC, .vitaminD,
             .vitaminB12, .vitaminE, .vitaminK, .folate, .omega3, .creatine, .betaAlanine,
             .lCitrulline, .lCarnitine, .lArginine, .taurine, .betaine, .hmb:
            return optionalNutrient?.iconName ?? "circle"
        }
    }

    func value(from foodStore: FoodStore, on date: Date) -> Double {
        total(in: foodStore.entries(for: date))
    }

    /// Sum this nutrient across an already-fetched day (or range) of entries.
    /// Prefer this in Progress aggregates so we don't re-filter FoodStore per nutrient.
    func total(in entries: [FoodEntry]) -> Double {
        switch self {
        case .protein: entries.reduce(0) { $0 + $1.protein }
        case .carbs: entries.reduce(0) { $0 + $1.carbs }
        case .fat: entries.reduce(0) { $0 + $1.fat }
        case .fiber: entries.reduce(0) { $0 + ($1.fiber ?? 0) }
        case .sugar: entries.reduce(0) { $0 + ($1.sugar ?? 0) }
        case .addedSugar: entries.reduce(0) { $0 + ($1.addedSugar ?? 0) }
        case .saturatedFat: entries.reduce(0) { $0 + ($1.saturatedFat ?? 0) }
        case .cholesterol: entries.reduce(0) { $0 + ($1.cholesterol ?? 0) }
        case .caffeine: entries.reduce(0) { $0 + ($1.caffeine ?? 0) }
        case .creatine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.creatine.rawValue] ?? 0) }
        case .betaAlanine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.betaAlanine.rawValue] ?? 0) }
        case .lCitrulline: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.lCitrulline.rawValue] ?? 0) }
        case .lCarnitine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.lCarnitine.rawValue] ?? 0) }
        case .lArginine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.lArginine.rawValue] ?? 0) }
        case .taurine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.taurine.rawValue] ?? 0) }
        case .betaine: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.betaine.rawValue] ?? 0) }
        case .hmb: entries.reduce(0) { $0 + ($1.supplementalNutrients[SupplementalNutrient.hmb.rawValue] ?? 0) }
        case .sodium: entries.reduce(0) { $0 + ($1.sodium ?? 0) }
        case .potassium: entries.reduce(0) { $0 + ($1.potassium ?? 0) }
        case .transFat: entries.reduce(0) { $0 + ($1.transFat ?? 0) }
        case .calcium: entries.reduce(0) { $0 + ($1.calcium ?? 0) }
        case .iron: entries.reduce(0) { $0 + ($1.iron ?? 0) }
        case .magnesium: entries.reduce(0) { $0 + ($1.magnesium ?? 0) }
        case .zinc: entries.reduce(0) { $0 + ($1.zinc ?? 0) }
        case .vitaminA: entries.reduce(0) { $0 + ($1.vitaminA ?? 0) }
        case .vitaminC: entries.reduce(0) { $0 + ($1.vitaminC ?? 0) }
        case .vitaminD: entries.reduce(0) { $0 + ($1.vitaminD ?? 0) }
        case .vitaminB12: entries.reduce(0) { $0 + ($1.vitaminB12 ?? 0) }
        case .vitaminE: entries.reduce(0) { $0 + ($1.vitaminE ?? 0) }
        case .vitaminK: entries.reduce(0) { $0 + ($1.vitaminK ?? 0) }
        case .folate: entries.reduce(0) { $0 + ($1.folate ?? 0) }
        case .omega3: entries.reduce(0) { $0 + ($1.omega3 ?? 0) }
        }
    }

    func goal(for profile: UserProfile, optionalGoals: OptionalNutrientGoals = .current) -> Double {
        switch self {
        case .protein: return Double(profile.effectiveProtein)
        case .carbs: return Double(profile.effectiveCarbs)
        case .fat: return Double(profile.effectiveFat)
        case .fiber, .sugar, .addedSugar, .saturatedFat, .cholesterol, .caffeine, .sodium, .potassium,
             .transFat, .calcium, .iron, .magnesium, .zinc, .vitaminA, .vitaminC, .vitaminD,
             .vitaminB12, .vitaminE, .vitaminK, .folate, .omega3, .creatine, .betaAlanine,
             .lCitrulline, .lCarnitine, .lArginine, .taurine, .betaine, .hmb:
            guard let optionalNutrient else { return 0 }
            return Double(optionalGoals.goal(for: optionalNutrient))
        }
    }

    static func selection(from rawValue: String) -> [HomeTopNutrient] {
        let parsed = rawValue
            .split(separator: ",")
            .compactMap { HomeTopNutrient(rawValue: String($0)) }

        var selection: [HomeTopNutrient] = []
        for nutrient in parsed {
            guard !selection.contains(nutrient) else { continue }
            selection.append(nutrient)
            if selection.count == 4 { break }
        }
        return selection.isEmpty ? defaultSelection : selection
    }

    static func storageValue(for nutrients: [HomeTopNutrient]) -> String {
        nutrients
            .prefix(4)
            .map(\.rawValue)
            .joined(separator: ",")
    }

    /// Nutrient pillars on Home (water is a separate fixed card when tracking is on).
    static func displayedOnHome(from rawValue: String) -> [HomeTopNutrient] {
        selection(from: rawValue)
    }
}

struct HomeNutrientPickerSheet: View {
    let waterTrackingEnabled: Bool
    @Binding var selectionRawValue: String
    @Environment(\.dismiss) private var dismiss
    @State private var draftSelection: [HomeTopNutrient]

    init(selectionRawValue: Binding<String>, waterTrackingEnabled: Bool) {
        let storedSelection = HomeTopNutrient.selection(from: selectionRawValue.wrappedValue)
        self.waterTrackingEnabled = waterTrackingEnabled
        _selectionRawValue = selectionRawValue
        _draftSelection = State(initialValue: Array(storedSelection.prefix(4)))
    }

    private var selectionLimit: Int { 4 }

    var body: some View {
        NavigationStack {
            List {
                Section("Shown on Home") {
                    ForEach(Array(draftSelection.enumerated()), id: \.element.id) { index, nutrient in
                        HStack(spacing: 12) {
                            Label(nutrient.displayName, systemImage: nutrient.iconName)
                                .foregroundStyle(.primary)
                            Spacer()
                            Text("\(index + 1)")
                                .font(.system(.caption, design: .rounded, weight: .semibold))
                                .foregroundStyle(.secondary)
                        }
                    }

                    if waterTrackingEnabled {
                        HStack(spacing: 12) {
                            Label {
                                Text("Water")
                            } icon: {
                                Image(systemName: "drop.fill").foregroundStyle(AppColors.water)
                            }
                            Spacer()
                            Text("\(draftSelection.count + 1)")
                                .font(.system(.caption, design: .rounded, weight: .semibold))
                                .foregroundStyle(.secondary)
                            Image(systemName: "lock.fill")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        .accessibilityElement(children: .combine)
                        .accessibilityLabel("Water, shown after selected nutrients")
                    }
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    ForEach(HomeTopNutrient.allCases) { nutrient in
                        Button {
                            toggle(nutrient)
                        } label: {
                            HStack(spacing: 12) {
                                Label(nutrient.displayName, systemImage: nutrient.iconName)
                                    .foregroundStyle(.primary)
                                Spacer()
                                if draftSelection.contains(nutrient) {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(AppColors.calorie)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("nutrition.picker.\(nutrient.rawValue)")
                        .accessibilityAddTraits(draftSelection.contains(nutrient) ? .isSelected : [])
                    }
                } header: {
                    Text("Choose 1–4 Nutrients")
                } footer: {
                    if waterTrackingEnabled {
                        Text("Pick one to four nutrients. Water is shown after them while tracking is enabled.")
                    } else {
                        Text("Pick one to four nutrients for the Home summary row.")
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle("Home Nutrients")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }

                ToolbarItem(placement: .topBarLeading) {
                    Button("Reset") {
                        draftSelection = Array(HomeTopNutrient.defaultSelection.prefix(selectionLimit))
                    }
                    .tint(AppColors.calorie)
                }

                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        selectionRawValue = HomeTopNutrient.storageValue(for: draftSelection)
                        dismiss()
                    }
                    .tint(AppColors.calorie)
                    .disabled(draftSelection.isEmpty || draftSelection.count > selectionLimit)
                }
            }
        }
    }

    private func toggle(_ nutrient: HomeTopNutrient) {
        if let index = draftSelection.firstIndex(of: nutrient) {
            guard draftSelection.count > 1 else { return }
            draftSelection.remove(at: index)
        } else if draftSelection.count < selectionLimit {
            draftSelection.append(nutrient)
        } else {
            draftSelection.removeLast()
            draftSelection.append(nutrient)
        }
    }
}

// MARK: - Summary

/// The Home calorie dial's forecast line: "80 kg · Jan 3", or "Holding steady".
struct HomeWeightForecast: Equatable {
    let text: String
    let accessibilityLabel: String
    /// Where recent eating leads, when that is not what the goal is for.
    let isWarning: Bool

    init(_ forecast: WeightPrediction.Forecast, format: WeightForecastFormat) {
        switch forecast.homeLine {
        case let .plan(kg, days):
            let (weight, date) = (format.weight(kg), format.date(daysFromToday: days))
            text = "\(weight) · \(date)"
            accessibilityLabel = String(localized: "Next weight \(weight) around \(date)", table: WeightForecastText.table,
                                        comment: "Home: the forecast's next weight and its date; opens Progress.")
            isWarning = false
        case let .habit(kg, days):
            let (weight, date) = (format.weight(kg), format.date(daysFromToday: days))
            text = "\(weight) · \(date)"
            accessibilityLabel = String(localized: "Recent pace: \(weight) ≈ \(date)", table: WeightForecastText.table,
                                        comment: "Weight forecast: the weight the last three weeks' average calories lead to, and its date.")
            isWarning = forecast.habit.worse
        case .steady:
            text = String(localized: "Holding steady", table: WeightForecastText.table,
                          comment: "Weight forecast: intake matches maintenance.")
            let title = String(localized: "Weight Forecast", table: WeightForecastText.table,
                               comment: "Progress: title of the card predicting future weight.")
            accessibilityLabel = "\(title), \(text)"
            isWarning = false
        }
    }
}

/// Semicircle speedometer-style gauge for total calories — segmented (dashed) accent arc with the
/// calorie count, "Calories" label, and remaining read out in the center.
struct CalorieGauge: View {
    let eaten: Int
    let goal: Int
    let maintenance: Int
    /// Health energy is independent of the full-day maintenance estimate.
    var healthEnergy: HealthDailyEnergy?
    var steps: Int?
    /// Increments when the app is opened; drives the fill-from-zero reveal.
    var launchFillEpoch: Int = 0
    /// Where weight is heading; opens Progress.
    var forecast: HomeWeightForecast? = nil
    var onForecastTap: () -> Void = {}

    private let diameter: CGFloat = 188
    private let lineWidth: CGFloat = 11

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var shownProgress: Double = 0
    @State private var lastEpoch = 0
    // The arc reads its colors from static AppColors accessors and none of the
    // stored inputs change with the theme, so SwiftUI skips this view on theme
    // switches. Observing the setting re-renders it in place (state intact).
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    private var progress: Double {
        goal > 0 ? min(Double(eaten) / Double(goal), 1.0) : 0
    }

    private var shownEaten: Int { energyUnit.displayValue(kcal: eaten) }
    private var shownGoal: Int { energyUnit.displayValue(kcal: goal) }

    private var burn: String? {
        if let total = healthEnergy?.totalCalories, total > 0 {
            return String(localized: "\(energyUnit.number(kcal: total)) burned")
        }
        if let active = healthEnergy?.activeCalories, active > 0 {
            return "\(String(localized: "Active burn")): \(energyUnit.number(kcal: active))"
        }
        return nil
    }

    private var statusText: String {
        guard goal > 0 else { return String(localized: "No goal") }
        if eaten < goal { return String(localized: "\((shownGoal - shownEaten).formatted()) left") }
        if eaten > goal { return String(localized: "\((shownEaten - shownGoal).formatted()) over") }
        return String(localized: "Goal reached")
    }

    /// The dome's numbers carry no unit, so its heading names the unit in use.
    private var heading: String {
        energyUnit == .kj ? String(localized: "Kilojoules") : LocalizedDisplayText.text("Calories")
    }

    private var dashedStroke: StrokeStyle {
        StrokeStyle(lineWidth: lineWidth, lineCap: .butt, dash: [3.5, 5])
    }

    var body: some View {
        ViewThatFits(in: .horizontal) {
            if maintenance > 0 || hasActivity || forecast != nil {
                summaryBesideDial(wrapMaintenance: false)
            }
            if maintenance > 0 { summaryBesideDial(wrapMaintenance: true) }
            VStack(spacing: 12) {
                dial
                if maintenance > 0 { summaryRow { estimates() } }
                if hasActivity { summaryRow { activityValues } }
                if let forecast { forecastRow(forecast) }
            }
        }
        .font(.system(.caption, design: .rounded, weight: .medium))
        .onAppear {
            if lastEpoch != launchFillEpoch { playLaunchFill() } else { shownProgress = progress }
        }
        .onChange(of: launchFillEpoch) { _, _ in playLaunchFill() }
        .onChange(of: progress) { _, newValue in shownProgress = newValue }
    }

    private var dial: some View {
        ZStack(alignment: .top) {
            ZStack {
                Circle()
                    .trim(from: 0.5, to: 1.0)
                    .stroke(Color.primary.opacity(0.1), style: dashedStroke)
                    .padding(lineWidth / 2)
                Circle()
                    .trim(from: 0.5, to: 0.5 + 0.5 * shownProgress)
                    .stroke(AppColors.calorie, style: dashedStroke)
                    .padding(lineWidth / 2)
                    .animation(.spring(response: 0.9, dampingFraction: 0.85), value: shownProgress)
            }
            .frame(width: diameter, height: diameter)
            .frame(height: diameter / 2, alignment: .top)
            .clipped()

            // Crop only the arc. Let the readout grow with Dynamic Type.
            VStack(spacing: 2) {
                Text(heading)
                    .font(.system(.caption, design: .rounded, weight: .semibold))
                    .textCase(.uppercase)
                    .tracking(0.5)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.4)
                    .frame(maxWidth: 82)
                    .dynamicTypeSize(...DynamicTypeSize.xxxLarge)

                Text(shownEaten.formatted())
                    .font(.system(size: 42, weight: .bold, design: .rounded))
                    .foregroundStyle(AppColors.calorie)
                    .contentTransition(.numericText())
                    .animation(.snappy, value: shownEaten)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .frame(maxWidth: 148)

                let goalLabel = "\(String(localized: "Goal")) \(shownGoal.formatted())"
                let status = Text(statusText).fontWeight(.bold)
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 6) {
                        if goal > 0, eaten != goal {
                            Text(goalLabel).foregroundStyle(.secondary)
                            Text(verbatim: "·").foregroundStyle(.secondary)
                        }
                        status
                    }
                    VStack(spacing: 2) {
                        if goal > 0, eaten != goal { Text(goalLabel).foregroundStyle(.secondary) }
                        status
                    }
                }
                .font(.system(.caption, design: .rounded, weight: .semibold))
                .multilineTextAlignment(.center)
                .frame(maxWidth: dynamicTypeSize.isAccessibilitySize ? .infinity : diameter - 40)
            }
            .padding(.top, 21)
        }
        // The largest text gets the card's whole width below the arc.
        .frame(width: dynamicTypeSize.isAccessibilitySize ? nil : diameter)
    }

    private var hasActivity: Bool { burn != nil || steps != nil }

    private func summaryBesideDial(wrapMaintenance: Bool) -> some View {
        HStack(spacing: 12) {
            dial
            VStack(alignment: .leading, spacing: 8) {
                if maintenance > 0 { estimates(wrapMaintenance: wrapMaintenance) }
                if maintenance > 0 && hasActivity { Divider() }
                activityValues
                if let forecast {
                    if maintenance > 0 || hasActivity { Divider() }
                    forecastRow(forecast)
                }
            }
            .fixedSize(horizontal: true, vertical: false)
        }
    }

    @ViewBuilder private func estimates(wrapMaintenance: Bool = false) -> some View {
        let value = energyUnit.number(kcal: maintenance)
        energyValue(String(localized: "Maintenance"), value, symbol: "≈", wrap: wrapMaintenance)
            .accessibilityValue(Text(verbatim: "≈\(value)"))
            .accessibilityIdentifier("home.maintenance")
        if eaten > 0 { balanceValue }
    }

    @ViewBuilder private var activityValues: some View {
        if let burn {
            activity(burn, icon: "flame.fill")
                .accessibilityIdentifier("home.burn")
        }
        if let steps {
            activity(String(localized: "\(steps) steps"), icon: "figure.walk")
                .accessibilityIdentifier("home.steps")
        }
    }

    private var balanceValue: some View {
        let balance = DailySummaryPolicy.balance(eatenCalories: eaten, burnedCalories: maintenance)
        let (label, symbol) = switch balance.direction {
        case .deficit: (String(localized: "Deficit"), "↘")
        case .surplus: (String(localized: "Surplus"), "↗")
        case .balanced: (String(localized: "Balanced"), "=")
        }
        return energyValue(label, energyUnit.number(kcal: balance.differenceCalories), symbol: symbol)
            .accessibilityIdentifier("home.balance")
    }

    private func energyValue(_ label: String, _ value: String, symbol: String, wrap: Bool = false) -> some View {
        HStack(alignment: wrap ? .firstTextBaseline : .center, spacing: 4) {
            Text(verbatim: symbol)
                .font(.system(.footnote, design: .rounded, weight: .bold))
                .frame(minWidth: 15)
                .foregroundStyle(AppColors.calorie)
                .accessibilityHidden(true)
            Text("\(Text(verbatim: value).fontWeight(.bold).foregroundStyle(.primary))\(wrap ? "\n" : " ")\(label)")
                .monospacedDigit()
                .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(Text(label))
        .accessibilityValue(Text(verbatim: value))
    }

    private func forecastRow(_ forecast: HomeWeightForecast) -> some View {
        Button(action: onForecastTap) {
            HStack(spacing: 4) {
                Image(systemName: "scalemass.fill")
                    .frame(minWidth: 15)
                    .foregroundStyle(forecast.isWarning ? AppColors.warning : AppColors.body)
                Text(verbatim: forecast.text)
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                Image(systemName: "chevron.right")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: forecast.accessibilityLabel))
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("home.weightForecast")
    }

    private func activity(_ text: String, icon: String) -> some View {
        HStack(spacing: 4) {
            Image(systemName: icon).frame(minWidth: 15).foregroundStyle(AppColors.energyBurn).accessibilityHidden(true)
            Text(text).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }

    private func summaryRow<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 24, content: content)
            VStack(spacing: 8, content: content)
        }
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
    }

    /// Snap to empty, then let the arc's implicit .animation spring it up to the
    /// real value on the next runloop tick (so the 0 frame renders first).
    private func playLaunchFill() {
        lastEpoch = launchFillEpoch
        var reset = Transaction()
        reset.disablesAnimations = true
        withTransaction(reset) { shownProgress = 0 }
        DispatchQueue.main.async { shownProgress = progress }
    }
}

/// One nutrient on Home: name and amount, what's left or over, and a slanted-segment bar
/// filling toward the goal.
struct MacroLoadingBar: View {
    let label: String
    let current: Double
    let goal: Double
    let unit: String
    let color: Color
    /// Across both columns, with twice the segments.
    var isWide = false
    /// Increments when the app is opened; drives the fill-from-zero reveal.
    var launchFillEpoch: Int = 0

    @State private var shownProgress: CGFloat = 0
    @State private var lastEpoch = 0

    private var progress: CGFloat {
        goal > 0 ? CGFloat(min(current / goal, 1.0)) : 0
    }

    private var isOver: Bool { goal > 0 && current > goal }

    private var statusText: String {
        guard goal > 0 else { return String(localized: "No goal") }
        let difference = goal - current
        if abs(difference) < 0.0001 { return String(localized: "Goal reached") }
        let amount = MacroValueFormatter.grouped(abs(difference))
        return difference > 0 ? String(localized: "\(amount)\(unit) left") : String(localized: "\(amount)\(unit) over")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            // A long name takes the line and moves what's left below it, so neither is cut.
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    amount
                    Spacer(minLength: 2)
                    status
                }
                VStack(alignment: .leading, spacing: 1) {
                    amount
                    status
                }
                .minimumScaleFactor(0.7)
                .fixedSize(horizontal: false, vertical: true)
            }
            .lineLimit(1)

            SlantedProgressBar(
                progress: shownProgress, colors: [color], height: 6, count: isWide ? 21 : 10,
                glows: false, track: Color.primary.opacity(0.1)
            )
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
        .onAppear {
            if lastEpoch != launchFillEpoch { playLaunchFill() } else { shownProgress = progress }
        }
        .onChange(of: launchFillEpoch) { _, _ in playLaunchFill() }
        .onChange(of: progress) { _, newValue in
            withAnimation(.spring(response: 0.8, dampingFraction: 0.78)) { shownProgress = newValue }
        }
    }

    private var amount: some View {
        HStack(alignment: .firstTextBaseline, spacing: 5) {
            Text(LocalizedDisplayText.text(label))
                .font(.system(.caption, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Text(MacroValueFormatter.grouped(current))
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .contentTransition(.numericText())
                .animation(.snappy, value: current)
                .monospacedDigit()
                .layoutPriority(1)
        }
    }

    private var status: some View {
        Text(statusText)
            .font(.system(.caption2, design: .rounded, weight: isOver ? .bold : .medium))
            .foregroundStyle(isOver ? .primary : .secondary)
    }

    private func playLaunchFill() {
        lastEpoch = launchFillEpoch
        shownProgress = 0
        DispatchQueue.main.async {
            withAnimation(.spring(response: 0.9, dampingFraction: 0.85)) { shownProgress = progress }
        }
    }
}

extension MacroValueFormatter {
    /// "1,750", "12.5" or "3,427.2".
    static func grouped(_ value: Double) -> String {
        let whole = value.rounded()
        return abs(whole - value) < 0.0001 ? Int(whole).formatted() : value.formatted(.number.precision(.fractionLength(1)))
    }
}

// MARK: - Diary

/// A meal's icon and name above its foods, with room for its buttons beside the name and its totals below.
struct MealTitle<Actions: View, Totals: View>: View {
    let meal: MealType
    @ViewBuilder var actions: Actions
    @ViewBuilder var totals: Totals
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        HStack(alignment: dynamicTypeSize.isAccessibilitySize ? .top : .center, spacing: 10) {
            AppIconTile(meal.icon, color: AppColors.food)
            VStack(alignment: .leading, spacing: 1) {
                if dynamicTypeSize.isAccessibilitySize {
                    name
                    totals
                    HStack(spacing: 12) { actions }
                        .padding(.vertical, 10)
                } else {
                    HStack(spacing: 4) {
                        name.layoutPriority(1)
                        // At the end of the line, so Share is in the same place for every meal.
                        Spacer(minLength: 0)
                        actions
                    }
                    totals
                }
            }
        }
        .textCase(nil)
    }

    private var name: some View {
        Text(meal.displayName)
            .font(.system(.title3, design: .rounded, weight: .bold))
            // Color.primary, because a list header dims the plain .primary.
            .foregroundStyle(Color.primary)
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .accessibilityAddTraits(.isHeader)
            .accessibilityIdentifier("home.meal.title")
    }
}

/// Sort and Share beside a meal's name: grey, 44 pt to tap, and no taller than the name.
struct MealActionLabel: ViewModifier {
    func body(content: Content) -> some View {
        content
            .foregroundStyle(Color.secondary)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
            .padding(.vertical, -10)
    }
}

extension MealTitle where Actions == EmptyView, Totals == EmptyView {
    init(meal: MealType) { self.init(meal: meal) {} totals: {} }
}

/// The column a photo, an emoji or an icon tile stands in, so every diary row's text starts at the same place.
enum DiaryRowLayout {
    static let iconColumn: CGFloat = 52
    static let spacing: CGFloat = 12
    static var textStart: CGFloat { iconColumn + spacing }
    /// Lines the diary up with the date and the summary card above it.
    static let insets = EdgeInsets(top: 10, leading: 16, bottom: 10, trailing: 16)
    /// Free space at the end of a row on Home, where the floating buttons hang over the diary.
    static let actionClearance: CGFloat = 54
}

/// Water and fasts in the diary: an icon the size of a photo, a name, and the amount where a food shows its calories.
struct DiaryIconRow<Extra: View>: View {
    let systemImage: String
    let color: Color
    let title: Text
    let value: String
    var detail: String?
    @ViewBuilder var extra: Extra

    var body: some View {
        HStack(spacing: DiaryRowLayout.spacing) {
            Image(systemName: systemImage)
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(color)
                .frame(width: DiaryRowLayout.iconColumn, height: DiaryRowLayout.iconColumn)
                .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                title.font(.system(.body, design: .rounded, weight: .medium))
                if let detail {
                    ViewThatFits(in: .horizontal) {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            amount
                            Text(verbatim: "·").foregroundStyle(.tertiary)
                            note(detail)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            amount
                            note(detail)
                        }
                    }
                } else {
                    amount
                }
                extra
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var amount: some View {
        Text(verbatim: value)
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .monospacedDigit()
    }

    private func note(_ detail: String) -> some View {
        Text(verbatim: detail)
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
    }
}

extension DiaryIconRow where Extra == EmptyView {
    init(systemImage: String, color: Color, title: Text, value: String, detail: String? = nil) {
        self.init(systemImage: systemImage, color: color, title: title, value: value, detail: detail) {}
    }
}
