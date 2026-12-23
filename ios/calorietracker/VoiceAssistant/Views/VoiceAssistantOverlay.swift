import PhotosUI
import SwiftUI

/// The root of the assistant's window: the live session (expanded or compact),
/// or the screens shown when it can't run.
struct VoiceAssistantOverlay: View {
    @Bindable var controller: VoiceAssistantController
    let windowActivity: VoiceAssistantWindowActivity
    /// Reports where the assistant's controls are, and whether it covers the app.
    let reportRegions: ([CGRect], Bool) -> Void
    let onStatusBarStyle: (UIStatusBarStyle) -> Void

    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage("appearanceMode") private var appearanceMode = "system"
    @AppStorage(VoiceMascotPreferences.storageKey) private var mascotRaw = ""

    private var coversApp: Bool {
        switch controller.presentation {
        case .hidden: false
        case .session: controller.isExpanded
        case .access, .outOfMinutes, .failed: true
        }
    }

    private var colorScheme: ColorScheme? {
        switch appearanceMode {
        case "light": .light
        case "dark", "darkGray": .dark
        default: nil
        }
    }

    var body: some View {
        content
            .photosPicker(
                isPresented: $controller.photoPickerPresented,
                selection: $controller.photoPickerItems,
                maxSelectionCount: controller.photoPickerLimit,
                selectionBehavior: .ordered,
                matching: .images
            )
            .onChange(of: controller.photoPickerItems) { _, items in
                controller.photosPicked(items)
            }
            .onChange(of: controller.photoPickerPresented) { _, presented in
                if !presented { controller.photoPickerDismissed() }
            }
            .sheet(item: $controller.sheet) { sheet in
                switch sheet {
                case .paywall: HostedPaywallView()
                case .credits: HostedCreditsSheet()
                }
            }
            .onPreferenceChange(VoiceAssistantRegionsKey.self) { regions in
                reportRegions(regions, coversApp)
            }
            .onChange(of: coversApp, initial: true) { _, covers in
                onStatusBarStyle(covers ? .lightContent : .default)
            }
            .tint(AppThemeColor.color(for: appThemeColorRaw).color)
            .environment(\.voiceAssistantAnimationActive, windowActivity.isActive)
            .preferredColorScheme(colorScheme)
            .animation(.spring(response: 0.42, dampingFraction: 0.86), value: controller.isExpanded)
            .animation(.easeInOut(duration: 0.25), value: controller.presentation)
    }

    @ViewBuilder
    private var content: some View {
        switch controller.presentation {
        case .hidden:
            Color.clear
        case .session:
            if controller.isExpanded {
                VoiceAssistantExpandedView(controller: controller)
                    .transition(.opacity)
            } else {
                VoiceAssistantCompactView(controller: controller)
                    .transition(.opacity)
            }
        case .access(let reason):
            VoiceAssistantPanel(controller: controller, mascot: VoiceMascotPreferences.decode(mascotRaw).profile) {
                VoiceAssistantAccessContent(controller: controller, reason: reason)
            }
        case .outOfMinutes:
            VoiceAssistantPanel(controller: controller, mascot: VoiceMascotPreferences.decode(mascotRaw).profile) {
                VoiceAssistantOutOfMinutesContent(controller: controller)
            }
        case .failed(let failure):
            VoiceAssistantPanel(controller: controller, mascot: VoiceMascotPreferences.decode(mascotRaw).profile) {
                VoiceAssistantFailureContent(controller: controller, failure: failure)
            }
        }
    }
}

// MARK: - Expanded

/// The full-screen assistant: the animated mascot, live captions, the camera when open,
/// and cards.
private struct VoiceAssistantExpandedView: View {
    @Bindable var controller: VoiceAssistantController

