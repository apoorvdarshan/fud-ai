package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AminoAcid
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.LabelNutrient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.NutrientAmount
import com.apoorvdarshan.calorietracker.models.NutrientGroup
import com.apoorvdarshan.calorietracker.models.SumRule
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import com.apoorvdarshan.calorietracker.models.nutrientUnitRes
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import com.apoorvdarshan.calorietracker.services.ai.MissingNutrients
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What lists show when nobody knows how much of a nutrient there is. A known 0 is "0". */
internal const val UNKNOWN_AMOUNT = "—"

@Composable
internal fun LabelNutrient.unitText(): String = nutrientUnitRes(unit)?.let { stringResource(it) } ?: unit

/** True when the food has some of a supplement, so their group starts open. */
internal val MealMicronutrientSnapshot.hasSupplements: Boolean
    get() = NutrientGroup.SUPPLEMENTS.nutrients.any { (this[it] ?: 0.0) > 0 }

/**
 * "More Nutrition" on the review and edit screens: each nutrient under its heading, what else the
 * label prints, and [aminoAcids]. [nutrients] are [scale] times what the food keeps; [onEdit] gets
 * the change to make to what it keeps. An emptied field is unknown, not 0.
 */
@Composable
internal fun FoodNutrientsCard(
    nutrients: MealMicronutrientSnapshot,
    scale: Double,
    expanded: Boolean,
    onToggle: () -> Unit,
    supplementsExpanded: Boolean,
    onToggleSupplements: () -> Unit,
    aminoAcids: List<AminoAcid>,
    unlocked: Boolean,
    calculator: CalculatorState,
    /** Set where the screen has no other lock for the numbers. */
    onToggleLock: (() -> Unit)? = null,
    onEdit: (MealMicronutrientSnapshot.() -> MealMicronutrientSnapshot) -> Unit
) = SheetDisclosureCard(stringResource(R.string.sheet_more_nutrition), expanded, onToggle) {
    fun kept(shown: Double): Double = if (scale > 0) shown / scale else shown

    if (onToggleLock != null) {
        SheetActionRow(
            stringResource(if (unlocked) R.string.nutrition_lock_editing else R.string.nutrition_unlock_editing),
            if (unlocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
            onClick = onToggleLock
        )
        SheetHairline()
    }
    NutrientGroup.entries.forEach { group ->
        val isSupplements = group == NutrientGroup.SUPPLEMENTS
        if (group.ordinal > 0) SheetHairline()
        if (isSupplements) {
            SheetDisclosureRow(stringResource(group.titleRes), supplementsExpanded, onToggleSupplements)
        } else {
            SheetGroupTitle(stringResource(group.titleRes))
        }
        if (!isSupplements || supplementsExpanded) {
            group.nutrients.forEachIndexed { index, nutrient ->
                if (index > 0 || isSupplements) SheetHairline()
                SheetNutritionRow(
                    label = stringResource(nutrient.displayNameRes),
                    value = rowText(nutrients[nutrient], unlocked),
                    unit = stringResource(nutrient.unitRes),
                    unlocked = unlocked,
                    estimated = nutrients.isEstimated(nutrient),
                    rule = SumRule.nutrient(nutrient::rounded),
                    calculator = calculator,
                    onEdit = { text ->
                        val amount = NutrientAmount.parse(text)?.let { kept(nutrient.rounded(it)) }
                        onEdit { edited(nutrient, amount) }
                    }
                )
            }
        }
    }

    val labelExtras = LabelNutrient.totals(listOf(nutrients.supplementalNutrients))
    if (labelExtras.isNotEmpty()) {
        SheetHairline()
        SheetGroupTitle(stringResource(R.string.nutrition_section_label_extras))
        labelExtras.forEachIndexed { index, (nutrient, amount) ->
            if (index > 0) SheetHairline()
            SheetNutritionRow(nutrient.name, NutrientAmount.text(amount), nutrient.unitText())
        }
    }

    if (aminoAcids.isNotEmpty()) {
        SheetHairline()
        SheetAminoAcidHeader()
        aminoAcids.forEach { aminoAcid ->
            SheetHairline()
            SheetNutritionRow(
                label = stringResource(aminoAcid.displayNameRes),
                value = rowText(nutrients.supplementalNutrients[aminoAcid.storageKey], unlocked),
                unit = stringResource(R.string.unit_g),
                unlocked = unlocked,
                rule = SumRule.nutrient { SupplementalNutrients.rounded(aminoAcid.storageKey, it) },
                calculator = calculator,
                onEdit = { text ->
                    val grams = NutrientAmount.parse(text)
                        ?.let { kept(SupplementalNutrients.rounded(aminoAcid.storageKey, it)) }
                    onEdit { edited(aminoAcid, grams) }
                }
            )
        }
    }
}

/** An amount in a row, which is a text field while [unlocked]. Whole amounts are "2", not "2.0". */
internal fun rowText(amount: Double?, unlocked: Boolean): String = when {
    amount == null -> if (unlocked) "" else UNKNOWN_AMOUNT
    unlocked -> NutrientAmount.editText(amount)
    else -> NutrientAmount.text(amount)
}

/**
 * "Estimate Missing Nutrients" for one food. The answer is only taken while its screen is open and
 * shows the same food: [cancel] drops it.
 */
@Stable
internal class NutrientEstimation(
    private val scope: CoroutineScope,
    private val request: suspend (MissingNutrients) -> Map<FoodNutrient, Double>,
    /** What to tell the user; null when another screen, such as the plans, already does. */
    private val explain: (Exception) -> String?
) {
    var isRunning by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var job: Job? = null

    fun start(food: MissingNutrients, onEstimated: (Map<FoodNutrient, Double>) -> Unit) {
        if (isRunning) return
        isRunning = true
        error = null
        job = scope.launch {
            try {
                onEstimated(request(food))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = explain(e)
            } finally {
                isRunning = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** Another [food] gets a new one, which drops the answer for the last. */
@Composable
internal fun rememberNutrientEstimation(food: Any, container: AppContainer): NutrientEstimation {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val estimation = remember(food) {
        NutrientEstimation(scope, container.foodAnalysis::estimateMissingNutrients) { error ->
            when {
                container.hostedUi.handle(error) -> null
                // Trying again doesn't help here, so say what does. No way out of the page: that
                // would lose the food on it.
                error is AiError && (error.kind == AiErrorKind.NO_KEY || error.kind.isLimit) -> error.userMessage(context)
                else -> resources.getString(R.string.nutrition_estimate_failed)
            }
        }
    }
    DisposableEffect(estimation) { onDispose { estimation.cancel() } }
    return estimation
}

/**
 * Row keys for the button and the nutrients under it. The button comes and goes as amounts are typed
 * and emptied; without keys the field being typed in would lose the cursor each time.
 */
internal const val ESTIMATE_ROW = "estimateNutrients"
internal const val NUTRIENTS_ROW = "nutrients"

/** The button with what it does and, after a failed try, what went wrong. */
@Composable
internal fun EstimateNutrientsButton(estimation: NutrientEstimation, container: AppContainer, onClick: () -> Unit) {
    val accessMode by container.prefs.aiAccessMode.collectAsState(initial = null)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetPillCard {
            SheetRow(
                Modifier
                    .testTag("food.estimateNutrients")
                    .clickable(enabled = !estimation.isRunning, role = Role.Button, onClick = onClick)
            ) {
                if (estimation.isRunning) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = AppColors.Calorie, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AppColors.Calorie)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(
                        if (estimation.isRunning) R.string.nutrition_estimating else R.string.nutrition_estimate_missing
                    ),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (estimation.isRunning) sheetGrey else AppColors.Calorie
                )
            }
        }
        estimation.error?.let {
            Text(
                it,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = AppLayout.CardPadding).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Text(
            listOfNotNull(
                stringResource(R.string.nutrition_estimate_caption),
                if (accessMode == AiAccessMode.HOSTED) stringResource(R.string.nutrition_estimate_uses_scan) else null
            ).joinToString(" "),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = sheetGrey,
            modifier = Modifier.padding(horizontal = AppLayout.CardPadding)
        )
    }
}
