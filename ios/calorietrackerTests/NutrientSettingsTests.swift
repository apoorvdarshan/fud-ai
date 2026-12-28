import Foundation
import SwiftUI
import Testing
@testable import calorietracker

/// The nutrients of the Nutrients widget and the color of each nutrient.
@MainActor
struct NutrientSettingsTests {
    @Test func theWidgetKeepsUpToEightInOrder() {
        #expect(HomeTopNutrient.widgetStorageKey == "widgetNutrients")
        let defaults = "protein,carbs,fat,fiber,sugar,saturatedFat,sodium,cholesterol"
        #expect(HomeTopNutrient.widgetSelection(from: "").map(\.rawValue).joined(separator: ",") == defaults)
        #expect(HomeTopNutrient.widgetSelection(from: "unknown") == HomeTopNutrient.defaultWidgetSelection)
        #expect(HomeTopNutrient.widgetSelection(from: "sodium,unknown,protein,sodium") == [.sodium, .protein])

        let ten = Array(HomeTopNutrient.allCases.reversed().prefix(10))
        let stored = HomeTopNutrient.storageValue(for: ten, limit: HomeTopNutrient.widgetLimit)
        #expect(HomeTopNutrient.widgetSelection(from: stored) == Array(ten.prefix(8)))
        #expect(HomeTopNutrient.widgetSelection(from: ten.map(\.rawValue).joined(separator: ",")).count == 8)
        // The cards on Home stay at four.
        #expect(HomeTopNutrient.selection(from: stored) == Array(ten.prefix(4)))
        #expect(HomeTopNutrient.storageValue(for: ten).split(separator: ",").count == 4)
    }

    @Test func colorsIgnoreWhatThisVersionDoesNotKnow() {
        #expect(NutrientColors.storageKey == "nutrientColors")
        let colors = NutrientColors(storageValue: "sodium:mint,unknown:blue,carbs:ocean,fat,:,,protein:blue")
        #expect(colors[.protein] == .blue)
        #expect(colors[.sodium] == .mint)
        #expect(colors[.carbs] == nil && colors[.fat] == nil)
        #expect(colors.count == 2)
        #expect(colors.storageValue == "protein:blue,sodium:mint")

        var changed = colors
        changed[.protein] = nil
        changed[.sodium] = nil
        #expect(changed.count == 0 && changed.storageValue.isEmpty)
        #expect(NutrientColors() == NutrientColors(storageValue: ""))
    }

    @Test func aNutrientWithoutAColorHasTheThemeColor() {
        let before = NutrientPalette.shared.colors
        defer { NutrientPalette.shared.colors = before }
        NutrientPalette.shared.colors = NutrientColors(storageValue: "protein:mint")
        #expect(AppColors.nutrient(.protein) == AppThemeColor.mint.color)
        #expect(AppColors.nutrient(.carbs) == AppColors.calorie)
        #expect(AppColors.nutrient(nil) == AppColors.calorie)
    }

    @Test func bothSettingsAreInTheBackup() {
        #expect(CloudBackupPolicy.include(HomeTopNutrient.widgetStorageKey))
        #expect(CloudBackupPolicy.include(NutrientColors.storageKey))
    }

    @Test func snapshotsWithAndWithoutTheNewFieldsWork() throws {
        var snapshot = WidgetSnapshot.placeholder
        let plain = try JSONEncoder().encode(snapshot)
        let json = try #require(JSONSerialization.jsonObject(with: plain) as? [String: Any])
        #expect(json["widgetNutrients"] == nil && json["macroColorHexes"] == nil, "nothing new unless it is chosen")
        let old = try #require(WidgetSnapshot.decodePayload(plain))
        #expect(old.displayedWidgetNutrients.map(\.id) == ["protein", "carbs", "fat"])

        snapshot.macroColorHexes = ["protein": 0x00C7BE]
        snapshot.widgetNutrients = (1...9).map {
            WidgetNutrientValue(
                id: "n\($0)", label: "N", shortLabel: "N", unit: "g", iconName: "leaf", value: 5, goal: 10,
                colorStartHex: 0x00C7BE, colorEndHex: 0x112233
            )
        }
        let decoded = try #require(snapshot.payloadData.flatMap(WidgetSnapshot.decodePayload))
        #expect(decoded == snapshot)
        #expect(decoded.displayedWidgetNutrients.map(\.id) == (1...8).map { "n\($0)" })

        let tomorrow = decoded.emptyForToday()
        #expect(tomorrow.macroColorHexes == snapshot.macroColorHexes)
        #expect(tomorrow.displayedWidgetNutrients.allSatisfy { $0.value == 0 && $0.goal == 10 && $0.colorStartHex == 0x00C7BE })
    }

    @Test func everyTextIsTranslated() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/NutrientSettings.xcstrings")
        #expect(strings.count == 9)
        for language in LocalizationCatalogTests.appLanguages {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            for key in strings.keys {
                let text = bundle.localizedString(forKey: key, value: "missing", table: NutrientColors.table)
                #expect(text != "missing" && text.contains("%lld") == key.contains("%lld"), "\(language): \(key)")
            }
        }
    }
}
