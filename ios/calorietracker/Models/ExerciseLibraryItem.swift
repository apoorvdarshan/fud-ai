import Foundation

nonisolated struct ExerciseLabels: Decodable {
    let names: [String: String]
    let terms: [String: String]

    static let current: Self = {
        // The app's own words; all other terms come from the exercise dataset.
        let appTerms = [
            "Beginner": String(localized: "exercise.level.beginner", defaultValue: "Beginner", comment: "Difficulty level of an exercise"),
            "Intermediate": String(localized: "exercise.level.intermediate", defaultValue: "Intermediate", comment: "Difficulty level of an exercise"),
            "Expert": String(localized: "exercise.level.expert", defaultValue: "Expert", comment: "Difficulty level of an exercise"),
            "Unspecified": String(localized: "exercise.unspecified", defaultValue: "Unspecified", comment: "An exercise detail, such as its equipment, is not known"),
            "None": String(localized: "exercise.muscles.none", defaultValue: "None", comment: "An exercise has no secondary muscles"),
        ]
        guard Bundle.main.preferredLocalizations.first?.hasPrefix("zh-Hans") == true,
              let url = Bundle.main.url(forResource: "exercise_labels", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let labels = try? JSONDecoder().decode(Self.self, from: data) else {
            return Self(names: [:], terms: appTerms)
        }
        return Self(names: labels.names, terms: appTerms.merging(labels.terms) { _, dataset in dataset })
    }()

    static func term(_ value: String) -> String { current.terms[value] ?? value }
}

struct ExerciseLibraryItem: Identifiable, Hashable {
    let id: String
    let name: String
    let rawLevel: String
    let imagePaths: [String]
    let force: String
    let mechanic: String
    let category: String
    let rawEquipment: String
    let primaryMuscles: [String]
    let secondaryMuscles: [String]
    let instructions: [String]
    /// Precomputed once so library filtering does not re-tokenize items every keystroke.
    let searchIndex: ExerciseSearchIndex

    nonisolated init(
        id: String,
        name: String,
        rawLevel: String? = nil,
        imagePaths: [String] = [],
        force: String? = nil,
        mechanic: String? = nil,
        category: String? = nil,
        rawEquipment: String? = nil,
        primaryMuscles: [String] = [],
        secondaryMuscles: [String] = [],
        instructions: [String] = []
    ) {
        self.id = id
        self.name = name
        self.rawLevel = Self.metadataTitle(rawLevel)
        self.imagePaths = imagePaths
        self.force = Self.metadataTitle(force)
        self.mechanic = Self.metadataTitle(mechanic)
        self.category = Self.metadataTitle(category)
        self.rawEquipment = Self.metadataTitle(rawEquipment)
        self.primaryMuscles = Self.metadataTitles(primaryMuscles)
        self.secondaryMuscles = Self.metadataTitles(secondaryMuscles)
        self.instructions = instructions.compactMap { $0.trimmed.nilIfEmpty }
        self.searchIndex = ExerciseSearchIndex(
            name: name,
            metadata: [self.rawEquipment, self.category].filter { $0 != "Unspecified" } + self.primaryMuscles
        )
    }

    nonisolated var displayName: String { ExerciseLabels.current.names[id] ?? name }

    var primaryMusclesTitle: String {
        primaryMuscles.isEmpty ? ExerciseLabels.term("Unspecified") : primaryMuscles.map(ExerciseLabels.term).joined(separator: ", ")
    }

    var secondaryMusclesTitle: String {
        secondaryMuscles.isEmpty ? ExerciseLabels.term("None") : secondaryMuscles.map(ExerciseLabels.term).joined(separator: ", ")
    }

    var databaseMetadataSummary: String {
        [category, force, mechanic]
            .filter { $0 != "Unspecified" }
            .map(ExerciseLabels.term)
            .joined(separator: " - ")
            .nilIfEmpty ?? String(localized: "Database metadata")
    }

    nonisolated private static func metadataTitles(_ values: [String]) -> [String] {
        values
            .map(metadataTitle)
            .filter { $0 != "Unspecified" }
    }

    nonisolated private static func metadataTitle(_ value: String?) -> String {
        guard let value else { return "Unspecified" }

        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "Unspecified" }

        return trimmed
            .split(separator: " ")
            .map { word in
                word
                    .split(separator: "-", omittingEmptySubsequences: false)
                    .map { segment in
                        guard let first = segment.first else { return "" }
                        return first.uppercased() + segment.dropFirst().lowercased()
                    }
                    .joined(separator: "-")
            }
            .joined(separator: " ")
    }
}

enum ExerciseLibrarySort: String, CaseIterable, Identifiable, Codable, Hashable {
    case name = "Name"
    case level = "Level"
    case primaryMuscles = "Primary"
    case secondaryMuscles = "Secondary"
    case category = "Category"
    case force = "Force"
    case mechanic = "Mechanic"
    case rawEquipment = "Equipment"

    var id: String { rawValue }
    // Sort titles share catalog keys with the filter-pill titles ("Name", "Level",
    // "Primary", ...) so the results-header subtitle localizes like the rest of the UI.
    var title: String { String(localized: String.LocalizationValue(rawValue)) }
}

private extension String {
    nonisolated var trimmed: String {
        trimmingCharacters(in: .whitespacesAndNewlines)
    }

    nonisolated var nilIfEmpty: String? {
        isEmpty ? nil : self
    }
}
