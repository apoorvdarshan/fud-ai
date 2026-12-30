import Foundation

/// One weight a scale reported over Bluetooth, already converted to kilograms.
nonisolated struct ScaleFrame: Equatable, Sendable {
    /// The scale family whose format matched.
    let family: ScaleFamily
    let weightKg: Double
    /// What the scale says about this value: `true` once the display has locked,
    /// `false` while it is still settling, `nil` when the format carries no such
    /// flag (the caller then waits for the value to stop changing).
    let isStable: Bool?
    /// When the scale says the weigh-in was taken, for the formats that carry the
    /// scale's own time stamp. The scale's clock has no time zone and may never
    /// have been set, so this is only compared with the phone's clock, never used
    /// as the date of an entry (see `ScaleClock`).
    var stampedAt: Date? = nil
}

/// The scale families Fud AI can read. Each case is one wire format, not one
/// brand: a format is usually shared by many relabelled scales.
nonisolated enum ScaleFamily: String, CaseIterable, Codable, Sendable {
    case bluetoothStandard
    case icomonBroadcast
    case icomonConnected
    case xiaomi
    case okok
    case qnBroadcast
    case qnConnected
    case scaleUp
    case lefuBroadcast
    case etekcityBroadcast
    case eufyBroadcast
    case yunmaiBroadcast
    case picoocBroadcast

    /// The brand or app the format is best known by. Nil for scales that follow the
    /// Bluetooth standard, which have no brand of their own to show.
    var brand: String? {
        switch self {
        case .bluetoothStandard: return nil
        case .icomonBroadcast, .icomonConnected: return "Fitdays / iComon"
        case .xiaomi: return "Xiaomi Mi Scale"
        case .okok: return "OKOK / Chipsea"
        case .qnBroadcast, .qnConnected: return "Renpho / QN"
        case .scaleUp: return "Scale Up"
        case .lefuBroadcast: return "Sinocare / IFIT"
        case .etekcityBroadcast: return "Etekcity"
        case .eufyBroadcast: return "Eufy"
        case .yunmaiBroadcast: return "Yunmai"
        case .picoocBroadcast: return "PICOOC"
        }
    }

    /// True when the scale has to be connected to; false when it only broadcasts.
    var needsConnection: Bool {
        switch self {
        case .bluetoothStandard, .icomonConnected, .qnConnected: return true
        default: return false
        }
    }
}

/// What a scale puts in its Bluetooth advertisement, as CoreBluetooth hands it over.
nonisolated struct ScaleAdvertisement: Equatable, Sendable {
    var localName: String?
    /// Manufacturer data including its leading two-byte company identifier.
    var manufacturerData: Data?
    /// Service data keyed by the service's short UUID, uppercased ("181B").
    var serviceData: [String: Data] = [:]
    /// Advertised service UUIDs, uppercased short form where one exists ("FFB0").
    var serviceUUIDs: [String] = []
}

