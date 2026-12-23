import Foundation
import Testing
@testable import calorietracker

/// Signs in with a fake OpenRouter and Hugging Face, and a fake browser and Keychain.
@MainActor
struct AISignInTests {
    /// Everything outside the app that a sign-in touches.
    @MainActor
    private final class World {
        var now = Date(timeIntervalSince1970: 1_800_000_000)
        var disk: [String: String] = [:]
        var diskIsFull = false
        /// Answers in order. A nil one is a connection that fails.
        var replies: [(status: Int, body: String)?] = []
        var delay = Duration.zero
        private(set) var requests: [URLRequest] = []
        private(set) lazy var signIn = AISignIn(
            storage: AIKeyStorage(
                load: { self.disk[$0] },
                save: {
                    if self.diskIsFull { return false }
                    self.disk[$0] = $1
                    return true
                },
                delete: { self.disk[$0] = nil; return true }
            ),
            client: AISignInClient(now: { self.now }, send: { request in
                self.requests.append(request)
                let reply = self.replies.isEmpty ? nil : self.replies.removeFirst()
                try await Task.sleep(for: self.delay)
                guard let reply else { throw URLError(.notConnectedToInternet) }
                return (Data(reply.body.utf8), reply.status)
            })
        )

        func save(_ session: HuggingFaceSession) throws {
            disk["ai_sign_in_huggingface"] = String(decoding: try JSONEncoder().encode(session), as: UTF8.self)
        }

        func session(_ name: String, expiresIn: TimeInterval = 3_600) -> HuggingFaceSession {
            HuggingFaceSession(accessToken: "access-\(name)", refreshToken: "refresh-\(name)", expiresAt: now + expiresIn)
        }

        func form(_ index: Int) -> [String: String] {
            var form = URLComponents()
            form.percentEncodedQuery = requests[index].httpBody.map { String(decoding: $0, as: UTF8.self) }
            return Self.values(form)
        }

        static func values(_ url: URLComponents) -> [String: String] {
            Dictionary(uniqueKeysWithValues: (url.queryItems ?? []).map { ($0.name, $0.value ?? "") })
        }

        /// Signs in with a person who comes back with the right state and `query`.
        func signIn(with provider: AISignInProvider, query: String = "code=abc") async -> AISignInProblem? {
            await signIn.signIn(with: provider) { page in
                let state = Self.values(URLComponents(url: page, resolvingAgainstBaseURL: false)!)["state"]!
                return URL(string: "fudai://ai-sign-in/\(provider.rawValue)?\(query)&state=\(state)")!
            }
        }

        /// Lets work that runs on its own, such as revoking, reach the fake provider.
        func requests(_ count: Int) async throws -> [URLRequest] {
            for _ in 0..<200 where requests.count < count { try await Task.sleep(for: .milliseconds(10)) }
            return requests
        }

        func requestError(_ provider: AIProvider = .huggingface) async -> AIErrorKind? {
            do {
                _ = try await signIn.withKey(for: provider, saved: nil, failure: GeminiService.AnalysisError.self) { $0 }
                return nil
            } catch { return (error as? GeminiService.AnalysisError)?.kind }
        }
    }

    private let world = World()
    private var signIn: AISignIn { world.signIn }

    // MARK: - The page that opens

