import Foundation
import Testing
@testable import calorietracker

/// Recent lists the whole diary, each food and amount once, and its search finds all of it (#848, #850).
@MainActor
struct FoodHistoryTests {
    private let now = Calendar.current.date(bySettingHour: 12, minute: 0, second: 0, of: .now) ?? .now

    @Test func aFoodAndAmountIsListedOnceAsItsNewestEntry() async throws {
        let newest = food("Crème  brûlée", daysAgo: 2, grams: 150)
        let rows = try await rows(of: [
            food("creme brulee ", daysAgo: 400, grams: 150),
            newest,
            food("CRÈME BRÛLÉE", daysAgo: 30, grams: 150.001),
            food("Oats", daysAgo: 1, grams: 60),
        ])
        #expect(rows.map(\.entry.name) == ["Oats", "Crème  brûlée"])
        #expect(rows.last?.entry.id == newest.id)
    }

    @Test func anotherAmountStaysItsOwnRow() async throws {
        let rows = try await rows(of: [
            food("Cola", daysAgo: 1, calories: 0, grams: 330),
            food("Cola", daysAgo: 2, calories: 0, grams: 500),
            food("Cola", daysAgo: 3, calories: 140, grams: 330),
            food("Cola", daysAgo: 4, calories: 0, grams: 330),
            // Only servings are known here, so 1 and 2 are different amounts.
            food("Cola", daysAgo: 5, calories: 0, servings: 1),
            food("Cola", daysAgo: 6, calories: 0, servings: 2),
            food("Cola", daysAgo: 7, calories: 0, servings: 1),
        ])
        #expect(rows.map { days(of: $0) } == [1, 2, 3, 5, 6])
    }

    @Test func theSameWeightInAnotherUnitIsTheSameAmount() async throws {
        var slices = food("Bread", daysAgo: 1, grams: 60)
        slices.selectedServingUnit = "slice"
        slices.selectedServingQuantity = 2
        let rows = try await rows(of: [food("Bread", daysAgo: 3, grams: 60), slices])
        #expect(rows.map(\.entry.id) == [slices.id])
    }

    @Test func plannedFoodIsLeftOutAndDoesNotHideWhatWasEaten() async throws {
        let rows = try await rows(of: [
            food("Dal", daysAgo: -1, grams: 200), food("Pizza", daysAgo: -2, grams: 300),
            food("Dal", daysAgo: 5, grams: 200), food("Oats", daysAgo: 0, grams: 60),
        ])
        #expect(rows.map(\.entry.name) == ["Oats", "Dal"])
        #expect(rows.map { days(of: $0) } == [0, 5])
    }

    /// An Apple Health restore can leave two foods with one id; a list needs different ones.
    @Test func rowsKeepTheirOwnIDs() async throws {
        let id = UUID()
        let entries = [food("Tea", daysAgo: 1, id: id), food("Coffee", daysAgo: 2, id: id)]
        let rows = try await rows(of: entries)
        #expect(Set(rows.map(\.id)).count == 2)
        // The same food keeps its id when the list is made again after a new entry.
        let again = try await self.rows(of: entries + [food("Toast", daysAgo: 0)])
        #expect(again.dropFirst().map(\.id) == rows.map(\.id))
    }

    @Test func searchFindsFoodFromYearsAgoIgnoringCaseAccentsAndSpaces() async throws {
        let history = FoodHistory.recent([
            food("Jalapeño  Popper", daysAgo: 1_500), food("Popcorn", daysAgo: 3), food("İçli Köfte", daysAgo: 90),
        ], now: now)
        for search in ["jalapeno popper", "  JALAPEÑO ", "Ño   pop"] {
            #expect(try await names(history, search) == ["Jalapeño  Popper"], "\(search)")
        }
        #expect(try await names(history, "icli kofte") == ["İçli Köfte"])
        #expect(try await names(history, "pop") == ["Popcorn", "Jalapeño  Popper"])
        #expect(try await names(history, "pizza").isEmpty)

        let rows = try #require(await history.page(matching: "", now: now)).rows
        #expect(rows.map { $0.date != nil } == [false, true, true], "only older foods show their day")
    }

