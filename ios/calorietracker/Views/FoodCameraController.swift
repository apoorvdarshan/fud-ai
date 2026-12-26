@preconcurrency import AVFoundation
import CoreMedia
import SwiftUI
import UIKit
import os

nonisolated private let logger = Logger(subsystem: "com.apoorvdarshan.calorietracker", category: "FoodCamera")

// MARK: - SwiftUI

/// The in-app photo camera for chat, custom exercise and ingredient photos, and the
/// food camera when ARKit can't run. It focuses like the system camera; see
/// `FoodCameraController`.
struct CameraView: UIViewControllerRepresentable {
    @Binding var image: UIImage?
    let title: String?
    let onCancel: (() -> Void)?
    @Environment(\.dismiss) private var dismiss

    init(image: Binding<UIImage?>, title: String? = nil, onCancel: (() -> Void)? = nil) {
        _image = image
        self.title = title
        self.onCancel = onCancel
    }

    func makeUIViewController(context: Context) -> FoodCameraController {
        let controller = FoodCameraController(title: title)
        controller.onCapture = { image, _ in
            self.image = image
            dismiss()
        }
        controller.onCancel = {
            onCancel?()
            dismiss()
        }
        return controller
    }

    func updateUIViewController(_ uiViewController: FoodCameraController, context: Context) {}
}

// MARK: - Camera

/// A full-screen photo camera that focuses like the system camera:
/// - the back camera that switches lenses by itself, at the system camera's 1×, so
///   iPhones with a macro-capable ultra-wide lens move to it for close-ups;
/// - continuous autofocus and exposure;
/// - tap to focus and expose, with the focus square, until the scene changes or
///   `CameraFocusState.userFocusTimeout` passes.
///
/// The preview shows the whole 4:3 photo above the shutter bar, so it matches the
/// photo. `ARPortionCameraController` builds on this class.
class FoodCameraController: UIViewController {
    var onCapture: ((UIImage, PortionScale?) -> Void)?
    var onCancel: (() -> Void)?

    static let bottomBarHeight: CGFloat = 140

    let titleText: String?
    /// The AVFoundation preview. The AR camera puts its own view on top of it.
    let capturePreviewView = CameraPreviewView()
    let focusIndicator = CameraFocusIndicatorView()
    let bottomBar = UIView()
    /// Set when the user leaves this camera, so a photo that arrives afterwards is dropped.
    private(set) var hasLeft = false
    /// A photo is being taken; the shutter and taps wait until it's done.
    var isCapturing = false

    private let capture = FoodPhotoCapture()
    private let shutterButton = UIButton(type: .system)
    private let shutterOuter = UIView()

    // MARK: Fud AI camera options (set before the view loads)

    /// Offers the Photo / Barcode switcher and barcode auto-detection; `onBarcode` gets the code.
    var onBarcode: ((String) -> Void)?
    var barcodeAvailable: Bool { onBarcode != nil }
    /// Shows the one-time tip about AR, Barcode and Auto-detect the first time it opens.
    var offersTip = false
    /// Whether this camera can run AR portion mode. The AR camera overrides it.
    var arSupported: Bool { false }
    /// The mode the person picked; `layout` decides what is in effect.
    private(set) var requestedMode: FudCameraMode = .photo
    private(set) var layout = FudCameraLayout.make(mode: .photo, arSupported: false, arEnabled: false, barcodeAvailable: false, autoDetect: false)
    private var barcodeFilter = BarcodeSightingFilter()
    /// Dark grey, so Flash and AR look like buttons on the black strip under the preview too.
    private static let buttonBackground = UIColor(white: 0.2, alpha: 0.85)
    private let arButton = UIButton(type: .system)
    private let flashButton = UIButton(type: .system)
    private var lightDevice: AVCaptureDevice?
    /// Kept while ARKit and the standard camera swap, so the Flash button doesn't blink.
    private var hasLight = false
    /// Barcode mode takes no photo, so its light is only on or off, starting from the photo's choice.
    private var barcodeLightOn = false
    var offersFlash: Bool { false }
    private(set) lazy var photoFlashMode: AVCaptureDevice.FlashMode = offersFlash ? FudCameraSettings.flashMode() : .auto
    private let modeControl = UISegmentedControl()
    private let scanFrame = UIView()
    private let scanHint = UILabel()
    /// A dark pill behind the hint, so it reads over a bright plate or label.
    private let scanHintBackground = UIView()
    private var tipView: UIView?
    #if DEBUG
    private var demoFeed: UIImageView?
    #endif
    private var messageView: UIView?
    private var focusState = CameraFocusState()
    private var subjectAreaObserver: NSObjectProtocol?
    private var rotationCoordinator: AVCaptureDevice.RotationCoordinator?
    private var rotationObservation: NSKeyValueObservation?
    /// Grows with every start and stop, so a late start result is ignored.
    private var startCount = 0
    private var isCaptureSessionRunning = false
    /// Camera access was off; turning it on in Settings restarts the camera on return.
    private var isWaitingForCameraAccess = false
    private var appActivationObserver: NSObjectProtocol?
    private var appDeactivationObserver: NSObjectProtocol?

    init(title: String?) {
        titleText = title
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not used")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        capturePreviewView.previewLayer.session = capture.session
        capturePreviewView.previewLayer.videoGravity = .resizeAspect
        capturePreviewView.isAccessibilityElement = true
        capturePreviewView.accessibilityLabel = String(localized: "Camera preview")
        capturePreviewView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(capturePreviewView)
        view.addSubview(focusIndicator)
        buildBottomBar()

        // The 4:3 photo letterboxes inside the area above the bar, centred, as the
        // previous camera did.
        NSLayoutConstraint.activate([
            capturePreviewView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            capturePreviewView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            capturePreviewView.topAnchor.constraint(equalTo: view.topAnchor),
            capturePreviewView.bottomAnchor.constraint(equalTo: bottomBar.topAnchor),
        ])

        let tap = UITapGestureRecognizer(target: self, action: #selector(previewTapped(_:)))
        tap.cancelsTouchesInView = false
        view.addGestureRecognizer(tap)

        capture.onBarcode = { [weak self] code in
            DispatchQueue.main.async { self?.barcodeSeen(code) }
        }
        buildFudCameraControls()
        #if DEBUG
        if FudCameraDemo.startsInBarcode { requestedMode = .barcode }
        #endif
        layout = currentLayout()
        applyLayoutToControls()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        showTipIfNeeded()
    }


    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        hasLeft = false
        isCapturing = false
        observeAppActivation()
        startCamera()
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        hasLeft = true
        barcodeFilter.reset()
        if let appActivationObserver {
            NotificationCenter.default.removeObserver(appActivationObserver)
            self.appActivationObserver = nil
        }
        if let appDeactivationObserver {
            NotificationCenter.default.removeObserver(appDeactivationObserver)
            self.appDeactivationObserver = nil
        }
        stopCamera()
    }

