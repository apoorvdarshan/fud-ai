package com.apoorvdarshan.calorietracker.services.coros

import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.services.signin.Pkce
import com.apoorvdarshan.calorietracker.services.signin.SignInAnswer
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Settings → COROS (#878): signs in to the person's COROS account and copies their workouts to this
 * phone. Follows shared/coros/README.md. Nothing is asked of COROS while it is not connected.
 */
class Coros(
    keyStore: () -> KeyStore,
    private val store: CorosStore,
    private val client: CorosClient,
    /** Outlives the screen that asked, so tokens COROS just replaced can't be lost. Off the main thread. */
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) {
    enum class Connection { UNKNOWN, OFF, ON, ENDED }

    enum class SignInStep { NONE, OPENING, IN_BROWSER, FINISHING }

    data class State(
        /** [Connection.UNKNOWN] until the encrypted key file was read. */
        val connection: Connection = Connection.UNKNOWN,
        val step: SignInStep = SignInStep.NONE,
        val isSyncing: Boolean = false,
        /** Why the last sign-in or sync didn't work out. */
        val problem: CorosProblem? = null
    ) {
        val isSigningIn: Boolean get() = step == SignInStep.OPENING || step == SignInStep.FINISHING
    }

    private val keys by lazy(keyStore)
    private val refreshing = Mutex()
    private val syncing = Mutex()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val workouts = store.corosWorkouts
    val syncTimes = store.corosSyncTimes

    /** Reads the saved sign-in, for a screen that shows it. */
    fun load() {
        if (_state.value.connection == Connection.UNKNOWN) scope.launch { showConnection() }
    }

    /** Whether COROS is connected, also when no screen asked before. */
    suspend fun isConnected(): Boolean = scope.async { keys.corosSession() != null }.await()

    private fun showConnection() {
        val session = keys.corosSession()
        _state.update {
            it.copy(connection = if (session == null) Connection.OFF else if (session.ended) Connection.ENDED else Connection.ON)
        }
    }

    // Signing in

    /** Starts a sign-in and returns the page to open in a Custom Tab, or null when it can't. */
    suspend fun begin(region: CorosRegion): String? = scope.async {
        _state.update { it.copy(step = SignInStep.OPENING, problem = null) }
        try {
            val pending = PendingCorosSignIn.start(region, client.register(region), now())
            if (!keys.savePendingCorosSignIn(pending)) throw CorosException(CorosProblem.SIGN_IN)
            _state.update { it.copy(step = SignInStep.IN_BROWSER) }
            client.signInUrl(pending)
        } catch (e: CorosException) {
            _state.update { it.copy(step = SignInStep.NONE, problem = e.problem) }
            null
        }
    }.await()

    /** [begin] in the region of the sign-in that ended. */
    suspend fun beginAgain(): String? = scope.async { keys.corosSession()?.region }.await()?.let { begin(it) }

    /** No browser could be opened. */
    fun browserMissing() {
        _state.update { it.copy(step = SignInStep.NONE, problem = CorosProblem.SIGN_IN) }
        scope.launch { keys.clearPendingCorosSignIn() }
    }

    /** The app is in front again without an answer. If the person finishes in the browser after all, it still counts. */
    fun cameBack() = _state.update { if (it.step == SignInStep.IN_BROWSER) it.copy(step = SignInStep.NONE) else it }

    /** Handles `fudai://ai-sign-in/coros?code=…&state=…`, also in a new process. False for any other link. */
    fun answer(link: String?): Boolean {
        val answer = SignInAnswer.parse(link)?.takeIf { it.path == RETURN_PATH } ?: return false
        _state.update { it.copy(step = SignInStep.FINISHING, problem = null) }
        scope.launch {
            var connected = false
            val problem = try {
                connected = finish(answer)
                null
            } catch (e: CorosException) {
                e.problem
            }
            showConnection()
            _state.update { it.copy(step = SignInStep.NONE, problem = problem) }
            if (connected) syncing.withLock { sync() }
        }
        return true
    }

    /** False when the person said no on COROS's page. */
    private suspend fun finish(answer: SignInAnswer): Boolean {
        val pending = keys.pendingCorosSignIn() ?: throw CorosException(CorosProblem.SIGN_IN)
        val matches = answer.state?.let { Pkce.same(it, pending.state) } ?: (answer.code == null)
        // Someone else's answer: the real one can still arrive.
        if (!matches) throw CorosException(CorosProblem.SIGN_IN)
        // Used once, whatever happens next.
        keys.clearPendingCorosSignIn()
        if (answer.error == "access_denied") return false
        if (answer.code == null || !pending.isValid(now())) throw CorosException(CorosProblem.SIGN_IN)
        if (!keys.saveCorosSession(client.session(answer.code, pending))) throw CorosException(CorosProblem.SIGN_IN)
        // It may be another account, so the first sync covers the whole 90 days again.
        store.updateCorosSyncTimes { CorosSyncTimes() }
        return true
    }

    /** Forgets a sign-in nobody came back from. Runs after the app has started. */
    fun dropOldAttempt() {
        if (keys.pendingCorosSignIn()?.isValid(now()) == false) keys.clearPendingCorosSignIn()
    }

    /** Signs out on this phone, also without a connection, and tells COROS in the background. */
    fun disconnect(removeWorkouts: Boolean): Job = scope.launch {
        // First, because a sync that is under way saves nothing more once its sign-in is gone.
        val session = keys.removeCorosSession()
        if (removeWorkouts) store.updateCorosWorkouts { emptyList() }
        store.updateCorosSyncTimes { CorosSyncTimes() }
        _state.update { State(Connection.OFF) }
        if (session != null && !session.ended) scope.launch { client.revoke(session) }
    }

    // Syncing

    /** The app opened or came back to the front. Returns whether new workouts may have come in. */
    suspend fun syncIfDue(): Boolean = scope.async { isDue(AUTOMATIC_EVERY_MS) && trySync() }.await()

    fun syncNow(): Job = scope.launch { if (isDue(BY_HAND_EVERY_MS)) trySync() }

    /** A last try in the future means the clock was set back. */
    private suspend fun isDue(every: Long): Boolean =
        keys.corosSession()?.ended == false && store.corosSyncTimes.first().lastTry.let { it == null || now() - it !in 0 until every }

    private suspend fun trySync(): Boolean {
        if (!syncing.tryLock()) return false
        return try {
            sync()
        } finally {
            syncing.unlock()
        }
    }

    /** Caller holds [syncing]. */
    private suspend fun sync(): Boolean {
        val signIn = keys.corosSession()?.takeIf { !it.ended }?.id ?: return false
        _state.update { it.copy(isSyncing = true, problem = null) }
        val started = now()
        val problem = try {
            val times = store.corosSyncTimes.first()
            saveTimes(signIn) { it.copy(lastTry = started) }
            for ((from, to) in windows(times.lastSuccess)) copyWorkouts(signIn, from, to)
            saveTimes(signIn) { it.copy(lastSuccess = started) }
            null
        } catch (e: CorosException) {
            // Counts from the refusal, so the next automatic try is an hour after it.
            if (e.problem == CorosProblem.LIMITED) saveTimes(signIn) { it.copy(lastTry = now()) }
            e.problem
        } catch (_: IOException) {
            // The phone's storage, not COROS's answer.
            CorosProblem.UNEXPECTED
        }
        showConnection()
        _state.update { it.copy(isSyncing = false, problem = problem.takeIf { isCurrent(signIn) }) }
        return problem == null
    }

    /** The newest first, each both days included. Tomorrow is asked for too: the account's time zone can be ahead. */
    private fun windows(lastSuccess: Long?): List<Pair<LocalDate, LocalDate>> {
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone()).toLocalDate()
        val today = day(now())
        val oldest = today.minusDays(DAYS_BACK)
        val from = lastSuccess?.let { day(it).minusDays(DAYS_AGAIN) }?.coerceIn(oldest, today) ?: oldest
        return generateSequence(today.plusDays(1)) { it.minusDays(WINDOW_DAYS) }.takeWhile { it >= from }
            .map { to -> maxOf(from, to.minusDays(WINDOW_DAYS - 1)) to to }.toList()
    }

    private suspend fun copyWorkouts(signIn: String, from: LocalDate, to: LocalDate) {
        val reply = ask(signIn, from, to)
        val isFull = reply.count >= CorosClient.LIMIT
        if (isFull && from < to) {
            val middle = LocalDate.ofEpochDay(Math.floorDiv(from.toEpochDay() + to.toEpochDay(), 2L))
            copyWorkouts(signIn, middle.plusDays(1), to)
            copyWorkouts(signIn, from, middle)
            return
        }
        val fetched = reply.records.map { CorosWorkout(it, zone()) }
        val ids = fetched.mapTo(HashSet()) { it.record.id }
        // A workout deleted in COROS goes away, but only when nothing in the reply was left unread.
        val replaced = if (reply.complete && !isFull) from.toString()..to.toString() else null
        store.updateCorosWorkouts { saved ->
            if (!isCurrent(signIn)) saved
            else saved.filterNot { it.record.id in ids || (replaced != null && it.record.date in replaced) } + fetched
        }
    }

    private suspend fun ask(signIn: String, from: LocalDate, to: LocalDate): CorosReply {
        val session = usable(signIn)
        return try {
            client.querySportRecords(session, from, to)
        } catch (e: CorosException) {
            if (e.problem != CorosProblem.REFUSED) throw e
            client.querySportRecords(usable(signIn, refused = session.accessToken), from, to)
        }
    }

    private fun isCurrent(signIn: String): Boolean = keys.corosSession()?.id == signIn

    /** In the same transaction as the write, so a disconnect meanwhile isn't undone. */
    private suspend fun saveTimes(signIn: String, change: (CorosSyncTimes) -> CorosSyncTimes) =
        store.updateCorosSyncTimes { if (isCurrent(signIn)) change(it) else it }

    /** The session with a token that can be sent, renewed first when it is about to end or was [refused]. */
    private suspend fun usable(signIn: String, refused: String? = null): CorosSession = refreshing.withLock {
        val session = keys.corosSession()?.takeIf { it.id == signIn && !it.ended } ?: throw CorosException(CorosProblem.ENDED)
        if (session.accessToken != refused && now() < session.expiresAt - RENEW_EARLY_MS) return session
        val fresh = try {
            client.refresh(session)
        } catch (e: CorosException) {
            if (e.problem == CorosProblem.ENDED) keys.replaceCorosSession(session, session.copy(ended = true))
            // Renewed a little early, so it may still work.
            else if (session.accessToken != refused && now() < session.expiresAt) return session
            throw e
        }
        // Saved before it is used: COROS may already have retired the old refresh token.
        if (!keys.replaceCorosSession(session, fresh)) {
            client.revoke(fresh)
            throw CorosException(CorosProblem.ENDED)
        }
        fresh
    }

    companion object {
        private const val RETURN_PATH = "coros"
        const val AUTOMATIC_EVERY_MS = 60 * 60_000L
        const val BY_HAND_EVERY_MS = 30_000L
        const val RENEW_EARLY_MS = 5 * 60_000L
        private const val DAYS_BACK = 90L

        /** A watch can upload late. */
        private const val DAYS_AGAIN = 3L
        private const val WINDOW_DAYS = 30L
    }
}
