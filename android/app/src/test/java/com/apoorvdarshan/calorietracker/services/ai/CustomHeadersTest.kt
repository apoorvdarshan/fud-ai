package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.data.cleanKey
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CustomHeadersTests.swift checks the same rules on the iPhone. */
class CustomHeadersTest {
    private fun problem(name: String, value: String = "x") = CustomHeaders.problem(listOf(CustomHeader(name, value)), 0)

    @Test fun namesAndValuesFollowTheHttpRules() {
        for (name in listOf("X-Session", "x_api.key", "Authorization", "User-Agent")) assertNull(name, problem(name))
        for (name in listOf("", "X Session", "X:Y", "Größe", "X\n")) assertEquals(name, CustomHeaders.Problem.NAME, problem(name))
        for (name in listOf("Host", "content-length", "Content-Type", "TRANSFER-ENCODING", "Connection", "Proxy-Authorization")) {
            assertEquals(name, CustomHeaders.Problem.NOT_ALLOWED, problem(name))
        }
        for (value in listOf("", "a\r\nX-Evil: 1", "a\u0000", "a\tb", "café")) {
            assertEquals(value, CustomHeaders.Problem.VALUE, problem("X-A", value))
        }
        assertNull(problem("X-A", "Bearer {{session_id}} ~!"))
        assertEquals(CustomHeaders.Problem.TOO_LONG, problem("X".repeat(101)))
        assertEquals(CustomHeaders.Problem.TOO_LONG, problem("X-A", "x".repeat(4001)))
    }

    @Test fun aNameCanBeUsedOnce() {
        val headers = listOf(CustomHeader("X-Team", "a"), CustomHeader("x-team", "b"))
        assertNull(CustomHeaders.problem(headers, 0))
        assertEquals(CustomHeaders.Problem.REPEATED, CustomHeaders.problem(headers, 1))
    }

    @Test fun savingDropsEmptyRowsAndPastedExtras() {
        assertEquals(
            listOf(CustomHeader("X-A", "one two"), CustomHeader("", "b")),
            CustomHeaders.cleaned(listOf(CustomHeader(" X-A\u200B", "\uFEFFone two\n"), CustomHeader(" ", ""), CustomHeader("", "b")))
        )
        assertFalse(CustomHeader("X-A", "secret").toString().contains("secret"))
    }

    @Test fun pastedKeysLoseSpacesLineBreaksAndInvisibleCharacters() {
        assertEquals("abcDEF123", cleanKey(" \uFEFFabc\u200BDEF\r\n123\u00A0\u2060"))
        assertEquals("sk-or_v1.x", cleanKey("sk-or_v1.x"))
    }

    @Test fun headersReplaceTheAppsOwnAndSessionsStayTogether() = MockWebServer().use { server ->
        repeat(4) { server.enqueue(MockResponse()) }
        val headers = listOf(CustomHeader("authorization", "Token mine"), CustomHeader("X-Session", "chat-{{session_id}}"))
        fun send() = runBlocking { post(server, CustomHeaders.add(headers, OkHttpClient(), server.url("/v1").toString())) }
        val first = send()
        assertEquals(listOf("Token mine"), first.headers.values("Authorization"))
        assertNotEquals("a new task", first.getHeader("X-Session"), send().getHeader("X-Session"))

        val ids = runBlocking {
            AiSession.run("one") {
                List(2) { post(server, CustomHeaders.add(headers, OkHttpClient(), server.url("/v1").toString())).getHeader("X-Session") }
            }
        }
        assertEquals(listOf("chat-one", "chat-one"), ids)
    }

    @Test fun oneTaskKeepsItsIdInTheTasksInsideIt() = runBlocking {
        AiSession.run {
            val id = AiSession.id()
            assertEquals(id, AiSession.id())
            assertEquals(id, AiSession.run { AiSession.id() })
        }
        assertNotEquals(AiSession.run { AiSession.id() }, AiSession.run { AiSession.id() })
    }

    @Test fun aRedirectToAnotherServerGetsNoHeaders() = MockWebServer().use { home ->
        MockWebServer().use { other ->
            val headers = listOf(CustomHeader("X-Secret", "value"), CustomHeader("Authorization", "Token mine"))
            home.enqueue(MockResponse().setResponseCode(307).setHeader("Location", home.url("/moved")))
            home.enqueue(MockResponse().setResponseCode(307).setHeader("Location", other.url("/elsewhere")))
            other.enqueue(MockResponse())
            runBlocking { post(home, CustomHeaders.add(headers, OkHttpClient(), home.url("/v1").toString())) }
            assertEquals("value", home.takeRequest().getHeader("X-Secret"))
            val elsewhere = other.takeRequest()
            assertNull(elsewhere.getHeader("X-Secret"))
            assertNull(elsewhere.getHeader("Authorization"))
        }
    }

    private fun post(server: MockWebServer, client: OkHttpClient): RecordedRequest {
        client.newCall(
            Request.Builder().url(server.url("/v1/chat/completions")).header("Authorization", "Bearer key").post("{}".toRequestBody()).build()
        ).execute().close()
        return server.takeRequest()
    }
}
