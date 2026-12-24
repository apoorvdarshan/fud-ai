import Foundation

/// A computer the person approved.
nonisolated struct LinkedComputer: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    let secret: Data
    var lastUsed: Date
}

/// The approved computers, in the Keychain because their secrets open the diary.
enum ComputerLinkStore {
    static let enabledKey = "computerLinkEnabled"
    static let asksFirstKey = "computerLinkAsksFirst"
    static let tailscaleKey = "computerLinkTailscale"
    static let laterKey = "computerLinkLater"
    static let savedCallsKey = "computerLinkSavedCalls"
    private static let keychainKey = "computerLink.computers"

    static func load() -> [LinkedComputer] {
        guard let text = KeychainHelper.load(key: keychainKey) else { return [] }
        return (try? JSONDecoder().decode([LinkedComputer].self, from: Data(text.utf8))) ?? []
    }

    @discardableResult
    static func save(_ computers: [LinkedComputer]) -> Bool {
        guard !computers.isEmpty else { return KeychainHelper.delete(key: keychainKey) }
        guard let data = try? JSONEncoder().encode(computers) else { return false }
        return KeychainHelper.save(key: keychainKey, value: String(decoding: data, as: UTF8.self))
    }
}

/// What a computer can do: the bundled `computer_link_tools.json`, which Android reads too.
struct ComputerLinkCatalog {
    struct Tool {
        enum Kind: String { case read, show, write, setting, delete }

        let name: String
        let kind: Kind
        /// Waits for a tap on the phone, unless the person turned that off.
        let asks: Bool
        let needsWorkoutDiary: Bool
        let description: String
        let parameters: [String: Any]

        /// The tool as MCP describes one.
        var mcp: [String: Any] {
            [
                "name": name, "description": description, "inputSchema": parameters,
                "annotations": ["readOnlyHint": kind == .read, "destructiveHint": kind == .delete, "openWorldHint": false],
            ]
        }
    }

    let tools: [Tool]
    let nutrients: [String]
    let supplementalNutrients: [String]

    static let bundled: ComputerLinkCatalog = {
        guard let url = Bundle.main.url(forResource: "computer_link_tools", withExtension: "json"),
              let data = try? Data(contentsOf: url), let catalog = ComputerLinkCatalog(data) else {
            assertionFailure("computer_link_tools.json could not be read")
            return ComputerLinkCatalog(tools: [], nutrients: [], supplementalNutrients: [])
        }
        return catalog
    }()

    private init(tools: [Tool], nutrients: [String], supplementalNutrients: [String]) {
        self.tools = tools
        self.nutrients = nutrients
        self.supplementalNutrients = supplementalNutrients
    }

    init?(_ data: Data) {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rows = root["tools"] as? [[String: Any]],
              let nutrients = root["nutrients"] as? [String: [String]] else { return nil }
        let tools = rows.compactMap { row -> Tool? in
            guard let name = row["name"] as? String, let description = row["description"] as? String,
                  let kind = (row["kind"] as? String).flatMap(Tool.Kind.init(rawValue:)),
                  let parameters = row["parameters"] as? [String: Any] else { return nil }
            return Tool(
                name: name, kind: kind, asks: row["asks"] as? Bool ?? false,
                needsWorkoutDiary: row["workout"] as? Bool ?? false, description: description, parameters: parameters
            )
        }
        guard tools.count == rows.count else { return nil }
        self.init(tools: tools, nutrients: nutrients["fields"] ?? [], supplementalNutrients: nutrients["supplemental"] ?? [])
    }
}
