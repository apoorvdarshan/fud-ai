import Foundation
import Observation

enum WeeklyChallengeSessionPolicy {
    static func shouldClearLocalIdentity(after error: Error) -> Bool {
        guard let apiError = error as? WeeklyChallengeAPIError,
              case .server(let statusCode, _, _) = apiError
        else {
            return false
        }
        return statusCode == 401
    }

    /// The server read the request and won't take it, so sending the same again is pointless.
    static func isRejected(_ error: Error) -> Bool {
        guard case WeeklyChallengeAPIError.server(let statusCode, _, _) = error else { return false }
        return statusCode == 400 || statusCode == 422
    }

    static func deletionIsComplete(statusCode: Int) -> Bool {
        statusCode == 401 || statusCode == 404
    }
}

struct WeeklyChallengeLeaderboardCache: Codable, Equatable {
    static let pageSize = 20
    static let freshFor: TimeInterval = 60
    struct Entry: Codable, Equatable {
        let response: WeeklyChallengeLeaderboardResponse
        let savedAt: Date
    }

    private(set) var entries: [String: Entry] = [:]

    static func key(category: WeeklyChallengeCategory, weekStart: String, offset: Int = 0, period: ChallengePeriod = .weekly) -> String {
        let prefix = (period == .weekly ? "" : "\(period.rawValue)|") + "\(weekStart)|\(category.rawValue)"
        return offset == 0 ? prefix : "\(prefix)|\(offset)"
    }

    func entry(category: WeeklyChallengeCategory, weekStart: String, offset: Int = 0, period: ChallengePeriod = .weekly) -> Entry? {
        entries[Self.key(category: category, weekStart: weekStart, offset: offset, period: period)]
    }

    mutating func insert(_ response: WeeklyChallengeLeaderboardResponse, savedAt: Date) {
        entries[Self.key(category: response.category, weekStart: response.weekStart, offset: response.offset ?? 0, period: response.period ?? .weekly)] = Entry(
            response: response,
            savedAt: savedAt
        )
        if entries.count > 30 {
            let retainedKeys = Set(
                entries.sorted { $0.value.savedAt > $1.value.savedAt }
                    .prefix(30)
                    .map { $0.key }
            )
            entries = entries.filter { retainedKeys.contains($0.key) }
        }
    }

    var newestEntry: Entry? {
        entries.values.filter {
            ($0.response.offset ?? 0) == 0 && ($0.response.period ?? .weekly) == .weekly
        }.max { $0.savedAt < $1.savedAt }
    }

    mutating func remove(period: ChallengePeriod) {
        entries = entries.filter { $0.value.response.period != period }
    }

    /// Keep the last visible rankings for offline use, but don't serve them as fresh after a score write.
    mutating func markStale(period: ChallengePeriod, start: String) {
        for key in Array(entries.keys) {
            guard let entry = entries[key], entry.response.period == period,
                  entry.response.weekStart == start else { continue }
            entries[key] = Entry(response: entry.response, savedAt: .distantPast)
        }
    }

    var knownParticipants: [WeeklyChallengeParticipant] {
        var participants: [String: WeeklyChallengeParticipant] = [:]
        for entry in entries.values {
            for participant in entry.response.rankings {
                participants[participant.participantId] = participant
            }
            if let viewer = entry.response.viewer {
                participants[viewer.participantId] = viewer
            }
        }
        return Array(participants.values)
    }
}

/// Where the challenge's credential is kept: the Keychain, or memory in tests and sample pictures.
struct WeeklyChallengeVault {
    var load: (String) -> String?
    var save: (String, String) -> Void
    var delete: (String) -> Void

    static let keychain = WeeklyChallengeVault(
        load: { KeychainHelper.load(key: $0) },
        save: { KeychainHelper.save(key: $0, value: $1) },
        delete: { KeychainHelper.delete(key: $0) }
    )
}

@Observable
@MainActor
final class WeeklyChallengeStore {
    /// What the server has, so totals that haven't changed aren't sent again.
    private struct SentScores: Codable {
        var byWeek: [String: WeeklyChallengeScore] = [:]
        /// The finished week whose final totals are in. They are sent once.
        var settledWeek: String?
    }