    /// Camera access can be turned on in Settings while this camera is open.
    private func observeAppActivation() {
        guard appActivationObserver == nil else { return }
        appActivationObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didBecomeActiveNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated {
                self?.restartIfCameraAccessWasGranted()
                self?.updateFlash()
            }
        }
        appDeactivationObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.willResignActiveNotification, object: nil, queue: .main
        ) { [weak self] _ in
            MainActor.assumeIsolated { _ = self?.setTorch(false) }
        }
    }

    private func restartIfCameraAccessWasGranted() {
        guard isWaitingForCameraAccess, !hasLeft,
              AVCaptureDevice.authorizationStatus(for: .video) == .authorized else { return }
        isWaitingForCameraAccess = false
        startCamera()
    }

    // MARK: - Camera lifecycle

    /// Starts the AVFoundation camera. The AR camera runs ARKit instead until it hands off.
    func startCamera() {
        #if DEBUG
        if FudCameraDemo.isActive {
            showDemoFeed()
            return
        }
        #endif
        startCount += 1
        let count = startCount
        capture.start { [weak self] result in
            DispatchQueue.main.async {
                guard let self, count == self.startCount, !self.hasLeft else { return }
                self.captureStartDidFinish(result)
            }
        }
    }

    /// Sets up the AVFoundation camera ahead of a switch to it.
    func prepareStandardCamera() {
        #if DEBUG
        if FudCameraDemo.isActive { return }
        #endif
        capture.prepare()
    }

    func stopCamera() {
        startCount += 1
        isCaptureSessionRunning = false
        setLightDevice(nil)
        endFocusTracking()
        rotationObservation = nil
        rotationCoordinator = nil
        capture.stop()
    }

    /// Called when the AVFoundation camera is running.
    func cameraDidStart() {}

    /// Called when the AVFoundation camera can't run. Returning true handles it here;
    /// otherwise a message replaces the preview.
    func handleCameraFailure() -> Bool { false }

    private func captureStartDidFinish(_ result: FoodPhotoCapture.StartResult) {
        isWaitingForCameraAccess = false
        switch result {
        case .started(let device):
            isCaptureSessionRunning = true
            setLightDevice(device)
            removeMessage()
            configureRotation(for: device)
            trackFocus(of: device)
            capture.setBarcodeTypes(layout.watchesForBarcodes ? FudCameraSettings.barcodeTypes : [])
            updateCaptureZoom()
            cameraDidStart()
        case .denied:
            guard !handleCameraFailure() else { return }
            isWaitingForCameraAccess = true
            showMessage(String(localized: "Camera access is off. Turn it on for Fud AI in the iOS Settings app."), offersSettings: true)
        case .unavailable:
            guard !handleCameraFailure() else { return }
            showMessage(String(localized: "Camera is unavailable."), offersSettings: false)
        }
    }

    private func configureRotation(for device: AVCaptureDevice) {
        let coordinator = AVCaptureDevice.RotationCoordinator(device: device, previewLayer: capturePreviewView.previewLayer)
        rotationCoordinator = coordinator
        applyPreviewRotation(coordinator.videoRotationAngleForHorizonLevelPreview)
        rotationObservation = coordinator.observe(\.videoRotationAngleForHorizonLevelPreview, options: [.new]) { [weak self] _, change in
            guard let angle = change.newValue else { return }
            DispatchQueue.main.async {
                self?.applyPreviewRotation(angle)
            }
        }
    }

    private func applyPreviewRotation(_ angle: CGFloat) {
        guard let connection = capturePreviewView.previewLayer.connection,
              connection.isVideoRotationAngleSupported(angle),
              connection.videoRotationAngle != angle else { return }
        connection.videoRotationAngle = angle
    }

    // MARK: - Focus

    @objc private func previewTapped(_ recognizer: UITapGestureRecognizer) {
        guard recognizer.state == .ended, !hasLeft, !isCapturing else { return }
        let point = recognizer.location(in: view)
        if view.hitTest(point, with: nil) is UIControl { return }
        guard let previewRect = activePreviewRect(), previewRect.contains(point),
              let devicePoint = focusDevicePoint(forViewPoint: point) else { return }
        let request = focusState.userFocus(at: devicePoint)
        applyFocus(request)
        focusIndicator.show(at: point)
        let generation = focusState.generation
        DispatchQueue.main.asyncAfter(deadline: .now() + CameraFocusState.userFocusTimeout) { [weak self] in
            self?.focusHoldTimedOut(generation: generation)
        }
    }

    /// The live preview's frame in this view; taps outside it don't focus.
    func activePreviewRect() -> CGRect? {
        guard isCaptureSessionRunning else { return nil }
        let unit = CGRect(x: 0, y: 0, width: 1, height: 1)
        let rect = capturePreviewView.previewLayer.layerRectConverted(fromMetadataOutputRect: unit)
        guard rect.width > 0, rect.height > 0 else { return nil }
        return capturePreviewView.convert(rect, to: view)
    }

    /// A point in this view as a focus point of interest.
    func focusDevicePoint(forViewPoint point: CGPoint) -> CGPoint? {
        let layerPoint = capturePreviewView.convert(point, from: view)
        return capturePreviewView.previewLayer.captureDevicePointConverted(fromLayerPoint: layerPoint)
    }

    func applyFocus(_ request: CameraFocusRequest) {
        capture.applyFocus(request)
    }

    /// Listens for `device`'s scene changes, which hand a tap focus back to the centre.
    func trackFocus(of device: AVCaptureDevice) {
        endFocusTracking()
        // A virtual camera may report the change from the lens in use.
        let deviceIDs = Set([device.uniqueID] + device.constituentDevices.map(\.uniqueID))
        subjectAreaObserver = NotificationCenter.default.addObserver(
            forName: AVCaptureDevice.subjectAreaDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let changed = notification.object as? AVCaptureDevice, deviceIDs.contains(changed.uniqueID) else { return }
            MainActor.assumeIsolated {
                self?.sceneChanged()
            }
        }
    }

    /// Forgets any tap focus and stops listening for scene changes.
    func endFocusTracking() {
        if let subjectAreaObserver {
            NotificationCenter.default.removeObserver(subjectAreaObserver)
            self.subjectAreaObserver = nil
        }
        focusState.reset()
        focusIndicator.hide()
    }

    private func focusHoldTimedOut(generation: Int) {
        guard let request = focusState.holdTimedOut(generation: generation) else { return }
        applyFocus(request)
    }

    private func sceneChanged() {
        guard let request = focusState.sceneChanged() else { return }
        applyFocus(request)
        focusIndicator.hide()
    }

    // MARK: - Capture

    @objc private func shutterTapped() {
        guard !isCapturing, !hasLeft else { return }
        takePhoto()
    }

    // Changing the active device or suspending the torch must leave the saved choice intact.
    func setLightDevice(_ device: AVCaptureDevice?) {
        guard offersFlash else { return }
        if lightDevice !== device { setTorch(false) }
        lightDevice = device
        if let device { hasLight = device.hasTorch || device.hasFlash }
        updateFlash()
    }

    var isTorchLit: Bool { lightDevice?.isTorchActive == true }

    @discardableResult
    func setTorch(_ on: Bool) -> Bool {
        guard let device = lightDevice, device.hasTorch else { return false }
        let mode: AVCaptureDevice.TorchMode = on ? .on : .off
        guard !on || (!hasLeft && UIApplication.shared.applicationState == .active && device.isTorchAvailable),
              device.isTorchModeSupported(mode) else { return false }
        if device.torchMode == mode, device.isTorchActive == on { return true }
        do {
            try device.lockForConfiguration()
            defer { device.unlockForConfiguration() }
            device.torchMode = mode
            return true
        } catch {
            logger.error("[FoodCamera] Could not change the torch: \(error.localizedDescription)")
            return false
        }
    }

    @objc private func flashTapped() {
        guard !hasLeft, !isCapturing else { return }
        if layout.mode == .barcode {
            barcodeLightOn.toggle()
        } else {
            switch photoFlashMode {
            case .auto: photoFlashMode = .on
            case .on: photoFlashMode = .off
            default: photoFlashMode = .auto
            }
            FudCameraSettings.setFlashMode(photoFlashMode)
        }
        UISelectionFeedbackGenerator().selectionChanged()
        updateFlash()
    }

    func updateFlash() {
        var available = hasLight
        #if DEBUG
        if FudCameraDemo.isActive { available = true }
        #endif
        flashButton.isHidden = !offersFlash || !available
        let mode: AVCaptureDevice.FlashMode = layout.mode == .barcode ? (barcodeLightOn ? .on : .off) : photoFlashMode
        let on = mode == .on
        setTorch(on && !flashButton.isHidden)
        guard !flashButton.isHidden else { return }
        let title: String
        let symbol: String
        switch mode {
        case .on: (title, symbol) = (String(localized: "On", table: "FudCamera"), "bolt.fill")
        case .off: (title, symbol) = (String(localized: "Off", table: "FudCamera"), "bolt.slash.fill")
        default: (title, symbol) = (String(localized: "Auto", table: "FudCamera"), "bolt.badge.a.fill")
        }
        var config = UIButton.Configuration.filled()
        config.image = UIImage(systemName: symbol) ?? UIImage(systemName: "bolt.fill")
        config.imagePadding = 6
        config.cornerStyle = .capsule
        config.contentInsets = NSDirectionalEdgeInsets(top: 8, leading: 14, bottom: 8, trailing: 14)
        config.attributedTitle = AttributedString(title, attributes: AttributeContainer([.font: UIFont.systemFont(ofSize: 15, weight: .bold)]))
        config.baseBackgroundColor = on ? .systemYellow : Self.buttonBackground
        config.baseForegroundColor = on ? .black : .white
        flashButton.configuration = config
        flashButton.accessibilityLabel = String(localized: "Flash", table: "FudCamera")
        flashButton.accessibilityValue = title
    }

    /// Takes a photo with AVFoundation. The AR camera overrides this while ARKit runs.
    func takePhoto() {
        #if DEBUG
        if FudCameraDemo.isActive, let image = demoFeed?.image {
            deliver(image, scale: nil)
            return
        }
        #endif
        guard isCaptureSessionRunning else { return }
        isCapturing = true
        // The photo comes out the way the phone is held, like the system camera's.
        let angle = rotationCoordinator?.videoRotationAngleForHorizonLevelCapture ?? 90
        capture.capturePhoto(
            videoRotationAngle: angle,
            flashMode: photoFlashMode,
            willCapture: { [weak self] in
                DispatchQueue.main.async { self?.flashPreview() }
            },
            completion: { [weak self] image in
                DispatchQueue.main.async { self?.photoCaptureDidFinish(image) }
            }
        )
    }

    private func photoCaptureDidFinish(_ image: UIImage?) {
        guard !hasLeft else { return }
        guard let image else {
            isCapturing = false
            return
        }
        deliver(image, scale: nil)
    }

    /// Hands the photo over; this camera is done.
    func deliver(_ image: UIImage, scale: PortionScale?) {
        hasLeft = true
        onCapture?(image, scale)
    }

    private func flashPreview() {
        capturePreviewView.layer.opacity = 0
        UIView.animate(withDuration: 0.25) {
            self.capturePreviewView.layer.opacity = 1
        }
    }

    @objc private func cancelTapped() {
        hasLeft = true
        onCancel?()
    }

    // MARK: - Fud AI camera: AR switch, Photo / Barcode, tip

    /// What the camera shows and runs now, from the stored settings.
    func currentLayout() -> FudCameraLayout {
        FudCameraLayout.make(
            mode: requestedMode,
            arSupported: arSupported,
            arEnabled: FudCameraSettings.isAREnabled(),
            barcodeAvailable: barcodeAvailable,
            autoDetect: FudCameraSettings.autoDetectsBarcodes()
        )
    }

    /// Re-reads the settings and applies any change.
    func refreshLayout() {
        let old = layout
        let new = currentLayout()
        guard new != old else { return }
        layout = new
        barcodeFilter.reset()
        applyLayoutToControls()
        if isCaptureSessionRunning {
            capture.setBarcodeTypes(new.watchesForBarcodes ? FudCameraSettings.barcodeTypes : [])
            updateCaptureZoom()
        }
        layoutDidChange(from: old, to: new)
    }

    /// The AR camera switches between ARKit and AVFoundation here.
    func layoutDidChange(from old: FudCameraLayout, to new: FudCameraLayout) {}

    /// A barcode read by the AVFoundation camera or, in AR, by Vision on the AR frames.
    func barcodeSeen(_ code: String) {
        guard !hasLeft, !isCapturing, layout.watchesForBarcodes, tipView == nil else { return }
        let now = ProcessInfo.processInfo.systemUptime
        guard let value = barcodeFilter.see(code, at: now, required: BarcodeSightingFilter.requiredSightings(for: layout.mode)) else { return }
        hasLeft = true
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        onBarcode?(value)
    }

    /// Barcodes get the scanner's zoom so people don't hold them closer than the lens focuses.
    private func updateCaptureZoom() {
        guard isCaptureSessionRunning else { return }
        capture.setZoom(forBarcodes: layout.mode == .barcode)
    }

    @objc private func arButtonTapped() {
        guard !hasLeft, !isCapturing else { return }
        FudCameraSettings.setAREnabled(!FudCameraSettings.isAREnabled())
        UISelectionFeedbackGenerator().selectionChanged()
        refreshLayout()
    }

    @objc private func modeChanged() {
        requestedMode = modeControl.selectedSegmentIndex == 1 ? .barcode : .photo
        barcodeLightOn = photoFlashMode == .on
        refreshLayout()
    }

    private func buildFudCameraControls() {
        flashButton.accessibilityIdentifier = "camera.flash"
        flashButton.addTarget(self, action: #selector(flashTapped), for: .touchUpInside)
        flashButton.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(flashButton)

        var arConfiguration = UIButton.Configuration.filled()
        arConfiguration.image = UIImage(systemName: "arkit")
        arConfiguration.imagePadding = 6
        arConfiguration.cornerStyle = .capsule
        arConfiguration.contentInsets = NSDirectionalEdgeInsets(top: 8, leading: 14, bottom: 8, trailing: 14)
        arButton.configuration = arConfiguration
        arButton.accessibilityLabel = String(localized: "AR portion mode", table: "FudCamera")
        arButton.accessibilityIdentifier = "camera.ar"
        arButton.addTarget(self, action: #selector(arButtonTapped), for: .touchUpInside)
        arButton.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(arButton)
        // The labels have a fixed size, so very large text would only blow up the icons.
        flashButton.maximumContentSizeCategory = .extraExtraExtraLarge
        arButton.maximumContentSizeCategory = .extraExtraExtraLarge

        modeControl.insertSegment(withTitle: String(localized: "Photo", table: "FudCamera"), at: 0, animated: false)
        modeControl.insertSegment(withTitle: String(localized: "Barcode", table: "FudCamera"), at: 1, animated: false)
        modeControl.selectedSegmentIndex = 0
        modeControl.selectedSegmentTintColor = .white
        modeControl.backgroundColor = UIColor.black.withAlphaComponent(0.45)
        modeControl.setTitleTextAttributes([.foregroundColor: UIColor.black, .font: UIFont.systemFont(ofSize: 15, weight: .semibold)], for: .selected)
        modeControl.setTitleTextAttributes([.foregroundColor: UIColor.white, .font: UIFont.systemFont(ofSize: 15, weight: .semibold)], for: .normal)
        modeControl.accessibilityIdentifier = "camera.mode"
        modeControl.addTarget(self, action: #selector(modeChanged), for: .valueChanged)
        modeControl.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(modeControl)

        scanFrame.layer.borderColor = UIColor.white.cgColor
        scanFrame.layer.borderWidth = 3
        scanFrame.layer.cornerRadius = 16
        scanFrame.isUserInteractionEnabled = false
        scanFrame.accessibilityIdentifier = "camera.scanFrame"
        scanFrame.translatesAutoresizingMaskIntoConstraints = false
        view.insertSubview(scanFrame, belowSubview: bottomBar)

        scanHint.text = String(localized: "Point the camera at a barcode", table: "FudCamera")
        scanHint.textColor = .white
        scanHint.font = .preferredFont(forTextStyle: .headline)
        scanHint.adjustsFontForContentSizeCategory = true
        scanHint.maximumContentSizeCategory = .accessibilityLarge
        scanHint.textAlignment = .center
        scanHint.numberOfLines = 0
        scanHint.translatesAutoresizingMaskIntoConstraints = false
        scanHintBackground.backgroundColor = UIColor.black.withAlphaComponent(0.6)
        scanHintBackground.layer.cornerRadius = 18
        scanHintBackground.layer.cornerCurve = .continuous
        scanHintBackground.isUserInteractionEnabled = false
        scanHintBackground.accessibilityIdentifier = "camera.scanHint"
        scanHintBackground.translatesAutoresizingMaskIntoConstraints = false
        scanHintBackground.addSubview(scanHint)
        view.insertSubview(scanHintBackground, belowSubview: bottomBar)

        let guide = view.safeAreaLayoutGuide
        let scanFrameWidth = scanFrame.widthAnchor.constraint(
            equalTo: view.widthAnchor, multiplier: BackCameraSelection.barcodeScanFrameWidthFraction
        )
        // Gives way on a short, wide screen (an iPad on its side), where it would reach the switcher.
        scanFrameWidth.priority = .defaultHigh
        NSLayoutConstraint.activate([
            // Flash and AR sit right above the shutter bar, in reach of the thumb. The switcher
            // gets its own row above them: with long translations the three don't fit in one.
            flashButton.leadingAnchor.constraint(equalTo: guide.leadingAnchor, constant: 16),
            flashButton.centerYAnchor.constraint(equalTo: arButton.centerYAnchor),
            flashButton.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
            flashButton.trailingAnchor.constraint(lessThanOrEqualTo: arButton.leadingAnchor, constant: -8),
            arButton.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
            arButton.bottomAnchor.constraint(equalTo: bottomBar.topAnchor, constant: -8),
            arButton.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -16),

            modeControl.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            modeControl.bottomAnchor.constraint(equalTo: arButton.topAnchor, constant: -6),
            modeControl.widthAnchor.constraint(greaterThanOrEqualToConstant: 220),
            modeControl.leadingAnchor.constraint(greaterThanOrEqualTo: guide.leadingAnchor, constant: 16),
            modeControl.heightAnchor.constraint(equalToConstant: 44),

            scanFrame.centerXAnchor.constraint(equalTo: capturePreviewView.centerXAnchor),
            scanFrame.centerYAnchor.constraint(equalTo: capturePreviewView.centerYAnchor),
            scanFrameWidth,
            scanFrame.heightAnchor.constraint(equalTo: scanFrame.widthAnchor, multiplier: 0.5),
            scanFrame.bottomAnchor.constraint(lessThanOrEqualTo: modeControl.topAnchor, constant: -12),

            scanHintBackground.bottomAnchor.constraint(equalTo: scanFrame.topAnchor, constant: -18),
            scanHintBackground.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            scanHintBackground.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -48),
            scanHint.leadingAnchor.constraint(equalTo: scanHintBackground.leadingAnchor, constant: 16),
            scanHint.trailingAnchor.constraint(equalTo: scanHintBackground.trailingAnchor, constant: -16),
            scanHint.topAnchor.constraint(equalTo: scanHintBackground.topAnchor, constant: 8),
            scanHint.bottomAnchor.constraint(equalTo: scanHintBackground.bottomAnchor, constant: -8),
        ])
    }

    private func applyLayoutToControls() {
        updateFlash()
        arButton.isHidden = !layout.showsARToggle
        let arOn = FudCameraSettings.isAREnabled()
        arButton.configuration?.attributedTitle = AttributedString(
            String(localized: "AR", table: "FudCamera"),
            attributes: AttributeContainer([.font: UIFont.systemFont(ofSize: 15, weight: .bold)])
        )
        arButton.configuration?.baseBackgroundColor = arOn ? .systemYellow : Self.buttonBackground
        arButton.configuration?.baseForegroundColor = arOn ? .black : .white
        arButton.accessibilityValue = arOn
            ? String(localized: "On", table: "FudCamera")
            : String(localized: "Off", table: "FudCamera")
        modeControl.isHidden = !layout.showsModeSwitcher
        modeControl.selectedSegmentIndex = layout.mode == .barcode ? 1 : 0
        shutterOuter.isHidden = !layout.showsShutter
        shutterButton.isHidden = !layout.showsShutter
        scanFrame.isHidden = !layout.showsScanFrame
        scanHintBackground.isHidden = !layout.showsScanFrame
    }

    private func showTipIfNeeded() {
        guard offersTip, tipView == nil, !hasLeft,
              FudCameraSettings.shouldShowTip(barcodeAvailable: barcodeAvailable) else { return }
        FudCameraSettings.markTipSeen()

        let card = UIView()
        card.backgroundColor = UIColor.secondarySystemBackground
        card.overrideUserInterfaceStyle = .dark
        card.layer.cornerRadius = 22
        card.accessibilityIdentifier = "camera.tip"

        let title = UILabel()
        title.text = String(localized: "New in the camera", table: "FudCamera")
        title.font = UIFontMetrics(forTextStyle: .title3).scaledFont(for: .systemFont(ofSize: 20, weight: .bold))
        title.adjustsFontForContentSizeCategory = true
        title.textColor = .label
        title.numberOfLines = 0

        let stack = UIStackView(arrangedSubviews: [title])
        stack.axis = .vertical
        stack.spacing = 14
        for line in FudCameraTipLine.lines(showsARToggle: layout.showsARToggle || (arSupported && layout.mode == .photo)) {
            stack.addArrangedSubview(tipRow(line))
        }
        var configuration = UIButton.Configuration.filled()
        configuration.title = String(localized: "Got it", table: "FudCamera")
        configuration.baseBackgroundColor = .white
        configuration.baseForegroundColor = .black
        configuration.cornerStyle = .capsule
        configuration.buttonSize = .large
        let button = UIButton(configuration: configuration, primaryAction: UIAction { [weak self] _ in
            self?.dismissTip()
        })
        button.accessibilityIdentifier = "camera.tip.dismiss"
        stack.setCustomSpacing(20, after: stack.arrangedSubviews.last ?? title)
        stack.addArrangedSubview(button)
        stack.translatesAutoresizingMaskIntoConstraints = false
        card.addSubview(stack)

        let dim = UIView()
        dim.backgroundColor = UIColor.black.withAlphaComponent(0.45)
        dim.translatesAutoresizingMaskIntoConstraints = false
        dim.addSubview(card)
        card.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(dim)
        NSLayoutConstraint.activate([
            dim.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            dim.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            dim.topAnchor.constraint(equalTo: view.topAnchor),
            dim.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            card.centerXAnchor.constraint(equalTo: dim.centerXAnchor),
            card.centerYAnchor.constraint(equalTo: dim.centerYAnchor, constant: -40),
            card.widthAnchor.constraint(equalTo: dim.widthAnchor, constant: -48),
            stack.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 22),
            stack.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -22),
            stack.topAnchor.constraint(equalTo: card.topAnchor, constant: 22),
            stack.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -22),
        ])
        dim.alpha = 0
        UIView.animate(withDuration: 0.25) { dim.alpha = 1 }
        tipView = dim
        UIAccessibility.post(notification: .screenChanged, argument: title)
    }

    private func tipRow(_ line: FudCameraTipLine) -> UIView {
        let symbol: String
        let text: String
        switch line {
        case .arToggle:
            symbol = "arkit"
            text = String(localized: "Turn AR on or off right here.", table: "FudCamera")
        case .barcodeMode:
            symbol = "barcode.viewfinder"
            text = String(localized: "Switch to Barcode to scan a product.", table: "FudCamera")
        case .autoDetect:
            symbol = "gearshape"
            text = String(localized: "Turn on Auto-detect barcodes in Settings to scan without switching.", table: "FudCamera")
        }
        let icon = UIImageView(image: UIImage(systemName: symbol))
        icon.tintColor = .systemYellow
        icon.contentMode = .scaleAspectFit
        icon.preferredSymbolConfiguration = UIImage.SymbolConfiguration(pointSize: 20, weight: .semibold)
        icon.setContentHuggingPriority(.required, for: .horizontal)
        icon.widthAnchor.constraint(equalToConstant: 28).isActive = true
        let label = UILabel()
        label.text = text
        label.font = .preferredFont(forTextStyle: .body)
        label.adjustsFontForContentSizeCategory = true
        label.textColor = .label
        label.numberOfLines = 0
        let row = UIStackView(arrangedSubviews: [icon, label])
        row.spacing = 12
        row.alignment = .center
        return row
    }

    private func dismissTip() {
        guard let tipView else { return }
        self.tipView = nil
        UIView.animate(withDuration: 0.2) {
            tipView.alpha = 0
        } completion: { _ in
            tipView.removeFromSuperview()
        }
    }

    #if DEBUG
    /// Simulators have no camera: a drawn table and plate stand in for the feed.
    private func showDemoFeed() {
        guard demoFeed == nil else { return }
        let feed = UIImageView(image: FudCameraDemo.placeholderImage())
        feed.contentMode = .scaleAspectFit
        feed.translatesAutoresizingMaskIntoConstraints = false
        view.insertSubview(feed, aboveSubview: capturePreviewView)
        NSLayoutConstraint.activate([
            feed.leadingAnchor.constraint(equalTo: capturePreviewView.leadingAnchor),
            feed.trailingAnchor.constraint(equalTo: capturePreviewView.trailingAnchor),
            feed.topAnchor.constraint(equalTo: capturePreviewView.topAnchor),
            feed.bottomAnchor.constraint(equalTo: capturePreviewView.bottomAnchor),
        ])
        demoFeed = feed
    }
    #endif

    // MARK: - Layout

    private func buildBottomBar() {
        bottomBar.backgroundColor = UIColor.black.withAlphaComponent(0.6)
        bottomBar.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(bottomBar)

        shutterOuter.backgroundColor = .white
        shutterOuter.layer.cornerRadius = 37
        shutterOuter.isUserInteractionEnabled = false
        shutterOuter.translatesAutoresizingMaskIntoConstraints = false
        bottomBar.addSubview(shutterOuter)

        let shutterInner = UIView()
        shutterInner.backgroundColor = .white
        shutterInner.layer.cornerRadius = 32
        shutterInner.layer.borderWidth = 2
        shutterInner.layer.borderColor = UIColor.black.withAlphaComponent(0.15).cgColor
        shutterInner.isUserInteractionEnabled = false
        shutterInner.translatesAutoresizingMaskIntoConstraints = false
        shutterOuter.addSubview(shutterInner)

        shutterButton.accessibilityLabel = String(localized: "Take photo")
        shutterButton.translatesAutoresizingMaskIntoConstraints = false
        shutterButton.addTarget(self, action: #selector(shutterTapped), for: .touchUpInside)
        bottomBar.addSubview(shutterButton)

        let cancelButton = UIButton(type: .system)
        cancelButton.setTitle(String(localized: "Cancel"), for: .normal)
        cancelButton.setTitleColor(.white, for: .normal)
        cancelButton.titleLabel?.font = .systemFont(ofSize: 17)
        cancelButton.translatesAutoresizingMaskIntoConstraints = false
        cancelButton.addTarget(self, action: #selector(cancelTapped), for: .touchUpInside)
        bottomBar.addSubview(cancelButton)

        NSLayoutConstraint.activate([
            bottomBar.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            bottomBar.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            bottomBar.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            bottomBar.heightAnchor.constraint(equalToConstant: Self.bottomBarHeight),

            shutterOuter.centerXAnchor.constraint(equalTo: bottomBar.centerXAnchor),
            shutterOuter.centerYAnchor.constraint(equalTo: bottomBar.topAnchor, constant: 50),
            shutterOuter.widthAnchor.constraint(equalToConstant: 74),
            shutterOuter.heightAnchor.constraint(equalToConstant: 74),
            shutterInner.centerXAnchor.constraint(equalTo: shutterOuter.centerXAnchor),
            shutterInner.centerYAnchor.constraint(equalTo: shutterOuter.centerYAnchor),
            shutterInner.widthAnchor.constraint(equalToConstant: 64),
            shutterInner.heightAnchor.constraint(equalToConstant: 64),
            shutterButton.leadingAnchor.constraint(equalTo: shutterOuter.leadingAnchor),
            shutterButton.trailingAnchor.constraint(equalTo: shutterOuter.trailingAnchor),
            shutterButton.topAnchor.constraint(equalTo: shutterOuter.topAnchor),
            shutterButton.bottomAnchor.constraint(equalTo: shutterOuter.bottomAnchor),

            cancelButton.leadingAnchor.constraint(equalTo: bottomBar.leadingAnchor, constant: 20),
            cancelButton.centerYAnchor.constraint(equalTo: shutterOuter.centerYAnchor),
        ])

        if let titleText {
            let label = UILabel()
            label.text = titleText
            label.textColor = .white
            label.font = .systemFont(ofSize: 17, weight: .semibold)
            label.translatesAutoresizingMaskIntoConstraints = false
            bottomBar.addSubview(label)
            NSLayoutConstraint.activate([
                label.centerXAnchor.constraint(equalTo: bottomBar.centerXAnchor),
                label.topAnchor.constraint(equalTo: shutterOuter.bottomAnchor, constant: 14),
            ])
        }
    }

    private func showMessage(_ text: String, offersSettings: Bool) {
        removeMessage()
        shutterButton.isEnabled = false

        let label = UILabel()
        label.text = text
        label.textColor = .white
        label.font = .preferredFont(forTextStyle: .headline)
        label.adjustsFontForContentSizeCategory = true
        label.textAlignment = .center
        label.numberOfLines = 0

        let stack = UIStackView(arrangedSubviews: [label])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 16
        if offersSettings {
            var configuration = UIButton.Configuration.filled()
            configuration.title = String(localized: "Open Settings")
            configuration.baseBackgroundColor = .white
            configuration.baseForegroundColor = .black
            configuration.cornerStyle = .capsule
            let button = UIButton(configuration: configuration, primaryAction: UIAction { _ in
                guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                UIApplication.shared.open(url)
            })
            stack.addArrangedSubview(button)
        }
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.insertSubview(stack, belowSubview: bottomBar)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: capturePreviewView.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: capturePreviewView.centerYAnchor),
            stack.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -64),
            label.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -64),
        ])
        messageView = stack
    }

    private func removeMessage() {
        messageView?.removeFromSuperview()
        messageView = nil
        shutterButton.isEnabled = true
    }
}

