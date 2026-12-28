import Foundation

/// Gives a barcode or manual food an emoji after it was logged. The rules are in
/// shared/food-emoji; Android has the same ones in data/AutomaticFoodEmoji.kt.
@MainActor
final class AutomaticFoodEmoji {
    nonisolated static let enabledKey = "automaticFoodEmojis"
    /// How long the AI has to answer before the word list is used.
    nonisolated static let timeout: Duration = .seconds(15)

    static func isEnabled(in defaults: UserDefaults = .standard) -> Bool {
        defaults.object(forKey: enabledKey) as? Bool ?? true
    }

    private let store: FoodStore
    private let defaults: UserDefaults
    private let language: String
    private let timeout: Duration
    private let askAI: (String) async throws -> String
    /// One food at a time, so copying a whole day doesn't send all its foods at once.
    private(set) var pending: Task<Void, Never>?

    init(
        store: FoodStore,
        defaults: UserDefaults = .standard,
        language: String = Bundle.main.preferredLocalizations.first ?? "en",
        timeout: Duration = AutomaticFoodEmoji.timeout,
        askAI: @escaping (String) async throws -> String = GeminiService.foodEmoji
    ) {
        self.store = store
        self.defaults = defaults
        self.language = language
        self.timeout = timeout
        self.askAI = askAI
    }

    /// Returns at once; the emoji follows in the background.
    func entryLogged(_ entry: FoodEntry) {
        guard Self.isEnabled(in: defaults), entry.needsAutomaticEmoji else { return }
        let earlier = pending
        pending = Task {
            await earlier?.value
            await fill(entry)
        }
    }

    private func fill(_ entry: FoodEntry) async {
        // The user may have removed, renamed or changed the food while it waited its turn.
        guard Self.isEnabled(in: defaults), store.stillNeedsAutomaticEmoji(entry) else { return }
        guard let emoji = await emoji(for: entry.name) else { return }
        store.setAutomaticEmoji(emoji, for: entry)
    }

    private func emoji(for name: String) async -> String? {
        let diary = store.entries.map { (name: $0.name, emoji: $0.emoji, timestamp: $0.timestamp) }
        if let used = await Task.detached(priority: .utility, operation: { FoodEmoji.used(for: name, in: diary) }).value {
            return used
        }
        let promptName = FoodEmoji.promptName(name)
        guard !promptName.isEmpty else { return nil }
        if let answer = await answer(for: promptName), let emoji = FoodEmoji.single(answer), !FoodEmoji.isFallback(emoji) {
            return emoji
        }
        let language = language
        return await Task.detached(priority: .utility) { FoodEmojiList.bundled.emoji(for: promptName, language: language) }.value
    }

    /// One try with a time limit. Nil for whatever went wrong: nobody asked for this, so nobody is told.
    private func answer(for name: String) async -> String? {
        let request = Task { try await askAI(name) }
        let limit = Task {
            try await Task.sleep(for: timeout)
            request.cancel()
        }
        defer { limit.cancel() }
        return try? await request.value
    }
}

extension FoodEntry {
    /// A barcode or manual food without a photo that has no emoji of its own.
    var needsAutomaticEmoji: Bool {
        (source == .barcode || source == .manual)
            && imageData == nil && allImageFilenames.isEmpty && FoodEmoji.isFallback(emoji)
    }
}