    static let tokenKey = "weeklyChallenge.bearerToken.v1"
    nonisolated static let participantIDKey = "weeklyChallenge.participantID.v1"
    nonisolated static let publicProfileKey = "weeklyChallenge.publicProfile.v1"
    static let cachedLeaderboardKey = "weeklyChallenge.cachedLeaderboard.points.v1"
    nonisolated static let sentScoresKey = "weeklyChallenge.sentScores.v1"
    nonisolated static let countsHealthWorkoutsKey = "weeklyChallenge.countsHealthWorkouts.v1"
    /// Boards and totals of versions that ranked day counts.
    private static let retiredKeys = ["weeklyChallenge.cachedLeaderboard.v1", "weeklyChallenge.pendingScore.v1"]
    /// At most one send this often while the Challenge page is closed.
    static let quietSyncInterval: TimeInterval = 3 * 60
    static let pendingDeletionKey = "weeklyChallenge.pendingDeletion.v1"
    private static let blockedParticipantIDsKey = "weeklyChallenge.blockedParticipantIDs.v1"
    private static let enabledPeriodsKey = "challenge.periodConsent.v1"
    private static let sharedMembershipKey = "challenge.sharedMembershipParticipant.v1"

    private(set) var publicProfile: WeeklyChallengePublicProfile?
    private(set) var participantID: String?
    private(set) var isRefreshing = false
    private(set) var isProfileMutationInProgress = false
    private(set) var isSubmittingReport = false
    private(set) var isOffline = false
    private(set) var errorMessage: String?
    private(set) var hasPendingDeletion = false
    private(set) var blockedParticipantIDs: Set<String> = []
    private(set) var enabledPeriods: Set<ChallengePeriod> = []
    private(set) var busyPeriod: ChallengePeriod?
    private(set) var refreshingPeriod: ChallengePeriod?
    /// "Count workouts from Apple Health": off until the person turns it on, and off again after leaving.
    var countsHealthWorkouts: Bool {
        didSet { defaults.set(countsHealthWorkouts, forKey: Self.countsHealthWorkoutsKey) }
    }

    /// The person's private groups, which use the same profile and points.
    @ObservationIgnored private(set) lazy var groups = ChallengeGroupsStore(
        defaults: defaults, api: api,
        session: .init(
            token: { [weak self] in self?.isJoined == true ? self?.bearerToken : nil },
            participantID: { [weak self] in self?.participantID },
            forget: { [weak self] in self?.clearLocalIdentity() }
        )
    )

    /// The clock, which tests and sample pictures set.
    @ObservationIgnored let now: () -> Date
    private let defaults: UserDefaults
    private let api: WeeklyChallengeAPIClient
    private let vault: WeeklyChallengeVault
    @ObservationIgnored private var sentScores: SentScores
    @ObservationIgnored private var lastQuietSync: Date?
    private var leaderboardCache = WeeklyChallengeLeaderboardCache()
    private var refreshGeneration = 0
    private var publishedPeriodScores: [ChallengePeriod: ChallengePeriodScore] = [:]
    private var periodRefreshGeneration = 0
    private var periodMutationTails: [ChallengePeriod: Task<Bool, Never>] = [:]

    init(
        defaults: UserDefaults = .standard,
        api: WeeklyChallengeAPIClient = WeeklyChallengeAPIClient(),
        vault: WeeklyChallengeVault? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.defaults = defaults
        self.api = api
        let vault = vault ?? .keychain
        self.vault = vault
        self.now = now
        Self.retiredKeys.forEach(defaults.removeObject)
        countsHealthWorkouts = defaults.bool(forKey: Self.countsHealthWorkoutsKey)
        sentScores = Self.decode(SentScores.self, from: defaults.data(forKey: Self.sentScoresKey)) ?? SentScores()
        participantID = defaults.string(forKey: Self.participantIDKey)
        publicProfile = Self.decode(
            WeeklyChallengePublicProfile.self,
            from: defaults.data(forKey: Self.publicProfileKey)
        )
        hasPendingDeletion = vault.load(Self.pendingDeletionKey) == "1"
        blockedParticipantIDs = Set(
            defaults.stringArray(forKey: Self.blockedParticipantIDsKey) ?? []
        )
        enabledPeriods = Set((defaults.stringArray(forKey: Self.enabledPeriodsKey) ?? []).compactMap(ChallengePeriod.init(rawValue:)))
        if let cache = Self.decode(
            WeeklyChallengeLeaderboardCache.self,
            from: defaults.data(forKey: Self.cachedLeaderboardKey)
        ) {
            leaderboardCache = cache
        }

        // A public id without its private bearer cannot update or delete the
        // profile. Drop the incomplete local identity instead of presenting it
        // as a recoverable account.
        if hasPendingDeletion {
            if bearerToken == nil {
                vault.delete(Self.pendingDeletionKey)
                hasPendingDeletion = false
                clearLocalIdentity(deleteCredential: false)
            }
        } else if participantID != nil, bearerToken == nil {
            clearLocalIdentity()
        } else if participantID == nil, bearerToken != nil {
            vault.delete(Self.tokenKey)
        }
    }

