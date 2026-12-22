import Foundation
import Testing
import UniformTypeIdentifiers
@testable import calorietracker

/// Stands in for Apple Health: records what the water sync writes.
private final class RecordingWaterHealth: WaterHealthWriter {
    var canWriteWater = true
    private(set) var written: [WaterEntry] = []

    func replaceWaterSample(for entry: WaterEntry) async -> Bool {
        written.append(entry)
        return true
    }

    func deleteWaterSample(entryID: UUID) async -> Bool { true }
}

/// The diary Shortcuts actions (#818, #819): export format, Log Water, Get Food Diary,
/// the food entry entity and query, Edit Food Entry and Delete Food Entry.
@MainActor
struct DiaryShortcutsTests {
    private typealias Logic = DiaryShortcutLogic

    private func makeDefaults() -> (UserDefaults, String) {
        let suite = "DiaryShortcutsTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        return (defaults, suite)
    }

    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }

    private func date(_ day: Int, _ hour: Int, _ minute: Int = 0) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour, minute: minute))!
    }

    private func food(
        _ name: String,
        at timestamp: Date,
        calories: Int = 100,
        protein: Double = 10,
        carbs: Double = 20,
        fat: Double = 5,
        meal: MealType = .lunch,
        id: UUID = UUID()
    ) -> FoodEntry {
        FoodEntry(
            id: id, name: name, calories: calories, protein: protein, carbs: carbs, fat: fat,
            timestamp: timestamp, source: .manual, mealType: meal, sugar: 3, customNote: "keep"
        )
    }

    /// Records the side effects instead of touching Apple Health and the widgets. Health
    /// answers only after a turn of the main actor, so an action that did not wait for it
    /// would return first.
    private final class EffectLog {
        var updated: [FoodEntry] = []
        var deleted: [UUID] = []
        var diaryChanges = 0
        /// Whether Apple Health takes the changes.
        var healthAccepts = true

        var effects: DiaryShortcutService.FoodEffects {
            DiaryShortcutService.FoodEffects(
                entryUpdated: { entry in
                    await Task.yield()
                    self.updated.append(entry)
                    return self.healthAccepts
                },
                entryDeleted: { id in
                    await Task.yield()
                    self.deleted.append(id)
                    return self.healthAccepts
                },
                diaryChanged: { _ in self.diaryChanges += 1 }
            )
        }
    }

    /// Holds the answers from Apple Health until it is opened, to stand in for a slow write.
    private final class Gate {
        private var waiting: [CheckedContinuation<Void, Never>] = []
        private var isOpen = false
        /// True once a write has reached Health and is waiting for its answer.
        var isWaiting: Bool { !waiting.isEmpty }

        func wait() async {
            guard !isOpen else { return }
            await withCheckedContinuation { waiting.append($0) }
        }

        func open() {
            isOpen = true
            waiting.forEach { $0.resume() }
            waiting = []
        }
    }

    private func pendingHealth(_ defaults: UserDefaults) -> (updates: Set<UUID>, deletes: Set<UUID>) {        (
            DiaryShortcutService.pendingFoodHealthIDs(forKey: DiaryShortcutService.pendingFoodUpdatesKey, defaults: defaults),
            DiaryShortcutService.pendingFoodHealthIDs(forKey: DiaryShortcutService.pendingFoodDeletesKey, defaults: defaults)
        )
    }

    // MARK: - Export Food Diary

    @Test func exportKeepsJSONAsTheDefaultAndGivesCSVItsOwnType() throws {
        #expect(ExportFoodDiaryIntent().format == .json)
        #expect(DiaryExportFormatOption.json.exportFormat == .json)
        #expect(DiaryExportFormatOption.csv.exportFormat == .csv)
        #expect(Logic.contentType(for: .json) == .json)
        #expect(Logic.contentType(for: .csv) == .commaSeparatedText)
        #expect(Logic.contentType(for: .csv).preferredFilenameExtension == "csv")
        #expect(Set(DiaryExportFormatOption.allCases) == [.json, .csv])
    }

    @Test func csvExportIsTheFileTheAppWrites() throws {
        let entry = food("Rice, white", at: date(14, 12), calories: 200)
        let water = WaterEntry(date: date(14, 9), milliliters: 250)
        let export = try #require(DiaryExporter.build(
            from: date(14, 0), to: date(14, 0), format: DiaryExportFormatOption.csv.exportFormat,
            entries: [entry], profile: .default, waterEntries: [water]
        ))
        #expect(export.filename.hasSuffix(".csv"))
        let text = String(decoding: export.data, as: UTF8.self)
        #expect(text.hasPrefix("date,meal,time,food,"))
        #expect(text.contains("\"Rice, white\""))
        #expect(text.contains(",water,250,"))
    }

    // MARK: - Log Water

    @Test func waterAmountsConvertToWholeMilliliters() throws {
        #expect(try Logic.milliliters(amount: 250, unit: .milliliters) == 250)
        #expect(try Logic.milliliters(amount: 249.6, unit: .milliliters) == 250)
        #expect(try Logic.milliliters(amount: 8, unit: .fluidOunces) == 237)
        #expect(try Logic.milliliters(amount: 5_000, unit: .milliliters) == 5_000)
        #expect(try Logic.milliliters(amount: 0.4, unit: .milliliters) == 1, "the app never logs 0 ml")
    }

    @Test func waterAmountsOutsideTheAppsRangeAreRejected() {
        for (amount, unit) in [
            (0.0, WaterUnit.milliliters), (-250, .milliliters), (5_001, .milliliters),
            (170, .fluidOunces), (.nan, .milliliters), (.infinity, .fluidOunces), (1e300, .milliliters),
        ] {
            #expect(throws: DiaryShortcutError.self, "\(amount) \(unit)") {
                try Logic.milliliters(amount: amount, unit: unit)
            }
        }
    }

    @Test func theMaximumNamedInTheMessageIsAccepted() throws {
        #expect(Logic.maximumWaterText(in: .milliliters).hasSuffix(" ml"))
        let ounces = Logic.maximumWaterText(in: .fluidOunces)
        #expect(ounces.hasSuffix(" fl oz"))
        let digits = String(ounces.dropLast(" fl oz".count)).filter { $0.isNumber || $0 == "." }
        let number = try #require(Double(digits))
        #expect(try Logic.milliliters(amount: number, unit: .fluidOunces) <= Logic.waterRange.upperBound)
    }

    @Test func logWaterWithTrackingOffLogsNothingAndLeavesTheSettingOff() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = WaterStore(defaults: defaults)
        await #expect(throws: DiaryShortcutError.waterTrackingOff) {
            try await DiaryShortcutService.logWater(
                amount: 250, unit: .milliliters, defaults: defaults, store: store, publishSnapshot: {}
            )
        }
        #expect(store.entries.isEmpty)
        #expect(defaults.object(forKey: WaterSettings.enabledKey) == nil)
        #expect(WaterStore(defaults: defaults).entries.isEmpty)
    }

    @Test func logWaterSavesInTheSettingsUnitAndAnswersWithTodaysTotal() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: WaterSettings.enabledKey)
        defaults.set(WaterUnit.fluidOunces.rawValue, forKey: WaterSettings.unitKey)
        let now = Date()
        let store = WaterStore(defaults: defaults)
        store.add(milliliters: 500, on: now)
        var published = 0

        let logged = try await DiaryShortcutService.logWater(
            amount: 8, unit: nil, on: now, defaults: defaults, store: store, publishSnapshot: { published += 1 }
        )
        #expect(logged.unit == .fluidOunces)
        #expect(logged.entry.milliliters == 237)
        #expect(logged.totalMilliliters == 737)
        #expect(published == 1, "the widgets and Watch hear about it before the app connects its callbacks")
        #expect(WaterStore(defaults: defaults).total(on: now) == 737, "saved, not just in memory")

        let answer = String(localized: Logic.waterLoggedText(milliliters: 237, totalMilliliters: 737, unit: .fluidOunces))
        #expect(answer.contains(WaterUnit.fluidOunces.formatted(milliliters: 237)))
        #expect(answer.contains(WaterUnit.fluidOunces.formatted(milliliters: 737)))
    }

    @Test func aLockedPhoneHearsOnlyTheAmountLogged() {
        let locked = String(localized: Logic.waterLoggedText(
            milliliters: 250, totalMilliliters: 1_750, unit: .milliliters, includesTotal: false
        ))
        #expect(locked.contains(WaterUnit.milliliters.formatted(milliliters: 250)))
        #expect(!locked.contains(WaterUnit.milliliters.formatted(milliliters: 1_750)), "the day's total waits for an unlock")
        let unlocked = String(localized: Logic.waterLoggedText(milliliters: 250, totalMilliliters: 1_750, unit: .milliliters))
        #expect(unlocked.contains(WaterUnit.milliliters.formatted(milliliters: 1_750)))
    }

    @Test func logWaterUsesTheAppsCallbacksWhenTheyAreConnected() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: WaterSettings.enabledKey)
        let store = WaterStore(defaults: defaults)
        var changes = 0
        store.onEntriesChanged = { changes += 1 }
        var published = 0
        _ = try await DiaryShortcutService.logWater(
            amount: 300, unit: .milliliters, defaults: defaults, store: store, publishSnapshot: { published += 1 }
        )
        #expect(changes == 1)
        #expect(published == 0, "the app's own callback already publishes the snapshot")
    }

    @Test func loggedWaterReachesAppleHealthWhenSharingIsOn() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: WaterSettings.enabledKey)
        defaults.set(true, forKey: "healthKitEnabled")
        defaults.set(true, forKey: WaterHealthSync.enabledKey)
        let store = WaterStore(defaults: defaults)
        let health = RecordingWaterHealth()
        let sync = WaterHealthSync(defaults: defaults, writer: health, entries: { store.entries })

        let logged = try await DiaryShortcutService.logWater(
            amount: 250, unit: .milliliters, defaults: defaults, store: store, healthSync: sync, publishSnapshot: {}
        )
        #expect(health.written == [logged.entry])
        #expect(sync.pendingIDs.isEmpty)
    }

    // MARK: - Edit Food Entry

    @Test func anEditChangesOnlyTheFieldsItWasGiven() throws {
        let original = food("Toast", at: date(15, 8), meal: .breakfast)
        let edited = try Logic.applying(.init(calories: 180, mealType: .snack), to: original)
        #expect(edited.calories == 180)
        #expect(edited.mealType == .snack)
        #expect(edited.name == "Toast")
        #expect(edited.protein == 10 && edited.carbs == 20 && edited.fat == 5)
        #expect(edited.id == original.id && edited.timestamp == original.timestamp)
        #expect(edited.sugar == 3 && edited.customNote == "keep", "fields a shortcut can't change stay")

        let renamed = try Logic.applying(.init(name: "  Rye toast \n", protein: 0, carbs: 12.5, fat: 1_000), to: original)
        #expect(renamed.name == "Rye toast")
        #expect(renamed.protein == 0 && renamed.carbs == 12.5 && renamed.fat == 1_000)
        let long = try Logic.applying(.init(name: String(repeating: "a", count: 300)), to: original)
        #expect(long.name.count == Logic.maximumNameLength)
    }

    @Test func invalidEditsAreRejected() {
        let original = food("Toast", at: date(15, 8))
        let invalid: [(DiaryShortcutLogic.FoodEdit, DiaryShortcutError)] = [
            (.init(), .nothingToChange),
            (.init(name: "   "), .emptyName),
            (.init(calories: -1), .caloriesOutOfRange(maximum: 10_000.formatted())),
            (.init(calories: 10_001), .caloriesOutOfRange(maximum: 10_000.formatted())),
            (.init(protein: -0.1), .proteinOutOfRange(maximum: 1_000.formatted())),
            (.init(carbs: 1_000.1), .carbsOutOfRange(maximum: 1_000.formatted())),
            (.init(fat: .nan), .fatOutOfRange(maximum: 1_000.formatted())),
            (.init(fat: .infinity), .fatOutOfRange(maximum: 1_000.formatted())),
        ]
        for (edit, error) in invalid {
            #expect(throws: error) { try Logic.applying(edit, to: original) }
        }
    }

    @Test func editSavesThroughTheStoreAndTellsHealthAndTheWidgets() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let target = food("Pasta", at: date(15, 13), calories: 600)
        let other = food("Salad", at: date(15, 12))
        store.replaceAllEntries([target, other])
        var storeUpdates: [FoodEntry] = []
        store.onEntryUpdated = { storeUpdates.append($0) }
        let log = EffectLog()

        let saved = try await DiaryShortcutService.updateFoodEntry(
            id: target.id, edit: .init(calories: 450, fat: 12), store: store, effects: log.effects
        )
        #expect(saved.calories == 450 && saved.fat == 12 && saved.name == "Pasta")
        #expect(storeUpdates.map(\.id) == [target.id], "the same update path the Edit Food screen uses")
        #expect(log.updated.map(\.calories) == [450])
        #expect(log.diaryChanges == 1)
        let reloaded = FoodStore(observesExternalChanges: false, defaults: defaults)
        #expect(reloaded.entries.first { $0.id == target.id }?.calories == 450)
        #expect(reloaded.entries.first { $0.id == other.id }?.calories == 100)
    }

    @Test func anEditThatChangesNothingSavesNothing() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let target = food("Pasta", at: date(15, 13), calories: 600)
        store.replaceAllEntries([target])
        let log = EffectLog()
        let saved = try await DiaryShortcutService.updateFoodEntry(
            id: target.id, edit: .init(calories: 600), store: store, effects: log.effects
        )
        #expect(saved.calories == 600)
        #expect(log.updated.isEmpty && log.diaryChanges == 0)
    }

    @Test func editingOrDeletingAMissingEntryFails() async {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let log = EffectLog()
        await #expect(throws: DiaryShortcutError.entryNotFound) {
            try await DiaryShortcutService.updateFoodEntry(id: UUID(), edit: .init(calories: 1), store: store, effects: log.effects)
        }
        await #expect(throws: DiaryShortcutError.entryNotFound) {
            try await DiaryShortcutService.deleteFoodEntry(food("Gone", at: date(15, 9)), store: store, effects: log.effects)
        }
        #expect(log.updated.isEmpty && log.deleted.isEmpty && log.diaryChanges == 0)
    }

    // MARK: - Delete Food Entry

    @Test func deleteRemovesTheEntryThroughTheStore() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let target = food("Cake", at: date(15, 16), calories: 350)
        let kept = food("Tea", at: date(15, 17))
        store.replaceAllEntries([target, kept])
        let log = EffectLog()

        let deleted = try await DiaryShortcutService.deleteFoodEntry(target, store: store, effects: log.effects)
        #expect(deleted.name == "Cake")
        #expect(log.deleted == [target.id] && log.updated.isEmpty && log.diaryChanges == 1)
        #expect(FoodStore(observesExternalChanges: false, defaults: defaults).entries.map(\.id) == [kept.id])
        #expect(store.locallyDeletedIDs.contains(target.id), "an Apple Health recovery won't bring it back")

        let question = String(localized: Logic.deleteQuestion(for: target, energyUnit: .kcal))
        #expect(question.contains("Cake") && question.contains("350"))
        #expect(String(localized: Logic.deletedText(for: target)).contains("Cake"))
    }

    @Test func deleteRemovesOnlyTheConfirmedRowOfARepeatedID() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        // An old Apple Health restore left one id on two days.
        let id = UUID()
        let confirmed = food("Soup", at: date(14, 19), id: id)
        let otherDay = food("Soup", at: date(15, 19), id: id)
        let moved = food("Tea", at: date(15, 10))
        store.replaceAllEntries([confirmed, otherDay, moved])
        let log = EffectLog()

        try await DiaryShortcutService.deleteFoodEntry(confirmed, store: store, effects: log.effects)
        let saved = FoodStore(observesExternalChanges: false, defaults: defaults).entries
        #expect(saved.map(\.timestamp) == [otherDay.timestamp, moved.timestamp], "the row the question didn't show stays")
        #expect(log.updated.map(\.timestamp) == [otherDay.timestamp], "Apple Health is rewritten for the row that stays")
        #expect(log.deleted.isEmpty)

        // A row whose time changed after the question is not deleted.
        let asConfirmed = food("Tea", at: date(15, 9), id: moved.id)
        await #expect(throws: DiaryShortcutError.entryNotFound) {
            try await DiaryShortcutService.deleteFoodEntry(asConfirmed, store: store, effects: log.effects)
        }
        #expect(store.entries.contains { $0.id == moved.id })
    }

    @Test func theAppsStoreTakesAShortcutChangeBeforeItCanSaveOverIt() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        // The app's store as it was when the shortcut ran. A notification would reload it only later.
        let app = FoodStore(observesExternalChanges: false, defaults: defaults)
        let edited = food("Pasta", at: date(15, 13), calories: 600)
        let deleted = food("Cake", at: date(15, 16))
        let onScreen = food("Salad", at: date(15, 12))
        app.replaceAllEntries([edited, deleted, onScreen])
        let log = EffectLog()

        try await DiaryShortcutService.updateFoodEntry(
            id: edited.id, edit: .init(calories: 450),
            store: FoodStore(observesExternalChanges: false, defaults: defaults), appStore: app, effects: log.effects
        )
        try await DiaryShortcutService.deleteFoodEntry(
            deleted, store: FoodStore(observesExternalChanges: false, defaults: defaults), appStore: app, effects: log.effects
        )
        #expect(Set(app.entries.map(\.id)) == [edited.id, onScreen.id])
        #expect(app.entries.first { $0.id == edited.id }?.calories == 450)
        #expect(log.diaryChanges == 2, "the app's callbacks aren't connected yet, so the shortcut tells the widgets")

        // An edit made on screen right after saves the app's copy of the diary.
        var renamed = onScreen
        renamed.name = "Green salad"
        #expect(app.updateEntry(renamed))
        let saved = FoodStore(observesExternalChanges: false, defaults: defaults).entries
        #expect(saved.first { $0.id == edited.id }?.calories == 450, "the shortcut's edit is kept")
        #expect(!saved.contains { $0.id == deleted.id }, "the deleted entry doesn't come back")

        // Once the app has connected its callbacks, they alone tell the widgets.
        var appChanges = 0
        app.onEntriesChanged = { appChanges += 1 }
        try await DiaryShortcutService.updateFoodEntry(
            id: edited.id, edit: .init(calories: 500),
            store: FoodStore(observesExternalChanges: false, defaults: defaults), appStore: app, effects: log.effects
        )
        #expect(appChanges == 1 && log.diaryChanges == 2)
    }

    @Test func editAndDeleteWaitForAppleHealthAndKeepWhatFailedForLater() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let edited = food("Pasta", at: date(15, 13), calories: 600)
        let deleted = food("Cake", at: date(15, 16))
        store.replaceAllEntries([edited, deleted])
        let refused = EffectLog()
        refused.healthAccepts = false

        try await DiaryShortcutService.updateFoodEntry(
            id: edited.id, edit: .init(calories: 450), store: store, defaults: defaults, effects: refused.effects
        )
        #expect(refused.updated.map(\.calories) == [450], "the action returns only once Apple Health has answered")
        try await DiaryShortcutService.deleteFoodEntry(deleted, store: store, defaults: defaults, effects: refused.effects)
        #expect(refused.deleted == [deleted.id])
        #expect(pendingHealth(defaults).updates == [edited.id], "what Health refused is kept")
        #expect(pendingHealth(defaults).deletes == [deleted.id])

        // The app tries them again when it next opens, from the diary as it is then.
        let log = EffectLog()
        await DiaryShortcutService.retryPendingFoodHealth(in: store, defaults: defaults, effects: log.effects)
        #expect(log.updated.map(\.calories) == [450])
        #expect(log.deleted == [deleted.id])
        #expect(pendingHealth(defaults).updates.isEmpty && pendingHealth(defaults).deletes.isEmpty)
        await DiaryShortcutService.retryPendingFoodHealth(in: store, defaults: defaults, effects: log.effects)
        #expect(log.updated.count == 1 && log.deleted.count == 1, "what Health took is not sent again")
    }

    @Test func aRetryLeavesAppleHealthAloneForEntriesARestoreChanged() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let edited = food("Pasta", at: date(15, 13), calories: 600)
        let deleted = food("Cake", at: date(15, 16))
        store.replaceAllEntries([edited, deleted])
        let refused = EffectLog()
        refused.healthAccepts = false
        try await DiaryShortcutService.updateFoodEntry(
            id: edited.id, edit: .init(calories: 450), store: store, defaults: defaults, effects: refused.effects
        )
        try await DiaryShortcutService.deleteFoodEntry(deleted, store: store, defaults: defaults, effects: refused.effects)

        // An iCloud restore then put back a diary without the edited entry and with the deleted one.
        store.replaceAllEntries([deleted])
        let log = EffectLog()
        await DiaryShortcutService.retryPendingFoodHealth(in: store, defaults: defaults, effects: log.effects)
        #expect(log.updated.isEmpty && log.deleted.isEmpty)
        #expect(pendingHealth(defaults).updates.isEmpty && pendingHealth(defaults).deletes.isEmpty)
    }

    @Test(.timeLimit(.minutes(1)))
    func anOlderHealthWriteDoesNotClearAnEditSavedWhileItRan() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let entry = food("Pasta", at: date(15, 13), calories: 600)
        store.replaceAllEntries([entry])
        let refused = EffectLog()
        refused.healthAccepts = false
        try await DiaryShortcutService.updateFoodEntry(
            id: entry.id, edit: .init(calories: 450), store: store, defaults: defaults, effects: refused.effects
        )
        #expect(pendingHealth(defaults).updates == [entry.id])

        // The app opens and tries the write again; Apple Health is slow to answer.
        let gate = Gate()
        let slow = EffectLog()
        var slowEffects = slow.effects
        slowEffects.entryUpdated = { written in
            slow.updated.append(written)
            await gate.wait()
            return true
        }
        let retry = Task { await DiaryShortcutService.retryPendingFoodHealth(in: store, defaults: defaults, effects: slowEffects) }
        while !gate.isWaiting { await Task.yield() }

        // Meanwhile a shortcut edits the entry again, and Health refuses that write.
        let edit = Task {
            try await DiaryShortcutService.updateFoodEntry(
                id: entry.id, edit: .init(calories: 300), store: store, defaults: defaults, effects: refused.effects
            )
        }
        while refused.diaryChanges < 2 { await Task.yield() }
        #expect(refused.updated.map(\.calories) == [450], "the newer write waits for the one in progress")

        gate.open()
        await retry.value
        _ = try await edit.value
        #expect(slow.updated.map(\.calories) == [450])
        #expect(refused.updated.map(\.calories) == [450, 300], "the newer write follows the older one")
        #expect(pendingHealth(defaults).updates == [entry.id], "Health holds the older values, so the entry stays queued")

        // The next retry writes the entry as it is now.
        let log = EffectLog()
        await DiaryShortcutService.retryPendingFoodHealth(in: store, defaults: defaults, effects: log.effects)
        #expect(log.updated.map(\.calories) == [300])
        #expect(pendingHealth(defaults).updates.isEmpty)
    }

    @Test(.timeLimit(.minutes(1)))
    func editsToOneEntryReachAppleHealthOneAtATimeAndTheNewestOneCounts() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let entry = food("Pasta", at: date(15, 13), calories: 600)
        store.replaceAllEntries([entry])
        let gate = Gate()
        let log = EffectLog()
        var writing = 0
        var mostAtOnce = 0
        var effects = log.effects
        effects.entryUpdated = { written in
            writing += 1
            mostAtOnce = max(mostAtOnce, writing)
            log.updated.append(written)
            await gate.wait()
            writing -= 1
            return true
        }
        func edit(calories: Int) -> Task<FoodEntry, Error> {
            Task {
                try await DiaryShortcutService.updateFoodEntry(
                    id: entry.id, edit: .init(calories: calories), store: store, defaults: defaults, effects: effects
                )
            }
        }

        let first = edit(calories: 500)
        while !gate.isWaiting { await Task.yield() }
        // Two more edits are saved while Apple Health still works on the first.
        let second = edit(calories: 400)
        while log.diaryChanges < 2 { await Task.yield() }
        let third = edit(calories: 300)
        while log.diaryChanges < 3 { await Task.yield() }
        #expect(log.updated.map(\.calories) == [500], "the later writes wait for the one in progress")
        #expect(pendingHealth(defaults).updates == [entry.id])

        gate.open()
        _ = try await (first.value, second.value, third.value)
        #expect(mostAtOnce == 1)
        #expect(log.updated.map(\.calories) == [500, 300], "an edit replaced before its turn is not written")
        #expect(pendingHealth(defaults).updates.isEmpty, "the newest write clears the entry")
    }

    @Test(.timeLimit(.minutes(1)))
    func aDeleteSavedWhileAnEditIsWrittenIsWhatAppleHealthEndsWith() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let entry = food("Cake", at: date(15, 16), calories: 400)
        store.replaceAllEntries([entry])
        let gate = Gate()
        let log = EffectLog()
        var effects = log.effects
        effects.entryUpdated = { written in
            log.updated.append(written)
            await gate.wait()
            return true
        }

        let edit = Task {
            try await DiaryShortcutService.updateFoodEntry(
                id: entry.id, edit: .init(calories: 350), store: store, defaults: defaults, effects: effects
            )
        }
        while !gate.isWaiting { await Task.yield() }
        let edited = try #require(store.entries.first { $0.id == entry.id })
        let delete = Task {
            try await DiaryShortcutService.deleteFoodEntry(edited, store: store, defaults: defaults, effects: effects)
        }
        while log.diaryChanges < 2 { await Task.yield() }
        #expect(log.deleted.isEmpty, "the delete waits for the write in progress")

        gate.open()
        _ = try await (edit.value, delete.value)
        #expect(log.updated.map(\.calories) == [350] && log.deleted == [entry.id])
        #expect(pendingHealth(defaults).updates.isEmpty && pendingHealth(defaults).deletes.isEmpty)
    }
    @Test(.timeLimit(.minutes(1)))
    func aChangeMadeOnScreenWaitsForAShortcutsWriteToTheSameEntry() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let entry = food("Cake", at: date(15, 16), calories: 400)
        store.replaceAllEntries([entry])
        let gate = Gate()
        let log = EffectLog()
        var effects = log.effects
        effects.entryUpdated = { written in
            log.updated.append(written)
            await gate.wait()
            return true
        }
        let edit = Task {
            try await DiaryShortcutService.updateFoodEntry(
                id: entry.id, edit: .init(calories: 350), store: store, defaults: defaults, effects: effects
            )
        }
        while !gate.isWaiting { await Task.yield() }

        // The entry is then deleted on screen. HealthKitManager.deleteNutrition gives the
        // removal its turn in the entry's queue, as this stand-in for it does.
        let screenDelete = HealthKitManager.enqueueNutritionOperation(for: entry.id) { log.deleted.append(entry.id) }
        // Another entry's change does not wait for this one.
        let other = UUID()
        await HealthKitManager.enqueueNutritionOperation(for: other) { log.deleted.append(other) }.value
        #expect(log.deleted == [other], "the removal waits for the write in progress")

        gate.open()
        _ = try await edit.value
        await screenDelete.value
        #expect(log.updated.map(\.calories) == [350])
        #expect(log.deleted == [other, entry.id], "the removal comes after the write, so the samples stay gone")
        #expect(pendingHealth(defaults).updates.isEmpty && pendingHealth(defaults).deletes.isEmpty)
    }
    // MARK: - Entities and queries

    @Test func suggestionsPutTodayFirstNewestFirstAndAreCapped() {
        let now = date(15, 20)
        let yesterdayLate = food("Yesterday late", at: date(14, 23))
        let todayEarly = food("Today early", at: date(15, 7))
        let todayLate = food("Today late", at: date(15, 19))
        let older = food("Older", at: date(10, 12))
        let tomorrow = food("Planned", at: date(16, 9))
        let later = food("Planned later", at: date(18, 9))
        let entries = [older, later, todayEarly, yesterdayLate, tomorrow, todayLate]

        let names = Logic.suggestedEntries(from: entries, now: now, calendar: calendar).map(\.name)
        #expect(names == ["Today late", "Today early", "Yesterday late", "Older", "Planned", "Planned later"])
        #expect(Logic.suggestedEntries(from: entries, now: now, calendar: calendar, limit: 2).map(\.name) == ["Today late", "Today early"])
        #expect(Logic.suggestedEntries(from: entries, now: now, calendar: calendar, limit: -1).isEmpty)

        let many = (0..<60).map { food("Meal \($0)", at: date(1, 0).addingTimeInterval(Double($0) * 3_600)) }
        #expect(Logic.suggestedEntries(from: many, now: now, calendar: calendar).count == Logic.suggestionLimit)
    }

    @Test func anActionChangesTheRowThePickerOffered() async throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        // An old Apple Health restore left one id on two days, the older row saved first.
        let local = Calendar.current
        let now = date(15, 12)
        let id = UUID()
        let today = food("Soup", at: local.startOfDay(for: now).addingTimeInterval(3_600), calories: 500, id: id)
        let older = food("Soup", at: local.date(byAdding: .day, value: -1, to: today.timestamp)!, calories: 300, id: id)
        store.replaceAllEntries([older, today, food("Tea", at: today.timestamp.addingTimeInterval(60))])

        let offered = try #require(try DiaryShortcutService.suggestedEntities(store: store, now: now).first(where: { $0.id == id }))
        #expect(offered.time == today.timestamp)
        #expect(try DiaryShortcutService.entities(matching: "soup", store: store, now: now).map(\.time) == [today.timestamp])
        #expect(try DiaryShortcutService.entities(for: [id], store: store, now: now).map(\.time) == [today.timestamp],
                "a saved shortcut finds the row it offered")
        #expect(try DiaryShortcutService.foodEntry(id: id, store: store, now: now).timestamp == today.timestamp,
                "Delete Food Entry asks about that row")

        let log = EffectLog()
        let saved = try await DiaryShortcutService.updateFoodEntry(
            id: id, edit: .init(calories: 450), store: store, now: now, defaults: defaults, effects: log.effects
        )
        #expect(saved.timestamp == today.timestamp && saved.calories == 450)
        #expect(log.updated.map(\.timestamp) == [today.timestamp])
        let rows = FoodStore(observesExternalChanges: false, defaults: defaults).entries.filter { $0.id == id }
        #expect(rows.map(\.calories) == [300, 450], "the older row stays as it was")

        // A search can't offer the other row either, even when only its name matches.
        var renamed = older
        renamed.name = "Pasta"
        #expect(Logic.entries(matching: "pasta", in: [renamed, today], now: now, calendar: local).isEmpty)
    }

    @Test func aDuplicatedIDIsOfferedOnce() {
        let id = UUID()
        let entries = [food("Old copy", at: date(14, 9), id: id), food("New copy", at: date(15, 9), id: id)]
        let suggested = Logic.suggestedEntries(from: entries, now: date(15, 12), calendar: calendar)
        #expect(suggested.map(\.name) == ["New copy"])
    }

    @Test func searchMatchesEveryWordIgnoringCaseAndAccents() {
        let now = date(15, 20)
        let entries = [
            food("Crème brûlée", at: date(15, 9)),
            food("Chicken breast", at: date(14, 9)),
            food("Grilled chicken salad", at: date(15, 13)),
        ]
        #expect(Logic.entries(matching: "CHICKEN", in: entries, now: now, calendar: calendar).map(\.name)
            == ["Grilled chicken salad", "Chicken breast"])
        #expect(Logic.entries(matching: "salad chicken", in: entries, now: now, calendar: calendar).map(\.name)
            == ["Grilled chicken salad"])
        #expect(Logic.entries(matching: "creme brulee", in: entries, now: now, calendar: calendar).map(\.name) == ["Crème brûlée"])
        #expect(Logic.entries(matching: "pizza", in: entries, now: now, calendar: calendar).isEmpty)
        #expect(Logic.entries(matching: "  ", in: entries, now: now, calendar: calendar).count == 3, "empty search shows the suggestions")
    }

    @Test func theEntityCarriesTheEntrysValues() {
        let entry = food("Oats", at: date(15, 8), calories: 389, protein: 16.94, carbs: 66.27, fat: 6.9, meal: .breakfast)
        let entity = Logic.entity(for: entry, energyUnit: .kcal)
        #expect(entity.id == entry.id)
        #expect(entity.name == "Oats" && entity.title == "Oats")
        #expect(entity.calories == 389)
        #expect(entity.protein == 16.9 && entity.carbs == 66.3 && entity.fat == 6.9)
        #expect(entity.meal == .breakfast && entity.meal.mealType == .breakfast)
        #expect(entity.time == entry.timestamp)
        #expect(entity.detail.contains("389 kcal"))
        #expect(Logic.entity(for: food("  ", at: date(15, 8))).title == String(localized: "Food Entry", table: "DiaryShortcuts"))
        for meal in MealType.allCases {
            #expect(DiaryMealOption(meal).mealType == meal)
        }
    }

    @Test func entitiesAreFoundByIDInTheOrderAsked() throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let first = food("First", at: date(15, 8))
        let second = food("Second", at: date(15, 9))
        store.replaceAllEntries([first, second])
        let found = try DiaryShortcutService.entities(for: [second.id, UUID(), first.id], store: store)
        #expect(found.map(\.name) == ["Second", "First"])
    }

    // MARK: - Get Food Diary

    @Test func aDaysEntriesComeInTheOrderTheyWereEaten() {
        let entries = [food("Dinner", at: date(15, 19)), food("Breakfast", at: date(15, 8)),
                       food("Yesterday", at: date(14, 23, 59)), food("Tomorrow", at: date(16, 0))]
        #expect(Logic.dayEntries(from: entries, on: date(15, 12), calendar: calendar).map(\.name) == ["Breakfast", "Dinner"])
        #expect(Logic.dayEntries(from: entries, on: date(20, 12), calendar: calendar).isEmpty)
    }

    @Test func theSummaryAddsUpTheDay() {
        let entries = [food("A", at: date(15, 8), calories: 300, protein: 20.25, carbs: 30, fat: 10),
                       food("B", at: date(15, 12), calories: 550, protein: 40, carbs: 45.5, fat: 20)]
        let totals = Logic.totals(of: entries)
        #expect(totals == .init(entryCount: 2, calories: 850, protein: 60.25, carbs: 75.5, fat: 30))
        #expect(Logic.totals(of: []) == .init())

        let summary = String(localized: Logic.summary(of: totals, on: date(15, 12), energyUnit: .kcal))
        #expect(summary.contains("850 kcal"))
        for part in [MacroValueFormatter.display(60.25), MacroValueFormatter.display(75.5), "30"] {
            #expect(summary.contains(part), "\(part) in \(summary)")
        }
        let empty = String(localized: Logic.summary(of: .init(), on: date(15, 12)))
        #expect(!empty.isEmpty && !empty.contains("kcal"))
        let kilojoules = String(localized: Logic.summary(of: totals, on: date(15, 12), energyUnit: .kj))
        #expect(kilojoules.contains(EnergyUnit.kj.number(kcal: 850)))
    }

    @Test func diaryDayReturnsEntitiesAndTheSummary() throws {
        let (defaults, suite) = makeDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let now = Date()
        store.replaceAllEntries([food("Lunch", at: now, calories: 500),
                                 food("Old", at: now.addingTimeInterval(-3 * 86_400))])
        let day = try DiaryShortcutService.diaryDay(on: now, store: store)
        #expect(day.entities.map(\.name) == ["Lunch"])
        #expect(String(localized: day.summary).contains(EnergyUnit.current.number(kcal: 500)))
    }

    // MARK: - Shortcuts setup and strings

    @Test func theAppStaysWithinApplesLimitOfTenAppShortcuts() {
        #expect(FudAIShortcuts.appShortcuts.count <= 10)
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func everyStringShipsInEveryLanguage() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/DiaryShortcuts.xcstrings")
        #expect(strings.count >= 60)
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages + ["en"] {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty, "\(language) is missing \(key)")
                for form in forms {
                    #expect(
                        LocalizationCatalogTests.formatArguments(form) == LocalizationCatalogTests.formatArguments(key),
                        "\(language) \(form) does not match the arguments of \(key)"
                    )
                    for placeholder in ["${amount}", "${unit}", "${date}", "${entry}", "${startDate}", "${endDate}", "${format}"]
                    where key.contains(placeholder) {
                        #expect(form.contains(placeholder), "\(language) \(form) drops \(placeholder)")
                    }
                    if key.contains("Fud AI") {
                        #expect(form.contains("Fud AI"), "\(language) translated the app name in \(key)")
                    }
                }
            }
        }
    }

    /// The Siri phrase help shows each Log Water phrase exactly as Siri listens for it.
    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func siriPhraseHelpMatchesTheSpokenPhrases() throws {
        let phrases = try LocalizationCatalogTests.sourceStrings("calorietracker/AppShortcuts.xcstrings")
        let help = try LocalizationCatalogTests.sourceStrings("calorietracker/DiaryShortcuts.xcstrings")
        let entry = try #require(phrases["Log water in ${applicationName}"]?["localizations"] as? [String: Any])
        for language in LocalizationCatalogTests.appLanguages + ["en"] {
            let set = (entry[language] as? [String: Any])?["stringSet"] as? [String: Any]
            let spoken = (set?["values"] as? [String] ?? []).map { $0.replacingOccurrences(of: "${applicationName}", with: "Fud AI") }
            let shown = ["Log water in Fud AI", "Add water in Fud AI"].flatMap {
                LocalizationCatalogTests.translatedForms((help[$0]?["localizations"] as? [String: Any])?[language])
            }
            #expect(spoken == shown, "\(language)")
        }
    }

    @Test func errorsReadInTheUsersLanguage() {
        let errors: [DiaryShortcutError] = [
            .waterTrackingOff, .waterAmountOutOfRange(maximum: "5,000 ml"), .nothingToChange, .emptyName,
            .caloriesOutOfRange(maximum: "10,000"), .proteinOutOfRange(maximum: "1,000"),
            .carbsOutOfRange(maximum: "1,000"), .fatOutOfRange(maximum: "1,000"),
            .entryNotFound, .diaryUnreadable, .saveFailed,
        ]
        let texts = errors.compactMap(\.errorDescription)
        #expect(texts.count == errors.count)
        #expect(Set(texts).count == errors.count)
        #expect(DiaryShortcutError.waterAmountOutOfRange(maximum: "5,000 ml").errorDescription?.contains("5,000 ml") == true)
    }
}