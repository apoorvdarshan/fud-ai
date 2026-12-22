package com.apoorvdarshan.calorietracker.ui.home
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCard

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalDragOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import java.util.UUID
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SouthEast
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import com.apoorvdarshan.calorietracker.ui.util.gramsText
import com.apoorvdarshan.calorietracker.ui.util.localizedDatePattern
import com.apoorvdarshan.calorietracker.ui.util.monthDayFormatter
import com.apoorvdarshan.calorietracker.ui.util.formattedWholeNumber
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.debug.SampleDataSeeder
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.formatFastingDuration
import com.apoorvdarshan.calorietracker.ui.components.rememberMealSharer
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MacroValueFormatter
import com.apoorvdarshan.calorietracker.models.CurrentMealSchedule
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.FoodLogMethodDefaultGroupIcon
import com.apoorvdarshan.calorietracker.models.displayName
import com.apoorvdarshan.calorietracker.models.QuickAction
import com.apoorvdarshan.calorietracker.models.QuickActionRequest
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.services.CalorieBalanceDirection
import com.apoorvdarshan.calorietracker.services.DailySummaryPolicy
import com.apoorvdarshan.calorietracker.services.WeightPrediction
import com.apoorvdarshan.calorietracker.services.health.HealthDailyEnergy
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressState
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.FullScreenImageViewer
import com.apoorvdarshan.calorietracker.ui.components.rememberFoodThumbnailCandidate
import com.apoorvdarshan.calorietracker.ui.components.foodPhotoViewerInitialIndex
import com.apoorvdarshan.calorietracker.ui.components.MacroBarStyle
import com.apoorvdarshan.calorietracker.ui.components.MacroLoadingBar
import com.apoorvdarshan.calorietracker.ui.components.rememberLaunchFill
import com.apoorvdarshan.calorietracker.ui.components.DateWheelPicker
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.components.WeekEnergyStrip
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavDockedControlPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.voice.VoiceAssistantButton
import java.time.DayOfWeek
import java.time.Instant
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.progress.AwayOrange
import com.apoorvdarshan.calorietracker.ui.progress.WeightForecastFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// The card already has 16 dp outside and 14 dp inside. Leave 8 dp before the floating buttons.
private val diaryActionClearance = 58.dp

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
        ui.error
    ) {
        val request = quickActionRequest ?: return@LaunchedEffect
        pendingCaptureMethod = null
        if (ui.analyzing || ui.pendingAnalysis != null || ui.error != null) return@LaunchedEffect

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
        showCustomWaterLog = false
        showFastingStart = false
        editingFast = null
        showCameraCapture = false
        showMultiPhotoCapture = false
        vm.clearLabelScanBarcode()
        vm.setSelectedDate(LocalDate.now())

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

    val today = LocalDate.now()
    val selectedDate = ui.date
    val haptics = LocalHapticFeedback.current
    val pickDay: (LocalDate) -> Unit = { day ->
        if (day != selectedDate && !day.isAfter(today)) {
            vm.setSelectedDate(day)
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    val isToday = selectedDate == today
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
                            .clip(RoundedCornerShape(20.dp))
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
                                containerColor = AppColors.Calorie.copy(alpha = 0.12f),
                                contentColor = AppColors.Calorie,
                                disabledContainerColor = AppColors.Calorie.copy(alpha = 0.12f),
                                disabledContentColor = AppColors.Calorie.copy(alpha = 0.45f)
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
            MacroBarStyle.HORIZONTAL -> 10.dp
            MacroBarStyle.COMPACT -> if (roomAboveActions < 560.dp) 12.dp else 18.dp
            MacroBarStyle.VERTICAL -> 20.dp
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
            // with horizontal pagination across 53 weeks of history.
            item {
                DiaryDateHeader(selectedDate, onPick = pickDay)
                Box(Modifier.padding(horizontal = 16.dp, vertical = if (barStyle == MacroBarStyle.HORIZONTAL) 0.dp else 4.dp)) {
                    WeekEnergyStrip(
                        selectedDate = selectedDate,
                        onSelect = vm::setSelectedDate,
                        weekStartsOnMonday = weekStartsOnMonday
                    )
                }
            }

            // Calorie hero + macros + View More — grouped so the day-swipe gesture covers only
            // this top region, not the food log below "View More". Swipe left/right to change day;
            // the horizontal-only detector lets the LazyColumn keep scrolling vertically.
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().pointerInput(selectedDate, today) {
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
                    Spacer(Modifier.height(summaryGap))
                    val demo = if (BuildConfig.DEBUG) {
                        remember(ui.date, ui.todayEntries) { SampleDataSeeder.homeActivity(ui.date, ui.todayEntries) }
                    } else null
                    CalorieHero(
                        current = ui.caloriesToday,
                        goal = ui.profile?.effectiveCalories ?: 2000,
                        // Like the steps, these keep the last day's values for the moment the new
                        // day's take to load; hiding them would make the whole summary jump.
                        maintenance = ui.maintenance?.calories,
                        healthEnergy = ui.healthEnergy?.second ?: demo?.energy,
                        steps = ui.dailySteps ?: demo?.steps,
                        forecast = ui.weightForecast?.takeIf { ui.date == LocalDate.now() }
                            ?.let { homeForecast(it, WeightForecastFormat(usesPounds = !ui.weightMetric)) },
                        onForecastTap = { container.navigator.showWeightForecast() }
                    )
                    Spacer(Modifier.height(summaryGap.coerceAtMost(18.dp)))
                    // Two nutrients a row, each a slanted-segment loading bar.
                    val homeBars = ui.homeTopNutrients.take(4).map { nutrient ->
                        HomeNutrientBar(
                            label = stringResource(nutrient.displayNameRes),
                            current = nutrient.current(ui.todayEntries),
                            goal = nutrient.goal(ui.profile, ui.optionalNutrientGoals).toDouble(),
                            unit = nutrient.unit,
                        )
                    } + listOfNotNull(
                        if (ui.waterTrackingEnabled) HomeNutrientBar(
                            label = stringResource(R.string.water),
                            current = ui.waterUnit.displayAmount(ui.waterTodayMl),
                            goal = ui.waterUnit.displayAmount(ui.waterDailyGoalMl),
                            unit = if (ui.waterUnit == WaterUnit.FLUID_OUNCES) " fl oz" else "ml",
                        ) else null
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(if (barStyle == MacroBarStyle.HORIZONTAL) 8.dp else 12.dp)
                    ) {
                        homeBars.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                pair.forEach { bar ->
                                    MacroLoadingBar(bar.label, bar.current, bar.goal, bar.unit, Modifier.weight(1f))
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (compactHome) 0.dp else 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(modifier = Modifier.testTag("home.viewMore").clickable(role = Role.Button) { showNutritionDetail = true }) {
                            ViewMoreButton()
                        }
                    }
                }
            }

            if (ui.hasFailedMealDraft && !selectionMode && ui.activeFast == null) {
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
                item { SectionHeader(if (isToday) stringResource(R.string.home_todays_diary) else stringResource(R.string.home_diary)) }
                item {
                    SectionCardWrapper(isFirst = true, isLast = true) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                            Text(
                                stringResource(R.string.home_no_diary_entries),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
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
                        val rowShape = sectionCardShape(isFirst, isLast)
                        SectionCardWrapper(isFirst = isFirst, isLast = isLast, transparent = true) {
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
                                        rowShape = rowShape,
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
                                        rowShape = rowShape,
                                        onDelete = { pendingDiaryDeletion = item }
                                    )
                                }
                                is HomeDiaryItem.Fasting -> {
                                    SwipeableFastingRow(
                                        session = item.session,
                                        rowShape = rowShape,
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
                VoiceAssistantButton(onClick = container.voiceAssistant::requestStart, profile = mascots.profile)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ui.activeFast == null) {
                    shortcuts.methods.filterNotNull().forEach { method ->
                        Box(
                            Modifier.testTag("home.foodShortcut.${method.storageKey}")
                                .size(48.dp).shadow(4.dp, CircleShape).background(AppColors.Calorie)
                                .clickable { performFoodLogMethod(method) },
                            contentAlignment = Alignment.Center
                        ) { Icon(method.icon, stringResource(method.titleRes), tint = Color.White) }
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
                    tint = Color.White,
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
                        if (ui.activeFast == null) {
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
                        if (ui.waterTrackingEnabled) {
                            maybeFoodBoundaryHairline()
                            SheetGlassDropdownMenuItem(
                                label = stringResource(R.string.water),
                                leadingIcon = Icons.Filled.WaterDrop,
                                trailingIcon = Icons.Filled.ChevronRight
                            ) { addMenuDestination = AddMenuDestination.Water }
                        }
                        if (ui.fastingTrackingEnabled) {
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
            onSubmit = { showText = false; draftPrefs.edit().remove("text").apply(); vm.analyzeText(it) }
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
            onReprocess = { updatedEntry, updatedNote ->
                vm.reprocessFoodEntry(updatedEntry, updatedNote)
            },
            onSave = { updated ->
                vm.updateEntry(updated)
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

    if (showNutritionDetail) {
        NutritionDetailSheet(
            entries = ui.todayEntries,
            profile = ui.profile,
            homeTopNutrients = ui.homeTopNutrients,
            optionalGoals = ui.optionalNutrientGoals,
            waterTrackingEnabled = ui.waterTrackingEnabled,
            waterCurrentMl = ui.waterTodayMl,
            waterGoalMl = ui.waterDailyGoalMl,
            waterUnit = ui.waterUnit,
            aminoAcidsEnabled = ui.aminoAcidEstimatesEnabled,
            onHomeTopNutrientsChange = vm::setHomeTopNutrients,
            onDismiss = { showNutritionDetail = false }
        )
    }

    if (ui.analyzing) {
        AnalyzingOverlay(
            imageBytes = ui.pendingImageBytes,
            progress = ui.analysisProgress,
            onCancel = vm::cancelAnalysis
        )
    }
    ui.pendingAnalysis?.let { analysis ->
        val initialTimestamp = remember(analysis) { vm.timestampForSelectedDay() }
        FoodResultSheet(
            analysis = analysis,
            imageBytesList = ui.pendingImageBytesList,
            preferGramsByDefault = ui.preferGramsByDefault,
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
                onDismiss = { vm.dismissPending() }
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

@Composable
private fun ActiveFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onClick: () -> Unit
) {
    var now by remember(session.id) { mutableStateOf(Instant.now()) }
    LaunchedEffect(session.id) {
        while (true) {
            delay(1_000)
            now = Instant.now()
        }
    }
    val elapsed = session.durationSeconds(now)
    val progress = (elapsed.toFloat() / (session.goalMinutes * 60f)).coerceIn(0f, 1f)
    val context = LocalContext.current
    val timeFormatter = remember(context) {
        DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.035f))
                ),
                rowShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .padding(end = diaryActionClearance)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FastingEmojiTile()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.fasting_in_progress), fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.fasting_started_format, timeFormatter.format(session.startedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatFastingDuration(elapsed),
                    color = AppColors.Calorie,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
        }
        Spacer(Modifier.height(9.dp))
        SlantedSegmentBar(progress, AppColors.CalorieGradientColors, height = 7.dp, count = 16)
    }
}

@Composable
private fun CompletedFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val timeFormatter = remember(context) {
        DateTimeFormatter.ofPattern(clockTimePattern(context), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.035f))
                ),
                rowShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .padding(end = diaryActionClearance),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FastingEmojiTile()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.fasting_completed_format, formatFastingDuration(session.durationSeconds())),
                fontWeight = FontWeight.SemiBold
            )
            session.endedAt?.let { endedAt ->
                Text(
                    "${timeFormatter.format(session.startedAt)} – ${timeFormatter.format(endedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
        }
        Text(
            stringResource(R.string.fasting_goal_format, formatFastingDuration(session.goalMinutes.toLong() * 60)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
        )
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
    }
}

@Composable
private fun FastingEmojiTile() {
    Box(
        Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = "⏳", fontSize = 28.sp)
    }
}

@Composable
private fun FastingGoalDialog(
    title: String,
    initialMinutes: Int,
    confirmLabel: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var hours by remember(initialMinutes) { mutableIntStateOf((initialMinutes / 60).coerceIn(1, 168)) }
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.fasting_choose_goal),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f)
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { hours = (hours - 1).coerceAtLeast(1) }) {
                Text("−", fontSize = 28.sp, color = AppColors.Calorie)
            }
            Text("$hours ${stringResource(R.string.fasting_hours)}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { hours = (hours + 1).coerceAtMost(168) }) {
                Text("+", fontSize = 28.sp, color = AppColors.Calorie)
            }
        }
        FudGlassDialogActions(
            primaryText = confirmLabel,
            onPrimary = { onConfirm(hours * 60) },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun FastingSessionDialog(
    session: FastingSession,
    onSave: (FastingSession) -> Unit,
    onEndNow: (FastingSession) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var startedAt by remember(session.id) { mutableStateOf(session.startedAt) }
    var endedAt by remember(session.id) { mutableStateOf(session.endedAt ?: Instant.now()) }
    var goalHours by remember(session.id) { mutableIntStateOf((session.goalMinutes / 60).coerceIn(1, 168)) }
    val dateTimeFormatter = remember(context) {
        DateTimeFormatter.ofPattern("${localizedDatePattern("yMMMd") ?: "MMM d, yyyy"} • ${clockTimePattern(context)}", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(
            stringResource(if (session.isActive) R.string.fasting_active else R.string.fasting_edit),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )
        FastingEditorRow(
            label = stringResource(R.string.fasting_started),
            value = dateTimeFormatter.format(startedAt),
            onClick = { showInstantPicker(context, startedAt) { startedAt = it } }
        )
        if (!session.isActive) {
            FastingEditorRow(
                label = stringResource(R.string.fasting_ended),
                value = dateTimeFormatter.format(endedAt),
                onClick = { showInstantPicker(context, endedAt) { endedAt = maxOf(it, startedAt) } }
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_fasting_goal), fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { goalHours = (goalHours - 1).coerceAtLeast(1) }) { Text("−", color = AppColors.Calorie) }
                Text(stringResource(R.string.settings_fasting_goal_value, goalHours), fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { goalHours = (goalHours + 1).coerceAtMost(168) }) { Text("+", color = AppColors.Calorie) }
            }
        }

        if (session.isActive) {
            Button(
                onClick = {
                    onEndNow(session.copy(startedAt = startedAt, goalMinutes = goalHours * 60))
                },
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Calorie),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.fasting_end))
            }
        }
        TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFFF453A))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (session.isActive) R.string.fasting_cancel else R.string.fasting_delete),
                color = Color(0xFFFF453A)
            )
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_save),
            onPrimary = {
                onSave(
                    session.copy(
                        startedAt = startedAt,
                        endedAt = if (session.isActive) null else maxOf(endedAt, startedAt),
                        goalMinutes = goalHours * 60
                    )
                )
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun FastingEditorRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
    }
}

