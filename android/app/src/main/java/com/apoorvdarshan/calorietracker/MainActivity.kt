package com.apoorvdarshan.calorietracker

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.apoorvdarshan.calorietracker.data.StartupPreferences
import com.apoorvdarshan.calorietracker.models.ChallengeGroupInvite
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.QuickActionRequest
import com.apoorvdarshan.calorietracker.services.MealShare
import com.apoorvdarshan.calorietracker.services.QuickActionShortcutManager
import com.apoorvdarshan.calorietracker.services.ReviewPrompter
import com.apoorvdarshan.calorietracker.services.ai.AiModelListUpdate
import com.apoorvdarshan.calorietracker.services.signin.AiSignInReturnActivity
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.services.voice.VoiceEntryPoints
import com.apoorvdarshan.calorietracker.ui.computerlink.ComputerLinkPrompt
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.MascotCafeIntro
import com.apoorvdarshan.calorietracker.ui.components.PostUpdatePromptRules
import com.apoorvdarshan.calorietracker.ui.home.ImportSharedMealSheet
import com.apoorvdarshan.calorietracker.ui.navigation.FudAINavHost
import com.apoorvdarshan.calorietracker.ui.settings.SettingsCategory
import com.apoorvdarshan.calorietracker.ui.settings.message
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import com.apoorvdarshan.calorietracker.ui.theme.LocalNutrientColors
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// AppCompatActivity so AppCompatDelegate.setApplicationLocales applies on API 26–32 (#372).
open class MainActivity : AppCompatActivity() {
    // Shared-meal deep link (issue #107). Non-empty -> the confirm sheet is shown over the app.
    private var pendingSharedMeals by mutableStateOf<List<FoodEntry>>(emptyList())
    private var pendingQuickAction by mutableStateOf<QuickActionRequest?>(null)
    // Tile, launcher shortcut or widget: open straight into a voice conversation.
    private var pendingVoiceLaunch by mutableStateOf<Long?>(null)
    // A link that opens a page in Settings.
    private var pendingSettingsPage by mutableStateOf<SettingsCategory?>(null)
    /** This launch of the app; see [AppLaunchState]. */
    private val launchState: AppLaunchState by viewModels()
    /** Set when the app leaves the screen, so the next onResume starts a new launch. */
    private var returningFromBackground = false

