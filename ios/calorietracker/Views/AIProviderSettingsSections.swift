import SwiftUI

private typealias Settings = AIProviderSettings

private enum ModelSlot: String {
    case photo, photoBackup, text, textBackup
    var backup: Bool { self == .photoBackup || self == .textBackup }
    var photoInput: Bool { self == .photo || self == .photoBackup }
    var title: LocalizedStringKey { backup ? "Backup" : "Primary" }
    var group: String { photoInput ? String(localized: "Photos & Images") : String(localized: "Text & Chat") }
    var emptyTitle: LocalizedStringKey { backup ? "None" : "Same as photo primary" }
    var selection: ModelChoice? {
        switch self {
        case .photo: ModelChoice(Settings.selectedProvider, Settings.selectedModel)
        case .photoBackup: Settings.fallbackEnabled ? ModelChoice(Settings.selectedFallbackProvider, Settings.selectedFallbackModel) : nil
        case .text: Settings.separateTextProviderEnabled ? ModelChoice(Settings.selectedTextProvider, Settings.selectedTextModel) : nil
        case .textBackup: Settings.textFallbackEnabled ? ModelChoice(Settings.selectedTextFallbackProvider, Settings.selectedTextFallbackModel) : nil
        }
    }

    func models(for provider: AIProvider) -> [String] {
        photoInput ? provider.models : provider.textModels
    }

    func initialChoice(for provider: AIProvider) -> ModelChoice {
        // Re-enabling a role should restore its previous model, including a typed ID.
        let previous: String?
        switch self {
        case .photo: previous = provider == .customOpenAI ? Settings.lastCustomModel : nil
        case .photoBackup: previous = Settings.selectedFallbackProvider == provider ? Settings.selectedFallbackModel : nil
        case .text: previous = Settings.selectedTextProvider == provider ? Settings.selectedTextModel : nil
        case .textBackup: previous = Settings.selectedTextFallbackProvider == provider ? Settings.selectedTextFallbackModel : nil
        }
        let presets = models(for: provider)
        let first = ModelChoice(provider, previous ?? presets.first ?? "")
        let url = first.endpoint(backup: backup)
        guard conflicts(first, url: url), !provider.supportsCustomModelName else { return first }
        return presets.lazy.map { ModelChoice(provider, $0) }.first { !conflicts($0, url: url) } ?? first
    }

    func conflicts(_ choice: ModelChoice?, url: String = "") -> Bool {
        let image = self == .photo ? choice : ModelSlot.photo.selection
        let text = (self == .text ? choice : ModelSlot.text.selection) ?? image
        let photoBackup = self == .photoBackup ? choice : ModelSlot.photoBackup.selection
        let textBackup = self == .textBackup ? choice : ModelSlot.textBackup.selection
        func duplicate(_ primary: ModelChoice?, _ fallback: ModelChoice?) -> Bool {
            guard let primary, primary == fallback else { return false }
            let editingServer = choice?.provider == primary.provider
            let main = editingServer && !backup ? url : primary.endpoint(backup: false)
            let other = editingServer && backup ? url : primary.endpoint(backup: true)
            return main.trimmingCharacters(in: CharacterSet(charactersIn: "/")) == other.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        }
        // Server overrides are shared by the two primary (or two backup) slots.
        let sharedURL = choice?.provider.usesConfigurableRequestTimeout == true
        return (photoInput || sharedURL) && duplicate(image, photoBackup)
            || (!photoInput || sharedURL || (self == .photo && !Settings.separateTextProviderEnabled)) && duplicate(text, textBackup)
    }

    func save(_ choice: ModelChoice?) {
        guard let choice else {
            switch self {
            case .photo: return
            case .photoBackup: Settings.fallbackEnabled = false
            case .text: Settings.separateTextProviderEnabled = false
            case .textBackup: Settings.textFallbackEnabled = false
            }
            return
        }
        switch self {
        case .photo:
            if Settings.selectedProvider != choice.provider { _ = Settings.switchPrimaryProvider(to: choice.provider) }
            Settings.selectedModel = choice.model
        case .photoBackup:
            Settings.selectedFallbackProvider = choice.provider
            Settings.selectedFallbackModel = choice.model
            Settings.fallbackEnabled = true
        case .text:
            Settings.selectedTextProvider = choice.provider
            Settings.selectedTextModel = choice.model
            Settings.separateTextProviderEnabled = true
        case .textBackup:
            Settings.selectedTextFallbackProvider = choice.provider
            Settings.selectedTextFallbackModel = choice.model
            Settings.textFallbackEnabled = true
        }
    }
}

