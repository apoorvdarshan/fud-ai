import Foundation

/// The link this phone made. Its key opens the copy on the server.
nonisolated struct ChatGPTLinkSecret: Codable, Equatable, Sendable {
    let link: String, token: String
    let key: Data
}

/// A link that was turned off, until the server says its copy is gone.
nonisolated struct ChatGPTLinkDeletion: Codable, Equatable, Sendable {
    let link: String, token: String
}

/// In the Keychain, for this phone only: never in a backup or on a new phone.
nonisolated struct ChatGPTLinkSecrets: Codable, Equatable, Sendable {
    var current: ChatGPTLinkSecret?
    var deleting: [ChatGPTLinkDeletion] = []
}

/// Something ChatGPT did, for the list on the page.
nonisolated struct ChatGPTLinkChange: Codable, Equatable, Identifiable, Sendable {
    enum Kind: String, Codable, Sendable { case logged, updated, deleted, water }

    var id = UUID()
    let kind: Kind
    var name = ""
    /// Calories, or milliliters of water.
    var amount = 0
    let date: Date
}

/// What this phone sent and applied. Kept in a file that backups leave out; without it the link is off.
nonisolated struct ChatGPTLinkRecord: Codable, Equatable, Sendable {
    static let stateKey = "state"
    static let keptChanges = 20

    /// The last change from ChatGPT that ran, whether it worked or not.
    var applied = 0
    /// A fingerprint of each day, and of the state, as the server has them.
    var sent: [String: String] = [:]
    var connected = false
    var lastUsed: Date?
    var writes = true
    var changes: [ChatGPTLinkChange] = []
}

/// Where the link is kept. Tests keep it in memory.
struct ChatGPTLinkStore {
    var loadSecrets: () -> ChatGPTLinkSecrets
    var saveSecrets: (ChatGPTLinkSecrets) -> Bool
    var loadRecord: () -> ChatGPTLinkRecord?
    var saveRecord: (ChatGPTLinkRecord?) -> Bool

    private static let keychainKey = "chatGPTLink"

    static let phone = ChatGPTLinkStore(
        loadSecrets: {
            KeychainHelper.load(key: keychainKey).flatMap { try? JSONDecoder().decode(ChatGPTLinkSecrets.self, from: Data($0.utf8)) }
                ?? ChatGPTLinkSecrets()
        },
        saveSecrets: { secrets in
            guard secrets != ChatGPTLinkSecrets() else { return KeychainHelper.delete(key: keychainKey) }
            guard let data = try? JSONEncoder().encode(secrets) else { return false }
            return KeychainHelper.save(key: keychainKey, value: String(decoding: data, as: UTF8.self), thisDeviceOnly: true)
        },
        loadRecord: { file.flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode(ChatGPTLinkRecord.self, from: $0) } },
        saveRecord: { record in
            guard var file else { return false }
            guard let record else {
                try? FileManager.default.removeItem(at: file)
                return !FileManager.default.fileExists(atPath: file.path)
            }
            do {
                try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
                try JSONEncoder().encode(record).write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
                // Writing makes a new file, so this is set each time.
                var values = URLResourceValues()
                values.isExcludedFromBackup = true
                try file.setResourceValues(values)
                return true
            } catch {
                return false
            }
        }
    )

    private static var file: URL? {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first?.appending(path: "chatgpt-link.json")
    }
}
