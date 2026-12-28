package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.ServingAmountExpression
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.SumRule
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import kotlinx.coroutines.delay

// ── Dialogs (unchanged styling polish) ──────────────────────────────

@Composable
internal fun TextInputDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit, examples: List<String>? = null, initialText: String = "", onEdit: (String) -> Unit = {}) {
    // Keep the input composable stable so rotating placeholder examples do not drop IME focus.
    val placeholders = examples?.takeIf { it.isNotEmpty() } ?: listOf(
        stringResource(R.string.text_input_placeholder_1),
        stringResource(R.string.text_input_placeholder_2),
        stringResource(R.string.text_input_placeholder_3),
        stringResource(R.string.text_input_placeholder_4)
    )
    var input by rememberSaveable { mutableStateOf(initialText) }
    var placeholderIdx by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(2000)
            if (input.isEmpty()) placeholderIdx = (placeholderIdx + 1) % placeholders.size
        }
    }
    FudGlassDialog(onDismissRequest = onDismiss) {
        FudGlassTextField(
            value = input,
            onValueChange = { input = it; onEdit(it) },
            placeholder = placeholders[placeholderIdx],
            singleLine = false,
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("food.description")
        )
        FudGlassPrimaryButton(
            text = stringResource(R.string.action_analyze),
            onClick = { if (input.isNotBlank()) onSubmit(input.trim()) },
            enabled = input.isNotBlank()
        )
        SheetCancelButton(onDismiss, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ManualEntryDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, fiber: Double?, mealType: MealType) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var calories by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var fiber by rememberSaveable { mutableStateOf("") }
    var mealType by rememberSaveable { mutableStateOf(MealType.currentMeal) }
    var isSubmitting by remember { mutableStateOf(false) }
    val submissionGate = remember { FoodSubmissionGate() }
    // Calories are typed in the energy unit in use and stored as kcal.
    val energyUnit = LocalEnergyUnit.current

    val calculator = remember { CalculatorState() }
    val canSave = name.isNotBlank() && calories.toIntOrNull() != null && !isSubmitting && !calculator.hasUnfinishedSum

    FudGlassDialog(onDismissRequest = onDismiss, modifier = Modifier.safeDrawingPadding(), properties = AboveKeyboardDialog) {
                ListenForKeyboard()
                // With the keyboard and the keys for sums there isn't room for everything on a small
                // screen: the fields scroll and Save stays.
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AppSectionTitle(stringResource(R.string.manual_title))

                    FudGlassTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = stringResource(R.string.manual_name_placeholder),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("manual.name")
                    )

                    val caloriesLabel = stringResource(if (energyUnit == EnergyUnit.KJ) R.string.home_kilojoules else R.string.manual_calories)
                    val proteinLabel = stringResource(R.string.manual_protein)
                    val carbsLabel = stringResource(R.string.manual_carbs)
                    val fatLabel = stringResource(R.string.manual_fat)
                    val fiberLabel = "${stringResource(R.string.sheet_micro_fiber)} (${stringResource(R.string.unit_g)})"
                    // As tall as the taller of the two, when a name takes two lines.
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberField(caloriesLabel, calories, { calories = it }, calculator, Modifier.weight(1f).fillMaxHeight().testTag("manual.calories"), decimal = false)
                        NumberField(proteinLabel, protein, { protein = it }, calculator, Modifier.weight(1f).fillMaxHeight())
                    }
                    ManualCalculatorRow(calculator, caloriesLabel, proteinLabel)
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumberField(carbsLabel, carbs, { carbs = it }, calculator, Modifier.weight(1f).fillMaxHeight())
                        NumberField(fatLabel, fat, { fat = it }, calculator, Modifier.weight(1f).fillMaxHeight())
                    }
                    ManualCalculatorRow(calculator, carbsLabel, fatLabel)
                    NumberField(fiberLabel, fiber, { fiber = it }, calculator, Modifier.fillMaxWidth())
                    ManualCalculatorRow(calculator, fiberLabel)

                    Box(Modifier.clip(SheetFieldShape).background(sheetFill)) {
                        SheetMealTypeRow(mealType) { mealType = it }
                    }
                }

                FudGlassPrimaryButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        if (!submissionGate.tryBegin()) return@FudGlassPrimaryButton
                        isSubmitting = true
                        onSave(
                            name.trim(),
                            energyUnit.parseToKcal(calories) ?: 0,
                            ServingUnitOption.parseQuantity(protein) ?: 0.0,
                            ServingUnitOption.parseQuantity(carbs) ?: 0.0,
                            ServingUnitOption.parseQuantity(fat) ?: 0.0,
                            parseOptionalManualNutritionValue(fiber),
                            mealType
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth().testTag("manual.save")
                )
                SheetCancelButton(onDismiss, Modifier.fillMaxWidth())
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    calculator: CalculatorState,
    modifier: Modifier = Modifier,
    decimal: Boolean = true
) {
    val box = rememberSumBox(
        label = label,
        value = value,
        rule = if (decimal) SumRule.manualAmount else SumRule.energy,
        calculator = calculator,
        filter = if (decimal) ::filterDecimalInput else ::filterWholeInput,
        onEdit = onValueChange
    )
    FudGlassTextField(
        value = box.draft,
        onValueChange = box::type,
        placeholder = label,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        keyboardActions = box.keyboardActions,
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        ).forSums(),
        modifier = modifier.sumBox(box, calculator)
    )
}

/** The keys for sums, below the line of fields that has the cursor. */
@Composable
private fun ManualCalculatorRow(calculator: CalculatorState, vararg fields: String) {
    if (calculator.box?.label in fields) SheetCalculatorRow(calculator)
}

internal fun filterDecimalInput(value: String): String =
    value.filter { it.isDigit() || it == '.' || it == ',' || ServingAmountExpression.isOperator(it) }

/** Whole numbers, and decimals only within a sum such as "250×1.5". */
internal fun filterWholeInput(value: String): String =
    if (value.any(ServingAmountExpression::isOperator)) filterDecimalInput(value) else value.filter(Char::isDigit)

internal fun parseOptionalManualNutritionValue(value: String): Double? =
    ServingUnitOption.parseQuantity(value)?.takeIf { it >= 0 }
