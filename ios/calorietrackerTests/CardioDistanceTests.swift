import Foundation
import HealthKit
import Testing
@testable import calorietracker

/// Distance, pace and speed, by shared/cardio/README.md and activities.json.
@MainActor
struct CardioDistanceTests {
    private let us = Locale(identifier: "en_US")
    private let run = ExerciseLibraryItem(id: "Running_Outdoor", name: "Running, Outdoor", category: "cardio")
    private let bench = ExerciseLibraryItem(id: "Bench", name: "Bench press", category: "strength")
    private var calendar: Calendar { WeeklyRecap.calendar(weekStartsOnMonday: true) }

    private func shared() throws -> SharedExample {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/cardio/activities.json")
        return SharedExample(value: try JSONSerialization.jsonObject(with: Data(contentsOf: url)))
    }

    private func store(_ defaults: UserDefaults? = nil) -> StrengthWorkoutStore {
        StrengthWorkoutStore(defaults: defaults ?? UserDefaults(suiteName: "cardio-distance-\(UUID())")!)
    }

    private func day(_ key: String) -> Date { StrengthWorkoutDate.date(for: key)! }

    private func planned(_ id: String = "Running_Outdoor", meters: Double?, seconds: Double? = nil) -> StrengthPlannedExercise {
        var exercise = StrengthPlannedExercise(item: ExerciseLibraryItem(id: id, name: id, category: "cardio"))
        exercise.distanceMeters = meters
        exercise.timer = seconds.map { StrengthExerciseTimer(accumulatedSeconds: $0, savedDurationSeconds: $0) }
        return exercise
    }

    private func imported(_ key: String, _ activity: HKWorkoutActivityType = .running, meters: Double?, seconds: Int = 1_500) -> ImportedHealthWorkout {
        ImportedHealthWorkout(
            id: UUID(), activityTypeRaw: activity.rawValue, activityTitle: "Running", startedAt: day(key),
            endedAt: day(key).addingTimeInterval(Double(seconds)), durationSeconds: seconds, totalEnergyBurned: nil,
            sourceName: nil, deviceName: nil, diaryDateKey: key, distanceMeters: meters
        )
    }

    // MARK: - The shared file

    @Test func sportsAndRatesMatchTheSharedFile() throws {
        let activities = try shared().activities.list
        #expect(activities.count == CardioDistance.sports.count)
        for activity in activities {
            let id = try #require(activity.id.string)
            let sport = try #require(CardioDistance.sport(itemID: id))
            #expect(sport.rawValue == activity.sport.string)
            #expect(sport.rate.rawValue == activity.rate.string)
        }
        #expect(CardioDistance.sport(itemID: "Rope_Jumping") == nil)
    }

    @Test func sharedExamplesShowTheSameRate() throws {
        let examples = try shared().examples.list
        #expect(!examples.isEmpty)
        for example in examples {
            let name = try #require(example.rate.string)
            let rate = try #require(CardioRate(rawValue: name))
            let value = CardioDistance.rateValue(
                rate, meters: (example.distanceMeters.value as? NSNumber)?.doubleValue,
                seconds: (example.seconds.value as? NSNumber)?.doubleValue, metric: example.imperial.value as? Bool == false
            )
            let shown = try #require(value)
            #expect(CardioDistance.rateText(rate, value: shown, locale: us) == example.shown.string)
        }
    }

    // MARK: - Numbers

