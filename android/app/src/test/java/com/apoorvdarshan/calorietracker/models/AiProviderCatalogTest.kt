package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the catalog the build compiled in, so a malformed or incomplete file fails here. */
class AiProviderCatalogTest {
    private val chat = AiProviderCatalog.contents.chat.filter { AiProviderCatalog.isForAndroid(it.platforms) }
    private val speech = AiProviderCatalog.contents.speech.filter { AiProviderCatalog.isForAndroid(it.platforms) }

    @Test
    fun everyProviderHasExactlyOneEntry() {
        val contents = AiProviderCatalog.contents
        (contents.chat.map { it.platforms } + contents.speech.map { it.platforms }).filterNotNull().forEach {
            assertTrue("$it", setOf("ios", "android").containsAll(it))
        }
        val chatNames = AIProvider.serializer().descriptor.let { names -> AIProvider.entries.map { names.getElementName(it.ordinal) } }
        val speechNames = SpeechProvider.serializer().descriptor.let { names -> SpeechProvider.entries.map { names.getElementName(it.ordinal) } }
        assertEquals(chatNames.sorted(), chat.map { it.id }.sorted())
        assertEquals(speechNames.sorted(), speech.map { it.id }.sorted())
    }

    @Test
    fun modelListsHaveADefaultAndNoDuplicates() {
        AIProvider.entries.forEach { provider ->
            for (models in listOf(provider.models, provider.textModels)) {
                assertEquals("$provider", provider.requiresCustomModelName, models.isEmpty())
                assertEquals("$provider", models.distinct(), models)
                assertFalse("$provider", "" in models)
            }
            assertEquals(provider.models.firstOrNull().orEmpty(), provider.defaultModel)
            assertEquals(provider.textModels.firstOrNull().orEmpty(), provider.defaultTextModel)
            val isRemote = provider.requiresApiKey && !provider.requiresCustomEndpoint
            assertTrue("$provider", !isRemote || provider.baseUrl.startsWith("https://"))
        }
        SpeechProvider.entries.forEach { provider ->
            assertTrue("$provider", !provider.requiresApiKey || provider.recordedModelChoices.isNotEmpty())
            assertEquals("$provider", provider.recordedModelChoices.distinct(), provider.recordedModelChoices)
        }
    }

    @Test
    fun retiredModelsAreGoneAndTheirReplacementsAreOffered() {
        chat.forEach { entry ->
            for ((offered, roleOnly) in listOf(
                entry.photoModels to entry.photoReplacements, entry.textModels to entry.textReplacements
            )) {
                (entry.replacements + roleOnly).forEach { (retired, replacement) ->
                    assertFalse("${entry.id}: $retired", retired in offered)
                    assertTrue("${entry.id}: $replacement", replacement in offered)
                }
            }
        }
    }

    @Test
    fun capabilitiesNameModelsTheAppOffers() {
        AiProviderCatalog.contents.chat.forEach { entry ->
            val offered = entry.photoModels + entry.textModels
            val named = entry.retiring + entry.maxPhotosByModel.keys + entry.reasoningEffort.keys + entry.toolsWithoutReasoning
            assertEquals(entry.id, emptySet<String>(), named - offered.toSet())
            assertEquals(entry.id, emptySet<String>(), entry.textOnlyModels.intersect(entry.photoModels.toSet()))
        }
    }
}
