import Foundation
import UIKit

/// Where keys and tokens are kept: the Keychain, or memory in tests.
struct AIKeyStorage {
    var load: (String) -> String? = KeychainHelper.load
    var save: (String, String) -> Bool = KeychainHelper.save
    var delete: (String) -> Bool = KeychainHelper.delete
}

/// The key of every AI provider, and Sign In with OpenRouter and Hugging Face as an alternative
/// to pasting one. OpenRouter hands over a normal API key, which is saved where a pasted one
/// goes. Hugging Face hands over tokens that expire, which `requestKey` renews before a request.
@Observable
final class AISignIn {
    static let shared = AISignIn()

    /// Long enough for a Coach answer that looks things up over several requests.
    static let renewEarly: TimeInterval = 5 * 60

    private static let huggingFaceKey = "ai_sign_in_huggingface"
    /// A hash of the key that came from the sign-in, so a key pasted later doesn't count as one.
    private static let openRouterKey = "ai_sign_in_openrouter"

    /// The provider that is being signed in to right now.
    private(set) var working: AISignInProvider?
    /// Goes up whenever a saved key changed, so a screen that read one reads it again.
    private var revision = 0

    @ObservationIgnored private let storage: AIKeyStorage
    @ObservationIgnored private let client: AISignInClient
    @ObservationIgnored private var renewal: Task<HuggingFaceSession, Error>?

    init(storage: AIKeyStorage = AIKeyStorage(), client: AISignInClient = AISignInClient()) {
        self.storage = storage
        self.client = client
    }

    // MARK: - Saved keys

    /// The saved key. After a Hugging Face sign-in it is the last access token, which may have
    /// expired: `requestKey` gives the one to send.
    func key(for provider: AIProvider) -> String? {
        _ = revision
        return (provider == .huggingface ? huggingFaceSession?.accessToken : nil)
            ?? storage.load(Self.name(provider)).map(AIProviderSettings.cleanKey)
    }

    /// Saves a pasted key, or removes it with nil. Either way it takes the place of a sign-in,
    /// unless a screen only saves the key it was given again.
    func setKey(_ pasted: String?, for provider: AIProvider) -> Bool {
        let key = pasted.map(AIProviderSettings.cleanKey)
        if let key, !key.isEmpty, key == self.key(for: provider) { return true }
        let name = Self.name(provider)
        let saved = if let key, !key.isEmpty { storage.save(name, key) } else { storage.delete(name) }
        guard saved else { return false }
        revision += 1
        switch provider {
        case .openrouter:
            _ = storage.delete(Self.openRouterKey)
        case .huggingface:
            if let old = huggingFaceSession, replaceHuggingFaceSession(old, with: nil) { revoke(old) }
        default:
            break
        }
        return true
    }

    func isSignedIn(_ provider: AIProvider) -> Bool {
        _ = revision
        switch provider {
        case .openrouter:
            guard let hash = storage.load(Self.openRouterKey), let key = key(for: .openrouter) else { return false }
            return hash == PKCE.hexHash(key)
        case .huggingface:
            return huggingFaceSession != nil
        default:
            return false
        }
    }

    private static func name(_ provider: AIProvider) -> String { "apikey_" + provider.rawValue }

    var huggingFaceSession: HuggingFaceSession? {
        storage.load(Self.huggingFaceKey).flatMap { try? JSONDecoder().decode(HuggingFaceSession.self, from: Data($0.utf8)) }
    }

    /// Swaps `old` for its renewed tokens, or removes it with nil, unless something else is saved by now.
    private func replaceHuggingFaceSession(_ old: HuggingFaceSession?, with new: HuggingFaceSession?) -> Bool {
        guard huggingFaceSession == old else { return false }
        guard let new else { return storage.delete(Self.huggingFaceKey) }
        guard let data = try? JSONEncoder().encode(new) else { return false }
        return storage.save(Self.huggingFaceKey, String(decoding: data, as: UTF8.self))
    }

    // MARK: - Signing in

    /// Opens the provider's page, waits for the person to come back and saves what they bring.
    /// - Parameter browser: opens a page and returns the `fudai://` link it ends on.
    /// - Returns: what went wrong, or nil when it worked.
    func signIn(with provider: AISignInProvider, browser: (URL) async throws(AISignInProblem) -> URL) async -> AISignInProblem? {
        guard working == nil else { return .cancelled }
        working = provider
        defer { working = nil }
        let attempt = AISignInAttempt(provider: provider, startedAt: client.now())
        do {
            let link = try await browser(client.signInURL(for: attempt))
            let code = try attempt.code(from: link, now: client.now())
            switch provider {
            case .openRouter:
                let key = try await client.openRouterKey(code: code, verifier: attempt.verifier)
                try save(openRouterKey: key)
            case .huggingFace:
                let session = try await client.huggingFaceSession(code: code, verifier: attempt.verifier)
                try save(session)
            }
            revision += 1
            return nil
        } catch {
            return error
        }
    }

