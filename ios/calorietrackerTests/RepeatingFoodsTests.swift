import Foundation
import Testing
@testable import calorietracker

/// Foods that log themselves on a schedule (#805, #816).
@MainActor
struct RepeatingFoodsTests {
    // MARK: - Fixtures

    private static func calendar(_ identifier: String = "America/New_York") -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: identifier)!
        return calendar
    }

    private let calendar = Self.calendar()

    private func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 12, _ minute: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute))!
    }

    private func day(_ year: Int, _ month: Int, _ day: Int) -> RepeatingDay {
        RepeatingDay(year: year, month: month, day: day)!
    }

    private func vitamin(timestamp: Date = .now, mealType: MealType = .breakfast) -> FoodEntry {
        FoodEntry(
            name: "Multivitamin", calories: 5, protein: 0, carbs: 1, fat: 0,
            timestamp: timestamp, imageFilename: "photo.jpg", additionalImageFilenames: ["second.jpg"],
            emoji: "💊", source: .manual, mealType: mealType, vitaminC: 90, vitaminD: 20,
            servingSizeGrams: 2, servingUnitOptions: [ServingUnitOption(unit: "tablet", gramsPerUnit: 2)],
            selectedServingUnit: "tablet", selectedServingQuantity: 1,
            ingredients: [MealIngredient(name: "Tablet", grams: 2, calories: 5, protein: 0, carbs: 1, fat: 0, imageFilename: "ingredient.jpg")]
        )
    }

    private func makeFood(
        weekdays: Set<Int> = RepeatingFoodRules.allWeekdays,
        minute: Int = 8 * 60,
        lastLogged: RepeatingDay,
        skipped: Set<RepeatingDay> = [],
        paused: Bool = false
    ) -> RepeatingFood {
        let id = UUID()
        return RepeatingFood(
            id: id,
            food: RepeatingFoodRules.template(from: vitamin(), id: id, mealType: .breakfast),
            weekdays: weekdays, minuteOfDay: minute, isPaused: paused,
            skippedDays: skipped, lastLoggedDay: lastLogged
        )!
    }

    private func loggedDays(_ plan: RepeatingFoodRules.Plan) -> [RepeatingDay] {
        plan.steps.filter { $0.entry != nil }.map(\.day)
    }

    private func withStores(_ body: (UserDefaults, FoodStore, RepeatingFoodStore, URL) throws -> Void) throws {
        let suite = "RepeatingFoodsTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        let backupDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("RepeatingFoodsTests-\(UUID().uuidString)", isDirectory: true)
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: backupDir)
        }
        let foods = FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backupDir)
        let repeating = RepeatingFoodStore(defaults: defaults, corruptBackupDirectory: backupDir)
        try body(defaults, foods, repeating, backupDir)
    }

    // MARK: - Days

    @Test func dayParsesOnlyRealDays() {
        #expect(RepeatingDay(isoString: "2026-12-15") == day(2026, 12, 15))
        #expect(RepeatingDay(isoString: "2028-02-29") != nil)
        #expect(RepeatingDay(isoString: "2026-02-29") == nil)
        #expect(RepeatingDay(isoString: "2026-13-01") == nil)
        #expect(RepeatingDay(isoString: "2026-1-01") == nil)
        #expect(RepeatingDay(isoString: "") == nil)
        #expect(RepeatingDay(isoString: "yesterday") == nil)
        #expect(RepeatingDay(isoString: "+026-12-15") == nil)
        #expect(day(2026, 12, 15).isoString == "2026-12-15")
        #expect(day(1999, 1, 2).isoString == "1999-01-02")
    }

    @Test func weekdaysCountFromMonday() {
        #expect(day(2026, 12, 14).isoWeekday == 1) // Monday
        #expect(day(2026, 12, 15).isoWeekday == 2)
        #expect(day(2026, 12, 20).isoWeekday == 7) // Sunday
        #expect(day(1970, 1, 1).isoWeekday == 4)   // Thursday
        #expect(day(2026, 12, 31).adding(days: 1) == day(2027, 1, 1))
        #expect(day(2028, 2, 28).adding(days: 1) == day(2028, 2, 29))
    }

    @Test func entryIDDependsOnlyOnFoodAndDay() {
        let foodID = UUID()
        let first = RepeatingFoodRules.entryID(foodID: foodID, day: day(2026, 12, 15))
        #expect(first == RepeatingFoodRules.entryID(foodID: foodID, day: day(2026, 12, 15)))
        #expect(first != RepeatingFoodRules.entryID(foodID: foodID, day: day(2026, 12, 16)))
        #expect(first != RepeatingFoodRules.entryID(foodID: UUID(), day: day(2026, 12, 15)))
    }

    // MARK: - Creation rule

    @Test func creatingBeforeTheTimeLogsTodayOnceTheTimeComes() {
        let now = date(2026, 12, 15, 7, 30)
        let start = RepeatingFoodRules.startingLastLoggedDay(minuteOfDay: 8 * 60, now: now, calendar: calendar)
        #expect(start == day(2026, 12, 14))
        let food = makeFood(lastLogged: start)
        #expect(RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: now, calendar: calendar).steps.isEmpty)

        let plan = RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: date(2026, 12, 15, 8, 0), calendar: calendar)
        #expect(loggedDays(plan) == [day(2026, 12, 15)])
        let entry = try! #require(plan.steps.first?.entry)
        #expect(entry.timestamp == date(2026, 12, 15, 8, 0))
        #expect(entry.id == RepeatingFoodRules.entryID(foodID: food.id, day: day(2026, 12, 15)))
    }

    @Test func creatingAfterTheTimeDoesNotLogASecondCopyToday() {
        let now = date(2026, 12, 15, 9, 0)
        let start = RepeatingFoodRules.startingLastLoggedDay(minuteOfDay: 8 * 60, now: now, calendar: calendar)
        #expect(start == day(2026, 12, 15))
        let food = makeFood(lastLogged: start)
        #expect(RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: date(2026, 12, 15, 23, 59), calendar: calendar).steps.isEmpty)
        let tomorrow = RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: date(2026, 12, 16, 8, 0), calendar: calendar)
        #expect(loggedDays(tomorrow) == [day(2026, 12, 16)])
    }

    @Test func onlyChosenWeekdaysAreLogged() {
        // Mon, Wed, Fri; the week of Monday 14 December.
        let food = makeFood(weekdays: [1, 3, 5], lastLogged: day(2026, 12, 13))
        let plan = RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: date(2026, 12, 20, 23, 0), calendar: calendar)
        #expect(loggedDays(plan) == [day(2026, 12, 14), day(2026, 12, 16), day(2026, 12, 18)])
        #expect(plan.steps.compactMap(\.entry).map(\.mealType) == [.breakfast, .breakfast, .breakfast])
    }

    @Test func aSkippedDayIsLeftOutAndForgottenOncePassed() {
        var foods = [makeFood(lastLogged: day(2026, 12, 14), skipped: [day(2026, 12, 15), day(2026, 12, 20)])]
        var added: [FoodEntry] = []
        let result = RepeatingFoodRules.logDue(&foods, existingEntryIDs: [], now: date(2026, 12, 16, 9, 0), calendar: calendar) {
            added.append($0)
            return true
        }
        #expect(result.added == 1)
        #expect(added.map { RepeatingDay($0.timestamp, calendar: calendar) } == [day(2026, 12, 16)])
        #expect(foods[0].lastLoggedDay == day(2026, 12, 16))
        #expect(foods[0].skippedDays == [day(2026, 12, 20)])
    }

    @Test func pausedFoodsLogNothing() {
        let food = makeFood(lastLogged: day(2026, 12, 1), paused: true)
        let plan = RepeatingFoodRules.plan(for: food, existingEntryIDs: [], now: date(2026, 12, 15, 9, 0), calendar: calendar)
        #expect(plan.steps.isEmpty)
        #expect(plan.lastLoggedDay == day(2026, 12, 1))
    }

    @Test func daysMoreThanThirtyDaysBackAreNeverFilledIn() {
        var foods = [makeFood(lastLogged: day(2026, 6, 1))]
        var days: [RepeatingDay] = []
        RepeatingFoodRules.logDue(&foods, existingEntryIDs: [], now: date(2026, 12, 15, 9, 0), calendar: calendar) {
            days.append(RepeatingDay($0.timestamp, calendar: calendar))
            return true
        }
        #expect(days.count == 31)
        #expect(days.first == day(2026, 11, 15))
        #expect(days.last == day(2026, 12, 15))
        #expect(foods[0].lastLoggedDay == day(2026, 12, 15))

        // A long break with nothing due still moves the last-logged day forward.
        var weekly = [makeFood(weekdays: [1], lastLogged: day(2026, 6, 1))]
        RepeatingFoodRules.logDue(&weekly, existingEntryIDs: [], now: date(2026, 12, 15, 7, 0), calendar: calendar) { _ in true }
        #expect(weekly[0].lastLoggedDay == day(2026, 12, 14))
    }

    @Test func aRefusedSaveStopsThatFoodWhereItWas() {
        var foods = [makeFood(lastLogged: day(2026, 12, 12))]
        var calls = 0
        let result = RepeatingFoodRules.logDue(&foods, existingEntryIDs: [], now: date(2026, 12, 15, 9, 0), calendar: calendar) { _ in
            calls += 1
            return calls == 1
        }
        #expect(result.added == 1)
        #expect(foods[0].lastLoggedDay == day(2026, 12, 13))
    }

    @Test func anEntryAlreadyInTheDiaryIsNotAddedAgain() {
        let food = makeFood(lastLogged: day(2026, 12, 13))
        let existing: Set<UUID> = [RepeatingFoodRules.entryID(foodID: food.id, day: day(2026, 12, 14))]
        var foods = [food]
        var days: [RepeatingDay] = []
        RepeatingFoodRules.logDue(&foods, existingEntryIDs: existing, now: date(2026, 12, 15, 9, 0), calendar: calendar) {
            days.append(RepeatingDay($0.timestamp, calendar: calendar))
            return true
        }
        #expect(days == [day(2026, 12, 15)])
        #expect(foods[0].lastLoggedDay == day(2026, 12, 15))
    }

    @Test func daysAroundMidnight() {
        // A food at 23:59 created at 23:58 logs that same day a minute later.
        let late = makeFood(minute: 23 * 60 + 59, lastLogged: RepeatingFoodRules.startingLastLoggedDay(
            minuteOfDay: 23 * 60 + 59, now: date(2026, 12, 15, 23, 58), calendar: calendar
        ))
        #expect(late.lastLoggedDay == day(2026, 12, 14))
        let atMidnightMinusOne = RepeatingFoodRules.plan(for: late, existingEntryIDs: [], now: date(2026, 12, 15, 23, 59), calendar: calendar)
        #expect(loggedDays(atMidnightMinusOne) == [day(2026, 12, 15)])
        // Just after midnight the 15th is still due, and the 16th is not yet.
        let afterMidnight = RepeatingFoodRules.plan(for: late, existingEntryIDs: [], now: date(2026, 12, 16, 0, 1), calendar: calendar)
        #expect(loggedDays(afterMidnight) == [day(2026, 12, 15)])
        #expect(afterMidnight.steps.first?.entry?.timestamp == date(2026, 12, 15, 23, 59))

        // A food at midnight is due as soon as the day starts.
        let early = makeFood(minute: 0, lastLogged: day(2026, 12, 15))
        let atMidnight = RepeatingFoodRules.plan(for: early, existingEntryIDs: [], now: date(2026, 12, 16, 0, 0), calendar: calendar)
        #expect(loggedDays(atMidnight) == [day(2026, 12, 16)])
        #expect(atMidnight.steps.first?.entry?.timestamp == date(2026, 12, 16, 0, 0))
    }

    @Test func daylightSavingDaysKeepEveryEntryOnItsOwnDay() {
        // New York skips 2:00–3:00 on 8 March 2026 and repeats 1:00–2:00 on 1 November.
        let skippedHour = makeFood(minute: 2 * 60 + 30, lastLogged: day(2026, 3, 6))
        let spring = RepeatingFoodRules.plan(for: skippedHour, existingEntryIDs: [], now: date(2026, 3, 10, 12, 0), calendar: calendar)
        #expect(loggedDays(spring) == [day(2026, 3, 7), day(2026, 3, 8), day(2026, 3, 9), day(2026, 3, 10)])
        for step in spring.steps {
            let entry = try! #require(step.entry)
            #expect(RepeatingDay(entry.timestamp, calendar: calendar) == step.day)
        }
        let springEntry = try! #require(spring.steps[1].entry)
        #expect(calendar.component(.hour, from: springEntry.timestamp) == 3)

        let repeatedHour = makeFood(minute: 1 * 60 + 30, lastLogged: day(2026, 10, 30))
        let fall = RepeatingFoodRules.plan(for: repeatedHour, existingEntryIDs: [], now: date(2026, 11, 2, 12, 0), calendar: calendar)
        #expect(loggedDays(fall) == [day(2026, 10, 31), day(2026, 11, 1), day(2026, 11, 2)])
        for step in fall.steps {
            let entry = try! #require(step.entry)
            #expect(RepeatingDay(entry.timestamp, calendar: calendar) == step.day)
            #expect(calendar.component(.hour, from: entry.timestamp) == 1)
        }

        // On the short day, 2:30 has come at 3:00 even though the clock never read 2:30.
        let shortDay = makeFood(minute: 2 * 60 + 30, lastLogged: day(2026, 3, 7))
        let atThree = RepeatingFoodRules.plan(for: shortDay, existingEntryIDs: [], now: date(2026, 3, 8, 3, 0), calendar: calendar)
        #expect(loggedDays(atThree) == [day(2026, 3, 8)])
    }

    @Test func theTemplateKeepsNutritionAndPhotos() {
        let entry = vitamin(timestamp: date(2026, 12, 15, 8, 0))
        let id = UUID()
        let template = RepeatingFoodRules.template(from: entry, id: id, mealType: .snack)
        #expect(template.id == id)
        #expect(template.name == "Multivitamin")
        #expect(template.emoji == "💊")
        #expect(template.vitaminC == 90 && template.vitaminD == 20)
        #expect(template.selectedServingUnit == "tablet" && template.servingSizeGrams == 2)
        #expect(template.mealType == .snack)
        #expect(template.imageFilename == "photo.jpg")
        #expect(template.additionalImageFilenames == ["second.jpg"])
        #expect(template.ingredients.count == 1)
        #expect(template.ingredients[0].imageFilename == "ingredient.jpg")
    }

    @Test func scheduleText() {
        let english = Locale(identifier: "en_US")
        func plain(_ text: String) -> String { text.replacingOccurrences(of: "\u{202F}", with: " ") }
        #expect(plain(RepeatingFoodText.schedule(weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, locale: english)) == "Every day at 8:00 AM")
        #expect(plain(RepeatingFoodText.schedule(weekdays: [5, 1, 3], minuteOfDay: 8 * 60, locale: english, firstWeekday: 1)) == "Mon, Wed, Fri at 8:00 AM")
        #expect(RepeatingFoodText.day(day(2026, 12, 16), locale: english) == "Wed, Dec 16")
        #expect(RepeatingFoodText.orderedWeekdays(firstWeekday: 1) == [7, 1, 2, 3, 4, 5, 6])
        #expect(RepeatingFoodText.orderedWeekdays(firstWeekday: 2) == [1, 2, 3, 4, 5, 6, 7])
    }

    // MARK: - Invalid input

    @Test func aScheduleNeedsARealWeekday() {
        let entry = vitamin()
        #expect(RepeatingFood(food: entry, weekdays: [], minuteOfDay: 0, lastLoggedDay: day(2026, 12, 15)) == nil)
        #expect(RepeatingFood(food: entry, weekdays: [0, 8, -1], minuteOfDay: 0, lastLoggedDay: day(2026, 12, 15)) == nil)
        var food = try! #require(RepeatingFood(food: entry, weekdays: [1, 9], minuteOfDay: 5_000, lastLoggedDay: day(2026, 12, 15)))
        #expect(food.weekdays == [1])
        #expect(food.minuteOfDay == 1_439)
        let changed = food.setSchedule(weekdays: [], minuteOfDay: 60)
        #expect(!changed)
        #expect(food.weekdays == [1] && food.minuteOfDay == 1_439)
    }

    @Test func unreadableRowsAreDroppedAndMissingFieldsGetDefaults() throws {
        let entry = String(data: try JSONEncoder().encode(vitamin()), encoding: .utf8)!
        let json = """
        [
          {"id":"\(UUID().uuidString)","food":\(entry),"minuteOfDay":480,"lastLoggedDay":"2026-12-14"},
          {"id":"\(UUID().uuidString)","food":\(entry),"weekdays":[9],"minuteOfDay":480,"lastLoggedDay":"2026-12-14"},
          {"id":"\(UUID().uuidString)","food":\(entry),"minuteOfDay":480,"lastLoggedDay":"14/12/2026"},
          {"id":"\(UUID().uuidString)","food":\(entry),"weekdays":[2],"minuteOfDay":480,"lastLoggedDay":"2026-12-14","skippedDays":["2026-12-22","bad"],"futureField":true}
        ]
        """
        let decoded = try #require(PersistedBlobGuard.decodeListLeniently(RepeatingFood.self, from: Data(json.utf8)))
        #expect(decoded.dropped == 2)
        #expect(decoded.items.count == 2)
        #expect(decoded.items[0].repeatsEveryDay)
        #expect(!decoded.items[0].isPaused)
        #expect(decoded.items[0].skippedDays.isEmpty)
        #expect(decoded.items[1].weekdays == [2])
        #expect(decoded.items[1].skippedDays == [day(2026, 12, 22)])
    }

    // MARK: - Store

    @Test func storeSavesAndLoads() throws {
        try withStores { defaults, foods, store, backupDir in
            let now = date(2026, 12, 15, 9, 0)
            let created = try #require(store.add(
                vitamin(timestamp: date(2026, 12, 15, 8, 0)), weekdays: [2, 4], minuteOfDay: 8 * 60 + 15,
                mealType: .snack, loggingInto: foods, now: now, calendar: calendar
            ))
            #expect(store.skipNext(id: created.id, now: now, calendar: calendar) == day(2026, 12, 17))
            #expect(store.setPaused(true, id: created.id, loggingInto: foods, now: now, calendar: calendar))

            let reloaded = RepeatingFoodStore(defaults: defaults, corruptBackupDirectory: backupDir)
            let food = try #require(reloaded.foods.first)
            #expect(reloaded.foods.count == 1)
            #expect(food.id == created.id)
            #expect(food.weekdays == [2, 4])
            #expect(food.minuteOfDay == 8 * 60 + 15)
            #expect(food.isPaused)
            #expect(food.skippedDays == [day(2026, 12, 17)])
            #expect(food.lastLoggedDay == day(2026, 12, 15))
            #expect(food.food.mealType == .snack)
            #expect(food.food.vitaminC == 90)
            #expect(food.food.imageFilename == "photo.jpg")
        }
    }

    @Test func aMissingStoreLoadsEmpty() throws {
        try withStores { defaults, foods, store, _ in
            #expect(defaults.object(forKey: RepeatingFoodStore.storageKey) == nil)
            #expect(store.foods.isEmpty)
            #expect(!store.isPersistenceBlocked)
            #expect(store.logDueFoods(into: foods) == 0)
            #expect(foods.entries.isEmpty)
            #expect(defaults.object(forKey: RepeatingFoodStore.storageKey) == nil)
        }
    }

    @Test func runningTwiceAddsNothingTheSecondTime() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 10, 7, 0), calendar: calendar
            ))
            #expect(foods.entries.isEmpty)
            let now = date(2026, 12, 15, 9, 0)
            #expect(store.logDueFoods(into: foods, now: now, calendar: calendar) == 6)
            #expect(store.logDueFoods(into: foods, now: now, calendar: calendar) == 0)
            #expect(foods.entries.count == 6)
            #expect(Set(foods.entries.map(\.id)).count == 6)
            #expect(store.foods.first?.lastLoggedDay == day(2026, 12, 15))
            #expect(foods.entries.allSatisfy { $0.name == "Multivitamin" && $0.mealType == .breakfast })
            #expect(store.repeatingFood(for: foods.entries[0], calendar: calendar)?.id == created.id)
        }
    }

    @Test func deletingALoggedEntryDoesNotBringItBack() throws {
        try withStores { _, foods, store, _ in
            _ = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 8, 30), calendar: calendar) == 1)
            let logged = try #require(foods.entries.first)
            #expect(foods.deleteEntry(logged))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 22, 0), calendar: calendar) == 0)
            #expect(foods.entries.isEmpty)
        }
    }

    @Test func pausedDaysAreNotFilledInAfterResuming() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 1, 9, 0), calendar: calendar
            ))
            #expect(store.setPaused(true, id: created.id, loggingInto: foods, now: date(2026, 12, 1, 9, 0), calendar: calendar))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 10, 9, 0), calendar: calendar) == 0)

            // Resumed after today's time: nothing for the paused days, nothing more today.
            #expect(store.setPaused(false, id: created.id, loggingInto: foods, now: date(2026, 12, 10, 9, 0), calendar: calendar))
            #expect(foods.entries.isEmpty)
            #expect(store.foods.first?.lastLoggedDay == day(2026, 12, 10))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 11, 8, 0), calendar: calendar) == 1)

            // Resumed before today's time: today is logged once its time comes.
            #expect(store.setPaused(true, id: created.id, loggingInto: foods, now: date(2026, 12, 11, 9, 0), calendar: calendar))
            #expect(store.setPaused(false, id: created.id, loggingInto: foods, now: date(2026, 12, 14, 7, 0), calendar: calendar))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 14, 8, 0), calendar: calendar) == 1)
            #expect(foods.entries.count == 2)
        }
    }

    @Test func editingTheScheduleStartsCountingAgain() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: [1], minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 1, 9, 0), calendar: calendar
            ))
            // Every day at 7:00 from the 10th, after 7:00: nothing for the 2nd to the 10th.
            #expect(store.updateSchedule(
                id: created.id, weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 7 * 60, mealType: .snack,
                loggingInto: foods, now: date(2026, 12, 10, 9, 0), calendar: calendar
            ))
            #expect(foods.entries.isEmpty)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 11, 7, 0), calendar: calendar) == 1)
            #expect(foods.entries.first?.mealType == .snack)
            #expect(!store.updateSchedule(
                id: created.id, weekdays: [], minuteOfDay: 60, mealType: .snack,
                loggingInto: foods, now: date(2026, 12, 11, 9, 0), calendar: calendar
            ))
            #expect(!store.updateSchedule(
                id: UUID(), weekdays: [1], minuteOfDay: 60, mealType: .snack,
                loggingInto: foods, now: date(2026, 12, 11, 9, 0), calendar: calendar
            ))
        }
    }

    @Test func movingTheTimeLaterDoesNotBringBackADeletedEntry() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 8, 30), calendar: calendar) == 1)
            let logged = try #require(foods.entries.first)
            #expect(foods.deleteEntry(logged))
            // Moved to 18:00 before 18:00: today was already logged, so it stays deleted.
            #expect(store.updateSchedule(
                id: created.id, weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 18 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 10, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 19, 0), calendar: calendar) == 0)
            // Pausing and resuming does not bring it back either.
            #expect(store.setPaused(true, id: created.id, loggingInto: foods, now: date(2026, 12, 15, 11, 0), calendar: calendar))
            #expect(store.setPaused(false, id: created.id, loggingInto: foods, now: date(2026, 12, 15, 11, 0), calendar: calendar))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 19, 0), calendar: calendar) == 0)
            #expect(foods.entries.isEmpty)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 16, 18, 0), calendar: calendar) == 1)
        }
    }

    @Test func aFastHoldsRepeatingFoodsBackUntilItEnds() throws {
        try withStores { defaults, foods, store, backupDir in
            _ = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            let fasting = FastingStore(defaults: defaults, corruptBackupDirectory: backupDir)
            #expect(fasting.start(goalMinutes: 16 * 60, at: date(2026, 12, 15, 7, 30)) != nil)
            // Due during the fast: the diary refuses it and the day stays due.
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar) == 0)
            #expect(foods.entries.isEmpty)
            #expect(store.foods.first?.lastLoggedDay == day(2026, 12, 14))

            #expect(fasting.endActive(at: date(2026, 12, 15, 10, 0)) != nil)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 10, 0), calendar: calendar) == 1)
            #expect(foods.entries.first?.timestamp == date(2026, 12, 15, 8, 0))
        }
    }

    @Test func skipNextAndUndo() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            let morning = date(2026, 12, 15, 7, 30)
            #expect(store.skipNext(id: created.id, now: morning, calendar: calendar) == day(2026, 12, 15))
            let food = try #require(store.foods.first)
            #expect(RepeatingFoodRules.upcomingSkippedDay(for: food, now: morning, calendar: calendar) == day(2026, 12, 15))
            #expect(RepeatingFoodRules.nextOccurrence(for: food, now: morning, calendar: calendar) == day(2026, 12, 16))

            #expect(store.undoSkip(id: created.id, day: day(2026, 12, 15), loggingInto: foods, now: morning, calendar: calendar))
            #expect(foods.entries.isEmpty, "8:00 has not come yet")
            #expect(!store.undoSkip(id: created.id, day: day(2026, 12, 15), loggingInto: foods, now: morning, calendar: calendar))
            #expect(store.skipNext(id: created.id, now: morning, calendar: calendar) == day(2026, 12, 15))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar) == 0)
            #expect(foods.entries.isEmpty)
            // The next day logs only that day; the skipped day behind it is then forgotten.
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 16, 9, 0), calendar: calendar) == 1)
            #expect(foods.entries.map { RepeatingDay($0.timestamp, calendar: calendar) } == [day(2026, 12, 16)])
            #expect(store.foods.first?.skippedDays.isEmpty == true)
            #expect(store.foods.first?.lastLoggedDay == day(2026, 12, 16))
        }
    }

    @Test func undoingASkipAfterItsTimeLogsTheDayAtOnce() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            #expect(store.skipNext(id: created.id, now: date(2026, 12, 15, 7, 30), calendar: calendar) == day(2026, 12, 15))
            // The app opens at 9:00 and leaves the skipped day out; the row still offers Undo.
            let now = date(2026, 12, 15, 9, 0)
            #expect(store.logDueFoods(into: foods, now: now, calendar: calendar) == 0)
            let food = try #require(store.foods.first)
            #expect(RepeatingFoodRules.upcomingSkippedDay(for: food, now: now, calendar: calendar) == day(2026, 12, 15))

            #expect(store.undoSkip(id: created.id, day: day(2026, 12, 15), loggingInto: foods, now: now, calendar: calendar))
            #expect(foods.entries.map(\.timestamp) == [date(2026, 12, 15, 8, 0)], "logged without waiting for the next catch-up")
            #expect(store.foods.first?.lastLoggedDay == day(2026, 12, 15))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 10, 0), calendar: calendar) == 0)
        }
    }

    @Test func skipNextLeavesADayAlreadyDueToTheCatchUp() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 7, 0), calendar: calendar
            ))
            // 8:00 has passed but nothing caught up yet, as during a fast or with the app left open.
            let now = date(2026, 12, 15, 9, 0)
            #expect(store.skipNext(id: created.id, now: now, calendar: calendar) == day(2026, 12, 16))
            #expect(store.logDueFoods(into: foods, now: now, calendar: calendar) == 1)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 17, 9, 0), calendar: calendar) == 1)
            #expect(foods.entries.map { RepeatingDay($0.timestamp, calendar: calendar) } == [day(2026, 12, 15), day(2026, 12, 17)])
        }
    }

    @Test func stoppingKeepsLoggedEntries() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 14, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar) == 2)
            #expect(store.remove(id: created.id, sharingPhotosWith: foods))
            #expect(store.foods.isEmpty)
            #expect(foods.entries.count == 2)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 20, 9, 0), calendar: calendar) == 0)
        }
    }

    // MARK: - Moved entries and copies

    @Test func aLoggedEntryMovedToAnotherDayKeepsItsRepeatingFood() throws {
        try withStores { defaults, foods, store, backupDir in
            let created = try #require(store.add(
                vitamin(), weekdays: [1, 2, 3, 4, 5], minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 14, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar) == 2)
            let logged = try #require(foods.entries.first { $0.timestamp == date(2026, 12, 14, 8, 0) })
            #expect(logged.repeatingFoodID == created.id)
            let scheduleBefore = try #require(store.foods.first)

            // The Edit Food screen rebuilds the entry under its id at the new date and time.
            let edited = FoodEntry(
                id: logged.id, name: logged.name, calories: logged.calories, protein: logged.protein,
                carbs: logged.carbs, fat: logged.fat, timestamp: date(2026, 12, 11, 20, 0),
                source: logged.source, mealType: .dinner, repeatingFoodID: logged.repeatingFoodID
            )
            #expect(foods.updateEntry(edited))
            let moved = try #require(foods.entries.first { $0.id == logged.id })
            #expect(store.repeatingFood(for: moved, calendar: calendar)?.id == created.id)

            // A path that rebuilds the entry under its id without the link still keeps it.
            let rebuilt = FoodEntry(
                id: logged.id, name: "Vitamin", calories: 5, protein: 0, carbs: 1, fat: 0,
                timestamp: date(2026, 12, 9, 8, 0), source: .manual, mealType: .breakfast
            )
            #expect(foods.updateEntry(rebuilt))
            let movedAgain = try #require(foods.entries.first { $0.id == logged.id })
            #expect(movedAgain.repeatingFoodID == created.id)
            #expect(store.repeatingFood(for: movedAgain, calendar: calendar)?.id == created.id)
            let byVoice = movedAgain.voiceAssistantCopy(timestamp: date(2026, 12, 2, 8, 0))
            #expect(byVoice.repeatingFoodID == created.id)

            // The schedule is untouched and the day the entry left is not logged again.
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 10, 0), calendar: calendar) == 0)
            #expect(foods.entries.count == 2)
            let scheduleAfter = try #require(store.foods.first)
            #expect(store.foods.count == 1)
            #expect(scheduleAfter.weekdays == scheduleBefore.weekdays)
            #expect(scheduleAfter.minuteOfDay == scheduleBefore.minuteOfDay)
            #expect(scheduleAfter.lastLoggedDay == scheduleBefore.lastLoggedDay)

            // The link is saved with the diary.
            let reloaded = FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backupDir)
            let saved = try #require(reloaded.entries.first { $0.id == logged.id })
            #expect(saved.repeatingFoodID == created.id)
            #expect(store.repeatingFood(for: saved, calendar: calendar)?.id == created.id)
        }
    }

    @Test func copiesOfALoggedEntryDoNotRepeat() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 14, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 14, 9, 0), calendar: calendar) == 1)
            let logged = try #require(foods.entries.first)
            #expect(store.repeatingFood(for: logged, calendar: calendar)?.id == created.id)

            // Log Again and Copy From Day, onto another day and onto the same day.
            for timestamp in [date(2026, 12, 20, 8, 0), date(2026, 12, 14, 8, 0)] {
                let copy = logged.duplicatedForLogging(at: timestamp, mealType: .breakfast)
                #expect(copy.repeatingFoodID == nil)
                #expect(foods.addEntry(copy))
                #expect(store.repeatingFood(for: copy, calendar: calendar) == nil)
            }
            // A Voice copy under a new id, a favorite, and a new repeating food's template.
            #expect(logged.voiceAssistantCopy(id: UUID()).repeatingFoodID == nil)
            foods.toggleFavorite(logged)
            #expect(foods.favorites.last?.repeatingFoodID == nil)
            #expect(RepeatingFoodRules.template(from: logged, id: UUID(), mealType: .snack).repeatingFoodID == nil)
            // A combined meal is a new entry too.
            #expect(CombinedMeal.combine([logged, vitamin()]).repeatingFoodID == nil)
        }
    }

    @Test func anEntryLoggedBeforeTheLinkStillRepeatsAfterAMove() throws {
        try withStores { _, foods, store, _ in
            let created = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 10, 7, 0), calendar: calendar
            ))
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar) == 6)
            // An older build logged it without the link, and an edit then moved it.
            var legacy = try #require(foods.entries.first { $0.timestamp == date(2026, 12, 12, 8, 0) })
            legacy.repeatingFoodID = nil
            #expect(store.repeatingFood(for: legacy, calendar: calendar)?.id == created.id)
            for timestamp in [date(2026, 12, 9, 22, 0), date(2026, 12, 15, 7, 0), date(2026, 11, 20, 8, 0)] {
                let moved = legacy.voiceAssistantCopy(timestamp: timestamp)
                #expect(moved.repeatingFoodID == nil)
                #expect(store.repeatingFood(for: moved, calendar: calendar)?.id == created.id)
            }
            // An ordinary entry on a logged day is not mistaken for one.
            let other = vitamin(timestamp: date(2026, 12, 12, 8, 0))
            #expect(store.repeatingFood(for: other, calendar: calendar) == nil)

            // A move made now can recover the link before the old date is lost.
            #expect(foods.deleteEntry(legacy))
            #expect(foods.addEntry(legacy))
            #expect(foods.updateEntry(legacy.voiceAssistantCopy(timestamp: date(2026, 1, 1))))
            let distant = try #require(foods.entries.first { $0.id == legacy.id })
            #expect(distant.repeatingFoodID == created.id)
        }
    }

    @Test func theLinkIsStoredUnderAndroidsKeyAndReadLeniently() throws {
        let foodID = UUID()
        var entry = vitamin(timestamp: date(2026, 12, 15, 8, 0))
        entry.repeatingFoodID = foodID
        let data = try JSONEncoder().encode(entry)
        let object = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect(object["repeatingFoodId"] as? String == foodID.uuidString)
        #expect(try JSONDecoder().decode(FoodEntry.self, from: data).repeatingFoodID == foodID)

        // An entry saved before the link, and one with an id this build cannot read.
        let unlinked = try JSONEncoder().encode(vitamin())
        let plain = try #require(try JSONSerialization.jsonObject(with: unlinked) as? [String: Any])
        #expect(plain["repeatingFoodId"] == nil)
        #expect(try JSONDecoder().decode(FoodEntry.self, from: unlinked).repeatingFoodID == nil)
        var foreign = plain
        foreign["repeatingFoodId"] = "vitamin"
        let decoded = try JSONDecoder().decode(FoodEntry.self, from: JSONSerialization.data(withJSONObject: foreign))
        #expect(decoded.repeatingFoodID == nil)
        #expect(decoded.name == "Multivitamin")
    }

    @Test func aWipeOrRestoreUnderneathIsPickedUp() throws {
        try withStores { defaults, foods, store, _ in
            _ = try #require(store.add(
                vitamin(), weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 14, 9, 0), calendar: calendar
            ))
            // Delete All Data removes the key behind the store's back.
            defaults.removeObject(forKey: RepeatingFoodStore.storageKey)
            #expect(store.logDueFoods(into: foods, now: date(2026, 12, 20, 9, 0), calendar: calendar) == 0)
            #expect(store.foods.isEmpty)
            #expect(defaults.object(forKey: RepeatingFoodStore.storageKey) == nil)
        }
    }

    // MARK: - Backup

    @Test func backupAndRestoreKeepRepeatingFoods() throws {
        try withStores { defaults, foods, store, backupDir in
            _ = try #require(store.add(
                vitamin(), weekdays: [1, 3, 5], minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: foods, now: date(2026, 12, 15, 9, 0), calendar: calendar
            ))
            #expect(CloudBackupPolicy.include(RepeatingFoodStore.storageKey))
            let values = CloudBackupService(defaults: defaults).snapshotValues()
            #expect(values[RepeatingFoodStore.storageKey]?.t == "d")

            let suite = "RepeatingFoodsTests.restore.\(UUID().uuidString)"
            let restoredDefaults = try #require(UserDefaults(suiteName: suite))
            defer { restoredDefaults.removePersistentDomain(forName: suite) }
            CloudBackupService(defaults: restoredDefaults).applyValues(values)
            let restored = RepeatingFoodStore(defaults: restoredDefaults, corruptBackupDirectory: backupDir)
            #expect(restored.foods.map(\.id) == store.foods.map(\.id))
            #expect(restored.foods.first?.weekdays == [1, 3, 5])
            #expect(restored.foods.first?.lastLoggedDay == day(2026, 12, 15))
        }
    }

    // MARK: - Strings

    @Test func stringsAreTranslatedInEveryLanguage() throws {
        let keys = [
            "Repeat…", "Repeat", "Repeats", "Repeating", "Paused", "Every day", "Days", "Time", "Meal",
            "Save", "Cancel", "Undo", "Choose at least one day.", "Edit schedule", "Stop repeating?",
            "Stop repeating", "Entries already logged stay in your diary.", "Skip next", "Undo skip",
            "Couldn't save this change. Try again.",
            "Fud AI adds this food to your diary at this time on the days you choose. If the app is closed then, it is added the next time you open it.",
            "Foods you have every day, like a vitamin or your morning coffee, can log themselves. Open a logged food and choose Repeat.",
            "Every day at %@", "%@ at %@", "Skips %@", "Repeat %@",
        ]
        let missing = "\u{0}missing"
        for language in LocalizationCatalogTests.appLanguages {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            for key in keys {
                let translation = bundle.localizedString(forKey: key, value: missing, table: RepeatingFoodText.table)
                #expect(translation != missing, "\(language) is missing \(key)")
                guard translation != missing else { continue }
                #expect(
                    LocalizationCatalogTests.formatArguments(translation) == LocalizationCatalogTests.formatArguments(key),
                    "\(language) \(translation) does not match the arguments of \(key)"
                )
                if key.contains("Fud AI") {
                    #expect(translation.contains("Fud AI"), "\(language) translated the app name in \(key)")
                }
            }
            let both = bundle.localizedString(forKey: "%@ at %@", value: nil, table: RepeatingFoodText.table)
            let text = String(format: both, "Mon", "8:00")
            #expect(text.contains("Mon") && text.contains("8:00"), "\(language): \(text)")
        }
    }
}
