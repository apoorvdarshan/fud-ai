import PhotosUI
import SwiftUI
import UIKit

/// "Coach" tab — a persistent AI conversation that has access to the user's profile,
/// weight history, food log, computed forecast, and workout diary. Handles multi-turn
/// chat with memory, a reset button, and prompt chips.
struct ChatView: View {
    /// What Coach can look up beyond the logs below.
    let appData: CoachAppDataSource

    @Environment(ChatStore.self) private var chatStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(BodyFatStore.self) private var bodyFatStore
    @Environment(BodyMeasurementStore.self) private var bodyMeasurementStore
    @Environment(FoodStore.self) private var foodStore
    @Environment(FastingStore.self) private var fastingStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"

    @State private var draft = ""
    @State private var attachedImage: UIImage?
    @State private var capturedImage: UIImage?
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var isSending = false
    @State private var errorMessage: String?
    /// What to offer under this one error.
    @State private var limitHelp: (error: String, ways: AILimitHelp)?
    @State private var showHostedQuotaPaywall = false
    @State private var showHostedPaywall = false
    @State private var showHostedCredits = false
    @State private var showResetConfirmation = false
    @State private var showCamera = false
    @State private var showPhotoPicker = false
    @State private var voice = CoachVoiceRecorder()
    @State private var voicePressStart: Date?
    @State private var voicePulse = false
    @FocusState private var isInputFocused: Bool
    @ScaledMetric(relativeTo: .body) private var composerControlSize = 40.0

    private var userProfile: UserProfile { profileStore.profile }
    private var messages: [ChatMessage] { chatStore.messages }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Group {
                    // A first message that hit a limit was taken back, but its error is shown.
                    if messages.isEmpty, errorMessage == nil || errorMessage != limitHelp?.error {
                        emptyState
                    } else {
                        messageList
                    }
                }
                .contentShape(Rectangle())
                .simultaneousGesture(
                    TapGesture().onEnded { isInputFocused = false }
                )

                if !messages.isEmpty {
                    promptChips
                }