    @Test func aLongListComesInPagesInTheSameOrder() async throws {
        let history = FoodHistory.recent((0..<450).map { food("Food \($0)", daysAgo: $0) }, now: now)
        let first = try #require(await history.page(matching: "food", limit: 200, now: now))
        #expect(first.rows.count == 200 && first.hasMore)
        #expect(!first.isNearEnd(first.rows[100]) && first.isNearEnd(first.rows[199]))
        let all = try #require(await history.page(matching: "food", limit: first.nextLimit, now: now))
        #expect(all.rows.map(\.entry.name) == (0..<450).map { "Food \($0)" })
        #expect(!all.hasMore && !all.isNearEnd(all.rows[449]))
        #expect(all.rows.prefix(200).map(\.id) == first.rows.map(\.id))
    }

    @Test func aReplacedSearchGivesNothing() async {
        let history = FoodHistory.recent([food("Oats", daysAgo: 1)], now: now)
        let task = Task { await history.page(matching: "oat") }
        task.cancel()
        #expect(await task.value == nil)
    }

    @Test func frequentStillCountsTheLastNinetyDays() async throws {
        let history = FoodHistory.frequent([
            food("Tea", daysAgo: 1), food("Tea", daysAgo: 40), food("Tea", daysAgo: 100),
            food("Oats", daysAgo: 2), food("Pizza", daysAgo: 200), food("Dal", daysAgo: -1),
        ], now: now)
        let rows = try #require(await history.page(matching: "", now: now)).rows
        #expect(rows.map(\.entry.name) == ["Tea", "Oats"])
        #expect(rows.map(\.count) == [2, 1])
        #expect(rows.allSatisfy { $0.date == nil })
    }

    @Test func aFavoriteIsKnownRightAfterItChanges() throws {
        let suite = "food-history-\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = FoodStore(observesExternalChanges: false, defaults: defaults)
        let oats = food("Oats", daysAgo: 1)
        store.toggleFavorite(oats)
        #expect(store.isFavorite(food("OATS", daysAgo: 9)) && !store.isFavorite(food("Tea", daysAgo: 1)))
        #expect(FoodStore(observesExternalChanges: false, defaults: defaults).isFavorite(oats))
        store.toggleFavorite(oats)
        #expect(!store.isFavorite(oats))
    }

    /// Prints its times; the limits are only there to catch something going badly wrong.
    @Test func thirtyThousandEntriesStayFast() async throws {
        let clock = ContinuousClock()
        for (label, differentFoods) in [("usual diary", 6_000), ("all different", 30_000)] {
            let entries = (0..<30_000).map { index in
                let number = (index * 7) % differentFoods
                return food("Crème bowl \(number % (differentFoods / 4)) with rice", daysAgo: index / 15, grams: Double(50 + number))
            }
            var history = FoodHistory.recent([], now: now)
            let build = clock.measure { history = .recent(entries, now: now) }
            #expect(build < .seconds(10))
            for search in ["", "c", "creme bowl 12", "nothing like this"] {
                // Off the main actor, so the time is not that of other tests using it.
                let (page, time) = await Task.detached { [history, now] in
                    let start = clock.now
                    let page = await history.page(matching: search, now: now)
                    return (page, clock.now - start)
                }.value
                print("FoodHistory \(label): list \(build), search '\(search)' \(time), \(page?.rows.count ?? 0) rows")
                #expect(time < .seconds(3))
            }
        }
    }

    // MARK: - Helpers

    private func rows(of entries: [FoodEntry]) async throws -> [FoodHistory.Row] {
        try #require(await FoodHistory.recent(entries, now: now).page(matching: "", now: now)).rows
    }

    private func names(_ history: FoodHistory, _ search: String) async throws -> [String] {
        try #require(await history.page(matching: search, now: now)).rows.map(\.entry.name)
    }

    private func days(of row: FoodHistory.Row) -> Int {
        Calendar.current.dateComponents([.day], from: row.entry.timestamp, to: now).day ?? -1
    }

    private func food(
        _ name: String, daysAgo: Int, calories: Int = 200, grams: Double? = nil, servings: Double? = nil, id: UUID = UUID()
    ) -> FoodEntry {
        let time = Calendar.current.date(byAdding: .day, value: -daysAgo, to: now) ?? now
        return FoodEntry(
            id: id, name: name, calories: calories, protein: 10, carbs: 20, fat: 5, timestamp: time,
            source: .manual, servingSizeGrams: grams, selectedServingQuantity: servings
        )
    }
}
