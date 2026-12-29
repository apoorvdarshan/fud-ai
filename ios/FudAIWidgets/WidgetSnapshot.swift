import Foundation

// NOTE: This file is a **duplicate** of calorietracker/Services/WidgetSnapshot.swift.
// The widget extension is a separate target and can't see the main app's sources,
// so we maintain two copies. Keep the struct layout identical or decoding breaks.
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
    var displayCurrentWithUnit: String { "\(displayValue)\(unit)" }
    var displayGoalWithUnit: String { "\(displayGoal)\(unit)" }
    var displayPair: String { "\(displayCurrentWithUnit) / \(displayGoalWithUnit)" }
    var displayRemaining: String {
        String.localizedStringWithFormat(
            NSLocalizedString("%@%@ left", bundle: .main, comment: "Nutrient amount remaining"),
            showsFractions == true ? format(max(0, goal - value)) : Int64(max(0, (goal - value).rounded())).formatted(),
            unit
        )
    }

    func zeroedForToday() -> WidgetNutrientValue {
        WidgetNutrientValue(
            id: id,
            label: label,
            shortLabel: shortLabel,
            unit: unit,
            iconName: iconName,
            value: 0,
            goal: goal,
            showsFractions: showsFractions,
            colorStartHex: colorStartHex,
            colorEndHex: colorEndHex
        )
    }

    private func format(_ amount: Double) -> String {
        guard showsFractions == true else { return "\(Int(amount.rounded()))" }
        return amount.formatted(
            .number.precision(.fractionLength(0...(amount < 1 ? 2 : 1))).rounded(rule: .toNearestOrAwayFromZero)
        )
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
    let homeNutrients: [WidgetNutrientValue]?
    /// Optional for backward compatibility with snapshots written before the
    /// standalone Water widget existed.
    var waterTrackingEnabled: Bool? = nil
    var waterCurrentMl: Int? = nil
    var waterGoalMl: Int? = nil
    var waterUnitRaw: String? = nil
    /// User's theme gradient as raw hex (e.g. 0xFF375F). Optional so snapshots
    /// written by older builds still decode; consumers fall back to Fud Pink.
    var themeStartHex: UInt?
    var themeEndHex: UInt?
    /// Energy display unit ("kcal" or "kj"). Calorie fields stay kilocalories;
    /// views convert for display. Nil in snapshots from older builds (kcal).
    var energyUnitRaw: String? = nil
    /// IDs of the water logs counted in `waterCurrentMl`. A tap on the Water widget's +
    /// button waits in a queue under the ID its log will get, so a queued tap listed here
    /// is already in the total and must not be shown a second time. Nil in older snapshots.
    var waterEntryIDs: [UUID]? = nil
    /// Minutes after midnight the diary's day starts at (#860). Nil means midnight, as in older snapshots.
    var dayStartMinutes: Int? = nil
    /// The own colors of protein, carbs and fat by nutrient ID, for the Watch's complications.
    /// Nil or a missing one means the usual color, as in older snapshots.
    var macroColorHexes: [String: UInt]? = nil
    /// The nutrients of the Nutrients widget, in order. Nil in older snapshots.
    var widgetNutrients: [WidgetNutrientValue]? = nil
    var fastingWindow: DateInterval? = nil

    private static let productionAppGroupID = "group.com.apoorvdarshan.calorietracker"
    private static let debugAppGroupID = "group.com.apoorvdarshan.calorietracker.debug"
    private static let key = "widget_snapshot_v1"
    private static let fileName = "widget_snapshot_v1.json"

    private static func localized(_ key: String) -> String {
        NSLocalizedString(key, bundle: .main, comment: "Widget placeholder nutrient name")
    }

    static var appGroupID: String {
        if let configured = Bundle.main.object(forInfoDictionaryKey: "AppGroupIdentifier") as? String,
           !configured.isEmpty,
           !configured.contains("$(") {
            return configured
        }
        return Bundle.main.bundleIdentifier?.contains(".debug") == true
            ? debugAppGroupID
            : productionAppGroupID
    }

    static var sharedDefaults: UserDefaults? {
        UserDefaults(suiteName: appGroupID)
    }

    private static var snapshotDirectoryURL: URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroupID)?
            .appendingPathComponent("Library/Application Support/FudAIWidgets", isDirectory: true)
    }

    private static var snapshotFileURL: URL? {
        snapshotDirectoryURL?.appendingPathComponent(fileName, isDirectory: false)
    }

    private static func storedData() -> Data? {
        if let fileURL = snapshotFileURL,
           let data = try? Data(contentsOf: fileURL) {
            return data
        }
        return sharedDefaults?.data(forKey: key)
    }

    static func read() -> WidgetSnapshot? {
        guard let data = storedData(),
              let snapshot = try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
        else { return nil }
        // If the snapshot's dayStart is not today, zero today's totals but preserve
        // the user's saved goals and selected home nutrients. This avoids falling
        // back to static placeholder goals before the main app opens after midnight.
        let today = DiaryDay.today(startMinutes: snapshot.dayStartMinutes ?? 0)
        guard Calendar.current.isDate(snapshot.dayStart, inSameDayAs: today) else {
            return snapshot.emptyForToday().addingQueuedWater(on: today)
        }
        return snapshot.addingQueuedWater(on: today)
    }

    /// Taps on the Water widget's + button wait in a queue until the app saves them. The
    /// app's total leaves them out, so the widgets show them on top of it. The widgets only
    /// read the snapshot, so a tap can never overwrite what the app wrote, or the reverse.
    private func addingQueuedWater(on day: Date) -> WidgetSnapshot {
        guard waterIsEnabled else { return self }
        var snapshot = self
        snapshot.waterCurrentMl = waterCurrent + WidgetWaterQuickAdd.pendingMilliliters(
            on: day,
            excluding: Set(waterEntryIDs ?? []),
            dayStartMinutes: dayStartMinutes ?? 0
        )
        return snapshot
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
                WidgetNutrientValue(id: "protein", label: Self.localized("Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: 84, goal: 150),
                WidgetNutrientValue(id: "carbs", label: Self.localized("Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: 132, goal: 220),
                WidgetNutrientValue(id: "fat", label: Self.localized("Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: 42, goal: 70),
                WidgetNutrientValue(id: "fiber", label: Self.localized("Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 18, goal: 30),
            ],
            waterTrackingEnabled: true,
            waterCurrentMl: 1_250,
            waterGoalMl: 2_000,
            widgetNutrients: [
                WidgetNutrientValue(id: "protein", label: Self.localized("Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: 84, goal: 150),
                WidgetNutrientValue(id: "carbs", label: Self.localized("Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: 132, goal: 220),
                WidgetNutrientValue(id: "fat", label: Self.localized("Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: 42, goal: 70),
                WidgetNutrientValue(id: "fiber", label: Self.localized("Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 18, goal: 30),
                WidgetNutrientValue(id: "sugar", label: Self.localized("Sugar"), shortLabel: "S", unit: "g", iconName: "cube.fill", value: 31, goal: 50),
                WidgetNutrientValue(id: "saturatedFat", label: Self.localized("Sat Fat"), shortLabel: "S", unit: "g", iconName: "circle.lefthalf.filled", value: 12, goal: 20),
                WidgetNutrientValue(id: "sodium", label: Self.localized("Sodium"), shortLabel: "S", unit: "mg", iconName: "aqi.medium", value: 1_240, goal: 2_300),
                WidgetNutrientValue(id: "cholesterol", label: Self.localized("Cholesterol"), shortLabel: "C", unit: "mg", iconName: "heart.fill", value: 145, goal: 300),
            ]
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
                WidgetNutrientValue(id: "protein", label: Self.localized("Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: 0, goal: 150),
                WidgetNutrientValue(id: "carbs", label: Self.localized("Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: 0, goal: 220),
                WidgetNutrientValue(id: "fat", label: Self.localized("Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: 0, goal: 70),
                WidgetNutrientValue(id: "fiber", label: Self.localized("Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 0, goal: 30),
            ],
            waterTrackingEnabled: false,
            waterCurrentMl: 0,
            waterGoalMl: 2_000
        )
    }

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

    /// Up to 8 for the Nutrients widget. Until the app has written them, the ones on Home.
    var displayedWidgetNutrients: [WidgetNutrientValue] {
        guard let widgetNutrients, !widgetNutrients.isEmpty else {
            return displayedHomeNutrients.filter { $0.id != "water" }
        }
        return Array(widgetNutrients.prefix(8))
    }

    var primaryHomeNutrient: WidgetNutrientValue {
        displayedHomeNutrients.first ?? defaultHomeNutrients[0]
    }

    var homeNutrientsSummary: String {
        displayedHomeNutrients
            .map { "\($0.summaryLabel)\($0.displayValue)" }
            .joined(separator: " · ")
    }

    func emptyForToday(_ now: Date = Date()) -> WidgetSnapshot {
        WidgetSnapshot(
            date: now,
            dayStart: DiaryDay.today(now: now, startMinutes: dayStartMinutes ?? 0),
            calories: 0,
            calorieGoal: calorieGoal,
            protein: 0,
            proteinGoal: proteinGoal,
            carbs: 0,
            carbsGoal: carbsGoal,
            fat: 0,
            fatGoal: fatGoal,
            homeNutrients: displayedHomeNutrients.map { $0.zeroedForToday() },
            waterTrackingEnabled: waterTrackingEnabled,
            waterCurrentMl: 0,
            waterGoalMl: waterGoalMl,
            waterUnitRaw: waterUnitRaw,
            themeStartHex: themeStartHex,
            themeEndHex: themeEndHex,
            energyUnitRaw: energyUnitRaw,
            dayStartMinutes: dayStartMinutes,
            macroColorHexes: macroColorHexes,
            widgetNutrients: widgetNutrients?.map { $0.zeroedForToday() },
            fastingWindow: fastingWindow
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
    var waterRemaining: Int { max(0, waterGoal - waterCurrent) }
    var waterProgress: Double { min(1, Double(waterCurrent) / Double(waterGoal)) }
    var waterUsesFluidOunces: Bool { waterUnitRaw == "floz" }
    var waterUnitSymbol: String { waterUsesFluidOunces ? "fl oz" : "ml" }
    func waterDisplayValue(_ milliliters: Int) -> String {
        guard waterUsesFluidOunces else { return milliliters.formatted() }
        let ounces = Double(milliliters) / 29.5735295625
        if abs(ounces.rounded() - ounces) < 0.05 { return Int(ounces.rounded()).formatted() }
        return ounces.formatted(.number.precision(.fractionLength(1)))
    }
    var calorieProgress: Double {
        guard calorieGoal > 0 else { return 0 }
        return min(1.0, Double(calories) / Double(calorieGoal))
    }
    var proteinProgress: Double {
        guard proteinGoal > 0 else { return 0 }
        return min(1.0, protein / Double(proteinGoal))
    }
    var carbsProgress: Double {
        guard carbsGoal > 0 else { return 0 }
        return min(1.0, carbs / Double(carbsGoal))
    }
    var fatProgress: Double {
        guard fatGoal > 0 else { return 0 }
        return min(1.0, fat / Double(fatGoal))
    }

    private var defaultHomeNutrients: [WidgetNutrientValue] {
        [
            WidgetNutrientValue(id: "protein", label: Self.localized("Protein"), shortLabel: "P", unit: "g", iconName: "fork.knife", value: protein, goal: Double(proteinGoal)),
            WidgetNutrientValue(id: "carbs", label: Self.localized("Carbs"), shortLabel: "C", unit: "g", iconName: "leaf", value: carbs, goal: Double(carbsGoal)),
            WidgetNutrientValue(id: "fat", label: Self.localized("Fat"), shortLabel: "F", unit: "g", iconName: "drop.fill", value: fat, goal: Double(fatGoal)),
            WidgetNutrientValue(id: "fiber", label: Self.localized("Fiber"), shortLabel: "Fi", unit: "g", iconName: "leaf.fill", value: 0, goal: 30),
        ]
    }

    private var waterHomeNutrient: WidgetNutrientValue {
        let divisor = waterUsesFluidOunces ? 29.5735295625 : 1
        return WidgetNutrientValue(
            id: "water",
            label: Self.localized("Water"),
            shortLabel: "W",
            unit: waterUsesFluidOunces ? " fl oz" : "ml",
            iconName: "drop.fill",
            value: Double(waterCurrent) / divisor,
            goal: Double(waterGoal) / divisor
        )
    }
}

extension WidgetNutrientValue {
    var lockScreenIconName: String {
        switch id {
        case "protein": return "fork.knife"
        case "carbs": return "bolt.fill"
        case "fat": return "drop.fill"
        case "fiber": return "circle.grid.2x2.fill"
        case "folate": return "f.circle.fill"
        default:
            if iconName == "leaf" || iconName == "leaf.fill" {
                return "circle.grid.2x2.fill"
            }
            return iconName
        }
    }

    var summaryLabel: String {
        String(label.prefix(1)).uppercased()
    }
}
