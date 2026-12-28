import SwiftUI

// The building blocks every screen shares, so a card, a title or a button looks the same
// everywhere. Android has the same set in ui/components/AppSurface.kt.

enum AppLayout {
    static let sideMargin: CGFloat = 16
    static let cardCorner: CGFloat = 18
    static let cardPadding: CGFloat = 16
    static let cardSpacing: CGFloat = 14
    static let sectionSpacing: CGFloat = 24
    static let fieldCorner: CGFloat = 12
    static let buttonCorner: CGFloat = 16
}

extension AppColors {
    // What a colour stands for, the same on every screen. Calories keep the theme colour, and so
    // does a nutrient until it gets its own (`AppColors.nutrient`).
    static var food: Color { .green }
    static var energyBurn: Color { .orange }
    static var water: Color { .blue }
    static var fasting: Color { .indigo }
    static var body: Color { .teal }
    static var warning: Color { .orange }

    /// Text on the theme colour: dark on the pale themes.
    static var onCalorie: Color {
        switch AppThemeColor.current {
        case .yellow, .lime, .skyCyan, .babyPink, .lavender, .mint: Color.black.opacity(0.88)
        default: .white
        }
    }
}

// MARK: - Cards

private struct AppCardModifier: ViewModifier {
    let padding: CGFloat
    let isSelected: Bool

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous)
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                shape.fill(AppColors.appCard)
                if isSelected { shape.fill(AppColors.calorie.opacity(0.1)) }
            }
            .overlay {
                if isSelected { shape.strokeBorder(AppColors.calorie, lineWidth: 1.5) }
            }
            .contentShape(shape)
    }
}

extension View {
    /// The app's card: card colour, 18 corners, no border and no shadow. Only something the
    /// person picked gets a border and a tint.
    func appCard(padding: CGFloat = AppLayout.cardPadding, isSelected: Bool = false) -> some View {
        modifier(AppCardModifier(padding: padding, isSelected: isSelected))
    }

    /// The fill behind a text field or another control that sits on a card.
    func appField() -> some View {
        padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(
                Color.primary.opacity(0.06),
                in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
            )
    }
}

/// The title above a group of cards.
struct AppSectionTitle: View {
    let title: String

    init(_ title: String) { self.title = title }

    var body: some View {
        Text(title)
            .font(.system(.title3, design: .rounded, weight: .bold))
            // Color.primary, because a list or form header dims the plain .primary.
            .foregroundStyle(Color.primary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

/// A card's title with its main number on the right. They stack when the text is large.
struct AppCardHeader: View {
    let title: String
    var value: String?
    var tint: Color = AppColors.calorie

    var body: some View {
        let name = Text(title).font(.system(.headline, design: .rounded, weight: .bold))
        if let value {
            let number = Text(value)
                .font(.system(.headline, design: .rounded, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(tint)
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .firstTextBaseline) {
                    name.lineLimit(1)
                    Spacer(minLength: 12)
                    number.lineLimit(1)
                }
                VStack(alignment: .leading, spacing: 2) {
                    name
                    number
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            name.frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

// MARK: - Rows

/// A small icon on a tint of its own colour.
struct AppIconTile: View {
    let systemImage: String
    var color: Color = AppColors.calorie
    private let size: CGFloat
    @ScaledMetric(relativeTo: .subheadline) private var scale: CGFloat = 1

    init(_ systemImage: String, color: Color = AppColors.calorie, size: CGFloat = 36) {
        self.systemImage = systemImage
        self.color = color
        self.size = size
    }

    var body: some View {
        // Grows with the text, but not so far that it pushes the text away.
        let side = size * min(scale, 1.4)
        Image(systemName: systemImage)
            .font(.system(size: side * 0.44, weight: .semibold))
            .foregroundStyle(color)
            .frame(width: side, height: side)
            .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: side * 0.3, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// Icon, title, an optional grey line, and whatever stands on the right.
struct AppRow<Trailing: View>: View {
    var systemImage: String?
    var color: Color = AppColors.calorie
    let title: String
    var subtitle: String?
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 12) {
            if let systemImage { AppIconTile(systemImage, color: color) }
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(.body, design: .rounded, weight: .medium))
                if let subtitle {
                    Text(subtitle)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            trailing
        }
        .frame(minHeight: 52)
    }
}

extension AppRow where Trailing == EmptyView {
    init(systemImage: String? = nil, color: Color = AppColors.calorie, title: String, subtitle: String? = nil) {
        self.init(systemImage: systemImage, color: color, title: title, subtitle: subtitle) {}
    }
}

/// A filter or a choice among a few.
struct AppChip: View {
    let title: String
    var systemImage: String?
    var color: Color = AppColors.calorie
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .foregroundStyle(isSelected ? AppColors.onCalorie : color)
                }
                Text(title).lineLimit(1)
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(isSelected ? AppColors.onCalorie : Color.primary)
            .padding(.horizontal, 14)
            .frame(minHeight: 40)
            .background(isSelected ? AppColors.calorie : AppColors.appCard, in: Capsule())
            .frame(minHeight: 44)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

/// A short state such as "Ready" or "Saved": a coloured mark and plain text on a tint of that colour.
struct AppStatusTag: View {
    let text: String
    var systemImage: String?
    var color: Color = .green

    var body: some View {
        HStack(spacing: 5) {
            if let systemImage {
                Image(systemName: systemImage)
                    .foregroundStyle(color)
                    .accessibilityHidden(true)
            }
            // A percentage that counts up doesn't change the width of the tag with every digit.
            Text(text).monospacedDigit().foregroundStyle(Color.primary)
        }
        .font(.system(.footnote, design: .rounded, weight: .semibold))
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(color.opacity(0.14), in: Capsule())
    }
}

// MARK: - Buttons

/// The one main button of a screen.
struct AppPrimaryButtonStyle: ButtonStyle {
    /// Keeps the full colour behind a spinner while the button is disabled for its own work.
    var isBusy = false
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let isActive = isEnabled || isBusy
        AppButtonLabel(
            configuration: configuration,
            text: isActive ? AppColors.onCalorie : .secondary,
            fill: isActive ? AppColors.calorie : Color.primary.opacity(0.1)
        )
    }
}

/// A second button next to or under the main one.
struct AppSecondaryButtonStyle: ButtonStyle {
    var tint: Color = AppColors.calorie
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        AppButtonLabel(
            configuration: configuration,
            text: isEnabled ? tint : .secondary,
            fill: isEnabled ? tint.opacity(0.12) : Color.primary.opacity(0.06)
        )
    }
}

private struct AppButtonLabel: View {
    let configuration: ButtonStyleConfiguration
    let text: Color
    let fill: Color

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.buttonCorner, style: .continuous)
        configuration.label
            .font(.system(.body, design: .rounded, weight: .semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(text)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(fill, in: shape)
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.8 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

// MARK: - Nothing here yet

/// What a screen or a card shows before there is anything in it.
struct AppEmptyState: View {
    let systemImage: String
    var color: Color = AppColors.calorie
    let title: String
    var message: String?
    var actionTitle: String?
    var action: (() -> Void)?

    var body: some View {
        VStack(spacing: 12) {
            AppIconTile(systemImage, color: color, size: 56)
            VStack(spacing: 4) {
                Text(title)
                    .font(.system(.headline, design: .rounded, weight: .bold))
                if let message {
                    Text(message)
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
            .multilineTextAlignment(.center)
            if let actionTitle, let action {
                Button(actionTitle, action: action)
                    .buttonStyle(AppSecondaryButtonStyle())
                    .frame(maxWidth: 260)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
    }
}
