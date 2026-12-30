import Foundation
import Testing
@testable import calorietracker

/// shared/kitchen-scale-readings/examples.json, for the rules in its README, and what the kitchen
/// scale sheet does with a scale. Bluetooth itself isn't exercised: the simulator has no radio.
@MainActor
struct KitchenScaleTests {
    private let start = Date(timeIntervalSince1970: 1_798_000_000)

    // MARK: - Shared examples

    @Test func readingsMatchSharedExamples() throws {
        let shared = try SharedExample.load("kitchen-scale-readings")
        try #require(!shared.readings.list.isEmpty)
        for row in shared.readings.list {
            let name = Comment(rawValue: row.name.string!)
            let model = try #require(KitchenScaleModel(rawValue: row.model.string!), name)
            let reading = KitchenScaleDecoder.decode(bytes(row.bytes.string!), from: model)
            #expect(isClose(reading?.grams, row.grams.double), name)
            #expect(reading?.isStable == row["stable"].bool, name)
        }
    }

    @Test func kitchenAndBathroomScalesAreNeverMixedUp() throws {
        let shared = try SharedExample.load("kitchen-scale-readings")
        try #require(!shared.models.list.isEmpty && !shared.notABathroomScale.list.isEmpty)
        for row in shared.models.list {
            #expect(KitchenScaleDecoder.model(named: row[0].string)?.rawValue == row[1].string, "\(row.value ?? "")")
        }
        for name in shared.notYet.strings {
            #expect(KitchenScaleDecoder.isKnownButUnreadable(name) && KitchenScaleDecoder.model(named: name) == nil, "\(name)")
        }
        for row in shared.notABathroomScale.list {
            let name = Comment(rawValue: row.name.string!)
            let advertisement = ScaleAdvertisement(
                localName: row.localName.string, manufacturerData: row["manufacturer"].string.map(bytes), serviceUUIDs: row.services.strings
            )
            #expect(ScaleDecoder.decode(advertisement: advertisement) == nil, name)
            #expect(ScaleDecoder.recognise(advertisement: advertisement) == nil, name)
            #expect(ScaleDecoder.connectedFamily(serviceUUIDs: row.services.strings, localName: row.localName.string) == nil, name)
        }
        // No bathroom scale in the other examples is taken for a kitchen scale.
        for row in try SharedExample.load("scale-readings").advertisements.list {
            #expect(!KitchenScaleDecoder.isKitchenScale(row["localName"].string), "\(row.name.string!)")
        }
        // A food scale's frame says nothing to the bathroom scales' decoder either.
        for row in shared.readings.list where !row.grams.isNull {
            var notifications = ScaleDecoder.Notifications()
            for characteristic in ["1A12", "2C12", "FFF1", "FFF4", "FFE1", "FF11"] {
                let frame = notifications.decode(bytes(row.bytes.string!), characteristic: characteristic, timeZone: .gmt)
                #expect(frame == nil, "\(row.name.string!), \(characteristic)")
            }
        }
    }

    @Test func weighingsMatchSharedExamples() throws {
        let shared = try SharedExample.load("kitchen-scale-readings")
        try #require(!shared.weighings.list.isEmpty)
        for weighing in shared.weighings.list {
            var weight = KitchenScaleWeight()
            for step in weighing.steps.list {
                let name = Comment(rawValue: "\(weighing.name.string!), \(step["at"].double!) s")
                let now = start.addingTimeInterval(step["at"].double!)
                if step["tare"].bool == true { weight.tare() }
                if let grams = step["grams"].double {
                    weight.take(KitchenScaleReading(grams: grams, isStable: step["stable"].bool), at: now)
                }
                #expect(isClose(weight.grams, step.shows.double), name)
                #expect(weight.isSettled(at: now) == step.settled.bool, name)
            }
        }
    }

    // MARK: - The sheet

    private func withManager(_ body: (KitchenScaleManager, UserDefaults) throws -> Void) throws {
        let suite = "KitchenScaleTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        try body(KitchenScaleManager(defaults: defaults), defaults)
    }

