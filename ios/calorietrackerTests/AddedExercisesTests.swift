import Foundation
import Testing
@testable import calorietracker

/// Bird Dog and Diaphragmatic Breathing (#865), Hiking and Swimming.
@MainActor
struct AddedExercisesTests {
    private let library = FreeExerciseDBLoader.load()

    private func item(_ id: String) throws -> ExerciseLibraryItem {
        try #require(library.first { $0.id == id })
    }

    @Test func theLibraryHasThemOnceWithInstructions() throws {
        #expect(library.count == 881)
        #expect(Set(library.map(\.id)).count == library.count)
        for (id, category) in [("Bird_Dog", "Strength"), ("Diaphragmatic_Breathing", "Stretching"), ("Hiking", "Cardio"), ("Swimming", "Cardio")] {
            let exercise = try item(id)
            #expect(exercise.category == category)
            #expect(exercise.instructions.count >= 3)
            #expect(!exercise.primaryMuscles.isEmpty)
        }
        #expect(try item("Bird_Dog").rawEquipment == "Body Only")
        #expect(try item("Diaphragmatic_Breathing").rawEquipment == "Body Only")
    }

    @Test func theyHaveChineseNames() throws {
        let url = try #require(Bundle.main.url(forResource: "exercise_labels", withExtension: "json"))
        let labels = try JSONDecoder().decode(ExerciseLabels.self, from: Data(contentsOf: url))
        #expect(Set(labels.names.keys) == Set(library.map(\.id)))
        #expect(labels.names["Swimming"] == "游泳")
    }

    @Test func theyUseTheirOwnPictures() throws {
        for id in ["Bird_Dog", "Diaphragmatic_Breathing", "Hiking", "Swimming"] {
            for (gender, word) in [(Gender.male, "male"), (.female, "female")] {
                let asset = FreeExerciseDBAssetResolver.preferredVisualAsset(for: try item(id).imagePaths, gender: gender)
                #expect(asset.format == .png)
                let names = asset.frames.compactMap { frame -> String? in
                    guard case let .authored(authored) = frame else { return nil }
                    #expect(authored.digest != nil)
                    return authored.name
                }
                #expect(names == (0..<4).map { "\(id)_\(word)_v2_\($0)" })
            }
        }
    }

    @Test func everydayWordsFindThem() throws {
        for (query, id) in [
            ("birddog", "Bird_Dog"), ("belly breathing", "Diaphragmatic_Breathing"),
            ("hike", "Hiking"), ("swim", "Swimming"), ("front crawl", "Swimming"),
        ] {
            #expect(ExerciseSearchMatcher.matches(try item(id), query: query), "\(query)")
        }
        for (activity, id) in [("hike", "Hiking"), ("Hiking", "Hiking"), ("swim", "Swimming"), ("swimming", "Swimming")] {
            #expect(VoiceAssistantToolExecutor.cardioItem(for: activity, in: library)?.id == id)
        }
    }

    @Test func caloriesUseTheirOwnCompendiumValues() throws {
        func calories(_ id: String, minutes: Double, _ intensity: StrengthWorkoutIntensity) throws -> Int {
            var exercise = StrengthPlannedExercise(item: try item(id))
            exercise.timer = StrengthExerciseTimer(accumulatedSeconds: minutes * 60, savedDurationSeconds: minutes * 60, intensity: intensity)
            return try #require(StrengthWorkoutBurnEstimator.estimate(
                exercises: [exercise], bodyWeightKg: 70, defaultWeightUnit: .kg, defaultRPEScale: .strength
            )).calories
        }
        #expect(try StrengthWorkoutIntensity.allCases.map { try calories("Hiking", minutes: 60, $0) }.sorted() == [206, 316, 500])
        #expect(try StrengthWorkoutIntensity.allCases.map { try calories("Swimming", minutes: 60, $0) }.sorted() == [279, 353, 647])
        #expect(try calories("Diaphragmatic_Breathing", minutes: 10, .vigorous) == 12)
    }
}