                inputArea
            }
            .readableWidth()
            .background(AppColors.appBackground)
            .navigationTitle("Coach")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        if !messages.isEmpty { showResetConfirmation = true }
                    } label: {
                        Image(systemName: "arrow.counterclockwise")
                            .foregroundStyle(messages.isEmpty ? Color.secondary : AppColors.calorie)
                    }
                    .disabled(messages.isEmpty)
                    .accessibilityLabel("Reset Chat")
                }
            }
            .alert("Reset Chat", isPresented: $showResetConfirmation) {
                Button("Cancel", role: .cancel) { }
                Button("Reset", role: .destructive) {
                    chatStore.reset()
                    errorMessage = nil
                }
            } message: {
                Text("Clear all messages and start fresh? This can't be undone.")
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
                    onSwitchBYOK: { errorMessage = nil }
                )
            }
            .sheet(isPresented: $showHostedPaywall) {
                HostedPaywallView()
            }
            .sheet(isPresented: $showHostedCredits) {
                HostedCreditsSheet()
            }
            .fullScreenCover(isPresented: $showCamera) {
                CameraView(image: $capturedImage)
                    .ignoresSafeArea()
            }
            .photosPicker(isPresented: $showPhotoPicker, selection: $selectedPhotoItem, matching: .images)
            .onChange(of: capturedImage) { _, newValue in
                guard let image = newValue else { return }
                capturedImage = nil
                attachedImage = image
                errorMessage = nil
            }
            .onChange(of: selectedPhotoItem) { _, newValue in
                guard let item = newValue else { return }
                selectedPhotoItem = nil
                Task {
                    do {
                        guard let data = try await item.loadTransferable(type: Data.self),
                              let image = UIImage(data: data) else {
                            await MainActor.run { errorMessage = String(localized: "Could not load that photo.") }
                            return
                        }
                        await MainActor.run {
                            attachedImage = image
                            errorMessage = nil
                        }
                    } catch {
                        await MainActor.run {
                            errorMessage = String(localized: "Could not load that photo.")
                        }
                    }
                }
            }
        }
    }

    // MARK: - Sections

    /// Under the message that the person's own AI ran out of its limit.
    private func limitActions(_ help: AILimitHelp) -> some View {
        FlashAdaptiveStack {
            Button("Add a Backup", action: help.addBackup)
                .accessibilityIdentifier("coach.limit.backup")
            if let hosted = help.hosted {
                Button("Let Fud AI Run the AI") {
                    if hosted == .plans { showHostedPaywall = true }
                    else { VoiceAssistantNavigator.shared.show(.settings, settingsSection: .aiAccess) }
                }
                .accessibilityIdentifier("coach.limit.hosted")
            }
        }
        .buttonStyle(SettingsPillButtonStyle())
    }

    private var emptyState: some View {
        ScrollView {
            VStack(spacing: AppLayout.sectionSpacing) {
                VStack(spacing: 14) {
                    AppIconTile("bubble.left.and.bubble.right.fill", size: 56)
                    VStack(spacing: 6) {
                        Text("Ask your Coach")
                            .font(.system(.title2, design: .rounded, weight: .bold))
                        Text("Your coach can see your nutrition, goals, and workout diary. Ask about food, progress, recovery, or your training plan.")
                            .font(.system(.subheadline, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                    .accessibilityElement(children: .combine)
                }

                emptyPrompts
            }
            .padding(.horizontal, AppLayout.sideMargin)
            .padding(.top, 48)
            .padding(.bottom, AppLayout.sectionSpacing)
        }
        .scrollDismissesKeyboard(.interactively)
        .scrollIndicators(.hidden)
    }

    private var messageList: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 14) {
                    ForEach(messages) { msg in
                        MessageBubble(
                            message: msg,
                            onAddProposal: { addProposal($0, in: msg) },
                            onDismissProposal: { chatStore.dismissExerciseProposal($0.id, in: msg.id) }
                        )
                            .id(msg.id)
                    }
                    if isSending {
                        HStack(alignment: .top, spacing: 8) {
                            CoachAssistantBadge()
                            TypingIndicator()
                                .padding(.horizontal, 16)
                                .frame(minHeight: 44)
                                .background(AppColors.appCard, in: CoachBubbleShape.shape(isUser: false))
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal)
                        .id("typing")
                    }
                    if let err = errorMessage {
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(.red)
                                .accessibilityHidden(true)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(err)
                                if let limitHelp, limitHelp.error == err { limitActions(limitHelp.ways) }
                            }
                        }
                        .font(.system(.footnote, design: .rounded, weight: .medium))
                        .appCard(padding: 14)
                        .padding(.horizontal)
                    }
                }
                .padding(.top, 14)
                .padding(.bottom, 16)
            }
            .scrollDismissesKeyboard(.immediately)
            .onAppear {
                guard let lastID = messages.last?.id else { return }
                DispatchQueue.main.async {
                    proxy.scrollTo(lastID, anchor: .bottom)
                }
            }
            .onChange(of: messages.count) { _, _ in
                withAnimation { proxy.scrollTo(messages.last?.id, anchor: .bottom) }
            }
            .onChange(of: isSending) { _, sending in
                if sending { withAnimation { proxy.scrollTo("typing", anchor: .bottom) } }
            }
            .onChange(of: isInputFocused) { _, focused in
                guard focused, let lastID = messages.last?.id else { return }
                // Animate alongside the keyboard for responsiveness.
                withAnimation(.easeOut(duration: 0.25)) {
                    proxy.scrollTo(lastID, anchor: .bottom)
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardDidShowNotification)) { _ in
                // Fires *after* the keyboard is fully shown — by now the ScrollView's
                // safe-area inset is definitely applied, so this re-anchor catches the
                // case where the initial scroll ran against the pre-keyboard viewport
                // (bubble was hidden until the user typed and forced a re-layout).
                guard isInputFocused, let lastID = messages.last?.id else { return }
                withAnimation(.easeOut(duration: 0.2)) {
                    proxy.scrollTo(lastID, anchor: .bottom)
                }
            }
        }
    }

    private var suggestedPrompts: [String] {
        var values: [String]
        switch userProfile.goal {
        case .lose:
            values = [
                "What's my expected weight in 30 days?",
                "How do I lose weight faster safely?",
                "Am I eating too much?",
                "What should I eat for dinner?",
            ]
        case .gain:
            values = [
                "What's my expected weight in 30 days?",
                "How do I gain weight healthily?",
                "Am I eating enough?",
                "High-protein foods I can add?",
            ]
        case .maintain:
            values = [
                "Am I holding my weight?",
                "What's my average intake?",
                "Macro suggestions?",
                "How's my trend?",
            ]
        }
        if !strengthWorkoutStore.completedSessions.isEmpty {
            values.insert("Analyze my last 4 weeks of training", at: 0)
        }
        return values
    }

    private var emptyPrompts: some View {
        let prompts = Array(suggestedPrompts.prefix(4))
        return VStack(spacing: 0) {
            ForEach(prompts, id: \.self) { prompt in
                Button {
                    draft = LocalizedDisplayText.text(prompt)
                    send()
                } label: {
                    HStack(spacing: 12) {
                        Text(LocalizedDisplayText.text(prompt))
                            .font(.system(.body, design: .rounded, weight: .medium))
                            .multilineTextAlignment(.leading)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Image(systemName: "arrow.up.right")
                            .font(.system(.footnote, weight: .semibold))
                            .foregroundStyle(AppColors.calorie)
                            .accessibilityHidden(true)
                    }
                    .padding(.vertical, 8)
                    .frame(minHeight: 52)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(isSending)
                if prompt != prompts.last { Divider() }
            }
        }
        .padding(.vertical, 4)
        .padding(.horizontal, AppLayout.cardPadding)
        .appCard(padding: 0)
    }

    /// Context-aware suggested prompts — pick a different set based on goal to keep them relevant.
    private var promptChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(suggestedPrompts, id: \.self) { chip in
                    let title = LocalizedDisplayText.text(chip)
                    AppChip(title: title, isSelected: false) {
                        draft = title
                        send()
                    }
                    .disabled(isSending)
                }
            }
            .padding(.horizontal, AppLayout.sideMargin)
            .padding(.top, 4)
        }
    }

    private var inputArea: some View {
        VStack(spacing: 8) {
            if let attachedImage {
                attachmentPreview(attachedImage)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }

            inputBar
        }
        .animation(.easeInOut(duration: 0.18), value: attachedImage == nil)
        .onChange(of: voice.submittedTranscript) { _, newValue in
            guard let text = newValue, !text.isEmpty else { return }
            draft = text
            send()
            voice.submittedTranscript = nil
        }
    }

    private func attachmentPreview(_ image: UIImage) -> some View {
        HStack(spacing: 12) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 56, height: 56)
                .clipShape(RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text("Image attached")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                Text("Send with your Coach message")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }

            Spacer(minLength: 0)

            Button {
                attachedImage = nil
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(.secondary)
                    .frame(width: 32, height: 32)
                    .background(Color.primary.opacity(0.06), in: Circle())
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Remove photo"))
        }
        .appCard(padding: 12)
        .padding(.horizontal, AppLayout.sideMargin)
    }

    private var inputBar: some View {
        HStack(spacing: 4) {
            // Left region: attach + text field, or the live recording indicator.
            Group {
                if voice.phase == .idle {
                    HStack(spacing: 4) {
                        attachMenu
                        TextField("Ask Coach…", text: $draft, axis: .vertical)
                            .accessibilityIdentifier("coach.input")
                            .font(.system(.body, design: .rounded))
                            .lineLimit(1...5)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 12)
                            .focused($isInputFocused)
                    }
                } else {
                    recordingIndicator
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            // Trailing control (kept as the stable last child).
            trailingControl
        }
        .padding(.horizontal, 4)
        .padding(.vertical, 2)
        .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 25, style: .continuous))
        .padding(.horizontal, AppLayout.sideMargin)
        .padding(.bottom, 10)
        .padding(.top, 4)
    }

    private func composerIcon(_ systemImage: String, tint: Color, fill: Color) -> some View {
        RoundControlIcon(systemImage: systemImage, tint: tint, fill: fill)
    }

    private var attachMenu: some View {
        Menu {
            Button { openCamera() } label: { Label("Camera", systemImage: "camera.fill") }
            Button { showPhotoPicker = true } label: { Label("Photo Library", systemImage: "photo.on.rectangle") }
        } label: {
            composerIcon(
                attachedImage == nil ? "plus" : "photo.fill",
                tint: AppColors.calorie,
                fill: AppColors.calorie.opacity(0.14)
            )
        }
        .disabled(isSending)
    }

    @ViewBuilder private var trailingControl: some View {
        switch voice.phase {
        case .locked:
            HStack(spacing: 4) {
                voiceCancelButton
                voiceSendButton
            }
        case .transcribing:
            ProgressView()
                .frame(width: composerControlSize, height: composerControlSize)
        case .idle where canSend:
            sendButton
                .animation(.easeInOut(duration: 0.15), value: canSend)
        default: // idle-empty or holding — keep the mic mounted through the press
            micButton
        }
    }

    private var sendButton: some View {
        Button {
            send()
        } label: {
            composerIcon("arrow.up", tint: AppColors.onCalorie, fill: AppColors.calorie)
        }
        .disabled(!canSend)
    }

    private var micButton: some View {
        let holding = voice.phase == .holding
        return composerIcon(
            "mic.fill",
            tint: holding ? .white : AppColors.calorie,
            fill: holding ? .red : AppColors.calorie.opacity(0.14)
        )
        .scaleEffect(holding ? 1.25 : 1.0)
        .animation(.easeInOut(duration: 0.15), value: holding)
        .gesture(micGesture)
        .id("coachMic")
    }

    private var micGesture: some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                if voice.phase == .idle {
                    isInputFocused = false
                    voicePressStart = Date()
                    voice.begin()
                }
                voice.updateDrag(value.translation.width, threshold: 90)
            }
            .onEnded { value in
                let held = voicePressStart.map { Date().timeIntervalSince($0) } ?? 0
                if value.translation.width < -90 {
                    voice.cancel()
                } else if held < 0.35 && abs(value.translation.width) < 24 {
                    voice.lock()
                } else {
                    voice.stopAndSend()
                }
                voicePressStart = nil
            }
    }

    private var voiceSendButton: some View {
        Button {
            voice.stopAndSend()
        } label: {
            composerIcon("arrow.up", tint: AppColors.onCalorie, fill: AppColors.calorie)
        }
    }

    private var voiceCancelButton: some View {
        Button {
            voice.cancel()
        } label: {
            composerIcon("trash", tint: .red, fill: Color.primary.opacity(0.06))
        }
        .buttonStyle(.plain)
    }

    private var recordingIndicator: some View {
        HStack(spacing: 8) {
            if voice.phase == .transcribing {
                ProgressView().controlSize(.small)
                Text("Transcribing…")
                    .font(.system(.callout, design: .rounded))
                    .foregroundStyle(.secondary)
            } else {
                Circle()
                    .fill(Color.red)
                    .frame(width: 9, height: 9)
                    .opacity(voicePulse ? 0.3 : 1.0)
                    .onAppear {
                        withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) {
                            voicePulse = true
                        }
                    }
                    .onDisappear { voicePulse = false }
                Text(formatVoiceElapsed(voice.elapsed))
                    .font(.system(.callout, design: .rounded, weight: .medium))
                    .monospacedDigit()
                Text(voiceHint)
                    .font(.system(.callout, design: .rounded))
                    .foregroundStyle(voice.cancelArmed ? .red : .secondary)
                    .lineLimit(1)
            }
        }
        .padding(.leading, 12)
        .padding(.vertical, 12)
    }

    private var voiceHint: String {
        if voice.phase == .holding {
            return voice.cancelArmed
                ? String(localized: "Release to cancel", comment: "Shown while holding the microphone button with the finger far enough to cancel the voice message.")
                : String(localized: "‹ slide to cancel", comment: "Shown while holding the microphone button. ‹ points to where the finger slides to cancel the voice message.")
        }
        return voice.liveText.isEmpty ? String(localized: "Listening…") : voice.liveText
    }

    private var canSend: Bool {
        !isSending && (!draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || attachedImage != nil)
    }

    // MARK: - Send

    private func send() {
        let typedText = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        let image = attachedImage
        guard (!typedText.isEmpty || image != nil), !isSending else { return }

        let text = typedText.isEmpty ? String(localized: "Analyze this image.") : typedText
        let imageDataForAI = image.flatMap {
            resizedJPEGData(from: $0, maxDimension: 1600, compressionQuality: 0.78)
        }
        let thumbnailData = image.flatMap {
            resizedJPEGData(from: $0, maxDimension: 700, compressionQuality: 0.68)
        }
        if image != nil, imageDataForAI == nil {
            errorMessage = String(localized: "Failed to process the image.")
            return
        }

        let question = ChatMessage(role: .user, content: text, attachmentImageData: thumbnailData)
        chatStore.append(question)
        draft = ""
        attachedImage = nil
        errorMessage = nil
        limitHelp = nil
        isSending = true
        let historyForCall = chatStore.contextMessages().dropLast()  // exclude the user msg we just appended

        let sessionID = chatStore.messages.first?.id.uuidString.lowercased()
        let resetRevision = chatStore.resetRevision
        let proposals = CoachExerciseProposalCollector()

        Task {
            defer { isSending = false }
            do {
                let request = HostedBackup.Request()
                let reply = try await HostedBackup.track(request) {
                    try await ChatService.sendMessage(
                        history: Array(historyForCall),
                        newUserMessage: text,
                        imageData: imageDataForAI,
                        profile: userProfile,
                        weights: weightStore.entries,
                        bodyFats: bodyFatStore.entries,
                        measurements: bodyMeasurementStore.entries,
                        foods: foodStore.loggedEntries,
                        fastingSessions: fastingStore.sessions,
                        heightMetric: heightUnitRaw == "cm",
                        weightMetric: weightUnitRaw == "kg",
                        workoutSessions: strengthWorkoutStore.completedSessions,
                        workoutPlans: Array(strengthWorkoutStore.dayPlans.values),
                        workoutPreferences: strengthWorkoutStore.preferences,
                        workoutAccessEnabled: true,
                        exerciseLibrary: strengthWorkoutStore.exerciseLibrary.exercises,
                        // No cards that add exercises to a diary they have hidden.
                        proposals: userProfile.trainsOutsideApp ? nil : proposals,
                        appData: appData,
                        // Stays the same until the chat is cleared, because every chat starts with a message of its own.
                        sessionID: sessionID
                    )
                }
                guard resetRevision == chatStore.resetRevision else { return }
                chatStore.append(ChatMessage(
                    role: .assistant,
                    content: reply,
                    exerciseProposals: proposals.proposals.isEmpty ? nil : proposals.proposals,
                    answeredBy: request.answeredBy?.rawValue
                ))
            } catch {
                guard resetRevision == chatStore.resetRevision else { return }
                if let quotaError = error as? HostedAIQuotaError {
                    switch quotaError {
                    case .quotaExceeded:
                        showHostedQuotaPaywall = true
                    case .noActiveSubscription:
                        showHostedPaywall = true
                    case .notHostedMode, .rateLimited:
                        errorMessage = quotaError.errorDescription
                    }
                } else {
                    let help = await AILimitHelp.current(for: error, photos: image == nil ? 0 : 1)
                    guard resetRevision == chatStore.resetRevision else { return }
                    let message = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
                    limitHelp = help.map { (message, $0) }
                    errorMessage = message
                    // They may leave to set something up, so the message waits in the text field.
                    if help != nil, draft.isEmpty, attachedImage == nil {
                        chatStore.remove(question.id)
                        draft = typedText
                        attachedImage = image
                    }
                }
            }
        }
    }

    /// The user confirmed a Coach proposal. ChatStore runs the write only while the card is
    /// pending, so a second tap (or a card already added) never writes again.
    private func addProposal(_ proposal: CoachExerciseProposal, in message: ChatMessage) {
        do {
            try chatStore.addExerciseProposal(proposal.id, in: message.id) { pending in
                try CoachExerciseProposalApplier.apply(pending, to: strengthWorkoutStore)
            }
            errorMessage = nil
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func openCamera() {
        guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
            errorMessage = String(localized: "Camera is not available on this device.")
            return
        }
        showCamera = true
    }

    private func resizedJPEGData(from image: UIImage, maxDimension: CGFloat, compressionQuality: CGFloat) -> Data? {
        let originalSize = image.size
        let longestSide = max(originalSize.width, originalSize.height)
        guard longestSide > 0 else {
            return image.jpegData(compressionQuality: compressionQuality)
        }

        let scale = min(1, maxDimension / longestSide)
        let targetSize = CGSize(width: originalSize.width * scale, height: originalSize.height * scale)
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let resized = renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
        return resized.jpegData(compressionQuality: compressionQuality)
    }
}

