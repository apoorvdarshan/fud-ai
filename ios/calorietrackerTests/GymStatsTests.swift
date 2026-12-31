import Foundation
import Testing
@testable import calorietracker

/// Strength training over time, by shared/gym-stats/README.md and cases.json.
@MainActor
struct GymStatsTests {
    private let calendar = Calendar.shared()
    private let us = Locale(identifier: "en_US")

    private func shared() throws -> SharedExample {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/gym-stats/cases.json")
        return SharedExample(value: try JSONSerialization.jsonObject(with: Data(contentsOf: url)))
    }

    private func session(_ key: String, _ exercises: [StrengthCompletedExercise], completedAt: Date = .distantPast) -> StrengthWorkoutSession {
        StrengthWorkoutSession(
            diaryDate: StrengthWorkoutDate.date(for: key)!, diaryDateKey: key, startedAt: completedAt, completedAt: completedAt,
            durationSeconds: 0, exercises: exercises
        )
    }

    private func exercise(
        _ id: String, name: String? = nil, muscles: [String] = [], _ sets: [(weight: String, unit: String, reps: String)]
    ) -> StrengthCompletedExercise {
        StrengthCompletedExercise(
            itemID: id, name: name ?? id, targetMuscles: muscles, equipment: "",
            sets: sets.enumerated().map {
                StrengthCompletedSet(setNumber: $0.offset + 1, weight: $0.element.weight, weightUnit: $0.element.unit, reps: $0.element.reps, rpe: "")
            }
        )
    }

    private func sharedDays(_ file: SharedExample) throws -> [GymDay] {
        var workouts: [String: StrengthWorkoutSession] = [:]
        var cardio: Set<String> = []
        for day in file.days.list {
            let key = try #require(day.date.string)
            workouts[key] = session(key, day.exercises.list.map { item in
                if item.cardio.bool == true { cardio.insert(item.itemID.string!) }
                return exercise(item.itemID.string!, name: item.name.string, muscles: item.targetMuscles.strings, item.sets.list.map {
                    ($0.weight.string!, $0.weightUnit.string!, $0.reps.string!)
                })
            })
        }
        return GymStats.days(workouts: workouts, isCardio: { cardio.contains($0) }, now: calendar.sharedDate("2026-12-02"), calendar: calendar)
    }

    // MARK: - The shared file

    @Test func weeksMatchTheSharedFile() throws {
        let file = try shared()
        let days = try sharedDays(file), tolerance = try #require(file.tolerance.double)
        #expect(!file.weeks.list.isEmpty)
        for example in file.weeks.list {
            let calendar = WeeklyRecap.calendar(weekStartsOnMonday: example.firstDay.string == "monday", base: calendar)
            let range = calendar.sharedDate(example.from.string!)...calendar.sharedDate(example.to.string!)
            let weeks = GymStats.weeks(days, in: range, calendar: calendar)
            #expect(weeks.count == example.expected.list.count)
            for (week, expected) in zip(weeks, example.expected.list) {
                #expect(calendar.sharedDay(week.start) == expected.start.string)
                #expect(week.workouts == expected.workouts.int)
                #expect(week.sets == expected.sets.int)
                #expect(isClose(week.volumeKg, expected.volumeKg.double, within: tolerance))
            }
        }
    }

    @Test func musclesMatchTheSharedFile() throws {
        let file = try shared()
        let range = calendar.sharedDate("2026-11-02")...calendar.sharedDate("2026-12-02")
        #expect(GymStats.muscleSets(try sharedDays(file), in: range) == file.musclesSets.fields.compactMapValues(\.int))
    }

    @Test func exercisesMatchTheSharedFile() throws {
        let file = try shared()
        let days = try sharedDays(file), tolerance = try #require(file.tolerance.double)
        #expect(!file.exercises.fields.isEmpty)
        for (id, expected) in file.exercises.fields {
            // Only the exercise without an id is found by its name.
            let known = file.days.list.flatMap(\.exercises.list).contains { $0.itemID.string == id }
            let stats = GymStats.exercise(
                itemID: known ? id : "", normalizedName: StrengthExerciseLiftHistory.normalizedName(id), in: days
            )
            #expect(stats.chart.rawValue == expected.chart.string)
            #expect(stats.points.map { calendar.sharedDay($0.date) } == expected.points.list.compactMap(\.date.string))
            for (point, value) in zip(stats.points, expected.points.list) {
                #expect(isClose(point.value, (value["value"].double), within: tolerance), "\(id)")
            }
            let records = expected.records
            for (record, name) in [(stats.heaviest, "heaviest"), (stats.mostReps, "mostReps")] {
                #expect((record == nil) == records[name].isNull, "\(id) \(name)")
                #expect(record?.set.reps == records[name]["reps"].int)
                #expect(isClose(record?.set.weightKg, records[name]["weightKg"].double, within: tolerance))
                #expect(record.map { calendar.sharedDay($0.date) } == records[name]["date"].string)
            }
            for (record, name, field) in [(stats.bestEstimated, "bestEstimated", "weightKg"), (stats.bestVolume, "bestVolume", "volumeKg")] {
                #expect(isClose(record?.kg, records[name][field].double, within: tolerance), "\(id) \(name)")
                #expect(record.map { calendar.sharedDay($0.date) } == records[name]["date"].string)
            }
        }
    }

    // MARK: - Around the shared rules

