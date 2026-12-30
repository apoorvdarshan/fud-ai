import Foundation
import Testing
@testable import calorietracker

/// A repeating food and every entry it logs share the same photo files (#873).
@MainActor
struct RepeatingFoodPhotosTests {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/New_York")!
        return calendar
    }()

    private func date(_ day: Int, _ hour: Int) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour))!
    }

    private func bytes(_ text: String) -> Data { Data(text.utf8) }
    private func file(_ name: String) -> Data? { FoodImageStore.shared.load(filename: name) }

    private func breakfast() -> FoodEntry {
        FoodEntry(
            name: "Oats", calories: 300, protein: 10, carbs: 50, fat: 6, timestamp: date(14, 8),
            imageData: bytes("first"), additionalImageData: [bytes("second")],
            source: .snapFood, mealType: .breakfast,
            ingredients: [MealIngredient(name: "Oats", grams: 80, calories: 300, protein: 10, carbs: 50, fat: 6)]
        )
    }

    private struct Diary {
        let defaults: UserDefaults
        let foods: FoodStore
        let repeating: RepeatingFoodStore
        let backupDirectory: URL
    }

    /// Every photo file a test makes belongs to a food in its diary at some point; `track` deletes them afterwards.
    private func withDiary(_ body: (Diary, _ track: ([String]) -> Void) throws -> Void) throws {
        let suite = "RepeatingFoodPhotosTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(suite, isDirectory: true)
        var made = Set<String>()
        defer {
            made.forEach { FoodImageStore.shared.delete(filename: $0) }
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: directory)
        }
        let diary = Diary(
            defaults: defaults,
            foods: FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: directory),
            repeating: RepeatingFoodStore(defaults: defaults, corruptBackupDirectory: directory),
            backupDirectory: directory
        )
        try body(diary) { made.formUnion($0) }
    }

    /// Breakfast on the 14th with two photos, repeated every day at 8:00 and logged on the 15th and 16th.
    private func repeatedBreakfast(in diary: Diary) throws -> (source: FoodEntry, food: RepeatingFood, days: [FoodEntry]) {
        #expect(diary.foods.addEntry(breakfast()))
        let source = try #require(diary.foods.entries.first)
        let food = try #require(diary.repeating.add(
            source, weekdays: RepeatingFoodRules.allWeekdays, minuteOfDay: 8 * 60, mealType: .breakfast,
            loggingInto: diary.foods, now: date(14, 9), calendar: calendar
        ))
        #expect(diary.repeating.logDueFoods(into: diary.foods, now: date(16, 9), calendar: calendar) == 2)
        return (source, food, diary.foods.entries.filter { $0.id != source.id })
    }

    // MARK: - Sharing

    @Test func everyDayShowsAllPhotosFromTheSameFiles() throws {
        try withDiary { diary, track in
            let (source, food, days) = try repeatedBreakfast(in: diary)
            track(source.allImageFilenames)
            #expect(source.allImageFilenames.count == 2)
            #expect(food.food.allImageFilenames == source.allImageFilenames)
            #expect(food.food.imageData == nil && food.food.additionalImageData.isEmpty)
            #expect(days.count == 2)
            for day in days {
                #expect(day.allImageFilenames == source.allImageFilenames, "one file, not one a day")
                #expect(day.allImageData == [bytes("first"), bytes("second")])
            }
            let reloaded = FoodStore(observesExternalChanges: false, defaults: diary.defaults, corruptBackupDirectory: diary.backupDirectory)
            #expect(reloaded.entries.allSatisfy { $0.allImageData.count == 2 })
        }
    }

    @Test func aPhotoAddedButNotSavedYetGetsAFileOfItsOwn() throws {
        try withDiary { diary, track in
            let unsaved = breakfast()
            let food = try #require(diary.repeating.add(
                unsaved, weekdays: [1], minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: diary.foods, now: date(14, 9), calendar: calendar
            ))
            let names = food.food.allImageFilenames
            track(names)
            #expect(names.map(file) == [bytes("first"), bytes("second")])
            // The entry was never saved, so only the repeating food uses them.
            #expect(diary.repeating.remove(id: food.id, sharingPhotosWith: diary.foods))
            #expect(names.allSatisfy { file($0) == nil })
            // No real weekday: nothing is saved and no file is left behind.
            #expect(diary.repeating.add(
                unsaved, weekdays: [9], minuteOfDay: 8 * 60, mealType: .breakfast,
                loggingInto: diary.foods, now: date(14, 9), calendar: calendar
            ) == nil)
        }
    }

    // MARK: - Deleting

    @Test func deletingEntriesKeepsThePhotosUntilNothingUsesThem() throws {
        try withDiary { diary, track in
            let (source, food, days) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)

            #expect(diary.foods.deleteEntry(source))
            #expect(names.allSatisfy { file($0) != nil })
            #expect(diary.foods.deletePreviewedEntries([days[0]]) == [days[0].id])
            #expect(diary.foods.deleteEntry(days[1]))
            #expect(diary.foods.entries.isEmpty)
            #expect(names.allSatisfy { file($0) != nil }, "the repeating food still uses them")

            // The next day still gets them.
            #expect(diary.repeating.logDueFoods(into: diary.foods, now: date(17, 9), calendar: calendar) == 1)
            let next = try #require(diary.foods.entries.first)
            #expect(next.allImageData == [bytes("first"), bytes("second")])

            // Stopping leaves the logged day alone; deleting that day then removes the files.
            #expect(diary.repeating.remove(id: food.id, sharingPhotosWith: diary.foods))
            #expect(names.allSatisfy { file($0) != nil })
            #expect(diary.foods.deleteEntry(next))
            #expect(names.allSatisfy { file($0) == nil })
        }
    }

    @Test func stoppingDeletesPhotosNothingElseUses() throws {
        try withDiary { diary, track in
            let (source, food, _) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)
            diary.foods.replaceAllEntries([])
            #expect(names.allSatisfy { file($0) != nil }, "Clear Food Log keeps repeating foods")
            #expect(diary.repeating.remove(id: food.id, sharingPhotosWith: diary.foods))
            #expect(names.allSatisfy { file($0) == nil })
        }
    }

    @Test func aFavoriteKeepsThePhotosAfterStopping() throws {
        try withDiary { diary, track in
            let (source, food, days) = try repeatedBreakfast(in: diary)
            track(source.allImageFilenames)
            diary.foods.toggleFavorite(source)
            #expect(diary.repeating.remove(id: food.id, sharingPhotosWith: diary.foods))
            for entry in days + [source] { #expect(diary.foods.deleteEntry(entry)) }
            #expect(diary.foods.favorites.first?.allImageFilenames.compactMap(file).count == 2)
        }
    }

    // MARK: - Editing one day

    @Test func changingOneDaysPhotoLeavesTheOthers() throws {
        try withDiary { diary, track in
            let (source, _, days) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)

            var changed = days[0]
            changed.imageFilename = nil
            changed.imageData = bytes("new")
            changed.additionalImageFilenames = []
            #expect(diary.foods.updateEntry(changed))
            let saved = try #require(diary.foods.entries.first { $0.id == changed.id })
            track(saved.allImageFilenames)
            #expect(saved.allImageData == [bytes("new")])
            #expect(Set(saved.allImageFilenames).isDisjoint(with: names))

            // The source loses its photos too: the repeating food and the other day keep them.
            #expect(diary.foods.updateEntry(source.removingPhotos(withIDs: Set(names.map { .filename($0) }))))
            #expect(names.map(file) == [bytes("first"), bytes("second")])
            #expect(diary.repeating.logDueFoods(into: diary.foods, now: date(17, 9), calendar: calendar) == 1)
            #expect(diary.foods.entries.last?.allImageFilenames == names)
        }
    }

    // MARK: - Foods made before photos were kept

    /// The saved foods as an older build wrote them: no photos and no `photosTaken`.
    private func downgrade(_ diary: Diary) throws {
        let data = try #require(diary.defaults.data(forKey: RepeatingFoodStore.storageKey))
        var rows = try #require(try JSONSerialization.jsonObject(with: data) as? [[String: Any]])
        for index in rows.indices {
            rows[index]["photosTaken"] = nil
            var food = try #require(rows[index]["food"] as? [String: Any])
            food["imageFilename"] = nil
            food["additionalImageFilenames"] = nil
            rows[index]["food"] = food
        }
        diary.defaults.set(try JSONSerialization.data(withJSONObject: rows), forKey: RepeatingFoodStore.storageKey)
        diary.repeating.reloadFromDefaults()
        #expect(diary.repeating.foods.allSatisfy { $0.food.allImageFilenames.isEmpty && !$0.photosTaken })
    }

    @Test func anOlderRepeatingFoodTakesThePhotosOfItsSourceOnce() throws {
        try withDiary { diary, track in
            let (source, _, _) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)
            try downgrade(diary)

            #expect(diary.repeating.logDueFoods(into: diary.foods, now: date(17, 9), calendar: calendar) == 1)
            #expect(diary.foods.entries.last?.allImageFilenames == names)
            let reloaded = RepeatingFoodStore(defaults: diary.defaults, corruptBackupDirectory: diary.backupDirectory)
            #expect(reloaded.foods.first?.photosTaken == true)
            #expect(reloaded.foods.first?.food.allImageFilenames == names)
        }
    }

    @Test func anOlderRepeatingFoodWithoutItsSourceStaysWithoutPhotos() throws {
        try withDiary { diary, track in
            let (source, _, _) = try repeatedBreakfast(in: diary)
            track(source.allImageFilenames)
            try downgrade(diary)
            #expect(diary.foods.deleteEntry(source))
            #expect(diary.repeating.logDueFoods(into: diary.foods, now: date(17, 9), calendar: calendar) == 1)
            #expect(diary.foods.entries.last?.allImageFilenames.isEmpty == true)
            #expect(diary.repeating.foods.first?.photosTaken == true)
        }
    }

    // MARK: - Unreadable data and backups

    @Test func unreadableRepeatingFoodsKeepEveryPhoto() throws {
        try withDiary { diary, track in
            let (source, _, days) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)
            diary.defaults.set(Data("not json".utf8), forKey: RepeatingFoodStore.storageKey)
            #expect(RepeatingFoodStore.photoFilenames(in: diary.defaults) == nil)
            #expect(diary.foods.deletePreviewedEntries([days[0]]) != nil)
            #expect(diary.foods.deleteEntry(source))
            diary.foods.replaceAllEntries([])
            #expect(names.allSatisfy { file($0) != nil })
        }
    }

    @Test func aBackupBringsThePhotosBack() throws {
        try withDiary { diary, track in
            let (source, _, _) = try repeatedBreakfast(in: diary)
            let names = source.allImageFilenames
            track(names)
            // Only the repeating food still uses the photos.
            diary.foods.replaceAllEntries([])
            let service = CloudBackupService(defaults: diary.defaults)
            let photos = service.snapshotPhotos().filter { names.contains($0.key) }
            #expect(Set(photos.keys) == Set(names))

            try FileManager.default.createDirectory(at: diary.backupDirectory, withIntermediateDirectories: true)
            let zip = diary.backupDirectory.appendingPathComponent("backup.zip")
            try CloudBackupArchive.pack(
                to: zip, values: service.snapshotValues(), photos: photos, exportedAt: "2026-12-16T09:00:00Z", appVersion: "test"
            )
            let suite = "RepeatingFoodPhotosTests.restore.\(UUID().uuidString)"
            let restored = try #require(UserDefaults(suiteName: suite))
            defer { restored.removePersistentDomain(forName: suite) }
            let files = FoodImageStore(baseURL: diary.backupDirectory.appendingPathComponent("restored", isDirectory: true))
            let archive = try CloudBackupArchive.Reader(url: zip)
            try CloudBackupService.restorePhotos(from: archive, into: files) {
                CloudBackupService(defaults: restored).applyValues(archive.document.payload.values)
            }
            let food = try #require(RepeatingFoodStore(defaults: restored, corruptBackupDirectory: diary.backupDirectory).foods.first)
            #expect(food.food.allImageFilenames == names)
            #expect(names.map { files.load(filename: $0) } == [bytes("first"), bytes("second")])
        }
    }
}
