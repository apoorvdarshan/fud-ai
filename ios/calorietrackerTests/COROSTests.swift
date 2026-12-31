import Foundation
import HealthKit
import Testing
@testable import calorietracker

/// Settings → COROS, by shared/coros/README.md, with a fake COROS, browser and Keychain.
@MainActor
struct COROSTests {
    private static let empty = "No sport records found."

    /// Everything outside the app that the connection touches.
    @MainActor
    private final class World {
        var now = Date(timeIntervalSince1970: 1_798_700_000) // 2026-12-31 in UTC
        var disk: [String: String] = [:]
        var diskIsFull = false
        /// Answers a call for workouts, given its two dates. A nil one is a connection that fails.
        var workouts: (String, String) -> (status: Int, body: String)? = { _, _ in (200, World.message(COROSTests.empty)) }
        /// Answers in order for the token address.
        var tokens: [(status: Int, body: String)?] = []
        private(set) var requests: [URLRequest] = []

        let defaults: UserDefaults
        let store: ImportedHealthWorkoutStore
        let calendar = Calendar.shared()
        private(set) lazy var coros = makeConnection()

        init() {
            defaults = UserDefaults(suiteName: "coros-\(UUID())")!
            store = ImportedHealthWorkoutStore(defaults: defaults)
        }

        func makeConnection() -> COROSConnection {
            COROSConnection(
                store: store,
                storage: AIKeyStorage(
                    load: { self.disk[$0] },
                    save: {
                        if self.diskIsFull { return false }
                        self.disk[$0] = $1
                        return true
                    },
                    delete: { self.disk[$0] = nil; return true }
                ),
                client: COROSClient(now: { self.now }, send: { try self.answer($0) }),
                defaults: defaults, calendar: calendar
            )
        }

