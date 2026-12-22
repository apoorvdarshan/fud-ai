import SwiftUI

/// Sizes every onboarding page shares.
enum OnboardingLayout {
    static let sideMargin: CGFloat = 24
    static let contentWidth: CGFloat = 560
    static let cardCorner: CGFloat = 18
    static let cardPadding: CGFloat = 16
    static let spacing: CGFloat = 12
    static let wheelHeight: CGFloat = 132
    /// Kept free under the main button on every page, so it never moves when a page has a
    /// quiet button there.
    static let quietSlot: CGFloat = 44
}

// MARK: - Buttons

/// The main button of every onboarding page and of the paywall.
struct OnboardingPrimaryButton: View {
    let title: String
    /// Shows a spinner instead of the title. The caller still decides whether it's disabled.
    var isBusy = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .opacity(isBusy ? 0 : 1)
                .overlay {
                    if isBusy { ProgressView().tint(.white) }
                }
        }
        .buttonStyle(OnboardingPrimaryButtonStyle(isBusy: isBusy))
        .accessibilityLabel(Text(title))
    }
}

/// The same look for a button that isn't a plain title.
struct OnboardingPrimaryButtonStyle: ButtonStyle {
    /// Keeps the full colour behind the spinner while the button is disabled for its own work.
    var isBusy = false
    @Environment(\.isEnabled) private var isEnabled

    private var isActive: Bool { isEnabled || isBusy }

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(.body, design: .rounded, weight: .semibold))
            .multilineTextAlignment(.center)
            // Faded white on faded pink can't be read, so a disabled button turns grey instead.
            .foregroundStyle(isActive ? Color.white : Color.secondary)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(
                isActive ? AppColors.calorie : Color.primary.opacity(0.1),
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .opacity(configuration.isPressed ? 0.8 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
            .animation(.easeOut(duration: 0.2), value: isEnabled)
    }
}

/// The text button under the main one.
struct OnboardingQuietButton: View {
    let title: String
    var tint: Color = .secondary
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .multilineTextAlignment(.center)
                .foregroundStyle(tint)
                .frame(maxWidth: .infinity, minHeight: OnboardingLayout.quietSlot)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The bottom of a page: something above the button when the page needs it, the main button, and
/// a slot under it that keeps its height even when it's empty.
struct OnboardingFooter<Accessory: View, Quiet: View>: View {
    let title: String
    var isEnabled = true
    var isBusy = false
    let action: () -> Void
    @ViewBuilder var accessory: Accessory
    @ViewBuilder var quiet: Quiet

    var body: some View {
        VStack(spacing: 0) {
            accessory
                .padding(.bottom, 12)
            OnboardingPrimaryButton(title: title, isBusy: isBusy, action: action)
                .disabled(!isEnabled || isBusy)
            ZStack { quiet }
                .frame(minHeight: OnboardingLayout.quietSlot)
                .padding(.top, 2)
        }
        .padding(.top, 12)
        .onboardingColumn()
    }
}

extension OnboardingFooter where Accessory == EmptyView, Quiet == EmptyView {
    init(title: String, isEnabled: Bool = true, isBusy: Bool = false, action: @escaping () -> Void) {
        self.init(title: title, isEnabled: isEnabled, isBusy: isBusy, action: action, accessory: {}, quiet: {})
    }
}

extension OnboardingFooter where Accessory == EmptyView {
    init(
        title: String, isEnabled: Bool = true, isBusy: Bool = false, action: @escaping () -> Void,
        @ViewBuilder quiet: () -> Quiet
    ) {
        self.init(title: title, isEnabled: isEnabled, isBusy: isBusy, action: action, accessory: {}, quiet: quiet)
    }
}

extension OnboardingFooter where Quiet == EmptyView {
    init(
        title: String, isEnabled: Bool = true, isBusy: Bool = false, action: @escaping () -> Void,
        @ViewBuilder accessory: () -> Accessory
    ) {
        self.init(title: title, isEnabled: isEnabled, isBusy: isBusy, action: action, accessory: accessory, quiet: {})
    }
}

// MARK: - Page

/// Header, scrolling content and a pinned bottom. Everything scrolls once it doesn't fit, so large
/// text is never cut.
struct OnboardingPage<Content: View, Footer: View>: View {
    let title: String
    let subtitle: String
    @ViewBuilder var content: Content
    @ViewBuilder var footer: Footer

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    OnboardingHeader(title: title, subtitle: subtitle)
                        .padding(.bottom, 24)
                    content
                }
                .padding(.top, 16)
                .padding(.bottom, 16)
                .onboardingColumn()
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollIndicatorsFlash(onAppear: true)
            .scrollDismissesKeyboard(.interactively)
            .mask { OnboardingScrollEdges() }
            footer
        }
    }
}

