import Foundation
import SwiftUI

enum FoodLogSortOrder: String, CaseIterable, Identifiable {
    case standard
    case latestMealsFirst

    static let storageKey = "foodLogSortOrder"
    static let defaultOrder: FoodLogSortOrder = .standard

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .standard:
            LocalizedDisplayText.text("Breakfast → Lunch → Dinner", polish: "Śniadanie → Lunch → Kolacja")
        case .latestMealsFirst:
            LocalizedDisplayText.text("Latest Meals First", polish: "Najnowsze posiłki najpierw")
        }
    }

    static func order(for rawValue: String) -> FoodLogSortOrder {
        FoodLogSortOrder(rawValue: rawValue) ?? defaultOrder
    }
}

struct FoodLogMealGroup: Identifiable {
    let id: String
    let meal: MealType
    let entries: [FoodEntry]

    /// Combined nutrients for this meal group — the "chicken + pasta + sauce = one meal"
    /// total shown in the food-log section header. Sums the same fields the daily totals use.
    var totalCalories: Int { entries.reduce(0) { $0 + $1.calories } }
    var totalProtein: Double { entries.reduce(0) { $0 + $1.protein } }
    var totalCarbs: Double { entries.reduce(0) { $0 + $1.carbs } }
    var totalFat: Double { entries.reduce(0) { $0 + $1.fat } }
}

@Observable
class FoodStore {
    private(set) var entries: [FoodEntry] = [] {
        didSet {
            daysByStart.removeAll(keepingCapacity: true)
            entriesRevision &+= 1
        }
    }
    private(set) var entriesRevision = 0
    /// The day the app is on, for the screens that show `loggedEntries`: it moves on with
    /// `refreshDay`, so an app left open overnight counts what was planned for the new day.
    private(set) var currentDay: Date
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private var splitCache: (revision: Int, plannedStart: Date, firstPlanned: Date?, logged: [FoodEntry], planned: [FoodEntry])?
    @ObservationIgnored private var dayLookupCalendar: Calendar?
    @ObservationIgnored private var daysByStart: [Date: [FoodEntry]] = [:]
    var onEntriesChanged: (() -> Void)?
    var onEntryAdded: ((FoodEntry) -> Void)?
    var onEntryDeleted: ((UUID) -> Void)?
    var onEntryUpdated: ((FoodEntry) -> Void)?
    /// Only food someone just logged or a repeating food added: not a combined meal, a restore or an import.
    var onFoodLogged: ((FoodEntry) -> Void)?

    static let storageKey = "foodEntries"
    static let favoritesKey = "favoriteFoodEntries"
    private(set) var favorites: [FoodEntry] = [] {
        didSet { favoriteKeys = Set(favorites.map(\.favoriteKey)) }
    }
    /// Every row of a food list asks whether its food is a favorite.
    private var favoriteKeys: Set<String> = []
    private let observesExternalChanges: Bool
    private let defaults: UserDefaults
    private let entriesBlob: PersistedBlobGuard
    private let favoritesBlob: PersistedBlobGuard

    /// Number of diary rows that were unreadable on the last load and had to be
    /// skipped. The raw blob was backed up first, so nothing is lost.
    private(set) var droppedEntriesOnLoad = 0

    /// Backups written for diary blobs that could not be decoded. Surfaced so
    /// a future recovery UI can point at the file; the store never deletes them.
    var corruptBlobBackups: [PersistedBlobGuard.CorruptBackup] {
        entriesBlob.backups + favoritesBlob.backups
    }

    /// True while an unreadable diary blob is still on disk without a backup
    /// copy. Every mutation is refused in this state so the next save cannot
    /// replace the user's history with a one-entry list.
    var isPersistenceBlocked: Bool { entriesBlob.isWriteBlocked }

    static let externalChangeNotification = "ai.fud.foodEntriesDidChange"

    init(
        observesExternalChanges: Bool = true,
        defaults: UserDefaults = .standard,
        corruptBackupDirectory: URL? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.observesExternalChanges = observesExternalChanges
        self.defaults = defaults
        self.now = now
        self.currentDay = DiaryDay.today(now: now())
        self.entriesBlob = PersistedBlobGuard(defaults: defaults, key: Self.storageKey, backupDirectory: corruptBackupDirectory)
        self.favoritesBlob = PersistedBlobGuard(defaults: defaults, key: Self.favoritesKey, backupDirectory: corruptBackupDirectory)
        loadEntries(isInitialLoad: true)
        loadFavorites()
        if observesExternalChanges {
            startObservingExternalChanges()
        }
    }

