import Foundation
import Observation

/// The person's private groups. `WeeklyChallengeStore` owns it, together with the profile and the points.
/// The last list and leaderboards stay on the phone, so they show at once and without a connection.
@Observable
@MainActor
final class ChallengeGroupsStore {
    /// The challenge profile, which the groups belong to.
    struct Session {
        /// Nil while there is no profile to use.
        let token: () -> String?
        let participantID: () -> String?
        /// The server doesn't know the sign-in any more.
        let forget: () -> Void
    }

    private struct Cache: Codable {
        var groups: [ChallengeGroup]
        /// The week the places in `groups` are from.
        var week: String
        var boards: [String: ChallengeGroupBoard] = [:]
    }

    nonisolated static let cacheKey = "challenge.groups.v1"

    /// Nil until the list has been loaded once.
    var groups: [ChallengeGroup]? { cache?.groups }
    private(set) var isLoading = false
    private(set) var isOffline = false
    /// The code of an invite link that was opened, until the join screen takes it. Empty for a link without one.
    var pendingInvite: String?

    private var cache: Cache?
    /// Counts changes made here, so an answer from before one doesn't undo it.
    @ObservationIgnored private var changes = 0
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let api: WeeklyChallengeAPIClient
    @ObservationIgnored private let session: Session

    init(defaults: UserDefaults, api: WeeklyChallengeAPIClient, session: Session) {
        self.defaults = defaults
        self.api = api
        self.session = session
        cache = defaults.data(forKey: Self.cacheKey).flatMap { try? JSONDecoder().decode(Cache.self, from: $0) }
    }

    func group(_ id: String) -> ChallengeGroup? { groups?.first { $0.id == id } }

    func board(_ id: String, weekStart: String) -> ChallengeGroupBoard? { cache?.boards[Self.key(id, weekStart)] }

    /// The place in the list, unless it is from an earlier week.
    func place(in group: ChallengeGroup, week: String) -> Int? { cache?.week == week ? group.viewerRank : nil }

    /// Forgets everything, with the profile.
    func clear() {
        cache = nil
        isOffline = false
        changes += 1
        defaults.removeObject(forKey: Self.cacheKey)
    }

    // MARK: - Reading

    @discardableResult
    func refresh(week: String) async -> ChallengeGroupFailure? {
        isLoading = true
        defer { isLoading = false }
        let result = await read { try await self.api.groups(token: $0) }
        switch result {
        case .success(let groups):
            let ids = Set(groups.map(\.id))
            let boards = (cache?.boards ?? [:]).filter { ids.contains($0.value.group.id) }
            save(Cache(groups: groups, week: week, boards: boards))
            return nil
        case .failure(let failure):
            return failure
        }
    }

    @discardableResult
    func loadBoard(_ id: String, weekStart: String) async -> ChallengeGroupFailure? {
        isLoading = true
        defer { isLoading = false }
        let result = await read { try await self.api.groupLeaderboard(id, weekStart: weekStart, token: $0) }
        switch result {
        case .success(let board):
            guard var cache else { return nil }
            cache.boards[Self.key(id, weekStart)] = board
            // This week and the last one are all the screen can show.
            let weeks = Set(cache.boards.values.map(\.weekStart)).sorted().suffix(2)
            cache.boards = cache.boards.filter { weeks.contains($0.value.weekStart) }
            Self.put(board.group, in: &cache)
            save(cache)
            return nil
        case .failure(let failure):
            if failure == .groupNotFound { drop(id) }
            return failure
        }
    }

    // MARK: - Joining

    func preview(code: String) async -> Result<ChallengeGroupPreview, ChallengeGroupFailure> {
        await call(rejected: .invalidCode) { try await self.api.previewGroup(code: code, token: $0) }
    }

    func join(code: String, week: String) async -> Result<ChallengeGroup, ChallengeGroupFailure> {
        await change(week: week, rejected: .invalidCode) { try await self.api.joinGroup(code: code, token: $0) }
    }

    func create(name: String, week: String) async -> Result<ChallengeGroup, ChallengeGroupFailure> {
        await change(week: week, rejected: .invalidName) { try await self.api.createGroup(name: name, token: $0) }
    }

    // MARK: - Changing

    func rename(_ id: String, to name: String) async -> ChallengeGroupFailure? {
        await change(id, rejected: .invalidName) { try await self.api.renameGroup(id, name: name, token: $0) }
    }

    func replaceCode(_ id: String) async -> ChallengeGroupFailure? {
        await change(id) { try await self.api.replaceGroupCode(id, token: $0) }
    }

