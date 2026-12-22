package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.ui.components.energyText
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
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = if (reserveActionSpace) 90.dp else 22.dp,
                top = if (showSortMenu) 2.dp else 14.dp, bottom = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                mealIcon(meal),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp).testTag("home.mealHeader.${meal.name}.icon")
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(meal.displayNameRes),
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                modifier = Modifier.weight(1f, fill = false).testTag("home.mealHeader.${meal.name}.title")
            )
            if (showSortMenu) {
                Spacer(Modifier.width(12.dp))
                Box {
                    Row(
                        modifier = Modifier.clickable { onSortClick() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = null,
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            stringResource(R.string.sort),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Calorie
                        )
                    }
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
            // Share remains a separate target next to the title and sort control.
            if (onShare != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Filled.IosShare,
                    contentDescription = stringResource(R.string.cd_share_meal),
                    tint = AppColors.Calorie,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onShare)
                        .padding(4.dp)
                        .size(18.dp),
                )
            }
        }
        // Later meal headers can sit beside the shortcuts when the diary opens.
        if (totalCalories != null) {
            FlowRow(
                maxItemsInEachRow = if (reserveActionSpace && !showSortMenu) 1 else 2,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .fillMaxWidth()
                    .testTag("home.mealHeader.${meal.name}.totals"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    energyText(totalCalories),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
                Text(
                    stringResource(R.string.home_meal_macro_summary_format, totalProtein.roundToInt(), totalCarbs.roundToInt(), totalFat.roundToInt()),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                )
            }
        }
    }
}

private fun mealIcon(meal: MealType): ImageVector = when (meal) {
    MealType.BREAKFAST -> Icons.Filled.WbTwilight
    MealType.LUNCH -> Icons.Filled.WbSunny
    MealType.DINNER -> Icons.Filled.Bedtime
    MealType.SNACK -> Icons.Filled.Coffee
    MealType.OTHER -> Icons.Filled.Restaurant
}

internal fun sectionCardShape(isFirst: Boolean, isLast: Boolean): RoundedCornerShape {
    // 22dp corners on the meal card matches the softer iOS look (was 14dp).
    return when {
        isFirst && isLast -> RoundedCornerShape(22.dp)
        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        else -> RoundedCornerShape(0.dp)
    }
}

@Composable
internal fun SectionCardWrapper(
    isFirst: Boolean,
    isLast: Boolean,
    transparent: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = sectionCardShape(isFirst, isLast)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(if (transparent) Color.Transparent else MaterialTheme.colorScheme.surface)
    ) { content() }
}

@Composable
internal fun Divider() {
    Box(
        Modifier
            .padding(start = 102.dp, end = 14.dp)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
    )
}
