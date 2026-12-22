import AppIntents
import Foundation
import UniformTypeIdentifiers

struct ExportFoodDiaryIntent: AppIntent {
    static let title: LocalizedStringResource = "Export Food Diary"
    static let description = IntentDescription(
        LocalizedStringResource(
            "Create a JSON or CSV file of your food and water logs for the selected dates. Fud AI does not upload the file.",
            table: "DiaryShortcuts"
        ),
        categoryName: "Nutrition"
    )
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: "From")
    var startDate: Date

    @Parameter(title: "To")
    var endDate: Date

    /// JSON unless a shortcut picks CSV, so shortcuts saved before this parameter keep their output.
    @Parameter(title: LocalizedStringResource("Format", table: "DiaryShortcuts"), default: .json)
    var format: DiaryExportFormatOption

    static var parameterSummary: some ParameterSummary {
        Summary("Export food diary from \(\.$startDate) to \(\.$endDate) as \(\.$format)", table: "DiaryShortcuts")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<IntentFile> {
        let food = FoodStore(observesExternalChanges: false)
        let water = WaterStore()
        let weight = WeightStore(observesExternalChanges: false)
        if food.isPersistenceBlocked || water.isPersistenceBlocked || weight.isPersistenceBlocked {
            throw ExportDiaryError.unreadableData
        }
        // The same call the in-app export makes, so the CSV is the file the app writes.
        let exportFormat = format.exportFormat
        guard let export = DiaryExporter.build(
            from: startDate, to: endDate, format: exportFormat, foodStore: food,
            profile: UserProfile.load() ?? .default, waterEntries: water.entries, weightEntries: weight.entries
        ) else {
            throw ExportDiaryError.noData
        }
        return .result(value: IntentFile(
            data: export.data,
            filename: export.filename,
            type: DiaryShortcutLogic.contentType(for: exportFormat)
        ))
    }

    private enum ExportDiaryError: LocalizedError {
        case noData
        case unreadableData

        var errorDescription: String? {
            switch self {
            case .noData:
                return String(localized: "There are no food, water, or weight entries in the selected range.")
            case .unreadableData:
                return String(localized: "Some diary data could not be read. Open Fud AI to recover it before exporting.")
            }
        }
    }
}
