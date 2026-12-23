package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlin.math.roundToInt

// ── Section headers / cards / rows ──────────────────────────────────

@Composable
internal fun MealSectionHeader(
    meal: MealType,
    reserveActionSpace: Boolean = false,
    totalCalories: Int? = null,
    totalProtein: Double = 0.0,
    totalCarbs: Double = 0.0,
    totalFat: Double = 0.0,
    onShare: (() -> Unit)? = null,
    showSortMenu: Boolean = false,
    sortOrder: FoodLogSortOrder = FoodLogSortOrder.STANDARD,
    sortMenuExpanded: Boolean = false,
    onSortClick: () -> Unit = {},
    onSortDismiss: () -> Unit = {},
    onSortOrderSelected: (FoodLogSortOrder) -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp + DiaryRowPadding, end = if (reserveActionSpace) 80.dp else 16.dp,
                top = if (showSortMenu) 18.dp else 22.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconTile(mealIcon(meal), Modifier.testTag("home.mealHeader.${meal.name}.icon"), AppMeaning.Food)
        Column(Modifier.weight(1f)) {
            MealTitleLine(
                title = stringResource(meal.displayNameRes),
                titleModifier = Modifier.testTag("home.mealHeader.${meal.name}.title"),
                sortLabel = if (showSortMenu) stringResource(R.string.sort) else null,
                actionCount = listOf(showSortMenu, onShare != null).count { it }
            ) { showsSortWord ->
                if (showSortMenu) {
                    Box {
                        MealAction(Icons.Filled.SwapVert, stringResource(R.string.sort), showsText = showsSortWord, onSortClick)
                        SheetGlassDropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = onSortDismiss,
                            menuWidth = 226.dp
                        ) {
                            for (order in FoodLogSortOrder.values()) {
                                SheetGlassDropdownMenuItem(
                                    label = stringResource(order.displayNameRes),
                                    selected = order == sortOrder,
                                    reserveSelectionSlot = true,
                                    onClick = { onSortOrderSelected(order) }
                                )
                            }
                        }
                    }
                }
                if (onShare != null) {
                    MealAction(Icons.Filled.IosShare, stringResource(R.string.cd_share_meal), showsText = false, onShare)
                }
            }
            if (totalCalories != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag("home.mealHeader.${meal.name}.totals"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        energyText(totalCalories),
                        modifier = Modifier.alignByBaseline(),
                        fontSize = 15.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.Calorie
                    )
                    Text(
                        stringResource(R.string.home_meal_macro_summary_format, totalProtein.roundToInt(), totalCarbs.roundToInt(), totalFat.roundToInt()),
                        modifier = Modifier.alignByBaseline(),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * A meal's name with its buttons beside it. A long name such as "Abendessen" must not break inside
 * the word: Sort loses its word first, then the name gets a little smaller, and when that isn't
 * enough the buttons move below it.
 */
@Composable
private fun MealTitleLine(
    title: String,
    titleModifier: Modifier,
    sortLabel: String?,
    actionCount: Int,
    actions: @Composable (showsSortWord: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val longestWord = remember(measurer, title, style) {
        with(density) { (measurer.measure(title, style).multiParagraph.intrinsics.minIntrinsicWidth + 1f).toDp() }
    }
    val sortStyle = LocalTextStyle.current.merge(MealActionText)
    val sortWidth = remember(measurer, sortLabel, sortStyle) {
        if (sortLabel == null) 0.dp
        else with(density) { measurer.measure(sortLabel, sortStyle).size.width.toDp() } + MealActionIcon + MealActionGap + MealActionPadding * 2
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val beside = maxWidth - MealActionSize * actionCount
        val showsSortWord = !stacksForLargeText && LocalConfiguration.current.screenWidthDp >= 380 &&
            longestWord <= beside - (sortWidth - MealActionSize).coerceAtLeast(0.dp)
        val stacks = actionCount > 0 && beside < longestWord * 0.8f
        val scale = ((if (stacks) maxWidth else beside) / longestWord).coerceAtMost(1f)
        val name = @Composable { modifier: Modifier ->
            Text(
                title,
                style = style,
                fontSize = if (scale == 1f) style.fontSize else with(density) { (style.fontSize.toDp() * scale).toSp() },
                color = MaterialTheme.colorScheme.onBackground,
                modifier = modifier.semantics { heading() }.then(titleModifier)
            )
        }
        if (stacks) {
            Column(Modifier.fillMaxWidth()) {
                name(Modifier.fillMaxWidth())
                Row(Modifier.align(Alignment.End)) { actions(showsSortWord) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                name(Modifier.weight(1f))
                actions(showsSortWord)
            }
        }
    }
}

private val MealActionSize = 48.dp
private val MealActionIcon = 18.dp
private val MealActionGap = 4.dp
private val MealActionPadding = 8.dp
private val MealActionText = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)

/** Sort and Share beside a meal's name: grey, 48 dp to tap, and no taller than the name. */
@Composable
private fun MealAction(icon: ImageVector, label: String, showsText: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                val overlap = 10.dp.roundToPx()
                layout(placeable.width, placeable.height - overlap * 2) { placeable.place(0, -overlap) }
            }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minWidth = MealActionSize, minHeight = MealActionSize)
            .padding(horizontal = MealActionPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MealActionGap, Alignment.CenterHorizontally)
    ) {
        Icon(icon, contentDescription = label.takeUnless { showsText }, tint = tint, modifier = Modifier.size(MealActionIcon))
        if (showsText) Text(label, style = LocalTextStyle.current.merge(MealActionText), color = tint, maxLines = 1)
    }
}

private fun mealIcon(meal: MealType): ImageVector = when (meal) {
    MealType.BREAKFAST -> Icons.Filled.WbTwilight
    MealType.LUNCH -> Icons.Filled.WbSunny
    MealType.DINNER -> Icons.Filled.Bedtime
    MealType.SNACK -> Icons.Filled.Coffee
    MealType.OTHER -> Icons.Filled.Restaurant
}

/** One card out of several list rows: only the first and the last have round corners. */
@Composable
internal fun SectionCardWrapper(isFirst: Boolean, isLast: Boolean, content: @Composable () -> Unit) {
    val top = if (isFirst) AppLayout.CardCorner else 0.dp
    val bottom = if (isLast) AppLayout.CardCorner else 0.dp
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AppLayout.SideMargin)
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(MaterialTheme.colorScheme.surface)
    ) { content() }
}

/** Every diary row starts with a photo, an emoji or an icon in a column this wide, so their texts line up. */
internal val DiaryIconColumn = 52.dp
internal val DiaryRowPadding = 14.dp
internal val DiaryRowSpacing = 12.dp

/** Between two diary rows, from where their text starts. */
@Composable
internal fun Divider() = HorizontalDivider(
    Modifier.padding(start = DiaryRowPadding + DiaryIconColumn + DiaryRowSpacing),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
)
