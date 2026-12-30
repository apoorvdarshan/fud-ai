package com.apoorvdarshan.calorietracker.services.scale

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** One weight a scale reported over Bluetooth, already converted to kilograms. */
data class ScaleFrame(
    /** The scale family whose format matched. */
    val family: ScaleFamily,
    val weightKg: Double,
    /**
     * What the scale says about this value: `true` once the display has locked, `false`
     * while it is still settling, `null` when the format carries no such flag (the caller
     * then waits for the value to stop changing).
     */
    val isStable: Boolean?,
    /**
     * When the scale says the weigh-in was taken, for the formats that carry the scale's
     * own time stamp. The scale's clock has no time zone and may never have been set, so
     * this is only compared with the phone's clock, never used as the date of an entry
     * (see [ScaleClock]).
     */
    val stampedAt: Instant? = null,
)

/**
 * The scale families Fud AI can read. Each case is one wire format, not one brand: a
 * format is usually shared by many relabelled scales. The names are what is saved for a
 * chosen scale, so they match the iOS app's.
 */
enum class ScaleFamily(
    val storageName: String,
    /** The brand or app the format is best known by. Null for scales that follow the
     *  Bluetooth standard, which have no brand of their own to show. */
    val brand: String?,
    /** True when the scale has to be connected to; false when it only broadcasts. */
    val needsConnection: Boolean = false,
) {
    BLUETOOTH_STANDARD("bluetoothStandard", null, needsConnection = true),
    ICOMON_BROADCAST("icomonBroadcast", "Fitdays / iComon"),
    ICOMON_CONNECTED("icomonConnected", "Fitdays / iComon", needsConnection = true),
    XIAOMI("xiaomi", "Xiaomi Mi Scale"),
    OKOK("okok", "OKOK / Chipsea"),
    QN_BROADCAST("qnBroadcast", "Renpho / QN"),
    QN_CONNECTED("qnConnected", "Renpho / QN", needsConnection = true),
    SCALE_UP("scaleUp", "Scale Up"),
    LEFU_BROADCAST("lefuBroadcast", "Sinocare / IFIT"),
    ETEKCITY_BROADCAST("etekcityBroadcast", "Etekcity"),
    EUFY_BROADCAST("eufyBroadcast", "Eufy"),
    YUNMAI_BROADCAST("yunmaiBroadcast", "Yunmai"),
    PICOOC_BROADCAST("picoocBroadcast", "PICOOC");

    companion object {
        fun fromStorage(name: String?): ScaleFamily? = entries.firstOrNull { it.storageName == name }
    }
}

/** What a scale puts in its Bluetooth advertisement, as the scanner hands it over. */
class ScaleAdvertisement(
    val localName: String? = null,
    /** Each manufacturer record with its two-byte company identifier in front, low byte first. */
    val manufacturerData: List<ByteArray> = emptyList(),
    /** Service data keyed by the service's short UUID, uppercased ("181B"). */
    val serviceData: Map<String, ByteArray> = emptyMap(),
    /** Advertised service UUIDs, uppercased short form where one exists ("FFB0"). */
    val serviceUuids: List<String> = emptyList(),
    /** The scale's own address ("A0:85:5D:2B:25:33"). Some formats repeat it in their frames. */
    val address: String? = null,
)

/**
 * Decoders for the weight a scale sends. They only read; nothing here writes to a scale.
 * Every decoder rejects anything outside [plausibleKg], so a frame that merely looks like
 * a known format cannot produce a nonsense weight.
 *
 * The Bluetooth standard formats follow the Weight Scale and Body Composition service
 * specifications. The vendor byte layouts are the ones the openScale project
 * (github.com/oliexdev/openScale) and ESPHome's `xiaomi_miscale` component document for
 * these scales; this is an independent implementation of them, kept in step with the iOS
 * app's `ScaleDecoder`.
 */
object ScaleDecoder {
    /** A person standing on a bathroom scale. Lighter loads (a bag, a pet, an empty
     *  platform) and impossible values are ignored. */
    val plausibleKg = 10.0..300.0

