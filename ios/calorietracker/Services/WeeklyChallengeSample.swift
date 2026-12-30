import Foundation

extension WeeklyChallengeStore {
    /// The app's store. A Debug simulator run can ask for sample people instead (`WeeklyChallengeSample`).
    static func app() -> WeeklyChallengeStore {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = WeeklyChallengeSample.current { return sample.store() }
        #endif
        return WeeklyChallengeStore()
    }
}

#if DEBUG && targetEnvironment(simulator)
/// Sample people for pictures and layout checks of the Challenge page, answered on the device:
/// nothing is ever sent to the real server. Debug simulator builds only, on top of ScreenshotMode:
///
///     --ui-testing --ui-testing-reset --ui-testing-onboarded --screenshot-demo
///     -screenshotScene weeklyChallenge --ui-testing-challenge-samples -challengeSample <name>
///
/// All names are made up.
enum WeeklyChallengeSample: String {
    /// 1st, 4th and 23rd of 26, and joined with nothing logged this week.
    case first, fourth, page2, unranked
    case notJoined, mondayEmpty, offline, deleting

    static let current: WeeklyChallengeSample? = {
        guard ScreenshotMode.isEnabled, CommandLine.arguments.contains("--ui-testing-challenge-samples") else { return nil }
        return UserDefaults.standard.string(forKey: "challengeSample").flatMap(WeeklyChallengeSample.init(rawValue:)) ?? .fourth
    }()

    private static let viewerID = "sample-viewer"

    private var now: Date {
        guard self == .mondayEmpty else { return .now }
        return WeeklyChallengeWeek.containing(.now).start.addingTimeInterval(8 * 3600)
    }

    // MARK: - The store and its server

    @MainActor func store() -> WeeklyChallengeStore {
        let defaults = UserDefaults.standard
        var secrets: [String: String] = [:]
        if self != .notJoined {
            defaults.set(Self.viewerID, forKey: WeeklyChallengeStore.participantIDKey)
            secrets[WeeklyChallengeStore.tokenKey] = "sample"
        }
        if self == .deleting { secrets[WeeklyChallengeStore.pendingDeletionKey] = "1" }
        let server = Server(sample: self)
        if self == .offline {
            // What was on screen before the connection went away.
            var cache = WeeklyChallengeLeaderboardCache()
            let week = WeeklyChallengeWeek.containing(now)
            for category in WeeklyChallengeCategory.allCases {
                cache.insert(server.board(category: category, weekStart: week.key, offset: 0), savedAt: now.addingTimeInterval(-1_800))
            }
            defaults.set(try? JSONEncoder().encode(cache), forKey: WeeklyChallengeStore.cachedLeaderboardKey)
        }
        return WeeklyChallengeStore(
            defaults: defaults,
            api: WeeklyChallengeAPIClient(transport: { try server.answer($0) }),
            vault: WeeklyChallengeVault(
                load: { secrets[$0] }, save: { secrets[$0] = $1 }, delete: { secrets[$0] = nil }
            ),
            now: { now }
        )
    }

    @MainActor private final class Server {
        let sample: WeeklyChallengeSample
        /// What the page sent, by week.
        private var sent: [String: WeeklyChallengePoints] = [:]
        private let thisWeek: String

        init(sample: WeeklyChallengeSample) {
            self.sample = sample
            thisWeek = WeeklyChallengeWeek.containing(sample.now).key
        }