/// Decoders for the weight a scale sends. They only read; nothing here writes to
/// a scale. Every decoder rejects anything outside `plausibleKg`, so a frame that
/// merely looks like a known format cannot produce a nonsense weight.
///
/// The Bluetooth standard formats follow the Weight Scale and Body Composition
/// service specifications. The vendor byte layouts are the ones the openScale
/// project (github.com/oliexdev/openScale) and ESPHome's `xiaomi_miscale` component
/// document for these scales; this is an independent implementation of them.
nonisolated enum ScaleDecoder {
    /// A person standing on a bathroom scale. Lighter loads (a bag, a pet, an
    /// empty platform) and impossible values are ignored.
    static let plausibleKg: ClosedRange<Double> = 10...300

    static let poundsPerKilogram = 2.204_622_621_8
    private static let kilogramsPerStone = 6.350_293_18

    // MARK: - Advertisements (scales that broadcast)

    /// What an advertisement says once its format is recognised, before asking
    /// whether the weight is one a person could have.
    private struct Reading {
        let family: ScaleFamily
        let kg: Double
        let stable: Bool?
        /// True when the format identifies itself (a checksum, a signature, the
        /// scale's own name or service), so the scale is known for what it is even
        /// with nobody standing on it.
        var selfIdentifying = true
    }

    /// The weight in an advertisement, or nil when it carries none we can read.
    static func decode(advertisement adv: ScaleAdvertisement) -> ScaleFrame? {
        for reading in readings(in: adv) {
            if let frame = frame(reading.family, reading.kg, reading.stable) { return frame }
        }
        return nil
    }

    /// The family of a scale that is awake with nobody on it: its advertisement has
    /// the shape of a known format, whatever weight it carries. Only formats that
    /// identify themselves are told apart this way, so that a scale can be chosen
    /// without standing on it and other devices are not mistaken for one.
    static func recognise(advertisement adv: ScaleAdvertisement) -> ScaleFamily? {
        readings(in: adv).first { $0.selfIdentifying }?.family
    }

    /// Every format the advertisement fits, in the order they are tried.
    private static func readings(in adv: ScaleAdvertisement) -> [Reading] {
        // A kitchen scale weighs food, never the user (see `KitchenScaleDecoder`).
        guard !KitchenScaleDecoder.isKitchenScale(adv.localName) else { return [] }
        var found: [Reading] = []
        if let reading = xiaomi(adv) { found.append(reading) }
        guard let mfg = adv.manufacturerData.map({ [UInt8]($0) }), mfg.count >= 4 else { return found }
        let name = (adv.localName ?? "").trimmingCharacters(in: .whitespaces)
        let company = UInt16(mfg[0]) | UInt16(mfg[1]) << 8
        let body = Array(mfg[2...])   // manufacturer data after the company identifier
        let fits: [Reading?] = [
            qnBroadcast(company: company, body: body),
            etekcity(company: company, body: body, services: adv.serviceUUIDs),
            okok(company: company, body: body),
            yunmai(mfg),
            picooc(mfg, name: name),
            lefuBroadcast(company: company, body: body, name: name),
            eufy(company: company, body: body),
            icomonBroadcast(mfg, name: name, services: adv.serviceUUIDs),
            scaleUp(mfg, name: name),
        ]
        return found + fits.compactMap { $0 }
    }

    /// Xiaomi Mi Scale (service data 181D, 10 bytes) and Mi Body Composition Scale
    /// (service data 181B, 13 bytes).
    private static func xiaomi(_ adv: ScaleAdvertisement) -> Reading? {
        if let d = adv.serviceData["181D"].map({ [UInt8]($0) }), d.count == 10 {
            let control = d[0]
            // Bit 7: the weight was taken off. Still this scale, with nothing to read.
            return xiaomiReading(raw: control & 0x80 == 0 ? le16(d, 1) : 0, unitByte: control, stable: control & 0x20 != 0)
        }
        if let d = adv.serviceData["181B"].map({ [UInt8]($0) }), d.count == 13 {
            return xiaomiReading(raw: d[1] & 0x80 == 0 ? le16(d, 11) : 0, unitByte: d[0], stable: d[1] & 0x20 != 0)
        }
        return nil
    }

    private static func xiaomiReading(raw: Int, unitByte: UInt8, stable: Bool) -> Reading {
        let kg: Double
        if unitByte & 0x01 != 0 {
            kg = Double(raw) / 100 / poundsPerKilogram      // pounds
        } else if unitByte & 0x10 != 0 {
            kg = Double(raw) / 100 / 2                      // jin (half kilograms)
        } else {
            kg = Double(raw) / 200
        }
        return Reading(family: .xiaomi, kg: kg, stable: stable)
    }

    /// Renpho / QN / FITINDEX scales that only broadcast: company FFFF, header AA BB,
    /// status at 15, weight at 17 (little-endian, 0.01 kg).
    private static func qnBroadcast(company: UInt16, body: [UInt8]) -> Reading? {
        guard company == 0xFFFF, body.count >= 19, body[0] == 0xAA, body[1] == 0xBB else { return nil }
        let status = body[15]
        // One model family (FITINDEX FT-26R, marked by 51 0E 03 at 19) latches bit 0
        // instead of bit 5 when the display settles.
        let isFT26R = body.count >= 22 && body[19] == 0x51 && body[20] == 0x0E && body[21] == 0x03
        let stable = status & 0x20 != 0 || (isFT26R && status & 0x01 != 0)
        return Reading(family: .qnBroadcast, kg: Double(le16(body, 17)) / 100, stable: stable)
    }

    /// Etekcity Fit 8S: company 06D0 with service FFD0, 20 bytes, weight in grams at 10.
    private static func etekcity(company: UInt16, body: [UInt8], services: [String]) -> Reading? {
        guard company == 0x06D0, body.count == 20, services.contains("FFD0") else { return nil }
        let grams = Int(body[10]) | Int(body[11]) << 8 | Int(body[12]) << 16
        return Reading(family: .etekcityBroadcast, kg: Double(grams) / 1000, stable: body[15] == 0x01)
    }

    /// OKOK / Chipsea broadcast scales, four generations told apart by company identifier.
    /// The two older ones carry no checksum, so they are only known by their weight.
    private static func okok(company: UInt16, body: [UInt8]) -> Reading? {
        switch company {
        case 0x20CA:
            guard body.count == 19 else { return nil }
            guard body[0..<12].reduce(UInt8(0x20), ^) == body[12] else { return nil }
            let divider: Double = body[6] & 0x04 != 0 ? 100 : 10
            return Reading(family: .okok, kg: Double(be16(body, 8)) / divider, stable: body[6] & 0x01 != 0)
        case 0x11CA:
            guard body.count == 23 else { return nil }
            guard body[0..<16].reduce(UInt8(0xCA ^ 0x11), ^) == body[16] else { return nil }
            return Reading(family: .okok, kg: okokWeight(msb: body[3], lsb: body[4], attributes: body[9]), stable: nil)
        case 0xF0FF:
            guard body.count >= 4 else { return nil }
            return Reading(family: .okok, kg: Double(le16(body, 2)) / 10, stable: nil, selfIdentifying: false)
        default:
            // Any company identifier whose low byte is C0; the frame embeds the scale's address.
            guard company & 0xFF == 0xC0, body.count >= 13 else { return nil }
            return Reading(
                family: .okok,
                kg: okokWeight(msb: body[0], lsb: body[1], attributes: body[6]),
                stable: body[6] & 0x01 != 0,
                selfIdentifying: false
            )
        }
    }

    /// OKOK weight field: resolution in bits 1-2 and unit in bits 3-4 of `attributes`.
    private static func okokWeight(msb: UInt8, lsb: UInt8, attributes: UInt8) -> Double {
        let divider: Double
        switch (attributes >> 1) & 0x3 {
        case 1: divider = 1
        case 2: divider = 100
        default: divider = 10
        }
        let raw = Double(Int(msb) << 8 | Int(lsb))
        switch (attributes >> 3) & 0x3 {
        case 0: return raw / divider
        case 1: return raw / divider / 2                       // jin
        case 2: return raw / divider / poundsPerKilogram       // pounds
        default: return Double(msb) * kilogramsPerStone + Double(lsb) / divider / poundsPerKilogram   // stones:pounds
        }
    }

    /// Yunmai X: 16 bytes, signature at 6, state at 10, weight at 11 (big-endian, 0.01 kg).
    private static func yunmai(_ mfg: [UInt8]) -> Reading? {
        guard mfg.count == 16 else { return nil }
        let signature = Array(mfg[6...8])
        guard signature == [0x0B, 0x74, 0x17] || signature == [0x06, 0x52, 0x11] else { return nil }
        guard mfg[9...14].reduce(UInt8(0), ^) == mfg[15] else { return nil }
        return Reading(family: .yunmaiBroadcast, kg: Double(be16(mfg, 11)) / 100, stable: mfg[10] >= 0x02)
    }

    /// PICOOC Mini Lite ("PICOOC-L"): 16 bytes that sum to FF, weight at 8 in 0.05 kg.
    private static func picooc(_ mfg: [UInt8], name: String) -> Reading? {
        guard mfg.count == 16, name.uppercased().hasPrefix("PICOOC") else { return nil }
        guard mfg.reduce(0, { ($0 + Int($1)) & 0xFF }) == 0xFF else { return nil }
        return Reading(family: .picoocBroadcast, kg: Double(be16(mfg, 8)) / 20, stable: mfg[6] == 0x39)
    }

    /// Sinocare "Weight Scale" and the Lefu-made IFIT: checksum over 6..15, weight at 9.
    private static func lefuBroadcast(company: UInt16, body: [UInt8], name: String) -> Reading? {
        guard company == 0xFF64 || company == 0x0000, body.count > 16 else { return nil }
        let known = ["WEIGHT SCALE", "IFIT"]
        guard known.contains(name.uppercased()) else { return nil }
        guard body[6..<16].reduce(UInt8(0), ^) == body[16] else { return nil }
        return Reading(family: .lefuBroadcast, kg: Double(le16(body, 9)) / 100, stable: nil)
    }

    /// Eufy C20: company BC64, weight at 12 (little-endian, 0.01 kg) when flag bit 0 is set.
    /// Other Eufy devices share the company identifier, so it is only known by its weight.
    private static func eufy(company: UInt16, body: [UInt8]) -> Reading? {
        guard company == 0xBC64, body.count >= 14, body[10] & 0x01 != 0 else { return nil }
        return Reading(family: .eufyBroadcast, kg: Double(le16(body, 12)) / 100, stable: nil, selfIdentifying: false)
    }

    /// Fitdays / iComon "AAA" boards: six bytes after the echoed address, XORed with the
    /// company identifier's high byte. Bit 31 marks the locked value; the low 18 bits are
    /// grams. The scale sends the same frame with a weight of zero while it is awake with
    /// nobody on it, and a second kind (A6) for the body measurement that follows a weigh-in.
    private static func icomonBroadcast(_ mfg: [UInt8], name: String, services: [String]) -> Reading? {
        guard mfg.count >= 14 else { return nil }
        let key = mfg[1]
        let payload = mfg[8..<14].map { $0 ^ key }
        guard payload[0..<5].reduce(0, { $0 + Int($1) }) & 0x1F == Int(payload[5]) & 0x1F else { return nil }
        // A five-bit checksum alone is met by one frame in thirty-two from any device.
        // With a weight on it the user sees that weight and picks by it; with none,
        // the scale's own name or service has to say what it is.
        let named = name.uppercased().hasPrefix("AAA") || services.contains("FFB0")
        switch payload[4] {
        case 0xAD:
            let value = UInt32(payload[0]) << 24 | UInt32(payload[1]) << 16 | UInt32(payload[2]) << 8 | UInt32(payload[3])
            return Reading(family: .icomonBroadcast, kg: Double(value & 0x3FFFF) / 1000, stable: value >> 31 == 1, selfIdentifying: named)
        case 0xA6:
            return Reading(family: .icomonBroadcast, kg: 0, stable: false, selfIdentifying: named)
        default:
            return nil
        }
    }

    /// The body measurement a Fitdays / iComon "AAA" board broadcasts once the weight
    /// has locked: the resistance between the feet, in ohms. It is the second kind of
    /// frame (A6), with the resistance in its first two bytes. Nil for anything else,
    /// and for a value no body has (the scale sends zero when it could not measure,
    /// through socks for instance).
    static func impedance(advertisement adv: ScaleAdvertisement) -> Double? {
        bodyMeasurement(adv).flatMap { plausibleOhms.contains($0) ? $0 : nil }
    }

    /// True when the scale tried its body measurement and got none: nothing
    /// conducts through socks or shoes, and very dry skin can do the same.
    static func bodyMeasurementFailed(advertisement adv: ScaleAdvertisement) -> Bool {
        bodyMeasurement(adv).map { !plausibleOhms.contains($0) } ?? false
    }

    /// The resistance in a body-measurement frame, whatever it says; nil without such a frame.
    private static func bodyMeasurement(_ adv: ScaleAdvertisement) -> Double? {
        guard let mfg = adv.manufacturerData.map({ [UInt8]($0) }), mfg.count >= 14 else { return nil }
        let key = mfg[1]
        let payload = mfg[8..<14].map { $0 ^ key }
        guard payload[4] == 0xA6,
              payload[0..<5].reduce(0, { $0 + Int($1) }) & 0x1F == Int(payload[5]) & 0x1F else { return nil }
        return Double(Int(payload[0]) << 8 | Int(payload[1]))
    }

    /// Foot-to-foot resistance of a person. Outside this the scale did not get a reading.
    static let plausibleOhms: ClosedRange<Double> = 200...1500

    /// Scale Up ("da"): flag D0 while measuring, E0 once stable, weight big-endian in 0.01 kg.
    private static func scaleUp(_ mfg: [UInt8], name: String) -> Reading? {
        // The flag byte doubles as the low byte of a company identifier, so other
        // devices can start the same way; the scale's own name settles it.
        guard name.lowercased() == "da", mfg.count == 11, mfg[0] == 0xD0 || mfg[0] == 0xE0 else { return nil }
        return Reading(family: .scaleUp, kg: Double(be16(mfg, 1)) / 100, stable: mfg[0] == 0xE0)
    }

    // MARK: - Notifications (scales that are connected to)

    /// Characteristics worth subscribing to, by service. Short UUIDs, uppercased.
    static let notifyCharacteristics: [String: [String]] = [
        "181D": ["2A9D"],
        "181B": ["2A9C"],
        "FFB0": ["FFB2", "FFB3"],
        "FFE0": ["FFE1"],
        "FFF0": ["FFF1"],
    ]

    /// The family a connectable scale belongs to, judged by the services it advertises.
    static func connectedFamily(serviceUUIDs: [String], localName: String?) -> ScaleFamily? {
        if KitchenScaleDecoder.isKitchenScale(localName) { return nil }
        if serviceUUIDs.contains("181D") || serviceUUIDs.contains("181B") { return .bluetoothStandard }
        if serviceUUIDs.contains("FFB0") { return .icomonConnected }
        let name = (localName ?? "").lowercased()
        let qnNames = ["qn-scale", "renpho-scale", "seb-scale", "fit plus"]
        let hasQNService = serviceUUIDs.contains("FFE0") || serviceUUIDs.contains("FFF0")
        if hasQNService && (qnNames.contains { name.contains($0) } || serviceUUIDs.contains("AE00")) { return .qnConnected }
        return nil
    }

    /// Reads the notifications of one connection. It keeps the little state some
    /// formats spread over several frames, so use a fresh one per connection.
    struct Notifications {
        /// Renpho / QN boards announce in an opcode 12 frame whether their weights
        /// are in 0.01 kg (the default) or 0.1 kg; the weight frames do not say.
        private var qnDivisor: Double = 100

        /// The weight in one notification from `characteristic` (short UUID, uppercased).
        /// `timeZone` is the one a scale's time stamp is read in: the scale's clock
        /// has none of its own.
        mutating func decode(_ data: Data, characteristic: String, timeZone: TimeZone = .current) -> ScaleFrame? {
            let d = [UInt8](data)
            switch characteristic {
            case "2A9D": return ScaleDecoder.standardWeight(d, timeZone: timeZone)
            case "2A9C": return ScaleDecoder.standardBodyComposition(d, timeZone: timeZone)
            case "FFB2", "FFB3": return ScaleDecoder.icomonConnected(d)
            case "FFE1", "FFF1":
                if d.count > 10, d[0] == 0x12 { qnDivisor = d[10] == 0x01 ? 100 : 10 }
                return ScaleDecoder.qnConnected(d, divisor: qnDivisor)
            default: return nil
            }
        }
    }

    /// What the Bluetooth standard sends in place of a weight when a weigh-in failed.
    /// In pounds it would read as a plausible 297 kg.
    private static let measurementUnsuccessful = 0xFFFF

    /// Bluetooth Weight Measurement: flags, then the weight in 0.005 kg or 0.01 lb,
    /// then the scale's time stamp when flag bit 1 says there is one. The scale
    /// indicates it once the measurement is finished.
    fileprivate static func standardWeight(_ d: [UInt8], timeZone: TimeZone) -> ScaleFrame? {
        guard d.count >= 3, le16(d, 1) != measurementUnsuccessful else { return nil }
        let raw = Double(le16(d, 1))
        let kg = d[0] & 0x01 != 0 ? raw * 0.01 / poundsPerKilogram : raw * 0.005
        let stampedAt = d[0] & 0x02 != 0 ? dateTime(d, 3, timeZone: timeZone) : nil
        return frame(.bluetoothStandard, kg, true, stampedAt: stampedAt)
    }

    /// A Bluetooth Date Time: year (little-endian), month, day, hours, minutes,
    /// seconds, on the scale's own clock. Nil when the scale says it does not know
    /// the date (zeros), or sends one that cannot be a date.
    private static func dateTime(_ d: [UInt8], _ at: Int, timeZone: TimeZone) -> Date? {
        guard d.count >= at + 7 else { return nil }
        let year = le16(d, at)
        let month = Int(d[at + 2]), day = Int(d[at + 3])
        let hour = Int(d[at + 4]), minute = Int(d[at + 5]), second = Int(d[at + 6])
        guard (1582...9999).contains(year), (1...12).contains(month), (1...31).contains(day),
              hour < 24, minute < 60, second < 60 else { return nil }
        // The year is a Gregorian one whatever calendar the phone is set to.
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = timeZone
        // Calendar turns 31 February into 3 March instead of refusing it.
        guard let date = gregorian.date(from: DateComponents(year: year, month: month, day: day, hour: hour, minute: minute, second: second)),
              gregorian.component(.day, from: date) == day else { return nil }
        return date
    }

    /// Bluetooth Body Composition Measurement: the weight is optional and sits after
    /// the fields whose flag bits come before it.
    fileprivate static func standardBodyComposition(_ d: [UInt8], timeZone: TimeZone) -> ScaleFrame? {
        guard d.count >= 4 else { return nil }
        let flags = le16(d, 0)
        guard flags & (1 << 10) != 0 else { return nil }   // no weight in this packet
        var offset = 4                                      // flags + body fat percentage
        let stampedAt = flags & (1 << 1) != 0 ? dateTime(d, offset, timeZone: timeZone) : nil
        if flags & (1 << 1) != 0 { offset += 7 }            // time stamp
        if flags & (1 << 2) != 0 { offset += 1 }            // user id
        for bit in 3...9 where flags & (1 << bit) != 0 { offset += 2 }   // basal metabolism … impedance
        guard d.count >= offset + 2, le16(d, offset) != measurementUnsuccessful else { return nil }
        let raw = Double(le16(d, offset))
        let kg = flags & 0x01 != 0 ? raw * 0.01 / poundsPerKilogram : raw * 0.005
        return frame(.bluetoothStandard, kg, true, stampedAt: stampedAt)
    }

    /// Fitdays / iComon scales on service FFB0, which speak one of three framings.
    fileprivate static func icomonConnected(_ d: [UInt8]) -> ScaleFrame? {
        // 20 bytes "AC 27 …": type at 18, five-bit checksum at 19.
        if d.count == 20, d[0] == 0xAC, d[1] == 0x27 {
            guard d[2...18].reduce(0, { $0 + Int($1) }) & 0x1F == Int(d[19]) & 0x1F else { return nil }
            switch d[18] {
            case 0xD5: return frame(.icomonConnected, Double(be24(d, 3) & 0x3FFFF) / 1000, d[2] & 0x80 != 0)
            case 0xD6: return frame(.icomonConnected, Double(be24(d, 8) & 0x3FFFF) / 1000, true)
            default: return nil
            }
        }
        // 20 bytes "AC 02|03 FF …": a finished measurement, weight at 12 in 0.1 kg.
        if d.count == 20, d[0] == 0xAC, d[1] == 0x02 || d[1] == 0x03, d[2] == 0xFF {
            return frame(.icomonConnected, Double(be16(d, 12)) / 10, true)
        }
        // 8 bytes "AC 02 …": type at 6 (CE live, CA final), weight at 2 in 0.01 kg.
        if d.count == 8, d[0] == 0xAC, d[1] == 0x02 {
            guard d[2...6].reduce(0, { $0 + Int($1) }) & 0xFF == Int(d[7]) else { return nil }
            guard d[4] == 0, d[5] == 0, d[6] == 0xCE || d[6] == 0xCA else { return nil }
            return frame(.icomonConnected, Double(be16(d, 2)) / 100, d[6] == 0xCA)
        }
        // "[sequence][length][00][type] …": A2 is the live stream, A3 the final result.
        guard d.count >= 9, d[2] == 0x00 else { return nil }
        if d.count == 20 {
            guard d[3...18].reduce(0, { $0 + Int($1) }) & 0x1F == Int(d[19]) & 0x1F else { return nil }
        }
        switch d[3] {
        case 0xA2:
            guard [0x01, 0x02, 0x04].contains(d[4]) else { return nil }
            return frame(.icomonConnected, Double(be24(d, 6) & 0x07FFFF) / 1000, d[4] == 0x04)
        case 0xA3:
            return frame(.icomonConnected, Double(be24(d, 5) & 0x07FFFF) / 1000, true)
        default:
            return nil
        }
    }

    /// Renpho / QN scales on FFE0 or FFF0: opcode 10 carries the weight. Boards that
    /// count in 0.01 kg put the weight at 3 and a stable flag at 5. Boards that count
    /// in 0.1 kg put a state at 4 (2 = final) and the weight at 5.
    fileprivate static func qnConnected(_ d: [UInt8], divisor: Double) -> ScaleFrame? {
        guard d.count >= 10, d[0] == 0x10, !KitchenScaleDecoder.isArboleafFrame(d) else { return nil }
        let raw: Int
        let stable: Bool?
        if divisor == 10, d[4] <= 0x02 {
            guard d.count >= 11 else { return nil }
            raw = be16(d, 5)
            // State 1 means "settling" on some boards and "done" on others, so it is
            // left to the caller's own steadiness check.
            stable = d[4] == 0x02 ? true : (d[4] == 0x01 ? nil : false)
        } else {
            raw = be16(d, 3)
            stable = d[5] == 0x01
        }
        var kg = Double(raw) / divisor
        // A board that announced 0.1 kg and then counts in 0.01 kg reads ten times
        // too heavy, and no scale of this kind weighs 250 kg, so that reading is put
        // right. A board that counts in 0.01 kg is taken at its word.
        if divisor == 10, kg >= 250 { kg /= 10 }
        return frame(.qnConnected, kg, stable)
    }

    // MARK: - Helpers

    private static func frame(_ family: ScaleFamily, _ kg: Double, _ stable: Bool?, stampedAt: Date? = nil) -> ScaleFrame? {
        guard kg.isFinite, plausibleKg.contains(kg) else { return nil }
        return ScaleFrame(family: family, weightKg: (kg * 1000).rounded() / 1000, isStable: stable, stampedAt: stampedAt)
    }

    private static func le16(_ d: [UInt8], _ at: Int) -> Int { Int(d[at]) | Int(d[at + 1]) << 8 }
    private static func be16(_ d: [UInt8], _ at: Int) -> Int { Int(d[at]) << 8 | Int(d[at + 1]) }
    private static func be24(_ d: [UInt8], _ at: Int) -> Int { Int(d[at]) << 16 | Int(d[at + 1]) << 8 | Int(d[at + 2]) }
}
