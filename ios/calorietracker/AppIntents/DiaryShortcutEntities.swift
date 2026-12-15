import AppIntents
import Foundation

// The values the diary Shortcuts actions take and return (#818, #819). Their titles live
// in the DiaryShortcuts string table.

/// The file format Export Food Diary writes.
enum DiaryExportFormatOption: String, AppEnum {
    case json
    case csv

    static let typeDisplayRepresentation = TypeDisplayRepresentation(
        name: LocalizedStringResource("Export Format", table: "DiaryShortcuts")
    )

    static let caseDisplayRepresentations: [DiaryExportFormatOption: DisplayRepresentation] = [
        .json: DisplayRepresentation(title: LocalizedStringResource("JSON", table: "DiaryShortcuts")),
        .csv: DisplayRepresentation(title: LocalizedStringResource("CSV", table: "DiaryShortcuts")),
    ]

    /// The in-app exporter's format, so the action writes the same file the app does.
    var exportFormat: DiaryExportFormat {
        switch self {
        case .json: .json
        case .csv: .csv
        }
    }
}

/// The unit of a Log Water amount.
enum DiaryWaterUnitOption: String, AppEnum {
    case milliliters
    case fluidOunces

    static let typeDisplayRepresentation = TypeDisplayRepresentation(
        name: LocalizedStringResource("Water Unit", table: "DiaryShortcuts")
    )

    static let caseDisplayRepresentations: [DiaryWaterUnitOption: DisplayRepresentation] = [
        .milliliters: DisplayRepresentation(title: LocalizedStringResource("Milliliters", table: "DiaryShortcuts")),
        .fluidOunces: DisplayRepresentation(title: LocalizedStringResource("Fluid Ounces", table: "DiaryShortcuts")),
    ]

    var waterUnit: WaterUnit {
        switch self {
        case .milliliters: .milliliters
        case .fluidOunces: .fluidOunces
        }
    }
}

/// The meal a food entry belongs to.
enum DiaryMealOption: String, AppEnum {
    case breakfast
    case lunch
    case dinner
    case snack
    case other

    static let typeDisplayRepresentation = TypeDisplayRepresentation(
        name: LocalizedStringResource("Meal", table: "DiaryShortcuts")
    )

    static let caseDisplayRepresentations: [DiaryMealOption: DisplayRepresentation] = [
        .breakfast: DisplayRepresentation(title: LocalizedStringResource("Breakfast", table: "DiaryShortcuts")),
        .lunch: DisplayRepresentation(title: LocalizedStringResource("Lunch", table: "DiaryShortcuts")),
        .dinner: DisplayRepresentation(title: LocalizedStringResource("Dinner", table: "DiaryShortcuts")),
        .snack: DisplayRepresentation(title: LocalizedStringResource("Snack", table: "DiaryShortcuts")),
        .other: DisplayRepresentation(title: LocalizedStringResource("Other", table: "DiaryShortcuts")),
    ]

    init(_ mealType: MealType) {
        switch mealType {
        case .breakfast: self = .breakfast
        case .lunch: self = .lunch
        case .dinner: self = .dinner
        case .snack: self = .snack
        case .other: self = .other
        }
    }

    var mealType: MealType {
        switch self {
        case .breakfast: .breakfast
        case .lunch: .lunch
        case .dinner: .dinner
        case .snack: .snack
        case .other: .other
        }
    }
}

/// One food entry of the diary, as Shortcuts and Siri see it. A snapshot: the diary is
/// read again whenever an action needs the entry.
struct FoodEntryEntity: AppEntity {
    static let typeDisplayRepresentation = TypeDisplayRepresentation(
        name: LocalizedStringResource("Food Entry", table: "DiaryShortcuts")
    )

    static let defaultQuery = FoodEntryQuery()

    /// A diary entry is personal, like the diary export: reading one needs the device
    /// unlocked. The system asks an entity for this from iOS 27.3; earlier versions rely
    /// on the policy of the actions.
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    let id: UUID

    @Property(title: LocalizedStringResource("Name", table: "DiaryShortcuts"))
    var name: String

    /// Kilocalories, the unit the diary stores, whatever energy unit the app shows.
    @Property(title: LocalizedStringResource("Calories (kcal)", table: "DiaryShortcuts"))
    var calories: Int

    @Property(title: LocalizedStringResource("Protein (g)", table: "DiaryShortcuts"))
    var protein: Double

    @Property(title: LocalizedStringResource("Carbs (g)", table: "DiaryShortcuts"))
    var carbs: Double

    @Property(title: LocalizedStringResource("Fat (g)", table: "DiaryShortcuts"))
    var fat: Double

    @Property(title: LocalizedStringResource("Meal", table: "DiaryShortcuts"))
    var meal: DiaryMealOption

    @Property(title: LocalizedStringResource("Time", table: "DiaryShortcuts"))
    var time: Date

    /// The name a picker shows, and the line under it (meal, time and energy).
    let title: String
    let detail: String

    init(
        id: UUID,
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        meal: DiaryMealOption,
        time: Date,
        title: String,
        detail: String
    ) {
        self.id = id
        self.title = title
        self.detail = detail
        self.name = name
        self.calories = calories
        self.protein = protein
        self.carbs = carbs
        self.fat = fat
        self.meal = meal
        self.time = time
    }

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(
            title: LocalizedStringResource("\(title)", table: "DiaryShortcuts"),
            subtitle: LocalizedStringResource("\(detail)", table: "DiaryShortcuts")
        )
    }
}

/// Finds diary entries for an entry parameter: by id, the recent ones a picker opens
/// with, and by name.
struct FoodEntryQuery: EntityStringQuery {
    @MainActor
    func entities(for identifiers: [UUID]) async throws -> [FoodEntryEntity] {
        try DiaryShortcutService.entities(for: identifiers)
    }

    @MainActor
    func suggestedEntities() async throws -> [FoodEntryEntity] {
        try DiaryShortcutService.suggestedEntities()
    }

    @MainActor
    func entities(matching string: String) async throws -> [FoodEntryEntity] {
        try DiaryShortcutService.entities(matching: string)
    }
}