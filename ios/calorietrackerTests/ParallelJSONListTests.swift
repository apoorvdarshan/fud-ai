import Foundation
import Testing
@testable import calorietracker

/// A long diary is decoded and encoded in pieces. The outcome must be the plain coder's,
/// and anything unusual must be left to the plain coder.
@MainActor
struct ParallelJSONListTests {
    private nonisolated struct Row: Codable, Equatable, Sendable {
        var id: Int
        var text: String
        var tags: [[String]]
    }

    private let rows = (0..<41).map { id in
        Row(id: id,
            text: ["say \"hi\", [ok]", "back\\slash\\", "}],{", "\\\"", "naïve 日本 🍜", ""][id % 6] + "\n\(id)",
            tags: id.isMultiple(of: 3) ? [] : [["a,b", "]"], [], ["{\"x\":[1]}"]])
    }

    @Test(arguments: [1, 7, 90, 1_000])
    func decodesTheSameListInTheSameOrder(chunkBytes: Int) throws {
        let compact = try JSONEncoder().encode(rows)
        #expect(ParallelJSONList.decode(Row.self, from: compact, chunkBytes: chunkBytes) == rows)

        let encoder = JSONEncoder()
        encoder.outputFormatting = .prettyPrinted
        #expect(ParallelJSONList.decode(Row.self, from: try encoder.encode(rows), chunkBytes: chunkBytes) == rows)
    }

    @Test(arguments: [
        "[]", " [ ] ", "[1,2,3]\n ", "[1,2,3] x", "[1,2,3]]", "[1,2,3],[4]", "[1,2,3", "1,2,3]", "{\"a\":1}", "",
        "[1,2,]", "[,1,2]", "[1,,2]", "[1 2,3]", "[1,\"two\",3]", "[1,[2],3]", "[1,{]},3]", "[1,\"2]",
    ])
    func leavesEverythingElseToThePlainDecoder(json: String) {
        let data = Data(json.utf8)
        let plain = try? JSONDecoder().decode([Int].self, from: data)
        let parallel = ParallelJSONList.decode(Int.self, from: data, chunkBytes: 1)
        #expect(parallel == nil || parallel == plain)
        #expect((parallel ?? plain) == plain)
    }

    @Test(arguments: [1, 2, 40, 41, 100])
    func encodesTheSameList(chunkCount: Int) throws {
        guard let data = ParallelJSONList.encode(rows, chunkCount: chunkCount) else {
            #expect(chunkCount >= rows.count, "only a list that fits one piece is left to the plain encoder")
            return
        }
        #expect(try JSONDecoder().decode([Row].self, from: data) == rows)
        #expect(ParallelJSONList.encode([Row](), chunkCount: chunkCount) == nil)
    }

    @Test func aValueThatCannotBeEncodedFailsTheWholeList() {
        #expect(ParallelJSONList.encode([1.0, 2.0, .nan, 4.0], chunkCount: 1) == nil)
    }

    // MARK: - The diary

    @Test func aLongDiarySurvivesSavingAndLoading() throws {
        try withDefaults { defaults, backups in
            let diary = longDiary()
            let store = FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            store.replaceAllEntries(diary)
            #expect(store.addEntry(entry(9_999)))

            let stored = try #require(defaults.data(forKey: FoodStore.storageKey))
            #expect(stored.count > 256 * 1024, "long enough to be split")
            let plain = try JSONDecoder().decode([FoodEntry].self, from: stored)
            let reloaded = FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            #expect(try canonical(reloaded.entries) == canonical(diary + [store.entries.last!]))
            #expect(try canonical(reloaded.entries) == canonical(plain))
            #expect(reloaded.droppedEntriesOnLoad == 0)
            #expect(reloaded.corruptBlobBackups.isEmpty)
        }
    }

    @Test func oneBrokenRowInALongDiaryLosesOnlyThatRow() throws {
        try withDefaults { defaults, backups in
            let diary = longDiary()
            var json = try String(decoding: JSONEncoder().encode(diary), as: UTF8.self)
            let broken = diary[700].id.uuidString
            json = json.replacingOccurrences(of: broken, with: "not an id")
            let raw = Data(json.utf8)
            defaults.set(raw, forKey: FoodStore.storageKey)

            let store = FoodStore(observesExternalChanges: false, defaults: defaults, corruptBackupDirectory: backups)
            #expect(store.entries.map(\.id) == diary.map(\.id).filter { $0.uuidString != broken })
            #expect(store.droppedEntriesOnLoad == 1)
            let backup = try #require(store.corruptBlobBackups.first)
            #expect(try Data(contentsOf: backup.url) == raw)
        }
    }

    private func longDiary() -> [FoodEntry] { (0..<1_500).map(entry) }

    private func entry(_ index: Int) -> FoodEntry {
        FoodEntry(
            name: "Meal \(index) \"special\"", calories: index, protein: 1.5, carbs: 20, fat: 0.1,
            timestamp: Date(timeIntervalSince1970: 1_700_000_000 + Double(index) * 3_600),
            source: .manual, mealType: MealType.allCases[index % 5], fiber: 2.25,
            servingUnitOptions: [ServingUnitOption(unit: "bowl", gramsPerUnit: 250)],
            customNote: "Notes with [brackets], {braces} and a \\ backslash",
            ingredients: [MealIngredient(name: "Rice, \"white\"", grams: 100, calories: 130, protein: 2.7, carbs: 28, fat: 0.3)]
        )
    }

    private func canonical(_ entries: [FoodEntry]) throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        return try encoder.encode(entries)
    }

    private func withDefaults(_ body: (UserDefaults, URL) throws -> Void) throws {
        let suite = "ParallelJSONListTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        let backups = FileManager.default.temporaryDirectory.appendingPathComponent(suite, isDirectory: true)
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: backups)
        }
        try body(defaults, backups)
    }
}