    var body: some View {
        ZStack {
            AppColors.appBackground
                .ignoresSafeArea()
                .accessibilityHidden(true)

            VStack(spacing: 14) {
                header

                if controller.cameraMode != nil {
                    VoiceAssistantCameraPanel(controller: controller)
                        .padding(.horizontal, 20)
                    HStack(spacing: 14) {
                        mascot(size: 72)
                        VoiceAssistantCaptions(controller: controller, compact: true)
                    }
                    .padding(.horizontal, 20)
                } else {
                    Spacer(minLength: 0)
                    mascot(size: 280)
                    VoiceAssistantCaptions(controller: controller, compact: false)
                        .padding(.horizontal, 28)
                    Spacer(minLength: 0)
                }

                VoiceAssistantCardStack(controller: controller, maximumCards: controller.cameraMode == nil ? 3 : 2)
                    .padding(.horizontal, 16)

                if let banner = controller.banner {
                    Text(banner)
                        .font(.system(.footnote, design: .rounded, weight: .medium))
                        .foregroundStyle(.white.opacity(0.75))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                        .transition(.opacity)
                }
            }
            .padding(.bottom, 12)
        }
        .environment(\.colorScheme, .dark)
        .accessibilityAction(.escape) { controller.minimize() }
    }

    private var header: some View {
        HStack {
            Button {
                controller.minimize()
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(.white.opacity(0.85))
                    .frame(width: 44, height: 44)
                    .background(.white.opacity(0.1), in: Circle())
            }
            .accessibilityLabel(Text("Minimize"))
            .accessibilityIdentifier("voiceAssistant.minimize")

            Spacer()

            VoiceAssistantStatusLabel(controller: controller)

            Spacer()

            Button {
                controller.dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(.white.opacity(0.85))
                    .frame(width: 44, height: 44)
                    .background(.white.opacity(0.1), in: Circle())
            }
            .accessibilityLabel(Text("End conversation"))
            .accessibilityIdentifier("voiceAssistant.end")
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
    }

    private func mascot(size: CGFloat) -> some View {
        VoiceMascotView(mode: controller.orbMode, profile: controller.sessionMascot, level: controller.currentLevel)
            .frame(maxWidth: size, maxHeight: size)
    }
}

/// "Listening…", the provider, and hosted minutes left.
private struct VoiceAssistantStatusLabel: View {
    let controller: VoiceAssistantController

    var body: some View {
        VStack(spacing: 2) {
            Text(VoiceAssistantStatusText.text(for: controller))
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(.white.opacity(0.9))
            if let detail {
                Text(detail)
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.white.opacity(0.55))
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }

    private var detail: String? {
        guard let provider = controller.provider else { return nil }
        if provider == .hosted, let seconds = controller.hostedSecondsRemaining {
            let minutes = max(0, seconds / 60)
            return String(localized: "\(minutes) min left")
        }
        return provider.localizedName
    }
}

enum VoiceAssistantStatusText {
    static func text(for controller: VoiceAssistantController) -> String {
        if controller.phase == .connecting { return String(localized: "Connecting…") }
        switch controller.orbMode {
        case .idle: return String(localized: "Connecting…")
        case .listening: return String(localized: "Listening…")
        case .thinking: return String(localized: "Thinking…")
        case .speaking: return String(localized: "Speaking…")
        }
    }
}

/// What the user said and what the assistant is saying.
private struct VoiceAssistantCaptions: View {
    let controller: VoiceAssistantController
    let compact: Bool

    var body: some View {
        VStack(alignment: compact ? .leading : .center, spacing: 8) {
            if !controller.userCaption.isEmpty {
                Text(controller.userCaption)
                    .font(.system(compact ? .footnote : .callout, design: .rounded))
                    .foregroundStyle(.white.opacity(0.55))
                    .lineLimit(2)
                    .truncationMode(.head)
                    .accessibilityLabel(Text("You said: \(controller.userCaption)"))
            }
            if !controller.assistantCaption.isEmpty {
                Text(controller.assistantCaption)
                    .font(.system(compact ? .subheadline : .title3, design: .rounded, weight: .medium))
                    .foregroundStyle(.white.opacity(0.92))
                    .lineLimit(compact ? 3 : 5)
                    .truncationMode(.head)
            }
        }
        .multilineTextAlignment(compact ? .leading : .center)
        .frame(maxWidth: .infinity, alignment: compact ? .leading : .center)
        .contentTransition(.opacity)
        .animation(.easeInOut(duration: 0.2), value: controller.assistantCaption)
        .accessibilityElement(children: .contain)
    }
}

// MARK: - Compact

/// A floating orb bubble with a caption pill above the tab bar, so the app stays
/// visible while the assistant navigates.
private struct VoiceAssistantCompactView: View {
    @Bindable var controller: VoiceAssistantController

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Spacer(minLength: 0)
            VoiceAssistantCardStack(controller: controller, maximumCards: 2, floats: true)
                .frame(maxWidth: 360, alignment: .leading)
            HStack(alignment: .bottom, spacing: 10) {
                Button {
                    controller.isExpanded = true
                } label: {
                    VoiceAssistantMascotBubble(controller: controller)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Voice assistant"))
                .accessibilityValue(Text(VoiceAssistantStatusText.text(for: controller)))
                .accessibilityHint(Text("Expands the assistant"))
                .accessibilityIdentifier("voiceAssistant.bubble")
                .voiceAssistantInteractive()

                captionPill
                    .voiceAssistantInteractive()
            }
        }
        .padding(.leading, 24)
        .padding(.trailing, 96)
        .padding(.bottom, controller.navigator.contentBottomInset + 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
        .ignoresSafeArea(edges: .bottom)
    }

