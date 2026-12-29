import Foundation

/// One user-selected Home nutrient (protein/carbs/fat/fiber by default, editable
/// in the iPhone app). Mirror of the phone's WidgetNutrientValue — keep in sync.
struct WidgetNutrientValue: Codable, Equatable, Identifiable {
    let id: String
    let label: String
    let shortLabel: String
    let unit: String
    let iconName: String
    let value: Double
    let goal: Double
    /// The amounts are small enough to need decimals, such as 0.46 mg. Nil in older snapshots.
    var showsFractions: Bool? = nil
    /// The nutrient's own color as raw hex. Nil means the theme color, as in older snapshots.
    var colorStartHex: UInt? = nil
    var colorEndHex: UInt? = nil

    var progress: Double {
        guard goal > 0 else { return 0 }
        return min(1.0, value / goal)
    }

    var displayValue: String { format(value) }
    var displayGoal: String { format(goal) }

    func zeroedForToday() -> WidgetNutrientValue {
        WidgetNutrientValue(
            id: id, label: label, shortLabel: shortLabel, unit: unit,
            iconName: iconName, value: 0, goal: goal, showsFractions: showsFractions,
            colorStartHex: colorStartHex, colorEndHex: colorEndHex
        )
    }

    private func format(_ value: Double) -> String {
        if showsFractions == true {
            return value.formatted(
                .number.precision(.fractionLength(0...(value < 1 ? 2 : 1))).rounded(rule: .toNearestOrAwayFromZero)
            )
        }
        if abs(value.rounded() - value) < 0.0001 {
            return "\(Int(value.rounded()))"
        }
        return String(format: "%.1f", value)
    }
}

struct WidgetSnapshot: Codable, Equatable {
    let date: Date
    let dayStart: Date
    let calories: Int
    let calorieGoal: Int
    let protein: Double
    let proteinGoal: Int
    let carbs: Double
    let carbsGoal: Int
    let fat: Double
    let fatGoal: Int
    /// The user's 4 selected Home nutrients. Optional — snapshots from older
    /// iPhone builds lack it; fall back to the legacy protein/carbs/fat fields.
    var homeNutrients: [WidgetNutrientValue]?
    /// Optional for backward compatibility with snapshots written before
    /// water tracking was available on Apple Watch.
    var waterTrackingEnabled: Bool? = nil
    var waterCurrentMl: Int? = nil
    var waterGoalMl: Int? = nil
    var waterUnitRaw: String? = nil
    /// User's theme gradient as raw hex (e.g. 0xFF375F). Fud Pink when absent.
    var themeStartHex: UInt?
    var themeEndHex: UInt?
    /// Energy display unit ("kcal" or "kj"). Calorie fields stay kilocalories;
    /// views convert for display. Nil in snapshots from older builds (kcal).
    var energyUnitRaw: String? = nil
    /// Minutes after midnight the diary's day starts at (#860). Nil means midnight, as in older snapshots.
    var dayStartMinutes: Int? = nil
    /// The own colors of protein, carbs and fat by nutrient ID, for the Watch's complications.
    /// Nil or a missing one means the usual color, as in older snapshots.
    var macroColorHexes: [String: UInt]? = nil
    var fastingWindow: DateInterval? = nil

    static var appGroupID: String {
        Bundle.main.object(forInfoDictionaryKey: "AppGroupIdentifier") as? String
            ?? "group.com.apoorvdarshan.calorietracker"
    }

    static let watchPayloadKey = "widget_snapshot_data_v1"
    private static let key = "widget_snapshot_v1"

    static var sharedDefaults: UserDefaults? {
        UserDefaults(suiteName: appGroupID)
    }

    static func read() -> WidgetSnapshot? {
        guard let data = sharedDefaults?.data(forKey: key),
              let snapshot = try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
        else { return nil }

        return snapshot.normalizedForToday()
    }

    func normalizedForToday(_ now: Date = Date()) -> WidgetSnapshot {
        let today = DiaryDay.today(now: now, startMinutes: dayStartMinutes ?? 0)
        guard Calendar.current.isDate(dayStart, inSameDayAs: today) else {
            return zeroedForToday(now)
        }
        return self
    }

    private func zeroedForToday(_ now: Date) -> WidgetSnapshot {
        let today = DiaryDay.today(now: now, startMinutes: dayStartMinutes ?? 0)
        // New day: reset progress to zero but keep the user's goals, nutrient
        // selection, and theme so the Watch doesn't fall back to defaults.
        return WidgetSnapshot(
            date: now,
            dayStart: today,
            calories: 0, calorieGoal: calorieGoal,
            protein: 0, proteinGoal: proteinGoal,
            carbs: 0, carbsGoal: carbsGoal,
            fat: 0, fatGoal: fatGoal,
            homeNutrients: homeNutrients?.map { $0.zeroedForToday() },
            waterTrackingEnabled: waterTrackingEnabled,
            waterCurrentMl: 0,
            waterGoalMl: waterGoalMl,
            waterUnitRaw: waterUnitRaw,
            themeStartHex: themeStartHex,
            themeEndHex: themeEndHex,
            energyUnitRaw: energyUnitRaw,
            dayStartMinutes: dayStartMinutes,
            macroColorHexes: macroColorHexes,
            fastingWindow: fastingWindow
        )
    }

    static func write(_ snapshot: WidgetSnapshot) {
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        sharedDefaults?.set(data, forKey: key)
    }

    static func decodePayload(_ data: Data) -> WidgetSnapshot? {
        try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
    }