    @Test func thisWeekIsComparedWithTheFourBefore() throws {
        let monday = WeeklyRecap.calendar(weekStartsOnMonday: true, base: calendar)
        let comparison = GymStats.comparison(try sharedDays(shared()), now: monday.sharedDate("2026-12-02T10:00"), calendar: monday)
        #expect(comparison.thisWeek.sets == 4)
        #expect(comparison.before.map(\.workouts) == [2, 1, 0, 1])
        #expect(GymStats.comparison([], now: monday.sharedDate("2026-12-02"), calendar: monday).before.map(\.sets) == [0, 0, 0, 0])
    }

    @Test func exercisesAreListedLatestFirstOnceEach() throws {
        let days = try sharedDays(shared())
        let all = GymStats.exercises(days, in: calendar.sharedDate("2026-11-02")...calendar.sharedDate("2026-12-02"))
        #expect(all.map(\.exercise.name) == ["my curl", "Pull-Up", "No Muscle", "Bench Press", "Squat"])
        #expect(all.map { calendar.sharedDay($0.date) }.last == "2026-11-11")
        #expect(GymStats.exercises(days, in: calendar.sharedDate("2026-11-10")...calendar.sharedDate("2026-11-12")).map(\.exercise.itemID) == ["Squat"])
    }

    @Test func aWeeklyAverageCountsFromTheFirstWorkoutUpToToday() throws {
        // The first workout is on 2026-11-02, today is 2026-12-02.
        let days = try sharedDays(shared())
        func weeks(_ from: String, _ to: String) -> Double {
            GymStats.weekCount(
                days, in: calendar.sharedDate(from)...calendar.sharedDate(to),
                now: calendar.sharedDate("2026-12-02T10:00"), calendar: calendar
            )
        }
        #expect(weeks("2025-12-03", "2026-12-02") == 31.0 / 7)
        #expect(weeks("2026-10-05", "2026-11-15") == 2)
        #expect(weeks("2026-10-05", "2026-11-03") == 1)
        #expect(weeks("2026-11-19", "2026-12-20") == 2)
        // A break after the first workout still counts.
        #expect(weeks("2026-11-12", "2026-11-25") == 2)
        #expect(weeks("2026-11-02", "2026-11-08") == 1)
        #expect(weeks("2026-11-02", "2026-11-29") == 4)
        #expect(weeks("2026-11-02", "2026-11-02") == 1)
    }

    @Test func theSectionNeedsACountedSetInTheLastYear() {
        func isAvailable(_ key: String, reps: String = "5") -> Bool {
            let workouts = [key: session(key, [exercise("Bench", [("60", "kg", reps)])])]
            let now = calendar.sharedDate("2026-12-02")
            return GymStats.isAvailable(GymStats.days(workouts: workouts, isCardio: { _ in false }, now: now, calendar: calendar), now: now, calendar: calendar)
        }
        #expect(isAvailable("2025-12-02"))
        #expect(!isAvailable("2025-12-01"))
        #expect(!isAvailable("2026-12-01", reps: ""))
        #expect(!isAvailable("2026-12-03"))
        #expect(ProgressMetric.available(bodyFatAvailable: false, workoutBurnAvailable: true, strengthAvailable: true, distanceAvailable: true)
            == [.weight, .workouts, .strength, .distance])
    }

    @Test func weightsAreShownInTheChosenUnit() {
        #expect(GymStats.weight(96.25, unit: .kg, locale: us).hasPrefix("96.3 "))
        #expect(GymStats.weight(85, unit: .kg, locale: us).hasPrefix("85 "))
        #expect(GymStats.weight(102.0583, unit: .lbs, locale: us).hasPrefix("225 "))
        #expect(GymStats.volume(1_212.5, unit: .kg, locale: us).hasPrefix("1,213 "))
    }

    @Test func theStoreUsesTheWorkoutOfTheLiftHistoryAndLeavesOutCardio() {
        let store = StrengthWorkoutStore(defaults: UserDefaults(suiteName: "gym-stats-\(UUID())")!)
        #expect(store.gymDays.isEmpty)
        let today = Date.now
        for (id, category) in [("Bench", "strength"), ("Running_Outdoor", "cardio")] {
            var planned = StrengthPlannedExercise(item: ExerciseLibraryItem(id: id, name: id, category: category))
            planned.sets = [StrengthPlannedSet(weight: "60", weightUnit: "kg", reps: "5")]
            store.addPlannedExercise(planned, on: today)
        }
        store.completeWorkout(on: today, startedAt: today, elapsedSeconds: 60, weightUnit: .kg)
        #expect(store.gymDays.map { $0.exercises.map(\.itemID) } == [["Bench"]])

        let bench = store.exercises(for: today)[0]
        store.updateSet(exerciseID: bench.id, setID: bench.sets[0].id, on: today, reps: "8")
        store.completeWorkout(on: today, startedAt: today, completedAt: today.addingTimeInterval(60), elapsedSeconds: 60, weightUnit: .kg)
        #expect(store.gymDays.flatMap(\.exercises).flatMap(\.sets) == [GymSet(weightKg: 60, reps: 8)])
    }

    @Test func everyTextIsTranslated() throws {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("calorietracker/GymStats.xcstrings")
        let catalog = SharedExample(value: try JSONSerialization.jsonObject(with: Data(contentsOf: url)))
        #expect(!catalog["strings"].fields.isEmpty)
        for (key, entry) in catalog["strings"].fields {
            #expect(Set(entry.localizations.fields.keys) == Set(LocalizationCatalogTests.appLanguages + ["en"]), "\(key)")
        }
    }
}
