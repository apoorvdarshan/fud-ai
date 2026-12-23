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

    /// Why the scale cannot be heard right now; empty when nothing is in the way.
    static func problem(for availability: BluetoothScaleManager.Availability) -> String {
        switch availability {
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

    /// Where the feature is turned on, in the words the app itself shows:
    /// "Settings › Health & Data › Bluetooth Scale".
    static var settingsPath: String {
        [
            String(localized: "Settings"),
            String(localized: "Health & Data"),
            String(localized: "Bluetooth Scale", table: table),
        ].joined(separator: " › ")
    }
}

/// A weight as a big number with its unit small and grey beside it.
private struct ScaleWeight: View {
    let kilograms: Double?
    var size: CGFloat = 22
    @ScaledMetric(relativeTo: .title2) private var scale: CGFloat = 1

    var body: some View {
        let size = size * min(scale, 1.5)
        let parts = kilograms.map { BluetoothScaleText.weight(kilograms: $0).split(separator: " ") } ?? ["–"]
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            Text(verbatim: String(parts[0]))
                .font(.system(size: size, weight: .bold, design: .rounded))
                .monospacedDigit()
                .foregroundStyle(kilograms == nil ? Color.secondary : Color.primary)
                .contentTransition(.numericText())
            if parts.count > 1 {
                Text(verbatim: String(parts[1]))
                    .font(.system(size: max(size / 2, 13), weight: .semibold, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.6)
        .accessibilityElement(children: .combine)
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
                    SettingsValueRow(
                        title: String(localized: "Bluetooth Scale", table: BluetoothScaleText.table),
                        systemImage: "scalemass.fill", color: AppColors.body, value: summary(manager)
                    )
                }
                .accessibilityIdentifier("settings.bluetoothScale")
            } footer: {
                Text("Step on your scale while Fud AI is open and your weight is logged for you, with body fat where your scale measures it.", tableName: BluetoothScaleText.table)
            }
            .listRowBackground(AppColors.appCard)
        }
    }

    private func summary(_ manager: BluetoothScaleManager) -> String {
        guard let scale = manager.pairedScale else { return String(localized: "Set Up", table: BluetoothScaleText.table) }
        return manager.isEnabled ? BluetoothScaleText.name(of: scale.family) : String(localized: "Off")
    }
}

