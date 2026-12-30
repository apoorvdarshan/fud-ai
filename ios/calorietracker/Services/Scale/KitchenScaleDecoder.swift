import Foundation

/// One weight a kitchen scale sent, in grams whatever unit its display is set to.
nonisolated struct KitchenScaleReading: Equatable, Sendable {
    let grams: Double
    /// What the scale says about it: steady, still moving, or nil when the format doesn't say.
    let isStable: Bool?
}

/// The kitchen scales Fud AI can read. Each case is one brand's format.
nonisolated enum KitchenScaleModel: String, CaseIterable, Codable, Sendable {
    case renpho
    case etekcity
    case arboleaf
    case lefu
    case futula
    case accuweight
    case bookoo
    case felicita

    /// The scales as they are sold. Android shows the same list.
    var soldAs: String {
        switch self {
        case .renpho: "Renpho ES-SNG01"
        case .etekcity: "Etekcity ESN00, ENS-C551S, Luminary"
        case .arboleaf: "Arboleaf QN-KS"
        case .lefu: "Futula Kitchen Scale 3 (LEFU CK811)"
        case .futula: "Futula Kitchen Scale 5"
        case .accuweight: "AccuWeight CK780BLE"
        case .bookoo: "Bookoo Themis"
        case .felicita: "Felicita Arc"
        }
    }
}

