import Foundation
import Observation
import UIKit

/// Settings → Connect to ChatGPT: keeps an encrypted copy of the last 90 days on Fud AI's server for
/// ChatGPT, and makes the changes a person asked ChatGPT for. Off until it is turned on, and nothing
/// runs while it is off. shared/chatgpt-link/README.md describes the server.
@MainActor
@Observable
final class ChatGPTLink {
    static let shared = ChatGPTLink()

    /// The app's diary.
    struct Source {
        let food: FoodStore
        let water: WaterStore
        let profile: () -> UserProfile
        let makeActions: (Calendar) -> ComputerLinkActions
    }

    /// How long a change waits, so a few in a row are sent together.
    private static let changeDelay: Duration = .seconds(5)
    private static let firstRetry: TimeInterval = 30, longestRetry: TimeInterval = 15 * 60
    private static let statusDelay: Duration = .seconds(4)

    /// Nil while this is off.
    private(set) var record: ChatGPTLinkRecord?
    private(set) var code: ChatGPTLinkClient.Code?
    /// Turning on, or getting a code.
    private(set) var isBusy = false
    /// The last thing the person asked for didn't reach the server.
    private(set) var couldNotConnect = false

    @ObservationIgnored private var source: Source?
    @ObservationIgnored private var secrets = ChatGPTLinkSecrets()
    @ObservationIgnored private var isLoaded = false
    @ObservationIgnored private var isOnScreen = false
    @ObservationIgnored private var isApplying = false
    @ObservationIgnored private var isDeleting = false
    @ObservationIgnored private var changeTimer: Task<Void, Never>?
    @ObservationIgnored private var retry: Task<Void, Never>?
    @ObservationIgnored private var retryDelay = ChatGPTLink.firstRetry
    /// The server asked to wait until then.
    @ObservationIgnored private var notBefore = Date.distantPast
    @ObservationIgnored private var syncing: Task<Void, Never>?
    @ObservationIgnored private var wantsSync = false
    @ObservationIgnored private var wantsChanges = false
    /// Goes up when this is turned off, so what started before knows.
    @ObservationIgnored private var generation = 0
    @ObservationIgnored private var goals: ChatGPTLinkGoalsObserver?

    @ObservationIgnored private let client: ChatGPTLinkClient
    @ObservationIgnored private let store: ChatGPTLinkStore
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let now: () -> Date

    init(
        client: ChatGPTLinkClient = ChatGPTLinkClient(), store: ChatGPTLinkStore = .phone,
        defaults: UserDefaults = .standard, now: @escaping () -> Date = Date.init
    ) {
        self.client = client
        self.store = store
        self.defaults = defaults
        self.now = now
    }

    /// Called once the stores exist. Before that nothing is sent.
    func attach(_ source: Source) {
        self.source = source
        guard isOnScreen, isOn else { return }
        Task { await sync(gettingChanges: true) }
    }

    var isOn: Bool { record != nil }
    var isConnected: Bool { record?.connected == true }

    // MARK: - On and off

    /// The person agreed: makes the link, sends the copy and gets the first code.
    func turnOn() async {
        load()
        guard !isOn, !isBusy else { return }
        isBusy = true
        defer { isBusy = false }
        couldNotConnect = false
        let started = generation
        guard let created = try? await client.create() else {
            couldNotConnect = generation == started
            return
        }
        let secret = ChatGPTLinkSecret(link: created.link, token: created.token, key: ChatGPTLinkCrypto.newKey())
        secrets.current = secret
        guard generation == started, store.saveSecrets(secrets), store.saveRecord(ChatGPTLinkRecord()) else {
            couldNotConnect = generation == started
            forget(deletingCopy: true)
            await finishDeleting()
            return
        }
        record = ChatGPTLinkRecord()
        observeGoals()
        await sync()
        await getCode(secret)
    }

    /// Off at once, also without a connection. The copy's deletion is remembered until the server confirms it.
    func turnOff() async {
        load()
        couldNotConnect = false
        forget(deletingCopy: true)
        await finishDeleting()
    }

    private func forget(deletingCopy: Bool) {
        generation += 1
        if let current = secrets.current {
            secrets.current = nil
            if deletingCopy { secrets.deleting.append(.init(link: current.link, token: current.token)) }
            _ = store.saveSecrets(secrets)
        }
        _ = store.saveRecord(nil)
        record = nil
        code = nil
        goals?.stop()
        goals = nil
        changeTimer?.cancel()
        changeTimer = nil
    }

