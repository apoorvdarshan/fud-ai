import XCTest

/// The Fud AI camera's controls, on the simulator's drawn stand-in feed (\`--camera-demo\`).
final class FudCameraUITests: XCTestCase {
    @MainActor
    private func makeApp(openCamera: Bool = true) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "--ui-testing", "--ui-testing-reset", "--ui-testing-onboarded",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-WorkoutVectorsBaseURL", "none",
            "--camera-demo",
        ]
        if openCamera { app.launchArguments.append("--camera-demo-open") }
        return app
    }

    @MainActor
    func testTipARSwitchAndBarcodeMode() {
        let app = makeApp()
        app.launch()

        // The one-time tip comes first.
        let dismiss = app.buttons["camera.tip.dismiss"]
        XCTAssertTrue(dismiss.waitForExistence(timeout: 30))
        XCTAssertTrue(app.staticTexts["Turn AR on or off right here."].exists)
        dismiss.tap()
        XCTAssertTrue(dismiss.waitForNonExistence(timeout: 5))

        // AR is on by default and the switch remembers the change.
        let ar = app.buttons["camera.ar"]
        XCTAssertTrue(ar.waitForExistence(timeout: 5))
        XCTAssertEqual(ar.value as? String, "On")
        let flash = app.buttons["camera.flash"]
        XCTAssertEqual(flash.value as? String, "Auto")
        flash.tap()
        XCTAssertEqual(flash.value as? String, "On")
        ar.tap()
        XCTAssertEqual(ar.value as? String, "Off")
        XCTAssertEqual(flash.value as? String, "On")

        // Flash and AR share a row right above the shutter, under the switcher.
        let mode = app.segmentedControls["camera.mode"]
        XCTAssertTrue(mode.exists)
        let flashFrame = flash.frame
        XCTAssertLessThan(flashFrame.maxX, ar.frame.minX)
        XCTAssertLessThanOrEqual(flashFrame.maxY, app.buttons["Take photo"].frame.minY)
        XCTAssertLessThanOrEqual(mode.frame.maxY, flashFrame.minY)

        // Barcode mode: no shutter or AR switch, a scan hint instead.
        mode.buttons["Barcode"].tap()
        XCTAssertTrue(app.staticTexts["Point the camera at a barcode"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Take photo"].exists)
        XCTAssertFalse(ar.exists)
        // The light stays on and in place, and turning it off here keeps the photo's choice.
        XCTAssertEqual(flash.value as? String, "On")
        XCTAssertEqual(flash.frame.minX, flashFrame.minX, accuracy: 1)
        XCTAssertEqual(flash.frame.minY, flashFrame.minY, accuracy: 1)
        flash.tap()
        XCTAssertEqual(flash.value as? String, "Off")
        mode.buttons["Photo"].tap()
        XCTAssertTrue(app.buttons["Take photo"].waitForExistence(timeout: 5))
        XCTAssertEqual(flash.value as? String, "On")
        flash.tap()
        XCTAssertEqual(flash.value as? String, "Off")
        flash.tap()
        XCTAssertEqual(flash.value as? String, "Auto")
        flash.tap()

        // Reopening restores the last selection, even after terminating the app.
        app.terminate()
        app.launchArguments.removeAll { $0 == "--ui-testing-reset" || $0 == "--ui-testing-onboarded" }
        app.launch()
        XCTAssertTrue(ar.waitForExistence(timeout: 30))
        XCTAssertFalse(dismiss.exists)
        XCTAssertEqual(ar.value as? String, "Off")
        XCTAssertEqual(flash.value as? String, "On")
        for expected in ["Off", "Auto"] {
            flash.tap()
            XCTAssertEqual(flash.value as? String, expected)
            app.terminate()
            app.launch()
            XCTAssertTrue(flash.waitForExistence(timeout: 30))
            XCTAssertEqual(flash.value as? String, expected)
        }
    }

    @MainActor
    func testSettingsSwitchesAndAutoDetectHideTheSwitcher() {
        let app = makeApp(openCamera: false)
        app.launch()
        let settings = app.tabBars.buttons["Settings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 30))
        settings.tap()
        let category = app.buttons["settings.category.appPreferences"]
        for _ in 0..<8 where !(category.exists && category.isHittable) { app.swipeUp() }
        category.tap()

        let ar = app.switches["settings.camera.ar"]
        let autoDetect = app.switches["settings.camera.autoDetectBarcodes"]
        for _ in 0..<8 where !(autoDetect.exists && autoDetect.isHittable) { app.swipeUp() }
        XCTAssertTrue(ar.exists)
        XCTAssertEqual(ar.value as? String, "1")
        XCTAssertEqual(autoDetect.value as? String, "0")
        // A slow CI machine can drop a tap made while the list is still settling.
        let turnedOn = NSPredicate(format: "value == '1'")
        for _ in 0..<2 where !turnedOn.evaluate(with: autoDetect) {
            autoDetect.switches.firstMatch.tap()
            _ = XCTWaiter.wait(for: [expectation(for: turnedOn, evaluatedWith: autoDetect)], timeout: 5)
        }
        XCTAssertEqual(autoDetect.value as? String, "1")

        // With Auto-detect on, the camera has no Photo / Barcode switcher.
        app.terminate()
        app.launchArguments.removeAll { $0 == "--ui-testing-reset" || $0 == "--ui-testing-onboarded" }
        app.launchArguments.append("--camera-demo-open")
        app.launch()
        let dismiss = app.buttons["camera.tip.dismiss"]
        XCTAssertTrue(dismiss.waitForExistence(timeout: 30))
        dismiss.tap()
        XCTAssertTrue(app.buttons["camera.ar"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.segmentedControls["camera.mode"].exists)
        XCTAssertTrue(app.buttons["Take photo"].exists)
    }
}
