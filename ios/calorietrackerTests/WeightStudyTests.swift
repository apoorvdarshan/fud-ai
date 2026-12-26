import Foundation
import Testing
@testable import calorietracker

@MainActor
struct WeightStudyTests {
    private let calendar = Calendar.current
    private func day(_ offset: Int, hour: Int = 8) -> Date {
        let start = calendar.date(from: DateComponents(year: 2026, month: 12, day: 1))!
        return calendar.date(bySettingHour: hour, minute: 30, second: 0, of: calendar.date(byAdding: .day, value: offset, to: start)!)!
    }

    private func food(_ calories: Int, on date: Date, source: FoodSource = .manual, sodium: Double? = nil) -> FoodEntry {
        FoodEntry(name: "Secret pizza", calories: calories, protein: 10, carbs: 20, fat: 5, timestamp: date, source: source, sodium: sodium)
    }

    private var profile: UserProfile {
        var profile = UserProfile.default
        profile.gender = .male
        profile.birthday = calendar.date(byAdding: .year, value: -30, to: .now)!
        return profile
    }

    @Test func itIsClosedUntilEthicsApproval() {
        #expect(!WeightStudy.isOpen)
    }

    @Test func daysAreNumberedAndMissingValuesStayMissing() throws {
        let days = WeightStudy.days(
            from: day(0), through: day(3), start: day(0),
            foods: [food(500, on: day(0), source: .snapFood), food(700, on: day(0, hour: 20), sodium: 300)],
            weights: [WeightEntry(date: day(2, hour: 21), weightKg: 81), WeightEntry(date: day(2), weightKg: 80.123)],
            water: [WaterEntry(date: day(0), milliliters: 250)], workouts: []
        )
        #expect(days.map(\.day) == [0, 2])
        #expect(days[0] == WeightStudyDay(
            day: 0, calories: 1200, proteinG: 20, carbsG: 40, fatG: 10, sodiumMg: 300, waterMl: 250, foodLogs: 2, estimatedLogs: 1
        ))
        #expect(days[1] == WeightStudyDay(day: 2, weightKg: 80.12, weighMinute: 510))
        let sent = String(decoding: try JSONEncoder().encode(days), as: UTF8.self)
        #expect(!sent.contains("pizza") && !sent.contains("2026") && !sent.contains("null"))
    }

    @Test func weightsFromAppleHealthStayOut() {
        let old = WeightEntry(date: day(0), weightKg: 80), new = WeightEntry(date: day(5), weightKg: 80)
        let health = WeightEntry(date: day(5), weightKg: 80, source: WeightEntry.healthSource)
        let scale = WeightEntry(date: day(0), weightKg: 80, source: WeightEntry.bluetoothScaleSource)
        func shared(_ usedHealth: Bool) -> [Bool] {
            [old, new, health, scale].map { WeightStudy.canShare($0, marksSourcesSince: day(3), usedHealth: usedHealth) }
        }
        #expect(shared(true) == [false, true, false, true])
        #expect(shared(false) == [true, true, false, true])
    }

    @Test func aDayWithWaterFromAnotherAppSharesNoWater() {
        let days = WeightStudy.days(
            from: day(0), through: day(1), start: day(0),
            foods: [food(500, on: day(0)), food(500, on: day(1))], weights: [],
            water: [
                WaterEntry(date: day(0), milliliters: 250), WaterEntry(date: day(0), milliliters: 300, source: "Waterllama"),
                WaterEntry(date: day(1), milliliters: 400),
            ], workouts: []
        )
        #expect(days.map(\.waterMl) == [nil, 400])
    }

    @Test func onlyAdultsAreAsked() {
        #expect(WeightStudy.ageRange(17) == nil)
        #expect(WeightStudy.ageRange(18) == "18-24")
        #expect(WeightStudy.ageRange(65) == "65+")
    }

    /// Answers like the server, or fails like a phone without a connection.
    private final class Server: @unchecked Sendable {
        var calls: [String] = []
        var sentDays: [Int] = []
        var isOffline = false

        func answer(_ request: URLRequest) throws -> (Data, URLResponse) {
            if isOffline { throw URLError(.notConnectedToInternet) }
            calls.append("\(request.httpMethod!) \(request.url!.path(percentEncoded: false).replacingOccurrences(of: "/api/study/v1/", with: ""))")
            if request.httpMethod == "PUT", let body = request.httpBody {
                struct Days: Decodable { let days: [WeightStudyDay] }
                sentDays += try JSONDecoder().decode(Days.self, from: body).days.map(\.day)
            }
            let json = #"{"token":"abc","open":true,"people":3}"#
            return (Data(json.utf8), HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!)
        }
    }

    private func store(_ server: Server, isPreview: Bool = false) -> WeightStudyStore {
        let name = "WeightStudyTests.\(UUID().uuidString)"
        let store = WeightStudyStore(
            isPreview: isPreview, client: WeightStudyClient { try server.answer($0) },
            defaults: UserDefaults(suiteName: name)!, load: { nil }, save: { _ in }
        )
        let foods = (0..<10).map { food(2000, on: day($0)) }
        store.logs = { .init(foods: foods) }
        return store
    }

    @Test func pastLogsGoOnceThenWeeklyAndTodayWaits() async {
        let server = Server(), store = store(server)
        #expect(await store.start(includesPast: true, profile: profile, now: day(9, hour: 12)))
        #expect(server.sentDays == Array(0...8))
        await store.sync(now: day(12))
        #expect(server.calls == ["POST participants", "PUT days"])
        await store.sync(now: day(17))
        #expect(server.calls.last == "PUT days" && server.sentDays.last == 9)
    }

    @Test func onlyFromTodayLeavesThePastOut() async {
        let server = Server(), store = store(server)
        #expect(await store.start(includesPast: false, profile: profile, now: day(5, hour: 12)))
        #expect(server.sentDays.isEmpty)
        await store.sync(now: day(13))
        #expect(server.sentDays == Array(0...4))
    }

    @Test func turningItOffStopsSendingAndTellsTheServerLater() async {
        let server = Server(), store = store(server)
        #expect(await store.start(includesPast: true, profile: profile, now: day(3)))
        server.isOffline = true
        await store.stop()
        #expect(!store.isSharing && store.hasShared)
        server.isOffline = false
        server.sentDays = []
        await store.sync(now: day(20))
        #expect(server.calls.last == "PATCH participants/me" && server.sentDays.isEmpty)
        // On again: the days in between stay on the phone.
        #expect(await store.start(includesPast: false, profile: profile, now: day(8)))
        await store.sync(now: day(21))
        #expect(server.sentDays == [8, 9])
    }

    @Test func aDeletionWithoutAConnectionIsTriedAgain() async {
        let server = Server(), store = store(server)
        #expect(await store.start(includesPast: true, profile: profile, now: day(3)))
        server.isOffline = true
        #expect(await store.deleteShared() == false)
        #expect(!store.isSharing && !store.hasShared)
        server.isOffline = false
        await store.sync(now: day(4))
        #expect(server.calls.last == "DELETE participants/me" && store.participation == nil)
    }

    @Test func aPreviewSendsNothing() async {
        let server = Server(), store = store(server, isPreview: true)
        #expect(await store.start(includesPast: true, profile: profile, now: day(9)))
        await store.sync(now: day(20))
        await store.stop()
        await store.deleteShared()
        #expect(server.calls.isEmpty)
    }
}
