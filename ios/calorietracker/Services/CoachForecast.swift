import Foundation

/// The weight forecast as Coach and Live Voice are told it: the numbers of the Progress card, so
/// both give the same dates. Model input, so it is not localized. Android's `CoachForecast`
/// writes the same lines.
enum CoachForecast {
    static func lines(
        foods: [FoodEntry], weights: [WeightEntry], profile: UserProfile, weightMetric: Bool,
        now: Date = .now, calendar: Calendar = .current
    ) -> [String] {
        let factor = weightMetric ? 1 : WeightPrediction.poundsPerKilogram
        let unit = weightMetric ? "kg" : "lbs"
        func weight(_ kg: Double) -> String { String(format: "%.1f \(unit)", locale: Locale(identifier: "en_US_POSIX"), kg * factor) }
        func signed(_ kg: Double, digits: Int) -> String {
            String(format: "%+.\(digits)f \(unit)", locale: Locale(identifier: "en_US_POSIX"), kg * factor)
        }

        let result = WeightPrediction.make(
            foods: foods, weights: weights, profile: profile, usesPounds: !weightMetric, now: now, calendar: calendar
        )
        var lines: [String]
        switch result {
        case let .locked(completeDays, weighInDays):
            lines = [AIPrompts.text("coach.forecast_locked", [
                "food_days": "\(completeDays)", "weigh_in_days": "\(weighInDays)",
            ])]
        case let .ready(forecast):
            func date(_ days: Int) -> String { Self.date(daysFromToday: days, now: now, calendar: calendar) }
            func outlook(next: WeightPrediction.Target?, goal: WeightPrediction.GoalStatus, levelOffKg: Double, atHabit: Bool) -> String {
                var parts: [String] = []
                if let next, !next.isGoal, let days = next.days { parts.append("\(weight(next.kg)) around \(date(days))") }
                if let goalKg = profile.goalWeightKg, let status = Self.status(goal, levelOff: weight(levelOffKg), date: date) {
                    parts.append("goal weight \(weight(goalKg)) \(status)")
                }
                parts += [30, 60, 90].map { "\(weight(forecast.weight(daysFromToday: Double($0), habit: atHabit))) in \($0) days" }
                return parts.joined(separator: "; ")
            }
            lines = [AIPrompts.text("coach.forecast", [
                "food_days": "\(forecast.completeDays)",
                "weigh_in_days": "\(forecast.weighInDays)",
                "weight_today": weight(forecast.todayKg),
                "plan_calories": "\(Int(forecast.habit.plannedCalories.rounded()))",
                "plan_balance": balance(forecast.dailyBalance),
                "plan": outlook(next: forecast.next, goal: forecast.goal, levelOffKg: forecast.levelOffKg, atHabit: false),
                "recent_calories": "\(Int(forecast.habit.intake.rounded()))",
                "recent_balance": balance(forecast.habit.dailyBalance),
                "recent": outlook(next: forecast.habit.next, goal: forecast.habit.goal, levelOffKg: forecast.habit.levelOffKg, atHabit: true),
            ])]
        }

        if let observed = WeightTrendLine.weeklyChangeKg(weights, now: now, calendar: calendar) {
            lines.append("- Observed change on the scale over the last 3 weeks: \(signed(observed, digits: 2))/week")
            // Maintenance from the logs already takes in food that wasn't logged.
            if let forecast = result.forecast, profile.planMaintenanceFromLogs != true,
               !WeightPrediction.basis(foods: foods, weights: weights, profile: profile, now: now, calendar: calendar).isFromLogs,
               abs(forecast.habit.dailyBalance * 7 / WeightPrediction.kilocaloriesPerKilogram - observed) > 0.3 {
                lines.append(AIPrompts.text("coach.trends_disagree"))
            }
        }
        if let jump = WeightJump.make(foods: foods, weights: weights, profile: profile, now: now, calendar: calendar) {
            lines.append(AIPrompts.text("coach.weight_jump", ["change": signed(jump.changeKg, digits: 1)]))
        }
        return lines
    }

    private static func balance(_ kilocalories: Double) -> String {
        let rounded = Int(kilocalories.rounded())
        return (rounded > 0 ? "+" : "") + "\(rounded)"
    }

    private static func status(_ goal: WeightPrediction.GoalStatus, levelOff: String, date: (Int) -> String) -> String? {
        switch goal {
        case .none: nil
        case .reached: "reached"
        case .away: "not reached, their weight moves away from it"
        case .levelsOff: "not reached, their weight levels off near \(levelOff)"
        case .beyondHorizon: "more than 2 years away"
        case let .onTrack(days, earliest, latest):
            "around \(date(days)) (in \(days) days"
                + (earliest.map { ", \(date($0)) at the earliest" } ?? "")
                + (latest.map { ", \(date($0)) at the latest" } ?? "") + ")"
        }
    }

    static func date(daysFromToday days: Int, now: Date = .now, calendar: Calendar = .current) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: calendar.date(byAdding: .day, value: days, to: calendar.startOfDay(for: now)) ?? now)
    }
}
