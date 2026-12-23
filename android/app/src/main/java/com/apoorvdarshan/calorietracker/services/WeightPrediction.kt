package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.GoalEnergyMath
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max

/**
 * When the next whole kilogram or pound comes off (or goes on), and when the goal weight is
 * reached, if the calorie goal is eaten from today on, beside the same forecast at the recent
 * average. What was eaten since the last weigh-in, today included, counts. The rules and shared
 * test cases are in shared/weight-forecast; the iOS app's `WeightPrediction` follows the same rules.
 */
object WeightPrediction {
    const val POUNDS_PER_KILOGRAM = 2.20462
    const val INTAKE_WINDOW_DAYS = 21
    const val MINIMUM_INTAKE_DAYS = 7
    const val WEIGHT_WINDOW_DAYS = 60
    const val MINIMUM_WEIGH_IN_DAYS = 2
    const val TREND_WINDOW_DAYS = 21
    const val TREND_MINIMUM_POINTS = 3
    const val TREND_MINIMUM_SPAN_DAYS = 7
    const val STEADY_KILOCALORIES = 50.0
    const val HORIZON_DAYS = 730
    private const val KCAL_PER_KG = GoalEnergyMath.KILOCALORIES_PER_KILOGRAM

    data class Inputs(
        /** Diary days before today; incomplete days carry whatever was logged. */
        val days: List<EmpiricalMaintenance.Day>,
        val weighIns: List<EmpiricalMaintenance.WeighIn>,
        /** Maintenance at the current weight, kcal a day, and how far off it may be. */
        val maintenance: Double,
        val maintenanceMargin: Double,
        val activityFactor: Double,
        /** The calorie goal, eaten every day from tomorrow. */
        val plannedCalories: Double,
        /** Calories logged today so far. */
        val todayCalories: Double,
        val goal: WeightGoal,
        val goalKg: Double?,
        val usesPounds: Boolean,
    )

    /** A weight the forecast reaches, as days from today. Null where it is not reached. */
    data class Target(val kg: Double, val isGoal: Boolean, val days: Int?, val earliest: Int?, val latest: Int?)

    sealed interface GoalStatus {
        data object None : GoalStatus
        data object Reached : GoalStatus
        data object Away : GoalStatus
        data class OnTrack(val days: Int, val earliest: Int?, val latest: Int?) : GoalStatus
        data object LevelsOff : GoalStatus
        data object BeyondHorizon : GoalStatus
    }

    /** Today's calories past the plan, and how many days they move the goal (or the next weight) back. */
    data class TodayExtra(val kilocalories: Double, val days: Int, val isGoal: Boolean)

    /** The forecast at the recent average instead of the plan, without a range. [worse]: the
     *  average is behind the plan for the goal. */
    data class Habit(
        val intake: Double,
        val plannedCalories: Double,
        val dailyBalance: Double,
        val todayBalance: Double,
        val levelOffKg: Double,
        val worse: Boolean,
        /** When the plan's next target is reached at this pace. */
        val nextDays: Int?,
        val goal: GoalStatus,
        /** The next weight this pace leads to, whichever way it goes; null when it holds steady. */
        val next: Target?,
    )

    /** What Home's one line shows. */
    sealed interface HomeLine {
        data class Plan(val kg: Double, val days: Int) : HomeLine
        /** The plan leads nowhere new, but the recent average does. */
        data class Habit(val kg: Double, val days: Int) : HomeLine
        data object Steady : HomeLine
    }

    /** Weight from the last weigh-in: a day's balance pulls weight toward `startKg + balance / slope`. */
    class Curve(val startKg: Double, val slope: Double, past: List<Double>) {
        val todayKg: Double = past.fold(startKg) { w, balance -> step(w, balance, 1.0) }

        fun step(w: Double, balance: Double, days: Double): Double {
            val level = startKg + balance / slope
            return level + (w - level) * exp(-slope * days / KCAL_PER_KG)
        }

        /** Days from today (today is day 1) until weight first reaches [target], or null.
         *  Today has its own balance; every later day has [balance]. */
        fun crossing(target: Double, todayBalance: Double, balance: Double): Int? {
            val tomorrow = step(todayKg, todayBalance, 1.0)
            if ((target - todayKg) * (tomorrow - todayKg) > 0 && abs(target - todayKg) <= abs(tomorrow - todayKg)) return 1
            val gap = target - tomorrow
            val reach = startKg + balance / slope - tomorrow
            if (reach == 0.0 || gap * reach <= 0 || abs(gap) >= abs(reach)) return null
            val t = -(KCAL_PER_KG / slope) * ln(1 - gap / reach)
            val day = 1 + ceil(t - 1e-9).toInt()
            return if (day <= HORIZON_DAYS) day else null
        }

