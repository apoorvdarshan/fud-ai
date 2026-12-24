package com.apoorvdarshan.calorietracker.services.study

import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** What this phone knows about its part in the study. Kept in the key store, never in a backup. */
@Serializable
data class WeightStudyParticipation(
    val token: String,
    /** Day 0. Only the phone knows its date. */
    val start: String,
    /** Nothing before this is sent: day 0, or the day sharing was turned on again. */
    val sendsFrom: String,
    val lastSent: String? = null,
    val isSharing: Boolean = true,
    /** What the server was last told, so a stop made offline is sent later. */
    val serverIsSharing: Boolean = true,
    val isDeleting: Boolean = false
)

@Serializable
data class WeightStudyStatus(val open: Boolean, val people: Int)

@Serializable
data class WeightStudyJoin(
    val consentVersion: Int, val isAdult: Boolean, val agreed: Boolean, val includesPast: Boolean,
    val ageRange: String, val sex: String, val heightCm: Int, val activity: String
)

class WeightStudyHttpException(val status: Int) : Exception("Weight study answered $status")

/** Sends one request and returns the answer's text. Throws without a connection or on an error status. */
fun interface WeightStudyTransport {
    suspend fun send(method: String, path: String, token: String?, body: String?): String
}

private val okHttpTransport = object : WeightStudyTransport {
    private val client by lazy {
        SecureHttpClient.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }

    override suspend fun send(method: String, path: String, token: String?, body: String?): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://fud-ai.app/api/study/v1/$path")
            .method(method, body?.toRequestBody("application/json".toMediaType()))
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw WeightStudyHttpException(response.code)
            response.body?.string().orEmpty()
        }
    }
}

