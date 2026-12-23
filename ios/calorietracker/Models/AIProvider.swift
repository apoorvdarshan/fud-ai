import Foundation

enum AIProvider: String, CaseIterable, Codable, Identifiable {
    case appleIntelligence = "Apple Intelligence (On-Device)"
    case gemma4Local = "Gemma 4 E2B (On-Device)"
    case gemma4E4BLocal = "Gemma 4 E4B (On-Device)"
    case gemini = "Google Gemini"
    case openai = "OpenAI"
    case anthropic = "Anthropic Claude"
    case xai = "xAI Grok"
    case meta = "Meta Muse"
    case openrouter = "OpenRouter"
    case togetherai = "Together AI"
    case groq = "Groq"
    case huggingface = "Hugging Face"
    case fireworks = "Fireworks AI"
    case deepinfra = "DeepInfra"
    case mistral = "Mistral"
    case deepseek = "DeepSeek"
    case qwen = "Alibaba Qwen"
    case zai = "Z.ai GLM"
    case cerebras = "Cerebras"
    case ollama = "Ollama (Local)"
    case customOpenAI = "Custom (OpenAI-compatible)"

    var id: String { rawValue }

    /// The app's normal multi-photo meal limit.
    static let defaultMealPhotoLimit = 10

    /// This provider's entry in the catalog both apps share.
    var catalog: AIProviderCatalog.Chat? { AIProviderCatalog.shared.chat[rawValue] }

    /// Matches every variant of a model, such as OpenRouter's `:free`.
    static func isKnownTextOnlyModel(provider: AIProvider, model: String) -> Bool {
        provider.catalog?.textOnlyModels?.contains(String(model.prefix(while: { $0 != ":" }))) ?? false
    }

    /// Photos one request to this model accepts; nil takes the full selection.
    static func requestImageLimit(provider: AIProvider, model: String) -> Int? {
        provider.catalog?.maxPhotosByModel?[model] ?? provider.catalog?.maxPhotos
    }

    var displayName: String {
        switch self {
        case .appleIntelligence: String(localized: "Apple Intelligence (On-Device)")
        case .gemma4Local:
            LocalModelStrings.text(
                "gemma.providerName",
                defaultValue: "Gemma 4 E2B (On-Device)"
            )
        case .gemma4E4BLocal: String(localized: "Gemma 4 E4B (On-Device)")
        case .ollama: String(localized: "Ollama (Local)")
        case .customOpenAI: String(localized: "Custom (OpenAI-compatible)")
        default: rawValue
        }
    }

    var logoAssetName: String? {
        switch self {
        case .appleIntelligence, .gemma4Local, .gemma4E4BLocal, .customOpenAI: nil
        case .gemini: "provider_gemini"
        case .openai: "provider_openai"
        case .anthropic: "provider_anthropic"
        case .xai: "provider_xai"
        case .meta: "provider_meta"
        case .openrouter: "provider_openrouter"
        case .togetherai: "provider_together"
        case .groq: "provider_groq"
        case .huggingface: "provider_huggingface"
        case .fireworks: "provider_fireworks"
        case .deepinfra: "provider_deepinfra"
        case .mistral: "provider_mistral"
        case .deepseek: "provider_deepseek"
        case .qwen: "provider_qwen"
        case .zai: "provider_zai"
        case .cerebras: "provider_cerebras"
        case .ollama: "provider_ollama"
        }
    }

    var fallbackSystemImage: String {
        switch self {
        case .appleIntelligence: "apple.logo"
        case .gemma4Local, .gemma4E4BLocal: "cpu"
        case .customOpenAI: "wrench.and.screwdriver.fill"
        default: "sparkles"
        }
    }

    var baseURL: String { catalog?.baseURL ?? "" }

    var defaultModel: String {
        models.first ?? ""
    }

    var defaultTextModel: String {
        textModels.first ?? defaultModel
    }

    /// Providers with a photo/label preset or an explicit custom endpoint.
    static var visionProviders: [AIProvider] {
        allCases.filter { $0.supportsVision && $0.isAvailableOnCurrentDevice }
    }

    static var textProviders: [AIProvider] {
        allCases.filter {
            ($0.isAvailableOnCurrentDevice && !$0.textModels.isEmpty) || $0.requiresCustomModelName
        }
    }

    var isAvailableOnCurrentDevice: Bool {
        localGemmaVariant.map(Gemma4LocalModelManager.isCurrentDeviceSelectable) ?? true
    }

    var localGemmaVariant: Gemma4LocalModelManager.Variant? {
        switch self {
        case .gemma4Local: .e2b
        case .gemma4E4BLocal: .e4b
        default: nil
        }
    }