    var isJoined: Bool {
        !hasPendingDeletion && participantID != nil && bearerToken != nil
    }

    var knownParticipants: [WeeklyChallengeParticipant] {
        leaderboardCache.knownParticipants
    }
    var supportsExpandedPeriods: Bool { leaderboardCache.newestEntry?.response.period == .weekly }

    func leaderboardFor(
        category: WeeklyChallengeCategory,
        weekStart: String,
        offset: Int = 0,
        period: ChallengePeriod = .weekly
    ) -> WeeklyChallengeLeaderboardResponse? {
        leaderboardCache.entry(category: category, weekStart: weekStart, offset: offset, period: period)?.response
    }

    /// Paging only reads the public board; it never reuploads a score.
    @discardableResult
    func loadPage(category: WeeklyChallengeCategory, weekStart: String, offset: Int,
                  period: ChallengePeriod = .weekly, force: Bool = false) async -> Bool {
        guard offset >= 0, isJoined, let token = bearerToken,
              period == .weekly || enabledPeriods.contains(period) else { return false }
        if !force, let cached = leaderboardCache.entry(category: category, weekStart: weekStart, offset: offset, period: period),
           Date.now.timeIntervalSince(cached.savedAt) < WeeklyChallengeLeaderboardCache.freshFor {
            return true
        }
        do {
            let response = try await api.leaderboard(category: category, weekStart: weekStart, offset: offset, period: period, token: token)
            guard !Task.isCancelled, isJoined, bearerToken == token,
                  period == .weekly || enabledPeriods.contains(period),
                  (response.period ?? .weekly) == period,
                  response.category == category, response.weekStart == weekStart, response.offset == offset else { return false }
            persistLeaderboard(response)
            return true
        } catch {
            return false
        }
    }

    func refreshPeriod(category: WeeklyChallengeCategory, score: ChallengePeriodScore, accept: Bool = false, force: Bool = false) async {
        let period = score.period
        guard period != .weekly, (accept || enabledPeriods.contains(period)),
              !Task.isCancelled, isJoined else { return }
        if accept {
            guard busyPeriod == nil else { return }
            busyPeriod = period
            let joined = await publishPeriodScore(score, accept: true)
            busyPeriod = nil
            guard joined else { return }
        }
        guard !Task.isCancelled else { return }
        periodRefreshGeneration += 1
        let generation = periodRefreshGeneration
        refreshingPeriod = period
        defer {
            if generation == periodRefreshGeneration { refreshingPeriod = nil }
        }
        if !accept {
            // Join any in-flight write for this board before using its cache or requesting rankings.
            _ = await publishPeriodScore(score, accept: false)
        }
        guard !Task.isCancelled, generation == periodRefreshGeneration else { return }
        let loaded = await loadPage(category: category, weekStart: score.periodStart, offset: 0, period: period, force: force)
        guard !Task.isCancelled, generation == periodRefreshGeneration else { return }
        isOffline = !loaded && leaderboardFor(category: category, weekStart: score.periodStart, period: period) != nil
        if loaded { errorMessage = nil }
    }

    func syncEnabledPeriodScores(_ scores: [ChallengePeriodScore]) async {
        for score in scores {
            guard !Task.isCancelled else { return }
            _ = await publishPeriodScore(score, accept: false)
        }
    }

