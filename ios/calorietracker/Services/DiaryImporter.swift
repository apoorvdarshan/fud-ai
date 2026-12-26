import Foundation

enum DiaryImportMode {
    case replaceDateRange
    case addAsNew
}

struct DiaryImportPreview {
    let entries: [FoodEntry]
    let startDate: Date
    let endDate: Date
    var waterEntries: [WaterEntry] = []
    var includesWater: Bool = false

    var entryCount: Int { entries.count }
}

enum DiaryImportError: LocalizedError {
    case fileTooLarge
    case invalidDocument
    case unsupportedDocument
    case noEntries
    case invalidDate(String)
    case invalidMeal(String)
    case invalidEntry(String)
    case invalidWaterEntry

    var errorDescription: String? {
        switch self {
        case .fileTooLarge:
            return String(localized: "This file is too large to import.", comment: "Food diary import error when the chosen file is over the size limit.")
        case .invalidDocument:
            return String(
                localized: "This is not a valid Fud AI food diary JSON file.",
                comment: "Food diary import error when the file isn't a Fud AI diary export. Fud AI is the app name; JSON is a file format."
            )
        case .unsupportedDocument:
            return String(localized: "This food diary format is not supported.", comment: "Food diary import error when the export format version is unknown.")
        case .noEntries:
            return String(
                localized: "The selected diary does not contain any food or water entries.",
                comment: "Food diary import error when the file has nothing to import."
            )
        case .invalidDate(let value):
            return String(
                localized: "The diary contains an invalid date or time: \(value).",
                comment: "Food diary import error; the argument is the date or time text copied from the file."
            )
        case .invalidMeal(let value):
            return String(
                localized: "The diary contains an unknown meal type: \(value).",
                comment: "Food diary import error; the argument is the meal type text copied from the file."
            )
        case .invalidWaterEntry:
            return String(localized: "The diary contains an invalid water entry.", comment: "Food diary import error when a water entry in the file can't be read.")
        case .invalidEntry(let value):
            return String(
                localized: "The diary contains an invalid food entry: \(value).",
                comment: "Food diary import error; the argument is the food name or entry text copied from the file."
            )
        }
    }
}

enum DiaryImporter {
    static let maximumFileSize = 20 * 1_024 * 1_024

    private struct Document: Decodable {
        let export: Metadata
        let days: [Day]
    }

    private struct Metadata: Decodable {
        let app: String
        let format_version: String
        let date_range: DateRange
    }

    private struct DateRange: Decodable {
        let start: String
        let end: String
    }

    private struct Day: Decodable {
        let date: String
        let meals: [Meal]
        let water_entries: [WaterItem]?
    }

    private struct WaterItem: Decodable {
        let entry_id: String
        let time: String
        let milliliters: Int
        let source: String?
    }

    private struct Meal: Decodable {
        let type: String
        let items: [Item]
    }

    private struct Item: Decodable {
        let entry_id: String?
        let name: String
        let quantity_g: Double?
        let calories: Int
        let protein_g: Double
        let carbs_g: Double
        let fat_g: Double
        let sugar_g: Double?
        let added_sugar_g: Double?
        let fiber_g: Double?
        let saturated_fat_g: Double?
        let monounsaturated_fat_g: Double?
        let polyunsaturated_fat_g: Double?
        let cholesterol_mg: Double?
        let caffeine_mg: Double?
        let sodium_mg: Double?
        let potassium_mg: Double?
        let supplemental_nutrients_g: [String: Double]?
        let trans_fat_g: Double?
        let calcium_mg: Double?
        let iron_mg: Double?
        let magnesium_mg: Double?
        let zinc_mg: Double?
        let vitamin_a_mcg: Double?
        let vitamin_c_mg: Double?
        let vitamin_d_mcg: Double?
        let vitamin_b12_mcg: Double?
        let vitamin_e_mg: Double?
        let vitamin_k_mcg: Double?
        let folate_mcg: Double?
        let omega3_g: Double?
        let thiamin_mg: Double?
        let riboflavin_mg: Double?
        let niacin_mg: Double?
        let pantothenic_acid_mg: Double?
        let vitamin_b6_mg: Double?
        let biotin_mcg: Double?
        let choline_mg: Double?
        let phosphorus_mg: Double?
        let selenium_mcg: Double?
        let copper_mg: Double?
        let manganese_mg: Double?
        let iodine_mcg: Double?
        let label_nutrients: [Label]?
        let estimated_nutrients: [String]?
        let time: String
        let source: String
        let note: String?
        let ingredients: [Ingredient]?