    var supportsVision: Bool {
        switch self {
        case .appleIntelligence:
            if #available(iOS 27.0, *) {
                true
            } else {
                false
            }
        default:
            !models.isEmpty || requiresCustomModelName
        }
    }

    static func normalizedModelID(_ model: String) -> String {
        switch model.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "gemini-3.1-flash-lite-preview":
            return "gemini-3.1-flash-lite"
        default:
            return model
        }
    }

    /// One-time upgrade path for older Gemini presets. This intentionally stays
    /// separate from normalization so users may still select supported older
    /// models after the migration has run.
    static func upgradedLegacyGeminiModel(_ model: String?) -> String? {
        guard let model else { return nil }
        let normalized = normalizedModelID(model)
        guard ["gemini-2.5-pro", "gemini-2.5-flash", "gemini-3.1-flash-lite"].contains(normalized) else { return nil }
        return AIProvider.gemini.catalog?.replacement(for: normalized, text: false)
    }

    /// Provider-scoped replacements for presets removed from the current registry.
    /// Don't rewrite manually entered router or custom endpoint model IDs.
    static func upgradedLegacyModel(for provider: AIProvider, model: String?, text: Bool = false) -> String? {
        guard let model else { return nil }
        return provider.catalog?.replacement(for: normalizedModelID(model), text: text)
    }

    func supportedModelOrDefault(_ model: String?) -> String {
        guard let model else { return defaultModel }
        if supportsCustomModelName {
            return model
        }
        let normalized = Self.upgradedLegacyModel(for: self, model: model) ?? Self.normalizedModelID(model)
        return models.contains(normalized) ? normalized : defaultModel
    }

    func supportedTextModelOrDefault(_ model: String?) -> String {
        guard let model else { return defaultTextModel }
        if supportsCustomModelName {
            return model
        }
        let normalized = Self.upgradedLegacyModel(for: self, model: model, text: true) ?? Self.normalizedModelID(model)
        return textModels.contains(normalized) ? normalized : defaultTextModel
    }

    /// Public vision presets for food photos and labels, not dedicated deployments.
    var models: [String] {
        if self == .appleIntelligence, !supportsVision { return [] }
        return catalog?.photoModels ?? []
    }

    /// Text-capable presets. Existing image models remain valid for text, while
    /// providers with broader text catalogs expose those additional choices here.
    var textModels: [String] {
        catalog?.textModels ?? catalog?.photoModels ?? []
    }

    var requiresAPIKey: Bool {
        self != .ollama && self != .appleIntelligence && localGemmaVariant == nil
    }

    /// True for providers where the user supplies the base URL and model name themselves.
    var requiresCustomEndpoint: Bool {
        self == .customOpenAI
    }

    /// True for providers where the user types a free-form model name (no preset list).
    var requiresCustomModelName: Bool {
        self == .customOpenAI
    }

    /// Local and user-hosted endpoints often need substantially longer than the
    /// platform's default 60-second request timeout, especially for vision models.
    var usesConfigurableRequestTimeout: Bool {
        self == .ollama || self == .customOpenAI
    }

    /// True for providers where free-form input is allowed in addition to the preset list
    /// (e.g., OpenRouter / Hugging Face — user can pick a preset OR type any model ID).
    var supportsCustomModelName: Bool {
        self == .openrouter || self == .huggingface || self == .customOpenAI
    }

    /// API format grouping
    enum APIFormat {
        case onDevice
        case liteRTLocal
        case gemini
        case openaiCompatible
        case anthropic
    }

    var apiFormat: APIFormat {
        switch self {
        case .appleIntelligence: .onDevice
        case .gemma4Local, .gemma4E4BLocal: .liteRTLocal
        case .gemini: .gemini
        case .anthropic: .anthropic
        case .openai, .xai, .meta, .openrouter, .togetherai, .groq, .huggingface, .fireworks, .deepinfra, .mistral, .deepseek, .qwen, .zai, .cerebras, .ollama, .customOpenAI: .openaiCompatible
        }
    }

    /// True for the models that run on this iPhone (Apple Intelligence and the
    /// downloaded Gemma). Ollama is a server the user runs elsewhere.
    var runsOnDevice: Bool {
        switch apiFormat {
        case .onDevice, .liteRTLocal: true
        case .gemini, .openaiCompatible, .anthropic: false
        }
    }

    /// Short name used in “Paste X API key” hints (not the full picker label).
    var apiKeyBrandName: String { catalog?.keyName ?? "API" }

    var apiKeyPlaceholder: String {
        switch self {
        case .appleIntelligence, .gemma4Local, .gemma4E4BLocal, .ollama: String(localized: "No key needed")
        case .customOpenAI: String(localized: "API key (or anything if endpoint doesn't need one)")
        default: String(localized: "Paste \(apiKeyBrandName) API key")
        }
    }
}

extension AIProvider {
    func needsResponsesForTools(_ model: String) -> Bool {
        catalog?.responsesForToolsPrefixes?.contains(where: model.hasPrefix) ?? false
    }
    /// Qwen's hybrid models think by default, which slows replies and is refused
    /// for non-streaming requests, so their requests turn it off.
    var openAICompatibleExtraBody: [String: Any] {
        self == .qwen ? ["enable_thinking": false] : [:]
    }

