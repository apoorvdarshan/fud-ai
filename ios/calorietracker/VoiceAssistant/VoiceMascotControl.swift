import Foundation

/// What the Talk to Fud AI control (Control Center, the Lock Screen, the Action button)
/// shows: the voice mascot picked in Settings → Voice Assistant. The control runs in the
/// widget extension, so the app copies the choice into the App Group. Controls draw only
/// symbol images, so each mascot has a one-colour custom symbol in
/// FudAIWidgets/ControlSymbols.xcassets, traced from its artwork by
/// scripts/voice_mascot_glyphs.py. The Classic Orb keeps a system symbol.
/// Compiled into the app and the widget extension.
nonisolated enum VoiceMascotControl {
    struct Symbol: Equatable, Sendable {
        let name: String
        let isSystem: Bool
    }

    static let kind = "com.apoorvdarshan.calorietracker.voiceAssistant"
    static let storageKey = "voiceAssistant.controlMascot"
    /// The app's default mascot, shown until the app has copied a choice.
    static let defaultMascot = "brulee"
    static let orbSymbol = "waveform.circle.fill"
    /// Every mascot except the orb. Each needs a ControlMascot<Name>.symbolset.
    static let mascotsWithSymbols: Set<String> = [
        "brulee", "alien", "star", "croissantCat", "bomboloni", "cherry", "teddy", "jam",
    ]

    static func symbol(for mascot: String?) -> Symbol {
        let mascot = mascot ?? defaultMascot
        if mascot == "orb" { return Symbol(name: orbSymbol, isSystem: true) }
        let known = mascotsWithSymbols.contains(mascot) ? mascot : defaultMascot
        return Symbol(name: "ControlMascot" + known.prefix(1).uppercased() + known.dropFirst(), isSystem: false)
    }

    /// The App Group both targets name in their Info.plist, as TalkToFudAIIntent uses.
    static var sharedDefaults: UserDefaults? {
        guard let groupID = Bundle.main.object(forInfoDictionaryKey: "AppGroupIdentifier") as? String,
              !groupID.isEmpty, !groupID.contains("$(") else { return nil }
        return UserDefaults(suiteName: groupID)
    }

    static func storedMascot(in defaults: UserDefaults? = sharedDefaults) -> String? {
        defaults?.string(forKey: storageKey)
    }
}