    @Test func onlyRealDistancesCount() {
        #expect(CardioDistance.valid(1_000_000) == 1_000_000)
        for bad in [0, -5, 1_000_001, .nan, .infinity] as [Double] { #expect(CardioDistance.valid(bad) == nil) }
        #expect(CardioDistance.meters(fromKilometers: 5.25) == 5_250)
        #expect(CardioDistance.meters(fromKilometers: "5,5") == 5_500)
        for bad in [true, "far", NSNull(), -1, 1_001] as [Any] { #expect(CardioDistance.meters(fromKilometers: bad) == nil) }
        #expect(CardioDistance.rate(.run, meters: 5_000, seconds: nil, metric: true) == nil)
        #expect(CardioDistance.rate(.run, meters: nil, seconds: 1_500, metric: true) == nil)
        #expect(CardioDistance.rate(.run, meters: 5_000, seconds: 0, metric: true) == nil)
    }

    @Test func typingKeepsWhatCanBeADistance() {
        func typed(_ text: String, _ unit: CardioDistanceUnit = .kilometers, previous: String = "") -> String {
            CardioDistance.sanitizedInput(text, previous: previous, unit: unit)
        }
        #expect(typed("5.") == "5.")
        #expect(typed("5,257") == "5.25")
        #expect(typed("٥٫٥") == "5.5")
        #expect(typed("1.2.3") == "1.23")
        #expect(typed("15.5", .meters) == "155")
        #expect(typed("1001", previous: "100") == "100")
        #expect(CardioDistance.meters(fromInput: "3.1", unit: .miles).map { Int($0.rounded()) } == 4_989)
        #expect(CardioDistance.meters(fromInput: "", unit: .kilometers) == nil)
        #expect(CardioDistance.meters(fromInput: "0", unit: .kilometers) == nil)
        #expect(CardioDistance.input(5_250, unit: .kilometers) == "5.25")
        #expect(CardioDistance.input(5_000, unit: .kilometers) == "5")
        #expect(CardioDistance.input(1_500, unit: .meters) == "1500")
        #expect(CardioDistance.distance(42_195, sport: .run, metric: true, locale: us).hasPrefix("42.2 "))
    }

    @Test func timeBoxesReadAndWriteHoursMinutesAndSeconds() {
        #expect(CardioTimeInput(totalSeconds: 3_900) == CardioTimeInput(hours: "1", minutes: "05", seconds: "00"))
        #expect(CardioTimeInput(totalSeconds: 1_500) == CardioTimeInput(minutes: "25", seconds: "00"))
        #expect(CardioTimeInput(totalSeconds: nil).totalSeconds == nil)
        #expect(CardioTimeInput(minutes: "90").totalSeconds == 5_400)
        #expect(CardioTimeInput(minutes: "0", seconds: "0").totalSeconds == nil)
        #expect(CardioTimeInput(hours: "999").totalSeconds == 86_400)
        #expect(CardioTimeInput.sanitized("1a2-345") == "123")
        #expect(CardioDistance.durationText(3_661) == "1:01:01")
        #expect(CardioDistance.durationText(1_500) == "25:00")
    }

    // MARK: - The diary

    @Test func aDistanceAndATypedTimeAreSavedAndReloaded() throws {
        let defaults = UserDefaults(suiteName: "cardio-distance-\(UUID())")!
        let store = store(defaults)
        let date = day("2026-07-20")
        let exercise = StrengthPlannedExercise(item: run)
        store.addPlannedExercise(exercise, on: date)
        store.setTimerIntensity(.vigorous, exerciseID: exercise.id, on: date)
        store.setDistance(5_000, exerciseID: exercise.id, on: date)
        store.setTimerSeconds(1_500, exerciseID: exercise.id, on: date)

        let saved = try #require(self.store(defaults).exercises(for: date).first)
        #expect(saved.distance == 5_000)
        #expect(saved.savedSeconds == 1_500)
        #expect(saved.timer?.intensity == .vigorous)

        store.setDistance(-1, exerciseID: exercise.id, on: date)
        store.setTimerSeconds(nil, exerciseID: exercise.id, on: date)
        let cleared = try #require(store.exercises(for: date).first)
        #expect(cleared.distance == nil)
        #expect(cleared.savedSeconds == nil)
        #expect(cleared.timer?.hasStarted == false)
        #expect(cleared.timer?.intensity == .vigorous)
    }

    @Test func aLaterDistanceReachesTheCompletedWorkoutAndKeepsItsCalories() throws {
        let store = store()
        let date = day("2026-07-20")
        let first = planned(meters: 3_000, seconds: 1_200), second = planned(meters: nil, seconds: 900)
        store.addPlannedExercise(first, on: date)
        store.addPlannedExercise(second, on: date)
        store.upsertCalculatedWorkout(on: date, caloriesBurned: 300, weightUnit: .kg)
        store.setDistance(2_000, exerciseID: second.id, on: date)

        let session = try #require(store.latestSession(on: date))
        #expect(session.exercises.map(\.distance) == [3_000, 2_000])
        #expect(session.caloriesBurned == 300)
        // The time decides the calories, so a new time asks for them again.
        store.setTimerSeconds(1_000, exerciseID: second.id, on: date)
        #expect(store.caloriesBurned(on: date) == nil)
    }

    @Test func copiesAndRoutinesKeepTheDistanceOnlyWithTheirDetails() throws {
        let exercise = planned(meters: 5_000, seconds: 1_500)
        #expect(exercise.copiedForNewDay(includeSetDetails: true).distance == 5_000)
        #expect(exercise.copiedForNewDay().distanceMeters == nil)

        let routine = StrengthWorkoutRoutinePlanner.template(from: [exercise])
        #expect(routine[0].distance == 5_000)
        #expect(routine[0].timer == nil)
        #expect(StrengthWorkoutRoutinePlanner.merged(day: [], routine: routine)[0].distance == 5_000)
        #expect(StrengthWorkoutRoutinePlanner.merged(day: [planned(meters: nil)], routine: routine)[0].distance == 5_000)
        #expect(StrengthWorkoutRoutinePlanner.merged(day: [planned(meters: 7_000)], routine: routine)[0].distance == 7_000)
    }

    @Test func workoutsSavedBeforeDistancesStillLoad() throws {
        func withoutDistance<T: Codable>(_ value: T) throws -> T {
            var object = try #require(JSONSerialization.jsonObject(with: JSONEncoder().encode(value)) as? [String: Any])
            #expect(object.removeValue(forKey: "distanceMeters") != nil)
            return try JSONDecoder().decode(T.self, from: JSONSerialization.data(withJSONObject: object))
        }
        #expect(try withoutDistance(planned(meters: 5_000)).distance == nil)
        #expect(try withoutDistance(imported("2026-07-20", meters: 5_000)).distance == nil)
        #expect(try withoutDistance(StrengthCompletedExercise(
            itemID: run.id, name: run.name, targetMuscles: [], equipment: "", sets: [], distanceMeters: 5_000
        )).distance == nil)
    }

    // MARK: - Text, Coach and voice

    @Test func theTextLoggerFillsDistanceAndTime() throws {
        func parse(_ distance: String, id: String = "Running_Outdoor") throws -> StrengthPlannedExercise {
            let text = #"{"date":"2026-07-20","exercises":[{"exercise_id":"\#(id)","name":"x","minutes":25,"distance_km":\#(distance),"unit":"kg","sets":[]}]}"#
            let library = [run, bench]
            return try #require(WorkoutTextDraft.parse(text, library: library, today: day("2026-07-21"))
                .planned(library: library, today: day("2026-07-21")).first)
        }
        let logged = try parse("5")
        #expect(logged.distance == 5_000)
        #expect(logged.savedSeconds == 1_500)
        for bad in ["null", "-2", "0", "5000", "true", "\"far\""] {
            let exercise = try parse(bad)
            #expect(exercise.distance == nil && exercise.savedSeconds == 1_500, "\(bad)")
        }
        #expect(try parse("5", id: "Bench").distance == nil)
        #expect(WorkoutTextDraft.prompt(description: "ran 5 km in 25 minutes", selectedDate: .now, unit: .kg, library: [run]).contains("distance_km"))
    }

    @Test func coachReadsTheDistanceAndProposesOne() throws {
        let exercise = planned(meters: 5_004, seconds: 1_500)
        let completed = StrengthCompletedExercise(
            itemID: run.id, name: run.name, targetMuscles: [], equipment: "", sets: [], durationSeconds: 1_500, distanceMeters: 5_004
        )
        let date = day("2026-07-20")
        let collector = CoachExerciseProposalCollector()
        let tools = CoachTools(
            weights: [], bodyFats: [], foods: [],
            workoutSessions: [StrengthWorkoutSession(
                diaryDate: date, startedAt: date, completedAt: date, durationSeconds: 0, exercises: [completed], caloriesBurned: 300
            )],
            workoutPlans: [StrengthWorkoutDayPlan(dateKey: "2026-07-20", exercises: [exercise])],
            workoutAccessEnabled: true, exerciseLibrary: [run, bench], proposals: collector
        )
        func call(_ name: String, _ arguments: [String: Any]) throws -> [String: Any] {
            try #require(JSONSerialization.jsonObject(with: Data(tools.execute(name: name, arguments: arguments).utf8)) as? [String: Any])
        }
        func firstExercise(_ value: Any?) -> [String: Any]? { ((value as? [[String: Any]])?.first?["exercises"] as? [[String: Any]])?.first }
        let range = ["from": "2026-07-20", "to": "2026-07-20"]
        #expect(firstExercise(try call("get_workout_plans", range)["plans"])?["distance_km"] as? Double == 5)
        #expect(firstExercise(try call("get_workout_history", range)["workouts"])?["distance_km"] as? Double == 5)
        #expect((try call("get_training_summary", range)["by_exercise"] as? [[String: Any]])?.first?["distance_km"] as? Double == 5)

        _ = try call("propose_add_exercise_to_day", ["catalog_id": run.id, "duration_minutes": 25, "distance_km": 5])
        _ = try call("propose_add_exercise_to_day", ["catalog_id": bench.id, "sets": 3, "distance_km": 5])
        #expect(collector.proposals.map(\.distanceMeters) == [5_000, nil])
        let store = store()
        let entry = CoachExerciseProposalApplier.plannedExercise(for: collector.proposals[0], item: run, entryID: UUID())
        store.addPlannedExercise(entry, on: date)
        #expect(store.exercises(for: date).first?.distance == 5_000)
        let tomorrow = CoachExerciseProposal.dateKey(for: Calendar.current.date(byAdding: .day, value: 1, to: .now)!)
        #expect(try call("propose_add_exercise_to_day", ["catalog_id": run.id, "date": tomorrow, "distance_km": 5])["error"] != nil)
    }

    @Test func voiceLogsARunWithItsDistance() async throws {
        let harness = VoiceAssistantHarness(confirmSaves: false)
        let result = await harness.executor.execute(name: "log_cardio", arguments: ["activity": "running", "minutes": 25, "distance_km": 5])
        #expect(result["ok"] as? Bool == true)
        #expect(result["distance_km"] as? Double == 5)
        #expect(harness.workouts.exercises(for: harness.now).first?.distance == 5_000)
        // An activity without a distance is still logged.
        let rope = await harness.executor.execute(name: "log_cardio", arguments: ["activity": "jump rope", "minutes": 5, "distance_km": 5])
        #expect(rope["ok"] as? Bool == true)
        #expect(rope["distance_km"] == nil)
    }

    // MARK: - Imported workouts

    @Test func anImportedWorkoutTakesTheDistanceItsAppSaved() throws {
        func workout(_ activity: HKWorkoutActivityType, _ distance: HKQuantity?) throws -> ImportedHealthWorkout {
            let start = day("2026-07-20").addingTimeInterval(8 * 3_600)
            return try #require(ImportedHealthWorkout.from(HKWorkout(
                activityType: activity, start: start, end: start.addingTimeInterval(1_500), duration: 1_500,
                totalEnergyBurned: nil, totalDistance: distance, metadata: nil
            )))
        }
        let run = try workout(.running, HKQuantity(unit: .meterUnit(with: .kilo), doubleValue: 5))
        #expect(run.distance.map { Int($0.rounded()) } == 5_000)
        #expect(CardioDistance.summary(sport: run.cardioSport, meters: run.distance, seconds: Double(run.durationSeconds), metric: true)?.hasPrefix("5 ") == true)
        #expect(try workout(.running, nil).distance == nil)
        #expect(try workout(.yoga, nil).cardioSport == nil)
        #expect(try workout(.hiking, nil).cardioSport == .walk)
    }

    // MARK: - Progress

    @Test func aRunLoggedByHandAndImportedCountsOnce() {
        let plans = ["2026-07-20": StrengthWorkoutDayPlan(dateKey: "2026-07-20", exercises: [
            planned(meters: 5_000, seconds: 1_500), planned(meters: 5_100, seconds: 1_600), planned("Bicycling", meters: 5_000),
        ])]
        func entries(_ workouts: [ImportedHealthWorkout]) -> [CardioDistanceEntry] {
            CardioDistanceProgress.entries(plans: plans, sessions: [], imported: workouts, now: day("2026-07-22"), calendar: calendar)
        }
        #expect(entries([]).count == 3)
        // Only the closest of two similar runs is the imported one.
        let one = entries([imported("2026-07-20", meters: 5_090)])
        #expect(one.filter { $0.sport == .run }.map(\.meters).sorted() == [5_000, 5_090])
        #expect(entries([imported("2026-07-20", meters: 8_000)]).count == 4)
        #expect(entries([imported("2026-07-21", meters: 5_000)]).count == 4)
    }

    @Test func aCompletedWorkoutCountsOnlyWithoutItsDiaryDayAndFutureOnesNever() {
        let session = StrengthWorkoutSession(
            diaryDate: day("2026-07-20"), diaryDateKey: "2026-07-20", startedAt: day("2026-07-20"), completedAt: day("2026-07-20"), durationSeconds: 0,
            exercises: [StrengthCompletedExercise(itemID: run.id, name: run.name, targetMuscles: [], equipment: "", sets: [], durationSeconds: 1_500, distanceMeters: 5_000)]
        )
        let plan = StrengthWorkoutDayPlan(dateKey: "2026-07-20", exercises: [planned(meters: 6_000)])
        let future = StrengthWorkoutDayPlan(dateKey: "2026-08-20", exercises: [planned(meters: 9_000)])
        func meters(_ plans: [String: StrengthWorkoutDayPlan]) -> [Double] {
            CardioDistanceProgress.entries(plans: plans, sessions: [session], imported: [], now: day("2026-07-22"), calendar: calendar).map(\.meters)
        }
        #expect(meters([:]) == [5_000])
        #expect(meters(["2026-07-20": plan, "2026-08-20": future]) == [6_000])
    }

    @Test func weeksFollowTheFirstWeekdayAndEmptyOnesCountAsZero() {
        func entry(_ key: String, _ meters: Double, _ seconds: Double? = nil) -> CardioDistanceEntry {
            CardioDistanceEntry(sport: .run, day: day(key), meters: meters, seconds: seconds)
        }
        // 2026-07-19 is a Sunday.
        let entries = [entry("2026-07-01", 4_000, 1_600), entry("2026-07-19", 5_000, 1_500), entry("2026-07-20", 10_000, 3_600), entry("2026-07-21", 2_000)]
        let range = day("2026-06-20")...day("2026-07-22")
        let monday = CardioDistanceProgress.weeks(entries, sport: .run, in: range, calendar: calendar)
        #expect(monday.map(\.meters) == [4_000, 0, 5_000, 12_000])
        // The run without a time doesn't change the pace.
        #expect(monday.last?.rate(.pace, metric: true) == 360)
        #expect(monday[1].rate(.pace, metric: true) == nil)
        let sunday = CardioDistanceProgress.weeks(entries, sport: .run, in: range, calendar: WeeklyRecap.calendar(weekStartsOnMonday: false))
        #expect(sunday.map(\.meters) == [4_000, 0, 0, 17_000])

        let comparison = CardioDistanceProgress.comparison(entries, sport: .run, now: day("2026-07-22"), calendar: calendar)
        #expect(comparison.thisWeek == 12_000)
        #expect(comparison.average == 2_250)
        #expect(CardioDistanceProgress.weeks(entries, sport: .swim, in: range, calendar: calendar).isEmpty)
    }

    @Test func theSectionShowsWithADistanceInTheLastYearMostUsedSportFirst() {
        func isAvailable(_ workouts: [ImportedHealthWorkout]) -> Bool {
            CardioDistanceProgress.isAvailable(plans: [:], sessions: [], imported: workouts, now: day("2026-07-22"), calendar: calendar)
        }
        #expect(!isAvailable([]))
        #expect(!isAvailable([imported("2026-07-20", meters: nil)]))
        #expect(!isAvailable([imported("2025-07-01", meters: 5_000)]))
        #expect(!isAvailable([imported("2026-07-20", .yoga, meters: 5_000)]))
        #expect(isAvailable([imported("2025-08-01", meters: 5_000)]))

        let entries = CardioDistanceProgress.entries(plans: [:], sessions: [], imported: [
            imported("2026-07-18", meters: 5_000), imported("2026-07-19", .cycling, meters: 9_000), imported("2026-07-20", .cycling, meters: 9_000),
        ], now: day("2026-07-22"), calendar: calendar)
        #expect(CardioDistanceProgress.sports(entries, now: day("2026-07-22"), calendar: calendar) == [.ride, .run])
        #expect(ProgressMetric.available(bodyFatAvailable: false, workoutBurnAvailable: true, distanceAvailable: true, stepsAvailable: true)
            == [.weight, .workouts, .distance, .steps])
    }
}
