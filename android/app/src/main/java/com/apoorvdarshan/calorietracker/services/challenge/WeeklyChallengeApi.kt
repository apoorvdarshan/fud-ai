package com.apoorvdarshan.calorietracker.services.challenge

import com.apoorvdarshan.calorietracker.services.SecureHttpClient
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

internal object WeeklyChallengeJson {
    val codec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    fun encodeCreateProfile(request: WeeklyChallengeCreateProfileRequest): String =
        codec.encodeToString(WeeklyChallengeCreateProfileRequest.serializer(), request)

    fun encodeProfile(request: WeeklyChallengeProfileRequest): String =
        codec.encodeToString(WeeklyChallengeProfileRequest.serializer(), request)

    fun encodeScore(score: WeeklyChallengeAggregate): String =
        codec.encodeToString(WeeklyChallengeAggregate.serializer(), score)

    fun <T> decode(serializer: DeserializationStrategy<T>, value: String): T =
        codec.decodeFromString(serializer, value)

    fun <T> encode(serializer: SerializationStrategy<T>, value: T): String =
        codec.encodeToString(serializer, value)
}

internal class WeeklyChallengeNetworkException(cause: IOException) : IOException(cause)

internal class WeeklyChallengeApiException(
    val errorCode: String?,
    val statusCode: Int,
    /** Bounded, control-character-free server copy retained for validation drift diagnostics. */
    val serverMessage: String? = null
) : Exception(serverMessage ?: "Weekly Challenge request failed")

@Serializable
internal data class WeeklyChallengeCreateProfileResponse(
    val participantId: String,
    val bearerToken: String,
    val profile: WeeklyChallengePublicProfile
)

@Serializable
internal data class WeeklyChallengeProfileResponse(
    val profile: WeeklyChallengePublicProfile
)

@Serializable
internal data class WeeklyChallengeScoreResponse(
    val score: WeeklyChallengeAggregate
)

@Serializable
internal data class WeeklyChallengeDeleteResponse(
    val deleted: Boolean
)

@Serializable
private data class WeeklyChallengeReportResponse(
    val report: WeeklyChallengeReportReceipt
)

@Serializable
private data class WeeklyChallengeReportReceipt(
    val reportId: String,
    val reportedParticipantId: String,
    val reason: String,
    val status: String,
    val createdAt: String
)

@Serializable
private data class WeeklyChallengeErrorEnvelope(
    val error: WeeklyChallengeErrorBody? = null
)

@Serializable
private data class WeeklyChallengeErrorBody(
    val code: String? = null,
    val message: String? = null,
    val fields: List<String> = emptyList()
)

