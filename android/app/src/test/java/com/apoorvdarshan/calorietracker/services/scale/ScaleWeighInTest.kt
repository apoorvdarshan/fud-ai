package com.apoorvdarshan.calorietracker.services.scale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

/**
 * When a stream of scale frames counts as one finished weigh-in, and what happens to that
 * reading next to the weights already logged. Mirrors the iOS app's `ScaleWeighInTests`.
 */
class ScaleWeighInTest {
    private val start: Instant = Instant.ofEpochSecond(1_800_000_000)
    private val day = 86_400.0

    private fun at(seconds: Double): Instant = start.plusMillis((seconds * 1000).toLong())

    private fun frame(weightKg: Double, stable: Boolean?, family: ScaleFamily = ScaleFamily.ICOMON_BROADCAST) =
        ScaleFrame(family, weightKg, stable)

    // -- Detector ------------------------------------------------------------------------

    @Test
    fun lockedFlagGivesOneReadingPerWeighIn() {
        val detector = ScaleWeighInDetector()
        assertNull(detector.take(frame(71.2, false), at(0.0)))
        assertNull(detector.take(frame(72.1, false), at(0.5)))
        assertEquals(ScaleWeighInDetector.Reading(72.35, ScaleFamily.ICOMON_BROADCAST), detector.take(frame(72.35, true), at(1.0)))
        // The scale keeps repeating its locked value.
        for (second in 1..40) assertNull(detector.take(frame(72.35, true), at(1.0 + second)))
        // Stepping off and on again inside the window is the same weigh-in.
        assertNull(detector.take(frame(72.4, true), at(100.0)))
        // Someone else is not.
        assertEquals(58.1, detector.take(frame(58.1, true), at(110.0))?.weightKg)
        // The same value well after the window is a new weigh-in.
        assertEquals(58.1, detector.take(frame(58.1, true), at(110.0 + 121))?.weightKg)
    }

    @Test
    fun everyRepeatRenewsTheWindow() {
        val detector = ScaleWeighInDetector()
        assertNotNull(detector.take(frame(72.35, true), at(0.0)))
        for (second in 1..300) assertNull(detector.take(frame(72.35, true), at(second.toDouble())))
    }

    @Test
    fun withoutAFlagTheValueHasToHold() {
        val detector = ScaleWeighInDetector()
        val readings = mutableListOf<Double>()
        listOf(40.0, 66.5, 71.9, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3, 72.3).forEachIndexed { index, weightKg ->
            detector.take(frame(weightKg, null, ScaleFamily.EUFY_BROADCAST), at(index * 0.5))?.let { readings += it.weightKg }
        }
        assertEquals(listOf(72.3), readings)

        // Six frames in half a second are enough frames but not enough time.
        val quick = ScaleWeighInDetector()
        for (index in 0 until 6) assertNull(quick.take(frame(72.3, null), at(index * 0.1)))
        assertEquals(72.3, quick.take(frame(72.3, null), at(2.6))?.weightKg)

        val wobbling = ScaleWeighInDetector()
        for (index in 0 until 40) {
            assertNull(wobbling.take(frame(if (index % 2 == 0) 72.3 else 72.4, null), at(index * 0.5)))
        }
    }

    @Test
    fun aValueThatMovesRestartsTheCount() {
        val detector = ScaleWeighInDetector()
        for (index in 0 until 5) assertNull(detector.take(frame(72.3, null), at(index.toDouble())))
        assertNull(detector.take(frame(72.4, null), at(5.0)))
        assertNull(detector.take(frame(72.3, null), at(6.0)))
    }

    @Test
    fun aScaleThatNeverSaysLockedIsBelievedOnlyForAWhile() {
        // It has a "locked" flag and goes on saying "settling".
        val detector = ScaleWeighInDetector()
        listOf(41.0, 63.2, 68.9, 69.15).forEachIndexed { index, weightKg ->
            assertNull(detector.take(frame(weightKg, false), at(index * 0.4)))
        }
        // The value stops moving. Under four seconds of that is still settling.
        for (index in 0..7) assertNull("${index * 0.5} s", detector.take(frame(69.2, false), at(2 + index * 0.5)))
        // Four seconds without moving is a finished weigh-in, whatever the flag says.
        assertEquals(69.2, detector.take(frame(69.2, false), at(6.0))?.weightKg)
        // And only one: the scale carries on, and so does the window.
        assertNull(detector.take(frame(69.2, false), at(6.5)))
        assertNull("the flag arriving late adds nothing", detector.take(frame(69.2, true), at(7.0)))

        // A scale that does lock is not kept waiting for the four seconds.
        val locking = ScaleWeighInDetector()
        assertNull(locking.take(frame(69.2, false), at(0.0)))
        assertEquals(69.2, locking.take(frame(69.2, true), at(0.5))?.weightKg)
    }