/// Decoders for the weight a kitchen scale sends once it is connected to. They only read; nothing
/// is written to a scale. `shared/kitchen-scale-readings/README.md` has the byte layouts and
/// where they come from.
///
/// Kitchen and bathroom scales are kept apart by name: only a name listed here is a kitchen scale,
/// and `ScaleDecoder` ignores those.
nonisolated enum KitchenScaleDecoder {
    /// More than any of these scales can weigh, on either side of zero.
    static let plausibleGrams: ClosedRange<Double> = -15_000...15_000

    private static let gramsPerOunce = 28.349_523_125
    /// Etekcity's fluid ounces are imperial ones, and its milk is 3% heavier than water.
    private static let gramsPerFluidOunce = 28.413_062_5
    private static let milkDensity = 1.03

    /// Characteristics worth subscribing to, by service. Short UUIDs, uppercased.
    static let notifyCharacteristics: [String: [String]] = [
        "1A10": ["1A12"],
        "1910": ["2C12"],
        "FFF0": ["FFF1", "FFF4"],
        "FFE0": ["FFE1"],
        "0FFE": ["FF11"],
    ]

    /// The scale that goes by this Bluetooth name, or nil when it isn't one Fud AI can read.
    static func model(named name: String?) -> KitchenScaleModel? {
        let name = normalized(name)
        if name.hasPrefix("ES-SNG01") { return .renpho }
        if name.hasPrefix("ETEKCITY NUTRITION SCALE") { return .etekcity }
        if name.hasPrefix("QN-KS") { return .arboleaf }
        if name.hasPrefix("LFSMART SCALE") || name.hasPrefix("LEFU-CK811") { return .lefu }
        if name.hasPrefix("KITCHEN SCALE3") { return .futula }
        if name.hasPrefix("CK780BLE") { return .accuweight }
        if name.hasPrefix("BOOKOO_SC") { return .bookoo }
        if name.hasPrefix("FELICITA") { return .felicita }
        return nil
    }

    /// True for a coffee scale Fud AI knows by name but can't read, so a search can say so.
    static func isKnownButUnreadable(_ name: String?) -> Bool {
        let name = normalized(name)
        return ["DECENT SCALE", "HALF DECENT", "ACAIA", "TIMEMORE", "SKALE", "HIROIA", "CFS-9002", "LSJ-001", "SMARTCHEF", "VARIA"]
            .contains { name.hasPrefix($0) }
    }

    /// True for anything that weighs food or coffee, never a person.
    static func isKitchenScale(_ name: String?) -> Bool {
        model(named: name) != nil || isKnownButUnreadable(name)
    }

    private static func normalized(_ name: String?) -> String {
        (name ?? "").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
    }

    /// The weight in one notification, or nil when it carries none.
    static func decode(_ data: Data, from model: KitchenScaleModel) -> KitchenScaleReading? {
        let d = [UInt8](data)
        let reading = switch model {
        case .renpho: renpho(d)
        case .etekcity: etekcityESN00(d) ?? etekcityC551S(d) ?? etekcityLuminary(d)
        case .arboleaf: arboleaf(d)
        case .lefu: lefu(d)
        case .futula: futula(d)
        case .accuweight: accuweight(d)
        case .bookoo: bookoo(d)
        case .felicita: felicita(d)
        }
        guard let reading, plausibleGrams.contains(reading.grams) else { return nil }
        return KitchenScaleReading(grams: tenths(reading.grams), isStable: reading.isStable)
    }

    /// Rounded to a tenth of a gram. Adding zero keeps a minus sign off a plain 0.
    static func tenths(_ grams: Double) -> Double { (grams * 10).rounded() / 10 + 0 }

    /// `55 AA`, command (10 steady, 14 moving), length, whole grams as a signed 32-bit number, sum.
    private static func renpho(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 10, d[0] == 0x55, d[1] == 0xAA, d[2] == 0x10 || d[2] == 0x14,
              d[3] == 0, d[4] == 4, sum(d[0..<9]) == d[9] else { return nil }
        let raw = d[5...8].reduce(UInt32(0)) { $0 << 8 | UInt32($1) }
        return KitchenScaleReading(grams: Double(Int32(bitPattern: raw)), isStable: d[2] == 0x10)
    }

    /// `FE EF C0 A2 D0 05`, sign, weight, unit, steady, and a sum that starts at `D0`.
    private static func etekcityESN00(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 12, d.starts(with: [0xFE, 0xEF, 0xC0, 0xA2, 0xD0, 0x05]), sum(d[4..<11]) == d[11] else { return nil }
        let raw = Double(be16(d, 7))
        let grams: Double
        switch d[9] {
        case 0, 2: grams = raw / 10
        case 1, 6: grams = raw / 100 * gramsPerOunce
        case 3: grams = raw / 100 * gramsPerFluidOunce
        case 4: grams = raw / 10 * milkDensity
        case 5: grams = raw / 100 * gramsPerFluidOunce * milkDensity
        default: return nil
        }
        return KitchenScaleReading(grams: d[6] == 1 ? -grams : grams, isStable: d[10] == 1)
    }

    /// 16 bytes `A5 02 …`, which all add up to FF.
    private static func etekcityC551S(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 16, d[0] == 0xA5, d[1] == 0x02, Array(d[6...9]) == [0x01, 0x83, 0xA1, 0x00], sum(d[...]) == 0xFF else { return nil }
        return etekcity(raw: le16(d, 11), sign: d[10], unit: d[13], medium: d[14], stable: d[15])
    }

    /// 17 bytes `A5 22 …`, which all add up to FF.
    private static func etekcityLuminary(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 17, d[0] == 0xA5, d[1] == 0x22, Array(d[6...9]) == [0x01, 0x87, 0xA1, 0x00], d[13] == 0, sum(d[...]) == 0xFF else { return nil }
        return etekcity(raw: le16(d, 11), sign: d[10], unit: d[14], medium: d[15], stable: d[16])
    }

    private static func etekcity(raw: Int, sign: UInt8, unit: UInt8, medium: UInt8, stable: UInt8) -> KitchenScaleReading? {
        var grams: Double
        switch unit {
        case 0, 1: grams = Double(raw) / 100 * gramsPerOunce
        case 2, 3: grams = Double(raw) / 10
        case 4: grams = Double(raw) / 100 * gramsPerFluidOunce
        default: return nil
        }
        if unit >= 3, medium == 2 { grams *= milkDensity }
        return KitchenScaleReading(grams: sign == 1 ? -grams : grams, isStable: stable == 1)
    }

    /// 18 bytes `10 12 …`: steady at 8, tenths of a gram at 9, sum.
    private static func arboleaf(_ d: [UInt8]) -> KitchenScaleReading? {
        guard isArboleafFrame(d) else { return nil }
        let raw = be16(d, 9)
        // How it writes a weight below zero isn't known, and it can't weigh more than 5 kg.
        guard raw <= 55_000 else { return nil }
        return KitchenScaleReading(grams: Double(raw) / 10, isStable: d[8] & 0x08 != 0)
    }

    /// Also asked by the bathroom decoder: Renpho bathroom scales start their frames with `10` too.
    static func isArboleafFrame(_ d: [UInt8]) -> Bool {
        d.count == 18 && d[0] == 0x10 && d[1] == 0x12 && sum(d[0..<17]) == d[17]
    }

    /// Tenths of a gram at 3 (low byte first), and a sign at 5.
    private static func lefu(_ d: [UInt8]) -> KitchenScaleReading? {
        guard (9...20).contains(d.count) else { return nil }
        let grams = Double(le16(d, 3)) / 10
        return KitchenScaleReading(grams: (1...127).contains(d[5]) ? -grams : grams, isStable: nil)
    }

    /// 11 bytes `CA 00 …`: whole grams at 3 (low byte first), moving at 9, XOR.
    private static func futula(_ d: [UInt8]) -> KitchenScaleReading? {
        // Byte 2 is set on some moving frames. What it means isn't known, so those are left out.
        guard d.count == 11, d[0] == 0xCA, d[2] == 0, xor(d[0..<10]) == d[10] else { return nil }
        return KitchenScaleReading(grams: Double(le16(d, 3)), isStable: d[9] == 0)
    }

    /// 16 bytes `CA 00 00 01`, whole grams, zeros. Sent only once the display is at rest.
    private static func accuweight(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 16, d.starts(with: [0xCA, 0x00, 0x00, 0x01]), d[6...].allSatisfy({ $0 == 0 }) else { return nil }
        return KitchenScaleReading(grams: Double(be16(d, 4)), isStable: true)
    }

    /// 20 bytes `03 0B …`: "-" at 6 below zero, hundredths of a gram at 7, XOR.
    private static func bookoo(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count == 20, d[0] == 0x03, d[1] == 0x0B, xor(d[0..<19]) == d[19] else { return nil }
        let grams = Double(Int(d[7]) << 16 | be16(d, 8)) / 100
        return KitchenScaleReading(grams: d[6] == 0x2D ? -grams : grams, isStable: nil)
    }

    /// `01 02`, then text: a sign, hundredths of a gram in six digits, " g".
    private static func felicita(_ d: [UInt8]) -> KitchenScaleReading? {
        guard d.count >= 11, d[0] == 0x01, d[1] == 0x02, d[2] == 0x2B || d[2] == 0x2D,
              d[3...8].allSatisfy({ (0x30...0x39).contains($0) }), d[9] == 0x20, d[10] == 0x67 else { return nil }
        let grams = Double(d[3...8].reduce(0) { $0 * 10 + Int($1 - 0x30) }) / 100
        return KitchenScaleReading(grams: d[2] == 0x2D ? -grams : grams, isStable: nil)
    }

    private static func sum(_ bytes: ArraySlice<UInt8>) -> UInt8 { bytes.reduce(0, &+) }
    private static func xor(_ bytes: ArraySlice<UInt8>) -> UInt8 { bytes.reduce(0, ^) }
    private static func le16(_ d: [UInt8], _ at: Int) -> Int { Int(d[at]) | Int(d[at + 1]) << 8 }
    private static func be16(_ d: [UInt8], _ at: Int) -> Int { Int(d[at]) << 8 | Int(d[at + 1]) }
}

