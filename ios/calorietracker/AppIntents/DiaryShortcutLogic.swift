import Foundation
import UniformTypeIdentifiers

/// What can go wrong in a diary Shortcuts action, said in the user's language. Shortcuts
/// and Siri show `localizedStringResource`; `errorDescription` is the same text.
enum DiaryShortcutError: LocalizedError, CustomLocalizedStringResourceConvertible, Equatable {
    case waterTrackingOff
    case waterAmountOutOfRange(maximum: String)
    case nothingToChange
    case emptyName
    case caloriesOutOfRange(maximum: String)
    case proteinOutOfRange(maximum: String)
    case carbsOutOfRange(maximum: String)
    case fatOutOfRange(maximum: String)
    case entryNotFound
    case diaryUnreadable
    case saveFailed

    var localizedStringResource: LocalizedStringResource {
        switch self {
        case .waterTrackingOff:
            LocalizedStringResource("Water tracking is off. Turn it on in Fud AI Settings to log water.", table: "DiaryShortcuts")
        case .waterAmountOutOfRange(let maximum):
            LocalizedStringResource("Enter a water amount above zero, up to \(maximum).", table: "DiaryShortcuts")
        case .nothingToChange:
            LocalizedStringResource("Choose at least one value to change.", table: "DiaryShortcuts")
        case .emptyName:
            LocalizedStringResource("The name can't be empty.", table: "DiaryShortcuts")
        case .caloriesOutOfRange(let maximum):
            LocalizedStringResource("Calories must be between 0 and \(maximum) kcal.", table: "DiaryShortcuts")
        case .proteinOutOfRange(let maximum):
            LocalizedStringResource("Protein must be between 0 and \(maximum) g.", table: "DiaryShortcuts")
        case .carbsOutOfRange(let maximum):
            LocalizedStringResource("Carbs must be between 0 and \(maximum) g.", table: "DiaryShortcuts")
        case .fatOutOfRange(let maximum):
            LocalizedStringResource("Fat must be between 0 and \(maximum) g.", table: "DiaryShortcuts")
        case .entryNotFound:
            LocalizedStringResource("That food entry is no longer in your diary.", table: "DiaryShortcuts")
        case .diaryUnreadable:
            LocalizedStringResource("Some diary data could not be read. Open Fud AI to recover it first.", table: "DiaryShortcuts")
        case .saveFailed:
            LocalizedStringResource("The change couldn't be saved. Open Fud AI and try again.", table: "DiaryShortcuts")
        }
    }

    var errorDescription: String? {
        String(localized: localizedStringResource)
    }
}

/// The decisions behind the diary Shortcuts actions (#818, #819): the export file type,
/// water amounts, edits to a food entry, which entries a picker offers, and the texts the
/// actions answer with. It touches no store, so tests call it directly.
enum DiaryShortcutLogic {

    // MARK: - Export

    /// The type Shortcuts gives the exported file, so Save File and Quick Look treat a
    /// CSV as a spreadsheet and not as plain data.
    static func contentType(for format: DiaryExportFormat) -> UTType {
        switch format {
        case .json: .json
        case .csv: .commaSeparatedText
        case .markdown: UTType(filenameExtension: format.fileExtension) ?? .plainText
        }
    }

    // MARK: - Water

    /// One log may hold as much as one quick-add amount in the app.
    static let waterRange = WaterQuickAddPresets.validRange

    /// The unit water is shown in, from Settings.
    static func waterUnit(in defaults: UserDefaults = .standard) -> WaterUnit {
        defaults.string(forKey: WaterSettings.unitKey).flatMap(WaterUnit.init(rawValue:)) ?? .defaultUnit
    }

