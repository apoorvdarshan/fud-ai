package com.apoorvdarshan.calorietracker.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FudAILinks
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WorkoutDate
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.services.ProductHuntLaunchReminder
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection
import com.apoorvdarshan.calorietracker.ui.scale.BluetoothScaleIntroDialog
import com.apoorvdarshan.calorietracker.ui.settings.SettingsCategory
import com.apoorvdarshan.calorietracker.ui.settings.SettingsTarget
import com.apoorvdarshan.calorietracker.ui.study.WeightStudyDialog
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedData
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedDebugHost
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedFollowUp
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedFollowUps
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedLaunchStep
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedLoader
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedPresence
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedShowing
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedStoryOrLoading
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchGate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

/** When the one-time prompts are due. Pure, so the order can be tested (iOS `PostUpdatePrompts`). */
object PostUpdatePromptRules {
    /**
     * The Mascot Café invite is for people who had set up the app before it came: someone who
     * starts in onboarding counts as having seen it.
     */
    fun mascotCafeSeen(saved: Boolean, startsOnboarding: Boolean): Boolean = saved || startsOnboarding

    /** What happens when the turn of the "I work out outside Fud AI" offer comes. */
    enum class OutsideWorkouts {
        SHOW,

        /** Not for this person: marked seen, so it never comes up later, and the next one follows. */
        DONE,

        /** Already seen. */
        SEEN
    }

    /** Offered to someone with the setting off and no workout in the Fud AI diary lately. */
    fun outsideWorkouts(
        seen: Boolean,
        trainsOutsideApp: Boolean,
        workouts: WorkoutPersistedState,
        today: LocalDate
    ): OutsideWorkouts = when {
        seen -> OutsideWorkouts.SEEN
        trainsOutsideApp || loggedWorkoutLately(workouts, today) -> OutsideWorkouts.DONE
        else -> OutsideWorkouts.SHOW
    }

    /**
     * Whether the Fud AI diary has a workout in the last 30 days, today included. Like the weekly
     * recap, a day counts with a calculated workout or with work the person logged in its plan.
     * Workouts other apps wrote to Health Connect are stored elsewhere and don't count.
     */
    private fun loggedWorkoutLately(workouts: WorkoutPersistedState, today: LocalDate): Boolean {
        val days = today.minusDays(29)..today
        fun lately(dateKey: String) = WorkoutDate.parse(dateKey)?.let { it in days } == true
        return workouts.completedSessions.any { lately(it.diaryDateKey) } ||
            workouts.dayPlans.any { (day, plan) -> lately(day) && plan.exercises.any { it.hasCalculableWork } }
    }

    /** "How should Home show your deficit?" comes after the offer above: one pop-up per launch. */
    fun shouldAskHomeDeficit(outsideWorkouts: OutsideWorkouts?, seen: Boolean): Boolean =
        outsideWorkouts != OutsideWorkouts.SHOW && !seen

    /** "How workout calories count" comes after both. */
    fun shouldExplainWorkoutCalories(outsideWorkouts: OutsideWorkouts?, homeDeficitSeen: Boolean, seen: Boolean): Boolean =
        outsideWorkouts != OutsideWorkouts.SHOW && homeDeficitSeen && !seen

    /** The Home shortcuts introduction comes after all three. */
    fun shouldIntroduceShortcuts(
        outsideWorkouts: OutsideWorkouts?,
        homeDeficitSeen: Boolean,
        workoutCaloriesSeen: Boolean,
        step: Int
    ): Boolean = outsideWorkouts != OutsideWorkouts.SHOW && homeDeficitSeen && workoutCaloriesSeen && step in 0..1

    /**
     * The Home shortcuts introduction's step (see [ShortcutUpdateDialog]). Step 1, which asks to
     * follow and tip, counts as done (2) when other pop-ups already asked both.
     */
    fun settledShortcutStep(step: Int, askedBefore: Set<UpdateAsk>): Int =
        if (step == 1 && askedBefore.containsAll(UpdateAsk.entries)) 2 else step

