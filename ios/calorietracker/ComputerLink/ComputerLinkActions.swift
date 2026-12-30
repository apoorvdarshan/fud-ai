import Foundation
import UIKit

/// What a connected computer can do in the app. Actions the voice assistant already has run
/// through its executor; the ones only a computer has are here.
@MainActor
final class ComputerLinkActions {
    /// Shows the person what is about to change. The second value is true for a delete.
    typealias Ask = (String, Bool) async -> ComputerLinkAnswer
    typealias Result = [String: Any]

    private let stores: VoiceAssistantStores
    private let measurements: BodyMeasurementStore
    private let catalog: ComputerLinkCatalog
    private let defaults: UserDefaults
    private let workoutDiaryEnabled: () -> Bool
    /// Water or fasting tracking was switched, by its key.
    private let trackingChanged: (String, Bool) -> Void
    private let now: () -> Date
    private let calendar: Calendar
    private let host: ComputerLinkHost
    private let cards = VoiceAssistantCardStore()
    private let executor: VoiceAssistantToolExecutor

    private static let maximumListed = 200
    private static let kilogramsFormat = "%.1f kg", poundsFormat = "%.1f lbs"

    init(
        stores: VoiceAssistantStores,
        measurements: BodyMeasurementStore,
        catalog: ComputerLinkCatalog = .bundled,
        defaults: UserDefaults = .standard,
        workoutDiaryEnabled: @escaping () -> Bool,
        trackingChanged: @escaping (String, Bool) -> Void = { _, _ in },
        now: @escaping () -> Date = Date.init,
        calendar: Calendar = .autoupdatingCurrent
    ) {
        self.stores = stores
        self.measurements = measurements
        self.catalog = catalog
        self.defaults = defaults
        self.workoutDiaryEnabled = workoutDiaryEnabled
        self.trackingChanged = trackingChanged
        self.now = now
        self.calendar = calendar
        host = ComputerLinkHost(now: now)
        // The phone asks by the computer catalog's rules, not by the voice assistant's settings.
        let asking = Set(catalog.tools.filter(\.asks).map(\.name))
        let specs = VoiceAssistantToolCatalog.bundled.map { spec in
            VoiceAssistantToolSpec(
                name: spec.name, description: spec.description, effect: spec.effect,
                confirm: asking.contains(spec.name) ? .always : .never,
                requiresWorkoutDiary: false, parametersJSON: spec.parametersJSON
            )
        }
        executor = VoiceAssistantToolExecutor(
            specs: specs, stores: stores, appDefaults: defaults, cards: cards,
            workoutDiaryEnabled: true, host: host, now: now, calendar: calendar
        )
    }

    var availableTools: [ComputerLinkCatalog.Tool] {
        let hasWorkouts = workoutDiaryEnabled()
        return catalog.tools.filter { hasWorkouts || !$0.needsWorkoutDiary }
    }

    func run(_ name: String, _ arguments: [String: Any], ask: Ask) async -> Result {
        guard let tool = catalog.tools.first(where: { $0.name == name }) else { return failure(.unsupported, "Unknown tool \(name).") }
        guard !tool.needsWorkoutDiary || workoutDiaryEnabled() else {
            return failure(.workoutDiaryOff, "The workout diary is turned off.")
        }
        var arguments = arguments.filter { !($0.value is NSNull) }
        // Only a tap on the phone confirms anything.
        arguments["user_confirmed"] = nil
        switch name {
        case "log_meal": return logMeal(arguments)
        case "log_saved_food": return await execute("log_food", arguments, ask)
        case "update_food_entry": return await updateFood(arguments, ask)
        case "favorite_food": return favoriteFood(arguments)
        case "log_measurement": return logMeasurement(arguments)
        case "log_workout": return logWorkout(arguments)
        case "list_entries": return listEntries(arguments)
        case "delete_entry": return await deleteEntry(arguments, ask)
        case "get_settings": return await settings(ask)
        case "update_setting": return await updateSetting(arguments, ask)
        case "update_profile": return await updateProfile(arguments, ask)
        default: return await execute(name, arguments, ask)
        }
    }

