package com.apoorvdarshan.calorietracker.services.signin

import android.content.SharedPreferences
import com.apoorvdarshan.calorietracker.data.AiModelConfig
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.data.AiModelSettings
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.export.DiaryExporter
import com.apoorvdarshan.calorietracker.export.DiaryFormat
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Signs in with a fake OpenRouter and Hugging Face. */
class AiSignInTest {
    private val server = MockWebServer()
    private val disk = FakePreferences()
    private val keys = KeyStore(disk)
    private var now = 1_800_000_000_000L
    private lateinit var signIn: AiSignIn

    @Before
    fun setUp() {
        server.start()
        signIn = newProcess()
    }

    @After
    fun tearDown() = runCatching { server.shutdown() }.let { }

    /** What a fresh start of the app has: the saved keys, nothing in memory. */
    private fun newProcess(): AiSignIn {
        val client = AiSignInClient(OkHttpClient(), server.url("/"), server.url("/"), now = { now })
        val created = AiSignIn({ keys }, client, CoroutineScope(SupervisorJob() + Dispatchers.IO)) { now }
        keys.onSessionEnded = created::revoke
        return created
    }

    private fun reply(code: Int, body: String) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun request(): RecordedRequest = server.takeRequest(5, TimeUnit.SECONDS) ?: throw AssertionError("No request")
    private fun assertNoRequest() = assertNull(server.takeRequest(300, TimeUnit.MILLISECONDS))
    private fun form(request: RecordedRequest): HttpUrl = "https://form/?${request.body.readUtf8()}".toHttpUrl()

    private suspend fun open(provider: AiSignInProvider): HttpUrl = signIn.begin(provider)!!.toHttpUrl()

    private suspend fun answer(link: String): AiSignIn.Status {
        signIn.answer(link)
        return withTimeout(5_000) { signIn.status.first { it is AiSignIn.Status.Done || it is AiSignIn.Status.Failed } }
    }

    private fun failed(provider: AiSignInProvider, problem: AiSignInProblem) = AiSignIn.Status.Failed(provider, problem)

    private fun session(name: String, expiresIn: Long = 3_600_000, refresh: String? = "refresh-$name") =
        HuggingFaceSession("access-$name", refresh, now + expiresIn)

    // The page that opens

