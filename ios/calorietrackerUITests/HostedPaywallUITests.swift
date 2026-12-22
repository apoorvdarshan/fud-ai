import XCTest

/// The paywall with sample prices (a Simulator run gets none from the store).
final class HostedPaywallUITests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    private func openPaywall(sample: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "--ui-testing", "--ui-testing-reset", "--ui-testing-onboarded", "--ui-testing-paywall-samples",
            "-paywallSample", sample, "-hasSeenHostedUpsell", "1",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
        app.launch()
        let voice = app.buttons["voiceAssistantButton"]
        XCTAssertTrue(voice.waitForExistence(timeout: 10))
        voice.tap()
        let plans = app.buttons["voiceAssistant.access.subscribe"]
        XCTAssertTrue(plans.waitForExistence(timeout: 5))
        plans.tap()
        XCTAssertTrue(app.buttons["hostedPaywall.subscribe"].waitForExistence(timeout: 5))
        return app
    }

    @MainActor
    func testYearlyIsPreselectedAndTheTermsFollowTheOption() {
        let app = openPaywall(sample: "offer")
        let yearly = app.buttons["hostedPaywall.yearly"]
        let monthly = app.buttons["hostedPaywall.monthly"]
        let subscribe = app.buttons["hostedPaywall.subscribe"]

        XCTAssertTrue(yearly.isSelected)
        XCTAssertFalse(monthly.isSelected)
        XCTAssertTrue(yearly.label.contains("$39.99 per year"))
        XCTAssertTrue(yearly.label.contains("Save 63%"))
        XCTAssertEqual(subscribe.label, "Subscribe to Plus")
        XCTAssertTrue(app.staticTexts["$39.99 per year · Renews automatically, cancel anytime."].exists)

        monthly.tap()
        XCTAssertTrue(monthly.isSelected)
        XCTAssertFalse(yearly.isSelected)
        XCTAssertEqual(subscribe.label, "Subscribe to Plus")
        XCTAssertTrue(app.staticTexts["$8.99 per month · Renews automatically, cancel anytime."].exists)

        // Fud AI has no free trial.
        let trial = NSPredicate(format: "label CONTAINS[c] 'trial' OR label CONTAINS[c] '3 days'")
        XCTAssertEqual(app.descendants(matching: .any).matching(trial).count, 0)
    }

    @MainActor
    func testUsedUpFreeScansChangeOnlyTheHeader() {
        let app = openPaywall(sample: "freeDone")
        XCTAssertTrue(app.staticTexts["You've logged 12 meals"].exists)
        XCTAssertTrue(app.staticTexts[
            "Your 3 free scans are used up. Keep going with Plus, or use your own AI key for free."
        ].exists)
        XCTAssertFalse(app.staticTexts["Hosted AI"].exists)
        XCTAssertTrue(app.buttons["hostedPaywall.yearly"].isSelected)
        XCTAssertTrue(app.buttons["hostedPaywall.useOwnKey"].isHittable)
    }

    /// Describes a food on Home. The sample answer uses the last free scan.
    @MainActor
    private func scan(in app: XCUIApplication) {
        let add = app.buttons["home.add"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let describe = app.buttons["Describe Meal"]
        XCTAssertTrue(describe.waitForExistence(timeout: 5))
        describe.tap()
        let text = app.buttons["Text Input"].firstMatch
        XCTAssertTrue(text.waitForExistence(timeout: 5))
        text.tap()
        let description = app.descendants(matching: .any)["food.description"].firstMatch
        XCTAssertTrue(description.waitForExistence(timeout: 5))
        description.tap()
        description.typeText("Oatmeal")
        app.buttons["Analyze"].tap()
        XCTAssertTrue(app.buttons["Log"].waitForExistence(timeout: 10))
    }

    @MainActor
    private func launchBeforeTheLastFreeScan() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "--ui-testing", "--ui-testing-reset", "--ui-testing-onboarded", "--ui-testing-paywall-samples",
            "-paywallSample", "freeDoneShort", "-aiAccessMode", "hosted",
            // Otherwise the first food asks for a rating, and the plans stay away.
            "-didPromptReviewAfterFirstLog", "1",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
        app.launch()
        return app
    }

    @MainActor
    func testLoggingTheLastFreeScanOpensThePlansOnce() {
        let app = launchBeforeTheLastFreeScan()
        scan(in: app)
        let subscribe = app.buttons["hostedPaywall.subscribe"]
        XCTAssertFalse(subscribe.exists, "never on the result screen")
        app.buttons["Log"].tap()

        XCTAssertTrue(subscribe.waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["Your free scans are used up"].exists, "one meal is too few to mention")
        app.buttons["Close"].tap()
        XCTAssertTrue(subscribe.waitForNonExistence(timeout: 5))
        XCTAssertTrue(app.buttons["home.add"].isHittable, "back on Home")

        scan(in: app)
        app.buttons["Log"].tap()
        XCTAssertFalse(subscribe.waitForExistence(timeout: 5), "only once")
    }

    @MainActor
    func testCancellingTheResultOpensNothing() {
        let app = launchBeforeTheLastFreeScan()
        scan(in: app)
        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertFalse(app.buttons["hostedPaywall.subscribe"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["home.add"].isHittable)
    }

    @MainActor
    func testWithoutPlansTheButtonIsOff() {
        let app = openPaywall(sample: "unavailable")
        XCTAssertFalse(app.buttons["hostedPaywall.subscribe"].isEnabled)
        XCTAssertTrue(app.buttons["Try Again"].exists)
        XCTAssertFalse(app.buttons["hostedPaywall.yearly"].exists)
    }

    @MainActor
    func testAnActiveProPlanIsShownButNotForSale() {
        let app = openPaywall(sample: "pro")
        XCTAssertTrue(app.staticTexts["Pro, 60 AI actions every day, Current plan"].exists)
        XCTAssertEqual(app.buttons["hostedPaywall.subscribe"].label, "Subscribe to Plus")
        XCTAssertFalse(app.buttons["hostedPaywall.useOwnKey"].isHittable)
    }
}
