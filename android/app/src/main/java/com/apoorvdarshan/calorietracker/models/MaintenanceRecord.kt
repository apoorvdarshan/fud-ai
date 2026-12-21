package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Preserve the local diary day and clock time across travel and DST changes. */
@Serializable
data class MaintenanceRecord(
    val calories: Int,
    val updatedAtMillis: Long,
    val offsetSeconds: Int
) {
    val localUpdate get() = Instant.ofEpochMilli(updatedAtMillis).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds))
    private val day get() = localUpdate.toLocalDate()

    companion object {
        fun effective(history: List<MaintenanceRecord>, date: LocalDate) =
            history.lastOrNull { it.day <= date }

        /** Keep the last change on each day, carrying it forward until the next change. */
        fun recording(history: List<MaintenanceRecord>, next: MaintenanceRecord): List<MaintenanceRecord> {
            if (next.calories <= 0 || effective(history, next.day)?.calories == next.calories) return history
            return (history.filterNot { it.day == next.day } + next).sortedBy { it.day }
        }
    }
}
