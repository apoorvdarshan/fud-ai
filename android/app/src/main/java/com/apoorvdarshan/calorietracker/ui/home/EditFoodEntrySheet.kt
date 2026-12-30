package com.apoorvdarshan.calorietracker.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.apoorvdarshan.calorietracker.models.FoodEmoji
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.MealMicronutrientSnapshot
import com.apoorvdarshan.calorietracker.models.ProductInfoField
import com.apoorvdarshan.calorietracker.models.RecipeServingSplit
import com.apoorvdarshan.calorietracker.models.RecipeServings
import com.apoorvdarshan.calorietracker.models.ServingAmountExpression
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.allergenAnalysis
import com.apoorvdarshan.calorietracker.models.applyingIngredientChanges
import com.apoorvdarshan.calorietracker.models.withMicros
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.services.ai.MissingNutrients
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleAmount
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FullScreenImageViewer
import com.apoorvdarshan.calorietracker.ui.components.rememberMealSharer
import com.apoorvdarshan.calorietracker.ui.components.rememberNoteDictation
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    onReprocess: suspend (updatedEntry: FoodEntry, updatedNote: String, addedPhoto: ByteArray?) -> FoodAnalysis,
    onSave: (updatedEntry: FoodEntry, addedPhoto: ByteArray?) -> Unit,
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
    var emoji by remember(entry) { mutableStateOf(entry.emoji) }
    // Chosen here, so neither a recalculation nor the automatic emoji replaces it.
    var didPickEmoji by remember(entry) { mutableStateOf(false) }
    var showIconChooser by remember { mutableStateOf(false) }
    // A photo added here, only possible while there is no other. It gets its file when the entry is saved.
    var addedPhoto by remember(entry) { mutableStateOf<ByteArray?>(null) }
    var offersRecalculation by remember(entry) { mutableStateOf(false) }
    // The automatic emoji can arrive while this page is open; saving must not undo it.
    LaunchedEffect(entry) {
        container.foodRepository.entries.collect { entries ->
            if (didPickEmoji || emoji != entry.emoji) return@collect
            entries.firstOrNull { it.id == entry.id }?.let { emoji = it.emoji }
        }
    }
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
    // Kept beside the entry: an estimate must not reset the other fields the way a new entry does.
    var nutrients by remember(currentBaseEntry) { mutableStateOf(MealMicronutrientSnapshot.from(currentBaseEntry)) }
    var supplementsExpanded by remember(currentBaseEntry) { mutableStateOf(nutrients.hasSupplements) }
    var selectedServingUnitId by remember(currentBaseEntry, entryServingUnitOptions, preferGramsByDefault) {
        mutableStateOf(
            keptRecipeSplit?.selectedUnitId
                ?: ServingUnitOption.openingUnitId(
                    selected = currentBaseEntry.reviewSelectedServingUnit,
                    options = entryServingUnitOptions,
                    prefersGrams = servingSizeIsKnown && preferGramsByDefault,
                    isNewFood = false
                )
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
    var nutritionUnlocked by remember { mutableStateOf(false) }
    val calculator = remember { CalculatorState() }
    var servingMenuExpanded by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val initialLoggedAt = remember(entry.id, entry.timestamp) { entry.timestamp.atZone(zone) }
    var loggedDate by remember(entry.id, entry.timestamp) { mutableStateOf(initialLoggedAt.toLocalDate()) }
    var loggedTime by remember(entry.id, entry.timestamp) { mutableStateOf(initialLoggedAt.toLocalTime().withSecond(0).withNano(0)) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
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
    fun shownNutrients() = if (scale == 1.0) nutrients else nutrients.scaled(scale).rounded()
    fun scaledIngredients() = currentBaseEntry.withoutImages(removedImageFilenames)
        .ingredients.map { it.scaled(scale) }
    fun applyIngredientChanges(displayedIngredients: List<MealIngredient>) {
        // While a recipe split is active the edit is to one portion, so the split carries over.
        val keptSplit = RecipeServings.keepingSplit(
            displayedIngredients, scale, recipeServings, servingUnitOptions, selectedServingUnitId
        )
        keptRecipeSplit = keptSplit?.split
        currentBaseEntry = currentBaseEntry.withMicros(nutrients)
            .applyingIngredientChanges(keptSplit?.ingredients ?: displayedIngredients)
    }
    fun applyRecipeServings(servings: Int) {
        val split = RecipeServings.split(servingUnitOptions, baseServing, servings)
        recipeServings = split.servings
        servingUnitOptions = split.options
        selectedServingUnitId = split.selectedUnitId
        servingGrams = split.servingGrams
        servingQuantityText = split.quantityText
    }

    fun buildUpdated(): FoodEntry = currentBaseEntry.withMicros(shownNutrients()).copy(
        name = name.trim().ifEmpty { currentBaseEntry.name },
        calories = scaledInt(currentBaseEntry.calories),
        protein = scaledMacro(currentBaseEntry.protein),
        carbs = scaledMacro(currentBaseEntry.carbs),
        fat = scaledMacro(currentBaseEntry.fat),
        timestamp = if (
            loggedDate == initialLoggedAt.toLocalDate() &&
            loggedTime == initialLoggedAt.toLocalTime().withSecond(0).withNano(0)
        ) entry.timestamp else loggedDate.atTime(loggedTime).atZone(zone).toInstant(),
        emoji = emoji,
        mealType = mealType,
        customNote = noteText.trim().takeIf { it.isNotEmpty() },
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

    val nutrientEstimation = rememberNutrientEstimation(listOf(currentBaseEntry, name), container)

    // Re-run the AI on this entry with the edited note and overwrite the fields in
    // place; marking customNote as the current note flips the primary button back to Save.
    fun reprocess() {
        scope.launch {
            isReprocessing = true
            errorText = null
            try {
                val newAnalysis = onReprocess(buildUpdated(), noteText, addedPhoto)
                keptRecipeSplit = null
                if (!didPickEmoji) emoji = newAnalysis.emoji
                offersRecalculation = false
                currentBaseEntry = currentBaseEntry.withMicros(MealMicronutrientSnapshot.from(newAnalysis)).copy(
                    name = newAnalysis.name,
                    calories = newAnalysis.calories,
                    protein = newAnalysis.protein,
                    carbs = newAnalysis.carbs,
                    fat = newAnalysis.fat,
                    servingSizeGrams = newAnalysis.servingSizeGrams.takeIf { newAnalysis.servingSizeIsKnown },
                    servingUnitOptions = if (newAnalysis.servingSizeIsKnown) {
                        newAnalysis.servingUnitOptions
                    } else {
                        emptyList()
                    },
                    selectedServingUnit = if (newAnalysis.servingSizeIsKnown) {
                        ServingUnitOption.openingUnitId(
                            selected = newAnalysis.selectedServingUnit,
                            options = newAnalysis.servingUnitOptions,
                            prefersGrams = preferGramsByDefault,
                            isNewFood = true
                        )
                    } else {
                        "serving"
                    },
                    selectedServingQuantity = if (newAnalysis.servingSizeIsKnown) {
                        newAnalysis.selectedServingQuantity
                    } else {
                        newAnalysis.selectedServingQuantity ?: 1.0
                    },
                    customNote = noteText.trim().takeIf { it.isNotEmpty() },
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
        containerColor = MaterialTheme.colorScheme.background
    ) {
        // While the note differs from what's saved, the primary button becomes
        // "Reprocess"; once reprocessed (or unchanged) it reverts to "Save".
        val dictation = rememberNoteDictation(container, noteText) { noteText = it }
        val noteChanged = noteText.trim() != (currentBaseEntry.customNote ?: "")
        SheetReviewToolbar(
            title = stringResource(R.string.sheet_edit_food),
            primaryLabel = when {
                isReprocessing -> stringResource(R.string.edit_reprocessing)
                noteChanged -> stringResource(R.string.edit_reprocess)
                else -> stringResource(R.string.action_save)
            },
            primaryEnabled = !dictation.busy && !calculator.hasUnfinishedSum,
            onCancel = onDismiss,
            onPrimary = {
                if (!isReprocessing) {
                    if (noteChanged) reprocess() else onSave(buildUpdated(), addedPhoto)
                }
            }
        )

        val visibleFilenames = remember(currentBaseEntry.allImageFilenames, removedImageFilenames) {
            currentBaseEntry.allImageFilenames.filter { it !in removedImageFilenames }
        }
        val photos by produceState<List<Pair<String, Bitmap>>?>(
            initialValue = if (visibleFilenames.isEmpty()) emptyList() else null,
            visibleFilenames,
            addedPhoto
        ) {
            value = withContext(Dispatchers.IO) {
                val added = addedPhoto?.let(::decodeAddedPhoto)?.let { ADDED_PHOTO to it }
                listOfNotNull(added) + visibleFilenames.mapNotNull { filename ->
                    container.imageStore.loadForViewer(filename, GALLERY_MAX_DIMENSION)
                        ?.let { filename to it }
                }
            }
        }
        // The emoji stands in when no photo can be read.
        val hasPhotos = photos?.isEmpty() != true
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { dismissKeyboard() })
                    }
                    .padding(horizontal = AppLayout.SideMargin),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            if (hasPhotos) item {
                LaunchedEffect(previewPhotoIndex, visibleFilenames, addedPhoto) {
                    val index = previewPhotoIndex
                    if (index == null) {
                        viewerBitmaps = null
                        return@LaunchedEffect
                    }
                    viewerBitmaps = withContext(Dispatchers.IO) {
                        listOfNotNull(addedPhoto?.let(::decodeAddedPhoto)) + visibleFilenames.mapNotNull { filename ->
                            container.imageStore.loadForViewer(filename)
                                ?: container.imageStore.loadForViewer(filename, GALLERY_MAX_DIMENSION)
                        }
                    }
                }
                FoodPhotoStrip(
                    photos = photos,
                    onOpen = { previewPhotoIndex = it },
                    onRemove = {
                        if (it == ADDED_PHOTO) {
                            addedPhoto = null
                            offersRecalculation = false
                        } else {
                            removedImageFilenames = removedImageFilenames + it
                        }
                    },
                    removeEnabled = !isReprocessing
                )
            }

            if (offersRecalculation) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetPillCard {
                        SheetActionRow(stringResource(R.string.food_recalculate), Icons.Filled.AutoAwesome) {
                            if (!isReprocessing && !dictation.busy) reprocess()
                        }
                    }
                    Text(
                        errorText ?: stringResource(R.string.food_recalculate_note),
                        color = if (errorText != null) MaterialTheme.colorScheme.error else sheetGrey,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            item {
                FoodSummaryCard(
                    name = name,
                    onNameChange = { name = it },
                    emoji = if (hasPhotos) null else emoji?.takeIf { it.isNotBlank() } ?: FoodEmoji.PLACEHOLDER,
                    calories = scaledInt(currentBaseEntry.calories),
                    protein = scaledMacro(currentBaseEntry.protein),
                    carbs = scaledMacro(currentBaseEntry.carbs),
                    fat = scaledMacro(currentBaseEntry.fat),
                    onChangeIcon = { showIconChooser = true },
                    footer = if (entry.repeatingFoodId != null) { { RepeatsCaption() } } else null
                )
            }

            // Allergen safety stays near the top for configured sensitivities;
            // the longer product details sit at the end of the sheet (#426).
            if (profile?.allergenSensitivities?.isNotEmpty() == true) {
                item { SheetSectionHeader(stringResource(R.string.product_allergen_check)) }
                item {
                    SheetPillCard {
                        Text(
                            currentBaseEntry.allergenAnalysis(profile.allergenSensitivities).summary(LocalContext.current),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyLarge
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
                        ServingUnitOption.gramsFor(newValue, selectedServingOption, servingGrams)?.let {
                            servingGrams = it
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
                    onAddUnit = { unit ->
                        servingUnitOptions = ServingUnitOption.adding(unit, servingUnitOptions)
                        selectedServingUnitId = unit.id
                        servingQuantityText = ServingUnitOption.formatQuantity(servingGrams / unit.gramsPerUnit)
                    },
                    onScaleWeight = { grams ->
                        val unit = KitchenScaleAmount.unitFor(selectedServingOption)
                        servingGrams = grams
                        selectedServingUnitId = unit.id
                        servingQuantityText = ServingUnitOption.formatQuantity(grams / unit.gramsPerUnit)
                    },
                    gramUnit = stringResource(R.string.unit_g)
                )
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

            if (name.isNotBlank() && scale > 0 && MissingNutrients.missingIn(nutrients).isNotEmpty()) {
                item(key = ESTIMATE_ROW) {
                    EstimateNutrientsButton(nutrientEstimation, container) {
                        val food = MissingNutrients(
                            name = name.trim(),
                            grams = servingGrams.takeIf { servingSizeIsKnown },
                            calories = scaledInt(currentBaseEntry.calories),
                            protein = scaledMacro(currentBaseEntry.protein),
                            carbs = scaledMacro(currentBaseEntry.carbs),
                            fat = scaledMacro(currentBaseEntry.fat),
                            nutrients = shownNutrients()
                        )
                        // The answer is for the serving asked about, whatever is chosen when it comes.
                        nutrientEstimation.start(food) { estimates ->
                            nutrients = MissingNutrients.adding(estimates, nutrients, scale)
                            moreNutritionExpanded = true
                        }
                    }
                }
            }
            item(key = NUTRIENTS_ROW) {
                FoodNutrientsCard(
                    nutrients = shownNutrients(),
                    scale = scale,
                    expanded = moreNutritionExpanded,
                    onToggle = { moreNutritionExpanded = !moreNutritionExpanded },
                    supplementsExpanded = supplementsExpanded,
                    onToggleSupplements = { supplementsExpanded = !supplementsExpanded },
                    aminoAcids = if (aminoAcidsEnabled) AminoAcid.entries else emptyList(),
                    unlocked = nutritionUnlocked,
                    calculator = calculator,
                    onToggleLock = {
                        nutritionUnlocked = !nutritionUnlocked
                        if (!nutritionUnlocked) dismissKeyboard()
                    },
                    onEdit = { change -> nutrients = nutrients.change() }
                )
            }

            item { SheetSectionHeader(stringResource(R.string.edit_reprocess_section)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetNoteField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        placeholder = stringResource(R.string.edit_reprocess_hint),
                        dictation = dictation,
                        enabled = !isReprocessing
                    )
                    errorText?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }

            item { SheetSectionHeader(stringResource(R.string.sheet_meal)) }
            item {
                SheetMealCard(
                    mealType = mealType,
                    onMealTypeChange = { mealType = it },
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
                    SheetActionRow(
                        stringResource(if (isFavorite) R.string.edit_remove_from_favorites else R.string.edit_save_to_favorites),
                        if (isFavorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite,
                        onClick = onToggleFavorite
                    )
                    SheetHairline()
                    RepeatFoodActionRow(container, addedPhoto) { buildUpdated() }
                    SheetHairline()
                    // Share this meal as it's shown, unsaved serving and note edits included (issue #107)
                    SheetActionRow(stringResource(R.string.share_meal), Icons.Filled.IosShare) {
                        shareMeals(listOf(buildUpdated()))
                    }
                }
            }
            item {
                val red = MaterialTheme.colorScheme.error
                SheetPillCard {
                    SheetActionRow(stringResource(R.string.edit_delete_food_log), Icons.Filled.DeleteOutline, red, red) {
                        showDeleteConfirmation = true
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

    FoodIconChooser(
        shown = showIconChooser,
        selected = emoji,
        container = container,
        onEmoji = {
            emoji = it
            didPickEmoji = true
        },
        onPhoto = {
            errorText = null
            addedPhoto = it
            offersRecalculation = true
        },
        onDismiss = { showIconChooser = false }
    )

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
                color = sheetGrey,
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

/** Stands for the photo without a file yet among the filenames of the others. */
private const val ADDED_PHOTO = "added"
