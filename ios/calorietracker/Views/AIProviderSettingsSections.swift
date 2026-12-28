import SwiftUI

private typealias Settings = AIProviderSettings

extension AIModelGroup {
    var title: String { self == .photos ? String(localized: "Photos & Images") : String(localized: "Text & Chat") }

    /// The start of the test identifiers of this group's rows.
    var identifier: String { self == .photos ? "settings.ai.photo" : "settings.ai.text" }

    /// The providers to pick from on this phone.
    var pickable: [AIProvider] {
        AIProvider.allCases.filter { provider in
            if let variant = provider.localGemmaVariant {
                return Gemma4LocalModelManager.isEligible(physicalMemoryBytes: ProcessInfo.processInfo.physicalMemory, variant: variant)
            }
            return offers(provider)
        }
    }

    func models(for provider: AIProvider) -> [String] { self == .photos ? provider.models : provider.textModels }

    /// The primary model of this group.
    fileprivate var primary: ModelChoice {
        self == .photos ? ModelChoice(Settings.selectedProvider, Settings.selectedModel)
            : ModelChoice(Settings.selectedTextProvider, Settings.selectedTextModel)
    }

    /// Going back to a provider brings back its previous model, including a typed ID.
    fileprivate func initialPrimary(for provider: AIProvider) -> ModelChoice {
        let previous: String? = self == .photos
            ? provider == .customOpenAI ? Settings.lastCustomModel : nil
            : Settings.selectedTextProvider == provider ? Settings.selectedTextModel : nil
        return ModelChoice(provider, previous ?? models(for: provider).first ?? "")
    }

    func savePrimary(provider: AIProvider, model: String) {
        if self == .photos {
            if Settings.selectedProvider != provider { _ = Settings.switchPrimaryProvider(to: provider) }
            Settings.selectedModel = model
        } else {
            Settings.selectedTextProvider = provider
            Settings.selectedTextModel = model
        }
    }
}

struct ModelChoice: Hashable {
    let provider: AIProvider
    let model: String
    init(_ provider: AIProvider, _ model: String) {
        self.provider = provider
        self.model = model
    }

    /// The server of the primary models, which a new backup starts with.
    var savedServer: String { AIProviderSettings.customBaseURL(for: provider) ?? provider.baseURL }
    var retiring: Bool { provider.catalog?.retiring?.contains(model) ?? false }

    var needsKey: Bool { provider.requiresAPIKey && AIProviderSettings.apiKey(for: provider) == nil }

    /// What stops this model from working, apart from a missing key.
    func issue(photos: Bool, server: String) -> LocalizedStringKey? {
        if !provider.runsOnThisPhoneNow { return provider.localGemmaVariant == nil ? "Unavailable" : "Download required" }
        if model.isEmpty { return "Setup required" }
        if photos && AIProvider.isKnownTextOnlyModel(provider: provider, model: model) {
            return LocalizedStringKey(AIErrorKind.modelTextOnly.message)
        }
        if provider.usesConfigurableRequestTimeout {
            guard let url = URLComponents(string: server), ["http", "https"].contains(url.scheme),
                  url.host?.isEmpty == false, url.user == nil, url.password == nil, url.query == nil, url.fragment == nil
            else { return "Setup required" }
        }
        return nil
    }
}

struct AIProviderSettingsSections: View {
    @State private var revision = 0
    @State private var keys: Bool
    @State private var downloads: Bool
    let target: SettingsTarget
    /// For the custom instructions. The page owns it, as its rows come and go while it scrolls.
    let dictation: NoteDictation
    @AppStorage(AIModeSettings.modeKey) private var access = AIMode.byok.rawValue

    init(target: SettingsTarget = .top, dictation: NoteDictation) {
        self.target = target
        self.dictation = dictation
        _keys = State(initialValue: target == .keys)
        _downloads = State(initialValue: target == .downloads)
    }

