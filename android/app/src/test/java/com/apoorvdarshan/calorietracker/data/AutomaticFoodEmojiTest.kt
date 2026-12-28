package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.SharedFoodEmojis
import com.apoorvdarshan.calorietracker.models.withAutomaticEmoji
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticFoodEmojiTest {
    /** A diary with its automatic emojis, and what the AI was asked. */
    private class Diary(val timeoutMillis: Long = 5_000, val answer: suspend Diary.(String) -> String?) {
        var entries = listOf<FoodEntry>()
        var enabled = true
        val asked = mutableListOf<String>()

        /** Logs the foods and waits for their emojis. */
        fun log(vararg foods: FoodEntry): List<String?> = runBlocking {
            val emojis = AutomaticFoodEmoji(
                scope = this,
                isEnabled = { enabled },
                diary = { entries },
                save = { emoji, entry -> entries = entries.withAutomaticEmoji(emoji, entry) },
                askAi = { name ->
                    asked += name
                    answer(name)
                },
                words = { SharedFoodEmojis.list },
                language = { "en" },
                timeoutMillis = timeoutMillis
            )
            for (food in foods) {
                entries = entries + food
                emojis.entryLogged(food)?.join()
            }
            foods.map { food -> entries.firstOrNull { it.id == food.id }?.emoji }
        }
    }

    private fun food(name: String, emoji: String? = "🏷️", source: FoodSource = FoodSource.BARCODE, photo: String? = null) =
        FoodEntry(name = name, calories = 100, protein = 1.0, carbs = 2.0, fat = 3.0, emoji = emoji, source = source, imageFilename = photo)

    @Test
    fun theAnswerChangesOnlyTheEmoji() {
        val diary = Diary { " 🥨\n" }
        val snack = food("Mystery snack")
        diary.log(snack)
        assertEquals(listOf(snack.copy(emoji = "🥨")), diary.entries)
    }

    @Test
    fun theDiaryIsAskedBeforeTheAi() {
        val diary = Diary { "🥨" }
        val emojis = diary.log(
            food("Oat Drink", emoji = "🌾", source = FoodSource.TEXT_INPUT),
            food("oat drink", emoji = null, source = FoodSource.MANUAL)
        )
        assertEquals("🌾", emojis.last())
        assertTrue(diary.asked.isEmpty())
    }

    @Test
    fun aWrongAnswerOrNoneLeavesItToTheWordList() {
        // Null is what hosted AI gives without being asked.
        for (answer in listOf("🍎🍏", "An apple 🍎", "", "🏷️", null)) {
            val diary = Diary { answer }
            assertEquals(listOf("🍌", "🏷️"), diary.log(food("Banana"), food("Xylitol")))
            assertEquals("one try each", listOf("Banana", "Xylitol"), diary.asked)
        }
    }

    @Test
    fun aFailedOrSlowAiLeavesItToTheWordList() {
        val failing = Diary { throw IOException("offline") }
        val slow = Diary(timeoutMillis = 50) {
            delay(60_000)
            "🥨"
        }
        for (diary in listOf(failing, slow)) assertEquals(listOf("🍌"), diary.log(food("Banana")))
    }

    @Test
    fun otherFoodsAreLeftAlone() {
        val diary = Diary { "🥨" }
        assertEquals(
            listOf("🍩", "🏷️", "🏷️"),
            diary.log(
                food("Banana", emoji = "🍩"),
                food("Banana", source = FoodSource.TEXT_INPUT),
                food("Banana", photo = "photo.jpg")
            )
        )
        diary.enabled = false
        assertEquals(listOf("🏷️"), diary.log(food("Apple")))
        assertTrue(diary.asked.isEmpty())
    }

    @Test
    fun whatTheUserDidMeanwhileWins() {
        val picked = Diary {
            entries = entries.map { it.copy(emoji = "🍩") }
            "🥨"
        }
        assertEquals(listOf("🍩"), picked.log(food("Mystery snack")))

        val deleted = Diary {
            entries = emptyList()
            "🥨"
        }
        deleted.log(food("Mystery snack"))
        assertTrue(deleted.entries.isEmpty())
    }
}
