import Foundation
import RevenueCat

/// What to offer when the person's own AI ran out of its limit: another model of their own, or
/// Fud AI's. Other errors, and people who already use Fud AI's AI, get nothing.
struct AILimitHelp: Equatable {
    enum Hosted {
        /// The plans screen.
        case plans
        /// They have a plan and only need to switch.
        case access
    }

    /// Where "Add a Backup" goes on the AI Models page.
    let target: SettingsTarget
    /// Nil when plans can't be bought here.
    let hosted: Hosted?

    static func ways(for error: Error, group: AIModelGroup, isHosted: Bool, hasPlan: Bool, canBuyPlans: Bool) -> AILimitHelp? {
        guard !isHosted, AIErrorKind(error)?.isLimit == true else { return nil }
        return AILimitHelp(target: group == .text ? .text : .top, hosted: hasPlan ? .access : canBuyPlans ? .plans : nil)
    }

    static func current(for error: Error, photos: Int) async -> AILimitHelp? {
        let plans = RevenueCatManager.shared
        func ways() -> AILimitHelp? {
            var canBuyPlans = Purchases.isConfigured && plans.hasPurchasableHostedPlans
            #if DEBUG && targetEnvironment(simulator)
            if HostedPaywallSample.current != nil { canBuyPlans = true }
            #endif
            return self.ways(
                for: error, group: AIProviderSettings.group(photos: photos), isHosted: AIModeSettings.isHosted,
                hasPlan: plans.hasHostedEntitlement, canBuyPlans: canBuyPlans
            )
        }
        guard let help = ways(), help.hosted == nil, Purchases.isConfigured else { return ways() }
        // Ask the store once, but don't hold the message back for long.
        var isLoaded = false
        Task {
            await plans.loadOfferings()
            isLoaded = true
        }
        for _ in 0..<20 where !isLoaded { try? await Task.sleep(for: .milliseconds(100)) }
        return ways()
    }

    func addBackup() {
        VoiceAssistantNavigator.shared.show(.settings, settingsSection: .aiProviders, settingsTarget: target)
    }
}
