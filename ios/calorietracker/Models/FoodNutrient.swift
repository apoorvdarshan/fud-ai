import Foundation

/// Every nutrient a food can have besides calories and macros, in the order the app lists them.
/// The older ones have a field of their own; the others are in the food's map
/// (`shared/nutrients/README.md`). The raw value is the key in that map.
nonisolated enum FoodNutrient: String, CaseIterable, Identifiable, Sendable {
    case sugar, addedSugar, fiber, saturatedFat, monounsaturatedFat, polyunsaturatedFat, transFat, omega3
    case cholesterol, caffeine

    case vitaminA, thiamin, riboflavin, niacin, pantothenicAcid, vitaminB6, vitaminB12
    case vitaminC, vitaminD, vitaminE, vitaminK, folate, biotin, choline

    case sodium, potassium, calcium, iron, magnesium, zinc
    case phosphorus, selenium, copper, manganese, iodine

    case creatine, betaAlanine, lCitrulline, lCarnitine, lArginine, taurine, betaine, hmb

    var id: String { rawValue }

    /// The nutrient's goal; monounsaturated and polyunsaturated fat have none.
    var optionalNutrient: OptionalNutrient? { OptionalNutrient(rawValue: rawValue) }

    /// The key in an AI answer; a label's adds `_per_100g`.
    var jsonKey: String {
        switch self {
        case .monounsaturatedFat: "monounsaturated_fat"
        case .polyunsaturatedFat: "polyunsaturated_fat"
        default: optionalNutrient?.jsonKey ?? rawValue
        }
    }

    init?(jsonKey: String) {
        guard let nutrient = Self.byJSONKey[jsonKey] else { return nil }
        self = nutrient
    }

    private static let byJSONKey = Dictionary(uniqueKeysWithValues: allCases.map { ($0.jsonKey, $0) })

    var unit: String { optionalNutrient?.unit ?? "g" }

    /// "thiamin_mg": how the Coach's data and a diary file name the nutrient, with its unit.
    var exportKey: String { "\(jsonKey)_\(unit)" }

    @MainActor var displayName: String {
        switch self {
        case .monounsaturatedFat: LocalizedDisplayText.text("Mono Unsat. Fat")
        case .polyunsaturatedFat: LocalizedDisplayText.text("Poly Unsat. Fat")
        default: optionalNutrient?.displayName ?? rawValue
        }
    }

    /// The vitamins and minerals the map holds in their own unit, in the order of a diary file.
    static let mapped: [FoodNutrient] = [
        .thiamin, .riboflavin, .niacin, .pantothenicAcid, .vitaminB6, .biotin,
        .choline, .phosphorus, .selenium, .copper, .manganese, .iodine,
    ]

    /// The keys of `mapped` in a food's map.
    static let mappedKeys = Set(mapped.map(\.rawValue))

    var isMapped: Bool { Self.mappedKeys.contains(rawValue) }

    /// The amount in the nutrient's unit for a barcode database, which has grams.
    func amount(fromGrams grams: Double) -> Double { rounded(grams / gramsPerUnit) }

    var isSupplement: Bool { SupplementalNutrient(rawValue: rawValue) != nil }

    /// The nutrients that aren't in the map.
    static let withField = allCases.filter { !$0.isMapped && !$0.isSupplement }

    /// Guesses for these are poor, so they only come from a label, a description or the user,
    /// and a list shows them only when a food has them.
    var isOnlyListedWhenKnown: Bool { self == .biotin || self == .iodine }

    /// What "Estimate Missing Nutrients" can fill in, in the order it asks.
    static let estimable: [FoodNutrient] = [
        .sugar, .addedSugar, .fiber, .saturatedFat, .monounsaturatedFat, .polyunsaturatedFat, .transFat,
        .cholesterol, .caffeine, .sodium, .potassium, .calcium, .iron, .magnesium, .zinc,
        .vitaminA, .vitaminC, .vitaminD, .vitaminB12, .vitaminE, .vitaminK, .folate,
        .thiamin, .riboflavin, .niacin, .pantothenicAcid, .vitaminB6, .choline,
        .phosphorus, .selenium, .copper, .manganese, .omega3,
    ]

    func rounded(_ amount: Double) -> Double {
        let steps = NutrientMap.roundingSteps(forKey: rawValue)
        return (amount * steps).rounded() / steps
    }

    /// What the foods add up to; nil when none of them has the nutrient, so nobody knows it.
    func total(in foods: [FoodEntry]) -> Double? {
        let amounts = foods.compactMap { $0[self] }
        return amounts.isEmpty ? nil : amounts.reduce(0, +)
    }

    /// The amount as the lists show it.
    @MainActor func text(_ amount: Double) -> String {
        isMapped ? NutrientAmount.text(amount) : MacroValueFormatter.grouped(amount)
    }
}

