import SwiftUI
import Testing
import UIKit
@testable import calorietracker

@MainActor
struct CalorieGaugeLayoutTests {
    @Test func healthMetricsCanWrapBelowTheArcAtLargeTextSizes() {
        func height(_ energy: HealthDailyEnergy?) -> CGFloat {
            let gauge = CalorieGauge(
                eaten: 1900, goal: 1692,
                deficit: HomeDeficit(source: .estimated, eaten: 1900, maintenance: 2470, energy: energy, bmr: 1600),
                healthEnergy: energy, steps: energy == nil ? nil : 128
            )
                .dynamicTypeSize(.xxxLarge)
            return UIHostingController(rootView: gauge)
                .sizeThatFits(in: CGSize(width: 280, height: 800)).height
        }

        #expect(height(.init(activeCalories: 300, totalCalories: 1407)) > height(nil))
    }
}
