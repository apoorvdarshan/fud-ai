package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionStatusTest {
    @Test fun readyNeverLooksLikeAPassedTest() {
        assertNull(ConnectionStatus.Ready.icon)
        assertNotNull(ConnectionStatus.Connected.icon)
        assertNotEquals(ConnectionStatus.Ready.label, ConnectionStatus.Connected.label)
        assertNotEquals(ConnectionStatus.Connected.icon, ConnectionStatus.Failed(Exception()).icon)
    }

    @Test fun aFailedTestSaysWhyInTheAppsOwnWords() {
        fun kind(error: Throwable) = ConnectionStatus.Failed(error).error.kind
        fun answered(status: Int, raw: String) = AiError.Api(raw, AiErrorKind.fromResponse(status, raw))
        assertEquals(AiErrorKind.KEY_REJECTED, kind(answered(401, "wrong key sk-secret")))
        assertEquals(AiErrorKind.CREDITS, kind(answered(402, "")))
        assertEquals(AiErrorKind.DAILY_QUOTA, kind(answered(429, "daily quota exceeded")))
        assertEquals(AiErrorKind.MODEL, kind(answered(404, "")))
        assertEquals(AiErrorKind.TIMEOUT, kind(AiError.Network(SocketTimeoutException())))
        assertEquals(AiErrorKind.OFFLINE, kind(AiError.Network(UnknownHostException())))
        // Anything unexpected gets the general message, never its own text.
        assertEquals(AiErrorKind.GENERIC, kind(IllegalStateException("sk-secret")))
        for (error in listOf(answered(401, "wrong key sk-secret"), IllegalStateException("sk-secret"))) {
            assertFalse(ConnectionStatus.Failed(error).error.message!!.contains("sk-secret"))
        }
    }
}
