import Photos
import SwiftUI
import UIKit

/// What opens the full-screen Wrapped experience.
struct WrappedPresentation: Identifiable {
    enum Mode {
        /// The launch showing: the cards, then the follow-up pop-ups after Close.
        case automatic
        /// From the Progress banner: the cards only.
        case reopened
        /// A launch after Close whose follow-ups were not all finished.
        case followUpsOnly
    }

    let id = UUID()
    var report: WrappedReport
    var units: WrappedUnits
    var mode: Mode
    var startCard: WrappedCard? = nil
    var startFollowUp: WrappedSeason.FollowUp? = nil
    /// What other popups had already asked when this one opened.
    var askedBefore = PostUpdatePrompts.asked()
}

/// The one place Wrapped is shown from, at the app's root, so nothing in a tab (a banner
/// that disappears, a rebuilt view) can take the story off screen before Close.
@MainActor
@Observable
final class WrappedPresenter {
    static let shared = WrappedPresenter()
    var presentation: WrappedPresentation?
    /// True from the moment the story appears until it finishes.
    var isOnScreen = false

    func finish() {
        presentation = nil
        isOnScreen = false
    }
}

/// Reads the app's stores into Wrapped's pure input.
enum WrappedSource {
    static func input(
        foods: [FoodEntry],
        water: [WaterEntry],
        weights: [WeightEntry],
        strengthSessions: [StrengthWorkoutSession],
        importedWorkouts: [ImportedHealthWorkout],
        profile: UserProfile?,
        defaults: UserDefaults = .standard
    ) -> WrappedInput {
        var input = WrappedInput()
        input.foods = foods.map {
            WrappedInput.Food(name: $0.name, calories: $0.calories, protein: $0.protein, timestamp: $0.timestamp, meal: $0.mealType)
        }
        input.water = water.map { WrappedInput.Water(date: $0.date, milliliters: $0.milliliters) }
        input.waterTrackingOn = defaults.bool(forKey: WaterSettings.enabledKey)
        let goal = defaults.integer(forKey: WaterSettings.dailyGoalKey)
        input.waterGoalMilliliters = goal > 0 ? goal : WaterSettings.defaultDailyGoalMl
        input.weights = weights.map { WrappedInput.Weight(date: $0.date, kilograms: $0.weightKg) }
        input.workouts = strengthSessions.map { WrappedInput.Workout(date: $0.calendarDiaryDate, minutes: $0.durationMinutes) }
            + importedWorkouts.map { WrappedInput.Workout(date: $0.calendarDiaryDate, minutes: $0.durationMinutes) }
        if let profile {
            input.weightGoal = profile.goal
            input.goalWeightKg = profile.goalWeightKg
            input.proteinGoal = profile.effectiveProtein
        }
        return input
    }

    static func followUpsDone(_ defaults: UserDefaults = .standard) -> Set<WrappedSeason.FollowUp> {
        Set(WrappedSeason.FollowUp.allCases.filter { defaults.bool(forKey: $0.doneKey) })
    }
}

// MARK: - Flow

struct WrappedFlowView: View {
    let presentation: WrappedPresentation
    var onFinish: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var index = 0
    /// start() runs once: a second onAppear (after the app comes back, say) must not rewind.
    @State private var started = false
    /// Set once the plans have loaded (or failed to); the Plus and Pro decision waits for it.
    @State private var offeringsSettled = false
    /// Close was tapped: a second tap while the plans load does nothing.
    @State private var closing = false
    /// True while a follow-ups-only showing waits for the plans before its first pop-up.
    @State private var preparingFollowUps = false
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var forward = true
    @State private var followUp: WrappedSeason.FollowUp?
    @State private var shareImage: WrappedShareImage?
    @State private var toast: String?
    @State private var isSaving = false

    private var cards: [WrappedCard] { presentation.report.cards }
    private var card: WrappedCard { cards[min(index, cards.count - 1)] }