    /** Meet the developer is there for its follow links: not shown once another pop-up had them. */
    fun shouldMeetDeveloper(seen: Boolean, askedBefore: Set<UpdateAsk>): Boolean =
        !seen && UpdateAsk.FOLLOW !in askedBefore

    /** The Plus introduction comes after the Bluetooth scale one: one pop-up per launch. */
    fun shouldIntroducePlus(seen: Boolean, bluetoothScaleIntroSeen: Boolean, shortcutIntroStep: Int): Boolean =
        !seen && bluetoothScaleIntroSeen && shortcutIntroStep >= 2

    /**
     * Someone who turned off a monthly plan's renewal is told about yearly once per plan
     * period: [shownForMillis] is the expiry the note was last shown for.
     */
    fun shouldOfferYearly(endingExpiryMillis: Long?, shownForMillis: Long?): Boolean {
        if (endingExpiryMillis == null) return false
        return shownForMillis == null || abs(endingExpiryMillis - shownForMillis) > 1_000
    }
}

/**
 * One-time prompts for *existing* users the first time they open the app after
 * updating: the Live Voice What's new pop-up (once; it covers Plus/Pro and Meet the
 * developer), on a later launch the Bluetooth scale introduction (once), then the Plus
 * introduction (once), then the note about yearly for someone whose monthly plan is
 * running out (once per plan period); each is the only pop-up of its launch, and the rest
 * wait for the next one. After them comes Meet the developer, then a Product Hunt vote
 * sheet during the launch day, then the launch reminder is armed.
 * Fresh installs never qualify — onboarding marks prompts as seen
 * (see PreferencesStore.setOnboardingCompleted).
 *
 * During its season, Fud AI Wrapped 2026 comes before all of these (shared/wrapped/README.md):
 * the stories, then after Close the four pop-ups that follow them, as the launch's only chain.
 * Right after it, and before the Home shortcuts introduction and the rest, comes the one-time
 * offer to turn on "I work out outside Fud AI", also alone on its launch; whoever doesn't need it
 * goes straight on to the next ones, each once for everyone and alone too: how Home shows the
 * deficit, then how workout calories count.
 *
 * To follow and to tip are each asked once across all of these ([UpdateAsk]): a pop-up leaves
 * out what was already asked when it opened.
 */
