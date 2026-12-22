import RevenueCat
import SwiftUI

/// The four short pop-ups after Wrapped's Close: Follow, Support, Plus and Pro, Rate.
/// Same look as the cards, simpler: one panel over the moving background.
struct WrappedFollowUpView: View {
    let followUp: WrappedSeason.FollowUp
    var animated: Bool
    /// Moves past this pop-up (it is then marked done).
    var onContinue: () -> Void

    @Environment(\.openURL) private var openURL
    @State private var tipJar = TipJarStore()
    @State private var showPaywall = false
    @State private var shown = false

    var body: some View {
        ZStack {
            WrappedBackground(palette: WrappedPalette.forFollowUp(followUp), seed: 7 + WrappedSeason.FollowUp.allCases.firstIndex(of: followUp)!, animated: animated)
            ScrollView {
                panel
                    .padding(.horizontal, 20)
                    .padding(.vertical, 30)
                    .frame(maxWidth: 520)
                    .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
            .defaultScrollAnchor(.center)
        }
        .foregroundStyle(.white)
        .onAppear {
            shown = true
            if let ask = followUp.ask { PostUpdatePrompts.markAsked(ask) }
        }
        .sheet(isPresented: $showPaywall, onDismiss: onContinue) {
            HostedPaywallView()
                .environment(\.colorScheme, .dark)
        }
    }

    private var panel: some View {
        VStack(spacing: 18) {
            header
            content
        }
        .padding(22)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 32, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 32, style: .continuous).strokeBorder(.white.opacity(0.18), lineWidth: 1))
        .shadow(color: .black.opacity(0.35), radius: 30, y: 16)
        .scaleEffect(shown || !animated ? 1 : 0.85)
        .opacity(shown || !animated ? 1 : 0)
        .animation(animated ? .spring(response: 0.5, dampingFraction: 0.75) : nil, value: shown)
    }

    @ViewBuilder
    private var header: some View {
        switch followUp {
        case .follow:
            heading(symbol: "heart.fill",
                    title: String(localized: "Follow Fud AI", table: WrappedText.table),
                    subtitle: String(localized: "New features, tips and behind-the-scenes, first.", table: WrappedText.table))
        case .support:
            heading(symbol: "gift.fill",
                    title: String(localized: "Support Fud AI", table: WrappedText.table),
                    subtitle: String(localized: "Fud AI is built by one person. A tip keeps it growing.", table: WrappedText.table))
        case .plans:
            heading(symbol: "sparkles",
                    title: String(localized: "Plus and Pro", table: WrappedText.table),
                    subtitle: String(localized: "Let Fud AI run the AI for you. No API keys, no setup.", table: WrappedText.table))
        case .rate:
            VStack(spacing: 12) {
                WrappedMascot(size: 110, animated: animated)
                Text(verbatim: String(localized: "Enjoying Fud AI?", table: WrappedText.table))
                    .font(.system(size: 30, weight: .black, design: .rounded))
                    .multilineTextAlignment(.center)
                Text(verbatim: String(localized: "A quick rating helps other people find Fud AI.", table: WrappedText.table))
                    .font(.system(size: 17, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white.opacity(0.85))
                    .multilineTextAlignment(.center)
            }
        }
    }

    private func heading(symbol: String, title: String, subtitle: String) -> some View {
        VStack(spacing: 12) {
            Image(systemName: symbol)
                .font(.system(size: 34, weight: .bold))
                .frame(width: 76, height: 76)
                .background(.white.opacity(0.18), in: Circle())
                .modifier(WrappedBounce(active: animated, trigger: shown))
            Text(verbatim: title)
                .font(.system(size: 30, weight: .black, design: .rounded))
                .multilineTextAlignment(.center)
            Text(verbatim: subtitle)
                .font(.system(size: 17, weight: .semibold, design: .rounded))
                .foregroundStyle(.white.opacity(0.85))
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private var content: some View {
        switch followUp {
        case .follow: follow
        case .support: support
        case .plans: plans
        case .rate: rate
        }
    }

    // MARK: Follow

    private var follow: some View {
        VStack(spacing: 10) {
            linkRow(icon: Image("challenge-social-x"), title: "X", detail: FudAILinks.socialHandle, url: FudAILinks.x)
            linkRow(icon: Image("challenge-social-instagram"), title: "Instagram", detail: FudAILinks.socialHandle, url: FudAILinks.instagram)
            linkRow(
                icon: Image(systemName: "bubble.left.and.bubble.right.fill"),
                title: "Discord",
                detail: String(localized: "Join the community", table: WrappedText.table),
                url: FudAILinks.discord
            )
            primaryButton(String(localized: "Continue", table: WrappedText.table), action: onContinue)
                .padding(.top, 6)
        }
    }

    private func linkRow(icon: Image, title: String, detail: String, url: URL) -> some View {
        // Button + openURL keeps Wrapped up while the person visits the profile.
        Button {
            openURL(url)
        } label: {
            HStack(spacing: 14) {
                icon
                    .resizable()
                    .renderingMode(.template)
                    .scaledToFit()
                    .frame(width: 22, height: 22)
                    .frame(width: 44, height: 44)
                    .background(.white.opacity(0.18), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: title)
                        .font(.system(size: 18, weight: .heavy, design: .rounded))
                    Text(verbatim: detail)
                        .font(.system(size: 14, weight: .semibold, design: .rounded))
                        .foregroundStyle(.white.opacity(0.75))
                }
                Spacer(minLength: 0)
                Image(systemName: "arrow.up.right")
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(.white.opacity(0.7))
            }
            .padding(12)
            .background(.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    // MARK: Support

    private var support: some View {
        VStack(spacing: 10) {
            ForEach(TipJarStore.tiers) { tier in
                tipRow(tier)
            }
            if tipJar.didTip {
                Text("Thank you! Your support keeps Fud AI free for everyone.", tableName: WrappedText.table)
                    .font(.system(size: 16, weight: .bold, design: .rounded))
                    .multilineTextAlignment(.center)
                    .padding(.top, 4)
                primaryButton(String(localized: "Continue", table: WrappedText.table), action: onContinue)
                    .padding(.top, 6)
            } else {
                notNowButton
            }
        }
        .task { await tipJar.loadIfNeeded() }
    }

    private func tipRow(_ tier: TipJarStore.Tier) -> some View {
        let product = tipJar.products[tier.productID]
        return Button {
            if let product { Task { await tipJar.purchase(product) } }
        } label: {
            HStack(spacing: 12) {
                Image(tier.icon)
                    .resizable()
                    .interpolation(.none)
                    .scaledToFit()
                    .frame(width: 30, height: 30)
                Text(verbatim: tier.name)
                    .font(.system(size: 17, weight: .bold, design: .rounded))
                Spacer(minLength: 0)
                if tipJar.purchasingID == tier.productID || (product == nil && tipJar.isLoading) {
                    ProgressView().tint(.white)
                } else if let product {
                    Text(verbatim: product.localizedPriceString)
                        .font(.system(size: 16, weight: .heavy, design: .rounded))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(.white, in: Capsule())
                        .foregroundStyle(.black)
                } else {
                    Image(systemName: "wifi.slash")
                        .foregroundStyle(.white.opacity(0.6))
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(product == nil || tipJar.purchasingID != nil)
    }

    // MARK: Plans

    private var plans: some View {
        VStack(spacing: 10) {
            benefit(symbol: "camera.viewfinder", title: String(localized: "Every AI feature"), detail: String(localized: "Photo, voice and text logging, Coach, and workout AI."))
            benefit(symbol: "clock.arrow.circlepath", title: String(localized: "Daily allowance"), detail: String(localized: "Resets at midnight UTC. Credit packs cover busy days."))
            benefit(symbol: "lock.shield", title: String(localized: "Only your request is sent"), detail: String(localized: "Your diary and history stay on this device. Cancel anytime in the App Store."))
            primaryButton(String(localized: "See plans", table: WrappedText.table)) {
                showPaywall = true
            }
            .padding(.top, 6)
            notNowButton
        }
    }

    private func benefit(symbol: String, title: String, detail: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: symbol)
                .font(.system(size: 18, weight: .bold))
                .frame(width: 36, height: 36)
                .background(.white.opacity(0.18), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title)
                    .font(.system(size: 16, weight: .heavy, design: .rounded))
                Text(verbatim: detail)
                    .font(.system(size: 14, weight: .medium, design: .rounded))
                    .foregroundStyle(.white.opacity(0.8))
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .padding(12)
        .background(.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    // MARK: Rate

    private var rate: some View {
        VStack(spacing: 10) {
            primaryButton(String(localized: "Rate Fud AI", table: WrappedText.table)) {
                AppRating.rate(openURL: openURL)
                onContinue()
            }
            notNowButton
        }
    }

    // MARK: Buttons

    private func primaryButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(verbatim: title)
                .font(.system(size: 18, weight: .heavy, design: .rounded))
                .foregroundStyle(.black)
                .frame(maxWidth: .infinity)
                .frame(height: 54)
                .background(.white, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("wrappedFollowUpContinue")
    }

    private var notNowButton: some View {
        Button(action: onContinue) {
            Text("Not now", tableName: WrappedText.table)
                .font(.system(size: 17, weight: .bold, design: .rounded))
                .foregroundStyle(.white.opacity(0.85))
                .frame(maxWidth: .infinity)
                .frame(height: 44)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("wrappedFollowUpNotNow")
    }
}
/// The heading symbol bounces once on arrival, but never under Reduce Motion.
private struct WrappedBounce: ViewModifier {
    var active: Bool
    var trigger: Bool

    func body(content: Content) -> some View {
        if active {
            content.symbolEffect(.bounce, value: trigger)
        } else {
            content
        }
    }
}
