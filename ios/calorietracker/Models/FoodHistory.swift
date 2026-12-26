import Foundation

/// The foods Recent and Frequent list, ready to search. A diary can hold tens of thousands of
/// entries, so this is made off the main thread, once when the list opens and again only when the
/// diary changes. Typing then just goes through the names prepared here.
nonisolated struct FoodHistory: Identifiable, Sendable {
    /// Entries with the same key are the same food in the same amount. The unit is left out:
    /// two slices that weigh 60 g are as much as 60 g.
    struct Key: Hashable, Sendable {
        let name: String
        let calories: Int
        var weightIsKnown = false
        /// Grams, or servings when the weight isn't known, to two decimals.
        var amount = 0.0
    }

    struct Row: Identifiable, Sendable {
        let id: Key
        let position: Int
        let entry: FoodEntry
        /// How often a frequent food was logged.
        let count: Int?
        /// The day a food was last logged, once that is a while ago.
        let date: String?
    }

    /// The first rows that match a search. SwiftUI goes through every row of a list when it
    /// changes, so a long history starts short, which keeps typing quick.
    struct Page: Sendable {
        static let size = 200

        let search: String
        let rows: [Row]
        let hasMore: Bool

        /// Whether more rows are needed once this one is on screen.
        func isNearEnd(_ row: Row) -> Bool { hasMore && row.position >= rows.count - 50 }

        /// Growing in a few big steps pauses the scrolling less than many small ones.
        var nextLimit: Int { rows.count * 10 }
    }

    private struct Food: Sendable {
        let key: Key
        let searchName: String
        let index: Int
        var count: Int? = nil
    }

    let id = UUID()
    /// The diary's own array, shared and not copied. `foods` points into it.
    private let entries: [FoodEntry]
    private let foods: [Food]

    /// Every food that was eaten, newest first. A food and amount logged many times is listed once,
    /// as its newest entry. Planned food is not in it.
    static func recent(_ entries: [FoodEntry], now: Date = .now) -> FoodHistory {
        let plannedStart = MealPlanning.plannedStart(now: now)
        let times = entries.map(\.timestamp)
        let newestFirst = times.indices
            .filter { times[$0] < plannedStart }
            .sorted { times[$0] == times[$1] ? $0 < $1 : times[$0] > times[$1] }

        // The same foods come back for years, so each name is prepared once.
        var searchNames: [String: String] = [:]
        var seen = Set<Key>()
        var foods: [Food] = []
        for index in newestFirst {
            let name = entries[index].name
            let searchName = searchNames[name] ?? Self.searchName(name)
            searchNames[name] = searchName
            let key = Key(
                name: searchName,
                calories: entries[index].calories,
                weightIsKnown: entries[index].hasKnownServingSize,
                amount: (entries[index].reviewServingReference * 100).rounded() / 100
            )
            if seen.insert(key).inserted {
                foods.append(Food(key: key, searchName: searchName, index: index))
            }
        }
        return FoodHistory(entries: entries, foods: foods)
    }

    /// The foods eaten most often in the last `days`.
    static func frequent(_ entries: [FoodEntry], days: Int = 90, now: Date = .now) -> FoodHistory {
        let groups = FoodStore.frequentGroups(in: entries, days: days, now: now)
        return FoodHistory(entries: groups.map(\.template), foods: groups.enumerated().map { index, group in
            Food(
                key: Key(name: group.name.lowercased(), calories: group.calories),
                searchName: searchName(group.name),
                index: index,
                count: group.count
            )
        })
    }

    /// The first `limit` foods with the search text in their name, in the order of the list.
    /// Nil when a newer search has replaced this one.
    @concurrent
    func page(matching search: String, limit: Int = Page.size, now: Date = .now) async -> Page? {
        let text = Self.searchName(search)
        // Only a food from further back shows its day.
        let datedBefore = now.addingTimeInterval(-30 * 24 * 60 * 60)
        var rows: [Row] = []
        for (position, food) in foods.enumerated() {
            if position.isMultiple(of: 256), Task.isCancelled { return nil }
            guard text.isEmpty || food.searchName.contains(text) else { continue }
            if rows.count == limit { return Page(search: text, rows: rows, hasMore: true) }
            let entry = entries[food.index]
            let isOld = food.count == nil && entry.timestamp < datedBefore
            rows.append(Row(
                id: food.key,
                position: rows.count,
                entry: entry,
                count: food.count,
                date: isOld ? entry.timestamp.formatted(date: .abbreviated, time: .omitted) : nil
            ))
        }
        return Page(search: text, rows: rows, hasMore: false)
    }

    /// A name without case, accents and extra spaces.
    static func searchName(_ name: String) -> String {
        name.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
            .split(whereSeparator: \.isWhitespace)
            .joined(separator: " ")
    }
}
