package com.apoorvdarshan.calorietracker.data

import android.content.Context
import com.apoorvdarshan.calorietracker.models.ChallengeGroup
import com.apoorvdarshan.calorietracker.models.ChallengeGroupLeaderboard
import com.apoorvdarshan.calorietracker.models.ChallengeGroupPreview
import com.apoorvdarshan.calorietracker.models.ChallengePeriod
import com.apoorvdarshan.calorietracker.models.ChallengePeriodScore
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCreateProfileRequest
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboard
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeProfileRequest
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportRequest
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeApi
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeApiException
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeNetworkException
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class WeeklyChallengeFailureKind {
    NETWORK,
    AUTH,
    SERVER
}

sealed interface WeeklyChallengeResult<out T> {
    data class Success<T>(val value: T) : WeeklyChallengeResult<T>
    data class Failure(
        val kind: WeeklyChallengeFailureKind,
        val code: String? = null,
        /** Never rendered directly; retained so localized clients can diagnose validation drift. */
        val serverMessage: String? = null
    ) : WeeklyChallengeResult<Nothing>
}

data class WeeklyChallengeRefresh(
    val leaderboard: WeeklyChallengeLeaderboard,
    val refreshedAtEpochMillis: Long
)

/** The participant's secret; the encrypted [KeyStore] in the app. */
internal interface WeeklyChallengeTokens {
    fun weeklyChallengeBearerToken(): String?
    fun setWeeklyChallengeBearerToken(token: String)
    fun clearWeeklyChallengeBearerToken()
}

