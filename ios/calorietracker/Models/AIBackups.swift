import Foundation

// Several AI backups, tried in order. The rules and their examples are in shared/ai-backups.

/// One saved backup. It never holds a key: keys stay per provider in the Keychain.
nonisolated struct AIBackup: Hashable {
    /// `AIProvider.rawValue`, or the name of a provider this version doesn't know.
    var provider: String
    var model: String
    /// Empty for the provider's own address.
    var server = ""

    var knownProvider: AIProvider? { AIProvider(rawValue: provider) }
}

/// The saved list of backups.
nonisolated enum AIBackupList {
    /// Nil when no list was saved yet.
    static func decode(_ text: String?) -> [AIBackup]? {
        guard let text else { return nil }
        let rows = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [Any] ?? []
        return rows.compactMap { row in
            guard let row = row as? [String: Any], let provider = row["provider"] as? String, !provider.isEmpty else { return nil }
            return AIBackup(provider: provider, model: row["model"] as? String ?? "", server: row["server"] as? String ?? "")
        }
    }

    static func encode(_ list: [AIBackup]) -> String {
        let rows = list.map { backup in
            var row = ["provider": backup.provider, "model": backup.model]
            if !backup.server.isEmpty { row["server"] = backup.server }
            return row
        }
        let data = try? JSONSerialization.data(withJSONObject: rows, options: [.sortedKeys, .withoutEscapingSlashes])
        return data.map { String(decoding: $0, as: UTF8.self) } ?? "[]"
    }

    /// The single backup of older versions as a list. One that was turned off doesn't come back.
    static func moved(isOn: Bool, provider: String?, model: String?, server: String?, sharedServer: String?) -> [AIBackup] {
        guard isOn else { return [] }
        return [AIBackup(
            provider: provider ?? AIProvider.gemini.rawValue, model: model ?? "", server: server ?? sharedServer ?? ""
        )]
    }

    /// Changes or removes (nil) entries, then drops what repeats an earlier one.
    static func cleaned(_ list: [AIBackup], change: (AIBackup) -> AIBackup?) -> [AIBackup] {
        var seen: Set<AIBackup> = []
        return list.compactMap(change).filter { seen.insert($0).inserted }
    }

    /// Replaces the entries the app shows, leaving those of unknown providers where they were.
    static func replacingShown(in list: [AIBackup], with shown: [AIBackup], isUnknown: (AIBackup) -> Bool) -> [AIBackup] {
        var result = shown
        for (index, backup) in list.enumerated() where isUnknown(backup) {
            result.insert(backup, at: min(index, result.count))
        }
        return result
    }
}

/// Which models a request tries, in order.
nonisolated enum AIBackupPlan {
    enum Skip: String {
        case unknownProvider, sameAsPrimary, repeated, noServer, noKey, notOnThisPhone, tooManyPhotos
    }

    /// A model with everything the choice depends on. `server` is the address it really uses.
    struct Candidate {
        var provider: String
        var model: String
        var server: String
        var isKnown = true
        var hasKey = true
        var runsHere = true
        var needsServer = true
        /// Photos one request may have; nil for no limit of its own.
        var photoLimit: Int?

        func isSame(as other: Candidate) -> Bool {
            provider == other.provider && model == other.model && Self.plain(server) == Self.plain(other.server)
        }

        func takes(_ photos: Int) -> Bool { photoLimit.map { photos <= $0 } ?? true }

        static func plain(_ server: String) -> String {
            server.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        }
    }

    /// Why each backup is passed over, or nil when it is used.
    static func skips(primary: Candidate, backups: [Candidate], photos: Int) -> [Skip?] {
        backups.enumerated().map { index, backup in
            if !backup.isKnown { return .unknownProvider }
            if backup.isSame(as: primary) { return .sameAsPrimary }
            if backups[..<index].contains(where: backup.isSame) { return .repeated }
            if backup.needsServer && Candidate.plain(backup.server).isEmpty { return .noServer }
            if !backup.hasKey { return .noKey }
            if !backup.runsHere { return .notOnThisPhone }
            return backup.takes(photos) ? nil : .tooManyPhotos
        }
    }

    /// What to try: 0 is the primary, 1 the first backup.
    static func tries(primary: Candidate, backups: [Candidate], photos: Int) -> [Int] {
        let skips = skips(primary: primary, backups: backups, photos: photos)
        return (primary.takes(photos) ? [0] : []) + skips.indices.filter { skips[$0] == nil }.map { $0 + 1 }
    }

    /// The most photos the camera and picker offer. `backups` are the limits of the usable ones.
    static func photoLimit(primary: Int?, backups: [Int?]) -> Int {
        let most = AIProvider.defaultMealPhotoLimit
        return min(primary ?? most, backups.map { $0 ?? most }.max() ?? most)
    }

    /// Whether another model is left while `run` waits for the current one.
    @TaskLocal static var moreLeft = false

    /// Set around a request nobody waits for: one that fails or is cut off isn't sent again.
    @TaskLocal static var oneTry = false

    /// How long to wait before asking the same model again, or nil to give up on it. `waits` are the
    /// ones of the last model, in nanoseconds.
    static func retryWait(status: Int, attempt: Int, waits: [UInt64]) -> UInt64? {
        guard !oneTry, [429, 503, 529].contains(status) else { return nil }
        if moreLeft { return status != 429 && attempt == 0 ? 1_000_000_000 : nil }
        return waits.indices.contains(attempt) ? waits[attempt] : nil
    }

    /// Which of the errors to show when every model failed. A `vague` one says nothing to act on.
    static func reasonToShow(vague: [Bool], primaryIsOnPhone: Bool) -> Int {
        if primaryIsOnPhone { return 0 }
        let last = vague.count - 1
        return last > 1 ? vague.lastIndex(of: false) ?? last : last
    }

    /// Every model failed; the errors are in the order they were tried.
    struct AllFailed: Error {
        let errors: [Error]
    }

    /// Asks one model after the other until one gives a good answer. `attempt` checks the answer too.
    @MainActor static func run<Model, Answer>(
        _ models: [Model],
        stops: (Error) -> Bool = { _ in false },
        attempt: (_ index: Int, _ model: Model) async throws -> Answer
    ) async throws -> Answer {
        var errors: [Error] = []
        for (index, model) in models.enumerated() {
            do {
                return try await $moreLeft.withValue(index < models.count - 1) { try await attempt(index, model) }
            } catch {
                if error is CancellationError || Task.isCancelled { throw CancellationError() }
                if stops(error) { throw error }
                errors.append(error)
            }
        }
        throw AllFailed(errors: errors)
    }
}

