package com.apoorvdarshan.calorietracker.services.scale

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** The scale chosen on this phone. */
data class PairedScale(
    /** The scale's Bluetooth address, which is how the scanner tells it from its neighbours. */
    val id: String,
    val name: String,
    val family: ScaleFamily,
    /**
     * True once this scale's time stamps have agreed with the phone's clock, which is what
     * lets a weigh-in it stored earlier be told from the one being taken now (see
     * [ScaleClock]). Null for a scale that sends no time stamp, or whose clock has never agreed.
     */
    val clockAgrees: Boolean? = null,
) {
    /** How the chosen scale is saved. */
    fun encode(): String = json.encodeToString(Saved.serializer(), Saved(id, name, family.storageName, clockAgrees))

    @Serializable
    private data class Saved(val id: String, val name: String = "", val family: String, val clockAgrees: Boolean? = null)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val address = Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")

        /**
         * The scale [encode] saved. Null for anything this build cannot use: nothing saved,
         * text that is not a scale, a format a newer build added, or an address Android
         * would refuse.
         */
        fun decode(encoded: String?): PairedScale? {
            val saved = try {
                json.decodeFromString(Saved.serializer(), encoded ?: return null)
            } catch (_: Exception) {
                return null
            }
            val family = ScaleFamily.fromStorage(saved.family) ?: return null
            if (!address.matches(saved.id)) return null
            return PairedScale(saved.id, saved.name, family, saved.clockAgrees)
        }
    }
}

/** A scale heard during a search. */
data class ScaleCandidate(
    val id: String,
    val name: String,
    val family: ScaleFamily,
    /** The weight it is broadcasting right now; null for a scale with nobody on it, or one
     *  that has to be connected to before it reports a weight. */
    val weightKg: Double?,
    val signal: Int,
)

/** Hex, lowercase, no separators: how the copied details show a scale's bytes. */
fun ByteArray.hex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

/**
 * Reads the raw bytes of an advertisement (and the scan response Android appends to it)
 * into the parts the decoders use. The bytes are read here, not taken from Android's own
 * `ScanRecord` fields, because those keep one manufacturer record per company identifier
 * and drop the identifier, and both are part of what some scales send.
 */
object ScaleAdvertisementParser {
    private const val BLUETOOTH_BASE = "-0000-1000-8000-00805F9B34FB"

    /**
     * @param address the scale's own address ("A0:85:5D:2B:25:33").
     * @param fallbackName the name Android remembers for the device, used when the
     *   advertisement carries none.
     */
    fun parse(bytes: ByteArray?, address: String?, fallbackName: String?): ScaleAdvertisement {
        val data = bytes ?: ByteArray(0)
        var name: String? = null
        val manufacturerData = mutableListOf<ByteArray>()
        val serviceData = LinkedHashMap<String, ByteArray>()
        val serviceUuids = mutableListOf<String>()
        var at = 0
        while (at < data.size) {
            // Each field: its length (type included), its type, its bytes. A zero length ends them.
            val length = data[at].toInt() and 0xFF
            if (length == 0) break
            val end = at + 1 + length
            if (end > data.size) break
            val type = data[at + 1].toInt() and 0xFF
            val body = data.copyOfRange(at + 2, end)
            when (type) {
                // The shortened name only stands in until the complete one turns up.
                0x08 -> if (name == null) name = body.toString(Charsets.UTF_8)
                0x09 -> name = body.toString(Charsets.UTF_8)
                0xFF -> if (body.size >= 2) manufacturerData += body
                0x16 -> if (body.size >= 2) serviceData[uuid(body, 0, 2)] = body.copyOfRange(2, body.size)
                0x20 -> if (body.size >= 4) serviceData[uuid(body, 0, 4)] = body.copyOfRange(4, body.size)
                0x21 -> if (body.size >= 16) serviceData[uuid(body, 0, 16)] = body.copyOfRange(16, body.size)
                0x02, 0x03 -> for (index in 0..body.size - 2 step 2) serviceUuids += uuid(body, index, 2)
                0x04, 0x05 -> for (index in 0..body.size - 4 step 4) serviceUuids += uuid(body, index, 4)
                0x06, 0x07 -> for (index in 0..body.size - 16 step 16) serviceUuids += uuid(body, index, 16)
            }
            at = end
        }
        return ScaleAdvertisement(
            localName = name?.takeIf { it.isNotEmpty() } ?: fallbackName,
            manufacturerData = manufacturerData,
            serviceData = serviceData,
            serviceUuids = serviceUuids.distinct(),
            address = address,
        )
    }

