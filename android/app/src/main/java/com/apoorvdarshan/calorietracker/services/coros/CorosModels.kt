package com.apoorvdarshan.calorietracker.services.coros

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.apoorvdarshan.calorietracker.models.CardioDistance
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.services.signin.Pkce
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** Where a COROS account lives. These are the only addresses the app ever asks. See shared/coros/README.md. */
enum class CorosRegion(val host: String) {
    US("https://mcpus.coros.com"),
    EU("https://mcpeu.coros.com"),
    CN("https://mcpcn.coros.com");

    companion object {
        /** The EU, the rest of the EEA, the UK and Switzerland. */
        private val europe = setOf(
            "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IE", "IT", "LV", "LT", "LU",
            "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "IS", "LI", "NO", "GB", "CH"
        )

        /** What to preselect on a phone set to [country] (ISO 3166). */
        fun forCountry(country: String): CorosRegion = when (country.uppercase(java.util.Locale.ROOT)) {
            "CN" -> CN
            in europe -> EU
            else -> US
        }
    }
}

/** A COROS sign-in, kept in the encrypted key file. Never logged: [toString] leaves the tokens out. */
@Serializable
data class CorosSession(
    /** Tells this sign-in from an earlier or later one; renewed tokens keep it. */
    val id: String,
    val region: CorosRegion,
    val clientId: String,
    val accessToken: String,
    val refreshToken: String? = null,
    /** Epoch milliseconds. */
    val expiresAt: Long,
    /** COROS refused to renew it, so the person has to sign in again. */
    val ended: Boolean = false
) {
    override fun toString() = "CorosSession(region=$region, expiresAt=$expiresAt, ended=$ended)"
}

/** A sign-in that is open in the browser, saved because Android can end the app meanwhile. */
@Serializable
data class PendingCorosSignIn(
    val region: CorosRegion,
    val clientId: String,
    val state: String,
    val verifier: String,
    /** Epoch milliseconds. */
    val startedAt: Long
) {
    fun isValid(now: Long): Boolean = now - startedAt in 0..LIFETIME_MS

    override fun toString() = "PendingCorosSignIn(region=$region)"

    companion object {
        const val LIFETIME_MS = 10 * 60_000L

        fun start(region: CorosRegion, clientId: String, now: Long) =
            PendingCorosSignIn(region, clientId, Pkce.random(), Pkce.random(), now)
    }
}

enum class CorosProblem {
    OFFLINE,

    /** COROS didn't take the access token. */
    REFUSED,

    /** The sign-in is over. */
    ENDED,

    /** Asked too often. */
    LIMITED,
    UNEXPECTED,

    /** Signing in didn't work out. */
    SIGN_IN
}

/** Carries no text from COROS, which may be written for an AI. */
class CorosException(val problem: CorosProblem) : Exception(problem.name)

/** One workout as COROS describes it. */
@Serializable
data class CorosRecord(
    val id: String,
    val sportType: Int,
    /** yyyy-MM-dd, in the account's time zone. */
    val date: String,
    val durationSeconds: Int,
    /** Epoch seconds; both null when COROS gave no start. */
    val startTimestamp: Long? = null,
    val endTimestamp: Long? = null,
    val distanceMeters: Double? = null,
    val calories: Int? = null
)

/** A saved COROS workout. [diaryDateKey] is fixed when it comes in, so travelling doesn't move it to another day. */
@Serializable
data class CorosWorkout(val record: CorosRecord, val diaryDateKey: String) {
    constructor(record: CorosRecord, zone: ZoneId) : this(
        record,
        record.startTimestamp?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toString() } ?: record.date
    )

    fun toImported(zone: ZoneId): ImportedHealthWorkout? {
        val day = runCatching { LocalDate.parse(record.date) }.getOrNull() ?: return null
        val start = record.startTimestamp?.let(Instant::ofEpochSecond) ?: day.atTime(12, 0).atZone(zone).toInstant()
        return ImportedHealthWorkout(
            id = "coros:${record.id}",
            exerciseType = CorosSports.exerciseType(record.sportType),
            startedAt = start,
            endedAt = record.endTimestamp?.let(Instant::ofEpochSecond) ?: start.plusSeconds(record.durationSeconds.toLong()),
            durationSeconds = record.durationSeconds,
            activeCalories = record.calories,
            distanceMeters = CardioDistance.valid(record.distanceMeters),
            sourcePackage = ImportedHealthWorkout.COROS_SOURCE,
            sourceName = "COROS",
            diaryDateKey = diaryDateKey,
            startTimeKnown = record.startTimestamp != null
        )
    }
}

/** Epoch milliseconds. */
@Serializable
data class CorosSyncTimes(val lastSuccess: Long? = null, val lastTry: Long? = null)

/** Saved COROS workouts, apart from the Health Connect ones: that sync deletes what Health Connect no longer has. */
interface CorosStore {
    val corosWorkouts: Flow<List<CorosWorkout>>
    val corosSyncTimes: Flow<CorosSyncTimes>
    suspend fun updateCorosWorkouts(transform: (List<CorosWorkout>) -> List<CorosWorkout>)
    suspend fun updateCorosSyncTimes(transform: (CorosSyncTimes) -> CorosSyncTimes)
}

/** COROS's sport codes as Health Connect exercise types, from shared/coros/sports.json. */
object CorosSports {
    fun exerciseType(code: Int): Int = when (code) {
        100, 102, 103 -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        101 -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
        104, 105 -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
        106, 800, 801, 802 -> ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING
        200, 202, 203, 204, 205, 299 -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        201 -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY
        300 -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
        301 -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER
        402 -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        500, 502, 503 -> ExerciseSessionRecord.EXERCISE_TYPE_SKIING
        501 -> ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING
        700 -> ExerciseSessionRecord.EXERCISE_TYPE_ROWING
        701 -> ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE
        702, 704 -> ExerciseSessionRecord.EXERCISE_TYPE_PADDLING
        900 -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        902 -> ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING
        903 -> ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL
        904 -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
        905 -> ExerciseSessionRecord.EXERCISE_TYPE_PILATES
        906 -> ExerciseSessionRecord.EXERCISE_TYPE_BOXING
        1000 -> ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON
        1001 -> ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS
        1003 -> ExerciseSessionRecord.EXERCISE_TYPE_SOCCER
        1005 -> ExerciseSessionRecord.EXERCISE_TYPE_TENNIS
        1101 -> ExerciseSessionRecord.EXERCISE_TYPE_SKATING
        1200 -> ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING
        else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
    }
}