    func openAICompatibleExtraBody(model: String, endpoint: URL? = nil) -> [String: Any] {
        // A custom connection to DeepSeek shares the same analysis token budget.
        if self == .deepseek || (self == .customOpenAI && endpoint?.host?.lowercased() == "api.deepseek.com") {
            return ["thinking": ["type": "disabled"]]
        }
        // OpenRouter takes the effort in its own `reasoning` object.
        if self != .openrouter, let effort = catalog?.reasoningEffort?[model] ?? (needsResponsesForTools(model) ? "low" : nil) {
            return ["reasoning_effort": effort]
        }
        return openAICompatibleExtraBody
    }

    /// Claude's own field for the same setting.
    static func anthropicExtraBody(model: String) -> [String: Any] {
        AIProvider.anthropic.catalog?.reasoningEffort?[model].map { ["output_config": ["effort": $0]] } ?? [:]
    }

    /// The token limit to send. Models that always think count it against the limit, so they
    /// get the same extra room as Gemini on top of the answer.
    func outputTokenLimit(for model: String, answerTokens: Int = AIProviderSettings.maxResponseTokens) -> Int {
        guard catalog?.thinkingModels?.contains(model) == true else { return answerTokens }
        return answerTokens + GeminiRequestConfiguration.thinkingHeadroomTokens
    }

    var compatibleRequestByteLimit: Int? { catalog?.maxRequestBytes }

    func openAICompatibleTokenLimitKey(for model: String) -> String {
        if self == .openai || self == .meta || (self == .customOpenAI && Self.usesOpenAICompletionTokenLimit(model: model)) {
            return "max_completion_tokens"
        }
        return "max_tokens"
    }

    /// GPT-6 Sol/Luna require non-reasoning mode for Chat Completions tool calls.
    func openAICompatibleToolReasoningEffort(for model: String) -> String? {
        guard self == .openai || self == .customOpenAI else { return nil }
        let normalized = Self.normalizedOpenAIModel(model)
        let withoutReasoning = AIProvider.openai.catalog?.toolsWithoutReasoning ?? []
        return withoutReasoning.contains {
            normalized == $0 || normalized.hasPrefix("\($0)-")
        } ? "none" : nil
    }

    private static func normalizedOpenAIModel(_ model: String) -> String {
        model
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .split(separator: "/")
            .last
            .map(String.init) ?? model.lowercased()
    }

    private static func usesOpenAICompletionTokenLimit(model: String) -> Bool {
        let prefixes = AIProvider.openai.catalog?.completionTokenPrefixes ?? []
        return prefixes.contains(where: normalizedOpenAIModel(model).hasPrefix)
    }
}

// MARK: - Settings Persistence

enum OpenRouterReasoningEffort: String, CaseIterable, Identifiable {
    case auto, none, minimal, low, medium, high, xhigh, max
    var id: String { rawValue }
    var title: String {
        switch self {
        case .auto: String(localized: "Default / Auto")
        case .none: String(localized: "None")
        case .minimal: String(localized: "Minimal")
        case .low: String(localized: "Low")
        case .medium: String(localized: "Medium")
        case .high: String(localized: "High")
        case .xhigh: String(localized: "Extra High")
        case .max: String(localized: "Max")
        }
    }
    /// `autoEffort` is the catalog's effort for models whose own default thinks for too long.
    func requestOptions(compactRetry: Bool, exclude: Bool, structuredModel: String? = nil, autoEffort: String? = nil) -> [String: Any]? {
        var options: [String: Any] = [:]
        if exclude || compactRetry { options["exclude"] = true }
        // Excluding reasoning only hides it from the response; it still uses output tokens.
        if let structuredModel, Self.canDisableAnalysisReasoning(structuredModel), compactRetry || self == .auto {
            options["effort"] = "none"
        }
        else if compactRetry { options["effort"] = "low" }
        else if self != .auto { options["effort"] = rawValue }
        else if let autoEffort { options["effort"] = autoEffort }
        return options.isEmpty ? nil : options
    }

    private static func canDisableAnalysisReasoning(_ model: String) -> Bool {
        model == "openrouter/free" || AIProvider.openrouter.catalog?.optionalReasoningModels?
            .contains(String(model.prefix(while: { $0 != ":" }))) ?? false
    }
}

struct AIProviderSettings {
    static var openRouterReasoningEffort: OpenRouterReasoningEffort {
        get { OpenRouterReasoningEffort(rawValue: UserDefaults.standard.string(forKey: "openRouterReasoningEffort") ?? "auto") ?? .auto }
        set { UserDefaults.standard.set(newValue.rawValue, forKey: "openRouterReasoningEffort") }
    }

