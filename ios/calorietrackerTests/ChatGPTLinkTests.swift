import CryptoKit
import Foundation
import Testing
@testable import calorietracker

/// Settings → Connect to ChatGPT: the encryption the server shares, what is copied, and what ChatGPT's changes do.
@MainActor
struct ChatGPTLinkTests {
    // MARK: Encryption

    @Test func encryptionMatchesTheSharedExample() throws {
        let example = try SharedExample.load("chatgpt-link")
        let key = try #require(example.key.string.flatMap { Data(base64Encoded: $0) }), link = try #require(example.link.string)
        #expect(example.blobs.list.count == 3)
        for item in example.blobs.list {
            let kind = try #require(item.kind.string), text = try #require(item.text.string), blob = try #require(item.blob.string)
            #expect(try ChatGPTLinkCrypto.open(blob, key: key, link: link, kind: kind) == Data(text.utf8))
            let nonce = try AES.GCM.Nonce(data: try #require(Data(base64Encoded: blob)).prefix(12))
            #expect(try ChatGPTLinkCrypto.seal(Data(text.utf8), key: key, link: link, kind: kind, nonce: nonce) == blob)
            // A blob opens only as what it was sealed as.
            #expect(throws: (any Error).self) { try ChatGPTLinkCrypto.open(blob, key: key, link: link, kind: "day:2026-01-01") }
            #expect(throws: (any Error).self) { try ChatGPTLinkCrypto.open(blob, key: key, link: "lnk_other", kind: kind) }
        }
        #expect(ChatGPTLinkCrypto.newKey().count == 32)
    }

    // MARK: What is copied

    private static let calendar = ChatGPTLinkContents.calendar(TimeZone(identifier: "Asia/Kolkata")!)

    private static func date(_ day: Int, _ hour: Int, _ minute: Int = 0, month: Int = 12) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: month, day: day, hour: hour, minute: minute))!
    }

    private func diary(foods: [FoodEntry] = [], water: [WaterEntry] = [], tracksWater: Bool = true) -> ChatGPTLinkContents.Diary {
        .init(
            foods: foods, water: water,
            state: .init(
                app: "9.7.0", time_zone: "Asia/Kolkata", day_start_minutes: 0, writes: true,
                goals: .init(calories: 2200, protein_g: 150, carbs_g: 220, fat_g: 70, nutrients: ["fiber": 30]),
                water: tracksWater ? .init(goal_ml: 2500) : nil
            ),
            now: Self.date(30, 20), calendar: Self.calendar
        )
    }

    /// The JSON of the contents is the JSON of the shared example.
    @Test func aDayAndTheStateLookLikeTheSharedExample() throws {
        let example = try SharedExample.load("chatgpt-link")
        func object(_ data: Data) throws -> NSDictionary { try #require(JSONSerialization.jsonObject(with: data) as? NSDictionary) }
        func text(_ index: Int) throws -> NSDictionary { try object(Data(try #require(example.blobs[index].text.string).utf8)) }
        let porridge = FoodEntry(
            id: try #require(UUID(uuidString: "0B1F6C1E-3C55-4A53-9D0F-0C7A5F1B2D3E")), name: "Porridge with crème fraîche 🥣",
            calories: 410, protein: 14.5, carbs: 62, fat: 11.254, timestamp: Self.date(30, 8, 15), source: .manual, mealType: .breakfast,
            fiber: 8.1, supplementalNutrients: ["creatine": 5], sodium: 120, servingSizeGrams: 320, customNote: "never copied"
        )
        let diary = diary(foods: [porridge], water: [WaterEntry(id: UUID(), date: Self.date(30, 9), milliliters: 750)])
        let day = try #require(ChatGPTLinkContents.recentDays(diary)["2026-12-30"])
        #expect(try object(ChatGPTLinkContents.json(day)) == text(0))
        #expect(try object(ChatGPTLinkContents.json(diary.state)) == text(1))
    }

    @Test func onlyTheLast90DaysOfTheDiaryAreCopied() throws {
        func food(_ name: String, _ date: Date) -> FoodEntry {
            FoodEntry(name: name, calories: 100, protein: 1, carbs: 1, fat: 1, timestamp: date, source: .manual)
        }
        func drink(_ milliliters: Int, _ date: Date, source: String? = nil) -> WaterEntry {
            WaterEntry(id: UUID(), date: date, milliliters: milliliters, source: source)
        }
        let foods = [
            food("late", Self.date(30, 23, 59)), food("early", Self.date(30, 0)), food("tomorrow", Self.date(31, 0)),
            food("first", Self.date(2, 0, month: 10)), food("too old", Self.date(1, 23, 59, month: 10)),
        ]
        let water = [drink(200, Self.date(30, 9)), drink(300, Self.date(30, 10)), drink(999, Self.date(30, 11), source: "com.apple.health"), drink(250, Self.date(28, 9))]
        let days = ChatGPTLinkContents.recentDays(diary(foods: foods, water: water))
        #expect(days.count == 90)
        #expect(days["2026-12-30"]?.foods.map(\.name) == ["early", "late"])
        #expect(days["2026-12-30"]?.water_ml == 500)
        #expect(days["2026-10-02"]?.foods.map(\.name) == ["first"])
        #expect(days["2026-12-31"] == nil && days["2026-10-01"] == nil)
        // An empty day has no water either; a day with only water has.
        #expect(try ChatGPTLinkContents.json(days["2026-12-29"]) == Data(#"{"foods":[]}"#.utf8))
        #expect(days["2026-12-28"] == .init(water_ml: 250))
        // With water tracking off no day has water.
        #expect(ChatGPTLinkContents.recentDays(diary(foods: foods, water: water, tracksWater: false)).values.allSatisfy { $0.water_ml == nil })
    }

    @Test func onlyWhatChangedIsSentAndInSmallCalls() throws {
        let key = ChatGPTLinkCrypto.newKey()
        let first = try ChatGPTLinkContents.upload(diary(), sent: [:], key: key, link: "lnk")
        #expect(first.calls.map { $0.body.days?.count } == [31, 31, 28])
        #expect(first.calls[0].body.state != nil && first.calls[1].body.state == nil)
        #expect(first.calls[0].body.days?.first?.day == "2026-12-30")
        let sent = first.calls.reduce(into: [:]) { $0.merge($1.sent) { _, new in new } }
        #expect(try ChatGPTLinkContents.upload(diary(), sent: sent, key: key, link: "lnk").calls.isEmpty)
        let egg = FoodEntry(name: "Egg", calories: 70, protein: 6, carbs: 0, fat: 5, timestamp: Self.date(20, 8), source: .manual)
        let second = try ChatGPTLinkContents.upload(diary(foods: [egg]), sent: sent, key: key, link: "lnk")
        #expect(second.calls.map { $0.body.days?.map(\.day) } == [["2026-12-20"]])
        #expect(second.calls.first?.body.state == nil)
    }

    // MARK: The link

    /// The server in memory.
    @MainActor
    private final class Server {
        var isReachable = true
        var knowsLink = true
        var links = 0
        var calls: [String] = []
        var syncs: [[String: Any]] = []
        var days: [String: String] = [:]
        var ops: [(seq: Int, blob: String)] = []
        var key: Data?

        var client: ChatGPTLinkClient {
            ChatGPTLinkClient(baseURL: URL(string: "https://connect.test")!, transport: { [weak self] request in
                guard let self else { throw URLError(.cancelled) }
                return try await self.answer(request)
            })
        }

        private func answer(_ request: URLRequest) throws -> (Data, URLResponse) {
            let method = request.httpMethod ?? "", path = request.url!.path()
            calls.append("\(method) \(path)")
            guard isReachable else { throw URLError(.notConnectedToInternet) }
            let body = (request.httpBody.flatMap { try? JSONSerialization.jsonObject(with: $0) }) as? [String: Any] ?? [:]
            func reply(_ status: Int, _ json: [String: Any] = [:]) throws -> (Data, URLResponse) {
                (try JSONSerialization.data(withJSONObject: json), HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: nil, headerFields: nil)!)
            }
            if path == "/v1/links" {
                links += 1
                return try reply(201, ["link": "lnk_\(links)", "token": "tok_\(links)"])
            }
            #expect(request.value(forHTTPHeaderField: "Authorization")?.hasPrefix("Bearer tok_") == true)
            guard knowsLink else { return try reply(401, ["error": "unknown_link"]) }
            if method == "DELETE" { return try reply(204) }
            if path.hasSuffix("/code") {
                key = (body["key"] as? String).flatMap { Data(base64Encoded: $0) }
                return try reply(200, ["code": "K7MP4QXR", "expires_at": "2099-01-01T00:00:00Z"])
            }
            guard path.hasSuffix("/sync") else { return try reply(200, ["connected": true, "last_used": "2026-12-30T08:15:00.250Z"]) }
            syncs.append(body)
            for day in body["days"] as? [[String: String]] ?? [] { days[day["day"]!] = day["blob"] }
            if let applied = body["applied"] as? Int { ops.removeAll { $0.seq <= applied } }
            return try reply(200, ["ops": ops.map { ["seq": $0.seq, "blob": $0.blob] }, "connected": false])
        }
    }

    /// Keeps what the Keychain and the file would.
    private final class Kept {
        var secrets = ChatGPTLinkSecrets()
        var record: ChatGPTLinkRecord?
        var store: ChatGPTLinkStore {
            .init(loadSecrets: { self.secrets }, saveSecrets: { self.secrets = $0; return true }, loadRecord: { self.record }, saveRecord: { self.record = $0; return true })
        }
    }

    @MainActor
    private final class Phone {
        let harness = VoiceAssistantHarness(confirmSaves: true, calendar: ChatGPTLinkContents.calendar())
        let server = Server()
        let kept = Kept()
        lazy var link = started()

        /// The app after it was opened again.
        func started() -> ChatGPTLink {
            let harness = harness
            let link = ChatGPTLink(client: server.client, store: kept.store, defaults: harness.defaults, now: { harness.now })
            link.attach(.init(food: harness.food, water: harness.water, profile: { harness.profile }, makeActions: {
                ComputerLinkActions(stores: harness.executor.stores, measurements: BodyMeasurementStore(), defaults: harness.defaults, workoutDiaryEnabled: { true }, now: { harness.now }, calendar: $0)
            }))
            return link
        }

        func send(_ seq: Int, _ name: String, _ arguments: [String: Any]) throws {
            let secret = try #require(kept.secrets.current)
            let plain = try JSONSerialization.data(withJSONObject: ["name": name, "arguments": arguments, "at": "2026-12-30T08:15:00Z"])
            server.ops.append((seq, try ChatGPTLinkCrypto.seal(plain, key: secret.key, link: secret.link, kind: "op:\(seq)")))
        }

        var today: String { VoiceAssistantParsing.isoDay(harness.now, calendar: ChatGPTLinkContents.calendar()) }

        /// What the server could read today with the key.
        func copiedToday() throws -> [String: Any] {
            let secret = try #require(kept.secrets.current)
            let plain = try ChatGPTLinkCrypto.open(try #require(server.days[today]), key: secret.key, link: secret.link, kind: "day:\(today)")
            return try #require(JSONSerialization.jsonObject(with: plain) as? [String: Any])
        }
    }

    @Test func nothingIsSentUntilItIsTurnedOn() async throws {
        let phone = Phone()
        phone.link.setOnScreen(true)
        phone.harness.addFood("Toast", calories: 120)
        phone.link.diaryChanged()
        await phone.link.sync(gettingChanges: true)
        await phone.link.watch()
        #expect(phone.server.calls.isEmpty)

        await phone.link.turnOn()
        #expect(phone.link.isOn && phone.link.code?.code == "K7MP4QXR" && !phone.link.couldNotConnect)
        #expect(phone.server.days.count == 90)
        #expect(phone.server.key == phone.kept.secrets.current?.key)
        #expect((try phone.copiedToday()["foods"] as? [[String: Any]])?.first?["name"] as? String == "Toast")
        // Nothing changed, so nothing goes out.
        let calls = phone.server.calls.count
        await phone.link.sync()
        #expect(phone.server.calls.count == calls)
    }

    @Test func turningOnWithoutAConnectionStaysOff() async {
        let phone = Phone()
        phone.server.isReachable = false
        await phone.link.turnOn()
        #expect(!phone.link.isOn && phone.link.couldNotConnect)
        #expect(phone.kept.secrets == ChatGPTLinkSecrets() && phone.kept.record == nil)
    }

    @Test func changesRunOnceInOrderAndKeepTheirIDs() async throws {
        let phone = Phone()
        await phone.link.turnOn()
        // ChatGPT already said the food was saved, so a fast doesn't stop it.
        #expect(phone.harness.fasting.start(goalMinutes: 960) != nil)
        let eggs = UUID(), toast = UUID(), water = UUID()
        let food: (String, Int) -> [String: Any] = { ["name": $0, "calories": $1, "protein_g": 5, "carbs_g": 5, "fat_g": 5] }
        let day = phone.today
        try phone.send(3, "delete_food_entry", ["entry_id": toast.uuidString.lowercased()])
        try phone.send(1, "log_meal", [
            "foods": [food("Eggs", 155), food("Toast", 120)], "meal": "breakfast", "date": day, "time": "00:00",
            "entry_ids": [eggs.uuidString.lowercased(), toast.uuidString.lowercased()],
        ])
        try phone.send(2, "update_food_entry", ["entry_id": eggs.uuidString.lowercased(), "servings": 2])
        try phone.send(4, "delete_food_entry", ["entry_id": UUID().uuidString])
        try phone.send(5, "log_water", ["amount": 250, "unit": "ml", "date": day, "time": "00:00", "entry_id": water.uuidString.lowercased()])
        try phone.send(6, "set_calorie_goal", ["calories": 1])
        let waiting = phone.server.ops
        await phone.link.sync(gettingChanges: true)

        #expect(phone.harness.food.entries.map(\.id) == [eggs])
        #expect(phone.harness.food.entries.first?.calories == 310)
        #expect(phone.harness.water.entries.map(\.id) == [water])
        #expect(phone.harness.fasting.activeSession != nil)
        #expect(phone.server.ops.isEmpty && phone.link.record?.applied == 6)
        #expect(phone.link.record?.changes.map(\.kind) == [.water, .deleted, .updated, .logged, .logged])
        let copy = try phone.copiedToday()
        #expect((copy["foods"] as? [[String: Any]])?.first?["id"] as? String == eggs.uuidString.lowercased())

        // The same changes again, as after a lost answer: by number, and by id when the number was lost too.
        phone.server.ops = waiting
        await phone.link.sync(gettingChanges: true)
        phone.kept.record?.applied = 0
        phone.server.ops = waiting.filter { $0.seq == 1 || $0.seq == 5 }
        let reopened = phone.started()
        reopened.setOnScreen(true)
        await reopened.sync(gettingChanges: true)
        #expect(reopened.record?.applied == 5)
        #expect(phone.harness.food.entries.filter { $0.id == eggs }.map(\.calories) == [310])
        #expect(phone.harness.water.entries.count == 1)
    }

    @Test func changesAreDroppedWhileTheyAreTurnedOff() async throws {
        let phone = Phone()
        await phone.link.turnOn()
        phone.link.setWrites(false)
        try phone.send(1, "log_water", ["amount": 250, "unit": "ml", "date": phone.today, "time": "00:00", "entry_id": UUID().uuidString])
        await phone.link.sync(gettingChanges: true)
        #expect(phone.harness.water.entries.isEmpty)
        #expect(phone.link.record?.applied == 1 && phone.link.record?.changes == [])
    }

    @Test func turningOffWithoutAConnectionDeletesTheCopyLater() async throws {
        let phone = Phone()
        await phone.link.turnOn()
        phone.server.isReachable = false
        await phone.link.turnOff()
        #expect(!phone.link.isOn && phone.link.code == nil)
        #expect(phone.kept.secrets == .init(current: nil, deleting: [.init(link: "lnk_1", token: "tok_1")]))
        #expect(phone.kept.record == nil)

        // The app is opened again, still offline and then with a connection.
        let reopened = phone.started()
        await reopened.finishDeleting()
        #expect(!reopened.isOn && phone.kept.secrets.deleting.count == 1)
        phone.server.isReachable = true
        await reopened.finishDeleting()
        #expect(phone.server.calls.last == "DELETE /v1/links/lnk_1")
        #expect(phone.kept.secrets == ChatGPTLinkSecrets())
        let calls = phone.server.calls.count
        await reopened.finishDeleting()
        #expect(phone.server.calls.count == calls)
    }

    @Test func aLinkTheServerForgotIsOff() async {
        let phone = Phone()
        await phone.link.turnOn()
        phone.server.knowsLink = false
        await phone.link.sync(gettingChanges: true)
        #expect(!phone.link.isOn && phone.kept.secrets == ChatGPTLinkSecrets())
    }

    /// The Keychain outlives the app, and the file with what was sent doesn't.
    @Test func aNewInstallStartsOffAndDeletesTheOldCopy() async {
        let phone = Phone()
        await phone.link.turnOn()
        phone.kept.record = nil
        let reinstalled = phone.started()
        await reinstalled.finishDeleting()
        #expect(!reinstalled.isOn && phone.kept.secrets == ChatGPTLinkSecrets())
        #expect(phone.server.calls.last == "DELETE /v1/links/lnk_1")
    }

    // MARK: The page

    @Test func theCodeIsShownInTwoParts() {
        #expect(ChatGPTLinkSettingsView.shown("K7MP4QXR") == "K7MP 4QXR")
        #expect(ChatGPTLinkClient.date("2026-12-30T08:15:00Z") == ChatGPTLinkClient.date("2026-12-30T08:15:00.000Z"))
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func everyTextIsTranslated() throws {
        for (key, entry) in try LocalizationCatalogTests.sourceStrings("calorietracker/ChatGPTLink.xcstrings") {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty && forms.allSatisfy { $0.contains("%@") == key.contains("%@") }, "\(language): \(key)")
            }
        }
    }
}
