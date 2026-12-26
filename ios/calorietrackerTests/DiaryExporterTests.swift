import Foundation
import Testing
@testable import calorietracker

struct DiaryExporterTests {
    @Test func waterOnlyDaysRoundTripAndExportWithoutCalories() throws {
        let day = Calendar.current.date(from: DateComponents(year: 2026, month: 9, day: 1, hour: 10, minute: 15))!
        let water = WaterEntry(date: day, milliliters: 250)
        func export(_ format: DiaryExportFormat) throws -> Data {
            try #require(DiaryExporter.build(from: day, to: day, format: format,
                entries: [], profile: makeProfile(), waterEntries: [water])).data
        }
        let json = try export(.json)
        let root = try #require(JSONSerialization.jsonObject(with: json) as? [String: Any])
        let days = try #require(root["days"] as? [[String: Any]])
        #expect(days[0]["water_total_ml"] as? Int == 250)
        #expect((days[0]["totals"] as? [String: Any])?["calories"] as? Int == 0)
        let preview = try DiaryImporter.parse(json)
        #expect(preview.entries.isEmpty)
        #expect(preview.waterEntries == [water])
        #expect(String(decoding: try export(.markdown), as: UTF8.self).contains("| 10:15 | 250 |"))
        let csv = String(decoding: try export(.csv), as: UTF8.self).split(separator: "\n")
            .map { $0.split(separator: ",", omittingEmptySubsequences: false) }
        #expect(csv.count == 3)
        #expect(csv.allSatisfy { $0.count == csv[0].count })
        #expect(csv[1][47] == "water")
        #expect(csv[1][48] == "250")
        #expect(csv[2][47] == "water_total")
        #expect(csv[2][49] == "250")
        #expect(DiaryImporter.applyingWater(preview, to: [water], mode: .replaceDateRange) == [water])
        var emptyWater = preview
        emptyWater.waterEntries = []
        #expect(DiaryImporter.applyingWater(emptyWater, to: [water], mode: .replaceDateRange).isEmpty)
        let added = DiaryImporter.applyingWater(preview, to: [water], mode: .addAsNew)
        #expect(Set(added.map(\.id)).count == 2)
        let legacy = DiaryImportPreview(entries: [], startDate: preview.startDate, endDate: preview.endDate)
        #expect(DiaryImporter.applyingWater(legacy, to: [water], mode: .replaceDateRange) == [water])
        let outside = WaterEntry(id: water.id, date: day.addingTimeInterval(-86400), milliliters: 500)
        let replaced = DiaryImporter.applyingWater(preview, to: [outside], mode: .replaceDateRange)
        #expect(replaced.first == outside)
        #expect(Set(replaced.map(\.id)).count == 2)
        let invalid = String(decoding: json, as: UTF8.self).replacingOccurrences(of: "\"milliliters\" : 250", with: "\"milliliters\" : -1")
        #expect(throws: DiaryImportError.self) { try DiaryImporter.parse(Data(invalid.utf8)) }
        let invalidTime = String(decoding: json, as: UTF8.self).replacingOccurrences(of: "10:15", with: "25:15")
        #expect(throws: DiaryImportError.self) { try DiaryImporter.parse(Data(invalidTime.utf8)) }
    }

    /// Without it, a drink counted from Apple Health would come back as Fud AI's own and be
    /// written to Health a second time.
    @Test func waterKeepsTheAppItCameFrom() throws {
        let day = Calendar.current.date(from: DateComponents(year: 2026, month: 9, day: 1, hour: 10, minute: 15))!
        let own = WaterEntry(date: day, milliliters: 250)
        let other = WaterEntry(date: day.addingTimeInterval(60), milliliters: 300, source: "Waterllama")
        let json = try #require(DiaryExporter.build(from: day, to: day, format: .json,
            entries: [], profile: makeProfile(), waterEntries: [own, other])).data
        #expect(String(decoding: json, as: UTF8.self).components(separatedBy: "\"source\"").count == 2, "only where there is one")
        let preview = try DiaryImporter.parse(json)
        #expect(preview.waterEntries == [own, other])
        #expect(DiaryImporter.applyingWater(preview, to: [], mode: .replaceDateRange) == [own, other])
        #expect(DiaryImporter.applyingWater(preview, to: [], mode: .addAsNew).map(\.source) == [nil, "Waterllama"])
    }

    @Test func mixedDiaryFiltersWaterAndPreservesNutrition() throws {
        let fixture = makeFixture()
        let date = fixture.date
        let water = WaterEntry(date: date, milliliters: 500)
        let previous = Calendar.current.date(byAdding: .day, value: -1, to: date)!
        let outside = WaterEntry(date: previous, milliliters: 250)
        let export = try #require(DiaryExporter.build(from: date, to: date, format: .json,
            entries: [fixture.entry], profile: makeProfile(), waterEntries: [outside, water]))
        let preview = try DiaryImporter.parse(export.data)
        #expect(preview.entries.count == 1)
        #expect(preview.entries[0].calories == fixture.entry.calories)
        #expect(preview.waterEntries.map(\.milliliters) == [500])
        let suite = "DiaryWaterTests-\(UUID())"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let range = DiaryExporter.resolve(.allTime, customStart: date, customEnd: date,
            foodStore: store, waterEntries: [outside, water])
        #expect(range.0 == Calendar.current.startOfDay(for: previous))
    }

    @Test(arguments: [true, false])
    func thisWeekStartsOnTheChosenDay(monday: Bool) {
        let store = FoodStore(observesExternalChanges: false, defaults: UserDefaults(suiteName: "DiaryWeekTests-\(UUID())")!)
        let start = DiaryExporter.resolve(.thisWeek, customStart: .now, customEnd: .now, foodStore: store, weekStartsOnMonday: monday).0
        #expect(Calendar.current.component(.weekday, from: start) == (monday ? 2 : 1))
    }

    private let nutrientFields = [
        "sugar_g", "added_sugar_g", "fiber_g", "saturated_fat_g",
        "monounsaturated_fat_g", "polyunsaturated_fat_g", "cholesterol_mg",
        "sodium_mg", "potassium_mg", "trans_fat_g", "calcium_mg", "iron_mg",
        "magnesium_mg", "zinc_mg", "vitamin_a_mcg", "vitamin_c_mg",
        "vitamin_d_mcg", "vitamin_b12_mcg", "vitamin_e_mg", "vitamin_k_mcg",
        "folate_mcg", "omega3_g",
        "thiamin_mg", "riboflavin_mg", "niacin_mg", "pantothenic_acid_mg", "vitamin_b6_mg", "biotin_mcg",
        "choline_mg", "phosphorus_mg", "selenium_mcg", "copper_mg", "manganese_mg", "iodine_mcg"
    ]

    @Test func jsonIncludesEveryStoredNutrient() throws {
        let fixture = makeFixture()
        let export = try #require(DiaryExporter.build(
            from: fixture.date,
            to: fixture.date,
            format: .json,
            entries: [fixture.entry],
            profile: makeProfile()
        ))

        let root = try #require(JSONSerialization.jsonObject(with: export.data) as? [String: Any])
        let metadata = try #require(root["export"] as? [String: Any])
        #expect(metadata["format_version"] as? String == "1.7")
        let days = try #require(root["days"] as? [[String: Any]])
        let meals = try #require(days.first?["meals"] as? [[String: Any]])
        let items = try #require(meals.first?["items"] as? [[String: Any]])
        let item = try #require(items.first)

        #expect(item["entry_id"] as? String == fixture.entry.id.uuidString)
        for field in nutrientFields {
            #expect(item[field] != nil, "Missing JSON nutrient field: \(field)")
        }
        #expect(item["fiber_g"] as? Double == 3.3)
        #expect(item["sodium_mg"] as? Double == 8.8)
        #expect(item["vitamin_b12_mcg"] as? Double == 18.8)
        #expect(item["thiamin_mg"] as? Double == 0.123)
        #expect((item["supplemental_nutrients_g"] as? [String: Double])?.isEmpty == true)
        let ingredients = try #require(item["ingredients"] as? [[String: Any]])
        #expect(ingredients.first?["name"] as? String == "Rice")
    }

    @Test func csvAndMarkdownIncludeEveryStoredNutrient() throws {
        let fixture = makeFixture()
        let csvExport = try #require(DiaryExporter.build(
            from: fixture.date,
            to: fixture.date,
            format: .csv,
            entries: [fixture.entry],
            profile: makeProfile()
        ))
        let csv = String(decoding: csvExport.data, as: UTF8.self)
        let lines = csv.split(separator: "\n").map(String.init)
        let headers = try #require(lines.first?.split(separator: ",").map(String.init))
        let values = try #require(lines.dropFirst().first?.split(separator: ",", omittingEmptySubsequences: false).map(String.init))
        #expect(headers.count == values.count)
        for field in nutrientFields {
            #expect(headers.contains(field), "Missing CSV nutrient column: \(field)")
        }
        let fiberIndex = try #require(headers.firstIndex(of: "fiber_g"))
        #expect(values[fiberIndex] == "3.3")
        #expect(csv.contains("Rice"))

        let markdownExport = try #require(DiaryExporter.build(
            from: fixture.date,
            to: fixture.date,
            format: .markdown,
            entries: [fixture.entry],
            profile: makeProfile()
        ))
        let markdown = String(decoding: markdownExport.data, as: UTF8.self)
        for heading in ["Fiber (g)", "Sodium (mg)", "Vitamin A (mcg)", "Vitamin B12 (mcg)", "Omega-3 (g)", "Vitamin B1 (mg)", "Iodine (mcg)"] {
            #expect(markdown.contains(heading), "Missing Markdown nutrient heading: \(heading)")
        }
        #expect(markdown.contains("Rice"))
    }

    @Test func sparseMultiDayExportOrdersDatesAndFiltersBounds() throws {
        let cal = Calendar.current
        func day(_ offset: Int) -> Date {
            cal.date(byAdding: .day, value: offset, to: cal.startOfDay(for: Date(timeIntervalSince1970: 1_752_840_000)))!
        }
        // Food-only on day 1, water-only on day 3, both on day 5; entries outside the range on days 0 and 6.
        let foodOnly = FoodEntry(name: "Food only", calories: 100, protein: 1, carbs: 1, fat: 1,
                                 timestamp: day(1), source: .manual, mealType: .breakfast)
        let waterOnly = WaterEntry(date: day(3), milliliters: 250)
        let bothFood = FoodEntry(name: "Both", calories: 200, protein: 2, carbs: 2, fat: 2,
                                 timestamp: day(5), source: .manual, mealType: .lunch)
        let bothWater = WaterEntry(date: day(5), milliliters: 500)
        let beforeFood = FoodEntry(name: "Before", calories: 50, protein: 0, carbs: 0, fat: 0,
                                   timestamp: day(0), source: .manual, mealType: .breakfast)
        let afterWater = WaterEntry(date: day(6), milliliters: 100)

        let entries = [bothFood, beforeFood, foodOnly].shuffled()
        let water = [afterWater, bothWater, waterOnly].shuffled()

        func exportedDates(_ start: Date, _ end: Date) throws -> [String] {
            let export = try #require(DiaryExporter.build(
                from: start, to: end, format: .json,
                entries: entries, profile: makeProfile(), waterEntries: water))
            let root = try #require(JSONSerialization.jsonObject(with: export.data) as? [String: Any])
            let days = try #require(root["days"] as? [[String: Any]])
            return days.compactMap { $0["date"] as? String }
        }

        let expected = [day(1), day(3), day(5)].map { Self.dayFormatter.string(from: $0) }
        #expect(try exportedDates(day(1), day(5)) == expected)
        // Reversed bounds should produce the same ordered output.
        #expect(try exportedDates(day(5), day(1)) == expected)
    }

    // MARK: - Body weight

    /// The CSV header before body weight was added; every one of these columns keeps its place.
    private static let headerBeforeWeight = "date,meal,time,food,weight_g,calories,protein_g,carbs_g,fat_g,sugar_g,added_sugar_g,fiber_g,saturated_fat_g,monounsaturated_fat_g,polyunsaturated_fat_g,cholesterol_mg,caffeine_mg,sodium_mg,potassium_mg,trans_fat_g,calcium_mg,iron_mg,magnesium_mg,zinc_mg,vitamin_a_mcg,vitamin_c_mg,vitamin_d_mcg,vitamin_b12_mcg,vitamin_e_mg,vitamin_k_mcg,folate_mcg,omega3_g,thiamin_mg,riboflavin_mg,niacin_mg,pantothenic_acid_mg,vitamin_b6_mg,biotin_mcg,choline_mg,phosphorus_mg,selenium_mcg,copper_mg,manganese_mg,iodine_mcg,source,note,ingredients,entry_type,water_ml,water_total_ml"

    /// 3 September has food, water and a weigh-in; 4 September has only a weigh-in.
    private func weightFixture() -> (start: Date, end: Date, food: FoodEntry, water: WaterEntry, weights: [WeightEntry]) {
        func at(_ day: Int, _ hour: Int, _ minute: Int) -> Date {
            Calendar.current.date(from: DateComponents(year: 2026, month: 9, day: day, hour: hour, minute: minute))!
        }
        let food = FoodEntry(name: "Oats", calories: 300, protein: 10, carbs: 50, fat: 5,
                             timestamp: at(3, 8, 0), source: .manual, mealType: .breakfast)
        let water = WaterEntry(date: at(3, 9, 30), milliliters: 400)
        // 160.0 lb, stored in kg like every weigh-in.
        let weights = [WeightEntry(date: at(4, 6, 45), weightKg: 72.2), WeightEntry(date: at(3, 7, 5), weightKg: 160 / 2.20462)]
        return (at(3, 0, 0), at(4, 0, 0), food, water, weights)
    }

    @Test func csvAddsWeighInRowsInANewLastColumn() throws {
        let f = weightFixture()
        func rows(_ weights: [WeightEntry]) throws -> [[String]] {
            let export = try #require(DiaryExporter.build(from: f.start, to: f.end, format: .csv,
                entries: [f.food], profile: makeProfile(), waterEntries: [f.water], weightEntries: weights))
            return String(decoding: export.data, as: UTF8.self).split(separator: "\n")
                .map { $0.split(separator: ",", omittingEmptySubsequences: false).map(String.init) }
        }
        let csv = try rows(f.weights)
        #expect(csv[0].joined(separator: ",") == Self.headerBeforeWeight + ",body_weight_kg")
        try #require(csv.allSatisfy { $0.count == 51 })

        let weightRows = csv.filter { $0[47] == "weight" }
        #expect(weightRows.map { [$0[0], $0[2], $0[3], $0[50]] } == [
            ["2026-09-03", "07:05", "Body weight", "72.57"],
            ["2026-09-04", "06:45", "Body weight", "72.2"],
        ])
        for row in weightRows {
            for (index, value) in row.enumerated() where ![0, 2, 3, 47, 50].contains(index) {
                #expect(value.isEmpty, "\(csv[0][index]) on a weight row")
            }
        }
        // Food, water and water total rows are the ones an export without weigh-ins writes.
        let others = csv.filter { $0[0] == "2026-09-03" && $0[47] != "weight" }
        let withoutWeighIns = try rows([]).dropFirst()
        #expect(others.map { $0[47] } == ["food", "water", "water_total"])
        #expect(others == Array(withoutWeighIns))
        #expect(others.allSatisfy { $0[50].isEmpty })
        // A day with only a weigh-in still gets its water total row.
        #expect(csv.filter { $0[0] == "2026-09-04" }.map { $0[47] } == ["weight", "water_total"])
    }

    @Test func jsonListsWeighInsBesideWater() throws {
        let f = weightFixture()
        let export = try #require(DiaryExporter.build(from: f.start, to: f.end, format: .json,
            entries: [f.food], profile: makeProfile(), waterEntries: [f.water], weightEntries: f.weights))
        let root = try #require(JSONSerialization.jsonObject(with: export.data) as? [String: Any])
        let days = try #require(root["days"] as? [[String: Any]])
        try #require(days.count == 2)
        #expect(days.map { $0["date"] as? String } == ["2026-09-03", "2026-09-04"])

        let weighIns = try #require(days[0]["weight_entries"] as? [[String: Any]])
        #expect(weighIns.count == 1)
        #expect(weighIns.first?["entry_id"] as? String == f.weights[1].id.uuidString)
        #expect(weighIns.first?["time"] as? String == "07:05")
        #expect(weighIns.first?["weight_kg"] as? Double == 72.57)
        #expect((days[0]["water_entries"] as? [[String: Any]])?.count == 1)
        #expect(days[0]["water_total_ml"] as? Int == 400)

        // The day with only a weigh-in.
        #expect((days[1]["meals"] as? [Any])?.isEmpty == true)
        #expect(days[1]["water_total_ml"] as? Int == 0)
        let onlyWeighIn = try #require(days[1]["weight_entries"] as? [[String: Any]])
        #expect(onlyWeighIn.map { $0["weight_kg"] as? Double } == [72.2])

        // The importer reads the file as before and skips the weigh-ins.
        let preview = try DiaryImporter.parse(export.data)
        #expect(preview.entries.map(\.name) == ["Oats"])
        #expect(preview.waterEntries == [f.water])
    }

    @Test func markdownListsWeighInsLikeWater() throws {
        let f = weightFixture()
        func markdown(_ weights: [WeightEntry]) throws -> String {
            let export = try #require(DiaryExporter.build(from: f.start, to: f.end, format: .markdown,
                entries: [f.food], profile: makeProfile(), waterEntries: [f.water], weightEntries: weights))
            return String(decoding: export.data, as: UTF8.self)
        }
        let text = try markdown(f.weights)
        #expect(text.contains("### Body weight\n| Time | Weight (kg) |\n|---|---:|\n| 07:05 | 72.57 |\n"))
        #expect(text.contains("## 2026-09-04\n"))
        #expect(text.contains("| 06:45 | 72.2 |"))
        #expect(try !markdown([]).contains("Body weight"))
    }

    @Test func aRangeWithOnlyWeighInsStillExports() throws {
        let f = weightFixture()
        for format in DiaryExportFormat.allCases {
            let export = DiaryExporter.build(from: f.end, to: f.end, format: format,
                entries: [], profile: makeProfile(), weightEntries: f.weights)
            #expect(export != nil, "\(format.label)")
        }
        #expect(DiaryExporter.build(from: f.end, to: f.end, format: .csv, entries: [], profile: makeProfile()) == nil)
    }

    @Test func allTimeStartsAtTheEarliestWeighIn() throws {
        let f = weightFixture()
        let suite = "DiaryWeightTests-\(UUID())"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let earliest = WeightEntry(date: Calendar.current.date(byAdding: .day, value: -30, to: f.start)!, weightKg: 75)
        let range = DiaryExporter.resolve(.allTime, customStart: f.end, customEnd: f.end,
            foodStore: store, waterEntries: [f.water], weightEntries: f.weights + [earliest])
        #expect(range.0 == Calendar.current.startOfDay(for: earliest.date))
    }

    private static let dayFormatter: DateFormatter = {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f
    }()

    private func makeFixture() -> (date: Date, entry: FoodEntry) {
        let date = Date(timeIntervalSince1970: 1_752_840_000)
        let entry = FoodEntry(
            name: "Nutrient fixture",
            calories: 120,
            protein: 4.4,
            carbs: 5.5,
            fat: 6.6,
            timestamp: date,
            source: .manual,
            mealType: .lunch,
            sugar: 1.1,
            addedSugar: 2.2,
            fiber: 3.3,
            saturatedFat: 4.4,
            monounsaturatedFat: 5.5,
            polyunsaturatedFat: 6.6,
            cholesterol: 7.7,
            supplementalNutrients: Dictionary(uniqueKeysWithValues: FoodNutrient.mapped.map { ($0.rawValue, 0.1234) }),
            sodium: 8.8,
            potassium: 9.9,
            transFat: 10.1,
            calcium: 11.1,
            iron: 12.2,
            magnesium: 13.3,
            zinc: 14.4,
            vitaminA: 15.5,
            vitaminC: 16.6,
            vitaminD: 17.7,
            vitaminB12: 18.8,
            vitaminE: 19.9,
            vitaminK: 20.1,
            folate: 21.2,
            omega3: 22.3,
            servingSizeGrams: 100,
            ingredients: [MealIngredient(name: "Rice", grams: 100, calories: 120, protein: 4.4, carbs: 5.5, fat: 6.6)]
        )
        return (date, entry)
    }

    @Test func exportsStayInKilocaloriesAndTellKilojouleUsersSo() throws {
        let day = Calendar.current.date(from: DateComponents(year: 2026, month: 9, day: 2, hour: 9))!
        let water = [WaterEntry(date: day, milliliters: 300)]
        func markdown(_ unit: EnergyUnit) throws -> String {
            let export = try #require(DiaryExporter.build(from: day, to: day, format: .markdown,
                entries: [], profile: makeProfile(), waterEntries: water, energyUnit: unit))
            return String(decoding: export.data, as: UTF8.self)
        }
        let note = "Energy values are in kcal (1 kcal = 4.184 kJ)."
        #expect(try markdown(.kj).contains(note))
        #expect(try markdown(.kj).contains("- Calories: 0 / 2000 kcal"))
        #expect(try !markdown(.kcal).contains(note))
        let json = try #require(DiaryExporter.build(from: day, to: day, format: .json,
            entries: [], profile: makeProfile(), waterEntries: water, energyUnit: .kj)).data
        let root = try #require(JSONSerialization.jsonObject(with: json) as? [String: Any])
        let days = try #require(root["days"] as? [[String: Any]])
        #expect((days[0]["targets"] as? [String: Any])?["calories"] as? Int == 2_000)
    }

    @Test func csvNamesTheKilocalorieColumnForKilojouleUsers() throws {
        let fixture = makeFixture()
        func rows(_ unit: EnergyUnit) throws -> [[String]] {
            let export = try #require(DiaryExporter.build(from: fixture.date, to: fixture.date, format: .csv,
                entries: [fixture.entry], profile: makeProfile(), energyUnit: unit))
            return String(decoding: export.data, as: UTF8.self)
                .split(separator: "\n")
                .map { $0.split(separator: ",", omittingEmptySubsequences: false).map(String.init) }
        }
        let kj = try rows(.kj)
        let kcal = try rows(.kcal)
        // Only the header name changes: same column position, same stored kcal values.
        #expect(kj[0][5] == "calories_kcal")
        #expect(kcal[0][5] == "calories")
        #expect(kj[0].count == kcal[0].count)
        #expect(kj[1][5] == "120")
        #expect(Array(kj.dropFirst()) == Array(kcal.dropFirst()))
    }

    private func makeProfile() -> UserProfile {
        UserProfile(
            name: "Exporter",
            gender: .male,
            birthday: Date(timeIntervalSince1970: 0),
            heightCm: 175,
            weightKg: 70,
            activityLevel: .moderate,
            goal: .maintain,
            bodyFatPercentage: nil,
            goalBodyFatPercentage: nil,
            useBodyFatInBMR: nil,
            weeklyChangeKg: nil,
            goalWeightKg: nil,
            customCalories: 2_000,
            customProtein: 120,
            customFat: 60,
            customCarbs: 200,
            autoBalanceMacro: nil
        )
    }
}
