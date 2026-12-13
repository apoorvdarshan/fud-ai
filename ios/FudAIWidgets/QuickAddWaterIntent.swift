import AppIntents
import WidgetKit

struct QuickAddWaterIntent: AppIntent {
    static let title: LocalizedStringResource = "Add Water"
    static let openAppWhenRun = false

    @MainActor
    func perform() async throws -> some IntentResult {
        guard var snapshot = WidgetSnapshot.read(), snapshot.waterIsEnabled else { return .result() }

        let request = try WidgetWaterQuickAdd.enqueue()
        snapshot.waterCurrentMl = snapshot.waterCurrent + request.milliliters
        WidgetSnapshot.write(snapshot)
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}