        /// The food's map again. A label unit or an estimate the app doesn't know is left out.
        var nutrientMap: [String: Double] {
            var map = supplemental_nutrients_g ?? [:]
            let mapped: [(FoodNutrient, Double?)] = [
                (.thiamin, thiamin_mg), (.riboflavin, riboflavin_mg), (.niacin, niacin_mg),
                (.pantothenicAcid, pantothenic_acid_mg), (.vitaminB6, vitamin_b6_mg), (.biotin, biotin_mcg),
                (.choline, choline_mg), (.phosphorus, phosphorus_mg), (.selenium, selenium_mcg),
                (.copper, copper_mg), (.manganese, manganese_mg), (.iodine, iodine_mcg),
            ]
            for (nutrient, amount) in mapped { map[nutrient.rawValue] = amount }
            for label in label_nutrients ?? [] {
                let name = label.name.trimmingCharacters(in: .whitespacesAndNewlines)
                guard let unit = LabelNutrient.Unit(rawValue: label.unit), !name.isEmpty else { continue }
                map[LabelNutrient(name: name, amount: label.amount, unit: unit).key] = label.amount
            }
            for nutrient in (estimated_nutrients ?? []).compactMap(FoodNutrient.init(jsonKey:)) {
                map[NutrientMap.estimateMark(for: nutrient)] = 1
            }
            return map
        }
    }

    private struct Label: Decodable {
        let name: String
        let amount: Double
        let unit: String
    }

    private struct Ingredient: Decodable {
        let name: String
        let quantity_g: Double
        let calories: Int
        let protein_g: Double
        let carbs_g: Double
        let fat_g: Double
    }

