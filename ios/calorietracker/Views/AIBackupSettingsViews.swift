import SwiftUI

private typealias Settings = AIProviderSettings

extension AIProviderSettings {
    /// The backups Settings lists: all but those of providers this version doesn't know.
    static func shownBackups(_ group: AIModelGroup) -> [AIBackup] {
        savedBackups(group).filter { $0.knownProvider != nil }
    }

    static func saveShownBackups(_ list: [AIBackup], for group: AIModelGroup) {
        saveBackups(
            AIBackupList.replacingShown(in: savedBackups(group), with: list) { $0.knownProvider == nil }, for: group
        )
    }
}

/// The backups of one group in the order they are tried, and the row that adds one.
struct BackupRows: View {
    let group: AIModelGroup
    let revision: Int
    let changed: () -> Void
    @State private var editing: ModelEditor.Subject?

    var body: some View {
        let backups = Settings.shownBackups(group)
        let skips = Settings.skips(of: backups, in: group)
        ForEach(Array(backups.enumerated()), id: \.element) { index, backup in
            if let provider = backup.knownProvider {
                Button {
                    editing = ModelEditor.Subject(group: group, role: .backup(index))
                } label: {
                    row(provider, Settings.config(for: backup, in: group)?.model ?? backup.model, index: index, of: backups.count, skip: skips[index])
                }
                .tint(.primary)
                .accessibilityElement(children: .combine)
                .accessibilityActions {
                    if index > 0 { Button("Move up") { move(from: index, to: index - 1) } }
                    if index < backups.count - 1 { Button("Move down") { move(from: index, to: index + 1) } }
                    Button("Remove") { remove(IndexSet(integer: index)) }
                }
                .accessibilityIdentifier("\(group.identifier).backup.\(index + 1)")
            }
        }
        .onMove { from, to in
            var list = backups
            list.move(fromOffsets: from, toOffset: to)
            save(list)
        }
        .onDelete(perform: remove)
        Button {
            editing = ModelEditor.Subject(group: group, role: .newBackup)
        } label: {
            SettingsLabel(Text("Add Backup").foregroundStyle(AppColors.calorie), systemImage: "plus")
        }
        .accessibilityIdentifier("\(group.identifier).backup.add")
        .id(group.backupsTarget)
        .sheet(item: $editing) { ModelEditor(subject: $0, saved: changed) }
    }

    private func row(_ provider: AIProvider, _ model: String, index: Int, of count: Int, skip: AIBackupPlan.Skip?) -> some View {
        HStack(spacing: 12) {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    FlashAdaptiveStack {
                        Text("Backup \(index + 1)")
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Text(verbatim: provider.displayName)
                            .foregroundStyle(.secondary)
                            .layoutPriority(1)
                    }
                    Text(verbatim: model)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    if let notice = skip?.notice(for: provider) {
                        HStack(spacing: 5) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(AppColors.warning)
                                .accessibilityHidden(true)
                            Text(notice)
                        }
                        .font(.footnote)
                        .padding(.top, 2)
                    }
                }
                .multilineTextAlignment(.leading)
            } icon: {
                AIProviderBrandIcon(provider: provider)
            }
            if count > 1 {
                Image(systemName: "line.3.horizontal")
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            } else {
                SettingsChevron()
            }
        }
        .contentShape(.rect)
    }

    private func move(from: Int, to: Int) {
        var list = Settings.shownBackups(group)
        guard list.indices.contains(from), list.indices.contains(to) else { return }
        list.swapAt(from, to)
        save(list)
    }

    private func remove(_ offsets: IndexSet) {
        var list = Settings.shownBackups(group)
        list.remove(atOffsets: offsets)
        save(list)
    }

    private func save(_ list: [AIBackup]) {
        Settings.saveShownBackups(list, for: group)
        changed()
    }
}

