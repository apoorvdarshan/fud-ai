import Photos
import SwiftUI
import UIKit

/// Session payload for presenting one or more meal photos full-screen.
struct FullScreenImagePreview: Identifiable {
    let id = UUID()
    let images: [UIImage]
    let initialIndex: Int

    init(images: [UIImage], initialIndex: Int = 0) {
        self.images = images
        self.initialIndex = min(max(0, initialIndex), max(images.count - 1, 0))
    }
}

private enum MealPhotoSaveOutcome {
    case saved
    case permissionDenied
    case failed
}

/// Full-screen meal photo viewer with pinch/double-tap zoom, page swipe, save, close, and swipe-down dismiss.
struct FullScreenImageViewer: View {
    let images: [UIImage]
    let initialIndex: Int

    @Environment(\.dismiss) private var dismiss
    @State private var currentIndex: Int
    @State private var dragOffset: CGFloat = 0
    @State private var backdropOpacity: Double = 1
    @State private var verticalDismissCommitted = false
    @State private var zoomedPages: Set<Int> = []
    @State private var isSaving = false
    @State private var saveBanner: String?

    private let doubleTapZoomScale: CGFloat = 2.5

    init(images: [UIImage], initialIndex: Int = 0) {
        self.images = images
        self.initialIndex = initialIndex
        _currentIndex = State(initialValue: min(max(0, initialIndex), max(images.count - 1, 0)))
    }

    private var isCurrentPageZoomed: Bool {
        zoomedPages.contains(currentIndex)
    }

    var body: some View {
        ZStack {
            Color.black
                .opacity(backdropOpacity)
                .ignoresSafeArea()

            TabView(selection: $currentIndex) {
                ForEach(Array(images.enumerated()), id: \.offset) { index, image in
                    ZoomableMealPhotoPage(
                        image: image,
                        doubleTapZoomScale: doubleTapZoomScale,
                        isActive: currentIndex == index,
                        isZoomed: Binding(
                            get: { zoomedPages.contains(index) },
                            set: { zoomed in
                                if zoomed {
                                    zoomedPages.insert(index)
                                } else {
                                    zoomedPages.remove(index)
                                }
                            }
                        )
                    )
                    .tag(index)
                    .accessibilityLabel(String(localized: "Photo \(index + 1)"))
                }
            }
            .tabViewStyle(.page(indexDisplayMode: images.count > 1 ? .automatic : .never))
            .scrollDisabled(isCurrentPageZoomed)
            .offset(y: dragOffset)

            VStack {
                HStack {
                    if images.count > 1 {
                        Text("\(currentIndex + 1)/\(images.count)")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(.white.opacity(0.18), in: Capsule())
                    }
                    Spacer()
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                            .background(.white.opacity(0.22), in: Circle())
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(String(localized: "Close"))
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)

                Spacer()

                Button {
                    Task { await saveCurrentPhoto() }
                } label: {
                    HStack(spacing: 8) {
                        if isSaving {
                            ProgressView()
                                .tint(.white)
                        } else {
                            Image(systemName: "square.and.arrow.down")
                                .font(.system(size: 15, weight: .semibold))
                        }
                        Text("Save Photo", comment: "Save the current meal photo to the device photo library")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(.white.opacity(0.22), in: Capsule())
                }
                .buttonStyle(.plain)
                .disabled(isSaving)
                .accessibilityLabel(String(localized: "Save photo"))
                .padding(.bottom, 28)
            }

            if let saveBanner {
                VStack {
                    Spacer()
                    Text(saveBanner)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(.black.opacity(0.72), in: Capsule())
                        .padding(.bottom, 96)
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .statusBarHidden(true)
        .simultaneousGesture(
            DragGesture(minimumDistance: 24)
                .onChanged { value in
                    guard !isCurrentPageZoomed else {
                        verticalDismissCommitted = false
                        return
                    }
                    let vertical = value.translation.height
                    let horizontal = abs(value.translation.width)
                    guard abs(vertical) > horizontal else {
                        verticalDismissCommitted = false
                        return
                    }
                    verticalDismissCommitted = true
                    dragOffset = vertical
                    backdropOpacity = Double(max(0.35, 1 - abs(vertical) / 420))
                }
                .onEnded { value in
                    guard !isCurrentPageZoomed else {
                        verticalDismissCommitted = false
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.86)) {
                            dragOffset = 0
                            backdropOpacity = 1
                        }
                        return
                    }
                    let vertical = value.translation.height
                    let horizontal = abs(value.translation.width)
                    guard verticalDismissCommitted, abs(vertical) > horizontal else {
                        verticalDismissCommitted = false
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.86)) {
                            dragOffset = 0
                            backdropOpacity = 1
                        }
                        return
                    }
                    verticalDismissCommitted = false
                    let shouldDismiss = abs(vertical) > 120
                        || abs(value.predictedEndTranslation.height) > 420
                    if shouldDismiss {
                        dismiss()
                    } else {
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.86)) {
                            dragOffset = 0
                            backdropOpacity = 1
                        }
                    }
                }
        )
    }

    @MainActor
    private func saveCurrentPhoto() async {
        guard images.indices.contains(currentIndex), !isSaving else { return }
        isSaving = true
        defer { isSaving = false }

        let outcome = await saveImageToPhotoLibrary(images[currentIndex])
        let message: String
        switch outcome {
        case .saved:
            message = String(localized: "Photo saved")
        case .permissionDenied:
            message = String(localized: "Photo access denied")
        case .failed:
            message = String(localized: "Couldn't save photo")
        }

        withAnimation(.easeInOut(duration: 0.2)) {
            saveBanner = message
        }
        try? await Task.sleep(for: .seconds(2))
        withAnimation(.easeInOut(duration: 0.2)) {
            saveBanner = nil
        }
    }

    private func saveImageToPhotoLibrary(_ image: UIImage) async -> MealPhotoSaveOutcome {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            return .permissionDenied
        }

        return await withCheckedContinuation { continuation in
            PHPhotoLibrary.shared().performChanges({
                PHAssetCreationRequest.creationRequestForAsset(from: image)
            }) { success, _ in
                continuation.resume(returning: success ? .saved : .failed)
            }
        }
    }
}

