package com.apoorvdarshan.calorietracker.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.ServingAmountExpression
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.SumRule
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.NoteDictation
import com.apoorvdarshan.calorietracker.ui.components.NoteDictationBar
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.DateWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.energyUnitLabel
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.scale.KitchenScaleButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import com.apoorvdarshan.calorietracker.ui.util.mediumDateFormatter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// What the food sheets share, so a food looks the same before and after it is logged.
// iPhone has the same set in Views/FoodEditorViews.swift.

/** Second lines and units: readable on a card in every appearance. */
internal val sheetGrey: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f)

/** Fields, number blocks and small buttons on a card. */
internal val sheetFill: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)

internal val SheetFieldShape = RoundedCornerShape(AppLayout.FieldCorner)

@Composable
internal fun SheetReviewToolbar(
    title: String,
    primaryLabel: String,
    secondaryLabel: String? = null,
    primaryEnabled: Boolean = true,
    onCancel: () -> Unit,
    onPrimary: () -> Unit,
    onSecondary: (() -> Unit)? = null
) {
    val compact = LocalConfiguration.current.screenWidthDp < 380
    val outerPadding = if (compact) 8.dp else 14.dp
    val itemGap = if (compact) 6.dp else 8.dp
    // A title that would be cut off beside the buttons goes above them.
    var titleFits by remember(title, primaryLabel, secondaryLabel) { mutableStateOf(true) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (!titleFits || maxWidth < 320.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(Modifier.fillMaxWidth().padding(horizontal = outerPadding, vertical = 6.dp)) {
                Text(
                    title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(itemGap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.weight(1f)) {
                        SheetToolbarButton(stringResource(R.string.action_cancel), compact, onClick = onCancel)
                    }
                    if (secondaryLabel != null && onSecondary != null) {
                        SheetToolbarButton(secondaryLabel, compact, onClick = onSecondary)
                    }
                    SheetToolbarButton(primaryLabel, compact, main = true, enabled = primaryEnabled, onClick = onPrimary)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = outerPadding, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SheetToolbarButton(stringResource(R.string.action_cancel), compact, onClick = onCancel)
                Spacer(Modifier.width(itemGap))
                Text(
                    title,
                    fontSize = if (compact) 16.sp else 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    onTextLayout = { if (it.hasVisualOverflow) titleFits = false },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(itemGap))
                if (secondaryLabel != null && onSecondary != null) {
                    SheetToolbarButton(secondaryLabel, compact, onClick = onSecondary)
                    Spacer(Modifier.width(itemGap))
                }
                SheetToolbarButton(primaryLabel, compact, main = true, enabled = primaryEnabled, onClick = onPrimary)
            }
        }
    }
}

/** [main] is the sheet's one filled button; the others are plain theme text. */
@Composable
private fun SheetToolbarButton(
    label: String,
    compact: Boolean,
    main: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !main -> Color.Transparent
                        enabled -> AppColors.Calorie
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                    }
                )
                .padding(horizontal = if (main) (if (compact) 14.dp else 18.dp) else 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                color = when {
                    !enabled -> sheetGrey
                    main -> AppColors.OnCalorie
                    else -> AppColors.Calorie
                },
                fontSize = if (compact) 15.sp else 16.sp,
                fontWeight = if (main) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

/** Cancel under the main button of a food dialog or the analysis page. */
@Composable
internal fun SheetCancelButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Text(
            stringResource(R.string.action_cancel),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = AppColors.Calorie
        )
    }
}

@Composable
internal fun SheetSectionHeader(title: String) =
    AppSectionTitle(title, Modifier.padding(start = AppLayout.CardPadding, top = 12.dp))

@Composable
internal fun SheetPillRow(
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) = AppCard(padding = PaddingValues(0.dp)) { SheetRow(onClick = onClick, content = content) }

@Composable
internal fun SheetPillCard(content: @Composable ColumnScope.() -> Unit) =
    AppCard(padding = PaddingValues(vertical = 4.dp), content = content)

