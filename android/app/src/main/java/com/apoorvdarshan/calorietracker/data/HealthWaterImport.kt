package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.services.health.ExternalWater
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** How far back every sync reads other apps' water again. */
internal val HEALTH_WATER_WINDOW: Duration = Duration.ofDays(30)

/** Made from the record id, so a drink read twice is never in the diary twice. */
internal fun healthWaterId(recordId: String): UUID = UUID.nameUUIDFromBytes(recordId.toByteArray())

/** Whether the sync put this drink in the diary: only [healthWaterId] makes name-based (version 3)
 *  ids. A drink with a source from an iPhone's diary file, or one imported as new, has another
 *  kind of id. No record here belongs to it, so the sync must leave it alone. */
private val WaterEntry.isHealthCopy: Boolean get() = source != null && id.version() == 3

/**
 * [diary] after a sync that read [records] for [from, to): missing drinks are added, changed ones
 * updated, and copies in that window whose record is gone are dropped. Drinks in [removed] were
 * deleted by the user and stay out. Returns an equal list when nothing changed.
 */
internal fun mirroredHealthWater(
    diary: List<WaterEntry>,
    records: List<ExternalWater>,
    removed: Set<UUID>,
    from: Instant,
    to: Instant
): List<WaterEntry> {
    val saved = diary.associateBy { it.id }
    val drinks = records.filter { it.time in from..<to }.associate { record ->
        val id = healthWaterId(record.recordId)
        // The name is unknown once the app is uninstalled; keep the one already shown.
        id to WaterEntry(id, record.time, record.milliliters, record.appName ?: saved[id]?.source ?: record.originPackage)
    } - removed
    return diary.mapNotNull { entry ->
        drinks[entry.id] ?: entry.takeUnless { it.isHealthCopy && it.date in from..<to }
    } + drinks.values.filter { it.id !in saved }
}

/**
 * The drinks from other apps the user removed, as "id epochMillis", after the diary went from
 * [before] to [after]. One that is back in the diary is forgotten, as are those older than the
 * window, which no sync reads anymore.
 */
internal fun removedHealthWater(
    remembered: Set<String>,
    before: List<WaterEntry>,
    after: List<WaterEntry>,
    now: Instant
): Set<String> {
    val inDiary = after.mapTo(HashSet()) { it.id.toString() }
    val oldest = now.minus(HEALTH_WATER_WINDOW).toEpochMilli()
    return (remembered + before.filter { it.isHealthCopy }.map { "${it.id} ${it.date.toEpochMilli()}" })
        .filterTo(mutableSetOf()) { row ->
            val (id, date) = row.split(" ")
            id !in inDiary && date.toLong() >= oldest
        }
}

internal fun removedHealthWaterIds(remembered: Set<String>): Set<UUID> =
    remembered.mapTo(HashSet()) { UUID.fromString(it.substringBefore(" ")) }
