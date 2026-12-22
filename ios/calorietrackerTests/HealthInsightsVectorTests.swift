import Foundation
import Testing
@testable import calorietracker

/// Checks the diet quality scorer and the health age calculator against the shared vectors that
/// scripts/health_insights_reference.py writes from shared/health-insights/README.md. The
/// Android app checks the same file, so both apps give the same numbers.
@MainActor
struct HealthInsightsVectorTests {
    static let vectorsURL = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent()
        .appendingPathComponent("HealthInsightsVectors.json")

    static func vectors() throws -> [String: Any] {
        let data = try Data(contentsOf: vectorsURL)
        return try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    static func double(_ value: Any?) -> Double? {
        (value as? NSNumber)?.doubleValue
    }

    static func entry(_ json: [String: Any]) -> DietQualityEntry {
        func d(_ key: String) -> Double? { double(json[key]) }
        return DietQualityEntry(
            calories: d("calories") ?? 0, protein: d("protein") ?? 0, carbs: d("carbs") ?? 0, fat: d("fat") ?? 0,
            fiber: d("fiber"), addedSugar: d("addedSugar"), saturatedFat: d("saturatedFat"),
            monounsaturatedFat: d("monounsaturatedFat"), polyunsaturatedFat: d("polyunsaturatedFat"),
            transFat: d("transFat"), sodium: d("sodium"), omega3: d("omega3"),
            potassium: d("potassium"), calcium: d("calcium"), iron: d("iron"), magnesium: d("magnesium"),
            zinc: d("zinc"), vitaminA: d("vitaminA"), vitaminC: d("vitaminC"), vitaminD: d("vitaminD"),
            vitaminE: d("vitaminE"), vitaminK: d("vitaminK"), vitaminB12: d("vitaminB12"), folate: d("folate")
        )
    }

    static func entries(_ value: Any?) -> [DietQualityEntry] {
        (value as? [[String: Any]] ?? []).map(entry)
    }

    static func expectComponents(_ actual: [DietQualityComponent: Double], _ expected: [String: Any]?, _ name: String) {
        let expected = expected ?? [:]
        #expect(Set(actual.keys.map(\.rawValue)) == Set(expected.keys), "\(name): components")
        for (key, value) in expected {
            guard let component = DietQualityComponent(rawValue: key), let want = double(value) else {
                Issue.record("\(name): unknown component \(key)")
                continue
            }
            let got = actual[component] ?? .nan
            #expect(abs(got - want) < 1e-6, "\(name): \(key) \(got) != \(want)")
        }
    }

    @Test func vectorFileIsComplete() throws {
        let vectors = try Self.vectors()
        #expect((vectors["dietQualityDays"] as? [Any])?.count ?? 0 >= 17)
        #expect((vectors["dietQualityPeriods"] as? [Any])?.count ?? 0 >= 5)
        #expect((vectors["healthAge"] as? [Any])?.count ?? 0 >= 20)
    }

    @Test func dietQualityDaysMatchTheReference() throws {
        let days = try #require(try Self.vectors()["dietQualityDays"] as? [[String: Any]])
        for day in days {
            let name = day["name"] as? String ?? "?"
            let expected = try #require(day["expected"] as? [String: Any])
            let result = DietQualityScorer.scoreDay(Self.entries(day["entries"]))
            if expected["scored"] as? Bool == true {
                guard case .scored(let score) = result else {
                    Issue.record("\(name): expected a score, got \(result)")
                    continue
                }
                let want = try #require(Self.double(expected["score"]))
                #expect(abs(score.score - want) < 1e-6, "\(name): \(score.score) != \(want)")
                #expect(score.rounded == expected["rounded"] as? Int, "\(name): rounded")
                Self.expectComponents(score.components, expected["components"] as? [String: Any], name)
            } else {
                #expect(result == .notScored(.init(rawValue: expected["reason"] as? String ?? "")!), "\(name): \(result)")
            }
        }
    }

    @Test func dietQualityPeriodsMatchTheReference() throws {
        let periods = try #require(try Self.vectors()["dietQualityPeriods"] as? [[String: Any]])
        for period in periods {
            let name = period["name"] as? String ?? "?"
            let expected = try #require(period["expected"] as? [String: Any])
            let days = (period["days"] as? [Any] ?? []).map { Self.entries($0) }
            let result = DietQualityScorer.scorePeriod(days)
            #expect(result.scoredDays == expected["scoredDays"] as? Int, "\(name): scored days")
            #expect(result.isAvailable == (expected["available"] as? Bool), "\(name): available")
            guard let summary = result.summary else { continue }
            let want = try #require(Self.double(expected["score"]))
            #expect(abs(summary.score - want) < 1e-6, "\(name): \(summary.score) != \(want)")
            #expect(summary.rounded == expected["rounded"] as? Int, "\(name): rounded")
            #expect(summary.grade.rawValue == expected["grade"] as? String, "\(name): grade")
            #expect(summary.lowest?.rawValue == expected["lowest"] as? String, "\(name): lowest")
            Self.expectComponents(summary.components, expected["components"] as? [String: Any], name)
        }
    }

    @Test func healthAgeMatchesTheReference() throws {
        let people = try #require(try Self.vectors()["healthAge"] as? [[String: Any]])
        for person in people {
            let name = person["name"] as? String ?? "?"
            let json = try #require(person["input"] as? [String: Any])
            let expected = try #require(person["expected"] as? [String: Any])
            let input = HealthAgeInput(
                ageYears: json["ageYears"] as? Int ?? 0,
                sex: HealthAgeSex(rawValue: json["sex"] as? String ?? "") ?? .other,
                heightCm: Self.double(json["heightCm"]) ?? 0,
                weightKg: Self.double(json["weightKg"]) ?? 0,
                activityLevel: try #require(HealthAgeActivityLevel(rawValue: json["activityLevel"] as? String ?? "")),
                bodyFatFraction: Self.double(json["bodyFatFraction"]),
                workoutMinutesPerWeek: Self.double(json["workoutMinutesPerWeek"]),
                stepsPerDay: Self.double(json["stepsPerDay"]),
                dietQualityScore: Self.double(json["dietQualityScore"]),
                waterGoalRatio: Self.double(json["waterGoalRatio"]),
                startWeightKg: Self.double(json["startWeightKg"])
            )
            let result = HealthAgeCalculator.estimate(input)
            guard expected["available"] as? Bool == true else {
                #expect(result == .unavailable(.init(rawValue: expected["reason"] as? String ?? "")!), "\(name): \(result)")
                continue
            }
            guard let estimate = result.estimate else {
                Issue.record("\(name): expected an estimate, got \(result)")
                continue
            }
            let factors = try #require(expected["factors"] as? [String: [String: Any]])
            #expect(estimate.healthAge == Self.double(expected["healthAge"]), "\(name): healthAge \(estimate.healthAge)")
            #expect(estimate.wholeYears == expected["wholeYears"] as? Int, "\(name): wholeYears")
            #expect(estimate.difference == Self.double(expected["difference"]), "\(name): difference \(estimate.difference)")
            #expect(estimate.bmi == Self.double(expected["bmi"]), "\(name): bmi \(estimate.bmi)")
            #expect(estimate.totalYears == Self.double(expected["totalYears"]), "\(name): totalYears \(estimate.totalYears)")
            #expect(estimate.weightYears == Self.double(factors["weight"]?["years"]), "\(name): weight years")
            #expect(estimate.weightSource.rawValue == factors["weight"]?["source"] as? String, "\(name): weight source")
            #expect(estimate.activityYears == Self.double(factors["activity"]?["years"]), "\(name): activity years")
            #expect(estimate.activitySource.rawValue == factors["activity"]?["source"] as? String, "\(name): activity source")
            #expect(estimate.dietYears == Self.double(factors["diet"]?["years"]), "\(name): diet years")
            #expect(estimate.dietUsed == factors["diet"]?["used"] as? Bool, "\(name): diet used")
            #expect(estimate.waterYears == Self.double(factors["water"]?["years"]), "\(name): water years")
            #expect(estimate.waterUsed == factors["water"]?["used"] as? Bool, "\(name): water used")
            #expect(estimate.sinceStartYears == Self.double(expected["sinceStartYears"]), "\(name): since start")
        }
    }

    // MARK: - Rounding and edges the vectors do not reach

    @Test func roundingMatchesTheReference() {
        #expect(HealthInsightsMath.round1(1.25) == 1.3)
        #expect(HealthInsightsMath.round1(-1.25) == -1.3)
        #expect(HealthInsightsMath.round1(-0.04) == 0)
        #expect(HealthInsightsMath.round1(-0.04).sign == .plus)
        #expect(HealthInsightsMath.roundHalfUp(72.5) == 73)
        #expect(HealthInsightsMath.roundHalfUp(-0.5) == 0)
        #expect(HealthInsightsMath.roundHalfUp(.nan) == 0)
    }

    @Test func gradesFollowTheLabels() {
        #expect(DietQualityGrade(roundedScore: 80) == .excellent)
        #expect(DietQualityGrade(roundedScore: 79) == .good)
        #expect(DietQualityGrade(roundedScore: 60) == .good)
        #expect(DietQualityGrade(roundedScore: 59) == .fair)
        #expect(DietQualityGrade(roundedScore: 40) == .fair)
        #expect(DietQualityGrade(roundedScore: 39) == .needsWork)
        #expect(DietQualityGrade(roundedScore: 0) == .needsWork)
    }

    @Test func invalidNumbersAreNotLoggedAmounts() {
        let day = [DietQualityEntry(calories: .nan, protein: -5, carbs: .infinity, fat: 10, fiber: -3)]
        #expect(DietQualityScorer.scoreDay(day) == .notScored(.tooFewCalories))
        let valid = DietQualityEntry(calories: 800, protein: 40, carbs: 90, fat: 30, fiber: .nan, addedSugar: 10, saturatedFat: 8, sodium: 900)
        guard case .scored(let score) = DietQualityScorer.scoreDay([valid]) else {
            Issue.record("expected a score")
            return
        }
        #expect(score.components[.fiber] == nil)
        #expect(score.score.isFinite)
    }

    @Test func healthAgeRejectsMissingOrInvalidBodies() {
        let base = HealthAgeInput(ageYears: 30, sex: .female, heightCm: 165, weightKg: 60, activityLevel: .light)
        var input = base
        input.weightKg = .nan
        #expect(HealthAgeCalculator.estimate(input) == .unavailable(.missingBody))
        input = base
        input.heightCm = -170
        #expect(HealthAgeCalculator.estimate(input) == .unavailable(.missingBody))
        input = base
        input.ageYears = 17
        #expect(HealthAgeCalculator.estimate(input) == .unavailable(.under18))
        input = base
        input.ageYears = 18
        #expect(HealthAgeCalculator.estimate(input).estimate != nil)
    }

    @Test func fewLoggedWorkoutsDoNotCountAgainstSomeoneWhoTrainsElsewhere() throws {
        var input = HealthAgeInput(ageYears: 40, sex: .male, heightCm: 180, weightKg: 80, activityLevel: .active)
        let stated = try #require(HealthAgeCalculator.estimate(input).estimate).activityYears
        input.workoutMinutesPerWeek = 4
        input.stepsPerDay = 2_000
        #expect(try #require(HealthAgeCalculator.estimate(input).estimate).activityYears > stated)
        input.trainsOutsideApp = true
        #expect(try #require(HealthAgeCalculator.estimate(input).estimate).activityYears == stated)
        // Plenty logged still counts in their favour.
        input.workoutMinutesPerWeek = 600
        let logged = try #require(HealthAgeCalculator.estimate(input).estimate)
        #expect(logged.activitySource == .workouts)
        #expect(logged.activityYears < stated)
    }

    @Test func invalidSignalsCountAsUnknown() throws {
        var input = HealthAgeInput(ageYears: 40, sex: .male, heightCm: 180, weightKg: 80, activityLevel: .moderate)
        input.workoutMinutesPerWeek = -30
        input.stepsPerDay = .nan
        input.waterGoalRatio = .infinity
        input.bodyFatFraction = 0.9
        let estimate = try #require(HealthAgeCalculator.estimate(input).estimate)
        #expect(estimate.activitySource == .activityLevel)
        #expect(estimate.waterUsed == false)
        #expect(estimate.weightSource == .bmi)
    }
}