import SwiftUI

// MARK: - Main Content View
struct ContentView: View {
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(RepeatingFoodStore.self) private var repeatingFoodStore: RepeatingFoodStore?
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(ChatStore.self) private var chatStore
    @Environment(BodyMeasurementStore.self) private var bodyMeasurementStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(WeeklyChallengeStore.self) private var weeklyChallengeStore
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(\.scenePhase) private var scenePhase
    @State private var voiceAssistant = VoiceAssistantController.shared
    @State private var assistantNavigator = VoiceAssistantNavigator.shared
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @ObservedSetting(WorkoutTabMode.storageKey) private var workoutTabModeRaw = WorkoutTabMode.defaultMode.rawValue
    @AppStorage(TabBarSettings.hiddenTabsKey) private var hiddenTabsRaw = ""
    @AppStorage("confirmedStoreUpdateVersion") private var confirmedStoreUpdateVersion = ""
    @AppStorage("readStoreUpdateVersion") private var readStoreUpdateVersion = ""
    private var unreadStoreUpdate: String? {
        let version: String
        if case let .available(_, latest, _) = appUpdateState { version = latest }
        else { version = confirmedStoreUpdateVersion }
        guard version.compare(AppUpdateChecker.currentVersion, options: .numeric) == .orderedDescending,
              version != readStoreUpdateVersion else { return nil }
        return version
    }
    @State private var appUpdateState: AppUpdateState = SimulatorTestEnvironment.showsAvailableAppUpdate
        ? .available(current: AppUpdateChecker.currentVersion, latest: "99.0", url: fudAIAppStoreURL)
        : .idle
    @State private var selectedTab: AppTab = .home
    @State private var maintenanceHistory: [MaintenanceRecord] = []
    @State private var maintenanceDay = Calendar.current.startOfDay(for: .now)

    private var maintenanceRefreshKey: String {
        let profile = profileStore.profile
        if let planned = profile.planMaintenance { return "\(maintenanceDay)-plan-\(planned)" }
        return "\(maintenanceDay)-\(foodStore.loggedRevision)-\(EmpiricalMaintenance.signature(of: weightStore.entries))-\(profile.tdee)-\(profile.effectiveCalories)"
    }
    @State private var progressOverviewMode: ProgressOverviewMode = .myProgress
    @State private var showsGroupInvite = false
    @State private var quickActionRequest: QuickActionRequest?
    @State private var foodLogMethodRequest: FoodLogMethodRequest?
    private var workoutTabMode: WorkoutTabMode {
        WorkoutTabMode.mode(for: workoutTabModeRaw, trainsOutsideApp: profileStore.profile.trainsOutsideApp)
    }
    private var workoutsTabIcon: String { workoutTabMode.tabIcon }

    private var hiddenTabs: Set<HideableTab> {
        TabBarSettings.decode(hiddenTabsRaw)
    }

    private var appTabs: some View {
        standardTabView
            .tint(AppThemeColor.color(for: appThemeColorRaw).color)
            .background(VoiceAssistantWindowInstaller(controller: voiceAssistant))
            .task {
                attachVoiceAssistant()
                attachComputerLink()
                syncWeightStudy()
                consumePendingLaunchRoutes()
                #if DEBUG && targetEnvironment(simulator)
                if let scene = ScreenshotMode.scene {
                    ScreenshotMode.seed(
                        food: foodStore, weight: weightStore, bodyFat: bodyFatStore, water: waterStore,
                        fasting: fastingStore, chat: chatStore, strength: strengthWorkoutStore, profile: profileStore
                    )
                    try? await Task.sleep(for: .milliseconds(600))
                    ScreenshotMode.show(scene, navigator: assistantNavigator, voiceAssistant: voiceAssistant) { destination in
                        assistantNavigator.show(destination == .weeklyChallenge ? .weeklyChallenge : .exerciseLibrary)
                    }
                    return
                }
                #endif
                await refreshAppUpdateState()
            }
    }

