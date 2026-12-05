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
    @AppStorage(ScaleBodyFat.trainedKey) private var trained = false

    private let table = BluetoothScaleText.table

    var body: some View {
        Form {
            if let manager {
                enableSection(manager)
                if manager.isEnabled {
                    scaleSection(manager)
                }
                if manager.isEnabled {
                    bodyFatSection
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
                if !BluetoothScaleText.problem(for: manager.availability).isEmpty {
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
        let text = BluetoothScaleText.problem(for: manager.availability)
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

    private var bodyFatSection: some View {
        Section {
            Toggle(isOn: $trained) {
                Label {
                    Text("I Train Regularly", tableName: table)
                } icon: {
                    Image(systemName: "figure.strengthtraining.traditional")
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("bluetoothScale.trained")
        } header: {
            Text("Body Fat")
        } footer: {
            Text("Body fat is estimated from the scale's measurement with a formula for most adults. Turn this on to use one made for trained people, which gives a lower figure.", tableName: table)
        }
        .listRowBackground(AppColors.appCard)
    }

    private var supportedSection: some View {
        Section {
            ForEach(BluetoothScaleText.supportedNames, id: \.self) { name in
                Text(verbatim: name)
            }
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
                VStack(spacing: 16) {
                    if let manager {
                        content(manager)
                    }
                }
                .padding(.horizontal, 24)
                .padding(.top, 20)
                .padding(.bottom, 24)
                .frame(maxWidth: .infinity)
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
        Image(systemName: "scalemass.fill")
            .font(.system(size: 40, weight: .semibold))
            .foregroundStyle(AppColors.calorie)
            .accessibilityHidden(true)

        if !manager.isEnabled || manager.pairedScale == nil {
            // Nothing to listen to yet: the way to choose a scale.
            Text("Step on your scale while Fud AI is open and your weight is logged for you.", tableName: table)
                .font(.system(.subheadline, design: .rounded))
                .foregroundStyle(Color.secondary)
                .multilineTextAlignment(.center)
            NavigationLink {
                settings
            } label: {
                Text(manager.isEnabled ? "Find My Scale" : "Set Up", tableName: table)
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(Color.white)
                    .padding(.horizontal, 22)
                    .frame(minHeight: 46)
                    .background(AppColors.calorie, in: Capsule())
            }
            .accessibilityIdentifier("bluetoothScale.weighIn.setUp")
        } else if !problem.isEmpty {
            Text(verbatim: problem)
                .font(.system(.subheadline, design: .rounded))
                .foregroundStyle(.orange)
                .multilineTextAlignment(.center)
            if manager.availability == .unauthorized {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                } label: {
                    Text("Open Settings")
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                }
            }
        } else {
            Text(verbatim: manager.liveWeightKg.map { BluetoothScaleText.weight(kilograms: $0) } ?? "–")
                .font(.system(size: 44, weight: .bold, design: .rounded))
                .monospacedDigit()
                .foregroundStyle(manager.liveWeightKg == nil ? Color.secondary.opacity(0.45) : Color.primary)
                .contentTransition(.numericText())
                .accessibilityIdentifier("bluetoothScale.weighIn.weight")
            if let bodyFat = manager.loggedBodyFat {
                HStack(spacing: 6) {
                    Text("Body Fat")
                    Text(verbatim: (bodyFat * 100).formatted(.number.precision(.fractionLength(1))) + "%")
                        .fontWeight(.semibold)
                        .monospacedDigit()
                }
                .font(.system(.title3, design: .rounded))
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("bluetoothScale.weighIn.bodyFat")
            }
            if manager.bodyFatUnreadable {
                Text("Couldn't measure body fat. Stand on the scale with bare, dry feet.", tableName: table)
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.orange)
                    .multilineTextAlignment(.center)
                    .accessibilityIdentifier("bluetoothScale.weighIn.barefoot")
            }
            if manager.weighInComplete {
                Label {
                    Text("Done. You can step off.", tableName: table)
                } icon: {
                    Image(systemName: "checkmark.circle.fill")
                }
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
                .accessibilityIdentifier("bluetoothScale.weighIn.done.hint")
            } else if manager.liveWeightKg == nil {
                // With a weight on the display there is nothing left to ask for.
                Text(manager.hearsScale ? "Ready. Step on your scale." : "Step on your scale to wake it up.", tableName: table)
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(Color.secondary)
                    .multilineTextAlignment(.center)
            }
        }

        if let notice = manager.notice {
            ScaleNoticeCard(notice: notice, manager: manager)
                .padding(14)
                .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .accessibilityIdentifier("bluetoothScale.weighIn.notice")
        }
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
                    Label {
                        Text("Log Weight From My Scale", tableName: table)
                    } icon: {
                        Image(systemName: "scalemass.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                    .font(.headline)
                    Text("Step on your scale while Fud AI is open and your weight is logged for you.", tableName: table)
                    Text("To turn it on, go to \(BluetoothScaleText.settingsPath) and choose your scale.", tableName: table)
                    NavigationLink {
                        BluetoothScaleSettingsView()
                            .toolbar {
                                ToolbarItem(placement: .confirmationAction) {
                                    Button("Done", action: finish)
                                }
                            }
                    } label: {
                        Label {
                            Text("Set Up", tableName: table)
                        } icon: {
                            Image(systemName: "slider.horizontal.3")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .accessibilityIdentifier("bluetoothScale.intro.setUp")
                }
            }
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
                    .foregroundStyle(AppColors.calorie)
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
                    Image(systemName: "scalemass.fill")
                        .foregroundStyle(AppColors.calorie)
                        .accessibilityHidden(true)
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
                .foregroundStyle(prominent ? Color.white : Color.primary)
                .padding(.horizontal, 14)
                .frame(minHeight: 34)
                .background(prominent ? AnyShapeStyle(AppColors.calorie) : AnyShapeStyle(.secondary.opacity(0.15)), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}
