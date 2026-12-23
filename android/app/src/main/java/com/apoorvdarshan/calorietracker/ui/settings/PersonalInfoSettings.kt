package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun PersonalInfoSettings(
    ui: SettingsUiState,
    vm: SettingsViewModel,
    nav: NavHostController,
    latestMeasurement: BodyMeasurement?,
    onSheet: (SettingsSheet) -> Unit
) {
    ui.profile?.let { p ->
        SectionCard {
            SettingChoiceRow(stringResource(R.string.settings_gender), p.gender, Gender.choices, Icons.Outlined.Person,
                optionLabel = { stringResource(it.displayNameRes) }, optionIcon = ::genderIcon) { gender ->
                vm.updateProfile { it.copy(gender = gender) }
            }
            SettingsDivider()
            SettingRow(stringResource(R.string.settings_birthday), birthdayDisplay(p), icon = Icons.Outlined.Cake) { onSheet(SettingsSheet.BIRTHDAY) }
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_height),
                if (ui.heightMetric) stringResource(R.string.height_cm_format, p.heightCm.toInt())
                else feetInchesLabel(p.heightCm.toInt()),
                icon = Icons.Outlined.Height
            ) { onSheet(SettingsSheet.HEIGHT) }
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_weight),
                if (ui.weightMetric) String.format(Locale.US, "%.1f kg", p.weightKg)
                else String.format(Locale.US, "%.1f lbs", p.weightKg * 2.20462),
                icon = Icons.Outlined.MonitorWeight, color = AppMeaning.Body
            ) { onSheet(SettingsSheet.WEIGHT) }
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_body_fat),
                p.bodyFatPercentage?.let { bodyFatPercentLabel(it) } ?: stringResource(R.string.settings_not_set),
                icon = Icons.Outlined.Percent, color = AppMeaning.Body, help = R.string.settings_help_body_fat
            ) { onSheet(SettingsSheet.BODY_FAT) }

            // Goal Body Fat only renders when the user actually has a body
            // fat % set — avoids surfacing irrelevant controls to users who
            // never opted in. Katch-McArdle also respects the persisted
            // useBodyFatInBMR preference; false falls back to Mifflin-St Jeor.
            if (p.bodyFatPercentage != null) {
                SettingsDivider()
                SettingRow(
                    stringResource(R.string.settings_goal_body_fat),
                    p.goalBodyFatPercentage?.let { bodyFatPercentLabel(it) } ?: stringResource(R.string.settings_not_set),
                    icon = Icons.Outlined.TrackChanges, color = AppMeaning.Body, help = R.string.settings_help_goal_body_fat
                ) { onSheet(SettingsSheet.GOAL_BODY_FAT) }
            }
        }
        SectionCard {
            // Optional tape-measure circumferences — extra signal for the AI goal calc +
            // Coach. Never edits BMR / the body-fat field.
            SettingRow(
                stringResource(R.string.body_measurements_title),
                latestMeasurement?.waistCm?.let { waist ->
                    if (ui.heightMetric) stringResource(R.string.settings_waist_cm_format, waist)
                    else stringResource(R.string.settings_waist_in_format, waist / 2.54)
                } ?: stringResource(R.string.settings_not_set),
                icon = Icons.Outlined.Straighten, color = AppMeaning.Body
            ) { nav.navigate(FudAIRoutes.BODY_MEASUREMENTS) }
            SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_allergen_sensitivities),
                p.allergenSensitivities.joinToString(", ").ifBlank {
                    stringResource(R.string.settings_not_set)
                },
                icon = Icons.Outlined.Warning, color = AppMeaning.Warning, wrapValue = true
            ) { nav.navigate(FudAIRoutes.ALLERGEN_SENSITIVITIES) }
        }
    }
}

private fun feetInchesLabel(cm: Int): String {
    // Round to the nearest inch — truncating shows 5'6" for a 170 cm / 5'7" pick.
    val totalInches = Math.round(cm / 2.54).toInt()
    val feet = totalInches / 12
    val inches = totalInches % 12
    return "$feet' $inches\""
}

@Composable
private fun birthdayDisplay(profile: UserProfile): String {
    val date = profile.birthday.atZone(ZoneId.systemDefault()).toLocalDate()
    val locale = LocalConfiguration.current.locales[0]
    val formatted = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    return stringResource(R.string.settings_birthday_age_format, formatted, profile.age)
}
