import SwiftUI
import UniformTypeIdentifiers

/// Settings → Connect to ChatGPT.
struct ChatGPTLinkSettingsView: View {
    private static let chatGPT = URL(string: "https://chatgpt.com")!

    @State private var link = ChatGPTLink.shared
    @State private var showsCopied = false
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @AppStorage(WaterSettings.unitKey) private var waterUnit = WaterUnit.defaultUnit
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        List {
            if let record = link.record {
                if record.connected { connected(record) } else { notConnected }
                Section {
                    Button(role: .destructive) {
                        Task { await link.turnOff() }
                    } label: {
                        text("Turn Off and Delete the Copy").foregroundStyle(.red)
                    }
                    .accessibilityIdentifier("settings.chatGPTLink.turnOff")
                }
                .listRowBackground(AppColors.appCard)
            } else {
                off
            }
        }
        .settingsList()
        .navigationTitle(text("Connect to ChatGPT"))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: Watch(isActive: scenePhase == .active, isOn: link.isOn, code: link.code)) {
            if scenePhase == .active { await link.watch() }
        }
    }

    /// What starts the wait for ChatGPT again.
    private struct Watch: Equatable {
        let isActive: Bool, isOn: Bool
        let code: ChatGPTLinkClient.Code?
    }

    // MARK: - Off

    @ViewBuilder private var off: some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                text("Ask ChatGPT about your diary, and let it add or change food. Works in ChatGPT on your phone and computer.")
                text("To make this work, Fud AI keeps an encrypted copy of your last 90 days of food, water and goals on its server. Photos, notes, weight and workouts are never copied.")
                    .foregroundStyle(.secondary)
                text("What ChatGPT reads goes to OpenAI. Turn this off any time and the copy is deleted.")
                    .foregroundStyle(.secondary)
            }
            .font(.system(.subheadline, design: .rounded))
            .fixedSize(horizontal: false, vertical: true)
            .padding(.vertical, 4)
        }
        .listRowBackground(AppColors.appCard)

        Section {
            Button {
                Task { await link.turnOn() }
            } label: {
                if link.isBusy { ProgressView().tint(AppColors.onCalorie) } else { Text("Turn On") }
            }
            .buttonStyle(AppPrimaryButtonStyle(isBusy: link.isBusy))
            .disabled(link.isBusy)
            .accessibilityLabel(Text("Turn On"))
            .accessibilityIdentifier("settings.chatGPTLink.turnOn")
            .listRowInsets(EdgeInsets())
            if link.couldNotConnect { problem }
        }
        .listRowBackground(Color.clear)
    }

    // MARK: - On, not connected

    @ViewBuilder private var notConnected: some View {
        Section {
            step(1, text("In ChatGPT, open Plugins and choose Fud AI."))
            Link(destination: Self.chatGPT) { text("Open ChatGPT").foregroundStyle(AppColors.calorie) }
                .accessibilityIdentifier("settings.chatGPTLink.open")
        }
        .listRowBackground(AppColors.appCard)

        Section {
            step(2, text("Tap Connect and type this code."))
            if let code = link.code {
                VStack(spacing: 6) {
                    Text(verbatim: Self.shown(code.code))
                        .font(.system(.largeTitle, design: .monospaced, weight: .semibold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.5)
                        .speechSpellsOutCharacters()
                        .environment(\.layoutDirection, .leftToRight)
                        .accessibilityIdentifier("settings.chatGPTLink.code")
                    if let expires = code.expires {
                        text("Code works until \(expires.formatted(date: .omitted, time: .shortened))")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .listRowSeparator(.hidden)
            } else if link.isBusy {
                ProgressView().frame(maxWidth: .infinity)
            }
            if link.couldNotConnect { problem }
            FlashAdaptiveStack {
                if let code = link.code {
                    Button { copy(code) } label: { showsCopied ? text("Copied") : text("Copy Code") }
                        .accessibilityIdentifier("settings.chatGPTLink.copy")
                }
                Button { Task { await link.newCode() } } label: { text("New Code") }
                    .disabled(link.isBusy)
                    .accessibilityIdentifier("settings.chatGPTLink.newCode")
            }
            .buttonStyle(SettingsPillButtonStyle())
            .listRowSeparator(.hidden)
            SettingsNotice(text: text("Only type this code on the Fud AI page that ChatGPT opens."))
        }
        .listRowBackground(AppColors.appCard)
    }

    private func step(_ number: Int, _ title: Text) -> some View {
        Label { title } icon: { Image(systemName: "\(number).circle.fill").foregroundStyle(AppColors.calorie) }
            .labelStyle(SettingsLabelStyle())
    }

    private var problem: some View { SettingsNotice(text: Text("Check your connection and try again.")) }

    /// K7MP4QXR is easier to read as K7MP 4QXR.
    static func shown(_ code: String) -> String {
        code.count == 8 ? "\(code.prefix(4)) \(code.suffix(4))" : code
    }

    private func copy(_ code: ChatGPTLinkClient.Code) {
        // It lets someone read the diary, so it stays on this phone and goes when it stops working.
        UIPasteboard.general.setItems(
            [[UTType.utf8PlainText.identifier: Self.shown(code.code)]],
            options: [.expirationDate: code.expires ?? Date.now.addingTimeInterval(600)]
        )
        AppHaptics.selection()
        showsCopied = true
        Task {
            try? await Task.sleep(for: .seconds(2))
            showsCopied = false
        }
    }

    // MARK: - Connected

    @ViewBuilder private func connected(_ record: ChatGPTLinkRecord) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 2) {
                SettingsLabel(Text("Connected"), systemImage: "checkmark.circle.fill")
                    .accessibilityIdentifier("settings.chatGPTLink.connected")
                if let lastUsed = record.lastUsed {
                    text("Last used by ChatGPT: \(lastUsed.formatted(date: .abbreviated, time: .shortened))").settingsDetail()
                }
            }
        }
        .listRowBackground(AppColors.appCard)

        Section {
            Toggle(isOn: Binding(get: { record.writes }, set: { link.setWrites($0) })) {
                SettingsLabel(text("Let ChatGPT Make Changes"), systemImage: "square.and.pencil")
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("settings.chatGPTLink.writes")
        }
        .listRowBackground(AppColors.appCard)

        Section {
            ForEach(record.changes) { row($0) }
        } header: {
            text("Changes by ChatGPT")
        } footer: {
            text("Changes from ChatGPT appear here when Fud AI is open.")
        }
        .listRowBackground(AppColors.appCard)
    }

    private func row(_ change: ChatGPTLinkChange) -> some View {
        let (name, icon, amount) = switch change.kind {
        case .water: (Text("Water"), "drop.fill", waterUnit.formatted(milliliters: change.amount))
        case .logged: (Text(verbatim: change.name), "plus.circle.fill", energyUnit.format(kcal: change.amount))
        case .updated: (Text(verbatim: change.name), "pencil.circle.fill", energyUnit.format(kcal: change.amount))
        case .deleted: (Text(verbatim: change.name), "trash.circle.fill", energyUnit.format(kcal: change.amount))
        }
        let done = switch change.kind {
        case .logged, .water: String(localized: "Added", table: "ChatGPTLink")
        case .updated: String(localized: "Changed", table: "ChatGPTLink")
        case .deleted: String(localized: "Deleted", table: "ChatGPTLink")
        }
        let date = change.date.formatted(date: .abbreviated, time: .shortened)
        return VStack(alignment: .leading, spacing: 2) {
            SettingsLabel(name, systemImage: icon)
            Text(verbatim: "\(done) · \(amount) · \(date)").settingsDetail()
        }
        .accessibilityElement(children: .combine)
    }

    private func text(_ key: LocalizedStringKey) -> Text { Text(key, tableName: "ChatGPTLink") }
}