/// The headings of the long nutrient lists.
nonisolated enum NutrientGroup: CaseIterable, Identifiable {
    case detailed, vitamins, minerals, supplements

    var id: Self { self }

    var title: LocalizedStringResource {
        switch self {
        case .detailed: "Detailed Nutrition"
        case .vitamins: "Vitamins"
        case .minerals: "Minerals"
        case .supplements: "Supplements"
        }
    }

    var nutrients: [FoodNutrient] { FoodNutrient.allCases.filter { $0.group == self } }
}

extension FoodNutrient {
    nonisolated var group: NutrientGroup {
        switch self {
        case .sugar, .addedSugar, .fiber, .saturatedFat, .monounsaturatedFat, .polyunsaturatedFat, .transFat,
             .omega3, .cholesterol, .caffeine:
            .detailed
        case .vitaminA, .thiamin, .riboflavin, .niacin, .pantothenicAcid, .vitaminB6, .vitaminB12, .vitaminC,
             .vitaminD, .vitaminE, .vitaminK, .folate, .biotin, .choline:
            .vitamins
        case .sodium, .potassium, .calcium, .iron, .magnesium, .zinc, .phosphorus, .selenium, .copper,
             .manganese, .iodine:
            .minerals
        case .creatine, .betaAlanine, .lCitrulline, .lCarnitine, .lArginine, .taurine, .betaine, .hmb:
            .supplements
        }
    }
}

/// Anything that has the nutrient fields of a food.
nonisolated protocol NutrientCarrying {
    var sugar: Double? { get set }
    var addedSugar: Double? { get set }
    var fiber: Double? { get set }
    var saturatedFat: Double? { get set }
    var monounsaturatedFat: Double? { get set }
    var polyunsaturatedFat: Double? { get set }
    var cholesterol: Double? { get set }
    var caffeine: Double? { get set }
    var supplementalNutrients: [String: Double] { get set }
    var sodium: Double? { get set }
    var potassium: Double? { get set }
    var transFat: Double? { get set }
    var calcium: Double? { get set }
    var iron: Double? { get set }
    var magnesium: Double? { get set }
    var zinc: Double? { get set }
    var vitaminA: Double? { get set }
    var vitaminC: Double? { get set }
    var vitaminD: Double? { get set }
    var vitaminB12: Double? { get set }
    var vitaminE: Double? { get set }
    var vitaminK: Double? { get set }
    var folate: Double? { get set }
    var omega3: Double? { get set }
}

extension FoodEntry: nonisolated NutrientCarrying {}
extension MealMicronutrientSnapshot: nonisolated NutrientCarrying {}
extension GeminiService.FoodAnalysis: nonisolated NutrientCarrying {}

