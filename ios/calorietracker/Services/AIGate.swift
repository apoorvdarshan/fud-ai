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

    /// Hosted is selected and there is no plan: only the free scans can pay for a request.
    static var hostedNeedsPlan: Bool {
        AIModeSettings.isHosted && !RevenueCatManager.shared.hasHostedEntitlement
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
        if shouldReturnToOwnKey(
            snapshot: snapshot,
            isHosted: AIModeSettings.isHosted,
            hasEntitlement: RevenueCatManager.shared.hasHostedEntitlement,
            hasUsableOwnProvider: AIProviderSettings.hasUsableOwnProvider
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
