package com.apoorvdarshan.calorietracker.services.ai

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelRetryTest {
    private val meal = """{"name":"Dal","calories":320,"protein":14,"carbs":44,"fat":9,"serving_size_grams":250}"""

    @Test fun anUnreadableAnswerIsAskedForOnceMore() = runTest {
        val prompts = mutableListOf<String>()
        val food = FoodAnalysisService.askLocalModel("a bowl of dal") { prompt ->
            prompts += prompt
            FoodJsonParser.parseFood(if (prompts.size == 1) meal.take(40) else meal)
        }
        assertEquals("Dal", food.name)
        assertEquals("a bowl of dal", prompts.first())
        assertTrue(prompts.last().startsWith("a bowl of dal") && prompts.last() != prompts.first())
    }

    @Test fun aReadableAnswerOrAnotherErrorIsNotAskedForAgain() {
        var asked = 0
        runTest { FoodAnalysisService.askLocalModel("dal") { asked++; FoodJsonParser.parseFood(meal) } }
        assertEquals(1, asked)
        assertThrows(AiError.NoApiKey::class.java) {
            runTest { FoodAnalysisService.askLocalModel("dal") { asked++; throw AiError.NoApiKey } }
        }
        assertEquals(2, asked)
    }

    @Test fun aSecondUnreadableAnswerIsAnError() {
        var asked = 0
        assertThrows(AiError.InvalidResponse::class.java) {
            runTest { FoodAnalysisService.askLocalModel("dal") { asked++; FoodJsonParser.parseFood("no idea") } }
        }
        assertEquals(2, asked)
    }
}
