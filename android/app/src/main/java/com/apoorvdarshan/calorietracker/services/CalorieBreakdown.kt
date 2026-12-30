package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import kotlin.math.abs

/**
 * The sums behind a day's calories, for the sheet that explains them. It only explains numbers
 * that already exist and never sets one. The rules are in shared/calorie-breakdown.
 *
 * Every amount is in the unit on screen. The last line of a sum takes the rounding of the others,
 * so it also adds up in kilojoules.
 */
data class CalorieBreakdown(
    val maintenance: Int,
    val maintenanceSource: Source,
    val lines: List<Line>,
    val goal: Int,
    /** The app worked the goal out, so nobody typed it. */
    val isCalculated: Boolean,
    val updatesWeekly: Boolean,
    val energyBurn: EnergyBurn,
    val eaten: Int,
    /** Goal minus eaten. Null without a goal. */
    val left: Int?,
    /** Null when nothing was measured. */
    val burned: Burned?,
    /** Only when nothing was measured: a watch may have counted the same workout. */
    val loggedWorkouts: Int?,
    /** The day's maintenance, when Home counts its deficit from it. */
    val homeMaintenance: Int?,
    /** That maintenance minus eaten. */
    val homeDifference: Int?
) {
    /** Where the maintenance a goal starts from comes from. */
    enum class Source {
        /** The plan's, learned from food and weight logs. */
        LOGS,
        /** The plan's, before there were enough logs. */
        STARTING,
        /** The plan's, saved before the app kept which of the two it was. */
        PLAN,
        /** BMR × activity level. */
        PROFILE,
        /** Home's estimate, which a goal set by hand was not worked out from. */
        CURRENT
    }

    enum class Step {
        CHANGE, MINIMUM, MAXIMUM, ROUNDING,
        /** What is between maintenance and a goal that was not worked out from it. */
        OWN
    }

    enum class EnergyBurn { OFF, UNTIL_LOGS, REPLACED_BY_LOGS }

    /** [amount] is signed: what this step adds. */
    data class Line(val step: Step, val amount: Int)

    data class Burned(
        /** Resting and active are both null when only the total is known. */
        val resting: Int? = null,
        val active: Int? = null,
        /** Null when only active energy is known. */
        val total: Int? = null,
        /** Resting energy is the profile's, for a full day, because none was measured. */
        val restingFromProfile: Boolean = false,
        /** Burned minus eaten. */
        val difference: Int? = null
    )

    data class Input(
        val goal: Int,
        /** Whether a goal is saved, by a plan or by hand. Without one it follows the profile. */
        val isSaved: Boolean = true,
        val planMaintenance: Int? = null,
        val planFromLogs: Boolean? = null,
        val profileMaintenance: Int,
        /** The plan's daily change: negative to lose weight. */
        val dailyChange: Int,
        /** Home's maintenance today. */
        val currentMaintenance: Int,
        /** Home's maintenance on the day shown. Zero when unknown. */
        val dayMaintenance: Int,
        val eaten: Int,
        val activeEnergy: Int? = null,
        val totalEnergy: Int? = null,
        val bmr: Int,
        val loggedWorkouts: Int? = null,
        val deficitSource: HomeDeficitSource = HomeDeficitSource.ESTIMATED,
        val adaptiveGoals: Boolean = false,
        val energyBurnGoals: Boolean = false
    )

    companion object {
        /** The limits of a calculated goal (`GoalCalculation`). */
        const val MIN_GOAL = 800
        const val MAX_GOAL = 6_000

        /** A plan may be this far from its own sum. */
        const val ROUNDING = 10

        fun of(input: Input, unit: EnergyUnit = EnergyUnit.KCAL): CalorieBreakdown {
            fun shown(kcal: Int) = unit.displayValue(kcal)

            val plan = input.planMaintenance.takeIf { input.isSaved }
            val start = plan ?: input.profileMaintenance
            val sum = start + input.dailyChange
            val limited = sum.coerceIn(MIN_GOAL, MAX_GOAL)
            val rest = input.goal - sum
            val calculated = abs(rest) <= ROUNDING || input.goal == limited

            val base = if (calculated) start else plan ?: input.currentMaintenance.takeIf { it > 0 } ?: start
            val goal = shown(input.goal)
            val maintenance = shown(base)
            // Rounded away from zero like Swift, which kotlin.math.roundToInt doesn't do for negatives.
            val change = if (input.dailyChange < 0) -shown(-input.dailyChange) else shown(input.dailyChange)
            val lines = when {
                !calculated -> listOf(Line(Step.OWN, goal - maintenance))
                rest == 0 -> if (input.dailyChange == 0) emptyList() else listOf(Line(Step.CHANGE, goal - maintenance))
                else -> {
                    val last = when {
                        input.goal != limited || limited == sum -> Step.ROUNDING
                        rest > 0 -> Step.MINIMUM
                        else -> Step.MAXIMUM
                    }
                    listOfNotNull(
                        Line(Step.CHANGE, change).takeIf { change != 0 },
                        Line(last, goal - maintenance - change)
                    )
                }
            }

            val eaten = shown(maxOf(input.eaten, 0))
            // Someone who hides the deficit on Home gets none here either, and an empty diary has none.
            val comparesEaten = input.deficitSource != HomeDeficitSource.HIDDEN && input.eaten > 0
            val active = input.activeEnergy?.takeIf { it > 0 }
            val total = input.totalEnergy?.takeIf { it > 0 }
            val burned = when {
                total != null && active != null && active <= total ->
                    Burned(shown(total) - shown(active), shown(active), shown(total))
                total != null -> Burned(total = shown(total))
                active != null && input.deficitSource == HomeDeficitSource.BURNED && input.bmr > 0 -> {
                    val withRest = shown(input.bmr + active)
                    Burned(withRest - shown(active), shown(active), withRest, restingFromProfile = true)
                }
                active != null -> Burned(active = shown(active))
                else -> null
            }?.let { day -> day.copy(difference = day.total?.takeIf { comparesEaten }?.let { it - eaten }) }

            val homeMaintenance = input.dayMaintenance
                .takeIf { it > 0 && comparesEaten && input.deficitSource == HomeDeficitSource.ESTIMATED }?.let(::shown)
            return CalorieBreakdown(
                maintenance = maintenance,
                maintenanceSource = when {
                    plan == null -> if (calculated) Source.PROFILE else Source.CURRENT
                    input.planFromLogs == null -> Source.PLAN
                    else -> if (input.planFromLogs) Source.LOGS else Source.STARTING
                },
                lines = lines,
                goal = goal,
                isCalculated = calculated,
                updatesWeekly = calculated && input.adaptiveGoals,
                energyBurn = when {
                    !input.energyBurnGoals || plan == null -> EnergyBurn.OFF
                    input.planFromLogs == true -> EnergyBurn.REPLACED_BY_LOGS
                    else -> EnergyBurn.UNTIL_LOGS
                },
                eaten = eaten,
                left = if (input.goal > 0) goal - eaten else null,
                burned = burned,
                loggedWorkouts = input.loggedWorkouts?.takeIf { it > 0 && burned == null }?.let(::shown),
                homeMaintenance = homeMaintenance,
                homeDifference = homeMaintenance?.let { it - eaten }
            )
        }
    }
}
