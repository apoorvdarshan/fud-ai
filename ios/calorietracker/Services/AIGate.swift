//
//  AIGate.swift
//  calorietracker
//

import Foundation

/// Central gate for BYOK vs Hosted AI mode.
enum AIModeSettings {
    static let modeKey = "aiAccessMode"

    static var mode: AIMode {
        get {
            guard let raw = UserDefaults.standard.string(forKey: modeKey),
                  let value = AIMode(rawValue: raw) else {
                return .byok
            }
            return value
        }
        set { UserDefaults.standard.set(newValue.rawValue, forKey: modeKey) }
    }

    static var isHosted: Bool { mode == .hosted }
}

/// Hosted quota is enforced by the Worker (see `web/hosted-ai-ledger.ts`): every
/// upstream round-trip is metered server-side against the subscriber's daily
/// pool and credit bank, and exhausted quota surfaces as
/// `HostedAIQuotaError.quotaExceeded` from `HostedAIService`. The client only
/// short-circuits the obvious local cases (BYOK mode, no entitlement) so users
/// get the paywall without a network round-trip.
@MainActor
enum AIGate {
    static func requireHostedEntitlement() throws {
        guard AIModeSettings.isHosted else { return }
        // Without a plan there are a few free actions; the Worker has the last word on them.
        guard RevenueCatManager.shared.hasHostedEntitlement
                || HostedAIQuotaManager.shared.freeActionsRemaining > 0 else {
            throw HostedAIQuotaError.noActiveSubscription
        }
    }

    /// Hosted is selected and RevenueCat has answered that there is no plan: only the
    /// free scans can pay for a request. Until it has answered (the first moments after
    /// launch, or offline with nothing cached) this is false, so a subscriber is never
    /// treated as someone without a plan; the Worker decides then.
    static var hostedNeedsPlan: Bool {
        hostedNeedsPlan(
            isHosted: AIModeSettings.isHosted,
            hasLoadedCustomerInfo: RevenueCatManager.shared.hasLoadedCustomerInfo,
            hasEntitlement: RevenueCatManager.shared.hasHostedEntitlement
        )
    }

    nonisolated static func hostedNeedsPlan(isHosted: Bool, hasLoadedCustomerInfo: Bool, hasEntitlement: Bool) -> Bool {
        isHosted && hasLoadedCustomerInfo && !hasEntitlement
    }

    /// Whether the user's own provider can take over as it is set up: the key or
    /// endpoint it needs is saved, and a model that runs on the phone is still downloaded.
    static var ownProviderReady: Bool {
        guard AIProviderSettings.hasUsableOwnProvider else { return false }
        let provider = AIProviderSettings.selectedProvider
        if provider.localGemmaVariant != nil {
            return Gemma4LocalModelManager.manager(for: provider).isDownloaded
        }
        return true
    }

    /// Whether work the user did not start (weekly Adaptive Goals) may go to hosted:
    /// only with a plan RevenueCat has confirmed, so it never spends a free scan.
    /// RevenueCat is given the chance to answer first, so a subscriber's run in the
    /// first moments after launch is not skipped.
    static func hostedPlanConfirmedForAutomaticWork() async -> Bool {
        if !RevenueCatManager.shared.hasLoadedCustomerInfo {
            _ = await RevenueCatManager.shared.refreshCustomerInfo()
        }
        return RevenueCatManager.shared.hasLoadedCustomerInfo && RevenueCatManager.shared.hasHostedEntitlement
    }

    /// Whether AI goes back to the user's own key: the Worker has just said the free
    /// scans of someone without a plan are used up, and their own provider is set up.
    /// Their next scan then simply runs on their key. Without one, hosted stays
    /// selected and the plans are offered.
    nonisolated static func shouldReturnToOwnKey(
        snapshot: HostedAIQuotaSnapshot,
        isHosted: Bool,
        hasEntitlement: Bool,
        hasUsableOwnProvider: Bool
    ) -> Bool {
        snapshot.plan == .none && snapshot.day == HostedAIConstants.freeUsageDay && snapshot.dailyRemaining == 0
            && isHosted && !hasEntitlement && hasUsableOwnProvider
    }

    /// Called with every quota snapshot the Worker sends.
    static func noteQuota(_ snapshot: HostedAIQuotaSnapshot) {
        // Not before RevenueCat has answered: a subscriber is never moved off hosted.
        if shouldReturnToOwnKey(
            snapshot: snapshot,
            isHosted: AIModeSettings.isHosted,
            hasEntitlement: RevenueCatManager.shared.hasHostedEntitlement || !RevenueCatManager.shared.hasLoadedCustomerInfo,
            hasUsableOwnProvider: ownProviderReady
        ) {
            AIModeSettings.mode = .byok
        }
    }

    static func runWithHostedQuota<T>(
        _ action: HostedAIAction,
        _ work: () async throws -> T
    ) async throws -> T {
        try requireHostedEntitlement()
        return try await work()
    }
}
