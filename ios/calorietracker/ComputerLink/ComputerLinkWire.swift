import CryptoKit
import Foundation
import Network

/// Whole messages over one connection: plain JSON at first, encrypted once `secure` is called.
@MainActor
final class ComputerLinkWire {
    enum WireError: Error {
        case closed
        case badMessage
    }

    private static let maximumPlain = 4 * 1024
    private static let maximumSealed = 1024 * 1024

    private let connection: NWConnection
    private(set) var plainMessages: [Data] = []
    private var keys: ComputerLinkCrypto.Keys?
    private var sent: UInt64 = 0
    private var received: UInt64 = 0
    /// Called once, when either side closes the connection.
    var onClose: (() -> Void)?

    init(_ connection: NWConnection) {
        self.connection = connection
    }

    /// The address on this phone the computer connected to.
    var localHost: NWEndpoint.Host? {
        guard case .hostPort(let host, _) = connection.currentPath?.localEndpoint else { return nil }
        return host
    }

    func start() {
        connection.stateUpdateHandler = { [weak self] state in
            MainActor.assumeIsolated {
                switch state {
                case .failed, .cancelled: self?.closed()
                default: break
                }
            }
        }
        connection.start(queue: .main)
    }

    func secure(_ keys: ComputerLinkCrypto.Keys) {
        self.keys = keys
    }

    func close() {
        connection.cancel()
    }

    /// Lets the last message leave before closing.
    func finish() {
        connection.send(content: nil, contentContext: .finalMessage, isComplete: true, completion: .contentProcessed { [connection] _ in
            connection.cancel()
        })
    }

    func send(_ message: [String: Any]) throws {
        var body = try JSONSerialization.data(withJSONObject: message)
        if let keys {
            body = try ComputerLinkCrypto.seal(body, key: keys.toComputer, counter: sent)
            sent += 1
        } else {
            plainMessages.append(body)
        }
        let length = withUnsafeBytes(of: UInt32(body.count).bigEndian) { Data($0) }
        connection.send(content: length + body, completion: .contentProcessed { [connection] error in
            if error != nil { connection.cancel() }
        })
    }

    func receive() async throws -> [String: Any] {
        let length = try await read(4).reduce(0) { $0 << 8 | Int($1) }
        guard length > 0, length <= (keys == nil ? Self.maximumPlain : Self.maximumSealed) else { throw WireError.badMessage }
        var body = try await read(length)
        if let keys {
            body = try ComputerLinkCrypto.open(body, key: keys.fromComputer, counter: received)
            received += 1
        } else {
            plainMessages.append(body)
        }
        guard let message = try JSONSerialization.jsonObject(with: body) as? [String: Any] else { throw WireError.badMessage }
        return message
    }

    private func read(_ count: Int) async throws -> Data {
        try await withCheckedThrowingContinuation { continuation in
            connection.receive(minimumIncompleteLength: count, maximumLength: count) { data, _, _, error in
                if let data, data.count == count {
                    continuation.resume(returning: data)
                } else {
                    continuation.resume(throwing: error ?? WireError.closed)
                }
            }
        }
    }

    private func closed() {
        let handler = onClose
        onClose = nil
        handler?()
    }
}
