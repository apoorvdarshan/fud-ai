package com.apoorvdarshan.calorietracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.apoorvdarshan.calorietracker.models.ChallengePeriod
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboard
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.weeklyChallengeDataStore by preferencesDataStore(name = "weekly_challenge")

@Serializable
data class WeeklyChallengeStoredState(
    val profile: WeeklyChallengePublicProfile? = null,
    /** Latest aggregate only; a newer local calculation replaces, rather than appends to, this. */
    val pendingAggregate: WeeklyChallengeAggregate? = null,
    /** Public GET responses only. No private diary or health records are cached. */
    val cachedLeaderboards: Map<String, WeeklyChallengeLeaderboard> = emptyMap(),
    val lastRefreshEpochMillis: Map<String, Long> = emptyMap(),
    /** Participant id -> last public display name; blocking never uploads to the server. */
    val blockedParticipants: Map<String, String> = emptyMap(),
    /** Keeps the deletion credential alive across a local Delete Everything while offline. */
    val pendingRemoteDeletion: Boolean = false,
    val enabledPeriods: Set<ChallengePeriod> = emptySet(),
    val sharedMembershipInitialized: Boolean = false,
    /** "Count workouts from Health Connect": off until the person turns it on, and again after leaving. */
    val countHealthWorkouts: Boolean = false,
    /** Whether "How points work" has been shown open once. */
    val pointsExplained: Boolean = false,
    /** What was last sent for this week and last week, by week start. */
    val sentScores: Map<String, WeeklyChallengeAggregate> = emptyMap(),
    /** The latest week whose final totals are settled, so they go out only once. */
    val finalWeek: String? = null
) {
    /**
     * What to send without the Challenge page open: last week's final totals once, and this
     * week's, each only when it differs from what was last sent. A week nothing was sent for
     * counts as empty.
     */
    fun scoresToSend(
        thisWeek: WeeklyChallengeAggregate,
        lastWeek: WeeklyChallengeAggregate,
        zone: ZoneId
    ): List<WeeklyChallengeAggregate> = buildList {
        if (finalWeek != lastWeek.weekStart && tookPartIn(lastWeek.weekStart, thisWeek.weekStart, zone) && isNew(lastWeek)) {
            add(lastWeek)
        }
        if (isNew(thisWeek)) add(thisWeek)
    }

    private fun isNew(score: WeeklyChallengeAggregate): Boolean =
        score != (sentScores[score.weekStart] ?: WeeklyChallengeAggregate.empty(LocalDate.parse(score.weekStart)))

    /** Someone who joined this week isn't put on last week's board. */
    private fun tookPartIn(lastWeekStart: String, thisWeekStart: String, zone: ZoneId): Boolean {
        if (lastWeekStart in sentScores) return true
        val joined = runCatching { Instant.parse(profile?.createdAt.orEmpty()).atZone(zone).toLocalDate() }.getOrNull()
        return joined != null && joined.isBefore(LocalDate.parse(thisWeekStart))
    }

    fun sent(score: WeeklyChallengeAggregate): WeeklyChallengeStoredState = copy(
        sentScores = (sentScores + (score.weekStart to score)).toSortedMap().entries.toList().takeLast(2)
            .associate { it.key to it.value },
        pendingAggregate = pendingAggregate?.takeIf { it.weekStart != score.weekStart }
    )

    fun cached(category: WeeklyChallengeCategory, weekStart: String, offset: Int = 0,
        period: ChallengePeriod = ChallengePeriod.WEEKLY): WeeklyChallengeLeaderboard? =
        cachedLeaderboards[cacheKey(category, weekStart, offset, period)]

    fun refreshedAt(category: WeeklyChallengeCategory, weekStart: String, offset: Int = 0,
        period: ChallengePeriod = ChallengePeriod.WEEKLY): Long? =
        lastRefreshEpochMillis[cacheKey(category, weekStart, offset, period)]

    fun caching(response: WeeklyChallengeLeaderboard, timestamp: Long): WeeklyChallengeStoredState {
        val key = cacheKey(response.category, response.weekStart, response.offset ?: 0, response.period ?: ChallengePeriod.WEEKLY)
        val times = (lastRefreshEpochMillis + (key to timestamp))
            .entries.sortedByDescending { it.value }.take(30).associate { it.key to it.value }
        return copy(
            cachedLeaderboards = (cachedLeaderboards + (key to response)).filterKeys { it in times },
            lastRefreshEpochMillis = times
        )
    }

    fun leaving(period: ChallengePeriod): WeeklyChallengeStoredState = copy(
        enabledPeriods = enabledPeriods - period,
        cachedLeaderboards = cachedLeaderboards.filterKeys { !it.startsWith("${period.wire}|") },
        lastRefreshEpochMillis = lastRefreshEpochMillis.filterKeys { !it.startsWith("${period.wire}|") }
    )

    /** Retain offline rankings while forcing the next read after a score upload to go to the server. */
    fun markingStale(period: ChallengePeriod, start: String): WeeklyChallengeStoredState {
        val prefix = "${period.wire}|$start|"
        return copy(lastRefreshEpochMillis = lastRefreshEpochMillis.mapValues { (key, timestamp) ->
            if (key.startsWith(prefix)) 0L else timestamp
        })
    }

    companion object {
        fun cacheKey(category: WeeklyChallengeCategory, weekStart: String, offset: Int = 0,
            period: ChallengePeriod = ChallengePeriod.WEEKLY): String {
            // Weekly boards from before points had no prefix; this one keeps them from being read as points.
            val mode = if (period == ChallengePeriod.WEEKLY) "points|" else "${period.wire}|"
            val prefix = "$mode$weekStart|${category.apiValue}"
            return if (offset == 0) prefix else "$prefix|$offset"
        }
    }
}

class WeeklyChallengeStore internal constructor(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.weeklyChallengeDataStore)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }

    val state: Flow<WeeklyChallengeStoredState> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map(::decode)

    suspend fun snapshot(): WeeklyChallengeStoredState = state.first()

    suspend fun update(transform: (WeeklyChallengeStoredState) -> WeeklyChallengeStoredState) {
        dataStore.edit { preferences ->
            val next = transform(decode(preferences))
            preferences[STATE] = json.encodeToString(WeeklyChallengeStoredState.serializer(), next)
        }
    }

    suspend fun replace(state: WeeklyChallengeStoredState = WeeklyChallengeStoredState()) {
        dataStore.edit { preferences ->
            preferences[STATE] = json.encodeToString(WeeklyChallengeStoredState.serializer(), state)
        }
    }

    private fun decode(preferences: Preferences): WeeklyChallengeStoredState =
        preferences[STATE]?.let { raw ->
            runCatching { json.decodeFromString(WeeklyChallengeStoredState.serializer(), raw) }.getOrNull()
        } ?: WeeklyChallengeStoredState()

    private companion object {
        val STATE = stringPreferencesKey("weeklyChallengeStateV1")
    }
}
