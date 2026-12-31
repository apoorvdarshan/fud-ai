package com.apoorvdarshan.calorietracker

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.glance.appwidget.updateAll
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.data.AutomaticFoodEmoji
import com.apoorvdarshan.calorietracker.data.BodyFatRepository
import com.apoorvdarshan.calorietracker.data.BodyMeasurementRepository
import com.apoorvdarshan.calorietracker.data.ChatRepository
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.data.FoodRepository
import com.apoorvdarshan.calorietracker.data.FastingRepository
import com.apoorvdarshan.calorietracker.data.ExerciseSessionSource
import com.apoorvdarshan.calorietracker.data.ImportedHealthWorkoutRepository
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.data.ProfileRepository
import com.apoorvdarshan.calorietracker.data.RepeatingFoodRepository
import com.apoorvdarshan.calorietracker.data.WeightRepository
import com.apoorvdarshan.calorietracker.data.WaterRepository
import com.apoorvdarshan.calorietracker.data.WorkoutHealthSync
import com.apoorvdarshan.calorietracker.data.WorkoutRepository
import com.apoorvdarshan.calorietracker.backup.CloudBackupCoordinator
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeRepository
import com.apoorvdarshan.calorietracker.data.diaryDayEnds
import com.apoorvdarshan.calorietracker.data.endOfDiaryDay
import com.apoorvdarshan.calorietracker.services.chatgptlink.AndroidChatGptLinkSchedule
import com.apoorvdarshan.calorietracker.services.chatgptlink.ChatGptLink
import com.apoorvdarshan.calorietracker.services.chatgptlink.ChatGptLinkAppPorts
import com.apoorvdarshan.calorietracker.services.chatgptlink.ChatGptLinkSnapshot
import com.apoorvdarshan.calorietracker.services.computerlink.AndroidComputerLinkPorts
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLink
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkActions
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkCatalog
import com.apoorvdarshan.calorietracker.services.study.WeightStudyLogs
import com.apoorvdarshan.calorietracker.services.study.WeightStudyStore
import com.apoorvdarshan.calorietracker.services.computerlink.NoVoiceUi
import com.apoorvdarshan.calorietracker.services.voice.AndroidVoiceAppPorts
import com.apoorvdarshan.calorietracker.services.voice.VoiceToolCatalog
import com.apoorvdarshan.calorietracker.services.challenge.sendWeeklyChallengeScoreIfChanged
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.services.NotificationService
import com.apoorvdarshan.calorietracker.services.WaterReminderAlarms
import com.apoorvdarshan.calorietracker.services.StorageMaintenance
import com.apoorvdarshan.calorietracker.services.WorkoutFrameStore
import com.apoorvdarshan.calorietracker.services.WidgetSnapshotWriter
import com.apoorvdarshan.calorietracker.services.WorkoutRestAlarms
import com.apoorvdarshan.calorietracker.services.WorkoutRestTimerController
import com.apoorvdarshan.calorietracker.services.SharedPreferencesWorkoutRestTimerStore
import com.apoorvdarshan.calorietracker.services.AdaptiveGoalResult
import com.apoorvdarshan.calorietracker.services.DailyHealthEnergyEvidence
import com.apoorvdarshan.calorietracker.services.GoalEvidence
import com.apoorvdarshan.calorietracker.services.GoalEvidenceBuilder
import com.apoorvdarshan.calorietracker.models.AiProviderCatalog
import com.apoorvdarshan.calorietracker.models.FoodEmojiList
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.CurrentMealSchedule
import com.apoorvdarshan.calorietracker.models.WorkoutRestTimer
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.services.ai.AiModelListUpdate
import com.apoorvdarshan.calorietracker.services.ai.AiPrompts
import com.apoorvdarshan.calorietracker.services.ai.CoachAppData
import com.apoorvdarshan.calorietracker.services.ai.ChatService
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressReporter
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysisService
import com.apoorvdarshan.calorietracker.services.ai.ReferenceFoodCatalogLoader
import com.apoorvdarshan.calorietracker.services.ai.ReferenceFoodSettings
import com.apoorvdarshan.calorietracker.services.health.HealthCapabilities
import com.apoorvdarshan.calorietracker.services.health.HealthConnectManager
import com.apoorvdarshan.calorietracker.services.health.HealthExerciseSession
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.BillingManager
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiAccess
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiClient
import com.apoorvdarshan.calorietracker.services.hosted.HostedQuotaStore
import com.apoorvdarshan.calorietracker.services.hosted.HostedUiRouter
import com.apoorvdarshan.calorietracker.services.hosted.OwnKeyReturn
import com.apoorvdarshan.calorietracker.services.hosted.SharedPreferencesQuotaPersistence
import com.apoorvdarshan.calorietracker.services.ondevice.LocalGemmaRuntime
import com.apoorvdarshan.calorietracker.services.ondevice.LocalSpeechRuntime
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelManager
import com.apoorvdarshan.calorietracker.services.ondevice.LocalWhisperRuntime
import com.apoorvdarshan.calorietracker.services.ondevice.RetiredOfflineVoiceFiles
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.services.scale.AndroidScaleRadio
import com.apoorvdarshan.calorietracker.services.scale.KitchenScaleDecoder
import com.apoorvdarshan.calorietracker.services.scale.BluetoothScaleManager
import com.apoorvdarshan.calorietracker.services.scale.ScaleBody
import com.apoorvdarshan.calorietracker.services.scale.ScaleBodyFat
import com.apoorvdarshan.calorietracker.services.scale.ScaleJournal
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.services.scale.ScaleSettings
import com.apoorvdarshan.calorietracker.services.coros.Coros
import com.apoorvdarshan.calorietracker.services.coros.CorosClient
import com.apoorvdarshan.calorietracker.services.signin.AiSignIn
import com.apoorvdarshan.calorietracker.services.signin.AiSignInClient
import com.apoorvdarshan.calorietracker.services.speech.SpeechService
import com.apoorvdarshan.calorietracker.services.voice.VoiceAssistantController
import com.apoorvdarshan.calorietracker.services.voice.createVoicePreviewController
import com.apoorvdarshan.calorietracker.services.voice.shownAppLanguage
import com.apoorvdarshan.calorietracker.ui.navigation.AppNavigator
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCatalog
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactFeed
import com.apoorvdarshan.calorietracker.widget.VoiceAssistantAppWidget
import com.apoorvdarshan.calorietracker.widget.WidgetRefreshScheduler
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Application-scoped singleton wiring. Manual DI (no Hilt) — repositories and
 * services are instantiated once and handed to ViewModels via [container].
 */
open class FudAIApp : Application() {

    // Instrumentation supplies a test-only Application subclass. Production
    // always starts the normal services; there is no Intent or saved reset flag.
    open val backgroundServicesEnabled: Boolean = true

    lateinit var container: AppContainer
        private set

    internal open suspend fun analyzeFoodText(description: String, progress: AnalysisProgressReporter): FoodAnalysis =
        container.foodAnalysis.analyzeText(description, progress)

