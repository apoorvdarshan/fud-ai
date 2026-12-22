import Testing
import UIKit
@testable import calorietracker

// Serialized: several tests save/mutate/restore shared UserDefaults-backed settings.
@Suite(.serialized)
struct AIRequestConfigurationTests {
    @Test func settingsHubKeepsEveryFocusedCategory() {
        #expect(ProfileSettingsCategory.allCases.count == 16)
        #expect(Set(ProfileSettingsCategory.allCases.map(\.rawValue)).count == 16)
        #expect(ProfileSettingsCategory.preferenceCases.count == 11)
        #expect(ProfileSettingsCategory.preferenceCases.contains(.voiceAssistant))
        // Tracking and notifications are one category (#432).
        #expect(ProfileSettingsCategory.preferenceCases.contains(.trackingNotifications))
        #expect(ProfileSettingsCategory(rawValue: "notifications") == nil)
        #expect(ProfileSettingsCategory(rawValue: "trackingReminders") == nil)
        #expect(ProfileSettingsCategory.appInfoCases == [.appUpdates, .support, .helpFeedback, .community, .legal])
        #expect(ProfileSettingsCategory.allCases.compactMap(\.aboutCategory).count == 5)
    }

    @Test func appInfoKeepsEveryFocusedCategory() {
        #expect(AboutSettingsCategory.allCases.count == 5)
        #expect(Set(AboutSettingsCategory.allCases.map(\.rawValue)).count == 5)
    }

    @Test func groqAcceptsAtMostThreeImagesPerRequest() {
        #expect(AIProvider.requestImageLimit(provider: .groq, model: "qwen/qwen3.8-27b") == 3)
        #expect(AIProvider.requestImageLimit(provider: .gemini, model: "gemini-3.8-flash") == nil)
        #expect(AIProvider.requestImageLimit(provider: .openrouter, model: "qwen/qwen3.8-27b") == nil)
        #expect(AIProvider.defaultMealPhotoLimit == 10)
    }

    @Test func mealPhotoLimitIncludesTheImageFallback() {
        let originalMode = AIModeSettings.mode
        let originalProvider = AIProviderSettings.selectedProvider
        let originalModel = AIProviderSettings.selectedModel
        let originalFallbackEnabled = AIProviderSettings.fallbackEnabled
        let originalFallbackProvider = AIProviderSettings.selectedFallbackProvider
        let originalFallbackModel = AIProviderSettings.selectedFallbackModel
        defer {
            AIModeSettings.mode = originalMode
            AIProviderSettings.selectedProvider = originalProvider
            AIProviderSettings.selectedModel = originalModel
            AIProviderSettings.fallbackEnabled = originalFallbackEnabled
            AIProviderSettings.selectedFallbackProvider = originalFallbackProvider
            AIProviderSettings.selectedFallbackModel = originalFallbackModel
        }

        // Other suites read shared defaults; force BYOK so a leaked hosted mode
        // cannot turn the capture limit into the hosted cap.
        AIModeSettings.mode = .byok
        AIProviderSettings.fallbackEnabled = false
        AIProviderSettings.selectedProvider = .groq
        AIProviderSettings.selectedModel = "qwen/qwen3.8-27b"
        #expect(AIProviderSettings.mealPhotoCaptureLimit == 3)

        AIProviderSettings.selectedProvider = .gemini
        AIProviderSettings.selectedModel = "gemini-3.5-flash-lite"
        #expect(AIProviderSettings.mealPhotoCaptureLimit == 10)

        // The fallback rule itself is pure and always covered.
        #expect(AIProviderSettings.mealPhotoLimit(primaryLimit: nil, fallbackLimit: nil) == 10)
        #expect(AIProviderSettings.mealPhotoLimit(primaryLimit: nil, fallbackLimit: 3) == 3)
        #expect(AIProviderSettings.mealPhotoLimit(primaryLimit: 5, fallbackLimit: 3) == 3)

        // Groq as the image fallback caps the selection too. Its key lives in the
        // Keychain; when the host cannot store one the wiring below has nothing to
        // observe, so run it only when the write actually lands.
        let originalGroqKey = AIProviderSettings.apiKey(for: .groq)
        defer { AIProviderSettings.setAPIKey(originalGroqKey, for: .groq) }
        AIProviderSettings.setAPIKey("test-key", for: .groq)
        if AIProviderSettings.apiKey(for: .groq) != nil {
            AIProviderSettings.fallbackEnabled = true
            AIProviderSettings.selectedFallbackProvider = .groq
            AIProviderSettings.selectedFallbackModel = "qwen/qwen3.8-27b"
            #expect(AIProviderSettings.mealPhotoCaptureLimit == 3)

            // Without the key the fallback can't serve requests, so the cap lifts.
            AIProviderSettings.setAPIKey(nil, for: .groq)
            #expect(AIProviderSettings.mealPhotoCaptureLimit == 10)
        }
    }

