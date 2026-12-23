import SwiftUI
import AVFoundation

// MARK: - Barcode Scanner
struct BarcodeScannerView: UIViewControllerRepresentable {
    let onScan: (String) -> Void
    let onCancel: () -> Void

    func makeUIViewController(context: Context) -> BarcodeScannerViewController {
        BarcodeScannerViewController(onScan: onScan, onCancel: onCancel)
    }

    func updateUIViewController(_ uiViewController: BarcodeScannerViewController, context: Context) {}
}

final class BarcodeScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let onScan: (String) -> Void
    private let onCancel: () -> Void
    private var session: AVCaptureSession?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var captureDevice: AVCaptureDevice?
    private var didScan = false
    private let focusIndicator = CameraFocusIndicatorView()
    private var focusState = CameraFocusState()
    private var subjectAreaObserver: NSObjectProtocol?
    /// The preview size the barcode zoom was worked out for.
    private var barcodeZoomPreviewSize: CGSize?

    init(onScan: @escaping (String) -> Void, onCancel: @escaping () -> Void) {
        self.onScan = onScan
        self.onCancel = onCancel
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        buildOverlay()
        checkCameraAccess()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
        updateBarcodeZoomForPreviewSize()
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if let subjectAreaObserver {
            NotificationCenter.default.removeObserver(subjectAreaObserver)
            self.subjectAreaObserver = nil
        }
        focusState.reset()
        focusIndicator.hide()
        let session = session
        DispatchQueue.global(qos: .userInitiated).async {
            session?.stopRunning()
        }
    }

    private func checkCameraAccess() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            configureSession()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                DispatchQueue.main.async {
                    if granted {
                        self?.configureSession()
                    } else {
                        self?.showCameraUnavailable(String(localized: "Camera access is needed to scan barcodes."))
                    }
                }
            }
        case .denied, .restricted:
            showCameraUnavailable(String(localized: "Camera access is needed to scan barcodes."))
        @unknown default:
            showCameraUnavailable(String(localized: "Camera is unavailable."))
        }
    }

    private func configureSession() {
        let session = AVCaptureSession()
        session.beginConfiguration()

        guard let camera = BackCameraSelection.preferredBackVideoCaptureDevice(),
              let input = try? AVCaptureDeviceInput(device: camera),
              session.canAddInput(input) else {
            session.commitConfiguration()
            showCameraUnavailable(String(localized: "Camera is unavailable."))
            return
        }
        session.addInput(input)
        captureDevice = camera

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            session.commitConfiguration()
            showCameraUnavailable(String(localized: "Barcode scanning is unavailable."))
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)

        let supportedTypes: [AVMetadataObject.ObjectType] = [
            .ean13,
            .ean8,
            .upce,
            .code128,
            .code39,
            .code93,
            .itf14,
            .interleaved2of5
        ]
        let availableTypes = supportedTypes.filter { output.availableMetadataObjectTypes.contains($0) }
        guard !availableTypes.isEmpty else {
            session.commitConfiguration()
            showCameraUnavailable(String(localized: "Barcode scanning is unavailable."))
            return
        }
        output.metadataObjectTypes = availableTypes
        session.commitConfiguration()
        // Zoom and focus go on after the session has picked its format.
        configureCameraForBarcodeScanning(camera)
        observeSubjectAreaChanges(of: camera)

        let previewLayer = AVCaptureVideoPreviewLayer(session: session)
        previewLayer.videoGravity = .resizeAspectFill
        previewLayer.frame = view.bounds
        view.layer.insertSublayer(previewLayer, at: 0)

        self.session = session
        self.previewLayer = previewLayer
        installTapToFocusGestureIfNeeded()

        DispatchQueue.global(qos: .userInitiated).async {
            session.startRunning()
        }
    }

    private func installTapToFocusGestureIfNeeded() {
        guard view.gestureRecognizers?.contains(where: { $0 is UITapGestureRecognizer }) != true else { return }
        let tap = UITapGestureRecognizer(target: self, action: #selector(previewTapped(_:)))
        tap.cancelsTouchesInView = false
        view.addGestureRecognizer(tap)
    }

    /// Tap to focus and expose there, like the system camera; see `CameraFocusState`.
    @objc private func previewTapped(_ recognizer: UITapGestureRecognizer) {
        guard recognizer.state == .ended,
              let previewLayer,
              let camera = captureDevice else { return }
        let layerPoint = recognizer.location(in: view)
        if view.hitTest(layerPoint, with: nil) is UIControl { return }
        let devicePoint = previewLayer.captureDevicePointConverted(fromLayerPoint: layerPoint)
        CameraDeviceConfigurator.apply(focusState.userFocus(at: devicePoint), to: camera)
        focusIndicator.show(at: layerPoint)
        let generation = focusState.generation
        DispatchQueue.main.asyncAfter(deadline: .now() + CameraFocusState.userFocusTimeout) { [weak self] in
            self?.focusHoldTimedOut(generation: generation)
        }
    }

    private func focusHoldTimedOut(generation: Int) {
        guard session?.isRunning == true, let camera = captureDevice,
              let request = focusState.holdTimedOut(generation: generation) else { return }
        CameraDeviceConfigurator.apply(request, to: camera)
    }

    private func sceneChanged() {
        guard session?.isRunning == true, let camera = captureDevice,
              let request = focusState.sceneChanged() else { return }
        CameraDeviceConfigurator.apply(request, to: camera)
        focusIndicator.hide()
    }

    private func observeSubjectAreaChanges(of camera: AVCaptureDevice) {
        // A virtual camera may report the change from the lens in use.
        let cameraIDs = Set([camera.uniqueID] + camera.constituentDevices.map(\.uniqueID))
        subjectAreaObserver = NotificationCenter.default.addObserver(
            forName: AVCaptureDevice.subjectAreaDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let changed = notification.object as? AVCaptureDevice, cameraIDs.contains(changed.uniqueID) else { return }
            MainActor.assumeIsolated {
                self?.sceneChanged()
            }
        }
    }

    /// Continuous autofocus limited to near subjects, starting at the system camera's 1×.
    /// The virtual camera starts at its 0.5× ultra-wide lens, which is fixed-focus on
    /// many iPhones, so close barcodes never sharpened there. At 1× it still switches to
    /// the ultra-wide macro lens by itself for close codes where the iPhone has one; on
    /// other iPhones it zooms in a little so codes fill the frame from a distance the
    /// lens can focus at.
    private func configureCameraForBarcodeScanning(_ camera: AVCaptureDevice) {
        let previewSize = view.bounds.isEmpty ? nil : view.bounds.size
        barcodeZoomPreviewSize = previewSize
        CameraDeviceConfigurator.configureForCapture(
            camera,
            zoomFactor: BackCameraSelection.barcodeZoomFactor(for: camera, previewSize: previewSize),
            rangeRestriction: .near
        )
    }

    /// The zoom allows for the sides the aspect-fill preview crops, which depends on the
    /// preview's size; the session can be configured before the first layout.
    private func updateBarcodeZoomForPreviewSize() {
        guard let camera = captureDevice, !view.bounds.isEmpty,
              view.bounds.size != barcodeZoomPreviewSize else { return }
        barcodeZoomPreviewSize = view.bounds.size
        CameraDeviceConfigurator.setZoomFactor(
            BackCameraSelection.barcodeZoomFactor(for: camera, previewSize: view.bounds.size),
            on: camera
        )
    }

    private func buildOverlay() {
        let closeButton = UIButton(type: .system)
        closeButton.setTitle(String(localized: "Cancel"), for: .normal)
        closeButton.setTitleColor(.white, for: .normal)
        closeButton.titleLabel?.font = Self.roundedFont(17)
        closeButton.translatesAutoresizingMaskIntoConstraints = false
        closeButton.addTarget(self, action: #selector(cancelTapped), for: .touchUpInside)
        view.addSubview(closeButton)

        let scanBox = UIView()
        scanBox.layer.borderColor = UIColor.white.withAlphaComponent(0.9).cgColor
        scanBox.layer.borderWidth = 3
        scanBox.layer.cornerRadius = AppLayout.cardCorner
        scanBox.layer.cornerCurve = .continuous
        scanBox.backgroundColor = UIColor.clear
        scanBox.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scanBox)

        let label = UILabel()
        label.text = String(localized: "Point the camera at the barcode")
        label.textColor = .white
        label.font = Self.roundedFont(18)
        label.textAlignment = .center
        label.numberOfLines = 0
        label.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(label)

        let hint = UILabel()
        hint.text = String(localized: "If the product is not found, scan the nutrition label instead.")
        hint.textColor = UIColor.white.withAlphaComponent(0.72)
        hint.font = Self.roundedFont(14, weight: .medium)
        hint.textAlignment = .center
        hint.numberOfLines = 0
        hint.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(hint)
        view.addSubview(focusIndicator)

        NSLayoutConstraint.activate([
            closeButton.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 14),
            closeButton.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 20),

            scanBox.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            scanBox.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -34),
            scanBox.widthAnchor.constraint(equalTo: view.widthAnchor, multiplier: BackCameraSelection.barcodeScanFrameWidthFraction),
            scanBox.heightAnchor.constraint(equalToConstant: 190),

            label.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 28),
            label.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -28),
            label.topAnchor.constraint(equalTo: scanBox.bottomAnchor, constant: 28),

            hint.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 36),
            hint.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -36),
            hint.topAnchor.constraint(equalTo: label.bottomAnchor, constant: 10)
        ])
    }

    private static func roundedFont(_ size: CGFloat, weight: UIFont.Weight = .semibold) -> UIFont {
        let font = UIFont.systemFont(ofSize: size, weight: weight)
        return font.fontDescriptor.withDesign(.rounded).map { UIFont(descriptor: $0, size: size) } ?? font
    }

    private func showCameraUnavailable(_ message: String) {
        let label = UILabel()
        label.text = message
        label.textColor = .white
        label.font = Self.roundedFont(18)
        label.textAlignment = .center
        label.numberOfLines = 0
        label.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(label)

        NSLayoutConstraint.activate([
            label.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            label.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            label.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 32),
            label.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -32)
        ])
    }

    @objc private func cancelTapped() {
        onCancel()
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didScan,
              let object = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let code = object.stringValue,
              !code.isEmpty else { return }

        didScan = true
        AppHaptics.impact(.medium)
        let session = session
        DispatchQueue.global(qos: .userInitiated).async {
            session?.stopRunning()
        }
        onScan(code)
    }
}
