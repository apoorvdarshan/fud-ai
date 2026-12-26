import Foundation

/// One numbered day as the study gets it. A value that wasn't logged is missing, never zero.
/// The contract is in web/WEIGHT_STUDY_API.md. Keep in step with Android's WeightStudy.kt.
nonisolated struct WeightStudyDay: Codable, Equatable {
    var day: Int
    var weightKg: Double?
    var weighMinute: Int?
    var calories: Int?
    var proteinG: Double?
    var carbsG: Double?
    var fatG: Double?
    var fiberG: Double?
    var sodiumMg: Double?
    var waterMl: Int?
    var workoutMinutes: Int?
    var foodLogs: Int?
    var estimatedLogs: Int?

    var isEmpty: Bool { weightKg == nil && calories == nil && waterMl == nil && workoutMinutes == nil }
}

/// The opt-in weight study: simple daily numbers, to try to build a formula for true weight.
enum WeightStudy {
    /// Off until an ethics board approves the study (App Store guideline 5.1.3). With it off, release
    /// builds show nothing and send nothing; debug builds show it as a preview that sends nothing.
    static let isOpen = false

    #if DEBUG
    static let isShown = true
    #else
    static let isShown = isOpen
    #endif

    static let consentVersion = 1
    static let minimumAge = 18
    static let daysPerRequest = 200
    /// Sent again each time, so corrections arrive.
    static let resentDays = 14
    static let sendInterval: TimeInterval = 7 * 86_400

    /// When this phone began to mark weights that came from Apple Health.
    static let marksSourcesSinceKey = "weightStudy.marksSourcesSince"

    /// Called on every launch, in every build: it can't be worked out later.
    static func startMarkingSources(_ defaults: UserDefaults = .standard, now: Date = .now) {
        guard defaults.object(forKey: marksSourcesSinceKey) == nil else { return }
        defaults.set(now.timeIntervalSince1970, forKey: marksSourcesSinceKey)
    }

    /// A weight the person typed or a scale gave. An unmarked weight from before the marks may have
    /// come from Apple Health, so it stays out if Apple Health was ever used.
    static func canShare(_ entry: WeightEntry, marksSourcesSince: Date?, usedHealth: Bool) -> Bool {
        if entry.source == WeightEntry.healthSource { return false }
        guard entry.source == nil, usedHealth else { return true }
        guard let marksSourcesSince else { return false }
        return entry.date >= marksSourcesSince
    }

    static func ageRange(_ age: Int) -> String? {
        switch age {
        case ..<minimumAge: nil
        case ..<25: "18-24"
        case ..<35: "25-34"
        case ..<45: "35-44"
        case ..<55: "45-54"
        case ..<65: "55-64"
        default: "65+"
        }
    }

    /// Adults with a chosen sex: the study needs both.
    static func canTakePart(_ profile: UserProfile) -> Bool {
        ageRange(profile.age) != nil && profile.gender != .other
    }

    /// The days from `first` to `last`, numbered from `start`. Days with nothing logged are left out.
    static func days(
        from first: Date, through last: Date, start: Date,
        foods: [FoodEntry], weights: [WeightEntry], water: [WaterEntry], workouts: [StrengthWorkoutSession],
        calendar: Calendar = .current
    ) -> [WeightStudyDay] {
        func byDay<T>(_ items: [T], _ date: (T) -> Date) -> [Date: [T]] {
            Dictionary(grouping: items) { calendar.startOfDay(for: date($0)) }
        }
        func tenth(_ value: Double) -> Double { (value * 10).rounded() / 10 }
        let foods = byDay(foods, \.timestamp), weights = byDay(weights, \.date), water = byDay(water, \.date)
        let workouts = Dictionary(grouping: workouts, by: \.stableDiaryDateKey)
        let start = calendar.startOfDay(for: start), last = calendar.startOfDay(for: last)
        var date = max(calendar.startOfDay(for: first), start)
        var result: [WeightStudyDay] = []
        while date <= last {
            var day = WeightStudyDay(day: calendar.dateComponents([.day], from: start, to: date).day ?? 0)
            // The first weigh-in of a day is the least affected by food and drink.
            if let weight = weights[date]?.min(by: { $0.date < $1.date }) {
                day.weightKg = (weight.weightKg * 100).rounded() / 100
                let time = calendar.dateComponents([.hour, .minute], from: weight.date)
                day.weighMinute = (time.hour ?? 0) * 60 + (time.minute ?? 0)
            }
            if let entries = foods[date] {
                day.calories = entries.reduce(0) { $0 + $1.calories }
                day.proteinG = tenth(entries.reduce(0) { $0 + $1.protein })
                day.carbsG = tenth(entries.reduce(0) { $0 + $1.carbs })
                day.fatG = tenth(entries.reduce(0) { $0 + $1.fat })
                let fiber = entries.compactMap(\.fiber), sodium = entries.compactMap(\.sodium)
                day.fiberG = fiber.isEmpty ? nil : tenth(fiber.reduce(0, +))
                day.sodiumMg = sodium.isEmpty ? nil : tenth(sodium.reduce(0, +))
                day.foodLogs = entries.count
                day.estimatedLogs = entries.count { $0.source == .snapFood || $0.source == .textInput }
            }
            // What Apple Health holds is never shared, and the rest of such a day would mislead.
            if let drinks = water[date], drinks.allSatisfy({ $0.source == nil }) {
                day.waterMl = drinks.reduce(0) { $0 + $1.milliliters }
            }
            if let sessions = workouts[StrengthWorkoutDate.key(for: date, calendar: calendar)] {
                day.workoutMinutes = min(1_440, sessions.reduce(0) { $0 + $1.durationMinutes })
            }
            if !day.isEmpty { result.append(day) }
            guard let next = calendar.date(byAdding: .day, value: 1, to: date) else { break }
            date = next
        }
        return result
    }
}

enum WeightStudyText {
    static let table = "WeightStudy"
    static func string(_ key: String.LocalizationValue) -> String { String(localized: key, table: table) }
}
