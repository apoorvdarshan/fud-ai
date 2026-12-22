import Foundation
import Testing

/// One value of a `shared/<topic>/examples.json`, the examples both apps' tests follow.
@dynamicMemberLookup
struct SharedExample {
    let value: Any?

    static func load(_ topic: String) throws -> SharedExample {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/\(topic)/examples.json")
        return SharedExample(value: try JSONSerialization.jsonObject(with: Data(contentsOf: url)))
    }

    /// A field every example has. A missing one fails the test, so a typo can't pass as nil.
    subscript(dynamicMember key: String) -> SharedExample {
        let object = value as? [String: Any]
        if object?[key] == nil { Issue.record("no \"\(key)\" in \(String(describing: value))") }
        return SharedExample(value: object?[key])
    }

    /// A field that may be left out.
    subscript(key: String) -> SharedExample { SharedExample(value: (value as? [String: Any])?[key]) }

    subscript(index: Int) -> SharedExample {
        let list = value as? [Any] ?? []
        guard list.indices.contains(index) else {
            Issue.record("no item \(index) in \(list)")
            return SharedExample(value: nil)
        }
        return SharedExample(value: list[index])
    }

    var isNull: Bool { value == nil || value is NSNull }
    var list: [SharedExample] { (value as? [Any] ?? []).map(SharedExample.init) }
    var fields: [String: SharedExample] { (value as? [String: Any] ?? [:]).mapValues(SharedExample.init) }
    /// A copy, as Swift compares text out of JSONSerialization differently: it finds "\n" in its "\r\n",
    /// but not in that of a saved diary.
    var string: String? { (value as? String).map { String(decoding: $0.utf8, as: UTF8.self) } }
    var strings: [String] { list.compactMap(\.string) }
    var int: Int? { (value as? NSNumber)?.intValue }
    var double: Double? { (value as? NSNumber)?.doubleValue }
    var bool: Bool? { (value as? NSNumber)?.boolValue }
}

/// "2026-08-05" and "2026-08-05T12:30" on the calendar's own clock.
extension Calendar {
    static func shared(zone: String = "UTC") -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: zone)!
        calendar.locale = Locale(identifier: "en_US_POSIX")
        return calendar
    }

    func sharedDate(_ text: String) -> Date {
        let numbers = text.split { "-T:".contains($0) }.map { Int($0)! }
        return date(from: DateComponents(
            year: numbers[0], month: numbers[1], day: numbers[2],
            hour: numbers.count > 3 ? numbers[3] : 0, minute: numbers.count > 4 ? numbers[4] : 0
        ))!
    }

    func sharedDay(_ date: Date) -> String {
        let parts = dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
    }
}

func isClose(_ a: Double?, _ b: Double?, within tolerance: Double = 1e-6) -> Bool {
    guard let a, let b else { return a == nil && b == nil }
    return abs(a - b) <= tolerance
}
