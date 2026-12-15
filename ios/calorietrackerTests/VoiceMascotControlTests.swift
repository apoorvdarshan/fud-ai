import Foundation
import Testing
import UIKit
@testable import calorietracker

@MainActor
struct VoiceMascotControlTests {
    @Test func everyMascotButTheOrbHasASymbolInTheWidgetExtension() throws {
        let mascots = Set(VoiceMascot.allCases.map(\.rawValue)).subtracting(["orb"])
        #expect(VoiceMascotControl.mascotsWithSymbols == mascots)
        // The control draws these from the asset catalog compiled into the widget extension,
        // which the app embeds, so check the built bundle rather than the source files.
        let appex = try #require(Bundle.main.builtInPlugInsURL?.appendingPathComponent("FudAIWidgetsExtension.appex"))
        let widgets = try #require(Bundle(url: appex), "the app embeds the widget extension")
        for mascot in mascots {
            let symbol = VoiceMascotControl.symbol(for: mascot)
            #expect(!symbol.isSystem)
            let image = UIImage(named: symbol.name, in: widgets, with: nil)
            #expect(image?.isSymbolImage == true, "\(symbol.name) is not a symbol in the widget extension")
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