    /// A change the person already agreed to in ChatGPT, so nothing asks again. What it adds gets
    /// the ids it brought, and is skipped when the diary has them. Food is saved during a fast too:
    /// ChatGPT has said that it was.
    func runAgreed(_ name: String, _ arguments: [String: Any]) async -> Result {
        let given = arguments.filter { !($0.value is NSNull) }
        switch name {
        case "log_meal":
            let ids = (given["entry_ids"] as? [String] ?? []).compactMap(UUID.init(uuidString:))
            guard !ids.isEmpty, ids.count == (given["foods"] as? [Any])?.count, Set(ids).count == ids.count else {
                return failure(.invalidArguments, "Give one entry_id for each food.")
            }
            return logMeal(given, agreedIDs: ids)
        case "log_water": return logWater(given)
        case "update_food_entry", "delete_food_entry": return await run(name, given) { _, _ in .allowed }
        default: return failure(.unsupported, "ChatGPT can't use \(name).")
        }
    }

    // MARK: - Asking

    private func execute(_ name: String, _ arguments: Result, _ ask: Ask) async -> Result {
        let result = await executor.execute(name: name, arguments: arguments)
        guard result["error"] as? String == VoiceAssistantToolExecutor.ErrorCode.confirmationRequired.rawValue,
              let card = cards.cards.last(where: \.isConfirmation), case .confirmation(let pending) = card.content else { return result }
        if let refusal = await refusal(pending.text, name.hasPrefix("delete"), ask) {
            _ = executor.cancel(cardID: card.id)
            return refusal
        }
        var confirmed = arguments
        confirmed["user_confirmed"] = true
        return await executor.execute(name: name, arguments: confirmed)
    }

    /// Nil when the person allowed it.
    private func refusal(_ text: String, _ isDelete: Bool, _ ask: Ask) async -> Result? {
        switch await ask(text, isDelete) {
        case .allowed: nil
        case .declined: ["ok": false, "error": "declined", "message": "The user chose Don't Allow on the phone. Nothing changed."]
        case .noAnswer: failure(.timeout, "Nobody answered on the phone in time. Nothing changed.")
        }
    }

    // MARK: - Food

    private func logMeal(_ arguments: Result, agreedIDs: [UUID]? = nil) -> Result {
        guard let foods = arguments["foods"] as? [Result], (1...20).contains(foods.count) else {
            return failure(.invalidArguments, "Give 1 to 20 foods.")
        }
        guard arguments["meal"] == nil || VoiceAssistantParsing.mealType(arguments["meal"]) != nil else {
            return failure(.invalidArguments, "meal must be breakfast, lunch, dinner or snack.")
        }
        guard let day = try? VoiceAssistantParsing.diaryDay(arguments["date"], now: now(), calendar: calendar)
                ?? DiaryDay.today(now: now(), calendar: calendar),
              let time = try? Optional(VoiceAssistantParsing.time(arguments["time"])) else {
            return failure(.invalidArguments, "date must be yyyy-MM-dd and time HH:mm (24-hour).")
        }
        let timestamp = VoiceAssistantParsing.diaryLogDate(day: day, time: time, defaultDay: day, now: now(), calendar: calendar)
        guard MealPlanning.canOpen(timestamp, now: now(), calendar: calendar) else {
            return failure(.invalidArguments, "Food can be planned up to \(MealPlanning.daysAhead) days after today.")
        }
        guard agreedIDs != nil || MealPlanning.isPlanned(timestamp, now: now(), calendar: calendar) || stores.fasting.activeSession == nil else {
            return failure(.unsupported, "A fast is running. End the fast before logging food.")
        }
        let meal = VoiceAssistantParsing.mealType(arguments["meal"])
            ?? MealScheduleSettings.mealType(for: DiaryDay.clock(for: timestamp, now: now(), calendar: calendar))

        // Every food is checked before the first one is saved.
        var entries: [FoodEntry] = []
        for (index, food) in foods.enumerated() {
            switch entry(from: food, id: agreedIDs?[index] ?? UUID(), at: timestamp, meal: meal) {
            case .success(let entry): entries.append(entry)
            case .failure(let problem): return failure(.invalidArguments, "Food \(index + 1): \(problem.message)")
            }
        }
        var saved: [String] = []
        for entry in entries where agreedIDs == nil || self.food(entry.id.uuidString) == nil {
            guard stores.food.addEntry(entry, evenDuringFast: agreedIDs != nil) else {
                return VoiceAssistantToolExecutor.failure(
                    .unsupported, "Saved \(saved.count) of \(entries.count) foods, then saving stopped.", extra: ["entry_ids": saved]
                )
            }
            saved.append(entry.id.uuidString)
        }
        return ["ok": true, "entry_ids": saved, "meal": meal.rawValue, "date": iso(timestamp), "day_totals": totals(on: timestamp)]
    }

