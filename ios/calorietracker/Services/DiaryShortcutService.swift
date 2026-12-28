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
        on date: Date = DiaryDay.moment(),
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
    /// own, like SiriLoggingService, and runs them itself. The Apple Health ones say
    /// whether Health took the change: the action waits for them, because iOS can
    /// suspend the app as soon as it returns.
    struct FoodEffects {
        var entryUpdated: (FoodEntry) async -> Bool
        var entryDeleted: (UUID) async -> Bool
        var diaryChanged: (FoodStore) -> Void

        static var live: FoodEffects {
            FoodEffects(
                // Replaces the entry's Apple Health samples, as FoodStore.onEntryUpdated does.
                // Planned food has none until its day comes (FoodHealthSync writes it then).
                entryUpdated: { entry in
                    let health = HealthKitManager()
                    if MealPlanning.isPlanned(entry.timestamp) {
                        return await health.removeNutrition(entryID: entry.id)
                    }
                    return await health.replaceNutrition(for: entry)
                },
                // Removes them, as FoodStore.onEntryDeleted does.
                entryDeleted: { await HealthKitManager().removeNutrition(entryID: $0) },
                diaryChanged: { store in
                    // The widgets, the Watch and the reminders that depend on the diary.
                    SiriLoggingService.publishAfterFoodChange(foodStore: store)
                    // The open app's FoodStore reloads when it hears this.
                    FoodStore.postExternalChangeNotification()
                }
            )
        }
    }

    /// Apple Health changes from these actions that Health has not taken yet, by entry id.
    /// Each is queued before it starts and cleared once it succeeds, so one that fails, or
    /// is cut short when iOS suspends the app, is tried again when the app next opens, as
    /// water is. The keys start with "healthKit", which keeps them out of iCloud backups.
    static let pendingFoodUpdatesKey = "healthKitShortcutFoodUpdates"
    static let pendingFoodDeletesKey = "healthKitShortcutFoodDeletes"

    static func pendingFoodHealthIDs(forKey key: String, defaults: UserDefaults = .standard) -> Set<UUID> {
        Set((defaults.stringArray(forKey: key) ?? []).compactMap(UUID.init(uuidString:)))
    }

    private static func savePendingFoodHealthIDs(_ ids: Set<UUID>, forKey key: String, defaults: UserDefaults) {
        if ids.isEmpty {
            defaults.removeObject(forKey: key)
        } else {
            defaults.set(ids.map(\.uuidString).sorted(), forKey: key)
        }
    }

    /// The newest change queued for each entry, numbered in the order they were queued. A
    /// change that Health took clears its entry only while it is still the entry's newest:
    /// an edit saved meanwhile has its own write to come, and stays queued until that works.
    private static var newestFoodHealthChange: [UUID: Int] = [:]
    private static var foodHealthChangeCount = 0

    /// Queues an Apple Health change for `id` under `key` and gives it its turn among the
    /// entry's Apple Health changes. That queue is HealthKitManager's, which the diary on
    /// screen uses too: the changes to an entry reach Health one at a time, in the order the
    /// diary took them, so a delete made on screen while a shortcut's write is in progress
    /// comes after that write and not in the middle of it. Called in the same turn of the
    /// main actor as the diary save, before anything waits. The task returned ends once the
    /// change has had its turn.
    private static func startFoodHealthChange(
        _ id: UUID,
        forKey key: String,
        defaults: UserDefaults,
        change: @escaping () async -> Bool
    ) -> Task<Void, Never> {
        savePendingFoodHealthIDs(pendingFoodHealthIDs(forKey: key, defaults: defaults).union([id]), forKey: key, defaults: defaults)
        foodHealthChangeCount += 1
        let number = foodHealthChangeCount
        newestFoodHealthChange[id] = number
        return HealthKitManager.enqueueNutritionOperation(for: id) {
            // No longer the entry's newest: a later change is queued behind this one, or a
            // retry has already written the entry as it is now. Either covers this one.
            guard newestFoodHealthChange[id] == number, await change() else { return }
            finishFoodHealthChange(id, number: number, defaults: defaults)
        }
    }

    /// Clears `id` from the queue after Apple Health took change `number`, unless a newer
    /// change for the entry was queued while Health worked. Health then matches the diary
    /// for the entry, so nothing queued for it earlier is left to do either.
    private static func finishFoodHealthChange(_ id: UUID, number: Int?, defaults: UserDefaults) {
        guard newestFoodHealthChange[id] == number else { return }
        newestFoodHealthChange[id] = nil
        for key in [pendingFoodUpdatesKey, pendingFoodDeletesKey] {
            let pending = pendingFoodHealthIDs(forKey: key, defaults: defaults)
            if pending.contains(id) { savePendingFoodHealthIDs(pending.subtracting([id]), forKey: key, defaults: defaults) }
        }
    }

    /// Tries the queued Apple Health changes again, against the diary as it is when each
    /// one's turn comes: an entry is written from its current row, or removed while it is
    /// still gone. A queued change whose entry has since gone without being deleted, or came
    /// back, is dropped, as for water: an iCloud restore leaves Apple Health as it is.
    static func retryPendingFoodHealth(
        in store: FoodStore,
        defaults: UserDefaults = .standard,
        effects: FoodEffects? = nil
    ) async {
        // A diary that could not be read would make every queued entry look gone.
        guard !store.isPersistenceBlocked else { return }
        // Here, not as a default argument: an async function's defaults can't reach the main actor.
        let effects = effects ?? .live
        let ids = Set(store.entries.map(\.id))
        let updates = pendingFoodHealthIDs(forKey: pendingFoodUpdatesKey, defaults: defaults).intersection(ids)
        let deletes = pendingFoodHealthIDs(forKey: pendingFoodDeletesKey, defaults: defaults).subtracting(ids)
        savePendingFoodHealthIDs(updates, forKey: pendingFoodUpdatesKey, defaults: defaults)
        savePendingFoodHealthIDs(deletes, forKey: pendingFoodDeletesKey, defaults: defaults)
        for id in updates.sorted(by: { $0.uuidString < $1.uuidString }) {
            await HealthKitManager.enqueueNutritionOperation(for: id) {
                // Checked when its turn comes: while the changes before it ran, an action or
                // another retry can have written the entry, edited it or deleted it.
                guard pendingFoodHealthIDs(forKey: pendingFoodUpdatesKey, defaults: defaults).contains(id),
                      let entry = DiaryShortcutLogic.entry(withID: id, in: store.entries) else { return }
                let number = newestFoodHealthChange[id]
                guard await effects.entryUpdated(entry) else { return }
                finishFoodHealthChange(id, number: number, defaults: defaults)
            }.value
        }
        for id in deletes.sorted(by: { $0.uuidString < $1.uuidString }) {
            await HealthKitManager.enqueueNutritionOperation(for: id) {
                guard pendingFoodHealthIDs(forKey: pendingFoodDeletesKey, defaults: defaults).contains(id),
                      !store.entries.contains(where: { $0.id == id }) else { return }
                let number = newestFoodHealthChange[id]
                guard await effects.entryDeleted(id) else { return }
                finishFoodHealthChange(id, number: number, defaults: defaults)
            }.value
        }
    }

    /// The saved diary. Throws while an unreadable diary waits to be recovered in the
    /// app, so an action never answers from, or saves over, a diary it could not read.
    static func savedFoodStore() throws -> FoodStore {
        let store = FoodStore(observesExternalChanges: false)
        guard !store.isPersistenceBlocked else { throw DiaryShortcutError.diaryUnreadable }
        return store
    }

    /// The row that stands for `id`: the one a picker offers for it.
    static func foodEntry(id: UUID, store: FoodStore? = nil, now: Date = .now) throws -> FoodEntry {
        let store = try store ?? savedFoodStore()
        guard let entry = DiaryShortcutLogic.entry(withID: id, in: store.entries, now: now) else {
            throw DiaryShortcutError.entryNotFound
        }
        return entry
    }

    /// The entities for the ids that are still in the diary, in the order asked for, each
    /// from the row a picker offers for it.
    static func entities(for identifiers: [UUID], store: FoodStore? = nil, now: Date = .now) throws -> [FoodEntryEntity] {
        let store = try store ?? savedFoodStore()
        return identifiers
            .compactMap { DiaryShortcutLogic.entry(withID: $0, in: store.entries, now: now) }
            .map { DiaryShortcutLogic.entity(for: $0) }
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
    /// The row changed is the one a picker offers for the id, the row the user picked.
    @discardableResult
    static func updateFoodEntry(
        id: UUID,
        edit: DiaryShortcutLogic.FoodEdit,
        store: FoodStore? = nil,
        appStore: FoodStore? = nil,
        now: Date = .now,
        defaults: UserDefaults = .standard,
        effects: FoodEffects? = nil
    ) async throws -> FoodEntry {
        let effects = effects ?? .live
        // The app's store goes with the saved diary; a store passed in (tests) comes with its own or none.
        let appStore = store == nil ? liveFoodStore : appStore
        let store = try store ?? savedFoodStore()
        let current = try foodEntry(id: id, store: store, now: now)
        let updated = try DiaryShortcutLogic.applying(edit, to: current)
        guard DiaryShortcutLogic.differs(updated, from: current) else { return current }
        guard store.updateEntry(updated, replacingRowAt: current.timestamp) else { throw DiaryShortcutError.saveFailed }
        let saved = store.entries.first { $0.id == id && $0.timestamp == updated.timestamp } ?? updated
        let health = startFoodHealthChange(saved.id, forKey: pendingFoodUpdatesKey, defaults: defaults) {
            await effects.entryUpdated(saved)
        }
        diaryChanged(store, appStore: appStore, effects: effects)
        await health.value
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
        defaults: UserDefaults = .standard,
        effects: FoodEffects? = nil
    ) async throws -> FoodEntry {
        let effects = effects ?? .live
        let appStore = store == nil ? liveFoodStore : appStore
        let store = try store ?? savedFoodStore()
        guard let current = store.entries.first(where: { $0.id == confirmed.id && $0.timestamp == confirmed.timestamp }) else {
            throw DiaryShortcutError.entryNotFound
        }
        guard store.deletePreviewedEntries([current]) != nil else { throw DiaryShortcutError.saveFailed }
        let kept = store.entries.first(where: { $0.id == current.id })
        let key = kept == nil ? pendingFoodDeletesKey : pendingFoodUpdatesKey
        let health = startFoodHealthChange(current.id, forKey: key, defaults: defaults) {
            // Apple Health files both rows under the one id, so it is rewritten for the row that stays.
            if let kept { return await effects.entryUpdated(kept) }
            return await effects.entryDeleted(current.id)
        }
        diaryChanged(store, appStore: appStore, effects: effects)
        await health.value
        return current
    }

    /// After a saved change, before Apple Health is waited for. The app's store reloads now,
    /// in the same turn of the main actor as the save, so nothing on screen can save its
    /// older copy of the diary over the change. Once the app has connected its callbacks
    /// they update the widgets and reminders; before that (a shortcut can run in the
    /// background first) the effects do.
    private static func diaryChanged(_ store: FoodStore, appStore: FoodStore?, effects: FoodEffects) {
        appStore?.reloadFromDefaults()
        if appStore?.onEntriesChanged == nil { effects.diaryChanged(store) }
    }
}