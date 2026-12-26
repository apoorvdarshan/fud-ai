package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.data.loggedFoodEntries
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.FoodSource
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.system.measureNanoTime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recent lists the whole diary, each food and amount once, and its search finds all of it (#848, #850). */
class FoodHistoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 23)
    private val now = today.atTime(20, 0).atZone(zone).toInstant()

    @Test
    fun aFoodAndAmountIsListedOnceAsItsNewestEntry() {
        val newest = food("Crème  brûlée", daysAgo = 2, grams = 150.0)
        val foods = recent(
            food("creme brulee ", daysAgo = 400, grams = 150.0),
            newest,
            food("CRÈME BRÛLÉE", daysAgo = 30, grams = 150.001),
            food("Oats", daysAgo = 1, grams = 60.0)
        )
        assertEquals(listOf("Oats", "Crème  brûlée"), foods.map { it.entry.name })
        assertSame("the diary's own entry, not a copy", newest, foods.last().entry)
    }

    @Test
    fun anotherAmountStaysItsOwnRow() {
        val foods = recent(
            food("Cola", daysAgo = 1, calories = 0, grams = 330.0),
            food("Cola", daysAgo = 2, calories = 0, grams = 500.0),
            food("Cola", daysAgo = 3, calories = 140, grams = 330.0),
            food("Cola", daysAgo = 4, calories = 0, grams = 330.0),
            // Only servings are known here, so 1 and 2 are different amounts.
            food("Cola", daysAgo = 5, calories = 0, servings = 1.0),
            food("Cola", daysAgo = 6, calories = 0, servings = 2.0),
            food("Cola", daysAgo = 7, calories = 0, servings = 1.0)
        )
        assertEquals(listOf(1L, 2L, 3L, 5L, 6L), foods.map(::daysAgo))
    }

    @Test
    fun theSameWeightInAnotherUnitIsTheSameAmount() {
        val slices = food("Bread", daysAgo = 1, grams = 60.0)
            .copy(selectedServingUnit = "slice", selectedServingQuantity = 2.0)
        assertEquals(listOf(slices), recent(food("Bread", daysAgo = 3, grams = 60.0), slices).map { it.entry })
    }

    @Test
    fun plannedFoodIsLeftOutAndDoesNotHideWhatWasEaten() {
        val foods = recent(
            food("Dal", daysAgo = -1, grams = 200.0), food("Pizza", daysAgo = -2, grams = 300.0),
            food("Dal", daysAgo = 5, grams = 200.0), food("Oats", daysAgo = 0, grams = 60.0)
        )
        assertEquals(listOf("Oats" to 0L, "Dal" to 5L), foods.map { it.entry.name to daysAgo(it) })
    }

    /** Two rows with one key crash the list, and a Health restore can leave two foods with one id. */
    @Test
    fun rowsKeepTheirOwnKeys() {
        val id = UUID.randomUUID()
        val entries = listOf(food("Tea", daysAgo = 1).copy(id = id), food("Coffee", daysAgo = 2).copy(id = id))
        val keys = recent(*entries.toTypedArray()).map { it.key }
        assertEquals(2, keys.toSet().size)
        // The same food keeps its key when the list is made again after a new entry.
        val again = recent(*(entries + food("Toast", daysAgo = 0)).toTypedArray()).map { it.key }
        assertEquals(keys, again.drop(1))
    }

    @Test
    fun searchFindsFoodFromYearsAgoIgnoringCaseAccentsAndSpaces() = runBlocking {
        val history = FoodHistory.recent(
            listOf(
                food("Jalapeño  Popper", daysAgo = 1_500), food("Popcorn", daysAgo = 3), food("İçli Köfte", daysAgo = 90)
            ), now, zone
        )
        for (search in listOf("jalapeno popper", "  JALAPEÑO ", "Ño   pop")) {
            assertEquals(search, listOf("Jalapeño  Popper"), names(history, search))
        }
        assertEquals(listOf("İçli Köfte"), names(history, "icli kofte"))
        assertEquals(listOf("Popcorn", "Jalapeño  Popper"), names(history, "pop"))
        assertEquals(emptyList<String>(), names(history, "pizza"))
        // Vowel signs are letters, not accents.
        assertTrue(FoodHistory.searchName("सेब") != FoodHistory.searchName("सब"))

        assertEquals("only older foods show their day", listOf(false, true, true), history.search("").foods.map { it.date != null })
    }

    @Test
    fun aReplacedSearchStops() = runBlocking {
        val history = FoodHistory.recent(List(1_000) { food("Food $it", daysAgo = it) }, now, zone)
        val search = async(Dispatchers.Default, CoroutineStart.LAZY) { history.search("food") }
        search.cancelAndJoin()
        assertTrue(search.isCancelled)
        assertEquals(1_000, history.search("food").foods.size)
    }

    @Test
    fun frequentStillCountsTheLastNinetyDays() = runBlocking {
        val history = FoodHistory.frequent(
            listOf(
                food("Tea", daysAgo = 1), food("Tea", daysAgo = 40), food("Tea", daysAgo = 100),
                food("Oats", daysAgo = 2), food("Pizza", daysAgo = 200), food("Dal", daysAgo = -1)
            ), now = now, zone = zone
        )
        val foods = history.search("").foods
        assertEquals(listOf("Tea" to 2, "Oats" to 1), foods.map { it.entry.name to it.count })
        assertTrue(foods.all { it.date == null })
    }

    /** Prints its times; the limits are only there to catch something going badly wrong. */
    @Test
    fun thirtyThousandEntriesStayFast() = runBlocking {
        for ((label, differentFoods) in listOf("usual diary" to 6_000, "all different" to 30_000)) {
            val entries = List(30_000) { index ->
                val number = (index * 7) % differentFoods
                food("Crème bowl ${number % (differentFoods / 4)} with rice", daysAgo = index / 15, grams = 50.0 + number)
            }
            lateinit var history: FoodHistory
            val build = measureNanoTime { history = FoodHistory.recent(entries, now, zone) } / 1_000_000
            assertTrue("list took $build ms", build < 10_000)
            for (query in listOf("", "c", "creme bowl 12", "nothing like this")) {
                var found = 0
                val time = measureNanoTime { found = history.search(query).foods.size } / 1_000
                println("FoodHistory $label: list $build ms, search '$query' $time µs, $found rows")
                assertTrue("search took $time µs", time < 3_000_000)
            }
        }
    }

    /** As the sheet does it: the logged part of the diary, then the list. */
    private fun recent(vararg entries: FoodEntry): List<FoodHistory.Food> = runBlocking {
        val logged = loggedFoodEntries(flowOf(entries.toList()), flowOf(Unit)) { FoodPlanning.endOfDay(today, zone) }
        FoodHistory.recent(logged.first(), now, zone).search("").foods
    }

    private suspend fun names(history: FoodHistory, query: String) = history.search(query).foods.map { it.entry.name }

    private fun daysAgo(food: FoodHistory.Food): Long =
        today.toEpochDay() - food.entry.timestamp.atZone(zone).toLocalDate().toEpochDay()

    private fun food(
        name: String, daysAgo: Int, calories: Int = 200, grams: Double? = null, servings: Double? = null
    ) = FoodEntry(
        name = name, calories = calories, protein = 10.0, carbs = 20.0, fat = 5.0,
        timestamp = today.minusDays(daysAgo.toLong()).atTime(12, 0).atZone(zone).toInstant(),
        source = FoodSource.MANUAL, servingSizeGrams = grams, selectedServingQuantity = servings
    )
}