private struct ModelChoice: Hashable {
    let provider: AIProvider
    let model: String
    init(_ provider: AIProvider, _ model: String) {
        self.provider = provider
        self.model = model
    }

    func endpoint(backup: Bool) -> String {
        (backup ? Settings.fallbackCustomBaseURL(for: provider) : Settings.customBaseURL(for: provider)) ?? provider.baseURL
    }
    var retiring: Bool { provider.catalog?.retiring?.contains(model) ?? false }
    var available: Bool {
        if provider == .appleIntelligence {
            #if canImport(FoundationModels)
            if #available(iOS 26, *) { return OnDeviceAIService.isAvailable }
            #endif
            return false
        }
        return provider.isAvailableOnCurrentDevice
    }
}

struct AIProviderSettingsSections: View {
    @State private var revision = 0
    @State private var keys: Bool
    @State private var downloads: Bool
    let target: SettingsTarget
    @AppStorage(AIModeSettings.modeKey) private var access = AIMode.byok.rawValue

    init(target: SettingsTarget = .top) {
        self.target = target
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
        routes(.photo, .photoBackup)
        routes(.text, .textBackup)
        Section {
            SettingsDisclosure(isExpanded: $keys) {
                ProviderKeys(revision: revision) { revision += 1 }
            } title: {
                SettingsLabel("API Keys", systemImage: "key.fill")
            }
            .id(SettingsTarget.keys)
            SettingsDisclosure(isExpanded: $downloads) {
                Gemma4ModelSettingsView { revision += 1 }
                Gemma4ModelSettingsView(modelManager: .e4b) { revision += 1 }
            } title: {
                SettingsLabel("On-Device Models", systemImage: "arrow.down.circle")
            }
            .id(SettingsTarget.downloads)
            ModelOptions(target: target)
        }
        .listRowBackground(AppColors.appCard)
    }

    private func routes(_ primary: ModelSlot, _ backup: ModelSlot) -> some View {
        Section {
            ModelControls(slot: primary, revision: revision) { revision += 1 }
            ModelControls(slot: backup, revision: revision) { revision += 1 }
        } header: {
            SettingsHelpHeader(title: primary.group, help: primary.photoInput ? .photoModels : .textModels)
        } footer: {
            if primary == .text { Text("Typed food, Coach, voice transcripts and Adaptive Goals") }
        }
        .listRowBackground(AppColors.appCard)
        .id(primary == .text ? SettingsTarget.text : .top)
    }

}

// A native menu uses the icon's accessibility traits for the entire option.
// Use the image directly here; the decorative row icon hides itself from VoiceOver.
private struct ProviderOption: View {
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

private struct ModelControls: View {
    let slot: ModelSlot
    let revision: Int
    let changed: () -> Void
    @State private var pending: ModelChoice?
    @State private var server: String?
    @State private var key = ""
    @State private var failed = false
    private var choice: ModelChoice? { pending ?? slot.selection }
    private var identifier: String { "settings.ai.\(slot.rawValue)" }

    private var providers: [AIProvider] {
        AIProvider.allCases.filter { provider in
            if let variant = provider.localGemmaVariant {
                return Gemma4LocalModelManager.isEligible(physicalMemoryBytes: ProcessInfo.processInfo.physicalMemory, variant: variant)
            }
            return slot.photoInput ? provider.supportsVision : !provider.textModels.isEmpty || provider.requiresCustomModelName
        }
    }

    var body: some View {
        let selected = choice
        Menu {
            if slot != .photo {
                Button { selectProvider(nil) } label: {
                    if selected == nil { Label(slot.emptyTitle, systemImage: "checkmark") }
                    else { Text(slot.emptyTitle) }
                }
                .disabled(slot.conflicts(nil))
                .accessibilityIdentifier("\(identifier).off")
            }
            ForEach(providers) { provider in
                Button { selectProvider(provider) } label: {
                    if selected?.provider == provider { Label(provider.displayName, systemImage: "checkmark") }
                    else { ProviderOption(provider: provider) }
                }
                .accessibilityLabel(Text(provider.displayName))
                .accessibilityIdentifier("\(identifier).option.\(provider.rawValue)")
            }
        } label: {
            SettingsRow(title: Text(slot.title)) {
                if let selected { AIProviderBrandIcon(provider: selected.provider) }
                else { SettingsIcon(systemImage: slot.backup ? "arrow.triangle.branch" : "link") }
            } trailing: {
                SettingsMenuValue(text: selected.map { Text(verbatim: $0.provider.displayName) } ?? Text(slot.emptyTitle))
            }
        }
        .tint(.secondary)
        .accessibilityIdentifier(identifier)
        .accessibilityValue(selected.map { Text(verbatim: $0.provider.rawValue) } ?? Text(slot.emptyTitle))
        if let selected {
            modelRow(selected)
            configuration(selected)
        }
    }

