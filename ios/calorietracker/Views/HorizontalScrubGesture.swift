import SwiftUI
import UIKit

extension View {
    /// Scrubs a chart with a sideways drag and leaves vertical drags to the page.
    ///
    /// From iOS 18 a SwiftUI `DragGesture` on scroll content keeps the scroll view from
    /// moving, even as a simultaneous gesture. There a UIKit pan that only begins when the
    /// finger first moves sideways does the scrubbing, so a drag that starts on the chart
    /// still scrolls Progress. `location` is in this view's coordinate space.
    func horizontalScrub(
        onChanged: @escaping (_ location: CGPoint) -> Void,
        onEnded: @escaping () -> Void
    ) -> some View {
        modifier(HorizontalScrubModifier(onChanged: onChanged, onEnded: onEnded))
    }
}

private struct HorizontalScrubModifier: ViewModifier {
    let onChanged: (CGPoint) -> Void
    let onEnded: () -> Void

    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.gesture(HorizontalPan(onChanged: onChanged, onEnded: onEnded))
        } else {
            content.simultaneousGesture(
                DragGesture(minimumDistance: 6)
                    .onChanged { value in
                        guard CalorieChartSection.isClearlyHorizontal(value.translation) else { return }
                        onChanged(value.location)
                    }
                    .onEnded { _ in onEnded() }
            )
        }
    }
}

@available(iOS 18.0, *)
private struct HorizontalPan: UIGestureRecognizerRepresentable {
    let onChanged: (CGPoint) -> Void
    let onEnded: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ recognizer: UIPanGestureRecognizer, context: Context) {
        switch recognizer.state {
        case .began, .changed:
            onChanged(context.converter.localLocation)
        case .ended, .cancelled, .failed:
            onEnded()
        default:
            break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        /// Only a clearly sideways start scrubs; anything else fails, so the scroll view pans.
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? UIPanGestureRecognizer else { return true }
            let velocity = pan.velocity(in: pan.view)
            return CalorieChartSection.isClearlyHorizontal(CGSize(width: velocity.x, height: velocity.y))
        }
    }
}