    deinit {
        guard observesExternalChanges else { return }
        CFNotificationCenterRemoveObserver(
            CFNotificationCenterGetDarwinNotifyCenter(),
            UnsafeRawPointer(Unmanaged.passUnretained(self).toOpaque()),
            CFNotificationName(Self.externalChangeNotification as CFString),
            nil
        )
    }

    // MARK: - Logged and planned food

    /// The food that was eaten: every entry dated today or earlier (#840). Whatever adds up,
    /// averages, compares or reports food reads this. `entries` holds the food planned for
    /// later days as well, for what works on the diary as stored: ids, photos, backup, import,
    /// export, editing and deleting.
    var loggedEntries: [FoodEntry] { splitEntries().logged }

    /// Food on days after today, which counts once its day comes.
    var plannedEntries: [FoodEntry] { splitEntries().planned }

    /// Changes with `loggedEntries`: when the diary changes and when a new day begins.
    /// For the ids of tasks and caches built on it.
    var loggedRevision: String {
        "\(entriesRevision)@\(Int(currentDay.timeIntervalSince1970))"
    }

    /// Moves to the day it is now, so planned food whose day has come starts to count. Called
    /// when the app comes to the front and when the day, the clock or the time zone changes.
    func refreshDay() {
        let day = DiaryDay.today(now: now())
        guard day != currentDay else { return }
        currentDay = day
        onEntriesChanged?()
    }

    /// Splits the diary once per change and day: it can hold tens of thousands of entries, and
    /// screens ask on every redraw.
    private func splitEntries() -> (logged: [FoodEntry], planned: [FoodEntry]) {
        // Track both even when the answer comes from the cache.
        let entries = self.entries
        _ = currentDay
        let plannedStart = MealPlanning.plannedStart(now: now())
        // The split holds until food planned for later is due.
        if let splitCache, splitCache.revision == entriesRevision, plannedStart >= splitCache.plannedStart,
           splitCache.firstPlanned.map({ $0 >= plannedStart }) ?? true {
            return (splitCache.logged, splitCache.planned)
        }
        let planned = entries.filter { $0.timestamp >= plannedStart }
        let logged = planned.isEmpty ? entries : entries.filter { $0.timestamp < plannedStart }
        splitCache = (entriesRevision, plannedStart, planned.map(\.timestamp).min(), logged, planned)
        return (logged, planned)
    }

    var todayEntries: [FoodEntry] {
        entries(for: DiaryDay.today(now: now()))
    }

    var todayEntriesByMeal: [FoodLogMealGroup] {
        groupedEntries(todayEntries, order: .standard)
    }

    var todayCalories: Int {
        todayEntries.reduce(0) { $0 + $1.calories }
    }

    var todayProtein: Double {
        todayEntries.reduce(0) { $0 + $1.protein }
    }

    var todayCarbs: Double {
        todayEntries.reduce(0) { $0 + $1.carbs }
    }

    var todayFat: Double {
        todayEntries.reduce(0) { $0 + $1.fat }
    }

    // MARK: - Date-parameterized queries

    func entries(for date: Date, calendar: Calendar = .current) -> [FoodEntry] {
        // Track changes even when the lookup hits the cache.
        let entries = self.entries
        guard let day = calendar.dateInterval(of: .day, for: date) else { return [] }
        if calendar != dayLookupCalendar {
            dayLookupCalendar = calendar
            daysByStart.removeAll(keepingCapacity: true)
        }
        if let cached = daysByStart[day.start] { return cached }

        let matches = entries
            .filter { $0.timestamp >= day.start && $0.timestamp < day.end }
            .sorted { $0.timestamp > $1.timestamp }
        // Home repeatedly requests the same day for each nutrient and the week
        // strip. Keep a few weeks warm without retaining the full diary twice.
        if daysByStart.count >= 28 { daysByStart.removeAll(keepingCapacity: true) }
        daysByStart[day.start] = matches
        return matches
    }

    func entriesByMeal(for date: Date, order: FoodLogSortOrder = .standard) -> [FoodLogMealGroup] {
        let dayEntries = entries(for: date)
        return groupedEntries(dayEntries, order: order)
    }

    private func groupedEntries(_ dayEntries: [FoodEntry], order: FoodLogSortOrder) -> [FoodLogMealGroup] {
        switch order {
        case .standard:
            return MealType.allCases.compactMap { meal in
                let mealEntries = dayEntries.filter { $0.mealType == meal }
                guard !mealEntries.isEmpty else { return nil }
                return FoodLogMealGroup(id: "standard-\(meal.rawValue)", meal: meal, entries: mealEntries)
            }
        case .latestMealsFirst:
            return latestMealRuns(dayEntries)
        }
    }

