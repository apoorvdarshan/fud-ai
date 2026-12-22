package com.apoorvdarshan.calorietracker.ui.onboarding

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.components.OptionPickerSheet
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun ProviderStep(
    phase: OnboardingAiPhase,
    hostedPlanName: String?,
    hostedAvailable: Boolean,
    onSelectHosted: () -> Unit,
    onViewHostedPlans: () -> Unit,
    provider: AIProvider,
    model: String,
    apiKey: String,
    acceptedTerms: Boolean,
    onSelectByok: () -> Unit,
    onProviderChange: (AIProvider) -> Unit,
    onModelChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onAcceptedTermsChange: (Boolean) -> Unit
) {
    var selectorSheet by remember { mutableStateOf<ProviderSelectorSheet?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (phase == OnboardingAiPhase.CHOICE) Arrangement.Center else Arrangement.Top
    ) {
        ProviderStepHeader(phase = phase)
        Spacer(Modifier.height(18.dp))

        when (phase) {
            OnboardingAiPhase.CHOICE -> AiAccessChoiceSection(
                onSelectByok = onSelectByok,
                onSelectHosted = onSelectHosted.takeIf { hostedAvailable }
            )
            OnboardingAiPhase.HOSTED -> HostedSetupSection(
                planName = hostedPlanName,
                acceptedTerms = acceptedTerms,
                onViewPlans = onViewHostedPlans,
                onUseByok = onSelectByok,
                onAcceptedTermsChange = onAcceptedTermsChange
            )
            OnboardingAiPhase.BYOK -> ByokSetupSection(
                provider = provider,
                model = model,
                apiKey = apiKey,
                acceptedTerms = acceptedTerms,
                onProviderClick = { selectorSheet = ProviderSelectorSheet.PROVIDER },
                onModelClick = { selectorSheet = ProviderSelectorSheet.MODEL },
                onKeyChange = onKeyChange,
                onAcceptedTermsChange = onAcceptedTermsChange
            )
        }
    }

    when (selectorSheet) {
        ProviderSelectorSheet.PROVIDER -> OptionPickerSheet(
            title = stringResource(R.string.sheet_ai_provider),
            items = AIProvider.remoteVisionProviders,
            label = { stringResource(it.displayNameRes) },
            selected = { it == provider },
            onSelect = { onProviderChange(it); selectorSheet = null },
            onDismiss = { selectorSheet = null }
        )
        ProviderSelectorSheet.MODEL -> OptionPickerSheet(
            title = stringResource(R.string.sheet_model),
            items = provider.models,
            label = { it },
            selected = { it == model },
            onSelect = { onModelChange(it); selectorSheet = null },
            onDismiss = { selectorSheet = null },
            footer = if (provider.supportsCustomModelName) stringResource(R.string.sheet_model_footer) else null,
            customPlaceholder = if (provider.supportsCustomModelName) stringResource(R.string.sheet_any_model_id) else null,
            onCustomSubmit = if (provider.supportsCustomModelName) {
                { onModelChange(it); selectorSheet = null }
            } else null
        )
        null -> Unit
    }
}

@Composable
private fun ProviderStepHeader(phase: OnboardingAiPhase) {
    Box(
        Modifier
            .size(120.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = AppColors.Calorie
        )
    }
    Spacer(Modifier.height(18.dp))
    Text(
        stringResource(R.string.onboarding_ai_choice_title),
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
    Spacer(Modifier.height(8.dp))
    Text(
        when (phase) {
            OnboardingAiPhase.CHOICE -> stringResource(R.string.onboarding_ai_choice_subtitle)
            OnboardingAiPhase.BYOK -> stringResource(R.string.onboarding_ai_byok_subtitle)
            OnboardingAiPhase.HOSTED -> stringResource(R.string.onboarding_ai_hosted_subtitle)
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}

@Composable
private fun AiAccessChoiceSection(onSelectByok: () -> Unit, onSelectHosted: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        // Starting needs no key and no payment: a few free scans, then the plans. Hidden
        // when this build has no billing key (the free scans are counted per billing id).
        if (onSelectHosted != null) {
            AiAccessChoiceCard(
                icon = Icons.Outlined.AutoAwesome,
                title = stringResource(R.string.onboarding_ai_hosted_card_title),
                subtitle = stringResource(R.string.onboarding_ai_hosted_card_subtitle),
                badge = stringResource(R.string.onboarding_ai_hosted_badge),
                highlighted = true,
                onClick = onSelectHosted
            )
        }
        AiAccessChoiceCard(
            icon = Icons.Filled.Star,
            title = stringResource(R.string.onboarding_ai_byok_card_title),
            subtitle = stringResource(R.string.onboarding_ai_byok_card_subtitle),
            badge = stringResource(R.string.onboarding_ai_byok_badge),
            highlighted = onSelectHosted == null,
            onClick = onSelectByok
        )
    }
}

@Composable
private fun HostedSetupSection(
    planName: String?,
    acceptedTerms: Boolean,
    onViewPlans: () -> Unit,
    onUseByok: () -> Unit,
    onAcceptedTermsChange: (Boolean) -> Unit
) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (planName != null) Icons.Filled.CheckCircle else Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (planName != null) stringResource(R.string.onboarding_ai_hosted_active, planName)
                    else stringResource(R.string.onboarding_ai_hosted_inactive),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (planName != null) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (planName == null) {
                    FudGlassTextButton(text = stringResource(R.string.hosted_view_plans), onClick = onViewPlans)
                }
                FudGlassTextButton(
                    text = stringResource(R.string.onboarding_ai_hosted_use_byok),
                    onClick = onUseByok,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    AiPrivacyNoticeCard(hosted = true)
    Spacer(Modifier.height(10.dp))
    AiTermsCard(accepted = acceptedTerms, onToggle = { onAcceptedTermsChange(!acceptedTerms) })
}

@Composable
private fun AiAccessChoiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    highlighted: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val border = if (highlighted) {
        Modifier.border(BorderStroke(1.5.dp, AppColors.Calorie.copy(alpha = 0.35f)), RoundedCornerShape(16.dp))
    } else {
        Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)), RoundedCornerShape(16.dp))
    }
    FudGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .then(border)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        cornerRadius = 16.dp,
        padding = 16.dp
    ) {
        Row(verticalAlignment = Alignment.Top) {
            FudIconBubble(
                icon = icon,
                size = 48.dp,
                iconSize = 22.dp,
                tint = AppColors.Calorie
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                AiAccessChoiceTitleRow(title = title, badge = badge, enabled = enabled)
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 0.6f else 0.45f)
                )
            }
            if (enabled) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiAccessChoiceTitleRow(
    title: String,
    badge: String?,
    enabled: Boolean
) {
    // Title ellipsizes when long; badge stays a single-line pill. FlowRow drops the badge to the
    // next line when the row is too tight instead of letter-wrapping inside the pill.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        badge?.let { AiAccessChoiceBadge(text = it, enabled = enabled) }
    }
}

