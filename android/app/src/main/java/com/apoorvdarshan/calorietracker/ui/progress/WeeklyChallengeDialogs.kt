package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeProfileValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportReason
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeSocialPlatform
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch

@Composable
internal fun ChallengeProfileDialog(
    existing: WeeklyChallengePublicProfile?,
    isBusy: Boolean,
    error: WeeklyChallengeUiError?,
    onDismiss: () -> Unit,
    /** How the switch starts for someone new. */
    publicByDefault: Boolean = true,
    onSubmit: (
        name: String,
        platform: WeeklyChallengeSocialPlatform?,
        handle: String,
        acceptedRules: Boolean,
        eligibilityAccepted: Boolean,
        publicLeaderboard: Boolean
    ) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var displayName by remember(existing) { mutableStateOf(existing?.displayName.orEmpty()) }
    var socialPlatform by remember(existing) { mutableStateOf(existing?.socialPlatform) }
    var handle by remember(existing) { mutableStateOf(existing?.socialHandle.orEmpty()) }
    var publicLeaderboard by remember(existing) {
        mutableStateOf(existing?.publicLeaderboard ?: publicByDefault)
    }
    var rulesAccepted by remember { mutableStateOf(false) }
    var eligibilityAccepted by remember { mutableStateOf(false) }

    val isCreating = existing == null
    val nameValid = WeeklyChallengeProfileValidator.validDisplayName(displayName)
    val handleValid = socialPlatform?.let {
        WeeklyChallengeProfileValidator.validHandle(it, handle)
    } ?: true
    val canSubmit = nameValid && handleValid && !isBusy &&
        (!isCreating || (rulesAccepted && eligibilityAccepted))

    GlassAlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (isCreating) R.string.challenge_join_title else R.string.challenge_edit_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                error?.let {
                    Text(
                        text = stringResource(it.messageRes()),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.challenge_display_name_label)) },
                    supportingText = {
                        Text(
                            stringResource(
                                if (displayName.isEmpty() || nameValid) {
                                    R.string.challenge_display_name_help
                                } else {
                                    R.string.challenge_display_name_error
                                }
                            )
                        )
                    },
                    isError = displayName.isNotEmpty() && !nameValid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                )
                Text(
                    text = stringResource(R.string.challenge_social_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = socialPlatform == null,
                        enabled = !isBusy,
                        onClick = {
                            socialPlatform = null
                            handle = ""
                        },
                        label = { Text(stringResource(R.string.challenge_social_none)) }
                    )
                    WeeklyChallengeSocialPlatform.entries.forEach { platform ->
                        FilterChip(
                            selected = socialPlatform == platform,
                            enabled = !isBusy,
                            onClick = {
                                socialPlatform = platform
                                handle = if (existing?.socialPlatform == platform) {
                                    existing.socialHandle.orEmpty()
                                } else {
                                    ""
                                }
                            },
                            label = { Text(stringResource(platform.labelRes())) }
                        )
                    }
                }
                socialPlatform?.let { platform ->
                    OutlinedTextField(
                        value = handle,
                        onValueChange = { handle = it },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.challenge_handle_label)) },
                        prefix = { Text("@") },
                        supportingText = {
                            Text(
                                stringResource(
                                    if (handle.isEmpty() || handleValid) {
                                        R.string.challenge_handle_help
                                    } else if (platform == WeeklyChallengeSocialPlatform.X) {
                                        R.string.challenge_x_handle_error
                                    } else {
                                        R.string.challenge_instagram_handle_error
                                    }
                                )
                            )
                        },
                        isError = handle.isNotEmpty() && !handleValid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                    )
                }
                PublicLeaderboardSwitch(publicLeaderboard, { publicLeaderboard = it }, enabled = !isBusy)
                Text(
                    text = stringResource(R.string.challenge_what_others_see),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.challenge_what_others_see_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isCreating) {
                    HorizontalDivider()
                    ConsentRow(
                        checked = rulesAccepted,
                        onCheckedChange = { rulesAccepted = it },
                        label = stringResource(R.string.challenge_rules_consent),
                        enabled = !isBusy
                    )
                    TextButton(
                        onClick = { uriHandler.openUri(COMMUNITY_RULES_URL) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isBusy
                    ) {
                        Text(stringResource(R.string.challenge_read_community_rules))
                    }
                    ConsentRow(
                        checked = eligibilityAccepted,
                        onCheckedChange = { eligibilityAccepted = it },
                        label = stringResource(R.string.challenge_age_consent),
                        enabled = !isBusy
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSubmit(
                        displayName,
                        socialPlatform,
                        handle,
                        rulesAccepted,
                        eligibilityAccepted,
                        publicLeaderboard
                    )
                },
                enabled = canSubmit
            ) {
                BusyActionLabel(
                    label = stringResource(
                        if (isCreating) R.string.challenge_join_action else R.string.action_save
                    ),
                    isBusy = isBusy
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun PublicLeaderboardSwitch(on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.challenge_group_show_public), style = MaterialTheme.typography.labelLarge)
            Text(
                text = stringResource(R.string.challenge_group_show_public_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GlassSwitch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun BusyActionLabel(label: String, isBusy: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
        }
        Text(label)
    }
}

@Composable
private fun ConsentRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    enabled: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            modifier = Modifier.padding(top = 11.dp),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
internal fun LeaveChallengeDialog(
    isBusy: Boolean,
    isInGroups: Boolean,
    onDismiss: () -> Unit,
    onLeave: () -> Unit
) {
    GlassAlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.challenge_leave_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.challenge_leave_message))
                if (isInGroups) Text(stringResource(R.string.challenge_group_leave_challenge_note))
            }
        },
        confirmButton = {
            TextButton(onClick = onLeave, enabled = !isBusy) {
                Text(
                    stringResource(R.string.challenge_leave_confirm),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun ReportParticipantDialog(
    row: WeeklyChallengeLeaderboardRow,
    isBusy: Boolean,
    /** Why the last try failed. */
    @StringRes error: Int?,
    onDismiss: () -> Unit,
    onReport: (WeeklyChallengeReportReason, String) -> Unit
) {
    var reason by remember { mutableStateOf(WeeklyChallengeReportReason.INAPPROPRIATE_NAME) }
    var details by remember { mutableStateOf("") }
    val detailsLength = details.codePointCount(0, details.length)
    GlassAlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.challenge_report_title, row.displayName)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                error?.let {
                    Text(
                        text = stringResource(it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = stringResource(R.string.challenge_report_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                WeeklyChallengeReportReason.entries.forEach { option ->
                    FilterChip(
                        selected = reason == option,
                        enabled = !isBusy,
                        onClick = { reason = option },
                        label = { Text(stringResource(option.labelRes())) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { candidate ->
                        val sanitized = WeeklyChallengeReportValidator.sanitizedInput(candidate)
                        if (WeeklyChallengeReportValidator.validDetails(sanitized)) {
                            details = sanitized
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.challenge_report_details)) },
                    supportingText = {
                        Text(stringResource(R.string.challenge_character_count, detailsLength, 300))
                    },
                    minLines = 3,
                    maxLines = 5
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onReport(reason, details) }, enabled = !isBusy) {
                BusyActionLabel(
                    label = stringResource(R.string.challenge_report_submit),
                    isBusy = isBusy
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun BlockParticipantDialog(
    row: WeeklyChallengeLeaderboardRow,
    onDismiss: () -> Unit,
    onBlock: () -> Unit
) {
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.challenge_block_title, row.displayName)) },
        text = { Text(stringResource(R.string.challenge_block_message)) },
        confirmButton = {
            TextButton(onClick = onBlock) {
                Text(
                    stringResource(R.string.challenge_block_action),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
internal fun ManageBlockedDialog(
    blocked: Map<String, String>,
    onDismiss: () -> Unit,
    onUnblock: (String) -> Unit
) {
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.challenge_blocked_title)) },
        text = {
            if (blocked.isEmpty()) {
                Text(stringResource(R.string.challenge_blocked_empty))
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(blocked.entries.toList(), key = { it.key }) { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.value,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = { onUnblock(item.key) }) {
                                Text(stringResource(R.string.challenge_unblock_action))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

internal fun WeeklyChallengeSocialPlatform.labelRes(): Int = when (this) {
    WeeklyChallengeSocialPlatform.X -> R.string.challenge_social_x
    WeeklyChallengeSocialPlatform.INSTAGRAM -> R.string.challenge_social_instagram
}

private fun WeeklyChallengeReportReason.labelRes(): Int = when (this) {
    WeeklyChallengeReportReason.INAPPROPRIATE_NAME -> R.string.challenge_report_inappropriate_name
    WeeklyChallengeReportReason.IMPERSONATION -> R.string.challenge_report_impersonation
    WeeklyChallengeReportReason.SPAM -> R.string.challenge_report_spam
    WeeklyChallengeReportReason.UNSAFE_CONTENT -> R.string.challenge_report_unsafe_content
    WeeklyChallengeReportReason.OTHER -> R.string.challenge_report_other
}

internal fun WeeklyChallengeUiError.messageRes(): Int = when (this) {
    WeeklyChallengeUiError.NETWORK -> R.string.challenge_error_network
    WeeklyChallengeUiError.AUTH -> R.string.challenge_error_auth
    WeeklyChallengeUiError.SERVER -> R.string.challenge_error_server
    WeeklyChallengeUiError.VALIDATION -> R.string.challenge_error_validation
}

private const val COMMUNITY_RULES_URL = "https://fud-ai.app/terms.html#community-rules"
