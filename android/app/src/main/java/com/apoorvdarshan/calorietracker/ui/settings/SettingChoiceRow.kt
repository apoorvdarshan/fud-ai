package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun InlinePicker(
    label: String, value: String, icon: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    @StringRes help: Int? = null,
    options: @Composable ColumnScope.(close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingRow(label, value, leadingContent = icon, inlineMenu = true, wrapValue = true,
            modifier = modifier, help = help) { open = true }
        Box(Modifier.align(Alignment.BottomEnd)) {
            GlassDropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp)) {
                options { open = false }
            }
        }
    }
}

@Composable
internal fun MenuOption(
    title: String, selected: Boolean, provider: AIProvider? = null, enabled: Boolean = true,
    subtitle: String? = null, leading: (@Composable () -> Unit)? = null, choose: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(title)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, enabled = enabled, onClick = choose,
        leadingIcon = leading ?: provider?.let { { AIProviderBrandIcon(it, Modifier.size(20.dp)) } },
        trailingIcon = if (selected) {
            { Icon(Icons.Filled.Check, stringResource(R.string.sheet_selected_a11y), tint = AppColors.Calorie) }
        } else null
    )
}

@Composable
internal fun <T> SettingChoiceRow(
    label: String,
    selection: T,
    options: List<T>,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    optionLabel: @Composable (T) -> String,
    subtitle: (@Composable (T) -> String?)? = null,
    optionIcon: ((T) -> ImageVector)? = null,
    @StringRes help: Int? = null,
    color: Color = AppColors.Calorie,
    onSelect: (T) -> Unit
) {
    InlinePicker(label, optionLabel(selection), icon?.let {
        { Icon(it, null, Modifier.size(22.dp), tint = color) }
    }, modifier, help) { close ->
        for (option in options) {
            MenuOption(optionLabel(option), option == selection, subtitle = subtitle?.invoke(option),
                leading = optionIcon?.let { { Icon(it(option), null, tint = AppColors.Calorie) } }) {
                close()
                onSelect(option)
            }
        }
    }
}
