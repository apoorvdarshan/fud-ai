import Foundation
import Testing
@testable import calorietracker

struct AIErrorMessagesTests {
    @Test func mapsStatusesAndCreditMarkers() {
        for marker in ["API key not valid", "API_KEY_INVALID", "API key expired", "API_KEY_EXPIRED"] {
            #expect(AIErrorKind.classify(status: 400, raw: marker) == .keyRejected)
        }
        #expect(AIErrorKind.classify(status: 401, raw: "") == .keyRejected)
        #expect(AIErrorKind.classify(status: 403, raw: "") == .keyRejected)
        #expect(AIErrorKind.classify(status: 402, raw: "") == .credits)
        #expect(AIErrorKind.classify(status: 400, raw: "Credit balance is too low") == .credits)
        #expect(AIErrorKind.classify(status: 400, raw: "INSUFFICIENT CREDITS") == .credits)
        // Z.ai answers 429 when the account has no balance left.
        #expect(AIErrorKind.classify(status: 429, raw: "Insufficient balance or no resource package. Please recharge.") == .credits)
        #expect(AIErrorKind.classify(status: 404, raw: "unknown endpoint") == .modelUnavailable)
        #expect(AIErrorKind.classify(status: 429, raw: "too many requests") == .rateLimited)
        for status in [503, 529] { #expect(AIErrorKind.classify(status: status, raw: "") == .overloaded) }
    }

    @Test func onlyAProblemWithTheKeyItselfCountsAsARejectedKey() {
        func kind(_ status: Int, _ body: String) -> AIErrorKind {
            let message = ProviderReason.message(from: Data(body.utf8))
            return .classify(status: status, raw: [message, body].compactMap { $0 }.joined(separator: "\n"), message: message)
        }
        for (status, body) in [
            (401, #"{"detail":"Invalid API Key"}"#),
            (401, #"{"message":"Unauthorized"}"#),
            (401, #"{"error":{"message":"Incorrect API key provided: sk-ab***yz."}}"#),
            (401, #"{"error":{"message":"Invalid API key for this project."}}"#),
            (403, #"{"error":{"message":"API key not valid. Please pass a valid API key."}}"#),
        ] { #expect(kind(status, body) == .keyRejected, "\(body)") }
        for (status, body) in [
            (403, #"{"object":"error","message":"This model is not available in your subscription tier","type":"tier_not_allowed"}"#),
            (403, #"{"message":"Organization is inactive."}"#),
            (403, "<html>Forbidden</html>"),
            (401, #"{"error":{"message":"Your organization has no access to model x."}}"#),
        ] { #expect(kind(status, body) == .accessRefused, "\(body)") }
    }

    @Test func aReasonIsShortAndNeverRepeatsWhatWasSent() {
        let sent = ["Authorization": "Bearer my-own-key", "X-Team": "blue team", "Content-Type": "application/json"]
        func shown(_ text: String) -> String? { ProviderReason.shown(text, sent: sent) }
        #expect(shown(" Not in\n your plan. ") == "Not in your plan")
        #expect(shown("my-own-key has no access, blue team") == "••• has no access, •••")
        #expect(shown("Key sk-abcdef1234567890 is off") == "Key ••• is off")
        #expect(shown("Send application/json") == "Send application/json")
        #expect((shown(String(repeating: "word ", count: 100)) ?? "").count <= 141)
        #expect(shown("  ") == nil)
        #expect(ProviderReason.message(from: Data("<html>Forbidden</html>".utf8)) == nil)
        #expect(ProviderReason.message(from: Data(#"{"error":"Forbidden","message":"Not here"}"#.utf8)) == "Not here")
        #expect(ProviderReason.message(from: Data(#"{"detail":[{"loc":["body"],"msg":"Field required"}]}"#.utf8)) == "Field required")
    }

    @Test func quotaDoesNotMeanOutOfCredits() {
        #expect(AIErrorKind.classify(status: 429, raw: "daily quota exceeded") == .dailyQuota)
        #expect(AIErrorKind.classify(status: 429, raw: #"{"error":{"message":"Resource exhausted","details":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}}"#) == .dailyQuota)
        #expect(AIErrorKind.classify(status: 429, raw: "quota exceeded") == .quota)
        #expect(AIErrorKind.classify(status: 429, raw: "insufficient_quota") == .quota)
    }

    @Test func networkFailuresHaveDistinctGuidance() {
        #expect(AIErrorKind.network(URLError(.timedOut)) == .timeout)
        #expect(AIErrorKind.network(URLError(.notConnectedToInternet)) == .offline)
        #expect(AIErrorKind.network(URLError(.cannotConnectToHost)) == .connection)
        #expect(AIErrorKind.network(NSError(domain: "private transport", code: 1)) == .connection)
    }

    @Test func unknownProviderTextStaysOutOfMessages() {
        for status in [400, 418, 500] {
            #expect(AIErrorKind.classify(status: status, raw: "sensitive provider text") == .generic)
        }
        for kind in AIErrorKind.allCases { #expect(!kind.message.isEmpty) }
    }

    @Test func combinedFailureNamesBothProviders() {
        let error = AnalysisFallbackError(primaryName: "Gemini", fallbackName: "OpenRouter", detail: AIErrorKind.credits.message)
        #expect(error.localizedDescription.contains("Gemini"))
        #expect(error.localizedDescription.contains("OpenRouter"))
        #expect(error.localizedDescription.contains(AIErrorKind.credits.message))
    }
}
