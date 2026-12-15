import Foundation
import Testing
@testable import calorietracker

@MainActor
struct VoiceMascotControlTests {
    @Test func everyMascotButTheOrbHasASymbolInTheWidgetExtension() {
        let mascots = Set(VoiceMascot.allCases.map(\.rawValue)).subtracting(["orb"])
        #expect(VoiceMascotControl.mascotsWithSymbols == mascots)
        let catalog = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("FudAIWidgets/ControlSymbols.xcassets")
        for mascot in mascots {
            let symbol = VoiceMascotControl.symbol(for: mascot)
            #expect(!symbol.isSystem)
            let file = catalog.appendingPathComponent("\(symbol.name).symbolset/\(symbol.name).svg")
            #expect(FileManager.default.fileExists(atPath: file.path), "missing \(file.path)")
        }
    }

    @Test func theOrbKeepsTheWaveformAndAnythingUnknownShowsBrulee() {
        #expect(VoiceMascotControl.symbol(for: "orb") == .init(name: "waveform.circle.fill", isSystem: true))
        #expect(VoiceMascotControl.symbol(for: nil) == .init(name: "ControlMascotBrulee", isSystem: false))
        #expect(VoiceMascotControl.symbol(for: "dragon").name == "ControlMascotBrulee")
        #expect(VoiceMascotControl.symbol(for: "croissantCat").name == "ControlMascotCroissantCat")
        #expect(VoiceMascotControl.symbol(for: "teddy").name == "ControlMascotTeddy")
    }

    @Test func syncCopiesTheChoiceAndReloadsTheControlOnlyWhenItChanges() throws {
        let suite = "VoiceMascotControlTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        var reloads = 0
        var preferences = VoiceMascotPreferences()

        VoiceMascotControl.sync(preferences, defaults: defaults) { reloads += 1 }
        #expect(VoiceMascotControl.storedMascot(in: defaults) == "brulee")
        #expect(reloads == 1)

        VoiceMascotControl.sync(preferences, defaults: defaults) { reloads += 1 }
        #expect(reloads == 1)

        preferences.selected = .teddy
        VoiceMascotControl.sync(preferences, defaults: defaults) { reloads += 1 }
        #expect(VoiceMascotControl.storedMascot(in: defaults) == "teddy")
        #expect(reloads == 2)

        preferences.selected = .orb
        VoiceMascotControl.sync(preferences, defaults: defaults) { reloads += 1 }
        #expect(VoiceMascotControl.symbol(for: VoiceMascotControl.storedMascot(in: defaults)).isSystem)
        #expect(reloads == 3)
    }
}