    /** A UUID of [size] bytes as an advertisement carries it: low byte first. */
    private fun uuid(data: ByteArray, at: Int, size: Int): String {
        val hex = (size - 1 downTo 0).joinToString("") { "%02X".format(data[at + it].toInt() and 0xFF) }
        return when (size) {
            2 -> hex
            4 -> shortUuid("$hex$BLUETOOTH_BASE")
            else -> shortUuid("${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}")
        }
    }

    /** "FFB0" for a short Bluetooth UUID however it is spelled; the uppercased full text for any other. */
    fun shortUuid(uuid: UUID): String = shortUuid(uuid.toString())

    fun shortUuid(uuid: String): String {
        val text = uuid.uppercase()
        return if (text.length == 36 && text.startsWith("0000") && text.endsWith(BLUETOOTH_BASE)) text.substring(4, 8) else text
    }

    /** What a characteristic can do, as letters: r(ead), w(rite), n(otify), i(ndicate). */
    fun propertyLetters(properties: Int): String = buildString {
        if (properties and 0x02 != 0) append('r')
        if (properties and (0x04 or 0x08) != 0) append('w')
        if (properties and 0x10 != 0) append('n')
        if (properties and 0x20 != 0) append('i')
    }
}

/** One advertisement as a line of the copied details: its bytes, and what was read from them. */
fun scaleTraceLine(advertisement: ScaleAdvertisement, frame: ScaleFrame?): String {
    val parts = mutableListOf("adv")
    advertisement.manufacturerData.forEach { parts += it.hex() }
    advertisement.serviceData.toSortedMap().forEach { (uuid, value) -> parts += "$uuid=${value.hex()}" }
    parts += if (frame == null) {
        "-"
    } else {
        val state = when (frame.isStable) {
            true -> "locked"
            false -> "settling"
            null -> "unflagged"
        }
        "${frame.weightKg}kg $state"
    }
    return parts.joinToString(" ")
}

/**
 * A short running record of one connection, or of one weigh-in from a broadcast scale: the
 * services found and the frames received. A frame that repeats is counted instead of
 * listed again. A long record keeps its start (what the scale offers and says first) and
 * its latest frames (where the settled weight is), and drops the middle.
 */
class ScaleNotes {
    private val start = mutableListOf<String>()
    private val latest = ArrayDeque<String>()
    private var dropped = 0
    private var lastLine = ""
    private var repeats = 1

    val lines: List<String>
        get() = if (dropped > 0) start + "($dropped more)" + latest else start + latest

    fun add(line: String) {
        if (line == lastLine && start.isNotEmpty()) {
            repeats += 1
            val counted = "$line x$repeats"
            if (latest.isEmpty()) start[start.lastIndex] = counted else latest[latest.lastIndex] = counted
            return
        }
        lastLine = line
        repeats = 1
        if (start.size < START_LIMIT) {
            start += line
        } else {
            latest.addLast(line)
            if (latest.size > LATEST_LIMIT) {
                latest.removeFirst()
                dropped += 1
            }
        }
    }

    companion object {
        const val START_LIMIT = 60
        const val LATEST_LIMIT = 30
    }
}

/**
 * What a search has heard: every device once, the ones that are scales as candidates, and
 * the text a user can copy when their scale is not recognised.
 */
class ScaleSearch {
    /** What one device sent, kept for the candidate list and for the copied details. */
    class HeardDevice(var signal: Int, var connectable: Boolean) {
        var name = ""
        var services: List<String> = emptyList()
        var manufacturerData = ""
        var serviceData = ""
        var count = 0
        var decoded = 0

        /** Advertisements with the shape of a known scale format and nobody on the scale. */
        var recognised = 0

        /** The last advertisement a weight was read from, and that weight. */
        var lastRead = ""
    }

    private val heard = LinkedHashMap<String, HeardDevice>()