class WeeklyChallengeRepository internal constructor(
    private val keyStore: WeeklyChallengeTokens,
    private val api: WeeklyChallengeApi,
    private val store: WeeklyChallengeStore
) {
    constructor(context: Context, keyStore: KeyStore) : this(
        object : WeeklyChallengeTokens {
            override fun weeklyChallengeBearerToken() = keyStore.weeklyChallengeBearerToken()
            override fun setWeeklyChallengeBearerToken(token: String) = keyStore.setWeeklyChallengeBearerToken(token)
            override fun clearWeeklyChallengeBearerToken() = keyStore.clearWeeklyChallengeBearerToken()
        },
        WeeklyChallengeApi(),
        WeeklyChallengeStore(context)
    )

    private val mutationMutex = Mutex()
    private var lastQuietSendAt: Long? = null
    private val publishedPeriodScores = mutableMapOf<ChallengePeriod, ChallengePeriodScore>()

    val state: Flow<WeeklyChallengeStoredState> = store.state

    suspend fun stateSnapshot(): WeeklyChallengeStoredState = store.snapshot()

    fun hasBearerToken(): Boolean = !keyStore.weeklyChallengeBearerToken().isNullOrBlank()

    suspend fun createProfile(
        request: WeeklyChallengeCreateProfileRequest,
        aggregate: WeeklyChallengeAggregate
    ): WeeklyChallengeResult<WeeklyChallengePublicProfile> = mutationMutex.withLock {
        try {
            val response = api.createProfile(request)
            keyStore.setWeeklyChallengeBearerToken(response.bearerToken)
            store.update {
                it.copy(profile = response.profile, pendingAggregate = aggregate)
            }
            // Joining succeeded even if the first aggregate upload is temporarily offline.
            runCatching { retryPendingLocked(response.bearerToken) }
            WeeklyChallengeResult.Success(response.profile)
        } catch (error: Exception) {
            error.asChallengeFailure()
        }
    }

    suspend fun updateProfile(
        request: WeeklyChallengeProfileRequest
    ): WeeklyChallengeResult<WeeklyChallengePublicProfile> = mutationMutex.withLock {
        val token = keyStore.weeklyChallengeBearerToken()
            ?: return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        try {
            val profile = api.updateProfile(token, request)
            store.update {
                // Saved rankings still show the place the person had, or are missing it.
                val moved = it.profile?.publicLeaderboard != profile.publicLeaderboard
                it.copy(
                    profile = profile,
                    cachedLeaderboards = if (moved) emptyMap() else it.cachedLeaderboards,
                    lastRefreshEpochMillis = if (moved) emptyMap() else it.lastRefreshEpochMillis
                )
            }
            WeeklyChallengeResult.Success(profile)
        } catch (error: Exception) {
            if (error.isExpiredSessionResponse()) clearLocalEnrollment()
            error.asChallengeFailure()
        }
    }

    /** Local participation is cleared only after the server confirms remote deletion. */
    suspend fun leaveAndDelete(): WeeklyChallengeResult<Unit> = mutationMutex.withLock {
        val token = keyStore.weeklyChallengeBearerToken()
        if (token == null) {
            clearLocalEnrollment(preserveBlockedParticipants = false)
            return@withLock WeeklyChallengeResult.Success(Unit)
        }
        try {
            if (!api.deleteProfile(token)) {
                markPendingRemoteDeletion()
                return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
            }
            clearLocalEnrollment(preserveBlockedParticipants = false)
            WeeklyChallengeResult.Success(Unit)
        } catch (error: Exception) {
            if (error.isCompletedDeleteResponse()) {
                clearLocalEnrollment(preserveBlockedParticipants = false)
                WeeklyChallengeResult.Success(Unit)
            } else {
                markPendingRemoteDeletion()
                error.asChallengeFailure()
            }
        }
    }

    /**
     * Called before the app's broad local wipe. False means the encrypted bearer
     * must be preserved so [retryPendingRemoteDeletion] can finish later.
     */
    suspend fun prepareForDeleteEverything(): Boolean = mutationMutex.withLock {
        val token = keyStore.weeklyChallengeBearerToken()
        if (token == null) {
            store.replace()
            return@withLock true
        }
        return@withLock try {
            if (api.deleteProfile(token)) {
                clearLocalEnrollment(preserveBlockedParticipants = false)
                true
            } else {
                markPendingRemoteDeletion()
                false
            }
        } catch (error: Exception) {
            if (error.isCompletedDeleteResponse()) {
                clearLocalEnrollment(preserveBlockedParticipants = false)
                true
            } else {
                markPendingRemoteDeletion()
                false
            }
        }
    }

    suspend fun retryPendingRemoteDeletion(): WeeklyChallengeResult<Unit> = mutationMutex.withLock {
        if (!store.snapshot().pendingRemoteDeletion) {
            return@withLock WeeklyChallengeResult.Success(Unit)
        }
        val token = keyStore.weeklyChallengeBearerToken()
        if (token == null) {
            // An encrypted-store reset can orphan the DataStore marker. Without the bearer
            // no authenticated retry is possible; clear the trap and rely on server expiry.
            clearLocalEnrollment(preserveBlockedParticipants = false)
            return@withLock WeeklyChallengeResult.Success(Unit)
        }
        return@withLock try {
            if (api.deleteProfile(token)) {
                clearLocalEnrollment(preserveBlockedParticipants = false)
                WeeklyChallengeResult.Success(Unit)
            } else {
                WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
            }
        } catch (error: Exception) {
            if (error.isCompletedDeleteResponse()) {
                clearLocalEnrollment(preserveBlockedParticipants = false)
                WeeklyChallengeResult.Success(Unit)
            } else {
                // Expected while offline. The marker and encrypted credential stay intact.
                error.asChallengeFailure()
            }
        }
    }

    /** Persist first, then best-effort PUT. A later refresh retries the latest value only. */
    suspend fun queueLatestAggregate(aggregate: WeeklyChallengeAggregate): WeeklyChallengeResult<Unit> =
        mutationMutex.withLock {
            if (store.snapshot().pendingRemoteDeletion) {
                return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
            }
            store.update { it.copy(pendingAggregate = aggregate) }
            val token = keyStore.weeklyChallengeBearerToken()
                ?: return@withLock WeeklyChallengeResult.Success(Unit)
            try {
                retryPendingLocked(token)
                WeeklyChallengeResult.Success(Unit)
            } catch (error: Exception) {
                if (error.isExpiredSessionResponse()) clearLocalEnrollment()
                error.asChallengeFailure()
            }
        }

    /** Whether [sendIfChanged] could send now, so the diary isn't read for nothing. */
    suspend fun wantsQuietSend(now: Long = System.currentTimeMillis()): Boolean {
        if (lastQuietSendAt?.let { now - it in 0 until QUIET_SEND_INTERVAL_MS } == true) return false
        val state = store.snapshot()
        return state.profile != null && !state.pendingRemoteDeletion && hasBearerToken()
    }

    /**
     * Sends the totals that changed while the Challenge page isn't open: this week's, and last
     * week's final ones once. Quiet: a failure is left for the next time the app opens or closes,
     * and an expired session for the page, which tells the person about it.
     */
    suspend fun sendIfChanged(
        thisWeek: WeeklyChallengeAggregate,
        lastWeek: WeeklyChallengeAggregate,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Long = System.currentTimeMillis()
    ) = mutationMutex.withLock {
        if (!wantsQuietSend(now)) return@withLock
        val token = keyStore.weeklyChallengeBearerToken() ?: return@withLock
        try {
            val (final, current) = store.snapshot().scoresToSend(thisWeek, lastWeek, zone)
                .partition { it.weekStart == lastWeek.weekStart }
            final.forEach { putScore(token, it) }
            store.update { if (it.finalWeek == lastWeek.weekStart) it else it.copy(finalWeek = lastWeek.weekStart) }
            current.forEach { putScore(token, it) }
            if (final.isNotEmpty() || current.isNotEmpty()) lastQuietSendAt = now
        } catch (error: IOException) {
            // Offline, or the store could not be written.
        } catch (error: WeeklyChallengeApiException) {
            lastQuietSendAt = now
        }
    }

    suspend fun setCountHealthWorkouts(count: Boolean) = store.update { it.copy(countHealthWorkouts = count) }

    suspend fun setPointsExplained() = store.update { if (it.pointsExplained) it else it.copy(pointsExplained = true) }

    suspend fun refresh(
        category: WeeklyChallengeCategory,
        weekStart: String,
        aggregate: WeeklyChallengeAggregate?
    ): WeeklyChallengeResult<WeeklyChallengeRefresh> = mutationMutex.withLock {
        if (store.snapshot().pendingRemoteDeletion) {
            return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        }
        val token = keyStore.weeklyChallengeBearerToken()
            ?: return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        if (aggregate != null) {
            store.update { it.copy(pendingAggregate = aggregate) }
            try {
                retryPendingLocked(token)
            } catch (error: Exception) {
                if (error.isExpiredSessionResponse()) {
                    clearLocalEnrollment()
                    return@withLock error.asChallengeFailure()
                }
                // Keep the latest aggregate queued while still attempting a cached GET.
            }
        }
        try {
            val leaderboard = api.leaderboard(category, weekStart, token)
            val refreshedAt = System.currentTimeMillis()
            store.update { it.caching(leaderboard, refreshedAt) }
            WeeklyChallengeResult.Success(WeeklyChallengeRefresh(leaderboard, refreshedAt))
        } catch (error: Exception) {
            if (error.isExpiredSessionResponse()) clearLocalEnrollment()
            error.asChallengeFailure()
        }
    }

    suspend fun leaderboardPage(
        category: WeeklyChallengeCategory,
        weekStart: String,
        offset: Int,
        force: Boolean,
        period: ChallengePeriod = ChallengePeriod.WEEKLY
    ): WeeklyChallengeResult<WeeklyChallengeLeaderboard> = mutationMutex.withLock {
        val snapshot = store.snapshot()
        val token = keyStore.weeklyChallengeBearerToken()
        if (snapshot.pendingRemoteDeletion || token == null ||
            (period != ChallengePeriod.WEEKLY && period !in snapshot.enabledPeriods)) {
            return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        }
        val savedAt = snapshot.refreshedAt(category, weekStart, offset, period)
        val cached = snapshot.cached(category, weekStart, offset, period)
        if (!force && cached != null && savedAt != null && System.currentTimeMillis() - savedAt in 0L..60_000L) {
            return@withLock WeeklyChallengeResult.Success(cached)
        }
        try {
            val page = api.leaderboard(category, weekStart, token, offset, period = period)
            if (page.category != category || page.weekStart != weekStart || page.offset != offset ||
                (page.period ?: ChallengePeriod.WEEKLY) != period) {
                return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
            }
            store.update { it.caching(page, System.currentTimeMillis()) }
            WeeklyChallengeResult.Success(page)
        } catch (error: Exception) {
            if (error.isExpiredSessionResponse()) clearLocalEnrollment()
            error.asChallengeFailure()
        }
    }

    suspend fun publishPeriodScore(score: ChallengePeriodScore, accept: Boolean): WeeklyChallengeResult<Unit> =
        mutationMutex.withLock {
            val snapshot = store.snapshot()
            val token = keyStore.weeklyChallengeBearerToken()
            if (token == null || snapshot.pendingRemoteDeletion || score.period == ChallengePeriod.WEEKLY ||
                (!accept && score.period !in snapshot.enabledPeriods)) {
                return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
            }
            if (!accept && publishedPeriodScores[score.period] == score) return@withLock WeeklyChallengeResult.Success(Unit)
            try {
                if (!api.putPeriodScore(token, score)) return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
                store.update {
                    val stale = it.markingStale(score.period, score.periodStart)
                    if (accept) stale.copy(enabledPeriods = stale.enabledPeriods + score.period) else stale
                }
                publishedPeriodScores[score.period] = score
                WeeklyChallengeResult.Success(Unit)
            } catch (error: Exception) {
                if (error.isExpiredSessionResponse()) clearLocalEnrollment()
                error.asChallengeFailure()
            }
        }

    suspend fun leavePeriod(period: ChallengePeriod): WeeklyChallengeResult<Unit> = mutationMutex.withLock {
        val token = keyStore.weeklyChallengeBearerToken()
            ?: return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        try {
            if (!api.deletePeriod(token, period)) return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
            publishedPeriodScores.remove(period)
            store.update { it.leaving(period) }
            WeeklyChallengeResult.Success(Unit)
        } catch (error: Exception) {
            if (error.isExpiredSessionResponse()) clearLocalEnrollment()
            error.asChallengeFailure()
        }
    }

    suspend fun report(request: WeeklyChallengeReportRequest): WeeklyChallengeResult<Unit> =
        mutationMutex.withLock {
            val token = keyStore.weeklyChallengeBearerToken()
                ?: return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
            try {
                api.report(token, request)
                WeeklyChallengeResult.Success(Unit)
            } catch (error: Exception) {
                if (error.isExpiredSessionResponse()) clearLocalEnrollment()
                error.asChallengeFailure()
            }
        }

    // Private groups. Every answer is saved, so the pages show it at once the next time.

    /** Sends the week's totals first when [aggregate] has them: places in every group come from them. */
    suspend fun refreshGroups(aggregate: WeeklyChallengeAggregate?, week: String): WeeklyChallengeResult<Unit> =
        withGroupAccess { token ->
            if (aggregate != null) {
                store.update { it.copy(pendingAggregate = aggregate) }
                try {
                    retryPendingLocked(token)
                } catch (error: WeeklyChallengeApiException) {
                    if (error.isExpiredSessionResponse()) throw error
                    // The totals stay queued; the list can still be read.
                }
            }
            val groups = api.groups(token)
            store.update { it.withGroups(groups, week) }
        }

    suspend fun refreshGroupBoard(groupId: String, weekStart: String): WeeklyChallengeResult<ChallengeGroupLeaderboard> =
        withGroupAccess(groupId) { token ->
            api.groupLeaderboard(token, groupId, weekStart).also { board ->
                store.update { it.withGroupBoard(board) }
            }
        }

    suspend fun createGroup(name: String): WeeklyChallengeResult<ChallengeGroup> = withGroupAccess { token ->
        api.createGroup(token, name).also { group -> store.update { it.withGroup(group) } }
    }

    suspend fun previewGroup(code: String): WeeklyChallengeResult<ChallengeGroupPreview> =
        withGroupAccess { token -> api.previewGroup(token, code) }

    suspend fun joinGroup(code: String): WeeklyChallengeResult<ChallengeGroup> = withGroupAccess { token ->
        api.joinGroup(token, code).also { group -> store.update { it.withGroup(group) } }
    }

    suspend fun renameGroup(groupId: String, name: String): WeeklyChallengeResult<ChallengeGroup> =
        withGroupAccess(groupId) { token ->
            api.renameGroup(token, groupId, name).also { group -> store.update { it.withGroup(group) } }
        }

    suspend fun newGroupCode(groupId: String): WeeklyChallengeResult<ChallengeGroup> =
        withGroupAccess(groupId) { token ->
            api.newGroupCode(token, groupId).also { group -> store.update { it.withGroup(group) } }
        }

    suspend fun deleteGroup(groupId: String): WeeklyChallengeResult<Unit> = withGroupAccess(groupId) { token ->
        api.deleteGroup(token, groupId)
        store.update { it.withoutGroup(groupId) }
    }

    suspend fun leaveGroup(groupId: String): WeeklyChallengeResult<Unit> = withGroupAccess(groupId) { token ->
        api.removeGroupMember(token, groupId, checkNotNull(store.snapshot().profile).participantId)
        store.update { it.withoutGroup(groupId) }
    }

    suspend fun removeGroupMember(groupId: String, participantId: String): WeeklyChallengeResult<Unit> =
        withGroupAccess(groupId) { token ->
            api.removeGroupMember(token, groupId, participantId)
            store.update { it.withoutGroupMember(groupId, participantId) }
        }

    /** [groupId] is forgotten here once the server says the person isn't in it. */
    private suspend fun <T> withGroupAccess(
        groupId: String? = null,
        request: suspend (token: String) -> T
    ): WeeklyChallengeResult<T> = mutationMutex.withLock {
        val token = keyStore.weeklyChallengeBearerToken()
        if (token == null || store.snapshot().pendingRemoteDeletion) {
            return@withLock WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.AUTH)
        }
        try {
            WeeklyChallengeResult.Success(request(token))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (error.isExpiredSessionResponse()) clearLocalEnrollment()
            if (groupId != null && error is WeeklyChallengeApiException && error.errorCode == "group_not_found") {
                store.update { it.withoutGroup(groupId) }
            }
            error.asChallengeFailure()
        }
    }

    suspend fun block(participantId: String, displayName: String) {
        store.update { current ->
            current.copy(
                blockedParticipants = current.blockedParticipants +
                    (participantId to displayName.take(80))
            )
        }
    }

    suspend fun unblock(participantId: String) {
        store.update { current ->
            current.copy(blockedParticipants = current.blockedParticipants - participantId)
        }
    }

    suspend fun clearStaleSessionIfNeeded() {
        if (store.snapshot().pendingRemoteDeletion) return
        if (hasBearerToken()) return
        store.update {
            it.copy(
                profile = null,
                pendingAggregate = null,
                cachedLeaderboards = emptyMap(),
                lastRefreshEpochMillis = emptyMap(),
                enabledPeriods = emptySet(),
                sentScores = emptyMap(),
                finalWeek = null,
                groups = emptyList(),
                groupsWeek = null,
                groupBoards = emptyMap()
            )
        }
    }

    private suspend fun markPendingRemoteDeletion() {
        store.replace(WeeklyChallengeStoredState(pendingRemoteDeletion = true))
    }

    private suspend fun clearLocalEnrollment(preserveBlockedParticipants: Boolean = true) {
        val old = store.snapshot()
        keyStore.clearWeeklyChallengeBearerToken()
        publishedPeriodScores.clear()
        // After an expired session the person joins again; after leaving, nothing stays.
        store.replace(
            if (preserveBlockedParticipants) {
                WeeklyChallengeStoredState(
                    blockedParticipants = old.blockedParticipants,
                    countHealthWorkouts = old.countHealthWorkouts,
                    pointsExplained = old.pointsExplained
                )
            } else WeeklyChallengeStoredState()
        )
    }

    private suspend fun retryPendingLocked(token: String) {
        putScore(token, store.snapshot().pendingAggregate ?: return)
    }

    /** Caller holds [mutationMutex]. */
    private suspend fun putScore(token: String, score: WeeklyChallengeAggregate) {
        api.putWeeklyScore(token, score)
        store.update { it.sent(score) }
    }

    private companion object {
        /** "At most once every few minutes" for [sendIfChanged]. */
        const val QUIET_SEND_INTERVAL_MS = 3 * 60_000L
    }

    private fun Exception.asChallengeFailure(): WeeklyChallengeResult.Failure = when (this) {
        is WeeklyChallengeNetworkException ->
            WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.NETWORK)
        is WeeklyChallengeApiException ->
            WeeklyChallengeResult.Failure(
                kind = if (statusCode == 401 || statusCode == 403) {
                    WeeklyChallengeFailureKind.AUTH
                } else {
                    WeeklyChallengeFailureKind.SERVER
                },
                code = errorCode,
                serverMessage = serverMessage
            )
        else -> WeeklyChallengeResult.Failure(WeeklyChallengeFailureKind.SERVER)
    }
}

internal fun Exception.isCompletedDeleteResponse(): Boolean =
    this is WeeklyChallengeApiException && statusCode in setOf(401, 404)

internal fun Exception.isExpiredSessionResponse(): Boolean =
    this is WeeklyChallengeApiException && statusCode == 401
