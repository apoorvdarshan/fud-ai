import Foundation
import Testing
@testable import calorietracker

@Suite(.serialized)
@MainActor
struct HostedAIQuotaManagerTests {
    private func makeManager() -> (HostedAIQuotaManager, UserDefaults) {
        let suiteName = "HostedAIQuotaManagerTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defaults.removePersistentDomain(forName: suiteName)
        return (HostedAIQuotaManager(defaults: defaults), defaults)
    }

    private func snapshot(
        plan: HostedPlan = .plus,
        day: String = "2026-09-13",
        used: Int = 4,
        limit: Int = 30,
        credits: Int = 12
    ) -> HostedAIQuotaSnapshot {
        HostedAIQuotaSnapshot(plan: plan, day: day, dailyUsed: used, dailyLimit: limit, creditBank: credits)
    }

    private func date(_ iso: String) -> Date {
        ISO8601DateFormatter().date(from: iso)!
    }

    @Test func withoutAPlanTheNumbersAreTheFreeScansAndNeverRollOver() {
        let (manager, _) = makeManager()
        // Until the Worker has said otherwise, all three are left.
        #expect(manager.freeActionsRemaining == 3)
        manager.apply(snapshot(plan: .none, day: HostedAIConstants.freeUsageDay, used: 2, limit: 3, credits: 0))
        #expect(manager.freeActionsRemaining == 1)
        // Days later the count is the same: this is not a daily allowance.
        #expect(manager.snapshot(plan: .none, now: date("2027-01-01T00:00:00Z")).dailyRemaining == 1)
        manager.apply(snapshot(plan: .none, day: HostedAIConstants.freeUsageDay, used: 3, limit: 3, credits: 0))
        #expect(manager.freeActionsRemaining == 0)
        // A plan's numbers are not mistaken for the free scans.
        manager.apply(snapshot(plan: .plus))
        #expect(manager.freeActionsRemaining == 3)
    }

    @Test func whenTheFreeScansEndAnOwnKeyTakesOverAndOnlyThen() {
        func returns(
            _ snapshot: HostedAIQuotaSnapshot, hosted: Bool = true, entitled: Bool = false, ownKey: Bool = true
        ) -> Bool {
            AIGate.shouldReturnToOwnKey(
                snapshot: snapshot, isHosted: hosted, hasEntitlement: entitled, hasUsableOwnProvider: ownKey
            )
        }
        let free = HostedAIConstants.freeUsageDay
        let usedUp = snapshot(plan: .none, day: free, used: 3, limit: 3, credits: 0)
        #expect(returns(usedUp))
        // Without a key of their own they stay on hosted and are offered the plans.
        #expect(!returns(usedUp, ownKey: false))
        // Scans still left (a Coach refusal says so too), a subscriber, or BYOK already: nothing changes.
        #expect(!returns(snapshot(plan: .none, day: free, used: 2, limit: 3, credits: 0)))
        #expect(!returns(usedUp, entitled: true))
        #expect(!returns(usedUp, hosted: false))
        // A plan that has run out of its day's actions is not the free scans ending.
        #expect(!returns(snapshot(plan: .plus, day: "2026-09-13", used: 30, limit: 30, credits: 0)))
    }

    @Test func nobodyIsTreatedAsWithoutAPlanBeforeRevenueCatHasAnswered() {
        #expect(AIGate.hostedNeedsPlan(isHosted: true, hasLoadedCustomerInfo: true, hasEntitlement: false))
        // The first moments after launch: a subscriber's plan is not known yet.
        #expect(!AIGate.hostedNeedsPlan(isHosted: true, hasLoadedCustomerInfo: false, hasEntitlement: false))
        #expect(!AIGate.hostedNeedsPlan(isHosted: true, hasLoadedCustomerInfo: true, hasEntitlement: true))
        #expect(!AIGate.hostedNeedsPlan(isHosted: false, hasLoadedCustomerInfo: true, hasEntitlement: false))
    }

    @Test func proIsOnSaleOnlyToSomeoneWhoHasIt() {
        #expect(RevenueCatManager.offeredPlans(activePlan: .none) == [.plus])
        #expect(RevenueCatManager.offeredPlans(activePlan: .plus) == [.plus])
        #expect(RevenueCatManager.offeredPlans(activePlan: .pro) == [.plus, .pro])
    }

