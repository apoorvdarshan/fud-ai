package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.services.ai.CoachContext
import com.apoorvdarshan.calorietracker.services.ai.SharedAiPrompts
import com.apoorvdarshan.calorietracker.ui.navigation.AppNavigator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Day Starts At (#860): shared/day-start/examples.json, and what the app does with it. */
class DiaryDayTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val yesterday = LocalDate.of(2026, 12, 22)
    private val calendarDay = yesterday.plusDays(1)
    private fun at(day: LocalDate, time: String) = day.atTime(LocalTime.parse(time)).atZone(berlin).toInstant()

    @Before
    fun prompts() = SharedAiPrompts.install()

    @After
    fun midnightAgain() { DiaryDay.startMinutes = 0 }

    @Test
    fun daysMatchSharedExamples() {
        for (day in SharedExample.load("day-start").rows("days")) {
            val name = day["name"].string
            val zone = ZoneId.of(day["time_zone"].string)
            val now = OffsetDateTime.parse(day["now"].string).toInstant()
            val start = DiaryDay.checked(day["start_minutes"].int)
            val logged = DiaryDay.moment(now, zone, start)
            assertEquals(name, day["today"].date, DiaryDay.today(now, zone, start))
            assertEquals(name, day["logged"].dateTime, logged.atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS))
            assertEquals(name, OffsetDateTime.parse(day["next_start"].string).toInstant(), DiaryDay.nextStart(now, zone, start))
            // The meal goes by the time it really was.
            assertTrue(name, Duration.between(now, DiaryDay.clock(logged, now, zone, start)).abs() < Duration.ofMillis(500))
        }
    }

    @Test
    fun aNightKeepsItsOrderAsStoredAndGivesTheTimeBackOnAnotherDay() {
        val now = at(calendarDay, "06:29")
        val logged = (0 until 390 * 60 step 5).map { DiaryDay.moment(at(calendarDay, "00:00").plusSeconds(it.toLong()), berlin, 390).toEpochMilli() }
        assertTrue(logged.zipWithNext().all { (first, second) -> first < second })
        assertTrue(logged.all { Instant.ofEpochMilli(it).atZone(berlin).toLocalDate() == yesterday })

        val two = DiaryDay.moment(at(calendarDay, "02:00"), berlin, 390).atZone(berlin).toLocalTime()
        fun picked(day: LocalDate, time: LocalTime) = DiaryDay.pickedTime(day, yesterday, time, now, berlin, 390)
        assertEquals(LocalTime.of(2, 0), picked(calendarDay, two).plusSeconds(1).truncatedTo(ChronoUnit.MINUTES))
        assertEquals(two, picked(yesterday, two))
        assertEquals(LocalTime.of(21, 0), picked(calendarDay, LocalTime.of(21, 0)))
    }

    @Test
    fun theCalendarDayIsPlannedUntilItStarts() {
        DiaryDay.startMinutes = 390
        val now = at(calendarDay, "02:00")
        fun planned(time: String, at: Instant = now) = FoodPlanning.isPlanned(food(at(calendarDay, time)), at, berlin)
        assertTrue(planned("08:00"))
        assertFalse(planned("01:00"))
        assertFalse(planned("02:00"))
        assertFalse(planned("08:00", at = at(calendarDay, "06:30")))
        assertFalse(FoodPlanning.isPlanned(food(DiaryDay.moment(now, berlin)), now, berlin))
    }

    @Test
    fun homeMovesOnWhenTheDayStartsAndWorkoutsAtMidnight() {
        var now = at(yesterday, "22:00")
        val navigator = AppNavigator({ now.atZone(berlin).toLocalDate() }, { DiaryDay.today(now, berlin, 390) })
        navigator.workoutDiaryDate.value = yesterday
        now = at(calendarDay, "02:00")
        navigator.refreshDiaryDates()
        assertEquals(yesterday, navigator.homeDiaryDate.value)
        assertEquals(calendarDay, navigator.workoutDiaryDate.value)
        now = at(calendarDay, "06:30")
        navigator.refreshDiaryDates()
        assertEquals(calendarDay, navigator.homeDiaryDate.value)
    }

    @Test
    fun coachIsToldTheFoodDayOnlyWhileItDiffers() {
        assertEquals("", CoachContext.foodDayLine(at(calendarDay, "02:00"), berlin))
        DiaryDay.startMinutes = 390
        assertEquals("", CoachContext.foodDayLine(at(calendarDay, "06:30"), berlin))
        assertTrue(CoachContext.foodDayLine(at(calendarDay, "02:00"), berlin).contains("For food and water, today is 2026-12-22."))
    }

    private fun food(time: Instant) = FoodEntry(
        name = "Toast", calories = 90, protein = 3.0, carbs = 15.0, fat = 1.0, timestamp = time, source = FoodSource.MANUAL
    )
}
