import Testing
import UIKit
@testable import calorietracker

/// The food camera's controls keep clear of each other on every screen shape.
@MainActor @Suite struct FoodCameraLayoutTests {
    @Test(arguments: [
        CGSize(width: 320, height: 568), // iPad Split View and the smallest iPhones
        CGSize(width: 375, height: 667),
        CGSize(width: 375, height: 812),
        CGSize(width: 393, height: 852),
        CGSize(width: 440, height: 956),
        CGSize(width: 466, height: 678), // iPhone Duo, outer screen and both ways round inside
        CGSize(width: 669, height: 951),
        CGSize(width: 951, height: 669),
        CGSize(width: 744, height: 1133), // iPad mini, upright and on its side
        CGSize(width: 1133, height: 744),
        CGSize(width: 1376, height: 1032),
    ])
    func controlsDoNotOverlap(size: CGSize) throws {
        let controller = ARPortionCameraController(title: "Photo 2")
        controller.onBarcode = { _ in }
        controller.loadViewIfNeeded()
        controller.view.frame = CGRect(origin: .zero, size: size)
        controller.view.layoutIfNeeded()

        func frame(_ identifier: String) throws -> CGRect {
            try #require(controller.view.subviews.first { $0.accessibilityIdentifier == identifier }).frame
        }
        let flash = try frame("camera.flash")
        let ar = try frame("camera.ar")
        let mode = try frame("camera.mode")
        let scanFrame = try frame("camera.scanFrame")
        let hint = try frame("camera.scanHint")
        let bar = controller.bottomBar.frame

        for control in [flash, ar, mode] {
            #expect(control.height >= 44)
            #expect(control.minX >= 16 && control.maxX <= size.width - 16)
            #expect(control.maxY <= bar.minY)
        }
        #expect(flash.midY == ar.midY)
        #expect(flash.maxX < ar.minX)
        #expect(mode.maxY < ar.minY)
        // Within the thumb's reach: right above the shutter bar.
        #expect(bar.minY - ar.maxY <= 8)
        #expect(scanFrame.maxY < mode.minY)
        #expect(hint.maxY < scanFrame.minY && hint.minY > 0)
    }

    /// Flash, AR and their icons and padding fit side by side in every language at 320 points.
    @Test func flashAndARFitInOneRowInEveryLanguage() throws {
        let font = UIFont.systemFont(ofSize: 15, weight: .bold)
        let chrome: CGFloat = 14 * 2 + 26 + 6
        for language in Bundle.main.localizations where language != "Base" {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"))
            let bundle = try #require(Bundle(path: path))
            func width(_ key: String) -> CGFloat {
                let text = bundle.localizedString(forKey: key, value: nil, table: "FudCamera") as NSString
                return text.size(withAttributes: [.font: font]).width.rounded(.up) + chrome
            }
            let flash = max(width("Auto"), width("On"), width("Off"))
            #expect(16 + flash + 8 + width("AR") + 16 <= 320, "\(language)")
        }
    }
}
