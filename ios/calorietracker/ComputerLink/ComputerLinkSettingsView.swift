import Network
import SwiftUI

/// Settings → Connect to Computer. A new computer can ask to connect only while this is open.
struct ComputerLinkSettingsView: View {
    static let guideURL = URL(string: "https://www.fud-ai.app/guides/connect-computer")!

    @State private var link = ComputerLink.shared
    @AppStorage(ComputerLinkStore.enabledKey) private var isEnabled = false
    @AppStorage(ComputerLinkStore.asksFirstKey) private var asksFirst = true
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @State private var address: String?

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
            link.isPageOpen = true
            address = ComputerLink.wifiAddress()
        }
        .onDisappear { link.isPageOpen = false }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { address = ComputerLink.wifiAddress() }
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
        case .ready(let port):
            if let address {
                VStack(alignment: .leading, spacing: 6) {
                    text("Keep this page open and tell the AI on your computer: “Connect to Fud AI on my phone.”")
                    text("If it can't find this phone, give it this address: \(port == ComputerLink.preferredPort.rawValue ? address : "\(address):\(port)")")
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
