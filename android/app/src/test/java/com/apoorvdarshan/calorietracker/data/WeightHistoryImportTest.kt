package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.DeletedScaleWeighIn
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.scale.ScaleEcho
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class WeightHistoryImportTest {
    private val day = Instant.parse("2026-09-21T08:00:00Z")

    @Test
    fun deletedWeighInIsNotResurrectedByAHealthConnectReimport() {
        val scaleReading = WeightEntry(id = UUID.randomUUID(), date = day, weightKg = 81.4)
        val kept = WeightEntry(id = UUID.randomUUID(), date = day.plusSeconds(86_400), weightKg = 81.0)

        // The user deleted the scale reading; a full backfill delivers it again.
        val merged = mergeExternalWeights(
            current = listOf(kept),
            incoming = listOf(scaleReading, kept),
            deletedIds = setOf(scaleReading.id.toString())
        )

        assertNull(merged)
    }

    @Test
    fun olderBackfilledWeighInsAreMergedInDateOrder() {
        val recent = WeightEntry(date = day, weightKg = 80.0)
        val older = WeightEntry(date = day.minusSeconds(86_400L * 500), weightKg = 92.0)
        val deleted = WeightEntry(date = day.minusSeconds(86_400L * 400), weightKg = 90.0)

        val merged = mergeExternalWeights(
            current = listOf(recent),
            incoming = listOf(deleted, older),
            deletedIds = setOf(deleted.id.toString())
        )

        assertEquals(listOf(older, recent), merged)
    }

    @Test
    fun valueCorrectionUpsertsAndDuplicateIdsCollapse() {
        val id = UUID.randomUUID()
        val original = WeightEntry(id = id, date = day, weightKg = 80.0)
        val corrected = original.copy(weightKg = 79.6)

        assertEquals(listOf(corrected), mergeExternalWeights(listOf(original), listOf(corrected), emptySet()))
        assertEquals(listOf(original), mergeExternalWeights(listOf(original, original), listOf(original), emptySet()))
        assertNull(mergeExternalWeights(listOf(original), listOf(original), emptySet()))
    }

    @Test
    fun afterARestoreHealthConnectOnlyAddsWeighInsTheBackupLacks() {
        val restored = WeightEntry(date = day, weightKg = 80.0)
        // Health Connect still holds an older value under the same id; the restore wins.
        val olderCopy = restored.copy(weightKg = 81.5)
        val newer = WeightEntry(date = day.plusSeconds(86_400), weightKg = 79.6)
        val deleted = WeightEntry(date = day.minusSeconds(86_400), weightKg = 82.0)

        val merged = addMissingById(
            current = listOf(restored),
            incoming = listOf(olderCopy, newer, newer, deleted),
            deletedIds = setOf(deleted.id.toString()),
            id = WeightEntry::id
        )

        assertEquals(listOf(restored, newer), merged)
        assertNull(addMissingById(listOf(restored), listOf(olderCopy), emptySet(), WeightEntry::id))
    }

    // -- Weigh-ins read from a Bluetooth scale ------------------------------------------

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun fromScale(weightKg: Double, date: Instant = day) =
        WeightEntry(date = date, weightKg = weightKg, source = WeightEntry.BLUETOOTH_SCALE_SOURCE)

    private fun reading(weightKg: Double, minutesLater: Double) =
        WeightEntry(date = day.plusMillis((minutesLater * 60_000).toLong()), weightKg = weightKg)

    @Test
    fun entriesSavedBeforeTheSourceExistedStillDecode() {
        val id = UUID.randomUUID()
        val entries = json.decodeFromString(
            ListSerializer(WeightEntry.serializer()),
            """[{"id":"$id","date":${day.toEpochMilli()},"weightKg":72.35}]"""
        )
        assertEquals(listOf(WeightEntry(id = id, date = day, weightKg = 72.35)), entries)
        assertNull(entries.single().source)
    }

    @Test
    fun theSourceSurvivesSavingAndAnUnknownOneDoesNotBreakDecoding() {
        val entry = fromScale(72.35)
        val saved = json.decodeFromString(WeightEntry.serializer(), json.encodeToString(WeightEntry.serializer(), entry))
        assertEquals(entry, saved)
        assertEquals(WeightEntry.BLUETOOTH_SCALE_SOURCE, saved.source)

        // An entry with no source writes no key, so it is stored exactly as before.
        assertFalse("source" in json.encodeToString(WeightEntry.serializer(), WeightEntry(date = day, weightKg = 70.0)))

        // A source this build has never heard of is kept as text, not rejected.
        val future = """{"id":"${UUID.randomUUID()}","date":${day.toEpochMilli()},"weightKg":70,"source":"somethingNewer"}"""
        assertEquals("somethingNewer", json.decodeFromString(WeightEntry.serializer(), future).source)

        // A deleted scale weigh-in is remembered by its time and weight.
        val deleted = DeletedScaleWeighIn(day, 72.35)
        assertEquals(deleted, json.decodeFromString(DeletedScaleWeighIn.serializer(), json.encodeToString(DeletedScaleWeighIn.serializer(), deleted)))
    }

    @Test
    fun aMirroredScaleWeighInIsNotImportedAgain() {
        val logged = fromScale(72.35)
        // The scale's app rounds its own way, and the time on its copy is its own: the
        // scale's clock, or the moment the app synced.
        for ((weightKg, minutesLater) in listOf(72.3 to 0.0, 72.4 to 1.0, 72.35 to -8.0, 72.49 to 150.0, 72.22 to -170.0, 72.3 to 180.0)) {
            val mirror = reading(weightKg, minutesLater)
            assertEquals(
                "$weightKg kg, $minutesLater min later",
                emptyList<WeightEntry>(), withoutScaleEchoes(listOf(logged), listOf(mirror), emptySet(), emptyList())
            )
        }
        // On the other side of midnight it is still the same weigh-in.
        val lateEvening = fromScale(72.35, Instant.parse("2026-12-05T23:56:00Z"))
        val afterMidnight = WeightEntry(date = lateEvening.date.plusSeconds(9 * 60), weightKg = 72.3)
        assertTrue(withoutScaleEchoes(listOf(lateEvening), listOf(afterMidnight), emptySet(), emptyList()).isEmpty())
    }

    @Test
    fun otherReadingsStillComeIn() {
        val logged = fromScale(72.35)
        fun imported(entry: WeightEntry, current: List<WeightEntry> = listOf(logged)) =
            withoutScaleEchoes(current, listOf(entry), emptySet(), emptyList())

        // Further away than a rounding difference: a real second weigh-in that day.
        assertEquals(1, imported(reading(72.9, 60.0)).size)
        // The same weight that evening, or just outside the window, is another weigh-in too.
        assertEquals(1, imported(reading(72.3, 13 * 60.0)).size)
        assertEquals(1, imported(reading(72.3, ScaleEcho.window.toMinutes() + 1.0)).size)
        // The next day.
        assertEquals(1, imported(reading(72.3, 24 * 60.0)).size)
        // A weigh-in typed in by hand is not something another app's reading is a copy of.
        assertEquals(1, imported(reading(72.3, 60.0), current = listOf(WeightEntry(date = day, weightKg = 72.35))).size)
        // Without a scale weigh-in nothing is looked at, and nothing is held back.
        val many = listOf(reading(72.3, 1.0), reading(72.35, 2.0))
        assertEquals(many, withoutScaleEchoes(emptyList(), many, emptySet(), emptyList()))
    }

    @Test
    fun theLooserMatchNeverAppliesToFudAIsOwnRecordsOrToReadingsAlreadyHeld() {
        val logged = fromScale(72.35)
        // Restoring Fud AI's own history after a reinstall goes by entry id; a nearby scale
        // weigh-in must not swallow a different entry of ours.
        val own = reading(72.3, 60.0)
        assertEquals(listOf(own), withoutScaleEchoes(listOf(logged), listOf(own), setOf(own.id), emptyList()))
        // The scale weigh-in's own record, read back from Health Connect, is itself.
        val readBack = WeightEntry(id = logged.id, date = logged.date, weightKg = logged.weightKg)
        assertEquals(listOf(readBack), withoutScaleEchoes(listOf(logged), listOf(readBack), setOf(logged.id), emptyList()))
        // A reading imported before the scale was used keeps taking its corrections.
        val held = reading(72.3, 5.0)
        val corrected = held.copy(weightKg = 72.4)
        assertEquals(listOf(corrected), withoutScaleEchoes(listOf(logged, held), listOf(corrected), emptySet(), emptyList()))
    }

    @Test
    fun aDeletedScaleWeighInDoesNotComeBackAsItsCopy() {
        // Undone, or deleted from the history: the scale app's copy of it stays out too,
        // rounded the way that app rounds it.
        val deleted = listOf(DeletedScaleWeighIn(day, 72.35))
        fun imported(entry: WeightEntry) = withoutScaleEchoes(emptyList(), listOf(entry), emptySet(), deleted)
        assertTrue(imported(reading(72.35, 60.0)).isEmpty())
        assertTrue(imported(reading(72.3, 1.5)).isEmpty())
        assertTrue(imported(reading(72.4, -5.0)).isEmpty())
        assertEquals("hours later is another weigh-in", 1, imported(reading(72.3, 6 * 60.0)).size)
        assertEquals(1, imported(reading(72.9, 1.5)).size)
        // And the whole import leaves it out.
        val mirror = reading(72.3, 1.5)
        val kept = reading(71.8, 24 * 60.0)
        assertEquals(
            listOf(kept),
            mergeExternalWeights(emptyList(), withoutScaleEchoes(emptyList(), listOf(mirror, kept), emptySet(), deleted), emptySet())
        )
    }

    @Test
    fun aScaleWeighInReadBackFromHealthConnectStaysMarkedAsOne() {
        val logged = fromScale(72.35)
        // Health Connect does not say where a reading came from.
        val readBack = WeightEntry(id = logged.id, date = logged.date.plusSeconds(1), weightKg = 72.35)
        val merged = mergeExternalWeights(listOf(logged), listOf(readBack), emptySet())
        assertEquals(listOf(readBack.copy(source = WeightEntry.BLUETOOTH_SCALE_SOURCE)), merged)
        assertNull("unchanged, it is left exactly as it is", mergeExternalWeights(listOf(logged), listOf(readBack.copy(date = logged.date)), emptySet()))
    }

    @Test
    fun theScaleAppsBodyFatForAScaleWeighInStaysOutEvenAfterItIsDeleted() {
        val mine = BodyFatEntry(date = day, bodyFatFraction = 0.171, source = WeightEntry.BLUETOOTH_SCALE_SOURCE)
        val theirs = BodyFatEntry(date = day.plusSeconds(90), bodyFatFraction = 0.148)
        val nextDay = BodyFatEntry(date = day.plusSeconds(86_400), bodyFatFraction = 0.149)
        // The two formulas never agree, so it is the time that says it is the same weigh-in.
        assertEquals(listOf(nextDay), withoutScaleBodyFatEchoes(listOf(mine), listOf(theirs, nextDay), emptySet()))
        // Deleted or undone, its copy still does not come in its place.
        assertEquals(listOf(nextDay), withoutScaleBodyFatEchoes(emptyList(), listOf(theirs, nextDay), emptySet(), listOf(day)))
        assertEquals(listOf(theirs, nextDay), withoutScaleBodyFatEchoes(emptyList(), listOf(theirs, nextDay), emptySet()))
        // Fud AI's own records, and readings already held, are never matched this way.
        assertEquals(listOf(theirs), withoutScaleBodyFatEchoes(listOf(mine), listOf(theirs), setOf(theirs.id)))
        assertEquals(listOf(theirs), withoutScaleBodyFatEchoes(listOf(mine, theirs), listOf(theirs), emptySet()))
    }
}
