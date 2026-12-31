package com.apoorvdarshan.calorietracker.services.coros

import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.services.signin.FakePreferences
import com.apoorvdarshan.calorietracker.services.signin.Pkce
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signs in to and syncs with a fake COROS. Nothing here opens a connection. */
class CorosTest {
    private class Sent(val request: Request, val body: String) {
        val path: String = request.url.encodedPath
        val form: HttpUrl get() = "https://form/?$body".toHttpUrl()
        val window: Pair<LocalDate, LocalDate>
            get() {
                val arguments = Json.parseToJsonElement(body).jsonObject.getValue("params").jsonObject.getValue("arguments").jsonObject
                fun day(name: String) = LocalDate.parse(arguments.getValue(name).jsonPrimitive.content, java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
                return day("startDate") to day("endDate")
            }
    }

    private class Reply(val code: Int, val body: String, val location: String? = null)

    private class FakeStore : CorosStore {
        override val corosWorkouts = MutableStateFlow(emptyList<CorosWorkout>())
        override val corosSyncTimes = MutableStateFlow(CorosSyncTimes())
        override suspend fun updateCorosWorkouts(transform: (List<CorosWorkout>) -> List<CorosWorkout>) = corosWorkouts.update(transform)
        override suspend fun updateCorosSyncTimes(transform: (CorosSyncTimes) -> CorosSyncTimes) = corosSyncTimes.update(transform)
    }

    private val sent = CopyOnWriteArrayList<Sent>()
    private val keys = KeyStore(FakePreferences())
    private val store = FakeStore()
    private val today = LocalDate.of(2026, 12, 31)

    @Volatile
    private var now = today.atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    /** Answers a tool call; the other requests get [oauth]. */
    @Volatile
    private var workouts: (Sent) -> Reply = { tool("No sport records found") }