nonisolated extension NutrientCarrying {
    /// The amount in the nutrient's own unit; nil when nobody knows it.
    subscript(nutrient: FoodNutrient) -> Double? {
        get {
            switch nutrient {
            case .sugar: sugar
            case .addedSugar: addedSugar
            case .fiber: fiber
            case .saturatedFat: saturatedFat
            case .monounsaturatedFat: monounsaturatedFat
            case .polyunsaturatedFat: polyunsaturatedFat
            case .cholesterol: cholesterol
            case .caffeine: caffeine
            case .sodium: sodium
            case .potassium: potassium
            case .transFat: transFat
            case .calcium: calcium
            case .iron: iron
            case .magnesium: magnesium
            case .zinc: zinc
            case .vitaminA: vitaminA
            case .vitaminC: vitaminC
            case .vitaminD: vitaminD
            case .vitaminB12: vitaminB12
            case .vitaminE: vitaminE
            case .vitaminK: vitaminK
            case .folate: folate
            case .omega3: omega3
            default: supplementalNutrients[nutrient.rawValue]
            }
        }
        set {
            switch nutrient {
            case .sugar: sugar = newValue
            case .addedSugar: addedSugar = newValue
            case .fiber: fiber = newValue
            case .saturatedFat: saturatedFat = newValue
            case .monounsaturatedFat: monounsaturatedFat = newValue
            case .polyunsaturatedFat: polyunsaturatedFat = newValue
            case .cholesterol: cholesterol = newValue
            case .caffeine: caffeine = newValue
            case .sodium: sodium = newValue
            case .potassium: potassium = newValue
            case .transFat: transFat = newValue
            case .calcium: calcium = newValue
            case .iron: iron = newValue
            case .magnesium: magnesium = newValue
            case .zinc: zinc = newValue
            case .vitaminA: vitaminA = newValue
            case .vitaminC: vitaminC = newValue
            case .vitaminD: vitaminD = newValue
            case .vitaminB12: vitaminB12 = newValue
            case .vitaminE: vitaminE = newValue
            case .vitaminK: vitaminK = newValue
            case .folate: folate = newValue
            case .omega3: omega3 = newValue
            default: supplementalNutrients[nutrient.rawValue] = newValue
            }
        }
    }

    /// Takes over every nutrient of `food`, with the marks and what its label prints.
    mutating func copyNutrients(from food: some NutrientCarrying) {
        supplementalNutrients = food.supplementalNutrients
        for nutrient in FoodNutrient.withField { self[nutrient] = food[nutrient] }
    }

    /// Whether the AI filled this one in later.
    func isEstimated(_ nutrient: FoodNutrient) -> Bool {
        self[nutrient] != nil && supplementalNutrients[NutrientMap.estimateMark(for: nutrient)] != nil
    }

    /// A value the user typed, or cleared with nil: it is no longer an estimate.
    mutating func setByHand(_ amount: Double?, for nutrient: FoodNutrient) {
        self[nutrient] = amount
        supplementalNutrients[NutrientMap.estimateMark(for: nutrient)] = nil
    }

    /// Everything else the food's label prints, by name.
    var labelNutrients: [LabelNutrient] { LabelNutrient.list(in: supplementalNutrients) }

    /// Sets every nutrient to what `foods` add up to. One that was partly estimated is an estimate.
    mutating func setNutrients(addingUp foods: [FoodEntry]) {
        supplementalNutrients = Dictionary(
            uniqueKeysWithValues: LabelNutrient.totals(of: foods).map { ($0.key, $0.amount) }
        )
        for (acid, grams) in AminoAcidEstimates.dailyTotals(foods) { supplementalNutrients[acid.storageKey] = grams }
        for nutrient in FoodNutrient.allCases {
            self[nutrient] = nutrient.total(in: foods)
            if foods.contains(where: { $0.isEstimated(nutrient) }) {
                supplementalNutrients[NutrientMap.estimateMark(for: nutrient)] = 1
            }
        }
    }
}

/// The keys of `FoodEntry.supplementalNutrients`, which holds every nutrient without a field of its own.
nonisolated enum NutrientMap {
    static let estimatePrefix = "estimated."

    static func estimateMark(for nutrient: FoodNutrient) -> String { estimatePrefix + nutrient.jsonKey }

    static func isEstimateMark(_ key: String) -> Bool { key.hasPrefix(estimatePrefix) }

    /// The nutrients the AI filled in later.
    static func estimated(in values: [String: Double]) -> [FoodNutrient] {
        values.keys.filter(isEstimateMark).compactMap { FoodNutrient(jsonKey: String($0.dropFirst(estimatePrefix.count))) }
    }

    /// Supplements keep 0.1. One food often has only a few thousandths of an amino acid or a B
    /// vitamin (a banana has about 0.01 g tryptophan), so those keep 0.001 instead of becoming 0.
    static func roundingSteps(forKey key: String) -> Double {
        AminoAcidEstimates.storageKeys.contains(key) || FoodNutrient.mappedKeys.contains(key)
            || key.hasPrefix(LabelNutrient.prefix) ? 1_000 : 10
    }

    /// The map for another amount of the food, unrounded. Marks stay as they are.
    static func scaled(_ values: [String: Double], by factor: Double) -> [String: Double] {
        Dictionary(uniqueKeysWithValues: values.map { key, value in
            (key, isEstimateMark(key) ? value : value * factor)
        })
    }

    /// The map as it is saved, exported and shown: scaled and rounded.
    static func rounded(_ values: [String: Double], scaledBy factor: Double = 1) -> [String: Double] {
        Dictionary(uniqueKeysWithValues: values.map { key, value in
            guard !isEstimateMark(key) else { return (key, value) }
            let steps = roundingSteps(forKey: key)
            return (key, (value * factor * steps).rounded() / steps)
        })
    }

    /// Only the supplements and amino acids, the ones in grams.
    static func grams(in values: [String: Double]) -> [String: Double] {
        values.filter { SupplementalNutrient(rawValue: $0.key) != nil || AminoAcidEstimates.storageKeys.contains($0.key) }
    }

    /// The new vitamins and minerals of an AI answer; anything that is no amount of 0 or more is left out.
    static func parse(_ json: [String: Any], keySuffix: String = "") -> [String: Double] {
        Dictionary(uniqueKeysWithValues: FoodNutrient.mapped.compactMap { nutrient in
            guard let amount = number(json[nutrient.jsonKey + keySuffix]), amount >= 0 else { return nil }
            return (nutrient.rawValue, amount)
        })
    }

    /// JSON numbers or numeric text; booleans and non-finite values are not numbers.
    static func number(_ value: Any?) -> Double? {
        let number: Double?
        if let text = value as? String {
            number = Double(text.trimmingCharacters(in: .whitespacesAndNewlines))
        } else if let value = value as? NSNumber, CFGetTypeID(value) != CFBooleanGetTypeID() {
            number = value.doubleValue
        } else {
            number = nil
        }
        guard let number, number.isFinite else { return nil }
        return number
    }
}

