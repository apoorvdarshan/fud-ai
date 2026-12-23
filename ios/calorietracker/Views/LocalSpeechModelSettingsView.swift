import SwiftUI

struct LocalSpeechModelSettingsView: View {
    let manager: LocalSpeechModelManager
    let onAvailabilityChange: () -> Void
    @State private var confirmDelete = false

    private var model: LocalSpeechModel { manager.model }
    private var size: String { ByteCountFormatter.string(fromByteCount: model.downloadBytes, countStyle: .file) }

    var body: some View {
        OnDeviceModelRow(
            name: model.name,
            systemImage: "waveform.badge.mic",
            status: status,
            statusImage: manager.isInstalled ? "checkmark.circle.fill" : nil,
            statusColor: manager.isInstalled ? .green : .secondary,
            details: details,
            error: manager.errorMessage,
            progress: manager.progress,
            progressLabel: String(localized: "Model download progress")
        ) {
            if manager.progress != nil {
                Button("Cancel", role: .cancel) { manager.cancel() }
            } else if !manager.isInstalled {
                Button("Download") { Task { await manager.download() } }
                    .disabled(!model.isEligible())
            }
            if manager.hasFiles, manager.progress == nil {
                Button("Delete", role: .destructive) { confirmDelete = true }
            }
        } links: {
            Link(model.licenseName, destination: model.licenseURL)
            Link("Model source", destination: model.source)
        }
        .onAppear { manager.refresh() }
        .onChange(of: manager.isInstalled) { _, _ in onAvailabilityChange() }
        .confirmationDialog("Delete Model?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete Model", role: .destructive) {
                manager.delete()
                if !manager.isInstalled {
                    SpeechSettings.replaceDeletedLocalSelections(model == .parakeetV3 ? .parakeetV3 : .qwen3ASR)
                    onAvailabilityChange()
                }
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    private var status: String {
        if manager.isInstalled { return LocalModelStrings.text("common.ready", defaultValue: "Ready") }
        if let progress = manager.progress { return "\(Int(progress * 100))%" }
        return LocalModelStrings.text("common.notDownloaded", defaultValue: "Not downloaded")
    }

    private var details: [String] {
        let about = model == .parakeetV3 ? SpeechProvider.parakeetV3.description : SpeechProvider.qwen3ASR.description
        return [about, manager.isInstalled
            ? String(localized: "Requires a \(model.minimumRAM) GB RAM device")
            : String(localized: "Requires a \(model.minimumRAM) GB RAM device · \(size) download")]
    }
}
