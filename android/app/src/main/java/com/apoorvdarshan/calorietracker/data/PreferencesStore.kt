package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.services.coros.CorosStore
import com.apoorvdarshan.calorietracker.services.coros.CorosSyncTimes
import com.apoorvdarshan.calorietracker.services.coros.CorosWorkout
import com.apoorvdarshan.calorietracker.services.ondevice.LocalModelId

import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.apoorvdarshan.calorietracker.models.AddMenuConfig
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.HomeFoodShortcuts
import com.apoorvdarshan.calorietracker.models.WorkoutDockAction
import com.apoorvdarshan.calorietracker.models.WorkoutDockShortcuts
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascot
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotOptions
import com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.TabBarSettings
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiProviderCatalog
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.ModelChoice
import com.apoorvdarshan.calorietracker.models.AutoBalanceMacro
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.DeletedScaleWeighIn
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.ChatMessage
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.HomeDeficitSource
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.MealSchedule
import com.apoorvdarshan.calorietracker.models.MaintenanceRecord
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.PendingFoodAnalysisDraft
import com.apoorvdarshan.calorietracker.models.ProductInfoField
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.models.SpeechLanguage
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.MealShareLinkStyle
import com.apoorvdarshan.calorietracker.models.SpeechProvider
import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WidgetSnapshot
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterQuickAddPresets
import com.apoorvdarshan.calorietracker.models.WaterReminderSchedule
import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.backup.CloudBackupValue
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.services.health.ExternalWater
import com.apoorvdarshan.calorietracker.services.voice.LiveProvider
import com.apoorvdarshan.calorietracker.services.voice.VoiceProviderChoice
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.NutrientColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
private data class HealthEnergyGoalTargetSnapshot(
    val planMaintenance: Int? = null,
    val planMaintenanceFromLogs: Boolean? = null,
    val nutrients: OptionalNutrientGoals? = null,
    val customCalories: Int? = null,
    val customProtein: Int? = null,
    val customFat: Int? = null,
    val customCarbs: Int? = null,
    val autoBalanceMacro: AutoBalanceMacro? = null
)

/** Settings → Voice Assistant. */
data class VoiceAssistantPreferences(
    val choice: VoiceProviderChoice = VoiceProviderChoice.AUTOMATIC,
    val models: Map<LiveProvider, String> = LiveProvider.entries.associateWith { it.defaultModel },
    val voices: Map<LiveProvider, String> = LiveProvider.entries.associateWith { it.defaultVoice },
    /** Nothing saved means the app's language: Automatic can pick up whatever language it
     *  hears, so it's a choice the user makes. */
    val language: String = LANGUAGE_APP,
    /** On by default: the model takes the photo as soon as it sees the food. */
    val autoCapture: Boolean = true,
    val confirmSaves: Boolean = true,
    val saveToCoach: Boolean = true,
    val qwenWorkspace: String = "",
    val geminiBargeIn: Boolean = false
) {
    fun model(provider: LiveProvider): String = models[provider] ?: provider.defaultModel
    fun voice(provider: LiveProvider): String = voices[provider] ?: provider.defaultVoice

    companion object {
        /** Reply in the language the user speaks. */
        const val LANGUAGE_AUTOMATIC = "auto"
        /** Reply in the app's display language. */
        const val LANGUAGE_APP = "app"
    }
}

/** Snapshot of AI settings for one food-analysis request (single DataStore read). */
data class FoodAiCallSettings(
    val accessMode: AiAccessMode,
    val userContext: String,
    val models: AiModelSettings,
    val maxTokens: Int,
    val requestTimeoutSeconds: Int,
    val openRouterReasoningEffort: OpenRouterReasoningEffort,
    /** Opt-in amino acid estimates (#491); off leaves food-analysis prompts unchanged. */
    val aminoAcidEstimates: Boolean = false,
    val geminiTimeoutSeconds: Int = 0,
    /** Opt-in USDA reference values (#762); off leaves food-analysis prompts and results unchanged. */
    val usdaReferenceValues: Boolean = false
)

internal fun executableAIProviderOrDefault(
    provider: AIProvider?,
    isExecutable: (LocalModelId) -> Boolean,
    default: AIProvider = AIProvider.GEMINI
): AIProvider = provider?.takeUnless {
    it.localModelId?.let { id -> !isExecutable(id) } == true
} ?: default

internal fun executableAIModelOrDefault(
    provider: AIProvider?,
    model: String?,
    isExecutable: (LocalModelId) -> Boolean,
    defaultModel: String
): String? = if (provider?.localModelId?.let { !isExecutable(it) } == true) {
    defaultModel
} else {
    model
}

internal fun executableSpeechProviderOrDefault(
    provider: SpeechProvider?,
    isExecutable: (LocalModelId) -> Boolean,
    default: SpeechProvider
): SpeechProvider = provider?.takeUnless {
    it.localModelId?.let { id -> !isExecutable(id) } == true
} ?: default

/**
 * Thin wrapper over DataStore Preferences for all app state except API keys
 * (which live in [KeyStore]). Exposes reactive Flows for reads and suspend
 * functions for writes. Complex values (profile, entries, history) are stored
 * as JSON strings via kotlinx.serialization.
 */
private val hydrationSyncKey = booleanPreferencesKey("healthHydrationSyncEnabled")
private val hydrationPendingKey = stringSetPreferencesKey("healthHydrationPending")
/** Start of the day counting other apps' water was turned on; missing while it is off. */
private val healthWaterStartKey = longPreferencesKey(CloudBackupPolicy.HEALTH_WATER_START_KEY)
private val healthWaterRemovedKey = stringSetPreferencesKey(CloudBackupPolicy.HEALTH_WATER_REMOVED_KEY)

/** Enabling water sharing keeps pending writes; disabling clears them. Pure for tests. */
internal fun applyHydrationSync(enabled: Boolean, prefs: androidx.datastore.preferences.core.MutablePreferences) {
    prefs[hydrationSyncKey] = enabled
    if (!enabled) prefs.remove(hydrationPendingKey)
}

/** What a change to the water diary leaves for later: Fud AI's own drinks to write to Health
 *  Connect, and other apps' removed drinks for the next sync to leave out. Pure for tests. */
internal fun noteWaterChange(
    before: List<WaterEntry>,
    after: List<WaterEntry>,
    healthConnected: Boolean,
    prefs: androidx.datastore.preferences.core.MutablePreferences,
    now: Instant = Instant.now()
) {
    if (healthConnected && prefs[hydrationSyncKey] == true) {
        prefs[hydrationPendingKey] = prefs[hydrationPendingKey].orEmpty() + changedWaterIds(before, after)
    }
    val removed = removedHealthWater(prefs[healthWaterRemovedKey].orEmpty(), before, after, now)
    if (removed.isEmpty()) prefs.remove(healthWaterRemovedKey) else prefs[healthWaterRemovedKey] = removed
}

internal data class StartupPreferences(
    val startOnboarding: Boolean,
    val appearanceMode: String,
    val themeColorKey: String,
    val nutrientColors: NutrientColors,
    val energyUnit: EnergyUnit,
    val profile: UserProfile?,
    val hiddenTabs: Set<String>,
    val hideVoiceShortcut: Boolean,
    val voiceMascots: VoiceMascotPreferences,
    val aiAccessMode: AiAccessMode,
    val dayStartMinutes: Int
)

/**
 * DataStore key of the Bluetooth scale chosen on this phone. Named here because the Drive
 * backup leaves it out by name.
 */
const val BLUETOOTH_SCALE_PAIRED_KEY = "bluetoothScalePairedScale"

/** The same for the last kitchen scale used. */
const val KITCHEN_SCALE_KEY = "kitchenScaleRemembered"

enum class CameraFlashMode { AUTO, ON, OFF }

/** What the user deleted from the weight history, as the Health Connect import needs it. */
class WeightDeletions(
    val ids: Set<String>,
    /** Deleted weigh-ins that were read from a Bluetooth scale, by time and weight. */
    val scaleWeighIns: List<DeletedScaleWeighIn>
)

