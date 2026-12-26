import SwiftUI

/// The three screens of the AI step.
enum OnboardingAISubstep {
    case choice, byok, hosted
}

// MARK: - 11: AI

/// Free scans to start with, or an own key. The key is set up here, so AI is ready to work out
/// the plan on the next page.
struct OnboardingAIPage: View {
    let substep: OnboardingAISubstep
    @Binding var provider: AIProvider
    @Binding var hasAcceptedTerms: Bool
    let transition: OnboardingPageTransition
    let onChoose: (OnboardingAISubstep) -> Void
    let onAccept: () -> Void

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var rc = RevenueCatManager.shared
    @State private var model: String = AIProviderSettings.selectedModel
    @State private var apiKey: String = AIProviderSettings.currentAPIKey ?? ""
    @State private var apiKeySaveFailed = false
    @State private var baseURL: String = AIProviderSettings.customBaseURL(for: AIProviderSettings.selectedProvider) ?? ""
    @State private var showsKey = false
    @State private var showHostedPaywall = false
    @State private var showMissingAPIKeyAlert = false
    @FocusState private var isTyping: Bool

    var body: some View {
        ZStack {
            switch substep {
            case .choice: choicePage.transition(transition)
            case .byok: byokPage.transition(transition)
            case .hosted: hostedPage.transition(transition)
            }
        }
        .task {
            await rc.refreshCustomerInfo()
            await rc.loadOfferings()
        }
        .sheet(isPresented: $showHostedPaywall) {
            HostedPaywallView(onSubscribed: { onChoose(.hosted) }, showsOwnKeyLink: false)
        }
    }

    private var title: String { String(localized: "Set Up Your AI") }

    /// The box that enables the button stays in view right above it. Only the accessibility text
    /// sizes need the height, so there it scrolls with the rest.
    private var pinsTerms: Bool { !dynamicTypeSize.isAccessibilitySize }

    // MARK: Choice

