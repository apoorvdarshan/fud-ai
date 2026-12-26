import Foundation

/// What an AI provider says about a request it turned down. ProviderReason.kt has the same rules.
nonisolated enum ProviderReason {
    private static let maxLength = 140
    private static let hidden = "•••"

    /// Header values that are no secret, so they may stay in a reason.
    private static let publicHeaders: Set<String> = [
        "host", "content-type", "content-length", "accept-encoding", "connection", "user-agent",
        "http-referer", "x-title", "anthropic-version",
    ]

    /// Keys the way providers repeat them: with a known start, partly starred out, or one long run.
    private static let keys =
        #"\S*\*{3,}\S*|\b(?:(?:sk|pk|rk|gsk|hf|xai|fw|csk|nvapi)[-_]|AIza|eyJ)[\w.-]{8,}|[A-Za-z0-9]{24,}"#

    /// The provider's words as they are, for finding out what went wrong. Never show these.
    static func message(from data: Data) -> String? {
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        // Next to a `message`, a plain `error` is often no more than "Forbidden".
        return words(json["error"] as? [String: Any]) ?? words(json["message"]) ?? words(json["detail"]) ?? words(json["error"])
    }

    /// The same words in one or two lines, without anything that was sent in the headers.
    static func shown(_ message: String?, sent: [String: String]) -> String? {
        guard let message else { return nil }
        var text = hiding(sent, in: message)
            .replacingOccurrences(of: #"[\p{Cc}\p{Cf}\s]+"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: keys, with: hidden, options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        while text.hasSuffix(".") { text.removeLast() }
        if text.count > maxLength {
            let start = text.prefix(maxLength)
            text = (start.lastIndex(of: " ").map { start[..<$0] } ?? start).trimmingCharacters(in: .whitespaces) + "…"
        }
        return text.isEmpty ? nil : text
    }

    /// Takes the values of the sent headers, such as the key, out of a text.
    static func hiding(_ sent: [String: String], in text: String) -> String {
        var secrets: [String] = []
        for (name, value) in sent where !publicHeaders.contains(name.lowercased()) {
            secrets += [value] + value.components(separatedBy: " ")
        }
        secrets = secrets.filter { $0.count >= 4 && $0.lowercased() != "bearer" }.sorted { $0.count > $1.count }
        var text = text
        for secret in secrets { text = text.replacingOccurrences(of: secret, with: hidden) }
        return text
    }

    /// `error` or `detail` can be the text itself, an object with a message, or a list of those.
    private static func words(_ node: Any?) -> String? {
        switch node {
        case let text as String: text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : text
        case let object as [String: Any]: words(object["message"]) ?? words(object["msg"])
        case let list as [Any]: words(list.first)
        default: nil
        }
    }
}
