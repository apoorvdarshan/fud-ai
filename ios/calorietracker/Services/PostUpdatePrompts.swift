import SwiftUI

/// Public community links shared by the About section and the one-time
/// "Meet the developer" prompt so the URLs live in exactly one place.
enum FudAILinks {
    private static let socialUsername = "fudaiapp"
    static let socialHandle = "@\(socialUsername)"
    static let x = URL(string: "https://x.com/\(socialUsername)")!
    static let instagram = URL(string: "https://www.instagram.com/\(socialUsername)/")!
    static let discord = URL(string: "https://discord.gg/Py4VrFctP3")!
    static let productHunt = URL(string: "https://www.producthunt.com/products/fud-ai")!
    static let appStore = URL(string: "https://apps.apple.com/us/app/fud-ai-calorie-tracker/id6758935726")!
}

/// What more than one update popup asks of the person. Each is asked once across all of
/// them, by whichever popup gets there first. Settings and About don't take part.
nonisolated enum UpdateAsk: CaseIterable, Sendable {
    /// The X, Instagram and Discord links.
    case follow
    /// The tip jar.
    case support
}

/// The Hosted Plans invitation is for existing users only. Legacy markers are
/// kept for onboarding/storage compatibility, not to gate the 9.0 invitation.
enum PostUpdatePrompts {
    /// Versioned so the Hosted AI upsell is deliberately re-armed once for users who already
    /// dismissed it (the previous unversioned key was consumed the moment the alert was shown).
    /// Bump the suffix only when the upsell should fire again.
    static let hostedUpsellSeenKey = "hasSeenHostedUpsellPrompt.9.0"
    /// Named "completed" (not "seen") so only Done counts — opening Instagram must not consume it.
    static let meetDeveloperSeenKey = "hasCompletedMeetDeveloperPrompt"
    /// Separate from Meet the developer so people who already tapped Done still get the launch-day sheet.
    static let productHuntLaunchPromptSeenKey = "hasSeenProductHuntLaunchPrompt.2026-09-29"
    /// The Mascot Café video invite. Set when it closes or its video ends.
    static let mascotCafeSeenKey = "hasSeenMascotCafeWelcome"
    static let followAskedKey = "updateIntro.followAsked"
    static let supportAskedKey = "updateIntro.supportAsked"
    /// The offer to turn on "I work out outside Fud AI". Set only by its own buttons, or when
    /// it has nothing to offer, so a killed app shows it again on the next launch.
    static let outsideWorkoutsSeenKey = "updateIntro.outsideWorkouts.seen"
    /// The choice of how Home shows the deficit (#854). Set only by its own button.
    static let homeDeficitSeenKey = "updateIntro.homeDeficit.seen"
    /// "How workout calories count". Set only by its own buttons, like the offer above.
    static let workoutCaloriesSeenKey = "updateIntro.workoutCalories.seen"
    /// The Live Voice "What's new" pop-up. Set only when it is finished, so a swipe,
    /// a system tear-down or a killed app shows it again on the next launch.
    static let shortcutIntroStepKey = "updateIntro.homeShortcuts.step"
    static let whatsNewSeenKey = "hasSeenWhatsNew.liveVoice"
    /// The Bluetooth scale introduction. Set only by its own buttons, so a killed
    /// app shows it again on the next launch.
    static let bluetoothScaleIntroSeenKey = "updateIntro.bluetoothScale.seen"

    /// The Plus introduction (free scans, support, follow). Set only when it is
    /// finished, so a killed app shows it again on the next launch.
    static let plusIntroSeenKey = "updateIntro.plus.seen"
    /// The expiry of the monthly plan the "switch to yearly" note was last shown for.
    static let renewalOfferShownForKey = "renewalOffer.shownForExpiry"

    /// The Mascot Café invite is for people who had already set up the app when it launched.
    static func shouldInviteToMascotCafe(onboarded: Bool, seen: Bool) -> Bool {
        onboarded && !seen
    }

    private static func askedKey(_ ask: UpdateAsk) -> String {
        switch ask {
        case .follow: followAskedKey
        case .support: supportAskedKey
        }
    }

    /// The asks some popup has already put on screen. A popup reads this once, as it opens,
    /// so its own pages stay put while the person looks at them.
    static func asked(_ defaults: UserDefaults = .standard) -> Set<UpdateAsk> {
        Set(UpdateAsk.allCases.filter { defaults.bool(forKey: askedKey($0)) })
    }

