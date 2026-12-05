package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.scale.ScaleBodyFat
import java.time.Duration
import com.apoorvdarshan.calorietracker.services.health.ExternalBodyFat
import com.apoorvdarshan.calorietracker.services.health.HealthConnectManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID
import kotlin.math.abs

/**
 * Local-only store for body-fat history. Mirrors WeightRepository — Codable
 * persistence via PreferencesStore, no goal-crossing notification yet, and
 * (until Health Connect is wired up) no external sync.
 *
 * The latest entry's value is treated as the user's "current" body fat % and
 * pushed back to UserProfile.bodyFatPercentage on every add via
 * syncProfileBodyFatToLatest, so Katch-McArdle BMR + Settings → Body Fat row
 * never drift apart.
 */
class BodyFatRepository(
    private val prefs: PreferencesStore,
    private val profileRepository: ProfileRepository,
    private val health: HealthConnectManager? = null
) {
    val entries: Flow<List<BodyFatEntry>> = prefs.bodyFatEntries.map { it.sortedBy { e -> e.date } }

    val latest: Flow<BodyFatEntry?> = prefs.bodyFatEntries.map { list ->
        list.maxByOrNull { it.date }
    }

    /** Safe to call repeatedly — no-ops once any entries exist. Mirrors
     *  WeightRepository.seedInitialWeightIfEmpty. */
    suspend fun seedInitialBodyFatIfEmpty(fraction: Double) {
        if (prefs.bodyFatEntries.first().isNotEmpty()) return
        addEntry(BodyFatEntry(bodyFatFraction = fraction))
    }

    suspend fun addEntry(entry: BodyFatEntry) {
        prefs.updateBodyFatEntries { current -> current + entry }
        syncProfileBodyFatToLatest()
        if (shouldSyncHealth()) {
            health?.writeBodyFat(entry)
        }
    }

    suspend fun deleteEntry(id: UUID) {
        // Remember the deletion first, like WeightRepository.deleteEntry: a Health Connect
        // re-import would otherwise bring back a reading another app wrote.
        prefs.addDeletedBodyFatEntryId(id.toString())
        // One worked out from a Bluetooth scale is also remembered by its time: the scale
        // app's own figure for that weigh-in has another id and another value.
        prefs.bodyFatEntries.first()
            .firstOrNull { it.id == id && it.source == WeightEntry.BLUETOOTH_SCALE_SOURCE }
            ?.let { prefs.addDeletedScaleBodyFatTime(it.date.toEpochMilli()) }
        prefs.updateBodyFatEntries { current -> current.filter { it.id != id } }
        syncProfileBodyFatToLatest()
        // Delete the HC record even when sync is off (iOS parity, best-effort) —
        // a surviving fudai-tagged record would resurrect through the own-record
        // restore path on the next full backfill.
        health?.deleteBodyFat(id)
    }

    suspend fun replaceAll(entries: List<BodyFatEntry>) {
        prefs.setBodyFatEntries(entries)
        syncProfileBodyFatToLatest()
    }

    suspend fun clear() {
        prefs.setBodyFatEntries(emptyList())
    }

    suspend fun entriesInRange(from: Instant, to: Instant): List<BodyFatEntry> =
        prefs.bodyFatEntries.first()
            .filter { it.date in from..to }
            .sortedBy { it.date }

    /**
     * Merge externally-sourced body-fat readings (e.g. a smart scale via Health
     * Connect) into local history. Idempotent: each external record maps to a
     * deterministic id so repeated imports upsert in place instead of duplicating,
     * and the user's own manual entries are preserved. Fud AI's own records restore
     * under their original UUID (reinstall recovery); the same-id upsert is a no-op
     * when the entry still exists locally. The change-token path filters own records
     * at the manager level, so live echo-imports stay suppressed — see
     * WeightRepository.importExternalWeights for the full rationale. Ids the user
     * deleted are skipped, so a re-import can't bring them back.
     */
    suspend fun importExternalBodyFats(external: List<ExternalBodyFat>) {
        val manager = health ?: return
        val incoming = toEntries(manager, external)
        if (incoming.isEmpty()) return
        var changed = false
        // Same transaction as the merge, like WeightRepository.importExternalWeights.
        val own = external.mapNotNullTo(HashSet()) { manager.ownRecordId(it.clientRecordId) }
        val deletedScaleTimes = prefs.deletedScaleBodyFatTimes.first().map(Instant::ofEpochMilli)
        prefs.updateBodyFatEntriesSkippingDeleted { current, deletedIds ->
            val merged = mergeExternalBodyFats(current, withoutScaleBodyFatEchoes(current, incoming, own, deletedScaleTimes), deletedIds)
            changed = merged != null
            merged ?: current
        }
        if (!changed) return
        syncProfileBodyFatToLatest()
    }

    /** After a Drive restore: adds only the readings the restored history lacks, like
     *  [WeightRepository.addMissingExternalWeights]; nothing restored or in the profile changes. */
    suspend fun addMissingExternalBodyFats(external: List<ExternalBodyFat>) {
        val manager = health ?: return
        val incoming = toEntries(manager, external)
        if (incoming.isEmpty()) return
        val own = external.mapNotNullTo(HashSet()) { manager.ownRecordId(it.clientRecordId) }
        val deletedScaleTimes = prefs.deletedScaleBodyFatTimes.first().map(Instant::ofEpochMilli)
        prefs.updateBodyFatEntriesSkippingDeleted { current, deletedIds ->
            addMissingById(current, withoutScaleBodyFatEchoes(current, incoming, own, deletedScaleTimes), deletedIds, BodyFatEntry::id)?.sortedBy { it.date } ?: current
        }
    }

    private fun toEntries(manager: HealthConnectManager, external: List<ExternalBodyFat>): List<BodyFatEntry> =
        external.map {
            BodyFatEntry(
                id = manager.ownRecordId(it.clientRecordId)
                    ?: externalId(it.clientRecordId, it.recordId, it.time),
                date = it.time,
                bodyFatFraction = it.bodyFatFraction
            )
        }

    /** Same as [WeightRepository.heldExternalReadingTimes], for body-fat readings. */
    suspend fun heldExternalReadingTimes(external: List<ExternalBodyFat>): List<Instant> {
        val manager = health ?: return emptyList()
        val held = prefs.bodyFatEntries.first().mapTo(HashSet()) { it.id }
        return external
            .filter { !manager.isOwnRecord(it.clientRecordId) && externalId(it.clientRecordId, it.recordId, it.time) in held }
            .map { it.time }
    }

    /** Stable id for an external record: prefer the source's clientRecordId, then the
     *  Health Connect record id, then the timestamp. The VALUE is never part of the seed,
     *  so an in-place correction upserts in place instead of duplicating. */
    private fun externalId(clientRecordId: String?, recordId: String, time: Instant): UUID {
        val seed = clientRecordId?.takeIf { it.isNotBlank() }
            ?: recordId.takeIf { it.isNotBlank() }
            ?: "hc-bodyfat:${time.toEpochMilli()}"
        return UUID.nameUUIDFromBytes(seed.toByteArray())
    }

    /** Keep UserProfile.bodyFatPercentage aligned with the latest reading so
     *  Katch-McArdle BMR + Settings → Body Fat row never drift apart. If the
     *  store is empty after a delete, leave the profile value alone — silently
     *  dropping someone's BMR formula because they cleared one row would
     *  surprise them; they can clear it explicitly via Settings. */
    private suspend fun syncProfileBodyFatToLatest() {
        val profile = profileRepository.current() ?: return
        val newest = prefs.bodyFatEntries.first().maxByOrNull { it.date } ?: return
        if (abs((profile.bodyFatPercentage ?: -1.0) - newest.bodyFatFraction) > 0.0001) {
            profileRepository.save(profile.copy(bodyFatPercentage = newest.bodyFatFraction))
        }
    }

    /** Write gate — only push to Health Connect when the user granted body-fat WRITE. */
    private suspend fun shouldSyncHealth(): Boolean {
        val manager = health ?: return false
        return prefs.healthConnectEnabled.first() && manager.hasBodyFatWrite()
    }
}

