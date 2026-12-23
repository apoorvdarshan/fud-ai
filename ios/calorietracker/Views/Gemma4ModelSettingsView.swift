import SwiftUI

struct Gemma4ModelSettingsView: View {
    let onAvailabilityChange: () -> Void

    let modelManager: Gemma4LocalModelManager
    @State private var showDeleteConfirmation = false

    init(
        modelManager: Gemma4LocalModelManager = .shared,
        onAvailabilityChange: @escaping () -> Void
    ) {
        self.modelManager = modelManager
        self.onAvailabilityChange = onAvailabilityChange
    }

    var body: some View {
        OnDeviceModelRow(
            name: modelManager.variant.name,
            systemImage: "cpu",
            status: statusLabel,
            statusImage: statusImage,
            statusColor: statusColor,
            details: details,
            error: failure,
            progress: modelManager.downloadProgress,
            progressLabel: localized("gemma.downloadProgress", "Gemma 4 download progress")
        ) {
            if isDownloading {
                Button(localized("common.cancel", "Cancel"), role: .cancel) {
                    modelManager.cancelDownload()
                }
            } else if modelManager.state != .ready {
                Button(downloadButtonTitle) {
                    Task {
                        if modelManager.isDownloaded {
                            await modelManager.prepare()
                        } else {
                            await modelManager.download()
                        }
                    }
                }
                .disabled(!modelManager.isEligible || modelManager.state.isBusy)
            }
            if modelManager.hasStoredData {
                Button(localized("common.delete", "Delete"), role: .destructive) {
                    showDeleteConfirmation = true
                }
                .disabled(modelManager.state.isBusy)
            }
            if modelManager.state == .verifying {
                ProgressView()
                    .tint(AppColors.calorie)
                    .accessibilityLabel(localized("gemma.verifyingDownload", "Verifying Gemma 4 download"))
            }
        } links: {
            Link("Apache 2.0", destination: Gemma4LocalModelManager.licenseURL)
            Link(localized("gemma.modelSource", "Model source"), destination: modelManager.variant.sourceURL)
                .accessibilityIdentifier(modelManager.variant == .e2b
                    ? "settings.localModel.gemma.source" : "settings.localModel.gemmaE4B.source")
        }
        .onAppear { modelManager.refresh() }
        .onChange(of: modelManager.isSelectable) { _, _ in
            onAvailabilityChange()
        }
        .confirmationDialog(
            localized("gemma.deleteTitle", "Delete Gemma 4?"),
            isPresented: $showDeleteConfirmation,
            titleVisibility: .visible
        ) {
            Button(localized("common.deleteModel", "Delete Model"), role: .destructive) {
                deleteModel()
            }
            Button(localized("common.cancel", "Cancel"), role: .cancel) { }
        } message: {
            Text(localized(
                "gemma.deleteMessage",
                "The downloaded model and its compiled cache will be removed from this iPhone. You can download it again later."
            ))
        }
    }

    private var details: [String] {
        let requirement = modelManager.isEligible && modelManager.variant == .e4b
            ? String(localized: "Requires a 12 GB RAM device") : nil
        return [failure == nil ? statusDescription : nil, requirement].compactMap { $0 }
    }

    private var failure: String? {
        guard modelManager.isEligible, case .failed(let message) = modelManager.state else { return nil }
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
        guard modelManager.isEligible else {
            if modelManager.variant == .e4b { return String(localized: "Requires a 12 GB RAM device") }
            return localized("gemma.requires8GB", "Requires an 8 GB RAM device")
        }
        switch modelManager.state {
        case .notDownloaded:
            return localized("common.notDownloaded", "Not downloaded")
        case .downloaded:
            return localized("common.downloaded", "Downloaded")
        case .downloading(let progress):
            return "\(Int(progress * 100))%"
        case .verifying:
            return localized("common.verifying", "Verifying")
        case .preparing:
            return localized("common.preparing", "Preparing")
        case .ready:
            return localized("common.ready", "Ready")
        case .generating:
            return localized("common.inUse", "In use")
        case .failed:
            return localized("common.needsAttention", "Needs attention")
        }
    }

    private var statusColor: Color {
        guard modelManager.isEligible else { return .secondary }
        switch modelManager.state {
        case .downloaded, .ready:
            return .green
        case .failed:
            return .red
        case .notDownloaded, .downloading, .verifying, .preparing, .generating:
            return .secondary
        }
    }

    private var statusDescription: String {
        guard modelManager.isEligible else {
            if modelManager.variant == .e4b {
                return String(localized: "3.66 GB download. This offline image and text model requires a device with at least 12 GB of RAM.")
            }
            return localized(
                "gemma.unsupportedDescription",
                "This on-device image and text model is available on iPhones with at least 8 GB of physical memory."
            )
        }

        switch modelManager.state {
        case .notDownloaded:
            if modelManager.variant == .e4b {
                return String(localized: "3.66 GB download. Installing it needs another 1 GB of free space.")
            }
            return localized(
                "gemma.downloadDescription",
                "2.59 GB download. Installing it needs another 1 GB of free space."
            )
        case .downloaded:
            if let size = modelManager.installedSizeDescription {
                return LocalModelStrings.format(
                    "gemma.storedWithSize",
                    defaultValue: "Verified and stored locally (%@). Tap Prepare now, or it will load on first use.",
                    size
                )
            }
            return localized(
                "gemma.stored",
                "Verified and stored locally. Tap Prepare now, or it will load on first use."
            )
        case .downloading:
            return localized(
                "gemma.downloading",
                "Downloading the pinned Gemma 4 model… Keep Fud AI open until it finishes."
            )
        case .verifying:
            return localized(
                "gemma.checking",
                "Checking the exact file size and SHA-256 before installation…"
            )
        case .preparing:
            return localized(
                "gemma.compiling",
                "Compiling and loading the LiteRT-LM Metal runtime…"
            )
        case .ready:
            return localized(
                "gemma.readyDescription",
                "Ready for private, offline food images and text."
            )
        case .generating:
            return localized("gemma.generating", "Generating locally on this iPhone…")
        case .failed(let message):
            return message
        }
    }

    private var downloadButtonTitle: String {
        modelManager.isDownloaded
            ? localized("common.prepare", "Prepare")
            : localized("common.download", "Download")
    }

    private var isDownloading: Bool {
        if case .downloading = modelManager.state { return true }
        return false
    }

    private func deleteModel() {
        do {
            try modelManager.delete()
            AIProviderSettings.replaceDeletedLocalGemmaSelections(
                provider: modelManager.variant == .e4b ? .gemma4E4BLocal : .gemma4Local
            )
            onAvailabilityChange()
        } catch {
            modelManager.refresh()
        }
    }

    private func localized(_ key: String, _ defaultValue: String) -> String {
        LocalModelStrings.text(key, defaultValue: defaultValue)
    }
}