private fun showInstantPicker(context: android.content.Context, initial: Instant, onPicked: (Instant) -> Unit) {
    val zone = ZoneId.systemDefault()
    val value = initial.atZone(zone)
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    onPicked(ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, zone).toInstant())
                },
                value.hour,
                value.minute,
                android.text.format.DateFormat.is24HourFormat(context)
            ).show()
        },
        value.year,
        value.monthValue - 1,
        value.dayOfMonth
    ).show()
}

// ── Week strip (iOS port) ────────────────────────────────────────────

@Composable
private fun WeekStripSection(selectedDate: LocalDate, onSelect: (LocalDate) -> Unit) {
    val firstDow = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val weekStart = remember(selectedDate, firstDow) {
        val offset = ((selectedDate.dayOfWeek.value - firstDow.value) + 7) % 7
        selectedDate.minusDays(offset.toLong())
    }
    val today = remember { LocalDate.now() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        for (i in 0..6) {
            val date = weekStart.plusDays(i.toLong())
            val isSel = date == selectedDate
            val isTdy = date == today
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(date) }
                    )
            ) {
                Text(
                    shortDay(date.dayOfWeek),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isSel) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSel) AppColors.CalorieGradient
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .then(
                            if (isTdy && !isSel) Modifier.border(1.5.dp, AppColors.Calorie.copy(alpha = 0.35f), CircleShape)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        date.dayOfMonth.toString(),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isSel -> Color.White
                            isTdy -> AppColors.Calorie
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
    }
}

