import UIKit

// What happens when someone without a plan uses their last free hosted scan: the paywall gets
// its own headline, and opens by itself once, after the food of that scan is logged on Home.

/// What the top of the paywall says.
enum PaywallHeadline: Equatable {
    case plans
    /// The free scans are used up. `meals` is how many meals were logged with AI, nil when too
    /// few to mention.
    case freeScansDone(meals: Int?)

    /// - Parameters:
    ///   - needsPlan: RevenueCat has answered that there is no plan.
    ///   - offersOwnKey: the paywall shows the way out to an own key, which the text mentions.
    ///   - aiMeals: `aiMealCount` of the diary, only asked for when it is shown.
    init(needsPlan: Bool, freeScansLeft: Int, offersOwnKey: Bool, aiMeals: @autoclosure () -> Int) {
        guard needsPlan, freeScansLeft <= 0, offersOwnKey else {
            self = .plans
            return
        }
        let meals = aiMeals()
        self = .freeScansDone(meals: meals >= 2 ? meals : nil)
    }

    /// Meals logged with AI, from a photo or a description.
    static func aiMealCount(_ entries: [FoodEntry]) -> Int {
        entries.count { entry in
            switch entry.source {
            case .snapFood, .nutritionLabel, .textInput: true
            case .barcode, .manual: false
            }
        }
    }
}

/// Follows one scan on Home, from its start until the add-food screens are closed, to see
/// whether it used the last free one.
struct LastFreeScan {
    static let handledKey = "hostedAI.lastFreeScanHandled"

    /// Free scans left when the scan started; nil when nothing was scanned.
    private var before: Int?
    private var asksForRating = false
    private var isLogged = false

    /// Someone who ran out earlier starts at 0, so never again.
    static func wasUsed(before: Int?, now: Int) -> Bool {
        (before ?? 0) > 0 && now <= 0
    }

    /// Whether the paywall opens by itself after the food of the scan is logged.
    /// - Parameters:
    ///   - needsPlan: `AIGate.hostedNeedsPlan`: false on an own key, with a plan, and before
    ///     RevenueCat has answered.
    ///   - hasPrices: the plans are loaded; it never opens to a spinner.
    ///   - ratingAsked: logging this food also asks for a rating, and only one of them may show.
    static func opensPaywall(
        before: Int?, now: Int, needsPlan: Bool, hasPrices: Bool, ratingAsked: Bool, alreadyDone: Bool
    ) -> Bool {
        wasUsed(before: before, now: now) && needsPlan && hasPrices && !ratingAsked && !alreadyDone
    }

    mutating func scanStarted(usesAI: Bool) {
        self = LastFreeScan()
        guard usesAI, AIModeSettings.isHosted else { return }
        before = HostedAIQuotaManager.shared.freeActionsRemaining
        // ReviewPrompter asks after the very first food.
        asksForRating = !UserDefaults.standard.bool(forKey: ReviewPrompter.promptedKey)
        // The prices have to be there by the time the food is logged.
        if Self.needsPlan, !Self.hasPrices {
            Task { await RevenueCatManager.shared.loadOfferings() }
        }
    }

    mutating func foodLogged() {
        isLogged = true
    }

    /// The add-food screens are closed; true when the paywall opens now. This moment comes
    /// once, whether or not the plans can show then: the next try shows the same paywall.
    mutating func screensClosed(defaults: UserDefaults = .standard) -> Bool {
        let scan = self
        self = LastFreeScan()
        let now = HostedAIQuotaManager.shared.freeActionsRemaining
        guard scan.isLogged, Self.wasUsed(before: scan.before, now: now) else { return false }
        defer { defaults.set(true, forKey: Self.handledKey) }
        return Self.opensPaywall(
            before: scan.before, now: now, needsPlan: Self.needsPlan, hasPrices: Self.hasPrices,
            ratingAsked: scan.asksForRating, alreadyDone: defaults.bool(forKey: Self.handledKey)
        )
    }

    /// A sheet, an alert, a popover or the camera is up, in any of the app's windows, or the app
    /// isn't in front.
    static var isScreenTaken: Bool {
        UIApplication.shared.applicationState != .active
            || UIApplication.shared.connectedScenes
                .compactMap { $0 as? UIWindowScene }
                .flatMap(\.windows)
                .contains { $0.rootViewController?.presentedViewController != nil }
    }

    private static var needsPlan: Bool {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return AIModeSettings.isHosted && sample.activePlan == .none }
        #endif
        return AIGate.hostedNeedsPlan
    }

    private static var hasPrices: Bool {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return !sample.packages(for: .plus).isEmpty }
        #endif
        return RevenueCatManager.shared.hasPurchasableHostedPlans
    }
}