    /// Whole milliliters for an amount in `unit`. Throws when the amount is not a number
    /// above zero or lies outside `waterRange`.
    static func milliliters(amount: Double, unit: WaterUnit) throws -> Int {
        let outOfRange = DiaryShortcutError.waterAmountOutOfRange(maximum: maximumWaterText(in: unit))
        // Checked as a Double first: turning a huge or non-finite number into an Int traps.
        guard amount.isFinite, amount > 0, amount <= Double(waterRange.upperBound) else { throw outOfRange }
        let milliliters = unit.milliliters(fromDisplayedValue: amount)
        guard waterRange.contains(milliliters) else { throw outOfRange }
        return milliliters
    }

    /// The largest amount one log takes, in `unit`: "5,000 ml" or "169 fl oz". Fluid
    /// ounces are rounded down, so the amount the message names is itself accepted.
    static func maximumWaterText(in unit: WaterUnit) -> String {
        guard unit == .fluidOunces else { return unit.formatted(milliliters: waterRange.upperBound) }
        let ounces = (unit.displayAmount(forMilliliters: waterRange.upperBound) * 10).rounded(.down) / 10
        let number = ounces == ounces.rounded()
            ? Int(ounces).formatted()
            : ounces.formatted(.number.precision(.fractionLength(1)))
        return "\(number) \(unit.symbol)"
    }

    /// What Log Water answers: the amount and the day's new total, both in `unit`. Without
    /// `includesTotal` (a locked phone) it names the amount alone.
    static func waterLoggedText(
        milliliters: Int,
        totalMilliliters: Int,
        unit: WaterUnit,
        includesTotal: Bool = true
    ) -> LocalizedStringResource {
        let amount = unit.formatted(milliliters: milliliters)
        // The voice assistant's words for a water log, already in every language.
        guard includesTotal else { return LocalizedStringResource("Logged \(amount) of water") }
        let total = unit.formatted(milliliters: totalMilliliters)
        return LocalizedStringResource("Logged \(amount) of water. Today's total: \(total).", table: "DiaryShortcuts")
    }

    // MARK: - Editing a food entry

    /// The limits the voice assistant uses for the same fields.
    static let calorieRange = 0...10_000
    static let macroRange = 0.0...1_000.0
    static let maximumNameLength = 120

    /// New values for a food entry. A nil field keeps what the entry has.
    struct FoodEdit: Equatable {
        var name: String?
        var calories: Int?
        var protein: Double?
        var carbs: Double?
        var fat: Double?
        var mealType: MealType?

        var isEmpty: Bool { self == FoodEdit() }
    }

    /// `entry` with the given fields replaced and everything else as it was. Throws for
    /// an edit with no fields and for a value the app would not accept.
    static func applying(_ edit: FoodEdit, to entry: FoodEntry) throws -> FoodEntry {
        guard !edit.isEmpty else { throw DiaryShortcutError.nothingToChange }
        var updated = entry
        if let name = edit.name {
            let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { throw DiaryShortcutError.emptyName }
            updated.name = String(trimmed.prefix(maximumNameLength))
        }
        if let calories = edit.calories {
            guard calorieRange.contains(calories) else {
                throw DiaryShortcutError.caloriesOutOfRange(maximum: calorieRange.upperBound.formatted())
            }
            updated.calories = calories
        }
        let maximumGrams = Int(macroRange.upperBound).formatted()
        if let protein = edit.protein {
            guard isValidMacro(protein) else { throw DiaryShortcutError.proteinOutOfRange(maximum: maximumGrams) }
            updated.protein = protein
        }
        if let carbs = edit.carbs {
            guard isValidMacro(carbs) else { throw DiaryShortcutError.carbsOutOfRange(maximum: maximumGrams) }
            updated.carbs = carbs
        }
        if let fat = edit.fat {
            guard isValidMacro(fat) else { throw DiaryShortcutError.fatOutOfRange(maximum: maximumGrams) }
            updated.fat = fat
        }
        if let mealType = edit.mealType {
            updated.mealType = mealType
        }
        return updated
    }

    /// NaN and infinity fail the range check too.
    private static func isValidMacro(_ grams: Double) -> Bool {
        grams.isFinite && macroRange.contains(grams)
    }

