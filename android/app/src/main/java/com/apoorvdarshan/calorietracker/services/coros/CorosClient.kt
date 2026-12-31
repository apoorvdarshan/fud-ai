package com.apoorvdarshan.calorietracker.services.coros

import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import com.apoorvdarshan.calorietracker.services.ai.BufferedResponse
import com.apoorvdarshan.calorietracker.services.ai.awaitBody
import com.apoorvdarshan.calorietracker.services.signin.Pkce
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The requests to COROS. They only go to a [CorosRegion], and the only tool that can be asked for is
 * the one that lists workouts: the permission COROS gives also covers tools that write.
 */
class CorosClient(
    http: OkHttpClient = defaultHttp,
    private val now: () -> Long = System::currentTimeMillis
) {
    // Codes and tokens never follow a redirect to another address.
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** Makes the app known to COROS and returns its client id. Asking again gives the same one. */
    suspend fun register(region: CorosRegion): String {
        val body = buildJsonObject {
            put("client_name", "Fud AI")
            putJsonArray("redirect_uris") { add(RETURN_URL) }
            putJsonArray("grant_types") { add("authorization_code"); add("refresh_token") }
            putJsonArray("response_types") { add("code") }
            put("scope", SCOPE)
            put("token_endpoint_auth_method", "none")
        }
        return send(region, "/connect/register", body.toRequestBody()).takeIf { it.isSuccessful }?.json()?.text("client_id")
            ?: throw CorosException(CorosProblem.SIGN_IN)
    }

    /** The page to open in the browser. The verifier stays out of it. */
    fun signInUrl(pending: PendingCorosSignIn): String = (pending.region.host + "/oauth2/authorize").toHttpUrl().newBuilder()
        .addQueryParameter("response_type", "code")
        .addQueryParameter("client_id", pending.clientId)
        .addQueryParameter("redirect_uri", RETURN_URL)
        .addQueryParameter("scope", SCOPE)
        .addQueryParameter("state", pending.state)
        .addQueryParameter("code_challenge", Pkce.challenge(pending.verifier))
        .addQueryParameter("code_challenge_method", "S256")
        .addQueryParameter("resource", pending.region.resource)
        .build().toString()

    suspend fun session(code: String, pending: PendingCorosSignIn): CorosSession {
        val response = send(
            pending.region, "/oauth2/token",
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", pending.clientId)
                .add("code", code)
                .add("redirect_uri", RETURN_URL)
                .add("code_verifier", pending.verifier)
                .add("resource", pending.region.resource)
                .build()
        )
        val tokens = response.takeIf { it.isSuccessful }?.tokens() ?: throw CorosException(CorosProblem.SIGN_IN)
        return CorosSession(pending.state, pending.region, pending.clientId, tokens.access, tokens.refresh, tokens.expiresAt)
    }

    /** [CorosProblem.ENDED] only when COROS says this sign-in is over. */
    suspend fun refresh(session: CorosSession): CorosSession {
        val refreshToken = session.refreshToken ?: throw CorosException(CorosProblem.ENDED)
        val response = send(
            session.region, "/oauth2/token",
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", session.clientId)
                .add("refresh_token", refreshToken)
                .build()
        )
        if (response.code == 429) throw CorosException(CorosProblem.LIMITED)
        if (!response.isSuccessful) {
            val isOver = response.json()?.text("error") == "invalid_grant"
            throw CorosException(if (isOver) CorosProblem.ENDED else CorosProblem.UNEXPECTED)
        }
        val tokens = response.tokens() ?: throw CorosException(CorosProblem.UNEXPECTED)
        return session.copy(accessToken = tokens.access, refreshToken = tokens.refresh ?: refreshToken, expiresAt = tokens.expiresAt)
    }

    /** Best effort. */
    suspend fun revoke(session: CorosSession) {
        val body = FormBody.Builder()
            .add("token", session.refreshToken ?: return)
            .add("token_type_hint", "refresh_token")
            .add("client_id", session.clientId)
            .build()
        try {
            send(session.region, "/oauth2/revoke", body)
        } catch (_: CorosException) {
            Unit
        }
    }

    /** The workouts from [from] to [to], both included. The reply is only ever records or empty. */
    suspend fun querySportRecords(session: CorosSession, from: LocalDate, to: LocalDate): CorosReply {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "tools/call")
            putJsonObject("params") {
                put("name", "querySportRecords")
                putJsonObject("arguments") {
                    put("startDate", DateTimeFormatter.BASIC_ISO_DATE.format(from))
                    put("endDate", DateTimeFormatter.BASIC_ISO_DATE.format(to))
                    put("limit", LIMIT)
                }
            }
        }
        val response = send(session.region, "/mcp", body.toRequestBody()) {
            header("Authorization", "Bearer ${session.accessToken}")
            header("Accept", "application/json, text/event-stream")
            header("MCP-Protocol-Version", "2025-06-18")
        }
        if (response.code == 401) throw CorosException(CorosProblem.REFUSED)
        if (response.code == 429) throw CorosException(CorosProblem.LIMITED)
        if (!response.isSuccessful) throw CorosException(CorosProblem.UNEXPECTED)
        val reply = CorosReply.of(CorosReply.body(response.body))
        return when (reply.outcome) {
            CorosReply.Outcome.RECORDS, CorosReply.Outcome.EMPTY -> reply
            CorosReply.Outcome.REFUSED -> throw CorosException(CorosProblem.REFUSED)
            CorosReply.Outcome.LIMITED -> throw CorosException(CorosProblem.LIMITED)
            CorosReply.Outcome.UNREADABLE, CorosReply.Outcome.FAILED -> throw CorosException(CorosProblem.UNEXPECTED)
        }
    }

    private suspend fun send(
        region: CorosRegion, path: String, body: RequestBody, headers: Request.Builder.() -> Unit = {}
    ): BufferedResponse = try {
        val request = Request.Builder().url(region.host + path).header("Accept", "application/json").apply(headers).post(body)
        http.newCall(request.build()).awaitBody()
    } catch (_: IOException) {
        // The cause could name the request, so it isn't kept.
        throw CorosException(CorosProblem.OFFLINE)
    }

    private class Tokens(val access: String, val refresh: String?, val expiresAt: Long)

    private fun BufferedResponse.tokens(): Tokens? {
        val json = json() ?: return null
        val seconds = (json["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: DEFAULT_LIFETIME_SECONDS
        return Tokens(
            json.text("access_token") ?: return null,
            json.text("refresh_token"),
            now() + seconds.coerceAtMost(MAX_LIFETIME_SECONDS) * 1_000
        )
    }

    private fun BufferedResponse.json(): JsonObject? = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    private fun JsonObject.text(name: String): String? =
        (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.toRequestBody() = toString().toRequestBody("application/json".toMediaType())

    private val CorosRegion.resource get() = "$host/mcp"

    companion object {
        /** The page on our site that opens `fudai://ai-sign-in/coros`. */
        const val RETURN_URL = "https://www.fud-ai.app/ai-sign-in/coros"

        /** The most workouts one reply holds. */
        const val LIMIT = 200
        private const val SCOPE = "openid offline_access mcp.tools"
        private const val DEFAULT_LIFETIME_SECONDS = 30L * 86_400
        private const val MAX_LIFETIME_SECONDS = 365L * 86_400

        private val defaultHttp: OkHttpClient by lazy {
            SecureHttpClient.builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
        }
    }
}
