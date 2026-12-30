package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** One weight a kitchen scale sent, in grams whatever unit its display is set to. */
data class KitchenScaleReading(
    val grams: Double,
    /** What the scale says about it: steady, still moving, or null when the format doesn't say. */
    val isStable: Boolean?,
)

/** The kitchen scales Fud AI can read. Each case is one brand's format. */
enum class KitchenScaleModel(
    val storageName: String,
    /** The scales as they are sold. iOS shows the same list. */
    val soldAs: String,
) {
    RENPHO("renpho", "Renpho ES-SNG01"),
    ETEKCITY("etekcity", "Etekcity ESN00, ENS-C551S, Luminary"),
    ARBOLEAF("arboleaf", "Arboleaf QN-KS"),
    LEFU("lefu", "Futula Kitchen Scale 3 (LEFU CK811)"),
    FUTULA("futula", "Futula Kitchen Scale 5"),
    ACCUWEIGHT("accuweight", "AccuWeight CK780BLE"),
    BOOKOO("bookoo", "Bookoo Themis"),
    FELICITA("felicita", "Felicita Arc");

    companion object {
        fun fromStorage(name: String): KitchenScaleModel? = entries.firstOrNull { it.storageName == name }
    }
}

/**
 * Decoders for the weight a kitchen scale sends once it is connected to. They only read; nothing
 * is written to a scale. `shared/kitchen-scale-readings/README.md` has the byte layouts and
 * where they come from.
 *
 * Kitchen and bathroom scales are kept apart by name: only a name listed here is a kitchen scale,
 * and [ScaleDecoder] ignores those.
 */
object KitchenScaleDecoder {
    /** More than any of these scales can weigh, on either side of zero. */
    private const val PLAUSIBLE_GRAMS = 15_000.0

    private const val GRAMS_PER_OUNCE = 28.349523125

    /** Etekcity's fluid ounces are imperial ones, and its milk is 3% heavier than water. */
    private const val GRAMS_PER_FLUID_OUNCE = 28.4130625
    private const val MILK_DENSITY = 1.03

    /** Characteristics worth subscribing to, by service. Short UUIDs, uppercased. */
    val notifyCharacteristics: Map<String, List<String>> = mapOf(
        "1A10" to listOf("1A12"),
        "1910" to listOf("2C12"),
        "FFF0" to listOf("FFF1", "FFF4"),
        "FFE0" to listOf("FFE1"),
        "0FFE" to listOf("FF11"),
    )

    private val names = listOf(
        "ES-SNG01" to KitchenScaleModel.RENPHO,
        "ETEKCITY NUTRITION SCALE" to KitchenScaleModel.ETEKCITY,
        "QN-KS" to KitchenScaleModel.ARBOLEAF,
        "LFSMART SCALE" to KitchenScaleModel.LEFU,
        "LEFU-CK811" to KitchenScaleModel.LEFU,
        "KITCHEN SCALE3" to KitchenScaleModel.FUTULA,
        "CK780BLE" to KitchenScaleModel.ACCUWEIGHT,
        "BOOKOO_SC" to KitchenScaleModel.BOOKOO,
        "FELICITA" to KitchenScaleModel.FELICITA,
    )
    private val unreadableNames =
        listOf("DECENT SCALE", "HALF DECENT", "ACAIA", "TIMEMORE", "SKALE", "HIROIA", "CFS-9002", "LSJ-001", "SMARTCHEF", "VARIA")

    /** The scale that goes by this Bluetooth name, or null when it isn't one Fud AI can read. */
    fun modelNamed(name: String?): KitchenScaleModel? {
        val normalized = normalized(name)
        return names.firstOrNull { normalized.startsWith(it.first) }?.second
    }

    /** True for a coffee scale Fud AI knows by name but can't read, so a search can say so. */
    fun isKnownButUnreadable(name: String?): Boolean {
        val normalized = normalized(name)
        return unreadableNames.any(normalized::startsWith)
    }

    /** True for anything that weighs food or coffee, never a person. */
    fun isKitchenScale(name: String?): Boolean = modelNamed(name) != null || isKnownButUnreadable(name)

    private fun normalized(name: String?) = name.orEmpty().trim().uppercase(Locale.ROOT)

    /** The weight in one notification, or null when it carries none. */
    fun decode(data: ByteArray, model: KitchenScaleModel): KitchenScaleReading? {
        val d = IntArray(data.size) { data[it].toInt() and 0xFF }
        val reading = when (model) {
            KitchenScaleModel.RENPHO -> renpho(d)
            KitchenScaleModel.ETEKCITY -> etekcityEsn00(d) ?: etekcityC551s(d) ?: etekcityLuminary(d)
            KitchenScaleModel.ARBOLEAF -> arboleaf(d)
            KitchenScaleModel.LEFU -> lefu(d)
            KitchenScaleModel.FUTULA -> futula(d)
            KitchenScaleModel.ACCUWEIGHT -> accuweight(d)
            KitchenScaleModel.BOOKOO -> bookoo(d)
            KitchenScaleModel.FELICITA -> felicita(d)
        } ?: return null
        if (abs(reading.grams) > PLAUSIBLE_GRAMS) return null
        return reading.copy(grams = tenths(reading.grams))
    }