    /// Asks the server to delete the copies of links that were turned off.
    func finishDeleting() async {
        load()
        guard !isDeleting, !secrets.deleting.isEmpty else { return }
        isDeleting = true
        defer { isDeleting = false }
        var failed: [ChatGPTLinkDeletion] = []
        // Another one can be added while this waits for the server.
        while let deletion = secrets.deleting.first(where: { !failed.contains($0) }) {
            do {
                try await client.delete(deletion)
                secrets.deleting.removeAll { $0 == deletion }
                _ = store.saveSecrets(secrets)
            } catch {
                failed.append(deletion)
                tryAgainLater(after: error)
            }
        }
    }

    /// The Keychain and the file are read when the app is first on screen: the phone is unlocked then.
    private func load() {
        guard !isLoaded else { return }
        isLoaded = true
        secrets = store.loadSecrets()
        let saved = store.loadRecord()
        switch (secrets.current, saved) {
        case (.some, .some):
            record = saved
            observeGoals()
        // The app was installed again. The Keychain outlives it, but the link starts turned off.
        case (.some, nil): forget(deletingCopy: true)
        case (nil, .some): _ = store.saveRecord(nil)
        case (nil, nil): break
        }
    }

    // MARK: - The page

    func newCode() async {
        guard let secret = secrets.current, isOn, !isBusy else { return }
        isBusy = true
        defer { isBusy = false }
        couldNotConnect = false
        // The copy may not have reached the server yet.
        await sync()
        await getCode(secret)
    }

    private func getCode(_ secret: ChatGPTLinkSecret) async {
        guard isCurrent(secret) else { return }
        do {
            let new = try await client.code(secret)
            if isCurrent(secret) { code = new }
        } catch ChatGPTLinkClient.Failure.unknownLink {
            if isCurrent(secret) { forget(deletingCopy: false) }
        } catch {
            if isCurrent(secret) { couldNotConnect = true }
        }
    }

    /// Runs while the page is open: gets a code if there is none, and notices when ChatGPT connects.
    func watch() async {
        load()
        guard isOn else { return }
        if isConnected {
            await sync(gettingChanges: true)
            return await refreshStatus()
        }
        if code == nil { await newCode() }
        while isOn, !isConnected, !Task.isCancelled {
            if let expires = code?.expires, expires <= now() { code = nil }
            // Nobody can connect without a code.
            guard code != nil else { return }
            guard (try? await Task.sleep(for: Self.statusDelay)) != nil else { return }
            await refreshStatus()
        }
    }

    private func refreshStatus() async {
        guard let secret = secrets.current else { return }
        do {
            let status = try await client.status(secret)
            guard isCurrent(secret) else { return }
            update {
                $0.connected = status.connected
                $0.lastUsed = status.last_used.flatMap(ChatGPTLinkClient.date) ?? $0.lastUsed
            }
        } catch ChatGPTLinkClient.Failure.unknownLink {
            if isCurrent(secret) { forget(deletingCopy: false) }
        } catch {}
    }

    /// Let ChatGPT Make Changes.
    func setWrites(_ allowed: Bool) {
        update { $0.writes = allowed }
        Task { await sync() }
    }

    // MARK: - When to send

    /// Food, water or a goal changed.
    func diaryChanged() {
        guard isOn, changeTimer == nil, !isApplying else { return }
        changeTimer = Task { [weak self] in
            guard (try? await Task.sleep(for: Self.changeDelay)) != nil, let self else { return }
            changeTimer = nil
            await sync()
        }
    }

    func setOnScreen(_ onScreen: Bool) {
        guard onScreen != isOnScreen else { return }
        isOnScreen = onScreen
        if onScreen {
            load()
            guard isOn || !secrets.deleting.isEmpty else { return }
            Task { await catchUp() }
        } else {
            retry?.cancel()
            retry = nil
            guard isOn else { return }
            changeTimer?.cancel()
            changeTimer = nil
            // A few seconds to finish after the app leaves the screen.
            var background = UIBackgroundTaskIdentifier.invalid
            background = UIApplication.shared.beginBackgroundTask(withName: "Connect to ChatGPT") {
                UIApplication.shared.endBackgroundTask(background)
            }
            Task {
                await sync()
                UIApplication.shared.endBackgroundTask(background)
            }
        }
    }

    private func catchUp() async {
        await finishDeleting()
        await sync(gettingChanges: true)
    }

