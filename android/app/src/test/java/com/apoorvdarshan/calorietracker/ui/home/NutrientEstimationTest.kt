package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.services.ai.MissingNutrients
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NutrientEstimationTest {
    private val food = MissingNutrients("Oat bar", 35.0, 170, 2.0, 20.0, 9.5, MealMicronutrientSnapshot())
    private val answer = mapOf(FoodNutrient.IRON to 1.5)

    @Test
    fun aSecondTapWhileItRunsAsksNothingAndTheAnswerComesOnce() = runTest {
        val reply = CompletableDeferred<Map<FoodNutrient, Double>>()
        var requests = 0
        val answers = mutableListOf<Map<FoodNutrient, Double>>()
        val estimation = NutrientEstimation(this, { requests++; reply.await() }) { "failed" }
        repeat(2) { estimation.start(food) { answers += it } }
        runCurrent()
        assertTrue(estimation.isRunning)
        reply.complete(answer)
        runCurrent()
        assertEquals(1, requests)
        assertEquals(listOf(answer), answers)
        assertFalse(estimation.isRunning)
        assertNull(estimation.error)
    }

    @Test
    fun anAnswerAfterClosingOrChangingTheFoodIsDropped() = runTest {
        val reply = CompletableDeferred<Map<FoodNutrient, Double>>()
        val answers = mutableListOf<Map<FoodNutrient, Double>>()
        val estimation = NutrientEstimation(this, { reply.await() }) { "failed" }
        estimation.start(food) { answers += it }
        runCurrent()
        estimation.cancel()
        reply.complete(answer)
        runCurrent()
        assertTrue(answers.isEmpty())
        assertFalse(estimation.isRunning)
        assertNull(estimation.error)
    }

    @Test
    fun aFailureIsExplainedAndTheNextTryClearsIt() = runTest {
        var fails = true
        val answers = mutableListOf<Map<FoodNutrient, Double>>()
        val estimation = NutrientEstimation(this, { if (fails) throw IOException("offline") else answer }) { "Try again: ${it.message}" }
        estimation.start(food) { answers += it }
        runCurrent()
        assertEquals("Try again: offline", estimation.error)
        assertTrue(answers.isEmpty())
        fails = false
        estimation.start(food) { answers += it }
        assertNull(estimation.error)
        runCurrent()
        assertEquals(listOf(answer), answers)
    }

    @Test
    fun supplementsStartOpenOnlyWhenTheFoodHasSome() {
        assertFalse(MealMicronutrientSnapshot().hasSupplements)
        assertFalse(MealMicronutrientSnapshot().with(FoodNutrient.CREATINE, 0.0).hasSupplements)
        assertTrue(MealMicronutrientSnapshot().with(FoodNutrient.HMB, 1.5).hasSupplements)
        assertFalse(MealMicronutrientSnapshot().with(FoodNutrient.COPPER, 1.5).hasSupplements)
    }
}
