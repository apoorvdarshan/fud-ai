package com.apoorvdarshan.calorietracker.ui.progress

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeRepository
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeStore
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeTokens
import com.apoorvdarshan.calorietracker.models.ChallengeGroupInvite
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeApi
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What the Groups side does with taps, invite links and refusals. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeGroupsViewModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokens = object : WeeklyChallengeTokens {
        @Volatile var token: String? = "sample"
        override fun weeklyChallengeBearerToken() = token
        override fun setWeeklyChallengeBearerToken(token: String) { this.token = token }
        override fun clearWeeklyChallengeBearerToken() { token = null }
    }
    private val store by lazy {
        WeeklyChallengeStore(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "groups.preferences_pb") })
        )
    }
    private val vm by lazy {
        ChallengeGroupsViewModel(
            WeeklyChallengeRepository(
                tokens, WeeklyChallengeApi(server.url("/api").toString().removeSuffix("/"), OkHttpClient()), store
            )
        ) { null }
    }
    private val asked = CopyOnWriteArrayList<String>()

    /** Answers by "METHOD path"; anything else is an empty list. */
    private val answers = mutableMapOf<String, Pair<Int, String>>()

    private val week = WeeklyChallengeWeek.startFor(LocalDate.now()).toString()
    private val family =
        """{"groupId":"g1","name":"Family","code":"ABCDEFGHJK","memberCount":2,"isOwner":false,"joinedAt":"","viewerRank":1}"""

    @Before
    fun start() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        answers["GET /groups"] = 200 to """{"groups":[$family]}"""
        answers["GET /groups/g1/leaderboard"] = 200 to """{"group":$family,"weekStart":"$week","updatedAt":"","members":[]}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val line = "${request.method} ${request.requestUrl!!.encodedPath.removePrefix("/api")}"
                asked += line
                val (status, body) = synchronized(answers) { answers[line] } ?: (404 to refusal("not_found"))
                return MockResponse().setResponseCode(status).setBody(body)
            }
        }
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun refusal(code: String) = """{"error":{"code":"$code","message":"no"}}"""

    private suspend fun signUp() = store.update {
        it.copy(profile = WeeklyChallengePublicProfile("me", "Asha", publicLeaderboard = false))
    }

    private suspend fun await(condition: (ChallengeGroupsUiState) -> Boolean) =
        withTimeout(5_000) { vm.ui.first(condition) }

    @Test
    fun anInviteWaitsForTheSignUpAndIsJoinedOnlyAfterItsGroupWasShown() = runBlocking {
        answers["POST /groups/preview"] = 200 to """{"name":"Family","memberCount":1,"alreadyMember":false}"""
        answers["POST /groups/join"] = 200 to """{"group":$family}"""
        await { it.loaded }
        vm.show(ChallengeGroupDialog.Join("ABCDEFGHJK"))
        assertEquals(emptyList<String>(), asked.toList())

        signUp()
        assertEquals("Family", await { it.preview != null }.preview!!.second.name)
        assertEquals(listOf("POST /groups/preview"), asked.toList())

        vm.join()
        val joined = await { it.dialog == null && it.openGroup != null }
        assertEquals("g1", joined.openGroupId)
        assertTrue("POST /groups/join" in asked)
    }

    @Test
    fun aCodeThatCantBeOneIsNotSentAndChangingItClearsTheMessage() = runBlocking {
        signUp()
        await { it.isJoined }
        vm.show(ChallengeGroupDialog.Join(""))
        vm.preview("ABC")
        assertEquals(ChallengeGroupsError.CODE_SHAPE, vm.ui.value.dialogError)
        assertEquals(emptyList<String>(), asked.toList())
        vm.edited()
        assertNull(vm.ui.value.dialogError)

        answers["POST /groups/preview"] = 404 to refusal("invalid_code")
        vm.preview(ChallengeGroupInvite.shown("ABCDEFGHJK"))
        await { it.dialogError == ChallengeGroupsError.CODE }
        assertEquals("the dialog stays open", ChallengeGroupDialog.Join(""), vm.ui.value.dialog)
    }

    @Test
    fun aNameTheServerRefusesIsExplainedInTheDialog() = runBlocking {
        signUp()
        await { it.isJoined }
        answers["POST /groups"] = 400 to refusal("validation_error")
        vm.show(ChallengeGroupDialog.Create)
        vm.create("www.example.com")
        await { it.dialogError == ChallengeGroupsError.NAME }
        assertEquals(ChallengeGroupDialog.Create, vm.ui.value.dialog)
        assertEquals(listOf("POST /groups"), asked.toList())
    }

    @Test
    fun beingRemovedFromTheOpenGroupLeadsBackToTheListWithTheReason() = runBlocking {
        signUp()
        await { it.isJoined }
        vm.setVisible(true)
        await { it.groups.isNotEmpty() && !it.isRefreshing }
        vm.openGroup("g1")
        await { it.board != null && !it.isRefreshing }

        synchronized(answers) {
            answers["GET /groups"] = 200 to """{"groups":[]}"""
            answers["GET /groups/g1/leaderboard"] = 404 to refusal("group_not_found")
        }
        vm.showLastWeek(true)
        val after = await { it.error == ChallengeGroupsError.GONE && !it.isRefreshing }
        assertNull(after.openGroup)
        assertEquals(0, after.groups.size)
    }

    @Test
    fun leavingAGroupThatIsAlreadyGoneIsDone() = runBlocking {
        signUp()
        vm.setVisible(true)
        val group = await { it.groups.isNotEmpty() && !it.isRefreshing }.groups.single()
        answers["DELETE /groups/g1/members/me"] = 404 to refusal("group_not_found")
        vm.show(ChallengeGroupDialog.Leave(group))
        vm.confirm(ChallengeGroupDialog.Leave(group))
        val after = await { it.dialog == null && it.groups.isEmpty() }
        assertNull(after.error)
        assertNull(after.dialogError)
    }
}