    @Test func aFoundScaleIsUsedAndRememberedOnThisPhoneOnly() throws {
        try withManager { manager, defaults in
            let id = UUID()
            #expect(!manager.heard(name: "QN-Scale", from: UUID()), "a bathroom scale")
            #expect(!manager.heard(name: "Decent Scale", from: UUID()))
            #expect(manager.unreadableName == "Decent Scale")
            #expect(!manager.heard(name: "ES-SNG01", from: id))
            #expect(!manager.heard(name: "ES-SNG01", from: id))
            #expect(manager.found == [.init(id: id, name: "ES-SNG01", model: .renpho)], "listed once, and only what can be read")

            manager.use(manager.found[0])
            #expect(manager.heard(name: "ES-SNG01", from: id))
            #expect(!manager.heard(name: "ES-SNG01", from: UUID()), "another scale of the same kind")
            #expect(KitchenScaleManager(defaults: defaults).scale == manager.found[0])
            #expect(CloudBackupPolicy.excludedKeys.contains(KitchenScaleManager.rememberedKey))

            manager.useAnotherScale()
            #expect(manager.scale == nil)
            #expect(KitchenScaleManager(defaults: defaults).scale == nil)
            defaults.set(Data(#"{"id":"x","model":"from a newer version"}"#.utf8), forKey: KitchenScaleManager.rememberedKey)
            #expect(KitchenScaleManager(defaults: defaults).scale == nil)
        }
    }

    @Test func aLostConnectionForgetsTheWeightAndIsPickedUpAgain() throws {
        try withManager { manager, _ in
            let id = UUID()
            manager.use(.init(id: id, name: "ES-SNG01", model: .renpho))
            manager.connecting()
            manager.connected()
            manager.received(bytes("55AA1000040000007285"), at: start)
            #expect(manager.weight.grams == 114 && manager.isSettled)
            manager.tare()
            #expect(manager.weight.grams == 0)
            #expect(!manager.heard(name: nil, from: id, at: start), "already connected")

            manager.disconnected(at: start)
            #expect(manager.phase == .lost && manager.weight.grams == nil && !manager.isSettled)
            #expect(!manager.heard(name: nil, from: id, at: start + 1), "not right away")
            #expect(manager.heard(name: nil, from: id, at: start + KitchenScaleManager.retryPause))
        }
    }

    @Test func aScaleThatSendsNothingReadableSaysSo() throws {
        try withManager { manager, _ in
            manager.use(.init(id: UUID(), name: "LFSmart Scale", model: .lefu))
            manager.connecting()
            manager.connected()
            manager.received(bytes("0102"), at: start)
            manager.nothingReadable()
            #expect(manager.isUnreadable)
            manager.received(bytes("000000B90000000004"), at: start)
            #expect(!manager.isUnreadable && manager.weight.grams == 18.5)
            manager.nothingReadable()
            #expect(!manager.isUnreadable)
        }
    }

    @Test func theWeightKeepsTheAmountsUnitWhenItIsAMeasure() {
        let ml = ServingUnitOption(unit: "ml", gramsPerUnit: 1.03)
        #expect(KitchenScaleAmount.unit(for: ml) == ml)
        #expect(KitchenScaleAmount.unit(for: ServingUnitOption(unit: "oz", gramsPerUnit: 28.35)).unit == "oz")
        #expect(KitchenScaleAmount.unit(for: ServingUnitOption(unit: "slice", gramsPerUnit: 30)).isGramUnit)
        #expect(KitchenScaleAmount.usable(143, isSettled: true) == 143)
        #expect(KitchenScaleAmount.usable(143, isSettled: false) == nil)
        #expect(KitchenScaleAmount.usable(0, isSettled: true) == nil)
        #expect(KitchenScaleAmount.usable(-5, isSettled: true) == nil)
        #expect(KitchenScaleAmount.usable(nil, isSettled: true) == nil)
    }

    private func bytes(_ hex: String) -> Data {
        Data(stride(from: 0, to: hex.count, by: 2).map { UInt8(hex.dropFirst($0).prefix(2), radix: 16)! })
    }
}