    private struct Problem: Error { let message: String }

    private func entry(from food: Result, id: UUID, at timestamp: Date, meal: MealType) -> Swift.Result<FoodEntry, Problem> {
        guard let name = VoiceAssistantParsing.string(food["name"]) else { return .failure(.init(message: "name is required.")) }
        guard let calories = VoiceAssistantParsing.number(food["calories"]), (0...10_000).contains(calories) else {
            return .failure(.init(message: "calories must be between 0 and 10,000."))
        }
        var shared: Result = ["name": String(name.prefix(120)), "calories": Int(calories.rounded())]
        for (key, field) in [("protein_g", "protein"), ("carbs_g", "carbs"), ("fat_g", "fat")] {
            guard let grams = VoiceAssistantParsing.number(food[key]), (0...1_000).contains(grams) else {
                return .failure(.init(message: "\(key) must be between 0 and 1,000."))
            }
            shared[field] = grams
        }
        if let value = food["grams"], !(value is NSNull) {
            guard let grams = VoiceAssistantParsing.number(value), grams > 0, grams <= 10_000 else {
                return .failure(.init(message: "grams must be between 0 and 10,000."))
            }
            shared["servingSizeGrams"] = grams
        }
        if let emoji = VoiceAssistantParsing.string(food["emoji"]), emoji.count == 1 { shared["emoji"] = emoji }
        switch nutrients(food["nutrients"]) {
        case .success(let values):
            shared.merge(values.fields) { _, new in new }
            shared["supplementalNutrients"] = values.supplemental
        case .failure(let problem): return .failure(problem)
        }
        guard let entry = MealShare.entry(from: shared) else { return .failure(.init(message: "it couldn't be read.")) }
        return .success(entry.duplicatedForLogging(id: id, at: timestamp, mealType: meal))
    }

    private func nutrients(_ value: Any?) -> Swift.Result<(fields: [String: Double], supplemental: [String: Double]), Problem> {
        var fields: [String: Double] = [:], supplemental: [String: Double] = [:]
        for (key, value) in value as? Result ?? [:] where !(value is NSNull) {
            guard let amount = VoiceAssistantParsing.number(value), (0...100_000).contains(amount) else {
                return .failure(.init(message: "\(key) must be a number from 0 to 100,000."))
            }
            if catalog.nutrients.contains(key) { fields[key] = amount }
            else if catalog.supplementalNutrients.contains(key) { supplemental[key] = amount }
            else { return .failure(.init(message: "\(key) isn't a nutrient Fud AI keeps.")) }
        }
        return .success((fields, supplemental))
    }

    private static let nutrientFields: [String: WritableKeyPath<FoodEntry, Double?>] = [
        "fiber": \.fiber, "sugar": \.sugar, "addedSugar": \.addedSugar, "saturatedFat": \.saturatedFat,
        "monounsaturatedFat": \.monounsaturatedFat, "polyunsaturatedFat": \.polyunsaturatedFat, "transFat": \.transFat,
        "omega3": \.omega3, "cholesterol": \.cholesterol, "sodium": \.sodium, "potassium": \.potassium, "calcium": \.calcium,
        "iron": \.iron, "magnesium": \.magnesium, "zinc": \.zinc, "vitaminA": \.vitaminA, "vitaminC": \.vitaminC,
        "vitaminD": \.vitaminD, "vitaminE": \.vitaminE, "vitaminK": \.vitaminK, "vitaminB12": \.vitaminB12,
        "folate": \.folate, "caffeine": \.caffeine,
    ]
    static var nutrientFieldNames: Set<String> { Set(nutrientFields.keys) }

    private func updateFood(_ arguments: Result, _ ask: Ask) async -> Result {
        guard food(arguments["entry_id"]) != nil else { return failure(.notFound, "No logged food has that entry_id.") }
        let values: (fields: [String: Double], supplemental: [String: Double])
        switch nutrients(arguments["nutrients"]) {
        case .success(let read): values = read
        case .failure(let problem): return failure(.invalidArguments, problem.message)
        }
        var others = arguments
        others["nutrients"] = nil
        guard !values.fields.isEmpty || !values.supplemental.isEmpty else { return await execute("update_food_entry", others, ask) }
        var result: Result = ["ok": true]
        if others.count > 1 {
            result = await execute("update_food_entry", others, ask)
            guard result["ok"] as? Bool == true else { return result }
        }
        guard var entry = food(arguments["entry_id"]) else { return failure(.notFound, "No logged food has that entry_id.") }
        for (key, amount) in values.fields {
            if let field = Self.nutrientFields[key] { entry[keyPath: field] = amount }
        }
        entry.supplementalNutrients.merge(values.supplemental) { _, new in new }
        guard stores.food.updateEntry(entry) else { return failure(.unsupported, "The nutrients couldn't be saved.") }
        result["updated_nutrients"] = (Array(values.fields.keys) + Array(values.supplemental.keys)).sorted()
        return result
    }

