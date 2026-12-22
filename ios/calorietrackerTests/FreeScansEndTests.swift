import Foundation
import Testing
@testable import calorietracker

/// What the paywall says, and when it opens by itself, once the free hosted scans are used up.
@MainActor
struct FreeScansEndTests {
    private func headline(
        needsPlan: Bool = true, left: Int = 0, offersOwnKey: Bool = true, meals: Int = 5
    ) -> PaywallHeadline {
        PaywallHeadline(needsPlan: needsPlan, freeScansLeft: left, offersOwnKey: offersOwnKey, aiMeals: meals)
    }

    @Test func theHeadlineNamesTheMealsOnceThereAreTwo() {
        #expect(headline(meals: 0) == .freeScansDone(meals: nil))
        #expect(headline(meals: 1) == .freeScansDone(meals: nil))
        #expect(headline(meals: 2) == .freeScansDone(meals: 2))
        #expect(headline(meals: 140) == .freeScansDone(meals: 140))
    }

    @Test func everyoneElseSeesThePlansHeadline() {
        #expect(headline(needsPlan: false) == .plans)
        #expect(headline(left: 1) == .plans)
        #expect(headline(offersOwnKey: false) == .plans, "the text points to the own-key link")
    }

    @Test func onlyPhotosAndDescriptionsCountAsLoggedWithAI() {
        let sources: [FoodSource] = [.snapFood, .nutritionLabel, .barcode, .textInput, .manual]
        let entries = sources.map {
            FoodEntry(name: $0.rawValue, calories: 100, protein: 1, carbs: 1, fat: 1, source: $0)
        }
        #expect(PaywallHeadline.aiMealCount(entries) == 3)
        #expect(PaywallHeadline.aiMealCount([]) == 0)
    }

    private func opens(
        before: Int? = 1, now: Int = 0, needsPlan: Bool = true, hasPrices: Bool = true,
        ratingAsked: Bool = false, alreadyDone: Bool = false
    ) -> Bool {
        LastFreeScan.opensPaywall(
            before: before, now: now, needsPlan: needsPlan, hasPrices: hasPrices,
            ratingAsked: ratingAsked, alreadyDone: alreadyDone
        )
    }

    @Test func thePaywallOpensOnceTheLastFreeScanIsLogged() {
        #expect(opens())
        #expect(opens(before: 3))
        #expect(!opens(before: 2, now: 1))
    }

    @Test func itStaysClosedForEveryoneElse() {
        #expect(!opens(before: 0), "ran out in an older version")
        #expect(!opens(before: nil), "nothing was scanned")
        #expect(!opens(needsPlan: AIGate.hostedNeedsPlan(isHosted: false, hasLoadedCustomerInfo: true, hasEntitlement: false)), "own key")
        #expect(!opens(needsPlan: AIGate.hostedNeedsPlan(isHosted: true, hasLoadedCustomerInfo: true, hasEntitlement: true)), "has a plan")
        #expect(!opens(needsPlan: AIGate.hostedNeedsPlan(isHosted: true, hasLoadedCustomerInfo: false, hasEntitlement: false)), "RevenueCat hasn't answered")
        #expect(!opens(hasPrices: false))
        #expect(!opens(ratingAsked: true))
        #expect(!opens(alreadyDone: true))
    }

    /// The text says "Your 3 free scans".
    @Test func theTextNamesTheRightNumberOfFreeScans() {
        #expect(HostedAIConstants.freeActions == 3)
    }
}
