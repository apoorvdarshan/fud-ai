package com.apoorvdarshan.calorietracker.services.scale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Reading an advertisement's bytes, and the text a user can copy when their scale is not
 * recognised. Mirrors the iOS app's tests of the same.
 */
class ScaleSearchTest {
    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    /** One field of an advertisement: its length, its type, its bytes. */
    private fun field(type: Int, vararg body: Int): IntArray = intArrayOf(body.size + 1, type, *body)

    private fun advertisement(vararg fields: IntArray, address: String? = null, fallbackName: String? = null): ScaleAdvertisement =
        ScaleAdvertisementParser.parse(bytes(*fields.flatMap { it.asList() }.toIntArray()), address, fallbackName)

    // -- Reading advertisements --------------------------------------------------------

    @Test
    fun theUsersOwnScaleIsReadFromItsBytes() {
        // What the Fitdays "AAA044" sent with nobody on it: flags, its service, its frame,
        // then (in the scan response Android appends) its name.
        val frame = intArrayOf(0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9)
        val heard = advertisement(
            field(0x01, 0x06),
            field(0x03, 0xB0, 0xFF),
            field(0xFF, *frame),
            field(0x09, *"AAA044".map { it.code }.toIntArray()),
            address = "A0:85:5D:2B:25:33",
        )
        assertEquals("AAA044", heard.localName)
        assertEquals(listOf("FFB0"), heard.serviceUuids)
        assertEquals("the company identifier stays in front, as the scale sent it", "aca033252b5d85a0a02ca0a00db9", heard.manufacturerData.single().hex())
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(heard))
        assertNull("nobody is on it", ScaleDecoder.decode(heard))

