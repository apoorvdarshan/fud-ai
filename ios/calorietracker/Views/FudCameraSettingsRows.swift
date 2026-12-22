import ARKit
import SwiftUI

/// The camera's switches in Settings. AR portion mode is the same stored value as the
/// AR switch in the camera.
struct FudCameraSettingsRows: View {
    @AppStorage(FudCameraSettings.arEnabledKey) private var arEnabled = true
    @AppStorage(FudCameraSettings.autoDetectBarcodesKey) private var autoDetectBarcodes = false

    private var arSupported: Bool {
        #if DEBUG
        if FudCameraDemo.isActive { return true }
        #endif
        return ARWorldTrackingConfiguration.isSupported
    }

    var body: some View {
        if arSupported {
            SettingsHelpRow(String(localized: "AR portion mode", table: "FudCamera"), systemImage: "arkit", help: .arPortion) { title in
                Toggle(title, isOn: $arEnabled)
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.camera.ar")
            }
        }
        SettingsHelpRow(
            String(localized: "Auto-detect barcodes", table: "FudCamera"), systemImage: "barcode.viewfinder", help: .autoBarcodes
        ) { title in
            Toggle(title, isOn: $autoDetectBarcodes)
                .tint(AppColors.calorie)
                .accessibilityIdentifier("settings.camera.autoDetectBarcodes")
        }
    }
}
