import Foundation
import Observation

/// What this phone knows about its part in the study. Kept in the Keychain, never in a backup.
nonisolated struct WeightStudyParticipation: Codable, Equatable {
    var token: String
    /// Day 0. Only the phone knows its date.
    var start: Date
    /// Nothing before this is sent: day 0, or the day sharing was turned on again.
    var sendsFrom: Date
    var lastSent: Date?
    /// What the server was last told, so a stop made offline is sent later.
    var serverIsSharing = true
    var isDeleting = false
}

nonisolated struct WeightStudyClient: Sendable {
    enum Failure: Error, Equatable { case server(Int), badAnswer }

    struct Status: Decodable { let open: Bool; let people: Int }
    struct Join: Encodable {
        let consentVersion: Int, isAdult: Bool, agreed: Bool, includesPast: Bool
        let ageRange: String, sex: String, heightCm: Int, activity: String
    }
    private struct Joined: Decodable { let token: String }
    private struct Days: Encodable { let days: [WeightStudyDay] }
    private struct Sharing: Encodable { let sharing: Bool }

    var transport: @Sendable (URLRequest) async throws -> (Data, URLResponse) = { try await URLSession.shared.data(for: $0) }
    private static let baseURL = URL(string: "https://fud-ai.app/api/study/v1/")!

    func status() async throws -> Status { try decode(await send("GET", "status")) }
    func join(_ input: Join) async throws -> String {
        let joined: Joined = try decode(await send("POST", "participants", body: JSONEncoder().encode(input)))
        return joined.token
    }
    func put(_ days: [WeightStudyDay], token: String) async throws {
        _ = try await send("PUT", "days", token: token, body: JSONEncoder().encode(Days(days: days)))
    }
    func setSharing(_ sharing: Bool, token: String) async throws {
        _ = try await send("PATCH", "participants/me", token: token, body: JSONEncoder().encode(Sharing(sharing: sharing)))
    }
    func delete(token: String) async throws { _ = try await send("DELETE", "participants/me", token: token) }

    private func decode<T: Decodable>(_ data: Data) throws -> T {
        do { return try JSONDecoder().decode(T.self, from: data) } catch { throw Failure.badAnswer }
    }

    private func send(_ method: String, _ path: String, token: String? = nil, body: Data? = nil) async throws -> Data {
        var request = URLRequest(url: Self.baseURL.appending(path: path), timeoutInterval: 20)
        request.httpMethod = method
        request.httpBody = body
        if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        let (data, response) = try await transport(request)
        guard let status = (response as? HTTPURLResponse)?.statusCode else { throw Failure.badAnswer }
        guard (200..<300).contains(status) else { throw Failure.server(status) }
        return data
    }
}

/// Joins, sends about once a week, stops and deletes.
@MainActor @Observable
final class WeightStudyStore {
    struct Logs {
        var foods: [FoodEntry] = [], weights: [WeightEntry] = [], water: [WaterEntry] = []
        var workouts: [StrengthWorkoutSession] = []

        var firstDate: Date? {
            [foods.map(\.timestamp).min(), weights.map(\.date).min(), water.map(\.date).min(), workouts.map(\.diaryDate).min()]
                .compactMap(\.self).min()
        }
    }

    static let shared = WeightStudyStore()
    static let sharingKey = "weightStudy.sharing"
    static let introSeenKey = "weightStudy.introSeen"
    private static let participationKey = "weightStudy.participation"

    private(set) var people: Int?
    private(set) var isSharing: Bool
    private(set) var participation: WeightStudyParticipation?
    private(set) var isBusy = false
    /// The study takes people now. A preview always does, and sends nothing.
    private(set) var isTakingPeople: Bool
    /// The app's logs. Set once the stores exist.
    @ObservationIgnored var logs: () -> Logs = { Logs() }

    private let isPreview: Bool
    private let client: WeightStudyClient
    private let defaults: UserDefaults
    private let save: (WeightStudyParticipation?) -> Void

    init(
        isPreview: Bool = !WeightStudy.isOpen, client: WeightStudyClient = WeightStudyClient(), defaults: UserDefaults = .standard,
        load: () -> WeightStudyParticipation? = WeightStudyStore.loadFromKeychain,
        save: @escaping (WeightStudyParticipation?) -> Void = WeightStudyStore.saveToKeychain
    ) {
        self.isPreview = isPreview
        self.client = client
        self.defaults = defaults
        self.save = save
        let saved = load()
        participation = saved
        isTakingPeople = isPreview
        // The switch isn't in the Keychain: after the app is installed again, sharing waits to be turned on.
        isSharing = saved.map { !$0.isDeleting } == true && defaults.bool(forKey: Self.sharingKey)
    }

    nonisolated static func loadFromKeychain() -> WeightStudyParticipation? {
        KeychainHelper.load(key: participationKey).flatMap { try? JSONDecoder().decode(WeightStudyParticipation.self, from: Data($0.utf8)) }
    }

    nonisolated static func saveToKeychain(_ value: WeightStudyParticipation?) {
        if let value, let data = try? JSONEncoder().encode(value) {
            KeychainHelper.save(key: participationKey, value: String(decoding: data, as: UTF8.self))
        } else {
            KeychainHelper.delete(key: participationKey)
        }
    }

