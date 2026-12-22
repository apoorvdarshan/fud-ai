package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.rows
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** shared/scale-readings/examples.json, for the rules in its README. */
class ScaleReadingParityTest {
    private val shared = SharedExample.load("scale-readings")

    @Test
    fun advertisementsMatchSharedExamples() {
        for (row in shared.rows("advertisements")) {
            val name = row["name"].string
            val advertisement = ScaleAdvertisement(
                localName = row.optional("localName")?.string,
                manufacturerData = listOfNotNull(row.optional("manufacturer")?.let(::bytes)),
                serviceData = row.optional("serviceData")?.fields.orEmpty().mapValues { bytes(it.value) },
                serviceUuids = row.optional("services")?.strings.orEmpty(),
            )
            assertFrame(name, row["weight"], ScaleDecoder.decode(advertisement))
            assertEquals(name, row["known"].orNull?.string, ScaleDecoder.recognise(advertisement)?.storageName)
        }
        for (row in shared.rows("bodyMeasurements")) {
            val name = row["name"].string
            val advertisement = ScaleAdvertisement(manufacturerData = listOf(bytes(row["manufacturer"])))
            assertEquals(name, row["ohms"].orNull?.double, ScaleDecoder.impedance(advertisement))
            assertEquals(name, row["failed"].bool, ScaleDecoder.bodyMeasurementFailed(advertisement))
        }
    }

    @Test
    fun connectionsMatchSharedExamples() {
        for (row in shared.rows("connections")) {
            val notifications = ScaleDecoder.Notifications()
            for (frame in row["frames"].list) {
                val reading = notifications.decode(bytes(frame["bytes"]), frame["from"].string, ZoneId.of(row["zone"].string))
                assertFrame("${row["name"]}: ${frame["bytes"]}", frame["weight"], reading)
            }
        }
        for (row in shared.rows("families")) {
            assertEquals("$row", row[2].orNull?.string, ScaleDecoder.connectedFamily(row[0].strings, row[1].orNull?.string)?.storageName)
        }
    }

    private fun assertFrame(name: String, example: SharedExample, frame: ScaleFrame?) {
        val expected = example.orNull
        assertEquals(name, expected?.get("family")?.string, frame?.family?.storageName)
        if (expected == null || frame == null) return
        assertEquals(name, expected["kg"].double, frame.weightKg, 1e-6)
        assertEquals(name, expected["stable"].orNull?.bool, frame.isStable)
        assertEquals(name, expected.optional("at")?.string?.let(Instant::parse), frame.stampedAt)
    }

    private fun bytes(hex: SharedExample): ByteArray = hex.string.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
