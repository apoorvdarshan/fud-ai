import Foundation
import Testing
@testable import calorietracker

struct MealLogTimeTests {
    @Test func timeChangesFollowTheScheduleUntilManuallyOverridden() throws {
        var schedule = MealSchedule.defaults
        schedule.dinnerStartMinutes = 16 * 60 + 30
        let before = try #require(Calendar.current.date(from: DateComponents(year: 2026, month: 1, day: 15, hour: 16, minute: 29)))
        let after = before.addingTimeInterval(60)
        #expect(schedule.mealType(for: before, overridingWith: nil) == .lunch)
        #expect(schedule.mealType(for: after, overridingWith: nil) == .dinner)
        #expect(schedule.mealType(for: after, overridingWith: .snack) == .snack)
    }
}
