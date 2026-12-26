import Foundation
import Testing
@testable import calorietracker

@Suite struct FudCameraSettingsTests {
    static func defaults() throws -> UserDefaults {
        let name = "FudCameraSettingsTests.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: name))
        defaults.removePersistentDomain(forName: name)
        return defaults
    }

    @Test func arIsOnUntilTurnedOffAndThenStaysOff() throws {
        let defaults = try Self.defaults()
        #expect(FudCameraSettings.isAREnabled(defaults))
        FudCameraSettings.setAREnabled(false, defaults: defaults)
        #expect(!FudCameraSettings.isAREnabled(defaults))
        FudCameraSettings.setAREnabled(true, defaults: defaults)
        #expect(FudCameraSettings.isAREnabled(defaults))
    }

    @Test func autoDetectIsOffByDefault() throws {
        let defaults = try Self.defaults()
        #expect(!FudCameraSettings.autoDetectsBarcodes(defaults))
        defaults.set(true, forKey: FudCameraSettings.autoDetectBarcodesKey)
        #expect(FudCameraSettings.autoDetectsBarcodes(defaults))
    }

    @Test func tipShowsOnceAndOnlyWhereBarcodeIsOffered() throws {
        let defaults = try Self.defaults()
        #expect(!FudCameraSettings.shouldShowTip(barcodeAvailable: false, defaults: defaults))
        #expect(FudCameraSettings.shouldShowTip(barcodeAvailable: true, defaults: defaults))
        FudCameraSettings.markTipSeen(defaults: defaults)
        #expect(!FudCameraSettings.shouldShowTip(barcodeAvailable: true, defaults: defaults))
    }

    @Test func tipLeavesOutTheARLineWithoutTheSwitch() {
        #expect(FudCameraTipLine.lines(showsARToggle: true) == [.arToggle, .barcodeMode, .autoDetect])
        #expect(FudCameraTipLine.lines(showsARToggle: false) == [.barcodeMode, .autoDetect])
    }

    @Test func photoModeWithARRunsARKitAndOffersEverything() {
        let layout = FudCameraLayout.make(mode: .photo, arSupported: true, arEnabled: true, barcodeAvailable: true, autoDetect: false)
        #expect(layout.mode == .photo)
        #expect(layout.showsARToggle)
        #expect(layout.showsModeSwitcher)
        #expect(layout.usesAR)
        #expect(!layout.watchesForBarcodes)
        #expect(layout.showsShutter)
        #expect(!layout.showsScanFrame)
    }

    @Test func arOffIsThePlainCameraWithTheSwitchStillShown() {
        let layout = FudCameraLayout.make(mode: .photo, arSupported: true, arEnabled: false, barcodeAvailable: true, autoDetect: false)
        #expect(layout.showsARToggle)
        #expect(!layout.usesAR)
    }

    @Test func withoutARSupportThereIsNoSwitch() {
        let layout = FudCameraLayout.make(mode: .photo, arSupported: false, arEnabled: true, barcodeAvailable: true, autoDetect: false)
        #expect(!layout.showsARToggle)
        #expect(!layout.usesAR)
    }

    @Test func barcodeModeScansWithoutARKitOrShutter() {
        let layout = FudCameraLayout.make(mode: .barcode, arSupported: true, arEnabled: true, barcodeAvailable: true, autoDetect: false)
        #expect(layout.mode == .barcode)
        #expect(!layout.usesAR)
        #expect(!layout.showsARToggle)
        #expect(layout.watchesForBarcodes)
        #expect(!layout.showsShutter)
        #expect(layout.showsScanFrame)
        #expect(layout.showsModeSwitcher)
    }

    @Test func autoDetectHidesTheSwitcherAndWatchesInPhotoMode() {
        // A Barcode pick from before Auto-detect was turned on falls back to Photo.
        for requested in [FudCameraMode.photo, .barcode] {
            let layout = FudCameraLayout.make(mode: requested, arSupported: true, arEnabled: true, barcodeAvailable: true, autoDetect: true)
            #expect(layout.mode == .photo)
            #expect(!layout.showsModeSwitcher)
            #expect(layout.watchesForBarcodes)
            #expect(layout.usesAR)
            #expect(layout.showsShutter)
        }
    }

    @Test func camerasWithoutBarcodeNeverWatchOrSwitch() {
        for autoDetect in [false, true] {
            let layout = FudCameraLayout.make(mode: .barcode, arSupported: true, arEnabled: true, barcodeAvailable: false, autoDetect: autoDetect)
            #expect(layout.mode == .photo)
            #expect(!layout.showsModeSwitcher)
            #expect(!layout.watchesForBarcodes)
        }
    }

    @Test func barcodeModeTakesTheFirstRead() {
        var filter = BarcodeSightingFilter()
        #expect(filter.see("4006381333931", at: 0, required: BarcodeSightingFilter.requiredSightings(for: .barcode)) == "4006381333931")
    }

    @Test func autoDetectWaitsForTheSameCodeSeveralTimes() {
        var filter = BarcodeSightingFilter()
        let required = BarcodeSightingFilter.requiredSightings(for: .photo)
        #expect(required == 3)
        #expect(filter.see("123", at: 0, required: required) == nil)
        #expect(filter.see("123", at: 0.2, required: required) == nil)
        #expect(filter.see(" 123 ", at: 0.4, required: required) == "123")
    }

    @Test func autoDetectStartsOverForADifferentOrStaleCode() {
        var filter = BarcodeSightingFilter()
        #expect(filter.see("123", at: 0, required: 3) == nil)
        #expect(filter.see("456", at: 0.1, required: 3) == nil)
        #expect(filter.see("123", at: 0.2, required: 3) == nil)
        #expect(filter.see("123", at: 0.3, required: 3) == nil)
        // The first read is too old by now.
        #expect(filter.see("123", at: 2.0, required: 3) == nil)
        #expect(filter.see("123", at: 2.1, required: 3) == nil)
        #expect(filter.see("123", at: 2.2, required: 3) == "123")
        #expect(filter.see("", at: 2.3, required: 1) == nil)
    }

    @Test func cameraStringsAreTranslatedInEveryLanguage() throws {
        let missing = "\u{0}missing"
        let keys = [
            "AR", "AR portion mode", "Auto-detect barcodes", "Barcode", "Got it", "New in the camera", "Off", "On",
            "Auto", "Flash", "Photo", "Point the camera at a barcode", "Switch to Barcode to scan a product.",
            "Turn AR on or off right here.", "Turn on Auto-detect barcodes in Settings to scan without switching.",
        ]
        let languages = ["ar", "az", "cs", "de", "es", "fr", "hi", "id", "it", "ja", "ko", "nl", "pl", "pt-BR", "ro", "ru", "tr", "uk", "zh-Hans"]
        for language in languages {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for key in keys {
                let value = bundle.localizedString(forKey: key, value: missing, table: "FudCamera")
                #expect(value != missing && !value.isEmpty, "\(language): \(key)")
            }
        }
    }
}