/// Fades scrolled content out under the progress bar and above the button, instead of cutting it.
private struct OnboardingScrollEdges: View {
    private let height: CGFloat = 14

    var body: some View {
        VStack(spacing: 0) {
            LinearGradient(colors: [.clear, .black], startPoint: .top, endPoint: .bottom).frame(height: height)
            Color.black
            LinearGradient(colors: [.black, .clear], startPoint: .top, endPoint: .bottom).frame(height: height)
        }
    }
}

extension OnboardingPage where Footer == EmptyView {
    init(title: String, subtitle: String, @ViewBuilder content: () -> Content) {
        self.init(title: title, subtitle: subtitle, content: content, footer: {})
    }
}

struct OnboardingHeader: View {
    let title: String
    let subtitle: String
    @ScaledMetric(relativeTo: .title) private var titleSize: CGFloat = 30
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            // The line breaks in the titles are placed for the normal text sizes.
            Text(dynamicTypeSize > .large ? title.onOneLine : title)
                .font(.system(size: titleSize, weight: .bold, design: .rounded))
                .accessibilityAddTraits(.isHeader)
            if !subtitle.isEmpty {
                Text(subtitle.onOneLine)
                    .font(.system(.callout, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

extension String {
    /// Without the line breaks that some texts carry from centred layouts. Chinese and Japanese
    /// lines join without a space, and a word that was hyphenated for its break is whole again.
    var onOneLine: String {
        split(separator: "\n", omittingEmptySubsequences: true).reduce(into: "") { text, line in
            if text.last == "-", line.first?.isLowercase == true {
                text.removeLast()
                text += line
                return
            }
            let needsNoSpace = text.unicodeScalars.last.map { (0x3000...0x9FFF).contains($0.value) || $0.value >= 0xFF00 }
            text += (needsNoSpace ?? true) ? "" : " "
            text += line
        }
    }
}

/// Back and the progress bar. Without a back action the bar takes the whole width.
struct OnboardingTopBar: View {
    let progress: Double
    let onBack: (() -> Void)?

    var body: some View {
        HStack(spacing: 0) {
            Button {
                onBack?()
            } label: {
                Image(systemName: "chevron.backward")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(.primary)
                    .padding(.leading, 16)
                    .frame(width: onBack == nil ? 12 : 44, height: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Previous"))
            .accessibilityIdentifier("onboarding.back")
            .opacity(onBack == nil ? 0 : 1)
            .disabled(onBack == nil)
            .accessibilityHidden(onBack == nil)

            GeometryReader { geo in
                Capsule()
                    .fill(Color.primary.opacity(0.1))
                    .overlay(alignment: .leading) {
                        Capsule()
                            .fill(AppColors.calorie)
                            .frame(width: max(4, geo.size.width * progress))
                    }
            }
            .frame(height: 4)
            .padding(.leading, 4)
            .padding(.trailing, OnboardingLayout.sideMargin)
            .accessibilityHidden(true)
        }
        .padding(.leading, 8)
        .frame(maxWidth: OnboardingLayout.contentWidth + OnboardingLayout.sideMargin * 2)
        .frame(maxWidth: .infinity)
        .padding(.top, 4)
    }
}

extension View {
    /// The one content column: 24 at the sides and never wider than 560.
    func onboardingColumn() -> some View {
        frame(maxWidth: OnboardingLayout.contentWidth)
            .padding(.horizontal, OnboardingLayout.sideMargin)
            .frame(maxWidth: .infinity)
    }

    func onboardingCard(padding: CGFloat = OnboardingLayout.cardPadding, isSelected: Bool = false) -> some View {
        self.padding(padding)
            .background {
                let shape = RoundedRectangle(cornerRadius: OnboardingLayout.cardCorner, style: .continuous)
                shape.fill(AppColors.appCard)
                    .overlay { shape.fill(AppColors.calorie.opacity(isSelected ? 0.08 : 0)) }
                    .overlay {
                        shape.strokeBorder(
                            isSelected ? AppColors.calorie : Color.primary.opacity(0.06),
                            lineWidth: isSelected ? 1.5 : 1
                        )
                    }
            }
            .contentShape(RoundedRectangle(cornerRadius: OnboardingLayout.cardCorner, style: .continuous))
    }
}

/// A touch of feedback on cards, without moving them.
struct OnboardingCardButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.7 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

// MARK: - Choices

struct OnboardingCheckmark: View {
    let isSelected: Bool

    var body: some View {
        Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
            .font(.system(size: 22))
            .foregroundStyle(isSelected ? AppColors.calorie : Color.primary.opacity(0.2))
            .contentTransition(.symbolEffect(.replace.offUp))
            .accessibilityHidden(true)
    }
}

/// A full-width choice: icon, title, optional text, check mark.
struct OnboardingChoiceCard: View {
    let icon: String
    let title: String
    var detail: String?
    /// A second line that only the selected card shows.
    var selectedDetail: String?
    var verticalPadding = OnboardingLayout.cardPadding
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button {
            if !isSelected { AppHaptics.selection() }
            action()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(isSelected ? AppColors.calorie : .secondary)
                    .frame(width: 28)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    // The texts below run under the check mark, so they need fewer lines.
                    HStack(spacing: 12) {
                        Text(title)
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .foregroundStyle(.primary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        OnboardingCheckmark(isSelected: isSelected)
                    }
                    if let detail {
                        Text(detail)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    if isSelected, let selectedDetail {
                        // On one line when a slightly smaller size is enough for that.
                        ViewThatFits(in: .horizontal) {
                            Text(selectedDetail).font(.system(.footnote, design: .rounded, weight: .medium)).lineLimit(1)
                            Text(selectedDetail).font(.system(.caption, design: .rounded, weight: .medium)).lineLimit(1)
                            Text(selectedDetail).font(.system(.footnote, design: .rounded, weight: .medium))
                        }
                        .foregroundStyle(AppColors.calorie)
                        .transition(.opacity)
                    }
                }
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, verticalPadding - OnboardingLayout.cardPadding)
            .onboardingCard(isSelected: isSelected)
        }
        .buttonStyle(OnboardingCardButtonStyle())
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

/// One of two or three choices side by side, icon above the name.
struct OnboardingTile: View {
    let icon: String
    let title: String
    var detail: String?
    var iconSize: CGFloat = 26
    var minHeight: CGFloat = 104
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button {
            if !isSelected { AppHaptics.selection() }
            action()
        } label: {
            VStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: iconSize, weight: .medium))
                    .foregroundStyle(isSelected ? AppColors.calorie : .secondary)
                    .frame(height: iconSize * 1.25)
                    .accessibilityHidden(true)
                VStack(spacing: 2) {
                    Text(title)
                        .font(.system(detail == nil ? .body : .footnote, design: .rounded, weight: .semibold))
                        .foregroundStyle(.primary)
                        // One line: a long name gets smaller instead of breaking inside the word.
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    if let detail {
                        Text(detail)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                }
                .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .frame(minHeight: minHeight)
            .onboardingCard(padding: 10, isSelected: isSelected)
        }
        .buttonStyle(OnboardingCardButtonStyle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }
}

// MARK: - Cards

/// Small label over something that is chosen in place, such as a wheel.
struct OnboardingLabeledCard<Content: View>: View {
    let label: String
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            OnboardingCardLabel(label)
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard()
    }
}

struct OnboardingCardLabel: View {
    let text: String

    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(.secondary)
    }
}

/// Icon and text rows inside one card.
struct OnboardingFeatureList: View {
    struct Row: Identifiable {
        let icon: String
        let title: String
        var id: String { icon }
    }

    let rows: [Row]

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ForEach(rows) { row in
                HStack(spacing: 14) {
                    Image(systemName: row.icon)
                        .font(.system(size: 17, weight: .medium))
                        .foregroundStyle(AppColors.calorie)
                        .frame(width: 28)
                        .accessibilityHidden(true)
                    Text(row.title)
                        .font(.system(.body, design: .rounded))
                        .fixedSize(horizontal: false, vertical: true)
                }
                .accessibilityElement(children: .combine)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard(padding: 20)
    }
}

/// A calm note with an icon: a rule that isn't met, or a caution.
struct OnboardingNotice: View {
    var title: String?
    let text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(.subheadline))
                .foregroundStyle(.orange)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                if let title {
                    Text(title)
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                }
                Text(text)
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(title == nil ? .primary : .secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            Color.orange.opacity(0.12),
            in: RoundedRectangle(cornerRadius: OnboardingLayout.cardCorner, style: .continuous)
        )
        .accessibilityElement(children: .combine)
    }
}

/// Label on one side, value on the other. The value moves below when both don't fit.
struct OnboardingValueRow: View {
    let label: String
    let value: String

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) {
                labelText
                Spacer(minLength: 0)
                valueText
            }
            VStack(alignment: .leading, spacing: 2) {
                labelText
                valueText
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
    }

    private var labelText: some View {
        Text(label)
            .font(.system(.subheadline, design: .rounded))
            .foregroundStyle(.secondary)
    }

    private var valueText: some View {
        Text(value)
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .monospacedDigit()
    }
}

// MARK: - Wheels

/// Whole number and tenth of a weight in two wheels.
struct OnboardingWeightWheel: View {
    @Binding var whole: Int
    @Binding var tenth: Int
    let range: ClosedRange<Int>
    let unit: String

