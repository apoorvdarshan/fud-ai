//
//  calorietrackerApp.swift
//  calorietracker
//
//  Created by Apoorv Darshan on 05/02/26.
//

import SwiftUI
import AVKit
import Combine
import HealthKit
import WidgetKit
import RevenueCat

@main
struct calorietrackerApp: App {
    // Keep this before every store/AppStorage initializer so reset launches do
    // not retain values loaded from the previous UI test's defaults.
    private let simulatorTestPreparation: Void = SimulatorTestEnvironment.prepare()
    @AppStorage(DiaryDay.startKey) private var dayStartMinutes = 0
    @State private var announcedDayStart: Int?
    @State private var showMascotCafe = PostUpdatePrompts.shouldInviteToMascotCafe(
        onboarded: UserDefaults.standard.bool(forKey: "hasCompletedOnboarding"),
        seen: UserDefaults.standard.bool(forKey: PostUpdatePrompts.mascotCafeSeenKey)
    ) && !SimulatorTestEnvironment.isRunningTests
    @AppStorage(PostUpdatePrompts.outsideWorkoutsSeenKey) private var outsideWorkoutsSeen = false
    @State private var showOutsideWorkoutsIntro = false
    @AppStorage(PostUpdatePrompts.homeDeficitSeenKey) private var homeDeficitSeen = false
    @State private var showHomeDeficitIntro = false
    @AppStorage(PostUpdatePrompts.workoutCaloriesSeenKey) private var workoutCaloriesSeen = false
    @State private var showWorkoutCaloriesIntro = false
    @AppStorage(PostUpdatePrompts.shortcutIntroStepKey) private var shortcutIntroStep = 0
    @State private var showShortcutIntro = false
    @State private var shortcutLaunchHasPriority = false
    @AppStorage(PostUpdatePrompts.bluetoothScaleIntroSeenKey) private var bluetoothScaleIntroSeen = false
    @State private var showBluetoothScaleIntro = false
    @AppStorage(PostUpdatePrompts.plusIntroSeenKey) private var plusIntroSeen = false
    @State private var showPlusIntro = false
    @State private var plusIntroAccess: WhatsNewAccess?
    @State private var plusIntroPage = 0
    @AppStorage(WeightStudyStore.introSeenKey) private var weightStudyIntroSeen = false
    @State private var showWeightStudyIntro = false
    @AppStorage(PostUpdatePrompts.renewalOfferShownForKey) private var renewalOfferShownFor = 0.0
    @State private var showYearlyOffer = false
    @State private var showYearlyPlans = false
    @State private var wrappedPresenter = WrappedPresenter.shared
    /// Set when the launch showing waited for the Mascot invite or the voice assistant.
    @State private var wrappedWaitsForAssistant = false
    private var wrappedPresentation: WrappedPresentation? {
        get { wrappedPresenter.presentation }
        nonmutating set { wrappedPresenter.presentation = newValue }
    }
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var foodStore: FoodStore
    @State private var repeatingFoodStore = RepeatingFoodStore()
    @State private var weightStore = WeightStore()
    @State private var bodyFatStore = BodyFatStore()
    @State private var bodyMeasurementStore = BodyMeasurementStore()
    @State private var notificationManager = NotificationManager()
    @State private var healthKitManager: HealthKitManager
    @State private var profileStore = ProfileStore()
    @State private var chatStore = ChatStore()
    @State private var waterStore: WaterStore
    @State private var waterHealthSync: WaterHealthSync
    @State private var waterHealthImport: WaterHealthImport
    @State private var foodHealthSync: FoodHealthSync
    @State private var fastingStore = FastingStore()
    @State private var strengthWorkoutStore = StrengthWorkoutStore()
    @State private var importedHealthWorkoutStore: ImportedHealthWorkoutStore
    @State private var corosConnection: COROSConnection
    @State private var weeklyChallengeStore = WeeklyChallengeStore.app()
    @State private var cloudBackupService = CloudBackupService()
    @State private var bluetoothScaleManager = BluetoothScaleManager()
    @AppStorage("hasCompletedOnboarding") private var hasCompletedOnboarding = false
    @AppStorage("appearanceMode") private var appearanceMode = "system"
    @AppStorage("notificationsEnabled") private var notificationsEnabled = false
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(NutrientColors.storageKey) private var nutrientColorsRaw = ""
    @Environment(\.scenePhase) private var scenePhase
    @State private var isAutoRefreshingAdaptiveGoals = false

    private var colorScheme: ColorScheme? {
        switch appearanceMode {
        case "light": return .light
        case "dark", "darkGray": return .dark
        default: return nil
        }
    }

    init() {
        let healthKitManager = HealthKitManager()
        let foodStore = FoodStore()
        let waterStore = WaterStore()
        _healthKitManager = State(initialValue: healthKitManager)
        _foodStore = State(initialValue: foodStore)
        // Both live as long as the app.
        let automaticFoodEmoji = AutomaticFoodEmoji(store: foodStore)
        foodStore.onFoodLogged = { entry in automaticFoodEmoji.entryLogged(entry) }
        _waterStore = State(initialValue: waterStore)
        let importedHealthWorkoutStore = ImportedHealthWorkoutStore()
        _importedHealthWorkoutStore = State(initialValue: importedHealthWorkoutStore)
        _corosConnection = State(initialValue: COROSConnection(store: importedHealthWorkoutStore))
        let waterHealthSync = WaterHealthSync(writer: healthKitManager, entries: { waterStore.entries })
        _waterHealthSync = State(initialValue: waterHealthSync)
        _waterHealthImport = State(initialValue: WaterHealthImport(reader: healthKitManager, store: waterStore))
        _foodHealthSync = State(initialValue: FoodHealthSync(store: foodStore, writer: healthKitManager))
        // The diary shortcuts log into these stores, or bring them up to date at once, so the
        // screens never hold an older copy.
        DiaryShortcutService.attach(waterStore: waterStore, waterHealthSync: waterHealthSync, foodStore: foodStore)
        // Tip-jar IAPs are tracked through RevenueCat (public SDK key, safe to ship).
        if !SimulatorTestEnvironment.isRunningTests {
            Purchases.logLevel = .warn
            Purchases.configure(withAPIKey: "appl_kOERxwXPyEUPZVCKhuuuNnUuGUZ")
            Task { @MainActor in RevenueCatManager.shared.configure() }
        }
        // Derive the split height/weight unit prefs from the legacy useMetric flag
        // before any view reads them.
        UnitPreferenceMigration.runIfNeeded()
        WeightStudy.startMarkingSources()
        AIProviderSettings.migrateLegacyGeminiModelsIfNeeded()
        SpeechSettings.migrateMatchingPrimaryProviderIfNeeded()
        AIProviderSettings.migrateFallbackBaseURLsIfNeeded()
        AIProviderSettings.moveBackupsToListsIfNeeded()
        VoiceAssistantSettings().removeRetiredOfflineVoicePreferences()
        Task.detached(priority: .utility) { RetiredOfflineVoiceFiles.cleanUp() }
        if CommandLine.arguments.contains("--reset-onboarding") {
            UserDefaults.standard.removeObject(forKey: "hasCompletedOnboarding")
            UserDefaults.standard.removeObject(forKey: "userProfile")
        }
        ExerciseCatalogWarmup.startIfNeeded()
    }

