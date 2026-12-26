import SwiftUI

enum HomeDeficitText {
    static let table = "HomeDeficit"
    static var title: String { String(localized: "Deficit on Home", table: table) }
    static var question: String { String(localized: "How should Home show your deficit?", table: table) }
    static var subtitle: String {
        String(localized: "How much less you eat than you burn. If you eat more, it shows a surplus.", table: table)
    }

    static func name(_ source: HomeDeficitSource) -> String {
        switch source {
        case .estimated: String(localized: "Estimated", table: table)
        case .burned: String(localized: "Burned today", table: table)
        case .hidden: String(localized: "Hidden", table: table)
        }
    }
}

/// The three ways to show the deficit, ours first. Onboarding, the update popup and Settings use it.
struct HomeDeficitPicker: View {
    @AppStorage(HomeDeficitSource.storageKey) private var source = HomeDeficitSource.estimated
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false

    /// Someone who already chose it keeps it, for example on a new phone before Health is connected.
    private var needsHealth: Bool { !healthKitEnabled && source != .burned }

    var body: some View {
        VStack(spacing: OnboardingLayout.spacing) {
            card(
                .estimated, icon: "scalemass.fill", badge: String(localized: "Recommended", table: HomeDeficitText.table),
                String(localized: "Starts from your profile, then learns from your logs. What you eat and how your weight changes show what you really burn. A watch can only guess.", table: HomeDeficitText.table)
            )
            card(
                .burned, icon: "applewatch",
                healthKitEnabled
                    ? String(localized: "Uses what \("Apple Health") has counted so far, so it changes all day. Watches can be far off.", table: HomeDeficitText.table)
                    : String(localized: "Needs \("Apple Health"). Connect it in Settings → Health & Data.", table: HomeDeficitText.table)
            )
            .disabled(needsHealth)
            .opacity(needsHealth ? 0.6 : 1)
            card(
                .hidden, icon: "eye.slash",
                String(localized: "No maintenance or deficit on Home.", table: HomeDeficitText.table)
            )
        }
    }

    private func card(_ value: HomeDeficitSource, icon: String, badge: String? = nil, _ text: String) -> some View {
        OnboardingChoiceCard(icon: icon, title: HomeDeficitText.name(value), badge: badge, detail: text, isSelected: source == value) {
            source = value
        }
        .accessibilityIdentifier("homeDeficit.\(value.rawValue)")
    }
}

/// Shown once to people who already use the app, and from its row in Settings.
struct HomeDeficitSheet: View {
    /// The popup says where to find it again; Settings doesn't need to.
    var showsSettingsHint = false
    let close: () -> Void
    @State private var height: CGFloat?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(HomeDeficitText.question)
                            .font(.system(.title2, design: .rounded, weight: .bold))
                            .accessibilityAddTraits(.isHeader)
                        Text(HomeDeficitText.subtitle)
                            .font(.system(.subheadline, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    HomeDeficitPicker()
                    if showsSettingsHint {
                        Text("You can change this anytime in Settings → Goals & Nutrition.", tableName: HomeDeficitText.table)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 20)
                .padding(.vertical, 8)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
            }
            .scrollBounceBehavior(.basedOnSize)
            .background(AppColors.appBackground)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: close) { Text("Done").foregroundStyle(AppColors.onCalorie) }
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier("homeDeficit.done")
                }
            }
        }
        // As tall as its text, like OutsideWorkoutsIntro.
        .presentationDetents([height.map { .height($0 + 84) } ?? .large])
    }
}

/// The row in Settings → Goals & Nutrition.
struct HomeDeficitRow: View {
    @AppStorage(HomeDeficitSource.storageKey) private var source = HomeDeficitSource.estimated
    @State private var isShown = false

    var body: some View {
        Button {
            isShown = true
        } label: {
            SettingsValueRow(
                title: HomeDeficitText.title, systemImage: "plus.forwardslash.minus",
                value: HomeDeficitText.name(source), showsChevron: true
            )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("settings.homeDeficit")
        .sheet(isPresented: $isShown) {
            HomeDeficitSheet { isShown = false }
        }
    }
}