// MARK: - Supporting views

/// Lightweight Markdown renderer for assistant chat bubbles — handles the formatting the Coach
/// actually emits: #/##/### headings, "- / * / • / 1." lists, ``` code fences ```, `inline code`,
/// **bold**, *italic*, and [links](url). Block layout is done here; inline styling uses
/// AttributedString's inline-only markdown so no third-party dependency is needed.
private struct MarkdownMessageText: View {
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(MarkdownMessageBlockCache.blocks(for: text)) { block in
                switch block.kind {
                case .heading(let level):
                    Text(inline(block.text))
                        .font(.system(headingStyle(level), design: .rounded, weight: .bold))
                case .bullet:
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text("•").font(.system(.body, design: .rounded, weight: .bold)).foregroundStyle(.secondary)
                        Text(inline(block.text)).font(.system(.body, design: .rounded))
                    }
                case .numbered(let number):
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text("\(number).").font(.system(.body, design: .rounded, weight: .medium))
                        Text(inline(block.text)).font(.system(.body, design: .rounded))
                    }
                case .code:
                    Text(block.text)
                        .font(.system(.callout, design: .monospaced))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(10)
                        .background(Color.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
                case .paragraph:
                    Text(inline(block.text)).font(.system(.body, design: .rounded))
                }
            }
        }
    }

    private func headingStyle(_ level: Int) -> Font.TextStyle {
        switch level {
        case 1: return .title3
        case 2: return .headline
        default: return .subheadline
        }
    }

    private func inline(_ string: String) -> AttributedString {
        (try? AttributedString(markdown: string, options: .init(
            interpretedSyntax: .inlineOnlyPreservingWhitespace,
            failurePolicy: .returnPartiallyParsedIfPossible
        ))) ?? AttributedString(string)
    }

    struct Block: Identifiable, Equatable {
        enum Kind: Equatable { case heading(Int), bullet, numbered(String), code, paragraph }
        let id: String
        let kind: Kind
        let text: String
    }

    fileprivate static func parse(_ raw: String) -> [Block] {
        var blocks: [Block] = []
        let lines = raw.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n")
        var index = 0
        var blockIndex = 0
        while index < lines.count {
            let trimmed = lines[index].trimmingCharacters(in: .whitespaces)

            if trimmed.hasPrefix("```") {
                var codeLines: [String] = []
                index += 1
                while index < lines.count, !lines[index].trimmingCharacters(in: .whitespaces).hasPrefix("```") {
                    codeLines.append(lines[index])
                    index += 1
                }
                index += 1 // skip the closing fence
                let text = codeLines.joined(separator: "\n")
                blocks.append(Block(id: "code-\(blockIndex)", kind: .code, text: text))
                blockIndex += 1
                continue
            }

            if trimmed.isEmpty { index += 1; continue }

            if let level = headingLevel(trimmed) {
                let content = String(trimmed.drop(while: { $0 == "#" })).trimmingCharacters(in: .whitespaces)
                blocks.append(Block(id: "heading-\(blockIndex)", kind: .heading(level), text: content))
            } else if ["- ", "* ", "+ ", "• "].contains(where: trimmed.hasPrefix) {
                blocks.append(Block(id: "bullet-\(blockIndex)", kind: .bullet, text: String(trimmed.dropFirst(2)).trimmingCharacters(in: .whitespaces)))
            } else if let (number, rest) = numberedItem(trimmed) {
                blocks.append(Block(id: "numbered-\(blockIndex)", kind: .numbered(number), text: rest))
            } else {
                blocks.append(Block(id: "paragraph-\(blockIndex)", kind: .paragraph, text: trimmed))
            }
            blockIndex += 1
            index += 1
        }
        return blocks
    }

    private static func headingLevel(_ string: String) -> Int? {
        let hashes = string.prefix(while: { $0 == "#" }).count
        guard hashes >= 1, hashes <= 3, string.dropFirst(hashes).first == " " else { return nil }
        return hashes
    }

    private static func numberedItem(_ string: String) -> (String, String)? {
        guard let dotIndex = string.firstIndex(of: ".") else { return nil }
        let numberPart = string[string.startIndex..<dotIndex]
        guard !numberPart.isEmpty, numberPart.allSatisfy(\.isNumber),
              string[string.index(after: dotIndex)...].first == " " else { return nil }
        let rest = String(string[string.index(after: dotIndex)...]).trimmingCharacters(in: .whitespaces)
        return (String(numberPart), rest)
    }
}

