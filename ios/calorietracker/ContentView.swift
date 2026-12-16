import SwiftUI
import Photos
import PhotosUI
import PDFKit
import UIKit
import HealthKit
import StoreKit
import WidgetKit
import AVFoundation
import Speech
import UniformTypeIdentifiers
import SafariServices

/// A tap-only recognizer leaves the list pan and horizontal day swipe free to begin.
private struct DiaryNutritionTapTarget: UIViewRepresentable {
    var action: () -> Void

    final class TapView: UIView {
        var action: (() -> Void)?
        @objc func tapped() { action?() }
    }

    final class StationaryTap: UITapGestureRecognizer {
        private var start: CGPoint = .zero

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            start = touches.first?.location(in: nil) ?? .zero
            super.touchesBegan(touches, with: event)
        }

        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
            if let point = touches.first?.location(in: nil), hypot(point.x - start.x, point.y - start.y) >= 10 {
                state = .failed
            } else {
                super.touchesMoved(touches, with: event)
            }
        }
    }

    func makeUIView(context: Context) -> TapView {
        let view = TapView()
        view.isAccessibilityElement = false
        view.addGestureRecognizer(StationaryTap(target: view, action: #selector(TapView.tapped)))
        return view
    }

    func updateUIView(_ view: TapView, context: Context) { view.action = action }
}

// MARK: - Camera Mode
enum CameraMode {
    case snapFood
    case snapFoodWithContext
}

private let fudAIAppStoreID = "6758935726"
private let fudAIAppStoreURL = URL(string: "https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726")!

enum AppUpdateState: Equatable {
    case idle
    case checking
    case upToDate(current: String, latest: String?)
    case available(current: String, latest: String, url: URL)
    case failed(current: String)

    var isUpdateAvailable: Bool {
        if case .available = self {
            return true
        }
        return false
    }

    var hasStartedCheck: Bool {
        if case .idle = self {
            return false
        }
        return true
    }

    func resolving(_ result: Self) -> Self {
        if isUpdateAvailable, case .failed = result { return self }
        return result
    }
}

private struct AppStoreLookupResponse: Decodable {
    let results: [AppStoreLookupResult]
}

private struct AppStoreLookupResult: Decodable {
    let version: String
    let trackViewUrl: String?
}

private enum AppUpdateChecker {
    static var currentVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "Unknown"
    }

    static var currentVersionDisplay: String {
        currentVersion
    }

    static func check() async -> AppUpdateState {
        let current = currentVersion

        guard let url = URL(string: "https://itunes.apple.com/lookup?id=\(fudAIAppStoreID)&country=us") else {
            return .failed(current: current)
        }

        do {
            let (data, response) = try await URLSession.shared.data(from: url)
            guard let httpResponse = response as? HTTPURLResponse,
                  (200..<300).contains(httpResponse.statusCode) else {
                return .failed(current: current)
            }

            let lookup = try JSONDecoder().decode(AppStoreLookupResponse.self, from: data)
            guard let result = lookup.results.first else {
                return .upToDate(current: current, latest: nil)
            }

            let updateURL = result.trackViewUrl.flatMap(URL.init(string:)) ?? fudAIAppStoreURL
            if isVersion(result.version, newerThan: current) {
                return .available(current: current, latest: result.version, url: updateURL)
            }

            return .upToDate(current: current, latest: result.version)
        } catch {
            return .failed(current: current)
        }
    }

    private static func isVersion(_ latest: String, newerThan current: String) -> Bool {
        let latestParts = latest.split(separator: ".").map { Int($0) ?? 0 }
        let currentParts = current.split(separator: ".").map { Int($0) ?? 0 }
        let count = max(latestParts.count, currentParts.count)

        for index in 0..<count {
            let latestValue = index < latestParts.count ? latestParts[index] : 0
            let currentValue = index < currentParts.count ? currentParts[index] : 0

            if latestValue > currentValue {
                return true
            }
            if latestValue < currentValue {
                return false
            }
        }

        return false
    }
}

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
    @Environment(\.scenePhase) private var scenePhase
    @State private var voiceAssistant = VoiceAssistantController.shared
    @State private var assistantNavigator = VoiceAssistantNavigator.shared
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(WorkoutTabMode.storageKey) private var workoutTabModeRaw = WorkoutTabMode.defaultMode.rawValue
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
    @State private var progressOverviewMode: ProgressOverviewMode = .myProgress
    @State private var quickActionRequest: QuickActionRequest?
    @State private var foodLogMethodRequest: FoodLogMethodRequest?
    private var workoutsTabIcon: String {
        WorkoutTabMode.mode(for: workoutTabModeRaw).tabIcon
    }

    private var hiddenTabs: Set<HideableTab> {
        TabBarSettings.decode(hiddenTabsRaw)
    }

    private var appTabs: some View {
        standardTabView
            .tint(AppThemeColor.color(for: appThemeColorRaw).color)
            .background(VoiceAssistantWindowInstaller(controller: voiceAssistant))
            .task {
                attachVoiceAssistant()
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
                if newPhase == .active {
                    assistantNavigator.refreshDiaryDates()
                    consumePendingLaunchRoutes()
                }
            }
            .onChange(of: fastingStore.activeSession == nil) { _, noFast in
                // Food is refused during a fast, so repeating foods that came due then are
                // added once it ends (#805).
                if noFast { repeatingFoodStore?.logDueFoods(into: foodStore) }
            }
            .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in
                assistantNavigator.refreshDiaryDates()
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in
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

    /// Hands the app's stores to the voice assistant.
    private func attachVoiceAssistant() {
        let profileStore = profileStore
        voiceAssistant.attach(VoiceAssistantController.AppData(
            stores: VoiceAssistantStores(
                food: foodStore,
                water: waterStore,
                fasting: fastingStore,
                weight: weightStore,
                bodyFat: bodyFatStore,
                workouts: strengthWorkoutStore,
                profile: { profileStore.profile },
                saveProfile: { $0.save() }
            ),
            chat: chatStore,
            bodyMeasurements: bodyMeasurementStore
        ))
    }

    /// The voice assistant moves between tabs like the user would.
    private func applyAssistantScreenRequest() {
        guard let screen = assistantNavigator.takeScreenRequest(),
              TabBarSettings.hiddenTab(for: screen, in: hiddenTabs) == nil
        else { return }
        switch screen {
        case .weeklyChallenge: progressOverviewMode = .weeklyChallenge
        case .progress: progressOverviewMode = .myProgress
        case .exerciseLibrary: workoutTabModeRaw = WorkoutTabMode.library.rawValue
        case .workouts: workoutTabModeRaw = WorkoutTabMode.log.rawValue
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
        case .workouts: WorkoutTabMode.mode(for: workoutTabModeRaw) == .library ? .exerciseLibrary : .workouts
        }
    }

    private var standardTabView: some View {
        TabView(selection: $selectedTab) {
            HomeView(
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
                ChatView()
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

// MARK: - About (embedded as the last Settings section)
enum AboutSettingsCategory: String, CaseIterable, Identifiable, Hashable {
    case appUpdates
    case support
    case helpFeedback
    case community
    case legal

    var id: Self { self }

    var title: LocalizedStringResource {
        switch self {
        case .appUpdates: "App & Updates"
        case .support: "Support Fud AI"
        case .helpFeedback: "Help & Feedback"
        case .community: "Community"
        case .legal: "Legal"
        }
    }

    var systemImage: String {
        switch self {
        case .appUpdates: "arrow.triangle.2.circlepath.circle.fill"
        case .support: "heart.fill"
        case .helpFeedback: "exclamationmark.bubble.fill"
        case .community: "person.3.fill"
        case .legal: "lock.shield.fill"
        }
    }
}

private struct AboutAppHeaderSection: View {
    var body: some View {
        Section {
            VStack(spacing: 8) {
                Image("onboardingLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 64, height: 64)
                    .accessibilityHidden(true)

                Text("Fud AI")
                    .font(.system(.title2, design: .rounded, weight: .bold))

                Text("Version \(AppUpdateChecker.currentVersionDisplay)")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
        }
        .listRowBackground(AppColors.appCard)
    }
}

private struct AboutFooterSection: View {
    var body: some View {
        Section {
            VStack(spacing: 4) {
                Text("Made by Apoorv Darshan")
                    .font(.system(.footnote, design: .rounded, weight: .medium))
                    .foregroundStyle(.secondary)
                Text("with care, for everyone")
                    .font(.system(.caption2, design: .rounded))
                    .foregroundStyle(.tertiary)
            }
            .frame(maxWidth: .infinity)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
        }
    }
}

private struct AboutSettingsSections: View {
    @Environment(\.locale) private var locale
    private let category: AboutSettingsCategory
    @Binding private var updateState: AppUpdateState
    private let refreshUpdateState: () async -> Void

    @State private var showShareSheet = false
    /// Open GitHub issue forms in SafariView so the GitHub app cannot swallow `?template=` and show the chooser.
    @State private var githubFormURL: URL?

    private static let bugReportURL = URL(string: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml")!
    private static let featureRequestURL = URL(string: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml")!

    init(
        category: AboutSettingsCategory,
        updateState: Binding<AppUpdateState>,
        refreshUpdateState: @escaping () async -> Void
    ) {
        self.category = category
        self._updateState = updateState
        self.refreshUpdateState = refreshUpdateState
    }

    private var shareMessage: String {
        String(localized: "I've been tracking my meals with Fud AI — snap a photo, speak it, or type it, and the AI logs the calories. It's free, open source, and your data stays on your device.\n\nDownload: https://fud-ai.app")
    }

    var body: some View {
        Group {
            switch category {
            case .appUpdates:
                Section {
                updateRow

                    Link(destination: URL(string: "https://github.com/apoorvdarshan/fud-ai")!) {
                        Label {
                            Text("Open Source (MIT)")
                        } icon: {
                            Image(systemName: "chevron.left.forwardslash.chevron.right")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)

                    Link(destination: URL(string: "https://www.bestpractices.dev/projects/14553")!) {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("OpenSSF Best Practices")
                                Text("Passing · project 14553")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "checkmark.seal.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)

                    Link(destination: URL(string: "https://scorecard.dev/viewer/?uri=github.com/apoorvdarshan/fud-ai")!) {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("OpenSSF Scorecard")
                                Text("Security health score")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "shield.checkered")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .support:
                Section {
                Button {
                    requestNativeReview()
                } label: {
                    Label {
                        Text("Rate the App")
                    } icon: {
                        Image(systemName: "star.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Button {
                    showShareSheet = true
                } label: {
                    Label {
                        Text("Share the App")
                    } icon: {
                        Image(systemName: "square.and.arrow.up.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://github.com/apoorvdarshan/fud-ai")!) {
                    Label {
                        Text("Star on GitHub")
                    } icon: {
                        Image(systemName: "star.circle.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.productHunt) {
                    Label {
                        Text("Vote on Product Hunt")
                    } icon: {
                        Image(systemName: "hand.thumbsup.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .helpFeedback:
                Section {
                Button {
                    githubFormURL = Self.bugReportURL
                } label: {
                    Label {
                        Text("Report an Issue on GitHub")
                    } icon: {
                        Image(systemName: "exclamationmark.bubble.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Report an Issue on Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Button {
                    githubFormURL = Self.featureRequestURL
                } label: {
                    Label {
                        Text("Request a Feature on GitHub")
                    } icon: {
                        Image(systemName: "lightbulb.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Request a Feature on Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "mailto:apoorv@fud-ai.app")!) {
                    Label {
                        Text("Contact Us")
                    } icon: {
                        Image(systemName: "envelope.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .community:
                Section {
                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Join Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.x) {
                    Label {
                        Text("Follow on X")
                    } icon: {
                        Image(systemName: "at")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://www.linkedin.com/company/fud-ai-app")!) {
                    Label {
                        Text("Follow on LinkedIn")
                    } icon: {
                        Image(systemName: "briefcase.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.instagram) {
                    Label {
                        Text("Follow on Instagram")
                    } icon: {
                        Image(systemName: "camera.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .legal:
                Section {
                Link(destination: URL(string: "https://fud-ai.app/privacy.html")!) {
                    Label {
                        Text("Privacy Policy")
                    } icon: {
                        Image(systemName: "lock.shield.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://fud-ai.app/terms.html")!) {
                    Label {
                        Text("Terms of Service")
                    } icon: {
                        Image(systemName: "doc.text.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://udyamregistration.gov.in/")!) {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Udyam Registered")
                            Text("UDYAM-DL-06-0225072 · Micro enterprise")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "building.2.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("D-U-N-S Number", tableName: "Duns")
                        Text(verbatim: "311099925")
                            .font(.subheadline.monospacedDigit())
                            .textSelection(.enabled)
                        let date = Calendar(identifier: .gregorian).date(from: DateComponents(year: 2026, month: 10, day: 28))
                        if let date {
                            let issued = date.formatted(.dateTime.day().month(.wide).year().locale(locale))
                            Text("Dun & Bradstreet", tableName: "Duns")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Text("Issued \(issued)", tableName: "Duns")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                } icon: {
                    Image(systemName: "number.square.fill")
                        .foregroundStyle(AppColors.calorie)
                }
                .accessibilityIdentifier("about.legal.duns")

                Link(destination: URL(string: "https://credentials.acefitness.org/d23fcb24-899b-4588-be1b-93298a039289")!) {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("ACE Certified")
                            Text("Personal Trainer · NCCA-accredited")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image("ACECPTMark")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 28, height: 28)
                            .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                    }
                }
                .tint(.primary)

                NavigationLink {
                    LiteRTLMNoticesView()
                } label: {
                    Label {
                        Text(LocalModelStrings.text(
                            "notices.legalRow",
                            defaultValue: "LiteRT-LM Third-Party Notices"
                        ))
                    } icon: {
                        Image(systemName: "doc.text.magnifyingglass")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                NavigationLink {
                    WhisperBaseNoticesView()
                } label: {
                    Label("Whisper Base · MIT", systemImage: "doc.text.magnifyingglass")
                }
                .tint(.primary)

                NavigationLink {
                    SherpaONNXNoticesView()
                } label: {
                    Label(SherpaONNXNoticesView.title, systemImage: "doc.text.magnifyingglass")
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .sheet(isPresented: $showShareSheet) {
            ActivityShareSheet(activityItems: [shareMessage, fudAIAppStoreURL])
        }
        .sheet(isPresented: Binding(
            get: { githubFormURL != nil },
            set: { if !$0 { githubFormURL = nil } }
        )) {
            if let githubFormURL {
                SafariView(url: githubFormURL)
                    .ignoresSafeArea()
            }
        }
    }

    @ViewBuilder
    private var updateRow: some View {
        switch updateState {
        case .checking:
            HStack {
                Label {
                    Text("Checking for Updates")
                } icon: {
                    Image(systemName: "arrow.triangle.2.circlepath.circle.fill")
                        .foregroundStyle(AppColors.calorie)
                }

                Spacer()

                ProgressView()
                    .tint(AppColors.calorie)
            }

        case .available(let current, let latest, let url):
            Button {
                UIApplication.shared.open(url)
            } label: {
                HStack(spacing: 12) {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Update Available")
                            Text("Current \(current) -> Latest \(latest)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        ZStack(alignment: .topTrailing) {
                            Image(systemName: "arrow.down.circle.fill")
                                .foregroundStyle(AppColors.calorie)

                            Circle()
                                .fill(AppColors.calorie)
                                .frame(width: 8, height: 8)
                                .offset(x: 3, y: -3)
                        }
                    }

                    Spacer()

                    Text("Update")
                        .fontWeight(.semibold)
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .tint(.primary)
            .accessibilityIdentifier("about.update.store")

        case .failed:
            Button {
                Task {
                    await refreshUpdateState()
                }
            } label: {
                HStack {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Check for Updates")
                            Text("Version \(AppUpdateChecker.currentVersionDisplay)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "arrow.triangle.2.circlepath.circle.fill")
                            .foregroundStyle(AppColors.calorie)
                    }

                    Spacer()
                }
            }
            .tint(.primary)

        case .idle, .upToDate:
            Button {
                Task {
                    await refreshUpdateState()
                }
            } label: {
                HStack {
                    Label {
                        Text("App Version")
                    } icon: {
                        Image(systemName: "checkmark.seal.fill")
                            .foregroundStyle(AppColors.calorie)
                    }

                    Spacer()

                    Text(AppUpdateChecker.currentVersionDisplay)
                        .foregroundStyle(.secondary)
                }
            }
            .tint(.primary)
        }
    }

    private func requestNativeReview() {
        if let scene = UIApplication.shared.connectedScenes
            .first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene {
            AppStore.requestReview(in: scene)
        }
    }
}

// MARK: - Share Sheet wrapper (UIActivityViewController)
// Used by AboutView so the personalized message AND the App Store URL
// both reach every share target. SwiftUI's ShareLink message arg is
// dropped by most targets; UIActivityViewController forwards every item.
struct ActivityShareSheet: UIViewControllerRepresentable {
    let activityItems: [Any]
    var applicationActivities: [UIActivity]? = nil

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: activityItems, applicationActivities: applicationActivities)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

/// In-app Safari so GitHub issue form URLs keep `?template=` instead of opening the GitHub app chooser.
struct SafariView: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        SFSafariViewController(url: url)
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}
}

// MARK: - Home View (Main Dashboard)
struct HomeView: View {
    let quickActionRequest: QuickActionRequest?
    let onQuickActionHandled: (UUID) -> Void
    var foodLogMethodRequest: FoodLogMethodRequest?
    var onFoodLogMethodHandled: (UUID) -> Void = { _ in }
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @State private var dailySteps: Int?
    @State private var dailyStepsFetchGeneration = 0
    @State private var showCamera = false
    /// Falls back to the standard camera for this session if ARKit can't run (#601).
    @State private var foodCameraARFailed = false
    @State private var showBarcodeScanner = false
    @State private var capturedImage: UIImage?
    @State private var cameraMode: CameraMode = .snapFood
    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var showPhotoPicker = false
    /// Photo cap for the active AI setup; Groq's Qwen models accept three (#712), and so
    /// does hosted AI on the free scans, ten with a plan (#801). Refreshed with
    /// `refreshMealPhotoLimit()`.
    @State private var mealPhotoLimit = AIProvider.defaultMealPhotoLimit
    /// Whether hosted AI sets `mealPhotoLimit`, so the capture sheet names it.
    @State private var mealPhotoLimitIsHosted = false
    @State private var showError = false
    @State private var errorMessage = ""
    @State private var showHostedQuotaPaywall = false
    @State private var showHostedPaywall = false
    @State private var showHostedCredits = false
    private enum RetryRequest {
        case analysis(images: [UIImage], mode: CameraMode, description: String?, progressiveMeal: Bool, labelBarcode: String?)
        case text(String)
        case barcode(String)
    }
    @State private var retryRequest: RetryRequest?
    /// Barcode carried from the "Scan Label" prompt into the next label photo (#485).
    @AppStorage("food.entry.labelBarcode") private var draftLabelBarcode = ""
    @State private var labelScanBarcode = LabelScanBarcodeHandoff()
    /// The in-flight photo/text/barcode analysis behind the analyzing sheet, so Cancel can abort it.
    @State private var analysisTask: Task<Void, Never>?
    /// Progress of the running analysis, so the analyzing sheet can show stage and elapsed time.
    @State private var analysisProgressTracker = AnalysisProgressTracker()
    private var selectedDate: Date {
        get { assistantNavigator.homeDiaryDate }
        nonmutating set { assistantNavigator.homeDiaryDate = newValue }
    }
    @State private var showVoicePopover = false
    @State private var showTextPopover = false
    @State private var showManualPopover = false
    @State private var showSiriPhrases = false
    @State private var savedMealsMode: SavedMealsMode?
    @State private var showCopyFromDaySheet = false
    @State private var confirmLabelReplacement = false
    @State private var pendingLabelBarcode: String?
    @State private var sharedImageNote = ""
    @State private var pendingContextImage: UIImage?
    @State private var captureImages: [UIImage] = []
    @AppStorage("food.entry.textDraft") private var textEntryDraft = ""
    @State private var isImportingPhotos = false
    @State private var showMultiPhotoCaptureSheet = false
    @AppStorage("food.entry.photoNote") private var contextDescription = ""
    @State private var showContextSheet = false
    @State private var voiceAssistant = VoiceAssistantController.shared
    @State private var assistantNavigator = VoiceAssistantNavigator.shared

    enum ActiveSheet: String, Identifiable {
        case analyzing, foodResult, analyzingText, lookingUpBarcode, editFood, importSharedMeal
        /// Analyzing and Review Food share one identity so a fast model
        /// response does not dismiss + re-present the sheet. SwiftUI drops
        /// that swap on slower phones (iPhone 11 / #396).
        var id: String {
            switch self {
            case .analyzing, .analyzingText, .lookingUpBarcode, .foodResult:
                return "foodLog"
            case .editFood, .importSharedMeal:
                return rawValue
            }
        }
    }
    private enum FoodLogPhase: Hashable {
        case analyzing, analyzingText, lookingUpBarcode, result
        var isLoading: Bool { self != .result }
    }
    @State private var activeSheet: ActiveSheet?
    @State private var foodLogPhase: FoodLogPhase = .result
    /// Bumped to drop a delayed log handoff if another destination starts in the 0.4s gap.
    @State private var loggingHandoffGeneration = 0
    #if DEBUG && targetEnvironment(simulator)
    @State private var didOpenScreenshotEditor = false
    private var screenshotEditorEntry: FoodEntry? {
        guard ScreenshotMode.scene == .food else { return nil }
        return foodStore.entries.first { $0.id == ScreenshotMode.yogurtID }
    }
    #endif
    @State private var editingEntry: FoodEntry?
    @State private var pendingDiaryDeletion: DiaryDeletion?

    private enum DiaryDeletion {
        case food(FoodEntry), water(WaterEntry), fasting(FastingSession)

        var title: String {
            switch self {
            case .food: return String(localized: "Delete Food Log?")
            case .water: return String(localized: "Delete Water Log?")
            case .fasting: return String(localized: "Delete Fasting Log?")
            }
        }

        var message: String {
            switch self {
            case .food: return String(localized: "This removes the food from your diary. Saved favorites are kept.")
            case .water: return String(localized: "This removes the water entry from your diary.")
            case .fasting: return String(localized: "This removes the completed fast from your diary.")
            }
        }
    }
    @State private var selectedFoodIDs: Set<UUID> = []
    private var isDiaryDeletionPresented: Binding<Bool> {
        Binding<Bool>(
            get: { pendingDiaryDeletion != nil },
            set: { presented in
                if !presented { pendingDiaryDeletion = nil }
            }
        )
    }

    private func confirmDiaryDeletion(_ target: DiaryDeletion) {
        switch target {
        case .food(let entry): foodStore.deleteEntry(entry)
        case .water(let entry): waterStore.delete(id: entry.id)
        case .fasting(let session):
            fastingStore.delete(id: session.id)
            refreshFastingGoalNotification()
        }
        pendingDiaryDeletion = nil
    }

    private var isFoodSelectionMode: Bool { !selectedFoodIDs.isEmpty }
    private var foodSelectionSummary: some View {
        HStack(spacing: 8) {
            Button {
                selectedFoodIDs.removeAll()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .accessibilityLabel("Cancel selection")

            Text("\(selectedFoodIDs.count) selected")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .fixedSize(horizontal: true, vertical: false)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var combineFoodButton: some View {
        Button {
            let ids = selectedFoodIDs
            if let combined = foodStore.combineIntoMeal(ids: ids) {
                selectedFoodIDs.removeAll()
                editingEntry = combined
                activeSheet = .editFood
            } else {
                selectedFoodIDs.removeAll()
                errorMessage = "Can't combine foods while fasting is active."
                showError = true
            }
        } label: {
            Text("Combine")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .fixedSize()
                .padding(.horizontal, 16)
                .frame(minHeight: 44)
                .foregroundStyle(AppColors.calorie.opacity(selectedFoodIDs.count < 2 ? 0.45 : 1))
                .background(AppColors.calorie.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.plain)
        .disabled(selectedFoodIDs.count < 2)
        .accessibilityLabel("Combine into Meal")
    }

    @State private var pendingSharedMeals: [FoodEntry] = []

    @State private var currentFoodResult: GeminiService.FoodAnalysis?
    @State private var currentImage: UIImage?
    @State private var currentImages: [UIImage] = []
    @State private var currentEmoji: String?
    @State private var currentFoodSource: FoodSource = .snapFood
    /// The review shows a barcode's saved nutrition label (#485).
    @State private var currentFoodResultUsesSavedLabel = false
    /// The review re-logs an entry that already holds one portion of a split
    /// recipe, so it hides "Servings in recipe" (#458).
    @State private var currentFoodResultIsLoggedPortion = false
    @State private var showNutritionDetail = false
    @State private var showCustomWaterLog = false
    @State private var showFastingStart = false
    @State private var editingFastingSession: FastingSession?
    @State private var showFastingQuickActionDisabled = false
    @State private var showFoodLoggingBlocked = false
    @State private var hasPresentedFoodDestination = false
    @State private var didPrewarmFoodDestinations = false
    // Bumped each time the app is opened (cold launch = 1, then +1 on every
    // return from background). Drives the gauge + macro "fill from zero" reveal.
    // Not bumped on tab switches or data edits, so it only plays on app open.
    @State private var launchFillEpoch = 1
    @State private var wasBackgrounded = false
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(FoodLogSortOrder.storageKey) private var foodLogSortOrderRaw = FoodLogSortOrder.defaultOrder.rawValue
    @AppStorage(HomeTopNutrient.storageKey) private var homeTopNutrientsRaw = HomeTopNutrient.storageValue(for: HomeTopNutrient.defaultSelection)
    @AppStorage(OptionalNutrientGoals.storageKey) private var optionalNutrientGoalsData = Data()
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(WaterQuickAddPresets.key) private var waterQuickAddPresetsRaw = ""
    @AppStorage(FastingSettings.enabledKey) private var fastingTrackingEnabled = false
    @AppStorage(FastingSettings.defaultGoalMinutesKey) private var fastingDefaultGoalMinutes = FastingSettings.defaultGoalMinutes
    @AppStorage(FastingSettings.notificationEnabledKey) private var fastingGoalNotificationEnabled = true
    /// Observed so + menu edits in Settings refresh Home right away.
    @AppStorage(AddMenuConfig.storageKey) private var addMenuConfigData: Data?
    @AppStorage(HomeFoodShortcuts.storageKey) private var shortcutRaw = ""
    @AppStorage("hideVoiceShortcut") private var hideVoiceShortcut = false
    @AppStorage("hideBarcodePhoto") private var hideBarcodePhoto = false
    @AppStorage("notificationsEnabled") private var notificationsEnabled = false
    @Environment(ProfileStore.self) private var profileStore
    @State private var homeBurnLine: String?
    @State private var homeBurnRefreshGeneration = 0

    /// Force a body re-evaluation whenever profileStore.profile changes by reading it
    /// at the top of body. SwiftUI's @Observable tracking sometimes misses the access
    /// when the read is buried in a computed property; explicit access guarantees it.
    private var userProfile: UserProfile { profileStore.profile }
    private var calorieGoal: Int { userProfile.effectiveCalories }
    private var proteinGoal: Int { userProfile.effectiveProtein }
    private var carbsGoal: Int { userProfile.effectiveCarbs }
    private var fatGoal: Int { userProfile.effectiveFat }
    private var selectedCalories: Int { foodStore.calories(for: selectedDate) }
    private var isToday: Bool { Calendar.current.isDateInToday(selectedDate) }
    private var foodLogSortOrder: FoodLogSortOrder { FoodLogSortOrder.order(for: foodLogSortOrderRaw) }
    private var homeTopNutrients: [HomeTopNutrient] { HomeTopNutrient.selection(from: homeTopNutrientsRaw) }
    private var displayedHomeNutrients: [HomeTopNutrient] { homeTopNutrients }
    private var optionalNutrientGoals: OptionalNutrientGoals { OptionalNutrientGoals.decoded(from: optionalNutrientGoalsData) }
    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }
    private var waterPillarUnit: String { waterUnit == .fluidOunces ? " fl oz" : "ml" }
    private var logDateForSelectedDay: Date { logDate(on: selectedDate) }

    private var navigationTitle: String {
        if isToday { return "Today" }
        return selectedDate.formatted(.dateTime.weekday(.wide).month(.abbreviated).day())
    }

    @State private var showDiaryCalendar = false

    private var daySwipeGesture: some Gesture {
        DragGesture(minimumDistance: 24)
            .onEnded { finishDaySwipe($0.translation) }
    }

    private func finishDaySwipe(_ translation: CGSize) {
        let dx = translation.width
        guard abs(dx) > 60, abs(dx) > abs(translation.height) * 1.5 else { return }
        changeDay(by: dx < 0 ? 1 : -1)
    }

    /// Step the selected day by `delta` (−1 previous, +1 next), from the swipe gesture. Won't move
    /// past today, and gives a light haptic on a successful change. Animates with the existing
    /// `.animation(.snappy, value: selectedDate)` on the List.
    private func changeDay(by delta: Int) {
        let calendar = Calendar.current
        guard let newDate = calendar.date(byAdding: .day, value: delta, to: selectedDate) else { return }
        if delta > 0 && calendar.startOfDay(for: newDate) > calendar.startOfDay(for: .now) { return }
        AppHaptics.impact(.light)
        selectedDate = newDate
    }

private var dailyStepsTaskKey: String {
        "\(selectedDate.timeIntervalSince1970)-\(healthKitEnabled)"
    }

    private func refreshDailySteps() async {
        guard healthKitEnabled else {
            dailySteps = nil
            return
        }
        let requestedDate = selectedDate
        dailyStepsFetchGeneration += 1
        let generation = dailyStepsFetchGeneration
        guard !Task.isCancelled else { return }
        let steps = await healthKitManager.fetchStepsForDay(requestedDate)
        guard !Task.isCancelled, healthKitEnabled else { return }
        guard generation == dailyStepsFetchGeneration else { return }
        guard Calendar.current.isDate(selectedDate, inSameDayAs: requestedDate) else { return }
        dailySteps = steps
    }

    private var homeBurnRefreshToken: String {
        let profileBmr = Int(userProfile.bmr.rounded())
        return "\(healthKitEnabled)-\(selectedDate.timeIntervalSince1970)-\(selectedCalories)-\(profileBmr)-\(homeBurnRefreshGeneration)-\(energyUnit.rawValue)"
    }

    private func formattedHomeBurnLine(from balance: DailyCalorieBalance) -> String {
        let burned = energyUnit.number(kcal: balance.burnedCalories)
        let difference = energyUnit.number(kcal: balance.differenceCalories)
        switch balance.direction {
        case .deficit:
            return String(
                format: String(localized: "%@ burned · %@ deficit"),
                burned,
                difference
            )
        case .surplus:
            return String(
                format: String(localized: "%@ burned · %@ surplus"),
                burned,
                difference
            )
        case .balanced:
            return String(format: String(localized: "%@ burned · balanced"), burned)
        }
    }

    private func refreshHomeBurnLine() async {
        let requestDate = selectedDate
        let requestCalories = selectedCalories
        let requestBmr = Int(userProfile.bmr.rounded())
        let requestHealthEnabled = healthKitEnabled

        func inputsStillMatch() -> Bool {
            healthKitEnabled == requestHealthEnabled
                && Calendar.current.isDate(selectedDate, inSameDayAs: requestDate)
                && selectedCalories == requestCalories
                && Int(userProfile.bmr.rounded()) == requestBmr
        }

        guard requestHealthEnabled else {
            homeBurnLine = nil
            return
        }
        guard let energy = await healthKitManager.readEnergyForDay(requestDate) else {
            guard !Task.isCancelled, inputsStillMatch() else { return }
            homeBurnLine = nil
            return
        }
        guard !Task.isCancelled, inputsStillMatch() else { return }
        guard let burned = DailySummaryPolicy.resolveBurnedCalories(
            measuredTotalCalories: energy.totalCalories,
            externalActiveCalories: energy.activeCalories,
            profileBmrCalories: requestBmr
        ) else {
            guard inputsStillMatch() else { return }
            homeBurnLine = nil
            return
        }
        guard inputsStillMatch() else { return }
        let balance = DailySummaryPolicy.balance(
            eatenCalories: requestCalories,
            burnedCalories: burned
        )
        homeBurnLine = formattedHomeBurnLine(from: balance)
    }

    private func logDate(on day: Date, now: Date = .now) -> Date {
        let calendar = Calendar.current
        if calendar.isDateInToday(day) { return now }

        let dayComponents = calendar.dateComponents([.year, .month, .day], from: day)
        let timeComponents = calendar.dateComponents([.hour, .minute, .second, .nanosecond], from: now)
        var components = DateComponents()
        components.year = dayComponents.year
        components.month = dayComponents.month
        components.day = dayComponents.day
        components.hour = timeComponents.hour
        components.minute = timeComponents.minute
        components.second = timeComponents.second
        components.nanosecond = timeComponents.nanosecond
        return calendar.date(from: components) ?? day
    }

    /// ScreenshotMode's nutrition scene: the View More sheet, once Home has loaded.
    private func openScreenshotNutritionIfRequested() async {
        #if DEBUG && targetEnvironment(simulator)
        guard ScreenshotMode.scene == .nutrition else { return }
        try? await Task.sleep(for: .seconds(1.2))
        showNutritionDetail = true
        #endif
    }

    private func logWater(_ milliliters: Int) {
        _ = waterStore.add(milliliters: milliliters, on: logDateForSelectedDay)
        AppHaptics.impact(.light)
    }

    private func refreshFastingGoalNotification() {
        notificationManager.scheduleFastingGoal(
            enabled: notificationsEnabled && fastingTrackingEnabled && fastingGoalNotificationEnabled,
            session: fastingStore.activeSession
        )
    }

    private func startFast(goalMinutes: Int) {
        guard fastingStore.start(goalMinutes: goalMinutes) != nil else { return }
        refreshFastingGoalNotification()
        AppHaptics.impact(.medium)
    }

    @discardableResult
    private func endFast() -> Bool {
        guard fastingStore.endActive() != nil else { return false }
        notificationManager.cancelFastingGoal()
        AppHaptics.impact(.medium)
        return true
    }

    @discardableResult
    private func canBeginFoodLogging() -> Bool {
        guard fastingStore.activeSession == nil else {
            showFoodLoggingBlocked = true
            return false
        }
        return true
    }

    /// Lets the native menu finish its selection before presenting the chosen destination.
    /// The first presentation skips animation so cold setup cannot stretch the handoff;
    /// later selections retain the short transition that already feels responsive.
    private func presentFoodDestination(_ updates: @escaping () -> Void) {
        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        let shouldAnimate = hasPresentedFoodDestination
        hasPresentedFoodDestination = true

        DispatchQueue.main.async {
            var transaction = Transaction(animation: shouldAnimate ? .easeOut(duration: 0.16) : nil)
            transaction.disablesAnimations = !shouldAnimate
            withTransaction(transaction) {
                updates()
            }
        }
    }

    /// Loads the native menu and media authorization code paths while Home is idle.
    /// Reading authorization status never prompts the user or starts camera/microphone capture.
    private func prewarmFoodDestinations() {
        guard !didPrewarmFoodDestinations else { return }
        didPrewarmFoodDestinations = true

        let placeholderAction = UIAction(title: "") { _ in }
        let placeholderSubmenu = UIMenu(title: "", children: [placeholderAction])
        _ = UIMenu(title: "", children: [placeholderSubmenu])

        Task.detached(priority: .utility) {
            _ = PHPhotoLibrary.authorizationStatus(for: .readWrite)
            _ = AVCaptureDevice.authorizationStatus(for: .video)
            _ = SFSpeechRecognizer.authorizationStatus()
        }
    }

    @ViewBuilder
    private var waterQuickMenuItems: some View {
        Button {
            presentFoodDestination {
                showCustomWaterLog = true
            }
        } label: {
            Label("Custom", systemImage: "slider.horizontal.3")
        }
        // Largest first, as the fixed 3/2/1 glass presets were.
        let presets = WaterQuickAddPresets.decode(waterQuickAddPresetsRaw).reversed()
        ForEach(Array(presets.enumerated()), id: \.offset) { _, milliliters in
            Button {
                logWater(milliliters)
            } label: {
                Label(waterUnit.formatted(milliliters: milliliters), systemImage: "drop.fill")
            }
        }
    }

    /// The diary scrolls behind these floating controls and can scroll fully above them.
    private var homeActionBar: some View {
        VStack(alignment: .trailing, spacing: 12) {
            // The live session uses its own floating controls.
            if !voiceAssistant.isActive, !hideVoiceShortcut {
                VoiceAssistantHomeButton(controller: voiceAssistant)
            }
            HStack(spacing: 10) {
                if fastingStore.activeSession == nil {
                    ForEach(HomeFoodShortcuts(stored: shortcutRaw).methods.compactMap { $0 }) { method in
                        Button {
                            presentFoodDestination { performFoodLogMethod(method) }
                        } label: {
                            Image(systemName: method.systemImageName)
                                .frame(width: 48, height: 48)
                                .foregroundStyle(.white)
                                .background(AppColors.calorie, in: Circle())
                        }
                        .accessibilityLabel(method.title)
                    }
                }
                homeAddMenu
            }
        }
        .padding(24)
    }

    private var homeAddMenu: some View {
        Menu {
            if fastingTrackingEnabled {
                Section {
                    if fastingStore.activeSession != nil {
                        Menu {
                            Button {
                                endFast()
                            } label: {
                                Label("End Fast", systemImage: "stop.fill")
                            }
                            Button(role: .destructive) {
                                fastingStore.cancelActive()
                                notificationManager.cancelFastingGoal()
                            } label: {
                                Label("Cancel Fast", systemImage: "trash")
                            }
                        } label: {
                            Label("Fasting", systemImage: "timer")
                        }
                    } else {
                        Button {
                            presentFoodDestination {
                                showFastingStart = true
                            }
                        } label: {
                            Label("Start Fast", systemImage: "timer")
                        }
                    }
                }
            }
            if waterTrackingEnabled {
                Section {
                    Menu {
                        waterQuickMenuItems
                    } label: {
                        Label("Water", systemImage: "drop.fill")
                    }
                }
            }
            if fastingStore.activeSession == nil {
                configuredFoodAddMenuContent
            }
        } label: {
            Image(systemName: "plus")
                .font(.system(size: 26, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 60, height: 60)
                .background(AppColors.calorie, in: Circle())
        }
        .menuOrder(.fixed)
        .accessibilityIdentifier("home.add")
        .popover(isPresented: $showTextPopover) {
            TextFoodInputView(
                draft: $textEntryDraft,
                onCancel: {
                    showTextPopover = false
                },
                onSubmit: { description in
                    showTextPopover = false
                    textEntryDraft = ""
                    currentImage = nil
                    currentImages = []
                    currentEmoji = nil
                    currentFoodSource = .textInput
                    afterLoggingPresentationDismisses {
                        startTextAnalysis(description)
                    }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
        .popover(isPresented: $showVoicePopover) {
            VoiceInputView(
                onCancel: {
                    showVoicePopover = false
                },
                onSubmit: { description in
                    showVoicePopover = false
                    currentImage = nil
                    currentImages = []
                    currentEmoji = nil
                    currentFoodSource = .textInput
                    afterLoggingPresentationDismisses {
                        startTextAnalysis(description)
                    }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
        .popover(isPresented: $showManualPopover) {
            ManualEntryView(
                logDate: logDateForSelectedDay,
                onCancel: { showManualPopover = false },
                onSave: { entry in
                    showManualPopover = false
                    if !foodStore.addEntry(entry) { showFoodLoggingBlocked = true }
                }
            )
            .presentationCompactAdaptation(.popover)
        }
    }

    var body: some View {
        homeContent
            .alert(Text("replaceDraft", tableName: "LabelDraft"), isPresented: $confirmLabelReplacement) {
                Button(role: .destructive) {
                    startLabelCapture(barcode: pendingLabelBarcode)
                    pendingLabelBarcode = nil
                } label: { Text("discardDraft", tableName: "LabelDraft") }
                Button("Cancel", role: .cancel) { pendingLabelBarcode = nil }
            }
            .alert(pendingDiaryDeletion?.title ?? "Delete Entry?", isPresented: isDiaryDeletionPresented, presenting: pendingDiaryDeletion) { target in
                Button("Cancel", role: .cancel) { pendingDiaryDeletion = nil }
                Button("Delete", role: .destructive) {
                    confirmDiaryDeletion(target)
                }
            } message: { target in
                Text(target.message)
            }
            .background {
                // The compact assistant floats where the orb button sits, above the tab bar.
                GeometryReader { proxy in
                    Color.clear
                        .onAppear { assistantNavigator.contentBottomInset = proxy.safeAreaInsets.bottom }
                        .onChange(of: proxy.safeAreaInsets.bottom) { _, inset in
                            assistantNavigator.contentBottomInset = inset
                        }
                }
            }
            .onChange(of: selectedDate) { _, _ in
                selectedFoodIDs.removeAll()
            }
            #if DEBUG && targetEnvironment(simulator)
            .onChange(of: screenshotEditorEntry?.id, initial: true) { _, _ in
                guard !didOpenScreenshotEditor, let entry = screenshotEditorEntry else { return }
                didOpenScreenshotEditor = true
                editingEntry = entry
                activeSheet = .editFood
            }
            #endif
            .onChange(of: assistantNavigator.diaryDateRequest?.id) { _, _ in
                handleAssistantRequests()
            }
            .onChange(of: assistantNavigator.foodEntryRequest?.id) { _, _ in
                handleAssistantRequests()
            }
            .onAppear {
                handleAssistantRequests()
                #if DEBUG
                if FudCameraDemo.takeLaunchOpen() {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { showCamera = true }
                }
                #endif
            }
    }

    /// The voice assistant shows a diary day or opens a logged food for editing.
    private func handleAssistantRequests() {
        if assistantNavigator.takeDiaryDateRequest() != nil {
            selectedFoodIDs.removeAll()
        }
        guard let entryID = assistantNavigator.takeFoodEntryRequest(),
              let entry = foodStore.entries.first(where: { $0.id == entryID }) else { return }
        selectedFoodIDs.removeAll()
        let hadSheet = activeSheet != nil
        activeSheet = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + (hadSheet ? 0.45 : 0.1)) {
            editingEntry = entry
            activeSheet = .editFood
        }
    }

    private var homeContent: some View {
        // Explicit observation tracking — reads profileStore.profile at body root
        // so SwiftUI invalidates this view on every profile mutation.
        let _ = profileStore.profile
        @Bindable var navigator = assistantNavigator
        return NavigationStack {
            List {
                // Week energy strip
                Section {
                    Button {
                        showDiaryCalendar = true
                    } label: {
                        Label(navigationTitle, systemImage: "calendar")
                            .font(.subheadline.weight(.semibold))
                    }
                    .accessibilityIdentifier("home.calendar")
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                    .popover(isPresented: $showDiaryCalendar) {
                        DatePicker("Date", selection: $navigator.homeDiaryDate, in: ...Date.now, displayedComponents: .date)
                            .datePickerStyle(.graphical)
                            .frame(width: 320)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.vertical, 8)
                            .onChange(of: selectedDate) { showDiaryCalendar = false }
                            .presentationCompactAdaptation(.popover)
                            .accessibilityIdentifier("home.calendarPopup")
                    }
                    WeekEnergyStrip(
                        selectedDate: $navigator.homeDiaryDate,
                        caloriesForDate: { foodStore.calories(for: $0) },
                        calorieGoal: calorieGoal
                    )
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                }

                // One hit area covers the gauge, steps, nutrients, and the spaces between them.
                Section {
                    VStack(spacing: 12) {
                        CalorieGauge(
                            eaten: selectedCalories,
                            goal: calorieGoal,
                            burnLine: homeBurnLine,
                            launchFillEpoch: launchFillEpoch
                        )
                            .frame(maxWidth: .infinity)
                            .padding(.top, -8)
                            .contentShape(Rectangle())
                            .task(id: homeBurnRefreshToken) {
                                await refreshHomeBurnLine()
                            }

                        if let dailySteps {
                            DailyStepsRow(steps: dailySteps)
                                .accessibilityIdentifier("home.steps")
                        }

                        HStack(alignment: .top, spacing: 4) {
                            ForEach(displayedHomeNutrients) { nutrient in
                                MacroVerticalBar(
                                    label: nutrient.displayName,
                                    current: nutrient.value(from: foodStore, on: selectedDate),
                                    goal: nutrient.goal(for: userProfile, optionalGoals: optionalNutrientGoals),
                                    unit: nutrient.unit,
                                    gradient: nutrient.gradientColors,
                                    launchFillEpoch: launchFillEpoch
                                )
                            }
                            if waterTrackingEnabled {
                                MacroVerticalBar(
                                    label: "Water",
                                    current: waterUnit.displayAmount(
                                        forMilliliters: waterStore.total(on: selectedDate)
                                    ),
                                    goal: waterUnit.displayAmount(forMilliliters: waterDailyGoal),
                                    unit: waterPillarUnit,
                                    gradient: AppColors.calorieGradient,
                                    launchFillEpoch: launchFillEpoch
                                )
                            }
                        }
                        .padding(.vertical, 4)
                        .contentShape(Rectangle())

                        Group {
                            HStack {
                                Spacer()
                                Text("View More")
                                    .font(.system(.subheadline, design: .rounded, weight: .medium))
                                Image(systemName: "chevron.right")
                                    .font(.caption2)
                                Spacer()
                            }
                            .foregroundStyle(AppColors.calorie.opacity(0.6))
                        }
                        .contentShape(Rectangle())
                        .overlay { DiaryNutritionTapTarget { showNutritionDetail = true } }
                        .accessibilityElement(children: .combine)
                        .accessibilityAddTraits(.isButton)
                        .accessibilityAction { showNutritionDetail = true }
                        .accessibilityIdentifier("home.viewMore")
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                    .simultaneousGesture(daySwipeGesture)
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                }

                // Unified diary: water and fasting are grouped by their log/end time,
                // but stay excluded from food calories, macros, sharing and favorites.
                // Tracking preferences control new-entry UI, not persisted history.
                // Keep previously logged water and fasting sessions visible after
                // either tracker is disabled so the diary never appears to lose data.
                let diaryFasts = fastingStore.completed(on: selectedDate)
                    + (isToday ? [fastingStore.activeSession].compactMap { $0 } : [])
                let mealGroups = homeDiaryMealGroups(
                    foodEntries: foodStore.entries(for: selectedDate),
                    waterEntries: waterStore.entries(on: selectedDate),
                    fastingSessions: diaryFasts,
                    order: foodLogSortOrder
                )
                if mealGroups.isEmpty {
                    Section(isToday ? "Today's Diary" : "Diary") {
                        Text("No diary entries")
                            .foregroundStyle(.secondary)
                            .listRowBackground(AppColors.appCard)
                    }
                } else {
                    ForEach(mealGroups) { group in
                        Section {
                            ForEach(group.items) { item in
                                Group {
                                    switch item {
                                    case .food(let entry):
                                        HStack(spacing: 12) {
                                            if isFoodSelectionMode {
                                                Image(systemName: selectedFoodIDs.contains(entry.id) ? "checkmark.circle.fill" : "circle")
                                                    .font(.title2)
                                                    .foregroundStyle(selectedFoodIDs.contains(entry.id) ? AppColors.calorie : .secondary)
                                            }
                                            FoodRow(entry: entry)
                                        }
                                        .contentShape(Rectangle())
                                        .onTapGesture {
                                            if isFoodSelectionMode {
                                                if selectedFoodIDs.contains(entry.id) {
                                                    selectedFoodIDs.remove(entry.id)
                                                } else {
                                                    selectedFoodIDs.insert(entry.id)
                                                }
                                            } else {
                                                editingEntry = entry
                                                activeSheet = .editFood
                                            }
                                        }
                                        .onLongPressGesture {
                                            selectedFoodIDs.insert(entry.id)
                                        }
                                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                            if !isFoodSelectionMode {
                                                Button {
                                                    pendingDiaryDeletion = .food(entry)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                                Button {
                                                    foodStore.toggleFavorite(entry)
                                                } label: {
                                                    Label(foodStore.isFavorite(entry) ? "Unfavorite" : "Favorite", systemImage: foodStore.isFavorite(entry) ? "heart.slash.fill" : "heart.fill")
                                                }
                                                .tint(AppColors.calorie)
                                            }
                                        }
                                    case .water(let entry):
                                        WaterLogRow(entry: entry, unit: waterUnit)
                                            .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                                Button {
                                                    pendingDiaryDeletion = .water(entry)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                            }
                                    case .fasting(let session):
                                        Button {
                                            editingFastingSession = session
                                        } label: {
                                            if session.isActive {
                                                ActiveFastingRow(session: session)
                                            } else {
                                                CompletedFastingRow(session: session)
                                            }
                                        }
                                        .buttonStyle(.plain)
                                        .swipeActions(edge: .trailing, allowsFullSwipe: !session.isActive) {
                                            if session.isActive {
                                                Button {
                                                    endFast()
                                                } label: {
                                                    Label("End Fast", systemImage: "stop.fill")
                                                }
                                                .tint(AppColors.calorie)
                                                Button(role: .destructive) {
                                                    fastingStore.cancelActive()
                                                    notificationManager.cancelFastingGoal()
                                                } label: {
                                                    Label("Cancel Fast", systemImage: "trash.fill")
                                                }
                                            } else {
                                                Button {
                                                    pendingDiaryDeletion = .fasting(session)
                                                } label: {
                                                    Label("Delete", systemImage: "trash.fill")
                                                }
                                                .tint(.red)
                                            }
                                        }
                                    }
                                }
                                .listRowBackground(AppColors.appCard)
                            }
                        } header: {
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(alignment: .center) {
                                    Label(group.meal.displayName, systemImage: group.meal.icon)
                                        .accessibilityIdentifier("home.meal.title")
                                    if group.id == mealGroups.first?.id {
                                        Menu {
                                            Picker("Food Log Order", selection: $foodLogSortOrderRaw) {
                                                ForEach(FoodLogSortOrder.allCases) { order in
                                                    Text(order.displayName).tag(order.rawValue)
                                                }
                                            }
                                        } label: {
                                            HStack(spacing: 6) {
                                                Image(systemName: "arrow.up.arrow.down")
                                                    .font(.system(.caption2, design: .rounded, weight: .semibold))
                                                Text("Sort")
                                                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                            }
                                        }
                                        .tint(AppColors.calorie)
                                        .textCase(nil)
                                        .padding(.leading, 8)
                                    }
                                    if !group.foodEntries.isEmpty {
                                        Button {
                                            MealShare.presentShareSheet(for: group.foodEntries)
                                        } label: {
                                            Image(systemName: "square.and.arrow.up")
                                                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                                .foregroundStyle(AppColors.calorie)
                                        }
                                        .buttonStyle(.plain)
                                        .padding(.leading, 8)
                                        .textCase(nil)
                                    }
                                    Spacer(minLength: 0)
                                }
                                if !group.foodEntries.isEmpty {
                                    // Keep food totals on the leading side, clear of the floating controls.
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(energyUnit.format(kcal: group.totalCalories))
                                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                            .foregroundStyle(AppColors.calorie)
                                            .accessibilityIdentifier("home.meal.calories")
                                        Text("\(Int(group.totalProtein.rounded()))P · \(Int(group.totalCarbs.rounded()))C · \(Int(group.totalFat.rounded()))F")
                                            .font(.system(.caption2, design: .rounded, weight: .medium))
                                            .foregroundStyle(.secondary)
                                            .accessibilityIdentifier("home.meal.macros")
                                    }
                                    .fixedSize(horizontal: false, vertical: true)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.trailing, isFoodSelectionMode ? 0 : 72)
                                    .textCase(nil)
                                }
                            }
                        }
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .readableWidth()
            .background(AppColors.appBackground)
            .animation(.snappy, value: selectedDate)
            .task(id: dailyStepsTaskKey) {
                await refreshDailySteps()
            }
            .contentMargins(.bottom, isFoodSelectionMode ? 8 : (voiceAssistant.isActive || hideVoiceShortcut ? 96 : 168), for: .scrollContent)
            .sensoryFeedback(.selection, trigger: selectedFoodIDs) { _, selection in
                !selection.isEmpty
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if isFoodSelectionMode {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 12) {
                            foodSelectionSummary
                            combineFoodButton
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            foodSelectionSummary
                            combineFoodButton
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 20))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(AppColors.appBackground)
                }
            }
            .navigationTitle("")
            .navigationBarTitleDisplayMode(.inline)
            .overlay(alignment: .bottomTrailing) {
                if !isFoodSelectionMode {
                    homeActionBar
                }
            }
            .fullScreenCover(isPresented: $showCamera) {
                let title: String? = captureImages.isEmpty ? nil : "Photo \(captureImages.count + 1)"
                let onCancel = {
                    if !captureImages.isEmpty {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                            showMultiPhotoCaptureSheet = true
                        }
                    } else {
                        labelScanBarcode.clear()
                    }
                }
                // The Fud AI camera: AR portion mode measures the table in the
                // background when it is on and ARKit runs, for the analysis prompt.
                // Barcode is offered only for a new meal, not a second photo or a label scan.
                let offersBarcode = captureImages.isEmpty && labelScanBarcode.barcode == nil
                FudCameraView(
                    image: $capturedImage,
                    title: title,
                    onCancel: onCancel,
                    offersAR: !foodCameraARFailed,
                    offersTip: true,
                    onBarcode: offersBarcode ? { barcode in
                        showCamera = false
                        afterLoggingPresentationDismisses {
                            startBarcodeLookup(barcode)
                        }
                    } : nil,
                    onARFailed: { foodCameraARFailed = true }
                )
                .ignoresSafeArea()
            }
            .fullScreenCover(isPresented: $showBarcodeScanner) {
                BarcodeScannerView(
                    onScan: { barcode in
                        showBarcodeScanner = false
                        afterLoggingPresentationDismisses {
                            startBarcodeLookup(barcode)
                        }
                    },
                    onCancel: {
                        showBarcodeScanner = false
                    }
                )
                .ignoresSafeArea()
            }
            .onChange(of: captureImages) { _, images in
                FoodCaptureArchive.save(images)
            }
            // Hosted AI's limit follows the plan, and RevenueCat can answer after capture
            // started (just after launch) or the plan can change while the review is open.
            .onChange(of: RevenueCatManager.shared.hasHostedEntitlement) { _, _ in
                refreshMealPhotoLimit()
            }
            .onChange(of: capturedImage) { oldValue, newValue in
                guard let image = newValue else { return }
                capturedImage = nil
                currentEmoji = nil
                refreshMealPhotoLimit()

                if captureImages.isEmpty { draftLabelBarcode = labelScanBarcode.barcode ?? "" }
                captureImages.append(image)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                    showMultiPhotoCaptureSheet = true
                }
            }
            .sheet(isPresented: $showMultiPhotoCaptureSheet, onDismiss: {
                // Removing the last photo or swiping the sheet down leaves the
                // label scan, so its barcode must not reach a later photo log (#485).
                labelScanBarcode.captureSheetDismissed()
            }) {
                MultiPhotoCaptureSheet(
                    images: $captureImages,
                    isImportingPhotos: isImportingPhotos,
                    photoLimit: mealPhotoLimit,
                    photoLimitIsHosted: mealPhotoLimitIsHosted,
                    selectedPhotoItems: $selectedPhotoItems,
                    description: $contextDescription,
                    onAddPhoto: {
                        guard captureImages.count < mealPhotoLimit else { return }
                        labelScanBarcode.keepForAnotherPhoto()
                        showMultiPhotoCaptureSheet = false
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            showCamera = true
                        }
                    },
                    onRemove: { index in
                        guard captureImages.indices.contains(index) else { return }
                        captureImages.remove(at: index)
                        if captureImages.isEmpty {
                            contextDescription = ""
                            draftLabelBarcode = ""
                            showMultiPhotoCaptureSheet = false
                        }
                    },
                    onAnalyze: { progressiveMeal in
                        let images = captureImages
                        let description = cameraMode == .snapFoodWithContext ? contextDescription : nil
                        let transientBarcode = labelScanBarcode.take()
                        let labelBarcode = draftLabelBarcode.isEmpty ? transientBarcode : draftLabelBarcode
                        draftLabelBarcode = ""
                        showMultiPhotoCaptureSheet = false
                        captureImages = []
                        contextDescription = ""
                        currentImages = images
                        currentImage = images.first
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                            startAnalysis(
                                images: images,
                                mode: cameraMode,
                                description: description,
                                progressiveMeal: progressiveMeal,
                                labelBarcode: labelBarcode
                            )
                        }
                    },
                    onCancel: {
                        showMultiPhotoCaptureSheet = false
                        labelScanBarcode.clear()
                    }
                )
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
            }
            .sheet(isPresented: $showContextSheet) {
                ContextDescriptionSheet(
                    image: pendingContextImage,
                    description: $sharedImageNote,
                    onAnalyze: {
                        let desc = sharedImageNote
                        let image = pendingContextImage
                        showContextSheet = false
                        pendingContextImage = nil
                        
                        if let image {
                            // Delay presenting the next sheet until the current one fully dismisses.
                            // This prevents SwiftUI from silently ignoring the new activeSheet presentation.
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                                currentImage = image // Ensure currentImage is set so AnalyzingView/FoodResultView shows the image
                                currentImages = [image]
                                startAnalysis(image: image, mode: .snapFoodWithContext, description: desc)
                            }
                        }
                    },
                    onCancel: {
                        showContextSheet = false
                        pendingContextImage = nil
                        currentImage = nil
                        currentImages = []
                    }
                )
            }
            .sheet(item: $activeSheet) { sheet in
                switch sheet {
                case .analyzing, .analyzingText, .lookingUpBarcode, .foodResult:
                    // Drive content from foodLogPhase, not the captured `sheet`
                    // value — `.sheet(item:)` will not recreate the body when
                    // identity stays `foodLog`.
                    Group {
                    switch foodLogPhase {
                    case .analyzing:
                        AnalyzingView(image: currentImage, progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .analyzingText:
                        AnalyzingView(image: nil, message: String(localized: "Looking up nutrition..."), progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .lookingUpBarcode:
                        AnalyzingView(image: nil, message: String(localized: "Looking up barcode..."), progressTracker: analysisProgressTracker, onCancel: cancelAnalysis)
                    case .result:
                    if let result = currentFoodResult {
                        FoodResultView(
                            images: currentImages,
                            emoji: currentEmoji,
                            source: currentFoodSource,
                            name: result.name,
                            calories: result.calories,
                            protein: result.protein,
                            carbs: result.carbs,
                            fat: result.fat,
                            ingredients: result.ingredients,
                            progressiveMeal: result.progressiveMeal,
                            productMetadata: result.productMetadata,
                            aiAllergens: result.aiAllergens,
                            usesSavedBarcodeLabel: currentFoodResultUsesSavedLabel,
                            allowsRecipeServings: !currentFoodResultIsLoggedPortion,
                            servingSizeGrams: result.servingSizeGrams,
                            sugar: result.sugar,
                            addedSugar: result.addedSugar,
                            fiber: result.fiber,
                            saturatedFat: result.saturatedFat,
                            monounsaturatedFat: result.monounsaturatedFat,
                            polyunsaturatedFat: result.polyunsaturatedFat,
                            cholesterol: result.cholesterol,
                            caffeine: result.caffeine,
                            supplementalNutrients: result.supplementalNutrients,
                            sodium: result.sodium,
                            potassium: result.potassium,
                            transFat: result.transFat,
                            calcium: result.calcium,
                            iron: result.iron,
                            magnesium: result.magnesium,
                            zinc: result.zinc,
                            vitaminA: result.vitaminA,
                            vitaminC: result.vitaminC,
                            vitaminD: result.vitaminD,
                            vitaminB12: result.vitaminB12,
                            vitaminE: result.vitaminE,
                            vitaminK: result.vitaminK,
                            folate: result.folate,
                            omega3: result.omega3,
                            servingUnitOptions: result.servingUnitOptions,
                            selectedServingUnit: result.selectedServingUnit,
                            selectedServingQuantity: result.selectedServingQuantity,
                            servingSizeIsKnown: result.servingSizeIsKnown,
                            logDate: logDateForSelectedDay,
                            profile: userProfile,
                            entriesForDate: { foodStore.entries(for: $0) },
                            weightMetric: weightUnitRaw == "kg",
                            onLog: { entry in
                                if !foodStore.addEntry(entry) { showFoodLoggingBlocked = true }
                            }
                        )
                    }
                    }
                    }
                    .id(foodLogPhase)
                case .editFood:
                    if let editingEntry {
                        EditFoodEntryView(entry: editingEntry)
                    }
                case .importSharedMeal:
                    ImportSharedMealView(meals: pendingSharedMeals) { meals in
                        let logDate = logDateForSelectedDay
                        for meal in meals {
                            if !foodStore.addEntry(meal.duplicatedForLogging(at: logDate, mealType: meal.mealType)) {
                                showFoodLoggingBlocked = true
                                break
                            }
                        }
                        activeSheet = nil
                    } onCancel: {
                        activeSheet = nil
                    }
                }
            }
            .sheet(item: $savedMealsMode, content: { mode in
                RecentsView(mode: mode, logDate: logDateForSelectedDay, onReview: { entry in
                    afterLoggingPresentationDismisses {
                        labelScanBarcode.clear()
                        currentImages = entry.parentImageData.compactMap(UIImage.init(data:))
                        currentImage = currentImages.first
                        currentEmoji = entry.emoji
                        currentFoodSource = entry.source
                        currentFoodResult = entry.reviewAnalysis
                        currentFoodResultUsesSavedLabel = false
                        currentFoodResultIsLoggedPortion = RecipeServings.isLoggedPortion(options: entry.servingUnitOptions)
                        foodLogPhase = .result
                        activeSheet = .foodResult
                    }
                })
            })
            .sheet(isPresented: $showCopyFromDaySheet) {
                CopyFromDaySheet(targetDate: selectedDate)
            }
            .sheet(isPresented: $showFastingStart) {
                FastingStartSheet(defaultGoalMinutes: fastingDefaultGoalMinutes) { goalMinutes in
                    startFast(goalMinutes: goalMinutes)
                }
            }
            .sheet(item: $editingFastingSession) { session in
                FastingSessionEditorView(
                    session: session,
                    onSave: { updated in
                        let saved = fastingStore.update(updated)
                        if saved { refreshFastingGoalNotification() }
                        return saved
                    },
                    onEndNow: { updated in
                        guard fastingStore.update(updated) else { return false }
                        return endFast()
                    },
                    onDelete: { removed in
                        fastingStore.delete(id: removed.id)
                        refreshFastingGoalNotification()
                    }
                )
            }
            .sheet(isPresented: $showSiriPhrases) {
                NavigationStack {
                    SiriPhrasesSettingsView()
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Done") {
                                    showSiriPhrases = false
                                }
                            }
                        }
                }
            }
            .interactiveDismissDisabled(foodLogPhase.isLoading && (
                activeSheet == .analyzing || activeSheet == .analyzingText || activeSheet == .lookingUpBarcode
            ))
            .photosPicker(
                isPresented: $showPhotoPicker,
                selection: $selectedPhotoItems,
                maxSelectionCount: mealPhotoLimit,
                selectionBehavior: .ordered,
                matching: .images
            )
            .onChange(of: selectedPhotoItems) { oldValue, newValue in
                guard !newValue.isEmpty else { return }
                selectedPhotoItems = []
                // Keep every photo the user picked: both pickers already stopped at the limit
                // they opened with, read when capture started (#801). Reading it again here
                // could drop picked photos if AI Access had changed in the meantime.
                Task {
                    var imported: [UIImage] = []
                    for item in newValue {
                        if let data = try? await item.loadTransferable(type: Data.self),
                           let image = UIImage(data: data) {
                            imported.append(image)
                        }
                    }
                    if !imported.isEmpty {
                        captureImages += imported
                        currentImage = captureImages.first
                        currentImages = captureImages
                        currentEmoji = nil
                        currentFoodSource = .snapFood
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                            showMultiPhotoCaptureSheet = true
                        }
                    }
                }
            }
            .alert("Error", isPresented: $showError) {
                Button("Retry") { retryLastRequest() }
                Button("Cancel", role: .cancel) { retryRequest = nil }
            } message: {
                Text(errorMessage)
            }
            .sheet(isPresented: $showHostedQuotaPaywall) {
                HostedQuotaSoftPaywall(
                    onBuyCreditsOrUpgrade: {
                        if RevenueCatManager.shared.hasHostedEntitlement {
                            showHostedCredits = true
                        } else {
                            showHostedPaywall = true
                        }
                    },
                    onSwitchBYOK: {}
                )
            }
            .sheet(isPresented: $showHostedPaywall) {
                HostedPaywallView()
            }
            .sheet(isPresented: $showHostedCredits) {
                HostedCreditsSheet()
            }
            .alert("Food logging paused", isPresented: $showFoodLoggingBlocked) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("End or cancel your active fast before logging food.")
            }
            .alert("Fasting Tracking off", isPresented: $showFastingQuickActionDisabled) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Enable Fasting Tracking in Settings to use this shortcut.")
            }
            .sheet(isPresented: $showNutritionDetail) {
                NutritionDetailView(date: selectedDate, homeTopNutrientsRaw: $homeTopNutrientsRaw)
            }
            .task { await openScreenshotNutritionIfRequested() }
            .sheet(isPresented: $showCustomWaterLog) {
                WaterCustomAmountSheet(unit: waterUnit, onAdd: logWater)
            }
            .onOpenURL { url in
                if url.scheme == "fudai", url.host == "import-share-image" {
                    checkAndConsumeSharedImage()
                } else if MealShare.handles(url) {
                    // Shared meal — custom scheme or https Universal Link (issue #107).
                    // Universal Links open the app directly (no browser). Confirm before adding.
                    guard canBeginFoodLogging() else { return }
                    guard let meals = MealShare.meals(from: url) else { return }
                    activeSheet = nil
                    pendingSharedMeals = meals
                    makeWayForImport()
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                        makeWayForImport()
                        activeSheet = .importSharedMeal
                    }
                }
            }
            .onAppear {
                checkAndConsumeSharedImage()
                prewarmFoodDestinations()
            }
            .task(id: quickActionRequest?.id) {
                presentQuickActionIfPossible()
            }
            .task(id: foodLogMethodRequest?.id) {
                presentFoodLogMethodIfPossible()
            }
            .onChange(of: activeSheet) { oldValue, newValue in
                if oldValue != nil && newValue == nil {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        presentQuickActionIfPossible()
                        presentFoodLogMethodIfPossible()
                    }
                } else {
                    presentQuickActionIfPossible()
                    presentFoodLogMethodIfPossible()
                }
            }
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase == .active {
                    checkAndConsumeSharedImage()
                    Task { await refreshDailySteps() }
                    // Returned to the foreground -> replay the fill-from-zero reveal.
                    // Gated on wasBackgrounded so transient .inactive blips (control
                    // center, app switcher) don't retrigger it.
                    if wasBackgrounded {
                        launchFillEpoch += 1
                        wasBackgrounded = false
                    }
                    homeBurnRefreshGeneration += 1
                } else if newPhase == .background {
                    wasBackgrounded = true
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertScanLabel)) { notification in
                retryRequest = nil
                openCameraForNutritionLabel(barcode: notification.object as? String)
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertRetry)) { _ in
                retryLastRequest()
            }
            .onReceive(NotificationCenter.default.publisher(for: .fudBarcodeAlertCancel)) { _ in
                retryRequest = nil
            }
        }
    }

    @MainActor
    private func presentQuickActionIfPossible() {
        guard let request = quickActionRequest, activeSheet == nil else { return }

        let hadOpenDestination = showCamera || showBarcodeScanner || showPhotoPicker
            || showVoicePopover || showTextPopover || showManualPopover
            || savedMealsMode != nil || showContextSheet || showMultiPhotoCaptureSheet
            || showFastingStart || editingFastingSession != nil

        showCamera = false
        showBarcodeScanner = false
        showPhotoPicker = false
        showVoicePopover = false
        showTextPopover = false
        showManualPopover = false
        savedMealsMode = nil
        showContextSheet = false
        showMultiPhotoCaptureSheet = false
        showCopyFromDaySheet = false
        showNutritionDetail = false
        showCustomWaterLog = false
        showError = false
        showFastingStart = false
        editingFastingSession = nil
        selectedDate = .now

        if request.action == .fasting {
            onQuickActionHandled(request.id)
            let launchFasting: @MainActor @Sendable () -> Void = {
                if !fastingTrackingEnabled {
                    showFastingQuickActionDisabled = true
                } else if let active = fastingStore.activeSession {
                    editingFastingSession = active
                } else {
                    showFastingStart = true
                }
            }
            if hadOpenDestination {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launchFasting)
            } else {
                launchFasting()
            }
            return
        }

        guard fastingStore.activeSession == nil else {
            onQuickActionHandled(request.id)
            showFoodLoggingBlocked = true
            return
        }

        onQuickActionHandled(request.id)
        let launch: @MainActor @Sendable () -> Void = {
            presentFoodDestination {
                switch request.action {
                case .camera: performFoodLogMethod(.camera)
                case .photos: performFoodLogMethod(.photos)
                case .voice:
                    showVoicePopover = true
                case .text:
                    showTextPopover = true
                case .barcode:
                    showBarcodeScanner = true
                case .favorites:
                    savedMealsMode = .favorites
                case .frequent:
                    savedMealsMode = .frequent
                case .recent:
                    savedMealsMode = .recent
                case .manual:
                    showManualPopover = true
                case .fasting:
                    break
                }
            }
        }

        if hadOpenDestination {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launch)
        } else {
            launch()
        }
    }

    @MainActor
    private func presentFoodLogMethodIfPossible() {
        guard let request = foodLogMethodRequest, activeSheet == nil else { return }

        let hadOpenDestination = showCamera || showBarcodeScanner || showPhotoPicker
            || showVoicePopover || showTextPopover || showManualPopover
            || savedMealsMode != nil || showContextSheet || showMultiPhotoCaptureSheet
            || showCopyFromDaySheet || showFastingStart || editingFastingSession != nil

        showCamera = false
        showBarcodeScanner = false
        showPhotoPicker = false
        showVoicePopover = false
        showTextPopover = false
        showManualPopover = false
        savedMealsMode = nil
        showContextSheet = false
        showMultiPhotoCaptureSheet = false
        showCopyFromDaySheet = false
        showNutritionDetail = false
        showCustomWaterLog = false
        showError = false
        showFastingStart = false
        editingFastingSession = nil
        selectedDate = .now

        guard fastingStore.activeSession == nil else {
            onFoodLogMethodHandled(request.id)
            showFoodLoggingBlocked = true
            return
        }

        onFoodLogMethodHandled(request.id)
        let launch: @MainActor @Sendable () -> Void = {
            presentFoodDestination {
                performFoodLogMethod(request.method)
            }
        }

        if hadOpenDestination {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35, execute: launch)
        } else {
            launch()
        }
    }
    
    private func checkAndConsumeSharedImage() {
        guard ShareImportManager.hasSharedImage() else { return }
        guard canBeginFoodLogging() else { return }
        guard let image = ShareImportManager.consumeSharedImage() else { return }
        
        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        // Force dismiss any currently open sheets to prevent SwiftUI from swallowing the new presentation
        activeSheet = nil
        
        currentImage = image
        currentImages = [image]
        currentEmoji = nil
        currentFoodSource = .snapFood
        makeWayForImport()

        // A slight delay ensures the view hierarchy is clear before presenting
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
            makeWayForImport()
            pendingContextImage = image
            sharedImageNote = ""
            showContextSheet = true
        }
    }

    /// A shared photo or meal is about to open its own sheet, so a one-time
    /// introduction must not be on screen, or arrive, in its place. Asked twice:
    /// at once, to clear one already showing, and again just before the sheet, in
    /// case this ran before the app was listening on a cold launch.
    private func makeWayForImport() {
        NotificationCenter.default.post(name: .deferShortcutIntro, object: nil)
    }

    private func startAnalysis(image: UIImage, mode: CameraMode, description: String? = nil) {
        startAnalysis(images: [image], mode: mode, description: description, progressiveMeal: false)
    }

    private func startAnalysis(
        images: [UIImage],
        mode: CameraMode,
        description: String? = nil,
        progressiveMeal: Bool = false,
        labelBarcode: String? = nil
    ) {
        retryRequest = .analysis(
            images: images,
            mode: mode,
            description: description,
            progressiveMeal: progressiveMeal,
            labelBarcode: labelBarcode
        )

        analysisTask?.cancel()
        // The progress starts before the sheet appears, so the first frame already
        // shows the stage instead of the old text.
        let progress = startAnalysisProgress(kind: .image)
        presentFoodLogLoading(.analyzing)

        analysisTask = Task {
            do {
                switch mode {
                case .snapFood:
                    let result = try await GeminiService.analyzeFood(
                        images: images,
                        progressiveMeal: progressiveMeal,
                        progress: progress.reporter
                    )
                    try Task.checkCancellation()
                    retryRequest = nil
                    finishAnalysisProgress(.complete, runID: progress.runID)
                    presentPhotoAnalysisResult(result, labelBarcode: labelBarcode)

                case .snapFoodWithContext:
                    let result = try await GeminiService.analyzeFood(
                        images: images,
                        description: description,
                        progressiveMeal: progressiveMeal,
                        progress: progress.reporter
                    )
                    try Task.checkCancellation()
                    retryRequest = nil
                    finishAnalysisProgress(.complete, runID: progress.runID)
                    presentPhotoAnalysisResult(result, labelBarcode: labelBarcode)

                }
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                finishAnalysisProgress(.failed, runID: progress.runID)
                presentAnalysisError(error)
            }
        }
    }

    /// Starts tracking an analysis and returns the reporter the analysis layer calls
    /// with its stage changes, plus the id of the run. The reporter only publishes what
    /// really happened, and the id lets a late result of an older run be ignored.
    @MainActor
    private func startAnalysisProgress(kind: AnalysisKind) -> (reporter: AnalysisProgressReporter, runID: Int) {
        let tracker = analysisProgressTracker
        tracker.start(kind: kind)
        return (tracker.reporter(), tracker.runID)
    }

    /// Ends the tracked analysis. A result of an older run is ignored, so a late
    /// answer cannot overwrite the progress of the analysis that runs now.
    ///
    /// The duration of a successful meal analysis is recorded here, not in the service:
    /// this is the time the user actually waited, including prompt and image work. Only
    /// runs that finished on the primary attempt are recorded: a fallback run contains
    /// the failed primary's wait, so its total would inflate the backup model's estimate.
    /// The write is local and cannot throw, so it never delays or changes the result.
    /// Barcode lookups and hosted AI (no provider/model) are skipped.
    @MainActor
    private func finishAnalysisProgress(_ outcome: AnalysisOutcome, runID: Int) {
        let previous = analysisProgressTracker.state
        guard let ended = analysisProgressTracker.finish(outcome, runID: runID) else { return }
        guard previous?.outcome == .running,
              ended.canRecordDuration,
              let provider = ended.provider,
              let model = ended.model else { return }
        AnalysisDurationStore().record(
            provider: provider,
            model: model,
            kind: ended.kind,
            durationMillis: ended.elapsedMilliseconds()
        )
    }

    /// Cancel button on the analyzing sheet. Cancels the task (which also cancels the underlying
    /// URLSession request), dismisses the sheet, and drops the retry request so no error alert follows.
    private func cancelAnalysis() {
        cancelPendingLoggingHandoff()
        labelScanBarcode.clear()
        analysisTask?.cancel()
        analysisTask = nil
        retryRequest = nil
        // The run ends as cancelled. A later error of the cancelled task cannot turn
        // it into a failure, and the next analysis starts a fresh run.
        analysisProgressTracker.cancel()
        if foodLogPhase.isLoading {
            activeSheet = nil
        }
        foodLogPhase = .result
    }

    /// Wait for a popover, full-screen cover, or saved-meals sheet to finish dismissing
    /// before presenting the food-log sheet (Analyzing / Review Food).
    @MainActor
    private func afterLoggingPresentationDismisses(_ action: @escaping () -> Void) {
        loggingHandoffGeneration += 1
        let token = loggingHandoffGeneration
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            guard token == loggingHandoffGeneration else { return }
            action()
        }
    }

    @MainActor
    private func cancelPendingLoggingHandoff() {
        loggingHandoffGeneration += 1
    }

    @MainActor
    private func presentFoodLogLoading(_ phase: FoodLogPhase) {
        currentFoodResult = nil
        currentFoodResultUsesSavedLabel = false
        currentFoodResultIsLoggedPortion = false
        foodLogPhase = phase
        switch phase {
        case .analyzing:
            activeSheet = .analyzing
        case .analyzingText:
            activeSheet = .analyzingText
        case .lookingUpBarcode:
            activeSheet = .lookingUpBarcode
        case .result:
            activeSheet = .foodResult
        }
    }

    @MainActor
    private func presentFoodResult(
        _ result: GeminiService.FoodAnalysis,
        usesSavedBarcodeLabel: Bool = false,
        isLoggedPortion: Bool = false
    ) {
        currentFoodResult = result
        currentFoodResultUsesSavedLabel = usesSavedBarcodeLabel
        currentFoodResultIsLoggedPortion = isLoggedPortion
        foodLogPhase = .result
        activeSheet = .foodResult
    }

    /// A label photo taken from the barcode prompt keeps that barcode in the
    /// logged entry, which is what lets the next scan reuse it (#485).
    @MainActor
    private func presentPhotoAnalysisResult(_ result: GeminiService.FoodAnalysis, labelBarcode: String?) {
        var result = result
        if let labelBarcode {
            result.productMetadata = BarcodeLabelMemory.labelMetadata(result.productMetadata, barcode: labelBarcode)
            currentFoodSource = .nutritionLabel
        } else {
            currentFoodSource = .snapFood
        }
        presentFoodResult(result)
    }

    private func startBarcodeLookup(_ barcode: String) {
        let trimmedBarcode = barcode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedBarcode.isEmpty else { return }
        labelScanBarcode.clear()
        retryRequest = .barcode(trimmedBarcode)

        currentImage = nil
        currentImages = []
        currentEmoji = nil
        currentFoodSource = .barcode

        analysisTask?.cancel()
        // A barcode asks a product database, not an AI provider: the progress shows
        // the lookup, never a provider stage.
        let progress = startAnalysisProgress(kind: .barcode)
        presentFoodLogLoading(.lookingUpBarcode)

        analysisTask = Task {
            do {
                // Open Food Facts wins when it has nutrition; otherwise reuse the label
                // the user scanned for this barcode before (#485), then USDA (#533).
                progress.reporter(AnalysisProgressUpdate(stage: .requesting))
                let outcome = try await BarcodeProductLookup.lookup(
                    barcode: trimmedBarcode,
                    savedLabelEntries: foodStore.entries,
                    usdaAPIKey: FoodDataCentralSettings.apiKey,
                    includesProductImage: !hideBarcodePhoto
                )
                try Task.checkCancellation()
                retryRequest = nil
                progress.reporter(AnalysisProgressUpdate(stage: .responding))
                finishAnalysisProgress(.complete, runID: progress.runID)
                switch outcome {
                case .product(let lookup):
                    let result = lookup.analysis
                    currentEmoji = result.emoji
                    if let imageData = lookup.productImageData,
                       let image = UIImage(data: imageData) {
                        currentImage = image
                        currentImages = [image]
                    }
                    presentFoodResult(result)
                case .savedLabel(let savedLabel):
                    currentEmoji = savedLabel.emoji
                    currentFoodSource = .nutritionLabel
                    presentFoodResult(
                        savedLabel.reviewAnalysis,
                        usesSavedBarcodeLabel: true,
                        isLoggedPortion: RecipeServings.isLoggedPortion(options: savedLabel.servingUnitOptions)
                    )
                }
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                finishAnalysisProgress(.failed, runID: progress.runID)
                presentBarcodeLookupError(error, barcode: trimmedBarcode)
            }
        }
    }

    private func startTextAnalysis(_ description: String) {
        labelScanBarcode.clear()
        retryRequest = .text(description)

        analysisTask?.cancel()
        // The progress starts before the sheet appears, so the first frame already
        // shows the stage instead of the old text.
        let progress = startAnalysisProgress(kind: .text)
        presentFoodLogLoading(.analyzingText)

        // The UI test drives the real Log Food presentation without a provider.
        #if DEBUG && targetEnvironment(simulator)
        if SimulatorTestEnvironment.holdsFoodAnalysis { return }
        #endif

        analysisTask = Task {
            do {
                let result = try await GeminiService.analyzeTextInput(
                    description: description,
                    progress: progress.reporter
                )
                try Task.checkCancellation()
                currentEmoji = result.emoji
                retryRequest = nil
                finishAnalysisProgress(.complete, runID: progress.runID)
                presentFoodResult(result)
            } catch is CancellationError {
                // User tapped Cancel on the analyzing sheet; cancelAnalysis already reset the UI.
            } catch {
                if Task.isCancelled { return }
                finishAnalysisProgress(.failed, runID: progress.runID)
                presentAnalysisError(error)
            }
        }
    }

    /// Dismiss the loading sheet first, then present the alert after the sheet
    /// animation finishes. Presenting both in the same turn makes SwiftUI flash
    /// or drop the alert.
    @MainActor
    private func presentAnalysisError(_ error: Error) {
        foodLogPhase = .result
        activeSheet = nil
        if let quotaError = error as? HostedAIQuotaError {
            switch quotaError {
            case .quotaExceeded:
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                    showHostedQuotaPaywall = true
                }
                return
            case .noActiveSubscription:
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
                    showHostedPaywall = true
                }
                return
            case .notHostedMode, .rateLimited:
                break
            }
        }
        errorMessage = GeminiService.analysisErrorMessage(error)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) {
            showError = true
        }
    }

    @MainActor
    private func presentBarcodeLookupError(_ error: Error, barcode: String) {
        let offersScanLabel: Bool
        if let lookupError = error as? OpenFoodFactsService.LookupError {
            switch lookupError {
            case .missingNutrition, .productNotFound:
                offersScanLabel = true
            default:
                offersScanLabel = false
            }
        } else {
            // A refused USDA key only follows an Open Food Facts miss (#533).
            offersScanLabel = error is FoodDataCentralService.LookupError
        }

        let message = (error as? OpenFoodFactsService.LookupError)?.localizedDescription
            ?? (error as? FoodDataCentralService.LookupError)?.localizedDescription
            ?? OpenFoodFactsService.LookupError.invalidResponse.localizedDescription
        errorMessage = message
        // End the loading sheet first, then show only the system popup.
        foodLogPhase = .result
        activeSheet = nil
        BarcodeLookupAlertPresenter.present(
            message: message,
            offersScanLabel: offersScanLabel,
            barcode: barcode
        )
    }

    @MainActor
    private func openCameraForNutritionLabel(barcode: String?) {
        guard canBeginFoodLogging() else { return }
        if !captureImages.isEmpty || !contextDescription.isEmpty || FoodCaptureArchive.hasSnapshot {
            pendingLabelBarcode = barcode
            confirmLabelReplacement = true
            return
        }
        startLabelCapture(barcode: barcode)
    }

    private func startLabelCapture(barcode: String?) {
        draftLabelBarcode = ""
        FoodCaptureArchive.save([])
        labelScanBarcode.arm(barcode)
        cameraMode = .snapFoodWithContext
        isImportingPhotos = false
        captureImages = []
        contextDescription = ""
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            showCamera = true
        }
    }

    private func retryLastRequest() {
        guard let retryRequest else { return }
        switch retryRequest {
        case let .analysis(images, mode, description, progressiveMeal, labelBarcode):
            startAnalysis(
                images: images,
                mode: mode,
                description: description,
                progressiveMeal: progressiveMeal,
                labelBarcode: labelBarcode
            )
        case let .text(description):
            startTextAnalysis(description)
        case let .barcode(barcode):
            startBarcodeLookup(barcode)
        }
    }

}

// Configurable + menu helpers (same file as HomeView so private state is accessible).
extension HomeView {
    @ViewBuilder
    var configuredFoodAddMenuContent: some View {
        let config = AddMenuSettings.decode(addMenuConfigData)
        ForEach(config.groups.filter { !$0.methods.isEmpty }) { group in
            Section {
                Menu {
                    ForEach(group.methods) { method in
                        addMenuButton(for: method)
                    }
                } label: {
                    Label(group.name, systemImage: addMenuGroupIcon(for: group))
                }
                .menuOrder(.fixed)
            }
        }
        if !config.flatMethods.isEmpty {
            Section {
                ForEach(config.flatMethods) { method in
                    addMenuButton(for: method)
                }
            }
        }
    }

    @ViewBuilder
    func addMenuButton(for method: FoodLogMethod) -> some View {
        Button {
            presentFoodDestination {
                performFoodLogMethod(method)
            }
        } label: {
            Label(method.title, systemImage: method.systemImageName)
        }
    }

    /// AI Access can change between captures (free scans ending, a new plan, Settings),
    /// so the cap and the note explaining it are read again whenever capture starts, the
    /// camera adds a photo or the plan changes (#801). Picked photos are all kept.
    private func refreshMealPhotoLimit() {
        mealPhotoLimit = AIProviderSettings.mealPhotoCaptureLimit
        mealPhotoLimitIsHosted = AIModeSettings.isHosted
    }

    func performFoodLogMethod(_ method: FoodLogMethod) {
        switch method {
        case .camera, .photos:
            cameraMode = .snapFoodWithContext
            isImportingPhotos = method == .photos
            refreshMealPhotoLimit()
            if captureImages.isEmpty { captureImages = FoodCaptureArchive.load() }
            if !captureImages.isEmpty {
                showMultiPhotoCaptureSheet = true
            } else if isImportingPhotos {
                selectedPhotoItems = []
                showPhotoPicker = true
            } else {
                showCamera = true
            }
        case .barcode:
            showBarcodeScanner = true
        case .voice:
            showVoicePopover = true
        case .text:
            showTextPopover = true
        case .manual:
            showManualPopover = true
        case .siriPhrases:
            showSiriPhrases = true
        case .favorites:
            savedMealsMode = .favorites
        case .frequent:
            savedMealsMode = .frequent
        case .recent:
            savedMealsMode = .recent
        case .copyFromDay:
            showCopyFromDaySheet = true
        }
    }

    private func addMenuGroupIcon(for group: AddMenuGroupConfig) -> String {
        group.methods.first?.systemImageName ?? "folder.fill"
    }
}

private extension Notification.Name {
    static let fudBarcodeAlertScanLabel = Notification.Name("fudBarcodeAlertScanLabel")
    static let fudBarcodeAlertRetry = Notification.Name("fudBarcodeAlertRetry")
    static let fudBarcodeAlertCancel = Notification.Name("fudBarcodeAlertCancel")
}

/// UIKit alert so the barcode error popup survives SwiftUI sheet dismissal.
@MainActor
private enum BarcodeLookupAlertPresenter {
    static func present(message: String, offersScanLabel: Bool, barcode: String, attempt: Int = 0) {
        guard let root = keyRootViewController() else { return }

        // Wait until the "Looking up barcode..." sheet has fully dismissed.
        if root.presentedViewController != nil, attempt < 30 {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.08) {
                present(message: message, offersScanLabel: offersScanLabel, barcode: barcode, attempt: attempt + 1)
            }
            return
        }

        let alert = UIAlertController(
            title: "Couldn't use this barcode",
            message: message,
            preferredStyle: .alert
        )
        if offersScanLabel {
            alert.addAction(UIAlertAction(title: "Scan Label", style: .default) { _ in
                NotificationCenter.default.post(name: .fudBarcodeAlertScanLabel, object: barcode)
            })
        } else {
            alert.addAction(UIAlertAction(title: "Retry", style: .default) { _ in
                NotificationCenter.default.post(name: .fudBarcodeAlertRetry, object: nil)
            })
        }
        alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in
            NotificationCenter.default.post(name: .fudBarcodeAlertCancel, object: nil)
        })
        root.present(alert, animated: true)
    }

    private static func keyRootViewController() -> UIViewController? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController
    }
}

// MARK: - Siri Phrases
private struct SiriPhrasesSettingsView: View {
    private let groups: [SiriPhraseGroup] = [
        // Localized like the phrase Siri listens for (AppShortcuts.xcstrings).
        SiriPhraseGroup(
            title: String(localized: "Voice Assistant"),
            icon: "waveform.circle.fill",
            phrases: [
                String(localized: "Talk to Fud AI"),
                String(localized: "Start a voice chat in Fud AI"),
            ]
        ),
        SiriPhraseGroup(
            title: "Log Food",
            icon: "fork.knife",
            phrases: [
                "Log food in Fud AI",
                "Add food in Fud AI",
                "Track food in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: "Today's Calories",
            icon: "chart.bar.fill",
            phrases: [
                "Calories today in Fud AI",
                "How many calories in Fud AI",
                "Today's nutrition in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: "Log Weight",
            icon: "scalemass.fill",
            phrases: [
                "Log my weight in Fud AI",
                "Record weight in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: DiaryShortcutPhrases.logWaterTitle,
            icon: DiaryShortcutPhrases.logWaterIcon,
            phrases: DiaryShortcutPhrases.logWater
        ),
    ]

    var body: some View {
        List {
            Section {
                Label {
                    Text("Say these phrases to Siri to use Fud AI hands-free.")
                        .foregroundStyle(.secondary)
                } icon: {
                    Image(systemName: "waveform.circle.fill")
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .listRowBackground(AppColors.appCard)

            ForEach(groups) { group in
                Section(group.title) {
                    ForEach(group.phrases, id: \.self) { phrase in
                        Text("Hey Siri, \(phrase)")
                            .foregroundStyle(.primary)
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .navigationTitle("Siri Phrases")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct SiriPhraseGroup: Identifiable {
    let title: String
    let icon: String
    let phrases: [String]

    var id: String { title }
}

// MARK: - Copy From Day
private struct CopyFromDaySheet: View {
    let targetDate: Date

    @Environment(FoodStore.self) private var foodStore
    @Environment(\.dismiss) private var dismiss
    @State private var sourceDate: Date
    @State private var showFoodLoggingBlocked = false

    init(targetDate: Date) {
        self.targetDate = targetDate
        let previousDay = Calendar.current.date(byAdding: .day, value: -1, to: targetDate) ?? targetDate
        _sourceDate = State(initialValue: previousDay)
    }

    private var mealGroups: [FoodLogMealGroup] {
        foodStore.entriesByMeal(for: sourceDate)
    }

    private var sourceEntries: [FoodEntry] {
        mealGroups.flatMap(\.entries)
    }

    private var targetDateText: String {
        if Calendar.current.isDateInToday(targetDate) {
            return String(localized: "today")
        }
        return targetDate.formatted(.dateTime.month(.abbreviated).day())
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    DatePicker("Copy From", selection: $sourceDate, displayedComponents: .date)
                        .tint(AppColors.calorie)
                } footer: {
                    Text("Foods will be copied to \(targetDateText). The original entries stay unchanged.")
                }
                .listRowBackground(AppColors.appCard)

                if sourceEntries.isEmpty {
                    Section {
                        VStack(spacing: 12) {
                            Image(systemName: "calendar.badge.exclamationmark")
                                .font(.system(size: 32))
                                .foregroundStyle(AppColors.calorie.opacity(0.45))
                            Text("No foods logged on this day")
                                .font(.system(.subheadline, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 24)
                    }
                    .listRowBackground(AppColors.appCard)
                } else {
                    Section {
                        Button {
                            copy(sourceEntries)
                        } label: {
                            Label("Copy All Foods", systemImage: "plus.circle.fill")
                                .font(.system(.body, design: .rounded, weight: .semibold))
                        }
                        .tint(AppColors.calorie)
                    } footer: {
                        Text("\(sourceEntries.count) food\(sourceEntries.count == 1 ? "" : "s") will be added to \(targetDateText).")
                    }
                    .listRowBackground(AppColors.appCard)

                    ForEach(mealGroups) { group in
                        Section {
                            Button {
                                copy(group.entries)
                            } label: {
                                Label("Copy \(group.meal.displayName)", systemImage: "plus.circle")
                                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            }
                            .tint(AppColors.calorie)

                            ForEach(group.entries) { entry in
                                Button {
                                    copy([entry])
                                } label: {
                                    FoodRow(entry: entry)
                                }
                                .buttonStyle(.plain)
                            }
                        } header: {
                            Label(group.meal.displayName, systemImage: group.meal.icon)
                        }
                        .listRowBackground(AppColors.appCard)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle("Copy from Day")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
            .alert("Food logging paused", isPresented: $showFoodLoggingBlocked) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("End or cancel your active fast before logging food.")
            }
        }
    }

    private func copy(_ entries: [FoodEntry]) {
        guard !entries.isEmpty else { return }
        let copiedTimestamp = timestamp(on: targetDate, usingTimeFrom: .now)
        for entry in entries {
            let copiedEntry = entry.duplicatedForLogging(at: copiedTimestamp)
            if !foodStore.addEntry(copiedEntry) {
                showFoodLoggingBlocked = true
                return
            }
        }
        dismiss()
    }

    private func timestamp(on day: Date, usingTimeFrom timeSource: Date) -> Date {
        let calendar = Calendar.current
        let dayComponents = calendar.dateComponents([.year, .month, .day], from: day)
        let timeComponents = calendar.dateComponents([.hour, .minute, .second, .nanosecond], from: timeSource)
        var components = DateComponents()
        components.year = dayComponents.year
        components.month = dayComponents.month
        components.day = dayComponents.day
        components.hour = timeComponents.hour
        components.minute = timeComponents.minute
        components.second = timeComponents.second
        components.nanosecond = timeComponents.nanosecond
        return calendar.date(from: components) ?? day
    }
}

// MARK: - Nutrition Detail View
struct NutritionDetailView: View {
    let date: Date
    @Binding var homeTopNutrientsRaw: String
    @Environment(FoodStore.self) private var foodStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage(OptionalNutrientGoals.storageKey) private var optionalNutrientGoalsData = Data()
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(AminoAcidSettings.enabledKey) private var aminoAcidsEnabled = false
    @State private var showHomeNutrientPicker = false

    private var userProfile: UserProfile { profileStore.profile }
    private var optionalNutrientGoals: OptionalNutrientGoals { OptionalNutrientGoals.decoded(from: optionalNutrientGoalsData) }
    private var homeTopNutrients: [HomeTopNutrient] { HomeTopNutrient.selection(from: homeTopNutrientsRaw) }
    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }
    private var homeTopNutrientNames: String {
        let nutrientNames = homeTopNutrients.map(\.displayName)
        return (waterTrackingEnabled ? nutrientNames + ["Water"] : nutrientNames)
            .joined(separator: ", ")
    }

    var body: some View {
        let _ = profileStore.profile
        return NavigationStack {
            List {
                Section {
                    Button {
                        showHomeNutrientPicker = true
                    } label: {
                        HStack(spacing: 12) {
                            Label("Home Nutrient Cards", systemImage: "square.grid.3x1.fill")
                                .foregroundStyle(.primary)
                            Spacer()
                            Text(homeTopNutrientNames)
                                .font(.system(.footnote, design: .rounded))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                            Image(systemName: "chevron.right")
                                .font(.caption2)
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("nutrition.homeCards")
                    .accessibilityValue(homeTopNutrientNames)
                }
                .listRowBackground(AppColors.appCard)

                if waterTrackingEnabled {
                    Section {
                        NutritionDetailRow(
                            icon: "drop.fill",
                            label: "Water",
                            value: waterUnit.displayValue(forMilliliters: waterStore.total(on: date)),
                            unit: waterUnit.symbol,
                            goal: waterUnit.displayValue(forMilliliters: waterDailyGoal)
                        )
                    } header: {
                        Text("Water")
                    } footer: {
                        Text("Water is shown after your selected nutrients while Water Tracking is enabled.")
                    }
                    .listRowBackground(AppColors.appCard)
                }

                Section("Macros") {
                    NutritionDetailRow(icon: "flame.fill", label: "Calories", value: "\(energyUnit.displayValue(kcal: foodStore.calories(for: date)))", unit: energyUnit.symbol, goal: "\(energyUnit.displayValue(kcal: userProfile.effectiveCalories))")
                    NutritionDetailRow(icon: "p.circle.fill", label: "Protein", value: MacroValueFormatter.string(foodStore.protein(for: date)), unit: "g", goal: "\(userProfile.effectiveProtein)")
                    NutritionDetailRow(icon: "c.circle.fill", label: "Carbs", value: MacroValueFormatter.string(foodStore.carbs(for: date)), unit: "g", goal: "\(userProfile.effectiveCarbs)")
                    NutritionDetailRow(icon: "f.circle.fill", label: "Fat", value: MacroValueFormatter.string(foodStore.fat(for: date)), unit: "g", goal: "\(userProfile.effectiveFat)")
                }
                .listRowBackground(AppColors.appCard)

                Section("Detailed Nutrition") {
                    optionalNutritionRow(.sugar, value: foodStore.sugar(for: date))
                    optionalNutritionRow(.addedSugar, value: foodStore.addedSugar(for: date))
                    optionalNutritionRow(.fiber, value: foodStore.fiber(for: date))
                    optionalNutritionRow(.saturatedFat, value: foodStore.saturatedFat(for: date))
                    NutritionDetailRow(icon: "drop", label: "Mono Unsat. Fat", value: formatMicro(foodStore.monounsaturatedFat(for: date)), unit: "g")
                    NutritionDetailRow(icon: "drop.halffull", label: "Poly Unsat. Fat", value: formatMicro(foodStore.polyunsaturatedFat(for: date)), unit: "g")
                    optionalNutritionRow(.cholesterol, value: foodStore.cholesterol(for: date))
                    optionalNutritionRow(.caffeine, value: foodStore.caffeine(for: date))
                    optionalNutritionRow(.sodium, value: foodStore.sodium(for: date))
                    optionalNutritionRow(.potassium, value: foodStore.potassium(for: date))
                    optionalNutritionRow(.transFat, value: foodStore.transFat(for: date))
                    optionalNutritionRow(.calcium, value: foodStore.calcium(for: date))
                    optionalNutritionRow(.iron, value: foodStore.iron(for: date))
                    optionalNutritionRow(.magnesium, value: foodStore.magnesium(for: date))
                    optionalNutritionRow(.zinc, value: foodStore.zinc(for: date))
                    optionalNutritionRow(.vitaminA, value: foodStore.vitaminA(for: date))
                    optionalNutritionRow(.vitaminC, value: foodStore.vitaminC(for: date))
                    optionalNutritionRow(.vitaminD, value: foodStore.vitaminD(for: date))
                    optionalNutritionRow(.vitaminB12, value: foodStore.vitaminB12(for: date))
                    optionalNutritionRow(.vitaminE, value: foodStore.vitaminE(for: date))
                    optionalNutritionRow(.vitaminK, value: foodStore.vitaminK(for: date))
                    optionalNutritionRow(.folate, value: foodStore.folate(for: date))
                    optionalNutritionRow(.omega3, value: foodStore.omega3(for: date))
                    ForEach(SupplementalNutrient.allCases) { nutrient in
                        optionalNutritionRow(
                            nutrient.optionalNutrient,
                            value: foodStore.supplementalNutrient(nutrient, for: date)
                        )
                    }
                }
                .listRowBackground(AppColors.appCard)

                if aminoAcidsEnabled {
                    AminoAcidDailySection(
                        totals: foodStore.aminoAcidTotals(for: date),
                        bodyWeightKg: userProfile.weightKg
                    )
                    .listRowBackground(AppColors.appCard)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle("Nutrition Details")
            .navigationBarTitleDisplayMode(.inline)
            .sheet(isPresented: $showHomeNutrientPicker) {
                HomeNutrientPickerSheet(
                    selectionRawValue: $homeTopNutrientsRaw,
                    waterTrackingEnabled: waterTrackingEnabled
                )
            }
            .onChange(of: homeTopNutrientsRaw) { _, _ in
                refreshWidgetSnapshot()
            }
            .onChange(of: optionalNutrientGoalsData) { _, _ in
                refreshWidgetSnapshot()
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .tint(AppColors.calorie)
                }
            }
        }
    }

    private func refreshWidgetSnapshot() {
        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: userProfile)
    }

    private func formatMicro(_ value: Double) -> String {
        value == 0 ? "—" : String(format: "%.1f", value)
    }

    private func optionalNutritionRow(_ nutrient: OptionalNutrient, value: Double) -> some View {
        NutritionDetailRow(
            icon: nutrient.iconName,
            label: nutrient.displayName,
            value: formatMicro(value),
            unit: nutrient.unit,
            goal: "\(optionalNutrientGoals.goal(for: nutrient))"
        )
    }
}

struct NutritionDetailRow: View {
    var icon: String? = nil
    let label: String
    let value: String
    let unit: String
    var goal: String? = nil

    var body: some View {
        HStack(spacing: 12) {
            if let icon {
                Image(systemName: icon)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(
                        LinearGradient(colors: AppColors.calorieGradient, startPoint: .topLeading, endPoint: .bottomTrailing)
                    )
                    .frame(width: 24)
            }
            Text(LocalizedDisplayText.text(label))
                .font(.system(.body, design: .rounded))
            Spacer()
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(value)
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                    .contentTransition(.numericText())
                Text(unit)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            if let goal {
                Text("/ \(goal)")
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.tertiary)
            }
        }
    }
}

private struct NativeSheetToolbarButton: View {
    let title: LocalizedStringKey
    var isEmphasized = false
    var isDisabled = false
    let action: () -> Void

    var body: some View {
        button
    }

    private var button: some View {
        Button(action: action) {
            Text(title)
                .fixedSize()
                .foregroundStyle(AppColors.calorie)
        }
        .fontWeight(isEmphasized ? .semibold : .regular)
        .disabled(isDisabled)
    }
}

// MARK: - Multi-photo Capture Review
struct MultiPhotoCaptureSheet: View {
    @Binding var images: [UIImage]
    let isImportingPhotos: Bool
    var photoLimit: Int = AIProvider.defaultMealPhotoLimit
    /// Hosted AI sets `photoLimit`: the note names it instead of the user's own setup (#801).
    /// It shows only below the usual ten, so only on the free scans' three.
    var photoLimitIsHosted = false
    @Binding var selectedPhotoItems: [PhotosPickerItem]
    @Binding var description: String
    let onAddPhoto: () -> Void
    let onRemove: (Int) -> Void
    let onAnalyze: (Bool) -> Void
    let onCancel: () -> Void
    @State private var showAdditionalPhotoPicker = false
    @State private var progressiveMeal = false
    @State private var showProgressiveInfo = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    if photoLimit == AIProvider.defaultMealPhotoLimit {
                        Text("\(images.count) of 10 photos")
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            .foregroundStyle(.secondary)
                    } else {
                        Text("\(images.count) of \(photoLimit) photos")
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            .foregroundStyle(.secondary)
                        Group {
                            if photoLimitIsHosted {
                                Text("Hosted AI accepts up to \(photoLimit) photos per request.")
                            } else {
                                Text("Your AI setup accepts up to \(photoLimit) photos per request.")
                            }
                        }
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(.secondary)
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 12) {
                            ForEach(Array(images.enumerated()), id: \.offset) { index, image in
                                Image(uiImage: image)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 240, height: 260)
                                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                                    .overlay(alignment: .topTrailing) {
                                        Button {
                                            onRemove(index)
                                        } label: {
                                            Image(systemName: "xmark")
                                                .font(.caption.weight(.bold))
                                                .foregroundStyle(.white)
                                                .frame(width: 30, height: 30)
                                                .background(.black.opacity(0.6), in: Circle())
                                        }
                                        .padding(10)
                                    }
                                    .overlay(alignment: .bottomLeading) {
                                        Text("Photo \(index + 1)")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 6)
                                            .background(.black.opacity(0.55), in: Capsule())
                                            .padding(10)
                                    }
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.viewAligned)

                    if images.count < photoLimit {
                        HStack {
                            Spacer()
                            Button {
                                if isImportingPhotos {
                                    showAdditionalPhotoPicker = true
                                } else {
                                    onAddPhoto()
                                }
                            } label: {
                                Label(
                                    isImportingPhotos ? "Add Photos" : "Add Photo",
                                    systemImage: isImportingPhotos ? "photo.on.rectangle" : "camera.fill"
                                )
                            }
                            .buttonStyle(.bordered)
                            .tint(AppColors.calorie)
                        }
                    }

                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 6) {
                                Text("Progressive Meal")
                                    .font(.system(.body, design: .rounded, weight: .semibold))
                                Button {
                                    showProgressiveInfo = true
                                } label: {
                                    Image(systemName: "info.circle.fill")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("How Progressive Meal works")
                            }
                            Text("Photo 1 → 2 → 3 follows each ingredient added to the same plate. Visible scale differences become ingredient weights.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 8)
                        Toggle("", isOn: $progressiveMeal)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(images.count < 2)
                    }
                    .padding(14)
                    .background(
                        Color(.secondarySystemGroupedBackground),
                        in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                    )

                    VStack(alignment: .leading, spacing: 8) {
                        Text("Note for food analysis (optional)")
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            .foregroundStyle(.secondary)
                        TextField(
                            "e.g. chicken is 180g, rice is 220g, use half the sauce",
                            text: $description,
                            axis: .vertical
                        )
                        .lineLimit(3...6)
                        .padding(14)
                        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14))
                    }
                }
                .padding()
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Meal Photos")
            .navigationBarTitleDisplayMode(.inline)
            .photosPicker(
                isPresented: $showAdditionalPhotoPicker,
                selection: $selectedPhotoItems,
                maxSelectionCount: max(1, photoLimit - images.count),
                selectionBehavior: .ordered,
                matching: .images
            )
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    NativeSheetToolbarButton(title: "Cancel", action: onCancel)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    NativeSheetToolbarButton(
                        title: "Analyze",
                        isEmphasized: true,
                        // A hosted set over the limit stays here until photos are removed; the
                        // count and the hosted note above say why (#801).
                        isDisabled: !AIProviderSettings.canAnalyzeMealPhotos(
                            count: images.count,
                            limit: photoLimit,
                            limitIsHosted: photoLimitIsHosted
                        ),
                        action: { onAnalyze(progressiveMeal && images.count > 1) }
                    )
                }
            }
            .onChange(of: images.count) { _, count in
                if count < 2 { progressiveMeal = false }
            }
            .alert("How Progressive Meal works", isPresented: $showProgressiveInfo) {
                Button("Done", role: .cancel) {}
            } message: {
                Text("Use this when every photo shows the same plate after another ingredient is added. Keep the photos in order and make the scale display visible. Fud AI uses the difference between consecutive scale totals to estimate each new ingredient. Leave this off when the photos are only different angles of the same meal.")
            }
        }
    }
}

// MARK: - Context Description Sheet
struct ContextDescriptionSheet: View {
    let image: UIImage?
    @Binding var description: String
    let onAnalyze: () -> Void
    let onCancel: () -> Void

    @FocusState private var isFocused: Bool
    @State private var showError = false
    @State private var errorMessage = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    if let image {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 240)
                            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .strokeBorder(AppColors.calorie.opacity(0.15), lineWidth: 1)
                            )
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        Text("Note for food analysis (optional)")
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            .foregroundStyle(.secondary)

                        ZStack(alignment: .topLeading) {
                            if description.isEmpty {
                                Text("e.g. \"This is a half portion\" or \"Cooked in olive oil\"")
                                    .foregroundStyle(.tertiary)
                                    .font(.body)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 10)
                                    .allowsHitTesting(false)
                            }
                            TextField("", text: $description, axis: .vertical)
                                .font(.body)
                                .lineLimit(3...6)
                                .textFieldStyle(.plain)
                                .focused($isFocused)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 10)
                        }
                        .padding(12)
                        .background(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(Color(.secondarySystemGroupedBackground))
                        )
                    }

                }
                .padding()
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Add Description")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    NativeSheetToolbarButton(title: "Cancel", action: onCancel)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    NativeSheetToolbarButton(
                        title: "Analyze",
                        isEmphasized: true,
                        action: onAnalyze
                    )
                }
            }
            .onAppear { isFocused = true }
            .alert("Error", isPresented: $showError) {
                Button("OK") { }
            } message: {
                Text(errorMessage)
            }
        }
    }
}

// MARK: - Barcode Scanner
struct BarcodeScannerView: UIViewControllerRepresentable {
    let onScan: (String) -> Void
    let onCancel: () -> Void

    func makeUIViewController(context: Context) -> BarcodeScannerViewController {
        BarcodeScannerViewController(onScan: onScan, onCancel: onCancel)
    }

    func updateUIViewController(_ uiViewController: BarcodeScannerViewController, context: Context) {}
}

final class BarcodeScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let onScan: (String) -> Void
    private let onCancel: () -> Void
    private var session: AVCaptureSession?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var captureDevice: AVCaptureDevice?
    private var didScan = false
    private let focusIndicator = CameraFocusIndicatorView()
    private var focusState = CameraFocusState()
    private var subjectAreaObserver: NSObjectProtocol?
    /// The preview size the barcode zoom was worked out for.
    private var barcodeZoomPreviewSize: CGSize?

    init(onScan: @escaping (String) -> Void, onCancel: @escaping () -> Void) {
        self.onScan = onScan
        self.onCancel = onCancel
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        buildOverlay()
        checkCameraAccess()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
        updateBarcodeZoomForPreviewSize()
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if let subjectAreaObserver {
            NotificationCenter.default.removeObserver(subjectAreaObserver)
            self.subjectAreaObserver = nil
        }
        focusState.reset()
        focusIndicator.hide()
        let session = session
        DispatchQueue.global(qos: .userInitiated).async {
            session?.stopRunning()
        }
    }

    private func checkCameraAccess() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            configureSession()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                DispatchQueue.main.async {
                    if granted {
                        self?.configureSession()
                    } else {
                        self?.showCameraUnavailable("Camera access is needed to scan barcodes.")
                    }
                }
            }
        case .denied, .restricted:
            showCameraUnavailable("Camera access is needed to scan barcodes.")
        @unknown default:
            showCameraUnavailable("Camera is unavailable.")
        }
    }

    private func configureSession() {
        let session = AVCaptureSession()
        session.beginConfiguration()

        guard let camera = BackCameraSelection.preferredBackVideoCaptureDevice(),
              let input = try? AVCaptureDeviceInput(device: camera),
              session.canAddInput(input) else {
            session.commitConfiguration()
            showCameraUnavailable("Camera is unavailable.")
            return
        }
        session.addInput(input)
        captureDevice = camera

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            session.commitConfiguration()
            showCameraUnavailable("Barcode scanning is unavailable.")
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)

        let supportedTypes: [AVMetadataObject.ObjectType] = [
            .ean13,
            .ean8,
            .upce,
            .code128,
            .code39,
            .code93,
            .itf14,
            .interleaved2of5
        ]
        let availableTypes = supportedTypes.filter { output.availableMetadataObjectTypes.contains($0) }
        guard !availableTypes.isEmpty else {
            session.commitConfiguration()
            showCameraUnavailable("Barcode scanning is unavailable.")
            return
        }
        output.metadataObjectTypes = availableTypes
        session.commitConfiguration()
        // Zoom and focus go on after the session has picked its format.
        configureCameraForBarcodeScanning(camera)
        observeSubjectAreaChanges(of: camera)

        let previewLayer = AVCaptureVideoPreviewLayer(session: session)
        previewLayer.videoGravity = .resizeAspectFill
        previewLayer.frame = view.bounds
        view.layer.insertSublayer(previewLayer, at: 0)

        self.session = session
        self.previewLayer = previewLayer
        installTapToFocusGestureIfNeeded()

        DispatchQueue.global(qos: .userInitiated).async {
            session.startRunning()
        }
    }

    private func installTapToFocusGestureIfNeeded() {
        guard view.gestureRecognizers?.contains(where: { $0 is UITapGestureRecognizer }) != true else { return }
        let tap = UITapGestureRecognizer(target: self, action: #selector(previewTapped(_:)))
        tap.cancelsTouchesInView = false
        view.addGestureRecognizer(tap)
    }

    /// Tap to focus and expose there, like the system camera; see `CameraFocusState`.
    @objc private func previewTapped(_ recognizer: UITapGestureRecognizer) {
        guard recognizer.state == .ended,
              let previewLayer,
              let camera = captureDevice else { return }
        let layerPoint = recognizer.location(in: view)
        if view.hitTest(layerPoint, with: nil) is UIControl { return }
        let devicePoint = previewLayer.captureDevicePointConverted(fromLayerPoint: layerPoint)
        CameraDeviceConfigurator.apply(focusState.userFocus(at: devicePoint), to: camera)
        focusIndicator.show(at: layerPoint)
        let generation = focusState.generation
        DispatchQueue.main.asyncAfter(deadline: .now() + CameraFocusState.userFocusTimeout) { [weak self] in
            self?.focusHoldTimedOut(generation: generation)
        }
    }

    private func focusHoldTimedOut(generation: Int) {
        guard session?.isRunning == true, let camera = captureDevice,
              let request = focusState.holdTimedOut(generation: generation) else { return }
        CameraDeviceConfigurator.apply(request, to: camera)
    }

    private func sceneChanged() {
        guard session?.isRunning == true, let camera = captureDevice,
              let request = focusState.sceneChanged() else { return }
        CameraDeviceConfigurator.apply(request, to: camera)
        focusIndicator.hide()
    }

    private func observeSubjectAreaChanges(of camera: AVCaptureDevice) {
        // A virtual camera may report the change from the lens in use.
        let cameraIDs = Set([camera.uniqueID] + camera.constituentDevices.map(\.uniqueID))
        subjectAreaObserver = NotificationCenter.default.addObserver(
            forName: AVCaptureDevice.subjectAreaDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let changed = notification.object as? AVCaptureDevice, cameraIDs.contains(changed.uniqueID) else { return }
            MainActor.assumeIsolated {
                self?.sceneChanged()
            }
        }
    }

    /// Continuous autofocus limited to near subjects, starting at the system camera's 1×.
    /// The virtual camera starts at its 0.5× ultra-wide lens, which is fixed-focus on
    /// many iPhones, so close barcodes never sharpened there. At 1× it still switches to
    /// the ultra-wide macro lens by itself for close codes where the iPhone has one; on
    /// other iPhones it zooms in a little so codes fill the frame from a distance the
    /// lens can focus at.
    private func configureCameraForBarcodeScanning(_ camera: AVCaptureDevice) {
        let previewSize = view.bounds.isEmpty ? nil : view.bounds.size
        barcodeZoomPreviewSize = previewSize
        CameraDeviceConfigurator.configureForCapture(
            camera,
            zoomFactor: BackCameraSelection.barcodeZoomFactor(for: camera, previewSize: previewSize),
            rangeRestriction: .near
        )
    }

    /// The zoom allows for the sides the aspect-fill preview crops, which depends on the
    /// preview's size; the session can be configured before the first layout.
    private func updateBarcodeZoomForPreviewSize() {
        guard let camera = captureDevice, !view.bounds.isEmpty,
              view.bounds.size != barcodeZoomPreviewSize else { return }
        barcodeZoomPreviewSize = view.bounds.size
        CameraDeviceConfigurator.setZoomFactor(
            BackCameraSelection.barcodeZoomFactor(for: camera, previewSize: view.bounds.size),
            on: camera
        )
    }

    private func buildOverlay() {
        let closeButton = UIButton(type: .system)
        closeButton.setTitle("Cancel", for: .normal)
        closeButton.setTitleColor(.white, for: .normal)
        closeButton.titleLabel?.font = .systemFont(ofSize: 17, weight: .semibold)
        closeButton.translatesAutoresizingMaskIntoConstraints = false
        closeButton.addTarget(self, action: #selector(cancelTapped), for: .touchUpInside)
        view.addSubview(closeButton)

        let scanBox = UIView()
        scanBox.layer.borderColor = UIColor.white.withAlphaComponent(0.9).cgColor
        scanBox.layer.borderWidth = 3
        scanBox.layer.cornerRadius = 22
        scanBox.backgroundColor = UIColor.clear
        scanBox.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scanBox)

        let label = UILabel()
        label.text = "Point the camera at the barcode"
        label.textColor = .white
        label.font = .systemFont(ofSize: 18, weight: .semibold)
        label.textAlignment = .center
        label.numberOfLines = 0
        label.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(label)

        let hint = UILabel()
        hint.text = "If the product is not found, scan the nutrition label instead."
        hint.textColor = UIColor.white.withAlphaComponent(0.72)
        hint.font = .systemFont(ofSize: 14, weight: .medium)
        hint.textAlignment = .center
        hint.numberOfLines = 0
        hint.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(hint)
        view.addSubview(focusIndicator)

        NSLayoutConstraint.activate([
            closeButton.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 14),
            closeButton.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 20),

            scanBox.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            scanBox.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -34),
            scanBox.widthAnchor.constraint(equalTo: view.widthAnchor, multiplier: BackCameraSelection.barcodeScanFrameWidthFraction),
            scanBox.heightAnchor.constraint(equalToConstant: 190),

            label.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 28),
            label.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -28),
            label.topAnchor.constraint(equalTo: scanBox.bottomAnchor, constant: 28),

            hint.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 36),
            hint.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -36),
            hint.topAnchor.constraint(equalTo: label.bottomAnchor, constant: 10)
        ])
    }

    private func showCameraUnavailable(_ message: String) {
        let label = UILabel()
        label.text = message
        label.textColor = .white
        label.font = .systemFont(ofSize: 18, weight: .semibold)
        label.textAlignment = .center
        label.numberOfLines = 0
        label.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(label)

        NSLayoutConstraint.activate([
            label.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            label.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            label.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 32),
            label.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -32)
        ])
    }

    @objc private func cancelTapped() {
        onCancel()
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didScan,
              let object = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let code = object.stringValue,
              !code.isEmpty else { return }

        didScan = true
        AppHaptics.impact(.medium)
        let session = session
        DispatchQueue.global(qos: .userInitiated).async {
            session?.stopRunning()
        }
        onScan(code)
    }
}

// MARK: - Food Row
struct FoodRow: View {
    let entry: FoodEntry
    @Environment(FoodStore.self) private var foodStore
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var imagePreview: FullScreenImagePreview?
    @State private var thumbnailPhotoID: FoodEntryPhoto.ID?

    private var servingText: String? {
        guard let grams = entry.servingSizeGrams else {
            let quantity = entry.reviewSelectedServingQuantity ?? 1
            let quantityText = ServingUnitEditor.formatQuantity(quantity)
            return "\(quantityText) \(String(localized: "Serving"))"
        }
        let formatted = grams == grams.rounded() ? "\(Int(grams))" : String(format: "%.1f", grams)
        if let selectedUnit = entry.selectedServingUnit,
           let quantity = entry.selectedServingQuantity,
           quantity > 0 {
            let option = ServingUnitOption.option(matching: selectedUnit, in: entry.servingUnitOptions)
            if !option.isGramUnit {
                let quantityText = ServingUnitEditor.formatQuantity(quantity)
                return "\(quantityText) \(option.displayUnit(for: quantity)) (~\(formatted)g)"
            }
        }
        return "\(formatted)g"
    }

    var body: some View {
        HStack(spacing: 12) {
            // Thumbnail — tap opens full-screen viewer without opening edit.
            if !entry.thumbnailPhotoCandidates.isEmpty {
                Button {
                    Task {
                        let preview = await FoodEntryPhotoLoader.viewerPreview(for: entry, matching: thumbnailPhotoID)
                        guard let preview else { return }
                        await MainActor.run {
                            imagePreview = preview
                        }
                    }
                } label: {
                    FoodEntryThumbnailView(
                        photos: entry.thumbnailPhotoCandidates,
                        additionalCount: entry.listThumbnailAdditionalPhotoCount,
                        onPhotoLoaded: { thumbnailPhotoID = $0 }
                    )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("View full photo")
            } else if let emoji = entry.emoji {
                Text(emoji)
                    .font(.system(size: 28))
                    .frame(width: 56, height: 56)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            } else {
                Image(systemName: "fork.knife")
                    .font(.title3)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 56, height: 56)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            // Info
            VStack(alignment: .leading, spacing: 3) {
                HStack {
                    HStack(spacing: 4) {
                        Text(entry.name)
                            .font(.system(.body, design: .rounded, weight: .medium))
                            .fixedSize(horizontal: false, vertical: true)
                        if foodStore.isFavorite(entry) {
                            Image(systemName: "heart.fill")
                                .font(.caption2)
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    Spacer()
                    Text(entry.timeString)
                        .font(.system(.caption, design: .rounded))
                        .foregroundStyle(.tertiary)
                }

                HStack(spacing: 6) {
                    Text(energyUnit.format(kcal: entry.calories))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)

                    if let serving = servingText {
                        Text("·")
                            .foregroundStyle(.tertiary)
                        Text(serving)
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }

                HStack(spacing: 8) {
                    MacroPill(label: String(localized: "P", comment: "Abbreviation for protein."), value: entry.protein)
                    MacroPill(label: String(localized: "C", comment: "Abbreviation for carbs."), value: entry.carbs)
                    MacroPill(label: String(localized: "F", comment: "Abbreviation for fat."), value: entry.fat)
                }
            }
        }
        .padding(.vertical, 4)
        .fullScreenImagePreview($imagePreview)
    }
}

struct MacroPill: View {
    let label: String
    let value: Double

    var body: some View {
        Text("\(label) \(MacroValueFormatter.withUnit(value))")
            .font(.system(.caption2, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(AppColors.calorie.opacity(0.08), in: Capsule())
    }
}

// MARK: - Progress Tab
struct ProgressTabView: View {
    @AppStorage("displayCalorieFloor") private var calorieFloor = 0
    @AppStorage("displayCalorieCeiling") private var calorieCeiling = 0
    @Environment(FoodStore.self) private var foodStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(WaterStore.self) private var waterStore
    @State private var isOpeningWrapped = false
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @State private var timeRange: TimeRange = .week
    /// Whole windows stepped back from the current one; session-only, reset
    /// whenever the range changes.
    @State private var periodOffset = 0
    @State private var showLogWeight = false
    @State private var showLogBodyFat = false
    @State private var showGoalReached = false
    @State private var showAllWeights = false
    @State private var showAllBodyFat = false
    @State private var showWorkoutHistory = false
    @State private var showImportedHealthWorkoutHistory = false
    @State private var progressMetric: ProgressMetric = .weight
    @Binding var progressOverviewMode: ProgressOverviewMode
    @AppStorage(HealthInsightsSettings.showHealthAgeKey) private var showHealthAge = true
    @AppStorage(HealthInsightsSettings.showDietQualityScoreKey) private var showDietQualityScore = true

    /// Health age can't be estimated from this profile (under 18, or no height or weight).
    private var healthAgeUnavailable: Bool {
        let profile = profileStore.profile
        return HealthAgeCalculator.unavailableReason(
            ageYears: profile.age,
            heightCm: profile.heightCm,
            weightKg: weightStore.latestEntry?.weightKg ?? profile.weightKg
        ) != nil
    }

    private var overviewModes: [ProgressOverviewMode] {
        ProgressOverviewMode.allCases.filter { $0 != .health || showHealthAge || showDietQualityScore }
    }
    @State private var foodRangeStats: ProgressFoodRangeStats?
    @State private var healthAgeReport: HealthAgeReport?
    @State private var isLoadingFoodRangeStats = false
    /// Daily steps for the selected window; nil while loading.
    @State private var stepDays: [StepDay]?
    /// The window `stepDays` belongs to, so a refresh of the same window keeps
    /// its bars on screen instead of flashing the spinner.
    @State private var stepDaysWindow: ClosedRange<Date>?
    /// Bumped on each return from the background so the Steps card re-reads
    /// totals that kept counting while the app was away.
    @State private var stepsRefreshEpoch = 0
    @State private var wasInBackground = false
    @Environment(\.scenePhase) private var scenePhase

    private var userProfile: UserProfile { profileStore.profile }

    private var foodRangeStatsTaskKey: String {
        let latest = foodStore.entries.first?.id.uuidString ?? "none"
        return "\(progressOverviewMode.rawValue)|\(timeRange.rawValue)|\(periodOffset)|\(foodStore.entries.count)|\(latest)"
    }

    /// Switching ranges always lands on the current window, in the same
    /// update so the nutrition task restarts once.
    private var timeRangeSelection: Binding<TimeRange> {
        Binding(
            get: { timeRange },
            set: { newRange in
                timeRange = newRange
                periodOffset = 0
            }
        )
    }

    /// Selected window as whole local days (for day-keyed data).
    private var dateRange: ClosedRange<Date> { timeRange.dayRange(offset: periodOffset) }

    /// Selected window through the last instant of its final day (for timestamped readings).
    private var timestampRange: ClosedRange<Date> { timeRange.timestampRange(offset: periodOffset) }

    private var filteredWeightEntries: [WeightEntry] {
        weightStore.entries(in: timestampRange)
    }

    private var filteredBodyFatEntries: [BodyFatEntry] {
        bodyFatStore.entries(in: timestampRange)
    }

    private var workoutCalorieSessions: [StrengthWorkoutSession] {
        strengthWorkoutStore.completedSessions.filter {
            WorkoutBurnAggregation.isReliable($0.caloriesBurned)
        }
    }

    private var importedHealthWorkouts: [ImportedHealthWorkout] {
        importedHealthWorkoutStore.sortedWorkouts
    }

    private var filteredImportedHealthWorkouts: [ImportedHealthWorkout] {
        importedHealthWorkoutStore.workouts(from: dateRange.lowerBound, through: dateRange.upperBound)
    }

    private var availableProgressMetrics: [ProgressMetric] {
        ProgressMetric.available(
            bodyFatAvailable: showsBodyFatSection,
            workoutBurnAvailable: !workoutCalorieSessions.isEmpty,
            importedWorkoutsAvailable: !importedHealthWorkouts.isEmpty,
            stepsAvailable: healthKitEnabled
        )
    }

    private var stepsTaskKey: String {
        "\(progressMetric == .steps)|\(healthKitEnabled)|\(timeRange.rawValue)|\(periodOffset)|\(stepsRefreshEpoch)"
    }

    /// Show the Body Fat section to anyone who has either logged a reading,
    /// set a current value (legacy users from before BodyFatStore existed —
    /// they won't have any entries yet but we still want to show the tracker
    /// + Log button so they can start), or set a goal. Hidden entirely for
    /// users who skipped the body-fat track in onboarding.
    private var showsBodyFatSection: Bool {
        !bodyFatStore.entries.isEmpty
            || userProfile.bodyFatPercentage != nil
            || userProfile.goalBodyFatPercentage != nil
    }

    @AppStorage(WrappedSeason.hiddenKey) private var wrappedHidden = false

    /// "Your 2026 Wrapped" sits at the top of Progress during the season.
    private var showsWrappedBanner: Bool {
        if wrappedHidden { return false }
        #if DEBUG && targetEnvironment(simulator)
        if WrappedDemo.isRequested { return true }
        #endif
        let now = Date.now
        guard WrappedSeason.isInSeason(now, calendar: .current) else { return false }
        let days = WrappedStats.loggedDays(foods: foodStore.entries.map(\.timestamp), now: now, calendar: .current)
        return WrappedSeason.showsBanner(now: now, calendar: .current, onboarded: true, loggedDays: days, hidden: wrappedHidden)
    }

    /// Shows a spinner on the banner first, so the tap is answered at once while the year
    /// is worked out; the story itself is shown from the app's root.
    private func openWrapped() {
        guard !isOpeningWrapped, WrappedPresenter.shared.presentation == nil else { return }
        isOpeningWrapped = true
        Task { @MainActor in
            // One frame for the spinner before the work.
            try? await Task.sleep(for: .milliseconds(60))
            WrappedPresenter.shared.presentation = reopenedWrapped()
            isOpeningWrapped = false
        }
    }

    private func reopenedWrapped() -> WrappedPresentation? {
        #if DEBUG && targetEnvironment(simulator)
        if var demo = WrappedDemo.presentation() {
            demo.mode = .reopened
            return demo
        }
        #endif
        let input = WrappedSource.input(
            foods: foodStore.entries,
            water: waterStore.entries,
            weights: weightStore.entries,
            strengthSessions: strengthWorkoutStore.completedSessions,
            importedWorkouts: importedHealthWorkoutStore.workouts,
            profile: profileStore.profile
        )
        guard let report = WrappedStats.report(from: input, now: .now, calendar: .current) else { return nil }
        return WrappedPresentation(report: report, units: .current(), mode: .reopened)
    }

    var body: some View {
        let _ = profileStore.profile
        return NavigationStack {
            VStack(spacing: 0) {
                ProgressOverviewModeSelector(selection: $progressOverviewMode, modes: overviewModes)
                .padding(.horizontal)
                .padding(.top, 10)
                .padding(.bottom, 4)

                if progressOverviewMode == .myProgress {
                    ScrollView {
                        VStack(spacing: 18) {
                    if showsWrappedBanner {
                        WrappedBanner(action: openWrapped, hide: { WrappedNotification.setHidden(true) }, isLoading: isOpeningWrapped)
                            .padding(.horizontal)
                    }
                    // Segmented Picker
                    Picker("Time Range", selection: timeRangeSelection) {
                        ForEach(TimeRange.allCases, id: \.self) { range in
                            Text(range.title).tag(range)
                        }
                    }
                    .pickerStyle(.segmented)
                    .tint(AppColors.calorie)
                    .padding(.horizontal)

                    if timeRange.supportsPeriodNavigation {
                        ProgressPeriodNavigator(
                            label: TimeRange.periodLabel(for: dateRange),
                            canGoForward: periodOffset > 0,
                            onPrevious: { periodOffset += 1 },
                            onNext: { periodOffset = max(0, periodOffset - 1) }
                        )
                        .padding(.horizontal)
                    }

                    ProgressMetricSelector(
                        metrics: availableProgressMetrics,
                        selection: $progressMetric
                    )
                    .padding(.horizontal)

                    Group {
                        switch progressMetric {
                        case .weight:
                            WeightChartSection(
                                weightEntries: filteredWeightEntries,
                                goalWeightKg: userProfile.goalWeightKg,
                                currentWeightKg: weightStore.latestEntry?.weightKg,
                                onLogWeight: { showLogWeight = true }
                            )
                        case .bodyFat:
                            BodyFatChartSection(
                                entries: filteredBodyFatEntries,
                                goalBodyFatFraction: userProfile.goalBodyFatPercentage,
                                currentBodyFatFraction: bodyFatStore.latestEntry?.bodyFatFraction
                                    ?? userProfile.bodyFatPercentage,
                                onLogBodyFat: { showLogBodyFat = true }
                            )
                        case .workouts:
                            if !workoutCalorieSessions.isEmpty {
                                WorkoutBurnChartSection(
                                    sessions: workoutCalorieSessions,
                                    dateRange: dateRange
                                )
                            }
                            if !importedHealthWorkouts.isEmpty {
                                ImportedHealthWorkoutChartSection(
                                    workouts: filteredImportedHealthWorkouts,
                                    dateRange: dateRange
                                )
                            }
                        case .steps:
                            StepsChartSection(days: stepDays, dateRange: dateRange)
                        }
                    }
                    .padding(.horizontal)

                    Group {
                        switch progressMetric {
                        case .weight:
                            if !weightStore.entries.isEmpty {
                                WeightHistoryLink(
                                    totalCount: weightStore.entries.count,
                                    onTap: { showAllWeights = true }
                                )
                            }
                        case .bodyFat:
                            if !bodyFatStore.entries.isEmpty {
                                BodyFatHistoryLink(
                                    totalCount: bodyFatStore.entries.count,
                                    onTap: { showAllBodyFat = true }
                                )
                            }
                        case .workouts:
                            if !workoutCalorieSessions.isEmpty {
                                WorkoutHistoryLink(
                                    sessions: workoutCalorieSessions,
                                    onTap: { showWorkoutHistory = true }
                                )
                            }
                            if !importedHealthWorkouts.isEmpty {
                                ImportedHealthWorkoutHistoryLink(
                                    workouts: importedHealthWorkouts,
                                    onTap: { showImportedHealthWorkoutHistory = true }
                                )
                            }
                        case .steps:
                            EmptyView()
                        }
                    }
                    .padding(.horizontal)

                    // Calorie / macro / nutrient stats load asynchronously so the
                    // range picker stays instant and interruptible mid-load.
                    if isLoadingFoodRangeStats && foodRangeStats == nil {
                        ProgressNutritionLoadingCard()
                            .padding(.horizontal)
                    } else if let foodRangeStats {
                        CalorieChartSection(
                            dailyCalories: foodRangeStats.dailyCalories,
                            calorieGoal: userProfile.effectiveCalories
                        )
                        .padding(.horizontal)

                        CumulativeBalanceSection(
                            dailyCalories: foodRangeStats.dailyCalories,
                            profile: userProfile,
                            currentKg: weightStore.entries.max { $0.date < $1.date }?.weightKg ?? userProfile.weightKg
                        )
                        .padding(.horizontal)
                        .opacity(isLoadingFoodRangeStats ? 0.45 : 1)
                        .overlay(alignment: .topTrailing) {
                            if isLoadingFoodRangeStats {
                                ProgressView()
                                    .tint(AppColors.calorie)
                                    .padding(12)
                            }
                        }

                        if calorieFloor > 0 || calorieCeiling > 0 {
                            CalorieRangeSettings()
                                .padding()
                                .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 16))
                                .padding(.horizontal)
                                .accessibilityIdentifier("progress.calorieRange")
                        }
                        MacroAveragesSection(
                            avgProtein: foodRangeStats.avgProtein,
                            avgCarbs: foodRangeStats.avgCarbs,
                            avgFat: foodRangeStats.avgFat,
                            proteinGoal: userProfile.effectiveProtein,
                            carbsGoal: userProfile.effectiveCarbs,
                            fatGoal: userProfile.effectiveFat
                        )
                        .padding(.horizontal)
                        .opacity(isLoadingFoodRangeStats ? 0.45 : 1)

                        if !foodRangeStats.nutrientItems.isEmpty {
                            NutrientAveragesSection(items: foodRangeStats.nutrientItems)
                                .padding(.horizontal)
                                .opacity(isLoadingFoodRangeStats ? 0.45 : 1)
                        }
                    } else {
                        ProgressNutritionLoadingCard()
                            .padding(.horizontal)
                    }

                        }
                        .padding(.vertical)
                    }
                    .background(AppColors.appBackground)
                } else if progressOverviewMode == .health {
                    ScrollView {
                        VStack(spacing: 18) {
                            if let healthAgeReport {
                                HealthAgeCard(report: healthAgeReport)
                            } else if !showDietQualityScore, healthAgeUnavailable {
                                // Nothing else is on this view, so say why it is empty.
                                Text("Health age needs your age (18 or older), height and weight in your profile.", tableName: HealthInsightsText.table)
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding()
                                    .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 16))
                                    .padding(.horizontal)
                            }
                            if showDietQualityScore {
                                // The diet quality score is for the window chosen here.
                                Picker("Time Range", selection: timeRangeSelection) {
                                    ForEach(TimeRange.allCases, id: \.self) { range in
                                        Text(range.title).tag(range)
                                    }
                                }
                                .pickerStyle(.segmented)
                                .tint(AppColors.calorie)
                                .padding(.horizontal)

                                if timeRange.supportsPeriodNavigation {
                                    ProgressPeriodNavigator(
                                        label: TimeRange.periodLabel(for: dateRange),
                                        canGoForward: periodOffset > 0,
                                        onPrevious: { periodOffset += 1 },
                                        onNext: { periodOffset = max(0, periodOffset - 1) }
                                    )
                                    .padding(.horizontal)
                                }

                                DietQualitySection(dateRange: dateRange)
                            }
                        }
                        .padding(.vertical)
                    }
                    // Health age is worked out only while its view is open.
                    .healthAgeReport($healthAgeReport)
                    .background(AppColors.appBackground)
                } else {
                    WeeklyChallengeView()
                }
            }
            .readableWidth()
            .background(AppColors.appBackground)
            .navigationBarHidden(true)
            .onChange(of: overviewModes, initial: true) { _, modes in
                if !modes.contains(progressOverviewMode) { progressOverviewMode = .myProgress }
            }
            .task(id: foodRangeStatsTaskKey) {
                // Only My Progress shows these numbers; the key includes the view, so they
                // are computed when it opens.
                guard progressOverviewMode == .myProgress else { return }
                isLoadingFoodRangeStats = true
                // Drop stale nutrition for a different range so charts don't lie
                // while a longer window is still computing. Switching ranges
                // cancels this task immediately via task(id:).
                foodRangeStats = nil
                // Let the picker / loading card paint before the (now single-pass) work.
                await Task.yield()
                let stats = ProgressFoodRangeStats.compute(
                    entries: foodStore.entries,
                    dayCount: timeRange.days,
                    endDay: dateRange.upperBound,
                    profile: userProfile,
                    optionalGoals: .current
                )
                guard !Task.isCancelled else { return }
                foodRangeStats = stats
                isLoadingFoodRangeStats = false
            }
            .task(id: stepsTaskKey) {
                // Steps come from Apple Health on demand, only while the Steps
                // metric is showing; range / period changes cancel a stale read,
                // and returning to the app re-reads the window on screen.
                guard progressMetric == .steps, healthKitEnabled else {
                    stepDays = nil
                    stepDaysWindow = nil
                    return
                }
                let window = dateRange
                // A new window shows the spinner; a foreground refresh of the same
                // window keeps its bars until the fresh totals arrive.
                if stepDaysWindow != window { stepDays = nil }
                let days = await healthKitManager.fetchDailySteps(from: window.lowerBound, through: window.upperBound)
                guard !Task.isCancelled else { return }
                stepDays = days
                stepDaysWindow = window
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .background:
                    wasInBackground = true
                case .active where wasInBackground:
                    wasInBackground = false
                    stepsRefreshEpoch += 1
                default:
                    break
                }
            }
            .onChange(of: availableProgressMetrics, initial: true) { _, metrics in
                if !metrics.contains(progressMetric) {
                    progressMetric = .weight
                }
            }
            .sheet(isPresented: $showLogWeight) {
                LogWeightSheet(
                    currentWeightKg: weightStore.latestEntry?.weightKg ?? userProfile.weightKg
                ) { weightKg, date in
                    weightStore.addEntry(WeightEntry(date: date, weightKg: weightKg))
                }
            }
            .sheet(isPresented: $showLogBodyFat) {
                // Seed from latest entry → profile current → sane default,
                // mirroring the LogWeightSheet seeding chain.
                let seed = bodyFatStore.latestEntry?.bodyFatFraction
                    ?? userProfile.bodyFatPercentage
                    ?? 0.20
                LogBodyFatSheet(currentFraction: seed) { fraction in
                    bodyFatStore.addEntry(BodyFatEntry(bodyFatFraction: fraction))
                }
            }
            .alert("Congratulations!", isPresented: $showGoalReached) {
                Button("Keep Going", role: .cancel) { }
            } message: {
                Text("You've reached your goal weight! Head to Settings to switch your goal (Maintain, Lose, or Gain) and tap Recalculate Goals to refresh your targets.")
            }
            .onReceive(NotificationCenter.default.publisher(for: .weightGoalReached)) { _ in
                showGoalReached = true
            }
            .sheet(isPresented: $showAllWeights) {
                AllWeightHistoryView(
                    entries: weightStore.entries.sorted { $0.date > $1.date },
                    useMetric: weightUnitRaw == "kg",
                    onDelete: { entry in weightStore.deleteEntry(entry) }
                )
            }
            .sheet(isPresented: $showAllBodyFat) {
                AllBodyFatHistoryView(
                    entries: bodyFatStore.entries.sorted { $0.date > $1.date },
                    onDelete: { entry in bodyFatStore.deleteEntry(entry) }
                )
            }
            .sheet(isPresented: $showWorkoutHistory) {
                WorkoutHistoryView(
                    sessions: workoutCalorieSessions,
                    onDelete: { session in
                        strengthWorkoutStore.deleteSession(session.id)
                    }
                )
            }
            .sheet(isPresented: $showImportedHealthWorkoutHistory) {
                ImportedHealthWorkoutHistoryView(workouts: importedHealthWorkouts)
            }
        }
    }

}


private struct SettingsKeyboardDismissalModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .scrollDismissesKeyboard(.interactively)
            .onDisappear {
                dismissKeyboard()
            }
    }

    private func dismissKeyboard() {
        UIApplication.shared.sendAction(
            #selector(UIResponder.resignFirstResponder),
            to: nil,
            from: nil,
            for: nil
        )
    }
}

