import Foundation
import Testing
@testable import calorietracker

@MainActor
struct AutomaticFoodEmojiTests {
    /// A diary with its automatic emojis, and what the AI was asked.
    @MainActor
    private final class Diary {
        let suite = "AutomaticFoodEmojiTests-\(UUID().uuidString)"
        let defaults: UserDefaults
        let store: FoodStore
        var emojis: AutomaticFoodEmoji!
        var asked: [String] = []
        var healthWrites = 0

        init(timeout: Duration = .seconds(5), answer: @escaping (Diary) async throws -> String) {
            defaults = UserDefaults(suiteName: suite)!
            store = FoodStore(observesExternalChanges: false, defaults: defaults)
            emojis = AutomaticFoodEmoji(store: store, defaults: defaults, language: "en", timeout: timeout) { [weak self] name in
                guard let self else { throw CancellationError() }
                asked.append(name)
                return try await answer(self)
            }
            store.onFoodLogged = { [weak self] in self?.emojis.entryLogged($0) }
            store.onEntryUpdated = { [weak self] _ in self?.healthWrites += 1 }
        }

        func log(_ name: String, emoji: String? = "🏷️", source: FoodSource = .barcode, photo: Bool = false) -> UUID {
            var entry = FoodEntry(name: name, calories: 100, protein: 1, carbs: 2, fat: 3, emoji: emoji, source: source)
            if photo { entry.imageFilename = "photo.jpg" }
            #expect(store.addEntry(entry))
            return entry.id
        }

        func emoji(of id: UUID) -> String? { store.entries.first { $0.id == id }?.emoji }

        deinit { UserDefaults.standard.removePersistentDomain(forName: suite) }
    }

    @Test func theAnswerArrivesAfterTheFoodWasSaved() async throws {
        let diary = Diary { _ in " 🥨\n" }
        let id = diary.log("Mystery snack")
        let saved = try #require(diary.store.entries.first)
        #expect(saved.emoji == "🏷️")
        await diary.emojis.pending?.value

        #expect(diary.emoji(of: id) == "🥨")
        #expect(diary.store.entries.first?.timestamp == saved.timestamp)
        #expect(diary.healthWrites == 0, "an emoji is not an edit")
        #expect(FoodStore(observesExternalChanges: false, defaults: diary.defaults).entries.first?.emoji == "🥨")
    }

    @Test func theDiaryIsAskedBeforeTheAI() async {
        let diary = Diary { _ in "🥨" }
        _ = diary.log("Oat Drink", emoji: "🌾", source: .textInput)
        let id = diary.log("oat drink", emoji: nil, source: .manual)
        await diary.emojis.pending?.value
        #expect(diary.emoji(of: id) == "🌾")
        #expect(diary.asked.isEmpty)
    }

    @Test(arguments: ["🍎🍏", "An apple 🍎", "", "🏷️"])
    func aWrongAnswerLeavesItToTheWordList(answer: String) async {
        let diary = Diary { _ in answer }
        let known = diary.log("Banana")
        let unknown = diary.log("Xylitol")
        await diary.emojis.pending?.value
        #expect(diary.emoji(of: known) == "🍌")
        #expect(diary.emoji(of: unknown) == "🏷️")
        #expect(diary.asked == ["Banana", "Xylitol"], "one try each")
    }

    @Test func aFailedOrSlowAILeavesItToTheWordList() async {
        let failing = Diary { _ in throw URLError(.notConnectedToInternet) }
        let slow = Diary(timeout: .milliseconds(50)) { _ in
            try await Task.sleep(for: .seconds(60))
            return "🥨"
        }
        for diary in [failing, slow] {
            let id = diary.log("Banana")
            await diary.emojis.pending?.value
            #expect(diary.emoji(of: id) == "🍌")
        }
    }

    @Test func othersFoodsAreLeftAlone() async {
        let diary = Diary { _ in "🥨" }
        let ids = [
            diary.log("Banana", emoji: "🍩"),
            diary.log("Banana", source: .textInput),
            diary.log("Banana", photo: true),
        ]
        diary.defaults.set(false, forKey: AutomaticFoodEmoji.enabledKey)
        let off = diary.log("Banana")
        await diary.emojis.pending?.value
        #expect(ids.map(diary.emoji) == ["🍩", "🏷️", "🏷️"])
        #expect(diary.emoji(of: off) == "🏷️")
        #expect(diary.asked.isEmpty)
    }

    @Test func whatTheUserDidMeanwhileWins() async {
        let picked = Diary { diary in
            var entry = diary.store.entries[0]
            entry.emoji = "🍩"
            diary.store.updateEntry(entry)
            return "🥨"
        }
        let id = picked.log("Mystery snack")
        await picked.emojis.pending?.value
        #expect(picked.emoji(of: id) == "🍩")

        let deleted = Diary { diary in
            diary.store.deleteEntry(diary.store.entries[0])
            return "🥨"
        }
        _ = deleted.log("Mystery snack")
        await deleted.emojis.pending?.value
        #expect(deleted.store.entries.isEmpty)
    }

    @Test func aPhotoAddedWhileEditingGetsItsOwnFile() throws {
        let diary = Diary { _ in "🥨" }
        _ = diary.log("Banana", emoji: "🍌")
        var entry = diary.store.entries[0]
        entry.imageData = Data("first".utf8)
        diary.store.updateEntry(entry)
        let first = try #require(diary.store.entries[0].imageFilename)

        entry = diary.store.entries[0].removingPhotos(withIDs: Set(diary.store.entries[0].editablePhotos.map(\.id)))
        entry.imageFilename = nil
        entry.imageData = Data("second".utf8)
        diary.store.updateEntry(entry)
        let second = try #require(diary.store.entries[0].imageFilename)
        defer { FoodImageStore.shared.delete(filename: second) }

        #expect(first != second)
        #expect(FoodImageStore.shared.load(filename: first) == nil)
        #expect(FoodImageStore.shared.load(filename: second) == Data("second".utf8))
    }
}