/// Something else a food's label prints, such as chromium. The map keeps it as `label.mcg.Chromium`.
nonisolated struct LabelNutrient: Equatable, Identifiable, Sendable {
    enum Unit: String, Sendable {
        case g, mg, mcg, IU

        /// The unit in any spelling, such as "µg"; nil for one that isn't an amount of a nutrient.
        init?(printed text: String) {
            switch text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
            case "g": self = .g
            case "mg": self = .mg
            case "mcg", "µg", "μg", "ug": self = .mcg
            case "iu": self = .IU
            default: return nil
            }
        }
    }

    let name: String
    let amount: Double
    let unit: Unit

    static let prefix = "label."
    static let limit = 20

    var key: String { "\(Self.prefix)\(unit.rawValue).\(name)" }
    var id: String { key }

    init(name: String, amount: Double, unit: Unit) {
        self.name = name
        self.amount = amount
        self.unit = unit
    }

    /// Nil when the key is another one of the map. The name may have dots of its own.
    init?(key: String, amount: Double) {
        guard key.hasPrefix(Self.prefix) else { return nil }
        let parts = key.dropFirst(Self.prefix.count).split(separator: ".", maxSplits: 1, omittingEmptySubsequences: false)
        guard parts.count == 2, let unit = Unit(rawValue: String(parts[0])), !parts[1].isEmpty else { return nil }
        self.init(name: String(parts[1]), amount: amount, unit: unit)
    }

    static func list(in values: [String: Double]) -> [LabelNutrient] {
        sorted(values.compactMap { LabelNutrient(key: $0.key, amount: $0.value) })
    }

    private static func sorted(_ nutrients: [LabelNutrient]) -> [LabelNutrient] {
        nutrients.sorted {
            let order = $0.name.compare($1.name, options: [.caseInsensitive, .diacriticInsensitive, .numeric])
            return order == .orderedSame ? $0.key < $1.key : order == .orderedAscending
        }
    }

    /// What the labels of several foods add up to: the same name, in any case, and unit is one nutrient.
    static func totals(of foods: [FoodEntry]) -> [LabelNutrient] {
        var totals: [String: LabelNutrient] = [:]
        for nutrient in foods.flatMap(\.labelNutrients) {
            let id = nutrient.key.lowercased()
            let sum = totals[id]
            totals[id] = LabelNutrient(
                name: sum?.name ?? nutrient.name, amount: (sum?.amount ?? 0) + nutrient.amount, unit: nutrient.unit
            )
        }
        return sorted(Array(totals.values))
    }

    /// `other_nutrients` of an AI answer or a diary file as map entries, not yet rounded.
    static func parse(_ value: Any?) -> [String: Double] {
        var result: [String: Double] = [:]
        var names = Set<String>()
        for item in value as? [Any] ?? [] where result.count < limit {
            guard let item = item as? [String: Any],
                  let name = (item["name"] as? String).map(tidied), (1...60).contains(name.count), !isKnown(name),
                  let unit = (item["unit"] as? String).flatMap(Unit.init(printed:)),
                  let amount = NutrientMap.number(item["amount"]), amount > 0,
                  names.insert(name.lowercased()).inserted
            else { continue }
            result[LabelNutrient(name: name, amount: amount, unit: unit).key] = amount
        }
        return result
    }

    /// Line breaks and repeated spaces become one space.
    private static func tidied(_ name: String) -> String {
        name.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }

    /// Whether the app has a field for the nutrient, however the label writes it.
    static func isKnown(_ name: String) -> Bool {
        let plain = name.replacing(#/\([^)]*\)/#, with: "").lowercased()
        return knownNames.contains(String(plain.filter { ("a"..."z").contains($0) || ("0"..."9").contains($0) }))
    }

    /// Every name in lowercase, with only its letters and digits.
    private static let knownNames: Set<String> = {
        let fields = FoodNutrient.allCases.map { $0.jsonKey.filter { $0 != "_" } }
        return Set(fields).union([
            "energy", "energykcal", "energykj", "caloriesfromfat", "calories", "calorie", "kcal", "kj", "kilojoules",
            "protein", "proteins", "totalprotein",
            "carbs", "carb", "carbohydrate", "carbohydrates", "totalcarbohydrate", "totalcarbohydrates", "totalcarbs",
            "netcarbs", "netcarbohydrates", "fat", "fats", "totalfat", "totalfats",
            "sugars", "totalsugar", "totalsugars", "ofwhichsugars", "addedsugars", "includesaddedsugars",
            "fibre", "fibers", "fibres", "dietaryfiber", "dietaryfibre", "totalfiber", "totalfibre",
            "totaldietaryfiber", "totaldietaryfibre",
            "saturates", "saturated", "saturatedfats", "saturatedfattyacids", "ofwhichsaturates",
            "monounsaturated", "monounsaturates", "monounsaturatedfats", "monounsaturatedfattyacids",
            "polyunsaturated", "polyunsaturates", "polyunsaturatedfats", "polyunsaturatedfattyacids",
            "trans", "transfats", "transfattyacids",
            "omega3s", "omega3fattyacids", "omega3fattyacid", "omega3fat", "omega3fats", "totalomega3", "totalomega3s",
            "totalomega3fattyacids",
            "salt", "saltequivalent", "sodiumchloride",
            "vitb1", "b1", "vitaminb1", "thiamine", "thiaminhydrochloride", "thiaminmononitrate",
            "vitb2", "b2", "vitaminb2", "riboflavine",
            "vitb3", "b3", "vitaminb3", "niacinamide", "nicotinamide", "nicotinicacid", "niacinequivalent",
            "niacinequivalents",
            "vitb5", "b5", "vitaminb5", "pantothenate", "calciumpantothenate",
            "vitb6", "b6", "pyridoxine", "pyridoxin", "pyridoxinehydrochloride",
            "vitb7", "b7", "vitaminb7", "vitb8", "b8", "vitaminb8", "vitaminh",
            "vitb9", "b9", "vitaminb9", "folicacid", "folacin", "folates", "totalfolate",
            "dietaryfolateequivalents",
            "vitb12", "b12", "cobalamin", "cyanocobalamin", "methylcobalamin",
            "vita", "retinol", "retinolequivalent", "retinolequivalents", "vitc", "ascorbicacid",
            "vitd", "vitamind2", "vitamind3", "cholecalciferol", "ergocalciferol",
            "vite", "tocopherol", "alphatocopherol", "vitk", "vitamink1", "phylloquinone",
            "phosphorous", "iodide",
            "creatinemonohydrate", "citrulline", "citrullinemalate", "lcitrullinemalate", "carnitine", "arginine",
            "betaineanhydrous", "ltaurine",
        ])
    }()
}

