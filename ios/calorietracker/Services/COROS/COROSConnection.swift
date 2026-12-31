import Foundation
import UIKit

/// Settings → COROS: the sign-in, and bringing in workouts. The rules are in shared/coros/README.md.
@Observable
final class COROSConnection {
    enum Problem { case offline, unexpected, signIn }

    static let sessionKey = "coros_sign_in"
    /// When COROS was last asked, and until when it isn't without being told to. Only about this phone.
    static let lastTryKey = "coros.lastTry"
    static let waitUntilKey = "coros.waitUntil"

    static let automaticInterval: TimeInterval = 60 * 60
    static let manualInterval: TimeInterval = 30
    static let renewEarly: TimeInterval = 60 * 60
    static let days = 90
    static let daysPerWindow = 30
    /// More than anyone needs, in case COROS stops looking at the dates.
    static let requestsPerSync = 30

    private(set) var isConnecting = false
    private(set) var problem: Problem?
    private(set) var lastTry: Date?
    private(set) var syncing: Task<Void, Never>?
    /// Goes up whenever the saved session changed, so a screen that read it reads it again.
    private var revision = 0

    @ObservationIgnored private let store: ImportedHealthWorkoutStore
    @ObservationIgnored private let storage: AIKeyStorage
    @ObservationIgnored private let client: COROSClient
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let calendar: Calendar
    /// Another number after connecting or disconnecting, so work begun before that saves nothing.
    @ObservationIgnored private var turn = 0

    init(
        store: ImportedHealthWorkoutStore, storage: AIKeyStorage = .thisPhone, client: COROSClient = COROSClient(),
        defaults: UserDefaults = .standard, calendar: Calendar = .current
    ) {
        self.store = store
        self.storage = storage
        self.client = client
        self.defaults = defaults
        self.calendar = calendar
        lastTry = defaults.object(forKey: Self.lastTryKey) as? Date
    }

    // MARK: - The saved session

    var session: COROSSession? {
        _ = revision
        return storage.load(Self.sessionKey).flatMap { try? JSONDecoder().decode(COROSSession.self, from: Data($0.utf8)) }
    }

    var lastSynced: Date? { store.coros.syncedAt }
    var hasWorkouts: Bool { !store.coros.workouts.isEmpty }

    /// Both tokens in one entry, so there is never a new one next to an old one.
    private func save(_ session: COROSSession) -> Bool {
        guard let data = try? JSONEncoder().encode(session),
              storage.save(Self.sessionKey, String(decoding: data, as: UTF8.self)) else { return false }
        revision += 1
        return true
    }

    // MARK: - Connecting

    /// - Parameter browser: opens a page and returns the `fudai://` link it ends on.
    func connect(to region: COROSRegion, browser: (URL) async throws(AISignInProblem) -> URL) async {
        guard !isConnecting else { return }
        isConnecting = true
        problem = nil
        defer { isConnecting = false }
        let begun = turn
        do throws(AISignInProblem) {
            let attempt = COROSSignInAttempt(region: region, clientID: try await client.register(in: region), startedAt: client.now())
            let code = try attempt.code(from: try await browser(attempt.page), now: client.now())
            let session = try await client.session(for: attempt, code: code)
            guard begun == turn, save(session) else {
                revoke(session)
                throw .failed
            }
        } catch {
            problem = switch error {
            case .cancelled: nil
            case .offline: .offline
            default: .signIn
            }
            return
        }
        startOver()
        // It could be another account, so everything is asked for again.
        store.markCOROSSynced(at: nil)
        startSync()
    }

    /// Signs out on this phone, also without a connection.
    func disconnect(keepingWorkouts: Bool) {
        let old = session
        _ = storage.delete(Self.sessionKey)
        revision += 1
        startOver()
        if keepingWorkouts { store.markCOROSSynced(at: nil) } else { store.removeCOROSWorkouts() }
        if let old { revoke(old) }
    }

    private func startOver() {
        turn += 1
        syncing = nil
        problem = nil
        lastTry = nil
        defaults.removeObject(forKey: Self.lastTryKey)
        defaults.removeObject(forKey: Self.waitUntilKey)
    }

    private func revoke(_ session: COROSSession) {
        Task { await client.revoke(session) }
    }

    // MARK: - Syncing

    /// When the app opens or comes back to the front.
    func syncIfDue() {
        if let until = defaults.object(forKey: Self.waitUntilKey) as? Date,
           (0...Self.automaticInterval).contains(until.timeIntervalSince(client.now())) { return }
        if wait(Self.automaticInterval) == 0 { startSync() }
    }

    func syncNow() {
        if manualWait == 0 { startSync() }
    }

    /// Seconds until Sync Now works again.
    var manualWait: TimeInterval { wait(Self.manualInterval) }