    func delete(_ id: String) async -> ChallengeGroupFailure? {
        let result = await call { try await self.api.deleteGroup(id, token: $0) }
        return dropped(id, after: result, goneAlready: [.groupNotFound])
    }

    func leave(_ id: String) async -> ChallengeGroupFailure? {
        // The server's own mark first: it is right whatever the saved profile says.
        let own = cache?.boards.values.lazy.filter { $0.group.id == id }.flatMap(\.members).first(where: \.isViewer)?.participantId
        guard let own = own ?? session.participantID() else { return .signedOut }
        let result = await call { try await self.api.removeGroupMember(own, from: id, token: $0) }
        return dropped(id, after: result, goneAlready: [.groupNotFound, .memberNotFound])
    }

    func remove(_ member: ChallengeGroupMember, from id: String) async -> ChallengeGroupFailure? {
        let result = await call { try await self.api.removeGroupMember(member.participantId, from: id, token: $0) }
        if case .failure(let failure) = result {
            if failure == .groupNotFound { drop(id) }
            guard failure == .memberNotFound else { return failure }
        }
        guard var cache else { return nil }
        for (key, board) in cache.boards where board.group.id == id {
            cache.boards[key]?.members.removeAll { $0.id == member.id }
        }
        if case .success = result, let index = cache.groups.firstIndex(where: { $0.id == id }) {
            cache.groups[index].memberCount -= 1
        }
        changes += 1
        save(cache)
        return nil
    }

    // MARK: - Requests

    /// A request for the current profile. An answer for a profile that is gone is dropped.
    private func call<Value>(
        rejected: ChallengeGroupFailure = .other, _ work: @escaping (String) async throws -> Value
    ) async -> Result<Value, ChallengeGroupFailure> {
        guard let token = session.token() else { return .failure(.signedOut) }
        do {
            let value = try await work(token)
            guard session.token() == token else { return .failure(.cancelled) }
            isOffline = false
            return .success(value)
        } catch {
            guard session.token() == token else { return .failure(.cancelled) }
            let failure = ChallengeGroupFailure(error, rejected: rejected)
            if failure == .signedOut { session.forget() }
            if failure == .offline { isOffline = true }
            return .failure(failure)
        }
    }

    /// Reads again when something was changed here in the meantime.
    private func read<Value>(_ work: @escaping (String) async throws -> Value) async -> Result<Value, ChallengeGroupFailure> {
        while true {
            let before = changes
            let result = await call(work)
            if case .success = result, changes != before { continue }
            return result
        }
    }

    private func change(
        week: String, rejected: ChallengeGroupFailure, _ work: @escaping (String) async throws -> ChallengeGroup
    ) async -> Result<ChallengeGroup, ChallengeGroupFailure> {
        let result = await call(rejected: rejected, work)
        if case .success(let group) = result {
            var cache = cache ?? Cache(groups: [], week: week)
            Self.put(group, in: &cache)
            changes += 1
            save(cache)
        }
        return result
    }

    private func change(
        _ id: String, rejected: ChallengeGroupFailure = .other, _ work: @escaping (String) async throws -> ChallengeGroup
    ) async -> ChallengeGroupFailure? {
        switch await call(rejected: rejected, work) {
        case .success(let group):
            guard var cache else { return nil }
            Self.put(group, in: &cache)
            changes += 1
            save(cache)
            return nil
        case .failure(let failure):
            if failure == .groupNotFound { drop(id) }
            return failure
        }
    }

    private func dropped(
        _ id: String, after result: Result<Void, ChallengeGroupFailure>, goneAlready: [ChallengeGroupFailure]
    ) -> ChallengeGroupFailure? {
        if case .failure(let failure) = result, !goneAlready.contains(failure) { return failure }
        drop(id)
        return nil
    }

    private func drop(_ id: String) {
        guard var cache else { return }
        cache.groups.removeAll { $0.id == id }
        cache.boards = cache.boards.filter { $0.value.group.id != id }
        changes += 1
        save(cache)
    }

    private static func put(_ group: ChallengeGroup, in cache: inout Cache) {
        if let index = cache.groups.firstIndex(where: { $0.id == group.id }) {
            cache.groups[index] = group
        } else {
            cache.groups.append(group)
        }
    }

    private static func key(_ id: String, _ weekStart: String) -> String { "\(id)|\(weekStart)" }

    private func save(_ cache: Cache) {
        self.cache = cache
        if let data = try? JSONEncoder().encode(cache) { defaults.set(data, forKey: Self.cacheKey) }
    }
}