    /** Rounded to a tenth of a gram, halves away from zero as on iOS. */
    internal fun tenths(grams: Double): Double {
        val rounded = floor(abs(grams) * 10 + 0.5) / 10
        return if (grams < 0 && rounded > 0) -rounded else rounded
    }

    /** `55 AA`, command (10 steady, 14 moving), length, whole grams as a signed 32-bit number, sum. */
    private fun renpho(d: IntArray): KitchenScaleReading? {
        if (d.size != 10 || !d.startsWith(0x55, 0xAA) || (d[2] != 0x10 && d[2] != 0x14)) return null
        if (d[3] != 0 || d[4] != 4 || d.sum(0, 9) != d[9]) return null
        val grams = (d[5] shl 24) or (d[6] shl 16) or (d[7] shl 8) or d[8]
        return KitchenScaleReading(grams.toDouble(), d[2] == 0x10)
    }

    /** `FE EF C0 A2 D0 05`, sign, weight, unit, steady, and a sum that starts at `D0`. */
    private fun etekcityEsn00(d: IntArray): KitchenScaleReading? {
        if (d.size != 12 || !d.startsWith(0xFE, 0xEF, 0xC0, 0xA2, 0xD0, 0x05) || d.sum(4, 11) != d[11]) return null
        val raw = be16(d, 7).toDouble()
        val grams = when (d[9]) {
            0, 2 -> raw / 10
            1, 6 -> raw / 100 * GRAMS_PER_OUNCE
            3 -> raw / 100 * GRAMS_PER_FLUID_OUNCE
            4 -> raw / 10 * MILK_DENSITY
            5 -> raw / 100 * GRAMS_PER_FLUID_OUNCE * MILK_DENSITY
            else -> return null
        }
        return KitchenScaleReading(if (d[6] == 1) -grams else grams, d[10] == 1)
    }

    /** 16 bytes `A5 02 …`, which all add up to FF. */
    private fun etekcityC551s(d: IntArray): KitchenScaleReading? {
        if (d.size != 16 || !d.startsWith(0xA5, 0x02) || d[6] != 0x01 || d[7] != 0x83 || d[8] != 0xA1 || d[9] != 0) return null
        if (d.sum(0, 16) != 0xFF) return null
        return etekcity(raw = le16(d, 11), sign = d[10], unit = d[13], medium = d[14], stable = d[15])
    }

    /** 17 bytes `A5 22 …`, which all add up to FF. */
    private fun etekcityLuminary(d: IntArray): KitchenScaleReading? {
        if (d.size != 17 || !d.startsWith(0xA5, 0x22) || d[6] != 0x01 || d[7] != 0x87 || d[8] != 0xA1 || d[9] != 0) return null
        if (d[13] != 0 || d.sum(0, 17) != 0xFF) return null
        return etekcity(raw = le16(d, 11), sign = d[10], unit = d[14], medium = d[15], stable = d[16])
    }

    private fun etekcity(raw: Int, sign: Int, unit: Int, medium: Int, stable: Int): KitchenScaleReading? {
        var grams = when (unit) {
            0, 1 -> raw / 100.0 * GRAMS_PER_OUNCE
            2, 3 -> raw / 10.0
            4 -> raw / 100.0 * GRAMS_PER_FLUID_OUNCE
            else -> return null
        }
        if (unit >= 3 && medium == 2) grams *= MILK_DENSITY
        return KitchenScaleReading(if (sign == 1) -grams else grams, stable == 1)
    }

    /** 18 bytes `10 12 …`: steady at 8, tenths of a gram at 9, sum. */
    private fun arboleaf(d: IntArray): KitchenScaleReading? {
        if (!isArboleafFrame(d)) return null
        val raw = be16(d, 9)
        // How it writes a weight below zero isn't known, and it can't weigh more than 5 kg.
        if (raw > 55_000) return null
        return KitchenScaleReading(raw / 10.0, d[8] and 0x08 != 0)
    }

    /** Also asked by the bathroom decoder: Renpho bathroom scales start their frames with `10` too. */
    internal fun isArboleafFrame(d: IntArray): Boolean =
        d.size == 18 && d[0] == 0x10 && d[1] == 0x12 && d.sum(0, 17) == d[17]

    /** Tenths of a gram at 3 (low byte first), and a sign at 5. */
    private fun lefu(d: IntArray): KitchenScaleReading? {
        if (d.size !in 9..20) return null
        val grams = le16(d, 3) / 10.0
        return KitchenScaleReading(if (d[5] in 1..127) -grams else grams, null)
    }

