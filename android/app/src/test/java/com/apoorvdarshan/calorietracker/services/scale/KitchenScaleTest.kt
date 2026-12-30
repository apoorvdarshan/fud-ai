package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.data.KITCHEN_SCALE_KEY
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.rows
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * shared/kitchen-scale-readings/examples.json, for the rules in its README, and what the kitchen
 * scale sheet does with a scale. Bluetooth itself isn't exercised: a stand-in takes its place.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KitchenScaleTest {
    private val shared = SharedExample.load("kitchen-scale-readings")

    // -- Shared examples -----------------------------------------------------------------

    @Test
    fun readingsMatchSharedExamples() {
        for (row in shared.rows("readings")) {
            val name = row["name"].string
            val reading = KitchenScaleDecoder.decode(bytes(row["bytes"].string), KitchenScaleModel.fromStorage(row["model"].string)!!)
            assertEquals(name, row["grams"].orNull?.double, reading?.grams)
            assertEquals(name, row.optional("stable")?.orNull?.bool, reading?.isStable)
        }
    }

    @Test
    fun kitchenAndBathroomScalesAreNeverMixedUp() {
        for (row in shared.rows("models")) {
            assertEquals("$row", row[1].orNull?.string, KitchenScaleDecoder.modelNamed(row[0].orNull?.string)?.storageName)
        }
        for (name in shared.rows("notYet").map { it.string }) {
            assertTrue(name, KitchenScaleDecoder.isKnownButUnreadable(name) && KitchenScaleDecoder.modelNamed(name) == null)
        }
        for (row in shared.rows("notABathroomScale")) {
            val name = row["name"].string
            val advertisement = ScaleAdvertisement(
                localName = row["localName"].string,
                manufacturerData = listOfNotNull(row.optional("manufacturer")?.string?.let(::bytes)),
                serviceUuids = row["services"].strings,
            )
            assertNull(name, ScaleDecoder.decode(advertisement))
            assertNull(name, ScaleDecoder.recognise(advertisement))
            assertNull(name, ScaleDecoder.connectedFamily(row["services"].strings, row["localName"].string))
        }
        // No bathroom scale in the other examples is taken for a kitchen scale.
        for (row in SharedExample.load("scale-readings").rows("advertisements")) {
            assertFalse(row["name"].string, KitchenScaleDecoder.isKitchenScale(row.optional("localName")?.string))
        }
        // A food scale's frame says nothing to the bathroom scales' decoder either.
        for (row in shared.rows("readings").filter { it["grams"].orNull != null }) {
            val notifications = ScaleDecoder.Notifications()
            for (characteristic in listOf("1A12", "2C12", "FFF1", "FFF4", "FFE1", "FF11")) {
                assertNull("${row["name"]}, $characteristic", notifications.decode(bytes(row["bytes"].string), characteristic, ZoneOffset.UTC))
            }
        }
    }

    @Test
    fun weighingsMatchSharedExamples() {
        for (weighing in shared.rows("weighings")) {
            var weight = KitchenScaleWeight()
            for (step in weighing["steps"].list) {
                val name = "${weighing["name"]}, ${step["at"]} s"
                val now = (step["at"].double * 1000).toLong()
                if (step.optional("tare")?.bool == true) weight = weight.tared()
                step.optional("grams")?.let {
                    weight = weight.taking(KitchenScaleReading(it.double, step["stable"].orNull?.bool), now)
                }
                assertEquals(name, step["shows"].orNull?.double, weight.grams)
                assertEquals(name, step["settled"].bool, weight.isSettled(now))
            }
        }
    }

    // -- The sheet -----------------------------------------------------------------------

    private class Radio : ScaleRadio {
        override var events: ScaleRadioEvents? = null
        var available = ScaleAvailability.READY
        var isWatching = false
        var isListening = false
        val connections = mutableListOf<String>()
        override fun availability() = available
        override fun watchState(watching: Boolean) {
            isWatching = watching
        }

        override fun listen(listening: Boolean, attentive: Boolean) {
            isListening = listening
        }

        override fun connect(id: String): Boolean = connections.add(id)
        override fun disconnect() = Unit

        fun hears(name: String?, id: String) = events!!.advertised(ScaleAdvertisement(localName = name), id, true, -50)
        fun sends(hex: String) =
            events!!.linkNotified("1A12", hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }

    private class Fixture(private val scope: TestScope, var saved: String? = null) {
        val radio = Radio()
        val manager = KitchenScaleManager(scope.backgroundScope, radio, { saved }, { saved = it }, { scope.currentTime })
        val state get() = manager.state.value

        init {
            manager.start()
            scope.runCurrent()
        }
    }

    private val renpho = KitchenScale("AA:01", "ES-SNG01", KitchenScaleModel.RENPHO)

    @Test
    fun aFoundScaleIsUsedAndRememberedOnThisPhoneOnly() = runTest {
        val f = Fixture(this)
        assertTrue(f.radio.isListening)
        f.radio.hears("QN-Scale", "AA:02")
        f.radio.hears("Decent Scale", "AA:03")
        assertEquals("Decent Scale", f.state.unreadableName)
        repeat(2) { f.radio.hears("ES-SNG01", "AA:01") }
        assertEquals("listed once, and only what can be read", listOf(renpho), f.state.found)
        assertTrue(f.radio.connections.isEmpty())

        f.manager.use(renpho)
        runCurrent()
        assertEquals(listOf("AA:01"), f.radio.connections)
        assertEquals(KitchenScalePhase.CONNECTING, f.state.phase)
        assertFalse("nothing left to find", f.radio.isListening)
        assertEquals(renpho, KitchenScale.decode(f.saved))
        assertTrue(KITCHEN_SCALE_KEY in CloudBackupPolicy.excludedKeys)

        f.manager.stop()
        assertFalse(f.radio.isWatching)
        assertNull(f.radio.events)

        // The next time, it is connected to as soon as it is heard, and no other one is.
        val next = Fixture(this, f.saved)
        next.radio.hears("ES-SNG01", "AA:09")
        assertTrue(next.radio.connections.isEmpty())
        next.radio.hears(null, "AA:01")
        assertEquals(listOf("AA:01"), next.radio.connections)

        next.manager.useAnotherScale()
        runCurrent()
        assertNull(next.saved)
        assertNull(next.state.scale)
        assertTrue(next.radio.isListening)
        assertNull(KitchenScale.decode("""{"id":"x","model":"from a newer version"}"""))
        assertNull(KitchenScale.decode("not json"))
    }

    @Test
    fun aLostConnectionForgetsTheWeightAndIsPickedUpAgain() = runTest {
        val f = Fixture(this, renpho.encode())
        f.radio.hears(null, "AA:01")
        f.radio.events!!.linkConnected()
        f.radio.sends("55AA1000040000007285")
        assertEquals(114.0, f.state.weight.grams)
        assertTrue(f.state.isSettled)
        f.manager.tare()
        assertEquals(0.0, f.state.weight.grams)

        f.radio.events!!.linkClosed("by the scale")
        assertEquals(KitchenScalePhase.LOST, f.state.phase)
        assertNull(f.state.weight.grams)
        f.radio.hears(null, "AA:01")
        assertEquals("not right away", 1, f.radio.connections.size)
        advanceTimeBy(KitchenScaleManager.RETRY_PAUSE_MILLIS)
        f.radio.hears(null, "AA:01")
        assertEquals(2, f.radio.connections.size)
    }

    @Test
    fun everyDeadEndIsSaid() = runTest {
        val f = Fixture(this)
        advanceTimeBy(KitchenScaleManager.LONG_SEARCH_MILLIS + 1)
        assertTrue(f.state.searchIsLong)
        f.radio.available = ScaleAvailability.POWERED_OFF
        f.radio.events!!.radioChanged()
        assertEquals(ScaleAvailability.POWERED_OFF, f.state.availability)
        f.radio.available = ScaleAvailability.READY
        f.radio.events!!.radioChanged()

        f.manager.use(renpho)
        advanceTimeBy(KitchenScaleManager.CONNECTION_TIMEOUT_MILLIS + 1)
        assertEquals("no answer", KitchenScalePhase.LOST, f.state.phase)

        advanceTimeBy(KitchenScaleManager.RETRY_PAUSE_MILLIS)
        f.radio.hears(null, "AA:01")
        f.radio.events!!.linkConnected()
        f.radio.sends("0102")
        advanceTimeBy(KitchenScaleManager.SILENCE_MILLIS + 1)
        assertTrue(f.state.isUnreadable)
        f.radio.sends("55AA140004000000AAC1")
        assertFalse(f.state.isUnreadable)
        assertFalse(f.state.isSettled)
        advanceTimeBy(KitchenScaleWeight.STEADY_MILLIS + 1)
        assertTrue("it settles without another word from the scale", f.state.isSettled)
    }

    @Test
    fun theWeightKeepsTheAmountsUnitWhenItIsAMeasure() {
        val ml = ServingUnitOption(unit = "ml", gramsPerUnit = 1.03)
        assertEquals(ml, KitchenScaleAmount.unitFor(ml))
        assertEquals("oz", KitchenScaleAmount.unitFor(ServingUnitOption(unit = "oz", gramsPerUnit = 28.35)).unit)
        assertTrue(KitchenScaleAmount.unitFor(ServingUnitOption(unit = "slice", gramsPerUnit = 30.0)).isGramUnit)
        assertEquals(143.0, KitchenScaleAmount.usable(143.0, true))
        assertNull(KitchenScaleAmount.usable(143.0, false))
        assertNull(KitchenScaleAmount.usable(0.0, true))
        assertNull(KitchenScaleAmount.usable(-5.0, true))
        assertNull(KitchenScaleAmount.usable(null, true))
    }

    private fun bytes(hex: String): ByteArray = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