/// Settings › Health & Data › Bluetooth Scale: turn the feature on, choose the
/// scale, and see which scales can be read.
struct BluetoothScaleSettingsView: View {
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?
    @Environment(\.openURL) private var openURL
    @State private var showsCopied = false
    @ScaledMetric(relativeTo: .subheadline) private var nameWidth: CGFloat = 130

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
        .settingsList()
        .navigationTitle(Text("Bluetooth Scale", tableName: table))
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            manager?.endSearch()
        }
    }

    private func enableSection(_ manager: BluetoothScaleManager) -> some View {
        Section {
            Toggle(isOn: Binding(get: { manager.isEnabled }, set: { manager.setEnabled($0) })) {
                SettingsLabel(
                    Text("Log Weight From My Scale", tableName: table), systemImage: "scalemass.fill", color: AppColors.body
                )
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("bluetoothScale.enabled")
        } footer: {
            Text("Works while Fud AI is open. Fud AI only listens to your scale and never changes its settings.", tableName: table)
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
                HStack(spacing: 12) {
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
                        .foregroundStyle(AppColors.calorie)
                }
            } else {
                VStack(alignment: .leading, spacing: 12) {
                    Button {
                        manager.beginSearch()
                    } label: {
                        Text("Find My Scale", tableName: table)
                    }
                    .buttonStyle(AppPrimaryButtonStyle())
                    .accessibilityIdentifier("bluetoothScale.find")
                    problemRow(manager)
                }
                .padding(.vertical, 6)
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
        VStack(alignment: .leading, spacing: 8) {
            scaleRow(scale.family, name: scale.name, weightKg: manager.liveWeightKg)
            if BluetoothScaleText.problem(for: manager.availability).isEmpty {
                AppStatusTag(
                    text: String(localized: "Ready. Step on your scale.", table: table),
                    systemImage: "checkmark.circle.fill"
                )
            } else {
                problemRow(manager)
            }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    private func candidateRow(_ candidate: BluetoothScaleManager.Candidate, _ manager: BluetoothScaleManager) -> some View {
        Button {
            AppHaptics.selection()
            manager.pair(candidate)
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                scaleRow(candidate.family, name: candidate.name, weightKg: candidate.weightKg)
                if candidate.weightKg == nil {
                    Text("Tap to use this scale", tableName: table)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(Color.secondary)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("bluetoothScale.candidate")
    }

    private func scaleRow(_ family: ScaleFamily, name: String, weightKg: Double?) -> some View {
        AppRow(
            systemImage: "scalemass.fill", color: AppColors.body,
            title: BluetoothScaleText.name(of: family), subtitle: name.isEmpty ? nil : name
        ) {
            if let weightKg { ScaleWeight(kilograms: weightKg) }
        }
    }

    /// Why the scale cannot be heard right now, with the way out where there is one.
    @ViewBuilder
    private func problemRow(_ manager: BluetoothScaleManager) -> some View {
        let text = BluetoothScaleText.problem(for: manager.availability)
        if !text.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                SettingsNotice(text: Text(verbatim: text))
                if manager.availability == .unauthorized {
                    Button {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            openURL(url)
                        }
                    } label: {
                        Text("Open Settings")
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                            .foregroundStyle(AppColors.calorie)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.borderless)
                }
            }
        }
    }

    private var supportedSection: some View {
        Section {
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: nameWidth), spacing: 12, alignment: .topLeading)],
                alignment: .leading, spacing: 12
            ) {
                ForEach(BluetoothScaleText.supportedNames, id: \.self) { name in
                    Text(verbatim: name)
                        .font(.system(.subheadline, design: .rounded))
                }
            }
            .padding(.vertical, 6)
        } header: {
            Text("Supported Scales", tableName: table)
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                Text("Scales that work only over Wi-Fi, or that encrypt their readings, can't be read.", tableName: table)
                Text("Body fat is estimated from what the scale measures, where it sends that, and can differ from the scale's own app.", tableName: table)
            }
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
                        .foregroundStyle(AppColors.calorie)
                    Spacer()
                    if showsCopied {
                        AppStatusTag(text: String(localized: "Copied", table: table), systemImage: "checkmark")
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

/// "From Scale", beside Log Weight in Progress while the feature is on. The card
/// it sits in presents the weigh-in, not this button: turning the feature off in
/// there takes the button away, and the sheet must not go with it.
struct BluetoothScaleLogButton: View {
    let action: () -> Void
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?

    private let table = BluetoothScaleText.table

    var body: some View {
        if let manager, manager.isEnabled {
            Button(action: action) {
                // The words where there is room for them beside the other button,
                // the scale alone where there is not.
                ViewThatFits(in: .horizontal) {
                    Label {
                        Text("From Scale", tableName: table)
                    } icon: {
                        Image(systemName: "scalemass.fill")
                    }
                    Image(systemName: "scalemass.fill")
                }
                .font(.system(.subheadline, design: .rounded, weight: .medium))
                .foregroundStyle(AppColors.calorie)
            }
            .accessibilityLabel(Text("From Scale", tableName: table))
            .accessibilityIdentifier("progress.bluetoothScale")
        }
    }
}

/// "From Scale": the weigh-in itself. It says whether the scale is being heard,
/// shows the weight as it is read, and answers it ("Logged … Undo") right there,
/// because the app-wide card is behind the sheet.
struct BluetoothScaleWeighInSheet: View {
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    private let table = BluetoothScaleText.table

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: AppLayout.cardSpacing) {
                    if let manager {
                        VStack(spacing: 16) { content(manager) }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .appCard()
                        if let notice = manager.notice {
                            ScaleNoticeCard(notice: notice, manager: manager)
                                .appCard()
                                .accessibilityIdentifier("bluetoothScale.weighIn.notice")
                        }
                    }
                }
                .padding(.horizontal, AppLayout.sideMargin)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .background(AppColors.appBackground)
            .navigationTitle(Text("From Scale", tableName: table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    NavigationLink {
                        settings
                    } label: {
                        Image(systemName: "gearshape")
                    }
                    .accessibilityLabel(Text("Bluetooth Scale", tableName: table))
                    .accessibilityIdentifier("bluetoothScale.weighIn.settings")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .accessibilityIdentifier("bluetoothScale.weighIn.done")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// The settings, pushed inside this sheet. A scale chosen there can report a
    /// weight while that page covers the weigh-in and its card, so the page
    /// shows the card too.
    private var settings: some View {
        BluetoothScaleSettingsView()
            .overlay(alignment: .top) {
                ScaleNoticeBanner(announces: false)
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
    }

    @ViewBuilder
    private func content(_ manager: BluetoothScaleManager) -> some View {
        let problem = BluetoothScaleText.problem(for: manager.availability)
        AppIconTile("scalemass.fill", color: AppColors.body, size: 56)

        if !manager.isEnabled || manager.pairedScale == nil {
            // Nothing to listen to yet: the way to choose a scale.
            hint("Step on your scale while Fud AI is open and your weight is logged for you, with body fat where your scale measures it.")
            NavigationLink {
                settings
            } label: {
                Text(manager.isEnabled ? "Find My Scale" : "Set Up", tableName: table)
            }
            .buttonStyle(AppPrimaryButtonStyle())
            .accessibilityIdentifier("bluetoothScale.weighIn.setUp")
        } else if !problem.isEmpty {
            SettingsNotice(text: Text(verbatim: problem))
            if manager.availability == .unauthorized {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                } label: {
                    Text("Open Settings")
                }
                .buttonStyle(AppSecondaryButtonStyle())
            }
        } else {
            ScaleWeight(kilograms: manager.liveWeightKg, size: 56)
                .accessibilityIdentifier("bluetoothScale.weighIn.weight")
            if let bodyFat = manager.loggedBodyFat {
                HStack(spacing: 6) {
                    Text("Body Fat")
                        .foregroundStyle(.secondary)
                    Text(verbatim: (bodyFat * 100).formatted(.number.precision(.fractionLength(1))) + "%")
                        .fontWeight(.bold)
                        .monospacedDigit()
                }
                .font(.system(.title3, design: .rounded))
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("bluetoothScale.weighIn.bodyFat")
            }
            if manager.bodyFatUnreadable {
                SettingsNotice(
                    text: Text("Couldn't measure body fat. Stand on the scale with bare, dry feet.", tableName: table)
                )
                .accessibilityIdentifier("bluetoothScale.weighIn.barefoot")
            }
            if manager.weighInComplete {
                AppStatusTag(
                    text: String(localized: "Done. You can step off.", table: table),
                    systemImage: "checkmark.circle.fill"
                )
                .accessibilityIdentifier("bluetoothScale.weighIn.done.hint")
            } else if manager.liveWeightKg == nil {
                // With a weight on the display there is nothing left to ask for.
                hint(manager.hearsScale ? "Ready. Step on your scale." : "Step on your scale to wake it up.")
            }
        }
    }

    private func hint(_ text: LocalizedStringKey) -> some View {
        Text(text, tableName: table)
            .font(.system(.subheadline, design: .rounded))
            .foregroundStyle(Color.secondary)
            .multilineTextAlignment(.center)
    }
}

/// The one-time sheet for people updating to the version that can read a scale:
/// what it does, where to turn it on, and a way straight there.
struct BluetoothScaleIntro: View {
    let finish: () -> Void

    private let table = BluetoothScaleText.table

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            AppIconTile("scalemass.fill", color: AppColors.body)
                            AppCardHeader(title: String(localized: "Log Weight From My Scale", table: table))
                        }
                        Group {
                            Text("Step on your scale while Fud AI is open and your weight is logged for you, with body fat where your scale measures it.", tableName: table)
                            Text("To turn it on, go to \(BluetoothScaleText.settingsPath) and choose your scale.", tableName: table)
                                .foregroundStyle(.secondary)
                        }
                        .font(.system(.subheadline, design: .rounded))
                    }
                    .padding(.vertical, 6)
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    NavigationLink {
                        BluetoothScaleSettingsView()
                            .toolbar {
                                ToolbarItem(placement: .confirmationAction) {
                                    Button("Done", action: finish)
                                }
                            }
                    } label: {
                        Text("Set Up", tableName: table)
                    }
                    .buttonStyle(AppPrimaryButtonStyle())
                    .navigationLinkIndicatorVisibility(.hidden)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                    .accessibilityIdentifier("bluetoothScale.intro.setUp")
                }
            }
            .settingsList()
            .navigationTitle(Text("Bluetooth Scale", tableName: table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Not now", action: finish)
                        .accessibilityIdentifier("bluetoothScale.intro.notNow")
                }
            }
        }
        // A scale set up from here can report a weight while this is still open, and
        // the app-wide card is behind the sheet.
        .overlay(alignment: .top) {
            ScaleNoticeBanner(announces: false)
        }
        .presentationDetents([.medium, .large])
        // Only its own buttons count as having seen it.
        .interactiveDismissDisabled()
    }
}