    /** 11 bytes `CA 00 …`: whole grams at 3 (low byte first), moving at 9, XOR. */
    private fun futula(d: IntArray): KitchenScaleReading? {
        // Byte 2 is set on some moving frames. What it means isn't known, so those are left out.
        if (d.size != 11 || d[0] != 0xCA || d[2] != 0 || d.xor(10) != d[10]) return null
        return KitchenScaleReading(le16(d, 3).toDouble(), d[9] == 0)
    }

    /** 16 bytes `CA 00 00 01`, whole grams, zeros. Sent only once the display is at rest. */
    private fun accuweight(d: IntArray): KitchenScaleReading? {
        if (d.size != 16 || !d.startsWith(0xCA, 0x00, 0x00, 0x01) || (6 until 16).any { d[it] != 0 }) return null
        return KitchenScaleReading(be16(d, 4).toDouble(), true)
    }

    /** 20 bytes `03 0B …`: "-" at 6 below zero, hundredths of a gram at 7, XOR. */
    private fun bookoo(d: IntArray): KitchenScaleReading? {
        if (d.size != 20 || !d.startsWith(0x03, 0x0B) || d.xor(19) != d[19]) return null
        val grams = ((d[7] shl 16) or be16(d, 8)) / 100.0
        return KitchenScaleReading(if (d[6] == 0x2D) -grams else grams, null)
    }

    /** `01 02`, then text: a sign, hundredths of a gram in six digits, " g". */
    private fun felicita(d: IntArray): KitchenScaleReading? {
        if (d.size < 11 || !d.startsWith(0x01, 0x02) || (d[2] != 0x2B && d[2] != 0x2D)) return null
        if ((3..8).any { d[it] !in 0x30..0x39 } || d[9] != 0x20 || d[10] != 0x67) return null
        val grams = (3..8).fold(0) { value, at -> value * 10 + d[at] - 0x30 } / 100.0
        return KitchenScaleReading(if (d[2] == 0x2D) -grams else grams, null)
    }

    private fun IntArray.startsWith(vararg start: Int) = size >= start.size && start.indices.all { this[it] == start[it] }
    private fun IntArray.sum(from: Int, until: Int) = (from until until).sumOf { this[it] } and 0xFF
    private fun IntArray.xor(until: Int) = (0 until until).fold(0) { value, at -> value xor this[at] }
    private fun le16(d: IntArray, at: Int) = d[at] or (d[at + 1] shl 8)
    private fun be16(d: IntArray, at: Int) = (d[at] shl 8) or d[at + 1]
}

/** What is on the scale right now: the last weight, less what Tare took off in the app. */
data class KitchenScaleWeight(
    val scaleGrams: Double? = null,
    private val tareGrams: Double = 0.0,
    private val saysStable: Boolean = false,
    /** The weight the current stretch of stillness began with, and when. */
    private val stillGrams: Double? = null,
    private val stillSinceMillis: Long = 0,
) {
    /** Null until the scale has sent a weight. Below zero when something was taken off after Tare. */
    val grams: Double? get() = scaleGrams?.let { KitchenScaleDecoder.tenths(it - tareGrams) }

    fun taking(reading: KitchenScaleReading, nowMillis: Long): KitchenScaleWeight {
        val isStill = stillGrams != null && abs(stillGrams - reading.grams) <= STEADY_GRAMS + 0.001
        return copy(
            scaleGrams = reading.grams,
            saysStable = reading.isStable == true,
            stillGrams = if (isStill) stillGrams else reading.grams,
            stillSinceMillis = if (isStill) stillSinceMillis else nowMillis,
        )
    }

    /** Counts from here. The scale's own display is left alone. */
    fun tared(): KitchenScaleWeight = copy(tareGrams = scaleGrams ?: 0.0)

    fun isSettled(nowMillis: Long): Boolean =
        stillGrams != null && (saysStable || nowMillis - stillSinceMillis >= STEADY_MILLIS)

    companion object {
        /** A weight that has kept within [STEADY_GRAMS] for this long is steady, whatever the scale says. */
        const val STEADY_MILLIS = 1_500L
        private const val STEADY_GRAMS = 0.5
    }
}

/** What a kitchen scale's weight becomes in the food's amount. */
object KitchenScaleAmount {
    /** Weights and volumes the amount can stay in. A slice or a serving becomes grams. */
    private val measures = setOf("ml", "l", "oz", "fl oz", "lb", "kg")

    fun unitFor(selected: ServingUnitOption): ServingUnitOption =
        if (selected.normalizedUnit in measures && selected.isValid) selected else ServingUnitOption.grams

    /** Only a steady weight above zero can be used. */
    fun usable(grams: Double?, isSettled: Boolean): Double? = grams?.takeIf { isSettled && it > 0 }
}
