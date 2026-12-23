package com.apoorvdarshan.calorietracker.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import com.apoorvdarshan.calorietracker.services.hosted.HostedPlan
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.services.hosted.RestoreOutcome
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.launch

/** Settings → AI Access: BYOK vs Hosted (Plus/Pro), plan and usage, purchases. */
@Composable
internal fun AiAccessSettings(container: AppContainer) {
    val billing = container.billing
    val router = container.hostedUi
    val mode by container.prefs.aiAccessMode.collectAsState(initial = AiAccessMode.BYOK)
    val entitlement by billing.entitlement.collectAsState()
    val snapshot by container.hostedQuota.snapshot.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    var restoreMessage by remember { mutableStateOf<String?>(null) }

    // Read here so the numbers below follow every snapshot the Worker reports.
    val freeScansLeft = remember(snapshot) { container.hostedQuota.freeActionsRemaining }

    LaunchedEffect(Unit) {
        billing.refreshCustomerInfo()
        billing.loadOfferings()
    }
    // Without a plan, hosted mode still has numbers to show: the free scans.
    LaunchedEffect(entitlement.isEntitled, mode) {
        if (entitlement.isEntitled || mode == AiAccessMode.HOSTED) container.hostedQuota.refresh()
    }

    fun selectMode(target: AiAccessMode) {
        if (target == mode) return
        if (target == AiAccessMode.HOSTED && !entitlement.isEntitled && freeScansLeft == 0) {
            // Without a plan, hosted runs on the free scans while any are left. After that
            // it needs a plan; the paywall switches the mode after a purchase.
            router.show(HostedPrompt.Paywall)
            return
        }
        scope.launch { container.prefs.setAiAccessMode(target) }
    }

    val restoredText = stringResource(R.string.hosted_restore_success)
    val noneText = stringResource(R.string.hosted_restore_none)
    val failedText = stringResource(R.string.hosted_restore_failed)

    Column(verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)) {
        SectionCard(title = stringResource(R.string.hosted_mode_title), footer = stringResource(R.string.hosted_mode_footer)) {
            ModeOption(stringResource(R.string.hosted_mode_byok), mode == AiAccessMode.BYOK) { selectMode(AiAccessMode.BYOK) }
            SettingsDivider(AppLayout.CardPadding)
            ModeOption(stringResource(R.string.hosted_mode_hosted), mode == AiAccessMode.HOSTED) { selectMode(AiAccessMode.HOSTED) }
        }

        if (mode == AiAccessMode.HOSTED) {
            val plan = entitlement.plan
            val today = container.hostedQuota.snapshotFor(plan)
            SectionCard(footer = stringResource(R.string.hosted_usage_footer)) {
                SettingRow(
                    stringResource(R.string.hosted_plan_label), "", Icons.Outlined.WorkspacePremium,
                    trailing = { AppStatusTag(planLabel(plan), color = AppColors.Calorie) }, onClick = null
                )
                if (!entitlement.isEntitled) {
                    SettingsDivider()
                    NumberRow(stringResource(R.string.hosted_free_scans_left_label), freeScansLeft.toString(), Icons.Outlined.CameraAlt)
                }
                entitlement.trialEndsAt?.let { end ->
                    SettingsDivider()
                    SettingRow(
                        stringResource(R.string.hosted_trial_ends), java.text.DateFormat.getDateTimeInstance().format(end),
                        Icons.Outlined.Event, wrapValue = true, onClick = null
                    )
                }
                // The daily allowance and the credits are a plan's; credits are spent only
                // while one is active.
                if (entitlement.isEntitled) {
                    SettingsDivider()
                    NumberRow(
                        stringResource(R.string.hosted_today_label),
                        stringResource(R.string.hosted_today_value, today.dailyUsed, today.dailyLimit),
                        Icons.Outlined.BarChart
                    )
                    SettingsDivider()
                    NumberRow(stringResource(R.string.hosted_credits_label), (snapshot?.creditBank ?: 0).toString(), Icons.Outlined.Bolt)
                }
            }
        }

        val plans = stringResource(if (entitlement.isEntitled) R.string.hosted_change_plan else R.string.hosted_view_plans)
        val showPlans = { router.show(HostedPrompt.Paywall) }
        if (mode == AiAccessMode.HOSTED) AppPrimaryButton(plans, showPlans)
        SectionCard {
            if (mode != AiAccessMode.HOSTED) {
                SettingRow(plans, "", icon = Icons.Outlined.WorkspacePremium, onClick = showPlans)
                SettingsDivider()
            }
            if (entitlement.isEntitled) {
                SettingRow(stringResource(R.string.hosted_buy_credits), "", icon = Icons.Outlined.AddShoppingCart) {
                    router.show(HostedPrompt.Credits)
                }
                SettingsDivider()
                SettingRow(stringResource(R.string.hosted_manage_subscription), "", icon = Icons.Outlined.ManageAccounts) {
                    val url = entitlement.managementUrl
                        ?: HostedAiConstants.manageSubscriptionsUrl(entitlement.subscriptionId)
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
                SettingsDivider()
            }
            SettingsActionRow(stringResource(R.string.hosted_restore), Icons.Outlined.Restore, busy = restoring) {
                restoring = true
                scope.launch {
                    restoreMessage = when (billing.restore()) {
                        RestoreOutcome.Restored -> restoredText
                        RestoreOutcome.NothingToRestore -> noneText
                        RestoreOutcome.Failed -> failedText
                    }
                    restoring = false
                }
            }
        }
    }

    restoreMessage?.let { text ->
        FudGlassDialog(onDismissRequest = { restoreMessage = null }) {
            Text(stringResource(R.string.hosted_restore), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            FudGlassDialogActions(primaryText = stringResource(R.string.action_ok), onPrimary = { restoreMessage = null })
        }
    }
}

@Composable
private fun planLabel(plan: HostedPlan): String = stringResource(
    when (plan) {
        HostedPlan.NONE -> R.string.hosted_plan_none
        HostedPlan.PLUS -> R.string.hosted_plan_plus
        HostedPlan.PRO -> R.string.hosted_plan_pro
    }
)

@Composable
private fun ModeOption(label: String, selected: Boolean, onSelect: () -> Unit) = SettingRowFrame(
    label, Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
) {
    if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
}

/** A count that matters, bold at the row's right edge. */
@Composable
private fun NumberRow(label: String, value: String, icon: ImageVector) = SettingRow(
    label, "", icon,
    trailing = {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    },
    onClick = null
)
