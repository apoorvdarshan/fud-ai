//
//  HostedAIConstants.swift
//  calorietracker
//
//  Product IDs, entitlements, and hosted AI limits for Fud AI v7.
//

import Foundation

enum HostedAIConstants {
    // MARK: - Entitlements (RevenueCat)

    static let plusEntitlementID = "plus"
    static let proEntitlementID = "pro"

    // MARK: - Subscriptions

    static let plusMonthlyProductID = "com.apoorvdarshan.calorietracker.plus.monthly"
    static let plusYearlyProductID = "com.apoorvdarshan.calorietracker.plus.yearly"
    static let proMonthlyProductID = "com.apoorvdarshan.calorietracker.pro.monthly"
    static let proYearlyProductID = "com.apoorvdarshan.calorietracker.pro.yearly"

    static let subscriptionProductIDs: [String] = [
        plusMonthlyProductID,
        plusYearlyProductID,
        proMonthlyProductID,
        proYearlyProductID,
    ]

    // MARK: - Credit packs (consumables)

    static let credits50ProductID = "com.apoorvdarshan.calorietracker.credits.50"
    static let credits150ProductID = "com.apoorvdarshan.calorietracker.credits.150"
    static let credits400ProductID = "com.apoorvdarshan.calorietracker.credits.400"

    static let creditProductIDs: [String] = [
        credits50ProductID,
        credits150ProductID,
        credits400ProductID,
    ]

    static func creditAmount(for productID: String) -> Int? {
        switch productID {
        case credits50ProductID: 50
        case credits150ProductID: 150
        case credits400ProductID: 400
        default: nil
        }
    }

    // MARK: - Tips (iOS — unchanged; see TipJarView.swift)

    static let tipProductIDs: [String] = [
        "com.apoorvdarshan.calorietracker.tip.snack",
        "com.apoorvdarshan.calorietracker.tip.proteinshake",
        "com.apoorvdarshan.calorietracker.tip.lunch",
        "com.apoorvdarshan.calorietracker.tip.feast",
        "com.apoorvdarshan.calorietracker.tip.supporter",
    ]

    // MARK: - Free actions

    /// Hosted actions someone without a plan gets, once. Matches the Worker's
    /// `HOSTED_AI_FREE_ACTIONS`; the Worker is what enforces it.
    static let freeActions = 3
    /// The "day" the Worker counts free actions under. It is not a date and never rolls over.
    static let freeUsageDay = "free-scans"

    // MARK: - Daily limits

    static let plusDailyLimit = 30
    static let proDailyLimit = 60

    static func dailyLimit(for plan: HostedPlan) -> Int {
        switch plan {
        case .pro: proDailyLimit
        case .plus: plusDailyLimit
        case .none: 0
        }
    }

    // MARK: - Hosted proxy

    /// Production hosted path on fud-ai.app. Override in debug via UserDefaults if needed.
    static let hostedAIBaseURL = "https://fud-ai.app/api/hosted-ai/v1"

    /// The app ships no proxy secret. Requests identify the subscriber with the
    /// RevenueCat app user id (`X-Fud-User-Id`); the Worker verifies the plan
    /// with RevenueCat server-side and meters usage in its own ledger.
    static let hostedUserIDHeader = "X-Fud-User-Id"

    // MARK: - Photos per request

    /// Meal photos one hosted request may carry on the free scans (no plan).
    nonisolated static let freeScanMaxImages = 3
    /// With Plus or Pro: the app's usual limit (`AIProvider.defaultMealPhotoLimit`), the same
    /// as with the user's own key.
    nonisolated static let planMaxImages = 10

    /// Photos one hosted request may carry. The Worker applies the same limits to the plan
    /// it verified and refuses a larger set before spending anything.
    nonisolated static func maxImages(hasPlan: Bool) -> Int {
        hasPlan ? planMaxImages : freeScanMaxImages
    }

    /// `maxImages(hasPlan:)` for the plan RevenueCat reports now. Until it has answered (the
    /// first moments after launch) no plan is known and the free scans' limit applies; it
    /// loads its cached customer info at launch, so a subscriber gets the plan's limit at once.
    static var maxImagesForCurrentPlan: Int {
        maxImages(hasPlan: RevenueCatManager.shared.hasHostedEntitlement)
    }
}

enum HostedPlan: String, Codable, CaseIterable {
    case none
    case plus
    case pro

    var displayName: String {
        switch self {
        case .none: String(localized: "None")
        case .plus: String(localized: "Plus")
        case .pro: String(localized: "Pro")
        }
    }
}

enum AIMode: String, CaseIterable, Identifiable {
    case byok
    case hosted

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .byok: String(localized: "BYOK")
        case .hosted: String(localized: "Hosted (Plus/Pro)")
        }
    }
}

enum HostedAIAction: Equatable {
    case photoFood
    case textFood
    case voiceFood
    case ingredientAI
    case reprocessMeal
    case whatIf
    case missingNutrients
    case allergensLab
    case siriFood
    case coachMessage
    case workoutAI
    case manualRecalculateGoals(llmCalls: Int)
    case hostedSTT

    /// Expected number of hosted round-trips for this action, for UI copy only.
    /// The Worker is the source of truth and meters every upstream call as 1
    /// (so a coach message that needs several tool rounds costs several actions).
    var estimatedCost: Int {
        switch self {
        case .voiceFood: 2
        case .manualRecalculateGoals(let llmCalls): max(1, llmCalls)
        default: 1
        }
    }

    /// Adaptive Goals and onboarding first calc are never metered.
    var isMetered: Bool { true }
}

enum HostedAIQuotaError: LocalizedError, Equatable {
    case notHostedMode
    case noActiveSubscription
    case quotaExceeded(remainingDaily: Int, creditBank: Int)
    case rateLimited

    var errorDescription: String? {
        switch self {
        case .notHostedMode:
            return nil
        case .noActiveSubscription:
            return String(localized: "Your free scans are used up. Subscribe to Plus, or switch to your own key in Settings → AI Access.")
        case .quotaExceeded:
            return String(localized: "You're out of hosted AI actions for today. Buy credits, upgrade, or switch to BYOK.")
        case .rateLimited:
            return String(localized: "Hosted AI is busy. Please wait a moment and try again.")
        }
    }
}
