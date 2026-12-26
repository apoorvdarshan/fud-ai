package com.apoorvdarshan.calorietracker.ui.onboarding

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.backup.DriveCloudBackupClient
import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.models.UnitRegion
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.services.AndroidAppIconManager
import com.apoorvdarshan.calorietracker.services.ai.GoalCalculation
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.ui.components.WEIGHT_WHEEL_LBS_PER_KG
import com.apoorvdarshan.calorietracker.ui.components.weightWheelsKg
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

enum class OnboardingStep {
    WELCOME, GENDER, BIRTHDAY, HEIGHT_WEIGHT, BODY_FAT,
    ACTIVITY, GOAL, GOAL_WEIGHT, GOAL_SPEED,
    NOTIFICATIONS, HEALTH_CONNECT, HOME_DEFICIT, WEIGHT_STUDY, PROVIDER,
    BUILDING_PLAN, PLAN_READY
}

/**
 * Android onboarding AI step: the choice between Start Free and Bring Your Own Key, then
 * the hosted start (a few free scans, no plan needed) or key setup.
 */
enum class OnboardingAiPhase {
    CHOICE,
    BYOK,
    HOSTED
}

/** The plans offered once, as onboarding ends, to someone starting on the free scans. */
enum class FinalPlansOffer {
    NOT_SHOWN,
    SHOWING,

    /** Closed, bought or not: onboarding goes on into the app. */
    CLOSED
}

