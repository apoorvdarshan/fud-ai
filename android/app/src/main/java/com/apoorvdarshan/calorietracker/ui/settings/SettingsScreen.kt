package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.backup.DriveAuthorizationException
import com.apoorvdarshan.calorietracker.backup.DriveAuthorizationFailure
import com.apoorvdarshan.calorietracker.backup.DriveCloudBackupClient
import com.apoorvdarshan.calorietracker.backup.cloudBackupUserMessage
import com.apoorvdarshan.calorietracker.backup.driveConsentCompletion
import com.apoorvdarshan.calorietracker.export.DiaryImportException
import com.apoorvdarshan.calorietracker.export.DiaryImportMode
import com.apoorvdarshan.calorietracker.export.DiaryImportPreview
import com.apoorvdarshan.calorietracker.export.DiaryImporter
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.services.health.HealthAvailabilityMessageKind
import com.apoorvdarshan.calorietracker.services.health.HealthConnectAvailability
import com.apoorvdarshan.calorietracker.services.health.healthAvailabilityMessageKind
import com.apoorvdarshan.calorietracker.ui.about.AboutAppHeader
import com.apoorvdarshan.calorietracker.ui.about.AboutSettingsCategory
import com.apoorvdarshan.calorietracker.ui.about.AboutSettingsRows
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudIconBubble
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.scale.bluetoothScaleSummary
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HealthConnectPermissionAction {
    SYNC, ENERGY_GOALS, DAILY_SUMMARY, HYDRATION
}

