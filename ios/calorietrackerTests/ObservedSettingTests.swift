import Foundation
import Synchronization
import SwiftUI
import Testing
@testable import calorietracker

/// Home, Workouts and the tab bar follow these settings, whoever writes them.
@MainActor
struct ObservedSettingTests {
    @Test func updatesForEveryWriterOfItsKeyAndForNothingElse() {
        let key = "observedSetting.test.\(UUID().uuidString)"
        let defaults = UserDefaults.standard
        defer {
            defaults.removeObject(forKey: key)
            defaults.removeObject(forKey: key + ".other")
        }
        @ObservedSetting(key) var mode = "log"

        func updates(_ write: () -> Void) -> Bool {
            let changed = Atomic(false)
            withObservationTracking { _ = mode } onChange: { changed.store(true, ordering: .relaxed) }
            write()
            return changed.load(ordering: .relaxed)
        }

        #expect(mode == "log")
        #expect(!updates { defaults.set("library", forKey: key + ".other") })
        #expect(updates { defaults.set("library", forKey: key) })
        #expect(mode == "library")
        #expect(!updates { defaults.set("library", forKey: key) })

        // Another view's @AppStorage, directly and through its binding.
        let storage = AppStorage(wrappedValue: "log", key)
        #expect(updates { storage.wrappedValue = "log" })
        #expect(mode == "log")
        #expect(updates { storage.projectedValue.wrappedValue = "library" })
        #expect(mode == "library")

        // A backup restore removes each key, then sets the saved value.
        #expect(updates { defaults.removeObject(forKey: key) })
        #expect(mode == "log")
        #expect(updates { defaults.set("library", forKey: key) })
        #expect(mode == "library")
    }

    @Test func updatesForAWriteFromAnotherThread() async {
        let key = "observedSetting.test.\(UUID().uuidString)"
        defer { UserDefaults.standard.removeObject(forKey: key) }
        @ObservedSetting(key) var data: Data? = nil
        #expect(data == nil)

        await withCheckedContinuation { continuation in
            withObservationTracking { _ = data } onChange: { continuation.resume() }
            Task.detached { UserDefaults.standard.set(Data([1, 2]), forKey: key) }
        }
        #expect(data == Data([1, 2]))
    }
}