    var body: some View {
        if access == AIMode.hosted.rawValue {
            Section {
                Label {
                    Text("Hosted AI is active. These choices apply when you use your own key.")
                        .font(.subheadline)
                } icon: {
                    Image(systemName: "cloud.fill")
                        .foregroundStyle(AppColors.calorie)
                }
                Button {
                    VoiceAssistantNavigator.shared.show(.settings, settingsSection: .aiAccess)
                } label: {
                    HStack {
                        SettingsLabel("AI Access", systemImage: "sparkles")
                        Spacer()
                        SettingsChevron()
                    }
                }
                .tint(.primary)
            }.listRowBackground(AppColors.appCard)
        }
        models(.photos)
        models(.text)
        Section {
            SettingsDisclosure(isExpanded: $keys) {
                ProviderKeys(revision: revision) { revision += 1 }
            } title: {
                SettingsLabel("API Keys", systemImage: "key.fill")
            }
            .id(SettingsTarget.keys)
            FreeOptionsRow { revision += 1 }
                .id(SettingsTarget.freeOptions)
            SettingsDisclosure(isExpanded: $downloads) {
                Gemma4ModelSettingsView { revision += 1 }
                Gemma4ModelSettingsView(modelManager: .e4b) { revision += 1 }
            } title: {
                SettingsLabel("On-Device Models", systemImage: "arrow.down.circle")
            }
            .id(SettingsTarget.downloads)
            ModelOptions(target: target, dictation: dictation)
        }
        .listRowBackground(AppColors.appCard)
    }

    private func models(_ group: AIModelGroup) -> some View {
        let same = group == .text && Settings.textUsesPhotoModels
        return Section {
            if group == .text {
                Toggle(isOn: Binding(get: { same }, set: { same in
                    Settings.setTextUsesPhotoModels(same)
                    withAnimation { revision += 1 }
                })) {
                    SettingsLabel("Same as Photos & Images", systemImage: "link")
                }
                .accessibilityIdentifier("\(group.identifier).same")
            }
            if !same {
                PrimaryModelRows(group: group, revision: revision) { revision += 1 }
                BackupRows(group: group, revision: revision) { withAnimation { revision += 1 } }
            }
        } header: {
            SettingsHelpHeader(title: group.title, help: group == .photos ? .photoModels : .textModels)
        } footer: {
            VStack(alignment: .leading, spacing: 4) {
                if group == .text { Text("Typed food, Coach, voice transcripts and Adaptive Goals") }
                if !same, !Settings.shownBackups(group).isEmpty {
                    Text("Tried from top to bottom when the one before fails or hits its limit.")
                }
            }
        }
        .listRowBackground(AppColors.appCard)
        .id(group == .text ? SettingsTarget.text : .top)
    }
}

// A native menu uses the icon's accessibility traits for the entire option.
// Use the image directly here; the decorative row icon hides itself from VoiceOver.
struct ProviderOption: View {
    let provider: AIProvider
    var body: some View {
        Label {
            Text(provider.displayName)
        } icon: {
            if let name = provider.logoAssetName { Image(name).renderingMode(.template) }
            else { Image(systemName: provider.fallbackSystemImage) }
        }
    }
}

/// The menu that picks a provider. Its row is named after what is picked: Primary, or Provider.
struct ProviderMenu: View {
    let title: LocalizedStringKey
    let group: AIModelGroup
    let provider: AIProvider?
    let identifier: String
    let select: (AIProvider) -> Void

    var body: some View {
        Menu {
            ForEach(group.pickable) { option in
                Button { select(option) } label: {
                    if provider == option { Label(option.displayName, systemImage: "checkmark") }
                    else { ProviderOption(provider: option) }
                }
                .accessibilityLabel(Text(option.displayName))
                .accessibilityIdentifier("\(identifier).option.\(option.rawValue)")
            }
        } label: {
            SettingsRow(title: Text(title)) {
                if let provider { AIProviderBrandIcon(provider: provider) } else { SettingsIcon(systemImage: "sparkles") }
            } trailing: {
                SettingsMenuValue(text: provider.map { Text(verbatim: $0.displayName) } ?? Text("Choose"))
            }
        }
        .tint(.secondary)
        .accessibilityIdentifier(identifier)
        .accessibilityValue(provider.map { Text(verbatim: $0.rawValue) } ?? Text("Choose"))
    }
}