    /// Called when a popup puts the ask on screen.
    static func markAsked(_ ask: UpdateAsk, _ defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: askedKey(ask))
    }

    /// The Home shortcuts introduction's step: 0 explains them, 1 asks to follow and tip,
    /// 2 is done. Step 1 counts as done when other popups already asked both.
    static func settledShortcutStep(_ step: Int, asked: Set<UpdateAsk>) -> Int {
        step == 1 && asked.isSuperset(of: UpdateAsk.allCases) ? 2 : step
    }

    nonisolated enum OutsideWorkoutsOffer: Equatable {
        case show
        /// Nothing to offer this person: it counts as seen, and the launch goes on.
        case markSeen
        /// Already seen, or their saved workouts can't be read: the launch goes on, nothing is saved.
        case skip
    }

    /// Offers "I work out outside Fud AI" to someone who has it off and has no workout in the
    /// Fud AI diary in the last 30 days, today included. A day counts as it does in the weekly
    /// recap: a calculated workout, sets with reps or a saved timer.
    static func outsideWorkoutsOffer(
        seen: Bool, settingOn: Bool, workoutsReadable: Bool,
        dayPlans: [String: StrengthWorkoutDayPlan], sessions: [StrengthWorkoutSession],
        now: Date = .now, calendar: Calendar = .current
    ) -> OutsideWorkoutsOffer {
        if seen { return .skip }
        if settingOn { return .markSeen }
        let today = calendar.startOfDay(for: now)
        guard workoutsReadable, let first = calendar.date(byAdding: .day, value: -29, to: today) else { return .skip }
        let workoutDays = WeeklyRecap.workoutDays(
            in: first...today, dayPlans: dayPlans, sessions: sessions, calendar: calendar
        )
        return workoutDays.isEmpty ? .show : .markSeen
    }

    nonisolated enum UpdateIntro: Equatable {
        case outsideWorkouts, homeDeficit, workoutCalories, shortcuts, bluetoothScale
        /// The Plus introduction, then the note about yearly.
        case plus
    }

    /// The one introduction a launch may open once Wrapped has nothing to show.
    static func nextIntro(
        outsideWorkouts: OutsideWorkoutsOffer, homeDeficitSeen: Bool, workoutCaloriesSeen: Bool,
        shortcutIntroStep: Int, bluetoothScaleIntroSeen: Bool
    ) -> UpdateIntro {
        if outsideWorkouts == .show { return .outsideWorkouts }
        if !homeDeficitSeen { return .homeDeficit }
        if !workoutCaloriesSeen { return .workoutCalories }
        if shortcutIntroStep < 2 { return .shortcuts }
        if shouldIntroduceBluetoothScale(seen: bluetoothScaleIntroSeen, shortcutIntroStep: shortcutIntroStep) {
            return .bluetoothScale
        }
        return .plus
    }

    /// The Plus introduction comes after the Bluetooth scale one: one sheet per launch.
    static func shouldIntroducePlus(seen: Bool, bluetoothScaleIntroSeen: Bool, shortcutIntroStep: Int) -> Bool {
        !seen && bluetoothScaleIntroSeen && shortcutIntroStep >= 2
    }

    /// Someone who turned off a monthly plan's renewal is told about yearly once per plan period.
    static func shouldOfferYearly(endingExpiry: Date?, shownFor: Double) -> Bool {
        guard let endingExpiry else { return false }
        return abs(endingExpiry.timeIntervalSince1970 - shownFor) > 1
    }

    static var hasSeenProductHuntLaunchPrompt: Bool {
        get { UserDefaults.standard.bool(forKey: productHuntLaunchPromptSeenKey) }
        set { UserDefaults.standard.set(newValue, forKey: productHuntLaunchPromptSeenKey) }
    }

    /// Called when onboarding completes so a brand-new user is never treated as
    /// an "existing user who just updated". The follow and support asks stay open: Wrapped
    /// may still make them once.
    static func markAllSeenForFreshInstall(_ defaults: UserDefaults = .standard) {
        defaults.set(2, forKey: shortcutIntroStepKey)
        for key in [
            mascotCafeSeenKey, outsideWorkoutsSeenKey, homeDeficitSeenKey, workoutCaloriesSeenKey, bluetoothScaleIntroSeenKey,
            plusIntroSeenKey, hostedUpsellSeenKey, meetDeveloperSeenKey, whatsNewSeenKey,
        ] {
            defaults.set(true, forKey: key)
        }
    }

    /// An active Plus/Pro entitlement suppresses the invite, regardless of AI mode.
    /// A saved Hosted selection can outlive a subscription and does not suppress it.
    ///
    /// Also gated on RevenueCat actually resolving purchasable Plus/Pro packages: while the
    /// IAPs are not live the offerings come back empty, and showing the alert would only
    /// dead-end on "Plans are unavailable right now." In that case the prompt is left
    /// unconsumed so it appears once the plans go live.
    @MainActor
    static var isHostedUpsellEligible: Bool {
        shouldOfferHostedUpgrade(
            hasEntitlement: RevenueCatManager.shared.hasHostedEntitlement,
            hasPurchasablePlans: RevenueCatManager.shared.hasPurchasableHostedPlans
        )
    }

    static func shouldOfferHostedUpgrade(hasEntitlement: Bool, hasPurchasablePlans: Bool) -> Bool {
        !hasEntitlement && hasPurchasablePlans
    }

    /// The Bluetooth scale introduction is shown once, on a launch that has no
    /// earlier introduction left to show: one sheet per launch.
    static func shouldIntroduceBluetoothScale(seen: Bool, shortcutIntroStep: Int) -> Bool {
        !seen && shortcutIntroStep >= 2
    }
}