    var hasShared: Bool { participation.map { !$0.isDeleting } == true }

    func refreshPeople() async {
        guard let status = try? await client.status() else { return }
        people = status.people
        isTakingPeople = isPreview || status.open
    }

    /// Joins, or turns sharing on again. False when it couldn't connect.
    func start(includesPast: Bool, profile: UserProfile, now: Date = .now) async -> Bool {
        guard !isBusy, let ageRange = WeightStudy.ageRange(profile.age), WeightStudy.canTakePart(profile) else { return false }
        isBusy = true
        defer { isBusy = false }
        let today = Calendar.current.startOfDay(for: now)
        if var current = participation {
            if current.isDeleting {
                guard await finishDeleting(current) else { return false }
            } else {
                if !isPreview {
                    do { try await client.setSharing(true, token: current.token) } catch { return false }
                }
                // The days it was off stay on the phone.
                current.sendsFrom = today
                current.serverIsSharing = true
                update(current, sharing: true)
                return true
            }
        }
        var token = "preview"
        if !isPreview {
            let input = WeightStudyClient.Join(
                consentVersion: WeightStudy.consentVersion, isAdult: true, agreed: true, includesPast: includesPast,
                ageRange: ageRange, sex: profile.gender.rawValue, heightCm: Int(profile.heightCm.rounded()),
                activity: profile.activityLevel.rawValue
            )
            guard let joined = try? await client.join(input) else { return false }
            token = joined
        }
        let first = includesPast ? min(logs().firstDate ?? today, today) : today
        let start = Calendar.current.startOfDay(for: first)
        update(WeightStudyParticipation(token: token, start: start, sendsFrom: start), sharing: true)
        people = people.map { $0 + 1 }
        await sendIfDue(now: now)
        return true
    }

    /// Stops sending at once. What was shared stays in the study.
    func stop() async {
        update(participation, sharing: false)
        await tellServerItStopped()
    }

    /// Removes everything this person shared. Without a connection it is tried again on the next launch.
    @discardableResult
    func deleteShared() async -> Bool {
        guard var current = participation else { return true }
        current.isDeleting = true
        update(current, sharing: false)
        return await finishDeleting(current)
    }

    /// Runs when the app opens.
    func sync(now: Date = .now) async {
        guard let current = participation else { return }
        if current.isDeleting {
            _ = await finishDeleting(current)
        } else if isSharing {
            await sendIfDue(now: now)
        } else {
            await tellServerItStopped()
        }
    }

    private func tellServerItStopped() async {
        guard var current = participation, current.serverIsSharing, !current.isDeleting else { return }
        if !isPreview {
            do { try await client.setSharing(false, token: current.token) } catch { return }
        }
        current.serverIsSharing = false
        guard participation?.token == current.token, !isSharing else { return }
        update(current, sharing: false)
    }

    private func finishDeleting(_ current: WeightStudyParticipation) async -> Bool {
        if !isPreview {
            do { try await client.delete(token: current.token) } catch { return false }
        }
        update(nil, sharing: false)
        return true
    }

    private func sendIfDue(now: Date) async {
        guard !isPreview, isSharing, var current = participation else { return }
        if let lastSent = current.lastSent, now.timeIntervalSince(lastSent) < WeightStudy.sendInterval, now >= lastSent { return }
        let calendar = Calendar.current
        // Today isn't over yet.
        guard let yesterday = calendar.date(byAdding: .day, value: -1, to: calendar.startOfDay(for: now)) else { return }
        let again = current.lastSent.flatMap { calendar.date(byAdding: .day, value: -WeightStudy.resentDays, to: $0) }
        let since = defaults.object(forKey: WeightStudy.marksSourcesSinceKey) as? Double
        let usedHealth = defaults.bool(forKey: "healthKitEnabled") || defaults.object(forKey: "healthKitAuthVersion") != nil
        let logs = logs()
        let days = WeightStudy.days(
            from: max(again ?? current.sendsFrom, current.sendsFrom), through: yesterday, start: current.start,
            foods: logs.foods,
            weights: logs.weights.filter {
                WeightStudy.canShare($0, marksSourcesSince: since.map(Date.init(timeIntervalSince1970:)), usedHealth: usedHealth)
            },
            water: logs.water, workouts: logs.workouts
        )
        do {
            for first in stride(from: 0, to: days.count, by: WeightStudy.daysPerRequest) {
                // Turned off or deleted while sending.
                guard isSharing, participation?.token == current.token else { return }
                try await client.put(Array(days[first..<min(first + WeightStudy.daysPerRequest, days.count)]), token: current.token)
            }
        } catch WeightStudyClient.Failure.server(401) {
            update(nil, sharing: false)
            return
        } catch {
            return
        }
        guard isSharing, participation?.token == current.token else { return }
        current.lastSent = now
        update(current, sharing: true)
    }

    private func update(_ value: WeightStudyParticipation?, sharing: Bool) {
        if participation != value {
            participation = value
            save(value)
        }
        isSharing = sharing
        defaults.set(sharing, forKey: Self.sharingKey)
    }
}
