package com.apoorvdarshan.calorietracker.models

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.backup.CloudBackupArchive
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.backup.CloudBackupValue
import com.apoorvdarshan.calorietracker.data.RepeatingFoodCodec
import com.apoorvdarshan.calorietracker.data.RepeatingFoodDiary
import com.apoorvdarshan.calorietracker.data.RepeatingFoodRepository
import com.apoorvdarshan.calorietracker.data.RepeatingFoodStore
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import com.apoorvdarshan.calorietracker.ui.home.RepeatingFoodText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Collections
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class RepeatingFoodsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val utc = ZoneId.of("UTC")
    private val newYork = ZoneId.of("America/New_York")
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() = scopes.forEach { it.cancel() }

    // 2026-12-15 is a Tuesday.
    private fun at(day: String, time: String, zone: ZoneId = utc): Instant =
        LocalDateTime.parse("${day}T$time").atZone(zone).toInstant()

    private val vitamin = FoodEntry(
        name = "Multivitamin", calories = 5, protein = 0.0, carbs = 1.0, fat = 0.0,
        timestamp = at("2026-12-15", "08:00"),
        imageFilename = "photo.jpg",
        additionalImageFilenames = listOf("photo2.jpg"),
        emoji = "💊", source = FoodSource.MANUAL, mealType = MealType.BREAKFAST,
        vitaminD = 25.0, vitaminC = 90.0, selectedServingUnit = "serving", selectedServingQuantity = 1.0,
        customNote = "with water",
        ingredients = listOf(MealIngredient("Tablet", 1.0, 5, 0.0, 1.0, 0.0, imageFilename = "ingredient.jpg"))
    )

    private val everyDay = DayOfWeek.entries.toSet()
    private val eight = 8 * 60

    private fun create(
        now: Instant,
        days: Set<DayOfWeek> = everyDay,
        minute: Int = eight,
        zone: ZoneId = utc,
        id: String = "vitamin"
    ) = RepeatingFoodRules.create(vitamin, days, minute, MealType.BREAKFAST, now, zone, id)

    private fun loggedDays(entries: List<FoodEntry>, zone: ZoneId = utc) =
        entries.map { it.timestamp.atZone(zone).toLocalDate().toString() }

    // -- Creation --------------------------------------------------------------------

    @Test
    fun createdBeforeTodaysTimeLogsTodayOnceTheTimeComes() {
        val food = create(at("2026-12-15", "07:00"))
        assertEquals("2026-12-14", food.lastLoggedDay)

        val early = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "07:59"), utc)
        assertTrue(early.entries.isEmpty())
        assertEquals(listOf(food), early.foods)

        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "08:00"), utc)
        assertEquals(listOf("2026-12-15"), loggedDays(due.entries))
        assertEquals(at("2026-12-15", "08:00"), due.entries.single().timestamp)
        assertEquals("2026-12-15", due.foods.single().lastLoggedDay)
    }

    @Test
    fun createdAfterTodaysTimeDoesNotLogASecondCopyToday() {
        val food = create(at("2026-12-15", "09:30"))
        assertEquals("2026-12-15", food.lastLoggedDay)
        assertTrue(RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "23:00"), utc).entries.isEmpty())

        val tomorrow = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-16", "08:05"), utc)
        assertEquals(listOf("2026-12-16"), loggedDays(tomorrow.entries))
    }

    @Test
    fun createdExactlyAtTheTimeCountsAsPassed() {
        assertEquals("2026-12-15", create(at("2026-12-15", "08:00")).lastLoggedDay)
    }

    @Test
    fun theEntryCopiesTheFoodWithItsPhotosAndIsMarked() {
        val food = create(at("2026-12-15", "07:00"))
        val entry = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "09:00"), utc).entries.single()
        assertEquals("Multivitamin", entry.name)
        assertEquals(5, entry.calories)
        assertEquals(25.0, entry.vitaminD!!, 0.0)
        assertEquals(90.0, entry.vitaminC!!, 0.0)
        assertEquals("💊", entry.emoji)
        assertEquals("with water", entry.customNote)
        assertEquals("serving", entry.selectedServingUnit)
        assertEquals(MealType.BREAKFAST, entry.mealType)
        assertEquals("Tablet", entry.ingredients.single().name)
        assertTrue(vitamin.allImageFilenames.isNotEmpty())
        assertEquals(vitamin.allImageFilenames, food.food.allImageFilenames)
        assertEquals(vitamin.allImageFilenames, entry.allImageFilenames)
        assertEquals("vitamin", entry.repeatingFoodId)
        assertEquals(RepeatingFoodRules.entryId("vitamin", LocalDate.parse("2026-12-15")), entry.id)
        assertEquals(null, vitamin.repeatingFoodId)
    }

    @Test
    fun theMealChosenInTheEditorIsUsed() {
        val food = RepeatingFoodRules.create(vitamin, everyDay, eight, MealType.SNACK, at("2026-12-15", "07:00"), utc, "v")
        val entry = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "09:00"), utc).entries.single()
        assertEquals(MealType.SNACK, entry.mealType)
    }

    @Test
    fun entryIdsAreStablePerFoodAndDay() {
        val day = LocalDate.parse("2026-12-15")
        assertEquals(RepeatingFoodRules.entryId("a", day), RepeatingFoodRules.entryId("a", day))
        assertFalse(RepeatingFoodRules.entryId("a", day) == RepeatingFoodRules.entryId("b", day))
        assertFalse(RepeatingFoodRules.entryId("a", day) == RepeatingFoodRules.entryId("a", day.plusDays(1)))
    }

    // -- Schedule ----------------------------------------------------------------------

    @Test
    fun onlyTheChosenWeekdaysAreLogged() {
        val days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        // Created Sunday Dec 13 after 8:00; checked Sunday Dec 20 evening.
        val food = create(at("2026-12-13", "10:00"), days)
        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-20", "21:00"), utc)
        assertEquals(listOf("2026-12-14", "2026-12-16", "2026-12-18"), loggedDays(due.entries))
        assertEquals("2026-12-18", due.foods.single().lastLoggedDay)
    }

    @Test
    fun aSkippedDayIsNotLoggedAndTheOthersAre() {
        val food = create(at("2026-12-15", "09:00"))
        val skipped = RepeatingFoodRules.skippingNext(food, at("2026-12-15", "09:00"), utc)
        assertEquals(LocalDate.parse("2026-12-16"), RepeatingFoodRules.pendingSkip(skipped, at("2026-12-15", "09:00"), utc))

        val due = RepeatingFoodRules.logDue(listOf(skipped), emptySet(), at("2026-12-17", "09:00"), utc)
        assertEquals(listOf("2026-12-17"), loggedDays(due.entries))
        // The skip is used up once the schedule has passed it.
        assertTrue(due.foods.single().skippedDays.isEmpty())
    }

    @Test
    fun skipNextOnlyWaitsForOneDayAndUndoBringsItBack() {
        val now = at("2026-12-15", "07:00")
        val food = create(now)
        val skipped = RepeatingFoodRules.skippingNext(food, now, utc)
        // Today's 8:00 has not passed, so today is next.
        assertEquals(listOf("2026-12-15"), skipped.skippedDays)
        assertEquals(skipped, RepeatingFoodRules.skippingNext(skipped, now, utc))
        val undone = RepeatingFoodRules.undoingSkip(skipped, now, utc)
        assertTrue(undone.skippedDays.isEmpty())
        assertEquals(listOf("2026-12-15"), loggedDays(RepeatingFoodRules.logDue(listOf(undone), emptySet(), at("2026-12-15", "08:30"), utc).entries))
    }

    @Test
    fun skipNextFollowsTheChosenWeekdays() {
        val food = create(at("2026-12-15", "09:00"), setOf(DayOfWeek.FRIDAY))
        assertEquals(LocalDate.parse("2026-12-18"), RepeatingFoodRules.nextDay(food, at("2026-12-15", "09:00"), utc))
        assertEquals(listOf("2026-12-18"), RepeatingFoodRules.skippingNext(food, at("2026-12-15", "09:00"), utc).skippedDays)
    }

    @Test
    fun pausedDaysAreNotFilledInAfterResuming() {
        val food = create(at("2026-12-10", "07:00"))
        val paused = RepeatingFoodRules.paused(
            RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-10", "09:00"), utc).foods.single()
        )
        assertTrue(RepeatingFoodRules.logDue(listOf(paused), emptySet(), at("2026-12-14", "09:00"), utc).entries.isEmpty())

        // Resumed at 07:00 on the 15th: nothing between the 11th and the 14th, today at 8:00.
        val resumed = RepeatingFoodRules.resumed(paused, at("2026-12-15", "07:00"), utc)
        assertFalse(resumed.paused)
        assertEquals("2026-12-14", resumed.lastLoggedDay)
        val due = RepeatingFoodRules.logDue(listOf(resumed), emptySet(), at("2026-12-15", "08:00"), utc)
        assertEquals(listOf("2026-12-15"), loggedDays(due.entries))
    }

    @Test
    fun resumingAfterTodaysTimeStartsTomorrow() {
        val paused = RepeatingFoodRules.paused(create(at("2026-12-01", "07:00")))
        val resumed = RepeatingFoodRules.resumed(paused, at("2026-12-15", "12:00"), utc)
        assertEquals("2026-12-15", resumed.lastLoggedDay)
        assertTrue(RepeatingFoodRules.logDue(listOf(resumed), emptySet(), at("2026-12-15", "23:00"), utc).entries.isEmpty())
    }

    @Test
    fun editingTheScheduleStartsOverWithoutFillingIn() {
        val food = create(at("2026-12-01", "07:00"))
        val edited = RepeatingFoodRules.rescheduled(food, setOf(DayOfWeek.TUESDAY), 6 * 60, MealType.SNACK, at("2026-12-15", "07:00"), utc)
        assertEquals("2026-12-15", edited.lastLoggedDay)
        assertEquals(listOf(2), edited.weekdays)
        assertEquals(MealType.SNACK, edited.mealType)
        assertTrue(RepeatingFoodRules.logDue(listOf(edited), emptySet(), at("2026-12-15", "07:30"), utc).entries.isEmpty())
    }

    @Test
    fun movingTheTimeLaterDoesNotBringBackADeletedEntry() {
        val logged = RepeatingFoodRules.logDue(listOf(create(at("2026-12-15", "07:00"))), emptySet(), at("2026-12-15", "08:30"), utc).foods.single()
        // Today's entry was deleted, then the time moved to 18:00 before 18:00.
        val moved = RepeatingFoodRules.rescheduled(logged, everyDay, 18 * 60, MealType.BREAKFAST, at("2026-12-15", "10:00"), utc)
        assertEquals("2026-12-15", moved.lastLoggedDay)
        assertTrue(RepeatingFoodRules.logDue(listOf(moved), emptySet(), at("2026-12-15", "19:00"), utc).entries.isEmpty())
        // Resuming never moves back over a logged day either.
        val resumed = RepeatingFoodRules.resumed(RepeatingFoodRules.paused(moved), at("2026-12-15", "11:00"), utc)
        assertEquals("2026-12-15", resumed.lastLoggedDay)
        assertEquals(listOf("2026-12-16"), loggedDays(RepeatingFoodRules.logDue(listOf(moved), emptySet(), at("2026-12-16", "18:00"), utc).entries))
    }

    @Test
    fun changingOnlyTheMealKeepsADayThatIsAlreadyDue() {
        val food = create(at("2026-12-15", "07:00"))
        // The list stayed open past 8:00 without a catch-up, then only the meal changed.
        val edited = RepeatingFoodRules.rescheduled(food, everyDay, eight, MealType.SNACK, at("2026-12-15", "08:05"), utc)
        assertEquals("2026-12-14", edited.lastLoggedDay)
        val due = RepeatingFoodRules.logDue(listOf(edited), emptySet(), at("2026-12-15", "08:05"), utc)
        assertEquals(listOf("2026-12-15"), loggedDays(due.entries))
        assertEquals(MealType.SNACK, due.entries.single().mealType)
    }

    @Test
    fun skipNextLeavesADayAlreadyDueForTheCatchUp() {
        // Today's 8:00 has passed but is not logged yet, as during a fast.
        val food = create(at("2026-12-15", "07:00"))
        val now = at("2026-12-15", "09:00")
        assertEquals(LocalDate.parse("2026-12-16"), RepeatingFoodRules.nextDay(food, now, utc))
        val skipped = RepeatingFoodRules.skippingNext(food, now, utc)
        assertEquals(listOf("2026-12-16"), skipped.skippedDays)
        assertEquals(listOf("2026-12-15"), loggedDays(RepeatingFoodRules.logDue(listOf(skipped), emptySet(), now, utc).entries))
    }

    @Test
    fun daysOlderThanThirtyDaysAreNeverFilledIn() {
        val food = create(at("2026-10-01", "07:00")).copy(lastLoggedDay = "2026-10-01")
        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "09:00"), utc)
        val days = loggedDays(due.entries)
        assertEquals(31, days.size)
        assertEquals("2026-11-15", days.first())
        assertEquals("2026-12-15", days.last())
        assertEquals("2026-12-15", due.foods.single().lastLoggedDay)
    }

    @Test
    fun runningTwiceAddsNothingTheSecondTime() {
        val food = create(at("2026-12-10", "07:00"))
        val now = at("2026-12-15", "09:00")
        val first = RepeatingFoodRules.logDue(listOf(food), emptySet(), now, utc)
        assertEquals(6, first.entries.size)
        val second = RepeatingFoodRules.logDue(first.foods, first.entries.map { it.id }.toSet(), now, utc)
        assertTrue(second.entries.isEmpty())
        assertEquals(first.foods, second.foods)
    }

    @Test
    fun aDayAlreadyInTheDiaryIsNotLoggedAgainEvenIfTheLastLoggedDayWasNotSaved() {
        val food = create(at("2026-12-15", "07:00"))
        val now = at("2026-12-15", "09:00")
        val first = RepeatingFoodRules.logDue(listOf(food), emptySet(), now, utc)
        // Same stale food, but the diary already holds the entry.
        val again = RepeatingFoodRules.logDue(listOf(food), first.entries.map { it.id }.toSet(), now, utc)
        assertTrue(again.entries.isEmpty())
        assertEquals("2026-12-15", again.foods.single().lastLoggedDay)
    }

    @Test
    fun deletingALoggedEntryDoesNotBringItBack() {
        val food = create(at("2026-12-15", "07:00"))
        val first = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "09:00"), utc)
        // The user deleted today's entry: the diary no longer has its id.
        val later = RepeatingFoodRules.logDue(first.foods, emptySet(), at("2026-12-15", "22:00"), utc)
        assertTrue(later.entries.isEmpty())
    }

    @Test
    fun twoFoodsLogIndependently() {
        val a = create(at("2026-12-15", "07:00"), id = "a")
        val b = create(at("2026-12-15", "07:00"), minute = 20 * 60, id = "b")
        val due = RepeatingFoodRules.logDue(listOf(a, b), emptySet(), at("2026-12-15", "09:00"), utc)
        assertEquals(listOf("a"), due.entries.map { it.repeatingFoodId })
    }

    // -- Around midnight and daylight saving ---------------------------------------------

    @Test
    fun midnightAndOneMinuteToMidnight() {
        val midnight = create(at("2026-12-14", "23:00"), minute = 0)
        assertEquals("2026-12-14", midnight.lastLoggedDay)
        assertEquals(
            listOf("2026-12-15"),
            loggedDays(RepeatingFoodRules.logDue(listOf(midnight), emptySet(), at("2026-12-15", "00:00"), utc).entries)
        )

        val late = create(at("2026-12-15", "23:58"), minute = 23 * 60 + 59)
        assertEquals("2026-12-14", late.lastLoggedDay)
        assertTrue(RepeatingFoodRules.logDue(listOf(late), emptySet(), at("2026-12-15", "23:58"), utc).entries.isEmpty())
        val due = RepeatingFoodRules.logDue(listOf(late), emptySet(), at("2026-12-15", "23:59"), utc)
        assertEquals(listOf("2026-12-15"), loggedDays(due.entries))
        // Just after midnight the next day is not due yet.
        assertTrue(RepeatingFoodRules.logDue(due.foods, due.entries.map { it.id }.toSet(), at("2026-12-16", "00:01"), utc).entries.isEmpty())
    }

    @Test
    fun daysFollowTheLocalCalendarNotUtc() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 23:30 UTC on Dec 14 is 08:30 on Dec 15 in Tokyo.
        val food = create(at("2026-12-15", "07:00", tokyo), zone = tokyo)
        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), Instant.parse("2026-12-14T23:30:00Z"), tokyo)
        assertEquals(listOf("2026-12-15"), loggedDays(due.entries, tokyo))
    }

    @Test
    fun aTimeTheClockSkipsLogsOnceLaterThatDay() {
        // New York springs forward at 02:00 on March 8, 2026: 02:30 does not exist.
        val food = create(at("2026-03-07", "03:00", newYork), minute = 2 * 60 + 30, zone = newYork)
        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-03-09", "12:00", newYork), newYork)
        assertEquals(listOf("2026-03-08", "2026-03-09"), loggedDays(due.entries, newYork))
        assertEquals(LocalDateTime.parse("2026-03-08T03:30"), due.entries.first().timestamp.atZone(newYork).toLocalDateTime())
        // Before 03:30 on the change day the entry is not due yet.
        val early = RepeatingFoodRules.logDue(listOf(food), emptySet(), Instant.parse("2026-03-08T07:20:00Z"), newYork)
        assertTrue(early.entries.isEmpty())
    }

    @Test
    fun aTimeTheClockRepeatsLogsOnce() {
        // New York falls back at 02:00 on November 1, 2026: 01:30 happens twice.
        val food = create(at("2026-10-31", "12:00", newYork), minute = 90, zone = newYork)
        val first = RepeatingFoodRules.logDue(listOf(food), emptySet(), Instant.parse("2026-11-01T05:31:00Z"), newYork)
        assertEquals(listOf("2026-11-01"), loggedDays(first.entries, newYork))
        // The second 01:30 an hour later adds nothing.
        val second = RepeatingFoodRules.logDue(first.foods, first.entries.map { it.id }.toSet(), Instant.parse("2026-11-01T06:31:00Z"), newYork)
        assertTrue(second.entries.isEmpty())
    }

    // -- Invalid input ---------------------------------------------------------------

    @Test
    fun invalidStoredValuesFallBackSafely() {
        val food = create(at("2026-12-15", "09:00")).copy(weekdays = listOf(0, 9), minuteOfDay = 5000, lastLoggedDay = "not a day", skippedDays = listOf("bad"))
        assertTrue(food.isEveryDay)
        assertEquals(23, food.timeOfDay.hour)
        // An unreadable last-logged day starts over and fills in nothing from the past.
        val due = RepeatingFoodRules.logDue(listOf(food), emptySet(), at("2026-12-15", "09:00"), utc)
        assertTrue(due.entries.isEmpty())
        assertEquals("2026-12-14", due.foods.single().lastLoggedDay)
        assertTrue(due.foods.single().skippedDays.isEmpty())
        assertEquals(listOf(1, 3), RepeatingFoodRules.weekdays(listOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY, DayOfWeek.MONDAY)))
        assertEquals(RepeatingFoodRules.EVERY_DAY, RepeatingFoodRules.weekdays(emptyList()))
        assertEquals(0, RepeatingFoodRules.create(vitamin, everyDay, -10, MealType.BREAKFAST, at("2026-12-15", "09:00"), utc).minuteOfDay)
    }

    // -- Storage -----------------------------------------------------------------------

    private fun newDataStore(scope: CoroutineScope, name: String = "prefs") =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "$name.preferences_pb") })

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    @Test
    fun storeSavesAndLoadsAndStartsEmptyWhenNothingIsSaved() = runBlocking {
        val dataStore = newDataStore(newScope())
        val store = RepeatingFoodStore(dataStore, warn = {})
        assertEquals(emptyList<RepeatingFood>(), store.snapshot())
        assertEquals(emptyList<RepeatingFood>(), store.foods.first())
        assertNull(dataStore.data.first()[stringPreferencesKey(RepeatingFoodStore.KEY_NAME)])

        val food = RepeatingFoodRules.skippingNext(create(at("2026-12-15", "09:00")), at("2026-12-15", "09:00"), utc)
        store.update { it + food }
        assertEquals(listOf(food), store.snapshot())
        assertEquals(listOf(food), RepeatingFoodStore(dataStore, warn = {}).foods.first())
    }

    @Test
    fun aRowWithAnUnknownFieldOrOldEntryStillLoads() {
        val food = create(at("2026-12-15", "09:00"))
        val encoded = RepeatingFoodCodec.encode(listOf(food))
        // A newer build's extra field, and an entry saved without the marker field.
        val withExtra = encoded.replaceFirst("{", "{\"futureField\":true,")
            .replace(",\"repeatingFoodId\":null", "")
        val decoded = RepeatingFoodCodec.decode(withExtra).itemsOrEmpty
        assertEquals(listOf(food), decoded)

        // A food log saved by the current release, without repeatingFoodId, still decodes.
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val oldEntry = """{"id":"6f1c2b9e-1111-4222-8333-944445555666","name":"Toast","calories":80,"protein":3.0,"carbs":15.0,"fat":1.0,"timestamp":1765785600000,"source":"manual"}"""
        assertNull(json.decodeFromString(FoodEntry.serializer(), oldEntry).repeatingFoodId)
        // And one carrying the marker decodes in a build that ignores unknown keys.
        val marked = json.encodeToString(FoodEntry.serializer(), vitamin.copy(repeatingFoodId = "x"))
        assertEquals("x", json.decodeFromString(ListSerializer(FoodEntry.serializer()), "[$marked]").single().repeatingFoodId)
    }

    @Test
    fun oneUnreadableRowLosesOnlyThatRow() {
        val food = create(at("2026-12-15", "09:00"))
        val raw = "[" + RepeatingFoodCodec.encode(listOf(food)).removeSurrounding("[", "]") + ",{\"id\":\"broken\"}]"
        assertEquals(listOf(food), RepeatingFoodCodec.decode(raw).itemsOrEmpty)
        assertTrue(RepeatingFoodCodec.decode("garbage").itemsOrEmpty.isEmpty())
    }

    @Test
    fun theStoreIsPartOfADriveBackupAndComesBackFromIt() {
        assertFalse(RepeatingFoodStore.KEY_NAME in CloudBackupPolicy.excludedKeys)
        val food = create(at("2026-12-15", "09:00"))
        val values = mapOf(RepeatingFoodStore.KEY_NAME to CloudBackupValue.string(RepeatingFoodCodec.encode(listOf(food))))
        val archive = File(folder.root, "backup.zip")
        CloudBackupArchive.pack(archive, values, emptyList(), "2026-12-15T09:00:00Z", "test")
        val restored = CloudBackupArchive.readDocument(archive).payload.values.getValue(RepeatingFoodStore.KEY_NAME)
        assertEquals(listOf(food), RepeatingFoodCodec.decode(restored.s).itemsOrEmpty)
    }

    // -- Repository ----------------------------------------------------------------------

    /** The diary in memory, appended inside the same DataStore transaction as the repeating foods. */
    private class FakeDiary(private val dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) : RepeatingFoodDiary {
        val entries: MutableList<FoodEntry> = Collections.synchronizedList(mutableListOf())
        @Volatile var refuse = false
        override suspend fun addScheduledEntries(
            plan: (androidx.datastore.preferences.core.MutablePreferences, List<FoodEntry>) -> List<FoodEntry>
        ): List<FoodEntry> {
            if (refuse) return emptyList()
            var added = emptyList<FoodEntry>()
            dataStore.edit { prefs ->
                added = plan(prefs, entries.toList())
                entries += added
            }
            return added
        }
    }

    @Test
    fun repositoryLogsOnceEvenWhenCalledFromSeveralPlacesAtOnce() = runBlocking {
        val scope = newScope()
        val dataStore = newDataStore(scope)
        val diary = FakeDiary(dataStore)
        var clock = at("2026-12-15", "07:00")
        val repository = RepeatingFoodRepository(RepeatingFoodStore(dataStore, warn = {}), diary, scope = scope, now = { clock }, zone = { utc })

        val food = repository.repeat(vitamin, everyDay, eight, MealType.BREAKFAST)
        assertTrue(diary.entries.isEmpty())
        // Saving the same schedule again does not add a twin.
        assertEquals(food, repository.repeat(vitamin, everyDay, eight, MealType.BREAKFAST))
        assertEquals(1, repository.foods.first().size)

        clock = at("2026-12-17", "09:00")
        (1..8).map { async(Dispatchers.IO) { repository.logDue() } }.awaitAll()
        assertEquals(listOf("2026-12-15", "2026-12-16", "2026-12-17"), loggedDays(diary.entries).sorted())
        assertTrue(repository.logDue().isEmpty())
        assertEquals("2026-12-17", repository.foods.first().single().lastLoggedDay)
    }

    @Test
    fun repeatingACorrectedFoodOnTheSameScheduleUpdatesTheOneThatExists() = runBlocking {
        val scope = newScope()
        val dataStore = newDataStore(scope)
        val diary = FakeDiary(dataStore)
        var clock = at("2026-12-15", "09:00")
        val repository = RepeatingFoodRepository(RepeatingFoodStore(dataStore, warn = {}), diary, scope = scope, now = { clock }, zone = { utc })
        val food = repository.repeat(vitamin, everyDay, eight, MealType.BREAKFAST)
        repository.skipNext(food.id)
        val skipped = repository.foods.first().single()

        // The same name and calories, with the vitamin D figure and the note corrected.
        val corrected = vitamin.copy(vitaminD = 50.0, customNote = "after breakfast", timestamp = at("2026-12-15", "08:30"))
        val updated = repository.repeat(corrected, everyDay, eight, MealType.BREAKFAST)
        assertEquals(listOf(updated), repository.foods.first())
        assertEquals(50.0, updated.food.vitaminD)
        assertEquals("after breakfast", updated.food.customNote)
        // It is still the same repeating food: its id, its skipped day and the days it has logged.
        assertEquals(skipped.copy(food = updated.food), updated)

        clock = at("2026-12-17", "09:00")
        repository.logDue()
        assertEquals(listOf("2026-12-17"), loggedDays(diary.entries))
        assertEquals(50.0, diary.entries.single().vitaminD)
        assertEquals(food.id, diary.entries.single().repeatingFoodId)

        // Another food on that schedule, or the same food on another one, is a repeating food of its own.
        repository.repeat(vitamin.copy(calories = 10), everyDay, eight, MealType.BREAKFAST)
        repository.repeat(corrected, everyDay, eight + 60, MealType.BREAKFAST)
        assertEquals(3, repository.foods.first().size)
    }

    @Test
    fun repositorySavesNothingWhileFoodIsRefusedAndLogsWhenTheFastEnds() = runBlocking {
        val scope = newScope()
        val dataStore = newDataStore(scope)
        val diary = FakeDiary(dataStore)
        // A shared flow hands the repository every change in order. A state flow keeps only the
        // latest value, so a quick on-off could reach the repository as no change at all.
        val fasting = MutableSharedFlow<Boolean>(replay = 1, extraBufferCapacity = 4).apply { check(tryEmit(false)) }
        val clock = at("2026-12-15", "09:00")
        val store = RepeatingFoodStore(dataStore, warn = {})
        val repository = RepeatingFoodRepository(store, diary, fastActive = fasting, scope = scope, now = { clock }, zone = { utc })
        store.update { listOf(create(at("2026-12-15", "07:00"))) }
        // The repository watches from its own scope; start the fast only once it is watching.
        withTimeout(5_000) { fasting.subscriptionCount.first { it > 0 } }

        fasting.emit(true)
        diary.refuse = true
        assertTrue(repository.logDue().isEmpty())
        assertEquals("2026-12-14", store.snapshot().single().lastLoggedDay)

        diary.refuse = false
        fasting.emit(false)
        // The fast ending triggers a run in the repository's scope.
        repeat(100) { if (diary.entries.isEmpty()) kotlinx.coroutines.delay(20) }
        assertEquals(listOf("2026-12-15"), loggedDays(diary.entries))
    }

    @Test
    fun skipNextDuringAFastSkipsTheDayAheadAndLogsTheOneHeldBack() = runBlocking {
        val scope = newScope()
        val dataStore = newDataStore(scope)
        val diary = FakeDiary(dataStore)
        var clock = at("2026-12-15", "07:00")
        val repository = RepeatingFoodRepository(RepeatingFoodStore(dataStore, warn = {}), diary, scope = scope, now = { clock }, zone = { utc })
        val food = repository.repeat(vitamin, everyDay, eight, MealType.BREAKFAST)

        // A fast holds back today's 8:00; Skip next leaves out tomorrow, not today.
        clock = at("2026-12-15", "09:00")
        diary.refuse = true
        repository.skipNext(food.id)
        diary.refuse = false
        repository.logDue()
        assertEquals(listOf("2026-12-15"), loggedDays(diary.entries))

        clock = at("2026-12-17", "09:00")
        repository.logDue()
        assertEquals(listOf("2026-12-15", "2026-12-17"), loggedDays(diary.entries))
    }

    @Test
    fun repositoryPauseResumeSkipAndStop() = runBlocking {
        val scope = newScope()
        val dataStore = newDataStore(scope)
        val diary = FakeDiary(dataStore)
        var clock = at("2026-12-15", "09:00")
        val repository = RepeatingFoodRepository(RepeatingFoodStore(dataStore, warn = {}), diary, scope = scope, now = { clock }, zone = { utc })
        val food = repository.repeat(vitamin, everyDay, eight, MealType.BREAKFAST)

        repository.setPaused(food.id, true)
        clock = at("2026-12-18", "09:00")
        assertTrue(repository.logDue().isEmpty())
        repository.setPaused(food.id, false)
        // Resumed after 8:00: nothing for the paused days, nothing again today.
        assertTrue(diary.entries.isEmpty())

        repository.skipNext(food.id)
        clock = at("2026-12-20", "09:00")
        repository.logDue()
        assertEquals(listOf("2026-12-20"), loggedDays(diary.entries))

        repository.stop(food.id)
        assertTrue(repository.foods.first().isEmpty())
        assertEquals(1, diary.entries.size)
    }

    // -- Words -------------------------------------------------------------------------

    @Test
    fun scheduleWording() {
        val pattern = "h:mm a"
        val time = RepeatingFoodText.time(eight, pattern, Locale.US)
        assertEquals("8:00 AM", time)
        assertEquals("Every day at 8:00 AM", "%1\$s at %2\$s".format(RepeatingFoodText.days(everyDay, "Every day", ", ", Locale.US, true), time))
        val mwf = setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        assertEquals("Mon, Wed, Fri at 8:00 AM", "%1\$s at %2\$s".format(RepeatingFoodText.days(mwf, "Every day", ", ", Locale.US, true), time))
        assertEquals("Sun, Sat", RepeatingFoodText.days(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), "Every day", ", ", Locale.US, false))
        assertEquals("Sat, Sun", RepeatingFoodText.days(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), "Every day", ", ", Locale.US, true))
        assertEquals("20:30", RepeatingFoodText.time(20 * 60 + 30, "H:mm", Locale.US))
    }

    @Test
    fun everyLanguageHasEveryStringWithTheSamePlaceholders() {
        val res = RepoFiles.find("src/main/res")
        fun strings(folder: String): Map<String, String> {
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File(res, "$folder/repeating_foods.xml")).documentElement
            val result = LinkedHashMap<String, String>()
            val children = root.childNodes
            for (index in 0 until children.length) {
                val element = children.item(index) as? Element ?: continue
                result[element.getAttribute("name")] = element.textContent
            }
            return result
        }
        fun placeholders(text: String) = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.sorted().toList()
        val english = strings("values")
        assertEquals(20, english.size)
        val folders = res.listFiles { f -> f.isDirectory && Regex("values-[a-z]{2,3}(-r[A-Z]{2})?").matches(f.name) }!!.map { it.name }
        assertEquals(19, folders.size)
        for (folder in folders) {
            val translated = strings(folder)
            assertEquals("$folder keys", english.keys, translated.keys)
            for ((key, text) in english) {
                val value = translated.getValue(key)
                assertTrue("$folder $key is empty", value.isNotEmpty())
                assertEquals("$folder $key placeholders", placeholders(text), placeholders(value))
                if (key != "repeating_day_separator" && key != "repeating_schedule_format" && key != "repeating_caption" && key != "repeating_title") {
                    assertFalse("$folder $key is untranslated", value == text)
                }
            }
            val raw = File(res, "$folder/repeating_foods.xml").readText()
            for (match in Regex("<string name=\"(\\w+)\">([^<]*)</string>").findAll(raw)) {
                if (match.groupValues[1] == "repeating_day_separator") continue
                assertFalse("$folder: ${match.groupValues[2]}", Regex("(?<!\\\\)['\"]").containsMatchIn(match.groupValues[2]))
            }
        }
    }
}