package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePoints
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeApi
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The totals sent without the Challenge page open, against a server on this machine. */
class WeeklyChallengeSendingTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokens = object : WeeklyChallengeTokens {
        var token: String? = "sample"
        override fun weeklyChallengeBearerToken() = token
        override fun setWeeklyChallengeBearerToken(token: String) { this.token = token }
        override fun clearWeeklyChallengeBearerToken() { token = null }
    }
    private lateinit var store: WeeklyChallengeStore
    private lateinit var repository: WeeklyChallengeRepository
    private var status = 200
    private var scoring = "\"scoring\":\"points\","

    private val utc: ZoneId = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 8, 24)
    private val lastMonday = monday.minusWeeks(1)
    private val minute = 60_000L

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                status != 200 -> MockResponse().setResponseCode(status).setBody("""{"error":{"code":"server_error","message":"no"}}""")
                request.path.orEmpty().endsWith("/weekly-score") -> MockResponse().setBody("""{"score":${request.body.clone().readUtf8()}}""")
                request.method == "DELETE" -> MockResponse().setBody("""{"deleted":true}""")
                else -> MockResponse().setBody("""{$scoring"weekStart":"$monday","category":"overall","updatedAt":"","rankings":[]}""")
            }
        }
        server.start()
        store = WeeklyChallengeStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "challenge.preferences_pb") }))
        repository = newRepository()
    }

    @After
    fun stop() {
        server.shutdown()
        scope.cancel()
    }

    /** As after the app was closed and opened again. */
    private fun newRepository() = WeeklyChallengeRepository(
        tokens, WeeklyChallengeApi(server.url("/api").toString().removeSuffix("/"), OkHttpClient()), store
    )

    private suspend fun join(createdAt: String = "2026-08-01T10:00:00Z") = store.update {
        it.copy(profile = WeeklyChallengePublicProfile("sample", "Sample", createdAt = createdAt))
    }

    private fun score(week: LocalDate, days: Int) = WeeklyChallengeAggregate.empty(week).copy(
        consistencyDays = days, overallPoints = days, points = WeeklyChallengePoints(consistency = days * 20)
    )

    /** The bodies sent since the last call, as "week: food days". */
    private fun sent(): List<String> = generateSequence { server.takeRequest(50, TimeUnit.MILLISECONDS) }.map {
        val body = it.body.readUtf8()
        assertEquals("PUT", it.method)
        assertTrue(body, "\"points\":{" in body)
        "${body.substringAfter("weekStart\":\"").take(10)}: ${body.substringAfter("consistencyDays\":").first()}"
    }.toList()

    @Test
    fun nothingIsSentWithoutJoiningOrWhileLeaving() = runBlocking {
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 5), utc)
        join()
        store.update { it.copy(pendingRemoteDeletion = true) }
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 5), utc)
        store.update { it.copy(pendingRemoteDeletion = false) }
        tokens.token = null
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 5), utc)
        assertEquals(emptyList<String>(), sent())
    }

    @Test
    fun onlyChangedTotalsAreSentAndNotEveryMinute() = runBlocking {
        join()
        store.update { it.copy(finalWeek = "$lastMonday") }
        repository.sendIfChanged(score(monday, 0), score(lastMonday, 0), utc, now = 0)
        assertEquals("nothing logged yet", emptyList<String>(), sent())
        repository.sendIfChanged(score(monday, 1), score(lastMonday, 0), utc, now = minute)
        assertEquals(listOf("$monday: 1"), sent())
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 0), utc, now = 2 * minute)
        assertEquals("too soon", emptyList<String>(), sent())
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 0), utc, now = 10 * minute)
        assertEquals(listOf("$monday: 2"), sent())
        // The same again, also after a restart.
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 0), utc, now = 20 * minute)
        newRepository().sendIfChanged(score(monday, 2), score(lastMonday, 0), utc, now = 30 * minute)
        assertEquals(emptyList<String>(), sent())
    }

    @Test
    fun whatThePageSentIsNotSentAgain() = runBlocking {
        join()
        store.update { it.copy(finalWeek = "$lastMonday") }
        repository.queueLatestAggregate(score(monday, 3))
        assertEquals(listOf("$monday: 3"), sent())
        repository.sendIfChanged(score(monday, 3), score(lastMonday, 0), utc)
        assertEquals(emptyList<String>(), sent())
    }

    @Test
    fun lastWeeksFinalTotalsAreSentOnce() = runBlocking {
        join()
        repository.queueLatestAggregate(score(lastMonday, 5))
        assertEquals(listOf("$lastMonday: 5"), sent())
        repository.sendIfChanged(score(monday, 0), score(lastMonday, 7), utc, now = 0)
        assertEquals(listOf("$lastMonday: 7"), sent())
        // Editing last week later changes nothing any more.
        newRepository().sendIfChanged(score(monday, 1), score(lastMonday, 6), utc, now = 10 * minute)
        assertEquals(listOf("$monday: 1"), sent())
    }

    @Test
    fun lastWeekStaysUntouchedWhenItWasAlreadyRightOrBeforeJoining() = runBlocking {
        join(createdAt = "2026-08-25T10:00:00Z")
        repository.sendIfChanged(score(monday, 2), score(lastMonday, 7), utc)
        assertEquals("joined this week", listOf("$monday: 2"), sent())

        store.replace()
        join()
        repository.queueLatestAggregate(score(lastMonday, 7))
        assertEquals(listOf("$lastMonday: 7"), sent())
        newRepository().sendIfChanged(score(monday, 0), score(lastMonday, 7), utc)
        assertEquals("already sent", emptyList<String>(), sent())
    }

    @Test
    fun aFailureIsQuietAndTriedAgain() = runBlocking {
        join()
        status = 500
        repository.sendIfChanged(score(monday, 1), score(lastMonday, 4), utc, now = 0)
        assertEquals(listOf("$lastMonday: 4"), sent())
        status = 200
        repository.sendIfChanged(score(monday, 1), score(lastMonday, 4), utc, now = 10 * minute)
        assertEquals(listOf("$lastMonday: 4", "$monday: 1"), sent())
    }

    @Test
    fun leavingForgetsWhatWasSentAndTheHealthSwitch() = runBlocking {
        join()
        repository.setCountHealthWorkouts(true)
        repository.queueLatestAggregate(score(monday, 3))
        assertTrue(repository.leaveAndDelete() is WeeklyChallengeResult.Success)
        assertEquals(WeeklyChallengeStoredState(), store.snapshot())
        assertFalse(repository.wantsQuietSend())
    }

    @Test
    fun aBoardThatCountsDaysIsRefused() = runBlocking {
        join()
        val ask = suspend { repository.refresh(WeeklyChallengeCategory.OVERALL, "$monday", null) }
        assertTrue(ask() is WeeklyChallengeResult.Success)
        assertEquals("points", server.takeRequest().requestUrl?.queryParameter("scoring"))
        scoring = ""
        assertTrue(ask() is WeeklyChallengeResult.Failure)
    }
}