enum AISettingsInfoTopic {
    case primaryAI
    case textAI
    case textFallback
    case imageFallback
    case speechToText
    case speechFallback

    var title: String {
        switch self {
        case .primaryAI: "Primary AI"
        case .textAI: "Text AI"
        case .textFallback: "Text AI Fallback"
        case .imageFallback: "Image AI Fallback"
        case .speechToText: "Speech-to-Text"
        case .speechFallback: "STT Fallback"
        }
    }

    var message: String {
        switch self {
        case .primaryAI:
            "Handles every request that includes a photo. It also handles text-only requests when Use Separate Text Provider is off. When that switch is on, Text AI handles text-only work instead."
        case .textAI:
            "An optional provider for requests without photos, including typed food, Coach chat, voice transcripts, goals, and advice. When Use Separate Text Provider is off, Primary AI handles these requests."
        case .textFallback:
            "Retries a failed text-only request once. It backs up Text AI when the separate provider is enabled; otherwise it backs up Primary AI for text-only work. It never receives photos."
        case .imageFallback:
            "Retries a failed request containing one or more photos. The first attempt always uses Primary AI. This fallback is never used for text-only requests. You may use the same provider with a different model."
        case .speechToText:
            "Converts microphone audio into text only. The transcript then follows the normal text route: Text AI when enabled, otherwise Primary AI. Matching provider API keys are reused unless you save a separate STT key."
        case .speechFallback:
            "Retries transcription when the selected remote STT provider fails. It only produces a transcript; that transcript still follows the normal text AI route. Native iOS speech already uses Apple's offline and online recognition recovery, so a separate STT fallback is available only for remote providers."
        }
    }
}

