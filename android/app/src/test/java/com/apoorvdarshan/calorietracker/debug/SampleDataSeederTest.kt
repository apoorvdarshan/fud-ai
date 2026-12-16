package com.apoorvdarshan.calorietracker.debug

import com.apoorvdarshan.calorietracker.services.insights.DietQuality
import com.apoorvdarshan.calorietracker.services.insights.DietQualityDayResult
import com.apoorvdarshan.calorietracker.services.insights.FoodEntryDietFood
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

class SampleDataSeederTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    /** The Health tab scores a day only when 50 of 100 points can be judged; macros alone give 10. */
    @Test
    fun everySampleDayIsScoredByDietQuality() {
        val now = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant()
        var day = LocalDate.of(2026, 1, 1)
        var scored = 0
        while (day.year == 2026) {
            val foods = SampleDataSeeder.foodsFor(day, Random(day.toEpochDay()), zone, now)
            val result = DietQuality.scoreDay(foods.map(::FoodEntryDietFood))
            assertTrue("$day not scored: $result", result !is DietQualityDayResult.NotScored)
            scored++
            day = day.plusDays(1)
        }
        assertTrue(scored == 365)
    }
}
