import Foundation

/// Settings > App Preferences > Product Information > USDA Reference Values (#762).
enum ReferenceFoodSettings {
    /// Off by default, so users who never opt in keep their prompts and results unchanged.
    nonisolated static let enabledKey = "usdaReferenceValuesEnabled"

    nonisolated static var isEnabled: Bool {
        UserDefaults.standard.bool(forKey: enabledKey)
    }

    /// The bundled catalog while the setting is on, otherwise nil.
    nonisolated static var activeCatalog: ReferenceFoodCatalog? {
        isEnabled ? ReferenceFoodCatalog.bundled : nil
    }

    /// Appended to the food-analysis prompts only while the setting is on.
    /// Kept identical to Android's `ReferenceFoodSettings.PROMPT`.
    nonisolated static let promptInstruction = """
    Also include a "usda" string for the whole food and for each listed ingredient: the closest generic food description from USDA FoodData Central SR Legacy, in English and in USDA's own wording including the preparation state, for example "Rice, white, long-grain, regular, enriched, cooked", "Chicken, broilers or fryers, breast, meat only, cooked, roasted", "Oil, olive, salad or cooking", "Nuts, almonds" or "Bananas, raw". Use "" for a branded or packaged product, a mixed or restaurant dish with no single generic equivalent, anything whose values you read from a label, menu or screen, and whenever you are unsure. When you list ingredients, use "" for the whole food.
    """

    /// The catalog takes a moment to read; start while the provider is still answering.
    nonisolated static func preloadIfEnabled() {
        guard isEnabled else { return }
        Task.detached(priority: .utility) { _ = ReferenceFoodCatalog.bundled }
    }
}