/// A view whose layer is the capture preview.
final class CameraPreviewView: UIView {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }

    var previewLayer: AVCaptureVideoPreviewLayer {
        // The layer class above guarantees the type.
        layer as! AVCaptureVideoPreviewLayer
    }
}

// MARK: - Capture session

/// The AVFoundation side of `FoodCameraController`. Session work runs on its own queue.
nonisolated final class FoodPhotoCapture: NSObject, @unchecked Sendable {
    enum StartResult: @unchecked Sendable {
        case started(AVCaptureDevice)
        case denied
        case unavailable
    }

    let session = AVCaptureSession()

    private let queue = DispatchQueue(label: "com.apoorvdarshan.calorietracker.foodcamera")
    private let photoOutput = AVCapturePhotoOutput()
    private let metadataOutput = AVCaptureMetadataOutput()
    private let metadataDelegate = BarcodeMetadataDelegate()
    private let lock = NSLock()
    /// Guarded by `lock`. Grows with every start and stop, so a start that finishes
    /// after `stop()` (for example behind the permission prompt) doesn't run the camera.
    private var generation = 0
    // Confined to `queue`.
    /// Set once the session has its camera and photo output; until then every start retries.
    private var device: AVCaptureDevice?
    private var photoDimensions: CMVideoDimensions?
    private var shouldRun = false
    private var capturesInFlight: [Int64: PhotoCaptureDelegate] = [:]
    /// The barcode types to look for; empty when the camera isn't watching for barcodes.
    private var barcodeTypes: [AVMetadataObject.ObjectType] = []
    private var hasMetadataOutput = false

    /// Gets every barcode the camera reads, on the session queue.
    var onBarcode: (@Sendable (String) -> Void)? {
        get { metadataDelegate.handler }
        set { metadataDelegate.handler = newValue }
    }
    private var runtimeErrorObserver: NSObjectProtocol?

    deinit {
        if let runtimeErrorObserver {
            NotificationCenter.default.removeObserver(runtimeErrorObserver)
        }
    }

    /// Asks for camera access when needed, then starts the camera.
    func start(completion: @escaping @Sendable (StartResult) -> Void) {
        let number = lock.withLock {
            generation += 1
            return generation
        }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            queue.async { [self] in completion(startOnQueue(number)) }
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [self] granted in
                guard granted else {
                    completion(.denied)
                    return
                }
                queue.async { [self] in completion(startOnQueue(number)) }
            }
        default:
            completion(.denied)
        }
    }

    func stop() {
        lock.withLock { generation += 1 }
        queue.async { [self] in
            shouldRun = false
            if session.isRunning {
                session.stopRunning()
            }
        }
    }

    /// Sets up the camera without starting it, so a later start is quicker. Only once
    /// camera access is granted (the AR camera calls it while ARKit runs).
    func prepare() {
        guard AVCaptureDevice.authorizationStatus(for: .video) == .authorized else { return }
        queue.async { [self] in
            if device == nil { configure() }
        }
    }

    /// Looks for these barcode types, or none.
    func setBarcodeTypes(_ types: [AVMetadataObject.ObjectType]) {
        queue.async { [self] in
            barcodeTypes = types
            applyBarcodeTypes()
        }
    }

    /// The system camera's 1× for photos, the barcode scanner's zoom for barcodes.
    func setZoom(forBarcodes: Bool) {
        queue.async { [self] in
            guard let device, session.isRunning else { return }
            let zoom = forBarcodes
                ? // The whole frame shows (aspect fit), so the scan frame's share is its share of the width.
                BackCameraSelection.barcodeZoomFactor(for: device, previewSize: nil)
                : BackCameraSelection.wideAngleZoomFactor(for: device)
            CameraDeviceConfigurator.setZoomFactor(zoom, on: device)
        }
    }

    private func applyBarcodeTypes() {
        guard hasMetadataOutput else { return }
        let available = metadataOutput.availableMetadataObjectTypes
        metadataOutput.metadataObjectTypes = barcodeTypes.filter(available.contains)
    }

    func applyFocus(_ request: CameraFocusRequest) {
        queue.async { [self] in
            guard let device, session.isRunning else { return }
            CameraDeviceConfigurator.apply(request, to: device)
        }
    }

    /// Takes a photo rotated to `videoRotationAngle`; `completion` gets nil if it fails.
    func capturePhoto(
        videoRotationAngle: CGFloat,
        flashMode: AVCaptureDevice.FlashMode,
        willCapture: @escaping @Sendable () -> Void,
        completion: @escaping @Sendable (UIImage?) -> Void
    ) {
        queue.async { [self] in
            guard session.isRunning, let connection = photoOutput.connection(with: .video) else {
                completion(nil)
                return
            }
            if connection.isVideoRotationAngleSupported(videoRotationAngle) {
                connection.videoRotationAngle = videoRotationAngle
            }
            // JPEG with balanced quality, as the default settings are.
            let settings = AVCapturePhotoSettings()
            if let photoDimensions {
                settings.maxPhotoDimensions = photoDimensions
            }
            // A live torch already lights the shot. Keep flash as a fallback if it couldn't start.
            if device?.isTorchActive != true, photoOutput.supportedFlashModes.contains(flashMode) {
                settings.flashMode = flashMode
            }
            let id = settings.uniqueID
            let delegate = PhotoCaptureDelegate(willCapture: willCapture) { [weak self] image in
                self?.queue.async { [weak self] in
                    self?.capturesInFlight[id] = nil
                }
                completion(image)
            }
            // The photo output holds its delegate weakly.
            capturesInFlight[id] = delegate
            photoOutput.capturePhoto(with: settings, delegate: delegate)
        }
    }

    // MARK: Queue

    private func startOnQueue(_ number: Int) -> StartResult {
        guard lock.withLock({ number == generation }) else { return .unavailable }
        if device == nil {
            configure()
        }
        guard let device else { return .unavailable }
        if !session.isRunning {
            // Every start looks like the system camera: 1×, continuous autofocus.
            CameraDeviceConfigurator.configureForCapture(
                device,
                zoomFactor: BackCameraSelection.wideAngleZoomFactor(for: device),
                rangeRestriction: .none
            )
            session.startRunning()
        }
        shouldRun = session.isRunning
        return session.isRunning ? .started(device) : .unavailable
    }

    /// Leaves the session empty when it fails, so a later start can try again.
    private func configure() {
        session.beginConfiguration()
        if session.canSetSessionPreset(.photo) {
            session.sessionPreset = .photo
        }
        guard let camera = BackCameraSelection.preferredBackVideoCaptureDevice(),
              let input = try? AVCaptureDeviceInput(device: camera),
              session.canAddInput(input) else {
            session.commitConfiguration()
            logger.error("[FoodCamera] The back camera isn't available")
            return
        }
        session.addInput(input)
        guard session.canAddOutput(photoOutput) else {
            session.removeInput(input)
            session.commitConfiguration()
            logger.error("[FoodCamera] Can't add the photo output")
            return
        }
        session.addOutput(photoOutput)
        // Barcode mode and Auto-detect read codes from the same session; no types, no work.
        if session.canAddOutput(metadataOutput) {
            session.addOutput(metadataOutput)
            metadataOutput.setMetadataObjectsDelegate(metadataDelegate, queue: queue)
            hasMetadataOutput = true
        }
        // Allows optical image stabilisation for photos; each photo still asks for balanced.
        photoOutput.maxPhotoQualityPrioritization = .quality
        session.commitConfiguration()

        // The session picks the format on commit, and the photo size depends on it.
        if let dimensions = BackCameraSelection.photoDimensions(from: camera.activeFormat.supportedMaxPhotoDimensions) {
            photoOutput.maxPhotoDimensions = dimensions
            photoDimensions = dimensions
        }
        device = camera
        applyBarcodeTypes()
        if runtimeErrorObserver == nil {
            observeRuntimeErrors()
        }
    }

    private func observeRuntimeErrors() {
        runtimeErrorObserver = NotificationCenter.default.addObserver(
            forName: AVCaptureSession.runtimeErrorNotification,
            object: session,
            queue: nil
        ) { [weak self] notification in
            guard let error = notification.userInfo?[AVCaptureSessionErrorKey] as? AVError,
                  error.code == .mediaServicesWereReset else { return }
            self?.queue.async { [weak self] in
                guard let self, shouldRun, !session.isRunning else { return }
                session.startRunning()
            }
        }
    }
}