    private var captionText: String {
        if controller.isAssistantSpeaking || controller.userCaption.isEmpty {
            if !controller.assistantCaption.isEmpty { return controller.assistantCaption }
        }
        if !controller.userCaption.isEmpty { return controller.userCaption }
        return VoiceAssistantStatusText.text(for: controller)
    }

    private var captionPill: some View {
        HStack(alignment: .center, spacing: 6) {
            Text(captionText)
                .font(.system(.footnote, design: .rounded, weight: .medium))
                .lineLimit(2)
                .truncationMode(.head)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentTransition(.opacity)
            Button {
                controller.dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.secondary)
                    .frame(width: 30, height: 30)
                    .background(Color.primary.opacity(0.08), in: Circle())
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("End conversation"))
            .accessibilityIdentifier("voiceAssistant.compactEnd")
        }
        .padding(.leading, 16)
        .padding(.trailing, 2)
        .padding(.vertical, 2)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}

/// The mascot is also the button that expands a minimized session.
private struct VoiceAssistantMascotBubble: View {
    let controller: VoiceAssistantController
    var size: CGFloat = 60

    var body: some View {
        VoiceMascotView(mode: controller.orbMode, profile: controller.sessionMascot, level: controller.currentLevel)
        .frame(width: size, height: size)
        .contentShape(Rectangle())
    }
}

// MARK: - Cards

private struct VoiceAssistantCardStack: View {
    let controller: VoiceAssistantController
    let maximumCards: Int
    /// Over the app instead of the assistant's own dark page.
    var floats = false

