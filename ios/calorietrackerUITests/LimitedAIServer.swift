import Foundation
import Network

/// An AI server on this Mac that answers every request with a used-up daily limit.
final class LimitedAIServer {
    private let listener: NWListener
    let port: UInt16

    init() throws {
        let listener = try NWListener(using: .tcp, on: .any)
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { if case .ready = $0 { ready.signal() } }
        listener.newConnectionHandler = { connection in
            connection.start(queue: .global())
            Self.answer(connection, received: Data())
        }
        listener.start(queue: .global())
        guard ready.wait(timeout: .now() + 10) == .success, let port = listener.port else { throw URLError(.cannotConnectToHost) }
        self.listener = listener
        self.port = port.rawValue
    }

    func stop() { listener.cancel() }

    /// Reads the whole request before answering, so the app never sees a broken connection instead.
    private static func answer(_ connection: NWConnection, received: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 1 << 20) { data, _, isComplete, error in
            guard error == nil, let data else { return connection.cancel() }
            let received = received + data
            guard isWhole(received) || isComplete else { return answer(connection, received: received) }
            let body = #"{"error":{"message":"daily quota exceeded"}}"#
            let head = "HTTP/1.1 429 Too Many Requests\r\nContent-Type: application/json\r\nContent-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n"
            connection.send(content: Data((head + body).utf8), completion: .contentProcessed { _ in connection.cancel() })
        }
    }

    private static func isWhole(_ request: Data) -> Bool {
        guard let end = request.range(of: Data("\r\n\r\n".utf8)) else { return false }
        let head = String(decoding: request[..<end.lowerBound], as: UTF8.self).lowercased()
        let length = head.components(separatedBy: "content-length:").dropFirst().first?
            .prefix { $0 != "\r\n" }.trimmingCharacters(in: .whitespaces)
        return request.count - end.upperBound >= Int(length ?? "") ?? 0
    }
}