    /// At most one introduction per launch: Wrapped 2026 in its season, then the offer for
    /// people who work out elsewhere, then how workout calories count, then the Home shortcuts
    /// one until it is done, then the Bluetooth scale one. None while the voice assistant has
    /// the screen.
    private func presentUpdateIntroIfNeeded() {
        if openWrappedFromNotificationIfRequested() { return }
        let blocker = WrappedLaunchRules.blocker(
            runningTests: SimulatorTestEnvironment.isRunningTests,
            onboarded: hasCompletedOnboarding,
            shortcutHasPriority: shortcutLaunchHasPriority,
            mascotIntroShowing: showMascotCafe,
            assistantShowing: VoiceAssistantController.shared.presentation != .hidden
        )
        // The Mascot invite re-runs this when it closes (task id); the assistant below.
        wrappedWaitsForAssistant = blocker == .voiceAssistant
        guard blocker == .none, wrappedPresentation == nil else { return }
        if let wrapped = automaticWrapped() {
            wrappedPresentation = wrapped
            return
        }
        // The workouts are read in full when StrengthWorkoutStore is created, like the diary.
        let outsideWorkouts = PostUpdatePrompts.outsideWorkoutsOffer(
            seen: outsideWorkoutsSeen,
            settingOn: profileStore.profile.trainsOutsideApp,
            workoutsReadable: !strengthWorkoutStore.isPersistenceBlocked,
            dayPlans: strengthWorkoutStore.dayPlans,
            sessions: strengthWorkoutStore.completedSessions
        )
        if outsideWorkouts == .markSeen { outsideWorkoutsSeen = true }
        // Stopped at the follow and tip page, and other popups asked both since: it is done.
        let shortcutStep = PostUpdatePrompts.settledShortcutStep(shortcutIntroStep, asked: PostUpdatePrompts.asked())
        if shortcutStep != shortcutIntroStep { shortcutIntroStep = shortcutStep }
        switch PostUpdatePrompts.nextIntro(
            outsideWorkouts: outsideWorkouts, homeDeficitSeen: homeDeficitSeen, workoutCaloriesSeen: workoutCaloriesSeen,
            shortcutIntroStep: shortcutStep, bluetoothScaleIntroSeen: bluetoothScaleIntroSeen
        ) {
        case .outsideWorkouts: showOutsideWorkoutsIntro = true
        case .homeDeficit: showHomeDeficitIntro = true
        case .workoutCalories: showWorkoutCaloriesIntro = true
        case .shortcuts: showShortcutIntro = true
        case .bluetoothScale: showBluetoothScaleIntro = true
        case .plus: Task { await presentPlusPromptsIfNeeded() }
        }
    }

    /// Wrapped opens by itself until Close is tapped on its last card. After that, a launch
    /// only brings back follow-up pop-ups a killed app left unfinished.
    private func automaticWrapped(now: Date = .now, calendar: Calendar = .current) -> WrappedPresentation? {
        // The diary is read in full when FoodStore is created (synchronously, before the
        // first frame), so this decides on every logged day, however long the history.
        let inSeason = WrappedSeason.isInSeason(now, calendar: calendar)
        let loggedDays = inSeason
            ? WrappedStats.loggedDays(foods: foodStore.loggedEntries.map(\.timestamp), now: now, calendar: calendar) : 0
        let completed = UserDefaults.standard.bool(forKey: WrappedSeason.completedKey)
        let hasPending = completed && !WrappedSeason.pendingFollowUps(
            done: WrappedSource.followUpsDone(),
            plansOffered: WrappedSeason.plansMayBeOffered(
                eligible: PostUpdatePrompts.isHostedUpsellEligible,
                hasEntitlement: RevenueCatManager.shared.hasHostedEntitlement,
                offeringsKnown: RevenueCatManager.shared.offerings != nil
            ),
            asked: PostUpdatePrompts.asked()
        ).isEmpty
        guard let mode = WrappedLaunchRules.automaticMode(
            inSeason: inSeason,
            eligible: WrappedSeason.isEligible(onboarded: hasCompletedOnboarding, loggedDays: loggedDays),
            hidden: WrappedSeason.isHidden,
            completed: completed,
            hasPendingFollowUps: hasPending
        ) else { return nil }
        return wrappedPresentation(mode: mode, now: now, calendar: calendar)
    }

    /// A tap on "Your 2026 Wrapped is ready" opens the full first showing, or the replay
    /// without pop-ups once Wrapped was completed.
    @discardableResult
    private func openWrappedFromNotificationIfRequested() -> Bool {
        guard WrappedNotification.openRequested,
              !SimulatorTestEnvironment.isRunningTests || WrappedNotification.isTestRequested,
              hasCompletedOnboarding, wrappedPresentation == nil else { return false }
        WrappedNotification.openRequested = false
        let mode: WrappedPresentation.Mode = UserDefaults.standard.bool(forKey: WrappedSeason.completedKey)
            ? .reopened : .automatic
        var presentation = wrappedPresentation(mode: mode)
        #if DEBUG && targetEnvironment(simulator)
        if presentation == nil, var demo = WrappedDemo.presentation() {
            demo.mode = mode
            presentation = demo
        }
        #endif
        guard let presentation else { return false }
        wrappedPresentation = presentation
        return true
    }

    /// Schedules, moves or cancels the "Wrapped is ready" notification; runs at launch and
    /// when the app goes to the background.
    private func refreshWrappedNotification() {
        #if DEBUG && targetEnvironment(simulator)
        if WrappedNotification.isTestRequested {
            Task { await WrappedNotification.fireTest() }
            return
        }
        #endif
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        let now = Date.now
        let loggedDays = WrappedStats.loggedDays(foods: foodStore.loggedEntries.map(\.timestamp), now: now, calendar: .current)
        let eligible = WrappedSeason.isEligible(onboarded: hasCompletedOnboarding, loggedDays: loggedDays)
        let completed = UserDefaults.standard.bool(forKey: WrappedSeason.completedKey)
        let hidden = WrappedSeason.isHidden
        Task { await WrappedNotification.refresh(eligible: eligible, completed: completed, hidden: hidden, now: now) }
    }

