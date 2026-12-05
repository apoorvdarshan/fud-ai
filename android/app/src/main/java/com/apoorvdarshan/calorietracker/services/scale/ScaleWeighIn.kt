package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Turns the frames a scale sends while someone stands on it into at most one finished
 * reading per weigh-in. Kept in step with the iOS app's `ScaleWeighInDetector`.
 */
class ScaleWeighInDetector {
    data class Reading(val weightKg: Double, val family: ScaleFamily)

    private var steadyValue: Double? = null
    private var steadySince: Instant? = null
    private var steadyCount = 0
    private var lastReportedKg: Double? = null
    private var lastReportedAt: Instant? = null
    private var lastFrameAt: Instant? = null
    private var lastReadingWithdrawn = false

    /**
     * The reading just reported was taken back (Undo). The scale may go on repeating it,
     * and those repeats still belong to it. The next weigh-in is reported even at the same
     * weight: it starts once the scale has gone quiet, or once the weight on it has changed.
     */
    fun withdrawLastReading() {
        lastReadingWithdrawn = lastReportedKg != null
    }

    fun take(frame: ScaleFrame, now: Instant): Reading? {
        val wentQuiet = lastFrameAt?.let { seconds(it, now) >= NEW_WEIGH_IN_PAUSE_SECONDS } ?: true
        lastFrameAt = now
        if (wentQuiet) {
            // The frames counted before the pause say nothing about this weigh-in.
            steadyValue = null
        }
        val withdrawnKg = lastReportedKg
        if (lastReadingWithdrawn && withdrawnKg != null &&
            (wentQuiet || abs(withdrawnKg - frame.weightKg) > SAME_WEIGH_IN_KG)
        ) {
            lastReportedKg = null
            lastReportedAt = null
            lastReadingWithdrawn = false
        }
        val finished = when (frame.isStable) {
            true -> true
            false -> heldSteady(frame.weightKg, now, SETTLING_STEADY_SECONDS)
            null -> heldSteady(frame.weightKg, now, STEADY_SECONDS)
        }
        if (!finished) return null
        val lastKg = lastReportedKg
        val lastAt = lastReportedAt
        if (lastKg != null && lastAt != null &&
            seconds(lastAt, now) < SAME_WEIGH_IN_WINDOW_SECONDS &&
            abs(lastKg - frame.weightKg) <= SAME_WEIGH_IN_KG
        ) {
            lastReportedAt = now
            return null
        }
        lastReportedKg = frame.weightKg
        lastReportedAt = now
        lastReadingWithdrawn = false
        return Reading(frame.weightKg, frame.family)
    }

    /** Counts frames that repeat one value. True once it has repeated often enough and
     *  for at least [forSeconds]. */
    private fun heldSteady(weightKg: Double, now: Instant, forSeconds: Double): Boolean {
        val value = steadyValue
        val since = steadySince
        if (value != null && since != null && abs(value - weightKg) < 0.005) {
            steadyCount += 1
            return steadyCount >= STEADY_FRAMES && seconds(since, now) >= forSeconds
        }
        steadyValue = weightKg
        steadySince = now
        steadyCount = 1
        return false
    }

    companion object {
        /** For formats without a "locked" flag: the value has to repeat this many times,
         *  over at least this long, before it counts as finished. */
        const val STEADY_FRAMES = 6
        const val STEADY_SECONDS = 2.5

        /**
         * A scale that has a "locked" flag and goes on saying "settling" is believed for a
         * while, and no longer: a value that has not moved for this long is finished,
         * whatever the flag says. A board that never sets the flag, or sets it somewhere
         * this build does not look, still logs.
         */
        const val SETTLING_STEADY_SECONDS = 4.0

        /** A scale keeps repeating its locked value, and people step off and on again. The
         *  same value inside this window (which every repeat renews) is one weigh-in. */
        const val SAME_WEIGH_IN_WINDOW_SECONDS = 120.0
        const val SAME_WEIGH_IN_KG = 0.15

        /** A scale that goes quiet for this long and then speaks again is being stepped on
         *  again: its value has to hold steady afresh, and a reading that was taken back no
         *  longer stands in the way of the next one. */
        const val NEW_WEIGH_IN_PAUSE_SECONDS = 10.0

        private fun seconds(from: Instant, to: Instant): Double = Duration.between(from, to).toMillis() / 1000.0
    }
}

/**
 * Some scales keep the time. They stamp each weigh-in with it and, once a phone connects,
 * also hand over the weigh-ins they stored while none was listening. Only the one being
 * taken now is today's weight.
 *
 * The scale's clock cannot simply be believed: nothing sets it but the scale's own app,
 * and a battery change can reset it. So a stamp only ever proves one thing, that a
 * weigh-in is happening now, when it agrees with the phone's clock. A stamp that disagrees
 * says "stored earlier" only for a scale whose clock has agreed before.
 */
object ScaleClock {
    /** How far a scale's time stamp may sit from the phone's clock and still say that the
     *  weigh-in is the one happening now. */
    val tolerance: Duration = Duration.ofMinutes(10)

    fun saysNow(stampedAt: Instant, now: Instant): Boolean =
        Duration.between(stampedAt, now).abs() <= tolerance
}

/** What to do with a finished scale reading, given the weights already logged. */
enum class ScaleLogDecision {
    /** Log it without asking. */
    LOG,

    /** Far from the last known weight (someone else on the scale, a bag in hand): ask
     *  before logging. */
    ASK,

    /** The same weigh-in is already in the history. */
    ALREADY_LOGGED;

