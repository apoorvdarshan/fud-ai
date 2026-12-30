import SwiftUI

enum WeeklyChallengeProfileSheetMode: String, Identifiable {
    case join
    case edit

    var id: Self { self }
}

struct WeeklyChallengeProfileSheet: View {
    @Environment(\.dismiss) private var dismiss

    let mode: WeeklyChallengeProfileSheetMode
    let isSaving: Bool
    let serverErrorMessage: String?
    let onSave: (WeeklyChallengeProfileInput, Bool, Bool) async -> Bool

    @State private var displayName: String
    @State private var socialPlatform: WeeklyChallengeSocialPlatform?
    @State private var socialHandle: String
    @State private var isPublic: Bool
    @State private var failed = false
    @State private var acceptedRules = false
    @State private var eligibilityAccepted = false
    @State private var validationMessage: String?

    init(
        mode: WeeklyChallengeProfileSheetMode,
        profile: WeeklyChallengePublicProfile?,
        isSaving: Bool,
        serverErrorMessage: String?,
        publicByDefault: Bool = true,
        onSave: @escaping (WeeklyChallengeProfileInput, Bool, Bool) async -> Bool
    ) {
        self.mode = mode
        self.isSaving = isSaving
        self.serverErrorMessage = serverErrorMessage
        self.onSave = onSave
        _displayName = State(initialValue: profile?.displayName ?? "")
        _socialPlatform = State(initialValue: profile?.socialPlatform)
        _socialHandle = State(initialValue: profile?.socialHandle ?? "")
        _isPublic = State(initialValue: profile?.isPublic ?? publicByDefault)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section(WeeklyChallengeL10n.text("Public Profile")) {
                    TextField(
                        WeeklyChallengeL10n.text("Display name"),
                        text: $displayName
                    )
                    .textInputAutocapitalization(.words)
                    .autocorrectionDisabled()
                    .accessibilityHint(
                        WeeklyChallengeL10n.text("Use 2 to 40 letters or numbers.")
                    )

                    Picker(
                        WeeklyChallengeL10n.text("Social link"),
                        selection: $socialPlatform
                    ) {
                        Text(WeeklyChallengeL10n.text("No social link"))
                            .tag(Optional<WeeklyChallengeSocialPlatform>.none)
                        ForEach(WeeklyChallengeSocialPlatform.allCases) { platform in
                            Text(platform.title).tag(Optional(platform))
                        }
                    }

                    if socialPlatform != nil {
                        TextField(
                            WeeklyChallengeL10n.text("Handle without @"),
                            text: $socialHandle
                        )
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .accessibilityHint(
                            WeeklyChallengeL10n.text("Enter a handle, not a URL.")
                        )
                    }

                    Text(
                        WeeklyChallengeL10n.text(
                            "Your display name and optional one social handle are visible to joined participants."
                        )
                    )
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                }

                Section(WeeklyChallengeL10n.text("What others see")) {
                    Text(WeeklyChallengeSharing.text)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }

                Section {
                    Toggle(ChallengeGroupsL10n.text("Show me on the public leaderboard"), isOn: $isPublic)
                        .accessibilityIdentifier("challenge.profile.public")
                } footer: {
                    Text(ChallengeGroupsL10n.text("When this is off, only people in your groups see your points."))
                }

                if mode == .join {
                    Section(WeeklyChallengeL10n.text("Eligibility & Community")) {
                        Toggle(
                            WeeklyChallengeL10n.text("I am 18 or older"),
                            isOn: $eligibilityAccepted
                        )
                        Toggle(
                            WeeklyChallengeL10n.text("I agree to the Community Rules"),
                            isOn: $acceptedRules
                        )
                        Link(
                            WeeklyChallengeL10n.text("Read Community Rules"),
                            destination: URL(string: "https://fud-ai.app/terms.html#community-rules")!
                        )
                        Text(
                            WeeklyChallengeL10n.text(
                                "Fud AI does not read or upload your date of birth for this confirmation."
                            )
                        )
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    }
                }

                // Without a connection the store has no message of its own.
                if let message = validationMessage ?? serverErrorMessage
                    ?? (failed ? String(localized: "Check your connection and try again.") : nil) {
                    Section {
                        Text(message)
                            .foregroundStyle(.red)
                            .accessibilityLabel(
                                WeeklyChallengeL10n.format("Error: %1$@", message)
                            )
                    }
                }
            }
            .navigationTitle(
                mode == .join
                    ? WeeklyChallengeL10n.text("Join Weekly Challenge")
                    : WeeklyChallengeL10n.text("Edit Public Profile")
            )
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isSaving)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(WeeklyChallengeL10n.text("Cancel")) { dismiss() }
                        .disabled(isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(
                        mode == .join
                            ? WeeklyChallengeL10n.text("Join")
                            : WeeklyChallengeL10n.text("Save")
                    ) {
                        save()
                    }
                    .disabled(
                        isSaving
                            || (mode == .join && (!acceptedRules || !eligibilityAccepted))
                    )
                }
            }
            .overlay {
                if isSaving {
                    ProgressView()
                        .padding(18)
                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14))
                        .accessibilityLabel(WeeklyChallengeL10n.text("Saving public profile"))
                }
            }
        }
    }

    private func save() {
        switch WeeklyChallengeProfileValidator.validated(
            displayName: displayName,
            socialPlatform: socialPlatform,
            socialHandle: socialHandle
        ) {
        case .failure(let error):
            validationMessage = error.message
        case .success(var input):
            input.publicLeaderboard = isPublic
            validationMessage = nil
            failed = false
            Task {
                if await onSave(input, acceptedRules, eligibilityAccepted) {
                    dismiss()
                } else {
                    failed = true
                }
            }
        }
    }
}