    private func latestMealRuns(_ dayEntries: [FoodEntry]) -> [FoodLogMealGroup] {
        var groups: [FoodLogMealGroup] = []
        var currentMeal: MealType?
        var currentEntries: [FoodEntry] = []

        func appendCurrentGroup() {
            guard let meal = currentMeal, !currentEntries.isEmpty else { return }
            let firstEntryID = currentEntries.first?.id.uuidString ?? UUID().uuidString
            groups.append(FoodLogMealGroup(
                id: "latest-\(groups.count)-\(meal.rawValue)-\(firstEntryID)",
                meal: meal,
                entries: currentEntries
            ))
        }

        for entry in dayEntries {
            if entry.mealType == currentMeal {
                currentEntries.append(entry)
            } else {
                appendCurrentGroup()
                currentMeal = entry.mealType
                currentEntries = [entry]
            }
        }

        appendCurrentGroup()
        return groups
    }

    func calories(for date: Date) -> Int {
        entries(for: date).reduce(0) { $0 + $1.calories }
    }

    func protein(for date: Date) -> Double {
        entries(for: date).reduce(0) { $0 + $1.protein }
    }

    func carbs(for date: Date) -> Double {
        entries(for: date).reduce(0) { $0 + $1.carbs }
    }

    func fat(for date: Date) -> Double {
        entries(for: date).reduce(0) { $0 + $1.fat }
    }

    // MARK: - Micronutrient aggregation

    func nutrients(for date: Date) -> DayNutrients {
        DayNutrients(entries(for: date))
    }

    func aminoAcidTotals(for date: Date) -> [AminoAcid: Double] {
        AminoAcidEstimates.dailyTotals(entries(for: date))
    }

    // MARK: - Recents / Frequent
    // Food that was eaten: what is only planned is neither recent nor frequent yet.

    func recentEntries(days: Int = 30, now: Date = .now) -> [FoodEntry] {
        let cutoff = Calendar.current.date(byAdding: .day, value: -days, to: now) ?? now
        let plannedStart = MealPlanning.plannedStart(now: now)
        return entries
            .filter { $0.timestamp >= cutoff && $0.timestamp < plannedStart }
            .sorted { $0.timestamp > $1.timestamp }
    }

    func frequentGroups(days: Int = 90, now: Date = .now) -> [FrequentFoodGroup] {
        Self.frequentGroups(in: entries, days: days, now: now)
    }

    nonisolated static func frequentGroups(in entries: [FoodEntry], days: Int, now: Date) -> [FrequentFoodGroup] {
        let cutoff = Calendar.current.date(byAdding: .day, value: -days, to: now) ?? now
        let plannedStart = MealPlanning.plannedStart(now: now)
        var aggregates: [String: (count: Int, template: FoodEntry)] = [:]
        for entry in entries where entry.timestamp >= cutoff && entry.timestamp < plannedStart {
            let key = "\(entry.name.lowercased())|\(entry.calories)"
            if let current = aggregates[key] {
                let newCount = current.count + 1
                let template = entry.timestamp > current.template.timestamp ? entry : current.template
                aggregates[key] = (newCount, template)
            } else {
                aggregates[key] = (1, entry)
            }
        }
        return aggregates.map { _, pair in
            FrequentFoodGroup(template: pair.template, count: pair.count)
        }
        .sorted { lhs, rhs in
            if lhs.count != rhs.count { return lhs.count > rhs.count }
            return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
        }
    }

    // MARK: - Favorites

    func isFavorite(_ entry: FoodEntry) -> Bool {
        favoriteKeys.contains(entry.favoriteKey)
    }

    func toggleFavorite(_ entry: FoodEntry) {
        guard !favoritesBlob.isWriteBlocked else { return }
        if let index = favorites.firstIndex(where: { $0.favoriteKey == entry.favoriteKey }) {
            favorites.remove(at: index)
        } else {
            // Remove any existing entry with same id to prevent duplicates
            favorites.removeAll { $0.id == entry.id }
            // Make sure the favorite has its own on-disk JPEG before persisting.
            // Without this, favoriting an entry that hasn't been through
            // addEntry() yet (e.g. straight from the Food Result review screen)
            // would persist with imageData = bytes-in-memory-only — and since
            // FoodEntry.encode drops raw bytes by design, the favorite would
            // come back image-less on the next launch.
            var favorite = entry
            // A favorite is a template for new entries, not one the repeating food logged.
            favorite.repeatingFoodID = nil
            offloadImageToDiskIfNeeded(&favorite)
            favorites.append(favorite)
        }
        saveFavorites()
    }