    @Test
    fun aReadingThatWasTakenBackDoesNotBlockTheNextWeighIn() {
        val detector = ScaleWeighInDetector()
        assertNotNull(detector.take(frame(72.35, true), at(0.0)))
        detector.withdrawLastReading()
        // The scale goes on repeating the value that was undone: still that weigh-in.
        for (second in 1..9) assertNull(detector.take(frame(72.35, true), at(second.toDouble())))
        // It goes quiet and then speaks again: stepped on again, at the same weight.
        val again = 9 + ScaleWeighInDetector.NEW_WEIGH_IN_PAUSE_SECONDS
        assertEquals(72.35, detector.take(frame(72.35, true), at(again))?.weightKg)
        // Which, like any weigh-in, is reported once.
        assertNull(detector.take(frame(72.35, true), at(again + 1)))
        assertNull(detector.take(frame(72.35, true), at(again + 30)))
    }

    @Test
    fun afterBeingTakenBackAChangeOfLoadStartsANewWeighInWithoutAPause() {
        val detector = ScaleWeighInDetector()
        assertNotNull(detector.take(frame(72.35, true), at(0.0)))
        detector.withdrawLastReading()
        assertNull(detector.take(frame(72.35, true), at(1.0)))
        assertNull("settling near the same weight is not a new weigh-in yet", detector.take(frame(72.3, false), at(2.0)))
        assertNull(detector.take(frame(72.35, true), at(3.0)))
        // Stepping off and on: the weight on the scale changes, then settles again.
        assertNull(detector.take(frame(28.6, false), at(4.0)))
        assertEquals(72.4, detector.take(frame(72.4, true), at(6.0))?.weightKg)
    }

    @Test
    fun afterAPauseAValueHasToHoldSteadyInItsOwnRight() {
        // A scale without a "locked" flag: six steady frames over 2.5 s make a reading.
        val detector = ScaleWeighInDetector()
        val reported = (0..6).mapNotNull { detector.take(frame(72.3, null), at(it * 0.5))?.weightKg }
        assertEquals(listOf(72.3), reported)
        detector.withdrawLastReading()

        // One packet at the same weight after the pause is not a steady weigh-in: the
        // frames counted before the pause say nothing about it.
        val again = 3 + ScaleWeighInDetector.NEW_WEIGH_IN_PAUSE_SECONDS
        assertNull(detector.take(frame(72.3, null), at(again)))
        for (index in 1..4) assertNull(detector.take(frame(72.3, null), at(again + index * 0.5)))
        assertEquals(72.3, detector.take(frame(72.3, null), at(again + 2.5))?.weightKg)

        // The same without anything having been taken back: a lone packet twenty minutes
        // on, at yesterday's weight, proves nothing either.
        val plain = ScaleWeighInDetector()
        for (index in 0..6) plain.take(frame(72.3, null), at(index * 0.5))
        assertNull(plain.take(frame(72.3, null), at(1200.0)))
        assertNull(plain.take(frame(72.3, null), at(1200.5)))
    }

    @Test
    fun withoutBeingTakenBackAPauseChangesNothing() {
        val detector = ScaleWeighInDetector()
        assertNotNull(detector.take(frame(72.35, true), at(0.0)))
        // Quiet for half a minute, then the same weight: still inside the window.
        assertNull(detector.take(frame(72.35, true), at(30.0)))
        // Taking back when nothing was reported is harmless.
        val fresh = ScaleWeighInDetector()
        fresh.withdrawLastReading()
        assertEquals(72.35, fresh.take(frame(72.35, true), at(0.0))?.weightKg)
        assertNull(fresh.take(frame(72.35, true), at(20.0)))
    }

    // -- The scale's own clock -------------------------------------------------------------

    @Test
    fun aStampNearThePhonesClockSaysNow() {
        assertTrue(ScaleClock.saysNow(start, start))
        assertTrue("a clock running a little slow", ScaleClock.saysNow(start.minusSeconds(9 * 60), start))
        assertTrue("or a little fast", ScaleClock.saysNow(start.plusSeconds(9 * 60), start))
        assertFalse(ScaleClock.saysNow(start.minusSeconds(11 * 60), start))
        assertFalse(ScaleClock.saysNow(start.plusSeconds(11 * 60), start))
        assertFalse("yesterday's weigh-in, or a clock that was never set", ScaleClock.saysNow(start.minusSeconds(86_400), start))
    }