    const val POUNDS_PER_KILOGRAM = 2.2046226218
    private const val KILOGRAMS_PER_STONE = 6.35029318

    // -- Advertisements (scales that broadcast) --------------------------------------

    /** What an advertisement says once its format is recognised, before asking whether
     *  the weight is one a person could have. */
    private class Reading(
        val family: ScaleFamily,
        val kg: Double,
        val stable: Boolean?,
        /** True when the format identifies itself (a checksum, a signature, the scale's
         *  own name, service or address), so the scale is known for what it is even with
         *  nobody standing on it. */
        val selfIdentifying: Boolean = true,
    )

    /** The weight in an advertisement, or null when it carries none we can read. */
    fun decode(advertisement: ScaleAdvertisement): ScaleFrame? {
        for (reading in readings(advertisement)) {
            frame(reading.family, reading.kg, reading.stable)?.let { return it }
        }
        return null
    }

    /**
     * The family of a scale that is awake with nobody on it: its advertisement has the
     * shape of a known format, whatever weight it carries. Only formats that identify
     * themselves are told apart this way, so that a scale can be chosen without standing
     * on it and other devices are not mistaken for one.
     */
    fun recognise(advertisement: ScaleAdvertisement): ScaleFamily? =
        readings(advertisement).firstOrNull { it.selfIdentifying }?.family

    /** Every format the advertisement fits, in the order they are tried. */
    private fun readings(adv: ScaleAdvertisement): List<Reading> {
        // A kitchen scale weighs food, never the user (see [KitchenScaleDecoder]).
        if (KitchenScaleDecoder.isKitchenScale(adv.localName)) return emptyList()
        val found = mutableListOf<Reading>()
        xiaomi(adv)?.let(found::add)
        val name = adv.localName.orEmpty().trim()
        for (record in adv.manufacturerData) {
            val mfg = record.unsigned()
            if (mfg.size < 4) continue
            val company = mfg[0] or (mfg[1] shl 8)
            val body = mfg.copyOfRange(2, mfg.size)   // manufacturer data after the company identifier
            found += listOfNotNull(
                qnBroadcast(company, body),
                etekcity(company, body, adv.serviceUuids),
                okok(company, body),
                yunmai(mfg),
                picooc(mfg, name),
                lefuBroadcast(company, body, name),
                eufy(company, body),
                icomonBroadcast(mfg, name, adv.serviceUuids, adv.address),
                scaleUp(mfg, name),
            )
        }
        return found
    }

    /** Xiaomi Mi Scale (service data 181D, 10 bytes) and Mi Body Composition Scale
     *  (service data 181B, 13 bytes). */
    private fun xiaomi(adv: ScaleAdvertisement): Reading? {
        adv.serviceData["181D"]?.unsigned()?.takeIf { it.size == 10 }?.let { d ->
            val control = d[0]
            // Bit 7: the weight was taken off. Still this scale, with nothing to read.
            return xiaomiReading(if (control and 0x80 == 0) le16(d, 1) else 0, control, control and 0x20 != 0)
        }
        adv.serviceData["181B"]?.unsigned()?.takeIf { it.size == 13 }?.let { d ->
            return xiaomiReading(if (d[1] and 0x80 == 0) le16(d, 11) else 0, d[0], d[1] and 0x20 != 0)
        }
        return null
    }

    private fun xiaomiReading(raw: Int, unitByte: Int, stable: Boolean): Reading {
        val kg = when {
            unitByte and 0x01 != 0 -> raw / 100.0 / POUNDS_PER_KILOGRAM   // pounds
            unitByte and 0x10 != 0 -> raw / 100.0 / 2                     // jin (half kilograms)
            else -> raw / 200.0
        }
        return Reading(ScaleFamily.XIAOMI, kg, stable)
    }

