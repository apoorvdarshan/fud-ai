import Foundation
import Testing
@testable import calorietracker

/// Meals planned ahead (#840): which days can be opened, what counts as eaten, and when
/// Apple Health gets it.
@MainActor
struct MealPlanningTests {
    // MARK: - Days

    @Test func plannedFoodStartsAtMidnightInTheLocalTimeZone() throws {
        let india = try calendar("Asia/Kolkata")
        let now = try date(2026, 12, 23, 22, 0, india)
        #expect(!MealPlanning.isPlanned(try date(2026, 12, 23, 23, 59, india), now: now, calendar: india))
        #expect(MealPlanning.isPlanned(try date(2026, 12, 24, 0, 0, india), now: now, calendar: india))
        #expect(!MealPlanning.isPlanned(try date(2026, 12, 22, 9, 0, india), now: now, calendar: india))
        // The same moment is still today further west.
        let newYork = try calendar("America/New_York")
        #expect(!MealPlanning.isPlanned(try date(2026, 12, 24, 0, 0, india), now: now, calendar: newYork))
        // A day of 25 hours ends an hour later.
        let long = try date(2026, 11, 1, 0, 30, newYork)
        #expect(!MealPlanning.isPlanned(long.addingTimeInterval(24 * 3_600), now: long, calendar: newYork))
        #expect(MealPlanning.isPlanned(long.addingTimeInterval(25 * 3_600), now: long, calendar: newYork))
    }

    @Test func dayFourteenOpensAndDayFifteenDoesNot() throws {
        let calendar = try calendar("Europe/Berlin")
        let now = try date(2026, 12, 23, 12, 0, calendar)
        #expect(MealPlanning.canOpen(try date(2020, 1, 1, 12, 0, calendar), now: now, calendar: calendar))
        #expect(MealPlanning.canOpen(try date(2027, 1, 6, 23, 59, calendar), now: now, calendar: calendar))
        #expect(!MealPlanning.canOpen(try date(2027, 1, 7, 0, 0, calendar), now: now, calendar: calendar))

        let dates = MealPlanning.selectableDates(now: now, calendar: calendar)
        #expect(dates.contains(try date(2027, 1, 6, 23, 59, calendar)))
        #expect(!dates.contains(try date(2027, 1, 7, 0, 0, calendar)))
        // An imported food further ahead keeps its own day in the edit screen.
        let imported = try date(2027, 3, 1, 8, 0, calendar)
        #expect(MealPlanning.selectableDates(including: imported, now: now, calendar: calendar).contains(imported))
    }

    @Test func theWeekStripReachesTheLastDayFromAnyWeekday() throws {
        let calendar = try calendar("Asia/Tokyo")
        for offset in 0..<7 {
            let now = try #require(calendar.date(byAdding: .day, value: offset, to: date(2026, 12, 21, 12, 0, calendar)))
            let week = try #require(calendar.dateInterval(of: .weekOfYear, for: now))
            let end = try #require(calendar.date(byAdding: .day, value: 7 * MealPlanning.weeksAhead, to: week.end))
            #expect(MealPlanning.lastDay(now: now, calendar: calendar) < end)
        }
    }

    // MARK: - Copy from Day

    @Test func aCopyToAPlannedDayKeepsItsTimeAndOthersGetTheTimeItIsNow() throws {
        let india = try calendar("Asia/Kolkata")
        let now = try date(2026, 12, 23, 21, 15, india)
        let breakfast = try date(2026, 12, 20, 8, 12, india)
        func copy(to day: Int) throws -> Date {
            MealPlanning.copyDate(of: breakfast, to: try date(2026, 12, day, 0, 0, india), now: now, calendar: india)
        }
        #expect(try copy(to: 24) == date(2026, 12, 24, 8, 12, india))
        #expect(try copy(to: 31) == date(2026, 12, 31, 8, 12, india))
        #expect(try copy(to: 23) == now)
        #expect(try copy(to: 22) == date(2026, 12, 22, 21, 15, india))
    }

