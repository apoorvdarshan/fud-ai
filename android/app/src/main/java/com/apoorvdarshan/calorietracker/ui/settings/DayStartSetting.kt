package com.apoorvdarshan.calorietracker.ui.settings

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The time the food and water diary moves to the next day (#860). */
@Composable
internal fun DayStartRow(container: AppContainer, onSelect: (Int) -> Unit) {
    val minutes by container.prefs.dayStartMinutes.collectAsState(initial = DiaryDay.startMinutes)
    val context = LocalContext.current
    SettingChoiceRow(
        stringResource(R.string.settings_day_start), minutes, DiaryDay.choices,
        Icons.Outlined.Bedtime, Modifier.testTag("settings.dayStart"),
        optionLabel = { dayStartLabel(context, it) }, color = AppMeaning.Food, onSelect = onSelect
    )
}

/** The time as the phone shows it, 12 or 24 hours, and a word for midnight. */
private fun dayStartLabel(context: Context, minutes: Int): String =
    if (minutes == 0) context.getString(R.string.settings_day_start_midnight)
    else LocalTime.of(minutes / 60, minutes % 60)
        .format(DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault()))