/** One-letter weekday in the user's language — "M" (en), "P" for pondělí (cs). */
private fun shortDay(dow: DayOfWeek): String =
    dow.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault())

// ── Calorie hero ─────────────────────────────────────────────────────

@Composable
private fun CalorieHero(
    current: Int,
    goal: Int,
    maintenance: Int?,
    healthEnergy: HealthDailyEnergy?,
    steps: Int?,
    /** Where weight is heading. Opens Progress. */
    forecast: HomeForecast? = null,
    onForecastTap: () -> Unit = {}
) {
    val energyUnit = LocalEnergyUnit.current
    val total = healthEnergy?.totalCalories
    val burn = when {
        total != null && total > 0 -> stringResource(R.string.home_burned, energyUnit.number(total))
        healthEnergy != null && healthEnergy.activeCalories > 0 ->
            "${stringResource(R.string.weekly_recap_active_burn)}: ${energyUnit.number(healthEnergy.activeCalories)}"
        else -> null
    }
    val stepLabel = steps?.let { pluralStringResource(R.plurals.home_daily_steps, it, it.formattedWholeNumber()) }
    val estimates = buildList<HomeEstimate> {
        if (maintenance != null && maintenance > 0) {
            add(HomeEstimate(energyUnit.number(maintenance), stringResource(R.string.home_maintenance)))
            if (current > 0) {
                val balance = DailySummaryPolicy.balance(eatenCalories = current, burnedCalories = maintenance)
                val label = when (balance.direction) {
                    CalorieBalanceDirection.DEFICIT -> R.string.home_deficit
                    CalorieBalanceDirection.SURPLUS -> R.string.home_surplus
                    CalorieBalanceDirection.BALANCED -> R.string.home_balanced
                }
                add(HomeEstimate(energyUnit.number(balance.differenceCalories), stringResource(label), balance.direction))
            }
        }
    }
    val hasActivity = burn != null || stepLabel != null
    // Kept here, above the two layouts below, so switching between them never refills the dial.
    val ratio = if (goal > 0) (current.toFloat() / goal).coerceIn(0f, 1f) else 0f
    val fill = rememberLaunchFill(ratio)
    val dialFill = { fill.value }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = LocalTextStyle.current.copy(
            fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium
        )
        // Measure the actual translated labels before placing the four rows beside the dial.
        val available = with(density) { (maxWidth - 196.dp - 14.dp - 20.dp).roundToPx() }
        fun fits(text: String) = measurer.measure(text, style, softWrap = false).size.width <= available
        val sideBySide = (estimates.isNotEmpty() || hasActivity || forecast != null) &&
            listOfNotNull(burn, stepLabel, forecast?.text).all(::fits) &&
            estimates.all { fits(it.value) && fits(it.label) }
        ProvideTextStyle(style) {
            if (sideBySide) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CalorieDial(current, goal, dialFill)
                    val gap = if (density.fontScale > 1.15f) 4.dp else 8.dp
                    Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(gap)) {
                        estimates.forEach { EnergyValue(it, wrap = !fits(it.text)) }
                        if (estimates.isNotEmpty() && hasActivity) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                        }
                        HomeActivitySummary(burn, stepLabel)
                        if (forecast != null) {
                            if (estimates.isNotEmpty() || hasActivity) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                            }
                            ForecastValue(forecast, onForecastTap)
                        }
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CalorieDial(current, goal, dialFill)
                    if (estimates.isNotEmpty()) SummaryRow { estimates.forEach { EnergyValue(it) } }
                    if (hasActivity) SummaryRow { HomeActivitySummary(burn, stepLabel) }
                    if (forecast != null) ForecastValue(forecast, onForecastTap)
                }
            }
        }
    }
}