extension AIBackupPlan.Skip {
    /// Says why a saved backup isn't used, for its row in Settings.
    func notice(for provider: AIProvider) -> LocalizedStringKey? {
        switch self {
        case .noKey: "Missing API key"
        case .noServer: "Setup required"
        case .notOnThisPhone: provider.localGemmaVariant == nil ? "Unavailable" : "Download required"
        case .sameAsPrimary, .repeated: "Already used above, so it’s skipped"
        case .unknownProvider, .tooManyPhotos: nil
        }
    }
}

/// Adds or changes one model: a backup, or the primary when it comes from Free Options.
struct ModelEditor: View {
    struct Subject: Identifiable {
        enum Role: Equatable {
            case primary, newBackup
            /// The place in the shown list.
            case backup(Int)
        }

        let id = UUID()
        let group: AIModelGroup
        let role: Role
        /// Filled in at first, from Free Options.
        var option: FreeAIOptions.Option?
    }

    let subject: Subject
    let saved: () -> Void
    @State private var choice: ModelChoice?
    @State private var server: String
    @State private var key = KeyDraft()
    @State private var failed = false
    @State private var downloads = 0
    @State private var headers = AIProviderSettings.customHeaders
    @Environment(\.dismiss) private var dismiss

    init(subject: Subject, saved: @escaping () -> Void) {
        self.subject = subject
        self.saved = saved
        var choice: ModelChoice?
        var server: String?
        if let option = subject.option, let provider = AIProvider(rawValue: option.provider) {
            choice = ModelChoice(provider, option.model)
        } else if case .backup(let index) = subject.role {
            let backups = Settings.shownBackups(subject.group)
            if backups.indices.contains(index), let config = Settings.config(for: backups[index], in: subject.group) {
                choice = ModelChoice(config.provider, config.model)
                server = config.baseURL
            }
        }
        _choice = State(initialValue: choice)
        _server = State(initialValue: server ?? choice?.savedServer ?? "")
    }

    private var group: AIModelGroup { subject.group }
    private var isEditing: Bool { if case .backup = subject.role { true } else { false } }
    private var identifier: String { "settings.ai.editor" }

    private var title: LocalizedStringKey {
        switch subject.role {
        case .primary: "Primary"
        case .newBackup: "Add Backup"
        case .backup(let index): "Backup \(index + 1)"
        }
    }