    private static let providerKey = "selectedAIProvider"
    private static let modelKey = "selectedAIModel"
    private static let lastPrimaryCustomModelKey = "lastPrimaryCustomAIModel"
    static var lastCustomModel: String? { UserDefaults.standard.string(forKey: lastPrimaryCustomModelKey) }
    private static let separateTextProviderEnabledKey = "separateTextProviderEnabled"
    private static let textProviderKey = "selectedTextAIProvider"
    private static let textModelKey = "selectedTextAIModel"
    private static let apiKeyKeychainPrefix = "apikey_"
    private static let baseURLKey = "customBaseURL_"
    private static let userContextKey = "aiUserContext"
    private static let fallbackEnabledKey = "aiFallbackEnabled"
    private static let fallbackProviderKey = "selectedFallbackAIProvider"
    private static let fallbackModelKey = "selectedFallbackAIModel"
    private static let textFallbackEnabledKey = "textAIFallbackEnabled"
    private static let textFallbackProviderKey = "selectedTextFallbackAIProvider"
    private static let textFallbackModelKey = "selectedTextFallbackAIModel"
    private static let fallbackBaseURLKey = "fallbackCustomBaseURL_"
    private static let fallbackBaseURLMigrationVersionKey = "fallbackBaseURLMigrationVersion"
    private static let geminiModelMigrationVersionKey = "geminiModelMigrationVersion"
    private static let modelRegistryMigrationVersionKey = "aiModelRegistryMigrationVersion"
    private static let currentModelRegistryMigrationVersion = 5
    private static let maxResponseTokensKey = "aiMaxResponseTokens"
    private static let requestTimeoutSecondsKey = "aiRequestTimeoutSeconds"
    static let geminiTimeoutSecondsKey = "byokGeminiRequestTimeoutSeconds"

    /// The AI output-token cap sent with every request (`max_tokens` /
    /// `max_completion_tokens` / Gemini `maxOutputTokens`). Default 2048: a meal with many
    /// ingredients and every nutrient takes more than 1024. Raise it for local models whose
    /// replies get truncated.
    static var maxResponseTokens: Int {
        get {
            let v = UserDefaults.standard.integer(forKey: maxResponseTokensKey)
            return v > 0 ? v : 2048 // 0 == unset -> default
        }
        set { UserDefaults.standard.set(max(1, newValue), forKey: maxResponseTokensKey) }
    }

    /// Timeout used by local/custom AI endpoints. Cloud providers retain the
    /// standard URLSession timeout. Default 180 seconds; configurable in Settings.
    static var requestTimeoutSeconds: Int {
        get {
            let value = UserDefaults.standard.integer(forKey: requestTimeoutSecondsKey)
            return value > 0 ? min(max(value, 30), 600) : 180
        }
        set {
            UserDefaults.standard.set(min(max(newValue, 30), 600), forKey: requestTimeoutSecondsKey)
        }
    }

    static func requestTimeout(for provider: AIProvider) -> TimeInterval? {
        if provider == .gemini {
            let seconds = UserDefaults.standard.integer(forKey: geminiTimeoutSecondsKey)
            return (120...600).contains(seconds) ? TimeInterval(seconds) : nil
        }
        return provider.usesConfigurableRequestTimeout ? TimeInterval(requestTimeoutSeconds) : nil
    }

    static var selectedProvider: AIProvider {
        get {
            guard AIProviderCatalog.bundled != nil else { return .gemini }
            guard let raw = UserDefaults.standard.string(forKey: providerKey),
                  let provider = AIProvider(rawValue: raw),
                  AIProvider.visionProviders.contains(provider) else {
                UserDefaults.standard.set(AIProvider.gemini.rawValue, forKey: providerKey)
                UserDefaults.standard.set(AIProvider.gemini.defaultModel, forKey: modelKey)
                return .gemini
            }
            return provider
        }
        set {
            let resolved = AIProvider.visionProviders.contains(newValue) ? newValue : .gemini
            UserDefaults.standard.set(resolved.rawValue, forKey: providerKey)
        }
    }

    static var separateTextProviderEnabled: Bool {
        get { UserDefaults.standard.bool(forKey: separateTextProviderEnabledKey) }
        set { UserDefaults.standard.set(newValue, forKey: separateTextProviderEnabledKey) }
    }

    /// Keep a free-form primary Custom model when switching providers in Settings.
    static func switchPrimaryProvider(to provider: AIProvider, defaults: UserDefaults = .standard) -> String {
        if defaults.string(forKey: providerKey) == AIProvider.customOpenAI.rawValue,
           let model = defaults.string(forKey: modelKey) {
            defaults.set(model, forKey: lastPrimaryCustomModelKey)
        }
        let resolved = AIProvider.visionProviders.contains(provider) ? provider : .gemini
        let model = resolved == .customOpenAI
            ? defaults.string(forKey: lastPrimaryCustomModelKey) ?? resolved.defaultModel
            : resolved.defaultModel
        defaults.set(resolved.rawValue, forKey: providerKey)
        defaults.set(model, forKey: modelKey)
        return model
    }