        private func answer(_ request: URLRequest) throws -> (Data, Int) {
            requests.append(request)
            let reply: (status: Int, body: String)?
            switch request.url!.path() {
            case "/connect/register": reply = (200, #"{"client_id":"app-1"}"#)
            case "/oauth2/token": reply = tokens.isEmpty ? nil : tokens.removeFirst()
            case "/oauth2/revoke": reply = (200, "")
            default:
                let (first, last) = Self.dates(request)
                reply = workouts(first, last)
            }
            guard let reply else { throw URLError(.notConnectedToInternet) }
            return (Data(reply.body.utf8), reply.status)
        }

        static func message(_ text: String) -> String {
            let reply: [String: Any] = ["jsonrpc": "2.0", "id": 1, "result": ["content": [["type": "text", "text": text]]]]
            return String(decoding: try! JSONSerialization.data(withJSONObject: reply), as: UTF8.self)
        }

        static func record(_ id: Int, on date: String, sport: Int = 100, start: Int? = nil, duration: String = "30:00") -> String {
            let window = start.map { "   Time Window: startTimestamp=\($0) | endTimestamp=\($0 + 1_800)\n" } ?? ""
            return "1. Outdoor Run — \(date)\n\(window)   Duration: \(duration) | Distance: 5.00 km | Calories: 300 kcal\n   LabelId: \(id) | SportType: \(sport)\n"
        }

        static func tokens(_ name: String) -> (Int, String) {
            (200, #"{"access_token":"access-\#(name)","refresh_token":"refresh-\#(name)","expires_in":2592000}"#)
        }

        static func dates(_ request: URLRequest) -> (String, String) {
            let body = SharedExample(value: try? JSONSerialization.jsonObject(with: request.httpBody ?? Data()))
            return (body.params.arguments.startDate.string ?? "", body.params.arguments.endDate.string ?? "")
        }

        func requests(to path: String) -> [URLRequest] { requests.filter { $0.url!.path() == path } }
        var calls: [URLRequest] { requests(to: "/mcp") }
        var asked: [String] { calls.map { let (first, last) = Self.dates($0); return "\(first)-\(last)" } }
        func forget() { requests = [] }

        static func form(_ request: URLRequest) -> [String: String] {
            var form = URLComponents()
            form.percentEncodedQuery = request.httpBody.map { String(decoding: $0, as: UTF8.self) }
            return Dictionary(uniqueKeysWithValues: (form.queryItems ?? []).map { ($0.name, $0.value ?? "") })
        }

        func save(expiresIn: TimeInterval = 86_400 * 30, region: COROSRegion = .eu) throws {
            let session = COROSSession(
                region: region, clientID: "app-1", accessToken: "access-0", refreshToken: "refresh-0", expiresAt: now + expiresIn
            )
            disk[COROSConnection.sessionKey] = String(decoding: try JSONEncoder().encode(session), as: UTF8.self)
        }

        func connect(to region: COROSRegion = .eu, state: String? = nil) async {
            await coros.connect(to: region) { page in
                let items = URLComponents(url: page, resolvingAgainstBaseURL: false)!.queryItems!
                let state = state ?? items.first { $0.name == "state" }!.value!
                return URL(string: "fudai://ai-sign-in/coros?code=a%2Bb&state=\(state)")!
            }
            await coros.syncing?.value
        }

        func sync() async {
            coros.syncNow()
            await coros.syncing?.value
        }

        func syncIfDue() async {
            coros.syncIfDue()
            await coros.syncing?.value
        }

        /// Lets work that runs on its own, such as revoking, reach the fake COROS.
        func requests(_ count: Int, to path: String) async throws -> [URLRequest] {
            for _ in 0..<200 where requests(to: path).count < count { try await Task.sleep(for: .milliseconds(10)) }
            return requests(to: path)
        }
    }

    private let world = World()
    private var coros: COROSConnection { world.coros }
    private var store: ImportedHealthWorkoutStore { world.store }

    private func health(
        _ activity: HKWorkoutActivityType = .running, start: Int, seconds: Int = 1_800, day: String, meters: Double? = nil, calories: Int? = nil
    ) -> ImportedHealthWorkout {
        let start = Date(timeIntervalSince1970: Double(start))
        return ImportedHealthWorkout(
            id: UUID(), activityTypeRaw: activity.rawValue, activityTitle: "Running", startedAt: start,
            endedAt: start + Double(seconds), durationSeconds: seconds, totalEnergyBurned: calories,
            sourceName: "Watch", deviceName: nil, diaryDateKey: day, distanceMeters: meters
        )
    }

    // MARK: - The shared files

    @Test func repliesReadAsTheSharedFileSays() throws {
        let replies = try SharedExample.load("coros").replies.list
        #expect(replies.count > 10)
        for example in replies {
            let name = example.name.string ?? ""
            let reply = COROSReply(text: try #require(example.text.string))
            guard case .workouts(let records, let complete, _) = reply else {
                #expect(example.outcome.string == "\(reply)", "\(name)")
                #expect(example.records.list.isEmpty)
                continue
            }
            #expect(example.outcome.string == (records.isEmpty ? "empty" : "records"), "\(name)")
            #expect(complete == example.complete.bool, "\(name)")
            #expect(records == example.records.list.map {
                COROSRecord(
                    id: $0.id.string!, sportType: $0.sportType.int!, date: $0.date.string!, durationSeconds: $0.durationSeconds.int!,
                    startTimestamp: $0.startTimestamp.int, endTimestamp: $0.endTimestamp.int,
                    distanceMeters: $0.distanceMeters.double, calories: $0.calories.int
                )
            }, "\(name)")
        }
    }

