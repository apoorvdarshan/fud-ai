import SwiftUI
import UIKit

/// The Fud AI camera for food: AR portion mode with its on/off switch where ARKit runs,
/// the Photo / Barcode switcher when \`onBarcode\` is set, barcode auto-detection when
/// the Settings switch is on, and the one-time tip. Chat and exercise photos use the
/// plain \`CameraView\`.
struct FudCameraView: UIViewControllerRepresentable {
    @Binding var image: UIImage?
    var title: String? = nil
    var onCancel: (() -> Void)? = nil
    /// False turns AR portion mode off for this camera (ARKit failed earlier this launch).
    var offersAR = true
    /// Shows the one-time tip here (the main food camera).
    var offersTip = false
    /// Gets a scanned barcode; nil hides Barcode and auto-detection.
    var onBarcode: ((String) -> Void)? = nil
    /// ARKit couldn't run; this camera carries on as the plain camera.
    var onARFailed: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    func makeUIViewController(context: Context) -> ARPortionCameraController {
        let controller = ARPortionCameraController(title: title)
        controller.arAllowed = offersAR
        controller.offersTip = offersTip
        controller.onCapture = { image, scale in
            if let scale {
                PortionScaleRegistry.attach(scale, to: image)
            }
            self.image = image
            dismiss()
        }
        controller.onCancel = {
            onCancel?()
            dismiss()
        }
        if let onBarcode {
            controller.onBarcode = { code in
                dismiss()
                onBarcode(code)
            }
        }
        controller.onSessionFailed = onARFailed
        return controller
    }

    func updateUIViewController(_ uiViewController: ARPortionCameraController, context: Context) {}
}

#if DEBUG
/// Simulators have no camera. With \`--camera-demo\` (alongside \`--ui-testing\`) the camera
/// shows a drawn plate instead of a feed, offers AR, and Home opens it at launch, so
/// its controls can be screenshotted.
enum FudCameraDemo {
    static var isActive: Bool {
        let arguments = ProcessInfo.processInfo.arguments
        return arguments.contains("--camera-demo") && arguments.contains("--ui-testing")
    }

    /// `--camera-demo-barcode`: the camera opens in Barcode mode.
    static var startsInBarcode: Bool {
        isActive && ProcessInfo.processInfo.arguments.contains("--camera-demo-barcode")
    }

    private static var didOpenAtLaunch = false

    /// True once per launch with `--camera-demo-open`: Home opens the camera.
    static func takeLaunchOpen() -> Bool {
        guard isActive, ProcessInfo.processInfo.arguments.contains("--camera-demo-open"), !didOpenAtLaunch else { return false }
        didOpenAtLaunch = true
        return true
    }

    static func placeholderImage() -> UIImage {
        let size = CGSize(width: 900, height: 1200)
        return UIGraphicsImageRenderer(size: size).image { context in
            let cg = context.cgContext
            let colors = [UIColor(red: 0.55, green: 0.36, blue: 0.22, alpha: 1).cgColor,
                          UIColor(red: 0.36, green: 0.22, blue: 0.13, alpha: 1).cgColor] as CFArray
            if let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 1]) {
                cg.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: 0, y: size.height), options: [])
            }
            // Wood grain.
            UIColor.black.withAlphaComponent(0.08).setStroke()
            for row in stride(from: 40.0, to: size.height, by: 70) {
                let path = UIBezierPath()
                path.move(to: CGPoint(x: 0, y: row))
                path.addCurve(to: CGPoint(x: size.width, y: row + 20),
                              controlPoint1: CGPoint(x: size.width * 0.3, y: row - 25),
                              controlPoint2: CGPoint(x: size.width * 0.7, y: row + 45))
                path.lineWidth = 6
                path.stroke()
            }
            let plate = CGRect(x: 110, y: 290, width: 680, height: 620)
            cg.setShadow(offset: CGSize(width: 0, height: 18), blur: 30, color: UIColor.black.withAlphaComponent(0.45).cgColor)
            UIColor(white: 0.97, alpha: 1).setFill()
            UIBezierPath(ovalIn: plate).fill()
            cg.setShadow(offset: .zero, blur: 0, color: nil)
            UIColor(white: 0.9, alpha: 1).setStroke()
            let rim = UIBezierPath(ovalIn: plate.insetBy(dx: 60, dy: 55))
            rim.lineWidth = 4
            rim.stroke()
            // Rice, salmon and greens.
            UIColor(white: 0.99, alpha: 1).setFill()
            UIBezierPath(ovalIn: CGRect(x: 230, y: 420, width: 250, height: 210)).fill()
            UIColor(red: 0.96, green: 0.52, blue: 0.36, alpha: 1).setFill()
            UIBezierPath(roundedRect: CGRect(x: 440, y: 450, width: 230, height: 150), cornerRadius: 50).fill()
            UIColor(red: 0.98, green: 0.75, blue: 0.62, alpha: 0.8).setStroke()
            for stripe in 0..<4 {
                let x = 480.0 + Double(stripe) * 45
                let line = UIBezierPath()
                line.move(to: CGPoint(x: x, y: 460))
                line.addLine(to: CGPoint(x: x + 25, y: 590))
                line.lineWidth = 6
                line.stroke()
            }
            let greens = [UIColor(red: 0.30, green: 0.62, blue: 0.25, alpha: 1), UIColor(red: 0.45, green: 0.75, blue: 0.30, alpha: 1)]
            for index in 0..<9 {
                greens[index % 2].setFill()
                let x = 300.0 + Double(index % 3) * 95 + Double(index / 3) * 25
                let y = 640.0 + Double(index / 3) * 50
                UIBezierPath(ovalIn: CGRect(x: x, y: y, width: 110, height: 70)).fill()
            }
        }
    }
}
#endif