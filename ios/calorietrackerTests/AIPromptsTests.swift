import Foundation
import Testing
@testable import calorietracker

/// Android's AiPromptsTest compares the same templates with the same examples.
@MainActor
struct AIPromptsTests {
    private static let repository = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

    private static func templates() throws -> AIPromptTemplates {
        let url = repository.appendingPathComponent("ios/calorietracker/Resources/SharedAI/ai_prompts.json")
        return try #require(AIPromptTemplates(json: Data(contentsOf: url)))
    }

    @Test func everyBundledTemplateMatchesTheSharedExamples() throws {
        let url = Self.repository.appendingPathComponent("shared/ai-prompts/examples.json")
        let document = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any]
        let cases = try #require(document?["cases"] as? [[String: Any]])
        #expect(Set(cases.compactMap { $0["template"] as? String }) == (try Self.templates().names))
        for example in cases {
            let name = try #require(example["template"] as? String)
            let values = try #require(example["values"] as? [String: String])
            let expected = try #require(example["expected"] as? [String]).joined(separator: "\n")
            #expect(AIPrompts.text(name, values) == expected, "\(name)")
        }
    }

    @Test func mistakesAreReportedAndLeftOut() throws {
        let templates = try Self.templates()
        var problems: [String] = []
        #expect(templates.render("no.such.prompt", [:]) { problems.append($0) }.isEmpty)
        #expect(templates.render("food.note", [:]) { problems.append($0) }.hasPrefix("Additional context"))
        _ = templates.render("food.note", ["description": "No sauce", "extra": "unused"]) { problems.append($0) }
        #expect(problems == [
            "No AI prompt named no.such.prompt",
            "food.note needs a value for description",
            "food.note has no slot for extra",
        ])
    }
}
