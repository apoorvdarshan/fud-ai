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
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.SupplementalNutrient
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
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.components.homeNumber
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber

/** The day's nutrients in full, opened from View More on Home. Mirrors iOS `NutritionDetailView`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionDetailSheet(
    entries: List<FoodEntry>,
    profile: UserProfile?,
    homeTopNutrients: List<HomeTopNutrient>,
    optionalGoals: OptionalNutrientGoals,
    waterTrackingEnabled: Boolean,
    /** Null on a planned day: only food can be planned. */
    waterCurrentMl: Int?,
    waterGoalMl: Int,
    waterUnit: WaterUnit,
    aminoAcidsEnabled: Boolean = false,
    onHomeTopNutrientsChange: (List<HomeTopNutrient>) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showHomeCardsPicker by remember { mutableStateOf(false) }
    val calories = entries.sumOf { it.calories }
    val protein = entries.sumOf { it.protein }
    val carbs = entries.sumOf { it.carbs }
    val fat = entries.sumOf { it.fat }
    val sugar = entries.sumOf { it.sugar ?: 0.0 }
    val addedSugar = entries.sumOf { it.addedSugar ?: 0.0 }
    val fiber = entries.sumOf { it.fiber ?: 0.0 }
    val satFat = entries.sumOf { it.saturatedFat ?: 0.0 }
    val monoFat = entries.sumOf { it.monounsaturatedFat ?: 0.0 }
    val polyFat = entries.sumOf { it.polyunsaturatedFat ?: 0.0 }
    val cholesterol = entries.sumOf { it.cholesterol ?: 0.0 }
    val caffeine = entries.sumOf { it.caffeine ?: 0.0 }
    val supplementalNutrients = SupplementalNutrient.values().associateWith { nutrient ->
        entries.sumOf { it.supplementalNutrients[nutrient.storageKey] ?: 0.0 }
    }
    val sodium = entries.sumOf { it.sodium ?: 0.0 }
    val potassium = entries.sumOf { it.potassium ?: 0.0 }
    val transFat = entries.sumOf { it.transFat ?: 0.0 }
    val calcium = entries.sumOf { it.calcium ?: 0.0 }
    val iron = entries.sumOf { it.iron ?: 0.0 }
    val magnesium = entries.sumOf { it.magnesium ?: 0.0 }
    val zinc = entries.sumOf { it.zinc ?: 0.0 }
    val vitaminA = entries.sumOf { it.vitaminA ?: 0.0 }
    val vitaminC = entries.sumOf { it.vitaminC ?: 0.0 }
    val vitaminD = entries.sumOf { it.vitaminD ?: 0.0 }
    val vitaminB12 = entries.sumOf { it.vitaminB12 ?: 0.0 }
    val vitaminE = entries.sumOf { it.vitaminE ?: 0.0 }
    val vitaminK = entries.sumOf { it.vitaminK ?: 0.0 }
    val folate = entries.sumOf { it.folate ?: 0.0 }
    val omega3 = entries.sumOf { it.omega3 ?: 0.0 }
    val aminoAcidTotals = AminoAcidEstimates.dailyTotals(entries)

    fun fmt(v: Double): String = if (v == 0.0) "—" else homeNumber(v)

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
                    HomeCardsRow(
                        selected = homeTopNutrients,
                        waterTrackingEnabled = waterTrackingEnabled,
                        onClick = { showHomeCardsPicker = true }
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
                    DetailRow(stringResource(R.string.nutrition_label_protein), homeNumber(protein), stringResource(R.string.unit_g), goal = (profile?.effectiveProtein ?: 150).formattedWholeNumber(), progress = fraction(protein, profile?.effectiveProtein ?: 150))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_carbs), homeNumber(carbs), stringResource(R.string.unit_g), goal = (profile?.effectiveCarbs ?: 220).formattedWholeNumber(), progress = fraction(carbs, profile?.effectiveCarbs ?: 220))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_fat), homeNumber(fat), stringResource(R.string.unit_g), goal = (profile?.effectiveFat ?: 70).formattedWholeNumber(), progress = fraction(fat, profile?.effectiveFat ?: 70))
                }
            }

            item { SectionHeader(stringResource(R.string.nutrition_section_detailed)) }
            item {
                Card {
                    DetailRow(stringResource(R.string.nutrition_label_sugar), fmt(sugar), stringResource(R.string.unit_g), goal = optionalGoals.sugar.formattedWholeNumber(), progress = fraction(sugar, optionalGoals.sugar))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_added_sugar), fmt(addedSugar), stringResource(R.string.unit_g), goal = optionalGoals.addedSugar.formattedWholeNumber(), progress = fraction(addedSugar, optionalGoals.addedSugar))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_fiber), fmt(fiber), stringResource(R.string.unit_g), goal = optionalGoals.fiber.formattedWholeNumber(), progress = fraction(fiber, optionalGoals.fiber))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_saturated_fat), fmt(satFat), stringResource(R.string.unit_g), goal = optionalGoals.saturatedFat.formattedWholeNumber(), progress = fraction(satFat, optionalGoals.saturatedFat))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_mono_fat), fmt(monoFat), stringResource(R.string.unit_g))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_poly_fat), fmt(polyFat), stringResource(R.string.unit_g))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_cholesterol), fmt(cholesterol), stringResource(R.string.unit_mg), goal = optionalGoals.cholesterol.formattedWholeNumber(), progress = fraction(cholesterol, optionalGoals.cholesterol))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_caffeine), fmt(caffeine), stringResource(R.string.unit_mg), goal = optionalGoals.caffeine.formattedWholeNumber(), progress = fraction(caffeine, optionalGoals.caffeine))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_sodium), fmt(sodium), stringResource(R.string.unit_mg), goal = optionalGoals.sodium.formattedWholeNumber(), progress = fraction(sodium, optionalGoals.sodium))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_potassium), fmt(potassium), stringResource(R.string.unit_mg), goal = optionalGoals.potassium.formattedWholeNumber(), progress = fraction(potassium, optionalGoals.potassium))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_trans_fat), fmt(transFat), stringResource(R.string.unit_g), goal = optionalGoals.transFat.formattedWholeNumber(), progress = fraction(transFat, optionalGoals.transFat))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_calcium), fmt(calcium), stringResource(R.string.unit_mg), goal = optionalGoals.calcium.formattedWholeNumber(), progress = fraction(calcium, optionalGoals.calcium))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_iron), fmt(iron), stringResource(R.string.unit_mg), goal = optionalGoals.iron.formattedWholeNumber(), progress = fraction(iron, optionalGoals.iron))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_magnesium), fmt(magnesium), stringResource(R.string.unit_mg), goal = optionalGoals.magnesium.formattedWholeNumber(), progress = fraction(magnesium, optionalGoals.magnesium))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_zinc), fmt(zinc), stringResource(R.string.unit_mg), goal = optionalGoals.zinc.formattedWholeNumber(), progress = fraction(zinc, optionalGoals.zinc))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_a), fmt(vitaminA), stringResource(R.string.unit_mcg), goal = optionalGoals.vitaminA.formattedWholeNumber(), progress = fraction(vitaminA, optionalGoals.vitaminA))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_c), fmt(vitaminC), stringResource(R.string.unit_mg), goal = optionalGoals.vitaminC.formattedWholeNumber(), progress = fraction(vitaminC, optionalGoals.vitaminC))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_d), fmt(vitaminD), stringResource(R.string.unit_mcg), goal = optionalGoals.vitaminD.formattedWholeNumber(), progress = fraction(vitaminD, optionalGoals.vitaminD))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_b12), fmt(vitaminB12), stringResource(R.string.unit_mcg), goal = optionalGoals.vitaminB12.formattedWholeNumber(), progress = fraction(vitaminB12, optionalGoals.vitaminB12))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_e), fmt(vitaminE), stringResource(R.string.unit_mg), goal = optionalGoals.vitaminE.formattedWholeNumber(), progress = fraction(vitaminE, optionalGoals.vitaminE))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_vitamin_k), fmt(vitaminK), stringResource(R.string.unit_mcg), goal = optionalGoals.vitaminK.formattedWholeNumber(), progress = fraction(vitaminK, optionalGoals.vitaminK))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_folate), fmt(folate), stringResource(R.string.unit_mcg), goal = optionalGoals.folate.formattedWholeNumber(), progress = fraction(folate, optionalGoals.folate))
                    Hairline()
                    DetailRow(stringResource(R.string.nutrition_label_omega3), fmt(omega3), stringResource(R.string.unit_g), goal = optionalGoals.omega3.formattedWholeNumber(), progress = fraction(omega3, optionalGoals.omega3))
                    SupplementalNutrient.values().forEach { nutrient ->
                        Hairline()
                        DetailRow(
                            stringResource(nutrient.displayNameRes),
                            fmt(supplementalNutrients[nutrient] ?: 0.0),
                            stringResource(R.string.unit_g),
                            goal = optionalGoals.valueFor(nutrient.optionalNutrient).formattedWholeNumber(),
                            progress = fraction(supplementalNutrients[nutrient] ?: 0.0, optionalGoals.valueFor(nutrient.optionalNutrient))
                        )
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
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = AppCard(padding = PaddingValues(0.dp), content = content)

@Composable
private fun SectionHeader(title: String) = AppSectionTitle(title, Modifier.padding(start = 14.dp, top = 12.dp))

@Composable
private fun HomeCardsRow(
    selected: List<HomeTopNutrient>,
    waterTrackingEnabled: Boolean,
    onClick: () -> Unit
) {
    val names = selected.take(4).map { stringResource(it.displayNameRes) } +
        listOfNotNull(if (waterTrackingEnabled) stringResource(R.string.water) else null)
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("nutrition.homeCards")
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIconTile(Icons.Filled.GridView)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.home_nutrient_cards), fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(
                names.joinToString(", "),
                modifier = Modifier.testTag("nutrition.homeCards.summary"),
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

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.home_nutrients), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            stringResource(
                if (waterTrackingEnabled) R.string.home_nutrients_pick_three_water
                else R.string.home_nutrients_pick_four
            ),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp).weight(1f, fill = false).testTag("nutrition.picker.options"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (waterTrackingEnabled) {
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
            items(HomeTopNutrient.values().toList(), key = { it.name }) { nutrient ->
                val checked = nutrient in draft
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppLayout.FieldCorner))
                        .background(
                            if (checked) AppColors.Calorie.copy(alpha = 0.1f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                        )
                        .testTag("nutrition.picker.${nutrient.name}")
                        .toggleable(value = checked, role = Role.Checkbox) { toggle(nutrient) }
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
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            modifier = Modifier.testTag("nutrition.picker.actions"),
            onPrimary = {
                onSave(HomeTopNutrient.normalized(draft))
                onDismiss()
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss,
            primaryEnabled = draft.size in 1..selectionLimit
        )
    }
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
            // Nothing logged: a quiet dash.
            if (value == "—") withStyle(restStyle.copy(fontSize = 17.sp)) { append(value) } else append(value)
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