    /// Whether an edit left any of the fields a shortcut can change different.
    static func differs(_ updated: FoodEntry, from original: FoodEntry) -> Bool {
        updated.name != original.name
            || updated.calories != original.calories
            || updated.protein != original.protein
            || updated.carbs != original.carbs
            || updated.fat != original.fat
            || updated.mealType != original.mealType
    }

    // MARK: - Picking entries

    /// How many entries a picker offers at once.
    static let suggestionLimit = 25

    /// The entries a picker opens with: today's first, then the days before, newest first.
    /// Food planned for later days (#840) comes last, the nearest day first.
    static func suggestedEntries(
        from entries: [FoodEntry],
        now: Date = .now,
        calendar: Calendar = .current,
        limit: Int = suggestionLimit
    ) -> [FoodEntry] {
        Array(pickerOrder(entries, now: now, calendar: calendar).prefix(max(0, limit)))
    }

    /// Entries whose name holds every word of `query`, ignoring case and accents, in the
    /// picker's order. An empty query gives the suggestions. Only the row that stands for
    /// an id can match, so a search offers the row an action will change.
    static func entries(
        matching query: String,
        in entries: [FoodEntry],
        now: Date = .now,
        calendar: Calendar = .current,
        limit: Int = suggestionLimit
    ) -> [FoodEntry] {
        let words = query.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
        guard !words.isEmpty else {
            return suggestedEntries(from: entries, now: now, calendar: calendar, limit: limit)
        }
        let matches = pickerOrder(entries, now: now, calendar: calendar).filter { entry in
            words.allSatisfy { entry.name.range(of: $0, options: [.caseInsensitive, .diacriticInsensitive]) != nil }
        }
        return Array(matches.prefix(max(0, limit)))
    }

    /// The row that stands for `id`: the one a picker offers for it. Finding, reading and
    /// editing an entry by its id use this row too, so an action changes the row the user
    /// picked even when an old diary holds the id twice.
    static func entry(
        withID id: UUID,
        in entries: [FoodEntry],
        now: Date = .now,
        calendar: Calendar = .current
    ) -> FoodEntry? {
        pickerOrder(entries.filter { $0.id == id }, now: now, calendar: calendar).first
    }

    /// The entries of one day, earliest first: the order they were eaten in.
    static func dayEntries(from entries: [FoodEntry], on date: Date, calendar: Calendar = .current) -> [FoodEntry] {
        guard let day = calendar.dateInterval(of: .day, for: date) else { return [] }
        return entries
            .filter { $0.timestamp >= day.start && $0.timestamp < day.end }
            .sorted { ($0.timestamp, $0.id.uuidString) < ($1.timestamp, $1.id.uuidString) }
    }

    /// Old diaries can hold one id twice (an Apple Health restore). A picker needs each
    /// id once, so the first row in its order stands for the id.
    private static func pickerOrder(_ entries: [FoodEntry], now: Date, calendar: Calendar) -> [FoodEntry] {
        let today = calendar.dateInterval(of: .day, for: DiaryDay.today(now: now, calendar: calendar))
        func isToday(_ entry: FoodEntry) -> Bool {
            guard let today else { return false }
            return entry.timestamp >= today.start && entry.timestamp < today.end
        }
        func isPlanned(_ entry: FoodEntry) -> Bool {
            guard let today else { return false }
            return entry.timestamp >= today.end
        }
        var seen = Set<UUID>()
        return entries
            .sorted { lhs, rhs in
                let lhsToday = isToday(lhs)
                if lhsToday != isToday(rhs) { return lhsToday }
                let lhsPlanned = isPlanned(lhs)
                if lhsPlanned != isPlanned(rhs) { return !lhsPlanned }
                if lhsPlanned { return (lhs.timestamp, lhs.id.uuidString) < (rhs.timestamp, rhs.id.uuidString) }
                return (lhs.timestamp, lhs.id.uuidString) > (rhs.timestamp, rhs.id.uuidString)
            }
            .filter { seen.insert($0.id).inserted }
    }

    // MARK: - Entities

