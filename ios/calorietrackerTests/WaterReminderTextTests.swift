import Foundation
import Testing
@testable import calorietracker

/// The words of the repeating water reminder (#815): its own string table ships in
/// every app language, counts follow each language's plural rules, and times are
/// written the way the user's region writes them.
@MainActor
struct WaterReminderTextTests {
    private static let table = WaterReminderText.table

    /// Every key of the WaterReminders table with arguments to try it with.
    private static let samples: [(key: String, arguments: [CVarArg])] = [
        ("Repeat", []),
        ("Once a day", []),
        ("Every hour", []),
        ("Every %lld hours", [3]),
        ("From", []),
        ("Until", []),
        ("%lld reminders a day, %@ to %@", [5, "⟨from⟩", "⟨until⟩"]),
        ("Until is not later than From, so you get one reminder a day, at %@.", ["⟨from⟩"]),
    ]

    private static func format(_ key: String, _ language: String, _ arguments: [CVarArg]) throws -> String {
        let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
        let format = bundle.localizedString(forKey: key, value: nil, table: table)
        return String(format: format, locale: Locale(identifier: language), arguments: arguments)
    }

    private static func format(_ key: String, _ language: String, _ arguments: CVarArg...) throws -> String {
        try format(key, language, arguments)
    }

    /// Clock times put a narrow no-break space before AM and PM.
    private static func plainSpaces(_ text: String) -> String {
        text.replacingOccurrences(of: "\u{202F}", with: " ").replacingOccurrences(of: "\u{A0}", with: " ")
    }

    // MARK: - Compiled bundles

    @Test func everyStringIsTranslatedInEveryLanguage() throws {
        let missing = "\u{0}missing"
        for language in LocalizationCatalogTests.appLanguages {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            for sample in Self.samples {
                let translation = bundle.localizedString(forKey: sample.key, value: missing, table: Self.table)
                #expect(translation != missing, "\(language) is missing \(sample.key)")
                guard translation != missing else { continue }

                let shown = try Self.format(sample.key, language, sample.arguments)
                let english = try Self.format(sample.key, "en", sample.arguments)
                #expect(!shown.isEmpty)
                #expect(shown != english, "\(language) shows the English text for \(sample.key)")
                #expect(!shown.contains("%"), "\(language) left a placeholder in \(shown)")
                // A translation that drops a time would leave the user guessing when reminders come.
                for case let argument as String in sample.arguments {
                    #expect(shown.contains(argument), "\(language) dropped \(argument) from \(shown)")
                }
            }
        }
    }

