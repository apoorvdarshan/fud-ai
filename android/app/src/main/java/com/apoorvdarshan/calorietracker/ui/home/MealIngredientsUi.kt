package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.IngredientPortion
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.RecipeServings
import com.apoorvdarshan.calorietracker.models.referenceFoodKeptFrom
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.components.rememberFoodThumbnail
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.gramsText
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
internal data class IngredientEditorTarget(
    val index: Int?,
    val ingredient: MealIngredient
)

@Composable
internal fun MealIngredientsCard(
    ingredients: List<MealIngredient>,
    onEdit: (Int) -> Unit,
    onAdd: () -> Unit = {},
    addMenu: (@Composable () -> Unit)? = null,
    imageStore: FoodImageStore? = null,
    /** "Servings in recipe" value; null hides the row (#458). */
    recipeServings: Int? = null,
    onRecipeServingsChange: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val store = imageStore ?: remember(context) {
        (context.applicationContext as FudAIApp).container.imageStore
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetPillCard {
            if (ingredients.isEmpty()) {
                Text(
                    stringResource(R.string.ingredients_empty),
                    color = sheetGrey,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            } else {
                // The picture column is there only when at least one ingredient has a picture.
                val showsPictures = ingredients.any { it.imageFilename != null || it.emoji != null }
                ingredients.forEachIndexed { index, ingredient ->
                    if (index > 0) SheetHairline()
                    SheetRow(onClick = { onEdit(index) }) {
                        if (showsPictures) {
                            IngredientPicture(ingredient, store)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    ingredient.name,
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f).alignByBaseline()
                                )
                                Text(
                                    energyText(ingredient.calories),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    listOf(
                                        gramsText(ingredient.grams),
                                        "${stringResource(R.string.macro_abbrev_protein)} ${gramsText(ingredient.protein)}",
                                        "${stringResource(R.string.macro_abbrev_carbs)} ${gramsText(ingredient.carbs)}",
                                        "${stringResource(R.string.macro_abbrev_fat)} ${gramsText(ingredient.fat)}"
                                    ).joinToString(" · "),
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = sheetGrey,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ingredient.referenceFood != null) UsdaReferenceMark()
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                            modifier = Modifier.padding(start = 6.dp).size(20.dp)
                        )
                    }
                }
            }
            SheetHairline()
            if (addMenu != null) {
                addMenu()
            } else {
                MealIngredientsAddRow(onClick = onAdd)
            }
            if (recipeServings != null) {
                SheetHairline()
                RecipeServingsRow(recipeServings, onRecipeServingsChange)
            }
        }
        if (ingredients.any { it.referenceFood != null }) {
            UsdaReferenceCaption(stringResource(R.string.usda_reference_ingredients_caption))
        }
    }
}

@Composable
private fun IngredientPicture(ingredient: MealIngredient, store: FoodImageStore) {
    val photo = rememberFoodThumbnail(store, ingredient.imageFilename)
    Box(Modifier.size(40.dp).clip(SheetFieldShape).background(sheetFill), contentAlignment = Alignment.Center) {
        when {
            photo != null -> Image(
                photo.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            ingredient.emoji != null -> Text(ingredient.emoji, fontSize = 22.sp)
            else -> Icon(Icons.Filled.Restaurant, contentDescription = null, tint = sheetGrey, modifier = Modifier.size(20.dp))
        }
    }
}

/** The quiet "USDA" mark on an ingredient whose calories and macros come from USDA values (#762). */
@Composable
private fun UsdaReferenceMark() {
    val description = stringResource(R.string.usda_reference_mark_description)
    Text(
        stringResource(R.string.usda_reference_mark),
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = sheetGrey,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .background(sheetFill, CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .semantics { contentDescription = description }
    )
}

/** One caption line under a review card that explains where USDA values came from (#762). */
@Composable
internal fun UsdaReferenceCaption(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = sheetGrey,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
internal fun RecipeServingsRow(servings: Int, onChange: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.recipe_servings_title),
                fontSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            RecipeServingsStepButton(
                icon = Icons.Filled.Remove,
                contentDescription = stringResource(R.string.cd_recipe_servings_fewer),
                enabled = servings > RecipeServings.MIN,
                onClick = { onChange(servings - 1) }
            )
            // A polite live region, so TalkBack reads the new count after - or +.
            Text(
                servings.toString(),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            RecipeServingsStepButton(
                icon = Icons.Filled.Add,
                contentDescription = stringResource(R.string.cd_recipe_servings_more),
                enabled = servings < RecipeServings.MAX,
                onClick = { onChange(servings + 1) }
            )
        }
        Text(
            stringResource(R.string.recipe_servings_footer),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = sheetGrey
        )
    }
}

/** A real button with a 48dp touch target, so TalkBack and switch access treat it as one. */
@Composable
private fun RecipeServingsStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = AppColors.Calorie,
            disabledContentColor = AppColors.Calorie.copy(alpha = 0.35f)
        )
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

@Composable
internal fun MealIngredientsAddRow(onClick: () -> Unit) {
    SheetRow(onClick = onClick) {
        Icon(Icons.Filled.AddCircle, contentDescription = null, tint = AppColors.Calorie)
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.ingredients_add),
            fontSize = 16.sp,
            color = AppColors.Calorie,
            fontWeight = FontWeight.SemiBold
        )
    }
}

