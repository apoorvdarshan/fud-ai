package com.apoorvdarshan.calorietracker.services.hosted

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

class HostedQuotaStoreTest {

    private class MemoryPersistence(var value: String? = null) : QuotaSnapshotPersistence {
        override fun load(): String? = value
        override fun save(value: String) { this.value = value }
    }

    private fun snapshot(plan: String = "plus", day: String = "2026-10-08", used: Int = 3, limit: Int = 30, credits: Int = 50) =
        HostedQuotaSnapshot(plan, day, used, limit, credits)

    /** What the Worker reports for someone without a plan. */
    private fun freeScans(used: Int, credits: Int = 0) =
        HostedQuotaSnapshot("none", HostedAiConstants.FREE_USAGE_DAY, used, HostedAiConstants.FREE_ACTIONS, credits)

    private fun store(
        persistence: QuotaSnapshotPersistence = MemoryPersistence(),
        now: Instant = Instant.parse("2026-10-08T12:00:00Z"),
        onReported: (HostedQuotaSnapshot) -> Unit = {},
        fetch: suspend (Boolean) -> HostedQuotaSnapshot = { snapshot() }
    ) = HostedQuotaStore(
        persistence, CoroutineScope(SupervisorJob() + Dispatchers.Default), { now }, onReported = onReported, fetch = fetch
    )

    @Test
    fun headersNeedAllFiveFieldsAndAreCaseInsensitive() {
        val headers = mapOf(
            "x-fud-quota-plan" to "pro",
            "x-fud-quota-day" to "2026-10-08",
            "x-fud-quota-daily-used" to "4",
            "x-fud-quota-daily-limit" to "60",
            "x-fud-quota-credits" to "150"
        )
        val parsed = HostedQuotaSnapshot.fromHeaders { headers[it.lowercase()] }
        assertEquals(snapshot("pro", used = 4, limit = 60, credits = 150), parsed)
        assertNull(HostedQuotaSnapshot.fromHeaders { if (it == "X-Fud-Quota-Credits") null else headers[it.lowercase()] })
        assertNull(HostedQuotaSnapshot.fromHeaders { if (it == "X-Fud-Quota-Plan") "gold" else headers[it.lowercase()] })
    }

    @Test
    fun decodeRejectsUnknownPlansAndKeepsValidJson() {
        assertNull(HostedQuotaSnapshot.decode("""{"plan":"gold","day":"2026-10-08","dailyUsed":0,"dailyLimit":0,"creditBank":0}"""))
        assertEquals(snapshot(), HostedQuotaSnapshot.decode(HostedQuotaSnapshot.encode(snapshot())))
    }

    @Test
    fun theFreeScansDayIsValidOnlyWithoutAPlan() {
        // The Worker's constants (web/hosted-ai-ledger.ts).
        assertEquals(3, HostedAiConstants.FREE_ACTIONS)
        assertEquals("free-scans", HostedAiConstants.FREE_USAGE_DAY)

        val json = """{"plan":"none","day":"free-scans","dailyUsed":2,"dailyLimit":3,"creditBank":0}"""
        assertEquals(freeScans(used = 2), HostedQuotaSnapshot.decode(json))
        assertEquals(freeScans(used = 2), HostedQuotaSnapshot.decode(HostedQuotaSnapshot.encode(freeScans(used = 2))))
        val headers = mapOf(
            "X-Fud-Quota-Plan" to "none",
            "X-Fud-Quota-Day" to "free-scans",
            "X-Fud-Quota-Daily-Used" to "3",
            "X-Fud-Quota-Daily-Limit" to "3",
            "X-Fud-Quota-Credits" to "0"
        )
        assertEquals(freeScans(used = 3), HostedQuotaSnapshot.fromHeaders { headers[it] })

        // A plan always counts a real day, and no other word stands in for one.
        assertNull(HostedQuotaSnapshot.decode(json.replace("none", "plus")))
        assertNull(HostedQuotaSnapshot.fromHeaders { if (it == "X-Fud-Quota-Plan") "pro" else headers[it] })
        assertNull(HostedQuotaSnapshot.decode(json.replace("free-scans", "free-scan")))
        // A snapshot cached before the free scans existed still reads.
        assertEquals(
            snapshot("none", used = 0, limit = 0),
            HostedQuotaSnapshot.decode("""{"plan":"none","day":"2026-10-08","dailyUsed":0,"dailyLimit":0,"creditBank":50}""")
        )
    }

