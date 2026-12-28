import SwiftUI

/// The bottom line of a note box: the microphone, and while it listens the time, the words
/// heard so far, Cancel and Stop. It has its own line, so it never covers the text.
struct NoteDictationBar: View {
    let dictation: NoteDictation
    @Binding var text: String
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    private var isRecording: Bool { dictation.isActive && !dictation.isTranscribing }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if dictation.isActive && dynamicTypeSize.isAccessibilitySize {
                NoteDictationStatus(dictation: dictation)
            }
            HStack(spacing: 4) {
                if dictation.isActive && !dynamicTypeSize.isAccessibilitySize {
                    NoteDictationStatus(dictation: dictation)
                }
                Spacer(minLength: 0)
                if isRecording { cancelButton }
                if dictation.isTranscribing {
                    ProgressView()
                        .frame(width: 44, height: 44)
                        .accessibilityHidden(true)
                } else {
                    micButton
                }
            }
            .dynamicTypeSize(...DynamicTypeSize.accessibility2)
            if let error = dictation.errorMessage {
                Text(error)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.red)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .buttonStyle(.plain)
    }

    private var micButton: some View {
        Button {
            if isRecording {
                dictation.stop()
            } else {
                UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                dictation.start(addingTo: $text)
            }
        } label: {
            RoundControlIcon(
                systemImage: isRecording ? "stop.fill" : "mic.fill",
                tint: isRecording ? .white : AppColors.calorie,
                fill: isRecording ? .red : AppColors.calorie.opacity(0.14)
            )
        }
        .accessibilityLabel(isRecording ? Text("Stop") : Text("Dictate"))
        .accessibilityAddTraits(.startsMediaSession)
        .accessibilityIdentifier("note.dictate")
    }

    private var cancelButton: some View {
        Button { dictation.discard() } label: {
            RoundControlIcon(systemImage: "xmark", tint: .secondary, fill: Color.primary.opacity(0.06))
        }
        .accessibilityLabel(Text("Cancel"))
    }
}

private struct NoteDictationStatus: View {
    let dictation: NoteDictation
    @State private var pulse = false

    var body: some View {
        HStack(spacing: 8) {
            if dictation.isTranscribing {
                Text("Transcribing…").foregroundStyle(.secondary)
            } else {
                Circle()
                    .fill(Color.red)
                    .frame(width: 9, height: 9)
                    .opacity(pulse ? 0.3 : 1)
                    .onAppear {
                        withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) { pulse = true }
                    }
                    .accessibilityHidden(true)
                Text(formatVoiceElapsed(dictation.elapsed))
                    .fontWeight(.medium)
                    .monospacedDigit()
                    .fixedSize()
                // The end of the live words is the part being spoken.
                Text(dictation.liveText.isEmpty ? String(localized: "Listening…") : dictation.liveText)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                    .truncationMode(.head)
            }
        }
        .font(.system(.footnote, design: .rounded))
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }
}

/// The round buttons of a message or note box: one size and shape, in a target of at least 44 pt.
struct RoundControlIcon: View {
    let systemImage: String
    let tint: Color
    let fill: Color
    @ScaledMetric(relativeTo: .body) private var size = 40.0

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.4, weight: .bold))
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(fill, in: Circle())
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Circle())
    }
}