/// What is on the scale right now: the last weight, less what Tare took off in the app.
nonisolated struct KitchenScaleWeight: Equatable, Sendable {
    /// A weight that has kept within `steadyGrams` for this long is steady, whatever the scale says.
    static let steadySeconds: TimeInterval = 1.5
    static let steadyGrams = 0.5

    private(set) var scaleGrams: Double?
    private var tareGrams = 0.0
    private var saysStable = false
    /// The weight the current stretch of stillness began with, and when.
    private var still: (grams: Double, since: Date)?

    static func == (a: Self, b: Self) -> Bool {
        a.scaleGrams == b.scaleGrams && a.tareGrams == b.tareGrams && a.saysStable == b.saysStable
            && a.still?.grams == b.still?.grams && a.still?.since == b.still?.since
    }

    /// Nil until the scale has sent a weight. Below zero when something was taken off after Tare.
    var grams: Double? {
        scaleGrams.map { KitchenScaleDecoder.tenths($0 - tareGrams) }
    }

    mutating func take(_ reading: KitchenScaleReading, at now: Date) {
        scaleGrams = reading.grams
        saysStable = reading.isStable == true
        if still.map({ abs($0.grams - reading.grams) > Self.steadyGrams + 0.001 }) ?? true {
            still = (reading.grams, now)
        }
    }

    /// Counts from here. The scale's own display is left alone.
    mutating func tare() {
        tareGrams = scaleGrams ?? 0
    }

    func isSettled(at now: Date) -> Bool {
        guard let still else { return false }
        return saysStable || now.timeIntervalSince(still.since) >= Self.steadySeconds
    }
}
