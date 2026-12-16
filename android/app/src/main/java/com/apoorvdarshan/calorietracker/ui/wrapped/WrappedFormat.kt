package com.apoorvdarshan.calorietracker.ui.wrapped

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WaterUnit
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Every number, date and unit on the cards in the person's locale. */
internal class WrappedFormat(private val context: Context, val locale: Locale) {
    private val integer = NumberFormat.getIntegerInstance(locale)
    private val oneDecimal = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }

    fun int(value: Long): String = integer.format(value)
    fun int(value: Int): String = integer.format(value.toLong())
    fun decimal(value: Double): String = oneDecimal.format(value)
    fun percent(value: Int): String = NumberFormat.getPercentInstance(locale).format(value / 100.0)

    fun hour(hour: Int): String {
        val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "ha"
        val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
        return DateTimeFormatter.ofPattern(pattern, locale).format(LocalTime.of(hour, 0))
    }

    fun date(date: LocalDate): String =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale).format(date)

    fun month(month: Month): String = month.getDisplayName(TextStyle.FULL_STANDALONE, locale).capitalized()
    fun monthInitial(month: Month): String = month.getDisplayName(TextStyle.NARROW_STANDALONE, locale).capitalized()
    fun weekday(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, locale).capitalized()

    /** Litres with one decimal, or whole fluid ounces for someone who logs in fl oz. */
    fun water(milliliters: Double, unit: WaterUnit): String = if (unit == WaterUnit.MILLILITERS) {
        context.getString(R.string.wrapped_liters, (milliliters / 1_000.0).let { if (it >= 100) int(Math.round(it)) else decimal(it) })
    } else {
        context.getString(R.string.wrapped_fluid_ounces, int(Math.round(milliliters / WaterUnit.MILLILITERS_PER_FLUID_OUNCE)))
    }

    fun weight(kg: Double, metric: Boolean): String = if (metric) {
        context.getString(R.string.wrapped_kg, decimal(kg))
    } else context.getString(R.string.wrapped_lbs, decimal(kg * 2.20462))

    private fun String.capitalized(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

@Composable
internal fun rememberWrappedFormat(): WrappedFormat {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(context, locale) { WrappedFormat(context, locale) }
}