    /** Renpho / QN / FITINDEX scales that only broadcast: company FFFF, header AA BB,
     *  status at 15, weight at 17 (little-endian, 0.01 kg). */
    private fun qnBroadcast(company: Int, body: IntArray): Reading? {
        if (company != 0xFFFF || body.size < 19 || body[0] != 0xAA || body[1] != 0xBB) return null
        val status = body[15]
        // One model family (FITINDEX FT-26R, marked by 51 0E 03 at 19) latches bit 0
        // instead of bit 5 when the display settles.
        val isFT26R = body.size >= 22 && body[19] == 0x51 && body[20] == 0x0E && body[21] == 0x03
        val stable = status and 0x20 != 0 || (isFT26R && status and 0x01 != 0)
        return Reading(ScaleFamily.QN_BROADCAST, le16(body, 17) / 100.0, stable)
    }

    /** Etekcity Fit 8S: company 06D0 with service FFD0, 20 bytes, weight in grams at 10. */
    private fun etekcity(company: Int, body: IntArray, services: List<String>): Reading? {
        if (company != 0x06D0 || body.size != 20 || "FFD0" !in services) return null
        val grams = body[10] or (body[11] shl 8) or (body[12] shl 16)
        return Reading(ScaleFamily.ETEKCITY_BROADCAST, grams / 1000.0, body[15] == 0x01)
    }

    /** OKOK / Chipsea broadcast scales, four generations told apart by company identifier.
     *  The two older ones carry no checksum, so they are only known by their weight. */
    private fun okok(company: Int, body: IntArray): Reading? = when {
        company == 0x20CA -> {
            if (body.size != 19 || xor(body, 0, 12, seed = 0x20) != body[12]) null
            else Reading(ScaleFamily.OKOK, be16(body, 8) / (if (body[6] and 0x04 != 0) 100.0 else 10.0), body[6] and 0x01 != 0)
        }
        company == 0x11CA -> {
            if (body.size != 23 || xor(body, 0, 16, seed = 0xCA xor 0x11) != body[16]) null
            else Reading(ScaleFamily.OKOK, okokWeight(body[3], body[4], body[9]), null)
        }
        company == 0xF0FF -> {
            if (body.size < 4) null
            else Reading(ScaleFamily.OKOK, le16(body, 2) / 10.0, null, selfIdentifying = false)
        }
        // Any company identifier whose low byte is C0; the frame embeds the scale's address.
        company and 0xFF == 0xC0 && body.size >= 13 ->
            Reading(ScaleFamily.OKOK, okokWeight(body[0], body[1], body[6]), body[6] and 0x01 != 0, selfIdentifying = false)
        else -> null
    }

    /** OKOK weight field: resolution in bits 1-2 and unit in bits 3-4 of [attributes]. */
    private fun okokWeight(msb: Int, lsb: Int, attributes: Int): Double {
        val divider = when ((attributes shr 1) and 0x3) {
            1 -> 1.0
            2 -> 100.0
            else -> 10.0
        }
        val raw = ((msb shl 8) or lsb).toDouble()
        return when ((attributes shr 3) and 0x3) {
            0 -> raw / divider
            1 -> raw / divider / 2                        // jin
            2 -> raw / divider / POUNDS_PER_KILOGRAM      // pounds
            else -> msb * KILOGRAMS_PER_STONE + lsb / divider / POUNDS_PER_KILOGRAM   // stones:pounds
        }
    }

    /** Yunmai X: 16 bytes, signature at 6, state at 10, weight at 11 (big-endian, 0.01 kg). */
    private fun yunmai(mfg: IntArray): Reading? {
        if (mfg.size != 16) return null
        val signature = listOf(mfg[6], mfg[7], mfg[8])
        if (signature != listOf(0x0B, 0x74, 0x17) && signature != listOf(0x06, 0x52, 0x11)) return null
        if (xor(mfg, 9, 15) != mfg[15]) return null
        return Reading(ScaleFamily.YUNMAI_BROADCAST, be16(mfg, 11) / 100.0, mfg[10] >= 0x02)
    }

