import Foundation
import Testing
@testable import calorietracker

/// When a stream of scale frames counts as one finished weigh-in, and what
/// happens to that reading next to the weights already logged.
@MainActor
struct ScaleWeighInTests {
    private let start = Date(timeIntervalSince1970: 1_800_000_000)
    private let day: TimeInterval = 86_400

    private func frame(_ weightKg: Double, _ stable: Bool?, _ family: ScaleFamily = .icomonBroadcast) -> ScaleFrame {
        ScaleFrame(family: family, weightKg: weightKg, isStable: stable)
    }

    // MARK: - Detector

    @Test func lockedFlagGivesOneReadingPerWeighIn() {
        var detector = ScaleWeighInDetector()
        #expect(detector.take(frame(71.2, false), at: start) == nil)
        #expect(detector.take(frame(72.1, false), at: start + 0.5) == nil)
        #expect(detector.take(frame(72.35, true), at: start + 1) == .init(weightKg: 72.35, family: .icomonBroadcast))
        // The scale keeps repeating its locked value.
        for second in 1...40 {
            #expect(detector.take(frame(72.35, true), at: start + 1 + Double(second)) == nil)
        }
        // Stepping off and on again inside the window is the same weigh-in.
        #expect(detector.take(frame(72.4, true), at: start + 100) == nil)
        // Someone else is not.
        #expect(detector.take(frame(58.1, true), at: start + 110)?.weightKg == 58.1)
        // The same value well after the window is a new weigh-in.
        #expect(detector.take(frame(58.1, true), at: start + 110 + 121)?.weightKg == 58.1)
    }

    @Test func everyRepeatRenewsTheWindow() {
        var detector = ScaleWeighInDetector()
        #expect(detector.take(frame(72.35, true), at: start) != nil)
        for second in 1...300 {
            #expect(detector.take(frame(72.35, true), at: start + Double(second)) == nil)
        }
    }

    @Test func withoutAFlagTheValueHasToHold() {
        var detector = ScaleWeighInDetector()
        var readings: [Double] = []
        for (index, weightKg) in [40.0, 66.5, 71.9, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3].enumerated() {
            if let reading = detector.take(frame(weightKg, nil, .eufyBroadcast), at: start + Double(index) * 0.5) {
                readings.append(reading.weightKg)
            }
        }
        #expect(readings == [72.3])

        // Six frames in half a second are enough frames but not enough time.
        var quick = ScaleWeighInDetector()
        for index in 0..<6 {
            #expect(quick.take(frame(72.3, nil), at: start + Double(index) * 0.1) == nil)
        }
        #expect(quick.take(frame(72.3, nil), at: start + 2.6)?.weightKg == 72.3)

        var wobbling = ScaleWeighInDetector()
        for index in 0..<40 {
            #expect(wobbling.take(frame(index.isMultiple(of: 2) ? 72.3 : 72.4, nil), at: start + Double(index) * 0.5) == nil)
        }
    }

    @Test func aSettlingFrameRestartsTheCount() {
        var detector = ScaleWeighInDetector()
        for index in 0..<5 {
            #expect(detector.take(frame(72.3, nil), at: start + Double(index)) == nil)
        }
        #expect(detector.take(frame(72.3, false), at: start + 5) == nil)
        #expect(detector.take(frame(72.3, nil), at: start + 6) == nil)
    }

    // MARK: - What to do with a reading

    private func decide(_ weightKg: Double, _ entries: [(Date, Double)], profile: Double? = nil) -> ScaleLogDecision {
        ScaleLogDecision.decide(readingKg: weightKg, at: start, entries: entries.map { (date: $0.0, kg: $0.1) }, profileKg: profile)
    }

    @Test func readingsNearTheLastWeightAreLogged() {
        #expect(decide(72.3, [(start - day, 72.9)]) == .log)
        #expect(decide(75.9, [(start - day, 72.9)]) == .log, "3 kg is allowed")
        #expect(decide(124.5, [(start - day, 120)]) == .log, "4% for heavier people")
        #expect(decide(67.5, [(start - 56 * day, 72.9)]) == .log, "more room after eight weeks")
    }

    @Test func readingsFarFromTheLastWeightAreAskedAbout() {
        #expect(decide(58.2, [(start - day, 72.9)]) == .ask, "someone else on the scale")
        #expect(decide(125.5, [(start - day, 120)]) == .ask)
        #expect(decide(55, [(start - 900 * day, 72.9)]) == .ask, "never more than 15 kg without asking")
        // The latest entry is the reference, not whichever happens to be closest.
        #expect(decide(60, [(start - 400 * day, 60), (start - day, 72.9)]) == .ask)
    }

    @Test func theSameWeighInIsNotLoggedTwice() {
        #expect(decide(72.35, [(start - 120, 72.3)]) == .alreadyLogged, "typed in, or imported, two minutes ago")
        #expect(decide(72.35, [(start + 30, 72.4)]) == .alreadyLogged)
        #expect(decide(72.35, [(start - 11 * 60, 72.3)]) == .log, "eleven minutes ago is another weigh-in")
        #expect(decide(72.35, [(start - 120, 72.6)]) == .log, "a different value is another weigh-in")
    }

    @Test func withoutHistoryTheProfileWeightIsTheReference() {
        #expect(decide(72.3, [], profile: 73) == .log)
        #expect(decide(58, [], profile: 73) == .ask)
        #expect(decide(72.3, []) == .ask)
        #expect(decide(72.3, [], profile: 0) == .ask)
    }

    @Test func allowedChangeGrowsWithTimeUpToALimit() {
        #expect(abs(ScaleLogDecision.allowedChange(lastKg: 70, daysSince: 0) - 3) < 0.0001)
        #expect(abs(ScaleLogDecision.allowedChange(lastKg: 70, daysSince: 14) - 4) < 0.0001)
        #expect(abs(ScaleLogDecision.allowedChange(lastKg: 120, daysSince: 0) - 4.8) < 0.0001)
        #expect(ScaleLogDecision.allowedChange(lastKg: 70, daysSince: 5_000) == 15)
        #expect(abs(ScaleLogDecision.allowedChange(lastKg: 70, daysSince: -3) - 3) < 0.0001, "a future-dated entry gives no extra room")
    }
}
