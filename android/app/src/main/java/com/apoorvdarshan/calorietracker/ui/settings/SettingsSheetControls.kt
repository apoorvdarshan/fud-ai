package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/**
 * A setting's sheet: its title, the wheel on a card, Save, and under it what else can be done.
 * The host sheet gives the side margins.
 */
@Composable
internal fun WheelSheet(
    title: String,
    canSave: Boolean = true,
    onSave: () -> Unit,
    /** Stands above the card, such as the unit switch. */
    header: @Composable () -> Unit = {},
    extra: @Composable () -> Unit = {},
    wheel: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        AppSectionTitle(title)
        header()
        AppCard(padding = PaddingValues(horizontal = 12.dp), content = wheel)
        SaveButton(enabled = canSave, onClick = onSave)
        extra()
    }
}

@Composable
internal fun TextFieldSheet(
    title: String,
    initial: String,
    placeholder: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onSave: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        AppSectionTitle(title)
        FudGlassTextField(
            value = value,
            onValueChange = { value = it },
            placeholder = placeholder,
            singleLine = true,
            keyboardOptions = keyboardOptions,
            modifier = Modifier.fillMaxWidth()
        )
        SaveButton { onSave(value.trim()) }
    }
}

@Composable
internal fun SaveButton(enabled: Boolean = true, onClick: () -> Unit) =
    AppPrimaryButton(stringResource(R.string.action_save), onClick, enabled = enabled)

/** A quiet action under the main one, such as clearing the value. */
@Composable
internal fun SettingsTextButton(text: String, color: Color = AppColors.Calorie, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
