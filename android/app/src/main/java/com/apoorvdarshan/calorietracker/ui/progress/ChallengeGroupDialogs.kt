package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ChallengeGroupInvite
import com.apoorvdarshan.calorietracker.models.ChallengeGroupName
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportReason
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog

/** What the dialogs do; does nothing by default, for previews. */
internal class ChallengeGroupDialogActions(
    val dismiss: () -> Unit = {},
    val edited: () -> Unit = {},
    val create: (String) -> Unit = {},
    val rename: (ChallengeGroupDialog.Rename, String) -> Unit = { _, _ -> },
    val preview: (String) -> Unit = {},
    val join: () -> Unit = {},
    val confirm: (ChallengeGroupDialog) -> Unit = {},
    val report: (ChallengeGroupDialog.Report, WeeklyChallengeReportReason, String) -> Unit = { _, _, _ -> }
)

/** The dialog that is open, for someone with a challenge profile. */
@Composable
internal fun ChallengeGroupDialogs(ui: ChallengeGroupsUiState, actions: ChallengeGroupDialogActions) {
    when (val dialog = ui.dialog) {
        null -> Unit
        ChallengeGroupDialog.Create -> NameDialog(
            title = R.string.challenge_group_create, confirm = R.string.action_save,
            initial = "", ui, actions, onConfirm = actions.create
        )
        is ChallengeGroupDialog.Rename -> NameDialog(
            title = R.string.challenge_group_rename, confirm = R.string.action_save,
            initial = dialog.group.name, ui, actions, onConfirm = { actions.rename(dialog, it) }
        )
        is ChallengeGroupDialog.Join -> JoinDialog(dialog.code, ui, actions)
        is ChallengeGroupDialog.NewCode -> ConfirmDialog(
            title = stringResource(R.string.challenge_group_new_code_title),
            message = stringResource(R.string.challenge_group_new_code_message),
            confirm = R.string.challenge_group_new_code, ui, actions
        )
        is ChallengeGroupDialog.Leave -> ConfirmDialog(
            title = stringResource(R.string.challenge_group_leave_title),
            message = stringResource(
                when {
                    dialog.group.memberCount <= 1 -> R.string.challenge_group_leave_last_message
                    dialog.group.isOwner -> R.string.challenge_group_leave_owner_message
                    else -> R.string.challenge_group_leave_message
                }
            ),
            confirm = R.string.challenge_group_leave, ui, actions
        )
        is ChallengeGroupDialog.Delete -> ConfirmDialog(
            title = stringResource(R.string.challenge_group_delete_title),
            message = stringResource(R.string.challenge_group_delete_message),
            confirm = R.string.challenge_group_delete, ui, actions
        )
        is ChallengeGroupDialog.Remove -> ConfirmDialog(
            title = stringResource(R.string.challenge_group_remove_title, dialog.member.displayName),
            message = stringResource(R.string.challenge_group_remove_message),
            confirm = R.string.challenge_group_remove, ui, actions
        )
        is ChallengeGroupDialog.Report -> ReportParticipantDialog(
            row = dialog.member.row(), isBusy = ui.isMutating, error = ui.dialogError?.message,
            onDismiss = actions.dismiss, onReport = { reason, details -> actions.report(dialog, reason, details) }
        )
        is ChallengeGroupDialog.Reported -> GlassAlertDialog(
            onDismissRequest = actions.dismiss,
            title = { Text(stringResource(R.string.challenge_report_sent_title)) },
            text = { Text(stringResource(R.string.challenge_report_sent_message, dialog.name)) },
            confirmButton = {
                TextButton(onClick = actions.dismiss) { Text(stringResource(R.string.action_done)) }
            }
        )
    }
}

@Composable
private fun NameDialog(
    @StringRes title: Int,
    @StringRes confirm: Int,
    initial: String,
    ui: ChallengeGroupsUiState,
    actions: ChallengeGroupDialogActions,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val valid = ChallengeGroupName.normalized(name) != null
    ActionDialog(stringResource(title), stringResource(confirm), enabled = valid, ui, actions, { onConfirm(name) }) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                actions.edited()
            },
            enabled = !ui.isMutating,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.challenge_group_name)) },
            isError = name.isNotBlank() && !valid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(name) })
        )
    }
}

/** Asks for the code, shows the group it leads to, and only then joins. */
@Composable
private fun JoinDialog(initial: String, ui: ChallengeGroupsUiState, actions: ChallengeGroupDialogActions) {
    var code by rememberSaveable(initial) { mutableStateOf(ChallengeGroupInvite.shown(initial)) }
    val found = ui.preview?.second
    ActionDialog(
        title = stringResource(R.string.challenge_group_join),
        confirm = stringResource(
            when {
                found == null -> R.string.action_continue
                found.alreadyMember -> R.string.challenge_group_open
                else -> R.string.challenge_group_join_action
            }
        ),
        enabled = found != null || code.isNotBlank(),
        ui, actions,
        onConfirm = { if (found == null) actions.preview(code) else actions.join() }
    ) {
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = ChallengeGroupInvite.typed(it)
                actions.edited()
            },
            enabled = !ui.isMutating,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.challenge_group_code)) },
            // The same words as when it's wrong, which then stand below in red.
            supportingText = if (found != null || ui.dialogError == ChallengeGroupsError.CODE_SHAPE) null else {
                { Text(stringResource(R.string.challenge_group_error_code_shape)) }
            },
            isError = ui.dialogError == ChallengeGroupsError.CODE || ui.dialogError == ChallengeGroupsError.CODE_SHAPE,
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { if (found == null) actions.preview(code) })
        )
        if (found != null) {
            Column {
                Text(found.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(memberCount(found.memberCount), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (found.alreadyMember) Text(stringResource(R.string.challenge_group_already_member))
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    @StringRes confirm: Int,
    ui: ChallengeGroupsUiState,
    actions: ChallengeGroupDialogActions
) {
    val dialog = ui.dialog ?: return
    ActionDialog(title, stringResource(confirm), true, ui, actions, { actions.confirm(dialog) }, destructive = true) {
        Text(message)
    }
}

@Composable
private fun ActionDialog(
    title: String,
    confirm: String,
    enabled: Boolean,
    ui: ChallengeGroupsUiState,
    actions: ChallengeGroupDialogActions,
    onConfirm: () -> Unit,
    destructive: Boolean = false,
    content: @Composable () -> Unit
) {
    GlassAlertDialog(
        onDismissRequest = { if (!ui.isMutating) actions.dismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
                ui.dialogError?.let {
                    Text(
                        text = stringResource(it.message),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = enabled && !ui.isMutating) {
                if (destructive) {
                    Text(confirm, color = MaterialTheme.colorScheme.error)
                } else {
                    BusyActionLabel(confirm, ui.isMutating)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = actions.dismiss, enabled = !ui.isMutating) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