// MARK: - Settings

/// The two setups in Settings, each with a primary and its backups.
nonisolated enum AIModelGroup: String, CaseIterable {
    case photos, text

    var backupsKey: String { self == .photos ? "photoAIBackups" : "textAIBackups" }

    /// Whether a provider can be picked here at all, on any phone.
    func offers(_ provider: AIProvider) -> Bool {
        self == .photos ? provider.supportsVision : !provider.textModels.isEmpty || provider.requiresCustomModelName
    }
}

extension AIProviderSettings {
    /// Whether Text & Chat uses the photo models with their backups, or a setup of its own.
    static var textUsesPhotoModels: Bool { textUsesPhotoModels(in: .standard) }

    static func textUsesPhotoModels(in defaults: UserDefaults) -> Bool {
        if defaults.bool(forKey: separateTextProviderEnabledKey) { return false }
        // Someone who had only a text backup keeps it, until it is moved to a list too.
        return defaults.string(forKey: AIModelGroup.text.backupsKey) != nil || !defaults.bool(forKey: textFallbackEnabledKey)
    }

    /// Gives Text & Chat its own setup or goes back to the photo one. The first time it starts as a
    /// copy of the photo setup; later the text setup chosen before comes back.
    static func setTextUsesPhotoModels(_ same: Bool, in defaults: UserDefaults = .standard) {
        if !same, defaults.string(forKey: AIModelGroup.text.backupsKey) == nil {
            copyPhotoPrimaryToText(in: defaults)
            saveBackups(savedBackups(.photos, in: defaults).filter { $0.knownProvider.map(AIModelGroup.text.offers) ?? true }, for: .text, in: defaults)
        }
        defaults.set(!same, forKey: separateTextProviderEnabledKey)
    }

    private static func copyPhotoPrimaryToText(in defaults: UserDefaults) {
        let provider = defaults.string(forKey: providerKey).flatMap(AIProvider.init(rawValue:)) ?? .gemini
        defaults.set(provider.rawValue, forKey: textProviderKey)
        defaults.set(provider.supportedModelOrDefault(defaults.string(forKey: modelKey)), forKey: textModelKey)
    }

    /// The saved list. Until there is one, it is the single backup of older versions, also after
    /// restoring an old iCloud backup, so reading never has to write anything.
    static func savedBackups(_ group: AIModelGroup, in defaults: UserDefaults = .standard) -> [AIBackup] {
        if let list = AIBackupList.decode(defaults.string(forKey: group.backupsKey)) { return list }
        let photos = group == .photos
        let saved = defaults.string(forKey: photos ? fallbackProviderKey : textFallbackProviderKey)
        let provider = saved.flatMap(AIProvider.init(rawValue:)).flatMap { group.offers($0) ? $0 : nil }
        let model = provider == nil ? nil : defaults.string(forKey: photos ? fallbackModelKey : textFallbackModelKey)
        let used = (provider ?? .gemini).rawValue
        // The oldest versions had one address for the primary and the backup.
        let isShared = defaults.integer(forKey: fallbackBaseURLMigrationVersionKey) < 1
        return AIBackupList.moved(
            isOn: defaults.bool(forKey: photos ? fallbackEnabledKey : textFallbackEnabledKey),
            provider: provider?.rawValue, model: model, server: defaults.string(forKey: fallbackBaseURLKey + used),
            sharedServer: isShared ? defaults.string(forKey: baseURLKey + used) : nil
        )
    }

