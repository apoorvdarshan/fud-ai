package com.apoorvdarshan.calorietracker.models

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeAiOptionsTest {
    /** A model that left the catalog, or that can't read photos, must not be offered. */
    @Test
    fun everyFreeOptionIsInTheCatalogAndReadsPhotos() {
        val path = "ios/calorietracker/Resources/SharedAI/free_ai_options.json"
        var dir = File("").absoluteFile
        while (!File(dir, path).exists()) dir = dir.parentFile ?: error("$path not found")
        val options = FreeAiOptions.decode(File(dir, path).readText())
        assertEquals(listOf(AIProvider.GEMINI, AIProvider.GROQ, AIProvider.OPENROUTER), options.map { it.provider })
        for (option in options) {
            assertTrue("$option", option.provider in AIProvider.visionProviders)
            assertTrue("$option", option.model in option.provider.models)
            assertTrue("$option", option.keyUrl.startsWith("https://"))
        }
    }
}
