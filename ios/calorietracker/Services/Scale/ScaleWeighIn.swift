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
    /// A scale that has a "locked" flag and goes on saying "settling" is believed
    /// for a while, and no longer: a value that has not moved for this long is
    /// finished, whatever the flag says. A board that never sets the flag, or sets
    /// it somewhere this build does not look, still logs.
    static let settlingSteadyTime: TimeInterval = 4
    /// A scale keeps repeating its locked value, and people step off and on again.
    /// The same value inside this window (which every repeat renews) is one weigh-in.
    static let sameWeighInWindow: TimeInterval = 120
    static let sameWeighInKg = 0.15
    /// A scale that goes quiet for this long and then speaks again is being stepped
    /// on again: its value has to hold steady afresh, and a reading that was taken
    /// back no longer stands in the way of the next one.
    static let newWeighInPause: TimeInterval = 10

    private var steadyValue: Double?
    private var steadySince: Date?
    private var steadyCount = 0
    private var lastReported: (kg: Double, at: Date)?
    private var lastFrameAt: Date?
    private var lastReadingWithdrawn = false

    /// The reading just reported was taken back (Undo). The scale may go on
    /// repeating it, and those repeats still belong to it. The next weigh-in is
    /// reported even at the same weight: it starts once the scale has gone quiet,
    /// or once the weight on it has changed.
    mutating func withdrawLastReading() {
        lastReadingWithdrawn = lastReported != nil
    }

    mutating func take(_ frame: ScaleFrame, at now: Date) -> Reading? {
        let wentQuiet = lastFrameAt.map { now.timeIntervalSince($0) >= Self.newWeighInPause } ?? true
        lastFrameAt = now
        if wentQuiet {
            // The frames counted before the pause say nothing about this weigh-in.
            steadyValue = nil
        }
        if lastReadingWithdrawn, let last = lastReported,
           wentQuiet || abs(last.kg - frame.weightKg) > Self.sameWeighInKg {
            lastReported = nil
            lastReadingWithdrawn = false
        }
        let finished: Bool
        switch frame.isStable {
        case .some(true):
            finished = true
        case .some(false):
            finished = heldSteady(frame.weightKg, at: now, for: Self.settlingSteadyTime)
        case .none:
            finished = heldSteady(frame.weightKg, at: now, for: Self.steadyTime)
        }
        guard finished else { return nil }
        if let last = lastReported,
           now.timeIntervalSince(last.at) < Self.sameWeighInWindow,
           abs(last.kg - frame.weightKg) <= Self.sameWeighInKg {
            lastReported = (last.kg, now)
            return nil
        }
        lastReported = (frame.weightKg, now)
        lastReadingWithdrawn = false
        return Reading(weightKg: frame.weightKg, family: frame.family)
    }
}

extension ScaleWeighInDetector {
    /// Counts frames that repeat one value. True once it has repeated often enough
    /// and for at least `time`.
    fileprivate mutating func heldSteady(_ weightKg: Double, at now: Date, for time: TimeInterval) -> Bool {
        if let value = steadyValue, let since = steadySince, abs(value - weightKg) < 0.005 {
            steadyCount += 1
            return steadyCount >= Self.steadyFrames && now.timeIntervalSince(since) >= time
        }
        steadyValue = weightKg
        steadySince = now
        steadyCount = 1
        return false
    }
}

/// Some scales keep the time. They stamp each weigh-in with it and, once a phone
/// connects, also hand over the weigh-ins they stored while none was listening.
/// Only the one being taken now is today's weight.
///
/// The scale's clock cannot simply be believed: nothing sets it but the scale's
/// own app, and a battery change can reset it. So a stamp only ever proves one
/// thing, that a weigh-in is happening now, when it agrees with the phone's clock.
/// A stamp that disagrees says "stored earlier" only for a scale whose clock has
/// agreed before.
nonisolated enum ScaleClock {
    /// How far a scale's time stamp may sit from the phone's clock and still say
    /// that the weigh-in is the one happening now.
    static let tolerance: TimeInterval = 10 * 60

    static func saysNow(_ stampedAt: Date, at now: Date) -> Bool {
        abs(now.timeIntervalSince(stampedAt)) <= tolerance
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

/// Body fat worked out from what a scale measures. A scale does not measure fat:
/// it measures the body's electrical resistance, and its app turns that into a
/// percentage with a formula of the maker's own. That formula is not published,
/// so this uses one that is: Sun et al., "Development of bioelectrical impedance
/// analysis prediction equations for body composition" (Am J Clin Nutr 2003).
/// People who train carry more muscle than that equation allows for, so for them
/// there is a second one, built on athletes: Matias et al., "Fat-free Mass
/// Bioelectrical Impedance Analysis Predictive Equation for Athletes using a
/// 4-Compartment Model" (Int J Sports Med 2020).
/// The figure is an estimate and will differ from the scale's own app.
nonisolated enum ScaleBodyFat {
    /// A body-fat fraction anyone could have. Outside it the inputs were wrong.
    static let plausible: ClosedRange<Double> = 0.03...0.60

    /// Whether someone counts as trained, and so gets the equation built on athletes:
    /// the activity level they already gave says so, with no setting of its own.
    static func isTrained(_ level: ActivityLevel) -> Bool {
        switch level {
        case .active, .veryActive, .extraActive: return true
        case .sedentary, .light, .moderate: return false
        }
    }

    /// Fat-free mass in kilograms.
    static func fatFreeMass(heightCm: Double, weightKg: Double, ohms: Double, male: Bool, trained: Bool = false) -> Double {
        let index = heightCm * heightCm / ohms
        if trained {
            return -2.261 + 0.327 * index + 0.525 * weightKg + (male ? 5.462 : 0)
        }
        return male
            ? -10.68 + 0.65 * index + 0.26 * weightKg + 0.02 * ohms
            : -9.53 + 0.69 * index + 0.17 * weightKg + 0.02 * ohms
    }

    /// The body-fat fraction (0...1), or nil when the inputs give one nobody has.
    /// `male` nil (no sex given) takes the middle of the two equations.
    static func fraction(heightCm: Double, weightKg: Double, ohms: Double, male: Bool?, trained: Bool = false) -> Double? {
        guard heightCm > 0, weightKg > 0, ohms > 0 else { return nil }
        let lean: Double
        if let male {
            lean = fatFreeMass(heightCm: heightCm, weightKg: weightKg, ohms: ohms, male: male, trained: trained)
        } else {
            lean = (fatFreeMass(heightCm: heightCm, weightKg: weightKg, ohms: ohms, male: true, trained: trained)
                + fatFreeMass(heightCm: heightCm, weightKg: weightKg, ohms: ohms, male: false, trained: trained)) / 2
        }
        let fraction = ((1 - lean / weightKg) * 1000).rounded() / 1000
        return plausible.contains(fraction) ? fraction : nil
    }

    /// The scale's own app writes its figure for the same weigh-in to Apple Health,
    /// and the two never agree. Any reading this close in time to one worked out
    /// from the scale is that weigh-in again.
    static let echoWindow: TimeInterval = 3 * 3600

    /// How long after a weigh-in its body measurement still belongs to it.
    static let sameWeighIn: TimeInterval = 120
}
