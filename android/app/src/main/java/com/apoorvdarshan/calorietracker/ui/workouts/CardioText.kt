package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Resources
import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.CardioDistance
import com.apoorvdarshan.calorietracker.models.CardioDistanceUnit
import com.apoorvdarshan.calorietracker.models.CardioRate
import com.apoorvdarshan.calorietracker.models.CardioSport
import com.apoorvdarshan.calorietracker.models.CompletedExercise
import java.util.Locale

/** Distances, paces and speeds in the language and units on screen: "5.25 km", "5:00 /km". */
internal object CardioText {
    @StringRes
    fun unit(unit: CardioDistanceUnit): Int = when (unit) {
        CardioDistanceUnit.KILOMETERS -> R.string.cardio_unit_km
        CardioDistanceUnit.MILES -> R.string.cardio_unit_mi
        CardioDistanceUnit.METERS -> R.string.cardio_unit_m
        CardioDistanceUnit.YARDS -> R.string.cardio_unit_yd
    }

    @StringRes
    fun rateUnit(rate: CardioRate, metric: Boolean): Int = when (rate) {
        CardioRate.PACE -> if (metric) R.string.cardio_per_km else R.string.cardio_per_mi
        CardioRate.SPEED -> if (metric) R.string.cardio_unit_kmh else R.string.cardio_unit_mph
        CardioRate.PACE_100 -> if (metric) R.string.cardio_per_100_m else R.string.cardio_per_100_yd
        CardioRate.PACE_500 -> R.string.cardio_per_500_m
    }

    @StringRes
    fun rateName(rate: CardioRate): Int = if (rate == CardioRate.SPEED) R.string.cardio_speed else R.string.cardio_pace

    @StringRes
    fun sportName(sport: CardioSport): Int = when (sport) {
        CardioSport.RUN -> R.string.health_exercise_running
        CardioSport.WALK -> R.string.health_exercise_walking
        CardioSport.RIDE -> R.string.health_exercise_cycling
        CardioSport.SWIM -> R.string.health_exercise_swimming
        CardioSport.ROW -> R.string.health_exercise_rowing
        CardioSport.OTHER -> R.string.meal_other
    }

    fun distance(resources: Resources, meters: Double, sport: CardioSport?, metric: Boolean): String {
        val unit = CardioDistance.unit(sport, metric)
        return "${CardioDistance.distanceText(meters, unit, resources.locale)} ${resources.getString(unit(unit))}"
    }

    fun rate(resources: Resources, rate: CardioRate, value: Double, metric: Boolean): String =
        "${CardioDistance.rateText(rate, value, resources.locale)} ${resources.getString(rateUnit(rate, metric))}"

    /** The pace or speed of a workout, or null until it has both a distance and a time. */
    fun rate(resources: Resources, sport: CardioSport, meters: Double?, seconds: Double?, metric: Boolean): String? =
        CardioDistance.rateValue(sport.rate, meters, seconds, metric)?.let { rate(resources, sport.rate, it, metric) }

    /** The sport in the app's language, or the exercise's own name where the sport is only "Other". */
    fun name(resources: Resources, exercise: CompletedExercise): String =
        CardioDistance.sport(exercise.itemId)?.takeIf { it != CardioSport.OTHER }
            ?.let { resources.getString(sportName(it)) } ?: exercise.name

    /** "5 km · 5:00 /km" for a completed exercise, only the distance without a time, null without a distance. */
    fun summary(resources: Resources, exercise: CompletedExercise, metric: Boolean): String? {
        val meters = exercise.distance ?: return null
        val sport = CardioDistance.sport(exercise.itemId) ?: return null
        return listOfNotNull(
            distance(resources, meters, sport, metric),
            rate(resources, sport, meters, exercise.durationSeconds, metric)
        ).joinToString(" · ")
    }

    private val Resources.locale: Locale get() = configuration.locales[0]
}
