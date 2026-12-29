import Testing
@testable import calorietracker

struct MealPhotoCaptureStateTests {
    @Test func addingAnotherPhotoKeepsProgressiveMealEnabled() {
        var state = MealPhotoCaptureState(progressiveMeal: true)

        state.updatePhotoCount(3)

        #expect(state.progressiveMeal)
    }

    @Test func removingBelowMinimumPhotoCountDisablesProgressiveMeal() {
        var state = MealPhotoCaptureState(progressiveMeal: true)

        state.updatePhotoCount(1)

        #expect(!state.progressiveMeal)
    }
}