    @Test
    fun withoutAPlanTheNumbersAreTheFreeScansAndNeverRollOver() {
        val persistence = MemoryPersistence()
        val quota = store(persistence)
        // Until the Worker has said otherwise, all three are left.
        assertEquals(freeScans(used = 0), quota.snapshotFor(HostedPlan.NONE))
        assertEquals(3, quota.freeActionsRemaining)

        quota.apply(freeScans(used = 2), quota.nextRequestSequence())
        assertEquals(1, quota.freeActionsRemaining)
        // Days later the count is the same, and the snapshot is returned as it is: this is
        // not a daily allowance.
        val later = store(persistence, now = Instant.parse("2027-01-01T00:00:00Z"))
        assertEquals(freeScans(used = 2), later.snapshotFor(HostedPlan.NONE))
        assertEquals(1, later.freeActionsRemaining)

        quota.apply(freeScans(used = 3), quota.nextRequestSequence())
        assertEquals(0, quota.freeActionsRemaining)
        // More used than the limit never counts below zero.
        quota.apply(freeScans(used = 4), quota.nextRequestSequence())
        assertEquals(0, quota.freeActionsRemaining)

        // A plan's numbers are not mistaken for the free scans; its credits are kept.
        quota.apply(snapshot(used = 30, credits = 7), quota.nextRequestSequence())
        assertEquals(freeScans(used = 0, credits = 7), quota.snapshotFor(HostedPlan.NONE))
        assertEquals(3, quota.freeActionsRemaining)
        // Neither is a no-plan snapshot from before the free scans existed.
        quota.apply(snapshot("none", used = 0, limit = 0), quota.nextRequestSequence())
        assertEquals(3, quota.freeActionsRemaining)
    }

    @Test
    fun aPlanIsNotShownTheFreeScans() {
        val quota = store(MemoryPersistence(HostedQuotaSnapshot.encode(freeScans(used = 3, credits = 50))))
        // Someone who just subscribed sees the plan's own allowance, untouched.
        assertEquals(snapshot(used = 0), quota.snapshotFor(HostedPlan.PLUS))
    }

    @Test
    fun utcDayKeyIgnoresLocalTimeZone() {
        // 23:30 at UTC-8 is already the next UTC day.
        assertEquals("2026-10-09", HostedQuotaSnapshot.utcDayKey(Instant.parse("2026-10-09T07:30:00Z")))
    }

    @Test
    fun snapshotForRollsOverAndHandlesPlanChanges() {
        val persistence = MemoryPersistence(HostedQuotaSnapshot.encode(snapshot(day = "2026-10-07", used = 29)))
        val quota = store(persistence)
        // A new UTC day zeroes usage but keeps credits.
        assertEquals(snapshot(used = 0), quota.snapshotFor(HostedPlan.PLUS))
        // A different plan uses that plan's limit and keeps credits.
        assertEquals(snapshot("pro", used = 0, limit = 60), quota.snapshotFor(HostedPlan.PRO))
    }

    @Test
    fun olderResponsesNeverOverwriteNewerOnes() {
        val quota = store()
        val first = quota.nextRequestSequence()
        val second = quota.nextRequestSequence()
        quota.apply(snapshot(used = 5), second)
        quota.apply(snapshot(used = 2), first)
        assertEquals(5, quota.snapshot.value?.dailyUsed)
        // ...unless the late response is from a newer UTC day.
        quota.apply(snapshot(day = "2026-10-09", used = 0), first)
        assertEquals("2026-10-09", quota.snapshot.value?.day)
    }

    @Test
    fun aDifferentPlanIsJudgedBySequenceNotByDay() {
        val quota = store()
        val beforeSubscribing = quota.nextRequestSequence()
        val late = quota.nextRequestSequence()
        val afterSubscribing = quota.nextRequestSequence()
        quota.apply(freeScans(used = 3), beforeSubscribing)
        // A later response replaces the free scans with the plan's numbers...
        quota.apply(snapshot(), afterSubscribing)
        assertEquals("plus", quota.snapshot.value?.plan)
        // ...and an earlier one arriving late does not bring them back, although
        // "free-scans" sorts after every date.
        quota.apply(freeScans(used = 3), late)
        assertEquals(snapshot(), quota.snapshot.value)

        // The other way round: a plan's response from before the plan lapsed.
        val lapsed = store()
        val whileSubscribed = lapsed.nextRequestSequence()
        val afterLapsing = lapsed.nextRequestSequence()
        lapsed.apply(freeScans(used = 1), afterLapsing)
        lapsed.apply(snapshot(day = "2026-10-09"), whileSubscribed)
        assertEquals(freeScans(used = 1), lapsed.snapshot.value)
        // Plus to Pro on a later day is a different plan too.
        val upgraded = store()
        val onPlus = upgraded.nextRequestSequence()
        val onPro = upgraded.nextRequestSequence()
        upgraded.apply(snapshot("pro", limit = 60), onPro)
        upgraded.apply(snapshot(day = "2026-10-09"), onPlus)
        assertEquals("pro", upgraded.snapshot.value?.plan)
    }

