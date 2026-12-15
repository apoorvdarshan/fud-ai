package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.services.insights.DietQualityPeriodResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A diet quality result keeps the window it was scored for, so Progress never shows it as another window's. */
class DietQualityWindowResultTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val lastWeekStart = LocalDate.of(2026, 12, 2)
    private val lastWeekEnd = LocalDate.of(2026, 12, 8)

    @Test
    fun aResultIsCurrentOnlyForTheWindowItWasScoredFor() {
        val scored = DietQualityWindowResult(lastWeekStart, lastWeekEnd, zone, DietQualityPeriodResult(scoredDays = 4, score = 71.0))
        assertTrue(scored.isFor(lastWeekStart, lastWeekEnd, zone))
        // The user moved on to this week while last week's score is still being replaced.
        assertFalse(scored.isFor(lastWeekStart.plusDays(7), lastWeekEnd.plusDays(7), zone))
        // Week to month: the same last day, an earlier first day.
        assertFalse(scored.isFor(lastWeekEnd.minusDays(29), lastWeekEnd, zone))
        // Another time zone splits the diary into different days.
        assertFalse(scored.isFor(lastWeekStart, lastWeekEnd, ZoneId.of("Asia/Kolkata")))
    }
}
