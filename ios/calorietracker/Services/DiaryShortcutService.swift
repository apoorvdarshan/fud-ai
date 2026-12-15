import Foundation

/// Does the store work of the diary Shortcuts actions (#818, #819). A change is saved
/// through the same store methods the app's screens use, and then Apple Health, the
/// widgets, the Watch and the open app hear about it, as they do for SiriLoggingService.
enum DiaryShortcutService {

    // MARK: - Water

    /// The app's own water store and its Apple Health sync, handed over when the app
    /// starts. WaterStore has no way to hear about a change made by another store, so a
    /// shortcut logs into the app's store: the screens show the log at once, and a later
    /// log made on screen can't save an older copy of the diary over it.
    private(set) static weak var liveWaterStore: WaterStore?
    private(set) static weak var liveWaterHealthSync: WaterHealthSync?

    static func attach(waterStore: WaterStore, waterHealthSync: WaterHealthSync, foodStore: FoodStore) {
        liveWaterStore = waterStore
        liveWaterHealthSync = waterHealthSync
        liveFoodStore = foodStore
    }

    struct LoggedWater {
        let entry: WaterEntry
        /// Everything logged on the entry's day, this log included.
        let totalMilliliters: Int
        /// The unit the amount was given in. The answer uses it too.
        let unit: WaterUnit
    }

    /// Logs water the way the app's + menu does. With water tracking off nothing is
    /// logged and nothing is switched on: the action says so, as the Watch does.
    static func logWater(
        amount: Double,
        unit requestedUnit: WaterUnit?,
        on date: Date = .now,
        defaults: UserDefaults = .standard,
        store: WaterStore? = nil,
        healthSync: WaterHealthSync? = nil,
        publishSnapshot: @MainActor () -> Void = DiaryShortcutService.publishWidgetSnapshot
    ) async throws -> LoggedWater {
        guard defaults.bool(forKey: WaterSettings.enabledKey) else { throw DiaryShortcutError.waterTrackingOff }
        let unit = requestedUnit ?? DiaryShortcutLogic.waterUnit(in: defaults)
        let milliliters = try DiaryShortcutLogic.milliliters(amount: amount, unit: unit)

        // The app's Apple Health sync belongs with the app's store; a store passed in
        // (tests) comes with its own sync or none.
        let healthSync = store == nil ? liveWaterHealthSync : healthSync
        let store = store ?? liveWaterStore ?? WaterStore(defaults: defaults)
        guard !store.isPersistenceBlocked else { throw DiaryShortcutError.diaryUnreadable }
        let before = store.entries
        guard let entry = store.add(milliliters: milliliters, on: date) else { throw DiaryShortcutError.saveFailed }

        // The app connects these callbacks once its window is up. A shortcut can run
        // before that, in the background, so it does what they would have done.
        if store.onEntriesChanged == nil { publishSnapshot() }
        if store.onDiaryEdited == nil { healthSync?.diaryChanged(from: before, to: store.entries) }
        // The write to Apple Health is given the chance to finish before the action
        // ends. One that fails stays queued and is retried when the app next opens.
        await healthSync?.drain()

        return LoggedWater(entry: entry, totalMilliliters: store.total(on: date), unit: unit)
    }

    /// The widgets and the Watch read the water total from this snapshot.
    static func publishWidgetSnapshot() {
        guard let profile = UserProfile.load() else { return }
        WidgetSnapshotWriter.publish(foods: FoodStore(observesExternalChanges: false).entries, profile: profile)
    }

    // MARK: - Food

    /// The app's own FoodStore, handed over when the app starts. A shortcut changes the diary
    /// in a store read from disk just before, so it can't save over food Siri logged a moment
    /// earlier. The app's store then reloads in the same turn of the main actor, before a
    /// change made on screen can save its older copy of the diary over the shortcut's.
    private(set) static weak var liveFoodStore: FoodStore?

    /// What a saved change to the food diary sets off outside the store. The app's own
    /// FoodStore has these connected as callbacks; a shortcut works on a store of its
    /// own, like SiriLoggingService, and runs them itself.
    struct FoodEffects {
        var entryUpdated: (FoodEntry) -> Void
        var entryDeleted: (UUID) -> Void
        var diaryChanged: (FoodStore) -> Void

        static var live: FoodEffects {
            FoodEffects(
                // Replaces the entry's Apple Health samples, as FoodStore.onEntryUpdated does.
                entryUpdated: { HealthKitManager().updateNutrition(for: $0) },
                // Removes them, as FoodStore.onEntryDeleted does.
                entryDeleted: { HealthKitManager().deleteNutrition(entryID: $0) },
                diaryChanged: { store in
                    // The widgets, the Watch and the reminders that depend on the diary.
                    SiriLoggingService.publishAfterFoodChange(foodStore: store)
                    // The open app's FoodStore reloads when it hears this.
                    FoodStore.postExternalChangeNotification()
                }
            )
        }
    }

