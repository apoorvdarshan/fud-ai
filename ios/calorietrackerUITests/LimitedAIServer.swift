import Foundation
import Network

/// Replies with a daily limit by default, or echoes the last user message for Coach tests.
final class LimitedAIServer {
    private let listener: NWListener
    let port: UInt16

    init(echoCoachMessage: Bool = false) throws {
        let parameters = NWParameters.tcp
        parameters.requiredInterfaceType = .loopback
        let listener = try NWListener(using: parameters, on: .any)
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { if case .ready = $0 { ready.signal() } }
        listener.newConnectionHandler = { connection in
            connection.start(queue: .global())
            Self.answer(connection, received: Data(), echoCoachMessage: echoCoachMessage)
        }
        listener.start(queue: .global())
        guard ready.wait(timeout: .now() + 10) == .success, let port = listener.port else { throw URLError(.cannotConnectToHost) }
        self.listener = listener
        self.port = port.rawValue
    }

    func stop() { listener.cancel() }

    /// Reads the whole request before answering, so the app never sees a broken connection instead.
    private static func answer(_ connection: NWConnection, received: Data, echoCoachMessage: Bool) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 1 << 20) { data, _, isComplete, error in
            guard error == nil, let data else { return connection.cancel() }
            let received = received + data
            guard isWhole(received) || isComplete else {
                return answer(connection, received: received, echoCoachMessage: echoCoachMessage)
            }
            let status: String
            let body: Data
            if echoCoachMessage {
                guard let end = received.range(of: Data("\r\n\r\n".utf8)),
                      let request = try? JSONSerialization.jsonObject(with: received[end.upperBound...]) as? [String: Any],
                      let messages = request["messages"] as? [[String: Any]],
                      let last = messages.last, last["role"] as? String == "user",
                      let text = last["content"] as? String else { return connection.cancel() }
                status = "200 OK"
                let message = ["role": "assistant", "content": "Echo: \(text)"]
                guard let reply = try? JSONSerialization.data(withJSONObject: ["choices": [["message": message]]]) else {
                    return connection.cancel()
                }
                body = reply
            } else {
                status = "429 Too Many Requests"
                body = Data(#"{"error":{"message":"daily quota exceeded"}}"#.utf8)
            }
            let head = "HTTP/1.1 \(status)\r\nContent-Type: application/json\r\nContent-Length: \(body.count)\r\nConnection: close\r\n\r\n"
            connection.send(content: Data(head.utf8) + body, completion: .contentProcessed { _ in connection.cancel() })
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
