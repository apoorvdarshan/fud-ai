import Foundation
import WidgetKit

@MainActor
extension VoiceMascotControl {
    /// Copies the selected mascot into the App Group and reloads the control when it
    /// changed. Runs when a mascot is picked and each time the app becomes active, which
    /// also covers a restored backup and the first launch after an update.
    static func sync(_ preferences: VoiceMascotPreferences? = nil,
                     defaults: UserDefaults? = sharedDefaults,
                     reload: @MainActor () -> Void = reloadControl) {
        guard let defaults else { return }
        let mascot = (preferences ?? .load()).selected.rawValue
        guard storedMascot(in: defaults) != mascot else { return }
        defaults.set(mascot, forKey: storageKey)
        reload()
    }

    static func reloadControl() {
        if #available(iOS 18.0, *) {
            ControlCenter.shared.reloadControls(ofKind: kind)
        }
    }
}