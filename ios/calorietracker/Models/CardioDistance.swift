import Foundation
import HealthKit

/// How a sport's rate is shown.
nonisolated enum CardioRate: String {
    case pace, speed, pace100, pace500
}

nonisolated enum CardioSport: String, CaseIterable, Identifiable {
    case run, walk, ride, swim, row, other

    var id: String { rawValue }

    var rate: CardioRate {
        switch self {
        case .run, .walk: .pace
        case .ride, .other: .speed
        case .swim: .pace100
        case .row: .pace500
        }
    }

    var icon: String {
        switch self {
        case .run: "figure.run"
        case .walk: "figure.walk"
        case .ride: "figure.outdoor.cycle"
        case .swim: "figure.pool.swim"
        case .row: "figure.rower"
        case .other: "figure.elliptical"
        }
    }
}

nonisolated enum CardioDistanceUnit {
    case kilometers, miles, meters, yards

    var meters: Double {
        switch self {
        case .kilometers: 1_000
        case .miles: 1_609.344
        case .meters: 1
        case .yards: 0.9144
        }
    }

    var decimals: Int {
        switch self {
        case .kilometers, .miles: 2
        case .meters, .yards: 0
        }
    }

    var symbol: String {
        switch self {
        case .kilometers: String(localized: "km", table: CardioDistance.table)
        case .miles: String(localized: "mi", table: CardioDistance.table)
        case .meters: String(localized: "m", table: CardioDistance.table)
        case .yards: String(localized: "yd", table: CardioDistance.table)
        }
    }
}