    func moveFavorite(from source: IndexSet, to destination: Int) {
        guard !favoritesBlob.isWriteBlocked else { return }
        favorites.move(fromOffsets: source, toOffset: destination)
        saveFavorites()
    }

    private func saveFavorites() {
        if favoritesBlob.save(favorites) {
            defaults.synchronize()
        }
    }

    private func loadFavorites() {
        switch favoritesBlob.loadList(FoodEntry.self) {
        case .missing:
            favorites = []
        case .decoded(let decoded, _):
            favorites = decoded
        case .corrupt:
            // Keep whatever is in memory; the unreadable blob has been backed up
            // and `saveFavorites` stays blocked until that copy exists.
            break
        }
    }

    // MARK: - CRUD

    /// `evenDuringFast` is for food ChatGPT already told the person it saved.
    @discardableResult
    func addEntry(_ entry: FoodEntry, evenDuringFast: Bool = false) -> Bool {
        guard !isPersistenceBlocked else { return false }
        // A fast stops food eaten now, not a meal planned for a later day (#840).
        guard evenDuringFast || MealPlanning.isPlanned(entry.timestamp, now: now())
                || FastingStore.persistedActiveSession(defaults: defaults) == nil else { return false }
        var entry = entry
        let previousFilenames = Set(entry.allImageFilenames)
        let photosToExport = (entry.imageData.map { [$0] } ?? []) + entry.additionalImageData
        offloadImageToDiskIfNeeded(&entry)
        entries.append(entry)
        guard saveEntries() else {
            entries.removeLast()
            for filename in Set(entry.allImageFilenames).subtracting(previousFilenames)
                where !isImageStillReferenced(filename: filename, excludingEntryID: entry.id) {
                FoodImageStore.shared.delete(filename: filename)
            }
            return false
        }
        exportLoggedMealPhotos(photosToExport)
        onEntriesChanged?()
        onEntryAdded?(entry)
        onFoodLogged?(entry)
        ReviewPrompter.foodWasLogged()
        return true
    }

    private func exportLoggedMealPhotos(_ photoData: [Data]) {
        guard !photoData.isEmpty else { return }
        for data in photoData {
            MealPhotoGalleryExport.saveToGalleryIfEnabled(data: data)
        }
    }

    /// Whether the logged food is still there as it was logged, without an emoji of its own.
    func stillNeedsAutomaticEmoji(_ entry: FoodEntry) -> Bool { rowNeedingEmoji(entry) != nil }

    /// Fills in the emoji of a food that was just logged. Nothing else about it changes, so this
    /// is not an edit: Apple Health isn't written again, only the widgets and the Watch are.
    @discardableResult
    func setAutomaticEmoji(_ emoji: String, for entry: FoodEntry) -> Bool {
        guard !isPersistenceBlocked, let index = rowNeedingEmoji(entry) else { return false }
        let previous = entries[index].emoji
        entries[index].emoji = emoji
        guard saveEntries() else {
            entries[index].emoji = previous
            return false
        }
        onEntriesChanged?()
        return true
    }

    private func rowNeedingEmoji(_ entry: FoodEntry) -> Int? {
        entries.firstIndex { $0.id == entry.id && $0.name == entry.name && $0.needsAutomaticEmoji }
    }

    /// Replaces the row with the entry's id. `timestamp` picks the row when an old diary
    /// holds the id more than once (an Apple Health restore); without it the first is replaced.
    @discardableResult
    func updateEntry(_ entry: FoodEntry, replacingRowAt timestamp: Date? = nil) -> Bool {
        guard !isPersistenceBlocked else { return false }
        guard let index = entries.firstIndex(where: {
            $0.id == entry.id && (timestamp == nil || $0.timestamp == timestamp)
        }) else { return false }
        let previous = entries[index]
        let previousFilenames = Set(previous.allImageFilenames)
        var entry = entry
        // The same row stays logged by the same repeating food (#805), whichever screen
        // rebuilt it and whatever day it moved to.
        if entry.repeatingFoodID == nil { entry.repeatingFoodID = previous.repeatingFoodID }
        // Resolve a legacy ID against the original date before the edit moves it out of range.
        if entry.repeatingFoodID == nil, previous.timestamp != entry.timestamp,
           RepeatingFoodRules.mayBeLegacyEntry(previous) {
            entry.repeatingFoodID = RepeatingFoodStore(defaults: defaults).repeatingFood(for: previous)?.id
        }
        // A photo that takes the place of a removed one gets its own file, as thumbnails are kept by name.
        offloadImageToDiskIfNeeded(&entry) { filename, id in
            previousFilenames.contains(filename) || self.isImageStillReferenced(filename: filename, excludingEntryID: id)
        }
        entries[index] = entry
        guard saveEntries() else {
            entries[index] = previous
            for filename in Set(entry.allImageFilenames).subtracting(previousFilenames)
                where !isImageStillReferenced(filename: filename, excludingEntryID: entry.id) {
                FoodImageStore.shared.delete(filename: filename)
            }
            return false
        }
        let removedFilenames = previousFilenames.subtracting(entry.allImageFilenames)
        for filename in removedFilenames where !isImageStillReferenced(filename: filename, excludingEntryID: entry.id) {
            FoodImageStore.shared.delete(filename: filename)
        }
        onEntriesChanged?()
        // Single callback so HealthKit can serialize delete-then-write atomically.
        onEntryUpdated?(entry)
        return true
    }