private struct AISettingsSubsectionHeader: View {
    let title: String
    let systemImage: String
    let infoTopic: AISettingsInfoTopic

    @State private var isShowingInfo = false

    var body: some View {
        HStack(spacing: 8) {
            Label {
                Text(title)
                    .textCase(.uppercase)
            } icon: {
                Image(systemName: systemImage)
            }
            .accessibilityAddTraits(.isHeader)

            Spacer(minLength: 8)

            Button {
                isShowingInfo = true
            } label: {
                Image(systemName: "info.circle")
                    .font(.system(size: 17, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("About \(title)")
            .accessibilityHint("Shows how this provider is used")
        }
        .font(.system(.subheadline, design: .rounded, weight: .bold))
        .foregroundStyle(AppColors.calorie)
        .alert(infoTopic.title, isPresented: $isShowingInfo) {
            Button("Got it", role: .cancel) { }
        } message: {
            Text(infoTopic.message)
        }
    }
}

enum ProfileSettingsCategory: String, CaseIterable, Identifiable, Hashable {
    case personalInfo
    case goalsNutrition
    case trackingNotifications
    case aiAccess
    case aiProviders
    case speechToText
    case voiceAssistant
    case appPreferences
    case workout
    case healthData
    case dataManagement
    case appUpdates
    case support
    case helpFeedback
    case community
    case legal

    static let preferenceCases: [Self] = [
        .personalInfo,
        .goalsNutrition,
        .trackingNotifications,
        .aiAccess,
        .aiProviders,
        .speechToText,
        .voiceAssistant,
        .appPreferences,
        .workout,
        .healthData,
        .dataManagement
    ]

    static let appInfoCases: [Self] = [
        .appUpdates,
        .support,
        .helpFeedback,
        .community,
        .legal
    ]

    var id: Self { self }

    var title: LocalizedStringResource {
        switch self {
        case .personalInfo: "Personal Info"
        case .goalsNutrition: "Goals & Nutrition"
        case .trackingNotifications: "Tracking & Notifications"
        case .aiAccess: "AI Access"
        case .aiProviders: "AI Providers & Fallbacks"
        case .speechToText: "Speech-to-Text"
        case .voiceAssistant: "Voice Assistant"
        case .appPreferences: "App Settings"
        case .workout: "Workout"
        case .healthData: "Health & Data"
        case .dataManagement: "Data Management"
        case .appUpdates: "App & Updates"
        case .support: "Support Fud AI"
        case .helpFeedback: "Help & Feedback"
        case .community: "Community"
        case .legal: "Legal"
        }
    }

    var systemImage: String {
        switch self {
        case .personalInfo: "person.crop.circle"
        case .goalsNutrition: "target"
        case .trackingNotifications: "bell"
        case .aiAccess: "key.horizontal"
        case .aiProviders: "sparkles"
        case .speechToText: "waveform"
        case .voiceAssistant: "waveform.circle"
        case .appPreferences: "slider.horizontal.3"
        case .workout: "dumbbell"
        case .healthData: "heart"
        case .dataManagement: "externaldrive"
        case .appUpdates: "arrow.triangle.2.circlepath.circle.fill"
        case .support: "heart.fill"
        case .helpFeedback: "exclamationmark.bubble.fill"
        case .community: "person.3.fill"
        case .legal: "lock.shield.fill"
        }
    }

    var aboutCategory: AboutSettingsCategory? {
        switch self {
        case .appUpdates: .appUpdates
        case .support: .support
        case .helpFeedback: .helpFeedback
        case .community: .community
        case .legal: .legal
        default: nil
        }
    }
}

private struct ProfileSettingsCategoryRow: View {
    let category: ProfileSettingsCategory

    var body: some View {
        NavigationLink(value: category) {
            Label {
                Text(category.title)
                    .font(.system(.body, design: .rounded, weight: .medium))
            } icon: {
                Image(systemName: category.systemImage)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 24)
            }
        }
        .accessibilityIdentifier("settings.category.\(category.rawValue)")
    }
}

struct ProfileView: View {
    @Environment(ProfileStore.self) private var profileStore
    @Environment(ChatStore.self) private var chatStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(BodyMeasurementStore.self) private var bodyMeasurementStore
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(WeeklyChallengeStore.self) private var weeklyChallengeStore
    @Environment(CloudBackupService.self) private var cloudBackupService
    /// Optional: previews and other hosts of this view do not supply it.
    @Environment(BluetoothScaleManager.self) private var bluetoothScaleManager: BluetoothScaleManager?
    @Environment(WaterHealthSync.self) private var waterHealthSync: WaterHealthSync?
    private var profile: UserProfile {
        get { profileStore.profile }
        nonmutating set { profileStore.profile = newValue }
    }
    private var profileBinding: Binding<UserProfile> {
        Binding(get: { profileStore.profile }, set: { profileStore.profile = $0 })
    }
    @AppStorage("appearanceMode") private var appearanceMode = "system"
    @AppStorage(AppHaptics.storageKey) private var hapticsEnabled = true
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage("hasCompletedOnboarding") private var hasCompletedOnboarding = true
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false
    @AppStorage(AdaptiveGoalSettings.enabledKey) private var adaptiveGoalsEnabled = true
    @AppStorage(EnergyBurnSettings.enabledKey) private var energyBurnEnabled = false
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    /// Nil until the first meal share asks; the row shows the default meanwhile.
    @AppStorage(MealShareLinkStyle.storageKey) private var mealShareLinkStyle: MealShareLinkStyle?
    @AppStorage(FoodMeasurementSettings.preferGramsByDefaultKey) private var preferGramsByDefault = false
    @AppStorage(MealPhotoSettings.saveToGalleryKey) private var saveMealPhotosToGallery = false
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage(WaterQuickAddPresets.key) private var waterQuickAddPresetsRaw = ""
    @AppStorage(WaterHealthSync.enabledKey) private var waterHealthSyncEnabled = false
    @AppStorage(FastingSettings.enabledKey) private var fastingTrackingEnabled = false
    @AppStorage(FastingSettings.defaultGoalMinutesKey) private var fastingDefaultGoalMinutes = FastingSettings.defaultGoalMinutes

    private var waterUnit: WaterUnit { WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit }

    // App-update state is owned by ContentView (it also drives the one-shot update
    // notification). It's forwarded here so the About section — now the last section
    // of Settings — can show the update row and the manual re-check.
    private let unreadUpdate: String?
    @AppStorage("readStoreUpdateVersion") private var readStoreUpdateVersion = ""
    @Binding private var updateState: AppUpdateState
    private let refreshUpdateState: () async -> Void
    private let settingsCategory: ProfileSettingsCategory?

    fileprivate init(
        updateState: Binding<AppUpdateState>,
        unreadUpdate: String? = nil,
        refreshUpdateState: @escaping () async -> Void,
        settingsCategory: ProfileSettingsCategory? = nil
    ) {
        self.unreadUpdate = unreadUpdate
        self._updateState = updateState
        self.refreshUpdateState = refreshUpdateState
        self.settingsCategory = settingsCategory
    }

    enum ActiveSheet: String, Identifiable {
        case editBirthday, editHeight, editWeight, editBodyFat, editGoalBodyFat, editGoalWeight, editCalories, editProtein, editCarbs, editFat
        var id: String { rawValue }
    }
    @State private var activeSheet: ActiveSheet?
    @State private var settingsPath: [ProfileSettingsCategory] = []
    @State private var assistantNavigator = VoiceAssistantNavigator.shared
    @State private var showExportDiary = false
    @State private var showImportDiary = false
    @State private var showDeleteConfirmation = false
    @State private var showClearFoodLogConfirmation = false
    @State private var showDeleteFoodRange = false
    @State private var showCalculationMethods = false
    @State private var showWaterGoalPicker = false
    @State private var showFastingGoalPicker = false
    @State private var showAutoMacroEditAlert = false
    @State private var showMaxPinnedAlert = false
    @State private var showInvalidGoalWeightAlert = false
    @State private var showDefaultGramsInfo = false
    @State private var showAdaptiveGoalsInfo = false
    @State private var showEnergyBurnInfo = false
    @State private var showWaterHealthDenied = false
    @State private var energyBurnToggleReverting = false
    @State private var isRecalculatingGoals = false
    @State private var isApplyingAdaptiveGoals = false
    @State private var showAdaptiveGoalAlert = false
    @State private var adaptiveGoalAlertTitle = ""
    @State private var adaptiveGoalAlertMessage = ""
    @State private var invalidGoalWeightMessage = ""
    @State private var selectedProvider: AIProvider = AIProviderSettings.selectedProvider
    @State private var selectedModel: String = AIProviderSettings.selectedModel
    @State private var apiKeyText: String = AIProviderSettings.apiKey(for: AIProviderSettings.selectedProvider) ?? ""
    @State private var customBaseURL: String = AIProviderSettings.customBaseURL(for: AIProviderSettings.selectedProvider) ?? ""
    @AppStorage("openRouterReasoningEffort") private var openRouterReasoningEffort: OpenRouterReasoningEffort = .auto
    @State private var maxResponseTokensText: String = String(AIProviderSettings.maxResponseTokens)
    @State private var requestTimeoutSecondsText: String = String(AIProviderSettings.requestTimeoutSeconds)
    @AppStorage(AIProviderSettings.geminiTimeoutSecondsKey) private var geminiTimeoutSeconds = 0
    @State private var showAPIKey = false
    @State private var separateTextProviderEnabled: Bool = AIProviderSettings.separateTextProviderEnabled
    @State private var selectedTextProvider: AIProvider = AIProviderSettings.selectedTextProvider
    @State private var selectedTextModel: String = AIProviderSettings.selectedTextModel
    @State private var textApiKeyText: String = AIProviderSettings.apiKey(for: AIProviderSettings.selectedTextProvider) ?? ""
    @State private var textBaseURL: String = AIProviderSettings.customBaseURL(for: AIProviderSettings.selectedTextProvider) ?? ""
    @State private var showTextAPIKey = false
    @State private var customAIInstructions: String = AIProviderSettings.userContext
    @State private var savedAIInstructions: String = AIProviderSettings.userContext
    @FocusState private var customInstructionsFocused: Bool
    @State private var fallbackEnabled: Bool = AIProviderSettings.fallbackEnabled
    @State private var selectedFallbackProvider: AIProvider = AIProviderSettings.selectedFallbackProvider
    @State private var selectedFallbackModel: String = AIProviderSettings.selectedFallbackModel
    @State private var fallbackApiKeyText: String = AIProviderSettings.apiKey(for: AIProviderSettings.selectedFallbackProvider) ?? ""
    @State private var fallbackBaseURL: String = AIProviderSettings.fallbackCustomBaseURL(for: AIProviderSettings.selectedFallbackProvider) ?? ""
    @State private var showFallbackAPIKey = false
    @State private var textFallbackEnabled: Bool = AIProviderSettings.textFallbackEnabled
    @State private var selectedTextFallbackProvider: AIProvider = AIProviderSettings.selectedTextFallbackProvider
    @State private var selectedTextFallbackModel: String = AIProviderSettings.selectedTextFallbackModel
    @State private var textFallbackApiKeyText: String = AIProviderSettings.apiKey(for: AIProviderSettings.selectedTextFallbackProvider) ?? ""
    @State private var textFallbackBaseURL: String = AIProviderSettings.fallbackCustomBaseURL(for: AIProviderSettings.selectedTextFallbackProvider) ?? ""
    @State private var showTextFallbackAPIKey = false
    @State private var localModelAvailabilityRevision = 0
    @State private var selectedSpeechProvider: SpeechProvider = SpeechSettings.selectedProvider
    @State private var selectedSpeechLanguage: SpeechLanguage = SpeechSettings.selectedLanguage(for: SpeechSettings.selectedProvider)
    @State private var speechApiKeyText: String = SpeechSettings.apiKey(for: SpeechSettings.selectedProvider) ?? ""
    @State private var showSpeechAPIKey = false
    @State private var speechFallbackEnabled: Bool = SpeechSettings.fallbackEnabled
    @State private var selectedSpeechFallbackProvider: SpeechProvider = SpeechSettings.selectedFallbackProvider
    @State private var selectedSpeechFallbackLanguage: SpeechLanguage = SpeechSettings.selectedLanguage(for: SpeechSettings.selectedFallbackProvider)
    @State private var speechFallbackApiKeyText: String = SpeechSettings.apiKey(for: SpeechSettings.selectedFallbackProvider) ?? ""
    @State private var showSpeechFallbackAPIKey = false

    private var heightMetric: Bool { heightUnitRaw == "cm" }
    private var weightMetric: Bool { weightUnitRaw == "kg" }

    // Height formatting
    private var heightDisplay: String {
        if heightMetric {
            return "\(Int(profile.heightCm)) cm"
        }
        // Round to the nearest inch — truncating shows 5'6" for a 170 cm / 5'7" pick.
        let totalInches = Int((profile.heightCm / 2.54).rounded())
        let feet = totalInches / 12
        let inches = totalInches % 12
        return "\(feet)'\(inches)\""
    }

    // Weight formatting
    private var weightDisplay: String {
        if weightMetric {
            return String(format: "%.1f kg", profile.weightKg)
        }
        return String(format: "%.1f lbs", profile.weightKg * 2.20462)
    }

    // Birthday formatting
    private var birthdayDisplay: String {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        return String(localized: "\(formatter.string(from: profile.birthday)) (age \(profile.age))")
    }

    // Goal weight display
    private var goalWeightDisplay: String {
        guard let gw = profile.goalWeightKg else { return "Not set" }
        if weightMetric {
            return String(format: "%.1f kg", gw)
        }
        return String(format: "%.1f lbs", gw * 2.20462)
    }

    /// Glanceable value for the Body Measurements row — the latest waist, or "Not set".
    private var bodyMeasurementsRowValue: String {
        guard let latest = bodyMeasurementStore.latestEntry else { return "Not set" }
        if let waist = latest.waistCm {
            return heightMetric ? String(format: "Waist %.0f cm", waist) : String(format: "Waist %.0f in", waist / 2.54)
        }
        return "Logged"
    }

    // Weekly change display
    private var weeklyChangeDisplay: String {
        let rate = profile.weeklyChangeKg ?? 0.5
        return WeightDisplayFormatter.weeklyChange(kilograms: rate, useMetric: weightMetric)
    }

    var body: some View {
        Group {
            if let settingsCategory {
                settingsList
                    .readableWidth()
                    .background(AppColors.appBackground)
                    .navigationTitle(Text(settingsCategory.title))
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar(.visible, for: .navigationBar)
            } else {
                NavigationStack(path: $settingsPath) {
                    settingsHub
                        .readableWidth()
                        .background(AppColors.appBackground)
                        .navigationDestination(for: ProfileSettingsCategory.self) { category in
                            if category == .aiAccess {
                                HostedAISettingsView()
                                    .readableWidth()
                                    .background(AppColors.appBackground)
                            } else if category == .voiceAssistant {
                                VoiceAssistantSettingsView()
                                    .readableWidth()
                                    .background(AppColors.appBackground)
                            } else {
                                ProfileView(
                                    updateState: $updateState,
                                    unreadUpdate: unreadUpdate,
                                    refreshUpdateState: refreshUpdateState,
                                    settingsCategory: category
                                )
                            }
                        }
                }
                .onChange(of: assistantNavigator.settingsRequest?.id) { _, _ in
                    applyAssistantSettingsRequest()
                }
                .onChange(of: settingsPath) { _, path in
                    assistantNavigator.settingsSection = path.last
                }
                .onAppear {
                    applyAssistantSettingsRequest()
                }
            }
        }
    }

    /// The voice assistant opens a Settings section (or the Settings list).
    private func applyAssistantSettingsRequest() {
        guard let request = assistantNavigator.takeSettingsRequest() else { return }
        settingsPath = request.map { [$0] } ?? []
    }

    private var settingsHub: some View {
        List {
            Section {
                ForEach(ProfileSettingsCategory.preferenceCases) { category in
                    ProfileSettingsCategoryRow(category: category)
                }
            }
            .listRowBackground(AppColors.appCard)

            Section {
                ForEach(ProfileSettingsCategory.appInfoCases) { category in
                    if category == .appUpdates && unreadUpdate != nil {
                        ProfileSettingsCategoryRow(category: category)
                            .badge(Text(verbatim: "●").foregroundColor(AppColors.calorie))
                            .accessibilityValue(Text("Update Available"))
                    } else {
                        ProfileSettingsCategoryRow(category: category)
                    }
                }
            }
            .listRowBackground(AppColors.appCard)

            AboutFooterSection()

            Color.clear
                .frame(height: 72)
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .toolbar(.hidden, for: .navigationBar)
    }

    private var settingsList: some View {
            List {
                // Section 1: Personal Info
                if settingsCategory == .personalInfo {
                Section {
                    Picker(selection: profileBinding.gender) {
                        Text("Male").tag(Gender.male)
                        Text("Female").tag(Gender.female)
                        Text("Other").tag(Gender.other)
                    } label: {
                        Label {
                            Text("Gender")
                        } icon: {
                            Image(systemName: profile.gender.icon)
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
                    .onChange(of: profile.gender) { _, _ in saveProfile() }

                    ProfileInfoRow(icon: "birthday.cake", label: "Birthday", value: birthdayDisplay) {
                        activeSheet = .editBirthday
                    }

                    ProfileInfoRow(icon: "ruler", label: "Height", value: heightDisplay) {
                        activeSheet = .editHeight
                    }

                    ProfileInfoRow(icon: "scalemass", label: "Weight", value: weightDisplay) {
                        activeSheet = .editWeight
                    }

                    ProfileInfoRow(
                        icon: "percent",
                        label: "Body Fat",
                        value: profile.bodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set")
                    ) {
                        activeSheet = .editBodyFat
                    }

                    // Only surface the goal row to users who have a current
                    // body-fat value — feature was scoped to "skippable, no
                    // math impact, only visible if the user opted in to the
                    // body-fat track in onboarding (or set one later here)."
                    if profile.bodyFatPercentage != nil {
                        ProfileInfoRow(
                            icon: "target",
                            label: "Goal Body Fat",
                            value: profile.goalBodyFatPercentage?.formatted(.percent.precision(.fractionLength(0...1))) ?? String(localized: "Not set")
                        ) {
                            activeSheet = .editGoalBodyFat
                        }
                    }

                    // Optional tape-measure circumferences. Extra signal for the AI goal calc +
                    // Coach (waist-to-hip, waist-to-height, Navy body-fat %, frame). Never edits BMR.
                    NavigationLink {
                        BodyMeasurementsDetailView(gender: profile.gender, heightCm: profile.heightCm)
                    } label: {
                        Label {
                            HStack {
                                Text("Body Measurements")
                                Spacer()
                                Text(bodyMeasurementsRowValue)
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "ruler")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    let allergenSummary = profile.configuredAllergenSensitivities.joined(separator: ", ")
                    NavigationLink {
                        AllergenSensitivitiesDetailView(current: profile.configuredAllergenSensitivities) { values in
                            profile.allergenSensitivities = values
                            saveProfile()
                        }
                    } label: {
                        Label {
                            HStack {
                                Text("Allergen sensitivities")
                                Spacer()
                                Text(allergenSummary.isEmpty ? "Not set" : allergenSummary)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "exclamationmark.triangle")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 2: Goal plan and automation. Daily nutrition targets live in a
                // separate card below so this section stays easy to scan.
                if settingsCategory == .goalsNutrition {
                Section {
                    Picker(selection: profileBinding.goal) {
                        ForEach(WeightGoal.allCases, id: \.self) { goal in
                            Text(goal.displayName).tag(goal)
                        }
                    } label: {
                        Label {
                            Text("Weight Goal")
                        } icon: {
                            Image(systemName: profile.goal.icon)
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
                    .onChange(of: profile.goal) { _, newValue in
                        if newValue == .maintain {
                            profile.weeklyChangeKg = nil
                            profile.goalWeightKg = nil
                        } else {
                            if profile.weeklyChangeKg == nil {
                                profile.weeklyChangeKg = 0.5
                            }
                            // Clear goal weight if it no longer matches the new direction
                            // (e.g., switching from Lose to Gain with an old target below current weight).
                            if let gw = profile.goalWeightKg {
                                let losingPastTarget = newValue == WeightGoal.lose && gw >= profile.weightKg
                                let gainingPastTarget = newValue == WeightGoal.gain && gw <= profile.weightKg
                                if losingPastTarget || gainingPastTarget {
                                    profile.goalWeightKg = nil
                                }
                            }
                        }
                        saveProfile()
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Picker(selection: profileBinding.activityLevel) {
                            ForEach(ActivityLevel.allCases, id: \.self) { level in
                                Text(level.displayName).tag(level)
                            }
                        } label: {
                            Label {
                                Text("Activity Level")
                            } icon: {
                                Image(systemName: profile.activityLevel.icon)
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)

                        Text(profile.activityLevel.subtitle)
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                            .padding(.leading, 34)
                    }
                    .onChange(of: profile.activityLevel) { _, _ in saveProfile() }

                    if profile.goal != .maintain {
                        Picker(selection: Binding(
                            get: { profile.weeklyChangeKg ?? 0.5 },
                            set: { profile.weeklyChangeKg = $0; saveProfile() }
                        )) {
                            Text("Slow (\(WeightDisplayFormatter.weeklyChange(kilograms: 0.25, useMetric: weightMetric, period: "wk")))").tag(0.25)
                            Text("Moderate (\(WeightDisplayFormatter.weeklyChange(kilograms: 0.5, useMetric: weightMetric, period: "wk")))").tag(0.5)
                            Text("Fast (\(WeightDisplayFormatter.weeklyChange(kilograms: 1.0, useMetric: weightMetric, period: "wk")))").tag(1.0)
                        } label: {
                            Label {
                                Text("Weekly Change")
                            } icon: {
                                Image(systemName: "gauge.with.dots.needle.33percent")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)

                        ProfileInfoRow(
                            icon: "flag.checkered",
                            label: "Goal Weight",
                            value: goalWeightDisplay
                        ) {
                            activeSheet = .editGoalWeight
                        }
                    }

                    HStack {
                        Label {
                            Text("Adaptive Goals")
                        } icon: {
                            Image(systemName: "chart.line.uptrend.xyaxis")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        if isApplyingAdaptiveGoals {
                            ProgressView()
                        }
                        Button {
                            showAdaptiveGoalsInfo = true
                        } label: {
                            Image(systemName: "info.circle")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("About Adaptive Goals")

                        Toggle("", isOn: $adaptiveGoalsEnabled)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(isApplyingAdaptiveGoals)
                            .onChange(of: adaptiveGoalsEnabled) { oldValue, enabled in
                                handleAdaptiveGoalsToggle(enabled, wasEnabled: oldValue)
                            }
                    }

                    HStack {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Energy Burn")
                                if !healthKitEnabled {
                                    Text("Needs Apple Health")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        } icon: {
                            Image(systemName: "flame")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Button {
                            showEnergyBurnInfo = true
                        } label: {
                            Image(systemName: "info.circle")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("About Energy Burn")

                        Toggle("", isOn: $energyBurnEnabled)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(isRecalculatingGoals)
                            .onChange(of: energyBurnEnabled) { _, enabled in
                                handleEnergyBurnToggle(enabled)
                            }
                    }

                }
                .listRowBackground(AppColors.appCard)

                Section("Daily Targets") {
                    CalorieRangeSettings()
                    lockableGoalRow(
                        icon: "flame",
                        label: "Calories",
                        valueText: energyUnit.format(kcal: profile.effectiveCalories),
                        macro: nil,
                        sheet: .editCalories
                    )

                    MaintenanceEstimateRow(profile: profile)

                    lockableGoalRow(icon: "p.circle", label: "Protein", valueText: "\(profile.effectiveProtein)g", macro: .protein, sheet: .editProtein)
                    lockableGoalRow(icon: "c.circle", label: "Carbs", valueText: "\(profile.effectiveCarbs)g", macro: .carbs, sheet: .editCarbs)
                    lockableGoalRow(icon: "f.circle", label: "Fat", valueText: "\(profile.effectiveFat)g", macro: .fat, sheet: .editFat)

                    NavigationLink {
                        OptionalNutrientGoalsSettingsView(profile: profile)
                    } label: {
                        Label {
                            HStack {
                                Text("Other Nutrients")
                                Spacer()
                                Text("Sugar, Fiber, Sodium")
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "list.bullet.clipboard")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    Button {
                        recalculateGoalsNow()
                    } label: {
                        Label {
                            HStack {
                                Text("Recalculate Goals")
                                Spacer()
                                if isRecalculatingGoals {
                                    ProgressView()
                                } else if goalsNeedRecalc {
                                    // Soft nudge: a goal input changed since the last recalc. A CTA
                                    // on the row's right edge, not a wrapped line below it.
                                    Text("Tap to update")
                                        .font(.caption)
                                        .foregroundStyle(AppColors.calorie)
                                }
                            }
                        } icon: {
                            Image(systemName: "arrow.clockwise")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                    .disabled(isRecalculatingGoals)

                    if isRecalculatingGoals {
                        WaitingFactCard()
                    }

                    Button {
                        showCalculationMethods = true
                    } label: {
                        Label {
                            Text("Calculation Methods")
                        } icon: {
                            Image(systemName: "book")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)
                }

                // Section 3: Display and input preferences. Tracking features are grouped
                // separately below so the card does not read as one long control wall.
                if settingsCategory == .appPreferences {
                Section {
                    HomeShortcutVisibilitySettings()
                    Toggle(isOn: $hapticsEnabled) {
                        Label {
                            Text("Haptics", tableName: "Haptics")
                        } icon: {
                            Image(systemName: "waveform")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.haptics")
                    FudCameraSettingsRows()
                    Picker(selection: $appearanceMode) {
                        Text("System").tag("system")
                        Text("Light").tag("light")
                        Text("Dark").tag("dark")
                        Text("Dark gray").tag("darkGray")
                    } label: {
                        Label {
                            Text("Appearance")
                        } icon: {
                            Image(systemName: "circle.lefthalf.filled")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    Picker(selection: $appThemeColorRaw) {
                        ForEach(AppThemeColor.allCases) { themeColor in
                            Label {
                                Text(themeColor.displayName)
                            } icon: {
                                Image(uiImage: themeColor.menuSwatchImage)
                            }
                            .tag(themeColor.rawValue)
                        }
                    } label: {
                        Label {
                            Text("Theme Color")
                        } icon: {
                            Image(systemName: "paintpalette.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    HStack {
                        Label {
                            HStack(spacing: 6) {
                                Text("Default to Grams")
                                Button {
                                    showDefaultGramsInfo = true
                                } label: {
                                    Image(systemName: "info.circle")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("About Default to Grams")
                            }
                        } icon: {
                            Image(systemName: "scalemass")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Default to Grams", isOn: $preferGramsByDefault)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Label {
                                Text("Save to Photos")
                            } icon: {
                                Image(systemName: "square.and.arrow.down")
                                    .foregroundStyle(AppColors.calorie)
                            }
                            Spacer()
                            Toggle("Save to Photos", isOn: $saveMealPhotosToGallery)
                                .labelsHidden()
                                .tint(AppColors.calorie)
                        }
                        Text("Also save meal photos to your gallery when logging")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .padding(.leading, 32)
                    }

                    Picker(selection: $weekStartsOnMonday) {
                        Text("Sunday").tag(false)
                        Text("Monday").tag(true)
                    } label: {
                        Label {
                            Text("Week Starts On")
                        } icon: {
                            Image(systemName: "calendar")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)

                    Picker(selection: $energyUnit) {
                        ForEach(EnergyUnit.allCases) { unit in
                            Text(unit.title).tag(unit)
                        }
                    } label: {
                        Label {
                            Text("Energy Unit")
                        } icon: {
                            Image(systemName: "flame")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(.secondary)
                    .accessibilityIdentifier("settings.energyUnit")
                    .accessibilityValue(Text(energyUnit.title))
                    .onChange(of: energyUnit) { _, _ in
                        // Widgets, the Watch and the scheduled daily summary render
                        // calorie text ahead of time, so refresh them in the new unit.
                        WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                        if UserDefaults.standard.bool(forKey: "notificationsEnabled") {
                            notificationManager.rescheduleDataDependentNotifications(
                                foodStore: foodStore, weightStore: weightStore, bodyFatStore: bodyFatStore, profile: profile
                            )
                        }
                    }

                    HealthInsightsSettingsRows()

                    VStack(alignment: .leading, spacing: 4) {
                        Picker(selection: Binding(
                            get: { mealShareLinkStyle ?? .defaultStyle },
                            set: { mealShareLinkStyle = $0 }
                        )) {
                            ForEach(MealShareLinkStyle.allCases) { style in
                                Text(style.title).tag(style)
                            }
                        } label: {
                            Label {
                                Text("Share Links")
                            } icon: {
                                Image(systemName: "link")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .accessibilityIdentifier("settings.mealShareLinkStyle")
                        Text((mealShareLinkStyle ?? .defaultStyle).detail)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .padding(.leading, 32)
                    }

                    NavigationLink {
                        QuickActionsSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Quick Actions")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "bolt.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        AddMenuSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("+ Menu")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "plus.circle.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        ProductInfoSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Product Information")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "barcode")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    NavigationLink {
                        TabBarSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Tab Bar")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        } icon: {
                            Image(systemName: "dock.rectangle")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .accessibilityIdentifier("settings.tabBar")

                }
                .listRowBackground(AppColors.appCard)
                }

                // Tracking first, then the notification sections, so one page holds the
                // features and the reminders that depend on them (#432).
                if settingsCategory == .trackingNotifications {
                Section {
                    if WrappedSeason.isInSeason(.now, calendar: .current) {
                        WrappedSettingsToggle()
                    }

                    NavigationLink {
                        MealTimeSettingsView()
                    } label: {
                        Label {
                            HStack {
                                Text("Meal Times")
                                Spacer()
                                Text("Customize")
                                    .foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "clock")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }

                    HStack {
                        Label {
                            Text("Water Tracking")
                        } icon: {
                            Image(systemName: "drop.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Water Tracking", isOn: $waterTrackingEnabled)
                            .accessibilityIdentifier("settings.water.enabled")
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .onChange(of: waterTrackingEnabled) { _, isEnabled in
                                if !isEnabled {
                                    notificationManager.scheduleWaterReminder(enabled: false, hour: 14, minute: 0)
                                    UserDefaults.standard.set(false, forKey: WaterSettings.reminderEnabledKey)
                                    // Taps still waiting from the widget's + button are dropped
                                    // with the feature, not saved when it is switched back on.
                                    WidgetWaterQuickAdd.removeAll()
                                }
                                WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                            }
                    }

                    if waterTrackingEnabled {
                        Button {
                            showWaterGoalPicker = true
                        } label: {
                            HStack {
                                Label {
                                    Text("Daily Water Goal")
                                } icon: {
                                    Image(systemName: "target")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                .foregroundStyle(.primary)
                                Spacer()
                                Text(waterUnit.formatted(milliliters: waterDailyGoal))
                                    .foregroundStyle(.secondary)
                                Image(systemName: "chevron.right")
                                    .font(.caption)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)

                        Picker(selection: $waterUnitRaw) {
                            ForEach(WaterUnit.allCases) { unit in
                                Text("\(unit.title) (\(unit.symbol))").tag(unit.rawValue)
                            }
                        } label: {
                            Label {
                                Text("Water Unit")
                            } icon: {
                                Image(systemName: "ruler")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .onChange(of: waterUnitRaw) { _, _ in
                            WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                        }

                        NavigationLink {
                            WaterQuickAddSettingsView(unit: waterUnit)
                        } label: {
                            Label {
                                HStack {
                                    Text("Quick Add Amounts")
                                    Spacer()
                                    Text(WaterQuickAddPresets.summary(
                                        WaterQuickAddPresets.decode(waterQuickAddPresetsRaw),
                                        unit: waterUnit
                                    ))
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                                }
                            } icon: {
                                Image(systemName: "drop.circle")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .accessibilityIdentifier("settings.water.quickAdd")
                    }

                    HStack {
                        Label {
                            Text("Fasting Tracking")
                        } icon: {
                            Image(systemName: "timer")
                                .foregroundStyle(AppColors.calorie)
                        }
                        Spacer()
                        Toggle("Fasting Tracking", isOn: $fastingTrackingEnabled)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .onChange(of: fastingTrackingEnabled) { _, isEnabled in
                                if !isEnabled {
                                    // Disabling tracking must never discard an in-progress
                                    // session. Complete it now so it remains in history and
                                    // no longer blocks food logging while tracking is off.
                                    _ = fastingStore.endActive()
                                    notificationManager.cancelFastingGoal()
                                }
                            }
                    }

                    if fastingTrackingEnabled {
                        Button {
                            showFastingGoalPicker = true
                        } label: {
                            HStack {
                                Label {
                                    Text("Default Fasting Goal")
                                } icon: {
                                    Image(systemName: "target")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                .foregroundStyle(.primary)
                                Spacer()
                                Text(FastingDurationFormatter.goal(minutes: fastingDefaultGoalMinutes))
                                    .foregroundStyle(.secondary)
                                Image(systemName: "chevron.right")
                                    .font(.caption)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)
                    }

                }
                .listRowBackground(AppColors.appCard)

                NotificationSettingsSections()
                }

                if settingsCategory == .aiProviders {
                Section {
                        AISettingsSubsectionHeader(
                            title: "Primary AI",
                            systemImage: "sparkles",
                            infoTopic: .primaryAI
                        )

                        Picker(selection: $selectedProvider) {
                            ForEach(AIProvider.visionProviders) { provider in
                                Label {
                                    Text(provider.displayName)
                                } icon: {
                                    AIProviderBrandIcon(provider: provider)
                                }
                                .tag(provider)
                            }
                        } label: {
                            Label {
                                Text("Provider")
                            } icon: {
                                AIProviderBrandIcon(provider: selectedProvider)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .accessibilityIdentifier("settings.ai.primaryProvider")
                        .accessibilityValue(Text(selectedProvider.rawValue))
                        .id("primary-provider-\(localModelAvailabilityRevision)")
                        .onChange(of: selectedProvider) { _, newProvider in
                            selectedModel = AIProviderSettings.switchPrimaryProvider(to: newProvider)
                            apiKeyText = AIProviderSettings.apiKey(for: newProvider) ?? ""
                            customBaseURL = AIProviderSettings.customBaseURL(for: newProvider) ?? ""
                        }

                        if selectedProvider == .appleIntelligence {
                            appleIntelligenceAvailabilityRow
                        }

                        if selectedProvider.supportsCustomModelName {
                            // Free-form TextField for any model ID, with optional preset suggestions menu
                            // (e.g., OpenRouter has presets but lets user type any of openrouter.ai/models).
                            HStack {
                                Label {
                                    Text("Model")
                                } icon: {
                                    Image(systemName: "brain")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                TextField(
                                    primaryModelPlaceholder,
                                    text: $selectedModel
                                )
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .onChange(of: selectedModel) { _, newModel in
                                        AIProviderSettings.selectedModel = newModel
                                    }
                                if !selectedProvider.models.isEmpty {
                                    Menu {
                                        ForEach(selectedProvider.models, id: \.self) { model in
                                            Button(model) {
                                                selectedModel = model
                                                AIProviderSettings.selectedModel = model
                                            }
                                        }
                                    } label: {
                                        Image(systemName: "list.bullet.circle")
                                            .foregroundStyle(AppColors.calorie)
                                    }
                                }
                            }
                        } else {
                            Picker(selection: $selectedModel) {
                                ForEach(selectedProvider.models, id: \.self) { model in
                                    Text(model).tag(model)
                                }
                            } label: {
                                Label {
                                    Text("Model")
                                } icon: {
                                    Image(systemName: "brain")
                                        .foregroundStyle(AppColors.calorie)
                                }
                            }
                            .pickerStyle(.menu)
                            .tint(.secondary)
                            .onAppear {
                                if !selectedProvider.models.contains(selectedModel) {
                                    selectedModel = selectedProvider.defaultModel
                                    AIProviderSettings.selectedModel = selectedModel
                                }
                            }
                            .onChange(of: selectedModel) { _, newModel in
                                AIProviderSettings.selectedModel = newModel
                            }
                        }

                        if selectedProvider.requiresAPIKey {
                            HStack {
                                Label {
                                    Text("API Key")
                                } icon: {
                                    Image(systemName: "key.fill")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                Group {
                                    if showAPIKey {
                                        TextField(selectedProvider.apiKeyPlaceholder, text: $apiKeyText)
                                    } else {
                                        SecureField(selectedProvider.apiKeyPlaceholder, text: $apiKeyText)
                                    }
                                }
                                .textFieldStyle(.plain)
                                .multilineTextAlignment(.trailing)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .onChange(of: apiKeyText) { _, newValue in
                                    let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                                    AIProviderSettings.setAPIKey(t.isEmpty ? nil : t, for: selectedProvider)
                                }
                                Button {
                                    showAPIKey.toggle()
                                } label: {
                                    Image(systemName: showAPIKey ? "eye.fill" : "eye.slash.fill")
                                        .foregroundStyle(.secondary)
                                        .font(.system(size: 14))
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if selectedProvider == .ollama || selectedProvider.requiresCustomEndpoint {
                            HStack {
                                Label {
                                    Text(selectedProvider.requiresCustomEndpoint ? "Base URL" : "Server URL")
                                } icon: {
                                    Image(systemName: "link")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                TextField(
                                    selectedProvider.requiresCustomEndpoint
                                        ? "https://your-endpoint.com/v1"
                                        : selectedProvider.baseURL,
                                    text: $customBaseURL
                                )
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .keyboardType(.URL)
                                    .onChange(of: customBaseURL) { _, newValue in
                                        let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                                        AIProviderSettings.setCustomBaseURL(t.isEmpty ? nil : t, for: selectedProvider)
                                        reconcileImageFallbackModelIfDuplicate()
                                        reconcileTextFallbackModelIfDuplicate()
                                    }
                            }

                            HStack {
                                Label {
                                    Text("Request Timeout")
                                } icon: {
                                    Image(systemName: "timer")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                requestTimeoutInput
                                Text("sec")
                                    .foregroundStyle(.secondary)
                            }
                        }

                        if selectedProvider == .gemini
                            || (separateTextProviderEnabled && selectedTextProvider == .gemini)
                            || (fallbackEnabled && selectedFallbackProvider == .gemini)
                            || (textFallbackEnabled && selectedTextFallbackProvider == .gemini) {
                            Picker("Gemini request timeout", selection: $geminiTimeoutSeconds) {
                                Text("System default").tag(0)
                                ForEach([120, 180, 300, 600], id: \.self) { seconds in
                                    Text(verbatim: Duration.seconds(seconds).formatted(.units(allowed: [.minutes]))).tag(seconds)
                                }
                            }
                        }
                        if selectedProvider == .openrouter
                            || (separateTextProviderEnabled && selectedTextProvider == .openrouter)
                            || (fallbackEnabled && selectedFallbackProvider == .openrouter)
                            || (textFallbackEnabled && selectedTextFallbackProvider == .openrouter) {
                            Picker("OpenRouter Reasoning Effort", selection: $openRouterReasoningEffort) {
                                ForEach(OpenRouterReasoningEffort.allCases) { effort in
                                    Text(effort.title).tag(effort)
                                }
                            }
                            Text("Applies to all OpenRouter requests. Supported levels vary by model. Higher effort may take longer and cost more. Auto keeps the model default; incomplete responses retry with Low.")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }

                        // The shared limit already applies to compatible fallback requests, too.
                        if selectedProvider.apiFormat != .gemini
                            || (separateTextProviderEnabled && selectedTextProvider.apiFormat != .gemini)
                            || (fallbackEnabled && selectedFallbackProvider.apiFormat != .gemini)
                            || (textFallbackEnabled && selectedTextFallbackProvider.apiFormat != .gemini) {
                            HStack {
                                Label {
                                    Text("Max Response Tokens")
                                } icon: {
                                    Image(systemName: "text.append")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                maxResponseTokensInput
                            }
                        }

                        Label(
                            LocalModelStrings.text(
                                "settings.onDeviceModel",
                                defaultValue: "On-Device Model"
                            ),
                            systemImage: "iphone.gen3.radiowaves.left.and.right"
                        )
                            .font(.system(.subheadline, design: .rounded, weight: .bold))
                            .foregroundStyle(AppColors.calorie)
                            .textCase(.uppercase)
                            .accessibilityAddTraits(.isHeader)

                        Gemma4ModelSettingsView(onAvailabilityChange: refreshLocalAIModels)
                        Gemma4ModelSettingsView(modelManager: .e4b, onAvailabilityChange: refreshLocalAIModels)

                        AISettingsSubsectionHeader(
                            title: "Text AI",
                            systemImage: "text.bubble.fill",
                            infoTopic: .textAI
                        )

                    Toggle(isOn: $separateTextProviderEnabled) {
                        Label {
                            Text("Use Separate Text Provider")
                        } icon: {
                            Image(systemName: "text.bubble.fill")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.ai.useSeparateText")
                    .onChange(of: separateTextProviderEnabled) { _, isEnabled in
                        AIProviderSettings.separateTextProviderEnabled = isEnabled
                    }

                    if separateTextProviderEnabled {
                        Menu {
                            ForEach(AIProvider.textProviders) { provider in
                                Button {
                                    selectedTextProvider = provider
                                } label: {
                                    if provider == selectedTextProvider {
                                        Label(provider.displayName, systemImage: "checkmark")
                                    } else {
                                        Text(provider.displayName)
                                    }
                                }
                                .accessibilityIdentifier("settings.ai.textOption." + provider.rawValue)
                            }
                        } label: {
                            LabeledContent {
                                Text(selectedTextProvider.displayName)
                            } label: {
                                Label { Text("Provider") } icon: { AIProviderBrandIcon(provider: selectedTextProvider) }
                            }
                        }
                        .tint(.secondary)
                        .accessibilityIdentifier("settings.ai.textProvider")
                        .accessibilityValue(Text(selectedTextProvider.rawValue))
                        .id("text-provider-\(localModelAvailabilityRevision)")
                        .onChange(of: selectedTextProvider) { _, newProvider in
                            AIProviderSettings.selectedTextProvider = newProvider
                            selectedTextModel = newProvider.defaultTextModel
                            AIProviderSettings.selectedTextModel = selectedTextModel
                            textApiKeyText = AIProviderSettings.apiKey(for: newProvider) ?? ""
                            textBaseURL = AIProviderSettings.customBaseURL(for: newProvider) ?? ""
                        }

                        if selectedTextProvider == .appleIntelligence {
                            HStack {
                                Label("Model", systemImage: "brain")
                                Spacer()
                                Text(selectedTextProvider.defaultTextModel)
                                    .accessibilityIdentifier("settings.ai.systemTextModel")
                                    .foregroundStyle(.secondary)
                            }

                            appleIntelligenceAvailabilityRow
                        } else if selectedTextProvider.supportsCustomModelName {
                            HStack {
                                Label("Model", systemImage: "brain")
                                Spacer()
                                TextField(textModelPlaceholder, text: $selectedTextModel)
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .onChange(of: selectedTextModel) { _, newModel in
                                        AIProviderSettings.selectedTextModel = newModel
                                    }
                                if !selectedTextProvider.textModels.isEmpty {
                                    Menu {
                                        ForEach(selectedTextProvider.textModels, id: \.self) { model in
                                            Button(model) {
                                                selectedTextModel = model
                                                AIProviderSettings.selectedTextModel = model
                                            }
                                        }
                                    } label: {
                                        Image(systemName: "list.bullet.circle")
                                            .foregroundStyle(AppColors.calorie)
                                    }
                                }
                            }
                        } else {
                            Picker(selection: $selectedTextModel) {
                                ForEach(selectedTextProvider.textModels, id: \.self) { model in
                                    Text(model).tag(model)
                                }
                            } label: {
                                Label("Model", systemImage: "brain")
                            }
                            .pickerStyle(.menu)
                            .tint(.secondary)
                            .accessibilityIdentifier("settings.ai.textModel")
                            .accessibilityValue(Text(selectedTextModel))
                            .onAppear {
                                if !selectedTextProvider.textModels.contains(selectedTextModel) {
                                    selectedTextModel = selectedTextProvider.defaultTextModel
                                    AIProviderSettings.selectedTextModel = selectedTextModel
                                }
                            }
                            .onChange(of: selectedTextModel) { _, newModel in
                                AIProviderSettings.selectedTextModel = newModel
                            }
                        }

                        if selectedTextProvider.requiresAPIKey {
                            HStack {
                                Label("API Key", systemImage: "key.fill")
                                Spacer()
                                Group {
                                    if showTextAPIKey {
                                        TextField(selectedTextProvider.apiKeyPlaceholder, text: $textApiKeyText)
                                    } else {
                                        SecureField(selectedTextProvider.apiKeyPlaceholder, text: $textApiKeyText)
                                    }
                                }
                                .textFieldStyle(.plain)
                                .multilineTextAlignment(.trailing)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .onChange(of: textApiKeyText) { _, newValue in
                                    let trimmed = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                                    AIProviderSettings.setAPIKey(trimmed.isEmpty ? nil : trimmed, for: selectedTextProvider)
                                }
                                Button {
                                    showTextAPIKey.toggle()
                                } label: {
                                    Image(systemName: showTextAPIKey ? "eye.fill" : "eye.slash.fill")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if selectedTextProvider == .ollama || selectedTextProvider.requiresCustomEndpoint {
                            HStack {
                                Label(
                                    selectedTextProvider.requiresCustomEndpoint ? "Base URL" : "Server URL",
                                    systemImage: "link"
                                )
                                Spacer()
                                TextField(
                                    selectedTextProvider.requiresCustomEndpoint
                                        ? "https://your-endpoint.com/v1"
                                        : selectedTextProvider.baseURL,
                                    text: $textBaseURL
                                )
                                .textFieldStyle(.plain)
                                .multilineTextAlignment(.trailing)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .keyboardType(.URL)
                                .onChange(of: textBaseURL) { _, newValue in
                                    let trimmed = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                                    AIProviderSettings.setCustomBaseURL(trimmed.isEmpty ? nil : trimmed, for: selectedTextProvider)
                                    reconcileTextFallbackModelIfDuplicate()
                                }
                            }

                            if !selectedProvider.usesConfigurableRequestTimeout {
                                HStack {
                                    Label("Request Timeout", systemImage: "timer")
                                    Spacer()
                                    requestTimeoutInput
                                    Text("sec").foregroundStyle(.secondary)
                                }
                            }
                        }
                    }

                        AISettingsSubsectionHeader(
                            title: "Text AI Fallback",
                            systemImage: "text.bubble.fill",
                            infoTopic: .textFallback
                        )
                        textFallbackSettingsRows

                        AISettingsSubsectionHeader(
                            title: "Image AI Fallback",
                            systemImage: "photo.badge.arrow.down",
                            infoTopic: .imageFallback
                        )

                        Toggle(isOn: $fallbackEnabled) {
                            Label {
                                Text("Enable Image Fallback")
                            } icon: {
                                Image(systemName: "arrow.triangle.2.circlepath")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .tint(AppColors.calorie)
                        .onChange(of: fallbackEnabled) { _, newValue in
                            AIProviderSettings.fallbackEnabled = newValue
                        }

                        if fallbackEnabled {
                            // Fallback provider list shows all currently available vision providers;
                            // the same provider as primary IS allowed
                            // (so e.g. Gemini Pro primary + Gemini Flash fallback works for capacity diversity).
                            // The collision is handled at the model layer below + at the runtime check in
                            // AIProviderSettings.currentImageFallbackConfig.
                            Picker(selection: $selectedFallbackProvider) {
                                ForEach(AIProvider.visionProviders) { provider in
                                    Label {
                                        Text(provider.displayName)
                                    } icon: {
                                        AIProviderBrandIcon(provider: provider)
                                    }
                                    .tag(provider)
                                }
                            } label: {
                                Label {
                                    Text("Provider")
                                } icon: {
                                    AIProviderBrandIcon(provider: selectedFallbackProvider)
                                }
                            }
                            .pickerStyle(.menu)
                            .tint(.secondary)
                            .id("image-fallback-provider-\(localModelAvailabilityRevision)")
                            .onChange(of: selectedFallbackProvider) { _, newProvider in
                                selectFallbackProvider(newProvider)
                            }

                            if selectedFallbackProvider == .appleIntelligence {
                                appleIntelligenceAvailabilityRow
                            }

                            if selectedFallbackProvider.supportsCustomModelName {
                                // Free-form TextField + preset Menu, mirrors primary AI Provider section.
                                // When fallback provider == primary, the preset menu hides the primary's model.
                                HStack {
                                    Label {
                                        Text("Model")
                                    } icon: {
                                        Image(systemName: "brain")
                                            .foregroundStyle(AppColors.calorie)
                                    }
                                    Spacer()
                                    TextField(
                                        fallbackModelPlaceholder,
                                        text: $selectedFallbackModel
                                    )
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .onChange(of: selectedFallbackModel) { _, newModel in
                                        AIProviderSettings.selectedFallbackModel = newModel
                                    }
                                    if !fallbackModelPresetOptions.isEmpty {
                                        Menu {
                                            ForEach(fallbackModelPresetOptions, id: \.self) { model in
                                                Button(model) {
                                                    selectedFallbackModel = model
                                                    AIProviderSettings.selectedFallbackModel = model
                                                }
                                            }
                                        } label: {
                                            Image(systemName: "list.bullet.circle")
                                                .foregroundStyle(AppColors.calorie)
                                        }
                                    }
                                }
                            } else {
                                // Same provider + same server → exclude the primary's model so
                                // user can't accidentally pick an identical config.
                                let modelOptions: [String] = {
                                    if fallbackSharesPrimaryServer {
                                        return selectedFallbackProvider.models.filter { $0 != selectedModel }
                                    }
                                    return selectedFallbackProvider.models
                                }()
                                if !modelOptions.isEmpty {
                                    Picker(selection: $selectedFallbackModel) {
                                        ForEach(modelOptions, id: \.self) { model in
                                            Text(model).tag(model)
                                        }
                                    } label: {
                                        Label {
                                            Text("Model")
                                        } icon: {
                                            Image(systemName: "brain")
                                                .foregroundStyle(AppColors.calorie)
                                        }
                                    }
                                    .pickerStyle(.menu)
                                    .tint(.secondary)
                                    .onChange(of: selectedFallbackModel) { _, newModel in
                                        AIProviderSettings.selectedFallbackModel = newModel
                                    }
                                    .onAppear {
                                        if !modelOptions.contains(selectedFallbackModel),
                                           let first = modelOptions.first {
                                            selectedFallbackModel = first
                                            AIProviderSettings.selectedFallbackModel = first
                                        }
                                    }
                                }
                            }

                            if selectedFallbackProvider.requiresAPIKey {
                                HStack {
                                    Label {
                                        Text("API Key")
                                    } icon: {
                                        Image(systemName: "key.fill")
                                            .foregroundStyle(AppColors.calorie)
                                    }
                                    Spacer()
                                    Group {
                                        if showFallbackAPIKey {
                                            TextField(selectedFallbackProvider.apiKeyPlaceholder, text: $fallbackApiKeyText)
                                        } else {
                                            SecureField(selectedFallbackProvider.apiKeyPlaceholder, text: $fallbackApiKeyText)
                                        }
                                    }
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .onChange(of: fallbackApiKeyText) { _, newValue in
                                        AIProviderSettings.setAPIKey(newValue.isEmpty ? nil : newValue, for: selectedFallbackProvider)
                                    }
                                    Button {
                                        showFallbackAPIKey.toggle()
                                    } label: {
                                        Image(systemName: showFallbackAPIKey ? "eye.fill" : "eye.slash.fill")
                                            .foregroundStyle(.secondary)
                                            .font(.system(size: 14))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }

                            if selectedFallbackProvider == .ollama || selectedFallbackProvider.requiresCustomEndpoint {
                                HStack {
                                    Label {
                                        Text(selectedFallbackProvider.requiresCustomEndpoint ? "Base URL" : "Server URL")
                                    } icon: {
                                        Image(systemName: "link")
                                            .foregroundStyle(AppColors.calorie)
                                    }
                                    Spacer()
                                    TextField(
                                        selectedFallbackProvider.requiresCustomEndpoint
                                            ? "https://your-endpoint.com/v1"
                                            : selectedFallbackProvider.baseURL,
                                        text: $fallbackBaseURL
                                    )
                                    .textFieldStyle(.plain)
                                    .multilineTextAlignment(.trailing)
                                    .autocorrectionDisabled()
                                    .textInputAutocapitalization(.never)
                                    .keyboardType(.URL)
                                    .onChange(of: fallbackBaseURL) { _, newValue in
                                        let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                                        AIProviderSettings.setFallbackCustomBaseURL(t.isEmpty ? nil : t, for: selectedFallbackProvider)
                                        reconcileImageFallbackModelIfDuplicate()
                                    }
                                }

                                if !selectedProvider.usesConfigurableRequestTimeout {
                                    HStack {
                                        Label {
                                            Text("Request Timeout")
                                        } icon: {
                                            Image(systemName: "timer")
                                                .foregroundStyle(AppColors.calorie)
                                        }
                                        Spacer()
                                        requestTimeoutInput
                                        Text("sec")
                                            .foregroundStyle(.secondary)
                                    }
                                }
                            }
                        }
                }
                .listRowBackground(AppColors.appCard)
                }

                if settingsCategory == .speechToText {
                Section {
                        AISettingsSubsectionHeader(
                            title: "Speech-to-Text",
                            systemImage: "waveform",
                            infoTopic: .speechToText
                        )

                        Picker(selection: $selectedSpeechProvider) {
                            ForEach(SpeechProvider.availableProviders) { provider in
                                Label {
                                    Text(provider.displayName)
                                } icon: {
                                    SpeechProviderBrandIcon(provider: provider)
                                }
                                .tag(provider)
                            }
                        } label: {
                            Label {
                                Text("Provider")
                            } icon: {
                                SpeechProviderBrandIcon(provider: selectedSpeechProvider)
                            }
                        }
                        .pickerStyle(.menu)
                        .accessibilityIdentifier("settings.speech.provider")
                        .tint(.secondary)
                        .id("speech-provider-\(localModelAvailabilityRevision)")
                        .onChange(of: selectedSpeechProvider) { _, newProvider in
                            SpeechSettings.selectedProvider = newProvider
                            speechApiKeyText = SpeechSettings.apiKey(for: newProvider) ?? ""
                            selectedSpeechLanguage = SpeechSettings.selectedLanguage(for: newProvider)
                            if newProvider == selectedSpeechFallbackProvider,
                               let alternate = SpeechProvider.remoteProviders.first(where: { $0 != newProvider }) {
                                selectSpeechFallbackProvider(alternate)
                            }
                        }

                        WhisperBaseModelSettingsView(
                            selectedProvider: $selectedSpeechProvider, onAvailabilityChange: refreshLocalSpeechModels
                        )
                        LocalSpeechModelSettingsView(manager: .parakeet, onAvailabilityChange: refreshLocalSpeechModels)
                        LocalSpeechModelSettingsView(manager: .qwen, onAvailabilityChange: refreshLocalSpeechModels)

                        Picker(selection: $selectedSpeechLanguage) {
                            ForEach(selectedSpeechProvider.languageChoices) { language in
                                Text(language.displayName).tag(language)
                            }
                        } label: {
                            Label {
                                Text("Language")
                            } icon: {
                                Image(systemName: "globe")
                                    .foregroundStyle(AppColors.calorie)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(.secondary)
                        .onChange(of: selectedSpeechLanguage) { _, newLanguage in
                            SpeechSettings.setLanguage(newLanguage, for: selectedSpeechProvider)
                        }

                        if #available(iOS 26.0, *), selectedSpeechProvider == .appleSpeechAnalyzer {
                            AppleSpeechAnalyzerAssetRow(language: selectedSpeechLanguage)
                        }
                        if selectedSpeechProvider.recordedModelChoices.count > 1 {
                            RecordedSpeechModelPicker(provider: selectedSpeechProvider).id(selectedSpeechProvider)
                        }

                        if selectedSpeechProvider.requiresAPIKey {
                            HStack {
                                Label {
                                    Text("API Key")
                                } icon: {
                                    Image(systemName: "key.fill")
                                        .foregroundStyle(AppColors.calorie)
                                }
                                Spacer()
                                Group {
                                    if showSpeechAPIKey {
                                        TextField(selectedSpeechProvider.apiKeyPlaceholder, text: $speechApiKeyText)
                                    } else {
                                        SecureField(selectedSpeechProvider.apiKeyPlaceholder, text: $speechApiKeyText)
                                    }
                                }
                                .textFieldStyle(.plain)
                                .multilineTextAlignment(.trailing)
                                .autocorrectionDisabled()
                                .textInputAutocapitalization(.never)
                                .onChange(of: speechApiKeyText) { _, newValue in
                                    SpeechSettings.setAPIKey(newValue.isEmpty ? nil : newValue, for: selectedSpeechProvider)
                                }
                                Button {
                                    showSpeechAPIKey.toggle()
                                } label: {
                                    Image(systemName: showSpeechAPIKey ? "eye.fill" : "eye.slash.fill")
                                        .foregroundStyle(.secondary)
                                        .font(.system(size: 14))
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        speechFallbackSettingsRows
                }
                .listRowBackground(AppColors.appCard)
                }

                // Custom AI Instructions (User Context) — prepended to every AI request when non-empty
                if settingsCategory == .aiProviders {
                Section {
                    TextField(
                        "I live in Germany, assume European portion sizes. I'm on a bodybuilding cut.",
                        text: $customAIInstructions,
                        axis: .vertical
                    )
                    .lineLimit(3...6)
                    .autocorrectionDisabled(false)
                    .focused($customInstructionsFocused)

                    Button {
                        AIProviderSettings.userContext = customAIInstructions
                        let canonical = AIProviderSettings.userContext
                        customAIInstructions = canonical
                        savedAIInstructions = canonical
                        customInstructionsFocused = false
                    } label: {
                        HStack {
                            Spacer()
                            Label("Save", systemImage: "checkmark.circle.fill")
                                .font(.system(.body, design: .rounded, weight: .semibold))
                                .foregroundStyle(customAIInstructions == savedAIInstructions ? .secondary : AppColors.calorie)
                            Spacer()
                        }
                    }
                    .disabled(customAIInstructions == savedAIInstructions)
                } header: {
                    Text("Custom AI Instructions")
                } footer: {
                    Text("Optional context sent with every AI request — region, diet, athletic goals, anything you'd otherwise repeat each time. Leave empty to disable.")
                }
                .listRowBackground(AppColors.appCard)
                }

                if settingsCategory == .workout {
                WorkoutLoggingSettingsSection()
                }

                // Section 5: Health integration. Destructive and transfer actions are kept
                // in their own card below so they cannot be mistaken for sync preferences.
                if settingsCategory == .healthData {
                Section {
                    // Apple Health
                    HStack {
                        Label {
                            Text("Apple Health")
                        } icon: {
                            Image(systemName: "heart.fill")
                                .foregroundStyle(.pink)
                        }
                        Spacer()
                        Toggle("", isOn: $healthKitEnabled)
                            .labelsHidden()
                            .onChange(of: healthKitEnabled) { _, enabled in
                                handleHealthKitToggle(enabled)
                            }
                    }

                } footer: {
                    Text("Reads weight, nutrition, energy, and workouts from Apple Health. Apple Watch and iPhone workouts appear read-only in Workouts and Progress. Fud AI’s calculated diary burns are written separately and excluded from Energy Burn goals.")
                }
                .listRowBackground(AppColors.appCard)

                if healthKitEnabled && waterTrackingEnabled {
                    Section {
                        Toggle(isOn: $waterHealthSyncEnabled) {
                            Label {
                                Text("Write Water to Apple Health")
                            } icon: {
                                Image(systemName: "drop.fill")
                                    .foregroundStyle(.blue)
                            }
                        }
                        .onChange(of: waterHealthSyncEnabled) { _, enabled in
                            handleWaterHealthSyncToggle(enabled)
                        }
                    } footer: {
                        Text("Writes new or changed Fud AI water logs, including changes from diary imports, and removes a log's water from Apple Health when you delete it here. Turning this off does not remove water already in Apple Health.")
                    }
                    .listRowBackground(AppColors.appCard)
                }

                BluetoothScaleSettingsSection()
                }

                if settingsCategory == .dataManagement {
                CloudBackupSettingsSection()

                Section {
                    // Export Food Diary
                    Button {
                        showExportDiary = true
                    } label: {
                        Label {
                            Text("Export Food Diary")
                        } icon: {
                            Image(systemName: "square.and.arrow.up")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .buttonStyle(.plain)

                    Button {
                        showImportDiary = true
                    } label: {
                        Label {
                            Text("Import Food Diary")
                        } icon: {
                            Image(systemName: "square.and.arrow.down")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .buttonStyle(.plain)

                    Button(role: .destructive) {
                        showDeleteFoodRange = true
                    } label: {
                        Label("Delete Food by Date", systemImage: "calendar.badge.minus")
                    }

                    // Clear Food Log
                    Button(role: .destructive) {
                        showClearFoodLogConfirmation = true
                    } label: {
                        Label {
                            Text("Clear Food Log")
                        } icon: {
                            Image(systemName: "fork.knife")
                        }
                        .foregroundStyle(.orange)
                    }
                    .buttonStyle(.plain)

                    // Delete All Data — always visible
                    Button(role: .destructive) {
                        showDeleteConfirmation = true
                    } label: {
                        Label {
                            Text("Delete All Data")
                        } icon: {
                            Image(systemName: "trash")
                        }
                        .foregroundStyle(.red)
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(AppColors.appCard)

                StorageSettingsSection()
                }

                if let aboutCategory = settingsCategory?.aboutCategory {
                    if aboutCategory == .appUpdates {
                        AboutAppHeaderSection()
                            .onChange(of: unreadUpdate, initial: true) { _, version in
                                if let version { readStoreUpdateVersion = version }
                            }
                    }

                    if aboutCategory == .support {
                        TipJarSettingsSection()
                    }

                    AboutSettingsSections(
                        category: aboutCategory,
                        updateState: $updateState,
                        refreshUpdateState: refreshUpdateState
                    )
                }
            }
            .scrollContentBackground(.hidden)
            .modifier(SettingsKeyboardDismissalModifier())
            .background(AppColors.appBackground)
            .sheet(isPresented: $showExportDiary) {
                ExportDiaryView()
            }
            .sheet(isPresented: $showImportDiary) {
                ImportDiaryView()
            }
            .sheet(isPresented: $showDeleteFoodRange) {
                DeleteFoodRangeView()
            }
            .sheet(item: $activeSheet) { sheet in
                switch sheet {
                case .editBirthday:
                    NavigationStack {
                        VStack(spacing: 20) {
                            Text("Birthday")
                                .font(.system(.title2, design: .rounded, weight: .bold))

                            DatePicker(
                                "Birthday",
                                selection: profileBinding.birthday,
                                in: ...Date.now,
                                displayedComponents: .date
                            )
                            .datePickerStyle(.wheel)
                            .labelsHidden()

                            Button {
                                saveProfile()
                                activeSheet = nil
                            } label: {
                                Text("Save")
                                    .font(.system(.headline, design: .rounded, weight: .semibold))
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 14)
                                    .background(
                                        LinearGradient(colors: AppColors.calorieGradient, startPoint: .leading, endPoint: .trailing)
                                    )
                                    .foregroundStyle(.white)
                                    .clipShape(RoundedRectangle(cornerRadius: 14))
                            }
                            .padding(.horizontal, 24)

                            Spacer()
                        }
                        .padding(.top, 24)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("Cancel") { activeSheet = nil }
                            }
                        }
                    }
                    .presentationDetents([.medium])

                case .editHeight:
                    HeightPickerSheet(
                        currentHeightCm: profile.heightCm
                    ) { newHeight in
                        profile.heightCm = newHeight
                        saveProfile()
                    }

                case .editWeight:
                    WeightPickerSheet(
                        currentWeightKg: profile.weightKg
                    ) { newWeight in
                        profile.weightKg = newWeight
                        // Invalidate goal weight if the new current weight makes the direction impossible.
                        if let gw = profile.goalWeightKg {
                            let mismatch = (profile.goal == .lose && gw >= newWeight)
                                        || (profile.goal == .gain && gw <= newWeight)
                            if mismatch { profile.goalWeightKg = nil }
                        }
                        saveProfile()
                        weightStore.addEntry(WeightEntry(weightKg: newWeight))
                    }

                case .editBodyFat:
                    BodyFatPickerSheet(
                        currentPercentage: profile.bodyFatPercentage
                    ) { newValue in
                        profile.bodyFatPercentage = newValue
                        // Goal body fat only makes sense alongside a current
                        // value — clear it whenever the current is cleared so
                        // a stale goal doesn't linger on a user who's opted out.
                        if newValue == nil { profile.goalBodyFatPercentage = nil }
                        saveProfile()
                    }

                case .editGoalBodyFat:
                    // Goal body fat is purely cosmetic — does NOT participate
                    // in BMR / TDEE / macro math, so editing it just saves.
                    GoalBodyFatPickerSheet(
                        currentGoal: profile.goalBodyFatPercentage,
                        currentBodyFat: profile.bodyFatPercentage
                    ) { newValue in
                        profile.goalBodyFatPercentage = newValue
                        saveProfile()
                    }

                case .editGoalWeight:
                    WeightPickerSheet(
                        currentWeightKg: profile.goalWeightKg ?? profile.weightKg
                    ) { newGoalWeight in
                        // Validate against current goal direction.
                        let invalid = (profile.goal == .lose && newGoalWeight >= profile.weightKg)
                                   || (profile.goal == .gain && newGoalWeight <= profile.weightKg)
                        if invalid {
                            invalidGoalWeightMessage = profile.goal == .lose
                                ? "A Lose goal needs a target below your current weight."
                                : "A Gain goal needs a target above your current weight."
                            showInvalidGoalWeightAlert = true
                            return
                        }
                        profile.goalWeightKg = newGoalWeight
                        saveProfile()
                    }

                case .editCalories:
                    NutritionPickerSheet(
                        label: "Calories", unit: energyUnit.symbol,
                        currentValue: energyUnit.displayValue(kcal: profile.effectiveCalories),
                        range: energyUnit.goalPickerRange, step: energyUnit.goalPickerStep,
                        onSave: { setCalories(to: energyUnit.goalKcal(fromPicked: $0, currentKcal: profile.effectiveCalories)) },
                        onResetToAuto: profile.isCaloriesLocked ? { resetCaloriesLock() } : nil
                    )

                case .editProtein:
                    NutritionPickerSheet(
                        label: "Protein", unit: "g",
                        currentValue: profile.effectiveProtein,
                        range: 10...500, step: 5,
                        onSave: { setMacro(.protein, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.protein) ? { resetMacroLock(.protein) } : nil
                    )

                case .editCarbs:
                    NutritionPickerSheet(
                        label: "Carbs", unit: "g",
                        currentValue: profile.effectiveCarbs,
                        range: 0...800, step: 5,
                        onSave: { setMacro(.carbs, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.carbs) ? { resetMacroLock(.carbs) } : nil
                    )

                case .editFat:
                    NutritionPickerSheet(
                        label: "Fat", unit: "g",
                        currentValue: profile.effectiveFat,
                        range: 10...300, step: 5,
                        onSave: { setMacro(.fat, to: $0) },
                        onResetToAuto: profile.isMacroLocked(.fat) ? { resetMacroLock(.fat) } : nil
                    )

                }
            }
            .alert("Clear Food Log", isPresented: $showClearFoodLogConfirmation) {
                Button("Cancel", role: .cancel) { }
                Button("Clear All Logs", role: .destructive) {
                    foodStore.replaceAllEntries([])
                }
            } message: {
                Text("This will permanently delete all your logged food entries. Your profile, weight entries, favorites, and workout history will be kept. This action cannot be undone.")
            }
            .alert("Default to Grams", isPresented: $showDefaultGramsInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("When enabled, new food results open with grams selected even if the AI detects cups, portions, or servings. You can still switch units for each food.")
            }
            .alert("Adaptive Goals", isPresented: $showAdaptiveGoalsInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("About once a week when you open the app, Fud AI automatically re-runs the full goal calculation — the same one the Recalculate button uses — from your profile, recent logged food, and weight trend. If Energy Burn is on, it uses your measured burn as the maintenance anchor. It skips silently if the AI is unavailable. Turning this off restores the targets from before Adaptive Goals first changed them. This is not medical advice.")
            }
            .alert("Energy Burn", isPresented: $showEnergyBurnInfo) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("When on, Fud AI uses Apple Health’s recent measured-energy window as your maintenance anchor when calculating goals instead of the formula estimate: measured total energy when enough days are available; otherwise, average measured active energy + formula BMR. No AI is used to read your burn. Requires Apple Health. Works with the Recalculate button and with Adaptive Goals.")
            }
            .alert("Apple Health", isPresented: $showWaterHealthDenied) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Fud AI can't write water to Apple Health. Allow Water for Fud AI in the Health app, then try again.")
            }
            .alert(adaptiveGoalAlertTitle, isPresented: $showAdaptiveGoalAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text(adaptiveGoalAlertMessage)
            }
            .sheet(isPresented: $showCalculationMethods) {
                CalculationMethodsView()
            }
            .sheet(isPresented: $showWaterGoalPicker) {
                WaterGoalPickerSheet(currentGoal: waterDailyGoal, unit: waterUnit) {
                    waterDailyGoal = $0
                    WidgetSnapshotWriter.publish(foods: foodStore.entries, profile: profile)
                }
            }
            .sheet(isPresented: $showFastingGoalPicker) {
                FastingGoalPickerSheet(currentGoalMinutes: fastingDefaultGoalMinutes) {
                    fastingDefaultGoalMinutes = $0
                }
            }
            .onAppear {
                // Existing users (and anyone who has never recalculated) start with no baseline.
                // Seed it to the current inputs so the "recalculate suggested" nudge only appears
                // after a genuine change from here on, instead of firing on first launch.
                if UserDefaults.standard.string(forKey: Self.lastRecalcGoalSignatureKey) == nil {
                    markGoalsRecalculated()
                }
            }
            .alert("Can't Rebalance", isPresented: $showAutoMacroEditAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Calories is locked and both other macros are locked, so there's nothing left to absorb this change. Unlock calories or another macro, then try again.")
            }
            .alert("Max 2 Macros Locked", isPresented: $showMaxPinnedAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("At most 2 macros can be locked at a time, so one stays free to balance. Unlock another macro first (tap its lock icon).")
            }
            .alert("Invalid Goal Weight", isPresented: $showInvalidGoalWeightAlert) {
                Button("OK", role: .cancel) { }
            } message: {
                Text(invalidGoalWeightMessage)
            }
            .alert("Delete All Data", isPresented: $showDeleteConfirmation) {
                Button("Cancel", role: .cancel) { }
                Button("Delete Everything", role: .destructive) {
                    Task {
                        // Try the server first. On failure, only the deletion marker
                        // and bearer survive in Keychain so deletion can retry later.
                        await weeklyChallengeStore.deleteRemoteProfileForFullReset()

                        // Apple Health samples remain untouched; users manage those
                        // from the Health app's Sources > Fud AI screen.
                        foodStore.replaceAllEntries([])
                        weightStore.replaceAllEntries([])
                        waterStore.clear()
                        fastingStore.clear()
                        strengthWorkoutStore.clearAll()
                        WorkoutRestTimerController.shared.skip()
                        importedHealthWorkoutStore.clearAll()
                        FoodCaptureArchive.deleteAll()
                        FoodImageStore.shared.deleteAll()
                        notificationManager.cancelAllNotifications()
                        let domain = Bundle.main.bundleIdentifier ?? ""
                        UserDefaults.standard.removePersistentDomain(forName: domain)
                        // The backup service still has backup on in memory; left
                        // alone, the next background auto-backup would upload this
                        // emptied phone over the user's iCloud backup.
                        cloudBackupService.turnOffAfterDeleteAllData()
                        bluetoothScaleManager?.resetAfterDeleteAllData()
                        AIProviderSettings.deleteAllData()
                        SpeechSettings.deleteAllData()
                        FoodDataCentralSettings.setAPIKey(nil)
                        chatStore.reset()
                        WidgetSnapshot.clear()
                        WidgetWaterQuickAdd.removeAll()
                        WidgetCenter.shared.reloadAllTimelines()
                        // The Talk to Fud AI control goes back to the default mascot too.
                        VoiceMascotControl.sync()
                        hasCompletedOnboarding = false
                    }
                }
            } message: {
                Text("This will permanently delete all your data including food logs, weight entries, workout history, and profile. This action cannot be undone.")
            }
    }
    private var requestTimeoutInput: some View {
        EndEditingDecimalTextField(
            text: $requestTimeoutSecondsText,
            focusRequest: 0,
            onEditingChanged: { _ in },
            keyboardType: .numberPad,
            placeholder: "180",
            accessibilityLabel: "Request Timeout"
        )
            .frame(width: 70)
            .onChange(of: requestTimeoutSecondsText) { _, newValue in
                let digits = newValue.filter(\.isNumber)
                if digits != newValue { requestTimeoutSecondsText = digits }
                if let seconds = Int(digits), seconds > 0 {
                    AIProviderSettings.requestTimeoutSeconds = seconds
                }
            }
    }

    @ViewBuilder
    private var textFallbackSettingsRows: some View {
        Toggle(isOn: $textFallbackEnabled) {
            Label("Enable Text Fallback", systemImage: "arrow.triangle.2.circlepath")
        }
        .tint(AppColors.calorie)
        .onChange(of: textFallbackEnabled) { _, newValue in
            AIProviderSettings.textFallbackEnabled = newValue
        }

        if textFallbackEnabled {
            Picker(selection: $selectedTextFallbackProvider) {
                ForEach(AIProvider.textProviders) { provider in
                    Label {
                        Text(provider.displayName)
                    } icon: {
                        AIProviderBrandIcon(provider: provider)
                    }
                    .tag(provider)
                }
            } label: {
                Label {
                    Text("Provider")
                } icon: {
                    AIProviderBrandIcon(provider: selectedTextFallbackProvider)
                }
            }
            .pickerStyle(.menu)
            .tint(.secondary)
            .id("text-fallback-provider-\(localModelAvailabilityRevision)")
            .onChange(of: selectedTextFallbackProvider) { _, newProvider in
                selectTextFallbackProvider(newProvider)
            }

            if selectedTextFallbackProvider == .appleIntelligence {
                HStack {
                    Label("Model", systemImage: "brain")
                    Spacer()
                    Text(selectedTextFallbackProvider.defaultTextModel)
                        .foregroundStyle(.secondary)
                }
                appleIntelligenceAvailabilityRow
            } else if selectedTextFallbackProvider.supportsCustomModelName {
                HStack {
                    Label("Model", systemImage: "brain")
                    Spacer()
                    TextField(textFallbackModelPlaceholder, text: $selectedTextFallbackModel)
                        .textFieldStyle(.plain)
                        .multilineTextAlignment(.trailing)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .onChange(of: selectedTextFallbackModel) { _, newModel in
                            AIProviderSettings.selectedTextFallbackModel = newModel
                        }
                    if !textFallbackModelPresetOptions.isEmpty {
                        Menu {
                            ForEach(textFallbackModelPresetOptions, id: \.self) { model in
                                Button(model) {
                                    selectedTextFallbackModel = model
                                    AIProviderSettings.selectedTextFallbackModel = model
                                }
                            }
                        } label: {
                            Image(systemName: "list.bullet.circle")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                }
            } else if !textFallbackModelPresetOptions.isEmpty {
                Picker(selection: $selectedTextFallbackModel) {
                    ForEach(textFallbackModelPresetOptions, id: \.self) { model in
                        Text(model).tag(model)
                    }
                } label: {
                    Label("Model", systemImage: "brain")
                }
                .pickerStyle(.menu)
                .tint(.secondary)
                .onChange(of: selectedTextFallbackModel) { _, newModel in
                    AIProviderSettings.selectedTextFallbackModel = newModel
                }
                .onAppear {
                    if !textFallbackModelPresetOptions.contains(selectedTextFallbackModel),
                       let first = textFallbackModelPresetOptions.first {
                        selectedTextFallbackModel = first
                        AIProviderSettings.selectedTextFallbackModel = first
                    }
                }
            }

            if selectedTextFallbackProvider.requiresAPIKey {
                HStack {
                    Label("API Key", systemImage: "key.fill")
                    Spacer()
                    Group {
                        if showTextFallbackAPIKey {
                            TextField(selectedTextFallbackProvider.apiKeyPlaceholder, text: $textFallbackApiKeyText)
                        } else {
                            SecureField(selectedTextFallbackProvider.apiKeyPlaceholder, text: $textFallbackApiKeyText)
                        }
                    }
                    .textFieldStyle(.plain)
                    .multilineTextAlignment(.trailing)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .onChange(of: textFallbackApiKeyText) { _, newValue in
                        AIProviderSettings.setAPIKey(newValue.isEmpty ? nil : newValue, for: selectedTextFallbackProvider)
                    }
                    Button {
                        showTextFallbackAPIKey.toggle()
                    } label: {
                        Image(systemName: showTextFallbackAPIKey ? "eye.fill" : "eye.slash.fill")
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                }
            }

            if selectedTextFallbackProvider == .ollama || selectedTextFallbackProvider.requiresCustomEndpoint {
                HStack {
                    Label(selectedTextFallbackProvider.requiresCustomEndpoint ? "Base URL" : "Server URL", systemImage: "link")
                    Spacer()
                    TextField(
                        selectedTextFallbackProvider.requiresCustomEndpoint
                            ? "https://your-endpoint.com/v1"
                            : selectedTextFallbackProvider.baseURL,
                        text: $textFallbackBaseURL
                    )
                    .textFieldStyle(.plain)
                    .multilineTextAlignment(.trailing)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    .onChange(of: textFallbackBaseURL) { _, newValue in
                        let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                        AIProviderSettings.setFallbackCustomBaseURL(t.isEmpty ? nil : t, for: selectedTextFallbackProvider)
                        reconcileTextFallbackModelIfDuplicate()
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var speechFallbackSettingsRows: some View {
        AISettingsSubsectionHeader(
            title: "STT Fallback",
            systemImage: "waveform.badge.plus",
            infoTopic: .speechFallback
        )

        if selectedSpeechProvider != .nativeIOS {
            Toggle(isOn: $speechFallbackEnabled) {
                Label("Enable STT Fallback", systemImage: "arrow.triangle.2.circlepath")
            }
            .tint(AppColors.calorie)
            .onChange(of: speechFallbackEnabled) { _, newValue in
                SpeechSettings.fallbackEnabled = newValue
                if newValue, selectedSpeechFallbackProvider == selectedSpeechProvider,
                   let alternate = speechFallbackProviderOptions.first {
                    selectSpeechFallbackProvider(alternate)
                }
            }

            if speechFallbackEnabled {
                Picker(selection: $selectedSpeechFallbackProvider) {
                    ForEach(speechFallbackProviderOptions) { provider in
                        Label {
                            Text(provider.displayName)
                        } icon: {
                            SpeechProviderBrandIcon(provider: provider)
                        }
                        .tag(provider)
                    }
                } label: {
                    Label {
                        Text("Provider")
                    } icon: {
                        SpeechProviderBrandIcon(provider: selectedSpeechFallbackProvider)
                    }
                }
                .pickerStyle(.menu)
                .tint(.secondary)
                .id("speech-fallback-provider-\(localModelAvailabilityRevision)")
                .onAppear {
                    if !speechFallbackProviderOptions.contains(selectedSpeechFallbackProvider),
                       let alternate = speechFallbackProviderOptions.first {
                        selectSpeechFallbackProvider(alternate)
                    }
                }
                .onChange(of: selectedSpeechFallbackProvider) { _, newProvider in
                    selectSpeechFallbackProvider(newProvider)
                }

                Picker(selection: $selectedSpeechFallbackLanguage) {
                    ForEach(selectedSpeechFallbackProvider.languageChoices) { language in
                        Text(language.displayName).tag(language)
                    }
                } label: {
                    Label("Language", systemImage: "globe")
                }
                .pickerStyle(.menu)
                .tint(.secondary)
                .onChange(of: selectedSpeechFallbackLanguage) { _, newLanguage in
                    SpeechSettings.setLanguage(newLanguage, for: selectedSpeechFallbackProvider)
                }

                if #available(iOS 26.0, *), selectedSpeechFallbackProvider == .appleSpeechAnalyzer {
                    AppleSpeechAnalyzerAssetRow(language: selectedSpeechFallbackLanguage)
                }
                if selectedSpeechFallbackProvider.recordedModelChoices.count > 1 {
                    RecordedSpeechModelPicker(provider: selectedSpeechFallbackProvider).id(selectedSpeechFallbackProvider)
                }

                if selectedSpeechFallbackProvider.requiresAPIKey {
                    HStack {
                        Label("API Key", systemImage: "key.fill")
                        Spacer()
                        Group {
                            if showSpeechFallbackAPIKey {
                                TextField(selectedSpeechFallbackProvider.apiKeyPlaceholder, text: $speechFallbackApiKeyText)
                            } else {
                                SecureField(selectedSpeechFallbackProvider.apiKeyPlaceholder, text: $speechFallbackApiKeyText)
                            }
                        }
                        .textFieldStyle(.plain)
                        .multilineTextAlignment(.trailing)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .onChange(of: speechFallbackApiKeyText) { _, newValue in
                            SpeechSettings.setAPIKey(newValue.isEmpty ? nil : newValue, for: selectedSpeechFallbackProvider)
                        }
                        Button {
                            showSpeechFallbackAPIKey.toggle()
                        } label: {
                            Image(systemName: showSpeechFallbackAPIKey ? "eye.fill" : "eye.slash.fill")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var appleIntelligenceAvailabilityRow: some View {
        if #available(iOS 26.0, *) {
            #if canImport(FoundationModels)
            let available = OnDeviceAIService.isAvailable
            Label {
                Text(OnDeviceAIService.availabilityDescription)
                    .foregroundStyle(.secondary)
            } icon: {
                Image(systemName: available ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    .foregroundStyle(available ? Color.green : Color.orange)
            }
            #else
            Label("Apple Intelligence is unavailable in this build", systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.secondary)
            #endif
        } else {
            Label("Requires iOS 26 or later", systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.secondary)
        }
    }

    private var maxResponseTokensInput: some View {
        EndEditingDecimalTextField(
            text: $maxResponseTokensText,
            focusRequest: 0,
            onEditingChanged: { _ in },
            keyboardType: .numberPad,
            placeholder: "1024",
            accessibilityLabel: "Max Response Tokens"
        )
            .frame(width: 90)
            .onChange(of: maxResponseTokensText) { _, newValue in
                let digits = newValue.filter(\.isNumber)
                if digits != newValue { maxResponseTokensText = digits }
                if let tokens = Int(digits), tokens > 0 {
                    AIProviderSettings.maxResponseTokens = tokens
                }
            }
    }

    private var resolvedPrimaryBaseURL: String {
        let trimmed = customBaseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? selectedProvider.baseURL : trimmed
    }

    private var resolvedFallbackBaseURL: String {
        let trimmed = fallbackBaseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? selectedFallbackProvider.baseURL : trimmed
    }

    /// True when fallback would hit the same provider, model, and server as primary.
    private var fallbackSharesPrimaryServer: Bool {
        selectedFallbackProvider == selectedProvider && resolvedPrimaryBaseURL == resolvedFallbackBaseURL
    }

    private var fallbackModelPresetOptions: [String] {
        guard fallbackSharesPrimaryServer else {
            return selectedFallbackProvider.models
        }
        return selectedFallbackProvider.models.filter { $0 != selectedModel }
    }

    private var resolvedTextPrimaryBaseURL: String {
        let provider = separateTextProviderEnabled ? selectedTextProvider : selectedProvider
        let url = separateTextProviderEnabled ? textBaseURL : customBaseURL
        let trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? provider.baseURL : trimmed
    }

    private var resolvedTextFallbackBaseURL: String {
        let trimmed = textFallbackBaseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? selectedTextFallbackProvider.baseURL : trimmed
    }

    private var textFallbackSharesPrimaryServer: Bool {
        let primaryProvider = separateTextProviderEnabled ? selectedTextProvider : selectedProvider
        return selectedTextFallbackProvider == primaryProvider &&
            resolvedTextPrimaryBaseURL == resolvedTextFallbackBaseURL
    }

    private var textFallbackModelPresetOptions: [String] {
        guard textFallbackSharesPrimaryServer else {
            return selectedTextFallbackProvider.textModels
        }
        let primaryModel = separateTextProviderEnabled ? selectedTextModel : selectedModel
        return selectedTextFallbackProvider.textModels.filter { $0 != primaryModel }
    }

    private var speechFallbackProviderOptions: [SpeechProvider] {
        SpeechProvider.availableBatchProviders.filter { $0 != selectedSpeechProvider }
    }

    private var primaryModelPlaceholder: String {
        selectedProvider == .openrouter
            ? "e.g. anthropic/claude-sonnet-4"
            : "e.g. gpt-4o-mini"
    }

    private var textModelPlaceholder: String {
        selectedTextProvider == .openrouter
            ? "e.g. openai/gpt-oss-120b"
            : "e.g. llama3.2"
    }

    private var fallbackModelPlaceholder: String {
        selectedFallbackProvider == .openrouter
            ? "e.g. anthropic/claude-sonnet-4"
            : "e.g. gpt-4o-mini"
    }

    private var textFallbackModelPlaceholder: String {
        selectedTextFallbackProvider == .openrouter
            ? "e.g. openai/gpt-oss-120b"
            : "e.g. llama3.2"
    }

    private func saveProfile() {
        profile.save()
    }

    private func refreshLocalAIModels() {
        selectedProvider = AIProviderSettings.selectedProvider
        selectedModel = AIProviderSettings.selectedModel
        selectedTextProvider = AIProviderSettings.selectedTextProvider
        selectedTextModel = AIProviderSettings.selectedTextModel
        separateTextProviderEnabled = AIProviderSettings.separateTextProviderEnabled
        selectedFallbackProvider = AIProviderSettings.selectedFallbackProvider
        selectedFallbackModel = AIProviderSettings.selectedFallbackModel
        fallbackEnabled = AIProviderSettings.fallbackEnabled
        selectedTextFallbackProvider = AIProviderSettings.selectedTextFallbackProvider
        selectedTextFallbackModel = AIProviderSettings.selectedTextFallbackModel
        textFallbackEnabled = AIProviderSettings.textFallbackEnabled
        localModelAvailabilityRevision += 1
    }

    private func refreshLocalSpeechModels() {
        selectedSpeechProvider = SpeechSettings.selectedProvider
        selectedSpeechFallbackProvider = SpeechSettings.selectedFallbackProvider
        speechFallbackEnabled = SpeechSettings.fallbackEnabled
        selectedSpeechLanguage = SpeechSettings.selectedLanguage(for: selectedSpeechProvider)
        selectedSpeechFallbackLanguage = SpeechSettings.selectedLanguage(for: selectedSpeechFallbackProvider)
        localModelAvailabilityRevision += 1
    }

    private func selectFallbackProvider(_ newProvider: AIProvider) {
        AIProviderSettings.selectedFallbackProvider = newProvider
        if !newProvider.supportsCustomModelName,
           !newProvider.models.contains(selectedFallbackModel) {
            selectedFallbackModel = newProvider.defaultModel
            AIProviderSettings.selectedFallbackModel = selectedFallbackModel
        }
        // Same provider + same server + same model would be a pointless retry — pick an alternate.
        let sharesServer = newProvider == selectedProvider &&
            (AIProviderSettings.fallbackCustomBaseURL(for: newProvider) ?? newProvider.baseURL) ==
            (AIProviderSettings.customBaseURL(for: selectedProvider) ?? selectedProvider.baseURL)
        if sharesServer,
           selectedFallbackModel == selectedModel,
           let alternateModel = newProvider.models.first(where: { $0 != selectedModel }) {
            selectedFallbackModel = alternateModel
            AIProviderSettings.selectedFallbackModel = alternateModel
        }
        fallbackApiKeyText = AIProviderSettings.apiKey(for: newProvider) ?? ""
        fallbackBaseURL = AIProviderSettings.fallbackCustomBaseURL(for: newProvider) ?? ""
    }

    private func selectTextFallbackProvider(_ newProvider: AIProvider) {
        AIProviderSettings.selectedTextFallbackProvider = newProvider
        let options = newProvider.textModels
        if !newProvider.supportsCustomModelName,
           !options.contains(selectedTextFallbackModel) {
            selectedTextFallbackModel = newProvider.defaultTextModel
            AIProviderSettings.selectedTextFallbackModel = selectedTextFallbackModel
        }
        let primaryProvider = separateTextProviderEnabled ? selectedTextProvider : selectedProvider
        let primaryModel = separateTextProviderEnabled ? selectedTextModel : selectedModel
        let sharesServer = newProvider == primaryProvider &&
            (AIProviderSettings.fallbackCustomBaseURL(for: newProvider) ?? newProvider.baseURL) ==
            (AIProviderSettings.customBaseURL(for: primaryProvider) ?? primaryProvider.baseURL)
        if sharesServer,
           selectedTextFallbackModel == primaryModel,
           let alternate = options.first(where: { $0 != primaryModel }) {
            selectedTextFallbackModel = alternate
            AIProviderSettings.selectedTextFallbackModel = alternate
        }
        textFallbackApiKeyText = AIProviderSettings.apiKey(for: newProvider) ?? ""
        textFallbackBaseURL = AIProviderSettings.fallbackCustomBaseURL(for: newProvider) ?? ""
    }

    private func reconcileImageFallbackModelIfDuplicate() {
        guard fallbackEnabled else { return }
        guard selectedFallbackProvider == selectedProvider,
              selectedFallbackModel == selectedModel,
              resolvedPrimaryBaseURL == resolvedFallbackBaseURL else { return }
        guard let alternate = selectedFallbackProvider.models.first(where: { $0 != selectedModel }) else { return }
        selectedFallbackModel = alternate
        AIProviderSettings.selectedFallbackModel = alternate
    }

    private func reconcileTextFallbackModelIfDuplicate() {
        guard textFallbackEnabled else { return }
        let primaryProvider = separateTextProviderEnabled ? selectedTextProvider : selectedProvider
        let primaryModel = separateTextProviderEnabled ? selectedTextModel : selectedModel
        guard selectedTextFallbackProvider == primaryProvider,
              selectedTextFallbackModel == primaryModel,
              resolvedTextPrimaryBaseURL == resolvedTextFallbackBaseURL else { return }
        guard let alternate = selectedTextFallbackProvider.textModels.first(where: { $0 != primaryModel }) else { return }
        selectedTextFallbackModel = alternate
        AIProviderSettings.selectedTextFallbackModel = alternate
    }

    private func selectSpeechFallbackProvider(_ newProvider: SpeechProvider) {
        SpeechSettings.selectedFallbackProvider = newProvider
        selectedSpeechFallbackLanguage = SpeechSettings.selectedLanguage(for: newProvider)
        speechFallbackApiKeyText = SpeechSettings.apiKey(for: newProvider) ?? ""
    }

    private static let lastRecalcGoalSignatureKey = "lastRecalcGoalSignature"

    /// True when a goal-relevant input (weight, activity, goal, pace, …) has changed since the
    /// last Recalculate. Recalculate stays tappable at all times — this only drives a soft
    /// "your profile changed, recalculate to refresh" nudge, never disables the button.
    private var goalsNeedRecalc: Bool {
        guard let stored = UserDefaults.standard.string(forKey: Self.lastRecalcGoalSignatureKey) else { return false }
        return stored != profile.goalInputSignature
    }

    /// Capture the current goal inputs as the "last recalculated" baseline so the nudge clears.
    private func markGoalsRecalculated() {
        UserDefaults.standard.set(profile.goalInputSignature, forKey: Self.lastRecalcGoalSignatureKey)
    }

    /// A goal row (calories or a macro). Tap the row to edit the value; tap the lock icon to lock it.
    /// Locking a macro keeps it fixed during a rebalance; locking calories holds the calorie total
    /// when a macro is edited. Lock controls are disabled while Adaptive Goals is on (it auto-
    /// recalculates and would overwrite). `macro == nil` means the calories row.
    @ViewBuilder
    private func lockableGoalRow(icon: String, label: String, valueText: String, macro: AutoBalanceMacro?, sheet: ActiveSheet) -> some View {
        let locked = macro.map { profile.isMacroLocked($0) } ?? profile.isCaloriesLocked
        // The lock glyph is a read-only indicator. Saving a value locks it; the picker's "Reset to
        // Auto-balance" releases it. Tapping the row opens the picker (or explains, when Adaptive is
        // on and editing would be overwritten weekly).
        Button {
            if adaptiveGoalsEnabled {
                showAdaptiveGoalsLockHint()
            } else {
                activeSheet = sheet
            }
        } label: {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 22)
                Text(LocalizedDisplayText.text(label))
                    .foregroundStyle(.primary)
                Spacer()
                Text(valueText)
                    .foregroundStyle(.secondary)
                Image(systemName: locked ? "lock.fill" : "lock.open")
                    .font(.footnote)
                    .foregroundStyle(locked ? AppColors.calorie : .secondary)
                    .opacity(adaptiveGoalsEnabled ? 0.3 : 1)
                    .accessibilityLabel(locked ? "Locked" : "Unlocked")
            }
        }
        .buttonStyle(.plain)
    }

    /// Explain why the goals section is read-only while Adaptive Goals owns the targets.
    private func showAdaptiveGoalsLockHint() {
        showAdaptiveGoalAlert(
            title: "Adaptive Goals Is On",
            message: "Turn off Adaptive Goals to lock or set your own calories and macros. While it's on, Fud AI recalculates them for you each week."
        )
    }

    /// Apply a calorie edit: locked macros stay, unlocked macros rescale to the new total. Saving a
    /// value the user chose locks it (the lock icon then releases it).
    private func setCalories(to value: Int) {
        profile.applyCaloriesEdit(value)
        profile.caloriesLocked = true
        saveProfile()
    }

    /// Apply a macro edit through the rebalance engine, then lock the macro the user just set
    /// (honoring the max-2 cap — silently left unlocked if two macros are already locked). When
    /// calories is locked and neither other macro can absorb the change, the edit is rejected.
    private func setMacro(_ macro: AutoBalanceMacro, to value: Int) {
        guard profile.applyMacroEdit(macro, grams: value) else {
            showAutoMacroEditAlert = true
            return
        }
        if !profile.isMacroLocked(macro) {
            _ = profile.toggleMacroLock(macro)
        }
        saveProfile()
    }

    /// "Reset to Auto-balance" from the picker: release the macro's lock and re-derive it as the
    /// balancing remainder.
    private func resetMacroLock(_ macro: AutoBalanceMacro) {
        profile.resetMacroToBalance(macro)
        saveProfile()
    }

    /// "Reset to Auto-balance" from the calories picker: release the calories lock and snap the
    /// total to the sum of the macros.
    private func resetCaloriesLock() {
        profile.resetCaloriesToBalance()
        saveProfile()
    }

    private func recalculateGoalsNow() {
        Task { await recalculateGoalsWithAI() }
    }

    /// AI-driven goal recalculation. Sends the profile + the app's formulas to the user's
    /// selected provider and applies the returned calorie
    /// and protein/fat targets; carbs auto-balances so totals stay consistent. AI-only — when
    /// the provider is unavailable (no key / offline / bad response) the
    /// existing goals are left unchanged and the user is told to fix their provider/key, with
    /// NO silent formula fallback. Then recomputes the optional "Other Nutrients"
    /// (fiber/sugar/sodium/…) via AI, leaving them untouched if that call fails (no clobbering
    /// of user customizations). The whole recalc is aborted if the user edits a goal input
    /// mid-call. Food calorie estimation is untouched.
    private func recalculateGoalsWithAI() async {
        guard !isRecalculatingGoals else { return }
        isRecalculatingGoals = true
        defer { isRecalculatingGoals = false }

        // Snapshot the inputs the AI computes against. The profile is shared (ProfileStore)
        // and can be reloaded/edited on the main actor during the await, so we apply results
        // only if the calc-relevant inputs are still unchanged — otherwise the concurrent
        // edit (which already reset goals) wins, avoiding a stale/lost-update.
        let snapshot = profile
        let energyBurnSnapshot = energyBurnEnabled
        let healthKitSnapshot = healthKitEnabled
        let healthEnergy = await measuredEnergyHistory()
        // Energy Burn toggle: when on, anchor maintenance to the user's measured Apple Health burn.
        let measuredTdee = measuredEnergyTdee(for: snapshot, history: healthEnergy)
        let evidence = makeGoalEvidence(profile: snapshot, healthEnergy: healthEnergy)
        guard energyBurnEnabled == energyBurnSnapshot,
              healthKitEnabled == healthKitSnapshot
        else { return }
        do {
            let result = try await GeminiService.calculateGoals(
                profile: snapshot,
                measuredTdee: measuredTdee,
                measurement: bodyMeasurementStore.latestEntry,
                evidence: evidence,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            guard goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // Apply the AI's calorie + protein targets. Protein is the AI's choice within a range
            // near the activity multiplier (it can flex with the goal + history), not a rigid lock.
            // Carbs and fat stay auto-balanced (unlocked) and absorb the remaining calories.
            profile.customCalories = result.calories
            profile.customProtein = result.protein
            profile.customCarbs = result.carbs
            profile.customFat = result.fat
            profile.autoBalanceMacro = nil
            profile.clearLocks()
            saveProfile()
            markGoalsRecalculated()
            if adaptiveGoalsEnabled {
                // A successful manual run satisfies this week's Adaptive check; otherwise one tap
                // can be followed by a second identical provider request on the next foreground.
                AdaptiveGoalSettings.markCheckedToday()
            }
        } catch {
            guard goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // Goals are AI-only now — no formula fallback. Leave the existing goals
            // untouched and tell the user so they can fix their provider/key and retry.
            showAdaptiveGoalAlert(
                title: "Couldn't Recalculate",
                message: "Fud AI couldn't reach your AI provider, so your goals are unchanged. Check your AI provider and API key in Settings, then try Recalculate again."
            )
            return
        }

        // Also recompute the optional "Other Nutrients" (fiber, sugar, sodium, …) via AI,
        // falling back to the standard defaults when AI is unavailable. These live in a
        // separate store from the calorie/macro goals. It is a second request, so on the
        // free scans it is left out: one Recalculate never costs two of them.
        if await MainActor.run(body: { AIGate.hostedNeedsPlan }) { return }
        do {
            let suggested = try await GeminiService.suggestOptionalNutrientGoals(
                profile: profile,
                currentGoals: OptionalNutrientGoals.current,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            OptionalNutrientGoals.save(suggested)
        } catch {
            // AI unavailable — leave the existing Other Nutrients goals untouched rather than
            // clobbering any user customizations with defaults.
        }
        // Note: we do NOT chain Adaptive here. Adaptive Goals now *is* this same calculation on a
        // weekly timer, so chaining would fire a second identical AI call.
    }

    /// Discard an in-flight AI result after *any* profile or target edit. Comparing only formula
    /// inputs would still overwrite a user's concurrent calorie/macro/lock changes.
    private func goalInputsUnchanged(_ a: UserProfile, _ b: UserProfile) -> Bool {
        a == b
    }

    private func handleHealthKitToggle(_ enabled: Bool) {
        if enabled {
            Task {
                let authorized = await healthKitManager.requestAuthorization()
                if authorized {
                    healthKitManager.writeWeight(kg: profile.weightKg, date: .now)
                    healthKitManager.writeHeight(cm: profile.heightCm)
                    if let bf = profile.bodyFatPercentage {
                        healthKitManager.writeBodyFat(fraction: bf)
                    }
                    let measurements = await healthKitManager.fetchLatestBodyMeasurements()
                    if let kg = measurements.weight, abs(profile.weightKg - kg) > 0.01 {
                        profile.weightKg = kg
                    }
                    if let cm = measurements.height, abs(profile.heightCm - cm) > 0.1 {
                        profile.heightCm = cm
                    }
                    if let bf = measurements.bodyFat {
                        profile.bodyFatPercentage = bf
                    }
                    if let dob = measurements.dob {
                        profile.birthday = dob
                    }
                    if let sex = measurements.sex {
                        switch sex {
                        case .male: profile.gender = .male
                        case .female: profile.gender = .female
                        default: break
                        }
                    }
                    saveProfile()
                    healthKitManager.startBodyMeasurementObserver()
                    healthKitManager.backfillNutritionIfNeeded(
                        entries: foodStore.entries,
                        currentEntryIDs: { Set(foodStore.entries.map(\.id)) }
                    )
                    healthKitManager.synchronizeWorkoutBurnsWithHealthKit(
                        existing: { strengthWorkoutStore.workoutBurnSessions },
                        mergeBatch: { sessions in
                            strengthWorkoutStore.importWorkoutBurnSessions(sessions)
                        }
                    )
                    healthKitManager.synchronizeImportedWorkoutsWithHealthKit { workouts, queryStart in
                        importedHealthWorkoutStore.synchronize(with: workouts, queryStart: queryStart)
                    }
                } else {
                    healthKitEnabled = false
                }
            }
        } else {
            healthKitManager.stopObserver()
        }
    }

    private func handleWaterHealthSyncToggle(_ enabled: Bool) {
        guard enabled else {
            waterHealthSync?.setEnabled(false)
            return
        }
        Task {
            if await healthKitManager.requestWaterWriteAuthorization() {
                waterHealthSync?.setEnabled(true)
                await waterHealthSync?.drain()
            } else {
                waterHealthSyncEnabled = false
                showWaterHealthDenied = true
            }
        }
    }

    private func handleAdaptiveGoalsToggle(_ enabled: Bool, wasEnabled: Bool) {
        if enabled {
            // Adaptive owns the targets while on and auto-recalculates — clear any user locks now so
            // the (disabled) lock controls read as unlocked, even before the weekly run lands.
            if profile.isCaloriesLocked || profile.lockedMacroCount > 0 {
                profile.clearLocks()
                saveProfile()
            }
            Task { await applyAdaptiveGoalsIfDue(force: !wasEnabled, showAlert: true) }
        } else {
            if AdaptiveGoalSettings.restorePreviousTargets(to: &profile) {
                saveProfile()
            }
            AdaptiveGoalSettings.clearPreviousTargets()
        }
    }

    /// Energy Burn is an input switch for the goal calc. Enabling requires Apple Health with enough
    /// data (mirrors Android) — otherwise we revert the toggle and tell the user instead of running
    /// an anchorless recalc. On a genuine enable/disable we re-run the calc so the new (or removed)
    /// measured anchor takes effect immediately, exactly like tapping Recalculate.
    private func handleEnergyBurnToggle(_ enabled: Bool) {
        // A programmatic revert (failed enable, below) re-fires this onChange — skip that pass.
        if energyBurnToggleReverting { energyBurnToggleReverting = false; return }
        if enabled {
            guard healthKitEnabled else {
                energyBurnToggleReverting = true
                energyBurnEnabled = false
                showAdaptiveGoalAlert(title: String(localized: "Apple Health Needed"), message: String(localized: "Energy Burn uses your measured calories burned from Apple Health. Connect Apple Health first, then turn Energy Burn on."))
                return
            }
            Task {
                if await healthKitManager.fetchRecentEnergySummary(days: 14) == nil {
                    energyBurnToggleReverting = true
                    energyBurnEnabled = false
                    showAdaptiveGoalAlert(title: String(localized: "Not Enough Health Data"), message: String(localized: "Fud AI needs at least 3 recent days of Apple Health energy data before it can use your measured burn."))
                    return
                }
                await recalculateGoalsWithAI()
            }
        } else {
            Task { await recalculateGoalsWithAI() }
        }
    }

    /// Energy Burn toggle resolved to a number from the recent Apple Health window: measured total
    /// when sufficiently available, otherwise measured active energy plus formula BMR. Returns nil
    /// when Energy Burn is off, Health is disconnected, or there isn't enough data.
    private func measuredEnergyTdee(
        for profile: UserProfile,
        history: [HealthEnergyDay]
    ) -> Int? {
        guard energyBurnEnabled, healthKitEnabled else { return nil }
        guard let summary = HealthKitManager.energySummary(from: history, requestedDays: 14) else {
            return nil
        }
        return summary.totalAverageCalories ?? (Int(profile.bmr.rounded()) + summary.activeAverageCalories)
    }

    /// Daily measured energy is only included while Energy Burn and Apple Health are enabled.
    /// HealthKitManager removes Fud AI's own estimated workout samples before aggregation.
    private func measuredEnergyHistory() async -> [HealthEnergyDay] {
        guard energyBurnEnabled, healthKitEnabled else { return [] }
        let history = await healthKitManager.fetchRecentEnergyHistory(days: 14)
        // A user can opt out while HealthKit is suspended. Never pass the completed fetch to an
        // AI provider after either switch has been turned off.
        guard energyBurnEnabled, healthKitEnabled else { return [] }
        return history
    }

    private func makeGoalEvidence(profile: UserProfile, healthEnergy: [HealthEnergyDay]) -> GoalEvidence {
        GoalEvidence.build(
            foods: foodStore.entries,
            weights: weightStore.entries,
            bodyFatEntries: bodyFatStore.entries,
            workoutSessions: strengthWorkoutStore.completedSessions,
            bodyMeasurements: bodyMeasurementStore.entries,
            healthEnergy: healthEnergy,
            profile: profile
        )
    }

    /// Adaptive Goals: automatically re-runs the FULL AI goal calculation (the same one the
    /// Recalculate button uses) about once a week, from the latest logged food + weight trend
    /// (hit-and-trial) and — when Energy Burn is on — the measured Health maintenance anchor.
    /// Silent and non-destructive on AI failure (keeps existing goals; marks checked so it doesn't
    /// retry every app open).
    private func applyAdaptiveGoalsIfDue(force: Bool, showAlert: Bool) async {
        guard adaptiveGoalsEnabled, !isApplyingAdaptiveGoals else { return }
        guard force || AdaptiveGoalSettings.shouldCheckThisWeek() else { return }

        isApplyingAdaptiveGoals = true
        defer { isApplyingAdaptiveGoals = false }

        let snapshot = profile
        let energyBurnSnapshot = energyBurnEnabled
        let healthKitSnapshot = healthKitEnabled
        let healthEnergy = await measuredEnergyHistory()
        let measuredTdee = measuredEnergyTdee(for: snapshot, history: healthEnergy)
        let evidence = makeGoalEvidence(profile: snapshot, healthEnergy: healthEnergy)
        guard adaptiveGoalsEnabled,
              energyBurnEnabled == energyBurnSnapshot,
              healthKitEnabled == healthKitSnapshot
        else { return }
        do {
            let result = try await GeminiService.calculateGoals(
                profile: snapshot,
                measuredTdee: measuredTdee,
                measurement: bodyMeasurementStore.latestEntry,
                evidence: evidence,
                heightMetric: heightMetric,
                weightMetric: weightMetric
            )
            guard adaptiveGoalsEnabled,
                  goalInputsUnchanged(snapshot, profile),
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            AdaptiveGoalSettings.savePreviousTargetsIfNeeded(from: profile)
            profile.customCalories = result.calories
            profile.customProtein = result.protein
            profile.customCarbs = result.carbs
            profile.customFat = result.fat
            profile.autoBalanceMacro = nil
            profile.clearLocks()
            saveProfile()
            markGoalsRecalculated()
            AdaptiveGoalSettings.markCheckedToday()
            if showAlert {
                showAdaptiveGoalAlert(title: String(localized: "Adaptive Goals"), message: String(localized: "Updated to \(energyUnit.format(kcal: result.calories)) from your latest data.") + (result.reason.map { " \($0)" } ?? ""))
            }
        } catch {
            guard adaptiveGoalsEnabled,
                  energyBurnEnabled == energyBurnSnapshot,
                  healthKitEnabled == healthKitSnapshot
            else { return }
            // AI unavailable — keep existing goals. Mark checked so the auto-run doesn't hammer a
            // misconfigured provider on every app open; the user can still Recalculate manually.
            AdaptiveGoalSettings.markCheckedToday()
            if showAlert {
                showAdaptiveGoalAlert(title: String(localized: "Adaptive Goals"), message: String(localized: "Couldn't reach your AI provider — your goals are unchanged. Check your AI provider and API key in Settings."))
            }
        }
    }

    private func showAdaptiveGoalAlert(title: String, message: String) {
        adaptiveGoalAlertTitle = title
        adaptiveGoalAlertMessage = message
        showAdaptiveGoalAlert = true
    }

}

private struct AllergenSensitivitiesDetailView: View {
    let onSave: ([String]) -> Void

    @State private var allergens: [String]
    @State private var value = ""
    @State private var pendingDeletion: String?
    @State private var showImportSource = false
    @State private var showPhotoPicker = false
    @State private var showFileImporter = false
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var isImportingLabReport = false
    @State private var importErrorMessage: String?
    @State private var pendingImportCandidates: [String]?
    @State private var selectedImportNames: Set<String> = []

    init(current: [String], onSave: @escaping ([String]) -> Void) {
        self.onSave = onSave
        _allergens = State(initialValue: current)
    }

    var body: some View {
        List {
            Section {
                if allergens.isEmpty {
                    Text("No sensitivities added")
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(allergens, id: \.self) { allergen in
                        HStack {
                            Text(allergen)
                            Spacer(minLength: 0)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                            Button {
                                pendingDeletion = allergen
                            } label: {
                                Label("Delete", systemImage: "trash.fill")
                            }
                            .tint(.red)
                        }
                    }
                }
            } header: {
                Text("Sensitivities")
            } footer: {
                Text("Used for local label checks. Swipe left to delete. Changes save automatically. Results never indicate that a food is safe.")
            }
            .listRowBackground(AppColors.appCard)

            Section {
                Button {
                    showImportSource = true
                } label: {
                    Label("Import from lab report", systemImage: "doc.text.viewfinder")
                }
                .disabled(isImportingLabReport)
                .foregroundStyle(AppColors.calorie)
            } footer: {
                Text("Extracts possible sensitizations from an ISAC/ALEX-style allergy blood-test report for local checks only. Not a medical diagnosis — confirm every name before adding.")
            }
            .listRowBackground(AppColors.appCard)

            Section {
                TextField("Type an allergen", text: $value)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.done)
                    .onSubmit { addCurrentValue() }
            } footer: {
                Text("Press Return to add.")
            }
            .listRowBackground(AppColors.appCard)
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .navigationTitle("Allergen sensitivities")
        .navigationBarTitleDisplayMode(.inline)
        .overlay {
            if isImportingLabReport {
                ZStack {
                    Color.black.opacity(0.28).ignoresSafeArea()
                    ProgressView("Reading lab report…")
                        .padding(20)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
            }
        }
        .confirmationDialog("Import from lab report", isPresented: $showImportSource, titleVisibility: .visible) {
            Button("Choose Photo") { showPhotoPicker = true }
            Button("Choose File") { showFileImporter = true }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Pick a photo or PDF of your allergy blood-test report.")
        }
        .photosPicker(isPresented: $showPhotoPicker, selection: $selectedPhotoItem, matching: .images)
        .onChange(of: selectedPhotoItem) { _, item in
            guard let item else { return }
            selectedPhotoItem = nil
            Task { await importLabReport(from: item) }
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: [.image, .pdf],
            allowsMultipleSelection: false,
            onCompletion: { result in
                Task { await importLabReport(from: result) }
            }
        )
        .sheet(isPresented: Binding(
            get: { pendingImportCandidates != nil },
            set: { if !$0 { clearPendingImport() } }
        )) {
            LabReportAllergenConfirmationSheet(
                candidates: pendingImportCandidates ?? [],
                selectedNames: $selectedImportNames,
                onCancel: { clearPendingImport() },
                onAdd: { selected in
                    mergeImportedAllergens(selected)
                    clearPendingImport()
                }
            )
        }
        .alert("Delete Allergen?", isPresented: Binding(
            get: { pendingDeletion != nil },
            set: { if !$0 { pendingDeletion = nil } }
        )) {
            Button("Cancel", role: .cancel) { pendingDeletion = nil }
            Button("Delete", role: .destructive) {
                if let pendingDeletion {
                    removeAllergen(pendingDeletion)
                }
                pendingDeletion = nil
            }
        } message: {
            Text("Remove \(pendingDeletion ?? "this allergen") from your sensitivities?")
        }
        .alert("Unable to Import", isPresented: Binding(
            get: { importErrorMessage != nil },
            set: { if !$0 { importErrorMessage = nil } }
        )) {
            Button("OK", role: .cancel) { importErrorMessage = nil }
        } message: {
            Text(importErrorMessage ?? "The lab report could not be read.")
        }
    }

    private func persist(_ next: [String]) {
        allergens = next
        onSave(next)
    }

    private func addCurrentValue() {
        let next = value.trimmingCharacters(in: .whitespacesAndNewlines)
        value = ""
        guard !next.isEmpty else { return }
        guard !allergens.contains(where: { $0.caseInsensitiveCompare(next) == .orderedSame }) else { return }
        persist(allergens + [next])
    }

    private func removeAllergen(_ allergen: String) {
        persist(allergens.filter { $0 != allergen })
    }

    private func mergeImportedAllergens(_ names: [String]) {
        var next = allergens
        var existing = Set(next.map { $0.lowercased() })
        for name in names {
            let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, existing.insert(trimmed.lowercased()).inserted else { continue }
            next.append(trimmed)
        }
        persist(next)
    }

    @MainActor
    private func beginImport() {
        isImportingLabReport = true
        importErrorMessage = nil
    }

    @MainActor
    private func presentImportResults(_ names: [String]) {
        isImportingLabReport = false
        if names.isEmpty {
            importErrorMessage = "No clearly positive or elevated sensitizations were found in this report."
            return
        }
        selectedImportNames = Set(names)
        pendingImportCandidates = names
    }

    @MainActor
    private func failImport(_ error: Error) {
        isImportingLabReport = false
        importErrorMessage = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
    }

    private func clearPendingImport() {
        pendingImportCandidates = nil
        selectedImportNames = []
    }

    private func runLabReportImport(_ loadImages: () async throws -> [UIImage]) async {
        await MainActor.run { beginImport() }
        do {
            let images = try await loadImages()
            guard !images.isEmpty else { throw GeminiService.AnalysisError.imageConversionFailed }
            let names = try await GeminiService.extractAllergensFromLabReport(images: images)
            await MainActor.run { presentImportResults(names) }
        } catch {
            await MainActor.run { failImport(error) }
        }
    }

    private func importLabReport(from item: PhotosPickerItem) async {
        await runLabReportImport {
            guard let data = try await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data) else {
                throw GeminiService.AnalysisError.imageConversionFailed
            }
            return [image]
        }
    }

    private func importLabReport(from result: Result<[URL], Error>) async {
        let url: URL
        switch result {
        case .success(let urls):
            guard let first = urls.first else { return }
            url = first
        case .failure(let error):
            let nsError = error as NSError
            if nsError.domain == NSCocoaErrorDomain && nsError.code == NSUserCancelledError {
                return
            }
            await MainActor.run { failImport(error) }
            return
        }

        await runLabReportImport {
            let accessing = url.startAccessingSecurityScopedResource()
            defer { if accessing { url.stopAccessingSecurityScopedResource() } }
            let data = try Data(contentsOf: url, options: [.mappedIfSafe])
            return try labReportImages(from: data, url: url)
        }
    }

    private func labReportImages(from data: Data, url: URL) throws -> [UIImage] {
        let isPDF = url.pathExtension.lowercased() == "pdf"
            || (try? url.resourceValues(forKeys: [.contentTypeKey]).contentType?.conforms(to: .pdf)) == true
        if isPDF {
            return rasterizePDFPages(data: data, maxPages: 3)
        }
        guard let image = UIImage(data: data) else {
            throw GeminiService.AnalysisError.imageConversionFailed
        }
        return [image]
    }

    private func rasterizePDFPages(data: Data, maxPages: Int) -> [UIImage] {
        guard let document = PDFDocument(data: data), document.pageCount > 0 else { return [] }
        let scale: CGFloat = 2
        return (0..<min(document.pageCount, maxPages)).compactMap { index in
            guard let page = document.page(at: index) else { return nil }
            let bounds = page.bounds(for: .mediaBox)
            let size = CGSize(width: bounds.width * scale, height: bounds.height * scale)
            return UIGraphicsImageRenderer(size: size).image { context in
                UIColor.white.setFill()
                context.fill(CGRect(origin: .zero, size: size))
                context.cgContext.saveGState()
                context.cgContext.translateBy(x: 0, y: size.height)
                context.cgContext.scaleBy(x: scale, y: -scale)
                page.draw(with: .mediaBox, to: context.cgContext)
                context.cgContext.restoreGState()
            }
        }
    }
}

private struct LabReportAllergenConfirmationSheet: View {
    let candidates: [String]
    @Binding var selectedNames: Set<String>
    let onCancel: () -> Void
    let onAdd: ([String]) -> Void

    private var allSelected: Bool {
        !candidates.isEmpty && candidates.allSatisfy(selectedNames.contains)
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button(allSelected ? "Deselect All" : "Select All") {
                        selectedNames = allSelected ? [] : Set(candidates)
                    }
                    .foregroundStyle(AppColors.calorie)
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    ForEach(candidates, id: \.self) { name in
                        Toggle(isOn: selectionBinding(for: name)) {
                            Text(name)
                        }
                        .tint(AppColors.calorie)
                    }
                } header: {
                    Text("Possible sensitizations")
                } footer: {
                    Text("Confirm which names to add. This is not a medical diagnosis and never means a food is safe.")
                }
                .listRowBackground(AppColors.appCard)
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle("Confirm allergens")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add Selected") {
                        onAdd(candidates.filter(selectedNames.contains))
                    }
                    .disabled(selectedNames.isEmpty)
                    .fontWeight(.semibold)
                }
            }
        }
    }

    private func selectionBinding(for name: String) -> Binding<Bool> {
        Binding(
            get: { selectedNames.contains(name) },
            set: { isOn in
                if isOn {
                    selectedNames.insert(name)
                } else {
                    selectedNames.remove(name)
                }
            }
        )
    }
}

#Preview {
    ContentView()
        .environment(FoodStore())
        .environment(WeightStore())
}
