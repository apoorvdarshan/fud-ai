import Foundation
import Testing
@testable import calorietracker

/// What the paywall works out from the store's prices.
@MainActor
struct HostedPaywallTests {
    @Test func theSaveTagComparesTheYearWithTwelveMonths() {
        #expect(HostedPaywallView.savingsPercent(monthly: 8.99, yearly: 39.99) == 63)
        #expect(HostedPaywallView.savingsPercent(monthly: 10, yearly: 60) == 50)
    }

    @Test func aSavingTooSmallToMentionHasNoTag() {
        #expect(HostedPaywallView.savingsPercent(monthly: 10, yearly: 114) == 5)
        #expect(HostedPaywallView.savingsPercent(monthly: 10, yearly: 116) == nil)
        #expect(HostedPaywallView.savingsPercent(monthly: 10, yearly: 120) == nil)
        #expect(HostedPaywallView.savingsPercent(monthly: 10, yearly: 150) == nil, "the year costs more")
        #expect(HostedPaywallView.savingsPercent(monthly: 0, yearly: 0) == nil, "no price")
    }

    /// RevenueCat is never set up in tests. Asking it for anything used to stop the app.
    @Test func withoutRevenueCatHostedCallsFailInsteadOfCrashing() async {
        #expect(await RevenueCatManager.shared.appUserID() == nil)
        await #expect(throws: HostedAIServiceError.self) {
            _ = try await HostedAIService.fetchQuota(forceRefresh: false)
        }
        await #expect(throws: HostedAIServiceError.self) {
            try await RevenueCatManager.shared.restorePurchases()
        }
    }

    #if DEBUG && targetEnvironment(simulator)
    @Test func samplePricesNeedTheirLaunchArgument() {
        #expect(HostedPaywallSample.current == nil)
    }

    @Test func aStoreAnswerMapsToOneYearlyAndOneMonthlyOption() {
        let periods = HostedPaywallSample.offer.packages(for: .plus).map { HostedBillingPeriod(package: $0) }
        #expect(periods == [.monthly, .yearly, nil, nil, nil], "credit packs are no billing period")
    }
    #endif
}