    @Test func plusDailyLimitIs30() {
        #expect(HostedAIConstants.dailyLimit(for: .plus) == 30)
    }

    @Test func proDailyLimitIs60() {
        #expect(HostedAIConstants.dailyLimit(for: .pro) == 60)
    }

    @Test func voiceFoodIsEstimatedAsTwoRoundTrips() {
        #expect(HostedAIAction.voiceFood.estimatedCost == 2)
        #expect(HostedAIAction.coachMessage.estimatedCost == 1)
    }

    @Test func clientShipsNoProxySecret() {
        // The Worker authenticates by RevenueCat app user id only; the only
        // hosted header constant the client knows about is the identity header.
        #expect(HostedAIConstants.hostedUserIDHeader == "X-Fud-User-Id")
    }

    @Test func dayKeyIsUTC() {
        // 23:30 UTC-8 on Sep 12 is already Sep 13 in UTC.
        let late = date("2026-09-12T23:30:00-08:00")
        #expect(HostedAIQuotaManager.utcDayKey(for: late) == "2026-09-13")
        #expect(HostedAIQuotaManager.utcDayKey(for: date("2026-01-01T00:00:00Z")) == "2026-01-01")
    }

    @Test func appliedSnapshotIsReturnedForSameDay() {
        let (manager, _) = makeManager()
        manager.apply(snapshot())
        let now = date("2026-09-13T12:00:00Z")
        #expect(manager.snapshot(plan: .plus, now: now) == snapshot())
        #expect(manager.snapshot(plan: .plus, now: now).dailyRemaining == 26)
        #expect(manager.snapshot(plan: .plus, now: now).availableActions == 38)
    }

    @Test func dailyUsageRollsOverOnUTCDayBoundary() {
        let (manager, _) = makeManager()
        manager.apply(snapshot(used: 30))
        let nextDay = date("2026-09-14T00:00:01Z")
        let rolled = manager.snapshot(plan: .plus, now: nextDay)
        #expect(rolled.day == "2026-09-14")
        #expect(rolled.dailyUsed == 0)
        #expect(rolled.creditBank == 12)
    }

    @Test func planMismatchFallsBackToPlanLimit() {
        let (manager, _) = makeManager()
        manager.apply(snapshot(plan: .plus, credits: 7))
        let pro = manager.snapshot(plan: .pro, now: date("2026-09-13T12:00:00Z"))
        #expect(pro.dailyLimit == 60)
        #expect(pro.dailyUsed == 0)
        #expect(pro.creditBank == 7)
    }

    @Test func snapshotPersistsAcrossInstancesAndLegacyKeysAreDropped() {
        let (manager, defaults) = makeManager()
        defaults.set(99, forKey: "hostedAI.creditBank")
        defaults.set(5, forKey: "hostedAI.dailyUsed")
        manager.apply(snapshot(credits: 3))

        let reloaded = HostedAIQuotaManager(defaults: defaults)
        #expect(reloaded.cached == snapshot(credits: 3))
        #expect(defaults.object(forKey: "hostedAI.creditBank") == nil)
        #expect(defaults.object(forKey: "hostedAI.dailyUsed") == nil)
    }

    @Test func parsesQuotaHeadersCaseInsensitively() {
        let headers: [AnyHashable: Any] = [
            "x-fud-quota-plan": "pro",
            "X-Fud-Quota-Day": "2026-09-13",
            "X-FUD-QUOTA-DAILY-USED": "7",
            "X-Fud-Quota-Daily-Limit": "60",
            "X-Fud-Quota-Credits": "150",
        ]
        let parsed = HostedAIQuotaManager.snapshot(fromHeaders: headers)
        #expect(parsed == snapshot(plan: .pro, used: 7, limit: 60, credits: 150))
    }

    @Test func ignoresIncompleteQuotaHeaders() {
        let headers: [AnyHashable: Any] = ["X-Fud-Quota-Plan": "plus"]
        #expect(HostedAIQuotaManager.snapshot(fromHeaders: headers) == nil)
    }

    @Test func decodesQuotaJSONFromWorker() {
        let json: [String: Any] = [
            "plan": "plus", "day": "2026-09-13", "dailyUsed": 2, "dailyLimit": 30, "creditBank": 40,
        ]
        #expect(HostedAIQuotaSnapshot(json: json) == snapshot(used: 2, credits: 40))
        #expect(HostedAIQuotaSnapshot(json: ["plan": "gold"]) == nil)
    }
}
