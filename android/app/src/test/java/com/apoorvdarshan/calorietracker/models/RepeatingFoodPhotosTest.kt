package com.apoorvdarshan.calorietracker.models

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.data.RepeatingFoodDiary
import com.apoorvdarshan.calorietracker.data.RepeatingFoodRepository
import com.apoorvdarshan.calorietracker.data.RepeatingFoodStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset

/** A repeating food and every entry it logs share the same photo files (#873). */
class RepeatingFoodPhotosTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() = scope.cancel()

    private val json = Json { ignoreUnknownKeys = true }
    private val foodsKey = stringPreferencesKey("foodEntries")
    private val favoritesKey = stringPreferencesKey("favoriteFoodEntries")
    private val repeatingKey = stringPreferencesKey(RepeatingFoodStore.KEY_NAME)
    private val everyDay = DayOfWeek.entries.toSet()
    private val photos = setOf("photo.jpg", "photo2.jpg", "ingredient.jpg")

    private val breakfast = FoodEntry(
        name = "Oats", calories = 300, protein = 10.0, carbs = 50.0, fat = 6.0,
        timestamp = Instant.parse("2026-12-14T08:00:00Z"),
        imageFilename = "photo.jpg", additionalImageFilenames = listOf("photo2.jpg"),
        source = FoodSource.MANUAL, mealType = MealType.BREAKFAST,
        ingredients = listOf(MealIngredient("Oats", 80.0, 300, 10.0, 50.0, 6.0, imageFilename = "ingredient.jpg"))
    )

    /** The diary, the favorites and the repeating foods in one saved file, as in the app, beside the photo files. */
    private inner class App {
        val data: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope, produceFile = { File(folder.root, "prefs.preferences_pb") }
        )
        val files = photos.toMutableSet()
        var clock: Instant = Instant.parse("2026-12-14T09:00:00Z")
        val repeating = RepeatingFoodRepository(
            store = RepeatingFoodStore(data, warn = {}),
            diary = object : RepeatingFoodDiary {
                override suspend fun addScheduledEntries(
                    plan: (MutablePreferences, List<FoodEntry>) -> List<FoodEntry>
                ): List<FoodEntry> {
                    var added = emptyList<FoodEntry>()
                    data.edit { prefs ->
                        val entries = decode(prefs[foodsKey])
                        added = plan(prefs, entries)
                        prefs[foodsKey] = encode(entries + added)
                    }
                    return added
                }
            },
            scope = scope,
            now = { clock },
            zone = { ZoneOffset.UTC },
            releasePhotos = { released -> references()?.let { used -> files.removeAll(released.toSet() - used) } }
        )

        suspend fun references() = PreferencesStore.foodImageReferences(data.data.first(), json)
        suspend fun entries() = decode(data.data.first()[foodsKey])

        /** A change to the diary followed by the cleanup the app runs after it. */
        suspend fun changeDiary(change: (List<FoodEntry>) -> List<FoodEntry>) {
            data.edit { it[foodsKey] = encode(change(decode(it[foodsKey]))) }
            cleanUp()
        }

        suspend fun cleanUp() {
            references()?.let { files.retainAll(it) }
        }
    }

    private fun decode(raw: String?) =
        raw?.let { json.decodeFromString(ListSerializer(FoodEntry.serializer()), it) }.orEmpty()

    private fun encode(entries: List<FoodEntry>) =
        json.encodeToString(ListSerializer(FoodEntry.serializer()), entries)

    /** Breakfast on the 14th, repeated every day at 8:00 and logged on the 15th and 16th. */
    private suspend fun repeatedBreakfast(app: App): RepeatingFood {
        app.changeDiary { listOf(breakfast) }
        val food = app.repeating.repeat(breakfast, everyDay, 8 * 60, MealType.BREAKFAST)
        app.clock = Instant.parse("2026-12-16T09:00:00Z")
        assertEquals(2, app.repeating.logDue().size)
        return food
    }

    @Test
    fun everyDayUsesTheSameFiles() = runBlocking {
        val app = App()
        repeatedBreakfast(app)
        assertEquals(3, app.entries().size)
        app.entries().forEach { entry ->
            assertEquals("photo.jpg", entry.imageFilename)
            assertEquals(listOf("photo2.jpg"), entry.additionalImageFilenames)
            assertEquals("ingredient.jpg", entry.ingredients.single().imageFilename)
        }
        assertEquals(photos, app.references())
    }

    @Test
    fun deletingEntriesKeepsThePhotosUntilNothingUsesThem() = runBlocking {
        val app = App()
        val food = repeatedBreakfast(app)
        app.changeDiary { entries -> entries.filterNot { it.id == breakfast.id } }
        assertEquals(photos, app.files)
        app.changeDiary { emptyList() }
        assertEquals(photos, app.files)

        // The next day still gets them, and keeps them when the food stops repeating.
        app.clock = Instant.parse("2026-12-17T09:00:00Z")
        assertEquals(photos, app.repeating.logDue().single().allImageFilenames.toSet())
        app.repeating.stop(food.id)
        assertEquals(photos, app.files)
        app.changeDiary { emptyList() }
        assertTrue(app.files.isEmpty())
    }

    @Test
    fun stoppingDeletesPhotosNothingElseUses() = runBlocking {
        val app = App()
        val food = repeatedBreakfast(app)
        app.changeDiary { emptyList() }
        app.repeating.stop(food.id)
        assertTrue(app.files.isEmpty())
    }

    @Test
    fun aFavoriteKeepsThePhotosAfterStopping() = runBlocking {
        val app = App()
        val food = repeatedBreakfast(app)
        app.data.edit { it[favoritesKey] = encode(listOf(breakfast)) }
        app.changeDiary { emptyList() }
        app.repeating.stop(food.id)
        assertEquals(photos, app.files)
    }

    @Test
    fun changingOneDaysPhotosLeavesTheOthers() = runBlocking {
        val app = App()
        repeatedBreakfast(app)
        val changed = app.entries().last().id
        app.files += "new.jpg"
        app.changeDiary { entries ->
            entries.map { entry ->
                when (entry.id) {
                    changed -> entry.withoutImages(photos).copy(imageFilename = "new.jpg")
                    breakfast.id -> entry.withoutImages(photos)
                    else -> entry
                }
            }
        }
        assertEquals(photos + "new.jpg", app.files)
        app.clock = Instant.parse("2026-12-17T09:00:00Z")
        assertEquals(photos, app.repeating.logDue().single().allImageFilenames.toSet())
    }

    @Test
    fun repeatingAgainWithAnotherPhotoReplacesTheOldOneForLaterDays() = runBlocking {
        val app = App()
        val food = repeatedBreakfast(app)
        app.changeDiary { emptyList() }
        app.files += "new.jpg"
        val again = breakfast.withoutImages(photos).copy(imageFilename = "new.jpg")
        assertEquals(food.id, app.repeating.repeat(again, everyDay, 8 * 60, MealType.BREAKFAST).id)
        assertEquals(setOf("new.jpg"), app.files)
        app.clock = Instant.parse("2026-12-17T09:00:00Z")
        assertEquals(listOf("new.jpg"), app.repeating.logDue().single().allImageFilenames)
    }

    @Test
    fun unreadableRepeatingFoodsKeepEveryPhoto() = runBlocking {
        val app = App()
        repeatedBreakfast(app)
        val stored = app.data.data.first()[repeatingKey]!!
        for (damaged in listOf("garbage", stored.dropLast(1) + ",{\"id\":\"broken\"}]")) {
            app.data.edit { it[repeatingKey] = damaged }
            assertNull(app.references())
            app.changeDiary { emptyList() }
            assertEquals(photos, app.files)
        }
    }

    @Test
    fun aFoodSavedWithoutPhotosStillLogs() = runBlocking {
        val app = App()
        app.repeating.repeat(breakfast.withoutImages(photos), everyDay, 8 * 60, MealType.BREAKFAST)
        app.clock = Instant.parse("2026-12-15T09:00:00Z")
        assertTrue(app.repeating.logDue().single().allImageFilenames.isEmpty())
    }
}