/// The model of a provider: from a menu, or typed for providers that take any name.
struct ModelNameRow: View {
    let group: AIModelGroup
    let choice: ModelChoice
    let identifier: String
    /// The name while it is typed. It has to read the latest text, or letters typed quickly get lost.
    @Binding var name: String
    /// A name picked from the menu.
    let pick: (String) -> Void

    var body: some View {
        let models = group.models(for: choice.provider)
        if choice.provider.supportsCustomModelName {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    SettingsLabel("Model", systemImage: "brain")
                    Spacer()
                    if !models.isEmpty {
                        Menu {
                            ForEach(models, id: \.self) { model in
                                Button(model) { pick(model) }
                            }
                        } label: {
                            Image(systemName: "list.bullet")
                                .foregroundStyle(AppColors.calorie)
                                .frame(width: 44, height: 32)
                                .contentShape(Rectangle())
                        }
                        .accessibilityLabel("Model")
                    }
                }
                TextField("Model", text: $name)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .appField()
                    .accessibilityIdentifier("\(identifier).model")
            }
            .padding(.vertical, 6)
        } else {
            SettingsMenu(
                title: "Model", systemImage: "brain", value: choice.model,
                selection: Binding(get: { choice.model }, set: pick)
            ) {
                ForEach(models, id: \.self) { model in
                    Text(verbatim: model).tag(model)
                        .accessibilityIdentifier("\(identifier).preset.\(model)")
                }
            }
            .accessibilityIdentifier("\(identifier).model")
        }
        if choice.retiring { SettingsNotice(text: Text("Ends 2027-01-28")) }
    }
}

struct ServerRow: View {
    @Binding var url: String
    let identifier: String

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SettingsLabel("Server URL", systemImage: "link")
            TextField("Server URL", text: $url)
                .textFieldStyle(.plain).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                .appField()
                .accessibilityIdentifier("\(identifier).server")
        }
        .padding(.vertical, 6)
    }
}

private extension View {
    /// Stops iOS from offering to save an API key as a password for a website.
    func keepsKeyOutOfPasswords() -> some View { textContentType(.oneTimeCode) }
}

/// A key that is being typed.
struct KeyDraft {
    var text = ""
    /// What was typed, while the emptied field is about to go away.
    fileprivate var leaving: String?

    var value: String { AIProviderSettings.cleanKey(leaving ?? text) }
}

extension Binding where Value == KeyDraft {
    /// Empties the field before `finish` takes it off the screen. iOS offers to save a filled one as a password.
    func empty(then finish: @escaping () -> Void) {
        guard !wrappedValue.text.isEmpty else { return finish() }
        wrappedValue = KeyDraft(leaving: wrappedValue.text)
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(50))
            finish()
        }
    }
}

/// Asks for the key of a provider that has none yet.
struct MissingKeyRow: View {
    let provider: AIProvider
    @Binding var key: KeyDraft
    /// Where to get a key, when the person came from Free Options.
    var link: URL?
    /// The person signed in instead, or tried to.
    var signedIn: () -> Void = {}

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SettingsRow(title: Text("API Key")) {
                SettingsIcon(systemImage: "key.fill")
            } trailing: {
                if key.value.isEmpty {
                    AppStatusTag(
                        text: String(localized: "Missing API key"), systemImage: "exclamationmark.triangle.fill",
                        color: AppColors.warning
                    )
                }
            }
            AISignInRows(provider: provider, changed: signedIn)
            SecureField(provider.apiKeyPlaceholder, text: $key.text)
                .accessibilityLabel("API Key")
                .textFieldStyle(.plain).textInputAutocapitalization(.never).autocorrectionDisabled()
                .keepsKeyOutOfPasswords()
                .appField()
            if let link { FreeKeyLink(url: link) }
        }
        .padding(.vertical, 6)
    }
}

