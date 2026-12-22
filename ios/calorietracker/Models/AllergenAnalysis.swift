import Foundation

enum AllergenAssessment: String, Codable, Sendable {
    case declaredAllergenMatch
    case mayContain
    case possibleAllergen
    case unableToAssess

    var displayName: String {
        switch self {
        case .declaredAllergenMatch:
            return LocalizedDisplayText.text("Declared allergen match")
        case .mayContain:
            return LocalizedDisplayText.text("May contain")
        case .possibleAllergen:
            return LocalizedDisplayText.text("Possible allergen")
        case .unableToAssess:
            return LocalizedDisplayText.text("Unable to assess")
        }
    }
}

struct AllergenAnalysis: Equatable, Sendable {
    let assessment: AllergenAssessment
    let matchedSensitivities: [String]
    let evidence: [String]

    var summary: String {
        guard !matchedSensitivities.isEmpty else { return assessment.displayName }
        return "\(assessment.displayName): \(matchedSensitivities.joined(separator: ", "))"
    }

    static func evaluate(entry: FoodEntry, sensitivities: [String]) -> AllergenAnalysis {
        let configured = sensitivities.map { ($0, Self.normalize($0)) }.filter { !$0.1.isEmpty }
        guard !configured.isEmpty else {
            return AllergenAnalysis(assessment: .unableToAssess, matchedSensitivities: [], evidence: [])
        }

        let sources: [(AllergenAssessment, String, [String])] = [
            (.declaredAllergenMatch, LocalizedDisplayText.text("Declared product allergens"), entry.productMetadata?.allergens ?? []),
            (.mayContain, LocalizedDisplayText.text("Trace warning"), entry.productMetadata?.traces ?? []),
            (.possibleAllergen, LocalizedDisplayText.text("Declared product allergens"), (entry.productMetadata?.allergens ?? []).filter(Self.isBroadCategory)),
            (.possibleAllergen, LocalizedDisplayText.text("Trace warning"), (entry.productMetadata?.traces ?? []).filter(Self.isBroadCategory)),
            (.possibleAllergen, LocalizedDisplayText.text("Ingredient label"), [entry.productMetadata?.ingredientsText].compactMap { $0 }),
            (.possibleAllergen, LocalizedDisplayText.text("Possible allergen"), CanonicalFoodAllergens.clean(
                entry.aiAllergens + entry.ingredients.flatMap { $0.aiAllergens ?? [] }
            )),
            (.possibleAllergen, LocalizedDisplayText.text("Ingredient name"), entry.ingredients.map(\.name)),
            (.possibleAllergen, LocalizedDisplayText.text("Food name"), [entry.name])
        ]

        for (assessment, source, values) in sources {
            let matches = configured.compactMap { original, sensitivity in
                values.contains(where: {
                    Self.matches(sensitivity: sensitivity, candidate: $0, allowBroadCategory: assessment == .possibleAllergen)
                })
                    ? original.trimmingCharacters(in: .whitespacesAndNewlines)
                    : nil
            }
            if !matches.isEmpty {
                var uniqueMatches: [String] = []
                for match in matches where !uniqueMatches.contains(match) {
                    uniqueMatches.append(match)
                }
                return AllergenAnalysis(
                    assessment: assessment,
                    matchedSensitivities: uniqueMatches,
                    evidence: [source]
                )
            }
        }

        return AllergenAnalysis(assessment: .unableToAssess, matchedSensitivities: [], evidence: [])
    }

    /// Whether `candidate` mentions any of `sensitivities`, with the same aliases
    /// and plural handling as `evaluate`. Used to highlight ingredient label entries.
    static func mentionsAny(of sensitivities: [String], in candidate: String) -> Bool {
        sensitivities
            .map(Self.normalize)
            .filter { !$0.isEmpty }
            .contains { Self.matches(sensitivity: $0, candidate: candidate) }
    }

    nonisolated static func normalize(_ value: String) -> String {
        let folded = value.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX"))
        return folded
            // Folding leaves the marks of Hindi and Arabic, which would split a word into single letters below.
            .decomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "\\p{Mn}+", with: "", options: .regularExpression)
            .replacingOccurrences(of: "^[a-z]{2}:", with: "", options: .regularExpression)
            .replacingOccurrences(of: "[^\\p{L}\\p{N}]+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static let specificMembers: [String: String] = [
        "almond": "tree nut", "cashew": "tree nut", "hazelnut": "tree nut", "macadamia": "tree nut",
        "pecan": "tree nut", "pistachio": "tree nut", "walnut": "tree nut",
        "shrimp": "shellfish", "prawn": "shellfish", "crab": "shellfish", "lobster": "shellfish"
    ]