    var body: some View {
        let draft = choice.map { ModelChoice($0.provider, $0.model.trimmingCharacters(in: .whitespacesAndNewlines)) }
        let endpoint = AIBackupPlan.Candidate.plain(server)
        let typedKey = key.value
        let issue = draft.flatMap { $0.issue(photos: group == .photos, server: endpoint) ?? duplicate($0, endpoint) }
        let ready = draft.map { issue == nil && (!$0.needsKey || !typedKey.isEmpty) } ?? false
        NavigationStack {
            Form {
                Section {
                    ProviderMenu(title: "Provider", group: group, provider: choice?.provider, identifier: identifier, select: selectProvider)
                    if let choice, let draft {
                        ModelNameRow(
                            group: group, choice: choice, identifier: identifier,
                            name: Binding(get: { self.choice?.model ?? "" }, set: { self.choice = ModelChoice(choice.provider, $0) }),
                            pick: { self.choice = ModelChoice(choice.provider, $0) }
                        )
                        if choice.provider.usesConfigurableRequestTimeout { ServerRow(url: $server, identifier: identifier) }
                        CustomHeadersRow(provider: choice.provider) {
                            headers = AIProviderSettings.customHeaders
                            saved()
                        }
                        if draft.needsKey { MissingKeyRow(provider: draft.provider, key: $key, link: subject.option?.keyLink) { if !draft.needsKey { key = KeyDraft() } } }
                        if let issue {
                            SettingsNotice(text: Text(issue))
                            if draft.provider.localGemmaVariant != nil && !draft.provider.runsOnThisPhoneNow {
                                Gemma4ModelSettingsView(modelManager: .manager(for: draft.provider)) { downloads += 1 }
                            }
                        } else if ready {
                            ConnectionTest(photo: group == .photos, choice: draft, endpoint: endpoint, key: typedKey)
                                .id("\(draft.provider.rawValue)-\(draft.model)-\(endpoint)-\(typedKey)-\(downloads)-\(headers.hashValue)")
                        }
                        if failed { SettingsNotice(text: Text("Couldn't save this change. Try again."), color: .red) }
                    }
                } header: {
                    Text(group.title)
                }
                .listRowBackground(AppColors.appCard)
                if isEditing {
                    Section {
                        Button("Remove Backup", role: .destructive, action: remove)
                            .accessibilityIdentifier("\(identifier).remove")
                    }
                    .listRowBackground(AppColors.appCard)
                }
            }
            .settingsList()
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { $key.empty { dismiss() } }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isEditing || subject.role == .primary ? "Save" : "Add") {
                        let typed = key
                        if let draft { $key.empty { save(draft, endpoint, typed) } }
                    }
                    .disabled(!ready)
                    .accessibilityIdentifier("\(identifier).save")
                }
            }
        }
    }

    private func selectProvider(_ provider: AIProvider) {
        guard provider != choice?.provider else { return }
        key = KeyDraft()
        failed = false
        let models = group.models(for: provider).map { ModelChoice(provider, $0) }
        let first = models.first ?? ModelChoice(provider, "")
        server = first.savedServer
        // The next model of a provider that is already in use, instead of the same one again.
        choice = models.first { duplicate($0, server) == nil } ?? first
    }

    /// The saved list without the one being changed.
    private var others: [AIBackup] {
        var list = Settings.shownBackups(group)
        if case .backup(let index) = subject.role, list.indices.contains(index) { list.remove(at: index) }
        return list
    }

    private func duplicate(_ draft: ModelChoice, _ endpoint: String) -> LocalizedStringKey? {
        guard subject.role != .primary else { return nil }
        let skip = Settings.skips(of: others + [draft.backup(server: endpoint)], in: group).last ?? nil
        return [.sameAsPrimary, .repeated].contains(skip) ? "Choose a different backup" : nil
    }

    private func save(_ draft: ModelChoice, _ endpoint: String, _ typed: KeyDraft) {
        guard Settings.saveMissingKey(typed.value, for: draft.provider) else {
            key = typed
            failed = true
            return
        }
        switch subject.role {
        case .primary:
            group.savePrimary(provider: draft.provider, model: draft.model)
        case .newBackup:
            Settings.saveShownBackups(others + [draft.backup(server: endpoint)], for: group)
        case .backup(let index):
            var list = others
            list.insert(draft.backup(server: endpoint), at: min(index, list.count))
            Settings.saveShownBackups(list, for: group)
        }
        saved()
        dismiss()
    }

    private func remove() {
        Settings.saveShownBackups(others, for: group)
        saved()
        dismiss()
    }
}

extension ModelChoice {
    /// The entry to save. Only a server the person can change is kept with it.
    func backup(server: String) -> AIBackup {
        AIBackup(provider: provider.rawValue, model: model, server: provider.usesConfigurableRequestTimeout ? server : "")
    }
}

// MARK: - Free Options

/// Models with a free daily limit, from `free_ai_options.json`, which both apps read.
nonisolated struct FreeAIOptions: Decodable {
    struct Option: Decodable, Identifiable {
        /// As in `ai_provider_catalog.json`.
        let provider: String
        let model: String
        let keyURL: String

        var id: String { provider }
        var keyLink: URL? { URL(string: keyURL) }
    }

    let options: [Option]

    static let bundled: [Option] = {
        guard let url = Bundle.main.url(forResource: "free_ai_options", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode(FreeAIOptions.self, from: data))?.options ?? []
    }()
}

extension FreeAIOptions.Option {
    var note: LocalizedStringKey? {
        switch AIProvider(rawValue: provider) {
        case .gemini: "A much higher free daily limit than Gemini Flash. Best to start with."
        case .groq: "Its limit is separate from Gemini’s, so it’s a good backup. Up to 3 photos per scan."
        case .openrouter: "A small free daily limit. A good last backup."
        default: nil
        }
    }
}

struct FreeKeyLink: View {
    let url: URL