private enum MarkdownMessageBlockCache {
    private static let cache: NSCache<NSString, NSArray> = {
        let cache = NSCache<NSString, NSArray>()
        cache.countLimit = 48
        return cache
    }()

    static func blocks(for text: String) -> [MarkdownMessageText.Block] {
        let key = text as NSString
        if let cached = cache.object(forKey: key) as? [MarkdownMessageText.Block] {
            return cached
        }
        let parsed = MarkdownMessageText.parse(text)
        cache.setObject(parsed as NSArray, forKey: key)
        return parsed
    }
}

/// 18 corners like a card, with a tight one next to whoever is speaking.
private enum CoachBubbleShape {
    static func shape(isUser: Bool) -> UnevenRoundedRectangle {
        let corner = AppLayout.cardCorner
        return UnevenRoundedRectangle(
            topLeadingRadius: isUser ? corner : 6,
            bottomLeadingRadius: corner,
            bottomTrailingRadius: corner,
            topTrailingRadius: isUser ? 6 : corner,
            style: .continuous
        )
    }
}

private struct MessageBubble: View {
    let message: ChatMessage
    var onAddProposal: (CoachExerciseProposal) -> Void = { _ in }
    var onDismissProposal: (CoachExerciseProposal) -> Void = { _ in }

    private var isUser: Bool { message.role == .user }

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            if !isUser {
                CoachAssistantBadge()
            } else {
                Spacer(minLength: 48)
            }