    @discardableResult
    func deleteEntry(_ entry: FoodEntry) -> Bool {
        guard !isPersistenceBlocked, entries.contains(where: { $0.id == entry.id }) else { return false }
        let id = entry.id
        let previous = entries
        entries.removeAll { $0.id == id }
        guard saveEntries() else {
            entries = previous
            return false
        }
        // Skip the disk-delete when a favorite (or another entry) still
        // references this filename. Without this guard, favoriting a meal,
        // deleting the log entry, and relaunching wipes the favorite's image
        // because both rows share the same fudai-image-<uuid>.jpg.
        for filename in entry.allImageFilenames where !isImageStillReferenced(filename: filename, excludingEntryID: id) {
            FoodImageStore.shared.delete(filename: filename)
        }
        onEntriesChanged?()
        onEntryDeleted?(id)
        return true
    }

    /// Delete every row present in the preview whose timestamp has not changed.
    func deletePreviewedEntries(_ preview: [FoodEntry]) -> [UUID]? {
        guard !isPersistenceBlocked else { return nil }
        // Old diaries can hold the same id at different times (HealthKit restores).
        // Keep every previewed pair so confirmation deletes all previewed rows and
        // never a same-id row outside the selected range.
        let previewed = Dictionary(grouping: preview.map { (id: $0.id, timestamp: $0.timestamp) }, by: \.id)
            .mapValues { Set($0.map(\.timestamp)) }
        let matches: (FoodEntry) -> Bool = { previewed[$0.id]?.contains($0.timestamp) == true }
        let removed = entries.filter(matches)
        guard !removed.isEmpty else { return [] }
        let previous = entries
        entries.removeAll(where: matches)
        guard saveEntries() else {
            entries = previous
            return nil
        }
        // A later HealthKit recovery must not resurrect locally deleted meals whose
        // Health copies remain (alsoHealth off, or an in-flight recovery).
        var deleted = locallyDeletedIDs
        deleted.formUnion(removed.map(\.id))
        defaults.set(Array(deleted.map(\.uuidString)), forKey: Self.locallyDeletedFoodIdsKey)
        // The removed rows are already gone from `entries`, so any surviving row —
        // including a kept same-id duplicate — counts as a reference now.
        deleteUnusedPhotos(removed.flatMap(\.allImageFilenames))
        onEntriesChanged?()
        return removed.map(\.id)
    }

    /// Ids deleted locally that a HealthKit recovery must skip; their Health copies
    /// may still exist when the deletion was local-only or a recovery was in flight.
    var locallyDeletedIDs: Set<UUID> {
        Set((defaults.stringArray(forKey: Self.locallyDeletedFoodIdsKey) ?? [])
            .compactMap(UUID.init(uuidString:)))
    }

    private static let locallyDeletedFoodIdsKey = "locallyDeletedFoodIds"