private data class PermissionDialogState(
    val message: String,
    val healthAvailability: HealthConnectAvailability? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    nav: NavHostController,
    vm: SettingsViewModel,
    unreadUpdate: String? = null,
    onUpdateChecked: (com.apoorvdarshan.calorietracker.services.update.AndroidUpdateState) -> Unit = {},
    onUpdateRead: (String) -> Unit = {},
    popToRootTick: Int = 0
) {
    val ui by vm.ui.collectAsState()
    val profile = ui.profile
    val latestMeasurement by container.bodyMeasurementRepository.latest.collectAsState(initial = null)

    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }
    var showNutritionImport by remember { mutableStateOf(false) }
    if (showNutritionImport) {
        HealthNutritionImportDialog(container) { showNutritionImport = false }
    }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showClearFoodDialog by remember { mutableStateOf(false) }
    var showDeleteFoodRange by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<DiaryImportPreview?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importingDiary by remember { mutableStateOf(false) }
    var invalidGoalWeightMessage by remember { mutableStateOf<String?>(null) }
    var showMaxPinnedAlert by remember { mutableStateOf(false) }
    var showRebalanceBlockedAlert by remember { mutableStateOf(false) }
    var showAdaptiveLockHint by remember { mutableStateOf(false) }
    var permissionDialog by remember { mutableStateOf<PermissionDialogState?>(null) }
    var showHealthPermissionHelp by remember { mutableStateOf(false) }
    var showDefaultGramsInfo by remember { mutableStateOf(false) }
    var showHealthEnergyGoalsInfo by remember { mutableStateOf(false) }
    var showAdaptiveGoalsInfo by remember { mutableStateOf(false) }
    var showMaintenanceInfo by remember { mutableStateOf(false) }
    // Older profiles use local estimates until their first complete plan.
    val maintenanceFoods by container.foodRepository.entries.collectAsState(initial = emptyList())
    val maintenanceWeights by container.weightRepository.entries.collectAsState(initial = emptyList())
    val learnedMaintenance by produceState<EmpiricalMaintenance?>(null, ui.profile, maintenanceFoods, maintenanceWeights) {
        val profile = ui.profile
        value = if (profile == null || profile.planMaintenance != null) null else withContext(Dispatchers.Default) {
            EmpiricalMaintenance.estimate(profile, maintenanceFoods, maintenanceWeights)
        }
    }
    var showCloudEnableConfirm by remember { mutableStateOf(false) }
    var showCloudRestoreChoice by remember { mutableStateOf(false) }
    var showCloudDeleteConfirm by remember { mutableStateOf(false) }
    var cloudBackupError by remember { mutableStateOf<String?>(null) }
    var selectedCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchTarget by rememberSaveable { mutableStateOf(SettingsTarget.TOP) }
    val focus = LocalFocusManager.current
    var handledRootTick by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(popToRootTick) {
        if (popToRootTick != handledRootTick) {
            handledRootTick = popToRootTick
            selectedCategory = null
            query = ""
            searchTarget = SettingsTarget.TOP
            focus.clearFocus()
        }
    }
    // The voice assistant opens a section through the app navigator and reads back which
    // one is on screen.
    val pendingVoiceSection by container.navigator.pendingSettingsSection.collectAsState()
    LaunchedEffect(pendingVoiceSection) {
        pendingVoiceSection?.let { section ->
            searchTarget = SettingsTarget.TOP
            focus.clearFocus()
            selectedCategory = SettingsCategory.forVoiceSection(section)
            container.navigator.pendingSettingsSection.value = null
        }
    }
    LaunchedEffect(selectedCategory) {
        container.navigator.settingsSection.value = selectedCategory?.voiceSection
    }
    DisposableEffect(Unit) {
        onDispose { container.navigator.settingsSection.value = null }
    }
    // A new query starts at its first match. Returning from a result keeps the list position.
    val settingsHomeScrollState = rememberSaveable(query, saver = ScrollState.Saver) { ScrollState(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(settingsHomeScrollState, keyboard, focus) {
        settingsHomeScrollState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                keyboard?.hide()
                focus.clearFocus()
            }
        }
    }
    val settingsDetailScrollState = remember(selectedCategory) { ScrollState(initial = 0) }
    // Saveable: a rotation while the Health Connect permission screen is open must not
    // reset this to null, which made the result default to SYNC instead of HYDRATION.
    var pendingHealthPermissionAction by rememberSaveable { mutableStateOf<HealthConnectPermissionAction?>(null) }
    val activityContext = LocalContext.current
    val resources = LocalResources.current
    val settingsScope = rememberCoroutineScope()
    val hydrationSync by container.prefs.hydrationSyncEnabled.collectAsState(initial = false)
    val geminiTimeout by container.prefs.geminiTimeoutSeconds.collectAsState(initial = 0)
    val hideVoiceShortcut by container.prefs.hideVoiceShortcut.collectAsState(initial = false)
    val hapticsEnabled by container.hapticsEnabled.collectAsState()
    val hideBarcodePhoto by container.prefs.hideBarcodePhoto.collectAsState(initial = false)
    val importReadFailedMessage = stringResource(R.string.import_read_failed)
    val importTooLargeMessage = stringResource(R.string.import_file_too_large)
    val cloudBackupSignInFailed = stringResource(R.string.cloud_backup_sign_in_failed)
    val cloudBackupUnregistered = stringResource(R.string.cloud_backup_sign_in_unregistered)
    val driveSignInError: (Throwable) -> String = { error ->
        if ((error as? DriveAuthorizationException)?.kind == DriveAuthorizationFailure.UNREGISTERED_ANDROID_CLIENT) {
            cloudBackupUnregistered
        } else {
            cloudBackupSignInFailed
        }
    }
    val cloudBackupFailed = stringResource(R.string.error_title)
    val cloudBackupNoSpace = stringResource(R.string.cloud_backup_restore_no_space)
    val cloudBackupFailure: (Throwable) -> String = {
        cloudBackupUserMessage(activityContext, it, cloudBackupFailed, cloudBackupNoSpace)
    }
    val cloudBackup by container.cloudBackup.ui.collectAsState()
    LaunchedEffect(selectedCategory) {
        if (selectedCategory == SettingsCategory.DATA_MANAGEMENT) {
            container.cloudBackup.refresh()
        }
    }
    val finishDriveSignIn: () -> Unit = {
        settingsScope.launch {
            container.cloudBackup.refresh()
            if (container.cloudBackup.ui.value.existingCloudBackup) {
                showCloudRestoreChoice = true
            } else {
                container.cloudBackup.enableAfterAuth(restoreIfPresent = false)
                    .onFailure { cloudBackupError = cloudBackupFailure(it) }
            }
        }
    }
    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            cloudBackupError = cloudBackupSignInFailed
            return@rememberLauncherForActivityResult
        }
        settingsScope.launch {
            val activity = activityContext as? Activity
            if (activity == null) {
                cloudBackupError = cloudBackupSignInFailed
                return@launch
            }
            val message = driveConsentCompletion(cloudBackupUnregistered, cloudBackupSignInFailed) {
                container.cloudBackup.finishAuthorization(activity, result.data)
            }
            if (message == null) finishDriveSignIn() else cloudBackupError = message
        }
    }
    val continueDriveAuth: (android.accounts.Account) -> Unit = { account ->
        val activity = activityContext as? Activity
        if (activity == null) {
            cloudBackupError = cloudBackupSignInFailed
        } else {
            settingsScope.launch {
                runCatching { container.cloudBackup.authorize(activity, account) }
                    .onSuccess { outcome ->
                        when (outcome) {
                            is DriveCloudBackupClient.AuthOutcome.Token -> finishDriveSignIn()
                            is DriveCloudBackupClient.AuthOutcome.Resolution -> {
                                driveAuthLauncher.launch(
                                    IntentSenderRequest.Builder(outcome.intentSender).build()
                                )
                            }
                        }
                    }
                    .onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        cloudBackupError = driveSignInError(it)
                    }
            }
        }
    }
    val driveAccountPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            cloudBackupError = cloudBackupSignInFailed
            return@rememberLauncherForActivityResult
        }
        val account = container.cloudBackup.accountFromPickerResult(result.data)
        if (account == null) {
            cloudBackupError = cloudBackupSignInFailed
        } else {
            continueDriveAuth(account)
        }
    }
    val startDriveSignIn: () -> Unit = {
        runCatching {
            driveAccountPickerLauncher.launch(container.cloudBackup.accountPickerIntent())
        }.onFailure { cloudBackupError = driveSignInError(it) }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        settingsScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = activityContext.contentResolver.openInputStream(uri)?.use { input -> input.readBytes() }
                        ?: throw IllegalArgumentException(importReadFailedMessage)
                    if (bytes.size > DiaryImporter.MAXIMUM_FILE_SIZE) {
                        throw IllegalArgumentException(importTooLargeMessage)
                    }
                    DiaryImporter.parse(bytes.toString(Charsets.UTF_8))
                }
            }
            importPreview = result.getOrNull()
            importError = result.exceptionOrNull()?.let {
                (it as? DiaryImportException)?.userMessage(activityContext) ?: it.localizedMessage ?: importReadFailedMessage
            }
            showImportSheet = true
        }
    }

    // Notifications: API 33+ requires runtime POST_NOTIFICATIONS. We only flip the
    // pref to true if the user actually grants. Denial leaves the toggle off so
    // the UI never lies about whether notifications can fire.
    val notifDeniedMsg = stringResource(R.string.settings_notifications_denied)
    val healthDeniedMsg = stringResource(R.string.settings_health_denied)
    val healthUnavailableMsg = stringResource(R.string.settings_health_unavailable)
    val healthProfileUnsupportedMsg = stringResource(R.string.settings_health_profile_unsupported)
    val healthSystemUnavailableMsg = stringResource(R.string.settings_health_system_unavailable)

    fun healthAvailabilityMessage(availability: HealthConnectAvailability): String =
        when (healthAvailabilityMessageKind(availability)) {
            HealthAvailabilityMessageKind.PROFILE_UNSUPPORTED -> healthProfileUnsupportedMsg
            HealthAvailabilityMessageKind.PROVIDER_UPDATE_REQUIRED -> healthUnavailableMsg
            HealthAvailabilityMessageKind.SYSTEM_UNAVAILABLE -> healthSystemUnavailableMsg
            null -> healthDeniedMsg
        }

    fun showHealthAvailabilityDialog() {
        val availability = container.health.availability()
        permissionDialog = PermissionDialogState(
            message = healthAvailabilityMessage(availability),
            healthAvailability = availability
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.setNotificationsEnabled(true)
        else permissionDialog = PermissionDialogState(notifDeniedMsg)
    }

    val photoSaveDeniedMsg = stringResource(R.string.photo_save_permission_denied)
    val gallerySavePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.setSaveMealPhotosToGallery(true)
        else permissionDialog = PermissionDialogState(photoSaveDeniedMsg)
    }

    fun onSavePhotosToGalleryChanged(enabled: Boolean) {
        if (!enabled) {
            vm.setSaveMealPhotosToGallery(false)
            return
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(activityContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            gallerySavePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            vm.setSaveMealPhotosToGallery(true)
        }
    }

    // Health Connect honors partial grants: any granted permission connects the app, and
    // each direction is gated on its own permission downstream (issue #91). The SYNC toggle
    // accepts any grant; ENERGY_GOALS still needs the energy reads, which its VM re-checks.
    val healthConnectLauncher = rememberLauncherForActivityResult(
        contract = container.health.permissionRequestContract()
    ) { granted ->
        val action = pendingHealthPermissionAction ?: HealthConnectPermissionAction.SYNC
        pendingHealthPermissionAction = null
        if (action == HealthConnectPermissionAction.HYDRATION) {
            if (granted.containsAll(container.health.hydrationWritePermissions)) {
                settingsScope.launch {
                    container.waterRepository.setHealthSync(true)
                    // A hydration-only grant is a connection on its own.
                    vm.setHealthConnectEnabled(true)
                }
            } else {
                showHealthPermissionHelp = true
            }
            return@rememberLauncherForActivityResult
        }
        if (granted.any { it in container.health.permissions }) {
            when (action) {
                HealthConnectPermissionAction.SYNC -> vm.setHealthConnectEnabled(true)
                HealthConnectPermissionAction.ENERGY_GOALS -> vm.setHealthEnergyGoalsEnabled(true)
                HealthConnectPermissionAction.DAILY_SUMMARY -> vm.setDailySummaryEnabled(true)
                HealthConnectPermissionAction.HYDRATION -> Unit
            }
        } else {
            showHealthPermissionHelp = true
        }
    }

    fun openHealthConnectAccess() {
        runCatching { activityContext.startActivity(container.health.manageAccessIntent()) }
            .onFailure { showHealthAvailabilityDialog() }
    }

    fun openHealthConnectStore() {
        if (!container.health.openPlayStore()) {
            permissionDialog = PermissionDialogState(healthUnavailableMsg)
        }
    }

    fun onNotificationsToggle(enabled: Boolean) {
        if (!enabled) {
            vm.setNotificationsEnabled(false)
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            vm.setNotificationsEnabled(true)
        } else {
            val granted = ContextCompat.checkSelfPermission(
                activityContext, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) vm.setNotificationsEnabled(true)
            else notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun onDailySummaryToggle(enabled: Boolean) {
        if (!enabled) {
            vm.setDailySummaryEnabled(false)
            return
        }
        // The existing notification remains available without Health Connect.
        // When Health is connected, request background read only for this opt-in
        // so its scheduled alarm can replace the static text with measured burn.
        if (!ui.healthConnectEnabled || !container.health.isAvailable()) {
            vm.setDailySummaryEnabled(true)
            return
        }
        pendingHealthPermissionAction = HealthConnectPermissionAction.DAILY_SUMMARY
        healthConnectLauncher.launch(container.health.dailySummaryPermissions)
    }

    fun onHealthConnectToggle(enabled: Boolean) {
        if (!enabled) {
            vm.setHealthConnectEnabled(false)
            return
        }
        if (!container.health.isAvailable()) {
            showHealthAvailabilityDialog()
            return
        }
        // Don't pre-check granted state — Health Connect's contract handles the
        // already-granted case by returning the full set immediately.
        pendingHealthPermissionAction = HealthConnectPermissionAction.SYNC
        healthConnectLauncher.launch(
            if (ui.dailySummaryEnabled) container.health.dailySummaryPermissions
            else container.health.connectPermissions
        )
    }

    fun onHealthEnergyGoalsToggle(enabled: Boolean) {
        if (!enabled) {
            vm.setHealthEnergyGoalsEnabled(false)
            return
        }
        if (!container.health.isAvailable()) {
            showHealthAvailabilityDialog()
            return
        }
        pendingHealthPermissionAction = HealthConnectPermissionAction.ENERGY_GOALS
        healthConnectLauncher.launch(container.health.connectPermissions)
    }

    fun openBatteryOptimizationSettings() {
        val intents = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${activityContext.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        for (intent in intents) {
            if (runCatching { activityContext.startActivity(intent) }.isSuccess) return
        }
    }

    BackHandler(enabled = selectedCategory == null && query.isNotEmpty()) {
        focus.clearFocus()
        query = ""
    }
    BackHandler(enabled = selectedCategory != null) {
        selectedCategory = null
    }

    CompositionLocalProvider(LocalSettingsTarget provides searchTarget) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // The page scrolls on under the tab bar to the bottom edge.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    ) { padding ->
        if (selectedCategory == null) {
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .padding(horizontal = 16.dp).padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingsSearchBar(query) { query = it }
                SettingsCategoryHub(
                    hasUnreadUpdate = unreadUpdate != null,
                    query = query,
                    modifier = Modifier.fillMaxSize().verticalScroll(settingsHomeScrollState)
                        .padding(bottom = BottomNavScrollPadding)
                ) { category, target ->
                    focus.clearFocus()
                    if (target.route != null) nav.navigate(target.route)
                    else {
                        searchTarget = target
                        selectedCategory = category
                    }
                }
            }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(settingsDetailScrollState)
                .padding(16.dp)
                .padding(bottom = BottomNavScrollPadding),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            SettingsCategoryHeader(
                category = selectedCategory!!,
                onBack = { selectedCategory = null }
            )

            // A fresh activity gets a new ViewModel whose snapshot is still loading; wait
            // for it rather than briefly showing every switch at its default. Pages that
            // load their own data (voice, AI Access, About) don't wait on it.
            if (!ui.settingsLoaded && selectedCategory!!.readsSettingsSnapshot) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }
            if (selectedCategory == SettingsCategory.PERSONAL_INFO) {
                PersonalInfoSettings(ui, vm, nav, latestMeasurement) { sheet = it }
            }

            if (selectedCategory == SettingsCategory.GOALS_NUTRITION) {
                GoalSettings(
                    ui, vm, nav, learnedMaintenance,
                    onHealthEnergyGoalsToggle = ::onHealthEnergyGoalsToggle,
                    onAdaptiveLockHint = { showAdaptiveLockHint = true },
                    onHealthEnergyGoalsInfo = { showHealthEnergyGoalsInfo = true },
                    onAdaptiveGoalsInfo = { showAdaptiveGoalsInfo = true },
                    onMaintenanceInfo = { showMaintenanceInfo = true },
                    onSheet = { sheet = it }
                )
            }

            if (selectedCategory == SettingsCategory.APP_PREFERENCES) {
                AppPreferenceSettings(
                    ui, vm, nav, container, settingsScope,
                    hideVoiceShortcut = hideVoiceShortcut,
                    hapticsEnabled = hapticsEnabled,
                    hideBarcodePhoto = hideBarcodePhoto,
                    onDefaultGramsInfo = { showDefaultGramsInfo = true },
                    onSavePhotosToGalleryChanged = ::onSavePhotosToGalleryChanged
                )
            }

            if (selectedCategory == SettingsCategory.TRACKING_NOTIFICATIONS) {
                TrackingSettings(
                    ui, vm, container,
                    onNotificationsToggle = ::onNotificationsToggle,
                    onDailySummaryToggle = ::onDailySummaryToggle,
                    openBatteryOptimizationSettings = ::openBatteryOptimizationSettings,
                    onSheet = { sheet = it }
                )
            }

            if (selectedCategory == SettingsCategory.WORKOUT) {
                WorkoutSettings(ui, vm)
            }

            if (selectedCategory == SettingsCategory.AI_ACCESS) {
                AiAccessSettings(container)
            }

            if (selectedCategory == SettingsCategory.AI_PROVIDERS) {
                AiProviderSettings(ui, vm, geminiTimeout, { selectedCategory = SettingsCategory.AI_ACCESS }) { sheet = it }
            }

            if (selectedCategory == SettingsCategory.SPEECH_TO_TEXT) {
                SpeechProviderSettings(ui, vm)
            }

            if (selectedCategory == SettingsCategory.VOICE_ASSISTANT) {
                VoiceAssistantSettings(
                    container = container,
                    onOpenAiProviders = {
                        searchTarget = SettingsTarget.KEYS
                        selectedCategory = SettingsCategory.AI_PROVIDERS
                    }
                )
            }

            // Section 6 — Health & Data (matches iOS Section "Health & Data")
            if (selectedCategory == SettingsCategory.HEALTH_DATA) {
            SectionCard {
                ToggleRow(stringResource(R.string.settings_health_connect), ui.healthConnectEnabled, icon = Icons.Outlined.Favorite, onChange = ::onHealthConnectToggle)
                HorizontalDivider()
                // Available before the main connection: a user who only wants water
                // sharing must not first have to grant an unrelated permission.
                ToggleRow(
                    stringResource(R.string.settings_health_water_sync), hydrationSync, icon = Icons.Outlined.Favorite,
                    onChange = { enabled ->
                        if (enabled) {
                            // The row is reachable before the main connection, so check
                            // availability here too: a missing provider or a refused launch
                            // must show the availability dialog, not close the app.
                            if (!container.health.isAvailable()) {
                                showHealthAvailabilityDialog()
                                return@ToggleRow
                            }
                            runCatching {
                                pendingHealthPermissionAction = HealthConnectPermissionAction.HYDRATION
                                healthConnectLauncher.launch(container.health.hydrationWritePermissions)
                            }.onFailure { showHealthAvailabilityDialog() }
                        } else {
                            settingsScope.launch { container.waterRepository.setHealthSync(false) }
                        }
                    }
                )
                Text(stringResource(R.string.settings_health_water_sync_note), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.health_import_title),
                    stringResource(R.string.health_import_action),
                    icon = Icons.Outlined.Favorite
                ) { showNutritionImport = true }
                if (ui.healthConnectEnabled && !ui.workoutHealthWriteGranted) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_workout_health_access),
                        stringResource(R.string.settings_grant_permission),
                        icon = Icons.Outlined.LocalFireDepartment
                    ) {
                        pendingHealthPermissionAction = HealthConnectPermissionAction.SYNC
                        healthConnectLauncher.launch(container.health.connectPermissions)
                    }
                }
                // Optional Exercise read imports other apps' workouts (Garmin Connect, Strava, …)
                // into Workouts and Progress. Everything else works without it.
                if (ui.healthConnectEnabled && ui.healthExerciseAccessMissing) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_health_exercise_access),
                        stringResource(R.string.settings_grant_permission),
                        icon = Icons.Outlined.FitnessCenter
                    ) {
                        pendingHealthPermissionAction = HealthConnectPermissionAction.SYNC
                        healthConnectLauncher.launch(container.health.exerciseImportPermissions)
                    }
                }
                // Users who connected before history access was requested only see weigh-ins
                // from 30 days before their first grant; granting it re-runs the import.
                if (ui.healthConnectEnabled && ui.healthHistoryAccessMissing) {
                    HorizontalDivider()
                    SettingRow(
                        stringResource(R.string.settings_health_history_access),
                        stringResource(R.string.settings_grant_permission),
                        icon = Icons.Outlined.MonitorWeight
                    ) {
                        pendingHealthPermissionAction = HealthConnectPermissionAction.SYNC
                        healthConnectLauncher.launch(container.health.connectPermissions)
                    }
                }
                HorizontalDivider()
                SettingRow(
                    stringResource(R.string.settings_manage_health_access),
                    stringResource(R.string.settings_permissions),
                    icon = Icons.Outlined.Link,
                    onClick = ::openHealthConnectAccess
                )
            }
            // Reads the weight straight from a Bluetooth scale; no Health Connect involved.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val bluetoothScale by container.bluetoothScale.state.collectAsState()
                SectionCard {
                    SettingRow(
                        stringResource(R.string.bluetooth_scale_title),
                        bluetoothScaleSummary(bluetoothScale),
                        icon = Icons.Outlined.MonitorWeight
                    ) { nav.navigate(FudAIRoutes.BLUETOOTH_SCALE) { launchSingleTop = true } }
                }
                Text(
                    stringResource(R.string.bluetooth_scale_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            }

            if (selectedCategory == SettingsCategory.DATA_MANAGEMENT) {
            SectionCard {
                ToggleRow(
                    label = stringResource(R.string.cloud_backup_title),
                    checked = cloudBackup.enabled,
                    icon = Icons.Outlined.CloudUpload,
                    onChange = { on ->
                        if (on) showCloudEnableConfirm = true
                        else settingsScope.launch {
                            container.cloudBackup.disable(activityContext as? Activity)
                        }
                    }
                )
                if (cloudBackup.accountEmail != null) {
                    Text(
                        stringResource(R.string.cloud_backup_signed_in, cloudBackup.accountEmail!!),
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                    )
                }
                cloudBackup.lastAt?.let { last ->
                    Text(
                        stringResource(R.string.cloud_backup_last, last.take(16).replace('T', ' ')),
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                    )
                }
                Text(
                    stringResource(R.string.cloud_backup_footer),
                    modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
                if (cloudBackup.enabled || cloudBackup.accountEmail != null) {
                    HorizontalDivider()
                    if (cloudBackup.enabled) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !cloudBackup.busy) {
                                    settingsScope.launch {
                                        container.cloudBackup.backupNow()
                                            .onFailure { cloudBackupError = cloudBackupFailure(it) }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.cloud_backup_now),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !cloudBackup.busy) {
                                    settingsScope.launch {
                                        container.cloudBackup.restoreNow()
                                            .onFailure { cloudBackupError = cloudBackupFailure(it) }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.cloud_backup_restore_now),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        HorizontalDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !cloudBackup.busy) {
                                    showCloudDeleteConfirm = true
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.cloud_backup_delete),
                                color = Color(0xFFFF3B30),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        HorizontalDivider()
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !cloudBackup.busy) {
                                settingsScope.launch {
                                    container.cloudBackup.signOut(activityContext as? Activity)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.cloud_backup_sign_out),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    HorizontalDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !cloudBackup.busy) {
                                settingsScope.launch {
                                    container.cloudBackup.signOut(activityContext as? Activity)
                                    startDriveSignIn()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.cloud_backup_switch_account),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                if (cloudBackup.busy) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            }
            SectionCard(target = SettingsTarget.TRANSFER) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showExportSheet = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FudIconBubble(icon = Icons.Outlined.IosShare, size = 22.dp, iconSize = 14.dp, tint = AppColors.Calorie)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.export_diary_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            importFileLauncher.launch(arrayOf("application/json", "text/plain"))
                        }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FudIconBubble(icon = Icons.Outlined.Download, size = 22.dp, iconSize = 14.dp, tint = AppColors.Calorie)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.import_diary_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            SectionCard(target = SettingsTarget.DELETION) {
                TextButton(onClick = { showDeleteFoodRange = true }) {
                    Text(stringResource(R.string.delete_food_by_date))
                }
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showClearFoodDialog = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val warning = Color(0xFFFF9500)
                    FudIconBubble(icon = Icons.Outlined.DeleteSweep, size = 22.dp, iconSize = 14.dp, tint = warning)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.settings_clear_food_log),
                        color = warning,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showDeleteDialog = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val destructive = Color(0xFFFF3B30)
                    FudIconBubble(icon = Icons.Outlined.DeleteForever, size = 22.dp, iconSize = 14.dp, tint = destructive)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.settings_delete_all_data),
                        color = destructive,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            StorageSettingsCard(container.storageMaintenance)
            }

            // App information and support actions are first-class Settings destinations.
            selectedCategory?.aboutCategory?.let { aboutCategory ->
                if (aboutCategory == AboutSettingsCategory.APP_UPDATES) {
                    LaunchedEffect(unreadUpdate) { unreadUpdate?.let(onUpdateRead) }
                    SectionCard { AboutAppHeader() }
                }

                SectionCard {
                    AboutSettingsRows(aboutCategory, billing = container.billing, onUpdateChecked = onUpdateChecked)
                }
            }

        }
    }
    }

    if (showExportSheet) {
        ExportDiarySheet(
            container = container,
            profile = profile,
            onDismiss = { showExportSheet = false },
        )
    }

    if (showImportSheet) {
        ImportDiarySheet(
            preview = importPreview,
            error = importError,
            importing = importingDiary,
            onDismiss = {
                showImportSheet = false
                importPreview = null
                importError = null
            },
            onImport = { mode: DiaryImportMode ->
                importPreview?.let { selected ->
                    settingsScope.launch {
                        importingDiary = true
                        runCatching {
                            val current = container.foodRepository.entries.first()
                            val updated = withContext(Dispatchers.Default) {
                                DiaryImporter.applying(selected, current, mode)
                            }
                            container.foodRepository.replaceFromImport(updated)
                            container.waterRepository.importDiary(selected, mode)
                        }.onSuccess {
                            showImportSheet = false
                            importPreview = null
                            importError = null
                            permissionDialog = PermissionDialogState(
                                resources.getString(
                                    R.string.import_diary_success,
                                    selected.entries.size + selected.waterEntries.size
                                )
                            )
                        }.onFailure { error ->
                            importError = error.localizedMessage ?: importReadFailedMessage
                        }
                        importingDiary = false
                    }
                }
            },
        )
    }

    sheet?.let { s ->
        SettingsSheets(
            sheet = s,
            ui = ui,
            vm = vm,
            onDismiss = { sheet = null },
            onInvalidGoalWeight = { invalidGoalWeightMessage = it },
            onRebalanceBlocked = { showRebalanceBlockedAlert = true }
        )
    }

    if (showDeleteFoodRange) {
        DeleteFoodRangeDialog(container.foodRepository) { showDeleteFoodRange = false }
    }
    if (showClearFoodDialog) {
        FudGlassDialog(onDismissRequest = { showClearFoodDialog = false }) {
            Text(stringResource(R.string.settings_clear_food_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_clear_food_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_clear),
                onPrimary = {
                    vm.clearFoodLog()
                    showClearFoodDialog = false
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showClearFoodDialog = false },
                destructive = true
            )
        }
    }

    if (showCloudEnableConfirm) {
        FudGlassDialog(onDismissRequest = { showCloudEnableConfirm = false }) {
            Text(stringResource(R.string.cloud_backup_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.cloud_backup_enable_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.cloud_backup_turn_on),
                onPrimary = {
                    showCloudEnableConfirm = false
                    startDriveSignIn()
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showCloudEnableConfirm = false }
            )
        }
    }

    if (showCloudRestoreChoice) {
        FudGlassDialog(onDismissRequest = { showCloudRestoreChoice = false }) {
            Text(stringResource(R.string.cloud_backup_restore_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.cloud_backup_restore_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.cloud_backup_restore),
                onPrimary = {
                    showCloudRestoreChoice = false
                    settingsScope.launch {
                        container.cloudBackup.enableAfterAuth(restoreIfPresent = true)
                            .onFailure { cloudBackupError = cloudBackupFailure(it) }
                    }
                },
                dismissText = stringResource(R.string.cloud_backup_keep),
                onDismiss = {
                    showCloudRestoreChoice = false
                    settingsScope.launch {
                        container.cloudBackup.enableAfterAuth(restoreIfPresent = false)
                            .onFailure { cloudBackupError = cloudBackupFailure(it) }
                    }
                }
            )
        }
    }

    if (showCloudDeleteConfirm) {
        FudGlassDialog(onDismissRequest = { showCloudDeleteConfirm = false }) {
            Text(stringResource(R.string.cloud_backup_delete), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.cloud_backup_delete_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    showCloudDeleteConfirm = false
                    settingsScope.launch {
                        container.cloudBackup.deleteCloudBackup()
                            .onFailure { cloudBackupError = cloudBackupFailure(it) }
                    }
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showCloudDeleteConfirm = false },
                destructive = true
            )
        }
    }

    cloudBackupError?.let { message ->
        FudGlassDialog(onDismissRequest = { cloudBackupError = null }) {
            Text(stringResource(R.string.cloud_backup_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(message, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { cloudBackupError = null },
                dismissText = null,
                onDismiss = { cloudBackupError = null }
            )
        }
    }

    if (showDeleteDialog) {
        val context = LocalContext.current
        FudGlassDialog(onDismissRequest = { showDeleteDialog = false }) {
            Text(stringResource(R.string.settings_delete_all_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_delete_all_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    vm.deleteAllData {
                        showDeleteDialog = false
                        (context as? android.app.Activity)?.recreate()
                    }
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showDeleteDialog = false },
                destructive = true
            )
        }
    }

    if (showMaxPinnedAlert) {
        FudGlassDialog(onDismissRequest = { showMaxPinnedAlert = false }) {
            Text(stringResource(R.string.settings_max_pinned_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_max_pinned_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showMaxPinnedAlert = false }
            )
        }
    }

    if (showRebalanceBlockedAlert) {
        FudGlassDialog(onDismissRequest = { showRebalanceBlockedAlert = false }) {
            Text(stringResource(R.string.settings_rebalance_blocked_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_rebalance_blocked_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showRebalanceBlockedAlert = false }
            )
        }
    }

    if (showAdaptiveLockHint) {
        FudGlassDialog(onDismissRequest = { showAdaptiveLockHint = false }) {
            Text(stringResource(R.string.settings_adaptive_locks_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_adaptive_locks_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showAdaptiveLockHint = false }
            )
        }
    }

    if (showDefaultGramsInfo) {
        FudGlassDialog(onDismissRequest = { showDefaultGramsInfo = false }) {
            Text(stringResource(R.string.settings_default_to_grams), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_default_to_grams_info),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showDefaultGramsInfo = false }
            )
        }
    }

    if (showHealthEnergyGoalsInfo) {
        FudGlassDialog(onDismissRequest = { showHealthEnergyGoalsInfo = false }) {
            Text(stringResource(R.string.settings_energy_goals), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_energy_goals_info),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showHealthEnergyGoalsInfo = false }
            )
        }
    }

    if (showMaintenanceInfo) {
        FudGlassDialog(onDismissRequest = { showMaintenanceInfo = false }) {
            Text(stringResource(R.string.settings_estimated_maintenance), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            val learned = learnedMaintenance
            Text(
                if (ui.profile?.planMaintenance != null) {
                    stringResource(R.string.plan_maintenance_info)
                } else if (learned != null) {
                    stringResource(
                        R.string.settings_estimated_maintenance_learned_info,
                        learned.windowDays, energyText(ui.profile?.tdee?.toInt() ?: 0)
                    )
                } else {
                    stringResource(R.string.settings_estimated_maintenance_info)
                },
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showMaintenanceInfo = false }
            )
        }
    }

    if (showAdaptiveGoalsInfo) {
        FudGlassDialog(onDismissRequest = { showAdaptiveGoalsInfo = false }) {
            Text(stringResource(R.string.settings_adaptive_goals), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.settings_adaptive_goals_info),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showAdaptiveGoalsInfo = false }
            )
        }
    }

    val energyAlertTitle = ui.healthEnergyGoalAlertTitle
    val energyAlertMessage = ui.healthEnergyGoalAlertMessage
    if (energyAlertTitle != null && energyAlertMessage != null) {
        FudGlassDialog(onDismissRequest = { vm.dismissHealthEnergyGoalAlert() }) {
            Text(energyAlertTitle, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                energyAlertMessage,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { vm.dismissHealthEnergyGoalAlert() }
            )
        }
    }

    val adaptiveAlertTitle = ui.adaptiveGoalAlertTitle
    val adaptiveAlertMessage = ui.adaptiveGoalAlertMessage
    if (adaptiveAlertTitle != null && adaptiveAlertMessage != null) {
        FudGlassDialog(onDismissRequest = { vm.dismissAdaptiveGoalAlert() }) {
            Text(adaptiveAlertTitle, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                adaptiveAlertMessage,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { vm.dismissAdaptiveGoalAlert() }
            )
        }
    }

    invalidGoalWeightMessage?.let { msg ->
        FudGlassDialog(onDismissRequest = { invalidGoalWeightMessage = null }) {
            Text(stringResource(R.string.settings_invalid_goal_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(msg, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { invalidGoalWeightMessage = null }
            )
        }
    }

    permissionDialog?.let { dialog ->
        val getHealthConnectLabel = stringResource(R.string.settings_get_health_connect)
        val manageHealthLabel = stringResource(R.string.settings_manage_health_access)
        val (primaryText, onPrimary) = when (dialog.healthAvailability) {
            HealthConnectAvailability.PROVIDER_UPDATE_REQUIRED -> getHealthConnectLabel to {
                permissionDialog = null
                openHealthConnectStore()
            }
            HealthConnectAvailability.UNAVAILABLE -> manageHealthLabel to {
                permissionDialog = null
                openHealthConnectAccess()
            }
            else -> stringResource(R.string.action_ok) to { permissionDialog = null }
        }
        val dismissForUnavailable = dialog.healthAvailability == HealthConnectAvailability.UNAVAILABLE
        FudGlassDialog(onDismissRequest = { permissionDialog = null }) {
            Text(stringResource(R.string.settings_permission_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(dialog.message, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            FudGlassDialogActions(
                primaryText = primaryText,
                onPrimary = onPrimary,
                dismissText = if (dismissForUnavailable) getHealthConnectLabel else null,
                onDismiss = if (dismissForUnavailable) {
                    {
                        permissionDialog = null
                        openHealthConnectStore()
                    }
                } else {
                    null
                }
            )
        }
    }

    if (showHealthPermissionHelp) {
        FudGlassDialog(onDismissRequest = { showHealthPermissionHelp = false }) {
            Text(stringResource(R.string.settings_permission_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(healthDeniedMsg, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            FudGlassDialogActions(
                primaryText = stringResource(R.string.settings_manage_health_access),
                onPrimary = {
                    showHealthPermissionHelp = false
                    openHealthConnectAccess()
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showHealthPermissionHelp = false }
            )
        }
    }
}
