import Foundation

struct WeightEntry: Identifiable, Codable {
    let id: UUID
    let date: Date
    var weightKg: Double
    /// Where the reading came from, when that matters afterwards: a weigh-in read from a Bluetooth scale carries `bluetoothScaleSource`,
    /// because the scale's own app usually mirrors the same weigh-in into Apple
    /// Health with its own rounding and the import has to recognise that copy
    /// (see `ScaleEcho`).
    /// One imported from another source in Apple Health carries `healthSource`; those
    /// imported before 24 December 2026 are nil. Nil for everything else. A plain string rather than an enum, so entries
    /// saved by a newer build still decode on an older one.
    var source: String?

    static let bluetoothScaleSource = "bluetoothScale"
    static let healthSource = "health"

    init(id: UUID = UUID(), date: Date = .now, weightKg: Double, source: String? = nil) {
        self.id = id
        self.date = date
        self.weightKg = weightKg
        self.source = source
    }

    var weightLbs: Double {
        weightKg * 2.20462
    }
}

/// A weigh-in read from a Bluetooth scale usually reaches Apple Health a second
/// time, through the scale's own app: rounded its own way (to 0.1 kg, or converted
/// from pounds) and stamped with that app's idea of the time. That copy is the
/// same weigh-in, not another one.
enum ScaleEcho {
    static let toleranceKg = 0.15
    /// How far the copy's time may sit from the weigh-in. The scale's clock can be
    /// off, a clock change can pass it by, and an app may stamp the moment it
    /// synced. A reading further away than this is another weigh-in. It is wider
    /// than the ten minutes a reading from the scale itself gets (`ScaleLogDecision`),
    /// because that one is always happening now.
    static let window: TimeInterval = 3 * 60 * 60

    static func matches(weightKg: Double, date: Date, scaleWeightKg: Double, scaleDate: Date) -> Bool {
        abs(scaleWeightKg - weightKg) <= toleranceKg && abs(scaleDate.timeIntervalSince(date)) <= window
    }
}

/// One body-mass reading read from Apple Health.
struct WeightHealthSample: Equatable {
    let weightKg: Double
    let date: Date
    /// The `fudai_weight_id` metadata Fud AI tags its own samples with; nil for
    /// readings from other sources (scales, Apple Watch, the Health app).
    let fudaiID: UUID?
}

/// A weight entry the user deleted in Fud AI. Remembered so a reading that
/// still exists in Apple Health (another source's sample, or one of ours whose
/// Health delete failed) is not imported back into the history.
struct WeightDeletionTombstone: Codable, Equatable {
    let entryID: UUID
    let date: Date
    let weightKg: Double
    /// The deleted entry's `WeightEntry.source`. Nil for everything but a weigh-in
    /// read from a Bluetooth scale, and for deletions remembered before sources existed.
    var source: String? = nil

    /// Fud AI's own samples match by entry id (or the exact reading), so the
    /// same value logged again later still counts. Other sources' samples match
    /// by same day + same value, the rule the import dedupes with: Health often
    /// holds one weigh-in from two sources (a scale and an app mirroring it) and
    /// Fud AI only ever showed one of them, so the other must stay deleted too.
    /// A deleted Bluetooth scale weigh-in also matches the scale app's copy of
    /// it, which differs by that app's rounding (see `ScaleEcho`).
    func matches(_ sample: WeightHealthSample, calendar: Calendar = .current) -> Bool {
        if let fudaiID = sample.fudaiID, fudaiID == entryID { return true }
        if source == WeightEntry.bluetoothScaleSource, sample.fudaiID == nil,
           ScaleEcho.matches(weightKg: sample.weightKg, date: sample.date, scaleWeightKg: weightKg, scaleDate: date) {
            return true
        }
        guard abs(sample.weightKg - weightKg) < 0.01 else { return false }
        if abs(sample.date.timeIntervalSince(date)) < 1 { return true }
        return sample.fudaiID == nil && calendar.isDate(sample.date, inSameDayAs: date)
    }
}