/** One line of a food card, 52 high. */
@Composable
internal fun SheetRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) = Row(
    modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .heightIn(min = 52.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content
)

/** What can be done with a logged food: the icon carries the colour, the text stays plain. */
@Composable
internal fun SheetActionRow(
    label: String,
    icon: ImageVector,
    color: Color = AppColors.Calorie,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) = SheetRow(onClick = onClick) {
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
    Spacer(Modifier.width(14.dp))
    Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = labelColor)
}

/** A card that opens in place. */
@Composable
internal fun SheetDisclosureCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) = SheetPillCard {
    SheetDisclosureRow(title, expanded, onToggle)
    if (expanded) {
        SheetHairline()
        content()
    }
}

/** The row that opens and closes what is below it. */
@Composable
internal fun SheetDisclosureRow(title: String, expanded: Boolean, onToggle: () -> Unit) = SheetRow(onClick = onToggle) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    Icon(
        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = sheetGrey
    )
}

/** Names a group of rows inside a card. */
@Composable
internal fun SheetGroupTitle(title: String) = Text(
    title,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.Bold,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp).semantics { heading() }
)

/** A note for the AI on a card of its own, typed or spoken. */
@Composable
internal fun SheetNoteField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    dictation: NoteDictation,
    enabled: Boolean = true
) {
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 22.sp)
    BasicTextField(
        value = value,
        onValueChange = {
            dictation.error = null
            onValueChange(it)
        },
        enabled = enabled && !dictation.busy,
        textStyle = style,
        cursorBrush = SolidColor(AppColors.Calorie),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { field ->
            AppCard(padding = PaddingValues(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 6.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(end = 8.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = sheetGrey)
                    field()
                }
                NoteDictationBar(dictation, enabled = enabled)
            }
        }
    )
}

// -- The food itself --------------------------------------------------------------------

/** The food's photos: one fills the width, more can be swiped. [photos] is null while they load. */
@Composable
internal fun <K : Any> FoodPhotoStrip(
    photos: List<Pair<K, Bitmap>>?,
    onOpen: (Int) -> Unit,
    onRemove: ((K) -> Unit)? = null,
    removeEnabled: Boolean = true
) {
    val shape = RoundedCornerShape(AppLayout.CardCorner)
    if (photos == null) {
        Box(
            Modifier.fillMaxWidth().height(PhotoHeight).clip(shape).background(sheetFill),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = AppColors.Calorie, modifier = Modifier.size(32.dp))
        }
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(photos, key = { _, photo -> photo.first }) { index, (id, bitmap) ->
            Box(Modifier.fillParentMaxWidth(if (photos.size > 1) 0.86f else 1f).height(PhotoHeight).clip(shape)) {
                Image(
                    bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                    contentDescription = stringResource(R.string.cd_view_full_photo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clickable { onOpen(index) }
                )
                if (onRemove != null) {
                    SheetPhotoRemoveButton(
                        stringResource(R.string.cd_remove_image),
                        { onRemove(id) },
                        Modifier.align(Alignment.TopEnd),
                        removeEnabled
                    )
                }
                if (photos.size > 1) {
                    SheetPhotoTag("${index + 1}/${photos.size}", Modifier.align(Alignment.BottomEnd))
                }
            }
        }
    }
}

private val PhotoHeight = 210.dp

/** The dark x on a photo. */
@Composable
internal fun SheetPhotoRemoveButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = IconButton(onClick = onClick, enabled = enabled, modifier = modifier.padding(2.dp).size(48.dp)) {
    Icon(
        Icons.Filled.Close,
        contentDescription = description,
        tint = Color.White,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(7.dp).size(18.dp)
    )
}

@Composable
internal fun SheetPhotoTag(text: String, modifier: Modifier = Modifier) = Text(
    text,
    color = Color.White,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.SemiBold,
    modifier = modifier
        .padding(10.dp)
        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
        .padding(horizontal = 9.dp, vertical = 4.dp)
)