    /// Only while the app is on screen, and less and less often.
    private func tryAgainLater(after error: (any Error)? = nil) {
        if case ChatGPTLinkClient.Failure.server(_, let seconds?)? = error { notBefore = now().addingTimeInterval(seconds) }
        guard isOnScreen, retry == nil else { return }
        let wait = max(retryDelay, notBefore.timeIntervalSince(now()))
        retryDelay = min(retryDelay * 2, Self.longestRetry)
        retry = Task { [weak self] in
            guard (try? await Task.sleep(for: .seconds(wait))) != nil, let self else { return }
            retry = nil
            await catchUp()
        }
    }

    private func observeGoals() {
        goals = ChatGPTLinkGoalsObserver(defaults: defaults) { [weak self] in self?.diaryChanged() }
    }

    // MARK: - Sending

    /// Sends what changed. With `gettingChanges` it asks for ChatGPT's changes even when nothing did.
    func sync(gettingChanges: Bool = false) async {
        guard isOn, source != nil else { return }
        wantsSync = true
        wantsChanges = wantsChanges || gettingChanges
        if let syncing { return await syncing.value }
        let task = Task {
            while wantsSync, isOn {
                wantsSync = false
                let gettingChanges = wantsChanges
                wantsChanges = false
                guard await syncOnce(gettingChanges: gettingChanges) else { break }
            }
            syncing = nil
        }
        syncing = task
        await task.value
    }

    /// False when it has to be tried again later.
    private func syncOnce(gettingChanges: Bool) async -> Bool {
        guard let secret = secrets.current, let source, let sent = record?.sent else { return true }
        guard now() >= notBefore else {
            tryAgainLater()
            return false
        }
        let diary = diary(source)
        let upload = await Task.detached(priority: .utility) {
            try? ChatGPTLinkContents.upload(diary, sent: sent, key: secret.key, link: secret.link)
        }.value
        guard isCurrent(secret) else { return true }
        guard let upload else { return false }
        let calls = upload.calls.isEmpty && gettingChanges ? [.init(body: .init(), sent: [:])] : upload.calls
        do {
            for (index, call) in calls.enumerated() {
                let isLast = index == calls.count - 1
                var body = call.body
                // Only once every day is there: the server then stops adding those changes itself.
                if isLast { body.applied = record?.applied }
                let answer = try await client.sync(body, link: secret)
                guard isCurrent(secret) else { return true }
                update { record in
                    record.connected = answer.connected
                    record.sent.merge(call.sent) { _, new in new }
                    record.sent = record.sent.filter { $0.key == ChatGPTLinkRecord.stateKey || upload.window.contains($0.key) }
                }
                if isLast, await apply(answer.ops, secret: secret, source: source) {
                    // Tells the server they are done, and gets any that are left.
                    wantsSync = true
                    wantsChanges = true
                }
            }
        } catch {
            guard isCurrent(secret) else { return true }
            if error as? ChatGPTLinkClient.Failure == .unknownLink {
                forget(deletingCopy: false)
                return true
            }
            tryAgainLater(after: error)
            return false
        }
        if !calls.isEmpty {
            retryDelay = Self.firstRetry
            if secrets.deleting.isEmpty {
                retry?.cancel()
                retry = nil
            }
        }
        return true
    }

    private func diary(_ source: Source) -> ChatGPTLinkContents.Diary {
        let profile = source.profile()
        let nutrients = defaults.data(forKey: OptionalNutrientGoals.storageKey).map(OptionalNutrientGoals.decoded) ?? .defaults
        var goals: [String: Double] = [:]
        for nutrient in FoodNutrient.allCases where !nutrient.isSupplement {
            // The app shows no goal of 0.
            if let goal = nutrient.optionalNutrient.map({ nutrients.goal(for: $0) }), goal > 0 { goals[nutrient.rawValue] = goal }
        }
        let tracksWater = defaults.bool(forKey: WaterSettings.enabledKey)
        let state = ChatGPTLinkContents.State(
            app: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "",
            time_zone: TimeZone.current.identifier, day_start_minutes: DiaryDay.startMinutes(in: defaults),
            writes: record?.writes ?? true,
            goals: .init(
                calories: profile.effectiveCalories, protein_g: profile.effectiveProtein,
                carbs_g: profile.effectiveCarbs, fat_g: profile.effectiveFat, nutrients: goals
            ),
            water: tracksWater
                ? .init(goal_ml: defaults.object(forKey: WaterSettings.dailyGoalKey) as? Int ?? WaterSettings.defaultDailyGoalMl) : nil
        )
        return .init(
            foods: source.food.entries, water: source.water.entries, state: state, now: now(), calendar: ChatGPTLinkContents.calendar()
        )
    }

    // MARK: - Changes from ChatGPT

