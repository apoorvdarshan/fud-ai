package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import com.apoorvdarshan.calorietracker.services.ai.BodyReadRecorder
import com.apoorvdarshan.calorietracker.services.ai.callerDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.OkHttpClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class HostedAiClientTest {
    private val server = MockWebServer()
    private val userId = "\$RCAnonymousID:0123456789abcdef0123456789abcdef"
    private lateinit var quota: HostedQuotaStore
    private lateinit var client: HostedAiClient

    private class MemoryPersistence : QuotaSnapshotPersistence {
        var value: String? = null
        override fun load(): String? = value
        override fun save(value: String) { this.value = value }
    }

    @Before
    fun setUp() {
        server.start()
        quota = HostedQuotaStore(MemoryPersistence(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
            client.fetchQuota(it)
        }
        client = HostedAiClient(
            userId = { userId },
            quota = quota,
            client = OkHttpClient(),
            baseUrl = server.url("/api/hosted-ai/v1").toString().trimEnd('/'),
            retryDelayMillis = 0
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun quotaHeaders(response: MockResponse, used: Int = 1, credits: Int = 50) = response
        .addHeader("X-Fud-Quota-Plan", "plus")
        .addHeader("X-Fud-Quota-Day", "2026-10-08")
        .addHeader("X-Fud-Quota-Daily-Used", used.toString())
        .addHeader("X-Fud-Quota-Daily-Limit", "30")
        .addHeader("X-Fud-Quota-Credits", credits.toString())

    @Test
    fun generateSendsTheRevenueCatIdAndAppliesQuotaHeaders() = runBlocking {
        server.enqueue(quotaHeaders(MockResponse().setResponseCode(200).setBody("""{"text":"{\"name\":\"Toast\"}"}""")))
        val text = client.generate("Analyze", listOf(byteArrayOf(1, 2, 3)), "User context: vegan", jsonResponse = true)
        assertEquals("""{"name":"Toast"}""", text)
        val request = server.takeRequest()
        assertEquals("/api/hosted-ai/v1/generate", request.path)
        assertEquals(userId, request.getHeader("X-Fud-User-Id"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("Analyze", body["prompt"]!!.jsonPrimitive.content)
        assertEquals("AQID", body["images"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("User context: vegan", body["systemInstruction"]!!.jsonPrimitive.content)
        assertEquals("application/json", body["responseMimeType"]!!.jsonPrimitive.content)
        assertEquals(1, quota.snapshot.value?.dailyUsed)
    }

    @Test
    fun quotaExceededMapsToThePaywallKindAndAppliesTheBodyQuota() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(402)
                .setBody("""{"error":"quota_exceeded","quota":{"plan":"plus","day":"2026-10-08","dailyUsed":30,"dailyLimit":30,"creditBank":0}}""")
        )
        val error = expectHosted { client.generate("hi", emptyList(), null, jsonResponse = false) }
        assertEquals(AiErrorKind.HOSTED_QUOTA_EXCEEDED, error.kind)
        assertTrue(error.kind.isHostedPaywallTrigger)
        assertEquals(30, quota.snapshot.value?.dailyUsed)
    }

    @Test
    fun aFreeScanCountsDownFromTheResponseHeaders() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"text":"ok"}""")
                .addHeader("X-Fud-Quota-Plan", "none")
                .addHeader("X-Fud-Quota-Day", "free-scans")
                .addHeader("X-Fud-Quota-Daily-Used", "1")
                .addHeader("X-Fud-Quota-Daily-Limit", "3")
                .addHeader("X-Fud-Quota-Credits", "0")
        )
        assertEquals(3, quota.freeActionsRemaining)
        assertEquals("ok", client.generate("hi", emptyList(), null, jsonResponse = false))
        assertEquals(2, quota.freeActionsRemaining)
    }

    @Test
    fun usedUpFreeScansReachTheStoreFromTheErrorBody() = runBlocking {
        // The Worker sends no quota headers with this answer, only the body.
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"error":"subscription_required","quota":{"plan":"none","day":"free-scans","dailyUsed":3,"dailyLimit":3,"creditBank":0}}""")
        )
        val error = expectHosted { client.generate("hi", emptyList(), null, jsonResponse = false) }
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
        assertTrue(error.kind.isHostedPaywallTrigger)
        assertEquals(0, quota.freeActionsRemaining)
        // From here on the gate stops the next request before it is sent.
        val access = HostedAiAccess(client, { HostedEntitlement(loaded = true) }) { quota.freeActionsRemaining }
        try {
            access.requireEntitlement()
            fail("expected the gate to stop the request")
        } catch (stopped: AiError.Hosted) {
            assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, stopped.kind)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun transcriptionWithoutAPlanKeepsTheFreeScansThatAreLeft() = runBlocking {
        // Transcription stays with the plans; the body still says how many free scans remain.
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"error":"subscription_required","quota":{"plan":"none","day":"free-scans","dailyUsed":1,"dailyLimit":3,"creditBank":0}}""")
        )
        val audio = java.io.File.createTempFile("clip", ".wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            val error = expectHosted { client.transcribe(audio, "audio/wav", "en") }
            assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
            assertEquals(2, quota.freeActionsRemaining)
        } finally {
            audio.delete()
        }
    }

    @Test
    fun coachWithoutAPlanIsRefusedAndLeavesTheFreeScansAlone() = runBlocking {
        // Coach needs a plan even while free scans are left; the refusal says how many.
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"error":"subscription_required","quota":{"plan":"none","day":"free-scans","dailyUsed":1,"dailyLimit":3,"creditBank":0}}""")
        )
        val error = expectHosted { client.gemini("""{"contents":"x"}""") }
        assertEquals("/api/hosted-ai/v1/gemini", server.takeRequest().path)
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
        assertEquals(2, quota.freeActionsRemaining)
        // The plans are shown, and a scan is still let through afterwards.
        val router = HostedUiRouter()
        assertTrue(router.handle(error))
        assertEquals(HostedPrompt.Paywall, router.prompt.value)
        HostedAiAccess(client, { HostedEntitlement(loaded = true) }) { quota.freeActionsRemaining }.requireEntitlement()
    }

    @Test
    fun anAutomaticRunWithoutAPlanNeverReachesTheWorker() = runBlocking {
        val access = HostedAiAccess(client, { HostedEntitlement(loaded = true) }) { quota.freeActionsRemaining }
        // What the AI services do for every hosted request: the gate, then the Worker.
        suspend fun calculateGoals(automatic: Boolean): String {
            access.requireEntitlement(automatic)
            return access.client.generate("goals", emptyList(), null, jsonResponse = true)
        }

        // The weekly Adaptive Goals run: stopped here, with all three scans still left.
        val stopped = expectHosted { calculateGoals(automatic = true) }
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, stopped.kind)
        assertEquals(0, server.requestCount)
        assertEquals(3, quota.freeActionsRemaining)

        // Recalculate, tapped by the user, goes out and uses one.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"text":"{}"}""")
                .addHeader("X-Fud-Quota-Plan", "none")
                .addHeader("X-Fud-Quota-Day", "free-scans")
                .addHeader("X-Fud-Quota-Daily-Used", "1")
                .addHeader("X-Fud-Quota-Daily-Limit", "3")
                .addHeader("X-Fud-Quota-Credits", "0")
        )
        assertEquals("{}", calculateGoals(automatic = false))
        assertEquals(1, server.requestCount)
        assertEquals(2, quota.freeActionsRemaining)
    }

    @Test
    fun anAutomaticRunStartedBeforeRevenueCatHasAnsweredGoesToTheWorker() = runBlocking {
        // The first moments after launch: a subscriber's plan is not known on the phone yet.
        var entitlement = HostedEntitlement(loaded = false)
        val access = HostedAiAccess(client, { entitlement }) { quota.freeActionsRemaining }
        suspend fun weeklyRun(): String {
            access.requireEntitlement(automatic = true)
            return access.client.generate("goals", emptyList(), null, jsonResponse = true)
        }

        // The Worker knows it, runs the request and counts it against the plan.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"text":"{}"}""")
                .addHeader("X-Fud-Quota-Plan", "plus")
                .addHeader("X-Fud-Quota-Day", "2026-12-07")
                .addHeader("X-Fud-Quota-Daily-Used", "1")
                .addHeader("X-Fud-Quota-Daily-Limit", "30")
                .addHeader("X-Fud-Quota-Credits", "0")
        )
        assertEquals("{}", weeklyRun())
        assertEquals(1, server.requestCount)

        // Had RevenueCat answered that there is no plan, the same run would stay on the phone.
        entitlement = HostedEntitlement(loaded = true)
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, expectHosted { weeklyRun() }.kind)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun subscriptionRequiredIsDistinctFromOtherForbiddenErrors() {
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, HostedAiClient.errorFor(403, "subscription_required").kind)
        assertEquals(AiErrorKind.HOSTED_FAILED, HostedAiClient.errorFor(403, "other").kind)
        assertEquals(AiErrorKind.HOSTED_UNAUTHORIZED, HostedAiClient.errorFor(401, "invalid_user_id").kind)
        assertEquals(AiErrorKind.HOSTED_RATE_LIMITED, HostedAiClient.errorFor(429, "rate_limited").kind)
        assertEquals(AiErrorKind.HOSTED_AUDIO_TOO_LONG, HostedAiClient.errorFor(400, "audio_too_long").kind)
        assertEquals(AiErrorKind.HOSTED_TOO_LARGE, HostedAiClient.errorFor(413, "body_too_large").kind)
        assertEquals(AiErrorKind.HOSTED_TOO_MANY_IMAGES, HostedAiClient.errorFor(400, "too_many_images").kind)
        assertEquals(AiErrorKind.HOSTED_UNAVAILABLE, HostedAiClient.errorFor(504, "upstream_timeout").kind)
        assertEquals(AiErrorKind.HOSTED_REJECTED, HostedAiClient.errorFor(400, "invalid_request_body").kind)
        assertFalse(AiErrorKind.HOSTED_RATE_LIMITED.isHostedPaywallTrigger)
    }

    @Test
    fun unchargedUpstreamOutagesAreRetriedOnce() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"upstream_unavailable"}"""))
        server.enqueue(quotaHeaders(MockResponse().setResponseCode(200).setBody("""{"text":"ok"}""")))
        assertEquals("ok", client.generate("hi", emptyList(), null, jsonResponse = false))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun timeoutsAreNotRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(504).setBody("""{"error":"upstream_timeout"}"""))
        val error = expectHosted { client.generate("hi", emptyList(), null, jsonResponse = false) }
        assertEquals(AiErrorKind.HOSTED_UNAVAILABLE, error.kind)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun moreThanThreeImagesFailBeforeAnyNetworkCall() = runBlocking {
        // Without a plan's limit, the free scans' 3 applies.
        val error = expectHosted { client.generate("hi", List(4) { byteArrayOf(1) }, null, jsonResponse = true) }
        assertEquals(AiErrorKind.HOSTED_TOO_MANY_IMAGES, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aPlanSendsTenImagesAndStopsAnEleventhBeforeAnyNetworkCall() = runBlocking {
        val plan = HostedAiConstants.maxImages(hasPlan = true)
        val error = expectHosted {
            client.generate("hi", List(plan + 1) { byteArrayOf(1) }, null, jsonResponse = true, maxImages = plan)
        }
        // The message states the plan's limit, not the free scans' 3.
        assertEquals(plan, (error as AiError.PhotoLimit).limit)
        assertEquals(0, server.requestCount)

        server.enqueue(quotaHeaders(MockResponse().setResponseCode(200).setBody("""{"text":"ok"}""")))
        assertEquals("ok", client.generate("hi", List(plan) { byteArrayOf(1) }, null, jsonResponse = true, maxImages = plan))
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(plan, body["images"]!!.jsonArray.size)
    }

    @Test
    fun onlyTheFreeScanLimitUsesHostedAisPhotoMessage() {
        // "Hosted AI accepts up to 3 photos per request." says 3.
        assertEquals(
            AiErrorKind.HOSTED_TOO_MANY_IMAGES,
            HostedAiClient.tooManyImagesError(HostedAiConstants.FREE_SCAN_MAX_IMAGES).kind
        )
        val plan = HostedAiClient.tooManyImagesError(HostedAiConstants.PLAN_MAX_IMAGES)
        assertEquals(AiErrorKind.PHOTO_LIMIT, plan.kind)
        assertEquals(HostedAiConstants.PLAN_MAX_IMAGES, (plan as AiError.PhotoLimit).limit)
    }

    @Test
    fun withoutBillingThereIsNoIdentityToSend() = runBlocking {
        val offline = HostedAiClient(userId = { null }, quota = quota, client = OkHttpClient(), baseUrl = server.url("/v1").toString())
        val error = expectHosted { offline.generate("hi", emptyList(), null, jsonResponse = false) }
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun geminiWrapsTheRequestBodyAndQuotaRefreshUsesTheRefreshFlag() = runBlocking {
        server.enqueue(quotaHeaders(MockResponse().setResponseCode(200).setBody("""{"candidates":[]}""")))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"quota":{"plan":"pro","day":"2026-10-08","dailyUsed":2,"dailyLimit":60,"creditBank":150}}"""))
        assertEquals("""{"candidates":[]}""", client.gemini("""{"contents":"x"}"""))
        val gemini = server.takeRequest()
        val sent = Json.parseToJsonElement(gemini.body.readUtf8()).jsonObject
        assertEquals("x", sent["requestBody"]!!.jsonObject["contents"]!!.jsonPrimitive.content)
        val refreshed = quota.refresh(force = true).getOrThrow()
        assertEquals(150, refreshed.creditBank)
        assertEquals("/api/hosted-ai/v1/quota?refresh=1", server.takeRequest().path)
    }

    @Test
    fun hostedCoachBodyIsReadOffTheCallingThread() {
        // Issue #540: the hosted Coach calls this from the main dispatcher.
        val recorder = BodyReadRecorder()
        val http = OkHttpClient.Builder().addInterceptor(recorder.interceptor).build()
        val hosted = HostedAiClient(
            userId = { userId },
            quota = quota,
            client = http,
            baseUrl = server.url("/api/hosted-ai/v1").toString().trimEnd('/'),
            retryDelayMillis = 0
        )
        val body = """{"candidates":[{"content":{"parts":[{"text":"${"x".repeat(8_000)}"}]}}]}"""
        server.enqueue(
            quotaHeaders(MockResponse().setResponseCode(200).setBody(body))
                .throttleBody(1_024, 10, TimeUnit.MILLISECONDS)
        )

        callerDispatcher().use { caller ->
            assertEquals(body, runBlocking(caller) { hosted.gemini("""{"contents":"x"}""") })
        }
        assertEquals(1, quota.snapshot.value?.dailyUsed)
        assertTrue("body was never read", recorder.threads.isNotEmpty())
        assertFalse("body read on the caller's thread", recorder.readOnCaller)
        http.dispatcher.executorService.shutdown()
    }

    @Test
    fun quotaHeadersStillApplyWhenTheBodyIsCutOff() = runBlocking {
        server.enqueue(
            quotaHeaders(MockResponse().setResponseCode(200).setBody("""{"text":"${"x".repeat(4_000)}"}"""), used = 7)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        val error = expectHosted { client.generate("x", emptyList(), null, jsonResponse = false) }

        assertTrue("expected a network error, got $error", error is AiError.Network)
        assertEquals(7, quota.snapshot.value?.dailyUsed)
    }

    private suspend fun expectHosted(block: suspend () -> Unit): AiError {
        try {
            block()
        } catch (e: AiError) {
            return e
        }
        fail("expected AiError")
        error("unreachable")
    }
}
