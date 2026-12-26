package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import java.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meta and Z.ai requests, and the models that always think: they get low effort and room to answer. */
class ThinkingModelRequestTest {
    private val photo = byteArrayOf(1, 2, 3)

    @Test fun metaAndZaiAreOrdinaryKeyProvidersWithTheirCheapestPhotoModelFirst() {
        assertEquals("https://api.meta.ai/v1", AIProvider.META.baseUrl)
        assertEquals("https://api.z.ai/api/paas/v4", AIProvider.Z_AI.baseUrl)
        assertEquals(listOf("muse-ember-1.1", "muse-spark-1.3", "muse-wonder-1.0"), AIProvider.META.models)
        assertEquals(listOf("glm-5.3-flash", "glm-5.4"), AIProvider.Z_AI.models)
        assertEquals("Meta", AIProvider.META.apiKeyBrandName)
        assertEquals("Z.ai", AIProvider.Z_AI.apiKeyBrandName)
        for (provider in listOf(AIProvider.META, AIProvider.Z_AI)) {
            assertEquals(AIProvider.ApiFormat.OPENAI_COMPATIBLE, provider.apiFormat)
            assertTrue(provider.requiresApiKey)
            assertEquals(provider.models, provider.textModels)
        }
    }

    @Test fun everyThinkingModelIsOfferedAndSendsLowEffortOrNone() {
        for (provider in AIProvider.entries) {
            for (model in provider.catalog.thinkingModels) {
                assertTrue("$provider $model", model in provider.models)
                assertTrue("$provider $model", provider.catalog.reasoningEffort[model] in setOf(null, "low"))
            }
        }
    }

    @Test fun textAndPhotoRequestsReachTheProviderAsItExpects() = runBlocking {
        for ((provider, limitKey) in listOf(AIProvider.META to "max_completion_tokens", AIProvider.Z_AI to "max_tokens")) {
            for (images in listOf(emptyList(), listOf(photo, photo))) {
                MockWebServer().use { server ->
                    server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop",
                        "message":{"role":"assistant","reasoning_content":"Two eggs.","content":"{\"name\":\"Eggs\"}"}}]}"""))
                    val answer = OpenAICompatibleClient.analyze(
                        OkHttpClient(), server.url("/v1").toString(), provider.defaultModel, "test-key",
                        "Two eggs", images, provider, 1024
                    )
                    assertEquals("""{"name":"Eggs"}""", answer)

                    val request = server.takeRequest()
                    assertEquals("/v1/chat/completions", request.path)
                    assertEquals("Bearer test-key", request.getHeader("Authorization"))
                    val body = JSONObject(request.body.readUtf8())
                    assertEquals(setOf("model", "messages", limitKey, "reasoning_effort"), body.keys().asSequence().toSet())
                    assertEquals(provider.defaultModel, body.getString("model"))
                    assertEquals(1024 + GeminiClient.THINKING_HEADROOM_TOKENS, body.getInt(limitKey))
                    assertEquals("low", body.getString("reasoning_effort"))
                    val content = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
                    assertEquals(images.size + 1, content.length())
                    for (i in images.indices) {
                        assertEquals(
                            "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(photo),
                            content.getJSONObject(i).getJSONObject("image_url").getString("url")
                        )
                    }
                    assertEquals("Two eggs", content.getJSONObject(images.size).getString("text"))
                }
            }
        }
    }

    @Test fun coachSendsItsToolsWithTheSameLimits() {
        val tools = JSONArray().put(JSONObject().put("type", "function"))
        for ((provider, limitKey) in listOf(AIProvider.META to "max_completion_tokens", AIProvider.Z_AI to "max_tokens")) {
            val body = coachBody(provider, provider.defaultModel, tools = tools)
            assertEquals(1, body.getJSONArray("tools").length())
            // The only choice both accept.
            assertEquals("auto", body.getString("tool_choice"))
            assertEquals(1024 + GeminiClient.THINKING_HEADROOM_TOKENS, body.getInt(limitKey))
            assertEquals("low", body.getString("reasoning_effort"))
            assertFalse(body.has("reasoning"))
        }
    }

    @Test fun providerErrorsKeepTheirKind() = runBlocking {
        val failures = listOf(
            Triple(AIProvider.META, 401, """{"error":{"message":"Invalid API key","type":"authentication_error","code":"invalid_api_key"}}""") to AiErrorKind.KEY_REJECTED,
            Triple(AIProvider.META, 402, """{"error":{"message":"Billing","type":"billing_error"}}""") to AiErrorKind.CREDITS,
            Triple(AIProvider.META, 404, """{"error":{"message":"No such model","code":"model_not_found"}}""") to AiErrorKind.MODEL,
            Triple(AIProvider.Z_AI, 401, """{"error":{"code":"1000","message":"Authentication Failed"}}""") to AiErrorKind.KEY_REJECTED
        )
        for ((failure, kind) in failures) {
            val (provider, status, body) = failure
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(status).setBody(body))
                val error = runCatching {
                    OpenAICompatibleClient.analyze(
                        OkHttpClient(), server.url("/v1").toString(), provider.defaultModel, "bad-key",
                        "Eggs", emptyList(), provider, 1024
                    )
                }.exceptionOrNull()
                assertEquals(body, kind, (error as? AiError)?.kind)
            }
        }
    }

    @Test fun claudeModelsThatAlwaysThinkGetEffortAndHeadroom() = runBlocking {
        for (model in listOf("claude-haiku-5-5", "claude-sonnet-5-6", "claude-opus-5-6", "claude-sonnet-5")) {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setBody("""{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":""},{"type":"text","text":"OK"}]}"""))
                assertEquals("OK", AnthropicClient.analyze(
                    OkHttpClient(), server.url("/v1").toString(), model, "test-key", "Eggs", listOf(photo), 1024
                ))
                val body = JSONObject(server.takeRequest().body.readUtf8())
                val thinks = model != "claude-sonnet-5"
                assertEquals(
                    setOf("model", "max_tokens", "messages") + if (thinks) setOf("output_config") else emptySet(),
                    body.keys().asSequence().toSet()
                )
                assertEquals(if (thinks) 1024 + GeminiClient.THINKING_HEADROOM_TOKENS else 1024, body.getInt("max_tokens"))
                assertEquals(if (thinks) "low" else null, body.optJSONObject("output_config")?.getString("effort"))
            }
        }
    }

    @Test fun openRouterTakesTheEffortInItsOwnFieldAndTheUsersChoiceWins() {
        val model = "meta/muse-ember-1.1"
        val auto = coachBody(AIProvider.OPENROUTER, model)
        assertFalse(auto.has("reasoning_effort"))
        assertEquals("low", auto.getJSONObject("reasoning").getString("effort"))
        assertEquals(1024 + GeminiClient.THINKING_HEADROOM_TOKENS, auto.getInt("max_tokens"))
        val high = coachBody(AIProvider.OPENROUTER, model, effort = OpenRouterReasoningEffort.HIGH)
        assertEquals("high", high.getJSONObject("reasoning").getString("effort"))
        val other = coachBody(AIProvider.OPENROUTER, "openrouter/free")
        assertFalse(other.has("reasoning"))
        assertEquals(1024, other.getInt("max_tokens"))
    }

    private fun coachBody(
        provider: AIProvider,
        model: String,
        tools: JSONArray = JSONArray(),
        effort: OpenRouterReasoningEffort = OpenRouterReasoningEffort.AUTO
    ) = ChatService.openAIToolRequestBody(
        provider, model, "${provider.baseUrl}/chat/completions", JSONArray(), tools, 1024, effort, compactRetry = false
    )
}