    private func favoriteFood(_ arguments: Result) -> Result {
        guard let entry = food(arguments["entry_id"]) else { return failure(.notFound, "No logged food has that entry_id.") }
        let wanted = VoiceAssistantParsing.bool(arguments["favorite"]) ?? true
        if stores.food.isFavorite(entry) != wanted { stores.food.toggleFavorite(entry) }
        return ["ok": true, "name": entry.name, "favorite": wanted]
    }

    private func food(_ id: Any?) -> FoodEntry? {
        guard let id = VoiceAssistantParsing.string(id).flatMap(UUID.init(uuidString:)) else { return nil }
        return stores.food.entries.first { $0.id == id }
    }

    private func logWater(_ arguments: Result) -> Result {
        guard let id = VoiceAssistantParsing.string(arguments["entry_id"]).flatMap(UUID.init(uuidString:)),
              let amount = VoiceAssistantParsing.number(arguments["amount"]),
              let unit = VoiceAssistantParsing.string(arguments["unit"]),
              let milliliters = VoiceAssistantParsing.milliliters(amount: amount, unit: unit), milliliters <= 10_000 else {
            return failure(.invalidArguments, "Give an entry_id and a positive amount with unit ml, l, oz, cup or glass (up to 10 liters).")
        }
        guard let day = try? VoiceAssistantParsing.diaryDay(arguments["date"], now: now(), calendar: calendar)
                ?? DiaryDay.today(now: now(), calendar: calendar),
              let time = try? Optional(VoiceAssistantParsing.time(arguments["time"])) else {
            return failure(.invalidArguments, "date must be yyyy-MM-dd and time HH:mm (24-hour).")
        }
        let date = VoiceAssistantParsing.diaryLogDate(day: day, time: time, defaultDay: day, now: now(), calendar: calendar)
        guard !MealPlanning.isPlannedDay(date, now: now(), calendar: calendar) else {
            return failure(.invalidArguments, "Water can't be logged on a future day; only food can be planned.")
        }
        let isNew = !stores.water.entries.contains { $0.id == id }
        guard stores.water.add(id: id, milliliters: milliliters, on: date) != nil else {
            return failure(.unsupported, "The water log couldn't be saved.")
        }
        return ["ok": true, "entry_ids": isNew ? [id.uuidString] : [], "milliliters": milliliters]
    }

    private func totals(on day: Date) -> Result {
        [
            "calories": stores.food.calories(for: day),
            "protein_g": VoiceAssistantFoodBuilder.rounded(stores.food.protein(for: day)),
            "carbs_g": VoiceAssistantFoodBuilder.rounded(stores.food.carbs(for: day)),
            "fat_g": VoiceAssistantFoodBuilder.rounded(stores.food.fat(for: day)),
            "calorie_goal": stores.profile().effectiveCalories,
        ]
    }

    // MARK: - Body and workouts

    private func logMeasurement(_ arguments: Result) -> Result {
        guard let site = VoiceAssistantParsing.string(arguments["site"]).flatMap(BodyMeasurement.Site.init(rawValue:)) else {
            return failure(.invalidArguments, "Unknown site.")
        }
        guard let value = VoiceAssistantParsing.number(arguments["value"]), let unit = arguments["unit"] as? String, ["cm", "in"].contains(unit),
              case let centimeters = unit == "in" ? value * 2.54 : value, (10...250).contains(centimeters) else {
            return failure(.invalidArguments, "Give a value from 10 to 250 cm with unit cm or in.")
        }
        guard let date = loggingDate(arguments["date"]) else { return Self.badPastDate }
        if calendar.isDate(date, inSameDayAs: now()) {
            measurements.setValue(site, cm: centimeters)
        } else {
            measurements.addEntry(BodyMeasurement(date: date).setting(site, to: centimeters))
        }
        return ["ok": true, "site": site.rawValue, "cm": VoiceAssistantFoodBuilder.rounded(centimeters), "date": iso(date)]
    }

