package com.apoorvdarshan.calorietracker.ui.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.export.DiaryExporter
import com.apoorvdarshan.calorietracker.export.DiaryFormat
import com.apoorvdarshan.calorietracker.export.DiaryRange
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppChip
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportDiarySheet(
    container: AppContainer,
    profile: UserProfile?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val emptyDiaryMessage = stringResource(R.string.export_empty_diary)
    val exportTitle = stringResource(R.string.export_diary_title)
    val exportFailedMessage = stringResource(R.string.export_failed)
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var range by remember { mutableStateOf(DiaryRange.THIS_WEEK) }
    var format by remember { mutableStateOf(DiaryFormat.JSON) }
    var customStart by remember { mutableStateOf(LocalDate.now().minusDays(7)) }
    var customEnd by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf<String?>(null) } // "start" | "end" | null
    var status by remember { mutableStateOf<String?>(null) }

    val mealNames: Map<MealType, String> = MealType.values().associateWith { stringResource(it.displayNameRes) }
    val niceDate = remember { mediumDateFormatter() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = AppLayout.SideMargin).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing),
        ) {
            AppSectionTitle(stringResource(R.string.export_diary_title))

            AppCardHeader(stringResource(R.string.export_range), Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryRange.values().forEach { r ->
                    AppChip(stringResource(r.labelRes), selected = range == r, onClick = { range = r })
                }
            }

            if (range == DiaryRange.CUSTOM) {
                SectionCard {
                    SettingRow(stringResource(R.string.export_from), customStart.format(niceDate), Icons.Outlined.CalendarToday) { picking = "start" }
                    SettingsDivider()
                    SettingRow(stringResource(R.string.export_to), customEnd.format(niceDate), Icons.Outlined.CalendarToday) { picking = "end" }
                }
            }

            AppCardHeader(stringResource(R.string.export_format), Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryFormat.values().forEach { f ->
                    AppChip(f.label, selected = format == f, onClick = { format = f })
                }
            }

            status?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }

            AppPrimaryButton(stringResource(R.string.export_action), icon = Icons.Outlined.IosShare, onClick = {
                status = null
                scope.launch {
                    val entries = container.foodRepository.entries.first()
                    val water = container.waterRepository.entries.first()
                    val weight = container.weightRepository.entries.first()
                    val (lo, hi) = DiaryExporter.resolveRange(
                        range, customStart, customEnd, entries, water, weight,
                        weekStartsOnMonday = container.prefs.weekStartsOnMonday.first(),
                    )
                    val result = DiaryExporter.build(
                        entries = entries, start = lo, end = hi, format = format,
                        waterEntries = water, weightEntries = weight, profile = profile, mealDisplay = { mealNames[it] ?: it.name },
                        energyUnit = container.prefs.energyUnit.first(),
                    )
                    if (result == null) {
                        status = emptyDiaryMessage
                        return@launch
                    }
                    val (name, content) = result
                    try {
                        val dir = File(context.cacheDir, "capture").apply { mkdirs() }
                        val file = File(dir, name)
                        file.writeText(content)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = format.mime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, exportTitle))
                        onDismiss()
                    } catch (e: Exception) {
                        status = e.localizedMessage ?: exportFailedMessage
                    }
                }
            })

            SettingsFootnote(stringResource(R.string.export_diary_explanation))
        }
    }

    if (picking != null) {
        val editingStart = picking == "start"
        val initial = (if (editingStart) customStart else customEnd)
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dpState = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        if (editingStart) customStart = picked else customEnd = picked
                    }
                    picking = null
                }) { Text(stringResource(R.string.action_ok), color = AppColors.Calorie) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DatePicker(state = dpState)
        }
    }
}