    /// Merge selected diary foods into one combined meal and remove the originals.
    @discardableResult
    func combineIntoMeal(ids: Set<UUID>) -> FoodEntry? {
        guard !isPersistenceBlocked else { return nil }
        guard ids.count >= 2 else { return nil }
        let selected = entries.filter { ids.contains($0.id) }
        guard selected.count >= 2 else { return nil }
        guard selected.allSatisfy({ MealPlanning.isPlanned($0.timestamp, now: now()) })
                || FastingStore.persistedActiveSession(defaults: defaults) == nil else { return nil }
        var combined = CombinedMeal.combine(selected)
        offloadImageToDiskIfNeeded(&combined)
        let favoriteFilenames = Set(favorites.flatMap(\.allImageFilenames))
        for old in selected {
            for filename in old.allImageFilenames {
                if favoriteFilenames.contains(filename) { continue }
                if combined.allImageFilenames.contains(filename) { continue }
                if isImageStillReferenced(filename: filename, excludingEntryID: old.id) { continue }
                FoodImageStore.shared.delete(filename: filename)
            }
            onEntryDeleted?(old.id)
        }
        entries = entries.filter { !ids.contains($0.id) } + [combined]
        saveEntries()
        onEntriesChanged?()
        onEntryAdded?(combined)
        ReviewPrompter.foodWasLogged()
        return combined
    }

    func reloadFromDefaults() {
        loadEntries(isInitialLoad: false)
        loadFavorites()
        onEntriesChanged?()
    }

    func replaceAllEntries(_ newEntries: [FoodEntry]) {
        guard !isPersistenceBlocked else { return }
        // Delete on-disk JPEGs for any entry that's about to be removed —
        // otherwise Clear Food Log / Delete All Data orphan files in
        // Application Support forever. Skip files that a favorite, a repeating
        // food or a surviving entry still references (same filename, different id).
        let surviving = Set(newEntries.map(\.id))
        var reserved = Set(newEntries.flatMap(\.allImageFilenames))
        reserved.formUnion(favorites.flatMap(\.allImageFilenames))
        let repeatingPhotos = RepeatingFoodStore.photoFilenames(in: defaults)
        reserved.formUnion(repeatingPhotos ?? [])
        // Resolve potential JPEG collisions once for the whole batch. A re-logged
        // meal can use another entry's filename, including an ingredient photo.
        var owners = [String: Set<UUID>]()
        for old in entries {
            for filename in old.allImageFilenames {
                owners[filename, default: []].insert(old.id)
                if repeatingPhotos == nil || surviving.contains(old.id) || reserved.contains(filename) { continue }
                FoodImageStore.shared.delete(filename: filename)
            }
        }
        entries = newEntries.map { original in
            var entry = original
            offloadImageToDiskIfNeeded(&entry) { filename, id in
                // Reserve each new write too: old backups can have duplicate IDs.
                guard reserved.insert(filename).inserted else { return true }
                guard let ids = owners[filename] else { return false }
                return ids.count > 1 || !ids.contains(id)
            }
            return entry
        }
        saveEntries()
        onEntriesChanged?()
    }

    /// Applies a validated diary import in one local write, then mirrors the
    /// resulting ID changes to Apple Health through the existing callbacks.
    /// Entries whose IDs survive the import are updates; new IDs are additions.
    func replaceEntriesFromImport(_ newEntries: [FoodEntry]) {
        guard !isPersistenceBlocked else { return }
        let oldIDs = Set(entries.map(\.id))
        let newIDs = Set(newEntries.map(\.id))
        let removedIDs = oldIDs.subtracting(newIDs)
        let updatedEntries = newEntries.filter { oldIDs.contains($0.id) }
        let addedEntries = newEntries.filter { !oldIDs.contains($0.id) }

        replaceAllEntries(newEntries)

        removedIDs.forEach { onEntryDeleted?($0) }
        updatedEntries.forEach { onEntryUpdated?($0) }
        addedEntries.forEach { onEntryAdded?($0) }
    }

    /// Upserts `cloudEntries` (iCloud restore, HealthKit recovery) by id.
    /// Duplicate ids — in the local list, the incoming batch, or across both —
    /// resolve newest-wins instead of trapping in `Dictionary(uniqueKeysWithValues:)`.
    func mergeWithCloudEntries(_ cloudEntries: [FoodEntry]) {
        guard !isPersistenceBlocked else { return }
        entries = Self.mergingByID(entries, with: cloudEntries)
        saveEntries()
        onEntriesChanged?()
    }

    /// Order-preserving upsert: existing rows keep their position, later
    /// duplicates of the same id replace earlier ones, new ids append.
    static func mergingByID(_ existing: [FoodEntry], with incoming: [FoodEntry]) -> [FoodEntry] {
        var order: [UUID] = []
        var byID: [UUID: FoodEntry] = [:]
        for var entry in existing + incoming {
            // A copy from Apple Health has no repeating food link; the row it replaces keeps it.
            if entry.repeatingFoodID == nil { entry.repeatingFoodID = byID[entry.id]?.repeatingFoodID }
            if byID.updateValue(entry, forKey: entry.id) == nil {
                order.append(entry.id)
            }
        }
        return order.compactMap { byID[$0] }
    }