private struct ZoomableMealPhotoPage: View {
    let image: UIImage
    let doubleTapZoomScale: CGFloat
    let isActive: Bool
    @Binding var isZoomed: Bool

    var body: some View {
        ZoomableMealPhotoScrollView(
            image: image,
            doubleTapZoomScale: doubleTapZoomScale,
            isActive: isActive,
            isZoomed: $isZoomed
        )
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

final class LayoutAwareMealPhotoScrollView: UIScrollView {
    var onLayoutSubviews: (() -> Void)?

    override func layoutSubviews() {
        super.layoutSubviews()
        onLayoutSubviews?()
    }
}

struct ZoomableMealPhotoScrollView: UIViewRepresentable {
    let image: UIImage
    let doubleTapZoomScale: CGFloat
    let isActive: Bool
    @Binding var isZoomed: Bool

    func makeCoordinator() -> Coordinator {
        Coordinator(parent: self)
    }

    func makeUIView(context: Context) -> LayoutAwareMealPhotoScrollView {
        let scrollView = LayoutAwareMealPhotoScrollView()
        scrollView.delegate = context.coordinator
        scrollView.bouncesZoom = true
        scrollView.showsHorizontalScrollIndicator = false
        scrollView.showsVerticalScrollIndicator = false
        scrollView.backgroundColor = .clear
        scrollView.contentInsetAdjustmentBehavior = .never

        let imageView = UIImageView(image: image)
        imageView.contentMode = .scaleAspectFit
        imageView.isUserInteractionEnabled = true
        scrollView.addSubview(imageView)
        context.coordinator.imageView = imageView
        context.coordinator.scrollView = scrollView

        scrollView.onLayoutSubviews = { [weak coordinator = context.coordinator] in
            guard let coordinator, let scrollView = coordinator.scrollView else { return }
            coordinator.layoutImageIfNeeded(in: scrollView)
        }

        let doubleTap = UITapGestureRecognizer(
            target: context.coordinator,
            action: #selector(Coordinator.handleDoubleTap(_:))
        )
        doubleTap.numberOfTapsRequired = 2
        scrollView.addGestureRecognizer(doubleTap)

        return scrollView
    }

    func updateUIView(_ scrollView: LayoutAwareMealPhotoScrollView, context: Context) {
        context.coordinator.parent = self
        context.coordinator.imageView?.image = image

        if !isActive, scrollView.zoomScale > scrollView.minimumZoomScale + 0.01 {
            scrollView.setZoomScale(scrollView.minimumZoomScale, animated: false)
            isZoomed = false
        }

        context.coordinator.layoutImageIfNeeded(in: scrollView)
    }

    final class Coordinator: NSObject, UIScrollViewDelegate {
        var parent: ZoomableMealPhotoScrollView
        weak var scrollView: UIScrollView?
        weak var imageView: UIImageView?
        var lastLayoutBounds: CGSize = .zero
        var lastLayoutImage: UIImage?

        init(parent: ZoomableMealPhotoScrollView) {
            self.parent = parent
        }

        func viewForZooming(in scrollView: UIScrollView) -> UIView? {
            imageView
        }

        func scrollViewDidZoom(_ scrollView: UIScrollView) {
            centerImage(in: scrollView)
            parent.isZoomed = scrollView.zoomScale > scrollView.minimumZoomScale + 0.01
        }

        func scrollViewDidEndZooming(_ scrollView: UIScrollView, with view: UIView?, atScale scale: CGFloat) {
            parent.isZoomed = scale > scrollView.minimumZoomScale + 0.01
        }

        @objc func handleDoubleTap(_ recognizer: UITapGestureRecognizer) {
            guard let scrollView, let imageView else { return }

            if scrollView.zoomScale > scrollView.minimumZoomScale + 0.01 {
                scrollView.setZoomScale(scrollView.minimumZoomScale, animated: true)
                return
            }

            let targetScale = min(
                scrollView.minimumZoomScale * parent.doubleTapZoomScale,
                scrollView.maximumZoomScale
            )
            let point = recognizer.location(in: imageView)
            let zoomRect = zoomRect(for: targetScale, center: point, in: scrollView)
            scrollView.zoom(to: zoomRect, animated: true)
        }

        func layoutImageIfNeeded(in scrollView: UIScrollView) {
            let isAtMinZoom = scrollView.zoomScale <= scrollView.minimumZoomScale + 0.01
            let boundsChanged = scrollView.bounds.size != lastLayoutBounds
            let imageChanged = lastLayoutImage !== parent.image
            guard isAtMinZoom && (boundsChanged || imageChanged) else { return }
            layoutImage(in: scrollView)
        }

        func layoutImage(in scrollView: UIScrollView) {
            guard let imageView, let image = imageView.image else { return }
            let bounds = scrollView.bounds
            guard bounds.width > 0, bounds.height > 0 else { return }

            let imageSize = image.size
            guard imageSize.width > 0, imageSize.height > 0 else { return }

            // UIScrollView owns the zoom transform. Setting frame to the original
            // size while scaled enlarges the image on every height-only relayout.
            imageView.bounds = CGRect(origin: .zero, size: imageSize)

            let widthScale = bounds.width / imageSize.width
            let heightScale = bounds.height / imageSize.height
            let minScale = min(widthScale, heightScale)
            let maxScale = max(minScale * parent.doubleTapZoomScale, minScale * 4)

            scrollView.minimumZoomScale = minScale
            scrollView.maximumZoomScale = maxScale
            scrollView.zoomScale = minScale
            scrollView.contentSize = imageView.frame.size
            scrollView.contentOffset = .zero

            lastLayoutBounds = bounds.size
            lastLayoutImage = parent.image
            centerImage(in: scrollView)
            parent.isZoomed = false
        }

        private func centerImage(in scrollView: UIScrollView) {
            guard let imageView else { return }
            let boundsSize = scrollView.bounds.size
            let size = imageView.frame.size
            imageView.center = CGPoint(
                x: max(size.width, boundsSize.width) / 2,
                y: max(size.height, boundsSize.height) / 2
            )
        }

        private func zoomRect(for scale: CGFloat, center: CGPoint, in scrollView: UIScrollView) -> CGRect {
            let size = scrollView.bounds.size
            let width = size.width / scale
            let height = size.height / scale
            let originX = center.x - width / 2
            let originY = center.y - height / 2
            return CGRect(x: originX, y: originY, width: width, height: height)
        }
    }
}

extension View {
    func fullScreenImagePreview(
        _ preview: Binding<FullScreenImagePreview?>,
        onDismiss: (() -> Void)? = nil
    ) -> some View {
        fullScreenCover(item: preview, onDismiss: onDismiss) { session in
            FullScreenImageViewer(images: session.images, initialIndex: session.initialIndex)
        }
    }
}
