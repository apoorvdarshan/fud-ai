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
            Toggle(isOn: $arEnabled) {
                Label {
                    Text("AR portion mode", tableName: "FudCamera")
                } icon: {
                    Image(systemName: "arkit")
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("settings.camera.ar")
        }
        Toggle(isOn: $autoDetectBarcodes) {
            Label {
                Text("Auto-detect barcodes", tableName: "FudCamera")
            } icon: {
                Image(systemName: "barcode.viewfinder")
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .tint(AppColors.calorie)
        .accessibilityIdentifier("settings.camera.autoDetectBarcodes")
    }
}