import AppIntents
import Foundation
import UIKit

// Shortcuts actions that read and change the diary (#818, #819). Export Food Diary is in
// ExportFoodDiaryIntent.swift; the rules these follow are in DiaryShortcutLogic and the
// store work is in DiaryShortcutService.

struct LogWaterIntent: AppIntent {
    static let title = LocalizedStringResource("Log Water", table: "DiaryShortcuts")
    static let description = IntentDescription(
        LocalizedStringResource(
            "Log water in Fud AI in milliliters or fluid ounces, and get today's total.",
            table: "DiaryShortcuts"
        ),
        categoryName: "Nutrition",
        resultValueName: LocalizedStringResource("Today's Water (ml)", table: "DiaryShortcuts")
    )
    static let openAppWhenRun = false
    // No authentication policy, like the Water widget's button: a glass of water can be
    // logged from a locked phone. Siri's answer there names only the amount; today's total
    // stays the action's value, which only shortcuts the owner built can read.

    @Parameter(
        title: LocalizedStringResource("Amount", table: "DiaryShortcuts"),
        description: LocalizedStringResource("How much water you drank.", table: "DiaryShortcuts"),
        requestValueDialog: IntentDialog(LocalizedStringResource("How much water?", table: "DiaryShortcuts"))
    )
    var amount: Double

    @Parameter(
        title: LocalizedStringResource("Unit", table: "DiaryShortcuts"),
        description: LocalizedStringResource(
            "Leave empty to use the water unit from Fud AI Settings.",
            table: "DiaryShortcuts"
        )
    )
    var unit: DiaryWaterUnitOption?

    static var parameterSummary: some ParameterSummary {
        Summary("Log \(\.$amount) \(\.$unit) of water", table: "DiaryShortcuts")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<Int> & ProvidesDialog {
        let logged = try await DiaryShortcutService.logWater(amount: amount, unit: unit?.waterUnit)
        let answer = DiaryShortcutLogic.waterLoggedText(
            milliliters: logged.entry.milliliters,
            totalMilliliters: logged.totalMilliliters,
            unit: logged.unit,
            // False while a phone with a passcode is locked.
            includesTotal: UIApplication.shared.isProtectedDataAvailable
        )
        return .result(value: logged.totalMilliliters, dialog: IntentDialog(answer))
    }
}

struct GetFoodDiaryIntent: AppIntent {
    static let title = LocalizedStringResource("Get Food Diary", table: "DiaryShortcuts")
    static let description = IntentDescription(
        LocalizedStringResource(
            "Get the food entries of a day, with a summary of their calories, protein, carbs and fat.",
            table: "DiaryShortcuts"
        ),
        categoryName: "Nutrition",
        resultValueName: LocalizedStringResource("Food Entries", table: "DiaryShortcuts")
    )
    static let openAppWhenRun = false
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(
        title: LocalizedStringResource("Date", table: "DiaryShortcuts"),
        description: LocalizedStringResource("The day to read. Leave empty for today.", table: "DiaryShortcuts"),
        kind: .date
    )
    var date: Date?

    static var parameterSummary: some ParameterSummary {
        Summary("Get food diary for \(\.$date)", table: "DiaryShortcuts")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<[FoodEntryEntity]> & ProvidesDialog {
        let day = try DiaryShortcutService.diaryDay(on: date ?? DiaryDay.today())
        return .result(value: day.entities, dialog: IntentDialog(day.summary))
    }
}

struct EditFoodEntryIntent: AppIntent {
    static let title = LocalizedStringResource("Edit Food Entry", table: "DiaryShortcuts")
    static let description = IntentDescription(
        LocalizedStringResource(
            "Change the name, calories, protein, carbs, fat or meal of a food entry. Only the values you fill in change.",
            table: "DiaryShortcuts"
        ),
        categoryName: "Nutrition",
        resultValueName: LocalizedStringResource("Food Entry", table: "DiaryShortcuts")
    )
    static let openAppWhenRun = false
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: LocalizedStringResource("Entry", table: "DiaryShortcuts"))
    var entry: FoodEntryEntity

    @Parameter(title: LocalizedStringResource("Name", table: "DiaryShortcuts"))
    var name: String?

