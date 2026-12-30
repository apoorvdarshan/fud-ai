import SwiftUI
import UIKit

/// What a kitchen scale's weight becomes in the food's amount.
nonisolated enum KitchenScaleAmount {
    /// Weights and volumes the amount can stay in. A slice or a serving becomes grams.
    private static let measures: Set<String> = ["ml", "l", "oz", "fl oz", "lb", "kg"]

    static func unit(for selected: ServingUnitOption) -> ServingUnitOption {
        measures.contains(selected.normalizedUnit) && selected.isValid ? selected : .grams
    }

    /// Only a steady weight above zero can be used.
    static func usable(_ grams: Double?, isSettled: Bool) -> Double? {
        grams.flatMap { isSettled && $0 > 0 ? $0 : nil }
    }
}

/// The small button under a food amount. Bluetooth is first asked for when it is tapped.
struct KitchenScaleButton: View {
    /// The unit the amount is typed in.
    var unit: ServingUnitOption = .grams
    let onUse: (Double) -> Void
    @State private var showsScale = false

    var body: some View {
        Button {
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            showsScale = true
        } label: {
            Label {
                Text("Use Kitchen Scale", tableName: KitchenScaleSheet.table)
            } icon: {
                Image(systemName: "scalemass.fill")
            }
            .font(.system(.subheadline, design: .rounded, weight: .medium))
            .foregroundStyle(AppColors.calorie)
            .frame(minHeight: 32)
            .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .accessibilityIdentifier("food.kitchenScale")
        .sheet(isPresented: $showsScale) {
            KitchenScaleSheet(unit: KitchenScaleAmount.unit(for: unit), onUse: onUse)
        }
    }
}

/// Finds a kitchen scale, shows its weight as it changes, and hands a steady one back.
struct KitchenScaleSheet: View {
    static let table = "KitchenScale"

    let unit: ServingUnitOption
    let onUse: (Double) -> Void
    @State private var manager: KitchenScaleManager

    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @ScaledMetric(relativeTo: .largeTitle) private var weightSize: CGFloat = 56

    private let table = Self.table

    init(unit: ServingUnitOption, manager: KitchenScaleManager? = nil, onUse: @escaping (Double) -> Void) {
        self.unit = unit
        self.onUse = onUse
        _manager = State(initialValue: manager ?? KitchenScaleManager())
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: AppLayout.cardSpacing) {
                    VStack(spacing: 14) { content }
                        .frame(maxWidth: .infinity)
                        .appCard()
                    if manager.phase != .connected || manager.isUnreadable { supported }
                }
                .padding(.horizontal, AppLayout.sideMargin)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .background(AppColors.appBackground)
            .navigationTitle(Text("Kitchen Scale", tableName: table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                        .accessibilityIdentifier("kitchenScale.cancel")
                }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { manager.start() }
        .onDisappear { manager.stop() }
        .onChange(of: scenePhase) { _, phase in
            // Lets go of the scale while Fud AI is out of sight, so its own app can reach it.
            if phase == .background { manager.stop() } else if phase == .active { manager.start() }
        }
    }

    @ViewBuilder
    private var content: some View {
        if let problem {
            SettingsNotice(text: Text(verbatim: problem))
                .accessibilityIdentifier("kitchenScale.problem")
            if manager.availability == .unauthorized {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                } label: {
                    Text("Open Settings")
                }
                .buttonStyle(AppSecondaryButtonStyle())
            }
        } else if manager.phase == .connected, !manager.isUnreadable {
            live
        } else {
            search
        }
    }

    // MARK: - The weight

