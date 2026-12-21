import SwiftUI

private typealias Settings = AIProviderSettings

private enum ModelSlot: String, Identifiable {
    case photo, photoBackup, text, textBackup
    var id: String { rawValue }
    var backup: Bool { self == .photoBackup || self == .textBackup }
    var photoInput: Bool { self == .photo || self == .photoBackup }
    var title: LocalizedStringKey { backup ? "Backup" : "Primary" }
    var group: LocalizedStringKey { photoInput ? "Photos & Images" : "Text & Chat" }
    var selection: ModelChoice? {
        switch self {
        case .photo: ModelChoice(Settings.selectedProvider, Settings.selectedModel)
        case .photoBackup: Settings.fallbackEnabled ? ModelChoice(Settings.selectedFallbackProvider, Settings.selectedFallbackModel) : nil
        case .text: Settings.separateTextProviderEnabled ? ModelChoice(Settings.selectedTextProvider, Settings.selectedTextModel) : nil
        case .textBackup: Settings.textFallbackEnabled ? ModelChoice(Settings.selectedTextFallbackProvider, Settings.selectedTextFallbackModel) : nil
        }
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
            _ = Settings.switchPrimaryProvider(to: choice.provider)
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
    var retiring: Bool { provider == .openrouter && model == "google/gemini-3.7-flash" }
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
    @State private var slot: ModelSlot?
    @State private var revision = 0
    @AppStorage(AIModeSettings.modeKey) private var access = AIMode.byok.rawValue

    var body: some View {
        if access == AIMode.hosted.rawValue {
            Section {
                Label("Hosted AI is active. These choices apply when you use your own key.", systemImage: "cloud")
                    .font(.subheadline)
                Button("AI Access") {
                    VoiceAssistantNavigator.shared.show(.settings, settingsSection: .aiAccess)
                }
            }.listRowBackground(AppColors.appCard)
        }
        routes(.photo, .photoBackup, icon: "photo")
            .id("photo-\(revision)")
        routes(.text, .textBackup, icon: "text.bubble")
            .id("text-\(revision)")
        Section {
            NavigationLink {
                ProviderKeys { revision += 1 }
            } label: {
                Label("API Keys", systemImage: "key")
            }
            DisclosureGroup {
                Gemma4ModelSettingsView { revision += 1 }
                Gemma4ModelSettingsView(modelManager: .e4b) { revision += 1 }
            } label: {
                Label("On-Device Models", systemImage: "arrow.down.circle")
            }
        }
        .listRowBackground(AppColors.appCard)
        ModelOptions()
    }

    private func routes(_ primary: ModelSlot, _ backup: ModelSlot, icon: String) -> some View {
        Section {
            route(primary)
            route(backup)
        } header: {
            Label(primary.group, systemImage: icon).foregroundStyle(AppColors.calorie)
        } footer: {
            if primary == .text { Text("Typed food, Coach, voice transcripts and Adaptive Goals") }
        }
        .listRowBackground(AppColors.appCard)
    }

    private func route(_ target: ModelSlot) -> some View {
        let selected = target.selection
        let effective = selected ?? (target == .text ? ModelSlot.photo.selection : nil)
        return Button {
            slot = target
        } label: {
            HStack(spacing: 14) {
                if let effective {
                    AIProviderBrandIcon(provider: effective.provider, size: 23)
                } else {
                    Image(systemName: "plus.circle").frame(width: 23).foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 3) {
                    HStack {
                        Text(target.title).font(.subheadline.weight(.semibold))
                        if let effective { status(effective, slot: target) }
                    }
                    if let effective {
                        if selected == nil { Text("Same as photo primary").font(.caption).foregroundStyle(.secondary) }
                        Text(verbatim: "\(effective.provider.displayName) · \(effective.model)")
                            .font(.subheadline).foregroundStyle(.secondary)
                        if effective.provider.usesConfigurableRequestTimeout,
                           let url = URLComponents(string: effective.endpoint(backup: target.backup)),
                           let host = url.host {
                            Text(verbatim: host + (url.port.map { ":\($0)" } ?? ""))
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    } else { Text("None").font(.subheadline).foregroundStyle(.secondary) }
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .foregroundStyle(.primary)
        .accessibilityIdentifier("settings.ai.\(target.rawValue)")
        .accessibilityValue(Text(verbatim: effective.map { "\($0.provider.rawValue) · \($0.model)" } ?? String(localized: "None")))
        .sheet(isPresented: Binding(get: { slot == target }, set: { if !$0 { slot = nil } })) {
            ModelPicker(slot: target) {
                slot = nil
                revision += 1
            }
        }
    }

    private func status(_ choice: ModelChoice, slot: ModelSlot) -> some View {
        let provider = choice.provider
        let url = choice.endpoint(backup: slot.backup)
        let missing = provider.requiresAPIKey && Settings.apiKey(for: provider) == nil
        let issue: LocalizedStringKey? = {
            if missing { return "Missing API key" }
            if !choice.available { return provider == .appleIntelligence ? "Unavailable" : "Download required" }
            if choice.model.isEmpty || (provider.requiresCustomEndpoint && url.isEmpty) { return "Setup required" }
            if slot.backup && slot.conflicts(choice, url: url) { return "Choose a different backup" }
            if choice.retiring { return "Ends 2027-01-28" }
            return nil
        }()
        return Text(issue ?? "Ready").font(.caption).foregroundStyle(issue == nil ? Color.secondary : .orange)
    }
}

private struct ModelPicker: View {
    let slot: ModelSlot
    let finish: () -> Void
    @State private var search = ""
    @Environment(\.dismiss) private var dismiss

    private var providers: [AIProvider] {
        AIProvider.allCases.filter { provider in
            if let variant = provider.localGemmaVariant {
                return Gemma4LocalModelManager.isEligible(physicalMemoryBytes: ProcessInfo.processInfo.physicalMemory, variant: variant)
            }
            return slot.photoInput ? provider.supportsVision : !provider.textModels.isEmpty || provider.requiresCustomModelName
        }
    }

    var body: some View {
        let selection = slot.selection
        NavigationStack {
            List {
                if search.isEmpty {
                    Section {
                        if slot != .photo {
                            Button {
                                slot.save(nil)
                                finish()
                            } label: {
                                HStack {
                                    Text(slot.backup ? "None" : "Same as photo primary")
                                    Spacer()
                                    if selection == nil { Image(systemName: "checkmark") }
                                }
                            }
                            .disabled(slot.conflicts(nil))
                            if slot.conflicts(nil) { Text("Choose a different backup").foregroundStyle(.orange) }
                        }
                        if let selection { option(selection, current: true) }
                    } header: { Text(slot.title) }
                }
                ForEach(providers) { provider in
                    let models = choices(for: provider)
                    if !models.isEmpty {
                        Section {
                            ForEach(models, id: \.self) { model in
                                let choice = ModelChoice(provider, model)
                                option(choice, current: false, selected: selection == choice)
                            }
                        } header: {
                            HStack {
                                AIProviderBrandIcon(provider: provider)
                                Text(provider.displayName)
                                if provider.requiresAPIKey && Settings.apiKey(for: provider) == nil {
                                    Text("Missing API key").font(.caption2).foregroundStyle(.orange)
                                } else if provider.localGemmaVariant != nil && !provider.isAvailableOnCurrentDevice {
                                    Text("Download required").font(.caption2).foregroundStyle(.orange)
                                }
                            }.textCase(nil)
                        }
                    }
                }
            }
            .overlay {
                if !search.isEmpty && providers.allSatisfy({ choices(for: $0).isEmpty }) {
                    ContentUnavailableView.search(text: search)
                }
            }
            .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always))
            .navigationTitle(slot.group)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .navigationDestination(for: ModelChoice.self) { choice in
                ModelEditor(slot: slot, choice: choice, finish: finish)
            }
        }
        .tint(AppColors.calorie)
    }

    private func choices(for provider: AIProvider) -> [String] {
        var models = slot.photoInput ? provider.models : provider.textModels
        if provider.supportsCustomModelName { models.append("") }
        return models.filter {
            search.isEmpty || "\(provider.displayName) \($0)".localizedCaseInsensitiveContains(search)
        }
    }

    private func option(_ choice: ModelChoice, current: Bool, selected: Bool = false) -> some View {
        NavigationLink(value: choice) {
            HStack {
                if current { AIProviderBrandIcon(provider: choice.provider) }
                VStack(alignment: .leading) {
                    if current { Text(choice.provider.displayName).font(.caption).foregroundStyle(.secondary) }
                    if choice.model.isEmpty { Text("Custom") } else { Text(verbatim: choice.model) }
                    if choice.retiring { Text("Ends 2027-01-28").font(.caption).foregroundStyle(.orange) }
                }
                if selected { Image(systemName: "checkmark").foregroundStyle(AppColors.calorie) }
            }
        }
        .accessibilityIdentifier(current ? "settings.ai.current" : "settings.ai.model.\(choice.provider.rawValue).\(choice.model)")
    }
}

private struct ModelEditor: View {
    let slot: ModelSlot
    let choice: ModelChoice
    let finish: () -> Void
    @State private var model: String
    @State private var server: String
    @State private var key = ""
    @State private var failed = false
    @State private var testing = false
    @State private var connected: Bool?
    @State private var probe: Task<Void, Never>?
    @State private var downloadRevision = 0

    init(slot: ModelSlot, choice: ModelChoice, finish: @escaping () -> Void) {
        self.slot = slot
        self.choice = choice
        self.finish = finish
        let last = choice.provider == .customOpenAI && slot == .photo ? Settings.lastCustomModel : nil
        _model = State(initialValue: choice.model.isEmpty ? last ?? "" : choice.model)
        _server = State(initialValue: choice.endpoint(backup: slot.backup))
    }

    private var provider: AIProvider { choice.provider }
    private var draft: ModelChoice { ModelChoice(provider, model.trimmingCharacters(in: .whitespacesAndNewlines)) }
    private var endpoint: String {
        let value = server.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        return value.isEmpty ? provider.baseURL : value
    }
    private var newKey: String { key.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var valid: Bool {
        if !choice.available || draft.model.isEmpty || slot.conflicts(draft, url: endpoint) { return false }
        if slot.photoInput && AIProvider.isKnownTextOnlyModel(provider: provider, model: draft.model) { return false }
        if provider.requiresAPIKey && newKey.isEmpty && Settings.apiKey(for: provider) == nil { return false }
        if provider.usesConfigurableRequestTimeout {
            guard let url = URLComponents(string: endpoint), ["http", "https"].contains(url.scheme),
                  url.host?.isEmpty == false, url.user == nil, url.password == nil, url.query == nil, url.fragment == nil
            else { return false }
        }
        return true
    }

    var body: some View {
        Form {
            Section {
                Label { Text(provider.displayName) } icon: { AIProviderBrandIcon(provider: provider) }
                if provider.supportsCustomModelName {
                    TextField("Model", text: $model).textInputAutocapitalization(.never).autocorrectionDisabled()
                } else { Text(verbatim: model) }
                if provider.usesConfigurableRequestTimeout {
                    TextField("Server URL", text: $server).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                }
                if provider.requiresAPIKey && Settings.apiKey(for: provider) == nil {
                    SecureField(provider.apiKeyPlaceholder, text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
                }
                if slot.conflicts(draft, url: endpoint) { Text("Choose a different backup").foregroundStyle(.orange) }
                if slot.photoInput && AIProvider.isKnownTextOnlyModel(provider: provider, model: draft.model) {
                    Text(AIErrorKind.modelTextOnly.message).foregroundStyle(.orange)
                }
                if !choice.available && provider.localGemmaVariant == nil {
                    Text("Unavailable").foregroundStyle(.orange)
                }
                if failed { Text("Couldn't save this change. Try again.").foregroundStyle(.red) }
            } header: { Text(slot.group) }
            .disabled(testing)
            if provider.localGemmaVariant != nil && !choice.available {
                Section("On-Device Models") {
                    Gemma4ModelSettingsView(modelManager: .manager(for: provider)) { downloadRevision += 1 }
                        .id(downloadRevision)
                }
            }
            Section {
                Button(action: test) {
                    HStack {
                        Text("Test Connection")
                        Spacer()
                        if testing { ProgressView() }
                        if let connected { Text(connected ? "Connected" : "Connection failed") }
                    }
                }.disabled(!valid || testing)
            } footer: { Text("Sends a sample request to this model. Provider charges may apply.") }
        }
        .onChange(of: model) { connected = nil }
        .onChange(of: server) { connected = nil }
        .onChange(of: key) { connected = nil }
        .onDisappear { probe?.cancel() }
        .navigationTitle(slot.title)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Save", action: save).disabled(!valid || testing)
            }
        }
    }

    private func save() {
        if !newKey.isEmpty && !Settings.setAPIKey(newKey, for: provider) { failed = true; return }
        if provider.usesConfigurableRequestTimeout {
            if slot.backup { Settings.setFallbackCustomBaseURL(endpoint, for: provider) }
            else { Settings.setCustomBaseURL(endpoint, for: provider) }
        }
        slot.save(draft)
        finish()
    }

    private func test() {
        testing = true
        connected = nil
        let config = Settings.RequestConfig(provider: provider, model: draft.model, baseURL: endpoint,
                                            apiKey: newKey.isEmpty ? Settings.apiKey(for: provider) : newKey)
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
    let changed: () -> Void
    @State private var editing: AIProvider?
    var body: some View {
        List(AIProvider.allCases.filter(\.requiresAPIKey)) { provider in
            Button { editing = provider } label: {
                HStack {
                    AIProviderBrandIcon(provider: provider)
                    Text(provider.displayName)
                    Spacer()
                    Text(Settings.apiKey(for: provider) == nil ? "Missing API key" : "Ready")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }.foregroundStyle(.primary)
        }
        .navigationTitle("API Keys")
        .sheet(item: $editing) { provider in
            KeyEditor(provider: provider) { editing = nil; changed() }
        }
    }
}

private struct KeyEditor: View {
    let provider: AIProvider
    let finish: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var key = ""
    @State private var failed = false
    @State private var confirm = false
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    SecureField(provider.apiKeyPlaceholder, text: $key)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                    if failed { Text("Couldn't save this change. Try again.").foregroundStyle(.red) }
                    if Settings.apiKey(for: provider) != nil {
                        Button("Delete", role: .destructive) { confirm = true }
                            .confirmationDialog("Delete", isPresented: $confirm) {
                                Button("Delete", role: .destructive) { write(nil) }
                            }
                    }
                } footer: { Text("All models from this provider share one API key.") }
            }
            .navigationTitle(provider.displayName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { write(key.trimmingCharacters(in: .whitespacesAndNewlines)) }
                        .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
    private func write(_ value: String?) {
        if Settings.setAPIKey(value, for: provider) { finish() } else { failed = true }
    }
}

private struct ModelOptions: View {
    @AppStorage("openRouterReasoningEffort") private var openRouterReasoningEffort: OpenRouterReasoningEffort = .auto
    @State private var maxResponseTokensText: String = String(AIProviderSettings.maxResponseTokens)
    @State private var requestTimeoutSecondsText: String = String(AIProviderSettings.requestTimeoutSeconds)
    @AppStorage(AIProviderSettings.geminiTimeoutSecondsKey) private var geminiTimeoutSeconds = 0
    @State private var customAIInstructions: String = AIProviderSettings.userContext
    @State private var savedAIInstructions: String = AIProviderSettings.userContext
    @FocusState private var customInstructionsFocused: Bool

    var body: some View {
        Section {
            DisclosureGroup {
                HStack {
                    Text("Request Timeout")
                    Spacer()
                    requestTimeoutInput
                    Text("sec")
                }
                Picker("Gemini request timeout", selection: $geminiTimeoutSeconds) {
                    Text("System default").tag(0)
                    ForEach([120, 180, 300, 600], id: \.self) { seconds in
                        Text(verbatim: Duration.seconds(seconds).formatted(.units(allowed: [.minutes]))).tag(seconds)
                    }
                }
                Picker("OpenRouter Reasoning Effort", selection: $openRouterReasoningEffort) {
                    ForEach(OpenRouterReasoningEffort.allCases) { effort in
                        Text(effort.title).tag(effort)
                    }
                }
                Text("Applies to all OpenRouter requests. Supported levels vary by model. Higher effort may take longer and cost more. Auto keeps the model default; incomplete responses retry with Low.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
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
            } label: {
                Label("Advanced Settings", systemImage: "slider.horizontal.3")
            }
        }
        .listRowBackground(AppColors.appCard)
        Section {
            DisclosureGroup {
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
                Text("Optional context sent with every AI request — region, diet, athletic goals, anything you'd otherwise repeat each time. Leave empty to disable.")
                    .font(.footnote).foregroundStyle(.secondary)
            } label: {
                Label("Custom AI Instructions", systemImage: "text.alignleft")
            }
        }
        .listRowBackground(AppColors.appCard)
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
