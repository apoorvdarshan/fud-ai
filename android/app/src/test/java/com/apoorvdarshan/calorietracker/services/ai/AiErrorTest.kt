package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.AIProvider
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.*
import org.junit.Test

class AiErrorTest {
    @Test fun statusAndProviderMarkersHaveActionableKinds() {
        for (marker in listOf("API key not valid", "API_KEY_INVALID", "API key expired", "API_KEY_EXPIRED")) {
            assertEquals(AiErrorKind.KEY_REJECTED, AiErrorKind.fromResponse(400, marker))
        }
        assertEquals(AiErrorKind.KEY_REJECTED, AiErrorKind.fromResponse(401, ""))
        assertEquals(AiErrorKind.KEY_REJECTED, AiErrorKind.fromResponse(403, ""))
        // A spending limit the person set on their OpenRouter key.
        assertEquals(AiErrorKind.QUOTA, AiErrorKind.fromResponse(403, "Key limit exceeded (total limit)."))
        assertEquals(AiErrorKind.DAILY_QUOTA, AiErrorKind.fromResponse(403, "Key limit exceeded (daily limit)."))
        assertEquals(AiErrorKind.CREDITS, AiErrorKind.fromResponse(402, ""))
        assertEquals(AiErrorKind.CREDITS, AiErrorKind.fromResponse(400, "Credit balance is too low"))
        assertEquals(AiErrorKind.CREDITS, AiErrorKind.fromResponse(400, "INSUFFICIENT CREDITS"))
        // Z.ai answers 429 when the account has no balance left.
        assertEquals(AiErrorKind.CREDITS, AiErrorKind.fromResponse(429,
            """{"error":{"code":"1113","message":"Insufficient balance or no resource package. Please recharge."}}"""))
        assertEquals(AiErrorKind.MODEL, AiErrorKind.fromResponse(404, "unknown endpoint"))
        assertEquals(AiErrorKind.RATE_LIMIT, AiErrorKind.fromResponse(429, "too many requests"))
        for (status in listOf(503, 529)) assertEquals(AiErrorKind.OVERLOADED, AiErrorKind.fromResponse(status, ""))
    }

    @Test fun onlyAProblemWithTheKeyItselfCountsAsARejectedKey() {
        for ((status, body) in listOf(
            401 to """{"detail":"Invalid API Key"}""",
            401 to """{"message":"Unauthorized"}""",
            401 to """{"error":{"message":"Incorrect API key provided: sk-ab***yz."}}""",
            401 to """{"error":{"message":"Invalid API key for this project."}}""",
            403 to """{"error":{"message":"API key not valid. Please pass a valid API key."}}"""
        )) assertEquals(body, AiErrorKind.KEY_REJECTED, kind(status, body))
        for ((status, body) in listOf(
            403 to """{"object":"error","message":"This model is not available in your subscription tier","type":"tier_not_allowed"}""",
            403 to """{"message":"Organization is inactive."}""",
            403 to "<html>Forbidden</html>",
            401 to """{"error":{"message":"Your organization has no access to model x."}}"""
        )) assertEquals(body, AiErrorKind.ACCESS_REFUSED, kind(status, body))
    }

    private fun kind(status: Int, body: String) = ProviderReason.message(body).let { message ->
        AiErrorKind.fromResponse(status, listOfNotNull(message, body).joinToString("\n"), message)
    }

    @Test fun aReasonIsShortAndNeverRepeatsWhatWasSent() {
        val sent = okhttp3.Headers.headersOf("Authorization", "Bearer my-own-key", "X-Team", "blue team", "Content-Type", "application/json")
        fun shown(text: String) = ProviderReason.shown(text, sent)
        assertEquals("Not in your plan", shown(" Not in\n your plan. "))
        assertEquals("••• has no access, •••", shown("my-own-key has no access, blue team"))
        assertEquals("Key ••• is off", shown("Key sk-abcdef1234567890 is off"))
        assertEquals("Send application/json", shown("Send application/json"))
        assertTrue(shown("word ".repeat(100))!!.length <= 141)
        assertNull(shown("  "))
        assertNull(ProviderReason.message("<html>Forbidden</html>"))
        assertEquals("Not here", ProviderReason.message("""{"error":"Forbidden","message":"Not here"}"""))
        assertEquals("Field required", ProviderReason.message("""{"detail":[{"loc":["body"],"msg":"Field required"}]}"""))
    }

    @Test fun quotasAreNotAutomaticallyBillingFailures() {
        assertEquals(AiErrorKind.DAILY_QUOTA, AiErrorKind.fromResponse(429, "daily quota exceeded"))
        assertEquals(AiErrorKind.DAILY_QUOTA, AiErrorKind.fromResponse(429,
            """{"error":{"message":"Resource exhausted","details":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}}"""))
        assertEquals(AiErrorKind.QUOTA, AiErrorKind.fromResponse(429, "quota exceeded"))
        assertEquals(AiErrorKind.QUOTA, AiErrorKind.fromResponse(429, "insufficient_quota"))
    }

    @Test fun networkFailuresDistinguishTimeoutOfflineAndConnection() {
        assertEquals(AiErrorKind.TIMEOUT, AiError.Network(SocketTimeoutException("private host")).kind)
        assertEquals(AiErrorKind.OFFLINE, AiError.Network(UnknownHostException("private host")).kind)
        assertEquals(AiErrorKind.CONNECTION, AiError.Network(ConnectException("connection refused")).kind)
        assertEquals(AiErrorKind.TIMEOUT, AiError.Network(IOException(SocketTimeoutException())).kind)
        assertFalse(AiError.Network(IOException("private transport text")).message!!.contains("private transport"))
    }

    @Test fun unknownProviderBodiesNeverBecomeUserMessages() {
        for (status in listOf(400, 418, 500)) {
            assertEquals(AiErrorKind.GENERIC, AiErrorKind.fromResponse(status, "sensitive raw provider text"))
        }
        assertFalse(AiError.Api("sensitive raw provider text").message!!.contains("sensitive"))
    }

    @Test fun whenEverythingFailsTheMostUsefulReasonIsKept() {
        val credits = AiError.Failure(AiErrorKind.CREDITS)
        val vague = AiError.InvalidResponse
        val limit = AiError.Failure(AiErrorKind.RATE_LIMIT)

        assertSame("no backup", limit, AiError.afterAll(listOf(limit), listOf(AIProvider.GEMINI)))

        val two = listOf(AIProvider.GEMINI, AIProvider.OPENROUTER)
        val one = AiError.afterAll(listOf(limit, credits), two) as AiError.AllProvidersFailed
        assertEquals(AIProvider.GEMINI, one.primary)
        assertEquals(listOf(AIProvider.OPENROUTER), one.backups)
        assertEquals(AiErrorKind.CREDITS, one.kind)
        assertSame("Coach shows the plain reason", credits, AiError.afterAllForCoach(listOf(limit, credits), two))

        val three = two + AIProvider.GROQ
        val several = AiError.afterAllForCoach(listOf(limit, credits, vague), three) as AiError.AllProvidersFailed
        assertEquals(AiErrorKind.CREDITS, several.kind)
        assertTrue(!several.kind.isLimit)
        assertTrue(AiError.afterAll(listOf(credits, limit, vague), three).let { (it as AiError).kind.isLimit })
    }
}
