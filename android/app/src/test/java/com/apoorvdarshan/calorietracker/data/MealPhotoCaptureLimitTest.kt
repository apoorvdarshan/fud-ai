package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import org.junit.Assert.assertEquals
import org.junit.Test

class MealPhotoCaptureLimitTest {
    private val gemini = ModelChoice(AIProvider.GEMINI, "gemini-3.5-flash-lite")
    private val groq = ModelChoice(AIProvider.GROQ, "qwen/qwen3.8-27b")
    private val openRouter = ModelChoice(AIProvider.OPENROUTER, "openrouter/free")

    private fun limit(primary: ModelChoice, vararg backups: ModelChoice, hasKeys: Boolean = true) = AiModelSettings(
        primary, primary, textUsesPhotoModels = true,
        mapOf(AiModelGroup.PHOTOS to backups.map { AiBackup(it.provider.name, it.model) })
    ).photoLimit({ hasKeys }, { true })

    /** Hosted AI takes 3 photos per request on the free scans and 10 with Plus or Pro (#801). */
    @Test
    fun hostedPhotoLimitFollowsThePlan() {
        assertEquals(3, HostedAiConstants.maxImages(hasPlan = false))
        assertEquals(10, HostedAiConstants.maxImages(hasPlan = true))
        assertEquals(3, HostedAiConstants.FREE_SCAN_MAX_IMAGES)
        assertEquals(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, HostedAiConstants.PLAN_MAX_IMAGES)
    }

    /** The limit of the primary, or the largest one among the usable backups if that is smaller (#712). */
    @Test
    fun ownKeyCaptureFollowsThePrimaryAndItsUsableBackups() {
        assertEquals(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT, limit(gemini))
        assertEquals(3, limit(groq))
        assertEquals(3, limit(gemini, groq))
        assertEquals(3, limit(groq, gemini))
        assertEquals("another backup takes them all", 10, limit(gemini, groq, openRouter))
        assertEquals("a backup without a key never answers", 10, limit(gemini, groq, hasKeys = false))
    }
}
