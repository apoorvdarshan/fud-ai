package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.ui.study.WeightStudyStep
import com.apoorvdarshan.calorietracker.services.hosted.HostedPlan
import com.apoorvdarshan.calorietracker.ui.settings.CalculationMethodsScreen

/** What is on screen: a step, or one of the pages inside the first and the AI step. */
private data class Page(
    val step: OnboardingStep,
    /** Welcome back, a state of WELCOME: the step list and the onboarding.WELCOME tag stay. */
    val returning: Boolean,
    /** Only told apart on the AI step. */
    val aiPhase: OnboardingAiPhase
) {
    val order: Int get() = step.ordinal * 2 + if (returning || aiPhase != OnboardingAiPhase.CHOICE) 1 else 0
}

@Composable
fun OnboardingScreen(container: AppContainer, onComplete: () -> Unit) {
    val vm: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val returning by vm.returning.collectAsState()
    val entitlement by container.billing.entitlement.collectAsState()
    val hostedPlanName = when (entitlement.plan) {
        HostedPlan.PLUS -> stringResource(R.string.hosted_plan_plus)
        HostedPlan.PRO -> stringResource(R.string.hosted_plan_pro)
        HostedPlan.NONE -> null
    }
    var showsMethods by rememberSaveable { mutableStateOf(false) }

    // Match the on-screen chevron: system back / gesture must use vm.back() so BYOK → choice
    // (and other nested steps) don't pop the whole onboarding destination.
    val canGoBack = OnboardingRules.previous(ui.step, ui.goal) != null
    BackHandler(enabled = canGoBack) { vm.back() }

    LaunchedEffect(Unit) {
        // After the first frame: the check is Health Connect IPC and must never hold the splash.
        withFrameNanos { }
        vm.checkReturningUserSignal()
        if (WeightStudy.isShown) container.weightStudy.refreshPeople()
    }
    // The plans are offered once, as onboarding ends. Closing them, bought or not, goes on
    // into the app with the free scans.
    LaunchedEffect(ui.finalPlans) {
        if (ui.finalPlans == FinalPlansOffer.CLOSED) vm.complete(onComplete)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            // What the calculation methods cover is not there for a screen reader either.
            (if (showsMethods) Modifier.clearAndSetSemantics { } else Modifier.testTag("onboarding.${ui.step.name}"))
                .fillMaxSize()
                .safeDrawingPadding()
                // Shrink for the keyboard so the API-key field and the button stay reachable.
                .imePadding()
        ) {
            if (ui.step != OnboardingStep.WELCOME) {
                OnboardingTopBar(
                    progress = OnboardingRules.progress(ui.step),
                    onBack = if (canGoBack) vm::back else null
                )
            }
            AnimatedContent(
                targetState = Page(
                    step = ui.step,
                    returning = ui.step == OnboardingStep.WELCOME && returning.visible,
                    aiPhase = if (ui.step == OnboardingStep.PROVIDER) ui.aiPhase else OnboardingAiPhase.CHOICE
                ),
                transitionSpec = {
                    val direction = if (targetState.order >= initialState.order) SlideDirection.Start else SlideDirection.End
                    (slideIntoContainer(direction, tween(300)) + fadeIn(tween(300))) togetherWith
                        (slideOutOfContainer(direction, tween(300)) + fadeOut(tween(200)))
                },
                label = "onboarding_page",
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                // The page that is leaving can't be read or found any more.
                val leaving = transition.targetState != EnterExitState.Visible
                Box(if (leaving) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
                    OnboardingPageContent(page, container, vm, ui, returning, hostedPlanName, onComplete) { showsMethods = true }
                }
            }
        }
        AnimatedVisibility(
            visible = showsMethods,
            enter = slideInVertically(tween(300)) { it } + fadeIn(tween(300)),
            exit = slideOutVertically(tween(250)) { it } + fadeOut(tween(250))
        ) {
            BackHandler { showsMethods = false }
            CalculationMethodsScreen(stringResource(R.string.back)) { showsMethods = false }
        }
    }
}