/// What the foods of a day add up to.
nonisolated struct DayNutrients {
    let label: [LabelNutrient]
    private let foods: [FoodEntry]

    init(_ foods: [FoodEntry]) {
        self.foods = foods
        label = LabelNutrient.totals(of: foods)
    }

    /// Nil when foods were logged and none of them has the nutrient, so nobody knows it.
    subscript(nutrient: FoodNutrient) -> Double? {
        foods.isEmpty ? 0 : nutrient.total(in: foods)
    }

    /// Supplements, biotin and iodine have a row only on a day they matter.
    func lists(_ nutrient: FoodNutrient, goal: Double) -> Bool {
        if nutrient.isSupplement { return goal > 0 || foods.contains { ($0[nutrient] ?? 0) > 0 } }
        if nutrient.isOnlyListedWhenKnown { return foods.contains { $0[nutrient] != nil } }
        return true
    }
}

/// Amounts of the new vitamins and minerals and of what else a label prints: two decimals
/// below 1, one from there, halves up, without trailing zeros.
nonisolated enum NutrientAmount {
    static func text(_ amount: Double, grouped: Bool = true, locale: Locale = .current) -> String {
        amount.formatted(
            .number.precision(.fractionLength(0...(amount < 1 ? 2 : 1))).grouping(grouped ? .automatic : .never)
                .rounded(rule: .toNearestOrAwayFromZero).locale(locale)
        )
    }

    /// The amount for a text field, as exact as it is saved.
    static func editText(_ amount: Double, locale: Locale = .current) -> String {
        amount.formatted(
            .number.precision(.fractionLength(0...3)).grouping(.never).rounded(rule: .toNearestOrAwayFromZero).locale(locale)
        )
    }
}
