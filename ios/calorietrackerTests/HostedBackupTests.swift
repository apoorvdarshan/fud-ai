import Foundation
import Testing
@testable import calorietracker

/// The model on the phone that answers when hosted AI can't be reached. Every model here is a fake.
@MainActor
struct HostedBackupTests {
    private struct Broken: Error {}
    private let gemma = AIProviderSettings.RequestConfig(provider: .gemma4Local, model: "gemma", baseURL: "", apiKey: nil)

    // MARK: When it steps in

    @Test func onlyAnOutageOrAMissingConnectionCallsTheBackup() {
        for status in [500, 502, 503, 504] {
            #expect(HostedBackup.stepsIn(for: HostedAIService.serviceError(status: status, code: nil)), "HTTP \(status)")
        }
        for code in [URLError.Code.notConnectedToInternet, .timedOut, .networkConnectionLost, .cannotConnectToHost] {
            #expect(HostedBackup.stepsIn(for: URLError(code)), "\(code)")
        }
        for status in [400, 401, 403, 404, 413, 422] {
            #expect(!HostedBackup.stepsIn(for: HostedAIService.serviceError(status: status, code: nil)), "HTTP \(status)")
        }
        let others: [Error] = [
            HostedAIServiceError.tooManyImages(limit: 3), HostedAIServiceError.unauthorized,
            HostedAIServiceError.invalidResponse, HostedAIQuotaError.noActiveSubscription,
            GeminiService.AnalysisError.invalidResponse, CancellationError(), URLError(.cancelled),
        ]
        for error in others { #expect(!HostedBackup.stepsIn(for: error), "\(error)") }
    }

    @Test func aServerFailureKeepsItsMessage() {
        #expect(HostedAIService.serviceError(status: 500, code: nil).errorDescription?.contains("500") == true)
    }

    // MARK: Setting

    @Test func appleIntelligenceIsTheDefaultAndOffStaysOff() throws {
        let suite = "HostedBackupTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }

        #expect(HostedBackup.choice(in: defaults) { _ in false } == .appleIntelligence, "nothing stored, as in an old backup")
        HostedBackup.choose(nil, in: defaults)
        #expect(HostedBackup.choice(in: defaults) { _ in true } == nil)
        HostedBackup.choose(.gemma4Local, in: defaults)
        #expect(HostedBackup.choice(in: defaults) { _ in true } == .gemma4Local)
        #expect(HostedBackup.choice(in: defaults) { _ in false } == .appleIntelligence, "the model was deleted")
        defaults.set(AIProvider.openai.rawValue, forKey: HostedBackup.settingKey)
        #expect(HostedBackup.choice(in: defaults) { _ in true } == .appleIntelligence, "never a provider in the cloud")
    }

    // MARK: Requests

    @Test func theBackupAnswersAndHostedAIIsNotAskedAgain() async throws {
        var hostedCalls = 0
        let request = HostedBackup.Request()
        let answers = try await HostedBackup.track(request) {
            var answers: [String] = []
            for _ in 0..<2 {
                answers.append(try await HostedBackup.answer(photos: 0, backup: { _ in gemma }) {
                    hostedCalls += 1
                    throw HostedAIServiceError.upstreamUnavailable
                } onDevice: { $0.provider.rawValue })
            }
            return answers
        }
        #expect(answers == [AIProvider.gemma4Local.rawValue, AIProvider.gemma4Local.rawValue])
        #expect(hostedCalls == 1)
        #expect(request.answeredBy == .gemma4Local)
    }

    @Test func aHostedAnswerLeavesTheBackupAlone() async throws {
        let request = HostedBackup.Request()
        let answer = try await HostedBackup.track(request) {
            try await HostedBackup.answer(photos: 1, backup: { _ in gemma }) { "hosted" } onDevice: { _ in
                Issue.record("the backup was asked")
                return "phone"
            }
        }
        #expect(answer == "hosted")
        #expect(request.answeredBy == nil)
    }

    @Test func aLimitIsShownWithoutAskingTheBackup() async {
        await #expect(throws: HostedAIQuotaError.self) {
            try await HostedBackup.answer(photos: 0, backup: { _ in gemma }) {
                throw HostedAIQuotaError.noActiveSubscription
            } onDevice: { _ in Issue.record("the backup was asked") }
        }
    }

    @Test func withoutAUsableBackupTheHostedErrorIsShown() async {
        // Off, or a model this phone can't run now.
        let missing = await #expect(throws: URLError.self) {
            try await HostedBackup.answer(photos: 1, backup: { _ in nil }) {
                throw URLError(.notConnectedToInternet)
            } onDevice: { _ in Issue.record("the backup was asked") }
        }
        #expect(missing?.code == .notConnectedToInternet)

        let request = HostedBackup.Request()
        let failed = await #expect(throws: URLError.self) {
            try await HostedBackup.track(request) {
                try await HostedBackup.answer(photos: 1, backup: { _ in gemma }) {
                    throw URLError(.timedOut)
                } onDevice: { _ in throw Broken() }
            }
        }
        #expect(failed?.code == .timedOut)
        #expect(request.answeredBy == nil)
    }

    @Test func cancellingStopsTheBackupToo() async {
        await #expect(throws: CancellationError.self) {
            try await HostedBackup.answer(photos: 0, backup: { _ in gemma }) {
                throw HostedAIServiceError.upstreamUnavailable
            } onDevice: { _ in throw CancellationError() }
        }
    }

    // MARK: Texts

    @Test func coachMessagesFromBeforeTheBackupStillOpen() throws {
        let old = try JSONEncoder().encode(ChatMessage(role: .assistant, content: "Hi"))
        #expect(try JSONDecoder().decode(ChatMessage.self, from: old).answeredBy == nil)
        let new = try JSONEncoder().encode(ChatMessage(role: .assistant, content: "Hi", answeredBy: "x"))
        #expect(try JSONDecoder().decode(ChatMessage.self, from: new).answeredBy == "x")
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func everyTextIsTranslated() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/HostedBackup.xcstrings")
        #expect(strings.count == 6)
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty, "\(language) is missing \(key)")
                for form in forms {
                    #expect(LocalizationCatalogTests.formatArguments(form) == LocalizationCatalogTests.formatArguments(key), "\(language): \(form)")
                }
            }
        }
    }
}
