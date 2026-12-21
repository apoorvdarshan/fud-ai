import Foundation

/// When the next whole kilogram or pound comes off (or goes on), and when the goal weight is
/// reached, from logged food, weigh-ins and maintenance. The rules and shared test cases are in
/// shared/weight-forecast; Android's `WeightPrediction` follows the same rules.
enum WeightPrediction {
    static let kilocaloriesPerKilogram = GoalEnergyMath.kilocaloriesPerKilogram
    static let poundsPerKilogram = 2.20462
    static let intakeWindowDays = 21
    static let minimumIntakeDays = 7
    static let weightWindowDays = 60
    static let minimumWeighInDays = 2
    static let trendWindowDays = 21
    static let trendMinimumPoints = 3
    static let trendMinimumSpanDays = 7
    static let steadyKilocalories = 50.0
    static let horizonDays = 730
    /// The margin given to a maintenance figure that is not worked out from the user's own data.
    static let formulaSpread = EmpiricalMaintenance.formulaSpread

    struct Inputs {
        var days: [EmpiricalMaintenance.Day]
        var weighIns: [EmpiricalMaintenance.WeighIn]
        /// Maintenance at the current weight, kcal a day, and how far off it may be.
        var maintenance: Double
        var maintenanceMargin: Double
        var activityFactor: Double
        var goal: WeightGoal
        var goalKg: Double?
        var usesPounds: Bool
    }

    /// A weight the forecast reaches, as days from today. Nil where it is not reached.
    struct Target: Equatable {
        let kg: Double
        let isGoal: Bool
        let days: Int?
        let earliest: Int?
        let latest: Int?
    }

    enum GoalStatus: Equatable {
        case none
        case reached
        case away
        case onTrack(days: Int, earliest: Int?, latest: Int?)
        case levelsOff
        case beyondHorizon
    }

    struct Forecast: Equatable {
        let completeDays: Int
        let weighInDays: Int
        /// The day of the last weigh-in, where the curve starts.
        let startDate: Date
        let startKg: Double
        let todayKg: Double
        /// Days from the last weigh-in to today.
        let todayOffset: Int
        let dailyBalance: Double
        /// The daily balance's uncertainty: the range uses `dailyBalance ± margin`.
        let margin: Double
        /// Kcal a day that maintenance moves for each kilogram of weight.
        let slope: Double
        let levelOffKg: Double
        /// −1 losing, 1 gaining, 0 holding steady.
        let direction: Int
        let next: Target?
        let goal: GoalStatus

        /// Weight `daysFromToday` days from today, with the balance moved by `marginShift` margins.
        func weight(daysFromToday: Double, marginShift: Double = 0) -> Double {
            let balance = dailyBalance + marginShift * margin
            let t = Double(todayOffset) + daysFromToday
            return startKg + (balance / slope) * (1 - exp(-slope * t / WeightPrediction.kilocaloriesPerKilogram))
        }
    }

    enum Result: Equatable {
        case locked(completeDays: Int, weighInDays: Int)
        case ready(Forecast)

        var forecast: Forecast? {
            if case let .ready(forecast) = self { forecast } else { nil }
        }
    }