    private var choicePage: some View {
        OnboardingPage(
            title: title,
            subtitle: String(localized: "Choose how you want to power AI in Fud AI. The app stays free either way.")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                // Starting needs no key and no payment: a few free scans, then the plans.
                choiceCard(
                    icon: "bolt.fill",
                    title: String(localized: "Start Free"),
                    badge: String(localized: "Recommended"),
                    detail: String(localized: "3 free AI scans with nothing to set up. After that, Plus runs the AI for you.")
                ) { onChoose(.hosted) }

                choiceCard(
                    icon: "key.fill",
                    title: String(localized: "Bring Your Own Key"),
                    badge: String(localized: "Free"),
                    detail: String(localized: "Free forever — unlimited on your key. Gemini, OpenAI, Groq & more.")
                ) { onChoose(.byok) }
            }
        }
    }

    private func choiceCard(
        icon: String, title: String, badge: String, detail: String, action: @escaping () -> Void
    ) -> some View {
        Button {
            AppHaptics.selection()
            action()
        } label: {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 30)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 5) {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) {
                            choiceTitle(title)
                            OnboardingBadge(badge)
                        }
                        VStack(alignment: .leading, spacing: 5) {
                            OnboardingBadge(badge)
                            choiceTitle(title)
                        }
                    }
                    Text(detail)
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.forward")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
            .onboardingCard()
        }
        .buttonStyle(OnboardingCardButtonStyle())
    }

    private func choiceTitle(_ text: String) -> some View {
        Text(text)
            .font(.system(.body, design: .rounded, weight: .semibold))
            .foregroundStyle(.primary)
    }

    // MARK: Free scans

    private var hostedPage: some View {
        OnboardingPage(
            title: title,
            subtitle: String(localized: "Fud AI runs the AI for you, with no API key to set up. Switch to your own key anytime in Settings.")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                hostedCard
                privacyCard(isHosted: true)
                if !pinsTerms { termsCard }
            }
        } footer: {
            OnboardingFooter(
                title: String(localized: "Accept & Continue"), isEnabled: hasAcceptedTerms, action: onAccept,
                accessory: { if pinsTerms { termsCard } }
            )
        }
    }

    private var hostedCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            if rc.hasHostedEntitlement {
                Label {
                    Text(String(format: String(localized: "Active plan: %@"), rc.activePlan.displayName))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                } icon: {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(AppColors.calorie)
                }
            } else {
                Text("You get 3 free AI scans to try Fud AI. After that, pick Plus or switch to your own key in Settings. Nothing in the app is locked.")
                    .font(.system(.subheadline, design: .rounded))
                    .fixedSize(horizontal: false, vertical: true)
            }

            VStack(spacing: 2) {
                Button { showHostedPaywall = true } label: {
                    Text("View Plans")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(
                            AppColors.calorie.opacity(0.12),
                            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                        )
                        .contentShape(Rectangle())
                }
                .buttonStyle(OnboardingCardButtonStyle())

                OnboardingQuietButton(title: String(localized: "Bring Your Own Key"), tint: AppColors.calorie) {
                    onChoose(.byok)
                }
                .padding(.bottom, -14)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard()
    }

    // MARK: Own key

    private var byokPage: some View {
        OnboardingPage(
            title: title,
            subtitle: String(localized: "Add your own AI provider key — Gemini, OpenAI, Groq, and more are supported.")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                keyCard
                privacyCard(isHosted: false)
                if !pinsTerms { termsCard }
            }
        } footer: {
            // The keyboard leaves room for the fields only. Done brings the terms and the button back.
            if !isTyping {
                OnboardingFooter(
                    title: String(localized: "Accept & Continue"),
                    isEnabled: hasAcceptedTerms && !apiKeySaveFailed,
                    action: {
                        if fieldsReady { onAccept() } else { showMissingAPIKeyAlert = true }
                    },
                    accessory: {
                        VStack(spacing: 10) {
                            if pinsTerms { termsCard }
                            if hasAcceptedTerms, !fieldsReady {
                                (signInNeeded.map { Text(verbatim: $0) }
                                    ?? Text("Paste your \(provider.apiKeyBrandName) API key in the field above. The hint text is not a key."))
                                    .font(.system(.footnote, design: .rounded, weight: .medium))
                                    .foregroundStyle(.secondary)
                                    .fixedSize(horizontal: false, vertical: true)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.horizontal, 4)
                            }
                        }
                    }
                )
            }
        }
        .alert(
            signInNeeded ?? String(localized: "Paste your \(provider.apiKeyBrandName) API key"),
            isPresented: $showMissingAPIKeyAlert
        ) {
            Button("OK", role: .cancel) {}
        } message: {
            if signInNeeded == nil {
                Text("Accept & Continue needs a real key in the API Key field. The grey hint is not a key — paste your \(provider.apiKeyBrandName) key.")
            }
        }
    }

    /// Says what is missing where people can also sign in instead of pasting a key.
    private var signInNeeded: String? {
        AISignInProvider(provider).map { String(localized: "Sign in with \($0.name) or paste a key first.", table: "AISignIn") }
    }

    /// What must be set before leaving with an own key. The terms alone enable the button, and
    /// tapping it then says what is missing, so App Review isn't stuck on a grey button.
    private var fieldsReady: Bool {
        let modelOK = !model.trimmingCharacters(in: .whitespaces).isEmpty
        let keyOK = !provider.requiresAPIKey || !apiKey.trimmingCharacters(in: .whitespaces).isEmpty
        let urlOK = !provider.requiresCustomEndpoint || !baseURL.trimmingCharacters(in: .whitespaces).isEmpty
        return modelOK && keyOK && urlOK
    }

    private var keyCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            row("cpu", Text("Provider")) {
                valueMenu(provider.displayName) {
                    Picker("Provider", selection: $provider) {
                        ForEach(AIProvider.visionProviders) { provider in
                            Text(provider.displayName).tag(provider)
                        }
                    }
                }
                .onChange(of: provider) { _, newProvider in
                    AIProviderSettings.selectedProvider = newProvider
                    model = newProvider.defaultModel
                    AIProviderSettings.selectedModel = newProvider.defaultModel
                    apiKeySaveFailed = false
                    apiKey = AIProviderSettings.apiKey(for: newProvider) ?? ""
                    baseURL = AIProviderSettings.customBaseURL(for: newProvider) ?? ""
                }
            }

            Divider()

            row("brain", Text("Model")) {
                if provider.supportsCustomModelName {
                    TextField("e.g. gpt-4o-mini", text: $model)
                        .textFieldStyle(.plain)
                        .multilineTextAlignment(.trailing)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .focused($isTyping)
                        .submitLabel(.done)
                        .onChange(of: model) { _, m in AIProviderSettings.selectedModel = m }
                    if !provider.models.isEmpty {
                        Menu {
                            ForEach(provider.models, id: \.self) { name in
                                Button(name) { model = name; AIProviderSettings.selectedModel = name }
                            }
                        } label: {
                            Image(systemName: "list.bullet.circle").foregroundStyle(AppColors.calorie)
                        }
                    }
                } else {
                    valueMenu(model) {
                        Picker("Model", selection: $model) {
                            ForEach(provider.models, id: \.self) { name in Text(name).tag(name) }
                        }
                    }
                    .onChange(of: model) { _, m in AIProviderSettings.selectedModel = m }
                }
            }

            if AISignInProvider(provider) != nil {
                Divider()
                AISignInRows(provider: provider) { apiKey = AIProviderSettings.apiKey(for: provider) ?? "" }
                    .padding(.vertical, 12)
            }

            if provider.requiresAPIKey, !AISignIn.shared.isSignedIn(provider) {
                Divider()
                row("key.fill", Text("API Key")) {
                    Group {
                        if showsKey {
                            TextField(provider.apiKeyPlaceholder, text: $apiKey)
                        } else {
                            SecureField(provider.apiKeyPlaceholder, text: $apiKey)
                        }
                    }
                    .textFieldStyle(.plain)
                    .multilineTextAlignment(.trailing)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .focused($isTyping)
                    .submitLabel(.done)
                    .onChange(of: apiKey) { _, k in
                        apiKeySaveFailed = !AIProviderSettings.setAPIKey(k, for: provider)
                    }
                    Button { showsKey.toggle() } label: {
                        Image(systemName: showsKey ? "eye.fill" : "eye.slash.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                }
                if apiKeySaveFailed {
                    Text("Couldn't save this change. Try again.")
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.red)
                        .padding(.bottom, 8)
                }
            }

            if provider == .ollama || provider.requiresCustomEndpoint {
                Divider()
                row("link", Text(provider.requiresCustomEndpoint
                    ? String(localized: "Base URL")
                    : String(localized: "Server URL"))) {
                    TextField(
                        provider.requiresCustomEndpoint ? "https://your-endpoint.com/v1" : provider.baseURL,
                        text: $baseURL
                    )
                    .textFieldStyle(.plain)
                    .multilineTextAlignment(.trailing)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    .focused($isTyping)
                    .submitLabel(.done)
                    .onChange(of: baseURL) { _, u in
                        let t = u.trimmingCharacters(in: .whitespacesAndNewlines)
                        AIProviderSettings.setCustomBaseURL(t.isEmpty ? nil : t, for: provider)
                    }
                }
            }
        }
        .padding(.vertical, -12)
        .onboardingCard()
    }

    /// The chosen value on one line; a long model name is shortened in the middle.
    private func valueMenu(_ value: String, @ViewBuilder picker: () -> some View) -> some View {
        Menu {
            picker()
                .pickerStyle(.inline)
        } label: {
            HStack(spacing: 6) {
                Text(verbatim: value)
                    .lineLimit(1)
                    .truncationMode(.middle)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .accessibilityHidden(true)
            }
            .font(.system(.body, design: .rounded))
            .foregroundStyle(Color.secondary)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
    }

    private func row(_ icon: String, _ title: Text, @ViewBuilder control: () -> some View) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(AppColors.calorie)
                .frame(width: 24)
                .accessibilityHidden(true)
            title
                .font(.system(.body, design: .rounded))
                .layoutPriority(1)
            Spacer(minLength: 0)
            control()
        }
        .frame(minHeight: 48)
    }

    // MARK: Privacy and terms

    private func privacyCard(isHosted: Bool) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            noticeRow(
                icon: "photo.fill",
                title: String(localized: "AI analysis"),
                text: isHosted
                    ? String(localized: "Food photos, voice transcripts, and typed meals are processed through Fud AI's hosted service.")
                    : String(localized: "Food photos, voice transcripts, and typed meals are sent directly to your selected AI provider.")
            )
            noticeRow(
                icon: "lock.shield.fill",
                title: String(localized: "Local data"),
                text: isHosted
                    ? String(localized: "Your food log, weight history, and body-fat history stay on this device. Hosted AI does not store your BYOK keys.")
                    : String(localized: "Your food log, weight history, body-fat history, and BYOK API keys stay on this device.")
            )
            if isHosted, HostedBackup.supportsAppleIntelligence {
                noticeRow(
                    icon: "iphone",
                    title: String(localized: "Backup"),
                    text: String(
                        localized: "If our service can’t be reached, Apple Intelligence can answer on your iPhone instead. You can change this in Settings → AI Access.",
                        table: HostedBackupText.table
                    )
                )
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard()
    }

    private func noticeRow(icon: String, title: String, text: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(AppColors.calorie)
                .frame(width: 24, height: 22)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                Text(text)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
    }

    private var termsCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                AppHaptics.selection()
                hasAcceptedTerms.toggle()
            } label: {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: hasAcceptedTerms ? "checkmark.square.fill" : "square")
                        .font(.system(size: 21, weight: .medium))
                        .foregroundStyle(hasAcceptedTerms ? AppColors.calorie : .secondary)
                        .frame(width: 24)
                        .accessibilityHidden(true)
                    Text("I accept the Terms of Service and Privacy Policy, including AI provider data sharing described above.")
                        .font(.system(.footnote, design: .rounded, weight: .medium))
                        .foregroundStyle(.primary)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(hasAcceptedTerms ? .isSelected : [])

            ViewThatFits(in: .horizontal) {
                legalLinks(.footnote)
                legalLinks(.caption)
                VStack(alignment: .leading, spacing: 0) {
                    privacyLink.frame(minHeight: 28)
                    termsLink.frame(minHeight: 28)
                }
                .padding(.vertical, 4)
            }
            .font(.system(.footnote, design: .rounded, weight: .semibold))
            .foregroundStyle(AppColors.calorie)
            .padding(.leading, 36)
            .padding(.bottom, -10)
        }
        .onboardingCard()
    }

    private func legalLinks(_ style: Font.TextStyle) -> some View {
        HStack(spacing: 4) {
            privacyLink
            Text("and")
                .foregroundStyle(Color.secondary)
            termsLink
        }
        .font(.system(style, design: .rounded, weight: .semibold))
        .lineLimit(1)
        .frame(minHeight: 36)
    }

    private var privacyLink: some View {
        Link("Privacy Policy", destination: URL(string: "https://fud-ai.app/privacy.html")!)
    }

    private var termsLink: some View {
        Link("Terms of Service", destination: URL(string: "https://fud-ai.app/terms.html")!)
    }
}