@Composable
private fun CalorieDial(current: Int, goal: Int, fill: () -> Float) {
    val energyUnit = LocalEnergyUnit.current
    val shownCurrent = energyUnit.displayValue(current)
    val shownGoal = energyUnit.displayValue(goal)
    val formattedCurrent = shownCurrent.formattedWholeNumber()
    val statusText = when {
        goal <= 0 -> stringResource(R.string.home_macro_no_goal)
        current < goal -> stringResource(
            energyUnit.pick(R.string.home_kcal_left_format, R.string.home_kj_left_format),
            (shownGoal - shownCurrent).formattedWholeNumber()
        )
        current > goal -> stringResource(R.string.home_macro_over_format, (shownCurrent - shownGoal).formattedWholeNumber())
        else -> stringResource(R.string.home_macro_goal_reached)
    }
    val gradientColors = listOf(AppColors.CalorieStart, AppColors.CalorieEnd)
    val trackColor = AppColors.Calorie.copy(alpha = 0.12f)

    Box(
        modifier = Modifier.width(196.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f)
        ) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.width - stroke)
            val topLeft = Offset(inset, inset)
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.5.dp.toPx(), 5.dp.toPx()), 0f)
            drawArc(
                color = trackColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt, pathEffect = dash)
            )
            drawArc(
                brush = Brush.horizontalGradient(gradientColors),
                startAngle = 180f,
                sweepAngle = 180f * fill(),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt, pathEffect = dash)
            )
        }

        // Centered readout, sitting inside the dome
        Column(
            modifier = Modifier.padding(top = 21.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // The dome's numbers carry no unit, so its heading names the unit in use.
            Text(
                stringResource(
                    if (energyUnit == EnergyUnit.KJ) R.string.home_kilojoules else R.string.widget_calories
                ).uppercase(LocalConfiguration.current.locales[0]),
                modifier = Modifier.widthIn(max = 94.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(6.sp, 12.sp, 0.5.sp),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            Text(
                formattedCurrent,
                modifier = Modifier.widthIn(max = 148.dp),
                autoSize = TextAutoSize.StepBased(18.sp, 42.sp, 1.sp),
                style = TextStyle(
                    brush = Brush.linearGradient(gradientColors),
                    fontSize = 42.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            val goalLabel = stringResource(R.string.progress_stat_goal)
            val accent = AppColors.Calorie
            Text(
                text = buildAnnotatedString {
                    if (goal > 0 && current != goal) {
                        append("$goalLabel ${shownGoal.formattedWholeNumber()}")
                        append(if (LocalDensity.current.fontScale > 1.15f) " · " else "  ·  ")
                    }
                    withStyle(SpanStyle(color = accent)) { append(statusText) }
                },
                modifier = Modifier.widthIn(max = 172.dp),
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class HomeEstimate(val value: String, val label: String, val direction: CalorieBalanceDirection? = null) {
    val text = "$value $label"
}

@Composable
private fun HomeActivitySummary(burn: String?, steps: String?) {
    if (burn != null) ActivityValue(Icons.Filled.LocalFireDepartment, burn)
    if (steps != null) ActivityValue(Icons.AutoMirrored.Outlined.DirectionsWalk, steps)
}

@Composable
private fun SummaryRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
private fun EnergyValue(estimate: HomeEstimate, wrap: Boolean = false) {
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = if (wrap) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when (estimate.direction) {
            CalorieBalanceDirection.DEFICIT -> Icon(Icons.Filled.SouthEast, null, Modifier.size(16.dp), tint = AppColors.Calorie)
            CalorieBalanceDirection.SURPLUS -> Icon(Icons.Filled.NorthEast, null, Modifier.size(16.dp), tint = AppColors.Calorie)
            else -> Text(
                if (estimate.direction == null) "≈" else "=",
                Modifier.width(16.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = AppColors.Calorie, textAlign = TextAlign.Center
            )
        }
        Text(if (wrap) "${estimate.value}\n${estimate.label}" else estimate.text,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The forecast line: "80 kg · Jan 3", or "Holding steady". [warning]: where recent eating leads,
 *  when that is not what the goal is for. */
private data class HomeForecast(val text: String, val description: String, val warning: Boolean)

@Composable
private fun homeForecast(forecast: WeightPrediction.Forecast, format: WeightForecastFormat): HomeForecast =
    when (val line = forecast.homeLine) {
        is WeightPrediction.HomeLine.Plan -> {
            val (weight, date) = format.weight(line.kg) to format.date(line.days)
            HomeForecast("$weight · $date", stringResource(R.string.weight_forecast_home_a11y, weight, date), false)
        }
        is WeightPrediction.HomeLine.Habit -> {
            val (weight, date) = format.weight(line.kg) to format.date(line.days)
            HomeForecast("$weight · $date", stringResource(R.string.weight_forecast_habit_next, weight, date), forecast.habit.worse)
        }
        WeightPrediction.HomeLine.Steady -> {
            val steady = stringResource(R.string.weight_forecast_steady)
            HomeForecast(steady, "${stringResource(R.string.weight_forecast_title)}, $steady", false)
        }
    }

/** Where weight is heading, tapping through to Progress. */
@Composable
private fun ForecastValue(forecast: HomeForecast, onClick: () -> Unit) {
    Row(
        Modifier
            .testTag("home.weightForecast")
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = forecast.description
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(Icons.Filled.MonitorWeight, contentDescription = null, tint = if (forecast.warning) AwayOrange else AppColors.Calorie, modifier = Modifier.size(16.dp))
        Text(forecast.text, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = AppColors.Calorie.copy(alpha = 0.6f), modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun ActivityValue(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Macro card (iOS port) ────────────────────────────────────────────

// MacroCard moved to ui/components/MacroCard.kt as a verbatim port of
// HomeComponents.swift's struct MacroCard. Imported above.


@Composable
private fun ViewMoreButton() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            stringResource(R.string.home_view_more),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppColors.Calorie.copy(alpha = 0.6f)
        )
        Spacer(Modifier.width(5.dp))
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = AppColors.Calorie.copy(alpha = 0.6f),
            modifier = Modifier.size(11.dp)
        )
    }
}

// ── Section headers / cards / rows ──────────────────────────────────

@Composable
private fun SectionHeader(title: String) {
    // iOS Section header in .insetGrouped List renders the title in sentence case
    // (no uppercase transform), bold, ~22sp on the iOS calorie/food page. Match that.
    Text(
        title,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp)
    )
}

@Composable
private fun MealSectionHeader(
    meal: MealType,
    reserveActionSpace: Boolean = false,
    totalCalories: Int? = null,
    totalProtein: Double = 0.0,
    totalCarbs: Double = 0.0,
    totalFat: Double = 0.0,
    onShare: (() -> Unit)? = null,
    showSortMenu: Boolean = false,
    sortOrder: FoodLogSortOrder = FoodLogSortOrder.STANDARD,
    sortMenuExpanded: Boolean = false,
    onSortClick: () -> Unit = {},
    onSortDismiss: () -> Unit = {},
    onSortOrderSelected: (FoodLogSortOrder) -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = if (reserveActionSpace) 90.dp else 22.dp,
                top = if (showSortMenu) 2.dp else 14.dp, bottom = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                mealIcon(meal),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp).testTag("home.mealHeader.${meal.name}.icon")
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(meal.displayNameRes),
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                modifier = Modifier.weight(1f, fill = false).testTag("home.mealHeader.${meal.name}.title")
            )
            if (showSortMenu) {
                Spacer(Modifier.width(12.dp))
                Box {
                    Row(
                        modifier = Modifier.clickable { onSortClick() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = null,
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            stringResource(R.string.sort),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Calorie
                        )
                    }
                    SheetGlassDropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = onSortDismiss,
                        menuWidth = 226.dp
                    ) {
                        for (order in FoodLogSortOrder.values()) {
                            SheetGlassDropdownMenuItem(
                                label = stringResource(order.displayNameRes),
                                selected = order == sortOrder,
                                reserveSelectionSlot = true,
                                onClick = { onSortOrderSelected(order) }
                            )
                        }
                    }
                }
            }
            // Share remains a separate target next to the title and sort control.
            if (onShare != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Filled.IosShare,
                    contentDescription = stringResource(R.string.cd_share_meal),
                    tint = AppColors.Calorie,
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onShare)
                        .padding(4.dp)
                        .size(18.dp),
                )
            }
        }
        // Later meal headers can sit beside the shortcuts when the diary opens.
        if (totalCalories != null) {
            FlowRow(
                maxItemsInEachRow = if (reserveActionSpace && !showSortMenu) 1 else 2,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .fillMaxWidth()
                    .testTag("home.mealHeader.${meal.name}.totals"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    energyText(totalCalories),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
                Text(
                    stringResource(R.string.home_meal_macro_summary_format, totalProtein.roundToInt(), totalCarbs.roundToInt(), totalFat.roundToInt()),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                )
            }
        }
    }
}

internal sealed interface HomeDiaryItem {
    val stableId: String
    val timestamp: Instant
    val meal: MealType

    data class Food(val entry: FoodEntry) : HomeDiaryItem {
        override val stableId: String = "food-${entry.id}"
        override val timestamp: Instant = entry.timestamp
        override val meal: MealType = entry.mealType
    }

    data class Water(val entry: WaterEntry) : HomeDiaryItem {
        override val stableId: String = "water-${entry.id}"
        override val timestamp: Instant = entry.date
        override val meal: MealType = CurrentMealSchedule.value.mealTypeAt(
            entry.date.atZone(ZoneId.systemDefault()).toLocalTime()
        )
    }

    data class Fasting(val session: FastingSession) : HomeDiaryItem {
        override val stableId: String = "fasting-${session.id}"
        override val timestamp: Instant = session.endedAt ?: session.startedAt
        override val meal: MealType = CurrentMealSchedule.value.mealTypeAt(
            timestamp.atZone(ZoneId.systemDefault()).toLocalTime()
        )
    }
}

internal data class HomeDiaryMealGroup(
    val id: String,
    val meal: MealType,
    val items: List<HomeDiaryItem>
) {
    val foodEntries: List<FoodEntry>
        get() = items.mapNotNull { (it as? HomeDiaryItem.Food)?.entry }
    val totalCalories: Int get() = foodEntries.sumOf { it.calories }
    val totalProtein: Double get() = foodEntries.sumOf { it.protein }
    val totalCarbs: Double get() = foodEntries.sumOf { it.carbs }
    val totalFat: Double get() = foodEntries.sumOf { it.fat }
}

internal fun homeDiaryMealGroups(
    foodEntries: List<FoodEntry>,
    waterEntries: List<WaterEntry>,
    fastingSessions: List<FastingSession> = emptyList(),
    sortOrder: FoodLogSortOrder
): List<HomeDiaryMealGroup> {
    val items = buildList {
        foodEntries.forEach { add(HomeDiaryItem.Food(it)) }
        waterEntries.forEach { add(HomeDiaryItem.Water(it)) }
        fastingSessions.forEach { add(HomeDiaryItem.Fasting(it)) }
    }.sortedByDescending { it.timestamp }

    return when (sortOrder) {
        FoodLogSortOrder.STANDARD -> {
            val grouped = items.groupBy { it.meal }
            listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK, MealType.OTHER)
                .mapNotNull { meal ->
                    val mealItems = grouped[meal].orEmpty()
                    if (mealItems.isEmpty()) null else HomeDiaryMealGroup(
                        id = "standard-${meal.name}",
                        meal = meal,
                        items = mealItems
                    )
                }
        }
        FoodLogSortOrder.LATEST_MEALS_FIRST -> latestDiaryMealRuns(items)
    }
}

private fun latestDiaryMealRuns(items: List<HomeDiaryItem>): List<HomeDiaryMealGroup> {
    val groups = mutableListOf<HomeDiaryMealGroup>()
    var currentMeal: MealType? = null
    val currentItems = mutableListOf<HomeDiaryItem>()

    fun appendCurrentGroup() {
        val meal = currentMeal ?: return
        if (currentItems.isEmpty()) return
        groups += HomeDiaryMealGroup(
            id = "latest-${groups.size}-${meal.name}-${currentItems.first().stableId}",
            meal = meal,
            items = currentItems.toList()
        )
    }

    for (item in items) {
        if (item.meal == currentMeal) {
            currentItems += item
        } else {
            appendCurrentGroup()
            currentMeal = item.meal
            currentItems.clear()
            currentItems += item
        }
    }

    appendCurrentGroup()
    return groups
}

private data class FoodLogMealGroup(
    val id: String,
    val meal: MealType,
    val entries: List<FoodEntry>
) {
    // Combined nutrients for this meal group (issue #103: chicken + pasta + sauce = one total).
    val totalCalories: Int get() = entries.sumOf { it.calories }
    val totalProtein: Double get() = entries.sumOf { it.protein }
    val totalCarbs: Double get() = entries.sumOf { it.carbs }
    val totalFat: Double get() = entries.sumOf { it.fat }
}

private fun foodLogMealGroups(
    entries: List<FoodEntry>,
    sortOrder: FoodLogSortOrder
): List<FoodLogMealGroup> = when (sortOrder) {
    FoodLogSortOrder.STANDARD -> {
        val grouped = entries.groupBy { it.mealType }
        listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK, MealType.OTHER)
            .mapNotNull { meal ->
                val mealEntries = grouped[meal].orEmpty()
                if (mealEntries.isEmpty()) null else FoodLogMealGroup(
                    id = "standard-${meal.name}",
                    meal = meal,
                    entries = mealEntries
                )
            }
    }
    FoodLogSortOrder.LATEST_MEALS_FIRST -> latestMealRuns(entries)
}

private fun latestMealRuns(entries: List<FoodEntry>): List<FoodLogMealGroup> {
    val sortedEntries = entries.sortedByDescending { it.timestamp }
    val groups = mutableListOf<FoodLogMealGroup>()
    var currentMeal: MealType? = null
    val currentEntries = mutableListOf<FoodEntry>()

    fun appendCurrentGroup() {
        val meal = currentMeal ?: return
        if (currentEntries.isEmpty()) return
        groups += FoodLogMealGroup(
            id = "latest-${groups.size}-${meal.name}-${currentEntries.first().id}",
            meal = meal,
            entries = currentEntries.toList()
        )
    }

    for (entry in sortedEntries) {
        if (entry.mealType == currentMeal) {
            currentEntries += entry
        } else {
            appendCurrentGroup()
            currentMeal = entry.mealType
            currentEntries.clear()
            currentEntries += entry
        }
    }

    appendCurrentGroup()
    return groups
}

private fun mealIcon(meal: MealType): ImageVector = when (meal) {
    MealType.BREAKFAST -> Icons.Filled.WbTwilight
    MealType.LUNCH -> Icons.Filled.WbSunny
    MealType.DINNER -> Icons.Filled.Bedtime
    MealType.SNACK -> Icons.Filled.Coffee
    MealType.OTHER -> Icons.Filled.Restaurant
}

private fun sectionCardShape(isFirst: Boolean, isLast: Boolean): RoundedCornerShape {
    // 22dp corners on the meal card matches the softer iOS look (was 14dp).
    return when {
        isFirst && isLast -> RoundedCornerShape(22.dp)
        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        else -> RoundedCornerShape(0.dp)
    }
}

@Composable
private fun SectionCardWrapper(
    isFirst: Boolean,
    isLast: Boolean,
    transparent: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = sectionCardShape(isFirst, isLast)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(if (transparent) Color.Transparent else MaterialTheme.colorScheme.surface)
    ) { content() }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .padding(start = 102.dp, end = 14.dp)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
    )
}

