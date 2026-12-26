package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Volume
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.export.DiaryExporter
import com.apoorvdarshan.calorietracker.export.DiaryFormat
import com.apoorvdarshan.calorietracker.export.DiaryImportMode
import com.apoorvdarshan.calorietracker.export.DiaryImportPreview
import com.apoorvdarshan.calorietracker.export.DiaryImporter
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.services.health.ExternalWater
import com.apoorvdarshan.calorietracker.services.health.toExternalWater
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class WaterHealthImportTest {
    private val now = Instant.parse("2026-12-20T18:00:00Z")
    private val from = Instant.parse("2026-12-10T00:00:00Z")
    private val noon = Instant.parse("2026-12-15T12:00:00Z")
    private val own = WaterEntry(date = noon, milliliters = 200)

    private fun record(id: String, ml: Int = 250, time: Instant = noon, app: String? = "Bottle") =
        ExternalWater(id, time, ml, "com.example.bottle", app)
    private fun drink(id: String, ml: Int = 250, time: Instant = noon, app: String = "Bottle") =
        WaterEntry(healthWaterId(id), time, ml, app)
    private fun sync(diary: List<WaterEntry>, records: List<ExternalWater>, removed: Set<UUID> = emptySet()) =
        mirroredHealthWater(diary, records, removed, from, now)

    // -- What a sync does to the diary

    @Test fun addsMissingDrinksOnceAndThenChangesNothing() {
        val once = sync(listOf(own), listOf(record("a"), record("b", 300)))
        assertEquals(listOf(own, drink("a"), drink("b", 300)), once)
        assertEquals(once, sync(once, listOf(record("b", 300), record("a"))))
    }

    @Test fun updatesChangedDrinksAndDropsThoseWhoseRecordIsGone() {
        val diary = listOf(drink("a"), own, drink("b"))
        val later = noon.plusSeconds(60)
        assertEquals(listOf(drink("a", 400, later), own), sync(diary, listOf(record("a", 400, later))))
        assertEquals(listOf(own), sync(diary, emptyList()))
    }

    @Test fun leavesDrinksOutsideTheWindowAlone() {
        val older = drink("older", time = from.minusMillis(1))
        val edge = drink("edge", time = from)
        val future = drink("future", time = now)
        assertEquals(listOf(older, future), sync(listOf(older, edge, future), emptyList()))
        // Records from before the switch was turned on don't count either.
        assertEquals(listOf(edge), sync(emptyList(), listOf(record("older", time = older.date), record("edge", time = from))))
        // An old drink whose record moved into the window is updated, never doubled.
        assertEquals(listOf(drink("older")), sync(listOf(older), listOf(record("older"))))
    }

    @Test fun drinksTheUserRemovedStayOut() {
        assertEquals(listOf(own), sync(listOf(own), listOf(record("a")), removed = setOf(healthWaterId("a"))))
    }

    @Test fun drinksFromADiaryFileHaveNoRecordHereAndStay() {
        val fromFile = WaterEntry(date = noon, milliliters = 300, source = "Bottle")
        assertEquals(listOf(fromFile, drink("a")), sync(listOf(fromFile), listOf(record("a"))))
    }

    @Test fun keepsTheAppsNameAfterItIsUninstalled() {
        assertEquals("Bottle", sync(listOf(drink("a")), listOf(record("a", app = null))).single().source)
        assertEquals("com.example.bottle", sync(emptyList(), listOf(record("a", app = null))).single().source)
    }

    // -- Which records count

    private fun hydration(origin: String, ml: Double = 250.4, id: String = "a") = HydrationRecord(
        startTime = noon.plusNanos(1_500_000), startZoneOffset = null, endTime = noon.plusSeconds(60), endZoneOffset = null,
        volume = Volume.milliliters(ml),
        // Only the platform fills an id and origin in; see HealthExerciseSessionsTest.
        metadata = Metadata::class.java.getConstructor(
            Int::class.javaPrimitiveType, String::class.java, DataOrigin::class.java, Instant::class.java,
            String::class.java, Long::class.javaPrimitiveType, Device::class.java
        ).newInstance(Metadata.RECORDING_METHOD_MANUAL_ENTRY, id, DataOrigin(origin), noon, null, 0L, null)
    )

    @Test fun readsOtherAppsRecordsButNeverFudAisOwn() {
        fun read(record: HydrationRecord) = record.toExternalWater("com.apoorvdarshan.calorietracker.debug") { "Bottle" }
        assertEquals(record("a", 250, noon.plusMillis(1)), read(hydration("com.example.bottle")))
        assertNull(read(hydration("com.apoorvdarshan.calorietracker")))
        assertNull(read(hydration("com.apoorvdarshan.calorietracker.debug")))
        assertNull(read(hydration("com.example.bottle", ml = 0.4)))
        assertNull(read(hydration("com.example.bottle", id = "")))
    }

    // -- Nothing goes back to Health Connect

    private val syncKey = booleanPreferencesKey("healthHydrationSyncEnabled")
    private val pendingKey = stringSetPreferencesKey("healthHydrationPending")
    private val removedKey = stringSetPreferencesKey(CloudBackupPolicy.HEALTH_WATER_REMOVED_KEY)

    @Test fun anotherAppsDrinkIsNeverQueuedForWriting() {
        val drink = drink("a")
        fun pending(before: List<WaterEntry>, after: List<WaterEntry>): Set<String> {
            val prefs = mutablePreferencesOf(syncKey to true)
            noteWaterChange(before, after, healthConnected = true, prefs, now)
            return prefs[pendingKey].orEmpty()
        }
        assertEquals("added", setOf(own.id.toString()), pending(emptyList(), listOf(own, drink)))
        assertEquals("edited", emptySet<String>(), pending(listOf(drink), listOf(drink.copy(milliliters = 1))))
        assertEquals("removed", setOf(own.id.toString()), pending(listOf(own, drink), emptyList()))
        assertEquals("source lost", emptySet<String>(), pending(listOf(drink), listOf(drink.copy(source = null))))

        val day = noon.atZone(ZoneId.systemDefault()).toLocalDate()
        val file = DiaryImportPreview(emptyList(), day, day, listOf(drink.copy(milliliters = 300)), includesWater = true)
        for (mode in DiaryImportMode.entries) {
            val before = listOf(drink)
            assertEquals("$mode", emptySet<String>(), pending(before, DiaryImporter.applyingWater(file, before, mode)))
        }
    }

    // -- Remembering what the user removed

    @Test fun remembersRemovedDrinksForAsLongAsTheyCouldComeBack() {
        val prefs = mutablePreferencesOf()
        fun change(before: List<WaterEntry>, after: List<WaterEntry>, at: Instant = now): Set<UUID> {
            noteWaterChange(before, after, healthConnected = false, prefs, at)
            return removedHealthWaterIds(prefs[removedKey].orEmpty())
        }
        val drink = drink("a")
        assertEquals("own drinks", emptySet<UUID>(), change(listOf(own), emptyList()))
        assertEquals("removed", setOf(drink.id), change(listOf(own, drink), listOf(own)))
        assertEquals("still removed", setOf(drink.id), change(listOf(own), emptyList()))
        assertEquals("back from a diary file", emptySet<UUID>(), change(emptyList(), listOf(drink)))
        assertEquals("removed again", setOf(drink.id), change(listOf(drink), emptyList()))
        val expired = noon.plus(HEALTH_WATER_WINDOW)
        assertEquals("last moment", setOf(drink.id), change(emptyList(), emptyList(), expired))
        assertEquals("too old to return", emptySet<UUID>(), change(emptyList(), emptyList(), expired.plusMillis(1)))
        assertFalse(removedKey in prefs)
    }

    @Test fun theSwitchStaysOutOfBackups() {
        assertTrue(CloudBackupPolicy.excludedKeys.containsAll(
            listOf(CloudBackupPolicy.HEALTH_WATER_START_KEY, CloudBackupPolicy.HEALTH_WATER_REMOVED_KEY)
        ))
    }

    // -- Diary files and stored diaries

    @Test fun diaryFilesKeepTheSourceOnlyWhereThereIsOne() {
        val day = LocalDate.of(2026, 12, 15)
        val at = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        val water = listOf(own.copy(date = at), drink("a", time = at))
        fun export(entries: List<WaterEntry>, format: DiaryFormat) = requireNotNull(DiaryExporter.build(
            entries = emptyList(), start = day, end = day, format = format,
            profile = null, mealDisplay = { it.name }, waterEntries = entries
        )).second
        val json = export(water, DiaryFormat.JSON)
        assertEquals(1, Regex("\"source\"").findAll(json).count())
        assertTrue("\"source\": \"Bottle\"" in json)
        assertEquals(water, DiaryImporter.parse(json).waterEntries)
        val blank = DiaryImporter.parse(json.replace("\"Bottle\"", "\" \"")).waterEntries
        assertEquals(listOf(null, null), blank.map { it.source })
        for (format in listOf(DiaryFormat.CSV, DiaryFormat.MARKDOWN)) {
            assertEquals(export(water.map { it.copy(source = null) }, format), export(water, format))
        }
    }

    @Test fun oldDiariesDecodeAndOldAppsReadNewOnes() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val old = """{"id":"${own.id}","date":${noon.toEpochMilli()},"milliliters":200}"""
        assertEquals(own, json.decodeFromString<WaterEntry>(old))
        assertEquals(old, json.encodeToString(WaterEntry.serializer(), own))
        val new = json.encodeToString(WaterEntry.serializer(), drink("a"))
        assertEquals(OldWaterEntry(healthWaterId("a").toString(), noon.toEpochMilli(), 250), json.decodeFromString<OldWaterEntry>(new))
    }

    /** What versions before the source read from the same text. */
    @Serializable private data class OldWaterEntry(val id: String, val date: Long, val milliliters: Int)
}
