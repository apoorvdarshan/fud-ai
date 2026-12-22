import Foundation

struct ExerciseCategoryCount: Identifiable, Hashable {
    let category: String
    let count: Int

    var id: String { category }
}

struct ExerciseLibraryService {
    nonisolated static let shared = ExerciseLibraryService()

    let exercises: [ExerciseLibraryItem]

    var availableForces: [String] {
        Self.sortedUnique(exercises.map(\.force))
    }

    var availableLevels: [String] {
        Self.sortedUnique(exercises.map(\.rawLevel))
    }

    var availableMechanics: [String] {
        Self.sortedUnique(exercises.map(\.mechanic))
    }

    var availableCategoryCounts: [ExerciseCategoryCount] {
        Dictionary(grouping: exercises, by: \.category)
            .map { ExerciseCategoryCount(category: $0.key, count: $0.value.count) }
            .sorted { lhs, rhs in
                if lhs.count == rhs.count {
                    return lhs.category.localizedCaseInsensitiveCompare(rhs.category) == .orderedAscending
                }
                return lhs.count > rhs.count
            }
    }

    var availableRawEquipment: [String] {
        Self.sortedUnique(exercises.map(\.rawEquipment))
    }

    var availablePrimaryMuscles: [String] {
        Self.sortedUnique(exercises.flatMap(\.primaryMuscles))
    }

    var availableSecondaryMuscles: [String] {
        Self.sortedUnique(exercises.flatMap(\.secondaryMuscles))
    }

    nonisolated init(exercises: [ExerciseLibraryItem]? = nil) {
        if let exercises {
            self.exercises = exercises
            return
        }

        self.exercises = FreeExerciseDBLoader.load()
    }

    func filtered(
        levels: Set<String>,
        rawEquipment: Set<String>,
        primaryMuscles: Set<String>,
        secondaryMuscles: Set<String>,
        forces: Set<String>,
        mechanics: Set<String>,
        categories: Set<String>,
        sort: ExerciseLibrarySort,
        searchText: String
    ) -> [ExerciseLibraryItem] {
        let rankedItems: [(item: ExerciseLibraryItem, relevance: Int)] = exercises.compactMap { item in
            let matchesLevel = levels.isEmpty || levels.contains(item.rawLevel)
            let matchesRawEquipment = rawEquipment.isEmpty || rawEquipment.contains(item.rawEquipment)
            let matchesPrimaryMuscle = primaryMuscles.isEmpty || item.primaryMuscles.contains { primaryMuscles.contains($0) }
            let matchesSecondaryMuscle = secondaryMuscles.isEmpty || item.secondaryMuscles.contains { secondaryMuscles.contains($0) }
            let matchesForce = forces.isEmpty || forces.contains(item.force)
            let matchesMechanic = mechanics.isEmpty || mechanics.contains(item.mechanic)
            let matchesCategory = categories.isEmpty || categories.contains(item.category)

            guard matchesLevel &&
                matchesRawEquipment &&
                matchesPrimaryMuscle &&
                matchesSecondaryMuscle &&
                matchesForce &&
                matchesMechanic &&
                matchesCategory,
                let relevance = ExerciseSearchMatcher.relevance(of: item, query: searchText)
            else { return nil }
            return (item, relevance)
        }

        // While searching, closer name matches come first; the chosen sort orders
        // items within the same relevance tier. An empty query ranks everything 0.
        return rankedItems.sorted { lhs, rhs in
            if lhs.relevance != rhs.relevance {
                return lhs.relevance < rhs.relevance
            }
            return Self.areInIncreasingOrder(lhs.item, rhs.item, sort: sort)
        }
        .map(\.item)
    }

    private static func areInIncreasingOrder(
        _ lhs: ExerciseLibraryItem,
        _ rhs: ExerciseLibraryItem,
        sort: ExerciseLibrarySort
    ) -> Bool {
        switch sort {
        case .name:
            return lhs.name < rhs.name
        case .level:
            if levelSortRank(lhs.rawLevel) == levelSortRank(rhs.rawLevel) {
                return lhs.name < rhs.name
            }
            return levelSortRank(lhs.rawLevel) < levelSortRank(rhs.rawLevel)
        case .primaryMuscles:
            return compare(lhs.primaryMusclesTitle, rhs.primaryMusclesTitle, lhsName: lhs.name, rhsName: rhs.name)
        case .secondaryMuscles:
            return compare(lhs.secondaryMusclesTitle, rhs.secondaryMusclesTitle, lhsName: lhs.name, rhsName: rhs.name)
        case .category:
            return compare(lhs.category, rhs.category, lhsName: lhs.name, rhsName: rhs.name)
        case .force:
            return compare(lhs.force, rhs.force, lhsName: lhs.name, rhsName: rhs.name)
        case .mechanic:
            return compare(lhs.mechanic, rhs.mechanic, lhsName: lhs.name, rhsName: rhs.name)
        case .rawEquipment:
            return compare(lhs.rawEquipment, rhs.rawEquipment, lhsName: lhs.name, rhsName: rhs.name)
        }
    }

    private static func sortedUnique(_ values: [String]) -> [String] {
        Array(Set(values.filter { !$0.isEmpty }))
            .sorted { lhs, rhs in
                if levelSortRank(lhs) == levelSortRank(rhs) {
                    return lhs.localizedCaseInsensitiveCompare(rhs) == .orderedAscending
                }
                return levelSortRank(lhs) < levelSortRank(rhs)
            }
    }

    private static func compare(_ lhs: String, _ rhs: String, lhsName: String, rhsName: String) -> Bool {
        if lhs == rhs {
            return lhsName < rhsName
        }
        return lhs.localizedCaseInsensitiveCompare(rhs) == .orderedAscending
    }

    private static func levelSortRank(_ level: String) -> Int {
        switch level.lowercased() {
        case "beginner": return 0
        case "intermediate": return 1
        case "expert", "advanced": return 2
        default: return 3
        }
    }
}

struct ExerciseLibraryFilterRequest: Sendable {
    let levels: Set<String>
    let rawEquipment: Set<String>
    let primaryMuscles: Set<String>
    let secondaryMuscles: Set<String>
    let forces: Set<String>
    let mechanics: Set<String>
    let categories: Set<String>
    let sort: ExerciseLibrarySort
    let searchText: String
    let splitMuscles: Set<String>
    /// Library "Source" filter: keep only exercises the user created.
    let onlyUserExercises: Bool
}

enum ExerciseLibraryFilterEngine {
    static func filter(
        exercises: [ExerciseLibraryItem],
        request: ExerciseLibraryFilterRequest
    ) -> [ExerciseLibraryItem] {
        let service = ExerciseLibraryService(exercises: exercises)
        let filtered = service.filtered(
            levels: request.levels,
            rawEquipment: request.rawEquipment,
            primaryMuscles: request.primaryMuscles,
            secondaryMuscles: request.secondaryMuscles,
            forces: request.forces,
            mechanics: request.mechanics,
            categories: request.categories,
            sort: request.sort,
            searchText: request.searchText
        )
        .filter { !request.onlyUserExercises || UserExercise.isUserExercise($0.id) }

        guard !request.splitMuscles.isEmpty else {
            return filtered
        }

        return filtered.filter { item in
            item.primaryMuscles.contains(where: request.splitMuscles.contains) ||
                item.secondaryMuscles.contains(where: request.splitMuscles.contains)
        }
    }
}