        func answer(_ request: URLRequest) throws -> (Data, URLResponse) {
            if sample == .offline || sample == .deleting { throw URLError(.notConnectedToInternet) }
            let url = request.url!
            let query = Dictionary(
                uniqueKeysWithValues: (URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []).map { ($0.name, $0.value ?? "") }
            )
            let body = request.httpBody ?? Data()
            let updatedAt = ISO8601DateFormatter().string(from: sample.now)
            let json: Data
            if url.pathComponents.contains("groups") {
                let answer = try groupAnswer(url: url, weekStart: query["weekStart"] ?? thisWeek)
                return (answer, HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!)
            }
            switch url.lastPathComponent {
            case "leaderboard":
                json = try JSONEncoder().encode(board(
                    category: WeeklyChallengeCategory(rawValue: query["category"] ?? "") ?? .overall,
                    weekStart: query["weekStart"] ?? thisWeek, offset: Int(query["offset"] ?? "") ?? 0
                ))
            case "weekly-score":
                let score = try JSONDecoder().decode(WeeklyChallengeScore.self, from: body)
                sent[score.weekStart] = score.points
                json = try JSONEncoder().encode(["score": score])
            case "profile" where request.httpMethod == "DELETE":
                json = Data(#"{"deleted":true}"#.utf8)
            case "profile":
                // The button on the public side sends only its own choice.
                let input = (try? JSONDecoder().decode(WeeklyChallengeProfileInput.self, from: body)) ?? WeeklyChallengeProfileInput(
                    displayName: "Alex", socialPlatform: nil, socialHandle: nil, publicLeaderboard: true
                )
                let profile = try JSONSerialization.jsonObject(with: JSONEncoder().encode(WeeklyChallengePublicProfile(
                    participantId: WeeklyChallengeSample.viewerID, displayName: input.displayName,
                    socialPlatform: input.socialPlatform, socialHandle: input.socialHandle, createdAt: updatedAt, updatedAt: updatedAt,
                    publicLeaderboard: input.publicLeaderboard
                )))
                json = try JSONSerialization.data(withJSONObject: [
                    "participantId": WeeklyChallengeSample.viewerID, "bearerToken": "sample", "profile": profile,
                ])
            default:
                json = Data(#"{"report":{"reportId":"1","reportedParticipantId":"1","reason":"other","status":"open","createdAt":""}}"#.utf8)
            }
            return (json, HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!)
        }

        func board(category: WeeklyChallengeCategory, weekStart: String, offset: Int) -> WeeklyChallengeLeaderboardResponse {
            let isThisWeek = weekStart == thisWeek
            var points: [(person: Person, points: WeeklyChallengePoints)] = []
            // Offline shows an earlier visit, before anything was sent in this run.
            let viewer = sent[weekStart] ?? (sample == .offline ? WeeklyChallengePoints(activity: 50, nutrition: 71, consistency: 60, hydration: 31) : nil)
            if !(sample == .mondayEmpty && isThisWeek) {
                let own = viewer?.total ?? 0
                let place = sample == .first ? 1 : sample == .page2 ? 23 : isThisWeek ? 4 : 5
                points = Self.people.enumerated().map { index, person in
                    let steps = place - 1 - index
                    let total = own == 0 ? 268 - index * 9
                        : steps > 0 ? own + 18 + (steps - 1) * (place > 10 ? 6 : 21)
                        : max(own - 24 + (steps + (place == 1 ? 0 : 0)) * max(4, own / 30), 2 + (26 - index))
                    return (person, Self.points(total: total, person: index))
                }
            }
            if let viewer, viewer.total > 0 {
                points.append((Person(name: "Alex", platform: .instagram, handle: "alex.cooks", id: WeeklyChallengeSample.viewerID), viewer))
            }
            let ranked = points.filter { $0.points[category] > 0 }.sorted {
                ($0.points[category], $0.points.total, $0.points.consistency) > ($1.points[category], $1.points.total, $1.points.consistency)
            }.enumerated().map { index, row in
                let moved = [0, 1, -1, 2, 0, -3, 1][index % 7]
                return WeeklyChallengeParticipant(
                    rank: index + 1, participantId: row.person.id, displayName: row.person.name,
                    socialPlatform: row.person.platform, socialHandle: row.person.handle,
                    score: row.points[category], overallPoints: 9, activityDays: row.points.activity / 25,
                    nutritionDays: min(row.points.nutrition / 25, row.points.consistency / 20), consistencyDays: row.points.consistency / 20,
                    hydrationDays: row.points.hydration / 15, activityKcal: row.points.activity * 11, updatedAt: nil,
                    isViewer: row.person.id == WeeklyChallengeSample.viewerID, points: row.points, totalPoints: row.points.total,
                    previousRank: category != .overall ? nil
                        : row.person.id == WeeklyChallengeSample.viewerID ? index + 3 : max(1, index + 1 + moved)
                )
            }
            let mine = ranked.firstIndex(where: \.isViewer)
            return WeeklyChallengeLeaderboardResponse(
                weekStart: weekStart, category: category, updatedAt: ISO8601DateFormatter().string(from: sample.now),
                rankings: Array(ranked.dropFirst(offset).prefix(20)), viewer: mine.map { ranked[$0] },
                offset: offset, totalCount: ranked.count, period: .weekly, scoring: "points",
                ahead: mine.flatMap { $0 > 0 ? ranked[$0 - 1] : nil },
                behind: mine.flatMap { $0 + 1 < ranked.count ? ranked[$0 + 1] : nil }
            )
        }

        /// Two groups with people of the public board. Changes are answered, not kept.
        private func groupAnswer(url: URL, weekStart: String) throws -> Data {
            let people = board(category: .overall, weekStart: weekStart, offset: 0).rankings
            func group(_ id: String, _ name: String, code: String, size: Int, isOwner: Bool) -> (ChallengeGroup, [ChallengeGroupMember]) {
                let others = people.filter { !$0.isViewer }.prefix(size - 2)
                let ranked = people.filter { person in person.isViewer || others.contains { $0.id == person.id } }
                var members = ranked.enumerated().map { index, person in
                    ChallengeGroupMember(
                        participantId: person.id, displayName: person.displayName, isViewer: person.isViewer,
                        isOwner: isOwner ? person.isViewer : index == 0, rank: index + 1,
                        totalPoints: person.points(in: .overall), points: person.points ?? .init()
                    )
                }
                members.append(ChallengeGroupMember(
                    participantId: "sample-quiet", displayName: "Zoe", isViewer: false, isOwner: false, rank: nil, totalPoints: 0, points: .init()
                ))
                let place = members.first(where: \.isViewer)?.rank
                return (ChallengeGroup(
                    groupId: id, name: name, code: code, memberCount: members.count, isOwner: isOwner, joinedAt: "", viewerRank: place
                ), members)
            }
            let family = group("family", "Family", code: "KR7QMXH4PD", size: 5, isOwner: true)
            let gym = group("gym", "Morning gym crew", code: "W3NBT8YCZE", size: 9, isOwner: false)
            let shown = url.pathComponents.contains("gym") ? gym : family
            switch url.lastPathComponent {
            case "leaderboard":
                return try JSONEncoder().encode(ChallengeGroupBoard(
                    group: shown.0, weekStart: weekStart, updatedAt: ISO8601DateFormatter().string(from: sample.now), members: shown.1
                ))
            case "groups":
                return try JSONEncoder().encode(["groups": [family.0, gym.0]])
            case "preview":
                return try JSONEncoder().encode(ChallengeGroupPreview(name: "Morning gym crew", memberCount: 9, alreadyMember: false))
            case "join":
                return try JSONEncoder().encode(["group": gym.0])
            default:
                return try JSONEncoder().encode(["group": shown.0])
            }
        }

        /// Spreads a total over the habits in whole, believable amounts.
        private static func points(total: Int, person: Int) -> WeeklyChallengePoints {
            var points = WeeklyChallengePoints()
            points.consistency = min(140, max(1, Int((Double(total) / 78).rounded(.up))) * 20, total / 20 * 20)
            points.activity = min(175, points.consistency / 20 * 25, max(0, (total - points.consistency) / (3 + person % 3) / 25 * 25))
            points.hydration = person % 4 == 3 ? 0 : min(105, max(0, (total - points.consistency - points.activity) / 6))
            points.nutrition = min(points.consistency * 2, max(0, total - points.total))
            points.hydration += min(105 - points.hydration, max(0, total - points.total))
            return points
        }

        private struct Person {
            let name: String
            var platform: WeeklyChallengeSocialPlatform?
            var handle: String?
            var id = ""

            init(name: String, platform: WeeklyChallengeSocialPlatform? = nil, handle: String? = nil, id: String? = nil) {
                self.name = name
                self.platform = platform
                self.handle = handle
                self.id = id ?? "sample-\(name)"
            }
        }

        private static let people = [
            Person(name: "Mira Holt", platform: .instagram, handle: "mira.holt.sample"), Person(name: "Tobias"),
            Person(name: "Anna", platform: .x, handle: "anna_sample"), Person(name: "Kenji W."), Person(name: "Priya"),
            Person(name: "Maximiliane von Hohenberg-Sample", platform: .instagram, handle: "maximiliane.von.hohenberg.smpl"),
            Person(name: "Luca"), Person(name: "Noor"), Person(name: "Sam Rivers", platform: .x, handle: "samrivers_smpl"),
            Person(name: "Ewa"), Person(name: "Диана"), Person(name: "Théo"), Person(name: "Jonas"), Person(name: "李 明"),
            Person(name: "Carmen"), Person(name: "Oskar"), Person(name: "Leila"), Person(name: "Ben"), Person(name: "Ines"),
            Person(name: "Ravi"), Person(name: "Greta"), Person(name: "Hugo"), Person(name: "Nadia"), Person(name: "Finn"),
            Person(name: "Zoe"),
        ]
    }

    // MARK: - The diary

    /// Replaces ScreenshotMode's even days with an ordinary, uneven fortnight.
    @MainActor func seed(food: FoodStore, water: WaterStore, strength: StrengthWorkoutStore, profile: UserProfile) {
        let calendar = Calendar.current
        let goals = WeeklyChallengeGoals(profile: profile)
        let empty = self == .unranked || self == .mondayEmpty
        // Shares of the goals: calories, protein, water, and whether there was a workout.
        let days: [(Double, Double, Double, Bool)] = [
            (0.82, 0.68, 0.6, false), (0.98, 1, 1, true), (1.12, 0.8, 0.5, false), (1.03, 0.92, 1, true), (0, 0, 0.3, false),
            (0.86, 0.7, 0.8, false), (1.2, 0.6, 0.2, false), (0.99, 1, 1, true), (0.92, 0.75, 0.4, true), (0.97, 0.9, 1, false),
        ]
        var foods = food.entries.filter { calendar.startOfDay(for: $0.timestamp) < calendar.date(byAdding: .day, value: -20, to: .now)! }
        var drinks: [WaterEntry] = []
        var sessions: [StrengthWorkoutSession] = []
        for (offset, day) in days.enumerated() {
            let date = calendar.date(byAdding: .day, value: -offset, to: calendar.startOfDay(for: .now))!
            if empty, date >= WeeklyChallengeWeek.containing(.now).start { continue }
            let noon = date.addingTimeInterval(offset == 0 ? 60 : 12 * 3600)
            if day.0 > 0 {
                for meal in 0..<2 {
                    foods.append(FoodEntry(
                        name: "Sample meal", calories: Int(Double(goals.calories) * day.0 / 2), protein: Double(goals.protein) * day.1 / 2,
                        carbs: 60, fat: 20, timestamp: noon.addingTimeInterval(Double(meal) * 60), source: .textInput, mealType: .lunch
                    ))
                }
            }
            drinks.append(WaterEntry(date: noon, milliliters: Int(Double(goals.waterMilliliters) * day.2)))
            if day.3 {
                sessions.append(StrengthWorkoutSession(
                    diaryDate: date, diaryDateKey: StrengthWorkoutDate.key(for: date), startedAt: noon, completedAt: noon,
                    durationSeconds: 2_400, exercises: [], caloriesBurned: 260
                ))
            }
        }
        food.replaceAllEntries(foods)
        water.replaceEntriesFromImport(drinks)
        strength.importWorkoutBurnSessions(sessions)
        // Offers "Count workouts from Apple Health".
        UserDefaults.standard.set(true, forKey: "healthKitEnabled")
    }
}
#endif