    var body: some View {
        ZStack {
            if let followUp {
                WrappedFollowUpView(followUp: followUp, animated: !reduceMotion) {
                    advanceFollowUp(after: followUp)
                }
                .id(followUp)
                .transition(reduceMotion ? .opacity : .asymmetric(insertion: .move(edge: .trailing).combined(with: .opacity), removal: .opacity))
            } else if preparingFollowUps {
                WrappedBackground(palette: WrappedPalette.forFollowUp(.follow), seed: 7, animated: false)
                    .overlay { ProgressView().tint(.white) }
            } else {
                stories
            }
        }
        .environment(\.colorScheme, .dark)
        .statusBarHidden()
        // Only Close on the last card (or a follow-up's own button) ends it.
        .interactiveDismissDisabled()
        .onAppear(perform: start)
        .sheet(item: $shareImage) { item in
            WrappedActivityView(items: [item.image])
                .presentationDetents([.medium, .large])
        }
    }

    private func start() {
        WrappedPresenter.shared.isOnScreen = true
        guard !started else { return }
        started = true
        // The Plus and Pro pop-up needs to know whether the plans can be bought. If loading
        // fails (or is slow) it is left out this time without being marked done.
        Task {
            await RevenueCatManager.shared.loadOfferings()
            offeringsSettled = true
        }
        if presentation.mode == .followUpsOnly || presentation.startFollowUp != nil {
            if let start = presentation.startFollowUp {
                followUp = start
                return
            }
            preparingFollowUps = true
            Task {
                await waitForOfferings()
                preparingFollowUps = false
                followUp = nextFollowUp(after: nil)
                if followUp == nil { onFinish() }
            }
            return
        }
        if let startCard = presentation.startCard, let position = cards.firstIndex(of: startCard) {
            index = position
        }
    }

    // MARK: Stories

    private var stories: some View {
        ZStack {
            WrappedBackground(palette: WrappedPalette.forCard(card), seed: index, animated: !reduceMotion)
                .animation(.easeInOut(duration: 0.5), value: index)
            if card == .summary {
                WrappedConfetti(animated: !reduceMotion)
                    .ignoresSafeArea()
            }

            GeometryReader { proxy in
                WrappedCardContent(
                    card: card, report: presentation.report, units: presentation.units,
                    isStatic: reduceMotion, compact: proxy.size.height < 720
                )
                    .padding(.horizontal, card == .summary ? 16 : 26)
                    .padding(.top, 34)
                    .padding(.bottom, card == .summary ? 150 : 96)
                    .id(card)
                    .transition(cardTransition)
                    .frame(width: proxy.size.width, height: proxy.size.height)
                    .contentShape(Rectangle())
                    .onTapGesture(coordinateSpace: .local) { location in
                        go(by: WrappedLaunchRules.tapStep(
                            leadingX: WrappedLaunchRules.leadingX(location.x, width: proxy.size.width,
                                                                  rightToLeft: layoutDirection == .rightToLeft),
                            width: proxy.size.width
                        ))
                    }
                    .gesture(
                        DragGesture(minimumDistance: 24)
                            .onEnded { value in
                                guard abs(value.translation.width) > abs(value.translation.height),
                                      abs(value.translation.width) > 50 else { return }
                                go(by: value.translation.width < 0 ? 1 : -1)
                            }
                    )
            }
            .accessibilityElement(children: .contain)

            VStack(spacing: 0) {
                progressBars
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                Spacer()
                if let toast {
                    Text(verbatim: toast)
                        .font(.system(.subheadline, design: .rounded, weight: .bold))
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .background(.black.opacity(0.55), in: Capsule())
                        .transition(.opacity.combined(with: .move(edge: .bottom)))
                        .padding(.bottom, 12)
                }
                controls
                    .padding(.horizontal, 20)
                    .padding(.bottom, 12)
            }
            .foregroundStyle(.white)
        }
        .accessibilityAction(named: Text("Next", tableName: WrappedText.table)) { go(by: 1) }
        .accessibilityAction(named: Text("Previous", tableName: WrappedText.table)) { go(by: -1) }
    }

    private var cardTransition: AnyTransition {
        if reduceMotion { return .opacity }
        return .asymmetric(
            insertion: .move(edge: forward ? .trailing : .leading).combined(with: .opacity),
            removal: .move(edge: forward ? .leading : .trailing).combined(with: .opacity)
        )
    }

