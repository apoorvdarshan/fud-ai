package com.apoorvdarshan.calorietracker.ui.home
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.ai.openBackups
import com.apoorvdarshan.calorietracker.services.ai.openHostedAi
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalDragOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import com.apoorvdarshan.calorietracker.ui.components.amountText
import com.apoorvdarshan.calorietracker.ui.components.homeNumber
import java.util.UUID
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.debug.SampleDataSeeder
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.FoodPlanning
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.rememberMealSharer
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.FoodLogMethodDefaultGroupIcon
import com.apoorvdarshan.calorietracker.models.displayName
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.models.QuickActionRequest
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.components.MacroBarStyle
import com.apoorvdarshan.calorietracker.ui.components.MacroLoadingBar
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.WeekEnergyStrip
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavDockedControlPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.nutrientColor
import com.apoorvdarshan.calorietracker.ui.voice.VoiceAssistantButton
import com.apoorvdarshan.calorietracker.ui.progress.WeightForecastFormat
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface AddMenuDestination {
    data class FoodGroup(val index: Int) : AddMenuDestination
    data object Water : AddMenuDestination
    data object Fasting : AddMenuDestination
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    quickActionRequest: QuickActionRequest? = null,
    onQuickActionHandled: (Long) -> Unit = {}
) {
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshDailySteps()
                vm.bumpBurnRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val shareMeals = rememberMealSharer(container)
    val ctx = LocalContext.current
    val weekStartsOnMonday by container.prefs.weekStartsOnMonday.collectAsState(initial = true)
    val allEntries by container.foodRepository.entries.collectAsState(initial = emptyList())

    var showText by rememberSaveable { mutableStateOf(false) }
    var showVoice by rememberSaveable { mutableStateOf(false) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    var savedMealsTab by remember { mutableStateOf<SavedTab?>(null) }
    var showBarcodeScanner by rememberSaveable { mutableStateOf(false) }
    var showCopyFromDay by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var addMenuDestination by remember { mutableStateOf<AddMenuDestination?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<FoodEntry?>(null) }
    var selectedFoodIds by remember { mutableStateOf<Set<UUID>>(emptySet()) }
    val selectionMode = selectedFoodIds.isNotEmpty()
    var showNutritionDetail by remember { mutableStateOf(false) }
    var showCalorieBreakdown by remember { mutableStateOf(false) }
    var showCustomWaterLog by remember { mutableStateOf(false) }
    var showFastingStart by remember { mutableStateOf(false) }
    var editingFast by remember { mutableStateOf<FastingSession?>(null) }
    var pendingDiaryDeletion by remember { mutableStateOf<HomeDiaryItem?>(null) }
    var showFastingQuickActionDisabled by remember { mutableStateOf(false) }

    var showCameraCapture by rememberSaveable { mutableStateOf(false) }
    var showMultiPhotoCapture by rememberSaveable { mutableStateOf(false) }
    val captureDraft: PhotoCaptureDraftViewModel = viewModel(
        key = PhotoCaptureDraftViewModel.ownerKey,
        factory = PhotoCaptureDraftViewModel.factory(ctx)
    )
    val scope = rememberCoroutineScope()
    var mealPhotoLimit by rememberSaveable { mutableStateOf(AIProvider.DEFAULT_MEAL_PHOTO_LIMIT) }
    // Hosted AI sets the limit, so the review sheet names it (#801).
    var hostedPhotoLimit by rememberSaveable { mutableStateOf(false) }

    // AI Access can change between captures (free scans ending, a new plan, Settings), so the
    // limit is read again whenever the camera or the photo picker starts (#801).
    suspend fun refreshMealPhotoLimit(): Int {
        hostedPhotoLimit = container.prefs.aiAccessMode.first() == AiAccessMode.HOSTED
        // Hosted AI takes 3 photos on the free scans and 10 with Plus or Pro.
        val limit = container.prefs.mealPhotoCaptureLimit(
            container.keyStore,
            hasHostedPlan = container.billing.entitlement.value.isEntitled
        )
        mealPhotoLimit = limit
        captureDraft.setMaxImages(limit)
        return limit
    }
    // Also whenever AI Access or the plan changes: a pending plan purchase can turn hosted on
    // while the review sheet is open, RevenueCat can answer after capture started (just after
    // launch), and the Analyze check needs the current limit (#801).
    val aiAccessMode by container.prefs.aiAccessMode.collectAsState(initial = null)
    val entitlement by container.billing.entitlement.collectAsState()
    LaunchedEffect(aiAccessMode, entitlement.isEntitled) { refreshMealPhotoLimit() }
    val pendingCaptureImageBytes by captureDraft.images.collectAsState()
    val captureDraftBusy by captureDraft.busy.collectAsState()
    val captureDraftError by captureDraft.error.collectAsState()
    val draftPrefs = remember(ctx) { ctx.getSharedPreferences("food-entry-draft", android.content.Context.MODE_PRIVATE) }
    var captureNote by remember { mutableStateOf(draftPrefs.getString("note", "").orEmpty()) }
    var captureProgressiveMeal by rememberSaveable { mutableStateOf(false) }

    fun clearCaptureDraft() {
        captureDraft.clear()
        captureNote = ""
        draftPrefs.edit().remove("note").remove("barcode").apply()
        captureProgressiveMeal = false
    }
    var isImportingPhotos by rememberSaveable { mutableStateOf(false) }
    val photoImportFailedMessage = stringResource(R.string.ai_error_image_conversion)
    // For a picked batch larger than the room the limit leaves (#801).
    val tooManyPhotosMessage = if (namesHostedFreeScanLimit(hostedPhotoLimit, mealPhotoLimit)) {
        stringResource(R.string.hosted_error_too_many_images)
    } else {
        stringResource(R.string.ai_photo_limit_note, mealPhotoLimit)
    }

    fun onMealPhotosPicked(uris: List<Uri>) {
        // Cap against the active session inside the draft VM (after any queued clear).
        // Busy flips immediately so Analyze cannot race a pending import.
        if (uris.isNotEmpty()) {
            captureDraft.importUris(
                ctx.applicationContext.contentResolver,
                uris,
                failureMessage = photoImportFailedMessage,
                tooManyMessage = tooManyPhotosMessage
            )
            showMultiPhotoCapture = true
        } else if (pendingCaptureImageBytes.isNotEmpty()) {
            showMultiPhotoCapture = true
        }
    }

    // Each launch asks for at most the photos the current limit still allows (see
    // launchPhotoPicker), so the picker stops there and none are dropped afterwards. The
    // document picker some devices fall back to ignores that cap; a larger batch from it
    // is rejected whole with the limit (#801).
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = AIProvider.DEFAULT_MEAL_PHOTO_LIMIT)
    ) { uris -> onMealPhotosPicked(uris) }
    val singlePhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> onMealPhotosPicked(listOfNotNull(uri)) }

    /** The multiple picker needs room for at least two photos, so one free slot gets the single picker. */
    fun launchPhotoPicker(limit: Int) {
        val openSlots = limit - captureDraft.images.value.size
        if (openSlots >= 2) {
            photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly, maxItems = openSlots)
            )
        } else if (openSlots == 1) {
            singlePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCameraCapture = true
        } else {
            showMultiPhotoCapture = captureDraft.images.value.isNotEmpty()
            vm.clearLabelScanBarcode()
        }
    }

    var pendingCaptureMethod by rememberSaveable { mutableStateOf<FoodLogMethod?>(null) }

    fun launchCamera() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            showCameraCapture = true
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    fun openCamera(resume: Boolean = true) {
        if (resume && captureDraft.busy.value) {
            pendingCaptureMethod = FoodLogMethod.CAMERA
            return
        }
        isImportingPhotos = false
        if (resume && captureDraft.images.value.isNotEmpty()) {
            scope.launch {
                refreshMealPhotoLimit()
                showMultiPhotoCapture = true
            }
            return
        }
        // The draft is empty here (a label scan clears it first), so there is room; only the
        // review sheet after a capture uses the limit, and the camera opens right away.
        scope.launch { refreshMealPhotoLimit() }
        launchCamera()
    }

    val barcodePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showBarcodeScanner = true
    }

    fun openBarcodeScanner() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            showBarcodeScanner = true
        } else {
            barcodePermission.launch(Manifest.permission.CAMERA)
        }
    }

    fun performFoodLogMethod(method: FoodLogMethod) {
        pendingCaptureMethod = null
        showAddMenu = false
        addMenuDestination = null
        vm.clearLabelScanBarcode()
        when (method) {
            FoodLogMethod.CAMERA -> openCamera()
            FoodLogMethod.PHOTOS -> {
                isImportingPhotos = true
                if (captureDraft.busy.value) {
                    pendingCaptureMethod = FoodLogMethod.PHOTOS
                } else {
                    scope.launch {
                        val limit = refreshMealPhotoLimit()
                        if (captureDraft.images.value.isNotEmpty()) {
                            showMultiPhotoCapture = true
                        } else {
                            launchPhotoPicker(limit)
                        }
                    }
                }
            }
            FoodLogMethod.BARCODE -> openBarcodeScanner()
            FoodLogMethod.VOICE -> showVoice = true
            FoodLogMethod.TEXT -> showText = true
            FoodLogMethod.MANUAL -> showManual = true
            FoodLogMethod.FAVORITES -> savedMealsTab = SavedTab.FAVORITES
            FoodLogMethod.FREQUENT -> savedMealsTab = SavedTab.FREQUENT
            FoodLogMethod.RECENT -> savedMealsTab = SavedTab.RECENTS
            FoodLogMethod.COPY_FROM_DAY -> showCopyFromDay = true
        }
    }

    LaunchedEffect(pendingCaptureMethod, captureDraftBusy) {
        val method = pendingCaptureMethod ?: return@LaunchedEffect
        if (!captureDraftBusy) {
            pendingCaptureMethod = null
            performFoodLogMethod(method)
        }
    }

    LaunchedEffect(
        quickActionRequest?.id,
        ui.analyzing,
        ui.pendingAnalysis,
        ui.error,
        ui.mealIsWaiting
    ) {
        val request = quickActionRequest ?: return@LaunchedEffect
        pendingCaptureMethod = null
        if (ui.analyzing || ui.pendingAnalysis != null || ui.error != null || ui.mealIsWaiting) return@LaunchedEffect

        showText = false
        showVoice = false
        showManual = false
        savedMealsTab = null
        showBarcodeScanner = false
        showCopyFromDay = false
        showAddMenu = false
        addMenuDestination = null
        editingEntry = null
        showNutritionDetail = false
        showCalorieBreakdown = false
        showCustomWaterLog = false
        showFastingStart = false
        editingFast = null
        showCameraCapture = false
        showMultiPhotoCapture = false
        vm.clearLabelScanBarcode()
        vm.setSelectedDate(DiaryDay.today())

        // Fasting shortcuts manage the fast itself; food shortcuts stay blocked while one is active.
        if (request.action != QuickAction.FASTING && ui.activeFast != null) {
            vm.reportFoodBlockedByFast()
            onQuickActionHandled(request.id)
            return@LaunchedEffect
        }

        when (request.action) {
            QuickAction.CAMERA -> openCamera()
            QuickAction.PHOTOS -> performFoodLogMethod(FoodLogMethod.PHOTOS)
            QuickAction.VOICE -> showVoice = true
            QuickAction.TEXT -> showText = true
            QuickAction.BARCODE -> openBarcodeScanner()
            QuickAction.FAVORITES -> savedMealsTab = SavedTab.FAVORITES
            QuickAction.FREQUENT -> savedMealsTab = SavedTab.FREQUENT
            QuickAction.RECENT -> savedMealsTab = SavedTab.RECENTS
            QuickAction.MANUAL -> showManual = true
            QuickAction.FASTING -> {
                when {
                    !ui.fastingTrackingEnabled -> showFastingQuickActionDisabled = true
                    ui.activeFast != null -> editingFast = ui.activeFast
                    else -> showFastingStart = true
                }
            }
        }
        onQuickActionHandled(request.id)
    }

    BackHandler(enabled = selectionMode) {
        selectedFoodIds = emptySet()
    }

    // The voice assistant opens a logged food's edit sheet here (open_food_entry).
    val voiceUi by container.voiceAssistant.ui.collectAsState()
    val shortcuts by container.prefs.homeFoodShortcuts.collectAsState(initial = com.apoorvdarshan.calorietracker.models.HomeFoodShortcuts.Default)
    val hideVoiceShortcut by container.prefs.hideVoiceShortcut.collectAsState(initial = false)
    val pendingVoiceEntry by container.navigator.pendingFoodEntry.collectAsState()
    LaunchedEffect(pendingVoiceEntry, allEntries) {
        val id = pendingVoiceEntry ?: return@LaunchedEffect
        val entry = allEntries.firstOrNull { it.id == id } ?: return@LaunchedEffect
        selectedFoodIds = emptySet()
        editingEntry = entry
        container.navigator.pendingFoodEntry.value = null
    }

    // The plans, once, after the food of the last free scan: over Home alone, so nothing else
    // may have taken the screen (every dialog, sheet and system prompt takes the focus).
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(vm) {
        vm.lastFreeScanLogged.collect {
            delay(800)
            val homeIsAlone = windowInfo.isWindowFocused && !container.voiceAssistant.isActive &&
                container.hostedUi.prompt.value == null
            if (homeIsAlone) container.hostedUi.show(HostedPrompt.Paywall)
        }
    }

    // Moves on when a new day starts, so a planned day left open becomes today by itself.
    val today by container.navigator.currentDiaryDay.collectAsState()
    val selectedDate = ui.date
    val haptics = LocalHapticFeedback.current
    val pickDay: (LocalDate) -> Unit = { day ->
        if (day != selectedDate && FoodPlanning.isOpen(day, today)) {
            vm.setSelectedDate(day)
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    val isToday = selectedDate == today
    // Only food can be planned, so a later day has no water, fasting, activity or forecast.
    val isPlanned = FoodPlanning.isPlanned(selectedDate, today)
    // A running fast is about now; it doesn't stop a later day's meals from being planned.
    val canAddFood = ui.activeFast == null || isPlanned
    val completedFasts = remember(ui.fastingSessions, selectedDate) {
        ui.fastingSessions.filter { session ->
            session.endedAt?.atZone(ZoneId.systemDefault())?.toLocalDate() == selectedDate
        }.sortedByDescending { it.endedAt }
    }
    // Tracking preferences control new-entry UI, not persisted history. Existing
    // water and fasting logs remain visible after either tracker is disabled.
    val diaryFasts = remember(ui.activeFast, completedFasts, isToday) {
        completedFasts + if (isToday) listOfNotNull(ui.activeFast) else emptyList()
    }
    val diaryMealGroups = remember(
        ui.todayEntries,
        ui.waterEntriesToday,
        diaryFasts,
        ui.foodLogSortOrder
    ) {
        homeDiaryMealGroups(
            foodEntries = ui.todayEntries,
            waterEntries = ui.waterEntriesToday,
            fastingSessions = diaryFasts,
            sortOrder = ui.foodLogSortOrder
        )
    }

    // No topBar: the empty TopAppBar used to act as the status-bar spacer, but the
    // ad strip above this screen (TabWithBanner) now owns that inset.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // The action and selection rows own the bottom inset above the tabs.
        contentWindowInsets = androidx.compose.material3.ScaffoldDefaults.contentWindowInsets.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Top
        ),
        bottomBar = {
            if (selectionMode) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(bottom = BottomNavDockedControlPadding)
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppLayout.CardCorner))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { selectedFoodIds = emptySet() }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            stringResource(R.string.combine_selected_count, selectedFoodIds.size),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = {
                                val ids = selectedFoodIds
                                vm.combineIntoMeal(ids) { combined ->
                                    selectedFoodIds = emptySet()
                                    if (combined != null) editingEntry = combined
                                }
                            },
                            enabled = selectedFoodIds.size >= 2,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Calorie,
                                contentColor = AppColors.OnCalorie,
                                disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text(stringResource(R.string.combine_action), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val showAssistant = !selectionMode && !voiceUi.visible && !hideVoiceShortcut
        val actionBottom = BottomNavDockedControlPadding + 12.dp
        val actionSize = 60.dp
        val actionGap = 12.dp
        val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Use the space above the fixed shortcuts, independent of the current scroll position.
        val roomAboveActions = maxHeight - navigationInset - actionBottom - actionSize
        val compactHome = roomAboveActions < 650.dp
        // Short displays and larger text need room for the first food's serving and macros.
        val barStyle = when {
            roomAboveActions < 540.dp || (compactHome && LocalDensity.current.fontScale > 1.15f) -> MacroBarStyle.HORIZONTAL
            compactHome -> MacroBarStyle.COMPACT
            else -> MacroBarStyle.VERTICAL
        }
        val summaryGap = when (barStyle) {
            MacroBarStyle.HORIZONTAL -> 6.dp
            MacroBarStyle.COMPACT -> 8.dp
            MacroBarStyle.VERTICAL -> 10.dp
        }
        // Only pad the end of the list. Its viewport stays full height behind the controls.
        val endPadding = navigationInset +
            actionBottom + actionSize + actionGap + if (showAssistant) actionSize + actionGap else 0.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("home.diary"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = if (compactHome) 0.dp else 8.dp, bottom = if (selectionMode) 8.dp else endPadding
            )
        ) {
            // Week strip — verbatim port of WeekEnergyStrip in HomeComponents.swift,
            // with horizontal pagination across 53 weeks of history and the days that can be planned.
            item {
                DiaryDateHeader(selectedDate, today, onPick = pickDay)
                Box(Modifier.padding(horizontal = 16.dp, vertical = if (barStyle == MacroBarStyle.HORIZONTAL) 0.dp else 4.dp)) {
                    WeekEnergyStrip(
                        selectedDate = selectedDate,
                        onSelect = vm::setSelectedDate,
                        weekStartsOnMonday = weekStartsOnMonday,
                        today = today
                    )
                }
            }

            // Calorie hero + macros + View More — grouped so the day-swipe gesture covers only
            // this top region, not the food log below "View More". Swipe left/right to change day;
            // the horizontal-only detector lets the LazyColumn keep scrolling vertically.
            item {
                AppCard(
                    // The last line, View More, reaches the card's bottom edge.
                    padding = PaddingValues(start = 14.dp, top = 14.dp, end = 14.dp),
                    modifier = Modifier.padding(horizontal = AppLayout.SideMargin).padding(top = summaryGap).pointerInput(selectedDate, today) {
                        val threshold = 60.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var change = awaitHorizontalTouchSlopOrCancellation(down.id) { crossing, _ ->
                                crossing.consume()
                            } ?: return@awaitEachGesture
                            while (change.pressed) {
                                change = awaitHorizontalDragOrCancellation(change.id) ?: return@awaitEachGesture
                                // A claimed drag must never finish as a View More tap.
                                change.consume()
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (kotlin.math.abs(dx) > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) {
                                pickDay(selectedDate.plusDays(if (dx < 0) 1 else -1))
                            }
                        }
                    }
                ) {
                    val demo = if (BuildConfig.DEBUG && !isPlanned) {
                        remember(ui.date, ui.todayEntries) { SampleDataSeeder.homeActivity(ui.date, ui.todayEntries) }
                    } else null
                    CalorieHero(
                        current = ui.caloriesToday,
                        goal = ui.profile?.effectiveCalories ?: 2000,
                        // Like the steps, these keep the last day's values for the moment the new
                        // day's take to load; hiding them would make the whole summary jump.
                        energy = HomeEnergySummary.of(
                            source = ui.homeDeficitSource,
                            eaten = ui.caloriesToday,
                            maintenance = ui.maintenance?.calories?.takeUnless { isPlanned },
                            healthEnergy = (ui.healthEnergy?.second ?: demo?.energy)?.takeUnless { isPlanned },
                            profileBmr = ui.profile?.bmr?.roundToInt()
                        ),
                        steps = (ui.dailySteps ?: demo?.steps)?.takeUnless { isPlanned },
                        forecast = ui.weightForecast?.takeIf { ui.date == today }
                            ?.let { homeForecast(it, WeightForecastFormat(usesPounds = !ui.weightMetric)) },
                        onForecastTap = { container.navigator.showWeightForecast() },
                        explain = if (isPlanned || ui.profile == null) null else {
                            val title = calorieBreakdownTitle(isToday)
                            remember(title) { HomeExplain(title) { showCalorieBreakdown = true } }
                        }
                    )
                    if (isPlanned) {
                        Text(
                            stringResource(R.string.home_planned_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                .testTag("home.plannedHint")
                        )
                    }
                    Spacer(Modifier.height(if (barStyle == MacroBarStyle.HORIZONTAL) 10.dp else 14.dp))
                    // Two nutrients a row, each a slanted-segment loading bar.
                    val homeBars = ui.homeTopNutrients.take(4).map { nutrient ->
                        HomeNutrientBar(
                            label = stringResource(nutrient.displayNameRes),
                            current = nutrient.current(ui.todayEntries),
                            goal = nutrient.goal(ui.profile, ui.optionalNutrientGoals),
                            unit = nutrient.unit,
                            color = nutrientColor(nutrient),
                            amountText = { nutrient.food?.amountText(it) ?: homeNumber(it) },
                        )
                    } + listOfNotNull(
                        if (ui.waterTrackingEnabled && !isPlanned) HomeNutrientBar(
                            label = stringResource(R.string.water),
                            current = ui.waterUnit.displayAmount(ui.waterTodayMl),
                            goal = ui.waterUnit.displayAmount(ui.waterDailyGoalMl),
                            unit = if (ui.waterUnit == WaterUnit.FLUID_OUNCES) " fl oz" else "ml",
                            color = AppMeaning.Water,
                        ) else null
                    )
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (barStyle == MacroBarStyle.HORIZONTAL) 8.dp else 12.dp)
                    ) {
                        homeBars.chunked(2).forEach { pair ->
                            // The last bar of an odd number takes the whole row.
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom) {
                                pair.forEach { bar ->
                                    MacroLoadingBar(
                                        bar.label, bar.current, bar.goal, bar.unit, Modifier.weight(1f),
                                        color = bar.color, wide = pair.size == 1, amountText = bar.amountText
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        Modifier.padding(top = if (barStyle == MacroBarStyle.HORIZONTAL) 10.dp else 14.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                    )
                    Row(
                        Modifier
                            .testTag("home.viewMore")
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { showNutritionDetail = true }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.home_view_more),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (ui.hasFailedMealDraft && !selectionMode && canAddFood) {
                item(key = "failed-meal-draft") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            enabled = !ui.failedMealDraftBusy && !ui.analyzing && ui.pendingAnalysis == null,
                            onClick = vm::resumeFailedMeal
                        ) { Text(stringResource(R.string.failed_meal_draft_retry)) }
                        TextButton(enabled = !ui.failedMealDraftBusy && !ui.analyzing, onClick = vm::discardFailedMeal) {
                            Text(stringResource(R.string.failed_meal_draft_discard))
                        }
                    }
                }
            }
            // Unified diary. Water and fasting remain excluded from nutrition totals and sharing.
            if (diaryMealGroups.isEmpty()) {
                item {
                    AppSectionTitle(
                        if (isToday) stringResource(R.string.home_todays_diary) else stringResource(R.string.home_diary),
                        Modifier.padding(start = AppLayout.SideMargin + DiaryRowPadding, top = 22.dp, bottom = 8.dp)
                    )
                }
                item {
                    SectionCardWrapper(isFirst = true, isLast = true) {
                        AppEmptyState(
                            Icons.Filled.Restaurant,
                            stringResource(R.string.home_no_diary_entries),
                            Modifier.padding(horizontal = DiaryRowPadding, vertical = 6.dp),
                            color = AppMeaning.Food
                        )
                    }
                }
            } else {
                for ((groupIndex, group) in diaryMealGroups.withIndex()) {
                    item(key = "header-${group.id}") {
                        val foodEntries = group.foodEntries
                        MealSectionHeader(
                            meal = group.meal,
                            reserveActionSpace = !selectionMode,
                            totalCalories = group.totalCalories.takeIf { foodEntries.isNotEmpty() },
                            totalProtein = group.totalProtein,
                            totalCarbs = group.totalCarbs,
                            totalFat = group.totalFat,
                            onShare = if (foodEntries.isEmpty()) null else {
                                { shareMeals(foodEntries) }
                            },
                            showSortMenu = groupIndex == 0,
                            sortOrder = ui.foodLogSortOrder,
                            sortMenuExpanded = showSortMenu,
                            onSortClick = { showSortMenu = true },
                            onSortDismiss = { showSortMenu = false },
                            onSortOrderSelected = { order ->
                                showSortMenu = false
                                vm.setFoodLogSortOrder(order)
                            }
                        )
                    }
                    items(group.items, key = { it.stableId }) { item ->
                        val index = group.items.indexOf(item)
                        val isFirst = index == 0
                        val isLast = index == group.items.lastIndex
                        SectionCardWrapper(isFirst = isFirst, isLast = isLast) {
                            when (item) {
                                is HomeDiaryItem.Food -> {
                                    val entry = item.entry
                                    // Tap row -> open EditFoodEntrySheet (matches iOS .onTapGesture).
                                    // Long-press -> multi-select combine. Swipe trailing -> delete;
                                    // swipe leading -> toggle favorite (disabled while selecting).
                                    val isFav = ui.isFavorite(entry)
                                    val isSelected = entry.id in selectedFoodIds
                                    SwipeableFoodRow(
                                        entry = entry,
                                        isFavorite = isFav,
                                        selectionMode = selectionMode,
                                        selected = isSelected,
                                        onTap = {
                                            if (selectionMode) {
                                                selectedFoodIds = if (isSelected) {
                                                    selectedFoodIds - entry.id
                                                } else {
                                                    selectedFoodIds + entry.id
                                                }
                                            } else {
                                                editingEntry = entry
                                            }
                                        },
                                        onLongPress = {
                                            selectedFoodIds = selectedFoodIds + entry.id
                                        },
                                        onDelete = { pendingDiaryDeletion = item },
                                        onToggleFavorite = {
                                            vm.toggleFavorite(entry)
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                    )
                                }
                                is HomeDiaryItem.Water -> {
                                    SwipeableWaterRow(
                                        entry = item.entry,
                                        unit = ui.waterUnit,
                                        onDelete = { pendingDiaryDeletion = item }
                                    )
                                }
                                is HomeDiaryItem.Fasting -> {
                                    SwipeableFastingRow(
                                        session = item.session,
                                        onTap = { editingFast = item.session },
                                        onDelete = { pendingDiaryDeletion = item }
                                    )
                                }
                            }
                            if (!isLast) Divider()
                        }
                    }
                }
            }
        }

        if (!selectionMode) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = actionBottom),
            verticalArrangement = Arrangement.spacedBy(actionGap),
            horizontalAlignment = Alignment.End
        ) {
            if (showAssistant) {
                val mascots by container.prefs.voiceMascotPreferences.collectAsState(initial = com.apoorvdarshan.calorietracker.services.voice.VoiceMascotPreferences())
                VoiceAssistantButton(onClick = container.voiceAssistant::requestStart, profile = mascots.profile, covered = ui.analyzing)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canAddFood) {
                    shortcuts.methods.filterNotNull().forEach { method ->
                        Box(
                            Modifier.testTag("home.foodShortcut.${method.storageKey}")
                                .size(48.dp).shadow(4.dp, CircleShape).background(AppColors.Calorie)
                                .clickable { performFoodLogMethod(method) },
                            contentAlignment = Alignment.Center
                        ) { Icon(method.icon, stringResource(method.titleRes), tint = AppColors.OnCalorie) }
                    }
                }
            Box {
            Box(
                modifier = Modifier
                    .testTag("home.add")
                    .size(actionSize)
                    .shadow(5.dp, CircleShape)
                    .background(AppColors.Calorie)
                    .clickable {
                        pendingCaptureMethod = null
                        addMenuDestination = null
                        showAddMenu = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cd_add_food),
                    tint = AppColors.OnCalorie,
                    modifier = Modifier.size(30.dp)
                )
            }
            // Glass-styled, progressive add menu. Actions read in task order from
            // top to bottom, with the most common choice first.
            SheetGlassDropdownMenu(
                expanded = showAddMenu,
                onDismissRequest = {
                    showAddMenu = false
                    addMenuDestination = null
                },
                menuWidth = 238.dp
            ) {
                when (val destination = addMenuDestination) {
                    null -> {
                        var insertedFoodBlock = false
                        @Composable
                        fun maybeFoodBoundaryHairline() {
                            if (insertedFoodBlock) {
                                SheetHairline()
                                insertedFoodBlock = false
                            }
                        }
                        if (canAddFood) {
                            val addMenuConfig = ui.addMenuConfig
                            val groups = addMenuConfig.resolvedGroups()
                            groups.forEachIndexed { index, group ->
                                if (index > 0) SheetHairline()
                                SheetGlassDropdownMenuItem(
                                    label = group.displayName(),
                                    leadingIcon = group.methods.firstOrNull()?.icon ?: FoodLogMethodDefaultGroupIcon,
                                    trailingIcon = Icons.Filled.ChevronRight
                                ) { addMenuDestination = AddMenuDestination.FoodGroup(index) }
                            }
                            // Standalone methods follow the groups directly under +.
                            val standalone = addMenuConfig.resolvedFlatMethods()
                            if (groups.isNotEmpty() && standalone.isNotEmpty()) SheetHairline()
                            standalone.forEach { method ->
                                SheetGlassDropdownMenuItem(
                                    label = stringResource(method.titleRes),
                                    leadingIcon = method.icon
                                ) { performFoodLogMethod(method) }
                            }
                            insertedFoodBlock = groups.isNotEmpty() || standalone.isNotEmpty()
                        }
                        if (ui.waterTrackingEnabled && !isPlanned) {
                            maybeFoodBoundaryHairline()
                            SheetGlassDropdownMenuItem(
                                label = stringResource(R.string.water),
                                leadingIcon = Icons.Filled.WaterDrop,
                                trailingIcon = Icons.Filled.ChevronRight
                            ) { addMenuDestination = AddMenuDestination.Water }
                        }
                        if (ui.fastingTrackingEnabled && !isPlanned) {
                            maybeFoodBoundaryHairline()
                            if (ui.activeFast == null) {
                                SheetGlassDropdownMenuItem(label = stringResource(R.string.fasting_start), leadingIcon = Icons.Filled.Timer) {
                                    showAddMenu = false
                                    showFastingStart = true
                                }
                            } else {
                                SheetGlassDropdownMenuItem(
                                    label = stringResource(R.string.fasting),
                                    leadingIcon = Icons.Filled.Timer,
                                    trailingIcon = Icons.Filled.ChevronRight
                                ) { addMenuDestination = AddMenuDestination.Fasting }
                            }
                        }
                    }

                    is AddMenuDestination.FoodGroup -> {
                        val group = ui.addMenuConfig.resolvedGroups().getOrNull(destination.index)
                        group?.methods?.forEach { method ->
                            SheetGlassDropdownMenuItem(
                                label = stringResource(method.titleRes),
                                leadingIcon = method.icon
                            ) { performFoodLogMethod(method) }
                        }
                        SheetGlassDropdownMenuItem(
                            label = stringResource(R.string.back),
                            leadingIcon = Icons.Filled.ChevronLeft
                        ) { addMenuDestination = null }
                    }

                    AddMenuDestination.Water -> {
                        ui.waterQuickAddPresetsMl.forEach { milliliters ->
                            SheetGlassDropdownMenuItem(label = ui.waterUnit.format(milliliters), leadingIcon = Icons.Filled.WaterDrop) { showAddMenu = false; addMenuDestination = null; vm.addWater(milliliters) }
                        }
                        SheetGlassDropdownMenuItem(label = stringResource(R.string.water_custom_amount), leadingIcon = Icons.Filled.DriveFileRenameOutline) { showAddMenu = false; addMenuDestination = null; showCustomWaterLog = true }
                        SheetGlassDropdownMenuItem(label = stringResource(R.string.back), leadingIcon = Icons.Filled.ChevronLeft) { addMenuDestination = null }
                    }

                    AddMenuDestination.Fasting -> {
                        SheetGlassDropdownMenuItem(label = stringResource(R.string.fasting_end), leadingIcon = Icons.Filled.Stop) {
                            showAddMenu = false
                            addMenuDestination = null
                            vm.endFast()
                        }
                        SheetGlassDropdownMenuItem(label = stringResource(R.string.fasting_cancel), leadingIcon = Icons.Filled.Delete) {
                            showAddMenu = false
                            addMenuDestination = null
                            vm.cancelFast()
                        }
                        SheetGlassDropdownMenuItem(label = stringResource(R.string.back), leadingIcon = Icons.Filled.ChevronLeft) { addMenuDestination = null }
                    }
                }
            }
        }
        }
        }
        }
        }
    }

    if (showText) {
        TextInputDialog(
            initialText = draftPrefs.getString("text", "").orEmpty(),
            onEdit = { draftPrefs.edit().putString("text", it).apply() },
            onDismiss = { showText = false },
            onSubmit = { showText = false; vm.analyzeText(it) }
        )
    }

    if (showCustomWaterLog) {
        WaterCustomAmountSheet(
            unit = ui.waterUnit,
            onDismiss = { showCustomWaterLog = false },
            onAdd = vm::addWater
        )
    }

    if (showFastingStart) {
        FastingGoalDialog(
            title = stringResource(R.string.fasting_start),
            initialMinutes = ui.fastingDefaultGoalMinutes,
            confirmLabel = stringResource(R.string.fasting_start),
            onConfirm = {
                showFastingStart = false
                vm.startFast(it)
            },
            onDismiss = { showFastingStart = false }
        )
    }

    pendingDiaryDeletion?.let { target ->
        val title = when (target) {
            is HomeDiaryItem.Food -> stringResource(R.string.home_delete_food_title)
            is HomeDiaryItem.Water -> stringResource(R.string.home_delete_water_title)
            is HomeDiaryItem.Fasting -> stringResource(R.string.home_delete_fasting_title)
        }
        val message = when (target) {
            is HomeDiaryItem.Food -> stringResource(R.string.home_delete_food_message)
            is HomeDiaryItem.Water -> stringResource(R.string.home_delete_water_message)
            is HomeDiaryItem.Fasting -> stringResource(R.string.home_delete_fasting_message)
        }
        FudGlassDialog(onDismissRequest = { pendingDiaryDeletion = null }) {
            Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                message,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_delete),
                onPrimary = {
                    pendingDiaryDeletion = null
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    when (target) {
                        is HomeDiaryItem.Food -> vm.deleteEntry(target.entry.id)
                        is HomeDiaryItem.Water -> vm.deleteWater(target.entry.id)
                        is HomeDiaryItem.Fasting -> vm.deleteFast(target.session.id)
                    }
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { pendingDiaryDeletion = null },
                destructive = true
            )
        }
    }

    editingFast?.let { session ->
        FastingSessionDialog(
            session = session,
            onSave = {
                vm.updateFast(it)
                editingFast = null
            },
            onEndNow = {
                vm.endFast(it)
                editingFast = null
            },
            onDelete = {
                vm.deleteFast(session.id)
                editingFast = null
            },
            onDismiss = { editingFast = null }
        )
    }

    if (showVoice) {
        VoiceInputSheet(
            container = container,
            onDismiss = { showVoice = false },
            onSubmit = { showVoice = false; vm.analyzeText(it) }
        )
    }

    if (showManual) {
        ManualEntryDialog(
            onDismiss = { showManual = false },
            onSave = { name, kcal, p, c, f, fiber, meal ->
                showManual = false
                vm.saveManualEntry(name, kcal, p, c, f, fiber, meal)
            }
        )
    }

    savedMealsTab?.let { tab ->
        SavedMealsSheet(
            container = container,
            tab = tab,
            onDismiss = { savedMealsTab = null },
            // Tapping a Saved Meals row opens the FoodResultSheet for review
            // instead of logging immediately — same UX as the photo flow.
            onRelogEntry = { vm.reviewSavedMeal(it) },
            showRepeating = true
        )
    }

    if (showCopyFromDay) {
        CopyFromDaySheet(
            targetDate = ui.date,
            allEntries = allEntries,
            onCopy = { entries ->
                vm.copyEntriesToSelectedDay(entries)
                showCopyFromDay = false
            },
            onDismiss = { showCopyFromDay = false }
        )
    }

    if (showBarcodeScanner) {
        BarcodeScannerSheet(
            onBarcode = { barcode ->
                showBarcodeScanner = false
                vm.lookupBarcode(barcode)
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }

    if (showCameraCapture) {
        FoodCameraDialog(
            prefs = container.prefs,
            // Not for a label photo of a barcode that was not found, nor more photos of a meal.
            barcodeAvailable = vm.pendingLabelBarcode == null && pendingCaptureImageBytes.isEmpty(),
            onBarcode = { barcode ->
                showCameraCapture = false
                vm.lookupBarcode(barcode)
            },
            onCapture = { bytes ->
                showCameraCapture = false
                if (captureDraft.images.value.isEmpty()) {
                    draftPrefs.edit().putString("barcode", vm.pendingLabelBarcode).apply()
                }
                captureDraft.append(listOf(bytes))
                showMultiPhotoCapture = true
            },
            onDismiss = {
                showCameraCapture = false
                if (pendingCaptureImageBytes.isNotEmpty()) {
                    showMultiPhotoCapture = true
                } else {
                    vm.clearLabelScanBarcode()
                }
            }
        )
    }

    if (showMultiPhotoCapture && captureDraftBusy && pendingCaptureImageBytes.isEmpty()) {
        GlassAlertDialog(
            onDismissRequest = { showMultiPhotoCapture = false; vm.clearLabelScanBarcode() },
            text = { CircularProgressIndicator() },
            confirmButton = {}
        )
    }
    if (captureDraftError != null) {
        GlassAlertDialog(
            onDismissRequest = { captureDraft.dismissError() },
            text = { Text(captureDraftError.orEmpty()) },
            confirmButton = { TextButton(onClick = { captureDraft.dismissError() }) { Text(stringResource(R.string.action_ok)) } }
        )
    }
    if (showMultiPhotoCapture && pendingCaptureImageBytes.isNotEmpty()) {
        MultiPhotoCaptureSheet(
            container = container,
            imageBytesList = pendingCaptureImageBytes,
            addsFromLibrary = isImportingPhotos,
            photoLimit = mealPhotoLimit,
            hostedPhotoLimit = hostedPhotoLimit,
            isBusy = captureDraftBusy,
            note = captureNote,
            onNoteChange = { captureNote = it; draftPrefs.edit().putString("note", it).apply() },
            progressiveMeal = captureProgressiveMeal,
            onProgressiveMealChange = { captureProgressiveMeal = it },
            onAddPhoto = {
                // Read the limit again first: AI Access may have lowered it since the sheet
                // opened. With no room left nothing opens, and the sheet shows the count and
                // the note (#801).
                scope.launch {
                    val limit = refreshMealPhotoLimit()
                    if (captureDraft.images.value.size >= limit) return@launch
                    if (isImportingPhotos) {
                        launchPhotoPicker(limit)
                    } else {
                        showMultiPhotoCapture = false
                        launchCamera()
                    }
                }
            },
            onRemove = { index ->
                captureDraft.remove(index)
                if (pendingCaptureImageBytes.size == 1) {
                    captureNote = ""
                    draftPrefs.edit().remove("note").remove("barcode").apply()
                    captureProgressiveMeal = false
                    showMultiPhotoCapture = false
                    vm.clearLabelScanBarcode()
                }
            },
            onAnalyze = { note, progressiveMeal ->
                if (!captureDraft.busy.value) {
                    val barcode = draftPrefs.getString("barcode", null)
                    val images = captureDraft.images.value
                    clearCaptureDraft()
                    showMultiPhotoCapture = false
                    vm.analyzePhotos(images, note, progressiveMeal, barcode)
                }
            },
            onDismiss = {
                showMultiPhotoCapture = false
                vm.clearLabelScanBarcode()
            }
        )
    }

    editingEntry?.let { entry ->
        EditFoodEntrySheet(
            entry = entry,
            preferGramsByDefault = ui.preferGramsByDefault,
            aminoAcidsEnabled = ui.aminoAcidEstimatesEnabled,
            profile = ui.profile,
            isFavorite = ui.isFavorite(entry),
            container = container,
            analyzeIngredientText = vm::analyzeIngredientText,
            lookupIngredientBarcode = vm::lookupIngredientBarcode,
            analyzeIngredientImage = vm::analyzeIngredientImage,
            onReprocess = vm::reprocessFoodEntry,
            onSave = { updated, addedPhoto ->
                vm.updateEntry(updated, addedPhoto)
                editingEntry = null
            },
            onToggleFavorite = { vm.toggleFavorite(entry) },
            onDelete = {
                vm.deleteEntry(entry.id)
                editingEntry = null
            },
            onDismiss = { editingEntry = null }
        )
    }

    if (showCalorieBreakdown && !isPlanned) {
        CalorieBreakdownSheet(container, ui, isToday, onDismiss = { showCalorieBreakdown = false })
    }

    if (showNutritionDetail) {
        NutritionDetailSheet(
            entries = ui.todayEntries,
            profile = ui.profile,
            homeTopNutrients = ui.homeTopNutrients,
            widgetNutrients = ui.widgetNutrients,
            optionalGoals = ui.optionalNutrientGoals,
            waterTrackingEnabled = ui.waterTrackingEnabled,
            waterCurrentMl = ui.waterTodayMl.takeUnless { isPlanned },
            waterGoalMl = ui.waterDailyGoalMl,
            waterUnit = ui.waterUnit,
            aminoAcidsEnabled = ui.aminoAcidEstimatesEnabled,
            onHomeTopNutrientsChange = vm::setHomeTopNutrients,
            onWidgetNutrientsChange = vm::setWidgetNutrients,
            onDismiss = { showNutritionDetail = false }
        )
    }

    /**
     * A photo scan with a note was cancelled or failed: the note and its photos wait in the photo
     * screen, as they were, unless other photos wait there already. Written meals need nothing
     * here, because their words stay in the text box until the AI has answered.
     */
    fun keepUnsentNote() {
        val meal = vm.unsentMeal ?: return
        val note = meal.text?.takeIf { it.isNotBlank() } ?: return
        if (meal.images.isEmpty() || captureDraft.busy.value || captureDraft.images.value.isNotEmpty() || captureNote.isNotEmpty()) return
        captureNote = note
        draftPrefs.edit().putString("note", note).putString("barcode", meal.labelBarcode).apply()
        captureProgressiveMeal = meal.progressive
        captureDraft.append(meal.images)
    }
    if (ui.analyzing) {
        AnalyzingOverlay(
            imageBytes = ui.pendingImageBytes,
            progress = ui.analysisProgress,
            onCancel = { keepUnsentNote(); vm.cancelAnalysis() }
        )
    }
    ui.pendingAnalysis?.let { analysis ->
        val initialTimestamp = remember(analysis) { vm.timestampForSelectedDay() }
        FoodResultSheet(
            analysis = analysis,
            imageBytesList = ui.pendingImageBytesList,
            preferGramsByDefault = ui.preferGramsByDefault,
            isNewFood = ui.pendingReviewIsNewFood,
            aminoAcidsEnabled = ui.aminoAcidEstimatesEnabled,
            profile = ui.profile,
            dayEntries = ui.todayEntries,
            allEntries = allEntries,
            isSubmitting = ui.foodSaveInProgress,
            container = container,
            analyzeIngredientText = vm::analyzeIngredientText,
            lookupIngredientBarcode = vm::lookupIngredientBarcode,
            analyzeIngredientImage = vm::analyzeIngredientImage,
            source = ui.pendingReviewSource?.source
                ?: ui.pendingFoodSource
                ?: if (ui.pendingImageBytes != null) FoodSource.SNAP_FOOD else FoodSource.TEXT_INPUT,
            initialTimestamp = initialTimestamp,
            usesSavedBarcodeLabel = ui.pendingUsesSavedBarcodeLabel,
            allowsRecipeServings = !ui.pendingReviewIsLoggedPortion,
            onWhatIfSuggestion = vm::suggestMealWhatIf,
            onSave = { name, grams, servingSizeIsKnown, scale, mealType, selectedServingUnit, selectedServingQuantity, editedAnalysis, timestamp ->
                vm.saveAnalysis(
                    name = name,
                    servingGrams = grams,
                    servingSizeIsKnown = servingSizeIsKnown,
                    scale = scale,
                    mealType = mealType,
                    selectedServingUnit = selectedServingUnit,
                    selectedServingQuantity = selectedServingQuantity,
                    editedAnalysis = editedAnalysis,
                    timestamp = timestamp
                )
            },
            onDismiss = { vm.dismissPending() }
        )
    }

    var confirmLabelReplacement by rememberSaveable { mutableStateOf(false) }
    fun startLabelCapture() {
        vm.startLabelScanForFailedBarcode()
        clearCaptureDraft()
        openCamera(resume = false)
    }
    if (confirmLabelReplacement && ui.errorOffersScanLabel) {
        FudGlassDialog(onDismissRequest = { confirmLabelReplacement = false }) {
            Text(stringResource(R.string.failed_meal_draft_replace))
            FudGlassDialogActions(
                primaryText = stringResource(R.string.failed_meal_draft_discard),
                onPrimary = { confirmLabelReplacement = false; startLabelCapture() },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { confirmLabelReplacement = false }
            )
        }
    } else ui.error?.let { err ->
        FudGlassDialog(onDismissRequest = { vm.dismissPending() }) {
            Text(
                stringResource(
                    if (ui.errorOffersScanLabel) R.string.error_barcode_title else R.string.error_title
                ),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Text(err, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            ui.limitHelp?.let { help ->
                FudGlassTextButton(stringResource(R.string.ai_limit_add_backup), {
                    vm.leaveForLimitHelp()
                    container.openBackups(help)
                }, Modifier.fillMaxWidth())
                help.hosted?.let { hosted ->
                    FudGlassTextButton(stringResource(R.string.ai_limit_hosted), {
                        vm.leaveForLimitHelp()
                        container.openHostedAi(hosted)
                    }, Modifier.fillMaxWidth())
                }
            }
            if (ui.canSaveFailedMeal) {
                TextButton(enabled = !ui.failedMealDraftBusy, onClick = vm::saveFailedMealForLater) {
                    Text(stringResource(if (ui.hasFailedMealDraft) R.string.failed_meal_draft_replace else R.string.failed_meal_draft_save))
                }
            }
            FudGlassDialogActions(
                primaryText = stringResource(
                    if (ui.errorOffersScanLabel) R.string.action_scan_label else R.string.action_retry
                ),
                onPrimary = {
                    if (ui.errorOffersScanLabel) {
                        if (captureDraft.busy.value || captureDraft.images.value.isNotEmpty() || captureNote.isNotEmpty()) {
                            confirmLabelReplacement = true
                        } else {
                            startLabelCapture()
                        }
                    } else {
                        vm.retryPendingAnalysis()
                    }
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { keepUnsentNote(); vm.dismissPending() }
            )
        }
    }
    LaunchedEffect(Unit) { vm.offerWaitingMeal() }
    if (ui.mealIsWaiting) {
        FudGlassDialog(onDismissRequest = vm::dismissPending) {
            Text(stringResource(R.string.ai_limit_meal_kept), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_retry),
                onPrimary = vm::retryPendingAnalysis,
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { keepUnsentNote(); vm.dismissPending() }
            )
        }
    }
    if (ui.foodLoggingBlocked) {
        FudGlassDialog(onDismissRequest = vm::dismissFoodBlocked) {
            Text(stringResource(R.string.food_logging_paused), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.food_blocked_by_active_fast),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = vm::dismissFoodBlocked,
                onDismiss = vm::dismissFoodBlocked
            )
        }
    }
    if (showFastingQuickActionDisabled) {
        FudGlassDialog(onDismissRequest = { showFastingQuickActionDisabled = false }) {
            Text(
                stringResource(R.string.fasting_quick_action_disabled_title),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.fasting_quick_action_disabled_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = { showFastingQuickActionDisabled = false },
                onDismiss = { showFastingQuickActionDisabled = false }
            )
        }
    }
    if (ui.fastingOverlap) {
        FudGlassDialog(onDismissRequest = vm::dismissFastingOverlap) {
            Text(stringResource(R.string.fasting_overlap_title), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.fasting_overlap_message),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_ok),
                onPrimary = vm::dismissFastingOverlap,
                onDismiss = vm::dismissFastingOverlap
            )
        }
    }
}

/** A nutrient (or water) as the Home bars show it. */
private data class HomeNutrientBar(
    val label: String,
    val current: Double,
    val goal: Double,
    val unit: String,
    val color: Color = AppColors.Calorie,
    val amountText: (Double) -> String = ::homeNumber
)
