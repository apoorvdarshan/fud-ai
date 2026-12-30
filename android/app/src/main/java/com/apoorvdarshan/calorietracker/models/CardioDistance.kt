package com.apoorvdarshan.calorietracker.models

import androidx.health.connect.client.records.ExerciseSessionRecord
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToLong

/** How a sport's rate is shown. */
enum class CardioRate { PACE, SPEED, PACE_100, PACE_500 }

enum class CardioSport(val rate: CardioRate) {
    RUN(CardioRate.PACE),
    WALK(CardioRate.PACE),
    RIDE(CardioRate.SPEED),
    SWIM(CardioRate.PACE_100),
    ROW(CardioRate.PACE_500),
    OTHER(CardioRate.SPEED)
}

enum class CardioDistanceUnit(val meters: Double, val decimals: Int) {
    KILOMETERS(1_000.0, 2),
    MILES(1_609.344, 2),
    METERS(1.0, 0),
    YARDS(0.9144, 0)
}

/** Distance, pace and speed of cardio, by the rules in shared/cardio/README.md. */
object CardioDistance {
    const val MAX_METERS = 1_000_000.0

    /** The longest time that can be typed in: a day, as in the workout text logger. */
    const val MAX_SECONDS = 86_400

    /** The exercises in shared/cardio/activities.json; a test compares the two. */
    internal val sports: Map<String, CardioSport> = mapOf(
        "Running_Outdoor" to CardioSport.RUN,
        "Running_Treadmill" to CardioSport.RUN,
        "Jogging_Treadmill" to CardioSport.RUN,
        "Trail_Running_Walking" to CardioSport.RUN,
        "Walking_Outdoor" to CardioSport.WALK,
        "Walking_Treadmill" to CardioSport.WALK,
        "Hiking" to CardioSport.WALK,
        "Bicycling" to CardioSport.RIDE,
        "Bicycling_Stationary" to CardioSport.RIDE,
        "Recumbent_Bike" to CardioSport.RIDE,
        "Swimming" to CardioSport.SWIM,
        "Rowing_Stationary" to CardioSport.ROW,
        "Elliptical_Trainer" to CardioSport.OTHER,
        "Skating" to CardioSport.OTHER
    )

    /** The sport of a library exercise, or null when it has no distance. */
    fun sport(itemId: String): CardioSport? = sports[itemId]

