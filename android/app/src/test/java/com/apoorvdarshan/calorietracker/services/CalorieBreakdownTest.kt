package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.sharedName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** shared/calorie-breakdown/examples.json, which iOS's CalorieBreakdownTests read too. */
class CalorieBreakdownTest {
    @Test
    fun sumsMatchSharedExamples() {
        val shared = SharedExample.load("calorie-breakdown")
        val defaults = shared["defaults"]
        for (example in shared.rows("examples")) {
            val name = example["name"].string
            val input = example["input"]
            assertTrue(name, defaults.fields.keys.containsAll(input.fields.keys))
            fun value(key: String) = (input.optional(key) ?: defaults[key]).orNull
            fun number(key: String) = checkNotNull(value(key)) { key }.int
            fun flag(key: String) = checkNotNull(value(key)) { key }.bool

            val day = CalorieBreakdown.of(
                CalorieBreakdown.Input(
                    goal = number("goal"), isSaved = flag("saved"),
                    planMaintenance = value("plan")?.int, planFromLogs = value("fromLogs")?.bool,
                    profileMaintenance = number("profile"), dailyChange = number("change"),
                    currentMaintenance = number("current"), dayMaintenance = number("day"), eaten = number("eaten"),
                    activeEnergy = value("active")?.int, totalEnergy = value("total")?.int, bmr = number("bmr"),
                    loggedWorkouts = value("workouts")?.int,
                    deficitSource = HomeDeficitSource.entries.first { it.storageValue == value("deficit")!!.string },
                    adaptiveGoals = flag("adaptive"), energyBurnGoals = flag("energyBurn")
                ),
                EnergyUnit.entries.first { it.storageValue == value("unit")!!.string }
            )

            val expected = example["expected"]
            assertEquals(name, expected["maintenance"].int, day.maintenance)
            assertEquals(name, expected["source"].string, day.maintenanceSource.sharedName)
            assertEquals(name, expected["lines"].list.map { it[0].string to it[1].int }, day.lines.map { it.step.sharedName to it.amount })
            assertEquals(name, expected["goal"].int, day.goal)
            assertEquals(name, expected["calculated"].bool, day.isCalculated)
            assertEquals(name, expected["weekly"].bool, day.updatesWeekly)
            assertEquals(name, expected["energyBurn"].string, day.energyBurn.sharedName)
            assertEquals(name, expected["eaten"].int, day.eaten)
            assertEquals(name, expected["left"].orNull?.int, day.left)
            assertEquals(name, expected["burned"].orNull?.let {
                CalorieBreakdown.Burned(
                    it["resting"].orNull?.int, it["active"].orNull?.int, it["total"].orNull?.int,
                    it["fromProfile"].bool, it["difference"].orNull?.int
                )
            }, day.burned)
            assertEquals(name, expected["workouts"].orNull?.int, day.loggedWorkouts)
            assertEquals(name, expected["homeMaintenance"].orNull?.int, day.homeMaintenance)
            assertEquals(name, expected["homeDifference"].orNull?.int, day.homeDifference)
        }
    }

    /** Whatever the numbers, no sum on the sheet may be off, in either unit. */
    @Test
    fun everySumAddsUp() {
        for (unit in EnergyUnit.entries) for (goal in 780..6_020 step 37) {
            for (change in listOf(-1_100, -553, -1, 0, 1, 276, 1_100)) for (plan in listOf(null, 1_301, 2_257, 5_999)) {
                val day = CalorieBreakdown.of(
                    CalorieBreakdown.Input(
                        goal = goal, planMaintenance = plan, profileMaintenance = goal - change + 3, dailyChange = change,
                        currentMaintenance = 2_111, dayMaintenance = 2_013, eaten = goal - 211,
                        activeEnergy = 333, totalEnergy = 1_777, bmr = 1_601
                    ),
                    unit
                )
                assertEquals(day.goal, day.maintenance + day.lines.sumOf { it.amount })
                assertEquals("the number on Home", unit.displayValue(goal), day.goal)
                assertEquals(day.goal - day.eaten, day.left)
                assertEquals(day.burned!!.total, day.burned!!.resting!! + day.burned!!.active!!)
                assertEquals(day.homeMaintenance!! - day.eaten, day.homeDifference)
            }
        }
    }
}
