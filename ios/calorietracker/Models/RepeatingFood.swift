import CryptoKit
import Foundation

/// A day on the calendar, without a time or a time zone. Kept as a day count so that
/// "the next day" is plain arithmetic, and stored as "yyyy-MM-dd" in the Gregorian
/// calendar whatever calendar is chosen in iOS Settings.
nonisolated struct RepeatingDay: Hashable, Comparable, Sendable {
    /// Days since 1970-01-01.
    let ordinal: Int

    init(ordinal: Int) {
        self.ordinal = ordinal
    }

    /// Nil when the three numbers do not name a real day (month 13, 30 February).
    init?(year: Int, month: Int, day: Int) {
        guard (1...9999).contains(year), (1...12).contains(month), day >= 1 else { return nil }
        let candidate = RepeatingDay(ordinal: Self.ordinal(year: year, month: month, day: day))
        guard candidate.year == year, candidate.month == month, candidate.day == day else { return nil }
        self = candidate
    }

    /// The day `date` falls on for someone in `calendar`'s time zone.
    init(_ date: Date, calendar: Calendar) {
        let parts = Self.gregorian(in: calendar.timeZone).dateComponents([.year, .month, .day], from: date)
        self.init(ordinal: Self.ordinal(year: parts.year ?? 1970, month: parts.month ?? 1, day: parts.day ?? 1))
    }

    /// Reads "yyyy-MM-dd". Anything else is nil.
    init?(isoString: String) {
        let parts = isoString.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 3, parts[0].count == 4, parts[1].count == 2, parts[2].count == 2,
              parts.allSatisfy({ $0.allSatisfy(\.isASCII) && $0.allSatisfy(\.isNumber) }),
              let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2])
        else { return nil }
        self.init(year: year, month: month, day: day)
    }

    var year: Int { civil.year }
    var month: Int { civil.month }
    var day: Int { civil.day }

    var isoString: String {
        let parts = civil
        return String(format: "%04d-%02d-%02d", parts.year, parts.month, parts.day)
    }

    /// 1 = Monday ... 7 = Sunday. 1970-01-01 was a Thursday.
    var isoWeekday: Int {
        ((ordinal % 7) + 7 + 3) % 7 + 1
    }

    func adding(days: Int) -> RepeatingDay {
        RepeatingDay(ordinal: ordinal + days)
    }

    static func < (lhs: RepeatingDay, rhs: RepeatingDay) -> Bool {
        lhs.ordinal < rhs.ordinal
    }

    /// The moment this day reaches `minuteOfDay` on the clock in `calendar`'s time zone.
    /// A time the clocks skip when they go forward becomes the next real time, and the
    /// result always stays inside this day.
    func date(atMinuteOfDay minuteOfDay: Int, calendar: Calendar) -> Date {
        let gregorian = Self.gregorian(in: calendar.timeZone)
        let minute = RepeatingFoodRules.clampedMinuteOfDay(minuteOfDay)
        let parts = civil
        let next = adding(days: 1).civil
        let start = gregorian.date(from: DateComponents(year: parts.year, month: parts.month, day: parts.day))
        let end = gregorian.date(from: DateComponents(year: next.year, month: next.month, day: next.day))
        let wanted = gregorian.date(from: DateComponents(
            year: parts.year, month: parts.month, day: parts.day, hour: minute / 60, minute: minute % 60
        ))
        guard let start, let end, start < end else {
            return wanted ?? Date(timeIntervalSince1970: TimeInterval(ordinal) * 86_400 + TimeInterval(minute) * 60)
        }
        return min(max(wanted ?? start, start), end.addingTimeInterval(-1))
    }

    private static func gregorian(in timeZone: TimeZone) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        return calendar
    }

    // Day count to and from year, month and day in the Gregorian calendar, in whole
    // numbers (the "days from civil" arithmetic), so no time zone can shift a day.
    private static func ordinal(year: Int, month: Int, day: Int) -> Int {
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yearOfEra = y - era * 400
        let dayOfYear = (153 * (month > 2 ? month - 3 : month + 9) + 2) / 5 + day - 1
        let dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097 + dayOfEra - 719_468
    }

    private var civil: (year: Int, month: Int, day: Int) {
        let z = ordinal + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let dayOfEra = z - era * 146_097
        let yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        let dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        let monthIndex = (5 * dayOfYear + 2) / 153
        let day = dayOfYear - (153 * monthIndex + 2) / 5 + 1
        let month = monthIndex < 10 ? monthIndex + 3 : monthIndex - 9
        return (yearOfEra + era * 400 + (month <= 2 ? 1 : 0), month, day)
    }
}