    @Test
    fun theFreeScansAreOrderedBySequenceAlone() {
        val quota = store()
        val first = quota.nextRequestSequence()
        val second = quota.nextRequestSequence()
        quota.apply(freeScans(used = 2), second)
        quota.apply(freeScans(used = 1), first)
        assertEquals(1, quota.freeActionsRemaining)
        assertFalse(isNewerDay(freeScans(used = 1), freeScans(used = 2)))
        // Their day is not a date, so it is never a newer one, whichever side it is on.
        assertFalse(isNewerDay(freeScans(used = 0), snapshot("none", used = 0, limit = 0)))
        assertFalse(isNewerDay(snapshot("none", used = 0, limit = 0), freeScans(used = 0)))
        assertTrue(isNewerDay(snapshot(day = "2026-10-09"), snapshot()))
        assertFalse(isNewerDay(snapshot(), snapshot()))
        assertFalse(isNewerDay(snapshot("pro", day = "2026-10-09"), snapshot()))
    }

    @Test
    fun everySnapshotThatIsKeptIsReportedAndTheSavedOneIsNot() = runBlocking {
        val reported = mutableListOf<HostedQuotaSnapshot>()
        // One saved by an earlier launch is old news.
        val persistence = MemoryPersistence(HostedQuotaSnapshot.encode(freeScans(used = 3)))
        val quota = store(persistence, onReported = { reported += it }) { freeScans(used = 3) }
        assertEquals(emptyList<HostedQuotaSnapshot>(), reported)

        val first = quota.nextRequestSequence()
        val second = quota.nextRequestSequence()
        quota.apply(freeScans(used = 3), second)
        // The same numbers again are still the Worker speaking.
        assertEquals(listOf(freeScans(used = 3)), reported)
        // A response that arrives too late is dropped, and so not reported.
        quota.apply(freeScans(used = 2), first)
        assertEquals(1, reported.size)
        // What a refresh fetches is reported like any other.
        quota.refresh().getOrThrow()
        assertEquals(listOf(freeScans(used = 3), freeScans(used = 3)), reported)
    }

    @Test
    fun appliedSnapshotsPersistAcrossInstances() {
        val persistence = MemoryPersistence()
        store(persistence).apply(snapshot(credits = 400), 1)
        assertEquals(400, store(persistence).snapshot.value?.creditBank)
    }

    @Test
    fun concurrentRefreshesShareOneRequest() = runBlocking {
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val quota = store { calls.incrementAndGet(); gate.await(); snapshot() }
        val a = async(Dispatchers.Default) { quota.refresh() }
        val b = async(Dispatchers.Default) { quota.refresh() }
        waitUntil { calls.get() == 1 }
        yield()
        gate.complete(Unit)
        a.await(); b.await()
        assertEquals(1, calls.get())
    }

    @Test
    fun forcedRefreshNeedsARunThatStartedAfterIt() = runBlocking {
        val forcedFlags = mutableListOf<Boolean>()
        val firstGate = CompletableDeferred<Unit>()
        val quota = store { forced ->
            synchronized(forcedFlags) { forcedFlags += forced }
            if (forcedFlags.size == 1) firstGate.await()
            snapshot()
        }
        // A forced run is already in flight (e.g. a purchase), then another purchase forces again.
        val first = async(Dispatchers.Default) { quota.refresh(force = true) }
        waitUntil { synchronized(forcedFlags) { forcedFlags.size == 1 } }
        val second = async(Dispatchers.Default) { quota.refresh(force = true) }
        yield()
        firstGate.complete(Unit)
        first.await(); second.await()
        assertEquals(listOf(true, true), synchronized(forcedFlags) { forcedFlags.toList() })
    }

    private suspend fun waitUntil(condition: () -> Boolean) {
        withTimeout(5_000) { while (!condition()) yield() }
    }
}
