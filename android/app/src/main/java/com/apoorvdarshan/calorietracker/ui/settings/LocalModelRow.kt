package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelIneligibility
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelInstallStatus
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelState
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalModelRow(
    state: LocalModelState,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val ramRequirement = state.descriptor.minimumMemoryClassGb?.let { ram ->
        if (ram == 8) stringResource(R.string.settings_model_requires_8gb)
        else stringResource(R.string.settings_model_requires_ram, ram)
    }
    val unavailableText = when (state.ineligibility) {
        LocalModelIneligibility.INSUFFICIENT_MEMORY -> ramRequirement
        LocalModelIneligibility.LOW_RAM_DEVICE ->
            stringResource(R.string.settings_model_low_ram_unsupported)
        LocalModelIneligibility.UNSUPPORTED_ABI ->
            stringResource(R.string.settings_model_processor_unsupported)
        null -> null
    }
    val statusText = unavailableText ?: when (val status = state.status) {
        LocalModelInstallStatus.NotInstalled -> stringResource(
            R.string.settings_local_model_not_downloaded_format,
            formatModelBytes(state.descriptor.totalBytes)
        )
        is LocalModelInstallStatus.Downloading -> stringResource(
            R.string.settings_local_model_downloading_format,
            ((status.downloadedBytes * 100L) / status.totalBytes.coerceAtLeast(1L)).coerceIn(0L, 100L)
        )
        LocalModelInstallStatus.Installed -> stringResource(R.string.settings_local_model_installed)
        is LocalModelInstallStatus.Failed -> status.message
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column {
            Text(
                state.descriptor.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                if (unavailableText == null) statusText
                else "$unavailableText · ${formatModelBytes(state.descriptor.totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (state.status is LocalModelInstallStatus.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                }
            )
            if (ramRequirement != null && ramRequirement != unavailableText) {
                Text(ramRequirement, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f))
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { uriHandler.openUri(state.descriptor.licenseUrl) },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(IntrinsicSize.Max).heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(
                        R.string.settings_model_license_format,
                        state.descriptor.licenseName
                    ),
                    color = AppColors.Calorie,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            TextButton(
                onClick = { uriHandler.openUri(state.descriptor.sourceUrl) },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(IntrinsicSize.Max).heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(R.string.settings_model_source),
                    color = AppColors.Calorie,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        if (state.eligible || state.status != LocalModelInstallStatus.NotInstalled || state.keptBytes > 0L) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                when (val status = state.status) {
                    is LocalModelInstallStatus.Downloading -> {
                        CircularProgressIndicator(
                            progress = {
                                status.downloadedBytes.toFloat() / status.totalBytes.coerceAtLeast(1L).toFloat()
                            },
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.Calorie
                        )
                        TextButton(onClick = onDelete) { Text(stringResource(R.string.action_cancel)) }
                    }
                    LocalModelInstallStatus.Installed ->
                        TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
                    LocalModelInstallStatus.NotInstalled,
                    is LocalModelInstallStatus.Failed -> {
                        TextButton(onClick = onDownload, enabled = state.eligible) {
                            Text(stringResource(R.string.action_download))
                        }
                        // An interrupted download keeps its bytes for resuming; Delete frees them.
                        if (state.keptBytes > 0L) {
                            TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
                        }
                    }
                }
            }
        }
    }
}

private fun formatModelBytes(bytes: Long): String = if (bytes >= 1_000_000_000L) {
    String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
} else {
    String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
}