internal val IngredientPortionSaver = listSaver<IngredientPortion, Double>(
    save = { listOf(it.grams, it.calories, it.protein, it.carbs, it.fat) },
    restore = { IngredientPortion(it[0], it[1], it[2], it[3], it[4]) }
)

@Composable
internal fun MealIngredientEditorDialog(
    target: IngredientEditorTarget,
    onSave: (MealIngredient) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    // Calories here (text and base) are in the energy unit in use; save converts to kcal.
    val energyUnit = LocalEnergyUnit.current
    var name by rememberSaveable(target) { mutableStateOf(target.ingredient.name) }
    var grams by rememberSaveable(target) { mutableStateOf(MacroValueFormatter.string(target.ingredient.grams)) }
    var calories by rememberSaveable(target) { mutableStateOf(energyUnit.displayValue(target.ingredient.calories).toString()) }
    var protein by rememberSaveable(target) { mutableStateOf(MacroValueFormatter.string(target.ingredient.protein)) }
    var carbs by rememberSaveable(target) { mutableStateOf(MacroValueFormatter.string(target.ingredient.carbs)) }
    var fat by rememberSaveable(target) { mutableStateOf(MacroValueFormatter.string(target.ingredient.fat)) }
    var nutritionBase by rememberSaveable(target, stateSaver = IngredientPortionSaver) { mutableStateOf(IngredientPortion(
        target.ingredient.grams, energyUnit.displayAmount(target.ingredient.calories.toDouble()),
        target.ingredient.protein, target.ingredient.carbs, target.ingredient.fat
    )) }
    fun number(text: String) = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    fun rebaseNutrition() {
        val weight = number(grams)?.takeIf { it > 0 } ?: return
        nutritionBase = IngredientPortion(weight, number(calories) ?: return,
            number(protein) ?: return, number(carbs) ?: return, number(fat) ?: return)
    }
    fun changeWeight(text: String) {
        grams = text
        val weight = number(text) ?: return
        val scaled = nutritionBase.resized(weight) ?: return
        calories = scaled.calories.roundToInt().toString()
        protein = MacroValueFormatter.string(scaled.protein)
        carbs = MacroValueFormatter.string(scaled.carbs)
        fat = MacroValueFormatter.string(scaled.fat)
    }
    val parsed = name.trim().takeIf { it.isNotEmpty() }?.let { validName ->
        val parsedGrams = number(grams)?.takeIf { it > 0 && nutritionBase.resized(it) != null } ?: return@let null
        val parsedCalories = number(calories)?.takeIf { it < Int.MAX_VALUE.toDouble() } ?: return@let null
        val parsedProtein = number(protein) ?: return@let null
        val parsedCarbs = number(carbs) ?: return@let null
        val parsedFat = number(fat) ?: return@let null
        target.ingredient.copy(
            name = validName,
            grams = parsedGrams,
            calories = energyUnit.toKcal(parsedCalories),
            protein = parsedProtein,
            carbs = parsedCarbs,
            fat = parsedFat
        ).let { edited ->
            // Only a weight change keeps the USDA mark; a new name or hand-typed values drop it.
            edited.copy(referenceFood = edited.referenceFoodKeptFrom(target.ingredient))
        }
    }

    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (target.index == null) R.string.ingredients_add else R.string.ingredients_edit)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IngredientField(stringResource(R.string.sheet_name), name, { name = it })
                IngredientField(stringResource(R.string.ingredients_weight), grams, ::changeWeight, stringResource(R.string.unit_g))
                IngredientField(stringResource(R.string.nutrition_label_calories), calories, { calories = it; rebaseNutrition() }, energyUnitLabel())
                IngredientField(stringResource(R.string.nutrition_label_protein), protein, { protein = it; rebaseNutrition() }, stringResource(R.string.unit_g))
                IngredientField(stringResource(R.string.nutrition_label_carbs), carbs, { carbs = it; rebaseNutrition() }, stringResource(R.string.unit_g))
                IngredientField(stringResource(R.string.nutrition_label_fat), fat, { fat = it; rebaseNutrition() }, stringResource(R.string.unit_g))
                if (onDelete != null) {
                    TextButton(onClick = { onDelete(); onDismiss() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.ingredients_remove), fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = {
                parsed?.let(onSave)
                onDismiss()
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** One line of the editor. The label is part of the field, so a tap anywhere on it starts typing. */
@Composable
internal fun IngredientField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    /** The unit of a number; the name has none. */
    unit: String? = null
) = BasicTextField(
    value = value,
    onValueChange = onValueChange,
    singleLine = true,
    textStyle = TextStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.End
    ),
    keyboardOptions = if (unit == null) KeyboardOptions.Default else KeyboardOptions(keyboardType = KeyboardType.Decimal),
    cursorBrush = SolidColor(AppColors.Calorie),
    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
    decorationBox = { field ->
        Row(
            Modifier.clip(SheetFieldShape).background(sheetFill).heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 12.dp))
            Box(Modifier.weight(1f), propagateMinConstraints = true) { field() }
            if (unit != null) {
                Text(unit, fontSize = 14.sp, color = sheetGrey, modifier = Modifier.padding(start = 6.dp).widthIn(min = 30.dp))
            }
        }
    }
)