    // Startup work (migrations, image pruning, reminder re-arming) must never
    // take the process down: an uncaught exception here would otherwise crash
    // on every launch until the user clears app data — and their diary with it.
    private val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.e("FudAIApp", "Background startup task failed", throwable)
        }
    )

    override fun onCreate() {
        val processStart = SystemClock.elapsedRealtime()
        super.onCreate()
        // Before anything reads the models. UI tests keep the bundled list.
        if (backgroundServicesEnabled) AiProviderCatalog.savedList = AiModelListUpdate.file(this)
        // Re-apply the AndroidX per-app locale list on API 32 and below, where
        // AppCompat stores it. Empty list = follow the system language.
        AppCompatDelegate.setApplicationLocales(AppCompatDelegate.getApplicationLocales())
        if (!backgroundServicesEnabled) {
            container = AppContainer(this)
            appScope.launch(Dispatchers.IO) { prepareWaitingFacts() }
            ExerciseRepository.warm(this)
            return
        }
        // RevenueCat must be configured before the container reads its app user id.
        runCatching { BillingManager.configure(this) }
            .onFailure { Log.e("FudAIApp", "RevenueCat configure failed", it) }
        container = AppContainer(this)
        container.billing.start()
        appScope.launch {
            kotlinx.coroutines.flow.combine(container.billing.entitlement, container.prefs.notificationsEnabled) { info, enabled ->
                info to enabled
            }.collect { (info, enabled) ->
                // A failed initial refresh must not erase a previously scheduled reminder.
                if (info.loaded || !enabled) {
                    container.notifications.updateTrialReminder(info.trialEndsAt?.takeIf { enabled && info.trialWillRenew })
                }
            }
        }
        // A pending plan purchase (e.g. a slow UPI payment) turns Hosted on once Play confirms it.
        container.billing.entitlement
            .onEach { entitlement ->
                if (entitlement.isEntitled && container.prefs.pendingHostedSwitch.first()) {
                    container.prefs.setAiAccessMode(AiAccessMode.HOSTED)
                    container.prefs.setPendingHostedSwitch(false)
                }
            }
            .launchIn(appScope)
        container.notifications.createChannels()
        // A direct upgrade to 9.0 must not leave an old Live Voice announcement visible.
        container.notifications.cancelWhatsNew()
        // The voice widget shows the picked mascot in its colour. Redraw it when either changes,
        // from Settings or a restored backup; name and personality edits do not change it.
        container.prefs.voiceMascotPreferences
            .map { it.profile.mascot to it.profile.options.color }
            .distinctUntilChanged()
            .drop(1)
            .onEach { runCatching { VoiceAssistantAppWidget().updateAll(this@FudAIApp) } }
            .launchIn(appScope)
        appScope.launch {
            container.prefs.reconcileLocalModelSelections()
            container.prefs.migrateAIModelSelections()
            container.prefs.migrateMatchingSpeechProviderIfNeeded()
            container.prefs.moveAiBackupsToLists()
        }
        container.prefs.mealSchedule
            .onEach { CurrentMealSchedule.value = it }
            .launchIn(appScope)
        // Food planned for the day that just began goes to Health Connect while the app stays open (#840).
        container.diaryDayEnd
            .onEach { container.navigator.refreshDiaryDates() }
            .drop(1)
            .onEach { runCatching { container.foodRepository.retryPendingHealthWrites() } }
            .launchIn(appScope)
        val launchedAt = System.currentTimeMillis()
        appScope.launch { runAfterFirstScreen(launchedAt) }
        // "Your Wrapped is ready" during its season (shared/wrapped/README.md).
        // It reads the whole diary, so it waits for the first screen to be drawn (or 30 s when
        // no screen opens) instead of decoding it alongside Home during startup.
        appScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(30_000) { FirstFrame.drawn.first { it } }
            com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications.refresh(this@FudAIApp, container)
        }
        if (BuildConfig.DEBUG) {
            Log.d("FudStartup", "Application: onCreate=${SystemClock.elapsedRealtime() - processStart}ms")
        }
    }

    /**
     * Startup work the first screen doesn't need. It waits until that screen is up and its rings
     * have filled, then runs one step at a time: all at once, it kept every core of a slow phone
     * busy while Home was trying to appear. With no screen (a widget, a reboot) it starts after
     * [NO_SCREEN_WAIT_MS]. A step that fails is logged by [appScope] and doesn't stop the next.
     */
    private suspend fun runAfterFirstScreen(launchedAt: Long) {
        withTimeoutOrNull(NO_SCREEN_WAIT_MS) {
            FirstFrame.drawn.first { it }
            delay(FIRST_SCREEN_SETTLE_MS)
        }
        // Re-arm the daily weight-log alarm on every cold start. AlarmManager
        // drops scheduled alarms on device reboot and (sometimes) on app
        // updates — without this, a user who enabled Notifications once would
        // silently stop receiving the reminder after the next reboot.
        appScope.launch { container.rescheduleReminders() }.join()
        // Open the encrypted key storage and set up the network client now, so the first food
        // scan does not pay for it while the analyzing overlay is up.
        appScope.launch {
            val provider = container.prefs.selectedAIProvider.first()
            container.keyStore.apiKey(provider)
            container.aiSignIn.dropOldAttempt()
            container.coros.dropOldAttempt()
            FoodAnalysisService.defaultClient
        }.join()
        appScope.launch(Dispatchers.IO) { prepareWaitingFacts() }.join()
        appScope.launch { AiModelListUpdate.checkIfDue(this@FudAIApp) }
        // Before the first Workouts tab open, which loads it itself if it comes sooner.
        ExerciseRepository.warm(this)
        appScope.launch { WidgetRefreshScheduler.onAppStarted(this@FudAIApp) }.join()
        container.widgetSnapshotWriter.observe().launchIn(appScope)
        appScope.launch { container.chatGptLink.start() }.join()
        // Older Android builds removed food rows without removing their JPEGs.
        // Prune only unreferenced files; logged foods, saved meals, and pending
        // analysis drafts remain untouched.
        appScope.launch { container.imageStore.cleanupLegacyThumbnailDirectory() }.join()
        // A Drive restore the system killed leaves its staged photos behind.
        appScope.launch { container.imageStore.discardAbandonedStaging() }.join()
        appScope.launch(Dispatchers.IO) {
            RetiredOfflineVoiceFiles.cleanUp(noBackupFilesDir, cacheDir)
            container.prefs.removeRetiredOfflineVoicePreferences()
        }.join()
        appScope.launch { container.foodRepository.pruneOrphanedImages(storedBefore = launchedAt) }.join()
        appScope.launch { container.weeklyChallengeRepository.retryPendingRemoteDeletion() }
    }

    /** Gives memory back while the app is in the background, so a phone short of it closes it later. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND && ::container.isInitialized) container.imageStore.clearMemory()
    }

    private fun prepareWaitingFacts() {
        val locale = AppCompatDelegate.getApplicationLocales()[0] ?: resources.configuration.locales[0]
        WaitingFactFeed.prepare(this, WaitingFactCatalog.language(locale))
    }

    private companion object {
        const val NO_SCREEN_WAIT_MS = 5_000L
        const val FIRST_SCREEN_SETTLE_MS = 1_500L
    }
}

/** Stable labels for the read types a Health Connect changes token was seeded for,
 *  persisted alongside the token so we can detect a newly-granted read capability. */