    private static func specificMember(_ normalized: String) -> String? {
        if specificMembers[normalized] != nil { return normalized }
        guard normalized.hasSuffix("s") else { return nil }
        let singular = String(normalized.dropLast())
        return specificMembers[singular] == nil ? nil : singular
    }

    private static func isBroadCategory(_ value: String) -> Bool {
        let id = CanonicalFoodAllergens.id(for: value)
        return (id == "tree nut" || id == "shellfish") && specificMember(normalize(value)) == nil
    }

    private static func matches(sensitivity: String, candidate: String, allowBroadCategory: Bool = true) -> Bool {
        let normalizedCandidate = normalize(candidate)
        let candidateTerms = Set(normalizedCandidate.split(separator: " ").map(String.init))
        let sensitivityTokens = normalize(sensitivity).split(separator: " ").map(String.init)
        guard !sensitivityTokens.isEmpty else { return false }
        let aliases: [String: Set<String>] = [
            "milk": ["milk", "dairy", "casein", "whey", "lactose"],
            "dairy": ["milk", "dairy", "casein", "whey", "lactose"],
            "soy": ["soy", "soya", "soybean"],
            "soya": ["soy", "soya", "soybean"],
            "peanut": ["peanut", "groundnut"],
            "peanuts": ["peanut", "groundnut"],
            "tree nut": ["almond", "cashew", "hazelnut", "macadamia", "pecan", "pistachio", "walnut"],
            "nuts": ["almond", "cashew", "hazelnut", "macadamia", "pecan", "pistachio", "walnut"],
            "wheat": ["wheat", "gluten"],
            "gluten": ["wheat", "gluten", "rye", "barley", "oat"]
        ]
        let key = sensitivityTokens.joined(separator: " ")
        let specificSensitivity = specificMember(key)
        let specificCandidate = specificMember(normalizedCandidate)
        if let allergen = specificSensitivity.flatMap({ specificMembers[$0] }) ?? CanonicalFoodAllergens.id(for: key),
           let candidateID = specificCandidate.flatMap({ specificMembers[$0] }) ?? CanonicalFoodAllergens.id(for: normalizedCandidate) {
            if allergen == candidateID {
                if let specificSensitivity {
                    if let specificCandidate { return specificCandidate == specificSensitivity }
                    // A category alone is possible evidence, not a declaration naming the food.
                    return allowBroadCategory
                }
                return true
            }
            if allergen == "gluten" && candidateID == "wheat" { return true }
        }
        let terms = aliases[key] ?? Set(sensitivityTokens)
        if terms.count == 1, let term = terms.first, sensitivityTokens.count == 1 {
            return candidateTerms.contains(where: { Self.tokenMatches(term: term, candidate: $0) })
        }
        return terms.contains { term in
            let tokens = term.split(separator: " ").map(String.init)
            guard !tokens.isEmpty else { return false }
            if tokens.count == 1 {
                return candidateTerms.contains(where: { Self.tokenMatches(term: tokens[0], candidate: $0) })
            }
            let candidateArray = normalize(candidate).split(separator: " ").map(String.init)
            return candidateArray.indices.contains(where: { index in
                let window = candidateArray[index...].prefix(tokens.count)
                return window.count == tokens.count
                    && zip(window, tokens).allSatisfy { Self.tokenMatches(term: $0.1, candidate: $0.0) }
            })
        } || sensitivityTokens.allSatisfy { token in
            candidateTerms.contains(where: { Self.tokenMatches(term: token, candidate: $0) })
        }
    }

    private static func tokenMatches(term: String, candidate: String) -> Bool {
        term == candidate
            || term + "s" == candidate
            || (candidate.hasSuffix("s") && String(candidate.dropLast()) == term)
    }
}

extension FoodEntry {
    func allergenAnalysis(for sensitivities: [String]) -> AllergenAnalysis {
        AllergenAnalysis.evaluate(entry: self, sensitivities: sensitivities)
    }
}