class PreferencesStore(
    private val context: Context,
    private val isLocalModelExecutable: (LocalModelId) -> Boolean = { false }
) : WorkoutStateStore, NutritionSyncStore, ImportedHealthWorkoutStore, CorosStore {

    // coerceInputValues: an enum value this build does not know (e.g. a meal
    // type added by a newer release) falls back to the property default
    // instead of failing the whole row.
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val ds get() = context.fudaiDataStore
    private val corruptArchive by lazy {
        CorruptBlobArchive(File(context.filesDir, CorruptBlobArchive.DIRECTORY_NAME))
    }

    // -- Guarded JSON list persistence -----------------------------------
    //
    // Decode failures used to surface as `emptyList()`, and the next
    // `first() + entry` write persisted `[entry]` over the user's history.
    // Every list mutation now runs decode + transform + encode inside one
    // DataStore transaction, and any blob that could not be (fully) decoded
    // is copied aside before it is replaced.

    private fun <T> jsonListFlow(key: Preferences.Key<String>, serializer: KSerializer<T>): Flow<List<T>> =
        ds.data.map { prefs -> prefs[key] }.distinctUntilChanged().map { raw ->
            cachedList(key, serializer, raw).itemsOrEmpty
        }.flowOn(Dispatchers.Default)

    /**
     * The last decode of each JSON list, for the stored text it came from. Every collector of a
     * list flow (Home, Progress, Wrapped, the reminder check) used to decode the same multi-
     * megabyte diary again; now an unchanged blob is decoded once and the immutable result shared.
     */
    private val decodedLists get() = DecodedListCache.shared

    private fun <T> cachedList(key: Preferences.Key<String>, serializer: KSerializer<T>, raw: String?) =
        decodedLists.getOrDecode(key.name, raw) { decodeList(raw, serializer, key.name) }

    private fun <T> decodeList(raw: String?, serializer: KSerializer<T>, name: String): PersistedListDecode<T> {
        val decoded = LenientJsonList.decode(json, serializer, raw)
        when (decoded) {
            is PersistedListDecode.Corrupt ->
                Log.e(TAG, "Stored '$name' could not be decoded; showing empty until it is preserved on next write")
            is PersistedListDecode.Decoded ->
                if (decoded.dropped > 0) Log.w(TAG, "Dropped ${decoded.dropped} unreadable row(s) from '$name'")
            PersistedListDecode.Missing -> Unit
        }
        return decoded
    }

    /**
     * Atomically replaces the list under [key] with `transform(current)`.
     * Runs inside a single `edit`, so concurrent callers cannot interleave a
     * stale read with a write, and an unreadable blob is preserved (file
     * first, in-store key as fallback) before being overwritten.
     */
    private suspend fun <T> updateJsonList(
        key: Preferences.Key<String>,
        serializer: KSerializer<T>,
        transform: (List<T>) -> List<T>
    ): List<T> = updateJsonListReading(key, serializer) { _, current -> transform(current) }

    /** [updateJsonList] whose transform can also read other keys from the same transaction. */
    private suspend fun <T> updateJsonListReading(
        key: Preferences.Key<String>,
        serializer: KSerializer<T>,
        transform: (Preferences, List<T>) -> List<T>
    ): List<T> {
        var result: List<T> = emptyList()
        ds.edit { prefs ->
            val decoded = cachedList(key, serializer, prefs[key])
            preserveIfUnreadable(prefs, key, decoded)
            result = transform(prefs, decoded.itemsOrEmpty)
            prefs[key] = json.encodeToString(ListSerializer(serializer), result)
        }
        return result
    }

    private fun preserveIfUnreadable(prefs: MutablePreferences, key: Preferences.Key<String>, decoded: PersistedListDecode<*>) {
        if (!decoded.needsPreservation) return
        preserveRaw(prefs, key, decoded.rawOrNull ?: return)
    }

    private fun preserveRaw(prefs: MutablePreferences, key: Preferences.Key<String>, raw: String) {
        val file = corruptArchive.preserveText("${key.name}.json", raw)
        if (file != null) {
            Log.w(TAG, "Preserved unreadable '${key.name}' at ${file.absolutePath}")
        } else {
            // Same transaction as the overwrite, so the bytes survive even when
            // the file copy fails.
            val backupKey = stringPreferencesKey(CorruptBlobArchive.backupName(key.name))
            prefs[backupKey] = raw
            Log.w(TAG, "Preserved unreadable '${key.name}' under '${backupKey.name}'")
        }
    }

    /** Single-value variant: back up an unreadable blob before replacing it. */
    private fun <T> preserveIfUndecodable(prefs: MutablePreferences, key: Preferences.Key<String>, serializer: KSerializer<T>) {
        val raw = prefs[key] ?: return
        if (runCatching { json.decodeFromString(serializer, raw) }.isFailure) preserveRaw(prefs, key, raw)
    }

    // -- User profile -----------------------------------------------------
    private fun decodeProfile(raw: String?): UserProfile? =
        raw?.let { runCatching { json.decodeFromString<UserProfile>(it) }.getOrNull() }

    val userProfile: Flow<UserProfile?> = ds.data.map { it[Keys.USER_PROFILE] }
        .distinctUntilChanged().map(::decodeProfile).flowOn(Dispatchers.Default)

    val maintenanceHistory = jsonListFlow(Keys.MAINTENANCE_HISTORY, MaintenanceRecord.serializer())

    /** A scheduled refresh can finish without Home ever being opened that day. */
    private fun recordPlanMaintenance(prefs: MutablePreferences, calories: Int) {
        val key = Keys.MAINTENANCE_HISTORY
        val serializer = MaintenanceRecord.serializer()
        val decoded = cachedList(key, serializer, prefs[key])
        val now = java.time.ZonedDateTime.now()
        val next = MaintenanceRecord(calories, now.toInstant().toEpochMilli(), now.offset.totalSeconds)
        val history = decoded.itemsOrEmpty
        val updated = MaintenanceRecord.recording(history, next)
        if (updated === history) return
        preserveIfUnreadable(prefs, key, decoded)
        prefs[key] = json.encodeToString(ListSerializer(serializer), updated)
    }

    suspend fun recordMaintenance(profile: UserProfile, next: MaintenanceRecord): List<MaintenanceRecord> {
        val saved = maintenanceHistory.first()
        if (MaintenanceRecord.effective(saved, next.localUpdate.toLocalDate())?.calories == next.calories) return saved
        return updateJsonListReading(Keys.MAINTENANCE_HISTORY, MaintenanceRecord.serializer()) { prefs, history ->
            // A cleared or restored profile must not inherit a pending calculation.
            if (decodeProfile(prefs[Keys.USER_PROFILE]) == profile) MaintenanceRecord.recording(history, next)
            else history
        }
    }

    /** Read the inputs to the first frame together, not in separate blocking calls. */
    internal suspend fun startupPreferences(): StartupPreferences {
        val prefs = ds.data.first()
        val startOnboarding = prefs[Keys.ONBOARDING_COMPLETED] != true
        return StartupPreferences(
            startOnboarding = startOnboarding,
            appearanceMode = prefs[Keys.APPEARANCE_MODE] ?: "system",
            themeColorKey = prefs[Keys.APP_THEME_COLOR] ?: AppThemeColor.DEFAULT_KEY,
            nutrientColors = NutrientColors.fromStorage(prefs[Keys.NUTRIENT_COLORS]),
            energyUnit = EnergyUnit.fromStorage(prefs[Keys.ENERGY_UNIT]),
            profile = if (startOnboarding) null else decodeProfile(prefs[Keys.USER_PROFILE]),
            hiddenTabs = TabBarSettings.decode(prefs[Keys.HIDDEN_TABS]),
            hideVoiceShortcut = prefs[hideVoiceShortcutKey] ?: false,
            voiceMascots = VoiceMascotPreferences.decode(prefs[Keys.VOICE_MASCOTS]),
            aiAccessMode = AiAccessMode.fromStorage(prefs[Keys.AI_ACCESS_MODE]),
            dayStartMinutes = DiaryDay.checked(prefs[Keys.DAY_START] ?: 0)
        )
    }

    suspend fun setUserProfile(profile: UserProfile) {
        ds.edit {
            preserveIfUndecodable(it, Keys.USER_PROFILE, UserProfile.serializer())
            profile.planMaintenance?.let { calories -> recordPlanMaintenance(it, calories) }
            it[Keys.USER_PROFILE] = json.encodeToString(UserProfile.serializer(), profile)
        }
    }

    /** Reads and changes one profile atomically, preserving unreadable data on failure. */
    suspend fun updateUserProfile(transform: (UserProfile) -> UserProfile) {
        ds.edit { prefs ->
            val raw = prefs[Keys.USER_PROFILE] ?: error("No saved profile")
            val current = json.decodeFromString<UserProfile>(raw)
            prefs[Keys.USER_PROFILE] = json.encodeToString(UserProfile.serializer(), transform(current))
        }
    }

    // -- Onboarding -------------------------------------------------------
    val hasCompletedOnboarding: Flow<Boolean> = ds.data.map { it[Keys.ONBOARDING_COMPLETED] ?: false }
    suspend fun setOnboardingCompleted(value: Boolean) {
        ds.edit { prefs ->
            // Seed only new users; keep the legacy fallback and saved choices intact.
            if (value && prefs[Keys.ONBOARDING_COMPLETED] != true &&
                prefs[Keys.FOOD_LOG_SORT_ORDER] == null
            ) {
                prefs[Keys.FOOD_LOG_SORT_ORDER] = "latestMealsFirst"
            }
            if (value) markUpdatePromptsSeen(prefs)
            prefs[Keys.ONBOARDING_COMPLETED] = value
        }
    }

    // -- Post-update prompts (existing users only, one-time) ----------------
    // The 9.0 paid-plan invitation is independent of earlier trial campaigns.
    val hasSeenHostedUpsellPrompt: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_HOSTED_UPSELL_PROMPT_V9] ?: false }
    suspend fun setHasSeenHostedUpsellPrompt(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_HOSTED_UPSELL_PROMPT_V9] = v } }

    // -- AI access mode (BYOK vs Hosted Plus/Pro) -----------------------------
    val aiAccessMode: Flow<AiAccessMode> = ds.data.map { AiAccessMode.fromStorage(it[Keys.AI_ACCESS_MODE]) }
    suspend fun setAiAccessMode(mode: AiAccessMode) { ds.edit { it[Keys.AI_ACCESS_MODE] = mode.storageValue } }

    /** A plan purchase is waiting on Google Play; switch to Hosted once the plan is active. */
    val pendingHostedSwitch: Flow<Boolean> = ds.data.map { it[Keys.PENDING_HOSTED_SWITCH] ?: false }
    suspend fun setPendingHostedSwitch(v: Boolean) { ds.edit { it[Keys.PENDING_HOSTED_SWITCH] = v } }

    /**
     * Fud AI Wrapped 2026 (shared/wrapped/README.md): set only by Close on its last card, so a
     * killed app shows it again on the next launch.
     */
    val wrapped2026Completed: Flow<Boolean> = ds.data.map { it[Keys.WRAPPED_2026_COMPLETED] ?: false }
    suspend fun setWrapped2026Completed(v: Boolean) { ds.edit { it[Keys.WRAPPED_2026_COMPLETED] = v } }

    /** How many of the four pop-ups after Wrapped (follow, support, plans, rate) were moved past. */
    val wrapped2026FollowUpStep: Flow<Int> = ds.data.map { it[Keys.WRAPPED_2026_FOLLOW_UP_STEP] ?: 0 }
    suspend fun setWrapped2026FollowUpStep(v: Int) { ds.edit { it[Keys.WRAPPED_2026_FOLLOW_UP_STEP] = v } }

    /**
     * Wrapped hidden for good, from the Progress banner's (x) or the Settings switch: no banner,
     * no automatic showing and no notification. Turning the switch back on brings the banner back.
     */
    val wrapped2026Hidden: Flow<Boolean> = ds.data.map { it[Keys.WRAPPED_2026_HIDDEN] ?: false }
    suspend fun setWrapped2026Hidden(v: Boolean) { ds.edit { it[Keys.WRAPPED_2026_HIDDEN] = v } }

    /** Everything a launch needs to decide about Wrapped 2026, in one read of the store. */
    data class Wrapped2026LaunchPrefs(
        val onboarded: Boolean,
        val hidden: Boolean,
        val completed: Boolean,
        val followUpStep: Int,
        val asked: Set<UpdateAsk>,
        val eligible: Boolean?
    )

    suspend fun wrapped2026LaunchPrefs(): Wrapped2026LaunchPrefs = ds.data.first().let {
        Wrapped2026LaunchPrefs(
            onboarded = it[Keys.ONBOARDING_COMPLETED] ?: false,
            hidden = it[Keys.WRAPPED_2026_HIDDEN] ?: false,
            completed = it[Keys.WRAPPED_2026_COMPLETED] ?: false,
            followUpStep = it[Keys.WRAPPED_2026_FOLLOW_UP_STEP] ?: 0,
            asked = it.updateAsksMade(),
            eligible = it[Keys.WRAPPED_2026_ELIGIBLE]
        )
    }

    /**
     * Whether the person qualified for Wrapped 2026 the last time the year was read (null: never
     * read yet). Lets a launch open the stories at once instead of after decoding the diary.
     */
    val wrapped2026Eligible: Flow<Boolean?> = ds.data.map { it[Keys.WRAPPED_2026_ELIGIBLE] }
    /**
     * Written only when it changes: every write rewrites the whole store, diary included.
     * Null forgets it (debug reset).
     */
    suspend fun setWrapped2026Eligible(v: Boolean?) {
        if (ds.data.first()[Keys.WRAPPED_2026_ELIGIBLE] == v) return
        ds.edit { if (v == null) it.remove(Keys.WRAPPED_2026_ELIGIBLE) else it[Keys.WRAPPED_2026_ELIGIBLE] = v }
    }

    /** "Your Wrapped is ready" notifications already shown (at most 2), and when the last one was. */
    val wrapped2026NotificationsDelivered: Flow<Int> = ds.data.map { it[Keys.WRAPPED_2026_NOTIFICATIONS_DELIVERED] ?: 0 }
    val wrapped2026LastNotificationAt: Flow<Long?> = ds.data.map { it[Keys.WRAPPED_2026_LAST_NOTIFICATION_AT] }
    suspend fun recordWrapped2026NotificationDelivered(atMillis: Long) {
        ds.edit {
            it[Keys.WRAPPED_2026_NOTIFICATIONS_DELIVERED] = (it[Keys.WRAPPED_2026_NOTIFICATIONS_DELIVERED] ?: 0) + 1
            it[Keys.WRAPPED_2026_LAST_NOTIFICATION_AT] = atMillis
            it.remove(Keys.WRAPPED_2026_SCHEDULED_AT)
        }
    }

    /** When "Your Wrapped is ready" is armed for (epoch ms), so a refresh keeps it. */
    val wrapped2026ScheduledAt: Flow<Long?> = ds.data.map { it[Keys.WRAPPED_2026_SCHEDULED_AT] }
    /** Written only when it changes: every write rewrites the whole store. */
    suspend fun setWrapped2026ScheduledAt(atMillis: Long?) {
        if (ds.data.first()[Keys.WRAPPED_2026_SCHEDULED_AT] == atMillis) return
        ds.edit { if (atMillis == null) it.remove(Keys.WRAPPED_2026_SCHEDULED_AT) else it[Keys.WRAPPED_2026_SCHEDULED_AT] = atMillis }
    }

    /**
     * The asks some update pop-up has already put on screen ([UpdateAsk]). Read once as a pop-up
     * opens. Not set by onboarding: Wrapped may still make them once to a new user.
     */
    suspend fun updateAsksMade(): Set<UpdateAsk> = ds.data.first().updateAsksMade()

    private fun Preferences.updateAsksMade(): Set<UpdateAsk> =
        UpdateAsk.entries.filterTo(mutableSetOf()) { this[Keys.updateAskMade(it)] == true }

    /** Written only when it changes: every write rewrites the whole store, diary included. */
    suspend fun markUpdateAsksMade(asks: Set<UpdateAsk>) {
        if (updateAsksMade().containsAll(asks)) return
        ds.edit { prefs -> asks.forEach { prefs[Keys.updateAskMade(it)] = true } }
    }

    val hasSeenMeetDeveloperPrompt: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_MEET_DEVELOPER_PROMPT] ?: false }
    suspend fun setHasSeenMeetDeveloperPrompt(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_MEET_DEVELOPER_PROMPT] = v } }

    /**
     * The Live Voice "What's new" pop-up. Set only when it is finished, so back, a tap
     * outside or a killed app shows it again on the next launch.
     */
    val shortcutIntroStep = ds.data.map { it[Keys.SHORTCUT_INTRO_STEP] ?: 0 }
    suspend fun setShortcutIntroStep(step: Int) { ds.edit { it[Keys.SHORTCUT_INTRO_STEP] = step } }

    val hasSeenWhatsNewLiveVoice: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_WHATS_NEW_LIVE_VOICE] ?: false }
    suspend fun setHasSeenWhatsNewLiveVoice(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_WHATS_NEW_LIVE_VOICE] = v } }

    /** The one notification about the pop-up, posted when the app updates, has gone out. */
    val hasNotifiedWhatsNewLiveVoice: Flow<Boolean> = ds.data.map { it[Keys.HAS_NOTIFIED_WHATS_NEW_LIVE_VOICE] ?: false }
    suspend fun setHasNotifiedWhatsNewLiveVoice(v: Boolean) { ds.edit { it[Keys.HAS_NOTIFIED_WHATS_NEW_LIVE_VOICE] = v } }

    val hasSeenProductHuntLaunchPrompt: Flow<Boolean> =
        ds.data.map { it[Keys.HAS_SEEN_PRODUCT_HUNT_LAUNCH_PROMPT] ?: false }
    suspend fun setHasSeenProductHuntLaunchPrompt(v: Boolean) {
        ds.edit { it[Keys.HAS_SEEN_PRODUCT_HUNT_LAUNCH_PROMPT] = v }
    }

    val productHuntLaunchNotificationScheduled: Flow<Boolean> =
        ds.data.map { it[Keys.PRODUCT_HUNT_LAUNCH_NOTIFICATION_SCHEDULED] ?: false }
    suspend fun setProductHuntLaunchNotificationScheduled(v: Boolean) {
        ds.edit { it[Keys.PRODUCT_HUNT_LAUNCH_NOTIFICATION_SCHEDULED] = v }
    }

    // -- Notifications ----------------------------------------------------
    val notificationsEnabled: Flow<Boolean> = ds.data.map { it[Keys.NOTIFICATIONS_ENABLED] ?: false }
    suspend fun setNotificationsEnabled(v: Boolean) { ds.edit { it[Keys.NOTIFICATIONS_ENABLED] = v } }

    val streakReminderEnabled: Flow<Boolean> = ds.data.map { it[Keys.STREAK_ENABLED] ?: false }
    suspend fun setStreakReminderEnabled(v: Boolean) { ds.edit { it[Keys.STREAK_ENABLED] = v } }

    val streakReminderHour: Flow<Int> = ds.data.map { it[Keys.STREAK_HOUR] ?: 19 }
    suspend fun setStreakReminderHour(v: Int) { ds.edit { it[Keys.STREAK_HOUR] = v } }

    val streakReminderMinute: Flow<Int> = ds.data.map { it[Keys.STREAK_MINUTE] ?: 0 }
    suspend fun setStreakReminderMinute(v: Int) { ds.edit { it[Keys.STREAK_MINUTE] = v } }

    val dailySummaryEnabled: Flow<Boolean> = ds.data.map { it[Keys.DAILY_ENABLED] ?: false }
    suspend fun setDailySummaryEnabled(v: Boolean) { ds.edit { it[Keys.DAILY_ENABLED] = v } }

    val dailySummaryHour: Flow<Int> = ds.data.map { it[Keys.DAILY_HOUR] ?: 21 }
    suspend fun setDailySummaryHour(v: Int) { ds.edit { it[Keys.DAILY_HOUR] = v } }

    val dailySummaryMinute: Flow<Int> = ds.data.map { it[Keys.DAILY_MINUTE] ?: 0 }
    suspend fun setDailySummaryMinute(v: Int) { ds.edit { it[Keys.DAILY_MINUTE] = v } }

    val weightReminderEnabled: Flow<Boolean> = ds.data.map { it[Keys.WEIGHT_REMINDER_ENABLED] ?: true }
    suspend fun setWeightReminderEnabled(v: Boolean) { ds.edit { it[Keys.WEIGHT_REMINDER_ENABLED] = v } }

    val bodyFatReminderEnabled: Flow<Boolean> = ds.data.map { it[Keys.BODY_FAT_REMINDER_ENABLED] ?: true }
    suspend fun setBodyFatReminderEnabled(v: Boolean) { ds.edit { it[Keys.BODY_FAT_REMINDER_ENABLED] = v } }

    val goalReachedNotificationsEnabled: Flow<Boolean> = ds.data.map { it[Keys.GOAL_REACHED_NOTIFICATIONS_ENABLED] ?: true }
    suspend fun setGoalReachedNotificationsEnabled(v: Boolean) { ds.edit { it[Keys.GOAL_REACHED_NOTIFICATIONS_ENABLED] = v } }

    val appUpdateNotificationsEnabled: Flow<Boolean> = ds.data.map { it[Keys.APP_UPDATE_NOTIFICATIONS_ENABLED] ?: true }
    suspend fun setAppUpdateNotificationsEnabled(v: Boolean) { ds.edit { it[Keys.APP_UPDATE_NOTIFICATIONS_ENABLED] = v } }

    // -- Water tracking --------------------------------------------------
    val waterTrackingEnabled: Flow<Boolean> = ds.data.map { it[Keys.WATER_TRACKING_ENABLED] ?: false }
    suspend fun setWaterTrackingEnabled(v: Boolean) { ds.edit { it[Keys.WATER_TRACKING_ENABLED] = v } }

    val waterDailyGoalMl: Flow<Int> = ds.data.map { it[Keys.WATER_DAILY_GOAL_ML] ?: 2_000 }
    suspend fun setWaterDailyGoalMl(v: Int) { ds.edit { it[Keys.WATER_DAILY_GOAL_ML] = v.coerceAtLeast(1) } }

    val waterUnit: Flow<WaterUnit> = ds.data.map { WaterUnit.fromStorage(it[Keys.WATER_UNIT]) }
    suspend fun setWaterUnit(v: WaterUnit) { ds.edit { it[Keys.WATER_UNIT] = v.storageValue } }

    val waterQuickAddPresetsMl: Flow<List<Int>> = ds.data.map {
        WaterQuickAddPresets.decode(it[Keys.WATER_QUICK_ADD_PRESETS])
    }
    suspend fun setWaterQuickAddPresetsMl(v: List<Int>) {
        ds.edit { it[Keys.WATER_QUICK_ADD_PRESETS] = WaterQuickAddPresets.encode(v) }
    }

    val waterReminderEnabled: Flow<Boolean> = ds.data.map { it[Keys.WATER_REMINDER_ENABLED] ?: false }
    suspend fun setWaterReminderEnabled(v: Boolean) { ds.edit { it[Keys.WATER_REMINDER_ENABLED] = v } }

    val waterReminderHour: Flow<Int> = ds.data.map { it[Keys.WATER_REMINDER_HOUR] ?: 14 }
    val waterReminderMinute: Flow<Int> = ds.data.map { it[Keys.WATER_REMINDER_MINUTE] ?: 0 }

    // Once a day, or every 1 to 4 hours between two times (#815).
    val waterReminderSchedule: Flow<WaterReminderSchedule> = ds.data.map(WaterReminderPreferences::read)
    suspend fun setWaterReminderSchedule(v: WaterReminderSchedule) { ds.edit { WaterReminderPreferences.write(it, v) } }

    val waterEntries: Flow<List<WaterEntry>> = jsonListFlow(Keys.WATER_ENTRIES, WaterEntry.serializer())

    suspend fun setWaterEntries(entries: List<WaterEntry>) {
        updateWaterEntries { entries }
    }

    suspend fun updateWaterEntries(transform: (List<WaterEntry>) -> List<WaterEntry>): List<WaterEntry> =
        updateJsonList(Keys.WATER_ENTRIES, WaterEntry.serializer(), transform)

    val hydrationSyncEnabled: Flow<Boolean> = ds.data.map { it[hydrationSyncKey] ?: false }
    val pendingHydration: Flow<Set<String>> = ds.data.map { it[hydrationPendingKey].orEmpty() }

    suspend fun setHydrationSync(enabled: Boolean) {
        ds.edit { applyHydrationSync(enabled, it) }
    }

    /**
     * Drops [id] from the pending set only when the diary still holds exactly the
     * entry that was written. A change queued while the write was in flight keeps
     * the ID pending, so the newer value is written on the next drain.
     */
    suspend fun completeHydrationIfUnchanged(id: String, written: WaterEntry?) {
        ds.edit { prefs ->
            val current = decodeList(prefs[Keys.WATER_ENTRIES], WaterEntry.serializer(), Keys.WATER_ENTRIES.name)
                .itemsOrEmpty.firstOrNull { it.id.toString() == id }
            if (current == written) {
                prefs[hydrationPendingKey] = prefs[hydrationPendingKey].orEmpty() - id
            }
        }
    }

    /**
     * The water diary as the hydration drain must see it: null when the stored blob
     * could not be decoded at all. An unreadable diary must not read as "every entry
     * deleted", which would make the shared Health Connect records disappear.
     */
    suspend fun waterDiarySnapshot(): List<WaterEntry>? {
        val key = Keys.WATER_ENTRIES
        return when (val decoded = decodeList(ds.data.first()[key], WaterEntry.serializer(), key.name)) {
            is PersistedListDecode.Corrupt -> null
            is PersistedListDecode.Decoded -> decoded.items
            PersistedListDecode.Missing -> emptyList()
        }
    }

    suspend fun mutateWaterDiary(transform: (List<WaterEntry>) -> List<WaterEntry>) {
        ds.edit { prefs ->
            val key = Keys.WATER_ENTRIES
            val decoded = decodeList(prefs[key], WaterEntry.serializer(), key.name)
            preserveIfUnreadable(prefs, key, decoded)
            val before = decoded.itemsOrEmpty
            val after = transform(before)
            prefs[key] = json.encodeToString(ListSerializer(WaterEntry.serializer()), after)
            noteWaterChange(before, after, prefs[Keys.HEALTH_CONNECT_ENABLED] == true, prefs)
        }
    }

    /** Null while water from other apps is not counted. */
    val healthWaterImportStart: Flow<Instant?> = ds.data.map { it[healthWaterStartKey]?.let(Instant::ofEpochMilli) }

    suspend fun setHealthWaterImport(enabled: Boolean) {
        ds.edit {
            if (enabled) {
                it[healthWaterStartKey] = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            } else {
                it.remove(healthWaterStartKey)
            }
        }
    }

    /** Applies [mirroredHealthWater] to the stored diary, writing only when it changes something. */
    suspend fun mirrorHealthWater(records: List<ExternalWater>, from: Instant, to: Instant) {
        ds.edit { prefs ->
            // Checked again with the write: Delete All Data, or the switch turned off, may have
            // landed while Health Connect was being read.
            if (prefs[healthWaterStartKey] == null || prefs[Keys.HEALTH_CONNECT_ENABLED] != true ||
                prefs[Keys.WATER_TRACKING_ENABLED] != true
            ) return@edit
            val key = Keys.WATER_ENTRIES
            val decoded = decodeList(prefs[key], WaterEntry.serializer(), key.name)
            // An unreadable diary must not be replaced by other apps' water alone.
            if (decoded is PersistedListDecode.Corrupt) return@edit
            val before = decoded.itemsOrEmpty
            val removed = removedHealthWaterIds(prefs[healthWaterRemovedKey].orEmpty())
            val after = mirroredHealthWater(before, records, removed, from, to)
            if (after == before) return@edit
            preserveIfUnreadable(prefs, key, decoded)
            prefs[key] = json.encodeToString(ListSerializer(WaterEntry.serializer()), after)
        }
    }

    // -- Fasting tracking -----------------------------------------------
    val fastingTrackingEnabled: Flow<Boolean> = ds.data.map { it[Keys.FASTING_TRACKING_ENABLED] ?: false }
    suspend fun setFastingTrackingEnabled(v: Boolean) { ds.edit { it[Keys.FASTING_TRACKING_ENABLED] = v } }

    val walkRunQuickLogEnabled: Flow<Boolean> = ds.data.map { it[Keys.WALK_RUN_QUICK_LOG_ENABLED] ?: false }
    suspend fun setWalkRunQuickLogEnabled(v: Boolean) { ds.edit { it[Keys.WALK_RUN_QUICK_LOG_ENABLED] = v } }

    val workoutDockShortcuts: Flow<WorkoutDockShortcuts> = ds.data.map {
        WorkoutDockShortcuts.decode(it[Keys.WORKOUT_DOCK_SHORTCUTS])
    }

    suspend fun setWorkoutDockShortcut(slot: Int, action: WorkoutDockAction) {
        ds.edit { prefs ->
            val current = WorkoutDockShortcuts.decode(prefs[Keys.WORKOUT_DOCK_SHORTCUTS])
            prefs[Keys.WORKOUT_DOCK_SHORTCUTS] = current.assigning(slot, action).encode()
        }
    }

    val fastingDefaultGoalMinutes: Flow<Int> = ds.data.map {
        (it[Keys.FASTING_DEFAULT_GOAL_MINUTES] ?: 16 * 60).coerceIn(60, 7 * 24 * 60)
    }
    suspend fun setFastingDefaultGoalMinutes(v: Int) {
        ds.edit { it[Keys.FASTING_DEFAULT_GOAL_MINUTES] = v.coerceIn(60, 7 * 24 * 60) }
    }

    val fastingGoalNotificationEnabled: Flow<Boolean> = ds.data.map {
        it[Keys.FASTING_GOAL_NOTIFICATION_ENABLED] ?: true
    }
    suspend fun setFastingGoalNotificationEnabled(v: Boolean) {
        ds.edit { it[Keys.FASTING_GOAL_NOTIFICATION_ENABLED] = v }
    }

    val fastingSessions: Flow<List<FastingSession>> = jsonListFlow(Keys.FASTING_SESSIONS, FastingSession.serializer())

    suspend fun setFastingSessions(sessions: List<FastingSession>) {
        updateFastingSessions { sessions }
    }

    suspend fun updateFastingSessions(transform: (List<FastingSession>) -> List<FastingSession>): List<FastingSession> =
        updateJsonList(Keys.FASTING_SESSIONS, FastingSession.serializer(), transform)

    /// Last app version a "new update" notification was posted for — so it fires at most once per
    /// version even though the update check runs on every launch.
    val lastNotifiedUpdateVersion: Flow<String?> = ds.data.map { it[Keys.LAST_NOTIFIED_UPDATE_VERSION] }
    suspend fun setLastNotifiedUpdateVersion(v: String) { ds.edit { it[Keys.LAST_NOTIFIED_UPDATE_VERSION] = v } }

    // -- Health Connect ---------------------------------------------------
    override val healthConnectEnabled: Flow<Boolean> = ds.data.map { it[Keys.HEALTH_CONNECT_ENABLED] ?: false }
    suspend fun setHealthConnectEnabled(v: Boolean) { ds.edit { it[Keys.HEALTH_CONNECT_ENABLED] = v } }

    val healthPermissionsVersion: Flow<Int> = ds.data.map { it[Keys.HEALTH_TYPES_VERSION] ?: 0 }
    suspend fun setHealthPermissionsVersion(v: Int) { ds.edit { it[Keys.HEALTH_TYPES_VERSION] = v } }

    /// Opaque Health Connect changes token for incremental weight/body-fat read-sync.
    /// Null means "no sync yet" → the coordinator does a one-time historical backfill.
    val healthChangesToken: Flow<String?> = ds.data.map { it[Keys.HEALTH_CHANGES_TOKEN] }
    suspend fun setHealthChangesToken(v: String) { ds.edit { it[Keys.HEALTH_CHANGES_TOKEN] = v } }
    suspend fun clearHealthChangesToken() {
        ds.edit { it.remove(Keys.HEALTH_CHANGES_TOKEN); it.remove(Keys.HEALTH_CHANGES_TOKEN_TYPES) }
    }

    /// Which read types the current changes token was seeded for (e.g. {"weight","bodyfat"}).
    /// If a newly-granted read type isn't covered, the coordinator drops the token and
    /// re-backfills so the new metric's history is imported.
    val healthChangesTokenTypes: Flow<Set<String>> = ds.data.map {
        it[Keys.HEALTH_CHANGES_TOKEN_TYPES]?.split(",")?.filter { s -> s.isNotBlank() }?.toSet() ?: emptySet()
    }
    suspend fun setHealthChangesTokenTypes(types: Set<String>) {
        ds.edit { it[Keys.HEALTH_CHANGES_TOKEN_TYPES] = types.joinToString(",") }
    }

    /// One-shot flag for the food-log restore from Health Connect. Cleared with the
    /// rest of the store on Delete All Data / fresh install, which is exactly when
    /// the restore should be allowed to run again.
    val healthFoodRestoreDone: Flow<Boolean> = ds.data.map { it[Keys.HEALTH_FOOD_RESTORE_DONE] ?: false }
    suspend fun setHealthFoodRestoreDone(v: Boolean) { ds.edit { it[Keys.HEALTH_FOOD_RESTORE_DONE] = v } }

    /// Read-only copies of other apps' Health Connect exercise sessions (Workouts + Progress).
    /// Re-imported from Health Connect on a new device, so Drive backups skip them.
    override val importedHealthWorkouts: Flow<List<ImportedHealthWorkout>> =
        jsonListFlow(Keys.IMPORTED_HEALTH_WORKOUTS, ImportedHealthWorkout.serializer())

    override suspend fun updateImportedHealthWorkouts(
        transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>
    ) {
        updateJsonList(Keys.IMPORTED_HEALTH_WORKOUTS, ImportedHealthWorkout.serializer(), transform)
    }

    override suspend fun updateImportedHealthWorkoutsIfSyncEnabled(
        transform: (List<ImportedHealthWorkout>) -> List<ImportedHealthWorkout>
    ): Boolean {
        val key = Keys.IMPORTED_HEALTH_WORKOUTS
        val serializer = ImportedHealthWorkout.serializer()
        var applied = false
        ds.edit { prefs ->
            // Same transaction as the write: a wipe (Delete All Data) or the toggle turning
            // off while the import was reading Health Connect leaves the store as it is.
            if (prefs[Keys.HEALTH_CONNECT_ENABLED] != true) return@edit
            val decoded = decodeList(prefs[key], serializer, key.name)
            preserveIfUnreadable(prefs, key, decoded)
            prefs[key] = json.encodeToString(ListSerializer(serializer), transform(decoded.itemsOrEmpty))
            applied = true
        }
        return applied
    }

    /// Workouts copied from the person's COROS account (#878), and when they last were.
    /// Copied again on a new phone, so Drive backups skip them like the ones above.
    override val corosWorkouts: Flow<List<CorosWorkout>> = jsonListFlow(Keys.COROS_WORKOUTS, CorosWorkout.serializer())

    override suspend fun updateCorosWorkouts(transform: (List<CorosWorkout>) -> List<CorosWorkout>) {
        updateJsonList(Keys.COROS_WORKOUTS, CorosWorkout.serializer(), transform)
    }

    private fun corosSyncTimes(prefs: Preferences): CorosSyncTimes =
        prefs[Keys.COROS_SYNC_TIMES]?.let { runCatching { json.decodeFromString<CorosSyncTimes>(it) }.getOrNull() } ?: CorosSyncTimes()

    override val corosSyncTimes: Flow<CorosSyncTimes> = ds.data.map(::corosSyncTimes).distinctUntilChanged()

    override suspend fun updateCorosSyncTimes(transform: (CorosSyncTimes) -> CorosSyncTimes) {
        ds.edit { it[Keys.COROS_SYNC_TIMES] = json.encodeToString(CorosSyncTimes.serializer(), transform(corosSyncTimes(it))) }
    }

    /// Food entries whose Health Connect write was never confirmed, retried on the next
    /// foreground sync. Comma-joined UUIDs, matching [healthChangesTokenTypes] — UUIDs
    /// cannot contain a comma, so the encoding is unambiguous.
    override val pendingNutritionHealthWrites: Flow<Set<String>> = ds.data.map {
        it[Keys.PENDING_NUTRITION_HEALTH_WRITES]?.split(",")?.filter { s -> s.isNotBlank() }?.toSet()
            ?: emptySet()
    }
    override suspend fun updatePendingNutritionHealthWrites(transform: (Set<String>) -> Set<String>) {
        ds.edit { prefs ->
            val current = prefs[Keys.PENDING_NUTRITION_HEALTH_WRITES]
                ?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
            val next = transform(current)
            if (next != current) prefs[Keys.PENDING_NUTRITION_HEALTH_WRITES] = next.joinToString(",")
        }
    }

    val cloudBackupEnabled: Flow<Boolean> = ds.data.map { it[Keys.CLOUD_BACKUP_ENABLED] ?: false }
    suspend fun setCloudBackupEnabled(v: Boolean) { ds.edit { it[Keys.CLOUD_BACKUP_ENABLED] = v } }

    val cloudBackupLastAt: Flow<String?> = ds.data.map { it[Keys.CLOUD_BACKUP_LAST_AT] }
    suspend fun setCloudBackupLastAt(v: String?) {
        ds.edit {
            if (v == null) it.remove(Keys.CLOUD_BACKUP_LAST_AT) else it[Keys.CLOUD_BACKUP_LAST_AT] = v
        }
    }

    val cloudBackupLastHash: Flow<String?> = ds.data.map { it[Keys.CLOUD_BACKUP_LAST_HASH] }
    suspend fun setCloudBackupLastHash(v: String?) {
        ds.edit {
            if (v == null) it.remove(Keys.CLOUD_BACKUP_LAST_HASH) else it[Keys.CLOUD_BACKUP_LAST_HASH] = v
        }
    }

    val cloudBackupAccountEmail: Flow<String?> = ds.data.map { it[Keys.CLOUD_BACKUP_ACCOUNT_EMAIL] }
    suspend fun setCloudBackupAccountEmail(v: String?) {
        ds.edit {
            if (v == null) it.remove(Keys.CLOUD_BACKUP_ACCOUNT_EMAIL)
            else it[Keys.CLOUD_BACKUP_ACCOUNT_EMAIL] = v
        }
    }

    val cloudBackupFileId: Flow<String?> = ds.data.map { it[Keys.CLOUD_BACKUP_FILE_ID] }
    suspend fun setCloudBackupFileId(v: String?) {
        ds.edit {
            if (v == null) it.remove(Keys.CLOUD_BACKUP_FILE_ID) else it[Keys.CLOUD_BACKUP_FILE_ID] = v
        }
    }

    suspend fun snapshotCloudBackupValues(): Map<String, CloudBackupValue> {
        val prefs = ds.data.first()
        val out = linkedMapOf<String, CloudBackupValue>()
        for ((key, value) in prefs.asMap()) {
            if (key.name in CloudBackupPolicy.excludedKeys) continue
            when (value) {
                is Boolean -> out[key.name] = CloudBackupValue.bool(value)
                is Int -> out[key.name] = CloudBackupValue.int(value)
                is String -> out[key.name] = CloudBackupValue.string(value)
                is Set<*> -> out[key.name] = CloudBackupValue.stringSet(value.map { it.toString() })
            }
        }
        return out
    }

    suspend fun restoreCloudBackupValues(values: Map<String, CloudBackupValue>) {
        ds.edit { prefs ->
            // The scale and the water import set up on this phone are not part of a backup, and
            // a restore is no reason to make the user set them up again.
            val pairedScale = prefs[Keys.BLUETOOTH_SCALE_PAIRED]
            val kitchenScale = prefs[Keys.KITCHEN_SCALE]
            val healthWaterStart = prefs[healthWaterStartKey]
            val healthWaterRemoved = prefs[healthWaterRemovedKey]
            prefs.clear()
            pairedScale?.let { prefs[Keys.BLUETOOTH_SCALE_PAIRED] = it }
            kitchenScale?.let { prefs[Keys.KITCHEN_SCALE] = it }
            healthWaterStart?.let { prefs[healthWaterStartKey] = it }
            healthWaterRemoved?.let { prefs[healthWaterRemovedKey] = it }
            for ((name, value) in values) {
                if (name in CloudBackupPolicy.excludedKeys) continue
                when (value.t) {
                    "b" -> value.b?.let { prefs[booleanPreferencesKey(name)] = it }
                    "i" -> value.i?.let { prefs[intPreferencesKey(name)] = it }
                    "s" -> value.s?.let { prefs[stringPreferencesKey(name)] = it }
                    "ss" -> value.ss?.let {
                        prefs[stringSetPreferencesKey(name)] = it.toSet()
                    }
                }
            }
        }
    }

    val healthEnergyGoalsEnabled: Flow<Boolean> = ds.data.map { it[Keys.HEALTH_ENERGY_GOALS_ENABLED] ?: false }
    suspend fun setHealthEnergyGoalsEnabled(v: Boolean) { ds.edit { it[Keys.HEALTH_ENERGY_GOALS_ENABLED] = v } }

    val healthEnergyGoalsLastAutoRefreshDay: Flow<String?> = ds.data.map {
        it[Keys.HEALTH_ENERGY_GOALS_LAST_AUTO_REFRESH_DAY]
    }
    suspend fun setHealthEnergyGoalsLastAutoRefreshDay(v: String) {
        ds.edit { it[Keys.HEALTH_ENERGY_GOALS_LAST_AUTO_REFRESH_DAY] = v }
    }

    val reviewPromptedAfterFirstLog: Flow<Boolean> = ds.data.map { it[Keys.REVIEW_PROMPTED_AFTER_FIRST_LOG] ?: false }
    suspend fun setReviewPromptedAfterFirstLog(v: Boolean) { ds.edit { it[Keys.REVIEW_PROMPTED_AFTER_FIRST_LOG] = v } }

    val adaptiveGoalsEnabled: Flow<Boolean> = ds.data.map { it[Keys.ADAPTIVE_GOALS_ENABLED] ?: true }
    suspend fun setAdaptiveGoalsEnabled(v: Boolean) { ds.edit { it[Keys.ADAPTIVE_GOALS_ENABLED] = v } }

    val adaptiveGoalsLastCheckDay: Flow<String?> = ds.data.map {
        it[Keys.ADAPTIVE_GOALS_LAST_CHECK_DAY]
    }
    suspend fun setAdaptiveGoalsLastCheckDay(v: String) {
        ds.edit { it[Keys.ADAPTIVE_GOALS_LAST_CHECK_DAY] = v }
    }

    /** Commit only against the inputs we actually calculated with. Read custom nutrients
     * inside the same transaction so an edit during the request always wins. */
    suspend fun saveGoalPlan(
        profile: UserProfile, next: UserProfile, nutrients: OptionalNutrientGoals?,
        adaptive: Boolean, health: Boolean, energy: Boolean, checkDay: String?
    ): Boolean {
        var saved = false
        ds.edit { prefs ->
            if (decodeProfile(prefs[Keys.USER_PROFILE]) != profile ||
                (prefs[Keys.ADAPTIVE_GOALS_ENABLED] ?: true) != adaptive ||
                (prefs[Keys.HEALTH_CONNECT_ENABLED] ?: false) != health ||
                (prefs[Keys.HEALTH_ENERGY_GOALS_ENABLED] ?: false) != energy
            ) return@edit
            val current = readNutrients(prefs)
            if (adaptive && prefs[Keys.ADAPTIVE_GOALS_PREVIOUS_TARGETS] == null) {
                val snapshot = HealthEnergyGoalTargetSnapshot(
                    planMaintenance = profile.planMaintenance,
                    planMaintenanceFromLogs = profile.planMaintenanceFromLogs, nutrients = current,
                    customCalories = profile.customCalories, customProtein = profile.customProtein,
                    customFat = profile.customFat, customCarbs = profile.customCarbs,
                    autoBalanceMacro = profile.autoBalanceMacro
                )
                prefs[Keys.ADAPTIVE_GOALS_PREVIOUS_TARGETS] =
                    json.encodeToString(HealthEnergyGoalTargetSnapshot.serializer(), snapshot)
            }
            if (nutrients != null) writeNutrients(prefs, current.applying(nutrients))
            next.planMaintenance?.let { recordPlanMaintenance(prefs, it) }
            prefs[Keys.USER_PROFILE] = json.encodeToString(UserProfile.serializer(), next)
            prefs[Keys.LAST_RECALC_GOAL_SIGNATURE] = next.goalInputSignature
            if (checkDay != null) prefs[Keys.ADAPTIVE_GOALS_LAST_CHECK_DAY] = checkDay
            saved = true
        }
        return saved
    }

    suspend fun restoreAdaptiveGoalPreviousTargets(profile: UserProfile): UserProfile {
        val snapshot = ds.data.first()[Keys.ADAPTIVE_GOALS_PREVIOUS_TARGETS]
            ?.let { runCatching { json.decodeFromString<HealthEnergyGoalTargetSnapshot>(it) }.getOrNull() }
            ?: return profile
        snapshot.nutrients?.let { previous ->
            ds.edit { writeNutrients(it, readNutrients(it).applying(previous)) }
        }
        return profile.copy(
            planMaintenance = snapshot.planMaintenance,
            planMaintenanceFromLogs = snapshot.planMaintenanceFromLogs,
            customCalories = snapshot.customCalories,
            customProtein = snapshot.customProtein,
            customFat = snapshot.customFat,
            customCarbs = snapshot.customCarbs,
            autoBalanceMacro = snapshot.autoBalanceMacro
        )
    }

    suspend fun clearAdaptiveGoalPreviousTargets() {
        ds.edit { it.remove(Keys.ADAPTIVE_GOALS_PREVIOUS_TARGETS) }
    }

    suspend fun saveHealthEnergyGoalPreviousTargetsIfNeeded(profile: UserProfile) {
        ds.edit { prefs ->
            if (prefs[Keys.HEALTH_ENERGY_GOALS_PREVIOUS_TARGETS] != null) return@edit
            val snapshot = HealthEnergyGoalTargetSnapshot(
                customCalories = profile.customCalories,
                customProtein = profile.customProtein,
                customFat = profile.customFat,
                customCarbs = profile.customCarbs,
                autoBalanceMacro = profile.autoBalanceMacro
            )
            prefs[Keys.HEALTH_ENERGY_GOALS_PREVIOUS_TARGETS] =
                json.encodeToString(HealthEnergyGoalTargetSnapshot.serializer(), snapshot)
        }
    }

    suspend fun restoreHealthEnergyGoalPreviousTargets(profile: UserProfile): UserProfile {
        val snapshot = ds.data.first()[Keys.HEALTH_ENERGY_GOALS_PREVIOUS_TARGETS]
            ?.let { runCatching { json.decodeFromString<HealthEnergyGoalTargetSnapshot>(it) }.getOrNull() }
        return if (snapshot == null) {
            profile.copy(
                customCalories = null,
                customProtein = null,
                customFat = null,
                customCarbs = null,
                autoBalanceMacro = null
            )
        } else {
            profile.copy(
                customCalories = snapshot.customCalories,
                customProtein = snapshot.customProtein,
                customFat = snapshot.customFat,
                customCarbs = snapshot.customCarbs,
                autoBalanceMacro = snapshot.autoBalanceMacro
            )
        }
    }

    suspend fun clearHealthEnergyGoalPreviousTargets() {
        ds.edit { it.remove(Keys.HEALTH_ENERGY_GOALS_PREVIOUS_TARGETS) }
    }

    // -- Units ------------------------------------------------------------
    val useMetric: Flow<Boolean> = ds.data.map { it[Keys.USE_METRIC] ?: true }
    suspend fun setUseMetric(v: Boolean) { ds.edit { it[Keys.USE_METRIC] = v } }

    /** "cm" | "ftin". Falls back to the legacy useMetric flag when unset. */
    val heightUnit: Flow<String> = ds.data.map {
        it[Keys.HEIGHT_UNIT] ?: (if (it[Keys.USE_METRIC] ?: true) "cm" else "ftin")
    }
    suspend fun setHeightUnit(v: String) { ds.edit { it[Keys.HEIGHT_UNIT] = v } }

    /** "kg" | "lbs". Falls back to the legacy useMetric flag when unset. */
    val weightUnit: Flow<String> = ds.data.map {
        it[Keys.WEIGHT_UNIT] ?: (if (it[Keys.USE_METRIC] ?: true) "kg" else "lbs")
    }
    suspend fun setWeightUnit(v: String) { ds.edit { it[Keys.WEIGHT_UNIT] = v } }

    /** Units for someone new. Does nothing once units were chosen or onboarding was finished. */
    suspend fun setInitialUnits(metric: Boolean) {
        ds.edit {
            val chosen = it[Keys.USE_METRIC] != null || it[Keys.HEIGHT_UNIT] != null || it[Keys.WEIGHT_UNIT] != null
            if (chosen || it[Keys.ONBOARDING_COMPLETED] == true) return@edit
            it[Keys.HEIGHT_UNIT] = if (metric) "cm" else "ftin"
            it[Keys.WEIGHT_UNIT] = if (metric) "kg" else "lbs"
        }
    }

    val preferGramsByDefault: Flow<Boolean> = ds.data.map { it[Keys.PREFER_GRAMS_BY_DEFAULT] ?: false }
    suspend fun setPreferGramsByDefault(v: Boolean) { ds.edit { it[Keys.PREFER_GRAMS_BY_DEFAULT] = v } }

    /** Barcode Product information block (#427). Mirrors iOS @AppStorage("productInfoShown"); on by default. */
    val productInfoShown: Flow<Boolean> = ds.data.map { it[Keys.PRODUCT_INFO_SHOWN] ?: true }
    suspend fun setProductInfoShown(v: Boolean) { ds.edit { it[Keys.PRODUCT_INFO_SHOWN] = v } }

    /** Product information fields the user hid; mirrors iOS "productInfoHiddenFields" (comma-separated keys). */
    val productInfoHiddenFields: Flow<Set<ProductInfoField>> = ds.data.map {
        ProductInfoField.hiddenFromStorage(it[Keys.PRODUCT_INFO_HIDDEN_FIELDS])
    }
    suspend fun setProductInfoFieldHidden(field: ProductInfoField, hidden: Boolean) {
        ds.edit {
            val current = ProductInfoField.hiddenFromStorage(it[Keys.PRODUCT_INFO_HIDDEN_FIELDS])
            it[Keys.PRODUCT_INFO_HIDDEN_FIELDS] = ProductInfoField.storageValue(
                if (hidden) current + field else current - field
            )
        }
    }

    val saveMealPhotosToGallery: Flow<Boolean> = ds.data.map { it[Keys.SAVE_MEAL_PHOTOS_TO_GALLERY] ?: false }
    suspend fun setSaveMealPhotosToGallery(v: Boolean) { ds.edit { it[Keys.SAVE_MEAL_PHOTOS_TO_GALLERY] = v } }

    /** Off by default: the food camera in Photo mode also opens the barcode lookup on a product barcode. */
    val autoDetectBarcodes: Flow<Boolean> = ds.data.map(::readAutoDetectBarcodes)
    suspend fun setAutoDetectBarcodes(v: Boolean) { ds.edit { it[Keys.AUTO_DETECT_BARCODES] = v } }

    /** Emojis for barcode and manual foods (#859). Mirrors iOS "automaticFoodEmojis"; on by default. */
    val automaticFoodEmojis: Flow<Boolean> = ds.data.map { it[Keys.AUTOMATIC_FOOD_EMOJIS] ?: true }
    suspend fun setAutomaticFoodEmojis(v: Boolean) { ds.edit { it[Keys.AUTOMATIC_FOOD_EMOJIS] = v } }

    val foodCameraFlashMode = ds.data.map(::readFoodCameraFlashMode).distinctUntilChanged()
    suspend fun setFoodCameraFlashMode(mode: CameraFlashMode) {
        ds.edit { it[Keys.FOOD_CAMERA_FLASH_MODE] = mode.name }
    }

    /** The one-time tip about Barcode in the food camera has been dismissed. */
    val fudCameraBarcodeTipSeen: Flow<Boolean> = ds.data.map(::readFudCameraBarcodeTipSeen)
    suspend fun setFudCameraBarcodeTipSeen() { ds.edit { it[Keys.FUD_CAMERA_BARCODE_TIP_SEEN] = true } }

    /** "system" | "light" | "dark". Mirrors iOS @AppStorage("appearanceMode"). */
    val appearanceMode: Flow<String> = ds.data.map { it[Keys.APPEARANCE_MODE] ?: "system" }
    val hapticsEnabled: Flow<Boolean> = ds.data.map { it[Keys.HAPTICS_ENABLED] ?: true }
    suspend fun setHapticsEnabled(enabled: Boolean) { ds.edit { it[Keys.HAPTICS_ENABLED] = enabled } }
    suspend fun setAppearanceMode(v: String) { ds.edit { it[Keys.APPEARANCE_MODE] = v } }

    /** Mirrors iOS @AppStorage("appThemeColor"). */
    val appThemeColor: Flow<String> = ds.data.map { it[Keys.APP_THEME_COLOR] ?: AppThemeColor.DEFAULT_KEY }
    suspend fun setAppThemeColor(v: String) { ds.edit { it[Keys.APP_THEME_COLOR] = v } }

    /** false = Sunday, true = Monday (default). Mirrors iOS @AppStorage("weekStartsOnMonday"). */
    val weekStartsOnMonday: Flow<Boolean> = ds.data.map { it[Keys.WEEK_STARTS_MONDAY] ?: true }
    suspend fun setWeekStartsOnMonday(v: Boolean) { ds.edit { it[Keys.WEEK_STARTS_MONDAY] = v } }

    /** kcal (default) or kJ for display and calorie input; stored values stay kcal. Mirrors iOS "energyUnit". */
    val energyUnit: Flow<EnergyUnit> = ds.data.map { EnergyUnit.fromStorage(it[Keys.ENERGY_UNIT]) }
    suspend fun setEnergyUnit(v: EnergyUnit) { ds.edit { it[Keys.ENERGY_UNIT] = v.storageValue } }

    /** What Home counts the deficit from. Mirrors iOS "homeDeficitSource". */
    val homeDeficitSource: Flow<HomeDeficitSource> = ds.data.map { HomeDeficitSource.fromStorage(it[Keys.HOME_DEFICIT_SOURCE]) }
    suspend fun setHomeDeficitSource(v: HomeDeficitSource) { ds.edit { it[Keys.HOME_DEFICIT_SOURCE] = v.storageValue } }

    /** Null until chosen, so the first meal share asks once. Mirrors iOS "mealShareLinkStyle". */
    val mealShareLinkStyle: Flow<MealShareLinkStyle?> = ds.data.map { MealShareLinkStyle.fromStorage(it[Keys.MEAL_SHARE_LINK_STYLE]) }
    suspend fun setMealShareLinkStyle(v: MealShareLinkStyle) { ds.edit { it[Keys.MEAL_SHARE_LINK_STYLE] = v.storageValue } }

    val quickAction1: Flow<QuickAction> = quickAction(Keys.QUICK_ACTION_1, QuickAction.Defaults[0])
    val quickAction2: Flow<QuickAction> = quickAction(Keys.QUICK_ACTION_2, QuickAction.Defaults[1])
    val quickAction3: Flow<QuickAction> = quickAction(Keys.QUICK_ACTION_3, QuickAction.Defaults[2])

    private fun quickAction(key: Preferences.Key<String>, fallback: QuickAction): Flow<QuickAction> =
        ds.data.map { QuickAction.fromStorage(it[key], fallback) }

    suspend fun setQuickAction(slot: Int, action: QuickAction) {
        val key = when (slot) {
            0 -> Keys.QUICK_ACTION_1
            1 -> Keys.QUICK_ACTION_2
            2 -> Keys.QUICK_ACTION_3
            else -> return
        }
        ds.edit { it[key] = action.name }
    }

    val addMenuConfig: Flow<AddMenuConfig> = ds.data.map { prefs ->
        AddMenuConfig.decode(prefs[Keys.ADD_MENU_CONFIG])
    }

    suspend fun setAddMenuConfig(config: AddMenuConfig) {
        ds.edit { it[Keys.ADD_MENU_CONFIG] = AddMenuConfig.encode(config) }
    }

    val homeFoodShortcuts: Flow<HomeFoodShortcuts> = ds.data.map {
        HomeFoodShortcuts.decode(it[Keys.HOME_FOOD_SHORTCUTS])
    }

    suspend fun setHomeFoodShortcut(slot: Int, method: FoodLogMethod?) {
        ds.edit { prefs ->
            val current = HomeFoodShortcuts.decode(prefs[Keys.HOME_FOOD_SHORTCUTS])
            prefs[Keys.HOME_FOOD_SHORTCUTS] = current.assigning(slot, method).encode()
        }
    }

    val hiddenTabs: Flow<Set<String>> = ds.data.map { TabBarSettings.decode(it[Keys.HIDDEN_TABS]) }

    /** Shows or hides one tab, reading the other tabs' state inside the same edit. */
    suspend fun setTabHidden(route: String, hidden: Boolean) {
        ds.edit { it[Keys.HIDDEN_TABS] = TabBarSettings.withTabHidden(it[Keys.HIDDEN_TABS], route, hidden) }
    }

    suspend fun resetAddMenuConfig() {
        ds.edit { it.remove(Keys.ADD_MENU_CONFIG) }
    }

    // -- Workout diary ---------------------------------------------------
    override val workoutState: Flow<WorkoutPersistedState> = ds.data.map { it[Keys.WORKOUT_STATE] }.distinctUntilChanged().map { raw ->
        raw?.let(::decodedWorkoutState)?.sanitized() ?: WorkoutPersistedState()
    }.flowOn(Dispatchers.Default)

    /** The stored workout history, or null when it can't be read; see [DecodedWorkoutState]. */
    private fun decodedWorkoutState(raw: String): WorkoutPersistedState? = DecodedWorkoutState.getOrDecode(raw) {
        runCatching { json.decodeFromString<WorkoutPersistedState>(raw) }.getOrNull()
    }

    override suspend fun setWorkoutState(state: WorkoutPersistedState) {
        ds.edit {
            val stored = it[Keys.WORKOUT_STATE]
            if (stored != null && decodedWorkoutState(stored) == null) preserveRaw(it, Keys.WORKOUT_STATE, stored)
            it[Keys.WORKOUT_STATE] = json.encodeToString(
                WorkoutPersistedState.serializer(),
                state.sanitized()
            )
        }
    }

    override suspend fun clearWorkoutState() {
        ds.edit { it.remove(Keys.WORKOUT_STATE) }
    }

    val mealSchedule: Flow<MealSchedule> = ds.data.map { prefs ->
        MealSchedule(
            breakfastStartMinutes = prefs[Keys.MEAL_BREAKFAST_START] ?: MealSchedule.DEFAULT_BREAKFAST_START,
            lunchStartMinutes = prefs[Keys.MEAL_LUNCH_START] ?: MealSchedule.DEFAULT_LUNCH_START,
            dinnerStartMinutes = prefs[Keys.MEAL_DINNER_START] ?: MealSchedule.DEFAULT_DINNER_START,
            snackStartMinutes = prefs[Keys.MEAL_SNACK_START] ?: MealSchedule.DEFAULT_SNACK_START
        ).validatedOrDefault()
    }

    /** Day Starts At (#860), in minutes after midnight. Mirrors iOS "dayStartMinutes". */
    val dayStartMinutes: Flow<Int> = ds.data.map { DiaryDay.checked(it[Keys.DAY_START] ?: 0) }.distinctUntilChanged()
    suspend fun setDayStartMinutes(minutes: Int) { ds.edit { it[Keys.DAY_START] = DiaryDay.checked(minutes) } }

    suspend fun setMealSchedule(schedule: MealSchedule) {
        val validated = schedule.validatedOrDefault()
        ds.edit {
            it[Keys.MEAL_BREAKFAST_START] = validated.breakfastStartMinutes
            it[Keys.MEAL_LUNCH_START] = validated.lunchStartMinutes
            it[Keys.MEAL_DINNER_START] = validated.dinnerStartMinutes
            it[Keys.MEAL_SNACK_START] = validated.snackStartMinutes
        }
    }

    /** "RECENTS" | "FREQUENT" | "FAVORITES". Mirrors iOS @AppStorage("lastRecentsSegment"). */
    val lastSavedMealsSegment: Flow<String> = ds.data.map { it[Keys.LAST_SAVED_MEALS_SEGMENT] ?: "RECENTS" }
    suspend fun setLastSavedMealsSegment(v: String) { ds.edit { it[Keys.LAST_SAVED_MEALS_SEGMENT] = v } }

    /** "standard" | "latestMealsFirst". Mirrors iOS @AppStorage("foodLogSortOrder"). */
    val foodLogSortOrder: Flow<String> = ds.data.map { it[Keys.FOOD_LOG_SORT_ORDER] ?: "standard" }
    suspend fun setFoodLogSortOrder(v: String) { ds.edit { it[Keys.FOOD_LOG_SORT_ORDER] = v } }

    /** Comma-separated [HomeTopNutrient.storageKey] values for the three home nutrient cards. */
    val homeTopNutrients: Flow<String> = ds.data.map {
        it[Keys.HOME_TOP_NUTRIENTS] ?: HomeTopNutrient.DefaultStorageValue
    }
    suspend fun setHomeTopNutrients(v: String) {
        ds.edit { it[Keys.HOME_TOP_NUTRIENTS] = v }
    }

    /** Comma-separated [HomeTopNutrient.storageKey] values for the Nutrients widget. */
    val widgetNutrients: Flow<List<HomeTopNutrient>> = ds.data.map {
        HomeTopNutrient.widgetFromStorage(it[Keys.WIDGET_NUTRIENTS])
    }
    suspend fun setWidgetNutrients(selection: List<HomeTopNutrient>) {
        ds.edit { it[Keys.WIDGET_NUTRIENTS] = HomeTopNutrient.widgetToStorage(selection) }
    }

    /** Colours of single nutrients; the others have the theme colour. Mirrors iOS "nutrientColors". */
    val nutrientColors: Flow<NutrientColors> = ds.data
        .map { it[Keys.NUTRIENT_COLORS] }
        .distinctUntilChanged()
        .map(NutrientColors::fromStorage)
    suspend fun updateNutrientColors(change: (NutrientColors) -> NutrientColors) {
        ds.edit { it[Keys.NUTRIENT_COLORS] = change(NutrientColors.fromStorage(it[Keys.NUTRIENT_COLORS])).toStorage() }
    }

    /** Opt-in essential amino acid estimates in AI food analyses (#491). Mirrors iOS "aminoAcidEstimatesEnabled"; off by default. */
    val aminoAcidEstimatesEnabled: Flow<Boolean> = ds.data.map { it[Keys.AMINO_ACID_ESTIMATES_ENABLED] ?: false }
    suspend fun setAminoAcidEstimatesEnabled(v: Boolean) { ds.edit { it[Keys.AMINO_ACID_ESTIMATES_ENABLED] = v } }

    /**
     * Opt-in: replace AI calorie and macro estimates with bundled USDA FoodData Central values
     * when the model names a matching generic food (#762). Mirrors iOS "usdaReferenceValuesEnabled"; off by default.
     */
    val usdaReferenceValuesEnabled: Flow<Boolean> = ds.data.map { it[Keys.USDA_REFERENCE_VALUES_ENABLED] ?: false }
    suspend fun setUsdaReferenceValuesEnabled(v: Boolean) { ds.edit { it[Keys.USDA_REFERENCE_VALUES_ENABLED] = v } }

    /** Goals for nutrients outside the calorie/protein/carb/fat calculator. */
    val optionalNutrientGoals: Flow<OptionalNutrientGoals> = ds.data.map { readNutrients(it) }
    private fun readNutrients(prefs: Preferences): OptionalNutrientGoals =
        prefs[Keys.OPTIONAL_NUTRIENT_GOALS]?.let {
            runCatching { json.decodeFromString<OptionalNutrientGoals>(it) }.getOrNull()
        } ?: OptionalNutrientGoals.Default
    private fun writeNutrients(prefs: MutablePreferences, goals: OptionalNutrientGoals) {
        preserveIfUndecodable(prefs, Keys.OPTIONAL_NUTRIENT_GOALS, OptionalNutrientGoals.serializer())
        prefs[Keys.OPTIONAL_NUTRIENT_GOALS] = json.encodeToString(OptionalNutrientGoals.serializer(), goals)
    }
    suspend fun setOptionalNutrientGoals(goals: OptionalNutrientGoals) {
        ds.edit { writeNutrients(it, goals) }
    }

    private val hideVoiceShortcutKey = booleanPreferencesKey("hideVoiceShortcut")
    private val hideBarcodePhotoKey = booleanPreferencesKey("hideBarcodePhoto")
    val hideVoiceShortcut: Flow<Boolean> = ds.data.map { it[hideVoiceShortcutKey] ?: false }
    val hideBarcodePhoto: Flow<Boolean> = ds.data.map { it[hideBarcodePhotoKey] ?: false }
    suspend fun setHideVoiceShortcut(hidden: Boolean) { ds.edit { it[hideVoiceShortcutKey] = hidden } }
    suspend fun setHideBarcodePhoto(hidden: Boolean) { ds.edit { it[hideBarcodePhotoKey] = hidden } }

    // Progress health insights (#817, #820); see HealthInsightsSettings.
    val showHealthAge: Flow<Boolean> = ds.data.map(HealthInsightsSettings::showHealthAge)
    val showDietQualityScore: Flow<Boolean> = ds.data.map(HealthInsightsSettings::showDietQualityScore)
    suspend fun setShowHealthAge(v: Boolean) { ds.edit { it[HealthInsightsSettings.showHealthAgeKey] = v } }
    suspend fun setShowDietQualityScore(v: Boolean) { ds.edit { it[HealthInsightsSettings.showDietQualityScoreKey] = v } }

    // -- AI Provider selection --------------------------------------------
    private val calorieFloorKey = intPreferencesKey("displayCalorieFloor")
    private val calorieCeilingKey = intPreferencesKey("displayCalorieCeiling")
    val calorieDisplayRange: Flow<Pair<Int, Int>> = ds.data.map {
        (it[calorieFloorKey] ?: 0) to (it[calorieCeilingKey] ?: 0)
    }

    suspend fun setCalorieDisplayRange(floor: Int, ceiling: Int) {
        require(floor in 0..99_999 && ceiling in 0..99_999 && (floor == 0 || ceiling == 0 || floor <= ceiling))
        ds.edit { it[calorieFloorKey] = floor; it[calorieCeilingKey] = ceiling }
    }

    val selectedAIProvider: Flow<AIProvider> = ds.data.map {
        val raw = it[Keys.SELECTED_AI_PROVIDER]
        executableAIProviderOrDefault(
            AIProvider.visionProviders.firstOrNull { p -> p.name == raw },
            isLocalModelExecutable
        )
    }
    suspend fun setSelectedAIProvider(p: AIProvider) {
        val resolved = executableAIProviderOrDefault(
            p.takeIf { it.supportsVision },
            isLocalModelExecutable
        )
        ds.edit { it[Keys.SELECTED_AI_PROVIDER] = resolved.name }
    }

    val selectedAIModel: Flow<String?> = ds.data.map {
        executableAIModelOrDefault(
            storedAIProvider(it[Keys.SELECTED_AI_PROVIDER]),
            it[Keys.SELECTED_AI_MODEL],
            isLocalModelExecutable,
            AIProvider.GEMINI.defaultModel
        )
    }
    suspend fun setSelectedAIModel(model: String) {
        ds.edit {
            val normalized = model
            it[Keys.SELECTED_AI_MODEL] = normalized
            if (it[Keys.SELECTED_AI_PROVIDER] == AIProvider.CUSTOM_OPENAI.name) {
                it[Keys.LAST_PRIMARY_CUSTOM_MODEL] = normalized
            }
        }
    }

    /** Settings switches both values together so analysis never sees a mismatched provider/model. */
    suspend fun switchPrimaryAIProvider(provider: AIProvider): String {
        val resolved = executableAIProviderOrDefault(provider.takeIf { it.supportsVision }, isLocalModelExecutable)
        val updated = ds.edit { prefs ->
            if (prefs[Keys.SELECTED_AI_PROVIDER] == AIProvider.CUSTOM_OPENAI.name) {
                prefs[Keys.SELECTED_AI_MODEL]?.let { prefs[Keys.LAST_PRIMARY_CUSTOM_MODEL] = it }
            }
            prefs[Keys.SELECTED_AI_PROVIDER] = resolved.name
            prefs[Keys.SELECTED_AI_MODEL] = if (resolved == AIProvider.CUSTOM_OPENAI) {
                prefs[Keys.LAST_PRIMARY_CUSTOM_MODEL] ?: resolved.defaultModel
            } else {
                resolved.defaultModel
            }
        }
        return updated[Keys.SELECTED_AI_MODEL] ?: resolved.defaultModel
    }

    /** The models chosen for the user's own keys, with their backups. */
    val aiModelSettings: Flow<AiModelSettings> =
        ds.data.map { AiModelSettings.read(it, isLocalModelExecutable) }.distinctUntilChanged()

    /** Saves the provider, model and server of a primary together. */
    suspend fun savePrimaryModel(group: AiModelGroup, choice: ModelChoice, server: String) {
        require(choice.provider.localModelId?.let(isLocalModelExecutable) != false)
        ds.edit { AiModelSettings.savePrimary(it, group, choice, server) }
    }

    suspend fun saveAiBackups(group: AiModelGroup, shown: List<AiBackup>) {
        ds.edit { AiModelSettings.saveShownBackups(it, group, shown) }
    }

    suspend fun setTextUsesPhotoModels(same: Boolean) {
        ds.edit { AiModelSettings.setTextUsesPhotoModels(it, same) }
    }

    /** Runs at launch and after a restore; see [AiModelSettings.moveBackupsToLists]. */
    suspend fun moveAiBackupsToLists() {
        ds.edit { AiModelSettings.moveBackupsToLists(it, isLocalModelExecutable) }
    }

    /** Before an on-device model is deleted: a primary that uses it goes back to Gemini, its backups go. */
    suspend fun forgetLocalModel(id: LocalModelId) {
        ds.edit { prefs ->
            if (storedAIProvider(prefs[Keys.SELECTED_AI_PROVIDER])?.localModelId == id) {
                prefs[Keys.SELECTED_AI_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.SELECTED_AI_MODEL] = AIProvider.GEMINI.defaultModel
            }
            if (storedAIProvider(prefs[Keys.SELECTED_TEXT_AI_PROVIDER])?.localModelId == id) {
                prefs[Keys.SELECTED_TEXT_AI_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.SELECTED_TEXT_AI_MODEL] = AIProvider.GEMINI.defaultTextModel
            }
            AiModelSettings.changeBackups(prefs) { _, provider, backup -> backup.takeIf { provider.localModelId != id } }
        }
    }

    /** Whether [provider] can run here: always for a remote one, once downloaded for an on-device one. */
    fun runsHere(provider: AIProvider): Boolean = provider.localModelId?.let(isLocalModelExecutable) != false

    /** Upgrades saved choices of removed AI models, including the backups. */
    suspend fun migrateAIModelSelections() {
        ds.edit { prefs ->
            if ((prefs[Keys.GEMINI_MODEL_MIGRATION_VERSION] ?: 0) < 1) {
                val primaryProvider = storedAIProvider(
                    prefs[Keys.SELECTED_AI_PROVIDER]
                ) ?: AIProvider.GEMINI
                if (primaryProvider == AIProvider.GEMINI) {
                    AIProvider.upgradedLegacyGeminiModel(prefs[Keys.SELECTED_AI_MODEL])?.let {
                        prefs[Keys.SELECTED_AI_MODEL] = it
                    }
                }

                val fallbackProvider = storedAIProvider(prefs[Keys.FALLBACK_PROVIDER])
                if (fallbackProvider == AIProvider.GEMINI) {
                    AIProvider.upgradedLegacyGeminiModel(prefs[Keys.FALLBACK_MODEL])?.let {
                        prefs[Keys.FALLBACK_MODEL] = it
                    }
                }

                // Prevent a later manual choice of a supported older model from
                // being overwritten on every app launch.
                prefs[Keys.GEMINI_MODEL_MIGRATION_VERSION] = 1
            }

            applyAIModelReplacements(prefs)
        }
    }

    /**
     * One-time v7 migration. Existing users who still use Native STT move to the
     * first-party speech provider matching Primary AI. Explicit cloud choices are
     * preserved. Incomplete onboarding is intentionally left unmarked so its final
     * step can establish the new-user default.
     */
    suspend fun migrateMatchingSpeechProviderIfNeeded() {
        ds.edit { prefs -> applyMatchingSpeechProviderMigration(prefs) }
    }

    /**
     * Removes persisted local routes whose verified artifact cannot execute on this device.
     * Provider flows apply the same guard synchronously, so no caller can observe a stale local
     * route while this small DataStore edit is still starting on a cold launch.
     */
    suspend fun reconcileLocalModelSelections() {
        fun aiUnavailable(raw: String?) =
            storedAIProvider(raw)?.localModelId?.let { !isLocalModelExecutable(it) } == true
        fun speechUnavailable(raw: String?) =
            storedSpeechProvider(raw)?.localModelId?.let { !isLocalModelExecutable(it) } == true
        ds.edit { prefs ->
            if (aiUnavailable(prefs[Keys.SELECTED_AI_PROVIDER])) {
                prefs[Keys.SELECTED_AI_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.SELECTED_AI_MODEL] = AIProvider.GEMINI.defaultModel
            }
            if (aiUnavailable(prefs[Keys.SELECTED_TEXT_AI_PROVIDER])) {
                prefs[Keys.SELECTED_TEXT_AI_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.SELECTED_TEXT_AI_MODEL] = AIProvider.GEMINI.defaultTextModel
            }
            if (aiUnavailable(prefs[Keys.FALLBACK_PROVIDER])) {
                prefs[Keys.FALLBACK_ENABLED] = false
                prefs[Keys.FALLBACK_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.FALLBACK_MODEL] = AIProvider.GEMINI.defaultModel
            }
            if (aiUnavailable(prefs[Keys.TEXT_FALLBACK_PROVIDER])) {
                prefs[Keys.TEXT_FALLBACK_ENABLED] = false
                prefs[Keys.TEXT_FALLBACK_PROVIDER] = AIProvider.GEMINI.name
                prefs[Keys.TEXT_FALLBACK_MODEL] = AIProvider.GEMINI.defaultTextModel
            }
            if (speechUnavailable(prefs[Keys.SELECTED_SPEECH_PROVIDER])) {
                prefs[Keys.SELECTED_SPEECH_PROVIDER] = SpeechProvider.NATIVE.name
            }
            if (speechUnavailable(prefs[Keys.SPEECH_FALLBACK_PROVIDER])) {
                prefs[Keys.SPEECH_FALLBACK_ENABLED] = false
                prefs[Keys.SPEECH_FALLBACK_PROVIDER] = SpeechProvider.GROQ.name
            }
        }
    }

    /**
     * New-user default applied exactly once when onboarding completes. With no AI provider of
     * the user's own (they start on the free hosted scans, with no key for a remote speech
     * provider), it is the phone's own recognizer. Either way the matching migration is
     * marked done, so it never moves the choice afterwards.
     */
    suspend fun setInitialSpeechProviderForAIProvider(provider: AIProvider?) {
        ds.edit { prefs -> applyInitialSpeechProvider(provider, prefs) }
    }

    fun customBaseUrl(provider: AIProvider): Flow<String?> = ds.data.map {
        it[stringPreferencesKey(CUSTOM_BASE_URL_PREFIX + provider.name)]
    }

    suspend fun setCustomBaseUrl(provider: AIProvider, url: String?) {
        val key = stringPreferencesKey(CUSTOM_BASE_URL_PREFIX + provider.name)
        ds.edit {
            if (url.isNullOrEmpty()) it.remove(key) else it[key] = url
        }
    }

    val openRouterReasoningEffort: Flow<OpenRouterReasoningEffort> = ds.data.map {
        OpenRouterReasoningEffort.fromValue(it[Keys.OPENROUTER_REASONING_EFFORT])
    }
    suspend fun setOpenRouterReasoningEffort(value: OpenRouterReasoningEffort) {
        ds.edit { it[Keys.OPENROUTER_REASONING_EFFORT] = value.value }
    }

    /** AI output-token cap sent with every request; raise it for local models whose replies get
     *  truncated. */
    val maxResponseTokens: Flow<Int> = ds.data.map { it[Keys.MAX_RESPONSE_TOKENS] ?: DEFAULT_MAX_RESPONSE_TOKENS }
    suspend fun setMaxResponseTokens(v: Int) { ds.edit { it[Keys.MAX_RESPONSE_TOKENS] = v.coerceAtLeast(1) } }

    /** Timeout for local/custom AI endpoints. Cloud providers retain the standard client timeout. */
    val aiRequestTimeoutSeconds: Flow<Int> = ds.data.map {
        AIProvider.normalizedRequestTimeoutSeconds(
            it[Keys.AI_REQUEST_TIMEOUT_SECONDS] ?: AIProvider.DEFAULT_REQUEST_TIMEOUT_SECONDS
        )
    }
    suspend fun setAiRequestTimeoutSeconds(value: Int) {
        ds.edit {
            it[Keys.AI_REQUEST_TIMEOUT_SECONDS] = AIProvider.normalizedRequestTimeoutSeconds(value)
        }
    }

    private val geminiTimeoutKey = intPreferencesKey("byokGeminiRequestTimeoutSeconds")
    val geminiTimeoutSeconds: Flow<Int> = ds.data.map { it[geminiTimeoutKey] ?: 0 }
    suspend fun setGeminiTimeoutSeconds(seconds: Int) {
        require(seconds == 0 || seconds in 120..600)
        ds.edit { it[geminiTimeoutKey] = seconds }
    }

    // -- Local AI analysis duration history -------------------------------
    //
    // How long an analysis usually takes is measured on this device only: the
    // durations are not part of Fud AI's cloud backup and no analytics are involved.
    // The history powers the optional "usually takes about N s" hint, which is hidden
    // until enough samples exist (see AnalysisDurationEstimate).
    private val analysisDurations: Flow<Map<String, List<Long>>> = ds.data.map { prefs ->
        AnalysisDurationEstimate.readDurations(prefs[Keys.AI_ANALYSIS_DURATIONS])
    }

    /**
     * The usual duration of a provider/model combination, or null when unknown.
     *
     * Reading the optional estimate is best-effort: an unreadable local store must not
     * stop the analysis from starting.
     */
    suspend fun analysisDurationEstimate(
        provider: AIProvider,
        model: String,
        kind: AnalysisDurationEstimate.Kind
    ): IntRange? = try {
        AnalysisDurationEstimate.estimateSeconds(
            analysisDurations.first()[AnalysisDurationEstimate.key(provider, model, kind)].orEmpty()
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    /** Records how long one analysis took so later runs can show an honest estimate. */
    suspend fun recordAnalysisDuration(
        provider: AIProvider,
        model: String,
        kind: AnalysisDurationEstimate.Kind,
        durationMillis: Long
    ) {
        if (durationMillis <= 0) return
        val key = AnalysisDurationEstimate.key(provider, model, kind)
        ds.edit { prefs ->
            val current = AnalysisDurationEstimate
                .readDurations(prefs[Keys.AI_ANALYSIS_DURATIONS])
                .toMutableMap()
            val samples = (current[key].orEmpty() + durationMillis)
                .takeLast(AnalysisDurationEstimate.MAX_SAMPLES)
            current[key] = samples
            prefs[Keys.AI_ANALYSIS_DURATIONS] = AnalysisDurationEstimate.encodeDurations(current)
        }
    }

    /**
     * The photo cap for the meal capture flow (#712, #801). Hosted AI takes the plan's number of
     * photos per request ([hasHostedPlan]: Plus or Pro; see [HostedAiConstants.maxImages]) and the
     * Worker rejects more, so the camera and picker stop there. With the user's own key it follows
     * the primary and its usable backups; see [AiModelSettings.photoLimit].
     */
    suspend fun mealPhotoCaptureLimit(keyStore: KeyStore, hasHostedPlan: Boolean): Int {
        if (aiAccessMode.first() == AiAccessMode.HOSTED) return HostedAiConstants.maxImages(hasHostedPlan)
        return aiModelSettings.first().photoLimit({ !keyStore.apiKey(it).isNullOrEmpty() }, ::runsHere)
    }

    /**
     * One DataStore read for everything a food-analysis request needs. Cold-start scans used to
     * issue ~8 sequential `.first()` calls that queued behind startup migrations and left the
     * analyzing overlay up with no network activity.
     */
    suspend fun foodAiCallSettings(): FoodAiCallSettings {
        val prefs = ds.data.first()
        return FoodAiCallSettings(
            accessMode = AiAccessMode.fromStorage(prefs[Keys.AI_ACCESS_MODE]),
            userContext = prefs[Keys.USER_CONTEXT].orEmpty(),
            models = AiModelSettings.read(prefs, isLocalModelExecutable),
            maxTokens = prefs[Keys.MAX_RESPONSE_TOKENS] ?: DEFAULT_MAX_RESPONSE_TOKENS,
            requestTimeoutSeconds = AIProvider.normalizedRequestTimeoutSeconds(
                prefs[Keys.AI_REQUEST_TIMEOUT_SECONDS] ?: AIProvider.DEFAULT_REQUEST_TIMEOUT_SECONDS
            ),
            openRouterReasoningEffort = OpenRouterReasoningEffort.fromValue(
                prefs[Keys.OPENROUTER_REASONING_EFFORT]
            ),
            aminoAcidEstimates = prefs[Keys.AMINO_ACID_ESTIMATES_ENABLED] ?: false,
            geminiTimeoutSeconds = prefs[geminiTimeoutKey] ?: 0,
            usdaReferenceValues = prefs[Keys.USDA_REFERENCE_VALUES_ENABLED] ?: false
        )
    }

    // -- Custom AI Instructions ------------------------------------------
    /** Free-form text appended to every AI request. Empty = disabled. */
    val userContext: Flow<String> = ds.data.map { it[Keys.USER_CONTEXT].orEmpty() }
    suspend fun setUserContext(value: String) {
        val trimmed = value.trim()
        ds.edit {
            if (trimmed.isEmpty()) it.remove(Keys.USER_CONTEXT) else it[Keys.USER_CONTEXT] = trimmed
        }
    }

    // -- Recalculate nudge -----------------------------------------------
    // Fingerprint of the goal inputs at the last Recalculate. When it differs from the current
    // profile, Settings shows a soft "recalculate suggested" hint. null = no baseline yet.
    val lastRecalcGoalSignature: Flow<String?> = ds.data.map { it[Keys.LAST_RECALC_GOAL_SIGNATURE] }
    suspend fun setLastRecalcGoalSignature(value: String) {
        ds.edit { it[Keys.LAST_RECALC_GOAL_SIGNATURE] = value }
    }

    // -- Speech Provider selection ---------------------------------------
    val selectedSpeechProvider: Flow<SpeechProvider> = ds.data.map {
        val raw = it[Keys.SELECTED_SPEECH_PROVIDER]
        executableSpeechProviderOrDefault(
            SpeechProvider.values().firstOrNull { p -> p.name == raw },
            isLocalModelExecutable,
            SpeechProvider.NATIVE
        )
    }
    suspend fun setSelectedSpeechProvider(p: SpeechProvider) {
        val resolved = executableSpeechProviderOrDefault(
            p,
            isLocalModelExecutable,
            SpeechProvider.NATIVE
        )
        ds.edit { it[Keys.SELECTED_SPEECH_PROVIDER] = resolved.name }
    }

    // -- Speech-to-text fallback -----------------------------------------
    val speechFallbackEnabled: Flow<Boolean> = ds.data.map {
        (it[Keys.SPEECH_FALLBACK_ENABLED] ?: false) &&
            (storedSpeechProvider(it[Keys.SPEECH_FALLBACK_PROVIDER])?.localModelId?.let(isLocalModelExecutable) != false)
    }
    suspend fun setSpeechFallbackEnabled(v: Boolean) { ds.edit { it[Keys.SPEECH_FALLBACK_ENABLED] = v } }

    val selectedSpeechFallbackProvider: Flow<SpeechProvider> = ds.data.map {
        val raw = it[Keys.SPEECH_FALLBACK_PROVIDER]
        executableSpeechProviderOrDefault(
            SpeechProvider.recordedFallbackProviders.firstOrNull { provider -> provider.name == raw },
            isLocalModelExecutable,
            SpeechProvider.GROQ
        )
    }
    suspend fun setSelectedSpeechFallbackProvider(provider: SpeechProvider, enable: Boolean = false) {
        val resolved = executableSpeechProviderOrDefault(
            provider.takeIf { it in SpeechProvider.recordedFallbackProviders },
            isLocalModelExecutable,
            SpeechProvider.GROQ
        )
        ds.edit {
            it[Keys.SPEECH_FALLBACK_PROVIDER] = resolved.name
            if (enable) it[Keys.SPEECH_FALLBACK_ENABLED] = true
        }
    }

    fun selectedSpeechLanguage(provider: SpeechProvider): Flow<SpeechLanguage> = ds.data.map {
        val raw = it[Keys.selectedSpeechLanguage(provider)]
        SpeechLanguage.optionsFor(provider).firstOrNull { language -> language.name == raw }
            ?: SpeechLanguage.defaultFor(provider)
    }

    fun selectedRecordedSpeechModel(provider: SpeechProvider): Flow<String> = ds.data.map {
        provider.recordedModelOrDefault(it[Keys.recordedSpeechModel(provider)])
    }

    suspend fun setRecordedSpeechModel(provider: SpeechProvider, model: String) {
        ds.edit { it[Keys.recordedSpeechModel(provider)] = provider.recordedModelOrDefault(model) }
    }

    suspend fun setSelectedSpeechLanguage(provider: SpeechProvider, language: SpeechLanguage) {
        val resolved = language.takeIf { it in SpeechLanguage.optionsFor(provider) }
            ?: SpeechLanguage.defaultFor(provider)
        ds.edit { it[Keys.selectedSpeechLanguage(provider)] = resolved.name }
    }

    // -- Food entries -----------------------------------------------------
    override val foodEntries: Flow<List<FoodEntry>> =
        jsonListFlow(Keys.FOOD_ENTRIES, FoodEntry.serializer())

    /**
     * Whether the stored food log is currently unreadable. A `true` here means
     * [foodEntries] is emitting an empty list for a diary that still exists on
     * disk; the next mutation preserves the raw blob before replacing it.
     */
    val foodEntriesCorrupt: Flow<Boolean> = ds.data.map { it[Keys.FOOD_ENTRIES] }.distinctUntilChanged()
        .map { cachedList(Keys.FOOD_ENTRIES, FoodEntry.serializer(), it) is PersistedListDecode.Corrupt }
        .flowOn(Dispatchers.Default)

    suspend fun setFoodEntries(entries: List<FoodEntry>) {
        updateFoodEntries { entries }
    }

    internal suspend fun removePreviewedFood(preview: List<FoodEntry>): List<java.util.UUID> {
        // Old diaries can hold the same id at different times. Keep every previewed
        // pair so confirmation deletes all previewed rows.
        val previewed = preview.groupBy({ it.id }) { it.timestamp }.mapValues { (_, stamps) -> stamps.toSet() }
        val matches: (FoodEntry) -> Boolean = { previewed[it.id]?.contains(it.timestamp) == true }
        var removed = emptyList<java.util.UUID>()
        ds.edit { prefs ->
            val key = Keys.FOOD_ENTRIES
            val decoded = decodeList(prefs[key], FoodEntry.serializer(), key.name)
            preserveIfUnreadable(prefs, key, decoded)
            // One unreadable row must not block deleting the readable ones; the guard
            // above preserved the blob before this rewrite replaces it.
            val entries = decoded.itemsOrEmpty
            removed = entries.filter(matches).map { it.id }
            if (removed.isNotEmpty()) {
                val ids = removed.toSet()
                prefs[key] = json.encodeToString(ListSerializer(FoodEntry.serializer()), entries.filterNot(matches))
                // Keep after local deletion so a later Health recovery cannot resurrect them.
                prefs[locallyDeletedFoodIdsKey] = (prefs[locallyDeletedFoodIdsKey].orEmpty() + ids.map { it.toString() })
            }
        }
        return removed
    }

    /**
     * Decode + mutate + encode the food log in one DataStore transaction.
     * Repositories must use this instead of `foodEntries.first()` followed by
     * [setFoodEntries]: a decode failure on the read side would otherwise
     * turn "append one entry" into "replace the diary with one entry".
     */
    suspend fun updateFoodEntries(transform: (List<FoodEntry>) -> List<FoodEntry>): List<FoodEntry> =
        updateJsonList(Keys.FOOD_ENTRIES, FoodEntry.serializer(), transform)

    /**
     * Check the fast in the same transaction that logs the meal, before reading the diary.
     * [duringFast] is for food planned on a later day, which a running fast does not hold back.
     */
    private suspend fun editUnlessFasting(
        duringFast: Boolean = false,
        edit: (MutablePreferences, PersistedListDecode<FoodEntry>) -> Unit
    ) {
        ds.edit { prefs ->
            // An unreadable fasting list reads as no fast, as the fastingSessions flow does.
            val fasts = cachedList(Keys.FASTING_SESSIONS, FastingSession.serializer(), prefs[Keys.FASTING_SESSIONS])
            if (!duringFast && fasts.itemsOrEmpty.any { it.isActive }) return@edit
            val decoded = cachedList(Keys.FOOD_ENTRIES, FoodEntry.serializer(), prefs[Keys.FOOD_ENTRIES])
            edit(prefs, decoded)
        }
    }

    internal suspend fun appendFoodEntry(entry: FoodEntry, duringFast: Boolean = false): Boolean {
        var appended = false
        editUnlessFasting(duringFast) { prefs, decoded ->
            appendFoodEntries(prefs, decoded, listOf(entry))
            appended = true
        }
        return appended
    }

    /** A missing selection or an active fast must leave the original rows untouched. */
    internal suspend fun mergeFoodEntriesUnlessFasting(
        duringFast: Boolean = false,
        transform: (List<FoodEntry>) -> List<FoodEntry>?
    ) {
        editUnlessFasting(duringFast) { prefs, decoded ->
            val merged = transform(decoded.itemsOrEmpty) ?: return@editUnlessFasting
            preserveIfUnreadable(prefs, Keys.FOOD_ENTRIES, decoded)
            prefs[Keys.FOOD_ENTRIES] = json.encodeToString(ListSerializer(FoodEntry.serializer()), merged)
        }
    }

    /** Called inside the edit that read the diary. Only a fully decoded array is safe to extend. */
    private fun appendFoodEntries(
        prefs: MutablePreferences,
        decoded: PersistedListDecode<FoodEntry>,
        added: List<FoodEntry>
    ) {
        val key = Keys.FOOD_ENTRIES
        preserveIfUnreadable(prefs, key, decoded)
        val serializer = ListSerializer(FoodEntry.serializer())
        if (decoded !is PersistedListDecode.Decoded || decoded.dropped != 0) {
            prefs[key] = json.encodeToString(serializer, decoded.itemsOrEmpty + added)
            return
        }

        // Keep the existing backup format and atomic DataStore write. Copy the validated
        // array up to its closing bracket, preserving even fields from newer builds.
        val suffix = json.encodeToString(serializer, added)
        val raw = decoded.raw
        val updated = if (decoded.items.isEmpty()) suffix else buildString(raw.length + suffix.length) {
            append(raw, 0, raw.lastIndexOf(']'))
            append(',')
            append(suffix, 1, suffix.length)
        }
        prefs[key] = updated
        // Round-trip only the new rows: timestamps persist at millisecond precision and
        // callers can own mutable ingredient lists. Readers always match by stored text,
        // so a failed commit or a restore cannot expose this snapshot for another value.
        val items = decoded.items + json.decodeFromString(serializer, suffix)
        decodedLists.put(key.name, PersistedListDecode.Decoded(items, dropped = 0, raw = updated))
    }

    /**
     * Appends what [plan] returns to the food log, inside the transaction [plan] ran in,
     * so a repeating food's last-logged day is saved together with the entries it
     * produced (#805). Nothing automatic may replace a diary that cannot be read, and no
     * food is logged during an active fast, read in this same transaction so a fast that
     * starts meanwhile still counts. [plan] is not run then, and an empty result leaves
     * the stored diary untouched.
     */
    internal suspend fun appendFoodEntriesWith(plan: ScheduledEntriesPlan): List<FoodEntry> {
        var added = emptyList<FoodEntry>()
        editUnlessFasting { prefs, decoded ->
            if (decoded is PersistedListDecode.Corrupt) return@editUnlessFasting
            added = plan(prefs, decoded.itemsOrEmpty)
            if (added.isEmpty()) return@editUnlessFasting
            appendFoodEntries(prefs, decoded, added)
        }
        return added
    }

    // Locally deleted ids that a Health recovery must skip; their Health copies may
    // remain when the deletion was local-only or a recovery was still in flight.
    private val locallyDeletedFoodIdsKey = stringSetPreferencesKey("locallyDeletedFoodIds")
    val locallyDeletedFoodIds: Flow<Set<String>> = ds.data.map { it[locallyDeletedFoodIdsKey].orEmpty() }

    // Keep this ledger after local deletion so repeat imports never resurrect removed meals.
    private val nutritionImportLedgerKey = stringPreferencesKey("healthNutritionImportedKeys")
    private val ledgerSerializer = SetSerializer(String.serializer())
    val nutritionImportedKeys: Flow<Set<String>> = ds.data.map {
        it[nutritionImportLedgerKey]?.let { raw ->
            runCatching { json.decodeFromString(ledgerSerializer, raw) }.getOrNull()
        } ?: emptySet()
    }

    /** Commit the log and import ledger together, checking duplicates again after preview. */
    suspend fun importHealthNutrition(
        records: List<com.apoorvdarshan.calorietracker.services.health.ExternalNutrition>,
        fallbackName: String
    ): Int {
        var count = 0
        ds.edit { stored ->
            val decoded = decodeList(stored[Keys.FOOD_ENTRIES], FoodEntry.serializer(), Keys.FOOD_ENTRIES.name)
            preserveIfUnreadable(stored, Keys.FOOD_ENTRIES, decoded)
            val current = decoded.itemsOrEmpty
            val storedLedger = stored[nutritionImportLedgerKey]
            val ledger = storedLedger?.let { raw ->
                runCatching { json.decodeFromString(ledgerSerializer, raw) }.getOrNull()
                    ?: run { preserveRaw(stored, nutritionImportLedgerKey, raw); null }
            } ?: emptySet()
            val merged = mergeNutritionImport(current, ledger, records, context.packageName, fallbackName)
            stored[Keys.FOOD_ENTRIES] = json.encodeToString(ListSerializer(FoodEntry.serializer()), merged.entries)
            stored[nutritionImportLedgerKey] = json.encodeToString(SetSerializer(String.serializer()), merged.ledger)
            count = merged.added
        }
        return count
    }

    val favoriteKeys: Flow<Set<String>> = ds.data.map { prefs ->
        prefs[Keys.FAVORITE_KEYS]?.let {
            runCatching { json.decodeFromString(SetSerializer(String.serializer()), it) }.getOrNull()
        } ?: emptySet()
    }

    suspend fun setFavoriteKeys(keys: Set<String>) {
        ds.edit { it[Keys.FAVORITE_KEYS] = json.encodeToString(SetSerializer(String.serializer()), keys) }
    }

    /**
     * Ordered list of favorite FoodEntry copies — mirrors iOS UserDefaults
     * key "favoriteFoodEntries". Stored as a separate copy (not a reference
     * into [foodEntries]) so a favorite survives deletion of the original
     * log entry, AND so user-defined order is preserved across restarts.
     */
    val favoriteFoodEntries: Flow<List<FoodEntry>> = jsonListFlow(Keys.FAVORITE_ENTRIES, FoodEntry.serializer())

    suspend fun setFavoriteFoodEntries(entries: List<FoodEntry>) {
        updateFavoriteFoodEntries { entries }
    }

    suspend fun updateFavoriteFoodEntries(transform: (List<FoodEntry>) -> List<FoodEntry>): List<FoodEntry> =
        updateJsonList(Keys.FAVORITE_ENTRIES, FoodEntry.serializer(), transform)

    /** [foodImageReferences] of what is stored now. */
    suspend fun foodImageReferenceFilenames(): Set<String>? = foodImageReferences(ds.data.first(), json)

    // -- Pending food analysis draft --------------------------------------
    val pendingFoodAnalysisDraft: Flow<PendingFoodAnalysisDraft?> = ds.data.map { prefs ->
        prefs[Keys.PENDING_FOOD_ANALYSIS_DRAFT]?.let {
            runCatching { json.decodeFromString<PendingFoodAnalysisDraft>(it) }.getOrNull()
        }
    }

    suspend fun setPendingFoodAnalysisDraft(draft: PendingFoodAnalysisDraft?) {
        ds.edit {
            if (draft == null) {
                it.remove(Keys.PENDING_FOOD_ANALYSIS_DRAFT)
            } else {
                it[Keys.PENDING_FOOD_ANALYSIS_DRAFT] = json.encodeToString(PendingFoodAnalysisDraft.serializer(), draft)
            }
        }
    }

    // -- Weight entries ---------------------------------------------------
    val weightEntries: Flow<List<WeightEntry>> = jsonListFlow(Keys.WEIGHT_ENTRIES, WeightEntry.serializer())

    suspend fun setWeightEntries(entries: List<WeightEntry>) {
        updateWeightEntries { entries }
    }

    suspend fun updateWeightEntries(transform: (List<WeightEntry>) -> List<WeightEntry>): List<WeightEntry> =
        updateJsonList(Keys.WEIGHT_ENTRIES, WeightEntry.serializer(), transform)

    /// Remembers the id of a weight entry the user deleted, oldest first. Kept after
    /// deletion (and in cloud backups) so a Health Connect re-import never resurrects it —
    /// another app's record survives our delete. Comma-joined UUIDs, like
    /// [pendingNutritionHealthWrites]. Never trimmed: each id is one deletion made by hand,
    /// and dropping one would let that reading come back.
    suspend fun addDeletedWeightEntryId(id: String) = addDeletedId(Keys.DELETED_WEIGHT_ENTRY_IDS, id)

    /// [updateWeightEntries] with what the user deleted read in the same transaction. A
    /// deletion is recorded before the entry is removed, so one that lands while an
    /// import is in flight is either seen here or removes the entry after this write.
    suspend fun updateWeightEntriesSkippingDeleted(
        transform: (entries: List<WeightEntry>, deleted: WeightDeletions) -> List<WeightEntry>
    ): List<WeightEntry> = updateJsonListReading(Keys.WEIGHT_ENTRIES, WeightEntry.serializer()) { prefs, current ->
        transform(
            current,
            WeightDeletions(
                ids = parseIdList(prefs[Keys.DELETED_WEIGHT_ENTRY_IDS]).toSet(),
                scaleWeighIns = decodeList(
                    prefs[Keys.DELETED_SCALE_WEIGH_INS], DeletedScaleWeighIn.serializer(), Keys.DELETED_SCALE_WEIGH_INS.name
                ).itemsOrEmpty
            )
        )
    }

    /// Remembers a deleted weigh-in that was read from a Bluetooth scale by its time and
    /// weight, so the scale app's copy of it in Health Connect is not imported in its
    /// place. Never trimmed, like the deleted ids: each one is a deletion made by hand.
    suspend fun addDeletedScaleWeighIn(deleted: DeletedScaleWeighIn) {
        updateJsonList(Keys.DELETED_SCALE_WEIGH_INS, DeletedScaleWeighIn.serializer()) { it + deleted }
    }

    // -- Bluetooth scale ---------------------------------------------------
    val bluetoothScaleEnabled: Flow<Boolean> = ds.data.map { it[Keys.BLUETOOTH_SCALE_ENABLED] ?: false }
    suspend fun setBluetoothScaleEnabled(v: Boolean) { ds.edit { it[Keys.BLUETOOTH_SCALE_ENABLED] = v } }

    /// The scale chosen on this phone, as the JSON `BluetoothScaleManager` writes; null when
    /// none is chosen. Its address means nothing on another phone, so the key is left out of
    /// Drive backups and kept across a restore (see [restoreCloudBackupValues]).
    val bluetoothScalePaired: Flow<String?> = ds.data.map { it[Keys.BLUETOOTH_SCALE_PAIRED] }
    suspend fun setBluetoothScalePaired(json: String?) {
        ds.edit { if (json == null) it.remove(Keys.BLUETOOTH_SCALE_PAIRED) else it[Keys.BLUETOOTH_SCALE_PAIRED] = json }
    }

    /// The last kitchen scale used on this phone, as the JSON `KitchenScale` writes. Kept out of
    /// backups like the one above.
    val kitchenScale: Flow<String?> = ds.data.map { it[Keys.KITCHEN_SCALE] }
    suspend fun setKitchenScale(json: String?) {
        ds.edit { if (json == null) it.remove(Keys.KITCHEN_SCALE) else it[Keys.KITCHEN_SCALE] = json }
    }

    /// The one-time introduction of the Bluetooth scale. Set only by its own buttons, so a
    /// killed app shows it again on the next launch.
    val hasSeenBluetoothScaleIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_BLUETOOTH_SCALE_INTRO] ?: false }
    suspend fun setHasSeenBluetoothScaleIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_BLUETOOTH_SCALE_INTRO] = v } }

    /// Whether the weight study was answered, in its pop-up or in onboarding.
    val hasSeenWeightStudyIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_WEIGHT_STUDY_INTRO] ?: false }
    suspend fun setHasSeenWeightStudyIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_WEIGHT_STUDY_INTRO] = v } }

    /// The one-time Plus introduction (free scans, support, follow). Set only when it is
    /// finished with its own buttons, so a killed app shows it again on the next launch.
    val hasSeenPlusIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_PLUS_INTRO] ?: false }
    suspend fun setHasSeenPlusIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_PLUS_INTRO] = v } }

    /// Whether the last free scan has had its moment: the paywall that opens by itself once
    /// its food is logged, or nothing because it could not show then.
    val lastFreeScanHandled: Flow<Boolean> = ds.data.map { it[Keys.LAST_FREE_SCAN_HANDLED] ?: false }
    suspend fun setLastFreeScanHandled(v: Boolean) { ds.edit { it[Keys.LAST_FREE_SCAN_HANDLED] = v } }

    /// The one-time offer of "I work out outside Fud AI". Set by its own buttons, or without
    /// showing it when its turn comes and the person doesn't need it.
    val hasSeenOutsideWorkoutsIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_OUTSIDE_WORKOUTS_INTRO] ?: false }
    suspend fun setHasSeenOutsideWorkoutsIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_OUTSIDE_WORKOUTS_INTRO] = v } }

    /// "How should Home show your deficit?". Set only by its own button.
    val hasSeenHomeDeficitIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_HOME_DEFICIT_INTRO] ?: false }
    suspend fun setHasSeenHomeDeficitIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_HOME_DEFICIT_INTRO] = v } }

    /// "How workout calories count". Set only by its own buttons.
    val hasSeenWorkoutCaloriesIntro: Flow<Boolean> = ds.data.map { it[Keys.HAS_SEEN_WORKOUT_CALORIES_INTRO] ?: false }
    suspend fun setHasSeenWorkoutCaloriesIntro(v: Boolean) { ds.edit { it[Keys.HAS_SEEN_WORKOUT_CALORIES_INTRO] = v } }

    /// The expiry (epoch milliseconds) of the monthly plan the "switch to yearly" note was
    /// last shown for; null when it never was.
    val renewalOfferShownForExpiry: Flow<Long?> =
        ds.data.map { it[Keys.RENEWAL_OFFER_SHOWN_FOR_EXPIRY]?.toLongOrNull() }
    suspend fun setRenewalOfferShownForExpiry(epochMillis: Long) {
        ds.edit { it[Keys.RENEWAL_OFFER_SHOWN_FOR_EXPIRY] = epochMillis.toString() }
    }

    private fun parseIdList(raw: String?): List<String> =
        raw?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    private suspend fun addDeletedId(key: Preferences.Key<String>, id: String) {
        ds.edit { prefs ->
            prefs[key] = (parseIdList(prefs[key]) - id + id).joinToString(",")
        }
    }

    // -- Body fat entries --------------------------------------------------
    val bodyFatEntries: Flow<List<BodyFatEntry>> = jsonListFlow(Keys.BODY_FAT_ENTRIES, BodyFatEntry.serializer())

    suspend fun setBodyFatEntries(entries: List<BodyFatEntry>) {
        updateBodyFatEntries { entries }
    }

    suspend fun updateBodyFatEntries(transform: (List<BodyFatEntry>) -> List<BodyFatEntry>): List<BodyFatEntry> =
        updateJsonList(Keys.BODY_FAT_ENTRIES, BodyFatEntry.serializer(), transform)

    /// Same as [addDeletedWeightEntryId], for body-fat readings another app wrote.
    suspend fun addDeletedBodyFatEntryId(id: String) = addDeletedId(Keys.DELETED_BODY_FAT_ENTRY_IDS, id)

    /// When the body-fat readings worked out from a Bluetooth scale that the user then
    /// deleted were taken, in epoch milliseconds. The scale app's own figure for the same
    /// weigh-in has another id and another value, so the time is what keeps it from being
    /// imported in the deleted one's place. Never trimmed, like the deleted ids.
    val deletedScaleBodyFatTimes: Flow<List<Long>> =
        ds.data.map { prefs -> parseIdList(prefs[Keys.DELETED_SCALE_BODY_FAT_TIMES]).mapNotNull { it.toLongOrNull() } }

    suspend fun addDeletedScaleBodyFatTime(epochMillis: Long) =
        addDeletedId(Keys.DELETED_SCALE_BODY_FAT_TIMES, epochMillis.toString())

    /// Same as [updateWeightEntriesSkippingDeleted], for body-fat readings.
    suspend fun updateBodyFatEntriesSkippingDeleted(
        transform: (entries: List<BodyFatEntry>, deletedIds: Set<String>) -> List<BodyFatEntry>
    ): List<BodyFatEntry> = updateJsonListReading(Keys.BODY_FAT_ENTRIES, BodyFatEntry.serializer()) { prefs, current ->
        transform(current, parseIdList(prefs[Keys.DELETED_BODY_FAT_ENTRY_IDS]).toSet())
    }

    // -- Body measurement (circumference) entries --------------------------
    val bodyMeasurements: Flow<List<BodyMeasurement>> = jsonListFlow(Keys.BODY_MEASUREMENTS, BodyMeasurement.serializer())

    suspend fun setBodyMeasurements(entries: List<BodyMeasurement>) {
        updateBodyMeasurements { entries }
    }

    suspend fun updateBodyMeasurements(transform: (List<BodyMeasurement>) -> List<BodyMeasurement>): List<BodyMeasurement> =
        updateJsonList(Keys.BODY_MEASUREMENTS, BodyMeasurement.serializer(), transform)

    // -- Coach chat history ----------------------------------------------
    val chatHistory: Flow<List<ChatMessage>> = ds.data.map { it[Keys.CHAT_HISTORY] }.distinctUntilChanged().map { encoded ->
        encoded?.let {
            runCatching { json.decodeFromString(ListSerializer(ChatMessage.serializer()), it) }.getOrNull()
        } ?: emptyList()
    }.flowOn(Dispatchers.Default)

    suspend fun setChatHistory(history: List<ChatMessage>) {
        ds.edit { it[Keys.CHAT_HISTORY] = json.encodeToString(ListSerializer(ChatMessage.serializer()), history) }
    }

    // -- Voice assistant --------------------------------------------------
    /** Settings → Voice Assistant, read together so a session starts from one snapshot. */
    val voiceAssistantPreferences: Flow<VoiceAssistantPreferences> = ds.data.map { readVoiceAssistantPreferences(it) }

    val voiceMascotPreferences: Flow<VoiceMascotPreferences> = ds.data.map {
        VoiceMascotPreferences.decode(it[Keys.VOICE_MASCOTS])
    }

    suspend fun selectVoiceMascot(mascot: VoiceMascot) {
        ds.edit { it[Keys.VOICE_MASCOTS] = VoiceMascotPreferences.decode(it[Keys.VOICE_MASCOTS])
            .copy(selected = mascot).encode() }
    }

    suspend fun editVoiceMascot(mascot: VoiceMascot, update: (VoiceMascotOptions) -> VoiceMascotOptions) {
        ds.edit { it[Keys.VOICE_MASCOTS] = VoiceMascotPreferences.decode(it[Keys.VOICE_MASCOTS])
            .editing(mascot, update).encode() }
    }

    suspend fun setVoiceAssistantProvider(choice: VoiceProviderChoice) {
        ds.edit { it[Keys.VOICE_PROVIDER] = choice.storageValue }
    }

    suspend fun removeRetiredOfflineVoicePreferences() {
        ds.edit { clearRetiredOfflineVoicePreferences(it) }
    }

    suspend fun setQwenLiveWorkspace(workspace: String) {
        ds.edit { it[Keys.QWEN_LIVE_WORKSPACE] = workspace.trim() }
    }

    suspend fun setGeminiBargeIn(enabled: Boolean) {
        ds.edit { it[Keys.GEMINI_BARGE_IN] = enabled }
    }

    suspend fun setVoiceAssistantModel(provider: LiveProvider, model: String) {
        ds.edit { it[Keys.voiceModel(provider)] = provider.supportedModelOrDefault(model) }
    }

    suspend fun setVoiceAssistantVoice(provider: LiveProvider, voice: String) {
        ds.edit { it[Keys.voiceVoice(provider)] = provider.supportedVoiceOrDefault(voice) }
    }

    /** `auto`, `app`, or a BCP-47 tag from [com.apoorvdarshan.calorietracker.models.AppLanguage]. */
    suspend fun setVoiceAssistantLanguage(language: String) {
        ds.edit { it[Keys.VOICE_LANGUAGE] = language }
    }

    suspend fun setVoiceAssistantAutoCapture(enabled: Boolean) {
        ds.edit { it[Keys.VOICE_AUTO_CAPTURE] = enabled }
    }

    suspend fun setVoiceAssistantConfirmSaves(enabled: Boolean) {
        ds.edit { it[Keys.VOICE_CONFIRM_SAVES] = enabled }
    }

    suspend fun setVoiceAssistantSaveToCoach(enabled: Boolean) {
        ds.edit { it[Keys.VOICE_SAVE_TO_COACH] = enabled }
    }

    // -- Widget snapshot --------------------------------------------------
    val widgetSnapshot: Flow<WidgetSnapshot?> = ds.data.map { prefs ->
        prefs[Keys.WIDGET_SNAPSHOT]?.let {
            runCatching { json.decodeFromString<WidgetSnapshot>(it) }.getOrNull()
        }
    }

    /**
     * Skips the write when only the write time would change: every write rewrites the whole store
     * (diary included), and the app wrote an identical snapshot on every start. Nothing reads
     * [WidgetSnapshot.date]; staleness uses [WidgetSnapshot.dayStart].
     */
    suspend fun setWidgetSnapshot(snapshot: WidgetSnapshot) {
        ds.edit { prefs ->
            val stored = prefs[Keys.WIDGET_SNAPSHOT]?.let {
                runCatching { json.decodeFromString<WidgetSnapshot>(it) }.getOrNull()
            }
            if (!WidgetSnapshot.sameExceptWriteTime(stored, snapshot)) {
                prefs[Keys.WIDGET_SNAPSHOT] = json.encodeToString(WidgetSnapshot.serializer(), snapshot)
            }
        }
    }

    suspend fun clearWidgetSnapshot() {
        ds.edit { it.remove(Keys.WIDGET_SNAPSHOT) }
    }

    // -- Wipe everything --------------------------------------------------
    suspend fun clearAll() {
        ds.edit { it.clear() }
    }

    private object Keys {
        val VOICE_MASCOTS = stringPreferencesKey(VoiceMascotPreferences.STORAGE_KEY)
        val USER_PROFILE = stringPreferencesKey("userProfile")
        val MAINTENANCE_HISTORY = stringPreferencesKey("maintenanceHistory")
        val LAST_RECALC_GOAL_SIGNATURE = stringPreferencesKey("lastRecalcGoalSignature")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("hasCompletedOnboarding")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notificationsEnabled")
        val STREAK_ENABLED = booleanPreferencesKey("streakReminderEnabled")
        val STREAK_HOUR = intPreferencesKey("streakReminderHour")
        val STREAK_MINUTE = intPreferencesKey("streakReminderMinute")
        val DAILY_ENABLED = booleanPreferencesKey("dailySummaryEnabled")
        val DAILY_HOUR = intPreferencesKey("dailySummaryHour")
        val DAILY_MINUTE = intPreferencesKey("dailySummaryMinute")
        val WEIGHT_REMINDER_ENABLED = booleanPreferencesKey("weightReminderEnabled")
        val BODY_FAT_REMINDER_ENABLED = booleanPreferencesKey("bodyFatReminderEnabled")
        val GOAL_REACHED_NOTIFICATIONS_ENABLED = booleanPreferencesKey("goalReachedNotificationsEnabled")
        val APP_UPDATE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("appUpdateNotificationsEnabled")
        val WATER_TRACKING_ENABLED = booleanPreferencesKey("waterTrackingEnabled")
        val WATER_DAILY_GOAL_ML = intPreferencesKey("waterDailyGoalMl")
        val WATER_UNIT = stringPreferencesKey("waterUnit")
        val WATER_QUICK_ADD_PRESETS = stringPreferencesKey(WaterQuickAddPresets.STORAGE_KEY)
        val WATER_REMINDER_ENABLED = booleanPreferencesKey("waterReminderEnabled")
        val WATER_REMINDER_HOUR = intPreferencesKey("waterReminderHour")
        val WATER_REMINDER_MINUTE = intPreferencesKey("waterReminderMinute")
        val WATER_ENTRIES = stringPreferencesKey("waterEntries")
        val FASTING_TRACKING_ENABLED = booleanPreferencesKey("fastingTrackingEnabled")
        val WALK_RUN_QUICK_LOG_ENABLED = booleanPreferencesKey("walkRunQuickLogEnabled")
        val WORKOUT_DOCK_SHORTCUTS = stringPreferencesKey(WorkoutDockShortcuts.STORAGE_KEY)
        val FASTING_DEFAULT_GOAL_MINUTES = intPreferencesKey("fastingDefaultGoalMinutes")
        val FASTING_GOAL_NOTIFICATION_ENABLED = booleanPreferencesKey("fastingGoalNotificationEnabled")
        val FASTING_SESSIONS = stringPreferencesKey("fastingSessions")
        val LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("lastNotifiedUpdateVersion")
        val HEALTH_CONNECT_ENABLED = booleanPreferencesKey("healthConnectEnabled")
        val HEALTH_TYPES_VERSION = intPreferencesKey("healthTypesVersion")
        val HEALTH_CHANGES_TOKEN = stringPreferencesKey("healthChangesToken")
        val HEALTH_CHANGES_TOKEN_TYPES = stringPreferencesKey("healthChangesTokenTypes")
        val HEALTH_FOOD_RESTORE_DONE = booleanPreferencesKey("healthFoodRestoreDone")
        val PENDING_NUTRITION_HEALTH_WRITES = stringPreferencesKey("pendingNutritionHealthWrites")
        val IMPORTED_HEALTH_WORKOUTS = stringPreferencesKey("importedHealthWorkoutsV1")
        val COROS_WORKOUTS = stringPreferencesKey("corosWorkoutsV1")
        val COROS_SYNC_TIMES = stringPreferencesKey("corosSyncTimes")
        val DELETED_WEIGHT_ENTRY_IDS = stringPreferencesKey("deletedWeightEntryIds")
        val DELETED_SCALE_WEIGH_INS = stringPreferencesKey("deletedScaleWeighIns")
        val BLUETOOTH_SCALE_ENABLED = booleanPreferencesKey("bluetoothScaleEnabled")
        val BLUETOOTH_SCALE_PAIRED = stringPreferencesKey(BLUETOOTH_SCALE_PAIRED_KEY)
        val KITCHEN_SCALE = stringPreferencesKey(KITCHEN_SCALE_KEY)
        val HAS_SEEN_BLUETOOTH_SCALE_INTRO = booleanPreferencesKey("updateIntro.bluetoothScale.seen")
        val HAS_SEEN_WEIGHT_STUDY_INTRO = booleanPreferencesKey("weightStudy.introSeen")
        val HAS_SEEN_PLUS_INTRO = booleanPreferencesKey("updateIntro.plus.seen")
        val HAS_SEEN_OUTSIDE_WORKOUTS_INTRO = booleanPreferencesKey("updateIntro.outsideWorkouts.seen")
        val HAS_SEEN_HOME_DEFICIT_INTRO = booleanPreferencesKey("updateIntro.homeDeficit.seen")
        val HAS_SEEN_WORKOUT_CALORIES_INTRO = booleanPreferencesKey("updateIntro.workoutCalories.seen")
        val LAST_FREE_SCAN_HANDLED = booleanPreferencesKey("hostedAI.lastFreeScanHandled")
        // Epoch milliseconds as a string: a Drive backup carries no long values.
        val RENEWAL_OFFER_SHOWN_FOR_EXPIRY = stringPreferencesKey("renewalOffer.shownForExpiry")
        val DELETED_BODY_FAT_ENTRY_IDS = stringPreferencesKey("deletedBodyFatEntryIds")
        val DELETED_SCALE_BODY_FAT_TIMES = stringPreferencesKey("deletedScaleBodyFatTimes")
        val CLOUD_BACKUP_ENABLED = booleanPreferencesKey("cloudBackupEnabled")
        val CLOUD_BACKUP_LAST_AT = stringPreferencesKey("cloudBackupLastAt")
        val CLOUD_BACKUP_LAST_HASH = stringPreferencesKey("cloudBackupLastHash")
        val CLOUD_BACKUP_ACCOUNT_EMAIL = stringPreferencesKey("cloudBackupAccountEmail")
        val CLOUD_BACKUP_FILE_ID = stringPreferencesKey("cloudBackupFileId")
        val HEALTH_ENERGY_GOALS_ENABLED = booleanPreferencesKey("healthEnergyGoalsEnabled")
        val HEALTH_ENERGY_GOALS_PREVIOUS_TARGETS = stringPreferencesKey("healthEnergyGoalsPreviousTargets")
        val HEALTH_ENERGY_GOALS_LAST_AUTO_REFRESH_DAY = stringPreferencesKey("healthEnergyGoalsLastAutoRefreshDay")
        val ADAPTIVE_GOALS_ENABLED = booleanPreferencesKey("adaptiveGoalsEnabled")
        val REVIEW_PROMPTED_AFTER_FIRST_LOG = booleanPreferencesKey("reviewPromptedAfterFirstLog")
        val HAS_SEEN_HOSTED_UPSELL_PROMPT = booleanPreferencesKey("hasSeenHostedUpsellPrompt")
        val HAS_SEEN_HOSTED_UPSELL_PROMPT_V2 = booleanPreferencesKey("hasSeenHostedUpsellPrompt.yearly-trial-2026-11")
        val HAS_SEEN_HOSTED_UPSELL_PROMPT_V9 = booleanPreferencesKey("hasSeenHostedUpsellPrompt.9.0")
        val AI_ACCESS_MODE = stringPreferencesKey("aiAccessMode")
        val PENDING_HOSTED_SWITCH = booleanPreferencesKey("pendingHostedSwitch")
        val HAS_SEEN_MEET_DEVELOPER_PROMPT = booleanPreferencesKey("hasCompletedMeetDeveloperPrompt")
        val WRAPPED_2026_COMPLETED = booleanPreferencesKey("wrapped.2026.completed")
        val WRAPPED_2026_FOLLOW_UP_STEP = intPreferencesKey("wrapped.2026.followUpStep")
        val WRAPPED_2026_HIDDEN = booleanPreferencesKey("wrapped.2026.hidden")
        val WRAPPED_2026_ELIGIBLE = booleanPreferencesKey("wrapped.2026.eligible")
        val WRAPPED_2026_SCHEDULED_AT = longPreferencesKey("wrapped.2026.scheduledAt")
        val WRAPPED_2026_NOTIFICATIONS_DELIVERED = intPreferencesKey("wrapped.2026.notificationsDelivered")
        val WRAPPED_2026_LAST_NOTIFICATION_AT = longPreferencesKey("wrapped.2026.lastNotificationAt")
        val UPDATE_FOLLOW_ASKED = booleanPreferencesKey("updateIntro.followAsked")
        val UPDATE_SUPPORT_ASKED = booleanPreferencesKey("updateIntro.supportAsked")
        fun updateAskMade(ask: UpdateAsk) = when (ask) {
            UpdateAsk.FOLLOW -> UPDATE_FOLLOW_ASKED
            UpdateAsk.SUPPORT -> UPDATE_SUPPORT_ASKED
        }
        val HAS_SEEN_PRODUCT_HUNT_LAUNCH_PROMPT = booleanPreferencesKey("hasSeenProductHuntLaunchPrompt.2026-09-29")
        val PRODUCT_HUNT_LAUNCH_NOTIFICATION_SCHEDULED = booleanPreferencesKey("productHuntLaunchNotificationScheduled.2026-09-29")
        val SHORTCUT_INTRO_STEP = intPreferencesKey("updateIntro.homeShortcuts.step")
        val HAS_SEEN_WHATS_NEW_LIVE_VOICE = booleanPreferencesKey("hasSeenWhatsNew.liveVoice")
        val HAS_NOTIFIED_WHATS_NEW_LIVE_VOICE = booleanPreferencesKey("hasNotifiedWhatsNew.liveVoice")
        val ADAPTIVE_GOALS_PREVIOUS_TARGETS = stringPreferencesKey("adaptiveGoalsPreviousTargets")
        val ADAPTIVE_GOALS_LAST_CHECK_DAY = stringPreferencesKey("adaptiveGoalsLastCheckDay")
        val USE_METRIC = booleanPreferencesKey("useMetric")
        val HEIGHT_UNIT = stringPreferencesKey("heightUnit")
        val WEIGHT_UNIT = stringPreferencesKey("weightUnit")
        val PREFER_GRAMS_BY_DEFAULT = booleanPreferencesKey("foodMeasurementPreferGramsByDefault")
        val AMINO_ACID_ESTIMATES_ENABLED = booleanPreferencesKey("aminoAcidEstimatesEnabled")
        val USDA_REFERENCE_VALUES_ENABLED = booleanPreferencesKey("usdaReferenceValuesEnabled")
        val PRODUCT_INFO_SHOWN = booleanPreferencesKey("productInfoShown")
        val PRODUCT_INFO_HIDDEN_FIELDS = stringPreferencesKey("productInfoHiddenFields")
        val SAVE_MEAL_PHOTOS_TO_GALLERY = booleanPreferencesKey("saveMealPhotosToGallery")
        val AUTO_DETECT_BARCODES = booleanPreferencesKey("autoDetectBarcodes")
        val AUTOMATIC_FOOD_EMOJIS = booleanPreferencesKey("automaticFoodEmojis")
        val FOOD_CAMERA_FLASH_MODE = stringPreferencesKey("foodCameraFlashMode")
        val FUD_CAMERA_BARCODE_TIP_SEEN = booleanPreferencesKey("fudCameraBarcodeTipSeen")
        val APPEARANCE_MODE = stringPreferencesKey("appearanceMode")
        val HAPTICS_ENABLED = booleanPreferencesKey("hapticsEnabled")
        val APP_THEME_COLOR = stringPreferencesKey("appThemeColor")
        val WEEK_STARTS_MONDAY = booleanPreferencesKey("weekStartsOnMonday")
        val ENERGY_UNIT = stringPreferencesKey("energyUnit")
        val HOME_DEFICIT_SOURCE = stringPreferencesKey("homeDeficitSource")
        val MEAL_SHARE_LINK_STYLE = stringPreferencesKey("mealShareLinkStyle")
        val QUICK_ACTION_1 = stringPreferencesKey("quickAction.slot1")
        val QUICK_ACTION_2 = stringPreferencesKey("quickAction.slot2")
        val QUICK_ACTION_3 = stringPreferencesKey("quickAction.slot3")
        val ADD_MENU_CONFIG = stringPreferencesKey(AddMenuConfig.STORAGE_KEY)
        val HOME_FOOD_SHORTCUTS = stringPreferencesKey(HomeFoodShortcuts.STORAGE_KEY)
        val HIDDEN_TABS = stringPreferencesKey(TabBarSettings.STORAGE_KEY)
        val WORKOUT_STATE = stringPreferencesKey("workoutDiaryStateV1")
        val DAY_START = intPreferencesKey("dayStartMinutes")
        val MEAL_BREAKFAST_START = intPreferencesKey("mealBreakfastStartMinutes")
        val MEAL_LUNCH_START = intPreferencesKey("mealLunchStartMinutes")
        val MEAL_DINNER_START = intPreferencesKey("mealDinnerStartMinutes")
        val MEAL_SNACK_START = intPreferencesKey("mealSnackStartMinutes")
        val LAST_SAVED_MEALS_SEGMENT = stringPreferencesKey("lastRecentsSegment")
        val FOOD_LOG_SORT_ORDER = stringPreferencesKey("foodLogSortOrder")
        val HOME_TOP_NUTRIENTS = stringPreferencesKey("homeTopNutrients")
        val WIDGET_NUTRIENTS = stringPreferencesKey("widgetNutrients")
        val NUTRIENT_COLORS = stringPreferencesKey("nutrientColors")
        val OPTIONAL_NUTRIENT_GOALS = stringPreferencesKey("optionalNutrientGoals")
        val SELECTED_AI_PROVIDER = stringPreferencesKey("selectedAIProvider")
        val SELECTED_AI_MODEL = stringPreferencesKey("selectedAIModel")
        val LAST_PRIMARY_CUSTOM_MODEL = stringPreferencesKey("lastPrimaryCustomAIModel")
        val SELECTED_TEXT_AI_PROVIDER = stringPreferencesKey("selectedTextAIProvider")
        val SELECTED_TEXT_AI_MODEL = stringPreferencesKey("selectedTextAIModel")
        val GEMINI_MODEL_MIGRATION_VERSION = intPreferencesKey("geminiModelMigrationVersion")
        val AI_MODEL_REGISTRY_MIGRATION_VERSION = intPreferencesKey("aiModelRegistryMigrationVersion")
        val OPENROUTER_REASONING_EFFORT = stringPreferencesKey("openRouterReasoningEffort")
        val MAX_RESPONSE_TOKENS = intPreferencesKey("maxResponseTokens")
        val AI_REQUEST_TIMEOUT_SECONDS = intPreferencesKey("aiRequestTimeoutSeconds")
        val AI_ANALYSIS_DURATIONS = stringPreferencesKey("aiAnalysisDurations")
        val USER_CONTEXT = stringPreferencesKey("userContext")
        val FALLBACK_ENABLED = booleanPreferencesKey("aiFallbackEnabled")
        val FALLBACK_PROVIDER = stringPreferencesKey("selectedFallbackAIProvider")
        val FALLBACK_MODEL = stringPreferencesKey("selectedFallbackAIModel")
        val TEXT_FALLBACK_ENABLED = booleanPreferencesKey("textAIFallbackEnabled")
        val TEXT_FALLBACK_PROVIDER = stringPreferencesKey("selectedTextFallbackAIProvider")
        val TEXT_FALLBACK_MODEL = stringPreferencesKey("selectedTextFallbackAIModel")
        val SELECTED_SPEECH_PROVIDER = stringPreferencesKey("selectedSpeechProvider")
        val SPEECH_FALLBACK_ENABLED = booleanPreferencesKey("speechFallbackEnabled")
        val SPEECH_FALLBACK_PROVIDER = stringPreferencesKey("selectedSpeechFallbackProvider")
        val MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION =
            intPreferencesKey("matchingSpeechProviderMigrationVersion")
        fun selectedSpeechLanguage(provider: SpeechProvider) =
            stringPreferencesKey("selectedSpeechLanguage_${provider.name}")
        fun recordedSpeechModel(provider: SpeechProvider) =
            stringPreferencesKey("recordedSpeechModel_${provider.name}")
        val FOOD_ENTRIES = stringPreferencesKey("foodEntries")
        val FAVORITE_KEYS = stringPreferencesKey("favorites")
        val FAVORITE_ENTRIES = stringPreferencesKey("favoriteFoodEntries")
        val PENDING_FOOD_ANALYSIS_DRAFT = stringPreferencesKey("pendingFoodAnalysisDraft")
        val WEIGHT_ENTRIES = stringPreferencesKey("weightEntries")
        val BODY_FAT_ENTRIES = stringPreferencesKey("bodyFatEntries")
        val BODY_MEASUREMENTS = stringPreferencesKey("bodyMeasurements")
        val CHAT_HISTORY = stringPreferencesKey("coachChatHistory")
        val WIDGET_SNAPSHOT = stringPreferencesKey("widget_snapshot_v1")
        val VOICE_PROVIDER = stringPreferencesKey("voiceAssistantProvider")
        val VOICE_LANGUAGE = stringPreferencesKey("voiceAssistantLanguage")
        val VOICE_AUTO_CAPTURE = booleanPreferencesKey("voiceAssistantAutoCapture")
        val VOICE_CONFIRM_SAVES = booleanPreferencesKey("voiceAssistantConfirmSaves")
        val VOICE_SAVE_TO_COACH = booleanPreferencesKey("voiceAssistantSaveToCoach")
        val QWEN_LIVE_WORKSPACE = stringPreferencesKey("voiceAssistantQwenWorkspace")
        val GEMINI_BARGE_IN = booleanPreferencesKey("voiceAssistantGeminiBargeIn")
        fun voiceModel(provider: LiveProvider) = stringPreferencesKey("voiceAssistantModel_${provider.storageValue}")
        fun voiceVoice(provider: LiveProvider) = stringPreferencesKey("voiceAssistantVoice_${provider.storageValue}")
    }

    companion object {
        /** A meal with many ingredients and every nutrient takes more than 1024. */
        const val DEFAULT_MAX_RESPONSE_TOKENS = 2_048

        /**
         * Returns an atomic snapshot of every persisted food-image reference. A
         * missing or unreadable diary returns null so cleanup never treats a
         * lost/reset preferences file as an intentionally empty diary.
         */
        internal fun foodImageReferences(prefs: Preferences, json: Json): Set<String>? {
            val rawFoods = prefs[Keys.FOOD_ENTRIES] ?: return null
            val foods = runCatching {
                json.decodeFromString(ListSerializer(FoodEntry.serializer()), rawFoods)
            }.getOrNull() ?: return null
            val favorites = prefs[Keys.FAVORITE_ENTRIES]?.let { raw ->
                runCatching {
                    json.decodeFromString(ListSerializer(FoodEntry.serializer()), raw)
                }.getOrNull() ?: return null
            }.orEmpty()
            val repeating = RepeatingFoodStore.imageFilenames(prefs) ?: return null
            val draft = prefs[Keys.PENDING_FOOD_ANALYSIS_DRAFT]?.let { raw ->
                runCatching { json.decodeFromString<PendingFoodAnalysisDraft>(raw) }.getOrNull()
                    ?: return null
            }

            val workoutState = prefs[Keys.WORKOUT_STATE]?.let { raw ->
                runCatching {
                    json.decodeFromString(com.apoorvdarshan.calorietracker.models.WorkoutPersistedState.serializer(), raw)
                }.getOrNull() ?: return null
            }

            return buildSet {
                foods.forEach { addAll(it.allImageFilenames) }
                favorites.forEach { addAll(it.allImageFilenames) }
                addAll(repeating)
                draft?.imageFilename?.let { add(it) }
                draft?.additionalImageFilenames?.let { addAll(it) }
                workoutState?.userExercises?.flatMap { it.imagePaths }?.forEach { add(it) }
                workoutState?.customActivities?.flatMap { it.imagePaths }?.forEach { add(it) }
                workoutState?.dayPlans?.values
                    ?.flatMap { it.exercises }
                    ?.flatMap { it.imagePaths }
                    ?.filter { com.apoorvdarshan.calorietracker.models.UserExercise.isUserPhotoFilename(it) }
                    ?.forEach { add(it) }
                // A routine keeps its exercises' photos after the exercise itself is deleted.
                workoutState?.routines
                    ?.flatMap { it.exercises }
                    ?.flatMap { it.imagePaths }
                    ?.filter { com.apoorvdarshan.calorietracker.models.UserExercise.isUserPhotoFilename(it) }
                    ?.forEach { add(it) }
            }
        }

        /** Fresh installs must never see the "existing user" post-update prompts. */
        internal fun markUpdatePromptsSeen(prefs: MutablePreferences) {
            prefs[Keys.HAS_SEEN_HOSTED_UPSELL_PROMPT] = true
            prefs[Keys.HAS_SEEN_HOSTED_UPSELL_PROMPT_V2] = true
            prefs[Keys.HAS_SEEN_HOSTED_UPSELL_PROMPT_V9] = true
            prefs[Keys.HAS_SEEN_MEET_DEVELOPER_PROMPT] = true
            prefs[Keys.SHORTCUT_INTRO_STEP] = 2
            prefs[Keys.HAS_SEEN_WHATS_NEW_LIVE_VOICE] = true
            prefs[Keys.HAS_SEEN_BLUETOOTH_SCALE_INTRO] = true
            prefs[Keys.HAS_SEEN_PLUS_INTRO] = true
            prefs[Keys.HAS_SEEN_OUTSIDE_WORKOUTS_INTRO] = true
            prefs[Keys.HAS_SEEN_HOME_DEFICIT_INTRO] = true
            prefs[Keys.HAS_SEEN_WORKOUT_CALORIES_INTRO] = true
        }

        internal fun clearRetiredOfflineVoicePreferences(prefs: MutablePreferences) {
            when (prefs[Keys.VOICE_PROVIDER]) {
                "lfm3_offline", "lfm3_connected" -> prefs.remove(Keys.VOICE_PROVIDER)
            }
            prefs.remove(booleanPreferencesKey("localVoiceCloudFallback"))
        }

        /** Settings → Voice Assistant from saved preferences, with each default for a missing key. */
        internal fun readAutoDetectBarcodes(prefs: Preferences): Boolean = prefs[Keys.AUTO_DETECT_BARCODES] ?: false
        internal fun readFoodCameraFlashMode(prefs: Preferences): CameraFlashMode =
            CameraFlashMode.entries.firstOrNull { it.name == prefs[Keys.FOOD_CAMERA_FLASH_MODE] } ?: CameraFlashMode.AUTO
        internal fun readFudCameraBarcodeTipSeen(prefs: Preferences): Boolean = prefs[Keys.FUD_CAMERA_BARCODE_TIP_SEEN] ?: false

        internal fun readVoiceAssistantPreferences(prefs: Preferences) = VoiceAssistantPreferences(
            choice = VoiceProviderChoice.fromStorage(prefs[Keys.VOICE_PROVIDER]),
            models = LiveProvider.entries.associateWith { provider ->
                provider.supportedModelOrDefault(prefs[Keys.voiceModel(provider)])
            },
            voices = LiveProvider.entries.associateWith { provider ->
                provider.supportedVoiceOrDefault(prefs[Keys.voiceVoice(provider)])
            },
            language = prefs[Keys.VOICE_LANGUAGE] ?: VoiceAssistantPreferences.LANGUAGE_APP,
            autoCapture = prefs[Keys.VOICE_AUTO_CAPTURE] ?: true,
            confirmSaves = prefs[Keys.VOICE_CONFIRM_SAVES] ?: true,
            saveToCoach = prefs[Keys.VOICE_SAVE_TO_COACH] ?: true,
            qwenWorkspace = prefs[Keys.QWEN_LIVE_WORKSPACE].orEmpty(),
            geminiBargeIn = prefs[Keys.GEMINI_BARGE_IN] ?: false
        )

        private fun storedAIProvider(rawValue: String?): AIProvider? =
            AIProvider.values().firstOrNull { it.name == rawValue }

        private fun storedSpeechProvider(rawValue: String?): SpeechProvider? =
            SpeechProvider.values().firstOrNull { it.name == rawValue }

        /** Keeps the speech fallback different from [speech], the provider just selected. */
        private fun resolveSpeechFallbackCollision(speech: SpeechProvider, prefs: MutablePreferences) {
            val fallback = storedSpeechProvider(prefs[Keys.SPEECH_FALLBACK_PROVIDER])
                ?: SpeechProvider.GROQ
            if (fallback == speech) {
                SpeechProvider.remoteProviders.firstOrNull { it != speech }?.let { alternate ->
                    prefs[Keys.SPEECH_FALLBACK_PROVIDER] = alternate.name
                }
            }
        }

        /**
         * Rewrites saved choices of removed models, once per revision of the list in use, so the
         * lists downloaded later can remove models too. Pure for tests.
         */
        internal fun applyAIModelReplacements(
            prefs: MutablePreferences,
            revision: Int = AiProviderCatalog.contents.revision,
            replacement: (AIProvider, String?, Boolean) -> String? = AIProvider.Companion::upgradedLegacyModel
        ) {
            if ((prefs[Keys.AI_MODEL_REGISTRY_MIGRATION_VERSION] ?: 0) >= revision) return
            for ((providerKey, modelKey, text) in listOf(
                Triple(Keys.SELECTED_AI_PROVIDER, Keys.SELECTED_AI_MODEL, false),
                Triple(Keys.FALLBACK_PROVIDER, Keys.FALLBACK_MODEL, false),
                Triple(Keys.SELECTED_TEXT_AI_PROVIDER, Keys.SELECTED_TEXT_AI_MODEL, true),
                Triple(Keys.TEXT_FALLBACK_PROVIDER, Keys.TEXT_FALLBACK_MODEL, true)
            )) {
                val provider = storedAIProvider(prefs[providerKey])
                    ?: AIProvider.GEMINI.takeIf { providerKey == Keys.SELECTED_AI_PROVIDER }
                    ?: continue
                replacement(provider, prefs[modelKey], text)?.let {
                    prefs[modelKey] = it
                }
            }

            AiModelSettings.changeBackups(prefs) { group, provider, backup ->
                replacement(provider, backup.model, group == AiModelGroup.TEXT)?.let { backup.copy(model = it) } ?: backup
            }

            prefs[Keys.AI_MODEL_REGISTRY_MIGRATION_VERSION] = revision
        }

        /** [migrateMatchingSpeechProviderIfNeeded] on the preferences themselves. Pure for tests. */
        internal fun applyMatchingSpeechProviderMigration(prefs: MutablePreferences) {
            if ((prefs[Keys.MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION] ?: 0)
                >= MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION ||
                prefs[Keys.ONBOARDING_COMPLETED] != true
            ) {
                return
            }

            val currentSpeech = storedSpeechProvider(prefs[Keys.SELECTED_SPEECH_PROVIDER])
                ?: SpeechProvider.NATIVE
            val primaryAI = storedAIProvider(prefs[Keys.SELECTED_AI_PROVIDER])
                ?: AIProvider.GEMINI
            val migratedSpeech = SpeechProvider.migratedV7Selection(primaryAI, currentSpeech)
            if (migratedSpeech != currentSpeech) {
                prefs[Keys.SELECTED_SPEECH_PROVIDER] = migratedSpeech.name
                resolveSpeechFallbackCollision(migratedSpeech, prefs)
            }

            prefs[Keys.MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION] =
                MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION
        }

        /** [setInitialSpeechProviderForAIProvider] on the preferences themselves. Pure for tests. */
        internal fun applyInitialSpeechProvider(provider: AIProvider?, prefs: MutablePreferences) {
            val speech = provider?.let(SpeechProvider::matchingPrimaryAIProvider) ?: SpeechProvider.NATIVE
            prefs[Keys.SELECTED_SPEECH_PROVIDER] = speech.name
            resolveSpeechFallbackCollision(speech, prefs)
            prefs[Keys.MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION] =
                MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION
        }

        private const val TAG = "PreferencesStore"
        private const val CUSTOM_BASE_URL_PREFIX = "customBaseURL_"
        private const val MATCHING_SPEECH_PROVIDER_MIGRATION_VERSION = 1
    }
}