    var body: some View {
        Link(destination: url) {
            HStack(spacing: 5) {
                Image(systemName: "arrow.up.right.square").accessibilityHidden(true)
                Text("Get a Free API Key")
            }
        }
        .buttonStyle(FlashModelLinkStyle())
    }
}

struct FreeOptionsRow: View {
    let changed: () -> Void
    @State private var isShown = false

    var body: some View {
        Button { isShown = true } label: {
            HStack(spacing: 8) {
                SettingsLabel("Free Options", systemImage: "gift")
                    .frame(maxWidth: .infinity, alignment: .leading)
                SettingsChevron()
            }
            .contentShape(.rect)
        }
        .tint(.primary)
        .accessibilityIdentifier("settings.ai.free")
        .sheet(isPresented: $isShown, onDismiss: changed) { FreeOptionsView() }
    }
}

private struct FreeOptionsView: View {
    @State private var editing: ModelEditor.Subject?
    @State private var revision = 0
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ForEach(FreeAIOptions.bundled) { option in
                        if let provider = AIProvider(rawValue: option.provider) { row(option, provider) }
                    }
                } footer: {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Each model has its own limit, so adding a few in order makes free scans last longer.")
                        Text("Limits change. Check the current ones with the provider.")
                        Text("On its free tier, Google may use what you send to improve its products.")
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
            .settingsList()
            .navigationTitle("Free Options")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .sheet(item: $editing) { ModelEditor(subject: $0) { revision += 1 } }
        }
    }

    private func row(_ option: FreeAIOptions.Option, _ provider: AIProvider) -> some View {
        // Read again after the editor saved.
        let used = revision >= 0 && Settings.isUsed(provider, option.model)
        return VStack(alignment: .leading, spacing: 6) {
            SettingsRow(title: Text(verbatim: provider.displayName).fontWeight(.semibold)) {
                AIProviderBrandIcon(provider: provider)
            } trailing: {
                if used {
                    AppStatusTag(text: String(localized: "Added"), systemImage: "checkmark.circle.fill")
                }
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: option.model)
                if let note = option.note { Text(note).foregroundStyle(Color.primary) }
                FlashAdaptiveStack(spacing: 12) {
                    if !used {
                        Menu {
                            Button("Use as Primary") { edit(option, .primary) }
                            Button("Add as Backup") { edit(option, .newBackup) }
                        } label: {
                            Text("Use This Model")
                                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                .foregroundStyle(AppColors.calorie)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(AppColors.calorie.opacity(0.12), in: Capsule())
                                .frame(minHeight: 44)
                        }
                        .accessibilityIdentifier("settings.ai.free.\(provider.rawValue)")
                    }
                    if let link = option.keyLink { FreeKeyLink(url: link) }
                }
                if Settings.apiKey(for: provider) == nil || AISignIn.shared.isSignedIn(provider) {
                    AISignInRows(provider: provider, isAboveKeyField: false) { revision += 1 }
                }
            }
            .settingsDetail()
        }
        .padding(.top, 6)
    }

    private func edit(_ option: FreeAIOptions.Option, _ role: ModelEditor.Subject.Role) {
        editing = ModelEditor.Subject(group: .photos, role: role, option: option)
    }
}

extension AIProviderSettings {
    /// Why each of these backups would be passed over, apart from the number of photos.
    static func skips(of backups: [AIBackup], in group: AIModelGroup) -> [AIBackupPlan.Skip?] {
        AIBackupPlan.skips(
            primary: primaryConfig(for: group).candidate(in: group),
            backups: backups.map { backup in
                config(for: backup, in: group)?.candidate(in: group)
                    ?? .init(provider: backup.provider, model: backup.model, server: backup.server, isKnown: false)
            },
            photos: 0
        )
    }

    /// Whether the photo models already have this one.
    static func isUsed(_ provider: AIProvider, _ model: String) -> Bool {
        ([primaryConfig(for: .photos)] + shownBackups(.photos).compactMap { config(for: $0, in: .photos) })
            .contains { $0.provider == provider && $0.model == model }
    }
}