@Composable
private fun OnboardingPageContent(
    page: Page,
    container: AppContainer,
    vm: OnboardingViewModel,
    ui: OnboardingState,
    returning: ReturningUserState,
    hostedPlanName: String?,
    onComplete: () -> Unit,
    onShowMethods: () -> Unit
) {
    val goOn = { vm.next(page.step) }
    when (page.step) {
        OnboardingStep.WELCOME ->
            if (page.returning) {
                ReturningUserStep(container = container, vm = vm, state = returning)
            } else {
                WelcomeStep(onStart = goOn, onUsedBefore = vm::openReturningUser)
            }
        OnboardingStep.GENDER -> GenderStep(selected = ui.gender, onSelect = vm::setGender, onContinue = goOn)
        OnboardingStep.BIRTHDAY -> BirthdayStep(current = ui.birthday, onChange = vm::setBirthday, onContinue = goOn)
        OnboardingStep.HEIGHT_WEIGHT -> HeightWeightStep(
            cm = ui.heightCm,
            kg = ui.weightKg,
            heightMetric = ui.heightMetric,
            weightMetric = ui.weightMetric,
            onHeightChange = vm::setHeight,
            onWeightChange = vm::setWeight,
            onToggle = vm::setUseMetric,
            onContinue = goOn
        )
        OnboardingStep.BODY_FAT -> BodyFatStep(
            bodyFat = ui.bodyFatPercentage,
            goalBodyFat = ui.goalBodyFatPercentage,
            onChange = vm::setBodyFat,
            onGoalChange = vm::setGoalBodyFat,
            onContinue = goOn
        )
        OnboardingStep.ACTIVITY -> ActivityStep(
            selected = ui.activity,
            trainsOutsideApp = ui.trainsOutsideApp,
            onSelect = vm::setActivity,
            onTrainsOutsideAppChange = vm::setTrainsOutsideApp,
            onContinue = goOn
        )
        OnboardingStep.GOAL -> GoalStep(selected = ui.goal, onSelect = vm::setGoal, onContinue = goOn)
        OnboardingStep.GOAL_WEIGHT -> GoalWeightStep(state = ui, onChange = vm::setGoalWeight, onContinue = goOn)
        OnboardingStep.GOAL_SPEED -> GoalSpeedStep(state = ui, onSelect = vm::setWeeklyChange, onContinue = goOn)
        OnboardingStep.NOTIFICATIONS -> NotificationsStep(
            hasBodyFat = ui.bodyFatPercentage != null,
            onAnswer = vm::answerNotifications
        )
        OnboardingStep.HEALTH_CONNECT -> HealthConnectStep(
            container = container,
            enabled = ui.healthConnectEnabled,
            onToggle = vm::setHealthConnectEnabled,
            onContinue = goOn
        )
        OnboardingStep.HOME_DEFICIT -> HomeDeficitStep(
            selected = ui.homeDeficitSource,
            healthConnected = ui.healthConnectEnabled,
            onSelect = vm::setHomeDeficitSource,
            onContinue = vm::answerHomeDeficit
        )
        OnboardingStep.WEIGHT_STUDY -> WeightStudyStep(container.weightStudy, ui::buildProfile, vm::answerWeightStudy)
        OnboardingStep.PROVIDER -> ProviderStep(
            phase = page.aiPhase,
            state = ui,
            hostedPlanName = hostedPlanName,
            hostedAvailable = container.billing.isAvailable,
            vm = vm
        )
        OnboardingStep.BUILDING_PLAN -> BuildingPlanStep(ready = ui.plan != null, onComplete = goOn)
        // Someone starting on the free scans sees the plans before onboarding ends.
        OnboardingStep.PLAN_READY -> PlanReadyStep(
            state = ui,
            onChange = vm::changePlan,
            onReset = vm::resetPlan,
            onShowMethods = onShowMethods,
            onFinish = { vm.finish(onComplete) }
        )
    }
}
