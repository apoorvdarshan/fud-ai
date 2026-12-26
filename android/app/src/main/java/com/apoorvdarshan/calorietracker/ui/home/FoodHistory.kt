package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.data.frequentFoods
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * What the saved meals sheet lists, ready to search. A diary can hold tens of thousands of entries,
 * so this is made off the main thread, once when the sheet opens and again only when the diary
 * changes. Typing then just goes through the names prepared here. The foods are those of the shared
 * diary snapshot, not copies.
 */
internal class FoodHistory private constructor(private val foods: List<Food>) {
    class Food(
        /** Different for every food in the list, and the same when the list is made again. */
        val key: String,
        val entry: FoodEntry,
        val searchName: String,
        /** How often a frequent food was logged. */
        val count: Int? = null,
        /** The day a recent food was last logged, once that is a while ago. */
        val date: String? = null
    )

    class Results(val query: String, val foods: List<Food>)

    /** The foods with [query] in their name, in the order of the list. Stops when a newer search cancels it. */
    suspend fun search(query: String): Results = withContext(Dispatchers.Default) {
        val text = searchName(query)
        if (text.isEmpty()) return@withContext Results(text, foods)
        Results(text, foods.filterIndexed { index, food ->
            if (index % 256 == 0) ensureActive()
            food.searchName.contains(text)
        })
    }

    companion object {
        /** Only a food from further back than this shows its day. */
        private const val DAYS_WITHOUT_DATE = 30L

        private val accents = Regex("[\\u0300-\\u036f]+")
        private val spaces = Regex("\\s+")

        /**
         * Every food in [logged], newest first. A food and amount logged many times is listed once,
         * as its newest entry. The unit is no part of the amount: two slices that weigh 60 g are as
         * much as 60 g.
         */
        fun recent(
            logged: List<FoodEntry>,
            now: Instant = Instant.now(),
            zone: ZoneId = ZoneId.systemDefault(),
            dateFormat: DateTimeFormatter = mediumDateFormatter()
        ): FoodHistory {
            val datedBefore = now.minus(DAYS_WITHOUT_DATE, ChronoUnit.DAYS)
            // The same foods and days come back, so each name and date is prepared once.
            val searchNames = HashMap<String, String>()
            val dates = HashMap<LocalDate, String>()
            val seen = HashSet<String>()
            val foods = ArrayList<Food>()
            for (entry in logged.sortedByDescending { it.timestamp }) {
                val name = searchNames.getOrPut(entry.name) { searchName(entry.name) }
                // Grams, or servings when the weight isn't known, to two decimals.
                val amount = (entry.reviewServingReference * 100).roundToLong()
                val key = "$name|${entry.calories}|${entry.hasKnownServingSize}|$amount"
                if (!seen.add(key)) continue
                val date = if (entry.timestamp.isBefore(datedBefore)) {
                    val day = entry.timestamp.atZone(zone).toLocalDate()
                    dates.getOrPut(day) { dateFormat.format(day) }
                } else null
                foods += Food(key, entry, name, date = date)
            }
            return FoodHistory(foods)
        }

        /** The foods eaten most often in the last [days]. */
        fun frequent(
            logged: List<FoodEntry>,
            days: Int = 90,
            now: Instant = Instant.now(),
            zone: ZoneId = ZoneId.systemDefault()
        ) = FoodHistory(frequentFoods(logged, days, now, zone).map {
            Food(it.id, it.template, searchName(it.name), count = it.count)
        })

        fun favorites(favorites: List<FoodEntry>) = FoodHistory(favorites.map {
            Food(it.id.toString(), it, searchName(it.name))
        })

        /** A name without case, accents and extra spaces. */
        fun searchName(name: String): String =
            Normalizer.normalize(name.lowercase(), Normalizer.Form.NFKD)
                .replace(accents, "")
                .replace(spaces, " ")
                .trim()
    }
}