/// Distance, pace and speed of cardio, by the rules in shared/cardio/README.md.
/// Mirrors Android's CardioDistance.
nonisolated enum CardioDistance {
    static let table = "CardioDistance"
    static let maxMeters = 1_000_000.0
    /// The longest time that can be typed in: a day, as in the workout text logger.
    static let maxSeconds = 86_400

    /// The exercises in shared/cardio/activities.json; a test compares the two.
    static let sports: [String: CardioSport] = [
        "Running_Outdoor": .run, "Running_Treadmill": .run, "Jogging_Treadmill": .run, "Trail_Running_Walking": .run,
        "Walking_Outdoor": .walk, "Walking_Treadmill": .walk, "Hiking": .walk,
        "Bicycling": .ride, "Bicycling_Stationary": .ride, "Recumbent_Bike": .ride,
        "Swimming": .swim,
        "Rowing_Stationary": .row,
        "Elliptical_Trainer": .other, "Skating": .other,
    ]

    /// The sport of a library exercise; nil when it has no distance.
    static func sport(itemID: String) -> CardioSport? { sports[itemID] }

    static func sport(of activity: HKWorkoutActivityType) -> CardioSport? {
        switch activity {
        case .running: .run
        case .walking, .hiking: .walk
        case .cycling: .ride
        case .swimming: .swim
        case .rowing: .row
        case .elliptical, .skatingSports, .crossCountrySkiing, .wheelchairWalkPace, .wheelchairRunPace: .other
        default: nil
        }
    }

    /// `meters` when it can be a distance, else nil.
    static func valid(_ meters: Double?) -> Double? {
        guard let meters, meters.isFinite, meters > 0, meters <= maxMeters else { return nil }
        return meters
    }

    /// The AI's `distance_km` in meters; anything that can't be a distance is none.
    static func meters(fromKilometers value: Any?) -> Double? {
        if let text = value as? String { return valid(number(text).map { $0 * 1_000 }) }
        guard let number = value as? NSNumber, CFGetTypeID(number) != CFBooleanGetTypeID() else { return nil }
        return valid(number.doubleValue * 1_000)
    }

    /// `distance_km` for the AI, as in shared/coach-data.
    static func kilometers(_ meters: Double?) -> Double? {
        valid(meters).map { ($0 / 10).rounded() / 100 }
    }

    // MARK: - Showing

    static var usesMetric: Bool { HeightUnit.current == .cm }

    /// What a distance is typed and shown in; nil is a workout of no known sport.
    static func unit(_ sport: CardioSport?, metric: Bool) -> CardioDistanceUnit {
        switch sport {
        case .row: .meters
        case .swim: metric ? .meters : .yards
        default: metric ? .kilometers : .miles
        }
    }

    /// Seconds per unit for a pace, km/h or mph for a speed; nil without both numbers.
    static func rateValue(_ rate: CardioRate, meters: Double?, seconds: Double?, metric: Bool) -> Double? {
        guard let meters = valid(meters), let seconds, seconds.isFinite, seconds > 0 else { return nil }
        let unitMeters = switch rate {
        case .pace, .speed: metric ? 1_000 : 1_609.344
        case .pace100: metric ? 100 : 91.44
        case .pace500: 500.0
        }
        let units = meters / unitMeters
        return rate == .speed ? units / (seconds / 3_600) : seconds / units
    }

    /// "5:13", or "30.0" for a speed.
    static func rateText(_ rate: CardioRate, value: Double, locale: Locale = .current) -> String {
        guard rate != .speed else {
            return value.formatted(.number.precision(.fractionLength(1)).rounded(rule: .toNearestOrAwayFromZero).locale(locale))
        }
        let seconds = Int((value + 0.5).rounded(.down))
        return "\(seconds / 60):" + String(format: "%02d", seconds % 60)
    }

    static func rateUnit(_ rate: CardioRate, metric: Bool) -> String {
        switch (rate, metric) {
        case (.pace, true): String(localized: "pace.km", defaultValue: "/km", table: table)
        case (.pace, false): String(localized: "pace.mi", defaultValue: "/mi", table: table)
        case (.speed, true): String(localized: "km/h", table: table)
        case (.speed, false): String(localized: "mph", table: table)
        case (.pace100, true): String(localized: "/100 m", table: table)
        case (.pace100, false): String(localized: "/100 yd", table: table)
        case (.pace500, _): String(localized: "/500 m", table: table)
        }
    }

    static func rateTitle(_ rate: CardioRate) -> String {
        rate == .speed ? String(localized: "Speed", table: table) : String(localized: "Pace", table: table)
    }

    /// "5:00 /km"
    static func rate(_ sport: CardioSport, meters: Double?, seconds: Double?, metric: Bool) -> String? {
        rateValue(sport.rate, meters: meters, seconds: seconds, metric: metric).map {
            "\(rateText(sport.rate, value: $0)) \(rateUnit(sport.rate, metric: metric))"
        }
    }

    /// "5.25 km"
    static func distance(_ meters: Double, sport: CardioSport?, metric: Bool, locale: Locale = .current) -> String {
        let unit = unit(sport, metric: metric)
        let number = (meters / unit.meters).formatted(
            .number.precision(.fractionLength(0...unit.decimals)).rounded(rule: .toNearestOrAwayFromZero).locale(locale)
        )
        return "\(number) \(unit.symbol)"
    }

    /// "5 km · 5:00 /km", only the distance without a time, nil without a distance.
    static func summary(sport: CardioSport?, meters: Double?, seconds: Double?, metric: Bool) -> String? {
        guard let meters = valid(meters) else { return nil }
        let rate = sport.flatMap { rate($0, meters: meters, seconds: seconds, metric: metric) }
        return [distance(meters, sport: sport, metric: metric), rate].compactMap(\.self).joined(separator: " · ")
    }

    // MARK: - Typing

    /// The distance as its box holds it: plain digits with a point, as the weight boxes have.
    static func input(_ meters: Double?, unit: CardioDistanceUnit) -> String {
        guard let meters = valid(meters) else { return "" }
        let scale = unit.decimals == 0 ? 1.0 : 100.0
        let value = (meters / unit.meters * scale).rounded() / scale
        var text = String(format: "%.\(unit.decimals)f", locale: Locale(identifier: "en_US_POSIX"), value)
        if text.contains(".") {
            while text.last == "0" { text.removeLast() }
            if text.last == "." { text.removeLast() }
        }
        return text
    }

    /// Keeps what can be a distance in `unit`; a digit that would make it too long is not taken.
    static func sanitizedInput(_ proposed: String, previous: String, unit: CardioDistanceUnit) -> String {
        var output = ""
        var decimals: Int?
        for character in proposed {
            if let digit = character.wholeNumberValue, (0...9).contains(digit) {
                if let count = decimals {
                    guard count < unit.decimals else { continue }
                    decimals = count + 1
                }
                output += String(digit)
            } else if ".,٫".contains(character), decimals == nil, unit.decimals > 0 {
                decimals = 0
                output += "."
            }
        }
        guard let value = number(output) else { return output }
        return value * unit.meters > maxMeters ? previous : output
    }

    /// Meters from what was typed; nil for an empty box or zero.
    static func meters(fromInput text: String, unit: CardioDistanceUnit) -> Double? {
        valid(number(text).map { $0 * unit.meters })
    }

    private static func number(_ text: String) -> Double? {
        Double(text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: "."))
    }

    /// "25:00" or "1:05:00"
    static func durationText(_ seconds: Double) -> String {
        let total = seconds.isFinite ? Int(min(max(0, seconds), 1e9)) : 0
        let rest = String(format: "%02d", total % 60)
        return total >= 3_600
            ? "\(total / 3_600):" + String(format: "%02d", total / 60 % 60) + ":\(rest)"
            : "\(total / 60):\(rest)"
    }
}

