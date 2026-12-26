import Foundation
import Testing
@testable import calorietracker

/// CustomHeadersTest.kt checks the same rules on Android.
@MainActor
struct CustomHeadersTests {
    private func problem(_ name: String, _ value: String = "x") -> CustomHeaders.Problem? {
        CustomHeaders.problem([CustomHeader(name: name, value: value)], at: 0)
    }

    @Test func namesAndValuesFollowTheHTTPRules() {
        for name in ["X-Session", "x_api.key", "Authorization", "User-Agent"] { #expect(problem(name) == nil, "\(name)") }
        for name in ["", "X Session", "X:Y", "Größe", "X\n"] { #expect(problem(name) == .name, "\(name)") }
        for name in ["Host", "content-length", "Content-Type", "TRANSFER-ENCODING", "Connection", "Proxy-Authorization"] {
            #expect(problem(name) == .notAllowed, "\(name)")
        }
        for value in ["", "a\r\nX-Evil: 1", "a\u{0}", "a\tb", "café"] { #expect(problem("X-A", value) == .value, "\(value)") }
        #expect(problem("X-A", "Bearer {{session_id}} ~!") == nil)
        #expect(problem(String(repeating: "X", count: 101)) == .tooLong)
        #expect(problem("X-A", String(repeating: "x", count: 4001)) == .tooLong)
    }

    @Test func aNameCanBeUsedOnce() {
        let headers = [CustomHeader(name: "X-Team", value: "a"), CustomHeader(name: "x-team", value: "b")]
        #expect(CustomHeaders.problem(headers, at: 0) == nil)
        #expect(CustomHeaders.problem(headers, at: 1) == .repeated)
    }

    @Test func savingDropsEmptyRowsAndPastedExtras() {
        let cleaned = CustomHeaders.cleaned([
            CustomHeader(name: " X-A\u{200B}", value: "\u{FEFF}one two\n"), CustomHeader(name: " ", value: ""),
            CustomHeader(name: "", value: "b"),
        ])
        #expect(cleaned == [CustomHeader(name: "X-A", value: "one two"), CustomHeader(name: "", value: "b")])
        #expect(!"\(CustomHeader(name: "X-A", value: "secret"))".contains("secret"))
    }

    @Test func pastedKeysLoseSpacesLineBreaksAndInvisibleCharacters() {
        #expect(AIProviderSettings.cleanKey(" \u{FEFF}abc\u{200B}DEF\r\n123\u{A0}\u{2060}") == "abcDEF123")
        #expect(AIProviderSettings.cleanKey("sk-or_v1.x") == "sk-or_v1.x")
    }

    @Test func headersReplaceTheAppsOwnAndSessionsStayTogether() async throws {
        let headers = [CustomHeader(name: "authorization", value: "Token mine"), CustomHeader(name: "X-Session", value: "chat-{{session_id}}")]
        func built() -> URLRequest {
            var request = URLRequest(url: URL(string: "https://ai.test/v1")!)
            request.setValue("Bearer key", forHTTPHeaderField: "Authorization")
            CustomHeaders.add(headers, to: &request)
            return request
        }
        let first = built()
        #expect(first.allHTTPHeaderFields?.filter { $0.key.lowercased() == "authorization" }.map(\.value) == ["Token mine"])
        #expect(first.value(forHTTPHeaderField: "X-Session") != built().value(forHTTPHeaderField: "X-Session"))
        let ids = try await AISession.run(id: "one") { [built(), built()].map { $0.value(forHTTPHeaderField: "X-Session") } }
        #expect(ids == ["chat-one", "chat-one"])
    }

    @Test func oneTaskKeepsItsIDInTheTasksInsideIt() async throws {
        try await AISession.run {
            let id = AISession.id
            #expect(AISession.id == id)
            let inside = try await AISession.run { AISession.id }
            #expect(inside == id)
        }
        let first = try await AISession.run { AISession.id }
        let second = try await AISession.run { AISession.id }
        #expect(second != first)
    }

    @Test func aRedirectToAnotherServerGetsNoHeaders() throws {
        let headers = [CustomHeader(name: "X-Secret", value: "value")]
        let home = URL(string: "http://ai.test:8080/v1")
        func sent(to url: String) throws -> URLRequest {
            var request = URLRequest(url: try #require(URL(string: url)))
            request.setValue("Bearer key", forHTTPHeaderField: "Authorization")
            request.setValue("value", forHTTPHeaderField: "X-Secret")
            return CustomHeaders.redirected(request, from: home, headers: headers)
        }
        for url in ["http://ai.test:8080/moved", "https://AI.test/v1"] {
            #expect(try sent(to: url).value(forHTTPHeaderField: "X-Secret") == "value", "\(url)")
        }
        for url in ["https://other.test/v1", "http://ai.test:9090/v1", "https://ai.test.evil.test/v1"] {
            let request = try sent(to: url)
            #expect(request.value(forHTTPHeaderField: "X-Secret") == nil, "\(url)")
            #expect(request.value(forHTTPHeaderField: "Authorization") == nil, "\(url)")
        }
    }

    @Test func theTextsAreTranslatedInEveryLanguage() throws {
        let texts = [("Add Header", "CustomHeaders"), ("This header is already in the list.", "CustomHeaders"),
                     ("ai.error.access_refused", "AIErrorMessages"), ("ai.error.access_refused_reason", "AIErrorMessages")]
        for language in LocalizationCatalogTests.appLanguages {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for (key, table) in texts {
                let value = bundle.localizedString(forKey: key, value: "", table: table)
                #expect(!value.isEmpty && value != key, "\(language): \(key)")
                #expect(value.contains("%@") == key.hasSuffix("_reason"), "\(language): \(key)")
            }
        }
    }
}