    var candidates: List<ScaleCandidate> = emptyList()
        private set

    fun clear() {
        heard.clear()
        candidates = emptyList()
    }

    /** Takes one advertisement into account. True when the candidate list changed. */
    fun note(
        id: String,
        advertisement: ScaleAdvertisement,
        frame: ScaleFrame?,
        idleFamily: ScaleFamily?,
        connectedFamily: ScaleFamily?,
        connectable: Boolean,
        signal: Int,
    ): Boolean {
        // Bound what a long search in a busy place can hold on to.
        val device = heard[id] ?: if (heard.size < MAX_DEVICES) HeardDevice(signal, connectable).also { heard[id] = it } else return false
        advertisement.localName?.takeIf { it.isNotEmpty() }?.let { device.name = it }
        if (advertisement.serviceUuids.isNotEmpty()) device.services = advertisement.serviceUuids
        if (advertisement.manufacturerData.isNotEmpty()) device.manufacturerData = advertisement.manufacturerData.joinToString("+") { it.hex() }
        if (advertisement.serviceData.isNotEmpty()) {
            device.serviceData = advertisement.serviceData.toSortedMap().entries.joinToString(" ") { "${it.key}=${it.value.hex()}" }
        }
        device.signal = signal
        device.connectable = device.connectable || connectable
        device.count += 1
        if (frame != null) {
            device.decoded += 1
            device.lastRead = scaleTraceLine(advertisement, frame)
        }
        if (idleFamily != null) device.recognised += 1

        // A broadcast has to be read twice before it is offered: one frame from some other
        // device can look like a scale by chance, two in a row do not. A scale with nobody
        // on it has only its shape to go by, so it takes one more.
        val family = when {
            frame != null && device.decoded >= 2 -> frame.family
            connectedFamily != null -> connectedFamily
            idleFamily != null && device.recognised + device.decoded >= IDLE_SIGHTINGS_BEFORE_OFFERING -> idleFamily
            else -> return false
        }
        val existing = candidates.firstOrNull { it.id == id }
        // Keep the last weight on screen between frames that carry none.
        val candidate = ScaleCandidate(id, device.name, family, frame?.weightKg ?: existing?.weightKg, signal)
        if (candidate == existing) return false
        candidates = if (existing == null) candidates + candidate else candidates.map { if (it.id == id) candidate else it }
        return true
    }

    /**
     * What was heard, as text a user can send when their scale is not recognised. Apple's
     * own devices are left out; [chosen] is appended as it is.
     */
    fun details(header: String, chosen: List<String> = emptyList()): String {
        val devices = heard.values
            .filter { !it.manufacturerData.startsWith("4c00") }
            .sortedByDescending { it.signal }
            .take(40)
        val lines = mutableListOf("Bluetooth scale details", header, "Devices heard: ${devices.size}")
        devices.forEachIndexed { index, device ->
            lines += "${index + 1}. name=${device.name.ifEmpty { "-" }} signal=${device.signal} heard=${device.count} " +
                "read=${device.decoded} connectable=${device.connectable} services=${device.services.joinToString(",")}" +
                " maker=${device.manufacturerData} serviceData=${device.serviceData}" +
                " idle=${device.recognised}" + (if (device.lastRead.isEmpty()) "" else " lastRead=[${device.lastRead}]")
        }
        return (lines + chosen).joinToString("\n")
    }

    companion object {
        const val MAX_DEVICES = 80

        /** How many advertisements of a scale with nobody on it are heard before it is offered. */
        const val IDLE_SIGHTINGS_BEFORE_OFFERING = 3

        /** The chosen scale, then what its last connection or weigh-in sent. A record made
         *  with any other scale is not about it, and is left out. */
        fun chosenLines(scale: PairedScale?, notes: ScaleNotes, notesScale: String?): List<String> {
            scale ?: return emptyList()
            val clock = when (scale.clockAgrees) {
                true -> "agrees"
                false -> "differs"
                null -> "-"
            }
            val title = "Chosen scale: name=${scale.name.ifEmpty { "-" }} format=${scale.family.storageName} clock=$clock"
            return listOf(title) + (if (notesScale == scale.id) notes.lines else emptyList())
        }
    }
}
