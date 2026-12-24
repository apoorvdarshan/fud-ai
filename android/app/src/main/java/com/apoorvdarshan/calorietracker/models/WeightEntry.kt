package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

@Serializable
data class WeightEntry(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    @Serializable(with = InstantSerializer::class)
    val date: Instant = Instant.now(),
    val weightKg: Double,
    /**
     * Where the reading came from, when that matters afterwards: a weigh-in
     * read from a Bluetooth scale carries [BLUETOOTH_SCALE_SOURCE], because the scale's own
     * app usually mirrors the same weigh-in into Health Connect with its own rounding and
     * the import has to recognise that copy. One imported from another app in Health Connect
     * carries [HEALTH_SOURCE]; those imported before 24 December 2026 don't, but their ids are
     * made from the record (UUID version 3). Null for everything else, and then not written.
     */
    val source: String? = null
) {
    val weightLbs: Double get() = weightKg * 2.20462

    companion object {
        const val BLUETOOTH_SCALE_SOURCE = "bluetoothScale"
        const val HEALTH_SOURCE = "health"
    }
}

/**
 * A weigh-in read from a Bluetooth scale that the user then deleted (or undid). Its time
 * and weight are remembered so the scale app's copy of it in Health Connect, which has
 * another id and its own rounding, is not imported in its place.
 */
@Serializable
data class DeletedScaleWeighIn(
    @Serializable(with = InstantSerializer::class)
    val date: Instant,
    val weightKg: Double
)