/// The primary model of one group, changed in place.
private struct PrimaryModelRows: View {
    let group: AIModelGroup
    let revision: Int
    let changed: () -> Void
    @State private var pending: ModelChoice?
    @State private var server: String?
    @State private var key = KeyDraft()
    @State private var failed = false

    var body: some View {
        let selected = pending ?? group.primary
        ProviderMenu(title: "Primary", group: group, provider: selected.provider, identifier: group.identifier, select: selectProvider)
        ModelNameRow(
            group: group, choice: selected, identifier: group.identifier,
            name: Binding(get: { (pending ?? group.primary).model }, set: { pending = ModelChoice(selected.provider, $0) }),
            pick: { select(ModelChoice(selected.provider, $0)) }
        )
        configuration(selected)
    }

    @ViewBuilder private func configuration(_ selected: ModelChoice) -> some View {
        let provider = selected.provider
        let url = server ?? selected.savedServer
        let draft = ModelChoice(provider, selected.model.trimmingCharacters(in: .whitespacesAndNewlines))
        let endpoint = AIBackupPlan.Candidate.plain(url)
        let issue = draft.issue(photos: group == .photos, server: endpoint)
        let missing = draft.needsKey
        if provider.usesConfigurableRequestTimeout {
            ServerRow(
                url: Binding(get: { server ?? (pending ?? group.primary).savedServer }, set: { server = $0 }),
                identifier: group.identifier
            )
        }
        CustomHeadersRow(provider: provider, changed: changed)
        if missing { MissingKeyRow(provider: provider, key: $key, signedIn: useSignIn) }
        if let issue {
            SettingsNotice(text: Text(issue))
            if provider.localGemmaVariant != nil && !provider.runsOnThisPhoneNow {
                Gemma4ModelSettingsView(modelManager: .manager(for: provider), onAvailabilityChange: changed)
            }
        } else if !missing && pending == nil && server == nil {
            ConnectionTest(photo: group == .photos, choice: draft, endpoint: endpoint)
                .id("\(draft.provider.rawValue)-\(draft.model)-\(endpoint)-\(Settings.apiKey(for: provider) ?? "")-\(provider.headersID)")
        }
        if pending != nil || server != nil || (missing && !key.value.isEmpty) {
            HStack {
                Button("Cancel", action: reset)
                Spacer()
                Button("Save") {
                    let typed = key
                    $key.empty { save(draft, endpoint: endpoint, key: typed) }
                }
                    .disabled(issue != nil || (missing && key.value.isEmpty))
                    .buttonStyle(SettingsPillButtonStyle())
            }.buttonStyle(.borderless).tint(.secondary)
        }
        if failed { SettingsNotice(text: Text("Couldn't save this change. Try again."), color: .red) }
    }

    private func reset() { pending = nil; server = nil; key = KeyDraft(); failed = false }

    private func selectProvider(_ provider: AIProvider) {
        guard provider != (pending ?? group.primary).provider else { return }
        reset()
        guard provider != group.primary.provider else { return }
        select(group.initialPrimary(for: provider))
    }

    /// The key was the last thing missing, so the model is used right away like any other preset.
    private func useSignIn() {
        guard !(pending ?? group.primary).needsKey else { return }
        key = KeyDraft()
        if let pending { select(pending) }
    }

    private func select(_ draft: ModelChoice) {
        // Presets apply immediately. Keep incomplete setups inline until they can be saved.
        if server != nil || !key.value.isEmpty || draft.issue(photos: group == .photos, server: draft.savedServer) != nil ||
            (draft.provider != group.primary.provider && draft.needsKey) {
            pending = draft
        } else {
            group.savePrimary(provider: draft.provider, model: draft.model)
            reset()
            changed()
        }
    }

