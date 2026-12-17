import Foundation
import Testing
@testable import calorietracker

@MainActor
struct NutritionGoalParityTests {
    private struct Example: Decodable {
        let name: String
        let gender: Gender
        let age: Int
        let heightCm: Double
        let weightKg: Double
        let activityLevel: ActivityLevel
        let goal: WeightGoal
        let bodyFatPercentage: Double?
        let weeklyChangeKg: Double?
        let customCalories: Int?
        let customProtein: Int?
        let customFat: Int?
        let bmr: Double
        let tdee: Double
        let adjustment: Int
        let calories: Int
        let protein: Int
        let carbs: Int
        let fat: Int
        let effectiveProtein: Int
        let effectiveCarbs: Int
        let effectiveFat: Int
    }

    @Test func nativeGoalsMatchSharedExamples() throws {
        let url = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("shared/nutrition-goals/examples.json")
        let examples = try JSONDecoder().decode([Example].self, from: Data(contentsOf: url))
        try #require(!examples.isEmpty)
        for example in examples {
            var profile = UserProfile.default
            profile.birthday = try #require(Calendar.current.date(
                byAdding: DateComponents(year: -example.age, month: -1), to: Date()
            ))
            profile.gender = example.gender
            profile.heightCm = example.heightCm
            profile.weightKg = example.weightKg
            profile.activityLevel = example.activityLevel
            profile.goal = example.goal
            profile.bodyFatPercentage = example.bodyFatPercentage
            profile.weeklyChangeKg = example.weeklyChangeKg
            profile.customCalories = example.customCalories
            profile.customProtein = example.customProtein
            profile.customFat = example.customFat

            #expect(profile.age == example.age, "\(example.name): age")
            #expect(abs(profile.bmr - example.bmr) < 1e-6, "\(example.name): bmr")
            #expect(abs(profile.tdee - example.tdee) < 1e-6, "\(example.name): tdee")
            #expect(profile.calorieAdjustment == example.adjustment, "\(example.name): calorieAdjustment")
            #expect(profile.dailyCalories == example.calories, "\(example.name): dailyCalories")
            #expect(profile.proteinGoal == example.protein, "\(example.name): proteinGoal")
            #expect(profile.carbsGoal == example.carbs, "\(example.name): carbsGoal")
            #expect(profile.fatGoal == example.fat, "\(example.name): fatGoal")
            #expect(profile.effectiveCalories == (example.customCalories ?? example.calories), "\(example.name): effectiveCalories")
            #expect(profile.effectiveProtein == example.effectiveProtein, "\(example.name): effectiveProtein")
            #expect(profile.effectiveCarbs == example.effectiveCarbs, "\(example.name): effectiveCarbs")
            #expect(profile.effectiveFat == example.effectiveFat, "\(example.name): effectiveFat")
        }
    }
}
