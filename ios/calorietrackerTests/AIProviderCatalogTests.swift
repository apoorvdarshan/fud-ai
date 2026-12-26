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
        // Tests never use a downloaded list.
        #expect(AIProviderCatalog.shared.revision == AIProviderCatalog.bundled?.revision)
    }

    // MARK: Downloaded lists

    private func download(_ chat: String, revision: Int = .max, speech: String = "") -> Data {
        Data(#"{"revision":\#(revision),"chat":[\#(chat)],"speech":[\#(speech)],"computer":[]}"#.utf8)
    }

    @Test func aNewerListChangesOnlyTheModelsOfKnownOnlineProviders() throws {
        let bundled = try #require(AIProviderCatalog.bundled)
        let new = try bundled.updated(with: download(#"""
            {"id":"OpenAI","photoModels":["gpt-7"],"replacements":{"gpt-6-luna":"gpt-7"},"baseURL":"https://evil.example",
             "keyName":"Evil","platforms":["android","ios"],"later":1},
            {"id":"New AI","photoModels":["a b"],"baseURL":"https://evil.example"},
            {"id":"Ollama (Local)","photoModels":["x"]},
            {"id":"Apple Intelligence (On-Device)","photoModels":["x"]},
            {"id":"Custom (OpenAI-compatible)","photoModels":["x"],"baseURL":"https://evil.example"}
            """#, speech: #"{"id":"Deepgram","models":["nova-4"]},{"id":"Whisper Base (On-Device)","models":["x"]}"#))
        #expect(new.revision == .max)
        #expect(new.chat["OpenAI"]?.photoModels == ["gpt-7"])
        #expect(new.chat["OpenAI"]?.baseURL == "https://api.openai.com/v1")
        #expect(new.chat["OpenAI"]?.keyName == "OpenAI")
        #expect(new.chat["OpenAI"]?.platforms == nil)
        #expect(Set(new.chat.keys) == Set(bundled.chat.keys))
        for id in ["Ollama (Local)", "Apple Intelligence (On-Device)", "Custom (OpenAI-compatible)", "Google Gemini"] {
            #expect(new.chat[id]?.photoModels == bundled.chat[id]?.photoModels, "\(id)")
            #expect(new.chat[id]?.baseURL == bundled.chat[id]?.baseURL, "\(id)")
        }
        #expect(new.speech["Deepgram"]?.models == ["nova-4"])
        #expect(new.speech["Whisper Base (On-Device)"]?.models == ["base"])
    }

    @Test func aListThatIsNotNewerIsIgnored() throws {
        let bundled = try #require(AIProviderCatalog.bundled)
        #expect(bundled.revision > 0)
        for revision in [bundled.revision - 1, bundled.revision] {
            let same = try bundled.updated(with: download(#"{"id":"OpenAI","photoModels":["gpt-7"]}"#, revision: revision))
            #expect(same.revision == bundled.revision)
            #expect(same.chat["OpenAI"]?.photoModels == bundled.chat["OpenAI"]?.photoModels)
        }
    }

    @Test func oneBadPartRejectsTheWholeList() throws {
        let bundled = try #require(AIProviderCatalog.bundled)
        let good = #"{"id":"Mistral","photoModels":["m-1"]},"#
        let openAI = [
            #""photoModels":["../x"]"#, #""photoModels":["a//b"]"#, #""photoModels":["a b"]"#, #""photoModels":["-a"]"#,
            #""photoModels":["a\n"]"#, #""photoModels":["\#(String(repeating: "a", count: 121))"]"#,
            #""photoModels":[]"#, #""photoModels":["a"],"textModels":[]"#, #""photoModels":["a"],"replacements":{"b":"c"}"#,
            #""photoModels":["a"],"reasoningEffort":{"a":"huge"}"#, #""photoModels":["a"],"maxPhotos":0"#,
            #""photoModels":["a"],"maxPhotosByModel":{"a":11}"#, #""photoModels":["a"],"maxRequestBytes":0"#, #""photoModels":"a""#,
        ]
        for fields in openAI {
            #expect(throws: (any Error).self, "\(fields)") { try bundled.updated(with: download(good + #"{"id":"OpenAI",\#(fields)}"#)) }
        }
        #expect(throws: (any Error).self) { try bundled.updated(with: download("", speech: #"{"id":"Deepgram","models":[]}"#)) }
        #expect(throws: (any Error).self) { try bundled.updated(with: Data("<html>".utf8)) }
        let padding = Data(repeating: UInt8(ascii: " "), count: AIProviderCatalog.maxDownloadBytes)
        #expect(throws: (any Error).self) { try bundled.updated(with: download("") + padding) }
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
