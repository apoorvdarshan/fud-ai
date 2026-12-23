import SwiftUI

struct WhisperBaseModelSettingsView: View {
    @Binding var selectedProvider: SpeechProvider
    let onAvailabilityChange: () -> Void

    @State private var modelManager = WhisperBaseModelManager.shared
    @State private var showDeleteConfirmation = false

    init(
        selectedProvider: Binding<SpeechProvider>,
        onAvailabilityChange: @escaping () -> Void = { }
    ) {
        self._selectedProvider = selectedProvider
        self.onAvailabilityChange = onAvailabilityChange
    }

    var body: some View {
        OnDeviceModelRow(
            name: localized("whisper.name", "Whisper Base"),
            systemImage: "waveform.badge.mic",
            status: statusLabel,
            statusImage: statusImage,
            statusColor: statusColor,
            details: failure == nil ? [statusDescription] : [],
            error: failure,
            progress: modelManager.downloadProgress,
            progressLabel: localized("whisper.downloadProgress", "Whisper Base download progress")
        ) {
            if isDownloading {
                Button(localized("common.cancel", "Cancel"), role: .cancel) {
                    modelManager.cancelDownload()
                }
            } else if !modelManager.isDownloaded {
                Button(localized("common.download", "Download")) {
                    Task { await modelManager.download() }
                }
                .disabled(modelManager.state.isBusy)
            }
            if modelManager.hasStoredData {
                Button(localized("common.delete", "Delete"), role: .destructive) {
                    showDeleteConfirmation = true
                }
                .disabled(modelManager.state.isBusy)
            }
        } links: {
            attributionLinks
        }
        .onAppear { modelManager.refresh() }
        .onChange(of: modelManager.isDownloaded) { _, _ in
            onAvailabilityChange()
        }
        .confirmationDialog(
            localized("whisper.deleteTitle", "Delete Whisper Base?"),
            isPresented: $showDeleteConfirmation,
            titleVisibility: .visible
        ) {
            Button(localized("common.deleteModel", "Delete Model"), role: .destructive) {
                deleteModel()
            }
            Button(localized("common.cancel", "Cancel"), role: .cancel) { }
        } message: {
            Text(localized(
                "whisper.deleteMessage",
                "The downloaded model will be removed from this iPhone. You can download it again later."
            ))
        }
    }

    private var failure: String? {
        guard case .failed(let message) = modelManager.state else { return nil }
        return message
    }

    private var statusImage: String? {
        switch statusColor {
        case .green: "checkmark.circle.fill"
        case .red: "exclamationmark.circle.fill"
        default: nil
        }
    }

    private var statusLabel: String {
        switch modelManager.state {
        case .notDownloaded:
            localized("common.notDownloaded", "Not downloaded")
        case .downloaded:
            localized("common.downloaded", "Downloaded")
        case .downloading(let progress):
            "\(Int(progress * 100))%"
        case .preparing:
            localized("common.preparing", "Preparing")
        case .ready:
            localized("common.ready", "Ready")
        case .transcribing:
            localized("common.inUse", "In use")
        case .failed:
            localized("common.needsAttention", "Needs attention")
        }
    }

    private var statusColor: Color {
        switch modelManager.state {
        case .downloaded, .ready:
            .green
        case .failed:
            .red
        case .notDownloaded, .downloading, .preparing, .transcribing:
            .secondary
        }
    }

    private var statusDescription: String {
        switch modelManager.state {
        case .notDownloaded:
            localized("whisper.about", "About 147 MB. Runs fully on-device after download.")
        case .downloaded, .ready:
            if let size = modelManager.installedSizeDescription {
                LocalModelStrings.format(
                    "whisper.storedWithSize",
                    defaultValue: "Stored locally (%@). No audio leaves this iPhone.",
                    size
                )
            } else {
                localized("whisper.stored", "Stored locally. No audio leaves this iPhone.")
            }
        case .downloading:
            localized("whisper.downloading", "Downloading the multilingual Core ML model…")
        case .preparing:
            localized("whisper.optimizing", "Optimizing the model for this iPhone…")
        case .transcribing:
            localized("whisper.transcribing", "Transcribing locally…")
        case .failed(let message):
            message
        }
    }

    private var isDownloading: Bool {
        if case .downloading = modelManager.state { return true }
        return false
    }

    @ViewBuilder
    private var attributionLinks: some View {
        FlashAdaptiveStack(spacing: 16) {
            Link(localized("gemma.modelSource", "Model Source"), destination: WhisperBaseModelManager.modelSourceURL)
                .accessibilityIdentifier("settings.localModel.whisper.source")
            Link("Whisper Base · MIT", destination: WhisperBaseModelManager.modelLicenseURL)
        }
        Link("WhisperKit 1.1.0 · MIT", destination: WhisperBaseModelManager.whisperKitLicenseURL)
    }

    private func deleteModel() {
        do {
            try modelManager.delete()
            SpeechSettings.replaceDeletedWhisperSelections()
            if selectedProvider == .whisperBase {
                selectedProvider = .nativeIOS
                SpeechSettings.selectedProvider = .nativeIOS
            }
            onAvailabilityChange()
        } catch {
            modelManager.refresh()
        }
    }

    private func localized(_ key: String, _ defaultValue: String) -> String {
        LocalModelStrings.text(key, defaultValue: defaultValue)
    }
}