    private func publishPeriodScore(_ score: ChallengePeriodScore, accept: Bool) async -> Bool {
        let period = score.period
        guard period != .weekly, (accept || enabledPeriods.contains(period)),
              isJoined, let token = bearerToken else { return false }
        return await serializePeriodMutation(period) {
            guard self.isJoined, token == self.bearerToken,
                  accept || self.enabledPeriods.contains(period) else { return false }
            if !accept, self.publishedPeriodScores[period] == score { return true }
            do {
                try await self.api.putPeriodScore(score, token: token)
                guard self.isJoined, token == self.bearerToken else { return false }
                self.leaderboardCache.markStale(period: period, start: score.periodStart)
                self.persist(self.leaderboardCache, key: Self.cachedLeaderboardKey)
                self.publishedPeriodScores[period] = score
                if accept { self.enabledPeriods.insert(period); self.persistEnabledPeriods() }
                return true
            } catch {
                guard token == self.bearerToken else { return false }
                if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) { self.clearLocalIdentity() }
                else if accept {
                    self.record(error, fallback: WeeklyChallengeL10n.text("The leaderboard could not be updated. Pull down to try again."))
                }
                return false
            }
        }
    }

    /// Serialize writes within a board (including opt-out), without making another board wait.
    private func serializePeriodMutation(_ period: ChallengePeriod, _ operation: @escaping @MainActor () async -> Bool) async -> Bool {
        let predecessor = periodMutationTails[period]
        let mutation = Task { @MainActor in
            _ = await predecessor?.value
            return await operation()
        }
        periodMutationTails[period] = mutation
        return await mutation.value
    }

    func leavePeriod(_ period: ChallengePeriod) async {
        guard busyPeriod == nil, enabledPeriods.contains(period), let token = bearerToken else { return }
        busyPeriod = period
        defer { busyPeriod = nil }
        _ = await serializePeriodMutation(period) {
            guard self.isJoined, token == self.bearerToken else { return false }
            return await self.removePeriod(period, token: token)
        }
    }

    private func removePeriod(_ period: ChallengePeriod, token: String) async -> Bool {
        do {
            try await api.deletePeriod(period, token: token)
            guard isJoined, token == bearerToken else { return false }
            enabledPeriods.remove(period)
            publishedPeriodScores[period] = nil
            leaderboardCache.remove(period: period)
            persist(leaderboardCache, key: Self.cachedLeaderboardKey)
            persistEnabledPeriods()
            return true
        } catch {
            record(error, fallback: WeeklyChallengeL10n.text("The leaderboard could not be updated. Pull down to try again."))
            return false
        }
    }

    private func persistEnabledPeriods() {
        defaults.set(enabledPeriods.map(\.rawValue).sorted(), forKey: Self.enabledPeriodsKey)
    }

    func lastUpdatedFor(
        category: WeeklyChallengeCategory,
        weekStart: String
    ) -> Date? {
        guard let entry = leaderboardCache.entry(category: category, weekStart: weekStart) else {
            return nil
        }
        return Self.serverDate(entry.response.updatedAt) ?? entry.savedAt
    }

    /// Sends the week's totals and reads the board again, while the Challenge page is open.
    /// - Parameters:
    ///   - weekStart: the week on screen, this one unless given.
    ///   - lastWeek: the finished week's totals, sent once.
    func refresh(
        category: WeeklyChallengeCategory,
        weekStart: String? = nil,
        score: WeeklyChallengeScore,
        lastWeek: WeeklyChallengeScore? = nil
    ) async {
        guard isJoined, let token = bearerToken else {
            isRefreshing = false
            return
        }
        refreshGeneration += 1
        let generation = refreshGeneration
        isRefreshing = true
        defer {
            if generation == refreshGeneration { isRefreshing = false }
        }

        if let lastWeek { await settle(lastWeek) }
        do {
            try await send(score)
        } catch is CancellationError {
            return
        } catch {
            handle(
                error,
                fallback: WeeklyChallengeL10n.text("Your latest weekly totals are saved on this device and will retry automatically.")
            )
        }
        guard isJoined else { return }

        do {
            // The person's own place always comes from the overall board.
            for board in category == .overall ? [.overall] : [category, .overall] {
                let response = try await api.leaderboard(
                    category: board,
                    weekStart: weekStart ?? score.weekStart,
                    token: token
                )
                guard generation == refreshGeneration, isJoined else { return }
                persistLeaderboard(response)
            }
            isOffline = false
            errorMessage = nil
        } catch is CancellationError {
            return
        } catch {
            guard generation == refreshGeneration else { return }
            // The server may have removed an inactive profile. That discards the unusable
            // local enrollment so the person can opt in again.
            handle(
                error,
                fallback: WeeklyChallengeL10n.text("The leaderboard could not be updated. Pull down to try again.")
            )
        }
    }

    /// Keeps the person's place right while the Challenge page is closed: called when the app
    /// comes to the front and when it leaves it. A failure says nothing, and the next call tries again.
    func syncQuietly(thisWeek: WeeklyChallengeScore, lastWeek: WeeklyChallengeScore) async {
        guard isJoined, needsSending(thisWeek) || needsSettling(lastWeek) else { return }
        let time = now()
        if let lastQuietSync, abs(time.timeIntervalSince(lastQuietSync)) < Self.quietSyncInterval { return }
        lastQuietSync = time
        await upload(thisWeek: thisWeek, lastWeek: lastWeek)
    }

    /// Sends what changed since the last time, without reading a public board: groups need no more.
    /// A failure says nothing, and the next call tries again.
    func upload(thisWeek: WeeklyChallengeScore, lastWeek: WeeklyChallengeScore) async {
        guard isJoined else { return }
        await settle(lastWeek)
        guard needsSending(thisWeek) else { return }
        do {
            try await send(thisWeek)
        } catch {
            if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) { clearLocalIdentity() }
        }
    }

    private func needsSending(_ score: WeeklyChallengeScore) -> Bool {
        guard let sent = sentScores.byWeek[score.weekStart] else { return !score.isEmpty }
        return sent != score
    }

    private func needsSettling(_ lastWeek: WeeklyChallengeScore) -> Bool {
        sentScores.settledWeek != lastWeek.weekStart && needsSending(lastWeek) && !joinedThisWeek
    }

    /// A week that ended before the person joined stays without them.
    private var joinedThisWeek: Bool {
        guard let joined = publicProfile?.createdAt.flatMap(Self.serverDate) else { return false }
        return joined >= WeeklyChallengeWeek.containing(now()).start
    }

    /// Sends a finished week's final totals, once: goals changed later must not move its places.
    private func settle(_ lastWeek: WeeklyChallengeScore) async {
        guard isJoined, sentScores.settledWeek != lastWeek.weekStart else { return }
        if needsSettling(lastWeek) {
            do {
                try await send(lastWeek)
            } catch {
                if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) { clearLocalIdentity() }
                // Tried again next time, unless the server says these totals are not acceptable.
                guard WeeklyChallengeSessionPolicy.isRejected(error) else { return }
            }
        }
        guard isJoined else { return }
        sentScores.settledWeek = lastWeek.weekStart
        persist(sentScores, key: Self.sentScoresKey)
    }

    private func send(_ score: WeeklyChallengeScore) async throws {
        guard isJoined, let token = bearerToken else { return }
        _ = try await api.putWeeklyScore(score, token: token)
        guard isJoined, bearerToken == token else { return }
        isOffline = false
        sentScores.byWeek[score.weekStart] = score
        // This week and the last one are all that can still change.
        for old in sentScores.byWeek.keys.sorted().dropLast(2) { sentScores.byWeek[old] = nil }
        persist(sentScores, key: Self.sentScoresKey)
    }

    @discardableResult
    func join(
        input: WeeklyChallengeProfileInput,
        acceptedRules: Bool,
        eligibilityAccepted: Bool,
        score: WeeklyChallengeScore,
        category: WeeklyChallengeCategory
    ) async -> Bool {
        guard !isProfileMutationInProgress,
              !hasPendingDeletion,
              acceptedRules,
              eligibilityAccepted
        else {
            return false
        }
        isProfileMutationInProgress = true
        errorMessage = nil
        defer { isProfileMutationInProgress = false }

        do {
            let response = try await api.createProfile(
                WeeklyChallengeCreateProfileRequest(
                    profile: input,
                    acceptedRules: acceptedRules,
                    eligibilityAccepted: eligibilityAccepted
                )
            )
            guard !response.participantId.isEmpty, !response.bearerToken.isEmpty else {
                throw WeeklyChallengeAPIError.invalidResponse
            }
            participantID = response.participantId
            publicProfile = response.profile
            defaults.set(response.participantId, forKey: Self.participantIDKey)
            vault.save(Self.tokenKey, response.bearerToken)
            persistPublicProfile(response.profile)
            // `refresh` sends the totals before it reads the board.
            await refresh(category: category, score: score)
            if isJoined { return true }
            errorMessage = WeeklyChallengeL10n.text("Fud AI could not join the challenge. Try again.")
            return false
        } catch {
            if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) {
                clearLocalIdentity()
                isOffline = false
            }
            record(
                error,
                fallback: WeeklyChallengeL10n.text("Fud AI could not join the challenge. Try again.")
            )
            return false
        }
    }

    @discardableResult
    func updateProfile(_ input: WeeklyChallengeProfileInput) async -> Bool {
        guard !isProfileMutationInProgress, let token = bearerToken else { return false }
        isProfileMutationInProgress = true
        errorMessage = nil
        defer { isProfileMutationInProgress = false }

        do {
            let response = try await api.updateProfile(input, token: token)
            publicProfile = response.profile
            persistPublicProfile(response.profile)
            isOffline = false
            return true
        } catch {
            if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) {
                clearLocalIdentity()
                isOffline = false
            }
            record(
                error,
                fallback: WeeklyChallengeL10n.text("Your public challenge profile could not be updated.")
            )
            return false
        }
    }

    /// Puts someone who only uses groups on the public leaderboard.
    @discardableResult
    func showOnPublicLeaderboard() async -> Bool {
        guard !isProfileMutationInProgress, let token = bearerToken else { return false }
        isProfileMutationInProgress = true
        errorMessage = nil
        defer { isProfileMutationInProgress = false }
        do {
            let response = try await api.setPublicLeaderboard(true, token: token)
            guard isJoined, bearerToken == token else { return false }
            publicProfile = response.profile
            persistPublicProfile(response.profile)
            isOffline = false
            return true
        } catch {
            handle(error, fallback: WeeklyChallengeL10n.text("Your public challenge profile could not be updated."))
            return false
        }
    }

    @discardableResult
    func leaveAndDeleteRemoteData() async -> Bool {
        guard !isProfileMutationInProgress, let token = bearerToken else { return false }
        isProfileMutationInProgress = true
        errorMessage = nil
        markDeletionPending()
        defer { isProfileMutationInProgress = false }

        do {
            try await deleteRemoteProfile(token: token)
            clearLocalIdentity()
            isOffline = false
            return true
        } catch {
            // Keep the bearer credential when deletion fails. It is required to
            // retry and is safer than leaving an unreachable remote profile.
            record(
                error,
                fallback: WeeklyChallengeL10n.text("Remote challenge data was not deleted. Check your connection and try again.")
            )
            return false
        }
    }

    /// Used by Settings > Delete Everything. The pending marker and bearer live
    /// in Keychain so wiping UserDefaults cannot make a failed remote deletion
    /// impossible to retry on the next launch.
    @discardableResult
    func deleteRemoteProfileForFullReset() async -> Bool {
        guard let token = bearerToken else {
            clearLocalIdentity()
            return true
        }
        markDeletionPending()
        do {
            try await deleteRemoteProfile(token: token)
            clearLocalIdentity()
            isOffline = false
            return true
        } catch {
            record(
                error,
                fallback: WeeklyChallengeL10n.text("Challenge deletion is pending and will retry automatically when Fud AI is online.")
            )
            return false
        }
    }

    func retryPendingDeletionIfNeeded() async {
        guard hasPendingDeletion else { return }
        guard let token = bearerToken else {
            clearLocalIdentity()
            return
        }
        do {
            try await deleteRemoteProfile(token: token)
            clearLocalIdentity()
            isOffline = false
        } catch {
            // This retry is intentionally quiet at launch. The pending marker
            // and credential remain in Keychain for the next attempt.
            if let apiError = error as? WeeklyChallengeAPIError, apiError.isOffline {
                isOffline = true
            }
        }
    }

    func block(_ participant: WeeklyChallengeParticipant) {
        guard !participant.isViewer, participant.participantId != participantID else { return }
        blockedParticipantIDs.insert(participant.participantId)
        defaults.set(Array(blockedParticipantIDs).sorted(), forKey: Self.blockedParticipantIDsKey)
    }

    func unblock(participantID: String) {
        blockedParticipantIDs.remove(participantID)
        defaults.set(Array(blockedParticipantIDs).sorted(), forKey: Self.blockedParticipantIDsKey)
    }

    func isBlocked(participantID: String) -> Bool {
        blockedParticipantIDs.contains(participantID)
    }

    @discardableResult
    func report(
        participant: WeeklyChallengeParticipant,
        reason: WeeklyChallengeReportReason,
        details: String
    ) async -> Bool {
        guard !isSubmittingReport,
              isJoined,
              !participant.isViewer,
              participant.participantId != participantID,
              let token = bearerToken
        else { return false }

        let sanitizedDetails = WeeklyChallengeReportDetailsValidator.submissionValue(details)
        isSubmittingReport = true
        errorMessage = nil
        defer { isSubmittingReport = false }

        do {
            _ = try await api.report(
                WeeklyChallengeReportRequest(
                    reportedParticipantId: participant.participantId,
                    reason: reason,
                    details: sanitizedDetails
                ),
                token: token
            )
            isOffline = false
            return true
        } catch {
            if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) {
                clearLocalIdentity()
                isOffline = false
            }
            record(
                error,
                fallback: WeeklyChallengeL10n.text("The report could not be sent. Try again.")
            )
            return false
        }
    }

    func clearError() {
        errorMessage = nil
    }

    private var bearerToken: String? {
        vault.load(Self.tokenKey)
    }

    private func markDeletionPending() {
        vault.save(Self.pendingDeletionKey, "1")
        hasPendingDeletion = true
    }

    private func deleteRemoteProfile(token: String) async throws {
        do {
            let response = try await api.deleteProfile(token: token)
            guard response.deleted else { throw WeeklyChallengeAPIError.invalidResponse }
        } catch WeeklyChallengeAPIError.server(let statusCode, _, _)
            where WeeklyChallengeSessionPolicy.deletionIsComplete(statusCode: statusCode) {
            // DELETE retries are idempotent from the app's perspective. A
            // missing or no-longer-authenticatable profile means this credential
            // cannot reference remaining public challenge data.
        }
    }

    private func clearLocalIdentity(deleteCredential: Bool = true) {
        participantID = nil
        publicProfile = nil
        sentScores = SentScores()
        lastQuietSync = nil
        countsHealthWorkouts = false
        leaderboardCache = WeeklyChallengeLeaderboardCache()
        enabledPeriods.removeAll()
        publishedPeriodScores.removeAll()
        groups.clear()
        defaults.removeObject(forKey: Self.participantIDKey)
        defaults.removeObject(forKey: Self.publicProfileKey)
        defaults.removeObject(forKey: Self.sentScoresKey)
        defaults.removeObject(forKey: Self.countsHealthWorkoutsKey)
        defaults.removeObject(forKey: Self.cachedLeaderboardKey)
        defaults.removeObject(forKey: Self.enabledPeriodsKey)
        defaults.removeObject(forKey: Self.sharedMembershipKey)
        if deleteCredential {
            vault.delete(Self.tokenKey)
            vault.delete(Self.pendingDeletionKey)
            hasPendingDeletion = false
        }
    }

    private func persistLeaderboard(_ response: WeeklyChallengeLeaderboardResponse) {
        leaderboardCache.insert(response, savedAt: .now)
        persist(leaderboardCache, key: Self.cachedLeaderboardKey)
    }

    private func persistPublicProfile(_ profile: WeeklyChallengePublicProfile) {
        persist(profile, key: Self.publicProfileKey)
    }

    private func persist<Value: Encodable>(_ value: Value, key: String) {
        guard let data = try? JSONEncoder().encode(value) else { return }
        defaults.set(data, forKey: key)
    }

    /// Forgets a sign-in the server no longer knows, and shows anything else.
    private func handle(_ error: Error, fallback: String) {
        if WeeklyChallengeSessionPolicy.shouldClearLocalIdentity(after: error) {
            clearLocalIdentity()
            isOffline = false
        } else {
            record(error, fallback: fallback)
        }
    }

    private func record(_ error: Error, fallback: String) {
        if let apiError = error as? WeeklyChallengeAPIError, apiError.isOffline {
            isOffline = true
            errorMessage = nil
        } else {
            errorMessage = fallback
        }
    }

    private static func decode<Value: Decodable>(_ type: Value.Type, from data: Data?) -> Value? {
        guard let data else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }

    private static func serverDate(_ value: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: value)
    }
}
