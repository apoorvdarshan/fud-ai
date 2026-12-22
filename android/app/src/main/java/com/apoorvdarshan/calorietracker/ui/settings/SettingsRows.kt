package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.UnfoldMore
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun SectionCard(title: String? = null, target: SettingsTarget? = null, content: @Composable () -> Unit) {
    Column(Modifier.settingsAnchor(target)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
            )
        }
        FudGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            padding = 0.dp
        ) {
            Column(Modifier.padding(vertical = 2.dp)) { content() }
        }
    }
}

@Composable
internal fun SettingsSubsectionHeader(
    title: String,
    icon: ImageVector,
    infoText: String
) {
    var showInfo by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.Calorie,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = AppColors.Calorie
        )
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = { showInfo = true },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.settings_info_about_format, title),
                tint = AppColors.Calorie,
                modifier = Modifier.size(20.dp)
            )
        }
    }

    if (showInfo) {
        FudGlassDialog(onDismissRequest = { showInfo = false }) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = infoText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_done),
                onPrimary = { showInfo = false }
            )
        }
    }
}

@Composable
internal fun SettingRow(
    label: String,
    value: String,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    inlineMenu: Boolean = false,
    wrapValue: Boolean = false,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onClick: (() -> Unit)?
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingContent != null) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                leadingContent()
            }
            Spacer(Modifier.width(14.dp))
        } else if (icon != null) {
            FudIconBubble(icon = icon, size = 22.dp, iconSize = 14.dp)
            Spacer(Modifier.width(14.dp))
        }
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge
        )
        if (value.isNotEmpty()) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                maxLines = if (wrapValue) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                // Reserve room for the label, letting short values use only the space they need.
                modifier = Modifier.layout { measurable, constraints ->
                    val valueWidth = (constraints.maxWidth * 0.62f).toInt()
                    val result = measurable.measure(constraints.copy(maxWidth = valueWidth))
                    layout(result.width, result.height) { result.placeRelative(0, 0) }
                }.padding(start = 12.dp)
            )
        }
        if (onClick != null) Icon(
            when {
                inlineMenu -> Icons.Filled.UnfoldMore
                expanded == true -> Icons.Filled.ExpandLess
                expanded == false -> Icons.Filled.ExpandMore
                else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            modifier = if (inlineMenu) Modifier.size(18.dp) else Modifier
        )
    }
}

@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    icon: ImageVector? = null,
    subtitle: String? = null,
    switchModifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            FudIconBubble(icon = icon, size = 22.dp, iconSize = 14.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        GlassSwitch(checked = checked, onCheckedChange = onChange, modifier = switchModifier)
    }
}