    /** The sport of a Health Connect session. Its one skiing type also covers downhill, so it has none. */
    fun importedSport(exerciseType: Int): CardioSport? = when (exerciseType) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> CardioSport.RUN
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> CardioSport.WALK
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> CardioSport.RIDE
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> CardioSport.SWIM
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING,
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> CardioSport.ROW
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL,
        ExerciseSessionRecord.EXERCISE_TYPE_SKATING,
        ExerciseSessionRecord.EXERCISE_TYPE_ICE_SKATING,
        ExerciseSessionRecord.EXERCISE_TYPE_WHEELCHAIR -> CardioSport.OTHER
        else -> null
    }

    /** [meters] when it can be a distance, else null. */
    fun valid(meters: Double?): Double? = meters?.takeIf { it.isFinite() && it > 0.0 && it <= MAX_METERS }

    /** Meters from an AI tool's distance_km; null when it can't be a distance of [itemId]. */
    fun fromKilometers(kilometers: Double?, itemId: String?): Double? =
        if (itemId == null || sport(itemId) == null) null else valid(kilometers?.let { it * 1_000 })

    /** What AI tools read as distance_km, with 2 decimals. */
    fun kilometers(meters: Double?): Double? = valid(meters)?.let { (it / 10).roundToLong() / 100.0 }?.takeIf { it > 0 }

    private fun validSeconds(seconds: Double?): Double? = seconds?.takeIf { it.isFinite() && it > 0.0 }

    /** What a distance of [sport] is typed and shown in; null is a workout of no known sport. */
    fun unit(sport: CardioSport?, metric: Boolean): CardioDistanceUnit = when (sport) {
        CardioSport.ROW -> CardioDistanceUnit.METERS
        CardioSport.SWIM -> if (metric) CardioDistanceUnit.METERS else CardioDistanceUnit.YARDS
        else -> if (metric) CardioDistanceUnit.KILOMETERS else CardioDistanceUnit.MILES
    }

    /** The distance a pace is counted over. */
    private fun paceMeters(rate: CardioRate, metric: Boolean): Double = when (rate) {
        CardioRate.PACE, CardioRate.SPEED -> if (metric) 1_000.0 else 1_609.344
        CardioRate.PACE_100 -> if (metric) 100.0 else 91.44
        CardioRate.PACE_500 -> 500.0
    }

    /** Seconds per unit for a pace, km/h or mph for a speed; null without both numbers. */
    fun rateValue(rate: CardioRate, meters: Double?, seconds: Double?, metric: Boolean): Double? {
        val distance = valid(meters) ?: return null
        val time = validSeconds(seconds) ?: return null
        return rateOf(rate, distance, time, metric)
    }

    /** The same for the total of several workouts, which has no upper limit. */
    internal fun rateOf(rate: CardioRate, meters: Double, seconds: Double, metric: Boolean): Double {
        val units = meters / paceMeters(rate, metric)
        return if (rate == CardioRate.SPEED) units / (seconds / 3_600.0) else seconds / units
    }

    /** "5:13", or "30.0" for a speed. */
    fun rateText(rate: CardioRate, value: Double, locale: Locale = Locale.getDefault()): String {
        if (rate == CardioRate.SPEED) return number(value, 1, locale, minimumDecimals = 1)
        val seconds = floor(value + 0.5).toLong()
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
    }

    /** "5.25" in [unit], for people to read. */
    fun distanceText(meters: Double, unit: CardioDistanceUnit, locale: Locale = Locale.getDefault()): String =
        number(meters / unit.meters, unit.decimals, locale)

    private fun number(value: Double, decimals: Int, locale: Locale, minimumDecimals: Int = 0): String =
        NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = decimals
            minimumFractionDigits = minimumDecimals
            roundingMode = RoundingMode.HALF_UP
        }.format(value)

    // MARK: - Typing

    /** The distance as its box holds it: plain digits with a point, as the weight boxes have. */
    fun input(meters: Double?, unit: CardioDistanceUnit): String {
        val distance = valid(meters) ?: return ""
        return BigDecimal.valueOf(distance / unit.meters).setScale(unit.decimals, RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString()
    }

    /** Keeps what can be a distance in [unit]; a digit that would make it too long is not taken. */
    fun sanitizeInput(proposed: String, previous: String, unit: CardioDistanceUnit): String {
        val output = StringBuilder()
        var decimals = -1
        for (character in proposed.replace(',', '.').replace('٫', '.')) {
            val digit = Character.digit(character, 10)
            if (digit >= 0) {
                if (decimals >= unit.decimals) continue
                if (decimals >= 0) decimals += 1
                output.append(digit)
            } else if (character == '.' && decimals < 0 && unit.decimals > 0) {
                decimals = 0
                output.append('.')
            }
        }
        val text = output.toString()
        val value = text.toDoubleOrNull() ?: return text
        return if (value * unit.meters > MAX_METERS) previous else text
    }

    /** Meters from what was typed; null for an empty box or zero. */
    fun metersFromInput(text: String, unit: CardioDistanceUnit): Double? =
        valid(text.toDoubleOrNull()?.let { it * unit.meters })
}

/** Hours, minutes and seconds as their three boxes hold them. */
data class CardioTimeInput(val hours: String = "", val minutes: String = "", val seconds: String = "") {
    /** Null when nothing or only zeros are typed. 90 in the minutes box is an hour and a half. */
    val totalSeconds: Double?
        get() {
            val total = (hours.toLongOrNull() ?: 0) * 3_600 + (minutes.toLongOrNull() ?: 0) * 60 + (seconds.toLongOrNull() ?: 0)
            return total.takeIf { it > 0 }?.coerceAtMost(CardioDistance.MAX_SECONDS.toLong())?.toDouble()
        }

    companion object {
        fun from(seconds: Double): CardioTimeInput {
            val total = floor(seconds.takeIf { it.isFinite() && it > 0.0 } ?: return CardioTimeInput()).toLong()
            if (total == 0L) return CardioTimeInput()
            val hours = total / 3_600
            return CardioTimeInput(
                hours = if (hours > 0) hours.toString() else "",
                minutes = (total / 60 % 60).let { if (hours > 0) it.toString().padStart(2, '0') else it.toString() },
                seconds = (total % 60).toString().padStart(2, '0')
            )
        }

        fun sanitize(proposed: String): String =
            proposed.mapNotNull { character -> Character.digit(character, 10).takeIf { it >= 0 } }.joinToString("").take(3)
    }
}