    @ViewBuilder
    private var live: some View {
        let grams = manager.weight.grams
        VStack(spacing: 6) {
            Text(verbatim: grams.map(amount) ?? "–")
                .font(.system(size: min(weightSize, 84), weight: .bold, design: .rounded))
                .monospacedDigit()
                .foregroundStyle(grams == nil ? Color.secondary : Color.primary)
                .contentTransition(.numericText())
                .lineLimit(1)
                .minimumScaleFactor(0.4)
                .accessibilityAddTraits(.updatesFrequently)
                .accessibilityIdentifier("kitchenScale.weight")
            if grams != nil {
                AppStatusTag(
                    text: manager.isSettled ? String(localized: "Steady", table: table) : String(localized: "Settling…", table: table),
                    systemImage: manager.isSettled ? "checkmark.circle.fill" : "ellipsis.circle.fill",
                    color: manager.isSettled ? .green : AppColors.warning
                )
            }
        }
        .padding(.vertical, 6)

        let usable = KitchenScaleAmount.usable(grams, isSettled: manager.isSettled)
        Button {
            guard let usable else { return }
            AppHaptics.impact(.medium)
            onUse(usable)
            dismiss()
        } label: {
            Text("Use \(amount(max(grams ?? 0, 0)))", tableName: table)
                .monospacedDigit()
        }
        .buttonStyle(AppPrimaryButtonStyle())
        .disabled(usable == nil)
        .accessibilityIdentifier("kitchenScale.use")

        Button {
            AppHaptics.selection()
            manager.tare()
        } label: {
            Text("Tare", tableName: table)
        }
        .buttonStyle(AppSecondaryButtonStyle())
        .disabled(grams == nil)
        .accessibilityIdentifier("kitchenScale.tare")
        note(Text("Tare starts from zero here, for a bowl or plate. Your scale's own display doesn't change.", tableName: table))
        otherScale
    }

    private func amount(_ grams: Double) -> String {
        let value = grams / unit.gramsPerUnit
        let places = unit.isGramUnit || abs(value) >= 10 ? 1 : 2
        return value.formatted(.number.precision(.fractionLength(0...places))) + " " + unit.unit
    }

    // MARK: - Finding the scale

    @ViewBuilder
    private var search: some View {
        if manager.isUnreadable {
            SettingsNotice(text: Text("This scale connected, but Fud AI can't read its weight.", tableName: table))
                .accessibilityIdentifier("kitchenScale.unreadable")
        } else if manager.phase == .lost {
            SettingsNotice(text: Text("Connection lost. Turn your scale back on.", tableName: table))
                .accessibilityIdentifier("kitchenScale.lost")
        } else if manager.searchIsLong, manager.found.isEmpty {
            SettingsNotice(text: Text("No kitchen scale found yet.", tableName: table))
                .accessibilityIdentifier("kitchenScale.notFound")
        }
        if let name = manager.unreadableName, manager.scale == nil {
            SettingsNotice(text: Text("\(name) doesn't work with Fud AI yet.", tableName: table))
        }
        if !manager.isUnreadable {
            HStack(spacing: 12) {
                ProgressView()
                Group {
                    if manager.phase == .connecting {
                        Text("Connecting to your scale…", tableName: table)
                    } else {
                        Text("Looking for your kitchen scale…", tableName: table)
                    }
                }
                .font(.system(.body, design: .rounded))
                .foregroundStyle(.secondary)
            }
            .accessibilityElement(children: .combine)
        }
        if let scale = manager.scale {
            AppRow(systemImage: "scalemass.fill", color: AppColors.calorie, title: scale.name, subtitle: scale.model.soldAs)
            otherScale
        } else {
            ForEach(manager.found) { scale in
                Button {
                    AppHaptics.selection()
                    manager.use(scale)
                } label: {
                    AppRow(
                        systemImage: "scalemass.fill", color: AppColors.calorie, title: scale.name,
                        subtitle: String(localized: "Tap to use this scale", table: table)
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("kitchenScale.found")
            }
        }
        if !manager.isUnreadable, manager.phase != .connecting {
            note(Text("Turn the scale on and keep it near your phone. If its own app is open, close that app first.", tableName: table))
        }
    }

    private var otherScale: some View {
        Button {
            manager.useAnotherScale()
        } label: {
            Text("Use Another Scale", tableName: table)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("kitchenScale.other")
    }

    private var supported: some View {
        VStack(alignment: .leading, spacing: 10) {
            AppCardHeader(title: String(localized: "Scales That Work", table: table))
            note(Text("Only some kitchen scales work with Fud AI:", tableName: table))
            ForEach(KitchenScaleModel.allCases, id: \.self) { model in
                Text(verbatim: model.soldAs)
                    .font(.system(.subheadline, design: .rounded))
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .appCard()
    }

    private func note(_ text: Text) -> some View {
        text
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .fixedSize(horizontal: false, vertical: true)
    }

    /// Why the scale can't be heard right now.
    private var problem: String? {
        switch manager.availability {
        case .poweredOff: String(localized: "Bluetooth is off. Turn it on to use your kitchen scale.", table: table)
        case .unauthorized: String(localized: "Fud AI needs Bluetooth access to read your kitchen scale.", table: table)
        case .unsupported: String(localized: "Bluetooth isn't available on this device.", table: table)
        case .unknown, .ready: nil
        }
    }
}