    static func compute(_ inputs: Inputs, now: Date = .now, calendar: Calendar = .current) -> Result {
        let today = calendar.startOfDay(for: now)
        func daysBefore(_ date: Date) -> Int {
            calendar.dateComponents([.day], from: calendar.startOfDay(for: date), to: today).day ?? 0
        }

        let intake = inputs.days.filter { day in
            let ago = daysBefore(day.date)
            return day.isComplete && ago >= 1 && ago <= intakeWindowDays
        }.map { Double($0.calories) }

        var readings: [Int: [Double]] = [:]
        for weighIn in inputs.weighIns {
            let ago = daysBefore(weighIn.date)
            if ago >= 0 && ago <= weightWindowDays { readings[ago, default: []].append(weighIn.kg) }
        }
        // x is days relative to today: −3 is three days ago.
        let points = readings.map { (x: Double(-$0.key), y: $0.value.reduce(0, +) / Double($0.value.count)) }
            .sorted { $0.x < $1.x }
        guard intake.count >= minimumIntakeDays, points.count >= minimumWeighInDays, let last = points.last else {
            return .locked(completeDays: intake.count, weighInDays: points.count)
        }

        let n = Double(intake.count)
        let mean = intake.reduce(0, +) / n
        let variance = intake.reduce(0) { $0 + ($1 - mean) * ($1 - mean) } / (n - 1)
        let intakeError = (variance / n).squareRoot()

        let trend = points.filter { $0.x >= Double(-trendWindowDays) }
        let startKg: Double
        if trend.count >= trendMinimumPoints, let first = trend.first, let end = trend.last,
           end.x - first.x >= Double(trendMinimumSpanDays) {
            let count = Double(trend.count)
            let meanX = trend.reduce(0) { $0 + $1.x } / count
            let meanY = trend.reduce(0) { $0 + $1.y } / count
            let spread = trend.reduce(0) { $0 + ($1.x - meanX) * ($1.x - meanX) }
            let slope = trend.reduce(0) { $0 + ($1.x - meanX) * ($1.y - meanY) } / spread
            startKg = meanY + slope * (last.x - meanX)
        } else {
            startKg = last.y
        }

        let slope = 10 * inputs.activityFactor
        let balance = mean - inputs.maintenance
        let margin = (intakeError * intakeError + inputs.maintenanceMargin * inputs.maintenanceMargin).squareRoot()
        let todayOffset = Int(-last.x)
        let todayKg = startKg + (balance / slope) * (1 - exp(-slope * Double(todayOffset) / kilocaloriesPerKilogram))
        let direction = abs(balance) < steadyKilocalories ? 0 : (balance > 0 ? 1 : -1)

        func crossing(_ target: Double, _ balance: Double) -> Int? {
            let reach = balance / slope
            let gap = target - startKg
            guard balance != 0, gap * balance > 0, abs(gap) < abs(reach) else { return nil }
            let t = -(kilocaloriesPerKilogram / slope) * log(1 - gap / reach)
            let day = Int((t - 1e-9).rounded(.up))
            guard day - todayOffset <= horizonDays else { return nil }
            return max(1, day - todayOffset)
        }
        func dates(_ target: Double) -> (Int?, Int?, Int?) {
            let fast = balance + Double(direction) * margin
            let slow = balance - Double(direction) * margin
            return (crossing(target, balance), crossing(target, fast),
                    slow * Double(direction) > 0 ? crossing(target, slow) : nil)
        }

        let goalKg = inputs.goalKg
        let towardGoal: Bool = {
            guard let goalKg else { return false }
            switch inputs.goal {
            case .lose: return direction < 0 && goalKg < todayKg
            case .gain: return direction > 0 && goalKg > todayKg
            case .maintain: return false
            }
        }()

        var next: Target?
        if direction != 0 {
            let factor = inputs.usesPounds ? poundsPerKilogram : 1
            let shown = (todayKg * factor + 0.5).rounded(.down) + Double(direction)
            var target = shown / factor
            var isGoal = false
            if towardGoal, let goalKg, (target - goalKg) * Double(direction) > 0 {
                target = goalKg
                isGoal = true
            }
            let (days, earliest, latest) = dates(target)
            next = Target(kg: target, isGoal: isGoal, days: days, earliest: earliest, latest: latest)
        }

        let goal: GoalStatus
        if let goalKg, inputs.goal != .maintain {
            if inputs.goal == .lose ? todayKg <= goalKg : todayKg >= goalKg {
                goal = .reached
            } else if !towardGoal {
                goal = .away
            } else {
                let (days, earliest, latest) = dates(goalKg)
                if let days {
                    goal = .onTrack(days: days, earliest: earliest, latest: latest)
                } else if abs(goalKg - startKg) >= abs(balance / slope) {
                    goal = .levelsOff
                } else {
                    goal = .beyondHorizon
                }
            }
        } else {
            goal = .none
        }

        return .ready(Forecast(
            completeDays: intake.count,
            weighInDays: points.count,
            startDate: calendar.date(byAdding: .day, value: -todayOffset, to: today) ?? today,
            startKg: startKg,
            todayKg: todayKg,
            todayOffset: todayOffset,
            dailyBalance: balance,
            margin: margin,
            slope: slope,
            levelOffKg: startKg + balance / slope,
            direction: direction,
            next: next,
            goal: goal
        ))
    }
}

// MARK: - From the stores

extension WeightPrediction {
    /// The forecast now, and how many days its goal date moved since the forecast a week ago.
    struct Summary: Equatable {
        let result: Result
        /// Positive: later than a week ago. Nil without a goal date then and now.
        let goalShiftDays: Int?
    }

    static func summary(
        foods: [FoodEntry],
        weights: [WeightEntry],
        profile: UserProfile,
        usesPounds: Bool,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Summary {
        let result = make(foods: foods, weights: weights, profile: profile, usesPounds: usesPounds, now: now, calendar: calendar)
        guard case let .onTrack(days, _, _) = result.forecast?.goal,
              let weekAgo = calendar.date(byAdding: .day, value: -7, to: now)
        else { return Summary(result: result, goalShiftDays: nil) }
        // `make` leaves out anything logged after that day.
        let earlier = make(foods: foods, weights: weights, profile: profile, usesPounds: usesPounds, now: weekAgo, calendar: calendar)
        guard case let .onTrack(earlierDays, _, _) = earlier.forecast?.goal else {
            return Summary(result: result, goalShiftDays: nil)
        }
        // Both counted from their own today, which are 7 days apart.
        return Summary(result: result, goalShiftDays: days + 7 - earlierDays)
    }

    static func make(
        foods: [FoodEntry],
        weights: [WeightEntry],
        profile: UserProfile,
        usesPounds: Bool,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Result {
        let today = calendar.startOfDay(for: now)
        let tomorrow = calendar.date(byAdding: .day, value: 1, to: today) ?? now
        let evidence = GoalEvidence.build(
            foods: foods, weights: [], bodyFatEntries: [], workoutSessions: [], bodyMeasurements: [],
            healthEnergy: [], profile: profile, now: now, calendar: calendar
        )
        let days = evidence.dailyNutrition.map {
            EmpiricalMaintenance.Day(date: $0.date, calories: $0.calories, isComplete: $0.coverage == .likelyComplete)
        }
        let weighIns = weights.filter { $0.date < tomorrow }.map { EmpiricalMaintenance.WeighIn(date: $0.date, kg: $0.weightKg) }
        let maintenance: Double
        let margin: Double
        if let measured = EmpiricalMaintenance.estimate(
            days: days, weighIns: weighIns, formulaCalories: profile.tdee, now: now, calendar: calendar
        ) {
            maintenance = Double(measured.calories)
            margin = Double(measured.margin)
        } else {
            maintenance = Double(profile.planMaintenance ?? Int(profile.tdee))
            margin = maintenance * formulaSpread
        }
        return compute(Inputs(
            days: days,
            weighIns: weighIns,
            maintenance: maintenance,
            maintenanceMargin: margin,
            activityFactor: profile.activityLevel.multiplier,
            goal: profile.goal,
            goalKg: profile.goalWeightKg,
            usesPounds: usesPounds
        ), now: now, calendar: calendar)
    }
}
