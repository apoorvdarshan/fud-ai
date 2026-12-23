import Foundation
import Testing
@testable import calorietracker

/// shared/diary-files/examples.json, for the rules in its README.
@MainActor
struct DiaryFileParityTests {
    /// Exports use the device's zone; the files hold its wall-clock times, the same anywhere.
    private let calendar = Calendar.shared(zone: TimeZone.current.identifier)

    @Test func exportsMatchSharedExamples() throws {
        let shared = try SharedExample.load("diary-files")
        let foods = shared.foods.list.map(food)
        let water = shared.water.list.map(water)
        #expect(try exported(shared, foods, water, .json) == NSDictionary(dictionary: shared.exports.ios.value as! [String: Any]))
        let csv = try text(shared, foods, water, .csv)
        for row in shared.csvRows.strings { #expect(csv.contains("\n\(row)\n")) }
        let markdown = try text(shared, foods, water, .markdown)
        for row in shared.markdownRows.strings { #expect(markdown.contains("\n\(row)\n")) }
    }

    @Test(arguments: ["ios", "android"])
    func eitherAppsFileImportsAndExportsAsTheSameDiary(app: String) throws {
        let shared = try SharedExample.load("diary-files")
        let file = try JSONSerialization.data(withJSONObject: shared.exports[app].value!)
        let preview = try DiaryImporter.parse(file, calendar: calendar)
        let again = SharedExample(value: try exported(shared, preview.entries, preview.waterEntries, .json))
        #expect(days(again) == days(shared.exports.ios))
    }

    /// The file's dates are Gregorian on a phone that counts Buddhist years too.
    @Test(arguments: [Calendar.Identifier.gregorian, .buddhist])
    func importsMatchSharedExamples(phoneCalendar: Calendar.Identifier) throws {
        let shared = try SharedExample.load("diary-files")
        try #require(!shared.imports.list.isEmpty)
        for row in shared.imports.list {
            let name = Comment(rawValue: row.name.string!)
            var phone = Calendar(identifier: phoneCalendar)
            phone.timeZone = TimeZone(identifier: row.zone.string!)!
            let file = row.edits.list.reduce(shared.file.string!) { $0.replacingOccurrences(of: $1[0].string!, with: $1[1].string!) }
            let preview = try? DiaryImporter.parse(Data(file.replacingOccurrences(of: "'", with: "\"").utf8), calendar: phone)
            let expected = row.expected
            #expect((preview == nil) == expected.isNull, name)
            guard let preview, !expected.isNull else { continue }
            let days = Calendar.shared(zone: row.zone.string!)
            #expect([preview.startDate, preview.endDate].map(days.sharedDay) == expected.range.strings, name)
            #expect(preview.entries.map { [$0.name, "\($0.calories)", $0.mealType.rawValue, $0.timestamp.ISO8601Format(), "\($0.source == .manual)"] }
                == expected.entries.list.map { [$0[0].string!, "\($0[1].int!)", $0[2].string!, $0[3].string!, "\($0[4].bool!)"] }, name)
            #expect(preview.includesWater == !expected.water.isNull, name)
            #expect(preview.waterEntries.map { ["\($0.milliliters)", $0.date.ISO8601Format()] }
                == expected.water.list.map { ["\($0[0].int!)", $0[1].string!] }, name)
        }
    }

