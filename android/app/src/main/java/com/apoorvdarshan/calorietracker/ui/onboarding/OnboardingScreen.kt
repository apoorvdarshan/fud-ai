package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.BackHandler
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.hosted.HostedPlan
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
fun OnboardingScreen(container: AppContainer, onComplete: () -> Unit) {
    val vm: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    var showMissingApiKey by remember { mutableStateOf(false) }
    val entitlement by container.billing.entitlement.collectAsState()
    val hostedPlanName = when (entitlement.plan) {
        HostedPlan.PLUS -> stringResource(R.string.hosted_plan_plus)
        HostedPlan.PRO -> stringResource(R.string.hosted_plan_pro)
        HostedPlan.NONE -> null
    }

    // Match the on-screen chevron: system back / gesture must use vm.back() so BYOK → choice
    // (and other nested steps) don't pop the whole onboarding destination.
    val canNavigateBack = ui.step != OnboardingStep.WELCOME && ui.step != OnboardingStep.BUILDING_PLAN
    BackHandler(enabled = canNavigateBack) { vm.back() }

    // Welcome back is a state of WELCOME (its own BackHandler returns to the welcome), so the
    // step list, progress and the onboarding.WELCOME tag stay as they are.
    val returning by vm.returning.collectAsState()
    val showReturning = ui.step == OnboardingStep.WELCOME && returning.visible
    // Fade only, and not at all when the system turned animations off.
    val screenContext = LocalContext.current
    val animateReturning = remember(screenContext) { animationsEnabled(screenContext) }
    LaunchedEffect(Unit) {
        // After the first frame: the check is Health Connect IPC and must never hold the splash.
        withFrameNanos { }
        vm.checkReturningUserSignal()
    }
    // The plans are offered once, as onboarding ends. Closing them, bought or not, goes on
    // into the app with the free scans.
    LaunchedEffect(ui.finalPlans) {
        if (ui.finalPlans == FinalPlansOffer.CLOSED) vm.complete(onComplete)
    }

    Column(
        Modifier
            .testTag("onboarding.${ui.step.name}")
            .fillMaxSize()
            .statusBarsPadding()
            // Shrink for the keyboard so the API-key field (Provider step) and the
            // footer CTA stay reachable while typing instead of being covered.
            .imePadding()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // iOS shows a chevron-left back button + a thin Capsule progress bar at
        // the top, only on steps 1..N-2 (hidden on Welcome and Review).
        if (ui.step != OnboardingStep.WELCOME && ui.step != OnboardingStep.BUILDING_PLAN) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChevronLeft,
                    contentDescription = stringResource(R.string.onboarding_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .size(28.dp)
                        .clickable { vm.back() }
                )
                val totalSteps = OnboardingStep.values().size
                val progress = ui.step.ordinal.toFloat() / (totalSteps - 1).toFloat()
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onBackground)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(24.dp))
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
            when (ui.step) {
                OnboardingStep.WELCOME -> Crossfade(
                    targetState = showReturning,
                    animationSpec = tween(durationMillis = if (animateReturning) 220 else 0),
                    label = "returning_user"
                ) { returningVisible ->
                    if (returningVisible) {
                        ReturningUserStep(container = container, vm = vm, state = returning)
                    } else {
                        WelcomeStep()
                    }
                }
                OnboardingStep.GENDER -> GenderStep(selected = ui.gender, onSelect = vm::setGender)
                OnboardingStep.BIRTHDAY -> BirthdayStep(current = ui.birthday, onChange = vm::setBirthday)
                OnboardingStep.HEIGHT_WEIGHT -> HeightWeightStep(
                    cm = ui.heightCm,
                    kg = ui.weightKg,
                    heightMetric = ui.heightMetric,
                    weightMetric = ui.weightMetric,
                    onHeightChange = vm::setHeight,
                    onWeightChange = vm::setWeight,
                    onToggle = vm::setUseMetric
                )
                OnboardingStep.BODY_FAT -> BodyFatStep(
                    bodyFat = ui.bodyFatPercentage,
                    goalBodyFat = ui.goalBodyFatPercentage,
                    onChange = vm::setBodyFat,
                    onGoalChange = vm::setGoalBodyFat
                )
                OnboardingStep.ACTIVITY -> ActivityStep(
                    selected = ui.activity,
                    onSelect = vm::setActivity
                )
                OnboardingStep.GOAL -> GoalStep(selected = ui.goal, onSelect = vm::setGoal)
                OnboardingStep.GOAL_WEIGHT -> GoalWeightStep(
                    current = ui.goalWeightKg,
                    goal = ui.goal,
                    heightMetric = ui.heightMetric,
                    weightMetric = ui.weightMetric,
                    onChange = vm::setGoalWeight,
                    onToggle = vm::setUseMetric
                )
                OnboardingStep.GOAL_SPEED -> GoalSpeedStep(
                    weeklyKg = ui.weeklyChangeKg,
                    goal = ui.goal,
                    useMetric = ui.weightMetric,
                    currentKg = ui.weightKg,
                    targetKg = ui.goalWeightKg,
                    onSelect = vm::setWeeklyChange
                )
                OnboardingStep.NOTIFICATIONS -> NotificationsStep(
                    enabled = ui.notificationsEnabled,
                    onToggle = vm::setNotificationsEnabled
                )
                OnboardingStep.HEALTH_CONNECT -> HealthConnectStep(
                    container = container,
                    enabled = ui.healthConnectEnabled,
                    onToggle = vm::setHealthConnectEnabled
                )
                OnboardingStep.PROVIDER -> ProviderStep(
                    phase = ui.aiPhase,
                    hostedPlanName = hostedPlanName,
                    hostedAvailable = container.billing.isAvailable,
                    onSelectHosted = vm::selectHostedSetup,
                    onViewHostedPlans = vm::showHostedPlans,
                    provider = ui.aiProvider,
                    model = ui.aiModel,
                    apiKey = ui.apiKey,
                    acceptedTerms = ui.acceptedTerms,
                    onSelectByok = vm::selectByokSetup,
                    onProviderChange = vm::setAiProvider,
                    onModelChange = vm::setAiModel,
                    onKeyChange = vm::setApiKey,
                    onAcceptedTermsChange = vm::setAcceptedTerms
                )
                OnboardingStep.BUILDING_PLAN -> BuildingPlanStep(vm = vm, onComplete = vm::next)
                OnboardingStep.PLAN_READY -> PlanReadyStep(state = ui, vm = vm)
            }
        }

        when (ui.step) {
            // Welcome back draws its own actions.
            OnboardingStep.WELCOME -> if (!showReturning) {
                // iOS Welcome: full-width pink-gradient "Get Started" capsule.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 28.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(AppColors.CalorieStart, AppColors.CalorieEnd)
                                )
                            )
                            .clickable { vm.next() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.action_get_started),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = vm::openReturningUser,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("onboarding.returningEntry")
                    ) {
                        Text(
                            stringResource(R.string.returning_entry),
                            color = AppColors.Calorie,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            OnboardingStep.BUILDING_PLAN -> {
                // Auto-advancing animation; no CTA. Reserve the same footer
                // height so layout doesn't jump when we land on this step.
                Spacer(Modifier.height(54.dp + 36.dp + 24.dp))
            }
            OnboardingStep.PLAN_READY -> {
                // Final step — completes onboarding (the old Rate-fud review step was
                // removed; store-rating pressure in onboarding is rejection bait on
                // both stores). Someone starting on the free scans sees the plans first.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 36.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(AppColors.CalorieStart, AppColors.CalorieEnd)
                            )
                        )
                        .clickable { vm.finish(onComplete) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.action_get_started),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            else -> {
                // iOS hides the provider-step CTA on the choice screen; BYOK shows Continue once valid.
                val showContinue = ui.step != OnboardingStep.PROVIDER ||
                    ui.aiPhase != OnboardingAiPhase.CHOICE
                if (showContinue) {
                    val onByok = ui.step == OnboardingStep.PROVIDER &&
                        ui.aiPhase == OnboardingAiPhase.BYOK
                    // Starting free needs no plan: accepting the terms is enough to go on.
                    val onHosted = ui.step == OnboardingStep.PROVIDER &&
                        ui.aiPhase == OnboardingAiPhase.HOSTED
                    val waitingForByokKey = onByok && ui.acceptedTerms && !ui.byokSetupComplete
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (waitingForByokKey) {
                            Text(
                                stringResource(
                                    R.string.onboarding_paste_api_key_helper,
                                    ui.aiProvider.apiKeyBrandName
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                        }
                        Button(
                            onClick = {
                                if (waitingForByokKey) showMissingApiKey = true else vm.next()
                            },
                            enabled = if (onByok || onHosted) ui.acceptedTerms else ui.canAdvance,
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Text(
                                stringResource(R.string.action_continue),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    // Reserve footer height so the choice cards don't jump when BYOK opens.
                    Spacer(Modifier.height(54.dp + 36.dp))
                }
            }
        }
    }

    if (showMissingApiKey) {
        GlassAlertDialog(
            onDismissRequest = { showMissingApiKey = false },
            title = { Text(stringResource(R.string.onboarding_missing_api_key_title, ui.aiProvider.apiKeyBrandName)) },
            text = { Text(stringResource(R.string.onboarding_missing_api_key_message, ui.aiProvider.apiKeyBrandName)) },
            confirmButton = {
                TextButton(onClick = { showMissingApiKey = false }) {
                    Text(stringResource(R.string.action_ok), color = AppColors.Calorie)
                }
            }
        )
    }
}
