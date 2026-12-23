import SwiftUI
import StoreKit
import SafariServices

// MARK: - About (embedded as the last Settings section)
enum AboutSettingsCategory: String, CaseIterable, Identifiable, Hashable {
    case appUpdates
    case support
    case helpFeedback
    case community
    case legal

    var id: Self { self }

    var title: LocalizedStringResource {
        switch self {
        case .appUpdates: "App & Updates"
        case .support: "Support Fud AI"
        case .helpFeedback: "Help & Feedback"
        case .community: "Community"
        case .legal: "Legal"
        }
    }

    var systemImage: String {
        switch self {
        case .appUpdates: "arrow.triangle.2.circlepath.circle.fill"
        case .support: "heart.fill"
        case .helpFeedback: "exclamationmark.bubble.fill"
        case .community: "person.3.fill"
        case .legal: "lock.shield.fill"
        }
    }
}

struct AboutAppHeaderSection: View {
    var body: some View {
        Section {
            VStack(spacing: 8) {
                Image("onboardingLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 64, height: 64)
                    .accessibilityHidden(true)

                Text("Fud AI")
                    .font(.system(.title2, design: .rounded, weight: .bold))

                AppStatusTag(
                    text: String(localized: "Version \(AppUpdateChecker.currentVersionDisplay)"),
                    color: AppColors.calorie
                )
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
        }
        .listRowBackground(AppColors.appCard)
    }
}

struct AboutFooterSection: View {
    var body: some View {
        Section {
            VStack(spacing: 4) {
                Text("Made by Apoorv Darshan")
                    .font(.system(.footnote, design: .rounded, weight: .medium))
                    .foregroundStyle(.secondary)
                Text("with care, for everyone")
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
        }
    }
}

struct AboutSettingsSections: View {
    @Environment(\.locale) private var locale
    @Environment(\.dynamicTypeSize) private var typeSize
    private let category: AboutSettingsCategory
    @Binding private var updateState: AppUpdateState
    private let refreshUpdateState: () async -> Void

    @State private var showShareSheet = false
    /// Open GitHub issue forms in SafariView so the GitHub app cannot swallow `?template=` and show the chooser.
    @State private var githubFormURL: URL?

    private static let bugReportURL = URL(string: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml")!
    private static let featureRequestURL = URL(string: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml")!

    init(
        category: AboutSettingsCategory,
        updateState: Binding<AppUpdateState>,
        refreshUpdateState: @escaping () async -> Void
    ) {
        self.category = category
        self._updateState = updateState
        self.refreshUpdateState = refreshUpdateState
    }

    private var shareMessage: String {
        String(localized: "I've been tracking my meals with Fud AI — snap a photo, speak it, or type it, and the AI logs the calories. It's free, open source, and your data stays on your device.\n\nDownload: https://fud-ai.app")
    }

    var body: some View {
        Section {
            switch category {
            case .appUpdates:
                updateRow
                link("Open Source (MIT)", "chevron.left.forwardslash.chevron.right", "https://github.com/apoorvdarshan/fud-ai")

            case .support:
                button("Rate the App", "star.fill") { requestNativeReview() }
                button("Share the App", "square.and.arrow.up.fill") { showShareSheet = true }
                link("Star on GitHub", "star.circle.fill", "https://github.com/apoorvdarshan/fud-ai")
                link("Vote on Product Hunt", "hand.thumbsup.fill", FudAILinks.productHunt.absoluteString)

            case .helpFeedback:
                button("Report an Issue on GitHub", "exclamationmark.bubble.fill", showsChevron: true) { githubFormURL = Self.bugReportURL }
                link("Report an Issue on Discord", "bubble.left.and.bubble.right.fill", FudAILinks.discord.absoluteString)
                button("Request a Feature on GitHub", "lightbulb.fill", showsChevron: true) { githubFormURL = Self.featureRequestURL }
                link("Request a Feature on Discord", "bubble.left.and.bubble.right.fill", FudAILinks.discord.absoluteString)
                link("Contact Us", "envelope.fill", "mailto:apoorv@fud-ai.app")

            case .community:
                link("Join Discord", "bubble.left.and.bubble.right.fill", FudAILinks.discord.absoluteString)
                link("Follow on X", "at", FudAILinks.x.absoluteString)
                link("Follow on LinkedIn", "briefcase.fill", "https://www.linkedin.com/company/fud-ai-app")
                link("Follow on Instagram", "camera.fill", FudAILinks.instagram.absoluteString)

            case .legal:
                link("Privacy Policy", "lock.shield.fill", "https://fud-ai.app/privacy.html")
                link("Terms of Service", "doc.text.fill", "https://fud-ai.app/terms.html")
                link(
                    "Udyam Registered", "building.2.fill", "https://udyamregistration.gov.in/",
                    detail: "UDYAM-DL-06-0225072 · Micro enterprise"
                )
                dunsRow
                Link(destination: URL(string: "https://credentials.acefitness.org/d23fcb24-899b-4588-be1b-93298a039289")!) {
                    HStack(spacing: 8) {
                        Label {
                            name("ACE Certified", detail: "Personal Trainer · NCCA-accredited")
                        } icon: {
                            Image("ACECPTMark")
                                .resizable()
                                .scaledToFit()
                                .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                        }
                        Spacer(minLength: 0)
                        SettingsChevron()
                    }
                }
                .tint(.primary)

                NavigationLink {
                    LiteRTLMNoticesView()
                } label: {
                    noticesLabel(LocalModelStrings.text("notices.legalRow", defaultValue: "LiteRT-LM Third-Party Notices"))
                }
                NavigationLink {
                    WhisperBaseNoticesView()
                } label: {
                    noticesLabel("Whisper Base · MIT")
                }
                NavigationLink {
                    SherpaONNXNoticesView()
                } label: {
                    noticesLabel(SherpaONNXNoticesView.title)
                }
            }
        }
        .listRowBackground(AppColors.appCard)
        .sheet(isPresented: $showShareSheet) {
            ActivityShareSheet(activityItems: [shareMessage, fudAIAppStoreURL])
        }
        .sheet(isPresented: Binding(
            get: { githubFormURL != nil },
            set: { if !$0 { githubFormURL = nil } }
        )) {
            if let githubFormURL {
                SafariView(url: githubFormURL)
                    .ignoresSafeArea()
            }
        }
    }

    // MARK: Rows

    private func name(_ title: LocalizedStringKey, detail: LocalizedStringKey? = nil) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
            if let detail {
                Text(detail)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func label(_ title: LocalizedStringKey, _ systemImage: String, detail: LocalizedStringKey? = nil) -> some View {
        Label {
            name(title, detail: detail)
        } icon: {
            Image(systemName: systemImage)
                .foregroundStyle(AppColors.calorie)
        }
    }

    private func noticesLabel(_ title: String) -> some View {
        Label {
            Text(title)
        } icon: {
            Image(systemName: "doc.text.magnifyingglass")
                .foregroundStyle(AppColors.calorie)
        }
    }

    private func button(
        _ title: LocalizedStringKey, _ systemImage: String, showsChevron: Bool = false, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 8) {
                label(title, systemImage)
                if showsChevron {
                    Spacer(minLength: 0)
                    SettingsChevron()
                }
            }
        }
        .tint(.primary)
    }

    /// A row that leaves the app.
    private func link(
        _ title: LocalizedStringKey, _ systemImage: String, _ url: String, detail: LocalizedStringKey? = nil
    ) -> some View {
        Link(destination: URL(string: url)!) {
            HStack(spacing: 8) {
                label(title, systemImage, detail: detail)
                Spacer(minLength: 0)
                SettingsChevron()
            }
        }
        .tint(.primary)
    }

    private var dunsRow: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2)) : AnyLayout(HStackLayout(spacing: 12))
        return Label {
            VStack(alignment: .leading, spacing: 2) {
                layout {
                    Text("D-U-N-S Number", tableName: "Duns")
                    if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
                    Text(verbatim: "311099925")
                        .monospacedDigit()
                        .foregroundStyle(.secondary)
                        .textSelection(.enabled)
                }
                Group {
                    Text("Dun & Bradstreet", tableName: "Duns")
                    if let date = Calendar(identifier: .gregorian).date(from: DateComponents(year: 2026, month: 10, day: 28)) {
                        let issued = date.formatted(.dateTime.day().month(.wide).year().locale(locale))
                        Text("Issued \(issued)", tableName: "Duns")
                    }
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: "number.square.fill")
                .foregroundStyle(AppColors.calorie)
        }
        .accessibilityIdentifier("about.legal.duns")
    }

    @ViewBuilder
    private var updateRow: some View {
        switch updateState {
        case .checking:
            HStack {
                label("Checking for Updates", "arrow.triangle.2.circlepath.circle.fill")
                Spacer()
                ProgressView()
                    .tint(AppColors.calorie)
            }

        case .available(let current, let latest, let url):
            Button {
                UIApplication.shared.open(url)
            } label: {
                HStack(spacing: 12) {
                    Label {
                        name("Update Available", detail: "Current \(current) -> Latest \(latest)")
                    } icon: {
                        Image(systemName: "arrow.down.circle.fill")
                            .foregroundStyle(AppColors.calorie)
                            .overlay(alignment: .topTrailing) {
                                Circle()
                                    .fill(AppColors.calorie)
                                    .frame(width: 8, height: 8)
                                    .offset(x: 3, y: -3)
                            }
                    }
                    Spacer(minLength: 0)
                    Text("Update")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(AppColors.onCalorie)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                        .background(AppColors.calorie, in: Capsule())
                }
            }
            .tint(.primary)
            .accessibilityIdentifier("about.update.store")

        case .failed:
            Button {
                Task { await refreshUpdateState() }
            } label: {
                label(
                    "Check for Updates", "arrow.triangle.2.circlepath.circle.fill",
                    detail: "Version \(AppUpdateChecker.currentVersionDisplay)"
                )
            }
            .tint(.primary)

        case .idle, .upToDate:
            Button {
                Task { await refreshUpdateState() }
            } label: {
                SettingsValueRow(
                    title: String(localized: "App Version"), systemImage: "checkmark.seal.fill",
                    value: AppUpdateChecker.currentVersionDisplay
                )
            }
            .tint(.primary)
        }
    }

    private func requestNativeReview() {
        if let scene = UIApplication.shared.connectedScenes
            .first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene {
            AppStore.requestReview(in: scene)
        }
    }
}

// MARK: - Share Sheet wrapper (UIActivityViewController)
// Used by AboutView so the personalized message AND the App Store URL
// both reach every share target. SwiftUI's ShareLink message arg is
// dropped by most targets; UIActivityViewController forwards every item.
struct ActivityShareSheet: UIViewControllerRepresentable {
    let activityItems: [Any]
    var applicationActivities: [UIActivity]? = nil

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: activityItems, applicationActivities: applicationActivities)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

/// In-app Safari so GitHub issue form URLs keep `?template=` instead of opening the GitHub app chooser.
struct SafariView: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        SFSafariViewController(url: url)
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}
}