    /// Hosted AI takes 3 photos per request on the free scans and the app's usual 10 with
    /// Plus or Pro; the Worker applies the same limits (#801).
    @Test func hostedPhotoLimitFollowsThePlan() {
        #expect(HostedAIConstants.maxImages(hasPlan: false) == 3)
        #expect(HostedAIConstants.maxImages(hasPlan: true) == 10)
        #expect(HostedAIConstants.freeScanMaxImages == 3)
        #expect(HostedAIConstants.planMaxImages == AIProvider.defaultMealPhotoLimit)
    }

    /// Without a plan (RevenueCat isn't configured in tests, as before it has answered)
    /// hosted capture stops at the free scans' 3 photos, even when the user's own key would
    /// take ten, because the Worker rejects more (#801).
    @Test @MainActor func hostedCaptureWithoutAPlanStopsAtTheFreeScanLimit() {
        let originalMode = AIModeSettings.mode
        let originalProvider = AIProviderSettings.selectedProvider
        let originalModel = AIProviderSettings.selectedModel
        let originalFallbackEnabled = AIProviderSettings.fallbackEnabled
        defer {
            AIModeSettings.mode = originalMode
            AIProviderSettings.selectedProvider = originalProvider
            AIProviderSettings.selectedModel = originalModel
            AIProviderSettings.fallbackEnabled = originalFallbackEnabled
        }

        AIProviderSettings.fallbackEnabled = false
        AIProviderSettings.selectedProvider = .gemini
        AIProviderSettings.selectedModel = "gemini-3.5-flash-lite"
        AIModeSettings.mode = .byok
        #expect(AIProviderSettings.mealPhotoCaptureLimit == AIProvider.defaultMealPhotoLimit)

        AIModeSettings.mode = .hosted
        #expect(!RevenueCatManager.shared.hasHostedEntitlement)
        #expect(HostedAIConstants.maxImagesForCurrentPlan == HostedAIConstants.freeScanMaxImages)
        #expect(AIProviderSettings.mealPhotoCaptureLimit == HostedAIConstants.freeScanMaxImages)
    }

    /// A hosted set over the limit (a restored draft, say) waits in the review until photos
    /// are removed, rather than being cleared and failing; with the user's own key an
    /// over-limit set can still reach an image fallback without a limit (#801, #712).
    @Test func reviewHoldsBackOnlyHostedSetsOverTheLimit() {
        let hosted = HostedAIConstants.freeScanMaxImages
        #expect(AIProviderSettings.canAnalyzeMealPhotos(count: 1, limit: hosted, limitIsHosted: true))
        #expect(AIProviderSettings.canAnalyzeMealPhotos(count: hosted, limit: hosted, limitIsHosted: true))
        #expect(!AIProviderSettings.canAnalyzeMealPhotos(count: hosted + 1, limit: hosted, limitIsHosted: true))
        #expect(!AIProviderSettings.canAnalyzeMealPhotos(count: AIProvider.defaultMealPhotoLimit, limit: hosted, limitIsHosted: true))

        // With a plan hosted AI takes the usual ten.
        let plan = HostedAIConstants.planMaxImages
        #expect(AIProviderSettings.canAnalyzeMealPhotos(count: plan, limit: plan, limitIsHosted: true))
        #expect(!AIProviderSettings.canAnalyzeMealPhotos(count: plan + 1, limit: plan, limitIsHosted: true))

        #expect(AIProviderSettings.canAnalyzeMealPhotos(count: 5, limit: 3, limitIsHosted: false))
        #expect(AIProviderSettings.canAnalyzeMealPhotos(count: AIProvider.defaultMealPhotoLimit, limit: AIProvider.defaultMealPhotoLimit, limitIsHosted: false))

        // An empty review has nothing to send either way.
        #expect(!AIProviderSettings.canAnalyzeMealPhotos(count: 0, limit: hosted, limitIsHosted: true))
        #expect(!AIProviderSettings.canAnalyzeMealPhotos(count: 0, limit: AIProvider.defaultMealPhotoLimit, limitIsHosted: false))
    }

