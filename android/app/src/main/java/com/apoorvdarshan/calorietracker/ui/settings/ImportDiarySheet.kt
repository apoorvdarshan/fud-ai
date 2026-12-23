package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.export.DiaryImportMode
import com.apoorvdarshan.calorietracker.export.DiaryImportPreview
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportDiarySheet(
    preview: DiaryImportPreview?,
    error: String?,
    importing: Boolean,
    onDismiss: () -> Unit,
    onImport: (DiaryImportMode) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)

    ModalBottomSheet(
        onDismissRequest = { if (!importing) onDismiss() },
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = AppLayout.SideMargin).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing),
        ) {
            AppSectionTitle(stringResource(R.string.import_diary_title))

            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 15.sp, lineHeight = 20.sp)
                AppSecondaryButton(stringResource(R.string.action_done), onDismiss)
            } else if (preview != null) {
                SectionCard {
                    SettingRow(stringResource(R.string.import_entries), preview.entries.size.toString(),
                        Icons.Outlined.LocalDining, color = AppMeaning.Food, onClick = null)
                    SettingsDivider()
                    SettingRow(stringResource(R.string.import_water_entries), preview.waterEntries.size.toString(),
                        Icons.Outlined.WaterDrop, color = AppMeaning.Water, onClick = null)
                    SettingsDivider()
                    SettingRow(
                        stringResource(R.string.import_date_range),
                        "${preview.startDate.format(dateFormat)} – ${preview.endDate.format(dateFormat)}",
                        Icons.Outlined.CalendarToday,
                        wrapValue = true,
                        onClick = null
                    )
                }

                SettingsFootnote(stringResource(R.string.import_replace_with_water_explanation))

                AppPrimaryButton(
                    stringResource(R.string.import_replace_action),
                    onClick = { onImport(DiaryImportMode.REPLACE_DATE_RANGE) },
                    busy = importing
                )
                AppSecondaryButton(
                    stringResource(R.string.import_add_action),
                    onClick = { onImport(DiaryImportMode.ADD_AS_NEW) },
                    enabled = !importing
                )
            }
        }
    }
}
