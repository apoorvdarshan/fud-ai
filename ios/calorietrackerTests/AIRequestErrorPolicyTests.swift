import Foundation
import SwiftUI
import Testing
@testable import calorietracker

@MainActor
struct AIRequestErrorPolicyTests {
    private typealias Failure = GeminiService.AnalysisError

    private func surfaced(_ errors: [Error], _ providers: [AIProvider]) -> AnalysisFallbackError? {
        AIRequestErrorPolicy.errorToSurface(errors, providers: providers) as? AnalysisFallbackError
    }

    @Test func aSingleModelKeepsItsOwnError() {
        guard case Failure.noAPIKey = AIRequestErrorPolicy.errorToSurface([Failure.noAPIKey], providers: [.gemini]) else {
            Issue.record("the error changed")
            return
        }
    }

    @Test func localPrimaryFailureIsNotHiddenByABackup() {
        let local = Gemma4LocalModelManager.LocalModelError.unusableResponse
        for backups in [[AIProvider.gemini], [.gemini, .groq]] {
            let errors: [Error] = [local] + backups.map { _ in Failure.requestFailed(.rateLimited) }
            #expect(surfaced(errors, [.gemma4Local] + backups)?.detail == local.localizedDescription)
        }
    }

    @Test func oneBackupKeepsNamingBothAndItsOwnReason() {
        let error = surfaced([Failure.requestFailed(.dailyQuota), Failure.invalidResponse], [.gemini, .groq])
        #expect(error?.kind == .invalidResponse)
        #expect(error?.localizedDescription.contains("Groq") == true)
        #expect(error?.localizedDescription.contains(AIErrorKind.invalidResponse.message) == true)
    }

    @Test func severalBackupsShowTheLastClearReason() {
        let error = surfaced(
            [Failure.requestFailed(.keyRejected), Failure.requestFailed(.dailyQuota), Failure.requestFailed(.generic)],
            [.gemini, .groq, .openrouter]
        )
        #expect(error?.kind == .dailyQuota)
        #expect(error?.localizedDescription.contains(AIErrorKind.dailyQuota.message) == true)
        #expect(error?.localizedDescription.contains("Groq") == false)
    }

    @Test func coachShowsThePlainReasonWithOneBackup() {
        let limit = ChatService.ChatError.requestFailed(.rateLimited)
        let error = AIRequestErrorPolicy.coachErrorToSurface([ChatService.ChatError.noAPIKey, limit], providers: [.gemini, .groq])
        #expect(error.localizedDescription == AIErrorKind.rateLimited.message)
        #expect(AIErrorKind(error)?.isLimit == true)
        let all = AIRequestErrorPolicy.coachErrorToSurface([limit, limit, limit], providers: [.gemini, .groq, .openrouter])
        #expect(all is AnalysisFallbackError)
        #expect(AIErrorKind(all)?.isLimit == true)
    }

    @Test func onlyLimitsCountAsLimits() {
        #expect(Set(AIErrorKind.allCases.filter(\.isLimit)) == [.dailyQuota, .quota, .rateLimited])
    }

    @Test func aFailedConnectionTestSaysWhyInTheAppsOwnWords() {
        for kind in [AIErrorKind.keyRejected, .credits, .dailyQuota, .modelUnavailable] {
            #expect(ConnectionStatus(failure: Failure.requestFailed(kind)).reason == kind.message)
        }
        #expect(ConnectionStatus(failure: Failure.networkError(URLError(.timedOut))).reason == AIErrorKind.timeout.message)
        #expect(ConnectionStatus(failure: Failure.networkError(URLError(.notConnectedToInternet))).reason == AIErrorKind.offline.message)
        // Never the provider's own reply, or the text of an unexpected error.
        let unexpected = NSError(domain: "test", code: 1, userInfo: [NSLocalizedDescriptionKey: "wrong key sk-secret"])
        for error in [Failure.apiError("wrong key sk-secret"), unexpected] as [Error] {
            #expect(ConnectionStatus(failure: error).reason == AIErrorKind.generic.message)
        }
    }

    @Test func readyNeverLooksLikeAPassedConnectionTest() {
        #expect(ConnectionStatus.ready.systemImage == nil)
        #expect(ConnectionStatus.ready.color == .secondary)
        #expect(ConnectionStatus.ready.reason == nil)
        #expect(ConnectionStatus.connected.systemImage == "checkmark.circle.fill")
        #expect(ConnectionStatus.connected.color == .green)
        #expect(ConnectionStatus.connected.reason == nil)
    }
}
