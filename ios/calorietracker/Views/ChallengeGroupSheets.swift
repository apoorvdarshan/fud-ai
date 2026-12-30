import SwiftUI

/// Asks for a group's name, for a new group or a new name.
struct ChallengeGroupNameSheet: View {
    let title: String
    @State var name: String
    /// Returns why it didn't work, or nil when it is done.
    let onSave: (String) async -> ChallengeGroupFailure?

    @Environment(\.dismiss) private var dismiss
    @State private var failure: ChallengeGroupFailure?
    @State private var isSaving = false
    @FocusState private var isFocused: Bool

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(ChallengeGroupsL10n.text("Group Name"), text: $name)
                        .focused($isFocused)
                        .submitLabel(.done)
                        .onSubmit(save)
                        .onChange(of: name) { failure = nil }
                        .accessibilityIdentifier("challenge.group.name")
                } footer: {
                    if let message = failure?.message { Text(message).foregroundStyle(.red) }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isSaving)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(WeeklyChallengeL10n.text("Cancel")) { dismiss() }.disabled(isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if isSaving {
                        ProgressView()
                    } else {
                        Button(WeeklyChallengeL10n.text("Save"), action: save)
                            .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
            .onAppear { isFocused = true }
        }
        .presentationDetents([.medium, .large])
    }

    private func save() {
        guard !isSaving else { return }
        guard let valid = ChallengeGroupName.validated(name) else {
            failure = .invalidName
            return
        }
        isSaving = true
        Task {
            failure = await onSave(valid)
            isSaving = false
            if failure == nil { dismiss() }
        }
    }
}

/// Takes an invite code and shows the group it is for before joining.
struct ChallengeGroupJoinSheet: View {
    let groups: ChallengeGroupsStore
    /// Returns why it didn't work, or nil when it is done.
    let onJoin: (String) async -> ChallengeGroupFailure?

    /// A lookup of the typed code. The number asks again after a failure.
    private struct Lookup: Hashable {
        let code: String?
        let attempt: Int
    }

    @Environment(\.dismiss) private var dismiss
    @State private var text: String
    @State private var attempt = 0
    @State private var preview: ChallengeGroupPreview?
    @State private var failure: ChallengeGroupFailure?
    @State private var isLooking = false
    @State private var isJoining = false
    @FocusState private var isFocused: Bool

    init(groups: ChallengeGroupsStore, code: String, onJoin: @escaping (String) async -> ChallengeGroupFailure?) {
        self.groups = groups
        self.onJoin = onJoin
        _text = State(initialValue: ChallengeGroupCode.display(code))
    }

    private var code: String? { ChallengeGroupCode.normalized(text) }

    var body: some View {
        NavigationStack {
            Form {
                Section(ChallengeGroupsL10n.text("Invite code")) {
                    TextField(ChallengeGroupsL10n.text("Invite code"), text: $text, prompt: Text(verbatim: "ABCDE-FGHJK"))
                        .font(.system(.title3, design: .monospaced, weight: .semibold))
                        .environment(\.layoutDirection, .leftToRight)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .keyboardType(.asciiCapable)
                        .focused($isFocused)
                        .disabled(isJoining)
                        .accessibilityIdentifier("challenge.group.code")
                    Text(ChallengeGroupsL10n.text("Enter the 10 letters and numbers from your invite, like ABCDE-FGHJK."))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                if let preview {
                    Section {
                        HStack(spacing: 12) {
                            WeeklyChallengeAvatar(name: preview.name, size: 44)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(verbatim: preview.name).font(.system(.headline, design: .rounded))
                                Text(ChallengeGroupsL10n.text("\(preview.memberCount) members"))
                                    .font(.system(.subheadline, design: .rounded))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .accessibilityElement(children: .combine)
                        Button(action: join) {
                            HStack {
                                Text(preview.alreadyMember ? ChallengeGroupsL10n.text("Open group") : ChallengeGroupsL10n.text("Join group"))
                                    .fontWeight(.semibold)
                                if isJoining {
                                    Spacer()
                                    ProgressView()
                                }
                            }
                        }
                        .disabled(isJoining)
                        .accessibilityIdentifier("challenge.group.join")
                    } footer: {
                        if preview.alreadyMember { Text(ChallengeGroupsL10n.text("You're already in this group.")) }
                    }
                } else if isLooking {
                    ProgressView().frame(maxWidth: .infinity)
                }
                if let message = failure?.message {
                    Section {
                        Text(message).foregroundStyle(.red)
                        if preview == nil, failure != .invalidCode, failure != .signedOut {
                            Button(WeeklyChallengeL10n.text("Retry")) { attempt += 1 }
                        }
                    }
                }
            }
            .navigationTitle(ChallengeGroupsL10n.text("Join with a code"))
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isJoining)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(WeeklyChallengeL10n.text("Cancel")) { dismiss() }.disabled(isJoining)
                }
            }
            .task(id: Lookup(code: code, attempt: attempt)) { await look() }
            .onChange(of: text) { _, typed in
                // A finished code, or a pasted link, is shown the way invites write it.
                if let code { text = ChallengeGroupCode.display(code) } else { text = typed.uppercased() }
            }
            .onAppear { if text.isEmpty { isFocused = true } }
        }
    }

    private func look() async {
        preview = nil
        failure = nil
        isLooking = false
        guard let code else {
            // Long enough to be a code, but it can't be one.
            if text.filter({ $0.isLetter || $0.isNumber }).count >= ChallengeGroupCode.length { failure = .invalidCode }
            return
        }
        isLooking = true
        let result = await groups.preview(code: code)
        guard !Task.isCancelled else { return }
        isLooking = false
        switch result {
        case .success(let found):
            preview = found
            isFocused = false
        case .failure(let reason):
            failure = reason
        }
    }

    private func join() {
        guard let code, !isJoining else { return }
        isJoining = true
        failure = nil
        Task {
            failure = await onJoin(code)
            isJoining = false
            if failure == nil { dismiss() }
        }
    }
}
