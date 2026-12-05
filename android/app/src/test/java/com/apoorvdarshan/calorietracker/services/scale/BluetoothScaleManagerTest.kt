package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.data.BLUETOOTH_SCALE_PAIRED_KEY
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID
import kotlin.math.abs

/**
 * How a weigh-in from a Bluetooth scale sits next to the rest of the weight history, what
 * the feature saves, and what it asks of the radio. Mirrors the iOS app's
 * `BluetoothScaleTests`. Bluetooth itself is not exercised: a stand-in takes its place.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BluetoothScaleManagerTest {
    private val start: Instant = Instant.parse("2026-12-05T07:30:00Z")
    private val day = 86_400.0

    private fun at(seconds: Double): Instant = start.plusMillis((seconds * 1000).toLong())

    // -- Stand-ins -----------------------------------------------------------------------

    private class Settings : ScaleSettings {
        val savedEnabled = MutableStateFlow(false)
        val savedScale = MutableStateFlow<String?>(null)
        override val enabled: Flow<Boolean> = savedEnabled
        override val pairedScale: Flow<String?> = savedScale
        override suspend fun setEnabled(enabled: Boolean) {
            savedEnabled.value = enabled
        }

        override suspend fun setPairedScale(encoded: String?) {
            savedScale.value = encoded
        }
    }

    /** A weight history that keeps the profile in step with its latest entry, as the app's does. */
    private class Journal(entries: List<WeightEntry>, var profileKg: Double? = null) : ScaleJournal {
        val entries = entries.toMutableList()
        var fails = false

        override suspend fun weights(): List<WeightEntry> = entries.toList()
        override suspend fun profileWeightKg(): Double? = profileKg
        override suspend fun add(entry: WeightEntry) {
            check(!fails) { "the history could not be written" }
            entries += entry
            profileKg = entries.maxBy { it.date }.weightKg
        }

        override suspend fun delete(id: UUID) {
            entries.removeAll { it.id == id }
            entries.maxByOrNull { it.date }?.let { profileKg = it.weightKg }
        }

        override suspend fun setProfileWeightKg(weightKg: Double) {
            profileKg = weightKg
        }

        val fromScale: List<WeightEntry> get() = entries.filter { it.source == WeightEntry.BLUETOOTH_SCALE_SOURCE }

        var who: ScaleBody? = ScaleBody(heightCm = 170.0, male = true, trained = false)
        val fats = mutableListOf<BodyFatEntry>()
        override suspend fun body(): ScaleBody? = who
        override suspend fun bodyFats(): List<BodyFatEntry> = fats.toList()
        override suspend fun addBodyFat(entry: BodyFatEntry) {
            fats += entry
            profileFat = entry.bodyFatFraction
        }

        override suspend fun deleteBodyFat(id: UUID) {
            fats.removeAll { it.id == id }
        }

        var profileFat: Double? = null
        override suspend fun profileBodyFat(): Double? = profileFat
        override suspend fun setProfileBodyFat(fraction: Double?) {
            profileFat = fraction
        }
    }

    private class Radio : ScaleRadio {
        override var events: ScaleRadioEvents? = null
        var available = ScaleAvailability.READY
        var asked = 0
        var isWatching = false
        var isListening = false
        var isAttentive = false
        var canConnect = true
        val connections = mutableListOf<String>()
        var disconnections = 0

        override fun availability(): ScaleAvailability {
            asked += 1
            return available
        }

        override fun watchState(watching: Boolean) {
            isWatching = watching
        }

        override fun listen(listening: Boolean, attentive: Boolean) {
            isListening = listening
            isAttentive = attentive
        }

        override fun connect(id: String): Boolean {
            if (canConnect) connections += id
            return canConnect
        }

        override fun disconnect() {
            disconnections += 1
        }
    }

    private class Fixture(
        val scope: TestScope,
        entries: List<WeightEntry>,
        profileKg: Double?,
        val settings: Settings = Settings(),
    ) {
        val journal = Journal(entries, profileKg)
        val radio = Radio()
        var now: Instant = Instant.parse("2026-12-05T07:30:00Z")
        val manager = BluetoothScaleManager(scope.backgroundScope, settings, journal, radio) { now }

        val state get() = manager.state.value

        /** Lets everything that is due run: saving, judging, logging. Timers stay where they are. */
        fun settle() = scope.runCurrent()

        fun receive(frame: ScaleFrame, at: Instant) {
            manager.receive(frame, at)
            settle()
        }

        fun heard(advertisement: ScaleAdvertisement, id: String, connectable: Boolean = false, signal: Int = -61, at: Instant = now): Boolean =
            manager.heard(advertisement, id, connectable, signal, at).also { settle() }

        fun enable() {
            manager.setEnabled(true)
            settle()
        }

        fun pair(candidate: ScaleCandidate) {
            manager.pair(candidate)
            settle()
        }

        /** A manager that starts from what this one saved, as after a relaunch. */
        fun relaunched(): Fixture = Fixture(scope, journal.entries, journal.profileKg, settings).also { it.settle() }
    }

    private fun scaleTest(
        entries: List<WeightEntry> = emptyList(),
        profileKg: Double? = null,
        body: Fixture.() -> Unit,
    ) = runTest {
        Fixture(this, entries, profileKg).apply {
            settle()
            body()
        }
    }

    private fun frame(weightKg: Double, stable: Boolean?) = ScaleFrame(ScaleFamily.ICOMON_BROADCAST, weightKg, stable)

    private val fitdaysScale = ScaleCandidate("A0:85:5D:2B:25:33", "AAA044", ScaleFamily.ICOMON_BROADCAST, null, -61)
    private val standardScale = ScaleCandidate("C4:11:22:33:44:55", "Scale", ScaleFamily.BLUETOOTH_STANDARD, null, -55)

    // -- A weigh-in --------------------------------------------------------------------

    @Test
    fun aFinishedWeighInIsLoggedOnceAndCanBeUndone() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        receive(frame(71.8, false), at(0.0))
        assertEquals("the settling weight is shown", 71.8, state.liveWeightKg)
        assertEquals("and not logged", 1, journal.entries.size)
        assertNull(state.notice)

        receive(frame(72.354, true), at(2.0))
        val logged = journal.fromScale.single()
        assertEquals(2, journal.entries.size)
        assertEquals("rounded to 10 g", 72.35, logged.weightKg, 0.0)
        assertEquals("stamped with the moment the scale reported it", at(2.0), logged.date)
        assertEquals(ScaleNotice.Logged(logged.id, 72.35), state.notice)

        // The scale keeps repeating its locked value, and the user steps back on.
        for (second in 3..30) receive(frame(72.354, true), at(second.toDouble()))
        receive(frame(72.4, true), at(60.0))
        assertEquals(2, journal.entries.size)

        manager.undoLoggedReading()
        settle()
        assertEquals(listOf(72.9), journal.entries.map { it.weightKg })
        assertNull(state.notice)
    }

    @Test
    fun aLoggedWeighInIsMarkedOnce() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        var marks = 0
        manager.logged.onEach { marks += 1 }.launchIn(scope.backgroundScope)
        settle()
        receive(frame(72.35, true), at(0.0))
        for (second in 1..5) receive(frame(72.35, true), at(second.toDouble()))
        assertEquals("one haptic for one weigh-in", 1, marks)
    }

    @Test
    fun afterUndoWeighingAgainCountsEvenAtTheSameWeight() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        receive(frame(72.35, true), at(0.0))
        assertEquals(2, journal.entries.size)
        manager.undoLoggedReading()
        settle()
        assertEquals(1, journal.entries.size)

        // The scale goes on repeating the value that was just undone.
        for (second in 1..6) receive(frame(72.35, true), at(second.toDouble()))
        assertEquals("the scale repeating itself does not overrule Undo", 1, journal.entries.size)
        assertNull(state.notice)

        // Stepping off and on again: the load changes, then settles where it was.
        receive(frame(31.4, false), at(9.0))
        receive(frame(72.35, true), at(12.0))
        assertEquals(listOf(72.35), journal.fromScale.map { it.weightKg })
    }

    @Test
    fun undoingTheOnlyWeighInPutsTheProfilesWeightBack() = scaleTest(profileKg = 73.0) {
        receive(frame(72.35, true), at(0.0))
        assertEquals(72.35, journal.profileKg)
        manager.undoLoggedReading()
        settle()
        assertTrue(journal.entries.isEmpty())
        assertEquals("the history leaves the profile alone when its last reading goes", 73.0, journal.profileKg)
    }

    @Test
    fun aQuestionDoesNotOutliveTheScaleOrTheSwitchItCameFrom() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(fitdaysScale)
        receive(frame(58.2, true), at(0.0))
        assertEquals(ScaleNotice.NeedsConfirmation(58.2), state.notice)

        manager.forgetScale()
        settle()
        assertNull(state.notice)
        manager.confirmPendingReading()
        settle()
        assertEquals("nothing is logged for a scale that was forgotten", 1, journal.entries.size)

        pair(fitdaysScale)
        receive(frame(95.4, true), at(1.0))
        assertEquals(ScaleNotice.NeedsConfirmation(95.4), state.notice)
        manager.setEnabled(false)
        settle()
        assertNull(state.notice)

        enable()
        receive(frame(44.1, true), at(2.0))
        assertEquals(ScaleNotice.NeedsConfirmation(44.1), state.notice)
        pair(ScaleCandidate("11:22:33:44:55:66", "Another", ScaleFamily.OKOK, 72.3, -70))
        assertNull("choosing another scale ends the first one's question", state.notice)
        assertEquals(1, journal.entries.size)

        // A weigh-in that was already logged keeps its Undo.
        receive(frame(72.6, true), at(3.0))
        val logged = journal.fromScale.single()
        manager.forgetScale()
        settle()
        assertEquals(ScaleNotice.Logged(logged.id, 72.6), state.notice)
        manager.undoLoggedReading()
        settle()
        assertEquals(1, journal.entries.size)
    }

    @Test
    fun aReadingFarFromTheLastWeightIsAskedAboutFirst() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        receive(frame(58.2, true), at(0.0))
        assertEquals("someone else on the scale is not logged", 1, journal.entries.size)
        assertEquals(ScaleNotice.NeedsConfirmation(58.2), state.notice)

        manager.dismissNotice()
        assertNull(state.notice)
        assertEquals(1, journal.entries.size)

        receive(frame(58.2, true), at(300.0))
        manager.confirmPendingReading()
        settle()
        val logged = journal.fromScale.single()
        assertEquals(58.2, logged.weightKg, 0.0)
        assertEquals(ScaleNotice.Logged(logged.id, 58.2), state.notice)
        // Confirming again is a no-op.
        manager.confirmPendingReading()
        settle()
        assertEquals(2, journal.entries.size)
    }

    @Test
    fun aQuestionAnsweredAfterTheWeighInArrivedAnotherWayLogsNothing() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        receive(frame(58.2, true), at(0.0))
        assertEquals(ScaleNotice.NeedsConfirmation(58.2), state.notice)
        // While the question stands, Health Connect brings the same weigh-in in.
        journal.entries += WeightEntry(date = now.plusSeconds(20), weightKg = 58.2)
        now = now.plusSeconds(40)
        manager.confirmPendingReading()
        settle()
        assertEquals(2, journal.entries.size)
        assertTrue(journal.fromScale.isEmpty())
        assertNull(state.notice)
    }

    @Test
    fun aWeighInAlreadyInTheHistoryIsNotLoggedAgain() =
        // Typed in by hand two minutes ago, or just imported from Health Connect.
        scaleTest(listOf(WeightEntry(date = at(-120.0), weightKg = 72.3))) {
            receive(frame(72.35, true), at(0.0))
            assertEquals(1, journal.entries.size)
            assertNull(state.notice)
        }

    @Test
    fun existingEntriesAreNeverChanged() {
        val before = listOf(
            WeightEntry(date = at(-3 * day), weightKg = 73.4),
            WeightEntry(date = at(-2 * day), weightKg = 73.1, source = WeightEntry.BLUETOOTH_SCALE_SOURCE),
            WeightEntry(date = at(-day), weightKg = 72.9),
        )
        scaleTest(before) {
            receive(frame(72.6, true), at(0.0))
            assertEquals(4, journal.entries.size)
            assertEquals(before, journal.entries.take(3))
        }
    }

    @Test
    fun aHistoryThatCannotBeWrittenLeavesNothingBehind() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        journal.fails = true
        receive(frame(72.35, true), at(0.0))
        assertEquals(1, journal.entries.size)
        assertNull("nothing is announced that was not saved", state.notice)
        manager.undoLoggedReading()
        manager.confirmPendingReading()
        manager.dismissNotice()
        settle()
    }

    @Test
    fun noticesGoAwayOnTheirOwn() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        receive(frame(72.35, true), at(0.0))
        assertNotNull(state.notice)
        assertEquals(72.35, state.liveWeightKg)
        scope.advanceTimeBy(BluetoothScaleManager.LIVE_WEIGHT_MS + 1)
        assertNull("the scale has gone quiet", state.liveWeightKg)
        assertNotNull(state.notice)
        scope.advanceTimeBy(BluetoothScaleManager.LOGGED_NOTICE_MS)
        assertNull(state.notice)
        assertEquals("and the weigh-in stays logged", 2, journal.entries.size)

        receive(frame(58.2, true), at(600.0))
        scope.advanceTimeBy(BluetoothScaleManager.CONFIRMATION_NOTICE_MS - 1_000)
        assertEquals("a question waits longer", ScaleNotice.NeedsConfirmation(58.2), state.notice)
        scope.advanceTimeBy(2_000)
        assertNull(state.notice)
        assertEquals("unanswered is not logged", 2, journal.entries.size)
    }

    // -- Body fat ----------------------------------------------------------------------

    /** What the user's own scale broadcast after 69.47 kg had locked: 528 ohms. */
    private val realBodyFrame = bytes(0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA2, 0xB0, 0xA0, 0xA2, 0x06, 0xBA)

    @Test
    fun theBodyMeasurementThatFollowsAWeighInLogsBodyFatWithIt() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        var tones = 0
        manager.completed.onEach { tones += 1 }.launchIn(scope.backgroundScope)
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        assertEquals(ScaleNotice.Logged(journal.fromScale.single().id, 69.47), state.notice)
        assertNull(state.loggedBodyFat)
        assertFalse("the scale may still follow with its body measurement", state.weighInComplete)

        assertEquals(528.0, ScaleDecoder.impedance(fitdays(realBodyFrame)))
        // The scale repeats it dozens of times.
        repeat(20) { heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0 + it * 0.1)) }
        val fat = journal.fats.single()
        assertEquals(0.23, fat.bodyFatFraction, 0.002)
        assertEquals(WeightEntry.BLUETOOTH_SCALE_SOURCE, fat.source)
        assertEquals(fat.bodyFatFraction, state.loggedBodyFat)
        assertTrue(state.weighInComplete)
        assertEquals("one tone for one weigh-in", 1, tones)

        // Undo takes back both.
        manager.undoLoggedReading()
        settle()
        assertTrue(journal.fats.isEmpty())
        assertTrue(journal.fromScale.isEmpty())
    }

    @Test
    fun undoingTheOnlyBodyFatPutsTheProfileBackAsItWas() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0))
        assertNotNull("the profile follows the reading", journal.profileFat)
        manager.undoLoggedReading()
        settle()
        assertNull("it held none before, and holds none again", journal.profileFat)
    }

    @Test
    fun aBodyMeasurementBelongsToItsOwnWeighInOnly() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        enable()
        pair(fitdaysScale)
        // Someone else steps on: asked about, and their body is measured.
        heard(fitdays(fitdaysFrame(54_300, locked = true)), fitdaysScale.id, at = at(0.0))
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0))
        assertEquals(ScaleNotice.NeedsConfirmation(54.3), state.notice)
        manager.dismissNotice()
        // The user steps on in socks a minute later: a weight, and no measurement of theirs.
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(60.0))
        assertEquals(listOf(69.47), journal.fromScale.map { it.weightKg })
        assertTrue("the other person's measurement is not theirs", journal.fats.isEmpty())
        // After Undo, weighing again does not reuse what was measured before it either.
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(63.0))
        assertEquals(1, journal.fats.size)
        manager.undoLoggedReading()
        settle()
        heard(fitdays(fitdaysFrame(30_000, locked = false)), fitdaysScale.id, at = at(70.0))
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(90.0))
        assertTrue(journal.fats.isEmpty())
    }

    @Test
    fun undoNeverRemovesAWeightThatWasThereBefore() = scaleTest(listOf(WeightEntry(date = at(-120.0), weightKg = 69.5))) {
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0))
        assertNotNull(state.notice)
        // Forgetting the scale keeps the card and its Undo.
        manager.forgetScale()
        settle()
        manager.undoLoggedReading()
        settle()
        assertEquals("the weight typed in earlier is still there", 1, journal.entries.size)
        assertTrue(journal.fats.isEmpty())
    }

    @Test
    fun aQuestionThatReplacesALoggedWeighInIsNotCalledDone() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        var tones = 0
        manager.completed.onEach { tones += 1 }.launchIn(scope.backgroundScope)
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        // Someone else steps on before the first weigh-in's wait is over.
        heard(fitdays(fitdaysFrame(54_300, locked = true)), fitdaysScale.id, at = at(1.0))
        assertEquals(ScaleNotice.NeedsConfirmation(54.3), state.notice)
        scope.advanceTimeBy(BluetoothScaleManager.BODY_MEASUREMENT_PATIENCE_MS + 1)
        assertFalse(state.weighInComplete)
        assertEquals(0, tones)
    }

    @Test
    fun aConfirmedWeighInAlreadyInTheHistoryStillGivesItsBodyFat() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(58_200, locked = true)), fitdaysScale.id, at = now)
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = now.plusSeconds(3))
        journal.entries += WeightEntry(date = now.plusSeconds(20), weightKg = 58.2)
        now = now.plusSeconds(40)
        manager.confirmPendingReading()
        settle()
        assertTrue(journal.fromScale.isEmpty())
        assertEquals("the measurement goes with the entry that is there", 1, journal.fats.size)
    }

    @Test
    fun someoneWhoTrainsGetsTheEquationBuiltOnAthletes() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        journal.who = ScaleBody(heightCm = 170.0, male = true, trained = true)
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0))
        assertEquals(0.171, journal.fats.single().bodyFatFraction, 0.002)
    }

    @Test
    fun aWeighInWhoseWeightIsAlreadyInTheHistoryStillGivesItsBodyFat() =
        scaleTest(listOf(WeightEntry(date = at(-120.0), weightKg = 69.5))) {
            enable()
            pair(fitdaysScale)
            heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
            assertEquals("the weight is not logged twice", 1, journal.entries.size)
            heard(fitdays(realBodyFrame), fitdaysScale.id, at = at(3.0))
            assertEquals(1, journal.fats.size)
            assertEquals(journal.fats.single().bodyFatFraction, state.loggedBodyFat)
            // Undo takes back the body fat alone: the weight was there before.
            manager.undoLoggedReading()
            settle()
            assertTrue(journal.fats.isEmpty())
            assertEquals(1, journal.entries.size)
        }

    @Test
    fun bodyFatIsNotDoubledAndAWeighInWithoutOneIsCompleteByItself() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        // A body-fat reading from a few minutes ago stands.
        journal.fats += BodyFatEntry(date = now.minusSeconds(200), bodyFatFraction = 0.15)
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = now)
        heard(fitdays(realBodyFrame), fitdaysScale.id, at = now.plusSeconds(3))
        assertEquals(1, journal.fats.size)
        assertNull(state.loggedBodyFat)
        // No body fat to wait for: complete a few seconds after the weight.
        assertFalse(state.weighInComplete)
        scope.advanceTimeBy(BluetoothScaleManager.BODY_MEASUREMENT_PATIENCE_MS + 1)
        assertTrue(state.weighInComplete)
    }

    @Test
    fun aScaleThatCouldNotMeasureThroughSocksSaysSo() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 69.0))) {
        // The same frame with a resistance of zero.
        val nothing = bytes(0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0xA0, 0xA0, 0xA0, 0x06, 0xA6)
        assertNull(ScaleDecoder.impedance(fitdays(nothing)))
        assertTrue(ScaleDecoder.bodyMeasurementFailed(fitdays(nothing)))
        assertFalse(ScaleDecoder.bodyMeasurementFailed(fitdays(realBodyFrame)))
        assertFalse(ScaleDecoder.bodyMeasurementFailed(fitdays(realIdleFrame)))
        enable()
        pair(fitdaysScale)
        heard(fitdays(fitdaysFrame(69_470, locked = true)), fitdaysScale.id, at = at(0.0))
        heard(fitdays(nothing), fitdaysScale.id, at = at(3.0))
        assertTrue(state.bodyFatUnreadable)
        assertTrue(journal.fats.isEmpty())
        assertTrue(state.weighInComplete)
    }

    // -- Hearing a scale ---------------------------------------------------------------

    /** What the user's own Fitdays scale ("AAA044") sent with nobody on it. */
    private val realIdleFrame = bytes(0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9)

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    /** The same scale with a weight on it: the frame it would send for [grams]. */
    private fun fitdaysFrame(grams: Int, locked: Boolean): ByteArray {
        val key = 0xA0
        val value = (if (locked) 1L shl 31 else 0L) or grams.toLong()
        val payload = mutableListOf(
            (value shr 24).toInt() and 0xFF, (value shr 16).toInt() and 0xFF, (value shr 8).toInt() and 0xFF, value.toInt() and 0xFF, 0xAD,
        )
        payload += payload.sum() and 0x1F
        return bytes(0xAC, key, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, *payload.map { it xor key }.toIntArray())
    }

    private fun fitdays(manufacturer: ByteArray) =
        ScaleAdvertisement(localName = "AAA044", manufacturerData = listOf(manufacturer), serviceUuids = listOf("FFB0"))

    @Test
    fun aScaleCanBeChosenWithoutStandingOnIt() = scaleTest {
        val scale = fitdaysScale.id
        enable()
        manager.beginSearch()

        // Awake, nobody on it. One sighting could be anything; three are offered.
        heard(fitdays(realIdleFrame), scale)
        heard(fitdays(realIdleFrame), scale)
        assertTrue(state.candidates.isEmpty())
        heard(fitdays(realIdleFrame), scale, signal = -60)
        val offered = state.candidates.single()
        assertEquals(scale, offered.id)
        assertEquals(ScaleFamily.ICOMON_BROADCAST, offered.family)
        assertEquals("AAA044", offered.name)
        assertNull("nothing to show until someone steps on", offered.weightKg)

        // Other devices nearby are not offered, however often they are heard.
        val headphones = ScaleAdvertisement(
            localName = "AWEI H70",
            manufacturerData = listOf(bytes(0x4C, 0x31, 0x41, 0x42, 0xC2, 0x02, 0xB4, 0x60, 0x12, 0x34)),
        )
        repeat(10) { heard(headphones, "0A:0B:0C:0D:0E:0F", connectable = true, signal = -40) }
        assertEquals(1, state.candidates.size)

        // Stepping on shows the weight in the same row.
        heard(fitdays(fitdaysFrame(69_150, locked = false)), scale, signal = -60)
        heard(fitdays(fitdaysFrame(69_200, locked = false)), scale, signal = -60)
        assertEquals(69.2, state.candidates.single().weightKg)

        pair(offered)
        assertEquals(scale, state.pairedScale?.id)
        assertFalse(state.isSearching)
        assertEquals("chosen once, and kept", scale, relaunched().state.pairedScale?.id)
    }

    @Test
    fun theChosenScaleIsHeardLoggedAndRecorded() = scaleTest(listOf(WeightEntry(date = at(-5 * day), weightKg = 67.8))) {
        val scale = fitdaysScale.id
        enable()
        pair(fitdaysScale)
        assertFalse(state.hearsScale)

        // Awake with nobody on it: heard, and nothing to log.
        for (second in 0 until 3) assertFalse(heard(fitdays(realIdleFrame), scale, at = at(second.toDouble())))
        assertTrue(state.hearsScale)
        assertNull(state.liveWeightKg)
        assertEquals(1, journal.entries.size)

        // Another scale of the same kind nearby is not this one.
        heard(fitdays(fitdaysFrame(81_000, locked = true)), "A0:85:5D:00:00:01", signal = -50, at = at(3.0))
        assertEquals(1, journal.entries.size)

        heard(fitdays(fitdaysFrame(68_900, locked = false)), scale, at = at(4.0))
        assertEquals(68.9, state.liveWeightKg)
        heard(fitdays(fitdaysFrame(69_200, locked = true)), scale, at = at(5.0))
        heard(fitdays(fitdaysFrame(69_200, locked = true)), scale, at = at(5.5))
        assertEquals(listOf(69.2), journal.fromScale.map { it.weightKg })

        // The copied details carry what the scale sent for that weigh-in, byte for byte.
        val lines = manager.searchDetails("Fud AI test").lines()
        val chosen = lines.indexOfFirst { it.startsWith("Chosen scale: name=AAA044 format=icomonBroadcast") }
        assertTrue(chosen >= 0)
        assertEquals(
            listOf(
                "adv ${fitdaysFrame(68_900, locked = false).hex()} 68.9kg settling",
                "adv ${fitdaysFrame(69_200, locked = true).hex()} 69.2kg locked x2",
            ),
            lines.drop(chosen + 1),
        )

        // Turning the feature off stops the listening, and the hearing with it.
        manager.setEnabled(false)
        settle()
        assertFalse(heard(fitdays(fitdaysFrame(70_000, locked = true)), scale, at = at(400.0)))
        assertEquals(2, journal.entries.size)
    }

    @Test
    fun theChosenScaleStopsCountingAsHeardOnceItGoesQuiet() = scaleTest {
        enable()
        pair(fitdaysScale)
        manager.setForeground(true)
        heard(fitdays(realIdleFrame), fitdaysScale.id)
        assertTrue(state.hearsScale)
        // The clock moves on with no word from the scale.
        now = now.plusMillis(BluetoothScaleManager.PRESENCE_TIMEOUT_MS + 1_000)
        scope.advanceTimeBy(BluetoothScaleManager.PRESENCE_CHECK_MS + 1)
        assertFalse(state.hearsScale)
        // And it is heard again the moment it speaks.
        heard(fitdays(realIdleFrame), fitdaysScale.id)
        assertTrue(state.hearsScale)
    }

    @Test
    fun aConnectTypeScaleIsAskedForOnlyWhenItIsTheChosenOne() = scaleTest {
        val advertising = ScaleAdvertisement(localName = "MY_SCALE", serviceUuids = listOf("181D"))
        enable()
        assertFalse("nothing is chosen yet", heard(advertising, standardScale.id, connectable = true))
        pair(standardScale)
        assertTrue(heard(advertising, standardScale.id, connectable = true))
        assertFalse("another scale", heard(advertising, "C4:11:22:33:44:00", connectable = true))
        assertFalse("not connectable right now", heard(advertising, standardScale.id, connectable = false))
    }

    @Test
    fun aBoardThatAdvertisesAServiceAndStillBroadcastsIsRememberedAsBroadcasting() = scaleTest(
        listOf(WeightEntry(date = at(-day), weightKg = 69.0))
    ) {
        enable()
        // Offered as a connected scale: it advertises FFB0 and nobody was standing on it.
        pair(ScaleCandidate(fitdaysScale.id, "AAA044", ScaleFamily.ICOMON_CONNECTED, null, -61))
        assertFalse(heard(fitdays(fitdaysFrame(69_200, locked = true)), fitdaysScale.id, connectable = true))
        assertEquals(ScaleFamily.ICOMON_BROADCAST, state.pairedScale?.family)
        assertEquals(listOf(69.2), journal.fromScale.map { it.weightKg })
        // From then on it is never connected to, with or without a weight in its broadcast.
        assertFalse(heard(fitdays(realIdleFrame), fitdaysScale.id, connectable = true))
        assertTrue(radio.connections.isEmpty())
        assertEquals("and that is remembered", ScaleFamily.ICOMON_BROADCAST, relaunched().state.pairedScale?.family)
    }

    // -- Scales that keep the time -----------------------------------------------------

    private fun stamped(weightKg: Double, stampedAt: Instant) =
        ScaleFrame(ScaleFamily.BLUETOOTH_STANDARD, weightKg, true, stampedAt)

    private val neverSet: Instant = Instant.parse("2000-01-01T00:00:00Z")

    @Test
    fun weighInsTheScaleStoredEarlierAreNotLoggedAsNow() = scaleTest(listOf(WeightEntry(date = at(-4 * day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        // On connecting, the scale hands over three days it stored, then today's.
        receive(stamped(72.6, at(-3 * day)), at(0.0))
        receive(stamped(72.1, at(-2 * day)), at(0.1))
        receive(stamped(71.6, at(-day)), at(0.2))
        assertEquals(1, journal.entries.size)
        assertNull("a stored weigh-in is not what the scale shows now", state.liveWeightKg)
        assertNull(state.pairedScale?.clockAgrees)

        receive(stamped(71.9, at(-4.0)), at(0.3))
        assertEquals(listOf(71.9), journal.fromScale.map { it.weightKg })
        assertEquals(71.9, state.liveWeightKg)
        assertEquals("its clock agrees with the phone's", true, state.pairedScale?.clockAgrees)
        assertEquals("and that is remembered", true, relaunched().state.pairedScale?.clockAgrees)

        // Nothing is left waiting to be logged later.
        manager.stampedReadingPatienceEnded(at(9.0))
        settle()
        assertEquals(2, journal.entries.size)
    }

    @Test
    fun aStoredWeighInFromAScaleWhoseClockIsRightIsAskedAbout() = scaleTest(listOf(WeightEntry(date = at(-4 * day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        receive(stamped(72.0, at(-5.0)), at(0.0))
        assertEquals(2, journal.entries.size)
        assertEquals(true, state.pairedScale?.clockAgrees)
        manager.dismissNotice()

        // Two days on the scale hands over yesterday's weigh-in and no new one.
        val later = 2 * day
        receive(stamped(71.4, at(later - day)), at(later))
        assertNull(state.notice)
        manager.stampedReadingPatienceEnded(at(later + 8))
        settle()
        assertEquals(ScaleNotice.NeedsConfirmation(71.4), state.notice)
        assertEquals("asked about, not logged", 2, journal.entries.size)
        manager.dismissNotice()
        assertEquals("ignoring it changes nothing", true, state.pairedScale?.clockAgrees)

        // Unless the user says it is today's: then the scale's clock was reset (a battery
        // change), and it is no longer gone by.
        receive(stamped(71.4, at(later - day)), at(later + 60))
        manager.stampedReadingPatienceEnded(at(later + 68))
        settle()
        now = at(later + 70)
        manager.confirmPendingReading()
        settle()
        assertEquals(3, journal.entries.size)
        assertEquals(false, state.pairedScale?.clockAgrees)
        manager.dismissNotice()

        receive(stamped(71.1, at(later - day + 300)), at(later + 300))
        manager.stampedReadingPatienceEnded(at(later + 308))
        settle()
        assertEquals("from then on its weigh-ins are taken as happening now", 4, journal.entries.size)
        assertTrue(journal.entries.any { it.weightKg == 71.1 && it.date == at(later + 308) })
    }

    @Test
    fun aScaleWhoseClockWasNeverSetIsTakenAtItsWord() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        receive(stamped(72.4, neverSet.plusSeconds(500)), at(0.0))
        assertEquals("it waits for the scale to send a newer one", 1, journal.entries.size)
        // Of several, only the one stamped last can be the weigh-in happening now.
        receive(stamped(72.1, neverSet.plusSeconds(900)), at(0.1))
        receive(stamped(73.3, neverSet.plusSeconds(100)), at(0.2))
        assertEquals(1, journal.entries.size)

        manager.stampedReadingPatienceEnded(at(8.0))
        settle()
        assertEquals(listOf(72.1), journal.fromScale.map { it.weightKg })
        assertNull(state.pairedScale?.clockAgrees)
        manager.stampedReadingPatienceEnded(at(20.0))
        settle()
        assertEquals(2, journal.entries.size)
    }

    @Test
    fun aScaleRepeatingItsStampedReadingDoesNotPutTheAnswerOff() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        assertNull(manager.heldReadingDeadline)
        receive(stamped(72.4, neverSet), at(0.0))
        val deadline = at(BluetoothScaleManager.STAMPED_READING_PATIENCE_MS / 1000.0)
        assertEquals(deadline, manager.heldReadingDeadline)

        // The scale says it again every second, with a clock that stands still or ticks.
        for (second in 1..7) {
            receive(stamped(72.4, neverSet), at(second.toDouble()))
            receive(stamped(72.4, neverSet.plusSeconds(second.toLong())), at(second + 0.5))
        }
        assertEquals("the wait runs from the first one", deadline, manager.heldReadingDeadline)
        assertEquals(1, journal.entries.size)

        manager.stampedReadingPatienceEnded(deadline)
        settle()
        assertEquals(listOf(72.4), journal.fromScale.map { it.weightKg })
        assertNull(manager.heldReadingDeadline)

        // What it goes on repeating is that same weigh-in.
        receive(stamped(72.4, neverSet.plusSeconds(9)), at(9.0))
        assertEquals(at(9.0 + BluetoothScaleManager.STAMPED_READING_PATIENCE_MS / 1000.0), manager.heldReadingDeadline)
        manager.stampedReadingPatienceEnded(at(17.0))
        settle()
        assertEquals(2, journal.entries.size)
    }

    @Test
    fun aWaitingWeighInIsDecidedWhenItsTimeIsUpOrTheAppIsLeft() {
        scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
            receive(stamped(72.4, neverSet), now)
            assertEquals(1, journal.entries.size)
            scope.advanceTimeBy(BluetoothScaleManager.STAMPED_READING_PATIENCE_MS + 1)
            assertEquals("the wait ends by itself", 2, journal.entries.size)
        }
        scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
            manager.setForeground(true)
            receive(stamped(72.4, neverSet), now)
            assertEquals(1, journal.entries.size)
            manager.setForeground(false)
            settle()
            assertEquals("leaving the app decides it there and then", 2, journal.entries.size)
        }
    }

    // -- Settings ----------------------------------------------------------------------

    @Test
    fun theChosenScaleAndTheSwitchAreRemembered() = scaleTest {
        assertFalse(state.isEnabled)
        assertNull(state.pairedScale)

        enable()
        pair(ScaleCandidate("C4:11:22:33:44:55", "MY_SCALE", ScaleFamily.ICOMON_CONNECTED, null, -52))

        val relaunched = relaunched()
        assertTrue(relaunched.state.isEnabled)
        assertEquals(PairedScale("C4:11:22:33:44:55", "MY_SCALE", ScaleFamily.ICOMON_CONNECTED), relaunched.state.pairedScale)

        relaunched.manager.forgetScale()
        relaunched.manager.setEnabled(false)
        relaunched.settle()
        val again = relaunched()
        assertFalse(again.state.isEnabled)
        assertNull(again.state.pairedScale)
    }

    @Test
    fun aRestoredBackupIsPickedUpWithoutARelaunch() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        receive(frame(58.2, true), at(0.0))
        assertEquals(ScaleNotice.NeedsConfirmation(58.2), state.notice)

        // A restore rewrites the saved switch underneath the manager.
        settings.savedEnabled.value = false
        settle()
        assertFalse(state.isEnabled)
        assertNull(state.notice)
        assertEquals("the chosen scale is not part of a backup", standardScale.id, state.pairedScale?.id)

        settings.savedEnabled.value = true
        settle()
        assertTrue(state.isEnabled)
        assertEquals(1, journal.entries.size)
    }

    @Test
    fun turningTheSwitchBackAndForthQuicklyEndsWhereTheUserLeftIt() = scaleTest {
        manager.setEnabled(true)
        manager.setEnabled(false)
        manager.setEnabled(true)
        settle()
        assertTrue(state.isEnabled)
        assertTrue(settings.savedEnabled.value)
    }

    @Test
    fun deleteAllDataClearsWhatIsHeldInMemory() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(fitdaysScale)
        manager.beginSearch()
        receive(frame(72.35, true), at(0.0))
        assertNotNull(state.notice)

        // The wipe empties what is saved, then tells the manager.
        settings.savedEnabled.value = false
        settings.savedScale.value = null
        manager.resetAfterDeleteAllData()
        settle()
        assertFalse(state.isEnabled)
        assertNull(state.pairedScale)
        assertFalse(state.isSearching)
        assertTrue(state.candidates.isEmpty())
        assertNull(state.notice)
    }

    @Test
    fun aScaleSavedByANewerBuildIsIgnoredRatherThanCrashing() {
        assertNull(PairedScale.decode("""{"id":"C4:11:22:33:44:55","name":"X","family":"somethingNewer"}"""))
        assertNull("not an address Android would take", PairedScale.decode("""{"id":"not-an-address","name":"X","family":"okok"}"""))
        assertNull(PairedScale.decode("not a scale at all"))
        assertNull(PairedScale.decode(null))
        val scale = PairedScale("C4:11:22:33:44:55", "MY_SCALE", ScaleFamily.OKOK, clockAgrees = true)
        assertEquals(scale, PairedScale.decode(scale.encode()))
        // What a later build adds is read past.
        assertEquals(
            PairedScale("C4:11:22:33:44:55", "", ScaleFamily.XIAOMI),
            PairedScale.decode("""{"id":"C4:11:22:33:44:55","family":"xiaomi","somethingNew":3}"""),
        )
    }

    @Test
    fun theChosenScaleStaysOnThisPhone() {
        // A scale's address only means something on the phone that found it.
        assertTrue(BLUETOOTH_SCALE_PAIRED_KEY in CloudBackupPolicy.excludedKeys)
        assertFalse("bluetoothScaleEnabled" in CloudBackupPolicy.excludedKeys)
        assertFalse("deletedScaleWeighIns" in CloudBackupPolicy.excludedKeys)
    }

    // -- What is asked of the radio ----------------------------------------------------

    @Test
    fun bluetoothIsNotLookedAtUntilAScaleIsSearchedForOrChosen() = scaleTest {
        radio.available = ScaleAvailability.UNAUTHORIZED
        manager.setForeground(true)
        enable()
        assertEquals("turning the feature on asks for nothing yet", 0, radio.asked)
        assertEquals(ScaleAvailability.UNKNOWN, state.availability)
        assertFalse(radio.isWatching)

        manager.beginSearch()
        assertTrue(state.isSearching)
        assertEquals("now the missing permission is something to say", ScaleAvailability.UNAUTHORIZED, state.availability)
        assertFalse(radio.isListening)
        assertTrue(radio.isWatching)

        // The permission is granted: the search that was waiting starts to listen.
        radio.available = ScaleAvailability.READY
        manager.radioChanged()
        assertEquals(ScaleAvailability.READY, state.availability)
        assertTrue(radio.isListening)
    }

    @Test
    fun theScaleIsOnlyListenedToWhileTheAppIsInFrontAndThereIsSomethingToHear() = scaleTest {
        enable()
        pair(fitdaysScale)
        assertFalse("not in front yet", radio.isListening)

        manager.setForeground(true)
        assertTrue(radio.isListening)
        manager.setEnabled(false)
        assertFalse(radio.isListening)
        manager.setEnabled(true)
        assertTrue(radio.isListening)

        manager.forgetScale()
        assertFalse("no scale, nothing to listen to", radio.isListening)
        manager.beginSearch()
        assertTrue("a search listens", radio.isListening)

        manager.setForeground(false)
        assertFalse(radio.isListening)
        assertFalse("leaving the foreground ends a search", state.isSearching)
        assertFalse(radio.isWatching)
        manager.setForeground(true)
        assertFalse("and coming back does not resume it", radio.isListening)
    }

    @Test
    fun bluetoothGoingOffStopsTheListeningAndComingBackResumesIt() = scaleTest {
        enable()
        pair(fitdaysScale)
        manager.setForeground(true)
        heard(fitdays(realIdleFrame), fitdaysScale.id)
        assertTrue(state.hearsScale)

        radio.available = ScaleAvailability.POWERED_OFF
        manager.radioChanged()
        assertEquals(ScaleAvailability.POWERED_OFF, state.availability)
        assertFalse(radio.isListening)
        assertFalse(state.hearsScale)

        radio.available = ScaleAvailability.READY
        manager.radioChanged()
        assertTrue(radio.isListening)
    }

    @Test
    fun theFastestScanIsKeptForWhenSomeoneIsAtTheScale() = scaleTest {
        enable()
        pair(fitdaysScale)
        manager.setForeground(true)
        assertTrue("someone who opens the app to weigh themselves does it straight away", radio.isAttentive)

        scope.advanceTimeBy(BluetoothScaleManager.ATTENTION_AFTER_FOREGROUND_MS + 1)
        assertTrue(radio.isListening)
        assertFalse("after that a gentler scan keeps listening", radio.isAttentive)

        // The scale wakes up: no frame of the weigh-in should be missed.
        heard(fitdays(realIdleFrame), fitdaysScale.id)
        assertTrue(radio.isAttentive)
        scope.advanceTimeBy(BluetoothScaleManager.ATTENTION_AFTER_HEARING_MS + 1)
        assertFalse(radio.isAttentive)

        // So does opening the weigh-in sheet, for as long as it is open.
        manager.setWeighInSheetOpen(true)
        assertTrue(radio.isAttentive)
        assertTrue(state.weighInSheetOpen)
        scope.advanceTimeBy(600_000)
        assertTrue(radio.isAttentive)
        manager.setWeighInSheetOpen(false)
        assertFalse(radio.isAttentive)

        // And a search.
        manager.forgetScale()
        manager.beginSearch()
        assertTrue(radio.isAttentive)
    }

    private val standardAdvertisement = ScaleAdvertisement(localName = "Scale", serviceUuids = listOf("181D"))

    /** A Bluetooth Weight Measurement of [kilograms], with no time stamp. */
    private fun weightMeasurement(kilograms: Double): ByteArray {
        val raw = Math.round(kilograms / 0.005).toInt()
        return bytes(0x00, raw and 0xFF, raw shr 8)
    }

    @Test
    fun aConnectedScaleIsReadAndThenLetGoSoItsOwnAppCanReachIt() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        manager.setForeground(true)

        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(listOf(standardScale.id), radio.connections)
        // While that connection is open, its advertisements do not open another.
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(1, radio.connections.size)

        manager.linkConnected()
        manager.linkNote("services: 181D")
        manager.linkNote("181D: 2A9D[i]")
        manager.linkNotified("2A9D", weightMeasurement(72.35))
        settle()
        assertEquals(listOf(72.35), journal.fromScale.map { it.weightKg })
        assertEquals(0, radio.disconnections)

        scope.advanceTimeBy(BluetoothScaleManager.DISCONNECT_AFTER_READING_MS + 1)
        assertEquals("let go a few seconds after the weigh-in", 1, radio.disconnections)

        // The scale goes on advertising. It is left alone for a while.
        now = now.plusMillis(BluetoothScaleManager.RECONNECT_COOLDOWN_MS - 1_000)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(1, radio.connections.size)
        now = now.plusMillis(2_000)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)

        // The copied details show that connection from its start.
        val lines = manager.searchDetails("Fud AI test").lines()
        assertEquals("Chosen scale: name=Scale format=bluetoothStandard clock=-", lines[3])
        assertEquals("connecting to Scale", lines[4])
    }

    @Test
    fun theCopiedDetailsCarryTheWholeConnection() = scaleTest(listOf(WeightEntry(date = at(-day), weightKg = 72.9))) {
        enable()
        pair(standardScale)
        manager.setForeground(true)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        manager.linkConnected()
        manager.linkNote("services: 181D")
        manager.linkNotified("2A9D", weightMeasurement(72.35))
        settle()
        scope.advanceTimeBy(BluetoothScaleManager.DISCONNECT_AFTER_READING_MS + 1)
        assertEquals(
            listOf(
                "Bluetooth scale details", "Fud AI test", "Devices heard: 0",
                "Chosen scale: name=Scale format=bluetoothStandard clock=-",
                "connecting to Scale", "connected", "services: 181D",
                "2A9D ${weightMeasurement(72.35).hex()}", "let go after the weigh-in",
            ),
            manager.searchDetails("Fud AI test").lines(),
        )
    }

    @Test
    fun aConnectionThatNeverOpensOrNeverSpeaksIsGivenUp() = scaleTest {
        enable()
        pair(standardScale)
        manager.setForeground(true)

        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        scope.advanceTimeBy(BluetoothScaleManager.CONNECTION_TIMEOUT_MS + 1)
        assertEquals("it never opened", 1, radio.disconnections)

        // Open, and silent: a scale that waits to be asked, or speaks a format not read yet.
        now = now.plusMillis(BluetoothScaleManager.RETRY_PAUSE_MS + 1)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)
        manager.linkConnected()
        scope.advanceTimeBy(BluetoothScaleManager.CONNECTION_TIMEOUT_MS + 1)
        assertEquals("open, so it is given more time", 1, radio.disconnections)
        now = now.plusMillis(BluetoothScaleManager.SILENT_LINK_DEADLINE_MS + 1)
        scope.advanceTimeBy(BluetoothScaleManager.SILENT_LINK_DEADLINE_MS)
        assertEquals(2, radio.disconnections)
        // And it is not kept from its own app by an immediate retry.
        now = now.plusMillis(BluetoothScaleManager.RETRY_PAUSE_MS + 1)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)
    }

    @Test
    fun aConnectionThatDropsIsNotReopenedStraightAway() = scaleTest {
        enable()
        pair(standardScale)
        manager.setForeground(true)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        manager.linkConnected()
        manager.linkClosed("disconnected: status 8")

        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(1, radio.connections.size)
        now = now.plusMillis(BluetoothScaleManager.RETRY_PAUSE_MS + 1)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)
        assertEquals("the radio closed the first one itself", 0, radio.disconnections)

        // A connection that cannot even be started counts the same.
        manager.linkClosed("disconnected: status 133")
        radio.canConnect = false
        now = now.plusMillis(BluetoothScaleManager.RETRY_PAUSE_MS + 1)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        radio.canConnect = true
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)
    }

    @Test
    fun forgettingTheScaleOrLeavingTheAppLetsGoOfItsConnection() = scaleTest {
        enable()
        pair(standardScale)
        manager.setForeground(true)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        manager.linkConnected()
        manager.setForeground(false)
        assertEquals(1, radio.disconnections)

        manager.setForeground(true)
        now = now.plusMillis(BluetoothScaleManager.RETRY_PAUSE_MS + 1)
        manager.advertised(standardAdvertisement, standardScale.id, connectable = true, signal = -55)
        assertEquals(2, radio.connections.size)
        manager.forgetScale()
        assertEquals(2, radio.disconnections)
        // What the forgotten scale still sends is not listened to.
        manager.linkNotified("2A9D", weightMeasurement(72.35))
        settle()
        assertTrue(journal.entries.isEmpty())
    }

    @Test
    fun tenGramRoundingIsExact() {
        assertEquals(72.35, BluetoothScaleManager.toTenGrams(72.354), 0.0)
        assertEquals(72.36, BluetoothScaleManager.toTenGrams(72.356), 0.0)
        assertTrue(abs(BluetoothScaleManager.toTenGrams(69.2) - 69.2) < 1e-12)
    }
}
