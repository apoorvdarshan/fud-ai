import Foundation

/// The provider and model data both apps read from `ai_provider_catalog.json`; its fields are
/// explained in docs/ai-provider-refresh.md.
nonisolated struct AIProviderCatalog: Sendable {
    /// Everything in the file, including entries only Android uses.
    nonisolated struct Contents: Decodable, Sendable {
        let chat: [Chat]
        let speech: [Speech]
    }

    nonisolated struct Chat: Decodable, Sendable {
        let id: String
        var platforms: [String]?
        var keyName: String?
        var baseURL: String?
        let photoModels: [String]
        var textModels: [String]?
        var retiring: [String]?
        var maxPhotos: Int?
        var maxPhotosByModel: [String: Int]?
        var maxRequestBytes: Int?
        var textOnlyModels: [String]?
        var thinkingModels: [String]?
        var reasoningEffort: [String: String]?
        var optionalReasoningModels: [String]?
        var toolsWithoutReasoning: [String]?
        var responsesForToolsPrefixes: [String]?
        var completionTokenPrefixes: [String]?
        var replacements: [String: String]?
        var photoReplacements: [String: String]?
        var textReplacements: [String: String]?

        func replacement(for model: String, text: Bool) -> String? {
            replacements?[model] ?? (text ? textReplacements : photoReplacements)?[model]
        }
    }

    nonisolated struct Speech: Decodable, Sendable {
        let id: String
        var platforms: [String]?
        let models: [String]
    }

    /// iOS entries by the provider's stored raw value.
    let chat: [String: Chat]
    let speech: [String: Speech]

    init(_ contents: Contents) {
        chat = Dictionary(
            contents.chat.filter { Self.isForIOS($0.platforms) }.map { ($0.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )
        speech = Dictionary(
            contents.speech.filter { Self.isForIOS($0.platforms) }.map { ($0.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )
    }

    static func isForIOS(_ platforms: [String]?) -> Bool { platforms?.contains("ios") ?? true }

    static func contents(bundle: Bundle = .main) throws -> Contents {
        guard let url = bundle.url(forResource: "ai_provider_catalog", withExtension: "json") else {
            throw CocoaError(.fileNoSuchFile)
        }
        return try JSONDecoder().decode(Contents.self, from: Data(contentsOf: url))
    }

    /// Nil only if the file inside the signed app can't be read. Settings then keep what the user
    /// saved instead of resetting providers that merely look unavailable.
    static let bundled = (try? contents()).map(Self.init)

    static let shared = bundled ?? lastResort

    /// Keeps Gemini, the default provider, working without the file. A test holds it to the catalog.
    static let lastResort = Self(Contents(chat: [
        Chat(id: "Google Gemini", keyName: "Gemini",
             baseURL: "https://generativelanguage.googleapis.com/v1beta", photoModels: ["gemini-3.5-flash-lite"]),
    ], speech: []))
}