    static func saveBackups(_ list: [AIBackup], for group: AIModelGroup, in defaults: UserDefaults = .standard) {
        defaults.set(AIBackupList.encode(list), forKey: group.backupsKey)
    }

    /// Changes or removes entries of a saved list. A list that was never saved stays that way.
    static func changeSavedBackups(_ group: AIModelGroup, in defaults: UserDefaults, change: (AIBackup) -> AIBackup?) {
        guard let list = AIBackupList.decode(defaults.string(forKey: group.backupsKey)) else { return }
        let cleaned = AIBackupList.cleaned(list, change: change)
        if cleaned != list { saveBackups(cleaned, for: group, in: defaults) }
    }

    /// Runs at launch and after a restore: saves the single backups of older versions as lists, then
    /// drops entries whose provider isn't offered any more or whose model isn't on this phone.
    static func moveBackupsToListsIfNeeded(defaults: UserDefaults = .standard) {
        guard AIProviderCatalog.bundled != nil else { return }
        if defaults.string(forKey: AIModelGroup.photos.backupsKey) == nil {
            saveBackups(savedBackups(.photos, in: defaults), for: .photos, in: defaults)
        }
        if defaults.string(forKey: AIModelGroup.text.backupsKey) == nil, !textUsesPhotoModels(in: defaults) {
            let backups = savedBackups(.text, in: defaults)
            if !defaults.bool(forKey: separateTextProviderEnabledKey) { copyPhotoPrimaryToText(in: defaults) }
            saveBackups(backups, for: .text, in: defaults)
            defaults.set(true, forKey: separateTextProviderEnabledKey)
        }
        for group in AIModelGroup.allCases {
            changeSavedBackups(group, in: defaults) { backup in
                guard let provider = backup.knownProvider else { return backup }
                return group.offers(provider) && provider.isAvailableOnCurrentDevice ? backup : nil
            }
        }
    }

    /// What an entry uses: its model as the provider names it now, its server and the saved key.
    /// Nil for a provider this version doesn't know.
    static func config(for backup: AIBackup, in group: AIModelGroup) -> RequestConfig? {
        guard let provider = backup.knownProvider else { return nil }
        let model = backup.model.isEmpty ? nil : backup.model
        return RequestConfig(
            provider: provider,
            model: group == .photos ? provider.supportedModelOrDefault(model) : provider.supportedTextModelOrDefault(model),
            baseURL: backup.server.isEmpty ? provider.baseURL : backup.server,
            apiKey: apiKey(for: provider)
        )
    }

    /// The setup that answers a request: text without a setup of its own uses the photo one.
    static func group(photos: Int) -> AIModelGroup { photos > 0 || textUsesPhotoModels ? .photos : .text }

    static func primaryConfig(for group: AIModelGroup) -> RequestConfig { currentConfig(requiresVision: group == .photos) }

    /// The models a request tries, in order, without those that can't answer it. Read it once per request.
    static func requestModels(photos: Int, for group: AIModelGroup? = nil) -> [RequestConfig] {
        let group = group ?? self.group(photos: photos)
        let primary = primaryConfig(for: group)
        let backups = savedBackups(group).compactMap { config(for: $0, in: group) }
        let tries = AIBackupPlan.tries(
            primary: primary.candidate(in: group), backups: backups.map { $0.candidate(in: group) }, photos: photos
        )
        return tries.map { $0 == 0 ? primary : backups[$0 - 1] }
    }
}

extension AIProviderSettings.RequestConfig {
    func candidate(in group: AIModelGroup) -> AIBackupPlan.Candidate {
        .init(
            provider: provider.rawValue, model: model, server: baseURL, isKnown: group.offers(provider),
            hasKey: !provider.requiresAPIKey || !(apiKey ?? "").isEmpty, runsHere: provider.runsOnThisPhoneNow,
            needsServer: !provider.runsOnDevice, photoLimit: AIProvider.requestImageLimit(provider: provider, model: model)
        )
    }
}

extension AIProvider {
    /// Whether an on-device model is ready here. Always true for the others.
    var runsOnThisPhoneNow: Bool {
        guard self == .appleIntelligence else { return isAvailableOnCurrentDevice }
        #if canImport(FoundationModels)
        if #available(iOS 26, *) { return OnDeviceAIService.isAvailable }
        #endif
        return false
    }
}