/**
 * The last decode of the workout history, for the stored text it came from. The tab bar, Settings,
 * Progress, Coach and the workout screens each used to decode all of it, on every typed rep.
 */
private object DecodedWorkoutState {
    private var last: Pair<String, WorkoutPersistedState>? = null

    @Synchronized
    fun getOrDecode(raw: String, decode: () -> WorkoutPersistedState?): WorkoutPersistedState? {
        last?.let { (text, state) -> if (text == raw) return state }
        return decode()?.also { last = raw to it }
    }
}

/** Cache the decode outcome as well as the rows: a partial read still needs preservation on write. */
internal class DecodedListCache {
    private val entries = java.util.concurrent.ConcurrentHashMap<String, PersistedListDecode<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T> get(name: String, raw: String?): PersistedListDecode<T>? {
        val entry = entries[name] ?: return null
        // DataStore hands back the same String until the key is written, so this is usually a
        // reference check; equals covers an identical rewrite.
        return if (entry.rawOrNull == raw) entry as PersistedListDecode<T> else null
    }

    fun put(name: String, decoded: PersistedListDecode<*>) {
        entries[name] = decoded
    }

    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    /**
     * The cached list for [raw], or [decode] run once: readers that miss together wait for the
     * first decode instead of each keeping their own copy of a multi-megabyte list.
     */
    fun <T> getOrDecode(name: String, raw: String?, decode: () -> PersistedListDecode<T>): PersistedListDecode<T> {
        get<T>(name, raw)?.let { return it }
        synchronized(locks.computeIfAbsent(name) { Any() }) {
            get<T>(name, raw)?.let { return it }
            return decode().also { put(name, it) }
        }
    }

    companion object {
        /** One cache for every PreferencesStore (screens, widgets, workers read the same file). */
        val shared = DecodedListCache()
    }
}