    @Volatile
    private var oauth: (Sent) -> Reply = { Reply(200, """{"access_token":"a1","refresh_token":"r1","expires_in":2592000}""") }

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val call = Sent(request, Buffer().also { request.body?.writeTo(it) }.readUtf8())
        sent += call
        val reply = when (call.path) {
            "/connect/register" -> Reply(201, """{"client_id":"client-1"}""")
            "/mcp" -> workouts(call)
            else -> oauth(call)
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(reply.code).message("x")
            .apply { reply.location?.let { header("Location", it) } }
            .body(reply.body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private var coros = newProcess()

    private fun newProcess() =
        Coros({ keys }, store, CorosClient(http) { now }, CoroutineScope(SupervisorJob() + Dispatchers.IO), { now }, { ZoneOffset.UTC })

    private fun tool(text: String) = Reply(200, """{"jsonrpc":"2.0","id":1,"result":{"content":[{"type":"text","text":${JsonPrimitive(text)}}]}}""")

    private fun run(id: Int, day: LocalDate, minutes: Int = 30) =
        "$id. Outdoor Run — $day\n   Duration: $minutes:00 | Distance: 5.00 km\n   LabelId: $id | SportType: 100\n"

    private fun signedIn(expiresIn: Long = 30L * 86_400_000) = CorosSession("s1", CorosRegion.EU, "client-1", "a0", "r0", now + expiresIn)
        .also { keys.saveCorosSession(it) }

    private fun tools() = sent.filter { it.path == "/mcp" }
    private fun saved() = store.corosWorkouts.value.map { it.record.id }.toSet()
    private fun save(id: String, day: LocalDate) =
        store.corosWorkouts.update { it + CorosWorkout(CorosRecord(id, 100, day.toString(), 1_800), ZoneOffset.UTC) }

    private suspend fun settled() = withTimeout(5_000) {
        coros.state.first { it.connection != Coros.Connection.UNKNOWN && it.step == Coros.SignInStep.NONE && !it.isSyncing }
    }

    private suspend fun syncNow(): Coros.State {
        now += Coros.BY_HAND_EVERY_MS
        coros.syncNow().join()
        return coros.state.value
    }

    private suspend fun wait(until: () -> Boolean) = withTimeout(5_000) { while (!until()) delay(5) }

    // Signing in

    @Test
    fun `the app registers itself and asks for its own page back`() = runBlocking {
        val url = coros.begin(CorosRegion.EU)!!.toHttpUrl()
        val registration = sent.single()
        assertEquals("https://mcpeu.coros.com/connect/register", registration.request.url.toString())
        assertEquals(
            """{"client_name":"Fud AI","redirect_uris":["https://www.fud-ai.app/ai-sign-in/coros"],"grant_types":["authorization_code","refresh_token"],""" +
                """"response_types":["code"],"scope":"openid offline_access mcp.tools","token_endpoint_auth_method":"none"}""",
            registration.body
        )
        val pending = keys.pendingCorosSignIn()!!
        assertEquals("https://mcpeu.coros.com/oauth2/authorize", url.newBuilder().query(null).build().toString())
        val expected = mapOf(
            "response_type" to "code", "client_id" to "client-1", "redirect_uri" to "https://www.fud-ai.app/ai-sign-in/coros",
            "scope" to "openid offline_access mcp.tools", "state" to pending.state, "code_challenge" to Pkce.challenge(pending.verifier),
            "code_challenge_method" to "S256", "resource" to "https://mcpeu.coros.com/mcp"
        )
        assertEquals(expected, url.queryParameterNames.associateWith { url.queryParameter(it) })
        assertFalse(pending.verifier in url.toString())
        assertEquals(Coros.SignInStep.IN_BROWSER, coros.state.value.step)
    }

    @Test
    fun `the answer signs in and copies the workouts, also after Android ended the app`() = runBlocking {
        workouts = { if (today in it.window.first..it.window.second) tool(run(1, today)) else tool("null") }
        coros.begin(CorosRegion.CN)
        val pending = keys.pendingCorosSignIn()!!
        coros = newProcess()
        assertTrue(coros.answer("fudai://ai-sign-in/coros?code=abc&state=${pending.state}"))
        wait { store.corosSyncTimes.value.lastSuccess != null }
        val exchange = sent[1]
        assertEquals("https://mcpcn.coros.com/oauth2/token", exchange.request.url.toString())
        val expected = mapOf(
            "grant_type" to "authorization_code", "client_id" to "client-1", "code" to "abc",
            "redirect_uri" to "https://www.fud-ai.app/ai-sign-in/coros", "code_verifier" to pending.verifier,
            "resource" to "https://mcpcn.coros.com/mcp"
        )
        assertEquals(expected, exchange.form.queryParameterNames.associateWith { exchange.form.queryParameter(it) })
        assertEquals(CorosSession(pending.state, CorosRegion.CN, "client-1", "a1", "r1", now + 2_592_000_000), keys.corosSession())
        assertNull(keys.pendingCorosSignIn())
        assertEquals(setOf("1"), saved())
        assertEquals(Coros.Connection.ON, settled().connection)
    }

    @Test
    fun `an answer to another attempt is refused and the real one still counts`() = runBlocking {
        coros.begin(CorosRegion.US)
        val pending = keys.pendingCorosSignIn()!!
        coros.answer("fudai://ai-sign-in/coros?code=abc&state=other")
        assertEquals(CorosProblem.SIGN_IN, settled().problem)
        assertNull(keys.corosSession())
        assertEquals(1, sent.size)
        assertEquals(pending, keys.pendingCorosSignIn())
        coros.answer("fudai://ai-sign-in/coros?code=abc&state=${pending.state}")
        wait { keys.corosSession() != null }
    }

    @Test
    fun `an attempt works once and for ten minutes`() = runBlocking {
        coros.begin(CorosRegion.US)
        val state = keys.pendingCorosSignIn()!!.state
        now += PendingCorosSignIn.LIFETIME_MS + 1
        repeat(2) {
            coros.answer("fudai://ai-sign-in/coros?code=abc&state=$state")
            assertEquals(CorosProblem.SIGN_IN, settled().problem)
        }
        assertEquals(1, sent.size)
        assertNull(keys.corosSession())
    }

    @Test
    fun `saying no, or leaving the browser, is not an error`() = runBlocking {
        coros.begin(CorosRegion.US)
        coros.cameBack()
        assertEquals(Coros.SignInStep.NONE, coros.state.value.step)
        assertNull(coros.state.value.problem)
        coros.answer("fudai://ai-sign-in/coros?error=access_denied&state=${keys.pendingCorosSignIn()!!.state}")
        assertNull(settled().problem)
        assertEquals(Coros.Connection.OFF, coros.state.value.connection)
        assertNull(keys.pendingCorosSignIn())
    }

    @Test
    fun `other links are left to the other sign-ins`() {
        for (link in listOf(null, "fudai://ai-sign-in/openrouter?code=a&state=b", "fudai://ai-sign-in/coros/more?code=a", "https://www.fud-ai.app/ai-sign-in/coros?code=a")) {
            assertFalse("$link", coros.answer(link))
        }
    }

    @Test
    fun `a redirect isn't followed`() = runBlocking {
        signedIn()
        workouts = { Reply(307, "", location = "https://example.com/mcp") }
        assertEquals(CorosProblem.UNEXPECTED, syncNow().problem)
        assertTrue(sent.all { it.request.url.host == "mcpeu.coros.com" })
        assertEquals(1, sent.size)
    }

    // Tokens

    @Test
    fun `a token about to end is renewed once for everyone, and both new ones are saved before use`() = runBlocking {
        signedIn(expiresIn = Coros.RENEW_EARLY_MS - 1)
        oauth = { Reply(200, """{"access_token":"a1","refresh_token":"r1","expires_in":100000}""") }
        workouts = {
            assertEquals("a1" to "r1", keys.corosSession()!!.run { accessToken to refreshToken })
            assertEquals("Bearer a1", it.request.header("Authorization"))
            tool("null")
        }
        assertNull(syncNow().problem)
        val refresh = sent.single { it.path == "/oauth2/token" }
        assertEquals("refresh_token" to "r0", refresh.form.queryParameter("grant_type") to refresh.form.queryParameter("refresh_token"))
        assertEquals("s1", keys.corosSession()!!.id)
    }

    @Test
    fun `a refused token is renewed once, then the sync gives up without signing out`() = runBlocking {
        signedIn()
        workouts = { if (it.request.header("Authorization") == "Bearer a0") Reply(401, "") else tool("null") }
        assertNull(syncNow().problem)
        assertEquals(1, sent.count { it.path == "/oauth2/token" })

        sent.clear()
        workouts = { tool("Client authentication credentials missing, expired, or identity mismatched") }
        assertEquals(CorosProblem.REFUSED, syncNow().problem)
        assertEquals(listOf("/mcp", "/oauth2/token", "/mcp"), sent.map { it.path })
        assertEquals(false, keys.corosSession()!!.ended)
    }

    @Test
    fun `only invalid_grant ends the sign-in, and the workouts stay`() = runBlocking {
        save("1", today)
        signedIn(expiresIn = -1)
        for (reply in listOf(Reply(500, ""), Reply(400, """{"error":"invalid_request"}"""), Reply(429, ""))) {
            oauth = { reply }
            syncNow()
            assertEquals(Coros.Connection.ON, coros.state.value.connection)
        }
        oauth = { Reply(400, """{"error":"invalid_grant"}""") }
        syncNow()
        assertEquals(Coros.Connection.ENDED, coros.state.value.connection)
        assertEquals(setOf("1"), saved())
        sent.clear()
        now += 2 * Coros.AUTOMATIC_EVERY_MS
        assertFalse(coros.syncIfDue())
        assertTrue(sent.isEmpty())
        // Signing in again uses the same region.
        assertTrue(coros.beginAgain()!!.startsWith("https://mcpeu.coros.com/"))
    }

    // Syncing

    @Test
    fun `only the workout list is asked for, over 90 days in windows of 30`() = runBlocking {
        signedIn()
        assertNull(syncNow().problem)
        val call = tools().first()
        assertEquals(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"querySportRecords",""" +
                """"arguments":{"startDate":"20261203","endDate":"20270101","limit":200}}}""",
            call.body
        )
        assertEquals("application/json, text/event-stream", call.request.header("Accept"))
        assertEquals("2025-06-18", call.request.header("MCP-Protocol-Version"))
        val windows = tools().map { it.window }.sortedBy { it.first }
        assertEquals(today.minusDays(90), windows.first().first)
        assertEquals(today.plusDays(1), windows.last().second)
        windows.zipWithNext { a, b -> assertEquals(a.second.plusDays(1), b.first) }
        assertTrue(windows.all { it.first.until(it.second).days < 30 && it.first <= it.second })
    }

    @Test
    fun `later syncs start three days before the last good one`() = runBlocking {
        signedIn()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = Instant.ofEpochMilli(now).minusSeconds(2 * 86_400).toEpochMilli())
        syncNow()
        assertEquals(listOf(today.minusDays(5) to today.plusDays(1)), tools().map { it.window })
        sent.clear()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = Instant.ofEpochMilli(now).minusSeconds(200L * 86_400).toEpochMilli())
        syncNow()
        assertEquals(today.minusDays(90), tools().minOf { it.window.first })
    }

    @Test
    fun `it waits an hour by itself and 30 seconds by hand`() = runBlocking {
        signedIn()
        assertTrue(coros.syncIfDue())
        sent.clear()
        now += Coros.AUTOMATIC_EVERY_MS - 1
        assertFalse(coros.syncIfDue())
        now += 1
        assertTrue(coros.syncIfDue())
        sent.clear()
        now += Coros.BY_HAND_EVERY_MS - 1
        coros.syncNow().join()
        assertTrue(sent.isEmpty())
        now += 1
        coros.syncNow().join()
        assertFalse(sent.isEmpty())
    }

    @Test
    fun `nothing is asked while not connected`() = runBlocking {
        assertFalse(coros.syncIfDue())
        coros.syncNow().join()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a limit stops the sync and the next automatic one is an hour away`() = runBlocking {
        signedIn()
        for (reply in listOf(Reply(429, ""), tool("Daily quota reached"))) {
            sent.clear()
            workouts = { now += 60_000; reply }
            assertEquals(CorosProblem.LIMITED, syncNow().problem)
            assertEquals(1, sent.size)
            assertEquals(now, store.corosSyncTimes.value.lastTry)
            assertNull(store.corosSyncTimes.value.lastSuccess)
            now += Coros.AUTOMATIC_EVERY_MS - 1
            assertFalse(coros.syncIfDue())
        }
    }

    @Test
    fun `a full window is split in two`() = runBlocking {
        signedIn()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = now)
        save("gone", today)
        workouts = { call ->
            val (from, to) = call.window
            if (from < to) tool((1..CorosClient.LIMIT).joinToString("") { run(it, from) })
            else tool(run(from.dayOfYear, from))
        }
        assertNull(syncNow().problem)
        val single = tools().map { it.window }.filter { it.first == it.second }.map { it.first }
        assertEquals((0L..4L).map { today.minusDays(3).plusDays(it) }, single.sorted())
        // The full replies themselves were thrown away, and the halves replaced their days.
        assertEquals(single.map { it.dayOfYear.toString() }.toSet(), saved())
    }

    @Test
    fun `a day that stays full deletes nothing`() = runBlocking {
        signedIn()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = now)
        save("saved", today)
        workouts = { call -> tool((1..CorosClient.LIMIT).joinToString("") { run(it, call.window.first) }) }
        assertNull(syncNow().problem)
        assertTrue("saved" in saved())
    }

    @Test
    fun `a workout deleted in COROS goes away, one from before the window stays`() = runBlocking {
        signedIn()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = now)
        save("deleted", today)
        save("older", today.minusDays(4))
        save("1", today)
        workouts = { tool(run(1, today, minutes = 45) + run(2, today)) }
        assertNull(syncNow().problem)
        assertEquals(setOf("older", "1", "2"), saved())
        assertEquals(45 * 60, store.corosWorkouts.value.single { it.record.id == "1" }.record.durationSeconds)
    }

    @Test
    fun `a reply with an unreadable workout deletes nothing`() = runBlocking {
        signedIn()
        store.corosSyncTimes.value = CorosSyncTimes(lastSuccess = now)
        save("saved", today)
        workouts = { tool(run(1, today) + "2. Outdoor Run — $today\n   Duration: 20:00\n") }
        assertNull(syncNow().problem)
        assertEquals(setOf("saved", "1"), saved())
    }

    @Test
    fun `a reply that can't be used leaves everything as it was`() = runBlocking {
        signedIn()
        save("saved", today)
        val replies = listOf(
            tool("""{"activities":[{"id":1}]}"""), tool("Tool call anomalies detected."), Reply(200, "<html>"), Reply(502, "")
        )
        for (reply in replies) {
            workouts = { reply }
            assertEquals(CorosProblem.UNEXPECTED, syncNow().problem)
        }
        workouts = { throw IOException("offline") }
        assertEquals(CorosProblem.OFFLINE, syncNow().problem)
        assertEquals(setOf("saved"), saved())
        assertNull(store.corosSyncTimes.value.lastSuccess)
    }

    // Disconnecting

    @Test
    fun `disconnecting keeps or removes the workouts and ends the refresh token`() = runBlocking {
        for (remove in listOf(false, true)) {
            sent.clear()
            signedIn()
            save("1", today)
            store.corosSyncTimes.value = CorosSyncTimes(now, now)
            coros.disconnect(removeWorkouts = remove).join()
            assertNull(keys.corosSession())
            assertEquals(if (remove) emptySet<String>() else setOf("1"), saved())
            assertEquals(CorosSyncTimes(), store.corosSyncTimes.value)
            assertEquals(Coros.Connection.OFF, coros.state.value.connection)
            wait { sent.isNotEmpty() }
            assertEquals("https://mcpeu.coros.com/oauth2/revoke", sent.single().request.url.toString())
            assertEquals("r0", sent.single().form.queryParameter("token"))
        }
    }

    @Test
    fun `a sync that is under way saves nothing after a disconnect`() = runBlocking {
        signedIn()
        workouts = {
            runBlocking { coros.disconnect(removeWorkouts = true).join() }
            tool(run(1, today))
        }
        syncNow()
        assertEquals(emptySet<String>(), saved())
        assertEquals(CorosSyncTimes(), store.corosSyncTimes.value)
        assertEquals(Coros.State(Coros.Connection.OFF), coros.state.value)
    }

    @Test
    fun `tokens that arrive after a disconnect are given back`() = runBlocking {
        signedIn(expiresIn = -1)
        oauth = {
            if (it.path == "/oauth2/token") runBlocking { coros.disconnect(removeWorkouts = false).join() }
            Reply(200, """{"access_token":"a1","refresh_token":"r1"}""")
        }
        syncNow()
        assertNull(keys.corosSession())
        wait { sent.count { it.path == "/oauth2/revoke" } == 2 }
        assertEquals(setOf("r0", "r1"), sent.filter { it.path == "/oauth2/revoke" }.map { it.form.queryParameter("token") }.toSet())
        assertTrue(tools().isEmpty())
    }

    @Test
    fun `syncs asked for at the same time run once`() = runBlocking {
        signedIn()
        (1..8).map { async(Dispatchers.IO) { coros.syncIfDue() } }.awaitAll()
        assertEquals(tools().map { it.window }.distinct(), tools().map { it.window })
    }

    // Secrets

    @Test
    fun `tokens stay out of texts and backups`() = runBlocking {
        val session = signedIn()
        coros.begin(CorosRegion.US)
        val pending = keys.pendingCorosSignIn()!!
        for (secret in listOf("a0", "r0", "client-1")) assertFalse(secret in session.toString())
        assertFalse(pending.verifier in pending.toString())
        assertNotEquals(pending.state, pending.verifier)
        assertTrue(CloudBackupPolicy.excludedKeys.containsAll(listOf("corosWorkoutsV1", "corosSyncTimes")))
    }
}
