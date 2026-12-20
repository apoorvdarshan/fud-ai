import SwiftUI
import Testing
import UIKit
@testable import calorietracker

@MainActor
struct CalorieGaugeLayoutTests {
    @Test func multilineBurnReadoutCanGrowBelowTheArc() {
        func height(_ line: String?) -> CGFloat {
            let gauge = CalorieGauge(eaten: 1200, goal: 2000, burnLine: line)
                .dynamicTypeSize(.xxxLarge)
            return UIHostingController(rootView: gauge)
                .sizeThatFits(in: CGSize(width: 280, height: 800)).height
        }

        #expect(height("2,880 burned\n1,680 deficit") > height(nil))
    }
}