    @Test func challengeIsTheOneFromTheStandard() {
        // RFC 7636, appendix B.
        #expect(PKCE.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
        #expect(PKCE.random().range(of: "^[A-Za-z0-9_-]{43}$", options: .regularExpression) != nil)
        #expect(PKCE.random() != PKCE.random())
        #expect(PKCE.hexHash("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }

    @Test func pagesGetTheChallengeAndNeverTheVerifier() {
        for provider in AISignInProvider.allCases {
            let attempt = AISignInAttempt(provider: provider, startedAt: world.now)
            let page = URLComponents(url: AISignInClient().signInURL(for: attempt), resolvingAgainstBaseURL: false)!
            var values = World.values(page)
            #expect(values.removeValue(forKey: "state") == attempt.state)
            #expect(values.removeValue(forKey: "code_challenge") == PKCE.challenge(attempt.verifier))
            #expect(values.removeValue(forKey: "code_challenge_method") == "S256")
            #expect(!page.string!.contains(attempt.verifier))
            switch provider {
            case .openRouter:
                #expect(page.string!.hasPrefix("https://openrouter.ai/auth?"))
                #expect(values == ["callback_url": "https://www.fud-ai.app/ai-sign-in/openrouter", "key_label": "Fud AI"])
            case .huggingFace:
                #expect(page.string!.hasPrefix("https://huggingface.co/oauth/authorize?"))
                #expect(values == [
                    "client_id": "https://www.fud-ai.app/.well-known/oauth-cimd",
                    "redirect_uri": "https://www.fud-ai.app/ai-sign-in/huggingface",
                    "response_type": "code", "scope": "inference-api",
                ])
            }
        }
    }

    // MARK: - Coming back

    @Test func openRouterKeyIsSavedWhereAPastedOneGoes() async throws {
        #expect(signIn.setKey("pasted", for: .openrouter))
        world.replies = [(200, #"{"key":"sk-or-new","user_id":"u"}"#)]
        #expect(await world.signIn(with: .openRouter) == nil)
        let request = try #require(world.requests.first)
        #expect(request.url?.absoluteString == "https://openrouter.ai/api/v1/auth/keys")
        #expect(request.httpMethod == "POST")
        let body = try JSONDecoder().decode([String: String].self, from: try #require(request.httpBody))
        #expect(body["code"] == "abc")
        #expect(body["code_verifier"]?.count == 43)
        #expect(body["code_challenge_method"] == "S256")
        #expect(world.disk["apikey_OpenRouter"] == "sk-or-new")
        #expect(signIn.key(for: .openrouter) == "sk-or-new")
        #expect(signIn.isSignedIn(.openrouter))
        #expect(signIn.working == nil)
    }

    @Test func huggingFaceTokensAreSavedTogetherInPlaceOfAPastedKey() async throws {
        #expect(signIn.setKey("pasted", for: .huggingface))
        world.replies = [(200, #"{"access_token":"a1","refresh_token":"r1","expires_in":28800,"token_type":"bearer"}"#)]
        #expect(await world.signIn(with: .huggingFace, query: "code=a%2Bb%26c") == nil)
        #expect(world.requests.first?.url?.absoluteString == "https://huggingface.co/oauth/token")
        var form = world.form(0)
        #expect(form.removeValue(forKey: "code_verifier")?.count == 43)
        #expect(form == [
            "grant_type": "authorization_code", "code": "a+b&c",
            "redirect_uri": "https://www.fud-ai.app/ai-sign-in/huggingface",
            "client_id": "https://www.fud-ai.app/.well-known/oauth-cimd",
        ])
        #expect(signIn.huggingFaceSession == HuggingFaceSession(accessToken: "a1", refreshToken: "r1", expiresAt: world.now + 28_800))
        #expect(signIn.key(for: .huggingface) == "a1")
        #expect(signIn.isSignedIn(.huggingface))
        #expect(world.disk["apikey_Hugging Face"] == nil)
    }

    @Test func anythingButTheRightAnswerIsRefusedBeforeAskingTheProvider() async {
        #expect(signIn.setKey("pasted", for: .openrouter))
        let answers: [(String, AISignInProblem)] = [
            ("fudai://ai-sign-in/openrouter?code=evil&state=wrong", .expired),
            ("fudai://ai-sign-in/openrouter?code=evil", .expired),
            ("fudai://ai-sign-in/openrouter?error=access_denied&state=wrong", .expired),
            ("fudai://ai-sign-in/huggingface?code=evil&state=STATE", .failed),
            ("fudai://add-meal?code=evil&state=STATE", .failed),
            ("https://ai-sign-in/openrouter?code=evil&state=STATE", .failed),
            ("fudai://ai-sign-in/openrouter?error=access_denied&code=evil&state=STATE", .refused),
            // OpenRouter comes back without any values when the person says no.
            ("fudai://ai-sign-in/openrouter", .refused),
        ]
        for (link, expected) in answers {
            let problem = await signIn.signIn(with: .openRouter) { page in
                let state = World.values(URLComponents(url: page, resolvingAgainstBaseURL: false)!)["state"]!
                return URL(string: link.replacingOccurrences(of: "STATE", with: state))!
            }
            #expect(problem == expected, "\(link)")
        }
        #expect(world.requests.isEmpty)
        #expect(signIn.key(for: .openrouter) == "pasted")
        #expect(!signIn.isSignedIn(.openrouter))
    }

    @Test func anAttemptEndsAfterTenMinutes() async {
        let world = world
        let problem = await signIn.signIn(with: .huggingFace) { page in
            world.now += AISignInAttempt.lifetime + 1
            let state = World.values(URLComponents(url: page, resolvingAgainstBaseURL: false)!)["state"]!
            return URL(string: "fudai://ai-sign-in/huggingface?code=abc&state=\(state)")!
        }
        #expect(problem == .expired)
        #expect(world.requests.isEmpty)
    }

    @Test func everyAttemptHasItsOwnState() async {
        var states: Set<String> = []
        for _ in 0..<2 {
            _ = await signIn.signIn(with: .openRouter) { page throws(AISignInProblem) in
                states.insert(World.values(URLComponents(url: page, resolvingAgainstBaseURL: false)!)["state"]!)
                throw .cancelled
            }
        }
        #expect(states.count == 2)
    }

    @Test func aProblemSavesNothing() async throws {
        let old = world.session("old")
        #expect(signIn.setKey("pasted", for: .openrouter))
        try world.save(old)
        #expect(await signIn.signIn(with: .openRouter) { _ throws(AISignInProblem) in throw .cancelled } == .cancelled)
        let answers: [((status: Int, body: String)?, AISignInProblem)] = [
            ((400, #"{"error":"invalid_grant"}"#), .expired),
            ((403, #"{"error":{"code":403,"message":"Invalid code"}}"#), .expired),
            ((429, "{}"), .failed),
            ((500, "oops"), .failed),
            ((200, "not json"), .failed),
            ((200, #"{"key":"","access_token":""}"#), .failed),
            (nil, .offline),
        ]
        for (reply, expected) in answers {
            for provider in AISignInProvider.allCases {
                world.replies = [reply]
                #expect(await world.signIn(with: provider) == expected, "\(String(describing: reply))")
            }
        }
        #expect(signIn.key(for: .openrouter) == "pasted")
        #expect(signIn.huggingFaceSession == old)
        // A Keychain that takes nothing leaves the old key too.
        world.diskIsFull = true
        world.replies = [(200, #"{"key":"sk-or-new"}"#)]
        #expect(await world.signIn(with: .openRouter) == .failed)
        #expect(signIn.key(for: .openrouter) == "pasted")
        #expect(signIn.working == nil)
    }

    // MARK: - Requests with a Hugging Face sign-in

    @Test func aTokenIsRenewedShortlyBeforeItEnds() async throws {
        try world.save(world.session("old", expiresIn: AISignIn.renewEarly + 1))
        #expect(try await signIn.requestKey(for: .huggingface, saved: nil) == "access-old")
        #expect(world.requests.isEmpty)
        world.now += 2
        world.replies = [(200, #"{"access_token":"a2","refresh_token":"r2","expires_in":3600}"#)]
        let renewed = HuggingFaceSession(accessToken: "a2", refreshToken: "r2", expiresAt: world.now + 3_600)
        // Saved by the time the request runs.
        let world = world
        let used = try await signIn.withKey(for: .huggingface, saved: nil, failure: ChatService.ChatError.self) { key in
            #expect(world.signIn.huggingFaceSession == renewed)
            return key
        }
        #expect(used == "a2")
        #expect(world.form(0) == [
            "grant_type": "refresh_token", "refresh_token": "refresh-old",
            "client_id": "https://www.fud-ai.app/.well-known/oauth-cimd",
        ])
        // Not every provider replaces the refresh token.
        world.now += 3_600
        world.replies = [(200, #"{"access_token":"a3","expires_in":3600}"#)]
        #expect(try await signIn.requestKey(for: .huggingface, saved: nil) == "a3")
        #expect(signIn.huggingFaceSession?.refreshToken == "r2")
    }

    @Test func severalRequestsShareOneRenewal() async throws {
        try world.save(world.session("old", expiresIn: 0))
        world.delay = .milliseconds(50)
        world.replies = [(200, #"{"access_token":"a2","refresh_token":"r2","expires_in":3600}"#)]
        let signIn = signIn
        async let first = signIn.requestKey(for: .huggingface, saved: nil)
        async let second = signIn.requestKey(for: .huggingface, saved: nil)
        async let third = signIn.requestKey(for: .huggingface, saved: nil)
        #expect(try await [first, second, third] == ["a2", "a2", "a2"])
        #expect(world.requests.count == 1)
    }

    @Test func aCancelledRequestKeepsTheRenewedToken() async throws {
        try world.save(world.session("old", expiresIn: 0))
        world.delay = .milliseconds(50)
        world.replies = [(200, #"{"access_token":"a2","refresh_token":"r2","expires_in":3600}"#)]
        let signIn = signIn
        let request = Task { try await signIn.requestKey(for: .huggingface, saved: nil) }
        _ = try await world.requests(1)
        request.cancel()
        _ = await request.result
        #expect(signIn.huggingFaceSession?.refreshToken == "r2")
    }

    @Test func aRefusedRenewalAsksToSignInAgain() async throws {
        try world.save(world.session("old", expiresIn: 0))
        world.replies = [(400, #"{"error":"invalid_grant","error_description":"Invalid refresh_token"}"#)]
        #expect(await world.requestError() == .signInHuggingFace)
        #expect(await world.requestError() == .signInHuggingFace)
        // Hugging Face isn't asked again, and the provider still counts as set up, so the
        // request fails like any other and a backup takes over.
        #expect(world.requests.count == 1)
        #expect(signIn.isSignedIn(.huggingface))
        #expect(signIn.key(for: .huggingface) == "access-old")
    }

    @Test func aBackupTakesOverWhenTheRenewalIsRefused() async throws {
        try world.save(world.session("old", expiresIn: 0))
        world.replies = [(400, #"{"error":"invalid_grant"}"#)]
        #expect(signIn.setKey("groq-key", for: .groq))
        let models = [AIProvider.huggingface, .groq].map { provider in
            AIProviderSettings.RequestConfig(
                provider: provider, model: provider.models[0], baseURL: provider.baseURL, apiKey: signIn.key(for: provider)
            )
        }
        let candidates = models.map { $0.candidate(in: .photos) }
        #expect(AIBackupPlan.tries(primary: candidates[0], backups: [candidates[1]], photos: 1) == [0, 1])
        var asked: [String?] = []
        func ask(_ models: [AIProviderSettings.RequestConfig]) async throws -> AIProvider {
            try await AIBackupPlan.run(models) { _, config in
                try await signIn.withKey(for: config.provider, saved: config.apiKey, failure: GeminiService.AnalysisError.self) {
                    asked.append($0)
                    return config.provider
                }
            }
        }
        // The second time it is known without asking Hugging Face.
        for _ in 0..<2 { #expect(try await ask(models) == .groq) }
        #expect(asked == ["groq-key", "groq-key"])
        #expect(world.requests.count == 1)
        // Without a backup the person reads what to do.
        do {
            _ = try await ask([models[0]])
            Issue.record("Expected an error")
        } catch let failed as AIBackupPlan.AllFailed {
            let shown = AIRequestErrorPolicy.errorToSurface(failed.errors, providers: [.huggingface])
            #expect(AIErrorKind(shown) == .signInHuggingFace)
        }
    }

    @Test func noNetworkWhileRenewingDoesNotSignAnyoneOut() async throws {
        let old = world.session("old", expiresIn: 60)
        try world.save(old)
        // The old token still has a minute.
        world.replies = [nil]
        #expect(try await signIn.requestKey(for: .huggingface, saved: nil) == "access-old")
        world.now += 60
        world.replies = [nil, (503, "busy"), (400, #"{"error":"invalid_client"}"#)]
        #expect(await world.requestError() == .connection)
        #expect(await world.requestError() == .generic)
        #expect(await world.requestError() == .signInHuggingFace)
        #expect(signIn.huggingFaceSession == old)
    }

    @Test func aRejectedSignInSaysToSignInAndARejectedKeyToPasteOne() async throws {
        func rejected(_ provider: AIProvider) async -> AIErrorKind? {
            do {
                try await signIn.withKey(for: provider, saved: "key", failure: ChatService.ChatError.self) { _ in
                    throw ChatService.ChatError.requestFailed(.keyRejected)
                }
                return nil
            } catch { return (error as? ChatService.ChatError)?.kind }
        }
        #expect(signIn.setKey("pasted", for: .huggingface))
        #expect(await rejected(.huggingface) == .keyRejected)
        try world.save(world.session("new"))
        #expect(await rejected(.huggingface) == .signInHuggingFace)
        #expect(await rejected(.openrouter) == .keyRejected)
        world.replies = [(200, #"{"key":"sk-or-new"}"#)]
        #expect(await world.signIn(with: .openRouter) == nil)
        #expect(await rejected(.openrouter) == .signInOpenRouter)
        #expect(try await signIn.requestKey(for: .groq, saved: "key") == "key")
        #expect(AIErrorKind.signInHuggingFace.message == "Sign in to Hugging Face again in Settings → AI Models.")
    }

    // MARK: - Signing out and replacing

    @Test func signingOutOfHuggingFaceEndsItThereTooAlsoOffline() async throws {
        for reply in [(200, "") as (status: Int, body: String)?, nil] {
            try world.save(world.session("old"))
            world.replies = [reply]
            let count = world.requests.count
            #expect(await signIn.signOut(of: .huggingFace) == nil)
            #expect(world.disk.isEmpty)
            #expect(!signIn.isSignedIn(.huggingface))
            #expect(try await world.requests(count + 1).last?.url?.absoluteString == "https://huggingface.co/oauth/revoke")
            #expect(world.form(count)["token"] == "refresh-old")
        }
    }

    @Test func signingOutOfOpenRouterRemovesTheKeyHereAndPointsAtItsPageThere() async {
        world.replies = [(200, #"{"key":"sk-or-new"}"#)]
        #expect(await world.signIn(with: .openRouter) == nil)
        let page = await signIn.signOut(of: .openRouter)
        #expect(page?.absoluteString == "https://openrouter.ai/keys/\(PKCE.hexHash("sk-or-new"))")
        #expect(world.disk.isEmpty)
        #expect(world.requests.count == 1)
    }

    @Test func aPastedKeyTakesThePlaceOfASignIn() async throws {
        world.replies = [(200, #"{"key":"sk-or-new"}"#), (200, "")]
        #expect(await world.signIn(with: .openRouter) == nil)
        #expect(signIn.setKey("pasted", for: .openrouter))
        #expect(!signIn.isSignedIn(.openrouter))
        #expect(await signIn.signOut(of: .openRouter) == nil)

        try world.save(world.session("old"))
        #expect(signIn.setKey("pasted", for: .huggingface))
        #expect(signIn.key(for: .huggingface) == "pasted")
        #expect(!signIn.isSignedIn(.huggingface))
        #expect(try await signIn.requestKey(for: .huggingface, saved: "pasted") == "pasted")
        #expect(try await world.requests(2).last?.url?.lastPathComponent == "revoke")
    }

    @Test func aKeyPastedDuringARenewalWins() async throws {
        try world.save(world.session("old", expiresIn: 0))
        world.delay = .milliseconds(50)
        world.replies = [(200, #"{"access_token":"a2","refresh_token":"r2","expires_in":3600}"#), (200, ""), (200, "")]
        let world = world
        let renewal = Task { await world.requestError() }
        _ = try await world.requests(1)
        #expect(signIn.setKey("pasted", for: .huggingface))
        #expect(await renewal.value == .noKey)
        #expect(signIn.key(for: .huggingface) == "pasted")
        // Both the old and the renewed tokens end at Hugging Face.
        #expect(try await world.requests(3).count == 3)
        #expect(Set([world.form(1)["token"], world.form(2)["token"]]) == ["refresh-old", "r2"])
    }

    // MARK: - Secrets

    @Test func backupsAndExportsHaveNoKeysOrTokens() async throws {
        world.replies = [
            (200, #"{"key":"sk-or-new"}"#),
            (200, #"{"access_token":"access-x","refresh_token":"refresh-x","expires_in":3600}"#),
        ]
        #expect(await world.signIn(with: .openRouter) == nil)
        #expect(await world.signIn(with: .huggingFace) == nil)
        // Everything a sign-in saves is in the Keychain; backups are made from the settings.
        #expect(Set(world.disk.keys) == ["apikey_OpenRouter", "ai_sign_in_openrouter", "ai_sign_in_huggingface"])
        let day = world.now
        var texts = [String(describing: CloudBackupService(defaults: .standard).snapshotValues())]
        for format in DiaryExportFormat.allCases {
            let file = try #require(DiaryExporter.build(
                from: day, to: day, format: format, entries: [], profile: .default,
                waterEntries: [WaterEntry(date: day, milliliters: 250)]
            ))
            texts.append(String(decoding: file.data, as: UTF8.self))
        }
        for text in texts {
            for secret in ["sk-or-new", "access-x", "refresh-x"] { #expect(!text.contains(secret)) }
        }
    }

    @Test func tokensStayOutOfTextThatCouldBeLogged() {
        let session = world.session("x")
        var dumped = ""
        dump(session, to: &dumped)
        for text in [String(describing: session), String(reflecting: session), dumped] {
            #expect(!text.contains("access-x") && !text.contains("refresh-x"))
        }
    }

    @Test func aSpendingLimitIsNotARejectedKey() {
        #expect(AIErrorKind.classify(status: 403, raw: "Key limit exceeded (total limit).") == .quota)
        #expect(AIErrorKind.classify(status: 403, raw: "Key limit exceeded (daily limit).") == .dailyQuota)
    }
}