/**
 * Upserts Health Connect body-fat readings into [current] by id, skipping ids in
 * [deletedIds]. Returns the merged history sorted by date, or null when nothing changed.
 */
/**
 * [incoming] without the readings that are a Bluetooth scale weigh-in over again: the
 * scale app's own body-fat figure for a weigh-in Fud AI worked one out for itself. The two
 * formulas never agree, so the match is by time alone. Readings already held, and Fud AI's
 * own records ([ownIds]), are left alone.
 */
internal fun withoutScaleBodyFatEchoes(
    current: List<BodyFatEntry>,
    incoming: List<BodyFatEntry>,
    ownIds: Set<UUID>,
    /** When scale readings the user deleted were taken: their copies stay out too. */
    deletedScaleTimes: List<Instant> = emptyList()
): List<BodyFatEntry> {
    val scaleTimes = current.filter { it.source == WeightEntry.BLUETOOTH_SCALE_SOURCE }.map { it.date } + deletedScaleTimes
    if (scaleTimes.isEmpty()) return incoming
    val held = current.mapTo(HashSet()) { it.id }
    return incoming.filterNot { entry ->
        entry.id !in held && entry.id !in ownIds &&
            scaleTimes.any { Duration.between(it, entry.date).abs() <= ScaleBodyFat.echoWindow }
    }
}

internal fun mergeExternalBodyFats(
    current: List<BodyFatEntry>,
    incoming: List<BodyFatEntry>,
    deletedIds: Set<String>
): List<BodyFatEntry>? {
    val byId = current.associateBy { it.id }.toMutableMap()
    var changed = false
    for (entry in incoming) {
        if (entry.id.toString() in deletedIds) continue
        val existing = byId[entry.id]
        if (existing == null || abs(existing.bodyFatFraction - entry.bodyFatFraction) > 0.0001 || existing.date != entry.date) {
            byId[entry.id] = if (entry.source == null && existing?.source != null) entry.copy(source = existing.source) else entry
            changed = true
        }
    }
    return if (changed) byId.values.sortedBy { it.date } else null
}
