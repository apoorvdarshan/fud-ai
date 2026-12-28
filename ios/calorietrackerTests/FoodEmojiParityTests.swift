import Foundation
import Testing
@testable import calorietracker

/// The examples in shared/food-emoji, which Android's FoodEmojiParityTest follows too.
struct FoodEmojiParityTests {
    private func examples() throws -> SharedExample { try SharedExample.load("food-emoji") }

    @Test func wordListFindsTheSharedEmojis() throws {
        for example in try examples().words.list {
            let name = example.name.string!
            let emoji = FoodEmojiList.bundled.emoji(for: name, language: example.language.string!)
            #expect(emoji == example.emoji.string, "\(name)")
        }
    }

    @Test func listedEmojisAreSingleAndDifferent() {
        let emojis = FoodEmojiList.bundled.emojis
        #expect(emojis.count >= 100)
        #expect(Set(emojis).count == emojis.count)
        for emoji in emojis { #expect(FoodEmoji.single(emoji) == emoji) }
    }

    @Test func readsEmojisOutOfText() throws {
        for example in try examples().single.list {
            #expect(FoodEmoji.single(example.text.string!) == example.emoji.string, "\(example.text.string!)")
        }
        for example in try examples().last.list {
            #expect(FoodEmoji.last(in: example.text.string!) == example.emoji.string, "\(example.text.string!)")
        }
    }

    @Test func knowsWhichFoodsHaveNoEmojiOfTheirOwn() throws {
        for example in try examples().fallback.list {
            #expect(FoodEmoji.isFallback(example.emoji.string) == example.isFallback.bool)
        }
    }

    @Test func namesInThePromptAreOneShortLine() throws {
        for example in try examples().promptName.list {
            #expect(FoodEmoji.promptName(example.name.string!) == example.prompt.string)
        }
    }

    @Test func reusesTheNewestEmojiOfTheSameName() throws {
        let used = try examples().used
        let calendar = Calendar.shared()
        let diary = used.diary.list.map {
            (name: $0.name.string!, emoji: $0.emoji.string, timestamp: calendar.sharedDate($0.at.string!))
        }
        for example in used.examples.list {
            #expect(FoodEmoji.used(for: example.name.string!, in: diary) == example.emoji.string)
        }
    }
}
