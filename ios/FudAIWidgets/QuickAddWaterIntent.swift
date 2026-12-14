import AppIntents
import WidgetKit

/// The + button on the small Water widget. It queues one glass for the app to save.
struct QuickAddWaterIntent: AppIntent {
    static let title: LocalizedStringResource = "Add Water"
    static let openAppWhenRun = false
    // Only the widget's button runs this. Queued water is saved when the app next opens,
    // which would be a confusing action to offer in Shortcuts or Siri.
    static let isDiscoverable = false

    @MainActor
    func perform() async throws -> some IntentResult {
        guard let snapshot = WidgetSnapshot.read(), snapshot.waterIsEnabled else { return .result() }
        try WidgetWaterQuickAdd.enqueue()
        // The widgets add queued taps to the saved total when they read the snapshot.
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}