    @Test func bodiesAndRegionsReadAsTheSharedFileSays() throws {
        let shared = try SharedExample.load("coros")
        for example in shared.bodies.list {
            let body = try #require(example.body.string)
            let message = try #require(COROSMessage(Data(body.utf8)))
            #expect(message.text == example.text.string)
            #expect(message.isError == example.isError.bool)
        }
        for (region, countries) in shared.regions.fields {
            for country in countries.strings { #expect(COROSRegion.suggested(for: country).rawValue == region, "\(country)") }
        }
        #expect(COROSRegion.suggested(for: nil) == .us)
    }

    @Test func sportsMatchTheSharedFile() throws {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/coros/sports.json")
        let shared = SharedExample(value: try JSONSerialization.jsonObject(with: Data(contentsOf: url)))
        let types: [String: HKWorkoutActivityType] = [
            "other": .other, "running": .running, "hiking": .hiking, "climbing": .climbing, "cycling": .cycling,
            "swimming": .swimming, "mixedCardio": .mixedCardio, "traditionalStrengthTraining": .traditionalStrengthTraining,
            "downhillSkiing": .downhillSkiing, "snowboarding": .snowboarding, "crossCountrySkiing": .crossCountrySkiing,
            "rowing": .rowing, "paddleSports": .paddleSports, "waterSports": .waterSports, "walking": .walking,
            "jumpRope": .jumpRope, "stairClimbing": .stairClimbing, "elliptical": .elliptical, "yoga": .yoga,
            "pilates": .pilates, "boxing": .boxing, "badminton": .badminton, "tableTennis": .tableTennis, "soccer": .soccer,
            "pickleball": .pickleball, "tennis": .tennis, "skatingSports": .skatingSports,
            "highIntensityIntervalTraining": .highIntensityIntervalTraining, "swimBikeRun": .swimBikeRun,
        ]
        func activity(_ code: Int) -> HKWorkoutActivityType {
            COROSRecord(id: "1", sportType: code, date: "2026-12-12", durationSeconds: 60).activity
        }
        let sports = shared.sports.list
        #expect(sports.count > 40)
        for sport in sports {
            let type = try #require(types[sport.ios.string ?? ""], "\(sport.ios.string ?? "")")
            #expect(activity(try #require(sport.code.int)) == type, "\(sport.name.string ?? "")")
        }
        // Every code that isn't in the file is a generic workout, also between two that are.
        let known = Set(sports.compactMap(\.code.int))
        for code in 0...10_100 where !known.contains(code) { #expect(activity(code) == .other, "\(code)") }
        #expect(types[shared.unknown.ios.string ?? ""] == .other)
    }

    @Test func aRecordThatDoesNotFitTheCountOrTheFormatIsNeverComplete() {
        let run = World.record(1, on: "2026-12-12")
        func complete(_ text: String) -> Bool? {
            if case .workouts(_, let complete, _) = COROSReply(text: text) { complete } else { nil }
        }
        #expect(complete(run) == true)
        #expect(complete("Sport Records (2 records)\n" + run) == false)
        #expect(complete(run + "2. Outdoor Run — 2026-13-45\n   Duration: 30:00\n   LabelId: 2 | SportType: 100") == false)
        // A place named by the person can't pass for a field.
        let place = run.replacing("   Duration:", with: "   Location: A | Distance: 99 km | in progress\n   Duration:")
        #expect(COROSReply(text: place) == COROSReply(text: run))
        // "No … found" about anything but workouts isn't an empty diary.
        #expect(COROSReply(text: "No valid token found") == .unreadable)
        #expect(COROSReply(text: "No user found") == .unreadable)
        #expect(COROSReply(status: 200, body: Data("<html>".utf8)) == .unreadable)
        #expect(COROSReply(status: 503, body: Data()) == .failed)
    }

    // MARK: - Signing in

    @Test func connectingRegistersOpensThePageAndSwapsTheCode() async throws {
        world.tokens = [World.tokens("1")]
        var opened: URL?
        await coros.connect(to: .eu) { page in
            opened = page
            let state = URLComponents(url: page, resolvingAgainstBaseURL: false)!.queryItems!.first { $0.name == "state" }!.value!
            return URL(string: "fudai://ai-sign-in/coros?code=a%2Bb&state=\(state)")!
        }
        await coros.syncing?.value

        let register = world.requests[0]
        #expect(register.url?.absoluteString == "https://mcpeu.coros.com/connect/register")
        #expect(register.httpMethod == "POST")
        let body = try #require(JSONSerialization.jsonObject(with: register.httpBody ?? Data()) as? NSDictionary)
        #expect(body == [
            "client_name": "Fud AI", "redirect_uris": ["https://www.fud-ai.app/ai-sign-in/coros"],
            "grant_types": ["authorization_code", "refresh_token"], "response_types": ["code"],
            "scope": "openid offline_access mcp.tools", "token_endpoint_auth_method": "none",
        ])

        let link = try #require(opened)
        let page = try #require(URLComponents(url: link, resolvingAgainstBaseURL: false))
        #expect(page.string?.hasPrefix("https://mcpeu.coros.com/oauth2/authorize?") == true)
        var values = Dictionary(uniqueKeysWithValues: page.queryItems!.map { ($0.name, $0.value ?? "") })
        let challenge = values.removeValue(forKey: "code_challenge")
        #expect(values.removeValue(forKey: "state")?.count == 43)
        #expect(values == [
            "response_type": "code", "client_id": "app-1", "redirect_uri": "https://www.fud-ai.app/ai-sign-in/coros",
            "scope": "openid offline_access mcp.tools", "code_challenge_method": "S256", "resource": "https://mcpeu.coros.com/mcp",
        ])

