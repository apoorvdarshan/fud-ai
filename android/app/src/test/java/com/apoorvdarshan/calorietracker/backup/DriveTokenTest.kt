package com.apoorvdarshan.calorietracker.backup

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DriveTokenTest {
    private fun refused(code: Int) = CloudBackupDriveException(CloudBackupDriveFailure.UPLOAD, code, "HTTP $code")

    @Test fun aRenewedTokenIsUsedInsteadOfTheStoredOne() = runTest {
        assertEquals("new", withDriveToken("old", renew = { "new" }) { it })
    }

    @Test fun theStoredTokenIsUsedWhenGoogleHasNoAnswer() = runTest {
        assertEquals("old", withDriveToken("old", renew = { null }) { it })
    }

    @Test fun aRefusedTokenIsReplacedOnce() = runTest {
        val rejected = mutableListOf<String?>()
        val used = withDriveToken(
            stored = null,
            renew = { rejected += it; if (it == null) "expired" else "fresh" },
        ) { token -> if (token == "expired") throw refused(401) else token }
        assertEquals("fresh", used)
        assertEquals(listOf(null, "expired"), rejected)
    }

    @Test fun signInIsOnlyAskedForWhenNoTokenWorks() {
        assertThrows(CloudBackupSignInRequiredException::class.java) {
            runTest { withDriveToken(null, renew = { null }) { it } }
        }
        assertThrows(CloudBackupSignInRequiredException::class.java) {
            runTest { withDriveToken("a", renew = { "b" }) { throw refused(401) } }
        }
    }

    @Test fun otherDriveErrorsAreNotRetried() {
        var calls = 0
        assertThrows(CloudBackupDriveException::class.java) {
            runTest { withDriveToken("a", renew = { "b" }) { calls++; throw refused(500) } }
        }
        assertEquals(1, calls)
    }
}
