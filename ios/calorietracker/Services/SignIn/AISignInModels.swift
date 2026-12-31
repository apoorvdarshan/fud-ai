import CryptoKit
import Foundation
import Security

/// The providers people can sign in to instead of pasting a key. See docs/ai-sign-in.md.
enum AISignInProvider: String, CaseIterable {
    case openRouter = "openrouter"
    case huggingFace = "huggingface"

    init?(_ provider: AIProvider) {
        switch provider {
        case .openrouter: self = .openRouter
        case .huggingface: self = .huggingFace
        default: return nil
        }
    }

    var ai: AIProvider { self == .openRouter ? .openrouter : .huggingface }
    var name: String { ai.displayName }

    /// The page on our site the provider sends people back to. It opens `fudai://ai-sign-in/<provider>`.
    var returnURL: String { "https://www.fud-ai.app/ai-sign-in/\(rawValue)" }
}

/// What a Hugging Face sign-in gives us. Its description leaves the tokens out.
nonisolated struct HuggingFaceSession: Codable, Equatable, CustomStringConvertible, CustomReflectable {
    var accessToken: String
    var refreshToken: String?
    var expiresAt: Date
    /// Hugging Face refused to renew it, so the person has to sign in again.
    var ended = false

    var description: String { "HuggingFaceSession(expiresAt: \(expiresAt), ended: \(ended))" }
    var customMirror: Mirror { Mirror(self, children: ["expiresAt": expiresAt, "ended": ended]) }
}

/// One sign-in, from opening the browser to swapping its code. It is only kept in memory: the
/// browser belongs to the app, so it closes when the app does. The verifier is the secret that
/// makes the returned code usable.
struct AISignInAttempt {
    let provider: AISignInProvider
    let state = PKCE.random()
    let verifier = PKCE.random()
    let startedAt: Date

    /// As long as the providers' codes last.
    static let lifetime: TimeInterval = 10 * 60

    /// Takes the code out of `fudai://ai-sign-in/<provider>?code=…&state=…`.
    func code(from link: URL, now: Date) throws(AISignInProblem) -> String {
        try Self.code(from: link, provider: provider.rawValue, state: state, startedAt: startedAt, now: now)
    }

    /// COROS's sign-in comes back the same way.
    static func code(
        from link: URL, provider: String, state: String, startedAt: Date, now: Date
    ) throws(AISignInProblem) -> String {
        guard link.scheme == "fudai", link.host() == "ai-sign-in", link.path() == "/\(provider)" else {
            throw .failed
        }
        let query = URLComponents(url: link, resolvingAgainstBaseURL: false)?.queryItems ?? []
        func value(_ name: String) -> String? { query.first { $0.name == name }?.value.flatMap { $0.isEmpty ? nil : $0 } }
        let code = value("error") == nil ? value("code") : nil
        // OpenRouter leaves the state out when the person says no; a code never comes without it.
        guard value("state").map({ PKCE.same($0, state) }) ?? (code == nil),
              (0...lifetime).contains(now.timeIntervalSince(startedAt)) else { throw .expired }
        guard let code else { throw .refused }
        return code
    }
}

/// Proof Key for Code Exchange (RFC 7636), always S256.
nonisolated enum PKCE {
    /// 32 random bytes as 43 URL-safe characters.
    static func random() -> String {
        base64URL(SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) })
    }

    static func challenge(_ verifier: String) -> String {
        base64URL(Data(SHA256.hash(data: Data(verifier.utf8))))
    }

    /// Lowercase hex SHA-256, which OpenRouter uses in the address of a key's page.
    static func hexHash(_ value: String) -> String {
        SHA256.hash(data: Data(value.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    static func same(_ a: String, _ b: String) -> Bool {
        SHA256.hash(data: Data(a.utf8)) == SHA256.hash(data: Data(b.utf8))
    }

    private static func base64URL(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}

/// Why a sign-in didn't work out. Nothing is saved in any of these cases.
nonisolated enum AISignInProblem: Error, CaseIterable {
    /// The browser was closed.
    case cancelled
    /// The provider, or the person on its page, said no.
    case refused
    /// The code or the attempt is too old, was used before, or belongs to another attempt.
    case expired
    case offline
    case failed

    func message(_ provider: String) -> String {
        switch self {
        case .cancelled: String(localized: "Sign-in cancelled. Nothing changed.", table: "AISignIn")
        case .refused: String(localized: "\(provider) did not allow the sign-in. Nothing changed.", table: "AISignIn")
        case .expired: String(localized: "That sign-in has expired. Please try again.", table: "AISignIn")
        case .offline: String(localized: "Could not reach \(provider). Check your connection and try again.", table: "AISignIn")
        case .failed: String(localized: "Could not sign in with \(provider). Please try again.", table: "AISignIn")
        }
    }
}