/** The review page's lock, and what typing into the open numbers does. */
internal class FoodSummaryEditing(
    val unlocked: Boolean,
    val calculator: CalculatorState,
    val onToggleLock: () -> Unit,
    val onCalories: (String) -> Unit,
    val onProtein: (String) -> Unit,
    val onCarbs: (String) -> Unit,
    val onFat: (String) -> Unit
)

/** The food's name, its calories large, and the three macros side by side. */
@Composable
internal fun FoodSummaryCard(
    name: String,
    onNameChange: (String) -> Unit,
    /** Shown beside the name when there is no photo. */
    emoji: String?,
    calories: Int,
    protein: Double,
    carbs: Double,
    fat: Double,
    editing: FoodSummaryEditing? = null,
    /** Makes the emoji a button that changes it. */
    onChangeIcon: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null
) = AppCard(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    val energyUnit = LocalEnergyUnit.current
    val unlocked = editing?.unlocked == true
    val calculator = editing?.calculator ?: remember { CalculatorState() }
    val caloriesLabel = stringResource(R.string.nutrition_label_calories)
    val caloriesFocus = remember { FocusRequester() }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (emoji != null) {
            Box {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(SheetFieldShape)
                        .background(sheetFill)
                        .then(
                            if (onChangeIcon == null) Modifier else Modifier.clickable(
                                onClickLabel = stringResource(R.string.food_icon_change),
                                role = Role.Button,
                                onClick = onChangeIcon
                            ).testTag("food.editor.icon")
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(emoji, fontSize = 30.sp)
                }
                if (onChangeIcon != null) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(5.dp, 5.dp)
                            .size(20.dp)
                            .background(AppColors.Calorie, CircleShape)
                            .padding(4.dp)
                    )
                }
            }
        }
        FoodNameField(name, onNameChange, Modifier.weight(1f))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier
                    .clip(SheetFieldShape)
                    .background(if (unlocked) AppColors.Calorie.copy(alpha = 0.1f) else Color.Transparent)
                    .tapToType(caloriesFocus, enabled = unlocked)
                    .padding(horizontal = if (unlocked) 12.dp else 0.dp)
            ) {
                SheetNumber(
                    label = caloriesLabel,
                    value = if (unlocked) "${energyUnit.displayValue(calories)}" else energyUnit.number(calories),
                    unlocked = unlocked,
                    style = TextStyle(
                        color = AppColors.Calorie,
                        fontSize = 34.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    rule = SumRule.energy,
                    calculator = calculator,
                    onEdit = { editing?.onCalories?.invoke(it) },
                    // A long sum leaves room for the unit.
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    focus = caloriesFocus
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    energyUnitLabel(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = sheetGrey,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
        if (editing != null) {
            IconButton(onClick = editing.onToggleLock) {
                Icon(
                    if (unlocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                    contentDescription = stringResource(
                        if (unlocked) R.string.nutrition_lock_editing else R.string.nutrition_unlock_editing
                    ),
                    tint = if (unlocked) AppColors.Calorie else sheetGrey,
                    modifier = Modifier
                        .background(if (unlocked) AppColors.Calorie.copy(alpha = 0.12f) else sheetFill, CircleShape)
                        .padding(11.dp)
                        .size(20.dp)
                )
            }
        }
    }
    if (calculator.box?.label == caloriesLabel) SheetCalculatorRow(calculator)
    val macroLabels = listOf(R.string.nutrition_label_protein, R.string.nutrition_label_carbs, R.string.nutrition_label_fat)
        .map { stringResource(it) }
    val stacked = stacksForLargeText
    val macro = @Composable { label: String, grams: Double, onEdit: ((String) -> Unit)?, modifier: Modifier ->
        FoodMacroBlock(label, grams, unlocked, calculator, { onEdit?.invoke(it) }, modifier)
        if (stacked && calculator.box?.label == label) SheetCalculatorRow(calculator)
    }
    val macros = @Composable { modifier: Modifier ->
        macro(macroLabels[0], protein, editing?.onProtein, modifier)
        macro(macroLabels[1], carbs, editing?.onCarbs, modifier)
        macro(macroLabels[2], fat, editing?.onFat, modifier)
    }
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { macros(Modifier.fillMaxWidth()) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { macros(Modifier.weight(1f)) }
        if (calculator.box?.label in macroLabels) SheetCalculatorRow(calculator)
    }
    footer?.invoke()
}

/** Wraps so a long name can be read, but a name stays one line of text. */
@Composable
private fun FoodNameField(name: String, onNameChange: (String) -> Unit, modifier: Modifier) {
    val focusManager = LocalFocusManager.current
    val label = stringResource(R.string.sheet_name)
    var focused by remember { mutableStateOf(false) }
    val style = TextStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold
    )
    BasicTextField(
        value = name,
        onValueChange = { onNameChange(it.replace(Regex("\\s*\\n\\s*"), " ")) },
        maxLines = 4,
        textStyle = style,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(AppColors.Calorie),
        modifier = modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        decorationBox = { field ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    if (name.isEmpty()) Text(label, style = style, color = sheetGrey)
                    field()
                }
                if (!focused) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    )
}

@Composable
private fun FoodMacroBlock(
    label: String,
    grams: Double,
    unlocked: Boolean,
    calculator: CalculatorState,
    onEdit: (String) -> Unit,
    modifier: Modifier
) {
    val focus = remember { FocusRequester() }
    Column(
        modifier
            .clip(SheetFieldShape)
            .background(if (unlocked) AppColors.Calorie.copy(alpha = 0.1f) else sheetFill)
            .tapToType(focus, enabled = unlocked)
            .padding(horizontal = 11.dp, vertical = 9.dp)
    ) {
        Row {
            SheetNumber(
                label = label,
                value = if (unlocked) MacroValueFormatter.string(grams) else MacroValueFormatter.display(grams),
                unlocked = unlocked,
                style = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                rule = SumRule.macro,
                calculator = calculator,
                onEdit = onEdit,
                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                focus = focus
            )
            Spacer(Modifier.width(3.dp))
            Text(
                stringResource(R.string.unit_g),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = sheetGrey,
                modifier = Modifier.alignByBaseline()
            )
        }
        BasicText(
            label,
            maxLines = 1,
            style = TextStyle(color = sheetGrey, fontSize = 13.sp, lineHeight = 18.sp),
            autoSize = TextAutoSize.StepBased(10.sp, 13.sp, 0.5.sp)
        )
    }
}

/** A tap anywhere on a filled box starts typing in the field inside it. */
@Composable
private fun Modifier.tapToType(field: FocusRequester, enabled: Boolean = true): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    return if (!enabled) this else pointerInput(field) {
        detectTapGestures {
            field.requestFocus()
            keyboard?.show()
        }
    }
}

/** A nutrition number that turns into a text field while the nutrition lock is open. */
@Composable
private fun SheetNumber(
    label: String,
    value: String,
    unlocked: Boolean,
    style: TextStyle,
    rule: SumRule,
    calculator: CalculatorState,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown in grey while the field is empty. */
    placeholder: String = "",
    focus: FocusRequester = remember { FocusRequester() }
) {
    if (!unlocked) {
        Text(value, style = style, maxLines = 1, modifier = modifier)
        return
    }
    val box = rememberSumBox(label, value, rule, calculator, focus = focus, onEdit = onEdit)
    BasicTextField(
        value = box.draft,
        onValueChange = box::type,
        singleLine = true,
        textStyle = style.forSums(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        keyboardActions = box.keyboardActions,
        cursorBrush = SolidColor(AppColors.Calorie),
        modifier = modifier
            .width(IntrinsicSize.Min)
            .widthIn(min = if (style.textAlign == TextAlign.End) 92.dp else 40.dp)
            .sumBox(box, calculator)
            .semantics { contentDescription = label },
        decorationBox = { field ->
            Box(propagateMinConstraints = true) {
                if (box.draft.text.isEmpty()) {
                    Text(placeholder, style = style.copy(color = sheetGrey), modifier = Modifier.clearAndSetSemantics {})
                }
                field()
            }
        }
    )
}

/**
 * One nutrient: its name, the number, and the unit in a column of its own so numbers line up. The
 * keys for a sum come below it while it is typed in.
 */
@Composable
internal fun SheetNutritionRow(
    label: String,
    value: String,
    unit: String,
    unlocked: Boolean = false,
    /** The AI filled it in later. */
    estimated: Boolean = false,
    rule: SumRule = SumRule.macro,
    calculator: CalculatorState = remember { CalculatorState() },
    onEdit: (String) -> Unit = {}
) {
    SheetRow(if (unlocked) Modifier else Modifier.semantics(mergeDescendants = true) {}) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, fontSize = 16.sp)
            if (estimated) {
                Text(stringResource(R.string.nutrition_estimated), fontSize = 12.sp, lineHeight = 16.sp, color = sheetGrey)
            }
        }
        SheetNumber(
            label = label,
            value = value,
            unlocked = unlocked,
            style = TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                fontFeatureSettings = "tnum"
            ),
            rule = rule,
            calculator = calculator,
            placeholder = UNKNOWN_AMOUNT,
            onEdit = onEdit
        )
        Text(unit, fontSize = 14.sp, color = sheetGrey, modifier = Modifier.padding(start = 6.dp).widthIn(min = 32.dp))
    }
    if (calculator.box?.label == label) {
        SheetCalculatorRow(calculator, PaddingValues(start = 16.dp, end = 16.dp, bottom = 10.dp))
    }
}