    private func logWorkout(_ arguments: Result) -> Result {
        guard let exercises = arguments["exercises"] as? [Result], !exercises.isEmpty else {
            return failure(.invalidArguments, "Give at least one exercise.")
        }
        guard let date = loggingDate(arguments["date"]) else { return Self.badPastDate }
        let rows = exercises.map { exercise -> Result in
            var row = exercise.filter { !($0.value is NSNull) }
            row["exercise_id"] = row.removeValue(forKey: "catalog_id")
            row["unit"] = row["unit"] ?? "kg"
            row["sets"] = row["sets"] ?? [Result]()
            return row
        }
        let library = stores.workouts.exerciseLibrary.exercises
        do {
            let text = LiveJSON.string(["date": StrengthWorkoutStore.dateKey(for: date), "exercises": rows])
            let draft = try WorkoutTextDraft.parse(text, library: library, today: now())
            try stores.workouts.addTextWorkout(draft, library: library)
            return ["ok": true, "date": draft.date, "exercises": draft.exercises.map(\.name)]
        } catch let question as WorkoutClarification {
            return failure(.invalidArguments, question.question)
        } catch {
            return failure(.invalidArguments, error.localizedDescription)
        }
    }

    private static var badPastDate: Result {
        VoiceAssistantToolExecutor.failure(.invalidArguments, "date must be yyyy-MM-dd, today or earlier.")
    }

    /// Today or an earlier day; nil for a later or unreadable one.
    private func loggingDate(_ value: Any?) -> Date? {
        guard let day = try? VoiceAssistantParsing.day(value, now: now(), calendar: calendar) ?? now(), day <= now() else { return nil }
        return VoiceAssistantParsing.logDate(day: day, time: nil, defaultDay: day, now: now(), calendar: calendar)
    }

    // MARK: - Lists and deletes

    private struct Listed {
        let id: String
        let date: Date
        let values: Result
        /// What the person sees before it is deleted.
        let title: String
        let delete: () -> Void
    }

    private func entries(_ kind: String) -> [Listed]? {
        let metric = usesKilograms
        switch kind {
        case "water":
            let unit = defaults.string(forKey: WaterSettings.unitKey).flatMap(WaterUnit.init(rawValue:)) ?? .defaultUnit
            return stores.water.entries.map { entry in
                Listed(id: entry.id.uuidString, date: entry.date, values: ["ml": entry.milliliters],
                       title: "\(String(localized: "Water")) · \(unit.formatted(milliliters: entry.milliliters))") { [stores] in stores.water.delete(id: entry.id) }
            }
        case "weight":
            return stores.weight.entries.map { entry in
                Listed(id: entry.id.uuidString, date: entry.date, values: ["kg": VoiceAssistantFoodBuilder.rounded(entry.weightKg)],
                       title: "\(String(localized: "Weight")) · \(weight(entry.weightKg, metric: metric))") { [stores] in stores.weight.deleteEntry(entry) }
            }
        case "body_fat":
            return stores.bodyFat.entries.map { entry in
                let percent = VoiceAssistantFoodBuilder.rounded(entry.bodyFatFraction * 100)
                return Listed(id: entry.id.uuidString, date: entry.date, values: ["percent": percent],
                              title: "\(String(localized: "Body Fat")) · \(MacroValueFormatter.string(percent))%") { [stores] in stores.bodyFat.deleteEntry(entry) }
            }
        case "measurement":
            return measurements.entries.map { entry in
                let sites = BodyMeasurement.Site.allCases.filter { entry.value(for: $0) != nil }
                let values = Dictionary(uniqueKeysWithValues: sites.map { ("\($0.rawValue)_cm", VoiceAssistantFoodBuilder.rounded(entry.value(for: $0) ?? 0)) })
                return Listed(id: entry.id.uuidString, date: entry.date, values: values,
                              title: sites.map(\.label).formatted()) { [measurements] in measurements.deleteEntry(entry) }
            }
        case "fast":
            return stores.fasting.sessions.map { session in
                let hours = VoiceAssistantFoodBuilder.rounded(session.duration(at: now()) / 3600)
                return Listed(id: session.id.uuidString, date: session.startedAt,
                              values: ["hours": hours, "goal_hours": Double(session.goalMinutes) / 60, "running": session.isActive],
                              title: "\(String(localized: "Fasting")) · \(FastingDurationFormatter.compact(seconds: session.duration(at: now())))") { [stores] in
                    stores.fasting.delete(id: session.id)
                }
            }
        case "workout_exercise":
            return stores.workouts.dayPlans.keys.compactMap { StrengthWorkoutStore.date(for: $0, calendar: calendar) }.flatMap { day in
                stores.workouts.exercises(for: day).map { exercise in
                    Listed(id: exercise.id.uuidString, date: day, values: ["name": exercise.name, "sets": exercise.sets.count],
                           title: exercise.name) { [stores] in stores.workouts.removeExercise(exercise.id, on: day) }
                }
            }
        default: return nil
        }
    }

