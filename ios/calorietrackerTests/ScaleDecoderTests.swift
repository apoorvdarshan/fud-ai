import Foundation
import Testing
@testable import calorietracker

/// The wire formats `ScaleDecoder` reads, one frame of each built the way the
/// scale sends it. No scale hardware is involved: these pin the byte layouts.
@MainActor
struct ScaleDecoderTests {
    private let address: [UInt8] = [0x11, 0x22, 0x33, 0x44, 0x55, 0x66]

    private func advertisement(
        manufacturer: [UInt8]? = nil,
        name: String? = nil,
        serviceData: [String: [UInt8]] = [:],
        services: [String] = []
    ) -> ScaleAdvertisement {
        ScaleAdvertisement(
            localName: name,
            manufacturerData: manufacturer.map { Data($0) },
            serviceData: serviceData.mapValues { Data($0) },
            serviceUUIDs: services
        )
    }

    private func decode(_ advertisement: ScaleAdvertisement) -> ScaleFrame? {
        ScaleDecoder.decode(advertisement: advertisement)
    }

    private func xor(_ bytes: ArraySlice<UInt8>, seed: UInt8 = 0) -> UInt8 {
        bytes.reduce(seed, ^)
    }

    private func expect(
        _ frame: ScaleFrame?,
        _ family: ScaleFamily,
        _ weightKg: Double,
        stable: Bool?,
        sourceLocation: SourceLocation = #_sourceLocation
    ) {
        #expect(frame?.family == family, sourceLocation: sourceLocation)
        #expect(abs((frame?.weightKg ?? -1) - weightKg) < 0.006, sourceLocation: sourceLocation)
        #expect(frame?.isStable == stable, sourceLocation: sourceLocation)
    }

    // MARK: - Fitdays / iComon broadcast

    /// Six bytes after the echoed address, XORed with the company identifier's high byte.
    private func icomon(grams: UInt32, locked: Bool, type: UInt8 = 0xAD, key: UInt8 = 0xA0, breakChecksum: Bool = false) -> [UInt8] {
        let value = (locked ? UInt32(1) << 31 : 0) | grams
        var payload: [UInt8] = [UInt8(value >> 24), UInt8(value >> 16 & 0xFF), UInt8(value >> 8 & 0xFF), UInt8(value & 0xFF), type]
        payload.append(UInt8((payload.reduce(0) { $0 + Int($1) } & 0x1F) + (breakChecksum ? 1 : 0)))
        return [0xAC, key] + address.reversed() + payload.map { $0 ^ key }
    }

    @Test func icomonBroadcastReadsLockedAndSettlingWeights() {
        expect(decode(advertisement(manufacturer: icomon(grams: 72_350, locked: true), name: "AAA002")), .icomonBroadcast, 72.35, stable: true)
        expect(decode(advertisement(manufacturer: icomon(grams: 71_900, locked: false))), .icomonBroadcast, 71.9, stable: false)
        expect(decode(advertisement(manufacturer: icomon(grams: 80_125, locked: true, key: 0x5C))), .icomonBroadcast, 80.125, stable: true)
    }

    @Test func icomonBroadcastIgnoresWhatIsNotAWeight() {
        #expect(decode(advertisement(manufacturer: icomon(grams: 500, locked: true, type: 0xA6))) == nil, "impedance frame")
        #expect(decode(advertisement(manufacturer: icomon(grams: 72_350, locked: true, breakChecksum: true))) == nil, "bad checksum")
        #expect(decode(advertisement(manufacturer: icomon(grams: 0, locked: false))) == nil, "empty platform")
    }

    /// What the user's own scale sent while it was awake with nobody on it
    /// (Fitdays "AAA044", copied from a phone): a weight frame of zero grams.
    private let realIdleFrame: [UInt8] = [0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9]

