import Foundation

/// Values for the circular Watch complication. The fasting goal runs independently
/// of the diary day, so an overnight fast continues when calories and water reset.
struct NutritionRingProgress {
    let calories: Double
    let water: Double?
    let fasting: Double?

    init(snapshot: WidgetSnapshot, at date: Date, showFasting: Bool) {
        calories = max(0, snapshot.calorieProgress)
        if snapshot.waterTrackingEnabled == true, let goal = snapshot.waterGoalMl, goal > 0 {
            water = min(1, Double(max(0, snapshot.waterCurrentMl ?? 0)) / Double(goal))
        } else {
            water = nil
        }
        if showFasting, let window = snapshot.fastingWindow, window.duration > 0 {
            fasting = min(1, max(0, date.timeIntervalSince(window.start) / window.duration))
        } else {
            fasting = nil
        }
    }
}