    /** PICOOC Mini Lite ("PICOOC-L"): 16 bytes that sum to FF, weight at 8 in 0.05 kg. */
    private fun picooc(mfg: IntArray, name: String): Reading? {
        if (mfg.size != 16 || !name.uppercase().startsWith("PICOOC")) return null
        if (mfg.sum() and 0xFF != 0xFF) return null
        return Reading(ScaleFamily.PICOOC_BROADCAST, be16(mfg, 8) / 20.0, mfg[6] == 0x39)
    }

    /** Sinocare "Weight Scale" and the Lefu-made IFIT: checksum over 6..15, weight at 9. */
    private fun lefuBroadcast(company: Int, body: IntArray, name: String): Reading? {
        if ((company != 0xFF64 && company != 0x0000) || body.size <= 16) return null
        if (name.uppercase() !in setOf("WEIGHT SCALE", "IFIT")) return null
        if (xor(body, 6, 16) != body[16]) return null
        return Reading(ScaleFamily.LEFU_BROADCAST, le16(body, 9) / 100.0, null)
    }

    /** Eufy C20: company BC64, weight at 12 (little-endian, 0.01 kg) when flag bit 0 is
     *  set. Other Eufy devices share the company identifier, so it is only known by its weight. */
    private fun eufy(company: Int, body: IntArray): Reading? {
        if (company != 0xBC64 || body.size < 14 || body[10] and 0x01 == 0) return null
        return Reading(ScaleFamily.EUFY_BROADCAST, le16(body, 12) / 100.0, null, selfIdentifying = false)
    }

    /**
     * Fitdays / iComon "AAA" boards: six bytes after the echoed address, XORed with the
     * company identifier's high byte. Bit 31 marks the locked value; the low 18 bits are
     * grams. The scale sends the same frame with a weight of zero while it is awake with
     * nobody on it, and a second kind (A6) for the body measurement that follows a weigh-in.
     */
    private fun icomonBroadcast(mfg: IntArray, name: String, services: List<String>, address: String?): Reading? {
        if (mfg.size < 14) return null
        val key = mfg[1]
        val payload = IntArray(6) { mfg[8 + it] xor key }
        if ((payload[0] + payload[1] + payload[2] + payload[3] + payload[4]) and 0x1F != payload[5] and 0x1F) return null
        // A five-bit checksum alone is met by one frame in thirty-two from any device.
        // With a weight on it the user sees that weight and picks by it; with none, the
        // scale's own name, service or address (which the frame repeats) has to say what it is.
        val named = name.uppercase().startsWith("AAA") || "FFB0" in services || echoesAddress(mfg, address)
        return when (payload[4]) {
            0xAD -> {
                val value = (payload[0].toLong() shl 24) or (payload[1].toLong() shl 16) or (payload[2].toLong() shl 8) or payload[3].toLong()
                Reading(ScaleFamily.ICOMON_BROADCAST, (value and 0x3FFFF) / 1000.0, (value ushr 31) == 1L, selfIdentifying = named)
            }
            0xA6 -> Reading(ScaleFamily.ICOMON_BROADCAST, 0.0, false, selfIdentifying = named)
            else -> null
        }
    }

    /** Foot-to-foot resistance of a person. Outside this the scale did not get a reading. */
    val plausibleOhms = 200.0..1500.0

    /**
     * The body measurement a Fitdays / iComon "AAA" board broadcasts once the weight has
     * locked: the resistance between the feet, in ohms. It is the second kind of frame
     * (A6), with the resistance in its first two bytes. Null for anything else, and for a
     * value no body has (the scale sends zero when it could not measure, through socks
     * for instance).
     */
    fun impedance(advertisement: ScaleAdvertisement): Double? =
        bodyMeasurement(advertisement)?.takeIf { it in plausibleOhms }

    /**
     * True when the scale tried its body measurement and got none: nothing conducts
     * through socks or shoes, and very dry skin can do the same.
     */
    fun bodyMeasurementFailed(advertisement: ScaleAdvertisement): Boolean =
        bodyMeasurement(advertisement)?.let { it !in plausibleOhms } ?: false

