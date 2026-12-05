package com.apoorvdarshan.calorietracker.services.scale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

/**
 * The wire formats [ScaleDecoder] reads, one frame of each built the way the scale sends
 * it. No scale hardware is involved: these pin the byte layouts, and mirror the iOS
 * app's `ScaleDecoderTests`.
 */
class ScaleDecoderTest {
    private val address = intArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66)

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun advertisement(
        manufacturer: IntArray? = null,
        name: String? = null,
        serviceData: Map<String, IntArray> = emptyMap(),
        services: List<String> = emptyList(),
        address: String? = null,
    ) = ScaleAdvertisement(
        localName = name,
        manufacturerData = listOfNotNull(manufacturer?.let { bytes(*it) }),
        serviceData = serviceData.mapValues { bytes(*it.value) },
        serviceUuids = services,
        address = address,
    )

    private fun decode(advertisement: ScaleAdvertisement) = ScaleDecoder.decode(advertisement)

    private fun xor(values: IntArray, from: Int, to: Int, seed: Int = 0): Int {
        var result = seed
        for (index in from until to) result = result xor values[index]
        return result
    }

    private fun expect(frame: ScaleFrame?, family: ScaleFamily, weightKg: Double, stable: Boolean?) {
        assertEquals(family, frame?.family)
        assertTrue("weight ${frame?.weightKg} is not $weightKg", abs((frame?.weightKg ?: -1.0) - weightKg) < 0.006)
        assertEquals(stable, frame?.isStable)
    }

    // -- Fitdays / iComon broadcast ----------------------------------------------------

    /** Six bytes after the echoed address, XORed with the company identifier's high byte. */
    private fun icomon(grams: Long, locked: Boolean, type: Int = 0xAD, key: Int = 0xA0, breakChecksum: Boolean = false): IntArray {
        val value = (if (locked) 1L shl 31 else 0L) or grams
        val payload = mutableListOf(
            (value shr 24).toInt() and 0xFF, (value shr 16).toInt() and 0xFF, (value shr 8).toInt() and 0xFF, value.toInt() and 0xFF, type,
        )
        payload += (payload.sum() and 0x1F) + (if (breakChecksum) 1 else 0)
        return intArrayOf(0xAC, key) + address.reversedArray() + payload.map { it xor key }.toIntArray()
    }

    /** What the user's own scale sent while it was awake with nobody on it (Fitdays
     *  "AAA044", copied from a phone): a weight frame of zero grams. */
    private val realIdleFrame = intArrayOf(0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9)

    @Test
    fun icomonBroadcastReadsLockedAndSettlingWeights() {
        expect(decode(advertisement(icomon(72_350, locked = true), name = "AAA002")), ScaleFamily.ICOMON_BROADCAST, 72.35, true)
        expect(decode(advertisement(icomon(71_900, locked = false))), ScaleFamily.ICOMON_BROADCAST, 71.9, false)
        expect(decode(advertisement(icomon(80_125, locked = true, key = 0x5C))), ScaleFamily.ICOMON_BROADCAST, 80.125, true)
    }

    @Test
    fun icomonBroadcastIgnoresWhatIsNotAWeight() {
        assertNull("impedance frame", decode(advertisement(icomon(500, locked = true, type = 0xA6))))
        assertNull("bad checksum", decode(advertisement(icomon(72_350, locked = true, breakChecksum = true))))
        assertNull("empty platform", decode(advertisement(icomon(0, locked = false))))
    }

    @Test
    fun aScaleWithNobodyOnItIsKnownForWhatItIsButCarriesNoWeight() {
        val idle = advertisement(realIdleFrame, name = "AAA044", services = listOf("FFB0"))
        assertNull("zero grams is not a weigh-in", decode(idle))
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(idle))
        // Its name, its service, or its own address repeated in the frame says what it is.
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(advertisement(realIdleFrame, name = "AAA044")))
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(advertisement(realIdleFrame, services = listOf("FFB0"))))
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(advertisement(realIdleFrame, address = "A0:85:5D:2B:25:33")))
        // Without any of them, the five-bit checksum is too little to go on.
        assertNull(ScaleDecoder.recognise(advertisement(realIdleFrame)))
        assertNull(ScaleDecoder.recognise(advertisement(realIdleFrame, name = "Headphones", address = "A0:85:5D:2B:25:34")))

        // The body measurement that follows a weigh-in is that scale too, and no weight.
        val impedance = advertisement(icomon(500, locked = true, type = 0xA6), name = "AAA044")
        assertNull(decode(impedance))
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(impedance))
        // A frame with a weight is recognised as well as read.
        val weighing = advertisement(icomon(69_200, locked = true), name = "AAA044")
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(weighing))
        expect(decode(weighing), ScaleFamily.ICOMON_BROADCAST, 69.2, true)
    }

    // -- OKOK / Chipsea ------------------------------------------------------------------

    @Test
    fun okokV20ChecksItsChecksumAndResolution() {
        val body = IntArray(19)
        body[6] = 0x05; body[8] = 0x1C; body[9] = 0x43
        body[12] = xor(body, 0, 12, seed = 0x20)
        expect(decode(advertisement(intArrayOf(0xCA, 0x20) + body)), ScaleFamily.OKOK, 72.35, true)

        val coarse = body.copyOf()
        coarse[6] = 0x01; coarse[8] = 0x02; coarse[9] = 0xD3
        coarse[12] = xor(coarse, 0, 12, seed = 0x20)
        expect(decode(advertisement(intArrayOf(0xCA, 0x20) + coarse)), ScaleFamily.OKOK, 72.3, true)

        val broken = body.copyOf()
        broken[12] = broken[12] xor 0xFF
        assertNull(decode(advertisement(intArrayOf(0xCA, 0x20) + broken)))
    }

    @Test
    fun okokV11ReadsKilogramsAndPounds() {
        val kilograms = IntArray(23)
        kilograms[3] = 0x1C; kilograms[4] = 0x43; kilograms[9] = 0x04
        kilograms[16] = xor(kilograms, 0, 16, seed = 0xCA xor 0x11)
        expect(decode(advertisement(intArrayOf(0xCA, 0x11) + kilograms)), ScaleFamily.OKOK, 72.35, null)

        val pounds = IntArray(23)
        pounds[3] = 0x06; pounds[4] = 0x3B; pounds[9] = 0x10   // 159.5 lb
        pounds[16] = xor(pounds, 0, 16, seed = 0xCA xor 0x11)
        expect(decode(advertisement(intArrayOf(0xCA, 0x11) + pounds)), ScaleFamily.OKOK, 72.348, null)
    }

    @Test
    fun okokOlderFormats() {
        expect(decode(advertisement(intArrayOf(0xFF, 0xF0, 0x00, 0x00, 0xD3, 0x02))), ScaleFamily.OKOK, 72.3, null)

        val body = IntArray(13)
        body[0] = 0x02; body[1] = 0xD3; body[6] = 0x01
        expect(decode(advertisement(intArrayOf(0xC0, 0x10) + body)), ScaleFamily.OKOK, 72.3, true)
        body[6] = 0x00
        expect(decode(advertisement(intArrayOf(0xC0, 0x10) + body)), ScaleFamily.OKOK, 72.3, false)

        val stones = IntArray(13)
        stones[0] = 11; stones[1] = 55; stones[6] = 0x19   // 11 st 5.5 lb
        expect(decode(advertisement(intArrayOf(0xC0, 0x10) + stones)), ScaleFamily.OKOK, 11 * 6.35029318 + 5.5 / 2.2046226218, true)
    }

    // -- Renpho / QN broadcast -------------------------------------------------------

    @Test
    fun qnBroadcastStableFlagDependsOnTheModel() {
        val body = IntArray(22)
        body[0] = 0xAA; body[1] = 0xBB; body[15] = 0x20; body[17] = 0x43; body[18] = 0x1C
        expect(decode(advertisement(intArrayOf(0xFF, 0xFF) + body)), ScaleFamily.QN_BROADCAST, 72.35, true)
        body[15] = 0x14
        expect(decode(advertisement(intArrayOf(0xFF, 0xFF) + body)), ScaleFamily.QN_BROADCAST, 72.35, false)
        // Bit 0 only counts for the family that carries 51 0E 03 at 19.
        body[15] = 0x15
        expect(decode(advertisement(intArrayOf(0xFF, 0xFF) + body)), ScaleFamily.QN_BROADCAST, 72.35, false)
        body[19] = 0x51; body[20] = 0x0E; body[21] = 0x03
        expect(decode(advertisement(intArrayOf(0xFF, 0xFF) + body)), ScaleFamily.QN_BROADCAST, 72.35, true)
    }

    // -- Xiaomi --------------------------------------------------------------------------

    private val stamp = intArrayOf(0xEA, 0x07, 12, 5, 23, 0, 0)

    @Test
    fun xiaomiScaleAndBodyCompositionScale() {
        expect(decode(advertisement(serviceData = mapOf("181D" to intArrayOf(0x22, 0x86, 0x38) + stamp))), ScaleFamily.XIAOMI, 72.35, true)
        expect(decode(advertisement(serviceData = mapOf("181D" to intArrayOf(0x02, 0x86, 0x38) + stamp))), ScaleFamily.XIAOMI, 72.35, false)
        expect(decode(advertisement(serviceData = mapOf("181D" to intArrayOf(0x23, 0x4E, 0x3E) + stamp))), ScaleFamily.XIAOMI, 72.348, true)
        assertNull("weight removed", decode(advertisement(serviceData = mapOf("181D" to intArrayOf(0xA2, 0x86, 0x38) + stamp))))

        expect(decode(advertisement(serviceData = mapOf("181B" to intArrayOf(0x02, 0x26) + stamp + intArrayOf(0xF4, 0x01, 0x86, 0x38)))), ScaleFamily.XIAOMI, 72.35, true)
        expect(decode(advertisement(serviceData = mapOf("181B" to intArrayOf(0x02, 0x04) + stamp + intArrayOf(0, 0, 0x86, 0x38)))), ScaleFamily.XIAOMI, 72.35, false)
        expect(decode(advertisement(serviceData = mapOf("181B" to intArrayOf(0x03, 0x20) + stamp + intArrayOf(0, 0, 0x4E, 0x3E)))), ScaleFamily.XIAOMI, 72.348, true)
        assertNull("weight removed", decode(advertisement(serviceData = mapOf("181B" to intArrayOf(0x02, 0xA0) + stamp + intArrayOf(0, 0, 0x86, 0x38)))))
    }

    // -- Other broadcast scales ----------------------------------------------------------

    @Test
    fun scaleUpNeedsItsOwnName() {
        expect(decode(advertisement(intArrayOf(0xE0, 0x1C, 0x43, 0x01, 0xF4) + address, name = "da")), ScaleFamily.SCALE_UP, 72.35, true)
        expect(decode(advertisement(intArrayOf(0xD0, 0x1C, 0x43, 0, 0) + address, name = "da")), ScaleFamily.SCALE_UP, 72.35, false)
        // The flag byte doubles as a company identifier's low byte, so other devices start the same way.
        assertNull(decode(advertisement(intArrayOf(0xE0, 0x1C, 0x43, 0x01, 0xF4) + address, name = "Pixel Buds")))
    }

    @Test
    fun sinocareAndIfit() {
        val body = IntArray(17)
        body[6] = 0xCE; body[7] = 0x01; body[8] = 0x02; body[9] = 0x43; body[10] = 0x1C
        body[16] = xor(body, 6, 16)
        expect(decode(advertisement(intArrayOf(0x64, 0xFF) + body, name = "Weight Scale")), ScaleFamily.LEFU_BROADCAST, 72.35, null)
        expect(decode(advertisement(intArrayOf(0x00, 0x00) + body, name = "IFIT")), ScaleFamily.LEFU_BROADCAST, 72.35, null)
        assertNull("another brand shares the company identifier", decode(advertisement(intArrayOf(0x64, 0xFF) + body, name = "eufy T9149")))
    }

    @Test
    fun etekcityEufyYunmaiAndPicooc() {
        val etekcity = IntArray(20)
        etekcity[0] = 0x01; etekcity[10] = 0x9E; etekcity[11] = 0x1A; etekcity[12] = 0x01; etekcity[15] = 0x01
        expect(decode(advertisement(intArrayOf(0xD0, 0x06) + etekcity, services = listOf("FFD0"))), ScaleFamily.ETEKCITY_BROADCAST, 72.35, true)
        etekcity[15] = 0
        expect(decode(advertisement(intArrayOf(0xD0, 0x06) + etekcity, services = listOf("FFD0"))), ScaleFamily.ETEKCITY_BROADCAST, 72.35, false)

        val eufy = IntArray(19)
        eufy[10] = 0x01; eufy[12] = 0x43; eufy[13] = 0x1C
        expect(decode(advertisement(intArrayOf(0x64, 0xBC) + eufy)), ScaleFamily.EUFY_BROADCAST, 72.35, null)
        eufy[10] = 0x40
        assertNull("a frame without a weight", decode(advertisement(intArrayOf(0x64, 0xBC) + eufy)))

        val yunmai = address.reversedArray() + intArrayOf(0x0B, 0x74, 0x17, 0x04, 0x02, 0x1C, 0x43, 0x00, 0x00, 0x00)
        yunmai[15] = xor(yunmai, 9, 15)
        expect(decode(advertisement(yunmai)), ScaleFamily.YUNMAI_BROADCAST, 72.35, true)
        yunmai[10] = 0x01
        yunmai[15] = xor(yunmai, 9, 15)
        expect(decode(advertisement(yunmai)), ScaleFamily.YUNMAI_BROADCAST, 72.35, false)

        val picooc = address + intArrayOf(0x39, 0x1F, 0x05, 0xA7, 0xFF, 0xFF, 0x06, 0x3B, 0x00, 0x00)
        picooc[15] = 0xFF - (picooc.copyOfRange(0, 15).sum() and 0xFF)
        expect(decode(advertisement(picooc, name = "PICOOC-L")), ScaleFamily.PICOOC_BROADCAST, 72.35, true)
    }

    @Test
    fun otherFormatsThatIdentifyThemselvesAreKnownWhenIdleToo() {
        // Xiaomi with its "weight removed" bit set.
        val removed = advertisement(serviceData = mapOf("181D" to intArrayOf(0xA2, 0x86, 0x38) + stamp))
        assertNull(decode(removed))
        assertEquals(ScaleFamily.XIAOMI, ScaleDecoder.recognise(removed))

        val okok = IntArray(19)
        okok[6] = 0x05
        okok[12] = xor(okok, 0, 12, seed = 0x20)
        assertNull(decode(advertisement(intArrayOf(0xCA, 0x20) + okok)))
        assertEquals(ScaleFamily.OKOK, ScaleDecoder.recognise(advertisement(intArrayOf(0xCA, 0x20) + okok)))

        val qn = IntArray(22)
        qn[0] = 0xAA; qn[1] = 0xBB
        assertEquals(ScaleFamily.QN_BROADCAST, ScaleDecoder.recognise(advertisement(intArrayOf(0xFF, 0xFF) + qn)))
        assertEquals(ScaleFamily.SCALE_UP, ScaleDecoder.recognise(advertisement(intArrayOf(0xE0, 0x00, 0x00, 0, 0) + address, name = "da")))

        // Formats with no checksum, name or service of their own are only known by a weight.
        assertNull(ScaleDecoder.recognise(advertisement(intArrayOf(0xFF, 0xF0, 0x00, 0x00, 0x00, 0x00))))
        val eufy = IntArray(19)
        eufy[10] = 0x01
        assertNull(ScaleDecoder.recognise(advertisement(intArrayOf(0x64, 0xBC) + eufy)))
        assertNull("Apple", ScaleDecoder.recognise(advertisement(intArrayOf(0x4C, 0x00, 0x10, 0x05, 0x0B, 0x1C, 0x6E, 0x2F, 0x5A))))
        assertNull(ScaleDecoder.recognise(advertisement()))
    }

    // -- Connected scales ------------------------------------------------------------------

    @Test
    fun bluetoothStandardWeightAndBodyComposition() {
        val notifications = ScaleDecoder.Notifications()
        expect(notifications.decode(bytes(0x00, 0x86, 0x38), "2A9D"), ScaleFamily.BLUETOOTH_STANDARD, 72.35, true)
        // Pounds, with a time stamp after the weight.
        expect(notifications.decode(bytes(0x03, 0x4E, 0x3E, 0xEA, 0x07, 12, 5, 23, 0, 0), "2A9D"), ScaleFamily.BLUETOOTH_STANDARD, 72.348, true)
        // Flags 0602: weight, impedance and a time stamp, so the weight sits after both.
        val composition = intArrayOf(0x02, 0x06, 0xC8, 0x00, 0xEA, 0x07, 12, 5, 23, 0, 0, 0x88, 0x13, 0x86, 0x38)
        expect(notifications.decode(bytes(*composition), "2A9C"), ScaleFamily.BLUETOOTH_STANDARD, 72.35, true)
        assertNull("no weight in the packet", notifications.decode(bytes(0x00, 0x00, 0xC8, 0x00), "2A9C"))
        assertNull("cut short", notifications.decode(bytes(0x00, 0x04, 0xC8), "2A9C"))
    }

    @Test
    fun bluetoothStandardTimeStampsAreReadOnTheScalesOwnClock() {
        val utc = ZoneId.of("UTC")
        val stamped = intArrayOf(0xEA, 0x07, 12, 5, 23, 4, 9)   // 2026-12-05 23:04:09
        val expected = Instant.ofEpochSecond(1_796_511_849)
        val notifications = ScaleDecoder.Notifications()

        assertEquals(expected, notifications.decode(bytes(*(intArrayOf(0x02, 0x86, 0x38) + stamped)), "2A9D", utc)?.stampedAt)
        // The scale's clock has no time zone: it is read in the phone's.
        assertEquals(
            expected.minusSeconds(19_800),
            notifications.decode(bytes(*(intArrayOf(0x02, 0x86, 0x38) + stamped)), "2A9D", ZoneId.of("Asia/Kolkata"))?.stampedAt,
        )
        assertNull("no stamp in the frame", notifications.decode(bytes(0x00, 0x86, 0x38), "2A9D", utc)?.stampedAt)
        // The flag is what counts, not bytes that happen to follow the weight.
        assertNull(notifications.decode(bytes(*(intArrayOf(0x04, 0x86, 0x38) + stamped)), "2A9D", utc)?.stampedAt)
        // A body composition frame carries it right after the body fat percentage.
        val composition = intArrayOf(0x02, 0x06, 0xC8, 0x00) + stamped + intArrayOf(0x88, 0x13, 0x86, 0x38)
        val frame = notifications.decode(bytes(*composition), "2A9C", utc)
        expect(frame, ScaleFamily.BLUETOOTH_STANDARD, 72.35, true)
        assertEquals(expected, frame?.stampedAt)

        // A scale that does not know the date says so with zeros; the weight still counts.
        val unknown = listOf(
            intArrayOf(0, 0, 0, 0, 0, 0, 0), intArrayOf(0xEA, 0x07, 0, 5, 23, 4, 9),
            intArrayOf(0xEA, 0x07, 13, 5, 23, 4, 9), intArrayOf(0xEA, 0x07, 12, 5, 24, 4, 9),
        )
        for (date in unknown) {
            val undated = notifications.decode(bytes(*(intArrayOf(0x02, 0x86, 0x38) + date)), "2A9D", utc)
            expect(undated, ScaleFamily.BLUETOOTH_STANDARD, 72.35, true)
            assertNull(undated?.stampedAt)
        }
        val cutShort = notifications.decode(bytes(0x02, 0x86, 0x38, 0xEA, 0x07, 12), "2A9D", utc)
        expect(cutShort, ScaleFamily.BLUETOOTH_STANDARD, 72.35, true)
        assertNull(cutShort?.stampedAt)
    }

    private fun ac27(type: Int, body: IntArray): ByteArray {
        val frame = (intArrayOf(0xAC, 0x27) + body + IntArray(16 - body.size) + intArrayOf(type)).toMutableList()
        // Bit 5 of the last byte is a device flag; only the low five bits are the checksum.
        frame += (frame.subList(2, 19).sum() and 0x1F) or 0x20
        return bytes(*frame.toIntArray())
    }

    private fun sequenced(type: Int, body: IntArray): ByteArray {
        val frame = (intArrayOf(0x07, 0x14, 0x00, type) + body + IntArray(15 - body.size)).toMutableList()
        frame += frame.subList(3, 19).sum() and 0x1F
        return bytes(*frame.toIntArray())
    }

    @Test
    fun icomonConnectedSpeaksThreeFramings() {
        val notifications = ScaleDecoder.Notifications()
        // "AC 27": 69 5B 8A is 88 970 g once the flag bits above bit 17 are dropped.
        expect(notifications.decode(ac27(0xD5, intArrayOf(0x80, 0x69, 0x5B, 0x8A)), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 88.97, true)
        expect(notifications.decode(ac27(0xD5, intArrayOf(0x00, 0x69, 0x5B, 0x8A)), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 88.97, false)
        assertNull("a result that carries no weight", notifications.decode(ac27(0xD6, intArrayOf(0, 0, 0x02, 0x10, 0, 0, 0, 0, 0)), "FFB2"))
        assertNull("a stored weigh-in is not a new one", notifications.decode(ac27(0xD8, intArrayOf(0, 0x69, 0x5B, 0x8A)), "FFB2"))

        // Sequenced frames: A2 is the live stream, A3 the result. Some models set flag bits in the top byte.
        expect(notifications.decode(sequenced(0xA2, intArrayOf(0x04, 0x00, 0x69, 0x1A, 0x9E)), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.35, true)
        expect(notifications.decode(sequenced(0xA2, intArrayOf(0x02, 0x00, 0x01, 0x1A, 0x9E)), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.35, false)
        expect(notifications.decode(sequenced(0xA3, intArrayOf(0x00, 0x01, 0x1A, 0x9E, 0x48, 0x02, 0x10)), "FFB3"), ScaleFamily.ICOMON_CONNECTED, 72.35, true)
        assertNull("stored history", notifications.decode(sequenced(0xA4, intArrayOf(0x00, 0x01, 0x1A, 0x9E)), "FFB3"))
        assertNull("device information", notifications.decode(sequenced(0xA1, intArrayOf(0x01, 0x02, 0x03)), "FFB3"))
        expect(notifications.decode(bytes(0x07, 0x09, 0x00, 0xA2, 0x01, 0x00, 0x01, 0x1A, 0x9E), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.35, false)
        val broken = sequenced(0xA2, intArrayOf(0x04, 0x00, 0x01, 0x1A, 0x9E))
        broken[19] = (broken[19].toInt() xor 0x01).toByte()
        assertNull("bad checksum", notifications.decode(broken, "FFB2"))

        // "AC 02": CE is live, CA final, CB impedance.
        expect(notifications.decode(bytes(0xAC, 0x02, 0x1C, 0x43, 0x00, 0x00, 0xCA, 0x29), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.35, true)
        expect(notifications.decode(bytes(0xAC, 0x02, 0x1C, 0x43, 0x00, 0x00, 0xCE, 0x2D), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.35, false)
        assertNull(notifications.decode(bytes(0xAC, 0x02, 0xFD, 0x01, 0x02, 0x10, 0xCB, 0xDB), "FFB2"))
        val finished = IntArray(20)
        finished[0] = 0xAC; finished[1] = 0x02; finished[2] = 0xFF; finished[12] = 0x02; finished[13] = 0xD3
        expect(notifications.decode(bytes(*finished), "FFB2"), ScaleFamily.ICOMON_CONNECTED, 72.3, true)
    }

    @Test
    fun qnConnectedFollowsTheBoardsAnnouncedResolution() {
        val fine = ScaleDecoder.Notifications()
        expect(fine.decode(bytes(0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0x01, 0xF4, 0x01, 0xF0), "FFE1"), ScaleFamily.QN_CONNECTED, 72.35, true)
        expect(fine.decode(bytes(0x10, 0x0B, 0x15, 0x1C, 0x43, 0x00, 0, 0, 0, 0), "FFE1"), ScaleFamily.QN_CONNECTED, 72.35, false)
        // A board counting in 0.01 kg is taken at its word, however heavy.
        expect(fine.decode(bytes(0x10, 0x0B, 0x15, 0x61, 0xA8, 0x01, 0, 0, 0, 0), "FFE1"), ScaleFamily.QN_CONNECTED, 250.0, true)
        assertNull("300.01 kg is past what a person weighs", fine.decode(bytes(0x10, 0x0B, 0x15, 0x75, 0x31, 0x01, 0, 0, 0, 0), "FFE1"))

        val coarse = ScaleDecoder.Notifications()
        assertNull("the announcement carries no weight", coarse.decode(bytes(0x12, 0x11, 0xFF, 0, 0, 0, 0, 0, 0, 0, 0x00, 0, 0, 0), "FFF1"))
        expect(coarse.decode(bytes(0x10, 0x0C, 0xFF, 0x01, 0x02, 0x02, 0xD3, 0x01, 0xF4, 0x01, 0xF0, 0x00), "FFF1"), ScaleFamily.QN_CONNECTED, 72.3, true)
        expect(coarse.decode(bytes(0x10, 0x0C, 0xFF, 0x01, 0x01, 0x02, 0xD3, 0, 0, 0, 0, 0), "FFF1"), ScaleFamily.QN_CONNECTED, 72.3, null)
        expect(coarse.decode(bytes(0x10, 0x0C, 0xFF, 0x01, 0x00, 0x02, 0xD3, 0, 0, 0, 0, 0), "FFF1"), ScaleFamily.QN_CONNECTED, 72.3, false)

        // A board that announced 0.1 kg and then counts in 0.01 kg would read 723.5 kg.
        val mislabelled = ScaleDecoder.Notifications()
        assertNull(mislabelled.decode(bytes(0x12, 0x11, 0xFF, 0, 0, 0, 0, 0, 0, 0, 0x00, 0, 0, 0), "FFE1"))
        expect(mislabelled.decode(bytes(0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0, 0, 0, 0), "FFE1"), ScaleFamily.QN_CONNECTED, 72.35, true)
    }

    @Test
    fun connectedFamilyIsJudgedByAdvertisedServices() {
        assertEquals(ScaleFamily.BLUETOOTH_STANDARD, ScaleDecoder.connectedFamily(listOf("181B"), "MIBFS"))
        assertEquals(ScaleFamily.ICOMON_CONNECTED, ScaleDecoder.connectedFamily(listOf("FFB0"), "MY_SCALE"))
        assertEquals(ScaleFamily.QN_CONNECTED, ScaleDecoder.connectedFamily(listOf("FFE0"), "QN-Scale"))
        assertEquals(ScaleFamily.QN_CONNECTED, ScaleDecoder.connectedFamily(listOf("FFF0", "AE00"), "Fit Plus"))
        // FFF0 alone is shared with scales that speak other protocols.
        assertNull(ScaleDecoder.connectedFamily(listOf("FFF0"), "eufy T9146"))
        assertNull(ScaleDecoder.connectedFamily(listOf("180F"), "Headphones"))
        assertEquals(
            setOf(ScaleFamily.BLUETOOTH_STANDARD, ScaleFamily.ICOMON_CONNECTED, ScaleFamily.QN_CONNECTED),
            ScaleFamily.entries.filter { it.needsConnection }.toSet(),
        )
    }

    @Test
    fun familiesAreSavedUnderTheNamesTheIosAppUses() {
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleFamily.fromStorage("icomonBroadcast"))
        assertEquals(ScaleFamily.BLUETOOTH_STANDARD, ScaleFamily.fromStorage("bluetoothStandard"))
        assertNull(ScaleFamily.fromStorage("somethingNewer"))
        assertNull(ScaleFamily.fromStorage(null))
        assertEquals(ScaleFamily.entries.size, ScaleFamily.entries.map { it.storageName }.toSet().size)
    }

    // -- Not a scale -----------------------------------------------------------------------

    @Test
    fun otherDevicesAreNotReadAsScales() {
        assertNull("Apple", decode(advertisement(intArrayOf(0x4C, 0x00, 0x10, 0x05, 0x0B, 0x1C, 0x6E, 0x2F, 0x5A))))
        assertNull("Microsoft", decode(advertisement(intArrayOf(0x06, 0x00, 0x01, 0x09, 0x20, 0x02) + IntArray(20) { 0x5A })))
        assertNull(decode(advertisement()))
        assertNull(decode(advertisement(intArrayOf(0xFF))))
        val notifications = ScaleDecoder.Notifications()
        assertNull("battery level", notifications.decode(bytes(0x10, 0x0B, 0x15, 0x1C, 0x43, 0x01, 0, 0, 0, 0), "2A19"))
        assertNull(notifications.decode(ByteArray(0), "FFB2"))
        assertNull(notifications.decode(bytes(0x00), "2A9D"))
    }

    @Test
    fun weightsOutsideAPersonsRangeAreDropped() {
        val notifications = ScaleDecoder.Notifications()
        assertEquals("10 kg is the floor", 10.0, notifications.decode(bytes(0x00, 0xD0, 0x07), "2A9D")!!.weightKg, 0.0)
        assertNull("9.995 kg", notifications.decode(bytes(0x00, 0xCF, 0x07), "2A9D"))
        assertEquals(300.0, notifications.decode(bytes(0x00, 0x60, 0xEA), "2A9D")!!.weightKg, 0.0)
        assertNull("300.005 kg", notifications.decode(bytes(0x00, 0x61, 0xEA), "2A9D"))
    }

    /** Random manufacturer data must almost never look like a scale: the search screen
     *  offers a device only after two frames in a row are read. */
    @Test
    fun randomManufacturerDataRarelyDecodesAndIsNeverTakenForAnIdleScale() {
        val random = Random(20261205)
        var decoded = 0
        var recognised = 0
        repeat(100_000) {
            val payload = IntArray(random.nextInt(4, 29)) { random.nextInt(256) }
            if (decode(advertisement(payload)) != null) decoded += 1
            if (ScaleDecoder.recognise(advertisement(payload, name = "Headphones")) != null) recognised += 1
        }
        assertTrue("$decoded of 100000 random payloads read as a scale", decoded < 250)
        assertTrue("$recognised of 100000 random payloads were taken for an idle scale", recognised < 60)
    }
}