    private func save(_ draft: ModelChoice, endpoint: String, key typed: KeyDraft) {
        guard Settings.saveMissingKey(typed.value, for: draft.provider) else {
            key = typed
            failed = true
            return
        }
        if server != nil { Settings.setCustomBaseURL(endpoint, for: draft.provider) }
        group.savePrimary(provider: draft.provider, model: draft.model)
        reset()
        changed()
    }
}

extension AIProviderSettings {
    /// Saves a key typed for a provider that has none. False when the Keychain refused it.
    static func saveMissingKey(_ key: String, for provider: AIProvider) -> Bool {
        let key = cleanKey(key)
        return key.isEmpty || apiKey(for: provider) != nil || setAPIKey(key, for: provider)
    }
}

/// What the connection test shows. "Ready" means not tested yet, so it has no check mark.
enum ConnectionStatus: Equatable {
    case ready, connected
    case failed(reason: String)

    /// The same words as any other failed AI request, never more of the provider's reply.
    init(failure: Error) { self = .failed(reason: GeminiService.analysisErrorMessage(failure)) }

    var title: String {
        switch self {
        case .ready: String(localized: "Ready")
        case .connected: String(localized: "Connected")
        case .failed: String(localized: "Connection failed")
        }
    }

    var systemImage: String? {
        switch self {
        case .ready: nil
        case .connected: "checkmark.circle.fill"
        case .failed: "exclamationmark.circle.fill"
        }
    }

    var color: Color {
        switch self {
        case .ready: .secondary
        case .connected: .green
        case .failed: .red
        }
    }

    var reason: String? {
        if case .failed(let reason) = self { reason } else { nil }
    }
}

/// Give it a new `id` when the model, server, key or headers change, so it starts at "Ready" again.
struct ConnectionTest: View {
    let photo: Bool
    let choice: ModelChoice
    let endpoint: String
    /// A key that was typed but not saved yet.
    var key = ""
    @State private var testing = false
    @State private var confirm = false
    @State private var status = ConnectionStatus.ready
    @State private var probe: Task<Void, Never>?

    var body: some View {
        Label {
            if let reason = status.reason {
                VStack(alignment: .leading, spacing: 8) {
                    tag
                    Text(verbatim: reason)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("settings.ai.test.reason")
                    button
                }
            } else {
                FlashAdaptiveStack {
                    tag.frame(maxWidth: .infinity, alignment: .leading)
                    if testing { ProgressView().frame(minHeight: 44) } else { button }
                }
            }
        } icon: {
            Color.clear.frame(width: 1, height: 1)
        }
        .font(.subheadline)
        .alert("Test Connection", isPresented: $confirm) {
            Button("Cancel", role: .cancel) {}
            Button("Test Connection", action: test)
        } message: { Text("Sends a sample request to this model. Provider charges may apply.") }
        .onDisappear { probe?.cancel() }
    }

    private var tag: some View {
        AppStatusTag(text: status.title, systemImage: status.systemImage, color: status.color)
            // The line below starts at the tag's edge, not at the words inside it.
            .alignmentGuide(.listRowSeparatorLeading) { $0[.leading] }
    }

    private var button: some View {
        Button("Test Connection") { confirm = true }
            .buttonStyle(.borderless).tint(AppColors.calorie)
            .fontWeight(.semibold)
            .frame(minHeight: 44)
    }

    private func test() {
        testing = true
        status = .ready
        let config = Settings.RequestConfig(provider: choice.provider, model: choice.model, baseURL: endpoint,
                                            apiKey: key.isEmpty ? Settings.apiKey(for: choice.provider) : key)
        probe = Task {
            defer { testing = false }
            do {
                try await GeminiService.testConnection(config, photo: photo)
                status = .connected
            } catch { if !Task.isCancelled { status = .init(failure: error) } }
        }
    }
}