private const val HEALTH_READ_TYPE_WEIGHT = "weight"
private const val HEALTH_READ_TYPE_BODY_FAT = "bodyfat"
private const val HEALTH_READ_TYPE_HISTORY = "history"

/** Weight/body-fat backfill window — the Progress "All" range (TimeRange.ALL_TIME). */
internal const val HEALTH_BODY_BACKFILL_DAYS = 3650L

/** Labels for what the weight/body-fat changes token can see. History access is tracked
 *  too: granting it later unlocks records older than the 30-day pre-grant window, which
 *  the token (it only reports new changes) would never deliver. */
internal fun healthReadTokenTypes(caps: HealthCapabilities): Set<String> = buildSet {
    if (caps.weightRead) add(HEALTH_READ_TYPE_WEIGHT)
    if (caps.bodyFatRead) add(HEALTH_READ_TYPE_BODY_FAT)
    if (caps.historyRead && isNotEmpty()) add(HEALTH_READ_TYPE_HISTORY)
}

/** Stored with the read types by builds that remember deleted weight/body-fat ids, so every
 *  deletion since that token's backfill is on record and a full re-import is safe. */
private const val HEALTH_READ_DELETIONS_TRACKED = "deletionsTracked"

/** Token labels to store when seeding a changes token for [desiredTypes]. */
internal fun healthReadSeededTypes(desiredTypes: Set<String>): Set<String> =
    desiredTypes + HEALTH_READ_DELETIONS_TRACKED

/** How one weight/body-fat read sync uses Health Connect. */
internal enum class HealthReadSync {
    /** Consume the changes token. */
    CHANGES,
    /** No token, or a metric became readable after it was seeded: import the whole
     *  backfill window and seed a new token. */
    FULL_BACKFILL,
    /** Only history access is new, and the token was seeded by a build that did not
     *  remember deletions. Its backfill already imported everything readable then, and
     *  importing that window again would bring back readings deleted before deletions
     *  were remembered, so only records older than that window are imported (see
     *  [healthHistoryImportCutoff]). */
    OLDER_HISTORY_ONLY
}

internal fun healthReadSync(hasToken: Boolean, seededTypes: Set<String>, desiredTypes: Set<String>): HealthReadSync {
    if (!hasToken) return HealthReadSync.FULL_BACKFILL
    val missing = desiredTypes - seededTypes
    return when {
        missing.isEmpty() -> HealthReadSync.CHANGES
        missing == setOf(HEALTH_READ_TYPE_HISTORY) && HEALTH_READ_DELETIONS_TRACKED !in seededTypes ->
            HealthReadSync.OLDER_HISTORY_ONLY
        else -> HealthReadSync.FULL_BACKFILL
    }
}

/** Without history access Health Connect returns other apps' records from 30 days before
 *  the first grant on, and nothing can be granted before the app is installed, so records
 *  older than this were never readable before history access. */
internal fun healthRecordsHiddenWithoutHistoryBefore(firstInstall: Instant): Instant =
    firstInstall.minus(Duration.ofDays(30))

/**
 * Where [HealthReadSync.OLDER_HISTORY_ONLY] stops importing: records older than this.
 *
 * The earlier backfill imported every other-app reading it could read, so the oldest one
 * the history still holds ([heldExternalReadingTimes], weight and body fat together)
 * marks where its window began, however long after install the first grant came. Newer
 * readings the history lacks were readable then, so the user deleted them and they stay
 * out. With none held, the window began no earlier than 30 days before install
 * ([healthRecordsHiddenWithoutHistoryBefore]). Null when neither is known.
 */
internal fun healthHistoryImportCutoff(heldExternalReadingTimes: List<Instant>, firstInstall: Instant?): Instant? =
    heldExternalReadingTimes.minOrNull() ?: firstInstall?.let(::healthRecordsHiddenWithoutHistoryBefore)

/** Token labels after [HealthReadSync.OLDER_HISTORY_ONLY] imported the older records. */
internal fun healthReadTypesWithHistory(seededTypes: Set<String>): Set<String> =
    seededTypes + HEALTH_READ_TYPE_HISTORY

data class GoalCalculationEvidenceContext(
    val evidence: GoalEvidence,
    val measuredTdee: Int?
)

class AppContainer(app: FudAIApp) {
    internal val analyzeFoodText = app::analyzeFoodText
    val backgroundServicesEnabled = app.backgroundServicesEnabled
    val appContext = app.applicationContext

    init {
        // Before anything that can write a prompt; the file itself is read on first use.
        AiPrompts.install { assetText(AiPrompts.ASSET_NAME) }
        CoachAppData.install { assetText(CoachAppData.ASSET_NAME) }
    }

    val localModels = LocalModelManager(app, FoodAnalysisService.defaultClient)
    val prefs = PreferencesStore(
        app,
        isLocalModelExecutable = localModels::isExecutable
    )
    private val interactionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val hapticsEnabled = prefs.hapticsEnabled.stateIn(interactionScope, SharingStarted.Eagerly, true)

    /** "I work out outside Fud AI" in Settings: Workouts shows only the exercise list. */
    val trainsOutsideApp = prefs.userProfile.map { it?.trainsOutsideApp == true }
        .stateIn(interactionScope, SharingStarted.Eagerly, false)

    // Keystore initialization can perform disk I/O and wait for the system
    // service. Home doesn't need it; existing background warmup still primes it.
    val keyStore: KeyStore by lazy { KeyStore(app).also { it.onSessionEnded = { old -> aiSignIn.revoke(old) } } }

    /** Sign In with OpenRouter and Hugging Face, instead of pasting a key. */
    val aiSignIn: AiSignIn by lazy {
        AiSignIn({ keyStore }, AiSignInClient(), CoroutineScope(SupervisorJob() + Dispatchers.IO))
    }