    private var progressBars: some View {
        HStack(spacing: 5) {
            ForEach(cards.indices, id: \.self) { position in
                Capsule()
                    .fill(.white.opacity(0.25))
                    .overlay(alignment: .leading) {
                        Capsule()
                            .fill(.white)
                            .frame(maxWidth: position <= index ? .infinity : 0)
                    }
                    .frame(height: 4)
                    .clipShape(Capsule())
            }
        }
        .animation(reduceMotion ? nil : .easeOut(duration: 0.35), value: index)
        .accessibilityElement()
        .accessibilityLabel(Text("Card \(index + 1) of \(cards.count)", tableName: WrappedText.table))
        .accessibilityIdentifier("wrappedProgress")
    }

    @ViewBuilder
    private var controls: some View {
        if card == .summary {
            summaryControls
        } else {
            cardControls
        }
    }

    /// The share card: a big Share, then Previous, Save and Close.
    private var summaryControls: some View {
        VStack(spacing: 10) {
            Button(action: share) {
                Label {
                    Text("Share", tableName: WrappedText.table)
                } icon: {
                    Image(systemName: "square.and.arrow.up")
                }
                .font(.system(size: 19, weight: .heavy, design: .rounded))
                .foregroundStyle(.black)
                .frame(maxWidth: .infinity)
                .frame(height: 56)
                .background(.white, in: Capsule())
                .shadow(color: .black.opacity(0.25), radius: 12, y: 6)
            }
            .accessibilityIdentifier("wrappedShare")
            HStack(spacing: 10) {
                circleButton(symbol: "chevron.left", label: Text("Previous", tableName: WrappedText.table), filled: false) {
                    go(by: -1)
                }
                capsuleButton(symbol: "arrow.down.to.line", title: String(localized: "Save", table: WrappedText.table), wide: true) {
                    Task { await save() }
                }
                .disabled(isSaving)
                Button(action: close) {
                    Text("Close", tableName: WrappedText.table)
                        .font(.system(size: 17, weight: .heavy, design: .rounded))
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(.white.opacity(0.18), in: Capsule())
                        .overlay(Capsule().strokeBorder(.white.opacity(0.3), lineWidth: 1.5))
                }
                .accessibilityIdentifier("wrappedClose")
            }
        }
        .lineLimit(1)
    }

    private var cardControls: some View {
        HStack(spacing: 10) {
            circleButton(symbol: "chevron.left", label: Text("Previous", tableName: WrappedText.table), filled: false) {
                go(by: -1)
            }
            .opacity(index == 0 ? 0.35 : 1)
            .disabled(index == 0)

            Spacer(minLength: 0)
            capsuleButton(symbol: "arrow.down.to.line", title: String(localized: "Save", table: WrappedText.table)) {
                Task { await save() }
            }
            .disabled(isSaving)
            capsuleButton(symbol: "square.and.arrow.up", title: String(localized: "Share", table: WrappedText.table), action: share)
            Spacer(minLength: 0)
            circleButton(symbol: "chevron.right", label: Text("Next", tableName: WrappedText.table), filled: true) {
                go(by: 1)
            }
            .accessibilityIdentifier("wrappedNext")
        }
        .lineLimit(1)
    }

    private func share() {
        if let image = renderCard() { shareImage = WrappedShareImage(image: image) }
    }

