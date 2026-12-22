import SwiftUI

struct AISettingsSubsectionHeader: View {
    let title: String
    let systemImage: String
    let help: SettingsHelp

    var body: some View {
        HStack(spacing: 8) {
            Label {
                Text(title)
                    .textCase(.uppercase)
            } icon: {
                Image(systemName: systemImage)
            }
            .accessibilityAddTraits(.isHeader)

            SettingsHelpButton(title: title, help: help, tint: AppColors.calorie)
        }
        .font(.system(.subheadline, design: .rounded, weight: .bold))
        .foregroundStyle(AppColors.calorie)
    }
}