    @Test func aTimeTheClocksSkipMovesToTheEndOfTheGap() throws {
        // 2:00 to 3:00 doesn't exist in New York on March 14, 2027.
        let newYork = try calendar("America/New_York")
        let now = try date(2027, 3, 10, 12, 0, newYork)
        let target = try date(2027, 3, 14, 12, 0, newYork)
        func copy(_ hour: Int, _ minute: Int) throws -> Date {
            MealPlanning.copyDate(of: try date(2027, 3, 9, hour, minute, newYork), to: target, now: now, calendar: newYork)
        }
        #expect(try copy(1, 50) == date(2027, 3, 14, 1, 50, newYork))
        #expect(try copy(2, 30) == date(2027, 3, 14, 3, 0, newYork))
        #expect(try copy(3, 10) == date(2027, 3, 14, 3, 10, newYork))
        #expect(try copy(2, 30) < copy(3, 10), "2:30 must not end up behind 3:10")

        // In Santiago the clocks skip the first hour of September 6, 2026.
        let santiago = try calendar("America/Santiago")
        let spring = try date(2026, 9, 6, 12, 0, santiago)
        let late = MealPlanning.copyDate(
            of: try date(2026, 9, 1, 0, 20, santiago), to: spring, now: try date(2026, 9, 2, 12, 0, santiago), calendar: santiago
        )
        #expect(late == santiago.startOfDay(for: spring))
        #expect(santiago.isDate(late, inSameDayAs: spring))

        // 1:30 comes twice on November 1, 2026: still 1:30, and still before 2:10.
        let autumn = try date(2026, 11, 1, 12, 0, newYork)
        let october = try date(2026, 10, 30, 12, 0, newYork)
        let twice = MealPlanning.copyDate(of: try date(2026, 10, 29, 1, 30, newYork), to: autumn, now: october, calendar: newYork)
        let after = MealPlanning.copyDate(of: try date(2026, 10, 29, 2, 10, newYork), to: autumn, now: october, calendar: newYork)
        #expect(newYork.dateComponents([.day, .hour, .minute], from: twice) == DateComponents(day: 1, hour: 1, minute: 30))
        #expect(twice < after)
    }

    @Test func aPlannedDayLooksLikeTheDayItWasCopiedFrom() throws {
        try withStore { store, clock, _ in
            // Meals someone picked themselves, which the time of day alone would not give.
            store.replaceAllEntries([
                food("Eggs", day: -3, hour: 8, clock, meal: .breakfast),
                food("Toast", day: -3, hour: 8, clock, meal: .breakfast),
                food("Late breakfast", day: -3, hour: 14, clock, meal: .breakfast),
                food("Salad", day: -3, hour: 13, clock, meal: .lunch),
                food("Early dinner", day: -3, hour: 12, clock, meal: .dinner),
            ])
            func layout(_ day: Int) -> [String] {
                store.entriesByMeal(for: clock.day(day)).map { group in
                    let foods = group.entries.map { "\($0.name) \(Calendar.current.component(.hour, from: $0.timestamp))" }
                    return "\(group.meal.rawValue): \(foods.joined(separator: ", "))"
                }
            }
            func copyAll(to day: Int) {
                for entry in store.entriesByMeal(for: clock.day(-3)).flatMap(\.entries) {
                    #expect(store.addEntry(entry.copied(to: clock.day(day), now: clock.now)))
                }
            }

            copyAll(to: 2)
            #expect(layout(-3).count == 3)
            #expect(layout(2) == layout(-3))
            #expect(store.plannedEntries.count == 5)

            // Today and past days: the meal and time it is now, for every food.
            let current = MealScheduleSettings.mealType(for: clock.now)
            for day in [0, -1] {
                copyAll(to: day)
                let copies = store.entries(for: clock.day(day))
                #expect(copies.count == 5)
                #expect(copies.allSatisfy { $0.timestamp == clock.day(day) && $0.mealType == current })
            }
        }
    }

    // MARK: - What counts

    @Test func plannedFoodIsLeftOutUntilItsDayComes() throws {
        try withStore { store, clock, _ in
            store.replaceAllEntries([food("Lunch", day: 0, clock), food("Dinner out", day: 1, clock), food("Old", day: -1, clock)])
            #expect(Set(store.loggedEntries.map(\.name)) == ["Lunch", "Old"])
            #expect(store.plannedEntries.map(\.name) == ["Dinner out"])
            #expect(store.entries.count == 3)
            #expect(store.recentEntries(now: clock.now).map(\.name) == ["Lunch", "Old"])
            #expect(store.frequentGroups(now: clock.now).map(\.name).contains("Dinner out") == false)
            // The day itself shows its plan.
            #expect(store.calories(for: clock.day(1)) == 500)

            let revision = store.loggedRevision
            var changes = 0
            store.onEntriesChanged = { changes += 1 }
            store.refreshDay()
            #expect(store.loggedRevision == revision && changes == 0, "nothing to do on the same day")

            clock.now = clock.day(1)
            store.refreshDay()
            #expect(store.loggedRevision != revision && changes == 1, "a new day redraws what is built on the diary")
            #expect(store.loggedEntries.count == 3 && store.plannedEntries.isEmpty)
            #expect(store.recentEntries(now: clock.now).first?.name == "Dinner out")
        }
    }

