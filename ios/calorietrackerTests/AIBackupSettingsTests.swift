import Foundation
import Testing
@testable import calorietracker

/// How the single backups of older versions become lists, and which setup answers text.
@MainActor
struct AIBackupSettingsTests {
    private typealias Settings = AIProviderSettings
    private let groq = AIBackup(provider: AIProvider.groq.rawValue, model: "qwen/qwen3.8-27b")

    private func withDefaults(_ values: [String: Any], _ body: (UserDefaults) throws -> Void) throws {
        let suite = "AIBackupSettingsTests-\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        values.forEach { defaults.set($0.value, forKey: $0.key) }
        try body(defaults)
    }

    private let photoBackupOn: [String: Any] = [
        "selectedAIProvider": AIProvider.gemini.rawValue, "selectedAIModel": "gemini-3.5-flash-lite",
        "aiFallbackEnabled": true, "selectedFallbackAIProvider": AIProvider.groq.rawValue,
        "selectedFallbackAIModel": "qwen/qwen3.8-27b", "fallbackBaseURLMigrationVersion": 1
    ]

    @Test func thePhotoBackupMovesOnceAndTextFollowsIt() throws {
        try withDefaults(photoBackupOn) { defaults in
            #expect(Settings.savedBackups(.photos, in: defaults) == [groq], "works before anything is saved")
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(defaults.string(forKey: "photoAIBackups") != nil)
            #expect(Settings.savedBackups(.photos, in: defaults) == [groq])
            #expect(Settings.textUsesPhotoModels(in: defaults))
            #expect(defaults.string(forKey: "textAIBackups") == nil)

            // A list the person emptied stays empty, whatever the old settings say.
            Settings.saveBackups([], for: .photos, in: defaults)
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(Settings.savedBackups(.photos, in: defaults).isEmpty)
        }
    }

    @Test func aBackupThatWasOffStaysOff() throws {
        try withDefaults(photoBackupOn.merging(["aiFallbackEnabled": false]) { $1 }) { defaults in
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(Settings.savedBackups(.photos, in: defaults).isEmpty)
        }
    }

    @Test func theServerMovesWithTheBackup() throws {
        let custom = AIProvider.customOpenAI.rawValue
        let old: [String: Any] = [
            "aiFallbackEnabled": true, "selectedFallbackAIProvider": custom, "selectedFallbackAIModel": "llama",
            "customBaseURL_" + custom: "http://main.local/v1"
        ]
        // An iCloud backup from before the two addresses were split only has the shared one.
        try withDefaults(old) { defaults in
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(Settings.savedBackups(.photos, in: defaults).map(\.server) == ["http://main.local/v1"])
        }
        try withDefaults(old.merging(["fallbackCustomBaseURL_" + custom: "http://backup.local/v1"]) { $1 }) { defaults in
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(Settings.savedBackups(.photos, in: defaults).map(\.server) == ["http://backup.local/v1"])
        }
    }

    /// Text used the photo primary but had a backup of its own: nothing may answer differently.
    @Test func aTextBackupOfItsOwnBecomesAnOwnSetup() throws {
        let old = photoBackupOn.merging([
            "textAIFallbackEnabled": true, "selectedTextFallbackAIProvider": AIProvider.deepseek.rawValue,
            "selectedTextFallbackAIModel": "deepseek-v4-pro"
        ]) { $1 }
        let deepseek = AIBackup(provider: AIProvider.deepseek.rawValue, model: "deepseek-v4-pro")
        try withDefaults(old) { defaults in
            #expect(!Settings.textUsesPhotoModels(in: defaults), "also right after restoring an old backup")
            #expect(Settings.savedBackups(.text, in: defaults) == [deepseek])
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(!Settings.textUsesPhotoModels(in: defaults))
            #expect(Settings.savedBackups(.text, in: defaults) == [deepseek])
            #expect(defaults.string(forKey: "selectedTextAIProvider") == AIProvider.gemini.rawValue)
            #expect(defaults.string(forKey: "selectedTextAIModel") == "gemini-3.5-flash-lite")
            #expect(Settings.savedBackups(.photos, in: defaults) == [groq])
        }
    }

    @Test func anOwnTextSetupStaysAsItWas() throws {
        let old = photoBackupOn.merging([
            "separateTextProviderEnabled": true, "selectedTextAIProvider": AIProvider.deepseek.rawValue,
            "selectedTextAIModel": "deepseek-v4-pro"
        ]) { $1 }
        try withDefaults(old) { defaults in
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(!Settings.textUsesPhotoModels(in: defaults))
            #expect(Settings.savedBackups(.text, in: defaults).isEmpty)
            #expect(defaults.string(forKey: "selectedTextAIModel") == "deepseek-v4-pro")
        }
    }

    @Test func anOwnSetupStartsAsACopyAndComesBack() throws {
        try withDefaults(photoBackupOn) { defaults in
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            Settings.setTextUsesPhotoModels(false, in: defaults)
            #expect(!Settings.textUsesPhotoModels(in: defaults))
            #expect(defaults.string(forKey: "selectedTextAIModel") == "gemini-3.5-flash-lite")
            #expect(Settings.savedBackups(.text, in: defaults) == [groq])

            Settings.saveBackups([], for: .text, in: defaults)
            defaults.set("gemini-3.8-flash", forKey: "selectedTextAIModel")
            Settings.setTextUsesPhotoModels(true, in: defaults)
            #expect(Settings.textUsesPhotoModels(in: defaults))
            Settings.setTextUsesPhotoModels(false, in: defaults)
            #expect(defaults.string(forKey: "selectedTextAIModel") == "gemini-3.8-flash", "the earlier choice comes back")
            #expect(Settings.savedBackups(.text, in: defaults).isEmpty)
        }
    }

    @Test func aProviderFromANewerVersionStaysInTheList() throws {
        try withDefaults([:]) { defaults in
            let future = AIBackup(provider: "Future AI", model: "x")
            Settings.saveBackups([future, groq], for: .photos, in: defaults)
            Settings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(Settings.savedBackups(.photos, in: defaults) == [future, groq])
            #expect(Settings.config(for: future, in: .photos) == nil)
        }
    }
}