data class OnboardingState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    /** Null until it is chosen: a wrong default would give a wrong calorie goal. */
    val gender: Gender? = null,
    val birthday: LocalDate = LocalDate.now().minusYears(25),
    val heightCm: Int = 175,
    val weightKg: Double = 70.0,
    val bodyFatPercentage: Double? = null,
    /** Optional target body-fat fraction. Only meaningful when bodyFatPercentage
     *  is non-null (i.e. user picked "Yes I know my body fat" + opted into
     *  setting a goal). Display-only — does NOT participate in BMR/TDEE/macro math. */
    val goalBodyFatPercentage: Double? = null,
    val activity: ActivityLevel = ActivityLevel.MODERATE,
    /** "I work out outside Fud AI", the same profile field as in Settings. */
    val trainsOutsideApp: Boolean = false,
    val goal: WeightGoal = WeightGoal.MAINTAIN,
    val goalWeightKg: Double = 70.0,
    /** 0.25 (slow), 0.5 (moderate), 1.0 (fast) kg/week */
    val weeklyChangeKg: Double = 0.5,
    /** Seeded in init from the saved units, which start with the phone's region, and the single Imperial|Metric toggle
     *  writes both together so they stay coherent during onboarding. */
    val heightMetric: Boolean = false,
    val weightMetric: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val healthConnectEnabled: Boolean = false,
    val homeDeficitSource: HomeDeficitSource = HomeDeficitSource.Default,
    val aiPhase: OnboardingAiPhase = OnboardingAiPhase.CHOICE,
    val aiProvider: AIProvider = AIProvider.GEMINI,
    val aiModel: String = AIProvider.GEMINI.defaultModel,
    val apiKey: String = "",
    val acceptedTerms: Boolean = false,
    /** RevenueCat reports an active Plus or Pro plan. */
    val hostedEntitled: Boolean = false,
    val finalPlans: FinalPlansOffer = FinalPlansOffer.NOT_SHOWN,
    val submitting: Boolean = false,
    /** What the building page worked out. Null until then, and again when it starts over. */
    val calculatedPlan: GoalCalculation? = null,
    /** The numbers on the plan page: the calculated ones, then as the user changes them. */
    val plan: PlanValues? = null
) {
    /** PLAN_READY is the final step (the old Rate-fud review step was removed). */
    val isLastStep: Boolean get() = step == OnboardingStep.PLAN_READY

    /** True once BYOK fields satisfy the same gate as pre-choice onboarding. */
    val byokSetupComplete: Boolean
        get() = !aiProvider.requiresApiKey || apiKey.trim().isNotEmpty()

    /** Sex has to be chosen and the target has to match the goal. BYOK users must enter an
     *  API key before leaving the provider step (Ollama needs none); starting free needs
     *  neither a key nor a plan. The building page ends once the plan is worked out.
     *  All other steps advance freely. */
    val canAdvance: Boolean get() = when (step) {
        OnboardingStep.GENDER -> gender != null
        OnboardingStep.GOAL_WEIGHT -> targetProblem == null
        OnboardingStep.BUILDING_PLAN -> plan != null
        OnboardingStep.PROVIDER -> when (aiPhase) {
            OnboardingAiPhase.CHOICE -> false
            OnboardingAiPhase.BYOK -> byokSetupComplete
            OnboardingAiPhase.HOSTED -> true
        }
        else -> true
    }

    /** Weights as the wheels show them, so 70.0 next to 70.0 counts as no difference. */
    val shownWeightKg: Double get() = shownKg(weightKg)
    val shownGoalWeightKg: Double get() = shownKg(goalWeightKg)

    private fun shownKg(kg: Double) = weightWheelsKg(kg, weightMetric, WEIGHT_ROWS_KG, WEIGHT_ROWS_LB)

    internal val targetProblem: OnboardingRules.TargetProblem?
        get() = OnboardingRules.targetProblem(goal, shownWeightKg, shownGoalWeightKg)

    val targetIsBelowHealthyWeight: Boolean
        get() = OnboardingRules.isBelowHealthyWeight(shownGoalWeightKg, heightCm.toDouble())

    val daysToGoal: Int
        get() = OnboardingRules.daysToGoal(shownWeightKg, shownGoalWeightKg, weeklyChangeKg)

    /** Starts the target 5 kg or 10 lbs from today's weight, in the direction of the goal. */
    fun withTargetSeeded(): OnboardingState {
        val direction = if (goal == WeightGoal.LOSE) -1 else 1
        val target = if (weightMetric) {
            (weightKg + 5 * direction).coerceIn(WEIGHT_ROWS_KG.first.toDouble(), WEIGHT_ROWS_KG.last.toDouble())
        } else {
            (weightKg * WEIGHT_WHEEL_LBS_PER_KG + 10 * direction)
                .coerceIn(WEIGHT_ROWS_LB.first.toDouble(), WEIGHT_ROWS_LB.last.toDouble()) / WEIGHT_WHEEL_LBS_PER_KG
        }
        return copy(goalWeightKg = target)
    }

    /** The user changed the plan. Adaptive Goals then stays off when onboarding ends, so its
     *  first weekly run can't overwrite their numbers. */
    val planEdited: Boolean get() = plan != null && plan != calculatedPlan?.values

    /** When returning to the provider step, reopen the path the user already set up. */
    fun aiPhaseForProviderStep(): OnboardingAiPhase = when {
        aiPhase == OnboardingAiPhase.HOSTED -> OnboardingAiPhase.HOSTED
        byokSetupComplete -> OnboardingAiPhase.BYOK
        else -> OnboardingAiPhase.CHOICE
    }

    /** How AI calls are powered once onboarding is finished. */
    val accessMode: AiAccessMode
        get() = if (aiPhase == OnboardingAiPhase.HOSTED) AiAccessMode.HOSTED else AiAccessMode.BYOK

    /**
     * How AI calls are powered while onboarding is still running. Someone starting on the
     * free scans is switched to hosted only when onboarding ends, so working out the plan
     * does not use one of them up.
     */
    val planBuildingAccessMode: AiAccessMode
        get() = if (aiPhase == OnboardingAiPhase.HOSTED && hostedEntitled) AiAccessMode.HOSTED else AiAccessMode.BYOK

    /** Start Free without a plan: the free scans are what will pay for their hosted requests. */
    val startsOnFreeScans: Boolean
        get() = aiPhase == OnboardingAiPhase.HOSTED && !hostedEntitled

    /** Someone starting on the free scans is offered the plans as onboarding ends. */
    val offersPlansAtEnd: Boolean get() = startsOnFreeScans

    /** The sex page can't be left without a choice, so there is always one by the time a plan
     *  is needed. */
    fun buildProfile(): UserProfile = UserProfile(
        gender = checkNotNull(gender) { "Sex is chosen before the plan is built" },
        birthday = birthday.atStartOfDay(ZoneId.systemDefault()).toInstant(),
        heightCm = heightCm.toDouble(),
        weightKg = weightKg,
        activityLevel = activity,
        goal = goal,
        bodyFatPercentage = bodyFatPercentage,
        goalBodyFatPercentage = if (bodyFatPercentage != null) goalBodyFatPercentage else null,
        weeklyChangeKg = if (goal == WeightGoal.MAINTAIN) null else weeklyChangeKg,
        goalWeightKg = if (goal == WeightGoal.MAINTAIN) null else goalWeightKg,
        customCalories = plan?.calories,
        customProtein = plan?.protein,
        customCarbs = plan?.carbs,
        customFat = plan?.fat,
        trainsOutsideApp = trainsOutsideApp
    )
}