        /** The goal's status when every day from tomorrow has [balance], with a range `balance ± margin`. */
        fun goalStatus(goal: WeightGoal, goalKg: Double?, todayBalance: Double, balance: Double, margin: Double): GoalStatus {
            if (goalKg == null || goal == WeightGoal.MAINTAIN) return GoalStatus.None
            if (if (goal == WeightGoal.LOSE) todayKg <= goalKg else todayKg >= goalKg) return GoalStatus.Reached
            val direction = direction(balance)
            if (direction != (if (goal == WeightGoal.LOSE) -1 else 1)) return GoalStatus.Away
            val days = crossing(goalKg, todayBalance, balance)
            if (days != null) {
                val slow = balance - direction * margin
                return GoalStatus.OnTrack(
                    days,
                    crossing(goalKg, todayBalance + direction * margin, balance + direction * margin),
                    if (slow * direction > 0) crossing(goalKg, todayBalance - direction * margin, slow) else null,
                )
            }
            return if ((goalKg - (startKg + balance / slope)) * direction >= 0) GoalStatus.LevelsOff else GoalStatus.BeyondHorizon
        }
    }

    private fun direction(balance: Double) = when {
        abs(balance) < STEADY_KILOCALORIES -> 0
        balance > 0 -> 1
        else -> -1
    }

    data class Forecast(
        val completeDays: Int,
        val weighInDays: Int,
        /** The day of the last weigh-in, where the curve starts. */
        val startDate: LocalDate,
        val startKg: Double,
        val todayKg: Double,
        /** Days from the last weigh-in to today. */
        val todayOffset: Int,
        /** Each day's balance from the weigh-in day to yesterday, against maintenance at [startKg]. */
        val pastBalances: List<Double>,
        /** Today's balance: the plan, or what has been eaten if that is more. */
        val todayBalance: Double,
        /** The plan's balance, every day from tomorrow. */
        val dailyBalance: Double,
        /** The balance's uncertainty: the range moves today's and the plan's balance by it. */
        val margin: Double,
        /** Kcal a day that maintenance moves for each kilogram of weight. */
        val slope: Double,
        val levelOffKg: Double,
        /** −1 losing, 1 gaining, 0 holding steady, on the plan. */
        val direction: Int,
        val next: Target?,
        val goal: GoalStatus,
        val todayExtra: TodayExtra?,
        val habit: Habit,
    ) {
        val homeLine: HomeLine
            get() {
                next?.days?.let { return HomeLine.Plan(next.kg, it) }
                habit.next?.days?.let { return HomeLine.Habit(habit.next.kg, it) }
                return HomeLine.Steady
            }

        /** Weight [daysFromToday] days from today, on the plan or at the recent average ([habit]).
         *  From today on the balances are moved by [marginShift] margins; before today the logged days apply. */
        fun weight(daysFromToday: Double, marginShift: Double = 0.0, habit: Boolean = false): Double {
            val curve = Curve(startKg, slope, pastBalances)
            if (daysFromToday <= 0) {
                var t = todayOffset + daysFromToday
                var w = startKg
                for (balance in pastBalances) {
                    if (t <= 0) break
                    w = curve.step(w, balance, minOf(t, 1.0))
                    t -= 1
                }
                return w
            }
            val shift = marginShift * margin
            val first = (if (habit) this.habit.todayBalance else todayBalance) + shift
            val then = (if (habit) this.habit.dailyBalance else dailyBalance) + shift
            if (daysFromToday <= 1) return curve.step(todayKg, first, daysFromToday)
            return curve.step(curve.step(todayKg, first, 1.0), then, daysFromToday - 1)
        }
    }

    sealed interface Result {
        data class Locked(val completeDays: Int, val weighInDays: Int) : Result
        data class Ready(val forecast: Forecast) : Result
    }

    val Result.forecast: Forecast? get() = (this as? Result.Ready)?.forecast

