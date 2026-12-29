import Foundation
import WidgetKit

/// Writes a WidgetSnapshot into the shared App Group container and asks
/// WidgetKit to refresh all timelines. Widgets can't read the main app's
/// private UserDefaults, so any data the widget needs has to go through here.
enum WidgetSnapshotWriter {
    /// Recomputes today's totals from the current FoodStore + ProfileStore and
    /// publishes them to the widget.
    static func publish(foods: [FoodEntry], profile: UserProfile, fastingStore: FastingStore? = nil) {
        let calendar = Calendar.current
        guard let day = calendar.dateInterval(of: .day, for: DiaryDay.today()) else { return }
        // Must be same-day — `timestamp >= day.start` alone would fold future-logged
        // entries (meals planned on tomorrow via the week strip) into today's totals.
        let today = foods.filter { $0.timestamp >= day.start && $0.timestamp < day.end }

        let cal = today.reduce(0) { $0 + $1.calories }
        let p = today.reduce(0) { $0 + $1.protein }
        let c = today.reduce(0) { $0 + $1.carbs }
        let f = today.reduce(0) { $0 + $1.fat }
        let selectedHomeNutrients = HomeTopNutrient.selection(
            from: UserDefaults.standard.string(forKey: HomeTopNutrient.storageKey)
                ?? HomeTopNutrient.storageValue(for: HomeTopNutrient.defaultSelection)
        )
        let widgetNutrients = HomeTopNutrient.widgetSelection(
            from: UserDefaults.standard.string(forKey: HomeTopNutrient.widgetStorageKey) ?? ""
        )
        let nutrientColors = NutrientColors.stored
        let optionalGoals = OptionalNutrientGoals.current
        let theme = AppThemeColor(
            rawValue: UserDefaults.standard.string(forKey: AppThemeColor.storageKey) ?? ""
        ) ?? .defaultColor
        let waterEntries: [WaterEntry] = UserDefaults.standard.data(forKey: WaterSettings.entriesKey)
            .flatMap { try? JSONDecoder().decode([WaterEntry].self, from: $0) } ?? []
        let todaysWater = waterEntries.filter { $0.date >= day.start && $0.date < day.end }
        let waterCurrentMl = todaysWater.reduce(0) { $0 + $1.milliliters }
        let storedWaterGoal = UserDefaults.standard.integer(forKey: WaterSettings.dailyGoalKey)
        let waterGoalMl = storedWaterGoal > 0 ? storedWaterGoal : WaterSettings.defaultDailyGoalMl

        let dayStartMinutes = DiaryDay.startMinutes()

        func value(for nutrient: HomeTopNutrient) -> WidgetNutrientValue {
            nutrientValue(
                for: nutrient, foods: today, profile: profile, optionalGoals: optionalGoals, color: nutrientColors[nutrient]
            )
        }

        let snapshot = WidgetSnapshot(
            date: Date(),
            dayStart: day.start,
            calories: cal,
            calorieGoal: profile.effectiveCalories,
            protein: p,
            proteinGoal: profile.effectiveProtein,
            carbs: c,
            carbsGoal: profile.effectiveCarbs,
            fat: f,
            fatGoal: profile.effectiveFat,
            homeNutrients: selectedHomeNutrients.map(value(for:)),
            waterTrackingEnabled: UserDefaults.standard.bool(forKey: WaterSettings.enabledKey),
            waterCurrentMl: waterCurrentMl,
            waterGoalMl: waterGoalMl,
            waterUnitRaw: UserDefaults.standard.string(forKey: WaterSettings.unitKey) ?? WaterUnit.defaultUnit.rawValue,
            themeStartHex: theme.startHex,
            themeEndHex: theme.endHex,
            energyUnitRaw: EnergyUnit.current.rawValue,
            // The widgets add water taps still waiting in their queue to this total, and
            // use these IDs to skip a tap that has already been saved here.
            waterEntryIDs: todaysWater.map(\.id),
            dayStartMinutes: dayStartMinutes > 0 ? dayStartMinutes : nil,
            macroColorHexes: macroColorHexes(nutrientColors),
            widgetNutrients: widgetNutrients.map(value(for:)),
            fastingWindow: activeFastingWindow(store: fastingStore)
        )

        if WidgetSnapshot.read() != snapshot {
            WidgetSnapshot.write(snapshot)
            WidgetCenter.shared.reloadAllTimelines()
        }
        WatchSnapshotSync.shared.send(snapshot)
    }

    static func activeFastingWindow(store: FastingStore? = nil, defaults: UserDefaults = .standard) -> DateInterval? {
        guard defaults.bool(forKey: FastingSettings.enabledKey) else { return nil }
        // Only callers without a live store (such as Siri) need to decode the saved history.
        let active = if let store { store.activeSession } else { FastingStore.persistedActiveSession(defaults: defaults) }
        guard let session = active, session.goalMinutes > 0 else { return nil }
        return DateInterval(start: session.startedAt, end: session.goalDate)
    }

    private static func macroColorHexes(_ colors: NutrientColors) -> [String: UInt]? {
        let hexes = [HomeTopNutrient.protein, .carbs, .fat].reduce(into: [String: UInt]()) { hexes, nutrient in
            hexes[nutrient.rawValue] = colors[nutrient]?.startHex
        }
        return hexes.isEmpty ? nil : hexes
    }

    private static func nutrientValue(
        for nutrient: HomeTopNutrient,
        foods: [FoodEntry],
        profile: UserProfile,
        optionalGoals: OptionalNutrientGoals,
        color: AppThemeColor?
    ) -> WidgetNutrientValue {
        WidgetNutrientValue(
            id: nutrient.rawValue,
            label: nutrient.displayName,
            shortLabel: shortLabel(for: nutrient),
            unit: nutrient.unit,
            iconName: nutrient.iconName,
            value: nutrient.total(in: foods),
            goal: nutrient.goal(for: profile, optionalGoals: optionalGoals),
            showsFractions: nutrient.isPrecise ? true : nil,
            colorStartHex: color?.startHex,
            colorEndHex: color?.endHex
        )
    }

    private static func shortLabel(for nutrient: HomeTopNutrient) -> String {
        switch nutrient {
        // Their first letter would be a B for each of them.
        case .thiamin, .riboflavin, .niacin, .pantothenicAcid, .vitaminB6, .vitaminB12: nutrient.displayName
        default: String(nutrient.displayName.prefix(1)).uppercased()
        }
    }
}
