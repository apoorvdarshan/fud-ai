import Foundation
import Testing
@testable import calorietracker

/// How the health age and diet quality inputs are gathered from the stores (the README table
/// "What the apps feed in"), the card text, the Settings switches and the string table.
@MainActor
struct HealthInsightsInputTests {
    private static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Berlin")!
        return calendar
    }()
    /// 15 Dec 2026, 21:30 in Berlin.
    private static let now = Date(timeIntervalSince1970: 1_797_366_600)
    private static let enUS = Locale(identifier: "en_US")

    private static func day(_ offset: Int, hour: Int = 12) -> Date {
        let today = calendar.startOfDay(for: now)
        let day = calendar.date(byAdding: .day, value: offset, to: today)!
        return calendar.date(byAdding: .hour, value: hour, to: day)!
    }

    private static func value(_ offset: Int, _ value: Double, hour: Int = 12) -> HealthInsightsDatedValue {
        HealthInsightsDatedValue(date: day(offset, hour: hour), value: value)
    }

    private static func snapshot(_ change: (inout HealthInsightsSnapshot) -> Void = { _ in }) -> HealthInsightsSnapshot {
        var snapshot = HealthInsightsSnapshot(
            ageYears: 34, sex: .male, heightCm: 178, profileWeightKg: 76, profileBodyFatFraction: nil, activityLevel: .moderate
        )
        change(&snapshot)
        return snapshot
    }

    /// A day the scorer gives about 97 points.
    private static let goodDay: [DietQualityEntry] = [
        DietQualityEntry(calories: 380, protein: 14, carbs: 62, fat: 8, fiber: 10, addedSugar: 0, saturatedFat: 1.4, sodium: 6),
        DietQualityEntry(calories: 520, protein: 42, carbs: 30, fat: 25, fiber: 6, addedSugar: 0, saturatedFat: 4.5, sodium: 480),
    ]

    private static func foods(onDays offsets: [Int], hour: Int = 12) -> [HealthInsightsFood] {
        offsets.flatMap { offset in goodDay.map { HealthInsightsFood(date: day(offset, hour: hour), entry: $0) } }
    }

    private func gather(_ snapshot: HealthInsightsSnapshot) -> HealthInsightsGathered {
        HealthInsightsInputs.gather(snapshot, now: Self.now, calendar: Self.calendar)
    }

    private func makeDefaults() -> UserDefaults {
        let suite = "HealthInsightsInputTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        return defaults
    }

    // MARK: - Window

    @Test func windowIsTheLast28DaysIncludingToday() {
        let window = HealthInsightsInputs.window(endingAt: Self.now, calendar: Self.calendar)
        #expect(window.upperBound == Self.calendar.startOfDay(for: Self.now))
        #expect(window.lowerBound == Self.calendar.startOfDay(for: Self.day(-27)))
    }

    @Test func dietDaysStopAtTheWindowEdges() {
        let window = HealthInsightsInputs.window(endingAt: Self.now, calendar: Self.calendar)
        let foods = Self.foods(onDays: [-28, -27, 0, 1]) + Self.foods(onDays: [0], hour: 23)
        let days = HealthInsightsInputs.dietDays(foods, in: window, calendar: Self.calendar)
        // Day -27 and today (both of today's meals together); day -28 and tomorrow are outside.
        #expect(days.count == 2)
        #expect(days.last?.count == 4)
    }

    @Test func dietScoreNeedsFiveScoredDays() {
        let four = gather(Self.snapshot { $0.foods = Self.foods(onDays: [0, -1, -2, -3]) })
        #expect(four.input.dietQualityScore == nil)
        #expect(four.dietQuality.scoredDays == 4)
        let five = gather(Self.snapshot { $0.foods = Self.foods(onDays: [0, -1, -2, -3, -27]) })
        #expect(five.input.dietQualityScore != nil)
        // A sixth day just outside the window changes nothing.
        let outside = gather(Self.snapshot { $0.foods = Self.foods(onDays: [0, -1, -2, -3, -28]) })
        #expect(outside.input.dietQualityScore == nil)
    }

    // MARK: - Weight and body fat

    @Test func currentWeightIsTheLatestEntryElseTheProfile() {
        #expect(gather(Self.snapshot()).input.weightKg == 76)
        let logged = gather(Self.snapshot { $0.weights = [Self.value(-40, 90), Self.value(-2, 84), Self.value(-10, 86)] })
        #expect(logged.input.weightKg == 84)
    }

    @Test func startingWeightNeedsTwoEntries14DaysApart() {
        #expect(gather(Self.snapshot { $0.weights = [Self.value(-30, 90)] }).input.startWeightKg == nil)
        // 13 calendar days apart, even with the earlier one logged in the morning.
        #expect(gather(Self.snapshot { $0.weights = [Self.value(-13, 90, hour: 6), Self.value(0, 88, hour: 20)] }).input.startWeightKg == nil)
        #expect(gather(Self.snapshot { $0.weights = [Self.value(-14, 90, hour: 20), Self.value(0, 88, hour: 6)] }).input.startWeightKg == 90)
        // The earliest entry is the start even when it is outside the 28 day window.
        #expect(gather(Self.snapshot { $0.weights = [Self.value(-400, 104), Self.value(-14, 90), Self.value(0, 88)] }).input.startWeightKg == 104)
    }

    @Test func invalidWeighInsAreIgnored() {
        let gathered = gather(Self.snapshot { $0.weights = [Self.value(-20, 90), Self.value(0, .nan), Self.value(-1, -3)] })
        #expect(gathered.input.weightKg == 90)
        #expect(gathered.input.startWeightKg == nil)
    }

    @Test func bodyFatIsTheLatestReadingElseTheProfile() {
        #expect(gather(Self.snapshot()).input.bodyFatFraction == nil)
        #expect(gather(Self.snapshot { $0.profileBodyFatFraction = 0.2 }).input.bodyFatFraction == 0.2)
        let logged = gather(Self.snapshot {
            $0.profileBodyFatFraction = 0.2
            $0.bodyFat = [Self.value(-5, 0.18), Self.value(-50, 0.25)]
        })
        #expect(logged.input.bodyFatFraction == 0.18)
    }

    // MARK: - Activity

    @Test func neverLoggingAWorkoutMeansUnknown() {
        #expect(gather(Self.snapshot()).input.workoutMinutesPerWeek == nil)
        // Logged before, but nothing in the window: zero minutes, which is known.
        let old = gather(Self.snapshot {
            $0.hasLoggedWorkouts = true
            $0.workoutMinutes = [Self.value(-60, 45)]
        })
        #expect(old.input.workoutMinutesPerWeek == 0)
    }

    @Test func workoutMinutesInTheWindowAreDividedByFour() {
        let gathered = gather(Self.snapshot {
            $0.hasLoggedWorkouts = true
            $0.workoutMinutes = [Self.value(0, 60), Self.value(-27, 60), Self.value(-28, 500), Self.value(1, 500), Self.value(-3, -20)]
        })
        #expect(gathered.input.workoutMinutesPerWeek == 30)
    }

    @Test func stepsNeedHealthAccessAndSevenDays() {
        #expect(gather(Self.snapshot()).input.stepsPerDay == nil)
        let six = (0..<6).map { Self.value(-$0, 8_000) }
        #expect(gather(Self.snapshot { $0.stepDays = six }).input.stepsPerDay == nil)
        // A seventh day outside the window does not count either.
        #expect(gather(Self.snapshot { $0.stepDays = six + [Self.value(-28, 9_000)] }).input.stepsPerDay == nil)
        let seven = six + [Self.value(-27, 1_000)]
        #expect(gather(Self.snapshot { $0.stepDays = seven }).input.stepsPerDay == 7_000)
        // Days without steps are left out of the mean.
        #expect(gather(Self.snapshot { $0.stepDays = seven + [Self.value(-10, 0)] }).input.stepsPerDay == 7_000)
    }

    @Test func inAppWorkoutsCountMinutesAndSkipBurnSnapshotsOnTheSameDay() {
        let day = Self.calendar.startOfDay(for: Self.day(-1))
        let key = StrengthWorkoutDate.key(for: day)
        let timed = StrengthCompletedExercise(itemID: "Running", name: "Running", targetMuscles: [], equipment: "", sets: [], durationSeconds: 1_800)
        let completed = StrengthWorkoutSession(
            diaryDate: day, diaryDateKey: key, startedAt: day, completedAt: day, durationSeconds: 2_700, exercises: [timed]
        )
        let burn = StrengthWorkoutSession(
            diaryDate: day, diaryDateKey: key, startedAt: day, completedAt: day, durationSeconds: 0, exercises: [timed],
            caloriesBurned: 300, healthSyncVersion: 1
        )
        let both = HealthInsightsSnapshot.inAppWorkoutMinutes([completed, burn])
        #expect(both.map(\.value) == [45])
        // Alone, the burn snapshot counts its saved exercise time.
        #expect(HealthInsightsSnapshot.inAppWorkoutMinutes([burn]).map(\.value) == [30])
    }

    @Test func workoutMinutesFollowRecalculatedTimersAndMovedDays() {
        let day = Self.calendar.startOfDay(for: Self.day(-1))
        let id = UUID()
        func burn(seconds: Double, on date: Date = day) -> StrengthWorkoutSession {
            let timed = StrengthCompletedExercise(itemID: "Running", name: "Running", targetMuscles: [], equipment: "", sets: [], durationSeconds: seconds)
            return StrengthWorkoutSession(
                id: id, diaryDate: date, diaryDateKey: StrengthWorkoutDate.key(for: date), startedAt: date, completedAt: date,
                durationSeconds: 0, exercises: [timed], caloriesBurned: 300, healthSyncVersion: 1
            )
        }
        func minutes(_ sessions: [StrengthWorkoutSession], _ imported: [ImportedHealthWorkout] = []) -> [HealthInsightsDatedValue] {
            HealthInsightsSnapshot.workoutMinutes(sessions: sessions, importedWorkouts: imported)
        }
        let before = minutes([burn(seconds: 1_200)])
        // A recalculated snapshot keeps the count and the zero session duration, not the minutes.
        #expect(minutes([burn(seconds: 1_800)]) != before)
        // Moving the day changes it too, even with the same minutes.
        #expect(minutes([burn(seconds: 1_200, on: Self.calendar.startOfDay(for: Self.day(-40)))]) != before)
        // Store order does not matter, so the refresh only runs when something changed.
        let other = Self.calendar.startOfDay(for: Self.day(-3))
        let walk = ImportedHealthWorkout(
            id: UUID(), activityTypeRaw: 52, activityTitle: "Walking", startedAt: other, endedAt: other.addingTimeInterval(1_500),
            durationSeconds: 1_500, totalEnergyBurned: nil, sourceName: nil, deviceName: nil, diaryDateKey: StrengthWorkoutDate.key(for: other)
        )
        let second = StrengthWorkoutSession(
            diaryDate: other, diaryDateKey: StrengthWorkoutDate.key(for: other), startedAt: other, completedAt: other,
            durationSeconds: 600, exercises: []
        )
        #expect(minutes([burn(seconds: 1_200), second], [walk]) == minutes([second, burn(seconds: 1_200)], [walk]))
        // Oldest day first: the session and the walk three days ago, then the snapshot.
        #expect(minutes([burn(seconds: 1_200), second], [walk]).map(\.value) == [10, 25, 20])
    }

    // MARK: - Water

    @Test func waterNeedsTrackingAndSevenDays() {
        let off = gather(Self.snapshot { $0.water = nil })
        #expect(off.input.waterGoalRatio == nil)
        #expect(off.waterTrackingOn == false)
        let six = (0..<6).map { Self.value(-$0, 1_500) }
        let few = gather(Self.snapshot { $0.water = six })
        #expect(few.input.waterGoalRatio == nil)
        #expect(few.waterTrackingOn)
        // Two glasses on one day add up; the seventh day makes it count.
        let seven = six + [Self.value(-20, 500, hour: 8), Self.value(-20, 1_000, hour: 18)]
        let enough = gather(Self.snapshot { $0.water = seven; $0.waterGoalMl = 2_000 })
        #expect(enough.input.waterGoalRatio == 0.75)
    }

    @Test func zeroWaterGoalIsUnknown() {
        let seven = (0..<7).map { Self.value(-$0, 1_500) }
        #expect(gather(Self.snapshot { $0.water = seven; $0.waterGoalMl = 0 }).input.waterGoalRatio == nil)
    }

    // MARK: - Report

    @Test func reportExplainsEachFactor() throws {
        let gathered = gather(Self.snapshot {
            $0.weights = [Self.value(-30, 104), Self.value(0, 88)]
            $0.hasLoggedWorkouts = true
            $0.workoutMinutes = [Self.value(-1, 600)]
            $0.water = []
        })
        let report = try #require(HealthInsightsInputs.report(gathered))
        #expect(report.rows.map(\.factor) == [.weight, .activity, .diet, .water])
        #expect(report.rows[0].reason == .bmi(27.8))
        #expect(report.rows[1].reason == .workouts(minutesPerWeek: 150))
        #expect(report.rows[2].reason == .dietNotEnoughDays)
        #expect(report.rows[3].reason == .waterNotEnoughLogs)
        #expect(report.estimate.sinceStartYears == -2.7)
    }

    @Test func reportUsesBodyFatStepsAndWaterWhenTheyCount() throws {
        let gathered = gather(Self.snapshot {
            $0.weights = [Self.value(0, 92)]
            $0.bodyFat = [Self.value(0, 0.14)]
            $0.stepDays = (0..<7).map { Self.value(-$0, 11_000) }
            $0.water = (0..<7).map { Self.value(-$0, 1_600) }
            $0.foods = Self.foods(onDays: [0, -1, -2, -3, -4])
        })
        let report = try #require(HealthInsightsInputs.report(gathered))
        #expect(report.rows[0].reason == .bodyFat(0.14))
        #expect(report.rows[1].reason == .steps(perDay: 11_000))
        if case .dietScore = report.rows[2].reason {} else { Issue.record("diet: \(report.rows[2].reason)") }
        #expect(report.rows[3].reason == .water(ratio: 0.8))
    }

    @Test func noReportWithoutAnEstimate() {
        #expect(HealthInsightsInputs.report(gather(Self.snapshot { $0.ageYears = 17 })) == nil)
        #expect(HealthInsightsInputs.report(gather(Self.snapshot { $0.heightCm = 0 })) == nil)
        #expect(HealthInsightsInputs.report(gather(Self.snapshot { $0.weights = []; $0.profileWeightKg = 0 })) == nil)
    }

    @Test func comparisonFollowsTheHeadline() {
        #expect(HealthAgeComparison(wholeYears: 33, ageYears: 34) == .younger)
        #expect(HealthAgeComparison(wholeYears: 36, ageYears: 34) == .older)
        #expect(HealthAgeComparison(wholeYears: 34, ageYears: 34) == .matches)
    }

    // MARK: - Formatting

    @Test func signedYearsUseOneDecimal() {
        #expect(HealthInsightsFormat.signedYears(1, locale: Self.enUS) == "+1.0")
        #expect(HealthInsightsFormat.signedYears(-1.5, locale: Self.enUS) == "-1.5")
        #expect(HealthInsightsFormat.signedYears(0, locale: Self.enUS) == "0.0")
        #expect(HealthInsightsFormat.signedYears(-0.04, locale: Self.enUS) == "0.0")
        #expect(HealthInsightsFormat.signedYears(2.25, locale: Self.enUS) == "+2.3")
        #expect(HealthInsightsFormat.signedYears(-1.5, locale: Locale(identifier: "de_DE")).hasSuffix("1,5"))
    }

    @Test func reasonLinesReadAsDesigned() {
        let locale = Self.enUS
        #expect(HealthAgeReason.bmi(27.1).text(locale: locale) == "BMI 27.1")
        #expect(HealthAgeReason.bodyFat(0.18).text(locale: locale) == "Body fat 18%")
        #expect(HealthAgeReason.workouts(minutesPerWeek: 150).text(locale: locale) == "150 min of workouts a week")
        #expect(HealthAgeReason.steps(perDay: 8_200).text(locale: locale) == "8,200 steps a day")
        #expect(HealthAgeReason.activityLevel.text(locale: locale) == "From your activity level")
        #expect(HealthAgeReason.dietScore(72).text(locale: locale) == "Diet quality 72")
        #expect(HealthAgeReason.dietNotEnoughDays.text(locale: locale) == "Not enough logged days yet")
        #expect(HealthAgeReason.water(ratio: 0.8).text(locale: locale) == "80% of your water goal")
        #expect(HealthAgeReason.waterTrackingOff.text(locale: locale) == "Water tracking is off")
        #expect(HealthAgeReason.waterNotEnoughLogs.text(locale: locale) == "Not enough water logs yet")
        #expect(HealthInsightsText.sinceYouStarted(-1.2, locale: locale) == "Since you started: -1.2")
        #expect(HealthInsightsText.scoredDays(1) == "1 scored day")
        #expect(HealthInsightsText.scoredDays(12) == "12 scored days")
    }

    // MARK: - Settings and backup

    @Test func switchesAreOnByDefault() {
        let defaults = makeDefaults()
        #expect(HealthInsightsSettings.isShown(HealthInsightsSettings.showHealthAgeKey, in: defaults))
        #expect(HealthInsightsSettings.isShown(HealthInsightsSettings.showDietQualityScoreKey, in: defaults))
        defaults.set(false, forKey: HealthInsightsSettings.showHealthAgeKey)
        #expect(!HealthInsightsSettings.isShown(HealthInsightsSettings.showHealthAgeKey, in: defaults))
        #expect(HealthInsightsSettings.showHealthAgeKey == "showHealthAge")
        #expect(HealthInsightsSettings.showDietQualityScoreKey == "showDietQualityScore")
    }

    @Test func switchesSurviveABackupAndRestore() {
        let phone = makeDefaults()
        phone.set(false, forKey: HealthInsightsSettings.showHealthAgeKey)
        phone.set(false, forKey: HealthInsightsSettings.showDietQualityScoreKey)
        #expect(CloudBackupPolicy.include(HealthInsightsSettings.showHealthAgeKey))
        #expect(CloudBackupPolicy.include(HealthInsightsSettings.showDietQualityScoreKey))
        let values = CloudBackupService(defaults: phone).snapshotValues()
        #expect(values[HealthInsightsSettings.showHealthAgeKey]?.b == false)

        let newPhone = makeDefaults()
        CloudBackupService(defaults: newPhone).applyValues(values)
        #expect(!HealthInsightsSettings.isShown(HealthInsightsSettings.showHealthAgeKey, in: newPhone))
        #expect(!HealthInsightsSettings.isShown(HealthInsightsSettings.showDietQualityScoreKey, in: newPhone))

        // A backup taken before the switches existed leaves them on.
        let older = makeDefaults()
        older.set(false, forKey: HealthInsightsSettings.showHealthAgeKey)
        CloudBackupService(defaults: older).applyValues(["weightUnit": .string("kg")])
        #expect(HealthInsightsSettings.isShown(HealthInsightsSettings.showHealthAgeKey, in: older))
    }

    // MARK: - String table

    private static let catalogURL = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent()
        .deletingLastPathComponent()
        .appendingPathComponent("calorietracker/HealthInsights.xcstrings")

    @Test func everyStringIsTranslatedInEveryAppLanguage() throws {
        let data = try Data(contentsOf: Self.catalogURL)
        let catalog = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        let strings = try #require(catalog["strings"] as? [String: [String: Any]])
        #expect(strings.count >= 60)
        for (key, entry) in strings {
            let localizations = entry["localizations"] as? [String: Any] ?? [:]
            for language in LocalizationCatalogTests.appLanguages + ["en"] {
                let forms = LocalizationCatalogTests.translatedForms(localizations[language])
                #expect(!forms.isEmpty, "\(language) is missing \(key)")
                for form in forms {
                    #expect(
                        LocalizationCatalogTests.formatArguments(form) == LocalizationCatalogTests.formatArguments(key),
                        "\(language) \(form) does not match the arguments of \(key)"
                    )
                    if language != "en" && key.count > 12 {
                        #expect(form != key, "\(language) copies the English for \(key)")
                    }
                    if language == "uk" {
                        #expect(!form.lowercased().contains(where: { "ыэъё".contains($0) }), "uk \(key) uses Russian letters: \(form)")
                    }
                }
            }
        }
    }

    @Test func compiledTableShipsInEveryLanguage() throws {
        let missing = "\u{0}missing"
        let keys = ["Health age", "Diet quality score", "Your age: %lld", "Furthest from its guideline: %@", "%@ of your water goal"]
        for language in LocalizationCatalogTests.appLanguages {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            for key in keys {
                let value = bundle.localizedString(forKey: key, value: missing, table: HealthInsightsText.table)
                #expect(value != missing, "\(language) is missing \(key)")
            }
        }
    }

    @Test func countedLinesFollowPluralRules() throws {
        func format(_ key: String, _ language: String, _ count: Int) throws -> String {
            let bundle = try LocalizationCatalogTests.languageBundle(language, in: .main)
            let format = bundle.localizedString(forKey: key, value: nil, table: HealthInsightsText.table)
            return String(format: format, locale: Locale(identifier: language), arguments: [Int64(count)])
        }
        #expect(try format("%lld scored days", "ru", 1) == "1 оценённый день")
        #expect(try format("%lld scored days", "ru", 3) == "3 оценённых дня")
        #expect(try format("%lld scored days", "ru", 5) == "5 оценённых дней")
        #expect(try format("%lld scored days", "pl", 22) == "22 ocenione dni")
        #expect(try format("%lld steps a day", "uk", 2) == "2 кроки на день")
        #expect(try format("%lld steps a day", "cs", 5) == "5 kroků denně")
        #expect(try format("%lld steps a day", "de", 1) == "1 Schritt pro Tag")
    }
}