    var body: some View {
        HStack(spacing: 0) {
            Picker(LocalizedDisplayText.text("Weight"), selection: $whole) {
                ForEach(range, id: \.self) { Text(verbatim: $0.formatted(.number.grouping(.never))).tag($0) }
            }
            .pickerStyle(.wheel)
            .frame(width: 110)
            .clipped()

            Text(verbatim: Locale.current.decimalSeparator ?? ".")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(.secondary)
                .accessibilityHidden(true)

            Picker(unit, selection: $tenth) {
                ForEach(0...9, id: \.self) { Text(verbatim: $0.formatted()).tag($0) }
            }
            .pickerStyle(.wheel)
            .frame(width: 70)
            .clipped()

            Text(verbatim: unit)
                .font(.system(.body, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
                .padding(.leading, 4)
        }
        .frame(maxWidth: .infinity)
        .frame(height: OnboardingLayout.wheelHeight)
        // A decimal number reads left to right in every language.
        .environment(\.layoutDirection, .leftToRight)
    }
}

// MARK: - Page change

/// Pages slide and fade, forward or back. The direction lives in a reference, so the page that
/// is leaving reads the current one instead of the one it appeared with.
final class OnboardingDirection {
    var isBack = false
}

struct OnboardingPageTransition: Transition {
    let direction: OnboardingDirection
    let reduceMotion: Bool

    func body(content: Content, phase: TransitionPhase) -> some View {
        content.modifier(Slide(offset: reduceMotion ? 0 : offset(phase), opacity: phase.isIdentity ? 1 : 0))
    }

    /// In page widths toward the trailing edge.
    private func offset(_ phase: TransitionPhase) -> CGFloat {
        switch phase {
        case .identity: 0
        case .willAppear: direction.isBack ? -1 : 1
        case .didDisappear: direction.isBack ? 1 : -1
        }
    }

    private struct Slide: ViewModifier {
        let offset: CGFloat
        let opacity: Double
        @Environment(\.layoutDirection) private var layoutDirection

        func body(content: Content) -> some View {
            let sign: CGFloat = layoutDirection == .rightToLeft ? -1 : 1
            content
                .visualEffect { [offset] effect, proxy in effect.offset(x: proxy.size.width * offset * sign) }
                .opacity(opacity)
        }
    }
}