/// A food that logs itself on a schedule (#805): a copy of a logged food, and the days and
/// time it repeats. The entries it logs share its photo files (#873), and `FoodStore` keeps
/// a file while a repeating food uses it.
struct RepeatingFood: Identifiable, Codable {
    let id: UUID
    /// The food as it was logged. Its meal is the meal each new entry is logged under.
    var food: FoodEntry
    /// The days it repeats on, 1 = Monday ... 7 = Sunday. Never empty.
    private(set) var weekdays: Set<Int>
    /// The time it is logged at, in minutes after midnight (0...1439).
    private(set) var minuteOfDay: Int
    var isPaused: Bool
    /// Days the user asked to leave out.
    var skippedDays: Set<RepeatingDay>
    /// The latest day this food was logged on, or counted as logged on.
    var lastLoggedDay: RepeatingDay
    /// The diary entry it was made from, so that entry can show that it repeats.
    let sourceEntryID: UUID?
    /// False for a food saved before photos were kept, until it looked for them in its source entry.
    private(set) var photosTaken = true

    /// Nil when `weekdays` names no real weekday.
    init?(
        id: UUID = UUID(),
        food: FoodEntry,
        weekdays: Set<Int>,
        minuteOfDay: Int,
        isPaused: Bool = false,
        skippedDays: Set<RepeatingDay> = [],
        lastLoggedDay: RepeatingDay,
        sourceEntryID: UUID? = nil
    ) {
        let days = RepeatingFoodRules.validWeekdays(weekdays)
        guard !days.isEmpty else { return nil }
        self.id = id
        self.food = food
        self.weekdays = days
        self.minuteOfDay = RepeatingFoodRules.clampedMinuteOfDay(minuteOfDay)
        self.isPaused = isPaused
        self.skippedDays = skippedDays
        self.lastLoggedDay = lastLoggedDay
        self.sourceEntryID = sourceEntryID
    }

    var repeatsEveryDay: Bool { weekdays == RepeatingFoodRules.allWeekdays }

    /// Changes the days and time. False, changing nothing, when `weekdays` names no real weekday.
    @discardableResult
    mutating func setSchedule(weekdays: Set<Int>, minuteOfDay: Int) -> Bool {
        let days = RepeatingFoodRules.validWeekdays(weekdays)
        guard !days.isEmpty else { return false }
        self.weekdays = days
        self.minuteOfDay = RepeatingFoodRules.clampedMinuteOfDay(minuteOfDay)
        return true
    }

    /// Uses the photos of `source`, the entry it was made from, when it has none itself.
    mutating func takePhotos(from source: FoodEntry?) {
        photosTaken = true
        guard let source, food.allImageFilenames.isEmpty else { return }
        food.imageFilename = source.imageFilename
        food.additionalImageFilenames = source.additionalImageFilenames
        guard food.ingredients.map(\.name) == source.ingredients.map(\.name) else { return }
        for (index, ingredient) in source.ingredients.enumerated() {
            food.ingredients[index].imageFilename = ingredient.imageFilename
            food.ingredients[index].additionalImageFilenames = ingredient.additionalImageFilenames
        }
    }

