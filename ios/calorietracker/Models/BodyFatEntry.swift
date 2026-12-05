import Foundation

/// Single body-fat reading at a point in time. Mirrors WeightEntry — stored in
/// BodyFatStore, persisted to UserDefaults as a JSON array, never touches
/// HealthKit. The latest entry's value is the user's "current" body fat % and
/// also feeds UserProfile.bodyFatPercentage for Katch-McArdle BMR; the goal
/// body fat % lives on UserProfile and is display-only (no formula impact).
struct BodyFatEntry: Identifiable, Codable {
    let id: UUID
    let date: Date
    /// Stored as a fraction (0.0–1.0), same convention as `UserProfile.bodyFatPercentage`.
    var bodyFatFraction: Double
    /// Where the reading came from, for the one case that matters afterwards: one
    /// worked out from a Bluetooth scale's measurement carries
    /// `WeightEntry.bluetoothScaleSource`, because the scale's own app usually
    /// writes its own figure for the same weigh-in to Apple Health. Nil otherwise.
    var source: String? = nil

    init(id: UUID = UUID(), date: Date = .now, bodyFatFraction: Double, source: String? = nil) {
        self.id = id
        self.date = date
        self.bodyFatFraction = bodyFatFraction
        self.source = source
    }

    /// Convenience for views that prefer 0–100 scale (e.g. "23%").
    var bodyFatPercent: Double { bodyFatFraction * 100 }
}