        // The name alone, the service alone, or the address the frame repeats, each says what it is.
        assertEquals(ScaleFamily.ICOMON_BROADCAST, ScaleDecoder.recognise(advertisement(field(0xFF, *frame), address = "A0:85:5D:2B:25:33")))
        assertNull(ScaleDecoder.recognise(advertisement(field(0xFF, *frame), address = "A0:85:5D:2B:25:34")))
    }

    @Test
    fun advertisementsAreReducedToWhatTheDecodersRead() {
        val heard = advertisement(
            field(0xFF, 0xFF, 0xF0, 0x00, 0x00, 0xD3, 0x02),
            field(0x02, 0xB0, 0xFF),
            field(0x03, 0x1D, 0x18),
            field(0x16, 0x1B, 0x18, 0x02, 0x20),
            fallbackName = "MY_SCALE",
        )
        assertEquals("the remembered name stands in when the advertisement has none", "MY_SCALE", heard.localName)
        assertEquals(listOf("FFB0", "181D"), heard.serviceUuids)
        assertEquals(setOf("181B"), heard.serviceData.keys)
        assertEquals("0220", heard.serviceData.getValue("181B").hex())
        assertEquals(72.3, ScaleDecoder.decode(heard)?.weightKg)

        val named = advertisement(field(0x09, 0x41, 0x41, 0x41, 0x30, 0x30, 0x32), fallbackName = "old name")
        assertEquals("AAA002", named.localName)
        assertTrue(named.manufacturerData.isEmpty())
        // A shortened name is better than none, and gives way to the complete one.
        assertEquals("AAA", advertisement(field(0x08, 0x41, 0x41, 0x41)).localName)
        assertEquals("AAA002", advertisement(field(0x08, 0x41, 0x41, 0x41), field(0x09, 0x41, 0x41, 0x41, 0x30, 0x30, 0x32)).localName)
    }

    @Test
    fun twoRecordsFromOneCompanyAreBothKept() {
        // Android's own ScanRecord keeps one record per company identifier.
        val heard = advertisement(field(0xFF, 0x64, 0xFF, 0x01, 0x02), field(0xFF, 0x64, 0xFF, 0x03, 0x04))
        assertEquals(listOf("64ff0102", "64ff0304"), heard.manufacturerData.map { it.hex() })
    }

    @Test
    fun longerUuidsAreReadLowByteFirst() {
        val base = intArrayOf(0xFB, 0x34, 0x9B, 0x5F, 0x80, 0x00, 0x00, 0x80, 0x00, 0x10, 0x00, 0x00)
        val heard = advertisement(
            field(0x07, *base, 0x1B, 0x18, 0x00, 0x00),
            field(0x06, 0x9E, 0xCA, 0xDC, 0x24, 0x0E, 0xE5, 0xA9, 0xE0, 0x93, 0xF3, 0xA3, 0xB5, 0x01, 0x00, 0x40, 0x6E),
            field(0x05, 0xB0, 0xFF, 0x00, 0x00),
            field(0x21, *base, 0x1D, 0x18, 0x00, 0x00, 0x02, 0x84),
            field(0x20, 0x1B, 0x18, 0x00, 0x00, 0x07),
        )
        assertEquals(listOf("181B", "6E400001-B5A3-F393-E0A9-E50E24DCCA9E", "FFB0"), heard.serviceUuids)
        assertEquals(mapOf("181D" to "0284", "181B" to "07"), heard.serviceData.mapValues { it.value.hex() })
    }

    @Test
    fun brokenOrEmptyAdvertisementsAreReadAsFarAsTheyGo() {
        assertNull(ScaleAdvertisementParser.parse(null, null, null).localName)
        assertEquals("kept", ScaleAdvertisementParser.parse(ByteArray(0), null, "kept").localName)
        // A field that claims more bytes than there are ends the reading.
        val cut = ScaleAdvertisementParser.parse(bytes(0x03, 0x03, 0xB0, 0xFF, 0x09, 0xFF, 0xAC), null, null)
        assertEquals(listOf("FFB0"), cut.serviceUuids)
        assertTrue(cut.manufacturerData.isEmpty())
        // So does the padding after the last field.
        val padded = ScaleAdvertisementParser.parse(bytes(0x03, 0x03, 0xB0, 0xFF, 0x00, 0x00, 0x03, 0x03, 0x1D, 0x18), null, null)
        assertEquals(listOf("FFB0"), padded.serviceUuids)
        // A field too short to hold what its type says is passed over.
        val short = ScaleAdvertisementParser.parse(bytes(0x02, 0xFF, 0x4C, 0x02, 0x16, 0x1B, 0x02, 0x03, 0xB0), null, null)
        assertTrue(short.manufacturerData.isEmpty() && short.serviceData.isEmpty() && short.serviceUuids.isEmpty())
    }

    @Test
    fun shortUuidsAreSpelledOneWay() {
        assertEquals("FFB0", ScaleAdvertisementParser.shortUuid("ffb0"))
        assertEquals("181B", ScaleAdvertisementParser.shortUuid(UUID.fromString("0000181b-0000-1000-8000-00805f9b34fb")))
        assertEquals(
            "6E400001-B5A3-F393-E0A9-E50E24DCCA9E",
            ScaleAdvertisementParser.shortUuid(UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")),
        )
        // Every characteristic that is subscribed to is named the way Android's UUIDs come out.
        for ((service, characteristics) in ScaleDecoder.notifyCharacteristics) {
            for (short in characteristics + service) {
                assertEquals(short, ScaleAdvertisementParser.shortUuid(UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")))
            }
        }
    }

    @Test
    fun characteristicPropertiesAreAbbreviated() {
        assertEquals("rn", ScaleAdvertisementParser.propertyLetters(0x02 or 0x10))
        assertEquals("w", ScaleAdvertisementParser.propertyLetters(0x04))
        assertEquals("wi", ScaleAdvertisementParser.propertyLetters(0x08 or 0x20))
        assertEquals("", ScaleAdvertisementParser.propertyLetters(0))
    }

    @Test
    fun oneAdvertisementReadsAsOneLineOfTheCopiedDetails() {
        val idle = advertisement(field(0xFF, 0xAC, 0xA0, 0x33, 0x25, 0x2B, 0x5D, 0x85, 0xA0, 0xA0, 0x2C, 0xA0, 0xA0, 0x0D, 0xB9))
        assertEquals("adv aca033252b5d85a0a02ca0a00db9 -", scaleTraceLine(idle, null))
        val locked = ScaleFrame(ScaleFamily.ICOMON_BROADCAST, 69.2, true)
        assertEquals("adv aca033252b5d85a0a02ca0a00db9 69.2kg locked", scaleTraceLine(idle, locked))
        assertEquals("adv aca033252b5d85a0a02ca0a00db9 68.9kg settling", scaleTraceLine(idle, locked.copy(weightKg = 68.9, isStable = false)))
        val xiaomi = advertisement(field(0x16, 0x1B, 0x18, 0x02, 0x20))
        assertEquals("adv 181B=0220 -", scaleTraceLine(xiaomi, null))
        assertEquals("adv 72.3kg unflagged", scaleTraceLine(ScaleAdvertisement(), ScaleFrame(ScaleFamily.EUFY_BROADCAST, 72.3, null)))
    }

    // -- What a search heard -----------------------------------------------------------

    private fun ScaleSearch.hear(
        id: String,
        advertisement: ScaleAdvertisement,
        connectable: Boolean = false,
        signal: Int = -60,
    ): Boolean {
        val frame = ScaleDecoder.decode(advertisement)
        return note(
            id, advertisement, frame,
            idleFamily = if (frame == null) ScaleDecoder.recognise(advertisement) else null,
            connectedFamily = if (connectable) ScaleDecoder.connectedFamily(advertisement.serviceUuids, advertisement.localName) else null,
            connectable = connectable, signal = signal,
        )
    }

    @Test
    fun aBroadcastHasToBeReadTwiceBeforeItIsOffered() {
        val search = ScaleSearch()
        // Xiaomi Mi Scale: 72.3 kg, settled.
        val weighing = advertisement(field(0x16, 0x1D, 0x18, 0x22, 0x7C, 0x38, 0xB2, 0x07, 0x01, 0x01, 0x12, 0x10, 0x1A))
        assertEquals(72.3, ScaleDecoder.decode(weighing)?.weightKg)
        assertFalse("one frame can look like a scale by chance", search.hear("AA:BB:CC:00:00:01", weighing))
        assertTrue(search.hear("AA:BB:CC:00:00:01", weighing))
        assertEquals(ScaleCandidate("AA:BB:CC:00:00:01", "", ScaleFamily.XIAOMI, 72.3, -60), search.candidates.single())
        assertFalse("hearing the same again changes nothing", search.hear("AA:BB:CC:00:00:01", weighing))
        assertTrue("a new signal strength does", search.hear("AA:BB:CC:00:00:01", weighing, signal = -48))

        // A scale that is connected to is offered at once: its services say what it is.
        val standard = advertisement(field(0x03, 0x1D, 0x18), field(0x09, 0x53, 0x63, 0x61, 0x6C, 0x65))
        assertTrue(search.hear("AA:BB:CC:00:00:02", standard, connectable = true, signal = -70))
        assertEquals(listOf(ScaleFamily.XIAOMI, ScaleFamily.BLUETOOTH_STANDARD), search.candidates.map { it.family })
        assertNull(search.candidates.last().weightKg)

        search.clear()
        assertTrue(search.candidates.isEmpty())
        assertFalse("and a new search starts counting afresh", search.hear("AA:BB:CC:00:00:01", weighing))
    }

    @Test
    fun aBusyPlaceDoesNotGrowTheSearchWithoutBound() {
        val search = ScaleSearch()
        val weighing = advertisement(field(0x16, 0x1D, 0x18, 0x22, 0x7C, 0x38, 0xB2, 0x07, 0x01, 0x01, 0x12, 0x10, 0x1A))
        for (index in 0 until 500) search.hear("AA:BB:CC:00:%02X:%02X".format(index / 256, index % 256), ScaleAdvertisement(localName = "Device $index"))
        assertEquals("Devices heard: 40", search.details("header").lines()[2])
        // A device that turns up once the search is full is not taken in.
        assertFalse(search.hear("AA:BB:CC:FF:FF:FF", weighing))
        assertFalse(search.hear("AA:BB:CC:FF:FF:FF", weighing))
        assertTrue(search.candidates.isEmpty())
    }

    @Test
    fun searchDetailsLeaveOutApplesDevicesAndPutTheStrongestFirst() {
        val search = ScaleSearch()
        repeat(9) { search.hear("AA:00:00:00:00:01", advertisement(field(0xFF, 0x4C, 0x00, 0x10, 0x05)), connectable = true, signal = -40) }
        repeat(3) {
            search.hear("AA:00:00:00:00:02", advertisement(field(0x03, 0x0F, 0x18), field(0xFF, 0x06, 0x00), field(0x09, *"Headphones".map { c -> c.code }.toIntArray())), connectable = true, signal = -70)
        }
        repeat(14) {
            search.hear(
                "AA:00:00:00:00:03",
                advertisement(field(0x03, 0xB0, 0xFF), field(0xFF, 0xAC, 0xA0), field(0x16, 0x1B, 0x18, 0x02, 0x20), field(0x09, *"MY_SCALE".map { c -> c.code }.toIntArray())),
                connectable = true, signal = -50,
            )
        }
        val details = search.details("Fud AI test")
        val lines = details.lines()
        assertEquals(listOf("Bluetooth scale details", "Fud AI test", "Devices heard: 2"), lines.take(3))
        assertEquals("1. name=MY_SCALE signal=-50 heard=14 read=0 connectable=true services=FFB0 maker=aca0 serviceData=181B=0220 idle=0", lines[3])
        assertTrue(lines[4].startsWith("2. name=Headphones"))
        assertFalse("4c00" in details)
    }

    @Test
    fun searchDetailsEndWithWhatTheChosenScaleSent() {
        val details = ScaleSearch().details("Fud AI test", listOf("Chosen scale: name=MY_SCALE format=icomonConnected", "connected", "FFB2 0714"))
        assertEquals(
            listOf(
                "Bluetooth scale details", "Fud AI test", "Devices heard: 0",
                "Chosen scale: name=MY_SCALE format=icomonConnected", "connected", "FFB2 0714",
            ),
            details.lines(),
        )
    }

    @Test
    fun theCopiedDetailsOnlyCarryTheChosenScalesOwnConnection() {
        val notes = ScaleNotes()
        notes.add("connected")
        notes.add("FFB2 0714")
        val connected = PairedScale("AA:00:00:00:00:01", "MY_SCALE", ScaleFamily.ICOMON_CONNECTED)
        val chosenSince = PairedScale("AA:00:00:00:00:02", "", ScaleFamily.OKOK, clockAgrees = true)

        assertEquals(
            listOf("Chosen scale: name=MY_SCALE format=icomonConnected clock=-", "connected", "FFB2 0714"),
            ScaleSearch.chosenLines(connected, notes, connected.id),
        )
        // The record of a connection to the scale chosen before says nothing about this one.
        assertEquals(listOf("Chosen scale: name=- format=okok clock=agrees"), ScaleSearch.chosenLines(chosenSince, notes, connected.id))
        assertEquals(1, ScaleSearch.chosenLines(connected, notes, null).size)
        assertEquals("clock=differs", ScaleSearch.chosenLines(connected.copy(clockAgrees = false), notes, null).single().substringAfterLast(' '))
        assertTrue(ScaleSearch.chosenLines(null, notes, connected.id).isEmpty())
    }

    @Test
    fun aConnectionsRecordCountsRepeatsAndKeepsItsStartAndItsLatestFrames() {
        val notes = ScaleNotes()
        notes.add("connected")
        notes.add("FFB2 0714a2")
        notes.add("FFB2 0714a2")
        notes.add("FFB2 0714a2")
        notes.add("FFB3 0714a3")
        notes.add("FFB2 0714a2")
        assertEquals(listOf("connected", "FFB2 0714a2 x3", "FFB3 0714a3", "FFB2 0714a2"), notes.lines)

        // A long weigh-in: the start explains the scale, the end holds the settled weight.
        val long = ScaleNotes()
        for (index in 0 until 500) long.add("frame $index")
        val startLimit = ScaleNotes.START_LIMIT
        val latestLimit = ScaleNotes.LATEST_LIMIT
        assertEquals(startLimit + 1 + latestLimit, long.lines.size)
        assertEquals("frame 0", long.lines.first())
        assertEquals("frame ${startLimit - 1}", long.lines[startLimit - 1])
        assertEquals("(${500 - startLimit - latestLimit} more)", long.lines[startLimit])
        assertEquals("frame ${500 - latestLimit}", long.lines[startLimit + 1])
        assertEquals("frame 499", long.lines.last())
        long.add("frame 499")
        long.add("frame 499")
        assertEquals("the locked value a scale keeps repeating", "frame 499 x3", long.lines.last())
        assertEquals(startLimit + 1 + latestLimit, long.lines.size)
    }
}