    /// The Shortcuts entity for a diary entry. Macros are rounded to a tenth of a gram,
    /// like the diary export.
    static func entity(for entry: FoodEntry, energyUnit: EnergyUnit = .current) -> FoodEntryEntity {
        FoodEntryEntity(
            id: entry.id,
            name: entry.name,
            calories: entry.calories,
            protein: roundedGrams(entry.protein),
            carbs: roundedGrams(entry.carbs),
            fat: roundedGrams(entry.fat),
            meal: DiaryMealOption(entry.mealType),
            time: entry.timestamp,
            title: displayName(of: entry),
            detail: detail(for: entry, energyUnit: energyUnit)
        )
    }

    /// The name a picker and an answer show. An entry saved without a name still needs one.
    static func displayName(of entry: FoodEntry) -> String {
        let name = entry.name.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? String(localized: "Food Entry", table: "DiaryShortcuts") : name
    }

    /// The line under an entry's name in a picker: "Lunch · Dec 15, 2026 at 12:30 PM · 520 kcal".
    static func detail(for entry: FoodEntry, energyUnit: EnergyUnit = .current) -> String {
        [
            entry.mealType.displayName,
            entry.timestamp.formatted(date: .abbreviated, time: .shortened),
            energyUnit.format(kcal: entry.calories),
        ].joined(separator: " · ")
    }

    private static func roundedGrams(_ grams: Double) -> Double {
        (grams * 10).rounded() / 10
    }

    // MARK: - Day summary

    /// What a day's entries add up to.
    struct DayTotals: Equatable {
        var entryCount = 0
        var calories = 0
        var protein = 0.0
        var carbs = 0.0
        var fat = 0.0
    }

    static func totals(of entries: [FoodEntry]) -> DayTotals {
        entries.reduce(into: DayTotals()) { totals, entry in
            totals.entryCount += 1
            totals.calories += entry.calories
            totals.protein += entry.protein
            totals.carbs += entry.carbs
            totals.fat += entry.fat
        }
    }

    /// What Get Food Diary answers: "Dec 15, 2026: 3 entries, 1,850 kcal. Protein 120 g,
    /// carbs 200 g, fat 60 g." Energy follows the user's unit, like the app's screens.
    static func summary(of totals: DayTotals, on date: Date, energyUnit: EnergyUnit = .current) -> LocalizedStringResource {
        let day = date.formatted(date: .abbreviated, time: .omitted)
        guard totals.entryCount > 0 else {
            return LocalizedStringResource("\(day): no food logged.", table: "DiaryShortcuts")
        }
        let count = String(localized: "\(totals.entryCount) entries", table: "DiaryShortcuts")
        let energy = energyUnit.format(kcal: totals.calories)
        let protein = MacroValueFormatter.display(totals.protein)
        let carbs = MacroValueFormatter.display(totals.carbs)
        let fat = MacroValueFormatter.display(totals.fat)
        return LocalizedStringResource(
            "\(day): \(count), \(energy). Protein \(protein) g, carbs \(carbs) g, fat \(fat) g.",
            table: "DiaryShortcuts"
        )
    }

    // MARK: - Answers

    static func updatedText(for entry: FoodEntry, energyUnit: EnergyUnit = .current) -> LocalizedStringResource {
        LocalizedStringResource(
            "Updated \(displayName(of: entry)) · \(energyUnit.format(kcal: entry.calories))",
            table: "DiaryShortcuts"
        )
    }

    /// The question Delete Food Entry asks before it removes anything.
    static func deleteQuestion(for entry: FoodEntry, energyUnit: EnergyUnit = .current) -> LocalizedStringResource {
        LocalizedStringResource(
            "Delete \(displayName(of: entry)) (\(energyUnit.format(kcal: entry.calories))) from your diary?",
            table: "DiaryShortcuts"
        )
    }

    static func deletedText(for entry: FoodEntry) -> LocalizedStringResource {
        LocalizedStringResource("Deleted \(displayName(of: entry)).", table: "DiaryShortcuts")
    }
}