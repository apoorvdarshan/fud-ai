import Foundation

/// Stable categories keep remote response bodies out of user-facing messages. Only `accessRefused` can
/// come with the provider's reason.
enum AIErrorKind: String, CaseIterable {
    case noKey = "ai.error.no_key"
    case imageConversion = "ai.error.image_conversion"
    case invalidResponse = "ai.error.invalid_response"
    case invalidURL = "ai.error.invalid_url"
    case offline = "ai.error.offline"
    case connection = "ai.error.connection"
    case timeout = "ai.error.timeout"
    case credits = "ai.error.credits"
    case dailyQuota = "ai.error.daily_quota"
    case quota = "ai.error.quota"
    case modelUnavailable = "ai.error.model"
    case rateLimited = "ai.error.rate_limit"
    case keyRejected = "ai.error.key_rejected"
    /// The key works, but not for this model, plan, region or account.
    case accessRefused = "ai.error.access_refused"
    case signInHuggingFace = "ai.error.sign_in_hugging_face"
    case signInOpenRouter = "ai.error.sign_in_openrouter"
    case overloaded = "ai.error.overloaded"
    case generic = "ai.error.generic"
    case localUnavailable = "ai.error.local_unavailable"
    case unsupportedDevice = "ai.error.unsupported_device"
    case truncated = "ai.error.truncated"
    case textOnly = "ai.error.text_only"
    case modelTextOnly = "ai.error.model_text_only"

    var defaultMessage: String {
        switch self {
        case .noKey: "No API key configured. Add your key in Settings → AI Models."
        case .imageConversion: "Failed to process the image. Try another photo."
        case .invalidResponse: "Could not understand the AI response. Please try again."
        case .invalidURL: "Invalid API URL. Check your provider settings."
        case .offline: "You appear to be offline. Check your connection and try again."
        case .connection: "Could not connect to the AI provider. Check your connection and provider URL, then try again."
        case .timeout: "The AI took too long to respond. Try again, or raise the request timeout in Settings → AI Models."
        case .credits: "Your AI account is out of credits. Top up, or switch provider in Settings → AI Models."
        case .dailyQuota: "Your AI account’s daily quota is used up. Try again tomorrow, or switch provider in Settings → AI Models."
        case .quota: "Your AI account’s usage quota was exceeded. Check your provider’s limits, or switch provider in Settings → AI Models."
        case .modelUnavailable: "The selected model or API endpoint is unavailable. Check the model and API URL in Settings → AI Models."
        case .rateLimited: "Rate limit hit on your API key. Wait a minute, or switch provider in Settings → AI Models. If you use a free tier, check whether its daily quota is used up."
        case .keyRejected: "Your API key was rejected. Open Settings → AI Models and re-paste a valid key."
        case .accessRefused: "The AI provider refused access. Your key may not include this model, plan or region. Check your account with the provider, or pick another model in Settings → AI Models."
        case .signInHuggingFace: "Sign in to Hugging Face again in Settings → AI Models."
        case .signInOpenRouter: "Sign in to OpenRouter again in Settings → AI Models."
        case .overloaded: "The AI provider is overloaded right now. We retried a few times — try again in a minute, or switch provider/model in Settings → AI Models."
        case .generic: "The AI request failed. Try again, or switch provider in Settings → AI Models."
        case .localUnavailable: "The on-device AI runtime is unavailable. Check the downloaded model in Settings → AI Models."
        case .unsupportedDevice: "Apple Intelligence requires iOS 26 or later on a supported iPhone."
        case .truncated: "The AI response was truncated twice. Try a shorter input or another model."
        case .textOnly: "Apple Intelligence is available for text-only requests."
        case .modelTextOnly: "This AI model only accepts text. Describe the meal or select a model that accepts photos."
        }
    }
    var message: String {
        NSLocalizedString(rawValue, tableName: "AIErrorMessages", bundle: .main, value: defaultMessage, comment: "Actionable AI request error")
    }

