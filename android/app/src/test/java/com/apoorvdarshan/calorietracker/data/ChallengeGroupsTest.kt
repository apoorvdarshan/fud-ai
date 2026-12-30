package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePoints
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeProfileValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeApi
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupsError
import java.io.File
import java.time.LocalDate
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Private groups against a server on this machine that answers as shared/challenge/GROUPS.md says. */
class ChallengeGroupsTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokens = object : WeeklyChallengeTokens {
        var token: String? = "sample"
        override fun weeklyChallengeBearerToken() = token
        override fun setWeeklyChallengeBearerToken(token: String) { this.token = token }
        override fun clearWeeklyChallengeBearerToken() { token = null }
    }
    private val data by lazy {
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "challenge.preferences_pb") })
    }
    private val store by lazy { WeeklyChallengeStore(data) }
    private val repository by lazy {
        WeeklyChallengeRepository(
            tokens, WeeklyChallengeApi(server.url("/api").toString().removeSuffix("/"), OkHttpClient()), store
        )
    }
    private val week = "2026-12-28"
    private var failure: Pair<Int, String>? = null

    private fun group(id: String = "g1", name: String = "Family", code: String = "ABCDEFGHJK", members: Int = 2) =
        """{"groupId":"$id","name":"$name","code":"$code","memberCount":$members,"isOwner":true,"joinedAt":"2026-12-30T18:00:00.000Z","viewerRank":1}"""

    private fun board(weekStart: String?) = """{"group":${group()},"weekStart":"$weekStart","updatedAt":"","members":[
        {"participantId":"me","displayName":"Asha","isViewer":true,"isOwner":true,"rank":1,"totalPoints":412,
         "points":{"activity":100,"nutrition":160,"consistency":80,"hydration":72},"days":{"activity":4,"nutrition":4,"consistency":4,"hydration":5}},
        {"participantId":"p2","displayName":"Ben","isViewer":false,"isOwner":false,"rank":null,"totalPoints":0,
         "points":{"activity":0,"nutrition":0,"consistency":0,"hydration":0},"days":{"activity":0,"nutrition":0,"consistency":0,"hydration":0}}]}"""

    private fun profile(public: Boolean) =
        """{"participantId":"me","displayName":"Asha","socialPlatform":null,"socialHandle":null,"createdAt":"","updatedAt":"","publicLeaderboard":$public}"""

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                failure?.let { (status, code) ->
                    return MockResponse().setResponseCode(status).setBody("""{"error":{"code":"$code","message":"no"}}""")
                }
                val path = request.requestUrl!!.encodedPath.removePrefix("/api")
                val body = request.body.clone().readUtf8()
                fun json(text: String, status: Int = 200) = MockResponse().setResponseCode(status).setBody(text)
                return when ("${request.method} $path") {
                    "PUT /weekly-score" -> json("""{"score":$body}""")
                    "POST /profile" -> json("""{"participantId":"me","bearerToken":"new","profile":${profile("\"publicLeaderboard\":true" in body)}}""", 201)
                    "PATCH /profile" -> json("""{"profile":${profile("\"publicLeaderboard\":true" in body)}}""")
                    "DELETE /profile" -> json("""{"deleted":true}""")
                    "GET /groups" -> json("""{"groups":[${group()}]}""")
                    "POST /groups" -> json("""{"group":${group("g2", "Friends", members = 1)}}""", 201)
                    "POST /groups/preview" -> json("""{"name":"Family","memberCount":2,"alreadyMember":false}""")
                    "POST /groups/join" -> json("""{"group":${group()}}""")
                    "PATCH /groups/g1" -> json("""{"group":${group(name = "Home")}}""")
                    "POST /groups/g1/code" -> json("""{"group":${group(code = "ZZZZZZZZZZ")}}""")
                    "DELETE /groups/g1", "DELETE /groups/g1/members/me", "DELETE /groups/g1/members/p2" ->
                        MockResponse().setResponseCode(204)
                    "GET /groups/g1/leaderboard" -> json(board(request.requestUrl!!.queryParameter("weekStart")))
                    else -> MockResponse().setResponseCode(404).setBody("""{"error":{"code":"not_found"}}""")
                }
            }
        }
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
        scope.cancel()
    }

    private suspend fun signedUp(public: Boolean = false) = store.update {
        it.copy(profile = WeeklyChallengePublicProfile("me", "Asha", createdAt = "2026-12-01T10:00:00Z", publicLeaderboard = public))
    }

    private fun requests(): List<RecordedRequest> =
        generateSequence { server.takeRequest(50, TimeUnit.MILLISECONDS) }.toList()

    private fun List<RecordedRequest>.lines() = map { "${it.method} ${it.path!!.removePrefix("/api")}" }

    private fun totals(foodDays: Int) = WeeklyChallengeAggregate.empty(LocalDate.parse(week)).copy(
        consistencyDays = foodDays, overallPoints = foodDays, points = WeeklyChallengePoints(consistency = foodDays * 20)
    )

    private fun <T> WeeklyChallengeResult<T>.value(): T = (this as WeeklyChallengeResult.Success).value

    @Test
    fun someoneWhoOnlyUsesGroupsSendsTheirWeekBeforeTheListIsRead() = runBlocking {
        signedUp(public = false)
        repository.refreshGroups(totals(3), week).value()
        assertEquals(listOf("PUT /weekly-score", "GET /groups"), requests().also { all ->
            assertTrue(all.all { it.getHeader("Authorization") == "Bearer sample" })
        }.lines())
        // And with the page closed.
        repository.sendIfChanged(totals(4), WeeklyChallengeAggregate.empty(LocalDate.parse("2026-12-21")))
        assertEquals(listOf("PUT /weekly-score"), requests().lines())
        assertEquals("Family", store.snapshot().groups.single().name)
        assertEquals(week, store.snapshot().groupsWeek)
    }

    @Test
    fun theListIsReadEvenWhenTheScoreIsRefused() = runBlocking {
        signedUp()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.method == "PUT") MockResponse().setResponseCode(400).setBody("""{"error":{"code":"validation_error"}}""")
                else MockResponse().setBody("""{"groups":[${group()}]}""")
        }
        assertTrue(repository.refreshGroups(totals(3), week) is WeeklyChallengeResult.Success)
        assertNotNull(store.snapshot().pendingAggregate)
    }

    @Test
    fun everyRequestIsTheOneInTheContractAndItsAnswerIsKept() = runBlocking {
        signedUp()
        assertEquals("Friends", repository.createGroup("Friends").value().name)
        assertEquals(2, repository.previewGroup("ABCDEFGHJK").value().memberCount)
        repository.joinGroup("ABCDEFGHJK").value()
        assertEquals(listOf("g2", "g1"), store.snapshot().groups.map { it.groupId })
        repository.renameGroup("g1", "Home").value()
        assertEquals("Home", store.snapshot().groups.last().name)
        repository.newGroupCode("g1").value()
        assertEquals("ZZZZZZZZZZ", store.snapshot().groups.last().code)
        val members = repository.refreshGroupBoard("g1", week).value().members
        assertEquals(listOf(1, null), members.map { it.rank })
        assertEquals(160, members.first().points.nutrition)
        repository.removeGroupMember("g1", "p2").value()
        assertEquals(listOf("me"), store.snapshot().groupBoard("g1", week)!!.members.map { it.participantId })
        assertEquals(1, store.snapshot().groups.last().memberCount)
        repository.leaveGroup("g1").value()
        assertEquals(listOf("g2"), store.snapshot().groups.map { it.groupId })
        assertNull(store.snapshot().groupBoard("g1", week))
        repository.joinGroup("ABCDEFGHJK").value()
        repository.deleteGroup("g1").value()
        assertEquals(listOf("g2"), store.snapshot().groups.map { it.groupId })

        val sent = requests()
        assertEquals(
            listOf(
                "POST /groups", "POST /groups/preview", "POST /groups/join", "PATCH /groups/g1", "POST /groups/g1/code",
                "GET /groups/g1/leaderboard?weekStart=$week", "DELETE /groups/g1/members/p2",
                "DELETE /groups/g1/members/me", "POST /groups/join", "DELETE /groups/g1"
            ),
            sent.lines()
        )
        assertEquals("""{"name":"Friends"}""", sent[0].body.readUtf8())
        assertEquals("""{"code":"ABCDEFGHJK"}""", sent[1].body.readUtf8())
    }

    @Test
    fun everyErrorCodeHasItsOwnMessageAndOnlyAnExpiredSessionEndsTheProfile() = runBlocking {
        signedUp()
        val expected = mapOf(
            (404 to "group_not_found") to ChallengeGroupsError.GONE,
            (404 to "invalid_code") to ChallengeGroupsError.CODE,
            (409 to "group_full") to ChallengeGroupsError.FULL,
            (409 to "too_many_groups") to ChallengeGroupsError.TOO_MANY,
            (403 to "not_group_owner") to ChallengeGroupsError.NOT_OWNER,
            (404 to "member_not_found") to ChallengeGroupsError.MEMBER_GONE,
            (429 to "rate_limited") to ChallengeGroupsError.BUSY,
            (500 to "internal_error") to ChallengeGroupsError.SERVER,
            (401 to "unauthorized") to ChallengeGroupsError.SESSION
        )
        for ((answer, error) in expected) {
            assertNotNull("${answer.second} came after the profile was gone", store.snapshot().profile)
            failure = answer
            assertEquals(error, ChallengeGroupsError.of(repository.joinGroup("ABCDEFGHJK") as WeeklyChallengeResult.Failure))
        }
        assertNull(store.snapshot().profile)
        assertNull(tokens.token)
    }

    @Test
    fun offlineKeepsTheSavedCopy() = runBlocking {
        signedUp()
        repository.refreshGroups(null, week).value()
        repository.refreshGroupBoard("g1", week).value()
        server.shutdown()
        val offline = repository.refreshGroupBoard("g1", week) as WeeklyChallengeResult.Failure
        assertEquals(ChallengeGroupsError.OFFLINE, ChallengeGroupsError.of(offline))
        assertEquals(2, store.snapshot().groupBoard("g1", week)!!.members.size)
    }

    @Test
    fun aGroupThatIsGoneIsForgotten() = runBlocking {
        signedUp()
        repository.refreshGroups(null, week).value()
        repository.refreshGroupBoard("g1", week).value()
        failure = 404 to "group_not_found"
        repository.refreshGroupBoard("g1", week)
        assertEquals(emptyList<String>(), store.snapshot().groups.map { it.groupId })
        assertNull(store.snapshot().groupBoard("g1", week))
    }

    @Test
    fun deletingTheProfileClearsGroupsEvenWhenTheServerIsDown() = runBlocking {
        for (status in listOf(null, 500 to "internal_error")) {
            tokens.token = "sample"
            failure = null
            store.replace()
            signedUp()
            repository.refreshGroups(null, week).value()
            repository.refreshGroupBoard("g1", week).value()
            failure = status
            repository.leaveAndDelete()
            val left = store.snapshot()
            assertEquals(WeeklyChallengeStoredState(pendingRemoteDeletion = status != null), left)
        }
    }

    @Test
    fun aRestoredPhoneWithoutItsSignInStartsWithoutGroups() = runBlocking {
        signedUp()
        repository.refreshGroups(null, week).value()
        tokens.token = null
        repository.clearStaleSessionIfNeeded()
        assertEquals(WeeklyChallengeStoredState(), store.snapshot())
    }

    @Test
    fun whatAnOlderVersionSavedStillLoads() = runBlocking {
        data.edit {
            it[stringPreferencesKey("weeklyChallengeStateV1")] =
                """{"profile":{"participantId":"me","displayName":"Asha"},"blockedParticipants":{"p9":"Zed"},"pointsExplained":true}"""
        }
        val loaded = store.snapshot()
        assertEquals("Asha", loaded.profile?.displayName)
        assertTrue("everyone from before groups is public", loaded.profile!!.publicLeaderboard)
        assertEquals(mapOf("p9" to "Zed"), loaded.blockedParticipants)
        assertNull(loaded.groupsWeek)
    }

    @Test
    fun onlyTwoWeeksOfAGroupAreKept() = runBlocking {
        signedUp()
        for (start in listOf("2026-12-14", "2026-12-21", "2026-12-28")) repository.refreshGroupBoard("g1", start).value()
        assertEquals(setOf("g1|2026-12-21", "g1|2026-12-28"), store.snapshot().groupBoards.keys)
    }

    @Test
    fun theChoiceToBePublicIsSentAndSavedRankingsGoWhenItChanges() = runBlocking {
        val request = WeeklyChallengeProfileValidator.createRequest("Asha", null, "", true, true, publicLeaderboard = false)!!
        assertFalse(repository.createProfile(request, totals(0)).value().publicLeaderboard)
        assertTrue("\"publicLeaderboard\":false" in requests().first().body.readUtf8())
        store.update {
            it.copy(lastRefreshEpochMillis = mapOf(WeeklyChallengeStoredState.cacheKey(WeeklyChallengeCategory.OVERALL, week) to 1L))
        }
        repository.updateProfile(WeeklyChallengeProfileValidator.request("Asha", null, "", publicLeaderboard = true)!!).value()
        assertTrue(store.snapshot().profile!!.publicLeaderboard)
        assertEquals(emptyMap<String, Long>(), store.snapshot().lastRefreshEpochMillis)
        // Without a choice the field isn't sent, which leaves it as it is.
        repository.updateProfile(WeeklyChallengeProfileValidator.request("Asha", null, "")!!)
        assertFalse("publicLeaderboard" in requests().last().body.readUtf8())
    }
}
