package com.apoorvdarshan.calorietracker.ui.progress

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.ZoneId

/** The rolling windows followed by Custom, the user's own dates, which is `null` here. */
@Composable
internal fun TimeRangePicker(selected: TimeRange?, onSelect: (TimeRange?) -> Unit) {
    // Match iOS `.pickerStyle(.segmented)` for 1W / 1M / … — elevated selected
    // pill on a muted track, not the brand gradient chips.
    val customLabel = stringResource(R.string.progress_range_custom)
    GlassSegmentedControl(
        options = TimeRange.values().toList() + null,
        selected = selected,
        label = { range -> if (range != null) stringResource(range.labelRes) else customLabel },
        // A calendar instead of its name, so seven segments still fit a small phone
        // in every language.
        icon = { range -> if (range == null) Icons.Filled.DateRange else null },
        onSelect = onSelect
    )
}

/**
 * Arrows + localized date label for stepping through past windows. Arrows instead
 * of a page swipe because the charts already own horizontal drags for their
 * value inspectors.
 */
@Composable
internal fun PeriodNavigator(
    start: LocalDate,
    end: LocalDate,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    previousDescription: String = stringResource(R.string.progress_previous_period),
    nextDescription: String = stringResource(R.string.progress_next_period),
    /** Inside another card: a tinted fill instead of a second glass surface. */
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val label = remember(start, end) { formatProgressPeriod(context, start, end) }
    if (embedded) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.Calorie.copy(alpha = 0.055f))
        ) {
            PeriodNavigatorRow(label, canGoForward, onPrevious, onNext, previousDescription, nextDescription)
        }
    } else {
        FudGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 14.dp,
            padding = 0.dp
        ) {
            PeriodNavigatorRow(label, canGoForward, onPrevious, onNext, previousDescription, nextDescription)
        }
    }
}

@Composable
private fun PeriodNavigatorRow(
    label: String,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    previousDescription: String,
    nextDescription: String
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = previousDescription,
                tint = AppColors.Calorie
            )
        }
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        IconButton(onClick = onNext, enabled = canGoForward) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = nextDescription,
                tint = if (canGoForward) AppColors.Calorie
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
        }
    }
}

/** Localized "Oct 11 – 17" style range label; adds the year once the window leaves
 *  the current year. Noon timestamps keep DateUtils from reading a midnight end as
 *  the previous day. */
internal fun formatProgressPeriod(
    context: android.content.Context,
    start: LocalDate,
    end: LocalDate,
    today: LocalDate = LocalDate.now()
): String {
    val zone = ZoneId.systemDefault()
    val yearFlag = if (start.year != today.year || end.year != today.year) {
        DateUtils.FORMAT_SHOW_YEAR
    } else {
        DateUtils.FORMAT_NO_YEAR
    }
    return DateUtils.formatDateRange(
        context,
        start.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        end.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or yearFlag
    )
}