/// Friendly one-time sheet pointing existing users at the developer's socials
/// and the Product Hunt page. Links reuse `FudAILinks` (same as About).
/// Stays up while opening socials — only `onDone` (Done button) dismisses it.
struct MeetDeveloperSheet: View {
    var onDone: () -> Void
    @Environment(\.openURL) private var openURL

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(spacing: 10) {
                        Image("onboardingLogo")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 56, height: 56)
                            .accessibilityHidden(true)
                        Text("Hi, I'm Apoorv 👋")
                            .font(.system(.title3, design: .rounded, weight: .bold))
                        Text("I build Fud AI on my own, in the open. Come say hi, share feedback, or just follow along — it genuinely helps.")
                            .font(.system(.subheadline, design: .rounded))
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
                }

                Section {
                    linkRow("Follow on X", systemImage: "at", url: FudAILinks.x, handle: FudAILinks.socialHandle)
                    linkRow("Follow on Instagram", systemImage: "camera.fill", url: FudAILinks.instagram, handle: FudAILinks.socialHandle)
                    linkRow("Join Discord", systemImage: "bubble.left.and.bubble.right.fill", url: FudAILinks.discord)
                    linkRow("Vote on Product Hunt", systemImage: "hand.thumbsup.fill", url: FudAILinks.productHunt)
                }
                .listRowBackground(AppColors.appCard)
            }
            .navigationTitle("Meet the developer")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done", action: onDone)
                }
            }
        }
        .presentationDetents([.medium, .large])
        // Swipe-down must not count as "seen" — only Done closes the prompt.
        .interactiveDismissDisabled()
    }

    private func linkRow(_ title: LocalizedStringKey, systemImage: String, url: URL, handle: String? = nil) -> some View {
        // Button + openURL keeps the sheet up when jumping to Instagram/X/etc.
        // (SwiftUI `Link` can dismiss the presenting sheet when leaving the app.)
        Button {
            openURL(url)
        } label: {
            Label {
                VStack(alignment: .leading) {
                    Text(title)
                    if let handle {
                        Text(verbatim: handle)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            } icon: {
                Image(systemName: systemImage)
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .tint(.primary)
    }
}

/// One-time launch-day sheet. Shows during the Product Hunt window even if Meet the developer was already dismissed.
struct ProductHuntLaunchSheet: View {
    var onVote: () -> Void
    var onNotNow: () -> Void
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 16) {
            Image("onboardingLogo")
                .resizable()
                .scaledToFit()
                .frame(width: 56, height: 56)
                .accessibilityHidden(true)
            Text("Fud AI is live on Product Hunt")
                .font(.system(.title3, design: .rounded, weight: .bold))
                .multilineTextAlignment(.center)
            Text("We just launched. A vote helps more people find Fud AI.")
                .font(.system(.subheadline, design: .rounded))
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            Button {
                openURL(FudAILinks.productHunt)
                onVote()
            } label: {
                Text("Vote on Product Hunt")
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 50)
                    .background(AppColors.calorie, in: RoundedRectangle(cornerRadius: 14))
            }
            Button("Not now", action: onNotNow)
                .font(.system(.body, design: .rounded, weight: .semibold))
                .foregroundStyle(.secondary)
        }
        .padding(24)
        .presentationDetents([.medium])
        .interactiveDismissDisabled()
    }
}