    func reprocessEntry(_ entry: FoodEntry, withNote note: String) async throws -> GeminiService.FoodAnalysis {
        // A photo just added on the edit page has no file until the entry is saved.
        let added = entry.imageFilename == nil ? entry.imageData.flatMap(UIImage.init(data:)) : nil
        let images = (added.map { [$0] } ?? []) + entry.allImageFilenames.compactMap {
            FoodImageStore.shared.load(filename: $0).flatMap(UIImage.init(data:))
        }
        let description = Self.reprocessDescription(for: entry, note: note)
        return try await reprocessWithHostedQuota(
            images: images,
            description: description,
            progressiveMeal: entry.progressiveMeal
        )
    }

    @MainActor
    private func reprocessWithHostedQuota(
        images: [UIImage],
        description: String,
        progressiveMeal: Bool
    ) async throws -> GeminiService.FoodAnalysis {
        try await AIGate.runWithHostedQuota(.reprocessMeal) {
            if !images.isEmpty {
                return try await GeminiService.analyzeFood(
                    images: images,
                    description: description,
                    progressiveMeal: progressiveMeal,
                    skipHostedMetering: true
                )
            }
            return try await GeminiService.analyzeTextInput(description: description, skipHostedMetering: true)
        }
    }

    private static func reprocessDescription(for entry: FoodEntry, note: String) -> String {
        var parts: [String] = []
        let name = entry.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !name.isEmpty { parts.append(name) }
        if let qty = entry.selectedServingQuantity, qty > 0,
           let unit = entry.selectedServingUnit?.trimmingCharacters(in: .whitespacesAndNewlines), !unit.isEmpty {
            let q = qty.truncatingRemainder(dividingBy: 1) == 0 ? String(Int(qty)) : String(qty)
            parts.append("\(q) \(unit)")
        } else if let grams = entry.servingSizeGrams, grams > 0 {
            parts.append("\(Int(grams)) g")
        }
        let base = parts.joined(separator: ", ")
        let trimmedNote = note.trimmingCharacters(in: .whitespacesAndNewlines)
        if base.isEmpty { return trimmedNote }
        if trimmedNote.isEmpty { return base }
        return "\(base). \(trimmedNote)"
    }

    /// If `entry` carries in-memory `imageData` but no `imageFilename`, write
    /// the bytes to disk and stamp the filename onto the entry. No-op when
    /// there are no bytes, or when a filename is already set (idempotent).
    /// The 4 MiB UserDefaults cap demands we never persist raw bytes.
    private func offloadImageToDiskIfNeeded(
        _ entry: inout FoodEntry,
        isReferenced: ((String, UUID) -> Bool)? = nil
    ) {
        let referenced = isReferenced ?? isImageStillReferenced
        if entry.imageFilename == nil, let data = entry.imageData {
            let storageID = referenced("\(entry.id.uuidString).jpg", entry.id) ? UUID() : entry.id
            entry.imageFilename = FoodImageStore.shared.store(data: data, for: storageID)
        }
        if entry.additionalImageFilenames.count < entry.additionalImageData.count {
            var filenames = entry.additionalImageFilenames
            for index in filenames.count..<entry.additionalImageData.count {
                let storageID = referenced("\(entry.id.uuidString)-\(index + 1).jpg", entry.id)
                    ? UUID() : entry.id
                if let filename = FoodImageStore.shared.store(
                    data: entry.additionalImageData[index],
                    for: storageID,
                    index: index + 1
                ) {
                    filenames.append(filename)
                }
            }
            entry.additionalImageFilenames = filenames
        }
        // Parent capture order identifies the completed progressive meal.
        // Ingredient photos remain on their ingredients; flattening them here
        // would make an ingredient image look like the final meal capture.
        var seen = Set<String>()
        let parentFilenames = ((entry.imageFilename.map { [$0] } ?? []) + entry.additionalImageFilenames)
            .filter { seen.insert($0).inserted }
        if entry.imageFilename == nil {
            entry.imageFilename = parentFilenames.first ?? entry.ingredients.flatMap(\.allImageFilenames).first
        }
        entry.additionalImageFilenames = parentFilenames.filter { $0 != entry.imageFilename }
    }