        let token = try #require(world.requests(to: "/oauth2/token").first)
        #expect(token.url?.host() == "mcpeu.coros.com")
        var form = World.form(token)
        let verifier = form.removeValue(forKey: "code_verifier") ?? ""
        #expect(PKCE.challenge(verifier) == challenge)
        #expect(page.string?.contains(verifier) == false)
        #expect(form == [
            "grant_type": "authorization_code", "client_id": "app-1", "code": "a+b",
            "redirect_uri": "https://www.fud-ai.app/ai-sign-in/coros", "resource": "https://mcpeu.coros.com/mcp",
        ])
        #expect(coros.session?.accessToken == "access-1")
        #expect(coros.session?.region == .eu)
        #expect(coros.problem == nil)
        #expect(coros.lastSynced == world.now)
    }

    @Test func anotherStateIsRefusedAndNothingIsSaved() async {
        world.tokens = [World.tokens("1")]
        await world.connect(state: "other")
        #expect(coros.problem == .signIn)
        #expect(coros.session == nil)
        #expect(world.requests(to: "/oauth2/token").isEmpty)
        #expect(world.calls.isEmpty)
    }

    @Test func aClosedBrowserSaysNothingAndNoConnectionSaysSo() async {
        await coros.connect(to: .us) { _ throws(AISignInProblem) in throw .cancelled }
        #expect(coros.problem == nil)
        world.tokens = [nil]
        await world.connect()
        #expect(coros.problem == .offline)
        world.tokens = [World.tokens("1")]
        world.diskIsFull = true
        await world.connect()
        #expect(coros.problem == .signIn)
        #expect(coros.session == nil)
        #expect(!coros.isConnecting)
    }

    @Test func tokensStayOutOfDescriptionsAndSettings() async throws {
        world.tokens = [World.tokens("1")]
        await world.connect()
        let session = try #require(coros.session)
        #expect(!"\(session) \(String(reflecting: session))".contains("-1"))
        var dumped = ""
        dump(session, to: &dumped)
        #expect(!dumped.contains("access-1") && !dumped.contains("refresh-1"))
        let saved = "\(world.defaults.dictionaryRepresentation())"
        #expect(!saved.contains("access-1") && !saved.contains("refresh-1"))
        #expect(CloudBackupPolicy.include(ImportedHealthWorkoutStore.corosStorageKey))
        #expect(!CloudBackupPolicy.include(COROSConnection.lastTryKey))
        #expect(!CloudBackupPolicy.include(COROSConnection.waitUntilKey))
    }

    // MARK: - Asking

    @Test func onlyTheOneToolIsAskedForInThreeWindows() async throws {
        try world.save(region: .cn)
        await world.sync()
        #expect(world.asked == ["20261203-20270101", "20261103-20261202", "20261004-20261102"])
        let call = world.calls[0]
        #expect(call.url?.absoluteString == "https://mcpcn.coros.com/mcp")
        #expect(call.httpMethod == "POST")
        #expect(call.value(forHTTPHeaderField: "Authorization") == "Bearer access-0")
        #expect(call.value(forHTTPHeaderField: "Accept") == "application/json, text/event-stream")
        #expect(call.value(forHTTPHeaderField: "MCP-Protocol-Version") == "2025-06-18")
        let body = try #require(JSONSerialization.jsonObject(with: call.httpBody ?? Data()) as? NSDictionary)
        #expect(body == [
            "jsonrpc": "2.0", "id": 1, "method": "tools/call",
            "params": ["name": "querySportRecords", "arguments": ["startDate": "20261203", "endDate": "20270101", "limit": 200]],
        ])
    }

    @Test func laterSyncsAskFromThreeDaysBeforeTheLast() async throws {
        try world.save()
        await world.sync()
        world.forget()
        world.now += 86_400 * 2
        await world.sync()
        #expect(world.asked == ["20261228-20270103"])
    }

    @Test func aFullWindowIsSplit() async throws {
        try world.save()
        world.store.markCOROSSynced(at: world.now)
        let full = (0..<200).map { World.record($0 + 1, on: "2026-12-30") }.joined()
        world.workouts = { first, last in
            (200, World.message(first == "20261228" && last == "20270101" ? full : World.record(Int(first)!, on: first == "20261228" ? "2026-12-28" : "2026-12-31")))
        }
        await world.sync()
        #expect(world.asked == ["20261228-20270101", "20261231-20270101", "20261228-20261230"])
        #expect(store.coros.workouts.count == 2)
    }

    @Test func aServerThatIgnoresTheDatesIsNotAskedForever() async throws {
        try world.save()
        let full = (0..<200).map { World.record($0 + 1, on: "2026-12-30") }.joined()
        world.workouts = { _, _ in (200, World.message(full)) }
        await world.sync()
        #expect(world.calls.count == COROSConnection.requestsPerSync)
        #expect(coros.problem == .unexpected)
        #expect(coros.lastSynced == nil)
    }

    @Test func syncsKeepTheirDistance() async throws {
        try world.save()
        await world.syncIfDue()
        let first = world.calls.count
        await world.syncIfDue()
        await world.sync()
        #expect(world.calls.count == first)
        world.now += 31
        await world.syncIfDue()
        #expect(world.calls.count == first)
        await world.sync()
        #expect(world.calls.count == first + 1)
        // It holds after the app was closed.
        let reopened = world.makeConnection()
        world.now += 3_599
        reopened.syncIfDue()
        #expect(reopened.syncing == nil)
        world.now += 1
        reopened.syncIfDue()
        await reopened.syncing?.value
        #expect(world.calls.count == first + 2)
    }

    @Test(arguments: [true, false])
    func aLimitStopsAutomaticSyncsForAnHour(isStatus: Bool) async throws {
        try world.save()
        world.workouts = { _, _ in isStatus ? (429, "") : (200, World.message("Rate limit exceeded. Try again later.")) }
        await world.sync()
        #expect(world.calls.count == 1)
        #expect(coros.problem == .unexpected)
        #expect(coros.lastSynced == nil)
        world.now += 3_000
        await world.syncIfDue()
        #expect(world.calls.count == 1)
        world.workouts = { _, _ in (200, World.message(Self.empty)) }
        world.now += 601
        await world.syncIfDue()
        #expect(world.calls.count == 4)
        #expect(coros.problem == nil)
    }

    // MARK: - Renewing

    @Test func aTokenAboutToEndIsRenewedOnceAndBothAreSavedFirst() async throws {
        try world.save(expiresIn: 60)
        world.tokens = [World.tokens("1")]
        world.workouts = { _, _ in
            #expect(world.disk[COROSConnection.sessionKey]?.contains("refresh-1") == true)
            return (200, World.message(Self.empty))
        }
        await world.sync()
        let renewals = world.requests(to: "/oauth2/token")
        #expect(renewals.count == 1)
        #expect(World.form(renewals[0]) == ["grant_type": "refresh_token", "client_id": "app-1", "refresh_token": "refresh-0"])
        #expect(world.calls.allSatisfy { $0.value(forHTTPHeaderField: "Authorization") == "Bearer access-1" })
        #expect(coros.session?.refreshToken == "refresh-1")
    }

    @Test func aRefusedTokenIsRenewedOnce() async throws {
        try world.save()
        world.tokens = [World.tokens("1"), World.tokens("2")]
        world.workouts = { _, _ in (401, "") }
        await world.sync()
        #expect(world.calls.count == 2)
        #expect(world.requests(to: "/oauth2/token").count == 1)
        #expect(coros.problem == .unexpected)
        #expect(coros.session?.ended == false)
    }

    @Test func onlyInvalidGrantEndsTheSignIn() async throws {
        let run = try #require(COROSRecord(id: "1", sportType: 100, date: "2026-12-12", durationSeconds: 60).workout())
        store.saveCOROS([run], from: "2026-12-12", through: "2026-12-12", replacing: false)
        try world.save(expiresIn: -60)
        world.tokens = [(400, #"{"error":"invalid_client"}"#), nil, (400, #"{"error":"invalid_grant"}"#)]
        await world.sync()
        #expect(coros.session?.ended == false)
        #expect(coros.problem == .unexpected)
        world.now += 60
        await world.sync()
        #expect(coros.session?.ended == false)
        #expect(coros.problem == .offline)
        world.now += 60
        await world.sync()
        #expect(coros.session?.ended == true)
        #expect(coros.problem == nil)
        #expect(world.calls.isEmpty)
        #expect(store.workouts.count == 1)
        // An ended sign-in isn't tried again by itself.
        world.now += 7_200
        world.forget()
        await world.syncIfDue()
        #expect(world.requests.isEmpty)
        world.tokens = [World.tokens("2")]
        await world.connect()
        #expect(coros.session?.ended == false)
        #expect(coros.lastSynced == world.now)
    }

    // MARK: - Saving

    @Test func onlyACompleteWindowRemovesWorkouts() async throws {
        try world.save()
        let run = World.record(1, on: "2026-12-30"), swim = World.record(2, on: "2026-12-29", sport: 300)
        let old = World.record(3, on: "2026-10-10")
        world.workouts = { first, _ in
            (200, World.message(first == "20261203" ? run + swim : first == "20261004" ? old : Self.empty))
        }
        await world.sync()
        #expect(store.coros.workouts.count == 3)

        func syncAgain(_ text: String) async {
            world.now += 60
            world.workouts = { _, _ in (200, World.message(text)) }
            await world.sync()
        }
        // One of the two can't be read: nothing goes.
        await syncAgain(run + "2. Pool Swim — 2026-12-29\n   Duration: 30:00\n")
        #expect(store.coros.workouts.count == 3)
        #expect(coros.problem == nil)
        // An error or another format: nothing goes, and it says so.
        for text in ["Tool call anomalies detected.", "{}"] {
            await syncAgain(text)
            #expect(store.coros.workouts.count == 3)
            #expect(coros.problem == .unexpected)
        }
        // Listed twice is still one row.
        await syncAgain(run + run + swim)
        #expect(store.coros.workouts.count == 3)
        // Deleted in COROS: it goes here. What lies before the days asked for stays.
        await syncAgain(run)
        #expect(Set(store.coros.workouts.map(\.corosID)) == ["1", "3"])
        #expect(ImportedHealthWorkoutStore(defaults: world.defaults).workouts.count == 2)
    }

    @Test func aWorkoutKeepsItsRowAndItsDay() async throws {
        let record = COROSRecord(id: "480000000000000001", sportType: 100, date: "2026-12-12", durationSeconds: 3_861,
                                 startTimestamp: 1_797_058_800, endTimestamp: 1_797_062_700, distanceMeters: 11_010, calories: 618)
        let workout = try #require(record.workout())
        #expect(workout.id == record.workout()?.id)
        #expect(workout.id != COROSRecord.uuid("480000000000000002"))
        #expect(workout.diaryDateKey == "2026-12-12")
        #expect(workout.sourceSummary == "COROS")
        #expect(workout.cardioSport == .run && workout.distance == 11_010 && workout.totalEnergyBurned == 618)
        #expect(workout.hasUnknownTime == nil)
        var untimed = record
        untimed.startTimestamp = nil
        untimed.endTimestamp = nil
        #expect(untimed.workout()?.hasUnknownTime == true)
        #expect(untimed.workout().map { Calendar.current.component(.hour, from: $0.startedAt) } == 12)
    }

    @Test func aWorkoutThatIsAlsoInHealthIsOneRow() throws {
        let start = 1_798_600_000, day = "2026-12-30"
        func coros(_ id: String, sport: Int = 100, start: Int?, seconds: Int = 1_800) throws -> ImportedHealthWorkout {
            try #require(COROSRecord(
                id: id, sportType: sport, date: day, durationSeconds: seconds, startTimestamp: start,
                endTimestamp: start.map { $0 + seconds }, distanceMeters: 5_000, calories: 300
            ).workout())
        }
        let bare = health(start: start, day: day), full = health(start: start, day: day, meters: 4_900, calories: 280)

        var merged = ImportedHealthWorkoutStore.merged(health: [bare], coros: [try coros("1", start: start + 300)])
        #expect(merged.map(\.id) == [bare.id])
        #expect(merged[0].distanceMeters == 5_000 && merged[0].totalEnergyBurned == 300 && merged[0].corosID == nil)
        merged = ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", start: start)])
        #expect(merged == [full])
        // Less than 80% in common.
        #expect(ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", start: start + 600)]).count == 2)

        // Without a time: the same day, kind and length within 10%, and only one of them.
        #expect(ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", start: nil, seconds: 1_640)]).count == 1)
        #expect(ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", start: nil, seconds: 1_600)]).count == 2)
        #expect(ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", sport: 200, start: nil)]).count == 2)
        #expect(ImportedHealthWorkoutStore.merged(health: [full], coros: [try coros("1", start: nil), try coros("2", start: nil)]).count == 2)
    }

    @Test func aSyncWithHealthLeavesCOROSWorkoutsAndEveryReaderSeesThem() throws {
        let fixture = try CoachAppDataFixture()
        let shared = fixture.source.healthWorkouts
        let workout = try #require(COROSRecord(id: "1", sportType: 100, date: "2026-12-30", durationSeconds: 1_800, distanceMeters: 5_000).workout())
        shared.saveCOROS([workout], from: "2026-12-30", through: "2026-12-30", replacing: true)
        let other = health(start: 1_798_300_000, day: "2026-12-26")
        shared.synchronize(with: [other], queryStart: .distantPast)
        #expect(Set(shared.workouts.map(\.id)) == [workout.id, other.id])
        shared.synchronize(with: [], queryStart: .distantPast)
        #expect(shared.workouts == [workout])
        #expect(shared.workouts(on: workout.calendarDiaryDate) == [workout])
        shared.reloadFromDefaults()
        #expect(shared.sortedWorkouts == [workout])
        shared.clearAll()
        #expect(shared.workouts.isEmpty && fixture.defaults.data(forKey: ImportedHealthWorkoutStore.corosStorageKey) == nil)
    }

    @Test func coachReadsThemWithoutAppleHealthAndWithoutAMadeUpTime() async throws {
        let now = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 31, hour: 15))!
        let fixture = try CoachAppDataFixture(now: now)
        let workout = try #require(COROSRecord(id: "1", sportType: 100, date: "2026-12-30", durationSeconds: 1_800, distanceMeters: 5_000).workout())
        fixture.source.healthWorkouts.saveCOROS([workout], from: "2026-12-30", through: "2026-12-30", replacing: true)
        let answer = try #require(await fixture.source.answer(name: "get_health_workouts", arguments: ["from": "2026-12-25", "to": "2026-12-31"]))
        #expect(answer["connected"] as? Bool == true)
        #expect(answer["note"] == nil)
        let row = try #require((answer["workouts"] as? [[String: Any]])?.first)
        #expect(row["source"] as? String == "COROS")
        #expect(row["distance_km"] as? Double == 5)
        #expect(row["time"] == nil)
    }

    // MARK: - Disconnecting

    @Test(arguments: [true, false])
    func disconnectingSignsOutAndKeepsOrRemovesTheWorkouts(keeps: Bool) async throws {
        try world.save()
        world.workouts = { first, _ in (200, World.message(first == "20261203" ? World.record(1, on: "2026-12-30") : Self.empty)) }
        await world.sync()
        coros.disconnect(keepingWorkouts: keeps)
        #expect(coros.session == nil)
        #expect(world.disk.isEmpty)
        #expect(coros.lastSynced == nil)
        #expect(store.workouts.count == (keeps ? 1 : 0))
        #expect(world.defaults.object(forKey: COROSConnection.lastTryKey) == nil)
        let revocations = try await world.requests(1, to: "/oauth2/revoke")
        let revoked = try #require(revocations.first)
        #expect(World.form(revoked) == ["client_id": "app-1", "token": "refresh-0", "token_type_hint": "refresh_token"])
        world.forget()
        world.now += 7_200
        await world.syncIfDue()
        #expect(world.calls.isEmpty)
    }

    @Test func aSyncUnderwaySavesNothingAfterDisconnecting() async throws {
        try world.save()
        world.workouts = { _, _ in
            world.coros.disconnect(keepingWorkouts: false)
            return (200, World.message(World.record(1, on: "2026-12-30")))
        }
        coros.syncNow()
        await coros.syncing?.value
        #expect(world.calls.count == 1)
        #expect(store.workouts.isEmpty)
        #expect(coros.lastSynced == nil)
        #expect(coros.session == nil)
    }
}
