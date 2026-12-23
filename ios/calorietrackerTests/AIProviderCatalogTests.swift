import Foundation
import Testing
@testable import calorietracker

/// Reads the catalog from the built app, so a file that is missing, malformed or incomplete fails here.
@MainActor
struct AIProviderCatalogTests {
    private func iosEntries() throws -> (chat: [AIProviderCatalog.Chat], speech: [AIProviderCatalog.Speech]) {
        let contents = try AIProviderCatalog.contents()
        for platforms in contents.chat.map(\.platforms) + contents.speech.map(\.platforms) {
            #expect(Set(platforms ?? ["ios"]).isSubset(of: ["ios", "android"]))
        }
        return (
            contents.chat.filter { AIProviderCatalog.isForIOS($0.platforms) },
            contents.speech.filter { AIProviderCatalog.isForIOS($0.platforms) }
        )
    }

    @Test func everyProviderHasExactlyOneEntry() throws {
        let entries = try iosEntries()
        #expect(entries.chat.map(\.id).sorted() == AIProvider.allCases.map(\.rawValue).sorted())
        #expect(entries.speech.map(\.id).sorted() == SpeechProvider.allCases.map(\.rawValue).sorted())
        #expect(AIProviderCatalog.bundled != nil)
    }

    @Test func modelListsHaveADefaultAndNoDuplicates() throws {
        for entry in try iosEntries().chat {
            let provider = try #require(AIProvider(rawValue: entry.id))
            for models in [entry.photoModels, provider.textModels] {
                #expect(models.isEmpty == provider.requiresCustomModelName, "\(entry.id)")
                #expect(Set(models).count == models.count, "\(entry.id)")
                #expect(!models.contains(""), "\(entry.id)")
            }
            #expect(provider.textModels.first ?? "" == provider.defaultTextModel)
            #expect(provider.models.first ?? "" == provider.defaultModel)
            let isRemote = provider.requiresAPIKey && !provider.requiresCustomEndpoint
            #expect(!isRemote || provider.baseURL.hasPrefix("https://"), "\(entry.id)")
        }
        for entry in try iosEntries().speech {
            let provider = try #require(SpeechProvider(rawValue: entry.id))
            #expect(!provider.requiresAPIKey || !entry.models.isEmpty, "\(entry.id)")
            #expect(Set(entry.models).count == entry.models.count, "\(entry.id)")
        }
    }

    @Test func retiredModelsAreGoneAndTheirReplacementsAreOffered() throws {
        for entry in try iosEntries().chat {
            for (offered, roleOnly) in [
                (entry.photoModels, entry.photoReplacements), (entry.textModels ?? entry.photoModels, entry.textReplacements)
            ] {
                for (retired, replacement) in (entry.replacements ?? [:]).merging(roleOnly ?? [:], uniquingKeysWith: { $1 }) {
                    #expect(!offered.contains(retired), "\(entry.id): \(retired)")
                    #expect(offered.contains(replacement), "\(entry.id): \(replacement)")
                }
            }
        }
    }

    /// A model that left the catalog, or that can't read photos, must not be offered.
    @Test func everyFreeOptionIsInTheCatalogAndReadsPhotos() throws {
        let options = FreeAIOptions.bundled
        #expect(options.map(\.provider) == [AIProvider.gemini, .groq, .openrouter].map(\.rawValue))
        for option in options {
            let provider = try #require(AIProvider(rawValue: option.provider))
            #expect(AIProvider.visionProviders.contains(provider), "\(option.provider)")
            #expect(provider.models.contains(option.model), "\(option.model)")
            #expect(option.keyLink?.scheme == "https", "\(option.provider)")
            #expect(option.note != nil, "\(option.provider)")
        }
    }

    @Test func onDeviceModelsMatchTheirDownloads() {
        #expect(AIProvider.gemma4Local.models == [Gemma4LocalModelManager.modelID])
        #expect(AIProvider.gemma4E4BLocal.models == [Gemma4LocalModelManager.Variant.e4b.modelID])
    }

    @Test func theLastResortIsTheDefaultProviderAsTheCatalogHasIt() throws {
        let lastResort = AIProviderCatalog.lastResort.chat
        #expect(lastResort.count == 1)
        let gemini = try #require(lastResort[AIProvider.gemini.rawValue])
        #expect(gemini.photoModels == [AIProvider.gemini.defaultModel])
        #expect(gemini.baseURL == AIProvider.gemini.baseURL)
        #expect(gemini.keyName == AIProvider.gemini.apiKeyBrandName)
        #expect(throws: (any Error).self) { try AIProviderCatalog.contents(bundle: Bundle(for: BundleMarker.self)) }
    }

    /// The test bundle, which has no catalog of its own.
    private final class BundleMarker {}
}
