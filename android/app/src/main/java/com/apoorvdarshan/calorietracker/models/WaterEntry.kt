package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

@Serializable
data class WaterEntry(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    @Serializable(with = InstantSerializer::class)
    val date: Instant = Instant.now(),
    val milliliters: Int,
    /** Name of the app a drink read from Health Connect came from; null for Fud AI's own.
     *  A drink with a source is never written to Health Connect. */
    val source: String? = null
)