    static var selectedTextProvider: AIProvider {
        get {
            guard AIProviderCatalog.bundled != nil else { return .gemini }
            guard let raw = UserDefaults.standard.string(forKey: textProviderKey),
                  let provider = AIProvider(rawValue: raw),
                  AIProvider.textProviders.contains(provider) else {
                if let raw = UserDefaults.standard.string(forKey: textProviderKey),
                   AIProvider(rawValue: raw)?.localGemmaVariant != nil {
                    UserDefaults.standard.set(false, forKey: separateTextProviderEnabledKey)
                }
                UserDefaults.standard.set(AIProvider.gemini.rawValue, forKey: textProviderKey)
                UserDefaults.standard.set(AIProvider.gemini.defaultTextModel, forKey: textModelKey)
                return .gemini
            }
            return provider
        }
        set {
            let resolved = AIProvider.textProviders.contains(newValue) ? newValue : .gemini
            UserDefaults.standard.set(resolved.rawValue, forKey: textProviderKey)
        }
    }

    // The settings list reads these values while SwiftUI renders. Persist replacements in
    // the launch migration only: a read-only defaults override can otherwise keep firing
    // change notifications on every redraw.
    static var selectedTextModel: String {
        get {
            let provider = selectedTextProvider
            let saved = UserDefaults.standard.string(forKey: textModelKey)
            return provider.supportedTextModelOrDefault(saved)
        }
        set { UserDefaults.standard.set(newValue, forKey: textModelKey) }
    }

    /// Upgrades legacy Gemini choices exactly once, including the fallback.
    /// A marker prevents a later manual choice of a still-supported older model
    /// from being overwritten on every launch.
    static func migrateLegacyGeminiModelsIfNeeded(defaults: UserDefaults = .standard) {
        if defaults.integer(forKey: geminiModelMigrationVersionKey) < 1 {
            if (storedProvider(in: defaults, key: providerKey) ?? .gemini) == .gemini,
               let upgraded = AIProvider.upgradedLegacyGeminiModel(defaults.string(forKey: modelKey)) {
                defaults.set(upgraded, forKey: modelKey)
            }

            if storedProvider(in: defaults, key: fallbackProviderKey) == .gemini,
               let upgraded = AIProvider.upgradedLegacyGeminiModel(defaults.string(forKey: fallbackModelKey)) {
                defaults.set(upgraded, forKey: fallbackModelKey)
            }

            defaults.set(1, forKey: geminiModelMigrationVersionKey)
        }

        migrateModelRegistryIfNeeded(defaults: defaults)
    }

    /// Migrates removed presets exactly once without touching credentials, endpoints,
    /// user context, or any other app data. Primary and fallback selections are handled
    /// independently and only with the migration table for their saved provider.
    static func migrateModelRegistryIfNeeded(defaults: UserDefaults = .standard) {
        guard defaults.integer(forKey: modelRegistryMigrationVersionKey) < currentModelRegistryMigrationVersion else {
            return
        }

        for (savedProvider, savedModel, text) in [
            (providerKey, modelKey, false), (fallbackProviderKey, fallbackModelKey, false),
            (textProviderKey, textModelKey, true), (textFallbackProviderKey, textFallbackModelKey, true)
        ] {
            let provider = storedProvider(in: defaults, key: savedProvider)
                ?? (savedProvider == providerKey ? .gemini : nil)
            if let provider, let upgraded = AIProvider.upgradedLegacyModel(
                for: provider, model: defaults.string(forKey: savedModel), text: text
            ) {
                defaults.set(upgraded, forKey: savedModel)
            }
        }

        defaults.set(currentModelRegistryMigrationVersion, forKey: modelRegistryMigrationVersionKey)
    }

    private static func storedProvider(
        in defaults: UserDefaults,
        key: String
    ) -> AIProvider? {
        guard let rawValue = defaults.string(forKey: key),
              let provider = AIProvider(rawValue: rawValue) else {
            return nil
        }
        return provider
    }

    /// Splits the fallback role's base URL off the shared per-provider key exactly once.
    /// The fallback config historically read the same `customBaseURL_` entry as the
    /// primary, so two configurations of the same provider type could never point at
    /// different servers. Seeding the role-scoped key from the shared value keeps
    /// existing fallback setups working after the split (Custom endpoints have no
    /// default URL to fall back to).
    static func migrateFallbackBaseURLsIfNeeded() {
        let defaults = UserDefaults.standard
        guard defaults.integer(forKey: fallbackBaseURLMigrationVersionKey) < 1 else { return }

        for provider in AIProvider.allCases where fallbackCustomBaseURL(for: provider) == nil {
            if let shared = customBaseURL(for: provider) {
                defaults.set(shared, forKey: fallbackBaseURLKey + provider.rawValue)
            }
        }

        defaults.set(1, forKey: fallbackBaseURLMigrationVersionKey)
    }

    static var selectedModel: String {
        get {
            let saved = UserDefaults.standard.string(forKey: modelKey)
            // Validate against the provider's supported list and fall back to default
            // if the saved one was removed (e.g., a deprecated model we no longer expose).
            return selectedProvider.supportedModelOrDefault(saved)
        }
        set {
            UserDefaults.standard.set(newValue, forKey: modelKey)
        }
    }