    private func listEntries(_ arguments: Result) -> Result {
        guard let kind = arguments["kind"] as? String, let all = available(kind) else { return failure(.invalidArguments, "Unknown kind.") }
        guard let from = try? VoiceAssistantParsing.day(arguments["from"], now: now(), calendar: calendar),
              let to = try? VoiceAssistantParsing.day(arguments["to"], now: now(), calendar: calendar), from <= to,
              let end = calendar.date(byAdding: .day, value: 1, to: to) else {
            return failure(.invalidArguments, "from and to must be yyyy-MM-dd, with from first.")
        }
        let found = all.filter { $0.date >= from && $0.date < end }.sorted { $0.date > $1.date }
        return ["ok": true, "kind": kind, "count": found.count, "entries": found.prefix(Self.maximumListed).map { entry in
            var row = entry.values
            row["entry_id"] = entry.id
            row["date"] = iso(entry.date)
            if kind != "workout_exercise" { row["time"] = VoiceAssistantParsing.clockTime(entry.date, calendar: calendar) }
            return row
        }]
    }

    private func deleteEntry(_ arguments: Result, _ ask: Ask) async -> Result {
        guard let kind = arguments["kind"] as? String, let all = available(kind) else { return failure(.invalidArguments, "Unknown kind.") }
        let id = VoiceAssistantParsing.string(arguments["entry_id"])?.uppercased()
        guard let entry = all.first(where: { $0.id == id }) else { return failure(.notFound, "No \(kind) entry has that entry_id.") }
        let day = entry.date.formatted(date: .abbreviated, time: .omitted)
        let text = String(localized: "Delete \(entry.title) · \(day)", table: "ComputerLink", comment: "What is deleted, then its date")
        if let refusal = await refusal(text, true, ask) { return refusal }
        entry.delete()
        guard available(kind)?.contains(where: { $0.id == id }) != true else { return failure(.unsupported, "It couldn't be deleted.") }
        return ["ok": true, "deleted_entry_id": entry.id]
    }

    private func available(_ kind: String) -> [Listed]? {
        kind == "workout_exercise" && !workoutDiaryEnabled() ? nil : entries(kind)
    }

    // MARK: - Settings and profile

    private static let ownKeys = ["water_tracking", "fasting_tracking", "energy_unit"]

    private func settings(_ ask: Ask) async -> Result {
        var result = await execute("get_settings", [:], ask)
        var values = (result["settings"] as? Result ?? [:]).filter { !$0.key.hasPrefix("assistant_") }
        values["water_tracking"] = defaults.bool(forKey: WaterSettings.enabledKey)
        values["fasting_tracking"] = defaults.bool(forKey: FastingSettings.enabledKey)
        values["energy_unit"] = EnergyUnit.current(in: defaults).rawValue
        result["settings"] = values
        result["voices"] = nil
        let profile = stores.profile()
        var person: Result = [
            "goal": profile.goal.rawValue, "activity_level": profile.activityLevel.rawValue,
            "height_cm": VoiceAssistantFoodBuilder.rounded(profile.heightCm), "weight_kg": VoiceAssistantFoodBuilder.rounded(profile.weightKg),
            "birthday": iso(profile.birthday), "sex": profile.gender.rawValue,
        ]
        person["name"] = profile.name
        person["goal_weight_kg"] = profile.goalWeightKg.map(VoiceAssistantFoodBuilder.rounded)
        person["weekly_change_kg"] = profile.weeklyChangeKg
        person["goal_body_fat_percent"] = profile.goalBodyFatPercentage.map { VoiceAssistantFoodBuilder.rounded($0 * 100) }
        result["profile"] = person
        return result
    }

