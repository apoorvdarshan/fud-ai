import SwiftUI

/// One setting: icon, name, then its value, state or button at the right edge, or under the name when
/// there's no room.
struct SettingsRow<Icon: View, Trailing: View>: View {
    let title: Text
    @ViewBuilder var icon: Icon
    @ViewBuilder var trailing: Trailing

    var body: some View {
        Label {
            FlashAdaptiveStack {
                title
                    .foregroundStyle(Color.primary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                trailing
                    .layoutPriority(1)
            }
        } icon: {
            icon
        }
        .labelStyle(SettingsLabelStyle())
        .contentShape(Rectangle())
    }
}

/// The value of a row that opens a menu.
struct SettingsMenuValue: View {
    let text: Text

    var body: some View {
        HStack(spacing: 5) {
            text
                .multilineTextAlignment(.leading)
            Image(systemName: "chevron.up.chevron.down")
                .font(.caption.weight(.medium))
        }
        .foregroundStyle(.secondary)
    }
}

/// A setting picked from a menu that opens from the whole row. Logos show in the menu and once on the row.
struct SettingsMenu<Selection: Hashable, Icon: View, Options: View>: View {
    let title: LocalizedStringKey
    let value: String
    @Binding var selection: Selection
    @ViewBuilder let icon: () -> Icon
    @ViewBuilder let options: () -> Options

    var body: some View {
        Menu {
            Picker(selection: $selection, content: options) { Text(title) }
                .pickerStyle(.inline)
                .labelsHidden()
        } label: {
            SettingsRow(title: Text(title), icon: icon) { SettingsMenuValue(text: Text(verbatim: value)) }
        }
        .tint(.secondary)
        .accessibilityLabel(Text(title))
        .accessibilityValue(Text(verbatim: value))
    }
}

extension SettingsMenu where Icon == SettingsIcon {
    init(
        title: LocalizedStringKey, systemImage: String, value: String, selection: Binding<Selection>,
        @ViewBuilder options: @escaping () -> Options
    ) {
        self.init(
            title: title, value: value, selection: selection,
            icon: { SettingsIcon(systemImage: systemImage) }, options: options
        )
    }
}

struct SettingsIcon: View {
    let systemImage: String

    var body: some View {
        Image(systemName: systemImage)
            .foregroundStyle(AppColors.calorie)
    }
}

/// A row that opens more rows under it. It draws the arrow of the other rows itself, because a list gives
/// a DisclosureGroup a heavy black one that can't be changed.
struct SettingsDisclosure<Content: View, Title: View>: View {
    @Binding var isExpanded: Bool
    @ViewBuilder var content: Content
    @ViewBuilder var title: Title

    var body: some View {
        Button {
            withAnimation { isExpanded.toggle() }
        } label: {
            HStack(spacing: 8) {
                title
                    .frame(maxWidth: .infinity, alignment: .leading)
                SettingsChevron(isOpen: isExpanded)
            }
            .contentShape(Rectangle())
        }
        .tint(.primary)
        // A DisclosureGroup tells VoiceOver this by itself.
        .accessibilityValue(isExpanded ? Text("Expanded") : Text("Collapsed"))
        if isExpanded { content }
    }
}

/// Something in the way of a setting: a coloured mark and readable text.
struct SettingsNotice: View {
    let text: Text
    var color: Color = AppColors.warning

    var body: some View {
        Label {
            text
                .foregroundStyle(Color.primary)
                .fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundStyle(color)
                .accessibilityHidden(true)
        }
        .font(.system(.subheadline, design: .rounded))
    }
}

/// A small button inside a row, red when it deletes.
struct SettingsPillButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let tint = configuration.role == .destructive ? Color.red : AppColors.calorie
        configuration.label
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(isEnabled ? tint : .secondary)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(isEnabled ? tint.opacity(0.12) : Color.primary.opacity(0.06), in: Capsule())
            .frame(minHeight: 44)
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

/// A model that runs on the iPhone: its name and state, what it is, then its buttons and links.
struct OnDeviceModelRow<Actions: View, Links: View>: View {
    let name: String
    let systemImage: String
    let status: String
    var statusImage: String?
    var statusColor: Color = .secondary
    let details: [String]
    var error: String?
    /// From 0 to 1 while the model downloads.
    var progress: Double?
    var progressLabel = ""
    @ViewBuilder var actions: Actions
    @ViewBuilder var links: Links

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            SettingsRow(title: Text(verbatim: name).fontWeight(.semibold)) {
                SettingsIcon(systemImage: systemImage)
            } trailing: {
                AppStatusTag(text: status, systemImage: statusImage, color: statusColor)
            }
            if let error {
                SettingsNotice(text: Text(verbatim: error), color: .red)
            }
            VStack(alignment: .leading, spacing: 6) {
                // A number stays on one line with its unit.
                ForEach(details, id: \.self) { Text(verbatim: $0.replacing(#/(\d) ([MG]B)/#) { "\($0.1)\u{00A0}\($0.2)" }) }
                if let progress {
                    ProgressView(value: progress)
                        .tint(AppColors.calorie)
                        .accessibilityLabel(progressLabel)
                        .accessibilityValue(Text(progress, format: .percent))
                }
                // The buttons and links are 44 high to tap, so they need no space between them.
                VStack(alignment: .leading, spacing: 0) {
                    FlashAdaptiveStack { actions }
                        .buttonStyle(SettingsPillButtonStyle())
                    FlashAdaptiveStack(spacing: 16) { links }
                        .buttonStyle(FlashModelLinkStyle())
                }
            }
            .settingsDetail()
        }
        .padding(.top, 6)
        .padding(.bottom, -6)
    }
}
