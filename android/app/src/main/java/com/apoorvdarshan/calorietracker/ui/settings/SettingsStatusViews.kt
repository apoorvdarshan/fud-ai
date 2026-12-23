package com.apoorvdarshan.calorietracker.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** Something in the way of a setting: a coloured mark and readable text. */
@Composable
internal fun SettingsNotice(text: String, modifier: Modifier = Modifier, color: Color = AppMeaning.Warning) = Row(
    modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(18.dp), tint = color)
    Text(text, fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
}

/** A small button inside a card. */
@Composable
internal fun SettingsPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = AppColors.Calorie
) = TextButton(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = CircleShape,
    colors = ButtonDefaults.textButtonColors(
        containerColor = color.copy(alpha = 0.12f),
        contentColor = color,
        disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        disabledContentColor = settingsGrey
    ),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) {
    Text(text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
}

/** A row that does something right away, red when it deletes. */
@Composable
internal fun SettingsActionRow(
    label: String,
    icon: ImageVector,
    destructive: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    @StringRes help: Int? = null,
    onClick: () -> Unit
) = SettingRow(
    label, "", icon,
    help = help,
    color = if (destructive) MaterialTheme.colorScheme.error else AppColors.Calorie,
    labelColor = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
    enabled = enabled,
    busy = busy,
    showArrow = false,
    onClick = onClick
)

/** A text field inside a card, under its name. */
@Composable
internal fun SettingsFieldRow(
    label: String,
    icon: ImageVector,
    trailing: @Composable () -> Unit = {},
    field: @Composable () -> Unit
) = Column {
    SettingRowFrame(label, icon = icon) { trailing() }
    Box(Modifier.padding(horizontal = AppLayout.CardPadding).padding(bottom = 10.dp)) { field() }
}

@Composable
internal fun MissingKeyTag() = AppStatusTag(
    stringResource(R.string.model_missing), icon = Icons.Filled.Warning, color = AppMeaning.Warning
)
