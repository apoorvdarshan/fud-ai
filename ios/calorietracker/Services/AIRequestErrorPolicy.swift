import Foundation

/// What to tell the person when no model gave a usable answer.
enum AIRequestErrorPolicy {
    /// One error for all the models that were tried, in order. `providers` are theirs.
    static func errorToSurface(_ errors: [Error], providers: [AIProvider]) -> Error {
        guard errors.count > 1 else { return errors.first ?? AIBackupPlan.AllFailed(errors: []) }
        let chosen = mostUseful(errors, providers: providers)
        // Remote response bodies stay out of the message, but a model on the phone explains itself.
        let detail = (chosen as? GeminiService.AnalysisError)?.localizedDescription
            ?? (providers[0].localGemmaVariant != nil || chosen is ChatService.ChatError
                ? chosen.localizedDescription : AIErrorKind.generic.message)
        return AnalysisFallbackError(
            primaryName: providers[0].displayName, fallbackName: providers[1].displayName,
            backupCount: errors.count - 1, detail: detail, kind: AIErrorKind(chosen)
        )
    }

    /// Coach shows the plain reason with one backup, as it always did.
    static func coachErrorToSurface(_ errors: [Error], providers: [AIProvider]) -> Error {
        errors.count == 2 ? mostUseful(errors, providers: providers) : errorToSurface(errors, providers: providers)
    }

    /// A failed remote backup must not hide the actionable failure of a primary on this phone.
    /// Otherwise it is the last error, or with several backups the last one that says what to do.
    static func mostUseful(_ errors: [Error], providers: [AIProvider]) -> Error {
        errors[AIBackupPlan.reasonToShow(
            vague: errors.map { [nil, .generic, .invalidResponse].contains(AIErrorKind($0)) },
            primaryIsOnPhone: providers.first?.localGemmaVariant != nil
        )]
    }
}

extension AIErrorKind {
    /// The kind of an error from a request, or nil when it isn't one of these.
    init?(_ error: Error) {
        switch error {
        case let error as AnalysisFallbackError:
            guard let kind = error.kind else { return nil }
            self = kind
        case GeminiService.AnalysisError.noAPIKey, ChatService.ChatError.noAPIKey: self = .noKey
        case GeminiService.AnalysisError.imageConversionFailed: self = .imageConversion
        case GeminiService.AnalysisError.invalidResponse, ChatService.ChatError.invalidResponse: self = .invalidResponse
        case GeminiService.AnalysisError.networkError(let cause), ChatService.ChatError.networkError(let cause): self = .network(cause)
        case GeminiService.AnalysisError.apiError(let raw), ChatService.ChatError.apiError(let raw): self = .classify(status: 0, raw: raw)
        case GeminiService.AnalysisError.accessRefused, ChatService.ChatError.accessRefused: self = .accessRefused
        case GeminiService.AnalysisError.requestFailed(let kind), ChatService.ChatError.requestFailed(let kind): self = kind
        default: return nil
        }
    }

    /// The person's own free or paid allowance ran out, so another model would help.
    var isLimit: Bool { [.dailyQuota, .quota, .rateLimited].contains(self) }
}
