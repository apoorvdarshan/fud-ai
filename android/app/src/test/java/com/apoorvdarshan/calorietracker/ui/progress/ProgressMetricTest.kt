package com.apoorvdarshan.calorietracker.ui.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMetricTest {
    @Test
    fun conditionalMetricsKeepApprovedPreferenceOrder() {
        assertEquals(
            listOf(
                ProgressMetric.WEIGHT,
                ProgressMetric.BODY_FAT,
                ProgressMetric.WORKOUTS
            ),
            availableProgressMetrics(bodyFatAvailable = true, workoutHistoryAvailable = true)
        )
        assertEquals(
            listOf(ProgressMetric.WEIGHT),
            availableProgressMetrics(bodyFatAvailable = false, workoutHistoryAvailable = false)
        )
    }

    @Test
    fun stepsMetricOnlyAppearsWithHealthConnectAndComesLast() {
        assertEquals(
            listOf(
                ProgressMetric.WEIGHT,
                ProgressMetric.BODY_FAT,
                ProgressMetric.WORKOUTS,
                ProgressMetric.STEPS
            ),
            availableProgressMetrics(
                bodyFatAvailable = true,
                workoutHistoryAvailable = true,
                stepsAvailable = true
            )
        )
        assertEquals(
            listOf(ProgressMetric.WEIGHT, ProgressMetric.STEPS),
            availableProgressMetrics(
                bodyFatAvailable = false,
                workoutHistoryAvailable = false,
                stepsAvailable = true
            )
        )
    }

    @Test
    fun distanceComesBeforeStepsAndOnlyWithADistance() {
        assertEquals(
            listOf(ProgressMetric.WEIGHT, ProgressMetric.DISTANCE, ProgressMetric.STEPS),
            availableProgressMetrics(
                bodyFatAvailable = false, workoutHistoryAvailable = false, stepsAvailable = true, distanceAvailable = true
            )
        )
    }

    @Test
    fun strengthComesAfterWorkoutsAndOnlyWithACountedSet() {
        assertEquals(
            listOf(ProgressMetric.WEIGHT, ProgressMetric.WORKOUTS, ProgressMetric.STRENGTH, ProgressMetric.DISTANCE),
            availableProgressMetrics(
                bodyFatAvailable = false, workoutHistoryAvailable = true, distanceAvailable = true, strengthAvailable = true
            )
        )
    }

    @Test
    fun progressStatsSwitchToTwoRowsAtAccessibilityFontScale() {
        assertFalse(shouldUseTwoRowProgressStats(1.0f))
        assertFalse(shouldUseTwoRowProgressStats(1.19f))
        assertTrue(shouldUseTwoRowProgressStats(1.2f))
        assertTrue(shouldUseTwoRowProgressStats(2.0f))
    }
}
