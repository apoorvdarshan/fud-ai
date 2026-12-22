import Foundation
import Testing
@testable import calorietracker

/// shared/scale-readings/examples.json, for the rules in its README.
@MainActor
struct ScaleReadingParityTests {
    @Test func advertisementsMatchSharedExamples() throws {
        let shared = try SharedExample.load("scale-readings")
        try #require(!shared.advertisements.list.isEmpty)
        for row in shared.advertisements.list {
            let name = Comment(rawValue: row.name.string!)
            let advertisement = ScaleAdvertisement(
                localName: row["localName"].string, manufacturerData: row["manufacturer"].string.map(bytes),
                serviceData: row["serviceData"].fields.mapValues { bytes($0.string!) }, serviceUUIDs: row["services"].strings
            )
            expect(ScaleDecoder.decode(advertisement: advertisement), row.weight, name)
            #expect(ScaleDecoder.recognise(advertisement: advertisement)?.rawValue == row.known.string, name)
        }
        for row in shared.bodyMeasurements.list {
            let name = Comment(rawValue: row.name.string!)
            let advertisement = ScaleAdvertisement(manufacturerData: bytes(row.manufacturer.string!))
            #expect(ScaleDecoder.impedance(advertisement: advertisement) == row.ohms.double, name)
            #expect(ScaleDecoder.bodyMeasurementFailed(advertisement: advertisement) == row.failed.bool, name)
        }
    }

    @Test func connectionsMatchSharedExamples() throws {
        let shared = try SharedExample.load("scale-readings")
        try #require(!shared.connections.list.isEmpty)
        for row in shared.connections.list {
            var notifications = ScaleDecoder.Notifications()
            for frame in row.frames.list {
                let reading = notifications.decode(
                    bytes(frame.bytes.string!), characteristic: frame.from.string!, timeZone: TimeZone(identifier: row.zone.string!)!
                )
                expect(reading, frame.weight, "\(row.name.string!): \(frame.bytes.string!)")
            }
        }
        for row in shared.families.list {
            #expect(ScaleDecoder.connectedFamily(serviceUUIDs: row[0].strings, localName: row[1].string)?.rawValue == row[2].string, "\(row.value ?? "")")
        }
    }

    private func expect(_ frame: ScaleFrame?, _ expected: SharedExample, _ name: Comment) {
        #expect((frame == nil) == expected.isNull, name)
        guard let frame, !expected.isNull else { return }
        #expect(frame.family.rawValue == expected.family.string, name)
        #expect(isClose(frame.weightKg, expected.kg.double), name)
        #expect(frame.isStable == expected.stable.bool, name)
        #expect(frame.stampedAt == expected["at"].string.map { try! Date($0, strategy: .iso8601) }, name)
    }

    private func bytes(_ hex: String) -> Data {
        Data(stride(from: 0, to: hex.count, by: 2).map { UInt8(hex.dropFirst($0).prefix(2), radix: 16)! })
    }
}
