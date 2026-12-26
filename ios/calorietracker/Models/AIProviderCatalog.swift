import Foundation

/// The provider and model data both apps read from `ai_provider_catalog.json`; its fields are
/// explained in docs/ai-provider-refresh.md.
nonisolated struct AIProviderCatalog: Sendable {
    /// Everything in the file, including entries only Android uses.
    nonisolated struct Contents: Decodable, Sendable {
        var revision: Int?
        let chat: [Chat]
        let speech: [Speech]
    }

    nonisolated struct Chat: Decodable, Sendable {
        let id: String
        var platforms: [String]?
        var keyName: String?
        var baseURL: String?
        var photoModels: [String]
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

        /// Nil for a model that is still offered.
        func replacement(for model: String, text: Bool) -> String? {
            if photoModels.contains(model) || text && textModels?.contains(model) == true { return nil }
            return replacements?[model] ?? (text ? textReplacements : photoReplacements)?[model]
        }
    }

    nonisolated struct Speech: Decodable, Sendable {
        let id: String
        var platforms: [String]?
        let models: [String]
    }

    /// Which edition of the lists this is; a higher one is newer.
    private(set) var revision: Int
    /// iOS entries by the provider's stored raw value.
    private(set) var chat: [String: Chat]
    private(set) var speech: [String: Speech]

    init(_ contents: Contents) {
        revision = contents.revision ?? 0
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

    /// The list in use until the app is closed: the downloaded one when it is newer.
    static let shared = SimulatorTestEnvironment.isRunningTests
        ? bundled ?? lastResort
        : bundled.map(AIModelListUpdate.applySaved) ?? lastResort

    /// Keeps Gemini, the default provider, working without the file. A test holds it to the catalog.
    static let lastResort = Self(Contents(chat: [
        Chat(id: "Google Gemini", keyName: "Gemini",
             baseURL: "https://generativelanguage.googleapis.com/v1beta", photoModels: ["gemini-3.5-flash-lite"]),
    ], speech: []))
}

// MARK: - Downloaded lists

nonisolated extension AIProviderCatalog {
    enum DownloadError: Error { case tooLarge, unusable(String) }

    static let maxDownloadBytes = 256 * 1_024
    private static let efforts: Set<String> = ["none", "minimal", "low", "medium", "high", "xhigh", "max"]

    /// This list with the models of a downloaded one, or itself when that isn't newer. Throws when
    /// any part of the download can't be used. Providers and where a key is sent never change.
    func updated(with data: Data) throws -> Self {
        guard data.count <= Self.maxDownloadBytes else { throw DownloadError.tooLarge }
        let contents = try JSONDecoder().decode(Contents.self, from: data)
        guard let newRevision = contents.revision else { throw DownloadError.unusable("revision") }
        guard newRevision > revision else { return self }

        let download = Self(contents)
        var result = self
        result.revision = newRevision
        for (id, own) in chat where !Self.isLocal(id) {
            guard var entry = download.chat[id] else { continue }
            guard entry.isUsable(insteadOf: own) else { throw DownloadError.unusable(id) }
            entry.platforms = own.platforms
            entry.keyName = own.keyName
            entry.baseURL = own.baseURL
            result.chat[id] = entry
        }
        for (id, own) in speech where !Self.isLocal(id) {
            guard var entry = download.speech[id] else { continue }
            guard own.models.isEmpty || !entry.models.isEmpty, entry.models.allSatisfy(Self.isModelName) else {
                throw DownloadError.unusable(id)
            }
            entry.platforms = own.platforms
            result.speech[id] = entry
        }
        return result
    }

    /// Runs on the phone or on the user's own server.
    private static func isLocal(_ id: String) -> Bool {
        ["(On-Device)", "(Local)", "(OpenAI-compatible)"].contains(where: id.hasSuffix)
    }

    fileprivate static func isModelName(_ name: String) -> Bool {
        func isPlain(_ character: Character) -> Bool { character.isASCII && (character.isLetter || character.isNumber) }
        return name.count <= 120 && name.first.map(isPlain) == true
            && name.allSatisfy { isPlain($0) || "._:/@-".contains($0) }
            && !name.contains("..") && !name.contains("//")
    }

    fileprivate static func isEffort(_ effort: String) -> Bool { efforts.contains(effort) }
}

nonisolated private extension AIProviderCatalog.Chat {
    func isUsable(insteadOf own: Self) -> Bool {
        let offered = photoModels + (textModels ?? [])
        let targets = [replacements, photoReplacements, textReplacements].flatMap { ($0 ?? [:]).values }
        let photoLimits = [maxPhotos].compactMap(\.self) + (maxPhotosByModel ?? [:]).values
        return (own.photoModels.isEmpty || !photoModels.isEmpty) && textModels?.isEmpty != true
            && offered.allSatisfy(AIProviderCatalog.isModelName) && targets.allSatisfy(offered.contains)
            && (reasoningEffort ?? [:]).values.allSatisfy(AIProviderCatalog.isEffort)
            && photoLimits.allSatisfy((1...10).contains) && maxRequestBytes.map { $0 > 0 } ?? true
    }
}
