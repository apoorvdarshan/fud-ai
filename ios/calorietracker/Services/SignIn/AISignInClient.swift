import Foundation

/// The requests to OpenRouter and Hugging Face. They go straight there, never through our site.
struct AISignInClient {
    /// A file on our site that describes the app to Hugging Face: `web/.well-known/oauth-cimd`.
    static let huggingFaceClientID = "https://www.fud-ai.app/.well-known/oauth-cimd"

    var now: () -> Date = Date.init
    /// Sends a request and gives back the body and status code. Tests answer it themselves.
    var send: (URLRequest) async throws -> (Data, Int) = Self.sendOverNetwork

    /// The page to open in the browser. The verifier stays out of it.
    func signInURL(for attempt: AISignInAttempt) -> URL {
        var page: URLComponents
        switch attempt.provider {
        case .openRouter:
            page = URLComponents(string: "https://openrouter.ai/auth")!
            // No limit is suggested: the person picks one on OpenRouter's page.
            page.queryItems = [
                URLQueryItem(name: "callback_url", value: attempt.provider.returnURL),
                URLQueryItem(name: "key_label", value: "Fud AI"),
            ]
        case .huggingFace:
            page = URLComponents(string: "https://huggingface.co/oauth/authorize")!
            page.queryItems = [
                URLQueryItem(name: "client_id", value: Self.huggingFaceClientID),
                URLQueryItem(name: "redirect_uri", value: attempt.provider.returnURL),
                URLQueryItem(name: "response_type", value: "code"),
                URLQueryItem(name: "scope", value: "inference-api"),
            ]
        }
        page.queryItems? += [
            URLQueryItem(name: "state", value: attempt.state),
            URLQueryItem(name: "code_challenge", value: PKCE.challenge(attempt.verifier)),
            URLQueryItem(name: "code_challenge_method", value: "S256"),
        ]
        return page.url!
    }

    /// Swaps the code for an API key on the person's own OpenRouter account.
    func openRouterKey(code: String, verifier: String) async throws(AISignInProblem) -> String {
        var request = URLRequest(url: URL(string: "https://openrouter.ai/api/v1/auth/keys")!)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try? JSONEncoder().encode([
            "code": code, "code_verifier": verifier, "code_challenge_method": "S256",
        ])
        struct Reply: Decodable { let key: String }
        let (data, status) = try await post(request)
        try checkCode(status)
        guard let key = (try? JSONDecoder().decode(Reply.self, from: data))?.key, !key.isEmpty else { throw .failed }
        return key
    }

    func huggingFaceSession(code: String, verifier: String) async throws(AISignInProblem) -> HuggingFaceSession {
        let (data, status) = try await post(form("token", [
            "grant_type": "authorization_code",
            "code": code,
            "redirect_uri": AISignInProvider.huggingFace.returnURL,
            "code_verifier": verifier,
        ]))
        try checkCode(status)
        guard let session = session(from: data) else { throw .failed }
        return session
    }

    /// A new session for one that is about to expire. Throws `.expired` only when Hugging Face
    /// says this sign-in is over, and `.refused` for any other no, which may pass.
    func refresh(_ old: HuggingFaceSession) async throws(AISignInProblem) -> HuggingFaceSession {
        guard let refreshToken = old.refreshToken else { throw .expired }
        let (data, status) = try await post(form("token", ["grant_type": "refresh_token", "refresh_token": refreshToken]))
        guard (200..<300).contains(status) else {
            struct Reply: Decodable { let error: String }
            if (try? JSONDecoder().decode(Reply.self, from: data))?.error == "invalid_grant" { throw .expired }
            throw [400, 401, 403].contains(status) ? .refused : .failed
        }
        guard var session = session(from: data) else { throw .failed }
        session.refreshToken = session.refreshToken ?? refreshToken
        return session
    }

    /// Best effort: the refresh token takes its access tokens with it.
    func revoke(_ session: HuggingFaceSession) async {
        _ = try? await post(form("revoke", [
            "token": session.refreshToken ?? session.accessToken,
            "token_type_hint": session.refreshToken == nil ? "access_token" : "refresh_token",
        ]))
    }

    private func form(_ endpoint: String, _ fields: [String: String]) -> URLRequest {
        var request = URLRequest(url: URL(string: "https://huggingface.co/oauth/\(endpoint)")!)
        request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        request.httpBody = Self.formBody(fields.merging(["client_id": Self.huggingFaceClientID]) { $1 })
        return request
    }

    static func formBody(_ fields: [String: String]) -> Data {
        let unreserved = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        return Data(fields
            .map { "\($0)=\($1.addingPercentEncoding(withAllowedCharacters: unreserved) ?? "")" }
            .joined(separator: "&").utf8)
    }

    private func post(_ request: URLRequest) async throws(AISignInProblem) -> (Data, Int) {
        var request = request
        request.httpMethod = "POST"
        request.timeoutInterval = 20
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        // The system's error could name the request, so it isn't kept.
        do { return try await send(request) } catch { throw .offline }
    }

    /// Providers answer an unknown, used or expired code with a 4xx.
    private func checkCode(_ status: Int) throws(AISignInProblem) {
        guard !(200..<300).contains(status) else { return }
        throw (400..<500).contains(status) && status != 408 && status != 429 ? .expired : .failed
    }

    private func session(from data: Data) -> HuggingFaceSession? {
        struct Reply: Decodable {
            let access_token: String
            let refresh_token: String?
            let expires_in: Double?
        }
        guard let reply = try? JSONDecoder().decode(Reply.self, from: data), !reply.access_token.isEmpty else { return nil }
        let seconds = reply.expires_in.flatMap { $0 > 0 ? $0 : nil } ?? 3_600
        return HuggingFaceSession(
            accessToken: reply.access_token,
            refreshToken: reply.refresh_token.flatMap { $0.isEmpty ? nil : $0 },
            expiresAt: now().addingTimeInterval(min(seconds, 365 * 86_400))
        )
    }

    // MARK: - Network

    /// No cookies, no cache on disk, and no redirects: a code or token is only ever sent to the
    /// address it is meant for.
    private static let network: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.httpCookieStorage = nil
        configuration.urlCache = nil
        return URLSession(configuration: configuration, delegate: NoRedirects(), delegateQueue: nil)
    }()

    static func sendOverNetwork(_ request: URLRequest) async throws -> (Data, Int) {
        let (data, response) = try await network.data(for: request)
        return (data, (response as? HTTPURLResponse)?.statusCode ?? 0)
    }

    private nonisolated final class NoRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(
            _ session: URLSession, task: URLSessionTask,
            willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
            completionHandler: @escaping (URLRequest?) -> Void
        ) { completionHandler(nil) }
    }
}
