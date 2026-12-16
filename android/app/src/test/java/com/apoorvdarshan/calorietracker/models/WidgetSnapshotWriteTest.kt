package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WidgetSnapshotWriteTest {
    private val base = WidgetSnapshot(
        date = Instant.parse("2026-12-16T08:00:00Z"), dayStart = Instant.parse("2026-12-15T18:30:00Z"),
        calories = 1200, calorieGoal = 2000, protein = 80.0, proteinGoal = 150,
        carbs = 100.0, carbsGoal = 220, fat = 40.0, fatGoal = 70
    )

    @Test
    fun onlyANewWriteTimeIsNotAChange() =
        assertTrue(WidgetSnapshot.sameExceptWriteTime(base, base.copy(date = Instant.parse("2026-12-16T09:00:00Z"))))

    @Test
    fun anyContentChangeIsWritten() {
        assertFalse(WidgetSnapshot.sameExceptWriteTime(base, base.copy(calories = 1300)))
        assertFalse(WidgetSnapshot.sameExceptWriteTime(base, base.copy(dayStart = Instant.parse("2026-12-16T18:30:00Z"))))
        assertFalse(WidgetSnapshot.sameExceptWriteTime(null, base))
    }
}