            if let proposals = message.exerciseProposals, !isUser, !proposals.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    bubble
                    ForEach(proposals) { proposal in
                        CoachProposalCard(
                            proposal: proposal,
                            onAdd: { onAddProposal(proposal) },
                            onDismiss: { onDismissProposal(proposal) }
                        )
                    }
                }
            } else {
                bubble
            }

            if !isUser { Spacer(minLength: 12) }
        }
        .padding(.horizontal)
    }

    private var bubble: some View {
        VStack(alignment: .leading, spacing: 9) {
            if let imageData = message.attachmentImageData,
               let uiImage = UIImage(data: imageData) {
                Image(uiImage: uiImage)
                    .resizable()
                    .scaledToFill()
                    .frame(width: 196, height: 140)
                    .clipShape(RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
            }

            if isUser {
                // User's own typed text — show verbatim, no markdown.
                Text(message.content)
                    .font(.system(.body, design: .rounded))
                    .textSelection(.enabled)
                    .foregroundStyle(AppColors.onCalorie)
            } else {
                // Coach replies often use markdown — render it.
                MarkdownMessageText(text: message.content)
                    .textSelection(.enabled)
                    .foregroundStyle(.primary)
                if let model = message.answeredBy.flatMap(AIProvider.init(rawValue:)) {
                    Text(HostedBackupText.coachNote(model))
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
        }
            .padding(.horizontal, 16)
            .padding(.vertical, 11)
            .background(isUser ? AppColors.calorie : AppColors.appCard, in: CoachBubbleShape.shape(isUser: isUser))
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// A workout change Coach proposed. Nothing is saved until the user taps Add; once resolved the
/// card shows its outcome instead of the buttons.
private struct CoachProposalCard: View {
    let proposal: CoachExerciseProposal
    let onAdd: () -> Void
    let onDismiss: () -> Void
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                AppIconTile(
                    proposal.kind == .customExercise ? "plus.square.on.square" : "calendar.badge.plus",
                    color: AppColors.energyBurn
                )
                VStack(alignment: .leading, spacing: 2) {
                    Group {
                        if proposal.kind == .customExercise {
                            Text("New custom exercise", comment: "Title of a Coach chat card proposing a new custom exercise for the user's library.")
                        } else {
                            Text("Add to workout", comment: "Title of a Coach chat card proposing to add an exercise to the user's workout diary.")
                        }
                    }
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    Text(verbatim: proposal.name)
                        .font(.system(.headline, design: .rounded, weight: .bold))
                }
            }

            VStack(alignment: .leading, spacing: 3) {
                if !details.isEmpty { Text(verbatim: details.joined(separator: " · ")) }
                if !proposal.instructions.isEmpty {
                    Text(verbatim: proposal.instructions.joined(separator: "\n"))
                        .lineLimit(4)
                        .padding(.top, 2)
                }
            }
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)

            outcome
        }
        .appCard()
    }

    @ViewBuilder private var outcome: some View {
        switch proposal.status {
        case .pending:
            // Side by side; one above the other when the words get too large for half a card.
            let layout = dynamicTypeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 10))
            layout {
                Button(action: onAdd) {
                    Text("Add")
                }
                .buttonStyle(AppPrimaryButtonStyle())
                // VoiceOver hears which exercise each card's button acts on; Voice Control still
                // answers to the visible word.
                .accessibilityLabel(addAccessibilityLabel)
                .accessibilityInputLabels([Text("Add"), addAccessibilityLabel])

                Button(action: onDismiss) {
                    Text(Self.dismissTitle)
                }
                .buttonStyle(AppSecondaryButtonStyle())
                .accessibilityLabel(dismissAccessibilityLabel)
                .accessibilityInputLabels([Text(Self.dismissTitle), dismissAccessibilityLabel])
            }
        case .added:
            Label {
                Text("Added")
            } icon: {
                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
        case .dismissed:
            Label {
                Text("Dismissed", comment: "Outcome shown on a Coach chat card after the user dismissed the proposed workout change.")
            } icon: {
                Image(systemName: "xmark.circle")
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(.secondary)
        }
    }

    /// Its own key: the shared "Dismiss" closes things elsewhere, and most languages translate
    /// it as "Close", which reads wrongly for declining a suggestion.
    private static var dismissTitle: String {
        String(
            localized: "coach.proposal.dismiss",
            defaultValue: "Dismiss",
            comment: "Button on a Coach chat card that declines the proposed workout change without saving it."
        )
    }

    private var addAccessibilityLabel: Text {
        switch proposal.kind {
        case .customExercise:
            return Text(
                "Add \(proposal.name) to your exercise library",
                comment: "VoiceOver label for Add on a Coach chat card proposing a new custom exercise; the argument is the exercise name."
            )
        case .addToDay:
            return Text("Add \(proposal.name) to your workout diary")
        }
    }

    private var dismissAccessibilityLabel: Text {
        Text(
            "Dismiss the suggestion for \(proposal.name)",
            comment: "VoiceOver label for Dismiss on a Coach chat card; the argument is the exercise name."
        )
    }

    private var details: [String] {
        var lines: [String] = []
        switch proposal.kind {
        case .customExercise:
            if let category = proposal.category {
                lines.append(String(localized: "Category: \(category)", comment: "Coach chat card detail; the argument is an exercise category such as Strength."))
            }
            if let equipment = proposal.equipment {
                lines.append(String(localized: "Equipment: \(equipment)", comment: "Coach chat card detail; the argument is exercise equipment such as Machine."))
            }
            if !proposal.primaryMuscles.isEmpty {
                let muscles = proposal.primaryMuscles.joined(separator: ", ")
                lines.append(String(localized: "Primary muscles: \(muscles)", comment: "Coach chat card detail; the argument is a comma-separated list of muscles."))
            }
            if !proposal.secondaryMuscles.isEmpty {
                let muscles = proposal.secondaryMuscles.joined(separator: ", ")
                lines.append(String(localized: "Secondary muscles: \(muscles)", comment: "Coach chat card detail; the argument is a comma-separated list of muscles."))
            }
        case .addToDay:
            if let date = proposal.day {
                let day = date.formatted(date: .abbreviated, time: .omitted)
                lines.append(String(localized: "Date: \(day)", comment: "Coach chat card detail; the argument is the workout diary date."))
            }
            if let sets = proposal.sets {
                lines.append(String(localized: "Sets: \(sets)", comment: "Coach chat card detail; the argument is the number of sets."))
            }
            if let reps = proposal.reps {
                lines.append(String(localized: "Reps: \(reps)", comment: "Coach chat card detail; the argument is the reps in each set."))
            }
            if let minutes = proposal.durationMinutes {
                lines.append(String(localized: "Duration: \(minutes) min", comment: "Coach chat card detail; the argument is a number of minutes."))
            }
            if let meters = proposal.distanceMeters {
                let distance = CardioDistance.distance(
                    meters, sport: CardioDistance.sport(itemID: proposal.itemID), metric: CardioDistance.usesMetric
                )
                lines.append(String(localized: "Distance: \(distance)", table: CardioDistance.table))
            }
        }
        return lines
    }
}

private struct CoachAssistantBadge: View {
    var body: some View {
        AppIconTile("sparkles", size: 28)
            .padding(.top, 8)
    }
}

private struct TypingIndicator: View {
    @State private var phase = 0
    var body: some View {
        HStack(spacing: 5) {
            ForEach(0..<3) { i in
                Circle()
                    .fill(AppColors.calorie)
                    .frame(width: 7, height: 7)
                    .opacity(phase == i ? 1 : 0.3)
                    .scaleEffect(phase == i ? 1.15 : 1.0)
                    .animation(.easeInOut(duration: 0.35), value: phase)
            }
        }
        .task {
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(350))
                phase = (phase + 1) % 3
            }
        }
    }
}