/** Joins, sends about once a week, stops and deletes. */
class WeightStudyStore(
    private val logs: suspend () -> WeightStudyLogs,
    private val load: () -> String?,
    private val save: (String?) -> Unit,
    private val isPreview: Boolean = !WeightStudy.IS_OPEN,
    private val transport: WeightStudyTransport = okHttpTransport
) {
    data class State(
        val people: Int? = null,
        /** The study takes people now. A preview always does, and sends nothing. */
        val isTakingPeople: Boolean = false,
        val participation: WeightStudyParticipation? = null
    ) {
        val hasShared: Boolean get() = participation?.isDeleting == false
        val isSharing: Boolean get() = hasShared && participation?.isSharing == true
    }

    @Serializable private data class Joined(val token: String)
    @Serializable private data class Days(val days: List<WeightStudyDay>)
    @Serializable private data class Sharing(val sharing: Boolean)

    // Defaults such as isAdult are always written; missing day values are left out.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val lock = Mutex()
    private val _state = MutableStateFlow(
        State(
            isTakingPeople = isPreview,
            participation = runCatching { load()?.let { json.decodeFromString<WeightStudyParticipation>(it) } }.getOrNull()
        )
    )
    val state: StateFlow<State> = _state

    suspend fun refreshPeople() {
        val status = attempt { json.decodeFromString<WeightStudyStatus>(transport.send("GET", "status", null, null)) } ?: return
        _state.update { it.copy(people = status.people, isTakingPeople = isPreview || status.open) }
    }

    /** Joins, or turns sharing on again. False when it couldn't connect. */
    suspend fun start(includesPast: Boolean, profile: UserProfile, today: LocalDate = LocalDate.now()): Boolean = lock.withLock {
        val ageRange = WeightStudy.ageRange(profile.age)
        if (ageRange == null || !WeightStudy.canTakePart(profile)) return@withLock false
        val current = _state.value.participation
        if (current?.isDeleting == true) {
            if (!finishDeleting(current)) return@withLock false
        } else if (current != null) {
            if (!tell("PATCH", current.token, json.encodeToString(Sharing(true)))) return@withLock false
            // The days it was off stay on the phone.
            set(current.copy(sendsFrom = today.toString(), isSharing = true, serverIsSharing = true))
            return@withLock true
        }
        val token = if (isPreview) "preview" else {
            val join = WeightStudyJoin(
                consentVersion = WeightStudy.CONSENT_VERSION, isAdult = true, agreed = true, includesPast = includesPast,
                ageRange = ageRange, sex = WeightStudy.sexName(profile.gender), heightCm = profile.heightCm.roundToInt(),
                activity = WeightStudy.activityName(profile.activityLevel)
            )
            attempt { json.decodeFromString<Joined>(transport.send("POST", "participants", null, json.encodeToString(join))).token }
                ?: return@withLock false
        }
        val first = (if (includesPast) logs().firstDate() else null)?.let { minOf(it, today) } ?: today
        set(WeightStudyParticipation(token = token, start = first.toString(), sendsFrom = first.toString()))
        _state.update { it.copy(people = it.people?.plus(1)) }
        sendIfDue(today)
        true
    }

    /** Stops sending at once. What was shared stays in the study. */
    suspend fun stop() {
        // Before the lock, so a send in progress stops too.
        _state.value.participation?.let { set(it.copy(isSharing = false)) }
        lock.withLock { tellServerItStopped() }
    }

    /** Removes everything this person shared. Without a connection it is tried again on the next launch. */
    suspend fun deleteShared(): Boolean {
        _state.value.participation?.let { set(it.copy(isSharing = false, isDeleting = true)) }
        return lock.withLock { _state.value.participation?.let { finishDeleting(it) } ?: true }
    }

    /** Writes what is left to do again, after Delete All Data emptied the key store. */
    fun saveAgain() = set(_state.value.participation)

    /** Runs when the app opens. */
    suspend fun sync(today: LocalDate = LocalDate.now()) = lock.withLock {
        val current = _state.value.participation ?: return@withLock
        when {
            current.isDeleting -> finishDeleting(current)
            current.isSharing -> sendIfDue(today)
            else -> tellServerItStopped()
        }
    }

    private suspend fun tellServerItStopped() {
        val current = _state.value.participation ?: return
        if (current.isSharing || current.isDeleting || !current.serverIsSharing) return
        if (tell("PATCH", current.token, json.encodeToString(Sharing(false)))) {
            _state.value.participation?.let { set(it.copy(serverIsSharing = false)) }
        }
    }

    private suspend fun finishDeleting(current: WeightStudyParticipation): Boolean {
        if (!tell("DELETE", current.token, null)) return false
        set(null)
        return true
    }

    private suspend fun sendIfDue(today: LocalDate) {
        val current = _state.value.participation ?: return
        if (isPreview || !_state.value.isSharing) return
        val lastSent = current.lastSent?.let(LocalDate::parse)
        if (lastSent != null && ChronoUnit.DAYS.between(lastSent, today) in 0 until WeightStudy.SEND_INTERVAL_DAYS) return
        val from = LocalDate.parse(current.sendsFrom)
        val days = WeightStudy.days(
            first = lastSent?.minusDays(WeightStudy.RESENT_DAYS)?.let { maxOf(it, from) } ?: from,
            // Today isn't over yet.
            last = today.minusDays(1), start = LocalDate.parse(current.start), logs = logs()
        )
        for (part in days.chunked(WeightStudy.DAYS_PER_REQUEST)) {
            // Turned off or deleted while sending.
            if (!_state.value.isSharing) return
            try {
                transport.send("PUT", "days", current.token, json.encodeToString(Days(part)))
            } catch (error: CancellationException) {
                throw error
            } catch (error: WeightStudyHttpException) {
                if (error.status == 401) set(null)
                return
            } catch (_: Exception) {
                return
            }
        }
        _state.value.participation?.let { set(it.copy(lastSent = today.toString())) }
    }

    private suspend fun tell(method: String, token: String, body: String?): Boolean =
        isPreview || attempt { transport.send(method, "participants/me", token, body) } != null

    private inline fun <T> attempt(action: () -> T): T? = try {
        action()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private fun set(value: WeightStudyParticipation?) {
        _state.update { it.copy(participation = value) }
        save(value?.let { json.encodeToString(it) })
    }
}
