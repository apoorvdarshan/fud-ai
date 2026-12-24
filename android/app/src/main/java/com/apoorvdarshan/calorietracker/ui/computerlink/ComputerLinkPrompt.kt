package com.apoorvdarshan.calorietracker.ui.computerlink

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.formatFastingDuration
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkAnswer
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkChange
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkEntry
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkQuestion
import com.apoorvdarshan.calorietracker.services.voice.VoiceChange
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.voice.CardUnits
import com.apoorvdarshan.calorietracker.ui.voice.changeText
import com.apoorvdarshan.calorietracker.models.WeightDisplayFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Asks about a computer above whatever the app is showing. Only the two buttons answer. */
@Composable
fun ComputerLinkPrompt(container: AppContainer) {
    val asked by container.computerLink.question.collectAsState()
    val question = asked ?: return
    val waterUnit by container.prefs.waterUnit.collectAsState(initial = WaterUnit.MILLILITERS)
    val weightUnit by container.prefs.weightUnit.collectAsState(initial = "kg")
    val units = CardUnits(waterUnit, metric = weightUnit == "kg")
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(question) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

    GlassAlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = {
            Text(
                when (question) {
                    is ComputerLinkQuestion.Connect -> stringResource(R.string.computer_link_ask_connect, question.computer)
                    is ComputerLinkQuestion.Change -> stringResource(R.string.computer_link_ask_change, question.computer)
                }
            )
        },
        text = {
            when (question) {
                is ComputerLinkQuestion.Connect -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.computer_link_code))
                    Text(
                        "${question.code.take(3)} ${question.code.drop(3)}",
                        Modifier.fillMaxWidth().testTag("computerLink.code"),
                        fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(stringResource(R.string.computer_link_code_footer))
                }
                is ComputerLinkQuestion.Change -> Text(describe(question.change, units))
            }
        },
        dismissButton = {
            TextButton(onClick = { container.computerLink.answer(ComputerLinkAnswer.DECLINED) }, Modifier.testTag("computerLink.decline")) {
                Text(stringResource(R.string.computer_link_dont_allow))
            }
        },
        confirmButton = {
            TextButton(onClick = { container.computerLink.answer(ComputerLinkAnswer.ALLOWED) }, Modifier.testTag("computerLink.allow")) {
                val deletes = (question as? ComputerLinkQuestion.Change)?.change?.isDelete == true
                Text(
                    stringResource(R.string.computer_link_allow),
                    color = if (deletes) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}

@Composable
private fun describe(change: ComputerLinkChange, units: CardUnits): String = when (change) {
    is ComputerLinkChange.Assistant ->
        if (change.change is VoiceChange.DeleteFood) stringResource(R.string.computer_link_delete_food, changeText(change.change, units))
        else changeText(change.change, units)
    is ComputerLinkChange.Delete -> stringResource(R.string.computer_link_delete, title(change.entry, units), day(change.entry))
    is ComputerLinkChange.Set -> stringResource(R.string.voice_change_setting, stringResource(change.name), text(change.value, units))
}

@Composable
private fun title(entry: ComputerLinkEntry, units: CardUnits): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (entry) {
        is ComputerLinkEntry.Water -> "${stringResource(R.string.computer_link_water)} · ${units.water.format(entry.entry.milliliters)}"
        is ComputerLinkEntry.Weight -> "${stringResource(R.string.settings_weight)} · ${weight(entry.entry.weightKg, units)}"
        is ComputerLinkEntry.BodyFat ->
            "${stringResource(R.string.settings_body_fat)} · ${String.format(locale, "%.1f%%", entry.entry.bodyFatFraction * 100)}"
        is ComputerLinkEntry.Measurement -> {
            val sites = BodyMeasurement.Site.entries.filter { entry.entry.value(it) != null }.map { stringResource(it.labelRes) }
            sites.joinToString(", ")
        }
        is ComputerLinkEntry.Fast -> "${stringResource(R.string.computer_link_fasting)} · ${formatFastingDuration(entry.seconds)}"
        is ComputerLinkEntry.Exercise -> entry.exercise.name
    }
}

@Composable
private fun day(entry: ComputerLinkEntry): String = date(
    when (entry) {
        is ComputerLinkEntry.Water -> localDate(entry.entry.date)
        is ComputerLinkEntry.Weight -> localDate(entry.entry.date)
        is ComputerLinkEntry.BodyFat -> localDate(entry.entry.date)
        is ComputerLinkEntry.Measurement -> localDate(entry.entry.date)
        is ComputerLinkEntry.Fast -> localDate(entry.session.startedAt)
        is ComputerLinkEntry.Exercise -> entry.day
    }
)

private fun localDate(instant: Instant): LocalDate = instant.atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun date(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]))

@Composable
private fun weight(kilograms: Double, units: CardUnits): String {
    val locale = LocalConfiguration.current.locales[0]
    return if (units.metric) "${String.format(locale, "%.1f", kilograms)} ${stringResource(R.string.unit_kg)}"
    else "${String.format(locale, "%.1f", kilograms * 2.20462)} ${stringResource(R.string.unit_lbs)}"
}

@Composable
private fun text(value: ComputerLinkChange.Value, units: CardUnits): String = when (value) {
    is ComputerLinkChange.Value.Text -> value.text
    is ComputerLinkChange.Value.Resource -> stringResource(value.id)
    is ComputerLinkChange.Value.Weight -> weight(value.kilograms, units)
    is ComputerLinkChange.Value.WeeklyChange -> WeightDisplayFormatter.weeklyChange(kilograms = value.kilograms, useMetric = units.metric)
    is ComputerLinkChange.Value.Height -> stringResource(R.string.height_cm_format, value.centimeters)
    is ComputerLinkChange.Value.Percent -> String.format(LocalConfiguration.current.locales[0], "%.1f%%", value.percent)
    is ComputerLinkChange.Value.Day -> date(value.date)
}