    static func parse(_ data: Data, calendar: Calendar = .current) throws -> DiaryImportPreview {
        guard data.count <= maximumFileSize else { throw DiaryImportError.fileTooLarge }
        // The file's years are Gregorian whatever calendar the phone uses: 2026 in the Buddhist one is 1483.
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = calendar.timeZone
        let calendar = gregorian

        let document: Document
        do {
            document = try JSONDecoder().decode(Document.self, from: data)
        } catch {
            throw DiaryImportError.invalidDocument
        }

        guard document.export.app.caseInsensitiveCompare("Fud AI") == .orderedSame else {
            throw DiaryImportError.invalidDocument
        }
        guard let major = Int(document.export.format_version.split(separator: ".").first ?? ""),
              major == 1 else {
            throw DiaryImportError.unsupportedDocument
        }

        let start = try parseDay(document.export.date_range.start, calendar: calendar)
        let end = try parseDay(document.export.date_range.end, calendar: calendar)
        let lowerBound = calendar.startOfDay(for: min(start, end))
        let upperBound = calendar.startOfDay(for: max(start, end))

        var entries: [FoodEntry] = []
        var waterEntries: [WaterEntry] = []
        for day in document.days {
            let date = try parseDay(day.date, calendar: calendar)
            guard date >= lowerBound, date <= upperBound else {
                throw DiaryImportError.invalidDate(day.date)
            }
            for water in day.water_entries ?? [] {
                guard water.milliliters > 0, water.milliliters <= Int(Int32.max),
                      let id = UUID(uuidString: water.entry_id) else {
                    throw DiaryImportError.invalidWaterEntry
                }
                let timestamp = try parseTimestamp(day: day.date, time: water.time, calendar: calendar)
                waterEntries.append(WaterEntry(id: id, date: timestamp, milliliters: water.milliliters, source: water.source))
            }
            for meal in day.meals {
                guard let mealType = MealType(rawValue: meal.type.lowercased()) else {
                    throw DiaryImportError.invalidMeal(meal.type)
                }
                for item in meal.items {
                    try validate(item)
                    let timestamp = try parseTimestamp(day: day.date, time: item.time, calendar: calendar)
                    let ingredients = try (item.ingredients ?? []).map { ingredient -> MealIngredient in
                        guard isNonNegative(ingredient.quantity_g), ingredient.calories >= 0,
                              isNonNegative(ingredient.protein_g), isNonNegative(ingredient.carbs_g),
                              isNonNegative(ingredient.fat_g), !ingredient.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                            throw DiaryImportError.invalidEntry(item.name)
                        }
                        return MealIngredient(
                            name: ingredient.name,
                            grams: ingredient.quantity_g,
                            calories: ingredient.calories,
                            protein: ingredient.protein_g,
                            carbs: ingredient.carbs_g,
                            fat: ingredient.fat_g
                        )
                    }
                    entries.append(FoodEntry(
                        id: item.entry_id.flatMap(UUID.init(uuidString:)) ?? UUID(),
                        name: item.name.trimmingCharacters(in: .whitespacesAndNewlines),
                        calories: item.calories,
                        protein: item.protein_g,
                        carbs: item.carbs_g,
                        fat: item.fat_g,
                        timestamp: timestamp,
                        source: item.source == "manually_edited" ? .manual : .textInput,
                        mealType: mealType,
                        sugar: item.sugar_g,
                        addedSugar: item.added_sugar_g,
                        fiber: item.fiber_g,
                        saturatedFat: item.saturated_fat_g,
                        monounsaturatedFat: item.monounsaturated_fat_g,
                        polyunsaturatedFat: item.polyunsaturated_fat_g,
                        cholesterol: item.cholesterol_mg,
                        caffeine: item.caffeine_mg,
                        supplementalNutrients: item.nutrientMap,
                        sodium: item.sodium_mg,
                        potassium: item.potassium_mg,
                        transFat: item.trans_fat_g,
                        calcium: item.calcium_mg,
                        iron: item.iron_mg,
                        magnesium: item.magnesium_mg,
                        zinc: item.zinc_mg,
                        vitaminA: item.vitamin_a_mcg,
                        vitaminC: item.vitamin_c_mg,
                        vitaminD: item.vitamin_d_mcg,
                        vitaminB12: item.vitamin_b12_mcg,
                        vitaminE: item.vitamin_e_mg,
                        vitaminK: item.vitamin_k_mcg,
                        folate: item.folate_mcg,
                        omega3: item.omega3_g,
                        servingSizeGrams: item.quantity_g,
                        customNote: item.note,
                        ingredients: ingredients
                    ))
                }
            }
        }
        guard !entries.isEmpty || !waterEntries.isEmpty else { throw DiaryImportError.noEntries }
        return DiaryImportPreview(entries: entries, startDate: lowerBound, endDate: upperBound,
                                  waterEntries: waterEntries, includesWater: document.days.contains { $0.water_entries != nil })
    }

    static func applying(
        _ preview: DiaryImportPreview,
        to existing: [FoodEntry],
        mode: DiaryImportMode,
        calendar: Calendar = .current
    ) -> [FoodEntry] {
        switch mode {
        case .addAsNew:
            return existing + preview.entries.map { imported in
                entry(from: imported, preserving: nil, id: UUID())
            }
        case .replaceDateRange:
            let outsideRange = existing.filter {
                let day = calendar.startOfDay(for: $0.timestamp)
                return day < preview.startDate || day > preview.endDate
            }
            let inRange = existing.filter {
                let day = calendar.startOfDay(for: $0.timestamp)
                return day >= preview.startDate && day <= preview.endDate
            }
            // A diary that already holds two rows with the same id (older
            // HealthKit restores could append duplicates) must not trap the
            // import; the later row wins.
            var existingByID = Dictionary(inRange.map { ($0.id, $0) }, uniquingKeysWith: { _, latest in latest })
            var existingByKey: [String: [FoodEntry]] = Dictionary(grouping: inRange) { matchKey($0, calendar: calendar) }
            var usedIDs = Set<UUID>()
            var occupiedIDs = Set(outsideRange.map(\.id))

            let imported = preview.entries.map { item -> FoodEntry in
                var match: FoodEntry?
                if let candidate = existingByID[item.id], !usedIDs.contains(candidate.id) {
                    match = candidate
                } else {
                    let key = matchKey(item, calendar: calendar)
                    while let candidate = existingByKey[key]?.first, usedIDs.contains(candidate.id) {
                        existingByKey[key]?.removeFirst()
                    }
                    if let candidate = existingByKey[key]?.first {
                        existingByKey[key]?.removeFirst()
                        match = candidate
                    }
                }

                if let match {
                    usedIDs.insert(match.id)
                    occupiedIDs.insert(match.id)
                    existingByID.removeValue(forKey: match.id)
                    return entry(from: item, preserving: match, id: match.id)
                }

                let desiredID = occupiedIDs.contains(item.id) ? UUID() : item.id
                occupiedIDs.insert(desiredID)
                return entry(from: item, preserving: nil, id: desiredID)
            }
            return outsideRange + imported
        }
    }

    /// Legacy food-only files must never erase hydration history.
    static func applyingWater(_ preview: DiaryImportPreview, to existing: [WaterEntry],
                              mode: DiaryImportMode, calendar: Calendar = .current) -> [WaterEntry] {
        guard preview.includesWater else { return existing }
        let retained = mode == .addAsNew ? existing : existing.filter {
            let day = calendar.startOfDay(for: $0.date)
            return day < preview.startDate || day > preview.endDate
        }
        var occupied = Set(retained.map(\.id))
        let imported = preview.waterEntries.map { entry in
            let id = mode == .addAsNew || occupied.contains(entry.id) ? UUID() : entry.id
            occupied.insert(id)
            return WaterEntry(id: id, date: entry.date, milliliters: entry.milliliters, source: entry.source)
        }
        return retained + imported
    }

    private static func entry(from imported: FoodEntry, preserving old: FoodEntry?, id: UUID) -> FoodEntry {
        FoodEntry(
            id: id,
            name: imported.name,
            calories: imported.calories,
            protein: imported.protein,
            carbs: imported.carbs,
            fat: imported.fat,
            timestamp: imported.timestamp,
            imageData: old?.imageData,
            imageFilename: old?.imageFilename,
            additionalImageData: old?.additionalImageData ?? [],
            additionalImageFilenames: old?.additionalImageFilenames ?? [],
            emoji: old?.emoji,
            source: imported.source,
            mealType: imported.mealType,
            sugar: imported.sugar,
            addedSugar: imported.addedSugar,
            fiber: imported.fiber,
            saturatedFat: imported.saturatedFat,
            monounsaturatedFat: imported.monounsaturatedFat,
            polyunsaturatedFat: imported.polyunsaturatedFat,
            cholesterol: imported.cholesterol,
            caffeine: imported.caffeine,
            supplementalNutrients: imported.supplementalNutrients,
            sodium: imported.sodium,
            potassium: imported.potassium,
            transFat: imported.transFat,
            calcium: imported.calcium,
            iron: imported.iron,
            magnesium: imported.magnesium,
            zinc: imported.zinc,
            vitaminA: imported.vitaminA,
            vitaminC: imported.vitaminC,
            vitaminD: imported.vitaminD,
            vitaminB12: imported.vitaminB12,
            vitaminE: imported.vitaminE,
            vitaminK: imported.vitaminK,
            folate: imported.folate,
            omega3: imported.omega3,
            servingSizeGrams: imported.servingSizeGrams,
            servingUnitOptions: old?.servingUnitOptions ?? [],
            selectedServingUnit: old?.selectedServingUnit,
            selectedServingQuantity: old?.selectedServingQuantity,
            customNote: imported.customNote,
            progressiveMeal: old?.progressiveMeal ?? false,
            ingredients: imported.ingredients,
            productMetadata: old?.productMetadata,
            aiAllergens: old?.aiAllergens ?? [],
            // Only a row that keeps its old entry's id keeps that entry's repeating food.
            repeatingFoodID: old?.id == id ? old?.repeatingFoodID : nil
        )
    }

    private static func validate(_ item: Item) throws {
        let name = item.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let required = [item.protein_g, item.carbs_g, item.fat_g]
        let optional = [
            item.quantity_g, item.sugar_g, item.added_sugar_g, item.fiber_g,
            item.saturated_fat_g, item.monounsaturated_fat_g, item.polyunsaturated_fat_g,
            item.cholesterol_mg, item.caffeine_mg, item.sodium_mg, item.potassium_mg,
            item.trans_fat_g, item.calcium_mg, item.iron_mg, item.magnesium_mg,
            item.zinc_mg, item.vitamin_a_mcg, item.vitamin_c_mg, item.vitamin_d_mcg,
            item.vitamin_b12_mcg, item.vitamin_e_mg, item.vitamin_k_mcg,
            item.folate_mcg, item.omega3_g
        ].compactMap { $0 }
        guard !name.isEmpty, item.calories >= 0, required.allSatisfy(isNonNegative),
              optional.allSatisfy(isNonNegative), item.nutrientMap.values.allSatisfy(isNonNegative) else {
            throw DiaryImportError.invalidEntry(name.isEmpty ? String(localized: "Unnamed food") : name)
        }
    }

    nonisolated private static func isNonNegative(_ value: Double) -> Bool {
        value.isFinite && value >= 0
    }

    private static func parseDay(_ value: String, calendar: Calendar) throws -> Date {
        guard let match = value.wholeMatch(of: #/([0-9]{4})-([0-9]{1,2})-([0-9]{1,2})/#)?.output,
              let year = Int(match.1), let month = Int(match.2), let day = Int(match.3),
              let date = calendar.date(from: DateComponents(year: year, month: month, day: day)),
              // Calendar turns 31 February into 3 March instead of refusing it.
              calendar.component(.month, from: date) == month, calendar.component(.day, from: date) == day else {
            throw DiaryImportError.invalidDate(value)
        }
        return calendar.startOfDay(for: date)
    }

    /// The time may have seconds, whose fraction is dropped.
    private static func parseTimestamp(day: String, time: String, calendar: Calendar) throws -> Date {
        var components = calendar.dateComponents([.year, .month, .day], from: try parseDay(day, calendar: calendar))
        guard let match = time.wholeMatch(of: #/([0-9]{1,2}):([0-9]{2})(?::([0-9]{2})(?:\.[0-9]+)?)?/#)?.output,
              let hour = Int(match.1), let minute = Int(match.2), let second = Int(match.3 ?? "0"),
              hour < 24, minute < 60, second < 60 else {
            throw DiaryImportError.invalidDate("\(day) \(time)")
        }
        (components.hour, components.minute, components.second) = (hour, minute, second)
        guard let date = calendar.date(from: components) else {
            throw DiaryImportError.invalidDate("\(day) \(time)")
        }
        return date
    }

    private static func matchKey(_ entry: FoodEntry, calendar: Calendar) -> String {
        let components = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: entry.timestamp)
        let dateTime = String(format: "%04d-%02d-%02d %02d:%02d",
                              components.year ?? 0, components.month ?? 0, components.day ?? 0,
                              components.hour ?? 0, components.minute ?? 0)
        return "\(dateTime)|\(entry.mealType.rawValue)|\(entry.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())"
    }
}
