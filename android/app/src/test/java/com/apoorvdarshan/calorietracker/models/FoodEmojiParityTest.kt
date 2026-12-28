package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The examples in shared/food-emoji, which iOS's FoodEmojiParityTests follow too. */
class FoodEmojiParityTest {
    private val examples = SharedExample.load("food-emoji")
    private val list = SharedFoodEmojis.list

    @Test
    fun wordListFindsTheSharedEmojis() {
        for (example in examples.rows("words")) {
            val name = example["name"].string
            assertEquals(name, example["emoji"].orNull?.string, list.emoji(name, example["language"].string))
        }
    }

    @Test
    fun listedEmojisAreSingleAndDifferent() {
        assertTrue(list.emojis.size >= 100)
        assertEquals(list.emojis.size, list.emojis.toSet().size)
        for (emoji in list.emojis) assertEquals(emoji, FoodEmoji.single(emoji))
    }

    @Test
    fun readsEmojisOutOfText() {
        for (example in examples.rows("single")) {
            assertEquals(example.toString(), example["emoji"].orNull?.string, FoodEmoji.single(example["text"].string))
        }
        for (example in examples.rows("last")) {
            assertEquals(example.toString(), example["emoji"].orNull?.string, FoodEmoji.last(example["text"].string))
        }
    }

    @Test
    fun knowsWhichFoodsHaveNoEmojiOfTheirOwn() {
        for (example in examples.rows("fallback")) {
            assertEquals(example["isFallback"].bool, FoodEmoji.isFallback(example["emoji"].orNull?.string))
        }
    }

    @Test
    fun namesInThePromptAreOneShortLine() {
        for (example in examples.rows("promptName")) {
            assertEquals(example["prompt"].string, FoodEmoji.promptName(example["name"].string))
        }
    }

    @Test
    fun reusesTheNewestEmojiOfTheSameName() {
        val used = examples["used"]
        val diary = used.rows("diary").map {
            Triple(it["name"].string, it["emoji"].orNull?.string, it["at"].dateTime.toInstant(ZoneOffset.UTC))
        }
        for (example in used.rows("examples")) {
            assertEquals(example["emoji"].orNull?.string, FoodEmoji.used(example["name"].string, diary))
        }
    }
}

/** The word list from iOS's resources, where the app reads it too. */
internal object SharedFoodEmojis {
    val list: FoodEmojiList by lazy {
        FoodEmojiList.parse(RepoFiles.find("../../ios/calorietracker/Resources/SharedAI/${FoodEmojiList.ASSET_NAME}").readText())
    }
}
