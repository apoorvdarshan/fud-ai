import UIKit

/// Lets a food scan finish while another app is open. iOS gives about half a minute, which is
/// enough for most scans; a slower one stops there, and the app offers Retry when it is opened again.
@MainActor
enum BackgroundScan {
    static func keepRunning(_ scan: Task<Void, Never>?) {
        guard let scan, !mayUseModelOnThisPhone else { return }
        var time = UIBackgroundTaskIdentifier.invalid
        func end() {
            guard time != .invalid else { return }
            UIApplication.shared.endBackgroundTask(time)
            time = .invalid
        }
        time = UIApplication.shared.beginBackgroundTask(withName: "Food scan") { end() }
        Task {
            await scan.value
            end()
        }
    }

    /// Gemma runs on the graphics chip, which iOS takes away from an app that isn't on screen.
    private static var mayUseModelOnThisPhone: Bool {
        guard !AIModeSettings.isHosted else { return false }
        let backups = AIModelGroup.allCases.flatMap { AIProviderSettings.savedBackups($0).compactMap(\.knownProvider) }
        return ([AIProviderSettings.selectedProvider, AIProviderSettings.selectedTextProvider] + backups)
            .contains { $0.localGemmaVariant != nil }
    }
}