    private func wrappedPresentation(
        mode: WrappedPresentation.Mode, now: Date = .now, calendar: Calendar = .current
    ) -> WrappedPresentation? {
        let input = WrappedSource.input(
            foods: foodStore.loggedEntries,
            water: waterStore.entries,
            weights: weightStore.entries,
            strengthSessions: strengthWorkoutStore.completedSessions,
            importedWorkouts: importedHealthWorkoutStore.workouts,
            profile: UserProfile.load()
        )
        guard let report = WrappedStats.report(from: input, now: now, calendar: calendar) else { return nil }
        return WrappedPresentation(report: report, units: .current(), mode: mode)
    }

    /// The Plus introduction once, and after it the note about yearly for someone
    /// whose monthly plan is running out.
    private func presentPlusPromptsIfNeeded() async {
        if PostUpdatePrompts.shouldIntroducePlus(
            seen: plusIntroSeen, bluetoothScaleIntroSeen: bluetoothScaleIntroSeen, shortcutIntroStep: shortcutIntroStep
        ) {
            plusIntroAccess = await WhatsNewAccessCheck.current()
            guard !showOutsideWorkoutsIntro, !showHomeDeficitIntro, !showWorkoutCaloriesIntro, !showShortcutIntro,
                  !showBluetoothScaleIntro, !shortcutLaunchHasPriority else { return }
            switch WhatsNewPages.plusLaunch(access: plusIntroAccess, asked: PostUpdatePrompts.asked()) {
            case .show:
                plusIntroPage = 0
                showPlusIntro = true
                return
            case .later:
                return
            case .done:
                plusIntroSeen = true
            }
        }
        // One popup a launch: the weight study comes once the others are done.
        if WeightStudy.isShown, !weightStudyIntroSeen, WeightStudy.canTakePart(profileStore.profile),
           !WeightStudyStore.shared.isSharing {
            await WeightStudyStore.shared.refreshPeople()
            if WeightStudyStore.shared.isTakingPeople {
                if VoiceAssistantController.shared.presentation == .hidden, !shortcutLaunchHasPriority { showWeightStudyIntro = true }
                return
            }
        }
        guard await RevenueCatManager.shared.refreshCustomerInfo() else { return }
        let ending = RevenueCatManager.shared.endingMonthlyPlanExpiry
        if PostUpdatePrompts.shouldOfferYearly(endingExpiry: ending, shownFor: renewalOfferShownFor), let ending {
            renewalOfferShownFor = ending.timeIntervalSince1970
            showYearlyOffer = true
        }
    }

    private var mainContent: some View {
        ContentView()
            .environment(foodStore)
            .environment(weightStore)
            .environment(bodyFatStore)
            .environment(bodyMeasurementStore)
            .environment(notificationManager)
            .environment(healthKitManager)
            .environment(profileStore)
            .environment(chatStore)
            .environment(waterStore)
            .environment(waterHealthSync)
            .environment(waterHealthImport)
            .environment(fastingStore)
            .environment(strengthWorkoutStore)
            .environment(importedHealthWorkoutStore)
            .environment(corosConnection)
            .environment(weeklyChallengeStore)
            .environment(cloudBackupService)
            .environment(bluetoothScaleManager)
            .environment(repeatingFoodStore)
    }