/// Hours, minutes and seconds as their three boxes hold them.
nonisolated struct CardioTimeInput: Equatable {
    var hours = ""
    var minutes = ""
    var seconds = ""

    init(hours: String = "", minutes: String = "", seconds: String = "") {
        self.hours = hours
        self.minutes = minutes
        self.seconds = seconds
    }

    init(totalSeconds: Double?) {
        guard let totalSeconds, totalSeconds.isFinite, totalSeconds >= 1 else { return }
        let total = Int(min(totalSeconds, Double(CardioDistance.maxSeconds)))
        let hour = total / 3_600
        if hour > 0 { hours = String(hour) }
        minutes = hour > 0 ? String(format: "%02d", total / 60 % 60) : String(total / 60)
        seconds = String(format: "%02d", total % 60)
    }

    /// Nil when nothing or only zeros are typed. 90 in the minutes box is an hour and a half.
    var totalSeconds: Double? {
        let total = (Int(hours) ?? 0) * 3_600 + (Int(minutes) ?? 0) * 60 + (Int(seconds) ?? 0)
        return total > 0 ? Double(min(total, CardioDistance.maxSeconds)) : nil
    }

    static func sanitized(_ proposed: String) -> String {
        proposed.compactMap { $0.wholeNumberValue }.filter { (0...9).contains($0) }.prefix(3).map(String.init).joined()
    }
}

extension StrengthPlannedExercise {
    var cardioSport: CardioSport? { CardioDistance.sport(itemID: itemID) }
    /// The logged distance in meters; what can't be one is left out.
    var distance: Double? { CardioDistance.valid(distanceMeters) }
    var savedSeconds: Double? { timer?.isSaved == true ? timer?.savedDurationSeconds : nil }
}

extension StrengthCompletedExercise {
    var cardioSport: CardioSport? { CardioDistance.sport(itemID: itemID) }
    var distance: Double? { CardioDistance.valid(distanceMeters) }
}

extension ImportedHealthWorkout {
    var cardioSport: CardioSport? { HKWorkoutActivityType(rawValue: activityTypeRaw).flatMap(CardioDistance.sport(of:)) }
    var distance: Double? { CardioDistance.valid(distanceMeters) }

    /// The distance its app saved on the workout. No access to distance samples is asked for;
    /// where the workout doesn't carry one it has none. The total, or the longest distance among its statistics (skating and rowing have no total).
    static func distanceMeters(of workout: HKWorkout) -> Double? {
        if let total = CardioDistance.valid(workout.totalDistance?.doubleValue(for: .meter())) { return total }
        return workout.allStatistics
            .filter { $0.key.identifier.hasPrefix("HKQuantityTypeIdentifierDistance") }
            .compactMap { CardioDistance.valid($0.value.sumQuantity()?.doubleValue(for: .meter())) }
            .max()
    }
}
