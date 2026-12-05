import CoreBluetooth
import Foundation
import Testing
@testable import calorietracker

/// How a weigh-in from a Bluetooth scale sits next to the rest of the weight
/// history, and the settings the feature keeps. Bluetooth itself is not
/// exercised: the simulator has no radio, and no scale is involved.
@MainActor
struct BluetoothScaleTests {
    private let calendar = Calendar.current
    private let morning = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 5, hour: 7, minute: 30))!

    private func withDefaults(_ body: (UserDefaults) throws -> Void) throws {
        let suite = "BluetoothScaleTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        try body(defaults)
    }

    // MARK: - The entry

    @Test func entriesSavedBeforeTheSourceExistedStillDecode() throws {
        let id = UUID()
        let json = #"[{"id":"\#(id.uuidString)","date":786600000,"weightKg":72.35}]"#
        let entries = try JSONDecoder().decode([WeightEntry].self, from: Data(json.utf8))
        #expect(entries.count == 1)
        #expect(entries.first?.id == id)
        #expect(entries.first?.weightKg == 72.35)
        #expect(entries.first?.source == nil)
    }

    @Test func theSourceSurvivesSavingAndAnUnknownOneDoesNotBreakDecoding() throws {
        let entry = WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        let saved = try JSONDecoder().decode(WeightEntry.self, from: JSONEncoder().encode(entry))
        #expect(saved.source == WeightEntry.bluetoothScaleSource)
        #expect(saved.id == entry.id)

        // An entry with no source writes no key, so older builds read it unchanged.
        let plain = try JSONEncoder().encode(WeightEntry(date: morning, weightKg: 70))
        #expect(!String(decoding: plain, as: UTF8.self).contains("source"))

        // A source this build has never heard of is kept as text, not rejected.
        let future = #"{"id":"\#(UUID().uuidString)","date":0,"weightKg":70,"source":"somethingNewer"}"#
        #expect(try JSONDecoder().decode(WeightEntry.self, from: Data(future.utf8)).source == "somethingNewer")
    }

    // MARK: - The scale's own app mirroring the weigh-in into Apple Health

    private func candidates(_ samples: [WeightHealthSample], existing: [WeightEntry]) -> [WeightEntry] {
        WeightStore.healthImportCandidates(samples, existing: existing, tombstones: [], restoringOwnHistory: false, calendar: calendar)
    }

    @Test func aMirroredScaleWeighInIsNotImportedAgain() {
        let logged = WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        // The scale's app rounds its own way, and the time on its copy is its own:
        // the scale's clock, or the moment the app synced.
        for (weightKg, minutesLater) in [(72.3, 0.0), (72.4, 1.0), (72.35, -8.0), (72.49, 150.0), (72.22, -170.0), (72.3, 180.0)] {
            let sample = WeightHealthSample(weightKg: weightKg, date: morning + minutesLater * 60, fudaiID: nil)
            #expect(candidates([sample], existing: [logged]).isEmpty, "\(weightKg) kg, \(minutesLater) min later")
        }
    }

    @Test func aMirrorOnTheOtherSideOfMidnightIsStillTheSameWeighIn() throws {
        let lateEvening = try #require(calendar.date(from: DateComponents(year: 2026, month: 12, day: 5, hour: 23, minute: 56)))
        let logged = WeightEntry(date: lateEvening, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        let mirror = WeightHealthSample(weightKg: 72.3, date: lateEvening + 9 * 60, fudaiID: nil)
        #expect(!calendar.isDate(mirror.date, inSameDayAs: logged.date))
        #expect(candidates([mirror], existing: [logged]).isEmpty)
    }

    @Test func otherReadingsStillComeIn() {
        let logged = WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        // Further away than a rounding difference: a real second weigh-in that day.
        #expect(candidates([WeightHealthSample(weightKg: 72.9, date: morning + 3600, fudaiID: nil)], existing: [logged]).count == 1)
        // The same weight that evening, or just outside the window, is another weigh-in too.
        #expect(candidates([WeightHealthSample(weightKg: 72.3, date: morning + 13 * 3600, fudaiID: nil)], existing: [logged]).count == 1)
        #expect(candidates([WeightHealthSample(weightKg: 72.3, date: morning + ScaleEcho.window + 60, fudaiID: nil)], existing: [logged]).count == 1)
        // The next day.
        #expect(candidates([WeightHealthSample(weightKg: 72.3, date: morning + 86_400, fudaiID: nil)], existing: [logged]).count == 1)
        // A weigh-in typed in by hand keeps the exact-value rule it always had.
        let typed = WeightEntry(date: morning, weightKg: 72.35)
        #expect(candidates([WeightHealthSample(weightKg: 72.3, date: morning + 3600, fudaiID: nil)], existing: [typed]).count == 1)
        #expect(candidates([WeightHealthSample(weightKg: 72.35, date: morning + 3600, fudaiID: nil)], existing: [typed]).isEmpty)
    }

    @Test func theLooserMatchNeverAppliesToFudAIsOwnSamples() {
        // Restoring Fud AI's own history after a reinstall goes by entry id; a nearby
        // scale weigh-in must not swallow a different entry of ours.
        let logged = WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        let own = WeightHealthSample(weightKg: 72.3, date: morning + 3600, fudaiID: UUID())
        let restored = WeightStore.healthImportCandidates([own], existing: [logged], tombstones: [], restoringOwnHistory: true, calendar: calendar)
        #expect(restored.count == 1)
        #expect(restored.first?.id == own.fudaiID)
    }

    @Test func theStoreAnswersForItsOwnEntries() throws {
        try withDefaults { defaults in
            let backups = FileManager.default.temporaryDirectory.appendingPathComponent("BluetoothScaleTests-\(UUID().uuidString)", isDirectory: true)
            defer { try? FileManager.default.removeItem(at: backups) }
            let store = WeightStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            store.replaceAllEntries([
                WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource),
                WeightEntry(date: morning - 86_400, weightKg: 73.0),
            ])
            #expect(store.isEchoOfScaleWeighIn(weightKg: 72.3, date: morning + 7200))
            #expect(!store.isEchoOfScaleWeighIn(weightKg: 72.9, date: morning + 7200))
            #expect(!store.isEchoOfScaleWeighIn(weightKg: 72.3, date: morning + 5 * 3600), "hours later is another weigh-in")
            #expect(!store.isEchoOfScaleWeighIn(weightKg: 73.05, date: morning - 86_400 + 60), "the entry that day was typed in")
            // The source is part of what gets saved.
            let reloaded = WeightStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            #expect(reloaded.entries.first { $0.weightKg == 72.35 }?.source == WeightEntry.bluetoothScaleSource)
        }
    }

    // MARK: - A weigh-in

    private func withStore(_ entries: [WeightEntry], _ body: (BluetoothScaleManager, WeightStore) throws -> Void) throws {
        try withStore(entries) { manager, store, _ in try body(manager, store) }
    }

    /// Also hands over the defaults the manager saves to, for tests that look at
    /// what was saved or stand in for a restore.
    private func withStore(_ entries: [WeightEntry], _ body: (BluetoothScaleManager, WeightStore, UserDefaults) throws -> Void) throws {
        try withDefaults { defaults in
            let backups = FileManager.default.temporaryDirectory.appendingPathComponent("BluetoothScaleTests-\(UUID().uuidString)", isDirectory: true)
            defer { try? FileManager.default.removeItem(at: backups) }
            let store = WeightStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            store.replaceAllEntries(entries)
            let manager = BluetoothScaleManager(defaults: defaults)
            manager.attach(weightStore: store)
            try body(manager, store, defaults)
        }
    }

    private func frame(_ weightKg: Double, stable: Bool?) -> ScaleFrame {
        ScaleFrame(family: .icomonBroadcast, weightKg: weightKg, isStable: stable)
    }

    @Test func aFinishedWeighInIsLoggedOnceAndCanBeUndone() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.receive(frame(71.8, stable: false), at: now)
            #expect(manager.liveWeightKg == 71.8, "the settling weight is shown")
            #expect(store.entries.count == 1, "and not logged")
            #expect(manager.notice == nil)

            manager.receive(frame(72.354, stable: true), at: now + 2)
            let logged = try #require(store.entries.first { $0.source == WeightEntry.bluetoothScaleSource })
            #expect(store.entries.count == 2)
            #expect(logged.weightKg == 72.35, "rounded to 10 g")
            #expect(abs(logged.date.timeIntervalSince(now + 2)) < 0.001, "stamped with the moment the scale reported it")
            #expect(manager.notice == .logged(entryID: logged.id, weightKg: 72.35))

            // The scale keeps repeating its locked value, and the user steps back on.
            for second in 3...30 {
                manager.receive(frame(72.354, stable: true), at: now + Double(second))
            }
            manager.receive(frame(72.4, stable: true), at: now + 60)
            #expect(store.entries.count == 2)

            manager.undoLoggedReading()
            #expect(store.entries.count == 1)
            #expect(store.entries.first?.weightKg == 72.9, "the entry that was already there is untouched")
            #expect(manager.notice == nil)
            // Undo remembers the deletion, so the scale app's copy of it in Health stays
            // out too, rounded the way that app rounds it.
            #expect(store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.35, date: now + 3600, fudaiID: nil)))
            #expect(store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.3, date: now + 90, fudaiID: nil)))
            #expect(store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.4, date: now - 300, fudaiID: nil)))
            #expect(!store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.3, date: now + 6 * 3600, fudaiID: nil)), "hours later is another weigh-in")
            #expect(!store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.9, date: now + 90, fudaiID: nil)))
            let candidates = WeightStore.healthImportCandidates(
                [WeightHealthSample(weightKg: 72.3, date: now + 90, fudaiID: nil)],
                existing: store.entries, tombstones: store.deletionTombstones, restoringOwnHistory: false
            )
            #expect(candidates.isEmpty, "the import does not bring the undone weigh-in back")
        }
    }

    @Test func deletingAWeighInTypedByHandKeepsTheExactRule() {
        let typed = WeightDeletionTombstone(entryID: UUID(), date: morning, weightKg: 72.35)
        #expect(typed.matches(WeightHealthSample(weightKg: 72.35, date: morning + 3600, fudaiID: nil), calendar: calendar))
        #expect(!typed.matches(WeightHealthSample(weightKg: 72.3, date: morning + 90, fudaiID: nil), calendar: calendar))
        // One saved before sources existed decodes, and behaves the same.
        let json = #"{"entryID":"\#(UUID().uuidString)","date":\#(morning.timeIntervalSinceReferenceDate),"weightKg":72.35}"#
        let old = try? JSONDecoder().decode(WeightDeletionTombstone.self, from: Data(json.utf8))
        #expect(old?.source == nil)
        #expect(old?.matches(WeightHealthSample(weightKg: 72.3, date: morning + 90, fudaiID: nil), calendar: calendar) == false)
        // A scale weigh-in's deletion never swallows one of Fud AI's own samples by nearness.
        let scale = WeightDeletionTombstone(entryID: UUID(), date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        #expect(scale.matches(WeightHealthSample(weightKg: 72.3, date: morning + 90, fudaiID: nil), calendar: calendar))
        #expect(!scale.matches(WeightHealthSample(weightKg: 72.3, date: morning + 90, fudaiID: UUID()), calendar: calendar))
    }

    @Test func afterUndoWeighingAgainCountsEvenAtTheSameWeight() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.receive(frame(72.35, stable: true), at: now)
            #expect(store.entries.count == 2)
            manager.undoLoggedReading()
            #expect(store.entries.count == 1)

            // The scale goes on repeating the value that was just undone.
            for second in 1...6 {
                manager.receive(frame(72.35, stable: true), at: now + Double(second))
            }
            #expect(store.entries.count == 1, "the scale repeating itself does not overrule Undo")
            #expect(manager.notice == nil)

            // Stepping off and on again: the load changes, then settles where it was.
            manager.receive(frame(31.4, stable: false), at: now + 9)
            manager.receive(frame(72.35, stable: true), at: now + 12)
            #expect(store.entries.count == 2)
            #expect(store.entries.contains { $0.source == WeightEntry.bluetoothScaleSource && $0.weightKg == 72.35 })
        }
    }

    @Test func aQuestionDoesNotOutliveTheScaleOrTheSwitchItCameFrom() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            let scale = BluetoothScaleManager.Candidate(id: UUID(), name: "AAA002", family: .icomonBroadcast, weightKg: nil, signal: -60)
            manager.setEnabled(true)
            manager.pair(scale)
            manager.receive(frame(58.2, stable: true), at: now)
            #expect(manager.notice == .needsConfirmation(weightKg: 58.2))

            manager.forgetScale()
            #expect(manager.notice == nil)
            manager.confirmPendingReading()
            #expect(store.entries.count == 1, "nothing is logged for a scale that was forgotten")

            manager.pair(scale)
            manager.receive(frame(95.4, stable: true), at: now + 1)
            #expect(manager.notice == .needsConfirmation(weightKg: 95.4))
            manager.setEnabled(false)
            #expect(manager.notice == nil)

            manager.setEnabled(true)
            manager.receive(frame(44.1, stable: true), at: now + 2)
            #expect(manager.notice == .needsConfirmation(weightKg: 44.1))
            manager.pair(.init(id: UUID(), name: "Another", family: .okok, weightKg: 72.3, signal: -70))
            #expect(manager.notice == nil, "choosing another scale ends the first one's question")
            #expect(store.entries.count == 1)

            // A weigh-in that was already logged keeps its Undo.
            manager.receive(frame(72.6, stable: true), at: now + 3)
            let logged = try #require(store.entries.first { $0.source == WeightEntry.bluetoothScaleSource })
            manager.forgetScale()
            #expect(manager.notice == .logged(entryID: logged.id, weightKg: 72.6))
            manager.undoLoggedReading()
            #expect(store.entries.count == 1)
        }
    }

    // MARK: - Hearing a scale

    /// What the user's own Fitdays scale ("AAA044") sent with nobody on it.
    private let realIdleFrame = Data([0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9])

    /// The same scale with a weight on it: the frame it would send for `grams`.
    private func fitdaysFrame(grams: UInt32, locked: Bool) -> Data {
        let key: UInt8 = 0xA0
        let value = (locked ? UInt32(1) << 31 : 0) | grams
        var payload: [UInt8] = [UInt8(value >> 24), UInt8(value >> 16 & 0xFF), UInt8(value >> 8 & 0xFF), UInt8(value & 0xFF), 0xAD]
        payload.append(UInt8(payload.reduce(0) { $0 + Int($1) } & 0x1F))
        return Data([0xAC, key, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0] + payload.map { $0 ^ key })
    }

    private func fitdays(_ manufacturer: Data) -> ScaleAdvertisement {
        ScaleAdvertisement(localName: "AAA044", manufacturerData: manufacturer, serviceData: [:], serviceUUIDs: ["FFB0"])
    }

    @Test func aScaleCanBeChosenWithoutStandingOnIt() throws {
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            let scale = UUID()
            manager.setEnabled(true)
            manager.beginSearch()

            // Awake, nobody on it. One sighting could be anything; three are offered.
            manager.heard(fitdays(realIdleFrame), from: scale, connectable: false, signal: -61)
            manager.heard(fitdays(realIdleFrame), from: scale, connectable: false, signal: -61)
            #expect(manager.candidates.isEmpty)
            manager.heard(fitdays(realIdleFrame), from: scale, connectable: false, signal: -60)
            let offered = try #require(manager.candidates.first)
            #expect(manager.candidates.count == 1)
            #expect(offered.id == scale)
            #expect(offered.family == .icomonBroadcast)
            #expect(offered.name == "AAA044")
            #expect(offered.weightKg == nil, "nothing to show until someone steps on")

            // Other devices nearby are not offered, however often they are heard.
            let headphones = ScaleAdvertisement(localName: "AWEI H70", manufacturerData: Data([0x4C, 0x31, 0x41, 0x42, 0xC2, 0x02, 0xB4, 0x60, 0x12, 0x34]))
            for _ in 0..<10 { manager.heard(headphones, from: UUID(), connectable: true, signal: -40) }
            #expect(manager.candidates.count == 1)

            // Stepping on shows the weight in the same row.
            manager.heard(fitdays(fitdaysFrame(grams: 69_150, locked: false)), from: scale, connectable: false, signal: -60)
            manager.heard(fitdays(fitdaysFrame(grams: 69_200, locked: false)), from: scale, connectable: false, signal: -60)
            #expect(manager.candidates.first?.weightKg == 69.2)
            #expect(manager.candidates.count == 1)

            manager.pair(offered)
            #expect(manager.pairedScale?.id == scale)
            #expect(!manager.isSearching)
            #expect(BluetoothScaleManager(defaults: defaults).pairedScale?.id == scale, "chosen once, and kept")
        }
    }

    @Test func theChosenScaleIsHeardLoggedAndRecorded() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 5 * 86_400, weightKg: 67.8)]) { manager, store in
            let scale = UUID()
            manager.setEnabled(true)
            manager.pair(.init(id: scale, name: "AAA044", family: .icomonBroadcast, weightKg: nil, signal: -61))
            #expect(!manager.hearsScale)

            // Awake with nobody on it: heard, and nothing to log.
            for second in 0..<3 {
                #expect(!manager.heard(fitdays(realIdleFrame), from: scale, connectable: false, signal: -61, at: now + Double(second)))
            }
            #expect(manager.hearsScale)
            #expect(manager.liveWeightKg == nil)
            #expect(store.entries.count == 1)

            // Another scale of the same kind nearby is not this one.
            manager.heard(fitdays(fitdaysFrame(grams: 81_000, locked: true)), from: UUID(), connectable: false, signal: -50, at: now + 3)
            #expect(store.entries.count == 1)

            manager.heard(fitdays(fitdaysFrame(grams: 68_900, locked: false)), from: scale, connectable: false, signal: -61, at: now + 4)
            #expect(manager.liveWeightKg == 68.9)
            manager.heard(fitdays(fitdaysFrame(grams: 69_200, locked: true)), from: scale, connectable: false, signal: -61, at: now + 5)
            manager.heard(fitdays(fitdaysFrame(grams: 69_200, locked: true)), from: scale, connectable: false, signal: -61, at: now + 5.5)
            let logged = store.entries.filter { $0.source == WeightEntry.bluetoothScaleSource }
            #expect(logged.map(\.weightKg) == [69.2])

            // The copied details carry what the scale sent for that weigh-in, byte for byte.
            let lines = manager.searchDetails(now: now + 6).split(separator: "\n").map(String.init)
            let chosen = try #require(lines.firstIndex { $0.hasPrefix("Chosen scale: name=AAA044 format=icomonBroadcast") })
            #expect(Array(lines[(chosen + 1)...]) == [
                "adv \(BluetoothScaleManager.hex(fitdaysFrame(grams: 68_900, locked: false))) 68.9kg settling",
                "adv \(BluetoothScaleManager.hex(fitdaysFrame(grams: 69_200, locked: true))) 69.2kg locked x2",
            ])

            // Turning the feature off stops the listening, and the hearing with it.
            manager.setEnabled(false)
            #expect(!manager.heard(fitdays(fitdaysFrame(grams: 70_000, locked: true)), from: scale, connectable: false, signal: -61, at: now + 400))
            #expect(store.entries.count == 2)
        }
    }

    @Test func aConnectTypeScaleIsAskedForOnlyWhenItIsTheChosenOne() throws {
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            let scale = UUID()
            let advertising = ScaleAdvertisement(localName: "MY_SCALE", serviceUUIDs: ["181D"])
            manager.setEnabled(true)
            #expect(!manager.heard(advertising, from: scale, connectable: true, signal: -50), "nothing is chosen yet")
            manager.pair(.init(id: scale, name: "MY_SCALE", family: .bluetoothStandard, weightKg: nil, signal: -50))
            #expect(manager.heard(advertising, from: scale, connectable: true, signal: -50))
            #expect(!manager.heard(advertising, from: UUID(), connectable: true, signal: -50), "another scale")
            #expect(!manager.heard(advertising, from: scale, connectable: false, signal: -50), "not connectable right now")
        }
    }

    @Test func oneAdvertisementReadsAsOneLineOfTheCopiedDetails() {
        let weighing = fitdays(fitdaysFrame(grams: 69_200, locked: true))
        let frame = ScaleDecoder.decode(advertisement: weighing)
        #expect(BluetoothScaleManager.traceLine(weighing, frame: frame) == "adv \(BluetoothScaleManager.hex(fitdaysFrame(grams: 69_200, locked: true))) 69.2kg locked")
        #expect(BluetoothScaleManager.traceLine(fitdays(realIdleFrame), frame: nil) == "adv aca033252b5d85a0a02ca0a00db9 -")
        let xiaomi = ScaleAdvertisement(serviceData: ["181B": Data([0x02, 0x20])])
        #expect(BluetoothScaleManager.traceLine(xiaomi, frame: nil) == "adv 181B=0220 -")
        let unflagged = ScaleFrame(family: .eufyBroadcast, weightKg: 72.3, isStable: nil)
        #expect(BluetoothScaleManager.traceLine(ScaleAdvertisement(), frame: unflagged) == "adv 72.3kg unflagged")
    }

    // MARK: - Scales that keep the time

    private func stamped(_ weightKg: Double, _ stampedAt: Date) -> ScaleFrame {
        ScaleFrame(family: .bluetoothStandard, weightKg: weightKg, isStable: true, stampedAt: stampedAt)
    }

    private let standardScale = BluetoothScaleManager.Candidate(id: UUID(), name: "Scale", family: .bluetoothStandard, weightKg: nil, signal: -55)

    @Test func weighInsTheScaleStoredEarlierAreNotLoggedAsNow() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 4 * 86_400, weightKg: 72.9)]) { manager, store, defaults in
            manager.setEnabled(true)
            manager.pair(standardScale)
            // On connecting, the scale hands over three days it stored, then today's.
            manager.receive(stamped(72.6, now - 3 * 86_400), at: now)
            manager.receive(stamped(72.1, now - 2 * 86_400), at: now + 0.1)
            manager.receive(stamped(71.6, now - 86_400), at: now + 0.2)
            #expect(store.entries.count == 1)
            #expect(manager.liveWeightKg == nil, "a stored weigh-in is not what the scale shows now")
            #expect(manager.pairedScale?.clockAgrees == nil)

            manager.receive(stamped(71.9, now - 4), at: now + 0.3)
            #expect(store.entries.filter { $0.source == WeightEntry.bluetoothScaleSource }.map(\.weightKg) == [71.9])
            #expect(manager.liveWeightKg == 71.9)
            #expect(manager.pairedScale?.clockAgrees == true, "its clock agrees with the phone's")
            #expect(BluetoothScaleManager(defaults: defaults).pairedScale?.clockAgrees == true, "and that is remembered")

            // Nothing is left waiting to be logged later.
            manager.stampedReadingPatienceEnded(at: now + 9)
            #expect(store.entries.count == 2)
        }
    }

    @Test func aStoredWeighInFromAScaleWhoseClockIsRightIsAskedAbout() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 4 * 86_400, weightKg: 72.9)]) { manager, store in
            manager.setEnabled(true)
            manager.pair(standardScale)
            manager.receive(stamped(72.0, now - 5), at: now)
            #expect(store.entries.count == 2)
            #expect(manager.pairedScale?.clockAgrees == true)
            manager.dismissNotice()

            // Two days on the scale hands over yesterday's weigh-in and no new one.
            let later = now + 2 * 86_400
            manager.receive(stamped(71.4, later - 86_400), at: later)
            #expect(manager.notice == nil)
            manager.stampedReadingPatienceEnded(at: later + 8)
            #expect(manager.notice == .needsConfirmation(weightKg: 71.4))
            #expect(store.entries.count == 2, "asked about, not logged")
            manager.dismissNotice()
            #expect(manager.pairedScale?.clockAgrees == true, "ignoring it changes nothing")

            // Unless the user says it is today's: then the scale's clock was reset (a
            // battery change), and it is no longer gone by.
            manager.receive(stamped(71.4, later - 86_400), at: later + 60)
            manager.stampedReadingPatienceEnded(at: later + 68)
            manager.confirmPendingReading()
            #expect(store.entries.count == 3)
            #expect(manager.pairedScale?.clockAgrees == false)
            manager.dismissNotice()

            manager.receive(stamped(71.1, later - 86_400 + 300), at: later + 300)
            manager.stampedReadingPatienceEnded(at: later + 308)
            #expect(store.entries.count == 4, "from then on its weigh-ins are taken as happening now")
            #expect(store.entries.contains { $0.weightKg == 71.1 && abs($0.date.timeIntervalSince(later + 308)) < 0.001 })
        }
    }

    @Test func aScaleWhoseClockWasNeverSetIsTakenAtItsWord() throws {
        let now = Date.now
        let neverSet = Date(timeIntervalSince1970: 946_684_800)   // 1 January 2000
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.setEnabled(true)
            manager.pair(standardScale)
            manager.receive(stamped(72.4, neverSet + 500), at: now)
            #expect(store.entries.count == 1, "it waits for the scale to send a newer one")
            // Of several, only the one stamped last can be the weigh-in happening now.
            manager.receive(stamped(72.1, neverSet + 900), at: now + 0.1)
            manager.receive(stamped(73.3, neverSet + 100), at: now + 0.2)
            #expect(store.entries.count == 1)

            manager.stampedReadingPatienceEnded(at: now + 8)
            #expect(store.entries.filter { $0.source == WeightEntry.bluetoothScaleSource }.map(\.weightKg) == [72.1])
            #expect(manager.pairedScale?.clockAgrees == nil)
            manager.stampedReadingPatienceEnded(at: now + 20)
            #expect(store.entries.count == 2)
        }
    }

    @Test func aScaleRepeatingItsStampedReadingDoesNotPutTheAnswerOff() throws {
        let now = Date.now
        let neverSet = Date(timeIntervalSince1970: 946_684_800)
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.setEnabled(true)
            manager.pair(standardScale)
            #expect(manager.heldReadingDeadline == nil)
            manager.receive(stamped(72.4, neverSet), at: now)
            let deadline = try #require(manager.heldReadingDeadline)
            #expect(deadline == now + BluetoothScaleManager.stampedReadingPatience)

            // The scale says it again every second, with a clock that stands still or ticks.
            for second in 1...7 {
                manager.receive(stamped(72.4, neverSet), at: now + Double(second))
                manager.receive(stamped(72.4, neverSet + Double(second)), at: now + Double(second) + 0.5)
            }
            #expect(manager.heldReadingDeadline == deadline, "the wait runs from the first one")
            #expect(store.entries.count == 1)

            manager.stampedReadingPatienceEnded(at: deadline)
            #expect(store.entries.filter { $0.source == WeightEntry.bluetoothScaleSource }.map(\.weightKg) == [72.4])
            #expect(manager.heldReadingDeadline == nil)

            // What it goes on repeating is that same weigh-in.
            manager.receive(stamped(72.4, neverSet + 9), at: now + 9)
            #expect(manager.heldReadingDeadline == now + 9 + BluetoothScaleManager.stampedReadingPatience)
            manager.stampedReadingPatienceEnded(at: now + 17)
            #expect(store.entries.count == 2)
        }
    }

    @Test func leavingTheAppDecidesAWaitingWeighInThereAndThen() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.setSceneActive(true)
            manager.receive(stamped(72.4, Date(timeIntervalSince1970: 946_684_800)), at: now)
            #expect(store.entries.count == 1)
            manager.setSceneActive(false)
            #expect(store.entries.count == 2)
        }
    }

    @Test func aRestoredBackupIsPickedUpWithoutARelaunch() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store, defaults in
            manager.setEnabled(true)
            manager.pair(standardScale)
            manager.receive(frame(58.2, stable: true), at: now)
            #expect(manager.notice == .needsConfirmation(weightKg: 58.2))

            // A restore rewrites the saved switch underneath the manager.
            defaults.set(false, forKey: BluetoothScaleManager.enabledKey)
            manager.reloadFromDefaults()
            #expect(!manager.isEnabled)
            #expect(manager.notice == nil)
            #expect(manager.pairedScale?.id == standardScale.id, "the chosen scale is not part of a backup")

            defaults.set(true, forKey: BluetoothScaleManager.enabledKey)
            manager.reloadFromDefaults()
            #expect(manager.isEnabled)
            manager.reloadFromDefaults()
            #expect(manager.isEnabled)
            #expect(store.entries.count == 1)
        }
    }

    @Test func aReadingFarFromTheLastWeightIsAskedAboutFirst() throws {
        let now = Date.now
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.receive(frame(58.2, stable: true), at: now)
            #expect(store.entries.count == 1, "someone else on the scale is not logged")
            #expect(manager.notice == .needsConfirmation(weightKg: 58.2))

            manager.dismissNotice()
            #expect(manager.notice == nil)
            #expect(store.entries.count == 1)
        }
        try withStore([WeightEntry(date: now - 86_400, weightKg: 72.9)]) { manager, store in
            manager.receive(frame(58.2, stable: true), at: now)
            manager.confirmPendingReading()
            let logged = try #require(store.entries.first { $0.source == WeightEntry.bluetoothScaleSource })
            #expect(logged.weightKg == 58.2)
            #expect(manager.notice == .logged(entryID: logged.id, weightKg: 58.2))
            // Confirming or undoing something else is a no-op.
            manager.confirmPendingReading()
            #expect(store.entries.count == 2)
        }
    }

    @Test func aWeighInAlreadyInTheHistoryIsNotLoggedAgain() throws {
        let now = Date.now
        // Typed in by hand two minutes ago, or just imported from Apple Health.
        try withStore([WeightEntry(date: now - 120, weightKg: 72.3)]) { manager, store in
            manager.receive(frame(72.35, stable: true), at: now)
            #expect(store.entries.count == 1)
            #expect(manager.notice == nil)
        }
    }

    @Test func existingEntriesAreNeverChanged() throws {
        let now = Date.now
        let before = [
            WeightEntry(date: now - 3 * 86_400, weightKg: 73.4),
            WeightEntry(date: now - 2 * 86_400, weightKg: 73.1, source: WeightEntry.bluetoothScaleSource),
            WeightEntry(date: now - 86_400, weightKg: 72.9),
        ]
        try withStore(before) { manager, store in
            manager.receive(frame(72.6, stable: true), at: now)
            #expect(store.entries.count == 4)
            for entry in before {
                let kept = try #require(store.entries.first { $0.id == entry.id })
                #expect(kept.weightKg == entry.weightKg)
                #expect(kept.date == entry.date)
                #expect(kept.source == entry.source)
            }
        }
    }

    @Test func withoutAWeightStoreNothingHappens() throws {
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            manager.receive(frame(72.35, stable: true))
            #expect(manager.notice == nil)
            manager.undoLoggedReading()
            manager.confirmPendingReading()
            manager.dismissNotice()
        }
    }

    // MARK: - Settings

    @Test func theChosenScaleAndTheSwitchAreRemembered() throws {
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            #expect(!manager.isEnabled)
            #expect(manager.pairedScale == nil)

            manager.setEnabled(true)
            let id = UUID()
            manager.pair(.init(id: id, name: "MY_SCALE", family: .icomonConnected, weightKg: nil, signal: -52))

            let relaunched = BluetoothScaleManager(defaults: defaults)
            #expect(relaunched.isEnabled)
            #expect(relaunched.pairedScale == .init(id: id, name: "MY_SCALE", family: .icomonConnected))

            relaunched.forgetScale()
            relaunched.setEnabled(false)
            let again = BluetoothScaleManager(defaults: defaults)
            #expect(!again.isEnabled)
            #expect(again.pairedScale == nil)
        }
    }

    @Test func deleteAllDataClearsWhatIsHeldInMemory() throws {
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            manager.setEnabled(true)
            manager.pair(.init(id: UUID(), name: "AAA002", family: .icomonBroadcast, weightKg: 72.35, signal: -60))
            manager.beginSearch()
            manager.resetAfterDeleteAllData()
            #expect(!manager.isEnabled)
            #expect(manager.pairedScale == nil)
            #expect(!manager.isSearching)
            #expect(manager.candidates.isEmpty)
            #expect(manager.notice == nil)
        }
    }

    @Test func aScaleSavedByANewerBuildIsIgnoredRatherThanCrashing() throws {
        try withDefaults { defaults in
            defaults.set(Data(#"{"id":"not-a-uuid","name":"X","family":"somethingNewer"}"#.utf8), forKey: BluetoothScaleManager.pairedScaleKey)
            #expect(BluetoothScaleManager(defaults: defaults).pairedScale == nil)
        }
    }

    @Test func theChosenScaleStaysOnThisPhone() {
        // A scale's identifier only means something on the phone that found it.
        #expect(!CloudBackupPolicy.include(BluetoothScaleManager.pairedScaleKey))
        #expect(CloudBackupPolicy.include(BluetoothScaleManager.enabledKey))
    }

    @Test func searchingAndListeningDoNothingUnderTest() throws {
        // No radio in the simulator, and no Bluetooth prompt in a test run.
        try withDefaults { defaults in
            let manager = BluetoothScaleManager(defaults: defaults)
            manager.setSceneActive(true)
            manager.beginSearch()
            #expect(manager.isSearching)
            #expect(manager.availability == .unknown)
            manager.setSceneActive(false)
            #expect(!manager.isSearching, "leaving the foreground ends a search")
        }
    }

    // MARK: - Reading advertisements

    @Test func shortUUIDsAreSpelledOneWay() {
        #expect(BluetoothScaleManager.shortUUID(CBUUID(string: "FFB0")) == "FFB0")
        #expect(BluetoothScaleManager.shortUUID(CBUUID(string: "0000181B-0000-1000-8000-00805F9B34FB")) == "181B")
        #expect(BluetoothScaleManager.shortUUID(CBUUID(string: "6E400001-B5A3-F393-E0A9-E50E24DCCA9E")) == "6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    }

    @Test func advertisementsAreReducedToWhatTheDecodersRead() {
        let data: [String: Any] = [
            CBAdvertisementDataManufacturerDataKey: Data([0xFF, 0xF0, 0x00, 0x00, 0xD3, 0x02]),
            CBAdvertisementDataServiceUUIDsKey: [CBUUID(string: "FFB0")],
            CBAdvertisementDataOverflowServiceUUIDsKey: [CBUUID(string: "181D")],
            CBAdvertisementDataServiceDataKey: [CBUUID(string: "181B"): Data([0x02, 0x20])],
        ]
        let advertisement = BluetoothScaleManager.advertisement(from: data, peripheralName: "MY_SCALE")
        #expect(advertisement.localName == "MY_SCALE", "the cached name stands in when the advertisement has none")
        #expect(advertisement.serviceUUIDs == ["FFB0", "181D"])
        #expect(advertisement.serviceData == ["181B": Data([0x02, 0x20])])
        #expect(ScaleDecoder.decode(advertisement: advertisement)?.weightKg == 72.3)

        let named = BluetoothScaleManager.advertisement(from: [CBAdvertisementDataLocalNameKey: "AAA002"], peripheralName: "old name")
        #expect(named.localName == "AAA002")
        #expect(named.manufacturerData == nil)
    }

    @Test func searchDetailsLeaveOutApplesDevicesAndPutTheStrongestFirst() {
        let details = BluetoothScaleManager.searchDetails(
            heard: [
                .init(name: "", services: [], manufacturerData: "4c001005", serviceData: "", signal: -40, connectable: true, count: 9),
                .init(name: "Headphones", services: ["180F"], manufacturerData: "0600", serviceData: "", signal: -70, connectable: true, count: 3),
                .init(name: "MY_SCALE", services: ["FFB0"], manufacturerData: "aca0", serviceData: "181B=0220", signal: -50, connectable: true, count: 14, decoded: 2),
            ],
            header: "Fud AI test"
        )
        let lines = details.split(separator: "\n").map(String.init)
        #expect(lines.prefix(3) == ["Bluetooth scale details", "Fud AI test", "Devices heard: 2"])
        #expect(lines[3] == "1. name=MY_SCALE signal=-50 heard=14 read=2 connectable=true services=FFB0 maker=aca0 serviceData=181B=0220 idle=0")
        #expect(lines[4].hasPrefix("2. name=Headphones"))
        #expect(!details.contains("4c00"))
    }

    @Test func searchDetailsEndWithWhatTheChosenScaleSent() {
        let details = BluetoothScaleManager.searchDetails(
            heard: [],
            header: "Fud AI test",
            chosen: ["Chosen scale: name=MY_SCALE format=icomonConnected", "connected", "FFB2 0714"]
        )
        #expect(details.split(separator: "\n").map(String.init) == [
            "Bluetooth scale details", "Fud AI test", "Devices heard: 0",
            "Chosen scale: name=MY_SCALE format=icomonConnected", "connected", "FFB2 0714",
        ])
    }

    @Test func theCopiedDetailsOnlyCarryTheChosenScalesOwnConnection() {
        var notes = BluetoothScaleManager.LinkNotes()
        notes.add("connected")
        notes.add("FFB2 0714")
        let connected = BluetoothScaleManager.PairedScale(id: UUID(), name: "MY_SCALE", family: .icomonConnected)
        let chosenSince = BluetoothScaleManager.PairedScale(id: UUID(), name: "", family: .okok, clockAgrees: true)

        #expect(BluetoothScaleManager.chosenLines(scale: connected, notes: notes, notesScale: connected.id) == [
            "Chosen scale: name=MY_SCALE format=icomonConnected clock=-", "connected", "FFB2 0714",
        ])
        // The record of a connection to the scale chosen before says nothing about this one.
        #expect(BluetoothScaleManager.chosenLines(scale: chosenSince, notes: notes, notesScale: connected.id) == [
            "Chosen scale: name=- format=okok clock=agrees",
        ])
        #expect(BluetoothScaleManager.chosenLines(scale: connected, notes: notes, notesScale: nil).count == 1)
        #expect(BluetoothScaleManager.chosenLines(scale: nil, notes: notes, notesScale: connected.id).isEmpty)
    }

    @Test func aConnectionsRecordCountsRepeatsAndKeepsItsStartAndItsLatestFrames() {
        var notes = BluetoothScaleManager.LinkNotes()
        notes.add("connected")
        notes.add("FFB2 0714a2")
        notes.add("FFB2 0714a2")
        notes.add("FFB2 0714a2")
        notes.add("FFB3 0714a3")
        notes.add("FFB2 0714a2")
        #expect(notes.lines == ["connected", "FFB2 0714a2 x3", "FFB3 0714a3", "FFB2 0714a2"])

        // A long weigh-in: the start explains the scale, the end holds the settled weight.
        var long = BluetoothScaleManager.LinkNotes()
        for index in 0..<500 { long.add("frame \(index)") }
        let startLimit = BluetoothScaleManager.LinkNotes.startLimit
        let latestLimit = BluetoothScaleManager.LinkNotes.latestLimit
        #expect(long.lines.count == startLimit + 1 + latestLimit)
        #expect(long.lines.first == "frame 0")
        #expect(long.lines[startLimit - 1] == "frame \(startLimit - 1)")
        #expect(long.lines[startLimit] == "(\(500 - startLimit - latestLimit) more)")
        #expect(long.lines[startLimit + 1] == "frame \(500 - latestLimit)")
        #expect(long.lines.last == "frame 499")
        long.add("frame 499")
        long.add("frame 499")
        #expect(long.lines.last == "frame 499 x3", "the locked value a scale keeps repeating")
        #expect(long.lines.count == startLimit + 1 + latestLimit)
    }

    @Test func characteristicPropertiesAreAbbreviated() {
        #expect(BluetoothScaleManager.propertyLetters([.read, .notify]) == "rn")
        #expect(BluetoothScaleManager.propertyLetters([.writeWithoutResponse]) == "w")
        #expect(BluetoothScaleManager.propertyLetters([.write, .indicate]) == "wi")
        #expect(BluetoothScaleManager.propertyLetters([]) == "")
    }

    // MARK: - Text

    @Test func weightsAreShownInTheUsersUnit() {
        #expect(BluetoothScaleText.weight(kilograms: 72.35, unit: .kg).hasSuffix(" kg"))
        #expect(BluetoothScaleText.weight(kilograms: 72.35, unit: .lbs).hasSuffix(" lb"))
        let pounds = BluetoothScaleText.weight(kilograms: 72.35, unit: .lbs).filter { $0.isNumber }
        #expect(pounds == "1595", "159.5 lb")
        #expect(BluetoothScaleText.supportedNames.count == Set(BluetoothScaleText.supportedNames).count, "each brand listed once")
        #expect(BluetoothScaleText.supportedNames.contains("Fitdays / iComon"))
    }

    @Test func theWayToTheSettingIsSpelledWithTheAppsOwnWords() {
        let parts = BluetoothScaleText.settingsPath.components(separatedBy: " › ")
        #expect(parts.count == 3)
        #expect(parts.allSatisfy { !$0.isEmpty })
        #expect(parts.first == String(localized: "Settings"))
        #expect(parts.last == String(localized: "Bluetooth Scale", table: BluetoothScaleText.table))
    }

    @Test func eachBluetoothProblemHasItsOwnWordsAndNoProblemHasNone() {
        #expect(BluetoothScaleText.problem(for: .ready).isEmpty)
        #expect(BluetoothScaleText.problem(for: .unknown).isEmpty, "not asked yet is not a problem")
        let problems = [BluetoothScaleManager.Availability.poweredOff, .unauthorized, .unsupported].map(BluetoothScaleText.problem(for:))
        #expect(problems.allSatisfy { !$0.isEmpty })
        #expect(Set(problems).count == 3)
    }

    @Test func theBluetoothPermissionTextShipsInTheApp() {
        let text = Bundle.main.object(forInfoDictionaryKey: "NSBluetoothAlwaysUsageDescription") as? String
        #expect(text?.isEmpty == false, "iOS ends the app when Bluetooth is used without this text")
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func everyStringShipsInEveryLanguage() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/BluetoothScale.xcstrings")
        #expect(strings.count >= 29)
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty, "\(language) is missing \(key)")
                for form in forms {
                    #expect(
                        LocalizationCatalogTests.formatArguments(form) == LocalizationCatalogTests.formatArguments(key),
                        "\(language) \(form) does not match the arguments of \(key)"
                    )
                }
            }
        }
        let usage = try #require(try LocalizationCatalogTests.sourceStrings("calorietracker/InfoPlist.xcstrings")["NSBluetoothAlwaysUsageDescription"])
        let localizations = usage["localizations"] as? [String: Any] ?? [:]
        for language in LocalizationCatalogTests.appLanguages + ["en"] {
            #expect(!LocalizationCatalogTests.translatedForms(localizations[language]).isEmpty, "\(language) is missing the Bluetooth permission text")
        }
    }
}