    /// A last try in the future comes from a clock that was set back, and doesn't count.
    private func wait(_ interval: TimeInterval) -> TimeInterval {
        guard let lastTry else { return 0 }
        let passed = client.now().timeIntervalSince(lastTry)
        return (0..<interval).contains(passed) ? interval - passed : 0
    }

    private func startSync() {
        guard syncing == nil, let session, !session.ended else { return }
        problem = nil
        lastTry = client.now()
        defaults.set(lastTry, forKey: Self.lastTryKey)
        let begun = turn
        syncing = Task {
            let problem = await sync(begun)
            guard begun == turn else { return }
            self.problem = problem
            syncing = nil
        }
    }

    private func sync(_ begun: Int) async -> Problem? {
        let started = client.now()
        let today = calendar.startOfDay(for: started)
        // The account's time zone can be a day ahead.
        let last = day(today, 1)
        var first = day(last, 1 - Self.days)
        // A watch can upload late.
        if let synced = store.coros.syncedAt { first = max(first, day(min(calendar.startOfDay(for: synced), today), -3)) }

        // The newest is asked for first, so that is what is there if COROS stops answering.
        var windows: [(first: Date, last: Date)] = []
        while first <= last {
            let end = min(last, day(first, Self.daysPerWindow - 1))
            windows.append((first, end))
            first = day(end, 1)
        }
        var requests = 0
        var mayRenew = true
        while let window = windows.popLast() {
            guard requests < Self.requestsPerSync else { return .unexpected }
            let from = StrengthWorkoutDate.key(for: window.first, calendar: calendar)
            let through = StrengthWorkoutDate.key(for: window.last, calendar: calendar)
            var reply = COROSReply.refused
            do {
                requests += 1
                reply = await client.sportRecords(from: from, through: through, session: try await freshSession(begun))
                guard begun == turn else { return nil }
                if reply == .refused, mayRenew {
                    mayRenew = false
                    reply = await client.sportRecords(from: from, through: through, session: try await freshSession(begun, renewing: true))
                }
            } catch AISignInProblem.offline {
                return .offline
            } catch AISignInProblem.expired {
                return nil // The session says so itself.
            } catch {
                return .unexpected
            }
            guard begun == turn else { return nil }

            switch reply {
            case .workouts(let records, let isComplete, let listed):
                let isCut = listed >= COROSClient.limit
                if isCut, window.first < window.last {
                    let days = calendar.dateComponents([.day], from: window.first, to: window.last).day ?? 1
                    let middle = day(window.first, days / 2)
                    windows += [(window.first, middle), (day(middle, 1), window.last)]
                    continue
                }
                store.saveCOROS(
                    records.compactMap { $0.workout(calendar: calendar) }, from: from, through: through,
                    replacing: isComplete && !isCut
                )
            case .limited:
                defaults.set(client.now().addingTimeInterval(Self.automaticInterval), forKey: Self.waitUntilKey)
                return .unexpected
            case .offline:
                return .offline
            case .unreadable, .failed, .refused:
                return .unexpected
            }
        }
        store.markCOROSSynced(at: started)
        return nil
    }

    private func day(_ date: Date, _ offset: Int) -> Date { calendar.date(byAdding: .day, value: offset, to: date) ?? date }

    /// The session to ask with, renewed first when it is about to end. There is one sync at a time,
    /// so there is one renewal at a time.
    private func freshSession(_ begun: Int, renewing: Bool = false) async throws(AISignInProblem) -> COROSSession {
        guard begun == turn, let current = session, !current.ended else { throw .cancelled }
        if !renewing, client.now() < current.expiresAt.addingTimeInterval(-Self.renewEarly) { return current }
        // Finishes when the person leaves the app, or the new tokens would be lost.
        let background = UIApplication.shared.beginBackgroundTask(withName: "COROS sign-in")
        defer { UIApplication.shared.endBackgroundTask(background) }
        let fresh: COROSSession
        do {
            fresh = try await client.refresh(current)
        } catch {
            guard begun == turn else { throw .cancelled }
            if error == .expired {
                var ended = current
                ended.ended = true
                _ = save(ended)
                throw .expired
            }
            // Renewed a little early, so it may still work.
            if !renewing, client.now() < current.expiresAt { return current }
            throw error
        }
        guard begun == turn else {
            revoke(fresh)
            throw .cancelled
        }
        // Saved before it is used: COROS may already have retired the old refresh token.
        guard save(fresh) else { throw .failed }
        return fresh
    }
}

extension AIKeyStorage {
    /// Left out of the phone's own backups too: two phones can't share a refresh token that is replaced each time.
    static var thisPhone: AIKeyStorage {
        AIKeyStorage(save: { KeychainHelper.save(key: $0, value: $1, thisDeviceOnly: true) })
    }
}