    @Test
    fun `the challenge is the one from RFC 7636`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertTrue(Pkce.random().matches(Regex("[A-Za-z0-9_-]{43}")))
        assertNotEquals(Pkce.random(), Pkce.random())
    }

    @Test
    fun `OpenRouter's page gets the challenge and never the verifier`() = runBlocking {
        val url = open(AiSignInProvider.OPENROUTER)
        val pending = keys.pendingSignIn()!!
        assertEquals("/auth", url.encodedPath)
        assertEquals("https://www.fud-ai.app/ai-sign-in/openrouter", url.queryParameter("callback_url"))
        assertEquals("Fud AI", url.queryParameter("key_label"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals(Pkce.challenge(pending.verifier), url.queryParameter("code_challenge"))
        assertEquals(pending.state, url.queryParameter("state"))
        assertNull(url.queryParameter("limit"))
        assertFalse(pending.verifier in url.toString())
        assertEquals(AiSignIn.Status.Waiting(AiSignInProvider.OPENROUTER), signIn.status.value)
    }

    @Test
    fun `Hugging Face's page is asked for one permission`() = runBlocking {
        val url = open(AiSignInProvider.HUGGING_FACE)
        val pending = keys.pendingSignIn()!!
        assertEquals("/oauth/authorize", url.encodedPath)
        assertEquals("https://www.fud-ai.app/.well-known/oauth-cimd", url.queryParameter("client_id"))
        assertEquals("https://www.fud-ai.app/ai-sign-in/huggingface", url.queryParameter("redirect_uri"))
        assertEquals("code", url.queryParameter("response_type"))
        assertEquals("inference-api", url.queryParameter("scope"))
        assertEquals(Pkce.challenge(pending.verifier), url.queryParameter("code_challenge"))
        assertFalse(pending.verifier in url.toString())
    }

    // Coming back

    @Test
    fun `OpenRouter's key is saved where a pasted one goes`() = runBlocking {
        keys.setApiKey(AIProvider.OPENROUTER, "pasted")
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        val verifier = keys.pendingSignIn()!!.verifier
        reply(200, """{"key":"sk-or-new","user_id":"u"}""")
        assertEquals(AiSignIn.Status.Done(AiSignInProvider.OPENROUTER), answer("fudai://ai-sign-in/openrouter?code=abc&state=$state"))
        val request = request()
        assertEquals("/api/v1/auth/keys", request.path)
        assertEquals("""{"code":"abc","code_verifier":"$verifier","code_challenge_method":"S256"}""", request.body.readUtf8())
        assertEquals("sk-or-new", keys.apiKey(AIProvider.OPENROUTER))
        assertTrue(keys.isSignedIn(AIProvider.OPENROUTER))
        assertEquals("sk-or-new", signIn.requestKey(AIProvider.OPENROUTER, "sk-or-new"))
        assertEquals(1, signIn.revision.value)
    }

    @Test
    fun `Hugging Face's tokens and expiry are saved together, in place of a pasted key`() = runBlocking {
        keys.setApiKey(AIProvider.HUGGING_FACE, "pasted")
        val state = open(AiSignInProvider.HUGGING_FACE).queryParameter("state")
        val verifier = keys.pendingSignIn()!!.verifier
        reply(200, """{"access_token":"a1","refresh_token":"r1","expires_in":28800,"token_type":"bearer"}""")
        assertEquals(AiSignIn.Status.Done(AiSignInProvider.HUGGING_FACE), answer("fudai://ai-sign-in/huggingface?code=abc&state=$state"))
        val form = form(request())
        assertEquals("authorization_code", form.queryParameter("grant_type"))
        assertEquals("abc", form.queryParameter("code"))
        assertEquals(verifier, form.queryParameter("code_verifier"))
        assertEquals("https://www.fud-ai.app/ai-sign-in/huggingface", form.queryParameter("redirect_uri"))
        assertEquals("https://www.fud-ai.app/.well-known/oauth-cimd", form.queryParameter("client_id"))
        assertEquals(HuggingFaceSession("a1", "r1", now + 28_800_000), keys.huggingFaceSession())
        assertEquals("a1", keys.apiKey(AIProvider.HUGGING_FACE))
        // The pasted key is gone, not just hidden.
        assertTrue(keys.replaceHuggingFaceSession(keys.huggingFaceSession()!!, null))
        assertNull(keys.apiKey(AIProvider.HUGGING_FACE))
    }

    @Test
    fun `the answer still counts after Android ended the app`() = runBlocking {
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        signIn = newProcess()
        reply(200, """{"key":"sk-or-new"}""")
        assertEquals(AiSignIn.Status.Done(AiSignInProvider.OPENROUTER), answer("fudai://ai-sign-in/openrouter?code=abc&state=$state"))
    }

    @Test
    fun `an answer works once`() = runBlocking {
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        reply(200, """{"key":"sk-or-new"}""")
        val link = "fudai://ai-sign-in/openrouter?code=abc&state=$state"
        answer(link)
        request()
        signIn.clearStatus()
        assertEquals(failed(AiSignInProvider.OPENROUTER, AiSignInProblem.EXPIRED), answer(link))
        assertNoRequest()
        assertEquals("sk-or-new", keys.apiKey(AIProvider.OPENROUTER))
    }

    @Test
    fun `someone else's answer is refused, and the real one still works`() = runBlocking {
        keys.setApiKey(AIProvider.OPENROUTER, "pasted")
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        for (link in listOf(
            "fudai://ai-sign-in/openrouter?code=evil&state=wrong",
            "fudai://ai-sign-in/openrouter?code=evil",
            "fudai://ai-sign-in/openrouter?error=access_denied&state=wrong",
            "fudai://ai-sign-in/huggingface?code=evil&state=$state"
        )) {
            assertTrue(link, answer(link) is AiSignIn.Status.Failed)
            signIn.clearStatus()
        }
        assertNoRequest()
        assertEquals("pasted", keys.apiKey(AIProvider.OPENROUTER))
        assertFalse(keys.isSignedIn(AIProvider.OPENROUTER))
        reply(200, """{"key":"sk-or-new"}""")
        assertEquals(AiSignIn.Status.Done(AiSignInProvider.OPENROUTER), answer("fudai://ai-sign-in/openrouter?code=abc&state=$state"))
    }

    @Test
    fun `other links are ignored`() {
        for (link in listOf(
            null, "", "fudai://add-meal?d=x", "fudai://ai-sign-in", "fudai://ai-sign-in/other?code=a",
            "fudai://ai-sign-in/openrouter/more?code=a", "https://www.fud-ai.app/ai-sign-in/openrouter?code=a"
        )) signIn.answer(link)
        assertEquals(AiSignIn.Status.Idle, signIn.status.value)
    }

    @Test
    fun `an attempt ends after ten minutes`() = runBlocking {
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        now += 10 * 60_000L + 1
        assertEquals(
            failed(AiSignInProvider.OPENROUTER, AiSignInProblem.EXPIRED),
            answer("fudai://ai-sign-in/openrouter?code=abc&state=$state")
        )
        assertNoRequest()
        open(AiSignInProvider.OPENROUTER)
        signIn.dropOldAttempt()
        assertTrue(keys.pendingSignIn() != null)
        now += 10 * 60_000L + 1
        signIn.dropOldAttempt()
        assertNull(keys.pendingSignIn())
    }

    @Test
    fun `saying no keeps the saved key`() = runBlocking {
        keys.setApiKey(AIProvider.OPENROUTER, "pasted")
        keys.setApiKey(AIProvider.HUGGING_FACE, "pasted")
        // OpenRouter comes back without any values.
        open(AiSignInProvider.OPENROUTER)
        assertEquals(failed(AiSignInProvider.OPENROUTER, AiSignInProblem.REFUSED), answer("fudai://ai-sign-in/openrouter"))
        signIn.clearStatus()
        val state = open(AiSignInProvider.HUGGING_FACE).queryParameter("state")
        assertEquals(
            failed(AiSignInProvider.HUGGING_FACE, AiSignInProblem.REFUSED),
            answer("fudai://ai-sign-in/huggingface?error=access_denied&state=$state")
        )
        assertNoRequest()
        assertNull(keys.pendingSignIn())
        assertEquals("pasted", keys.apiKey(AIProvider.OPENROUTER))
        assertEquals("pasted", keys.apiKey(AIProvider.HUGGING_FACE))
    }

    @Test
    fun `closing the page is a cancel, but finishing it later still counts`() = runBlocking {
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        signIn.cameBack()
        assertEquals(failed(AiSignInProvider.OPENROUTER, AiSignInProblem.CANCELLED), signIn.status.value)
        signIn.clearStatus()
        signIn.cameBack()
        assertEquals(AiSignIn.Status.Idle, signIn.status.value)
        reply(200, """{"key":"sk-or-new"}""")
        assertEquals(AiSignIn.Status.Done(AiSignInProvider.OPENROUTER), answer("fudai://ai-sign-in/openrouter?code=abc&state=$state"))
    }

    @Test
    fun `a code the provider doesn't take, a bad reply and no network save nothing`() = runBlocking {
        keys.setApiKey(AIProvider.OPENROUTER, "pasted")
        val old = session("old")
        keys.saveHuggingFaceSignIn(old)
        for ((code, body, problem) in listOf(
            Triple(400, """{"error":"invalid_grant"}""", AiSignInProblem.EXPIRED),
            Triple(403, """{"error":{"code":403,"message":"Invalid code"}}""", AiSignInProblem.EXPIRED),
            Triple(429, "{}", AiSignInProblem.FAILED),
            Triple(500, "oops", AiSignInProblem.FAILED),
            Triple(200, "not json", AiSignInProblem.FAILED),
            Triple(200, """{"key":"","access_token":null}""", AiSignInProblem.FAILED)
        )) for (provider in AiSignInProvider.entries) {
            signIn.clearStatus()
            val state = open(provider).queryParameter("state")
            reply(code, body)
            assertEquals("$code $body", failed(provider, problem), answer("fudai://ai-sign-in/${provider.path}?code=abc&state=$state"))
            request()
        }
        signIn.clearStatus()
        val state = open(AiSignInProvider.OPENROUTER).queryParameter("state")
        server.shutdown()
        assertEquals(
            failed(AiSignInProvider.OPENROUTER, AiSignInProblem.OFFLINE),
            answer("fudai://ai-sign-in/openrouter?code=abc&state=$state")
        )
        assertEquals("pasted", keys.apiKey(AIProvider.OPENROUTER))
        assertEquals(old, keys.huggingFaceSession())
        assertEquals(0, signIn.revision.value)
    }

    // Requests with a Hugging Face sign-in

    @Test
    fun `a token is renewed shortly before it ends, and the new one saved first`() = runBlocking {
        val old = session("old", expiresIn = AiSignIn.RENEW_EARLY_MS + 1_000)
        keys.saveHuggingFaceSignIn(old)
        assertEquals("access-old", signIn.requestKey(AIProvider.HUGGING_FACE, "access-old"))
        assertNoRequest()
        now += 2_000
        reply(200, """{"access_token":"a2","refresh_token":"r2","expires_in":3600}""")
        assertEquals("a2", signIn.requestKey(AIProvider.HUGGING_FACE, "access-old"))
        val form = form(request())
        assertEquals("refresh_token", form.queryParameter("grant_type"))
        assertEquals("refresh-old", form.queryParameter("refresh_token"))
        assertEquals("https://www.fud-ai.app/.well-known/oauth-cimd", form.queryParameter("client_id"))
        assertEquals(HuggingFaceSession("a2", "r2", now + 3_600_000), KeyStore(disk).huggingFaceSession())
        // Not every provider replaces the refresh token.
        now += 3_600_000
        reply(200, """{"access_token":"a3","expires_in":3600}""")
        assertEquals("a3", signIn.requestKey(AIProvider.HUGGING_FACE, null))
        assertEquals("r2", keys.huggingFaceSession()?.refreshToken)
    }

    @Test
    fun `several requests share one renewal`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old", expiresIn = 0))
        server.enqueue(
            MockResponse().setBody("""{"access_token":"a2","refresh_token":"r2","expires_in":3600}""")
                .setBodyDelay(200, TimeUnit.MILLISECONDS)
        )
        val used = List(5) { async(Dispatchers.IO) { signIn.requestKey(AIProvider.HUGGING_FACE, null) } }.awaitAll()
        assertEquals(List(5) { "a2" }, used)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a refused renewal asks to sign in again, without asking Hugging Face twice`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old", expiresIn = 0))
        reply(400, """{"error":"invalid_grant","error_description":"Invalid refresh_token"}""")
        repeat(2) { assertEquals(AiErrorKind.SIGN_IN_HUGGING_FACE, errorOf { signIn.requestKey(AIProvider.HUGGING_FACE, null) }) }
        assertEquals(1, server.requestCount)
        // Still set up, so the request fails like any other and a backup takes over.
        assertTrue(keys.isSignedIn(AIProvider.HUGGING_FACE))
        assertEquals("access-old", keys.apiKey(AIProvider.HUGGING_FACE))
    }

    @Test
    fun `a backup takes over when the renewal is refused`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old", expiresIn = 0))
        keys.setApiKey(AIProvider.GROQ, "groq-key")
        reply(400, """{"error":"invalid_grant"}""")
        fun models(vararg backups: AIProvider): List<AiModelConfig> {
            val primary = ModelChoice(AIProvider.HUGGING_FACE, AIProvider.HUGGING_FACE.models.first())
            val list = backups.map { AiBackup(it.name, it.models.first()) }
            return AiModelSettings(primary, primary, true, mapOf(AiModelGroup.PHOTOS to list)).requestModels(1, keys::apiKey) { false }
        }
        val asked = mutableListOf<String?>()
        suspend fun ask(models: List<AiModelConfig>) = AiBackupPlan.run(models) { _, config ->
            signIn.requestWithKey(config.provider, config.apiKey) { asked += it; config.provider }
        }
        // The second time it is known without asking Hugging Face.
        repeat(2) { assertEquals(AIProvider.GROQ, ask(models(AIProvider.GROQ))) }
        assertEquals(listOf("groq-key", "groq-key"), asked)
        assertEquals(1, server.requestCount)
        // Without a backup the person reads what to do.
        try {
            ask(models())
            fail("Expected an error")
        } catch (failed: AiBackupPlan.AllFailed) {
            val shown = AiError.afterAll(failed.errors, listOf(AIProvider.HUGGING_FACE))
            assertEquals(AiErrorKind.SIGN_IN_HUGGING_FACE, (shown as AiError).kind)
        }
    }

    @Test
    fun `no network while renewing doesn't sign anyone out`() = runBlocking {
        val old = session("old", expiresIn = 60_000)
        keys.saveHuggingFaceSignIn(old)
        reply(503, "busy")
        // The old token still has a minute.
        assertEquals("access-old", signIn.requestKey(AIProvider.HUGGING_FACE, null))
        now += 60_000
        reply(503, "busy")
        assertEquals(AiErrorKind.GENERIC, errorOf { signIn.requestKey(AIProvider.HUGGING_FACE, null) })
        reply(400, """{"error":"invalid_client"}""")
        assertEquals(AiErrorKind.SIGN_IN_HUGGING_FACE, errorOf { signIn.requestKey(AIProvider.HUGGING_FACE, null) })
        server.shutdown()
        assertEquals(AiErrorKind.CONNECTION, errorOf { signIn.requestKey(AIProvider.HUGGING_FACE, null) })
        assertEquals(old, keys.huggingFaceSession())
    }

    @Test
    fun `a rejected sign-in says to sign in, a rejected key to paste one`() = runBlocking {
        val rejected: suspend (String?) -> String = { throw AiError.Api("no", AiErrorKind.KEY_REJECTED) }
        keys.setApiKey(AIProvider.HUGGING_FACE, "pasted")
        assertEquals(AiErrorKind.KEY_REJECTED, errorOf { signIn.requestWithKey(AIProvider.HUGGING_FACE, "pasted", rejected) })
        keys.saveHuggingFaceSignIn(session("new"))
        assertEquals(AiErrorKind.SIGN_IN_HUGGING_FACE, errorOf { signIn.requestWithKey(AIProvider.HUGGING_FACE, null, rejected) })
        keys.saveOpenRouterSignIn("sk-or-new")
        assertEquals(AiErrorKind.SIGN_IN_OPENROUTER, errorOf { signIn.requestWithKey(AIProvider.OPENROUTER, "sk-or-new", rejected) })
        assertEquals("access-new", signIn.requestWithKey(AIProvider.HUGGING_FACE, null) { it })
        assertEquals("key", (null as AiSignIn?).requestWithKey(AIProvider.GROQ, "key") { it })
    }

    private suspend fun errorOf(request: suspend () -> Any?): AiErrorKind = try {
        request()
        fail("Expected an error")
        AiErrorKind.GENERIC
    } catch (e: AiError) {
        e.kind
    }

    // Signing out and replacing

    @Test
    fun `signing out of Hugging Face ends it there too, also offline`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old"))
        reply(200, "")
        assertNull(signIn.signOut(AiSignInProvider.HUGGING_FACE))
        assertNull(keys.apiKey(AIProvider.HUGGING_FACE))
        assertFalse(keys.isSignedIn(AIProvider.HUGGING_FACE))
        val request = request()
        assertEquals("/oauth/revoke", request.path)
        assertEquals("refresh-old", form(request).queryParameter("token"))

        keys.saveHuggingFaceSignIn(session("two"))
        server.shutdown()
        signIn.signOut(AiSignInProvider.HUGGING_FACE)
        assertNull(keys.apiKey(AIProvider.HUGGING_FACE))
        assertEquals(AiSignIn.Status.Idle, signIn.status.value)
    }

    @Test
    fun `signing out of OpenRouter removes the key here and points at its page there`() = runBlocking {
        keys.saveOpenRouterSignIn("sk-or-new")
        val page = signIn.signOut(AiSignInProvider.OPENROUTER)
        assertEquals("https://openrouter.ai/keys/${Pkce.hexHash("sk-or-new")}", page)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Pkce.hexHash("abc"))
        assertNull(keys.apiKey(AIProvider.OPENROUTER))
        assertFalse(keys.isSignedIn(AIProvider.OPENROUTER))
        assertNoRequest()
    }

    @Test
    fun `a pasted key takes the place of a sign-in`() = runBlocking {
        keys.saveOpenRouterSignIn("sk-or-new")
        keys.setApiKey(AIProvider.OPENROUTER, "pasted")
        assertEquals("pasted", keys.apiKey(AIProvider.OPENROUTER))
        assertFalse(keys.isSignedIn(AIProvider.OPENROUTER))

        keys.saveHuggingFaceSignIn(session("old"))
        reply(200, "")
        keys.setApiKey(AIProvider.HUGGING_FACE, "pasted")
        assertEquals("pasted", keys.apiKey(AIProvider.HUGGING_FACE))
        assertFalse(keys.isSignedIn(AIProvider.HUGGING_FACE))
        assertEquals("pasted", signIn.requestKey(AIProvider.HUGGING_FACE, "pasted"))
        assertEquals("refresh-old", form(request()).queryParameter("token"))
    }

    @Test
    fun `a key pasted during a renewal wins`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old", expiresIn = 0))
        server.enqueue(
            MockResponse().setBody("""{"access_token":"a2","refresh_token":"r2","expires_in":3600}""")
                .setHeadersDelay(500, TimeUnit.MILLISECONDS)
        )
        val renewal = async(Dispatchers.IO) { errorOf { signIn.requestKey(AIProvider.HUGGING_FACE, null) } }
        assertEquals("/oauth/token", request().path)
        reply(200, "")
        reply(200, "")
        keys.setApiKey(AIProvider.HUGGING_FACE, "pasted")
        assertEquals(AiErrorKind.NO_KEY, renewal.await())
        assertEquals("pasted", keys.apiKey(AIProvider.HUGGING_FACE))
        assertEquals(setOf("refresh-old", "r2"), setOf(form(request()).queryParameter("token"), form(request()).queryParameter("token")))
    }

    @Test
    fun `deleting all data ends the sign-ins`() = runBlocking {
        keys.saveHuggingFaceSignIn(session("old"))
        keys.saveOpenRouterSignIn("sk-or-new")
        open(AiSignInProvider.OPENROUTER)
        reply(200, "")
        keys.clearAll()
        assertTrue(disk.all.isEmpty())
        assertEquals("/oauth/revoke", request().path)
    }

    // Secrets

    @Test
    fun `backups and exports have no keys or tokens`() = runBlocking {
        reply(200, """{"key":"sk-or-new"}""")
        answer("fudai://ai-sign-in/openrouter?code=abc&state=${open(AiSignInProvider.OPENROUTER).queryParameter("state")}")
        keys.saveHuggingFaceSignIn(session("x"))
        // Everything a sign-in saves is in the encrypted key file, which Android's own backup skips
        // too. Drive backups are made from the settings (DataStore) and photos only.
        assertEquals(
            setOf("apikey_OPENROUTER", "ai_sign_in_openrouter", "ai_sign_in_huggingface"), disk.all.keys
        )
        val res = RepoFiles.find("src/main/res/xml")
        val rule = """<exclude domain="sharedpref" path="${KeyStore.FILE_NAME}.xml" />"""
        assertEquals(2, res.resolve("data_extraction_rules.xml").readText().split(rule).size - 1)
        assertEquals(1, res.resolve("backup_rules.xml").readText().split(rule).size - 1)
        val day = LocalDate.of(2026, 9, 1)
        for (format in DiaryFormat.entries) {
            val file = DiaryExporter.build(
                emptyList(), day, day, format, UserProfile(), { it.name },
                listOf(WaterEntry(date = day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(), milliliters = 250))
            )
            val text = file!!.second
            for (secret in listOf("sk-or-new", "access-x", "refresh-x")) assertFalse(format.name, secret in text)
        }
    }

    @Test
    fun `tokens and the verifier stay out of text that could be logged`() = runBlocking {
        val state = open(AiSignInProvider.HUGGING_FACE).queryParameter("state")!!
        val pending = keys.pendingSignIn()!!
        for (text in listOf(pending.toString(), session("x").toString(), signIn.status.value.toString())) {
            for (secret in listOf(state, pending.verifier, "access-x", "refresh-x")) assertFalse(text, secret in text)
        }
        server.shutdown()
        answer("fudai://ai-sign-in/huggingface?code=secret-code&state=$state")
        keys.saveHuggingFaceSignIn(session("old", expiresIn = 0))
        try {
            signIn.requestKey(AIProvider.HUGGING_FACE, null)
            fail("Expected an error")
        } catch (e: AiError) {
            val trace = e.stackTraceToString()
            for (secret in listOf("refresh-old", "access-old", "secret-code")) assertFalse(trace, secret in trace)
        }
    }
}

