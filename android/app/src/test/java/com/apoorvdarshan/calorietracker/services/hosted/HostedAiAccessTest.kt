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

    private fun blocked(automatic: Boolean = false): AiError.Hosted? = try {
        access.requireEntitlement(automatic)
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
    fun automaticWorkNeverRunsOnTheFreeScans() {
        // All three are left, and still the app's own work does not go to the Worker.
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, blocked(automatic = true)?.kind)
        freeScansUsed(1)
        assertEquals("subscription_required", blocked(automatic = true)?.code)
        freeScansUsed(3)
        assertTrue(blocked(automatic = true) != null)
        // What the user starts by hand may still use one while any are left.
        freeScansUsed(2)
        assertNull(blocked())
        assertTrue(access.needsPlan(isHosted = true))
    }

    @Test
    fun automaticWorkRunsOnAPlan() {
        freeScansUsed(3)
        entitlement = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
        assertNull(blocked(automatic = true))
        assertFalse(access.needsPlan(isHosted = true))
        entitlement = HostedEntitlement(HostedPlan.PRO, "pro", "yearly", isPlayStore = true, loaded = true)
        assertNull(blocked(automatic = true))
    }

    @Test
    fun nobodyIsTreatedAsWithoutAPlanBeforeRevenueCatHasAnswered() {
        assertTrue(hostedNeedsPlan(isHosted = true, loaded = true, isEntitled = false))
        // The first moments after launch: a subscriber's plan is not known yet.
        assertFalse(hostedNeedsPlan(isHosted = true, loaded = false, isEntitled = false))
        assertFalse(hostedNeedsPlan(isHosted = true, loaded = true, isEntitled = true))
        assertFalse(hostedNeedsPlan(isHosted = false, loaded = true, isEntitled = false))
        assertFalse(hostedNeedsPlan(isHosted = false, loaded = false, isEntitled = false))
    }

    @Test
    fun untilRevenueCatHasAnsweredAutomaticWorkGoesToTheWorker() {
        // A subscriber's weekly run, or the follow-up to their scan, in the first moments
        // after launch. Stopped here it would be lost; the Worker knows their plan.
        entitlement = HostedEntitlement(loaded = false)
        assertNull(blocked(automatic = true))
        assertFalse(access.needsPlan(isHosted = true))
        // Whatever an earlier launch saved about the free scans.
        freeScansUsed(3)
        assertNull(blocked(automatic = true))
        assertNull(blocked())
        // Its answer is what stops the app's own work: there is no plan.
        entitlement = HostedEntitlement(loaded = true)
        assertEquals(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, blocked(automatic = true)?.kind)
        assertTrue(access.needsPlan(isHosted = true))
        assertFalse("on their own key nobody needs a plan", access.needsPlan(isHosted = false))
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
    fun photosPerRequestFollowThePlan() {
        // No plan: the free scans' 3. Plus and Pro: the usual 10 (#801).
        assertEquals(3, access.maxImages())
        entitlement = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
        assertEquals(10, access.maxImages())
        entitlement = HostedEntitlement(HostedPlan.PRO, "pro", "yearly", isPlayStore = true, loaded = true)
        assertEquals(10, access.maxImages())
        // Until RevenueCat has answered no plan is known, and the Worker would refuse more than 3.
        entitlement = HostedEntitlement(loaded = false)
        assertEquals(3, access.maxImages())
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
