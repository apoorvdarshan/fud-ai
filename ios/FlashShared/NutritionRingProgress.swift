import Foundation

nonisolated enum NutritionRingPreset: String, CaseIterable, Sendable {
    case daily
    case nutrition
    case fasting
}

/// Values for the circular Watch complication. The fasting goal runs independently
/// of the diary day, so an overnight fast continues when calories and water reset.
struct NutritionRingProgress {
    enum InnerRing: Equatable {
        case protein(Double)
        case fasting(Double)
    }

    let calories: Double
    let water: Double?
    let inner: InnerRing?

    init(snapshot: WidgetSnapshot, at date: Date, preset: NutritionRingPreset) {
        calories = max(0, snapshot.calorieProgress)
        if snapshot.waterTrackingEnabled == true, let goal = snapshot.waterGoalMl, goal > 0 {
            water = min(1, Double(max(0, snapshot.waterCurrentMl ?? 0)) / Double(goal))
        } else {
            water = nil
        }

        switch preset {
        case .daily:
            inner = nil
        case .nutrition:
            inner = .protein(max(0, snapshot.proteinProgress))
        case .fasting:
            if let window = snapshot.fastingWindow, window.duration > 0 {
                inner = .fasting(min(1, max(0, date.timeIntervalSince(window.start) / window.duration)))
            } else {
                inner = nil
            }
        }
    }
}
