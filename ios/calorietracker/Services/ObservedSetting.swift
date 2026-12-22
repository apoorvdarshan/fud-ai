import SwiftUI

/// Reads a setting whose key has a dot in it, and updates the view when that setting changes.
/// SwiftUI cannot watch such a key by itself, so `@AppStorage` re-evaluates its view after
/// every write to any setting: each saved food, and most steps of a launch.
/// Write with `UserDefaults.standard.set`.
@propertyWrapper
struct ObservedSetting<Value> {
    private let key: String
    private let defaultValue: Value
    private let change: SettingChange

    init(wrappedValue: Value, _ key: String) {
        self.key = key
        defaultValue = wrappedValue
        change = .of(key)
    }

    var wrappedValue: Value {
        _ = change.value
        return UserDefaults.standard.object(forKey: key) as? Value ?? defaultValue
    }
}

/// Changes only when the stored value of its key does. One per key, kept while the app runs.
@Observable
private final class SettingChange {
    private static var all: [String: SettingChange] = [:]

    private(set) var value: NSObject?
    @ObservationIgnored private let key: String

    static func of(_ key: String) -> SettingChange {
        if let existing = all[key] { return existing }
        let change = SettingChange(key: key)
        all[key] = change
        return change
    }

    private init(key: String) {
        self.key = key
        value = UserDefaults.standard.object(forKey: key) as? NSObject
        NotificationCenter.default.addObserver(
            forName: UserDefaults.didChangeNotification, object: nil, queue: nil
        ) { [weak self] _ in
            // Posted on the thread that wrote. On the main thread the view updates with the write.
            if Thread.isMainThread {
                MainActor.assumeIsolated { self?.refresh() }
            } else {
                DispatchQueue.main.async { self?.refresh() }
            }
        }
    }

    private func refresh() {
        let current = UserDefaults.standard.object(forKey: key) as? NSObject
        if current != value { value = current }
    }
}
