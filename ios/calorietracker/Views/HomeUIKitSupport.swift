import SwiftUI
import UIKit

/// A tap-only recognizer leaves the list pan and horizontal day swipe free to begin.
struct DiaryNutritionTapTarget: UIViewRepresentable {
    var action: () -> Void

    final class TapView: UIView {
        var action: (() -> Void)?
        @objc func tapped() { action?() }
    }

    final class StationaryTap: UITapGestureRecognizer {
        private var start: CGPoint = .zero

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            start = touches.first?.location(in: nil) ?? .zero
            super.touchesBegan(touches, with: event)
        }

        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
            if let point = touches.first?.location(in: nil), hypot(point.x - start.x, point.y - start.y) >= 10 {
                state = .failed
            } else {
                super.touchesMoved(touches, with: event)
            }
        }
    }

    func makeUIView(context: Context) -> TapView {
        let view = TapView()
        view.isAccessibilityElement = false
        view.addGestureRecognizer(StationaryTap(target: view, action: #selector(TapView.tapped)))
        return view
    }

    func updateUIView(_ view: TapView, context: Context) { view.action = action }
}

extension Notification.Name {
    static let fudBarcodeAlertScanLabel = Notification.Name("fudBarcodeAlertScanLabel")
    static let fudBarcodeAlertRetry = Notification.Name("fudBarcodeAlertRetry")
    static let fudBarcodeAlertCancel = Notification.Name("fudBarcodeAlertCancel")
}

/// UIKit alert so the barcode error popup survives SwiftUI sheet dismissal.
@MainActor
enum BarcodeLookupAlertPresenter {
    static func present(message: String, offersScanLabel: Bool, barcode: String, attempt: Int = 0) {
        guard let root = keyRootViewController() else { return }

        // Wait until the "Looking up barcode..." sheet has fully dismissed.
        if root.presentedViewController != nil, attempt < 30 {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.08) {
                present(message: message, offersScanLabel: offersScanLabel, barcode: barcode, attempt: attempt + 1)
            }
            return
        }

        let alert = UIAlertController(
            title: String(localized: "Couldn't use this barcode"),
            message: message,
            preferredStyle: .alert
        )
        if offersScanLabel {
            alert.addAction(UIAlertAction(title: String(localized: "Scan Label"), style: .default) { _ in
                NotificationCenter.default.post(name: .fudBarcodeAlertScanLabel, object: barcode)
            })
        } else {
            alert.addAction(UIAlertAction(title: String(localized: "Retry"), style: .default) { _ in
                NotificationCenter.default.post(name: .fudBarcodeAlertRetry, object: nil)
            })
        }
        alert.addAction(UIAlertAction(title: String(localized: "Cancel"), style: .cancel) { _ in
            NotificationCenter.default.post(name: .fudBarcodeAlertCancel, object: nil)
        })
        root.present(alert, animated: true)
    }

    private static func keyRootViewController() -> UIViewController? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController
    }
}