    private func circleButton(symbol: String, label: Text, filled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 20, weight: .heavy))
                .foregroundStyle(filled ? .black : .white)
                .frame(width: 54, height: 54)
                .background(filled ? AnyShapeStyle(.white) : AnyShapeStyle(.white.opacity(0.18)), in: Circle())
        }
        .accessibilityLabel(label)
    }

    private func capsuleButton(symbol: String, title: String, wide: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: symbol)
                Text(verbatim: title)
                    .minimumScaleFactor(0.7)
            }
            .font(.system(size: wide ? 17 : 15, weight: .bold, design: .rounded))
            .padding(.horizontal, 14)
            .frame(maxWidth: wide ? .infinity : nil)
            .frame(height: wide ? 54 : 44)
            .background(.white.opacity(0.18), in: Capsule())
            .overlay(Capsule().strokeBorder(.white.opacity(0.2), lineWidth: 1))
        }
    }

    private func go(by step: Int) {
        let next = index + step
        guard cards.indices.contains(next) else { return }
        forward = step > 0
        AppHaptics.impact(.light)
        if reduceMotion {
            index = next
        } else {
            withAnimation(.spring(response: 0.45, dampingFraction: 0.9)) { index = next }
        }
    }

    // MARK: Close and follow-ups

    private func close() {
        guard !closing else { return }
        closing = true
        // Only the first, automatic showing completes Wrapped; a replay from the banner
        // must not use it up.
        guard WrappedLaunchRules.closeCompletes(presentation.mode) else {
            onFinish()
            return
        }
        UserDefaults.standard.set(true, forKey: WrappedSeason.completedKey)
        WrappedNotification.cancel()
        Task {
            await waitForOfferings()
            guard let first = nextFollowUp(after: nil) else {
                onFinish()
                return
            }
            withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.4)) { followUp = first }
        }
    }

    /// Waits for the plans for a few seconds at most. A slow store leaves the Plus and Pro
    /// pop-up out this time (it is not marked done) rather than holding a spinner nobody can
    /// close, or a Close that seems to do nothing.
    private func waitForOfferings(atMost limit: Duration = .seconds(4)) async {
        let deadline = ContinuousClock.now + limit
        while !offeringsSettled, ContinuousClock.now < deadline {
            try? await Task.sleep(for: .milliseconds(100))
        }
    }

    private func advanceFollowUp(after current: WrappedSeason.FollowUp) {
        UserDefaults.standard.set(true, forKey: current.doneKey)
        guard let next = nextFollowUp(after: current) else {
            onFinish()
            return
        }
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.4)) { followUp = next }
    }

    private func nextFollowUp(after current: WrappedSeason.FollowUp?) -> WrappedSeason.FollowUp? {
        let pending = WrappedSeason.pendingFollowUps(
            done: WrappedSource.followUpsDone(),
            plansOffered: PostUpdatePrompts.isHostedUpsellEligible,
            asked: presentation.askedBefore
        )
        guard let current, let position = WrappedSeason.FollowUp.allCases.firstIndex(of: current) else { return pending.first }
        return pending.first { WrappedSeason.FollowUp.allCases.firstIndex(of: $0)! > position }
    }

    // MARK: Save and share

    private func renderCard() -> UIImage? {
        WrappedExport.image(card: card, report: presentation.report, units: presentation.units, seed: index)
    }

    private func save() async {
        guard let image = renderCard() else { return }
        isSaving = true
        defer { isSaving = false }
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            show(toast: String(localized: "Allow Fud AI to add photos in Settings to save cards.", table: WrappedText.table))
            return
        }
        let saved: Bool = await withCheckedContinuation { continuation in
            PHPhotoLibrary.shared().performChanges({
                PHAssetCreationRequest.creationRequestForAsset(from: image)
            }) { success, _ in
                continuation.resume(returning: success)
            }
        }
        if saved { AppHaptics.impact(.medium) }
        show(toast: saved
            ? String(localized: "Saved to Photos", table: WrappedText.table)
            : String(localized: "Couldn't save the card. Try again.", table: WrappedText.table))
    }

    private func show(toast text: String) {
        withAnimation(.spring) { toast = text }
        Task {
            try? await Task.sleep(for: .seconds(2))
            withAnimation(.easeOut) { if toast == text { toast = nil } }
        }
    }
}

// MARK: - Export

struct WrappedShareImage: Identifiable {
    let id = UUID()
    let image: UIImage
}

/// The card as a 1080×1920 image: no buttons or progress bars, a small footer instead.
enum WrappedExport {
    static let size = CGSize(width: 360, height: 640)