/** Which meal, which day and what time. */
@Composable
internal fun SheetMealCard(
    mealType: MealType,
    onMealTypeChange: (MealType) -> Unit,
    loggedDate: LocalDate,
    loggedTime: LocalTime,
    onEditDate: () -> Unit,
    onEditTime: () -> Unit
) {
    val context = LocalContext.current
    val dateFormatter = remember { mediumDateFormatter() }
    val timeFormatter = remember(context) { DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault()) }
    SheetPillCard {
        SheetMealTypeRow(mealType, onMealTypeChange)
        SheetHairline()
        SheetRow(onClick = onEditDate) {
            Text(stringResource(R.string.label_date), fontSize = 16.sp, modifier = Modifier.weight(1f))
            SheetPickedValue(loggedDate.format(dateFormatter))
        }
        SheetHairline()
        SheetRow(onClick = onEditTime) {
            Text(stringResource(R.string.label_time), fontSize = 16.sp, modifier = Modifier.weight(1f))
            SheetPickedValue(loggedTime.format(timeFormatter))
        }
    }
}

@Composable
private fun SheetPickedValue(text: String) =
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = AppColors.Calorie)

/** The meal, with its menu opening under the value and not at the row's left edge. */
@Composable
internal fun SheetMealTypeRow(mealType: MealType, onMealTypeChange: (MealType) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SheetRow(onClick = { expanded = true }) {
        Text(stringResource(R.string.sheet_meal_type), fontSize = 16.sp, modifier = Modifier.weight(1f))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    sheetMealIcon(mealType),
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(20.dp)
                )
                SheetPickedValue(stringResource(mealType.displayNameRes))
                Icon(
                    Icons.Filled.UnfoldMore,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(18.dp)
                )
            }
            SheetGlassDropdownMenu(expanded, onDismissRequest = { expanded = false }, menuWidth = 184.dp) {
                for (meal in MealType.values()) {
                    SheetGlassDropdownMenuItem(
                        label = stringResource(meal.displayNameRes),
                        leadingIcon = sheetMealIcon(meal),
                        selected = meal == mealType,
                        onClick = {
                            onMealTypeChange(meal)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

// -- Serving ----------------------------------------------------------------------------

@Composable
internal fun ServingQuantityCard(
    quantityText: String,
    onQuantityChange: (String) -> Unit,
    selectedUnitId: String,
    onSelectedUnitChange: (String) -> Unit,
    servingSizeGrams: Double,
    unitOptions: List<ServingUnitOption>,
    allowGramUnit: Boolean = true,
    showGramTotal: Boolean = true,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    /** Adds a unit the user names, such as "yogurt" (#843). It needs the food's weight, like grams. */
    onAddUnit: (ServingUnitOption) -> Unit,
    /** The weight a kitchen scale gave, in grams. */
    onScaleWeight: (Double) -> Unit,
    gramUnit: String
) {
    var addingUnit by rememberSaveable { mutableStateOf(false) }
    val allPickerOptions = ServingUnitOption.pickerOptions(unitOptions)
    val pickerOptions = if (allowGramUnit) allPickerOptions else allPickerOptions.filterNot { it.isGramUnit }
    val selectedOption = pickerOptions.firstOrNull { it.id == selectedUnitId }
        ?: pickerOptions.firstOrNull()
        ?: ServingUnitOption.grams
    val parsedQuantity = ServingAmountExpression.evaluate(quantityText)
    val servingLabel = stringResource(R.string.sheet_serving)
    fun displayUnit(option: ServingUnitOption, quantity: Double?): String =
        if (option.normalizedUnit == "serving") servingLabel else option.displayUnit(quantity)
    val selectedUnitLabel = displayUnit(selectedOption, parsedQuantity)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val focusRequester = remember { FocusRequester() }
    var quantityFieldValue by remember {
        mutableStateOf(TextFieldValue(quantityText, selection = TextRange(quantityText.length)))
    }
    var quantityFocused by remember { mutableStateOf(false) }

    fun updateQuantity(newValue: String) {
        quantityFieldValue = TextFieldValue(newValue, selection = TextRange(newValue.length))
        onQuantityChange(newValue)
    }

    fun finalizeQuantity() {
        val trimmed = quantityFieldValue.text.trim()
        if (trimmed.isEmpty()) return
        val result = ServingAmountExpression.evaluate(trimmed)
        val finalValue = if (result != null && result > 0) {
            ServingUnitOption.formatQuantity(result)
        } else {
            val quantity = if (selectedOption.gramsPerUnit > 0) {
                servingSizeGrams / selectedOption.gramsPerUnit
            } else {
                servingSizeGrams
            }
            ServingUnitOption.formatQuantity(quantity)
        }
        updateQuantity(finalValue)
    }

    LaunchedEffect(quantityText) {
        if (quantityText != quantityFieldValue.text) {
            quantityFieldValue = TextFieldValue(
                text = quantityText,
                selection = TextRange(quantityText.length)
            )
        }
    }

    SheetPillCard {
        SheetRow {
            Text(
                stringResource(R.string.sheet_quantity),
                fontSize = 16.sp,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable { dismissKeyboard() }
            )
            Spacer(
                Modifier
                    .weight(1f)
                    .clickable { dismissKeyboard() }
            )
            Row(
                Modifier
                    .clip(SheetFieldShape)
                    .background(sheetFill)
                    .tapToType(focusRequester)
                    .heightIn(min = 40.dp)
                    .padding(start = 12.dp, end = if (quantityText.isEmpty()) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = quantityFieldValue,
                    onValueChange = { newValue ->
                        updateQuantity(newValue.text)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(AppColors.Calorie),
                    modifier = Modifier
                        .width(IntrinsicSize.Min)
                        .widthIn(min = 56.dp, max = 112.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            if (quantityFocused && !state.isFocused) {
                                finalizeQuantity()
                            }
                            quantityFocused = state.isFocused
                        }
                )
                if (quantityText.isNotEmpty()) {
                    Icon(
                        Icons.Filled.Cancel,
                        contentDescription = stringResource(R.string.cd_clear_quantity),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                updateQuantity("")
                                focusRequester.requestFocus()
                            }
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            if (pickerOptions.size > 1 || allowGramUnit) {
                Box {
                    Row(
                        modifier = Modifier
                            .testTag("food.unit")
                            .clip(SheetFieldShape)
                            .clickable {
                                dismissKeyboard()
                                onMenuExpandedChange(true)
                            }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            selectedUnitLabel,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Calorie,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.widthIn(max = 110.dp)
                        )
                        Icon(
                            Icons.Filled.UnfoldMore,
                            contentDescription = null,
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    SheetGlassDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onMenuExpandedChange(false) },
                        menuWidth = 180.dp
                    ) {
                        for (option in pickerOptions) {
                            val optionLabel = displayUnit(
                                option,
                                if (option.id == selectedUnitId) parsedQuantity else null
                            )
                            SheetGlassDropdownMenuItem(
                                label = optionLabel,
                                selected = option.id == selectedUnitId,
                                reserveSelectionSlot = true,
                                onClick = {
                                    onSelectedUnitChange(option.id)
                                    onMenuExpandedChange(false)
                                }
                            )
                        }
                        if (allowGramUnit) {
                            SheetGlassDropdownMenuItem(
                                label = stringResource(R.string.serving_unit_add),
                                leadingIcon = Icons.Filled.Add,
                                onClick = {
                                    onMenuExpandedChange(false)
                                    addingUnit = true
                                }
                            )
                        }
                    }
                }
            } else {
                Text(
                    selectedUnitLabel,
                    fontSize = 16.sp,
                    color = sheetGrey,
                    modifier = Modifier
                        .widthIn(max = 110.dp)
                        .clickable { dismissKeyboard() }
                )
            }
        }

        if (quantityFocused) {
            val liveResult = ServingAmountExpression.evaluate(quantityFieldValue.text)
                ?.takeIf { it > 0 && ServingAmountExpression.containsOperation(quantityFieldValue.text) }
            SheetHairline()
            SheetCalculatorKeys(
                text = quantityFieldValue.text,
                result = liveResult?.let(ServingUnitOption::formatQuantity),
                onText = {
                    updateQuantity(it)
                    focusRequester.requestFocus()
                },
                onEquals = {
                    ServingAmountExpression.evaluate(quantityFieldValue.text)
                        ?.takeIf { it > 0 }
                        ?.let { updateQuantity(ServingUnitOption.formatQuantity(it)) }
                    focusRequester.requestFocus()
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        if (allowGramUnit) {
            KitchenScaleButton(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), selectedOption, onScaleWeight)
        }

        if (showGramTotal && !selectedOption.isGramUnit) {
            SheetHairline()
            SheetRow {
                Text(stringResource(R.string.label_total), fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(
                    "~${sheetFormatGrams(servingSizeGrams)} $gramUnit",
                    fontSize = 16.sp,
                    color = sheetGrey
                )
            }
        }
    }

    if (addingUnit) {
        AddServingUnitDialog(
            // One of what is chosen now, or all of it when that is in grams.
            weight = if (selectedOption.isGramUnit) servingSizeGrams else selectedOption.gramsPerUnit,
            gramUnit = gramUnit,
            onAdd = onAddUnit,
            onDismiss = { addingUnit = false }
        )
    }
}

/** Names a unit and says what one weighs. */
@Composable
private fun AddServingUnitDialog(
    weight: Double,
    gramUnit: String,
    onAdd: (ServingUnitOption) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var weightText by rememberSaveable { mutableStateOf(ServingUnitOption.formatQuantity(weight)) }
    val calculator = remember { CalculatorState() }
    val unit = ServingUnitOption.parseQuantity(weightText)?.let { ServingUnitOption.customUnit(name, it) }
        ?.takeUnless { calculator.hasUnfinishedSum }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp),
        properties = AboveKeyboardDialog,
        title = { Text(stringResource(R.string.serving_unit_add)) },
        text = {
            ListenForKeyboard()
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IngredientField(stringResource(R.string.sheet_name), name, { name = it })
                IngredientNumberField(
                    stringResource(R.string.serving_unit_weight), weightText, { weightText = it }, gramUnit,
                    SumRule.unitWeight, calculator
                )
                Text(
                    stringResource(R.string.serving_unit_help),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = sheetGrey,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = unit != null, onClick = {
                unit?.let(onAdd)
                onDismiss()
            }) { Text(stringResource(R.string.coach_proposal_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/** Caption that introduces the opt-in amino acid estimates in a More Nutrition card (#491). */
@Composable
internal fun SheetAminoAcidHeader() {
    Text(
        stringResource(R.string.nutrition_amino_acids_ai_estimate),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = sheetGrey,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
internal fun SheetHairline() {
    Box(
        Modifier
            .padding(start = 16.dp)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
    )
}

@Composable
internal fun SheetGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    menuWidth: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = (if (menuWidth != null) modifier.width(menuWidth) else modifier).padding(vertical = 3.dp),
        content = content
    )
}

@Composable
internal fun SheetGlassDropdownMenuItem(
    label: String,
    selected: Boolean = false,
    leadingIcon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingIcon: ImageVector? = null,
    reserveSelectionSlot: Boolean = false,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val checkTint = if (isDark) Color.White else AppColors.Calorie
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 7.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            // ~48dp tap target per row (Material menu guidance), matching the
            // roomier iOS add-menu rows instead of the old cramped ~36dp.
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            leadingContent != null -> {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    leadingContent()
                }
                Spacer(Modifier.width(10.dp))
            }
            leadingIcon != null -> {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
            reserveSelectionSlot -> {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    if (selected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
        }

        Text(
            label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f),
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (selected && leadingIcon != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size(17.dp)
            )
        } else if (trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Wheel-style logged-date picker dialog shared by the review and edit sheets. */
@Composable
internal fun SheetDatePickerDialog(
    initialDate: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    /** Food can go on any day Home can open. */
    lastDate: LocalDate = FoodPlanning.lastDay(DiaryDay.today())
) {
    var pickedDate by remember(initialDate) { mutableStateOf(initialDate) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.label_date), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        DateWheelPicker(
            selected = pickedDate,
            onSelect = { pickedDate = it },
            minYear = minOf(LocalDate.now().year - 10, initialDate.year),
            // An entry that is already later than that keeps its own date.
            maxDate = maxOf(lastDate, initialDate),
            modifier = Modifier.fillMaxWidth()
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = { onConfirm(pickedDate) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

/** Hour/minute logged-time entry dialog shared by the review and edit sheets. */
@Composable
internal fun SheetTimePickerDialog(
    initialTime: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit
) {
    var hourText by remember(initialTime) { mutableStateOf(initialTime.hour.toString().padStart(2, '0')) }
    var minuteText by remember(initialTime) { mutableStateOf(initialTime.minute.toString().padStart(2, '0')) }

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.label_time), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FudGlassTextField(
                value = hourText,
                onValueChange = { hourText = it.filter(Char::isDigit).take(2) },
                placeholder = stringResource(R.string.placeholder_hour),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FudGlassTextField(
                value = minuteText,
                onValueChange = { minuteText = it.filter(Char::isDigit).take(2) },
                placeholder = stringResource(R.string.placeholder_minute),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = {
                val hour = hourText.toIntOrNull()?.coerceIn(0, 23) ?: initialTime.hour
                val minute = minuteText.toIntOrNull()?.coerceIn(0, 59) ?: initialTime.minute
                onConfirm(LocalTime.of(hour, minute))
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

internal fun sheetMealIcon(meal: MealType): ImageVector = when (meal) {
    MealType.BREAKFAST -> Icons.Filled.WbTwilight
    MealType.LUNCH -> Icons.Filled.WbSunny
    MealType.DINNER -> Icons.Filled.Bedtime
    MealType.SNACK -> Icons.Filled.LocalCafe
    MealType.OTHER -> Icons.Filled.Restaurant
}

internal fun sheetFormatGrams(value: Double): String =
    if (value == value.toInt().toDouble()) value.toInt().toString()
    else String.format("%.1f", value)