    /** The resistance in a body-measurement frame, whatever it says; null without such a frame. */
    private fun bodyMeasurement(advertisement: ScaleAdvertisement): Double? {
        for (record in advertisement.manufacturerData) {
            val mfg = record.unsigned()
            if (mfg.size < 14) continue
            val key = mfg[1]
            val payload = IntArray(6) { mfg[8 + it] xor key }
            if (payload[4] != 0xA6) continue
            if ((payload[0] + payload[1] + payload[2] + payload[3] + payload[4]) and 0x1F != payload[5] and 0x1F) continue
            return ((payload[0] shl 8) or payload[1]).toDouble()
        }
        return null
    }

    /** True when the six bytes after the company identifier are [address] back to front. */
    private fun echoesAddress(mfg: IntArray, address: String?): Boolean {
        val mac = address?.split(":")?.mapNotNull { it.toIntOrNull(16) } ?: return false
        if (mac.size != 6 || mfg.size < 8) return false
        return (0 until 6).all { mfg[2 + it] == mac[5 - it] }
    }

    /** Scale Up ("da"): flag D0 while measuring, E0 once stable, weight big-endian in 0.01 kg. */
    private fun scaleUp(mfg: IntArray, name: String): Reading? {
        // The flag byte doubles as the low byte of a company identifier, so other devices
        // can start the same way; the scale's own name settles it.
        if (name.lowercase() != "da" || mfg.size != 11 || (mfg[0] != 0xD0 && mfg[0] != 0xE0)) return null
        return Reading(ScaleFamily.SCALE_UP, be16(mfg, 1) / 100.0, mfg[0] == 0xE0)
    }

    // -- Notifications (scales that are connected to) ----------------------------------

    /** Characteristics worth subscribing to, by service. Short UUIDs, uppercased. */
    val notifyCharacteristics: Map<String, List<String>> = mapOf(
        "181D" to listOf("2A9D"),
        "181B" to listOf("2A9C"),
        "FFB0" to listOf("FFB2", "FFB3"),
        "FFE0" to listOf("FFE1"),
        "FFF0" to listOf("FFF1"),
    )

    /** The family a connectable scale belongs to, judged by the services it advertises. */
    fun connectedFamily(serviceUuids: List<String>, localName: String?): ScaleFamily? {
        if (KitchenScaleDecoder.isKitchenScale(localName)) return null
        if ("181D" in serviceUuids || "181B" in serviceUuids) return ScaleFamily.BLUETOOTH_STANDARD
        if ("FFB0" in serviceUuids) return ScaleFamily.ICOMON_CONNECTED
        val name = localName.orEmpty().lowercase()
        val qnNames = listOf("qn-scale", "renpho-scale", "seb-scale", "fit plus")
        val hasQnService = "FFE0" in serviceUuids || "FFF0" in serviceUuids
        if (hasQnService && (qnNames.any { it in name } || "AE00" in serviceUuids)) return ScaleFamily.QN_CONNECTED
        return null
    }

    /**
     * Reads the notifications of one connection. It keeps the little state some formats
     * spread over several frames, so use a fresh one per connection.
     */
    class Notifications {
        /** Renpho / QN boards announce in an opcode 12 frame whether their weights are in
         *  0.01 kg (the default) or 0.1 kg; the weight frames do not say. */
        private var qnDivisor = 100.0

        /**
         * The weight in one notification from [characteristic] (short UUID, uppercased).
         * [zone] is the one a scale's time stamp is read in: the scale's clock has none of
         * its own.
         */
        fun decode(data: ByteArray, characteristic: String, zone: ZoneId = ZoneId.systemDefault()): ScaleFrame? {
            val d = data.unsigned()
            return when (characteristic) {
                "2A9D" -> standardWeight(d, zone)
                "2A9C" -> standardBodyComposition(d, zone)
                "FFB2", "FFB3" -> icomonConnected(d)
                "FFE1", "FFF1" -> {
                    if (d.size > 10 && d[0] == 0x12) qnDivisor = if (d[10] == 0x01) 100.0 else 10.0
                    qnConnected(d, qnDivisor)
                }
                else -> null
            }
        }
    }