    private func save(openRouterKey key: String) throws(AISignInProblem) {
        guard storage.save(Self.name(.openrouter), key) else { throw .failed }
        _ = storage.save(Self.openRouterKey, PKCE.hexHash(key))
    }

    private func save(_ session: HuggingFaceSession) throws(AISignInProblem) {
        let old = huggingFaceSession
        guard replaceHuggingFaceSession(old, with: session) else { throw .failed }
        _ = storage.delete(Self.name(.huggingface))
        if let old { revoke(old) }
    }

    // MARK: - Using it

    /// Runs a request with the key to send. For a Hugging Face sign-in that is its access token,
    /// renewed first when it is about to expire; for everything else it is `saved`. A signed-in
    /// person has no key to paste again, so a rejected one asks them to sign in instead.
    func withKey<Answer, Failure: AIRequestFailure>(
        for provider: AIProvider, saved: String?, failure: Failure.Type, request: (String?) async throws -> Answer
    ) async throws -> Answer {
        var key = saved
        do {
            key = try await requestKey(for: provider, saved: saved)
        } catch let error as RenewalError {
            throw Failure.requestFailed(error.kind)
        }
        do {
            return try await request(key)
        } catch let error as Failure where error.kind == .keyRejected && isSignedIn(provider) {
            throw Failure.requestFailed(provider == .huggingface ? .signInHuggingFace : .signInOpenRouter)
        }
    }

    struct RenewalError: Error { let kind: AIErrorKind }

    func requestKey(for provider: AIProvider, saved: String?) async throws -> String? {
        guard provider == .huggingface, let session = huggingFaceSession else { return saved }
        if isFresh(session) { return session.accessToken }
        // One renewal for all requests that wait for it. It runs on its own, so cancelling a
        // request can't lose a token Hugging Face just replaced.
        let task = renewal ?? Task {
            defer { renewal = nil }
            return try await renew(session)
        }
        renewal = task
        return try await task.value.accessToken
    }

    private func isFresh(_ session: HuggingFaceSession) -> Bool {
        !session.ended && client.now() < session.expiresAt.addingTimeInterval(-Self.renewEarly)
    }

    private func renew(_ current: HuggingFaceSession) async throws -> HuggingFaceSession {
        if current.ended { throw RenewalError(kind: .signInHuggingFace) }
        // Keeps running when the person leaves the app right after sending a photo.
        let background = UIApplication.shared.beginBackgroundTask(withName: "Hugging Face sign-in")
        defer { UIApplication.shared.endBackgroundTask(background) }
        let fresh: HuggingFaceSession
        do {
            fresh = try await client.refresh(current)
        } catch AISignInProblem.expired {
            var ended = current
            ended.ended = true
            _ = replaceHuggingFaceSession(current, with: ended)
            revision += 1
            throw RenewalError(kind: .signInHuggingFace)
        } catch {
            // Renewed a little early, so it may still work.
            if client.now() < current.expiresAt { return current }
            let kind: AIErrorKind = switch error {
            case .refused: .signInHuggingFace
            case .offline: .connection
            default: .generic
            }
            throw RenewalError(kind: kind)
        }
        // Saved before it is used: Hugging Face may already have retired the old refresh token.
        guard replaceHuggingFaceSession(current, with: fresh) else {
            // Signed out, or a key was pasted, in the meantime.
            revoke(fresh)
            throw RenewalError(kind: .noKey)
        }
        return fresh
    }

    // MARK: - Signing out

    /// Signs out on this phone, also without a connection. OpenRouter has no way to delete the
    /// key from here, so its page is returned for the person to remove it.
    func signOut(of provider: AISignInProvider) async -> URL? {
        switch provider {
        case .openRouter:
            let page = isSignedIn(.openrouter) ? key(for: .openrouter).flatMap {
                URL(string: "https://openrouter.ai/keys/\(PKCE.hexHash($0))")
            } : nil
            _ = setKey(nil, for: .openrouter)
            return page
        case .huggingFace:
            // Waits for a renewal, whose new tokens would otherwise outlive this. Hugging Face is
            // told in the background, so a bad connection doesn't keep the tokens on the phone.
            _ = try? await renewal?.value
            if let session = huggingFaceSession, replaceHuggingFaceSession(session, with: nil) {
                revision += 1
                revoke(session)
            }
            return nil
        }
    }

    private func revoke(_ session: HuggingFaceSession) {
        Task { await client.revoke(session) }
    }
}

/// The errors of food analysis and Coach, which name an AI problem the same way.
protocol AIRequestFailure: Error {
    static func requestFailed(_ kind: AIErrorKind) -> Self
    var kind: AIErrorKind? { get }
}

extension GeminiService.AnalysisError: AIRequestFailure {
    var kind: AIErrorKind? { if case .requestFailed(let kind) = self { kind } else { nil } }
}

extension ChatService.ChatError: AIRequestFailure {
    var kind: AIErrorKind? { if case .requestFailed(let kind) = self { kind } else { nil } }
}
