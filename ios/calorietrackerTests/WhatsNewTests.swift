import Foundation
import Testing
@testable import calorietracker

struct WhatsNewTests {
    @Test func everyoneGetsTheVideoSupportAndDeveloperPages() {
        let everyone: [WhatsNewPage] = [.liveVoice, .support, .developer]
        #expect(WhatsNewPages.pages(access: nil) == everyone)
        #expect(WhatsNewPages.pages(access: WhatsNewAccess(canBuyPlans: false, needsLiveVoiceSetup: false)) == everyone)
    }

    @Test func thePlusEditionOffersPlusOnlyToSomeoneWhoCanBuyIt() {
        let canBuy = WhatsNewAccess(canBuyPlans: true, needsLiveVoiceSetup: false)
        let subscribed = WhatsNewAccess(canBuyPlans: false, needsLiveVoiceSetup: false)
        #expect(WhatsNewPages.pages(access: canBuy, edition: .plus) == [.plusOffer, .support, .developer])
        #expect(WhatsNewPages.pages(access: subscribed, edition: .plus) == [.support, .developer])
        #expect(WhatsNewPages.pages(access: nil, edition: .plus) == [.support, .developer])
    }

    @Test func thePlusEditionLeavesOutWhatWasAlreadyAsked() {
        let canBuy = WhatsNewAccess(canBuyPlans: true, needsLiveVoiceSetup: false)
        let subscribed = WhatsNewAccess(canBuyPlans: false, needsLiveVoiceSetup: false)
        func pages(_ access: WhatsNewAccess?, _ asked: Set<UpdateAsk>) -> [WhatsNewPage] {
            WhatsNewPages.pages(access: access, edition: .plus, asked: asked)
        }
        #expect(pages(canBuy, []) == [.plusOffer, .support, .developer])
        #expect(pages(canBuy, [.follow]) == [.plusOffer, .support])
        #expect(pages(canBuy, [.support]) == [.plusOffer, .developer])
        #expect(pages(canBuy, [.follow, .support]) == [.plusOffer])
        #expect(pages(subscribed, [.follow]) == [.support])
        #expect(pages(subscribed, [.support]) == [.developer])
        #expect(pages(subscribed, [.follow, .support]).isEmpty)
    }

    @Test func aPlusIntroductionWithNothingLeftIsNeverShownEmpty() {
        let both: Set<UpdateAsk> = [.follow, .support]
        let canBuy = WhatsNewAccess(canBuyPlans: true, needsLiveVoiceSetup: false)
        let subscribed = WhatsNewAccess(canBuyPlans: false, needsLiveVoiceSetup: false)
        #expect(WhatsNewPages.plusLaunch(access: canBuy, asked: both) == .show)
        #expect(WhatsNewPages.plusLaunch(access: subscribed, asked: both) == .done)
        // The plans couldn't be checked: the offer is kept for a later launch.
        #expect(WhatsNewPages.plusLaunch(access: nil, asked: both) == .later)
        #expect(WhatsNewPages.plusLaunch(access: nil, asked: [.follow]) == .show)
        #expect(WhatsNewPages.plusLaunch(access: subscribed, asked: []) == .show)
    }

    @Test func thePlusIntroductionWaitsItsTurnAndYearlyIsOfferedOncePerPlanPeriod() {
        #expect(PostUpdatePrompts.shouldIntroducePlus(seen: false, bluetoothScaleIntroSeen: true, shortcutIntroStep: 2))
        #expect(!PostUpdatePrompts.shouldIntroducePlus(seen: false, bluetoothScaleIntroSeen: false, shortcutIntroStep: 2))
        #expect(!PostUpdatePrompts.shouldIntroducePlus(seen: false, bluetoothScaleIntroSeen: true, shortcutIntroStep: 1))
        #expect(!PostUpdatePrompts.shouldIntroducePlus(seen: true, bluetoothScaleIntroSeen: true, shortcutIntroStep: 2))
        let expiry = Date(timeIntervalSince1970: 1_800_000_000)
        #expect(PostUpdatePrompts.shouldOfferYearly(endingExpiry: expiry, shownFor: 0))
        #expect(!PostUpdatePrompts.shouldOfferYearly(endingExpiry: expiry, shownFor: expiry.timeIntervalSince1970))
        #expect(PostUpdatePrompts.shouldOfferYearly(endingExpiry: expiry.addingTimeInterval(30 * 86_400), shownFor: expiry.timeIntervalSince1970))
        #expect(!PostUpdatePrompts.shouldOfferYearly(endingExpiry: nil, shownFor: 0))
    }

    @Test func gettingLiveVoiceFollowsTheVideo() {
        let expected: [WhatsNewPage] = [.liveVoice, .access, .support, .developer]
        #expect(WhatsNewPages.pages(access: WhatsNewAccess(canBuyPlans: true, needsLiveVoiceSetup: false)) == expected)
        #expect(WhatsNewPages.pages(access: WhatsNewAccess(canBuyPlans: false, needsLiveVoiceSetup: true)) == expected)
        #expect(WhatsNewPages.pages(access: WhatsNewAccess(canBuyPlans: true, needsLiveVoiceSetup: true)) == expected)
    }

    @Test @MainActor
    func rateUsesTheNativePromptOnlyWhenNotAskedRecently() throws {
        let suite = "WhatsNewTests.rate.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let now = Date(timeIntervalSince1970: 2_000_000_000)

        #expect(AppRating.shouldUseNativePrompt(now: now, defaults: defaults))
        AppRating.recordNativeRequest(now: now, defaults: defaults)
        #expect(!AppRating.shouldUseNativePrompt(now: now.addingTimeInterval(30 * 86_400), defaults: defaults))
        #expect(AppRating.shouldUseNativePrompt(now: now.addingTimeInterval(123 * 86_400), defaults: defaults))
    }

    @Test @MainActor
    func theUndatedFirstLogPromptCountsAsRecent() throws {
        let suite = "WhatsNewTests.firstLog.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set(true, forKey: ReviewPrompter.promptedKey)

        #expect(!AppRating.shouldUseNativePrompt(now: .now, defaults: defaults))
    }
}