@Composable
fun PostUpdatePromptsHost(
    container: AppContainer,
    enabled: Boolean,
    onTurnOnOutsideWorkouts: () -> Unit,
    onOpenBluetoothScale: () -> Unit = {},
    wrappedLaunchAllowed: Boolean = enabled,
    launchId: Long = 0L
) {
    val prefs = container.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shortcutStep by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(2) }
    // Saved, so a rotation keeps it on screen.
    var showOutsideWorkouts by rememberSaveable { mutableStateOf(false) }
    /** The choice on screen; null while the question is not shown. */
    var homeDeficitChoice by rememberSaveable { mutableStateOf<HomeDeficitSource?>(null) }
    var showWorkoutCalories by rememberSaveable { mutableStateOf(false) }
    var energyBurnOn by rememberSaveable { mutableStateOf(false) }
    var showMeetDeveloper by remember { mutableStateOf(false) }
    var showProductHuntLaunch by remember { mutableStateOf(false) }
    var showWhatsNew by remember { mutableStateOf(false) }
    var whatsNewAccess by remember { mutableStateOf<WhatsNewAccess?>(null) }
    var showBluetoothScaleIntro by remember { mutableStateOf(false) }
    var showPlusIntro by remember { mutableStateOf(false) }
    var plusIntroAccess by remember { mutableStateOf<WhatsNewAccess?>(null) }
    var weightStudyProfile by remember { mutableStateOf<UserProfile?>(null) }
    var showYearlyOffer by remember { mutableStateOf(false) }
    // What of Wrapped is on screen, and on which card, is saved: rotating, a theme change or
    // Android ending the app in the background brings it back where it was. Only Close on the
    // last card (or the pop-ups' own buttons) takes it away.
    var wrappedShowing by rememberSaveable { mutableStateOf(WrappedShowing.NONE) }
    var wrappedCard by rememberSaveable { mutableIntStateOf(0) }
    var wrappedData by remember { mutableStateOf<WrappedData?>(null) }
    var wrappedFollowUpStep by rememberSaveable { mutableStateOf<Int?>(null) }
    var wrappedCheckedLaunch by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }
    // What had been asked when each of these opened. Saved, so the one that comes back after a
    // rotation still has the pages it was showing.
    var shortcutAskedBefore by rememberSaveable { mutableStateOf<Set<UpdateAsk>?>(null) }
    var whatsNewAskedBefore by rememberSaveable { mutableStateOf<Set<UpdateAsk>?>(null) }
    var plusIntroAskedBefore by rememberSaveable { mutableStateOf<Set<UpdateAsk>?>(null) }
    var meetDeveloperAskedBefore by rememberSaveable { mutableStateOf<Set<UpdateAsk>?>(null) }
    val openWrappedRequest by WrappedNotifications.openRequest.collectAsState()

    fun openWrapped(showing: WrappedShowing, data: WrappedData?) {
        wrappedData = data
        wrappedCard = 0
        wrappedShowing = showing
    }

    // Restored after a restart, or opened before the year was read: read it now. If it cannot
    // be read there is nothing to show, so it closes rather than spinning for ever; the first
    // showing also closes if the person turns out not to qualify (diary entries deleted since
    // the last read), and the read has already recorded that for the next launch.
    LaunchedEffect(wrappedShowing) {
        if (wrappedShowing == WrappedShowing.NONE || wrappedData != null) return@LaunchedEffect
        val data = runCatching { WrappedLoader.load(container) }.getOrNull()
        val unqualified = wrappedShowing == WrappedShowing.FIRST &&
            data != null && !Wrapped2026.isEligible(onboarded = true, daysLogged = data.stats.daysLogged)
        if (data == null || data.stats.cards.isEmpty() || unqualified) wrappedShowing = WrappedShowing.NONE else wrappedData = data
    }

    // A tap on "Your Wrapped is ready": the first showing (pop-ups after Close) while Wrapped
    // is not completed, else the replay without them. It was asked for, so it opens even on a
    // launch that would not show pop-ups by itself.
    LaunchedEffect(openWrappedRequest) {
        if (!openWrappedRequest) return@LaunchedEffect
        // Read first, then clear and open with no suspension in between: clearing changes this
        // effect's key, which cancels it at its next suspension point.
        val saved = prefs.wrapped2026LaunchPrefs()
        WrappedNotifications.openRequest.value = false
        if (wrappedShowing != WrappedShowing.NONE || wrappedFollowUpStep != null || WrappedPresence.isShowing) return@LaunchedEffect
        if (!saved.onboarded) return@LaunchedEffect
        openWrapped(if (saved.completed) WrappedShowing.REPLAY else WrappedShowing.FIRST, null)
    }

    // Debug builds can open Wrapped with sample data from an intent extra.
    if (com.apoorvdarshan.calorietracker.BuildConfig.DEBUG) WrappedDebugHost(container)

    /** Nothing new is put over a voice conversation or an open paywall. */
    fun canInterrupt() = !container.voiceAssistant.isActive && container.hostedUi.prompt.value == null

    // Wrapped on each launch (WrappedLaunchGate): it waits for the saved diary, so a slow first
    // read can't make the year look empty, and a launch that cannot show it leaves it to the
    // next one rather than to the next time Android recreates the screen. When the person is
    // already known to qualify (WrappedLaunchPlan) it opens as soon as the app is on screen and
    // the year loads behind the stories' loading screen.
    LaunchedEffect(wrappedLaunchAllowed, launchId) {
        if (wrappedCheckedLaunch == launchId) return@LaunchedEffect
        // Only the first frame settles: a shortcut, voice or shared-meal launch is already known
        // (taskLaunch) before the screen is composed.
        delay(300)
        // Includes a replay opened from the Progress banner or Settings, which this host can't see.
        fun onScreen() = wrappedShowing != WrappedShowing.NONE || wrappedFollowUpStep != null || WrappedPresence.isShowing
        val decision = WrappedLaunchGate.decide(
            launchId = launchId,
            checkedLaunchId = wrappedCheckedLaunch,
            taskLaunch = !wrappedLaunchAllowed,
            onboarded = prefs.hasCompletedOnboarding.first(),
            interruptible = canInterrupt() && !container.analyzingFood.value,
            onScreen = onScreen()
        )
        when (decision) {
            WrappedLaunchGate.Decision.ALREADY_SHOWING -> wrappedCheckedLaunch = launchId
            WrappedLaunchGate.Decision.CHECK -> {
                val step = WrappedLoader.launchStep(container)
                // Something took the screen while the year was read (food analysis included): the
                // next launch looks again.
                if (!canInterrupt() || container.analyzingFood.value || onScreen()) return@LaunchedEffect
                wrappedCheckedLaunch = launchId
                when (step) {
                    is WrappedLaunchStep.ShowWrapped -> openWrapped(WrappedShowing.FIRST, step.data)
                    WrappedLaunchStep.ShowWrappedWhileLoading -> openWrapped(WrappedShowing.FIRST, null)
                    is WrappedLaunchStep.ShowFollowUps -> wrappedFollowUpStep = step.step
                    WrappedLaunchStep.None -> Unit
                }
            }
            WrappedLaunchGate.Decision.NEXT_LAUNCH, WrappedLaunchGate.Decision.DONE -> Unit
        }
    }

    suspend fun armProductHuntReminder(): Boolean =
        container.notifications.scheduleProductHuntLaunchReminderIfNeeded(prefs)

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        scope.launch {
            if (granted) {
                armProductHuntReminder()
            } else {
                // Ask once: denying means we stop retrying the PH reminder on every launch.
                prefs.setProductHuntLaunchNotificationScheduled(true)
            }
        }
    }

    suspend fun finishFlow() {
        val needsPermission = armProductHuntReminder()
        if (needsPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    suspend fun continueToProductHuntLaunch() {
        if (prefs.hasSeenProductHuntLaunchPrompt.first() ||
            ProductHuntLaunchReminder.plan(System.currentTimeMillis()) != ProductHuntLaunchReminder.Plan.FireNow
        ) {
            finishFlow()
            return
        }
        delay(400)
        showProductHuntLaunch = true
    }

    suspend fun continueToMeetDeveloper() {
        val seen = prefs.hasSeenMeetDeveloperPrompt.first()
        val askedBefore = meetDeveloperAskedBefore ?: prefs.updateAsksMade()
        if (!PostUpdatePromptRules.shouldMeetDeveloper(seen, askedBefore)) {
            if (!seen) prefs.setHasSeenMeetDeveloperPrompt(true)
            continueToProductHuntLaunch()
            return
        }
        meetDeveloperAskedBefore = askedBefore
        // Mark seen only on Done so opening Instagram/X and returning keeps the dialog.
        showMeetDeveloper = true
    }

    /**
     * Its last page covers Meet the developer (left out only when its links were already shown)
     * and its access page the one-time upsell.
     */
    suspend fun finishWhatsNew(reachedEnd: Boolean) {
        prefs.setHasSeenWhatsNewLiveVoice(true)
        if (reachedEnd) prefs.setHasSeenMeetDeveloperPrompt(true)
        if (container.billing.entitlement.value.isEntitled) {
            prefs.setHasSeenHostedUpsellPrompt(true)
        }
    }

    /** The Plus introduction ends on the same developer page, which covers Meet the developer. */
    suspend fun finishPlusIntro(reachedEnd: Boolean) {
        prefs.setHasSeenPlusIntro(true)
        if (reachedEnd) prefs.setHasSeenMeetDeveloperPrompt(true)
    }

    /**
     * The expiry of a monthly plan whose renewal is off, while its owner has not been told
     * about yearly for this plan period. A failed RevenueCat refresh says nothing about the
     * plan, so nothing is shown then.
     */
    suspend fun endingPlanToMention(): Long? {
        val billing = container.billing
        if (!billing.isAvailable || !billing.refreshCustomerInfo()) return null
        val ending = billing.entitlement.value.endingMonthlyPlanExpiry?.time
        return ending?.takeIf {
            PostUpdatePromptRules.shouldOfferYearly(it, prefs.renewalOfferShownForExpiry.first())
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        // Let the first frame settle before interrupting.
        delay(2_500)
        if (!prefs.hasCompletedOnboarding.first()) return@LaunchedEffect
        // Wrapped first, alone on its launch: when it (or its pop-ups) is due, the check
        // above opens it and nothing else here shows.
        if (WrappedLoader.launchStep(container) != WrappedLaunchStep.None) return@LaunchedEffect
        // Still open after a rotation: the asks it has just made must not count as done here.
        if (showOutsideWorkouts || homeDeficitChoice != null || showWorkoutCalories || shortcutStep in 0..1) {
            return@LaunchedEffect
        }
        // Both reads wait for what is saved. Without a readable profile there is no setting to
        // offer, so this waits for a later launch.
        val outsideWorkouts = container.profileRepository.current()?.let { profile ->
            PostUpdatePromptRules.outsideWorkouts(
                seen = prefs.hasSeenOutsideWorkoutsIntro.first(),
                trainsOutsideApp = profile.trainsOutsideApp,
                workouts = container.workoutRepository.state.first(),
                today = LocalDate.now()
            )
        }
        when (outsideWorkouts) {
            PostUpdatePromptRules.OutsideWorkouts.SHOW -> {
                // Alone on its launch; when it cannot be shown now it waits for the next one.
                if (canInterrupt()) showOutsideWorkouts = true
                return@LaunchedEffect
            }
            PostUpdatePromptRules.OutsideWorkouts.DONE -> prefs.setHasSeenOutsideWorkoutsIntro(true)
            PostUpdatePromptRules.OutsideWorkouts.SEEN, null -> Unit
        }
        val homeDeficitSeen = prefs.hasSeenHomeDeficitIntro.first()
        if (PostUpdatePromptRules.shouldAskHomeDeficit(outsideWorkouts, homeDeficitSeen)) {
            val saved = prefs.homeDeficitSource.first()
            if (canInterrupt()) homeDeficitChoice = saved
            return@LaunchedEffect
        }
        val workoutCaloriesSeen = prefs.hasSeenWorkoutCaloriesIntro.first()
        if (PostUpdatePromptRules.shouldExplainWorkoutCalories(outsideWorkouts, homeDeficitSeen, workoutCaloriesSeen)) {
            energyBurnOn = prefs.healthEnergyGoalsEnabled.first() && prefs.healthConnectEnabled.first()
            if (canInterrupt()) showWorkoutCalories = true
            return@LaunchedEffect
        }
        val askedBefore = prefs.updateAsksMade()
        val savedStep = prefs.shortcutIntroStep.first()
        val pendingStep = PostUpdatePromptRules.settledShortcutStep(savedStep, askedBefore)
        if (pendingStep != savedStep) prefs.setShortcutIntroStep(pendingStep)
        if (PostUpdatePromptRules.shouldIntroduceShortcuts(outsideWorkouts, homeDeficitSeen, workoutCaloriesSeen, pendingStep)) {
            if (!container.voiceAssistant.isActive) {
                shortcutAskedBefore = askedBefore
                shortcutStep = pendingStep
            }
            return@LaunchedEffect
        }
        if (!prefs.hasSeenWhatsNewLiveVoice.first()) {
            whatsNewAccess = loadWhatsNewAccess(container)
            // A conversation that started meanwhile wins; the pop-up waits for the next launch.
            if (container.voiceAssistant.isActive) {
                finishFlow()
                return@LaunchedEffect
            }
            container.notifications.cancelWhatsNew()
            whatsNewAskedBefore = whatsNewAskedBefore ?: prefs.updateAsksMade()
            showWhatsNew = true
            return@LaunchedEffect
        }
        val bluetoothScaleIntroSeen = prefs.hasSeenBluetoothScaleIntro.first()
        if (!bluetoothScaleIntroSeen) {
            // One introduction a launch: the prompts after it wait for the next one. So does
            // this one while a voice conversation is going on.
            if (!container.voiceAssistant.isActive) showBluetoothScaleIntro = true
            return@LaunchedEffect
        }
        if (PostUpdatePromptRules.shouldIntroducePlus(
                seen = prefs.hasSeenPlusIntro.first(),
                bluetoothScaleIntroSeen = bluetoothScaleIntroSeen,
                shortcutIntroStep = pendingStep
            )
        ) {
            val access = loadWhatsNewAccess(container)
            val plusAskedBefore = plusIntroAskedBefore ?: prefs.updateAsksMade()
            when (WhatsNewPages.plusLaunch(access, plusAskedBefore)) {
                WhatsNewPages.PlusLaunch.SHOW -> {
                    // Alone on its launch too; when it cannot be shown now it waits for the next one.
                    if (canInterrupt()) {
                        plusIntroAccess = access
                        plusIntroAskedBefore = plusAskedBefore
                        showPlusIntro = true
                    }
                    return@LaunchedEffect
                }
                WhatsNewPages.PlusLaunch.LATER -> return@LaunchedEffect
                WhatsNewPages.PlusLaunch.DONE -> prefs.setHasSeenPlusIntro(true)
            }
        }
        // The weight study comes once the introductions are done, also alone on its launch.
        val profile = container.profileRepository.current()
        if (WeightStudy.isShown && profile != null && WeightStudy.canTakePart(profile) &&
            !prefs.hasSeenWeightStudyIntro.first() && !container.weightStudy.state.value.isSharing
        ) {
            container.weightStudy.refreshPeople()
            if (container.weightStudy.state.value.isTakingPeople) {
                if (canInterrupt()) weightStudyProfile = profile
                return@LaunchedEffect
            }
        }
        val endingPlanExpiry = endingPlanToMention()
        if (endingPlanExpiry != null) {
            if (canInterrupt()) {
                prefs.setRenewalOfferShownForExpiry(endingPlanExpiry)
                showYearlyOffer = true
            }
            return@LaunchedEffect
        }
        continueToMeetDeveloper()
    }

    if (wrappedShowing == WrappedShowing.FIRST) {
        WrappedStoryOrLoading(
            data = wrappedData,
            startCard = wrappedCard,
            onCardChange = { wrappedCard = it },
            onClose = {
                wrappedShowing = WrappedShowing.NONE
                wrappedData = null
                scope.launch {
                    // Done only now, so a killed app shows the stories again next launch.
                    prefs.setWrapped2026Completed(true)
                    WrappedNotifications.onCompleted(context)
                    val step = WrappedFollowUp.nextStep(prefs.wrapped2026FollowUpStep.first(), prefs.updateAsksMade())
                    if (step != null) {
                        delay(350)
                        wrappedFollowUpStep = step
                    }
                }
            }
        )
    }

    if (wrappedShowing == WrappedShowing.REPLAY) {
        WrappedStoryOrLoading(
            data = wrappedData,
            startCard = wrappedCard,
            onCardChange = { wrappedCard = it },
            onClose = {
                wrappedShowing = WrappedShowing.NONE
                wrappedData = null
            }
        )
    }

    wrappedFollowUpStep?.let { step ->
        WrappedFollowUps(container, startStep = step, persist = true, onFinished = { wrappedFollowUpStep = null })
    }

    if (enabled && showOutsideWorkouts) {
        // Only its own buttons count as having seen it, so a killed app shows it again.
        OutsideWorkoutsDialog(
            onTurnOn = {
                showOutsideWorkouts = false
                onTurnOnOutsideWorkouts()
                scope.launch { prefs.setHasSeenOutsideWorkoutsIntro(true) }
            },
            onNotNow = {
                showOutsideWorkouts = false
                scope.launch { prefs.setHasSeenOutsideWorkoutsIntro(true) }
            }
        )
    }

    homeDeficitChoice?.takeIf { enabled }?.let { choice ->
        val healthConnected by prefs.healthConnectEnabled.collectAsState(initial = false)
        HomeDeficitDialog(
            selected = choice,
            healthConnected = healthConnected,
            onSelect = { homeDeficitChoice = it },
            showsSettingsHint = true,
            // Only Done saves the choice and counts as having seen it.
            onDone = {
                homeDeficitChoice = null
                scope.launch {
                    prefs.setHomeDeficitSource(choice)
                    prefs.setHasSeenHomeDeficitIntro(true)
                }
            },
            onDismissRequest = {}
        )
    }

    if (enabled && showWorkoutCalories) {
        // Only its own buttons count as having seen it.
        val finish = {
            showWorkoutCalories = false
            scope.launch { prefs.setHasSeenWorkoutCaloriesIntro(true) }
        }
        WorkoutCaloriesDialog(
            onGotIt = { finish() },
            onOpenEnergyBurn = if (energyBurnOn) null else {
                {
                    finish()
                    container.navigator.showSettings(SettingsCategory.GOALS_NUTRITION, SettingsTarget.ENERGY_BURN)
                }
            },
            onDismissRequest = {}
        )
    }

    if (enabled && shortcutStep in 0..1) {
        ShortcutUpdateDialog(container, shortcutStep, shortcutAskedBefore.orEmpty()) { next ->
            scope.launch {
                prefs.setShortcutIntroStep(next)
                shortcutStep = next
            }
        }
    }

    if (showWhatsNew) {
        WhatsNewDialog(
            container = container,
            access = whatsNewAccess,
            askedBefore = whatsNewAskedBefore.orEmpty(),
            onClose = {
                showWhatsNew = false
                scope.launch {
                    finishWhatsNew(reachedEnd = true)
                    continueToProductHuntLaunch()
                }
            },
            onAddKey = {
                showWhatsNew = false
                scope.launch {
                    finishWhatsNew(reachedEnd = false)
                    container.navigator.showSettings(VoiceSettingsSection.AI_PROVIDERS)
                    finishFlow()
                }
            }
        )
    }

    if (showBluetoothScaleIntro) {
        // Only its own buttons count as having seen it.
        BluetoothScaleIntroDialog(
            onSetUp = {
                showBluetoothScaleIntro = false
                scope.launch {
                    prefs.setHasSeenBluetoothScaleIntro(true)
                    onOpenBluetoothScale()
                }
            },
            onNotNow = {
                showBluetoothScaleIntro = false
                scope.launch { prefs.setHasSeenBluetoothScaleIntro(true) }
            }
        )
    }

    weightStudyProfile?.let { profile ->
        WeightStudyDialog(container.weightStudy, profile) {
            weightStudyProfile = null
            scope.launch { prefs.setHasSeenWeightStudyIntro(true) }
        }
    }

    if (showPlusIntro) {
        // Only its own buttons count as having seen it, so a killed app shows it again.
        WhatsNewDialog(
            container = container,
            access = plusIntroAccess,
            edition = WhatsNewEdition.PLUS,
            askedBefore = plusIntroAskedBefore.orEmpty(),
            onClose = {
                showPlusIntro = false
                scope.launch { finishPlusIntro(reachedEnd = true) }
            },
            onAddKey = {},
            onTryFree = {
                showPlusIntro = false
                scope.launch {
                    // Their own key stays saved; this only says who runs the AI.
                    prefs.setAiAccessMode(AiAccessMode.HOSTED)
                    finishPlusIntro(reachedEnd = false)
                }
            }
        )
    }

    if (showYearlyOffer) {
        YearlyOfferDialog(
            onSeeYearly = {
                showYearlyOffer = false
                container.hostedUi.show(HostedPrompt.YearlyPlans)
            },
            onNotNow = { showYearlyOffer = false }
        )
    }

    if (showMeetDeveloper) {
        MarkAsked(prefs, setOf(UpdateAsk.FOLLOW))
        MeetDeveloperDialog(
            onDone = {
                showMeetDeveloper = false
                scope.launch {
                    prefs.setHasSeenMeetDeveloperPrompt(true)
                    continueToProductHuntLaunch()
                }
            }
        )
    }
    if (showProductHuntLaunch) {
        ProductHuntLaunchDialog(
            onVote = {
                showProductHuntLaunch = false
                scope.launch {
                    prefs.setHasSeenProductHuntLaunchPrompt(true)
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FudAILinks.PRODUCT_HUNT)))
                    finishFlow()
                }
            },
            onNotNow = {
                showProductHuntLaunch = false
                scope.launch {
                    prefs.setHasSeenProductHuntLaunchPrompt(true)
                    finishFlow()
                }
            }
        )
    }
}

