package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelIneligibility
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelInstallStatus
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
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
    val size = formatModelBytes(state.descriptor.totalBytes)
    val status = state.status
    val statusText = when {
        unavailableText != null -> "$unavailableText · $size"
        status == LocalModelInstallStatus.NotInstalled ->
            stringResource(R.string.settings_local_model_not_downloaded_format, size)
        status is LocalModelInstallStatus.Downloading -> stringResource(
            R.string.settings_local_model_downloading_format,
            ((status.downloadedBytes * 100L) / status.totalBytes.coerceAtLeast(1L)).coerceIn(0L, 100L)
        )
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        SettingRowFrame(
            label = state.descriptor.displayName,
            icon = Icons.Outlined.Memory,
            subtitle = listOfNotNull(statusText, ramRequirement.takeIf { it != unavailableText }).joinToString("\n")
        ) {}
        Column(
            Modifier.padding(start = SettingsTextInset, end = AppLayout.CardPadding)
        ) {
            if (unavailableText == null && status == LocalModelInstallStatus.Installed) {
                AppStatusTag(stringResource(R.string.settings_local_model_installed), icon = Icons.Filled.CheckCircle)
            }
            if (unavailableText == null && status is LocalModelInstallStatus.Failed) {
                SettingsNotice(status.message, color = MaterialTheme.colorScheme.error)
            }
            if (status is LocalModelInstallStatus.Downloading) {
                LinearProgressIndicator(
                    progress = { status.downloadedBytes.toFloat() / status.totalBytes.coerceAtLeast(1L).toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = AppColors.Calorie,
                    trackColor = AppColors.Calorie.copy(alpha = 0.14f)
                )
            }
            if (state.eligible || status != LocalModelInstallStatus.NotInstalled || state.keptBytes > 0L) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val delete = @Composable {
                        SettingsPillButton(
                            stringResource(R.string.action_delete), onDelete, color = MaterialTheme.colorScheme.error
                        )
                    }
                    when (status) {
                        is LocalModelInstallStatus.Downloading ->
                            SettingsPillButton(stringResource(R.string.action_cancel), onDelete)
                        LocalModelInstallStatus.Installed -> delete()
                        LocalModelInstallStatus.NotInstalled,
                        is LocalModelInstallStatus.Failed -> {
                            SettingsPillButton(stringResource(R.string.action_download), onDownload, enabled = state.eligible)
                            // An interrupted download keeps its bytes for resuming; Delete frees them.
                            if (state.keptBytes > 0L) delete()
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ModelLink(stringResource(R.string.settings_model_license_format, state.descriptor.licenseName)) {
                    uriHandler.openUri(state.descriptor.licenseUrl)
                }
                ModelLink(stringResource(R.string.settings_model_source)) { uriHandler.openUri(state.descriptor.sourceUrl) }
            }
        }
    }
}

@Composable
private fun ModelLink(text: String, onClick: () -> Unit) = TextButton(
    onClick = onClick,
    contentPadding = PaddingValues(0.dp),
    modifier = Modifier.width(IntrinsicSize.Max)
) {
    Text(text, color = AppColors.Calorie, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
}

private fun formatModelBytes(bytes: Long): String = if (bytes >= 1_000_000_000L) {
    String.format(Locale.US, "%.1f\u00A0GB", bytes / 1_000_000_000.0)
} else {
    String.format(Locale.US, "%.0f\u00A0MB", bytes / 1_000_000.0)
}
