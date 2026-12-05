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

    @Test func aValueThatMovesRestartsTheCount() {
        var detector = ScaleWeighInDetector()
        for index in 0..<5 {
            #expect(detector.take(frame(72.3, nil), at: start + Double(index)) == nil)
        }
        #expect(detector.take(frame(72.4, nil), at: start + 5) == nil)
        #expect(detector.take(frame(72.3, nil), at: start + 6) == nil)
    }

    @Test func aScaleThatNeverSaysLockedIsBelievedOnlyForAWhile() {
        // It has a "locked" flag and goes on saying "settling".
        var detector = ScaleWeighInDetector()
        for (index, weightKg) in [41.0, 63.2, 68.9, 69.15].enumerated() {
            #expect(detector.take(frame(weightKg, false), at: start + Double(index) * 0.4) == nil)
        }
        // The value stops moving. Under four seconds of that is still settling.
        let settled = start + 2
        for index in 0...7 {
            #expect(detector.take(frame(69.2, false), at: settled + Double(index) * 0.5) == nil, "\(Double(index) * 0.5) s")
        }
        // Four seconds without moving is a finished weigh-in, whatever the flag says.
        #expect(detector.take(frame(69.2, false), at: settled + 4)?.weightKg == 69.2)
        // And only one: the scale carries on, and so does the window.
        #expect(detector.take(frame(69.2, false), at: settled + 4.5) == nil)
        #expect(detector.take(frame(69.2, true), at: settled + 5) == nil, "the flag arriving late adds nothing")

        // A scale that does lock is not kept waiting for the four seconds.
        var locking = ScaleWeighInDetector()
        #expect(locking.take(frame(69.2, false), at: start) == nil)
        #expect(locking.take(frame(69.2, true), at: start + 0.5)?.weightKg == 69.2)
    }

    @Test func aReadingThatWasTakenBackDoesNotBlockTheNextWeighIn() {
        var detector = ScaleWeighInDetector()
        #expect(detector.take(frame(72.35, true), at: start) != nil)
        detector.withdrawLastReading()
        // The scale goes on repeating the value that was undone: still that weigh-in.
        for second in 1...9 {
            #expect(detector.take(frame(72.35, true), at: start + Double(second)) == nil)
        }
        // It goes quiet and then speaks again: stepped on again, at the same weight.
        let again = start + 9 + ScaleWeighInDetector.newWeighInPause
        #expect(detector.take(frame(72.35, true), at: again)?.weightKg == 72.35)
        // Which, like any weigh-in, is reported once.
        #expect(detector.take(frame(72.35, true), at: again + 1) == nil)
        #expect(detector.take(frame(72.35, true), at: again + 30) == nil)
    }

    @Test func afterBeingTakenBackAChangeOfLoadStartsANewWeighInWithoutAPause() {
        var detector = ScaleWeighInDetector()
        #expect(detector.take(frame(72.35, true), at: start) != nil)
        detector.withdrawLastReading()
        #expect(detector.take(frame(72.35, true), at: start + 1) == nil)
        #expect(detector.take(frame(72.3, false), at: start + 2) == nil, "settling near the same weight is not a new weigh-in yet")
        #expect(detector.take(frame(72.35, true), at: start + 3) == nil)
        // Stepping off and on: the weight on the scale changes, then settles again.
        #expect(detector.take(frame(28.6, false), at: start + 4) == nil)
        #expect(detector.take(frame(72.4, true), at: start + 6)?.weightKg == 72.4)
    }

    @Test func afterAPauseAValueHasToHoldSteadyInItsOwnRight() {
        // A scale without a "locked" flag: six steady frames over 2.5 s make a reading.
        var detector = ScaleWeighInDetector()
        var reported: [Double] = []
        for index in 0...6 {
            if let reading = detector.take(frame(72.3, nil), at: start + Double(index) * 0.5) { reported.append(reading.weightKg) }
        }
        #expect(reported == [72.3])
        detector.withdrawLastReading()

        // One packet at the same weight after the pause is not a steady weigh-in: the
        // frames counted before the pause say nothing about it.
        let again = start + 3 + ScaleWeighInDetector.newWeighInPause
        #expect(detector.take(frame(72.3, nil), at: again) == nil)
        for index in 1...4 {
            #expect(detector.take(frame(72.3, nil), at: again + Double(index) * 0.5) == nil)
        }
        #expect(detector.take(frame(72.3, nil), at: again + 2.5)?.weightKg == 72.3)

        // The same without anything having been taken back: a lone packet twenty
        // minutes on, at yesterday's weight, proves nothing either.
        var plain = ScaleWeighInDetector()
        for index in 0...6 { _ = plain.take(frame(72.3, nil), at: start + Double(index) * 0.5) }
        #expect(plain.take(frame(72.3, nil), at: start + 1200) == nil)
        #expect(plain.take(frame(72.3, nil), at: start + 1200.5) == nil)
    }

    @Test func withoutBeingTakenBackAPauseChangesNothing() {
        var detector = ScaleWeighInDetector()
        #expect(detector.take(frame(72.35, true), at: start) != nil)
        // Quiet for half a minute, then the same weight: still inside the window.
        #expect(detector.take(frame(72.35, true), at: start + 30) == nil)
        // Taking back when nothing was reported is harmless.
        var fresh = ScaleWeighInDetector()
        fresh.withdrawLastReading()
        #expect(fresh.take(frame(72.35, true), at: start)?.weightKg == 72.35)
        #expect(fresh.take(frame(72.35, true), at: start + 20) == nil)
    }

    // MARK: - The scale's own clock

    @Test func aStampNearThePhonesClockSaysNow() {
        #expect(ScaleClock.saysNow(start, at: start))
        #expect(ScaleClock.saysNow(start - 9 * 60, at: start), "a clock running a little slow")
        #expect(ScaleClock.saysNow(start + 9 * 60, at: start), "or a little fast")
        #expect(!ScaleClock.saysNow(start - 11 * 60, at: start))
        #expect(!ScaleClock.saysNow(start + 11 * 60, at: start))
        #expect(!ScaleClock.saysNow(start - day, at: start), "yesterday's weigh-in, or a clock that was never set")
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

    // MARK: - Body fat from the scale's measurement

    @Test func theUsersOwnScaleSendsItsBodyMeasurementAfterTheWeight() {
        // What the Fitdays "AAA044" broadcast once 69.26 kg had locked.
        let measured = ScaleAdvertisement(
            localName: "AAA044",
            manufacturerData: Data([0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA2, 0xB0, 0xA0, 0xA2, 0x06, 0xBA]),
            serviceData: [:], serviceUUIDs: ["FFB0"]
        )
        #expect(ScaleDecoder.impedance(advertisement: measured) == 528)
        #expect(ScaleDecoder.decode(advertisement: measured) == nil, "it carries no weight")
        // The weight frames carry no body measurement.
        let weighing = ScaleAdvertisement(
            localName: "AAA044",
            manufacturerData: Data([0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0x20, 0x2D, 0xAE, 0x2C, 0x0D, 0xB4]),
            serviceData: [:], serviceUUIDs: ["FFB0"]
        )
        #expect(ScaleDecoder.decode(advertisement: weighing)?.weightKg == 69.26)
        #expect(ScaleDecoder.impedance(advertisement: weighing) == nil)
        // Nothing measured (socks), or a broken checksum, is no measurement.
        var none = [UInt8]([0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0xA0, 0xA0, 0xA0, 0x06, 0xA6])
        #expect(ScaleDecoder.impedance(advertisement: ScaleAdvertisement(manufacturerData: Data(none))) == nil)
        none = [0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA2, 0xB0, 0xA0, 0xA2, 0x06, 0xBB]
        #expect(ScaleDecoder.impedance(advertisement: ScaleAdvertisement(manufacturerData: Data(none))) == nil)
    }

    @Test func bodyFatIsWorkedOutFromHeightWeightAndResistance() throws {
        let man = try #require(ScaleBodyFat.fraction(heightCm: 175, weightKg: 69.26, ohms: 528, male: true))
        #expect(abs(man - 0.197) < 0.002)
        let woman = try #require(ScaleBodyFat.fraction(heightCm: 165, weightKg: 60, ohms: 600, male: false))
        #expect(abs(woman - 0.267) < 0.002)
        let unsaid = try #require(ScaleBodyFat.fraction(heightCm: 175, weightKg: 69.26, ohms: 528, male: nil))
        let asWoman = try #require(ScaleBodyFat.fraction(heightCm: 175, weightKg: 69.26, ohms: 528, male: false))
        #expect(unsaid > man && unsaid < asWoman, "between the two equations")
        // Someone who trains gets the equation built on athletes, and a lower figure.
        let trained = try #require(ScaleBodyFat.fraction(heightCm: 170, weightKg: 69.47, ohms: 528, male: true, trained: true))
        let untrained = try #require(ScaleBodyFat.fraction(heightCm: 170, weightKg: 69.47, ohms: 528, male: true))
        #expect(abs(trained - 0.171) < 0.002)
        #expect(abs(untrained - 0.230) < 0.002)
        // Who counts as trained comes from the activity level already in the profile.
        #expect(ScaleBodyFat.isTrained(.active) && ScaleBodyFat.isTrained(.veryActive) && ScaleBodyFat.isTrained(.extraActive))
        #expect(!ScaleBodyFat.isTrained(.sedentary) && !ScaleBodyFat.isTrained(.light) && !ScaleBodyFat.isTrained(.moderate))
        // More resistance at the same size means less lean mass.
        let higher = try #require(ScaleBodyFat.fraction(heightCm: 175, weightKg: 69.26, ohms: 650, male: true))
        #expect(higher > man)
        // Inputs that give a figure nobody has give none.
        #expect(ScaleBodyFat.fraction(heightCm: 175, weightKg: 69.26, ohms: 0, male: true) == nil)
        #expect(ScaleBodyFat.fraction(heightCm: 0, weightKg: 69.26, ohms: 528, male: true) == nil)
        #expect(ScaleBodyFat.fraction(heightCm: 230, weightKg: 45, ohms: 250, male: true) == nil)
    }

    @Test func theScaleAppsBodyFatForAScaleWeighInStaysOutEvenAfterItIsDeleted() {
        let day = Date(timeIntervalSince1970: 1_796_000_000)
        let mine = BodyFatEntry(date: day, bodyFatFraction: 0.171, source: WeightEntry.bluetoothScaleSource)
        let typed = BodyFatEntry(date: day, bodyFatFraction: 0.171)
        func echo(_ offset: TimeInterval, existing: [BodyFatEntry], deleted: [Date] = []) -> Bool {
            BodyFatStore.isEchoOfScaleReading(date: day.addingTimeInterval(offset), existing: existing, deletedScaleTimes: deleted)
        }
        // The two formulas never agree, so it is the time that says it is the same weigh-in.
        #expect(echo(90, existing: [mine]))
        #expect(!echo(86_400, existing: [mine]), "the next day's is another weigh-in")
        #expect(!echo(90, existing: [typed]), "only readings from the scale are matched this way")
        // Deleted or undone, its copy still does not come in its place.
        #expect(echo(90, existing: [], deleted: [day]))
        #expect(!echo(90, existing: []))
    }

    @Test func aBodyFatEntrySavedBeforeSourcesExistedStillDecodes() throws {
        let json = #"[{"id":"\#(UUID().uuidString)","date":786600000,"bodyFatFraction":0.209}]"#
        let old = try JSONDecoder().decode([BodyFatEntry].self, from: Data(json.utf8))
        #expect(old.first?.source == nil)
        let entry = BodyFatEntry(bodyFatFraction: 0.197, source: WeightEntry.bluetoothScaleSource)
        #expect(try JSONDecoder().decode(BodyFatEntry.self, from: JSONEncoder().encode(entry)).source == WeightEntry.bluetoothScaleSource)
    }
}