    @Test func averagesStreakAndLearnedMaintenanceUseWhatWasEaten() throws {
        try withStore { store, clock, _ in
            let eaten = (0...40).map { food("Day \($0)", calories: 2_000, day: -$0, clock) }
            // Meals of a whole day, so it reads as a complete one once it has passed.
            let feast = [8, 13, 19].map { food("Feast", calories: 3_000, day: 1, hour: $0, clock) }
            store.replaceAllEntries(eaten + feast)
            let weights = stride(from: 40, through: 0, by: -2).map { WeightEntry(date: clock.day(-$0), weightKg: 80) }
            let profile = UserProfile.default

            func average() -> Int? {
                let days = ProgressFoodRangeStats.compute(
                    entries: store.loggedEntries, dayCount: 7, endDay: clock.day(1), profile: profile, optionalGoals: OptionalNutrientGoals()
                ).dailyCalories
                return days.map(\.calories).max()
            }
            func streak() -> Int {
                NotificationManager.currentStreak(loggedAt: store.loggedEntries.map(\.timestamp), now: clock.now, calendar: .current)
            }
            func maintenance(_ foods: [FoodEntry]) -> Int? {
                EmpiricalMaintenance.estimate(foods: foods, weights: weights, profile: profile, now: clock.now)?.calories
            }

            #expect(average() == 2_000)
            #expect(streak() == 41)
            #expect(maintenance(store.loggedEntries) == maintenance(eaten))
            let evidence = GoalEvidence.build(
                foods: store.loggedEntries, weights: weights, bodyFatEntries: [], workoutSessions: [], bodyMeasurements: [],
                healthEnergy: [], profile: profile, now: clock.now
            )
            #expect(evidence.dailyNutrition.allSatisfy { $0.calories <= 2_000 })

            clock.now = clock.day(1)
            #expect(average() == 9_000)
            #expect(streak() == 42)
        }
    }

    @Test func aFastHoldsBackFoodEatenNowButNotAPlan() throws {
        try withStore { store, clock, defaults in
            let fast = [FastingSession(startedAt: clock.now.addingTimeInterval(-3_600), goalMinutes: 960)]
            defaults.set(try JSONEncoder().encode(fast), forKey: FastingSettings.sessionsKey)
            #expect(!store.addEntry(food("Snack", day: 0, clock)))
            #expect(store.addEntry(food("Breakfast", day: 1, clock)))
            #expect(store.addEntry(food("Coffee", day: 1, clock)))
            #expect(store.combineIntoMeal(ids: Set(store.entries.map(\.id))) != nil)
        }
    }

    // MARK: - Apple Health

    @Test func plannedFoodReachesHealthOnceWhenItsDayComes() async throws {
        try await withHealth { store, clock, sync, health, _ in
            #expect(store.addEntry(food("Lunch", day: 0, clock)))
            let dinner = food("Dinner", day: 2, clock)
            #expect(store.addEntry(dinner))
            #expect(health.log == ["write Lunch"])
            // Edited before its day: still nothing to write.
            #expect(store.updateEntry(food("Dinner with Ana", day: 2, clock, id: dinner.id)))
            #expect(health.log == ["write Lunch", "delete"])

            clock.now = clock.day(1)
            await sync.writeDueFood()
            #expect(health.log.count == 2, "not a day early")

            clock.now = clock.day(1)
            await sync.writeDueFood()
            await sync.writeDueFood()
            #expect(health.log == ["write Lunch", "delete", "replace Dinner with Ana"])
            #expect(sync.awaitingIDs.isEmpty)
        }
    }

    @Test func foodMovedToALaterDayLeavesHealthAndComesBackThen() async throws {
        try await withHealth { store, clock, sync, health, _ in
            let soup = food("Soup", day: 0, clock)
            #expect(store.addEntry(soup))
            #expect(store.updateEntry(food("Soup", day: 1, clock, id: soup.id)))
            #expect(health.log == ["write Soup", "delete"])
            clock.now = clock.day(1)
            await sync.writeDueFood()
            #expect(health.log == ["write Soup", "delete", "replace Soup"])

            // Brought forward to today instead: written at once and not again on its old day.
            let cake = food("Cake", day: 1, clock)
            #expect(store.addEntry(cake))
            #expect(store.updateEntry(food("Cake", day: 0, clock, id: cake.id)))
            clock.now = clock.day(1)
            await sync.writeDueFood()
            #expect(Array(health.log.dropFirst(3)) == ["update Cake"])
        }
    }

    @Test func deletedPlansNeverReachHealth() async throws {
        try await withHealth { store, clock, sync, health, _ in
            let pizza = food("Pizza", day: 1, clock)
            #expect(store.addEntry(pizza))
            #expect(store.deleteEntry(pizza))
            #expect(sync.awaitingIDs.isEmpty)
            clock.now = clock.day(1)
            await sync.writeDueFood()
            #expect(health.log == ["delete"])
        }
    }

