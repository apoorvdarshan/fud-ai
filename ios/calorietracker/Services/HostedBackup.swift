import Foundation

/// The model on this iPhone that answers when hosted AI can't be reached. It is separate from the
/// backups of someone's own keys, so an outage never sends anything to their paid providers.
enum HostedBackup {
    static let settingKey = "hostedAIBackup"
    private static let off = "off"
    private static let models: [AIProvider] = [.appleIntelligence, .gemma4Local, .gemma4E4BLocal]

    // MARK: Setting

    /// Nil when it is off. Apple Intelligence until something else is chosen, and in place of a
    /// Gemma model that was deleted or isn't on this phone after a restore.
    static func choice(
        in defaults: UserDefaults = .standard, isReady: (AIProvider) -> Bool = { $0.runsOnThisPhoneNow }
    ) -> AIProvider? {
        let saved = defaults.string(forKey: settingKey)
        if saved == off { return nil }
        guard let model = saved.flatMap(AIProvider.init(rawValue:)), models.contains(model), isReady(model) else {
            return .appleIntelligence
        }
        return model
    }

    static func choose(_ model: AIProvider?, in defaults: UserDefaults = .standard) {
        defaults.set(model?.rawValue ?? off, forKey: settingKey)
    }

    /// What Settings lists on this phone. Apple Intelligence is there while it is turned off or downloading too.
    static var offered: [AIProvider] {
        models.filter { $0 == .appleIntelligence ? supportsAppleIntelligence : $0.runsOnThisPhoneNow }
    }

    static var supportsAppleIntelligence: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) { return OnDeviceAIService.isSupported }
        #endif
        return false
    }

    /// What keeps Apple Intelligence from answering right now.
    static var appleIntelligenceIssue: String? {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *), !OnDeviceAIService.isAvailable { return OnDeviceAIService.availabilityDescription }
        #endif
        return nil
    }

    /// The chosen model, when it can answer a request with this many photos now.
    static func ready(photos: Int) -> AIProviderSettings.RequestConfig? {
        guard let model = choice(), model.runsOnThisPhoneNow, photos == 0 || model.supportsVision else { return nil }
        return .init(provider: model, model: model.defaultTextModel, baseURL: model.baseURL, apiKey: nil)
    }

    // MARK: Requests

    /// Everything asked for one meal, message or workout.
    final class Request {
        fileprivate var switched: (to: AIProviderSettings.RequestConfig, because: Error)?
        /// The model that took over, nil while hosted AI answers.
        var answeredBy: AIProvider? { switched?.to.provider }
    }

    @TaskLocal static var request: Request?

    /// Runs `task` as one request, so hosted AI isn't asked again once the backup took over.
    static func track<Answer>(_ request: Request = Request(), _ task: () async throws -> Answer) async throws -> Answer {
        try await $request.withValue(request) { try await task() }
    }

    /// Only an outage or a missing connection. Limits, plans, sign-in and refused requests keep their own screens.
    static func stepsIn(for error: Error) -> Bool {
        switch error {
        case HostedAIServiceError.upstreamUnavailable, HostedAIServiceError.serviceFailed: true
        case let error as URLError: error.code != .cancelled
        default: false
        }
    }

    /// Asks hosted AI, then the backup when hosted AI can't be reached. When the backup can't answer
    /// either, the person sees what went wrong with hosted AI, as without a backup.
    static func answer<Answer>(
        photos: Int,
        backup: (_ photos: Int) -> AIProviderSettings.RequestConfig? = { ready(photos: $0) },
        hosted: () async throws -> Answer,
        onDevice: (AIProviderSettings.RequestConfig) async throws -> Answer
    ) async throws -> Answer {
        let switched: (to: AIProviderSettings.RequestConfig, because: Error)
        if let earlier = request?.switched {
            switched = earlier
        } else {
            do {
                return try await hosted()
            } catch {
                guard !Task.isCancelled, stepsIn(for: error), let model = backup(photos) else { throw error }
                switched = (model, error)
            }
        }
        do {
            let answer = try await onDevice(switched.to)
            request?.switched = switched
            return answer
        } catch let question as WorkoutClarification {
            // A question back to the person is an answer too.
            request?.switched = switched
            throw question
        } catch {
            if error is CancellationError || Task.isCancelled { throw CancellationError() }
            throw switched.because
        }
    }
}

enum HostedBackupText {
    static let table = "HostedBackup"

    /// Without "(On-Device)", for use in a sentence.
    private static func name(_ model: AIProvider) -> String {
        model == .appleIntelligence ? String(localized: "Apple Intelligence", table: table) : "Gemma 4"
    }

    static func foodNote(_ model: AIProvider) -> String {
        String(localized: "Answered by \(name(model)) because Fud AI’s service couldn’t be reached. Check the numbers.", table: table)
    }

    static func coachNote(_ model: AIProvider) -> String {
        String(localized: "Answered by \(name(model)) because Fud AI’s service couldn’t be reached.", table: table)
    }
}