/** Keeps everything in memory, like the encrypted file does on disk. */
internal class FakePreferences : SharedPreferences {
    private val values = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun getString(key: String, defValue: String?): String? = values[key] ?: defValue
    override fun contains(key: String): Boolean = values.containsKey(key)
    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = throw UnsupportedOperationException()
    override fun getInt(key: String?, defValue: Int) = throw UnsupportedOperationException()
    override fun getLong(key: String?, defValue: Long) = throw UnsupportedOperationException()
    override fun getFloat(key: String?, defValue: Float) = throw UnsupportedOperationException()
    override fun getBoolean(key: String?, defValue: Boolean) = throw UnsupportedOperationException()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit() = object : SharedPreferences.Editor {
        private val changes = mutableListOf<() -> Unit>()
        private fun change(block: () -> Unit) = apply { changes += block }

        override fun putString(key: String, value: String?) = change { if (value == null) values.remove(key) else values[key] = value }
        override fun remove(key: String) = change { values.remove(key) }
        override fun clear() = apply { changes.add(0) { values.clear() } }
        override fun commit(): Boolean {
            changes.forEach { it() }
            return true
        }
        override fun apply() {
            commit()
        }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = throw UnsupportedOperationException()
        override fun putInt(key: String?, value: Int) = throw UnsupportedOperationException()
        override fun putLong(key: String?, value: Long) = throw UnsupportedOperationException()
        override fun putFloat(key: String?, value: Float) = throw UnsupportedOperationException()
        override fun putBoolean(key: String?, value: Boolean) = throw UnsupportedOperationException()
    }
}