    fun compute(inputs: Inputs, today: LocalDate = LocalDate.now()): Result {
        val logged = inputs.days
            .map { ChronoUnit.DAYS.between(it.date, today).toInt() to it }
            .filter { it.first >= 1 }
            .toMap()
        val intake = logged.filter { it.key <= INTAKE_WINDOW_DAYS && it.value.isComplete }.map { it.value.calories.toDouble() }

        // x is days relative to today: −3 is three days ago.
        val points = inputs.weighIns
            .filter { ChronoUnit.DAYS.between(it.date, today) in 0..WEIGHT_WINDOW_DAYS.toLong() }
            .groupBy { it.date }
            .map { (date, readings) -> -ChronoUnit.DAYS.between(date, today).toDouble() to readings.map { it.kg }.average() }
            .sortedBy { it.first }
        if (intake.size < MINIMUM_INTAKE_DAYS || points.size < MINIMUM_WEIGH_IN_DAYS) {
            return Result.Locked(intake.size, points.size)
        }
        val last = points.last()
        val habit = intake.average()

        val trend = points.filter { it.first >= -TREND_WINDOW_DAYS.toDouble() }
        val startKg = if (trend.size >= TREND_MINIMUM_POINTS && trend.last().first - trend.first().first >= TREND_MINIMUM_SPAN_DAYS) {
            val count = trend.size.toDouble()
            val meanX = trend.sumOf { it.first } / count
            val meanY = trend.sumOf { it.second } / count
            val spread = trend.sumOf { (it.first - meanX) * (it.first - meanX) }
            val slope = trend.sumOf { (it.first - meanX) * (it.second - meanY) } / spread
            meanY + slope * (last.first - meanX)
        } else {
            last.second
        }

        val slope = 10 * inputs.activityFactor
        val maintenance = inputs.maintenance
        val todayOffset = (-last.first).toInt()
        // The weigh-in day to yesterday: complete days as logged, the rest at the recent average
        // or their partial log, whichever is more.
        val pastBalances = (todayOffset downTo 1).map { ago ->
            val day = logged[ago]
            when {
                day == null -> habit
                day.isComplete -> day.calories.toDouble()
                else -> max(habit, day.calories.toDouble())
            } - maintenance
        }
        val curve = Curve(startKg, slope, pastBalances)
        val todayKg = curve.todayKg
        val plan = inputs.plannedCalories
        val balance = plan - maintenance
        val todayBalance = max(inputs.todayCalories, plan) - maintenance
        val margin = inputs.maintenanceMargin
        val direction = direction(balance)

        fun dates(target: Double): Triple<Int?, Int?, Int?> {
            val slow = balance - direction * margin
            return Triple(
                curve.crossing(target, todayBalance, balance),
                curve.crossing(target, todayBalance + direction * margin, balance + direction * margin),
                if (slow * direction > 0) curve.crossing(target, todayBalance - direction * margin, slow) else null,
            )
        }

        val goalKg = inputs.goalKg
        /** The next whole number that way, or the goal if it comes first. */
        fun nextTarget(way: Int): Pair<Double, Boolean> {
            val factor = if (inputs.usesPounds) POUNDS_PER_KILOGRAM else 1.0
            val target = (floor(todayKg * factor + 0.5) + way) / factor
            val towardGoal = goalKg != null && when (inputs.goal) {
                WeightGoal.LOSE -> way < 0 && goalKg < todayKg
                WeightGoal.GAIN -> way > 0 && goalKg > todayKg
                WeightGoal.MAINTAIN -> false
            }
            return if (towardGoal && goalKg != null && (target - goalKg) * way > 0) goalKg to true else target to false
        }

        val next = if (direction == 0) null else {
            val (target, isGoal) = nextTarget(direction)
            val (days, earliest, latest) = dates(target)
            Target(target, isGoal, days, earliest, latest)
        }

        val goal = curve.goalStatus(inputs.goal, goalKg, todayBalance, balance, margin)

        val todayExtra = if (inputs.todayCalories <= plan) null else {
            val reached: Triple<Double, Int, Boolean>? = when {
                goal is GoalStatus.OnTrack && goalKg != null -> Triple(goalKg, goal.days, true)
                next?.days != null -> Triple(next.kg, next.days, next.isGoal)
                else -> null
            }
            reached?.let { (kg, days, isGoal) ->
                val without = curve.crossing(kg, balance, balance)
                if (without != null && days > without) TodayExtra(inputs.todayCalories - plan, days - without, isGoal) else null
            }
        }

        val habitBalance = habit - maintenance
        val habitToday = max(inputs.todayCalories, habit) - maintenance
        val habitDirection = direction(habitBalance)
        val worse = when (inputs.goal) {
            WeightGoal.LOSE -> habit - plan >= STEADY_KILOCALORIES
            WeightGoal.GAIN -> plan - habit >= STEADY_KILOCALORIES
            WeightGoal.MAINTAIN -> habitDirection != 0 && abs(habit - plan) >= STEADY_KILOCALORIES
        }
        val habitGoal = curve.goalStatus(inputs.goal, goalKg, habitToday, habitBalance, 0.0).let {
            if (it is GoalStatus.OnTrack) GoalStatus.OnTrack(it.days, null, null) else it
        }
        val habitForecast = Habit(
            intake = habit,
            plannedCalories = plan,
            dailyBalance = habitBalance,
            todayBalance = habitToday,
            levelOffKg = startKg + habitBalance / slope,
            worse = worse,
            nextDays = next?.let { curve.crossing(it.kg, habitToday, habitBalance) },
            goal = habitGoal,
            next = if (habitDirection == 0) null else {
                val (target, isGoal) = nextTarget(habitDirection)
                Target(target, isGoal, curve.crossing(target, habitToday, habitBalance), null, null)
            },
        )

        return Result.Ready(
            Forecast(
                completeDays = intake.size,
                weighInDays = points.size,
                startDate = today.minusDays(todayOffset.toLong()),
                startKg = startKg,
                todayKg = todayKg,
                todayOffset = todayOffset,
                pastBalances = pastBalances,
                todayBalance = todayBalance,
                dailyBalance = balance,
                margin = margin,
                slope = slope,
                levelOffKg = startKg + balance / slope,
                direction = direction,
                next = next,
                goal = goal,
                todayExtra = todayExtra,
                habit = habitForecast,
            )
        )
    }

