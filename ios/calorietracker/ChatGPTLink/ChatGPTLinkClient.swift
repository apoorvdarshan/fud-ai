import Foundation

/// The phone's side of the server in shared/chatgpt-link/README.md.
nonisolated struct ChatGPTLinkClient: Sendable {
    enum Failure: Error, Equatable {
        /// The server no longer has the link.
        case unknownLink
        case server(Int, retryAfter: TimeInterval?)
        case badAnswer
    }

    struct Created: Decodable { let link: String, token: String }
    struct Code: Codable, Equatable {
        let code: String
        let expires_at: String
        var expires: Date? { ChatGPTLinkClient.date(expires_at) }
    }
    struct Status: Decodable { let connected: Bool, last_used: String? }
    struct Sync: Encodable {
        struct Day: Encodable { let day: String, blob: String }
        var days: [Day]?
        var state: String?
        var applied: Int?
    }
    struct Synced: Decodable {
        struct Op: Decodable { let seq: Int, blob: String }
        let ops: [Op], connected: Bool
    }
    private struct Create: Encodable { var v = 1; var platform = "ios" }
    private struct Key: Encodable { let key: String }

    var baseURL = ChatGPTLinkClient.serverURL
    var transport: @Sendable (URLRequest) async throws -> (Data, URLResponse) = { try await ChatGPTLinkClient.session.data(for: $0) }

    /// Nothing about the diary is cached on disk.
    private static let session = URLSession(configuration: .ephemeral)

    /// Nil in tests that don't bring a server of their own.
    static let serverURL: URL? = {
        #if DEBUG
        if let test = UserDefaults.standard.string(forKey: "chatGPTLinkServer") { return URL(string: test) }
        if SimulatorTestEnvironment.isRunningTests { return nil }
        #endif
        return URL(string: "https://connect.fud-ai.app")
    }()

    func create() async throws -> Created { try decode(await send("POST", "links", token: nil, body: json(Create()))) }

    func sync(_ body: Sync, link: ChatGPTLinkSecret) async throws -> Synced {
        try decode(await send("PUT", "links/\(link.link)/sync", token: link.token, body: json(body)))
    }

    func code(_ link: ChatGPTLinkSecret) async throws -> Code {
        try decode(await send("POST", "links/\(link.link)/code", token: link.token, body: json(Key(key: link.key.base64EncodedString()))))
    }

    func status(_ link: ChatGPTLinkSecret) async throws -> Status {
        try decode(await send("GET", "links/\(link.link)", token: link.token))
    }

    /// Fine when the server already had nothing.
    func delete(_ link: ChatGPTLinkDeletion) async throws {
        do { _ = try await send("DELETE", "links/\(link.link)", token: link.token) } catch Failure.unknownLink {}
    }

    private func json(_ value: some Encodable) throws -> Data { try JSONEncoder().encode(value) }

    private func decode<T: Decodable>(_ data: Data) throws -> T {
        do { return try JSONDecoder().decode(T.self, from: data) } catch { throw Failure.badAnswer }
    }

    private func send(_ method: String, _ path: String, token: String?, body: Data? = nil) async throws -> Data {
        guard let baseURL else { throw URLError(.notConnectedToInternet) }
        var request = URLRequest(url: baseURL.appending(path: "v1/\(path)"), timeoutInterval: 20)
        request.httpMethod = method
        request.httpBody = body
        if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        let (data, response) = try await transport(request)
        guard let answer = response as? HTTPURLResponse else { throw Failure.badAnswer }
        switch answer.statusCode {
        case 200..<300: return data
        case 401: throw Failure.unknownLink
        default: throw Failure.server(answer.statusCode, retryAfter: answer.value(forHTTPHeaderField: "Retry-After").flatMap(TimeInterval.init))
        }
    }

    /// With or without fractions of a second.
    static func date(_ text: String) -> Date? {
        (try? Date(text, strategy: .iso8601)) ?? (try? Date(text, strategy: Date.ISO8601FormatStyle(includingFractionalSeconds: true)))
    }
}