/// USDA SR Legacy foods bundled with the app, and the rules that decide whether a
/// name the model returned means exactly one of them (#762). The rules, the file
/// format and the shared examples are in `shared/reference-foods/README.md`;
/// `scripts/build_reference_foods.py` is the reference implementation and
/// Android's `ReferenceFoodCatalog` mirrors this one.
nonisolated struct ReferenceFoodCatalog: Sendable {
    /// Per 100 g edible portion. A nutrient USDA does not list is nil.
    struct Food: Sendable {
        let fdcID: Int
        let description: String
        let kcal: Double
        let protein: Double
        let fat: Double
        let carbs: Double
        /// In `ReferenceFoodCatalog.nutrientColumns` order; NaN where USDA lists no value.
        fileprivate let nutrients: [Double]
        /// Description tokens outside parentheses, in order.
        fileprivate let core: [Int]
        /// Tokens found only inside parentheses, such as "(ghee)".
        fileprivate let aside: [Int]
        /// Core tokens before the first comma: "oil" for "Oil, olive, salad or cooking".
        fileprivate let head: [Int]

        func nutrient(_ column: String) -> Double? {
            guard let index = ReferenceFoodCatalog.nutrientColumns.firstIndex(of: column) else { return nil }
            let value = nutrients[index]
            return value.isNaN ? nil : value
        }
    }

    static let macroColumns = ["kcal", "protein", "fat", "carbs"]
    /// The nutrients a complete match replaces. Sodium and added sugar are deliberately absent.
    static let nutrientColumns = [
        "fiber", "sugar", "saturated_fat", "monounsaturated_fat", "polyunsaturated_fat", "trans_fat",
        "cholesterol", "caffeine", "potassium", "calcium", "iron", "magnesium", "zinc",
        "vitamin_a", "vitamin_c", "vitamin_d", "vitamin_b12", "vitamin_e", "vitamin_k", "folate", "omega_3",
    ]

    let foods: [Food]
    private let vocabulary: [String: Int]

    /// Read once, on first use. Nil when the resource is missing or unreadable,
    /// which callers treat exactly like the setting being off.
    static let bundled: ReferenceFoodCatalog? = {
        guard let url = Bundle.main.url(forResource: "reference_foods", withExtension: "tsv"),
              let text = try? String(contentsOf: url, encoding: .utf8) else { return nil }
        return ReferenceFoodCatalog(tsv: text)
    }()

    init?(tsv: String) {
        var lines = tsv.split(separator: "\n", omittingEmptySubsequences: true)
        guard !lines.isEmpty else { return nil }
        let header = lines.removeFirst().split(separator: "\t", omittingEmptySubsequences: false).map(String.init)
        let columnIndex = Dictionary(header.enumerated().map { ($1, $0) }, uniquingKeysWith: { first, _ in first })
        guard let idColumn = columnIndex["fdc_id"], let descriptionColumn = columnIndex["description"] else { return nil }
        let macroIndexes = Self.macroColumns.compactMap { columnIndex[$0] }
        let nutrientIndexes = Self.nutrientColumns.compactMap { columnIndex[$0] }
        guard macroIndexes.count == Self.macroColumns.count,
              nutrientIndexes.count == Self.nutrientColumns.count else { return nil }

        var vocabulary: [String: Int] = [:]
        func ids(_ text: String) -> [Int] {
            Self.tokens(text).map { token in
                if let id = vocabulary[token] { return id }
                let id = vocabulary.count
                vocabulary[token] = id
                return id
            }
        }

        var foods: [Food] = []
        foods.reserveCapacity(lines.count)
        for line in lines {
            let cells = line.split(separator: "\t", omittingEmptySubsequences: false)
            guard cells.count == header.count, let fdcID = Int(cells[idColumn]) else { return nil }
            let macros = macroIndexes.compactMap { Double(cells[$0]) }
            guard macros.count == macroIndexes.count else { return nil }
            let description = String(cells[descriptionColumn])
            let plain = Self.withoutParentheses(description)
            let core = ids(plain)
            let everything = ids(description)
            foods.append(Food(
                fdcID: fdcID,
                description: description,
                kcal: macros[0], protein: macros[1], fat: macros[2], carbs: macros[3],
                nutrients: nutrientIndexes.map { Double(cells[$0]) ?? .nan },
                core: core,
                aside: everything.filter { !core.contains($0) },
                head: ids(String(plain.prefix(while: { $0 != "," })))
            ))
        }
        guard !foods.isEmpty else { return nil }
        self.foods = foods
        self.vocabulary = vocabulary
    }

    // MARK: Tokens

    private static let stopwords: Set<String> = ["and", "or", "of", "the", "a"]

    /// Lowercase ASCII letters and digits, split on everything else, stemmed, in order.
    static func tokens(_ text: String) -> [String] {
        var result: [String] = []
        var current = ""
        func flush() {
            if !current.isEmpty, !stopwords.contains(current) { result.append(stem(current)) }
            current = ""
        }
        for scalar in text.unicodeScalars {
            switch scalar {
            case "A"..."Z": current.unicodeScalars.append(Unicode.Scalar(scalar.value + 32)!)
            case "a"..."z", "0"..."9": current.unicodeScalars.append(scalar)
            default: flush()
            }
        }
        flush()
        return result
    }

    private static func stem(_ token: String) -> String {
        guard token.utf8.count > 3 else { return token }
        if token.hasSuffix("ies") { return String(token.dropLast(3)) + "y" }
        if token.hasSuffix("oes") { return String(token.dropLast(2)) }
        if token.hasSuffix("s"), !token.hasSuffix("ss"), !token.hasSuffix("us") { return String(token.dropLast()) }
        return token
    }

    /// Drops each "(...)" group; an unclosed "(" drops the rest of the text.
    private static func withoutParentheses(_ text: String) -> String {
        var result = ""
        var depth = 0
        for character in text {
            switch character {
            case "(": depth += 1
            case ")": depth = max(0, depth - 1)
            default: if depth == 0 { result.append(character) }
            }
        }
        return result
    }

    // MARK: Matching

    private static let maxEnergyRatio = 1.25
    private static let lowEnergy = 20.0
    private static let lowEnergySpread = 5.0
    private static let macroSpreadGrams = 2.0
    private static let macroSpreadShare = 0.25

    /// The one food `name` means, or nil when no food or more than one kind of food fits.
    func match(_ name: String) -> Food? {
        var wanted: [Int] = []
        for token in Set(Self.tokens(name)) {
            // A word no description uses cannot be covered by any food.
            guard let id = vocabulary[token] else { return nil }
            wanted.append(id)
        }
        guard !wanted.isEmpty else { return nil }

        let covering = foods.filter { food in
            wanted.allSatisfy { food.core.contains($0) || food.aside.contains($0) }
        }
        let headed = covering.filter { food in
            !food.head.isEmpty && food.head.allSatisfy(wanted.contains)
        }
        let candidates = headed.isEmpty ? covering : headed
        guard !candidates.isEmpty else { return nil }

        let with = vocabulary["with"]
        func rank(_ food: Food) -> (extras: Int, with: Int, positions: Int, id: Int) {
            let extras = Set(food.core).subtracting(wanted)
            let positions = wanted.reduce(0) { $0 + (food.core.firstIndex(of: $1) ?? food.core.count) }
            return (extras.count, with.map { extras.contains($0) ? 1 : 0 } ?? 0, positions, food.fdcID)
        }
        var best = candidates[0]
        var bestRank = rank(best)
        for food in candidates.dropFirst() {
            let next = rank(food)
            if next < bestRank {
                best = food
                bestRank = next
            }
        }
        return bestRank.extras == 0 || Self.agree(candidates) ? best : nil
    }

    /// True when every candidate would give about the same calories and macros.
    private static func agree(_ foods: [Food]) -> Bool {
        let energies = foods.map(\.kcal)
        guard let low = energies.min(), let high = energies.max() else { return false }
        if low < lowEnergy {
            if high - low > lowEnergySpread { return false }
        } else if high / low > maxEnergyRatio {
            return false
        }
        for macro in [\Food.protein, \Food.fat, \Food.carbs] {
            let amounts = foods.map { $0[keyPath: macro] }
            guard let least = amounts.min(), let most = amounts.max() else { return false }
            if most - least > max(macroSpreadGrams, macroSpreadShare * most) { return false }
        }
        return true
    }

    // MARK: Applying

    private static let densitySlack = 15.0
    private static let densityMinRatio = 0.5
    private static let densityMaxRatio = 2.0

    /// Whether the model's own energy density is believable for the matched food.
    /// This is what keeps raw rice from being applied to a cooked portion.
    static func densityIsPlausible(aiPer100g: Double, referencePer100g: Double) -> Bool {
        if abs(referencePer100g - aiPer100g) <= densitySlack { return true }
        guard aiPer100g > 0 else { return false }
        return (densityMinRatio...densityMaxRatio).contains(referencePer100g / aiPer100g)
    }

    /// The food to use for a portion the model weighed and named, or nil to keep its own numbers.
    func food(named name: String?, grams: Double?, calories: Double) -> Food? {
        guard let name, !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              let grams, grams > 0, grams.isFinite,
              let food = match(name),
              Self.densityIsPlausible(aiPer100g: calories / grams * 100, referencePer100g: food.kcal)
        else { return nil }
        return food
    }

    static func amount(per100g: Double, grams: Double) -> Double {
        per100g * grams / 100
    }

    static func roundedTenth(_ value: Double) -> Double {
        (value * 10 + 0.5).rounded(.down) / 10
    }

    static func roundedWhole(_ value: Double) -> Int {
        Int((value + 0.5).rounded(.down))
    }
}

extension MealIngredient {
    /// `edited` keeps its USDA mark only when the user changed nothing but the weight (#762):
    /// the same name, and calories and macros that still follow the old ones by weight.
    nonisolated static func referenceFood(keptFrom original: MealIngredient, edited: MealIngredient) -> String? {
        guard let reference = original.referenceFood, original.grams > 0, edited.name == original.name else { return nil }
        let factor = edited.grams / original.grams
        guard abs(Double(edited.calories) - (Double(original.calories) * factor).rounded()) <= 1,
              abs(edited.protein - original.protein * factor) <= 0.1,
              abs(edited.carbs - original.carbs * factor) <= 0.1,
              abs(edited.fat - original.fat * factor) <= 0.1
        else { return nil }
        return reference
    }
}