    /// The saved diary. Throws while an unreadable diary waits to be recovered in the
    /// app, so an action never answers from, or saves over, a diary it could not read.
    static func savedFoodStore() throws -> FoodStore {
        let store = FoodStore(observesExternalChanges: false)
        guard !store.isPersistenceBlocked else { throw DiaryShortcutError.diaryUnreadable }
        return store
    }

    static func foodEntry(id: UUID, store: FoodStore? = nil) throws -> FoodEntry {
        let store = try store ?? savedFoodStore()
        guard let entry = store.entries.first(where: { $0.id == id }) else { throw DiaryShortcutError.entryNotFound }
        return entry
    }

    /// The entities for the ids that are still in the diary, in the order asked for.
    static func entities(for identifiers: [UUID], store: FoodStore? = nil) throws -> [FoodEntryEntity] {
        let store = try store ?? savedFoodStore()
        var byID: [UUID: FoodEntry] = [:]
        for entry in store.entries where byID[entry.id] == nil {
            byID[entry.id] = entry
        }
        return identifiers.compactMap { byID[$0] }.map { DiaryShortcutLogic.entity(for: $0) }
    }

    static func suggestedEntities(store: FoodStore? = nil, now: Date = .now) throws -> [FoodEntryEntity] {
        let store = try store ?? savedFoodStore()
        return DiaryShortcutLogic.suggestedEntries(from: store.entries, now: now)
            .map { DiaryShortcutLogic.entity(for: $0) }
    }

    static func entities(matching query: String, store: FoodStore? = nil, now: Date = .now) throws -> [FoodEntryEntity] {
        let store = try store ?? savedFoodStore()
        return DiaryShortcutLogic.entries(matching: query, in: store.entries, now: now)
            .map { DiaryShortcutLogic.entity(for: $0) }
    }

    /// One day of the diary: its entries, earliest first, and the summary of what they add up to.
    static func diaryDay(
        on date: Date,
        store: FoodStore? = nil
    ) throws -> (entities: [FoodEntryEntity], summary: LocalizedStringResource) {
        let store = try store ?? savedFoodStore()
        let entries = DiaryShortcutLogic.dayEntries(from: store.entries, on: date)
        return (
            entries.map { DiaryShortcutLogic.entity(for: $0) },
            DiaryShortcutLogic.summary(of: DiaryShortcutLogic.totals(of: entries), on: date)
        )
    }

    /// Saves an edit with FoodStore.updateEntry, the method the Edit Food screen saves
    /// with, and returns the entry as it is now. An edit that changes nothing saves nothing.
    @discardableResult
    static func updateFoodEntry(
        id: UUID,
        edit: DiaryShortcutLogic.FoodEdit,
        store: FoodStore? = nil,
        appStore: FoodStore? = nil,
        effects: FoodEffects = .live
    ) throws -> FoodEntry {
        // The app's store goes with the saved diary; a store passed in (tests) comes with its own or none.
        let appStore = store == nil ? liveFoodStore : appStore
        let store = try store ?? savedFoodStore()
        let current = try foodEntry(id: id, store: store)
        let updated = try DiaryShortcutLogic.applying(edit, to: current)
        guard DiaryShortcutLogic.differs(updated, from: current) else { return current }
        guard store.updateEntry(updated) else { throw DiaryShortcutError.saveFailed }
        let saved = store.entries.first { $0.id == id } ?? updated
        effects.entryUpdated(saved)
        diaryChanged(store, appStore: appStore, effects: effects)
        return saved
    }

    /// Deletes the entry the user confirmed and returns it. Only that row goes, matched by id
    /// and time as Delete Food by Date does: old diaries can hold one id twice (an Apple
    /// Health restore), and the question showed one row.
    @discardableResult
    static func deleteFoodEntry(
        _ confirmed: FoodEntry,
        store: FoodStore? = nil,
        appStore: FoodStore? = nil,
        effects: FoodEffects = .live
    ) throws -> FoodEntry {
        let appStore = store == nil ? liveFoodStore : appStore
        let store = try store ?? savedFoodStore()
        guard let current = store.entries.first(where: { $0.id == confirmed.id && $0.timestamp == confirmed.timestamp }) else {
            throw DiaryShortcutError.entryNotFound
        }
        guard store.deletePreviewedEntries([current]) != nil else { throw DiaryShortcutError.saveFailed }
        if let kept = store.entries.first(where: { $0.id == current.id }) {
            // Apple Health files both rows under the one id, so it is rewritten for the row that stays.
            effects.entryUpdated(kept)
        } else {
            effects.entryDeleted(current.id)
        }
        diaryChanged(store, appStore: appStore, effects: effects)
        return current
    }

    /// After a saved change. The app's store reloads now, in the same turn of the main actor
    /// as the save, so nothing on screen can save its older copy of the diary over the change.
    /// Once the app has connected its callbacks they update the widgets and reminders; before
    /// that (a shortcut can run in the background first) the effects do.
    private static func diaryChanged(_ store: FoodStore, appStore: FoodStore?, effects: FoodEffects) {
        appStore?.reloadFromDefaults()
        if appStore?.onEntriesChanged == nil { effects.diaryChanged(store) }
    }
}