    /** What the Bluetooth standard sends in place of a weight when a weigh-in failed.
     *  In pounds it would read as a plausible 297 kg. */
    private const val MEASUREMENT_UNSUCCESSFUL = 0xFFFF

    /** Bluetooth Weight Measurement: flags, then the weight in 0.005 kg or 0.01 lb, then
     *  the scale's time stamp when flag bit 1 says there is one. The scale indicates it
     *  once the measurement is finished. */
    private fun standardWeight(d: IntArray, zone: ZoneId): ScaleFrame? {
        if (d.size < 3 || le16(d, 1) == MEASUREMENT_UNSUCCESSFUL) return null
        val raw = le16(d, 1).toDouble()
        val kg = if (d[0] and 0x01 != 0) raw * 0.01 / POUNDS_PER_KILOGRAM else raw * 0.005
        val stampedAt = if (d[0] and 0x02 != 0) dateTime(d, 3, zone) else null
        return frame(ScaleFamily.BLUETOOTH_STANDARD, kg, true, stampedAt)
    }

    /** A Bluetooth Date Time: year (little-endian), month, day, hours, minutes, seconds,
     *  on the scale's own clock. Null when the scale says it does not know the date
     *  (zeros), or sends one that cannot be a date. */
    private fun dateTime(d: IntArray, at: Int, zone: ZoneId): Instant? {
        if (d.size < at + 7) return null
        val year = le16(d, at)
        if (year !in 1582..9999) return null
        return try {
            LocalDateTime.of(year, d[at + 2], d[at + 3], d[at + 4], d[at + 5], d[at + 6]).atZone(zone).toInstant()
        } catch (_: DateTimeException) {
            null
        }
    }

    /** Bluetooth Body Composition Measurement: the weight is optional and sits after the
     *  fields whose flag bits come before it. */
    private fun standardBodyComposition(d: IntArray, zone: ZoneId): ScaleFrame? {
        if (d.size < 4) return null
        val flags = le16(d, 0)
        if (flags and (1 shl 10) == 0) return null             // no weight in this packet
        var offset = 4                                          // flags + body fat percentage
        val stampedAt = if (flags and (1 shl 1) != 0) dateTime(d, offset, zone) else null
        if (flags and (1 shl 1) != 0) offset += 7              // time stamp
        if (flags and (1 shl 2) != 0) offset += 1              // user id
        for (bit in 3..9) if (flags and (1 shl bit) != 0) offset += 2   // basal metabolism … impedance
        if (d.size < offset + 2 || le16(d, offset) == MEASUREMENT_UNSUCCESSFUL) return null
        val raw = le16(d, offset).toDouble()
        val kg = if (flags and 0x01 != 0) raw * 0.01 / POUNDS_PER_KILOGRAM else raw * 0.005
        return frame(ScaleFamily.BLUETOOTH_STANDARD, kg, true, stampedAt)
    }

