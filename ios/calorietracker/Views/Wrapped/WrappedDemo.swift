import Foundation
import UIKit

#if DEBUG && targetEnvironment(simulator)
/// Sample Wrapped for checking the screens on a simulator: `--wrapped-demo`, optionally with
/// `-wrappedCard <card>` or `-wrappedFollowUp <follow|support|plans|rate>` to open on one screen.
/// Debug simulator builds only; it never reads or writes the diary.
enum WrappedDemo {
    static var isRequested: Bool { CommandLine.arguments.contains("--wrapped-demo") }

    static func presentation(now: Date = .now, calendar: Calendar = WrappedSeason.calendar) -> WrappedPresentation? {
        guard isRequested || WrappedNotification.isTestRequested, let report = WrappedStats.report(from: input(calendar: calendar), now: now, calendar: calendar) else { return nil }
        let defaults = UserDefaults.standard
        return WrappedPresentation(
            report: report,
            units: WrappedUnits.current(),
            mode: .automatic,
            startCard: defaults.string(forKey: "wrappedCard").flatMap(WrappedCard.init(rawValue:)),
            startFollowUp: defaults.string(forKey: "wrappedFollowUp").flatMap(WrappedSeason.FollowUp.init(rawValue:))
        )
    }

    /// `--wrapped-export`: writes every card's saved image to Documents/WrappedExport.
    static func exportAllIfRequested(_ presentation: WrappedPresentation) {
        guard CommandLine.arguments.contains("--wrapped-export") else { return }
        let folder = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appending(path: "WrappedExport", directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for (index, card) in presentation.report.cards.enumerated() {
            guard let data = WrappedExport.image(card: card, report: presentation.report, units: presentation.units, seed: index)?.pngData() else { continue }
            try? data.write(to: folder.appending(path: "\(index + 1)-\(card.rawValue).png"))
        }
    }

    static func input(calendar: Calendar) -> WrappedInput {
        let calendar = WrappedSeason.gregorian(calendar)
        let foods: [(String, Int, Double, MealType)] = [
            ("Greek yogurt with berries", 220, 18, .breakfast),
            ("Oatmeal", 310, 11, .breakfast),
            ("Chicken salad", 450, 38, .lunch),
            ("Banana", 105, 1.3, .snack),
            ("Avocado toast", 380, 12, .breakfast),
            ("Salmon and rice", 620, 42, .dinner),
            ("Protein shake", 180, 30, .snack),
            ("Margherita pizza", 800, 32, .dinner),
            ("Masala dosa", 410, 9, .lunch),
        ]
        var input = WrappedInput()
        var seed: UInt64 = 42
        func next(_ bound: Int) -> Int {
            seed = seed &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            return Int((seed >> 33) % UInt64(bound))
        }
        let start = calendar.date(from: DateComponents(year: WrappedSeason.year, month: 1, day: 1))!
        for day in 0..<350 where next(10) < 8 || (day > 250 && day < 300) {
            let date = calendar.date(byAdding: .day, value: day, to: start)!
            let count = 2 + next(3)
            for slot in 0..<count {
                let hour = slot == 0 ? (next(4) == 0 ? 9 : 8) : 12 + slot * 3
                let food = slot == 0 ? foods[next(2) == 0 ? 0 : next(3)] : foods[next(foods.count)]
                let time = calendar.date(bySettingHour: min(hour, 22), minute: next(50), second: 0, of: date)!
                let name = day % 9 == 0 ? food.0.lowercased() : food.0
                input.foods.append(.init(name: name, calories: food.1, protein: food.2 * 1.8, timestamp: time, meal: food.3))
            }
            if next(3) > 0 {
                input.water.append(.init(date: date.addingTimeInterval(36_000), milliliters: 1_250 + next(1_200)))
            }
        }
        input.waterTrackingOn = true
        input.waterGoalMilliliters = 2_000
        for week in 0..<48 {
            let date = calendar.date(byAdding: .day, value: week * 7 + 2, to: start)!
            input.weights.append(.init(date: date, kilograms: 84 - Double(week) * 0.13 + Double(next(5)) * 0.1))
        }
        input.weightGoal = .lose
        for session in 0..<92 {
            let date = calendar.date(byAdding: .day, value: session * 3 + 1, to: start)!
            input.workouts.append(.init(date: date, minutes: 35 + next(30)))
        }
        input.proteinGoal = 150
        return input
    }
}
#endif