import SwiftUI
import UIKit

/// Text shared by the Bluetooth scale screens.
enum BluetoothScaleText {
    static let table = "BluetoothScale"

    /// A weight in the user's unit: "72.35 kg" or "159.5 lb".
    static func weight(kilograms: Double, unit: WeightUnit = .current) -> String {
        switch unit {
        case .kg:
            return kilograms.formatted(.number.precision(.fractionLength(1...2))) + " kg"
        case .lbs:
            return (kilograms * ScaleDecoder.poundsPerKilogram).formatted(.number.precision(.fractionLength(1))) + " lb"
        }
    }

    /// The brand a scale format is known by; scales that follow the Bluetooth
    /// standard have none, so they get a generic name.
    static func name(of family: ScaleFamily) -> String {
        family.brand ?? String(localized: "Standard Bluetooth scale", table: table)
    }

    /// One line per brand, without the repeats of families that share a brand.
    static var supportedNames: [String] {
        var seen = Set<String>()
        return ScaleFamily.allCases.map { name(of: $0) }.filter { seen.insert($0).inserted }
    }
}

/// The Bluetooth scale row in Settings › Health & Data.
struct BluetoothScaleSettingsSection: View {
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?

    var body: some View {
        if let manager {
            Section {
                NavigationLink {
                    BluetoothScaleSettingsView()
                } label: {
                    Label {
                        HStack {
                            Text("Bluetooth Scale", tableName: BluetoothScaleText.table)
                            Spacer()
                            summary(manager)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    } icon: {
                        Image(systemName: "scalemass.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .accessibilityIdentifier("settings.bluetoothScale")
            } footer: {
                Text("Step on your scale while Fud AI is open and your weight is logged for you.", tableName: BluetoothScaleText.table)
            }
            .listRowBackground(AppColors.appCard)
        }
    }

    @ViewBuilder
    private func summary(_ manager: BluetoothScaleManager) -> some View {
        if let scale = manager.pairedScale {
            if manager.isEnabled {
                Text(verbatim: BluetoothScaleText.name(of: scale.family))
            } else {
                Text("Off")
            }
        } else {
            Text("Set Up", tableName: BluetoothScaleText.table)
        }
    }
}

/// Settings › Health & Data › Bluetooth Scale: turn the feature on, choose the
/// scale, and see which scales can be read.
struct BluetoothScaleSettingsView: View {
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?
    @Environment(\.openURL) private var openURL
    @State private var showsCopied = false

    private let table = BluetoothScaleText.table

    var body: some View {
        Form {
            if let manager {
                enableSection(manager)
                if manager.isEnabled {
                    scaleSection(manager)
                }
                supportedSection
                detailsSection(manager)
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .navigationTitle(Text("Bluetooth Scale", tableName: table))
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            manager?.endSearch()
        }
    }

    private func enableSection(_ manager: BluetoothScaleManager) -> some View {
        Section {
            Toggle(isOn: Binding(get: { manager.isEnabled }, set: { manager.setEnabled($0) })) {
                Label {
                    Text("Log Weight From My Scale", tableName: table)
                } icon: {
                    Image(systemName: "scalemass.fill")
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("bluetoothScale.enabled")
        } footer: {
            Text("Works while Fud AI is open. Fud AI only listens to your scale. It never changes the scale's settings or affects its own app.", tableName: table)
        }
        .listRowBackground(AppColors.appCard)
    }

    @ViewBuilder
    private func scaleSection(_ manager: BluetoothScaleManager) -> some View {
        Section {
            if let scale = manager.pairedScale {
                pairedRow(scale, manager)
                Button(role: .destructive) {
                    manager.forgetScale()
                } label: {
                    Text("Forget This Scale", tableName: table)
                }
                .accessibilityIdentifier("bluetoothScale.forget")
            } else if manager.isSearching {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Looking for scales…", tableName: table)
                        .foregroundStyle(.secondary)
                }
                problemRow(manager)
                ForEach(manager.candidates.sorted { $0.signal > $1.signal }) { candidate in
                    candidateRow(candidate, manager)
                }
                Button {
                    manager.endSearch()
                } label: {
                    Text("Stop Searching", tableName: table)
                }
            } else {
                Button {
                    manager.beginSearch()
                } label: {
                    Text("Find My Scale", tableName: table)
                        .font(.system(.body, design: .rounded, weight: .semibold))
                }
                .accessibilityIdentifier("bluetoothScale.find")
                problemRow(manager)
            }
        } header: {
            Text("My Scale", tableName: table)
        } footer: {
            if manager.pairedScale == nil, manager.isSearching {
                if manager.candidates.isEmpty {
                    Text("Step on your scale to wake it up.", tableName: table)
                } else {
                    Text("Pick the one showing the same weight as your scale's display.", tableName: table)
                }
            }
        }
        .listRowBackground(AppColors.appCard)
    }

    private func pairedRow(_ scale: BluetoothScaleManager.PairedScale, _ manager: BluetoothScaleManager) -> some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: BluetoothScaleText.name(of: scale.family))
                    .font(.system(.body, design: .rounded, weight: .medium))
                if !scale.name.isEmpty {
                    Text(verbatim: scale.name)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if !problemText(manager).isEmpty {
                    problemRow(manager)
                } else {
                    Text("Ready. Step on your scale.", tableName: table)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            if let weightKg = manager.liveWeightKg {
                Text(verbatim: BluetoothScaleText.weight(kilograms: weightKg))
                    .font(.system(.title3, design: .rounded, weight: .semibold))
                    .monospacedDigit()
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func candidateRow(_ candidate: BluetoothScaleManager.Candidate, _ manager: BluetoothScaleManager) -> some View {
        Button {
            AppHaptics.selection()
            manager.pair(candidate)
        } label: {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: BluetoothScaleText.name(of: candidate.family))
                        .font(.system(.body, design: .rounded, weight: .medium))
                        .foregroundStyle(Color.primary)
                    if !candidate.name.isEmpty {
                        Text(verbatim: candidate.name)
                            .font(.caption)
                            .foregroundStyle(Color.secondary)
                    }
                    if candidate.weightKg == nil {
                        Text("Tap to use this scale", tableName: table)
                            .font(.caption)
                            .foregroundStyle(Color.secondary)
                    }
                }
                Spacer(minLength: 0)
                if let weightKg = candidate.weightKg {
                    Text(verbatim: BluetoothScaleText.weight(kilograms: weightKg))
                        .font(.system(.title3, design: .rounded, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(AppColors.calorie)
                }
            }
        }
        .accessibilityIdentifier("bluetoothScale.candidate")
    }

    /// Why the scale cannot be heard right now, with the way out where there is one.
    @ViewBuilder
    private func problemRow(_ manager: BluetoothScaleManager) -> some View {
        let text = problemText(manager)
        if !text.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: text)
                    .font(.caption)
                    .foregroundStyle(.orange)
                if manager.availability == .unauthorized {
                    Button {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            openURL(url)
                        }
                    } label: {
                        Text("Open Settings")
                            .font(.caption.weight(.semibold))
                    }
                    .buttonStyle(.borderless)
                }
            }
        }
    }

    private func problemText(_ manager: BluetoothScaleManager) -> String {
        switch manager.availability {
        case .poweredOff:
            return String(localized: "Bluetooth is off. Turn it on to read your scale.", table: table)
        case .unauthorized:
            return String(localized: "Fud AI needs Bluetooth access to read your scale.", table: table)
        case .unsupported:
            return String(localized: "Bluetooth scales can't be used on this device.", table: table)
        case .unknown, .ready:
            return ""
        }
    }

    private var supportedSection: some View {
        Section {
            ForEach(BluetoothScaleText.supportedNames, id: \.self) { name in
                Text(verbatim: name)
            }
        } header: {
            Text("Supported Scales", tableName: table)
        } footer: {
            Text("Scales that work only over Wi-Fi, or that encrypt their readings, can't be read. Only weight is read, not body fat.", tableName: table)
        }
        .listRowBackground(AppColors.appCard)
    }

    private func detailsSection(_ manager: BluetoothScaleManager) -> some View {
        Section {
            Button {
                UIPasteboard.general.string = manager.searchDetails()
                AppHaptics.selection()
                showsCopied = true
                Task {
                    try? await Task.sleep(for: .seconds(2))
                    showsCopied = false
                }
            } label: {
                HStack {
                    Text("Copy Search Details", tableName: table)
                    Spacer()
                    if showsCopied {
                        Text("Copied", tableName: table)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .accessibilityIdentifier("bluetoothScale.copyDetails")
        } header: {
            Text("Scale Not Listed?", tableName: table)
        } footer: {
            Text("Search while standing on your scale, then copy the details and send them to us so we can add it. They include the names of Bluetooth devices near you.", tableName: table)
        }
        .listRowBackground(AppColors.appCard)
    }
}

/// The card that slides in at the top after a weigh-in: "Logged … Undo", or a
/// question when the reading is far from the last known weight.
struct ScaleNoticeBanner: View {
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?

    private let table = BluetoothScaleText.table

    var body: some View {
        VStack {
            if let manager, let notice = manager.notice {
                card(notice, manager)
                    .padding(14)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
                    .frame(maxWidth: 520)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .accessibilityElement(children: .contain)
                    .accessibilityIdentifier("bluetoothScale.notice")
            }
        }
        .animation(.spring(duration: 0.35), value: manager?.notice)
        .onChange(of: manager?.notice) { _, notice in
            guard let notice else { return }
            AccessibilityNotification.Announcement(message(for: notice)).post()
        }
    }

    private func message(for notice: BluetoothScaleManager.Notice) -> String {
        switch notice {
        case .logged(_, let weightKg):
            return String(localized: "Logged \(BluetoothScaleText.weight(kilograms: weightKg)) from your scale", table: table)
        case .needsConfirmation(let weightKg):
            return String(localized: "Your scale read \(BluetoothScaleText.weight(kilograms: weightKg)). Log it?", table: table)
        }
    }

    @ViewBuilder
    private func card(_ notice: BluetoothScaleManager.Notice, _ manager: BluetoothScaleManager) -> some View {
        switch notice {
        case .logged:
            HStack(spacing: 10) {
                Image(systemName: "checkmark.circle.fill")
                    .foregroundStyle(AppColors.calorie)
                    .accessibilityHidden(true)
                Text(verbatim: message(for: notice))
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .lineLimit(2)
                Spacer(minLength: 0)
                capsuleButton(Text("Undo"), identifier: "bluetoothScale.notice.undo") {
                    manager.undoLoggedReading()
                }
            }
        case .needsConfirmation:
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    Image(systemName: "scalemass.fill")
                        .foregroundStyle(AppColors.calorie)
                        .accessibilityHidden(true)
                    Text(verbatim: message(for: notice))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .lineLimit(3)
                    Spacer(minLength: 0)
                }
                HStack(spacing: 10) {
                    Spacer(minLength: 0)
                    capsuleButton(Text("Ignore", tableName: table), identifier: "bluetoothScale.notice.ignore") {
                        manager.dismissNotice()
                    }
                    capsuleButton(Text("Log"), identifier: "bluetoothScale.notice.log", prominent: true) {
                        manager.confirmPendingReading()
                    }
                }
            }
        }
    }

    private func capsuleButton(_ title: Text, identifier: String, prominent: Bool = false, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            title
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(prominent ? Color.white : Color.primary)
                .padding(.horizontal, 14)
                .frame(minHeight: 34)
                .background(prominent ? AnyShapeStyle(AppColors.calorie) : AnyShapeStyle(.secondary.opacity(0.15)), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}