internal class WeeklyChallengeApi(
    private val baseUrl: String = BASE_URL,
    private val client: OkHttpClient = SecureHttpClient.builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    suspend fun createProfile(request: WeeklyChallengeCreateProfileRequest): WeeklyChallengeCreateProfileResponse =
        execute(
            request = jsonRequest(
                method = "POST",
                path = "/profile",
                body = WeeklyChallengeJson.encodeCreateProfile(request)
            ),
            serializer = WeeklyChallengeCreateProfileResponse.serializer()
        )

    suspend fun updateProfile(
        bearerToken: String,
        request: WeeklyChallengeProfileRequest
    ): WeeklyChallengePublicProfile = execute(
        request = jsonRequest(
            method = "PATCH",
            path = "/profile",
            body = WeeklyChallengeJson.encodeProfile(request),
            bearerToken = bearerToken
        ),
        serializer = WeeklyChallengeProfileResponse.serializer()
    ).profile

    suspend fun deleteProfile(bearerToken: String): Boolean = execute(
        request = Request.Builder()
            .url("$baseUrl/profile")
            .delete()
            .header("Accept", JSON_MEDIA_TYPE.toString())
            .header("Authorization", "Bearer $bearerToken")
            .build(),
        serializer = WeeklyChallengeDeleteResponse.serializer()
    ).deleted

    suspend fun putWeeklyScore(
        bearerToken: String,
        score: WeeklyChallengeAggregate
    ): WeeklyChallengeAggregate = execute(
        request = jsonRequest(
            method = "PUT",
            path = "/weekly-score",
            body = WeeklyChallengeJson.encodeScore(score),
            bearerToken = bearerToken
        ),
        serializer = WeeklyChallengeScoreResponse.serializer()
    ).score

    suspend fun leaderboard(
        category: WeeklyChallengeCategory,
        weekStart: String,
        bearerToken: String,
        offset: Int = 0,
        limit: Int = 20,
        period: ChallengePeriod = ChallengePeriod.WEEKLY
    ): WeeklyChallengeLeaderboard {
        val url = "$baseUrl/leaderboard".toHttpUrl().newBuilder()
            .addQueryParameter("category", category.apiValue)
            .addQueryParameter(if (period == ChallengePeriod.WEEKLY) "weekStart" else "periodStart", weekStart)
            .addQueryParameter("limit", limit.toString())
            .apply {
                if (offset > 0) addQueryParameter("offset", offset.toString())
                if (period == ChallengePeriod.WEEKLY) {
                    addQueryParameter("scoring", WeeklyChallengeLeaderboard.POINTS)
                } else {
                    addQueryParameter("period", period.wire)
                }
            }
            .build()
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", JSON_MEDIA_TYPE.toString())
        builder.header("Authorization", "Bearer $bearerToken")
        val page = execute(builder.build(), WeeklyChallengeLeaderboard.serializer())
        // A board that counts days must never be shown as points.
        if (period == ChallengePeriod.WEEKLY && page.scoring != WeeklyChallengeLeaderboard.POINTS) {
            throw WeeklyChallengeApiException(errorCode = "invalid_response", statusCode = 200)
        }
        return page
    }

    @Serializable
    private data class PeriodAcknowledgement(val ok: Boolean)

    suspend fun putPeriodScore(token: String, score: ChallengePeriodScore): Boolean = execute(
        jsonRequest("PUT", "/period-score", WeeklyChallengeJson.encode(ChallengePeriodScore.serializer(), score), token),
        PeriodAcknowledgement.serializer()
    ).ok

    suspend fun deletePeriod(token: String, period: ChallengePeriod): Boolean = execute(
        Request.Builder().url("$baseUrl/period-score?period=${period.wire}").delete()
            .header("Accept", JSON_MEDIA_TYPE.toString()).header("Authorization", "Bearer $token").build(),
        WeeklyChallengeDeleteResponse.serializer()
    ).deleted

    suspend fun report(
        bearerToken: String,
        report: WeeklyChallengeReportRequest
    ) {
        execute(
            request = jsonRequest(
                method = "POST",
                path = "/reports",
                body = WeeklyChallengeJson.encode(WeeklyChallengeReportRequest.serializer(), report),
                bearerToken = bearerToken
            ),
            serializer = WeeklyChallengeReportResponse.serializer()
        )
    }

    // Private groups (shared/challenge/GROUPS.md)

    @Serializable
    private data class GroupsResponse(val groups: List<ChallengeGroup>)

    @Serializable
    private data class GroupResponse(val group: ChallengeGroup)

    @Serializable
    private data class GroupNameRequest(val name: String)

    @Serializable
    private data class GroupCodeRequest(val code: String)

    suspend fun groups(token: String): List<ChallengeGroup> =
        execute(groupRequest(token, "GET"), GroupsResponse.serializer()).groups

    suspend fun createGroup(token: String, name: String): ChallengeGroup =
        execute(groupRequest(token, "POST", body = nameBody(name)), GroupResponse.serializer()).group

    suspend fun previewGroup(token: String, code: String): ChallengeGroupPreview =
        execute(groupRequest(token, "POST", "preview", body = codeBody(code)), ChallengeGroupPreview.serializer())

    suspend fun joinGroup(token: String, code: String): ChallengeGroup =
        execute(groupRequest(token, "POST", "join", body = codeBody(code)), GroupResponse.serializer()).group

    suspend fun renameGroup(token: String, groupId: String, name: String): ChallengeGroup =
        execute(groupRequest(token, "PATCH", groupId, body = nameBody(name)), GroupResponse.serializer()).group

    suspend fun newGroupCode(token: String, groupId: String): ChallengeGroup =
        execute(groupRequest(token, "POST", groupId, "code", body = "{}"), GroupResponse.serializer()).group

    suspend fun deleteGroup(token: String, groupId: String) {
        send(groupRequest(token, "DELETE", groupId))
    }

    suspend fun removeGroupMember(token: String, groupId: String, participantId: String) {
        send(groupRequest(token, "DELETE", groupId, "members", participantId))
    }

    suspend fun groupLeaderboard(token: String, groupId: String, weekStart: String): ChallengeGroupLeaderboard = execute(
        groupRequest(token, "GET", groupId, "leaderboard", query = "weekStart" to weekStart),
        ChallengeGroupLeaderboard.serializer()
    )

    private fun nameBody(name: String) = WeeklyChallengeJson.encode(GroupNameRequest.serializer(), GroupNameRequest(name))
    private fun codeBody(code: String) = WeeklyChallengeJson.encode(GroupCodeRequest.serializer(), GroupCodeRequest(code))

    private fun groupRequest(
        token: String,
        method: String,
        vararg path: String,
        query: Pair<String, String>? = null,
        body: String? = null
    ): Request {
        val url = "$baseUrl/groups".toHttpUrl().newBuilder().apply {
            path.forEach { addPathSegment(it) }
            query?.let { (name, value) -> addQueryParameter(name, value) }
        }.build()
        return Request.Builder().url(url).method(method, body?.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", JSON_MEDIA_TYPE.toString())
            .header("Authorization", "Bearer $token")
            .build()
    }

    private fun jsonRequest(
        method: String,
        path: String,
        body: String,
        bearerToken: String? = null
    ): Request {
        val builder = Request.Builder()
            .url("$baseUrl$path")
            .method(method, body.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", JSON_MEDIA_TYPE.toString())
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        return builder.build()
    }

    private suspend fun <T> execute(request: Request, serializer: DeserializationStrategy<T>): T {
        val (status, body) = send(request)
        return withContext(Dispatchers.Default) { runCatching { WeeklyChallengeJson.decode(serializer, body) } }
            .getOrElse { throw WeeklyChallengeApiException(errorCode = "invalid_response", statusCode = status) }
    }

    /** The status and body of a successful answer. */
    private suspend fun send(request: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw WeeklyChallengeNetworkException(error)
        }
        response.use {
            val body = try {
                it.body?.string().orEmpty()
            } catch (error: IOException) {
                throw WeeklyChallengeNetworkException(error)
            }
            if (!it.isSuccessful) {
                val error = runCatching {
                    WeeklyChallengeJson.decode(WeeklyChallengeErrorEnvelope.serializer(), body).error
                }.getOrNull()
                throw WeeklyChallengeApiException(
                    errorCode = error?.code,
                    statusCode = it.code,
                    serverMessage = error?.message.safeServerMessage()
                )
            }
            it.code to body
        }
    }

    companion object {
        const val BASE_URL = "https://fud-ai.app/api/challenge/v1"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun String?.safeServerMessage(): String? {
    val value = this?.trim().orEmpty()
    return value.takeIf {
        it.length in 1..300 && it.none { character -> Character.isISOControl(character) }
    }
}