/** The whole-number rows of the weight wheels, for today's weight and the target. */
internal val WEIGHT_ROWS_KG = 30..250
internal val WEIGHT_ROWS_LB = 60..500

internal val GoalCalculation.values: PlanValues get() = PlanValues(calories, protein, carbs, fat)

class OnboardingViewModel(internal val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(OnboardingState())
    val ui: StateFlow<OnboardingState> = _ui.asStateFlow()

    private val _returning = MutableStateFlow(ReturningUserState())
    /** The Welcome back screen over the WELCOME step. */
    val returning: StateFlow<ReturningUserState> = _returning.asStateFlow()

    init {
        viewModelScope.launch {
            container.prefs.setInitialUnits(UnitRegion.usesMetric(UnitRegion.country(container.appContext)))
            val heightMetric = container.prefs.heightUnit.first() == "cm"
            val weightMetric = container.prefs.weightUnit.first() == "kg"
            _ui.value = _ui.value.copy(heightMetric = heightMetric, weightMetric = weightMetric)
        }
        viewModelScope.launch {
            container.aiSignIn.revision.drop(1).collect {
                _ui.value = _ui.value.copy(apiKey = container.keyStore.apiKey(_ui.value.aiProvider).orEmpty())
            }
        }
        viewModelScope.launch {
            container.billing.entitlement.collect { entitlement ->
                _ui.value = _ui.value.copy(hostedEntitled = entitlement.isEntitled)
            }
        }
    }

    /**
     * Start Free card: open the hosted path. Starting needs no key and no payment; the
     * plans are offered once, as onboarding ends (see [finish]).
     */
    fun selectHostedSetup() {
        _ui.value = _ui.value.copy(aiPhase = OnboardingAiPhase.HOSTED)
        viewModelScope.launch { container.billing.refreshCustomerInfo() }
    }

    fun showHostedPlans() {
        container.hostedUi.show(HostedPrompt.Paywall)
    }

    fun setGender(v: Gender) { _ui.value = _ui.value.copy(gender = v) }
    fun setBirthday(v: LocalDate) {
        _ui.value = _ui.value.copy(birthday = OnboardingRules.birthdayOnWheels(v))
    }
    fun setHeight(cm: Int) { _ui.value = _ui.value.copy(heightCm = cm) }
    fun setWeight(kg: Double) { _ui.value = _ui.value.copy(weightKg = kg) }
    fun setBodyFat(pct: Double?) {
        // Clear the goal alongside the current value so a stale goal doesn't
        // linger when the user backs out of "Yes I know my body fat".
        _ui.value = _ui.value.copy(
            bodyFatPercentage = pct,
            goalBodyFatPercentage = if (pct == null) null else _ui.value.goalBodyFatPercentage
        )
    }
    fun setGoalBodyFat(pct: Double?) { _ui.value = _ui.value.copy(goalBodyFatPercentage = pct) }
    fun setActivity(v: ActivityLevel) { _ui.value = _ui.value.copy(activity = v) }
    fun setTrainsOutsideApp(v: Boolean) { _ui.value = _ui.value.copy(trainsOutsideApp = v) }
    fun setGoal(v: WeightGoal) { _ui.value = _ui.value.copy(goal = v) }
    fun setGoalWeight(v: Double) { _ui.value = _ui.value.copy(goalWeightKg = v) }
    fun setWeeklyChange(v: Double) { _ui.value = _ui.value.copy(weeklyChangeKg = v) }
    /** The answer to the reminders page, which then goes on. The page shows the meal reminder,
     *  so allowing it turns that one on too; it is off by default. */
    fun answerNotifications(allowed: Boolean) {
        if (_ui.value.step != OnboardingStep.NOTIFICATIONS) return
        _ui.value = _ui.value.copy(notificationsEnabled = allowed)
        viewModelScope.launch { container.prefs.setStreakReminderEnabled(allowed) }
        next(OnboardingStep.NOTIFICATIONS)
    }
    fun setHealthConnectEnabled(v: Boolean) {
        _ui.value = _ui.value.copy(healthConnectEnabled = v)
    }
    fun setHomeDeficitSource(v: HomeDeficitSource) { _ui.value = _ui.value.copy(homeDeficitSource = v) }
    fun answerHomeDeficit() {
        val source = _ui.value.homeDeficitSource
        viewModelScope.launch { container.prefs.setHomeDeficitSource(source) }
        next(OnboardingStep.HOME_DEFICIT)
    }
    fun setAiProvider(p: AIProvider) {
        // Update state synchronously so a slow prefs write can't overwrite a key the user typed
        // while the picker was open. Persist in the background for the Building Plan AI call.
        val existing = container.keyStore.apiKey(p) ?: ""
        _ui.value = _ui.value.copy(aiProvider = p, aiModel = p.defaultModel, apiKey = existing)
        viewModelScope.launch {
            container.prefs.setSelectedAIProvider(p)
            container.prefs.setSelectedAIModel(p.defaultModel)
        }
    }
    fun setAiModel(m: String) {
        _ui.value = _ui.value.copy(aiModel = m)
        viewModelScope.launch { container.prefs.setSelectedAIModel(m) }
    }
    fun setApiKey(key: String) {
        _ui.value = _ui.value.copy(apiKey = key)
        // Persist immediately so the in-onboarding AI plan calc can use it.
        viewModelScope.launch {
            container.keyStore.setApiKey(_ui.value.aiProvider, key.trim().takeIf { it.isNotBlank() })
        }
    }

    fun setAcceptedTerms(accepted: Boolean) {
        _ui.value = _ui.value.copy(acceptedTerms = accepted)
    }

    fun selectByokSetup() {
        // Flip to BYOK immediately so the form and Continue CTA can react; hydrate from prefs/keystore next.
        _ui.value = _ui.value.copy(aiPhase = OnboardingAiPhase.BYOK)
        viewModelScope.launch {
            val provider = container.prefs.selectedAIProvider.first()
            val storedModel = container.prefs.selectedAIModel.first()
            val existing = container.keyStore.apiKey(provider) ?: ""
            val current = _ui.value
            if (current.aiPhase != OnboardingAiPhase.BYOK) return@launch
            _ui.value = current.copy(
                aiProvider = provider,
                aiModel = provider.supportedModelOrDefault(storedModel),
                apiKey = existing.ifEmpty { current.apiKey }
            )
        }
    }
    /** The single Imperial|Metric segmented control writes BOTH unit prefs coherently:
     *  Imperial -> ftin + lbs, Metric -> cm + kg. */
    fun setUseMetric(v: Boolean) {
        _ui.value = _ui.value.copy(heightMetric = v, weightMetric = v)
        viewModelScope.launch {
            container.prefs.setHeightUnit(if (v) "cm" else "ftin")
            container.prefs.setWeightUnit(if (v) "kg" else "lbs")
        }
    }

    /** The goal and weight the target was last started from. A target the user picked stays
     *  until one of them changes. */
    private var targetSeed: Pair<WeightGoal, Double>? = null

    fun changePlan(change: (PlanValues) -> PlanValues) {
        _ui.update { it.copy(plan = it.plan?.let(change)) }
    }

    /** Back to the calculated numbers. */
    fun resetPlan() {
        _ui.update { it.copy(plan = it.calculatedPlan?.values) }
    }

    private var planJob: Job? = null

    /** Works out the same plan as Adaptive Goals without spending a free scan, always from
     *  fresh numbers. It belongs to the building page, which can't be left before it is done;
     *  recreating the Activity meanwhile doesn't start it again. */
    private fun buildPlan() {
        planJob?.cancel()
        _ui.update { it.copy(calculatedPlan = null, plan = null) }
        planJob = viewModelScope.launch {
            val state = _ui.value
            val profile = state.buildProfile()
            val result = try {
                container.foodAnalysis.calculateGoals(
                    profile,
                    heightMetric = state.heightMetric,
                    weightMetric = state.weightMetric,
                    automatic = true
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                GoalCalculation.local(profile, measured = null, learned = null)
            }
            _ui.update { it.copy(calculatedPlan = result, plan = result.values) }
        }
    }

    /** Leaves [from] for the next page. A second tap, or an answer that comes after the page
     *  was left (a permission), does nothing. */
    /** Not again to someone who already joined on this phone. */
    private fun offersStudy(state: OnboardingState): Boolean {
        if (!WeightStudy.isShown || state.gender == null) return false
        val study = container.weightStudy.state.value
        return study.isTakingPeople && !study.isSharing && WeightStudy.canTakePart(state.buildProfile())
    }

    /** Answered here, so the pop-up for existing users doesn't ask again. */
    fun answerWeightStudy() {
        viewModelScope.launch { container.prefs.setHasSeenWeightStudyIntro(true) }
        next(OnboardingStep.WEIGHT_STUDY)
    }

    fun next(from: OnboardingStep = _ui.value.step) {
        val state = _ui.value
        if (state.step != from || !state.canAdvance) return
        val nextStep = OnboardingRules.next(from, state.goal, offersStudy(state)) ?: return
        when (nextStep) {
            OnboardingStep.GOAL_WEIGHT -> {
                val seed = state.goal to state.weightKg
                val seeded = if (seed == targetSeed) state else state.withTargetSeeded()
                targetSeed = seed
                _ui.value = seeded.copy(step = nextStep)
            }
            OnboardingStep.BUILDING_PLAN -> viewModelScope.launch {
                // Persist the AI mode before BUILDING_PLAN, whose goal calculation goes through
                // it. Someone starting on the free scans stays on BYOK until onboarding ends
                // (see OnboardingState.planBuildingAccessMode).
                container.prefs.setAiAccessMode(_ui.value.planBuildingAccessMode)
                if (_ui.value.step != from) return@launch
                _ui.update { it.copy(step = nextStep) }
                buildPlan()
            }
            else -> _ui.value = state.copy(step = nextStep)
        }
    }

    fun back() {
        val state = _ui.value
        if (state.step == OnboardingStep.PROVIDER && state.aiPhase != OnboardingAiPhase.CHOICE) {
            _ui.value = state.copy(aiPhase = OnboardingAiPhase.CHOICE)
            return
        }
        val previous = OnboardingRules.previous(state.step, state.goal, offersStudy(state)) ?: return
        _ui.value = state.copy(
            step = previous,
            aiPhase = if (previous == OnboardingStep.PROVIDER) state.aiPhaseForProviderStep() else state.aiPhase
        )
    }

    // -- Welcome back (returning users) -----------------------------------------------

    /** Opens Welcome back on its own when Health Connect grants survived (in-app Delete All
     *  Data keeps them). Runs once, after the first frame; the check is an IPC call, so it
     *  never blocks launch. Tests run without background services and never get promoted. */
    fun checkReturningUserSignal() {
        if (!container.backgroundServicesEnabled || _returning.value.promotionSettled) return
        viewModelScope.launch {
            val granted = withContext(Dispatchers.IO) {
                runCatching { container.health.isAvailable() && container.health.hasAnyPermission() }
                    .getOrDefault(false)
            }
            _returning.update { it.afterGrantCheck(granted, _ui.value.step) }
        }
    }

    fun openReturningUser() {
        _returning.update { it.opened() }
    }

    fun closeReturningUser() {
        _returning.update { it.closed() }
    }

    fun toggleReturningSource(source: ReturningSource) {
        _returning.update { it.toggled(source) }
    }

    /** Continue: runs the picked sources in order. Returns the first one, so the screen can
     *  open Google's account picker straight from the tap; Health Connect's sheet opens
     *  through [ReturningUserState.healthPermissionRequested]. */
    fun startReturningRun(): ReturningSource? {
        val state = _returning.value
        if (!state.canContinue) return null
        val started = state.started()
        _returning.value = started
        return started.steps.firstOrNull()?.source
    }

    /** Start fresh: skips both and runs the normal onboarding from its first question. */
    fun startFresh() {
        if (_returning.value.phase != ReturningPhase.SELECTING) return
        // First on to the next page, so the welcome doesn't show in between.
        next(OnboardingStep.WELCOME)
        _returning.update { it.closed() }
    }

    /** The finished run's Continue: into the restored app, or on to the short setup. */
    fun finishReturning() {
        val state = _returning.value
        if (state.phase != ReturningPhase.FINISHED || state.restartRequested) return
        if (state.restoredSetup) {
            _returning.update { it.copy(restartRequested = true) }
        } else {
            next(OnboardingStep.WELCOME)
            _returning.update { it.copy(visible = false) }
        }
    }

    fun retryReturning() {
        _returning.update { it.retried() }
    }

    // Google Drive: account picker (on the screen) -> authorize -> consent if needed -> lookup
    // -> confirm -> restore. Authorization runs here, not in the screen's scope, so recreating
    // the Activity mid-call can't strand the step; the Activity is only held for that call.

    fun driveSignInCancelled() {
        viewModelScope.launch { endDrive(ReturningStepStatus.SKIPPED, ReturningMessage.DRIVE_CANCELLED) }
    }

    fun driveSignInFailed() {
        viewModelScope.launch { endDrive(ReturningStepStatus.FAILED, ReturningMessage.SIGN_IN_FAILED) }
    }

    fun authorizeDrive(activity: Activity, account: Account) {
        viewModelScope.launch {
            val outcome = try {
                container.cloudBackup.authorize(activity, account)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            when (outcome) {
                is DriveCloudBackupClient.AuthOutcome.Token -> lookUpDriveBackup()
                is DriveCloudBackupClient.AuthOutcome.Resolution ->
                    _returning.update { it.copy(driveConsent = outcome.intentSender) }
                null -> endDrive(ReturningStepStatus.FAILED, ReturningMessage.SIGN_IN_FAILED)
            }
        }
    }

    fun driveConsentLaunched() {
        _returning.update { it.copy(driveConsent = null) }
    }

    fun finishDriveAuthorization(activity: Activity, data: Intent?) {
        viewModelScope.launch {
            val ok = try {
                container.cloudBackup.finishAuthorization(activity, data)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (ok) lookUpDriveBackup() else endDrive(ReturningStepStatus.FAILED, ReturningMessage.SIGN_IN_FAILED)
        }
    }

    /** Signed in to Google: find the backup without restoring or uploading anything. */
    private suspend fun lookUpDriveBackup() {
        container.cloudBackup.findBackup()
            .onSuccess { file ->
                if (file == null) {
                    endDrive(ReturningStepStatus.FAILED, ReturningMessage.NO_BACKUP)
                } else {
                    _returning.update { it.copy(confirmingRestore = true, backupModifiedAt = file.modifiedTime) }
                }
            }
            .onFailure { endDrive(ReturningStepStatus.FAILED, returningDriveMessage(it)) }
    }

    fun cancelDriveRestore() {
        if (!_returning.value.confirmingRestore) return
        _returning.update { it.copy(confirmingRestore = false) }
        viewModelScope.launch { endDrive(ReturningStepStatus.SKIPPED, ReturningMessage.DRIVE_CANCELLED) }
    }

    /**
     * Restores the Drive backup over this (still empty) phone. Backup is never turned on
     * before this succeeds: an upload first would replace the real backup with nothing.
     * [OnboardingViewModel.complete] never runs afterwards, since it would overwrite the
     * restored profile, AI and goal settings.
     */
    fun restoreDriveBackup() {
        if (!_returning.value.confirmingRestore) return
        _returning.update { it.restoring() }
        viewModelScope.launch {
            val result = container.cloudBackup.restoreNow()
            val failure = result.exceptionOrNull()
            if (failure != null) {
                // Nothing local changed before the failure; a selected Health Connect
                // import still runs next.
                endDrive(ReturningStepStatus.FAILED, returningDriveMessage(failure))
                return@launch
            }
            val prefs = container.prefs
            // What FudAIApp.onCreate runs once per process: the backup may select a local
            // model this phone hasn't downloaded, or predate a model or speech migration.
            prefs.reconcileLocalModelSelections()
            prefs.migrateAIModelSelections()
            prefs.migrateMatchingSpeechProviderIfNeeded()
            AndroidAppIconManager.apply(container.appContext, AppThemeColor.fromKey(prefs.appThemeColor.first()))
            runCatching { container.rescheduleReminders() }
            // A backup taken mid-setup can hold a profile without a finished onboarding, and
            // Home can't open without a profile (the splash would wait for one forever). Only
            // both together skip setup; otherwise the short setup finishes over the restored data.
            val hasSetup = container.profileRepository.current() != null &&
                prefs.hasCompletedOnboarding.first()
            if (!hasSetup) {
                prefs.setOnboardingCompleted(false)
                val heightMetric = prefs.heightUnit.first() == "cm"
                val weightMetric = prefs.weightUnit.first() == "kg"
                val homeDeficitSource = prefs.homeDeficitSource.first()
                _ui.update {
                    it.copy(heightMetric = heightMetric, weightMetric = weightMetric, homeDeficitSource = homeDeficitSource)
                }
            }
            _returning.update {
                it.copy(restoredBackup = true, restoredSetup = hasSetup).finished(
                    ReturningSource.DRIVE,
                    ReturningStepStatus.DONE,
                    if (hasSetup) null else ReturningMessage.SETUP_MISSING
                )
            }
        }
    }

    /** A Drive step that didn't restore: backup stays off and the account the user signed in
     *  with is forgotten, so Settings shows backup as never set up and nothing can upload
     *  over the Drive copy later. The next picked source runs either way. */
    private suspend fun endDrive(status: ReturningStepStatus, message: ReturningMessage) {
        runCatching { container.cloudBackup.forgetSession() }
        _returning.update { it.finished(ReturningSource.DRIVE, status, message) }
    }

    // Health Connect: sheet (on the screen) -> import -> summary.

    fun healthPermissionLaunched() {
        _returning.update { it.copy(healthPermissionRequested = false) }
    }

    fun healthUnavailable() {
        _returning.update {
            it.copy(healthPermissionRequested = false)
                .finished(ReturningSource.HEALTH, ReturningStepStatus.FAILED, ReturningMessage.HEALTH_UNAVAILABLE)
        }
    }

    /**
     * Health Connect sheet answered: import what Fud AI saved there. After a restore in this
     * run the import only adds what the backup lacks; otherwise it is the regular sync, and
     * the newest weight and body fat then pre-fill the short setup.
     */
    fun importFromHealthConnect(anyGranted: Boolean) {
        if (_returning.value.step(ReturningSource.HEALTH)?.status != ReturningStepStatus.WORKING) return
        if (!anyGranted) {
            _returning.update {
                it.finished(ReturningSource.HEALTH, ReturningStepStatus.FAILED, ReturningMessage.HEALTH_DENIED)
            }
            return
        }
        // complete() writes this flag, so the state must agree or it would switch sync off.
        setHealthConnectEnabled(true)
        viewModelScope.launch {
            container.prefs.setHealthConnectEnabled(true)
            val afterRestore = _returning.value.restoredBackup
            // Nothing can be logged before onboarding, so without a restore everything in the
            // stores came from Health Connect, including what Settings' own reconcile already
            // brought in this session (imports are deduplicated, so running again is safe).
            val before = if (afterRestore) healthRecordCounts() else HealthRecordCounts()
            val imported = runCatching {
                if (afterRestore) container.importHealthConnectAddingOnly()
                else container.syncHealthConnectReadsAndWait()
            }
            imported.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            if (imported.getOrNull() != true) {
                // A failed read or write: say so and offer Try again instead of a summary
                // built from whatever made it in. Imports are deduplicated, so a retry is safe.
                _returning.update {
                    it.finished(ReturningSource.HEALTH, ReturningStepStatus.FAILED, ReturningMessage.HEALTH_READ_FAILED)
                }
                return@launch
            }
            val added = healthRecordCounts() - before
            if (!_returning.value.restoredSetup) {
                container.weightRepository.entries.first().maxByOrNull { it.date }?.let { latest ->
                    onboardingWeightFromReading(latest.weightKg, _ui.value.weightMetric)?.let(::setWeight)
                }
                container.bodyFatRepository.entries.first().maxByOrNull { it.date }?.let { latest ->
                    onboardingBodyFatFromReading(latest.bodyFatFraction)?.let(::setBodyFat)
                }
            }
            _returning.update {
                it.copy(healthAdded = added).finished(ReturningSource.HEALTH, ReturningStepStatus.DONE)
            }
        }
    }

    private suspend fun healthRecordCounts() = HealthRecordCounts(
        meals = container.foodRepository.entries.first().size,
        weighIns = container.weightRepository.entries.first().size,
        other = container.bodyFatRepository.entries.first().size +
            container.workoutRepository.completedSessions.first().size +
            container.importedHealthWorkoutRepository.workouts.first().size
    )

    /**
     * The last button. Someone starting on the free scans without a plan is offered the
     * plans once here; the screen completes onboarding when they are closed, bought or not
     * ([FinalPlansOffer.CLOSED]). Everyone else completes right away.
     */
    fun finish(onDone: () -> Unit) {
        val state = _ui.value
        if (state.finalPlans == FinalPlansOffer.SHOWING) return
        if (state.finalPlans == FinalPlansOffer.NOT_SHOWN && state.offersPlansAtEnd) {
            _ui.value = state.copy(finalPlans = FinalPlansOffer.SHOWING)
            container.hostedUi.show(HostedPrompt.Paywall)
            viewModelScope.launch {
                // Credits can follow a purchase in the same sheet; wait until nothing is up.
                container.hostedUi.prompt.first { it == null }
                _ui.update { it.copy(finalPlans = FinalPlansOffer.CLOSED) }
            }
            return
        }
        complete(onDone)
    }

    fun complete(onDone: () -> Unit) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(submitting = true)
            val state = _ui.value
            val calculated = state.calculatedPlan
            val profile = state.buildProfile().copy(
                planMaintenance = calculated?.maintenance, planMaintenanceFromLogs = calculated?.fromLogs
            )
            calculated?.nutrients?.let {
                container.prefs.setOptionalNutrientGoals(container.prefs.optionalNutrientGoals.first().applying(it))
            }
            container.profileRepository.save(profile)
            container.weightRepository.seedInitialWeightIfEmpty(profile.weightKg)
            // Only seed body fat when the user actually entered one in onboarding
            // (the "Yes I know my body fat %" branch); the "No" branch leaves
            // bodyFatPercentage null and the store stays empty.
            profile.bodyFatPercentage?.let {
                container.bodyFatRepository.seedInitialBodyFatIfEmpty(it)
            }
            container.prefs.setNotificationsEnabled(state.notificationsEnabled)
            container.prefs.setHealthConnectEnabled(state.healthConnectEnabled)
            container.prefs.setAiAccessMode(state.accessMode)
            container.prefs.setSelectedAIProvider(state.aiProvider)
            container.prefs.setSelectedAIModel(state.aiModel)
            // A sign-in is saved already, and its token may have been renewed since.
            if (state.apiKey.isNotBlank() && !container.keyStore.isSignedIn(state.aiProvider)) {
                container.keyStore.setApiKey(state.aiProvider, state.apiKey.trim())
            }
            // With their own key, voice logging starts on the speech provider that matches it.
            // Hosted transcription needs a plan, so someone starting on the free scans logs by
            // voice with the phone's own recognizer; setting it here also keeps the matching
            // migration from moving them to a remote provider they have no key for. A hosted
            // subscriber is left to that migration, as before.
            when {
                state.accessMode == AiAccessMode.BYOK ->
                    container.prefs.setInitialSpeechProviderForAIProvider(state.aiProvider)
                state.startsOnFreeScans ->
                    container.prefs.setInitialSpeechProviderForAIProvider(null)
            }
            // New installs start with Energy Burn on, and Adaptive Goals on unless the
            // user hand-tuned their plan (adaptive would overwrite it). Existing users are
            // untouched — these prefs are only written here and by the Settings toggles.
            // Onboarding just calculated goals, so stamp the weekly adaptive check as done;
            // the first auto-run lands next week.
            container.prefs.setAdaptiveGoalsEnabled(!state.planEdited)
            container.prefs.setHealthEnergyGoalsEnabled(true)
            container.prefs.setAdaptiveGoalsLastCheckDay(LocalDate.now().toString())
            container.prefs.setOnboardingCompleted(true)
            onDone()
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            OnboardingViewModel(container) as T
    }
}
