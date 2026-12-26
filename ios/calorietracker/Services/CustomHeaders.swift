import Foundation

/// One extra HTTP header for the custom AI server.
nonisolated struct CustomHeader: Codable, Hashable, CustomStringConvertible {
    var name = ""
    var value = ""

    /// Leaves the value out, so a header that ends up in a log doesn't give it away.
    var description: String { "CustomHeader(\(name))" }
}

/// The rules for custom headers. The Android app has the same ones in CustomHeaders.kt.
nonisolated enum CustomHeaders {
    /// Becomes one ID per Coach chat or per analysis when the request is sent.
    static let sessionID = "{{session_id}}"
    static let maxCount = 20
    static let maxNameLength = 100
    static let maxValueLength = 4000

    enum Problem { case name, notAllowed, repeated, value, tooLong }

    /// The app or the connection sets these; a second one would break the request.
    private static let notAllowed: Set<String> = [
        "host", "content-length", "content-type", "content-encoding", "transfer-encoding", "connection", "keep-alive",
        "te", "trailer", "upgrade", "expect", "accept-encoding",
    ]

    /// What stops the header at `index` from being saved, or nil when it is fine.
    static func problem(_ headers: [CustomHeader], at index: Int) -> Problem? {
        let header = headers[index]
        let lower = header.name.lowercased()
        if header.name.range(of: #"\A[!#$%&'*+.^_`|~0-9A-Za-z-]+\z"#, options: .regularExpression) == nil { return .name }
        if notAllowed.contains(lower) || lower.hasPrefix("proxy-") { return .notAllowed }
        if headers[..<index].contains(where: { $0.name.lowercased() == lower }) { return .repeated }
        if header.value.isEmpty || !header.value.unicodeScalars.allSatisfy({ (" "..."~").contains($0) }) { return .value }
        return header.name.count > maxNameLength || header.value.count > maxValueLength ? .tooLong : nil
    }

    /// What to save: without spaces around the text, invisible characters and rows that were left empty.
    static func cleaned(_ headers: [CustomHeader]) -> [CustomHeader] {
        func clean(_ text: String) -> String {
            String(String.UnicodeScalarView(text.unicodeScalars.filter { $0.properties.generalCategory != .format }))
                .trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return headers.map { CustomHeader(name: clean($0.name), value: clean($0.value)) }
            .filter { !$0.name.isEmpty || !$0.value.isEmpty }
    }

    /// Adds the headers to a request. One the app also sends, such as Authorization, takes the
    /// place of the app's own.
    static func add(_ headers: [CustomHeader], to request: inout URLRequest) {
        let session = AISession.id
        for header in headers {
            request.setValue(header.value.replacingOccurrences(of: sessionID, with: session), forHTTPHeaderField: header.name)
        }
    }

    /// The request after a redirect. It goes to another host without the headers and the key.
    static func redirected(_ request: URLRequest, from home: URL?, headers: [CustomHeader]) -> URLRequest {
        guard !isHome(request.url, home) else { return request }
        var request = request
        for name in headers.map(\.name) + ["Authorization"] { request.setValue(nil, forHTTPHeaderField: name) }
        return request
    }

    /// The same server, also after it moves from http to https.
    private static func isHome(_ url: URL?, _ home: URL?) -> Bool {
        guard let url, let home, let host = url.host?.lowercased(), host == home.host?.lowercased() else { return false }
        func isSecure(_ url: URL) -> Bool { url.scheme?.lowercased() == "https" }
        func port(_ url: URL) -> Int { url.port ?? (isSecure(url) ? 443 : 80) }
        return isSecure(url) == isSecure(home) ? port(url) == port(home) : isSecure(url)
    }
}

/// Follows redirects of a request with custom headers.
nonisolated final class CustomHeaderRedirects: NSObject, URLSessionTaskDelegate {
    private let headers: [CustomHeader]

    /// Nil without headers, so the request behaves as it always did.
    init?(_ headers: [CustomHeader]) {
        guard !headers.isEmpty else { return nil }
        self.headers = headers
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(CustomHeaders.redirected(request, from: task.originalRequest?.url, headers: headers))
    }
}

/// One task, such as a food analysis with its follow-up requests, or one Coach chat.
nonisolated enum AISession {
    @TaskLocal private static var current: String?

    /// The ID of the running task, or a new one outside of any.
    static var id: String { current ?? UUID().uuidString.lowercased() }

    /// Runs `task` with one ID: `id`, or else the one it already has, or else a new one.
    @MainActor static func run<Answer>(id: String? = nil, _ task: () async throws -> Answer) async throws -> Answer {
        try await $current.withValue(id ?? self.id) { try await task() }
    }
}

extension AIProviderSettings {
    private static let customHeadersKey = "custom_ai_headers"

    /// Sent to the custom AI server. They can hold secrets, so they are kept and cleared like its key.
    static var customHeaders: [CustomHeader] {
        KeychainHelper.load(key: customHeadersKey)
            .flatMap { try? JSONDecoder().decode([CustomHeader].self, from: Data($0.utf8)) } ?? []
    }

    /// False when the Keychain refused them.
    @discardableResult
    static func setCustomHeaders(_ headers: [CustomHeader]) -> Bool {
        guard !headers.isEmpty else { return KeychainHelper.delete(key: customHeadersKey) }
        guard let data = try? JSONEncoder().encode(headers) else { return false }
        return KeychainHelper.save(key: customHeadersKey, value: String(decoding: data, as: UTF8.self))
    }
}
