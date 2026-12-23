package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.signin.AiSignInProvider
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.OptionPickerSheet
import com.apoorvdarshan.calorietracker.ui.settings.AiSignInRows
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** Start free, or bring an own key. Each way has its own page behind the choice. */
@Composable
internal fun ProviderStep(
    phase: OnboardingAiPhase,
    state: OnboardingState,
    hostedPlanName: String?,
    hostedAvailable: Boolean,
    vm: OnboardingViewModel
) {
    when (phase) {
        OnboardingAiPhase.CHOICE -> AiChoicePage(
            onSelectByok = vm::selectByokSetup,
            // Hidden when this build has no billing key (the free scans are counted per
            // billing id).
            onSelectHosted = (vm::selectHostedSetup).takeIf { hostedAvailable }
        )
        OnboardingAiPhase.HOSTED -> HostedPage(
            planName = hostedPlanName,
            acceptedTerms = state.acceptedTerms,
            onViewPlans = vm::showHostedPlans,
            onUseByok = vm::selectByokSetup,
            onAcceptedTermsChange = vm::setAcceptedTerms,
            onContinue = { vm.next(OnboardingStep.PROVIDER) }
        )
        OnboardingAiPhase.BYOK -> ByokPage(state = state, vm = vm)
    }
}

// -- Choice -----------------------------------------------------------------------------

@Composable
private fun AiChoicePage(onSelectByok: () -> Unit, onSelectHosted: (() -> Unit)?) {
    OnboardingPage(
        title = stringResource(R.string.onboarding_ai_choice_title),
        subtitle = stringResource(R.string.onboarding_ai_choice_subtitle)
    ) {
        // Starting needs no key and no payment: a few free scans, then the plans.
        if (onSelectHosted != null) {
            AiChoiceCard(
                icon = Icons.Outlined.Bolt,
                title = stringResource(R.string.onboarding_ai_hosted_card_title),
                badge = stringResource(R.string.onboarding_ai_hosted_badge),
                text = stringResource(R.string.onboarding_ai_hosted_card_subtitle),
                onClick = onSelectHosted
            )
        }
        AiChoiceCard(
            icon = Icons.Outlined.Key,
            title = stringResource(R.string.onboarding_ai_byok_card_title),
            badge = stringResource(R.string.onboarding_ai_byok_badge),
            text = stringResource(R.string.onboarding_ai_byok_card_subtitle),
            onClick = onSelectByok
        )
    }
}