    @Test func mergesMatchSharedExamples() throws {
        let shared = try SharedExample.load("diary-files")
        try #require(!shared.merges.list.isEmpty)
        for row in shared.merges.list {
            let existing = row.existing.list.map { entry($0, kept: true) }
            let imported = row.imported.list.map { entry($0, kept: false) }
            let preview = DiaryImportPreview(entries: imported, startDate: calendar.sharedDate(row.range[0].string!), endDate: calendar.sharedDate(row.range[1].string!))
            let result = DiaryImporter.applying(preview, to: existing, mode: mode(row), calendar: calendar)
            let known = (existing + imported).map(\.id)
            #expect(result.map { [letter($0.id, known: known), $0.name, $0.imageFilename, $0.productMetadata?.barcode, $0.aiAllergens.first] }
                == row.expected.list.map { [$0[0].string, $0[1].string, $0[2].string, $0[2].string, $0[2].string] }, "\(row.name.string!)")
            #expect(Set(result.map(\.id)).count == result.count, "\(row.name.string!)")
        }
        for row in shared.waterMerges.list {
            let existing = row.existing.list.map(drink), imported = row.imported.list.map(drink)
            let preview = DiaryImportPreview(
                entries: [], startDate: calendar.sharedDate(row.range[0].string!), endDate: calendar.sharedDate(row.range[1].string!),
                waterEntries: imported, includesWater: row.inFile.bool!
            )
            let result = DiaryImporter.applyingWater(preview, to: existing, mode: mode(row), calendar: calendar)
            let known = (existing + imported).map(\.id)
            #expect(result.map { [letter($0.id, known: known), "\($0.milliliters)"] }
                == row.expected.list.map { [$0[0].string!, "\($0[1].int!)"] }, "\(row.name.string!)")
            #expect(Set(result.map(\.id)).count == result.count, "\(row.name.string!)")
        }
    }

    /// Each day without its sums: those of an imported file are of its rounded amounts.
    private func days(_ file: SharedExample) -> [NSDictionary] {
        file.days.list.map { NSDictionary(dictionary: ($0.value as! [String: Any]).filter { !["totals", "remaining"].contains($0.key) }) }
    }

    private func exported(_ shared: SharedExample, _ foods: [FoodEntry], _ water: [WaterEntry], _ format: DiaryExportFormat) throws -> NSDictionary {
        try #require(JSONSerialization.jsonObject(with: Data(text(shared, foods, water, format).utf8)) as? NSDictionary)
    }

    private func text(_ shared: SharedExample, _ foods: [FoodEntry], _ water: [WaterEntry], _ format: DiaryExportFormat) throws -> String {
        let goals = shared.goals
        let profile = UserProfile(
            gender: .male, birthday: Date(timeIntervalSince1970: 0), heightCm: 175, weightKg: 80, activityLevel: .moderate, goal: .maintain,
            customCalories: goals.calories.int!, customProtein: goals.protein_g.int!, customFat: goals.fat_g.int!, customCarbs: goals.carbs_g.int!
        )
        let weights = shared.weights.list.map {
            WeightEntry(id: UUID(uuidString: $0[0].string!)!, date: calendar.sharedDate($0[1].string!), weightKg: $0[2].double!)
        }
        let file = try #require(DiaryExporter.build(
            from: calendar.sharedDate(shared.range[0].string!), to: calendar.sharedDate(shared.range[1].string!),
            format: format, entries: foods, profile: profile, waterEntries: water, weightEntries: weights
        ))
        return String(decoding: file.data, as: UTF8.self)
    }

    private func food(_ row: SharedExample) -> FoodEntry {
        let nutrients = row.nutrients
        return FoodEntry(
            id: UUID(uuidString: row.id.string!)!, name: row.name.string!, calories: row.kcal.int!,
            protein: row.protein.double!, carbs: row.carbs.double!, fat: row.fat.double!,
            timestamp: calendar.sharedDate(row.at.string!), source: row.manual.bool! ? .manual : .snapFood, mealType: MealType(rawValue: row.meal.string!)!,
            sugar: nutrients["sugar_g"].double, addedSugar: nutrients["added_sugar_g"].double, fiber: nutrients["fiber_g"].double,
            saturatedFat: nutrients["saturated_fat_g"].double, monounsaturatedFat: nutrients["monounsaturated_fat_g"].double,
            polyunsaturatedFat: nutrients["polyunsaturated_fat_g"].double, cholesterol: nutrients["cholesterol_mg"].double,
            caffeine: nutrients["caffeine_mg"].double, supplementalNutrients: nutrientMap(row),
            sodium: nutrients["sodium_mg"].double, potassium: nutrients["potassium_mg"].double, transFat: nutrients["trans_fat_g"].double,
            calcium: nutrients["calcium_mg"].double, iron: nutrients["iron_mg"].double, magnesium: nutrients["magnesium_mg"].double,
            zinc: nutrients["zinc_mg"].double, vitaminA: nutrients["vitamin_a_mcg"].double, vitaminC: nutrients["vitamin_c_mg"].double,
            vitaminD: nutrients["vitamin_d_mcg"].double, vitaminB12: nutrients["vitamin_b12_mcg"].double, vitaminE: nutrients["vitamin_e_mg"].double,
            vitaminK: nutrients["vitamin_k_mcg"].double, folate: nutrients["folate_mcg"].double, omega3: nutrients["omega3_g"].double,
            servingSizeGrams: row.grams.double, customNote: row.note.string,
            ingredients: row.ingredients.list.map {
                MealIngredient(name: $0[0].string!, grams: $0[1].double!, calories: $0[2].int!, protein: $0[3].double!, carbs: $0[4].double!, fat: $0[5].double!)
            }
        )
    }

    /// Everything without a field of its own, by the keys of a food's map.
    private func nutrientMap(_ row: SharedExample) -> [String: Double] {
        var map = row.supplemental.fields.mapValues { $0.double! }
        for nutrient in FoodNutrient.mapped { map[nutrient.rawValue] = row.nutrients[nutrient.exportKey].double }
        for label in row.label.list { map["label.\(label[2].string!).\(label[0].string!)"] = label[1].double! }
        for key in row.estimated.strings { map["estimated.\(key)"] = 1 }
        return map
    }

    private func water(_ row: SharedExample) -> WaterEntry {
        WaterEntry(id: UUID(uuidString: row[0].string!)!, date: calendar.sharedDate(row[1].string!), milliliters: row[2].int!)
    }

    private func mode(_ row: SharedExample) -> DiaryImportMode { row.mode.string == "add" ? .addAsNew : .replaceDateRange }

    /// A merge row. `kept` gives it what a file never holds, named after the entry.
    private func entry(_ row: SharedExample, kept: Bool) -> FoodEntry {
        let letter = row[0].string!
        return FoodEntry(
            id: id(letter), name: row[1].string!, calories: 100, protein: 1, carbs: 1, fat: 1,
            timestamp: calendar.sharedDate(row[2].string!), imageFilename: kept ? letter : nil, source: .textInput, mealType: MealType(rawValue: row[3].string!)!,
            productMetadata: kept ? FoodProductMetadata(barcode: letter, allergens: [], traces: [], labels: [], categories: []) : nil,
            aiAllergens: kept ? [letter] : []
        )
    }

    private func drink(_ row: SharedExample) -> WaterEntry {
        WaterEntry(id: id(row[0].string!), date: calendar.sharedDate(row[1].string!), milliliters: row[2].int!)
    }

    private func id(_ letter: String) -> UUID { UUID(uuidString: "0000000\(letter)-0000-4000-8000-000000000000")! }

    private func letter(_ id: UUID, known: [UUID]) -> String {
        known.contains(id) ? String(id.uuidString.prefix(8).suffix(1)) : "new"
    }
}