    static func apiKey(for provider: AIProvider) -> String? {
        KeychainHelper.load(key: apiKeyKeychainPrefix + provider.rawValue)
    }

    @discardableResult
    static func setAPIKey(_ key: String?, for provider: AIProvider) -> Bool {
        let keychainKey = apiKeyKeychainPrefix + provider.rawValue
        if let key, !key.isEmpty {
            return KeychainHelper.save(key: keychainKey, value: key)
        } else {
            return KeychainHelper.delete(key: keychainKey)
        }
    }

    static func customBaseURL(for provider: AIProvider) -> String? {
        UserDefaults.standard.string(forKey: baseURLKey + provider.rawValue)
    }

    static func setCustomBaseURL(_ url: String?, for provider: AIProvider) {
        if let url, !url.isEmpty {
            UserDefaults.standard.set(url, forKey: baseURLKey + provider.rawValue)
        } else {
            UserDefaults.standard.removeObject(forKey: baseURLKey + provider.rawValue)
        }
    }

    /// Base URL override used when the provider runs in the fallback role. Stored
    /// separately from `customBaseURL(for:)` so a primary and fallback of the same
    /// provider type can point at different servers.
    static func fallbackCustomBaseURL(for provider: AIProvider) -> String? {
        UserDefaults.standard.string(forKey: fallbackBaseURLKey + provider.rawValue)
    }

    static func setFallbackCustomBaseURL(_ url: String?, for provider: AIProvider) {
        if let url, !url.isEmpty {
            UserDefaults.standard.set(url, forKey: fallbackBaseURLKey + provider.rawValue)
        } else {
            UserDefaults.standard.removeObject(forKey: fallbackBaseURLKey + provider.rawValue)
        }
    }

    static var currentAPIKey: String? {
        apiKey(for: selectedProvider)
    }

    /// Whether the selected provider can run on the user's own account as it is set up:
    /// its key is saved or it needs none, and its endpoint is given where one is required.
    static var hasUsableOwnProvider: Bool {
        let provider = selectedProvider
        if provider.requiresAPIKey, (currentAPIKey ?? "").isEmpty { return false }
        if provider.requiresCustomEndpoint,
           (customBaseURL(for: provider) ?? "").trimmingCharacters(in: .whitespaces).isEmpty { return false }
        return true
    }

    static var currentBaseURL: String {
        customBaseURL(for: selectedProvider) ?? selectedProvider.baseURL
    }

    struct RequestConfig {
        let provider: AIProvider
        let model: String
        let baseURL: String
        let apiKey: String?
    }

    /// Image requests always use the vision provider. Text-only requests use the
    /// optional dedicated selection when enabled; otherwise behavior is unchanged.
    static func currentConfig(requiresVision: Bool) -> RequestConfig {
        let useSeparateText = !requiresVision && separateTextProviderEnabled
        let provider = useSeparateText ? selectedTextProvider : selectedProvider
        let model = useSeparateText ? selectedTextModel : selectedModel
        return RequestConfig(
            provider: provider,
            model: model,
            baseURL: customBaseURL(for: provider) ?? provider.baseURL,
            apiKey: apiKey(for: provider)
        )
    }

