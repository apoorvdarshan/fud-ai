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
        // The scale's app rounds its own way and may stamp the time it synced, hours later.
        for (weightKg, hoursLater) in [(72.3, 0.0), (72.4, 0.0), (72.35, 6.0), (72.48, 9.0), (72.22, 3.0)] {
            let sample = WeightHealthSample(weightKg: weightKg, date: morning + hoursLater * 3600, fudaiID: nil)
            #expect(candidates([sample], existing: [logged]).isEmpty, "\(weightKg) kg, \(hoursLater) h later")
        }
    }

    @Test func otherReadingsStillComeIn() {
        let logged = WeightEntry(date: morning, weightKg: 72.35, source: WeightEntry.bluetoothScaleSource)
        // Further away than a rounding difference: a real second weigh-in that day.
        #expect(candidates([WeightHealthSample(weightKg: 72.9, date: morning + 3600, fudaiID: nil)], existing: [logged]).count == 1)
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
            #expect(!store.isEchoOfScaleWeighIn(weightKg: 73.05, date: morning - 86_400 + 60), "the entry that day was typed in")
            // The source is part of what gets saved.
            let reloaded = WeightStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            #expect(reloaded.entries.first { $0.weightKg == 72.35 }?.source == WeightEntry.bluetoothScaleSource)
        }
    }

    // MARK: - A weigh-in

    private func withStore(_ entries: [WeightEntry], _ body: (BluetoothScaleManager, WeightStore) throws -> Void) throws {
        try withDefaults { defaults in
            let backups = FileManager.default.temporaryDirectory.appendingPathComponent("BluetoothScaleTests-\(UUID().uuidString)", isDirectory: true)
            defer { try? FileManager.default.removeItem(at: backups) }
            let store = WeightStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            store.replaceAllEntries(entries)
            let manager = BluetoothScaleManager(defaults: defaults)
            manager.attach(weightStore: store)
            try body(manager, store)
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
            // Undo remembers the deletion, so the scale app's copy of it in Health stays out too.
            #expect(store.isDeletedHealthSample(WeightHealthSample(weightKg: 72.35, date: now + 3600, fudaiID: nil)))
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
        #expect(lines[3].hasPrefix("1. name=MY_SCALE signal=-50 heard=14 read=2 connectable=true services=FFB0 maker=aca0 serviceData=181B=0220"))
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

    @Test func theBluetoothPermissionTextShipsInTheApp() {
        let text = Bundle.main.object(forInfoDictionaryKey: "NSBluetoothAlwaysUsageDescription") as? String
        #expect(text?.isEmpty == false, "iOS ends the app when Bluetooth is used without this text")
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func everyStringShipsInEveryLanguage() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/BluetoothScale.xcstrings")
        #expect(strings.count >= 27)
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
