package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Going back to an own key when the free scans end, from the rule to what the Worker sends. */
class OwnKeyReturnTest {
    private class MemoryPersistence(var value: String? = null) : QuotaSnapshotPersistence {
        override fun load(): String? = value
        override fun save(value: String) { this.value = value }
    }

    private val server = MockWebServer()
    private val persistence = MemoryPersistence()

    // What the app knows when a snapshot arrives.
    private var mode = AiAccessMode.HOSTED
    private var entitlement = HostedEntitlement(loaded = true)
    private var ownProviderUsable = true
    private var ownKeyReads = 0

    private val ownKeyReturn = OwnKeyReturn(
        needsPlan = { access.needsPlan(isHosted = mode == AiAccessMode.HOSTED) },
        ownProviderUsable = { ownKeyReads++; ownProviderUsable },
        useOwnKey = { mode = AiAccessMode.BYOK }
    )
    private lateinit var quota: HostedQuotaStore
    private lateinit var client: HostedAiClient
    private lateinit var access: HostedAiAccess

    @Before
    fun setUp() {
        server.start()
        connect()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** The store, client and gate wired the way the app container wires them. */
    private fun connect() {
        quota = HostedQuotaStore(
            persistence,
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
            onReported = { runBlocking { ownKeyReturn.note(it) } }
        ) { client.fetchQuota(it) }
        client = HostedAiClient(
            userId = { "\$RCAnonymousID:0123456789abcdef0123456789abcdef" },
            quota = quota,
            client = OkHttpClient(),
            baseUrl = server.url("/api/hosted-ai/v1").toString().trimEnd('/'),
            retryDelayMillis = 0
        )
        access = HostedAiAccess(client, { entitlement }) { quota.freeActionsRemaining }
    }

    private fun freeScans(used: Int) =
        HostedQuotaSnapshot("none", HostedAiConstants.FREE_USAGE_DAY, used, HostedAiConstants.FREE_ACTIONS, 0)

    private fun quotaJson(used: Int) =
        """{"plan":"none","day":"free-scans","dailyUsed":$used,"dailyLimit":3,"creditBank":0}"""

    private fun scanned(used: Int, plan: String = "none", day: String = "free-scans", limit: Int = 3) =
        MockResponse().setResponseCode(200).setBody("""{"text":"ok"}""")
            .addHeader("X-Fud-Quota-Plan", plan)
            .addHeader("X-Fud-Quota-Day", day)
            .addHeader("X-Fud-Quota-Daily-Used", used.toString())
            .addHeader("X-Fud-Quota-Daily-Limit", limit.toString())
            .addHeader("X-Fud-Quota-Credits", "0")

    private fun refused(used: Int) = MockResponse().setResponseCode(403)
        .setBody("""{"error":"subscription_required","quota":${quotaJson(used)}}""")

    /** One scan the way the AI services send it: the gate, then the Worker. */
    private suspend fun scan(): String {
        access.requireEntitlement()
        return client.generate("lunch", emptyList(), null, jsonResponse = false)
    }

    private suspend fun refusal(block: suspend () -> Unit): AiError = try {
        block()
        fail("expected the request to be refused")
        error("unreachable")
    } catch (e: AiError) {
        e
    }

    // -- The rule ----------------------------------------------------------------

    @Test
    fun whenTheFreeScansEndAnOwnKeyTakesOverAndOnlyThen() {
        fun returns(
            snapshot: HostedQuotaSnapshot = freeScans(used = 3),
            mode: AiAccessMode = AiAccessMode.HOSTED,
            loaded: Boolean = true,
            hasPlan: Boolean = false,
            ownKey: Boolean = true
        ) = shouldReturnToOwnKey(
            snapshot,
            needsPlan = hostedNeedsPlan(isHosted = mode == AiAccessMode.HOSTED, loaded = loaded, isEntitled = hasPlan),
            ownProviderUsable = ownKey
        )

        assertTrue(returns())
        // Without a key of their own they stay on hosted and are offered the plans.
        assertFalse(returns(ownKey = false))
        // Scans still left (a Coach refusal says so too), a subscriber, or BYOK already: nothing changes.
        assertFalse(returns(freeScans(used = 2)))
        assertFalse(returns(freeScans(used = 0)))
        assertFalse(returns(hasPlan = true))
        assertFalse(returns(mode = AiAccessMode.BYOK))
        // Before RevenueCat has answered this may be a subscriber: nobody is moved.
        assertFalse(returns(loaded = false))
        // A plan that has run out of its day's actions is not the free scans ending.
        assertFalse(returns(HostedQuotaSnapshot("plus", "2026-09-13", 30, 30, 0)))
        // Neither is a no-plan snapshot from before the free scans existed.
        assertFalse(returns(HostedQuotaSnapshot("none", "2026-09-13", 0, 0, 0)))
    }

    @Test
    fun aProviderIsUsableWithItsKeyOrWithWhatItNeedsInstead() {
        fun usable(
            provider: AIProvider,
            key: String? = null,
            baseUrl: String? = "https://example.test/v1",
            model: String? = "a-model",
            onPhone: Boolean = false
        ) = provider.isUsableWith(key, baseUrl, model) { onPhone }

        assertTrue(usable(AIProvider.GEMINI, key = "key"))
        assertFalse(usable(AIProvider.GEMINI))
        assertFalse(usable(AIProvider.OPENROUTER, key = "  "))
        // Ollama takes no key.
        assertTrue(usable(AIProvider.OLLAMA))
        // A custom endpoint has no address or model of its own.
        assertTrue(usable(AIProvider.CUSTOM_OPENAI, key = "key"))
        assertFalse(usable(AIProvider.CUSTOM_OPENAI))
        assertFalse(usable(AIProvider.CUSTOM_OPENAI, key = "key", baseUrl = AIProvider.CUSTOM_OPENAI.baseUrl))
        assertFalse(usable(AIProvider.CUSTOM_OPENAI, key = "key", model = ""))
        // An on-device model needs no key, only to be on the phone.
        assertFalse(usable(AIProvider.LOCAL_GEMMA, key = "key"))
        assertTrue(usable(AIProvider.LOCAL_GEMMA, onPhone = true))
    }

    // -- From what the Worker sends ------------------------------------------------

    @Test
    fun theThirdFreeScanSendsSomeoneWithTheirOwnKeyBackToIt() = runBlocking {
        for (used in 1..3) server.enqueue(scanned(used))
        scan()
        scan()
        assertEquals(AiAccessMode.HOSTED, mode)
        assertEquals("their key is not read while scans are left", 0, ownKeyReads)
        // The response to the last free scan says none are left: the next one runs on their key.
        assertEquals("ok", scan())
        assertEquals(0, quota.freeActionsRemaining)
        assertEquals(AiAccessMode.BYOK, mode)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun withoutAKeyOfTheirOwnTheyStayOnHostedAndAreOfferedThePlans() = runBlocking {
        ownProviderUsable = false
        for (used in 1..3) server.enqueue(scanned(used))
        repeat(3) { scan() }
        assertEquals(AiAccessMode.HOSTED, mode)
        // The fourth scan is stopped before it is sent, and opens the paywall.
        val error = refusal { scan() }
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
        assertEquals(3, server.requestCount)
        val router = HostedUiRouter()
        assertTrue(router.handle(error))
        assertEquals(HostedPrompt.Paywall, router.prompt.value)
    }

    @Test
    fun aRefusalThatSaysNoScansAreLeftSendsThemBackToo() = runBlocking {
        // The count was used up without this phone hearing of it.
        server.enqueue(refused(used = 3))
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, refusal { scan() }.kind)
        assertEquals(0, quota.freeActionsRemaining)
        assertEquals(AiAccessMode.BYOK, mode)
    }

    @Test
    fun aCoachRefusalWhileScansAreLeftChangesNothing() = runBlocking {
        server.enqueue(scanned(used = 1))
        scan()
        // Coach needs a plan; the refusal reports the scans that are still left.
        server.enqueue(refused(used = 1))
        val error = refusal { client.gemini("""{"contents":"x"}""") }
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error.kind)
        assertEquals(2, quota.freeActionsRemaining)
        assertEquals(AiAccessMode.HOSTED, mode)
        assertEquals(0, ownKeyReads)
        // So does a transcription refusal, and the next scan still goes out.
        server.enqueue(refused(used = 1))
        val clip = java.io.File.createTempFile("clip", ".wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            refusal { client.transcribe(clip, "audio/wav", "en") }
        } finally {
            clip.delete()
        }
        assertEquals(AiAccessMode.HOSTED, mode)
        server.enqueue(scanned(used = 2))
        assertEquals("ok", scan())
        assertEquals(1, quota.freeActionsRemaining)
    }