    private func updateSetting(_ arguments: Result, _ ask: Ask) async -> Result {
        guard let key = arguments["key"] as? String, Self.ownKeys.contains(key) else {
            guard (arguments["key"] as? String)?.hasPrefix("assistant_") != true else {
                return failure(.unsupported, "That setting can't be changed from a computer.")
            }
            return await execute("update_setting", arguments, ask)
        }
        if key == "energy_unit" {
            guard let unit = VoiceAssistantParsing.string(arguments["value"]).flatMap({ EnergyUnit(rawValue: $0.lowercased()) }) else {
                return failure(.invalidArguments, "energy_unit must be kcal or kj.")
            }
            if let refusal = await refusal(change(String(localized: "Energy Unit"), unit.symbol), false, ask) { return refusal }
            defaults.set(unit.rawValue, forKey: EnergyUnit.storageKey)
            return ["ok": true, "key": key, "value": unit.rawValue]
        }
        guard let on = VoiceAssistantParsing.bool(arguments["value"]) else { return failure(.invalidArguments, "\(key) needs true or false.") }
        let isWater = key == "water_tracking"
        let title = isWater ? String(localized: "Water Tracking") : String(localized: "Fasting Tracking")
        if let refusal = await refusal(change(title, on ? String(localized: "On") : String(localized: "Off")), false, ask) { return refusal }
        let storageKey = isWater ? WaterSettings.enabledKey : FastingSettings.enabledKey
        defaults.set(on, forKey: storageKey)
        trackingChanged(storageKey, on)
        return ["ok": true, "key": key, "value": on]
    }

    private func change(_ name: String, _ value: String) -> String { String(localized: "Change \(name) to \(value)") }

    /// The same rules as Settings: an impossible goal weight is refused, and one that no longer
    /// fits a new goal is cleared.
    private func updateProfile(_ arguments: Result, _ ask: Ask) async -> Result {
        let field = arguments["field"] as? String ?? ""
        let text = VoiceAssistantParsing.string(arguments["value"]) ?? ""
        let number = VoiceAssistantParsing.number(arguments["value"])
        let current = stores.profile()
        let title: String, shown: String
        let apply: (inout UserProfile) -> Void
        switch field {
        case "name":
            guard !text.isEmpty, text.count <= 60 else { return failure(.invalidArguments, "name must have 1 to 60 characters.") }
            (title, shown) = (String(localized: "Your Name", table: "ComputerLink"), text)
            apply = { $0.name = text }
        case "goal":
            guard let goal = WeightGoal(rawValue: text.lowercased()) else { return failure(.invalidArguments, "goal must be lose, maintain or gain.") }
            (title, shown) = (String(localized: "Weight Goal"), goal.displayName)
            apply = { profile in
                profile.goal = goal
                if goal == .maintain {
                    profile.weeklyChangeKg = nil
                    profile.goalWeightKg = nil
                } else {
                    profile.weeklyChangeKg = profile.weeklyChangeKg ?? 0.5
                    if let target = profile.goalWeightKg, !Self.fits(target, goal, profile.weightKg) { profile.goalWeightKg = nil }
                }
            }
        case "goal_weight_kg":
            guard current.goal != .maintain else { return failure(.unsupported, "The goal is to maintain. Change goal to lose or gain first.") }
            guard let number, (20...500).contains(number), Self.fits(number, current.goal, current.weightKg) else {
                return failure(.invalidArguments, "goal_weight_kg must be \(current.goal == .lose ? "below" : "above") the current weight of \(String(format: "%.1f", current.weightKg)) kg.")
            }
            (title, shown) = (String(localized: "Goal Weight"), weight(number, metric: usesKilograms))
            apply = { $0.goalWeightKg = number }
        case "weekly_change_kg":
            guard current.goal != .maintain else { return failure(.unsupported, "The goal is to maintain. Change goal to lose or gain first.") }
            guard let number, [0.25, 0.5, 1].contains(number) else { return failure(.invalidArguments, "weekly_change_kg must be 0.25, 0.5 or 1.") }
            (title, shown) = (String(localized: "Weekly Change"), WeightDisplayFormatter.weeklyChange(kilograms: number, useMetric: usesKilograms))
            apply = { $0.weeklyChangeKg = number }
        case "activity_level":
            guard let level = ActivityLevel.allCases.first(where: { $0.rawValue.caseInsensitiveCompare(text) == .orderedSame }) else {
                return failure(.invalidArguments, "activity_level must be one of \(ActivityLevel.allCases.map(\.rawValue).joined(separator: ", ")).")
            }
            (title, shown) = (String(localized: "Activity Level"), level.displayName)
            apply = { $0.activityLevel = level }
        case "height_cm":
            guard let number, (100...250).contains(number) else { return failure(.invalidArguments, "height_cm must be between 100 and 250.") }
            (title, shown) = (String(localized: "Height"), "\(Int(number.rounded())) cm")
            apply = { $0.heightCm = number }
        case "birthday":
            guard let day = try? VoiceAssistantParsing.day(text, now: now(), calendar: calendar),
                  let years = calendar.dateComponents([.year], from: day, to: now()).year, (1...120).contains(years) else {
                return failure(.invalidArguments, "birthday must be yyyy-MM-dd.")
            }
            (title, shown) = (String(localized: "Birthday"), day.formatted(date: .long, time: .omitted))
            apply = { $0.birthday = day }
        case "sex":
            guard let sex = Gender.choices.first(where: { $0.rawValue == text.lowercased() }) else { return failure(.invalidArguments, "sex must be male or female.") }
            (title, shown) = (String(localized: "Sex"), sex.displayName)
            apply = { $0.gender = sex }
        case "goal_body_fat_percent":
            guard current.bodyFatPercentage != nil else { return failure(.unsupported, "Log a body fat percentage first.") }
            guard let number, (2...75).contains(number) else { return failure(.invalidArguments, "goal_body_fat_percent must be between 2 and 75.") }
            (title, shown) = (String(localized: "Goal Body Fat"), "\(MacroValueFormatter.string(number))%")
            apply = { $0.goalBodyFatPercentage = number / 100 }
        default:
            return failure(.invalidArguments, "Unknown field.")
        }
        if let refusal = await refusal(change(title, shown), false, ask) { return refusal }
        // Read again: the app may have changed the profile while the person decided.
        var profile = stores.profile()
        apply(&profile)
        stores.saveProfile(profile)
        return [
            "ok": true, "field": field, "calorie_goal": profile.effectiveCalories,
            "note": "Calorie and macro goals update when the user taps Recalculate in Settings, or by themselves when Adaptive Goals is on.",
        ]
    }

