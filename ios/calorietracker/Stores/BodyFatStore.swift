import Foundation
import SwiftUI

/// Local-only store for body-fat history. Mirrors WeightStore but trimmer:
///   - no HealthKit sync (no body-fat callbacks wired into calorietrackerApp)
///   - no goal-crossing notification yet (goalBodyFatPercentage exists but
///     the celebration UX hasn't been requested — easy to add later)
///   - the latest entry's value is treated as the user's "current" body fat
///     and pushed to UserProfile.bodyFatPercentage on every add, so Katch-McArdle
///     BMR/TDEE re-evaluates every time the user logs a new reading
@Observable
class BodyFatStore {
    private(set) var entries: [BodyFatEntry] = [] {
        didSet { entriesRevision &+= 1 }
    }
    private(set) var entriesRevision = 0
    /// Wired in calorietrackerApp.swift → HealthKitManager.writeBodyFat(for:)
    /// when HealthKit sync is enabled. Mirrors WeightStore.onEntryAdded.
    var onEntryAdded: ((BodyFatEntry) -> Void)?
    /// Wired to HealthKitManager.deleteBodyFat(entryID:) so per-entry deletes
    /// also pull the matching HK sample (matched by fudai_bodyfat_id metadata).
    var onEntryDeleted: ((UUID) -> Void)?

    private let storageKey = "bodyFatEntries"

    init() {
        loadEntries()
    }

    /// Seed the first entry from the user's onboarding-set body fat. Called
    /// once from calorietrackerApp once onboarding completes — idempotent
    /// (no-op if any entry already exists, so re-onboarding can't duplicate).
    func seedInitialBodyFatFromProfileIfEmpty(_ fraction: Double) {
        guard entries.isEmpty else { return }
        addEntry(BodyFatEntry(date: .now, bodyFatFraction: fraction))
    }

    var latestEntry: BodyFatEntry? {
        entries.sorted { $0.date > $1.date }.first
    }

    /// Day-granular like WeightStore.entries(in:), so today's readings chart.
    func entries(in range: ClosedRange<Date>) -> [BodyFatEntry] {
        entries
            .filter { range.containsDay(of: $0.date) }
            .sorted { $0.date < $1.date }
    }

    func addEntry(_ entry: BodyFatEntry) {
        entries.append(entry)
        saveEntries()
        onEntryAdded?(entry)
        syncProfileBodyFatToLatest()
    }

    /// When the readings worked out from a Bluetooth scale that the user then deleted
    /// were taken. The scale app's own figure for the same weigh-in has another id and
    /// another value, so the time is what keeps it from being imported in their place.
    static let deletedScaleReadingTimesKey = "deletedScaleBodyFatTimes"

    static func deletedScaleReadingTimes(in defaults: UserDefaults = .standard) -> [Date] {
        // Kept as strings: the backup format carries string arrays, not arrays of numbers.
        (defaults.stringArray(forKey: deletedScaleReadingTimesKey) ?? []).compactMap(Double.init).map(Date.init(timeIntervalSince1970:))
    }

    /// True when a reading from another source is for a weigh-in Fud AI read from
    /// the scale itself (still held, or deleted since): the same weigh-in, whatever
    /// the two formulas say.
    nonisolated static func isEchoOfScaleReading(date: Date, existing: [BodyFatEntry], deletedScaleTimes: [Date]) -> Bool {
        let times = existing.filter { $0.source == WeightEntry.bluetoothScaleSource }.map(\.date) + deletedScaleTimes
        return times.contains { abs($0.timeIntervalSince(date)) <= ScaleBodyFat.echoWindow }
    }

    func isEchoOfScaleReading(date: Date) -> Bool {
        Self.isEchoOfScaleReading(date: date, existing: entries, deletedScaleTimes: Self.deletedScaleReadingTimes())
    }

    func deleteEntry(_ entry: BodyFatEntry) {
        let id = entry.id
        if entries.first(where: { $0.id == id })?.source == WeightEntry.bluetoothScaleSource {
            let times = Self.deletedScaleReadingTimes().map(\.timeIntervalSince1970) + [entry.date.timeIntervalSince1970]
            UserDefaults.standard.set(times.map { String($0) }, forKey: Self.deletedScaleReadingTimesKey)
        }
        entries.removeAll { $0.id == id }
        saveEntries()
        onEntryDeleted?(id)
        syncProfileBodyFatToLatest()
    }

    /// Keep UserProfile.bodyFatPercentage aligned with the latest reading so
    /// Katch-McArdle BMR + Settings → Profile → Body Fat row never drift apart.
    /// If the store is empty after a delete, leave the profile value alone —
    /// silently dropping someone's BMR formula because they cleared one row
    /// would surprise them; they can clear it explicitly via Settings.
    private func syncProfileBodyFatToLatest() {
        guard var profile = UserProfile.load(),
              let newest = entries.sorted(by: { $0.date > $1.date }).first else { return }
        if abs((profile.bodyFatPercentage ?? -1) - newest.bodyFatFraction) > 0.0001 {
            profile.bodyFatPercentage = newest.bodyFatFraction
            profile.save()
        }
    }

    func reloadFromDefaults() {
        loadEntries()
    }

    func replaceAllEntries(_ newEntries: [BodyFatEntry]) {
        entries = newEntries
        saveEntries()
    }

    /// Bulk-import body-fat samples discovered from HealthKit (e.g. years of
    /// smart-scale history). Bypasses onEntryAdded so the imports don't echo
    /// back to HK as fresh writes — these samples already exist there.
    func importExternalEntries(_ external: [BodyFatEntry]) {
        guard !external.isEmpty else { return }
        entries.append(contentsOf: external)
        saveEntries()
        syncProfileBodyFatToLatest()
    }

    private func saveEntries() {
        if let data = try? JSONEncoder().encode(entries) {
            UserDefaults.standard.set(data, forKey: storageKey)
        }
    }

    private func loadEntries() {
        guard let data = UserDefaults.standard.data(forKey: storageKey),
              let decoded = try? JSONDecoder().decode([BodyFatEntry].self, from: data)
        else { return }
        entries = decoded
    }
}