    /// More photos than hosted AI accepts on the user's plan fail on the phone with hosted
    /// AI's own message, before anything is encoded or sent, so no hosted action is spent and
    /// no photo is silently left out of the estimate (#801). Only these local checks throw
    /// `tooManyImages`; the Worker's own refusal arrives as a server error.
    @Test @MainActor
    func hostedAnalysisFailsUpFrontWithMorePhotosThanItAccepts() async {
        let originalMode = AIModeSettings.mode
        defer { AIModeSettings.mode = originalMode }
        AIModeSettings.mode = .hosted

        let photo = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8)).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
        }
        // No plan in tests: the free scans' limit applies.
        let free = HostedAIConstants.freeScanMaxImages
        let photos = Array(repeating: photo, count: free + 1)
        // Skipping hosted metering leaves out only the local plan check, as reprocessing
        // a logged meal does, so no subscription is needed to reach the hosted request.
        let analysisError = await #expect(throws: HostedAIServiceError.self) {
            try await GeminiService.analyzeFood(images: photos, description: "Lunch", skipHostedMetering: true)
        }
        #expect(analysisError.flatMap(Self.tooManyImagesLimit) == free)
        // The error alert shows hosted AI's limit, not a generic failure.
        #expect(analysisError.map { GeminiService.analysisErrorMessage($0) } == HostedAIServiceError.tooManyImages(limit: free).errorDescription)

        // Every other caller of the hosted client is refused the same way.
        let jpeg = Data([0xFF, 0xD8, 0xFF, 0xD9])
        let clientError = await #expect(throws: HostedAIServiceError.self) {
            try await HostedAIService.generate(
                prompt: "Analyze",
                imageDataList: Array(repeating: jpeg, count: free + 1),
                systemInstruction: nil,
                maxImages: HostedAIConstants.maxImagesForCurrentPlan
            )
        }
        #expect(clientError.flatMap(Self.tooManyImagesLimit) == free)

        // With a plan the limit is ten, and the message names it.
        let plan = HostedAIConstants.maxImages(hasPlan: true)
        let planError = await #expect(throws: HostedAIServiceError.self) {
            try await HostedAIService.generate(
                prompt: "Analyze",
                imageDataList: Array(repeating: jpeg, count: plan + 1),
                systemInstruction: nil,
                maxImages: plan
            )
        }
        #expect(planError.flatMap(Self.tooManyImagesLimit) == plan)
        #expect(planError?.errorDescription != nil)
        #expect(planError?.errorDescription != HostedAIServiceError.tooManyImages(limit: free).errorDescription)
    }

    private static func tooManyImagesLimit(_ error: HostedAIServiceError) -> Int? {
        if case .tooManyImages(let limit) = error { return limit }
        return nil
    }

    @Test func geminiUsesCurrentModelsAndFallsBackFromRetiredChoices() {
        #expect(AIProvider.gemini.defaultModel == "gemini-3.5-flash-lite")
        #expect(AIProvider.gemini.models.contains("gemini-3.6-flash"))
        #expect(!AIProvider.gemini.models.contains("gemini-3.5-flash"))
        #expect(AIProvider.gemini.supportedModelOrDefault("gemini-3.5-flash") == "gemini-3.6-flash")
        #expect(!AIProvider.gemini.models.contains("gemini-2.5-flash"))
        #expect(!AIProvider.gemini.models.contains("gemini-2.5-pro"))
        #expect(AIProvider.gemini.supportedModelOrDefault("gemini-2.5-pro") == "gemini-3.8-flash")
        #expect(AIProvider.upgradedLegacyGeminiModel("gemini-3.1-flash-lite") == "gemini-3.5-flash-lite")
        #expect(AIProvider.upgradedLegacyGeminiModel("gemini-3.1-pro-preview") == nil)
        #expect(AIProvider.upgradedLegacyGeminiModel("gemini-3.5-flash") == nil)
        #expect(AIProvider.upgradedLegacyGeminiModel("gemini-3.6-flash") == nil)
    }

    @Test func localRequestTimeoutDefaultsAndClamps() {
        let original = AIProviderSettings.requestTimeoutSeconds
        defer { AIProviderSettings.requestTimeoutSeconds = original }

        AIProviderSettings.requestTimeoutSeconds = 10
        #expect(AIProviderSettings.requestTimeoutSeconds == 30)
        AIProviderSettings.requestTimeoutSeconds = 900
        #expect(AIProviderSettings.requestTimeoutSeconds == 600)
        #expect(AIProviderSettings.requestTimeout(for: .ollama) == 600)
        #expect(AIProviderSettings.requestTimeout(for: .customOpenAI) == 600)
    }

    @Test func geminiTimeoutIsOptInAndDoesNotAffectOtherCloudProviders() {
        let defaults = UserDefaults.standard
        let key = AIProviderSettings.geminiTimeoutSecondsKey
        let original = defaults.object(forKey: key)
        defer { defaults.set(original, forKey: key) }
        defaults.removeObject(forKey: key)
        #expect(AIProviderSettings.requestTimeout(for: .gemini) == nil)
        defaults.set(300, forKey: key)
        #expect(AIProviderSettings.requestTimeout(for: .gemini) == 300)
        #expect(AIProviderSettings.requestTimeout(for: .openai) == nil)
    }

    @Test func separateTextProviderOnlyRoutesRequestsWithoutImages() {
        let originalProvider = AIProviderSettings.selectedProvider
        let originalModel = AIProviderSettings.selectedModel
        let originalEnabled = AIProviderSettings.separateTextProviderEnabled
        let originalTextProvider = AIProviderSettings.selectedTextProvider
        let originalTextModel = AIProviderSettings.selectedTextModel
        defer {
            AIProviderSettings.selectedProvider = originalProvider
            AIProviderSettings.selectedModel = originalModel
            AIProviderSettings.separateTextProviderEnabled = originalEnabled
            AIProviderSettings.selectedTextProvider = originalTextProvider
            AIProviderSettings.selectedTextModel = originalTextModel
        }

        AIProviderSettings.selectedProvider = .openai
        AIProviderSettings.selectedModel = "gpt-5.4-mini"
        AIProviderSettings.selectedTextProvider = .deepseek
        AIProviderSettings.selectedTextModel = "deepseek-v4-pro"

        AIProviderSettings.separateTextProviderEnabled = false
        #expect(AIProviderSettings.currentConfig(requiresVision: false).provider == .openai)

        AIProviderSettings.separateTextProviderEnabled = true
        let text = AIProviderSettings.currentConfig(requiresVision: false)
        let vision = AIProviderSettings.currentConfig(requiresVision: true)
        #expect(text.provider == .deepseek)
        #expect(text.model == "deepseek-v4-pro")
        #expect(vision.provider == .openai)
        #expect(vision.model == "gpt-5.4-mini")
    }

    @Test func appleIntelligenceIsTextOnlyAndDoesNotRequireCredentials() {
        let originalProvider = AIProviderSettings.selectedProvider
        let originalEnabled = AIProviderSettings.separateTextProviderEnabled
        let originalTextProvider = AIProviderSettings.selectedTextProvider
        let originalTextModel = AIProviderSettings.selectedTextModel
        defer {
            AIProviderSettings.selectedProvider = originalProvider
            AIProviderSettings.separateTextProviderEnabled = originalEnabled
            AIProviderSettings.selectedTextProvider = originalTextProvider
            AIProviderSettings.selectedTextModel = originalTextModel
        }

        AIProviderSettings.selectedProvider = .openai
        AIProviderSettings.separateTextProviderEnabled = true
        AIProviderSettings.selectedTextProvider = .appleIntelligence
        AIProviderSettings.selectedTextModel = "System Language Model"

        let text = AIProviderSettings.currentConfig(requiresVision: false)
        let vision = AIProviderSettings.currentConfig(requiresVision: true)
        #expect(text.provider == .appleIntelligence)
        #expect(text.model == "System Language Model")
        #expect(!text.provider.requiresAPIKey)
        #expect(vision.provider == .openai)
    }

    @Test func imageAndTextFallbacksResolveIndependently() {
        let originalImageEnabled = AIProviderSettings.fallbackEnabled
        let originalImageProvider = AIProviderSettings.selectedFallbackProvider
        let originalImageModel = AIProviderSettings.selectedFallbackModel
        let originalTextEnabled = AIProviderSettings.textFallbackEnabled
        let originalTextProvider = AIProviderSettings.selectedTextFallbackProvider
        let originalTextModel = AIProviderSettings.selectedTextFallbackModel
        defer {
            AIProviderSettings.fallbackEnabled = originalImageEnabled
            AIProviderSettings.selectedFallbackProvider = originalImageProvider
            AIProviderSettings.selectedFallbackModel = originalImageModel
            AIProviderSettings.textFallbackEnabled = originalTextEnabled
            AIProviderSettings.selectedTextFallbackProvider = originalTextProvider
            AIProviderSettings.selectedTextFallbackModel = originalTextModel
        }

        AIProviderSettings.fallbackEnabled = true
        AIProviderSettings.selectedFallbackProvider = .ollama
        AIProviderSettings.selectedFallbackModel = "qwen3-vl"
        AIProviderSettings.textFallbackEnabled = true
        AIProviderSettings.selectedTextFallbackProvider = .appleIntelligence
        AIProviderSettings.selectedTextFallbackModel = "System Language Model"

        let image = AIProviderSettings.currentImageFallbackConfig(
            excludingPrimary: .openai,
            model: "gpt-5.4-mini"
        )
        let text = AIProviderSettings.currentTextFallbackConfig(
            excludingPrimary: .openai,
            model: "gpt-5.4-mini"
        )
        #expect(image?.provider == .ollama)
        #expect(image?.model == "qwen3-vl")
        #expect(text?.provider == .appleIntelligence)
        #expect(text?.model == "System Language Model")
    }

    @Test func settingsHelpIsTranslatedInEveryLanguage() throws {
        let missing = "\u{0}missing"
        // English is the key, so a text without translations would come back unchanged.
        let texts = SettingsHelp.allCases.map(\.message)
        #expect(Set(texts).count == SettingsHelp.allCases.count)
        guard Bundle.main.preferredLocalizations.first == "en" else { return }
        for language in Bundle.main.localizations where !["en", "Base"].contains(language) {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for text in texts {
                let value = bundle.localizedString(forKey: text, value: missing, table: SettingsHelp.table)
                #expect(value != missing && value != text && !value.isEmpty, "\(language): \(text)")
            }
        }
    }

    @Test func speechFallbackRejectsNativeAsAProvider() {
        let original = SpeechSettings.selectedFallbackProvider
        defer { SpeechSettings.selectedFallbackProvider = original }

        SpeechSettings.selectedFallbackProvider = .nativeIOS
        #expect(SpeechSettings.selectedFallbackProvider == .groq)
        #expect(!SpeechProvider.remoteProviders.contains(.nativeIOS))
    }

    @Test func primaryAIProvidersMapOnlyToTheirFirstPartySpeechProvider() {
        #expect(SpeechProvider.matchingPrimaryAIProvider(.gemini) == .gemini)
        #expect(SpeechProvider.matchingPrimaryAIProvider(.openai) == .openai)
        #expect(SpeechProvider.matchingPrimaryAIProvider(.groq) == .groq)
        #expect(SpeechProvider.matchingPrimaryAIProvider(.mistral) == .mistral)
        #expect(SpeechProvider.matchingPrimaryAIProvider(.anthropic) == nil)
        #expect(SpeechProvider.matchingPrimaryAIProvider(.appleIntelligence) == nil)
    }

    @Test func existingNativeSpeechMigratesOnceAndAvoidsFallbackCollision() throws {
        let suiteName = "AIRequestConfigurationTests.speechMigration.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        defaults.set(true, forKey: "hasCompletedOnboarding")
        defaults.set(AIProvider.openai.rawValue, forKey: "selectedAIProvider")
        defaults.set(SpeechProvider.nativeIOS.rawValue, forKey: "selectedSpeechProvider")
        defaults.set(SpeechProvider.openai.rawValue, forKey: "selectedSpeechFallbackProvider")

        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded(defaults: defaults)

        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.openai.rawValue)
        #expect(defaults.string(forKey: "selectedSpeechFallbackProvider") == SpeechProvider.gemini.rawValue)

        // The one-time marker protects a later manual Native selection.
        defaults.set(AIProvider.groq.rawValue, forKey: "selectedAIProvider")
        defaults.set(SpeechProvider.nativeIOS.rawValue, forKey: "selectedSpeechProvider")
        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded(defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.nativeIOS.rawValue)
    }

    @Test func speechMigrationPreservesCloudChoiceAndWaitsForOnboarding() throws {
        let suiteName = "AIRequestConfigurationTests.speechPreserve.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        defaults.set(AIProvider.mistral.rawValue, forKey: "selectedAIProvider")
        defaults.set(SpeechProvider.nativeIOS.rawValue, forKey: "selectedSpeechProvider")
        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded(defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.nativeIOS.rawValue)
        #expect(defaults.integer(forKey: "matchingSpeechProviderMigrationVersion") == 0)

        defaults.set(true, forKey: "hasCompletedOnboarding")
        defaults.set(SpeechProvider.deepgram.rawValue, forKey: "selectedSpeechProvider")
        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded(defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.deepgram.rawValue)
        #expect(defaults.integer(forKey: "matchingSpeechProviderMigrationVersion") == 1)
    }

    @Test func newUserSpeechDefaultMatchesPrimaryAndUnsupportedProvidersStayNative() throws {
        let suiteName = "AIRequestConfigurationTests.newSpeechDefault.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        SpeechSettings.setInitialProvider(matching: .mistral, defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.mistral.rawValue)
        #expect(defaults.integer(forKey: "matchingSpeechProviderMigrationVersion") == 1)

        SpeechSettings.setInitialProvider(matching: .openrouter, defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.nativeIOS.rawValue)
    }

    @Test func someoneStartingOnTheFreeScansLogsByVoiceOnThePhoneAndKeepsThatAfterTheMigration() throws {
        let suiteName = "AIRequestConfigurationTests.freeScansSpeech.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        // No key of their own, so no remote speech provider; hosted transcription needs a plan.
        SpeechSettings.setInitialProvider(matching: nil, defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.nativeIOS.rawValue)
        defaults.set(true, forKey: "hasCompletedOnboarding")
        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded(defaults: defaults)
        #expect(defaults.string(forKey: "selectedSpeechProvider") == SpeechProvider.nativeIOS.rawValue)
    }

    @Test func hostedTranscriptionIsForPlansAndAnOwnSpeechProviderIsKeptWithoutOne() {
        func hosted(isHosted: Bool = true, local: Bool = false, needsPlan: Bool, own: Bool) -> Bool {
            SpeechService.usesHostedTranscription(
                isHosted: isHosted, isLocalBatch: local, needsPlan: needsPlan, ownProviderUsable: own
            )
        }
        #expect(hosted(needsPlan: false, own: true), "a subscriber gets hosted transcription")
        #expect(!hosted(needsPlan: true, own: true), "on the free scans, their own speech key keeps working")
        #expect(hosted(needsPlan: true, own: false), "with none, the request goes to hosted and the plans are offered")
        #expect(!hosted(isHosted: false, needsPlan: false, own: true))
        #expect(!hosted(local: true, needsPlan: false, own: true), "on-device models never leave the phone")
    }

    @Test func fallbackBaseURLIsStoredSeparatelyFromPrimary() {
        let provider = AIProvider.ollama
        let defaults = UserDefaults.standard
        let originalShared = AIProviderSettings.customBaseURL(for: provider)
        let originalFallback = AIProviderSettings.fallbackCustomBaseURL(for: provider)
        let originalEnabled = AIProviderSettings.fallbackEnabled
        let originalFallbackProvider = defaults.string(forKey: "selectedFallbackAIProvider")
        let originalFallbackModel = defaults.string(forKey: "selectedFallbackAIModel")
        defer {
            AIProviderSettings.setCustomBaseURL(originalShared, for: provider)
            AIProviderSettings.setFallbackCustomBaseURL(originalFallback, for: provider)
            AIProviderSettings.fallbackEnabled = originalEnabled
            if let originalFallbackProvider {
                defaults.set(originalFallbackProvider, forKey: "selectedFallbackAIProvider")
            } else {
                defaults.removeObject(forKey: "selectedFallbackAIProvider")
            }
            if let originalFallbackModel {
                defaults.set(originalFallbackModel, forKey: "selectedFallbackAIModel")
            } else {
                defaults.removeObject(forKey: "selectedFallbackAIModel")
            }
        }

        AIProviderSettings.setCustomBaseURL("http://primary.local:8080/v1", for: provider)
        AIProviderSettings.setFallbackCustomBaseURL("http://fallback.local:9090/v1", for: provider)
        #expect(AIProviderSettings.customBaseURL(for: provider) == "http://primary.local:8080/v1")
        #expect(AIProviderSettings.fallbackCustomBaseURL(for: provider) == "http://fallback.local:9090/v1")

        // The resolved fallback config must use the fallback-scoped URL, not the primary's.
        AIProviderSettings.fallbackEnabled = true
        AIProviderSettings.selectedFallbackProvider = provider
        AIProviderSettings.selectedFallbackModel = "llava"
        let config = AIProviderSettings.currentImageFallbackConfig(
            excludingPrimary: .gemini,
            model: AIProviderSettings.selectedModel
        )
        #expect(config?.baseURL == "http://fallback.local:9090/v1")
    }

    @Test func fallbackBaseURLMigrationSeedsSharedValueExactlyOnce() {
        let provider = AIProvider.customOpenAI
        let defaults = UserDefaults.standard
        let markerKey = "fallbackBaseURLMigrationVersion"
        let originalShared = AIProviderSettings.customBaseURL(for: provider)
        let originalFallback = AIProviderSettings.fallbackCustomBaseURL(for: provider)
        let originalMarker = defaults.object(forKey: markerKey)
        defer {
            AIProviderSettings.setCustomBaseURL(originalShared, for: provider)
            AIProviderSettings.setFallbackCustomBaseURL(originalFallback, for: provider)
            if let originalMarker {
                defaults.set(originalMarker, forKey: markerKey)
            } else {
                defaults.removeObject(forKey: markerKey)
            }
        }

        defaults.removeObject(forKey: markerKey)
        AIProviderSettings.setFallbackCustomBaseURL(nil, for: provider)
        AIProviderSettings.setCustomBaseURL("http://shared.local:1234/v1", for: provider)

        AIProviderSettings.migrateFallbackBaseURLsIfNeeded()
        #expect(AIProviderSettings.fallbackCustomBaseURL(for: provider) == "http://shared.local:1234/v1")

        // A deliberate clear after migration must survive the next launch: the marker
        // prevents the shared value from being re-seeded.
        AIProviderSettings.setFallbackCustomBaseURL(nil, for: provider)
        AIProviderSettings.migrateFallbackBaseURLsIfNeeded()
        #expect(AIProviderSettings.fallbackCustomBaseURL(for: provider) == nil)
    }

    @Test func foodPhotosAreDownscaledWithoutUpscaling() throws {
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        let large = UIGraphicsImageRenderer(size: CGSize(width: 3_200, height: 1_200), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 3_200, height: 1_200))
        }
        let largeData = try GeminiService.encodedJPEGData(for: large)
        let resized = try #require(UIImage(data: largeData))
        #expect(resized.size.width == 1_600)
        #expect(resized.size.height == 600)

        let small = UIGraphicsImageRenderer(size: CGSize(width: 800, height: 400), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 800, height: 400))
        }
        let smallData = try GeminiService.encodedJPEGData(for: small)
        let preserved = try #require(UIImage(data: smallData))
        #expect(preserved.size.width == 800)
        #expect(preserved.size.height == 400)
    }
}