/**
 * Swipe-to-action wrapper around FoodRow.
 *
 * - Swipe right-to-left (trailing) past threshold → delete (mirrors iOS swipeActions
 *   trailing destructive button).
 * - Swipe left-to-right (leading) past threshold → toggle favorite (mirrors iOS
 *   .swipeActions secondary heart button).
 * - Tap → open EditFoodEntrySheet (matches iOS .onTapGesture).
 *
 * The dismiss state is reset on a no-confirm swing-back so partial swipes don't
 * leave the row stuck mid-flight when the user releases short of the threshold.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableFoodRow(
    entry: FoodEntry,
    isFavorite: Boolean,
    rowShape: RoundedCornerShape,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {},
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val density = LocalDensity.current
    var offsetPx by remember(entry.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            if (!selectionMode) {
                SwipeBackground(offsetPx = offsetPx, isFavorite = isFavorite)
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(if (selectionMode) 0 else offsetPx.roundToInt(), 0) }
                    .then(
                        if (selectionMode) {
                            Modifier.clickable(onClick = onTap)
                        } else {
                            Modifier
                                .pointerInput(entry.id, swipe) {
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, swipe.limit)
                                        },
                                        onDragEnd = {
                                            val finalOffset = offsetPx
                                            offsetPx = 0f
                                            when {
                                                finalOffset <= -swipe.delete -> onDelete()
                                                finalOffset >= swipe.favorite -> onToggleFavorite()
                                            }
                                        },
                                        onDragCancel = {
                                            offsetPx = 0f
                                        }
                                    )
                                }
                                .combinedClickable(
                                    onClick = onTap,
                                    onLongClick = onLongPress
                                )
                        }
                    )
            ) {
                FoodRow(
                    entry = entry,
                    isFavorite = isFavorite,
                    rowShape = rowShape,
                    compactMetadata = !selectionMode,
                    selectionMode = selectionMode,
                    selected = selected
                )
            }
        }
    }
}


@Composable
private fun SwipeableWaterRow(
    entry: WaterEntry,
    unit: WaterUnit,
    rowShape: RoundedCornerShape,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    var offsetPx by remember(entry.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            SwipeBackground(offsetPx = offsetPx, isFavorite = false)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(entry.id, swipe) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, 0f)
                            },
                            onDragEnd = {
                                val shouldDelete = offsetPx <= -swipe.delete
                                offsetPx = 0f
                                if (shouldDelete) onDelete()
                            },
                            onDragCancel = { offsetPx = 0f }
                        )
                    }
            ) {
                WaterLogRow(entry = entry, unit = unit, rowShape = rowShape)
            }
        }
    }
}

@Composable
private fun SwipeableFastingRow(
    session: FastingSession,
    rowShape: RoundedCornerShape,
    onTap: () -> Unit,
    onDelete: () -> Unit
) {
    if (session.isActive) {
        ActiveFastingRow(session = session, rowShape = rowShape, onClick = onTap)
        return
    }

    val density = LocalDensity.current
    var offsetPx by remember(session.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val swipe = with(density) { diarySwipeThresholds(maxWidth.toPx(), 150.dp.toPx(), 220.dp.toPx()) }
        Box(Modifier.fillMaxWidth()) {
            SwipeBackground(offsetPx = offsetPx, isFavorite = false)
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .pointerInput(session.id, swipe) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                offsetPx = (offsetPx + dragAmount).coerceIn(-swipe.limit, 0f)
                            },
                            onDragEnd = {
                                val shouldDelete = offsetPx <= -swipe.delete
                                offsetPx = 0f
                                if (shouldDelete) onDelete()
                            },
                            onDragCancel = { offsetPx = 0f }
                        )
                    }
            ) {
                CompletedFastingRow(session = session, rowShape = rowShape, onClick = onTap)
            }
        }
    }
}

internal data class DiarySwipeThresholds(val limit: Float, val favorite: Float, val delete: Float)

/** Keep the old distances on wide layouts and leave room to trigger either action on the narrow rail layout. */
internal fun diarySwipeThresholds(widthPx: Float, favoritePx: Float, deletePx: Float) = DiarySwipeThresholds(
    limit = widthPx * 0.72f,
    favorite = minOf(favoritePx, widthPx * 0.44f),
    delete = minOf(deletePx, widthPx * 0.60f)
)