    @Test func aRestoredOrImportedPlanIsWrittenOnItsDay() async throws {
        try await withHealth { store, clock, sync, health, defaults in
            // A backup replaces the saved diary, and the store reads it again without per-entry callbacks.
            let other = FoodStore(observesExternalChanges: false, defaults: defaults)
            other.replaceAllEntries([food("Restored", day: 1, clock), food("Eaten", day: -1, clock)])
            store.reloadFromDefaults()
            store.replaceEntriesFromImport(store.entries + [food("Imported", day: 1, clock), food("Imported today", day: 0, clock)])
            #expect(Set(health.log) == ["delete", "update Eaten", "write Imported today"])

            health.log = []
            clock.now = clock.day(1)
            await sync.writeDueFood()
            #expect(Set(health.log) == ["replace Restored", "replace Imported"])
        }
    }

    @Test func nothingIsWrittenWithHealthOff() async throws {
        try await withHealth { store, clock, sync, health, defaults in
            #expect(store.addEntry(food("Rice", day: 1, clock)))
            defaults.set(false, forKey: "healthKitEnabled")
            clock.now = clock.day(1)
            await sync.writeDueFood()
            // Turned on again later: like other food logged meanwhile, it is not made up for.
            defaults.set(true, forKey: "healthKitEnabled")
            await sync.writeDueFood()
            #expect(health.log.isEmpty)
        }
    }

    @Test func aWriteHealthRefusesIsTriedAgain() async throws {
        try await withHealth { store, clock, sync, health, _ in
            #expect(store.addEntry(food("Rice", day: 1, clock)))
            clock.now = clock.day(1)
            health.accepts = false
            await sync.writeDueFood()
            #expect(sync.entriesToCopy.isEmpty, "the copy of the whole diary leaves it to the retry")
            health.accepts = true
            await sync.writeDueFood()
            await sync.writeDueFood()
            #expect(health.log == ["replace Rice", "replace Rice"])
            #expect(sync.entriesToCopy.map(\.name) == ["Rice"])
        }
    }

    // MARK: - Helpers

    private final class Clock {
        var now: Date
        init() {
            now = Calendar.current.date(bySettingHour: 12, minute: 0, second: 0, of: Date.now) ?? .now
        }
        func day(_ offset: Int) -> Date { Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now }
    }

    private final class HealthLog: FoodHealthWriter {
        var log: [String] = []
        var accepts = true
        func writeNutrition(for entry: FoodEntry) -> Task<Void, Never> {
            log.append("write \(entry.name)")
            return Task {}
        }
        func updateNutrition(for entry: FoodEntry) { log.append("update \(entry.name)") }
        func deleteNutrition(entryID: UUID) { log.append("delete") }
        func replaceNutrition(for entry: FoodEntry) async -> Bool {
            log.append("replace \(entry.name)")
            return accepts
        }
    }

    private func food(_ name: String, calories: Int = 500, day: Int, hour: Int = 12, _ clock: Clock, id: UUID = UUID(), meal: MealType = .lunch) -> FoodEntry {
        let time = Calendar.current.date(bySettingHour: hour, minute: 0, second: 0, of: clock.day(day)) ?? clock.day(day)
        return FoodEntry(id: id, name: name, calories: calories, protein: 20, carbs: 40, fat: 10, timestamp: time, source: .manual, mealType: meal)
    }

    private func withStore(_ body: (FoodStore, Clock, UserDefaults) throws -> Void) throws {
        let suite = "meal-planning-\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let clock = Clock()
        try body(FoodStore(observesExternalChanges: false, defaults: defaults, now: { clock.now }), clock, defaults)
    }

    /// A store connected to Apple Health's stand-in the way the app connects it.
    private func withHealth(
        _ body: (FoodStore, Clock, FoodHealthSync, HealthLog, UserDefaults) async throws -> Void
    ) async throws {
        let suite = "meal-planning-\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: "healthKitEnabled")
        let clock = Clock()
        let store = FoodStore(observesExternalChanges: false, defaults: defaults, now: { clock.now })
        let health = HealthLog()
        let sync = FoodHealthSync(store: store, writer: health, defaults: defaults, now: { clock.now })
        store.onEntriesChanged = { sync.diaryChanged() }
        store.onEntryAdded = { sync.entryAdded($0) }
        store.onEntryUpdated = { sync.entryUpdated($0) }
        store.onEntryDeleted = { sync.entryDeleted($0) }
        try await body(store, clock, sync, health, defaults)
    }

    private func calendar(_ zone: String) throws -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: zone))
        return calendar
    }

    private func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int, _ minute: Int, _ calendar: Calendar) throws -> Date {
        try #require(calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute)))
    }
}
