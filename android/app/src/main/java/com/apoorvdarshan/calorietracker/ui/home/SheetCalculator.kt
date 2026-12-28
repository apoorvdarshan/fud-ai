package com.apoorvdarshan.calorietracker.ui.home

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.apoorvdarshan.calorietracker.models.ServingAmountExpression
import com.apoorvdarshan.calorietracker.models.SumRule
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

// Sums in the food number boxes. The row of keys is the one below Quantity.

/** Which number box of a food screen has the cursor. The row of keys belongs to that box alone. */
@Stable
internal class CalculatorState {
    var box: SumBox? by mutableStateOf(null)

    /** Saving waits for the rest of a sum like "250−". Leaving the box puts its last amount back. */
    val hasUnfinishedSum: Boolean by derivedStateOf { box?.isUnfinished == true }
}

/**
 * A number box that takes sums. It keeps what is typed; [onEdit] only hears of amounts, so
 * "250−30" reaches the food as 250, 247 and 220, and "250−" not at all.
 */
@Stable
internal class SumBox(val label: String, initial: TextFieldValue, val focus: FocusRequester = FocusRequester()) {
    var draft by mutableStateOf(initial)
        private set

    /** The amount the food has, as the box shows it. */
    var value = initial.text
    var rule = SumRule.macro
    var filter: (String) -> String = { it }
    var onEdit: (String) -> Unit = {}

    val isUnfinished: Boolean get() = rule.settled(draft.text) == null
    val result: String? get() = rule.result(draft.text)

    fun type(typed: TextFieldValue) {
        val text = filter(typed.text)
        val changed = text != draft.text
        draft = if (text == typed.text) typed else typed.copy(text = text)
        if (changed) rule.settled(text)?.let(onEdit)
    }

    /** Types [text] with a key of the row. */
    fun replace(text: String) = type(cursorBehind(text))

    /** "=" */
    fun workOut() {
        result?.let(::replace)
    }

    /** The result, or the last amount when the sum has none. */
    fun finish() {
        val text = draft.text
        val settled = rule.settled(text)
        if (settled == null) show(value) else if (settled != text) replace(settled)
    }

    /** Shows what the food has, without an edit. */
    fun show(text: String) {
        if (draft.text != text) draft = cursorBehind(text)
    }

    companion object {
        /** The cursor waits behind the number. */
        fun cursorBehind(text: String) = TextFieldValue(text, TextRange(text.length))

        fun saver(label: String, focus: FocusRequester): Saver<SumBox, Any> = Saver(
            save = { box -> with(TextFieldValue.Saver) { save(box.draft) } },
            restore = { saved -> TextFieldValue.Saver.restore(saved)?.let { SumBox(label, it, focus) } }
        )
    }
}

/** The box for [value]. While the cursor is in it, it is [calculator]'s. */
@Composable
internal fun rememberSumBox(
    label: String,
    value: String,
    rule: SumRule,
    calculator: CalculatorState,
    filter: (String) -> String = { it },
    focus: FocusRequester = remember { FocusRequester() },
    onEdit: (String) -> Unit
): SumBox {
    val box = rememberSaveable(label, focus, saver = SumBox.saver(label, focus)) {
        SumBox(label, SumBox.cursorBehind(value), focus)
    }
    SideEffect {
        box.value = value
        box.rule = rule
        box.filter = filter
        box.onEdit = onEdit
    }
    val focused = calculator.box === box
    // A new weight or serving changes the numbers that aren't being typed in.
    LaunchedEffect(value, focused) { if (!focused) box.show(value) }
    DisposableEffect(box) { onDispose { if (calculator.box === box) calculator.box = null } }
    return box
}

internal fun Modifier.sumBox(box: SumBox, calculator: CalculatorState): Modifier = this
    .focusRequester(box.focus)
    .onFocusChanged {
        if (it.isFocused) calculator.box = box else if (calculator.box === box) calculator.box = null
    }

/** The keyboard's Done takes the result and closes the keyboard, as before. */
internal val SumBox.keyboardActions: KeyboardActions
    get() = KeyboardActions(onDone = {
        finish()
        defaultKeyboardAction(ImeAction.Done)
    })

/** Keeps "100÷4" in that order in Arabic, where it would read "4÷100", and the number on its side. */
@Composable
internal fun TextStyle.forSums(): TextStyle =
    if (LocalLayoutDirection.current == LayoutDirection.Ltr) this else copy(
        textDirection = TextDirection.Ltr,
        textAlign = if (textAlign == TextAlign.End) TextAlign.Left else TextAlign.Right
    )

/**
 * For a dialog with number boxes: with safeDrawingPadding it gets smaller above the keyboard, so its
 * buttons stay in reach. Others slide up and leave the buttons below it.
 */
internal val AboveKeyboardDialog = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

/** Has the window of an [AboveKeyboardDialog] hear how tall the keyboard is, and not slide up. */
@Composable
internal fun ListenForKeyboard() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    @Suppress("DEPRECATION")
    SideEffect { window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
}

/** The keys for the box with the cursor. Shown right below it, so they scroll into view with it. */
@Composable
internal fun SheetCalculatorRow(calculator: CalculatorState, contentPadding: PaddingValues = PaddingValues()) {
    val box = calculator.box ?: return
    val intoView = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    val view = LocalView.current
    LaunchedEffect(box, keyboard) {
        intoView.bringIntoView()
        // Once more when the keyboard has come up and taken its room.
        withTimeoutOrNull(3_000) {
            while (ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) != true) delay(50)
        } ?: return@LaunchedEffect
        delay(400)
        intoView.bringIntoView()
    }
    SheetCalculatorKeys(
        text = box.draft.text,
        result = box.result,
        onText = {
            box.replace(it)
            box.focus.requestFocus()
        },
        onEquals = {
            box.workOut()
            box.focus.requestFocus()
        },
        stacked = stacksForLargeText,
        equalsWeight = 1.6f,
        modifier = Modifier.bringIntoViewRequester(intoView).padding(contentPadding)
    )
}

/** C, the operators and "=", which shows the [result] of [text] so far. */
@Composable
internal fun SheetCalculatorKeys(
    text: String,
    result: String?,
    onText: (String) -> Unit,
    onEquals: () -> Unit,
    modifier: Modifier = Modifier,
    /** Gives "=" a line of its own. */
    stacked: Boolean = false,
    /** How much wider than the others "=" is, so "= 1350" fits in a dialog. */
    equalsWeight: Float = 1f
) {
    val equals = @Composable { row: RowScope ->
        with(row) { SheetCalculatorKey(result?.let { "= $it" } ?: "=", emphasized = true, weight = equalsWeight, onClick = onEquals) }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SheetCalculatorKey("C") { onText("") }
            for (operation in listOf('+', '−', '×', '÷')) {
                SheetCalculatorKey(operation.toString()) {
                    onText(ServingAmountExpression.appendOperator(text, operation))
                }
            }
            if (!stacked) equals(this)
        }
        if (stacked) Row { equals(this) }
    }
}

@Composable
private fun RowScope.SheetCalculatorKey(
    label: String,
    emphasized: Boolean = false,
    weight: Float = 1f,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(weight)
            .height(40.dp)
            .clip(SheetFieldShape)
            .background(if (emphasized) AppColors.Calorie else sheetFill)
            .clickable(onClick = onClick)
    ) {
        Text(
            label,
            color = if (emphasized) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface,
            fontSize = when {
                label.length > 7 -> 12.sp
                label.length > 4 -> 14.sp
                else -> 17.sp
            },
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
