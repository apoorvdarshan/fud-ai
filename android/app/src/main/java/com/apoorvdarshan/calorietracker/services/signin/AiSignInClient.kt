package com.apoorvdarshan.calorietracker.services.signin

import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import com.apoorvdarshan.calorietracker.services.ai.BufferedResponse
import com.apoorvdarshan.calorietracker.services.ai.awaitBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** The requests to OpenRouter and Hugging Face. They go straight there, never through our site. */
class AiSignInClient(
    private val http: OkHttpClient = defaultHttp,
    private val openRouter: HttpUrl = "https://openrouter.ai/".toHttpUrl(),
    private val huggingFace: HttpUrl = "https://huggingface.co/".toHttpUrl(),
    private val now: () -> Long = System::currentTimeMillis
) {
    /** The page to open in the browser. The verifier stays out of it. */
    fun signInUrl(pending: PendingAiSignIn): String = when (pending.provider) {
        // No limit is suggested: the person picks one on OpenRouter's page.
        AiSignInProvider.OPENROUTER -> openRouter.newBuilder("auth")!!
            .addQueryParameter("callback_url", pending.provider.returnUrl)
            .addQueryParameter("key_label", "Fud AI")
        AiSignInProvider.HUGGING_FACE -> huggingFace.newBuilder("oauth/authorize")!!
            .addQueryParameter("client_id", HUGGING_FACE_CLIENT_ID)
            .addQueryParameter("redirect_uri", pending.provider.returnUrl)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("scope", "inference-api")
    }
        .addQueryParameter("state", pending.state)
        .addQueryParameter("code_challenge", Pkce.challenge(pending.verifier))
        .addQueryParameter("code_challenge_method", "S256")
        .build().toString()

    /** Swaps the code for an API key on the person's own OpenRouter account. */
    suspend fun openRouterKey(code: String, verifier: String): String {
        val body = buildJsonObject {
            put("code", code)
            put("code_verifier", verifier)
            put("code_challenge_method", "S256")
        }.toString().toRequestBody("application/json".toMediaType())
        val response = post(openRouter.resolve("api/v1/auth/keys")!!, body)
        if (!response.isSuccessful) throw AiSignInException(codeProblem(response))
        return response.json()?.text("key") ?: throw AiSignInException(AiSignInProblem.FAILED)
    }

    suspend fun huggingFaceSession(code: String, verifier: String): HuggingFaceSession {
        val response = post(
            huggingFace.resolve("oauth/token")!!,
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", AiSignInProvider.HUGGING_FACE.returnUrl)
                .add("client_id", HUGGING_FACE_CLIENT_ID)
                .add("code_verifier", verifier)
                .build()
        )
        if (!response.isSuccessful) throw AiSignInException(codeProblem(response))
        return response.session() ?: throw AiSignInException(AiSignInProblem.FAILED)
    }

    /**
     * A new session for one that is about to expire. Throws [AiSignInException] with
     * [AiSignInProblem.EXPIRED] only when Hugging Face says this sign-in is over, and
     * [AiSignInProblem.REFUSED] for any other no, which may pass.
     */
    suspend fun refresh(session: HuggingFaceSession): HuggingFaceSession {
        val refreshToken = session.refreshToken ?: throw AiSignInException(AiSignInProblem.EXPIRED)
        val response = post(
            huggingFace.resolve("oauth/token")!!,
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .add("client_id", HUGGING_FACE_CLIENT_ID)
                .build()
        )
        if (!response.isSuccessful) {
            throw AiSignInException(
                when {
                    response.json()?.text("error") == "invalid_grant" -> AiSignInProblem.EXPIRED
                    response.code in listOf(400, 401, 403) -> AiSignInProblem.REFUSED
                    else -> AiSignInProblem.FAILED
                }
            )
        }
        val renewed = response.session() ?: throw AiSignInException(AiSignInProblem.FAILED)
        return if (renewed.refreshToken == null) renewed.copy(refreshToken = refreshToken) else renewed
    }

    /** Best effort: the refresh token takes its access tokens with it. */
    suspend fun revoke(session: HuggingFaceSession) {
        val refresh = session.refreshToken
        val body = FormBody.Builder()
            .add("token", refresh ?: session.accessToken)
            .add("token_type_hint", if (refresh != null) "refresh_token" else "access_token")
            .add("client_id", HUGGING_FACE_CLIENT_ID)
            .build()
        runCatchingNetwork { post(huggingFace.resolve("oauth/revoke")!!, body) }
    }

    private suspend fun post(url: HttpUrl, body: RequestBody): BufferedResponse = try {
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").post(body).build()).awaitBody()
    } catch (_: IOException) {
        // The cause could name the request, so it isn't kept.
        throw AiSignInException(AiSignInProblem.OFFLINE)
    }

    private suspend fun runCatchingNetwork(block: suspend () -> Unit) = try {
        block()
    } catch (_: AiSignInException) {
        Unit
    }

    /** Providers answer an unknown, used or expired code with a 4xx. */
    private fun codeProblem(response: BufferedResponse): AiSignInProblem =
        if (response.code in 400..499 && response.code != 408 && response.code != 429) AiSignInProblem.EXPIRED
        else AiSignInProblem.FAILED

    private fun BufferedResponse.json(): JsonObject? =
        runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    private fun JsonObject.text(name: String): String? =
        (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun BufferedResponse.session(): HuggingFaceSession? {
        val json = json() ?: return null
        val seconds = (json["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: DEFAULT_LIFETIME_SECONDS
        return HuggingFaceSession(
            accessToken = json.text("access_token") ?: return null,
            refreshToken = json.text("refresh_token"),
            expiresAt = now() + seconds.coerceAtMost(MAX_LIFETIME_SECONDS) * 1_000
        )
    }

    companion object {
        /** A file on our site that describes the app to Hugging Face: `web/.well-known/oauth-cimd`. */
        const val HUGGING_FACE_CLIENT_ID = "https://www.fud-ai.app/.well-known/oauth-cimd"
        private const val DEFAULT_LIFETIME_SECONDS = 3_600L
        private const val MAX_LIFETIME_SECONDS = 365L * 86_400

        private val defaultHttp: OkHttpClient by lazy {
            SecureHttpClient.builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                // A code or token is only ever sent to the address it is meant for.
                .followRedirects(false)
                .build()
        }
    }
}
