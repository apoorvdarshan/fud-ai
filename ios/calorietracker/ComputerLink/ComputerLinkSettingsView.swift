import Network
import SwiftUI

/// Settings → Connect to Computer. A new computer can ask to connect only while this is open.
struct ComputerLinkSettingsView: View {
    static let guideURL = URL(string: "https://www.fud-ai.app/guides/connect-computer")!

    @State private var link = ComputerLink.shared
    @AppStorage(ComputerLinkStore.enabledKey) private var isEnabled = false
    @AppStorage(ComputerLinkStore.asksFirstKey) private var asksFirst = true
    @AppStorage(ComputerLinkStore.tailscaleKey) private var usesTailscale = false
    @AppStorage(ComputerLinkStore.laterKey) private var savesForLater = false
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @State private var pageID = UUID()
    @State private var wifiAddress: String?
    @State private var tailscaleAddress: String?

    var body: some View {
        List {
            Section {
                Toggle(isOn: Binding(get: { isEnabled }, set: { link.setEnabled($0) })) {
                    SettingsLabel(text("Connect to Computer"), systemImage: "laptopcomputer.and.iphone")
                }
                .tint(AppColors.calorie)
                .accessibilityIdentifier("settings.computerLink.enabled")
                if isEnabled { status }
            } footer: {
                text("Lets the AI on your computer, such as Claude Code or Codex, use Fud AI on this phone. It can read your diary, log, edit and delete, and change goals and settings. Both must be on the same Wi-Fi, with Fud AI open on screen. Nothing goes through our servers, but what your AI reads is sent to that AI's company.")
            }
            .listRowBackground(AppColors.appCard)

            if isEnabled {
                Section {
                    Toggle(isOn: Binding(get: { usesTailscale }, set: { link.setUsesTailscale($0) })) {
                        SettingsLabel(text("Also Use Tailscale"), systemImage: "network")
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.computerLink.tailscale")
                    if usesTailscale { tailscaleStatus }
                } footer: {
                    text("When Tailscale is on for this phone and your computer, they connect by themselves, even on different networks. Fud AI still has to be open on screen.")
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    Toggle(isOn: Binding(get: { savesForLater }, set: { link.setSavesForLater($0) })) {
                        SettingsLabel(text("Save for Later"), systemImage: "tray.and.arrow.down.fill")
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.computerLink.later")
                } footer: {
                    text("When your computer can't reach this phone, it keeps what you log and adds it once Fud AI is open again. The AI app has to be running on your computer then.")
                }
                .listRowBackground(AppColors.appCard)
            }

            Section {
                Link(destination: Self.guideURL) {
                    HStack {
                        SettingsLabel(text("Set Up Your Computer"), systemImage: "book.fill")
                            .foregroundStyle(Color.primary)
                        Spacer()
                        Image(systemName: "arrow.up.right")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.tertiary)
                            .accessibilityHidden(true)
                    }
                }
            }
            .listRowBackground(AppColors.appCard)

            if !link.computers.isEmpty {
                Section {
                    ForEach(link.computers) { computer in row(computer) }
                } header: {
                    text("Connected Computers")
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    Toggle(isOn: $asksFirst) {
                        SettingsLabel(text("Ask Before Deletes and Settings"), systemImage: "hand.raised.fill")
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.computerLink.asksFirst")
                } footer: {
                    text("Fud AI asks on this phone before a computer deletes something or changes your goals, profile or settings.")
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .settingsList()
        .navigationTitle(text("Connect to Computer"))
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            link.setPage(pageID, isOpen: true)
            findAddresses()
        }
        .onDisappear { link.setPage(pageID, isOpen: false) }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { findAddresses() }
        }
        .onChange(of: usesTailscale) { findAddresses() }
    }

    private func findAddresses() {
        wifiAddress = ComputerLinkAddress.wifi
        tailscaleAddress = ComputerLinkAddress.tailscale
    }

    /// The address as a person types it: the port only when it isn't the usual one.
    private func typed(_ address: String) -> String {
        guard case .ready(let port) = link.status, port != ComputerLink.preferredPort.rawValue else { return address }
        return "\(address):\(port)"
    }

    @ViewBuilder private var tailscaleStatus: some View {
        if let tailscaleAddress {
            text("This phone's Tailscale address: \(typed(tailscaleAddress))")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .textSelection(.enabled)
        } else {
            SettingsNotice(text: text("Turn on Tailscale on this phone."))
        }
    }

    @ViewBuilder private var status: some View {
        switch link.status {
        case .off, .starting:
            ProgressView()
        case .notAllowed:
            SettingsNotice(text: text("Local Network access is off for Fud AI. Turn it on in the Settings app."))
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
            }
        case .failed:
            SettingsNotice(text: text("This couldn't start. Turn it off and on again."))
        case .ready:
            if let address = wifiAddress ?? (usesTailscale ? tailscaleAddress : nil) {
                VStack(alignment: .leading, spacing: 6) {
                    text("Keep this page open and tell the AI on your computer: “Connect to Fud AI on my phone.”")
                    text("If it can't find this phone, give it this address: \(typed(address))")
                        .foregroundStyle(.secondary)
                        .textSelection(.enabled)
                }
                .font(.subheadline)
                .accessibilityIdentifier("settings.computerLink.ready")
            } else {
                SettingsNotice(text: text("Join the Wi-Fi your computer uses."))
            }
        }
    }

    private func row(_ computer: LinkedComputer) -> some View {
        HStack {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: computer.name)
                    Group {
                        if link.connectedIDs.contains(computer.id) {
                            text("Connected now").foregroundStyle(AppColors.calorie)
                        } else {
                            text("Last used \(computer.lastUsed.formatted(date: .abbreviated, time: .shortened))").foregroundStyle(.secondary)
                        }
                    }
                    .font(.footnote)
                }
            } icon: {
                Image(systemName: "laptopcomputer").foregroundStyle(AppColors.calorie)
            }
            Spacer()
            Button("Remove", role: .destructive) { link.remove(computer) }
                .buttonStyle(SettingsPillButtonStyle())
                .accessibilityLabel(text("Remove \(computer.name)"))
        }
    }

    private func text(_ key: LocalizedStringKey) -> Text { Text(key, tableName: "ComputerLink") }
}
