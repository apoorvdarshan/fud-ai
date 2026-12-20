import SwiftUI
import Testing
import UIKit
@testable import calorietracker

@MainActor
struct MealPhotoLayoutTests {
    @Test func changingOnlyHeightKeepsPhotoFittedAtMinimumZoom() {
        let image = UIGraphicsImageRenderer(size: CGSize(width: 640, height: 480)).image { _ in }
        let page = ZoomableMealPhotoScrollView(
            image: image, doubleTapZoomScale: 2.5, isActive: true, isZoomed: .constant(false)
        )
        let coordinator = page.makeCoordinator()
        let scroll = UIScrollView()
        let photo = UIImageView(image: image)
        scroll.addSubview(photo)
        scroll.delegate = coordinator
        coordinator.imageView = photo
        coordinator.scrollView = scroll

        for height: CGFloat in [600, 580, 600] {
            scroll.frame = CGRect(x: 0, y: 0, width: 320, height: height)
            coordinator.layoutImageIfNeeded(in: scroll)
            #expect(abs(photo.frame.width - 320) < 0.5)
            #expect(abs(photo.frame.midY - height / 2) < 0.5)
            #expect(scroll.zoomScale == scroll.minimumZoomScale)
        }
    }
}
