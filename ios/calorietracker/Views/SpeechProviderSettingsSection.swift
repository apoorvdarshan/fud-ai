import SwiftUI

/// Keep provider logos in the menu and show just one, in the leading position, on the row.
struct SpeechProviderMenu<Selection: Hashable, Icon: View, Options: View>: View {
    let title: LocalizedStringKey
    let value: String
    @Binding var selection: Selection
    @ViewBuilder let icon: () -> Icon
    @ViewBuilder let options: () -> Options

    var body: some View {
        Menu {
            Picker(selection: $selection, content: options) { Text(title) }
                .pickerStyle(.inline)
                .labelsHidden()
        } label: {
            LabeledContent {
                HStack(spacing: 5) {
                    Text(verbatim: value)
                    Image(systemName: "chevron.up.chevron.down").font(.caption.weight(.medium))
                }
                .foregroundStyle(.secondary)
            } label: {
                Label { Text(title) } icon: { icon() }
            }
        }
        .tint(.secondary)
        .accessibilityLabel(Text(title))
        .accessibilityValue(Text(verbatim: value))
    }
}

struct SpeechProviderSettingsSection: View {
    @State private var primary = SpeechSettings.selectedProvider
    @State private var backup = SpeechSettings.selectedFallbackProvider
    @State private var enabled = SpeechSettings.fallbackEnabled
    @State private var revision = 0

    var body: some View {
        Section {
            AISettingsSubsectionHeader(title: String(localized: "Speech-to-Text"),
                                       systemImage: "waveform", infoTopic: .speechToText)
            SpeechProviderMenu(title: "Primary", value: primary.displayName,
                               selection: Binding(get: { primary }, set: choosePrimary)) {
                SpeechProviderBrandIcon(provider: primary)
            } options: {
                ForEach(SpeechProvider.availableProviders) { provider in
                    SpeechOption(provider: provider).tag(provider)
                }
            }
            .accessibilityIdentifier("settings.speech.provider")
            .id("speech-provider-\(revision)")
            SpeechOptions(provider: primary).id(primary)
        } footer: {
            Text(primary.description)
        }
        .listRowBackground(AppColors.appCard)

        Section {
            AISettingsSubsectionHeader(title: String(localized: "Backup"),
                                       systemImage: "waveform.badge.plus", infoTopic: .speechFallback)
                .id(SettingsTarget.fallback)
            if primary == .nativeIOS {
                LabeledContent("Provider") { Text("Automatic") }
            } else {
                SpeechProviderMenu(title: "Provider", value: enabled ? backup.displayName : String(localized: "None"),
                                   selection: Binding(get: { enabled ? backup : nil }, set: chooseBackup)) {
                    if enabled { SpeechProviderBrandIcon(provider: backup) }
                    else { Image(systemName: "arrow.triangle.branch").foregroundStyle(AppColors.calorie) }
                } options: {
                    Text("None").tag(nil as SpeechProvider?)
                    ForEach(SpeechProvider.availableBatchProviders.filter { $0 != primary }) { provider in
                        SpeechOption(provider: provider).tag(Optional(provider))
                    }
                }
                .accessibilityIdentifier("settings.speech.backup")
                .id("speech-backup-\(revision)")
                if enabled { SpeechOptions(provider: backup).id(backup) }
            }
        }
        .listRowBackground(AppColors.appCard)
        .onAppear { resolveConflict() }

        Section {
            WhisperBaseModelSettingsView(selectedProvider: $primary, onAvailabilityChange: refresh)
            LocalSpeechModelSettingsView(manager: .parakeet, onAvailabilityChange: refresh)
            LocalSpeechModelSettingsView(manager: .qwen, onAvailabilityChange: refresh)
        } header: {
            Label("On-Device Models", systemImage: "arrow.down.circle")
        }
        .listRowBackground(AppColors.appCard)
        .id(SettingsTarget.downloads)
    }

    private func choosePrimary(_ provider: SpeechProvider) {
        SpeechSettings.selectedProvider = provider
        primary = SpeechSettings.selectedProvider
        resolveConflict()
    }

    private func chooseBackup(_ provider: SpeechProvider?) {
        if let provider {
            guard provider != primary else { return }
            SpeechSettings.selectedFallbackProvider = provider
            backup = SpeechSettings.selectedFallbackProvider
        }
        enabled = provider != nil
        SpeechSettings.fallbackEnabled = enabled
    }