private struct ProviderKeys: View {
    let revision: Int
    let changed: () -> Void
    @State private var provider = Settings.selectedProvider.requiresAPIKey ? Settings.selectedProvider : .gemini
    var body: some View {
        SettingsMenu(title: "Provider", value: provider.displayName, selection: $provider) {
            AIProviderBrandIcon(provider: provider)
        } options: {
            ForEach(AIProvider.allCases.filter(\.requiresAPIKey)) { option in
                ProviderOption(provider: option).tag(option)
            }
        }
        KeyEditor(provider: provider, saved: Settings.apiKey(for: provider) != nil, finish: changed).id(provider)
    }
}

private struct KeyEditor: View {
    let provider: AIProvider
    let saved: Bool
    let finish: () -> Void
    @State private var key = ""
    @State private var failed = false
    @State private var confirm = false
    @State private var asksToReplace = false
    private var typed: String { Settings.cleanKey(key) }

    var body: some View {
        let signedIn = AISignIn.shared.isSignedIn(provider)
        let pasted = saved && !signedIn
        VStack(alignment: .leading, spacing: 8) {
            AISignInRows(provider: provider, changed: finish)
            SecureField(pasted ? "••••••••" : provider.apiKeyPlaceholder, text: $key)
                .accessibilityLabel("API Key")
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .keepsKeyOutOfPasswords()
                .appField()
            HStack {
                if pasted {
                    AppStatusTag(text: String(localized: "Saved"), systemImage: "checkmark.circle.fill")
                }
                Spacer()
                if pasted {
                    Button("Delete", role: .destructive) { confirm = true }
                        .confirmationDialog("Delete", isPresented: $confirm) {
                            Button("Delete", role: .destructive) { write(nil) }
                        } message: { Text("All models from this provider share one API key.") }
                }
                Button("Save") { if signedIn { asksToReplace = true } else { write(typed) } }
                    .disabled(typed.isEmpty)
                    .replaceSignInAlert(for: provider, isPresented: $asksToReplace) { write(typed) }
            }
            .buttonStyle(SettingsPillButtonStyle())
            if failed { SettingsNotice(text: Text("Couldn't save this change. Try again."), color: .red) }
            Text("All models from this provider share one API key.").font(.footnote).foregroundStyle(.secondary)
        }
        .padding(.vertical, 6)
    }
    private func write(_ value: String?) {
        failed = !Settings.setAPIKey(value, for: provider)
        if !failed { key = ""; finish() }
    }
}

private struct ModelOptions: View {
    @State private var advanced: Bool
    @State private var instructions: Bool
    private let dictation: NoteDictation

    init(target: SettingsTarget, dictation: NoteDictation) {
        self.dictation = dictation
        _advanced = State(initialValue: target == .advanced)
        _instructions = State(initialValue: target == .instructions)
    }
    @AppStorage("openRouterReasoningEffort") private var openRouterReasoningEffort: OpenRouterReasoningEffort = .auto
    @State private var maxResponseTokensText: String = String(AIProviderSettings.maxResponseTokens)
    @State private var requestTimeoutSecondsText: String = String(AIProviderSettings.requestTimeoutSeconds)
    @AppStorage(AIProviderSettings.geminiTimeoutSecondsKey) private var geminiTimeoutSeconds = 0
    @State private var customAIInstructions: String = AIProviderSettings.userContext
    @State private var savedAIInstructions: String = AIProviderSettings.userContext
    @FocusState private var customInstructionsFocused: Bool

