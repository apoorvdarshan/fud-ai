import Foundation
import Testing
@testable import calorietracker

/// Meta and Z.ai requests, and the models that always think: they get low effort and room to answer.
/// Requests go to `.test` hosts that only this suite's protocol answers.
@Suite(.serialized)
@MainActor
struct ThinkingModelRequestTests {
    private let answerTokens = AIProviderSettings.maxResponseTokens
    private let headroom = GeminiRequestConfiguration.thinkingHeadroomTokens
    private let ownFormat: [(provider: AIProvider, limitKey: String)] = [(.meta, "max_completion_tokens"), (.zai, "max_tokens")]

    @Test func metaAndZaiAreOrdinaryKeyProvidersWithTheirCheapestPhotoModelFirst() {
        #expect(AIProvider.meta.baseURL == "https://api.meta.ai/v1")
        #expect(AIProvider.zai.baseURL == "https://api.z.ai/api/paas/v4")
        #expect(AIProvider.meta.models == ["muse-ember-1.1", "muse-spark-1.3", "muse-wonder-1.0"])
        #expect(AIProvider.zai.models == ["glm-5.3-flash", "glm-5.4"])
        #expect(AIProvider.meta.apiKeyBrandName == "Meta")
        #expect(AIProvider.zai.apiKeyBrandName == "Z.ai")
        for provider in [AIProvider.meta, .zai] {
            #expect(provider.apiFormat == .openaiCompatible)
            #expect(provider.requiresAPIKey)
            #expect(provider.textModels == provider.models)
        }
    }

    @Test func everyThinkingModelIsOfferedAndAsksForLittleThinking() {
        for provider in AIProvider.allCases {
            for model in provider.catalog?.thinkingModels ?? [] {
                #expect(provider.models.contains(model), "\(provider.rawValue): \(model)")
                // The older Claude ones keep their own effort.
                let effort = provider.catalog?.reasoningEffort?[model]
                #expect(effort == "low" || provider == .anthropic && effort == nil, "\(provider.rawValue): \(model)")
            }
        }
    }

    @Test func textAndPhotoRequestsReachTheProviderAsItExpects() async throws {
        let reply = #"{"choices":[{"finish_reason":"stop","message":{"role":"assistant","reasoning_content":"Easy.","content":"OK"}}]}"#
        for (provider, limitKey) in ownFormat {
            for photo in [false, true] {
                let requests = try await capture([reply]) { base in
                    try await GeminiService.testConnection(
                        .init(provider: provider, model: provider.defaultModel, baseURL: base, apiKey: "test-key"), photo: photo
                    )
                }
                let request = try #require(requests.first)
                #expect(request.path == "/v1/chat/completions")
                #expect(request.authorization == "Bearer test-key")
                #expect(Set(request.body.keys) == ["model", "messages", limitKey, "reasoning_effort"])
                #expect(request.body["model"] as? String == provider.defaultModel)
                #expect(request.body[limitKey] as? Int == answerTokens + headroom)
                #expect(request.body["reasoning_effort"] as? String == "low")
                let content = try #require((request.body["messages"] as? [[String: Any]])?.last?["content"] as? [[String: Any]])
                #expect(content.compactMap { $0["type"] as? String } == (photo ? ["image_url", "text"] : ["text"]))
                if photo {
                    let url = try #require((content[0]["image_url"] as? [String: String])?["url"])
                    #expect(url.hasPrefix("data:image/jpeg;base64,"))
                }
            }
        }
    }