    /** Settings → COROS: workouts from a COROS watch account. */
    val coros: Coros by lazy {
        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
                Log.e("AppContainer", "COROS task failed: ${throwable.javaClass.simpleName}")
            }
        )
        Coros({ keyStore }, prefs, CorosClient(), scope)
    }
    val imageStore = FoodImageStore(app)
    val notifications = NotificationService(app)
    val health = HealthConnectManager(app, restingCaloriesPerDay = { prefs.userProfile.first()?.bmr })

    private val workoutHealthSync = object : WorkoutHealthSync {
        override suspend fun upsertBurn(session: WorkoutSession): Boolean {
            if (!prefs.healthConnectEnabled.first() || !health.hasActiveEnergyWrite()) return false
            val calories = session.caloriesBurned ?: return false
            val version = session.healthSyncVersion ?: return false
            return health.upsertWorkoutBurn(
                sessionId = session.id,
                diaryDateKey = session.diaryDateKey,
                caloriesBurned = calories,
                healthSyncVersion = version
            )
        }

        override suspend fun deleteBurn(sessionId: UUID, diaryDateKey: String): Boolean {
            // Keep deletion best-effort even after the user disables syncing so
            // an old Fud AI record cannot be restored on the next connection.
            if (!health.isAvailable() || !health.hasActiveEnergyWrite()) return false
            return health.deleteWorkoutBurn(sessionId, diaryDateKey)
        }

        override suspend fun readOwnedBurns(): List<WorkoutSession>? {
            if (!prefs.healthConnectEnabled.first() || !health.hasActiveEnergyRead()) return null
            val now = Instant.now()
            return health.readOwnedWorkoutBurns(now.minus(Duration.ofDays(7_300)), now.plus(Duration.ofDays(2)))
                ?.map { burn ->
                    WorkoutSession(
                        id = burn.sessionId,
                        diaryDateKey = burn.diaryDateKey,
                        startedAt = burn.startTime,
                        completedAt = burn.endTime,
                        durationSeconds = 0,
                        exercises = emptyList(),
                        caloriesBurned = burn.caloriesBurned,
                        healthSyncVersion = burn.healthSyncVersion
                    )
                }
        }
    }

    val profileRepository = ProfileRepository(prefs)
    /** When the diary next moves to a new day; moves then, and when the clock, time zone or Day Starts At is set. */
    val diaryDayEnd: StateFlow<Instant> = diaryDayEnds(app, prefs.dayStartMinutes).stateIn(
        CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.WhileSubscribed(), endOfDiaryDay()
    )
    val foodRepository = FoodRepository(prefs, health, imageStore, dayChanges = diaryDayEnd)
    /** Foods that log themselves on a schedule (#805). */
    val repeatingFoods = RepeatingFoodRepository.create(app, prefs, foodRepository)
    val weightRepository = WeightRepository(prefs, profileRepository, health)
    val bodyFatRepository = BodyFatRepository(prefs, profileRepository, health)

    /** Bluetooth Low Energy for [bluetoothScale]. Left alone under instrumentation. */
    val scaleRadio = AndroidScaleRadio(app, usesRadio = app.backgroundServicesEnabled)

    /** Bluetooth Low Energy for the kitchen scale sheet, which has a connection of its own. */
    val kitchenScaleRadio by lazy {
        AndroidScaleRadio(app, app.backgroundServicesEnabled, KitchenScaleDecoder.notifyCharacteristics)
    }

    /** Hears the chosen Bluetooth scale while the app is open, and logs the weigh-in. */
    val bluetoothScale = BluetoothScaleManager(
        scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, throwable ->
                Log.e("AppContainer", "Bluetooth scale task failed", throwable)
            }
        ),
        settings = object : ScaleSettings {
            override val enabled = prefs.bluetoothScaleEnabled
            override val pairedScale = prefs.bluetoothScalePaired
            override suspend fun setEnabled(enabled: Boolean) = prefs.setBluetoothScaleEnabled(enabled)
            override suspend fun setPairedScale(encoded: String?) = prefs.setBluetoothScalePaired(encoded)
        },
        journal = object : ScaleJournal {
            override suspend fun weights(): List<WeightEntry> = prefs.weightEntries.first()
            override suspend fun profileWeightKg(): Double? = profileRepository.current()?.weightKg

            override suspend fun add(entry: WeightEntry) {
                // The same announcement a weigh-in typed in on Progress gets.
                val goalReached = weightRepository.addEntry(entry) != null
                if (goalReached && prefs.notificationsEnabled.first() && prefs.goalReachedNotificationsEnabled.first()) {
                    notifications.showGoalReached()
                }
            }

            override suspend fun delete(id: UUID) = weightRepository.deleteEntry(id)

            override suspend fun setProfileWeightKg(weightKg: Double) {
                profileRepository.current()?.let { profileRepository.save(it.copy(weightKg = weightKg)) }
            }

            override suspend fun body(): ScaleBody? = profileRepository.current()?.let { profile ->
                ScaleBody(
                    heightCm = profile.heightCm,
                    male = when (profile.gender) {
                        Gender.MALE -> true
                        Gender.FEMALE -> false
                        Gender.OTHER -> null
                    },
                    trained = ScaleBodyFat.isTrained(profile.activityLevel),
                )
            }

            override suspend fun bodyFats(): List<BodyFatEntry> = prefs.bodyFatEntries.first()
            override suspend fun addBodyFat(entry: BodyFatEntry) = bodyFatRepository.addEntry(entry)
            override suspend fun deleteBodyFat(id: UUID) = bodyFatRepository.deleteEntry(id)
            override suspend fun profileBodyFat(): Double? = profileRepository.current()?.bodyFatPercentage

            override suspend fun setProfileBodyFat(fraction: Double?) {
                profileRepository.current()?.let { profileRepository.save(it.copy(bodyFatPercentage = fraction)) }
            }
        },
        radio = scaleRadio,
    )
    val bodyMeasurementRepository = BodyMeasurementRepository(prefs)
    val chatRepository = ChatRepository(prefs)
    val waterRepository = WaterRepository(prefs, health)
    val fastingRepository = FastingRepository(prefs)
    val workoutRepository = WorkoutRepository(prefs, workoutHealthSync)
    /** Read-only workouts other apps (Garmin Connect, Strava, …) shared with Health Connect, and those from COROS. */
    val importedHealthWorkoutRepository = ImportedHealthWorkoutRepository(
        store = prefs,
        source = object : ExerciseSessionSource {
            // Unavailable reads as a failed probe, never as revoked access (which clears imports).
            override suspend fun exerciseReadGranted(): Boolean? =
                if (health.isAvailable()) health.exerciseReadGrant() else null
            override suspend fun activeCaloriesReadable(): Boolean = health.hasActiveEnergyRead()
            override suspend fun readSessions(from: Instant, to: Instant): List<HealthExerciseSession>? =
                health.readExternalExerciseSessions(from, to)
            override suspend fun activeCalories(session: HealthExerciseSession, from: Instant) =
                health.readSessionActiveCalories(session, from)
            override suspend fun distanceReadable(): Boolean? = health.distanceReadGrant()
            override suspend fun distance(session: HealthExerciseSession) = health.readSessionDistance(session)
            override fun appLabel(packageName: String): String? = health.appLabel(packageName)
        },
        corosWorkouts = prefs.corosWorkouts
    )
    /** The rest countdown after a logged set; main-thread scoped so the UI and its end agree. */
    val workoutRestTimer = WorkoutRestTimerController(
        scope = interactionScope,
        alarms = object : WorkoutRestAlarms {
            override fun schedule(timer: WorkoutRestTimer) =
                notifications.scheduleWorkoutRest(timer.endsAt.toEpochMilli(), timer.exerciseName)

            override fun cancel() = notifications.cancelWorkoutRest()
        },
        store = SharedPreferencesWorkoutRestTimerStore(app),
        canPlayForegroundHaptic = { hapticsEnabled.value }
    )
    val weeklyChallengeRepository by lazy { WeeklyChallengeRepository(app, keyStore) }
    private val challengeScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.w("AppContainer", "Weekly Challenge totals not sent", throwable)
        }
    )

    /** Outlives the activity, which may be gone before the totals are out. */
    fun sendChallengeScoreInBackground() {
        challengeScope.launch { sendWeeklyChallengeScoreIfChanged() }
    }
    val cloudBackup by lazy {
        CloudBackupCoordinator(
            app, prefs, imageStore, keyStore,
            pruneUnusedPhotos = { foodRepository.pruneOrphanedImages() },
        )
    }
    val storageMaintenance by lazy {
        StorageMaintenance(
            photos = imageStore,
            workoutFrameCacheBytes = { WorkoutFrameStore.get(appContext).cacheBytes() },
            clearWorkoutFrameCache = { WorkoutFrameStore.get(appContext).clearCache() },
            modelBytes = localModels::storedBytes
        )
    }

    val localGemma = LocalGemmaRuntime(app, localModels)
    val localWhisper = LocalWhisperRuntime(app, localModels)
    val localSpeech = LocalSpeechRuntime(localModels)

    // Hosted AI (Plus/Pro): RevenueCat entitlements + the fud-ai.app Worker ledger.
    private val hostedScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.e("AppContainer", "Hosted AI background task failed", throwable)
        }
    )
    val hostedQuota: HostedQuotaStore = HostedQuotaStore(
        persistence = SharedPreferencesQuotaPersistence(app),
        scope = hostedScope,
        onReported = { snapshot -> hostedScope.launch { ownKeyReturn.note(snapshot) } }
    ) { refresh ->
        hostedAiClient.fetchQuota(refresh)
    }
    val billing = BillingManager(hostedScope, hostedQuota)
    val hostedAiClient = HostedAiClient(userId = billing::appUserId, quota = hostedQuota)
    val hostedAccess = HostedAiAccess(
        client = hostedAiClient,
        entitlement = { billing.entitlement.value },
        freeActionsRemaining = { hostedQuota.freeActionsRemaining }
    )
    val hostedUi = HostedUiRouter()

    /** When the free scans end, someone whose own provider is set up goes back to it quietly. */
    private val ownKeyReturn = OwnKeyReturn(
        needsPlan = { hostedAccess.needsPlan(isHosted = prefs.aiAccessMode.first() == AiAccessMode.HOSTED) },
        ownProviderUsable = ::ownProviderUsable,
        useOwnKey = { prefs.setAiAccessMode(AiAccessMode.BYOK) }
    )

    /** Whether the AI provider selected for the user's own key can run as it is set up. */
    suspend fun ownProviderUsable(): Boolean {
        val models = prefs.aiModelSettings.first()
        val own = models.primary(AiModelGroup.PHOTOS)
        return own.provider.isUsableWith(
            apiKey = keyStore.apiKey(own.provider),
            baseUrl = models.server(own.provider),
            model = own.model,
            localModelReady = localModels::isExecutable
        )
    }

    private fun assetText(name: String): String =
        appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    /** The bundled USDA reference foods (#762): read on first use, only while the setting is on. */
    private val referenceFoods = ReferenceFoodCatalogLoader { assetText(ReferenceFoodSettings.ASSET_NAME) }
    val foodAnalysis by lazy {
        FoodAnalysisService(
            prefs, keyStore, localGemma = localGemma, hosted = hostedAccess,
            referenceFoods = referenceFoods, appLanguage = ::shownAppLanguage, signIn = aiSignIn
        )
    }

    /** The bundled food words: the emojis of Edit Food, and the automatic ones no AI finds. */
    val foodEmojis by lazy { FoodEmojiList.parse(assetText(FoodEmojiList.ASSET_NAME)) }

    init {
        val automaticFoodEmoji = AutomaticFoodEmoji(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            isEnabled = { prefs.automaticFoodEmojis.first() },
            diary = { prefs.foodEntries.first() },
            save = foodRepository::setAutomaticEmoji,
            askAi = { foodAnalysis.foodEmoji(it) },
            words = { foodEmojis },
            language = ::shownAppLanguage
        )
        foodRepository.onFoodLogged = { automaticFoodEmoji.entryLogged(it) }
    }

    val chatService by lazy { ChatService(prefs, keyStore, localGemma = localGemma, hosted = hostedAccess, signIn = aiSignIn) }
    val speechService by lazy {
        SpeechService(prefs, keyStore, localWhisper = localWhisper, hosted = hostedAccess, localSpeech = localSpeech)
    }

    val widgetSnapshotWriter = WidgetSnapshotWriter(app, prefs, foodRepository, profileRepository)

    /** Shared navigation state: what each screen shows, and requests from the voice assistant. */
    val navigator = AppNavigator()

    /** The live voice assistant (the orb). Created on first use. */
    val voiceAssistant: VoiceAssistantController by lazy { VoiceAssistantController(this) }
    /** Settings → Connect to Computer: approved computers use the app while it is on screen. */
    val computerLink: ComputerLink by lazy {
        ComputerLink(appContext, interactionScope, keyStore = { keyStore }, makeActions = {
            ComputerLinkActions(
                app = AndroidVoiceAppPorts(this, NoVoiceUi),
                extra = AndroidComputerLinkPorts(this),
                catalog = ComputerLinkCatalog.bundled(appContext),
                assistantCatalog = VoiceToolCatalog.bundled(appContext)
            )
        })
    }

    /** Settings → Connect to ChatGPT. Nothing is sent or scheduled while it is off. */
    val chatGptLink: ChatGptLink by lazy {
        val ports = ChatGptLinkAppPorts(AndroidVoiceAppPorts(this, NoVoiceUi)) { foodRepository.addEntry(it, duringFast = true) }
        ChatGptLink(
            scope = CoroutineScope(
                SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
                    Log.e("AppContainer", "Connect to ChatGPT failed", throwable)
                }
            ),
            load = { keyStore.load(CHATGPT_LINK_KEY) },
            save = { if (it == null) keyStore.delete(CHATGPT_LINK_KEY) else keyStore.save(CHATGPT_LINK_KEY, it) },
            diary = {
                ChatGptLinkSnapshot(
                    foods = foodRepository.loggedEntries.first(),
                    water = if (prefs.waterTrackingEnabled.first()) prefs.waterEntries.first() else null,
                    profile = prefs.userProfile.first(),
                    nutrientGoals = prefs.optionalNutrientGoals.first(),
                    waterGoalMl = prefs.waterDailyGoalMl.first(),
                    dayStartMinutes = prefs.dayStartMinutes.first(),
                    appVersion = BuildConfig.VERSION_NAME
                )
            },
            // The settings are read again for every change to any of them, the diary is not.
            diaryChanges = combine(
                foodRepository.loggedEntries, prefs.waterEntries, prefs.userProfile, prefs.dayStartMinutes,
                combine(prefs.optionalNutrientGoals, prefs.waterTrackingEnabled, prefs.waterDailyGoalMl, ::Triple).distinctUntilChanged()
            ) { _, _, _, _, _ -> },
            foods = ports::foodEntries,
            makeActions = {
                ComputerLinkActions(
                    app = ports,
                    extra = AndroidComputerLinkPorts(this),
                    catalog = ComputerLinkCatalog.bundled(appContext),
                    assistantCatalog = VoiceToolCatalog.bundled(appContext)
                )
            },
            schedule = AndroidChatGptLinkSchedule(appContext),
            firstFrame = { FirstFrame.drawn.first { it } }
        )
    }

    /** The opt-in weight study. Nothing is sent for anyone who didn't join. */
    val weightStudy: WeightStudyStore by lazy {
        WeightStudyStore(
            logs = {
                WeightStudyLogs(
                    foodRepository.loggedEntries.first(), weightRepository.entries.first(),
                    waterRepository.entries.first(), workoutRepository.state.first().completedSessions
                )
            },
            load = { keyStore.load(WEIGHT_STUDY_KEY) },
            save = { if (it == null) keyStore.delete(WEIGHT_STUDY_KEY) else keyStore.save(WEIGHT_STUDY_KEY, it) }
        )
    }

    /** Settings sample playback; never starts a conversation or microphone. */
    val voicePreview by lazy { createVoicePreviewController(this) }
    /**
     * App-scoped flag set by [HomeViewModel] while a food analysis request is
     * in flight. The bottom nav reads this so the bar can hide during the
     * AnalyzingOverlay (matches iOS, where the analyzing sheet covers the
     * tab bar).
     */
    val analyzingFood: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** Switches water tracking; turning it off also ends its reminder. */
    suspend fun setWaterTracking(on: Boolean) {
        prefs.setWaterTrackingEnabled(on)
        if (!on) {
            prefs.setWaterReminderEnabled(false)
            notifications.cancelWaterReminder()
        }
    }

    suspend fun setFastingTracking(on: Boolean) {
        prefs.setFastingTrackingEnabled(on)
        if (on) {
            notifications.ensureFastingChannel()
        } else {
            // End rather than cancel so disabling the feature never deletes
            // an in-progress fast. The completed session remains in history.
            fastingRepository.endActive()
            notifications.removeFastingChannel()
        }
    }

    /** Water reminder slots end while Android won't show notifications (#815). Once it will
     *  again, this arms the reminders as a cold start would. */
    suspend fun restoreRemindersAfterPermission() {
        if (notifications.canPostNotifications() && WaterReminderAlarms.takeSlotsEndedWithoutPermission()) {
            rescheduleReminders()
        }
    }

    /** Schedules each enabled reminder and cancels the rest, from the saved settings. Runs on
     *  every cold start, and again after a Drive restore brings back another phone's settings. */
    suspend fun rescheduleReminders() {
        if (prefs.fastingTrackingEnabled.first()) {
            notifications.ensureFastingChannel()
        }
        if (!prefs.notificationsEnabled.first() || !notifications.canPostNotifications()) return
        if (prefs.streakReminderEnabled.first()) {
            notifications.scheduleStreakReminder(
                prefs.streakReminderHour.first(),
                prefs.streakReminderMinute.first()
            )
        } else {
            notifications.cancelStreakReminder()
        }
        if (prefs.dailySummaryEnabled.first()) {
            notifications.scheduleDailySummary(
                prefs.dailySummaryHour.first(),
                prefs.dailySummaryMinute.first()
            )
        } else {
            notifications.cancelDailySummary()
        }
        if (prefs.weightReminderEnabled.first()) {
            notifications.scheduleWeightReminder()
        } else {
            notifications.cancelWeightReminder()
        }
        // Body-fat reminder only fires for users who've actually opted
        // into body-fat tracking and left that notification type on.
        val profile = profileRepository.current()
        if (prefs.bodyFatReminderEnabled.first() && profile?.bodyFatPercentage != null) {
            notifications.scheduleBodyFatReminder()
        } else {
            notifications.cancelBodyFatReminder()
        }
        if (prefs.waterTrackingEnabled.first() && prefs.waterReminderEnabled.first()) {
            notifications.scheduleWaterReminder(
                prefs.waterReminderHour.first(),
                prefs.waterReminderMinute.first(),
                prefs.waterReminderSchedule.first()
            )
        } else {
            notifications.cancelWaterReminder()
        }
        if (prefs.fastingTrackingEnabled.first() &&
            prefs.fastingGoalNotificationEnabled.first()
        ) {
            notifications.scheduleFastingGoal(fastingRepository.active())
        } else {
            notifications.cancelFastingGoal()
        }
    }

    private var adaptiveGoalsRefreshInFlight = false

    @Volatile
    private var healthReadSyncInFlight = false

    /** [syncHealthConnectReads] for a caller that shows what was imported: when another sync
     *  is already running (it returns at once then), waits for that one to finish instead. */
    suspend fun syncHealthConnectReadsAndWait(): Boolean {
        while (healthReadSyncInFlight) delay(100)
        syncHealthConnectReads()
        while (healthReadSyncInFlight) delay(100)
        return healthReadsCompleted()
    }

    /** Whether the steps a failed Health Connect read leaves undone are done: the one-shot
     *  meal restore and the weigh-in/body-fat changes token, for the types this phone can
     *  read. The sync itself doesn't report failures; it skips these so a later sync retries. */
    private suspend fun healthReadsCompleted(): Boolean {
        if (!prefs.healthConnectEnabled.first() || !health.isAvailable()) return false
        val caps = health.capabilities()
        if (caps.nutritionRead && !prefs.healthFoodRestoreDone.first()) return false
        if ((caps.weightRead || caps.bodyFatRead) && prefs.healthChangesToken.first() == null) return false
        return true
    }

    /**
     * Pull external weight + body-fat readings FROM Health Connect into the app (e.g. a
     * Withings scale that writes weigh-ins to Health Connect). Runs on app foreground and
     * right after the user connects/grants. Read-direction only — gated per metric on READ
     * permission, so a user who granted read but not write still gets their data imported
     * (issue #91). Incremental via a persisted changes token, with a one-time historical
     * backfill when there's no token yet; imports are deduped, so re-runs are harmless.
     */
    suspend fun syncHealthConnectReads() {
        if (healthReadSyncInFlight) return
        // Ahead of the toggle and capability guards below: revoking every Health Connect
        // permission, or Exercise while the toggle is off, returns before the import step,
        // yet other apps' workouts copied in earlier must still go (#479). Removal only.
        importedHealthWorkoutRepository.removeIfAccessRevoked()
        waterRepository.retryHealthWrites()
        // Also ahead of the guards: reading water may be the only access granted.
        waterRepository.importFromHealth()
        if (!prefs.healthConnectEnabled.first()) return
        if (!health.isAvailable()) return

        // Nutrition writes Health Connect never confirmed retry here. Deliberately ahead of
        // the read-capability guard below: a user who granted write but no reads still has a
        // queue to drain, and returning early would strand it forever.
        foodRepository.retryPendingHealthWrites()

        val caps = health.capabilities()
        val workoutBurnRead = health.hasActiveEnergyRead()
        if (!caps.weightRead && !caps.bodyFatRead && !caps.nutritionRead &&
            !workoutBurnRead && !caps.activeEnergyWrite && !caps.exerciseRead
        ) return

        healthReadSyncInFlight = true
        try {
            // One-shot food-log restore: after a reinstall or new phone the local
            // store is empty but our own NutritionRecords survive in Health Connect.
            // Ids already in the log are skipped, so this is a no-op for intact users.
            // A null read means a page failed mid-pagination — leave the flag unset
            // so the restore retries on a later foreground instead of permanently
            // accepting a partial history.
            if (caps.nutritionRead && !prefs.healthFoodRestoreDone.first()) {
                val now = Instant.now()
                val records = health.readNutrition(now.minus(Duration.ofDays(730)), now)
                // Nothing there yet: a new phone may still be copying Health Connect's data.
                if (!records.isNullOrEmpty()) {
                    foodRepository.restoreFromHealthConnect(records)
                    prefs.setHealthFoodRestoreDone(true)
                }
            }

            // Reconcile app-owned calculated workout burns independently from
            // nutrition and weigh-ins. Local calculation remains available even
            // without Health permission; deferred writes/deletes retry here.
            if (workoutBurnRead || caps.activeEnergyWrite) {
                workoutRepository.synchronizeWithHealth()
            }

            syncExternalBodyReadings(caps)

            // Other apps' exercise sessions, read-only (#479). Gated on its own optional
            // permission: it imports when granted and removes the copies once revoked. After
            // weigh-ins, since a first import can spend a whole sync's calorie-lookup budget.
            importedHealthWorkoutRepository.synchronize()
        } finally {
            healthReadSyncInFlight = false
        }
    }

    /** Weigh-ins and body-fat readings other apps (e.g. a scale) wrote to Health Connect:
     *  a changes-token pull, or a backfill when there is no token yet. */
    private suspend fun syncExternalBodyReadings(caps: HealthCapabilities) {
        if (!caps.weightRead && !caps.bodyFatRead) return

        val desiredTypes = healthReadTokenTypes(caps)
        // If a read type (or history access) was granted AFTER the token was seeded, the
        // existing token never observes the newly readable records. Drop the token so we
        // re-enter the backfill branch and import that history + re-seed a token covering
        // everything now granted — or, when only history is new, import just the older
        // records (see HealthReadSync.OLDER_HISTORY_ONLY) and keep the token.
        val seededTypes = prefs.healthChangesTokenTypes.first()
        when (healthReadSync(prefs.healthChangesToken.first() != null, seededTypes, desiredTypes)) {
            HealthReadSync.FULL_BACKFILL -> prefs.clearHealthChangesToken()
            // A failed read retries on the next sync. The token waits too: readings it
            // would import in between could move the import's cutoff.
            HealthReadSync.OLDER_HISTORY_ONLY -> if (!importHealthHistoryOlderThanToken(caps, seededTypes)) return
            HealthReadSync.CHANGES -> Unit
        }

        val token = prefs.healthChangesToken.first()
        if (token == null) {
            // First sync: backfill history so existing scale data and older weigh-ins show
            // up. Matches Progress "All"; without history access Health Connect itself
            // still caps other apps' records at 30 days before the first grant.
            val now = Instant.now()
            val from = now.minus(Duration.ofDays(HEALTH_BODY_BACKFILL_DAYS))
            var readEverything = true
            if (caps.weightRead) {
                val weights = health.readWeights(from, now)
                if (weights != null) weightRepository.importExternalWeights(weights) else readEverything = false
            }
            if (caps.bodyFatRead) {
                val bodyFats = health.readBodyFats(from, now)
                if (bodyFats != null) bodyFatRepository.importExternalBodyFats(bodyFats) else readEverything = false
            }
            // A token seeded now would never deliver what a failed read missed; leave it
            // unset so the next sync runs the backfill again (imports are deduped).
            if (!readEverything) return
            seedBodyReadingsChangesToken(caps)
        } else {
            var next: String? = null
            if (caps.weightRead) {
                val result = health.consumeWeightChanges(token)
                if (result == null) { prefs.clearHealthChangesToken(); return }
                weightRepository.importExternalWeights(result.first)
                next = result.second
            }
            if (caps.bodyFatRead) {
                val result = health.consumeBodyFatChanges(token)
                if (result == null) { prefs.clearHealthChangesToken(); return }
                bodyFatRepository.importExternalBodyFats(result.first)
                next = result.second ?: next
            }
            next?.let { prefs.setHealthChangesToken(it) }
        }
    }

    /** Seeds a weight/body-fat changes token covering only the types [caps] can read. */
    private suspend fun seedBodyReadingsChangesToken(caps: HealthCapabilities) {
        val recordTypes = buildSet {
            if (caps.weightRead) add(androidx.health.connect.client.records.WeightRecord::class)
            if (caps.bodyFatRead) add(androidx.health.connect.client.records.BodyFatRecord::class)
        }
        health.getChangesToken(recordTypes)?.let {
            prefs.setHealthChangesToken(it)
            prefs.setHealthChangesTokenTypes(healthReadSeededTypes(healthReadTokenTypes(caps)))
        }
    }

    /**
     * Right after a Drive restore: adds what Fud AI saved to Health Connect that the backup
     * lacks (meals logged after it, newer weigh-ins), matched by the ids the regular sync
     * uses. Unlike that sync it never replaces a restored record, skips deleted ids, and
     * leaves the profile alone. The changes token it seeds keeps the next regular sync from
     * re-running its upserting backfill over the restored history. Workout burns are left to
     * the regular sync's per-day reconcile, which keeps a restored session unless Health
     * Connect holds a newer edit of that same session.
     */
    suspend fun importHealthConnectAddingOnly(): Boolean {
        if (!prefs.healthConnectEnabled.first() || !health.isAvailable()) return false
        while (healthReadSyncInFlight) delay(100)
        healthReadSyncInFlight = true
        try {
            val caps = health.capabilities()
            val now = Instant.now()
            var readEverything = true
            if (caps.nutritionRead) {
                // Ids already in the restored log are skipped.
                val records = health.readNutrition(now.minus(Duration.ofDays(730)), now)
                if (records != null) foodRepository.restoreFromHealthConnect(records) else readEverything = false
            }
            if (caps.weightRead || caps.bodyFatRead) {
                val from = now.minus(Duration.ofDays(HEALTH_BODY_BACKFILL_DAYS))
                var readBodyReadings = true
                if (caps.weightRead) {
                    val weights = health.readWeights(from, now)
                    if (weights != null) weightRepository.addMissingExternalWeights(weights) else readBodyReadings = false
                }
                if (caps.bodyFatRead) {
                    val bodyFats = health.readBodyFats(from, now)
                    if (bodyFats != null) bodyFatRepository.addMissingExternalBodyFats(bodyFats) else readBodyReadings = false
                }
                if (readBodyReadings) seedBodyReadingsChangesToken(caps) else readEverything = false
            }
            // Other apps' workouts are never in a backup; this only adds read-only copies.
            importedHealthWorkoutRepository.synchronize()
            return readEverything
        } finally {
            healthReadSyncInFlight = false
        }
    }

    /** [HealthReadSync.OLDER_HISTORY_ONLY]: imports the weigh-ins and body-fat readings
     *  that history access newly unlocked, then marks the token as covering history.
     *  Returns false when a read failed: nothing is imported or marked then, so the next
     *  sync retries with the same cutoff. */
    private suspend fun importHealthHistoryOlderThanToken(caps: HealthCapabilities, seededTypes: Set<String>): Boolean {
        val now = Instant.now()
        val from = now.minus(Duration.ofDays(HEALTH_BODY_BACKFILL_DAYS))
        // The whole window, not just the older part: the readings the history already
        // holds are what place the cutoff.
        val weights = if (caps.weightRead) health.readWeights(from, now) ?: return false else emptyList()
        val bodyFats = if (caps.bodyFatRead) health.readBodyFats(from, now) ?: return false else emptyList()
        val firstInstall = runCatching {
            Instant.ofEpochMilli(appContext.packageManager.getPackageInfo(appContext.packageName, 0).firstInstallTime)
        }.getOrNull()
        val cutoff = healthHistoryImportCutoff(
            weightRepository.heldExternalReadingTimes(weights) + bodyFatRepository.heldExternalReadingTimes(bodyFats),
            firstInstall
        ) ?: return true // No safe cutoff yet; try again next sync without holding up the token.
        weightRepository.importExternalWeights(weights.filter { it.time.isBefore(cutoff) })
        bodyFatRepository.importExternalBodyFats(bodyFats.filter { it.time.isBefore(cutoff) })
        prefs.setHealthChangesTokenTypes(healthReadTypesWithHistory(seededTypes))
        return true
    }

    /** One privacy-safe evidence snapshot shared by manual Recalculate and Adaptive Goals. Health
     *  Connect is queried once: its daily values both form the measured maintenance anchor and go
     *  into the evidence pack. App-estimated workout calories are excluded by HealthConnectManager. */
    suspend fun goalCalculationEvidence(profile: UserProfile): GoalCalculationEvidenceContext {
        val foods = foodRepository.loggedEntries.first()
        val weights = weightRepository.entries.first()
        val energy = measuredGoalEnergyIfEnabled(profile)
        return GoalCalculationEvidenceContext(
            evidence = GoalEvidenceBuilder.build(
                profile = profile,
                foods = foods,
                weights = weights,
                bodyFatEntries = bodyFatRepository.entries.first(),
                workouts = workoutRepository.completedSessions.first(),
                measurements = bodyMeasurementRepository.entries.first(),
                healthEnergyDays = energy.second
            ),
            measuredTdee = energy.first
        )
    }

    /** Compatibility helper for callers that only need the Health Connect maintenance anchor. */
    suspend fun measuredEnergyTdeeIfEnabled(profile: UserProfile): Int? =
        measuredGoalEnergyIfEnabled(profile).first

    private suspend fun measuredGoalEnergyIfEnabled(
        profile: UserProfile
    ): Pair<Int?, List<DailyHealthEnergyEvidence>> {
        if (!prefs.healthEnergyGoalsEnabled.first() || !prefs.healthConnectEnabled.first()) {
            return null to emptyList()
        }
        if (!health.isAvailable() || !health.hasEnergyRead()) return null to emptyList()
        val daily = runCatching { health.readRecentDailyEnergy(days = 14) }.getOrNull().orEmpty()
        // Reading Health Connect suspends. Respect an opt-out that happened while it was in flight
        // before constructing either the provider evidence or measured-maintenance anchor.
        if (!prefs.healthEnergyGoalsEnabled.first() || !prefs.healthConnectEnabled.first()) {
            return null to emptyList()
        }
        val evidence = daily.map {
            DailyHealthEnergyEvidence(
                date = it.date,
                externalActiveCalories = it.activeCalories,
                totalCalories = it.totalCalories
            )
        }
        if (daily.size < 3) return null to evidence
        val activeAverage = daily.map { it.activeCalories }.average().roundToInt()
        val totalAverage = daily.mapNotNull { it.totalCalories }
            // Match iOS: a measured-total anchor needs at least three complete total-energy
            // days. A lone anomalous total must not override the formula maintenance estimate.
            .takeIf { it.size >= 3 }
            ?.average()
            ?.roundToInt()
        return (totalAverage ?: (profile.bmr.roundToInt() + activeAverage)) to evidence
    }

    /**
     * Adaptive Goals: automatically re-runs the FULL AI goal calculation (the same one the
     * Recalculate button uses) about once a week, from the latest logged food + weight trend
     * (hit-and-trial) and — when Energy Burn is on — the measured Health maintenance anchor.
     * The same local formulas cover unavailable providers on both paths.
     *
     * @param force the run that follows turning Adaptive Goals on in Settings. That one the user
     *   started by hand; the weekly run is the app's own, so on Hosted AI it is not paid for
     *   with the free scans: for someone without a plan it is stopped before any request.
     */
    suspend fun refreshAdaptiveGoalsIfNeeded(force: Boolean = false): AdaptiveGoalResult? {
        if (adaptiveGoalsRefreshInFlight) return null
        adaptiveGoalsRefreshInFlight = true
        try {
            if (!prefs.adaptiveGoalsEnabled.first()) return null

            val today = LocalDate.now()
            if (!force && !shouldCheckAdaptiveGoals(prefs.adaptiveGoalsLastCheckDay.first(), today)) {
                return null
            }

            val profile = profileRepository.current() ?: return null
            val heightMetric = prefs.heightUnit.first() == "cm"
            val weightMetric = prefs.weightUnit.first() == "kg"
            val healthEnabledAtStart = prefs.healthConnectEnabled.first()
            val energyEnabledAtStart = prefs.healthEnergyGoalsEnabled.first()
            val result = runCatching {
                val context = goalCalculationEvidence(profile)
                if (prefs.healthConnectEnabled.first() != healthEnabledAtStart ||
                    prefs.healthEnergyGoalsEnabled.first() != energyEnabledAtStart ||
                    !prefs.adaptiveGoalsEnabled.first()
                ) return null
                foodAnalysis.calculateGoals(
                    profile = profile,
                    heightMetric = heightMetric,
                    weightMetric = weightMetric,
                    // The weekly run is not started by the user: for someone without a plan
                    // Hosted AI fails it before any request, and no free scan is spent.
                    // Until RevenueCat has answered, the Worker decides.
                    automatic = !force,
                    measuredTdee = context.measuredTdee,
                    measurement = bodyMeasurementRepository.latestSnapshot(),
                    evidence = context.evidence
                )
            }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                // Providers already fall back locally. If evidence couldn't be read, leave
                // the check due rather than committing a plan with incomplete inputs.
                return null
            }

            val next = result.appliedTo(profile)
            if (!prefs.saveGoalPlan(
                    profile, next, result.nutrients, true, healthEnabledAtStart, energyEnabledAtStart,
                    java.time.LocalDate.now().toString()
                )) return null
            return AdaptiveGoalResult(
                profile = next,
                changed = true,
                updatedCalories = result.calories,
                message = if (result.nutrients == null) appContext.getString(R.string.goal_formula_fallback) else appContext.getString(
                    R.string.adaptive_goals_updated_format,
                    prefs.energyUnit.first().format(appContext.resources, result.calories)
                ) + (result.reason?.let { " $it" } ?: "")
            )
        } finally {
            adaptiveGoalsRefreshInFlight = false
        }
    }

    private fun shouldCheckAdaptiveGoals(lastCheckDay: String?, today: LocalDate): Boolean {
        val lastCheck = lastCheckDay?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return true
        return !lastCheck.plusDays(7).isAfter(today)
    }
}

/** Set once the first screen has been drawn, so startup-only background work can wait for it. */
object FirstFrame {
    val drawn = kotlinx.coroutines.flow.MutableStateFlow(false)
}

private const val WEIGHT_STUDY_KEY = "weight_study_participation"
private const val CHATGPT_LINK_KEY = "chatgpt_link"