@Composable
private fun BoxScope.SwipeBackground(offsetPx: Float, isFavorite: Boolean) {
    if (offsetPx == 0f) {
        Box(Modifier.matchParentSize())
        return
    }
    val (bg, icon, label) = if (offsetPx < 0f) {
        Triple(
            Color(0xFFD32F2F),
            Icons.Filled.Delete,
            stringResource(R.string.home_swipe_delete)
        )
    } else {
        Triple(
            AppColors.Calorie,
            if (isFavorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite,
            if (isFavorite) stringResource(R.string.home_swipe_unfavorite) else stringResource(R.string.home_swipe_favorite)
        )
    }
    // iOS Mail-style trailing reveal: paint only the area the foreground has
    // moved out of, pinned to the matching edge. Width = absolute offset.
    val widthPx = kotlin.math.abs(offsetPx)
    val widthDp = with(LocalDensity.current) { widthPx.toDp() }
    val alignment = if (offsetPx < 0f) Alignment.CenterEnd else Alignment.CenterStart

    Box(Modifier.matchParentSize()) {
        Box(
            Modifier
                .align(alignment)
                .fillMaxHeight()
                .width(widthDp)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            if (widthPx > 24f) {
                Icon(icon, contentDescription = label, tint = Color.White)
            }
        }
    }
}

@Composable
private fun WaterLogRow(
    entry: WaterEntry,
    unit: WaterUnit,
    rowShape: RoundedCornerShape
) {
    val ctx = LocalContext.current
    val time = remember(entry.date, ctx) {
        DateTimeFormatter
            .ofPattern(clockTimePattern(ctx), Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(entry.date)
    }

    Row(
        Modifier
            .testTag("diary.water.${entry.id}")
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .background(AppColors.Calorie.copy(alpha = 0.025f))
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.035f),
                        AppColors.Calorie.copy(alpha = 0.07f)
                    )
                ),
                rowShape
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "💧",
                fontSize = 28.sp
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.water),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                time,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
            )
        }
        Text(
            unit.format(entry.milliliters),
            modifier = Modifier.padding(end = diaryActionClearance),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.Calorie
        )
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
internal fun FoodRow(
    entry: FoodEntry,
    isFavorite: Boolean = false,
    rowShape: RoundedCornerShape = RoundedCornerShape(22.dp),
    compactMetadata: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false
) {
    val ctx = LocalContext.current
    val timeFmt = remember(ctx) {
        DateTimeFormatter.ofPattern(clockTimePattern(ctx), Locale.getDefault()).withZone(ZoneId.systemDefault())
    }
    val container = (ctx.applicationContext as com.apoorvdarshan.calorietracker.FudAIApp).container
    val scope = rememberCoroutineScope()
    val hasPhotos = entry.allImageFilenames.isNotEmpty()
    val thumbnail = rememberFoodThumbnailCandidate(container.imageStore, entry.thumbnailImageFilenames)
    val bitmap = thumbnail?.second
    var previewPhotos by remember { mutableStateOf<Pair<List<android.graphics.Bitmap>, Int>?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    val time = timeFmt.format(entry.timestamp).lowercase()
    val largeText = compactMetadata && LocalDensity.current.fontScale > 1.15f
    Row(
        Modifier
            .testTag("diary.food.${entry.id}")
            .fillMaxWidth()
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
            .background(
                if (selected) AppColors.Calorie.copy(alpha = 0.12f)
                else AppColors.Calorie.copy(alpha = 0.025f)
            )
            .border(
                0.7.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.035f),
                        AppColors.Calorie.copy(alpha = 0.07f)
                    )
                ),
                rowShape
            )
            .padding(horizontal = if (largeText) 10.dp else 14.dp, vertical = if (compactMetadata) 9.dp else 12.dp)
            .padding(end = if (compactMetadata) diaryActionClearance else 0.dp),
        verticalAlignment = if (compactMetadata) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(if (largeText) 8.dp else 12.dp)
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier
                    .padding(top = 28.dp)
                    .size(26.dp)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                Modifier
                    .size(if (largeText) 48.dp else if (compactMetadata) 56.dp else 76.dp)
                    .testTag("diary.food.${entry.id}.thumbnail")
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .then(
                        if (hasPhotos && !selectionMode) {
                            Modifier.clickable {
                                scope.launch {
                                    isLoadingPreview = true
                                    val loaded = withContext(Dispatchers.IO) {
                                        entry.allImageFilenames.mapNotNull { filename ->
                                            container.imageStore.loadForViewer(filename)?.let { filename to it }
                                        }
                                    }
                                    isLoadingPreview = false
                                    if (loaded.isNotEmpty()) {
                                        val initialIndex = foodPhotoViewerInitialIndex(
                                            loaded.map { (filename, _) -> filename },
                                            thumbnail?.first
                                        )
                                        previewPhotos = loaded.map { (_, photo) -> photo } to initialIndex
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    bitmap != null -> androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_view_full_photo),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                    )
                    entry.emoji != null -> Text(entry.emoji ?: "", fontSize = if (largeText) 28.sp else 36.sp)
                    else -> Icon(
                        Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = AppColors.Calorie,
                        modifier = Modifier.size(28.dp)
                    )
                }
                if (entry.allImageFilenames.size > 1) {
                    Text(
                        "+${entry.allImageFilenames.size - 1}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
            if (compactMetadata) Text(
                time,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            Modifier.weight(1f).padding(top = if (compactMetadata) 0.dp else 2.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMetadata) 4.dp else 6.dp)
        ) {
            // Home puts the time under the thumbnail to keep serving details near the leading edge.
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        entry.name,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isFavorite) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = stringResource(R.string.cd_favorited),
                            tint = AppColors.Calorie,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (!compactMetadata) Text(
                    time,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(if (largeText) 3.dp else 5.dp)) {
                Text(
                    energyText(entry.calories),
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie
                )
                val serving = entry.servingSizeGrams?.takeIf { it > 0 }?.let { gramsText(it) } ?: run {
                    val quantity = ServingUnitOption.formatQuantity(entry.reviewServingReference)
                    "$quantity ${stringResource(R.string.sheet_serving)}"
                }
                Text(
                    "· $serving",
                    modifier = Modifier.alignByBaseline(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            // Macro pills (P / C / F) — tinted dark capsules with gray text.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                MacroChip(stringResource(R.string.macro_abbrev_protein), entry.protein)
                MacroChip(stringResource(R.string.macro_abbrev_carbs), entry.carbs)
                MacroChip(stringResource(R.string.macro_abbrev_fat), entry.fat)
            }
        }
    }
    if (isLoadingPreview) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
            }
        }
    }
    previewPhotos?.let { (bitmaps, index) ->
        FullScreenImageViewer(
            bitmaps = bitmaps,
            initialIndex = index,
            onDismiss = { previewPhotos = null }
        )
    }
}

