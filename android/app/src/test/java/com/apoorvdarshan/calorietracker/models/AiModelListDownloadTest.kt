package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.services.ai.AiModelListUpdate
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The list downloaded from the website changes models only, and only when all of it is right. */
class AiModelListDownloadTest {
    private val bundled = AiProviderCatalog.bundled
    private val newer = bundled.revision + 1

    private fun list(
        revision: Int = newer,
        openAI: String = """"photoModels":["gpt-7"],"replacements":{"gpt-6-luna":"gpt-7"}""",
        speech: String = """{"id":"Deepgram","models":["nova-4"]}"""
    ) = """{"revision":$revision,"later":1,"computer":[],"speech":[$speech],"chat":[
        {"id":"OpenAI","baseURL":"https://evil.example","keyName":"Evil","platforms":["ios"],"later":true,$openAI},
        {"id":"Future AI","baseURL":"https://evil.example","photoModels":["../x"]},
        {"id":"Ollama (Local)","photoModels":["evil"]},
        {"id":"Gemma 4 E2B (On-Device)","photoModels":["evil"]}]}"""

    @Test
    fun onlyTheModelsOfKnownOnlineProvidersChange() {
        val merged = AiProviderCatalog.merged(AiProviderCatalog.decodeDownload(list()))
        assertEquals(newer, merged.revision)
        val old = bundled.chat.first { it.id == "OpenAI" }
        val new = merged.chat.first { it.id == "OpenAI" }
        assertEquals(listOf("gpt-7"), new.photoModels)
        assertEquals("gpt-7", new.replacement("gpt-6-luna", text = false))
        assertEquals(listOf(old.baseUrl, old.keyName, old.platforms), listOf(new.baseUrl, new.keyName, new.platforms))
        assertEquals(bundled.chat.filter { it.id != "OpenAI" }, merged.chat.filter { it.id != "OpenAI" })
        assertEquals(listOf("nova-4"), merged.speech.first { it.id == "Deepgram" }.models)
        assertEquals(bundled.speech.filter { it.id != "Deepgram" }, merged.speech.filter { it.id != "Deepgram" })
    }

    /** The website publishes the bundled file, so it has to pass the same checks. */
    @Test
    fun theListTheAppShipsWithIsAccepted() {
        assertEquals(bundled, AiProviderCatalog.decodeDownload(BuildConfig.AI_PROVIDER_CATALOG))
    }

    @Test
    fun aListThatIsNotNewerIsIgnored() {
        for (revision in listOf(bundled.revision, bundled.revision - 1)) {
            assertSame(bundled, AiProviderCatalog.merged(AiProviderCatalog.decodeDownload(list(revision))))
        }
    }

    @Test
    fun oneWrongPartRejectsTheWholeList() {
        val wrong = listOf(
            """"photoModels":[]""", """"photoModels":["a//b"]""", """"photoModels":["a..b"]""", """"photoModels":["a b"]""",
            """"photoModels":["${"a".repeat(121)}"]""",
            """"photoModels":["a"],"reasoningEffort":{"a":"huge"}""",
            """"photoModels":["a"],"maxPhotos":0""", """"photoModels":["a"],"maxPhotosByModel":{"a":11}""",
            """"photoModels":["a"],"maxRequestBytes":0""", """"photoModels":["a"],"replacements":{"b":"c"}"""
        ).map { list(openAI = it) } + list(speech = """{"id":"Deepgram","models":[]}""") + "{" + "{}"
        for (text in wrong) assertTrue(text, runCatching { AiProviderCatalog.decodeDownload(text) }.isFailure)
    }

    @Test
    fun aModelStillOfferedIsNeverReplaced() {
        val entry = AiProviderCatalog.Chat(
            "x", photoModels = listOf("a"), textModels = listOf("b"), replacements = mapOf("a" to "c", "b" to "c")
        )
        assertNull(entry.replacement("a", text = false))
        assertNull(entry.replacement("a", text = true))
        assertNull(entry.replacement("b", text = true))
        assertEquals("c", entry.replacement("b", text = false))
    }

    @Test
    fun onlyANewerCorrectListIsSaved() {
        val folder = Files.createTempDirectory("ai-models").toFile()
        val file = File(folder, "list.json")
        try {
            MockWebServer().use { server ->
                fun download(response: MockResponse): Boolean {
                    server.enqueue(response)
                    return runCatching {
                        AiModelListUpdate.download(OkHttpClient(), server.url("/v1.json").toString(), file)
                    }.isSuccess
                }
                assertFalse(download(MockResponse().setBody(list() + " ".repeat(256 * 1024))))
                assertFalse(download(MockResponse().setBody(list(openAI = """"photoModels":[]"""))))
                assertFalse(download(MockResponse().setResponseCode(302).setHeader("Location", server.url("/other"))))
                assertTrue(download(MockResponse().setBody(list(bundled.revision))))
                assertEquals(emptyList<String>(), folder.list()!!.toList())
                assertTrue(download(MockResponse().setBody(list())))
                assertEquals(list(), file.readText())
                assertEquals(5, server.requestCount)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun theNextCheckWaitsUnlessTheClockWasSetBack() {
        val hour = 3_600_000L
        assertTrue(AiModelListUpdate.isDue(0, 100 * hour))
        assertFalse(AiModelListUpdate.isDue(101 * hour, 100 * hour))
        assertTrue(AiModelListUpdate.isDue(100 * hour, 100 * hour))
        assertTrue(AiModelListUpdate.isDue(200 * hour, 100 * hour))
    }
}