@Composable
private fun AiAccessChoiceBadge(text: String, enabled: Boolean) {
    val badgeColor = if (enabled) {
        AppColors.Calorie
    } else {
        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = badgeColor,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .background(badgeColor.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun ByokSetupSection(
    provider: AIProvider,
    model: String,
    apiKey: String,
    acceptedTerms: Boolean,
    onProviderClick: () -> Unit,
    onModelClick: () -> Unit,
    onKeyChange: (String) -> Unit,
    onAcceptedTermsChange: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AppColors.Calorie.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.onboarding_provider_recommended_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.onboarding_provider_recommended_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AiSetupRow("1", stringResource(R.string.onboarding_provider_step_1))
            AiSetupRow("2", stringResource(R.string.onboarding_provider_step_2))
            AiSetupRow("3", stringResource(R.string.onboarding_provider_step_3))
        }
    }
    Spacer(Modifier.height(10.dp))
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            OnboardingSelectorRow(
                label = stringResource(R.string.settings_ai_provider),
                value = stringResource(provider.displayNameRes),
                onClick = onProviderClick
            )
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            OnboardingSelectorRow(
                label = stringResource(R.string.settings_ai_model),
                value = model.ifEmpty { stringResource(R.string.settings_ai_model_unset) },
                onClick = onModelClick
            )
            if (provider.requiresApiKey) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = onKeyChange,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.settings_api_key)) },
                    placeholder = { Text(stringResource(provider.apiKeyPlaceholderRes)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Text(
        stringResource(R.string.onboarding_provider_footer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
    Spacer(Modifier.height(14.dp))
    AiPrivacyNoticeCard()
    Spacer(Modifier.height(10.dp))
    AiTermsCard(accepted = acceptedTerms, onToggle = { onAcceptedTermsChange(!acceptedTerms) })
}

@Composable
private fun AiPrivacyNoticeCard(hosted: Boolean = false) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiNoticeRow(
                icon = Icons.Outlined.PhotoCamera,
                title = stringResource(R.string.onboarding_ai_notice_analysis_title),
                text = stringResource(
                    if (hosted) R.string.onboarding_ai_hosted_notice_analysis_body
                    else R.string.onboarding_ai_notice_analysis_body
                )
            )
            AiNoticeRow(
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
private fun AiNoticeRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(20.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun AiTermsCard(accepted: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    if (accepted) Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (accepted) AppColors.Calorie else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    stringResource(R.string.onboarding_ai_terms_checkbox),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.about_privacy),
                    color = AppColors.Calorie,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://fud-ai.app/privacy.html")))
                    }
                )
                Text(
                    stringResource(R.string.onboarding_ai_terms_and),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.about_terms),
                    color = AppColors.Calorie,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://fud-ai.app/terms.html")))
                    }
                )
            }
        }
    }
}

/** Which onboarding BYOK picker sheet is open. */
private enum class ProviderSelectorSheet { PROVIDER, MODEL }

@Composable
private fun AiSetupRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(AppColors.Calorie),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Settings-style tappable selector row used by the BYOK provider/model pickers in
 * onboarding: label on the left, the current value in the accent colour, and a
 * trailing chevron. Tapping opens the shared [OptionPickerSheet] bottom sheet.
 */
@Composable
private fun OnboardingSelectorRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = AppColors.Calorie,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp)
        )
    }
}