    @Test func englishReadsAsWritten() throws {
        #expect(try Self.format("Repeat", "en") == "Repeat")
        #expect(try Self.format("Once a day", "en") == "Once a day")
        #expect(try Self.format("Every hour", "en") == "Every hour")
        #expect(try Self.format("Every %lld hours", "en", 2) == "Every 2 hours")
        #expect(try Self.format("Every %lld hours", "en", 3) == "Every 3 hours")
        #expect(try Self.format("Every %lld hours", "en", 4) == "Every 4 hours")
        #expect(try Self.format("From", "en") == "From")
        #expect(try Self.format("Until", "en") == "Until")
        let summary = "%lld reminders a day, %@ to %@"
        #expect(try Self.format(summary, "en", 13, "9:00 AM", "9:00 PM") == "13 reminders a day, 9:00 AM to 9:00 PM")
        #expect(try Self.format(summary, "en", 1, "9:00 AM", "9:30 AM") == "1 reminder a day, 9:00 AM to 9:30 AM")
        #expect(try Self.format("Until is not later than From, so you get one reminder a day, at %@.", "en", "10:00 PM")
                == "Until is not later than From, so you get one reminder a day, at 10:00 PM.")
    }

    @Test func repeatChoicesFollowPluralRules() throws {
        let key = "Every %lld hours"
        #expect(try Self.format(key, "de", 2) == "Alle 2 Stunden")
        #expect(try Self.format(key, "es", 3) == "Cada 3 horas")
        #expect(try Self.format(key, "fr", 4) == "Toutes les 4 heures")
        #expect(try Self.format(key, "ru", 2) == "Каждые 2 часа")
        #expect(try Self.format(key, "ru", 4) == "Каждые 4 часа")
        #expect(try Self.format(key, "uk", 3) == "Кожні 3 години")
        #expect(try Self.format(key, "pl", 3) == "Co 3 godziny")
        #expect(try Self.format(key, "cs", 4) == "Každé 4 hodiny")
        #expect(try Self.format(key, "ro", 2) == "La fiecare 2 ore")
        // Arabic has a word for "two hours" and needs no number with it.
        #expect(try Self.format(key, "ar", 2) == "كل ساعتين")
        #expect(try Self.format(key, "ar", 3).hasSuffix("ساعات"))
        #expect(try Self.format(key, "id", 2) == "Setiap 2 jam")
        #expect(try Self.format(key, "ja", 2) == "2時間ごと")
        #expect(try Self.format(key, "tr", 4) == "4 saatte bir")
    }

    @Test func summaryCountsFollowPluralRules() throws {
        let key = "%lld reminders a day, %@ to %@"
        #expect(try Self.format(key, "de", 1, "09:00", "09:30") == "1 Erinnerung pro Tag, von 09:00 bis 09:30")
        #expect(try Self.format(key, "de", 13, "09:00", "21:00") == "13 Erinnerungen pro Tag, von 09:00 bis 21:00")
        #expect(try Self.format(key, "ru", 1, "09:00", "09:30") == "1 напоминание в день, с 09:00 до 09:30")
        #expect(try Self.format(key, "ru", 4, "09:00", "21:00") == "4 напоминания в день, с 09:00 до 21:00")
        #expect(try Self.format(key, "ru", 13, "09:00", "21:00") == "13 напоминаний в день, с 09:00 до 21:00")
        #expect(try Self.format(key, "ru", 21, "00:00", "23:00") == "21 напоминание в день, с 00:00 до 23:00")
        #expect(try Self.format(key, "uk", 7, "09:00", "21:00") == "7 нагадувань на день, з 09:00 до 21:00")
        #expect(try Self.format(key, "pl", 4, "09:00", "21:00") == "4 przypomnienia dziennie, od 09:00 do 21:00")
        #expect(try Self.format(key, "pl", 7, "09:00", "21:00") == "7 przypomnień dziennie, od 09:00 do 21:00")
        #expect(try Self.format(key, "ro", 24, "00:00", "23:00") == "24 de mementouri pe zi, de la 00:00 până la 23:00")
        #expect(try Self.format(key, "es", 1, "9:00", "9:30") == "1 recordatorio al día, de 9:00 a 9:30")
        #expect(try Self.format(key, "fr", 13, "09:00", "21:00") == "13 rappels par jour, de 09:00 à 21:00")
        // Arabic has a word for "two reminders" and needs no number with it.
        let arabicTwo = try Self.format(key, "ar", 2, "9:00", "21:00")
        #expect(arabicTwo.hasPrefix("تذكيران في اليوم"), "\(arabicTwo)")
        #expect(arabicTwo.contains("9:00") && arabicTwo.contains("21:00"), "\(arabicTwo)")
        // Languages that put the count inside the sentence keep each argument in its place.
        #expect(try Self.format(key, "ja", 13, "9:00", "21:00") == "1日13回、9:00〜21:00")
        #expect(try Self.format(key, "tr", 13, "09:00", "21:00") == "Günde 13 hatırlatma, 09:00 – 21:00")
        #expect(try Self.format(key, "zh-Hans", 13, "09:00", "21:00") == "每天提醒 13 次，09:00 至 21:00")
    }

    // MARK: - Times and summary

    @Test func timesFollowTheRegionsClock() {
        #expect(Self.plainSpaces(WaterReminderText.time(minuteOfDay: 540, locale: Locale(identifier: "en_US"))) == "9:00 AM")
        #expect(Self.plainSpaces(WaterReminderText.time(minuteOfDay: 1_260, locale: Locale(identifier: "en_US"))) == "9:00 PM")
        #expect(Self.plainSpaces(WaterReminderText.time(minuteOfDay: 0, locale: Locale(identifier: "en_US"))) == "12:00 AM")
        #expect(Self.plainSpaces(WaterReminderText.time(minuteOfDay: 1_439, locale: Locale(identifier: "en_US"))) == "11:59 PM")
        // 24-hour regions: no AM or PM. Whether 8:30 gets a leading zero depends on the iOS version.
        let german = WaterReminderText.time(minuteOfDay: 510, locale: Locale(identifier: "de_DE"))
        #expect(german == "8:30" || german == "08:30", "\(german)")
        #expect(WaterReminderText.time(minuteOfDay: 1_260, locale: Locale(identifier: "en_GB")) == "21:00")
        #expect(WaterReminderText.time(minuteOfDay: 0, locale: Locale(identifier: "en_GB")).hasSuffix("0:00"))
    }

    @Test func summaryCountsTheRemindersBetweenFromAndUntil() {
        let locale = Locale(identifier: "en_GB")
        let hourly = WaterReminderSchedule(intervalHours: 1, startMinute: 540, endMinute: 1_260)
        let summary = WaterReminderText.summary(of: hourly, locale: locale)
        #expect(summary.contains("13"))
        #expect(summary.contains(WaterReminderText.time(minuteOfDay: 540, locale: locale)))
        #expect(summary.contains("21:00"))

        let everyThreeHours = WaterReminderSchedule(intervalHours: 3, startMinute: 510, endMinute: 1_200)
        let shorter = WaterReminderText.summary(of: everyThreeHours, locale: locale)
        #expect(shorter.contains("4"))
        #expect(shorter.contains(WaterReminderText.time(minuteOfDay: 510, locale: locale)))
        #expect(shorter.contains("20:00"))
    }

    @Test func summarySaysWhenUntilLeavesOnlyTheReminderAtFrom() {
        let locale = Locale(identifier: "en_GB")
        let overnight = WaterReminderSchedule(intervalHours: 1, startMinute: 1_320, endMinute: 360)
        let summary = WaterReminderText.summary(of: overnight, locale: locale)
        #expect(summary.contains("22:00"))
        // No range: nothing is sent between 22:00 and 06:00.
        #expect(!summary.contains("06:00"))
        #expect(summary != WaterReminderText.summary(of: WaterReminderSchedule(intervalHours: 1, startMinute: 1_320, endMinute: 1_380), locale: locale))

        let same = WaterReminderSchedule(intervalHours: 2, startMinute: 600, endMinute: 600)
        #expect(WaterReminderText.summary(of: same, locale: locale).contains("10:00"))
    }

    @Test func eachRepeatChoiceHasItsOwnTitle() {
        let titles = WaterReminderSchedule.intervalOptions.map(WaterReminderText.repeatTitle)
        #expect(titles.count == 5)
        #expect(Set(titles).count == 5)
        #expect(titles.allSatisfy { !$0.isEmpty && !$0.contains("%") })
    }

    // MARK: - Source catalog

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func catalogHoldsEveryKeyInEveryLanguageAsTranslated() throws {
        let strings = try LocalizationCatalogTests.sourceStrings("calorietracker/WaterReminders.xcstrings")
        #expect(Set(strings.keys) == Set(Self.samples.map(\.key)), "the catalog and the keys the app uses differ")
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            #expect(Set(localizations.keys) == Set(LocalizationCatalogTests.appLanguages + ["en"]), "\(key)")
            for (language, localization) in localizations {
                #expect(Self.states(localization).allSatisfy { $0 == "translated" }, "\(language) \(key)")
                let texts = LocalizationCatalogTests.allText(localization)
                #expect(!texts.isEmpty, "\(language) has no text for \(key)")
                #expect(texts.allSatisfy { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }, "\(language) \(key)")
                // A plain translation takes exactly the arguments of its key; counted ones are
                // checked through the compiled bundles above.
                let node = localization as? [String: Any] ?? [:]
                if node["substitutions"] == nil, let value = (node["stringUnit"] as? [String: Any])?["value"] as? String {
                    #expect(
                        LocalizationCatalogTests.formatArguments(value) == LocalizationCatalogTests.formatArguments(key),
                        "\(language) \(value) does not match the arguments of \(key)"
                    )
                }
            }
        }
    }

    @Test(.enabled(if: LocalizationCatalogTests.sourceCatalogsAvailable))
    func ukrainianIsNotRussian() throws {
        var checked = 0
        for (key, entry) in try LocalizationCatalogTests.sourceStrings("calorietracker/WaterReminders.xcstrings") {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for text in LocalizationCatalogTests.allText(localizations["uk"]) {
                checked += 1
                let lowered = text.lowercased()
                #expect(!lowered.contains(where: { "ыэъё".contains($0) }), "uk \(key) uses Russian letters: \(text)")
                let words = lowered.components(separatedBy: CharacterSet.letters.inverted)
                    .filter { LocalizationCatalogTests.russianOnlyWords.contains($0) }
                #expect(words.isEmpty, "uk \(key) is Russian (\(words)): \(text)")
            }
        }
        #expect(checked >= Self.samples.count)
    }

    /// Every "state" in a localization: its own, and those of its plural forms.
    private static func states(_ node: Any?) -> [String] {
        guard let node = node as? [String: Any] else { return [] }
        var found: [String] = []
        if let state = node["state"] as? String { found.append(state) }
        for child in node.values { found += states(child) }
        return found
    }
}