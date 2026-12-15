package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.models.allergenAnalysis
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AminoAcid
import com.apoorvdarshan.calorietracker.models.AminoAcidEstimates
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.applyingIngredientChanges
import com.apoorvdarshan.calorietracker.ui.components.rememberMealSharer
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.ProductInfoField
import com.apoorvdarshan.calorietracker.models.RecipeServingSplit
import com.apoorvdarshan.calorietracker.models.RecipeServings
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.ServingAmountExpression
import com.apoorvdarshan.calorietracker.models.SupplementalNutrient
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FullScreenImageViewer
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import android.graphics.Bitmap
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

/**
 * Edit page for an existing FoodEntry. Visually identical to [FoodResultSheet]
 * (the first-time review page), so the edit experience matches the logging
 * experience. Differences from FoodResultSheet:
 *   - Top-right action says "Save" instead of "Log".
 *   - Initial values come from the existing entry; save mutates it via onSave.
 *   - Favorite and delete actions are also visible in the sheet for discoverability.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditFoodEntrySheet(
    entry: FoodEntry,
    preferGramsByDefault: Boolean = false,
    /** Opt-in amino acid estimates (#491) add their rows to More Nutrition. */
    aminoAcidsEnabled: Boolean = false,
    profile: UserProfile? = null,
    isFavorite: Boolean,
    container: com.apoorvdarshan.calorietracker.AppContainer,
    analyzeIngredientText: suspend (String) -> FoodAnalysis,
    lookupIngredientBarcode: suspend (String) -> FoodAnalysis,
    analyzeIngredientImage: suspend (ByteArray) -> FoodAnalysis,
    onReprocess: suspend (updatedEntry: FoodEntry, updatedNote: String) -> FoodAnalysis,
    onSave: (FoodEntry) -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden }
    )
    var currentBaseEntry by remember(entry) { mutableStateOf(entry) }
    val productInfoShown by container.prefs.productInfoShown.collectAsState(initial = false)
    val productInfoHiddenFields by container.prefs.productInfoHiddenFields.collectAsState(initial = emptySet())
    // Stage removals separately so tapping × does not reset the other editor fields.
    var removedImageFilenames by remember(entry) { mutableStateOf(emptySet<String>()) }
    var previewPhotoIndex by remember { mutableStateOf<Int?>(null) }
    var viewerBitmaps by remember { mutableStateOf<List<Bitmap>?>(null) }
    var noteText by remember(entry) { mutableStateOf(entry.customNote ?: "") }
    var isReprocessing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var ingredientEditor by remember { mutableStateOf<IngredientEditorTarget?>(null) }
    val scope = rememberCoroutineScope()
    val shareMeals = rememberMealSharer(container)

    val servingSizeIsKnown = currentBaseEntry.hasKnownServingSize
    val baseServing = currentBaseEntry.reviewServingReference
    val entryServingUnitOptions = remember(currentBaseEntry.servingUnitOptions, baseServing, servingSizeIsKnown) {
        if (servingSizeIsKnown) {
            ServingUnitOption.normalizedOptions(currentBaseEntry.servingUnitOptions, baseServing)
        } else {
            currentBaseEntry.reviewServingUnitOptions
        }
    }
    // An ingredient edit made while a recipe split is active rebuilds the whole
    // recipe; this seeds the serving state below so the split survives it (#458).
    var keptRecipeSplit by remember(entry) { mutableStateOf<RecipeServingSplit?>(null) }
    // The sheet can swap in a recipe "serving" unit (#458) without rebuilding the entry.
    var servingUnitOptions by remember(currentBaseEntry, entryServingUnitOptions) {
        mutableStateOf(keptRecipeSplit?.options ?: entryServingUnitOptions)
    }
    var recipeServings by remember(currentBaseEntry) { mutableStateOf(keptRecipeSplit?.servings ?: 1) }
    var name by remember(currentBaseEntry) { mutableStateOf(currentBaseEntry.name) }
    val initialServingUnit = if (servingSizeIsKnown && preferGramsByDefault) {
        ServingUnitOption.grams.unit
    } else {
        currentBaseEntry.reviewSelectedServingUnit
    }
    var selectedServingUnitId by remember(currentBaseEntry, entryServingUnitOptions, preferGramsByDefault) {
        mutableStateOf(
            keptRecipeSplit?.selectedUnitId
                ?: ServingUnitOption.initialUnitId(initialServingUnit, entryServingUnitOptions)
        )
    }
    var servingGrams by remember(currentBaseEntry, baseServing) { mutableStateOf(keptRecipeSplit?.servingGrams ?: baseServing) }
    var servingQuantityText by remember(currentBaseEntry, entryServingUnitOptions, preferGramsByDefault) {
        mutableStateOf(
            keptRecipeSplit?.quantityText ?: ServingUnitOption.initialQuantityText(
                totalGrams = baseServing,
                selectedUnitId = selectedServingUnitId,
                selectedQuantity = currentBaseEntry.reviewSelectedServingQuantity,
                options = entryServingUnitOptions
            )
        )
    }
    val selectedServingOption = ServingUnitOption.optionMatching(selectedServingUnitId, servingUnitOptions)
    val selectedServingQuantity = ServingAmountExpression.evaluate(servingQuantityText)?.takeIf { it > 0 }
    val scale = if (baseServing > 0) servingGrams / baseServing else 1.0
    var mealType by remember(entry) { mutableStateOf(currentBaseEntry.mealType) }
    var moreNutritionExpanded by remember { mutableStateOf(false) }
    var mealMenuExpanded by remember { mutableStateOf(false) }
    var servingMenuExpanded by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val initialLoggedAt = remember(entry.id, entry.timestamp) { entry.timestamp.atZone(zone) }
    var loggedDate by remember(entry.id, entry.timestamp) { mutableStateOf(initialLoggedAt.toLocalDate()) }
    var loggedTime by remember(entry.id, entry.timestamp) { mutableStateOf(initialLoggedAt.toLocalTime().withSecond(0).withNano(0)) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sheetSurface = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF3EE)
    val context = LocalContext.current
    val reprocessingFailed = stringResource(R.string.edit_reprocessing_failed)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    fun scaledInt(v: Int) = (v * scale).roundToInt()
    fun scaledMacro(v: Double) = v * scale
    fun scaledD(v: Double?) = v?.let {
        if (scale == 1.0) it else ((it * scale) * 10).roundToInt() / 10.0
    }
    fun scaledIngredients() = currentBaseEntry.withoutImages(removedImageFilenames)
        .ingredients.map { it.scaled(scale) }
    fun applyIngredientChanges(displayedIngredients: List<MealIngredient>) {
        // While a recipe split is active the edit is to one portion, so the split carries over.
        val keptSplit = RecipeServings.keepingSplit(
            displayedIngredients, scale, recipeServings, servingUnitOptions, selectedServingUnitId
        )
        keptRecipeSplit = keptSplit?.split
        currentBaseEntry = currentBaseEntry.applyingIngredientChanges(keptSplit?.ingredients ?: displayedIngredients)
    }
    fun applyRecipeServings(servings: Int) {
        val split = RecipeServings.split(servingUnitOptions, baseServing, servings)
        recipeServings = split.servings
        servingUnitOptions = split.options
        selectedServingUnitId = split.selectedUnitId
        servingGrams = split.servingGrams
        servingQuantityText = split.quantityText
    }

    fun buildUpdated(): FoodEntry = currentBaseEntry.copy(
        name = name.trim().ifEmpty { currentBaseEntry.name },
        calories = scaledInt(currentBaseEntry.calories),
        protein = scaledMacro(currentBaseEntry.protein),
        carbs = scaledMacro(currentBaseEntry.carbs),
        fat = scaledMacro(currentBaseEntry.fat),
        timestamp = if (
            loggedDate == initialLoggedAt.toLocalDate() &&
            loggedTime == initialLoggedAt.toLocalTime().withSecond(0).withNano(0)
        ) entry.timestamp else loggedDate.atTime(loggedTime).atZone(zone).toInstant(),
        mealType = mealType,
        customNote = noteText.trim().takeIf { it.isNotEmpty() },
        sugar = scaledD(currentBaseEntry.sugar),
        addedSugar = scaledD(currentBaseEntry.addedSugar),
        fiber = scaledD(currentBaseEntry.fiber),
        saturatedFat = scaledD(currentBaseEntry.saturatedFat),
        monounsaturatedFat = scaledD(currentBaseEntry.monounsaturatedFat),
        polyunsaturatedFat = scaledD(currentBaseEntry.polyunsaturatedFat),
        cholesterol = scaledD(currentBaseEntry.cholesterol),
        caffeine = scaledD(currentBaseEntry.caffeine),
        supplementalNutrients = if (scale == 1.0) {
            currentBaseEntry.supplementalNutrients
        } else {
            AminoAcidEstimates.roundedSupplementalNutrients(currentBaseEntry.supplementalNutrients, scale)
        },
        sodium = scaledD(currentBaseEntry.sodium),
        potassium = scaledD(currentBaseEntry.potassium),
        transFat = scaledD(currentBaseEntry.transFat),
        calcium = scaledD(currentBaseEntry.calcium),
        iron = scaledD(currentBaseEntry.iron),
        magnesium = scaledD(currentBaseEntry.magnesium),
        zinc = scaledD(currentBaseEntry.zinc),
        vitaminA = scaledD(currentBaseEntry.vitaminA),
        vitaminC = scaledD(currentBaseEntry.vitaminC),
        vitaminD = scaledD(currentBaseEntry.vitaminD),
        vitaminB12 = scaledD(currentBaseEntry.vitaminB12),
        vitaminE = scaledD(currentBaseEntry.vitaminE),
        vitaminK = scaledD(currentBaseEntry.vitaminK),
        folate = scaledD(currentBaseEntry.folate),
        omega3 = scaledD(currentBaseEntry.omega3),
        servingSizeGrams = servingGrams.takeIf { servingSizeIsKnown },
        servingUnitOptions = if (servingSizeIsKnown) servingUnitOptions else emptyList(),
        selectedServingUnit = if (servingSizeIsKnown) {
            if (servingUnitOptions.isEmpty()) null else selectedServingOption.unit
        } else {
            "serving"
        },
        selectedServingQuantity = if (servingSizeIsKnown) {
            if (servingUnitOptions.isEmpty()) null else selectedServingQuantity
        } else {
            selectedServingQuantity
        },
        ingredients = currentBaseEntry.ingredients.map { it.scaled(scale) }
    ).withoutImages(removedImageFilenames)

    // Re-run the AI on this entry with the edited note and overwrite the fields in
    // place; marking customNote as the current note flips the primary button back to Save.
    fun reprocess() {
        scope.launch {
            isReprocessing = true
            errorText = null
            try {
                val newAnalysis = onReprocess(buildUpdated(), noteText)
                keptRecipeSplit = null
                currentBaseEntry = currentBaseEntry.copy(
                    name = newAnalysis.name,
                    calories = newAnalysis.calories,
                    protein = newAnalysis.protein,
                    carbs = newAnalysis.carbs,
                    fat = newAnalysis.fat,
                    sugar = newAnalysis.sugar,
                    addedSugar = newAnalysis.addedSugar,
                    fiber = newAnalysis.fiber,
                    saturatedFat = newAnalysis.saturatedFat,
                    monounsaturatedFat = newAnalysis.monounsaturatedFat,
                    polyunsaturatedFat = newAnalysis.polyunsaturatedFat,
                    cholesterol = newAnalysis.cholesterol,
                    caffeine = newAnalysis.caffeine,
                    supplementalNutrients = newAnalysis.supplementalNutrients,
                    sodium = newAnalysis.sodium,
                    potassium = newAnalysis.potassium,
                    transFat = newAnalysis.transFat,
                    calcium = newAnalysis.calcium,
                    iron = newAnalysis.iron,
                    magnesium = newAnalysis.magnesium,
                    zinc = newAnalysis.zinc,
                    vitaminA = newAnalysis.vitaminA,
                    vitaminC = newAnalysis.vitaminC,
                    vitaminD = newAnalysis.vitaminD,
                    vitaminB12 = newAnalysis.vitaminB12,
                    vitaminE = newAnalysis.vitaminE,
                    vitaminK = newAnalysis.vitaminK,
                    folate = newAnalysis.folate,
                    omega3 = newAnalysis.omega3,
                    servingSizeGrams = newAnalysis.servingSizeGrams.takeIf { newAnalysis.servingSizeIsKnown },
                    servingUnitOptions = if (newAnalysis.servingSizeIsKnown) {
                        newAnalysis.servingUnitOptions
                    } else {
                        emptyList()
                    },
                    selectedServingUnit = if (newAnalysis.servingSizeIsKnown) {
                        newAnalysis.selectedServingUnit
                    } else {
                        "serving"
                    },
                    selectedServingQuantity = if (newAnalysis.servingSizeIsKnown) {
                        newAnalysis.selectedServingQuantity
                    } else {
                        newAnalysis.selectedServingQuantity ?: 1.0
                    },
                    customNote = noteText.trim().takeIf { it.isNotEmpty() },
                    emoji = newAnalysis.emoji,
                    ingredients = newAnalysis.ingredients,
                    aiAllergens = newAnalysis.aiAllergens
                )
            } catch (e: Exception) {
                errorText = (e as? com.apoorvdarshan.calorietracker.services.ai.AiError)?.userMessage(context) ?: reprocessingFailed
            } finally {
                isReprocessing = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetSurface
    ) {
        // While the note differs from what's saved, the primary button becomes
        // "Reprocess"; once reprocessed (or unchanged) it reverts to "Save".
        val noteChanged = noteText.trim() != (currentBaseEntry.customNote ?: "")
        SheetReviewToolbar(
            title = stringResource(R.string.sheet_edit_food),
            primaryLabel = when {
                isReprocessing -> stringResource(R.string.edit_reprocessing)
                noteChanged -> stringResource(R.string.edit_reprocess)
                else -> stringResource(R.string.action_save)
            },
            onCancel = onDismiss,
            onPrimary = {
                if (!isReprocessing) {
                    if (noteChanged) reprocess() else onSave(buildUpdated())
                }
            }
        )

        // Hoist string + composition reads above LazyColumn — its lambda has
        // LazyListScope (not @Composable), so stringResource can't be called
        // from inside.
        val gUnit = stringResource(R.string.unit_g)
        val mgUnit = stringResource(R.string.unit_mg)
        val mcgUnit = stringResource(R.string.unit_mcg)
        val micros = listOf(
            Triple(stringResource(R.string.sheet_micro_sugar), scaledD(currentBaseEntry.sugar), gUnit),
            Triple(stringResource(R.string.sheet_micro_added_sugar), scaledD(currentBaseEntry.addedSugar), gUnit),
            Triple(stringResource(R.string.sheet_micro_fiber), scaledD(currentBaseEntry.fiber), gUnit),
            Triple(stringResource(R.string.sheet_micro_saturated_fat), scaledD(currentBaseEntry.saturatedFat), gUnit),
            Triple(stringResource(R.string.sheet_micro_mono_fat), scaledD(currentBaseEntry.monounsaturatedFat), gUnit),
            Triple(stringResource(R.string.sheet_micro_poly_fat), scaledD(currentBaseEntry.polyunsaturatedFat), gUnit),
            Triple(stringResource(R.string.sheet_micro_cholesterol), scaledD(currentBaseEntry.cholesterol), mgUnit),
            Triple(stringResource(R.string.nutrition_label_caffeine), scaledD(currentBaseEntry.caffeine), mgUnit),
            Triple(stringResource(R.string.sheet_micro_sodium), scaledD(currentBaseEntry.sodium), mgUnit),
            Triple(stringResource(R.string.sheet_micro_potassium), scaledD(currentBaseEntry.potassium), mgUnit),
            Triple(stringResource(R.string.nutrition_label_trans_fat), scaledD(currentBaseEntry.transFat), gUnit),
            Triple(stringResource(R.string.nutrition_label_calcium), scaledD(currentBaseEntry.calcium), mgUnit),
            Triple(stringResource(R.string.nutrition_label_iron), scaledD(currentBaseEntry.iron), mgUnit),
            Triple(stringResource(R.string.nutrition_label_magnesium), scaledD(currentBaseEntry.magnesium), mgUnit),
            Triple(stringResource(R.string.nutrition_label_zinc), scaledD(currentBaseEntry.zinc), mgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_a), scaledD(currentBaseEntry.vitaminA), mcgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_c), scaledD(currentBaseEntry.vitaminC), mgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_d), scaledD(currentBaseEntry.vitaminD), mcgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_b12), scaledD(currentBaseEntry.vitaminB12), mcgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_e), scaledD(currentBaseEntry.vitaminE), mgUnit),
            Triple(stringResource(R.string.nutrition_label_vitamin_k), scaledD(currentBaseEntry.vitaminK), mcgUnit),
            Triple(stringResource(R.string.nutrition_label_folate), scaledD(currentBaseEntry.folate), mcgUnit),
            Triple(stringResource(R.string.nutrition_label_omega3), scaledD(currentBaseEntry.omega3), gUnit)
        ) + SupplementalNutrient.values().map { nutrient ->
            Triple(
                stringResource(nutrient.displayNameRes),
                scaledD(currentBaseEntry.supplementalNutrients[nutrient.storageKey]),
                gUnit
            )
        }
        val aminoAcidRows = if (aminoAcidsEnabled) {
            AminoAcid.values().mapNotNull { aminoAcid ->
                currentBaseEntry.supplementalNutrients[aminoAcid.storageKey]?.let { value ->
                    val scaled = if (scale == 1.0) value else {
                        AminoAcidEstimates.roundedSupplementalNutrient(aminoAcid.storageKey, value * scale)
                    }
                    stringResource(aminoAcid.displayNameRes) to scaled
                }
            }
        } else {
            emptyList()
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { dismissKeyboard() })
                    }
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
            // Swipeable originals gallery OR 80sp emoji fallback — centered.
            item {
                val visibleFilenames = remember(currentBaseEntry.allImageFilenames, removedImageFilenames) {
                    currentBaseEntry.allImageFilenames.filter { it !in removedImageFilenames }
                }
                val photos by produceState<List<Pair<String, Bitmap>>?>(
                    initialValue = null,
                    visibleFilenames
                ) {
                    value = withContext(Dispatchers.IO) {
                        visibleFilenames.mapNotNull { filename ->
                            container.imageStore.loadForViewer(filename, GALLERY_MAX_DIMENSION)
                                ?.let { filename to it }
                        }
                    }
                }
                LaunchedEffect(previewPhotoIndex, visibleFilenames) {
                    val index = previewPhotoIndex
                    if (index == null) {
                        viewerBitmaps = null
                        return@LaunchedEffect
                    }
                    viewerBitmaps = withContext(Dispatchers.IO) {
                        visibleFilenames.mapNotNull { filename ->
                            container.imageStore.loadForViewer(filename)
                                ?: container.imageStore.loadForViewer(filename, GALLERY_MAX_DIMENSION)
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val loadedPhotos = photos
                    if (!loadedPhotos.isNullOrEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(loadedPhotos, key = { _, photo -> photo.first }) { index, (filename, bitmap) ->
                                Box {
                                    androidx.compose.foundation.Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = stringResource(R.string.cd_view_full_photo),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier
                                            .size(240.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { previewPhotoIndex = index }
                                    )
                                    IconButton(
                                        onClick = { removedImageFilenames = removedImageFilenames + filename },
                                        enabled = !isReprocessing,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.cd_remove_image),
                                            tint = Color.White
                                        )
                                    }
                                    if (loadedPhotos.size > 1) {
                                        Text(
                                            "${index + 1}/${loadedPhotos.size}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(10.dp)
                                                .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(50))
                                                .padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (visibleFilenames.isNotEmpty() && photos == null) {
                        Box(
                            Modifier.size(240.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = AppColors.Calorie,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    } else {
                        Text(currentBaseEntry.emoji ?: "🍽", fontSize = 80.sp)
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.sheet_food_details)) }
            item {
                SheetPillRow {
                    Text(stringResource(R.string.sheet_name), fontSize = 17.sp, modifier = Modifier.padding(end = 8.dp))
                    Spacer(Modifier.weight(1f))
                    androidx.compose.foundation.text.BasicTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 17.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(AppColors.Calorie),
                        modifier = Modifier.weight(2f)
                    )
                }
            }
            if (entry.repeatingFoodId != null) {
                item { RepeatsCaption(Modifier.padding(start = 18.dp)) }
            }

            // Allergen safety stays near the top for configured sensitivities;
            // the longer product details sit at the end of the sheet (#426).
            if (profile?.allergenSensitivities?.isNotEmpty() == true) {
                item { SheetSectionHeader(stringResource(R.string.product_allergen_check)) }
                item {
                    SheetPillCard {
                        Text(
                            currentBaseEntry.allergenAnalysis(profile.allergenSensitivities).summary(LocalContext.current),
                            modifier = Modifier.padding(18.dp),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.sheet_serving)) }
            item {
                ServingQuantityCard(
                    quantityText = servingQuantityText,
                    onQuantityChange = { newValue ->
                        servingQuantityText = newValue
                        ServingAmountExpression.evaluate(newValue)?.takeIf { it > 0 }?.let {
                            servingGrams = it * selectedServingOption.gramsPerUnit
                        }
                    },
                    selectedUnitId = selectedServingUnitId,
                    onSelectedUnitChange = { optionId ->
                        selectedServingUnitId = optionId
                        val option = ServingUnitOption.optionMatching(optionId, servingUnitOptions)
                        val quantity = if (option.gramsPerUnit > 0) servingGrams / option.gramsPerUnit else servingGrams
                        servingQuantityText = ServingUnitOption.formatQuantity(quantity)
                    },
                    servingSizeGrams = servingGrams,
                    unitOptions = servingUnitOptions,
                    allowGramUnit = servingSizeIsKnown,
                    showGramTotal = servingSizeIsKnown,
                    menuExpanded = servingMenuExpanded,
                    onMenuExpandedChange = { servingMenuExpanded = it },
                    gramUnit = stringResource(R.string.unit_g)
                )
            }

            item { SheetSectionHeader(stringResource(R.string.sheet_nutrition)) }
            item {
                SheetPillCard {
                    SheetNutritionRow(stringResource(R.string.nutrition_label_calories), "${LocalEnergyUnit.current.displayValue(scaledInt(currentBaseEntry.calories))}", energyUnitLabel())
                    SheetHairline()
                    SheetNutritionRow(stringResource(R.string.nutrition_label_protein), MacroValueFormatter.display(scaledMacro(currentBaseEntry.protein)), stringResource(R.string.unit_g))
                    SheetHairline()
                    SheetNutritionRow(stringResource(R.string.nutrition_label_carbs), MacroValueFormatter.display(scaledMacro(currentBaseEntry.carbs)), stringResource(R.string.unit_g))
                    SheetHairline()
                    SheetNutritionRow(stringResource(R.string.nutrition_label_fat), MacroValueFormatter.display(scaledMacro(currentBaseEntry.fat)), stringResource(R.string.unit_g))
                }
            }

            item { SheetSectionHeader(stringResource(R.string.ingredients_title)) }
            item {
                MealIngredientsCard(
                    ingredients = scaledIngredients(),
                    onEdit = { index ->
                        ingredientEditor = IngredientEditorTarget(index, scaledIngredients()[index])
                    },
                    addMenu = {
                        IngredientIntakeSection(
                            container = container,
                            analyzeText = analyzeIngredientText,
                            lookupBarcode = lookupIngredientBarcode,
                            analyzeImage = analyzeIngredientImage,
                            onIngredient = { ingredient ->
                                applyIngredientChanges(scaledIngredients() + ingredient)
                            },
                            onManual = {
                                ingredientEditor = IngredientEditorTarget(
                                    null,
                                    MealIngredient("", 100.0, 0, 0.0, 0.0, 0.0)
                                )
                            }
                        )
                    },
                    // An entry logged as one serving of a split recipe holds only that
                    // portion, so it never offers the split again.
                    recipeServings = recipeServings.takeIf {
                        !RecipeServings.isLoggedPortion(entry.servingUnitOptions) &&
                            RecipeServings.isAvailable(currentBaseEntry.ingredients.size, baseServing, servingSizeIsKnown)
                    },
                    onRecipeServingsChange = { applyRecipeServings(it) }
                )
            }

            // "More Nutrition" — own pill row with chevron-right that flips to
            // chevron-down when expanded; matches iOS DisclosureGroup behavior.
            // (gUnit / mgUnit / micros hoisted above the LazyColumn so the
            // composable reads happen in @Composable scope.)
            if (micros.any { it.second != null } || aminoAcidRows.isNotEmpty()) {
                item {
                    SheetPillRow(onClick = { moreNutritionExpanded = !moreNutritionExpanded }) {
                        Text(stringResource(R.string.sheet_more_nutrition), fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Icon(
                            if (moreNutritionExpanded) Icons.Filled.KeyboardArrowDown
                            else Icons.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                }
                if (moreNutritionExpanded) {
                    item {
                        SheetPillCard {
                            val present = micros.filter { it.second != null }
                            present.forEachIndexed { idx, (label, value, unit) ->
                                if (idx > 0) SheetHairline()
                                SheetNutritionRow(label, String.format("%.1f", value), unit, dim = true)
                            }
                            if (aminoAcidRows.isNotEmpty()) {
                                if (present.isNotEmpty()) SheetHairline()
                                SheetAminoAcidHeader()
                                aminoAcidRows.forEach { (label, value) ->
                                    SheetHairline()
                                    SheetNutritionRow(label, AminoAcidEstimates.formattedGrams(value), gUnit, dim = true)
                                }
                            }
                        }
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.sheet_meal)) }
            item {
                SheetPillRow(onClick = { mealMenuExpanded = true }) {
                    Text(stringResource(R.string.sheet_meal_type), fontSize = 17.sp, modifier = Modifier.weight(1f))
                    // Wrap only the right cluster in a Box so the DropdownMenu
                    // anchors on the right side of the row (under the value),
                    // not at the row's left edge.
                    Box {
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                sheetMealIcon(mealType),
                                contentDescription = null,
                                tint = AppColors.Calorie,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(mealType.displayNameRes),
                                fontSize = 17.sp,
                                color = AppColors.Calorie,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.UnfoldMore,
                                contentDescription = null,
                                tint = AppColors.Calorie
                            )
                        }
                        SheetGlassDropdownMenu(
                            expanded = mealMenuExpanded,
                            onDismissRequest = { mealMenuExpanded = false },
                            menuWidth = 184.dp
                        ) {
                            for (m in MealType.values()) {
                                SheetGlassDropdownMenuItem(
                                    label = stringResource(m.displayNameRes),
                                    leadingIcon = sheetMealIcon(m),
                                    selected = m == mealType,
                                    onClick = {
                                        mealType = m
                                        mealMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.edit_reprocess_section)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        enabled = !isReprocessing,
                        placeholder = {
                            Text(
                                stringResource(R.string.edit_reprocess_hint),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            )
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
                    )
                    errorText?.let {
                        Text(it, color = Color.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.section_date_time)) }
            item {
                SheetDateTimeCard(
                    loggedDate = loggedDate,
                    loggedTime = loggedTime,
                    onEditDate = {
                        dismissKeyboard()
                        showDatePicker = true
                    },
                    onEditTime = {
                        dismissKeyboard()
                        showTimePicker = true
                    }
                )
            }

            currentBaseEntry.productMetadata?.let { metadata ->
                val productInfoFields = ProductInfoField.visibleFields(metadata, productInfoShown, productInfoHiddenFields)
                if (productInfoFields.isNotEmpty()) {
                    item { SheetSectionHeader(stringResource(R.string.product_information)) }
                    item {
                        FoodProductMetadataCard(
                            metadata,
                            productInfoFields,
                            profile?.allergenSensitivities.orEmpty()
                        )
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.edit_section_actions)) }
            item {
                SheetPillCard {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleFavorite)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isFavorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(if (isFavorite) R.string.edit_remove_from_favorites else R.string.edit_save_to_favorites),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Calorie
                        )
                    }
                    SheetHairline()
                    RepeatFoodActionRow(container) { buildUpdated() }
                    SheetHairline()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { showDeleteConfirmation = true }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.edit_delete_food_log),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Share this meal as it's shown, unsaved serving and note edits included (issue #107)
            item { SheetSectionHeader(stringResource(R.string.section_share)) }
            item {
                SheetPillCard {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { shareMeals(listOf(buildUpdated())) }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.IosShare,
                            contentDescription = null,
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.share_meal), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        if (isReprocessing) {
            Box(
                modifier = Modifier
                    .matchParentSize()
            ) {
                AnalyzingOverlay()
            }
        }
    }
    }

    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDate = loggedDate,
            onConfirm = {
                loggedDate = it
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }

    if (showTimePicker) {
        SheetTimePickerDialog(
            initialTime = loggedTime,
            onConfirm = {
                loggedTime = it
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false }
        )
    }
    if (showDeleteConfirmation) {
        FudGlassDialog(onDismissRequest = { showDeleteConfirmation = false }) {
            Text(stringResource(R.string.home_delete_food_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.home_delete_food_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    showDeleteConfirmation = false
                    onDelete()
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showDeleteConfirmation = false },
                destructive = true
            )
        }
    }
    ingredientEditor?.let { target ->
        MealIngredientEditorDialog(
            target = target,
            onSave = { ingredient ->
                val next = scaledIngredients().toMutableList()
                val index = target.index
                if (index != null && index in next.indices) next[index] = ingredient else next.add(ingredient)
                applyIngredientChanges(next)
            },
            onDelete = target.index?.let { index ->
                {
                    val next = scaledIngredients().toMutableList()
                    if (index in next.indices) next.removeAt(index)
                    applyIngredientChanges(next)
                }
            },
            onDismiss = { ingredientEditor = null }
        )
    }
    previewPhotoIndex?.let { index ->
        val images = viewerBitmaps
        if (images == null) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { previewPhotoIndex = null },
                properties = androidx.compose.ui.window.DialogProperties(
                    dismissOnBackPress = true,
                    dismissOnClickOutside = false
                )
            ) {
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
                }
            }
        } else if (images.isNotEmpty()) {
            FullScreenImageViewer(
                bitmaps = images,
                initialIndex = index.coerceIn(0, images.lastIndex),
                onDismiss = { previewPhotoIndex = null }
            )
        }
    }
}

private const val GALLERY_MAX_DIMENSION = 720
