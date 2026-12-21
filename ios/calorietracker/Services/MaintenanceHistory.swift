import Foundation

/// One effective value per day that maintenance changes. Keep the original
/// local day and wall time even if the device later changes time zones.
struct MaintenanceRecord: Codable, Equatable {
    let calories: Int
    let updatedAt: Date
    let offsetSeconds: Int

    var timeZone: TimeZone { TimeZone(secondsFromGMT: offsetSeconds) ?? .gmt }

    private static func day(_ date: Date, in zone: TimeZone) -> Int {
        Int(floor((date.timeIntervalSince1970 + Double(zone.secondsFromGMT(for: date))) / 86_400))
    }

    private var day: Int { Self.day(updatedAt, in: timeZone) }

    static func effective(in history: [Self], on date: Date, zone: TimeZone = .current) -> Self? {
        let requested = day(date, in: zone)
        return history.last { $0.day <= requested }
    }

    /// Only the live estimate is recorded. Browsing a past date never writes it.
    static func record(
        calories: Int, now: Date = .now, zone: TimeZone = .current, defaults: UserDefaults = .standard
    ) -> [Self] {
        let blob = PersistedBlobGuard(defaults: defaults, key: "maintenanceHistory")
        var history: [Self] = []
        if case .decoded(let saved, _) = blob.loadList(Self.self) { history = saved }
        guard calories > 0, effective(in: history, on: now, zone: zone)?.calories != calories else { return history }
        let next = Self(calories: calories, updatedAt: now, offsetSeconds: zone.secondsFromGMT(for: now))
        var updated = history.filter { $0.day != next.day }
        updated.insert(next, at: updated.firstIndex { $0.day > next.day } ?? updated.endIndex)
        return blob.save(updated) ? updated : history
    }

    /// Before tracking began, use measurements available by that day and
    /// current profile settings. Never invent an update timestamp for this.
    static func reconstructedCalories(
        on date: Date, foods: [FoodEntry], weights: [WeightEntry], bodyFat: [BodyFatEntry],
        profile: UserProfile, calendar: Calendar = .current
    ) -> Int {
        guard let end = calendar.dateInterval(of: .day, for: date)?.end else {
            return profile.maintenanceBreakdown.maintenanceCalories
        }
        var prior = profile
        let readings = weights.filter { $0.date < end }
        if let weight = readings.max(by: { $0.date < $1.date }) { prior.weightKg = weight.weightKg }
        if !bodyFat.isEmpty {
            prior.bodyFatPercentage = bodyFat.filter { $0.date < end }.max { $0.date < $1.date }?.bodyFatFraction
        }
        return EmpiricalMaintenance.estimate(
            foods: foods, weights: readings, profile: prior, now: date, calendar: calendar
        )?.calories ?? prior.maintenanceBreakdown.maintenanceCalories
    }
}