    var body: some Scene {
        WindowGroup {
            Group {
                if hasCompletedOnboarding {
                    if #available(iOS 27.1, *), UIDevice.current.userInterfaceIdiom == .phone {
                        let navigation = VoiceAssistantNavigator.shared
                        let settingsRoot = navigation.currentScreen == .settings && navigation.settingsSection == nil
                        HorizontalTabHost(content: mainContent)
                            // The host fills the screen and hands the safe area on to the tabs. Stopping at the
                            // status bar left a white strip behind it.
                            // Search hides the tabs. Let its native list handle the keyboard once,
                            // without also shrinking the host mid-transition. Other screens lift the tabs.
                            .ignoresSafeArea(settingsRoot ? .all : .container)
                    } else {
                        mainContent
                    }
                } else {
                    OnboardingView(hasCompletedOnboarding: $hasCompletedOnboarding)
                        .environment(notificationManager)
                        .environment(foodStore)
                        .environment(weightStore)
                        .environment(bodyFatStore)
                        .environment(bodyMeasurementStore)
                        .environment(healthKitManager)
                        .environment(profileStore)
                        .environment(chatStore)
                        .environment(waterStore)
                        .environment(fastingStore)
                        // The welcome-back screen restores iCloud backups and
                        // imports workout calories from Apple Health.
                        .environment(strengthWorkoutStore)
                        .environment(cloudBackupService)
                }
            }
            .sheet(isPresented: $showMascotCafe, onDismiss: {
                UserDefaults.standard.set(true, forKey: PostUpdatePrompts.mascotCafeSeenKey)
            }) {
                MascotCafeInvite(onWatched: {
                    UserDefaults.standard.set(true, forKey: PostUpdatePrompts.mascotCafeSeenKey)
                }, finish: { showMascotCafe = false })
            }
            .task(id: showMascotCafe) {
                // Let cold-launch URLs and pending widget actions reach Home first.
                do { try await Task.sleep(for: .seconds(1)) } catch { return }
                presentUpdateIntroIfNeeded()
            }
            .onReceive(NotificationCenter.default.publisher(for: .deferShortcutIntro)) { _ in
                shortcutLaunchHasPriority = true
                showOutsideWorkoutsIntro = false
                showHomeDeficitIntro = false
                showWorkoutCaloriesIntro = false
                showShortcutIntro = false
                showBluetoothScaleIntro = false
                showPlusIntro = false
                showWeightStudyIntro = false
                if WrappedLaunchRules.yieldsToShortcut(onScreen: wrappedPresenter.isOnScreen) {
                    wrappedPresentation = nil
                }
            }
            .onChange(of: VoiceAssistantController.shared.presentation) { _, presentation in
                guard presentation == .hidden, wrappedWaitsForAssistant else { return }
                wrappedWaitsForAssistant = false
                presentUpdateIntroIfNeeded()
            }
            .onReceive(NotificationCenter.default.publisher(for: .openWrappedFromNotification)) { _ in
                openWrappedFromNotificationIfRequested()
            }
            .fullScreenCover(item: $wrappedPresenter.presentation, onDismiss: {
                wrappedPresenter.isOnScreen = false
            }) { presentation in
                WrappedFlowView(presentation: presentation) {
                    wrappedPresenter.finish()
                }
            }
            #if DEBUG && targetEnvironment(simulator)
            .task {
                guard WrappedDemo.isRequested else { return }
                do { try await Task.sleep(for: .seconds(1.5)) } catch { return }
                wrappedPresentation = WrappedDemo.presentation()
                if let presentation = wrappedPresentation { WrappedDemo.exportAllIfRequested(presentation) }
            }
            #endif
            .sheet(isPresented: $showOutsideWorkoutsIntro) {
                OutsideWorkoutsIntro {
                    profileStore.setTrainsOutsideApp(true)
                    outsideWorkoutsSeen = true
                    showOutsideWorkoutsIntro = false
                } notNow: {
                    outsideWorkoutsSeen = true
                    showOutsideWorkoutsIntro = false
                }
            }
            .sheet(isPresented: $showHomeDeficitIntro) {
                HomeDeficitSheet(showsSettingsHint: true) {
                    homeDeficitSeen = true
                    showHomeDeficitIntro = false
                }
                // Only its own button counts as having seen it.
                .interactiveDismissDisabled()
            }
            .sheet(isPresented: $showWorkoutCaloriesIntro) {
                WorkoutCaloriesIntro {
                    workoutCaloriesSeen = true
                    showWorkoutCaloriesIntro = false
                }
                // Only its own buttons count as having seen it.
                .interactiveDismissDisabled()
            }
            .sheet(isPresented: $showShortcutIntro) {
                ShortcutUpdateIntro(step: $shortcutIntroStep) {
                    shortcutIntroStep = 2
                    showShortcutIntro = false
                }
            }
            .sheet(isPresented: $showBluetoothScaleIntro) {
                BluetoothScaleIntro {
                    bluetoothScaleIntroSeen = true
                    showBluetoothScaleIntro = false
                }
                // This sheet hangs off the window, outside the main content's environment.
                .environment(bluetoothScaleManager)
            }
            .sheet(isPresented: $showWeightStudyIntro) {
                WeightStudyInvite(profile: profileStore.profile) {
                    weightStudyIntroSeen = true
                    showWeightStudyIntro = false
                }
            }
            .sheet(isPresented: $showPlusIntro) {
                WhatsNewSheet(
                    access: plusIntroAccess,
                    selection: $plusIntroPage,
                    onClose: {
                        plusIntroSeen = true
                        showPlusIntro = false
                    },
                    onAddKey: {},
                    edition: .plus,
                    onTryFree: {
                        // Their own key stays saved; this only says who runs the AI.
                        AIModeSettings.mode = .hosted
                        plusIntroSeen = true
                        showPlusIntro = false
                    }
                )
            }
            .alert("Your Plus plan is ending", isPresented: $showYearlyOffer) {
                Button("See Yearly") { showYearlyPlans = true }
                Button("Not now", role: .cancel) {}
            } message: {
                Text("Renewal is off for your monthly plan. Yearly costs less per month if you want to keep Plus.")
            }
            .sheet(isPresented: $showYearlyPlans) {
                HostedPaywallView()
            }
            .tint(AppColors.calorie)
            .background(WindowTint(color: AppThemeColor.color(for: appThemeColorRaw).color))
            .preferredColorScheme(colorScheme)
            .onChange(of: appearanceMode, initial: true) { _, mode in
                AppAppearancePalette.shared.usesGray = mode == "darkGray"
            }
            .onAppear {
                guard !SimulatorTestEnvironment.isRunningTests else { return }
                AppThemeColor.applyAppIconIfNeeded(for: AppThemeColor.color(for: appThemeColorRaw))
            }
            .onChange(of: appThemeColorRaw) { _, newValue in
                guard !SimulatorTestEnvironment.isRunningTests else { return }
                AppThemeColor.applyAppIconIfNeeded(for: AppThemeColor.color(for: newValue))
            }
            .onOpenURL { open($0) }
            .onReceive(NotificationCenter.default.publisher(for: .userProfileDidChange)) { _ in
                refreshWidgetSnapshot()
            }
            .onReceive(NotificationCenter.default.publisher(for: .cloudBackupDidRestore)) { _ in
                // A restore can change the voice mascot while the app stays in front.
                VoiceMascotControl.sync()
                foodStore.reloadFromDefaults()
                repeatingFoodStore.reloadFromDefaults()
                weightStore.reloadFromDefaults()
                bodyFatStore.reloadFromDefaults()
                bodyMeasurementStore.reloadFromDefaults()
                waterStore.reloadFromDefaults()
                waterHealthImport.startOver()
                Task { [waterHealthImport] in await waterHealthImport.sync() }
                fastingStore.reloadFromDefaults()
                chatStore.reloadFromDefaults()
                strengthWorkoutStore.reloadFromDefaults()
                importedHealthWorkoutStore.reloadFromDefaults()
                profileStore.reloadFromDisk()
                // The Bluetooth scale switch travels with a backup.
                bluetoothScaleManager.reloadFromDefaults()
                refreshWidgetSnapshot()
            }
            .onReceive(
                NotificationCenter.default.publisher(for: .NSCalendarDayChanged)
                    .merge(with: NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification))
                    .merge(with: NotificationCenter.default.publisher(for: .diaryDayChanged))
                    .receive(on: DispatchQueue.main)
            ) { notification in
                // Midnight, the time the diary's day starts, or a new time zone, with the app open:
                // today's planned food counts now.
                foodStore.refreshDay()
                // The widgets and the Watch turn to the new day by themselves, with the start time in the snapshot.
                if notification.name == .diaryDayChanged {
                    refreshWidgetSnapshot()
                    rescheduleDiaryReminders()
                }
                guard hasCompletedOnboarding, !SimulatorTestEnvironment.isRunningTests else { return }
                Task { [foodHealthSync] in await foodHealthSync.writeDueFood() }
            }
            .task(id: dayStartMinutes) { await announceDiaryDays() }
            .task {
                guard !SimulatorTestEnvironment.isRunningTests else { return }
                await cloudBackupService.runSmokeTestIfRequested()
                await weeklyChallengeStore.retryPendingDeletionIfNeeded()
            }
        }
        .onChange(of: scenePhase, initial: true) { previousPhase, phase in
            VoiceAssistantWindowManager.shared.setSceneActive(phase == .active)
            ChatGPTLink.shared.setOnScreen(phase != .background)
            // The Talk to Fud AI control shows the picked mascot. Copy it on every
            // activation too, so a restored backup or an update reaches the control.
            if phase == .active { VoiceMascotControl.sync() }
            // Food planned for today counts from here on, whatever day the app was left on.
            if phase == .active { foodStore.refreshDay() }
            if phase == .active { Task.detached(priority: .utility) { await AIModelListUpdate.checkIfDue() } }
            if phase == .active, hasCompletedOnboarding, !SimulatorTestEnvironment.isRunningTests { corosConnection.syncIfDue() }
            // Run for the phase the app starts in too, so a launch that is already in
            // front is listening without waiting for the next change of phase.
            listenToScale(inFront: phase != .background, onboarded: hasCompletedOnboarding)
            if previousPhase == phase || phase == .background { refreshWrappedNotification() }
            if phase != .inactive { syncWeeklyChallenge() }
            // Only the initial callback has matching phases. Later activations run below.
            if previousPhase == phase, phase == .active {
                if hasCompletedOnboarding {
                    // As on every later activation: Apple Health first, so the foods the
                    // catch-up below adds reach it.
                    wireUpHealthKit()
                    wireUpFoodStoreCallback()
                    absorbPendingWidgetWater()
                    // Foods that repeat (#805) are added while the app is in front.
                    repeatingFoodStore.logDueFoods(into: foodStore)
                }
                refreshWidgetSnapshot()
            }
        }
        .onChange(of: nutrientColorsRaw) { _, raw in
            NutrientPalette.shared.colors = NutrientColors(storageValue: raw)
            refreshWidgetSnapshot()
        }
        .onChange(of: scenePhase) { _, newPhase in
            if newPhase == .background && !SimulatorTestEnvironment.isRunningTests {
                Task { await cloudBackupService.autoBackupIfNeeded() }
            }
            if newPhase == .active {
                if !SimulatorTestEnvironment.isRunningTests {
                    Task {
                        await notificationManager.refreshAuthorizationStatus()
                    }
                    if notificationsEnabled {
                        notificationManager.rescheduleRepeatingReminders()
                        rescheduleDiaryReminders()
                    }
                }
                if hasCompletedOnboarding {
                    wireUpHealthKit()
                    // Re-wire on every scene-active so the widget refresh callback
                    // is connected for users who completed onboarding before this
                    // hook existed (the .onChange(hasCompletedOnboarding) branch
                    // only fires on the false→true transition, never on cold launch).
                    wireUpFoodStoreCallback()
                    absorbPendingWidgetWater()
                    // After the callbacks above, so these entries reach Health and widgets.
                    repeatingFoodStore.logDueFoods(into: foodStore)
                    refreshAdaptiveGoalsIfNeeded()
                }
                // Refresh on scene-active so widgets roll over at midnight even
                // without an explicit food change.
                refreshWidgetSnapshot()
            }
        }
        .onChange(of: hasCompletedOnboarding) { _, completed in
            // Onboarding ends (and Delete All Data begins it again) with the app already
            // in front, so the scene-phase hook above would not hear about it.
            listenToScale(inFront: scenePhase != .background, onboarded: completed)
            if completed {
                // A welcome-back iCloud restore finished onboarding: its settings,
                // goal cadence and history came from the backup, so none of the
                // new-install defaults or seeding below apply.
                let restoredFromBackup = ReturningUser.onboardingCompletedByRestore
                ReturningUser.onboardingCompletedByRestore = false
                if !restoredFromBackup {
                    // New installs start with Energy Burn on, and Adaptive Goals on —
                    // UNLESS the user hand-tuned their plan during onboarding, since
                    // adaptive's first weekly run would overwrite those numbers.
                    // Existing users are untouched — these keys are only written here
                    // and by the Settings toggles. Onboarding just calculated goals, so
                    // mark the weekly adaptive check as done; the first run lands next week.
                    UserDefaults.standard.set(
                        !UserDefaults.standard.bool(forKey: "onboardingPlanEdited"),
                        forKey: AdaptiveGoalSettings.enabledKey
                    )
                    UserDefaults.standard.set(true, forKey: EnergyBurnSettings.enabledKey)
                    AdaptiveGoalSettings.markCheckedToday()
                }
                wireUpFoodStoreCallback()
                wireUpHealthKit()
                // Seed the user's first WeightEntry from their onboarding-entered profile
                // weight. Used to be seeded in WeightStore.init with .default fallback,
                // which produced a 70 kg phantom entry for every fresh user.
                if !restoredFromBackup, let profile = UserProfile.load() {
                    weightStore.seedInitialWeightFromProfileIfEmpty(profile.weightKg)
                    // Same idea for body fat — only when the user actually
                    // entered a value during the onboarding body-fat step.
                    // Skipped when bodyFatPercentage is nil (the "No" branch).
                    if let bf = profile.bodyFatPercentage {
                        bodyFatStore.seedInitialBodyFatFromProfileIfEmpty(bf)
                    }
                }
                refreshWidgetSnapshot()
            }
        }
    }

    /// The scale is only listened to while the app is in front and set up.
    /// "Inactive" still counts as in front: the Bluetooth permission prompt puts
    /// the app there in the middle of a search.
    private func listenToScale(inFront: Bool, onboarded: Bool) {
        if onboarded {
            bluetoothScaleManager.attach(weightStore: weightStore, bodyFatStore: bodyFatStore)
        }
        bluetoothScaleManager.setSceneActive(inFront && onboarded)
    }

    /// Sends a joined person's points when the app comes to the front or leaves it, so their place in
    /// the Weekly Challenge is right without opening its page.
    private func syncWeeklyChallenge() {
        guard hasCompletedOnboarding, !SimulatorTestEnvironment.isRunningTests, weeklyChallengeStore.isJoined else { return }
        var background = UIBackgroundTaskIdentifier.invalid
        let sync = Task {
            let diary = WeeklyChallengeDiary(
                food: foodStore, water: waterStore, workouts: strengthWorkoutStore,
                healthWorkouts: importedHealthWorkoutStore,
                countsHealthWorkouts: weeklyChallengeStore.countsHealthWorkouts,
                goals: WeeklyChallengeGoals(profile: profileStore.profile), now: .now
            )
            await weeklyChallengeStore.syncQuietly(thisWeek: diary.thisWeek.score, lastWeek: diary.lastWeek.score)
            UIApplication.shared.endBackgroundTask(background)
        }
        // A few seconds to finish after the app leaves the screen.
        background = UIApplication.shared.beginBackgroundTask(withName: "Weekly Challenge") {
            sync.cancel()
            UIApplication.shared.endBackgroundTask(background)
        }
    }

    private func wireUpHealthKit() {
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        // Before anything is copied: food planned earlier is written on its own below.
        foodHealthSync.diaryChanged()
        guard UserDefaults.standard.bool(forKey: "healthKitEnabled") else {
            // With Health off, planned food whose day has come is not written, now or later.
            Task { [foodHealthSync] in await foodHealthSync.writeDueFood() }
            return
        }

        // Re-request authorization if new HealthKit types were added since last auth.
        // Backfill is idempotent (per-entry HealthKit existence check), so it's safe to call
        // in both branches without duplicating already-synced history.
        if healthKitManager.needsReauthorization {
            Task { [healthKitManager, foodStore, foodHealthSync] in
                _ = await healthKitManager.requestAuthorization()
                healthKitManager.backfillNutritionIfNeeded(
                    entries: foodHealthSync.entriesToCopy,
                    currentEntryIDs: { Set(foodStore.loggedEntries.map(\.id)) }
                )
                runBodyMeasurementBackfills()
                await foodHealthSync.writeDueFood()
            }
        } else {
            healthKitManager.backfillNutritionIfNeeded(
                entries: foodHealthSync.entriesToCopy,
                currentEntryIDs: { Set(foodStore.loggedEntries.map(\.id)) }
            )
            runBodyMeasurementBackfills()
            // Food planned for a day that has come (#840).
            Task { [foodHealthSync] in await foodHealthSync.writeDueFood() }
        }

        // Water logs a failed or interrupted write left queued.
        Task { [waterHealthSync] in await waterHealthSync.drain() }
        // Water from other apps, now and while the app is open.
        healthKitManager.onWaterChanged = { [waterHealthImport] in
            Task { await waterHealthImport.sync() }
        }
        Task { [waterHealthImport] in await waterHealthImport.sync() }
        // The same for food a shortcut edited or deleted.
        Task { [foodStore] in await DiaryShortcutService.retryPendingFoodHealth(in: foodStore) }

        healthKitManager.onImportedWorkoutsChanged = { [healthKitManager, importedHealthWorkoutStore] in
            healthKitManager.synchronizeImportedWorkoutsWithHealthKit { workouts, queryStart in
                importedHealthWorkoutStore.synchronize(with: workouts, queryStart: queryStart)
            }
        }

        healthKitManager.onBodyMeasurementsChanged = { [weightStore, bodyFatStore, healthKitManager] weightKg, weightDate, weightFudaiID, heightCm, bodyFat, bodyFatDate, bodyFatFudaiID, dob, sex in
            // The latest-sample read below misses older readings added to Health
            // later (backdated entries, late scale syncs); pick those up too.
            healthKitManager.importWeightChangesFromHealthKit { samples, mode in
                weightStore.importHealthSamples(samples, for: mode)
            }
            guard var profile = UserProfile.load() else { return }
            var changed = false

            if let kg = weightKg, let date = weightDate {
                // If the HK sample was written by our app (has fudai_weight_id), never re-add
                // from the observer: either the entry still exists in the store (duplicate) or the
                // user just deleted it and the HK delete hasn't propagated yet (would resurrect it).
                // External HK samples (Apple Watch, scale, Health app) have no fudai_weight_id;
                // those we dedup by same-day + same-value. A reading the user deleted in Fud AI
                // stays in Health when another source wrote it, so it must not come back either.
                let deletedInApp = weightStore.isDeletedHealthSample(
                    WeightHealthSample(weightKg: kg, date: date, fudaiID: weightFudaiID)
                )
                // A weigh-in Fud AI read from the Bluetooth scale itself, mirrored into
                // Health by the scale's own app with its own rounding: the same weigh-in.
                let scaleEcho = weightFudaiID == nil && weightStore.isEchoOfScaleWeighIn(weightKg: kg, date: date)
                let shouldAdd: Bool
                if weightFudaiID != nil || deletedInApp {
                    shouldAdd = false
                } else {
                    let calendar = Calendar.current
                    let alreadyLogged = weightStore.entries.contains {
                        calendar.isDate($0.date, inSameDayAs: date) && abs($0.weightKg - kg) < 0.01
                    }
                    shouldAdd = !alreadyLogged && !scaleEcho
                }
                if shouldAdd {
                    weightStore.addEntry(WeightEntry(date: date, weightKg: kg))
                }
                // Only sync profile.weightKg from the HK observer when the latest sample came
                // from OUTSIDE our app. For our own samples, WeightStore.addEntry / deleteEntry
                // already syncs profile — updating it here again can revert a just-made edit if
                // HK hasn't indexed the write yet and returns an older sample of ours.
                // A scale echo is skipped too: the weigh-in Fud AI logged from the scale is the
                // one the profile already follows, and the mirror only differs by its rounding.
                if weightFudaiID == nil, !deletedInApp, !scaleEcho, abs(profile.weightKg - kg) > 0.01 {
                    profile.weightKg = kg
                    changed = true
                }
            }
            if let cm = heightCm, abs(profile.heightCm - cm) > 0.1 {
                profile.heightCm = cm
                changed = true
            }
            if let bf = bodyFat, let date = bodyFatDate {
                // Same dedup discipline as weight: skip our own writes
                // (fudai_bodyfat_id present), and dedup external samples by
                // same-day + same-fraction so re-firing the observer can't
                // duplicate a smart-scale reading we already imported once.
                let shouldAdd: Bool
                // The scale app's own figure for a weigh-in Fud AI read from the scale
                // itself: the same weigh-in, whatever the two formulas say. It stays out
                // of the history and out of the profile.
                let scaleEcho = bodyFatFudaiID == nil && bodyFatStore.isEchoOfScaleReading(date: date)
                if bodyFatFudaiID != nil {
                    shouldAdd = false
                } else {
                    let calendar = Calendar.current
                    let alreadyLogged = bodyFatStore.entries.contains {
                        calendar.isDate($0.date, inSameDayAs: date) && abs($0.bodyFatFraction - bf) < 0.001
                    }
                    shouldAdd = !alreadyLogged && !scaleEcho
                }
                if shouldAdd {
                    bodyFatStore.addEntry(BodyFatEntry(date: date, bodyFatFraction: bf))
                    // BodyFatStore.addEntry already syncs profile.bodyFatPercentage
                    // for any new entry, so no extra profile.save() needed here.
                } else if bodyFatFudaiID == nil, !scaleEcho,
                          profile.bodyFatPercentage == nil || abs((profile.bodyFatPercentage ?? 0) - bf) > 0.001 {
                    // External sample we already had (dedup hit) — but the
                    // profile cache somehow drifted. Realign without creating
                    // a duplicate entry. Skip when it's our own sample (HK
                    // may briefly return a stale write of ours during indexing).
                    profile.bodyFatPercentage = bf
                    changed = true
                }
            }
            if let d = dob {
                let calendar = Calendar.current
                if !calendar.isDate(profile.birthday, inSameDayAs: d) {
                    profile.birthday = d
                    changed = true
                }
            }
            if let s = sex {
                // Only sync when HealthKit gave us an actual male/female reading.
                // HKBiologicalSex.notSet (sim default + users who never set it
                // in Health) and .other should NOT overwrite the user's
                // onboarding-chosen gender — without this guard, the observer
                // silently flipped gender to "Other" right after onboarding
                // finished on the simulator since HK returns .notSet there.
                let mapped: Gender?
                switch s {
                case .male: mapped = .male
                case .female: mapped = .female
                default: mapped = nil
                }
                if let mapped, profile.gender != mapped {
                    profile.gender = mapped
                    changed = true
                }
            }
            if changed { profile.save() }
        }

        healthKitManager.startBodyMeasurementObserver()

        weightStore.onEntryAdded = { [healthKitManager] entry in
            healthKitManager.writeWeight(for: entry)
        }

        weightStore.onEntryDeleted = { [healthKitManager] entryID in
            healthKitManager.deleteWeight(entryID: entryID)
        }

        bodyFatStore.onEntryAdded = { [healthKitManager] entry in
            healthKitManager.writeBodyFat(for: entry)
        }

        bodyFatStore.onEntryDeleted = { [healthKitManager] entryID in
            healthKitManager.deleteBodyFat(entryID: entryID)
        }

        // Through FoodHealthSync, which holds planned food back until its day comes.
        foodStore.onEntryAdded = { [foodHealthSync] entry in foodHealthSync.entryAdded(entry) }
        foodStore.onEntryDeleted = { [foodHealthSync] entryID in foodHealthSync.entryDeleted(entryID) }
        foodStore.onEntryUpdated = { [foodHealthSync] entry in foodHealthSync.entryUpdated(entry) }
    }

    /// Pulls historical weight + body-fat samples out of HealthKit on first
    /// HK enable so the Progress chart starts populated for users who already
    /// have years of scale data in Apple Health (Withings, Renpho, Apple
    /// Watch, manual entries, etc.). One-shot per typesVersion — see
    /// HealthKitManager.{weight,bodyFat}BackfillVersionKey.
    private func runBodyMeasurementBackfills() {
        healthKitManager.backfillWeightFromHealthKitIfNeeded { [weightStore] samples in
            weightStore.importHealthSamples(samples, restoreOwnSamplesIfEmpty: true)
        }
        healthKitManager.importWeightChangesFromHealthKit { [weightStore] samples, mode in
            weightStore.importHealthSamples(samples, for: mode)
        }
        healthKitManager.backfillBodyFatFromHealthKitIfNeeded(
            existing: { [bodyFatStore] in bodyFatStore.entries },
            importBatch: { [bodyFatStore] entries in bodyFatStore.importExternalEntries(entries) }
        )
        // Restore the food log from the app's own HK nutrition samples after a
        // reinstall / phone reset wiped the local store. The merge path fires
        // onEntriesChanged (widgets/notifications) but not onEntryAdded, so
        // restored entries are NOT re-written to HealthKit.
        healthKitManager.restoreFoodEntriesFromHealthKitIfNeeded(
            existingIDs: { [foodStore] in Set(foodStore.entries.map(\.id)).union(foodStore.locallyDeletedIDs) },
            importBatch: { [foodStore] entries in foodStore.mergeWithCloudEntries(entries) }
        )
        healthKitManager.synchronizeWorkoutBurnsWithHealthKit(
            existing: { [strengthWorkoutStore] in strengthWorkoutStore.workoutBurnSessions },
            mergeBatch: { [strengthWorkoutStore] sessions in
                strengthWorkoutStore.importWorkoutBurnSessions(sessions)
            }
        )
        healthKitManager.synchronizeImportedWorkoutsWithHealthKit { [importedHealthWorkoutStore] workouts, queryStart in
            importedHealthWorkoutStore.synchronize(with: workouts, queryStart: queryStart)
        }
    }

    /// `fudai://connect-chatgpt` opens a settings page, and `fudai://log-food` starts logging.
    private func open(_ url: URL) {
        if url.scheme == "fudai", url.host == "connect-chatgpt" {
            guard hasCompletedOnboarding else { return }
            NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
            VoiceAssistantNavigator.shared.show(.settings, settingsSection: .chatGPTLink)
            return
        }
        if let code = ChallengeGroupCode.code(from: url) {
            // An invite to a challenge group. Before onboarding is done it waits for the main screen.
            NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
            weeklyChallengeStore.groups.pendingInvite = code
            VoiceAssistantNavigator.shared.show(.weeklyChallenge)
            return
        }
        guard url.scheme == "fudai", url.host == "log-food",
              let raw = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                .queryItems?.first(where: { $0.name == "method" })?.value,
              let method = FoodLogMethod(rawValue: raw)
        else { return }
        FoodLogMethodCoordinator.request(method)
    }

    private func wireUpFoodStoreCallback() {
        let publishSnapshot = { [foodStore, fastingStore] in
            guard let profile = UserProfile.load() else { return }
            WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile, fastingStore: fastingStore)
        }
        foodStore.onEntriesChanged = { [notificationManager, foodStore, weightStore, bodyFatStore, foodHealthSync] in
            foodHealthSync.diaryChanged()
            ChatGPTLink.shared.diaryChanged()
            if UserDefaults.standard.bool(forKey: "notificationsEnabled"),
               let profile = UserProfile.load() {
                notificationManager.rescheduleDataDependentNotifications(
                    foodStore: foodStore, weightStore: weightStore, bodyFatStore: bodyFatStore, profile: profile
                )
            }
            publishSnapshot()
        }
        waterStore.onEntriesChanged = {
            ChatGPTLink.shared.diaryChanged()
            publishSnapshot()
        }
        waterStore.onDiaryEdited = { [waterHealthSync, waterHealthImport] before, after in
            waterHealthSync.diaryChanged(from: before, to: after)
            waterHealthImport.diaryChanged(from: before, to: after)
        }
        fastingStore.onSessionsChanged = { [notificationManager, fastingStore] in
            let enabled = UserDefaults.standard.bool(forKey: "notificationsEnabled")
                && UserDefaults.standard.bool(forKey: FastingSettings.enabledKey)
                && UserDefaults.standard.bool(forKey: FastingSettings.notificationEnabledKey)
            notificationManager.scheduleFastingGoal(enabled: enabled, session: fastingStore.activeSession)
            publishSnapshot()
        }
        WatchSnapshotSync.shared.configureWaterLogging { [waterStore] request in
            guard UserDefaults.standard.bool(forKey: WaterSettings.enabledKey) else {
                return .disabled
            }
            let duplicate = waterStore.entries.contains(where: { $0.id == request.id })
            guard waterStore.add(
                id: request.id,
                milliliters: request.milliliters,
                on: DiaryDay.moment(now: request.date)
            ) != nil else {
                return .invalid
            }
            return duplicate ? .duplicate : .added
        }
        // Install workout callbacks even when Health sync is currently off.
        // Writes honor the toggle, while deletion can still clean up a sample
        // exported before the user disabled Health sync.
        strengthWorkoutStore.onWorkoutBurnUpserted = { [healthKitManager] session in
            healthKitManager.updateWorkoutBurn(for: session)
        }
        strengthWorkoutStore.onWorkoutBurnDeleted = { [healthKitManager] sessionID in
            healthKitManager.deleteWorkoutBurn(sessionID: sessionID)
        }
    }

    private func absorbPendingWidgetWater() {
        guard UserProfile.load() != nil, UserDefaults.standard.bool(forKey: WaterSettings.enabledKey) else {
            WidgetWaterQuickAdd.removeAll()
            return
        }
        WidgetWaterQuickAdd.drain { request in
            // A refused save leaves the log in memory only, and the queue file is then its
            // one durable copy: keep it for the next try.
            waterStore.add(id: request.id, milliliters: request.milliliters, on: DiaryDay.moment(now: request.date)) != nil
                && !waterStore.isPersistenceBlocked
        }
    }

    private func refreshWidgetSnapshot() {
        guard let profile = UserProfile.load() else {
            // No profile — onboarding not complete OR data was wiped. Clear the
            // shared snapshot so the widget shows an empty day instead of stale
            // numbers from a previous profile.
            WidgetSnapshot.clear()
            WidgetWaterQuickAdd.removeAll()
            WidgetCenter.shared.reloadAllTimelines()
            return
        }
        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile, fastingStore: fastingStore)
    }

    /// The reminders that depend on what is logged, such as the streak and the daily summary.
    private func rescheduleDiaryReminders() {
        guard notificationsEnabled, !SimulatorTestEnvironment.isRunningTests, let profile = UserProfile.load() else { return }
        notificationManager.rescheduleDataDependentNotifications(
            foodStore: foodStore, weightStore: weightStore, bodyFatStore: bodyFatStore, profile: profile
        )
    }

    /// Tells the app when the diary's day changes while it is open. iOS only announces midnight,
    /// so a day that starts later is looked for once a minute, which also follows a changed clock.
    /// A new start time restarts this and is announced as well.
    private func announceDiaryDays() async {
        if let announcedDayStart, announcedDayStart != dayStartMinutes {
            NotificationCenter.default.post(name: .diaryDayChanged, object: nil)
        }
        announcedDayStart = dayStartMinutes
        var today = DiaryDay.today()
        while dayStartMinutes != 0, !Task.isCancelled {
            let wait = min(60, max(1, DiaryDay.nextStart().timeIntervalSinceNow))
            guard (try? await Task.sleep(for: .seconds(wait))) != nil else { return }
            guard DiaryDay.today() != today else { continue }
            today = DiaryDay.today()
            NotificationCenter.default.post(name: .diaryDayChanged, object: nil)
        }
    }

    @MainActor
    private func refreshAdaptiveGoalsIfNeeded() {
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        guard !isAutoRefreshingAdaptiveGoals else { return }
        guard AdaptiveGoalSettings.isEnabled else { return }
        guard AdaptiveGoalSettings.shouldCheckThisWeek() else { return }
        guard let profile = UserProfile.load() else { return }

        isAutoRefreshingAdaptiveGoals = true
        let healthOn = UserDefaults.standard.bool(forKey: "healthKitEnabled")
        let energyBurnOn = UserDefaults.standard.bool(forKey: EnergyBurnSettings.enabledKey)
        let heightMetric = HeightUnit.current == .cm
        let weightMetric = WeightUnit.current == .kg
        let weights = weightStore.entries
        let foods = foodStore.loggedEntries
        let bodyFatEntries = bodyFatStore.entries
        let workoutSessions = strengthWorkoutStore.completedSessions
        let bodyMeasurements = bodyMeasurementStore.entries
        Task {
            defer { Task { @MainActor in isAutoRefreshingAdaptiveGoals = false } }

            // Adaptive Goals = the same AI calculation the Recalculate button runs, on a weekly
            // timer. Energy Burn (when on) anchors maintenance to measured Apple Health burn.
            var healthEnergy = energyBurnOn && healthOn
                ? await healthKitManager.fetchRecentEnergyHistory(days: 14)
                : []
            let adaptiveStillOn = AdaptiveGoalSettings.isEnabled
            let healthStillOn = UserDefaults.standard.bool(forKey: "healthKitEnabled")
            let energyBurnStillOn = UserDefaults.standard.bool(forKey: EnergyBurnSettings.enabledKey)
            guard adaptiveStillOn,
                  healthStillOn == healthOn,
                  energyBurnStillOn == energyBurnOn
            else { return }
            // Defense in depth for the privacy boundary: if either source switch is off, no
            // fetched Health history can enter the evidence pack.
            if !healthStillOn || !energyBurnStillOn { healthEnergy = [] }
            let measuredTdee = HealthKitManager.energySummary(
                from: healthEnergy,
                requestedDays: 14
            ).map {
                $0.totalAverageCalories ?? (Int(profile.bmr.rounded()) + $0.activeAverageCalories)
            }
            let evidence = GoalEvidence.build(
                foods: foods,
                weights: weights,
                bodyFatEntries: bodyFatEntries,
                workoutSessions: workoutSessions,
                bodyMeasurements: bodyMeasurements,
                healthEnergy: healthEnergy,
                profile: profile
            )
            do {
                let result = try await GeminiService.calculateGoals(
                    profile: profile,
                    measuredTdee: measuredTdee,
                    measurement: bodyMeasurements.sorted { $0.date > $1.date }.first,
                    evidence: evidence,
                    heightMetric: heightMetric,
                    weightMetric: weightMetric,
                    countTowardHostedQuota: false
                )
                // The provider call can take seconds. Never overwrite profile/target edits the
                // user made while it was in flight; the next foreground can recalculate afresh.
                guard !Task.isCancelled, AdaptiveGoalSettings.isEnabled,
                      UserDefaults.standard.bool(forKey: "healthKitEnabled") == healthOn,
                      UserDefaults.standard.bool(forKey: EnergyBurnSettings.enabledKey) == energyBurnOn,
                      let latest = UserProfile.load(), latest == profile
                else { return }
                AdaptiveGoalSettings.savePreviousTargetsIfNeeded(from: latest)
                var next = latest
                result.apply(to: &next)
                next.save()
                UserDefaults.standard.set(next.goalInputSignature, forKey: "lastRecalcGoalSignature")
                AdaptiveGoalSettings.markCheckedToday()
            } catch {
                // Cancellation leaves the check due on the next foreground.
                return
            }
        }
    }
}

/// Alerts and confirmation dialogs take their button colour from the window, not from `.tint`.
private struct WindowTint: UIViewRepresentable {
    let color: Color

    final class TintView: UIView {
        var windowTint: UIColor? { didSet { window?.tintColor = windowTint } }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            window?.tintColor = windowTint
        }
    }

    func makeUIView(context: Context) -> TintView {
        let view = TintView()
        view.isUserInteractionEnabled = false
        return view
    }

    func updateUIView(_ view: TintView, context: Context) {
        view.windowTint = UIColor(color)
    }
}

@available(iOS 27.1, *)
private struct HorizontalTabHost<Content: View>: UIViewControllerRepresentable {
    let content: Content

    final class Controller: UIHostingController<Content> {
        #if compiler(>=6.4.1)
        override var preferredVerticalBarBehavior: UIVerticalBarBehavior { .disabled }
        #endif
    }

    func makeUIViewController(context: Context) -> Controller {
        Controller(rootView: content)
    }

    func updateUIViewController(_ controller: Controller, context: Context) {
        controller.rootView = content
    }
}