    /// Runs them one at a time and remembers each. True when there were any.
    private func apply(_ ops: [ChatGPTLinkClient.Synced.Op], secret: ChatGPTLinkSecret, source: Source) async -> Bool {
        let waiting = ops.filter { $0.seq > record?.applied ?? 0 }.sorted { $0.seq < $1.seq }
        // A diary that can't be saved right now keeps them waiting on the server.
        guard !waiting.isEmpty, !source.food.isPersistenceBlocked, !source.water.isPersistenceBlocked else { return false }
        isApplying = true
        defer { isApplying = false }
        let actions = source.makeActions(ChatGPTLinkContents.calendar())
        for op in waiting {
            guard isCurrent(secret) else { return false }
            // One that fails is dropped, and so is everything while changes are turned off.
            let changes = record?.writes == true ? await run(op, with: actions, secret: secret, food: source.food) : []
            guard isCurrent(secret) else { return false }
            let isSaved = update { record in
                record.applied = op.seq
                record.changes = Array((changes.reversed() + record.changes).prefix(ChatGPTLinkRecord.keptChanges))
            }
            guard isSaved else { return false }
        }
        return true
    }

    private func run(
        _ op: ChatGPTLinkClient.Synced.Op, with actions: ComputerLinkActions, secret: ChatGPTLinkSecret, food: FoodStore
    ) async -> [ChatGPTLinkChange] {
        guard let plain = try? ChatGPTLinkCrypto.open(op.blob, key: secret.key, link: secret.link, kind: "op:\(op.seq)"),
              let call = (try? JSONSerialization.jsonObject(with: plain)) as? [String: Any],
              let name = call["name"] as? String, let arguments = call["arguments"] as? [String: Any] else { return [] }
        func entry(_ id: Any?) -> FoodEntry? {
            (id as? String).flatMap(UUID.init(uuidString:)).flatMap { id in food.entries.first { $0.id == id } }
        }
        let before = entry(arguments["entry_id"])
        let result = await actions.runAgreed(name, arguments)
        let date = (call["at"] as? String).flatMap(ChatGPTLinkClient.date) ?? now()
        let added = result["entry_ids"] as? [String] ?? []
        if name == "log_meal" {
            return added.compactMap(entry).map { .init(kind: .logged, name: $0.name, amount: $0.calories, date: date) }
        }
        guard result["ok"] as? Bool == true else { return [] }
        switch name {
        case "log_water": return added.map { _ in .init(kind: .water, amount: result["milliliters"] as? Int ?? 0, date: date) }
        case "update_food_entry":
            return entry(arguments["entry_id"]).map { [.init(kind: .updated, name: $0.name, amount: $0.calories, date: date)] } ?? []
        default: return before.map { [.init(kind: .deleted, name: $0.name, amount: $0.calories, date: date)] } ?? []
        }
    }

    // MARK: - Values

    private func isCurrent(_ secret: ChatGPTLinkSecret) -> Bool { isOn && secrets.current == secret }

    /// False when it couldn't be saved.
    @discardableResult
    private func update(_ change: (inout ChatGPTLinkRecord) -> Void) -> Bool {
        guard var updated = record else { return false }
        change(&updated)
        guard updated != record else { return true }
        record = updated
        if updated.connected { code = nil }
        return store.saveRecord(updated)
    }
}

/// Tells when a goal, water tracking or the time the day starts is changed.
private final class ChatGPTLinkGoalsObserver: NSObject {
    private static let keys = [OptionalNutrientGoals.storageKey, WaterSettings.enabledKey, WaterSettings.dailyGoalKey, DiaryDay.startKey]

    private let defaults: UserDefaults
    private let changed: @MainActor () -> Void
    private var profile: (any NSObjectProtocol)?

    init(defaults: UserDefaults, changed: @escaping @MainActor () -> Void) {
        self.defaults = defaults
        self.changed = changed
        super.init()
        for key in Self.keys { defaults.addObserver(self, forKeyPath: key, options: [], context: nil) }
        profile = NotificationCenter.default.addObserver(forName: .userProfileDidChange, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { changed() }
        }
    }

    func stop() {
        for key in Self.keys { defaults.removeObserver(self, forKeyPath: key) }
        if let profile { NotificationCenter.default.removeObserver(profile) }
    }

    /// Called on the thread that wrote the setting.
    nonisolated override func observeValue(
        forKeyPath keyPath: String?, of object: Any?, change: [NSKeyValueChangeKey: Any]?, context: UnsafeMutableRawPointer?
    ) {
        Task { @MainActor [weak self] in self?.changed() }
    }
}