@Composable
private fun AiChoiceCard(icon: ImageVector, title: String, badge: String, text: String, onClick: () -> Unit) {
    OnboardingCard(interaction = Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // The badge moves under the title when both don't fit on one line.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        badge,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.Calorie,
                        modifier = Modifier
                            .background(AppColors.Calorie.copy(alpha = 0.12f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, color = secondaryColor())
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// -- Start free -------------------------------------------------------------------------

@Composable
private fun HostedPage(
    planName: String?,
    acceptedTerms: Boolean,
    onViewPlans: () -> Unit,
    onUseByok: () -> Unit,
    onAcceptedTermsChange: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    OnboardingPage(
        title = stringResource(R.string.onboarding_ai_choice_title),
        subtitle = stringResource(R.string.onboarding_ai_hosted_subtitle),
        footer = {
            // Starting free needs no plan: accepting the terms is enough to go on.
            OnboardingFooter(text = stringResource(R.string.action_continue), onClick = onContinue, enabled = acceptedTerms)
        }
    ) {
        OnboardingCard {
            if (planName != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.onboarding_ai_hosted_active, planName),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Text(stringResource(R.string.onboarding_ai_hosted_inactive), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                OnboardingTonalButton(text = stringResource(R.string.hosted_view_plans), onClick = onViewPlans)
            }
            Spacer(Modifier.height(4.dp))
            OnboardingQuietButton(
                text = stringResource(R.string.onboarding_ai_byok_card_title),
                onClick = onUseByok,
                color = AppColors.Calorie
            )
        }
        PrivacyCard(hosted = true)
        TermsCard(accepted = acceptedTerms, onAcceptedChange = onAcceptedTermsChange)
    }
}

// -- Own key ----------------------------------------------------------------------------

/** Which picker sheet is open. */
private enum class ProviderSelectorSheet { PROVIDER, MODEL }

@Composable
private fun ByokPage(state: OnboardingState, vm: OnboardingViewModel) {
    val provider = state.aiProvider
    var sheet by remember { mutableStateOf<ProviderSelectorSheet?>(null) }
    var showMissingKey by remember { mutableStateOf(false) }
    // The terms alone enable the button; without a key it then says what is missing.
    val waitingForKey = state.acceptedTerms && !state.byokSetupComplete
    val signInNeeded = AiSignInProvider.of(provider)?.let {
        stringResource(R.string.ai_sign_in_needed, stringResource(provider.displayNameRes))
    }
    OnboardingPage(
        title = stringResource(R.string.onboarding_ai_choice_title),
        subtitle = stringResource(R.string.onboarding_ai_byok_subtitle),
        footer = {
            OnboardingFooter(
                text = stringResource(R.string.action_continue),
                onClick = { if (waitingForKey) showMissingKey = true else vm.next(OnboardingStep.PROVIDER) },
                enabled = state.acceptedTerms,
                accessory = if (waitingForKey) {
                    {
                        Text(
                            signInNeeded ?: stringResource(R.string.onboarding_paste_api_key_helper, provider.apiKeyBrandName),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = secondaryColor(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else null
            )
        }
    ) {
        OnboardingCard {
            Text(
                stringResource(R.string.onboarding_provider_recommended_title),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.onboarding_provider_recommended_subtitle),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor()
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SetupRow(1, stringResource(R.string.onboarding_provider_step_1))
                SetupRow(2, stringResource(R.string.onboarding_provider_step_2))
            }
        }
        OnboardingCard(padding = 0.dp) {
            SelectorRow(
                label = stringResource(R.string.settings_ai_provider),
                value = stringResource(provider.displayNameRes),
                onClick = { sheet = ProviderSelectorSheet.PROVIDER }
            )
            RowDivider()
            SelectorRow(
                label = stringResource(R.string.settings_ai_model),
                value = state.aiModel.ifEmpty { stringResource(R.string.settings_ai_model_unset) },
                onClick = { sheet = ProviderSelectorSheet.MODEL }
            )
            val signIns by vm.container.aiSignIn.revision.collectAsState()
            val signedIn = remember(provider, signIns) { vm.container.keyStore.isSignedIn(provider) }
            if (provider.requiresApiKey) RowDivider()
            AiSignInRows(provider, vm.container, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            if (provider.requiresApiKey && !signedIn) {
                OutlinedTextField(
                    value = state.apiKey,
                    onValueChange = vm::setApiKey,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.settings_api_key)) },
                    placeholder = { Text(stringResource(provider.apiKeyPlaceholderRes)) },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Calorie,
                        focusedLabelColor = AppColors.Calorie,
                        cursorColor = AppColors.Calorie,
                        unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
                )
            }
            Text(
                stringResource(R.string.onboarding_provider_footer).onOneLine(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = secondaryColor(),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            )
        }
        PrivacyCard(hosted = false)
        TermsCard(accepted = state.acceptedTerms, onAcceptedChange = vm::setAcceptedTerms)
    }

    when (sheet) {
        ProviderSelectorSheet.PROVIDER -> OptionPickerSheet(
            title = stringResource(R.string.sheet_ai_provider),
            items = AIProvider.remoteVisionProviders,
            label = { stringResource(it.displayNameRes) },
            selected = { it == provider },
            onSelect = { vm.setAiProvider(it); sheet = null },
            onDismiss = { sheet = null }
        )
        ProviderSelectorSheet.MODEL -> OptionPickerSheet(
            title = stringResource(R.string.sheet_model),
            items = provider.models,
            label = { it },
            selected = { it == state.aiModel },
            onSelect = { vm.setAiModel(it); sheet = null },
            onDismiss = { sheet = null },
            footer = if (provider.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
            customPlaceholder = if (provider.supportsCustomModelName) stringResource(R.string.sheet_any_model_id) else null,
            onCustomSubmit = if (provider.supportsCustomModelName) {
                { vm.setAiModel(it); sheet = null }
            } else null
        )
        null -> Unit
    }

    if (showMissingKey) {
        GlassAlertDialog(
            onDismissRequest = { showMissingKey = false },
            title = { Text(signInNeeded ?: stringResource(R.string.onboarding_missing_api_key_title, provider.apiKeyBrandName)) },
            text = if (signInNeeded == null) {
                { Text(stringResource(R.string.onboarding_missing_api_key_message, provider.apiKeyBrandName)) }
            } else null,
            confirmButton = {
                TextButton(onClick = { showMissingKey = false }) {
                    Text(stringResource(R.string.action_ok), color = AppColors.Calorie)
                }
            }
        )
    }
}

@Composable
private fun SetupRow(number: Int, text: String) {
    Row(Modifier.semantics(mergeDescendants = true) { }) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(AppColors.Calorie.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                plainNumber(number),
                color = AppColors.Calorie,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f)
    )
}

/** Label, current value and an arrow. Opens a picker sheet. */
@Composable
private fun SelectorRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(16.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = AppColors.Calorie,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp)
        )
    }
}

// -- Privacy and terms ------------------------------------------------------------------

@Composable
private fun PrivacyCard(hosted: Boolean) {
    OnboardingCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NoticeRow(
                icon = Icons.Outlined.PhotoCamera,
                title = stringResource(R.string.onboarding_ai_notice_analysis_title),
                text = stringResource(
                    if (hosted) R.string.onboarding_ai_hosted_notice_analysis_body
                    else R.string.onboarding_ai_notice_analysis_body
                )
            )
            NoticeRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.onboarding_ai_notice_local_title),
                text = stringResource(
                    if (hosted) R.string.onboarding_ai_hosted_notice_local_body
                    else R.string.onboarding_ai_notice_local_body
                )
            )
        }
    }
}

@Composable
private fun NoticeRow(icon: ImageVector, title: String, text: String) {
    Row(Modifier.semantics(mergeDescendants = true) { }) {
        Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = secondaryColor())
        }
    }
}

@Composable
private fun TermsCard(accepted: Boolean, onAcceptedChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val uriHandler = LocalUriHandler.current
    OnboardingCard(padding = 0.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = accepted, role = Role.Checkbox) { on ->
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onAcceptedChange(on)
                }
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
        ) {
            Icon(
                if (accepted) Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                contentDescription = null,
                tint = if (accepted) AppColors.Calorie else secondaryColor(),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.onboarding_ai_terms_checkbox),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        FlowRow(
            Modifier.padding(start = 50.dp, end = 16.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            TermsLink(stringResource(R.string.about_privacy)) { uriHandler.openUri("https://fud-ai.app/privacy.html") }
            Text(stringResource(R.string.onboarding_ai_terms_and), fontSize = 13.sp, color = secondaryColor())
            TermsLink(stringResource(R.string.about_terms)) { uriHandler.openUri("https://fud-ai.app/terms.html") }
        }
    }
}

@Composable
private fun TermsLink(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text, color = AppColors.Calorie, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
