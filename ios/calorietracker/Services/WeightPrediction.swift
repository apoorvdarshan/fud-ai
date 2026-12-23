import Foundation

/// When the next whole kilogram or pound comes off (or goes on), and when the goal weight is
/// reached, if the calorie goal is eaten from today on, beside the same forecast at the recent
/// average. What was eaten since the last weigh-in,
/// today included, counts. The rules and shared test cases are in shared/weight-forecast;
/// Android's `WeightPrediction` follows the same rules.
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
        /// Diary days before today; incomplete days carry whatever was logged.
        var days: [EmpiricalMaintenance.Day]
        var weighIns: [EmpiricalMaintenance.WeighIn]
        /// Maintenance at the current weight, kcal a day, and how far off it may be.
        var maintenance: Double
        var maintenanceMargin: Double
        var activityFactor: Double
        /// The calorie goal, eaten every day from tomorrow.
        var plannedCalories: Double
        /// Calories logged today so far.
        var todayCalories: Double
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

    /// Today's calories past the plan, and how many days they move the goal (or the next weight) back.
    struct TodayExtra: Equatable {
        let kilocalories: Double
        let days: Int
        let isGoal: Bool
    }

    /// The forecast at the recent average instead of the plan, without a range.
    struct Habit: Equatable {
        let intake: Double
        let plannedCalories: Double
        let dailyBalance: Double
        let todayBalance: Double
        let levelOffKg: Double
        /// The average is behind the plan for the goal.
        let worse: Bool
        /// When the plan's next target is reached at this pace.
        let nextDays: Int?
        let goal: GoalStatus
        /// The next weight this pace leads to, whichever way it goes; nil when it holds steady.
        let next: Target?
    }

    /// What Home's one line shows.
    enum HomeLine: Equatable {
        case plan(kg: Double, days: Int)
        /// The plan leads nowhere new, but the recent average does.
        case habit(kg: Double, days: Int)
        case steady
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
        /// Each day's balance from the weigh-in day to yesterday, against maintenance at `startKg`.
        let pastBalances: [Double]
        /// Today's balance: the plan, or what has been eaten if that is more.
        let todayBalance: Double
        /// The plan's balance, every day from tomorrow.
        let dailyBalance: Double
        /// The balance's uncertainty: the range moves today's and the plan's balance by it.
        let margin: Double
        /// Kcal a day that maintenance moves for each kilogram of weight.
        let slope: Double
        let levelOffKg: Double
        /// −1 losing, 1 gaining, 0 holding steady, on the plan.
        let direction: Int
        let next: Target?
        let goal: GoalStatus
        let todayExtra: TodayExtra?
        let habit: Habit

        var homeLine: HomeLine {
            if let next, let days = next.days { return .plan(kg: next.kg, days: days) }
            if let next = habit.next, let days = next.days { return .habit(kg: next.kg, days: days) }
            return .steady
        }

        /// Weight `daysFromToday` days from today, on the plan or at the recent average (`habit`).
        /// From today on the balances are moved by `marginShift` margins; before today the logged days apply.
        func weight(daysFromToday: Double, marginShift: Double = 0, habit atHabit: Bool = false) -> Double {
            let curve = Curve(startKg: startKg, slope: slope, past: pastBalances)
            if daysFromToday <= 0 {
                var t = Double(todayOffset) + daysFromToday
                var w = startKg
                for balance in pastBalances where t > 0 {
                    w = curve.step(w, balance, min(t, 1))
                    t -= 1
                }
                return w
            }
            let shift = marginShift * margin
            let first = (atHabit ? habit.todayBalance : todayBalance) + shift
            let then = (atHabit ? habit.dailyBalance : dailyBalance) + shift
            if daysFromToday <= 1 { return curve.step(todayKg, first, daysFromToday) }
            return curve.step(curve.step(todayKg, first, 1), then, daysFromToday - 1)
        }
    }

    enum Result: Equatable {
        case locked(completeDays: Int, weighInDays: Int)
        case ready(Forecast)

        var forecast: Forecast? {
            if case let .ready(forecast) = self { forecast } else { nil }
        }
    }

    /// Weight from the last weigh-in: a day's balance pulls weight toward `startKg + balance / slope`.
    struct Curve {
        let startKg: Double
        let slope: Double
        let todayKg: Double

        init(startKg: Double, slope: Double, past: [Double]) {
            self.startKg = startKg
            self.slope = slope
            var w = startKg
            let level = { (balance: Double) in startKg + balance / slope }
            for balance in past {
                w = level(balance) + (w - level(balance)) * exp(-slope / WeightPrediction.kilocaloriesPerKilogram)
            }
            todayKg = w
        }

        func step(_ w: Double, _ balance: Double, _ days: Double) -> Double {
            let level = startKg + balance / slope
            return level + (w - level) * exp(-slope * days / WeightPrediction.kilocaloriesPerKilogram)
        }

        /// Days from today (today is day 1) until weight first reaches `target`, or nil.
        /// Today has its own balance; every later day has `balance`.
        func crossing(_ target: Double, today todayBalance: Double, then balance: Double) -> Int? {
            let tomorrow = step(todayKg, todayBalance, 1)
            if (target - todayKg) * (tomorrow - todayKg) > 0, abs(target - todayKg) <= abs(tomorrow - todayKg) { return 1 }
            let gap = target - tomorrow
            let reach = startKg + balance / slope - tomorrow
            guard reach != 0, gap * reach > 0, abs(gap) < abs(reach) else { return nil }
            let t = -(WeightPrediction.kilocaloriesPerKilogram / slope) * log(1 - gap / reach)
            let day = 1 + Int((t - 1e-9).rounded(.up))
            return day <= WeightPrediction.horizonDays ? day : nil
        }

        /// The goal's status when every day from tomorrow has `balance`, with a range `balance ± margin`.
        func goalStatus(goal: WeightGoal, goalKg: Double?, today todayBalance: Double, then balance: Double, margin: Double) -> GoalStatus {
            guard let goalKg, goal != .maintain else { return .none }
            if goal == .lose ? todayKg <= goalKg : todayKg >= goalKg { return .reached }
            let direction = abs(balance) < WeightPrediction.steadyKilocalories ? 0 : (balance > 0 ? 1 : -1)
            guard direction == (goal == .lose ? -1 : 1) else { return .away }
            let d = Double(direction)
            if let days = crossing(goalKg, today: todayBalance, then: balance) {
                let slow = balance - d * margin
                return .onTrack(
                    days: days,
                    earliest: crossing(goalKg, today: todayBalance + d * margin, then: balance + d * margin),
                    latest: slow * d > 0 ? crossing(goalKg, today: todayBalance - d * margin, then: slow) : nil
                )
            }
            return (goalKg - (startKg + balance / slope)) * d >= 0 ? .levelsOff : .beyondHorizon
        }
    }

    static func compute(_ inputs: Inputs, now: Date = .now, calendar: Calendar = .current) -> Result {
        let today = calendar.startOfDay(for: now)
        func daysBefore(_ date: Date) -> Int {
            calendar.dateComponents([.day], from: calendar.startOfDay(for: date), to: today).day ?? 0
        }

        var logged: [Int: EmpiricalMaintenance.Day] = [:]
        for day in inputs.days {
            let ago = daysBefore(day.date)
            if ago >= 1 { logged[ago] = day }
        }
        let intake = logged.filter { $0.key <= intakeWindowDays && $0.value.isComplete }.map { Double($0.value.calories) }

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

        let habit = intake.reduce(0, +) / Double(intake.count)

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
        let maintenance = inputs.maintenance
        let todayOffset = Int(-last.x)
        // The weigh-in day to yesterday: complete days as logged, the rest at the recent average
        // or their partial log, whichever is more.
        let pastBalances = stride(from: todayOffset, to: 0, by: -1).map { ago -> Double in
            guard let day = logged[ago] else { return habit - maintenance }
            return (day.isComplete ? Double(day.calories) : max(habit, Double(day.calories))) - maintenance
        }
        let curve = Curve(startKg: startKg, slope: slope, past: pastBalances)
        let todayKg = curve.todayKg
        let plan = inputs.plannedCalories
        let balance = plan - maintenance
        let todayBalance = max(inputs.todayCalories, plan) - maintenance
        let margin = inputs.maintenanceMargin
        let direction = abs(balance) < steadyKilocalories ? 0 : (balance > 0 ? 1 : -1)

        func dates(_ target: Double) -> (Int?, Int?, Int?) {
            let d = Double(direction)
            let slow = balance - d * margin
            return (curve.crossing(target, today: todayBalance, then: balance),
                    curve.crossing(target, today: todayBalance + d * margin, then: balance + d * margin),
                    slow * d > 0 ? curve.crossing(target, today: todayBalance - d * margin, then: slow) : nil)
        }

        let goalKg = inputs.goalKg
        /// The next whole number that way, or the goal if it comes first.
        func nextTarget(_ way: Int) -> (kg: Double, isGoal: Bool) {
            let factor = inputs.usesPounds ? poundsPerKilogram : 1
            let target = ((todayKg * factor + 0.5).rounded(.down) + Double(way)) / factor
            guard let goalKg else { return (target, false) }
            let towardGoal = switch inputs.goal {
            case .lose: way < 0 && goalKg < todayKg
            case .gain: way > 0 && goalKg > todayKg
            case .maintain: false
            }
            return towardGoal && (target - goalKg) * Double(way) > 0 ? (goalKg, true) : (target, false)
        }

        var next: Target?
        if direction != 0 {
            let (target, isGoal) = nextTarget(direction)
            let (days, earliest, latest) = dates(target)
            next = Target(kg: target, isGoal: isGoal, days: days, earliest: earliest, latest: latest)
        }

        let goal = curve.goalStatus(goal: inputs.goal, goalKg: goalKg, today: todayBalance, then: balance, margin: margin)

        var todayExtra: TodayExtra?
        if inputs.todayCalories > plan {
            let reached: (kg: Double, days: Int, isGoal: Bool)? = if case let .onTrack(days, _, _) = goal, let goalKg {
                (goalKg, days, true)
            } else if let next, let days = next.days {
                (next.kg, days, next.isGoal)
            } else {
                nil
            }
            if let reached, let without = curve.crossing(reached.kg, today: balance, then: balance), reached.days > without {
                todayExtra = TodayExtra(kilocalories: inputs.todayCalories - plan, days: reached.days - without, isGoal: reached.isGoal)
            }
        }

        let habitBalance = habit - maintenance
        let habitToday = max(inputs.todayCalories, habit) - maintenance
        let habitDirection = abs(habitBalance) < steadyKilocalories ? 0 : (habitBalance > 0 ? 1 : -1)
        var habitNext: Target?
        if habitDirection != 0 {
            let (target, isGoal) = nextTarget(habitDirection)
            habitNext = Target(kg: target, isGoal: isGoal,
                               days: curve.crossing(target, today: habitToday, then: habitBalance), earliest: nil, latest: nil)
        }
        let worse = switch inputs.goal {
        case .lose: habit - plan >= steadyKilocalories
        case .gain: plan - habit >= steadyKilocalories
        case .maintain: habitDirection != 0 && abs(habit - plan) >= steadyKilocalories
        }
        var habitGoal = curve.goalStatus(goal: inputs.goal, goalKg: goalKg, today: habitToday, then: habitBalance, margin: 0)
        if case let .onTrack(days, _, _) = habitGoal { habitGoal = .onTrack(days: days, earliest: nil, latest: nil) }
        let habitForecast = Habit(
            intake: habit,
            plannedCalories: plan,
            dailyBalance: habitBalance,
            todayBalance: habitToday,
            levelOffKg: startKg + habitBalance / slope,
            worse: worse,
            nextDays: next.flatMap { curve.crossing($0.kg, today: habitToday, then: habitBalance) },
            goal: habitGoal,
            next: habitNext
        )

        return .ready(Forecast(
            completeDays: intake.count,
            weighInDays: points.count,
            startDate: calendar.date(byAdding: .day, value: -todayOffset, to: today) ?? today,
            startKg: startKg,
            todayKg: todayKg,
            todayOffset: todayOffset,
            pastBalances: pastBalances,
            todayBalance: todayBalance,
            dailyBalance: balance,
            margin: margin,
            slope: slope,
            levelOffKg: startKg + balance / slope,
            direction: direction,
            next: next,
            goal: goal,
            todayExtra: todayExtra,
            habit: habitForecast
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

    /// The diary, the weigh-ins and maintenance as the forecast reads them.
    struct Basis {
        /// Days before today.
        let days: [EmpiricalMaintenance.Day]
        let weighIns: [EmpiricalMaintenance.WeighIn]
        let maintenance: Double
        let margin: Double
        /// Maintenance is worked out from the user's own logs, not from the profile.
        let isFromLogs: Bool
    }

    static func basis(
        foods: [FoodEntry],
        weights: [WeightEntry],
        profile: UserProfile,
        now: Date = .now,
        calendar: Calendar = .current
    ) -> Basis {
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
        if let measured = EmpiricalMaintenance.estimate(
            days: days, weighIns: weighIns, formulaCalories: profile.tdee, now: now, calendar: calendar
        ) {
            return Basis(days: days, weighIns: weighIns, maintenance: Double(measured.calories),
                         margin: Double(measured.margin), isFromLogs: true)
        }
        let maintenance = Double(profile.planMaintenance ?? Int(profile.tdee))
        return Basis(days: days, weighIns: weighIns, maintenance: maintenance,
                     margin: maintenance * formulaSpread, isFromLogs: false)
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
        let todayCalories = foods.filter { $0.timestamp >= today && $0.timestamp < tomorrow }.reduce(0) { $0 + $1.calories }
        let basis = Self.basis(foods: foods, weights: weights, profile: profile, now: now, calendar: calendar)
        return compute(Inputs(
            days: basis.days,
            weighIns: basis.weighIns,
            maintenance: basis.maintenance,
            maintenanceMargin: basis.margin,
            activityFactor: profile.activityLevel.multiplier,
            plannedCalories: Double(profile.effectiveCalories),
            todayCalories: Double(todayCalories),
            goal: profile.goal,
            goalKg: profile.goalWeightKg,
            usesPounds: usesPounds
        ), now: now, calendar: calendar)
    }
}
