@preconcurrency import AVFoundation
import Foundation

/// What the Fud AI camera is pointed at: a meal to photograph or a barcode to look up.
nonisolated enum FudCameraMode: String, Sendable {
    case photo
    case barcode
}

/// The camera's stored choices. The AR switch in the camera and the one in Settings
/// read and write the same value, so either place changes both.
nonisolated enum FudCameraSettings {
    /// AR portion mode: on by default, then as the person last left it.
    static let arEnabledKey = "camera.arPortionMode"
    private static let flashModeKey = "camera.foodFlashMode"
    /// Auto-detect barcodes in Photo mode: off by default.
    static let autoDetectBarcodesKey = "camera.autoDetectBarcodes"
    /// The one-time tip about AR, Barcode and Auto-detect has been shown.
    static let tipSeenKey = "camera.fudCameraTipSeen"

    static func isAREnabled(_ defaults: UserDefaults = .standard) -> Bool {
        defaults.object(forKey: arEnabledKey) as? Bool ?? true
    }

    static func setAREnabled(_ enabled: Bool, defaults: UserDefaults = .standard) {
        defaults.set(enabled, forKey: arEnabledKey)
    }

    static func flashMode(_ defaults: UserDefaults = .standard) -> AVCaptureDevice.FlashMode {
        switch defaults.string(forKey: flashModeKey) {
        case "on": return .on
        case "off": return .off
        default: return .auto
        }
    }

    static func setFlashMode(_ mode: AVCaptureDevice.FlashMode, defaults: UserDefaults = .standard) {
        let value: String
        switch mode {
        case .on: value = "on"
        case .off: value = "off"
        default: value = "auto"
        }
        defaults.set(value, forKey: flashModeKey)
    }

    static func autoDetectsBarcodes(_ defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: autoDetectBarcodesKey)
    }

    /// The tip is about Barcode, so it waits for a camera that offers it.
    static func shouldShowTip(barcodeAvailable: Bool, defaults: UserDefaults = .standard) -> Bool {
        barcodeAvailable && !defaults.bool(forKey: tipSeenKey)
    }

    static func markTipSeen(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: tipSeenKey)
    }

    /// The codes the barcode lookup understands, the same as the separate scanner.
    static let barcodeTypes: [AVMetadataObject.ObjectType] = [
        .ean13, .ean8, .upce, .code128, .code39, .code93, .itf14, .interleaved2of5
    ]
}

/// What the camera shows and runs for a mode and the stored settings. Pure, for tests.
nonisolated struct FudCameraLayout: Equatable, Sendable {
    /// The mode in effect: Photo whenever the switcher is hidden.
    var mode: FudCameraMode
    var showsARToggle: Bool
    var showsModeSwitcher: Bool
    /// ARKit runs (AR portion mode in Photo mode on a device that supports it).
    var usesAR: Bool
    /// The camera looks for barcodes: always in Barcode mode, and in Photo mode with Auto-detect.
    var watchesForBarcodes: Bool
    var showsShutter: Bool
    var showsScanFrame: Bool

    static func make(
        mode requested: FudCameraMode,
        arSupported: Bool,
        arEnabled: Bool,
        barcodeAvailable: Bool,
        autoDetect: Bool
    ) -> FudCameraLayout {
        let showsSwitcher = barcodeAvailable && !autoDetect
        let mode: FudCameraMode = showsSwitcher ? requested : .photo
        return FudCameraLayout(
            mode: mode,
            showsARToggle: arSupported && mode == .photo,
            showsModeSwitcher: showsSwitcher,
            usesAR: arSupported && arEnabled && mode == .photo,
            watchesForBarcodes: barcodeAvailable && (mode == .barcode || autoDetect),
            showsShutter: mode == .photo,
            showsScanFrame: mode == .barcode
        )
    }
}

/// The lines of the one-time tip, in order.
nonisolated enum FudCameraTipLine: Equatable, Sendable {
    case arToggle
    case barcodeMode
    case autoDetect

    /// The AR line only where the camera has the AR switch.
    static func lines(showsARToggle: Bool) -> [FudCameraTipLine] {
        (showsARToggle ? [.arToggle] : []) + [.barcodeMode, .autoDetect]
    }
}

/// Decides when a barcode has been seen clearly enough to look it up. Barcode mode takes
/// the first read, as the separate scanner does. Auto-detect in Photo mode waits for the
/// same code to be read several times in a row within a short window, so a code at the
/// edge of a meal photo doesn't take over by accident.
nonisolated struct BarcodeSightingFilter: Sendable {
    static let autoDetectSightings = 3
    static let window: TimeInterval = 1.5

    private var code: String?
    private var firstSeen: TimeInterval = 0
    private var count = 0

    static func requiredSightings(for mode: FudCameraMode) -> Int {
        mode == .barcode ? 1 : autoDetectSightings
    }

    /// Returns the code once it has been seen `required` times within `window`.
    mutating func see(_ raw: String, at now: TimeInterval, required: Int) -> String? {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, now.isFinite else { return nil }
        if value == code, now - firstSeen <= Self.window {
            count += 1
        } else {
            code = value
            firstSeen = now
            count = 1
        }
        guard count >= max(1, required) else { return nil }
        reset()
        return value
    }

    mutating func reset() {
        code = nil
        count = 0
        firstSeen = 0
    }
}