    /// - Parameter reason: the provider's own words from `ProviderReason.shown`, if it gave any.
    static func accessRefusedMessage(_ reason: String?) -> String {
        guard let reason else { return accessRefused.message }
        let format = NSLocalizedString("ai.error.access_refused_reason", tableName: "AIErrorMessages", bundle: .main,
            value: "The AI provider refused access: “%@”. Check your account with the provider, or pick another model in Settings → AI Models.",
            comment: "%@ is the reason in the words of the AI provider")
        return String(format: format, reason)
    }

    static func classify(status: Int, raw: String) -> AIErrorKind { classify(status: status, raw: raw, message: raw) }

    /// - Parameter message: the provider's own text in `raw`, or nil when it sent none that can be read.
    static func classify(status: Int, raw: String, message: String?) -> AIErrorKind {
        let text = raw.lowercased()
        let said = status == 400 ? text : (message ?? "").lowercased()
        func isAbout(_ pattern: String, _ text: String) -> Bool { text.range(of: pattern, options: .regularExpression) != nil }
        func has(_ markers: String...) -> Bool { markers.contains { text.contains($0) } }
        // OpenRouter's 403 for a spending limit the person set on the key.
        if has("key limit exceeded") { return has("daily") ? .dailyQuota : .quota }
        if [400, 401, 403].contains(status),
           isAbout(keyProblem, said.replacingOccurrences(of: "[_-]", with: " ", options: .regularExpression)) { return .keyRejected }
        if status == 403, !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return .accessRefused }
        if status == 401, isAbout(accessProblem, said) { return .accessRefused }
        if status == 401 || status == 403 { return .keyRejected }
        if status == 402 || has("insufficient credits", "insufficient credit", "credit balance is too low", "out of credits", "insufficient balance", "billing_hard_limit_reached") { return .credits }
        if has("quota", "limit", "resource_exhausted") && has("daily", "per day", "per_day", "perday", "requestsperday") { return .dailyQuota }
        if has("quota exceeded", "quota_exceeded", "exceeded your current quota", "insufficient_quota") { return .quota }
        if status == 404 { return .modelUnavailable }
        if status == 429 { return .rateLimited }
        if status == 503 || status == 529 { return .overloaded }
        return .generic
    }

    private static let keyProblem = "(invalid|incorrect|wrong|expired) (x )?(api|subscription) key"
        + "|api key( you)?( provided)?( is| has| was)? (not valid|invalid|incorrect|expired)"

    /// What a 401 says when the key itself is fine.
    private static let accessProblem = #"\b(models?|plan|tier|region|country|permissions?|organi[sz]ation|workspace|project"#
        + #"|subscription|billing|suspended|inactive|scopes?|not (allowed|available|enabled)|ip address)\b"#

    static func network(_ error: Error) -> AIErrorKind {
        let nsError = error as NSError
        guard nsError.domain == NSURLErrorDomain else { return .connection }
        switch nsError.code {
        case URLError.timedOut.rawValue: return .timeout
        case URLError.notConnectedToInternet.rawValue, URLError.cannotFindHost.rawValue, URLError.dnsLookupFailed.rawValue: return .offline
        default: return .connection
        }
    }
}

/// The primary and every backup failed.
struct AnalysisFallbackError: LocalizedError {
    let primaryName: String
    let fallbackName: String
    var backupCount = 1
    let detail: String
    /// The kind of the reason in `detail`.
    var kind: AIErrorKind?

    var errorDescription: String? {
        if backupCount > 1 {
            let format = NSLocalizedString("ai.error.all_failed", tableName: "AIErrorMessages", bundle: .main,
                value: "%1$@ and all backups failed. %2$@", comment: "The main AI provider and two or more backups failed; its name and actionable error")
            return String(format: format, primaryName, detail)
        }
        let format = NSLocalizedString("ai.error.both_failed", tableName: "AIErrorMessages", bundle: .main,
            value: "%1$@ and fallback %2$@ both failed. %3$@", comment: "Both AI providers failed; provider names and actionable error")
        return String(format: format, primaryName, fallbackName, detail)
    }
}