    companion object {
        /** A reading within this window and weight of an existing entry is that entry. */
        val duplicateWindow: Duration = Duration.ofMinutes(10)
        const val DUPLICATE_KG = 0.15

        /**
         * How far a reading may be from the last known weight and still be logged without
         * asking: 3 kg or 4%, whichever is larger, plus 0.5 kg for every week since that
         * weight was recorded, up to 15 kg.
         */
        fun allowedChange(lastKg: Double, daysSince: Double): Double =
            min(15.0, max(3.0, lastKg * 0.04) + 0.5 * max(0.0, daysSince) / 7)

        /**
         * @param entries logged weights as (date, kg), in any order.
         * @param profileKg the profile's weight, used when nothing has been logged yet.
         */
        fun decide(
            readingKg: Double,
            now: Instant,
            entries: List<Pair<Instant, Double>>,
            profileKg: Double?,
        ): ScaleLogDecision {
            if (entries.any { (date, kg) ->
                    Duration.between(date, now).abs() <= duplicateWindow && abs(kg - readingKg) <= DUPLICATE_KG
                }
            ) {
                return ALREADY_LOGGED
            }
            val latest = entries.maxByOrNull { it.first }
            if (latest != null) {
                val days = Duration.between(latest.first, now).toMillis() / 86_400_000.0
                return if (abs(latest.second - readingKg) <= allowedChange(latest.second, days)) LOG else ASK
            }
            if (profileKg != null && profileKg > 0) {
                return if (abs(profileKg - readingKg) <= allowedChange(profileKg, 0.0)) LOG else ASK
            }
            return ASK
        }
    }
}

/**
 * A weigh-in read from a Bluetooth scale usually reaches Health Connect a second time,
 * through the scale's own app: rounded its own way (to 0.1 kg, or converted from pounds)
 * and stamped with that app's idea of the time. That copy is the same weigh-in, not
 * another one.
 */
object ScaleEcho {
    const val TOLERANCE_KG = 0.15

    /**
     * How far the copy's time may sit from the weigh-in. The scale's clock can be off, a
     * clock change can pass it by, and an app may stamp the moment it synced. A reading
     * further away than this is another weigh-in. It is wider than the ten minutes a
     * reading from the scale itself gets ([ScaleLogDecision]), because that one is always
     * happening now.
     */
    val window: Duration = Duration.ofHours(3)

    fun matches(weightKg: Double, date: Instant, scaleWeightKg: Double, scaleDate: Instant): Boolean =
        abs(scaleWeightKg - weightKg) <= TOLERANCE_KG && Duration.between(scaleDate, date).abs() <= window
}

/**
 * Body fat worked out from what a scale measures. A scale does not measure fat: it
 * measures the body's electrical resistance, and its app turns that into a percentage with
 * a formula of the maker's own. That formula is not published, so this uses ones that are:
 * Sun et al., "Development of bioelectrical impedance analysis prediction equations for
 * body composition" (Am J Clin Nutr 2003) for most adults, and for people who train, who
 * carry more muscle than that allows for, Matias et al., "Fat-free Mass Bioelectrical
 * Impedance Analysis Predictive Equation for Athletes using a 4-Compartment Model"
 * (Int J Sports Med 2020). The figure is an estimate and will differ from the scale's own app.
 */
object ScaleBodyFat {
    /** A body-fat fraction anyone could have. Outside it the inputs were wrong. */
    val plausible = 0.03..0.60

    /**
     * Whether someone counts as trained, and so gets the equation built on athletes: the
     * activity level they already gave says so, with no setting of its own.
     */
    fun isTrained(level: ActivityLevel): Boolean =
        level == ActivityLevel.ACTIVE || level == ActivityLevel.VERY_ACTIVE || level == ActivityLevel.EXTRA_ACTIVE

    /** Fat-free mass in kilograms. */
    fun fatFreeMass(heightCm: Double, weightKg: Double, ohms: Double, male: Boolean, trained: Boolean = false): Double {
        val index = heightCm * heightCm / ohms
        return when {
            trained -> -2.261 + 0.327 * index + 0.525 * weightKg + (if (male) 5.462 else 0.0)
            male -> -10.68 + 0.65 * index + 0.26 * weightKg + 0.02 * ohms
            else -> -9.53 + 0.69 * index + 0.17 * weightKg + 0.02 * ohms
        }
    }

    /**
     * The body-fat fraction (0..1), or null when the inputs give one nobody has. [male]
     * null (no sex given) takes the middle of the two.
     */
    fun fraction(heightCm: Double, weightKg: Double, ohms: Double, male: Boolean?, trained: Boolean = false): Double? {
        if (heightCm <= 0 || weightKg <= 0 || ohms <= 0) return null
        val lean = if (male != null) {
            fatFreeMass(heightCm, weightKg, ohms, male, trained)
        } else {
            (fatFreeMass(heightCm, weightKg, ohms, true, trained) + fatFreeMass(heightCm, weightKg, ohms, false, trained)) / 2
        }
        val fraction = Math.round((1 - lean / weightKg) * 1000) / 1000.0
        return fraction.takeIf { it in plausible }
    }

    /**
     * The scale's own app writes its figure for the same weigh-in to Health Connect, and
     * the two never agree. Any reading this close in time to one worked out from the scale
     * is that weigh-in again.
     */
    val echoWindow: Duration = Duration.ofHours(3)

    /** How long after a weigh-in its body measurement still belongs to it. */
    val sameWeighIn: Duration = Duration.ofSeconds(120)
}