/// The card that slides in at the top after a weigh-in: "Logged … Undo", or a
/// question when the reading is far from the last known weight.
struct ScaleNoticeBanner: View {
    /// False for a second card over a sheet, so VoiceOver hears a weigh-in once.
    var announces = true
    @Environment(BluetoothScaleManager.self) private var manager: BluetoothScaleManager?

    var body: some View {
        VStack {
            if let manager, let notice = manager.notice {
                ScaleNoticeCard(notice: notice, manager: manager)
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
            guard announces, let notice else { return }
            AccessibilityNotification.Announcement(ScaleNoticeCard.message(for: notice)).post()
        }
    }
}

/// What a weigh-in leaves to answer: "Logged … Undo", or the question about a
/// reading far from the last known weight. The app-wide card shows it, and so
/// does any sheet that covers that card.
struct ScaleNoticeCard: View {
    let notice: BluetoothScaleManager.Notice
    let manager: BluetoothScaleManager

    private static let table = BluetoothScaleText.table

    static func message(for notice: BluetoothScaleManager.Notice, bodyFat: Double? = nil) -> String {
        switch notice {
        case .logged(_, let weightKg):
            if let bodyFat {
                let percent = (bodyFat * 100).formatted(.number.precision(.fractionLength(1))) + "%"
                return String(localized: "Logged \(BluetoothScaleText.weight(kilograms: weightKg)) and \(percent) body fat from your scale", table: table)
            }
            return String(localized: "Logged \(BluetoothScaleText.weight(kilograms: weightKg)) from your scale", table: table)
        case .needsConfirmation(let weightKg):
            return String(localized: "Your scale read \(BluetoothScaleText.weight(kilograms: weightKg)). Log it?", table: table)
        }
    }

    var body: some View {
        switch notice {
        case .logged:
            HStack(spacing: 10) {
                Image(systemName: "checkmark.circle.fill")
                    .foregroundStyle(.green)
                    .accessibilityHidden(true)
                Text(verbatim: Self.message(for: notice, bodyFat: manager.loggedBodyFat))
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .lineLimit(3)
                Spacer(minLength: 0)
                capsuleButton(Text("Undo"), identifier: "bluetoothScale.notice.undo") {
                    manager.undoLoggedReading()
                }
            }
        case .needsConfirmation:
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    AppIconTile("scalemass.fill", color: AppColors.body)
                    Text(verbatim: Self.message(for: notice))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .lineLimit(3)
                    Spacer(minLength: 0)
                }
                HStack(spacing: 10) {
                    Spacer(minLength: 0)
                    capsuleButton(Text("Ignore", tableName: Self.table), identifier: "bluetoothScale.notice.ignore") {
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
                .foregroundStyle(prominent ? AppColors.onCalorie : Color.primary)
                .padding(.horizontal, 14)
                .frame(minHeight: 36)
                .background(prominent ? AppColors.calorie : Color.primary.opacity(0.08), in: Capsule())
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}
