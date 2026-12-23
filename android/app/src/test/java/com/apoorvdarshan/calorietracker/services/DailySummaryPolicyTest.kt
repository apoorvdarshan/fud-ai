package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class DailySummaryPolicyTest {
    @Test
    fun `measured total burn wins over active plus bmr fallback`() {
        assertEquals(
            2_400,
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = 2_400,
                externalActiveCalories = 500,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `active plus bmr is used when measured total is missing`() {
        assertEquals(
            2_200,
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = null,
                externalActiveCalories = 500,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `missing measured and active burn leaves burned energy out`() {
        assertNull(
            DailySummaryPolicy.resolveBurnedCalories(
                measuredTotalCalories = null,
                externalActiveCalories = 0,
                profileBmrCalories = 1_700
            )
        )
    }

    @Test
    fun `burn above intake is a deficit`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_000, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.DEFICIT, result.direction)
        assertEquals(400, result.differenceCalories)
    }

    @Test
    fun `intake above burn is a surplus`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_600, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.SURPLUS, result.direction)
        assertEquals(200, result.differenceCalories)
    }

    @Test
    fun `equal intake and burn is balanced`() {
        val result = DailySummaryPolicy.balance(eatenCalories = 2_400, burnedCalories = 2_400)
        assertEquals(CalorieBalanceDirection.BALANCED, result.direction)
        assertEquals(0, result.differenceCalories)
    }

    private fun left(
        eatenCalories: Int = 1_500,
        eatenProtein: Double = 90.0,
        proteinGoal: Int = 150,
        energyUnit: EnergyUnit = EnergyUnit.KCAL
    ) = DailySummaryPolicy.left(eatenCalories, calorieGoal = 2_000, eatenProtein, proteinGoal, energyUnit)

    @Test
    fun `calories and protein left are both shown`() {
        assertEquals(DailySummaryLeft(1_500, 2_000, energyLeft = 500, proteinLeft = 60), left())
        // Eaten protein is rounded before it is taken off the goal.
        assertEquals(1, left(eatenProtein = 149.4).proteinLeft)
    }

    @Test
    fun `protein is left out once its goal is reached`() {
        for (eaten in listOf(149.5, 150.0, 180.0)) {
            assertEquals(DailySummaryLeft(1_500, 2_000, energyLeft = 500, proteinLeft = null), left(eatenProtein = eaten))
        }
    }

    @Test
    fun `protein is left out without a protein goal`() {
        assertNull(left(eatenProtein = 0.0, proteinGoal = 0).proteinLeft)
    }

    @Test
    fun `protein is left out once the calories are used up`() {
        for (eaten in listOf(2_000, 2_300)) {
            assertEquals(DailySummaryLeft(eaten, 2_000, energyLeft = 0, proteinLeft = null), left(eatenCalories = eaten))
        }
    }

    @Test
    fun `kilojoules convert the energy and keep protein in grams`() {
        assertEquals(
            DailySummaryLeft(6_276, 8_368, energyLeft = 2_092, proteinLeft = 60),
            left(energyUnit = EnergyUnit.KJ)
        )
    }

    @Test
    fun `summary names what is left`() {
        val xml = RepoFiles.find("src/main/res/values/strings.xml").readText()
        fun text(name: String, vararg values: Int) =
            Regex("<string name=\"$name\">(.*?)</string>").find(xml)!!.groupValues[1].format(Locale.US, *values.toTypedArray())
        assertEquals(
            "You ate 1,500 of 2,000 kcal today. 500 kcal and 60 g protein left.",
            text("notif_summary_protein_left", 1_500, 2_000, 500, 60)
        )
        assertEquals(
            "You ate 6,276 of 8,368 kJ today. 2,092 kJ and 60 g protein left.",
            text("notif_summary_protein_left_kj", 6_276, 8_368, 2_092, 60)
        )
        assertEquals("500 kcal and 60 g protein left", text("notif_summary_line_protein_left", 500, 60))
        assertEquals("500 kcal left", text("notif_summary_line_left", 500))
    }
}
