package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AminoAcid
import com.apoorvdarshan.calorietracker.models.AminoAcidEstimates
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.LabelNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.NutrientGroup
import com.apoorvdarshan.calorietracker.models.OptionalNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.components.amountText
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.components.homeNumber
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.nutrientColor
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber

/** The day's nutrients in full, opened from View More on Home. Mirrors iOS `NutritionDetailView`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionDetailSheet(
    entries: List<FoodEntry>,
    profile: UserProfile?,
    homeTopNutrients: List<HomeTopNutrient>,
    widgetNutrients: List<HomeTopNutrient>,
    optionalGoals: OptionalNutrientGoals,
    waterTrackingEnabled: Boolean,
    /** Null on a planned day: only food can be planned. */
    waterCurrentMl: Int?,
    waterGoalMl: Int,
    waterUnit: WaterUnit,
    aminoAcidsEnabled: Boolean = false,
    onHomeTopNutrientsChange: (List<HomeTopNutrient>) -> Unit,
    onWidgetNutrientsChange: (List<HomeTopNutrient>) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showHomeCardsPicker by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    val calories = entries.sumOf { it.calories }
    val protein = entries.sumOf { it.protein }
    val carbs = entries.sumOf { it.carbs }
    val fat = entries.sumOf { it.fat }
    val foods = remember(entries) { entries.map { MealMicronutrientSnapshot.from(it) } }
    val labelTotals = remember(entries) { LabelNutrient.totals(entries.map { it.supplementalNutrients }) }
    val aminoAcidTotals = AminoAcidEstimates.dailyTotals(entries)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.nutrition_details_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 14.dp) // In line with the section titles.
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done), color = AppColors.Calorie) }
                }
            }

            item { SectionHeader(stringResource(R.string.nutrition_section_home_cards)) }
            item {
                Card {
                    PicksRow(
                        title = stringResource(R.string.home_nutrient_cards),
                        icon = Icons.Filled.GridView,
                        selected = homeTopNutrients.take(4),
                        alsoShown = if (waterTrackingEnabled) stringResource(R.string.water) else null,
                        tag = "nutrition.homeCards",
                        onClick = { showHomeCardsPicker = true }
                    )
                    Hairline()
                    PicksRow(
                        title = stringResource(R.string.nutrients_widget),
                        icon = Icons.Filled.Widgets,
                        selected = widgetNutrients,
                        tag = "nutrition.widget",
                        onClick = { showWidgetPicker = true }
                    )
                }
            }

            if (waterTrackingEnabled && waterCurrentMl != null) {
                item { SectionHeader(stringResource(R.string.nutrition_section_water)) }
                item {
                    Card {
                        DetailRow(
                            stringResource(R.string.water),
                            waterUnit.displayValue(waterCurrentMl),
                            waterUnit.symbol,
                            goal = waterUnit.displayValue(waterGoalMl),
                            progress = fraction(waterCurrentMl.toDouble(), waterGoalMl),
                            icon = Icons.Filled.WaterDrop,
                            color = AppMeaning.Water
                        )
                    }
                }
                item {
                    Text(
                        stringResource(R.string.home_nutrients_water_fixed),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.nutrition_section_macros)) }
            item {
                Card {
                    DetailRow(stringResource(R.string.nutrition_label_calories), LocalEnergyUnit.current.displayValue(calories).formattedWholeNumber(), energyUnitLabel(), goal = LocalEnergyUnit.current.displayValue(profile?.effectiveCalories ?: 2000).formattedWholeNumber(), progress = fraction(calories.toDouble(), profile?.effectiveCalories ?: 2000))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_protein), homeNumber(protein), stringResource(R.string.unit_g), goal = (profile?.effectiveProtein ?: 150).formattedWholeNumber(), progress = fraction(protein, profile?.effectiveProtein ?: 150), color = nutrientColor(HomeTopNutrient.PROTEIN))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_carbs), homeNumber(carbs), stringResource(R.string.unit_g), goal = (profile?.effectiveCarbs ?: 220).formattedWholeNumber(), progress = fraction(carbs, profile?.effectiveCarbs ?: 220), color = nutrientColor(HomeTopNutrient.CARBS))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_fat), homeNumber(fat), stringResource(R.string.unit_g), goal = (profile?.effectiveFat ?: 70).formattedWholeNumber(), progress = fraction(fat, profile?.effectiveFat ?: 70), color = nutrientColor(HomeTopNutrient.FAT))
                }
            }

            NutrientGroup.entries.forEach { group ->
                val listed = group.nutrients.filter { it.isListed(foods, optionalGoals) }
                if (listed.isEmpty()) return@forEach
                item { SectionHeader(stringResource(group.titleRes)) }
                item {
                    Card {
                        listed.forEachIndexed { index, nutrient ->
                            if (index > 0) Hairline()
                            NutrientRow(nutrient, nutrient.total(foods), nutrient.goal, optionalGoals)
                        }
                    }
                }
            }

            if (labelTotals.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.nutrition_section_label_extras)) }
                item {
                    Card {
                        labelTotals.forEachIndexed { index, (nutrient, amount) ->
                            if (index > 0) Hairline()
                            DetailRow(nutrient.name, NutrientAmount.text(amount), nutrient.unitText())
                        }
                    }
                }
            }

            if (aminoAcidsEnabled) {
                item { SectionHeader(stringResource(R.string.nutrition_section_amino_acids)) }
                item {
                    Card {
                        AminoAcid.values().forEachIndexed { index, aminoAcid ->
                            if (index > 0) Hairline()
                            AminoAcidDetailRow(
                                label = stringResource(aminoAcid.displayNameRes),
                                grams = aminoAcidTotals[aminoAcid],
                                referenceGrams = profile?.weightKg?.let(aminoAcid::referenceGrams),
                                referenceLabelRes = aminoAcid.referenceLabelRes
                            )
                        }
                    }
                }
                item {
                    Text(
                        stringResource(R.string.nutrition_amino_acids_note),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }
        }
    }

    if (showHomeCardsPicker) {
        HomeTopNutrientPickerDialog(
            selected = homeTopNutrients,
            waterTrackingEnabled = waterTrackingEnabled,
            onSave = onHomeTopNutrientsChange,
            onDismiss = { showHomeCardsPicker = false }
        )
    }
    if (showWidgetPicker) {
        WidgetNutrientPickerDialog(
            selected = widgetNutrients,
            onSave = onWidgetNutrientsChange,
            onDismiss = { showWidgetPicker = false }
        )
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = AppCard(padding = PaddingValues(0.dp), content = content)

@Composable
private fun SectionHeader(title: String) = AppSectionTitle(title, Modifier.padding(start = 14.dp, top = 12.dp))

/** Opens a picker and names what is picked in it. */
@Composable
private fun PicksRow(
    title: String,
    icon: ImageVector,
    selected: List<HomeTopNutrient>,
    tag: String,
    /** Stands after the picks without being one of them. */
    alsoShown: String? = null,
    onClick: () -> Unit
) {
    val names = selected.map { stringResource(it.displayNameRes) } + listOfNotNull(alsoShown)
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIconTile(icon)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(
                names.joinToString(", "),
                modifier = Modifier.testTag("$tag.summary"),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun HomeTopNutrientPickerDialog(
    selected: List<HomeTopNutrient>,
    waterTrackingEnabled: Boolean,
    onSave: (List<HomeTopNutrient>) -> Unit,
    onDismiss: () -> Unit
) {
    val normalizedSelection = remember(selected) { HomeTopNutrient.normalized(selected) }
    val selectionLimit = 4
    var draft by remember(selected) {
        mutableStateOf(normalizedSelection.take(selectionLimit))
    }

    fun toggle(nutrient: HomeTopNutrient) {
        draft = if (nutrient in draft) {
            if (draft.size <= 1) draft else draft - nutrient
        } else {
            // iOS swaps out the last when full (removeLast + append) rather than ignoring.
            if (draft.size >= selectionLimit) draft.dropLast(1) + nutrient else draft + nutrient
        }
    }

    NutrientPickerDialog(
        title = stringResource(R.string.home_nutrients),
        hint = stringResource(
            if (waterTrackingEnabled) R.string.home_nutrients_pick_three_water
            else R.string.home_nutrients_pick_four
        ),
        draft = draft,
        showsFixedWater = waterTrackingEnabled,
        onToggle = ::toggle,
        canSave = draft.size in 1..selectionLimit,
        onSave = { onSave(HomeTopNutrient.normalized(draft)) },
        onDismiss = onDismiss
    )
}

/** What the Nutrients widget lists. When it is full, the other nutrients can't be tapped. */
@Composable
private fun WidgetNutrientPickerDialog(
    selected: List<HomeTopNutrient>,
    onSave: (List<HomeTopNutrient>) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(selected) { mutableStateOf(selected) }
    val isFull = draft.size >= HomeTopNutrient.WIDGET_LIMIT

    NutrientPickerDialog(
        title = stringResource(R.string.nutrients_widget),
        hint = stringResource(R.string.nutrients_widget_pick),
        footer = stringResource(R.string.nutrients_widget_footer),
        draft = draft,
        isEnabled = { it in draft || !isFull },
        onToggle = { nutrient ->
            draft = when {
                nutrient !in draft -> if (isFull) draft else draft + nutrient
                draft.size > 1 -> draft - nutrient
                else -> draft
            }
        },
        canSave = draft.isNotEmpty(),
        onSave = { onSave(draft) },
        onDismiss = onDismiss
    )
}

@Composable
private fun NutrientPickerDialog(
    title: String,
    hint: String,
    draft: List<HomeTopNutrient>,
    onToggle: (HomeTopNutrient) -> Unit,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    footer: String? = null,
    isEnabled: (HomeTopNutrient) -> Boolean = { true },
    showsFixedWater: Boolean = false
) {
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(hint, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp).weight(1f, fill = false).testTag("nutrition.picker.options"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showsFixedWater) {
                item(key = "fixed-water") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppLayout.FieldCorner))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.WaterDrop,
                            contentDescription = null,
                            tint = AppMeaning.Water,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.water), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                stringResource(R.string.home_nutrients_water_fixed_short),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            HomeTopNutrient.sections.forEach { (group, nutrients) ->
                item(key = group?.name ?: "macros") {
                    AppSectionTitle(
                        stringResource(group?.titleRes ?: R.string.nutrition_section_macros),
                        Modifier.padding(start = 14.dp, top = 8.dp)
                    )
                }
                items(nutrients, key = { it.name }) { nutrient ->
                    PickerRow(
                        nutrient, checked = nutrient in draft, enabled = isEnabled(nutrient), onToggle = { onToggle(nutrient) }
                    )
                }
            }
        }
        if (footer != null) {
            Text(footer, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            modifier = Modifier.testTag("nutrition.picker.actions"),
            onPrimary = {
                onSave()
                onDismiss()
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss,
            primaryEnabled = canSave
        )
    }
}

@Composable
private fun PickerRow(nutrient: HomeTopNutrient, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(AppLayout.FieldCorner))
            .background(
                if (checked) AppColors.Calorie.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
            )
            .testTag("nutrition.picker.${nutrient.name}")
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (checked) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = AppColors.OnCalorie,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(nutrient.displayNameRes), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(
                stringResource(nutrient.unitRes),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Supplements are only listed when eaten or aimed for, and biotin and iodine when a food has them. */
internal fun FoodNutrient.isListed(foods: List<MealMicronutrientSnapshot>, goals: OptionalNutrientGoals): Boolean = when {
    group == NutrientGroup.SUPPLEMENTS -> foods.any { (it[this] ?: 0.0) > 0 } || goal?.let { goals.valueFor(it) > 0 } == true
    isRarelyKnown -> foods.any { it[this] != null }
    else -> true
}

/** [amount] null: foods were logged, but none of them says how much it has. */
@Composable
private fun NutrientRow(nutrient: FoodNutrient, amount: Double?, goal: OptionalNutrient?, goals: OptionalNutrientGoals) {
    DetailRow(
        stringResource(nutrient.displayNameRes),
        amount?.let { nutrient.amountText(it) } ?: UNKNOWN_AMOUNT,
        stringResource(nutrient.unitRes),
        goal = goal?.let { it.goalText(goals.valueFor(it)) },
        progress = goal?.let { fraction(amount ?: 0.0, goals.goalFor(it)) },
        color = nutrientColor(nutrient)
    )
}

/** A nutrient, how much of it, and a bar toward its goal. The amount moves below a long name. */
@Composable
private fun DetailRow(
    label: String,
    value: String,
    unit: String,
    goal: String? = null,
    /** How far toward the goal, 0–1 or more; shows a slanted bar under the row. */
    progress: Float? = null,
    icon: ImageVector? = null,
    color: Color = AppColors.Calorie
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) AppIconTile(icon, color = color)
        Column(Modifier.weight(1f)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontSize = 17.sp, modifier = Modifier.alignByBaseline().padding(end = 12.dp))
                Amount(value, if (goal != null) "/ $goal $unit" else unit, Modifier.alignByBaseline())
            }
            if (progress != null) SlantedSegmentBar(
                progress, listOf(color), Modifier.padding(top = 7.dp),
                height = 6.dp, count = 20, gap = 2.dp, track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
            )
        }
    }
}

