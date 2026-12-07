package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The gate in front of every hosted request, and where its errors are sent. */
class HostedAiAccessTest {
    private class MemoryPersistence : QuotaSnapshotPersistence {
        var value: String? = null
        override fun load(): String? = value
        override fun save(value: String) { this.value = value }
    }

    private val quota = HostedQuotaStore(MemoryPersistence(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
        error("the gate never fetches")
    }
    private var entitlement = HostedEntitlement(loaded = true)
    private val access = HostedAiAccess(
        client = HostedAiClient(userId = { null }, quota = quota, client = OkHttpClient()),
        entitlement = { entitlement },
        freeActionsRemaining = { quota.freeActionsRemaining }
    )

    private fun freeScansUsed(used: Int) = quota.apply(
        HostedQuotaSnapshot("none", HostedAiConstants.FREE_USAGE_DAY, used, HostedAiConstants.FREE_ACTIONS, 0),
        quota.nextRequestSequence()
    )

    private fun blocked(): AiError.Hosted? = try {
        access.requireEntitlement()
        null
    } catch (e: AiError.Hosted) {
        e
    }

    @Test
    fun withoutAPlanTheFreeScansLetARequestThrough() {
        // Nothing heard from the Worker yet: all three are assumed left, and it has the last word.
        assertNull(blocked())
        freeScansUsed(1)
        assertNull(blocked())
        freeScansUsed(2)
        assertNull(blocked())
    }

    @Test
    fun withoutAPlanAndWithNoFreeScansLeftTheRequestIsStoppedHere() {
        freeScansUsed(3)
        val error = blocked()
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, error?.kind)
        assertEquals("subscription_required", error?.code)
        assertEquals(
            "Your free scans are used up. Subscribe to Plus, or switch to your own key in Settings → AI Access.",
            error?.message
        )
    }

    @Test
    fun aPlanPassesWhateverTheFreeScansSay() {
        freeScansUsed(3)
        entitlement = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
        assertNull(blocked())
        entitlement = HostedEntitlement(HostedPlan.PRO, "pro", "yearly", isPlayStore = true, loaded = true)
        assertNull(blocked())
    }

    @Test
    fun aPlanThatLapsedStartsOnTheFreeScans() {
        // The plan's numbers are still cached; they are not the free scans.
        quota.apply(HostedQuotaSnapshot("plus", "2026-10-08", 30, 30, 0), quota.nextRequestSequence())
        assertNull(blocked())
        freeScansUsed(3)
        assertTrue(blocked() != null)
    }

    @Test
    fun anUnansweredEntitlementIsNotTreatedAsNoPlan() {
        freeScansUsed(3)
        entitlement = HostedEntitlement(loaded = false)
        assertNull(blocked())
    }

    @Test
    fun theStoppedRequestOpensThePaywall() {
        freeScansUsed(3)
        val router = HostedUiRouter()
        assertTrue(router.handle(blocked()))
        assertEquals(HostedPrompt.Paywall, router.prompt.value)
        router.dismiss()
        assertNull(router.prompt.value)
        // Other failures keep their own message.
        assertFalse(router.handle(AiError.Hosted(AiErrorKind.HOSTED_RATE_LIMITED, "rate_limited", 429)))
        assertFalse(router.handle(null))
        assertNull(router.prompt.value)
    }
}
