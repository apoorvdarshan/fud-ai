package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleLogButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlin.math.roundToInt

// What the cards on Progress and Health share.

/** Grey text that is still easy to read on a card. */
internal val progressGrey: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

private val hairline: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)

/** The weight and body fat cards' title with Log on the right, and From Scale while a scale is on. */
@Composable
internal fun TrendCardHeader(title: String, logText: String, onLog: () -> Unit, onLogFromScale: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppCardHeader(title, Modifier.width(IntrinsicSize.Max))
        // From Scale takes the room the title and Log leave, and shrinks to its icon where that
        // is not enough for its words.
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
            if (onLogFromScale != null) BluetoothScaleLogButton(onClick = onLogFromScale)
        }
        Row(
            modifier = Modifier
                .reaching(12.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onLog)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.AddCircle, null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
            Text(logText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
        }
    }
}

internal fun shouldUseTwoRowProgressStats(fontScale: Float): Boolean = fontScale >= 1.2f

/** A few numbers side by side with thin lines between them, the first in the theme colour. */
@Composable
internal fun StatColumns(items: List<Pair<String, String>>) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Two rows for larger text, or when one would have to shrink a label.
        val needed = items.sumOf { (label, value) ->
            maxOf(
                measurer.measure(value, style.merge(fontSize = 16.sp, fontWeight = FontWeight.Bold)).size.width,
                measurer.measure(label, style.merge(fontSize = 12.sp)).size.width
            )
        } + with(LocalDensity.current) { 10.dp.roundToPx() } * items.size
        val twoRows = shouldUseTwoRowProgressStats(LocalDensity.current.fontScale) || needed > constraints.maxWidth
        val rows = if (twoRows) items.chunked(2) else listOf(items)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEachIndexed { index, item ->
                        if (index > 0) VerticalDivider(Modifier.height(28.dp), thickness = 0.7.dp, color = hairline)
                        StatColumn(item, isMain = item == items.first(), if (twoRows) Modifier.weight(1f).padding(horizontal = 4.dp) else Modifier)
                    }
                    if (twoRows && row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatColumn(item: Pair<String, String>, isMain: Boolean, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            item.second,
            maxLines = 1,
            textAlign = TextAlign.Center,
            // "+0.1 kg" keeps its sign in front on right-to-left screens.
            style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold,
            color = if (isMain) AppColors.Calorie else MaterialTheme.colorScheme.onSurface,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp, stepSize = 0.5.sp)
        )
        Text(
            item.first,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            lineHeight = 16.sp,
            color = progressGrey,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp)
        )
    }
}

/** Lets a button reach [margin] above and below its place: 48 high to the finger without taking more room. */
internal fun Modifier.reaching(margin: Dp): Modifier = layout { measurable, constraints ->
    val placed = measurable.measure(constraints.copy(minHeight = 0))
    val height = (placed.height - 2 * margin.roundToPx()).coerceAtLeast(0)
    layout(placed.width, height) { placed.place(0, (height - placed.height) / 2) }
}

/** The day and value under the finger on a chart, over [centerX] but never past the plot's edges:
 *  at the top, or under a point at [pointY] it would cover there. */
@Composable
internal fun ProgressChartBubble(date: String, value: String, centerX: Float, pointY: Float = Float.MAX_VALUE) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .layout { measurable, constraints ->
                val bubble = measurable.measure(constraints.copy(minWidth = 0))
                layout(constraints.maxWidth, bubble.height) {
                    val last = (constraints.maxWidth - bubble.width).coerceAtLeast(0)
                    val covered = pointY < bubble.height + 16.dp.toPx()
                    bubble.place(
                        (centerX - bubble.width / 2f).roundToInt().coerceIn(0, last),
                        if (covered) (pointY + 6.dp.toPx()).roundToInt() else 0
                    )
                }
            }
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.Calorie)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(date, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = AppColors.OnCalorie, maxLines = 1)
        Text(value, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.OnCalorie, maxLines = 1)
    }
}

/** The grey line that says what a card's numbers cover. */
@Composable
internal fun ProgressNote(text: String) =
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = progressGrey)

/** A date in a dialog, opening its calendar. */
@Composable
internal fun ProgressDateRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 17.sp, color = AppColors.Calorie, fontWeight = FontWeight.SemiBold)
    }
}

/** Save across the log dialogs, with Cancel under it. */
@Composable
internal fun LogDialogButtons(onDismiss: () -> Unit, onSave: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AppPrimaryButton(stringResource(R.string.action_save), onSave)
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.action_cancel), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = progressGrey)
        }
    }
}

// -- History ----------------------------------------------------------------------------

/** The card that opens everything logged behind a chart. */
@Composable
internal fun ProgressHistoryLink(
    title: String,
    count: String,
    onClick: () -> Unit,
    icon: ImageVector = Icons.AutoMirrored.Filled.ListAlt,
    color: Color = AppMeaning.Body
) {
    AppCard(
        Modifier.clip(RoundedCornerShape(AppLayout.CardCorner)).clickable(onClick = onClick),
        padding = PaddingValues(horizontal = AppLayout.CardPadding, vertical = 6.dp)
    ) {
        AppRow(title, icon = icon, color = color, subtitle = count) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** A sheet on the app background: its title, Done, and the content as cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProgressSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = AppLayout.SideMargin, end = AppLayout.SideMargin, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_done), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
                }
            }
            content()
        }
    }
}

/** Everything logged, newest first, in one card. */
@Composable
internal fun <T> ProgressHistorySheet(
    title: String,
    entries: List<T>,
    key: (T) -> Any,
    onDismiss: () -> Unit,
    footnote: String? = null,
    row: @Composable (T) -> Unit
) {
    ProgressSheet(title, onDismiss) {
        AppCard(padding = PaddingValues(vertical = 4.dp)) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                itemsIndexed(entries, key = { _, entry -> key(entry) }) { index, entry ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.7.dp, color = hairline)
                    row(entry)
                }
            }
        }
        if (footnote != null) ProgressNote(footnote)
    }
}

/** One logged value: the number, its day under it, and Delete. */
@Composable
internal fun ProgressHistoryRow(title: String, detail: String, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
            Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = progressGrey)
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.action_delete),
                tint = progressGrey,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