    /// Used by deleteEntry / replaceAllEntries to decide whether the on-disk
    /// JPEG can safely be removed. A filename can be shared by a logged entry
    /// + a favorite (same `id`, same generated `fudai-image-<uuid>.jpg`), by
    /// two logged entries that came from the same favorite re-log, or by a
    /// repeating food and every entry it logged.
    private func isImageStillReferenced(filename: String, excludingEntryID: UUID) -> Bool {
        if entries.contains(where: { $0.id != excludingEntryID && $0.allImageFilenames.contains(filename) }) {
            return true
        }
        if favorites.contains(where: { $0.allImageFilenames.contains(filename) }) { return true }
        return RepeatingFoodStore.photoFilenames(in: defaults)?.contains(filename) ?? true
    }

    /// Deletes the files among `filenames` that no entry, favorite or repeating food uses.
    func deleteUnusedPhotos(_ filenames: some Collection<String>) {
        guard !filenames.isEmpty, !isPersistenceBlocked,
              var used = RepeatingFoodStore.photoFilenames(in: defaults) else { return }
        used.formUnion(entries.flatMap(\.allImageFilenames))
        used.formUnion(favorites.flatMap(\.allImageFilenames))
        for filename in Set(filenames).subtracting(used) {
            FoodImageStore.shared.delete(filename: filename)
        }
    }

    /// Writes the photos `food` only holds in memory to files, for a food kept outside the
    /// diary, and drops the bytes. Returns the names of the files it wrote.
    func movePhotosToFiles(_ food: inout FoodEntry) -> Set<String> {
        let previousFilenames = Set(food.allImageFilenames)
        offloadImageToDiskIfNeeded(&food)
        food.imageData = nil
        food.additionalImageData = []
        return Set(food.allImageFilenames).subtracting(previousFilenames)
    }

    private func startObservingExternalChanges() {
        CFNotificationCenterAddObserver(
            CFNotificationCenterGetDarwinNotifyCenter(),
            UnsafeRawPointer(Unmanaged.passUnretained(self).toOpaque()),
            { _, observer, _, _, _ in
                guard let observer else { return }
                let store = Unmanaged<FoodStore>.fromOpaque(observer).takeUnretainedValue()
                DispatchQueue.main.async {
                    store.reloadFromExternalChange()
                }
            },
            Self.externalChangeNotification as CFString,
            nil,
            .deliverImmediately
        )
    }

    private func reloadFromExternalChange() {
        loadEntries(isInitialLoad: false)
        onEntriesChanged?()
    }

    static func postExternalChangeNotification() {
        CFNotificationCenterPostNotification(
            CFNotificationCenterGetDarwinNotifyCenter(),
            CFNotificationName(externalChangeNotification as CFString),
            nil,
            nil,
            true
        )
    }

    @discardableResult
    private func saveEntries() -> Bool {
        // UserDefaults accepts this value immediately and flushes asynchronously.
        // A synchronize() failure would not undo that accepted write, so it must
        // not trigger an in-memory rollback or deletion of the saved photos.
        entriesBlob.saveLongList(entries)
    }

    private func loadEntries(isInitialLoad: Bool) {
        switch entriesBlob.loadLongList(FoodEntry.self) {
        case .missing:
            droppedEntriesOnLoad = 0
            entries = []
            return
        case .decoded(let decoded, let dropped):
            droppedEntriesOnLoad = dropped
            entries = decoded
        case .corrupt:
            // The blob is unreadable and has been backed up (or writes are
            // blocked until it is). On first launch there is nothing else to
            // show; on a reload keep the good in-memory copy rather than
            // replacing the user's diary with an empty list.
            if isInitialLoad { entries = [] }
            return
        }

        // Legacy migration: rows written by pre-FoodImageStore builds embedded
        // JPEG bytes in the JSON blob. Offload any such rows to disk, stamp
        // the filename, and rewrite the UserDefaults blob — shrinking it from
        // multi-MB to ~a few KB so the 4 MiB cap stops silently swallowing
        // adds/deletes. Idempotent: runs only on entries that need it. The
        // bytes move unchanged; only a confirmed Compress Photos re-encodes them.
        var migrated = false
        for i in entries.indices {
            if entries[i].imageFilename == nil, let data = entries[i].imageData {
                if let filename = FoodImageStore.shared.storeLegacyInlinePhoto(data: data, for: entries[i].id) {
                    entries[i].imageFilename = filename
                    migrated = true
                }
            }
        }
        if migrated {
            saveEntries()
        }
    }
}

nonisolated struct FrequentFoodGroup: Identifiable {
    let id: String
    let name: String
    let calories: Int
    let count: Int
    let template: FoodEntry

    init(template: FoodEntry, count: Int) {
        self.id = "\(template.name.lowercased())|\(template.calories)"
        self.name = template.name
        self.calories = template.calories
        self.count = count
        self.template = template
    }
}