    static var placeholder: WidgetSnapshot {
        let now = Date()
        return WidgetSnapshot(
            date: now,
            dayStart: Calendar.current.startOfDay(for: now),
            calories: 1247, calorieGoal: 2000,
            protein: 84, proteinGoal: 150,
            carbs: 132, carbsGoal: 220,
            fat: 42, fatGoal: 70,
            homeNutrients: [
                WidgetNutrientValue(id: "protein", label: String(localized: "Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: 84, goal: 150),
                WidgetNutrientValue(id: "carbs", label: String(localized: "Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: 132, goal: 220),
                WidgetNutrientValue(id: "fat", label: String(localized: "Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: 42, goal: 70),
                WidgetNutrientValue(id: "fiber", label: String(localized: "Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 18, goal: 30),
            ],
            waterTrackingEnabled: true,
            waterCurrentMl: 1_250,
            waterGoalMl: 2_000,
            waterUnitRaw: "ml",
            fastingWindow: DateInterval(start: now.addingTimeInterval(-4 * 3600), duration: 16 * 3600)
        )
    }

    static var empty: WidgetSnapshot {
        let now = Date()
        return WidgetSnapshot(
            date: now,
            dayStart: Calendar.current.startOfDay(for: now),
            calories: 0, calorieGoal: 2000,
            protein: 0, proteinGoal: 150,
            carbs: 0, carbsGoal: 220,
            fat: 0, fatGoal: 70,
            homeNutrients: [
                WidgetNutrientValue(id: "protein", label: String(localized: "Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: 0, goal: 150),
                WidgetNutrientValue(id: "carbs", label: String(localized: "Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: 0, goal: 220),
                WidgetNutrientValue(id: "fat", label: String(localized: "Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: 0, goal: 70),
                WidgetNutrientValue(id: "fiber", label: String(localized: "Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 0, goal: 30),
            ]
        )
    }

    /// Nutrient pillars on watch: 4 slots — all saved choices, or the first 3 plus Water.
    var displayedHomeNutrients: [WidgetNutrientValue] {
        let selected = homeNutrients?.filter { !$0.id.isEmpty && $0.id != "water" } ?? []
        var merged: [WidgetNutrientValue] = []
        for nutrient in selected.isEmpty ? defaultHomeNutrients : selected {
            guard !merged.contains(where: { $0.id == nutrient.id }) else { continue }
            merged.append(nutrient)
            if merged.count == (waterIsEnabled ? 3 : 4) { break }
        }
        if waterIsEnabled { merged.append(waterHomeNutrient) }
        return merged
    }

    private var defaultHomeNutrients: [WidgetNutrientValue] {
        [
            WidgetNutrientValue(id: "protein", label: String(localized: "Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: protein, goal: Double(proteinGoal)),
            WidgetNutrientValue(id: "carbs", label: String(localized: "Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: carbs, goal: Double(carbsGoal)),
            WidgetNutrientValue(id: "fat", label: String(localized: "Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: fat, goal: Double(fatGoal)),
            WidgetNutrientValue(id: "fiber", label: String(localized: "Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 0, goal: 30),
        ]
    }

    private var waterHomeNutrient: WidgetNutrientValue {
        let usesFluidOunces = waterUnitRaw == "floz"
        let divisor = usesFluidOunces ? 29.5735295625 : 1
        return WidgetNutrientValue(
            id: "water",
            label: String(localized: "Water"),
            shortLabel: "W",
            unit: usesFluidOunces ? " fl oz" : "ml",
            iconName: "drop.fill",
            value: Double(waterCurrent) / divisor,
            goal: Double(waterGoal) / divisor
        )
    }

    var caloriesRemaining: Int { max(0, calorieGoal - calories) }
    var usesKilojoules: Bool { energyUnitRaw == "kj" }
    /// Whole display units for a stored kcal amount (1 kcal = 4.184 kJ).
    func energyValue(_ kcal: Int) -> Int {
        usesKilojoules ? Int((Double(kcal) * 4.184).rounded()) : kcal
    }
    var displayCalories: Int { energyValue(calories) }
    var displayCalorieGoal: Int { energyValue(calorieGoal) }
    /// Goal minus eaten in display units, so "eaten / goal · left" always adds up.
    var displayCaloriesRemaining: Int { max(0, displayCalorieGoal - displayCalories) }
    var proteinRemaining: Double { max(0, Double(proteinGoal) - protein) }
    var carbsRemaining: Double { max(0, Double(carbsGoal) - carbs) }
    var fatRemaining: Double { max(0, Double(fatGoal) - fat) }
    var waterIsEnabled: Bool { waterTrackingEnabled ?? false }
    var waterCurrent: Int { max(0, waterCurrentMl ?? 0) }
    var waterGoal: Int { max(1, waterGoalMl ?? 2_000) }
    var waterProgress: Double { min(1, Double(waterCurrent) / Double(waterGoal)) }

    var waterUnitSymbol: String {
        waterUnitRaw == "floz" ? "fl oz" : "mL"
    }

    func waterDisplayValue(_ milliliters: Int) -> String {
        guard waterUnitRaw == "floz" else { return "\(milliliters)" }
        let ounces = Double(milliliters) / 29.5735295625
        if abs(ounces.rounded() - ounces) < 0.05 {
            return "\(Int(ounces.rounded()))"
        }
        return String(format: "%.1f", ounces)
    }

    var calorieProgress: Double {
        progress(value: Double(calories), goal: calorieGoal)
    }

    var proteinProgress: Double {
        progress(value: protein, goal: proteinGoal)
    }

    var carbsProgress: Double {
        progress(value: carbs, goal: carbsGoal)
    }

    var fatProgress: Double {
        progress(value: fat, goal: fatGoal)
    }

    private func progress(value: Double, goal: Int) -> Double {
        guard goal > 0 else { return 0 }
        return min(1.0, value / Double(goal))
    }
}