    var body: some View {
        VStack(spacing: 8) {
            ForEach(controller.cards.cards.suffix(maximumCards)) { card in
                VoiceAssistantCardView(controller: controller, card: card, floats: floats)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .voiceAssistantInteractive()
            }
        }
        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: controller.cards.cards.map(\.id))
    }
}

private struct VoiceAssistantCardView: View {
    let controller: VoiceAssistantController
    let card: VoiceAssistantCard
    let floats: Bool
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous)
        Group {
            switch card.content {
            case .draft(let draft):
                draftCard(draft)
            case .confirmation(let confirmation):
                confirmationCard(confirmation)
            case .undo(let undo):
                undoCard(undo)
            case .notice(let notice):
                noticeCard(notice)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        // Glass keeps a floating card apart from the app's own cards behind it.
        .background(floats ? AnyShapeStyle(.regularMaterial) : AnyShapeStyle(AppColors.appCard), in: shape)
    }

    private func draftCard(_ draft: VoiceAssistantCard.Draft) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                if let thumbnail = draft.thumbnail {
                    Image(uiImage: thumbnail)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 48, height: 48)
                        .clipShape(RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
                        .accessibilityHidden(true)
                } else {
                    AppIconTile(
                        draft.isWorkout ? "figure.strengthtraining.traditional" : "fork.knife",
                        color: draft.isWorkout ? AppColors.energyBurn : AppColors.food,
                        size: 40
                    )
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(draft.title)
                        .font(.system(.headline, design: .rounded, weight: .bold))
                        .lineLimit(2)
                    ForEach(Array(draft.lines.prefix(4).enumerated()), id: \.offset) { _, line in
                        Text(line)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    if draft.lines.count > 4 {
                        Text("+\(draft.lines.count - 4) more")
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
            }
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 1) {
                    if let calories = draft.calories {
                        Text(draft.isWorkout ? String(localized: "≈ \(energyUnit.format(kcal: calories)) burned") : energyUnit.format(kcal: calories))
                            .font(.system(.headline, design: .rounded, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(AppColors.calorie)
                    }
                    if let macros = draft.macros {
                        Text(macros)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if draft.isLogged {
                    Label {
                        Text(draft.isWorkout ? String(localized: "Added") : String(localized: "Logged"))
                    } icon: {
                        Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
                    }
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                } else {
                    Button(draft.isWorkout ? LocalizedStringKey("Add") : LocalizedStringKey("Log This")) {
                        controller.logDraft(draft.draftID)
                    }
                    .buttonStyle(VoiceCardButtonStyle(isMain: true))
                    .accessibilityIdentifier("voiceAssistant.card.log")
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voiceAssistant.card.draft")
    }

    private func confirmationCard(_ confirmation: VoiceAssistantCard.Confirmation) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Label {
                Text(confirmation.text)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .fixedSize(horizontal: false, vertical: true)
            } icon: {
                Image(systemName: "questionmark.circle.fill")
                    .foregroundStyle(AppColors.calorie)
            }
            HStack(spacing: 10) {
                Button("Cancel") { controller.cancelCard(card.id) }
                    .buttonStyle(VoiceCardButtonStyle(fillsWidth: true))
                .accessibilityIdentifier("voiceAssistant.card.cancel")
                Button("Confirm") { controller.confirmCard(card.id) }
                    .buttonStyle(VoiceCardButtonStyle(isMain: true, fillsWidth: true))
                .accessibilityIdentifier("voiceAssistant.card.confirm")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voiceAssistant.card.confirmation")
    }

    private func undoCard(_ undo: VoiceAssistantCard.Undo) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: "checkmark.circle.fill")
                    .foregroundStyle(.green)
                    .accessibilityHidden(true)
                Text(undo.text)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                Button("Undo") { controller.undoCard(card.id) }
                    .buttonStyle(VoiceCardButtonStyle())
                .accessibilityIdentifier("voiceAssistant.card.undo")
            }
            ProgressView(timerInterval: Date.now...max(undo.expiresAt, Date.now.addingTimeInterval(0.1)), countsDown: true) {
                EmptyView()
            } currentValueLabel: {
                EmptyView()
            }
            .progressViewStyle(.linear)
            .tint(AppColors.calorie)
            .accessibilityHidden(true)
        }
        .accessibilityElement(children: .contain)
    }

    private func noticeCard(_ notice: VoiceAssistantCard.Notice) -> some View {
        HStack(alignment: .center, spacing: 10) {
            Image(systemName: "exclamationmark.circle.fill")
                .foregroundStyle(AppColors.warning)
                .accessibilityHidden(true)
            Text(notice.text)
                .font(.system(.subheadline, design: .rounded, weight: .medium))
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            switch notice.action {
            case .none:
                EmptyView()
            case .buyCredits:
                Button(String(localized: "Buy Credits")) { controller.noticeAction(.buyCredits) }
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .buttonStyle(.borderless)
            case .openAISettings:
                Button(String(localized: "AI Settings")) { controller.noticeAction(.openAISettings) }
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .buttonStyle(.borderless)
            }
            Button {
                controller.dismissCard(card.id)
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.secondary)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .padding(-8)
            .accessibilityLabel(Text("Dismiss"))
        }
    }
}

/// The buttons on a card, lower than a page's own.
private struct VoiceCardButtonStyle: ButtonStyle {
    var isMain = false
    var fillsWidth = false

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
        configuration.label
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(isMain ? AppColors.onCalorie : Color.primary)
            .padding(.horizontal, 18)
            .frame(maxWidth: fillsWidth ? .infinity : nil, minHeight: 44)
            .background(isMain ? AppColors.calorie : Color.primary.opacity(0.08), in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.8 : 1)
    }
}

// MARK: - Camera

/// The assistant's camera: a live preview with a shutter for food, or a scan
/// frame for barcodes.
private struct VoiceAssistantCameraPanel: View {
    let controller: VoiceAssistantController

