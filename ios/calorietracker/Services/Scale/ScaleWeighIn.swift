import Foundation

/// Turns the frames a scale sends while someone stands on it into at most one
/// finished reading per weigh-in.
nonisolated struct ScaleWeighInDetector {
    struct Reading: Equatable, Sendable {
        let weightKg: Double
        let family: ScaleFamily
    }

    /// For formats without a "locked" flag: the value has to repeat this many
    /// times, over at least this long, before it counts as finished.
    static let steadyFrames = 6
    static let steadyTime: TimeInterval = 2.5
    /// A scale keeps repeating its locked value, and people step off and on again.
    /// The same value inside this window (which every repeat renews) is one weigh-in.
    static let sameWeighInWindow: TimeInterval = 120
    static let sameWeighInKg = 0.15

    private var steadyValue: Double?
    private var steadySince: Date?
    private var steadyCount = 0
    private var lastReported: (kg: Double, at: Date)?

    mutating func take(_ frame: ScaleFrame, at now: Date) -> Reading? {
        let finished: Bool
        switch frame.isStable {
        case .some(true):
            finished = true
        case .some(false):
            steadyValue = nil
            finished = false
        case .none:
            if let value = steadyValue, let since = steadySince, abs(value - frame.weightKg) < 0.005 {
                steadyCount += 1
                finished = steadyCount >= Self.steadyFrames && now.timeIntervalSince(since) >= Self.steadyTime
            } else {
                steadyValue = frame.weightKg
                steadySince = now
                steadyCount = 1
                finished = false
            }
        }
        guard finished else { return nil }
        if let last = lastReported,
           now.timeIntervalSince(last.at) < Self.sameWeighInWindow,
           abs(last.kg - frame.weightKg) <= Self.sameWeighInKg {
            lastReported = (last.kg, now)
            return nil
        }
        lastReported = (frame.weightKg, now)
        return Reading(weightKg: frame.weightKg, family: frame.family)
    }
}

/// What to do with a finished scale reading, given the weights already logged.
nonisolated enum ScaleLogDecision: Equatable, Sendable {
    /// Log it without asking.
    case log
    /// Far from the last known weight (someone else on the scale, a bag in hand):
    /// ask before logging.
    case ask
    /// The same weigh-in is already in the history.
    case alreadyLogged

    /// A reading within this window and weight of an existing entry is that entry.
    static let duplicateWindow: TimeInterval = 10 * 60
    static let duplicateKg = 0.15

    /// How far a reading may be from the last known weight and still be logged
    /// without asking: 3 kg or 4%, whichever is larger, plus 0.5 kg for every week
    /// since that weight was recorded, up to 15 kg.
    static func allowedChange(lastKg: Double, daysSince: Double) -> Double {
        min(15, max(3, lastKg * 0.04) + 0.5 * max(0, daysSince) / 7)
    }

    /// - Parameters:
    ///   - entries: logged weights as (date, kg), in any order.
    ///   - profileKg: the profile's weight, used when nothing has been logged yet.
    static func decide(
        readingKg: Double,
        at now: Date,
        entries: [(date: Date, kg: Double)],
        profileKg: Double?
    ) -> ScaleLogDecision {
        if entries.contains(where: {
            abs($0.date.timeIntervalSince(now)) <= duplicateWindow && abs($0.kg - readingKg) <= duplicateKg
        }) {
            return .alreadyLogged
        }
        if let latest = entries.max(by: { $0.date < $1.date }) {
            let days = now.timeIntervalSince(latest.date) / 86_400
            return abs(latest.kg - readingKg) <= allowedChange(lastKg: latest.kg, daysSince: days) ? .log : .ask
        }
        if let profileKg, profileKg > 0 {
            return abs(profileKg - readingKg) <= allowedChange(lastKg: profileKg, daysSince: 0) ? .log : .ask
        }
        return .ask
    }
}