nonisolated private final class PhotoCaptureDelegate: NSObject, AVCapturePhotoCaptureDelegate, @unchecked Sendable {
    private let willCapture: @Sendable () -> Void
    private let completion: @Sendable (UIImage?) -> Void
    // Written and read only by the photo output's callbacks, which arrive in order.
    private var image: UIImage?

    init(willCapture: @escaping @Sendable () -> Void, completion: @escaping @Sendable (UIImage?) -> Void) {
        self.willCapture = willCapture
        self.completion = completion
    }

    func photoOutput(_ output: AVCapturePhotoOutput, willCapturePhotoFor resolvedSettings: AVCaptureResolvedPhotoSettings) {
        willCapture()
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        if let error {
            logger.error("[FoodCamera] Photo failed: \(error.localizedDescription, privacy: .public)")
            return
        }
        image = photo.fileDataRepresentation().flatMap { UIImage(data: $0) }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishCaptureFor resolvedSettings: AVCaptureResolvedPhotoSettings, error: Error?) {
        completion(image)
    }
}

nonisolated private final class BarcodeMetadataDelegate: NSObject, AVCaptureMetadataOutputObjectsDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var _handler: (@Sendable (String) -> Void)?

    var handler: (@Sendable (String) -> Void)? {
        get { lock.withLock { _handler } }
        set { lock.withLock { _handler = newValue } }
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard let code = metadataObjects.lazy
            .compactMap({ ($0 as? AVMetadataMachineReadableCodeObject)?.stringValue })
            .first(where: { !$0.isEmpty }) else { return }
        handler?(code)
    }
}