    private static func fits(_ target: Double, _ goal: WeightGoal, _ weight: Double) -> Bool {
        goal == .lose ? target < weight : target > weight
    }

    // MARK: - Values

    private var usesKilograms: Bool { defaults.string(forKey: WeightUnit.storageKey) == WeightUnit.kg.rawValue }

    private func weight(_ kilograms: Double, metric: Bool) -> String {
        metric ? String(format: Self.kilogramsFormat, kilograms) : String(format: Self.poundsFormat, kilograms * VoiceAssistantParsing.poundsPerKilogram)
    }

    private func iso(_ date: Date) -> String { VoiceAssistantParsing.isoDay(date, calendar: calendar) }

    private func failure(_ code: VoiceAssistantToolExecutor.ErrorCode, _ message: String) -> Result {
        VoiceAssistantToolExecutor.failure(code, message)
    }
}

/// Lets a computer show things on the phone. It has no camera, and a day left out means today.
@MainActor
private final class ComputerLinkHost: VoiceAssistantToolHost {
    private let navigator = VoiceAssistantNavigator.shared
    private let now: () -> Date

    init(now: @escaping () -> Date) {
        self.now = now
    }

    var cameraFrames: LiveCameraFrames { .none }
    var cameraMode: VoiceAssistantCamera.Mode? { nil }
    var sessionProvider: LiveProvider? { nil }
    var currentScreen: VoiceAssistantScreen { navigator.currentScreen }
    var currentSettingsSection: ProfileSettingsCategory? { navigator.settingsSection }
    var homeDiaryDate: Date { DiaryDay.today(now: now()) }
    var workoutDiaryDate: Date { now() }

    func open(_ screen: VoiceAssistantScreen, settingsSection: ProfileSettingsCategory?) {
        navigator.show(screen, settingsSection: settingsSection)
    }
    func showDiary(on day: Date) { navigator.showDiary(on: day) }
    func showWorkoutDiary(on day: Date) { navigator.showWorkoutDiary(on: day) }
    func openFoodEntry(_ entry: FoodEntry) { navigator.openFoodEntry(entry) }
    func openCamera(_ mode: VoiceAssistantCamera.Mode) async -> VoiceAssistantCamera.StartResult { .unavailable }
    func closeCamera() {}
    func captureStill() async -> UIImage? { nil }
    func pickPhotos(limit: Int, timeout: TimeInterval) async -> VoiceAssistantWait<[UIImage]> { .unavailable }
    func scanBarcode(timeout: TimeInterval) async -> VoiceAssistantWait<String> { .unavailable }
    func endConversation() {}
}
