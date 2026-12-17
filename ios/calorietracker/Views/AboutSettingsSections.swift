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

                Text("Version \(AppUpdateChecker.currentVersionDisplay)")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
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
                    .font(.system(.caption2, design: .rounded))
                    .foregroundStyle(.tertiary)
            }
            .frame(maxWidth: .infinity)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
        }
    }
}

struct AboutSettingsSections: View {
    @Environment(\.locale) private var locale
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
        Group {
            switch category {
            case .appUpdates:
                Section {
                updateRow

                    Link(destination: URL(string: "https://github.com/apoorvdarshan/fud-ai")!) {
                        Label {
                            Text("Open Source (MIT)")
                        } icon: {
                            Image(systemName: "chevron.left.forwardslash.chevron.right")
                                .foregroundStyle(AppColors.calorie)
                        }
                    }
                    .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .support:
                Section {
                Button {
                    requestNativeReview()
                } label: {
                    Label {
                        Text("Rate the App")
                    } icon: {
                        Image(systemName: "star.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Button {
                    showShareSheet = true
                } label: {
                    Label {
                        Text("Share the App")
                    } icon: {
                        Image(systemName: "square.and.arrow.up.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://github.com/apoorvdarshan/fud-ai")!) {
                    Label {
                        Text("Star on GitHub")
                    } icon: {
                        Image(systemName: "star.circle.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.productHunt) {
                    Label {
                        Text("Vote on Product Hunt")
                    } icon: {
                        Image(systemName: "hand.thumbsup.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .helpFeedback:
                Section {
                Button {
                    githubFormURL = Self.bugReportURL
                } label: {
                    Label {
                        Text("Report an Issue on GitHub")
                    } icon: {
                        Image(systemName: "exclamationmark.bubble.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Report an Issue on Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Button {
                    githubFormURL = Self.featureRequestURL
                } label: {
                    Label {
                        Text("Request a Feature on GitHub")
                    } icon: {
                        Image(systemName: "lightbulb.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Request a Feature on Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "mailto:apoorv@fud-ai.app")!) {
                    Label {
                        Text("Contact Us")
                    } icon: {
                        Image(systemName: "envelope.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .community:
                Section {
                Link(destination: FudAILinks.discord) {
                    Label {
                        Text("Join Discord")
                    } icon: {
                        Image(systemName: "bubble.left.and.bubble.right.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.x) {
                    Label {
                        Text("Follow on X")
                    } icon: {
                        Image(systemName: "at")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://www.linkedin.com/company/fud-ai-app")!) {
                    Label {
                        Text("Follow on LinkedIn")
                    } icon: {
                        Image(systemName: "briefcase.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: FudAILinks.instagram) {
                    Label {
                        Text("Follow on Instagram")
                    } icon: {
                        Image(systemName: "camera.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)

            case .legal:
                Section {
                Link(destination: URL(string: "https://fud-ai.app/privacy.html")!) {
                    Label {
                        Text("Privacy Policy")
                    } icon: {
                        Image(systemName: "lock.shield.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://fud-ai.app/terms.html")!) {
                    Label {
                        Text("Terms of Service")
                    } icon: {
                        Image(systemName: "doc.text.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Link(destination: URL(string: "https://udyamregistration.gov.in/")!) {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Udyam Registered")
                            Text("UDYAM-DL-06-0225072 · Micro enterprise")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "building.2.fill")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("D-U-N-S Number", tableName: "Duns")
                        Text(verbatim: "311099925")
                            .font(.subheadline.monospacedDigit())
                            .textSelection(.enabled)
                        let date = Calendar(identifier: .gregorian).date(from: DateComponents(year: 2026, month: 10, day: 28))
                        if let date {
                            let issued = date.formatted(.dateTime.day().month(.wide).year().locale(locale))
                            Text("Dun & Bradstreet", tableName: "Duns")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Text("Issued \(issued)", tableName: "Duns")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                } icon: {
                    Image(systemName: "number.square.fill")
                        .foregroundStyle(AppColors.calorie)
                }
                .accessibilityIdentifier("about.legal.duns")

                Link(destination: URL(string: "https://credentials.acefitness.org/d23fcb24-899b-4588-be1b-93298a039289")!) {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("ACE Certified")
                            Text("Personal Trainer · NCCA-accredited")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image("ACECPTMark")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 28, height: 28)
                            .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                    }
                }
                .tint(.primary)

                NavigationLink {
                    LiteRTLMNoticesView()
                } label: {
                    Label {
                        Text(LocalModelStrings.text(
                            "notices.legalRow",
                            defaultValue: "LiteRT-LM Third-Party Notices"
                        ))
                    } icon: {
                        Image(systemName: "doc.text.magnifyingglass")
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                .tint(.primary)

                NavigationLink {
                    WhisperBaseNoticesView()
                } label: {
                    Label("Whisper Base · MIT", systemImage: "doc.text.magnifyingglass")
                }
                .tint(.primary)

                NavigationLink {
                    SherpaONNXNoticesView()
                } label: {
                    Label(SherpaONNXNoticesView.title, systemImage: "doc.text.magnifyingglass")
                }
                .tint(.primary)
                }
                .listRowBackground(AppColors.appCard)
            }
        }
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

    @ViewBuilder
    private var updateRow: some View {
        switch updateState {
        case .checking:
            HStack {
                Label {
                    Text("Checking for Updates")
                } icon: {
                    Image(systemName: "arrow.triangle.2.circlepath.circle.fill")
                        .foregroundStyle(AppColors.calorie)
                }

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
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Update Available")
                            Text("Current \(current) -> Latest \(latest)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        ZStack(alignment: .topTrailing) {
                            Image(systemName: "arrow.down.circle.fill")
                                .foregroundStyle(AppColors.calorie)

                            Circle()
                                .fill(AppColors.calorie)
                                .frame(width: 8, height: 8)
                                .offset(x: 3, y: -3)
                        }
                    }

                    Spacer()

                    Text("Update")
                        .fontWeight(.semibold)
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .tint(.primary)
            .accessibilityIdentifier("about.update.store")

        case .failed:
            Button {
                Task {
                    await refreshUpdateState()
                }
            } label: {
                HStack {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Check for Updates")
                            Text("Version \(AppUpdateChecker.currentVersionDisplay)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "arrow.triangle.2.circlepath.circle.fill")
                            .foregroundStyle(AppColors.calorie)
                    }

                    Spacer()
                }
            }
            .tint(.primary)

        case .idle, .upToDate:
            Button {
                Task {
                    await refreshUpdateState()
                }
            } label: {
                HStack {
                    Label {
                        Text("App Version")
                    } icon: {
                        Image(systemName: "checkmark.seal.fill")
                            .foregroundStyle(AppColors.calorie)
                    }

                    Spacer()

                    Text(AppUpdateChecker.currentVersionDisplay)
                        .foregroundStyle(.secondary)
                }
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