    @ViewBuilder private func modelRow(_ selected: ModelChoice) -> some View {
        let provider = selected.provider
        let models = slot.models(for: provider)
        if provider.supportsCustomModelName {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    SettingsLabel("Model", systemImage: "brain")
                    Spacer()
                    if !models.isEmpty {
                        Menu {
                            ForEach(models, id: \.self) { model in
                                Button(model) { select(ModelChoice(provider, model)) }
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
                TextField("Model", text: Binding(get: { selected.model }, set: { pending = ModelChoice(provider, $0) }))
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .appField()
            }
            .padding(.vertical, 6)
        } else {
            SettingsMenu(
                title: "Model", systemImage: "brain", value: selected.model,
                selection: Binding(get: { selected.model }, set: { select(ModelChoice(provider, $0)) })
            ) {
                ForEach(models, id: \.self) { model in
                    Text(verbatim: model).tag(model)
                        .accessibilityIdentifier("\(identifier).preset.\(model)")
                }
            }
            .accessibilityIdentifier("\(identifier).model")
        }
        if selected.retiring { SettingsNotice(text: Text("Ends 2027-01-28")) }
    }

    @ViewBuilder private func configuration(_ selected: ModelChoice) -> some View {
        let provider = selected.provider
        let url = server ?? selected.endpoint(backup: slot.backup)
        let draft = ModelChoice(provider, selected.model.trimmingCharacters(in: .whitespacesAndNewlines))
        let endpoint = url.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let missing = provider.requiresAPIKey && Settings.apiKey(for: provider) == nil
        if provider.usesConfigurableRequestTimeout {
            VStack(alignment: .leading, spacing: 8) {
                SettingsLabel("Server URL", systemImage: "link")
                TextField("Server URL", text: Binding(get: { url }, set: { server = $0 }))
                    .textFieldStyle(.plain).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .appField()
            }
            .padding(.vertical, 6)
        }
        if missing {
            VStack(alignment: .leading, spacing: 8) {
                SettingsRow(title: Text("API Key")) {
                    SettingsIcon(systemImage: "key.fill")
                } trailing: {
                    AppStatusTag(
                        text: String(localized: "Missing API key"), systemImage: "exclamationmark.triangle.fill",
                        color: AppColors.warning
                    )
                }
                SecureField(provider.apiKeyPlaceholder, text: $key)
                    .accessibilityLabel("API Key")
                    .textFieldStyle(.plain).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .appField()
            }
            .padding(.vertical, 6)
        }
        if let problem = issue(draft, endpoint: endpoint) {
            SettingsNotice(text: Text(problem))
            if provider.localGemmaVariant != nil && !draft.available {
                Gemma4ModelSettingsView(modelManager: .manager(for: provider), onAvailabilityChange: changed)
            }
        } else if !missing && pending == nil && server == nil {
            ConnectionTest(slot: slot, choice: draft, endpoint: endpoint)
                .id("\(revision)-\(draft.model)-\(endpoint)")
        }
        if pending != nil || server != nil || (missing && !key.isEmpty) {
            HStack {
                Button("Cancel", action: reset)
                Spacer()
                Button("Save") { save(draft, endpoint: endpoint) }
                    .disabled(issue(draft, endpoint: endpoint) != nil || (missing && key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty))
                    .buttonStyle(SettingsPillButtonStyle())
            }.buttonStyle(.borderless).tint(.secondary)
        }
        if failed { SettingsNotice(text: Text("Couldn't save this change. Try again."), color: .red) }
    }

    private func issue(_ draft: ModelChoice, endpoint: String) -> LocalizedStringKey? {
        if !draft.available { return draft.provider.localGemmaVariant == nil ? "Unavailable" : "Download required" }
        if draft.model.isEmpty { return "Setup required" }
        if slot.photoInput && AIProvider.isKnownTextOnlyModel(provider: draft.provider, model: draft.model) {
            return LocalizedStringKey(AIErrorKind.modelTextOnly.message)
        }
        if draft.provider.usesConfigurableRequestTimeout {
            guard let url = URLComponents(string: endpoint), ["http", "https"].contains(url.scheme),
                  url.host?.isEmpty == false, url.user == nil, url.password == nil, url.query == nil, url.fragment == nil
            else { return "Setup required" }
        }
        return slot.conflicts(draft, url: endpoint) ? "Choose a different backup" : nil
    }

    private func reset() { pending = nil; server = nil; key = ""; failed = false }

    private func selectProvider(_ provider: AIProvider?) {
        guard provider != choice?.provider else { return }
        reset()
        guard provider != slot.selection?.provider else { return }
        if let provider { select(slot.initialChoice(for: provider)) }
        else if !slot.conflicts(nil) { slot.save(nil); changed() }
    }

    private func select(_ draft: ModelChoice) {
        // Presets apply immediately. Keep incomplete setups inline until they can be saved.
        if server != nil || !key.isEmpty || issue(draft, endpoint: draft.endpoint(backup: slot.backup)) != nil ||
            (draft.provider != slot.selection?.provider && draft.provider.requiresAPIKey && Settings.apiKey(for: draft.provider) == nil) {
            pending = draft
        } else {
            slot.save(draft)
            reset()
            changed()
        }
    }

    private func save(_ draft: ModelChoice, endpoint: String) {
        let newKey = key.trimmingCharacters(in: .whitespacesAndNewlines)
        if !newKey.isEmpty && Settings.apiKey(for: draft.provider) == nil && !Settings.setAPIKey(newKey, for: draft.provider) {
            failed = true
            return
        }
        if server != nil {
            if slot.backup { Settings.setFallbackCustomBaseURL(endpoint, for: draft.provider) }
            else { Settings.setCustomBaseURL(endpoint, for: draft.provider) }
        }
        slot.save(draft)
        reset()
        changed()
    }
}

private struct ConnectionTest: View {
    let slot: ModelSlot
    let choice: ModelChoice
    let endpoint: String
    @State private var testing = false
    @State private var confirm = false
    @State private var connected: Bool?
    @State private var probe: Task<Void, Never>?

    var body: some View {
        let failed = connected == false
        let status = failed ? String(localized: "Connection failed")
            : connected == true ? String(localized: "Connected") : String(localized: "Ready")
        Label {
            FlashAdaptiveStack {
                AppStatusTag(
                    text: status, systemImage: failed ? "exclamationmark.circle.fill" : "checkmark.circle.fill",
                    color: failed ? .red : .green
                )
                .frame(maxWidth: .infinity, alignment: .leading)
                if testing { ProgressView() }
                else {
                    Button("Test Connection") { confirm = true }
                        .buttonStyle(.borderless).tint(AppColors.calorie)
                        .fontWeight(.semibold)
                        .frame(minHeight: 44)
                        .alert("Test Connection", isPresented: $confirm) {
                            Button("Cancel", role: .cancel) {}
                            Button("Test Connection", action: test)
                        } message: { Text("Sends a sample request to this model. Provider charges may apply.") }
                }
            }
        } icon: {
            Color.clear.frame(width: 1, height: 1)
        }
        .font(.subheadline)
        .onDisappear { probe?.cancel() }
    }

    private func test() {
        testing = true
        connected = nil
        let config = Settings.RequestConfig(provider: choice.provider, model: choice.model, baseURL: endpoint,
                                            apiKey: Settings.apiKey(for: choice.provider))
        probe = Task {
            defer { testing = false }
            do {
                try await GeminiService.testConnection(config, photo: slot.photoInput)
                connected = true
            } catch { if !Task.isCancelled { connected = false } }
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
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SecureField(saved ? "••••••••" : provider.apiKeyPlaceholder, text: $key)
                .accessibilityLabel("API Key")
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .appField()
            HStack {
                if saved {
                    AppStatusTag(text: String(localized: "Saved"), systemImage: "checkmark.circle.fill")
                }
                Spacer()
                if saved {
                    Button("Delete", role: .destructive) { confirm = true }
                        .confirmationDialog("Delete", isPresented: $confirm) {
                            Button("Delete", role: .destructive) { write(nil) }
                        } message: { Text("All models from this provider share one API key.") }
                }
                Button("Save") { write(key.trimmingCharacters(in: .whitespacesAndNewlines)) }
                    .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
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

    init(target: SettingsTarget) {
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
            TextField(
                "I live in Germany, assume European portion sizes. I'm on a bodybuilding cut.",
                text: $customAIInstructions,
                axis: .vertical
            )
            .lineLimit(3...6)
            .autocorrectionDisabled(false)
            .focused($customInstructionsFocused)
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
            .disabled(customAIInstructions == savedAIInstructions)
            .listRowSeparator(.hidden)
            Text("Optional context sent with every AI request — region, diet, athletic goals, anything you'd otherwise repeat each time. Leave empty to disable.")
                .font(.footnote).foregroundStyle(.secondary)
        } title: {
            SettingsLabel("Custom AI Instructions", systemImage: "text.alignleft")
        }
        .id(SettingsTarget.instructions)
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

}
