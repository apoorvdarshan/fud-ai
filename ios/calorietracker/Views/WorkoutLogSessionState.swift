import SwiftUI

/// Ephemeral logger state owned by the Workouts tab so switching between the
/// library and logger does not discard the selected day.
/// Planned and completed workouts remain persisted by `StrengthWorkoutStore`.
@Observable
final class WorkoutLogSessionState {
    var selectedDate = Date.now

    func reset() {
        selectedDate = .now
    }

    /// Moves the diary by whole days while keeping forward swipes bounded by today,
    /// matching the nutrition diary's navigation behavior.
    @discardableResult
    func moveSelectedDay(
        by delta: Int,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Bool {
        guard delta != 0,
              let newDate = calendar.date(byAdding: .day, value: delta, to: selectedDate)
        else { return false }

        if delta > 0 && calendar.startOfDay(for: newDate) > calendar.startOfDay(for: now) {
            return false
        }

        selectedDate = newDate
        return true
    }
}

enum WorkoutLogDaySwipeNavigation {
    static func dayDelta(for translation: CGSize) -> Int? {
        let dx = translation.width
        let dy = translation.height
        guard abs(dx) > 60, abs(dx) > abs(dy) * 1.5 else { return nil }
        return dx < 0 ? 1 : -1
    }
}

/// Reorder mode belongs to the day it was started on. It ends when another
/// day is selected or fewer than two exercises remain, so returning to that
/// day (or adding an exercise back) shows the normal cards instead of
/// silently resuming it.
enum WorkoutLogReorderMode {
    static func retainedDateKey(_ dateKey: String?, selectedDateKey: String, exerciseCount: Int) -> String? {
        guard let dateKey, dateKey == selectedDateKey, exerciseCount > 1 else { return nil }
        return dateKey
    }
}

enum WorkoutLogKeyboardDismissal {
    static func shouldDismiss(at location: CGPoint, cardFrames: [CGRect]) -> Bool {
        guard !cardFrames.isEmpty else { return false }
        return !cardFrames.contains { $0.contains(location) }
    }
}
