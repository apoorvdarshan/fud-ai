import Foundation
import Testing
@testable import calorietracker

/// The 100 points a day, the board of them, and when totals are sent. The server here answers on the device.
@MainActor
@Suite("Weekly Challenge points")
struct WeeklyChallengePointsTests {
    private let calendar = Calendar.current
    /// Wednesday noon and the Mondays around it, on this device's clock, which the store uses.
    private let wednesday = Calendar.current.date(from: DateComponents(year: 2026, month: 8, day: 26, hour: 12))!
    private let goals = WeeklyChallengeGoals(calories: 2_000, protein: 100, waterMilliliters: 2_000)

    private func day(_ number: Int, hour: Int = 12) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 8, day: number, hour: hour))!
    }

    // MARK: - Points

    @Test func daysAreWorthWhatTheSharedExamplesSay() throws {
        let days = try SharedExample.load("challenge").days.list
        #expect(!days.isEmpty)
        for example in days {
            let name = example.name.string ?? ""
            let day = WeeklyChallengeDay(
                date: wednesday, foodsLogged: try #require(example.foodsLogged.int),
                calories: try #require(example.calories.int), protein: try #require(example.protein.double),
                workedOut: try #require(example.workout.bool), waterMilliliters: try #require(example.waterMl.int)
            )
            let points = day.points(goals: .init(
                calories: try #require(example.calorieGoal.int), protein: try #require(example.proteinGoal.int),
                waterMilliliters: try #require(example.waterGoalMl.int)
            ))
            #expect(points.consistency == example.points.consistency.int, "\(name)")
            #expect(points.nutrition == example.points.nutrition.int, "\(name)")
            #expect(points.activity == example.points.activity.int, "\(name)")
            #expect(points.hydration == example.points.hydration.int, "\(name)")
            #expect(points.total == example.total.int, "\(name)")
        }
    }

    @Test func aWeekAddsUpMondayToTodayAndWorkoutsFromHealthOnlyWhenPassedIn() {
        func week(health: [Date]) -> WeeklyChallengeWeekSummary {
            WeeklyChallengeAggregator.week(
                .containing(wednesday), now: wednesday,
                foods: [
                    .init(date: day(24, hour: 0), calories: 2_000, protein: 100),
                    .init(date: day(26, hour: 23), calories: 1_000, protein: 50),
                    .init(date: day(23, hour: 23), calories: 2_000, protein: 100), // Sunday before
                    .init(date: day(27, hour: 0), calories: 2_000, protein: 100), // planned for tomorrow
                ],
                water: [.init(date: day(24), milliliters: 2_000), .init(date: day(25), milliliters: 1_000)],
                activities: [.init(date: day(24), calories: 300), .init(date: day(25), calories: nil)],
                healthWorkouts: health, goals: goals
            )
        }
        let without = week(health: [])
        #expect(without.days.count == 7)
        #expect(without.days.map { $0.points(goals: goals).total } == [100, 8, 28, 0, 0, 0, 0])
        #expect(without.points == WeeklyChallengePoints(activity: 25, nutrition: 48, consistency: 40, hydration: 23))
        #expect(without.score.activityKcal == 300)

        // A day with both kinds of workout counts once, and Health adds no calories.
        let with = week(health: [day(24), day(25), day(25), day(28), day(23)])
        #expect(with.score.activityDays == 2)
        #expect(with.points.activity == 50)
        #expect(with.score.activityKcal == 300)
    }

    /// What the server checks before it takes a score.
    @Test func everyWeekFitsTheServersLimits() {
        var generator = SystemRandomNumberGenerator()
        for _ in 0..<200 {
            let days = (24...30).filter { _ in Bool.random(using: &generator) }
            let summary = WeeklyChallengeAggregator.week(
                .containing(day(30)), now: day(30),
                foods: days.map { .init(date: day($0), calories: .random(in: 0...4_000), protein: .random(in: 0...250)) },
                water: (24...30).map { .init(date: day($0), milliliters: .random(in: 0...3_000)) },
                activities: days.map { .init(date: day($0), calories: .random(in: 0...3_000)) },
                goals: goals
            )
            let score = summary.score, points = summary.points
            #expect(points.activity == 25 * score.activityDays)
            #expect(points.consistency == 20 * score.consistencyDays)
            #expect((0...40 * score.consistencyDays).contains(points.nutrition))
            #expect((15 * score.hydrationDays...105).contains(points.hydration))
            #expect(score.overallPoints == score.activityDays + score.nutritionDays + score.consistencyDays + score.hydrationDays)
        }
    }

    @Test func weeksRunMondayToSunday() {
        let week = WeeklyChallengeWeek.containing(wednesday)
        #expect(week.key == "2026-08-24")
        #expect(WeeklyChallengeWeek.containing(day(24, hour: 0)).key == "2026-08-24")
        #expect(WeeklyChallengeWeek.containing(day(30, hour: 23)).key == "2026-08-24")
        #expect(WeeklyChallengeWeek.containing(day(31, hour: 0)).key == "2026-08-31")
        #expect(week.previous().key == "2026-08-17")
        #expect(week.daysLeft(after: wednesday) == 4)
        #expect(week.daysLeft(after: day(30, hour: 23)) == 0)

        // The server only reads Gregorian dates.
        var buddhist = Calendar(identifier: .buddhist)
        buddhist.timeZone = calendar.timeZone
        #expect(WeeklyChallengeWeek.containing(wednesday, calendar: buddhist).key == "2026-08-24")
    }

    // MARK: - The board

    @Test func boardRowsDecodeWithAndWithoutPoints() throws {
        let old = #"{"rank":4,"participantId":"a","displayName":"Anna","socialPlatform":null,"socialHandle":null,"score":5,"overallPoints":5,"activityDays":1,"nutritionDays":1,"consistencyDays":2,"hydrationDays":1,"activityKcal":0,"updatedAt":null,"isViewer":false}"#
        let new = old.dropLast() + #","points":{"activity":25,"nutrition":60,"consistency":40,"hydration":20},"totalPoints":145,"previousRank":6}"#
        let row = try JSONDecoder().decode(WeeklyChallengeParticipant.self, from: Data(new.utf8))
        #expect(row.points(in: .overall) == 145)
        #expect(row.points(in: .nutrition) == 60)
        #expect(row.placesGained == 2)
        let oldRow = try JSONDecoder().decode(WeeklyChallengeParticipant.self, from: Data(old.utf8))
        #expect(oldRow.points(in: .overall) == 0, "Day counts are not points.")
        #expect(oldRow.placesGained == nil)

        let board = #"{"weekStart":"2026-08-24","category":"overall","updatedAt":"","rankings":[\#(new)],"viewer":null,"offset":0,"totalCount":26,"period":"weekly","scoring":"points","ahead":\#(new),"behind":null}"#
        let response = try JSONDecoder().decode(WeeklyChallengeLeaderboardResponse.self, from: Data(board.utf8))
        #expect(response.scoring == "points")
        #expect(response.ahead == row)
        #expect(response.behind == nil)
    }

    @Test func theNextPlaceSkipsBlockedPeople() {
        func row(_ rank: Int, viewer: Bool = false) -> WeeklyChallengeParticipant {
            WeeklyChallengeParticipant(
                rank: rank, participantId: "p\(rank)", displayName: "Person \(rank)", socialPlatform: nil, socialHandle: nil,
                score: 0, overallPoints: 0, activityDays: 0, nutritionDays: 0, consistencyDays: 0, hydrationDays: 0,
                activityKcal: 0, updatedAt: nil, isViewer: viewer
            )
        }
        let board = WeeklyChallengeLeaderboardResponse(
            weekStart: "2026-08-24", category: .overall, updatedAt: "", rankings: (1...5).map { row($0, viewer: $0 == 4) },
            viewer: row(4, viewer: true), ahead: row(3), behind: row(5)
        )
        #expect(board.neighbour(above: true, blocked: [])?.rank == 3)
        #expect(board.neighbour(above: true, blocked: ["p3"])?.rank == 2)
        #expect(board.neighbour(above: false, blocked: [])?.rank == 5)
        #expect(board.neighbour(above: false, blocked: ["p5"]) == nil)
    }

    // MARK: - Sending

    /// A store with its own settings and secrets, and a server that remembers what it was asked.
    @MainActor private final class Device {
        let defaults: UserDefaults
        private let suite = "challenge-tests-\(UUID().uuidString)"
        var secrets: [String: String] = [:]
        var requests: [URLRequest] = []
        var status = 200
        var isOffline = false
        var scoring = #""scoring":"points","#
        var now: Date

        init(joined: Bool, now: Date) {
            defaults = UserDefaults(suiteName: suite)!
            self.now = now
            if joined {
                defaults.set("me", forKey: WeeklyChallengeStore.participantIDKey)
                secrets[WeeklyChallengeStore.tokenKey] = "secret"
            }
        }

        deinit { UserDefaults.standard.removePersistentDomain(forName: suite) }

        func store() -> WeeklyChallengeStore {
            WeeklyChallengeStore(
                defaults: defaults,
                api: WeeklyChallengeAPIClient(transport: { try self.answer($0) }),
                vault: WeeklyChallengeVault(
                    load: { self.secrets[$0] }, save: { self.secrets[$0] = $1 }, delete: { self.secrets[$0] = nil }
                ),
                now: { self.now }
            )
        }

        private func answer(_ request: URLRequest) throws -> (Data, URLResponse) {
            requests.append(request)
            if isOffline { throw URLError(.notConnectedToInternet) }
            let url = request.url!
            let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
            func value(_ name: String) -> String { query.first { $0.name == name }?.value ?? "" }
            let json: String
            if status != 200 {
                json = #"{"error":{"code":"unauthorized","message":"No"}}"#
            } else if url.lastPathComponent == "weekly-score" {
                json = #"{"score":\#(String(decoding: request.httpBody!, as: UTF8.self))}"#
            } else {
                json = #"{"weekStart":"\#(value("weekStart"))","category":"\#(value("category"))",\#(scoring)"updatedAt":"","rankings":[],"viewer":null,"offset":0,"totalCount":0,"period":"weekly"}"#
            }
            return (Data(json.utf8), HTTPURLResponse(url: url, statusCode: status, httpVersion: nil, headerFields: nil)!)
        }

        /// The weeks and total points sent so far.
        var sent: [String] {
            requests.filter { $0.httpMethod == "PUT" }.map {
                let score = try! JSONDecoder().decode(WeeklyChallengeScore.self, from: $0.httpBody!)
                return "\(score.weekStart) \(score.points?.total ?? -1)"
            }
        }
    }

    private func score(_ week: String, days: Int) -> WeeklyChallengeScore {
        WeeklyChallengeScore(
            weekStart: week, activityDays: 0, nutritionDays: 0, consistencyDays: days, hydrationDays: 0,
            activityKcal: 0, points: .init(consistency: 20 * days)
        )
    }

    @Test func totalsAreSentQuietlyOnlyWhenTheyChangeAndNotTooOften() async {
        let device = Device(joined: true, now: wednesday)
        let store = device.store()
        let last = score("2026-08-17", days: 0)
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 0), lastWeek: last)
        #expect(device.requests.isEmpty, "There is nothing to put on the board yet.")

        await store.syncQuietly(thisWeek: score("2026-08-24", days: 1), lastWeek: last)
        #expect(device.sent == ["2026-08-24 20"])
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 2), lastWeek: last)
        #expect(device.sent.count == 1, "Too soon after the last one.")

        device.now += WeeklyChallengeStore.quietSyncInterval + 1
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 1), lastWeek: last)
        #expect(device.sent.count == 1, "The server has these already.")
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 2), lastWeek: last)
        #expect(device.sent == ["2026-08-24 20", "2026-08-24 40"])

        // A new launch remembers, and a day whose food was deleted is taken back.
        device.now += WeeklyChallengeStore.quietSyncInterval + 1
        let relaunched = device.store()
        await relaunched.syncQuietly(thisWeek: score("2026-08-24", days: 2), lastWeek: last)
        #expect(device.sent.count == 2)
        await relaunched.syncQuietly(thisWeek: score("2026-08-24", days: 0), lastWeek: last)
        #expect(device.sent.last == "2026-08-24 0")
    }

    @Test func lastWeeksFinalTotalsAreSentOnce() async {
        let device = Device(joined: true, now: wednesday)
        let store = device.store()
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 3), lastWeek: score("2026-08-17", days: 0))
        // Sunday's food was logged with the app offline, then the week turned over.
        device.now = day(31, hour: 8)
        await store.syncQuietly(thisWeek: score("2026-08-31", days: 0), lastWeek: score("2026-08-24", days: 7))
        #expect(device.sent == ["2026-08-24 60", "2026-08-24 140"])
        // A goal changed on Tuesday must not move last week's places.
        device.now = day(31, hour: 20)
        await store.syncQuietly(thisWeek: score("2026-08-31", days: 1), lastWeek: score("2026-08-24", days: 5))
        await store.refresh(category: .overall, score: score("2026-08-31", days: 1), lastWeek: score("2026-08-24", days: 5))
        #expect(device.sent == ["2026-08-24 60", "2026-08-24 140", "2026-08-31 20", "2026-08-31 20"])
    }

    @Test func aFailedSendSaysNothingAndIsTriedAgain() async {
        let device = Device(joined: true, now: wednesday)
        let store = device.store()
        device.isOffline = true
        let last = score("2026-08-17", days: 7)
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 1), lastWeek: last)
        #expect(store.errorMessage == nil)
        #expect(!store.isOffline)
        device.isOffline = false
        device.requests = []
        device.now += WeeklyChallengeStore.quietSyncInterval + 1
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 1), lastWeek: last)
        #expect(device.sent == ["2026-08-17 140", "2026-08-24 20"])
    }

    @Test func nothingIsSentForPeopleWhoHaventJoinedOrAreLeaving() async {
        let stranger = Device(joined: false, now: wednesday)
        let leaving = Device(joined: true, now: wednesday)
        leaving.secrets[WeeklyChallengeStore.pendingDeletionKey] = "1"
        for device in [stranger, leaving] {
            let store = device.store()
            #expect(!store.isJoined)
            await store.syncQuietly(thisWeek: score("2026-08-24", days: 3), lastWeek: score("2026-08-17", days: 3))
            await store.refresh(category: .overall, score: score("2026-08-24", days: 3), lastWeek: score("2026-08-17", days: 3))
            #expect(device.requests.isEmpty)
        }
    }

    @Test func aSignInTheServerForgotIsDroppedQuietly() async {
        let device = Device(joined: true, now: wednesday)
        let store = device.store()
        store.countsHealthWorkouts = true
        device.status = 401
        await store.syncQuietly(thisWeek: score("2026-08-24", days: 1), lastWeek: score("2026-08-17", days: 0))
        #expect(!store.isJoined)
        #expect(!store.countsHealthWorkouts)
        #expect(store.errorMessage == nil)
    }

    @Test func boardsOfDayCountsAreNeverShownAsPoints() async throws {
        let device = Device(joined: true, now: wednesday)
        var old = WeeklyChallengeLeaderboardCache()
        old.insert(.init(weekStart: "2026-08-24", category: .overall, updatedAt: "", rankings: [], viewer: nil), savedAt: wednesday)
        device.defaults.set(try JSONEncoder().encode(old), forKey: "weeklyChallenge.cachedLeaderboard.v1")
        let store = device.store()
        #expect(store.leaderboardFor(category: .overall, weekStart: "2026-08-24") == nil)
        #expect(device.defaults.object(forKey: "weeklyChallenge.cachedLeaderboard.v1") == nil)

        device.scoring = ""
        await store.refresh(category: .overall, score: score("2026-08-24", days: 1))
        #expect(store.leaderboardFor(category: .overall, weekStart: "2026-08-24") == nil)
        device.scoring = #""scoring":"points","#
        await store.refresh(category: .nutrition, score: score("2026-08-24", days: 1))
        #expect(store.leaderboardFor(category: .overall, weekStart: "2026-08-24") != nil)
        #expect(store.leaderboardFor(category: .nutrition, weekStart: "2026-08-24") != nil)
        let board = try #require(device.requests.last?.url)
        #expect(board.query()?.contains("scoring=points") == true)
    }

    @Test func countingHealthWorkoutsIsOffUntilTurnedOnAndStaysOnThisDevice() {
        let device = Device(joined: true, now: wednesday)
        let store = device.store()
        #expect(!store.countsHealthWorkouts)
        store.countsHealthWorkouts = true
        #expect(device.store().countsHealthWorkouts)
        store.countsHealthWorkouts = false
        #expect(!device.store().countsHealthWorkouts)
    }
}