struct WeeklyChallengeReportView: View {
    @Environment(\.dismiss) private var dismiss

    let participant: WeeklyChallengeParticipant
    let isSubmitting: Bool
    let serverErrorMessage: String?
    let onSubmit: (WeeklyChallengeReportReason, String) async -> Bool

    @State private var reason: WeeklyChallengeReportReason = .inappropriateName
    @State private var details = ""

    var body: some View {
        NavigationStack {
            Form {
                Section(WeeklyChallengeL10n.text("Participant")) {
                    Text(participant.displayName)
                }

                Section(WeeklyChallengeL10n.text("Reason")) {
                    Picker(WeeklyChallengeL10n.text("Report reason"), selection: $reason) {
                        ForEach(WeeklyChallengeReportReason.allCases) { reason in
                            Text(reason.title).tag(reason)
                        }
                    }
                    .pickerStyle(.inline)
                }

                Section {
                    TextEditor(text: $details)
                        .frame(minHeight: 100)
                        .onChange(of: details) { _, value in
                            let sanitized = WeeklyChallengeReportDetailsValidator.sanitizedInput(value)
                            if sanitized != value { details = sanitized }
                        }
                        .accessibilityLabel(WeeklyChallengeL10n.text("Optional report details"))
                } header: {
                    Text(WeeklyChallengeL10n.text("Optional details"))
                } footer: {
                    Text(
                        WeeklyChallengeL10n.format(
                            "%1$@ / 300",
                            WeeklyChallengeReportDetailsValidator
                                .codePointCount(details)
                                .formatted()
                        )
                    )
                }

                Text(
                    WeeklyChallengeL10n.text(
                        "Reports contain only the participant ID, selected reason, and optional details you type. No health or food data is included."
                    )
                )
                .font(.footnote)
                .foregroundStyle(.secondary)

                if let serverErrorMessage {
                    Text(serverErrorMessage)
                        .foregroundStyle(.red)
                        .accessibilityLabel(
                            WeeklyChallengeL10n.format("Error: %1$@", serverErrorMessage)
                        )
                }
            }
            .navigationTitle(WeeklyChallengeL10n.text("Report Participant"))
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isSubmitting)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(WeeklyChallengeL10n.text("Cancel")) { dismiss() }
                        .disabled(isSubmitting)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(WeeklyChallengeL10n.text("Send Report")) {
                        Task {
                            if await onSubmit(reason, details) { dismiss() }
                        }
                    }
                    .disabled(isSubmitting)
                }
            }
        }
    }
}

struct WeeklyChallengeBlockedParticipantsView: View {
    private struct BlockedParticipant: Identifiable {
        let id: String
        let name: String
    }

    @Environment(\.dismiss) private var dismiss
    let store: WeeklyChallengeStore
    let knownParticipants: [WeeklyChallengeParticipant]

    private var blocked: [BlockedParticipant] {
        store.blockedParticipantIDs.sorted().map { id in
            let name = knownParticipants.first { $0.participantId == id }?.displayName
                ?? WeeklyChallengeL10n.text("Unknown participant")
            return BlockedParticipant(id: id, name: name)
        }
    }

    var body: some View {
        NavigationStack {
            List(blocked, id: \.id) { participant in
                HStack {
                    Text(participant.name)
                    Spacer()
                    Button(WeeklyChallengeL10n.text("Unblock")) {
                        store.unblock(participantID: participant.id)
                    }
                    .buttonStyle(.bordered)
                }
            }
            .overlay {
                if blocked.isEmpty {
                    ContentUnavailableView {
                        Label(
                            WeeklyChallengeL10n.text("No Blocked Participants"),
                            systemImage: "person.crop.circle.badge.checkmark"
                        )
                    }
                }
            }
            .navigationTitle(WeeklyChallengeL10n.text("Blocked Participants"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(WeeklyChallengeL10n.text("Done")) { dismiss() }
                }
            }
        }
    }
}