@Composable
private fun MacroChip(label: String, value: Double) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(AppColors.Calorie.copy(alpha = 0.10f))
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            "$label ${gramsText(value)}",
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CopyFromDaySheet(
    targetDate: LocalDate,
    allEntries: List<FoodEntry>,
    onCopy: (List<FoodEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden }
    )
    var sourceDate by remember(targetDate) { mutableStateOf(targetDate.minusDays(1)) }
    var showDatePicker by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val dateFmt = remember { monthDayFormatter() }
    val sourceEntries = remember(allEntries, sourceDate) {
        allEntries
            .filter { it.timestamp.atZone(zone).toLocalDate() == sourceDate }
            .sortedByDescending { it.timestamp }
    }
    val groups = remember(sourceEntries) {
        foodLogMealGroups(sourceEntries, FoodLogSortOrder.STANDARD)
    }
    val targetText = if (targetDate == LocalDate.now()) "today" else targetDate.format(dateFmt)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        SheetReviewToolbar(
            title = stringResource(R.string.home_menu_copy_from_day),
            primaryLabel = if (sourceEntries.isEmpty()) stringResource(R.string.action_done) else stringResource(R.string.copy_all),
            onCancel = onDismiss,
            onPrimary = { if (sourceEntries.isEmpty()) onDismiss() else onCopy(sourceEntries) }
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    SheetSectionHeader(stringResource(R.string.section_source))
                    SheetPillRow(onClick = { showDatePicker = true }) {
                        Text(stringResource(R.string.copy_from), fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text(
                            sourceDate.format(dateFmt),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Calorie
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Foods will be copied to $targetText. Original entries stay unchanged.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }

            if (sourceEntries.isEmpty()) {
                item {
                    SectionCardWrapper(isFirst = true, isLast = true) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.CalendarMonth,
                                contentDescription = null,
                                tint = AppColors.Calorie.copy(alpha = 0.45f),
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                stringResource(R.string.copy_no_foods_on_day),
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            } else {
                item {
                    FudGlassPrimaryButton(
                        text = pluralStringResource(R.plurals.copy_foods_to, sourceEntries.size, sourceEntries.size, targetText),
                        onClick = { onCopy(sourceEntries) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                    )
                }

                groups.forEach { group ->
                    item(key = "copy-header-${group.id}") {
                        MealSectionHeader(meal = group.meal)
                    }
                    item(key = "copy-meal-${group.id}") {
                        FudGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            cornerRadius = 18.dp,
                            padding = 0.dp
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onCopy(group.entries) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    stringResource(R.string.copy_meal_format, stringResource(group.meal.displayNameRes)),
                                    color = AppColors.Calorie,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    items(group.entries, key = { "copy-entry-${it.id}" }) { entry ->
                        val index = group.entries.indexOf(entry)
                        val isFirst = index == 0
                        val isLast = index == group.entries.lastIndex
                        val rowShape = sectionCardShape(isFirst, isLast)
                        SectionCardWrapper(isFirst = isFirst, isLast = isLast, transparent = true) {
                            Box(Modifier.clickable { onCopy(listOf(entry)) }) {
                                FoodRow(entry = entry, rowShape = rowShape)
                            }
                            if (index != group.entries.lastIndex) Divider()
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        var pickedDate by remember(sourceDate) { mutableStateOf(sourceDate) }
        FudGlassDialog(onDismissRequest = { showDatePicker = false }) {
            Text(stringResource(R.string.copy_from), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            DateWheelPicker(
                selected = pickedDate,
                onSelect = { pickedDate = it },
                minYear = LocalDate.now().year - 10,
                maxYear = LocalDate.now().year,
                modifier = Modifier.fillMaxWidth()
            )
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_done),
                onPrimary = {
                    sourceDate = pickedDate
                    showDatePicker = false
                },
                dismissText = stringResource(R.string.action_cancel),
                onDismiss = { showDatePicker = false }
            )
        }
    }
}

// ── Dialogs (unchanged styling polish) ──────────────────────────────

@Composable
internal fun AnalyzingOverlay(
    imageBytes: ByteArray? = null,
    progress: AnalysisProgressState? = null,
    onCancel: (() -> Unit)? = null
) {
    // Match iOS: an opaque analysis surface with progress, a fact, and Cancel.
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, imageBytes) {
        value = withContext(Dispatchers.IO) {
            // Skip overlay decode for huge cold-start imports so analysis isn't fighting the UI
            // for memory/CPU on the first scan after open.
            imageBytes?.takeIf { it.size <= 3_000_000 }?.let { FoodImageDecoder.decode(it, 720) }
        }
    }
    val context = LocalContext.current
    // Read the system animation setting once per overlay instead of on every tick.
    val animationsEnabled = remember(context) { systemAnimationsEnabled(context) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // The overlay is a modal surface: a tap on an invisible part must not reach
            // the "+" button behind it and start a second analysis.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
    ) {
        val previewSize = minOf(200.dp, maxHeight * 0.27f, (maxWidth - 48.dp).coerceAtLeast(0.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            // Keep the content centred while it fits and Cancel reachable by
            // scrolling when a photo or large text needs more space.
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            bitmap?.let { bmp ->
                androidx.compose.foundation.Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .size(previewSize)
                        .clip(RoundedCornerShape(16.dp))
                )
            } ?: run {
                Icon(
                    Icons.Filled.ImageSearch,
                    contentDescription = null,
                    tint = AppColors.Calorie,
                    modifier = Modifier.size(52.dp)
                )
            }
            // A static icon replaces the spinner when the system turned animations off.
            AnalysisProgressIndicator(animate = animationsEnabled)
            // The stage line replaces the old static copy: it names what is happening
            // now (preparing, waiting for the provider, reading the response, checking
            // the data, or retrying with the backup model) and adds the elapsed time.
            if (progress != null) {
                AnalysisProgressView(progress)
            } else {
                // iOS uses two different copies depending on the input mode — photo flows
                // say "Analyzing your food..." while text/voice flows say
                // "Looking up nutrition..." (see ContentView.swift cases .analyzing /
                // .analyzingText). pendingImageBytes is the discriminator.
                Text(
                    if (imageBytes != null) stringResource(R.string.home_analyzing_food) else stringResource(R.string.home_looking_up_nutrition),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            WaitingFactCard()
            // A slow or stalled provider used to leave this screen up with no way out (#357).
            onCancel?.let { cancel ->
                TextButton(onClick = cancel) {
                    Text(
                        stringResource(R.string.action_cancel),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraPairTransitionOverlay() {
    var entered by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "cameraPairTransitionScale"
    )

    LaunchedEffect(Unit) {
        entered = true
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
    ) {
        FudGlassSurface(
            modifier = Modifier
                .width(250.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            cornerRadius = 28.dp,
            padding = 22.dp,
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(AppColors.CalorieGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.AddAPhoto,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    stringResource(R.string.home_first_photo_saved),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    stringResource(R.string.home_take_second_shot),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
            }
        }
    }
}

@Composable
private fun AnalysisResultDialog(
    analysis: com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    FudGlassDialog(onDismissRequest = onDismiss) {
        Text("${analysis.emoji ?: "🍽"}  ${analysis.name}", fontSize = 21.sp, fontWeight = FontWeight.Bold)
        FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, padding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    energyText(analysis.calories),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.Calorie
                )
                Text(stringResource(R.string.macro_protein_format, gramsText(analysis.protein)))
                Text(stringResource(R.string.macro_carbs_format, gramsText(analysis.carbs)))
                Text(stringResource(R.string.macro_fat_format, gramsText(analysis.fat)))
                if (analysis.fiber != null || analysis.sugar != null || analysis.sodium != null) {
                    Spacer(Modifier.height(2.dp))
                    analysis.fiber?.let { Text(stringResource(R.string.nutrient_fiber_format, it.toString()), fontSize = 12.sp) }
                    analysis.sugar?.let { Text(stringResource(R.string.nutrient_sugar_format, it.toString()), fontSize = 12.sp) }
                    analysis.saturatedFat?.let { Text(stringResource(R.string.nutrient_sat_fat_format, it.toString()), fontSize = 12.sp) }
                    analysis.sodium?.let { Text(stringResource(R.string.nutrient_sodium_format, it.toString()), fontSize = 12.sp) }
                    analysis.potassium?.let { Text(stringResource(R.string.nutrient_potassium_format, it.toString()), fontSize = 12.sp) }
                    analysis.cholesterol?.let { Text(stringResource(R.string.nutrient_cholesterol_format, it.toString()), fontSize = 12.sp) }
                }
                Text(
                    stringResource(R.string.home_serving_format, analysis.servingSizeGrams.toInt()),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_save),
            onPrimary = onSave,
            dismissText = stringResource(R.string.action_discard),
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun TextInputDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit, examples: List<String>? = null, initialText: String = "", onEdit: (String) -> Unit = {}) {
    // Keep the input composable stable so rotating placeholder examples do not drop IME focus.
    val placeholders = examples?.takeIf { it.isNotEmpty() } ?: listOf(
        stringResource(R.string.text_input_placeholder_1),
        stringResource(R.string.text_input_placeholder_2),
        stringResource(R.string.text_input_placeholder_3),
        stringResource(R.string.text_input_placeholder_4)
    )
    var input by rememberSaveable { mutableStateOf(initialText) }
    var placeholderIdx by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(2000)
            if (input.isEmpty()) placeholderIdx = (placeholderIdx + 1) % placeholders.size
        }
    }
    FudGlassDialog(onDismissRequest = onDismiss) {
        FudGlassTextField(
            value = input,
            onValueChange = { input = it; onEdit(it) },
            placeholder = placeholders[placeholderIdx],
            singleLine = false,
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("food.description")
        )
        FudGlassPrimaryButton(
            text = stringResource(R.string.action_analyze),
            onClick = { if (input.isNotBlank()) onSubmit(input.trim()) },
            enabled = input.isNotBlank()
        )
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun ManualEntryDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, calories: Int, protein: Double, carbs: Double, fat: Double, fiber: Double?, mealType: MealType) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var calories by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var fiber by rememberSaveable { mutableStateOf("") }
    var mealType by rememberSaveable { mutableStateOf(MealType.currentMeal) }
    var mealMenuExpanded by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    val submissionGate = remember { FoodSubmissionGate() }
    // Calories are typed in the energy unit in use and stored as kcal.
    val energyUnit = LocalEnergyUnit.current

    val canSave = name.isNotBlank() && calories.toIntOrNull() != null && !isSubmitting

    FudGlassDialog(onDismissRequest = onDismiss) {
                Text(stringResource(R.string.manual_title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

                FudGlassTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = stringResource(R.string.manual_name_placeholder),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual.name")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(stringResource(if (energyUnit == EnergyUnit.KJ) R.string.home_kilojoules else R.string.manual_calories), calories, { calories = it.filter(Char::isDigit) }, Modifier.weight(1f).testTag("manual.calories"))
                    NumberField(stringResource(R.string.manual_protein), protein, { protein = filterDecimalInput(it) }, Modifier.weight(1f), decimal = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(stringResource(R.string.manual_carbs), carbs, { carbs = filterDecimalInput(it) }, Modifier.weight(1f), decimal = true)
                    NumberField(stringResource(R.string.manual_fat), fat, { fat = filterDecimalInput(it) }, Modifier.weight(1f), decimal = true)
                }
                NumberField(
                    "${stringResource(R.string.sheet_micro_fiber)} (${stringResource(R.string.unit_g)})",
                    fiber,
                    { fiber = filterDecimalInput(it) },
                    Modifier.fillMaxWidth(),
                    decimal = true
                )

                // Meal Type — DropdownMenu styled to match the FoodResultSheet /
                // EditFoodEntrySheet meal pickers (icon + label, pink, anchored
                // to the right cluster).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .clickable { mealMenuExpanded = true }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.sheet_meal_type), fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                sheetMealIcon(mealType),
                                contentDescription = null,
                                tint = AppColors.Calorie,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(mealType.displayNameRes),
                                fontSize = 16.sp,
                                color = AppColors.Calorie,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        SheetGlassDropdownMenu(
                            expanded = mealMenuExpanded,
                            onDismissRequest = { mealMenuExpanded = false },
                            menuWidth = 184.dp
                        ) {
                            for (m in MealType.values()) {
                                SheetGlassDropdownMenuItem(
                                    label = stringResource(m.displayNameRes),
                                    leadingIcon = sheetMealIcon(m),
                                    selected = m == mealType,
                                    onClick = {
                                        mealType = m
                                        mealMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                FudGlassPrimaryButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        if (!submissionGate.tryBegin()) return@FudGlassPrimaryButton
                        isSubmitting = true
                        onSave(
                            name.trim(),
                            energyUnit.parseToKcal(calories) ?: 0,
                            ServingUnitOption.parseQuantity(protein) ?: 0.0,
                            ServingUnitOption.parseQuantity(carbs) ?: 0.0,
                            ServingUnitOption.parseQuantity(fat) ?: 0.0,
                            parseOptionalManualNutritionValue(fiber),
                            mealType
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth().testTag("manual.save")
                )
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                }
    }
}

@Composable
private fun NumberField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, decimal: Boolean = false) {
    FudGlassTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = label,
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = if (decimal) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Number
        ),
        modifier = modifier
    )
}

private fun filterDecimalInput(value: String): String =
    value.filter { it.isDigit() || it == '.' || it == ',' }

internal fun parseOptionalManualNutritionValue(value: String): Double? =
    ServingUnitOption.parseQuantity(value)?.takeIf { it >= 0 }

/** A nutrient (or water) as the Home bars show it. */
private data class HomeNutrientBar(val label: String, val current: Double, val goal: Double, val unit: String)