    // -- What to do with a reading ---------------------------------------------------------

    private fun decide(weightKg: Double, entries: List<Pair<Double, Double>>, profile: Double? = null): ScaleLogDecision =
        ScaleLogDecision.decide(weightKg, start, entries.map { at(it.first) to it.second }, profile)

    @Test
    fun readingsNearTheLastWeightAreLogged() {
        assertEquals(ScaleLogDecision.LOG, decide(72.3, listOf(-day to 72.9)))
        assertEquals("3 kg is allowed", ScaleLogDecision.LOG, decide(75.9, listOf(-day to 72.9)))
        assertEquals("4% for heavier people", ScaleLogDecision.LOG, decide(124.5, listOf(-day to 120.0)))
        assertEquals("more room after eight weeks", ScaleLogDecision.LOG, decide(67.5, listOf(-56 * day to 72.9)))
    }

    @Test
    fun readingsFarFromTheLastWeightAreAskedAbout() {
        assertEquals("someone else on the scale", ScaleLogDecision.ASK, decide(58.2, listOf(-day to 72.9)))
        assertEquals(ScaleLogDecision.ASK, decide(125.5, listOf(-day to 120.0)))
        assertEquals("never more than 15 kg without asking", ScaleLogDecision.ASK, decide(55.0, listOf(-900 * day to 72.9)))
        // The latest entry is the reference, not whichever happens to be closest.
        assertEquals(ScaleLogDecision.ASK, decide(60.0, listOf(-400 * day to 60.0, -day to 72.9)))
    }

    @Test
    fun theSameWeighInIsNotLoggedTwice() {
        assertEquals("typed in, or imported, two minutes ago", ScaleLogDecision.ALREADY_LOGGED, decide(72.35, listOf(-120.0 to 72.3)))
        assertEquals(ScaleLogDecision.ALREADY_LOGGED, decide(72.35, listOf(30.0 to 72.4)))
        assertEquals("eleven minutes ago is another weigh-in", ScaleLogDecision.LOG, decide(72.35, listOf(-11 * 60.0 to 72.3)))
        assertEquals("a different value is another weigh-in", ScaleLogDecision.LOG, decide(72.35, listOf(-120.0 to 72.6)))
    }

    @Test
    fun withoutHistoryTheProfileWeightIsTheReference() {
        assertEquals(ScaleLogDecision.LOG, decide(72.3, emptyList(), profile = 73.0))
        assertEquals(ScaleLogDecision.ASK, decide(58.0, emptyList(), profile = 73.0))
        assertEquals(ScaleLogDecision.ASK, decide(72.3, emptyList()))
        assertEquals(ScaleLogDecision.ASK, decide(72.3, emptyList(), profile = 0.0))
    }

    @Test
    fun allowedChangeGrowsWithTimeUpToALimit() {
        assertTrue(abs(ScaleLogDecision.allowedChange(70.0, 0.0) - 3) < 0.0001)
        assertTrue(abs(ScaleLogDecision.allowedChange(70.0, 14.0) - 4) < 0.0001)
        assertTrue(abs(ScaleLogDecision.allowedChange(120.0, 0.0) - 4.8) < 0.0001)
        assertEquals(15.0, ScaleLogDecision.allowedChange(70.0, 5_000.0), 0.0)
        assertTrue("a future-dated entry gives no extra room", abs(ScaleLogDecision.allowedChange(70.0, -3.0) - 3) < 0.0001)
    }

    // -- The scale's own app mirroring the weigh-in into Health Connect --------------------

    @Test
    fun aCopyOfAScaleWeighInIsToldByWeightAndTime() {
        assertTrue(ScaleEcho.matches(72.3, at(0.0), 72.35, at(0.0)))
        assertTrue(ScaleEcho.matches(72.49, at(150 * 60.0), 72.35, at(0.0)))
        assertTrue(ScaleEcho.matches(72.22, at(-170 * 60.0), 72.35, at(0.0)))
        assertTrue("three hours to the second", ScaleEcho.matches(72.3, at(3 * 3600.0), 72.35, at(0.0)))
        assertFalse("further away than a rounding difference", ScaleEcho.matches(72.9, at(3600.0), 72.35, at(0.0)))
        assertFalse("that evening is another weigh-in", ScaleEcho.matches(72.3, at(13 * 3600.0), 72.35, at(0.0)))
        assertFalse(ScaleEcho.matches(72.3, at(3 * 3600.0 + 60), 72.35, at(0.0)))
    }
}
