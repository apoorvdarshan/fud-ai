import Foundation

nonisolated enum NutritionRingPreset: String, CaseIterable, Sendable {
    case daily
    case nutrition
    case fasting
}

struct NutritionRingTimeline {
    let entries: [NutritionRingProgress]
    let refresh: Date

    init(snapshot: WidgetSnapshot, from now: Date, preset: NutritionRingPreset) {
        let dayStart = snapshot.dayStartMinutes ?? 0
        let reset = DiaryDay.nextStart(after: now, startMinutes: dayStart)
        refresh = min(DiaryDay.widgetRefresh(after: now, startMinutes: dayStart), reset)
        var dates = [now]
        if preset == .fasting, let window = snapshot.fastingWindow, window.end > now {
            // Advance locally between phone updates, including the exact goal time.
            var next = now.addingTimeInterval(5 * 60)
            while next < min(refresh, window.end) {
                dates.append(next)
                next = next.addingTimeInterval(5 * 60)
            }
            if window.end <= refresh { dates.append(window.end) }
        }
        // WidgetKit can delay a reload. Schedule the reset itself, even if there is no fast.
        if refresh == reset, dates.last != reset { dates.append(reset) }
        entries = dates.map { NutritionRingProgress(snapshot: snapshot, at: $0, preset: preset) }
    }
}

/// Values for the circular Watch complication. The fasting goal runs independently
/// of the diary day, so an overnight fast continues when calories and water reset.
struct NutritionRingProgress {
    enum InnerRing: Equatable {
        case protein(Double, colorHex: UInt? = nil)
        case fasting(Double)
    }

    let date: Date
    let calories: Double
    let water: Double?
    let inner: InnerRing?

    init(snapshot: WidgetSnapshot, at date: Date, preset: NutritionRingPreset) {
        self.date = date
        let sameDay = DiaryDay.isToday(snapshot.dayStart, now: date, startMinutes: snapshot.dayStartMinutes ?? 0)
        calories = sameDay ? max(0, snapshot.calorieProgress) : 0
        if snapshot.waterTrackingEnabled == true, let goal = snapshot.waterGoalMl, goal > 0 {
            let current = sameDay ? max(0, snapshot.waterCurrentMl ?? 0) : 0
            water = min(1, Double(current) / Double(goal))
        } else {
            water = nil
        }

        switch preset {
        case .daily:
            inner = nil
        case .nutrition:
            inner = .protein(sameDay ? max(0, snapshot.proteinProgress) : 0, colorHex: snapshot.macroColorHexes?["protein"])
        case .fasting:
            if let window = snapshot.fastingWindow, window.duration > 0 {
                inner = .fasting(min(1, max(0, date.timeIntervalSince(window.start) / window.duration)))
            } else {
                inner = nil
            }
        }
    }
}