/** Offers "I work out outside Fud AI" from Settings, in the words that explain it there. */
@Composable
private fun OutsideWorkoutsDialog(onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    FudGlassDialog(onDismissRequest = {}) {
        // Long translations and large text scroll; the buttons below stay in view.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconTile(Icons.Outlined.FitnessCenter, color = AppMeaning.EnergyBurn)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.post_update_outside_workouts_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = stringResource(R.string.settings_help_trains_outside_app),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.cloud_backup_turn_on),
            onPrimary = onTurnOn,
            dismissText = stringResource(R.string.post_update_product_hunt_not_now),
            onDismiss = onNotNow
        )
    }
}

/** For someone who turned off a monthly plan's renewal: yearly costs less per month. */
@Composable
private fun YearlyOfferDialog(onSeeYearly: () -> Unit, onNotNow: () -> Unit) {
    FudGlassDialog(onDismissRequest = onNotNow) {
        Text(
            text = stringResource(R.string.renewal_offer_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.renewal_offer_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.renewal_offer_see_yearly),
            onPrimary = onSeeYearly,
            dismissText = stringResource(R.string.post_update_product_hunt_not_now),
            onDismiss = onNotNow
        )
    }
}

@Composable
private fun ProductHuntLaunchDialog(onVote: () -> Unit, onNotNow: () -> Unit) {
    FudGlassDialog(onDismissRequest = {}) {
        Text(
            text = stringResource(R.string.post_update_product_hunt_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.post_update_product_hunt_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        FudGlassDialogActions(
            primaryText = stringResource(R.string.about_vote_ph),
            onPrimary = onVote,
            dismissText = stringResource(R.string.post_update_product_hunt_not_now),
            onDismiss = onNotNow
        )
    }
}

@Composable
private fun MeetDeveloperDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    // Ignore back / outside tap — only Done closes, so users can hop to Instagram and return.
    FudGlassDialog(onDismissRequest = {}) {
        Text(
            text = stringResource(R.string.post_update_meet_dev_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.post_update_meet_dev_greeting),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = stringResource(R.string.post_update_meet_dev_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
        Column {
            LinkRow(Icons.Filled.AlternateEmail, stringResource(R.string.about_follow_x)) { open(FudAILinks.X) }
            LinkRow(Icons.Filled.CameraAlt, stringResource(R.string.about_follow_instagram)) { open(FudAILinks.INSTAGRAM) }
            LinkRow(Icons.Filled.Forum, stringResource(R.string.about_join_discord)) { open(FudAILinks.DISCORD) }
            LinkRow(Icons.Filled.ThumbUp, stringResource(R.string.about_vote_ph)) { open(FudAILinks.PRODUCT_HUNT) }
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = onDone
        )
    }
}

/** A link out of the app, as the update pop-ups list them. */
@Composable
internal fun LinkRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    AppRow(
        title = label,
        modifier = modifier.clickable(role = Role.Button, onClick = onClick),
        icon = icon,
        subtitle = subtitle
    ) {
        Icon(
            Icons.Filled.NorthEast,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            modifier = Modifier.size(16.dp)
        )
    }
}