    @Test
    fun aSubscriberIsNeverMovedOffHosted() = runBlocking {
        entitlement = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
        // A plan's own numbers, and a stale no-plan answer from a Worker that has not caught up.
        server.enqueue(scanned(used = 30, plan = "plus", day = "2026-10-08", limit = 30))
        server.enqueue(scanned(used = 3))
        scan()
        scan()
        assertEquals(AiAccessMode.HOSTED, mode)
        assertEquals(0, ownKeyReads)
    }

    @Test
    fun aSubscriberWhosePlanIsNotKnownYetStaysOnHosted() = runBlocking {
        // The first moments after launch, and a Worker that has not caught up with the plan.
        entitlement = HostedEntitlement()
        server.enqueue(scanned(used = 3))
        scan()
        assertEquals(AiAccessMode.HOSTED, mode)
        assertEquals(0, ownKeyReads)
        // RevenueCat answers: Plus.
        entitlement = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
        server.enqueue(scanned(used = 1, plan = "plus", day = "2026-12-07", limit = 30))
        assertEquals("ok", scan())
        assertEquals(AiAccessMode.HOSTED, mode)
        assertEquals(0, ownKeyReads)
    }

    @Test
    fun onceRevenueCatHasAnsweredNoPlanTheWorkersNextWordSendsThemBack() = runBlocking {
        entitlement = HostedEntitlement()
        server.enqueue(scanned(used = 3))
        scan()
        assertEquals(0, quota.freeActionsRemaining)
        assertEquals(AiAccessMode.HOSTED, mode)
        // The answer alone moves nobody: the return follows what the Worker sends.
        entitlement = HostedEntitlement(loaded = true)
        assertEquals(AiAccessMode.HOSTED, mode)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"quota":${quotaJson(3)}}"""))
        quota.refresh().getOrThrow()
        assertEquals(AiAccessMode.BYOK, mode)
    }

    @Test
    fun someoneAlreadyOnTheirOwnKeyIsLeftThere() = runBlocking {
        mode = AiAccessMode.BYOK
        quota.apply(freeScans(used = 3), quota.nextRequestSequence())
        assertEquals(AiAccessMode.BYOK, mode)
        assertEquals(0, ownKeyReads)
    }

    @Test
    fun theCountSavedByAnEarlierLaunchMovesNooneUntilTheWorkerSaysItAgain() = runBlocking {
        persistence.value = HostedQuotaSnapshot.encode(freeScans(used = 3))
        connect()
        assertEquals(0, quota.freeActionsRemaining)
        assertEquals(AiAccessMode.HOSTED, mode)
        // Settings asks the Worker, which still says none are left.
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"quota":${quotaJson(3)}}"""))
        quota.refresh().getOrThrow()
        assertEquals(AiAccessMode.BYOK, mode)
    }
}