    /// Optional user-supplied context (region, diet, athletic goals, etc.)
    /// prepended as a system instruction to every AI request when non-empty.
    /// Empty string ⇒ nothing injected, request shape unchanged.
    static var userContext: String {
        get { UserDefaults.standard.string(forKey: userContextKey) ?? "" }
        set {
            let trimmed = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                UserDefaults.standard.removeObject(forKey: userContextKey)
            } else {
                UserDefaults.standard.set(newValue, forKey: userContextKey)
            }
        }
    }

    static var currentUserContext: String? {
        let ctx = userContext.trimmingCharacters(in: .whitespacesAndNewlines)
        return ctx.isEmpty ? nil : ctx
    }

    // MARK: - Image AI Fallback

    /// Master toggle for fallback. When true and primary call fails, the app retries
    /// once on the configured fallback provider before surfacing the error.
    static var fallbackEnabled: Bool {
        get { UserDefaults.standard.bool(forKey: fallbackEnabledKey) }
        set { UserDefaults.standard.set(newValue, forKey: fallbackEnabledKey) }
    }

    static var selectedFallbackProvider: AIProvider {
        get {
            guard AIProviderCatalog.bundled != nil else { return .gemini }
            guard let raw = UserDefaults.standard.string(forKey: fallbackProviderKey),
                  let provider = AIProvider(rawValue: raw),
                  AIProvider.visionProviders.contains(provider) else {
                if let raw = UserDefaults.standard.string(forKey: fallbackProviderKey),
                   AIProvider(rawValue: raw)?.localGemmaVariant != nil {
                    UserDefaults.standard.set(false, forKey: fallbackEnabledKey)
                }
                let resolved = providersWithSavedKeys(excluding: selectedProvider).first ?? .gemini
                UserDefaults.standard.set(resolved.rawValue, forKey: fallbackProviderKey)
                UserDefaults.standard.set(resolved.defaultModel, forKey: fallbackModelKey)
                return resolved
            }
            return provider
        }
        set {
            let resolved = AIProvider.visionProviders.contains(newValue) ? newValue : .gemini
            UserDefaults.standard.set(resolved.rawValue, forKey: fallbackProviderKey)
        }
    }

    static var selectedFallbackModel: String {
        get {
            let provider = selectedFallbackProvider
            let saved = UserDefaults.standard.string(forKey: fallbackModelKey)
            return provider.supportedModelOrDefault(saved)
        }
        set { UserDefaults.standard.set(newValue, forKey: fallbackModelKey) }
    }

    // MARK: - Text AI Fallback

    static var textFallbackEnabled: Bool {
        get { UserDefaults.standard.bool(forKey: textFallbackEnabledKey) }
        set { UserDefaults.standard.set(newValue, forKey: textFallbackEnabledKey) }
    }

    static var selectedTextFallbackProvider: AIProvider {
        get {
            guard AIProviderCatalog.bundled != nil else { return .gemini }
            guard let raw = UserDefaults.standard.string(forKey: textFallbackProviderKey),
                  let provider = AIProvider(rawValue: raw),
                  AIProvider.textProviders.contains(provider) else {
                if let raw = UserDefaults.standard.string(forKey: textFallbackProviderKey),
                   AIProvider(rawValue: raw)?.localGemmaVariant != nil {
                    UserDefaults.standard.set(false, forKey: textFallbackEnabledKey)
                }
                UserDefaults.standard.set(AIProvider.gemini.rawValue, forKey: textFallbackProviderKey)
                UserDefaults.standard.set(AIProvider.gemini.defaultTextModel, forKey: textFallbackModelKey)
                return .gemini
            }
            return provider
        }
        set {
            let resolved = AIProvider.textProviders.contains(newValue) ? newValue : .gemini
            UserDefaults.standard.set(resolved.rawValue, forKey: textFallbackProviderKey)
        }
    }

    static var selectedTextFallbackModel: String {
        get {
            let provider = selectedTextFallbackProvider
            let saved = UserDefaults.standard.string(forKey: textFallbackModelKey)
            return provider.supportedTextModelOrDefault(saved)
        }
        set { UserDefaults.standard.set(newValue, forKey: textFallbackModelKey) }
    }

    /// Providers that have a saved API key (or don't require one, e.g. Ollama),
    /// optionally excluding the primary so the fallback picker doesn't list it.
    static func providersWithSavedKeys(excluding: AIProvider? = nil) -> [AIProvider] {
        AIProvider.visionProviders.filter { provider in
            if let excluding, provider == excluding { return false }
            if !provider.requiresAPIKey { return true }
            return apiKey(for: provider) != nil
        }
    }

    struct FallbackConfig {
        let provider: AIProvider
        let model: String
        let baseURL: String
        let apiKey: String?
    }

    /// The photo cap for the meal capture flow. Hosted AI takes the plan's number of photos
    /// per request (3 on the free scans, 10 with Plus or Pro; see
    /// `HostedAIConstants.maxImages(hasPlan:)`) and the Worker rejects more, so the camera and
    /// picker stop there (#801). With the user's own providers it is the smallest limit of the
    /// primary vision provider and the image fallback (#712).
    static var mealPhotoCaptureLimit: Int {
        if AIModeSettings.isHosted { return HostedAIConstants.maxImagesForCurrentPlan }
        let primary = currentConfig(requiresVision: true)
        var limits = [AIProvider.requestImageLimit(provider: primary.provider, model: primary.model)].compactMap { $0 }
        if let fallback = currentImageFallbackConfig(excludingPrimary: primary.provider, model: primary.model),
           let fallbackLimit = AIProvider.requestImageLimit(provider: fallback.provider, model: fallback.model) {
            limits.append(fallbackLimit)
        }
        return mealPhotoLimit(
            primaryLimit: limits.first,
            fallbackLimit: limits.count > 1 ? limits.last : nil
        )
    }

    /** The smallest photo cap of the primary provider and the image fallback. Pure:
     *  testable without the Keychain or UserDefaults-backed settings state. */
    static func mealPhotoLimit(primaryLimit: Int?, fallbackLimit: Int?) -> Int {
        [primaryLimit, fallbackLimit].compactMap { $0 }.min() ?? AIProvider.defaultMealPhotoLimit
    }

    /// Whether the meal photo review can send its photos for analysis. Hosted AI refuses
    /// more than its limit, so an oversized set (a restored draft, or one that grew before
    /// AI Access changed) waits in the review until photos are removed, instead of being
    /// cleared and then failing (#801). With the user's own key an over-limit set can still
    /// go to an image fallback without a limit (#712), so it isn't held back.
    nonisolated static func canAnalyzeMealPhotos(count: Int, limit: Int, limitIsHosted: Bool) -> Bool {
        count > 0 && !(limitIsHosted && count > limit)
    }

    /// Returns the resolved fallback config when (a) fallback is enabled, (b) the fallback
    /// provider has a usable key (or doesn't require one), and (c) the fallback config
    /// isn't byte-for-byte identical to the primary (same provider + model + server =
    /// pointless retry). Same provider with a *different* model IS allowed — common pattern
    /// is e.g. Gemini Pro primary with Gemini Flash fallback for capacity-pool diversity
    /// within one provider — and so is the same model on a *different* server.
    static func currentImageFallbackConfig(excludingPrimary primary: AIProvider, model primaryModel: String) -> FallbackConfig? {
        guard fallbackEnabled else { return nil }
        let provider = selectedFallbackProvider
        let model = selectedFallbackModel
        let baseURL = fallbackCustomBaseURL(for: provider) ?? provider.baseURL
        if provider == primary, model == primaryModel,
           baseURL == (customBaseURL(for: primary) ?? primary.baseURL) { return nil }
        if provider.requiresAPIKey, apiKey(for: provider) == nil { return nil }
        return FallbackConfig(
            provider: provider,
            model: model,
            baseURL: baseURL,
            apiKey: apiKey(for: provider)
        )
    }

    static func currentTextFallbackConfig(excludingPrimary primary: AIProvider, model primaryModel: String) -> FallbackConfig? {
        guard textFallbackEnabled else { return nil }
        let provider = selectedTextFallbackProvider
        let model = selectedTextFallbackModel
        let baseURL = fallbackCustomBaseURL(for: provider) ?? provider.baseURL
        if provider == primary, model == primaryModel,
           baseURL == (customBaseURL(for: primary) ?? primary.baseURL) { return nil }
        if provider.requiresAPIKey, apiKey(for: provider) == nil { return nil }
        return FallbackConfig(
            provider: provider,
            model: model,
            baseURL: baseURL,
            apiKey: apiKey(for: provider)
        )
    }

    static func deleteAllData() {
        let voiceSettings = VoiceAssistantSettings()
        voiceSettings.setQwenAPIKey(nil)
        voiceSettings.qwenWorkspace = ""
        for provider in AIProvider.allCases {
            setAPIKey(nil, for: provider)
            setCustomBaseURL(nil, for: provider)
            setFallbackCustomBaseURL(nil, for: provider)
        }
        UserDefaults.standard.removeObject(forKey: providerKey)
        UserDefaults.standard.removeObject(forKey: modelKey)
        UserDefaults.standard.removeObject(forKey: separateTextProviderEnabledKey)
        UserDefaults.standard.removeObject(forKey: textProviderKey)
        UserDefaults.standard.removeObject(forKey: textModelKey)
        UserDefaults.standard.removeObject(forKey: userContextKey)
        UserDefaults.standard.removeObject(forKey: fallbackEnabledKey)
        UserDefaults.standard.removeObject(forKey: fallbackProviderKey)
        UserDefaults.standard.removeObject(forKey: fallbackModelKey)
        UserDefaults.standard.removeObject(forKey: textFallbackEnabledKey)
        UserDefaults.standard.removeObject(forKey: textFallbackProviderKey)
        UserDefaults.standard.removeObject(forKey: textFallbackModelKey)
        UserDefaults.standard.removeObject(forKey: fallbackBaseURLMigrationVersionKey)
        UserDefaults.standard.removeObject(forKey: requestTimeoutSecondsKey)
        UserDefaults.standard.removeObject(forKey: lastPrimaryCustomModelKey)
        UserDefaults.standard.removeObject(forKey: geminiTimeoutSecondsKey)
    }

    static func replaceDeletedLocalGemmaSelections(
        provider: AIProvider = .gemma4Local, defaults: UserDefaults = .standard
    ) {
        if defaults.string(forKey: providerKey) == provider.rawValue {
            defaults.set(AIProvider.gemini.rawValue, forKey: providerKey)
            defaults.set(AIProvider.gemini.defaultModel, forKey: modelKey)
        }
        if defaults.string(forKey: textProviderKey) == provider.rawValue {
            defaults.set(AIProvider.gemini.rawValue, forKey: textProviderKey)
            defaults.set(AIProvider.gemini.defaultTextModel, forKey: textModelKey)
            defaults.set(false, forKey: separateTextProviderEnabledKey)
        }
        if defaults.string(forKey: fallbackProviderKey) == provider.rawValue {
            defaults.set(AIProvider.gemini.rawValue, forKey: fallbackProviderKey)
            defaults.set(AIProvider.gemini.defaultModel, forKey: fallbackModelKey)
            defaults.set(false, forKey: fallbackEnabledKey)
        }
        if defaults.string(forKey: textFallbackProviderKey) == provider.rawValue {
            defaults.set(AIProvider.gemini.rawValue, forKey: textFallbackProviderKey)
            defaults.set(AIProvider.gemini.defaultTextModel, forKey: textFallbackModelKey)
            defaults.set(false, forKey: textFallbackEnabledKey)
        }
    }
}