@Composable
private fun Amount(value: String, rest: String, modifier: Modifier = Modifier) {
    val restStyle = SpanStyle(
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Normal
    )
    Text(
        buildAnnotatedString {
            // Nobody knows: a quiet dash.
            if (value == UNKNOWN_AMOUNT) withStyle(restStyle.copy(fontSize = 17.sp)) { append(value) } else append(value)
            withStyle(restStyle) { append(" $rest") }
        },
        modifier = modifier,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

/** Nil without a goal, so the row shows no bar. */
private fun fraction(value: Double, goal: Number): Float? =
    goal.toDouble().takeIf { it > 0 }?.let { (value / it).toFloat() }

/** Daily amino acid estimate with its WHO/FAO/UNU reference (#491), never shown as a goal. */
@Composable
private fun AminoAcidDetailRow(label: String, grams: Double?, referenceGrams: Double?, referenceLabelRes: Int) {
    val gramUnit = stringResource(R.string.unit_g)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 17.sp)
            if (referenceGrams != null) {
                Text(
                    stringResource(
                        referenceLabelRes,
                        "${AminoAcidEstimates.formattedGrams(referenceGrams)} $gramUnit"
                    ),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Amount(grams?.let(AminoAcidEstimates::formattedGrams) ?: stringResource(R.string.nutrition_em_dash), gramUnit)
    }
}

@Composable
private fun Hairline() = HorizontalDivider(
    Modifier.padding(start = 14.dp),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
)
