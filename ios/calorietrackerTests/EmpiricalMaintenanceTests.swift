import Foundation
import Testing
@testable import calorietracker

/// Maintenance worked out from the diary and the scale: what it takes to say
/// anything, and that what it says is the arithmetic of energy balance.
struct EmpiricalMaintenanceTests {
    @Test func maintenanceChangesPersistByDiaryDay() throws {
        let suite = "maintenance-\(UUID())"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let zone = try #require(TimeZone(secondsFromGMT: 19_800))
        let first = try #require(ISO8601DateFormatter().date(from: "2026-12-14T19:00:00Z"))
        func save(_ kcal: Int, _ date: Date) -> [MaintenanceRecord] {
            MaintenanceRecord.record(calories: kcal, now: date, zone: zone, defaults: defaults)
        }
        let original = save(2400, first)
        let weekLater = first.addingTimeInterval(7 * 86_400)
        #expect(save(2400, weekLater) == original)
        _ = save(2300, weekLater)
        let revised = weekLater.addingTimeInterval(600)
        let history = save(2200, revised)
        #expect(history.count == 2)
        #expect(MaintenanceRecord.effective(in: history, on: first.addingTimeInterval(-3600), zone: zone) == nil)
        #expect(MaintenanceRecord.effective(in: history, on: weekLater.addingTimeInterval(-3600), zone: zone) == original.first)
        #expect(MaintenanceRecord.effective(in: history, on: weekLater, zone: zone)?.calories == 2200)
        #expect(save(2200, revised.addingTimeInterval(86_400)).last?.updatedAt == revised)
    }

    @Test func reconstructionIgnoresLaterMeasurements() {
        var profile = UserProfile.default
        profile.weightKg = 80
        profile.bodyFatPercentage = 0.25
        var prior = profile
        prior.weightKg = 70
        prior.bodyFatPercentage = 0.18
        let value = MaintenanceRecord.reconstructedCalories(
            on: day(1), foods: [],
            weights: [.init(date: day(1), weightKg: 70), .init(date: today, weightKg: 80)],
            bodyFat: [.init(date: day(2), bodyFatFraction: 0.18), .init(date: today, bodyFatFraction: 0.25)],
            profile: profile
        )
        #expect(value == prior.maintenanceBreakdown.maintenanceCalories)
    }

    private let calendar = Calendar.current
    private var today: Date { calendar.startOfDay(for: Date(timeIntervalSince1970: 1_796_000_000)) }
    private var now: Date { today.addingTimeInterval(9 * 3600) }

    private func day(_ back: Int) -> Date { calendar.date(byAdding: .day, value: -back, to: today)! }

    /// `count` completed days ending yesterday, each eating `calories` give or take `wobble`.
    private func diary(_ count: Int, calories: Int, wobble: Int = 0, completeEvery: Int = 1) -> [EmpiricalMaintenance.Day] {
        (1...count).map { back in
            .init(date: day(back), calories: calories + (back % 2 == 0 ? wobble : -wobble), isComplete: back % completeEvery == 0)
        }
    }

    /// A weigh-in every `every` days over `span` days, on a line ending at `end` kg with `noise` kg of scatter.
    private func scale(span: Int, every: Int = 1, end: Double, weeklyChange: Double, noise: Double = 0) -> [EmpiricalMaintenance.WeighIn] {
        stride(from: span, through: 0, by: -every).map { back in
            let trend = end - weeklyChange / 7 * Double(back)
            return .init(date: day(back).addingTimeInterval(7 * 3600), kg: trend + (back % 2 == 0 ? noise : -noise))
        }
    }