    /** The forecast now, and how many days its goal date moved since the forecast a week ago
     *  ([goalShiftDays] positive: later; null without a goal date then and now). */
    data class Summary(val result: Result, val goalShiftDays: Int?)

    fun summary(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        usesPounds: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Summary {
        val result = make(profile, foods, weights, usesPounds, today, zone)
        val days = (result.forecast?.goal as? GoalStatus.OnTrack)?.days ?: return Summary(result, null)
        // make leaves out anything logged after that day.
        val earlier = make(profile, foods, weights, usesPounds, today.minusDays(7), zone)
        val earlierDays = (earlier.forecast?.goal as? GoalStatus.OnTrack)?.days ?: return Summary(result, null)
        // Both counted from their own today, which are 7 days apart.
        return Summary(result, days + 7 - earlierDays)
    }

    /** The diary, the weigh-ins and maintenance as the forecast reads them. */
    class Basis(
        /** Days before today. */
        val days: List<EmpiricalMaintenance.Day>,
        val weighIns: List<EmpiricalMaintenance.WeighIn>,
        val maintenance: Double,
        val margin: Double,
        /** Maintenance is worked out from the user's own logs, not from the profile. */
        val isFromLogs: Boolean,
    )

    fun basis(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Basis {
        val evidence = GoalEvidenceBuilder.build(profile, foods, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), today, zone)
        val days = evidence.nutritionDays.map {
            EmpiricalMaintenance.Day(it.date, it.calories, it.completeness == NutritionDayCompleteness.LIKELY_COMPLETE)
        }
        val weighIns = weights.map { EmpiricalMaintenance.WeighIn(it.date.atZone(zone).toLocalDate(), it.weightKg) }
            .filter { !it.date.isAfter(today) }
        val measured = EmpiricalMaintenance.estimate(days, weighIns, profile.tdee, today)
        val maintenance = measured?.calories?.toDouble() ?: (profile.planMaintenance ?: profile.tdee.toInt()).toDouble()
        val margin = measured?.margin?.toDouble() ?: (maintenance * EmpiricalMaintenance.FORMULA_SPREAD)
        return Basis(days, weighIns, maintenance, margin, isFromLogs = measured != null)
    }

    fun make(
        profile: UserProfile,
        foods: List<FoodEntry>,
        weights: List<WeightEntry>,
        usesPounds: Boolean,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Result {
        val basis = basis(profile, foods, weights, today, zone)
        val todayCalories = foods.filter { it.timestamp.atZone(zone).toLocalDate() == today }.sumOf { it.calories }
        return compute(
            Inputs(
                days = basis.days,
                weighIns = basis.weighIns,
                maintenance = basis.maintenance,
                maintenanceMargin = basis.margin,
                activityFactor = profile.activityLevel.multiplier,
                plannedCalories = profile.effectiveCalories.toDouble(),
                todayCalories = todayCalories.toDouble(),
                goal = profile.goal,
                goalKg = profile.goalWeightKg,
                usesPounds = usesPounds,
            ),
            today,
        )
    }
}
