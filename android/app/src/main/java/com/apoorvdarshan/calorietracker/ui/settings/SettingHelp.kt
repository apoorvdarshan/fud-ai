package com.apoorvdarshan.calorietracker.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions

/** The "i" beside a setting's name. Tapping it says what the setting does. */
@Composable
internal fun SettingHelpButton(
    title: String,
    help: String,
    tint: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(HelpButtonSize)) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = stringResource(R.string.settings_help_about, title),
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
    if (open) SettingHelpDialog(title, help) { open = false }
}

@Composable
internal fun SettingHelpDialog(title: String, help: String, onDismiss: () -> Unit) {
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            help,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        )
        FudGlassDialogActions(primaryText = stringResource(R.string.action_ok), onPrimary = onDismiss)
    }
}

/** A row's name, followed by its "i" when it has one. */
@Composable
internal fun SettingLabel(
    label: String,
    @StringRes help: Int?,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    val plain = MaterialTheme.typography.bodyLarge
    // Compound words, as in German, can be too long for a line; they get a hyphen where they wrap.
    val style = if (label.split(' ').any { it.length > 16 }) {
        plain.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)
    } else {
        plain
    }
    if (help == null) {
        Text(label, modifier = modifier, style = style, color = color)
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f, fill = false), style = style, color = color)
        SettingHelpButton(label, stringResource(help))
    }
}

internal val HelpButtonSize = 36.dp
