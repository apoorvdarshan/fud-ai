import SwiftUI

enum AISettingsInfoTopic {
    case speechToText
    case speechFallback

    var title: String {
        switch self {
        case .speechToText: "Speech-to-Text"
        case .speechFallback: "STT Fallback"
        }
    }

    var message: String {
        switch self {
        case .speechToText:
            "Converts microphone audio into text only. Text & Chat handles the transcript. Matching provider API keys are reused unless you save a separate STT key."
        case .speechFallback:
            "Retries transcription when the selected remote STT provider fails. It only produces a transcript; that transcript still follows the normal text AI route. Native iOS speech already uses Apple's offline and online recognition recovery, so a separate STT fallback is available only for remote providers."
        }
    }
}

struct AISettingsSubsectionHeader: View {
    let title: String
    let systemImage: String
    let infoTopic: AISettingsInfoTopic

    @State private var isShowingInfo = false

    var body: some View {
        HStack(spacing: 8) {
            Label {
                Text(title)
                    .textCase(.uppercase)
            } icon: {
                Image(systemName: systemImage)
            }
            .accessibilityAddTraits(.isHeader)

            Spacer(minLength: 8)

            Button {
                isShowingInfo = true
            } label: {
                Image(systemName: "info.circle")
                    .font(.system(size: 17, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("About \(title)")
            .accessibilityHint("Shows how this provider is used")
        }
        .font(.system(.subheadline, design: .rounded, weight: .bold))
        .foregroundStyle(AppColors.calorie)
        .alert(infoTopic.title, isPresented: $isShowingInfo) {
            Button("Got it", role: .cancel) { }
        } message: {
            Text(infoTopic.message)
        }
    }
}
