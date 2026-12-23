package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.FoodJsonParser
import com.apoorvdarshan.calorietracker.services.ai.GoalCalculation
import com.apoorvdarshan.calorietracker.sharedName
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** shared/maintenance/examples.json, worked out by its reference script. */
class MaintenanceParityTest {
    private val today = LocalDate.of(2026, 3, 20)

    @Test
    fun estimatesMatchSharedExamples() {
        for (example in SharedExample.load("maintenance").rows("estimates")) {
            val name = example["name"].string
            val result = EmpiricalMaintenance.estimate(
                days = example["intake"].list.map {
                    EmpiricalMaintenance.Day(today.minusDays(it[0].int.toLong()), it[1].orNull?.int ?: 0, isComplete = it[1].orNull != null)
                },
                weighIns = example["weighIns"].list.map { EmpiricalMaintenance.WeighIn(today.minusDays(it[0].int.toLong()), it[1].double) },
                formulaCalories = example["formula"].double,
                today = today,
            )
            val expected = example["expected"].orNull
            if (expected == null) {
                assertNull(name, result)
                continue
            }
            checkNotNull(result) { name }
            assertEquals(name, expected["calories"].int, result.calories)
            assertEquals(name, expected["fromDataAlone"].int, result.caloriesFromDataAlone)
            assertEquals(name, expected["margin"].int, result.margin)
            assertEquals(name, expected["windowDays"].int, result.windowDays)
            assertEquals(name, expected["completeDays"].int, result.completeDays)
            assertEquals(name, expected["weighInDays"].int, result.weighInDays)
            assertEquals(name, expected["weeklyChangeKg"].double, result.weeklyChangeKg, 1e-6)
        }
    }

    @Test
    fun aiAnswersMatchSharedExamples() {
        val nutrients = OptionalNutrient.values().joinToString(",") {
            "\"${if (it == OptionalNutrient.OMEGA3) "omega_3" else it.name.lowercase()}\":${it.defaultGoal}"
        }
        for (example in SharedExample.load("maintenance").rows("aiAnswers")) {
            val name = example["name"].string
            val person = example["person"]
            val birthday = LocalDate.now().minusYears(person["age"].int.toLong()).minusMonths(1)
            val profile = UserProfile(
                birthday = birthday.atStartOfDay(ZoneId.systemDefault()).toInstant(),
                gender = Gender.entries.first { it.sharedName == person["gender"].string },
                heightCm = person["heightCm"].double,
                weightKg = person["weightKg"].double,
                activityLevel = ActivityLevel.entries.first { it.sharedName == person["activityLevel"].string },
                goal = WeightGoal.entries.first { it.sharedName == person["goal"].string },
                weeklyChangeKg = person["weeklyChangeKg"].orNull?.double,
                trainsOutsideApp = person["trainsOutsideApp"].bool,
            )
            val burn = example["energyBurn"].orNull?.int
            val learned = example["logs"].orNull?.let {
                EmpiricalMaintenance(it["calories"].int, it["calories"].int, it["margin"].int, 42, 40, 12, 0.0)
            }

            // What a refused answer ends up as.
            val local = GoalCalculation.local(profile, burn, learned?.calories)
            assertEquals(name, example["appMaintenance"].int, local.maintenance)
            assertEquals(name, local.calories, local.protein * 4 + local.carbs * 4 + local.fat * 9)

            val answer = example["answer"].toString().removeSuffix("}") + ""","nutrients":{$nutrients},"reason":"Because"}"""
            val result = runCatching {
                FoodJsonParser.parseGoalCalculation(answer, profile, combined = true, learned = learned, measuredTdee = burn)
            }.onFailure { if (it !is AiError.InvalidResponse) throw it }.getOrNull()
            val expected = example["expected"].orNull
            if (expected == null) {
                assertNull(name, result)
                continue
            }
            checkNotNull(result) { name }
            assertEquals(name, expected["maintenance"].int, result.maintenance)
            assertEquals(name, expected["calories"].int, result.calories)
            assertEquals(name, expected["protein"].int, result.protein)
            assertEquals(name, expected["carbs"].int, result.carbs)
            assertEquals(name, expected["fat"].int, result.fat)
            assertEquals(name, expected["keepsReason"].bool, result.reason != null)
            assertEquals(name, learned != null, result.fromLogs)
        }
    }

    @Test
    fun balancesMatchSharedExamples() {
        for (example in SharedExample.load("maintenance").rows("balances")) {
            val name = example["name"].string
            val balance = CumulativeEnergyBalance.build(
                dailyCalories = example["logged"].list.map { it[0].date to it[1].int },
                maintenance = example["maintenance"].int,
                goal = WeightGoal.entries.first { it.sharedName == example["goal"].string },
                currentKg = example["currentKg"].orNull?.double,
                goalKg = example["goalKg"].orNull?.double,
                maintenanceByDay = example["maintenanceByDay"].fields.map { (day, kcal) -> LocalDate.parse(day) to kcal.int }.toMap(),
            )
            val expected = example["expected"]
            assertEquals(name, expected["points"].list.map { it[0].date to it[1].int }, balance.points)
            assertEquals(name, expected["total"].int, balance.total)
            assertEquals(name, expected["equivalentKg"].double, balance.equivalentKg, 1e-6)
            assertEquals(name, expected["maintenance"].int, balance.maintenance)
            assertEquals(name, expected["remainingToGoal"].orNull?.int, balance.remainingToGoal)
            for (asked in example["nearest"].list) {
                val nearest = balance.indexNearest(asked[0].date)?.let { balance.points[it].first }
                assertEquals(name, asked[1].orNull?.date, nearest)
            }
        }
    }
}
