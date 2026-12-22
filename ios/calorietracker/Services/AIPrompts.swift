import Foundation
import os

nonisolated private let logger = Logger(subsystem: "com.apoorvdarshan.calorietracker", category: "AIPrompts")

/// The AI wording both apps share, from the bundled `ai_prompts.json`. The format is in
/// `shared/ai-prompts/README.md`; Android's `AiPrompts` reads the same file.
nonisolated enum AIPrompts {
    /// Read once, on first use, from any thread.
    private static let bundled: AIPromptTemplates? = {
        guard let url = Bundle.main.url(forResource: "ai_prompts", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return nil }
        return AIPromptTemplates(json: data)
    }()

    /// A wrong name or value stops a debug build and the tests. A release build logs it and
    /// leaves that part out, because a prompt must never crash the app.
    static func text(_ name: String, _ values: [String: String] = [:]) -> String {
        guard let bundled else {
            report("ai_prompts.json could not be read")
            return ""
        }
        return bundled.render(name, values, problem: report)
    }

    /// The parts of a prompt with a blank line between them; nil parts do not apply.
    static func joined(_ parts: String?...) -> String {
        parts.compactMap { $0 }.joined(separator: "\n\n")
    }

    private static func report(_ problem: String) {
        logger.error("\(problem, privacy: .public)")
        assertionFailure(problem)
    }
}

nonisolated struct AIPromptTemplates: Sendable {
    private let templates: [String: String]

    var names: Set<String> { Set(templates.keys) }

    init?(json: Data) {
        guard let root = try? JSONSerialization.jsonObject(with: json) as? [String: Any],
              let lines = root["templates"] as? [String: [String]], !lines.isEmpty else { return nil }
        templates = lines.mapValues { $0.joined(separator: "\n") }
    }

    func render(_ name: String, _ values: [String: String], problem: (String) -> Void) -> String {
        var unused = Set(values.keys)
        let text = fill(name, values, &unused, problem)
        if !unused.isEmpty { problem("\(name) has no slot for \(unused.sorted().joined(separator: ", "))") }
        return text
    }

    /// Goes through the template once and appends values as they are, so text the user
    /// typed is never searched for slots.
    private func fill(
        _ name: String,
        _ values: [String: String],
        _ unused: inout Set<String>,
        _ problem: (String) -> Void
    ) -> String {
        guard let template = templates[name] else {
            problem("No AI prompt named \(name)")
            return ""
        }
        var result = ""
        var rest = template[...]
        while let open = rest.range(of: "{{", options: .literal),
              let close = rest.range(of: "}}", options: .literal, range: open.upperBound..<rest.endIndex) {
            result += rest[..<open.lowerBound]
            let slot = rest[open.upperBound..<close.lowerBound]
            if slot.hasPrefix(">") {
                result += fill(slot.dropFirst().trimmingCharacters(in: .whitespaces), values, &unused, problem)
            } else if let value = values[String(slot)] {
                result += value
                unused.remove(String(slot))
            } else {
                problem("\(name) needs a value for \(slot)")
            }
            rest = rest[close.upperBound...]
        }
        return result + rest
    }
}
