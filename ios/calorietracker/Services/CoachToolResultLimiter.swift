import Foundation

/// Shrinks a Coach tool result (a JSON object) to a length hosted AI and Live Voice accept; the
/// server refuses a longer one. The largest list (food entries, say) keeps its first items and the
/// result is marked `truncated`, so the model can ask for fewer days. Android's `ToolResultLimiter`
/// does the same.
nonisolated enum CoachToolResultLimiter {
    /// The server takes 64 KB.
    static let maximumLength = 60_000

    private static let note = "Result trimmed to fit. Ask for a narrower date range to see the rest."

    static func fit(_ json: String, maximum: Int = maximumLength) -> String {
        guard json.utf16.count > maximum else { return json }
        guard let result = (try? JSONSerialization.jsonObject(with: Data(json.utf8))) as? [String: Any],
              let (key, items) = result.compactMapValues({ $0 as? [Any] })
                .max(by: { text($0.value).utf16.count < text($1.value).utf16.count })
        else { return tooLarge }

        func trimmed(keeping count: Int) -> String {
            var smaller = result
            smaller[key] = Array(items.prefix(count))
            smaller["truncated"] = true
            smaller["omitted_items"] = items.count - count
            smaller["note"] = note
            return text(smaller)
        }

        // The most items that fit.
        var low = 0, high = items.count - 1
        var best: String?
        while low <= high {
            let middle = (low + high) / 2
            let candidate = trimmed(keeping: middle)
            if candidate.utf16.count <= maximum {
                best = candidate
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return best ?? tooLarge
    }

    private static var tooLarge: String { text(["error": "result_too_large", "note": note]) }

    private static func text(_ value: Any) -> String {
        (try? JSONSerialization.data(withJSONObject: value, options: .sortedKeys))
            .map { String(decoding: $0, as: UTF8.self) } ?? "{}"
    }
}