    @Test func intakeCountsOnlyOverTheDaysTheWeighInsCover() throws {
        // Flat weight on 2,400 for three weeks, weighed daily; then eight days on 1,400 with no weigh-in.
        let days = (1...28).map { back in EmpiricalMaintenance.Day(date: day(back), calories: back <= 8 ? 1_400 : 2_400, isComplete: true) }
        let weighIns = (8...28).map { back in EmpiricalMaintenance.WeighIn(date: day(back), kg: 70 + (back % 2 == 0 ? 0.2 : -0.2)) }
        let estimate = try #require(EmpiricalMaintenance.estimate(
            days: days, weighIns: weighIns, formulaCalories: 2_400, now: now, calendar: calendar
        ))
        #expect(abs(estimate.caloriesFromDataAlone - 2_400) <= 80, "the later diet is not set against the earlier weight")
        #expect(estimate.completeDays == 21)
    }

    @Test func steadyWeightMeansMaintenanceIsWhatWasEaten() throws {
        let estimate = try #require(EmpiricalMaintenance.estimate(
            days: diary(60, calories: 2_400), weighIns: scale(span: 60, end: 70, weeklyChange: 0, noise: 0.3),
            formulaCalories: 2_400, now: now, calendar: calendar
        ))
        #expect(abs(estimate.calories - 2_400) <= 20)
        #expect(abs(estimate.weeklyChangeKg) < 0.05)
    }

    @Test func losingWeightMeansMoreWasBurnedThanEaten() throws {
        // 2,000 kcal a day while losing half a kilo a week: 550 kcal a day came out of the body.
        let estimate = try #require(EmpiricalMaintenance.estimate(
            days: diary(56, calories: 2_000, wobble: 150), weighIns: scale(span: 56, end: 70, weeklyChange: -0.5, noise: 0.25),
            formulaCalories: 2_550, now: now, calendar: calendar
        ))
        #expect(abs(estimate.caloriesFromDataAlone - 2_550) <= 40)
        #expect(abs(estimate.weeklyChangeKg + 0.5) < 0.05)
        #expect(estimate.margin <= 150, "eight steady weeks pin it down")
        // Gaining at 0.25 kg a week on 2,800: 275 kcal a day went into the body.
        let gaining = try #require(EmpiricalMaintenance.estimate(
            days: diary(56, calories: 2_800), weighIns: scale(span: 56, end: 70, weeklyChange: 0.25, noise: 0.25),
            formulaCalories: 2_500, now: now, calendar: calendar
        ))
        #expect(abs(gaining.caloriesFromDataAlone - 2_525) <= 40)
    }

    @Test func theDataDecidesWhenThereIsPlentyAndTheFormulaTempersItWhenThereIsLittle() throws {
        // The formula says 2,200; the logs say 2,600.
        let plenty = try #require(EmpiricalMaintenance.estimate(
            days: diary(90, calories: 2_600, wobble: 100), weighIns: scale(span: 90, end: 70, weeklyChange: 0, noise: 0.2),
            formulaCalories: 2_200, now: now, calendar: calendar
        ))
        let little = try #require(EmpiricalMaintenance.estimate(
            days: diary(28, calories: 2_600, wobble: 400), weighIns: scale(span: 28, every: 4, end: 70, weeklyChange: 0, noise: 0.5),
            formulaCalories: 2_200, now: now, calendar: calendar
        ))
        #expect(plenty.calories > little.calories, "more data, closer to what the data says")
        #expect(plenty.calories >= 2_550)
        #expect((2_200...2_600).contains(little.calories))
        #expect(plenty.margin < little.margin)
        #expect(plenty.windowDays > little.windowDays)
    }

    @Test func tooLittleOrTooPatchyDataSaysNothing() {
        let weights = scale(span: 60, end: 70, weeklyChange: 0, noise: 0.3)
        func estimate(_ days: [EmpiricalMaintenance.Day], _ weighIns: [EmpiricalMaintenance.WeighIn], formula: Double = 2_400) -> EmpiricalMaintenance? {
            EmpiricalMaintenance.estimate(days: days, weighIns: weighIns, formulaCalories: formula, now: now, calendar: calendar)
        }
        #expect(estimate(diary(10, calories: 2_400), weights) == nil, "ten days of food")
        #expect(estimate(diary(60, calories: 2_400, completeEvery: 3), weights) == nil, "two days in three missing")
        #expect(estimate(diary(60, calories: 2_400), Array(weights.suffix(3))) == nil, "three weigh-ins")
        #expect(estimate(diary(60, calories: 2_400), scale(span: 8, end: 70, weeklyChange: 0)) == nil, "a week of weigh-ins")
        #expect(estimate(diary(60, calories: 2_400), []) == nil)
        #expect(estimate([], weights) == nil)
        // Weigh-ins that jump about by kilos leave it too uncertain to state.
        #expect(estimate(diary(28, calories: 2_400), scale(span: 28, every: 5, end: 70, weeklyChange: 0, noise: 2.5)) == nil)
        // A diary that would put maintenance at half the formula is a diary with holes in it.
        #expect(estimate(diary(60, calories: 1_100), weights) == nil)
        #expect(estimate(diary(60, calories: 2_400), weights, formula: 0) == nil)
    }

    @Test func todayIsLeftOutOfTheDiaryButNotOfTheScale() throws {
        // Today's diary is half written; today's weigh-in is a whole measurement.
        var days = diary(42, calories: 2_400)
        days.append(.init(date: today, calories: 300, isComplete: true))
        let estimate = try #require(EmpiricalMaintenance.estimate(
            days: days, weighIns: scale(span: 42, end: 70, weeklyChange: 0, noise: 0.2),
            formulaCalories: 2_400, now: now, calendar: calendar
        ))
        #expect(abs(estimate.calories - 2_400) <= 20)
        // With a scale this steady the last four weeks are enough: 28 days and today.
        #expect(estimate.weighInDays == 29)
    }

    @Test func severalWeighInsOnADayAreOnePoint() throws {
        var weighIns = scale(span: 42, end: 70, weeklyChange: 0, noise: 0.2)
        weighIns += (0..<20).map { .init(date: day(3).addingTimeInterval(Double($0) * 60), kg: 74) }
        let estimate = try #require(EmpiricalMaintenance.estimate(
            days: diary(42, calories: 2_400), weighIns: weighIns, formulaCalories: 2_400, now: now, calendar: calendar
        ))
        #expect(estimate.weighInDays == 43, "twenty readings in one morning do not outvote the other days")
    }
}