    var body: some View {
        appTabs
            // Keep recording while a profile edit or weigh-in happens outside Home.
            .task(id: maintenanceRefreshKey) {
                guard !Task.isCancelled else { return }
                let profile = profileStore.profile
                let now = Date.now
                let calories = profile.planMaintenance ?? EmpiricalMaintenance.estimate(
                    foods: foodStore.loggedEntries, weights: weightStore.entries, profile: profile, now: now
                )?.calories ?? profile.maintenanceBreakdown.maintenanceCalories
                maintenanceHistory = MaintenanceRecord.record(calories: calories, now: now)
            }
            .sheet(isPresented: $showsGroupInvite) { ChallengeGroupsSheet() }
            // "Logged from your scale" and its Undo, wherever the user is in the app.
            .overlay(alignment: .top) {
                ScaleNoticeBanner()
            }
            .onReceive(NotificationCenter.default.publisher(for: .quickActionRequested)) { _ in
                consumePendingLaunchRoutes()
            }
            .onReceive(NotificationCenter.default.publisher(for: .foodLogMethodRequested)) { _ in
                consumePendingLaunchRoutes()
            }
            .onReceive(NotificationCenter.default.publisher(for: VoiceAssistantLaunchRequest.notification)) { _ in
                consumePendingLaunchRoutes()
            }
            .onChange(of: scenePhase) { _, newPhase in
                ComputerLink.shared.setOnScreen(newPhase != .background)
                if newPhase == .active {
                    maintenanceDay = Calendar.current.startOfDay(for: .now)
                    assistantNavigator.refreshDiaryDates()
                    consumePendingLaunchRoutes()
                    syncWeightStudy()
                }
            }
            .onChange(of: fastingStore.activeSession == nil) { _, noFast in
                // Food is refused during a fast, so repeating foods that came due then are
                // added once it ends (#805).
                if noFast { repeatingFoodStore?.logDueFoods(into: foodStore) }
            }
            .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in
                maintenanceDay = Calendar.current.startOfDay(for: .now)
                assistantNavigator.refreshDiaryDates()
            }
            .onReceive(NotificationCenter.default.publisher(for: .diaryDayChanged)) { _ in
                assistantNavigator.refreshDiaryDates()
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in
                maintenanceDay = Calendar.current.startOfDay(for: .now)
                assistantNavigator.refreshDiaryDates()
            }
            .onChange(of: voiceAssistant.presentation, initial: true) { _, presentation in
                VoiceAssistantWindowManager.shared.setVisible(presentation != .hidden)
            }
            .onChange(of: assistantNavigator.screenRequest?.id) { _, _ in
                applyAssistantScreenRequest()
            }
            .onChange(of: visibleAssistantScreen, initial: true) { _, screen in
                assistantNavigator.currentScreen = screen
            }
            .onChange(of: hiddenTabsRaw, initial: true) { _, _ in
                // A tab hidden while it is selected falls back to Home.
                if let tab = selectedTab.hideableTab, hiddenTabs.contains(tab) {
                    selectedTab = .home
                }
            }
    }

    /// What Coach and the voice assistant can look up beyond the logs.
    private var coachAppData: CoachAppDataSource {
        let profileStore = profileStore, healthKitManager = healthKitManager
        return CoachAppDataSource(
            food: foodStore,
            water: waterStore,
            weight: weightStore,
            bodyFat: bodyFatStore,
            workouts: strengthWorkoutStore,
            measurements: bodyMeasurementStore,
            healthWorkouts: importedHealthWorkoutStore,
            repeating: repeatingFoodStore,
            challenge: weeklyChallengeStore,
            profile: { profileStore.profile },
            dailySteps: { await healthKitManager.fetchDailySteps(from: $0, through: $1) }
        )
    }

    /// Hands the app's stores to the voice assistant.
    private func attachVoiceAssistant() {
        voiceAssistant.attach(VoiceAssistantController.AppData(
            stores: assistantStores,
            chat: chatStore,
            bodyMeasurements: bodyMeasurementStore
        ))
    }

    private var assistantStores: VoiceAssistantStores {
        let profileStore = profileStore
        return VoiceAssistantStores(
            food: foodStore,
            water: waterStore,
            fasting: fastingStore,
            weight: weightStore,
            bodyFat: bodyFatStore,
            workouts: strengthWorkoutStore,
            profile: { profileStore.profile },
            saveProfile: { $0.save() },
            appData: coachAppData
        )
    }

    /// Sends the weight study's numbers when they are due. Does nothing for anyone who didn't join.
    private func syncWeightStudy() {
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        let food = foodStore, weight = weightStore, water = waterStore, workouts = strengthWorkoutStore
        WeightStudyStore.shared.logs = {
            .init(foods: food.loggedEntries, weights: weight.entries, water: water.entries, workouts: workouts.completedSessions)
        }
        Task {
            await WeightStudyStore.shared.sync()
            if WeightStudy.isShown, WeightStudyStore.shared.people == nil { await WeightStudyStore.shared.refreshPeople() }
        }
    }

    /// Lets approved computers use the app while it is on screen (Settings → Connect to Computer),
    /// and gives ChatGPT's link the diary (Settings → Connect to ChatGPT).
    private func attachComputerLink() {
        let stores = assistantStores, measurements = bodyMeasurementStore
        let profileStore = profileStore, foodStore = foodStore, fastingStore = fastingStore, notificationManager = notificationManager
        let makeActions = { (calendar: Calendar) in
            ComputerLinkActions(
                stores: stores, measurements: measurements,
                workoutDiaryEnabled: { !profileStore.profile.trainsOutsideApp },
                trackingChanged: { key, isOn in
                    // The same tidying up as the switches in Settings.
                    if key == WaterSettings.enabledKey {
                        if !isOn {
                            notificationManager.scheduleWaterReminder(enabled: false, hour: 14, minute: 0)
                            UserDefaults.standard.set(false, forKey: WaterSettings.reminderEnabledKey)
                            WidgetWaterQuickAdd.removeAll()
                        }
                        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profileStore.profile)
                    } else if !isOn {
                        fastingStore.endActive()
                        notificationManager.cancelFastingGoal()
                    }
                },
                calendar: calendar
            )
        }
        ComputerLink.shared.makeActions = { makeActions(.autoupdatingCurrent) }
        ChatGPTLink.shared.attach(.init(
            food: foodStore, water: waterStore, profile: { profileStore.profile }, makeActions: makeActions
        ))
        ComputerLink.shared.setOnScreen(scenePhase != .background)
    }

    /// The voice assistant moves between tabs like the user would.
    private func applyAssistantScreenRequest() {
        guard let screen = assistantNavigator.takeScreenRequest() else { return }
        guard TabBarSettings.hiddenTab(for: screen, in: hiddenTabs) == nil else {
            assistantNavigator.clearWeightForecastRequest()
            // With the Progress tab hidden an invite to a group opens on its own.
            if screen == .weeklyChallenge, weeklyChallengeStore.groups.pendingInvite != nil { showsGroupInvite = true }
            return
        }
        switch screen {
        case .weeklyChallenge: progressOverviewMode = .weeklyChallenge
        case .progress: progressOverviewMode = .myProgress
        // With "I work out outside Fud AI" on, both open the exercise list and the saved choice stays.
        case .exerciseLibrary where !profileStore.profile.trainsOutsideApp: UserDefaults.standard.set(WorkoutTabMode.library.rawValue, forKey: WorkoutTabMode.storageKey)
        case .workouts where !profileStore.profile.trainsOutsideApp: UserDefaults.standard.set(WorkoutTabMode.log.rawValue, forKey: WorkoutTabMode.storageKey)
        default: break
        }
        selectedTab = switch screen {
        case .home: .home
        case .progress, .weeklyChallenge: .progress
        case .coach: .coach
        case .workouts, .exerciseLibrary: .workouts
        case .settings, .about, .support: .settings
        }
    }

    private var visibleAssistantScreen: VoiceAssistantScreen {
        switch selectedTab {
        case .home: .home
        case .progress: progressOverviewMode == .weeklyChallenge ? .weeklyChallenge : .progress
        case .coach: .coach
        case .settings: .settings
        case .workouts: workoutTabMode == .library ? .exerciseLibrary : .workouts
        }
    }

    private var standardTabView: some View {
        TabView(selection: $selectedTab) {
            HomeView(
                maintenanceHistory: maintenanceHistory,
                quickActionRequest: quickActionRequest,
                onQuickActionHandled: { requestID in
                    if quickActionRequest?.id == requestID { quickActionRequest = nil }
                },
                foodLogMethodRequest: foodLogMethodRequest,
                onFoodLogMethodHandled: { requestID in
                    if foodLogMethodRequest?.id == requestID { foodLogMethodRequest = nil }
                }
            )
                .tag(AppTab.home)
                .tabItem {
                    Image(systemName: "house.fill")
                    Text("Home")
                }

            if !hiddenTabs.contains(.progress) {
                ProgressTabView(progressOverviewMode: $progressOverviewMode)
                    .tag(AppTab.progress)
                    .tabItem {
                        Image(systemName: "chart.bar.fill")
                        Text("Progress")
                    }
            }

            if !hiddenTabs.contains(.coach) {
                ChatView(appData: coachAppData)
                    .tag(AppTab.coach)
                    .tabItem {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                        Text("Coach")
                    }
            }

            ProfileView(
                updateState: $appUpdateState,
                unreadUpdate: unreadStoreUpdate,
                refreshUpdateState: {
                    await refreshAppUpdateState(force: true)
                }
            )
                .tag(AppTab.settings)
                .tabItem {
                    Image(systemName: "gearshape.fill")
                    Text("Settings")
                }
                .badge(unreadStoreUpdate == nil ? nil : Text(verbatim: "•"))

            if !hiddenTabs.contains(.workouts) {
                WorkoutsView()
                    .tag(AppTab.workouts)
                    .tabItem {
                        Image(systemName: workoutsTabIcon)
                        Text("Workouts")
                    }
            }
        }
    }

    private enum AppTab: String, Hashable {
        case home
        case progress
        case coach
        case settings
        case workouts

        /// Nil for Home and Settings, which can't be hidden.
        var hideableTab: HideableTab? { HideableTab(rawValue: rawValue) }
    }

    private func consumePendingLaunchRoutes() {
        // A link that opened the app asked before this view was there.
        applyAssistantScreenRequest()
        // Siri, the Action Button and the Control Center control open the assistant.
        if scenePhase == .active, VoiceAssistantLaunchRequest.consumePending() {
            voiceAssistant.start()
        }
        if let action = QuickActionCoordinator.consumePending() {
            NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
            selectedTab = .home
            quickActionRequest = QuickActionRequest(action: action)
            return
        }
        if let method = FoodLogMethodCoordinator.consumePending() {
            NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
            selectedTab = .home
            foodLogMethodRequest = FoodLogMethodRequest(method: method)
        }
    }

    @MainActor
    private func refreshAppUpdateState(force: Bool = false) async {
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        if !force && appUpdateState.hasStartedCheck {
            return
        }

        let previous = appUpdateState
        if !previous.isUpdateAvailable { appUpdateState = .checking }
        appUpdateState = previous.resolving(await AppUpdateChecker.check())

        // A newer version is out — fire a one-shot notification (de-duped per version, gated by the
        // "App Updates" toggle) so the user finds out even if they don't scroll to the About section.
        if case let .available(_, latest, url) = appUpdateState {
            confirmedStoreUpdateVersion = latest
            await notificationManager.notifyUpdateAvailable(version: latest, url: url)
        } else if case .upToDate = appUpdateState {
            confirmedStoreUpdateVersion = ""
        }
    }


}

#Preview {
    ContentView()
        .environment(FoodStore())
        .environment(WeightStore())
}