    private func resolveConflict() {
        if enabled, backup == primary {
            chooseBackup(SpeechProvider.remoteProviders.first { $0 != primary })
        }
    }

    private func refresh() {
        primary = SpeechSettings.selectedProvider
        backup = SpeechSettings.selectedFallbackProvider
        enabled = SpeechSettings.fallbackEnabled
        resolveConflict()
        revision += 1
    }
}

private struct SpeechOption: View {
    let provider: SpeechProvider
    var body: some View {
        Label {
            Text(provider.displayName)
        } icon: {
            if let asset = provider.logoAssetName { Image(asset).renderingMode(.template) }
            else { Image(systemName: provider.fallbackSystemImage) }
        }
    }
}

private struct SpeechOptions: View {
    let provider: SpeechProvider
    @State private var language: SpeechLanguage

    init(provider: SpeechProvider) {
        self.provider = provider
        _language = State(initialValue: SpeechSettings.selectedLanguage(for: provider))
    }

    var body: some View {
        if provider.recordedModelChoices.count > 1 {
            RecordedSpeechModelPicker(provider: provider)
        } else if !provider.defaultModel.isEmpty {
            LabeledContent {
                Text(verbatim: provider.defaultModel)
            } label: {
                Label("Model", systemImage: "brain")
            }
        }
        Picker(selection: $language) {
            ForEach(provider.languageChoices) { language in
                Text(language.displayName).tag(language)
            }
        } label: {
            Label("Language", systemImage: "globe")
        }
        .pickerStyle(.menu)
        .tint(.secondary)
        .onChange(of: language) { _, value in SpeechSettings.setLanguage(value, for: provider) }
        if #available(iOS 26.0, *), provider == .appleSpeechAnalyzer {
            AppleSpeechAnalyzerAssetRow(language: language)
        }
        if provider.requiresAPIKey { SpeechKey(provider: provider) }
    }
}

private struct SpeechKey: View {
    let provider: SpeechProvider
    @State private var expanded = false
    @State private var dedicated = false
    @State private var saved: String?
    @State private var reveal = false
    @State private var failed = false
    @State private var draft = ""
    @State private var confirm = false

    var body: some View {
        DisclosureGroup(isExpanded: $expanded) {
            HStack {
                Group {
                    if reveal { TextField(provider.apiKeyPlaceholder, text: $draft) }
                    else { SecureField(provider.apiKeyPlaceholder, text: $draft) }
                }
                .textFieldStyle(.plain)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .accessibilityLabel("API Key")
                Button { reveal.toggle() } label: {
                    Image(systemName: reveal ? "eye.slash" : "eye")
                        .frame(width: 44, height: 44)
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(reveal ? Text("Hide API Key") : Text("Show API Key"))
            }
            HStack {
                if dedicated {
                    Button("Delete", role: .destructive) { confirm = true }
                        .confirmationDialog("API Key", isPresented: $confirm, titleVisibility: .visible) {
                            Button("Delete", role: .destructive) { save(nil) }
                        }
                }
                Spacer()
                Button("Cancel") { expanded = false }
                Button("Save") { save(draft.trimmingCharacters(in: .whitespacesAndNewlines)) }
                    .disabled(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || draft == saved)
            }.buttonStyle(.borderless)
            if failed { Text("Couldn't save this change. Try again.").foregroundStyle(.red) }
        } label: {
            LabeledContent {
                if saved == nil { Text("Missing API key").foregroundStyle(.orange) }
                else if dedicated { Text("Saved") }
                else { Text("AI Models") }
            } label: {
                Label("API Key", systemImage: "key.fill")
            }
        }
        .onAppear { refresh() }
        .onChange(of: expanded) { _, open in
            reveal = false
            failed = false
            draft = open ? saved ?? "" : ""
        }
    }

    private func refresh() {
        dedicated = SpeechSettings.dedicatedAPIKey(for: provider) != nil
        saved = SpeechSettings.apiKey(for: provider)
    }

    private func save(_ value: String?) {
        guard SpeechSettings.setAPIKey(value, for: provider) else { failed = true; return }
        refresh()
        expanded = false
    }
}