    /// Kilocalories, like the entry's own calories, whatever energy unit the app shows.
    @Parameter(title: LocalizedStringResource("Calories (kcal)", table: "DiaryShortcuts"))
    var calories: Int?

    @Parameter(title: LocalizedStringResource("Protein (g)", table: "DiaryShortcuts"))
    var protein: Double?

    @Parameter(title: LocalizedStringResource("Carbs (g)", table: "DiaryShortcuts"))
    var carbs: Double?

    @Parameter(title: LocalizedStringResource("Fat (g)", table: "DiaryShortcuts"))
    var fat: Double?

    @Parameter(title: LocalizedStringResource("Meal", table: "DiaryShortcuts"))
    var meal: DiaryMealOption?

    static var parameterSummary: some ParameterSummary {
        Summary("Edit \(\.$entry)", table: "DiaryShortcuts") {
            \.$name
            \.$calories
            \.$protein
            \.$carbs
            \.$fat
            \.$meal
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<FoodEntryEntity> & ProvidesDialog {
        let edit = DiaryShortcutLogic.FoodEdit(
            name: name,
            calories: calories,
            protein: protein,
            carbs: carbs,
            fat: fat,
            mealType: meal?.mealType
        )
        let saved = try await DiaryShortcutService.updateFoodEntry(id: entry.id, edit: edit)
        return .result(
            value: DiaryShortcutLogic.entity(for: saved),
            dialog: IntentDialog(DiaryShortcutLogic.updatedText(for: saved))
        )
    }
}

struct DeleteFoodEntryIntent: AppIntent {
    static let title = LocalizedStringResource("Delete Food Entry", table: "DiaryShortcuts")
    static let description = IntentDescription(
        LocalizedStringResource(
            "Delete a food entry from your diary. Fud AI asks before it deletes anything.",
            table: "DiaryShortcuts"
        ),
        categoryName: "Nutrition"
    )
    static let openAppWhenRun = false
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @Parameter(title: LocalizedStringResource("Entry", table: "DiaryShortcuts"))
    var entry: FoodEntryEntity

    static var parameterSummary: some ParameterSummary {
        Summary("Delete \(\.$entry)", table: "DiaryShortcuts")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        // Asked about the entry as the diary has it now, not as the shortcut remembers it.
        let current = try DiaryShortcutService.foodEntry(id: entry.id)
        try await confirm(IntentDialog(DiaryShortcutLogic.deleteQuestion(for: current)), entry: current)
        // Only the row the question showed, if it is still at the same time.
        let deleted = try await DiaryShortcutService.deleteFoodEntry(current)
        return .result(dialog: IntentDialog(DiaryShortcutLogic.deletedText(for: deleted)))
    }

    /// Throws when the user says no, which ends the action before anything is deleted.
    private func confirm(_ question: IntentDialog, entry current: FoodEntry) async throws {
        if #available(iOS 18.0, *) {
            try await requestConfirmation(
                actionName: .custom(
                    acceptLabel: LocalizedStringResource("Delete", table: "DiaryShortcuts"),
                    acceptAlternatives: [],
                    denyLabel: LocalizedStringResource("Cancel", table: "DiaryShortcuts"),
                    denyAlternatives: [],
                    destructive: true
                ),
                dialog: question
            )
        } else {
            // iOS 17: the entry parameter asks the same question and answers yes or no.
            let confirmed = try await $entry.requestConfirmation(
                for: DiaryShortcutLogic.entity(for: current),
                dialog: question
            )
            guard confirmed else { throw CancellationError() }
        }
    }
}

/// Log Water in the Siri phrase help (+ → Describe Meal → Siri Phrases), in the words
/// Siri listens for in AppShortcuts.xcstrings.
enum DiaryShortcutPhrases {
    static let logWaterIcon = "drop.fill"

    static var logWaterTitle: String {
        String(localized: "Log Water", table: "DiaryShortcuts")
    }

    static var logWater: [String] {
        [
            String(localized: "Log water in Fud AI", table: "DiaryShortcuts"),
            String(localized: "Add water in Fud AI", table: "DiaryShortcuts"),
        ]
    }
}