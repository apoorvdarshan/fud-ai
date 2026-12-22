import SwiftUI

struct HomeShortcutVisibilitySettings: View {
    @AppStorage("hideVoiceShortcut") private var hideVoiceShortcut = false
    @AppStorage("hideBarcodePhoto") private var hideBarcodePhoto = false

    var body: some View {
        SettingsHelpRow(String(localized: "Hide in-app voice shortcut"), systemImage: "mic", help: .hideVoice) { title in
            Toggle(title, isOn: $hideVoiceShortcut)
                .tint(AppColors.calorie)
        }
        SettingsHelpRow(String(localized: "Hide barcode product photos"), systemImage: "photo", help: .hideBarcodePhoto) { title in
            Toggle(title, isOn: $hideBarcodePhoto)
                .tint(AppColors.calorie)
        }
    }
}