    @MainActor
    static func image(card: WrappedCard, report: WrappedReport, units: WrappedUnits, seed: Int) -> UIImage? {
        let view = ZStack {
            WrappedBackground(palette: WrappedPalette.forCard(card), seed: seed, animated: false)
            if card == .summary { WrappedConfetti(animated: false) }
            VStack(spacing: 0) {
                WrappedCardContent(card: card, report: report, units: units, isStatic: true)
                    .padding(.horizontal, card == .summary ? 14 : 26)
                    .padding(.top, card == .summary ? 22 : 40)
                    .padding(.bottom, card == .summary ? 8 : 16)
                HStack(spacing: 6) {
                    Image("onboardingLogo")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 18, height: 18)
                    Text(verbatim: "Fud AI Wrapped 2026 · fud-ai.app")
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .foregroundStyle(.white.opacity(0.85))
                }
                .padding(.bottom, 26)
            }
        }
        .frame(width: size.width, height: size.height)
        .clipped()
        .environment(\.colorScheme, .dark)
        .environment(\.dynamicTypeSize, .large)

        let renderer = ImageRenderer(content: view)
        renderer.proposedSize = ProposedViewSize(size)
        renderer.scale = 3
        return renderer.uiImage
    }
}

struct WrappedActivityView: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

// MARK: - Banner

/// "Your 2026 Wrapped" at the top of Progress › Progress during the season.
struct WrappedBanner: View {
    var action: () -> Void
    var hide: () -> Void
    /// While the year is being worked out after a tap.
    var isLoading = false
    @State private var confirmingHide = false

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(WrappedMascot.assetName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 58, height: 58)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text("Your 2026 Wrapped", tableName: WrappedText.table)
                        .font(.system(.title3, design: .rounded, weight: .heavy))
                    Text("Relive your year on Fud AI", tableName: WrappedText.table)
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(.white.opacity(0.85))
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                ZStack {
                    if isLoading {
                        ProgressView()
                            .tint(.white)
                            .controlSize(.regular)
                            .frame(width: 34, height: 34)
                            .background(.white.opacity(0.2), in: Circle())
                    } else {
                        Image(systemName: "play.circle.fill")
                            .font(.system(size: 34))
                    }
                }
                .accessibilityHidden(true)
                .padding(.trailing, 18)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .background {
                WrappedBackground(palette: WrappedPalette.forCard(.intro), seed: 3, animated: false)
                    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            }
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(.white.opacity(0.18), lineWidth: 1))
            .shadow(color: Color(hex: 0xAF52DE).opacity(0.3), radius: 14, y: 6)
            // The whole card answers the tap, empty space included.
            .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(isLoading)
        .accessibilityIdentifier("wrappedBanner")
        .overlay(alignment: .topTrailing) {
            Button {
                confirmingHide = true
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(.white.opacity(0.9))
                    .frame(width: 24, height: 24)
                    .background(.black.opacity(0.25), in: Circle())
                    // Kept to the corner so it never covers the play button.
                    .frame(width: 34, height: 34)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .padding(2)
            .accessibilityLabel(Text("Hide Wrapped", tableName: WrappedText.table))
            .accessibilityIdentifier("wrappedBanner.hide")
        }
        .alert(Text("Hide your 2026 Wrapped?", tableName: WrappedText.table), isPresented: $confirmingHide) {
            Button(role: .destructive) {
                withAnimation { hide() }
            } label: {
                Text("Hide", tableName: WrappedText.table)
            }
            Button(role: .cancel) {} label: {
                Text("Cancel", tableName: WrappedText.table)
            }
        } message: {
            Text("You can turn it back on in Settings.", tableName: WrappedText.table)
        }
    }
}

/// "Fud AI Wrapped" in Settings, shown only in the season. Off does the same as Hide.
struct WrappedSettingsToggle: View {
    @AppStorage(WrappedSeason.hiddenKey) private var hidden = false

    var body: some View {
        Toggle(isOn: Binding(get: { !hidden }, set: { WrappedNotification.setHidden(!$0) })) {
            Label {
                Text("Fud AI Wrapped", tableName: WrappedText.table)
            } icon: {
                Image(systemName: "sparkles")
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .tint(AppColors.calorie)
        .accessibilityIdentifier("settings.wrapped.enabled")
    }
}