    @Test func coachSendsItsToolsAndReturnsTheThinkingWithTheResults() async throws {
        let toolCall = #"""
        {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"reasoning_content":"I need the weights.",
        "tool_calls":[{"id":"call_1","type":"function","function":{"name":"get_weight_history","arguments":"{}"}}]}}]}
        """#
        let answer = #"{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"No weights yet."}}]}"#
        for (provider, limitKey) in ownFormat {
            var reply = ""
            let requests = try await capture([toolCall, answer]) { base in
                reply = try await ChatService.callOpenAICompatible(
                    baseURL: base, model: provider.defaultModel, apiKey: "test-key", systemPrompt: "Coach", history: [],
                    newUserMessage: "How is my weight?", imageData: nil, provider: provider,
                    tools: CoachTools(weights: [], bodyFats: [], foods: [])
                )
            }
            #expect(reply == "No weights yet.")
            #expect(requests.count == 2)
            for request in requests {
                #expect(request.authorization == "Bearer test-key")
                #expect((request.body["tools"] as? [[String: Any]])?.isEmpty == false)
                // The only choice both accept.
                #expect(request.body["tool_choice"] as? String == "auto")
                #expect(request.body[limitKey] as? Int == answerTokens + headroom)
                #expect(request.body["reasoning_effort"] as? String == "low")
            }
            let messages = try #require(requests.last?.body["messages"] as? [[String: Any]])
            #expect(messages.compactMap { $0["role"] as? String } == ["system", "user", "assistant", "tool"])
            #expect(messages[2]["reasoning_content"] as? String == "I need the weights.")
            #expect(messages[3]["tool_call_id"] as? String == "call_1")
        }
    }

    @Test func providerErrorsKeepTheirKind() async {
        let failures: [(AIProvider, Int, String, AIErrorKind)] = [
            (.meta, 401, #"{"error":{"message":"Invalid API key","type":"authentication_error","code":"invalid_api_key"}}"#, .keyRejected),
            (.meta, 402, #"{"error":{"message":"Billing","type":"billing_error"}}"#, .credits),
            (.meta, 404, #"{"error":{"message":"No such model","code":"model_not_found"}}"#, .modelUnavailable),
            (.zai, 401, #"{"error":{"code":"1000","message":"Authentication Failed"}}"#, .keyRejected),
        ]
        for (provider, status, body, kind) in failures {
            do {
                _ = try await capture([body], status: status) { base in
                    try await GeminiService.testConnection(
                        .init(provider: provider, model: provider.defaultModel, baseURL: base, apiKey: "bad-key"), photo: false
                    )
                }
                Issue.record("Expected request failure")
            } catch {
                #expect(GeminiService.analysisErrorMessage(error) == kind.message)
            }
        }
    }

    @Test func claudeModelsThatAlwaysThinkGetEffortAndHeadroom() async throws {
        let reply = #"{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":""},{"type":"text","text":"OK"}]}"#
        for (model, thinks) in [("claude-haiku-5-5", true), ("claude-sonnet-5-6", true), ("claude-opus-5-6", true), ("claude-sonnet-5", false)] {
            let requests = try await capture([reply]) { base in
                try await GeminiService.testConnection(.init(provider: .anthropic, model: model, baseURL: base, apiKey: "test-key"), photo: true)
            }
            let body = try #require(requests.first?.body)
            #expect(body["max_tokens"] as? Int == (thinks ? answerTokens + headroom : answerTokens))
            #expect((body["output_config"] as? [String: String])?["effort"] == (thinks ? "low" : nil))
        }
    }

    @Test func coachReturnsClaudesThinkingUnchangedAndSendsNothingItRefuses() async throws {
        let toolCall = #"""
        {"stop_reason":"tool_use","content":[{"type":"thinking","thinking":"","signature":"c2ln/bmF0+dXJl=="},
        {"type":"tool_use","id":"toolu_1","name":"get_weight_history","input":{}}]}
        """#
        let answer = #"{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"","signature":"YQ=="},{"type":"text","text":"No weights yet."}]}"#
        for model in [AIProvider.anthropic.defaultModel, "claude-sonnet-5-6"] {
            var reply = ""
            let requests = try await capture([toolCall, answer]) { base in
                reply = try await ChatService.callAnthropic(
                    baseURL: base, model: model, apiKey: "test-key", systemPrompt: "Coach", history: [],
                    newUserMessage: "How is my weight?", imageData: nil, tools: CoachTools(weights: [], bodyFats: [], foods: [])
                )
            }
            #expect(reply == "No weights yet.")
            #expect(requests.count == 2)
            for request in requests {
                #expect(Set(request.body.keys) == ["model", "max_tokens", "system", "tools", "messages", "output_config"])
                #expect(request.body["max_tokens"] as? Int == answerTokens + headroom)
                #expect(request.body["output_config"] as? [String: String] == ["effort": "low"])
            }
            let messages = try #require(requests.last?.body["messages"] as? [[String: Any]])
            #expect(messages.compactMap { $0["role"] as? String } == ["user", "assistant", "user"])
            let content = try #require(messages[1]["content"] as? [[String: Any]])
            #expect(content.compactMap { $0["type"] as? String } == ["thinking", "tool_use"])
            #expect(content[0]["thinking"] as? String == "")
            #expect(content[0]["signature"] as? String == "c2ln/bmF0+dXJl==")
        }
    }

    @Test func openRouterTakesTheEffortInItsOwnFieldAndTheUsersChoiceWins() {
        let model = "meta/muse-ember-1.1"
        #expect(AIProvider.openrouter.openAICompatibleExtraBody(model: model).isEmpty)
        #expect(AIProvider.openrouter.outputTokenLimit(for: model, answerTokens: 1024) == 1024 + headroom)
        #expect(AIProvider.openrouter.outputTokenLimit(for: "openrouter/free", answerTokens: 1024) == 1024)
        let auto = OpenRouterReasoningEffort.auto.requestOptions(compactRetry: false, exclude: true, structuredModel: model, autoEffort: "low")
        #expect(auto?["effort"] as? String == "low")
        let high = OpenRouterReasoningEffort.high.requestOptions(compactRetry: false, exclude: true, structuredModel: model, autoEffort: "low")
        #expect(high?["effort"] as? String == "high")
    }

    /// Answers the requests made in `work` with `replies` in order and returns what was sent.
    private func capture(
        _ replies: [String], status: Int = 200, _ work: (_ baseURL: String) async throws -> Void
    ) async throws -> [CapturedRequest] {
        StubProtocol.replies = replies
        StubProtocol.status = status
        StubProtocol.requests = []
        URLProtocol.registerClass(StubProtocol.self)
        defer { URLProtocol.unregisterClass(StubProtocol.self) }
        try await work("https://\(StubProtocol.host)/v1")
        return StubProtocol.requests
    }
}

private struct CapturedRequest {
    let path: String
    let authorization: String?
    let body: [String: Any]
}

private final class StubProtocol: URLProtocol {
    static let host = "thinking-models.test"
    static var replies: [String] = []
    static var status = 200
    static var requests: [CapturedRequest] = []

    override class func canInit(with request: URLRequest) -> Bool { request.url?.host == host }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        // URLSession hands the body over as a stream.
        var data = request.httpBody ?? Data()
        if let stream = request.httpBodyStream {
            stream.open()
            defer { stream.close() }
            var buffer = [UInt8](repeating: 0, count: 65_536)
            while case let count = stream.read(&buffer, maxLength: buffer.count), count > 0 { data.append(buffer, count: count) }
        }
        Self.requests.append(CapturedRequest(
            path: request.url?.path ?? "",
            authorization: request.value(forHTTPHeaderField: "Authorization"),
            body: (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        ))
        let reply = Self.replies.isEmpty ? "{}" : Self.replies.removeFirst()
        let response = HTTPURLResponse(url: request.url!, statusCode: Self.status, httpVersion: nil, headerFields: nil)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(reply.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}