    @Test func aScaleWithNobodyOnItIsKnownForWhatItIsButCarriesNoWeight() {
        let idle = advertisement(manufacturer: realIdleFrame, name: "AAA044", services: ["FFB0"])
        #expect(decode(idle) == nil, "zero grams is not a weigh-in")
        #expect(ScaleDecoder.recognise(advertisement: idle) == .icomonBroadcast)
        // Either its name or its service is enough to say what it is.
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: realIdleFrame, name: "AAA044")) == .icomonBroadcast)
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: realIdleFrame, services: ["FFB0"])) == .icomonBroadcast)
        // Without either, the five-bit checksum is too little to go on.
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: realIdleFrame)) == nil)
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: realIdleFrame, name: "Headphones")) == nil)

        // The body measurement that follows a weigh-in is that scale too, and no weight.
        let impedance = advertisement(manufacturer: icomon(grams: 500, locked: true, type: 0xA6), name: "AAA044")
        #expect(decode(impedance) == nil)
        #expect(ScaleDecoder.recognise(advertisement: impedance) == .icomonBroadcast)
        // A frame with a weight is recognised as well as read.
        let weighing = advertisement(manufacturer: icomon(grams: 69_200, locked: true), name: "AAA044")
        #expect(ScaleDecoder.recognise(advertisement: weighing) == .icomonBroadcast)
        expect(decode(weighing), .icomonBroadcast, 69.2, stable: true)
    }

    @Test func otherFormatsThatIdentifyThemselvesAreKnownWhenIdleToo() {
        let stamp: [UInt8] = [0xEA, 0x07, 12, 5, 23, 0, 0]
        // Xiaomi with its "weight removed" bit set.
        let removed = advertisement(serviceData: ["181D": [0xA2, 0x86, 0x38] + stamp])
        #expect(decode(removed) == nil)
        #expect(ScaleDecoder.recognise(advertisement: removed) == .xiaomi)

        var okok = [UInt8](repeating: 0, count: 19)
        okok[6] = 0x05
        okok[12] = xor(okok[0..<12], seed: 0x20)
        #expect(decode(advertisement(manufacturer: [0xCA, 0x20] + okok)) == nil)
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0xCA, 0x20] + okok)) == .okok)

        var qn = [UInt8](repeating: 0, count: 22)
        qn[0] = 0xAA; qn[1] = 0xBB
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0xFF, 0xFF] + qn)) == .qnBroadcast)
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0xE0, 0x00, 0x00, 0, 0] + address, name: "da")) == .scaleUp)

        // Formats with no checksum, name or service of their own are only known by a weight.
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0xFF, 0xF0, 0x00, 0x00, 0x00, 0x00])) == nil)
        var eufy = [UInt8](repeating: 0, count: 19)
        eufy[10] = 0x01
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0x64, 0xBC] + eufy)) == nil)
        #expect(ScaleDecoder.recognise(advertisement: advertisement(manufacturer: [0x4C, 0x00, 0x10, 0x05, 0x0B, 0x1C, 0x6E, 0x2F, 0x5A])) == nil, "Apple")
        #expect(ScaleDecoder.recognise(advertisement: advertisement()) == nil)
    }

    @Test func randomManufacturerDataIsNotTakenForAnIdleScale() {
        var generator = SystemRandomNumberGenerator()
        var hits = 0
        for _ in 0..<100_000 {
            let length = Int.random(in: 4...28, using: &generator)
            let bytes = (0..<length).map { _ in UInt8.random(in: 0...255, using: &generator) }
            if ScaleDecoder.recognise(advertisement: advertisement(manufacturer: bytes, name: "Headphones")) != nil { hits += 1 }
        }
        #expect(hits < 60, "\(hits) of 100000 random payloads were taken for a scale")
    }

    // MARK: - OKOK / Chipsea

    @Test func okokV20ChecksItsChecksumAndResolution() {
        var body = [UInt8](repeating: 0, count: 19)
        body[6] = 0x05; body[8] = 0x1C; body[9] = 0x43
        body[12] = xor(body[0..<12], seed: 0x20)
        expect(decode(advertisement(manufacturer: [0xCA, 0x20] + body)), .okok, 72.35, stable: true)

        var coarse = body
        coarse[6] = 0x01; coarse[8] = 0x02; coarse[9] = 0xD3
        coarse[12] = xor(coarse[0..<12], seed: 0x20)
        expect(decode(advertisement(manufacturer: [0xCA, 0x20] + coarse)), .okok, 72.3, stable: true)

        var broken = body
        broken[12] ^= 0xFF
        #expect(decode(advertisement(manufacturer: [0xCA, 0x20] + broken)) == nil)
    }

    @Test func okokV11ReadsKilogramsAndPounds() {
        var kilograms = [UInt8](repeating: 0, count: 23)
        kilograms[3] = 0x1C; kilograms[4] = 0x43; kilograms[9] = 0x04
        kilograms[16] = xor(kilograms[0..<16], seed: 0xCA ^ 0x11)
        expect(decode(advertisement(manufacturer: [0xCA, 0x11] + kilograms)), .okok, 72.35, stable: nil)

        var pounds = [UInt8](repeating: 0, count: 23)
        pounds[3] = 0x06; pounds[4] = 0x3B; pounds[9] = 0x10   // 159.5 lb
        pounds[16] = xor(pounds[0..<16], seed: 0xCA ^ 0x11)
        expect(decode(advertisement(manufacturer: [0xCA, 0x11] + pounds)), .okok, 72.348, stable: nil)
    }

    @Test func okokOlderFormats() {
        expect(decode(advertisement(manufacturer: [0xFF, 0xF0, 0x00, 0x00, 0xD3, 0x02])), .okok, 72.3, stable: nil)

        var body = [UInt8](repeating: 0, count: 13)
        body[0] = 0x02; body[1] = 0xD3; body[6] = 0x01
        expect(decode(advertisement(manufacturer: [0xC0, 0x10] + body)), .okok, 72.3, stable: true)
        body[6] = 0x00
        expect(decode(advertisement(manufacturer: [0xC0, 0x10] + body)), .okok, 72.3, stable: false)

        var stones = [UInt8](repeating: 0, count: 13)
        stones[0] = 11; stones[1] = 55; stones[6] = 0x19   // 11 st 5.5 lb
        expect(decode(advertisement(manufacturer: [0xC0, 0x10] + stones)), .okok, 11 * 6.350_293_18 + 5.5 / 2.204_622_621_8, stable: true)
    }

    // MARK: - Renpho / QN broadcast

    @Test func qnBroadcastStableFlagDependsOnTheModel() {
        var body = [UInt8](repeating: 0, count: 22)
        body[0] = 0xAA; body[1] = 0xBB; body[15] = 0x20; body[17] = 0x43; body[18] = 0x1C
        expect(decode(advertisement(manufacturer: [0xFF, 0xFF] + body)), .qnBroadcast, 72.35, stable: true)
        body[15] = 0x14
        expect(decode(advertisement(manufacturer: [0xFF, 0xFF] + body)), .qnBroadcast, 72.35, stable: false)
        // Bit 0 only counts for the family that carries 51 0E 03 at 19.
        body[15] = 0x15
        expect(decode(advertisement(manufacturer: [0xFF, 0xFF] + body)), .qnBroadcast, 72.35, stable: false)
        body[19] = 0x51; body[20] = 0x0E; body[21] = 0x03
        expect(decode(advertisement(manufacturer: [0xFF, 0xFF] + body)), .qnBroadcast, 72.35, stable: true)
    }

    // MARK: - Xiaomi

    @Test func xiaomiScaleAndBodyCompositionScale() {
        let stamp: [UInt8] = [0xEA, 0x07, 12, 5, 23, 0, 0]
        expect(decode(advertisement(serviceData: ["181D": [0x22, 0x86, 0x38] + stamp])), .xiaomi, 72.35, stable: true)
        expect(decode(advertisement(serviceData: ["181D": [0x02, 0x86, 0x38] + stamp])), .xiaomi, 72.35, stable: false)
        expect(decode(advertisement(serviceData: ["181D": [0x23, 0x4E, 0x3E] + stamp])), .xiaomi, 72.348, stable: true)
        #expect(decode(advertisement(serviceData: ["181D": [0xA2, 0x86, 0x38] + stamp])) == nil, "weight removed")

        expect(decode(advertisement(serviceData: ["181B": [0x02, 0x26] + stamp + [0xF4, 0x01, 0x86, 0x38]])), .xiaomi, 72.35, stable: true)
        expect(decode(advertisement(serviceData: ["181B": [0x02, 0x04] + stamp + [0, 0, 0x86, 0x38]])), .xiaomi, 72.35, stable: false)
        expect(decode(advertisement(serviceData: ["181B": [0x03, 0x20] + stamp + [0, 0, 0x4E, 0x3E]])), .xiaomi, 72.348, stable: true)
        #expect(decode(advertisement(serviceData: ["181B": [0x02, 0xA0] + stamp + [0, 0, 0x86, 0x38]])) == nil, "weight removed")
    }

    // MARK: - Other broadcast scales

    @Test func scaleUpNeedsItsOwnName() {
        expect(decode(advertisement(manufacturer: [0xE0, 0x1C, 0x43, 0x01, 0xF4] + address, name: "da")), .scaleUp, 72.35, stable: true)
        expect(decode(advertisement(manufacturer: [0xD0, 0x1C, 0x43, 0, 0] + address, name: "da")), .scaleUp, 72.35, stable: false)
        // The flag byte doubles as a company identifier's low byte, so other devices start the same way.
        #expect(decode(advertisement(manufacturer: [0xE0, 0x1C, 0x43, 0x01, 0xF4] + address, name: "Pixel Buds")) == nil)
    }

    @Test func sinocareAndIFIT() {
        var body = [UInt8](repeating: 0, count: 17)
        body[6] = 0xCE; body[7] = 0x01; body[8] = 0x02; body[9] = 0x43; body[10] = 0x1C
        body[16] = xor(body[6..<16])
        expect(decode(advertisement(manufacturer: [0x64, 0xFF] + body, name: "Weight Scale")), .lefuBroadcast, 72.35, stable: nil)
        expect(decode(advertisement(manufacturer: [0x00, 0x00] + body, name: "IFIT")), .lefuBroadcast, 72.35, stable: nil)
        #expect(decode(advertisement(manufacturer: [0x64, 0xFF] + body, name: "eufy T9149")) == nil, "another brand shares the company identifier")
    }

    @Test func etekcityEufyYunmaiAndPicooc() {
        var etekcity = [UInt8](repeating: 0, count: 20)
        etekcity[0] = 0x01; etekcity[10] = 0x9E; etekcity[11] = 0x1A; etekcity[12] = 0x01; etekcity[15] = 0x01
        expect(decode(advertisement(manufacturer: [0xD0, 0x06] + etekcity, services: ["FFD0"])), .etekcityBroadcast, 72.35, stable: true)
        etekcity[15] = 0
        expect(decode(advertisement(manufacturer: [0xD0, 0x06] + etekcity, services: ["FFD0"])), .etekcityBroadcast, 72.35, stable: false)

        var eufy = [UInt8](repeating: 0, count: 19)
        eufy[10] = 0x01; eufy[12] = 0x43; eufy[13] = 0x1C
        expect(decode(advertisement(manufacturer: [0x64, 0xBC] + eufy)), .eufyBroadcast, 72.35, stable: nil)
        eufy[10] = 0x40
        #expect(decode(advertisement(manufacturer: [0x64, 0xBC] + eufy)) == nil, "a frame without a weight")

        var yunmai: [UInt8] = Array(address.reversed()) + [0x0B, 0x74, 0x17, 0x04, 0x02, 0x1C, 0x43, 0x00, 0x00, 0x00]
        yunmai[15] = xor(yunmai[9...14])
        expect(decode(advertisement(manufacturer: yunmai)), .yunmaiBroadcast, 72.35, stable: true)
        yunmai[10] = 0x01
        yunmai[15] = xor(yunmai[9...14])
        expect(decode(advertisement(manufacturer: yunmai)), .yunmaiBroadcast, 72.35, stable: false)

        var picooc: [UInt8] = address + [0x39, 0x1F, 0x05, 0xA7, 0xFF, 0xFF, 0x06, 0x3B, 0x00, 0x00]
        picooc[15] = UInt8(0xFF - picooc[0..<15].reduce(0) { ($0 + Int($1)) & 0xFF })
        expect(decode(advertisement(manufacturer: picooc, name: "PICOOC-L")), .picoocBroadcast, 72.35, stable: true)
    }

    // MARK: - Connected scales

    @Test func bluetoothStandardWeightAndBodyComposition() {
        var notifications = ScaleDecoder.Notifications()
        expect(notifications.decode(Data([0x00, 0x86, 0x38]), characteristic: "2A9D"), .bluetoothStandard, 72.35, stable: true)
        // Pounds, with a time stamp after the weight.
        expect(notifications.decode(Data([0x03, 0x4E, 0x3E, 0xEA, 0x07, 12, 5, 23, 0, 0]), characteristic: "2A9D"), .bluetoothStandard, 72.348, stable: true)
        // Flags 0602: weight, impedance and a time stamp, so the weight sits after both.
        let composition: [UInt8] = [0x02, 0x06, 0xC8, 0x00, 0xEA, 0x07, 12, 5, 23, 0, 0, 0x88, 0x13, 0x86, 0x38]
        expect(notifications.decode(Data(composition), characteristic: "2A9C"), .bluetoothStandard, 72.35, stable: true)
        #expect(notifications.decode(Data([0x00, 0x00, 0xC8, 0x00]), characteristic: "2A9C") == nil, "no weight in the packet")
        #expect(notifications.decode(Data([0x00, 0x04, 0xC8]), characteristic: "2A9C") == nil, "cut short")
    }

    @Test func bluetoothStandardTimeStampsAreReadOnTheScalesOwnClock() throws {
        let utc = try #require(TimeZone(identifier: "UTC"))
        let stamp: [UInt8] = [0xEA, 0x07, 12, 5, 23, 4, 9]   // 2026-12-05 23:04:09
        // Pinned as an instant: the scale's year is a Gregorian one, whatever
        // calendar the phone running this is set to.
        let expected = Date(timeIntervalSince1970: 1_796_511_849)
        var notifications = ScaleDecoder.Notifications()

        #expect(notifications.decode(Data([0x02, 0x86, 0x38] + stamp), characteristic: "2A9D", timeZone: utc)?.stampedAt == expected)
        // The scale's clock has no time zone: it is read in the phone's.
        let kolkata = try #require(TimeZone(identifier: "Asia/Kolkata"))
        #expect(notifications.decode(Data([0x02, 0x86, 0x38] + stamp), characteristic: "2A9D", timeZone: kolkata)?.stampedAt == expected - 5.5 * 3600)
        #expect(notifications.decode(Data([0x00, 0x86, 0x38]), characteristic: "2A9D", timeZone: utc)?.stampedAt == nil, "no stamp in the frame")
        // The flag is what counts, not bytes that happen to follow the weight.
        #expect(notifications.decode(Data([0x04, 0x86, 0x38] + stamp), characteristic: "2A9D", timeZone: utc)?.stampedAt == nil)
        // A body composition frame carries it right after the body fat percentage.
        let composition: [UInt8] = [0x02, 0x06, 0xC8, 0x00] + stamp + [0x88, 0x13, 0x86, 0x38]
        let frame = notifications.decode(Data(composition), characteristic: "2A9C", timeZone: utc)
        expect(frame, .bluetoothStandard, 72.35, stable: true)
        #expect(frame?.stampedAt == expected)

        // A scale that does not know the date says so with zeros; the weight still counts.
        for unknown: [UInt8] in [[0, 0, 0, 0, 0, 0, 0], [0xEA, 0x07, 0, 5, 23, 4, 9], [0xEA, 0x07, 13, 5, 23, 4, 9], [0xEA, 0x07, 12, 5, 24, 4, 9]] {
            let undated = notifications.decode(Data([0x02, 0x86, 0x38] + unknown), characteristic: "2A9D", timeZone: utc)
            expect(undated, .bluetoothStandard, 72.35, stable: true)
            #expect(undated?.stampedAt == nil)
        }
        let cutShort = notifications.decode(Data([0x02, 0x86, 0x38, 0xEA, 0x07, 12]), characteristic: "2A9D", timeZone: utc)
        expect(cutShort, .bluetoothStandard, 72.35, stable: true)
        #expect(cutShort?.stampedAt == nil)
        // Formats without a stamp never claim one.
        #expect(notifications.decode(Data([0xAC, 0x02, 0x1C, 0x43, 0x00, 0x00, 0xCA, 0x29]), characteristic: "FFB2", timeZone: utc)?.stampedAt == nil)
    }

    private func ac27(type: UInt8, body: [UInt8]) -> Data {
        var frame: [UInt8] = [0xAC, 0x27] + body + [UInt8](repeating: 0, count: 16 - body.count) + [type]
        // Bit 5 of the last byte is a device flag; only the low five bits are the checksum.
        frame.append(UInt8(frame[2...18].reduce(0) { $0 + Int($1) } & 0x1F) | 0x20)
        return Data(frame)
    }

    private func sequenced(type: UInt8, body: [UInt8]) -> Data {
        var frame: [UInt8] = [0x07, 0x14, 0x00, type] + body + [UInt8](repeating: 0, count: 15 - body.count)
        frame.append(UInt8(frame[3...18].reduce(0) { $0 + Int($1) } & 0x1F))
        return Data(frame)
    }

    @Test func icomonConnectedSpeaksThreeFramings() {
        var notifications = ScaleDecoder.Notifications()
        // "AC 27": 69 5B 8A is 88 970 g once the flag bits above bit 17 are dropped.
        expect(notifications.decode(ac27(type: 0xD5, body: [0x80, 0x69, 0x5B, 0x8A]), characteristic: "FFB2"), .icomonConnected, 88.97, stable: true)
        expect(notifications.decode(ac27(type: 0xD5, body: [0x00, 0x69, 0x5B, 0x8A]), characteristic: "FFB2"), .icomonConnected, 88.97, stable: false)
        #expect(notifications.decode(ac27(type: 0xD6, body: [0, 0, 0x02, 0x10, 0, 0, 0, 0, 0]), characteristic: "FFB2") == nil, "a result that carries no weight")
        #expect(notifications.decode(ac27(type: 0xD8, body: [0, 0x69, 0x5B, 0x8A]), characteristic: "FFB2") == nil, "a stored weigh-in is not a new one")

        // Sequenced frames: A2 is the live stream, A3 the result. Some models set flag bits in the top byte.
        expect(notifications.decode(sequenced(type: 0xA2, body: [0x04, 0x00, 0x69, 0x1A, 0x9E]), characteristic: "FFB2"), .icomonConnected, 72.35, stable: true)
        expect(notifications.decode(sequenced(type: 0xA2, body: [0x02, 0x00, 0x01, 0x1A, 0x9E]), characteristic: "FFB2"), .icomonConnected, 72.35, stable: false)
        expect(notifications.decode(sequenced(type: 0xA3, body: [0x00, 0x01, 0x1A, 0x9E, 0x48, 0x02, 0x10]), characteristic: "FFB3"), .icomonConnected, 72.35, stable: true)
        #expect(notifications.decode(sequenced(type: 0xA4, body: [0x00, 0x01, 0x1A, 0x9E]), characteristic: "FFB3") == nil, "stored history")
        #expect(notifications.decode(sequenced(type: 0xA1, body: [0x01, 0x02, 0x03]), characteristic: "FFB3") == nil, "device information")
        expect(notifications.decode(Data([0x07, 0x09, 0x00, 0xA2, 0x01, 0x00, 0x01, 0x1A, 0x9E]), characteristic: "FFB2"), .icomonConnected, 72.35, stable: false)
        var broken = [UInt8](sequenced(type: 0xA2, body: [0x04, 0x00, 0x01, 0x1A, 0x9E]))
        broken[19] ^= 0x01
        #expect(notifications.decode(Data(broken), characteristic: "FFB2") == nil, "bad checksum")

        // "AC 02": CE is live, CA final, CB impedance.
        expect(notifications.decode(Data([0xAC, 0x02, 0x1C, 0x43, 0x00, 0x00, 0xCA, 0x29]), characteristic: "FFB2"), .icomonConnected, 72.35, stable: true)
        expect(notifications.decode(Data([0xAC, 0x02, 0x1C, 0x43, 0x00, 0x00, 0xCE, 0x2D]), characteristic: "FFB2"), .icomonConnected, 72.35, stable: false)
        #expect(notifications.decode(Data([0xAC, 0x02, 0xFD, 0x01, 0x02, 0x10, 0xCB, 0xDB]), characteristic: "FFB2") == nil)
        var finished = [UInt8](repeating: 0, count: 20)
        finished[0] = 0xAC; finished[1] = 0x02; finished[2] = 0xFF; finished[12] = 0x02; finished[13] = 0xD3
        expect(notifications.decode(Data(finished), characteristic: "FFB2"), .icomonConnected, 72.3, stable: true)
    }

    @Test func qnConnectedFollowsTheBoardsAnnouncedResolution() {
        var fine = ScaleDecoder.Notifications()
        expect(fine.decode(Data([0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0x01, 0xF4, 0x01, 0xF0]), characteristic: "FFE1"), .qnConnected, 72.35, stable: true)
        expect(fine.decode(Data([0x10, 0x0B, 0x15, 0x1C, 0x43, 0x00, 0, 0, 0, 0]), characteristic: "FFE1"), .qnConnected, 72.35, stable: false)

        var coarse = ScaleDecoder.Notifications()
        #expect(coarse.decode(Data([0x12, 0x11, 0xFF, 0, 0, 0, 0, 0, 0, 0, 0x00, 0, 0, 0]), characteristic: "FFF1") == nil, "the announcement carries no weight")
        expect(coarse.decode(Data([0x10, 0x0C, 0xFF, 0x01, 0x02, 0x02, 0xD3, 0x01, 0xF4, 0x01, 0xF0, 0x00]), characteristic: "FFF1"), .qnConnected, 72.3, stable: true)
        expect(coarse.decode(Data([0x10, 0x0C, 0xFF, 0x01, 0x01, 0x02, 0xD3, 0, 0, 0, 0, 0]), characteristic: "FFF1"), .qnConnected, 72.3, stable: nil)
        expect(coarse.decode(Data([0x10, 0x0C, 0xFF, 0x01, 0x00, 0x02, 0xD3, 0, 0, 0, 0, 0]), characteristic: "FFF1"), .qnConnected, 72.3, stable: false)
    }

    @Test func qnConnectedOnlyRescalesABoardThatAnnouncedTheCoarserUnit() {
        // A board counting in 0.01 kg is taken at its word, however heavy: 250.00 kg
        // stays 250 kg instead of turning into a believable 25 kg.
        var fine = ScaleDecoder.Notifications()
        expect(fine.decode(Data([0x10, 0x0B, 0x15, 0x61, 0xA8, 0x01, 0, 0, 0, 0]), characteristic: "FFE1"), .qnConnected, 250, stable: true)
        #expect(fine.decode(Data([0x10, 0x0B, 0x15, 0x75, 0x31, 0x01, 0, 0, 0, 0]), characteristic: "FFE1") == nil, "300.01 kg is past what a person weighs")

        // A board that announced 0.1 kg and then counts in 0.01 kg would read 723.5 kg.
        var mislabelled = ScaleDecoder.Notifications()
        #expect(mislabelled.decode(Data([0x12, 0x11, 0xFF, 0, 0, 0, 0, 0, 0, 0, 0x00, 0, 0, 0]), characteristic: "FFE1") == nil)
        expect(mislabelled.decode(Data([0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0, 0, 0, 0]), characteristic: "FFE1"), .qnConnected, 72.35, stable: true)
    }

    @Test func connectedFamilyIsJudgedByAdvertisedServices() {
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["181B"], localName: "MIBFS") == .bluetoothStandard)
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["FFB0"], localName: "MY_SCALE") == .icomonConnected)
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["FFE0"], localName: "QN-Scale") == .qnConnected)
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["FFF0", "AE00"], localName: "Fit Plus") == .qnConnected)
        // FFF0 alone is shared with scales that speak other protocols.
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["FFF0"], localName: "eufy T9146") == nil)
        #expect(ScaleDecoder.connectedFamily(serviceUUIDs: ["180F"], localName: "Headphones") == nil)
        for family in ScaleFamily.allCases where family.needsConnection {
            #expect([ScaleFamily.bluetoothStandard, .icomonConnected, .qnConnected].contains(family))
        }
    }

    // MARK: - Not a scale

    @Test func otherDevicesAreNotReadAsScales() {
        #expect(decode(advertisement(manufacturer: [0x4C, 0x00, 0x10, 0x05, 0x0B, 0x1C, 0x6E, 0x2F, 0x5A])) == nil, "Apple")
        #expect(decode(advertisement(manufacturer: [0x06, 0x00, 0x01, 0x09, 0x20, 0x02] + [UInt8](repeating: 0x5A, count: 20))) == nil, "Microsoft")
        #expect(decode(advertisement()) == nil)
        #expect(decode(advertisement(manufacturer: [0xFF])) == nil)
        var notifications = ScaleDecoder.Notifications()
        #expect(notifications.decode(Data([0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0, 0, 0, 0]), characteristic: "2A19") == nil, "battery level")
        #expect(notifications.decode(Data(), characteristic: "FFB2") == nil)
        #expect(notifications.decode(Data([0x00]), characteristic: "2A9D") == nil)
    }

    @Test func weightsOutsideAPersonsRangeAreDropped() {
        var notifications = ScaleDecoder.Notifications()
        #expect(notifications.decode(Data([0x00, 0xD0, 0x07]), characteristic: "2A9D")?.weightKg == 10, "10 kg is the floor")
        #expect(notifications.decode(Data([0x00, 0xCF, 0x07]), characteristic: "2A9D") == nil, "9.995 kg")
        #expect(notifications.decode(Data([0x00, 0x60, 0xEA]), characteristic: "2A9D")?.weightKg == 300)
        #expect(notifications.decode(Data([0x00, 0x61, 0xEA]), characteristic: "2A9D") == nil, "300.005 kg")
    }

    /// Random manufacturer data must almost never look like a scale: the search
    /// screen offers a device only after two frames in a row decode.
    @Test func randomManufacturerDataRarelyDecodes() {
        var generator = SystemRandomNumberGenerator()
        var hits = 0
        for _ in 0..<100_000 {
            let length = Int.random(in: 4...28, using: &generator)
            let bytes = (0..<length).map { _ in UInt8.random(in: 0...255, using: &generator) }
            if decode(advertisement(manufacturer: bytes)) != nil { hits += 1 }
        }
        #expect(hits < 250, "\(hits) of 100000 random payloads read as a scale")
    }
}
