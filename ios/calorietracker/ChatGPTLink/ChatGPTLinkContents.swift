import CryptoKit
import Foundation

/// What is copied for ChatGPT, and nothing else: logged food, water logged in Fud AI, and the goals.
nonisolated enum ChatGPTLinkContents {
    static let days = 90

    struct Day: Encodable, Equatable {
        var foods: [Food] = []
        var water_ml: Int?
    }

    struct Food: Encodable, Equatable {
        let id: String, name: String, meal: String, time: String
        let grams: Double?
        let calories: Int
        let protein_g: Double?, carbs_g: Double?, fat_g: Double?
        let nutrients: [String: Double]
    }

    struct State: Encodable, Equatable {
        struct Goals: Encodable, Equatable {
            let calories: Int, protein_g: Int, carbs_g: Int, fat_g: Int
            let nutrients: [String: Double]
        }
        struct Water: Encodable, Equatable { let goal_ml: Int }

        var platform = "ios"
        let app: String
        let time_zone: String
        let day_start_minutes: Int
        let writes: Bool
        let goals: Goals
        /// Nil when water tracking is off.
        let water: Water?
    }

    /// The diary at one moment, for the work off the main thread.
    struct Diary {
        let foods: [FoodEntry]
        let water: [WaterEntry]
        let state: State
        let now: Date
        /// Days and dates are written the same way whatever calendar the phone shows.
        let calendar: Calendar
    }

    static func calendar(_ timeZone: TimeZone = .current) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        return calendar
    }

    /// The last 90 days up to the diary's today, by date. A day with nothing in it is there too.
    static func recentDays(_ diary: Diary) -> [String: Day] {
        let calendar = diary.calendar
        let today = DiaryDay.today(now: diary.now, startMinutes: diary.state.day_start_minutes, calendar: calendar)
        guard let first = calendar.date(byAdding: .day, value: 1 - days, to: today),
              let end = calendar.date(byAdding: .day, value: 1, to: today) else { return [:] }
        var result: [String: Day] = [:]
        for offset in 0..<days {
            guard let day = calendar.date(byAdding: .day, value: -offset, to: today) else { continue }
            result[VoiceAssistantParsing.isoDay(day, calendar: calendar)] = Day()
        }
        let foods = diary.foods.filter { $0.timestamp >= first && $0.timestamp < end }
            .sorted { ($0.timestamp, $0.id.uuidString) < ($1.timestamp, $1.id.uuidString) }
        for food in foods {
            result[VoiceAssistantParsing.isoDay(food.timestamp, calendar: calendar), default: Day()].foods.append(copy(food, calendar))
        }
        guard diary.state.water != nil else { return result }
        var water: [String: Int] = [:]
        // A drink with a source came from Apple Health, which is never copied.
        for drink in diary.water where drink.source == nil && drink.date >= first && drink.date < end {
            water[VoiceAssistantParsing.isoDay(drink.date, calendar: calendar), default: 0] += drink.milliliters
        }
        for (day, contents) in result where !contents.foods.isEmpty || water[day] != nil {
            result[day]?.water_ml = water[day] ?? 0
        }
        return result
    }

    private static func copy(_ food: FoodEntry, _ calendar: Calendar) -> Food {
        var nutrients: [String: Double] = [:]
        for nutrient in FoodNutrient.allCases where !nutrient.isSupplement {
            if let amount = food[nutrient].flatMap(rounded) { nutrients[nutrient.rawValue] = amount }
        }
        return Food(
            id: food.id.uuidString.lowercased(), name: food.name, meal: food.mealType.rawValue,
            time: VoiceAssistantParsing.clockTime(food.timestamp, calendar: calendar),
            grams: food.hasKnownServingSize ? food.servingSizeGrams.flatMap(rounded) : nil, calories: food.calories,
            protein_g: rounded(food.protein), carbs_g: rounded(food.carbs), fat_g: rounded(food.fat), nutrients: nutrients
        )
    }

    /// At most two decimals. Nil for something that isn't a number.
    static func rounded(_ value: Double) -> Double? { value.isFinite ? (value * 100).rounded() / 100 : nil }

    /// The same contents always give the same text, so an unchanged day is recognized.
    static func json(_ value: some Encodable) throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        return try encoder.encode(value)
    }

    static func fingerprint(_ json: Data) -> String { Data(SHA256.hash(data: json).prefix(12)).base64EncodedString() }

    // MARK: - What to send

    /// The calls that bring the server up to date, and what it has after each one.
    struct Upload {
        struct Call {
            let body: ChatGPTLinkClient.Sync
            let sent: [String: String]
        }
        var calls: [Call] = []
        /// The 90 days there are now, to forget older ones.
        var window: Set<String> = []
    }

    static let daysPerCall = 31
    /// A call can have 2 MB. This leaves room for the state.
    static let bytesPerCall = 1_500_000

    static func upload(_ diary: Diary, sent: [String: String], key: Data, link: String) throws -> Upload {
        let days = recentDays(diary)
        var upload = Upload(window: Set(days.keys))
        var body = ChatGPTLinkClient.Sync(), hashes: [String: String] = [:], size = 0
        let state = try json(diary.state), stateHash = fingerprint(state)
        if sent[ChatGPTLinkRecord.stateKey] != stateHash {
            body.state = try ChatGPTLinkCrypto.seal(state, key: key, link: link, kind: "state")
            hashes[ChatGPTLinkRecord.stateKey] = stateHash
        }
        // Today first: it is what people ask about.
        for day in days.keys.sorted(by: >) {
            let plain = try json(days[day])
            let hash = fingerprint(plain)
            guard sent[day] != hash else { continue }
            let blob = try ChatGPTLinkCrypto.seal(plain, key: key, link: link, kind: "day:\(day)")
            if let last = body.days, last.count == daysPerCall || size + blob.utf8.count > bytesPerCall {
                upload.calls.append(.init(body: body, sent: hashes))
                (body, hashes, size) = (.init(), [:], 0)
            }
            body.days = (body.days ?? []) + [.init(day: day, blob: blob)]
            hashes[day] = hash
            size += blob.utf8.count
        }
        if !hashes.isEmpty { upload.calls.append(.init(body: body, sent: hashes)) }
        return upload
    }
}