    private enum CodingKeys: String, CodingKey {
        case id, food, weekdays, minuteOfDay, isPaused, skippedDays, lastLoggedDay, sourceEntryID, photosTaken
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        food = try container.decode(FoodEntry.self, forKey: .food)
        // A row without days repeats every day. A row whose days are all unreadable is
        // refused: guessing would log food on days nobody chose.
        let storedDays = try container.decodeIfPresent([Int].self, forKey: .weekdays)
        let days = storedDays.map(RepeatingFoodRules.validWeekdays) ?? RepeatingFoodRules.allWeekdays
        guard !days.isEmpty else {
            throw DecodingError.dataCorruptedError(
                forKey: .weekdays, in: container, debugDescription: "A repeating food needs a weekday from 1 to 7"
            )
        }
        weekdays = days
        minuteOfDay = RepeatingFoodRules.clampedMinuteOfDay(try container.decode(Int.self, forKey: .minuteOfDay))
        isPaused = try container.decodeIfPresent(Bool.self, forKey: .isPaused) ?? false
        skippedDays = Set((try container.decodeIfPresent([String].self, forKey: .skippedDays) ?? [])
            .compactMap(RepeatingDay.init(isoString:)))
        let lastLogged = try container.decode(String.self, forKey: .lastLoggedDay)
        guard let day = RepeatingDay(isoString: lastLogged) else {
            throw DecodingError.dataCorruptedError(
                forKey: .lastLoggedDay, in: container, debugDescription: "Expected yyyy-MM-dd, found \(lastLogged)"
            )
        }
        lastLoggedDay = day
        sourceEntryID = try container.decodeIfPresent(UUID.self, forKey: .sourceEntryID)
        photosTaken = try container.decodeIfPresent(Bool.self, forKey: .photosTaken) ?? false
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(food, forKey: .food)
        try container.encode(weekdays.sorted(), forKey: .weekdays)
        try container.encode(minuteOfDay, forKey: .minuteOfDay)
        try container.encode(isPaused, forKey: .isPaused)
        if !skippedDays.isEmpty {
            try container.encode(skippedDays.sorted().map(\.isoString), forKey: .skippedDays)
        }
        try container.encode(lastLoggedDay.isoString, forKey: .lastLoggedDay)
        try container.encodeIfPresent(sourceEntryID, forKey: .sourceEntryID)
        try container.encode(photosTaken, forKey: .photosTaken)
    }
}

/// The rule that decides which repeating foods are logged on which days. It has no
/// state and reads no clock, so it gives the same answer for the same inputs.
enum RepeatingFoodRules {
    nonisolated static let allWeekdays: Set<Int> = [1, 2, 3, 4, 5, 6, 7]
    /// Days further back than this are never filled in after a long break.
    static let catchUpLimitDays = 30

    nonisolated static func validWeekdays(_ weekdays: some Sequence<Int>) -> Set<Int> {
        Set(weekdays).intersection(allWeekdays)
    }

    nonisolated static func clampedMinuteOfDay(_ minuteOfDay: Int) -> Int {
        min(max(minuteOfDay, 0), 24 * 60 - 1)
    }

    /// The time on the clock in `calendar`'s time zone, in minutes after midnight.
    static func minuteOfDay(of date: Date, calendar: Calendar) -> Int {
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = calendar.timeZone
        let parts = gregorian.dateComponents([.hour, .minute], from: date)
        return clampedMinuteOfDay((parts.hour ?? 0) * 60 + (parts.minute ?? 0))
    }

    /// Where a new, resumed or rescheduled food starts counting from: today when its time
    /// has already come today, otherwise yesterday. Either way nothing is logged for the
    /// part of today that is already behind it, and no earlier day is filled in.
    static func startingLastLoggedDay(minuteOfDay: Int, now: Date, calendar: Calendar) -> RepeatingDay {
        let today = RepeatingDay(now, calendar: calendar)
        let timeHasCome = self.minuteOfDay(of: now, calendar: calendar) >= clampedMinuteOfDay(minuteOfDay)
        return timeHasCome ? today : today.adding(days: -1)
    }