    /** Decode a `fudai://add-meal` link (if that's what launched us) into pending meals. */
    private fun handleShareIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (!MealShare.handles(uri)) return
        MealShare.meals(uri)?.let {
            pendingSharedMeals = it
            launchState.taskLaunch = true
        }
    }

    /** `fudai://connect-chatgpt` opens Settings → Connect to ChatGPT and does nothing else. */
    private fun handleChatGptIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "fudai" || uri.host != "connect-chatgpt") return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.data = null
        pendingSettingsPage = SettingsCategory.CHATGPT_LINK
        launchState.taskLaunch = true
    }

    /** https://www.fud-ai.app/join-challenge#CODE opens the challenge page on "Join with a code". */
    private fun handleChallengeInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        val code = ChallengeGroupInvite.codeFrom(uri.scheme, uri.host, uri.path, uri.fragment) ?: return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.data = null
        (application as FudAIApp).container.navigator.pendingChallengeInvite.value = code
        launchState.taskLaunch = true
    }

    private fun handleQuickActionIntent(intent: Intent?) {
        val action = QuickActionShortcutManager.actionFrom(intent) ?: return
        pendingQuickAction = QuickActionRequest(action)
        launchState.taskLaunch = true
        intent?.action = null
    }

    private fun handleVoiceIntent(intent: Intent?) {
        if (!VoiceEntryPoints.isVoiceLaunch(intent)) return
        pendingVoiceLaunch = System.nanoTime()
        launchState.taskLaunch = true
        VoiceEntryPoints.consume(intent)
    }

    private fun handleSignInReturn(intent: Intent?) {
        if (intent?.getBooleanExtra(AiSignInReturnActivity.EXTRA_RETURNED, false) != true) return
        intent.removeExtra(AiSignInReturnActivity.EXTRA_RETURNED)
        launchState.taskLaunch = true
    }

    private fun handlePlayStoreIntent(intent: Intent?) {
        if (intent?.action != AndroidUpdateChecker.ACTION_OPEN_PLAY_STORE) return
        AndroidUpdateChecker.openPlayStore(this)
        intent.action = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
        handleChatGptIntent(intent)
        handleChallengeInvite(intent)
        handleQuickActionIntent(intent)
        handleSignInReturn(intent)
        handlePlayStoreIntent(intent)
        handleWrappedDebugIntent(intent)
        com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.handleIntent(intent)
        handleVoiceIntent(intent)
    }

    /** Debug builds only: opens Fud AI Wrapped with sample data (see WrappedDebug). */
    private fun handleWrappedDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        // "--ei debug_wrapped_notify 5": "Your Wrapped is ready" in 5 seconds, plan aside.
        val notifyIn = intent.getIntExtra("debug_wrapped_notify", -1)
        if (notifyIn >= 0) {
            intent.removeExtra("debug_wrapped_notify")
            com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.debugFireIn(applicationContext, notifyIn)
        }
        // "--ez debug_wrapped_reset true": Wrapped as before its first showing (not completed,
        // no pop-ups moved past, not hidden, and whether the person qualifies not known yet).
        if (intent.getBooleanExtra("debug_wrapped_reset", false)) {
            intent.removeExtra("debug_wrapped_reset")
            val prefs = (application as FudAIApp).container.prefs
            lifecycleScope.launch {
                prefs.setWrapped2026Completed(false)
                prefs.setWrapped2026FollowUpStep(0)
                prefs.setWrapped2026Hidden(false)
                prefs.setWrapped2026Eligible(null)
            }
        }
        // "--ez debug_seed_sample true": fill the diary with a sample year (SampleDataSeeder).
        if (intent.getBooleanExtra("debug_seed_sample", false)) {
            intent.removeExtra("debug_seed_sample")
            val container = (application as FudAIApp).container
            lifecycleScope.launch {
                val result = com.apoorvdarshan.calorietracker.debug.SampleDataSeeder.seed(container)
                android.util.Log.i("FudAISeed", result)
                android.widget.Toast.makeText(this@MainActivity, result, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        if (!intent.getBooleanExtra("debug_wrapped", false)) return
        com.apoorvdarshan.calorietracker.ui.wrapped.WrappedDebug.request.value =
            com.apoorvdarshan.calorietracker.ui.wrapped.WrappedDebug.Request(
                startCard = intent.getIntExtra("debug_wrapped_card", 0),
                followUp = intent.getIntExtra("debug_wrapped_followup", -1).takeIf { it >= 0 },
                sparse = intent.getBooleanExtra("debug_wrapped_sparse", false),
                real = intent.getBooleanExtra("debug_wrapped_real", false)
            )
        intent.removeExtra("debug_wrapped")
    }
    override fun onSaveInstanceState(outState: Bundle) {
        pendingVoiceLaunch?.let { outState.putLong("pendingVoiceLaunch", it) }
        (application as FudAIApp).container.navigator.pendingChallengeInvite.value
            ?.let { outState.putString("pendingChallengeInvite", it) }
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        // A return from the background is a fresh launch; onNewIntent (which comes after this)
        // marks it again when a shortcut, the voice entry or a shared meal brought the app back.
        if (returningFromBackground) launchState.taskLaunch = false
        // A rest that ends while the app is visible is announced in-app, not by notification.
        (application as FudAIApp).container.workoutRestTimer.setAppInForeground(true)
        // The Bluetooth scale is only listened to while the app is on screen.
        (application as FudAIApp).container.bluetoothScale.setForeground(true)
        (application as FudAIApp).container.computerLink.setOnScreen(true)
        // Repeating foods that came due while the app was away are logged now (#805).
        (application as FudAIApp).container.repeatingFoods.logDueInBackground()
        // Water reminder slots that ended without notification permission come back with it (#815).
        lifecycleScope.launch { (application as FudAIApp).container.restoreRemindersAfterPermission() }
        if (!(application as FudAIApp).backgroundServicesEnabled) return
        (application as FudAIApp).container.chatGptLink.setOnScreen(true)
        lifecycleScope.launch {
            // Adaptive Goals auto-runs the full goal calculation about once a week (Energy Burn,
            // when on, supplies the measured-burn anchor it consumes — separate toggle).
            val container = (application as FudAIApp).container
            // None of this is needed to show the first screen.
            FirstFrame.drawn.first { it }
            launch { AiModelListUpdate.checkIfDue(applicationContext) }
            // Apart from the steps below, so a slow COROS doesn't hold them up.
            launch { if (container.coros.syncIfDue()) container.sendChallengeScoreInBackground() }
            // Keep the Hosted AI plan current (renewals, cancellations, pending purchases)
            // before Adaptive Goals, which may run through Hosted AI. The quota refresh
            // runs alongside so it does not hold up the work below.
            if (container.billing.refreshCustomerInfo() && container.billing.entitlement.value.isEntitled) {
                launch { container.hostedQuota.refresh() }
            }
            container.refreshAdaptiveGoalsIfNeeded()
            // Pull any new external weight / body-fat readings (e.g. a Withings scale)
            // from Health Connect into the app on every foreground (issue #91).
            container.syncHealthConnectReads()
            container.weightStudy.sync()
            // After that sync, so a workout it brought in counts.
            container.sendChallengeScoreInBackground()
        }
    }

    override fun onResume() {
        super.onResume()
        if (returningFromBackground) {
            returningFromBackground = false
            launchState.newLaunch()
            (application as FudAIApp).container.aiSignIn.cameBack()
            (application as FudAIApp).container.coros.cameBack()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) returningFromBackground = true
        (application as FudAIApp).container.workoutRestTimer.setAppInForeground(false)
        (application as FudAIApp).container.bluetoothScale.setForeground(false)
        if (!isChangingConfigurations) (application as FudAIApp).container.computerLink.setOnScreen(false)
        if (!(application as FudAIApp).backgroundServicesEnabled) return
        lifecycleScope.launch {
            runCatching { (application as FudAIApp).container.cloudBackup.autoBackupIfNeeded() }
        }
        if (!isChangingConfigurations) (application as FudAIApp).container.sendChallengeScoreInBackground()
        if (!isChangingConfigurations) (application as FudAIApp).container.chatGptLink.setOnScreen(false)
        // Going to the background re-arms (or cancels) "Your Wrapped is ready".
        lifecycleScope.launch {
            com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.refresh(applicationContext, (application as FudAIApp).container)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val activityStart = SystemClock.elapsedRealtime()
        // Must run before super.onCreate so the system swaps the splash theme
        // back to Theme.FudAI before the first frame, preventing a white flash
        // on cold start. The splash uses a transparent foreground mark over
        // the app's light/dark splash background.
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FudAIApp
        // Launch the Play in-app review card once, right after the first
        // successful food log (see ReviewPrompter). Silently no-ops on devices
        // without Play services or when Play declines to show the card.
        lifecycleScope.launch {
            if (!(application as FudAIApp).backgroundServicesEnabled) return@launch
            ReviewPrompter.requestReview.collect { wanted ->
                if (!wanted) return@collect
                ReviewPrompter.consumed()
                delay(1_500)
                runCatching {
                    val manager = ReviewManagerFactory.create(this@MainActivity)
                    val info = manager.requestReview()
                    manager.launchReview(this@MainActivity, info)
                }
            }
        }

        val container = (application as FudAIApp).container
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.aiSignIn.status.collect { status ->
                    val message = status.message(this@MainActivity) ?: return@collect
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                    container.aiSignIn.clearStatus()
                }
            }
        }
        // Consume the explicit developer flag before starting the async read.
        val resetOnboarding = intent?.getBooleanExtra("reset_onboarding", false) == true
        if (resetOnboarding) intent?.removeExtra("reset_onboarding")
        // A fudai://add-meal link may have cold-launched us.
        handleShareIntent(intent)
        // Android gives a recreated activity its first intent again.
        if (savedInstanceState == null) handleChatGptIntent(intent)
        // Kept while onboarding or a restart of the app delays it.
        if (savedInstanceState == null) handleChallengeInvite(intent)
        else savedInstanceState.getString("pendingChallengeInvite")?.let {
            container.navigator.pendingChallengeInvite.value = it
            launchState.taskLaunch = true
        }
        handleQuickActionIntent(intent)
        handleSignInReturn(intent)
        handlePlayStoreIntent(intent)
        handleWrappedDebugIntent(intent)
        com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.handleIntent(intent)
        // Preserve an external request while onboarding or activity recreation delays it.
        if (savedInstanceState?.containsKey("pendingVoiceLaunch") == true) {
            pendingVoiceLaunch = savedInstanceState.getLong("pendingVoiceLaunch")
        } else if (savedInstanceState == null) handleVoiceIntent(intent)

        lifecycleScope.launch {
            combine(
                container.prefs.quickAction1,
                container.prefs.quickAction2,
                container.prefs.quickAction3
            ) { first, second, third -> listOf(first, second, third) }
                .collect { QuickActionShortcutManager.update(this@MainActivity, it) }
        }

        // Keep the splash while the first-frame inputs load without blocking
        // the main thread. A missing profile can no longer hold it forever.
        var contentReady = false
        splashScreen.setKeepOnScreenCondition { !contentReady }
        lifecycleScope.launch {
            val prefsStart = SystemClock.elapsedRealtime()
            val startup = withContext(Dispatchers.Default) {
                if (resetOnboarding) container.prefs.setOnboardingCompleted(false)
                container.prefs.startupPreferences()
            }
            // Home opens on the diary's day, so it has to know when that starts (#860).
            DiaryDay.startMinutes = startup.dayStartMinutes
            container.navigator.refreshDiaryDates()
            val prefsEnd = SystemClock.elapsedRealtime()
            showContent(container, startup) {
                contentReady = true
                FirstFrame.drawn.value = true
                if (BuildConfig.DEBUG) {
                    Log.d("FudStartup", "Activity: preferences=${prefsEnd - prefsStart}ms; " +
                        "composition=${SystemClock.elapsedRealtime() - prefsEnd}ms; " +
                        "total=${SystemClock.elapsedRealtime() - activityStart}ms")
                }
            }
        }
    }

    private fun showContent(container: AppContainer, startup: StartupPreferences, onFirstContentReady: () -> Unit) {
        val welcome = getSharedPreferences("welcome", MODE_PRIVATE)
        val savedSeenIntro = welcome.getBoolean("seenMascotCafeWelcome", false)
        val startSeenIntro = PostUpdatePromptRules.mascotCafeSeen(savedSeenIntro, startup.startOnboarding)
        // Saved for a new user too, so no later launch shows it to them either.
        if (startSeenIntro != savedSeenIntro) welcome.edit().putBoolean("seenMascotCafeWelcome", startSeenIntro).apply()
        setContent {
            val platformHaptics = LocalHapticFeedback.current
            val hapticsEnabled by container.hapticsEnabled.collectAsState()
            val enabled = rememberUpdatedState(hapticsEnabled)
            val appHaptics = remember(platformHaptics) {
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        if (enabled.value) platformHaptics.performHapticFeedback(hapticFeedbackType)
                    }
                }
            }
            val appearance by container.prefs.appearanceMode.collectAsState(initial = startup.appearanceMode)
            val themeColorKey by container.prefs.appThemeColor.collectAsState(initial = startup.themeColorKey)
            val themeColor = AppThemeColor.fromKey(themeColorKey)
            val nutrientColors by container.prefs.nutrientColors.collectAsState(initial = startup.nutrientColors)
            val energyUnit by container.prefs.energyUnit.collectAsState(initial = startup.energyUnit)
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (appearance) {
                "light" -> false
                "dark", "darkGray" -> true
                else -> systemDark
            }
            SideEffect {
                // Edge-to-edge defaults follow the device, but the app can
                // select an independent background behind the system bars.
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            FudAITheme(darkTheme = darkTheme, themeColor = themeColor, grayDarkTheme = appearance == "darkGray") {
                var seenIntro by remember { mutableStateOf(startSeenIntro) }
                if (!seenIntro && intent.action == Intent.ACTION_MAIN && pendingVoiceLaunch == null &&
                    pendingQuickAction == null && pendingSharedMeals.isEmpty() && pendingSettingsPage == null
                ) {
                    MascotCafeIntro(container, onWatched = {
                        welcome.edit().putBoolean("seenMascotCafeWelcome", true).apply()
                    }) {
                        welcome.edit().putBoolean("seenMascotCafeWelcome", true).apply()
                        seenIntro = true
                    }
                }
                CompositionLocalProvider(
                    LocalEnergyUnit provides energyUnit,
                    LocalNutrientColors provides nutrientColors,
                    LocalHapticFeedback provides appHaptics
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        FudAINavHost(
                            container = container,
                            startup = startup,
                            // Every launch but a voice, shortcut or shared-meal one: a launch from a notification,
                            // a widget or a command used to block it for as long as the screen lived.
                            allowUpdatePrompts = seenIntro && !launchState.taskLaunch && pendingVoiceLaunch == null && pendingQuickAction == null,
                            launchId = launchState.launchId,
                            onFirstContentReady = onFirstContentReady,
                            quickActionRequest = pendingQuickAction,
                            onQuickActionHandled = { requestID ->
                                if (pendingQuickAction?.id == requestID) pendingQuickAction = null
                            },
                            voiceLaunchRequest = pendingVoiceLaunch,
                            onVoiceLaunchHandled = { requestID ->
                                if (pendingVoiceLaunch == requestID) pendingVoiceLaunch = null
                            },
                            settingsPageRequest = pendingSettingsPage,
                            onSettingsPageHandled = { pendingSettingsPage = null }
                        )

                        ComputerLinkPrompt(container)

                        if (pendingSharedMeals.isNotEmpty()) {
                            ImportSharedMealSheet(
                                meals = pendingSharedMeals,
                                onAdd = { meals ->
                                    lifecycleScope.launch {
                                        for (meal in meals) {
                                            val logged = meal.copy(timestamp = DiaryDay.moment(meal.timestamp))
                                            if (!container.foodRepository.addEntry(logged)) {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    getString(R.string.food_blocked_by_active_fast),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                break
                                            }
                                        }
                                    }
                                    pendingSharedMeals = emptyList()
                                },
                                onDismiss = { pendingSharedMeals = emptyList() }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One launch of the app, for the pop-ups that come "once per launch" (Wrapped first). It lives in
 * a ViewModel, so rotating or a theme change keeps it; a return from the background
 * ([newLaunch]) or a restart after Android ended the app starts a new one.
 */
class AppLaunchState : androidx.lifecycle.ViewModel() {
    var launchId by androidx.compose.runtime.mutableLongStateOf(System.nanoTime())
        private set
    /** Launched by a shortcut, the voice entry or a shared meal: no launch pop-ups over it. */
    var taskLaunch by mutableStateOf(false)

    fun newLaunch() {
        launchId = System.nanoTime()
    }
}