    /** Fitdays / iComon scales on service FFB0, which speak one of three framings. */
    private fun icomonConnected(d: IntArray): ScaleFrame? {
        // 20 bytes "AC 27 …": type at 18, five-bit checksum at 19.
        if (d.size == 20 && d[0] == 0xAC && d[1] == 0x27) {
            if (sum(d, 2, 19) and 0x1F != d[19] and 0x1F) return null
            return when (d[18]) {
                0xD5 -> frame(ScaleFamily.ICOMON_CONNECTED, (be24(d, 3) and 0x3FFFF) / 1000.0, d[2] and 0x80 != 0)
                0xD6 -> frame(ScaleFamily.ICOMON_CONNECTED, (be24(d, 8) and 0x3FFFF) / 1000.0, true)
                else -> null
            }
        }
        // 20 bytes "AC 02|03 FF …": a finished measurement, weight at 12 in 0.1 kg.
        if (d.size == 20 && d[0] == 0xAC && (d[1] == 0x02 || d[1] == 0x03) && d[2] == 0xFF) {
            return frame(ScaleFamily.ICOMON_CONNECTED, be16(d, 12) / 10.0, true)
        }
        // 8 bytes "AC 02 …": type at 6 (CE live, CA final), weight at 2 in 0.01 kg.
        if (d.size == 8 && d[0] == 0xAC && d[1] == 0x02) {
            if (sum(d, 2, 7) and 0xFF != d[7]) return null
            if (d[4] != 0 || d[5] != 0 || (d[6] != 0xCE && d[6] != 0xCA)) return null
            return frame(ScaleFamily.ICOMON_CONNECTED, be16(d, 2) / 100.0, d[6] == 0xCA)
        }
        // "[sequence][length][00][type] …": A2 is the live stream, A3 the final result.
        if (d.size < 9 || d[2] != 0x00) return null
        if (d.size == 20 && sum(d, 3, 19) and 0x1F != d[19] and 0x1F) return null
        return when (d[3]) {
            0xA2 -> if (d[4] !in setOf(0x01, 0x02, 0x04)) null
                else frame(ScaleFamily.ICOMON_CONNECTED, (be24(d, 6) and 0x07FFFF) / 1000.0, d[4] == 0x04)
            0xA3 -> frame(ScaleFamily.ICOMON_CONNECTED, (be24(d, 5) and 0x07FFFF) / 1000.0, true)
            else -> null
        }
    }

    /** Renpho / QN scales on FFE0 or FFF0: opcode 10 carries the weight. Boards that count
     *  in 0.01 kg put the weight at 3 and a stable flag at 5. Boards that count in 0.1 kg
     *  put a state at 4 (2 = final) and the weight at 5. */
    private fun qnConnected(d: IntArray, divisor: Double): ScaleFrame? {
        if (d.size < 10 || d[0] != 0x10 || KitchenScaleDecoder.isArboleafFrame(d)) return null
        val raw: Int
        val stable: Boolean?
        if (divisor == 10.0 && d[4] <= 0x02) {
            if (d.size < 11) return null
            raw = be16(d, 5)
            // State 1 means "settling" on some boards and "done" on others, so it is left
            // to the caller's own steadiness check.
            stable = when (d[4]) {
                0x02 -> true
                0x01 -> null
                else -> false
            }
        } else {
            raw = be16(d, 3)
            stable = d[5] == 0x01
        }
        var kg = raw / divisor
        // A board that announced 0.1 kg and then counts in 0.01 kg reads ten times too
        // heavy, and no scale of this kind weighs 250 kg, so that reading is put right.
        // A board that counts in 0.01 kg is taken at its word.
        if (divisor == 10.0 && kg >= 250) kg /= 10
        return frame(ScaleFamily.QN_CONNECTED, kg, stable)
    }

    // -- Helpers -----------------------------------------------------------------------

    private fun frame(family: ScaleFamily, kg: Double, stable: Boolean?, stampedAt: Instant? = null): ScaleFrame? {
        if (!kg.isFinite() || kg !in plausibleKg) return null
        return ScaleFrame(family, Math.round(kg * 1000) / 1000.0, stable, stampedAt)
    }

    private fun ByteArray.unsigned(): IntArray = IntArray(size) { this[it].toInt() and 0xFF }
    private fun le16(d: IntArray, at: Int): Int = d[at] or (d[at + 1] shl 8)
    private fun be16(d: IntArray, at: Int): Int = (d[at] shl 8) or d[at + 1]
    private fun be24(d: IntArray, at: Int): Int = (d[at] shl 16) or (d[at + 1] shl 8) or d[at + 2]

    /** XOR of d[from until to], starting from [seed]. */
    private fun xor(d: IntArray, from: Int, to: Int, seed: Int = 0): Int {
        var value = seed
        for (index in from until to) value = value xor d[index]
        return value
    }

    /** Sum of d[from until to]. */
    private fun sum(d: IntArray, from: Int, to: Int): Int {
        var value = 0
        for (index in from until to) value += d[index]
        return value
    }
}