    var body: some View {
        SettingsDisclosure(isExpanded: $advanced) {
            SettingsHelpRow(
                String(localized: "Request Timeout"), systemImage: "timer", help: .requestTimeout, readsNameAloud: true
            ) { _ in
                requestTimeoutInput
                Text("sec")
            }
            geminiTimeoutRow
            SettingsMenu(
                title: "OpenRouter Reasoning Effort", value: openRouterReasoningEffort.title,
                selection: $openRouterReasoningEffort
            ) {
                AIProviderBrandIcon(provider: .openrouter)
            } options: {
                ForEach(OpenRouterReasoningEffort.allCases) { effort in
                    Text(effort.title).tag(effort)
                }
            }
            .listRowSeparator(.hidden, edges: .bottom)
            Text("Applies to all OpenRouter requests. Supported levels vary by model. Higher effort may take longer and cost more. Auto keeps the model default; incomplete responses retry with Low.")
                .settingsDetail()
            SettingsHelpRow(
                String(localized: "Max Response Tokens"), systemImage: "text.append", help: .maxTokens, readsNameAloud: true
            ) { _ in
                maxResponseTokensInput
            }
        } title: {
            SettingsLabel("Advanced Settings", systemImage: "slider.horizontal.3")
        }
        .id(SettingsTarget.advanced)
        SettingsDisclosure(isExpanded: $instructions) {
            VStack(alignment: .leading, spacing: 4) {
                TextField(
                    "I live in Germany, assume European portion sizes. I'm on a bodybuilding cut.",
                    text: $customAIInstructions,
                    axis: .vertical
                )
                .lineLimit(3...6)
                .autocorrectionDisabled(false)
                .focused($customInstructionsFocused)
                .disabled(dictation.isActive)
                NoteDictationBar(dictation: dictation, text: $customAIInstructions)
            }
            .appField()
            .padding(.vertical, 6)
            .listRowSeparator(.hidden, edges: .bottom)

            Button {
                AIProviderSettings.userContext = customAIInstructions
                let canonical = AIProviderSettings.userContext
                customAIInstructions = canonical
                savedAIInstructions = canonical
                customInstructionsFocused = false
            } label: {
                Label("Save", systemImage: "checkmark.circle.fill")
                    .labelStyle(.titleAndIcon)
            }
            .buttonStyle(AppSecondaryButtonStyle())
            .padding(.vertical, 4)
            .disabled(customAIInstructions == savedAIInstructions || dictation.isActive)
            .listRowSeparator(.hidden)
            Text("Optional context sent with every AI request — region, diet, athletic goals, anything you'd otherwise repeat each time. Leave empty to disable.")
                .font(.footnote).foregroundStyle(.secondary)
        } title: {
            SettingsLabel("Custom AI Instructions", systemImage: "text.alignleft")
        }
        .id(SettingsTarget.instructions)
        // Closing the box hides its Stop button.
        .onChange(of: instructions) { _, isOpen in
            if !isOpen { dictation.discard() }
        }
    }

    /// The name and value don't fit beside each other, so the value has its own line, as in the row below.
    private var geminiTimeoutRow: some View {
        let title = String(localized: "Gemini request timeout")
        let value = Text(verbatim: geminiTimeoutName(geminiTimeoutSeconds))
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                SettingsLabel(Text(verbatim: title), systemImage: "clock")
                    .accessibilityHidden(true)
                SettingsHelpButton(title: title, help: .geminiTimeout)
            }
            Menu {
                Picker(title, selection: $geminiTimeoutSeconds) {
                    ForEach([0, 120, 180, 300, 600], id: \.self) { seconds in
                        Text(verbatim: geminiTimeoutName(seconds)).tag(seconds)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } label: {
                SettingsMenuValue(text: value)
                    .font(.body)
                    .contentShape(Rectangle().inset(by: -10))
            }
            .tint(.secondary)
            .accessibilityLabel(Text(verbatim: title))
            .accessibilityValue(value)
            .settingsDetail()
        }
    }

    private func geminiTimeoutName(_ seconds: Int) -> String {
        seconds == 0 ? String(localized: "System default")
            : Duration.seconds(seconds).formatted(.units(allowed: [.minutes]))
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

    private var maxResponseTokensInput: some View {
        EndEditingDecimalTextField(
            text: $maxResponseTokensText,
            focusRequest: 0,
            onEditingChanged: { _ in },
            keyboardType: .numberPad,
            placeholder: "2048",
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

}