    /// The id of the diary entry `foodID` logs on `day`: always the same for the same
    /// food and day, so a day can be recognized as already logged.
    static func entryID(foodID: UUID, day: RepeatingDay) -> UUID {
        var hasher = SHA256()
        hasher.update(data: Data("fudai.repeating-food.entry".utf8))
        withUnsafeBytes(of: foodID.uuid) { hasher.update(bufferPointer: $0) }
        hasher.update(data: Data(day.isoString.utf8))
        var bytes = Array(hasher.finalize().prefix(16))
        bytes[6] = (bytes[6] & 0x0F) | 0x80 // version 8: an id built from a name
        bytes[8] = (bytes[8] & 0x3F) | 0x80 // RFC 9562 variant
        return UUID(uuid: (
            bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
            bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15]
        ))
    }

    /// The copy of a logged food a repeating food keeps, photos included.
    static func template(from entry: FoodEntry, id: UUID, mealType: MealType) -> FoodEntry {
        copy(entry, id: id, timestamp: entry.timestamp, mealType: mealType)
    }

    /// The diary entry `food` logs on `day`, marked as logged by `food` so it stays linked
    /// to it if an edit later moves it to another day.
    static func entry(for food: RepeatingFood, on day: RepeatingDay, calendar: Calendar) -> FoodEntry {
        var entry = copy(
            food.food,
            id: entryID(foodID: food.id, day: day),
            timestamp: day.date(atMinuteOfDay: food.minuteOfDay, calendar: calendar),
            mealType: food.food.mealType
        )
        entry.repeatingFoodID = food.id
        return entry
    }

    /// Older automatic entries have a version 8 ID but no stored schedule link.
    static func mayBeLegacyEntry(_ entry: FoodEntry) -> Bool {
        entry.repeatingFoodID == nil && (entry.id.uuid.6 >> 4) == 0x8
    }

    /// What one food has to log, oldest day first.
    struct Plan {
        struct Step {
            let day: RepeatingDay
            /// Nil when that day's entry is already in the diary.
            let entry: FoodEntry?
        }

        /// The last-logged day before the first step. It is later than the food's own
        /// when the days in between are too old to fill in.
        var lastLoggedDay: RepeatingDay
        var steps: [Step]
    }

    /// For each day after the food's last-logged day up to today: the day must be one of
    /// its weekdays and not skipped, and today counts only once its time has come.
    static func plan(
        for food: RepeatingFood,
        existingEntryIDs: Set<UUID>,
        now: Date,
        calendar: Calendar
    ) -> Plan {
        var plan = Plan(lastLoggedDay: food.lastLoggedDay, steps: [])
        guard !food.isPaused else { return plan }
        let today = RepeatingDay(now, calendar: calendar)
        let dayBeforeOldest = today.adding(days: -catchUpLimitDays - 1)
        if plan.lastLoggedDay < dayBeforeOldest { plan.lastLoggedDay = dayBeforeOldest }
        guard plan.lastLoggedDay < today else { return plan }

        let minuteNow = minuteOfDay(of: now, calendar: calendar)
        var day = plan.lastLoggedDay.adding(days: 1)
        while day <= today {
            if food.weekdays.contains(day.isoWeekday), !food.skippedDays.contains(day) {
                if day == today, minuteNow < food.minuteOfDay { break }
                let alreadyLogged = existingEntryIDs.contains(entryID(foodID: food.id, day: day))
                plan.steps.append(Plan.Step(
                    day: day,
                    entry: alreadyLogged ? nil : entry(for: food, on: day, calendar: calendar)
                ))
            }
            day = day.adding(days: 1)
        }
        return plan
    }

    /// Logs everything that is due. `add` saves one entry and says whether it was saved;
    /// when it refuses, that food stops there and tries again next time. Each food's
    /// last-logged day moves only as far as its entries were saved, so running this
    /// again adds nothing.
    @discardableResult
    static func logDue(
        _ foods: inout [RepeatingFood],
        existingEntryIDs: Set<UUID>,
        now: Date,
        calendar: Calendar,
        add: (FoodEntry) -> Bool
    ) -> (added: Int, changed: Bool) {
        var added = 0
        var changed = false
        for index in foods.indices {
            let plan = plan(for: foods[index], existingEntryIDs: existingEntryIDs, now: now, calendar: calendar)
            var lastLoggedDay = plan.lastLoggedDay
            for step in plan.steps {
                if let entry = step.entry {
                    guard add(entry) else { break }
                    added += 1
                }
                lastLoggedDay = step.day
            }
            guard lastLoggedDay != foods[index].lastLoggedDay else { continue }
            foods[index].lastLoggedDay = lastLoggedDay
            // A skipped day that is now behind the last-logged day can never be logged.
            foods[index].skippedDays = foods[index].skippedDays.filter { $0 > lastLoggedDay }
            changed = true
        }
        return (added, changed)
    }

    /// The next day `food` would be logged on whose time is still ahead: today only before
    /// its time. A day whose time has passed unlogged, as during a fast, is already due:
    /// `logDue` adds it later, so it is never the day skipped.
    static func nextOccurrence(for food: RepeatingFood, now: Date, calendar: Calendar) -> RepeatingDay? {
        let today = RepeatingDay(now, calendar: calendar)
        var day = max(today, food.lastLoggedDay.adding(days: 1))
        if day == today, minuteOfDay(of: now, calendar: calendar) >= food.minuteOfDay { day = today.adding(days: 1) }
        // A year is far more than any run of skipped days the app can create.
        for _ in 0..<366 {
            if food.weekdays.contains(day.isoWeekday), !food.skippedDays.contains(day) { return day }
            day = day.adding(days: 1)
        }
        return nil
    }

    /// The skipped day still ahead, for "Skips Tue, Dec 16".
    static func upcomingSkippedDay(for food: RepeatingFood, now: Date, calendar: Calendar) -> RepeatingDay? {
        let today = RepeatingDay(now, calendar: calendar)
        return food.skippedDays
            .filter { $0 >= today && $0 > food.lastLoggedDay && food.weekdays.contains($0.isoWeekday) }
            .min()
    }

    /// Every stored field of `source` under a new id and time, using the same photo files.
    private static func copy(_ source: FoodEntry, id: UUID, timestamp: Date, mealType: MealType) -> FoodEntry {
        FoodEntry(
            id: id,
            name: source.name,
            calories: source.calories,
            protein: source.protein,
            carbs: source.carbs,
            fat: source.fat,
            timestamp: timestamp,
            imageData: source.imageData,
            imageFilename: source.imageFilename,
            additionalImageData: source.additionalImageData,
            additionalImageFilenames: source.additionalImageFilenames,
            emoji: source.emoji,
            source: source.source,
            mealType: mealType,
            sugar: source.sugar,
            addedSugar: source.addedSugar,
            fiber: source.fiber,
            saturatedFat: source.saturatedFat,
            monounsaturatedFat: source.monounsaturatedFat,
            polyunsaturatedFat: source.polyunsaturatedFat,
            cholesterol: source.cholesterol,
            caffeine: source.caffeine,
            supplementalNutrients: source.supplementalNutrients,
            sodium: source.sodium,
            potassium: source.potassium,
            transFat: source.transFat,
            calcium: source.calcium,
            iron: source.iron,
            magnesium: source.magnesium,
            zinc: source.zinc,
            vitaminA: source.vitaminA,
            vitaminC: source.vitaminC,
            vitaminD: source.vitaminD,
            vitaminB12: source.vitaminB12,
            vitaminE: source.vitaminE,
            vitaminK: source.vitaminK,
            folate: source.folate,
            omega3: source.omega3,
            servingSizeGrams: source.servingSizeGrams,
            servingUnitOptions: source.servingUnitOptions,
            selectedServingUnit: source.selectedServingUnit,
            selectedServingQuantity: source.selectedServingQuantity,
            customNote: source.customNote,
            progressiveMeal: source.progressiveMeal,
            ingredients: source.ingredients,
            productMetadata: source.productMetadata,
            aiAllergens: source.aiAllergens
        )
    }
}