    var body: some View {
        ZStack {
            VoiceAssistantCameraPreview(
                session: controller.camera.session,
                onFocus: { [camera = controller.camera] devicePoint in camera.focus(at: devicePoint) }
            )
            .accessibilityLabel(Text("Camera preview"))

            if controller.cameraMode == .barcode {
                // Decoration only: taps go through to the preview to focus.
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(.white.opacity(0.9), lineWidth: 3)
                    .frame(height: 140)
                    .padding(.horizontal, 36)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
                VStack {
                    Spacer()
                    Text("Point the camera at the barcode")
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(.black.opacity(0.45), in: Capsule())
                        .padding(.bottom, 16)
                }
                .allowsHitTesting(false)
            } else {
                VStack {
                    Spacer()
                    Button {
                        controller.shutterTapped()
                    } label: {
                        ZStack {
                            Circle()
                                .strokeBorder(.white, lineWidth: 4)
                                .frame(width: 70, height: 70)
                            Circle()
                                .fill(.white.opacity(controller.isCapturingPhoto ? 0.4 : 0.95))
                                .frame(width: 56, height: 56)
                            if controller.isCapturingPhoto {
                                ProgressView()
                                    .tint(.black)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .disabled(controller.isCapturingPhoto)
                    .accessibilityLabel(Text("Take photo"))
                    .accessibilityIdentifier("voiceAssistant.camera.shutter")
                    .padding(.bottom, 16)
                }
            }

            VStack {
                HStack {
                    Spacer()
                    Button {
                        controller.closeCameraTapped()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(.black.opacity(0.45), in: Circle())
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel(Text("Close camera"))
                    .accessibilityIdentifier("voiceAssistant.camera.close")
                }
                Spacer()
            }
            .padding(6)
        }
        .aspectRatio(3 / 4, contentMode: .fit)
        .frame(maxHeight: 460)
        .clipShape(RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
    }
}

// MARK: - Panels shown when there is no session

/// A dimmed backdrop with a centered card; tapping outside closes it.
private struct VoiceAssistantPanel<Content: View>: View {
    let controller: VoiceAssistantController
    let mascot: VoiceMascotProfile
    @ViewBuilder let content: Content
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        ZStack {
            Color.black.opacity(0.55)
                .ignoresSafeArea()
                .onTapGesture { controller.dismiss() }
                .accessibilityHidden(true)
            // Large text scrolls instead of cutting the buttons' words.
            ViewThatFits(in: .vertical) {
                card
                ScrollView { card }
            }
            .frame(maxWidth: 420)
            .background(AppColors.appBackground)
            // Clipped, so scrolled text ends at the card's edge.
            .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
            // A thin edge in dark mode, where the card is as black as the dimmed page behind it.
            .overlay {
                if colorScheme == .dark {
                    RoundedRectangle(cornerRadius: 28, style: .continuous).strokeBorder(.white.opacity(0.16))
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 8)
        }
    }

    private var card: some View {
        VStack(spacing: 18) {
            VoiceMascotView(mode: .idle, profile: mascot)
                .frame(width: 96, height: 96)
            content
        }
        .padding([.horizontal, .top], 24)
        .padding(.bottom, 14)
    }
}

private struct VoiceAssistantPanelButton: View {
    let title: String
    let prominent: Bool
    let identifier: String
    let action: () -> Void

    var body: some View {
        Group {
            if prominent {
                Button(title, action: action).buttonStyle(AppPrimaryButtonStyle())
            } else {
                Button(title, action: action).buttonStyle(AppSecondaryButtonStyle())
            }
        }
        .accessibilityIdentifier(identifier)
    }
}

/// "Not Now" or "Close" under a panel's buttons.
private struct VoiceAssistantPanelDismiss: View {
    let title: String
    let controller: VoiceAssistantController

    var body: some View {
        Button(title) { controller.dismiss() }
            .buttonStyle(PopupQuietButtonStyle())
            .padding(.top, -6)
    }
}

private struct VoiceAssistantAccessContent: View {
    let controller: VoiceAssistantController
    let reason: VoiceAssistantAccessReason

    var body: some View {
        VStack(spacing: 16) {
            VStack(spacing: 8) {
                Text("Talk to Fud AI")
                    .font(.system(.title2, design: .rounded, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityIdentifier("voiceAssistant.access.title")
                Text(message)
                    .font(.system(.callout, design: .rounded))
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            VStack(spacing: 10) {
                if reason == .needsQwenSetup {
                    VoiceAssistantPanelButton(title: String(localized: "Set up Qwen Live"), prominent: true, identifier: "voiceAssistant.access.qwenSetup") {
                        controller.openVoiceSettings()
                    }
                } else if case .missingKey = reason {
                    VoiceAssistantPanelButton(title: String(localized: "Add an API Key"), prominent: true, identifier: "voiceAssistant.access.addKey") {
                        controller.openAISettings()
                    }
                    VoiceAssistantPanelButton(title: String(localized: "See Plus & Pro Plans"), prominent: false, identifier: "voiceAssistant.access.subscribe") {
                        controller.sheet = .paywall
                    }
                } else {
                    VoiceAssistantPanelButton(title: String(localized: "See Plus & Pro Plans"), prominent: true, identifier: "voiceAssistant.access.subscribe") {
                        controller.sheet = .paywall
                    }
                    VoiceAssistantPanelButton(title: String(localized: "Add an API Key"), prominent: false, identifier: "voiceAssistant.access.addKey") {
                        controller.openAISettings()
                    }
                }
                VoiceAssistantPanelDismiss(title: String(localized: "Not Now"), controller: controller)
                    .accessibilityIdentifier("voiceAssistant.access.notNow")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voiceAssistantAccessExplanation")
    }

    private var message: String {
        switch reason {
        case .noProvider:
            String(localized: "Talk to log meals, scan food and barcodes, and ask about your progress. The voice assistant runs on a Fud AI Plus or Pro plan, or on your own Gemini, OpenAI, xAI or Qwen API key.")
        case .needsSubscription:
            String(localized: "Fud AI voice is included with Plus and Pro. Subscribe, or add your own Gemini, OpenAI, xAI or Qwen API key and choose it in Settings → Voice Assistant.")
        case .missingKey(let provider):
            String(localized: "Add your \(provider.displayName) API key in AI settings to talk through \(provider.displayName), or subscribe to Plus or Pro to use Fud AI voice.")
        case .needsQwenSetup:
            String(localized: "Add your Singapore workspace ID and workspace API key in Settings → Voice Assistant.")
        }
    }
}

private struct VoiceAssistantOutOfMinutesContent: View {
    let controller: VoiceAssistantController

    var body: some View {
        VStack(spacing: 16) {
            VStack(spacing: 8) {
                Text("You're out of voice minutes")
                    .font(.system(.title2, design: .rounded, weight: .bold))
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                Text("Your plan's voice minutes for this month are used up. Buy credits to keep talking (4 credits a minute), or use your own Gemini, OpenAI, xAI or Qwen key.")
                    .font(.system(.callout, design: .rounded))
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            VStack(spacing: 10) {
                VoiceAssistantPanelButton(title: String(localized: "Buy Credits"), prominent: true, identifier: "voiceAssistant.minutes.buyCredits") {
                    controller.sheet = RevenueCatManager.shared.hasHostedEntitlement ? .credits : .paywall
                }
                VoiceAssistantPanelButton(title: String(localized: "Add an API Key"), prominent: false, identifier: "voiceAssistant.minutes.addKey") {
                    controller.openAISettings()
                }
                VoiceAssistantPanelDismiss(title: String(localized: "Not Now"), controller: controller)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voiceAssistantOutOfMinutes")
    }
}

private struct VoiceAssistantFailureContent: View {
    let controller: VoiceAssistantController
    let failure: VoiceAssistantFailure

    var body: some View {
        VStack(spacing: 16) {
            Text(failure.message)
                .font(.system(.body, design: .rounded, weight: .medium))
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            VStack(spacing: 10) {
                switch failure.action {
                case .retry:
                    VoiceAssistantPanelButton(title: String(localized: "Try Again"), prominent: true, identifier: "voiceAssistant.failure.retry") {
                        controller.retry()
                    }
                case .openSystemSettings:
                    VoiceAssistantPanelButton(title: String(localized: "Open Settings"), prominent: true, identifier: "voiceAssistant.failure.settings") {
                        controller.openSystemSettings()
                    }
                case .openAISettings:
                    VoiceAssistantPanelButton(title: String(localized: "AI Settings"), prominent: true, identifier: "voiceAssistant.failure.aiSettings") {
                        controller.openAISettings()
                    }
                case nil:
                    EmptyView()
                }
                VoiceAssistantPanelDismiss(title: String(localized: "Close"), controller: controller)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voiceAssistantFailure")
    }
}
