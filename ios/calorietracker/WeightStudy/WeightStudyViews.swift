import SwiftUI

/// What is shared, what never is, and how to stop. The popup, onboarding and Settings all show this.
struct WeightStudyFacts: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            fact("What you share", "Daily weight, food totals, water and workouts, plus your age range, sex, height and activity level.", "square.and.arrow.up")
            fact("Never shared", "Your name, email, photos, food names, notes or location, or weights read from Apple Health.", "lock.fill")
            fact("Stop anytime", "Turn it off in Settings. What you've already shared stays in the study unless you delete it. It's never sold or used for ads.", "hand.raised.fill")
        }
    }

    private func fact(_ title: String.LocalizationValue, _ text: String.LocalizationValue, _ icon: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 18, weight: .medium))
                .foregroundStyle(AppColors.calorie)
                .frame(width: 26, height: 24)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(WeightStudyText.string(title)).font(.system(.body, design: .rounded, weight: .semibold))
                Text(WeightStudyText.string(text)).font(.system(.subheadline, design: .rounded)).foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
    }
}

/// "People sharing now: 640", live from the server. Hidden until there is a number to show.
struct WeightStudyPeople: View {
    @State private var study = WeightStudyStore.shared

    var body: some View {
        if let people = study.people, people > 0 || !WeightStudy.isOpen {
            Label {
                Text(WeightStudyText.string("People sharing now: \(people.formatted())")).monospacedDigit()
            } icon: {
                Image(systemName: "person.2.fill").foregroundStyle(AppColors.calorie)
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .contentTransition(.numericText())
        }
    }
}

/// Under the button on every page that asks: age, agreement and the privacy policy.
struct WeightStudyAgreement: View {
    var failed: Bool

    var body: some View {
        VStack(spacing: 6) {
            if failed {
                Text(WeightStudyText.string("Couldn't connect. Try again.")).foregroundStyle(.red)
            }
            Text(WeightStudyText.string("By sharing, you confirm that you're 18 or older and agree to take part."))
                .foregroundStyle(.secondary)
            Link("Privacy Policy", destination: URL(string: "https://www.fud-ai.app/privacy")!)
            if !WeightStudy.isOpen { Text(verbatim: "Preview: nothing is sent.").foregroundStyle(.secondary) }
        }
        .font(.system(.footnote, design: .rounded))
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
    }
}

/// The popup for people who already use Fud AI, and what the switch in Settings opens.
struct WeightStudyInvite: View {
    let profile: UserProfile
    let finish: () -> Void
    @State private var study = WeightStudyStore.shared
    @State private var includesPast = true
    @State private var failed = false

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    HStack(spacing: 12) {
                        AppIconTile("scalemass.fill", color: AppColors.body)
                        Text(WeightStudyText.string("Help build a better weight formula"))
                            .font(.system(.title2, design: .rounded, weight: .bold))
                    }
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(.isHeader)
                    Text(WeightStudyText.string("Your weight can jump from one day to the next, often because of water. Share your daily numbers and help us try to build a formula for your true weight."))
                        .font(.system(.callout, design: .rounded))
                        .foregroundStyle(.secondary)
                    WeightStudyPeople()
                    WeightStudyFacts()
                    VStack(spacing: 10) {
                        choice("Past and future logs", "clock.arrow.circlepath", past: true)
                        choice("Only from today", "calendar", past: false)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 28)
                .padding(.bottom, 16)
                .onboardingColumn()
            }
            .scrollBounceBehavior(.basedOnSize)
            VStack(spacing: 8) {
                WeightStudyAgreement(failed: failed)
                Button(WeightStudyText.string("Share My Numbers"), action: share)
                    .buttonStyle(AppPrimaryButtonStyle(isBusy: study.isBusy))
                    .disabled(study.isBusy)
                    .accessibilityIdentifier("weightStudy.share")
                Button("Not now", action: finish)
                    .buttonStyle(PopupQuietButtonStyle())
                    .disabled(study.isBusy)
                    .accessibilityIdentifier("weightStudy.notNow")
            }
            .padding(.vertical, 12)
            .onboardingColumn()
        }
        .background(AppColors.appBackground.ignoresSafeArea())
        .presentationDetents([.large])
        // Only its own buttons count as an answer.
        .interactiveDismissDisabled()
        .task { await study.refreshPeople() }
    }

    private func choice(_ title: String.LocalizationValue, _ icon: String, past: Bool) -> some View {
        OnboardingChoiceCard(icon: icon, title: WeightStudyText.string(title), isSelected: includesPast == past) { includesPast = past }
    }

    private func share() {
        failed = false
        Task {
            if await study.start(includesPast: includesPast, profile: profile) { finish() } else { failed = true }
        }
    }
}

/// Settings → Data Management: the switch, the live count and Delete What I Shared.
struct WeightStudySettingsSection: View {
    let profile: UserProfile
    @State private var study = WeightStudyStore.shared
    @State private var showsInvite = false
    @State private var asksToDelete = false
    @State private var failed = false

    var body: some View {
        if study.hasShared || (study.isTakingPeople && WeightStudy.canTakePart(profile)) {
            Section {
                Toggle(isOn: Binding(get: { study.isSharing }, set: change)) {
                    SettingsLabel(Text(WeightStudyText.string("Share My Daily Numbers")), systemImage: "scalemass.fill")
                }
                .tint(AppColors.calorie)
                .disabled(study.isBusy)
                .accessibilityIdentifier("settings.weightStudy.sharing")
                WeightStudyPeople()
                if study.hasShared {
                    Button(WeightStudyText.string("Delete What I Shared"), role: .destructive) { asksToDelete = true }
                        .accessibilityIdentifier("settings.weightStudy.delete")
                }
                if failed { SettingsNotice(text: Text(WeightStudyText.string("Couldn't connect. Try again."))) }
            } header: {
                Text(WeightStudyText.string("Weight Study"))
            } footer: {
                Text(WeightStudyText.string("Sent about once a week, without your name. Turning this off keeps what you've already shared in the study."))
            }
            .listRowBackground(AppColors.appCard)
            .task { await study.refreshPeople() }
            .sheet(isPresented: $showsInvite) { WeightStudyInvite(profile: profile) { showsInvite = false } }
            .alert(WeightStudyText.string("Delete What I Shared"), isPresented: $asksToDelete) {
                Button("Cancel", role: .cancel) {}
                Button("Delete", role: .destructive) {
                    Task { failed = !(await study.deleteShared()) }
                }
            } message: {
                Text(WeightStudyText.string("This removes everything you've shared from the study and stops sharing. A formula that's already published doesn't change."))
            }
        }
    }

    private func change(to isOn: Bool) {
        failed = false
        if !isOn {
            Task { await study.stop() }
        } else if study.hasShared {
            Task { failed = !(await study.start(includesPast: false, profile: profile)) }
        } else {
            showsInvite = true
        }
    }
}
